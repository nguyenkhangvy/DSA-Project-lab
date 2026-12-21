package medicare.resources;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

import medicare.dsa.DynamicArray;
import medicare.dsa.FifoQueue;
import medicare.dsa.LongMap;
import medicare.dsa.MinHeap;

/**
 * Quản lý kho thuốc và giường của từng bệnh viện. Mỗi loại thuốc có một min-heap theo hạn dùng.
 * Giường trống nằm trong hàng FIFO nên giường trống lâu nhất được cấp trước. Hàng chờ và lịch xuất viện dùng hai heap có tiêu chí khác nhau.
 * Lớp gọi cung cấp giờ mô phỏng. Lớp này chỉ xử lý dữ liệu trong bộ nhớ.
 */
public final class ResourceService {
    public static final int HOSPITALS = 5;
    public static final int DEPARTMENTS = 5;
    public static final int DISEASES_PER_DEPARTMENT = 5;
    public static final int MEDICINES = 30;
    public static final int BEDS = 30;
    /** Bản 1 chưa lưu thứ tự giường trống. Vẫn đọc được để không làm mất dữ liệu demo đã có. */
    private static final int FORMAT_1 = 0x4D330001;
    private static final int FORMAT = 0x4D330002;
    /** Giới hạn số ngày nằm viện để phép cộng ngày không vượt phạm vi LocalDateTime. */
    public static final int MAX_STAY_DAYS = 36_500;

    public record Item(int medicineId, int quantity) {}
    public record Disease(int id, String name, int stayDays, Item[] items) {}
    public record Discharge(int visitId, int hospital, int bed, LocalDateTime at) {}

    /** Các bản ghi chỉ dùng để xem thông tin, tránh cho giao diện sửa trực tiếp dữ liệu bên trong. */
    public record Allocation(int visitId, int hospital, int bed, LocalDateTime at) {}
    public record Batch(LocalDate expiry, int quantity) {}
    public record Waiting(int visitId, int priority, LocalDateTime requestedAt, int days) {}

    // Danh mục bệnh, thuốc và đơn thuốc giả lập

    private static final String[] MEDICINE_NAMES = {
        "Febrinol", "Calmarin", "Pectoryl", "Gastrolin", "Hydrazel",
        "Cardiovex", "Ritmolan", "Vasotril", "Lipodane", "Thrombix",
        "Neurocalm", "Synaptol", "Migranex", "Cerebrin", "Somnadil",
        "Pediasol", "Kindrofen", "Nutrivita", "Otiflex", "Dermakid",
        "Ostecal", "Flexamid", "Arthrolen", "Myorelax", "Fracturin",
        "Salinex", "Vitacor", "Analgex", "Immunel", "Restoril-S"
    };

    /**
     * Danh mục tra tên theo mã thuốc bằng bảng băm. Mã hiện liên tục từ 1 đến 30 nên mảng cũng đủ, nhưng
     * bảng băm cho phép dùng mã thưa sau này mà không cần cấp phát theo mã lớn nhất.
     */
    private static final LongMap<String> MEDICINE_BY_ID = indexMedicines();

    private static LongMap<String> indexMedicines() {
        LongMap<String> index = new LongMap<>();
        for (int i = 0; i < MEDICINE_NAMES.length; i++) index.put(i + 1, MEDICINE_NAMES[i]);
        return index;
    }

    private static final Disease[] CATALOG = buildCatalog();

    // Mỗi cặp số mô tả mã thuốc và số lượng. Ví dụ (1, 20) là 20 đơn vị thuốc số 1.
    private static Item[] items(int... pairs) {
        Item[] result = new Item[pairs.length / 2];
        for (int i = 0; i < result.length; i++) result[i] = new Item(pairs[2 * i], pairs[2 * i + 1]);
        return result;
    }

