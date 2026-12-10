package bt05.server;

import bt05.common.Frames;
import bt05.common.Log;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;

/**
 * Mot nguoi choi da dang nhap qua TCP.
 * Doi tuong nay dung chung cho ca kenh TCP (chat, diem) va kenh UDP (vi tri).
 */
public final class PlayerSession {

    private static final SecureRandom RANDOM = new SecureRandom();

    public final int id;
    public final String name;
    /** Khoa phien: client phai gui kem trong moi goi UDP. */
    public final long token;

    private final DataOutputStream out;

    public volatile boolean ready;
    public volatile boolean online = true;
    public volatile boolean inGame;

    public volatile double x;
    public volatile double y;
    public volatile int score;
    public volatile int items;

    /** So thu tu goi vi tri lon nhat da xu ly (de bo goi den muon). */
    public volatile int lastSeq = -1;

    /** Thoi diem het choang (ms) va thoi diem danh gan nhat (ms). */
    public volatile long stunnedUntil;
    public volatile long lastAttackAt;

    /** Endpoint public ma server nhin thay trong DatagramPacket (khong dung dia chi client tu khai). */
    public volatile InetSocketAddress udpEndpoint;
    public volatile long lastUdpAt;

    public PlayerSession(int id, String name, DataOutputStream out) {
        this.id = id;
        this.name = name;
        this.out = out;
        this.token = RANDOM.nextLong() & Long.MAX_VALUE;
    }

    /** Gui mot khung TCP cho nguoi choi nay. */
    public void send(byte type, byte[] payload) {
        try {
            Frames.write(out, type, payload);
        } catch (IOException e) {
            Log.warn("Khong gui duoc goi TCP toi " + name + ": " + e.getMessage());
            online = false;
        }
    }

    public void resetRound() {
        score = 0;
        items = 0;
        lastSeq = -1;
        stunnedUntil = 0;
        lastAttackAt = 0;
        inGame = false;
    }

    /** Dang bi choang vi bi nguoi khac tan cong. */
    public boolean isStunned() {
        return stunnedUntil > System.currentTimeMillis();
    }
}
