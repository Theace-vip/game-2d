package bt05.server;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import bt05.server.db.PlayerDao;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.util.List;

/**
 * Xu ly mot ket noi TCP: dang nhap, phong cho, chat, san sang, bang xep hang.
 * Kenh TCP dam bao tin nhan va diem den dung va du (khong mat, dung thu tu).
 */
public final class ClientHandler implements Runnable {

    private final GameServer server;
    private final Socket socket;
    private final String remote;

    private DataInputStream in;
    private DataOutputStream out;
    private PlayerSession session;

    public ClientHandler(GameServer server, Socket socket) {
        this.server = server;
        this.socket = socket;
        this.remote = String.valueOf(socket.getRemoteSocketAddress());
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            s.setTcpNoDelay(true);
            in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            Log.info("Co ket noi TCP tu " + remote);
            while (true) {
                Frames.Frame frame;
                try {
                    frame = Frames.read(in);
                } catch (Frames.InvalidPacketException e) {
                    server.countTcpBadFrame();
                    Log.warn("Loai bo khung TCP sai dinh danh tu " + remote + ": " + e.getMessage());
                    break;
                }
                handle(frame);
            }
        } catch (EOFException e) {
            Log.info("Dong ket noi TCP: " + (session == null ? remote : session.name));
        } catch (IOException e) {
            Log.warn("Loi TCP voi " + (session == null ? remote : session.name) + ": " + e.getMessage());
        } finally {
            disconnect();
        }
    }

    private void handle(Frames.Frame frame) throws IOException {
        DataInputStream r = frame.reader();
        switch (frame.type) {
            case Protocol.T_LOGIN:
                handleLogin(r);
                break;
            case Protocol.T_READY:
                if (session == null) {
                    break;
                }
                session.ready = r.readUnsignedByte() == 1;
                Log.info("San sang: " + session.name + " = " + session.ready);
                server.room().checkStart();
                server.broadcastLobby();
                break;
            case Protocol.T_CHAT:
                if (session == null) {
                    break;
                }
                String text = Protocol.readStr(r);
                if (text.length() > 300) {
                    text = text.substring(0, 300);
                }
                text = text.replace('\n', ' ').replace('\r', ' ');
                Log.info("Chat " + session.name + ": " + text);
                server.broadcast(Protocol.T_CHAT,
                        new Frames.Writer().str(session.name).str(text).bytes());
                break;
            case Protocol.T_PAUSE:
                if (session == null) {
                    break;
                }
                server.room().setPaused(r.readUnsignedByte() == 1, session.name);
                break;
            case Protocol.T_LEAVE:
                if (session == null) {
                    break;
                }
                Log.info("Nguoi choi " + session.name + " xin thoat van");
                server.room().leaveGame(session);
                break;
            case Protocol.T_LEADERBOARD_REQ:
                if (session == null) {
                    break;
                }
                sendLeaderboard();
                break;
            default:
                Log.warn("Bo qua goi TCP kieu la 0x" + Integer.toHexString(frame.type & 0xFF)
                        + " tu " + (session == null ? remote : session.name));
        }
    }

    private void handleLogin(DataInputStream r) throws IOException {
        if (session != null) {
            sendError("Ban da dang nhap roi");
            return;
        }
        String user = Protocol.readStr(r);
        String pass = Protocol.readStr(r);
        int mode = r.readUnsignedByte();   // 0 = dang nhap, 1 = dang ky
        PlayerDao.AuthResult res = (mode == 1)
                ? PlayerDao.register(user, pass)
                : PlayerDao.authenticate(user, pass);
        if (!res.ok) {
            Log.warn("Dang nhap that bai (" + user + "): " + res.message);
            Frames.write(out, Protocol.T_LOGIN_RESULT, new Frames.Writer()
                    .u8(0).i32(-1).i64(0).u16(server.udpPort()).str(user).str(res.message).bytes());
            return;
        }
        if (server.isOnline(res.name)) {
            Log.warn("Tu choi dang nhap trung ten: " + res.name);
            Frames.write(out, Protocol.T_LOGIN_RESULT, new Frames.Writer()
                    .u8(0).i32(-1).i64(0).u16(server.udpPort()).str(res.name)
                    .str("Ten nay dang duoc dang nhap o may khac").bytes());
            return;
        }
        session = new PlayerSession(res.playerId, res.name, out);
        server.addSession(session);
        Log.info("Nguoi choi " + res.name + " (id=" + session.id + ") dang nhap tu " + remote);
        Frames.write(out, Protocol.T_LOGIN_RESULT, new Frames.Writer()
                .u8(1)
                .i32(session.id)
                .i64(session.token)
                .u16(server.udpPort())
                .str(session.name)
                .str(res.message)
                .bytes());
        server.broadcastLobby();
    }

    private void sendLeaderboard() {
        List<PlayerDao.Row> rows = PlayerDao.leaderboard(10);
        Frames.Writer w = new Frames.Writer().u8(rows.size());
        for (PlayerDao.Row row : rows) {
            w.str(row.name).i32(row.wins).i32(row.matches).i32(row.totalScore);
        }
        session.send(Protocol.T_LEADERBOARD, w.bytes());
    }

    private void sendError(String message) {
        if (session != null) {
            session.send(Protocol.T_ERROR, new Frames.Writer().str(message).bytes());
            return;
        }
        try {
            Frames.write(out, Protocol.T_ERROR, new Frames.Writer().str(message).bytes());
        } catch (IOException e) {
            Log.warn("Khong gui duoc thong bao loi: " + e.getMessage());
        }
    }

    private void disconnect() {
        if (session != null) {
            server.removeSession(session);
            server.room().playerLeft(session);
            Log.info("Nguoi choi " + session.name + " roi phong cho");
            server.broadcastLobby();
            session = null;
        }
    }
}
