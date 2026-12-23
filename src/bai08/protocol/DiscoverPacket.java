package bai08.protocol;

/**
 * Gói DISCOVER (type = 2): Receiver gửi multicast tới kênh điều khiển
 * để tìm các nguồn phát đang chạy. Kích thước: 8 byte.
 */
public final class DiscoverPacket {

    public static final int TOTAL_BYTES = 8;

    private final int replyPort;

    public DiscoverPacket(int replyPort) {
        this.replyPort = replyPort;
    }

    /** Cổng unicast mà Receiver đang chờ gói trả lời. */
    public int getReplyPort() {
        return replyPort;
    }
}
