# logs/ — Minh chứng kiểm thử BAI08-NHOM05

Toàn bộ tệp trong thư mục này được sinh tự động bởi:

```bash
python scripts/tests/run_local_tests.py --iface ethernet_32777 --mcast-if 172.30.160.1 --tshark-device 7 --tshark-device-discovery 9
```

- **Thời điểm chạy:** 2026-12-23 (xem dòng thời gian trong `LOCAL-TEST-SUMMARY.txt`)
- **Môi trường:** 1 máy `DESKTOP-6ECPD7E` (Windows, JDK 21.0.9), nhiều tiến trình Java song song; card `ethernet_32777` IP `172.30.160.1`; TShark 4.6.2.
- **Kết quả:** 46/46 kiểm tra PASS.

> Đây là kiểm thử cục bộ 1 máy để có minh chứng khi chưa có 3 máy vật lý. Khi demo trên 3 máy, nhóm cần lưu thêm ảnh chụp `TCxx-mayA/B/C.png` và pcapng của máy thật vào thư mục này.

## Tệp tổng hợp

| Tệp | Nội dung |
|---|---|
| `LOCAL-TEST-SUMMARY.txt` | Bảng tổng hợp 46 kiểm tra PASS/FAIL theo từng kịch bản |

## Nhóm tệp theo kịch bản

| Kịch bản | Tệp chính | Nội dung |
|---|---|---|
| TC01 — 3 Receiver tổ hợp kênh khác nhau | `TC01-recvA/B/C.log`, `.csv`, `TC01-sender.log/.csv`, `TC01-wireshark.pcapng`, `TC01-wireshark.txt` | Console + CSV từng tiến trình; pcapng bắt IGMPv3 Join/Leave 239.255.5.1–3 và 3 gói UDP/kênh; bản giải mã văn bản `TC01-wireshark.txt` |
| TC02 — rời/vào lại kênh khi đang phát | `TC02-recvA.log/.csv`, `TC02-sender.log/.csv` | Log VAO KENH/ROI KENH, BAT DAU KENH 2 từ seq 3 |
| TC03 — Receiver khởi động sau Sender | `TC03-recvC.log/.csv`, `TC03-sender.log/.csv` | Log bỏ lỡ 3 gói trước khi tham gia, bắt đầu từ seq 4 |
| TC04 — gói sai nhận dạng/sai định dạng | `TC04-recvA.log/.csv`, `TC04-send-wrong-id.log`, `TC04-sender.log/.csv` | 2 dòng SAI NHAN DANG, 1 dòng SAI DINH DANG; CSV có WRONG_ID ×2, BAD_FORMAT ×1 |
| TC05 — ghim 10 giây, chống trùng, máy vào sau | `TC05-recvA.log/.csv`, `TC05-recvB.log/.csv`, `TC05-sender.log/.csv` | RecvA: [GHIM] + 3 dòng [TRUNG]; RecvB vào sau nhận [GHIM] seq 2; thông báo thường seq 3 |
| TC06 — DISCOVER với 2 Sender | `TC06-recvA.log/.csv`, `TC06-sender1/2.log/.csv`, `TC06-wireshark.pcapng/.txt` | 2 nguồn phát trong danh sách; capture thấy DISCOVER multicast 239.255.5.4:5050 (8 byte) và 2 gói trả lời unicast →5051 (34 byte) |
| TC07 — TTL 0/1 và loopback | `TC07-sender.log/.csv`, `TC07-recvA.log/.csv`, `TC07-wireshark.pcapng`, `TC07-wireshark.txt`, `TC07-wireshark-fields.txt` | Quan sát 4 trường hợp; `TC07-wireshark-fields.txt` liệt kê frame, IP nguồn/đích, IP TTL, cổng đích, dữ liệu hex: tất cả gói trên card mạng đều TTL=1, gói TTL=0 không có trên card mạng |
| TC08 — mất gói 15% | `TC08-recvA.log/.csv`, `TC08-loss-sender.log` | Bộ phát báo số gói bỏ theo kênh; receiver đếm gói mất, log [MAT GOI]; CSV gói nhận |
| TC09 — lỗi: sai card, sai kênh, Sender chết | `TC09-invalid-iface.log`, `TC09-recvA.log/.csv`, `TC09-sender1/2.log/.csv` | Thông báo lỗi và mã thoát; receiver vẫn chạy sau khi Sender bị kill; Sender mới nhận bình thường |
| TC10 — băng thông 1 vs 3 máy nhận | `TC10-sender-1recv.log/.csv`, `TC10-1recv-R1.log/.csv`, `TC10-sender-3recv.log/.csv`, `TC10-3recv-R1/R2/R3.log/.csv` | /status: 60 gói / 8.160 byte payload ở cả hai trường hợp; mỗi receiver nhận đủ 60 gói |

## Định dạng CSV

- **Sender** (`--log`): `send_ts_ms,channel,seq,message_id,pinned,bytes,content`
- **Receiver** (`--log`): `recv_ts_ms,channel,source_ip,seq,message_id,pinned,status,content`
  - `status`: `OK`, `DUP` (trùng messageId), `LATE` (đến muộn/ngược thứ tự), `WRONG_ID` (sai nhận dạng M051), `BAD_FORMAT` (sai cấu trúc)

## Ghi chú khi lưu minh chứng máy thật

- Ảnh chụp phải thấy hostname hoặc IP của máy và đồng hồ hệ thống; đặt tên `TCxx-mayA.png`, `TCxx-mayB.png`...
- Với Wireshark trên máy thật: lưu `logs/TCxx-wireshark.pcapng`, bộ lọc `ip.dst == 239.255.5.1 && udp.port == 5050` và `igmp`.
- Ghi rõ mỗi lần chạy bao lâu, tỉ lệ mất thực tế đo từ số thứ tự (không ghi tỉ lệ đặt của Clumsy).
