# DEVLOG.md — Nhật ký phát triển BAI08-NHOM05 (BT01)

Ghi lại quá trình làm bài theo thứ tự thời gian (ngày 2026-12-23). Mỗi mục ghi việc đã làm, quyết định, lỗi gặp phải và cách kiểm chứng.

## 1. Đọc đề và chốt tham số (21:20 – 21:30)

- Đọc `BAI08-BTN-YeuCau.pdf` và `BAI08-BTN-HuongDan.pdf`.
- Xác định nhóm 05 làm **BT01**: công thức (2 số cuối mã nhóm % 5) + 1 = (05 % 5) + 1 = 1 → Bảng tin phát sóng nhiều kênh.
- Chốt tham số nhóm 05: kênh `239.255.5.1–3`, kênh điều khiển `239.255.5.4`, cổng multicast `5050`, cổng unicast `5051`, nhận dạng gói `M051`, TTL `1`, tỉ lệ mất gói giả lập `5% × ((05 mod 3) + 1) = 15%`.
- Yêu cầu bắt buộc của BT01: Sender phát ≥ 3 kênh; Receiver chọn card mạng, vào/rời kênh khi đang chạy, hiển thị kênh/IP/seq/nội dung, đếm gói mất theo kênh, loại bỏ + ghi log gói sai nhận dạng; nâng cao: ghim phát lặp 10 giây + chống trùng, DISCOVER qua kênh điều khiển + trả lời unicast, thí nghiệm TTL 0/1 và loopback.

## 2. Khung dự án NetBeans và Git (21:30 – 21:36)

- Tạo dự án **Java with Ant** của NetBeans 21: `nbproject/project.xml`, `nbproject/project.properties`, `manifest.mf`.
- Sinh `build.xml` và `nbproject/build-impl.xml` bằng XSLT gốc của NetBeans 21 (`build-impl.xsl`, `build.xsl` trong module `org-netbeans-modules-java-j2seproject`) từ `project.xml` → dự án mở/build trực tiếp trong NetBeans.
- `main.class=bai08.Main`, `javac.source=11`, `javac.target=11`, encoding UTF-8.
- Khởi tạo Git nhánh `main`, cấu hình danh tính commit của thành viên nhóm, remote `https://github.com/Theace-vip/BAI08-NHOM05.git`.
- `.gitignore`: bỏ `build/`, `dist/`, `nbproject/private/`, file PDF đề bài.

## 3. Thiết kế giao thức trước khi code (21:36 – 21:40)

- Viết `PROTOCOL.md` trước khi viết mã nguồn:
  - **ANNOUNCE (type 1)**, 33 byte đầu + nội dung UTF-8: magic `M051`, flags (bit 0 = ghim), channel, sourceId (8 byte), seq (theo từng kênh), timestamp, messageId, contentLength, content.
  - **DISCOVER (type 2)**, 8 byte: magic, type, flags, replyPort.
  - **DISCOVER_REPLY (type 3)**, 19 byte + danh sách kênh + tên: sourceId, multicastPort, channelCount, channels, name.
  - Sơ đồ thành phần, luồng, hướng gói multicast/unicast, lệnh người dùng, tùy chọn dòng lệnh, định dạng CSV log.
- Quyết định thiết kế chính:
  1. Một `MulticastSocket` nhận cho cả 3 kênh (tiết kiệm tài nguyên, một luồng nhận; xác định kênh bằng trường `channel` trong gói).
  2. `seq` riêng cho từng kênh để đếm mất theo kênh; `sourceId` ngẫu nhiên mỗi lần chạy Sender để phân biệt Sender mới/khởi động lại.
  3. Thông báo ghim lặp 10 giây giữ nguyên `messageId`, tăng `seq`; Receiver chống trùng theo `(kênh, sourceId, messageId)`.
  4. Receiver dùng cổng 5051 cho gói trả lời DISCOVER; nếu bận thì bind cổng tạm và ghi vào `replyPort`.

