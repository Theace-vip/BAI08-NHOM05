# BAI08-NHOM05 — Bảng tin phát sóng nhiều kênh (BT01, UDP Multicast)

- **Nhóm:** 05 — **Bài tập:** BT01 (công thức (05 % 5) + 1 = 1)
- **Ngôn ngữ:** Java SE 11+ (`MulticastSocket`, `DatagramPacket`; giao diện console có định dạng rõ ràng)
- **Dự án NetBeans:** Java with Ant (đã tạo bằng NetBeans 21, mở trực tiếp bằng `File → Open Project`)

## 1. Tham số nhóm 05 (theo đề bài)

| Tham số | Giá trị |
|---|---|
| Nhận dạng gói | `M051` (M + 05 + phiên bản 1) |
| Kênh bảng tin | `239.255.5.1`, `239.255.5.2`, `239.255.5.3` |
| Kênh điều khiển (DISCOVER) | `239.255.5.4` |
| Cổng multicast | `5050` |
| Cổng unicast phản hồi DISCOVER | `5051` (nếu bận thì dùng cổng tạm, ghi trong gói DISCOVER) |
| Cổng unicast qua Tailscale/VPN | `15050` (đổi được bằng `--port`) |
| TTL mặc định | `1` (thí nghiệm: 0 và 1) |
| Chu kỳ phát lặp thông báo ghim | `10 giây` |
| Tỉ lệ mất gói giả lập của nhóm | `15%` = 5% × ((05 mod 3) + 1) |

Đặc tả gói tin chi tiết: [PROTOCOL.md](PROTOCOL.md).

## 2. Yêu cầu môi trường

- **Java SE 11 trở lên** (đã kiểm thử với JDK 21), lệnh `java` có trong `PATH`.
- **NetBeans 21** (Java with Ant) để mở/build dự án, hoặc dùng `scripts/build-javac.bat|sh` nếu máy không có NetBeans/Ant.
- **3 máy** cho demo chính thức: 1 máy Sender, 2 máy Receiver trở lên. Có thể cùng mạng LAN, hoặc ở các mạng khác nhau (4G, Wi-Fi nhà, Wi-Fi trường) nếu cài **Tailscale** — xem mục 5B.
- Python 3 (tuỳ chọn) cho công cụ kiểm thử `scripts/tools/` và bộ chạy kiểm thử cục bộ.
- Clumsy (Windows) hoặc `tc netem` (Linux) để tạo mất gói 15% trên 3 máy; Wireshark để chụp minh chứng.

## 3. Cấu trúc thư mục

```
BAI08-NHOM05/
├─ build.xml, manifest.mf, nbproject/   Khung dự án NetBeans (Java with Ant)
├─ src/bai08/
│  ├─ Main.java                          Chọn chế độ, phân tích tham số dòng lệnh
│  ├─ protocol/                          Hằng số, 3 loại gói, bộ mã hóa/giải mã, kiểm tra M051
│  ├─ net/NetUtils.java                  Liệt kê/chọn card mạng, loopback multicast
│  ├─ sender/SenderApp.java              Phát 3 kênh, ghim 10 giây, trả lời DISCOVER
│  ├─ receiver/ReceiverApp.java          Vào/rời kênh, đếm mất/trùng, lọc sai nhận dạng, DISCOVER
│  ├─ ui/                                Giao diện Swing: ConnectFrame, SenderFrame, ReceiverFrame, UiApp
│  └─ util/                              Ghi log CSV, định dạng thời gian
├─ server/                               Thư mục bật riêng Server (Máy phát): run-server.bat / .sh + README
├─ client/                               Thư mục bật riêng Client (Máy nhận): run-client.bat / .sh + README
├─ release/                              Bản build sẵn BAI08-NHOM05.jar — chạy ngay sau khi clone, không cần build
├─ scripts/
│  ├─ run-sender.bat / .sh, run-receiver.bat / .sh   Chạy console trên từng máy
│  ├─ build-javac.bat / .sh              Build dự phòng không cần NetBeans
│  ├─ tools/send_wrong_id.py             Gửi gói sai nhận dạng / sai định dạng (TC04)
│  ├─ tools/loss_sender.py               Bộ phát M051 giả lập mất gói 15% (TC08)
│  └─ tests/run_local_tests.py           Chạy 10 kịch bản cục bộ, sinh minh chứng logs/
├─ logs/                                 Log kiểm thử, CSV, pcapng, bảng tổng hợp
├─ PROTOCOL.md                           Đặc tả giao thức (viết trước khi code)
├─ TEST_PLAN.md                          Kế hoạch và bảng kiểm thử
├─ DEVLOG.md                             Nhật ký phát triển
├─ DEMO_SCRIPT.md                        Kịch bản demo / video / trình bày lớp
├─ README.md
├─ BAI08-NHOM05.docx / BAI08-NHOM05.pdf Báo cáo (mục 1.2–1.4, 2.1–2.3)
```