    // Mỗi khoa có năm bệnh giả lập. Số ngày bằng 0 nghĩa là ngoại trú.
    private static Disease[] buildCatalog() {
        Disease[] d = new Disease[DEPARTMENTS * DISEASES_PER_DEPARTMENT];
        // D01 Nội tổng quát
        d[0] = new Disease(1, "Grey Mist Fever", 0, items(1, 20));
        d[1] = new Disease(2, "Copper Throat Syndrome", 0, items(3, 6, 28, 4));
        d[2] = new Disease(3, "Hollow Stomach Disorder", 2, items(4, 8, 5, 3, 26, 2));
        d[3] = new Disease(4, "Pale Lantern Fatigue", 3, items(27, 10, 2, 4));
        d[4] = new Disease(5, "Drifting Chill Infection", 5, items(1, 12, 29, 6, 26, 4));
        // D02 Tim mạch
        d[5] = new Disease(6, "Flutterbeat Murmur", 0, items(7, 10));
        d[6] = new Disease(7, "Amber Pulse Strain", 0, items(8, 14, 9, 7));
        d[7] = new Disease(8, "Ironvein Pressure", 2, items(8, 10, 10, 5));
        d[8] = new Disease(9, "Silent Valve Echo", 4, items(6, 8, 7, 6, 26, 3));
        d[9] = new Disease(10, "Crimson Chamber Fatigue", 6, items(6, 12, 10, 6, 27, 6));
        // D03 Thần kinh
        d[10] = new Disease(11, "Whisper Ache", 0, items(13, 8));
        d[11] = new Disease(12, "Static Sleep Pattern", 0, items(15, 7, 11, 5));
        d[12] = new Disease(13, "Glass Nerve Tingle", 1, items(12, 6, 28, 4));
        d[13] = new Disease(14, "Spiral Balance Drift", 3, items(14, 9, 11, 6));
        d[14] = new Disease(15, "Fading Signal Syndrome", 5, items(14, 12, 12, 8, 26, 4));
        // D04 Nhi
        d[15] = new Disease(16, "Sparrow Cough", 0, items(16, 6, 17, 4));
        d[16] = new Disease(17, "Bubble Rash", 0, items(20, 5));
        d[17] = new Disease(18, "Little Ear Hum", 0, items(19, 4, 17, 3));
        d[18] = new Disease(19, "Sleepy Sprout Fever", 2, items(17, 6, 18, 8, 26, 2));
        d[19] = new Disease(20, "Paper Bone Weakness", 4, items(18, 10, 21, 6));
        // D05 Chấn thương chỉnh hình
        d[20] = new Disease(21, "Creaking Knee Syndrome", 0, items(23, 10));
        d[21] = new Disease(22, "Stiff Willow Back", 0, items(24, 8, 22, 6));
        d[22] = new Disease(23, "Hairline Branch Fracture", 3, items(25, 6, 21, 8, 28, 4));
        d[23] = new Disease(24, "Locked Shoulder Knot", 2, items(22, 8, 24, 6));
        d[24] = new Disease(25, "Shattered Pebble Fracture", 7, items(25, 10, 21, 12, 30, 6));
        return d;
    }

    // Dữ liệu trong kho và tại khu điều trị

    /** Số lượng có thể thay đổi, hạn dùng là khóa cố định. Trừ số lượng không làm sai thứ tự heap. */
    private static final class Lot implements Comparable<Lot> {
        final LocalDate expiry;
        int quantity;
        Lot(LocalDate expiry, int quantity) { this.expiry = expiry; this.quantity = quantity; }
        public int compareTo(Lot o) { return expiry.compareTo(o.expiry); }
    }

    private static final class Shelf {
        final MinHeap<Lot> lots = new MinHeap<>();
        long discarded;
    }

    private static final class WaitEntry implements Comparable<WaitEntry> {
        final int visitId, priority, days;
        final LocalDateTime requestedAt;
        final long seq;
        WaitEntry(int visitId, int priority, LocalDateTime requestedAt, long seq, int days) {
            this.visitId = visitId; this.priority = priority; this.requestedAt = requestedAt;
            this.seq = seq; this.days = days;
        }
        // Người cần giường khẩn hơn được xét trước. Nếu hòa thì so thời điểm yêu cầu rồi đến số thứ tự.
        public int compareTo(WaitEntry o) {
            if (priority != o.priority) return priority < o.priority ? -1 : 1;
            int c = requestedAt.compareTo(o.requestedAt);
            if (c != 0) return c;
            return Long.compare(seq, o.seq);
        }
    }

    private static final class Event implements Comparable<Event> {
        final LocalDateTime at;
        final int hospital, bed, visitId;
        Event(LocalDateTime at, int hospital, int bed, int visitId) {
            this.at = at; this.hospital = hospital; this.bed = bed; this.visitId = visitId;
        }
        // Khi nhiều người xuất viện cùng lúc, xử lý theo mã viện rồi số giường để kết quả lặp lại được.
        public int compareTo(Event o) {
            int c = at.compareTo(o.at);
            if (c != 0) return c;
            if (hospital != o.hospital) return hospital < o.hospital ? -1 : 1;
            return Integer.compare(bed, o.bed);
        }
    }

