package medicare.network;

import java.util.Locale;
import java.util.Random;
import medicare.dsa.MinHeap;

/**
 * So sánh Dijkstra chọn đỉnh bằng quét mảng với cách dùng heap và bỏ qua các mục đã lỗi thời.
 * Chỉ đo thuật toán, loại thời gian tạo đồ thị, chuẩn bị dữ liệu, giao diện và cơ sở dữ liệu.
 * Hai cách đầu dùng cùng danh sách kề để khác biệt chủ yếu nằm ở bước chọn đỉnh. Cách thứ ba quét mảng trên
 * ma trận kề để thấy ảnh hưởng của cách lưu đồ thị. Ma trận cần (V+1)² số nguyên.
 */
public final class RouteBenchmark {
    private static final int INFINITE = Integer.MAX_VALUE;
    private static final int RUNS = 15;
    private static final long SEED = 20261220L;
    private static volatile long sink;

    private record Entry(int km, int vertex) implements Comparable<Entry> {
        @Override public int compareTo(Entry o) {
            return km != o.km ? Integer.compare(km, o.km) : Integer.compare(vertex, o.vertex);
        }
    }

    public static void main(String[] args) {
        System.out.println("density,V,E,arrayMedianMicros,heapMedianMicros,matrixMedianMicros,runs");
        measure("warmup", 300, 1200, false);
        measure("warmup", 300, 20000, false);
        measure("hospitals", 5, 7, true);
        for (int v : new int[] {50, 200, 1000, 3000}) measure("sparse", v, 3 * v, true);
        for (int v : new int[] {50, 200, 1000, 2000}) measure("dense", v, v * (v - 1) / 4, true);
    }

    private static void measure(String density, int v, int e, boolean print) {
        Random random = new Random(SEED + v);
        int[][] edges = new int[e][];
        int[] degree = new int[v + 1];
        for (int i = 0; i < e; i++) {
            // Bắt đầu bằng một cây khung ngẫu nhiên để mọi đỉnh đều có đường đi tới nhau.
            int a = i < v - 1 ? i + 2 : 1 + random.nextInt(v);
            int b = i < v - 1 ? 1 + random.nextInt(i + 1) : 1 + random.nextInt(v);
            while (b == a) b = 1 + random.nextInt(v);
            edges[i] = new int[] {a, b, 1 + random.nextInt(1000)};
            degree[a]++;
            degree[b]++;
        }
        int[][] to = new int[v + 1][];
        int[][] km = new int[v + 1][];
        for (int i = 1; i <= v; i++) {
            to[i] = new int[degree[i]];
            km[i] = new int[degree[i]];
        }
        int[][] matrix = new int[v + 1][v + 1]; // 0 nghĩa là không có đường nối trực tiếp.
        RoadGraph graph = new RoadGraph(v);
        for (int[] edge : edges) {
            graph.addRoad(edge[0], edge[1], edge[2]);
            for (int side = 0; side < 2; side++) {
                int at = --degree[edge[side]];
                to[edge[side]][at] = edge[1 - side];
                km[edge[side]][at] = edge[2];
                int known = matrix[edge[side]][edge[1 - side]];
                if (known == 0 || edge[2] < known) matrix[edge[side]][edge[1 - side]] = edge[2];
            }
        }
        int[] expected = array(to, km);
        int[] byHeap = heap(to, km);
        int[] byMatrix = matrix(matrix);
        RoadGraph.Paths production = graph.shortestPaths(1);
        for (int i = 1; i <= v; i++) {
            Check.equal(expected[i], byHeap[i], "Heap distance to " + i);
            Check.equal(expected[i], byMatrix[i], "Matrix distance to " + i);
            Check.equal(expected[i], production.distanceTo(i), "RoadGraph distance to " + i);
        }

        int repeat = Math.max(1, 400_000 / (v * 10 + 2 * e));
        long[] arrayTime = new long[RUNS];
        long[] heapTime = new long[RUNS];
        long[] matrixTime = new long[RUNS];
        for (int r = 0; r < RUNS; r++) {
            long start = System.nanoTime();
            for (int i = 0; i < repeat; i++) sink += array(to, km)[v];
            long middle = System.nanoTime();
            for (int i = 0; i < repeat; i++) sink += heap(to, km)[v];
            long end = System.nanoTime();
            for (int i = 0; i < repeat; i++) sink += matrix(matrix)[v];
            matrixTime[r] = (System.nanoTime() - end) / repeat;
            arrayTime[r] = (middle - start) / repeat;
            heapTime[r] = (end - middle) / repeat;
        }
        if (print) {
            System.out.printf(Locale.ROOT, "%s,%d,%d,%.2f,%.2f,%.2f,%d%n", density, v, e,
                median(arrayTime) / 1000.0, median(heapTime) / 1000.0, median(matrixTime) / 1000.0, RUNS);
        }
    }

    private static int[] fresh(int n) {
        int[] distance = new int[n];
        for (int i = 1; i < n; i++) distance[i] = INFINITE;
        distance[1] = 0;
        return distance;
    }

    private static int[] array(int[][] to, int[][] km) {
        int[] distance = fresh(to.length);
        boolean[] settled = new boolean[to.length];
        while (true) {
            int u = 0;
            for (int i = 1; i < to.length; i++) {
                if (!settled[i] && distance[i] != INFINITE
                        && (u == 0 || distance[i] < distance[u])) u = i;
            }
            if (u == 0) return distance;
            settled[u] = true;
            for (int i = 0; i < to[u].length; i++) {
                int candidate = distance[u] + km[u][i];
                if (candidate < distance[to[u][i]]) distance[to[u][i]] = candidate;
            }
        }
    }

    /** Mỗi đỉnh được chốt phải xem cả hàng V ô, kể cả ô trống, nên luôn O(V²). */
    private static int[] matrix(int[][] km) {
        int[] distance = fresh(km.length);
        boolean[] settled = new boolean[km.length];
        while (true) {
            int u = 0;
            for (int i = 1; i < km.length; i++) {
                if (!settled[i] && distance[i] != INFINITE
                        && (u == 0 || distance[i] < distance[u])) u = i;
            }
            if (u == 0) return distance;
            settled[u] = true;
            for (int i = 1; i < km.length; i++) {
                if (km[u][i] != 0 && distance[u] + km[u][i] < distance[i]) distance[i] = distance[u] + km[u][i];
            }
        }
    }

    private static int[] heap(int[][] to, int[][] km) {
        int[] distance = fresh(to.length);
        MinHeap<Entry> open = new MinHeap<>();
        open.add(new Entry(0, 1));
        while (!open.isEmpty()) {
            Entry next = open.poll();
            int u = next.vertex();
            if (next.km() != distance[u]) continue; // Bỏ qua bản ghi cũ vì đã tìm được đường ngắn hơn.
            for (int i = 0; i < to[u].length; i++) {
                int candidate = distance[u] + km[u][i];
                if (candidate < distance[to[u][i]]) {
                    distance[to[u][i]] = candidate;
                    open.add(new Entry(candidate, to[u][i]));
                }
            }
        }
        return distance;
    }

    /** Sắp xếp chèn phù hợp với số mẫu đo nhỏ. */
    private static double median(long[] values) {
        for (int i = 1; i < values.length; i++) {
            long value = values[i];
            int j = i;
            while (j > 0 && values[j - 1] > value) {
                values[j] = values[j - 1];
                j--;
            }
            values[j] = value;
        }
        return values[values.length / 2];
    }
}
