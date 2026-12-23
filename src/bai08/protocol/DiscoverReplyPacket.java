package bai08.protocol;

import java.nio.charset.StandardCharsets;

/**
 * Gói DISCOVER_REPLY (type = 3): Sender trả lời unicast cho Receiver,
 * cho biết IP (lấy từ địa chỉ gói), cổng multicast, danh sách kênh và tên nguồn.
 *
 * <p>Kích thước: 19 + số kênh + độ dài tên (byte UTF-8).</p>
 */
public final class DiscoverReplyPacket {

    public static final int FIXED_BYTES = 19;

    private final long sourceId;
    private final int multicastPort;
    private final int[] channels;
    private final byte[] name;

    public DiscoverReplyPacket(long sourceId, int multicastPort, int[] channels, byte[] name) {
        this.sourceId = sourceId;
        this.multicastPort = multicastPort;
        this.channels = channels.clone();
        this.name = name.clone();
    }

    public static DiscoverReplyPacket ofText(long sourceId, int multicastPort, int[] channels, String name) {
        return new DiscoverReplyPacket(sourceId, multicastPort, channels,
                name.getBytes(StandardCharsets.UTF_8));
    }

    public long getSourceId() {
        return sourceId;
    }

    public int getMulticastPort() {
        return multicastPort;
    }

    public int[] getChannels() {
        return channels.clone();
    }

    public String getName() {
        return new String(name, StandardCharsets.UTF_8);
    }

    public int totalBytes() {
        return FIXED_BYTES + channels.length + name.length;
    }
}
