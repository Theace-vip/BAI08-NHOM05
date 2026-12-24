package bai08.ui;

import bai08.net.NetUtils;
import bai08.sender.SenderApp;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.NetworkInterface;
import java.util.Locale;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

/** Dashboard Server (Máy phát): soạn thông báo, ghim 10 giây, TTL/loopback, thống kê, nhật ký. */
public final class SenderFrame extends JFrame {

    private final UiApp.Conn conn;
    private final NetworkInterface nif;
    private final String transportText;

    private final JTextArea composeArea = new JTextArea();
    private final JTextField ttlField = new UiKit.RoundedTextField();
    private final UiKit.PillToggle loopbackToggle = new UiKit.PillToggle("Loopback: Bật", Theme.CYAN, 14);
    private final UiKit.RoundedTextField pinField = new UiKit.RoundedTextField();
    private final JLabel pinnedInfo = new JLabel("Chưa có thông báo ghim");
    private final JTextArea logArea = new JTextArea();

    private final UiKit.Badge stateBadge = new UiKit.Badge("ONLINE", Theme.GREEN);
    private final UiKit.Badge transportBadge;
    private final UiKit.Badge peersBadge = new UiKit.Badge("...", Theme.MUTED);
    private final UiKit.Badge sourceBadge = new UiKit.Badge("...", Theme.INDIGO);

    private final UiKit.StatCard cardPackets = new UiKit.StatCard("TỔNG GÓI", Theme.CYAN, "0", "payload UDP");
    private final UiKit.StatCard cardBytes = new UiKit.StatCard("TỔNG BYTE", Theme.INDIGO, "0 B", "đã gửi");
    private final UiKit.StatCard cardRate = new UiKit.StatCard("BĂNG THÔNG", Theme.GREEN, "0.0", "kbit/s trung bình");
    private final UiKit.StatCard cardPinned = new UiKit.StatCard("GHIM", Theme.AMBER, "TẮT", "chưa đặt");
    private final UiKit.StatCard[] channelCards = new UiKit.StatCard[4];

    private SenderApp app;
    private Timer timer;