## 4. Build dự án

### Cách 1 — NetBeans (khuyến nghị)

1. Mở **NetBeans 21** → `File → Open Project` → chọn thư mục `BAI08-NHOM05` (thư mục có `nbproject/`).
2. Chuột phải dự án → **Clean and Build** → tạo `dist/BAI08-NHOM05.jar`.
3. Có thể chạy trực tiếp trong NetBeans (nút Run, main class `bai08.Main`) hoặc dùng các script bên dưới để mở cửa sổ console riêng cho từng máy/vai trò.

### Cách 2 — Dòng lệnh không cần NetBeans

```bat
scripts\build-javac.bat
```
hoặc Linux/macOS:
```bash
bash scripts/build-javac.sh
```
Kết quả: `dist/BAI08-NHOM05.jar`.

## 4B. Giao diện đồ họa (UI) — khuyến nghị

Dự án có giao diện đồ họa Java Swing (không cần thư viện ngoài) và **tách 2 thư mục bật riêng**:

| Vai trò | Windows | Linux/macOS |
|---|---|---|
| **Server · Máy phát** | nhấp đôi `server\run-server.bat` | `bash server/run-server.sh` |
| **Client · Máy nhận** | nhấp đôi `client\run-client.bat` | `bash client/run-client.sh` |

**Chạy ngay sau khi clone:** kho Git đã kèm bản build sẵn `release/BAI08-NHOM05.jar`, chỉ cần cài **Java 11 trở lên** (không bắt buộc NetBeans). Các script tự dùng `dist\BAI08-NHOM05.jar` nếu bạn đã build, chưa có thì dùng `release\BAI08-NHOM05.jar`. Muốn tự build: mở NetBeans → **Clean and Build**, hoặc chạy `scripts\build-javac.bat` (cần JDK 11+). Có thể mở trực tiếp từ dòng lệnh: `java -jar release\BAI08-NHOM05.jar` (màn hình kết nối), `... ui server`, `... ui client`.

### Màn hình Kết nối (Connect IP Tailscale)

1. Chọn vai trò **Server · Máy phát** hoặc **Client · Máy nhận**.
2. Chọn phương thức: **Tailscale · Unicast** (máy ở xa), **LAN · Multicast** (cùng mạng) hoặc **Cả hai · Both**.
3. Khi dùng Tailscale: nhập **IP Tailscale** (dạng `100.x.y.z`, nhiều IP cách nhau bằng dấu phẩy) — Server nhập IP các máy nhận, Client nhập IP máy phát; giữ cổng `15050` (đổi được) và chọn card mạng (mặc định **Tự động — ưu tiên Tailscale**).
4. Khung trạng thái cho biết máy đã có IP Tailscale `100.x` hay chưa (cảnh báo vàng nếu chưa bật Tailscale).
5. Bấm **Kết nối →**.

### Dashboard Server (Máy phát)

- **Soạn thông báo**: nhập nội dung, bấm **Phát tới 3 kênh** (hoặc `Ctrl + Enter`).
- **Thông báo ghim**: nhập nội dung, bấm **Ghim** (lặp mỗi 10 giây, chống trùng theo `messageId`), **Bỏ ghim** để dừng.
- **Thiết lập multicast**: đổi **TTL** (0–255) và bật/tắt **Loopback**.
- Thẻ thống kê: tổng gói, tổng byte, băng thông, trạng thái ghim và số gói/byte/seq của từng kênh 1–3; khung **Nhật ký hoạt động**.

### Dashboard Client (Máy nhận)

