#!/usr/bin/env python3
"""Bộ phát M051 hợp lệ giả lập mất gói trên đường truyền (dùng khi không có clumsy).

Mỗi thông báo được phát tới cả 3 kênh như Sender thật. Với mỗi gói, chương trình
quyết định trước: có gửi ra mạng hay bỏ (tương đương gói bị mất trên đường truyền).
Tỉ lệ mất mặc định 15% theo tham số nhóm 05.

Hai chế độ:
  - LAN multicast (mặc định): cần --mcast-if <IP card mạng của máy chạy tool>.
  - Tailscale unicast: dùng --unicast-to <ip[:port]>, cách nhau bằng dấu phẩy
    (cổng mặc định 15050).

Cách dùng:
    python loss_sender.py --mcast-if 172.30.160.1 --count 40 --loss 15
    python loss_sender.py --unicast-to 100.64.1.2:15050 --count 40 --loss 15
"""
import argparse
import random
import socket
import struct
import time

MAGIC = b"M051"
UNICAST_PORT = 15050


def build_announce(channel, source_id, seq, timestamp_ms, message_id, content, pinned=False):
    flags = 1 if pinned else 0
    header = struct.pack(">4sBBBqIqIH", MAGIC, 1, flags, channel, source_id, seq,
                         timestamp_ms, message_id, len(content))
    return header + content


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
    parser = argparse.ArgumentParser(description="Bộ phát M051 giả lập mất gói (mặc định 15%)")
    parser.add_argument("--mcast-if", help="IP card mạng gửi multicast (vd 172.30.160.1)")
    parser.add_argument("--unicast-to", help="ip[:port] máy nhận (Tailscale), nhiều máy cách nhau bằng dấu phẩy")
    parser.add_argument("--port", type=int, default=None,
                        help="Cổng đích (mặc định 5050 cho multicast, 15050 cho unicast)")
    parser.add_argument("--count", type=int, default=40)
    parser.add_argument("--interval", type=float, default=0.15)
    parser.add_argument("--loss", type=float, default=15.0, help="tỉ lệ mất gói (%%)")
    parser.add_argument("--seed", type=int, default=5)
    parser.add_argument("--text", default="Thong bao kiem thu mat goi (Nhom 05)")
    args = parser.parse_args()

    if not args.unicast_to and not args.mcast_if:
        parser.error("Cần --mcast-if (LAN multicast) hoặc --unicast-to ip[:port] (Tailscale unicast)")

    unicast = bool(args.unicast_to)
    port = args.port if args.port is not None else (UNICAST_PORT if unicast else 5050)

    rng = random.Random(args.seed)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    targets = []
    if unicast:
        targets = parse_targets(args.unicast_to, port)
    else:
        sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(args.mcast_if))
        sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 1)

    source_id = rng.getrandbits(62) + 1
    seq = {1: 0, 2: 0, 3: 0}
    dropped = {1: [], 2: [], 3: []}
    sent = {1: 0, 2: 0, 3: 0}
    mode = f"unicast {len(targets)} may" if unicast else "multicast"
    print(f"Bat dau gui {args.count} thong bao ({mode}, cong {port}), ti le mat {args.loss}% "
          f"(seed={args.seed}), sourceId={source_id}")
    for i in range(1, args.count + 1):
        content = f"{args.text} #{i}".encode("utf-8")
        ts = int(time.time() * 1000)
        for ch in (1, 2, 3):
            seq[ch] += 1
            if rng.random() * 100.0 < args.loss:
                dropped[ch].append(seq[ch])
                continue
            data = build_announce(ch, source_id, seq[ch], ts, i, content)
            if unicast:
                for host, p in targets:
                    sock.sendto(data, (host, p))
            else:
                sock.sendto(data, (f"239.255.5.{ch}", port))
            sent[ch] += 1
        time.sleep(args.interval)

    print("Ket qua theo kenh (tong phat = count):")
    for ch in (1, 2, 3):
        real = 100.0 * len(dropped[ch]) / args.count if args.count else 0
        print(f"  Kenh {ch}: phat {sent[ch]}/{args.count} goi | bo {len(dropped[ch])} goi "
              f"({real:.1f}%) | seq bi bo: {dropped[ch]}")
    sock.close()


if __name__ == "__main__":
    main()
