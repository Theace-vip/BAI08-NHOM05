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

### 3.1. Chuẩn bị chung

- 3 máy A, B, C đã đăng nhập cùng một tailnet; lấy IP bằng `tailscale ip -4` (`100.x.y.z`). Thử `ping <IP Tailscale máy kia>`.
- Firewall (CMD Admin) trên cả 3 máy: `netsh advfirewall firewall add rule name="BAI08-TS" dir=in action=allow protocol=UDP localport=15050,5051`
- Wireshark trên A (card Tailscale) lọc `udp.port == 15050` hoặc `udp.port == 5051` (DISCOVER/trả lời). Không có IGMP.
- Ô **Card mạng**: để `Tự động (ưu tiên Tailscale)` hoặc chọn card Tailscale.
- Mỗi thông báo A gửi 3 kênh × 2 đích = **6 gói unicast**.
- Đề yêu cầu "3 Receiver trên ít nhất 2 máy": mô hình 2 Client chỉ có 2 Receiver. Nếu cần quay đủ 3 Receiver, mở thêm **1 cửa sổ Client thứ hai** (trên A hoặc B) và thêm đích đó vào ô IP TAILSCALE của Server (khi đó mỗi thông báo = 9 gói). Không bắt buộc cho kịch bản chính.

### 3.2. Kết nối UI cố định (chọn Tailscale · Unicast)

| Máy | Vai trò | IP TAILSCALE | CỔNG UNICAST |
|---|---|---|---|
| A | Server · Máy phát (`Sender@May-A`) | `100.x.B:15050, 100.x.C:15050` | `15050` |
| B | Client · Máy nhận | `100.x.A:15050` | `15050` |
| C | Client · Máy nhận | `100.x.A:15050` | `15050` |

**Quy ước chạy mỗi TC:** nếu muốn số thứ tự bắt đầu lại từ seq 1, đóng rồi mở lại cả A, B, C trước mỗi TC (A giữ nguyên ô peers). **Không đóng A giữa chừng TC03 và TC05.** Mỗi TC nên chụp màn hình có hostname/IP + đồng hồ.

### 3.3. Quy trình từng bước các TC

#### TC01 — Hai Client nghe tổ hợp kênh khác nhau (bắt buộc)

1. Mở A (Server), B (Client), C (Client) theo bảng 3.2.
2. Trên B: bật **Kênh 1**, **Kênh 2**; tắt **Kênh 3**.
3. Trên C: bật **Kênh 1**, **Kênh 3**; tắt **Kênh 2**.
4. Trên A: phát lần lượt 3 nội dung khác nhau `TB1`, `TB2`, `TB3` (mỗi lần bấm **Phát tới 3 kênh** 1 lần).
5. Quan sát:
   - B: **ĐÃ NHẬN = 6** (kênh 1: 3 gói, kênh 2: 3 gói, seq 1–3), không có kênh 3; MẤT = 0, TRÙNG = 0.
   - C: **ĐÃ NHẬN = 6** (kênh 1: 3 gói, kênh 3: 3 gói, seq 1–3), không có kênh 2; MẤT = 0, TRÙNG = 0.
   - A: **TỔNG GÓI = 18**.
   - Wireshark A, lọc `udp.port == 15050 && ip.src == 100.x.A && udp.dstport == 15050`: **18 gói** (9 gói tới B, 9 gói tới C).
6. Chụp 3 cửa sổ A, B, C + Wireshark.

#### TC02 — Rời kênh khi Sender đang phát rồi vào lại (bắt buộc)

1. Mở A, B, C theo bảng 3.2. B bật **Kênh 1, 2**; C bật **Kênh 1, 3**.
2. A phát `Truoc khi roi` → B nhận kênh 1 và 2 (2 gói, seq 1).
3. Trên B: tắt **Kênh 2** (log `ROI KENH 2`).
4. A phát `Sau khi roi` → B chỉ nhận kênh 1 (1 gói, seq 2).
5. Trên B: bật lại **Kênh 2** (log `VAO KENH 2`).
6. A phát `Sau khi vao lai` → B nhận kênh 1 và 2 (seq 3). Log B có dòng `[BAT DAU KENH 2] ... bat dau tu seq 3 -> da bo lo 2 goi phat truoc khi tham gia`.
7. Quan sát: B **ĐÃ NHẬN = 5** (kênh 1: 3 gói; kênh 2: 2 gói là seq 1 và seq 3), **MẤT = 0**; A **TỔNG GÓI = 18**; C nhận đủ 6 gói (kênh 1, 3).
8. Chụp log B (ROI/VAO + seq 3) và A.

