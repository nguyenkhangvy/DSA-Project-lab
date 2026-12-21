package medicare.network;

import medicare.dsa.FifoQueue;

/**
 * Đồ thị vô hướng có trọng số. Mỗi đỉnh là một bệnh viện, mỗi cạnh mang số km. Đỉnh đánh số từ 1 đến n.
 */
final class RoadGraph {
    private static final int UNREACHABLE = Integer.MAX_VALUE;

    /** Một chiều của con đường. Trường next nối các cạnh cùng xuất phát từ một đỉnh. */
    private static final class Edge {
        final int to;
        final int km;
        final Edge next;

        Edge(int to, int km, Edge next) {
            this.to = to;
            this.km = km;
            this.next = next;
        }
    }

    private final Edge[] first;

    RoadGraph(int vertices) {
        if (vertices < 1) throw new IllegalArgumentException("Graph needs a vertex");
        first = new Edge[vertices + 1];
    }

    int size() { return first.length - 1; }

    /** Một đường hai chiều cần hai cạnh. Chèn vào đầu hai danh sách kề nên mất O(1). */
    void addRoad(int a, int b, int km) {
        check(a);
        check(b);
        if (a == b) throw new IllegalArgumentException("Road must join two hospitals");
        if (km <= 0) throw new IllegalArgumentException("Distance must be positive");
        first[a] = new Edge(b, km, first[a]);
        first[b] = new Edge(a, km, first[b]);
    }

    /**
     * Dijkstra dùng duyệt tuyến tính để chọn đỉnh gần nhất. Với V đỉnh, E cạnh, thời gian O(V² + E),
     * bộ nhớ phụ O(V).
     */
    Paths shortestPaths(int source) {
        check(source);
        int n = size();
        // distance lưu số km ngắn nhất đang biết. previous lưu đỉnh trước để dựng lại đường đi.
        int[] distance = new int[n + 1];
        int[] previous = new int[n + 1];
        boolean[] settled = new boolean[n + 1];
        for (int v = 1; v <= n; v++) distance[v] = UNREACHABLE;
        // Ban đầu chỉ biết đường từ viện xuất phát đến chính nó dài 0 km.
        distance[source] = 0;

        for (int round = 0; round < n; round++) {
            // Duyệt tuyến tính (linear scan) nghĩa là lần lượt xem từng đỉnh, giữ lại đỉnh chưa chốt
            // có khoảng cách nhỏ nhất.
            int nearest = 0;
            for (int v = 1; v <= n; v++) {
                if (!settled[v] && distance[v] != UNREACHABLE
                        && (nearest == 0 || distance[v] < distance[nearest])) nearest = v;
            }
            if (nearest == 0) break; // Không còn đường nào từ nguồn đến các đỉnh chưa xét.
            // Các cạnh đều có trọng số dương nên không thể tìm đường ngắn hơn đến đỉnh vừa chọn.
            settled[nearest] = true;
            for (Edge e = first[nearest]; e != null; e = e.next) {
                // Thử đi vòng qua nearest. Nếu tổng số km nhỏ hơn, cập nhật cả khoảng cách lẫn đường về.
                int candidate = Math.addExact(distance[nearest], e.km);
                if (candidate < distance[e.to]) {
                    distance[e.to] = candidate;
                    previous[e.to] = nearest;
                }
            }
        }
        return new Paths(distance, previous);
    }

    /**
     * BFS duyệt theo từng lớp nên tìm được đường qua ít con đường nhất, bất kể mỗi đường dài bao nhiêu.
     * Dùng để đối chiếu với Dijkstra, không dùng để chọn nơi viện trợ. Thời gian O(V + E).
     */
    Paths fewestRoads(int source) {
        check(source);
        int[] distance = new int[size() + 1];
        int[] previous = new int[size() + 1];
        for (int v = 1; v <= size(); v++) distance[v] = UNREACHABLE;
        distance[source] = 0;
        FifoQueue<Integer> open = new FifoQueue<>();
        open.add(source);
        while (!open.isEmpty()) {
            int at = open.poll();
            for (Edge e = first[at]; e != null; e = e.next) {
                // Lần gặp đầu tiên đã qua ít đường nhất. Lần sau không được thay, kể cả khi ngắn km hơn.
                if (distance[e.to] != UNREACHABLE) continue;
                distance[e.to] = Math.addExact(distance[at], e.km);
                previous[e.to] = at;
                open.add(e.to);
            }
        }
        return new Paths(distance, previous);
    }

    private void check(int vertex) {
        if (vertex < 1 || vertex > size()) {
            throw new IllegalArgumentException("Unknown vertex " + vertex);
        }
    }

    /** Lưu số km của đường tìm được và đỉnh đi ngay trước mỗi đích khi xuất phát từ cùng một nguồn. */
    static final class Paths {
        private final int[] distance;
        private final int[] previous;

        private Paths(int[] distance, int[] previous) {
            this.distance = distance;
            this.previous = previous;
        }

        boolean reachable(int vertex) { return distance[vertex] != UNREACHABLE; }

        int distanceTo(int vertex) { return distance[vertex]; }

        /**
         * Lần ngược qua các đỉnh trước để đếm số điểm, rồi điền từ cuối mảng để có đường đi từ nguồn tới đích.
         */
        int[] pathTo(int target) {
            if (!reachable(target)) return null;
            // Ví dụ đường H01 → H02 → H03. Lần ngược từ H03 sẽ gặp H02, H01 nên cần ba ô.
            int length = 0;
            for (int v = target; v != 0; v = previous[v]) length++;
            int[] path = new int[length];
            for (int v = target; v != 0; v = previous[v]) path[--length] = v;
            return path;
        }
    }
}
