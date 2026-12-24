package bai08.ui;

import bai08.net.NetUtils;
import bai08.protocol.Protocol;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.net.NetworkInterface;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/** Màn hình kết nối: chọn Server/Client, phương thức LAN/Tailscale và nhập IP Tailscale. */
public final class ConnectFrame extends JFrame {

    private static final class IfaceItem {
        final String name;
        final String label;

        IfaceItem(String name, String label) {
            this.name = name;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final UiKit.PillToggle serverToggle = new UiKit.PillToggle("Server · Máy phát", Theme.CYAN, 14);
    private final UiKit.PillToggle clientToggle = new UiKit.PillToggle("Client · Máy nhận", Theme.INDIGO, 14);
    private final UiKit.PillToggle tsToggle = new UiKit.PillToggle("Tailscale · Unicast", Theme.CYAN, 12);
    private final UiKit.PillToggle lanToggle = new UiKit.PillToggle("LAN · Multicast", Theme.GREEN, 12);
    private final UiKit.PillToggle bothToggle = new UiKit.PillToggle("Cả hai · Both", Theme.AMBER, 12);

    private final JLabel roleHint = new JLabel(" ");
    private final JLabel peersLabel = new JLabel("IP TAILSCALE");
    private final JLabel peersHint = new JLabel(" ");
    private final JLabel errorLabel = new JLabel(" ");
    private final UiKit.RoundedTextField peersField = new UiKit.RoundedTextField();
    private final UiKit.RoundedTextField portField = new UiKit.RoundedTextField();
    private final UiKit.RoundedTextField nameField = new UiKit.RoundedTextField();
    private final UiKit.DarkComboBox<IfaceItem> ifaceCombo = new UiKit.DarkComboBox<>();
    private final UiKit.GradientButton connectBtn = UiKit.GradientButton.primary("Kết nối  →");

    private JPanel peersBlock;
    private JPanel nameBlock;

    public ConnectFrame(String preRole) {
        setTitle("BAI08 · Nhóm 05 — Kết nối");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1060, 740));
        setSize(1140, 800);
        setLocationRelativeTo(null);

        UiKit.BackgroundPanel root = new UiKit.BackgroundPanel(new BorderLayout(0, 0));
        root.setBorder(new EmptyBorder(24, 30, 24, 30));
        root.add(buildHero(), BorderLayout.WEST);
        root.add(buildConnectCard(), BorderLayout.CENTER);
        setContentPane(root);

        String r = preRole == null ? "" : preRole.trim().toLowerCase(Locale.ROOT);
        boolean client = r.equals("client") || r.equals("receiver") || r.equals("r") || r.equals("c");
        if (client) {
            clientToggle.setSelected(true);
        } else {
            serverToggle.setSelected(true);
        }
        tsToggle.setSelected(true);
        listener();
        updateFormState();
        getRootPane().setDefaultButton(connectBtn);
    }

