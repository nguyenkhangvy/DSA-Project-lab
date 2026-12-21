# Đọc code MediCare từ một nút bấm

Nếu mới mở dự án, hãy thử đọc luồng **Call next** trước. Trong VS Code, nhấn **Ctrl+P** để mở file theo tên, **Ctrl+Shift+O** để tìm hàm trong file và **F12** để đi đến định nghĩa. Nhấn **Alt+←** để quay lại chỗ vừa đọc.

## Vì sao Call next không gọi dòng mình đang chọn?

Giả sử V1 đang ở mức 5, còn V3 ở mức 2. Bạn gõ P1 để bảng chỉ hiện V1. Nếu hai người cùng chờ tại một khoa và có bác sĩ rảnh, hệ thống vẫn gọi V3 trước. Hãy lần theo năm bước sau trong code.

1. Mở [Desktop.java](src/medicare/app/Desktop.java), tìm chữ `Call next` trong `actions()`. Nút truyền mã bệnh viện, khoa và `false` vào `c.call(...)`. Giá trị cuối có nghĩa là dùng bác sĩ tại chỗ. Không có tham số nào mang số dòng đang chọn.
2. Mở [Clinic.java](src/medicare/app/Clinic.java), tìm `call`. Hàm lấy người ở đầu hàng của khoa bằng `room(h,d).next()`. Bộ lọc trong `Desktop.refresh` chỉ ảnh hưởng các dòng vẽ ra bảng.
3. Mở [WaitingRoom.java](src/medicare/reception/WaitingRoom.java), tìm `compareTo`. Mức 2 đứng trước mức 5. Nếu bằng mức thì xét thời điểm bắt đầu chờ ở mức đó, tiếp theo là thứ tự vào hàng rồi mã lượt.
4. Trong [NetworkService.java](src/medicare/network/NetworkService.java), tìm `reserve`. Hàm duyệt từng người trong kíp trực. Nếu không tìm được ai, `Clinic.call` dừng trước khi lấy bệnh nhân ra khỏi hàng.
5. Trong [Reception.java](src/medicare/reception/Reception.java), tìm `call`. Khi đã có bác sĩ, hàm xóa phiếu khỏi hàng, đổi trạng thái sang `EXAM` và ghi mã bác sĩ. [Session.java](src/medicare/app/Session.java) lưu kết quả hoặc khôi phục dữ liệu nếu thao tác thất bại.

**Tự kiểm tra** — Mở [DemoCheck.java](integration/DemoCheck.java), tìm `Filter changed call order`. Dòng `assert` ngay đó kiểm tra chính ví dụ này trên giao diện.

## Chọn luồng tiếp theo

| Thao tác | Tên hàm nên tìm | Câu hỏi cần trả lời |
|---|---|---|
| Mở ứng dụng | [Main.main](src/medicare/app/Main.java) → [Session](src/medicare/app/Session.java) → [Clinic.seed](src/medicare/app/Clinic.java) | Khi nào mới tạo năm bệnh nhân mẫu? |
| Register patient | [Desktop.patientForm](src/medicare/app/Desktop.java) → [Reception.register](src/medicare/reception/Reception.java) | Vì sao một người có một mã P nhưng có thể có nhiều mã V? |
| Edit Patient | [Reception.change](src/medicare/reception/Reception.java) → [WaitingRoom.changeLevel](src/medicare/reception/WaitingRoom.java) | Thay tên và thay mức ưu tiên khác nhau ở mốc thời gian nào? |
| Đổi khoa trước hoặc sau khám | [Reception.move](src/medicare/reception/Reception.java) → [Desktop.revealQueue](src/medicare/app/Desktop.java) | Khi nào giữ phiếu cũ, khi nào tạo phiếu mới? |
| Doctor aid | [NetworkService.borrow](src/medicare/network/NetworkService.java) → [RoadGraph.shortestPaths](src/medicare/network/RoadGraph.java) | Tại sao viện gần nhất có một bác sĩ rảnh vẫn không cho mượn? |
| Complete exam | [Clinic.finish](src/medicare/app/Clinic.java) → [ResourceService.dispense](src/medicare/resources/ResourceService.java) | Khi nào lượt khám kết thúc, khi nào bệnh nhân còn trong Care? |
| Retry & request medicine | [Clinic.retry](src/medicare/app/Clinic.java) → [ResourceService.transfer](src/medicare/resources/ResourceService.java) | Vì sao cần 20, còn 12 thì chỉ xin 8? Nếu thiếu thêm thuốc khác thì sao? |
| Edit time | [Clinic.advance](src/medicare/app/Clinic.java) → [ResourceService.process](src/medicare/resources/ResourceService.java) | Vì sao nhảy một lần nhiều ngày có thể cấp lại cùng một giường nhiều lần? |
| Activity history | [HospitalRecords.includes](src/medicare/app/HospitalRecords.java) → [Database.localEvents](src/medicare/store/Database.java) | Viện cho mượn bác sĩ được xem những gì? |

## Bốn cấu trúc dữ liệu nên đọc theo thứ tự

1. [DynamicArray](src/medicare/dsa/DynamicArray.java) — Thêm cuối, tăng dung lượng, xóa và dồn phần tử. Đây là mảng nền của heap.
2. [MinHeap](src/medicare/dsa/MinHeap.java) — Thử vẽ cây khi lần lượt thêm 5, 2, 3 rồi gọi `poll()`. Kết quả lấy ra là 2. Chỉ cần nhìn gốc để biết giá trị nhỏ nhất.
3. [LongMap](src/medicare/dsa/LongMap.java) — Tìm vị trí theo mã. Khi hai mã rơi vào cùng ngăn, hàm `get` dò từng nút trong chuỗi của ngăn đó.
4. [IndexedPriorityQueue](src/medicare/dsa/IndexedPriorityQueue.java) — Kết hợp heap với bảng băm. Theo dõi `place` và `repair` để thấy tại sao mỗi khi dời phiếu thì chỉ mục cũng phải đổi.

**Lưu ý khi trình bày độ phức tạp** — Xem gốc heap mất O(1). Thời gian của cả nút Call next còn gồm chọn bác sĩ, cập nhật hàng đợi, lưu trạng thái và vẽ lại bảng. Các phép đo trong [benchmark](docs/benchmarks/README.md) đo từng thuật toán riêng.
