package bt05.server.db;

import bt05.common.Log;
import bt05.common.PasswordHash;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Ket noi MySQL (XAMPP/MariaDB) va tao bang neu chua co.
 *
 * <p>Cau hinh doc tu tep db.properties o thu muc lam viec (hoac thu muc cha).
 * Neu khong co tep, dung gia tri mac dinh: localhost:3306, root, khong mat khau.</p>
 */
public final class Database {

    private static String host = "localhost";
    private static String port = "3306";
    private static String dbName = "bt05_game";
    private static String user = "root";
    private static String password = "";

    private static boolean loaded;

    private Database() {
    }

    /** Doc db.properties (mot lan) va nap driver JDBC. */
    public static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        File f = findProperties();
        if (f != null) {
            try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                Properties p = new Properties();
                p.load(r);
                host = p.getProperty("db.host", host).trim();
                port = p.getProperty("db.port", port).trim();
                dbName = p.getProperty("db.name", dbName).trim();
                user = p.getProperty("db.user", user).trim();
                password = p.getProperty("db.password", password).trim();
                Log.info("Doc cau hinh MySQL tu " + f.getAbsolutePath());
            } catch (Exception e) {
                Log.error("Khong doc duoc db.properties: " + e.getMessage());
            }
        } else {
            Log.warn("Khong tim thay db.properties, dung cau hinh mac dinh " + host + ":" + port);
        }
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            Log.error("Thieu mysql-connector-j trong classpath (lib/mysql-connector-j-8.4.0.jar)");
        }
    }

    private static File findProperties() {
        File[] candidates = {
            new File("db.properties"),
            new File("../db.properties"),
            new File("../../db.properties")
        };
        for (File f : candidates) {
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    public static String serverUrl() {
        return "jdbc:mysql://" + host + ":" + port
                + "/?useUnicode=true&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false"
                + "&serverTimezone=Asia/Ho_Chi_Minh";
    }

    public static String url() {
        return "jdbc:mysql://" + host + ":" + port + "/" + dbName
                + "?useUnicode=true&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false"
                + "&serverTimezone=Asia/Ho_Chi_Minh";
    }

    /** Mo mot ket noi toi co so du lieu cua ung dung. */
    public static Connection getConnection() throws SQLException {
        load();
        return DriverManager.getConnection(url(), user, password);
    }

    /**
     * Tao database va cac bang neu chua co, sau do tao tai khoan demo.
     * Goi mot lan khi server khoi dong.
     */
    public static void init() {
        load();
        try (Connection c = DriverManager.getConnection(serverUrl(), user, password);
             Statement st = c.createStatement()) {
            st.executeUpdate("CREATE DATABASE IF NOT EXISTS " + dbName
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
            Log.info("Database " + dbName + " san sang");
        } catch (SQLException e) {
            Log.error("Khong ket noi duoc MySQL tai " + host + ":" + port + " - " + e.getMessage());
            Log.error("Hay bat MySQL trong XAMPP Control Panel va kiem tra db.properties");
            throw new IllegalStateException("Khong ket noi duoc MySQL", e);
        }
        try (Connection c = getConnection(); Statement st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS players ("
                    + "id INT AUTO_INCREMENT PRIMARY KEY,"
                    + "username VARCHAR(32) NOT NULL UNIQUE,"
                    + "password_hash VARCHAR(255) NOT NULL,"
                    + "wins INT NOT NULL DEFAULT 0,"
                    + "matches_played INT NOT NULL DEFAULT 0,"
                    + "total_score INT NOT NULL DEFAULT 0,"
                    + "created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS matches ("
                    + "id INT AUTO_INCREMENT PRIMARY KEY,"
                    + "started_at DATETIME NOT NULL,"
                    + "ended_at DATETIME NULL,"
                    + "duration_sec INT NULL,"
                    + "player_count INT NOT NULL DEFAULT 0,"
                    + "winner_player_id INT NULL,"
                    + "CONSTRAINT fk_matches_winner FOREIGN KEY (winner_player_id)"
                    + " REFERENCES players(id) ON DELETE SET NULL"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS match_scores ("
                    + "match_id INT NOT NULL,"
                    + "player_id INT NOT NULL,"
                    + "score INT NOT NULL DEFAULT 0,"
                    + "items_eaten INT NOT NULL DEFAULT 0,"
                    + "PRIMARY KEY (match_id, player_id),"
                    + "CONSTRAINT fk_ms_match FOREIGN KEY (match_id) REFERENCES matches(id) ON DELETE CASCADE,"
                    + "CONSTRAINT fk_ms_player FOREIGN KEY (player_id) REFERENCES players(id) ON DELETE CASCADE"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            Log.info("Da kiem tra/tao 3 bang: players, matches, match_scores");
        } catch (SQLException e) {
            throw new IllegalStateException("Khong tao duoc bang: " + e.getMessage(), e);
        }
        seedDemoAccounts();
    }

    /** Tao san 4 tai khoan demo (mat khau 123456) de tien trinh dien. */
    private static void seedDemoAccounts() {
        try (Connection c = getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM players")) {
            rs.next();
            if (rs.getInt(1) > 0) {
                return;
            }
            for (String name : new String[]{"player1", "player2", "player3", "player4"}) {
                try (java.sql.PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO players(username, password_hash) VALUES(?,?)")) {
                    ps.setString(1, name);
                    ps.setString(2, PasswordHash.hash("123456"));
                    ps.executeUpdate();
                }
            }
            Log.info("Da tao tai khoan demo: player1..player4 / mat khau 123456");
        } catch (SQLException e) {
            Log.warn("Khong tao duoc tai khoan demo: " + e.getMessage());
        }
    }
}
