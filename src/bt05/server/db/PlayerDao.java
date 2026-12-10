package bt05.server.db;

import bt05.common.Log;
import bt05.common.PasswordHash;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Truy van bang players (dang nhap, dang ky, bang xep hang). */
public final class PlayerDao {

    /** Mot dong cua bang xep hang. */
    public static final class Row {
        public final String name;
        public final int wins;
        public final int matches;
        public final int totalScore;

        public Row(String name, int wins, int matches, int totalScore) {
            this.name = name;
            this.wins = wins;
            this.matches = matches;
            this.totalScore = totalScore;
        }
    }

    /** Ket qua dang nhap / dang ky. */
    public static final class AuthResult {
        public final boolean ok;
        public final int playerId;
        public final String name;
        public final String message;

        AuthResult(boolean ok, int playerId, String name, String message) {
            this.ok = ok;
            this.playerId = playerId;
            this.name = name;
            this.message = message;
        }
    }

    private PlayerDao() {
    }

    /** Kiem tra ten dang nhap va mat khau. */
    public static AuthResult authenticate(String username, String password) {
        String sql = "SELECT id, username, password_hash FROM players WHERE username = ?";
        try (Connection c = Database.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return new AuthResult(false, -1, username, "Tai khoan khong ton tai");
                }
                String hash = rs.getString("password_hash");
                if (!PasswordHash.verify(password, hash)) {
                    return new AuthResult(false, -1, username, "Sai mat khau");
                }
                return new AuthResult(true, rs.getInt("id"), rs.getString("username"), "Dang nhap thanh cong");
            }
        } catch (SQLException e) {
            Log.error("Loi truy van dang nhap: " + e.getMessage());
            return new AuthResult(false, -1, username, "Loi co so du lieu");
        }
    }

    /** Tao tai khoan moi. */
    public static AuthResult register(String username, String password) {
        if (username == null || username.length() < 3 || username.length() > 32) {
            return new AuthResult(false, -1, username, "Ten dang nhap phai 3-32 ky tu");
        }
        if (!username.matches("[A-Za-z0-9_.-]+")) {
            return new AuthResult(false, -1, username, "Ten dang nhap chi gom chu, so, _ . -");
        }
        if (password == null || password.length() < 4) {
            return new AuthResult(false, -1, username, "Mat khau phai it nhat 4 ky tu");
        }
        String sql = "INSERT INTO players(username, password_hash) VALUES(?,?)";
        try (Connection c = Database.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, PasswordHash.hash(password));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                int id = keys.next() ? keys.getInt(1) : -1;
                Log.info("Dang ky tai khoan moi: " + username + " (id=" + id + ")");
                return new AuthResult(true, id, username, "Dang ky thanh cong");
            }
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                return new AuthResult(false, -1, username, "Ten dang nhap da ton tai");
            }
            Log.error("Loi dang ky: " + e.getMessage());
            return new AuthResult(false, -1, username, "Loi co so du lieu");
        }
    }

    /** Top nguoi choi theo so tran thang (MySQL). */
    public static List<Row> leaderboard(int limit) {
        List<Row> rows = new ArrayList<>();
        String sql = "SELECT username, wins, matches_played, total_score FROM players "
                + "ORDER BY wins DESC, total_score DESC LIMIT ?";
        try (Connection c = Database.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Row(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)));
                }
            }
        } catch (SQLException e) {
            Log.error("Loi doc bang xep hang: " + e.getMessage());
        }
        return rows;
    }
}
