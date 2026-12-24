package bai08.ui;

import bai08.net.NetUtils;
import bai08.protocol.Protocol;
import bai08.receiver.ReceiverApp;
import bai08.sender.SenderApp;

import java.io.IOException;
import java.net.NetworkInterface;
import java.util.List;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Điểm vào giao diện đồ họa: mở màn hình kết nối rồi mở dashboard Server hoặc Client. */
public final class UiApp {

    private UiApp() {
    }

    /** Thông tin kết nối người dùng nhập ở màn hình Connect. */
    public static final class Conn {
        public String transport = "unicast";
        public String peers = "";
        public int port = Protocol.UNICAST_PORT;
        public String ifaceName = "";
        public String name = "";
    }

    public static void launch(String preRole) {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
            // dùng giao diện mặc định
        }
        SwingUtilities.invokeLater(() -> {
            ConnectFrame frame = new ConnectFrame(preRole);
            frame.setVisible(true);
        });
    }

    static String transportBadge(String transport) {
        switch (transport) {
            case "unicast":
                return "TAILSCALE · UNICAST";
            case "both":
                return "LAN + TAILSCALE";
            default:
                return "LAN · MULTICAST";
        }
    }

    /** Chọn card mạng theo tên, hoặc tự động (ưu tiên Tailscale). */
    static NetworkInterface pickInterface(String ifaceName, String transport) throws IOException {
        boolean unicastOnly = "unicast".equals(transport);
        if (ifaceName != null && !ifaceName.trim().isEmpty()) {
            String want = ifaceName.trim();
            for (NetworkInterface ni : NetUtils.usableInterfaces(!unicastOnly, unicastOnly)) {
                if (ni.getName().equalsIgnoreCase(want)) {
                    return ni;
                }
            }
            throw new IOException("Khong tim thay card mang \"" + want + "\"");
        }
        if (unicastOnly || "both".equals(transport)) {
            NetworkInterface ts = NetUtils.findTailscaleInterface();
            if (ts != null) {
                return ts;
            }
        }
        List<NetworkInterface> list = NetUtils.usableInterfaces(!unicastOnly, unicastOnly);
        if (list.isEmpty()) {
            throw new IOException("Khong tim thay card mang nao dang hoat dong");
        }
        return list.get(0);
    }

    /** Tạo Sender + dashboard Server (chưa hiển thị). */
    public static SenderFrame openSender(Conn conn) throws IOException {
        String transport = conn.transport == null ? "multicast" : conn.transport;
        if (!"multicast".equals(transport) && (conn.peers == null || conn.peers.trim().isEmpty())) {
            throw new IOException("Che do unicast/Tailscale can it nhat mot may nhan (--peers)");
        }
        SenderApp.Options opt = new SenderApp.Options();
        opt.transport = transport;
        opt.unicastPort = conn.port;
        if (conn.peers != null && !conn.peers.trim().isEmpty()) {
            opt.peers = NetUtils.parsePeers(conn.peers.trim(), conn.port);
        }
        if (conn.name != null && !conn.name.trim().isEmpty()) {
            opt.name = conn.name.trim();
        }
        NetworkInterface nif = pickInterface(conn.ifaceName, transport);
        SenderFrame frame = new SenderFrame(conn, nif, transportBadge(transport));
        opt.logListener = frame::appendLog;
        SenderApp app = new SenderApp(opt, nif);
        frame.attach(app);
        return frame;
    }

    /** Tạo Receiver + dashboard Client (chưa hiển thị). */
    public static ReceiverFrame openReceiver(Conn conn) throws IOException {
        String transport = conn.transport == null ? "multicast" : conn.transport;
        ReceiverApp.Options opt = new ReceiverApp.Options();
        opt.transport = transport;
        opt.unicastPort = conn.port;
        if (conn.peers != null && !conn.peers.trim().isEmpty()) {
            opt.peers = NetUtils.parsePeers(conn.peers.trim(), conn.port);
        }
        NetworkInterface nif = pickInterface(conn.ifaceName, transport);
        ReceiverFrame frame = new ReceiverFrame(conn, nif, transportBadge(transport));
        opt.logListener = frame::appendLog;
        opt.messageListener = frame::addMessage;
        ReceiverApp app = new ReceiverApp(opt, nif);
        frame.attach(app);
        return frame;
    }

    /** Mở dashboard Server/Sender và hiển thị. */
    public static SenderFrame showSender(Conn conn) throws IOException {
        SenderFrame f = openSender(conn);
        f.setVisible(true);
        return f;
    }

    /** Mở dashboard Client/Receiver và hiển thị. */
    public static ReceiverFrame showReceiver(Conn conn) throws IOException {
        ReceiverFrame f = openReceiver(conn);
        f.setVisible(true);
        return f;
    }
}
