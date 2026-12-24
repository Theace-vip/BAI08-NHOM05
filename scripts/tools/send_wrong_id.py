#!/usr/bin/env python3
"""Gửi gói sai nhận dạng / sai định dạng vào nhóm multicast để kiểm thử (TC04).

Hai chế độ:
  - LAN multicast (mặc định): cần --mcast-if <IP card mạng của máy chạy tool>.
  - Tailscale unicast: dùng --unicast-to <ip[:port]>, cách nhau bằng dấu phẩy
    (cổng mặc định 15050).

Cách dùng:
    python send_wrong_id.py --mcast-if 172.30.160.1
    python send_wrong_id.py --mcast-if 192.168.1.15 --port 5050
    python send_wrong_id.py --unicast-to 100.64.1.2
    python send_wrong_id.py --unicast-to 100.64.1.2:15050,100.64.1.3:15050
"""
import argparse
import socket
import time

UNICAST_PORT = 15050


def parse_targets(spec, default_port):
    targets = []
    for raw in spec.split(","):
        s = raw.strip()
        if not s:
            continue
        host = s
        port = default_port
        if s.count(":") == 1:
            host, p = s.rsplit(":", 1)
            try:
                port = int(p)
            except ValueError:
                raise SystemExit(f"Cong khong hop le trong --unicast-to: {s}")
            if port < 1 or port > 65535:
                raise SystemExit(f"Cong phai trong khoang 1..65535: {s}")
        targets.append((host, port))
    if not targets:
        raise SystemExit("--unicast-to rong")
    return targets


def main():
    parser = argparse.ArgumentParser(description="Gửi gói sai nhận dạng / sai định dạng (TC04)")
    parser.add_argument("--mcast-if", help="IP card mạng gửi multicast (vd 172.30.160.1)")
    parser.add_argument("--port", type=int, default=None,
                        help="Cổng đích (mặc định 5050 cho multicast, 15050 cho unicast)")
    parser.add_argument("--unicast-to", help="ip[:port] máy nhận (Tailscale), nhiều máy cách nhau bằng dấu phẩy")
    args = parser.parse_args()

    if not args.unicast_to and not args.mcast_if:
        parser.error("Cần --mcast-if (LAN multicast) hoặc --unicast-to ip[:port] (Tailscale unicast)")

    unicast = bool(args.unicast_to)
    port = args.port if args.port is not None else (UNICAST_PORT if unicast else 5050)

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    targets = []
    if unicast:
        targets = parse_targets(args.unicast_to, port)
    else:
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
    for i, (group, data, desc) in enumerate(packets, 1):
        if unicast:
            for host, p in targets:
                sock.sendto(data, (host, p))
                print(f"Da gui goi #{i} (unicast): {desc} -> {host}:{p} ({len(data)} byte)")
        else:
            sock.sendto(data, (group, port))
            print(f"Da gui goi #{i}: {desc} -> {group}:{port} ({len(data)} byte)")
        time.sleep(0.3)
    sock.close()


if __name__ == "__main__":
    main()