#### TC03 — Receiver vào sau, đối chiếu seq (bắt buộc)

1. Mở A, B, C theo bảng 3.2. B và C đều bật **Kênh 1, 2, 3** (hoặc **Nghe tất cả**).
2. A phát `TB1`, `TB2`, `TB3` → B và C nhận đủ seq 1–3 mỗi kênh.
3. **Đóng hẳn cửa sổ C** (bấm X). Không đóng/không khởi động lại A.
4. Mở lại cửa sổ C: Client, Tailscale · Unicast, IP `100.x.A:15050`, cổng `15050`, bấm **Kết nối →**, rồi bật **Kênh 1, 2, 3** (hoặc **Nghe tất cả**).
5. A phát thông báo thứ 4 `TB4` (`Thong bao 4`) — bấm **Phát tới 3 kênh** 1 lần.
6. Quan sát trên C:
   - Log có 3 dòng: `[BAT DAU KENH 1/2/3] Nguon 100.x.A bat dau tu seq 4 -> da bo lo 3 goi phat truoc khi tham gia`.
   - Hiện TB4 với seq 4 trên cả 3 kênh; **ĐÃ NHẬN = 3**, **MẤT = 0**, **TRÙNG = 0**.
   - Wireshark A, lọc `udp.port == 15050 && ip.src == 100.x.A && ip.dst == 100.x.C`: thấy 3 gói của TB4 (cả quá trình là 12 gói: TB1–TB4 × 3 kênh).
7. Chụp C (log + các thẻ) và A (log phát TB4).

#### TC04 — Gói sai nhận dạng/sai định dạng từ chương trình khác (bắt buộc)

1. Mở A, B, C theo bảng 3.2. B và C bật **Kênh 1, 2, 3**.
2. A phát `Truoc loi` → B và C nhận bình thường (mỗi máy 3 gói).
3. Trên A (hoặc máy trong tailnet có mã nguồn), mở terminal tại thư mục dự án, chạy:
   `python scripts\tools\send_wrong_id.py --unicast-to 100.x.B:15050,100.x.C:15050`
4. Quan sát trên B và C:
   - Log có 2 dòng `SAI NHAN DANG UNICAST` và 1 dòng `SAI DINH DANG`.
   - Thẻ **SAI NHẬN DẠNG M051 = 2**, **SAI ĐỊNH DẠNG = 1**; không thêm bản tin mới; **MẤT = 0**.
5. A phát `Sau loi` → B và C vẫn nhận bình thường.
6. Wireshark A, lọc `udp.port == 15050 && (frame contains "M030" || frame contains "XXXX" || (frame contains "M051" && udp.length < 41))`: thấy 3 gói lạ gửi tới mỗi máy (M030 28 byte, XXXX 15 byte, M051 10 byte payload).
7. Chụp log/thẻ của B hoặc C, cửa sổ terminal của tool, Wireshark.

#### TC05 — Ghim lặp 10 giây, chống trùng, máy vào sau vẫn nhận (nâng cao)

