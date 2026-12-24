package bai08.sender;

import bai08.net.NetUtils;
import bai08.protocol.AnnouncePacket;
import bai08.protocol.DiscoverPacket;
import bai08.protocol.DiscoverReplyPacket;
import bai08.protocol.PacketCodec;
import bai08.protocol.PacketException;
import bai08.protocol.Protocol;
import bai08.util.CsvLog;
import bai08.util.TimeUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Máy phát (Sender) của BT01 - Bảng tin phát sóng nhiều kênh.
 *
 * <ul>
 *   <li>Phát thông báo multicast tới 3 kênh 239.255.5.1, .2, .3 cổng 5050.</li>
 *   <li>Phát lặp "thông báo ghim" mỗi 10 giây (cùng messageId, seq mới).</li>
 *   <li>Nghe DISCOVER trên kênh điều khiển 239.255.5.4 và trả lời unicast.</li>
 *   <li>Cho phép đổi TTL / loopback để làm thí nghiệm.</li>
 * </ul>
 */
public final class SenderApp {

    /** Tùy chọn dòng lệnh của Sender. */
    public static final class Options {
        public String iface;
        public int ttl = Protocol.DEFAULT_TTL;
        public boolean loopback = true;
        public String name;
        public String logPath;
        /** multicast (mặc định) | unicast (qua Tailscale/VPN) | both. */
        public String transport = "multicast";
        /** Danh sách IP[:cổng] máy nhận khi dùng unicast/both. */
        public List<InetSocketAddress> peers = new ArrayList<>();
        /** Cổng nghe DISCOVER unicast (mặc định 15050). */
        public int unicastPort = Protocol.UNICAST_PORT;
        /** Nhận log thay cho console (dùng cho giao diện UI). */
        public java.util.function.Consumer<String> logListener;
    }

    private static final class PinnedMessage {
        final int messageId;
        final String text;

        PinnedMessage(int messageId, String text) {
            this.messageId = messageId;
            this.text = text;
        }
    }

    private final NetworkInterface nif;
    private final String transport;
    private final List<InetSocketAddress> peers;
    private final boolean useMulticast;
    private final boolean useUnicast;
    private final int unicastPort;
    private final String senderName;
    private final long sourceId;
    private final InetAddress[] groups = new InetAddress[Protocol.LAST_CHANNEL + 1];
    private final InetAddress controlAddr;
    private final AtomicInteger[] seq = new AtomicInteger[Protocol.LAST_CHANNEL + 1];
    private final AtomicLong[] chPackets = new AtomicLong[Protocol.LAST_CHANNEL + 1];
    private final AtomicLong[] chBytes = new AtomicLong[Protocol.LAST_CHANNEL + 1];
    private final AtomicInteger messageIds = new AtomicInteger(0);
    private final AtomicLong totalPackets = new AtomicLong();
    private final AtomicLong totalBytes = new AtomicLong();
    private final AtomicLong discoverRequests = new AtomicLong();
    private final AtomicLong discoverReplies = new AtomicLong();
    private final Object sendLock = new Object();
    private final Object printLock = new Object();
    private final Object pinLock = new Object();
    private final boolean interactive;
    private final long startMs = System.currentTimeMillis();
    private final CsvLog csv;

    private final int initialTtl;
    private final boolean initialLoopback;
    private final java.util.function.Consumer<String> logListener;
    private volatile boolean shutDownDone;

    private volatile int ttl;
    private volatile boolean loopback;
    private volatile boolean running = true;
    private volatile PinnedMessage pinned;

    private MulticastSocket sendSock;
    private MulticastSocket ctrlSock;
    private DatagramSocket unicastSock;
    private DatagramSocket ucastCtrlSock;
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> pinTask;
    private Thread ctrlThread;

