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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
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
        /** multicast (mặc định) | unicast (qua Tailscale/VPN) | both. */
        public String transport = "multicast";
        /** IP[:cổng] máy phát để gửi DISCOVER unicast (chế độ Tailscale). */
        public List<InetSocketAddress> peers = new ArrayList<>();
        /** Cổng nhận ANNOUNCE/DISCOVER unicast (mặc định 15050). */
        public int unicastPort = Protocol.UNICAST_PORT;
        /** Nhận log thay cho console (dùng cho giao diện UI). */
        public java.util.function.Consumer<String> logListener;
        /** Nhận sự kiện có thông báo hợp lệ mới (dùng cho giao diện UI). */
        public MessageListener messageListener;
    }

    /** Thông báo hợp lệ vừa được hiển thị. */
    public static final class ReceivedMessage {
        public final long timeMs;
        public final int channel;
        public final String sourceIp;
        public final int seq;
        public final int messageId;
        public final boolean pinned;
        public final boolean late;
        public final String text;

        public ReceivedMessage(long timeMs, int channel, String sourceIp, int seq, int messageId,
                boolean pinned, boolean late, String text) {
            this.timeMs = timeMs;
            this.channel = channel;
            this.sourceIp = sourceIp;
            this.seq = seq;
            this.messageId = messageId;
            this.pinned = pinned;
            this.late = late;
            this.text = text;
        }
    }

    /** Nhận thông báo mới cho giao diện UI. */
    public interface MessageListener {
        void onMessage(ReceivedMessage message);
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
    private final String transport;
    private final boolean joinMulticast;
    private final boolean useUnicast;
    private final List<InetSocketAddress> discoverPeers;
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

    private final MulticastSocket mcSock;
    private final DatagramSocket uniSock;
    private final int unicastPort;
    private final DatagramSocket replySock;
    private final int replyPort;
    private final boolean replyPortFallback;
    private Thread receiveThread;
    private final java.util.function.Consumer<String> logListener;
    private final MessageListener messageListener;
    private volatile boolean running = true;
    private volatile boolean shutDownDone;

    // Bộ đếm toàn cục (bảo vệ bởi stateLock)
    private long wrongIdCount;
    private long badFormatCount;
    private long ignoredNotJoined;

    public ReceiverApp(Options opt, NetworkInterface nif) throws IOException {
        this.nif = nif;
        this.logListener = opt.logListener;
        this.messageListener = opt.messageListener;
        String tr = opt.transport == null ? "multicast" : opt.transport.trim().toLowerCase(Locale.ROOT);
        if (!tr.equals("multicast") && !tr.equals("unicast") && !tr.equals("both")) {
            throw new IOException("Phuong thuc khong hop le: " + opt.transport
                    + " (chon multicast, unicast hoac both)");
        }
        this.transport = tr;
        this.joinMulticast = !tr.equals("unicast");
        this.useUnicast = !tr.equals("multicast");
        this.discoverPeers = Collections.unmodifiableList(new ArrayList<>(opt.peers));
        if (opt.unicastPort < 1 || opt.unicastPort > 65535) {
            throw new IOException("Cong unicast (--port) phai trong khoang 1..65535");
        }
        this.unicastPort = opt.unicastPort;
        this.interactive = System.console() != null;
        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            groups[ch] = InetAddress.getByName(Protocol.channelGroup(ch));
            states[ch] = new ChannelState();
        }
        controlAddr = InetAddress.getByName(Protocol.controlGroup());
        this.csv = opt.logPath == null || opt.logPath.trim().isEmpty() ? null
                : new CsvLog(opt.logPath, "recv_ts_ms,channel,source_ip,seq,message_id,pinned,status,content");

        // Socket nhận multicast (cổng 5050), cho phép nhiều tiến trình cùng máy.
        MulticastSocket ms = null;
        if (joinMulticast) {
            ms = new MulticastSocket(null);
            ms.setReuseAddress(true);
            ms.bind(new InetSocketAddress(Protocol.MULTICAST_PORT));
            try {
                ms.setNetworkInterface(nif);
            } catch (IOException e) {
                // Một số driver Wi-Fi tren Windows từ chối IP_MULTICAST_IF: dùng card mặc định.
                print("[CANH BAO] Khong dat duoc card mang gui " + nif.getName() + " (" + e.getMessage()
                        + ") -> tiep tuc voi card mac dinh cua he dieu hanh.");
            }
            ms.setTimeToLive(1);
        }
        this.mcSock = ms;

        // Socket nhận unicast (Tailscale/VPN) tại cổng riêng 15050, tránh dịch vụ hệ thống chiếm 5050.
        DatagramSocket us = null;
        if (useUnicast) {
            us = new DatagramSocket(null);
            us.setReuseAddress(true);
            try {
                us.bind(new InetSocketAddress(unicastPort));
            } catch (IOException e) {
                us.close();
                if (ms != null) {
                    ms.close();
                }
                throw new IOException("Khong bind duoc cong unicast " + unicastPort + " (" + e.getMessage()
                        + "). Dung --port <cong khac>.");
            }
        }
        this.uniSock = us;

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
        java.util.function.Consumer<String> l = logListener;
        if (l != null) {
            l.accept(msg);
            return;
        }
        synchronized (printLock) {
            System.out.println(msg);
            System.out.flush();
        }
    }

    /** Khởi động luồng nhận gói. Gọi một lần sau khi tạo. */
    public void startServices() {
        synchronized (this) {
            if (receiveThread != null) {
                return;
            }
            startReceiveThread();
        }
    }

    public void run() {
        printBanner();
        startServices();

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
        print(" Phuong thuc   : " + transportLabel()
                + (discoverPeers.isEmpty() ? "" : " | Peer DISCOVER: " + NetUtils.describePeers(discoverPeers)));
        if (uniSock != null) {
            print(" Cong nhan unicast: " + unicastPort + " (ANNOUNCE/DISCOVER qua Tailscale/VPN)");
        }
        print(" Cong unicast  : " + replyPort + (replyPortFallback
                ? " (cong 5051 dang ban, dung cong tam)" : " (nhan DISCOVER_REPLY)"));
        if (csv != null) {
            print(" Ghi log CSV   : " + csv.getPath());
        }
        print(" Trang thai    : chua vao kenh nao. Go /join 1 2 de nghe kenh 1 va 2.");
        print(" Go /help de xem lenh.");
        print(sep);
    }

    private String transportLabel() {
        if (!joinMulticast) {
            return "unicast (Tailscale)";
        }
        return transport.equals("both") ? "multicast + unicast (Tailscale)" : "multicast";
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
        if (mcSock != null) {
            startReceiveThread(mcSock, "receive", "MULTICAST");
        }
        if (uniSock != null) {
            startReceiveThread(uniSock, "receive-unicast", "UNICAST");
        }
    }

    private void startReceiveThread(DatagramSocket rx, String threadName, final String kind) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[Protocol.BUFFER_SIZE];
            while (running) {
                DatagramPacket dp = new DatagramPacket(buf, buf.length);
                try {
                    rx.receive(dp);
                } catch (IOException e) {
                    if (running) {
                        print("[LOI] Luong nhan dung: " + e.getMessage());
                    }
                    break;
                }
                handleMulticast(dp, kind);
            }
        }, threadName);
        t.setDaemon(true);
        t.start();
        if (receiveThread == null) {
            receiveThread = t;
        }
    }

    private void handleMulticast(DatagramPacket dp, String kind) {
        byte[] data = dp.getData();
        int off = dp.getOffset();
        int len = dp.getLength();
        String srcIp = dp.getAddress() != null ? dp.getAddress().getHostAddress() : "?";
        int srcPort = dp.getPort();
        long now = System.currentTimeMillis();

        if (!PacketCodec.hasValidMagic(data, off, len)) {
            rejectWrongId(srcIp, srcPort, data, off, len, now, kind);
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
                rejectWrongId(srcIp, srcPort, data, off, len, now, kind);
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
            MessageListener ml = messageListener;
            if (ml != null) {
                ml.onMessage(new ReceivedMessage(now, channel, srcIp, seq, msgId, pinned, late, text));
            }
        }
    }

    // ------------------------------------------------------------------
    // Vào / rời kênh
    // ------------------------------------------------------------------
    /** Vào kênh 1..3 (dùng cho UI và lệnh /join). */
    public void joinChannel(int ch) {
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
                if (joinMulticast) {
                    mcSock.joinGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
                }
                cs.joined = true;
                removeSourcesOfChannel(ch);
                if (joinMulticast) {
                    print("[VAO KENH " + TimeUtil.clock(System.currentTimeMillis()) + "] Kenh " + ch
                            + " (" + Protocol.channelGroup(ch) + ":" + Protocol.MULTICAST_PORT
                            + ") tren card " + nif.getName() + " -> DANG NGHE");
                } else {
                    print("[VAO KENH " + TimeUtil.clock(System.currentTimeMillis()) + "] Kenh " + ch
                            + " (unicast/Tailscale, cong " + unicastPort
                            + ") -> DANG NGHE");
                }
            } catch (IOException e) {
                print("[LOI] Khong vao duoc kenh " + ch + ": " + e.getMessage());
            }
        }
    }

    /** Rời kênh 1..3 (dùng cho UI và lệnh /leave). */
    public void leaveChannel(int ch) {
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
                if (joinMulticast) {
                    mcSock.leaveGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
                }
            } catch (IOException e) {
                print("[LOI] Roi kenh " + ch + " gap loi: " + e.getMessage());
            }
            cs.joined = false;
            removeSourcesOfChannel(ch);
            print("[ROI KENH " + TimeUtil.clock(System.currentTimeMillis()) + "] Kenh " + ch
                    + (joinMulticast ? " (" + Protocol.channelGroup(ch) + ")" : " (unicast/Tailscale)")
                    + " -> DA ROI");
        }
    }

    private void removeSourcesOfChannel(int ch) {
        String prefix = ch + ":";
        sources.keySet().removeIf(k -> k.startsWith(prefix));
    }

    // ------------------------------------------------------------------
    // Khám phá nguồn phát
    // ------------------------------------------------------------------
    /** Gửi DISCOVER và chờ trả lời 2 giây (dùng cho UI và lệnh /discover). */
    public void discover() {
        synchronized (discoverLock) {
            drainReplies();
            long now = System.currentTimeMillis();
            byte[] request = PacketCodec.encodeDiscover(replyPort);
            StringBuilder targets = new StringBuilder();
            try {
                if (joinMulticast) {
                    mcSock.send(new DatagramPacket(request, request.length, controlAddr, Protocol.MULTICAST_PORT));
                    targets.append(Protocol.controlGroup()).append(':').append(Protocol.MULTICAST_PORT);
                }
                DatagramSocket dsend = uniSock != null ? uniSock : mcSock;
                for (InetSocketAddress peer : discoverPeers) {
                    dsend.send(new DatagramPacket(request, request.length,
                            peer.getAddress(), peer.getPort()));
                    if (targets.length() > 0) {
                        targets.append(", ");
                    }
                    targets.append(peer.getAddress().getHostAddress()).append(':').append(peer.getPort());
                }
            } catch (IOException e) {
                print("[LOI] Gui DISCOVER that bai: " + e.getMessage());
                return;
            }
            if (targets.length() == 0) {
                print("[LOI] Chua co may phat de gui DISCOVER: dung --peers <ip Tailscale cua may phat>");
                return;
            }
            print("[DISCOVER " + TimeUtil.clock(now) + "] Da gui yeu cau toi " + targets
                    + " | cho tra loi " + Protocol.DISCOVER_WINDOW_MS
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
        sb.append(String.format(" Phuong thuc: %s | Cong unicast: %d | Peer DISCOVER: %s%n",
                transportLabel(), unicastPort, NetUtils.describePeers(discoverPeers)));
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

    /** Dừng Receiver, rời kênh và đóng socket. Gọi được nhiều lần. */
    public void shutdown() {
        if (shutDownDone) {
            return;
        }
        shutDownDone = true;
        running = false;
        if (mcSock != null) {
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                if (states[ch].joined) {
                    try {
                        mcSock.leaveGroup(new InetSocketAddress(groups[ch], Protocol.MULTICAST_PORT), nif);
                    } catch (IOException ignored) {
                        // bỏ qua
                    }
                    states[ch].joined = false;
                }
            }
            mcSock.close();
        }
        if (uniSock != null) {
            uniSock.close();
        }
        replySock.close();
        if (csv != null) {
            csv.close();
        }
        print("[THOAT] Receiver da dung.");
    }

    // ------------------------------------------------------------------
    // API trạng thái cho giao diện UI
    // ------------------------------------------------------------------
    public boolean isJoined(int ch) {
        synchronized (stateLock) {
            return states[ch].joined;
        }
    }

    public long getReceived(int ch) {
        synchronized (stateLock) {
            return states[ch].received;
        }
    }

    public long getLost(int ch) {
        synchronized (stateLock) {
            return states[ch].lost;
        }
    }

    public long getDuplicates(int ch) {
        synchronized (stateLock) {
            return states[ch].duplicates;
        }
    }

    public long getLate(int ch) {
        synchronized (stateLock) {
            return states[ch].late;
        }
    }

    public int getLastSeq(int ch) {
        synchronized (stateLock) {
            return states[ch].lastSeq;
        }
    }

    public long getTotalReceived() {
        synchronized (stateLock) {
            long n = 0;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                n += states[ch].received;
            }
            return n;
        }
    }

    public long getTotalLost() {
        synchronized (stateLock) {
            long n = 0;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                n += states[ch].lost;
            }
            return n;
        }
    }

    public long getTotalDuplicates() {
        synchronized (stateLock) {
            long n = 0;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                n += states[ch].duplicates;
            }
            return n;
        }
    }

    public long getTotalLate() {
        synchronized (stateLock) {
            long n = 0;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                n += states[ch].late;
            }
            return n;
        }
    }

    public long getWrongIdCount() {
        synchronized (stateLock) {
            return wrongIdCount;
        }
    }

    public long getBadFormatCount() {
        synchronized (stateLock) {
            return badFormatCount;
        }
    }

    public int getReplyPort() {
        return replyPort;
    }

    public int getUnicastPort() {
        return unicastPort;
    }

    public boolean isUnicastReceiving() {
        return uniSock != null;
    }

    public String getTransportLabel() {
        return transportLabel();
    }

    public String getDiscoverPeersText() {
        return NetUtils.describePeers(discoverPeers);
    }

    public String getInterfaceText() {
        return NetUtils.describe(nif);
    }
}