    // Mỗi viện có một khu giường dùng chung giữa các khoa. Cùng số giường ở hai viện là hai chỗ khác nhau.
    private static final class Ward {
        // occupant trả lời giường này của ai. free chứa đúng các giường có occupant bằng 0.
        final int[] occupant = new int[BEDS + 1];
        final FifoQueue<Integer> free = new FifoQueue<>();
        final LocalDateTime[] admittedAt = new LocalDateTime[BEDS + 1];
        final LocalDateTime[] dueAt = new LocalDateTime[BEDS + 1];
        MinHeap<WaitEntry> waiting = new MinHeap<>();
    }

    private Shelf[] shelves;
    private Ward[] wards;
    // Gốc heap là lượt xuất viện sớm nhất trên toàn mạng. Không cần quét từng giường mỗi lần nhảy giờ.
    private MinHeap<Event> events;
    private DynamicArray<Discharge> pendingDischarges;
    private DynamicArray<Allocation> pendingAllocations;
    private LocalDateTime processedTo;
    private long nextSeq;

    public ResourceService() {
        reset();
    }

    private void reset() {
        shelves = new Shelf[HOSPITALS * MEDICINES];
        for (int i = 0; i < shelves.length; i++) shelves[i] = new Shelf();
        wards = new Ward[HOSPITALS + 1];
        for (int h = 1; h <= HOSPITALS; h++) {
            wards[h] = new Ward();
            for (int b = 1; b <= BEDS; b++) wards[h].free.add(b);
        }
        events = new MinHeap<>();
        pendingDischarges = new DynamicArray<>();
        pendingAllocations = new DynamicArray<>();
        processedTo = null;
        nextSeq = 1;
    }

    // Kiểm tra đầu vào trước khi truy cập mảng

    private static void checkHospital(int h) {
        if (h < 1 || h > HOSPITALS) throw new IllegalArgumentException("Unknown hospital " + h);
    }

    private static void checkMedicine(int m) {
        if (MEDICINE_BY_ID.get(m) == null) throw new IllegalArgumentException("Unknown medicine " + m);
    }

    private static void checkBed(int b) {
        if (b < 1 || b > BEDS) throw new IllegalArgumentException("Unknown bed " + b);
    }

    private static <T> T need(T value, String what) {
        if (value == null) throw new IllegalArgumentException("Missing " + what);
        return value;
    }

    private Shelf shelf(int h, int m) {
        checkHospital(h);
        checkMedicine(m);
        // Trải hai chỉ số thành một. Ví dụ viện 2, thuốc 3 nằm ở ô 32 vì viện đầu chiếm 30 ô.
        return shelves[(h - 1) * MEDICINES + (m - 1)];
    }

    // Tra cứu danh mục

    /**
     * Lấy đúng năm bệnh của khoa để hiển thị trong Complete exam. Trả bản sao để giao diện không sửa danh mục.
     */
    public Disease[] diseases(int department) {
        if (department < 1 || department > DEPARTMENTS)
            throw new IllegalArgumentException("Unknown department " + department);
        Disease[] result = new Disease[DISEASES_PER_DEPARTMENT];
        for (int i = 0; i < DISEASES_PER_DEPARTMENT; i++)
            result[i] = copy(CATALOG[(department - 1) * DISEASES_PER_DEPARTMENT + i]);
        return result;
    }

    /** Tra bệnh theo mã từ 1 đến 25. */
    public Disease disease(int diseaseId) {
        if (diseaseId < 1 || diseaseId > CATALOG.length)
            throw new IllegalArgumentException("Unknown disease " + diseaseId);
        return copy(CATALOG[diseaseId - 1]);
    }

    private static Disease copy(Disease d) {
        Item[] items = new Item[d.items().length];
        for (int i = 0; i < items.length; i++) items[i] = d.items()[i];
        return new Disease(d.id(), d.name(), d.stayDays(), items);
    }

    public String medicineName(int medicineId) {
        checkMedicine(medicineId);
        return MEDICINE_BY_ID.get(medicineId);
    }

    /**
     * Duyệt lần lượt 30 tên thuốc, so khớp toàn bộ tên không phân biệt hoa thường. Trả 0 nếu không tìm thấy.
     */
    public int medicineId(String name) {
        if (name == null) return 0;
        String n = name.trim();
        for (int i = 0; i < MEDICINES; i++) if (MEDICINE_NAMES[i].equalsIgnoreCase(n)) return i + 1;
        return 0;
    }