    public SenderApp(Options opt, NetworkInterface nif) throws IOException {
        this.nif = nif;
        this.logListener = opt.logListener;
        String tr = opt.transport == null ? "multicast" : opt.transport.trim().toLowerCase(Locale.ROOT);
        if (!tr.equals("multicast") && !tr.equals("unicast") && !tr.equals("both")) {
            throw new IOException("Phuong thuc khong hop le: " + opt.transport
                    + " (chon multicast, unicast hoac both)");
        }
        this.transport = tr;
        this.peers = Collections.unmodifiableList(new ArrayList<>(opt.peers));
        this.useMulticast = !tr.equals("unicast");
        this.useUnicast = tr.equals("unicast") || (tr.equals("both") && !peers.isEmpty());
        if (useUnicast && peers.isEmpty()) {
            throw new IOException("Che do unicast/Tailscale can it nhat mot may nhan: --peers <ip>[,<ip>...]");
        }
        if (opt.unicastPort < 1 || opt.unicastPort > 65535) {
            throw new IOException("Cong unicast (--port) phai trong khoang 1..65535");
        }
        this.unicastPort = opt.unicastPort;
        this.initialTtl = opt.ttl;
        this.initialLoopback = opt.loopback;
        this.ttl = opt.ttl;
        this.loopback = opt.loopback;
        this.interactive = System.console() != null;
        this.senderName = (opt.name == null || opt.name.trim().isEmpty())
                ? "Sender@" + NetUtils.hostName() : opt.name.trim();
        if (senderName.getBytes(StandardCharsets.UTF_8).length > Protocol.MAX_SENDER_NAME_BYTES) {
            throw new IOException("Ten nguon phat (--name) qua dai, toi da "
                    + Protocol.MAX_SENDER_NAME_BYTES + " byte UTF-8");
        }
        long id = new SecureRandom().nextLong();
        this.sourceId = id == 0 ? 1L : id;

        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            groups[ch] = InetAddress.getByName(Protocol.channelGroup(ch));
            seq[ch] = new AtomicInteger(0);
            chPackets[ch] = new AtomicLong();
            chBytes[ch] = new AtomicLong();
        }
        controlAddr = InetAddress.getByName(Protocol.controlGroup());

        this.csv = opt.logPath == null || opt.logPath.trim().isEmpty() ? null
                : new CsvLog(opt.logPath, "send_ts_ms,channel,seq,message_id,pinned,bytes,content");

