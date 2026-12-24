# PROTOCOL.md — Đặc tả giao thức BAI08-NHOM05 (BT01)

- **Nhóm:** 05 — Lớp: ...............
- **Bài tập:** BT01 — Bảng tin phát sóng nhiều kênh (UDP Multicast)
- **Ngôn ngữ:** Java SE 11+ (`MulticastSocket`, `DatagramPacket`, không dùng thư viện multicast/streaming đóng gói sẵn)
- **Phiên bản tài liệu:** 1.0

Tài liệu này được viết **trước khi code** để cả nhóm thống nhất định dạng gói tin và sơ đồ thành phần.

---

## 1. Tham số chung của nhóm

| Tham số | Giá trị |
|---|---|
| Mã nhóm | `05` |
| Nhận dạng gói (4 byte) | `M051` = `M` + `05` + phiên bản `1` |
| Kênh 1 | `239.255.5.1` |
| Kênh 2 | `239.255.5.2` |
| Kênh 3 | `239.255.5.3` |
| Kênh điều khiển (DISCOVER) | `239.255.5.4` |
| Cổng multicast | `5050` (5000 + 10 × 05) |
| Cổng unicast phản hồi | `5051` (5050 + 1) |
| Cổng unicast qua Tailscale/VPN | `15050` (đổi được bằng `--port`; tách khỏi 5050 vì `CDPSvc` trên Windows chiếm UDP 5050) |
| TTL mặc định | `1` (thí nghiệm: `0` và `1`) |
| Chu kỳ phát lặp thông báo ghim | `10 giây` |
| Tỉ lệ mất gói giả lập của nhóm | `15%` = 5% × ((05 mod 3) + 1) |
| Nội dung tối đa | `1024` byte UTF-8 |
| Thứ tự byte | Big-endian (network byte order, `ByteBuffer` mặc định) |

**Quy tắc chung:** mọi gói tin (kể cả DISCOVER và gói trả lời unicast) bắt đầu bằng 4 byte `M051`. Gói có nhận dạng khác `M051` bị máy nhận loại bỏ và ghi log. Mọi số nhiều byte dùng big-endian.

---

## 2. Sơ đồ thành phần

```
                    +-------------------------------------------+
                    |            MÁY PHÁT (Sender)              |
                    |  SenderApp                                |
                    |   - luồng nhập lệnh (stdin)               |
                    |   - luồng hẹn giờ ghim (10 giây)          |
                    |   - luồng nghe DISCOVER trên 239.255.5.4  |
                    |   - MulticastSocket gửi (TTL=1, loopback) |
                    +----+------------------+-------------------+
                         | multicast        | unicast
       +-----------------+------------+     | (DISCOVER_REPLY tới IP:5051)
       |                 |            |     |
       v                 v            v     v
 239.255.5.1:5050  239.255.5.2:5050  239.255.5.3:5050     239.255.5.4:5050
   (Kênh 1)          (Kênh 2)           (Kênh 3)            (Kênh điều khiển)
       |                 |                |                      ^
       +-----------------+----------------+                      |
                         | multicast (chỉ nhận kênh đã join)    | DISCOVER
                         v                                       |
          +------------------------------------------------------+----+
          |                 MÁY NHẬN (Receiver) — nhiều máy           |
          |  ReceiverApp                                              |
          |   - chọn card mạng (NetworkInterface)                     |
          |   - MulticastSocket cổng 5050, vào/rời kênh động          |
          |   - DatagramSocket cổng 5051 nhận DISCOVER_REPLY          |
          |   - hiển thị, đếm gói mất, lọc sai nhận dạng, ghi CSV     |
          +-----------------------------------------------------------+
```

### Các chương trình

| Chương trình | Lớp chính | Vai trò |
|---|---|---|
| `bai08.Main` | `bai08.Main` | Chọn chế độ Sender / Receiver, phân tích tham số dòng lệnh |
| Sender | `bai08.sender.SenderApp` | Phát thông báo vào 3 kênh, phát lặp thông báo ghim, trả lời DISCOVER bằng unicast |
| Receiver | `bai08.receiver.ReceiverApp` | Chọn card mạng, vào/rời kênh động, nhận và hiển thị, đếm gói mất, khám phá nguồn phát |

### Các luồng trong mỗi chương trình