    // Nhập, chuyển và cấp thuốc

    /**
     * Với k nhóm hạn dùng, tìm nhóm trùng hạn mất O(k). Nếu chưa có, thêm vào heap mất O(log k) khi
     * không phải nới mảng.
     */
    public void receive(int hospital, int medicineId, int quantity, LocalDate expiry) {
        Shelf s = shelf(hospital, medicineId);
        need(expiry, "expiry");
        if (quantity <= 0) throw new IllegalArgumentException("Quantity must be positive");
        if (total(s) + (long) quantity > Integer.MAX_VALUE) throw new IllegalArgumentException("Quantity too large");
        addLot(s, expiry, quantity);
    }

    // Nếu cùng hạn dùng, cộng dồn số lượng. Heap chỉ giúp tìm hạn gần nhất nên tìm một hạn bất kỳ vẫn phải duyệt.
    private static void addLot(Shelf s, LocalDate expiry, int quantity) {
        for (int i = 0; i < s.lots.size(); i++) {
            Lot lot = s.lots.get(i);
            if (lot.expiry.equals(expiry)) {
                lot.quantity += quantity;
                return;
            }
        }
        s.lots.add(new Lot(expiry, quantity));
    }

    private static long total(Shelf s) {
        long sum = 0;
        for (int i = 0; i < s.lots.size(); i++) sum += s.lots.get(i).quantity;
        return sum;
    }

    /** Thuốc còn dùng được trong ngày ghi trên bao bì. Chỉ loại các nhóm có hạn trước ngày đang xét. */
    public int stock(int hospital, int medicineId, LocalDate day) {
        Shelf s = shelf(hospital, medicineId);
        need(day, "day");
        long sum = 0;
        for (int i = 0; i < s.lots.size(); i++) {
            Lot lot = s.lots.get(i);
            if (!lot.expiry.isBefore(day)) sum += lot.quantity;
        }
        return (int) sum;
    }

    /** Hạn gần nhất nằm ở gốc. Lấy bỏ từng nhóm quá hạn cho tới khi gốc còn dùng được hoặc heap rỗng. */
    private static void purgeExpired(Shelf s, LocalDate day) {
        while (!s.lots.isEmpty() && s.lots.peek().expiry.isBefore(day)) s.discarded += s.lots.poll().quantity;
    }

    /**
     * Chuyển thuốc giữa hai viện theo FEFO. Kiểm tra đủ hàng và sức chứa của kiểu số trước khi đụng vào kho.
     */
    public boolean transfer(int from, int to, int medicineId, int quantity, LocalDate day) {
        Shelf source = shelf(from, medicineId);
        Shelf target = shelf(to, medicineId);
        need(day, "day");
        if (from == to) throw new IllegalArgumentException("Source and target must differ");
        if (quantity <= 0) throw new IllegalArgumentException("Quantity must be positive");
        if (stock(from, medicineId, day) < quantity) return false;
        if (total(target) + (long) quantity > Integer.MAX_VALUE) throw new IllegalArgumentException("Quantity too large");
        purgeExpired(source, day);
        int left = quantity;
        while (left > 0) {
            Lot top = source.lots.peek();
            int take = Math.min(left, top.quantity);
            top.quantity -= take;
            if (top.quantity == 0) source.lots.poll();
            // Giữ nguyên hạn gốc khi chuyển viện. Không được coi ngày chuyển là hạn dùng mới.
            addLot(target, top.expiry, take);
            left -= take;
        }
        return true;
    }

    /** Kiểm tra đủ toàn bộ đơn trước khi trừ kho. FEFO nghĩa là thuốc hết hạn sớm hơn được cấp trước. */
    public boolean dispense(int hospital, Item[] items, LocalDate day) {
        checkHospital(hospital);
        need(items, "items");
        need(day, "day");
        // Gộp các dòng trùng mã rồi mới so với tồn kho. Ví dụ hai dòng cần 6 và 5 thì tồn 10 vẫn thiếu.
        long[] required = new long[MEDICINES + 1];
        for (int i = 0; i < items.length; i++) {
            Item it = need(items[i], "item");
            checkMedicine(it.medicineId());
            if (it.quantity() <= 0) throw new IllegalArgumentException("Quantity must be positive");
            required[it.medicineId()] += it.quantity();
        }
        for (int m = 1; m <= MEDICINES; m++)
            if (required[m] > 0 && stock(hospital, m, day) < required[m]) return false;
        for (int m = 1; m <= MEDICINES; m++) {
            if (required[m] == 0) continue;
            Shelf s = shelf(hospital, m);
            purgeExpired(s, day);
            // Có thể phải lấy từ nhiều nhóm hạn. Mỗi vòng dùng tối đa số còn thiếu hoặc số còn trong nhóm đầu.
            int left = (int) required[m];
            while (left > 0) {
                Lot top = s.lots.peek();
                int take = Math.min(left, top.quantity);
                top.quantity -= take;
                if (top.quantity == 0) s.lots.poll();
                left -= take;
            }
        }
        return true;
    }

