package bai08.protocol;

/**
 * Lỗi khi giải mã gói tin. Phân biệt sai nhận dạng (magic khác M051)
 * với sai cấu trúc (đúng nhận dạng nhưng sai độ dài / trường dữ liệu).
 */
public final class PacketException extends Exception {

    private final boolean wrongIdentifier;

    private PacketException(String message, boolean wrongIdentifier) {
        super(message);
        this.wrongIdentifier = wrongIdentifier;
    }

    public static PacketException wrongIdentifier(String message) {
        return new PacketException(message, true);
    }

    public static PacketException badFormat(String message) {
        return new PacketException(message, false);
    }

    /** true nếu gói sai 4 byte nhận dạng M051. */
    public boolean isWrongIdentifier() {
        return wrongIdentifier;
    }
}