| Chương trình | Luồng | Nhiệm vụ |
|---|---|---|
| Sender | `main` (stdin) | Đọc lệnh/nội dung thông báo do người dùng nhập |
| Sender | `pin-scheduler` | Mỗi 10 giây phát lặp thông báo ghim (nếu có) |
| Sender | `discover-listener` | Nhận DISCOVER trên kênh điều khiển, trả lời unicast |
| Receiver | `main` (stdin) | Đọc lệnh `/join`, `/leave`, `/list`, `/discover`, `/quit` |
| Receiver | `receive` | Nhận gói multicast, kiểm tra, đếm, hiển thị và ghi log |
| Receiver | `main` (khi `/discover`) | Gửi DISCOVER, chờ 2 giây thu thập gói trả lời unicast trên cổng 5051 |

### Hướng gói

| Loại gói | Từ | Đến | Kiểu truyền |
|---|---|---|---|
| ANNOUNCE | Sender | 239.255.5.1–3 : 5050 | Multicast |
| DISCOVER | Receiver | 239.255.5.4 : 5050 | Multicast |
| DISCOVER_REPLY | Sender | IP của Receiver : 5051 (hoặc cổng ghi trong DISCOVER) | Unicast |

### Phương thức unicast qua Tailscale/VPN (`--transport unicast`)

Tailscale không chuyển tiếp multicast giữa các máy khác mạng. Khi dùng `--transport unicast`, **định dạng gói `M051` không đổi**, chỉ đổi địa chỉ đích:

| Loại gói | Từ | Đến | Kiểu truyền |
|---|---|---|---|
| ANNOUNCE | Sender | IP Tailscale của từng Receiver trong `--peers` : `15050` | Unicast |
| DISCOVER | Receiver | IP Tailscale của Sender trong `--peers` : `15050` | Unicast |
| DISCOVER_REPLY | Sender | IP của Receiver : `replyPort` (5051) | Unicast |

- Receiver bind cổng `15050` để nhận unicast và không gọi `joinGroup`; việc chọn kênh vẫn theo trường `channel` như multicast.
- `--transport both`: Sender phát cả multicast (3 nhóm :5050) lẫn unicast tới `--peers`; Receiver join multicast như bình thường và nhận thêm unicast tại cổng `15050`.
- `--port <cổng>` đổi cổng unicast (mặc định `15050`) cho cả hai phía; `--peers` dạng `ip[:cổng]`.

---

## 3. Định dạng gói tin

### 3.1. ANNOUNCE (type = 1) — gói thông báo

Sender gửi multicast tới từng kênh `239.255.5.<channel>:5050`. Tổng độ dài = `33 + contentLength` byte.

| Trường | Số byte | Kiểu | Ý nghĩa |
|---|---|---|---|
| magic | 4 | ASCII | Luôn là `M051` (M + 05 + phiên bản 1) |
| type | 1 | uint8 | `1` = ANNOUNCE |
| flags | 1 | uint8 | Bit 0 (`0x01`) = `PINNED` (thông báo ghim); các bit khác = 0 |
| channel | 1 | uint8 | Mã kênh `1..3`, tương ứng `239.255.5.<channel>` |
| sourceId | 8 | int64 | ID ngẫu nhiên của phiên Sender (sinh mỗi lần chạy, dùng phân biệt các Sender/phân biệt gói trùng) |
| seq | 4 | uint32 | Số thứ tự gói trên kênh đó; bắt đầu từ `1`, tăng `1` sau mỗi gói phát trên kênh |
| timestamp | 8 | int64 | Thời điểm gửi, epoch mili-giây (`System.currentTimeMillis()`) |
| messageId | 4 | uint32 | ID thông báo; các lần phát lặp của cùng một thông báo ghim giữ nguyên `messageId` |
| contentLength | 2 | uint16 | Số byte UTF-8 của nội dung, `0..1024` |
| content | n | UTF-8 | Nội dung thông báo |

**Quy tắc xử lý:**
- `contentLength` phải khớp độ dài thực của gói; nếu không → loại bỏ, ghi log `SAI DINH DANG`.
- `channel` phải thuộc `1..3` và Receiver đang join kênh đó; nếu không → loại bỏ, ghi log.
- `seq` tăng dần trên từng kênh. Khi nhận gói có `seq > lastSeq + 1` → các gói từ `lastSeq + 1` đến `seq - 1` được tính là **mất** (cộng vào bộ đếm mất của kênh), ghi log `MAT GOI`.
- `seq <= lastSeq`: nếu `messageId` đã gặp (cùng `channel`, `sourceId`) → **gói trùng**, loại bỏ, cộng bộ đếm trùng; nếu `seq < lastSeq` và `messageId` chưa gặp → gói đến muộn/ngược thứ tự, hiển thị với nhãn `[DEN MUON]`.
- `messageId` đã gặp (cùng `channel`, `sourceId`) → loại bỏ, cộng bộ đếm trùng. Nhờ vậy bản phát lặp 10 giây của thông báo ghim không bị hiển thị lặp, nhưng máy vào sau vẫn nhận được.
- Kênh mới join (hoặc join lại sau khi rời): bắt đầu theo dõi từ gói đầu tiên nhận được; gói đầu tiên có `seq = S` nghĩa là Sender đã phát `S - 1` gói trước đó (hiển thị thông báo "bỏ lỡ trước khi tham gia: S - 1 gói").