## 4. Cài đặt mã nguồn (21:40 – 21:46)

- `bai08.protocol`: `Protocol`, `PacketException`, `AnnouncePacket`, `DiscoverPacket`, `DiscoverReplyPacket`, `PacketCodec` (big-endian, kiểm tra M051/độ dài/trường).
- `bai08.util`: `CsvLog` (RFC 4180, UTF-8), `TimeUtil`.
- `bai08.net.NetUtils`: liệt kê card IPv4 đang bật + hỗ trợ multicast, chọn card theo `--iface` hoặc menu, bật/tắt loopback.
- `bai08.sender.SenderApp`: phát 3 kênh; `/pin` + scheduler 10 giây; `/unpin`, `/ttl`, `/loopback`, `/status`; luồng nghe DISCOVER trên `239.255.5.4:5050`, trả lời unicast bằng socket riêng; `--log` CSV.
- `bai08.receiver.ReceiverApp`: `/join`, `/leave`, `/list`, `/discover`; đếm nhận/mất/trùng/đến muộn theo kênh; log sai nhận dạng/sai định dạng; trạng thái nguồn theo `(kênh, sourceId)`; CSV.
- `bai08.Main`: menu Sender/Receiver khi không có tham số; tham số `sender|receiver` với `--iface`, `--ttl`, `--loopback`, `--name`, `--log`; đặt stdin/stdout UTF-8.
- Build bằng Ant bundled của NetBeans: `BUILD SUCCESSFUL`, tạo `dist/BAI08-NHOM05.jar`.

## 5. Kiểm thử thủ công và các lỗi đầu tiên (21:46 – 21:49)

- Smoke test nhiều tiến trình (1 Sender + 2 Receiver) trên `ethernet_32777` (172.30.160.1):
  - **Lỗi 1:** địa chỉ nhóm bị ghép thành `239.255.05.1` do nối chuỗi `"239.255." + "05" + "."`. **Sửa:** `GROUP_PREFIX = "239.255." + Integer.parseInt(GROUP_CODE) + "."` → `239.255.5.k`. Chạy lại: đúng `239.255.5.1–3`, kênh điều khiển `239.255.5.4`.
  - **Lỗi 2:** `setNetworkInterface` ném `Invalid argument: setsockopt` với card Wi-Fi `wireless_32771` (Intel AX211 trên máy ảo Hyper-V). Kiểm tra riêng: `joinGroup(addr, nif)` vẫn OK, chỉ `IP_MULTICAST_IF` của card Wi-Fi này bị driver từ chối; `ethernet_32777` và `loopback_0` hoạt động. **Sửa:** bọc `setNetworkInterface` trong try/catch, in cảnh báo và tiếp tục với card mặc định; kiểm thử trên `ethernet_32777`.
- Sau khi sửa: Sender phát 1 gói/kênh tới cả 3 kênh; RecvA nghe 1,2 chỉ nhận 1,2; RecvB nghe 2,3 chỉ nhận 2,3; `/list` đúng; `/discover` trả lời unicast hiển thị đúng nguồn; hai Receiver cùng máy: máy thứ hai tự dùng cổng tạm do 5051 bận.

## 6. Bộ kiểm thử cục bộ và tinh chỉnh (21:49 – 22:05)

