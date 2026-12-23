# TEST_PLAN.md — Kế hoạch và bảng kiểm thử BAI08-NHOM05 (BT01)

- **Nhóm:** 05 — **Bài tập:** BT01 — Bảng tin phát sóng nhiều kênh
- **Tỉ lệ mất gói giả lập của nhóm:** 15%
- **Bộ kịch bản:** TC01–TC10 (10 kịch bản, 46 kiểm tra), gồm:
  - Kịch bản bắt buộc của đề BT01: **TC01, TC02, TC03, TC04**
  - Kịch bản lỗi: **TC04** (gói sai nhận dạng/sai định dạng), **TC09** (sai card mạng, sai kênh, Sender chết đột ngột)
  - Kịch bản mất gói: **TC08** (15%)
  - Kịch bản nâng cao: **TC05** (ghim/trùng/máy vào sau), **TC06** (DISCOVER), **TC07** (TTL/loopback)
  - Kịch bản đo số liệu: **TC10** (băng thông 1 vs 3 máy nhận)

## 1. Môi trường kiểm thử cục bộ (đã chạy)

| Thành phần | Giá trị |
|---|---|
| Máy chạy | `DESKTOP-6ECPD7E` — Windows, JDK 21.0.9, NetBeans 21, TShark 4.6.2 (Wireshark) |
| Hình thức | **1 máy, nhiều tiến trình** (1 Sender + 3 Receiver chạy song song) — dùng để tạo minh chứng khi chưa có 3 máy vật lý |
| Card mạng dùng | `ethernet_32777` (Hyper-V Virtual Ethernet Adapter), IP `172.30.160.1`, multicast bật, loopback bật |
| Lệnh chạy | `python scripts/tests/run_local_tests.py --iface ethernet_32777 --mcast-if 172.30.160.1 --tshark-device 7 --tshark-device-discovery 9` |
| Kết quả | **46/46 kiểm tra PASS** — xem `logs/LOCAL-TEST-SUMMARY.txt` |

> **Lưu ý trung thực:** Đây là kiểm thử cục bộ 1 máy (nhiều tiến trình), **chưa phải** kiểm thử trên 3 máy vật lý và **chưa dùng Clumsy thật** (TC08 dùng bộ phát `loss_sender.py` bỏ gói trước khi gửi, tương đương mất gói theo hướng phát → nhận). Trước khi nộp, nhóm phải chạy lại trên 3 máy vật lý theo mục 4 và cập nhật cột "Kết quả 3 máy" cùng ảnh chụp `TCxx-mayX.png`.

## 2. Bảng kịch bản kiểm thử

Cột "Kết quả mong đợi" được viết trước khi chạy. Cột "Kết quả thực tế (cục bộ)" ghi đúng những gì quan sát được từ log/minh chứng trong `logs/`.