- Nút **Kênh 1 / Kênh 2 / Kênh 3** để vào/rời kênh khi đang chạy, **Nghe tất cả** để vào cả 3 kênh.
- **Bảng tin**: thẻ thông báo theo kênh (màu riêng), thời gian, IP nguồn, seq, nhãn `GHIM` / `ĐẾN MUỘN`.
- Thẻ thống kê: đã nhận, mất (kèm tỉ lệ %), trùng, đến muộn, sai nhận dạng `M051`, sai định dạng.
- **Khám phá nguồn** gửi DISCOVER (chờ 2 giây) và hiện danh sách nguồn phát trong mục **Nguồn phát hiện được**; khung **Nhật ký** ghi sự kiện.

Chế độ dòng lệnh/console cũ (`scripts\run-sender.bat`, `scripts\run-receiver.bat`, `sender`/`receiver`) vẫn giữ nguyên cho kiểm thử tự động.

## 5. Chạy trên 3 máy (demo chính thức)

### Bước 1 — Chuẩn bị mỗi máy

(Cách nhanh nhất: bật `server\run-server.bat` ở máy phát và `client\run-client.bat` ở máy nhận, chọn **LAN · Multicast** ở màn hình Kết nối.)

Ghi lại hostname, IP, tên card mạng (`ipconfig` trên Windows hoặc `ip addr` trên Linux). Mở cổng UDP 5050 và 5051 trên Windows (PowerShell/CMD quyền Administrator):

```bat
netsh advfirewall firewall add rule name="BAI08-M05-UDP" dir=in action=allow protocol=UDP localport=5050-5051
```

### Bước 2 — Máy phát (Sender)

```bat
scripts\run-sender.bat
```
hoặc chỉ định card mạng trực tiếp:
```bat
scripts\run-sender.bat --iface wireless_32771 --name Sender@May-A
```
Chọn card mạng khi được hỏi (mặc định Enter = card đầu tiên). Gõ nội dung thông báo rồi Enter để phát tới **cả 3 kênh**; gõ `/pin <nội dung>` để đặt thông báo ghim.

### Bước 3 — Các máy nhận (Receiver)

Mỗi máy nhận mở một cửa sổ:
```bat
scripts\run-receiver.bat
```
Chọn card mạng, sau đó nhập lệnh để vào kênh, ví dụ:
```
/join 1 2
```
Máy nhận khác có thể nghe tổ hợp kênh khác: `/join 2 3`, `/join 1 3`...

Kiểm tra máy đã vào nhóm multicast:
- Windows: `netsh interface ipv4 show joins`
- Linux: `ip maddr show`

### Wireshark (minh chứng)

- Bộ lọc gói dữ liệu: `ip.dst == 239.255.5.1 && udp.port == 5050` (đổi `.1` thành `.2`, `.3`, `.4` cho kênh khác).
- Bộ lọc tham gia/rời nhóm: `igmp`.

## 5B. Chạy qua Tailscale (máy ở xa, khác mạng)

Tailscale **không chuyển tiếp multicast** giữa các máy. Vì vậy chương trình có thêm phương thức **unicast** cho Tailscale: gói `M051` giữ nguyên định dạng, chỉ đổi đích gửi thành IP Tailscale của từng máy, cổng `15050` (tách khỏi 5050 vì Windows có dịch vụ hệ thống `CDPSvc` chiếm UDP 5050, làm gói unicast tới 5050 không tới được ứng dụng).

### Bước 1 — Cài và bật Tailscale trên cả 3 máy

(Cách nhanh nhất: bật `server\run-server.bat` ở máy phát và `client\run-client.bat` ở máy nhận, chọn **Tailscale · Unicast**, nhập IP Tailscale như hướng dẫn ở mục 4B.)

- Cài Tailscale, đăng nhập **cùng một tài khoản** (cùng tailnet) trên cả 3 máy.
- Lấy IP Tailscale (dạng `100.x.y.z`):

```bat
tailscale ip -4
```

Ví dụ: Máy A (Sender) `100.64.1.1`, Máy B `100.64.1.2`, Máy C `100.64.1.3`. Ghi lại các IP này.
- Kiểm tra thông nhau: từ Máy A chạy `ping 100.64.1.2`.

### Bước 2 — Mở firewall trên từng máy (CMD/PowerShell quyền Administrator)

