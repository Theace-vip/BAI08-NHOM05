package bai08.protocol;

import java.nio.charset.StandardCharsets;

/**
 * Hằng số dùng chung của giao thức BAI08-NHOM05 (BT01).
 *
 * <p>Mọi gói tin bắt đầu bằng 4 byte nhận dạng {@code M051}
 * (M + mã nhóm 05 + phiên bản giao thức 1).</p>
 */
public final class Protocol {

    private Protocol() {
    }

    /** Mã nhóm 2 chữ số. */
    public static final String GROUP_CODE = "05";
    /** Phiên bản giao thức. */
    public static final String VERSION = "1";
    /** 4 byte nhận dạng gói: M051. */
    public static final String MAGIC_TEXT = "M" + GROUP_CODE + VERSION;
    public static final byte[] MAGIC = MAGIC_TEXT.getBytes(StandardCharsets.US_ASCII);

    /** Tiền tố địa chỉ nhóm multicast: 239.255.&lt;mã nhóm&gt;.k (nhóm 05 -&gt; 239.255.5.k). */
    public static final String GROUP_PREFIX = "239.255." + Integer.parseInt(GROUP_CODE) + ".";
    /** Kênh điều khiển dùng cho gói DISCOVER. */
    public static final int CONTROL_CHANNEL = 4;
    /** Các kênh bảng tin. */
    public static final int FIRST_CHANNEL = 1;
    public static final int LAST_CHANNEL = 3;

    /** Cổng multicast = 5000 + 10 * mã nhóm. */
    public static final int MULTICAST_PORT = 5050;
    /** Cổng nhận phản hồi unicast = cổng multicast + 1. */
    public static final int UNICAST_REPLY_PORT = 5051;
    /**
     * Cổng cho kênh unicast qua Tailscale/VPN (ANNOUNCE và DISCOVER gửi unicast).
     * Tách khỏi 5050 vì một số máy Windows có dịch vụ hệ thống (CDPSvc) chiếm UDP 5050.
     */
    public static final int UNICAST_PORT = 15050;

    /** TTL mặc định của gói multicast. */
    public static final int DEFAULT_TTL = 1;
    /** Chu kỳ phát lặp thông báo ghim (ms). */
    public static final long PINNED_INTERVAL_MS = 10_000L;
    /** Thời gian chờ gói DISCOVER_REPLY (ms). */
    public static final int DISCOVER_WINDOW_MS = 2_000;

    /** Độ dài nội dung tối đa (byte UTF-8). */
    public static final int MAX_CONTENT_BYTES = 1024;
    /** Độ dài tên nguồn phát trong DISCOVER_REPLY tối đa (byte UTF-8). */
    public static final int MAX_SENDER_NAME_BYTES = 200;
    /** Kích thước đệm nhận gói. */
    public static final int BUFFER_SIZE = 2048;

    // Loại gói (trường type, 1 byte)
    public static final int TYPE_ANNOUNCE = 1;
    public static final int TYPE_DISCOVER = 2;
    public static final int TYPE_DISCOVER_REPLY = 3;

    // Cờ trong trường flags của gói ANNOUNCE
    public static final int FLAG_PINNED = 0x01;

    /** Địa chỉ nhóm của một kênh bảng tin (1..3). */
    public static String channelGroup(int channel) {
        if (channel < FIRST_CHANNEL || channel > LAST_CHANNEL) {
            throw new IllegalArgumentException("Ma kenh khong hop le: " + channel);
        }
        return GROUP_PREFIX + channel;
    }

    /** Địa chỉ nhóm điều khiển cho gói DISCOVER. */
    public static String controlGroup() {
        return GROUP_PREFIX + CONTROL_CHANNEL;
    }
}