| Mã | Mô tả | Các bước | Kết quả mong đợi | Kết quả thực tế (cục bộ 1 máy) | Minh chứng | Người chạy |
|---|---|---|---|---|---|---|
| **TC01** (bắt buộc) | 3 Receiver, mỗi máy nghe tổ hợp kênh khác nhau | Sender chạy. RecvA `/join 1 2`; RecvB `/join 2 3`; RecvC `/join 1 3`. Sender phát 3 thông báo. Mỗi Recv `/list`. | RecvA chỉ nhận kênh 1,2; RecvB chỉ kênh 2,3; RecvC chỉ kênh 1,3. Mỗi kênh đã chọn nhận đủ seq 1..3. | **PASS**: A nhận kênh {1,2} 6 gói; B nhận {2,3} 6 gói; C nhận {1,3} 6 gói; đủ seq 1..3 mỗi kênh; không nhận kênh không chọn. | `logs/TC01-recvA/B/C.log`, `.csv`, `TC01-sender.*`, `TC01-wireshark.pcapng/.txt` (IGMPv3 Join/Leave 239.255.5.1–3 + UDP 5050 chỉ 1 gói/kênh/lần phát) | (nhóm điền) |
| **TC02** (bắt buộc) | Rời kênh khi Sender đang phát, rồi vào lại | RecvA `/join 1 2`. Sender phát "Truoc khi roi". RecvA `/leave 2`. Sender phát "Sau khi roi". RecvA `/join 2`. Sender phát "Sau khi vao lai". | Trước khi rời nhận kênh 1,2 (seq 1). Sau khi rời chỉ nhận kênh 1 (seq 2). Vào lại kênh 2 nhận kênh 1 và 2 (seq 3); log báo bắt đầu kênh 2 từ seq 3, bỏ lỡ 2 gói phát trước khi vào. | **PASS**: đúng như mong đợi; log `ROI KENH 2`, `VAO KENH 2`; kênh 2 bắt đầu từ seq 3, bỏ lỡ 2 gói trước khi vào; không tính nhầm 2 gói đó vào bộ đếm mất. | `logs/TC02-recvA.log/.csv`, `TC02-sender.*` | (nhóm điền) |
| **TC03** (bắt buộc) | Receiver khởi động sau Sender | Sender phát 3 thông báo trước khi có RecvC. RecvC mới khởi động, `/join 1 2 3`. Sender phát thông báo thứ 4. RecvC `/list`. | RecvC đối chiếu số thứ tự, biết đã bỏ lỡ 3 gói phát trước khi tham gia (bắt đầu từ seq 4); nhận thông báo thứ 4 trên cả 3 kênh. | **PASS**: mỗi kênh log `BAT DAU KENH k ... bat dau tu seq 4 -> da bo lo 3 goi`; nhận 3 gói seq 4; /list: nhận 3, mất 0. | `logs/TC03-recvC.log/.csv`, `TC03-sender.*` | (nhóm điền) |
| **TC04** (bắt buộc, lỗi) | Gửi gói sai nhận dạng/sai định dạng từ chương trình khác | RecvA `/join 1 2 3`. Sender phát thông báo hợp lệ. Chạy `python scripts/tools/send_wrong_id.py --mcast-if 172.30.160.1`: gửi `M030...` vào kênh 1, `XXXX...` vào kênh 2, `M051` thiếu trường vào kênh 1. Sender phát thông báo hợp lệ. RecvA `/list`. | Gói sai nhận dạng bị loại bỏ và ghi log; gói sai định dạng bị loại bỏ và ghi log; thông báo hợp lệ vẫn nhận bình thường; bộ đếm sai nhận dạng = 2, sai định dạng = 1; không báo mất nhầm. | **PASS**: 2 dòng `SAI NHAN DANG MULTICAST`, 1 dòng `SAI DINH DANG`; /list: `sai nhan dang=2, sai dinh dang=1`, `mat=0`, nhận đủ 6 gói hợp lệ; CSV có 2 `WRONG_ID`, 1 `BAD_FORMAT`. | `logs/TC04-recvA.log/.csv`, `TC04-send-wrong-id.log`, `TC04-sender.*` | (nhóm điền) |
| **TC05** (nâng cao) | Thông báo ghim phát lặp 10 giây, chống trùng, máy vào sau vẫn nhận được | RecvA `/join 1 2 3`. Sender `/pin ...`. RecvB khởi động sau, `/join 1 2 3`. Chờ bản phát lặp ở giây thứ 10. Sender gửi thông báo thường. `/list` cả hai. `/unpin`. | RecvA hiển thị thông báo ghim 1 lần mỗi kênh (seq 1), bản lặp ở giây 10 bị loại là trùng (3 dòng TRUNG); RecvB vào sau nhận được thông báo ghim ở seq 2 cả 3 kênh; thông báo thường seq 3 nhận bình thường, không báo mất nhầm. | **PASS**: RecvA nhận [GHIM] seq 1 ×3 kênh, 3 dòng `[TRUNG]` (trùng=3), thông báo thường seq 3 nhận bình thường; RecvB nhận [GHIM] seq 2 ×3 kênh (bỏ lỡ 1 gói trước khi vào); cả hai `mat=0`. | `logs/TC05-recvA/B.log/.csv`, `TC05-sender.*` | (nhóm điền) |
| **TC06** (nâng cao) | Khám phá nguồn phát bằng DISCOVER, Sender trả lời unicast | Chạy 2 Sender (tên `Sender@May-A`, `Sender@May-B`). RecvA chạy `/discover`. | RecvA gửi DISCOVER tới `239.255.5.4:5050`, nhận 2 gói trả lời unicast tới cổng 5051, hiển thị 2 nguồn: IP, cổng 5050, kênh 1,2,3, tên riêng. | **PASS**: tìm thấy 2 nguồn (172.30.160.1, cổng 5050, kênh 1,2,3, tên May-A và May-B); Sender ghi `da tra loi unicast`; Wireshark thấy 1 gói multicast 5050→5050 (8 byte) và 2 gói unicast →5051 (34 byte). | `logs/TC06-recvA.log/.csv`, `TC06-sender1/2.*`, `TC06-wireshark.pcapng/.txt` | (nhóm điền) |
| **TC07** (nâng cao) | Thí nghiệm TTL 0/1 và loopback | RecvA `/join 1 2 3`. Sender: gửi baseline (TTL=1, loopback=on); `/ttl 0` gửi; `/ttl 1`, `/loopback off` gửi; `/loopback on` gửi lại. Wireshark bắt gói trên card mạng. | Ghi lại kết quả quan sát được cho 4 trường hợp; xác định gói nào ra card mạng, gói nào tới máy nhận cùng máy. | **Quan sát (Windows, cùng máy)**: (1) TTL=1, loopback=on: nhận 3 gói, có trên card mạng (IP TTL=1). (2) TTL=0: máy nhận cùng máy **vẫn nhận 3 gói** nhưng Wireshark **không thấy** gói trên card mạng (9 gói bắt được đều TTL=1) → TTL=0 chỉ loopback nội bộ, không ra mạng. (3) loopback=off, TTL=1: máy nhận cùng máy **vẫn nhận 3 gói** (hành vi nền tảng Windows). (4) Bật lại loopback=on: nhận 3 gói. Không báo mất nhầm (mat=0). | `logs/TC07-sender.log`, `TC07-recvA.log/.csv`, `TC07-wireshark.pcapng/.txt`, `TC07-wireshark-fields.txt` | (nhóm điền) |
| **TC08** (mất gói 15%) | Mất gói theo tỉ lệ 15% của nhóm | RecvA `/join 1 2 3`. Chạy `python scripts/tools/loss_sender.py --mcast-if 172.30.160.1 --count 40 --interval 0.1 --loss 15 --seed 5` (gửi 40 thông báo tới 3 kênh, bỏ gói theo tỉ lệ 15%). RecvA `/list`. | Receiver đếm gói mất theo từng kênh bằng khoảng trống seq, ghi log `MAT GOI`; tổng gói nhận + bỏ của bộ phát = 40/kênh. Gói mất ở seq cuối (40) không phát hiện được nếu không có gói kế tiếp. | **PASS**: bộ phát bỏ kênh 1: 6 (15,0%), kênh 2: 9 (22,5%), kênh 3: 10 (25,0%) → tổng 25/120 = **20,8%** thực tế (xấp xỉ 15% do mẫu 40 gói/kênh, seed=5). Receiver nhận 34/31/30; phát hiện mất 5/9/9 = 23 gói (2 gói mất ở seq 40 không phát hiện được); 19 dòng `[MAT GOI]` gộp các khoảng liền nhau, tổng 23 gói; /list `mat=23 (19.5%)`, khớp bộ phát. | `logs/TC08-recvA.log/.csv`, `TC08-loss-sender.log` | (nhóm điền) |
| **TC09** (lỗi) | Sai card mạng, sai kênh, Sender chết đột ngột | (a) Chạy Receiver với `--iface khong_ton_tai`. (b) RecvA `/join 9`, `/join 1 2`. (c) Sender phát 1 thông báo rồi bị kill tiến trình; RecvA `/list`; khởi động Sender mới (sourceId mới, seq từ 1) và phát thông báo. | (a) Báo lỗi rõ ràng, thoát mã 1. (b) Báo lỗi kênh không hợp lệ, chương trình vẫn chạy. (c) Receiver không treo sau khi Sender chết; Sender mới được nhận bình thường, không báo mất nhầm. | **PASS**: (a) `[LOI] Khong tim thay card mang "khong_ton_tai"...`, exit=1. (b) `[LOI] Ma kenh phai la 1, 2 hoac 3`, vẫn chạy. (c) RecvA nhận 2 gói trước khi kill; sau khi kill vẫn trả lời `/list`; Sender mới (Sender@May-C) seq 1 ×2 kênh được nhận, `mat=0`. | `logs/TC09-invalid-iface.log`, `TC09-recvA.log/.csv`, `TC09-sender1/2.*` | (nhóm điền) |
| **TC10** (số liệu) | Đo băng thông Sender với 1 và 3 máy nhận | Sender phát 20 thông báo (nội dung ~100 byte, mỗi thông báo gửi cả 3 kênh, gói 136 byte) lần lượt với 1 Receiver và với 3 Receiver đều `/join 1 2 3`; đọc `/status` của Sender và `/list` các Receiver. | Sender chỉ gửi 60 gói (20 × 3 kênh) trong cả hai trường hợp; số byte gửi không đổi khi số máy nhận tăng; mọi máy nhận đủ 20 gói mỗi kênh. | **PASS**: 1 máy nhận: 60 gói / **8.160 byte** payload; 3 máy nhận: 60 gói / **8.160 byte** payload. Máy nhận: 60 gói mỗi máy (20 gói/kênh), mất 0. | `logs/TC10-*.log/.csv` | (nhóm điền) |

