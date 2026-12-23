#!/usr/bin/env python3
"""Chạy bộ kiểm thử cục bộ (nhiều tiến trình trên 1 máy) và ghi minh chứng vào logs/.

Lưu ý: Đây là kiểm thử cục bộ để tạo log/minh chứng khi chưa có 3 máy vật lý.
Khi demo/nộp bài, nhóm chạy lại các kịch bản trên 3 máy theo TEST_PLAN.md.

Cách dùng (trên máy có card mạng đang hoạt động):
    python scripts/tests/run_local_tests.py --iface ethernet_32777 --mcast-if 172.30.160.1
    python scripts/tests/run_local_tests.py --iface wlan0 --mcast-if 192.168.1.15 --tshark-device 4
"""
import argparse
import csv
import os
import re
import subprocess
import sys
import threading
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
JAR = os.path.join(ROOT, "dist", "BAI08-NHOM05.jar")
LOGS = os.path.join(ROOT, "logs")
TOOLS = os.path.join(ROOT, "scripts", "tools")

RECV_LINE = re.compile(r"^\[\d\d:\d\d:\d\d\.\d\d\d\] \[Kenh (\d+)\] \[Nguon ([^\]]+)\] \[Seq (\d+)\](.*)$")


class Proc:
    """Một tiến trình Java (Sender/Receiver) có ghi lại toàn bộ console ra file log."""

    def __init__(self, scenario, name, args):
        self.name = name
        self.scenario = scenario
        self.log_path = os.path.join(LOGS, f"{scenario}-{name}.log")
        self.file = open(self.log_path, "w", encoding="utf-8", newline="\n")
        self.lines = []
        self.p = subprocess.Popen(
            ["java", "-jar", JAR] + args, cwd=ROOT, stdin=subprocess.PIPE,
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
            encoding="utf-8", errors="replace", bufsize=1)
        self.reader = threading.Thread(target=self._read, daemon=True)
        self.reader.start()

    def _read(self):
        for raw in self.p.stdout:
            line = raw.rstrip("\r\n")
            self.lines.append(line)
            self.file.write(line + "\n")
            self.file.flush()

    def cmd(self, text, wait=0.6):
        self.lines.append(">>> " + text)
        self.file.write(">>> " + text + "\n")
        self.file.flush()
        self.p.stdin.write(text + "\n")
        self.p.stdin.flush()
        time.sleep(wait)

    def quit(self):
        try:
            self.cmd("/quit", 0.4)
        except Exception:
            pass
        try:
            self.p.wait(timeout=5)
        except Exception:
            self.p.kill()
        self.file.close()

    def kill(self):
        if self.p.poll() is None:
            self.p.kill()
            try:
                self.p.wait(timeout=5)
            except Exception:
                pass
        self.lines.append("[TEST] Da kill tien trinh " + self.name)
        self.file.write("[TEST] Da kill tien trinh " + self.name + "\n")
        self.file.close()

    def received(self):
        """Danh sách (kenh, seq, phan_con_lai) của các gói hợp lệ đã hiển thị."""
        out = []
        for line in self.lines:
            m = RECV_LINE.match(line)
            if m:
                out.append((int(m.group(1)), int(m.group(3)), m.group(4)))
        return out

    def has(self, text):
        return any(text in line for line in self.lines)


