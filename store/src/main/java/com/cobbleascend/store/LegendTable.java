package com.cobbleascend.store;

import com.cobbleascend.domain.v1.LegendRules.Legend;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The rows of the legends track. It only reads and writes: the rules and the transactions are {@link ProgressionStore}'s. */
final class LegendTable {
    /** {@code freeSince} is null until a first free Charter is taken; {@code week} is the last week a win was paid its extra fragment. */
    record Player(Legend tracked, boolean gifted, Long freeSince, long week) {}

    private final Connection db;

    LegendTable(Connection db) { this.db = db; }

    void create() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS legend_players(
                        player_id TEXT PRIMARY KEY,
                        tracked TEXT,
                        gifted INTEGER NOT NULL CHECK(gifted IN (0, 1)),
                        free_since INTEGER,
                        week INTEGER NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS legend_progress(
                        player_id TEXT NOT NULL,
                        legend TEXT NOT NULL,
                        marks INTEGER NOT NULL CHECK(marks >= 0),
                        charters INTEGER NOT NULL CHECK(charters >= 0),
                        tries INTEGER NOT NULL CHECK(tries >= 0),
                        fragments INTEGER NOT NULL CHECK(fragments >= 0),
                        stars INTEGER NOT NULL CHECK(stars >= 0),
                        golden INTEGER NOT NULL CHECK(golden >= 0),
                        wins INTEGER NOT NULL CHECK(wins >= 0),
                        owned INTEGER NOT NULL CHECK(owned >= 0),
                        PRIMARY KEY(player_id, legend)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS legend_battles(
                        battle_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        legend TEXT NOT NULL,
                        kind TEXT NOT NULL CHECK(kind IN ('super', 'calling', 'golden')),
                        state TEXT NOT NULL CHECK(state IN ('open', 'won', 'lost', 'void')),
                        fragments INTEGER NOT NULL,
                        lucky INTEGER NOT NULL,
                        opened_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS legend_one_battle ON legend_battles(player_id) WHERE state = 'open'");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS legend_catches(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        legend TEXT NOT NULL,
                        shiny INTEGER NOT NULL,
                        caught_at INTEGER NOT NULL,
                        delivered INTEGER NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS charter_owners(
                        charter_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL) STRICT""");
        }
    }

    Player player(UUID id) throws SQLException {
        try (var statement = with("SELECT tracked, gifted, free_since, week FROM legend_players WHERE player_id = ?", id); var rows = statement.executeQuery()) {
            if (!rows.next()) return new Player(null, false, null, -1);
            long since = rows.getLong(3);
            return new Player(Legend.of(rows.getString(1)), rows.getInt(2) == 1, rows.wasNull() ? null : since, rows.getLong(4));
        }
    }

    void save(UUID id, Player player) throws SQLException {
        try (var statement = with("INSERT OR REPLACE INTO legend_players(player_id, tracked, gifted, free_since, week) VALUES(?, ?, ?, ?, ?)", id,
                player.tracked == null ? null : player.tracked.id(), player.gifted ? 1 : 0, player.freeSince, player.week)) {
            statement.executeUpdate();
        }
    }

    ProgressionStore.LegendProgress progress(UUID id, Legend legend) throws SQLException {
        try (var statement = with("SELECT marks, charters, tries, fragments, stars, golden, wins, owned FROM legend_progress WHERE player_id = ? AND legend = ?",
                id, legend.id()); var rows = statement.executeQuery()) {
            return rows.next() ? new ProgressionStore.LegendProgress(rows.getInt(1), rows.getInt(2), rows.getInt(3), rows.getInt(4), rows.getInt(5),
                    rows.getInt(6), rows.getInt(7), rows.getInt(8)) : new ProgressionStore.LegendProgress(0, 0, 0, 0, 0, 0, 0, 0);
        }
    }

    void save(UUID id, Legend legend, ProgressionStore.LegendProgress p) throws SQLException {
        try (var statement = with("""
                INSERT OR REPLACE INTO legend_progress(player_id, legend, marks, charters, tries, fragments, stars, golden, wins, owned)
                VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, legend.id(), p.marks(), p.charters(), p.tries(), p.fragments(), p.stars(), p.golden(), p.wins(), p.owned())) {
            statement.executeUpdate();
        }
    }

    void open(UUID battle, UUID player, Legend legend, String kind, long now) throws SQLException {
        try (var statement = with("INSERT INTO legend_battles(battle_id, player_id, legend, kind, state, fragments, lucky, opened_at) VALUES(?, ?, ?, ?, 'open', 0, 0, ?)",
                battle, player, legend.id(), kind, now)) {
            statement.executeUpdate();
        }
    }