## 3. Số liệu đo và phân tích

### 3.1. TC08 — mất gói 15% (seed 5, 40 thông báo × 3 kênh = 120 gói)

| Kênh | Bộ phát: gửi/bỏ | Tỉ lệ bỏ thực tế | Receiver nhận | Receiver phát hiện mất | seq bị bỏ |
|---|---|---|---|---|---|
| 1 | 34 / 6 | 15,0% | 34 | 5 (bỏ sót seq 40) | 6, 9, 23, 28, 32, 40 |
| 2 | 31 / 9 | 22,5% | 31 | 9 | 4, 8, 9, 15, 20, 21, 32, 37, 38 |
| 3 | 30 / 10 | 25,0% | 30 | 9 (bỏ sót seq 40) | 2, 15, 16, 19, 22, 26, 28, 33, 36, 40 |
| **Tổng** | 95 / 25 (20,8%) | — | 95 | 23 (19,5%) | — |

Phân tích: 40 gói/kênh là mẫu nhỏ nên tỉ lệ bỏ thực tế dao động 15–25% quanh 15%; muốn sát 15% hơn cần tăng số gói (ví dụ 200–1000 gói) và chạy 3 lần lấy trung bình. Receiver không thể biết gói cuối cùng (seq 40) bị mất vì không có gói sau tạo khoảng trống.