```bat
netsh advfirewall firewall add rule name="BAI08-M05-UDP" dir=in action=allow protocol=UDP localport=5050-5051
netsh advfirewall firewall add rule name="BAI08-M05-TS" dir=in action=allow protocol=UDP localport=15050
```

### Bước 3 — Máy A (Sender)

```bat
scripts\run-sender.bat --transport unicast --peers 100.64.1.2,100.64.1.3 --name Sender@May-A
```

- Chương trình tự chọn card Tailscale. Nếu không tự chọn được, thêm `--iface tailscale` (hoặc tên card Tailscale trong danh sách hiện ra).
- `--peers` là danh sách IP Tailscale của các máy nhận (cũng nhận tên máy Tailscale/MagicDNS, ví dụ `may-b.tailxxxx.ts.net`). Có thể ghi kèm cổng: `100.64.1.2:15050`; bỏ cổng thì mặc định `15050`.
- Muốn vừa phát LAN vừa phát Tailscale: `--transport both --peers 100.64.1.2,100.64.1.3 --iface <card LAN>`.

### Bước 4 — Máy B, C (Receiver)

Mỗi máy mở một cửa sổ:

```bat
scripts\run-receiver.bat --transport unicast --peers 100.64.1.1
```

- `--peers` là IP Tailscale của **máy phát**, dùng cho lệnh `/discover` (gửi DISCOVER unicast tới máy phát).
- Sau đó `/join 1 2` hoặc `/join 1 2 3` như bình thường.
- Máy nhận chỉ cần biết IP máy phát để nhận thông báo; nhiều Receiver dùng chung một Sender chỉ cần Sender khai báo đủ IP các máy nhận trong `--peers`.

### Kiểm tra nhanh chế độ Tailscale

- Console Sender in `Phuong thuc : unicast (Tailscale) | Cong unicast: 15050 | May nhan: ...`.
- Console Receiver in `Cong nhan unicast: 15050 (ANNOUNCE/DISCOVER qua Tailscale/VPN)`.
- `/discover` trên Receiver phải hiện tên Sender (`Sender@May-A`).
- Thử trên **cùng một máy** cần 2 cổng khác nhau (Sender và Receiver không dùng chung cổng 15050 trên cùng máy): Sender thêm `--port 15055 --peers <IP>:15050`, Receiver thêm `--port 15050 --peers <IP>:15055`.
- Nếu gói không tới: kiểm tra `tailscale status` (cả 3 máy Online, cùng tailnet), `ping <IP Tailscale>`, firewall đã mở UDP 15050, và Tailscale không bị tắt/tạm ngắt (không dùng chế độ Exit Node chặn LAN).

## 6. Lệnh và tùy chọn

### Sender

| Lệnh | Ý nghĩa |
|---|---|
| `<nội dung>` | Phát thông báo tới cả 3 kênh (mỗi kênh một số thứ tự riêng) |
| `/pin <nội dung>` | Đặt thông báo ghim, phát ngay và lặp lại mỗi 10 giây (cùng `messageId`) |
| `/unpin` | Bỏ thông báo ghim |
| `/ttl <0..255>` | Đổi TTL socket gửi (thí nghiệm TTL 0 và 1) |
| `/loopback <on|off>` | Bật/tắt loopback multicast |
| `/status` | Thống kê số gói, số byte theo kênh, băng thông trung bình, ghim, DISCOVER |
| `/help`, `/quit` | Trợ giúp, thoát |

### Receiver

| Lệnh | Ý nghĩa |
|---|---|
| `/join <kênh> [...]` | Vào kênh 1..3 khi đang chạy (ví dụ `/join 1 2`) |
| `/leave <kênh> [...]` hoặc `/leave all` | Rời kênh đang chạy |
| `/list` hoặc `/status` | Bảng trạng thái: đang nghe, số nhận, mất, trùng, seq cuối, nguồn, nội dung |
| `/discover` | Gửi DISCOVER tới `239.255.5.4:5050`, chờ 2 giây, hiện danh sách nguồn phát |
| `/help`, `/quit` | Trợ giúp, thoát |

### Tùy chọn dòng lệnh