1. Mở A và B theo bảng 3.2; B bật **Kênh 1, 2, 3**. **Để C đóng** (chưa mở).
2. Trên A: nhập nội dung `Ghim 10 giay` vào ô **Thông báo ghim** → bấm **Ghim**.
3. Quan sát B: nhận thẻ **[GHIM]** seq 1 trên cả 3 kênh; **ĐÃ NHẬN = 3**, MẤT = 0, TRÙNG = 0.
4. Chờ 10 giây: B nhận bản lặp seq 2 → không thêm thẻ mới, **TRÙNG tăng lên 3**, log có 3 dòng `[TRUNG]`.
5. Mở C theo bảng 3.2, bật **Kênh 1, 2, 3**. Trong vòng 10 giây tiếp theo C nhận bản lặp seq 3: thẻ **[GHIM]** hiện trên cả 3 kênh; log C `bat dau tu seq 3 -> da bo lo 2 goi phat truoc khi tham gia`; C **ĐÃ NHẬN = 3**, MẤT = 0.
6. Trên A bấm **Bỏ ghim** (dừng lặp).
7. (Tùy chọn) A phát `Thuong sau ghim` → B và C nhận bình thường.
8. Quan sát: B không nhận thêm bản GHIM trùng nào ngoài các lần lặp đã thấy (TRÙNG tăng 3 mỗi lần lặp; nếu B ở lại cả 2 lần lặp thì TRÙNG = 6); C (vào sau) vẫn nhận được GHIM. Chụp B (TRÙNG) và C (GHIM).

#### TC06 — Khám phá nguồn bằng DISCOVER (nâng cao)

1. A đang chạy Server; B hoặc C đang chạy Client và đã kết nối.
2. Trên C (hoặc B) bấm **Khám phá nguồn** (console: gõ `/discover`).
3. Quan sát: ô **Nguồn phát hiện được** hiện 1 dòng dạng
   `IP 100.x.A | Cong multicast 5050 | Kenh 1,2,3 | Ten: Sender@May-A` (vì kịch bản chỉ có 1 Server).
4. Wireshark trên A, lọc `udp.port == 15050 || udp.port == 5051`: thấy 1 gói DISCOVER unicast `C → A:15050` và 1 gói trả lời unicast `A → C:5051` (nếu cổng 5051 bận, Receiver dùng cổng tạm và ghi trong `replyPort`/log).
5. Chụp ô nguồn phát hiện được + Wireshark.

> Nếu cần chứng minh DISCOVER trả về nhiều nguồn: mở tạm thêm 1 Sender phụ ở cổng `15060` (không thuộc kịch bản chính 1 Server + 2 Client).

#### TC07 — TTL 0/1 và loopback (nâng cao, chỉ chạy ở LAN · Multicast)

**Không demo được qua Tailscale unicast.** Nếu có 2 máy cùng LAN (hoặc dùng kết quả LAN trong `logs/TC07-*`):

1. Chuyển cả 3 máy sang **LAN · Multicast**, cổng 5050; mở firewall UDP 5050–5051. Máy A mở Sender và thêm 1 cửa sổ Receiver trên A (`/join 1 2 3`); B mở Receiver (`/join 1 2 3`).
2. A gửi `Baseline` (TTL=1, Loopback: Bật) → RecvA và B nhận 3 gói; Wireshark A thấy gói TTL=1 trên card mạng.
3. Trên A gõ `/ttl 0`, gửi `TTL0` → RecvA (cùng máy) vẫn nhận 3 gói, nhưng Wireshark A **không thấy** gói trên card mạng; B không nhận.
4. Gõ `/ttl 1`, `/loopback off`, gửi `LoopOff` → RecvA vẫn nhận 3 gói (hành vi Windows); B nhận.
5. Gõ `/loopback on`, gửi `LoopOn` → RecvA và B nhận 3 gói.
6. Chụp Wireshark LAN (lọc `udp.port == 5050 && ip.dst >= 239.255.5.1 && ip.dst <= 239.255.5.3`, xem trường TTL) + bảng 4 trường hợp.

#### TC08 — Mất gói 15% (bắt buộc có kịch bản mất gói)

1. Mở A (Server, peers `100.x.B:15050, 100.x.C:15050`). **Đóng cửa sổ UI của C**; B có thể để mở.
2. Trên C mở terminal tại thư mục dự án, chạy Receiver console (lấy tên card Tailscale từ log UI, ví dụ `iftype53_32768`):
   `scripts\run-receiver.bat --transport unicast --port 15050 --peers 100.x.A:15050 --iface <card Tailscale>`
   rồi gõ `/join 1 2 3`.