### 3.2. DISCOVER (type = 2) — gói tìm nguồn phát

Receiver gửi multicast tới kênh điều khiển `239.255.5.4:5050`. Tổng độ dài = `8` byte.

| Trường | Số byte | Kiểu | Ý nghĩa |
|---|---|---|---|
| magic | 4 | ASCII | `M051` |
| type | 1 | uint8 | `2` = DISCOVER |
| flags | 1 | uint8 | Dự phòng, luôn `0` |
| replyPort | 2 | uint16 | Cổng unicast mà Receiver đang chờ gói trả lời (mặc định `5051`; nếu cổng 5051 đang bận thì dùng cổng tạm và ghi đúng cổng vào trường này) |

### 3.3. DISCOVER_REPLY (type = 3) — gói trả lời unicast

Sender gửi unicast tới `IP của gói DISCOVER : replyPort`. Tổng độ dài = `19 + channelCount + contentLength` byte.

| Trường | Số byte | Kiểu | Ý nghĩa |
|---|---|---|---|
| magic | 4 | ASCII | `M051` |
| type | 1 | uint8 | `3` = DISCOVER_REPLY |
| flags | 1 | uint8 | Dự phòng, luôn `0` |
| sourceId | 8 | int64 | ID phiên của Sender (trùng với `sourceId` trong gói ANNOUNCE) |
| multicastPort | 2 | uint16 | Cổng multicast Sender đang phát (`5050`) |
| channelCount | 1 | uint8 | Số kênh Sender đang phát (`1..3`) |
| channels | channelCount | uint8 × n | Danh sách mã kênh, ví dụ `1, 2, 3` |
| contentLength | 2 | uint16 | Số byte UTF-8 của tên nguồn phát (`0..200`) |
| content | n | UTF-8 | Tên nguồn phát, ví dụ `Sender@DESKTOP-ABC` |

**Quy tắc xử lý:** Receiver kiểm tra magic `M051`, `type = 3`, độ dài hợp lệ; gói sai bị loại bỏ và ghi log. Receiver gom gói trả lời trong 2 giây sau khi gửi DISCOVER, loại trùng theo `sourceId`, hiển thị IP nguồn, cổng multicast, danh sách kênh và tên nguồn.

---

## 4. Giao thức tầng ứng dụng — các lệnh người dùng

### 4.1. Sender

| Lệnh | Ý nghĩa |
|---|---|
| `<nội dung>` (không bắt đầu bằng `/`) | Phát thông báo tới cả 3 kênh (mỗi kênh một `seq` riêng) |
| `/pin <nội dung>` | Đặt thông báo ghim: phát ngay và phát lặp mỗi 10 giây tới cả 3 kênh; giữ nguyên `messageId` |
| `/unpin` | Bỏ thông báo ghim |
| `/ttl <0..255>` | Đổi TTL của socket gửi (thí nghiệm TTL 0 và 1) |
| `/loopback <on|off>` | Bật/tắt loopback multicast của socket gửi (thí nghiệm) |
| `/status` | Xem thống kê: số gói, số byte theo kênh, thông báo ghim, TTL, loopback, nguồn phát hiện được |
| `/help` | Danh sách lệnh |
| `/quit` | Thoát |

### 4.2. Receiver

| Lệnh | Ý nghĩa |
|---|---|
| `/join <kênh> [kênh ...]` | Vào kênh `1..3` đang chạy (ví dụ `/join 1 2`) |
| `/leave <kênh> [kênh ...]` hoặc `/leave all` | Rời kênh đang chạy |
| `/list` (hoặc `/status`) | Bảng trạng thái từng kênh: đang nghe, số gói nhận, mất, trùng, sai nhận dạng |
| `/discover` | Gửi DISCOVER, chờ 2 giây, hiển thị danh sách nguồn phát |
| `/help` | Danh sách lệnh |
| `/quit` | Thoát |