- Viết `scripts/run-*.bat|sh`, `build-javac.*`; công cụ Python `send_wrong_id.py` (TC04), `loss_sender.py` (TC08); bộ chạy 10 kịch bản `scripts/tests/run_local_tests.py` tự lưu log + CSV + pcapng vào `logs/`.
- Lần chạy đầu: 37/44 kiểm tra PASS. Phân tích các mục FAIL:
  - Lỗi regex của chính bộ chạy (lấy nhầm nhóm IP thay vì nhóm seq): sửa `group(2)` → `group(3)`.
  - **TC07:** thực tế trên Windows, gói TTL=0 **không ra card mạng** nhưng máy nhận cùng máy **vẫn nhận được**; `loopback=off` cũng không chặn giao nội bộ cùng máy. Kiểm chứng bằng TShark: 9 gói bắt được trên card mạng đều có IP TTL = 1, không có gói TTL=0. Ghi nhận đây là hành vi nền tảng (không phải lỗi ứng dụng) và sửa tiêu chí kiểm tra theo đúng quan sát.
  - **TC08:** bộ phát bỏ 25/120 gói (20,8% thực tế do mẫu 40 gói/kênh, seed 5); Receiver phát hiện 23 gói mất: 2 gói mất ở seq 40 (gói cuối) không thể phát hiện vì không có gói sau; các gói mất liên tiếp được gộp chung 1 dòng `[MAT GOI]` nên 19 dòng có tổng 23 gói. Sửa tiêu chí kiểm tra tương ứng.
  - **TC10:** nội dung thực 103 byte (có ` #01`) → gói 136 byte → 60 gói × 136 = 8.160 byte payload, giống nhau cho 1 và 3 máy nhận. Sửa phép tính kỳ vọng.
- **TC06:** capture trên card mạng chỉ thấy gói DISCOVER multicast (unicast trả lời đi nội bộ nên không hiện trên card mạng); chuyển capture sang thiết bị loopback (`--tshark-device-discovery 9`) → thấy cả DISCOVER (5050→5050, 8 byte) và 2 gói trả lời unicast (→5051, 34 byte).
- Chạy lại toàn bộ: **46/46 kiểm tra PASS**, sinh `logs/LOCAL-TEST-SUMMARY.txt`.

## 7. Tài liệu và đóng gói (22:05 – ...)

- Viết `README.md` (hướng dẫn build NetBeans, chạy 3 máy, lệnh, xử lý sự cố), `TEST_PLAN.md` (10 kịch bản + kết quả + số liệu + lỗi & cách sửa), `logs/README.md`, `DEMO_SCRIPT.md`.
- Tạo báo cáo `BAI08-NHOM05.docx` và chuyển `BAI08-NHOM05.pdf` (mục 1.2–1.4 thiết kế giao thức; mục 2.1–2.3 kiểm thử, số liệu, trả lời câu hỏi phân tích).
- Commit theo Conventional Commits; đẩy lên kho Git của nhóm.

## 8. Bổ sung chế độ unicast qua Tailscale (2026-12-24)

- Yêu cầu mới: các máy ở mạng khác nhau (ở xa) vẫn dùng được, thông qua Tailscale. Tailscale không chuyển tiếp multicast nên thêm phương thức **unicast** (`--transport unicast|both`, `--peers`, `--port`): gói `M051` giữ nguyên, Sender gửi unicast tới IP Tailscale của từng Receiver, Receiver bind cổng unicast và không gọi `joinGroup`; `/discover` gửi unicast tới máy phát trong `--peers`; Sender nghe DISCOVER unicast ở cổng tương ứng. Card Tailscale được nhận diện tự động (`isTailscale`/`findTailscaleInterface`, bí danh `--iface tailscale`).
- **Phát hiện khi chạy thử:** socket unicast gửi tới cổng 5050 không tới được Java Receiver trên Windows vì dịch vụ hệ thống `CDPSvc` đang giữ UDP `0.0.0.0:5050`; multicast vẫn nhận bình thường. **Sửa:** chuyển kênh unicast sang cổng riêng `15050` (`Protocol.UNICAST_PORT`, đổi bằng `--port`).
- Kiểm chứng cục bộ (chưa có Tailscale trên máy phát triển): Python gửi ANNOUNCE unicast → Java Receiver nhận đủ 3 kênh; Python gửi DISCOVER unicast → Java Sender trả lời `M051` type 3 đúng tên; Java Sender + Java Receiver chế độ unicast cùng máy (hai cổng 15055/15050) nhận đủ 3 kênh và `/discover` thấy nguồn; chế độ multicast mặc định vẫn nhận đủ 3 kênh và `/discover` bình thường. Chạy lại trên 3 máy qua Tailscale thật cần nhóm thực hiện trước khi nộp.

