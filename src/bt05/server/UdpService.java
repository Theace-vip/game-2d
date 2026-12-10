package bt05.server;

import bt05.common.Log;
import bt05.common.Protocol;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Kenh UDP cua server: nhan vi tri (20 lan/giay/nguoi choi) va ping do RTT.
 *
 * <p>Moi goi phai co 4 byte "G051" va khoa phien (token) da cap khi dang nhap TCP.
 * Goi sai dinh danh hoac sai token bi loai bo va ghi log.</p>
 */
public final class UdpService implements Runnable {

    private final GameServer server;
    private final DatagramSocket socket;

    public UdpService(GameServer server, DatagramSocket socket) {
        this.server = server;
        this.socket = socket;
    }

    @Override
    public void run() {
        byte[] buf = new byte[Protocol.MAX_UDP];
        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
        Log.info("UDP dang nghe cong " + socket.getLocalPort());
        while (!socket.isClosed()) {
            try {
                pkt.setLength(buf.length);
                socket.receive(pkt);
            } catch (IOException e) {
                if (!socket.isClosed()) {
                    Log.error("Loi nhan UDP: " + e.getMessage());
                }
                return;
            }
            server.countUdpReceived();
            try {
                handle(pkt);
            } catch (RuntimeException e) {
                Log.error("Loi xu ly goi UDP: " + e);
            }
        }
    }

    private void handle(DatagramPacket pkt) {
        if (!Protocol.isMagic(pkt.getData(), pkt.getLength())) {
            server.countUdpBadMagic();
            Log.warn("Loai bo goi UDP sai dinh danh (" + pkt.getLength() + " byte) tu " + pkt.getSocketAddress());
            return;
        }
        ByteBuffer bb = ByteBuffer.wrap(pkt.getData(), 0, pkt.getLength());
        bb.position(4);
        int type = bb.get() & 0xFF;
        try {
            if (type == (Protocol.U_POSITION & 0xFF)) {
                handlePosition(pkt, bb);
            } else if (type == (Protocol.U_PING & 0xFF)) {
                handlePing(pkt, bb);
            } else if (type == (Protocol.U_ATTACK & 0xFF)) {
                handleAttack(pkt, bb);
            } else {
                server.countUdpBadMagic();
                Log.warn("Loai bo goi UDP kieu la 0x" + Integer.toHexString(type)
                        + " tu " + pkt.getSocketAddress());
            }
        } catch (BufferUnderflowException e) {
            server.countUdpBadMagic();
            Log.warn("Loai bo goi UDP thieu du lieu tu " + pkt.getSocketAddress());
        }
    }

    private void handlePosition(DatagramPacket pkt, ByteBuffer bb) {
        if (bb.remaining() < 24) {
            server.countUdpBadMagic();
            Log.warn("Loai bo goi vi tri khong du 29 byte tu " + pkt.getSocketAddress());
            return;
        }
        int playerId = bb.getInt();
        long token = bb.getLong();
        int seq = bb.getInt();
        float x = bb.getFloat();
        float y = bb.getFloat();

        PlayerSession s = server.session(playerId);
        if (s == null || s.token != token) {
            server.countUdpUnauth();
            if (server.shouldLogUnauth()) {
                Log.warn("Loai bo goi vi tri khong xac thuc (playerId=" + playerId
                        + ") tu " + pkt.getSocketAddress());
            }
            return;
        }
        InetSocketAddress source = new InetSocketAddress(pkt.getAddress(), pkt.getPort());
        InetSocketAddress known = s.udpEndpoint;
        if (known == null) {
            s.udpEndpoint = source;
            Log.info("Ghi nhan endpoint public cua " + s.name + ": " + source
                    + " (lay tu DatagramPacket, khong tin dia chi client tu khai)");
        } else if (!known.equals(source)) {
            s.udpEndpoint = source;
            Log.info("Endpoint cua " + s.name + " doi: " + known + " -> " + source + " (NAT rebinding)");
        }
        s.lastUdpAt = System.currentTimeMillis();
        server.room().applyPosition(s, x, y, seq);
    }

    /** Tan cong (0x13, 17 byte): magic(4), type(1), i32 id, i64 token. */
    private void handleAttack(DatagramPacket pkt, ByteBuffer bb) {
        if (bb.remaining() < 12) {
            server.countUdpBadMagic();
            Log.warn("Loai bo goi tan cong thieu du lieu tu " + pkt.getSocketAddress());
            return;
        }
        int playerId = bb.getInt();
        long token = bb.getLong();
        PlayerSession s = server.session(playerId);
        if (s == null || s.token != token) {
            server.countUdpUnauth();
            return;
        }
        server.room().applyAttack(s);
    }

    private void handlePing(DatagramPacket pkt, ByteBuffer bb) {
        if (bb.remaining() < 24) {
            return;
        }
        int playerId = bb.getInt();
        long token = bb.getLong();
        int seq = bb.getInt();
        long sentNanos = bb.getLong();
        PlayerSession s = server.session(playerId);
        if (s == null || s.token != token) {
            server.countUdpUnauth();
            return;
        }
        ByteBuffer out = ByteBuffer.allocate(21);
        out.put(Protocol.MAGIC);
        out.put(Protocol.U_PING_ACK);
        out.putInt(playerId);
        out.putInt(seq);
        out.putLong(sentNanos);
        try {
            socket.send(new DatagramPacket(out.array(), out.position(),
                    pkt.getAddress(), pkt.getPort()));
        } catch (IOException e) {
            Log.warn("Khong gui duoc ping ack: " + e.getMessage());
        }
    }
}
