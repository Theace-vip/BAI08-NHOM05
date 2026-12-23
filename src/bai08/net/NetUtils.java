package bai08.net;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.net.Inet4Address;
import java.net.InetAddress;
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

/** Tiện ích liệt kê, chọn card mạng và cấu hình multicast. */
public final class NetUtils {

    private NetUtils() {
    }

    /** Danh sách card mạng IPv4 đang bật, hỗ trợ multicast; card không phải loopback đứng trước. */
    public static List<NetworkInterface> multicastInterfaces() throws SocketException {
        List<NetworkInterface> result = new ArrayList<>();
        Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
        if (en != null) {
            for (NetworkInterface ni : Collections.list(en)) {
                try {
                    if (ni.isUp() && ni.supportsMulticast() && hasIpv4(ni)) {
                        result.add(ni);
                    }
                } catch (SocketException ignored) {
                    // bỏ qua card mạng lỗi
                }
            }
        }
        result.sort(Comparator.comparingInt(NetUtils::rank).thenComparing(NetworkInterface::getName));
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

    /** 0 = IPv4 thường, 1 = chỉ có IPv4 link-local (169.254.x.x), 2 = loopback. */
    private static int rank(NetworkInterface ni) {
        if (isLoopback(ni)) {
            return 2;
        }
        return hasNonLinkLocalIpv4(ni) ? 0 : 1;
    }

    public static boolean isLoopback(NetworkInterface ni) {
        try {
            return ni.isLoopback();
        } catch (SocketException e) {
            return false;
        }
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
        List<NetworkInterface> list = multicastInterfaces();
        if (list.isEmpty()) {
            throw new IOException("Khong tim thay card mang nao dang hoat dong va ho tro multicast.");
        }
        if (requested != null && !requested.trim().isEmpty()) {
            String want = requested.trim();
            for (NetworkInterface ni : list) {
                if (ni.getName().equalsIgnoreCase(want) || ni.getDisplayName().equalsIgnoreCase(want)) {
                    return ni;
                }
            }
            throw new IOException("Khong tim thay card mang \"" + want + "\". Card kha dung: " + names(list));
        }
        out.println("Cac card mang ho tro multicast:");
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