## 9. Giao diện đồ họa và tách thư mục server/client (2026-12-24)

- Thêm giao diện Java Swing (`bai08.ui`) không dùng thư viện ngoài: `Theme`, `UiKit` (panel bo góc, nút chuyển sắc, nút bật/tắt dạng viên thuốc, badge, thẻ thống kê, ô nhập, combobox, thanh cuộn tối), `ConnectFrame`, `SenderFrame`, `ReceiverFrame`, `UiApp`.
- **Màn hình Kết nối** chạy trước khi vào ứng dụng: chọn Server/Client, phương thức Tailscale · Unicast / LAN · Multicast / Both, nhập IP Tailscale (`--peers`), cổng unicast (mặc định 15050), card mạng (tự động ưu tiên Tailscale) và tên máy phát; hiển thị trạng thái IP Tailscale `100.x` của máy.
- **Dashboard Server**: soạn thông báo phát 3 kênh, ghim/bỏ ghim, TTL, loopback, thẻ thống kê theo kênh, nhật ký. **Dashboard Client**: bật/tắt kênh, bảng tin dạng thẻ (màu kênh, nhãn GHIM/ĐẾN MUỘN), thống kê nhận/mất/trùng/muộn/sai M051/sai định dạng, nút Khám phá nguồn (DISCOVER), nhật ký.
- `SenderApp`/`ReceiverApp` được bổ sung API cho UI (`startServices`, `sendMessage`, `pinMessage`, `joinChannel`, `leaveChannel`, `discover`, listener log + message, getter trạng thái, `shutdown` gọi nhiều lần an toàn). Chế độ console cũ giữ nguyên; `Main` không có tham số → mở UI, có thêm `ui [server|client]` và `menu`.
- Tách thư mục bật riêng: `server/` (`run-server.bat|sh`, README) và `client/` (`run-client.bat|sh`, README).
- Tinh chỉnh sau khi chụp thử giao diện: `findTailscaleInterface` chỉ nhận card có IP `100.64.0.0/10` (tránh nhận nhầm card Tailscale chỉ có link-local 169.254 khi chưa đăng nhập); giảm padding/font thẻ thống kê để không cắt chữ ở sidebar; đẩy footer màn hình Kết nối xuống đáy thẻ.
- Kiểm chứng: build Ant thành công; script chụp ảnh (`Robot`) mở thật ConnectFrame (server/client), SenderFrame + ReceiverFrame ở chế độ unicast, gửi/nhận/ghim thật và lưu 4 ảnh kiểm tra; kiểm tra lại console multicast (3 kênh, DISCOVER, pin, status) và unicast (lọc kênh, DISCOVER) đều đạt.
- **Sửa lỗi mở project bằng NetBeans:** `nbproject/project.xml` thiếu phần tử bắt buộc `<test-roots>` (schema `j2se-project/3`) nên NetBeans báo `Error in project.xml: The content of element 'data' is not complete`. Đã thêm `<test-roots><root id="test.src.dir"/></test-roots>`, khai báo `test.src.dir=test` trong `project.properties` và tạo thư mục `test/`. Kiểm tra bằng XSD `j2se-project3.xsd` của NetBeans 21: `data XSD valid: True`; build Ant vẫn thành công.

## 10. Việc nhóm cần làm tiếp trước khi nộp (chưa làm được trên 1 máy)

