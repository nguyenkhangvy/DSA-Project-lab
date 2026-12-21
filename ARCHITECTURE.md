# Architecture and frozen integration API | JDK 17

## Quy ước chú thích

Viết chú thích Java và kiểm thử bằng tiếng Việt có dấu, lưu UTF-8. Giữ tên lớp, tên hàm và chữ trên giao diện bằng tiếng Anh. Đầu mỗi lớp giải thích vai trò trong ứng dụng. Ở các hàm chính, nêu lúc nào hàm được gọi, dữ liệu nào thay đổi và lý do của các bước khó. Giải thích ví dụ, trường hợp bằng điểm ưu tiên hoặc hết tài nguyên khi cần. Khi sửa thuật toán, cập nhật luôn chú thích liên quan.

All paths relative to repo root. Java packages mirror src/. Tests mirror test/. Agent 1 writes all shared files. Agents 2 and 3 each implement their own public class below, including its nested public records. No calls between network and resources. No second main, connection, timer or shared UI. The desktop controller coordinates cross-module changes on a single writer. Always use explicit imports to avoid java.awt.List. Public methods below are instance methods unless marked static. IDs are int, 1-based. Times are java.time.LocalDateTime, dates java.time.LocalDate. SQL and input files use UTF-8.

## Agent 1 provides

- medicare.dsa.MinHeap<T extends Comparable<T>> with public no-arg constructor, void add(T), T peek(), T poll(), int size(), boolean isEmpty(). Empty peek/poll return null. T get(int index) reads heap order for inspection or saving. No decrease-key on this class. Use immutable comparable entries. Reinsert after changing a key.
- medicare.dsa.DynamicArray<T> with add(T), get(int), set(int,T), remove(int) returning T, size(). Agent 1 owns IndexedPriorityQueue and LongMap for patient scheduling.
- medicare.dsa.MergeSort.sort(DynamicArray<T>, Order<T>) is stable. Activity history and the pharmacy table use it for display order only. Patient, doctor, expiry group and hospital choices still come from heaps, scans and Dijkstra. medicare.dsa.FifoQueue<T> holds free beds and the BFS frontier.
- medicare.app owns the frame, reception, account context, handoffs and clock. App calls both modules with the same timestamp and invokes refresh on visible panels after a change. No System.currentTimeMillis or now() inside M2/M3 business logic.
- medicare.store owns MySQL schema, credentials, JDBC driver, transactions, and persistence. To keep agent work independent, M2 and M3 implement writeTo(java.io.DataOutput out) and readFrom(java.io.DataInput in), both public void throws java.io.IOException, on their service classes. Write only mutable domain state using explicit primitives and UTF. No Java Object serialization. Rebuild heaps and derived indexes on load. Agent 1 wraps module checkpoints in one versioned MySQL transaction with reception and activity log. Each module tests round-trip. First version targets a single PC and small datasets. No JDBC code in other packages.

## Agent 2 implements src/medicare/network

Public class NetworkService with no-arg constructor, deterministic fixture of 5 hospitals, 150 doctors and seven roads. Public nested records and methods with these exact signatures. Agent 2 chooses private helper classes.

~~~java
public record Route(int hospital, int km, int[] path) {}
public record Assignment(int doctorId, int homeHospital, int department, int servingHospital) {}
public Route nearest(int source, boolean[] eligible)
public Assignment assignLocal(int hospital, int department, LocalDateTime now)
public Assignment borrow(int hospital, int department, LocalDateTime now)
public void release(int doctorId, boolean completed, LocalDateTime now)
public void writeTo(DataOutput out) throws IOException
public void readFrom(DataInput in) throws IOException
~~~

