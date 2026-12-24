package bai08.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.LayoutManager;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** Bộ thành phần giao diện tự vẽ (không dùng thư viện ngoài) cho UI BAI08-NHOM05. */
public final class UiKit {

    private UiKit() {
    }

    public static JLabel label(String text, Color color, Font font) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(font);
        l.setOpaque(false);
        return l;
    }

    /** Chấm tròn màu trang trí. */
    public static RoundedPanel dot(Color color, int size) {
        RoundedPanel p = new RoundedPanel(size, color, color, null);
        p.setPreferredSize(new Dimension(size, size));
        p.setMinimumSize(new Dimension(size, size));
        p.setMaximumSize(new Dimension(size, size));
        return p;
    }

    /** Logo nhỏ "M051" với nền chuyển sắc. */
    public static RoundedPanel logo(int size) {
        RoundedPanel p = new RoundedPanel(Math.round(size * 0.3f), Theme.CYAN, Theme.INDIGO, null);
        p.setPreferredSize(new Dimension(size, size));
        p.setMinimumSize(new Dimension(size, size));
        p.setMaximumSize(new Dimension(size, size));
        p.setLayout(new GridBagLayout());
        JLabel l = new JLabel("M051");
        l.setForeground(Color.WHITE);
        l.setFont(Theme.FONT.deriveFont(Font.BOLD, size <= 42 ? 10f : 13f));
        p.add(l);
        return p;
    }

    /** Thanh cuộn tối, mảnh, ẩn nút mũi tên. */
    public static JScrollPane scroll(Component view, Color bg) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(null);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(true);
        sp.getViewport().setBackground(bg);
        sp.setBackground(bg);
        sp.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.getHorizontalScrollBar().setUI(new DarkScrollBarUI());
        sp.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 10));
        sp.getHorizontalScrollBar().setOpaque(false);
        return sp;
    }

    /** Nền tối có chuyển sắc và 2 vệt sáng mềm (dùng cho màn hình kết nối). */
    public static class BackgroundPanel extends JPanel {

        public BackgroundPanel(LayoutManager lm) {
            super(lm);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth();
            int h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, new Color(0x091120), w, h, new Color(0x101D38)));
            g2.fillRect(0, 0, w, h);
            glow(g2, w - 140f, -100f, 420f, Theme.CYAN, 80);
            glow(g2, 60f, h - 40f, 380f, Theme.INDIGO, 65);
            glow(g2, w * 0.45f, h * 0.55f, 460f, Theme.VIOLET, 28);
            g2.dispose();
        }

        private static void glow(Graphics2D g2, float cx, float cy, float r, Color color, int alpha) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RadialGradientPaint paint = new RadialGradientPaint(
                    new Point2D.Float(cx, cy), r,
                    new float[]{0f, 1f},
                    new Color[]{Theme.alpha(color, alpha), Theme.alpha(color, 0)});
            g2.setPaint(paint);
            g2.fillOval(Math.round(cx - r), Math.round(cy - r), Math.round(r * 2), Math.round(r * 2));
        }
    }

    /** Khung bo góc, có thể tô nền đơn sắc hoặc chuyển sắc. */
    public static class RoundedPanel extends JPanel {

        private final int arc;
        private Color fill;
        private Color gradientEnd;
        private Color border;

        public RoundedPanel(int arc, Color fill, Color border) {
            this(arc, fill, null, border);
        }

        public RoundedPanel(int arc, Color fill, Color gradientEnd, Color border) {
            this.arc = arc;
            this.fill = fill;
            this.gradientEnd = gradientEnd;
            this.border = border;
            setOpaque(false);
        }

        public void setFill(Color fill) {
            this.fill = fill;
            repaint();
        }

        public void setBorderColor(Color border) {
            this.border = border;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (w > 0 && h > 0) {
                if (gradientEnd != null) {
                    g2.setPaint(new GradientPaint(0, 0, fill, w, h, gradientEnd));
                } else {
                    g2.setColor(fill);
                }
                g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
                if (border != null) {
                    g2.setColor(border);
                    g2.setStroke(new BasicStroke(1f));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                }
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Nút chính có nền chuyển sắc, tự vẽ chữ và trạng thái hover/pressed. */
    public static class GradientButton extends JButton {

        private final Color c1;
        private final Color c2;
        private final int arc;

        public GradientButton(String text, Color c1, Color c2, int arc) {
            super(text);
            this.c1 = c1;
            this.c2 = c2;
            this.arc = arc;
            setFont(Theme.FONT_BOLD.deriveFont(Font.BOLD, 13f));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setRolloverEnabled(true);
            setBorder(new EmptyBorder(9, 16, 9, 16));
        }

        public static GradientButton primary(String text) {
            return new GradientButton(text, Theme.CYAN, Theme.INDIGO, 14);
        }

        public static GradientButton warm(String text) {
            return new GradientButton(text, new Color(0xF59E0B), new Color(0xFB7185), 14);
        }

        public static GradientButton ghost(String text) {
            return new GradientButton(text, Theme.SURFACE_2, Theme.SURFACE_2, 12);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            Color a = c1;
            Color b = c2;
            if (!isEnabled()) {
                a = new Color(0x2B3A55);
                b = new Color(0x223049);
            } else {
                ButtonModel m = getModel();
                if (m.isPressed()) {
                    a = a.darker();
                    b = b.darker();
                } else if (m.isRollover()) {
                    a = lighten(a, 18);
                    b = lighten(b, 18);
                }
            }
            if (w > 0 && h > 0) {
                g2.setPaint(new GradientPaint(0, 0, a, w, h, b));
                g2.fillRoundRect(0, 0, w, h, arc, arc);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                String t = getText() == null ? "" : getText();
                int tx = (w - fm.stringWidth(t)) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(isEnabled() ? getForeground() : Theme.MUTED);
                g2.drawString(t, tx, ty);
            }
            g2.dispose();
        }

        private static Color lighten(Color c, int d) {
            return new Color(Math.min(255, c.getRed() + d), Math.min(255, c.getGreen() + d),
                    Math.min(255, c.getBlue() + d));
        }
    }

    /** Nút bật/tắt dạng viên thuốc (chọn vai trò, phương thức, kênh, loopback). */
    public static class PillToggle extends JToggleButton {

        private final Color accent;
        private final int arc;

        public PillToggle(String text, Color accent, int arc) {
            super(text);
            this.accent = accent;
            this.arc = arc;
            setFont(Theme.FONT_BOLD.deriveFont(Font.BOLD, 13f));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setRolloverEnabled(true);
            setBorder(new EmptyBorder(8, 10, 8, 10));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (w > 0 && h > 0) {
                boolean sel = isSelected();
                ButtonModel m = getModel();
                Color bg;
                if (!isEnabled()) {
                    bg = new Color(0x0E1728);
                } else if (sel) {
                    bg = Theme.alpha(accent, 48);
                } else if (m.isRollover()) {
                    bg = new Color(0x18263E);
                } else {
                    bg = new Color(0x101A2C);
                }
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
                Color bc;
                if (sel) {
                    bc = accent;
                } else if (m.isRollover()) {
                    bc = Theme.alpha(accent, 130);
                } else {
                    bc = Theme.BORDER;
                }
                g2.setColor(bc);
                g2.setStroke(new BasicStroke(sel ? 1.7f : 1f));
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                String t = getText() == null ? "" : getText();
                int tx = (w - fm.stringWidth(t)) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(!isEnabled() ? Theme.MUTED : (sel ? Color.WHITE : Theme.TEXT));
                g2.drawString(t, tx, ty);
            }
            g2.dispose();
        }
    }

    /** Nhãn nhỏ dạng viên (badge) có nền màu trong suốt. */
    public static class Badge extends JLabel {

        private Color bg;

        public Badge(String text, Color color) {
            super(text);
            this.bg = color;
            setForeground(color);
            setFont(Theme.FONT_SMALL.deriveFont(Font.BOLD, 11f));
            setBorder(new EmptyBorder(4, 10, 4, 10));
            setOpaque(false);
        }

        public void setColor(Color color) {
            this.bg = color;
            setForeground(color);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(Theme.alpha(bg, 40));
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Thẻ hiển thị một chỉ số: tiêu đề nhỏ, giá trị lớn, dòng phụ. */
    public static class StatCard extends RoundedPanel {

        private final JLabel valueLabel;
        private final JLabel subLabel;

        public StatCard(String title, Color accent, String value, String sub) {
            super(16, Theme.SURFACE, Theme.BORDER);
            setLayout(new BorderLayout(0, 2));
            setBorder(new EmptyBorder(9, 12, 9, 12));
            JLabel t = label(title, Theme.MUTED, Theme.FONT_SMALL.deriveFont(Font.BOLD, 10.5f));
            valueLabel = label(value, accent, Theme.FONT.deriveFont(Font.BOLD, 21f));
            subLabel = label(sub == null ? " " : sub, Theme.MUTED, Theme.FONT_SMALL.deriveFont(11.5f));
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            valueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            subLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            texts.add(valueLabel);
            texts.add(Box.createVerticalStrut(1));
            texts.add(subLabel);
            add(t, BorderLayout.NORTH);
            add(texts, BorderLayout.CENTER);
        }

        public void setValue(String v) {
            valueLabel.setText(v);
        }

        public void setSub(String s) {
            subLabel.setText(s == null ? " " : s);
        }

        public void setAccent(Color c) {
            valueLabel.setForeground(c);
        }
    }

    /** Ô nhập bo góc, viền sáng lên khi có focus. */
    public static class RoundedTextField extends JTextField {

        public RoundedTextField() {
            setOpaque(false);
            setFont(Theme.FONT);
            setForeground(Theme.TEXT);
            setCaretColor(Theme.CYAN);
            setSelectionColor(Theme.alpha(Theme.CYAN, 90));
            setSelectedTextColor(Color.WHITE);
            setDisabledTextColor(Theme.MUTED);
            setBorder(new EmptyBorder(9, 12, 9, 12));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (w > 0 && h > 0) {
                g2.setColor(isEnabled() ? Theme.SURFACE_2 : new Color(0x121C2E));
                g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
                g2.setColor(hasFocus() ? Theme.CYAN : Theme.BORDER);
                g2.setStroke(new BasicStroke(hasFocus() ? 1.5f : 1f));
                g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Hộp chọn (JComboBox) tông tối. */
    public static class DarkComboBox<E> extends JComboBox<E> {

        public DarkComboBox() {
            setUI(new BasicComboBoxUI() {
                @Override
                protected JButton createArrowButton() {
                    JButton b = new JButton() {
                        @Override
                        protected void paintComponent(Graphics g) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            g2.setColor(Theme.MUTED);
                            int cx = getWidth() / 2;
                            int cy = getHeight() / 2;
                            g2.fillPolygon(new int[]{cx - 5, cx + 5, cx}, new int[]{cy - 3, cy - 3, cy + 3}, 3);
                            g2.dispose();
                        }
                    };
                    b.setPreferredSize(new Dimension(26, 22));
                    b.setBorder(null);
                    b.setContentAreaFilled(false);
                    b.setFocusable(false);
                    return b;
                }

                @Override
                public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
                    g.setColor(Theme.SURFACE_2);
                    g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
                }
            });
            setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                        boolean isSelected, boolean cellHasFocus) {
                    JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                    l.setOpaque(true);
                    l.setBackground(isSelected ? new Color(0x243B5E) : Theme.SURFACE_2);
                    l.setForeground(Theme.TEXT);
                    l.setFont(Theme.FONT_SMALL);
                    l.setBorder(new EmptyBorder(6, 8, 6, 8));
                    return l;
                }
            });
            setFont(Theme.FONT_SMALL);
            setForeground(Theme.TEXT);
            setBackground(Theme.SURFACE_2);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.BORDER),
                    new EmptyBorder(4, 6, 4, 2)));
            setFocusable(false);
            setMaximumRowCount(10);
        }
    }

    /** Thanh cuộn tối giản: không nút mũi tên, con trượt bo tròn. */
    public static class DarkScrollBarUI extends BasicScrollBarUI {

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return zeroButton();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return zeroButton();
        }

        private static JButton zeroButton() {
            JButton b = new JButton();
            Dimension z = new Dimension(0, 0);
            b.setPreferredSize(z);
            b.setMinimumSize(z);
            b.setMaximumSize(z);
            b.setBorder(null);
            b.setFocusable(false);
            return b;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            // không vẽ track
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || r.width < 2) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0x33445F));
            g2.fillRoundRect(r.x + 3, r.y, Math.max(2, r.width - 6), r.height, 8, 8);
            g2.dispose();
        }
    }
}