3. Chọn 1 trong 2 cách gây mất gói:
   - **Cách A — Clumsy (mất gói thật, nên dùng để quay):** trên C mở Clumsy (Run as administrator), lọc `udp.DstPort == 15050`, chọn **Drop**, **15%**, bấm **Start**. Trên A phát 20–40 thông báo (mỗi nội dung bấm **Phát tới 3 kênh** 1 lần). Xong bấm **Stop** trên Clumsy.
   - **Cách B — bộ phát mô phỏng:** trên A chạy
     `python scripts\tools\loss_sender.py --unicast-to 100.x.C:15050 --count 40 --interval 0.1 --loss 15 --seed 5`
4. Trên C gõ `/list` để xem bảng từng kênh: Nhận / Mất / Trùng / % mất; log có các dòng `[MAT GOI]` theo khoảng trống seq.
5. Quan sát: tỉ lệ mất thực tế = (gói gửi − gói nhận)/gói gửi; lưu ý gói mất ở seq cuối không phát hiện được nếu không có gói sau. Chạy 3 lần, ghi số liệu, chụp Clumsy + `/list` và lưu log/CSV.
6. Trên A nhớ bấm **Bỏ ghim** nếu đang ghim; đóng Clumsy sau khi xong.

#### TC09 — Xử lý lỗi (sai card, sai kênh, Sender chết đột ngột)

1. **Sai card mạng:** trên C chạy
   `scripts\run-receiver.bat --transport unicast --port 15050 --peers 100.x.A:15050 --iface khong_ton_tai`
   → phải báo `[LOI] Khong tim thay card mang "khong_ton_tai"...` và thoát với mã 1.
2. **Sai kênh:** trong Receiver console gõ `/join 9` → báo `Ma kenh phai la 1, 2 hoac 3`, chương trình vẫn chạy; gõ `/join 1 2` để vào kênh hợp lệ.
3. **Sender chết đột ngột:** A phát 1 thông báo; đóng hẳn cửa sổ A (kill). B/C vẫn chạy và `/list` vẫn trả lời. Mở lại A (cùng peers, cùng tên), phát `Sau restart` → B/C nhận nguồn mới seq 1 bình thường, **MẤT = 0**, không treo.
4. Chụp log lỗi và màn hình sau khi mở lại A.

#### TC10 — Đo băng thông multicast và unicast (số liệu)

1. Chuẩn bị nội dung dài khoảng 100 byte (gói M051 khoảng 136 byte payload). Bật cả B và C **Kênh 1, 2, 3**.
2. **Unicast 1 đích:** mở A với peers chỉ `100.x.B:15050`; phát 20 thông báo; đọc **TỔNG GÓI / TỔNG BYTE** của A (dự kiến 60 gói / 8.160 byte). B nhận 60 gói (20 gói/kênh), C nhận 0.
3. **Unicast 2 đích:** đóng A, mở lại với peers `100.x.B:15050, 100.x.C:15050`; phát 20 thông báo; đọc TỔNG GÓI / TỔNG BYTE của A (dự kiến **120 gói / 16.320 byte**); mỗi B, C nhận 60 gói.
4. So sánh với **LAN multicast** đã đo: 1 máy nhận = 60 gói / 8.160 byte; 3 máy nhận vẫn 60 gói / 8.160 byte (không đổi theo số máy nhận) → kết luận unicast tăng tuyến tính theo số đích.
5. Ghi số liệu vào báo cáo. (Nếu muốn đủ 3 máy nhận như đề, dùng kết quả LAN trong `logs/TC10-*` hoặc thêm đích thứ ba như ghi chú 3.1.)

### 3.4. Câu hỏi băng thông — nói đúng khi demo Tailscale

- Ở LAN multicast: Sender gửi 1 bản/kênh, tổng byte không đổi khi thêm máy nhận (TC10: 60 gói / 8.160 byte cho cả 1 và 3 máy).
- Ở Tailscale unicast với 1 Server + 2 Client: A gửi riêng cho 2 đích (`B:15050`, `C:15050`), nên mỗi thông báo là 3 kênh × 2 đích = 6 gói (6 × cỡ gói byte); TB1–TB3 là 18 gói. Thêm đích thì tổng byte tăng tuyến tính theo số đích — đây là minh chứng cho câu hỏi so sánh multicast với unicast. Ghi cả hai số liệu vào báo cáo.
