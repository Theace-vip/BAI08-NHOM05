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
            String[] effective = args;
            if (args.length == 0) {
                String mode = askMode(consoleIn);
                if (mode == null) {
                    return;
                }
                effective = new String[]{mode};
            }
            String mode = effective[0].toLowerCase(Locale.ROOT);
            List<String> rest = new ArrayList<>(Arrays.asList(effective).subList(1, effective.length));
            if (mode.equals("sender") || mode.equals("s")) {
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
                default:
                    throw new IllegalArgumentException("Tuy chon khong hop le: " + a);
            }
        }
        NetworkInterface nif = NetUtils.chooseInterface(opt.iface, consoleIn, System.out);
        new SenderApp(opt, nif).run();
    }

    private static void runReceiver(List<String> rest, BufferedReader consoleIn) throws IOException {
        ReceiverApp.Options opt = new ReceiverApp.Options();
        for (int i = 0; i < rest.size(); i++) {
            String a = rest.get(i);
            switch (a) {
                case "--iface":
                    opt.iface = needValue(rest, ++i, a);
                    break;
                case "--log":
                    opt.logPath = needValue(rest, ++i, a);
                    break;
                default:
                    throw new IllegalArgumentException("Tuy chon khong hop le: " + a);
            }
        }
        NetworkInterface nif = NetUtils.chooseInterface(opt.iface, consoleIn, System.out);
        new ReceiverApp(opt, nif).run();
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
        System.out.println("  java -jar BAI08-NHOM05.jar");
        System.out.println("  java -jar BAI08-NHOM05.jar sender   [--iface <ten>] [--ttl 0|1] [--loopback on|off] [--name <ten>] [--log <file.csv>]");
        System.out.println("  java -jar BAI08-NHOM05.jar receiver [--iface <ten>] [--log <file.csv>]");
    }
}