- eligible.length == 6, index 0 unused. nearest excludes source and uses Dijkstra with array min selection and linked adjacency lists. Null if none. assignLocal and borrow reserve immediately, null if unavailable. borrow only among matching donors with at least two idle. release distinguishes completed exam and no-show. Compute shifts from supplied time, including night rollover. Persist active assignments across midnight.
- fewestRoads(source, target) runs BFS and is shown beside the Dijkstra route for comparison. It never chooses a donor.
- Public NetworkPanel extends JPanel with constructor NetworkPanel(NetworkService service) and public void refresh(int hospital, LocalDateTime now). Read-only doctor roster, graph, route lookup, eligibility or path display. Decisions changing patient assignments come from Agent 1. Swing text in English.
- Tests include route 1→2→3, no donor, busy shift crossing, borrow/return, round-trip. Record API readiness in docs/handoff/M2.md.

## Agent 3 implements src/medicare/resources

Public class ResourceService with no-arg constructor, deterministic synthetic fixed catalog and 30 beds per hospital. Public nested records and methods with these exact signatures.

~~~java
public record Item(int medicineId, int quantity) {}
public record Disease(int id, String name, int stayDays, Item[] items) {}
public record Discharge(int visitId, int hospital, int bed, LocalDateTime at) {}
public Disease[] diseases(int department)
public String medicineName(int medicineId)
public void receive(int hospital, int medicineId, int quantity, LocalDate expiry)
public int stock(int hospital, int medicineId, LocalDate day)
public boolean transfer(int from, int to, int medicineId, int quantity, LocalDate day)
public boolean dispense(int hospital, Item[] items, LocalDate day)
public int freeBeds(int hospital)
public int admit(int hospital, int visitId, int priority, int days, LocalDateTime now)
public boolean removeWaiting(int hospital, int visitId)
public Discharge[] advanceTo(LocalDateTime now)
public void writeTo(DataOutput out) throws IOException
public void readFrom(DataInput in) throws IOException
~~~

- IDs of diseases = (department-1)*5 + 1..5. Stay 0 means outpatient. At least one outpatient and one inpatient per department. Medicine IDs 1..30. Initially empty inventory, coordinator seeds stock once. stock counts only usable units. Transfer consumes source FEFO and preserves expiry. Transfer and dispense return false without any deductions if insufficient. Validate positive units.
- admit for positive stays returns assigned bed 1..30 or 0 if queued. Do not admit twice. Queue order by priority, admission request time, sequence. removeWaiting is for confirmed inter-hospital transfer. advanceTo returns all newly discharged cases in chronological order, including cascades caused by automatic bed reuse. Repeating same time is safe. Never change actual clock.
- Free beds wait in a FIFO queue per hospital, so the bed empty for longest is used first. Checkpoint format 2 stores that order. Format 1 still loads and starts from bed number order.
- Public ResourcesPanel extends JPanel with constructor ResourcesPanel(ResourceService service) and public void refresh(int hospital, LocalDateTime now). Read-only bed occupancy, waiting and pharmacy inventory. Agent 1 owns mutation buttons including Import, Diagnose, Request aid and transfer. English labels.
- Tests include expired units, partial groups, atomic shortage, transfer, 31st bed, jump and round-trip. Record API readiness in docs/handoff/M3.md.

## Integration order

1. Finish pure service APIs before panels. Throw IllegalArgumentException for bad inputs. Represent ordinary unavailability with the documented null, 0 or false result. Helpers must remain in own package. Do not edit another module to make a local test pass.
2. Compile subsets via Test.bat network, Test.bat resources or Test.bat core. Tests are public classes with public static void main(String[] args) named *Test.java. Use explicit checks or assert with -ea. No other external jars.
3. Coordinator wires calls in medicare.app. Candidate masks come from ResourceService.stock/freeBeds. NetworkService.nearest picks a single eligible destination. For transfers and retries validate before mutation, checkpoint all modules together, refresh only on success and restore on failure. Never remove a queue head if assignment is null.
4. Keep shared service signatures stable. Record requested additions in handoff instead of silently changing a signature. Run Test.bat for the combined build. Report benchmark measurements separately from setup, GUI, MySQL and fixtures.
