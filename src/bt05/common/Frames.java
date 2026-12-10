package bt05.common;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Khung goi tin TCP cua nhom 05.
 *
 * <pre>
 * +--------+--------+----------------+-------------------+
 * | 4 byte | 1 byte |   4 byte       |   N byte          |
 * | "G051" |  kieu  |  do dai (N)    |   du lieu         |
 * +--------+--------+----------------+-------------------+
 * </pre>
 */
public final class Frames {

    /** Loi khi goi tin khong dung dinh danh hoac sai do dai. */
    public static class InvalidPacketException extends IOException {
        public InvalidPacketException(String message) {
            super(message);
        }
    }

    /** Mot khung da doc. */
    public static final class Frame {
        public final byte type;
        public final byte[] payload;

        public Frame(byte type, byte[] payload) {
            this.type = type;
            this.payload = payload;
        }

        public DataInputStream reader() {
            return new DataInputStream(new java.io.ByteArrayInputStream(payload));
        }
    }

    private Frames() {
    }

    /** Dong goi va gui mot khung TCP. */
    public static void write(OutputStream rawOut, byte type, byte[] payload) throws IOException {
        synchronized (rawOut) {
            DataOutputStream out = new DataOutputStream(rawOut);
            out.write(Protocol.MAGIC);
            out.writeByte(type);
            out.writeInt(payload.length);
            out.write(payload);
            out.flush();
        }
    }

    /**
     * Doc mot khung TCP. Goi sai dinh danh thi nem InvalidPacketException de ben goi
     * loai bo goi tin va ghi log.
     */
    public static Frame read(DataInputStream in) throws IOException {
        byte[] magic = new byte[4];
        in.readFully(magic);
        for (int i = 0; i < 4; i++) {
            if (magic[i] != Protocol.MAGIC[i]) {
                throw new InvalidPacketException("Sai dinh danh goi tin: "
                        + new String(magic, java.nio.charset.StandardCharsets.US_ASCII));
            }
        }
        byte type = in.readByte();
        int len = in.readInt();
        if (len < 0 || len > 1 << 20) {
            throw new InvalidPacketException("Do dai khung khong hop le: " + len);
        }
        byte[] payload = new byte[len];
        in.readFully(payload);
        return new Frame(type, payload);
    }

    /** Tien ich tao payload: byte/chuoi so nguyen nho. */
    public static final class Writer {
        private final ByteArrayOutputStream bos = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bos);

        public Writer u8(int v) {
            try {
                out.writeByte(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public Writer u16(int v) {
            try {
                out.writeShort(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public Writer i32(int v) {
            try {
                out.writeInt(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public Writer i64(long v) {
            try {
                out.writeLong(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public Writer f32(float v) {
            try {
                out.writeFloat(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public Writer str(String s) {
            try {
                Protocol.writeStr(out, s);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        public byte[] bytes() {
            return bos.toByteArray();
        }
    }
}