    void close(UUID battle, String state, int fragments, boolean lucky) throws SQLException {
        try (var statement = with("UPDATE legend_battles SET state = ?, fragments = ?, lucky = ? WHERE battle_id = ? AND state = 'open'",
                state, fragments, lucky ? 1 : 0, battle)) {
            if (statement.executeUpdate() != 1) throw new SQLException("The battle was not open: " + battle);
        }
    }

    Optional<ProgressionStore.LegendBattle> battle(UUID battle) throws SQLException {
        return battles("battle_id = ?", battle).stream().findFirst();
    }

    List<ProgressionStore.LegendBattle> openBattles() throws SQLException { return battles("state = ?", "open"); }

    Optional<ProgressionStore.LegendBattle> openBattle(UUID player) throws SQLException {
        return battles("state = 'open' AND player_id = ?", player).stream().findFirst();
    }

    private List<ProgressionStore.LegendBattle> battles(String where, Object value) throws SQLException {
        try (var statement = with("SELECT battle_id, player_id, legend, kind, state, fragments, lucky FROM legend_battles WHERE " + where, value);
             var rows = statement.executeQuery()) {
            var out = new ArrayList<ProgressionStore.LegendBattle>();
            while (rows.next()) out.add(new ProgressionStore.LegendBattle(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)),
                    Legend.of(rows.getString(3)), rows.getString(4), rows.getString(5), rows.getInt(6), rows.getInt(7) == 1));
            return out;
        }
    }

    void caught(UUID pokemon, UUID player, Legend legend, boolean shiny, long now) throws SQLException {
        try (var statement = with("INSERT INTO legend_catches(pokemon_id, player_id, legend, shiny, caught_at, delivered) VALUES(?, ?, ?, ?, ?, 0)",
                pokemon, player, legend.id(), shiny ? 1 : 0, now)) {
            statement.executeUpdate();
        }
    }

    List<ProgressionStore.LegendCatch> undelivered(UUID player) throws SQLException {
        try (var statement = with("SELECT pokemon_id, legend, shiny FROM legend_catches WHERE delivered = 0 AND player_id = ? ORDER BY caught_at", player);
             var rows = statement.executeQuery()) {
            var out = new ArrayList<ProgressionStore.LegendCatch>();
            while (rows.next()) out.add(new ProgressionStore.LegendCatch(UUID.fromString(rows.getString(1)), player, Legend.of(rows.getString(2)), rows.getInt(3) == 1));
            return out;
        }
    }

    Optional<ProgressionStore.LegendCatch> caughtAs(UUID pokemon) throws SQLException {
        try (var statement = with("SELECT player_id, legend, shiny FROM legend_catches WHERE pokemon_id = ?", pokemon); var rows = statement.executeQuery()) {
            return rows.next() ? Optional.of(new ProgressionStore.LegendCatch(pokemon, UUID.fromString(rows.getString(1)), Legend.of(rows.getString(2)),
                    rows.getInt(3) == 1)) : Optional.empty();
        }
    }

    void delivered(UUID pokemon) throws SQLException {
        try (var statement = with("UPDATE legend_catches SET delivered = 1 WHERE pokemon_id = ?", pokemon)) { statement.executeUpdate(); }
    }

    void bind(UUID charter, UUID player) throws SQLException {
        try (var statement = with("INSERT INTO charter_owners(charter_id, player_id) VALUES(?, ?)", charter, player)) { statement.executeUpdate(); }
    }

    Optional<UUID> owner(UUID charter) throws SQLException {
        try (var statement = with("SELECT player_id FROM charter_owners WHERE charter_id = ?", charter); var rows = statement.executeQuery()) {
            return rows.next() ? Optional.of(UUID.fromString(rows.getString(1))) : Optional.empty();
        }
    }

    /** When this player's free Charters began to count: their first celestial Charter, or their first star if they had one before. */
    Long began(UUID firstCharter, UUID player) throws SQLException {
        try (var statement = with("""
                SELECT MIN(at) FROM (SELECT committed_at AS at FROM operations WHERE operation_id = ? AND kind = 'FIRST_CHARTER'
                    UNION ALL SELECT charted_at FROM atlas_stars WHERE player_id = ?)""", firstCharter, player); var rows = statement.executeQuery()) {
            if (!rows.next()) return null;
            long at = rows.getLong(1);
            return rows.wasNull() ? null : at;
        }
    }

    private PreparedStatement with(String sql, Object... values) throws SQLException {
        var statement = db.prepareStatement(sql);
        for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i] instanceof UUID id ? id.toString() : values[i]);
        return statement;
    }
}
