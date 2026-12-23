package bai08.protocol;

import java.nio.ByteBuffer;

/**
 * Bộ mã hóa / giải mã gói tin theo PROTOCOL.md.
 * Tất cả số nhiều byte dùng big-endian (mặc định của ByteBuffer).
 */
public final class PacketCodec {

    private PacketCodec() {
    }

    /** Kiểm tra 4 byte đầu có đúng "M051" hay không. */
    public static boolean hasValidMagic(byte[] data, int offset, int length) {
        if (data == null || offset < 0 || length < 4 || offset + length > data.length) {
            return false;
        }
        for (int i = 0; i < Protocol.MAGIC.length; i++) {
            if (data[offset + i] != Protocol.MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    /** Trả về mã loại gói (byte thứ 5) hoặc -1 nếu gói quá ngắn. */
    public static int packetType(byte[] data, int offset, int length) {
        if (data == null || offset < 0 || length < 5 || offset + length > data.length) {
            return -1;
        }
        return data[offset + 4] & 0xFF;
    }

    /** Xem trước dữ liệu dạng văn bản (ký tự không in được thay bằng '.'). */
    public static String preview(byte[] data, int offset, int length, int maxChars) {
        if (data == null || length <= 0) {
            return "(rong)";
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(length, maxChars);
        for (int i = 0; i < n; i++) {
            int b = data[offset + i] & 0xFF;
            sb.append(b >= 32 && b <= 126 ? (char) b : '.');
        }
        if (length > maxChars) {
            sb.append("...");
        }
        return sb.toString();
    }

    private static void requireMagic(byte[] data, int offset, int length) throws PacketException {
        if (data == null || offset < 0 || length < 0 || offset + length > data.length) {
            throw PacketException.badFormat("Vung du lieu khong hop le");
        }
        if (length >= 4) {
            boolean ok = true;
            for (int i = 0; i < Protocol.MAGIC.length; i++) {
                if (data[offset + i] != Protocol.MAGIC[i]) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                return;
            }
        }
        throw PacketException.wrongIdentifier(
                "Sai nhan dang (khong phai " + Protocol.MAGIC_TEXT + "): \""
                + preview(data, offset, length, 12) + "\"");
    }

    // ------------------------------------------------------------------
    // ANNOUNCE
    // ------------------------------------------------------------------
    public static byte[] encodeAnnounce(AnnouncePacket p) {
        byte[] content = p.getContent();
        if (content.length > Protocol.MAX_CONTENT_BYTES) {
            throw new IllegalArgumentException("Noi dung vuot qua " + Protocol.MAX_CONTENT_BYTES
                    + " byte UTF-8 (" + content.length + " byte)");
        }
        if (p.getChannel() < Protocol.FIRST_CHANNEL || p.getChannel() > Protocol.LAST_CHANNEL) {
            throw new IllegalArgumentException("Ma kenh khong hop le: " + p.getChannel());
        }
        ByteBuffer bb = ByteBuffer.allocate(AnnouncePacket.HEADER_BYTES + content.length);
        bb.put(Protocol.MAGIC);                       // 4 byte
        bb.put((byte) Protocol.TYPE_ANNOUNCE);        // 1 byte
        bb.put((byte) (p.isPinned() ? Protocol.FLAG_PINNED : 0)); // 1 byte
        bb.put((byte) p.getChannel());                // 1 byte
        bb.putLong(p.getSourceId());                  // 8 byte
        bb.putInt(p.getSeq());                        // 4 byte
        bb.putLong(p.getTimestamp());                 // 8 byte
        bb.putInt(p.getMessageId());                  // 4 byte
        bb.putShort((short) content.length);          // 2 byte
        bb.put(content);                              // n byte
        return bb.array();
    }

    public static AnnouncePacket decodeAnnounce(byte[] data, int offset, int length) throws PacketException {
        requireMagic(data, offset, length);
        if (length < 5) {
            throw PacketException.badFormat("Goi qua ngan (" + length + " byte), thieu truong type");
        }
        int type = data[offset + 4] & 0xFF;
        if (type != Protocol.TYPE_ANNOUNCE) {
            throw PacketException.badFormat("Khong phai goi ANNOUNCE (type=" + type + ")");
        }
        if (length < AnnouncePacket.HEADER_BYTES) {
            throw PacketException.badFormat("Goi ANNOUNCE thieu truong: " + length + " byte");
        }
        ByteBuffer bb = ByteBuffer.wrap(data, offset, length);
        bb.position(offset + 5);
        int flags = bb.get() & 0xFF;
        int channel = bb.get() & 0xFF;
        long sourceId = bb.getLong();
        int seq = bb.getInt();
        long timestamp = bb.getLong();
        int messageId = bb.getInt();
        int contentLength = bb.getShort() & 0xFFFF;
        if (channel < Protocol.FIRST_CHANNEL || channel > Protocol.LAST_CHANNEL) {
            throw PacketException.badFormat("Ma kenh khong hop le: " + channel);
        }
        if ((flags & ~Protocol.FLAG_PINNED) != 0) {
            throw PacketException.badFormat("Co flags khong hop le: 0x" + Integer.toHexString(flags));
        }
        if (contentLength > Protocol.MAX_CONTENT_BYTES) {
            throw PacketException.badFormat("contentLength vuot qua gioi han: " + contentLength);
        }
        if (length != AnnouncePacket.HEADER_BYTES + contentLength) {
            throw PacketException.badFormat("contentLength (" + contentLength
                    + ") khong khop do dai goi (" + length + ")");
        }
        byte[] content = new byte[contentLength];
        bb.get(content);
        return new AnnouncePacket((flags & Protocol.FLAG_PINNED) != 0, channel, sourceId, seq,
                timestamp, messageId, content);
    }

    // ------------------------------------------------------------------
    // DISCOVER
    // ------------------------------------------------------------------
    public static byte[] encodeDiscover(int replyPort) {
        if (replyPort < 1 || replyPort > 65535) {
            throw new IllegalArgumentException("Cong phan hoi khong hop le: " + replyPort);
        }
        ByteBuffer bb = ByteBuffer.allocate(DiscoverPacket.TOTAL_BYTES);
        bb.put(Protocol.MAGIC);
        bb.put((byte) Protocol.TYPE_DISCOVER);
        bb.put((byte) 0);                     // flags
        bb.putShort((short) replyPort);
        return bb.array();
    }

    public static DiscoverPacket decodeDiscover(byte[] data, int offset, int length) throws PacketException {
        requireMagic(data, offset, length);
        if (length != DiscoverPacket.TOTAL_BYTES) {
            throw PacketException.badFormat("Goi DISCOVER sai do dai: " + length + " byte (mong doi 8)");
        }
        int type = data[offset + 4] & 0xFF;
        if (type != Protocol.TYPE_DISCOVER) {
            throw PacketException.badFormat("Khong phai goi DISCOVER (type=" + type + ")");
        }
        ByteBuffer bb = ByteBuffer.wrap(data, offset, length);
        bb.position(offset + 5);
        int flags = bb.get() & 0xFF;
        int replyPort = bb.getShort() & 0xFFFF;
        if (flags != 0) {
            throw PacketException.badFormat("Co flags khong hop le: 0x" + Integer.toHexString(flags));
        }
        if (replyPort == 0) {
            throw PacketException.badFormat("replyPort = 0");
        }
        return new DiscoverPacket(replyPort);
    }

    // ------------------------------------------------------------------
    // DISCOVER_REPLY
    // ------------------------------------------------------------------
    public static byte[] encodeDiscoverReply(DiscoverReplyPacket p) {
        int[] channels = p.getChannels();
        byte[] name = p.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (channels.length < 1 || channels.length > Protocol.LAST_CHANNEL) {
            throw new IllegalArgumentException("So kenh khong hop le: " + channels.length);
        }
        for (int ch : channels) {
            if (ch < Protocol.FIRST_CHANNEL || ch > Protocol.LAST_CHANNEL) {
                throw new IllegalArgumentException("Ma kenh khong hop le: " + ch);
            }
        }
        if (name.length > Protocol.MAX_SENDER_NAME_BYTES) {
            throw new IllegalArgumentException("Ten nguon phat qua dai: " + name.length + " byte");
        }
        ByteBuffer bb = ByteBuffer.allocate(DiscoverReplyPacket.FIXED_BYTES + channels.length + name.length);
        bb.put(Protocol.MAGIC);                                       // 4
        bb.put((byte) Protocol.TYPE_DISCOVER_REPLY);                  // 1
        bb.put((byte) 0);                                             // flags 1
        bb.putLong(p.getSourceId());                                  // 8
        bb.putShort((short) p.getMulticastPort());                    // 2
        bb.put((byte) channels.length);                               // 1
        for (int ch : channels) {
            bb.put((byte) ch);                                        // n
        }
        bb.putShort((short) name.length);                             // 2
        bb.put(name);                                                 // n
        return bb.array();
    }

    public static DiscoverReplyPacket decodeDiscoverReply(byte[] data, int offset, int length) throws PacketException {
        requireMagic(data, offset, length);
        if (length < 5) {
            throw PacketException.badFormat("Goi qua ngan, thieu truong type");
        }
        int type = data[offset + 4] & 0xFF;
        if (type != Protocol.TYPE_DISCOVER_REPLY) {
            throw PacketException.badFormat("Khong phai goi DISCOVER_REPLY (type=" + type + ")");
        }
        if (length < DiscoverReplyPacket.FIXED_BYTES) {
            throw PacketException.badFormat("Goi DISCOVER_REPLY thieu truong: " + length + " byte");
        }
        ByteBuffer bb = ByteBuffer.wrap(data, offset, length);
        bb.position(offset + 5);
        int flags = bb.get() & 0xFF;
        long sourceId = bb.getLong();
        int multicastPort = bb.getShort() & 0xFFFF;
        int channelCount = bb.get() & 0xFF;
        if (flags != 0) {
            throw PacketException.badFormat("Co flags khong hop le: 0x" + Integer.toHexString(flags));
        }
        if (channelCount < 1 || channelCount > Protocol.LAST_CHANNEL) {
            throw PacketException.badFormat("channelCount khong hop le: " + channelCount);
        }
        if (length < DiscoverReplyPacket.FIXED_BYTES + channelCount) {
            throw PacketException.badFormat("Goi DISCOVER_REPLY thieu danh sach kenh");
        }
        int[] channels = new int[channelCount];
        for (int i = 0; i < channelCount; i++) {
            int ch = bb.get() & 0xFF;
            if (ch < Protocol.FIRST_CHANNEL || ch > Protocol.LAST_CHANNEL) {
                throw PacketException.badFormat("Ma kenh trong DISCOVER_REPLY khong hop le: " + ch);
            }
            channels[i] = ch;
        }
        int nameLength = bb.getShort() & 0xFFFF;
        if (nameLength > Protocol.MAX_SENDER_NAME_BYTES) {
            throw PacketException.badFormat("Ten nguon phat qua dai: " + nameLength);
        }
        if (length != DiscoverReplyPacket.FIXED_BYTES + channelCount + nameLength) {
            throw PacketException.badFormat("Do dai goi DISCOVER_REPLY khong khop");
        }
        byte[] name = new byte[nameLength];
        bb.get(name);
        return new DiscoverReplyPacket(sourceId, multicastPort, channels, name);
    }
}
