package medicare.network;

/** Kiểm tra đường ngắn nhất trên bản đồ thật của ứng dụng và các đồ thị nhỏ tự tạo. */
public final class RoutingTest {
    private static final NetworkService SERVICE = new NetworkService();

    public static void main(String[] args) {
        indirectRouteBeatsDirectRoad();
        pathMayCrossIneligibleHospital();
        equalDistanceChoosesLowestHospital();
        sourceIsNeverItsOwnDonor();
        noEligibleHospitalGivesNull();
        allPairDistancesMatchHandCalculation();
        unreachableVertexHasNoPath();
        badInputsAreRejected();
        fewestRoadsMayBeLonger();
    }

    private static boolean[] mask(int... hospitals) {
        boolean[] eligible = new boolean[6];
        for (int h : hospitals) eligible[h] = true;
        return eligible;
    }

    private static void expect(int source, boolean[] eligible, int hospital, int km, int... path) {
        NetworkService.Route route = SERVICE.nearest(source, eligible);
        Check.that(route != null, "Route from " + source + " is missing");
        Check.equal(hospital, route.hospital(), "Destination from " + source);
        Check.equal(km, route.km(), "Distance from " + source);
        Check.equal(path.length, route.path().length, "Path length from " + source);
        for (int i = 0; i < path.length; i++) {
            Check.equal(path[i], route.path()[i], "Path step " + i + " from " + source);
        }
    }

    private static void indirectRouteBeatsDirectRoad() {
        expect(1, mask(3), 3, 7, 1, 2, 3);
    }

    private static void pathMayCrossIneligibleHospital() {
        expect(1, mask(5), 5, 11, 1, 2, 3, 5);
    }

    private static void equalDistanceChoosesLowestHospital() {
        // Từ H04 đi thẳng đến H02 hoặc qua H05 đến H03 đều dài 6 km. Dùng để thử quy tắc phá hòa.
        expect(4, mask(2, 3), 2, 6, 4, 2);
        expect(4, mask(3), 3, 6, 4, 5, 3);
    }

    private static void sourceIsNeverItsOwnDonor() {
        expect(1, mask(1, 5), 5, 11, 1, 2, 3, 5);
        Check.equal(null, SERVICE.nearest(1, mask(1)), "Only the source is eligible");
    }

    private static void noEligibleHospitalGivesNull() {
        Check.equal(null, SERVICE.nearest(2, mask()), "Empty mask");
    }

    private static void allPairDistancesMatchHandCalculation() {
        int[][] km = {
            {0, 4, 7, 10, 11},
            {4, 0, 3, 6, 7},
            {7, 3, 0, 6, 4},
            {10, 6, 6, 0, 2},
            {11, 7, 4, 2, 0}
        };
        for (int from = 1; from <= 5; from++) {
            for (int to = 1; to <= 5; to++) {
                if (from == to) continue;
                Check.equal(km[from - 1][to - 1], SERVICE.nearest(from, mask(to)).km(),
                    "Distance " + from + " to " + to);
            }
        }
    }

    private static void unreachableVertexHasNoPath() {
        RoadGraph graph = new RoadGraph(3);
        graph.addRoad(1, 2, 5);
        RoadGraph.Paths paths = graph.shortestPaths(1);
        Check.that(paths.reachable(2), "Vertex 2 is connected");
        Check.that(!paths.reachable(3), "Vertex 3 is isolated");
        Check.equal(null, paths.pathTo(3), "Isolated vertex path");
    }

    private static void fewestRoadsMayBeLonger() {
        // BFS đi thẳng H01 → H03 vì chỉ qua một con đường, dù dài 9 km thay vì 7 km.
        NetworkService.Route direct = SERVICE.fewestRoads(1, 3);
        Check.equal(9, direct.km(), "BFS distance");
        Check.equal(2, direct.path().length, "BFS uses one road");
        Check.equal(null, SERVICE.fewestRoads(2, 2), "No route to itself");
        for (int from = 1; from <= 5; from++) {
            for (int to = 1; to <= 5; to++) {
                if (from == to) continue;
                NetworkService.Route few = SERVICE.fewestRoads(from, to);
                NetworkService.Route shortest = SERVICE.nearest(from, mask(to));
                Check.that(few.path().length <= shortest.path().length, "BFS uses fewer roads " + from + "-" + to);
                Check.that(few.km() >= shortest.km(), "Dijkstra is never longer " + from + "-" + to);
                Check.equal(from, few.path()[0], "BFS start");
                Check.equal(to, few.path()[few.path().length - 1], "BFS end");
            }
        }
        RoadGraph graph = new RoadGraph(3);
        graph.addRoad(1, 2, 5);
        Check.that(!graph.fewestRoads(1).reachable(3), "BFS leaves an isolated vertex unreachable");
        Check.rejects(() -> SERVICE.fewestRoads(0, 1), "BFS hospital 0");
    }

    private static void badInputsAreRejected() {
        Check.rejects(() -> SERVICE.nearest(0, mask(1)), "Hospital 0");
        Check.rejects(() -> SERVICE.nearest(6, mask(1)), "Hospital 6");
        Check.rejects(() -> SERVICE.nearest(1, null), "Null mask");
        Check.rejects(() -> SERVICE.nearest(1, new boolean[5]), "Short mask");
        RoadGraph graph = new RoadGraph(2);
        Check.rejects(() -> graph.addRoad(1, 2, 0), "Zero length road");
        Check.rejects(() -> graph.addRoad(1, 1, 3), "Self loop");
    }
}