1. Chạy lại các kịch bản trên **3 máy vật lý cùng LAN**, chụp ảnh có hostname/IP + đồng hồ (`TCxx-mayA/B/C.png`), lưu pcapng thật vào `logs/`; điền cột "Kết quả 3 máy" trong `TEST_PLAN.md`.
2. Chạy TC08 bằng **Clumsy 15%** (hoặc `tc netem loss 15%`) trên máy thật, 3 lần, ghi tỉ lệ mất thực tế đo từ số thứ tự; cập nhật bảng số liệu và nhận xét.
3. Quay **video demo** (hoặc chuẩn bị trình bày tại lớp) theo `DEMO_SCRIPT.md`; dán link Google Drive vào báo cáo.
4. Điền **lớp, họ tên, MSSV, tỉ lệ đóng góp** của các thành viên trong báo cáo (hiện có 1 dòng của Nguyễn Thiếu Bảo — 2380614494, các dòng khác để trống chờ điền).
5. Chạy thử trên máy khác (không phải máy phát triển) để kiểm tra card Wi-Fi/Ethernet thông thường; nếu gặp cảnh báo `Khong dat duoc card mang gui`, đổi card mạng hoặc dùng hotspot như README mục 8.

## 10. Hỗ trợ demo qua Tailscale (unicast)

- `scripts/tools/send_wrong_id.py` và `scripts/tools/loss_sender.py` thêm `--unicast-to ip[:port],...` (cổng mặc định `15050`) để demo TC04/TC08 khi các máy ở mạng khác nhau qua Tailscale; giữ nguyên chế độ multicast `--mcast-if`.
- Receiver ghi log gói sai nhận dạng đúng theo đường nhận: `SAI NHAN DANG UNICAST` hoặc `SAI NHAN DANG MULTICAST` (trước đây luôn ghi MULTICAST).
- `DEMO_SCRIPT.md` mục 3: kịch bản demo qua Tailscale (cổng 15050; 2 Receiver trên cùng máy dùng cổng 15050/15051; Sender phụ cho DISCOVER ở cổng 15060; Clumsy lọc `udp.DstPort == 15050` hoặc `loss_sender.py --unicast-to`); nêu rõ TTL/loopback và IGMP/multicast vẫn phải quay ở chế độ LAN.
- Đã kiểm chứng cục bộ (jar build lại tại thời điểm này): chạy Receiver `--transport unicast --port 15060`, gửi `send_wrong_id.py --unicast-to 127.0.0.1:15060` → 2 dòng `SAI NHAN DANG UNICAST`, 1 dòng `SAI DINH DANG`, `/list` sai nhận dạng = 2, sai định dạng = 1; `loss_sender.py --unicast-to 127.0.0.1:15060 --count 10 --loss 15 --seed 5` → Receiver nhận 8/7/9 và báo mất 2/3/1 theo kênh 1/2/3, khớp bộ phát.
- Rút gọn kịch bản demo Tailscale theo mô hình **1 Server + 2 Client**: A là Server; B mở 2 cửa sổ Receiver (cổng 15050/15051) và C mở 1 cửa sổ (cổng 15050); bỏ máy C2 và Sender phụ khỏi kịch bản chính. Cập nhật TC01/TC03/TC04/TC05/TC06/TC08 trong `DEMO_SCRIPT.md` mục 3 cho đúng mô hình này.
- Chỉnh kịch bản Tailscale về đúng **1 Server + 2 Client** không có cửa sổ phụ 15051: Server gửi 2 đích (`B:15050`, `C:15050`) × 3 kênh = 6 gói/thông báo (TB1–TB3 = 18 gói); TC03/TC05/TC08 dùng lại chính máy C (đóng/mở cổng 15050). Nếu cần đủ 3 Receiver mới mở thêm 1 cửa sổ Client và thêm đích vào peers (khi đó 9 gói/thông báo).
- Chuẩn hóa `DEMO_SCRIPT.md` mục 3.3 thành quy trình từng bước cho từng TC (TC01–TC10) theo mô hình 1 Server + 2 Client qua Tailscale: nêu rõ thao tác trên A/B/C, kết quả số gói cần thấy, bộ lọc Wireshark và ảnh cần chụp; TC07 ghi rõ chỉ chạy ở LAN multicast.
