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
| TTL mặc định | `1` (thí nghiệm: 0 và 1) |
| Chu kỳ phát lặp thông báo ghim | `10 giây` |
| Tỉ lệ mất gói giả lập của nhóm | `15%` = 5% × ((05 mod 3) + 1) |

Đặc tả gói tin chi tiết: [PROTOCOL.md](PROTOCOL.md).

## 2. Yêu cầu môi trường

- **Java SE 11 trở lên** (đã kiểm thử với JDK 21), lệnh `java` có trong `PATH`.
- **NetBeans 21** (Java with Ant) để mở/build dự án, hoặc dùng `scripts/build-javac.bat|sh` nếu máy không có NetBeans/Ant.
- **3 máy vật lý cùng mạng LAN** (Wi-Fi hoặc dây) cho demo chính thức: 1 máy Sender, 2 máy Receiver trở lên.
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
│  └─ util/                              Ghi log CSV, định dạng thời gian
├─ scripts/
│  ├─ run-sender.bat / .sh, run-receiver.bat / .sh   Chạy nhanh trên từng máy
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

## 5. Chạy trên 3 máy (demo chính thức)

### Bước 1 — Chuẩn bị mỗi máy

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
java -jar dist/BAI08-NHOM05.jar receiver [--iface <tên>] [--log <file.csv>]
```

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
```
- Giả lập mất gói 15% khi không có Clumsy (TC08):
```bash
python scripts/tools/loss_sender.py --mcast-if 192.168.1.15 --count 40 --loss 15
```
- Trên 3 máy thật: dùng Clumsy (Windows, chạy Administrator trên máy nhận, lọc `udp.DstPort == 5050`, Drop 15%) hoặc `tc qdisc add dev eth0 root netem loss 15%` trên máy gửi (Linux).

> **Quan trọng:** Kết quả trong `logs/` hiện là kiểm thử cục bộ nhiều tiến trình trên 1 máy (Windows 11, JDK 21, card `ethernet_32777` IP `172.30.160.1`). Trước khi nộp, nhóm cần chạy lại các kịch bản trên **3 máy vật lý**, chụp ảnh có hostname/IP và đồng hồ (đặt tên `TCxx-mayX.png`), dùng Clumsy 15% thật và cập nhật bảng kết quả trong TEST_PLAN.md / báo cáo.

## 8. Ghi chú kỹ thuật quan sát được (quan trọng cho báo cáo)

1. **TTL = 0** (Windows): gói không ra card mạng (Wireshark trên card mạng không thấy) nhưng máy nhận cùng máy vẫn nhận được vì gói được loopback nội bộ. TTL = 1 đi ra card mạng bình thường.
2. **Loopback = off** (Windows, cùng máy): máy nhận trên cùng máy vẫn nhận được gói; ghi nhận hành vi theo nền tảng. Tổ hợp TTL = 0 với loopback = off chưa được thử riêng.
3. **Tắt loopback/TTL 0** không làm mất gói thật trên mạng; muốn tạo mất gói phải dùng Clumsy/tc netem hoặc `loss_sender.py`.
4. **Gói cuối cùng bị mất** không phát hiện được nếu không có gói kế tiếp (bộ đếm seq chỉ thấy khoảng trống khi có gói sau) — xem TC08.
5. **Cổng 5051 bận** (chạy 2 Receiver trên cùng máy): Receiver sau tự dùng cổng tạm và ghi vào trường `replyPort` của gói DISCOVER, Sender trả lời đúng cổng đó.
6. **Một số driver Wi-Fi trên Windows** từ chối `IP_MULTICAST_IF` (`Invalid argument: setsockopt`). Ứng dụng in cảnh báo và tiếp tục với card mặc định; nếu gói không tới máy khác, hãy chọn card Ethernet/card ảo (Hyper-V/Tailscale) hoặc dùng hotspot/điểm phát Wi-Fi. Máy phát triển dùng card `ethernet_32777` (Hyper-V, `172.30.160.1`).
7. Mạng Wi-Fi công cộng có thể chặn multicast; nếu Wireshark thấy gói ra khỏi máy gửi mà không tới máy nhận, thử hotspot điện thoại hoặc switch/router riêng và ghi vào mục thách thức kỹ thuật.

## 9. Xử lý sự cố nhanh

| Hiện tượng | Cách xử lý |
|---|---|
| Máy nhận không thấy gói | Kiểm tra firewall UDP 5050/5051; kiểm tra `netsh interface ipv4 show joins`; đổi sang card Ethernet/hotspot |
| `Khong tim thay card mang` | Chạy lại, xem danh sách card; dùng `--iface <tên chính xác>` |
| `dist\BAI08-NHOM05.jar` chưa có | Clean and Build trong NetBeans hoặc `scripts\build-javac.bat` |
| Cảnh báo `Khong dat duoc card mang gui` | Chọn card mạng khác (Ethernet/card ảo) hoặc chấp nhận card mặc định |
| `/discover` không thấy nguồn | Kiểm tra Sender còn chạy; firewall UDP 5050/5051; kênh điều khiển 239.255.5.4 |

## 10. Tài liệu liên quan

- [PROTOCOL.md](PROTOCOL.md) — đặc tả gói tin M051 (mục 1.2–1.4 của báo cáo).
- [TEST_PLAN.md](TEST_PLAN.md) — kịch bản kiểm thử, kết quả (mục 2.1–2.3).
- [DEVLOG.md](DEVLOG.md) — nhật ký phát triển.
- [DEMO_SCRIPT.md](DEMO_SCRIPT.md) — kịch bản video demo / trình bày 10 phút.
- [logs/README.md](logs/README.md) — mô tả từng tệp minh chứng.
- Báo cáo: `BAI08-NHOM05.docx` và `BAI08-NHOM05.pdf`.
