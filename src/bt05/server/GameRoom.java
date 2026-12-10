package bt05.server;

import bt05.common.Frames;
import bt05.common.Log;
import bt05.common.Protocol;
import bt05.server.db.MatchDao;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Trung tam cua van choi: giu trang thai chinh xac (vi tri, diem, vat pham, choang),
 * gui trang thai qua UDP 20 lan/giay, cong bo diem va nguoi thang qua TCP,
 * luu ket qua vao MySQL.
 */
public final class GameRoom implements Runnable {

    private final GameServer server;
    private final Map<Integer, PlayerSession> players = new LinkedHashMap<>();
    private final List<Item> items = new ArrayList<>();
    private final Random random = new Random();

    private volatile boolean running;
    private volatile boolean paused;
    private long pausedAtMs;
    private int matchId = -1;
    private long endAtMs;
    private int stateSeq;
    private int nextItemId = 1;
    private int roundNumber;

    public GameRoom(GameServer server) {
        this.server = server;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isPaused() {
        return paused;
    }

    public int timeLeft() {
        long end = endAtMs;
        if (paused) {
            end += System.currentTimeMillis() - pausedAtMs;
        }
        int s = (int) Math.ceil((end - System.currentTimeMillis()) / 1000.0);
        return Math.max(0, s);
    }

    /** Kiem tra dieu kien bat dau: it nhat 2 nguoi, tat ca deu san sang. */
    public synchronized void checkStart() {
        if (running) {
            return;
        }
        List<PlayerSession> list = server.onlineSessions();
        if (list.size() < 2) {
            return;
        }
        for (PlayerSession p : list) {
            if (!p.ready) {
                return;
            }
        }
        startGame(list);
    }

    private void startGame(List<PlayerSession> list) {
        players.clear();
        items.clear();
        nextItemId = 1;
        paused = false;
        for (PlayerSession p : list) {
            players.put(p.id, p);
            p.resetRound();
            p.inGame = true;
            p.x = 1 + random.nextInt(Protocol.COLS - 2) + 0.5;
            p.y = 1 + random.nextInt(Protocol.ROWS - 2) + 0.5;
            p.udpEndpoint = null;
            p.lastUdpAt = 0;
        }
        for (int i = 0; i < Protocol.ITEM_COUNT; i++) {
            Item it = new Item(nextItemId++, 0, 0);
            placeRandomCell(it);
            items.add(it);
        }
        matchId = MatchDao.createMatch();
        roundNumber++;
        endAtMs = System.currentTimeMillis() + Protocol.GAME_SECONDS * 1000L;
        running = true;
        Log.info("Bat dau van #" + roundNumber + " (matches.id=" + matchId + "), "
                + players.size() + " nguoi choi, " + Protocol.GAME_SECONDS + " giay");

        byte[] payload = new Frames.Writer()
                .i32(matchId)
                .u16(Protocol.COLS)
                .u16(Protocol.ROWS)
                .u16(Protocol.GAME_SECONDS)
                .u8(Protocol.ITEM_COUNT)
                .bytes();
        server.broadcast(Protocol.T_GAME_START, payload);
        server.broadcastLobby();
    }

    /** Dat vat pham vao mot o trong chua co vat pham khac. */
    private void placeRandomCell(Item it) {
        for (int attempt = 0; attempt < 2000; attempt++) {
            int cx = random.nextInt(Protocol.COLS);
            int cy = random.nextInt(Protocol.ROWS);
            boolean used = false;
            for (Item other : items) {
                if (other != it && other.cx == cx && other.cy == cy) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                it.cx = cx;
                it.cy = cy;
                return;
            }
        }
        it.cx = random.nextInt(Protocol.COLS);
        it.cy = random.nextInt(Protocol.ROWS);
    }

    /**
     * Vong lap 20 Hz (chu ky 50 ms). Dung moc thoi gian tuyen tinh de giu dung nhip,
     * khong bi troi do thoi gian xu ly (Thread.sleep mot minh se cham hon 20 Hz).
     * Khi tam dung van gui trang thai nhung khong tru gio va khong ket thuc van.
     */
    @Override
    public void run() {
        final long period = 1_000_000_000L / Protocol.POSITION_PER_SECOND;   // 50 ms
        long nextTick = System.nanoTime();
        long nextScore = 0;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                long now = System.currentTimeMillis();
                if (running) {
                    if (!paused && now >= endAtMs) {
                        endGame();
                    } else {
                        sendStateAll();
                        if (!paused && now >= nextScore) {
                            broadcastScores();
                            nextScore = now + 500;
                        }
                    }
                }
                nextTick += period;
                long sleepNanos = nextTick - System.nanoTime();
                if (sleepNanos > 0) {
                    Thread.sleep(sleepNanos / 1_000_000L, (int) (sleepNanos % 1_000_000L));
                } else {
                    nextTick = System.nanoTime();   // tre qua mot chu ky thi bo qua, khong don
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                Log.error("Loi trong vong lap game: " + e);
            }
        }
    }

