package bai08.net;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.StandardSocketOptions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** Tiện ích liệt kê, chọn card mạng và cấu hình multicast. */
public final class NetUtils {

    private NetUtils() {
    }

    /** Danh sách card mạng IPv4 đang bật, hỗ trợ multicast; card không phải loopback đứng trước. */
    public static List<NetworkInterface> multicastInterfaces() throws SocketException {
        return usableInterfaces(true, false);
    }

    /**
     * Danh sách card mạng IPv4 đang bật. requireMulticast lọc card hỗ trợ multicast;
     * preferTailscale đưa card Tailscale lên đầu (dùng cho chế độ unicast qua Tailscale).
     */
    public static List<NetworkInterface> usableInterfaces(boolean requireMulticast, boolean preferTailscale)
            throws SocketException {
        List<NetworkInterface> result = new ArrayList<>();
        Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
        if (en != null) {
            for (NetworkInterface ni : Collections.list(en)) {
                try {
                    if (!ni.isUp() || !hasIpv4(ni)) {
                        continue;
                    }
                    if (requireMulticast && !ni.supportsMulticast()) {
                        continue;
                    }
                    result.add(ni);
                } catch (SocketException ignored) {
                    // bỏ qua card mạng lỗi
                }
            }
        }
        result.sort(Comparator.comparingInt((NetworkInterface ni) -> rank(ni, preferTailscale))
                .thenComparing(NetworkInterface::getName));
        return result;
    }

    private static boolean hasIpv4(NetworkInterface ni) {
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNonLinkLocalIpv4(NetworkInterface ni) {
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address && !ia.getAddress().isLinkLocalAddress()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Thứ hạng card mạng: 0 = ưu tiên nhất. Khi preferTailscale = false:
     * 0 = IPv4 thường, 1 = chỉ có IPv4 link-local (169.254.x.x), 2 = loopback.
     * Khi preferTailscale = true: 0 = Tailscale, 1 = IPv4 thường, 2 = link-local, 3 = loopback.
     */
    private static int rank(NetworkInterface ni, boolean preferTailscale) {
        if (isLoopback(ni)) {
            return preferTailscale ? 3 : 2;
        }
        if (preferTailscale && isTailscale(ni)) {
            return 0;
        }
        int base = hasNonLinkLocalIpv4(ni) ? 0 : 1;
        return preferTailscale ? base + 1 : base;
    }

    public static boolean isLoopback(NetworkInterface ni) {
        try {
            return ni.isLoopback();
        } catch (SocketException e) {
            return false;
        }
    }

    /** IPv4 của Tailscale thuộc dải 100.64.0.0/10 (CGNAT). */
    public static boolean isTailscaleIp(InetAddress addr) {
        if (!(addr instanceof Inet4Address)) {
            return false;
        }
        byte[] b = addr.getAddress();
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        return first == 100 && second >= 64 && second <= 127;
    }

    /** Card mạng Tailscale: tên chứa "tailscale" hoặc có IPv4 trong dải 100.64.0.0/10. */
    public static boolean isTailscale(NetworkInterface ni) {
        String text = (ni.getName() + " " + ni.getDisplayName()).toLowerCase(Locale.ROOT);
        if (text.contains("tailscale")) {
            return true;
        }
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address && isTailscaleIp(ia.getAddress())) {
                return true;
            }
        }
        return false;
    }