    /** Liệt kê các nhóm theo hạn gần nhất trước, kể cả nhóm đã hết hạn chưa được dọn. */
    public Batch[] batches(int hospital, int medicineId) {
        Shelf s = shelf(hospital, medicineId);
        // Xem kho bằng một heap phụ vì poll trên heap thật sẽ làm mất thuốc.
        MinHeap<Lot> copy = new MinHeap<>();
        for (int i = 0; i < s.lots.size(); i++) copy.add(s.lots.get(i));
        Batch[] result = new Batch[copy.size()];
        for (int i = 0; i < result.length; i++) {
            Lot lot = copy.poll();
            result[i] = new Batch(lot.expiry, lot.quantity);
        }
        return result;
    }

    /** Tổng số đơn vị đã loại vì hết hạn, tích lũy qua nhiều lần nhập. */
    public long discarded(int hospital, int medicineId) {
        return shelf(hospital, medicineId).discarded;
    }

    // Cấp giường và xử lý xuất viện

    public int freeBeds(int hospital) {
        checkHospital(hospital);
        return wards[hospital].free.size();
    }

    /**
     * Trả số giường từ 1 đến 30 hoặc 0 khi phải chờ. Xử lý lượt đến hạn xuất viện trước khi tìm giường.
     * Các lượt vừa xuất viện được giữ lại để advanceTo trả về. Gọi lại cho cùng lượt tại cùng viện
     * không cấp thêm giường.
     */
    public int admit(int hospital, int visitId, int priority, int days, LocalDateTime now) {
        checkHospital(hospital);
        if (visitId <= 0) throw new IllegalArgumentException("Invalid visit " + visitId);
        if (priority < 1 || priority > 5) throw new IllegalArgumentException("Invalid priority " + priority);
        if (days <= 0 || days > MAX_STAY_DAYS) throw new IllegalArgumentException("Stay must be 1.." + MAX_STAY_DAYS + " days");
        need(now, "time");
        process(now);
        for (int h = 1; h <= HOSPITALS; h++) {
            // Kiểm tra toàn mạng để một lượt không đồng thời chiếm hai giường hoặc nằm ở hai hàng chờ.
            int bed = findBed(h, visitId);
            boolean waiting = findWaiting(h, visitId);
            if (bed == 0 && !waiting) continue;
            if (h != hospital) throw new IllegalArgumentException("Visit " + visitId + " is already admitted at hospital " + h);
            return bed;
        }
        Ward w = wards[hospital];
        if (!w.free.isEmpty()) {
            int bed = w.free.poll();
            place(hospital, bed, visitId, days, now);
            return bed;
        }
        // Hết giường thì lưu thời gian yêu cầu và số ngày cần nằm. Lúc này chưa tính ngày xuất viện.
        w.waiting.add(new WaitEntry(visitId, priority, now, nextSeq++, days));
        return 0;
    }

    /** Khi chuyển viện để lấy giường, dựng lại heap chờ của viện cũ và bỏ qua đúng lượt được chuyển. */
    public boolean removeWaiting(int hospital, int visitId) {
        checkHospital(hospital);
        Ward w = wards[hospital];
        MinHeap<WaitEntry> rebuilt = new MinHeap<>();
        boolean found = false;
        for (int i = 0; i < w.waiting.size(); i++) {
            WaitEntry e = w.waiting.get(i);
            if (e.visitId == visitId && !found) found = true;
            else rebuilt.add(e);
        }
        if (found) w.waiting = rebuilt;
        return found;
    }

    /**
     * Lấy các lượt đã xuất viện theo thời gian, kể cả bệnh nhân vừa nhận lại giường rồi xuất viện
     * trong cùng lần nhảy giờ.
     */
    public Discharge[] advanceTo(LocalDateTime now) {
        need(now, "time");
        process(now);
        Discharge[] result = new Discharge[pendingDischarges.size()];
        for (int i = 0; i < result.length; i++) result[i] = pendingDischarges.get(i);
        pendingDischarges = new DynamicArray<>();
        return result;
    }

