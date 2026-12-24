package bai08;

import bai08.net.NetUtils;
import bai08.protocol.Protocol;
import bai08.receiver.ReceiverApp;
import bai08.sender.SenderApp;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Điểm vào chương trình BAI08-NHOM05 (BT01 - Bảng tin phát sóng nhiều kênh).
 *
 * <pre>
 *   java -jar BAI08-NHOM05.jar                          (menu chọn chế độ)
 *   java -jar BAI08-NHOM05.jar sender   [tùy chọn]
 *   java -jar BAI08-NHOM05.jar receiver [tùy chọn]
 *
 * Chế độ unicast/Tailscale (máy ở xa, khác mạng):
 *   sender   --transport unicast --peers 100.x.y.z[,100.a.b.c] [--iface tailscale]
 *   receiver --transport unicast --peers 100.x.y.z [--iface tailscale]
 * </pre>
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));

        BufferedReader consoleIn = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        try {
            if (args.length == 0) {
                launchUi(null);
                return;
            }
            String[] effective = args;
            String mode = effective[0].toLowerCase(Locale.ROOT);
            List<String> rest = new ArrayList<>(Arrays.asList(effective).subList(1, effective.length));
            if (mode.equals("ui") || mode.equals("gui") || mode.equals("app")) {
                launchUi(rest.isEmpty() ? null : rest.get(0));
            } else if (mode.equals("menu")) {
                String chosen = askMode(consoleIn);
                if (chosen == null) {
                    return;
                }
                if (chosen.equals("sender")) {
                    runSender(new ArrayList<>(), consoleIn);
                } else {
                    runReceiver(new ArrayList<>(), consoleIn);
                }
            } else if (mode.equals("sender") || mode.equals("s")) {
                runSender(rest, consoleIn);
            } else if (mode.equals("receiver") || mode.equals("r")) {
                runReceiver(rest, consoleIn);
            } else {
                usage();
                System.exit(2);
            }
        } catch (Exception e) {
            System.err.println("[LOI] " + e.getMessage());
            System.exit(1);
        }
    }

    private static void launchUi(String role) {
        try {
            bai08.ui.UiApp.launch(role);
        } catch (java.awt.HeadlessException e) {
            System.err.println("[LOI] Khong mo duoc giao dien (headless). Dung: sender|receiver ...");
            System.exit(1);
        }
    }

    private static String askMode(BufferedReader in) throws IOException {
        while (true) {
            System.out.println("==================================================================");
            System.out.println(" BAI08 - NHOM 05 - BANG TIN PHAT SONG NHIEU KENH (BT01)");
            System.out.println(" Nhan dang goi: " + Protocol.MAGIC_TEXT + " | Multicast: 239.255.5.1-3:"
                    + Protocol.MULTICAST_PORT + " | Dieu khien: " + Protocol.controlGroup() + ":"
                    + Protocol.MULTICAST_PORT);
            System.out.println("==================================================================");
            System.out.println("Chon che do:");
            System.out.println("  1. May phat (Sender)");
            System.out.println("  2. May nhan (Receiver)");
            System.out.println("  0. Thoat");
            System.out.print("Lua chon: ");
            System.out.flush();
            String line = in.readLine();
            if (line == null) {
                return null;
            }
            line = line.trim();
            if (line.equals("0")) {
                return null;
            }
            if (line.equals("1")) {
                return "sender";
            }
            if (line.equals("2")) {
                return "receiver";
            }
            System.out.println("Lua chon khong hop le, nhap lai.");
        }
    }

    private static void runSender(List<String> rest, BufferedReader consoleIn) throws IOException {
        SenderApp.Options opt = new SenderApp.Options();
        String peersSpec = null;
        for (int i = 0; i < rest.size(); i++) {
            String a = rest.get(i);
            switch (a) {
                case "--iface":
                    opt.iface = needValue(rest, ++i, a);
                    break;
                case "--ttl":
                    opt.ttl = parseInt(needValue(rest, ++i, a), 0, 255, "--ttl");
                    break;
                case "--loopback":
                    opt.loopback = parseOnOff(needValue(rest, ++i, a), "--loopback");
                    break;
                case "--name":
                    opt.name = needValue(rest, ++i, a);
                    break;
                case "--log":
                    opt.logPath = needValue(rest, ++i, a);
                    break;
                case "--transport":
                    opt.transport = parseTransport(needValue(rest, ++i, a), a);
                    break;
                case "--peers":
                    peersSpec = needValue(rest, ++i, a);
                    break;
                case "--port":
                    opt.unicastPort = parseInt(needValue(rest, ++i, a), 1, 65535, a);
                    break;
                default:
                    throw new IllegalArgumentException("Tuy chon khong hop le: " + a);
            }
        }
        if (peersSpec != null) {
            opt.peers = NetUtils.parsePeers(peersSpec, opt.unicastPort);
        }
        NetworkInterface nif = selectInterface(opt.iface, opt.transport, consoleIn);
        new SenderApp(opt, nif).run();
    }

    private static void runReceiver(List<String> rest, BufferedReader consoleIn) throws IOException {
        ReceiverApp.Options opt = new ReceiverApp.Options();
        String peersSpec = null;
        for (int i = 0; i < rest.size(); i++) {
            String a = rest.get(i);
            switch (a) {
                case "--iface":
                    opt.iface = needValue(rest, ++i, a);
                    break;
                case "--log":
                    opt.logPath = needValue(rest, ++i, a);
                    break;
                case "--transport":
                    opt.transport = parseTransport(needValue(rest, ++i, a), a);
                    break;
                case "--peers":
                    peersSpec = needValue(rest, ++i, a);
                    break;
                case "--port":
                    opt.unicastPort = parseInt(needValue(rest, ++i, a), 1, 65535, a);
                    break;
                default:
                    throw new IllegalArgumentException("Tuy chon khong hop le: " + a);
            }
        }
        if (peersSpec != null) {
            opt.peers = NetUtils.parsePeers(peersSpec, opt.unicastPort);
        }
        NetworkInterface nif = selectInterface(opt.iface, opt.transport, consoleIn);
        new ReceiverApp(opt, nif).run();
    }

    /**
     * Chọn card mạng: chế độ unicast không bắt buộc card hỗ trợ multicast; nếu không truyền
     * --iface thì tự tìm card Tailscale trước, không có mới hỏi người dùng.
     */
    private static NetworkInterface selectInterface(String iface, String transport, BufferedReader in)
            throws IOException {
        boolean unicastOnly = "unicast".equalsIgnoreCase(transport);
        boolean hasIface = iface != null && !iface.trim().isEmpty();
        if (unicastOnly && !hasIface) {
            NetworkInterface ts = NetUtils.findTailscaleInterface();
            if (ts != null) {
                return ts;
            }
        }
        return NetUtils.chooseInterface(iface, in, System.out, !unicastOnly, unicastOnly);
    }

    private static String parseTransport(String value, String option) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (v.equals("multicast") || v.equals("unicast") || v.equals("both")) {
            return v;
        }
        throw new IllegalArgumentException(option + " phai la multicast, unicast hoac both");
    }

    private static String needValue(List<String> rest, int index, String option) {
        if (index >= rest.size()) {
            throw new IllegalArgumentException("Tuy chon " + option + " thieu gia tri");
        }
        return rest.get(index);
    }

    private static int parseInt(String value, int min, int max, String option) {
        try {
            int v = Integer.parseInt(value);
            if (v < min || v > max) {
                throw new IllegalArgumentException(option + " phai trong khoang " + min + ".." + max);
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " phai la so nguyen: " + value);
        }
    }

    private static boolean parseOnOff(String value, String option) {
        String v = value.toLowerCase(Locale.ROOT);
        if (v.equals("on") || v.equals("true") || v.equals("1")) {
            return true;
        }
        if (v.equals("off") || v.equals("false") || v.equals("0")) {
            return false;
        }
        throw new IllegalArgumentException(option + " phai la on hoac off");
    }

    private static void usage() {
        System.out.println("Cach dung:");
        System.out.println("  java -jar BAI08-NHOM05.jar                       (mo giao dien UI)");
        System.out.println("  java -jar BAI08-NHOM05.jar ui [server|client]    (mo UI chon san vai tro)");
        System.out.println("  java -jar BAI08-NHOM05.jar menu                  (menu console Sender/Receiver)");
        System.out.println("  java -jar BAI08-NHOM05.jar sender   [--iface <ten>] [--ttl 0|1] [--loopback on|off] [--name <ten>] [--log <file.csv>]");
        System.out.println("                                      [--transport multicast|unicast|both] [--peers <ip[:cong],...>] [--port <cong unicast, mac dinh 15050>]");
        System.out.println("  java -jar BAI08-NHOM05.jar receiver [--iface <ten>] [--log <file.csv>]");
        System.out.println("                                      [--transport multicast|unicast|both] [--peers <ip[:cong],...>] [--port <cong unicast, mac dinh 15050>]");
        System.out.println("  Vi du Tailscale (may o xa, khac mang):");
        System.out.println("    sender   --transport unicast --peers 100.64.1.2,100.64.1.3 --iface tailscale");
        System.out.println("    receiver --transport unicast --peers 100.64.1.1 --iface tailscale");
    }
}