    /** IPv4 Tailscale (100.64.0.0/10) của card mạng; null nếu card chưa có IP Tailscale. */
    public static String tailscaleIpv4(NetworkInterface ni) {
        if (ni == null) {
            return null;
        }
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address && isTailscaleIp(ia.getAddress())) {
                return ia.getAddress().getHostAddress();
            }
        }
        return null;
    }

    /**
     * Tìm card mạng Tailscale đã có IP 100.64.0.0/10 (đã đăng nhập và kết nối Tailscale).
     * Trả về null nếu Tailscale chưa sẵn sàng hoặc card chỉ có IPv4 link-local 169.254.x.x.
     */
    public static NetworkInterface findTailscaleInterface() throws SocketException {
        for (NetworkInterface ni : usableInterfaces(false, true)) {
            if (isTailscale(ni) && tailscaleIpv4(ni) != null) {
                return ni;
            }
        }
        return null;
    }

    /**
     * Phân tích danh sách peer dạng "ip[:port],ip[:port],..." (mặc định cổng defaultPort).
     */
    public static List<InetSocketAddress> parsePeers(String spec, int defaultPort) {
        List<InetSocketAddress> result = new ArrayList<>();
        if (spec == null) {
            return result;
        }
        for (String raw : spec.split(",")) {
            String s = raw.trim();
            if (s.isEmpty()) {
                continue;
            }
            String host = s;
            int port = defaultPort;
            int colon = s.lastIndexOf(':');
            if (colon > 0 && s.indexOf(':') == colon) {
                host = s.substring(0, colon);
                try {
                    port = Integer.parseInt(s.substring(colon + 1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Cong khong hop le trong peer: " + s);
                }
                if (port < 1 || port > 65535) {
                    throw new IllegalArgumentException("Cong phai trong khoang 1..65535: " + s);
                }
            }
            try {
                InetAddress addr = InetAddress.getByName(host);
                result.add(new InetSocketAddress(addr, port));
            } catch (IOException e) {
                throw new IllegalArgumentException("Khong phan giai duoc dia chi peer: " + host);
            }
        }
        return result;
    }

    /** Chuỗi mô tả danh sách peer để in ra console. */
    public static String describePeers(List<InetSocketAddress> peers) {
        if (peers == null || peers.isEmpty()) {
            return "(khong co)";
        }
        StringBuilder sb = new StringBuilder();
        for (InetSocketAddress p : peers) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(p.getAddress().getHostAddress()).append(':').append(p.getPort());
        }
        return sb.toString();
    }

    /** Mô tả card mạng: tên - tên hiển thị [IPv4] (loopback). */
    public static String describe(NetworkInterface ni) {
        StringBuilder sb = new StringBuilder();
        sb.append(ni.getName()).append(" - ").append(ni.getDisplayName());
        List<String> ips = new ArrayList<>();
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address) {
                ips.add(ia.getAddress().getHostAddress());
            }
        }
        if (!ips.isEmpty()) {
            sb.append(" [").append(String.join(", ", ips)).append("]");
        }
        if (isLoopback(ni)) {
            sb.append(" (loopback)");
        }
        return sb.toString();
    }

    /** IPv4 đầu tiên (ưu tiên không link-local) của card mạng; null nếu không có. */
    public static String firstIpv4(NetworkInterface ni) {
        if (ni == null) {
            return null;
        }
        String linkLocal = null;
        for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
            if (ia.getAddress() instanceof Inet4Address) {
                if (!ia.getAddress().isLinkLocalAddress()) {
                    return ia.getAddress().getHostAddress();
                }
                if (linkLocal == null) {
                    linkLocal = ia.getAddress().getHostAddress();
                }
            }
        }
        return linkLocal;
    }

    private static String names(List<NetworkInterface> list) {
        StringBuilder sb = new StringBuilder();
        for (NetworkInterface ni : list) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(ni.getName());
        }
        return sb.toString();
    }

    /**
     * Chọn card mạng: theo tên truyền vào (--iface) hoặc hỏi người dùng qua stdin.
     */
    public static NetworkInterface chooseInterface(String requested, BufferedReader in, PrintStream out)
            throws IOException {
        return chooseInterface(requested, in, out, true, false);
    }

    /**
     * Chọn card mạng theo tên (--iface), hoặc hỏi người dùng. Tên "tailscale" được
     * hiểu là card Tailscale. requireMulticast = false cho phép card không hỗ trợ multicast
     * (chế độ unicast qua Tailscale).
     */
    public static NetworkInterface chooseInterface(String requested, BufferedReader in, PrintStream out,
            boolean requireMulticast, boolean preferTailscale) throws IOException {
        List<NetworkInterface> list = usableInterfaces(requireMulticast, preferTailscale);
        if (list.isEmpty()) {
            throw new IOException("Khong tim thay card mang nao dang hoat dong"
                    + (requireMulticast ? " va ho tro multicast." : "."));
        }
        if (requested != null && !requested.trim().isEmpty()) {
            String want = requested.trim();
            for (NetworkInterface ni : list) {
                if (ni.getName().equalsIgnoreCase(want) || ni.getDisplayName().equalsIgnoreCase(want)
                        || (want.equalsIgnoreCase("tailscale") && isTailscale(ni))) {
                    return ni;
                }
            }
            throw new IOException("Khong tim thay card mang \"" + want + "\". Card kha dung: " + names(list));
        }
        out.println(requireMulticast ? "Cac card mang ho tro multicast:" : "Cac card mang dang hoat dong:");
        for (int i = 0; i < list.size(); i++) {
            out.printf("  %d. %s%n", i + 1, describe(list.get(i)));
        }
        out.flush();
        while (true) {
            out.print("Chon card mang [1-" + list.size() + "] (Enter = 1): ");
            out.flush();
            String line = in.readLine();
            if (line == null) {
                throw new IOException("Khong doc duoc lua chon card mang");
            }
            line = line.trim();
            if (line.isEmpty()) {
                return list.get(0);
            }
            try {
                int idx = Integer.parseInt(line);
                if (idx >= 1 && idx <= list.size()) {
                    return list.get(idx - 1);
                }
            } catch (NumberFormatException ignored) {
                // nhập lại
            }
            out.println("Lua chon khong hop le, nhap lai.");
        }
    }

    /** Bật/tắt loopback multicast trên socket gửi. */
    public static void setMulticastLoopback(MulticastSocket sock, boolean enabled) throws IOException {
        try {
            sock.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, enabled);
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            @SuppressWarnings("deprecation")
            boolean disable = !enabled;
            sock.setLoopbackMode(disable);
        }
    }

    public static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown-host";
        }
    }
}