    /**
     * Lấy những bệnh nhân từ hàng chờ đã nhận giường theo thời gian, sau đó làm rỗng bộ đệm để tránh ghi hai lần.
     */
    public Allocation[] takeAllocations() {
        Allocation[] result = new Allocation[pendingAllocations.size()];
        for (int i = 0; i < result.length; i++) result[i] = pendingAllocations.get(i);
        pendingAllocations = new DynamicArray<>();
        return result;
    }

    /** Tiến thời gian đến now. Lặp cho tới khi sự kiện đầu tiên còn lại nằm sau mốc cần xử lý. */
    private void process(LocalDateTime now) {
        if (processedTo != null && now.isBefore(processedTo))
            throw new IllegalArgumentException("Time cannot move behind " + processedTo);
        LocalDate day = now.toLocalDate();
        for (int i = 0; i < shelves.length; i++) purgeExpired(shelves[i], day);
        while (!events.isEmpty() && !events.peek().at.isAfter(now)) {
            Event e = events.poll();
            Ward w = wards[e.hospital];
            // Bỏ qua lịch cũ nếu giường đã đổi người hoặc đổi hạn xuất viện.
            if (w.occupant[e.bed] != e.visitId || !e.at.equals(w.dueAt[e.bed])) continue;
            w.occupant[e.bed] = 0;
            w.admittedAt[e.bed] = null;
            w.dueAt[e.bed] = null;
            // Giường vừa trả đứng cuối hàng. Các giường trống lâu hơn sẽ được dùng trước.
            w.free.add(e.bed);
            pendingDischarges.add(new Discharge(e.visitId, e.hospital, e.bed, e.at));
            // Cấp lại giường đúng lúc nó trống. Nếu nhảy từ ngày 1 đến ngày 10, người nhận giường ngày
            // 2 có thể đã ra viện ngày 4.
            fillFromQueue(e.hospital, e.at);
        }
        processedTo = now;
    }

    private void fillFromQueue(int hospital, LocalDateTime at) {
        Ward w = wards[hospital];
        while (!w.waiting.isEmpty() && !w.free.isEmpty()) {
            int bed = w.free.poll();
            WaitEntry next = w.waiting.poll();
            place(hospital, bed, next.visitId, next.days, at);
            pendingAllocations.add(new Allocation(next.visitId, hospital, bed, at));
        }
    }

    // Ngày xuất viện tính từ lúc nhận giường. Đưa sự kiện mới vào heap để lần nhảy giờ tiếp theo xử lý.
    private void place(int hospital, int bed, int visitId, int days, LocalDateTime at) {
        Ward w = wards[hospital];
        LocalDateTime due = at.plusDays(days);
        w.occupant[bed] = visitId;
        w.admittedAt[bed] = at;
        w.dueAt[bed] = due;
        events.add(new Event(due, hospital, bed, visitId));
    }

    // Duyệt từ giường 1 tới 30. Gặp ô trống đầu tiên là có ngay số giường nhỏ nhất còn dùng được.
    private int findBed(int hospital, int visitId) {
        for (int b = 1; b <= BEDS; b++) if (wards[hospital].occupant[b] == visitId) return b;
        return 0;
    }

    private boolean findWaiting(int hospital, int visitId) {
        MinHeap<WaitEntry> q = wards[hospital].waiting;
        for (int i = 0; i < q.size(); i++) if (q.get(i).visitId == visitId) return true;
        return false;
    }

    /** Trả số giường của lượt khám tại viện đang xét hoặc 0 nếu chưa có giường. */
    public int bedOf(int hospital, int visitId) {
        checkHospital(hospital);
        return findBed(hospital, visitId);
    }

    public int occupant(int hospital, int bed) {
        checkHospital(hospital);
        checkBed(bed);
        return wards[hospital].occupant[bed];
    }

    public LocalDateTime admittedAt(int hospital, int bed) {
        checkHospital(hospital);
        checkBed(bed);
        return wards[hospital].admittedAt[bed];
    }

    public LocalDateTime dueAt(int hospital, int bed) {
        checkHospital(hospital);
        checkBed(bed);
        return wards[hospital].dueAt[bed];
    }

    public int waitingCount(int hospital) {
        checkHospital(hospital);
        return wards[hospital].waiting.size();
    }

