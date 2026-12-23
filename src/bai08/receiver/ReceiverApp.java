package bai08.receiver;

import bai08.net.NetUtils;
import bai08.protocol.AnnouncePacket;
import bai08.protocol.DiscoverReplyPacket;
import bai08.protocol.PacketCodec;
import bai08.protocol.PacketException;
import bai08.protocol.Protocol;
import bai08.util.CsvLog;
import bai08.util.TimeUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Máy nhận (Receiver) của BT01 - Bảng tin phát sóng nhiều kênh.
 *
 * <ul>
 *   <li>Chọn card mạng, vào/rời từng kênh 1..3 khi đang chạy.</li>
 *   <li>Hiển thị kênh, IP nguồn, số thứ tự, nội dung; đếm gói mất theo từng kênh.</li>
 *   <li>Loại bỏ và ghi log gói sai nhận dạng M051.</li>
 *   <li>Loại bỏ gói trùng (thông báo ghim phát lặp).</li>
 *   <li>Gửi DISCOVER lên kênh điều khiển, hiển thị danh sách nguồn phát.</li>
 * </ul>
 */
public final class ReceiverApp {

    /** Tùy chọn dòng lệnh của Receiver. */
    public static final class Options {
        public String iface;
        public String logPath;
    }

    private static final int MAX_SEEN_IDS_PER_SOURCE = 4096;

    private static final class ChannelState {
        boolean joined;
        long received;
        long lost;
        long duplicates;
        long late;
        int lastSeq = -1;
        String lastSource = "-";
        String lastContent = "";
        boolean lastPinned;
        long lastRecvMs;
    }

    private static final class SourceState {
        boolean initialized;
        int lastSeq;
        final Set<Integer> seenMessageIds = new LinkedHashSet<>();
    }

    private final NetworkInterface nif;
    private final InetAddress[] groups = new InetAddress[Protocol.LAST_CHANNEL + 1];
    private final InetAddress controlAddr;
    private final ChannelState[] states = new ChannelState[Protocol.LAST_CHANNEL + 1];
    private final Map<String, SourceState> sources = new HashMap<>();
    private final Object stateLock = new Object();
    private final Object printLock = new Object();
    private final Object discoverLock = new Object();
    private final boolean interactive;
    private final long startMs = System.currentTimeMillis();
    private final CsvLog csv;

    private final MulticastSocket sock;
    private final DatagramSocket replySock;
    private final int replyPort;
    private final boolean replyPortFallback;
    private Thread receiveThread;
    private volatile boolean running = true;

    // Bộ đếm toàn cục (bảo vệ bởi stateLock)
    private long wrongIdCount;
    private long badFormatCount;
    private long ignoredNotJoined;

    public ReceiverApp(Options opt, NetworkInterface nif) throws IOException {
        this.nif = nif;
        this.interactive = System.console() != null;
        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            groups[ch] = InetAddress.getByName(Protocol.channelGroup(ch));
            states[ch] = new ChannelState();
        }
        controlAddr = InetAddress.getByName(Protocol.controlGroup());
        this.csv = opt.logPath == null || opt.logPath.trim().isEmpty() ? null
                : new CsvLog(opt.logPath, "recv_ts_ms,channel,source_ip,seq,message_id,pinned,status,content");

        // Socket nhận multicast, bind cổng 5050, cho phép nhiều tiến trình cùng máy.
        sock = new MulticastSocket(null);
        sock.setReuseAddress(true);
        sock.bind(new InetSocketAddress(Protocol.MULTICAST_PORT));
        try {
            sock.setNetworkInterface(nif);
        } catch (IOException e) {
            // Một số driver Wi-Fi tren Windows từ chối IP_MULTICAST_IF: dùng card mặc định.
            print("[CANH BAO] Khong dat duoc card mang gui " + nif.getName() + " (" + e.getMessage()
                    + ") -> tiep tuc voi card mac dinh cua he dieu hanh.");
        }
        sock.setTimeToLive(1);

