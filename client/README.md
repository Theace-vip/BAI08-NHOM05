# client/ — Máy nhận (Client)

Thư mục riêng để bật vai trò **Client · Máy nhận** bằng giao diện đồ họa.

## Cách bật

- Windows: nhấp đôi `run-client.bat` (hoặc chạy trong CMD).
- Linux/macOS: `bash client/run-client.sh`.

Chương trình cần `dist/BAI08-NHOM05.jar`: mở dự án trong NetBeans → **Clean and Build**, hoặc chạy `scripts/build-javac.bat`.

## Kết nối qua Tailscale (máy ở xa)

1. Ở màn hình **Kết nối**, chọn **Client · Máy nhận** và **Tailscale · Unicast**.
2. Nhập **IP Tailscale của máy phát** (lấy bằng `tailscale ip -4` ở máy phát), ví dụ `100.64.1.1`.
3. Giữ cổng `15050`, bấm **Kết nối**.
4. Trong dashboard: bấm **Kênh 1 / Kênh 2 / Kênh 3** (hoặc **Nghe tất cả**) để bắt đầu nhận; bấm **Khám phá nguồn** để tìm máy phát.

## Kết nối trong cùng LAN

Chọn **LAN · Multicast** (không cần nhập IP), bấm **Kết nối**, rồi chọn kênh cần nghe.

## Chạy bằng console (không cần UI)

```bat
scripts\run-receiver.bat --iface <card>
scripts\run-receiver.bat --transport unicast --peers 100.64.1.1
```