    /** Sao chép heap rồi lấy từng phần tử để xem đúng thứ tự chờ mà không thay đổi hàng thật. */
    public Waiting[] waiting(int hospital) {
        checkHospital(hospital);
        MinHeap<WaitEntry> q = wards[hospital].waiting;
        MinHeap<WaitEntry> copy = new MinHeap<>();
        for (int i = 0; i < q.size(); i++) copy.add(q.get(i));
        Waiting[] result = new Waiting[copy.size()];
        for (int i = 0; i < result.length; i++) {
            WaitEntry e = copy.poll();
            result[i] = new Waiting(e.visitId, e.priority, e.requestedAt, e.days);
        }
        return result;
    }

    // Ghi và khôi phục trạng thái

    public void writeTo(DataOutput out) throws IOException {
        out.writeInt(FORMAT);
        for (int i = 0; i < shelves.length; i++) {
            Shelf s = shelves[i];
            // Bản cũ dùng số nguyên 32 bit không âm. Chỉ dùng định dạng mở rộng khi tổng số thuốc đã
            // bỏ vượt giới hạn này.
            if (s.discarded <= Integer.MAX_VALUE) out.writeInt((int)s.discarded);
            else { out.writeInt(-1); out.writeLong(s.discarded); }
            out.writeInt(s.lots.size());
            for (int j = 0; j < s.lots.size(); j++) {
                Lot lot = s.lots.get(j);
                out.writeLong(lot.expiry.toEpochDay());
                out.writeInt(lot.quantity);
            }
        }
        for (int h = 1; h <= HOSPITALS; h++) {
            Ward w = wards[h];
            for (int b = 1; b <= BEDS; b++) {
                out.writeInt(w.occupant[b]);
                if (w.occupant[b] != 0) {
                    out.writeUTF(w.admittedAt[b].toString());
                    out.writeUTF(w.dueAt[b].toString());
                }
            }
            out.writeInt(w.waiting.size());
            for (int i = 0; i < w.waiting.size(); i++) {
                WaitEntry e = w.waiting.get(i);
                out.writeInt(e.visitId);
                out.writeInt(e.priority);
                out.writeUTF(e.requestedAt.toString());
                out.writeLong(e.seq);
                out.writeInt(e.days);
            }
        }
        out.writeLong(nextSeq);
        out.writeBoolean(processedTo != null);
        if (processedTo != null) out.writeUTF(processedTo.toString());
        out.writeInt(pendingDischarges.size());
        for (int i = 0; i < pendingDischarges.size(); i++) {
            Discharge d = pendingDischarges.get(i);
            out.writeInt(d.visitId());
            out.writeInt(d.hospital());
            out.writeInt(d.bed());
            out.writeUTF(d.at().toString());
        }
        out.writeInt(pendingAllocations.size());
        for (int i = 0; i < pendingAllocations.size(); i++) {
            Allocation a = pendingAllocations.get(i);
            out.writeInt(a.visitId());
            out.writeInt(a.hospital());
            out.writeInt(a.bed());
            out.writeUTF(a.at().toString());
        }
        // Lưu thứ tự giường trống để sau khi mở lại hoặc hoàn tác, người kế tiếp vẫn nhận đúng giường đó.
        for (int h = 1; h <= HOSPITALS; h++) {
            DynamicArray<Integer> free = wards[h].free.toArray();
            out.writeInt(free.size());
            for (int i = 0; i < free.size(); i++) out.writeInt(free.get(i));
        }
    }

    /** Đọc vào đối tượng tạm để lỗi giữa chừng không làm hỏng dữ liệu đang dùng. */
    public void readFrom(DataInput in) throws IOException {
        prepareRestore(in).run();
    }

    public Runnable prepareRestore(DataInput in) throws IOException {
        ResourceService loaded = new ResourceService();
        loaded.load(in);
        return () -> install(loaded);
    }

    private void install(ResourceService loaded) {
        shelves = loaded.shelves;
        wards = loaded.wards;
        events = loaded.events;
        pendingDischarges = loaded.pendingDischarges;
        pendingAllocations = loaded.pendingAllocations;
        processedTo = loaded.processedTo;
        nextSeq = loaded.nextSeq;
    }