        // Socket unicast nhận DISCOVER_REPLY tại cổng 5051; nếu bận thì dùng cổng tạm.
        DatagramSocket rs = null;
        int port = Protocol.UNICAST_REPLY_PORT;
        boolean fallback = false;
        try {
            rs = new DatagramSocket(null);
            rs.setReuseAddress(false);
            rs.bind(new InetSocketAddress(port));
        } catch (BindException e) {
            if (rs != null) {
                rs.close();
            }
            rs = new DatagramSocket(null);
            rs.bind(new InetSocketAddress(0));
            port = rs.getLocalPort();
            fallback = true;
        }
        this.replySock = rs;
        this.replyPort = port;
        this.replyPortFallback = fallback;
    }

    private void print(String msg) {
        synchronized (printLock) {
            System.out.println(msg);
            System.out.flush();
        }
    }

    public void run() {
        printBanner();
        startReceiveThread();

        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        while (running) {
            try {
                if (interactive) {
                    System.out.print("> ");
                    System.out.flush();
                }
                String line = in.readLine();
                if (line == null) {
                    break;
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (!line.startsWith("/")) {
                    print("[LOI] Lenh phai bat dau bang '/'. Go /help de xem huong dan.");
                    continue;
                }
                if (!handleCommand(line)) {
                    break;
                }
            } catch (IOException e) {
                if (running) {
                    print("[LOI] " + e.getMessage());
                }
            }
        }
        shutdown();
    }

    private void printBanner() {
        String sep = "==================================================================";
        print(sep);
        print(" BAI08 - NHOM 05 - RECEIVER - BANG TIN PHAT SONG NHIEU KENH (BT01)");
        print(" Nhan dang goi : " + Protocol.MAGIC_TEXT + " | Card mang: " + NetUtils.describe(nif));
        print(" Kenh nghe     : 239.255.5.1, 239.255.5.2, 239.255.5.3 | Cong: "
                + Protocol.MULTICAST_PORT);
        print(" Cong unicast  : " + replyPort + (replyPortFallback
                ? " (cong 5051 dang ban, dung cong tam)" : " (nhan DISCOVER_REPLY)"));
        if (csv != null) {
            print(" Ghi log CSV   : " + csv.getPath());
        }
        print(" Trang thai    : chua vao kenh nao. Go /join 1 2 de nghe kenh 1 va 2.");
        print(" Go /help de xem lenh.");
        print(sep);
    }

    private void printHelp() {
        print("------------------------------------------------------------------");
        print(" LENH RECEIVER:");
        print("  /join <kenh> [kenh...]  Vao kenh 1..3 khi dang chay (vd: /join 1 2)");
        print("  /leave <kenh> [...]     Roi kenh (vd: /leave 2) hoac /leave all");
        print("  /list  (hoac /status)   Bang trang thai cac kenh va thong ke");
        print("  /discover               Tim nguon phat (gui DISCOVER, cho 2 giay)");
        print("  /help                   Xem huong dan");
        print("  /quit                   Thoat");
        print("------------------------------------------------------------------");
    }

    // ------------------------------------------------------------------
    // Luồng nhận multicast
    // ------------------------------------------------------------------
    private void startReceiveThread() {
        receiveThread = new Thread(() -> {
            byte[] buf = new byte[Protocol.BUFFER_SIZE];
            while (running) {
                DatagramPacket dp = new DatagramPacket(buf, buf.length);
                try {
                    sock.receive(dp);
                } catch (IOException e) {
                    if (running) {
                        print("[LOI] Luong nhan dung: " + e.getMessage());
                    }
                    break;
                }
                handleMulticast(dp);
            }
        }, "receive");
        receiveThread.setDaemon(true);
        receiveThread.start();
    }

    private void handleMulticast(DatagramPacket dp) {
        byte[] data = dp.getData();
        int off = dp.getOffset();
        int len = dp.getLength();
        String srcIp = dp.getAddress() != null ? dp.getAddress().getHostAddress() : "?";
        int srcPort = dp.getPort();
        long now = System.currentTimeMillis();

        if (!PacketCodec.hasValidMagic(data, off, len)) {
            rejectWrongId(srcIp, srcPort, data, off, len, now, "MULTICAST");
            return;
        }
        int type = PacketCodec.packetType(data, off, len);
        if (type != Protocol.TYPE_ANNOUNCE) {
            String preview = PacketCodec.preview(data, off, len, 24);
            synchronized (stateLock) {
                badFormatCount++;
            }
            print("[SAI DINH DANG] Tu " + srcIp + ":" + srcPort + " | type=" + type
                    + " khong phai goi thong bao -> DA LOAI BO");
            if (csv != null) {
                csv.row(now, -1, srcIp, -1, -1, 0, "BAD_FORMAT", "type=" + type + " " + preview);
            }
            return;
        }
        AnnouncePacket packet;
        try {
            packet = PacketCodec.decodeAnnounce(data, off, len);
        } catch (PacketException e) {
            if (e.isWrongIdentifier()) {
                rejectWrongId(srcIp, srcPort, data, off, len, now, "MULTICAST");
            } else {
                synchronized (stateLock) {
                    badFormatCount++;
                }
                print("[SAI DINH DANG] Tu " + srcIp + ":" + srcPort + " | " + e.getMessage()
                        + " -> DA LOAI BO");
                if (csv != null) {
                    csv.row(now, -1, srcIp, -1, -1, 0, "BAD_FORMAT", e.getMessage());
                }
            }
            return;
        }
        processAnnounce(packet, srcIp, now);
    }

    private void rejectWrongId(String srcIp, int srcPort, byte[] data, int off, int len,
            long now, String kind) {
        String preview = PacketCodec.preview(data, off, len, 24);
        synchronized (stateLock) {
            wrongIdCount++;
        }
        print("[SAI NHAN DANG " + kind + "] Tu " + srcIp + ":" + srcPort + " | " + len
                + " byte | du lieu: \"" + preview + "\" -> DA LOAI BO");
        if (csv != null) {
            csv.row(now, -1, srcIp, -1, -1, 0, "WRONG_ID", preview);
        }
    }

    private void processAnnounce(AnnouncePacket packet, String srcIp, long now) {
        int channel = packet.getChannel();
        int seq = packet.getSeq();
        int msgId = packet.getMessageId();
        String text = packet.getText();
        boolean pinned = packet.isPinned();

        synchronized (stateLock) {
            ChannelState cs = states[channel];
            if (!cs.joined) {
                ignoredNotJoined++;
                return;
            }
            String key = channel + ":" + packet.getSourceId();
            SourceState ss = sources.get(key);
            if (ss == null) {
                ss = new SourceState();
                sources.put(key, ss);
            }

            boolean late = false;
            if (!ss.initialized) {
                ss.initialized = true;
                ss.lastSeq = seq;
                if (seq > 1) {
                    print("[BAT DAU KENH " + channel + "] Nguon " + srcIp + " bat dau tu seq " + seq
                            + " -> da bo lo " + (seq - 1) + " goi phat truoc khi tham gia");
                }
            } else if (seq > ss.lastSeq + 1) {
                int gap = seq - ss.lastSeq - 1;
                cs.lost += gap;
                print("[MAT GOI] Kenh " + channel + " | Nguon " + srcIp + " | thieu seq "
                        + (ss.lastSeq + 1) + ".." + (seq - 1) + " (" + gap + " goi)");
                ss.lastSeq = seq;
            } else if (seq == ss.lastSeq + 1) {
                ss.lastSeq = seq;
            } else {
                late = true;
            }

            if (ss.seenMessageIds.size() >= MAX_SEEN_IDS_PER_SOURCE) {
                ss.seenMessageIds.clear();
            }
            boolean duplicate = !ss.seenMessageIds.add(msgId);
            cs.lastSeq = ss.lastSeq;

            if (duplicate) {
                cs.duplicates++;
                print("[TRUNG] Kenh " + channel + " | Nguon " + srcIp + " | seq " + seq
                        + " | msgId " + msgId + " -> BO QUA (da hien thi truoc do)");
                if (csv != null) {
                    csv.row(now, channel, srcIp, seq, msgId, pinned ? 1 : 0, "DUP", text);
                }
                return;
            }

            if (late) {
                cs.late++;
            }
            cs.received++;
            cs.lastSource = srcIp;
            cs.lastContent = text;
            cs.lastPinned = pinned;
            cs.lastRecvMs = now;

            print("[" + TimeUtil.clock(now) + "] [Kenh " + channel + "] [Nguon " + srcIp
                    + "] [Seq " + seq + "]" + (pinned ? " [GHIM]" : "") + (late ? " [DEN MUON]" : "")
                    + " " + text.replace("\r\n", " ").replace('\n', ' '));
            if (csv != null) {
                csv.row(now, channel, srcIp, seq, msgId, pinned ? 1 : 0, late ? "LATE" : "OK", text);
            }
        }
    }

    // ------------------------------------------------------------------
    // Vào / rời kênh
    // ------------------------------------------------------------------
    private void joinChannel(int ch) {
        if (ch < Protocol.FIRST_CHANNEL || ch > Protocol.LAST_CHANNEL) {
            print("[LOI] Ma kenh phai la 1, 2 hoac 3");
            return;
        }
        synchronized (stateLock) {
            ChannelState cs = states[ch];
            if (cs.joined) {
                print("[KENH " + ch + "] Da tham gia truoc do (" + Protocol.channelGroup(ch) + ")");
                return;
            }
            try {
                sock.joinGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
                cs.joined = true;
                removeSourcesOfChannel(ch);
                print("[VAO KENH " + TimeUtil.clock(System.currentTimeMillis()) + "] Kenh " + ch
                        + " (" + Protocol.channelGroup(ch) + ":" + Protocol.MULTICAST_PORT
                        + ") tren card " + nif.getName() + " -> DANG NGHE");
            } catch (IOException e) {
                print("[LOI] Khong vao duoc kenh " + ch + ": " + e.getMessage());
            }
        }
    }

    private void leaveChannel(int ch) {
        if (ch < Protocol.FIRST_CHANNEL || ch > Protocol.LAST_CHANNEL) {
            print("[LOI] Ma kenh phai la 1, 2 hoac 3");
            return;
        }
        synchronized (stateLock) {
            ChannelState cs = states[ch];
            if (!cs.joined) {
                print("[KENH " + ch + "] Chua tham gia");
                return;
            }
            try {
                sock.leaveGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
            } catch (IOException e) {
                print("[LOI] Roi kenh " + ch + " gap loi: " + e.getMessage());
            }
            cs.joined = false;
            removeSourcesOfChannel(ch);
            print("[ROI KENH " + TimeUtil.clock(System.currentTimeMillis()) + "] Kenh " + ch
                    + " (" + Protocol.channelGroup(ch) + ") -> DA ROI");
        }
    }

    private void removeSourcesOfChannel(int ch) {
        String prefix = ch + ":";
        sources.keySet().removeIf(k -> k.startsWith(prefix));
    }

    // ------------------------------------------------------------------
    // Khám phá nguồn phát
    // ------------------------------------------------------------------
    private void discover() {
        synchronized (discoverLock) {
            drainReplies();
            long now = System.currentTimeMillis();
            try {
                byte[] request = PacketCodec.encodeDiscover(replyPort);
                sock.send(new DatagramPacket(request, request.length, controlAddr, Protocol.MULTICAST_PORT));
            } catch (IOException e) {
                print("[LOI] Gui DISCOVER that bai: " + e.getMessage());
                return;
            }
            print("[DISCOVER " + TimeUtil.clock(now) + "] Da gui yeu cau toi " + Protocol.controlGroup()
                    + ":" + Protocol.MULTICAST_PORT + " | cho tra loi " + Protocol.DISCOVER_WINDOW_MS
                    + " ms tai cong unicast " + replyPort + "...");

            Map<Long, String> found = new LinkedHashMap<>();
            long deadline = now + Protocol.DISCOVER_WINDOW_MS;
            byte[] buf = new byte[Protocol.BUFFER_SIZE];
            while (true) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) {
                    break;
                }
                try {
                    replySock.setSoTimeout((int) Math.max(1, Math.min(remain, 200)));
                    DatagramPacket dp = new DatagramPacket(buf, buf.length);
                    replySock.receive(dp);
                    handleDiscoverReply(dp, found);
                } catch (SocketTimeoutException e) {
                    // tiếp tục chờ đến hết thời gian
                } catch (IOException e) {
                    print("[LOI] Nhan goi tra loi that bai: " + e.getMessage());
                    break;
                }
            }
            if (found.isEmpty()) {
                print("[DISCOVER] Khong tim thay nguon phat nao.");
            } else {
                print("[DISCOVER] Tim thay " + found.size() + " nguon phat:");
                for (Map.Entry<Long, String> e : found.entrySet()) {
                    print("  - " + e.getValue());
                }
            }
        }
    }

    private void drainReplies() {
        byte[] tmp = new byte[Protocol.BUFFER_SIZE];
        try {
            replySock.setSoTimeout(1);
            while (true) {
                DatagramPacket dp = new DatagramPacket(tmp, tmp.length);
                replySock.receive(dp);
            }
        } catch (IOException ignored) {
            // hết gói cũ
        }
    }

    private void handleDiscoverReply(DatagramPacket dp, Map<Long, String> found) {
        byte[] data = dp.getData();
        int off = dp.getOffset();
        int len = dp.getLength();
        String ip = dp.getAddress() != null ? dp.getAddress().getHostAddress() : "?";
        long now = System.currentTimeMillis();

        if (!PacketCodec.hasValidMagic(data, off, len)) {
            rejectWrongId(ip, dp.getPort(), data, off, len, now, "UNICAST");
            return;
        }
        try {
            DiscoverReplyPacket r = PacketCodec.decodeDiscoverReply(data, off, len);
            String channels = Arrays.stream(r.getChannels())
                    .mapToObj(String::valueOf).collect(Collectors.joining(","));
            String info = "IP " + ip + " | Cong multicast " + r.getMulticastPort()
                    + " | Kenh " + channels + " | Ten: " + r.getName();
            if (found.containsKey(r.getSourceId())) {
                return;
            }
            found.put(r.getSourceId(), info);
            print("[NGUON PHAT " + TimeUtil.clock(now) + "] " + info);
        } catch (PacketException e) {
            synchronized (stateLock) {
                if (e.isWrongIdentifier()) {
                    wrongIdCount++;
                } else {
                    badFormatCount++;
                }
            }
            print("[SAI DINH DANG UNICAST] Tu " + ip + " | " + e.getMessage() + " -> DA LOAI BO");
            if (csv != null) {
                csv.row(now, -1, ip, -1, -1, 0, "BAD_FORMAT", e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------
    // Lệnh
    // ------------------------------------------------------------------
    private boolean handleCommand(String line) {
        String[] parts = line.split("\\s+");
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "/help":
                printHelp();
                return true;
            case "/join":
                if (parts.length < 2) {
                    print("[LOI] Cu phap: /join <kenh> [kenh...]  (vd: /join 1 2)");
                    return true;
                }
                for (int i = 1; i < parts.length; i++) {
                    joinChannel(parseChannel(parts[i]));
                }
                return true;
            case "/leave":
                if (parts.length < 2) {
                    print("[LOI] Cu phap: /leave <kenh> [...] hoac /leave all");
                    return true;
                }
                if (parts[1].equalsIgnoreCase("all")) {
                    for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                        leaveChannel(ch);
                    }
                } else {
                    for (int i = 1; i < parts.length; i++) {
                        leaveChannel(parseChannel(parts[i]));
                    }
                }
                return true;
            case "/list":
            case "/status":
                printStatus();
                return true;
            case "/discover":
                discover();
                return true;
            case "/quit":
            case "/exit":
                running = false;
                return false;
            default:
                print("[LOI] Lenh khong ho tro: " + cmd + ". Go /help de xem huong dan.");
                return true;
        }
    }

    private static int parseChannel(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void printStatus() {
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);
        StringBuilder sb = new StringBuilder();
        sb.append("==== TRANG THAI RECEIVER (BAI08-NHOM05) ====").append(System.lineSeparator());
        sb.append(String.format(" Card mang : %s%n", NetUtils.describe(nif)));
        sb.append(String.format(" Cong      : multicast %d | unicast %d | thoi gian chay %.1f giay%n",
                Protocol.MULTICAST_PORT, replyPort, elapsedMs / 1000.0));
        sb.append(" Kenh  Trang thai   Nhan   Mat  Trung  Tre  Seq cuoi  Nguon gan nhat   Noi dung gan nhat")
                .append(System.lineSeparator());
        synchronized (stateLock) {
            long totalRecv = 0;
            long totalLost = 0;
            long totalDup = 0;
            long totalLate = 0;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                ChannelState cs = states[ch];
                totalRecv += cs.received;
                totalLost += cs.lost;
                totalDup += cs.duplicates;
                totalLate += cs.late;
                String content = cs.lastContent.replace("\r\n", " ").replace('\n', ' ')
                        .replace('\r', ' ');
                if (content.length() > 40) {
                    content = content.substring(0, 40) + "...";
                }
                sb.append(String.format("  %d    %-10s  %5d  %5d  %5d  %4d  %7s  %-15s  %s%n",
                        ch,
                        cs.joined ? "DANG NGHE" : "CHUA VAO",
                        cs.received, cs.lost, cs.duplicates, cs.late,
                        cs.lastSeq < 0 ? "-" : String.valueOf(cs.lastSeq),
                        cs.lastSource,
                        cs.lastContent.isEmpty() ? "-" : "\"" + content + "\""));
            }
            long considered = totalRecv + totalLost;
            double lossPct = considered == 0 ? 0.0 : 100.0 * totalLost / considered;
            sb.append(String.format(
                    " Tong: nhan=%d, mat=%d (ti le mat %.1f%%), trung=%d, den muon=%d, sai nhan dang=%d, sai dinh dang=%d, bo qua chua vao kenh=%d%n",
                    totalRecv, totalLost, lossPct, totalDup, totalLate, wrongIdCount,
                    badFormatCount, ignoredNotJoined));
        }
        sb.append("============================================");
        print(sb.toString());
    }

    private void shutdown() {
        running = false;
        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            if (states[ch].joined) {
                try {
                    sock.leaveGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
                } catch (IOException ignored) {
                    // bỏ qua
                }
                states[ch].joined = false;
            }
        }
        sock.close();
        replySock.close();
        if (csv != null) {
            csv.close();
        }
        print("[THOAT] Receiver da dung.");
    }
}