    private void listener() {
        serverToggle.addActionListener(e -> updateFormState());
        clientToggle.addActionListener(e -> updateFormState());
        tsToggle.addActionListener(e -> updateFormState());
        lanToggle.addActionListener(e -> updateFormState());
        bothToggle.addActionListener(e -> updateFormState());
        connectBtn.addActionListener(e -> doConnect());
        KeyAdapter enter = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    doConnect();
                }
            }
        };
        peersField.addKeyListener(enter);
        portField.addKeyListener(enter);
        nameField.addKeyListener(enter);
    }

    // ------------------------------------------------------------------
    // Cột trái: giới thiệu
    // ------------------------------------------------------------------
    private JComponent buildHero() {
        JPanel hero = new JPanel();
        hero.setOpaque(false);
        hero.setLayout(new BoxLayout(hero, BoxLayout.Y_AXIS));
        hero.setPreferredSize(new Dimension(440, 0));
        hero.setBorder(new EmptyBorder(6, 0, 6, 34));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        brand.setOpaque(false);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        brand.add(UiKit.logo(46));
        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        brandText.add(UiKit.label("BAI08 · NHÓM 05", Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f)));
        brandText.add(Box.createVerticalStrut(2));
        brandText.add(UiKit.label("BT01 · UDP Multicast · Java SE 11+", Theme.MUTED, Theme.FONT_SMALL));
        brand.add(brandText);
        hero.add(brand);
        hero.add(Box.createVerticalStrut(34));

        JLabel line1 = UiKit.label("Bảng tin phát sóng", Theme.TEXT, Theme.FONT_HERO);
        JLabel line2 = UiKit.label("nhiều kênh", Theme.CYAN, Theme.FONT_HERO.deriveFont(Font.BOLD, 40f));
        line1.setAlignmentX(Component.LEFT_ALIGNMENT);
        line2.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.add(line1);
        hero.add(Box.createVerticalStrut(2));
        hero.add(line2);
        hero.add(Box.createVerticalStrut(14));

        JLabel desc = new JLabel("<html><body style='width: 350px'>Kết nối máy phát và máy nhận qua "
                + "<b>Tailscale</b> ở bất kỳ mạng nào, hoặc phát multicast trong cùng LAN. "
                + "Giao thức M051, 3 kênh, ghim lặp mỗi 10 giây.</body></html>");
        desc.setForeground(Theme.MUTED);
        desc.setFont(Theme.FONT);
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.add(desc);
        hero.add(Box.createVerticalStrut(26));

        hero.add(feature(Theme.CYAN, "Tailscale · máy ở xa vẫn kết nối",
                "Nhập IP 100.x của máy kia để truyền unicast qua Tailscale."));
        hero.add(Box.createVerticalStrut(14));
        hero.add(feature(Theme.VIOLET, "3 kênh · 239.255.5.1 – 239.255.5.3",
                "Máy nhận chủ động vào/rời từng kênh, đếm gói mất theo kênh."));
        hero.add(Box.createVerticalStrut(14));
        hero.add(feature(Theme.AMBER, "Thông báo ghim 10 giây · chống trùng",
                "Bản phát lặp giữ nguyên messageId; máy vào sau vẫn nhận được."));
        hero.add(Box.createVerticalStrut(26));

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(Component.LEFT_ALIGNMENT);
        chips.add(new UiKit.Badge("M051", Theme.CYAN));
        chips.add(new UiKit.Badge("UDP 5050", Theme.VIOLET));
        chips.add(new UiKit.Badge("UNICAST 15050", Theme.AMBER));
        chips.add(new UiKit.Badge("TTL 1", Theme.GREEN));
        chips.add(new UiKit.Badge("LOSS 15%", Theme.ROSE));
        hero.add(chips);
        hero.add(Box.createVerticalGlue());

        JLabel foot = UiKit.label("Nhóm 05 · BT01 · (05 % 5) + 1 = 1", Theme.MUTED,
                Theme.FONT_SMALL.deriveFont(11f));
        foot.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.add(foot);
        return hero;
    }

    private JComponent feature(java.awt.Color color, String title, String desc) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel dotWrap = new JPanel(new BorderLayout());
        dotWrap.setOpaque(false);
        dotWrap.setBorder(new EmptyBorder(4, 0, 0, 0));
        dotWrap.add(UiKit.dot(color, 10), BorderLayout.NORTH);
        row.add(dotWrap, BorderLayout.WEST);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(UiKit.label(title, Theme.TEXT, Theme.FONT_BOLD.deriveFont(Font.BOLD, 13.5f)));
        texts.add(Box.createVerticalStrut(2));
        texts.add(UiKit.label(desc, Theme.MUTED, Theme.FONT_SMALL));
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    // ------------------------------------------------------------------
    // Cột phải: thẻ kết nối
    // ------------------------------------------------------------------
    private JComponent buildConnectCard() {
        UiKit.RoundedPanel card = new UiKit.RoundedPanel(24, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(22, 28, 18, 28));

        addBlock(card, UiKit.label("Kết nối", Theme.TEXT, Theme.FONT.deriveFont(Font.BOLD, 26f)), 2);
        addBlock(card, UiKit.label("Chọn vai trò, phương thức và nhập IP Tailscale để bắt đầu.",
                Theme.MUTED, Theme.FONT), 14);

        addBlock(card, fieldLabel("VAI TRÒ"), 6);
        ButtonGroup rg = new ButtonGroup();
        rg.add(serverToggle);
        rg.add(clientToggle);
        JPanel roleRow = new JPanel(new GridLayout(1, 2, 10, 0));
        roleRow.setOpaque(false);
        roleRow.add(serverToggle);
        roleRow.add(clientToggle);
        roleRow.setPreferredSize(new Dimension(0, 50));
        addBlock(card, roleRow, 6);
        roleHint.setForeground(Theme.MUTED);
        roleHint.setFont(Theme.FONT_SMALL);
        addBlock(card, roleHint, 12);

        addBlock(card, fieldLabel("PHƯƠNG THỨC"), 6);
        ButtonGroup tg = new ButtonGroup();
        tg.add(tsToggle);
        tg.add(lanToggle);
        tg.add(bothToggle);
        JPanel tRow = new JPanel(new GridLayout(1, 3, 8, 0));
        tRow.setOpaque(false);
        tRow.add(tsToggle);
        tRow.add(lanToggle);
        tRow.add(bothToggle);
        tRow.setPreferredSize(new Dimension(0, 38));
        addBlock(card, tRow, 12);

        // Khối IP Tailscale (ẩn khi chọn LAN)
        peersBlock = new JPanel();
        peersBlock.setOpaque(false);
        peersBlock.setLayout(new BoxLayout(peersBlock, BoxLayout.Y_AXIS));
        peersLabel.setForeground(Theme.MUTED);
        peersLabel.setFont(Theme.FONT_SMALL.deriveFont(Font.BOLD, 11f));
        peersLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        peersBlock.add(peersLabel);
        peersBlock.add(Box.createVerticalStrut(6));
        peersField.setAlignmentX(Component.LEFT_ALIGNMENT);
        peersField.setPreferredSize(new Dimension(220, 38));
        peersField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        peersBlock.add(peersField);
        peersBlock.add(Box.createVerticalStrut(5));
        peersHint.setForeground(Theme.MUTED);
        peersHint.setFont(Theme.FONT_SMALL);
        peersHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        peersBlock.add(peersHint);
        peersBlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 80));
        card.add(peersBlock);
        card.add(Box.createVerticalStrut(10));

        // Cổng unicast + card mạng
        portField.setText(String.valueOf(Protocol.UNICAST_PORT));
        portField.setPreferredSize(new Dimension(80, 38));
        portField.setMaximumSize(new Dimension(80, 38));
        portField.setHorizontalAlignment(JLabel.CENTER);
        JPanel portGroup = fieldGroup("CỔNG UNICAST", portField);
        ifaceCombo.setPreferredSize(new Dimension(220, 38));
        ifaceCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        populateInterfaces();
        JPanel ifaceGroup = fieldGroup("CARD MẠNG", ifaceCombo);
        JPanel two = new JPanel(new BorderLayout(12, 0));
        two.setOpaque(false);
        JPanel leftPort = new JPanel(new BorderLayout());
        leftPort.setOpaque(false);
        leftPort.setPreferredSize(new Dimension(118, 60));
        leftPort.add(portGroup, BorderLayout.NORTH);
        two.add(leftPort, BorderLayout.WEST);
        two.add(ifaceGroup, BorderLayout.CENTER);
        two.setPreferredSize(new Dimension(0, 60));
        addBlock(card, two, 10);

        // Tên máy phát (chỉ Server)
        nameBlock = new JPanel();
        nameBlock.setOpaque(false);
        nameBlock.setLayout(new BoxLayout(nameBlock, BoxLayout.Y_AXIS));
        JLabel nl = fieldLabel("TÊN MÁY PHÁT");
        nl.setAlignmentX(Component.LEFT_ALIGNMENT);
        nameBlock.add(nl);
        nameBlock.add(Box.createVerticalStrut(6));
        nameField.setText("Sender@" + NetUtils.hostName());
        nameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        nameField.setPreferredSize(new Dimension(220, 38));
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        nameBlock.add(nameField);
        nameBlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        card.add(nameBlock);
        card.add(Box.createVerticalStrut(10));

        addBlock(card, buildTsStrip(), 10);

        errorLabel.setForeground(Theme.ROSE);
        errorLabel.setFont(Theme.FONT_SMALL.deriveFont(Font.BOLD));
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(errorLabel);
        card.add(Box.createVerticalStrut(6));

        connectBtn.setPreferredSize(new Dimension(220, 44));
        connectBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        connectBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        connectBtn.setFont(Theme.FONT_BOLD.deriveFont(Font.BOLD, 15f));
        card.add(connectBtn);
        card.add(Box.createVerticalStrut(10));
        card.add(Box.createVerticalGlue());

        JLabel foot = UiKit.label("Mẹo: mở server/run-server.bat và client/run-client.bat trên hai máy.",
                Theme.MUTED, Theme.FONT_SMALL.deriveFont(11f));
        foot.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(foot);
        return card;
    }

    private void populateInterfaces() {
        ifaceCombo.addItem(new IfaceItem("", "Tự động (ưu tiên Tailscale)"));
        try {
            List<NetworkInterface> list = NetUtils.usableInterfaces(false, true);
            for (NetworkInterface ni : list) {
                String ip = NetUtils.firstIpv4(ni);
                StringBuilder sb = new StringBuilder();
                sb.append(ni.getName()).append(" · ").append(ip == null ? "không IP" : ip);
                if (NetUtils.isTailscale(ni)) {
                    sb.append("  [Tailscale]");
                }
                ifaceCombo.addItem(new IfaceItem(ni.getName(), sb.toString()));
            }
        } catch (Exception ignored) {
            // danh sách rỗng: vẫn dùng "Tự động"
        }
    }

    private JComponent buildTsStrip() {
        NetworkInterface ts = null;
        try {
            ts = NetUtils.findTailscaleInterface();
        } catch (Exception ignored) {
            // không có Tailscale
        }
        String ip = NetUtils.firstIpv4(ts);
        boolean ok = ts != null && ip != null;
        UiKit.RoundedPanel strip = new UiKit.RoundedPanel(14, Theme.SURFACE_2, Theme.BORDER);
        strip.setLayout(new BorderLayout(10, 0));
        strip.setBorder(new EmptyBorder(9, 12, 9, 12));
        JPanel dotWrap = new JPanel(new BorderLayout());
        dotWrap.setOpaque(false);
        dotWrap.add(UiKit.dot(ok ? Theme.GREEN : Theme.AMBER, 9), BorderLayout.CENTER);
        strip.add(dotWrap, BorderLayout.WEST);
        JLabel text = UiKit.label(ok
                ? "Tailscale sẵn sàng · " + ip + " (" + ts.getName() + ")"
                : "Chưa có IP Tailscale (100.x) — bật Tailscale hoặc dùng LAN",
                ok ? Theme.TEXT : Theme.AMBER, Theme.FONT_SMALL);
        strip.add(text, BorderLayout.CENTER);
        strip.setPreferredSize(new Dimension(0, 40));
        strip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        return strip;
    }

    private static JLabel fieldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(Theme.MUTED);
        l.setFont(Theme.FONT_SMALL.deriveFont(Font.BOLD, 11f));
        return l;
    }

    private static JPanel fieldGroup(String labelText, JComponent field) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(fieldLabel(labelText), BorderLayout.NORTH);
        p.add(field, BorderLayout.CENTER);
        return p;
    }

    private static void addBlock(JPanel card, JComponent comp, int gapAfter) {
        comp.setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension pref = comp.getPreferredSize();
        comp.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
        card.add(comp);
        if (gapAfter > 0) {
            card.add(Box.createVerticalStrut(gapAfter));
        }
    }

    private void updateFormState() {
        boolean server = serverToggle.isSelected();
        boolean netMode = tsToggle.isSelected() || bothToggle.isSelected();
        roleHint.setText(server
                ? "Phát thông báo từ máy này tới các máy nhận."
                : "Nhận thông báo từ máy phát và chọn kênh để nghe.");
        peersLabel.setText(server ? "IP TAILSCALE CÁC MÁY NHẬN" : "IP TAILSCALE MÁY PHÁT");
        peersHint.setText(server
                ? "Ví dụ: 100.64.1.2, 100.64.1.3 — nhiều máy cách nhau bằng dấu phẩy"
                : "Ví dụ: 100.64.1.1 — dùng để gửi DISCOVER và hiển thị nguồn phát");
        peersBlock.setVisible(netMode);
        peersField.setEnabled(netMode);
        portField.setEnabled(netMode);
        nameBlock.setVisible(server);
        revalidate();
        repaint();
    }

    private void showError(String msg) {
        boolean empty = msg == null || msg.trim().isEmpty();
        errorLabel.setText(empty ? " " : msg);
        errorLabel.setForeground(Theme.ROSE);
    }

    private void doConnect() {
        showError(" ");
        boolean server = serverToggle.isSelected();
        String transport = tsToggle.isSelected() ? "unicast" : (bothToggle.isSelected() ? "both" : "multicast");
        boolean needPeers = !"multicast".equals(transport);
        String peers = peersField.getText() == null ? "" : peersField.getText().trim();
        if (needPeers && peers.isEmpty()) {
            showError(server
                    ? "Nhập IP Tailscale của máy nhận (ví dụ 100.64.1.2)."
                    : "Nhập IP Tailscale của máy phát (ví dụ 100.64.1.1).");
            peersField.requestFocusInWindow();
            return;
        }
        int port = Protocol.UNICAST_PORT;
        if (needPeers) {
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException ex) {
                showError("Cổng unicast phải là số nguyên từ 1 đến 65535.");
                return;
            }
            if (port < 1 || port > 65535) {
                showError("Cổng unicast phải nằm trong khoảng 1–65535.");
                return;
            }
        }
        IfaceItem item = (IfaceItem) ifaceCombo.getSelectedItem();
        UiApp.Conn conn = new UiApp.Conn();
        conn.transport = transport;
        conn.peers = needPeers ? peers : "";
        conn.port = port;
        conn.ifaceName = item == null ? "" : item.name;
        conn.name = server ? (nameField.getText() == null ? "" : nameField.getText().trim()) : "";
        try {
            JFrame frame = server ? UiApp.openSender(conn) : UiApp.openReceiver(conn);
            frame.setVisible(true);
            dispose();
        } catch (Exception ex) {
            String m = ex.getMessage();
            showError(m == null || m.isEmpty() ? ex.toString() : m);
        }
    }
}
