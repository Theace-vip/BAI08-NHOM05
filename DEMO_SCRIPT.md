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

## 3. Demo qua Tailscale — mô hình 1 Server + 2 Client

> **Lưu ý:** Đề BT01 gốc yêu cầu multicast LAN (`239.255.5.1–3`). Tailscale không chuyển tiếp multicast, nên chế độ này là phần mở rộng cho các máy ở mạng khác nhau: gói `M051` và các kênh 1/2/3 giữ nguyên, nhưng truyền unicast trên cổng `15050`. **Riêng thí nghiệm TTL 0/1 + loopback và IGMP/multicast vẫn phải quay ở chế độ LAN** (nếu có 2 máy cùng Wi-Fi/hotspot) hoặc dùng kết quả kiểm thử LAN trong `logs/` và ghi rõ trong báo cáo.
>
> **Phân vai:** A = **1 Server** (máy phát); B và C = **2 máy Client**, mỗi máy mở 1 cửa sổ Client (cổng `15050`). Server chỉ gửi tới 2 đích là `B:15050` và `C:15050`.

### 3.1. Chuẩn bị

- 3 máy A, B, C đã đăng nhập cùng một tailnet; lấy IP bằng `tailscale ip -4` (`100.x.y.z`). Thử `ping <IP Tailscale máy kia>`.
- Firewall (CMD Admin) trên cả 3 máy: `netsh advfirewall firewall add rule name="BAI08-TS" dir=in action=allow protocol=UDP localport=15050,5051`
- Wireshark trên A/B lọc `udp.port == 15050` hoặc `udp.port == 5051` (DISCOVER/trả lời). Không có IGMP.

### 3.2. Kết nối UI (chọn Tailscale · Unicast)

| Máy | Vai trò | IP TAILSCALE | CỔNG UNICAST |
|---|---|---|---|
| A | Server · Máy phát (`Sender@May-A`) | `100.x.B:15050, 100.x.C:15050` | `15050` |
| B | Client · Máy nhận | `100.x.A:15050` | `15050` |
| C | Client · Máy nhận | `100.x.A:15050` | `15050` |

- Ô **Card mạng**: để `Tự động (ưu tiên Tailscale)` hoặc chọn card Tailscale (có thể mở danh sách để thấy NetworkInterface).
- Mỗi thông báo A gửi 3 kênh × 2 đích = **6 gói unicast**. TB1–TB3 = 18 gói.
- Đề yêu cầu "3 Receiver trên ít nhất 2 máy": mô hình 2 Client chỉ có 2 Receiver. Nếu cần quay đủ 3 Receiver, mở thêm **1 cửa sổ Client thứ hai** (trên A hoặc B, cùng cơ chế) và thêm đích đó vào ô IP TAILSCALE của Server. Không bắt buộc cho kịch bản chính.

### 3.3. Trình tự demo

| Bước | Thao tác trên Tailscale | Quan sát / chụp |
|---|---|---|
| TC01 | B bật Kênh 1, 2; C bật Kênh 1, 3. A phát TB1–TB3. | Mỗi cửa sổ nhận 6 gói (2 kênh × 3 thông báo); không hiện kênh lạ (C bỏ gói kênh 2 vì chưa vào kênh 2). Wireshark A: mỗi thông báo thành 2 đích × 3 kênh = **6 gói unicast**, TB1–TB3 = 18 gói |
| TC03 | Đóng C. Sau khi A phát xong TB3, mở lại C (cổng `15050`), bấm **Nghe tất cả**. A phát TB4. | C log `bắt đầu từ seq 4 → đã bỏ lỡ 3 gói`; nhận seq 4 ×3 kênh; MẤT = 0 |
| TC02 | B đang nghe 1, 2: A phát `Truoc khi roi` → B tắt **Kênh 2** → A phát `Sau khi roi` → B bật lại **Kênh 2** → A phát `Sau khi vao lai`. | Log rời/vào kênh; báo bỏ lỡ đúng số gói A phát lúc rời; không khởi động lại chương trình |
| TC04 | Chạy: `python scripts\tools\send_wrong_id.py --unicast-to 100.x.B:15050,100.x.C:15050` | B và C: SAI NHẬN DẠNG = 2, SAI ĐỊNH DẠNG = 1 (gói unicast tới từng máy nên không phụ thuộc kênh đã vào); log `SAI NHAN DANG UNICAST`; A phát tiếp vẫn nhận, MẤT = 0 |
| TC05 | A nhập nội dung ô **Ghim** → bấm **Ghim**. Chờ 10 giây. Đóng C, mở lại C (cổng `15050`), bật Kênh 1. | B: thẻ GHIM hiện 1 lần/kênh; sau 10 giây **TRÙNG** tăng, log `[TRUNG]`, không thêm thẻ mới; C (vào sau) nhận thẻ **GHIM** trong ≤10 giây. Xong bấm **Bỏ ghim** |
| TC06 | Trên C bấm **Khám phá nguồn** (chỉ có 1 Server). | Ô Nguồn phát hiện được có 1 dòng: `IP 100.x.A | Cong multicast 5050 | Kenh 1,2,3 | Ten: Sender@May-A`. Wireshark: DISCOVER unicast C→A:15050, reply unicast A→C:5051 |
| TC08 | Đóng C. Chạy console trên C: `scripts\run-receiver.bat --transport unicast --port 15050 --peers 100.x.A:15050 --iface <card>`, gõ `/join 1 2 3`. Bật Clumsy trên C: lọc `udp.DstPort == 15050`, Drop 15%, Start; A phát 20–40 thông báo; Stop. (Hoặc `python scripts\tools\loss_sender.py --unicast-to 100.x.C:15050 --count 40 --interval 0.1 --loss 15 --seed 5`.) Trên C gõ `/list`. | Bảng từng kênh Nhận/Mất/Trùng + tỉ lệ mất thực tế = (gửi − nhận)/gửi; ảnh Clumsy + `/list`; lưu ý gói mất ở seq cuối không phát hiện được |
| TTL/loopback | **Không demo được qua Tailscale unicast** (chỉ có ý nghĩa với multicast). Quay riêng ở LAN · Multicast theo mục 1 (TC07) nếu có 2 máy cùng LAN, hoặc dùng kết quả LAN trong `logs/`; ghi rõ trong báo cáo. | Ảnh Wireshark LAN + bảng quan sát 4 trường hợp |

> Nếu cần chứng minh DISCOVER trả về nhiều nguồn hoặc đủ 3 Receiver: mở tạm thêm 1 Receiver (cửa sổ Client thứ hai) và thêm đích vào peers của Server. Khi đó mỗi thông báo thành 9 gói (3 đích × 3 kênh). Không thuộc kịch bản chính 1 Server + 2 Client.

### 3.4. Câu hỏi băng thông — nói đúng khi demo Tailscale

- Ở LAN multicast: Sender gửi 1 bản/kênh, tổng byte không đổi khi thêm máy nhận (TC10: 60 gói / 8.160 byte cho cả 1 và 3 máy).
- Ở Tailscale unicast với 1 Server + 2 Client: A gửi riêng cho 2 đích (`B:15050`, `C:15050`), nên mỗi thông báo là 3 kênh × 2 đích = 6 gói (6 × cỡ gói byte); TB1–TB3 là 18 gói. Thêm đích thì tổng byte tăng tuyến tính theo số đích — đây là minh chứng cho câu hỏi so sánh multicast với unicast. Ghi cả hai số liệu vào báo cáo.