    private static int count(DataInput in, int max) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > max) throw new IOException("Corrupt resources checkpoint: count " + n);
        return n;
    }

    private static int range(int value, int lo, int hi) throws IOException {
        if (value < lo || value > hi) throw new IOException("Corrupt resources checkpoint: value " + value);
        return value;
    }

    private static LocalDate day(long epochDay) throws IOException {
        try {
            return LocalDate.ofEpochDay(epochDay);
        } catch (java.time.DateTimeException e) {
            throw new IOException("Corrupt resources checkpoint: expiry", e);
        }
    }

    private static LocalDateTime time(DataInput in) throws IOException {
        try {
            return LocalDateTime.parse(in.readUTF());
        } catch (DateTimeParseException e) {
            throw new IOException("Corrupt resources checkpoint: time", e);
        }
    }

    // Dựng lại từng kệ, giường, hàng chờ và sự kiện. Kiểm tra số lượng và phạm vi trước khi sử dụng.
    private void load(DataInput in) throws IOException {
        int format = in.readInt();
        if (format != FORMAT && format != FORMAT_1) throw new IOException("Unknown resources checkpoint format");
        for (int i = 0; i < shelves.length; i++) {
            Shelf s = shelves[i];
            int counter = in.readInt();
            s.discarded = counter == -1 ? in.readLong() : counter;
            if (s.discarded < 0 || (counter == -1 && s.discarded <= Integer.MAX_VALUE))
                throw new IOException("Invalid discarded quantity");
            int lots = count(in, 1_000_000);
            long units = 0;
            for (int j = 0; j < lots; j++) {
                LocalDate expiry = day(in.readLong());
                int q = range(in.readInt(), 1, Integer.MAX_VALUE);
                if ((units += q) > Integer.MAX_VALUE) throw new IOException("Invalid shelf total");
                addLot(s, expiry, q);
            }
        }
        for (int h = 1; h <= HOSPITALS; h++) {
            Ward w = wards[h];
            for (int b = 1; b <= BEDS; b++) {
                int visit = range(in.readInt(), 0, Integer.MAX_VALUE);
                if (visit == 0) continue;
                w.occupant[b] = visit;
                w.admittedAt[b] = time(in);
                w.dueAt[b] = time(in);
                // Mỗi giường có người tạo lại đúng một mốc xuất viện trong heap sau khi mở lại chương trình.
                events.add(new Event(w.dueAt[b], h, b, visit));
            }
            int n = count(in, 10_000_000);
            for (int i = 0; i < n; i++) {
                int visit = range(in.readInt(), 1, Integer.MAX_VALUE);
                int priority = range(in.readInt(), 1, 5);
                LocalDateTime at = time(in);
                long seq = in.readLong();
                int days = range(in.readInt(), 1, MAX_STAY_DAYS);
                w.waiting.add(new WaitEntry(visit, priority, at, seq, days));
            }
        }
        nextSeq = in.readLong();
        processedTo = in.readBoolean() ? time(in) : null;
        int d = count(in, 10_000_000);
        for (int i = 0; i < d; i++) {
            int visit = in.readInt();
            int h = range(in.readInt(), 1, HOSPITALS);
            int b = range(in.readInt(), 1, BEDS);
            pendingDischarges.add(new Discharge(visit, h, b, time(in)));
        }
        int a = count(in, 10_000_000);
        for (int i = 0; i < a; i++) {
            int visit = in.readInt();
            int h = range(in.readInt(), 1, HOSPITALS);
            int b = range(in.readInt(), 1, BEDS);
            pendingAllocations.add(new Allocation(visit, h, b, time(in)));
        }
        for (int h = 1; h <= HOSPITALS; h++) loadFreeBeds(in, wards[h], format == FORMAT_1);
    }

    // Bản cũ xếp giường trống theo số tăng dần. Bản mới phải liệt kê mỗi giường trống đúng một lần.
    private static void loadFreeBeds(DataInput in, Ward w, boolean old) throws IOException {
        while (!w.free.isEmpty()) w.free.poll();
        int empty = 0;
        for (int b = 1; b <= BEDS; b++) {
            if (w.occupant[b] != 0) continue;
            empty++;
            if (old) w.free.add(b);
        }
        if (old) return;
        if (count(in, BEDS) != empty) throw new IOException("Corrupt resources checkpoint: free beds");
        boolean[] seen = new boolean[BEDS + 1];
        for (int i = 0; i < empty; i++) {
            int b = range(in.readInt(), 1, BEDS);
            if (seen[b] || w.occupant[b] != 0) throw new IOException("Corrupt resources checkpoint: free bed " + b);
            seen[b] = true;
            w.free.add(b);
        }
    }
}
