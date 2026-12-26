package com.cobbleascend.store;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The Charting Atlas's rows for a season: notes made once per player, what a meteor paid someone below the last level cap, and the torn Charters.
 * It only reads and writes: the rules and the transactions are {@link ProgressionStore}'s.
 */
final class AtlasSeasonTable {
    private final Connection db;

    AtlasSeasonTable(Connection db) { this.db = db; }

    void create() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_marks(
                        player_id TEXT NOT NULL,
                        mark TEXT NOT NULL,
                        PRIMARY KEY(player_id, mark)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS early_meteors(
                        operation_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        answer TEXT NOT NULL CHECK(answer IN ('EARLY', 'EARLY_FULL', 'TOO_SMALL'))) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS early_meteors_player ON early_meteors(player_id)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS torn_charters(
                        player_id TEXT NOT NULL,
                        number INTEGER NOT NULL,
                        contents TEXT NOT NULL,
                        caught INTEGER NOT NULL CHECK(caught >= 0),
                        finished INTEGER NOT NULL CHECK(finished IN (0, 1)),
                        PRIMARY KEY(player_id, number)) STRICT""");
        }
    }

    Set<String> marks(UUID player) throws SQLException {
        try (var statement = db.prepareStatement("SELECT mark FROM player_marks WHERE player_id = ?")) {
            statement.setString(1, player.toString());
            var out = new HashSet<String>();
            try (var rows = statement.executeQuery()) { while (rows.next()) out.add(rows.getString(1)); }
            return Set.copyOf(out);
        }
    }

    /** True when it is new. */
    boolean mark(UUID player, String mark) throws SQLException {
        try (var statement = db.prepareStatement("INSERT OR IGNORE INTO player_marks(player_id, mark) VALUES(?, ?)")) {
            statement.setString(1, player.toString());
            statement.setString(2, mark);
            return statement.executeUpdate() == 1;
        }
    }

    /** What this payment's first call answered, or null. */
    String early(UUID operation) throws SQLException {
        try (var statement = db.prepareStatement("SELECT answer FROM early_meteors WHERE operation_id = ?")) {
            statement.setString(1, operation.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getString(1) : null; }
        }
    }

    /** How many of a player's meteors had this answer; null counts all of them. */
    int early(UUID player, String answer) throws SQLException {
        try (var statement = db.prepareStatement("SELECT COUNT(*) FROM early_meteors WHERE player_id = ? AND (? IS NULL OR answer = ?)")) {
            statement.setString(1, player.toString());
            statement.setString(2, answer);
            statement.setString(3, answer);
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
        }
    }

    void early(UUID operation, UUID player, String answer) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO early_meteors(operation_id, player_id, answer) VALUES(?, ?, ?)")) {
            statement.setString(1, operation.toString());
            statement.setString(2, player.toString());
            statement.setString(3, answer);
            statement.executeUpdate();
        }
    }

    ProgressionStore.Torn torn(UUID player, int number) throws SQLException {
        try (var statement = db.prepareStatement("SELECT contents, caught, finished FROM torn_charters WHERE player_id = ? AND number = ?")) {
            statement.setString(1, player.toString());
            statement.setInt(2, number);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? new ProgressionStore.Torn(number, rows.getString(1), rows.getInt(2), rows.getInt(3) == 1) : null;
            }
        }
    }

    void torn(UUID player, ProgressionStore.Torn torn) throws SQLException {
        try (var statement = db.prepareStatement("""
                INSERT INTO torn_charters(player_id, number, contents, caught, finished) VALUES(?, ?, ?, ?, ?)
                ON CONFLICT(player_id, number) DO UPDATE SET caught = excluded.caught, finished = excluded.finished""")) {
            statement.setString(1, player.toString());
            statement.setInt(2, torn.number());
            statement.setString(3, torn.contents());
            statement.setInt(4, torn.caught());
            statement.setInt(5, torn.finished() ? 1 : 0);
            statement.executeUpdate();
        }
    }

    boolean forgetTorn(UUID player, int number) throws SQLException {
        try (var statement = db.prepareStatement("DELETE FROM torn_charters WHERE player_id = ? AND number = ?")) {
            statement.setString(1, player.toString());
            statement.setInt(2, number);
            return statement.executeUpdate() == 1;
        }
    }
}