    /** Tam dung hoac tiep tuc ca van (moi nguoi dung cung mot luc). */
    public synchronized void setPaused(boolean value, String by) {
        if (!running || paused == value) {
            return;
        }
        paused = value;
        if (value) {
            pausedAtMs = System.currentTimeMillis();
        } else {
            endAtMs += System.currentTimeMillis() - pausedAtMs;
        }
        Log.info((value ? "Tam dung" : "Tiep tuc") + " van #" + roundNumber + " boi " + by
                + ", con " + timeLeft() + " giay");
        server.broadcast(Protocol.T_PAUSE, new Frames.Writer().u8(value ? 1 : 0).bytes());
        server.broadcast(Protocol.T_CHAT, new Frames.Writer()
                .str("*").str(by + (value ? " đã tạm dừng ván" : " đã cho ván tiếp tục")).bytes());
        server.broadcastLobby();
    }

    /** Gui cung mot goi trang thai toi endpoint public cua tung nguoi choi. */
    private void sendStateAll() {
        byte[] data;
        List<PlayerSession> snapshot;
        int seq;
        int left;
        synchronized (this) {
            snapshot = new ArrayList<>(players.values());
            seq = ++stateSeq;
            left = timeLeft();
            data = buildState(seq, left, snapshot);
        }
        for (PlayerSession p : snapshot) {
            InetSocketAddress ep = p.udpEndpoint;
            if (ep == null) {
                continue;
            }
            try {
                server.udpSocket().send(new DatagramPacket(data, data.length, ep));
            } catch (IOException e) {
                Log.warn("Khong gui duoc goi trang thai toi " + p.name + ": " + e.getMessage());
            }
        }
    }

    /** Dinh dang goi UDP U_STATE (xem README, muc 6.3 va 6.4). */
    private byte[] buildState(int seq, int left, List<PlayerSession> snapshot) {
        ByteBuffer bb = ByteBuffer.allocate(16 + snapshot.size() * 17 + items.size() * 6 + 8);
        bb.put(Protocol.MAGIC);
        bb.put(Protocol.U_STATE);
        bb.putInt(seq);
        bb.putShort((short) left);
        bb.put((byte) snapshot.size());
        for (PlayerSession p : snapshot) {
            bb.putInt(p.id);
            bb.putFloat((float) p.x);
            bb.putFloat((float) p.y);
            bb.putInt(p.score);
            bb.put((byte) (p.isStunned() ? 1 : 0));
        }
        bb.put((byte) items.size());
        for (Item it : items) {
            bb.putShort((short) it.id);
            bb.putShort((short) it.cx);
            bb.putShort((short) it.cy);
        }
        return Arrays.copyOf(bb.array(), bb.position());
    }

    /**
     * Ap dung vi tri nhan qua UDP. Goi den muon (so thu tu khong tang) bi bo qua.
     * Server quyet dinh an vat pham va cong diem. Dang bi choang thi khong di chuyen.
     */
    public synchronized void applyPosition(PlayerSession p, double x, double y, int seq) {
        if (!running || paused || !players.containsKey(p.id)) {
            return;
        }
        if (seq <= p.lastSeq) {
            server.countUdpLate();
            return;
        }
        p.lastSeq = seq;
        if (p.isStunned()) {
            return;                       // bi choang: giu nguyen vi tri 1 giay
        }
        p.x = Protocol.clamp(x, 0.5, Protocol.COLS - 0.5);
        p.y = Protocol.clamp(y, 0.5, Protocol.ROWS - 0.5);
        for (Item it : items) {
            if (Math.abs(p.x - (it.cx + 0.5)) < 0.55 && Math.abs(p.y - (it.cy + 0.5)) < 0.55) {
                p.score += Protocol.SCORE_PER_ITEM;
                p.items++;
                placeRandomCell(it);
                break;
            }
        }
    }