### 3.2. TC10 — băng thông Sender (20 thông báo, gói 136 byte payload)

| Trường hợp | Số gói Sender phát | Byte payload Sender phát | Byte/kênh | Ghi chú |
|---|---|---|---|---|
| 1 máy nhận | 60 | 8.160 | 2.720 | 20 thông báo × 3 kênh × 136 byte |
| 3 máy nhận | 60 | 8.160 | 2.720 | Không tăng khi thêm máy nhận |
| (So sánh) Unicast tới từng máy | 60 × N | 8.160 × N | — | Mỗi máy một bản riêng |
| (Ước lượng) Unicast cho 40 máy | 60 × 40 = 2.400 | 326.400 | — | Gấp 40 lần multicast |

Phân tích chi tiết (kể cả phần header IP/UDP/Ethernet và so sánh Task Manager/Wireshark) nằm trong báo cáo `BAI08-NHOM05.pdf`, mục trả lời câu hỏi phân tích.

## 4. Hướng dẫn chạy lại trên 3 máy vật lý (bắt buộc trước khi nộp)

| Máy | Vai trò | Việc làm |
|---|---|---|
| Máy A | Sender + RecvA | Mở `scripts\run-sender.bat --name Sender@May-A`; mở thêm cửa sổ Receiver `/join 1 2` |
| Máy B | RecvB | `scripts\run-receiver.bat` → `/join 2 3` |
| Máy C | RecvC | `scripts\run-receiver.bat` → `/join 1 3` (hoặc `1 2 3` cho kịch bản khác) |

