# server/ — Máy phát (Server)

Thư mục riêng để bật vai trò **Server · Máy phát** bằng giao diện đồ họa.

## Cách bật

- Windows: nhấp đôi `run-server.bat` (hoặc chạy trong CMD).
- Linux/macOS: `bash server/run-server.sh`.

Chỉ cần **Java 11+**; kho đã kèm bản build sẵn `release/BAI08-NHOM05.jar` nên chạy được ngay sau khi clone. Script tự dùng `dist/BAI08-NHOM05.jar` nếu bạn đã tự build (NetBeans Clean and Build hoặc `scripts/build-javac.bat`), chưa có thì dùng `release/`.

## Kết nối qua Tailscale (máy ở xa)

1. Ở màn hình **Kết nối**, chọn **Server · Máy phát** và **Tailscale · Unicast**.
2. Nhập **IP Tailscale của các máy nhận** (lấy bằng `tailscale ip -4` ở máy nhận), ví dụ `100.64.1.2, 100.64.1.3`.
3. Giữ cổng `15050`, nhập tên máy phát (mặc định `Sender@<tên máy>`), bấm **Kết nối**.
4. Trong dashboard: nhập nội dung → **Phát tới 3 kênh**; nhập nội dung ghim → **Ghim** (lặp mỗi 10 giây).

## Kết nối trong cùng LAN

Chọn **LAN · Multicast** (không cần nhập IP), bấm **Kết nối**. TTL mặc định 1, cổng multicast 5050.

## Chạy bằng console (không cần UI)

```bat
scripts\run-sender.bat --iface <card> --name Sender@May-A
scripts\run-sender.bat --transport unicast --peers 100.64.1.2,100.64.1.3 --name Sender@May-A
```
