# DEMO_SCRIPT.md — Kịch bản video demo (7 phút) và trình bày tại lớp (10 phút)

## 0. Chuẩn bị trước

- 3 máy A (Sender + RecvA), B (RecvB), C (RecvC) cùng LAN; đã build `dist/BAI08-NHOM05.jar`; đã mở firewall UDP 5050–5051.
- Ghi sẵn bảng: hostname, IP, card mạng của từng máy; mở sẵn 2 cửa sổ Wireshark (máy A và B) với bộ lọc `ip.dst == 239.255.5.1 && udp.port == 5050` và tab lọc `igmp`.
- Ghi sẵn lệnh từng máy:
  - Máy A: `scripts\run-sender.bat --name Sender@May-A`; cửa sổ phụ `scripts\run-receiver.bat` → `/join 1 2`.
  - Máy B: `scripts\run-receiver.bat` → `/join 2 3`.
  - Máy C: `scripts\run-receiver.bat` → `/join 1 3` (hoặc `1 2 3`).

## 1. Video demo (tổng 7 phút)

| Phần | Thời lượng | Nội dung | Người trình bày |
|---|---|---|---|
| Giới thiệu | 0,5 phút | Mã nhóm 05, BT01, thành viên và vai trò | Trưởng nhóm |
| Thiết kế | 1,5 phút | Sơ đồ 3 máy, địa chỉ nhóm 239.255.5.1–3 + kênh điều khiển .4, cổng 5050/5051, nhận dạng M051, các trường gói ANNOUNCE / DISCOVER / DISCOVER_REPLY, các luồng | Người thiết kế giao thức |
| Demo chức năng | 3,0 phút | TC01 (3 máy nghe tổ hợp kênh khác nhau) → TC02 (rời kênh 2 khi đang phát rồi vào lại) → TC03 (RecvC vào sau, bỏ lỡ 3 gói) → TC05 (`/pin`, chờ 10 giây thấy bản lặp bị loại trùng, RecvB vào sau vẫn nhận) → TC06 (`/discover` thấy 2 nguồn phát) | Người viết module |
| Kiểm thử và số liệu | 1,5 phút | TC04 (gửi gói sai nhận dạng `M030` bị loại, ghi log) → TC07 (TTL 0/1, loopback, Wireshark) → TC08 (Clumsy 15%, bảng đếm mất) → TC10 (băng thông 1 vs 3 máy nhận) | Người kiểm thử |
| Kết luận | 0,5 phút | Điều làm được, chưa làm được, bài học (TTL=0 loopback nội bộ; gói cuối mất không phát hiện; card Wi-Fi setsockopt) | Một thành viên bất kỳ |

## 2. Trình bày tại lớp (10 phút)

### 2.1. Thiết kế (2 phút)

- Dùng sơ đồ trong `PROTOCOL.md` mục 2 và bảng trường gói mục 3.
- Nêu nhanh: 1 socket nhận 3 kênh, seq theo kênh, chống trùng theo messageId, DISCOVER multicast → trả lời unicast, cổng 5051 dự phòng.

### 2.2. Demo trực tiếp (5 phút)

Thứ tự chạy: TC01 → TC02 → TC05 → TC06 → TC04 → TC07 → TC08 (Clumsy 15%) → TC09 (kill Sender).

### 2.3. Thay đổi tại chỗ giảng viên có thể yêu cầu — chuẩn bị sẵn

| Yêu cầu | Cách xử lý nhanh |
|---|---|
| Đổi địa chỉ nhóm hoặc cổng | Sửa `src/bai08/protocol/Protocol.java`: `GROUP_PREFIX` (đổi số nhóm) và `MULTICAST_PORT` (nhớ sửa cổng 5051 tương ứng trong `UNICAST_REPLY_PORT`); build lại `scripts\build-javac.bat` hoặc Clean and Build; mở lại chương trình |
| Thêm một trường vào phần đầu gói | Sửa `AnnouncePacket` + `PacketCodec.encodeAnnounce/decodeAnnounce` (thêm byte/trường sau `flags`), tăng `HEADER_BYTES`; hai bên Sender/Receiver dùng chung `PacketCodec` nên khớp ngay |
| Đặt TTL = 0, đoán kết quả trước khi chạy | Dự đoán: gói không ra khỏi máy gửi; máy nhận cùng máy vẫn nhận được (loopback nội bộ); máy khác không nhận. Chạy `/ttl 0`, gửi thông báo, đối chiếu Wireshark (không thấy gói trên card mạng) |
| Bật mất gói 20% | Clumsy trên máy nhận: `udp.DstPort == 5050`, Drop, Chance 20%; hoặc `python scripts/tools/loss_sender.py --mcast-if <IP> --loss 20`; đọc `/list` để tính tỉ lệ mất thực tế |
| Tắt một máy nhận giữa chừng | Tắt cửa sổ Receiver B; máy A, C vẫn nhận bình thường; khi Sender gửi tiếp, B vào lại sẽ thấy bắt đầu từ seq mới và bỏ lỡ các gói trước khi vào |
| Một Receiver vào kênh khác | Gõ `/leave 2`, `/join 3` ngay trên cửa sổ Receiver đang chạy |

### 2.4. Vấn đáp (3 phút) — các ý chính cần nhớ

- **Băng thông:** multicast Sender gửi 1 bản/kênh bất kể số máy nhận; unicast tăng tuyến tính N. Ví dụ đo được: 20 thông báo × 3 kênh × 136 byte = 8.160 byte cho cả 1 và 3 máy nhận; 40 máy nếu unicast là 40 × 8.160 = 326.400 byte.
- **1 socket 3 kênh vs 3 socket:** 1 socket gọn, 1 luồng nhận, ít tài nguyên nhưng Java không cho biết địa chỉ đích của gói nên phải dựa vào trường `channel`; 3 socket tách bạch theo kênh nhưng tốn socket/luồng và phải bind cùng cổng 5050 với SO_REUSEADDR. Nhóm chọn 1 socket + trường `channel`.
- **TTL 0 và loopback (quan sát trên Windows):** TTL=0 không ra card mạng nhưng tới máy nhận cùng máy; loopback=off không chặn giao nội bộ cùng máy.
- **Mất gói cuối:** không phát hiện được nếu không có gói sau; muốn biết cần tín hiệu kết thúc hoặc gói định kỳ.
- **Sai nhận dạng:** kiểm tra 4 byte đầu trước khi giải mã; gói sai bị loại và ghi log, không ảnh hưởng seq/mất gói.
- **Sự cố đã gặp:** card Wi-Fi driver từ chối `IP_MULTICAST_IF` → cảnh báo và dùng card mặc định; cổng 5051 bận → cổng tạm ghi trong `replyPort`.