```
java -jar dist/BAI08-NHOM05.jar                                    # menu chọn Sender/Receiver
java -jar dist/BAI08-NHOM05.jar sender   [--iface <tên>] [--ttl 1] [--loopback on|off] [--name <tên>] [--log <file.csv>]
                                         [--transport multicast|unicast|both] [--peers <ip[:cổng],...>] [--port <cổng>]
java -jar dist/BAI08-NHOM05.jar receiver [--iface <tên>] [--log <file.csv>]
                                         [--transport multicast|unicast|both] [--peers <ip[:cổng],...>] [--port <cổng>]
```

| Tùy chọn | Ý nghĩa |
|---|---|
| `--transport multicast` | Mặc định: phát/nhận multicast như mục 5 (LAN). |
| `--transport unicast` | Chỉ dùng unicast qua Tailscale/VPN (Sender gửi ANNOUNCE tới từng peer; Receiver nhận tại cổng 15050 và không join nhóm multicast). |
| `--transport both` | Vừa multicast vừa unicast (Sender: cần `--peers`; Receiver: join multicast và nhận thêm unicast). |
| `--peers <ip[:cổng],...>` | Sender: danh sách máy nhận. Receiver: IP máy phát cho `/discover`. Mặc định cổng `15050`. |
| `--port <cổng>` | Đổi cổng unicast (mặc định `15050`); dùng khi cổng bận hoặc chạy thử Sender + Receiver trên cùng một máy. |

## 7. Kiểm thử

- Kế hoạch, kịch bản và kết quả: [TEST_PLAN.md](TEST_PLAN.md).
- Chạy lại toàn bộ kịch bản cục bộ (1 máy, nhiều tiến trình) và sinh lại `logs/`:

```bash
python scripts/tests/run_local_tests.py --iface <tên card> --mcast-if <IP card> --tshark-device <số thiết bị> --tshark-device-discovery <số thiết bị loopback>
```

Ví dụ đã chạy trên máy phát triển:
```bash
python scripts/tests/run_local_tests.py --iface ethernet_32777 --mcast-if 172.30.160.1 --tshark-device 7 --tshark-device-discovery 9
```
(Xem số thiết bị bằng `tshark -D`; bỏ `--tshark-device ""` nếu không có Wireshark.)

- Gửi gói sai nhận dạng thủ công (TC04):
```bash
python scripts/tools/send_wrong_id.py --mcast-if 192.168.1.15
python scripts/tools/send_wrong_id.py --unicast-to 100.64.1.2,100.64.1.3   # Tailscale, cổng 15050
```
- Giả lập mất gói 15% khi không có Clumsy (TC08):
```bash
python scripts/tools/loss_sender.py --mcast-if 192.168.1.15 --count 40 --loss 15
python scripts/tools/loss_sender.py --unicast-to 100.64.1.2:15050 --count 40 --loss 15   # Tailscale
```
- Trên 3 máy thật: dùng Clumsy (Windows, chạy Administrator trên máy nhận, lọc `udp.DstPort == 5050` cho LAN hoặc `udp.DstPort == 15050` cho Tailscale, Drop 15%) hoặc `tc qdisc add dev eth0 root netem loss 15%` trên máy gửi (Linux).
- Kịch bản demo qua Tailscale (unicast): xem `DEMO_SCRIPT.md` mục 3.

> **Quan trọng:** Kết quả trong `logs/` hiện là kiểm thử cục bộ nhiều tiến trình trên 1 máy (Windows 11, JDK 21, card `ethernet_32777` IP `172.30.160.1`). Trước khi nộp, nhóm cần chạy lại các kịch bản trên **3 máy vật lý**, chụp ảnh có hostname/IP và đồng hồ (đặt tên `TCxx-mayX.png`), dùng Clumsy 15% thật và cập nhật bảng kết quả trong TEST_PLAN.md / báo cáo.

## 8. Ghi chú kỹ thuật quan sát được (quan trọng cho báo cáo)

