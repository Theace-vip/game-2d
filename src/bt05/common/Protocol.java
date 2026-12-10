package bt05.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Hang so va ham dung chung cho giao thuc ung dung cua nhom 05.
 *
 * <p>Dinh danh goi tin: 4 byte "G051" = 'G' + ma nhom "05" + phien ban "1".
 * Moi goi tin TCP va UDP deu bat dau bang 4 byte nay.</p>
 */
public final class Protocol {

    /** 4 byte dinh danh: G + 05 + phien ban 1. */
    public static final byte[] MAGIC = {'G', '0', '5', '1'};
    public static final String MAGIC_STR = new String(MAGIC, StandardCharsets.US_ASCII);

    /** Tham so rieng cua nhom: TCP = 6000 + 10 * 5, UDP = TCP + 1. */
    public static final int TCP_PORT = 6050;
    public static final int UDP_PORT = 6051;

    public static final int GROUP_CODE = 5;
    public static final int VERSION = 1;

    /** Loai goi tin TCP. */
    public static final byte T_LOGIN = 0x01;          // C -> S: ten, mat khau, che do (0 dang nhap, 1 dang ky)
    public static final byte T_LOGIN_RESULT = 0x02;   // S -> C: ket qua dang nhap
    public static final byte T_LOBBY = 0x03;          // S -> C: danh sach nguoi choi va trang thai san sang
    public static final byte T_READY = 0x04;          // C -> S: doi trang thai san sang
    public static final byte T_CHAT = 0x05;           // hai chieu: chat phong cho
    public static final byte T_GAME_START = 0x06;     // S -> C: bat dau van choi
    public static final byte T_SCORE = 0x07;          // S -> C: bang diem chinh xac
    public static final byte T_GAME_END = 0x08;       // S -> C: ket thuc van, cong bo nguoi thang
    public static final byte T_ERROR = 0x09;          // S -> C: thong bao loi
    public static final byte T_LEADERBOARD_REQ = 0x0A;// C -> S: xin bang xep hang tu MySQL
    public static final byte T_LEADERBOARD = 0x0B;    // S -> C: bang xep hang
    public static final byte T_PAUSE = 0x0C;          // hai chieu: C -> S xin tam dung/tiep tuc (u8), S -> C bao ca van dung (u8)
    public static final byte T_LEAVE = 0x0D;          // C -> S: thoat van, ve phong cho

    /** Loai goi tin UDP. */
    public static final byte U_POSITION = 0x11;       // C -> S: vi tri, so thu tu
    public static final byte U_PING = 0x12;           // C -> S: do RTT
    public static final byte U_ATTACK = 0x13;         // C -> S: tan cong nguoi gan nhat
    public static final byte U_STATE = 0x21;          // S -> C: trang thai van choi
    public static final byte U_PING_ACK = 0x22;       // S -> C: tra loi ping

    /** Kich thuoc toi da mot goi UDP (an toan voi MTU). */
    public static final int MAX_UDP = 1200;

    /** Tham so ban do luoi 2D. */
    public static final int COLS = 30;
    public static final int ROWS = 20;
    public static final int CELL = 24;
    /** Moi van 2 phut 30 giay. */
    public static final int GAME_SECONDS = 150;
    public static final int ITEM_COUNT = 12;
    public static final int SCORE_PER_ITEM = 10;
    /** Tan cong: tam voi 3 o, nan nhan choang 1 giay, giua 2 lan danh cach nhau 1 giay. */
    public static final double ATTACK_RANGE = 3.0;
    public static final int STUN_MS = 1000;
    public static final int ATTACK_COOLDOWN_MS = 1000;
    /** Toc do di chuyen tinh theo o/giay. */
    public static final double MOVE_SPEED = 6.0;
    /** So lan gui vi tri moi giay (yeu cau cua de). */
    public static final int POSITION_PER_SECOND = 20;

    private Protocol() {
    }

    /** True neu 4 byte dau tien la dinh danh cua nhom. */
    public static boolean isMagic(byte[] data, int length) {
        return length >= 4 && Arrays.equals(Arrays.copyOfRange(data, 0, 4), MAGIC);
    }

    /** Ghi chuoi UTF-8 kem do dai 2 byte. */
    public static void writeStr(DataOutputStream out, String s) throws IOException {
        byte[] b = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
        out.writeShort(b.length);
        out.write(b);
    }

    /** Doc chuoi UTF-8 kem do dai 2 byte. */
    public static String readStr(DataInputStream in) throws IOException {
        int len = in.readUnsignedShort();
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Gioi han gia tri trong khoang [lo, hi]. */
    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
