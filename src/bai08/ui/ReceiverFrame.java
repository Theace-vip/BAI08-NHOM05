package bai08.ui;

import bai08.net.NetUtils;
import bai08.protocol.Protocol;
import bai08.receiver.ReceiverApp;
import bai08.util.TimeUtil;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

/** Dashboard Client (Máy nhận): chọn kênh, bảng tin dạng thẻ, thống kê, DISCOVER, nhật ký. */
public final class ReceiverFrame extends JFrame {

    private final UiApp.Conn conn;
    private final NetworkInterface nif;
    private final String transportText;

    private final UiKit.Badge stateBadge = new UiKit.Badge("ONLINE", Theme.GREEN);
    private final UiKit.Badge transportBadge;
    private final UiKit.Badge portBadge = new UiKit.Badge("...", Theme.MUTED);
    private final UiKit.Badge peerBadge = new UiKit.Badge("...", Theme.MUTED);

    private final UiKit.PillToggle[] chToggles = new UiKit.PillToggle[4];
    private final JLabel countLabel = new JLabel("Đã nhận 0 gói");
    private final JLabel emptyHint = new JLabel("<html><div style='text-align:center'>Chưa có thông báo nào.<br>"
            + "Bật “Kênh 1”, “Kênh 2” hoặc “Kênh 3” ở trên để bắt đầu nghe.</div></html>");
    private final FeedPanel feedPanel = new FeedPanel();
    private final List<JComponent> cardWidgets = new ArrayList<>();
    private boolean emptyVisible = true;
    private JScrollPane feedScroll;
    private final JTextArea logArea = new JTextArea();
    private final JTextArea discoverArea = new JTextArea();
    private final UiKit.GradientButton discoverBtn = UiKit.GradientButton.primary("Khám phá nguồn");

    private final UiKit.StatCard cardRecv = new UiKit.StatCard("ĐÃ NHẬN", Theme.CYAN, "0", "gói hợp lệ");
    private final UiKit.StatCard cardLost = new UiKit.StatCard("MẤT", Theme.ROSE, "0", "tỉ lệ mất 0.0%");
    private final UiKit.StatCard cardDup = new UiKit.StatCard("TRÙNG", Theme.AMBER, "0", "bị loại bỏ");
    private final UiKit.StatCard cardLate = new UiKit.StatCard("ĐẾN MUỘN", Theme.VIOLET, "0", "gói đến muộn");
    private final UiKit.StatCard cardWrong = new UiKit.StatCard("SAI NHẬN DẠNG M051", Theme.ROSE, "0", "đã loại bỏ");
    private final UiKit.StatCard cardBad = new UiKit.StatCard("SAI ĐỊNH DẠNG", Theme.AMBER, "0", "đã loại bỏ");

    private final JLabel transportValue = new JLabel("-");
    private final JLabel portValue = new JLabel("-");
    private final JLabel replyValue = new JLabel("-");
    private final JLabel ifaceValue = new JLabel("-");
    private final JLabel peerValue = new JLabel("-");

    private ReceiverApp app;
    private Timer timer;

