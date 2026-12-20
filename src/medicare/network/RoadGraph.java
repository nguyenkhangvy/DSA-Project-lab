package medicare.network;

/** Weighted undirected graph with handwritten linked adjacency lists. Vertices are 1..n. */
final class RoadGraph {
    private static final int UNREACHABLE = Integer.MAX_VALUE;

    /** One direction of a road. The next field links all roads leaving the same vertex. */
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

    /** Adds both directions in O(1) by inserting at the head of each list. */
    void addRoad(int a, int b, int km) {
        check(a);
        check(b);
        if (a == b) throw new IllegalArgumentException("Road must join two hospitals");
        if (km <= 0) throw new IllegalArgumentException("Distance must be positive");
        first[a] = new Edge(b, km, first[a]);
        first[b] = new Edge(a, km, first[b]);
    }

    /** Dijkstra with a linear minimum scan. Time O(V^2 + E), extra space O(V). */
    Paths shortestPaths(int source) {
        check(source);
        int n = size();
        int[] distance = new int[n + 1];
        int[] previous = new int[n + 1];
        boolean[] settled = new boolean[n + 1];
        for (int v = 1; v <= n; v++) distance[v] = UNREACHABLE;
        distance[source] = 0;

        for (int round = 0; round < n; round++) {
            int nearest = 0;
            for (int v = 1; v <= n; v++) {
                if (!settled[v] && distance[v] != UNREACHABLE
                        && (nearest == 0 || distance[v] < distance[nearest])) nearest = v;
            }
            if (nearest == 0) break; // Every remaining vertex is unreachable.
            settled[nearest] = true;
            for (Edge e = first[nearest]; e != null; e = e.next) {
                int candidate = Math.addExact(distance[nearest], e.km);
                if (candidate < distance[e.to]) {
                    distance[e.to] = candidate;
                    previous[e.to] = nearest;
                }
            }
        }
        return new Paths(distance, previous);
    }

    private void check(int vertex) {
        if (vertex < 1 || vertex > size()) {
            throw new IllegalArgumentException("Unknown vertex " + vertex);
        }
    }

    /** Distances and predecessors from one source. */
    static final class Paths {
        private final int[] distance;
        private final int[] previous;

        private Paths(int[] distance, int[] previous) {
            this.distance = distance;
            this.previous = previous;
        }

        boolean reachable(int vertex) { return distance[vertex] != UNREACHABLE; }

        int distanceTo(int vertex) { return distance[vertex]; }

        /** Follows predecessors back to the source, then fills the path from its end. */
        int[] pathTo(int target) {
            if (!reachable(target)) return null;
            int length = 0;
            for (int v = target; v != 0; v = previous[v]) length++;
            int[] path = new int[length];
            for (int v = target; v != 0; v = previous[v]) path[--length] = v;
            return path;
        }
    }
}