    public SenderFrame(UiApp.Conn conn, NetworkInterface nif, String transportText) {
        this.conn = conn;
        this.nif = nif;
        this.transportText = transportText;
        this.transportBadge = new UiKit.Badge(transportText, Theme.CYAN);

        setTitle("BAI08 · Nhóm 05 — Server (Máy phát)");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 700));
        setSize(1200, 790);
        setLocationRelativeTo(null);

        UiKit.BackgroundPanel root = new UiKit.BackgroundPanel(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(16, 18, 16, 18));
        root.add(buildTopBar(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);
        body.add(buildLeftColumn(), BorderLayout.WEST);
        body.add(buildRightColumn(), BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
    }

    private JComponent buildTopBar() {
        UiKit.RoundedPanel bar = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        bar.setLayout(new BorderLayout(14, 0));
        bar.setBorder(new EmptyBorder(11, 18, 11, 18));
        bar.setPreferredSize(new Dimension(0, 64));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(UiKit.logo(40));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(UiKit.label("Server · Máy phát", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 16f)));
        titles.add(Box.createVerticalStrut(2));
        titles.add(UiKit.label("BAI08 · NHÓM 05 · Giao thức M051", Theme.MUTED, Theme.FONT_SMALL));
        left.add(titles);
        bar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 3));
        right.setOpaque(false);
        right.add(stateBadge);
        right.add(transportBadge);
        right.add(peersBadge);
        right.add(sourceBadge);
        bar.add(right, BorderLayout.CENTER);
        return bar;
    }

    private JComponent buildLeftColumn() {
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setPreferredSize(new Dimension(430, 0));

        left.add(buildComposeCard());
        left.add(Box.createVerticalStrut(12));
        left.add(buildPinCard());
        left.add(Box.createVerticalStrut(12));
        left.add(buildSettingsCard());
        left.add(Box.createVerticalGlue());
        return left;
    }

    private JComponent cardShell(String title, String subtitle, int height) {
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 10));
        card.setBorder(new EmptyBorder(14, 16, 14, 16));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(UiKit.label(title, Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f)));
        head.add(Box.createVerticalStrut(2));
        head.add(UiKit.label(subtitle, Theme.MUTED, Theme.FONT_SMALL));
        card.add(head, BorderLayout.NORTH);
        card.setPreferredSize(new Dimension(0, height));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        card.setAlignmentX(LEFT_ALIGNMENT);
        return card;
    }

    private JComponent buildComposeCard() {
        UiKit.RoundedPanel card = (UiKit.RoundedPanel) cardShell("Soạn thông báo",
                "Gửi tới cả 3 kênh cùng lúc · mỗi kênh một số thứ tự riêng", 228);

        composeArea.setFont(Theme.FONT.deriveFont(14f));
        composeArea.setForeground(Theme.TEXT);
        composeArea.setCaretColor(Theme.CYAN);
        composeArea.setSelectionColor(Theme.alpha(Theme.CYAN, 90));
        composeArea.setSelectedTextColor(java.awt.Color.WHITE);
        composeArea.setBackground(Theme.BG_2);
        composeArea.setLineWrap(true);
        composeArea.setWrapStyleWord(true);
        composeArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        composeArea.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK),
                "send-message");
        composeArea.getActionMap().put("send-message", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                doSend();
            }
        });
        UiKit.RoundedPanel editor = new UiKit.RoundedPanel(12, Theme.BG_2, Theme.BORDER);
        editor.setLayout(new BorderLayout());
        editor.add(UiKit.scroll(composeArea, Theme.BG_2), BorderLayout.CENTER);
        card.add(editor, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.setOpaque(false);
        bottom.add(UiKit.label("Ctrl + Enter để phát nhanh", Theme.MUTED, Theme.FONT_SMALL), BorderLayout.WEST);
        UiKit.GradientButton sendBtn = UiKit.GradientButton.primary("Phát tới 3 kênh");
        sendBtn.setPreferredSize(new Dimension(172, 38));
        sendBtn.addActionListener(e -> doSend());
        bottom.add(sendBtn, BorderLayout.EAST);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private JComponent buildPinCard() {
        UiKit.RoundedPanel card = (UiKit.RoundedPanel) cardShell("Thông báo ghim",
                "Lặp lại mỗi 10 giây · chống trùng theo messageId", 168);

        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        pinField.setPreferredSize(new Dimension(160, 38));
        row.add(pinField, BorderLayout.CENTER);
        UiKit.GradientButton pinBtn = UiKit.GradientButton.warm("Ghim");
        pinBtn.setPreferredSize(new Dimension(84, 38));
        pinBtn.addActionListener(e -> doPin());
        row.add(pinBtn, BorderLayout.EAST);
        card.add(row, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.setOpaque(false);
        pinnedInfo.setForeground(Theme.MUTED);
        pinnedInfo.setFont(Theme.FONT_SMALL);
        bottom.add(pinnedInfo, BorderLayout.CENTER);
        UiKit.GradientButton unpinBtn = UiKit.GradientButton.ghost("Bỏ ghim");
        unpinBtn.setPreferredSize(new Dimension(84, 30));
        unpinBtn.addActionListener(e -> {
            if (app != null) {
                app.unpinMessage();
            }
        });
        bottom.add(unpinBtn, BorderLayout.EAST);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private JComponent buildSettingsCard() {
        UiKit.RoundedPanel card = (UiKit.RoundedPanel) cardShell("Thiết lập multicast",
                "TTL và loopback cho gói multicast", 122);

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.setOpaque(false);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        left.add(UiKit.label("TTL", Theme.MUTED, Theme.FONT_SMALL.deriveFont(Font.BOLD)));
        ttlField.setText("1");
        ttlField.setHorizontalAlignment(JLabel.CENTER);
        ttlField.setPreferredSize(new Dimension(48, 34));
        left.add(ttlField);
        UiKit.GradientButton applyBtn = UiKit.GradientButton.ghost("Áp dụng");
        applyBtn.setPreferredSize(new Dimension(82, 34));
        applyBtn.addActionListener(e -> doTtl());
        left.add(applyBtn);
        controls.add(left, BorderLayout.WEST);

        loopbackToggle.setPreferredSize(new Dimension(146, 34));
        loopbackToggle.addActionListener(e -> {
            if (app != null) {
                app.applyLoopback(loopbackToggle.isSelected());
            }
        });
        controls.add(loopbackToggle, BorderLayout.EAST);
        card.add(controls, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildRightColumn() {
        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));

        JPanel stats = new JPanel(new GridLayout(1, 4, 12, 0));
        stats.setOpaque(false);
        stats.add(cardPackets);
        stats.add(cardBytes);
        stats.add(cardRate);
        stats.add(cardPinned);
        stats.setPreferredSize(new Dimension(0, 92));
        stats.setMaximumSize(new Dimension(Integer.MAX_VALUE, 92));
        right.add(stats);
        right.add(Box.createVerticalStrut(12));

        JPanel chRow = new JPanel(new GridLayout(1, 3, 12, 0));
        chRow.setOpaque(false);
        for (int ch = 1; ch <= 3; ch++) {
            channelCards[ch] = new UiKit.StatCard("KÊNH " + ch + " · 239.255.5." + ch,
                    Theme.channelColor(ch), "0 gói", "0 B · seq 0");
            chRow.add(channelCards[ch]);
        }
        chRow.setPreferredSize(new Dimension(0, 96));
        chRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        right.add(chRow);
        right.add(Box.createVerticalStrut(12));

        UiKit.RoundedPanel logCard = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        logCard.setLayout(new BorderLayout(0, 8));
        logCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        logCard.add(UiKit.label("Nhật ký hoạt động", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f)),
                BorderLayout.NORTH);
        logArea.setEditable(false);
        logArea.setFont(Theme.MONO);
        logArea.setForeground(Theme.LOG_TEXT);
        logArea.setBackground(Theme.LOG_BG);
        logArea.setCaretColor(Theme.CYAN);
        logArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        logCard.add(UiKit.scroll(logArea, Theme.LOG_BG), BorderLayout.CENTER);
        logCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        logCard.setMinimumSize(new Dimension(0, 150));
        right.add(logCard);
        return right;
    }

    public SenderApp getApp() {
        return app;
    }

    /** Gắn SenderApp đã khởi tạo, bắt đầu các luồng và timer cập nhật UI. */
    public void attach(SenderApp app) {
        this.app = app;
        sourceBadge.setText(shorten(app.getSenderName(), 22));
        String ip = NetUtils.firstIpv4(nif);
        transportBadge.setText(transportText + " · " + nif.getName() + (ip == null ? "" : " " + ip));
        if ("unicast".equals(conn.transport) || "both".equals(conn.transport)) {
            peersBadge.setText("→ " + shorten(app.getPeersText(), 30));
        } else {
            peersBadge.setText("LAN 239.255.5.1–3 : 5050");
        }
        app.startServices();
        appendLog("[UI] Đã kết nối · " + app.getSenderName() + " · " + app.getTransportLabel());
        appendLog("[UI] Card mạng: " + app.getInterfaceText());
        if ("unicast".equals(conn.transport) || "both".equals(conn.transport)) {
            appendLog("[UI] Máy nhận: " + app.getPeersText() + " · cổng unicast " + app.getUnicastPort());
        }
        appendLog("[UI] Sẵn sàng. Nhập nội dung và bấm “Phát tới 3 kênh” (hoặc Ctrl + Enter).");
        timer = new Timer(350, e -> refresh());
        timer.start();
    }

    private void doSend() {
        if (app == null) {
            return;
        }
        String text = composeArea.getText();
        if (text == null || text.trim().isEmpty()) {
            appendLog("[UI] Vui lòng nhập nội dung thông báo.");
            composeArea.requestFocusInWindow();
            return;
        }
        app.sendMessage(text.trim());
        composeArea.setText("");
        composeArea.requestFocusInWindow();
    }

    private void doPin() {
        if (app == null) {
            return;
        }
        String text = pinField.getText();
        if (text == null || text.trim().isEmpty()) {
            appendLog("[UI] Vui lòng nhập nội dung cần ghim.");
            pinField.requestFocusInWindow();
            return;
        }
        app.pinMessage(text.trim());
        pinField.setText("");
    }

    private void doTtl() {
        if (app == null) {
            return;
        }
        try {
            int v = Integer.parseInt(ttlField.getText().trim());
            if (v < 0 || v > 255) {
                appendLog("[LOI] TTL phải nằm trong khoảng 0..255");
                return;
            }
            app.applyTtl(v);
        } catch (NumberFormatException ex) {
            appendLog("[LOI] TTL phải là số nguyên 0..255");
        }
    }

    private void refresh() {
        if (app == null) {
            return;
        }
        cardPackets.setValue(String.valueOf(app.getTotalPackets()));
        cardBytes.setValue(formatBytes(app.getTotalBytes()));
        double kbit = app.getTotalBytes() * 8.0 / 1000.0 / app.getElapsedSeconds();
        cardRate.setValue(String.format(Locale.ROOT, "%.2f", kbit));
        boolean pinned = app.isPinned();
        cardPinned.setValue(pinned ? "BẬT" : "TẮT");
        cardPinned.setSub(pinned ? shorten(app.getPinnedText(), 16) : "chưa đặt");
        pinnedInfo.setText(pinned ? "Đang ghim: " + shorten(app.getPinnedText(), 30) : "Chưa có thông báo ghim");
        for (int ch = 1; ch <= 3; ch++) {
            UiKit.StatCard c = channelCards[ch];
            if (c != null) {
                c.setValue(app.getChannelPackets(ch) + " gói");
                c.setSub(formatBytes(app.getChannelBytes(ch)) + " · seq " + app.getLastSeq(ch));
            }
        }
        boolean lb = app.isLoopback();
        if (loopbackToggle.isSelected() != lb) {
            loopbackToggle.setSelected(lb);
        }
        String lbText = "Loopback: " + (lb ? "Bật" : "Tắt");
        if (!lbText.equals(loopbackToggle.getText())) {
            loopbackToggle.setText(lbText);
        }
    }

    /** Thêm một dòng vào khung nhật ký (an toàn với mọi luồng). */
    public void appendLog(String line) {
        if (line == null) {
            return;
        }
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            javax.swing.SwingUtilities.invokeLater(() -> appendLog(line));
            return;
        }
        logArea.append(line + "\n");
        int len = logArea.getDocument().getLength();
        if (len > 150000) {
            try {
                logArea.replaceRange("", 0, len - 100000);
            } catch (Exception ignored) {
                // bỏ qua
            }
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void close() {
        if (timer != null) {
            timer.stop();
        }
        if (app != null) {
            app.shutdown();
        }
        dispose();
        System.exit(0);
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        String one = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        return one.length() > max ? one.substring(0, Math.max(0, max - 1)) + "…" : one;
    }
}