    public ReceiverFrame(UiApp.Conn conn, NetworkInterface nif, String transportText) {
        this.conn = conn;
        this.nif = nif;
        this.transportText = transportText;
        this.transportBadge = new UiKit.Badge(transportText, Theme.CYAN);

        setTitle("BAI08 · Nhóm 05 — Client (Máy nhận)");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1180, 760));
        setSize(1320, 840);
        setLocationRelativeTo(null);

        UiKit.BackgroundPanel root = new UiKit.BackgroundPanel(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(16, 18, 16, 18));
        root.add(buildTopBar(), BorderLayout.NORTH);
        root.add(buildCenter(), BorderLayout.CENTER);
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
        titles.add(UiKit.label("Client · Máy nhận", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 16f)));
        titles.add(Box.createVerticalStrut(2));
        titles.add(UiKit.label("BAI08 · NHÓM 05 · Giao thức M051", Theme.MUTED, Theme.FONT_SMALL));
        left.add(titles);
        bar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 3));
        right.setOpaque(false);
        right.add(stateBadge);
        right.add(transportBadge);
        right.add(portBadge);
        right.add(peerBadge);
        bar.add(right, BorderLayout.CENTER);
        return bar;
    }

    private JComponent buildCenter() {
        JPanel center = new JPanel(new BorderLayout(14, 0));
        center.setOpaque(false);

        JPanel main = new JPanel(new BorderLayout(0, 12));
        main.setOpaque(false);
        main.add(buildControlsCard(), BorderLayout.NORTH);

        JPanel middle = new JPanel(new BorderLayout(0, 12));
        middle.setOpaque(false);
        middle.add(buildFeedCard(), BorderLayout.CENTER);
        middle.add(buildLogCard(), BorderLayout.SOUTH);
        main.add(middle, BorderLayout.CENTER);
        center.add(main, BorderLayout.CENTER);
        center.add(buildSidebarScroll(), BorderLayout.EAST);
        return center;
    }

    private JComponent buildControlsCard() {
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(10, 8));
        card.setBorder(new EmptyBorder(11, 16, 11, 16));
        card.setPreferredSize(new Dimension(0, 96));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(UiKit.label("Kênh đang nghe", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f)),
                BorderLayout.WEST);
        head.add(UiKit.label("Bấm để vào / rời kênh bất cứ lúc nào", Theme.MUTED, Theme.FONT_SMALL),
                BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setOpaque(false);
        for (int ch = 1; ch <= 3; ch++) {
            final int channel = ch;
            UiKit.PillToggle t = new UiKit.PillToggle("Kênh " + ch, Theme.channelColor(ch), 12);
            t.setPreferredSize(new Dimension(112, 38));
            t.addActionListener(e -> {
                if (app == null) {
                    return;
                }
                if (app.isJoined(channel)) {
                    app.leaveChannel(channel);
                } else {
                    app.joinChannel(channel);
                }
            });
            chToggles[ch] = t;
            row.add(t);
        }
        UiKit.GradientButton allBtn = UiKit.GradientButton.ghost("Nghe tất cả");
        allBtn.setPreferredSize(new Dimension(106, 38));
        allBtn.addActionListener(e -> {
            if (app == null) {
                return;
            }
            for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
                if (!app.isJoined(ch)) {
                    app.joinChannel(ch);
                }
            }
        });
        row.add(allBtn);
        card.add(row, BorderLayout.WEST);

        discoverBtn.setPreferredSize(new Dimension(168, 38));
        discoverBtn.addActionListener(e -> doDiscover());
        card.add(discoverBtn, BorderLayout.EAST);
        return card;
    }

    private JComponent buildFeedCard() {
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(13, 16, 10, 10));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(0, 0, 0, 6));
        head.add(UiKit.label("Bảng tin", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f)),
                BorderLayout.WEST);
        countLabel.setForeground(Theme.MUTED);
        countLabel.setFont(Theme.FONT_SMALL);
        head.add(countLabel, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        feedPanel.setBorder(new EmptyBorder(2, 2, 2, 6));
        emptyHint.setForeground(Theme.MUTED);
        emptyHint.setFont(Theme.FONT.deriveFont(14f));
        emptyHint.setHorizontalAlignment(JLabel.CENTER);
        emptyHint.setAlignmentX(Component.CENTER_ALIGNMENT);
        emptyHint.setBorder(new EmptyBorder(60, 10, 40, 10));
        emptyHint.setMaximumSize(new Dimension(Integer.MAX_VALUE, 220));
        feedPanel.add(emptyHint);

        feedScroll = UiKit.scroll(feedPanel, Theme.SURFACE);
        card.add(feedScroll, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildLogCard() {
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 6));
        card.setBorder(new EmptyBorder(11, 16, 11, 10));
        card.setPreferredSize(new Dimension(0, 142));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(0, 0, 0, 6));
        head.add(UiKit.label("Nhật ký", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 13f)),
                BorderLayout.WEST);
        head.add(UiKit.label("Sự kiện vào/rời kênh, cảnh báo, DISCOVER", Theme.MUTED, Theme.FONT_SMALL),
                BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setFont(Theme.MONO);
        logArea.setForeground(Theme.LOG_TEXT);
        logArea.setBackground(Theme.LOG_BG);
        logArea.setCaretColor(Theme.CYAN);
        logArea.setBorder(new EmptyBorder(6, 9, 6, 9));
        card.add(UiKit.scroll(logArea, Theme.LOG_BG), BorderLayout.CENTER);
        return card;
    }

    private JComponent buildSidebarScroll() {
        JPanel side = new JPanel();
        side.setOpaque(false);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(new EmptyBorder(2, 2, 4, 6));

        JPanel grid = new JPanel(new GridLayout(2, 2, 10, 10));
        grid.setOpaque(false);
        grid.add(cardRecv);
        grid.add(cardLost);
        grid.add(cardDup);
        grid.add(cardLate);
        grid.setPreferredSize(new Dimension(0, 174));
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 174));
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(grid);
        side.add(Box.createVerticalStrut(10));

        side.add(fixedCard(cardWrong, 82));
        side.add(Box.createVerticalStrut(10));
        side.add(fixedCard(cardBad, 82));
        side.add(Box.createVerticalStrut(10));

        // Nguồn phát hiện được
        UiKit.RoundedPanel disc = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        disc.setLayout(new BorderLayout(0, 8));
        disc.setBorder(new EmptyBorder(11, 13, 11, 11));
        disc.add(UiKit.label("Nguồn phát hiện được", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 13f)),
                BorderLayout.NORTH);
        discoverArea.setEditable(false);
        discoverArea.setFont(Theme.MONO.deriveFont(11f));
        discoverArea.setForeground(Theme.LOG_TEXT);
        discoverArea.setBackground(Theme.LOG_BG);
        discoverArea.setCaretColor(Theme.CYAN);
        discoverArea.setLineWrap(true);
        discoverArea.setWrapStyleWord(true);
        discoverArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        disc.add(UiKit.scroll(discoverArea, Theme.LOG_BG), BorderLayout.CENTER);
        disc.setAlignmentX(Component.LEFT_ALIGNMENT);
        disc.setPreferredSize(new Dimension(0, 132));
        disc.setMaximumSize(new Dimension(Integer.MAX_VALUE, 132));
        side.add(disc);
        side.add(Box.createVerticalStrut(10));

        // Thông tin kết nối
        UiKit.RoundedPanel info = new UiKit.RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.setBorder(new EmptyBorder(11, 13, 11, 13));
        info.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel infoTitle = UiKit.label("Kết nối", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 13f));
        infoTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(infoTitle);
        info.add(Box.createVerticalStrut(8));
        info.add(infoRow("Phương thức", transportValue));
        info.add(Box.createVerticalStrut(5));
        info.add(infoRow("Cổng nhận", portValue));
        info.add(Box.createVerticalStrut(5));
        info.add(infoRow("Cổng trả lời", replyValue));
        info.add(Box.createVerticalStrut(5));
        info.add(infoRow("Card mạng", ifaceValue));
        info.add(Box.createVerticalStrut(5));
        info.add(infoRow("Peer DISCOVER", peerValue));
        info.setPreferredSize(new Dimension(0, 178));
        info.setMaximumSize(new Dimension(Integer.MAX_VALUE, 178));
        side.add(info);
        side.add(Box.createVerticalGlue());

        JScrollPane sp = UiKit.scroll(side, Theme.BG);
        sp.setPreferredSize(new Dimension(306, 0));
        sp.getViewport().setBackground(Theme.BG);
        return sp;
    }

    private static JComponent fixedCard(UiKit.StatCard card, int height) {
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setPreferredSize(new Dimension(0, height));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return card;
    }

    private static JPanel infoRow(String key, JLabel value) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        p.add(UiKit.label(key, Theme.MUTED, Theme.FONT_SMALL), BorderLayout.WEST);
        value.setForeground(Theme.TEXT);
        value.setFont(Theme.FONT_SMALL.deriveFont(Font.BOLD));
        value.setHorizontalAlignment(JLabel.RIGHT);
        p.add(value, BorderLayout.CENTER);
        return p;
    }

    public ReceiverApp getApp() {
        return app;
    }

    /** Gắn ReceiverApp đã khởi tạo, bắt đầu luồng nhận và timer cập nhật UI. */
    public void attach(ReceiverApp app) {
        this.app = app;
        String ip = NetUtils.firstIpv4(nif);
        transportBadge.setText(transportText + " · " + nif.getName() + (ip == null ? "" : " " + ip));
        portBadge.setText(app.isUnicastReceiving() ? "CỔNG NHẬN " + app.getUnicastPort() : "MULTICAST 5050");
        peerBadge.setText("PEER " + shorten(app.getDiscoverPeersText(), 26));
        transportValue.setText(shorten(app.getTransportLabel(), 20));
        portValue.setText(app.isUnicastReceiving() ? String.valueOf(app.getUnicastPort()) : "LAN · 5050");
        replyValue.setText(String.valueOf(app.getReplyPort()));
        ifaceValue.setText(shorten(nif.getName() + " · " + (ip == null ? "-" : ip), 24));
        peerValue.setText(shorten(app.getDiscoverPeersText(), 22));
        app.startServices();
        appendLog("[UI] Đã kết nối · " + app.getTransportLabel() + " · card " + nif.getName());
        appendLog("[UI] Nhấn “Kênh 1/2/3” hoặc “Nghe tất cả” để bắt đầu nhận thông báo.");
        appendLog("[UI] Dùng “Khám phá nguồn” để tìm máy phát (DISCOVER, chờ 2 giây).");
        timer = new Timer(350, e -> refresh());
        timer.start();
    }

    private void doDiscover() {
        if (app == null || !discoverBtn.isEnabled()) {
            return;
        }
        discoverBtn.setEnabled(false);
        appendLog("[UI] Đang gửi DISCOVER, chờ tối đa 2 giây…");
        Thread t = new Thread(() -> {
            try {
                app.discover();
            } finally {
                SwingUtilities.invokeLater(() -> discoverBtn.setEnabled(true));
            }
        }, "ui-discover");
        t.setDaemon(true);
        t.start();
    }

    private void refresh() {
        if (app == null) {
            return;
        }
        cardRecv.setValue(String.valueOf(app.getTotalReceived()));
        cardLost.setValue(String.valueOf(app.getTotalLost()));
        long considered = app.getTotalReceived() + app.getTotalLost();
        double pct = considered == 0 ? 0.0 : 100.0 * app.getTotalLost() / considered;
        cardLost.setSub(String.format(Locale.ROOT, "tỉ lệ mất %.1f%%", pct));
        cardDup.setValue(String.valueOf(app.getTotalDuplicates()));
        cardLate.setValue(String.valueOf(app.getTotalLate()));
        cardWrong.setValue(String.valueOf(app.getWrongIdCount()));
        cardBad.setValue(String.valueOf(app.getBadFormatCount()));
        for (int ch = Protocol.FIRST_CHANNEL; ch <= Protocol.LAST_CHANNEL; ch++) {
            UiKit.PillToggle t = chToggles[ch];
            if (t != null) {
                boolean joined = app.isJoined(ch);
                if (t.isSelected() != joined) {
                    t.setSelected(joined);
                }
            }
        }
        countLabel.setText("Đã nhận " + app.getTotalReceived() + " gói");
    }

    /** Thêm thẻ thông báo mới vào bảng tin (an toàn với mọi luồng). */
    public void addMessage(ReceiverApp.ReceivedMessage m) {
        if (m == null) {
            return;
        }
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> addMessage(m));
            return;
        }
        if (emptyVisible) {
            feedPanel.remove(emptyHint);
            emptyVisible = false;
        }
        JComponent card = buildMessageCard(m);
        feedPanel.add(card);
        feedPanel.add(Box.createVerticalStrut(10));
        cardWidgets.add(card);
        while (cardWidgets.size() > 200) {
            JComponent old = cardWidgets.remove(0);
            feedPanel.remove(old);
            if (feedPanel.getComponentCount() > 0) {
                feedPanel.remove(0);
            }
        }
        feedPanel.revalidate();
        feedPanel.repaint();
        SwingUtilities.invokeLater(() -> {
            if (feedScroll != null) {
                JScrollBar vs = feedScroll.getVerticalScrollBar();
                vs.setValue(vs.getMaximum());
            }
        });
    }

    private JComponent buildMessageCard(ReceiverApp.ReceivedMessage m) {
        Color accent = Theme.channelColor(m.channel);
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(14, Theme.SURFACE_2, Theme.alpha(accent, 100));
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(11, 14, 11, 14));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.setOpaque(false);
        top.add(new UiKit.Badge("KÊNH " + m.channel, accent));
        JLabel time = new JLabel(TimeUtil.clock(m.timeMs));
        time.setFont(Theme.MONO.deriveFont(Font.BOLD));
        time.setForeground(Theme.MUTED);
        top.add(time);
        JLabel meta = new JLabel("Nguồn " + m.sourceIp + " · Seq " + m.seq);
        meta.setFont(Theme.FONT_SMALL);
        meta.setForeground(Theme.MUTED);
        top.add(meta);
        if (m.pinned) {
            top.add(new UiKit.Badge("GHIM", Theme.AMBER));
        }
        if (m.late) {
            top.add(new UiKit.Badge("ĐẾN MUỘN", Theme.ROSE));
        }
        card.add(top, BorderLayout.NORTH);

        String safe = m.text == null ? "" : m.text;
        safe = safe.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        safe = safe.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "<br>");
        JLabel body = new JLabel("<html><body style='width: 690px'>" + safe + "</body></html>");
        body.setFont(Theme.FONT.deriveFont(14f));
        body.setForeground(Theme.TEXT);
        card.add(body, BorderLayout.CENTER);

        Dimension pref = card.getPreferredSize();
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
        return card;
    }

    /** Thêm một dòng vào khung nhật ký (an toàn với mọi luồng). */
    public void appendLog(String line) {
        if (line == null) {
            return;
        }
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> appendLog(line));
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
        if (discoverArea != null && (line.startsWith("[NGUON PHAT")
                || line.startsWith("[DISCOVER] Tim thay") || line.startsWith("[DISCOVER] Khong tim thay"))) {
            discoverArea.append(line + "\n");
            discoverArea.setCaretPosition(discoverArea.getDocument().getLength());
        }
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

    private static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        String one = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        return one.length() > max ? one.substring(0, Math.max(0, max - 1)) + "…" : one;
    }

    /** Panel bảng tin: xếp thẻ theo chiều dọc, tự giãn theo chiều rộng viewport. */
    private static final class FeedPanel extends JPanel implements Scrollable {

        FeedPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(600, 400);
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 240;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
