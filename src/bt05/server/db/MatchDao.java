package bt05.server.db;

import bt05.common.Log;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;

/** Ghi van choi va diem cuoi cung vao MySQL (bang matches, match_scores, players). */
public final class MatchDao {

    /** Ket qua cua mot nguoi choi trong van. */
    public static final class Result {
        public final int playerId;
        public final int score;
        public final int items;

        public Result(int playerId, int score, int items) {
            this.playerId = playerId;
            this.score = score;
            this.items = items;
        }
    }

    private MatchDao() {
    }

    /** Tao dong trong bang matches, tra ve id van choi. */
    public static int createMatch() {
        String sql = "INSERT INTO matches(started_at) VALUES(NOW())";
        try (Connection c = Database.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            try (java.sql.ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        } catch (SQLException e) {
            Log.error("Loi tao van choi: " + e.getMessage());
        }
        return -1;
    }

    /**
     * Ket thuc van: ghi diem tung nguoi, cap nhat nguoi thang va thong ke tich luy.
     */
    public static void finishMatch(int matchId, int durationSec, Integer winnerId, List<Result> results) {
        try (Connection c = Database.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE matches SET ended_at = NOW(), duration_sec = ?, player_count = ?, "
                    + "winner_player_id = ? WHERE id = ?")) {
                ps.setInt(1, durationSec);
                ps.setInt(2, results.size());
                if (winnerId == null) {
                    ps.setNull(3, Types.INTEGER);
                } else {
                    ps.setInt(3, winnerId);
                }
                ps.setInt(4, matchId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO match_scores(match_id, player_id, score, items_eaten) VALUES(?,?,?,?) "
                    + "ON DUPLICATE KEY UPDATE score = VALUES(score), items_eaten = VALUES(items_eaten)")) {
                for (Result r : results) {
                    ps.setInt(1, matchId);
                    ps.setInt(2, r.playerId);
                    ps.setInt(3, r.score);
                    ps.setInt(4, r.items);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE players SET matches_played = matches_played + 1, total_score = total_score + ?, "
                    + "wins = wins + ? WHERE id = ?")) {
                for (Result r : results) {
                    ps.setInt(1, r.score);
                    ps.setInt(2, (winnerId != null && winnerId == r.playerId) ? 1 : 0);
                    ps.setInt(3, r.playerId);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            c.commit();
            Log.info("Da luu van #" + matchId + " vao MySQL: " + results.size() + " nguoi choi");
        } catch (SQLException e) {
            Log.error("Loi luu van choi #" + matchId + ": " + e.getMessage());
        }
    }
}
