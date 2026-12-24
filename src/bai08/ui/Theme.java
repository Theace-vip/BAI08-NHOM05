package bai08.ui;

import java.awt.Color;
import java.awt.Font;

/** Bảng màu, phông chữ dùng chung cho giao diện BAI08-NHOM05. */
public final class Theme {

    private Theme() {
    }

    public static final Color BG = new Color(0x0B1220);
    public static final Color BG_2 = new Color(0x0A1425);
    public static final Color SURFACE = new Color(0x141E33);
    public static final Color SURFACE_2 = new Color(0x1B2942);
    public static final Color BORDER = new Color(0x26364F);
    public static final Color TEXT = new Color(0xE8EFFA);
    public static final Color MUTED = new Color(0x8FA3BF);
    public static final Color CYAN = new Color(0x38BDF8);
    public static final Color INDIGO = new Color(0x818CF8);
    public static final Color VIOLET = new Color(0xA78BFA);
    public static final Color GREEN = new Color(0x34D399);
    public static final Color AMBER = new Color(0xFBBF24);
    public static final Color ROSE = new Color(0xFB7185);
    public static final Color LOG_BG = new Color(0x070D18);
    public static final Color LOG_TEXT = new Color(0xC7D5EA);

    public static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
    public static final Font FONT_SMALL = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    public static final Font FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    public static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 18);
    public static final Font FONT_HERO = new Font(Font.SANS_SERIF, Font.BOLD, 36);
    public static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    /** Màu trong suốt từ một màu cho trước. */
    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    /** Màu nhận diện của kênh 1, 2, 3. */
    public static Color channelColor(int ch) {
        switch (ch) {
            case 1:
                return CYAN;
            case 2:
                return VIOLET;
            case 3:
                return AMBER;
            default:
                return INDIGO;
        }
    }
}
