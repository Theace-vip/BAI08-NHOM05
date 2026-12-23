package bai08.protocol;

import java.nio.charset.StandardCharsets;

/**
 * Gói ANNOUNCE (type = 1): thông báo do Sender phát multicast tới một kênh.
 *
 * <p>Kích thước phần đầu: 33 byte (magic 4 + type 1 + flags 1 + channel 1
 * + sourceId 8 + seq 4 + timestamp 8 + messageId 4 + contentLength 2).</p>
 */
public final class AnnouncePacket {

    public static final int HEADER_BYTES = 33;

    private final boolean pinned;
    private final int channel;
    private final long sourceId;
    private final int seq;
    private final long timestamp;
    private final int messageId;
    private final byte[] content;

    public AnnouncePacket(boolean pinned, int channel, long sourceId, int seq,
            long timestamp, int messageId, byte[] content) {
        this.pinned = pinned;
        this.channel = channel;
        this.sourceId = sourceId;
        this.seq = seq;
        this.timestamp = timestamp;
        this.messageId = messageId;
        this.content = content.clone();
    }

    public static AnnouncePacket ofText(boolean pinned, int channel, long sourceId, int seq,
            long timestamp, int messageId, String text) {
        return new AnnouncePacket(pinned, channel, sourceId, seq, timestamp, messageId,
                text.getBytes(StandardCharsets.UTF_8));
    }

    public boolean isPinned() {
        return pinned;
    }

    public int getChannel() {
        return channel;
    }

    public long getSourceId() {
        return sourceId;
    }

    public int getSeq() {
        return seq;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public int getMessageId() {
        return messageId;
    }

    public byte[] getContent() {
        return content.clone();
    }

    public String getText() {
        return new String(content, StandardCharsets.UTF_8);
    }

    public int totalBytes() {
        return HEADER_BYTES + content.length;
    }
}