        openSockets();
    }

    private void openSockets() throws IOException {
        // Socket gửi multicast (cổng tạm). Không bind cố định để tránh đụng cổng 5050.
        sendSock = new MulticastSocket();
        if (useMulticast) {
            try {
                sendSock.setNetworkInterface(nif);
            } catch (IOException e) {
                // Một số driver Wi-Fi tren Windows tu choi IP_MULTICAST_IF: dung card mac dinh.
                print("[CANH BAO] Khong dat duoc card mang gui " + nif.getName() + " (" + e.getMessage()
                        + ") -> tiep tuc voi card mac dinh cua he dieu hanh.");
            }
            sendSock.setTimeToLive(initialTtl);
            NetUtils.setMulticastLoopback(sendSock, initialLoopback);
        }

        // Socket unicast: gửi ANNOUNCE tới peer (Tailscale) và trả lời DISCOVER.
        unicastSock = new DatagramSocket();

        // Socket nghe DISCOVER multicast trên 239.255.5.4:5050.
        ctrlSock = null;
        if (useMulticast) {
            ctrlSock = new MulticastSocket(null);
            ctrlSock.setReuseAddress(true);
            ctrlSock.bind(new InetSocketAddress(Protocol.MULTICAST_PORT));
            ctrlSock.setTimeToLive(1);
            try {
                ctrlSock.joinGroup(new InetSocketAddress(controlAddr, Protocol.MULTICAST_PORT), nif);
            } catch (IOException e) {
                print("[CANH BAO] Khong tham gia duoc kenh dieu khien multicast " + Protocol.controlGroup()
                        + " tren card " + nif.getName() + " (" + e.getMessage() + ")");
            }
        }

        // Socket nghe DISCOVER unicast (Tailscale/VPN) tại cổng riêng 15050.
        ucastCtrlSock = null;
        if (useUnicast) {
            DatagramSocket us = new DatagramSocket(null);
            us.setReuseAddress(true);
            try {
                us.bind(new InetSocketAddress(unicastPort));
            } catch (IOException e) {
                us.close();
                throw new IOException("Khong bind duoc cong unicast " + unicastPort + " (" + e.getMessage()
                        + "). Dung --port <cong khac>.");
            }
            ucastCtrlSock = us;
        }
    }

    private String transportLabel() {
        if (useMulticast && useUnicast) {
            return "multicast + unicast (Tailscale)";
        }
        if (useUnicast) {
            return "unicast (Tailscale)";
        }
        return "multicast";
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

    /** Khởi động các luồng nền (nghe DISCOVER, hẹn giờ ghim). Gọi một lần sau khi tạo. */
    public void startServices() {
        synchronized (this) {
            if (scheduler != null) {
                return;
            }
            startControlListener();
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "pin-scheduler");
                t.setDaemon(true);
                return t;
            });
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
                    broadcastNew(line);
                } else if (!handleCommand(line)) {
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
        print(" BAI08 - NHOM 05 - SENDER - BANG TIN PHAT SONG NHIEU KENH (BT01)");
        print(" Nhan dang goi : " + Protocol.MAGIC_TEXT + " | Card mang: " + NetUtils.describe(nif));
        print(" Kenh phat     : 239.255.5.1, 239.255.5.2, 239.255.5.3 | Cong: "
                + Protocol.MULTICAST_PORT);
        print(" Kenh dieu khien: " + Protocol.controlGroup() + ":" + Protocol.MULTICAST_PORT
                + " | Tra loi unicast: cong " + Protocol.UNICAST_REPLY_PORT);
        print(" Ten nguon     : " + senderName);
        print(" Phuong thuc   : " + transportLabel()
                + (useUnicast ? " | Cong unicast: " + unicastPort
                + " | May nhan: " + NetUtils.describePeers(peers) : ""));
        print(" TTL = " + ttl + " | Loopback = " + (loopback ? "on" : "off")
                + " | Phat lap thong bao ghim moi 10 giay");
        if (csv != null) {
            print(" Ghi log CSV   : " + csv.getPath());
        }
        print(" Go noi dung thong bao de phat toi ca 3 kenh. Go /help de xem lenh.");
        print(sep);
    }

    private void printHelp() {
        print("------------------------------------------------------------------");
        print(" LENH SENDER:");
        print("  <noi dung>         Phat thong bao toi ca 3 kenh (khong bat dau bang /)");
        print("  /pin <noi dung>    Dat thong bao ghim, phat lap moi "
                + (Protocol.PINNED_INTERVAL_MS / 1000) + " giay");
        print("  /unpin             Bo thong bao ghim");
        print("  /ttl <0..255>      Doi TTL gui multicast (thi nghiem TTL 0 va 1)");
        print("  /loopback <on|off> Bat/tat loopback multicast");
        print("  /status            Xem thong ke");
        print("  /help              Xem huong dan");
        print("  /quit              Thoat");
        print("------------------------------------------------------------------");
    }

    // ------------------------------------------------------------------
    // Gửi thông báo
    // ------------------------------------------------------------------
    private void broadcastNew(String text) {
        try {
            int msgId = messageIds.incrementAndGet();
            sendToAllChannels(text, false, msgId);
        } catch (IllegalArgumentException e) {
            print("[LOI] " + e.getMessage());
        } catch (IOException e) {
            print("[LOI] Gui that bai: " + e.getMessage());
        }
    }

    private void doPin(String text) {
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        if (content.length > Protocol.MAX_CONTENT_BYTES) {
            print("[LOI] Noi dung qua dai: " + content.length + " byte (toi da "
                    + Protocol.MAX_CONTENT_BYTES + " byte UTF-8)");
            return;
        }
        int msgId = messageIds.incrementAndGet();
        synchronized (pinLock) {
            pinned = new PinnedMessage(msgId, text);
            if (pinTask != null) {
                pinTask.cancel(false);
            }
            pinTask = scheduler.scheduleAtFixedRate(this::sendPinnedIfAny,
                    Protocol.PINNED_INTERVAL_MS, Protocol.PINNED_INTERVAL_MS, TimeUnit.MILLISECONDS);
        }
        try {
            sendToAllChannels(text, true, msgId);
            print("[GHIM] Da dat thong bao ghim (msgId=" + msgId + "), se phat lap moi "
                    + (Protocol.PINNED_INTERVAL_MS / 1000) + " giay.");
        } catch (IOException e) {
            print("[LOI] Gui thong bao ghim that bai: " + e.getMessage());
        }
    }

    private void doUnpin() {
        synchronized (pinLock) {
            pinned = null;
            if (pinTask != null) {
                pinTask.cancel(false);
                pinTask = null;
            }
        }
        print("[GHIM] Da bo thong bao ghim.");
    }

    private void sendPinnedIfAny() {
        PinnedMessage p = pinned;
        if (p == null || !running) {
            return;
        }
        try {
            sendToAllChannels(p.text, true, p.messageId);
        } catch (Exception e) {
            if (running) {
                print("[LOI] Phat lap thong bao ghim that bai: " + e.getMessage());
            }
        }
    }

    private void sendToAllChannels(String text, boolean pinnedFlag, int msgId) throws IOException {
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        if (content.length > Protocol.MAX_CONTENT_BYTES) {
            throw new IllegalArgumentException("Noi dung qua dai: " + content.length
                    + " byte (toi da " + Protocol.MAX_CONTENT_BYTES + " byte UTF-8)");
        }
        long now = System.currentTimeMillis();
        StringBuilder summary = new StringBuilder();
        int packetBytes;
        synchronized (sendLock) {
            packetBytes = AnnouncePacket.HEADER_BYTES + content.length;
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                int s = seq[ch].incrementAndGet();
                AnnouncePacket packet = new AnnouncePacket(pinnedFlag, ch, sourceId, s, now, msgId, content);
                byte[] data = PacketCodec.encodeAnnounce(packet);
                int sends = 0;
                if (useMulticast) {
                    sendSock.send(new DatagramPacket(data, data.length, groups[ch], Protocol.MULTICAST_PORT));
                    sends++;
                }
                if (useUnicast) {
                    for (InetSocketAddress peer : peers) {
                        unicastSock.send(new DatagramPacket(data, data.length,
                                peer.getAddress(), peer.getPort()));
                        sends++;
                    }
                }
                if (sends == 0) {
                    throw new IOException("Khong co duong gui: chua bat multicast va chua co --peers");
                }
                chPackets[ch].incrementAndGet();
                chBytes[ch].addAndGet((long) data.length * sends);
                totalPackets.addAndGet(sends);
                totalBytes.addAndGet((long) data.length * sends);
                if (csv != null) {
                    csv.row(now, ch, s, msgId, pinnedFlag ? 1 : 0, data.length, text);
                }
                if (ch > Protocol.FIRST_CHANNEL) {
                    summary.append(", ");
                }
                summary.append("kenh ").append(ch).append(" seq ").append(s);
            }
        }
        if (useUnicast) {
            summary.append(" | unicast ").append(peers.size()).append(" may");
        }
        String oneLine = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        if (oneLine.length() > 60) {
            oneLine = oneLine.substring(0, 60) + "...";
        }
        print("[PHAT " + TimeUtil.clock(now) + "] " + (pinnedFlag ? "[GHIM] " : "")
                + "\"" + oneLine + "\" | " + packetBytes + " byte/goi | " + summary);
    }

    // ------------------------------------------------------------------
    // Nghe DISCOVER và trả lời unicast
    // ------------------------------------------------------------------
    private void startControlListener() {
        if (ctrlSock != null) {
            startControlListener(ctrlSock, "discover-listener");
        }
        if (ucastCtrlSock != null) {
            startControlListener(ucastCtrlSock, "discover-listener-unicast");
        }
    }

    private void startControlListener(DatagramSocket listenSock, String threadName) {
        ctrlThread = new Thread(() -> {
            byte[] buf = new byte[Protocol.BUFFER_SIZE];
            while (running) {
                DatagramPacket dp = new DatagramPacket(buf, buf.length);
                try {
                    listenSock.receive(dp);
                } catch (IOException e) {
                    if (running) {
                        print("[LOI] Luong nghe DISCOVER dung: " + e.getMessage());
                    }
                    break;
                }
                byte[] data = dp.getData();
                int off = dp.getOffset();
                int len = dp.getLength();
                String ip = dp.getAddress() != null ? dp.getAddress().getHostAddress() : "?";
                if (!PacketCodec.hasValidMagic(data, off, len)) {
                    print("[DISCOVER] Bo qua goi sai nhan dang tu " + ip + " (" + len + " byte)");
                    continue;
                }
                if (PacketCodec.packetType(data, off, len) != Protocol.TYPE_DISCOVER) {
                    continue;
                }
                try {
                    DiscoverPacket discover = PacketCodec.decodeDiscover(data, off, len);
                    discoverRequests.incrementAndGet();
                    DiscoverReplyPacket reply = DiscoverReplyPacket.ofText(sourceId,
                            Protocol.MULTICAST_PORT,
                            new int[]{Protocol.FIRST_CHANNEL, 2, Protocol.LAST_CHANNEL}, senderName);
                    byte[] replyBytes = PacketCodec.encodeDiscoverReply(reply);
                    unicastSock.send(new DatagramPacket(replyBytes, replyBytes.length,
                            dp.getAddress(), discover.getReplyPort()));
                    discoverReplies.incrementAndGet();
                    print("[DISCOVER " + TimeUtil.clock(System.currentTimeMillis()) + "] Tu " + ip
                            + " (cong " + discover.getReplyPort() + ") -> da tra loi unicast");
                } catch (PacketException e) {
                    print("[DISCOVER] Goi khong hop le tu " + ip + ": " + e.getMessage());
                } catch (IOException e) {
                    print("[DISCOVER] Tra loi unicast toi " + ip + " that bai: " + e.getMessage());
                }
            }
        }, threadName);
        ctrlThread.setDaemon(true);
        ctrlThread.start();
    }

    // ------------------------------------------------------------------
    // Lệnh
    // ------------------------------------------------------------------
    private boolean handleCommand(String line) {
        String[] parts = line.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        String arg = parts.length > 1 ? parts[1].trim() : "";
        switch (cmd) {
            case "/help":
                printHelp();
                return true;
            case "/pin":
                if (arg.isEmpty()) {
                    print("[LOI] Cu phap: /pin <noi dung>");
                } else {
                    doPin(arg);
                }
                return true;
            case "/unpin":
                doUnpin();
                return true;
            case "/ttl":
                setTtl(arg);
                return true;
            case "/loopback":
                setLoopback(arg);
                return true;
            case "/status":
                printStatus();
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

    private void setTtl(String arg) {
        try {
            applyTtl(Integer.parseInt(arg));
        } catch (NumberFormatException e) {
            print("[LOI] Cu phap: /ttl <0..255>");
        }
    }

    /** Đặt TTL cho socket gửi multicast; trả về true nếu thành công. */
    public boolean applyTtl(int value) {
        if (value < 0 || value > 255) {
            print("[LOI] TTL phai trong khoang 0..255");
            return false;
        }
        try {
            sendSock.setTimeToLive(value);
            ttl = value;
            print("[TTL] Da dat TTL = " + value + " cho socket gui multicast.");
            return true;
        } catch (IOException e) {
            print("[LOI] Khong dat duoc TTL: " + e.getMessage());
            return false;
        }
    }

    private void setLoopback(String arg) {
        String v = arg.toLowerCase(Locale.ROOT);
        if (v.equals("on") || v.equals("true") || v.equals("1")) {
            applyLoopback(true);
        } else if (v.equals("off") || v.equals("false") || v.equals("0")) {
            applyLoopback(false);
        } else {
            print("[LOI] Cu phap: /loopback <on|off>");
        }
    }

    /** Bật/tắt loopback multicast; trả về true nếu thành công. */
    public boolean applyLoopback(boolean value) {
        try {
            NetUtils.setMulticastLoopback(sendSock, value);
            loopback = value;
            print("[LOOPBACK] Da bat/tat loopback multicast: " + (value ? "on" : "off"));
            return true;
        } catch (IOException e) {
            print("[LOI] Khong doi duoc loopback: " + e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------
    // API cho giao diện UI
    // ------------------------------------------------------------------
    /** Phát một thông báo tới cả 3 kênh. */
    public void sendMessage(String text) {
        broadcastNew(text);
    }

    /** Đặt thông báo ghim (phát ngay và lặp mỗi 10 giây). */
    public void pinMessage(String text) {
        doPin(text);
    }

    /** Bỏ thông báo ghim. */
    public void unpinMessage() {
        doUnpin();
    }

    public String getSenderName() {
        return senderName;
    }

    public long getSourceId() {
        return sourceId;
    }

    public long getChannelPackets(int ch) {
        return chPackets[ch].get();
    }

    public long getChannelBytes(int ch) {
        return chBytes[ch].get();
    }

    public int getLastSeq(int ch) {
        return seq[ch].get();
    }

    public long getTotalPackets() {
        return totalPackets.get();
    }

    public long getTotalBytes() {
        return totalBytes.get();
    }

    public double getElapsedSeconds() {
        return Math.max(1L, System.currentTimeMillis() - startMs) / 1000.0;
    }

    public boolean isPinned() {
        return pinned != null;
    }

    public String getPinnedText() {
        PinnedMessage p = pinned;
        return p == null ? "" : p.text;
    }

    public String getTransportLabel() {
        return transportLabel();
    }

    public String getPeersText() {
        return useUnicast ? NetUtils.describePeers(peers) : "(khong co)";
    }

    public String getInterfaceText() {
        return NetUtils.describe(nif);
    }

    public int getTtl() {
        return ttl;
    }

    public boolean isLoopback() {
        return loopback;
    }

    public int getUnicastPort() {
        return unicastPort;
    }

    private void printStatus() {
        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);
        double elapsedSec = elapsedMs / 1000.0;
        double kbitPerSec = (totalBytes.get() * 8.0 / 1000.0) / elapsedSec;
        PinnedMessage p = pinned;
        int nextId = messageIds.get() + 1;
        StringBuilder sb = new StringBuilder();
        sb.append("==== THONG KE SENDER (BAI08-NHOM05) ====").append(System.lineSeparator());
        sb.append(String.format(" Ten nguon        : %s%n", senderName));
        sb.append(String.format(" sourceId         : %d%n", sourceId));
        sb.append(String.format(" Card mang        : %s%n", NetUtils.describe(nif)));
        sb.append(String.format(" Phuong thuc      : %s%n", transportLabel()));
        sb.append(String.format(" Peer unicast     : %s%n",
                useUnicast ? "cong " + unicastPort + " | " + NetUtils.describePeers(peers) : "(khong co)"));
        sb.append(String.format(" TTL / loopback   : %d / %s%n", ttl, loopback ? "on" : "off"));
        sb.append(String.format(" Thoi gian chay   : %.1f giay%n", elapsedSec));
        sb.append(String.format(" Thong bao ghim   : %s%n",
                p == null ? "(khong co)" : "msgId=" + p.messageId + " \"" + abbrev(p.text) + "\""));
        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            sb.append(String.format(" Kenh %d (%s): %d goi | %d byte | seq cuoi = %d%n",
                    ch, Protocol.channelGroup(ch), chPackets[ch].get(), chBytes[ch].get(), seq[ch].get()));
        }
        sb.append(String.format(" Tong cong        : %d goi | %d byte (payload UDP) | TB %.3f kbit/s%n",
                totalPackets.get(), totalBytes.get(), kbitPerSec));
        sb.append(String.format(" messageId ke tiep: %d%n", nextId));
        sb.append(String.format(" DISCOVER         : nhan %d yeu cau, da tra loi %d%n",
                discoverRequests.get(), discoverReplies.get()));
        sb.append("========================================");
        print(sb.toString());
    }

    private static String abbrev(String s) {
        String one = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        return one.length() > 40 ? one.substring(0, 40) + "..." : one;
    }

    /** Dừng Sender, đóng socket. Gọi được nhiều lần. */
    public void shutdown() {
        if (shutDownDone) {
            return;
        }
        shutDownDone = true;
        running = false;
        synchronized (pinLock) {
            if (pinTask != null) {
                pinTask.cancel(false);
            }
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        closeQuietly(ctrlSock);
        closeQuietly(ucastCtrlSock);
        closeQuietly(sendSock);
        closeQuietly(unicastSock);
        if (csv != null) {
            csv.close();
        }
        print("[THOAT] Sender da dung.");
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
                // bỏ qua
            }
        }
    }
}
