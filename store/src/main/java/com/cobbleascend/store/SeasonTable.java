package com.cobbleascend.store;

import com.cobbleascend.store.SeasonView.ChapterRow;
import com.cobbleascend.store.SeasonView.Gift;
import com.cobbleascend.store.SeasonView.LampRow;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The rows of a season. It only reads and writes: the counting is {@link SeasonLedger}'s and the transactions are {@link ProgressionStore}'s. */
final class SeasonTable {
    private final Connection db;

    SeasonTable(Connection db) { this.db = db; }

    /** Extra tables, made when missing with no schema version bump: an older build still opens the store and never reads them. */
    void create() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_counts(
                        player_id TEXT NOT NULL,
                        challenge TEXT NOT NULL,
                        count INTEGER NOT NULL CHECK(count >= 0),
                        PRIMARY KEY(player_id, challenge)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_marks(
                        player_id TEXT NOT NULL,
                        challenge TEXT NOT NULL,
                        mark TEXT NOT NULL,
                        PRIMARY KEY(player_id, challenge, mark)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_done(
                        player_id TEXT NOT NULL,
                        challenge TEXT NOT NULL,
                        done_at INTEGER NOT NULL,
                        PRIMARY KEY(player_id, challenge)) STRICT""");
            // One row for each source of a day; the day's sum never passes the day's limit.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_light(
                        player_id TEXT NOT NULL,
                        day INTEGER NOT NULL,
                        source TEXT NOT NULL,
                        given INTEGER NOT NULL CHECK(given >= 0),
                        PRIMARY KEY(player_id, day, source)) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS season_light_days ON season_light(day)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_lamps(
                        lamp INTEGER PRIMARY KEY,
                        goal INTEGER NOT NULL CHECK(goal >= 0),
                        basis INTEGER NOT NULL,
                        set_at INTEGER,
                        lit_at INTEGER) STRICT""");
            statement.execute("CREATE TABLE IF NOT EXISTS season_state(name TEXT PRIMARY KEY, value TEXT NOT NULL) STRICT");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_gifts(
                        player_id TEXT NOT NULL,
                        gift TEXT NOT NULL,
                        item TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK(amount >= 0),
                        earned_at INTEGER NOT NULL,
                        claimed_at INTEGER,
                        handed_at INTEGER,
                        PRIMARY KEY(player_id, gift)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_chapters(
                        player_id TEXT NOT NULL,
                        chapter TEXT NOT NULL,
                        count INTEGER NOT NULL CHECK(count >= 0),
                        opened_at INTEGER NOT NULL,
                        done_at INTEGER,
                        paid_at INTEGER,
                        PRIMARY KEY(player_id, chapter)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_players(
                        player_id TEXT PRIMARY KEY,
                        joined_week INTEGER NOT NULL,
                        chapter TEXT NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS season_choices(
                        player_id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        value TEXT NOT NULL,
                        PRIMARY KEY(player_id, name)) STRICT""");
        }
    }

    // --- counts ---------------------------------------------------------------------------------------

    int count(UUID player, String challenge) throws SQLException {
        return (int) number("SELECT count FROM season_counts WHERE player_id = ? AND challenge = ?", player, challenge);
    }

    void saveCount(UUID player, String challenge, int count) throws SQLException {
        update("INSERT OR REPLACE INTO season_counts(player_id, challenge, count) VALUES(?, ?, ?)", player, challenge, count);
    }

    Map<String, Integer> counts(UUID player) throws SQLException {
        var out = new LinkedHashMap<String, Integer>();
        try (var statement = with("SELECT challenge, count FROM season_counts WHERE player_id = ?", player); var rows = statement.executeQuery()) {
            while (rows.next()) out.put(rows.getString(1), rows.getInt(2));
        }
        return out;
    }

    /** False when this mark was there already. */
    boolean mark(UUID player, String target, String mark) throws SQLException {
        return update("INSERT OR IGNORE INTO season_marks(player_id, challenge, mark) VALUES(?, ?, ?)", player, target, mark) == 1;
    }

    Set<String> marks(UUID player, String target) throws SQLException {
        return new LinkedHashSet<>(texts("SELECT mark FROM season_marks WHERE player_id = ? AND challenge = ? ORDER BY mark", player, target));
    }

    /** Everybody with this mark. */
    List<UUID> marked(String target, String mark) throws SQLException {
        return texts("SELECT player_id FROM season_marks WHERE challenge = ? AND mark = ? ORDER BY player_id", target, mark).stream().map(UUID::fromString).toList();
    }

    boolean done(UUID player, String challenge) throws SQLException {
        return number("SELECT COUNT(*) FROM season_done WHERE player_id = ? AND challenge = ?", player, challenge) > 0;
    }

    /** Notes a finished challenge and returns how many this player has finished now. */
    int finish(UUID player, String challenge, long now) throws SQLException {
        update("INSERT INTO season_done(player_id, challenge, done_at) VALUES(?, ?, ?)", player, challenge, now);
        return (int) number("SELECT COUNT(*) FROM season_done WHERE player_id = ?", player);
    }

    Set<String> finished(UUID player) throws SQLException {
        return new LinkedHashSet<>(texts("SELECT challenge FROM season_done WHERE player_id = ? ORDER BY done_at", player));
    }

    // --- Starlight ------------------------------------------------------------------------------------

    int light(UUID player, int day, String source) throws SQLException {
        return (int) number("SELECT given FROM season_light WHERE player_id = ? AND day = ? AND source = ?", player, day, source);
    }

    int light(UUID player, int day) throws SQLException {
        return (int) number("SELECT COALESCE(SUM(given), 0) FROM season_light WHERE player_id = ? AND day = ?", player, day);
    }

    long light(UUID player) throws SQLException { return number("SELECT COALESCE(SUM(given), 0) FROM season_light WHERE player_id = ?", player); }

    void addLight(UUID player, int day, String source, int given) throws SQLException {
        update("INSERT INTO season_light(player_id, day, source, given) VALUES(?, ?, ?, ?) ON CONFLICT(player_id, day, source) DO UPDATE SET given = given + excluded.given",
                player, day, source, given);
    }

    /** What each player gave from {@code from} up to but not including {@code to}, for those who gave anything. */
    List<Integer> lightOfPlayers(int from, int to) throws SQLException {
        var out = new ArrayList<Integer>();
        try (var statement = with("SELECT SUM(given) FROM season_light WHERE day >= ? AND day < ? GROUP BY player_id", from, to); var rows = statement.executeQuery()) {
            while (rows.next()) out.add(rows.getInt(1));
        }
        return out;
    }

    // --- lamps ----------------------------------------------------------------------------------------

    Map<Integer, LampRow> lamps() throws SQLException {
        var out = new LinkedHashMap<Integer, LampRow>();
        try (var statement = with("SELECT lamp, goal, basis, lit_at FROM season_lamps ORDER BY lamp"); var rows = statement.executeQuery()) {
            while (rows.next()) {
                long lit = rows.getLong(4);
                out.put(rows.getInt(1), new LampRow(rows.getInt(1), rows.getLong(2), rows.getLong(3), rows.wasNull() ? 0 : lit));
            }
        }
        return out;
    }

    void saveGoal(int lamp, long goal, long basis, long now) throws SQLException {
        update("INSERT INTO season_lamps(lamp, goal, basis, set_at) VALUES(?, ?, ?, ?) ON CONFLICT(lamp) DO UPDATE SET goal = excluded.goal, basis = excluded.basis, set_at = excluded.set_at",
                lamp, goal, basis, now);
    }

    void saveLit(int lamp, Long at) throws SQLException {
        update("INSERT INTO season_lamps(lamp, goal, basis, lit_at) VALUES(?, 0, 0, ?) ON CONFLICT(lamp) DO UPDATE SET lit_at = excluded.lit_at", lamp, at);
    }

    // --- state ----------------------------------------------------------------------------------------

    String state(String name) throws SQLException {
        var found = texts("SELECT value FROM season_state WHERE name = ?", name);
        return found.isEmpty() ? "" : found.get(0);
    }

    long stateNumber(String name) throws SQLException {
        String value = state(name);
        return value.isEmpty() ? 0 : Long.parseLong(value);
    }

    /** An empty value removes the name. */
    void state(String name, String value) throws SQLException {
        if (value.isEmpty()) update("DELETE FROM season_state WHERE name = ?", name);
        else update("INSERT OR REPLACE INTO season_state(name, value) VALUES(?, ?)", name, value);
    }

    // --- gifts ----------------------------------------------------------------------------------------

    void gift(UUID player, String gift, String item, int amount, long now, boolean claimed) throws SQLException {
        update("INSERT OR IGNORE INTO season_gifts(player_id, gift, item, amount, earned_at, claimed_at) VALUES(?, ?, ?, ?, ?, ?)",
                player, gift, item, amount, now, claimed ? now : null);
    }

    /** Whether the gift is new. */
    boolean giftOnce(UUID player, String gift, long now) throws SQLException {
        return update("INSERT OR IGNORE INTO season_gifts(player_id, gift, item, amount, earned_at, claimed_at) VALUES(?, ?, '', 0, ?, ?)", player, gift, now, now) == 1;
    }

    List<Gift> gifts(UUID player) throws SQLException {
        var out = new ArrayList<Gift>();
        try (var statement = with("SELECT gift, item, amount, claimed_at IS NOT NULL, handed_at IS NOT NULL FROM season_gifts WHERE player_id = ? ORDER BY earned_at, gift", player);
             var rows = statement.executeQuery()) {
            while (rows.next()) out.add(new Gift(rows.getString(1), rows.getString(2), rows.getInt(3), rows.getInt(4) == 1, rows.getInt(5) == 1));
        }
        return out;
    }

    boolean claim(UUID player, String gift, long now) throws SQLException {
        return update("UPDATE season_gifts SET claimed_at = COALESCE(claimed_at, ?) WHERE player_id = ? AND gift = ?", now, player, gift) == 1;
    }

    void handed(UUID player, String gift, long now) throws SQLException {
        update("UPDATE season_gifts SET handed_at = ? WHERE player_id = ? AND gift = ? AND handed_at IS NULL", now, player, gift);
    }

    // --- chapters, players, choices -------------------------------------------------------------------

    Map<String, ChapterRow> chapters(UUID player) throws SQLException {
        var out = new LinkedHashMap<String, ChapterRow>();
        try (var statement = with("SELECT chapter, count, done_at IS NOT NULL, paid_at IS NOT NULL FROM season_chapters WHERE player_id = ?", player);
             var rows = statement.executeQuery()) {
            while (rows.next()) out.put(rows.getString(1), new ChapterRow(rows.getInt(2), rows.getInt(3) == 1, rows.getInt(4) == 1));
        }
        return out;
    }

    void startChapter(UUID player, String chapter, long now) throws SQLException {
        update("INSERT OR IGNORE INTO season_chapters(player_id, chapter, count, opened_at) VALUES(?, ?, 0, ?)", player, chapter, now);
    }

    void saveChapter(UUID player, String chapter, int count, boolean done, long now) throws SQLException {
        update("UPDATE season_chapters SET count = ?, done_at = CASE WHEN ? THEN COALESCE(done_at, ?) ELSE done_at END WHERE player_id = ? AND chapter = ?",
                count, done ? 1 : 0, now, player, chapter);
    }

    void payChapter(UUID player, String chapter, long now) throws SQLException {
        update("UPDATE season_chapters SET paid_at = ? WHERE player_id = ? AND chapter = ?", now, player, chapter);
    }

    /** The week this player was first seen in, or -1. */
    int joined(UUID player) throws SQLException {
        try (var statement = with("SELECT joined_week FROM season_players WHERE player_id = ?", player); var rows = statement.executeQuery()) {
            return rows.next() ? rows.getInt(1) : -1;
        }
    }

    boolean join(UUID player, int week) throws SQLException {
        return update("INSERT OR IGNORE INTO season_players(player_id, joined_week, chapter) VALUES(?, ?, '')", player, week) == 1;
    }

    /** The chapter whose task this player is doing, "" for none. */
    String active(UUID player) throws SQLException {
        var found = texts("SELECT chapter FROM season_players WHERE player_id = ?", player);
        return found.isEmpty() ? "" : found.get(0);
    }

    void active(UUID player, String chapter) throws SQLException {
        update("UPDATE season_players SET chapter = ? WHERE player_id = ?", chapter, player);
    }

    String choice(UUID player, String name) throws SQLException {
        var found = texts("SELECT value FROM season_choices WHERE player_id = ? AND name = ?", player, name);
        return found.isEmpty() ? "" : found.get(0);
    }

    void choose(UUID player, String name, String value) throws SQLException {
        update("INSERT OR REPLACE INTO season_choices(player_id, name, value) VALUES(?, ?, ?)", player, name, value);
    }

    int choices(UUID player) throws SQLException { return (int) number("SELECT COUNT(*) FROM season_choices WHERE player_id = ?", player); }

    /** Forgets everything of one player except gifts of items, which are theirs whatever happens to the season. */
    void forget(UUID player) throws SQLException {
        for (var table : List.of("season_counts", "season_marks", "season_done", "season_light", "season_chapters", "season_players", "season_choices"))
            update("DELETE FROM " + table + " WHERE player_id = ?", player);
        update("DELETE FROM season_gifts WHERE player_id = ? AND item = ''", player);
    }

    /** Notes a step of the season itself among the operations, under its fixed ID, so the record says when it happened. A second one changes nothing. */
    void note(UUID operation, Kind kind, long now) throws SQLException {
        update("INSERT OR IGNORE INTO operations(operation_id, request_hash, kind, pokemon_id, committed_at, result) VALUES(?, '', ?, NULL, ?, '{}')", operation, kind.name(), now);
    }

    int forgetOperations(Kind kind, long before) throws SQLException {
        return update("DELETE FROM operations WHERE kind = ? AND committed_at < ?", kind.name(), before);
    }

    // --- statements -----------------------------------------------------------------------------------

    private long number(String sql, Object... values) throws SQLException {
        try (var statement = with(sql, values); var rows = statement.executeQuery()) { return rows.next() ? rows.getLong(1) : 0; }
    }

    private List<String> texts(String sql, Object... values) throws SQLException {
        var out = new ArrayList<String>();
        try (var statement = with(sql, values); var rows = statement.executeQuery()) { while (rows.next()) out.add(rows.getString(1)); }
        return out;
    }

    private int update(String sql, Object... values) throws SQLException {
        try (var statement = with(sql, values)) { return statement.executeUpdate(); }
    }

    private PreparedStatement with(String sql, Object... values) throws SQLException {
        var statement = db.prepareStatement(sql);
        for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i] instanceof UUID id ? id.toString() : values[i]);
        return statement;
    }
}
