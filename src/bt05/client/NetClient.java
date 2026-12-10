package bt05.client;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import javax.swing.SwingUtilities;

/**
 * Ket noi TCP cua client: dang nhap, phong cho, chat, diem, nguoi thang.
 * Kenh nay dung TCP vi tin nhan va diem phai den du va dung thu tu.
 */
public final class NetClient {

    /** Nhan su kien tu server (goi tren luong doc, UI tu chuyen sang EDT). */
    public interface Listener {
        void onLogin(boolean ok, int playerId, long token, int udpPort, String name, String message);

        void onLobby(byte[] payload);

        void onChat(String from, String text);

        void onGameStart(byte[] payload);

        void onScore(byte[] payload);

        void onGameEnd(byte[] payload);

        void onLeaderboard(byte[] payload);

        void onError(String message);

        void onDisconnected(String reason);

        /** Server bao ca van tam dung hoac tiep tuc. */
        default void onPause(boolean paused) {
        }
    }

    private final String host;
    private final int port;
    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private volatile Listener listener;
    private volatile boolean closed;

    public NetClient(String host, int port, Listener listener) throws IOException {
        this.host = host;
        this.port = port;
        this.listener = listener;
        this.socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), 5000);
        socket.setTcpNoDelay(true);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        Thread reader = new Thread(this::readLoop, "tcp-reader");
        reader.setDaemon(true);
        reader.start();
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    /** Gui mot khung TCP len server. */
    public void send(byte type, byte[] payload) {
        try {
            Frames.write(out, type, payload);
        } catch (IOException e) {
            Log.error("Khong gui duoc goi TCP: " + e.getMessage());
            disconnect("Mat ket noi TCP: " + e.getMessage());
        }
    }

    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void readLoop() {
        try {
            while (!closed) {
                Frames.Frame f = Frames.read(in);
                dispatch(f);
            }
        } catch (Frames.InvalidPacketException e) {
            Log.error("Server gui khung sai dinh danh: " + e.getMessage());
            disconnect("Goi tin sai dinh danh (" + Protocol.MAGIC_STR + ")");
        } catch (EOFException e) {
            disconnect("Server dong ket noi");
        } catch (IOException e) {
            if (!closed) {
                disconnect("Loi mang: " + e.getMessage());
            }
        }
    }

    private void dispatch(Frames.Frame f) {
        Listener l = listener;
        if (l == null) {
            return;
        }
        try {
            DataInputStream r = new DataInputStream(new ByteArrayInputStream(f.payload));
            switch (f.type) {
                case Protocol.T_LOGIN_RESULT: {
                    boolean ok = r.readUnsignedByte() == 1;
                    int id = r.readInt();
                    long token = r.readLong();
                    int udpPort = r.readUnsignedShort();
                    String name = Protocol.readStr(r);
                    String msg = Protocol.readStr(r);
                    l.onLogin(ok, id, token, udpPort, name, msg);
                    break;
                }
                case Protocol.T_LOBBY:
                    l.onLobby(f.payload);
                    break;
                case Protocol.T_CHAT: {
                    String from = Protocol.readStr(r);
                    String text = Protocol.readStr(r);
                    l.onChat(from, text);
                    break;
                }
                case Protocol.T_GAME_START:
                    l.onGameStart(f.payload);
                    break;
                case Protocol.T_SCORE:
                    l.onScore(f.payload);
                    break;
                case Protocol.T_GAME_END:
                    l.onGameEnd(f.payload);
                    break;
                case Protocol.T_LEADERBOARD:
                    l.onLeaderboard(f.payload);
                    break;
                case Protocol.T_PAUSE:
                    l.onPause(r.readUnsignedByte() == 1);
                    break;
                case Protocol.T_ERROR:
                    l.onError(Protocol.readStr(r));
                    break;
                default:
                    Log.warn("Bo qua goi TCP kieu la 0x" + Integer.toHexString(f.type & 0xFF));
            }
        } catch (IOException e) {
            Log.error("Khong doc duoc goi tin: " + e.getMessage());
        }
    }

    private void disconnect(String reason) {
        if (closed) {
            return;
        }
        closed = true;
        Listener l = listener;
        if (l != null) {
            SwingUtilities.invokeLater(() -> l.onDisconnected(reason));
        }
    }
}
