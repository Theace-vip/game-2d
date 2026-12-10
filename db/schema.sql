-- ---------------------------------------------------------------------------
-- BT05 - nhom 05 - Game 2D tren luoi
-- Cau truc co so du lieu MySQL. Server tu tao cac bang nay khi khoi dong,
-- tep nay de nhom nhap tay hoac doi chieu.
--   mysql -u root -p < db/schema.sql
-- ---------------------------------------------------------------------------

CREATE DATABASE IF NOT EXISTS bt05_game
    CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE bt05_game;

-- Tai khoan dang nhap. Mat khau bam PBKDF2-HMAC-SHA256 (muoi rieng tung tai khoan).
CREATE TABLE IF NOT EXISTS players (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    username       VARCHAR(32)  NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    wins           INT NOT NULL DEFAULT 0,
    matches_played INT NOT NULL DEFAULT 0,
    total_score    INT NOT NULL DEFAULT 0,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Moi van choi la mot dong.
CREATE TABLE IF NOT EXISTS matches (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    started_at       DATETIME NOT NULL,
    ended_at         DATETIME NULL,
    duration_sec     INT NULL,
    player_count     INT NOT NULL DEFAULT 0,
    winner_player_id INT NULL,
    CONSTRAINT fk_matches_winner FOREIGN KEY (winner_player_id)
        REFERENCES players(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Diem cuoi van cua tung nguoi choi (khoa chinh gom match_id + player_id).
CREATE TABLE IF NOT EXISTS match_scores (
    match_id    INT NOT NULL,
    player_id   INT NOT NULL,
    score       INT NOT NULL DEFAULT 0,
    items_eaten INT NOT NULL DEFAULT 0,
    PRIMARY KEY (match_id, player_id),
    CONSTRAINT fk_ms_match FOREIGN KEY (match_id) REFERENCES matches(id) ON DELETE CASCADE,
    CONSTRAINT fk_ms_player FOREIGN KEY (player_id) REFERENCES players(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Tai khoan demo duoc server tao tu dong khi bang players con rong
-- (player1..player4, mat khau 123456, bam bang PBKDF2 trong ma Java).
