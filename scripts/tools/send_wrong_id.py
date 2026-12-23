#!/usr/bin/env python3
"""Gửi gói sai nhận dạng / sai định dạng vào nhóm multicast để kiểm thử (TC04).

Cách dùng:
    python send_wrong_id.py --mcast-if 172.30.160.1
    python send_wrong_id.py --mcast-if 192.168.1.15 --port 5050
"""
import argparse
import socket
import time


def main():
    parser = argparse.ArgumentParser(description="Gửi gói sai nhận dạng vào nhóm 239.255.5.x:5050")
    parser.add_argument("--mcast-if", required=True, help="IP card mạng gửi (vd 172.30.160.1)")
    parser.add_argument("--port", type=int, default=5050)
    args = parser.parse_args()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(args.mcast_if))
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 1)

    # 1) Sai nhận dạng: M030 (nhóm 03) vào kênh 1
    bad1 = b"M030" + bytes([1, 0, 1]) + b"sai nhan dang nhom 03"
    # 2) Sai nhận dạng: chuỗi rác vào kênh 2
    bad2 = b"XXXX" + b"rac du lieu"
    # 3) Đúng nhận dạng M051 nhưng sai độ dài (type=1, thiếu trường) vào kênh 1
    bad3 = b"M051" + bytes([1, 0, 1, 0, 0, 0])
    packets = [
        ("239.255.5.1", bad1, "M030 - sai nhan dang (kenh 1)"),
        ("239.255.5.2", bad2, "XXXX - sai nhan dang (kenh 2)"),
        ("239.255.5.1", bad3, "M051 - sai dinh dang, goi qua ngan (kenh 1)"),
    ]
    for i, (ip, data, desc) in enumerate(packets, 1):
        sock.sendto(data, (ip, args.port))
        print(f"Da gui goi #{i}: {desc} -> {ip}:{args.port} ({len(data)} byte)")
        time.sleep(0.3)
    sock.close()


if __name__ == "__main__":
    main()