1. **TTL = 0** (Windows): gói không ra card mạng (Wireshark trên card mạng không thấy) nhưng máy nhận cùng máy vẫn nhận được vì gói được loopback nội bộ. TTL = 1 đi ra card mạng bình thường.
2. **Loopback = off** (Windows, cùng máy): máy nhận trên cùng máy vẫn nhận được gói; ghi nhận hành vi theo nền tảng. Tổ hợp TTL = 0 với loopback = off chưa được thử riêng.
3. **Tắt loopback/TTL 0** không làm mất gói thật trên mạng; muốn tạo mất gói phải dùng Clumsy/tc netem hoặc `loss_sender.py`.
4. **Gói cuối cùng bị mất** không phát hiện được nếu không có gói kế tiếp (bộ đếm seq chỉ thấy khoảng trống khi có gói sau) — xem TC08.
5. **Cổng 5051 bận** (chạy 2 Receiver trên cùng máy): Receiver sau tự dùng cổng tạm và ghi vào trường `replyPort` của gói DISCOVER, Sender trả lời đúng cổng đó.
6. **Một số driver Wi-Fi trên Windows** từ chối `IP_MULTICAST_IF` (`Invalid argument: setsockopt`). Ứng dụng in cảnh báo và tiếp tục với card mặc định; nếu gói không tới máy khác, hãy chọn card Ethernet/card ảo (Hyper-V/Tailscale) hoặc dùng hotspot/điểm phát Wi-Fi. Máy phát triển dùng card `ethernet_32777` (Hyper-V, `172.30.160.1`).
7. Mạng Wi-Fi công cộng có thể chặn multicast; nếu Wireshark thấy gói ra khỏi máy gửi mà không tới máy nhận, thử hotspot điện thoại hoặc switch/router riêng và ghi vào mục thách thức kỹ thuật.
8. **Cổng UDP 5050 bị dịch vụ Windows `CDPSvc` chiếm** (quan sát trên máy phát triển): socket multicast vẫn nhận gói multicast bình thường, nhưng gói **unicast** tới cổng 5050 bị dịch vụ hệ thống nhận trước nên Receiver không thấy. Vì vậy kênh unicast qua Tailscale dùng cổng riêng **15050** (`--port` để đổi).
9. **Tailscale không chuyển tiếp multicast** giữa các máy khác mạng: phải dùng `--transport unicast` (hoặc `both`) và khai báo `--peers`; gói `M051` không đổi định dạng.

## 9. Xử lý sự cố nhanh

| Hiện tượng | Cách xử lý |
|---|---|
| Máy nhận không thấy gói | Kiểm tra firewall UDP 5050/5051; kiểm tra `netsh interface ipv4 show joins`; đổi sang card Ethernet/hotspot |
| `Khong tim thay card mang` | Chạy lại, xem danh sách card; dùng `--iface <tên chính xác>` |
| `dist\BAI08-NHOM05.jar` chưa có | Clean and Build trong NetBeans hoặc `scripts\build-javac.bat` |
| Cảnh báo `Khong dat duoc card mang gui` | Chọn card mạng khác (Ethernet/card ảo) hoặc chấp nhận card mặc định |
| `/discover` không thấy nguồn | Kiểm tra Sender còn chạy; firewall UDP 5050/5051; kênh điều khiển 239.255.5.4 |
| Tailscale: Receiver không nhận gói | Kiểm tra `tailscale status`, `ping` IP Tailscale, firewall UDP **15050**, Sender có IP máy nhận trong `--peers`, Receiver có `--transport unicast`; chạy `tailscale ip -4` để lấy đúng IP `100.x` |
| Tailscale: chọn nhầm card | Thêm `--iface tailscale` cho cả Sender và Receiver |
| Lỗi `Khong bind duoc cong unicast 15050` | Cổng đang bận: dùng `--port <cổng khác>` cho cả hai bên và ghi cổng vào `--peers` (ví dụ `100.64.1.2:15051`) |

## 10. Tài liệu liên quan

- [PROTOCOL.md](PROTOCOL.md) — đặc tả gói tin M051 (mục 1.2–1.4 của báo cáo).
- [TEST_PLAN.md](TEST_PLAN.md) — kịch bản kiểm thử, kết quả (mục 2.1–2.3).
- [DEVLOG.md](DEVLOG.md) — nhật ký phát triển.
- [DEMO_SCRIPT.md](DEMO_SCRIPT.md) — kịch bản video demo / trình bày 10 phút.
- [logs/README.md](logs/README.md) — mô tả từng tệp minh chứng.
- Báo cáo: `BAI08-NHOM05.docx` và `BAI08-NHOM05.pdf`.