---

## 5. Tùy chọn dòng lệnh

```
java -jar dist/BAI08-NHOM05.jar
java -jar dist/BAI08-NHOM05.jar sender   [--iface <tên>] [--ttl 0|1] [--loopback on|off] [--name <tên>] [--log <file.csv>]
                                         [--transport multicast|unicast|both] [--peers <ip[:cổng],...>] [--port <cổng>]
java -jar dist/BAI08-NHOM05.jar receiver [--iface <tên>] [--log <file.csv>]
                                         [--transport multicast|unicast|both] [--peers <ip[:cổng],...>] [--port <cổng>]
```

| Tùy chọn | Ý nghĩa |
|---|---|
| `--iface <tên>` | Chọn card mạng theo tên (`NetworkInterface.getName()`, ví dụ `eth0`, `wlan0`); `tailscale` là bí danh của card Tailscale |
| `--ttl <0..255>` | TTL của socket gửi (Sender, mặc định 1) |
| `--loopback <on|off>` | Bật/tắt loopback multicast (Sender, mặc định on) |
| `--name <tên>` | Tên nguồn phát trả về trong DISCOVER_REPLY (mặc định `Sender@<hostname>`) |
| `--log <file.csv>` | Ghi log CSV: Sender ghi gói đã phát, Receiver ghi gói nhận/loại bỏ |
| `--transport <chế độ>` | `multicast` (mặc định, LAN) · `unicast` (qua Tailscale/VPN) · `both` (cả hai) |
| `--peers <ip[:cổng],...>` | Sender: IP[:cổng] các máy nhận unicast. Receiver: IP[:cổng] máy phát cho `/discover`. Mặc định cổng `15050` |
| `--port <cổng>` | Cổng unicast (mặc định `15050`) |

---

## 6. Định dạng log CSV

### Sender (`--log`)

`send_ts_ms,channel,seq,message_id,pinned,bytes,content`

### Receiver (`--log`)

`recv_ts_ms,channel,source_ip,seq,message_id,pinned,status,content`

| `status` | Ý nghĩa |
|---|---|
| `OK` | Gói hợp lệ, hiển thị |
| `DUP` | Gói trùng (cùng `messageId`), bị loại bỏ |
| `LATE` | Gói đến muộn/ngược thứ tự, vẫn hiển thị với nhãn `[DEN MUON]` |
| `WRONG_ID` | Gói sai nhận dạng `M051`, bị loại bỏ và ghi log |
| `BAD_FORMAT` | Gói đúng nhận dạng nhưng sai cấu trúc/độ dài, bị loại bỏ |

---

## 7. Quyết định thiết kế

1. **Một socket nhận cho cả 3 kênh** (thay vì 3 socket): tiết kiệm tài nguyên, chỉ một luồng nhận; kênh được xác định bằng trường `channel` trong phần đầu gói vì Java không cung cấp địa chỉ đích của gói nhận. Xem phân tích ưu/nhược trong báo cáo.
2. **Bộ đếm `seq` theo từng kênh**: mỗi kênh có dãy số thứ tự riêng để đếm gói mất độc lập theo kênh.
3. **Chống trùng theo `messageId`**: thông báo ghim được phát lặp mỗi 10 giây với cùng `messageId`, khác `seq`; Receiver nhận ra bản lặp nhờ `messageId` đã gặp.
4. **Khám phá nguồn phát**: DISCOVER đi multicast trên kênh điều khiển `239.255.5.4`; Sender trả lời unicast tới `IP:replyPort`; cổng mặc định 5051, nếu bận thì Receiver dùng cổng tạm và ghi vào trường `replyPort`.
5. **`sourceId` 8 byte** sinh ngẫu nhiên mỗi lần chạy Sender để phân biệt nhiều Sender hoặc Sender khởi động lại (bộ đếm `seq` được đặt lại nhưng không tính nhầm là mất gói).
6. **Ghi log CSV** để làm minh chứng đo đạc, phục vụ trả lời câu hỏi phân tích và bảng kiểm thử.
7. **Unicast qua Tailscale**: Tailscale chỉ định tuyến unicast (không chuyển tiếp multicast), nên khi các máy ở mạng khác nhau, chương trình gửi chính gói `M051` đó bằng unicast UDP tới IP Tailscale của từng máy (`--transport unicast --peers ...`), dùng cổng riêng `15050` để tránh dịch vụ Windows `CDPSvc` chiếm UDP `5050`. Multicast vẫn là chế độ mặc định cho LAN.