def start_tshark(scenario, device, bpf, duration, tshark):
    if not device or not tshark or not os.path.isfile(tshark):
        return None
    pcap = os.path.join(LOGS, f"{scenario}-wireshark.pcapng")
    p = subprocess.Popen([tshark, "-i", str(device), "-f", bpf, "-a", f"duration:{duration}", "-w", pcap],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return p, pcap


def stop_tshark(handle, tshark):
    if not handle:
        return
    p, pcap = handle
    try:
        p.wait(timeout=30)
    except Exception:
        p.terminate()
        try:
            p.wait(timeout=5)
        except Exception:
            p.kill()
    if tshark and os.path.isfile(tshark) and os.path.isfile(pcap):
        txt = pcap.replace(".pcapng", ".txt")
        with open(txt, "w", encoding="utf-8", newline="\n") as f:
            subprocess.run([tshark, "-r", pcap], stdout=f, stderr=subprocess.DEVNULL)


class Suite:
    def __init__(self, args):
        self.iface = args.iface
        self.mcast_if = args.mcast_if
        self.tshark = args.tshark
        self.tshark_device = args.tshark_device
        self.tshark_device_disc = args.tshark_device_discovery or args.tshark_device
        self.only = set(args.only.split(",")) if args.only else None
        self.results = []

    def java(self, scenario, name, role, extra=None, log=True):
        args = [role, "--iface", self.iface]
        if log:
            args += ["--log", f"logs/{scenario}-{name}.csv"]
        if extra:
            args += extra
        return Proc(scenario, name, args)

    def check(self, tc, desc, ok, detail=""):
        self.results.append((tc, desc, ok, detail))
        print(f"  [{'PASS' if ok else 'FAIL'}] {desc}" + (f" -- {detail}" if detail else ""))

    def run_tool(self, cmd, log_name):
        r = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True,
                           encoding="utf-8", errors="replace")
        path = os.path.join(LOGS, log_name)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write(r.stdout)
            if r.stderr:
                f.write("\n[stderr]\n" + r.stderr)
        return r.stdout

    def want(self, tc):
        return self.only is None or tc in self.only

    # ------------------------------------------------------------------
    def tc01(self):
        tc = "TC01"
        print(f"{tc}: 3 Receiver, tổ hợp kênh khác nhau")
        cap = start_tshark(tc, self.tshark_device, "udp port 5050 or igmp", 16, self.tshark)
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A"])
        time.sleep(1.3)
        a = self.java(tc, "recvA", "receiver")
        time.sleep(0.8)
        a.cmd("/join 1 2", 0.5)
        b = self.java(tc, "recvB", "receiver")
        time.sleep(0.8)
        b.cmd("/join 2 3", 0.5)
        c = self.java(tc, "recvC", "receiver")
        time.sleep(0.8)
        c.cmd("/join 1 3", 0.5)
        s.cmd("TC01-Thong bao 1: Lich thi cuoi ky ngay 30/12/2026", 0.8)
        s.cmd("TC01-Thong bao 2: Phong lab mo ca tuan", 0.8)
        s.cmd("TC01-Thong bao 3: Nhac nop bai truoc 23h59 ngay 30/12", 0.9)
        a.cmd("/list", 0.5)
        b.cmd("/list", 0.5)
        c.cmd("/list", 0.6)
        s.quit()
        a.quit()
        b.quit()
        c.quit()
        stop_tshark(cap, self.tshark)

        expect = {"recvA": a, "recvB": b, "recvC": c}
        wanted = {"recvA": {1, 2}, "recvB": {2, 3}, "recvC": {1, 3}}
        for name, proc in expect.items():
            got = proc.received()
            chans = {ch for ch, _, _ in got}
            seqs_ok = all(sorted(sq for ch, sq, _ in got if ch == k) == [1, 2, 3]
                          for k in wanted[name])
            self.check(tc, f"{name} chỉ nhận kênh {sorted(wanted[name])}",
                       chans == wanted[name], f"nhận={sorted(chans)}, tổng {len(got)} gói")
            self.check(tc, f"{name} nhận đủ seq 1..3 mỗi kênh đã chọn", seqs_ok)

    def tc02(self):
        tc = "TC02"
        print(f"{tc}: rời/vào lại kênh khi Sender đang phát")
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A"])
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 1 2", 0.5)
        s.cmd("TC02-Truoc khi roi kenh 2", 0.8)
        a.cmd("/leave 2", 0.5)
        s.cmd("TC02-Sau khi roi kenh 2", 0.8)
        a.cmd("/join 2", 0.5)
        s.cmd("TC02-Sau khi vao lai kenh 2", 0.9)
        a.cmd("/list", 0.6)
        s.quit()
        a.quit()

        got = a.received()
        before = [(ch, sq) for ch, sq, rest in got if "Truoc khi roi kenh 2" in rest]
        after = [(ch, sq) for ch, sq, rest in got if "Sau khi roi kenh 2" in rest]
        back = [(ch, sq) for ch, sq, rest in got if "Sau khi vao lai kenh 2" in rest]
        self.check(tc, "Trước khi rời: nhận kênh 1 và 2", sorted(before) == [(1, 1), (2, 1)], str(before))
        self.check(tc, "Sau khi rời kênh 2: chỉ nhận kênh 1", after == [(1, 2)], str(after))
        self.check(tc, "Vào lại kênh 2: nhận kênh 1 (seq 3) và kênh 2 (seq 3)",
                   sorted(back) == [(1, 3), (2, 3)], str(back))
        self.check(tc, "Thông báo bắt đầu lại kênh 2 từ seq 3, bỏ lỡ 2 gói trước khi vào",
                   a.has("BAT DAU KENH 2") and any("bat dau tu seq 3" in l and "bo lo 2 goi" in l for l in a.lines))
        self.check(tc, "Có log ROI KENH 2 và VAO KENH 2", a.has("ROI KENH") and a.has("VAO KENH"))

    def tc03(self):
        tc = "TC03"
        print(f"{tc}: Receiver khởi động sau Sender")
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A"])
        time.sleep(1.3)
        s.cmd("TC03-Thong bao truoc khi may C tham gia #1", 0.5)
        s.cmd("TC03-Thong bao truoc khi may C tham gia #2", 0.5)
        s.cmd("TC03-Thong bao truoc khi may C tham gia #3", 0.6)
        c = self.java(tc, "recvC", "receiver")
        time.sleep(0.9)
        c.cmd("/join 1 2 3", 0.5)
        s.cmd("TC03-Thong bao sau khi may C tham gia", 0.9)
        c.cmd("/list", 0.6)
        s.quit()
        c.quit()

        got = c.received()
        self.check(tc, "Máy C chỉ nhận thông báo sau khi tham gia (seq 4)",
                   len(got) == 3 and sorted(sq for _, sq, _ in got) == [4, 4, 4], str(got))
        for ch in (1, 2, 3):
            self.check(tc, f"Kênh {ch}: log bắt đầu từ seq 4, bỏ lỡ 3 gói",
                       any(l.startswith(f"[BAT DAU KENH {ch}]") and "seq 4" in l and "bo lo 3 goi" in l
                           for l in c.lines))

    def tc04(self):
        tc = "TC04"
        print(f"{tc}: gói sai nhận dạng và sai định dạng (lỗi)")
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A"])
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 1 2 3", 0.5)
        s.cmd("TC04-Thong bao hop le truoc khi gui goi sai", 0.8)
        self.run_tool([sys.executable, os.path.join(TOOLS, "send_wrong_id.py"),
                       "--mcast-if", self.mcast_if, "--port", "5050"], f"{tc}-send-wrong-id.log")
        time.sleep(0.8)
        s.cmd("TC04-Thong bao hop le sau khi gui goi sai", 0.9)
        a.cmd("/list", 0.6)
        s.quit()
        a.quit()

        wrong = sum(1 for l in a.lines if "SAI NHAN DANG MULTICAST" in l)
        badfmt = sum(1 for l in a.lines if "SAI DINH DANG" in l)
        self.check(tc, "Loại bỏ 2 gói sai nhận dạng (M030, XXXX)", wrong == 2, f"thấy {wrong} dòng")
        self.check(tc, "Loại bỏ 1 gói sai định dạng (M051 thiếu trường)", badfmt == 1, f"thấy {badfmt} dòng")
        self.check(tc, "Thống kê ghi sai nhan dang=2, sai dinh dang=1",
                   a.has("sai nhan dang=2, sai dinh dang=1"))
        valid = a.received()
        self.check(tc, "Hai thông báo hợp lệ vẫn nhận đủ, không tính nhầm gói mất",
                   len(valid) == 6 and all(sq in (1, 2) for _, sq, _ in valid) and a.has("mat=0"))
        with open(os.path.join(LOGS, f"{tc}-recvA.csv"), encoding="utf-8") as f:
            rows = list(csv.DictReader(f))
        statuses = [r["status"] for r in rows]
        self.check(tc, "CSV có WRONG_ID x2 và BAD_FORMAT x1",
                   statuses.count("WRONG_ID") == 2 and statuses.count("BAD_FORMAT") == 1, str(statuses))

    def tc05(self):
        tc = "TC05"
        print(f"{tc}: thông báo ghim phát lặp 10 giây, chống trùng, máy vào sau")
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A"])
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 1 2 3", 0.5)
        t0 = time.time()
        s.cmd("/pin TC05-Thong bao ghim: Lich thi cuoi ky ngay 30/12/2026", 1.0)
        b = self.java(tc, "recvB", "receiver")
        time.sleep(0.7)
        b.cmd("/join 1 2 3", 0.5)
        # chờ bản phát lặp ở giây thứ 10 kể từ lúc /pin
        remain = 10.0 - (time.time() - t0) + 1.3
        if remain > 0:
            time.sleep(remain)
        s.cmd("TC05-Thong bao thuong sau ghim", 0.9)
        a.cmd("/list", 0.6)
        b.cmd("/list", 0.6)
        s.cmd("/unpin", 0.4)
        s.quit()
        a.quit()
        b.quit()

        a_pin = [x for x in a.received() if "[GHIM]" in x[2]]
        a_dup = [l for l in a.lines if l.startswith("[TRUNG]")]
        b_pin = [x for x in b.received() if "[GHIM]" in x[2]]
        self.check(tc, "Máy A chỉ hiển thị thông báo ghim 1 lần mỗi kênh",
                   len(a_pin) == 3 and sorted(ch for ch, _, _ in a_pin) == [1, 2, 3], str(a_pin))
        self.check(tc, "Bản phát lặp bị loại là gói trùng (3 dòng TRUNG)",
                   len(a_dup) == 3 and a.has("trung=3"), f"{len(a_dup)} dòng")
        self.check(tc, "Máy B vào sau vẫn nhận được thông báo ghim (3 kênh, seq 2)",
                   len(b_pin) == 3 and all(sq == 2 for _, sq, _ in b_pin), str(b_pin))
        normal_a = [x for x in a.received() if "Thong bao thuong sau ghim" in x[2]]
        normal_b = [x for x in b.received() if "Thong bao thuong sau ghim" in x[2]]
        self.check(tc, "Sau bản lặp, thông báo thường seq 3 nhận bình thường (A, B): không báo mất nhầm",
                   len(normal_a) == 3 and len(normal_b) == 3
                   and all(sq == 3 for _, sq, _ in normal_a + normal_b)
                   and a.has("mat=0") and b.has("mat=0"))

    def tc06(self):
        tc = "TC06"
        print(f"{tc}: khám phá nguồn phát (DISCOVER) với 2 Sender")
        cap = start_tshark(tc, self.tshark_device_disc, "udp port 5050 or udp port 5051", 12, self.tshark)
        a = self.java(tc, "recvA", "receiver")
        s1 = self.java(tc, "sender1", "sender", ["--name", "Sender@May-A"])
        time.sleep(1.0)
        s2 = self.java(tc, "sender2", "sender", ["--name", "Sender@May-B"])
        time.sleep(1.3)
        a.cmd("/discover", 3.0)
        a.cmd("/list", 0.5)
        s1.quit()
        s2.quit()
        a.quit()
        stop_tshark(cap, self.tshark)

        found = [l for l in a.lines if "[NGUON PHAT" in l]
        self.check(tc, "Receiver tìm thấy 2 nguồn phát", a.has("Tim thay 2 nguon phat") and len(found) == 2,
                   f"{len(found)} dòng NGUON PHAT")
        self.check(tc, "Mỗi nguồn có IP, cổng 5050, kênh 1,2,3 và tên riêng",
                   any("Sender@May-A" in l and "Kenh 1,2,3" in l and "5050" in l for l in found)
                   and any("Sender@May-B" in l and "Kenh 1,2,3" in l and "5050" in l for l in found))
        self.check(tc, "Sender ghi nhận đã trả lời DISCOVER bằng unicast",
                   s1.has("da tra loi unicast") and s2.has("da tra loi unicast"))

    def tc07(self):
        tc = "TC07"
        print(f"{tc}: thí nghiệm TTL 0/1 và loopback")
        cap = start_tshark(tc, self.tshark_device, "udp port 5050", 14, self.tshark)
        s = self.java(tc, "sender", "sender", ["--name", "Sender@May-A", "--ttl", "1"])
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 1 2 3", 0.5)
        s.cmd("TC07-Baseline TTL=1 loopback=on", 0.8)
        base = [x for x in a.received() if "Baseline" in x[2]]
        s.cmd("/ttl 0", 0.3)
        s.cmd("TC07-TTL=0 loopback=on", 0.9)
        ttl0 = [x for x in a.received() if "TTL=0" in x[2]]
        s.cmd("/ttl 1", 0.3)
        s.cmd("/loopback off", 0.3)
        s.cmd("TC07-TTL=1 loopback=off", 0.9)
        looff = [x for x in a.received() if "loopback=off" in x[2]]
        s.cmd("/loopback on", 0.3)
        s.cmd("TC07-TTL=1 loopback=on tro lai", 0.9)
        back = [x for x in a.received() if "tro lai" in x[2]]
        s.cmd("/status", 0.5)
        a.cmd("/list", 0.6)
        s.quit()
        a.quit()

        stop_tshark(cap, self.tshark)
        fields_file = os.path.join(LOGS, f"{tc}-wireshark-fields.txt")
        pcap = os.path.join(LOGS, f"{tc}-wireshark.pcapng")
        cap_lines = []
        if self.tshark and os.path.isfile(pcap):
            r = subprocess.run([self.tshark, "-r", pcap, "-T", "fields", "-e", "frame.number",
                                "-e", "ip.src", "-e", "ip.dst", "-e", "ip.ttl", "-e", "udp.dstport",
                                "-e", "data.data"], capture_output=True, text=True, encoding="utf-8", errors="replace")
            cap_lines = [l for l in r.stdout.splitlines() if l.strip()]
            with open(fields_file, "w", encoding="utf-8", newline="\n") as f:
                f.write("frame\tsrc\tdst\tttl\tdport\tdata_hex\n")
                f.write(r.stdout)

        self.check(tc, "Baseline TTL=1, loopback=on: nhận đủ 3 kênh", len(base) == 3, str(len(base)))
        # Quan sát thực tế trên Windows: TTL=0 vẫn tới máy nhận cùng máy nhưng không ra card mạng.
        self.check(tc, "TTL=0: máy nhận cùng máy vẫn nhận 3 gói (TTL=0 chỉ loopback nội bộ)",
                   len(ttl0) == 3, f"thực tế nhận {len(ttl0)} gói")
        hex_ttl0 = "TC07-TTL=0 loopback=on".encode("utf-8").hex()
        hex_base = "TC07-Baseline TTL=1 loopback=on".encode("utf-8").hex()
        if cap_lines:
            on_wire_ttl0 = any("\t1\t5050\t" in l and hex_ttl0 in l for l in cap_lines)
            seen_base = any(hex_base in l for l in cap_lines)
            ttls = sorted({l.split("\t")[3] for l in cap_lines if len(l.split("\t")) > 3})
            self.check(tc, "Wireshark: gói TTL=1 có trên card mạng, gói TTL=0 KHÔNG ra card mạng",
                       seen_base and not on_wire_ttl0, f"TTL thấy trên wire={ttls}, {len(cap_lines)} gói bắt được")
        self.check(tc, "Loopback=off: máy nhận cùng máy VẪN nhận 3 gói (quan sát trên Windows)",
                   len(looff) == 3, f"thực tế nhận {len(looff)} gói")
        self.check(tc, "Bật lại loopback=on, TTL=1: nhận lại bình thường", len(back) == 3, str(len(back)))
        self.check(tc, "Sender ghi nhận đổi TTL 0, TTL 1, loopback on/off",
                   s.has("Da dat TTL = 0") and s.has("Da dat TTL = 1")
                   and s.has("loopback multicast: off") and s.has("loopback multicast: on"))
        self.check(tc, "Cả 4 thông báo đều tới máy nhận nên không báo mất nhầm (mat=0)", a.has("mat=0"))

    def tc08(self):
        tc = "TC08"
        print(f"{tc}: mất gói 15% (bộ phát giả lập loss_sender.py)")
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 1 2 3", 0.5)
        out = self.run_tool([sys.executable, os.path.join(TOOLS, "loss_sender.py"),
                             "--mcast-if", self.mcast_if, "--port", "5050",
                             "--count", "40", "--interval", "0.1", "--loss", "15", "--seed", "5"],
                            f"{tc}-loss-sender.log")
        time.sleep(1.2)
        a.cmd("/list", 0.6)
        a.quit()

        dropped = {}
        dropped_seq = {}
        for ch, n, seqs in re.findall(r"Kenh (\d): phat \d+/\d+ goi \| bo (\d+) goi \([^)]*\) \| seq bi bo: \[([^\]]*)\]", out):
            dropped[int(ch)] = int(n)
            dropped_seq[int(ch)] = [int(x.strip()) for x in seqs.split(",") if x.strip()]
        got = a.received()
        recv_per_ch = {ch: sum(1 for c, _, _ in got if c == ch) for ch in (1, 2, 3)}
        # Gói mất ở seq cuối cùng (40) không thể phát hiện vì không có gói kế tiếp.
        detected_per_ch = {ch: len([s for s in dropped_seq.get(ch, []) if s < 40]) for ch in (1, 2, 3)}
        self.check(tc, "Bộ phát đã gửi 40 thông báo, bỏ gói theo tỉ lệ 15%",
                   len(dropped) == 3 and all(recv_per_ch[ch] + dropped[ch] == 40 for ch in (1, 2, 3)),
                   f"bo={dropped}, nhan={recv_per_ch}")
        total_drop = sum(dropped.values())
        total_detected = sum(detected_per_ch.values())
        total_recv = sum(recv_per_ch.values())
        real_pct = 100.0 * total_drop / (total_drop + total_recv) if (total_drop + total_recv) else 0
        table = {}
        for line in a.lines:
            m = re.match(r"^\s+([123])\s+(?:DANG NGHE|CHUA VAO)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+", line)
            if m:
                table[int(m.group(1))] = (int(m.group(2)), int(m.group(3)))
        self.check(tc, "Receiver đếm đúng gói mất theo từng kênh (trừ gói cuối seq 40 không phát hiện được)",
                   all(table.get(ch) == (recv_per_ch[ch], detected_per_ch[ch]) for ch in (1, 2, 3))
                   and a.has(f"mat={total_detected}"),
                   f"bo={dropped}, phat hien mat={detected_per_ch}, nhan={recv_per_ch}, ti le bo thuc te {real_pct:.1f}%")
        gap_total = sum(int(n) for l in a.lines if l.startswith("[MAT GOI]")
                        for n in re.findall(r"\((\d+) goi\)", l))
        self.check(tc, "Có log MAT GOI với khoảng seq bị thiếu, tổng đúng số gói đã phát hiện mất",
                   gap_total == total_detected and total_detected > 0, f"tong thieu={gap_total} goi")

    def tc09(self):
        tc = "TC09"
        print(f"{tc}: kịch bản lỗi - sai card mạng, sai kênh, Sender chết đột ngột")
        # 1) Chọn card mạng không tồn tại
        r = subprocess.run(["java", "-jar", JAR, "receiver", "--iface", "khong_ton_tai"],
                           cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace")
        with open(os.path.join(LOGS, f"{tc}-invalid-iface.log"), "w", encoding="utf-8", newline="\n") as f:
            f.write(r.stdout + r.stderr)
        self.check(tc, "Card mạng sai: báo lỗi rõ ràng và thoát mã 1",
                   r.returncode == 1 and "Khong tim thay card mang" in (r.stdout + r.stderr),
                   f"exit={r.returncode}")

        s1 = self.java(tc, "sender1", "sender", ["--name", "Sender@May-A"])
        a = self.java(tc, "recvA", "receiver")
        time.sleep(1.3)
        a.cmd("/join 9", 0.4)
        a.cmd("/join 1 2", 0.5)
        self.check(tc, "Nhập kênh sai (9): báo lỗi, không thoát",
                   a.has("Ma kenh phai la 1, 2 hoac 3") and a.p.poll() is None)
        s1.cmd("TC09-Truoc khi sender bi kill", 0.8)
        got1 = [x for x in a.received() if "Truoc khi sender bi kill" in x[2]]
        s1.kill()
        time.sleep(0.6)
        self.check(tc, "Nhận được thông báo trước khi Sender bị kill", len(got1) == 2, str(len(got1)))
        a.cmd("/list", 0.6)
        alive = a.p.poll() is None and a.has("TRANG THAI RECEIVER")
        self.check(tc, "Sau khi Sender chết đột ngột, Receiver vẫn chạy và trả lời /list", alive)

        s2 = self.java(tc, "sender2", "sender", ["--name", "Sender@May-C"])
        time.sleep(1.2)
        s2.cmd("TC09-Sender moi sau khi sender cu bi kill", 0.9)
        a.cmd("/list", 0.6)
        s2.quit()
        a.quit()
        got2 = [x for x in a.received() if "Sender moi sau khi sender cu bi kill" in x[2]]
        self.check(tc, "Sender mới (sourceId mới, seq từ 1) được nhận, không báo mất nhầm",
                   len(got2) == 2 and all(sq == 1 for _, sq, _ in got2) and a.has("mat=0"))

    def tc10(self):
        tc = "TC10"
        print(f"{tc}: đo băng thông Sender với 1 máy nhận và 3 máy nhận")
        content = "TC10-Noi dung do bang thong: " + "A" * 70
        size_per_packet = len((content + " #01").encode("utf-8")) + 33
        # --- 1 máy nhận
        s1 = self.java(tc, "sender-1recv", "sender", ["--name", "Sender@BangThong"])
        r1 = self.java(tc, "1recv-R1", "receiver")
        time.sleep(1.3)
        r1.cmd("/join 1 2 3", 0.5)
        for i in range(1, 21):
            s1.cmd(f"{content} #{i:02d}", 0.15)
        time.sleep(0.5)
        s1.cmd("/status", 0.5)
        r1.cmd("/list", 0.5)
        s1.quit()
        r1.quit()
        # --- 3 máy nhận
        s2 = self.java(tc, "sender-3recv", "sender", ["--name", "Sender@BangThong"])
        time.sleep(1.0)
        recvs = []
        for idx in (1, 2, 3):
            rx = self.java(tc, f"3recv-R{idx}", "receiver")
            time.sleep(0.7)
            rx.cmd("/join 1 2 3", 0.4)
            recvs.append(rx)
        for i in range(1, 21):
            s2.cmd(f"{content} #{i:02d}", 0.15)
        time.sleep(0.5)
        s2.cmd("/status", 0.6)
        for rx in recvs:
            rx.cmd("/list", 0.5)
        s2.quit()
        for rx in recvs:
            rx.quit()

        def total_bytes(sender):
            for line in sender.lines:
                m = re.search(r"Tong cong\s+:\s+(\d+) goi \| (\d+) byte", line)
                if m:
                    return int(m.group(1)), int(m.group(2))
            return None, None

        p1, b1 = total_bytes(s1)
        p2, b2 = total_bytes(s2)
        expect_packets = 20 * 3
        expect_bytes = expect_packets * size_per_packet
        self.check(tc, f"1 máy nhận: 20 thông báo -> 60 gói, mỗi gói {size_per_packet} byte",
                   p1 == expect_packets and b1 == expect_bytes, f"{p1} goi, {b1} byte (ky vong {expect_bytes})")
        self.check(tc, "3 máy nhận: Sender vẫn chỉ gửi 60 gói, cùng số byte (multicast gửi 1 lần)",
                   p2 == expect_packets and b2 == expect_bytes, f"{p2} goi, {b2} byte")
        r1got = r1.received()
        self.check(tc, "Máy nhận 1: nhận đủ 20 gói mỗi kênh",
                   len(r1got) == 60 and all(sum(1 for c, _, _ in r1got if c == k) == 20 for k in (1, 2, 3)))
        self.check(tc, "Cả 3 máy nhận đều nhận đủ 60 gói",
                   all(len(rx.received()) == 60 for rx in recvs),
                   str([len(rx.received()) for rx in recvs]))

    def summary(self):
        os.makedirs(LOGS, exist_ok=True)
        path = os.path.join(LOGS, "LOCAL-TEST-SUMMARY.txt")
        passed = sum(1 for _, _, ok, _ in self.results if ok)
        total = len(self.results)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write("BAI08-NHOM05 - Ket qua kiem thu cuc bo (1 may, nhieu tien trinh)\n")
            f.write(f"Thoi diem: {time.strftime('%Y-%m-%d %H:%M:%S')}\n")
            f.write(f"Card mang: {self.iface} | IP gui multicast: {self.mcast_if}\n")
            f.write(f"Ket qua: {passed}/{total} kiem tra PASS\n\n")
            for tc, desc, ok, detail in self.results:
                f.write(f"[{'PASS' if ok else 'FAIL'}] {tc} | {desc}" + (f" | {detail}" if detail else "") + "\n")
        print(f"\nTong ket: {passed}/{total} PASS -> {path}")
        return passed == total


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--iface", default="ethernet_32777", help="tên card mạng Java (NetworkInterface.getName())")
    parser.add_argument("--mcast-if", default="172.30.160.1", help="IP của card mạng đó (cho công cụ Python)")
    parser.add_argument("--tshark", default=r"C:\Program Files\Wireshark\tshark.exe")
    parser.add_argument("--tshark-device", default="7", help="số thiết bị trong 'tshark -D' (rỗng để tắt chụp)")
    parser.add_argument("--tshark-device-discovery", default="9",
                        help="thiết bị loopback trong 'tshark -D' để chụp DISCOVER + unicast (rỗng = dùng --tshark-device)")
    parser.add_argument("--only", default="", help="chỉ chạy một số kịch bản, vd TC01,TC04")
    args = parser.parse_args()

    if not os.path.isfile(JAR):
        print("Chua co dist/BAI08-NHOM05.jar. Hay build truoc (scripts/build-javac.bat hoac NetBeans Clean and Build).")
        sys.exit(1)
    os.makedirs(LOGS, exist_ok=True)
    # xoá minh chứng cũ của các kịch bản sẽ chạy
    selected = [tc for tc in ("TC01", "TC02", "TC03", "TC04", "TC05",
                              "TC06", "TC07", "TC08", "TC09", "TC10") if args.only == "" or tc in args.only.split(",")]
    for fn in os.listdir(LOGS):
        if any(fn.startswith(tc + "-") for tc in selected):
            os.remove(os.path.join(LOGS, fn))
    if not args.tshark_device:
        args.tshark = None

    suite = Suite(args)
    tests = [suite.tc01, suite.tc02, suite.tc03, suite.tc04, suite.tc05,
             suite.tc06, suite.tc07, suite.tc08, suite.tc09, suite.tc10]
    for t in tests:
        tc = t.__name__.upper()
        if suite.want(tc):
            t()
    ok = suite.summary()
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
