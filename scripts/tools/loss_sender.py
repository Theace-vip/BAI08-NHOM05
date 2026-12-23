#!/usr/bin/env python3
"""Bộ phát M051 hợp lệ giả lập mất gói trên đường truyền (dùng khi không có clumsy).

Mỗi thông báo được phát tới cả 3 kênh như Sender thật. Với mỗi gói, chương trình
quyết định trước: có gửi ra mạng hay bỏ (tương đương gói bị mất trên đường truyền).
Tỉ lệ mất mặc định 15% theo tham số nhóm 05.

Cách dùng:
    python loss_sender.py --mcast-if 172.30.160.1 --count 40 --loss 15
"""
import argparse
import random
import socket
import struct
import time

MAGIC = b"M051"


def build_announce(channel, source_id, seq, timestamp_ms, message_id, content, pinned=False):
    flags = 1 if pinned else 0
    header = struct.pack(">4sBBBqIqIH", MAGIC, 1, flags, channel, source_id, seq,
                         timestamp_ms, message_id, len(content))
    return header + content


def main():
    parser = argparse.ArgumentParser(description="Bộ phát M051 giả lập mất gói (mặc định 15%)")
    parser.add_argument("--mcast-if", required=True, help="IP card mạng gửi (vd 172.30.160.1)")
    parser.add_argument("--port", type=int, default=5050)
    parser.add_argument("--count", type=int, default=40)
    parser.add_argument("--interval", type=float, default=0.15)
    parser.add_argument("--loss", type=float, default=15.0, help="tỉ lệ mất gói (%%)")
    parser.add_argument("--seed", type=int, default=5)
    parser.add_argument("--text", default="Thong bao kiem thu mat goi (Nhom 05)")
    args = parser.parse_args()

    rng = random.Random(args.seed)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(args.mcast_if))
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 1)

    source_id = rng.getrandbits(62) + 1
    seq = {1: 0, 2: 0, 3: 0}
    dropped = {1: [], 2: [], 3: []}
    sent = {1: 0, 2: 0, 3: 0}
    print(f"Bat dau gui {args.count} thong bao, ti le mat {args.loss}% (seed={args.seed}), "
          f"sourceId={source_id}")
    for i in range(1, args.count + 1):
        content = f"{args.text} #{i}".encode("utf-8")
        ts = int(time.time() * 1000)
        for ch in (1, 2, 3):
            seq[ch] += 1
            if rng.random() * 100.0 < args.loss:
                dropped[ch].append(seq[ch])
                continue
            sock.sendto(build_announce(ch, source_id, seq[ch], ts, i, content),
                        (f"239.255.5.{ch}", args.port))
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