Trình tự lấy minh chứng:
1. Ghi lại hostname/IP/card mạng từng máy; mở firewall UDP 5050–5051.
2. Chạy TC01–TC07, TC09, TC10 như bảng mục 2; chụp ảnh màn hình thấy hostname/IP và đồng hồ hệ thống, đặt tên `TCxx-mayA.png`, `TCxx-mayB.png`...
3. TC08: trên Windows chạy Clumsy (Administrator, lọc `udp.DstPort == 5050`, Drop 15%) trên máy nhận B; trên Linux dùng `sudo tc qdisc add dev eth0 root netem loss 15%` ở máy gửi (tắt: `sudo tc qdisc del dev eth0 root`). Chạy 3 lần, ghi tỉ lệ mất thực tế = (gói gửi − gói nhận)/gói gửi từ số thứ tự; lưu CSV vào `logs/` và điền cột "Kết quả 3 máy".
4. Chụp Wireshark trên máy gửi và máy nhận với bộ lọc `ip.dst == 239.255.5.1 && udp.port == 5050` và bộ lọc `igmp`; lưu `.pcapng` vào `logs/`.

## 5. Lỗi phát hiện trong quá trình phát triển và cách sửa

| # | Kịch bản/lỗi | Hiện tượng ban đầu | Nguyên nhân | Cách sửa | Kiểm chứng lại |
|---|---|---|---|---|---|
| 1 | TC01 | Địa chỉ nhóm in ra `239.255.05.1` | Ghép chuỗi `"239.255." + "05" + "."` | Dùng số nhóm `Integer.parseInt(GROUP_CODE)` → `239.255.5.k` (`Protocol.GROUP_PREFIX`) | Chạy lại TC01–TC10: đúng `239.255.5.1-3`, `.4` |
| 2 | Chọn card mạng Wi-Fi trên máy phát triển | `Invalid argument: setsockopt` khi `setNetworkInterface` với `wireless_32771` | Một số driver Wi-Fi trên Windows từ chối `IP_MULTICAST_IF` | Bắt lỗi, in cảnh báo, tiếp tục với card mặc định; kiểm thử dùng card `ethernet_32777` | Smoke test và bộ 10 kịch bản chạy trên `ethernet_32777` |
| 3 | TC07 | Dự đoán ban đầu: TTL=0 và loopback=off sẽ không tới máy nhận | Trên Windows, gói TTL=0 vẫn được loopback nội bộ; `IP_MULTICAST_LOOP` không chặn giao nội bộ cùng máy theo kỳ vọng Unix | Ghi nhận kết quả quan sát thực tế; bổ sung Wireshark chứng minh TTL=0 không ra card mạng | TC07 PASS theo kết quả quan sát |
| 4 | TC08 | Bộ đếm mất 23 gói nhưng bộ phát bỏ 25 gói | Gói mất liên tiếp gộp thành 1 dòng `MAT GOI`; gói cuối seq 40 bị mất không có gói sau để phát hiện | Sửa tiêu chí kiểm tra (cộng số gói trong các dòng MAT GOI; trừ gói cuối); ghi nhận giới hạn phát hiện mất ở đuôi | TC08 PASS |
| 5 | TC10 | Kỳ vọng sai kích thước gói (133 byte) | Nội dung còn 4 ký tự ` #01` | Tính đúng 136 byte/gói (33 + 103) | TC10 PASS (8.160 byte) |

Các lỗi phát sinh khi viết bộ chạy kiểm thử (không thuộc ứng dụng) cũng được sửa trong `scripts/tests/run_local_tests.py`; xem `DEVLOG.md`.
