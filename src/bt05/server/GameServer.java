package bt05.server;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import bt05.server.db.Database;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * May chu cua BT05: mo cong TCP 6050 (dang nhap, phong cho, chat, diem)
 * va cong UDP 6051 (vi tri 20 lan/giay).
 *
 * <pre>
 * Chay:  java -cp build/classes:lib/mysql-connector-j-8.4.0.jar bt05.server.GameServer
 * Hoac:  java -jar dist/BT05-Nhom05.jar server
 * </pre>
 */
public final class GameServer {

    private final int tcpPort;
    private final int udpPort;

    private final Map<Integer, PlayerSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, PlayerSession> byName = new ConcurrentHashMap<>();
    private final GameRoom room = new GameRoom(this);

    private DatagramSocket udpSocket;

    private final AtomicLong udpReceived = new AtomicLong();
    private final AtomicLong udpBadMagic = new AtomicLong();
    private final AtomicLong udpLate = new AtomicLong();
    private final AtomicLong udpUnauth = new AtomicLong();
    private final AtomicLong tcpBadFrame = new AtomicLong();
    private final AtomicLong unauthLog = new AtomicLong();

    public GameServer(int tcpPort, int udpPort) {
        this.tcpPort = tcpPort;
        this.udpPort = udpPort;
    }

    public static void main(String[] args) {
        int tcp = Protocol.TCP_PORT;
        int udp = Protocol.UDP_PORT;
        try {
            for (String a : args) {
                if (a.startsWith("--tcp=")) {
                    tcp = Integer.parseInt(a.substring(6));
                } else if (a.startsWith("--udp=")) {
                    udp = Integer.parseInt(a.substring(6));
                }
            }
        } catch (NumberFormatException e) {
            System.err.println("Tham so khong hop le, dung mac dinh " + tcp + "/" + udp);
        }
        new GameServer(tcp, udp).start();
    }

    /** Khoi dong server: MySQL, UDP, vong lap game, TCP. */
    public void start() {
        Log.init("server");
        Log.info("NHOM 05 - BT05 game 2D tren luoi. TCP=" + tcpPort + " UDP=" + udpPort
                + " dinh danh=" + Protocol.MAGIC_STR);
        Database.init();

        try {
            udpSocket = new DatagramSocket(udpPort);
        } catch (SocketException e) {
            Log.error("Khong mo duoc cong UDP " + udpPort + ": " + e.getMessage());
            return;
        }
        new Thread(new UdpService(this, udpSocket), "udp-listener").start();

        Thread gameLoop = new Thread(room, "game-loop");
        gameLoop.setDaemon(true);
        gameLoop.start();

        Thread stats = new Thread(this::statsLoop, "stats");
        stats.setDaemon(true);
        stats.start();

        try (ServerSocket serverSocket = new ServerSocket()) {
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(tcpPort));
            Log.info("TCP dang nghe cong " + tcpPort + " - san sang cho client ket noi");
            while (true) {
                Socket s = serverSocket.accept();
                new Thread(new ClientHandler(this, s), "tcp-client").start();
            }
        } catch (IOException e) {
            Log.error("Loi cong TCP " + tcpPort + ": " + e.getMessage());
        }
    }

    /** In so lieu dem moi 5 giay (dung cho bao cao). */
    private void statsLoop() {
        while (true) {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
            List<PlayerSession> list = onlineSessions();
            StringBuilder sb = new StringBuilder();
            for (PlayerSession p : list) {
                sb.append(p.name).append(p.udpEndpoint == null ? "(chua co UDP) " : ("@" + p.udpEndpoint + " "));
            }
            Log.info("Thong ke: UDP nhan=" + udpReceived.get()
                    + " sai dinh danh=" + udpBadMagic.get()
                    + " den muon=" + udpLate.get()
                    + " khong xac thuc=" + udpUnauth.get()
                    + " TCP sai khung=" + tcpBadFrame.get()
                    + " | online=" + list.size()
                    + " | van choi=" + (room.isRunning() ? "dang chay (" + room.timeLeft() + "s)" : "chua bat dau")
                    + " | " + sb);
        }
    }

    // ------------------------------------------------------------------
    // Truy cap trang thai dung chung cho ClientHandler / UdpService / GameRoom
    // ------------------------------------------------------------------

    public GameRoom room() {
        return room;
    }

    public int udpPort() {
        return udpPort;
    }

    public int tcpPort() {
        return tcpPort;
    }

    public DatagramSocket udpSocket() {
        return udpSocket;
    }

    public PlayerSession session(int id) {
        return sessions.get(id);
    }

    public boolean isOnline(String name) {
        return byName.containsKey(name);
    }

    public void addSession(PlayerSession p) {
        sessions.put(p.id, p);
        byName.put(p.name, p);
    }

    public void removeSession(PlayerSession p) {
        sessions.remove(p.id);
        byName.remove(p.name, p);
        p.online = false;
    }

    /** Danh sach nguoi choi dang ket noi (dung cho phong cho). */
    public List<PlayerSession> onlineSessions() {
        List<PlayerSession> list = new ArrayList<>();
        for (PlayerSession p : sessions.values()) {
            if (p.online) {
                list.add(p);
            }
        }
        list.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return list;
    }

    /** Gui mot goi TCP toi tat ca nguoi choi. */
    public void broadcast(byte type, byte[] payload) {
        for (PlayerSession p : onlineSessions()) {
            p.send(type, payload);
        }
    }

    /** Gui danh sach phong cho moi nguoi. */
    public void broadcastLobby() {
        List<PlayerSession> list = onlineSessions();
        Frames.Writer w = new Frames.Writer().u8(list.size());
        for (PlayerSession p : list) {
            w.i32(p.id).str(p.name).u8(p.ready ? 1 : 0);
        }
        w.u8(room.isRunning() ? 1 : 0).u16(room.isRunning() ? room.timeLeft() : 0);
        broadcast(Protocol.T_LOBBY, w.bytes());
    }

    public void countUdpReceived() {
        udpReceived.incrementAndGet();
    }

    public void countUdpBadMagic() {
        udpBadMagic.incrementAndGet();
    }

    public void countUdpLate() {
        udpLate.incrementAndGet();
    }

    public void countUdpUnauth() {
        udpUnauth.incrementAndGet();
    }

    public void countTcpBadFrame() {
        tcpBadFrame.incrementAndGet();
    }

    public boolean shouldLogUnauth() {
        return unauthLog.incrementAndGet() % 200 == 1;
    }
}