    /**
     * Tan cong: danh nguoi gan nhat trong tam 3 o, nan nhan choang 1 giay.
     * Moi nguoi chi danh duoc 1 lan/giay va khong danh duoc khi dang bi choang.
     */
    public synchronized void applyAttack(PlayerSession p) {
        if (!running || paused || !players.containsKey(p.id) || p.isStunned()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - p.lastAttackAt < Protocol.ATTACK_COOLDOWN_MS) {
            return;
        }
        p.lastAttackAt = now;
        PlayerSession target = null;
        double best = Double.MAX_VALUE;
        for (PlayerSession other : players.values()) {
            if (other.id == p.id || other.isStunned()) {
                continue;
            }
            double d = Math.hypot(other.x - p.x, other.y - p.y);
            if (d <= Protocol.ATTACK_RANGE && d < best) {
                best = d;
                target = other;
            }
        }
        if (target == null) {
            return;
        }
        target.stunnedUntil = now + Protocol.STUN_MS;
        Log.info("Tan cong: " + p.name + " danh " + target.name + " (cach " + String.format("%.1f", best)
                + " o), choang 1 giay");
    }

    /** Cong bo bang diem chinh xac qua TCP (2 lan/giay). */
    private void broadcastScores() {
        List<PlayerSession> snapshot;
        synchronized (this) {
            snapshot = new ArrayList<>(players.values());
        }
        Frames.Writer w = new Frames.Writer().u8(snapshot.size());
        for (PlayerSession p : snapshot) {
            w.i32(p.id).i32(p.score).i32(p.items);
        }
        server.broadcast(Protocol.T_SCORE, w.bytes());
    }

    /** Thoat van giua chung: ra khoi bang diem, ve phong cho. */
    public synchronized void leaveGame(PlayerSession p) {
        p.ready = false;
        p.inGame = false;
        p.resetRound();
        if (running && players.remove(p.id) != null) {
            Log.info(p.name + " thoat van #" + roundNumber + ", con " + players.size() + " nguoi");
            if (players.isEmpty()) {
                endGame();
            }
        }
        server.broadcastLobby();
    }

    /** Ket thuc van: luu MySQL, cong bo nguoi thang qua TCP, dua moi nguoi ve phong cho. */
    private synchronized void endGame() {
        if (!running) {
            return;
        }
        running = false;
        paused = false;
        List<PlayerSession> list = new ArrayList<>(players.values());
        // Xep hang: diem giam dan, hoa diem thi nhieu vat pham hon thang, van hoa thi id nho hon.
        list.sort((a, b) -> {
            int c = Integer.compare(b.score, a.score);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(b.items, a.items);
            return c != 0 ? c : Integer.compare(a.id, b.id);
        });
        PlayerSession winner = list.isEmpty() ? null : list.get(0);

        List<MatchDao.Result> results = new ArrayList<>();
        for (PlayerSession p : list) {
            p.inGame = false;
            results.add(new MatchDao.Result(p.id, p.score, p.items));
        }
        if (matchId > 0 && !results.isEmpty()) {
            MatchDao.finishMatch(matchId, Protocol.GAME_SECONDS, winner == null ? null : winner.id, results);
        }

        Frames.Writer w = new Frames.Writer()
                .i32(winner == null ? -1 : winner.id)
                .str(winner == null ? "" : winner.name)
                .u8(list.size());
        for (PlayerSession p : list) {
            w.i32(p.id).str(p.name).i32(p.score).i32(p.items);
        }
        server.broadcast(Protocol.T_GAME_END, w.bytes());
        Log.info("Ket thuc van #" + roundNumber + ": nguoi thang la "
                + (winner == null ? "(khong co)" : winner.name + " voi " + winner.score + " diem, "
                + winner.items + " vat pham"));

        players.clear();
        items.clear();
        matchId = -1;
        for (PlayerSession p : server.onlineSessions()) {
            p.ready = false;
            p.resetRound();
        }
        server.broadcastLobby();
    }

    /** Xu ly khi mot nguoi choi thoat (dong ket noi TCP). */
    public synchronized void playerLeft(PlayerSession p) {
        p.ready = false;
        p.inGame = false;
        if (players.remove(p.id) != null && players.isEmpty() && running) {
            endGame();
        }
    }
}
