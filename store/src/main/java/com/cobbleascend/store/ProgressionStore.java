package com.cobbleascend.store;

import com.cobbleascend.domain.v1.LegendRules;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.store.StoreException.Code;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.*;
import java.time.Clock;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Canonical progression store (specification sections 4.2, 6.1 and 13): profiles, material wallets and an
 * operation log in one embedded SQLite file. Every mutating call is one transaction that also records its
 * result under the caller's operation ID, so a repeated request returns the first result and a crash leaves
 * either nothing or the complete committed change. Ownership and battle/trade locks are checked by the
 * application service before calling; the store enforces revisions, funds and identity.
 *
 * <p>All access is serialized through this instance. Use one instance per world.
 */
public final class ProgressionStore implements AutoCloseable {
    public static final int SCHEMA_VERSION = 5;
    /** The most one withdrawal may mint: 36 stacks of 64. */
    public static final long MAX_MINT = 2304;

    public enum OpenMode { CREATE_IF_ABSENT, REQUIRE_EXISTING }

    public record Options(OpenMode mode, StoreConfig config, Clock clock, RandomGenerator random, Faults faults) {
        public Options {
            Objects.requireNonNull(mode);
            Objects.requireNonNull(config);
            Objects.requireNonNull(clock);
            Objects.requireNonNull(random);
            Objects.requireNonNull(faults);
        }

        public static Options defaults() {
            return new Options(OpenMode.CREATE_IF_ABSENT, StoreConfig.defaults(), Clock.systemUTC(),
                    new SecureRandom(), Faults.NONE);
        }

        public Options withMode(OpenMode value) { return new Options(value, config, clock, random, faults); }
        public Options withConfig(StoreConfig value) { return new Options(mode, value, clock, random, faults); }
        public Options withClock(Clock value) { return new Options(mode, config, value, random, faults); }
        public Options withRandom(RandomGenerator value) { return new Options(mode, config, clock, value, faults); }
        public Options withFaults(Faults value) { return new Options(mode, config, clock, random, value); }
    }

    private interface Work<T> { T run() throws SQLException; }

    /** What a fresh operation produced, before it is recorded. */
    private record Fresh(Kind kind, UUID playerId, UUID pokemonId, ProfileV1 profile, MaterialWallet wallet,
                         Map<MaterialId, Long> cost, int creditsSpent, Map<MaterialId, Long> spent, Map<MaterialId, Long> gained, String detail) {
        Fresh(Kind kind, UUID playerId, UUID pokemonId, ProfileV1 profile, MaterialWallet wallet, Map<MaterialId, Long> cost, int creditsSpent) {
            this(kind, playerId, pokemonId, profile, wallet, cost, creditsSpent, Map.of(), Map.of(), "");
        }

        /** What the commit listener reports as moved; {@code cost} stays what the persisted result says, whatever it means for this kind. */
        Fresh moved(Map<MaterialId, Long> spent, Map<MaterialId, Long> gained, String detail) {
            return new Fresh(kind, playerId, pokemonId, profile, wallet, cost, creditsSpent, Map.copyOf(spent), Map.copyOf(gained), detail);
        }
    }

    private record Recorded(String hash, Kind kind, UUID pokemonId, String result) {}

    private final Path file;
    private final RankedRules rules;
    private final UUID authorityId;
    private final Options options;
    private final ProfileV1Codec codec;
    private final Connection db;
    private byte[] wildSecret;
    private final LegendTable legends;
    private final SeasonTable season;
    private final SeasonLedger ledger;
    private final AtlasSeasonTable atlasSeason;
    private final ImprintRules imprintRules = ImprintRules.defaults();
    private final StarRules starRules = StarRules.defaults();
    private final CharterRules charterRules = CharterRules.defaults();
    private final AtlasRules atlasRules = AtlasRules.defaults();

    private ProgressionStore(Path file, RankedRules rules, UUID authorityId, Options options, Connection db) {
        this.file = file;
        this.rules = rules;
        this.authorityId = authorityId;
        this.options = options;
        this.codec = new ProfileV1Codec(rules);
        this.db = db;
        this.legends = new LegendTable(db);
        this.season = new SeasonTable(db);
        this.ledger = new SeasonLedger(season, this::unknownSeasonTarget);
        this.atlasSeason = new AtlasSeasonTable(db);
    }

    public static ProgressionStore open(Path file, RankedRules rules, UUID authorityId) {
        return open(file, rules, authorityId, Options.defaults());
    }

    public static ProgressionStore open(Path file, RankedRules rules, UUID authorityId, Options options) {
        Objects.requireNonNull(rules);
        Objects.requireNonNull(authorityId);
        boolean existed = Files.exists(file);
        if (options.mode() == OpenMode.REQUIRE_EXISTING && !existed)
            throw new StoreException(Code.STORE_MISSING, "Progression store is missing: " + file);
        Connection connection = null;
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            // Direct driver use: DriverManager's service lookup can miss a driver nested in a mod jar.
            connection = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.toAbsolutePath(), new Properties());
            try (var statement = connection.createStatement()) {
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("PRAGMA foreign_keys=ON");
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA synchronous=FULL");
                // StoreKeeper writes the log back on a thread of its own; this is only the net under it (64 MB)
                statement.execute("PRAGMA wal_autocheckpoint=16384");
            }
            // An existing store about to be upgraded is copied first: a newer store cannot be opened by an older mod, so this copy is the way back.
            if (existed) backupBeforeUpgrade(connection, file, options);
            var store = new ProgressionStore(file, rules, authorityId, options, connection);
            store.initialize();
            return store;
        } catch (StoreException exception) {
            closeQuietly(connection);
            throw exception;
        } catch (SQLException | java.io.IOException exception) {
            closeQuietly(connection);
            throw new StoreException(Code.STORE_UNAVAILABLE, "Cannot open progression store", exception);
        }
    }

    /**
     * If this store's schema is older than {@link #SCHEMA_VERSION}, writes a consistent copy beside it before anything changes:
     * {@code progression.db.before-schema4-from3-20261015-120000.bak}. Fails closed: if the copy cannot be made the store is not upgraded.
     */
    private static void backupBeforeUpgrade(Connection connection, Path file, Options options) throws SQLException {
        String version = null;
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT value FROM meta WHERE key = 'schema_version'")) {
            if (rows.next()) version = rows.getString(1);
        } catch (SQLException noMetaTable) {
            return;   // a file with no meta table is not one of ours yet; initialize() deals with it
        }
        if (version == null || version.equals(Integer.toString(SCHEMA_VERSION))) return;
        int old;
        try { old = Integer.parseInt(version); } catch (NumberFormatException unknown) { return; }   // an unknown format is refused by initialize()
        if (old > SCHEMA_VERSION) return;                                                              // a newer store is refused by initialize()
        String stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(java.time.ZoneOffset.UTC).format(options.clock().instant());
        Path backup = file.resolveSibling(file.getFileName() + ".before-schema" + SCHEMA_VERSION + "-from" + old + "-" + stamp + ".bak");
        try {
            snapshot(connection, backup);
        } catch (SQLException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Could not back up the store before upgrading it (" + exception.getMessage() + "); it was left as it was", exception);
        }
    }

    /** SQLite writes a consistent copy of the whole database into a new file; the target must not exist. */
    private static void snapshot(Connection connection, Path target) throws SQLException {
        if (Files.exists(target)) throw new SQLException("Backup target already exists: " + target);
        try (var statement = connection.prepareStatement("VACUUM INTO ?")) {
            statement.setString(1, target.toAbsolutePath().toString());
            statement.execute();
        }
    }

    /**
     * Writes a consistent copy of the live store to {@code target} (a new file), safe while the server runs and from any thread: SQLite makes the copy
     * through a connection of its own, so it holds every operation committed before it began and none of an unfinished one, and the store stays free
     * meanwhile. The file gets its name only when it is whole. See {@link StoreBackups} for the dated snapshots the mod keeps.
     */
    public void backupTo(Path target) {
        Path part = target.resolveSibling(target.getFileName() + ".part");
        try {
            if (Files.exists(target)) throw new java.io.IOException("Backup target already exists: " + target);
            if (target.getParent() != null) Files.createDirectories(target.getParent());
            Files.deleteIfExists(part);
            try (var own = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.toAbsolutePath(), new Properties())) {
                try (var statement = own.createStatement()) { statement.execute("PRAGMA busy_timeout=5000"); }
                snapshot(own, part);
            }
            try (var whole = java.nio.channels.FileChannel.open(part, java.nio.file.StandardOpenOption.WRITE)) { whole.force(true); }
            Files.move(part, target);
        } catch (SQLException | java.io.IOException exception) {
            try { Files.deleteIfExists(part); } catch (java.io.IOException ignored) { }
            throw new StoreException(Code.STORE_UNAVAILABLE, "Could not back up the progression store", exception);
        }
    }

    /** Reads the authority ID recorded in an existing store without opening it for writing. */
    public static Optional<UUID> peekAuthority(Path file) {
        if (!Files.exists(file)) return Optional.empty();
        var config = new org.sqlite.SQLiteConfig();
        config.setReadOnly(true);
        try (var connection = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.toAbsolutePath(), config.toProperties());
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT value FROM meta WHERE key = 'authority_id'")) {
            return rows.next() ? Optional.of(UUID.fromString(rows.getString(1))) : Optional.empty();
        } catch (SQLException | IllegalArgumentException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Cannot read the store's authority", exception);
        }
    }

    /** Confirms the bundled SQLite driver and its native library load in this runtime; returns the engine version. */
    public static String driverVersion() {
        try (var connection = new org.sqlite.JDBC().connect("jdbc:sqlite::memory:", new Properties());
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT sqlite_version()")) {
            rows.next();
            return rows.getString(1);
        } catch (SQLException | LinkageError exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "SQLite driver is not usable in this runtime", exception);
        }
    }

    private static void closeQuietly(Connection connection) {
        if (connection != null) try { connection.close(); } catch (SQLException ignored) { }
    }

    private void initialize() throws SQLException {
        try (var statement = db.createStatement(); var check = statement.executeQuery("PRAGMA quick_check")) {
            if (!check.next() || !"ok".equals(check.getString(1)))
                throw new StoreException(Code.STORE_CORRUPT, "Progression store failed its integrity check");
        }
        db.setAutoCommit(false);
        try {
            try (var statement = db.createStatement()) {
                statement.execute("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL) STRICT");
            }
            String version = meta("schema_version");
            if (version == null) {
                createSchema();
                putMeta("schema_version", Integer.toString(SCHEMA_VERSION));
                putMeta("authority_id", authorityId.toString());
                putMeta("catalog_version", Integer.toString(rules.catalogVersion()));
            } else {
                if (version.equals("1") || version.equals("2") || version.equals("3") || version.equals("4")) {
                    // Schema 2 added the fusions table, 3 the vouchers table, 4 the daily reward budget and 5 the hauntings: existing rows are untouched.
                    createFusionsTable();
                    createVouchersTable();
                    createBudgetTable();
                    createHauntingsTable();
                    try (var update = db.prepareStatement("UPDATE meta SET value = ? WHERE key = 'schema_version'")) {
                        update.setString(1, Integer.toString(SCHEMA_VERSION));
                        update.executeUpdate();
                    }
                } else if (!version.equals(Integer.toString(SCHEMA_VERSION)))
                    throw new StoreException(Code.STORE_SCHEMA_UNKNOWN, "Unsupported store schema " + version);
                if (!authorityId.toString().equals(meta("authority_id")))
                    throw new StoreException(Code.AUTHORITY_MISMATCH, "Store belongs to a different progression authority");
                if (!Integer.toString(rules.catalogVersion()).equals(meta("catalog_version")))
                    throw new StoreException(Code.CATALOG_MISMATCH, "Store content version requires an explicit migration");
            }
            // Balance phase 1's daily Threat counters: an extra table, created when missing, with no schema version bump, so an older build
            // still opens this store (it simply never reads the table) and a downgrade stays possible.
            createThreatTable();
            // Fuser bonds: likewise an extra table with no version bump. An older build ignores it and sees a bond as an ordinary fusion.
            createBondsTable();
            // Field Research: extra tables with no version bump, like the two above; an older build never reads them.
            createResearchTables();
            // The Wager Altar's undelivered prizes: an extra table with no version bump, like the ones above.
            createAltarTable();
            // The Professor's Requests: extra tables with no version bump, like the ones above.
            createProfessorTables();
            // Imprints: likewise an extra table with no version bump; an older build never reads it.
            createImprintsTable();
            // Stars: the crafted stars set in a Pokemon's constellation sockets; likewise an extra table with no version bump.
            createStarsTable();
            createStarItemsTable();
            createStarBookTables();
            // Route Charters: likewise an extra table with no version bump.
            createChartersTable();
            // Charting Atlas: likewise extra tables with no version bump.
            createAtlasTables();
            // Whom Regigigas has chosen: an extra table with no version bump, like the ones above.
            createChosenTable();
            createTrophiesTable();
            // The Smart Box (locks, the week's released Pokemon) and Welcome Back (when a player was last here): extra tables, no version bump.
            createBoxTables();
            legends.create();
            season.create();
            atlasSeason.create();
            if (meta("wild_secret") == null) {
                byte[] secret = new byte[32];
                new SecureRandom().nextBytes(secret);
                putMeta("wild_secret", HexFormat.of().formatHex(secret));
            }
            wildSecret = HexFormat.of().parseHex(meta("wild_secret"));
            forgetSpentOperations();
            db.commit();
        } catch (RuntimeException | SQLException exception) {
            db.rollback();
            throw exception;
        }
    }

    /** How long the record of an operation that can never be asked again is kept. */
    static final java.time.Duration SPENT = java.time.Duration.ofDays(14);

    /**
     * Drops old records of the two kinds that are only ever written under a fresh random ID which nobody keeps: batches of small season counts, and
     * vouchers turned in. Such an ID cannot come again, so its record protects nothing. Every operation with a derived ID stays for good: the record is
     * what stops a second payment.
     */
    private void forgetSpentOperations() throws SQLException {
        try (var statement = db.prepareStatement("DELETE FROM operations WHERE kind IN ('SEASON', 'SEASON_SMALL', 'REDEEM_VOUCHER') "
                + "AND substr(operation_id, 15, 1) = '4' AND committed_at < ?")) {
            statement.setLong(1, options.clock().millis() - SPENT.toMillis());
            statement.executeUpdate();
        }
    }

    private void createFusionsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS fusions(
                        host_pokemon_id TEXT PRIMARY KEY,
                        donor_pokemon_id TEXT NOT NULL UNIQUE,
                        host_species TEXT NOT NULL,
                        donor_species TEXT NOT NULL,
                        host_unique TEXT NOT NULL,
                        donor_unique TEXT NOT NULL,
                        operation_id TEXT NOT NULL,
                        fused_at INTEGER NOT NULL) STRICT""");
        }
    }

    private void createVouchersTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS vouchers(
                        batch_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        material_id TEXT NOT NULL,
                        minted INTEGER NOT NULL CHECK(minted >= 1),
                        outstanding INTEGER NOT NULL CHECK(outstanding >= 0),
                        delivered INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS vouchers_undelivered ON vouchers(player_id, delivered)");
        }
    }

    private void createBudgetTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS daily_budget(
                        player_id TEXT NOT NULL,
                        day INTEGER NOT NULL,
                        used INTEGER NOT NULL CHECK(used >= 0),
                        PRIMARY KEY(player_id, day)) STRICT""");
        }
    }

    private void createAltarTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS altar_plays(
                        play_id TEXT NOT NULL,
                        idx INTEGER NOT NULL,
                        player_id TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        floor TEXT,
                        amount INTEGER NOT NULL CHECK(amount >= 0),
                        delivered INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        PRIMARY KEY(play_id, idx)) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS altar_undelivered ON altar_plays(player_id, delivered)");
            // Jirachi's waking meter (WishingHour): one row per UTC day with its target, charge and, once it fills, when the hour ends; who gave how much.
            // Like the table above, an extra table with no version bump.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS wishing_days(
                        day INTEGER PRIMARY KEY,
                        target INTEGER NOT NULL CHECK(target > 0),
                        charge INTEGER NOT NULL DEFAULT 0 CHECK(charge >= 0),
                        awake_until INTEGER NOT NULL DEFAULT 0) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS wishing_players(
                        day INTEGER NOT NULL,
                        player_id TEXT NOT NULL,
                        n INTEGER NOT NULL CHECK(n >= 0),
                        PRIMARY KEY(day, player_id)) STRICT""");
        }
    }

    private void createProfessorTables() throws SQLException {
        try (var statement = db.createStatement()) {
            // one row per board slot and period: the request as generated (ProfessorRequests.Request.encode), its progress, and when it was filled
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS professor_board(
                        player_id TEXT NOT NULL,
                        period_kind TEXT NOT NULL,
                        period INTEGER NOT NULL,
                        slot INTEGER NOT NULL,
                        reroll INTEGER NOT NULL DEFAULT 0 CHECK(reroll >= 0),
                        spec TEXT NOT NULL,
                        own INTEGER NOT NULL DEFAULT 0 CHECK(own >= 0),
                        traded INTEGER NOT NULL DEFAULT 0 CHECK(traded >= 0),
                        filled_at INTEGER,
                        PRIMARY KEY(player_id, period_kind, period, slot)) STRICT""");
            // every Pokemon ever handed in: the primary key is the hard guarantee that one Pokemon is never counted twice
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS professor_turnins(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        period_kind TEXT NOT NULL,
                        period INTEGER NOT NULL,
                        slot INTEGER NOT NULL,
                        species TEXT NOT NULL,
                        own INTEGER NOT NULL,
                        created_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS professor_turnins_slot ON professor_turnins(player_id, period_kind, period, slot)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS professor_standing(
                        player_id TEXT PRIMARY KEY,
                        points INTEGER NOT NULL CHECK(points >= 0),
                        filled INTEGER NOT NULL DEFAULT 0 CHECK(filled >= 0)) STRICT""");
            // item rewards (capture tickets, candies) waiting to reach the player, like the altar's prizes
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS professor_rewards(
                        op_id TEXT NOT NULL,
                        idx INTEGER NOT NULL,
                        player_id TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        item TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK(amount > 0),
                        delivered INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        PRIMARY KEY(op_id, idx)) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS professor_undelivered ON professor_rewards(player_id, delivered)");
        }
    }

    private void createThreatTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS threat_daily(
                        player_id TEXT NOT NULL,
                        day INTEGER NOT NULL,
                        counter TEXT NOT NULL,
                        used INTEGER NOT NULL CHECK(used >= 0),
                        PRIMARY KEY(player_id, day, counter)) STRICT""");
        }
    }

    private void createBondsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS bonds(
                        host_pokemon_id TEXT PRIMARY KEY,
                        donor_pokemon_id TEXT NOT NULL UNIQUE,
                        player_id TEXT NOT NULL,
                        fuse_operation_id TEXT NOT NULL,
                        price TEXT NOT NULL,
                        bonded_at INTEGER NOT NULL) STRICT""");
        }
    }

    private void createImprintsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS imprints(
                        pokemon_id TEXT NOT NULL,
                        slot_id TEXT NOT NULL,
                        imprint_id TEXT NOT NULL,
                        tier INTEGER NOT NULL CHECK(tier BETWEEN 1 AND 5),
                        rolled_value INTEGER NOT NULL CHECK(rolled_value BETWEEN 0 AND 100),
                        definition_version INTEGER NOT NULL CHECK(definition_version >= 1),
                        pity_misses INTEGER NOT NULL CHECK(pity_misses >= 0),
                        operation_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY(pokemon_id, slot_id)) STRICT""");
        }
    }

    private void createStarsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS stars(
                        pokemon_id TEXT NOT NULL,
                        socket TEXT NOT NULL CHECK(socket IN ('when', 'then', 'twist', 'crown')),
                        star_id TEXT NOT NULL,
                        corruption TEXT CHECK(corruption IS NULL OR corruption IN ('warped', 'inverted', 'ascended', 'destroyed')),
                        variant_id TEXT,
                        definition_version INTEGER NOT NULL CHECK(definition_version >= 1),
                        operation_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY(pokemon_id, socket)) STRICT""");
        }
    }

    /**
     * The ledger of star items. A star in a player's inventory is only an item; this row is what makes it real, so a copy of the item (a dupe, a
     * restored backup) finds the row already used and does nothing. Same idea as a voucher's batch.
     */
    private void createStarItemsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS star_items(
                        item_id TEXT PRIMARY KEY,
                        star_id TEXT NOT NULL,
                        state TEXT NOT NULL CHECK(state IN ('minted', 'used')),
                        used_on TEXT,
                        minted_operation TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        used_at INTEGER) STRICT""");
        }
    }

    /** What each player has found, and who made each star first. A recipe is shown only to a player whose book holds its star. */
    private void createStarBookTables() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS star_book(
                        player_id TEXT NOT NULL,
                        star_id TEXT NOT NULL,
                        found_at INTEGER NOT NULL,
                        PRIMARY KEY(player_id, star_id)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS star_firsts(
                        star_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        player_name TEXT NOT NULL,
                        found_at INTEGER NOT NULL) STRICT""");
        }
    }

    /**
     * One row per Charter, and the row is the Charter: the item in an inventory only names it, so a copy of the item changes and spends with it.
     * {@code state} is held until the Charter opens its run (used) or a corruption destroys it.
     */
    private void createChartersTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS charters(
                        charter_id TEXT PRIMARY KEY,
                        type TEXT NOT NULL,
                        tier INTEGER NOT NULL,
                        modifiers TEXT NOT NULL,
                        corruption TEXT,
                        unique_mod TEXT,
                        granted TEXT,
                        state TEXT NOT NULL CHECK(state IN ('held', 'used', 'destroyed')),
                        revision INTEGER NOT NULL,
                        used_by TEXT,
                        operation_id TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL) STRICT""");
        }
    }

    private void createAtlasTables() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_stars(
                        player_id TEXT NOT NULL,
                        star_id TEXT NOT NULL,
                        type TEXT NOT NULL,
                        charted_at INTEGER NOT NULL,
                        PRIMARY KEY(player_id, star_id)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_portals(
                        charter_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        star_id TEXT NOT NULL,
                        state TEXT NOT NULL CHECK(state IN ('open', 'returning')),
                        opened_at INTEGER NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_runs(
                        charter_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        star_id TEXT NOT NULL,
                        entered_at INTEGER NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_islands(
                        player_id TEXT PRIMARY KEY,
                        slot INTEGER NOT NULL UNIQUE,
                        return_dim TEXT NOT NULL,
                        return_x REAL NOT NULL,
                        return_y REAL NOT NULL,
                        return_z REAL NOT NULL,
                        return_yaw REAL NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS charter_surveys(
                        charter_id TEXT PRIMARY KEY,
                        bought INTEGER NOT NULL CHECK(bought > 0)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_party_plans(
                        player_id TEXT NOT NULL,
                        seat INTEGER NOT NULL,
                        type TEXT NOT NULL,
                        habitat TEXT NOT NULL,
                        PRIMARY KEY(player_id, seat)) STRICT""");
            // reward boxes a player's prestiges were paid, by UTC week
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS prestige_boxes(
                        player_id TEXT NOT NULL,
                        week INTEGER NOT NULL,
                        used INTEGER NOT NULL CHECK(used > 0),
                        PRIMARY KEY(player_id, week)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS atlas_stakes(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        run_id TEXT NOT NULL,
                        data BLOB NOT NULL,
                        state TEXT NOT NULL CHECK(state IN ('held', 'returned', 'lost')),
                        held_at INTEGER NOT NULL) STRICT""");
        }
    }

    private void createChosenTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS chosen_pokemon(
                        operation_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        pokemon_id TEXT NOT NULL,
                        current INTEGER NOT NULL CHECK(current IN (0, 1)),
                        chosen_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS chosen_by_player ON chosen_pokemon(player_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS chosen_by_pokemon ON chosen_pokemon(pokemon_id)");
        }
    }

    private void createTrophiesTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS trophies(
                        player_id TEXT NOT NULL,
                        trophy TEXT NOT NULL,
                        owed INTEGER NOT NULL CHECK(owed IN (0, 1)),
                        won_at INTEGER NOT NULL,
                        PRIMARY KEY(player_id, trophy)) STRICT""");
        }
    }

    private void createBoxTables() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("CREATE INDEX IF NOT EXISTS operations_acquired ON operations(pokemon_id, committed_at) WHERE kind IN ('ACQUIRE', 'MIGRATE')");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS kept_pokemon(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        kept_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS kept_by_player ON kept_pokemon(player_id)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS released_pokemon(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        label TEXT NOT NULL,
                        sprite TEXT NOT NULL,
                        body BLOB NOT NULL,
                        released_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS released_by_player ON released_pokemon(player_id, released_at)");
            // num: never changes. pokemon_id: the Pokemon it was designed on, which alone opens it for changes; empty once that one knows another move.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS custom_moves(
                        num INTEGER PRIMARY KEY,
                        author_id TEXT NOT NULL,
                        pokemon_id TEXT UNIQUE,
                        name TEXT NOT NULL UNIQUE,
                        spec TEXT NOT NULL,
                        script TEXT NOT NULL,
                        replaced TEXT NOT NULL,
                        disabled INTEGER NOT NULL DEFAULT 0,
                        shared INTEGER NOT NULL DEFAULT 0,
                        locked INTEGER NOT NULL DEFAULT 0,
                        learned INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS custom_moves_by_author ON custom_moves(author_id)");
            statement.execute("CREATE TABLE IF NOT EXISTS custom_move_told(player_id TEXT PRIMARY KEY) STRICT");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS arena_players(
                        player_id TEXT PRIMARY KEY,
                        return_dim TEXT NOT NULL,
                        return_x REAL NOT NULL,
                        return_y REAL NOT NULL,
                        return_z REAL NOT NULL,
                        return_yaw REAL NOT NULL,
                        run TEXT NOT NULL DEFAULT '') STRICT""");
            // how a player's own gym looks, and its name; "" for the usual one of either
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS arena_gyms(
                        player_id TEXT PRIMARY KEY,
                        name TEXT NOT NULL DEFAULT '',
                        gym TEXT NOT NULL DEFAULT '',
                        changed_at INTEGER NOT NULL) STRICT""");
            // moves that only work in The Arena, one for each Pokemon; they share numbers and names with custom_moves and cost nothing
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS arena_moves(
                        num INTEGER PRIMARY KEY,
                        author_id TEXT NOT NULL,
                        pokemon_id TEXT NOT NULL UNIQUE,
                        name TEXT NOT NULL UNIQUE,
                        spec TEXT NOT NULL,
                        script TEXT NOT NULL,
                        replaced TEXT NOT NULL,
                        disabled INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE TABLE IF NOT EXISTS custom_move_discs(player_id TEXT PRIMARY KEY, used INTEGER NOT NULL) STRICT");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS last_seen(
                        player_id TEXT PRIMARY KEY,
                        seen_at INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        card INTEGER NOT NULL DEFAULT 1 CHECK(card IN (0, 1))) STRICT""");
        }
    }

    private void createHauntingsTable() throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS hauntings(
                        pokemon_id TEXT PRIMARY KEY,
                        haunting_id TEXT NOT NULL,
                        rolls INTEGER NOT NULL CHECK(rolls >= 1),
                        operation_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL) STRICT""");
        }
    }

    private void createSchema() throws SQLException {
        createFusionsTable();
        createVouchersTable();
        createBudgetTable();
        createHauntingsTable();
        try (var statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE profiles(
                        profile_id TEXT PRIMARY KEY,
                        pokemon_id TEXT NOT NULL UNIQUE,
                        revision INTEGER NOT NULL CHECK(revision >= 1),
                        projected_revision INTEGER NOT NULL DEFAULT 0,
                        body TEXT NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE wallets(
                        player_id TEXT PRIMARY KEY,
                        revision INTEGER NOT NULL CHECK(revision >= 1)) STRICT""");
            statement.execute("""
                    CREATE TABLE wallet_balances(
                        player_id TEXT NOT NULL REFERENCES wallets(player_id),
                        material_id TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK(amount >= 0),
                        PRIMARY KEY(player_id, material_id)) STRICT""");
            statement.execute("""
                    CREATE TABLE operations(
                        operation_id TEXT PRIMARY KEY,
                        request_hash TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        pokemon_id TEXT,
                        committed_at INTEGER NOT NULL,
                        result TEXT NOT NULL) STRICT""");
            statement.execute("""
                    CREATE TABLE milestone_awards(
                        profile_id TEXT NOT NULL REFERENCES profiles(profile_id),
                        milestone_level INTEGER NOT NULL CHECK(milestone_level BETWEEN 10 AND 100),
                        operation_id TEXT NOT NULL,
                        PRIMARY KEY(profile_id, milestone_level)) STRICT""");
            statement.execute("""
                    CREATE TABLE migrations(
                        profile_id TEXT PRIMARY KEY REFERENCES profiles(profile_id),
                        source_digest TEXT NOT NULL,
                        operation_id TEXT NOT NULL,
                        migrated_at INTEGER NOT NULL) STRICT""");
        }
    }

    private String meta(String key) throws SQLException {
        try (var statement = db.prepareStatement("SELECT value FROM meta WHERE key = ?")) {
            statement.setString(1, key);
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getString(1) : null; }
        }
    }

    private void putMeta(String key, String value) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO meta(key, value) VALUES(?, ?)")) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    public Path file() { return file; }
    public UUID authorityId() { return authorityId; }

    /**
     * Server-only key that makes wild Pokemon ratings unpredictable yet fixed per Pokemon. Never send it to a
     * client or log it. Losing the store loses it, which is why store and world are backed up together.
     */
    public byte[] wildSecret() { return wildSecret.clone(); }

    @Override public synchronized void close() {
        try { saveNow(); } catch (RuntimeException left) { /* it is in the log all the same */ }
        try { db.close(); } catch (SQLException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Cannot close progression store", exception);
        }
    }

    // --- reads ----------------------------------------------------------------------------------------

    public synchronized Optional<ProfileV1> profile(UUID pokemonId) {
        return read(() -> loadProfile(pokemonId));
    }

    public synchronized MaterialWallet wallet(UUID playerId) {
        return read(() -> loadWallet(playerId));
    }

    public synchronized boolean hasOperation(UUID operationId) {
        return read(() -> lookupOperation(operationId) != null);
    }

    public synchronized Set<Integer> awardedMilestones(UUID profileId) {
        return read(() -> {
            var levels = new TreeSet<Integer>();
            try (var statement = db.prepareStatement("SELECT milestone_level FROM milestone_awards WHERE profile_id = ?")) {
                statement.setString(1, profileId.toString());
                try (var rows = statement.executeQuery()) { while (rows.next()) levels.add(rows.getInt(1)); }
            }
            return levels;
        });
    }

    /** Profiles committed at a revision the Cobblemon projection has not yet received (crash recovery). */
    public synchronized List<ProfileV1> projectionBacklog() {
        return read(() -> {
            var result = new ArrayList<ProfileV1>();
            try (var statement = db.prepareStatement(
                    "SELECT pokemon_id, body FROM profiles WHERE revision > projected_revision ORDER BY pokemon_id");
                 var rows = statement.executeQuery()) {
                while (rows.next()) result.add(decodeProfile(rows.getString(2), UUID.fromString(rows.getString(1))));
            }
            return result;
        });
    }

    /** Does not wait for the disk: if a power cut takes the mark back, the profile is only projected once more. */
    public synchronized void markProjected(UUID profileId, long revision) {
        withoutWaiting(() -> {
            try (var statement = db.prepareStatement("""
                    UPDATE profiles SET projected_revision = ?
                    WHERE profile_id = ? AND ? <= revision AND ? > projected_revision""")) {
                statement.setLong(1, revision);
                statement.setString(2, profileId.toString());
                statement.setLong(3, revision);
                statement.setLong(4, revision);
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** Runs a read and ends its implicit transaction so no snapshot stays open between calls. */
    private <T> T read(Work<T> work) {
        try {
            T result = work.run();
            db.commit();
            return result;
        } catch (RuntimeException exception) {
            rollbackQuietly();
            throw exception;
        } catch (SQLException exception) {
            rollbackQuietly();
            throw new StoreException(Code.STORE_UNAVAILABLE, "Progression store read failed", exception);
        }
    }

    // --- operations -----------------------------------------------------------------------------------

    /**
     * Registers a legitimately acquired Pokemon. The generator runs only when this operation has not already
     * committed, so a repeated capture callback resolves the existing profile instead of re-rolling it.
     */
    public synchronized Outcome acquire(UUID operationId, UUID pokemonId, Supplier<ProfileV1> generator) {
        return run(operationId, "ACQUIRE|" + pokemonId, () -> {
            if (loadProfile(pokemonId).isPresent())
                throw new StoreException(Code.DUPLICATE_POKEMON, "Pokemon already has a canonical profile");
            var profile = generator.get();
            if (!profile.pokemonId().equals(pokemonId))
                throw new IllegalArgumentException("Generated profile belongs to a different Pokemon");
            codec.encode(profile);
            insertProfile(profile);
            recordMilestones(profile.profileId(), profile.awardedMilestones(), operationId);
            return new Fresh(Kind.ACQUIRE, null, pokemonId, profile, null, Map.of(), 0);
        });
    }

    /**
     * Imports a stored schema-zero (or schema-1) profile once. Running it again for a Pokemon that already
     * migrated from the same source is a no-op that returns the existing profile.
     */
    public synchronized Outcome migrate(UUID operationId, UUID pokemonId, String encodedSource, int observedLevel) {
        String digest = sha256(encodedSource);
        return run(operationId, "MIGRATE|" + pokemonId + "|" + observedLevel + "|" + digest, () -> {
            var existing = loadProfile(pokemonId);
            if (existing.isPresent()) {
                if (!digest.equals(migrationDigest(existing.get().profileId())))
                    throw new StoreException(Code.DUPLICATE_POKEMON, "Pokemon already has a different canonical profile");
                return new Fresh(Kind.MIGRATE, null, pokemonId, existing.get(), null, Map.of(), 0);
            }
            var profile = new SchemaZeroMigration(rules).importStored(encodedSource, pokemonId, authorityId, observedLevel);
            insertProfile(profile);
            recordMilestones(profile.profileId(), profile.awardedMilestones(), operationId);
            try (var statement = db.prepareStatement(
                    "INSERT INTO migrations(profile_id, source_digest, operation_id, migrated_at) VALUES(?, ?, ?, ?)")) {
                statement.setString(1, profile.profileId().toString());
                statement.setString(2, digest);
                statement.setString(3, operationId.toString());
                statement.setLong(4, options.clock().millis());
                statement.executeUpdate();
            }
            return new Fresh(Kind.MIGRATE, null, pokemonId, profile, null, Map.of(), 0);
        });
    }

    /**
     * Spends one Ascension Sigil and registers the profile the generator makes, in one transaction: either both happen or neither.
     * Refuses a Pokemon that already has a profile (the Sigil is not spent) and a wallet with no Sigil. Idempotent per operation ID.
     */
    public synchronized Outcome useSigil(UUID operationId, UUID playerId, UUID pokemonId, Supplier<ProfileV1> generator) {
        return run(operationId, "SIGIL|" + playerId + "|" + pokemonId, () -> {
            if (loadProfile(pokemonId).isPresent())
                throw new StoreException(Code.DUPLICATE_POKEMON, "Pokemon already has a canonical profile");
            var before = loadWallet(playerId);
            var cost = Map.of(MaterialId.ASCENSION_SIGIL, 1L);
            var after = before.debit(cost);
            var profile = generator.get();
            if (!profile.pokemonId().equals(pokemonId))
                throw new IllegalArgumentException("Generated profile belongs to a different Pokemon");
            codec.encode(profile);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            insertProfile(profile);
            recordMilestones(profile.profileId(), profile.awardedMilestones(), operationId);
            saveWallet(playerId, before, after);
            return new Fresh(Kind.USE_SIGIL, playerId, pokemonId, profile, after, cost, 0).moved(cost, Map.of(), "sigil");
        });
    }

    /** Credits materials (rewards, admin grants). Idempotent per operation ID. */
    public synchronized Outcome grant(UUID operationId, UUID playerId, Map<MaterialId, Long> materials, String reason) {
        Objects.requireNonNull(reason);
        var canonical = new TreeMap<String, Long>();
        materials.forEach((id, amount) -> canonical.put(id.id(), amount));
        return run(operationId, "GRANT|" + playerId + "|" + canonical + "|" + reason, () -> {
            var before = loadWallet(playerId);
            var after = before.credit(materials);
            if (after == before) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "Nothing to grant");
            saveWallet(playerId, before, after);
            return new Fresh(Kind.GRANT, playerId, null, null, after, Map.of(), 0).moved(Map.of(), materials, reason);
        });
    }

    /** The UTC day number the daily budget counts in. */
    private long budgetDay() { return Math.floorDiv(options.clock().millis(), 86_400_000L); }

    /** How many budgeted chests this player has been paid today (UTC). */
    public synchronized int budgetUsedToday(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT used FROM daily_budget WHERE player_id = ? AND day = ?")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, budgetDay());
                try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
            }
        });
    }

    /** How many times a player has used a daily Threat counter today (UTC): {@code core_roll} for tower Core rolls, {@code apex} for raid Apex pay. */
    public synchronized int threatUsedToday(UUID playerId, String counter) {
        Objects.requireNonNull(counter);
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT used FROM threat_daily WHERE player_id = ? AND day = ? AND counter = ?")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, budgetDay());
                statement.setString(3, counter);
                try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
            }
        });
    }

    /**
     * {@link #grantBudgeted} that also counts one use of a daily Threat counter in the same transaction (balance phase 1). The caller decides the amounts
     * from {@link #threatUsedToday} before calling; a retry replays the first payment and counts nothing more.
     */
    public synchronized Outcome grantBudgeted(UUID operationId, UUID playerId, Map<MaterialId, Long> materials, String reason,
                                              com.cobbleascend.domain.v1.DailyRewardBudget budget, String threatCounter) {
        if (threatCounter == null) return grantBudgeted(operationId, playerId, materials, reason, budget);
        Objects.requireNonNull(reason);
        var canonical = new TreeMap<String, Long>();
        materials.forEach((id, amount) -> canonical.put(id.id(), amount));
        return run(operationId, "GRANT_BUDGETED|" + playerId + "|" + canonical + "|" + reason + "|" + threatCounter, () -> {
            var outcome = budgetedGrant(playerId, materials, reason, budget);
            long day = budgetDay();
            try (var statement = db.prepareStatement("""
                    INSERT INTO threat_daily(player_id, day, counter, used) VALUES(?, ?, ?, 1)
                    ON CONFLICT(player_id, day, counter) DO UPDATE SET used = used + 1""")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, day);
                statement.setString(3, threatCounter);
                statement.executeUpdate();
            }
            try (var statement = db.prepareStatement("DELETE FROM threat_daily WHERE day < ?")) {
                statement.setLong(1, day - 7);
                statement.executeUpdate();
            }
            return outcome;
        });
    }

    /**
     * Credits a chest against the daily budget: once the player has been paid {@code budget.fullPerDay()} chests today, this one pays with its dust cut to
     * {@code budget.reducedDustPercent()} percent. The request is hashed with the amounts the caller asked for, so a retry (same operation ID, same amounts)
     * replays exactly what was paid, however the counter has moved since, and a replay never uses another unit of the budget. The wallet receives the
     * possibly reduced amounts, which come back in {@link Outcome#cost()}.
     */
    public synchronized Outcome grantBudgeted(UUID operationId, UUID playerId, Map<MaterialId, Long> materials, String reason,
                                              com.cobbleascend.domain.v1.DailyRewardBudget budget) {
        Objects.requireNonNull(reason);
        var canonical = new TreeMap<String, Long>();
        materials.forEach((id, amount) -> canonical.put(id.id(), amount));
        return run(operationId, "GRANT_BUDGETED|" + playerId + "|" + canonical + "|" + reason, () -> budgetedGrant(playerId, materials, reason, budget));
    }

    /** The body of a budgeted grant, run inside an operation by the two public forms. */
    private Fresh budgetedGrant(UUID playerId, Map<MaterialId, Long> materials, String reason,
                                com.cobbleascend.domain.v1.DailyRewardBudget budget) throws SQLException {
        {
            long day = budgetDay();
            int used = 0;
            try (var statement = db.prepareStatement("SELECT used FROM daily_budget WHERE player_id = ? AND day = ?")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, day);
                try (var rows = statement.executeQuery()) { if (rows.next()) used = rows.getInt(1); }
            }
            var paid = budget.reduces(used) ? budget.reduced(materials) : materials;
            var before = loadWallet(playerId);
            var after = before.credit(paid);
            if (after == before) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "Nothing to grant");
            saveWallet(playerId, before, after);
            try (var statement = db.prepareStatement("""
                    INSERT INTO daily_budget(player_id, day, used) VALUES(?, ?, 1)
                    ON CONFLICT(player_id, day) DO UPDATE SET used = used + 1""")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, day);
                statement.executeUpdate();
            }
            try (var statement = db.prepareStatement("DELETE FROM daily_budget WHERE day < ?")) {
                statement.setLong(1, day - 7);
                statement.executeUpdate();
            }
            return new Fresh(Kind.GRANT, playerId, null, null, after, Map.copyOf(paid), 0).moved(Map.of(), paid, paid == materials ? reason : reason + " (reduced)");
        }
    }

    /** Debits materials for a non-craft use (e.g. a Scouter). Idempotent per operation ID; refuses overdrafts. */
    public synchronized Outcome spend(UUID operationId, UUID playerId, Map<MaterialId, Long> materials, String reason) {
        Objects.requireNonNull(reason);
        var canonical = new TreeMap<String, Long>();
        materials.forEach((id, amount) -> canonical.put(id.id(), amount));
        return run(operationId, "SPEND|" + playerId + "|" + canonical + "|" + reason, () -> {
            var before = loadWallet(playerId);
            var after = before.debit(materials);
            if (after == before) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "Nothing to spend");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            return new Fresh(Kind.SPEND, playerId, null, null, after, materials, 0).moved(materials, Map.of(), reason);
        });
    }

    /** Consumes the configured fragment threshold and credits one Catalyst. */
    public synchronized Outcome assembleCatalyst(UUID operationId, UUID playerId, long expectedWalletRevision) {
        return run(operationId, "ASSEMBLE|" + playerId + "|" + expectedWalletRevision, () -> {
            var before = loadWallet(playerId);
            if (before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var after = before.assembleCatalyst(options.config().catalystFragments());
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            var fragments = Map.of(MaterialId.UNIQUE_FRAGMENT, (long) options.config().catalystFragments());
            return new Fresh(Kind.ASSEMBLE_CATALYST, playerId, null, null, after, fragments, 0).moved(fragments, Map.of(MaterialId.UNIQUE_CATALYST, 1L), "assemble");
        });
    }

    /**
     * Trades one bundle of materials for another in one transaction (the Tower Marks route to an Hourglass of Undoing): the debit and the credit commit
     * together, a short wallet changes nothing, and the operation ID makes a retry a replay. The wallet revision the caller saw must still hold.
     */
    public synchronized Outcome exchange(UUID operationId, UUID playerId, Map<MaterialId, Long> pay, Map<MaterialId, Long> receive, String reason, long expectedWalletRevision) {
        Objects.requireNonNull(reason);
        var payText = new TreeMap<String, Long>();
        pay.forEach((id, amount) -> payText.put(id.id(), amount));
        var getText = new TreeMap<String, Long>();
        receive.forEach((id, amount) -> getText.put(id.id(), amount));
        return run(operationId, "EXCHANGE|" + playerId + "|" + payText + "|" + getText + "|" + reason + "|" + expectedWalletRevision, () -> {
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var after = before.debit(pay).credit(receive);
            if (after == before) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "Nothing to exchange");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            return new Fresh(Kind.EXCHANGE, playerId, null, null, after, pay, 0).moved(pay, receive, reason);
        });
    }

    // ---- hauntings: the Halloween 2026 event power, one per Pokemon ----------------------------------------------------

    /** The Haunting this Pokemon holds, if any. */
    public synchronized Optional<HauntingRecord> haunting(UUID pokemonId) {
        return read(() -> loadHaunting(pokemonId));
    }

    /** Every Pokemon that holds a Haunting, for the battle payload and the guide; one small query. */
    public synchronized Map<UUID, String> hauntedPokemon() {
        return read(() -> {
            var out = new HashMap<UUID, String>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery("SELECT pokemon_id, haunting_id FROM hauntings")) {
                while (rows.next()) out.put(UUID.fromString(rows.getString(1)), rows.getString(2));
            }
            return out;
        });
    }

    private Optional<HauntingRecord> loadHaunting(UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT pokemon_id, haunting_id, rolls, operation_id, updated_at FROM hauntings WHERE pokemon_id = ?")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new HauntingRecord(UUID.fromString(rows.getString(1)), rows.getString(2), rows.getInt(3),
                        UUID.fromString(rows.getString(4)), rows.getLong(5)));
            }
        }
    }

    /**
     * Gives a Pokemon a random Haunting for Spooky Essence, or re-rolls the one it has (the new one replaces the old). In one transaction: the Pokemon
     * must have a profile, the wallet revision the caller saw must still hold, the price for this roll is debited, the Haunting is drawn from a seed
     * made of the operation ID and the Pokemon (so a retry lands on the same one) and recorded, and the profile revision advances so every cache of it
     * refreshes. The operation ID makes a retry a replay; read the result with {@link #haunting}.
     */
    public synchronized Outcome haunt(UUID operationId, UUID playerId, UUID pokemonId, long expectedWalletRevision) {
        return haunt(operationId, playerId, pokemonId, expectedWalletRevision, EventFamily.HAUNTING);
    }

    /**
     * Gives a Pokemon a random event power of {@code family} (a Haunting for Spooky Essence, a Yuletide for Tinsel) in its one event slot, replacing
     * whatever event power it had, as {@link #haunt(UUID, UUID, UUID, long)} does for Hauntings. The price is the family's ladder, counted from the
     * rolls the Pokemon has had in that family ({@link EventFamily#rollsIn}): a first Yuletide on a haunted Pokemon costs the first step.
     */
    public synchronized Outcome haunt(UUID operationId, UUID playerId, UUID pokemonId, long expectedWalletRevision, EventFamily family) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(pokemonId);
        Objects.requireNonNull(family);
        String fingerprint = (family == EventFamily.HAUNTING ? "HAUNT|" : "EVENT_POWER|" + family.id() + "|") + playerId + "|" + pokemonId + "|" + expectedWalletRevision;
        return run(operationId, fingerprint, () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var held = loadHaunting(pokemonId);
            int rolls = held.map(record -> EventFamily.rollsIn(family, record.hauntingId(), record.rolls())).orElse(0);
            var cost = Map.of(family.currency(), family.cost(rolls));
            var after = before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            var drawn = family.roll(Hauntings.seed(operationId, pokemonId));
            try (var statement = db.prepareStatement("INSERT INTO hauntings(pokemon_id, haunting_id, rolls, operation_id, updated_at) VALUES(?, ?, ?, ?, ?)"
                    + " ON CONFLICT(pokemon_id) DO UPDATE SET haunting_id = excluded.haunting_id, rolls = excluded.rolls,"
                    + " operation_id = excluded.operation_id, updated_at = excluded.updated_at")) {
                statement.setString(1, pokemonId.toString());
                statement.setString(2, drawn.id());
                statement.setInt(3, rolls + 1);
                statement.setString(4, operationId.toString());
                statement.setLong(5, options.clock().millis());
                statement.executeUpdate();
            }
            var next = profile.bumped();
            updateProfile(next, profile.revision());
            saveWallet(playerId, before, after);
            return new Fresh(Kind.HAUNT, playerId, pokemonId, next, after, cost, 0).moved(cost, Map.of(), drawn.id());
        });
    }

    // ---- imprints: prestige traits, several per Pokemon (docs/IMPRINTS-DESIGN.md) ---------------------------------------

    /** Mixed into the seed so an Imprint roll never shares a draw with a Haunting or any other roll made under the same operation ID. */
    private static final long IMPRINT_SEED_SALT = 0x1F3D5B79A2C4E680L;

    /** The Imprints this Pokemon holds, by slot. Empty before its first prestige. */
    public synchronized List<ImprintSlot> imprints(UUID pokemonId) {
        return read(() -> loadImprints(pokemonId));
    }

    /** Every Pokemon that holds Imprints, for the battle payload and the guide: one small query. */
    public synchronized Map<UUID, List<ImprintSlot>> imprintedPokemon() {
        return read(() -> {
            var out = new LinkedHashMap<UUID, List<ImprintSlot>>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery(
                    "SELECT pokemon_id, slot_id, imprint_id, tier, rolled_value, definition_version, pity_misses FROM imprints ORDER BY pokemon_id, slot_id")) {
                while (rows.next()) {
                    out.computeIfAbsent(UUID.fromString(rows.getString(1)), id -> new ArrayList<>()).add(imprintOf(rows, 2));
                }
            }
            return out;
        });
    }

    private static ImprintSlot imprintOf(ResultSet rows, int first) throws SQLException {
        return new ImprintSlot(rows.getString(first), rows.getString(first + 1), rows.getInt(first + 2), rows.getInt(first + 3),
                rows.getInt(first + 4), rows.getInt(first + 5));
    }

    private List<ImprintSlot> loadImprints(UUID pokemonId) throws SQLException {
        var out = new ArrayList<ImprintSlot>();
        try (var statement = db.prepareStatement("SELECT pokemon_id, slot_id, imprint_id, tier, rolled_value, definition_version, pity_misses"
                + " FROM imprints WHERE pokemon_id = ? ORDER BY slot_id")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) out.add(imprintOf(rows, 2));
            }
        }
        return out;
    }

    /** Replaces every Imprint row of a Pokemon with {@code slots}, inside the caller's transaction. */
    private void saveImprints(UUID pokemonId, List<ImprintSlot> slots, UUID operationId) throws SQLException {
        try (var delete = db.prepareStatement("DELETE FROM imprints WHERE pokemon_id = ?")) {
            delete.setString(1, pokemonId.toString());
            delete.executeUpdate();
        }
        try (var insert = db.prepareStatement("INSERT INTO imprints(pokemon_id, slot_id, imprint_id, tier, rolled_value, definition_version,"
                + " pity_misses, operation_id, updated_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (var slot : slots) {
                insert.setString(1, pokemonId.toString());
                insert.setString(2, slot.slotId());
                insert.setString(3, slot.imprintId());
                insert.setInt(4, slot.tier());
                insert.setInt(5, slot.rolledValue());
                insert.setInt(6, slot.definitionVersion());
                insert.setInt(7, slot.pityMisses());
                insert.setString(8, operationId.toString());
                insert.setLong(9, options.clock().millis());
                insert.executeUpdate();
            }
        }
    }

    private static RandomGenerator imprintRandom(UUID operationId, UUID pokemonId) {
        return new SplittableRandom(Hauntings.seed(operationId, pokemonId) ^ IMPRINT_SEED_SALT);
    }

    /**
     * The free Imprint a prestige grants when it unlocks a new slot (ranks 1, 3, 6 and 10), rolled at that rank's tier ceiling. Server-driven: no
     * player or wallet. In one transaction: the Pokemon must have a profile, the Imprint is drawn from a seed made of the operation ID and the
     * Pokemon (so a retry lands on the same one) and recorded, and the profile revision advances so every cache of it refreshes. A rank that unlocks
     * nothing, or whose slot is already filled (a second operation for the same prestige), is refused with {@code NOTHING_TO_GRANT} and changes nothing.
     * The caller passes the prestige rank it just read from the Pokemon; the operation does not know where it comes from.
     */
    public synchronized Outcome grantImprint(UUID operationId, UUID pokemonId, int newPrestigeRank) {
        Objects.requireNonNull(pokemonId);
        return run(operationId, "IMPRINT_GRANT|" + pokemonId + "|" + newPrestigeRank, () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var held = loadImprints(pokemonId);
            var granted = imprintRules.grantOnPrestige(newPrestigeRank, held, imprintRandom(operationId, pokemonId)).orElseThrow(
                    () -> new CraftException(CraftException.Reason.NOTHING_TO_GRANT, "Prestige rank " + newPrestigeRank + " grants no new Imprint"));
            var next = new ArrayList<>(held);
            next.add(granted);
            next.sort(Comparator.comparingInt(ImprintSlot::index));
            imprintRules.validate(newPrestigeRank, next);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveImprints(pokemonId, next, operationId);
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            return new Fresh(Kind.GRANT_IMPRINT, null, pokemonId, bumped, null, Map.of(), 0).moved(Map.of(), Map.of(),
                    granted.imprintId() + " tier " + granted.tier());
        });
    }

    /**
     * Rerolls every Imprint of a Pokemon except an optionally locked one, for Imprint Shards: two per tier of its ceiling, doubled to lock one. In one
     * transaction: the Pokemon must have a profile and Imprints, the wallet revision the caller saw must still hold, the shards are debited, the new
     * Imprints are drawn from a seed made of the operation ID and the Pokemon (a retry lands on the same set) and recorded, and the profile revision
     * advances. A refusal (no Imprint, nothing to lock, too few shards) changes nothing and costs nothing. Craft locks and ownership are checked by the
     * caller; read the result with {@link #imprints}.
     *
     * @param lockedSlotId the one slot to keep as it is, or null
     */
    public synchronized Outcome rerollImprints(UUID operationId, UUID playerId, UUID pokemonId, int prestigeRank, String lockedSlotId,
                                               long expectedWalletRevision) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(pokemonId);
        String fingerprint = "IMPRINT_REROLL|" + playerId + "|" + pokemonId + "|" + prestigeRank + "|" + (lockedSlotId == null ? "" : lockedSlotId)
                + "|" + expectedWalletRevision;
        return run(operationId, fingerprint, () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var rolled = imprintRules.reroll(prestigeRank, loadImprints(pokemonId), lockedSlotId, imprintRandom(operationId, pokemonId));
            imprintRules.validate(prestigeRank, rolled.slots());
            var cost = Map.of(MaterialId.IMPRINT_SHARD, rolled.cost());
            var after = before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveImprints(pokemonId, rolled.slots(), operationId);
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            saveWallet(playerId, before, after);
            return new Fresh(Kind.REROLL_IMPRINTS, playerId, pokemonId, bumped, after, cost, 0).moved(cost, Map.of(),
                    rolled.pitySlots().isEmpty() ? "" : "pity " + String.join(",", rolled.pitySlots()));
        });
    }

    // ---- stars: crafted stars set in a Pokemon's constellation sockets (Season Design Bible, "Stars") ----------------------

    /** Mixed into the seed so a corruption never shares a draw with an Imprint roll or a Haunting made under the same operation ID. */
    private static final long STAR_SEED_SALT = 0x6B8E1D3F57A92C04L;

    /** The seed source a caller uses to corrupt a star that is still an item, so a retried operation lands on the same outcome. */
    public static RandomGenerator starRandom(UUID operationId, UUID subjectId) {
        return new SplittableRandom(Hauntings.seed(operationId, subjectId) ^ STAR_SEED_SALT);
    }

    public StarRules starRules() { return starRules; }

    /** The stars set in this Pokemon's sockets. Empty before it has any. */
    public synchronized StarLayout stars(UUID pokemonId) {
        return read(() -> loadStars(pokemonId));
    }

    /** Every Pokemon that has stars set, for the battle payload and the guide: one small query. */
    public synchronized Map<UUID, StarLayout> starredPokemon() {
        return read(() -> {
            var grouped = new LinkedHashMap<UUID, Map<StarSocket, Star>>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery(
                    "SELECT pokemon_id, socket, star_id, corruption, variant_id FROM stars ORDER BY pokemon_id, socket")) {
                while (rows.next()) {
                    grouped.computeIfAbsent(UUID.fromString(rows.getString(1)), id -> new EnumMap<>(StarSocket.class))
                            .put(StarSocket.parse(rows.getString(2)), starOf(rows, 3));
                }
            }
            var out = new LinkedHashMap<UUID, StarLayout>();
            grouped.forEach((id, map) -> out.put(id, new StarLayout(map)));
            return out;
        });
    }

    private static Star starOf(ResultSet rows, int first) throws SQLException {
        String corruption = rows.getString(first + 1);
        return new Star(rows.getString(first), corruption == null ? null : Corruption.valueOf(corruption.toUpperCase(java.util.Locale.ROOT)),
                rows.getString(first + 2));
    }

    private StarLayout loadStars(UUID pokemonId) throws SQLException {
        var map = new EnumMap<StarSocket, Star>(StarSocket.class);
        try (var statement = db.prepareStatement("SELECT socket, star_id, corruption, variant_id FROM stars WHERE pokemon_id = ?")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) map.put(StarSocket.parse(rows.getString(1)), starOf(rows, 2));
            }
        }
        return new StarLayout(map);
    }

    /** Replaces every star row of a Pokemon with {@code layout}, inside the caller's transaction. */
    private void saveStars(UUID pokemonId, StarLayout layout, UUID operationId) throws SQLException {
        try (var delete = db.prepareStatement("DELETE FROM stars WHERE pokemon_id = ?")) {
            delete.setString(1, pokemonId.toString());
            delete.executeUpdate();
        }
        try (var insert = db.prepareStatement("INSERT INTO stars(pokemon_id, socket, star_id, corruption, variant_id, definition_version,"
                + " operation_id, updated_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (var entry : layout.stars().entrySet()) {
                insert.setString(1, pokemonId.toString());
                insert.setString(2, entry.getKey().id());
                insert.setString(3, entry.getValue().definitionId());
                insert.setString(4, entry.getValue().corruption() == null ? null : entry.getValue().corruption().id());
                insert.setString(5, entry.getValue().variantId());
                insert.setInt(6, starRules.catalogVersion());
                insert.setString(7, operationId.toString());
                insert.setLong(8, options.clock().millis());
                insert.executeUpdate();
            }
        }
    }

    /**
     * Sets a star into the socket its kind fits. Server-driven for the item it came from: the caller has already taken the star item from the
     * player. In one transaction: the Pokemon must have a profile, the socket must be open at {@code prestigeRank} and free of a working star,
     * and the profile revision advances. A refusal changes nothing, so the caller gives the item back.
     */
    public synchronized Outcome placeStar(UUID operationId, UUID pokemonId, int prestigeRank, Star star) {
        Objects.requireNonNull(pokemonId);
        Objects.requireNonNull(star);
        String fingerprint = "STAR_PLACE|" + pokemonId + "|" + prestigeRank + "|" + star.definitionId() + "|" + star.corruption() + "|" + star.variantId();
        return run(operationId, fingerprint, () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var next = starRules.place(prestigeRank, loadStars(pokemonId), star);
            starRules.validate(prestigeRank, next);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveStars(pokemonId, next, operationId);
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            return new Fresh(Kind.PLACE_STAR, null, pokemonId, bumped, null, Map.of(), 0).moved(Map.of(), Map.of(), star.definitionId());
        });
    }

    /** Pries the star out of a socket. The star is destroyed: nothing comes back, and the socket is empty. */
    public synchronized Outcome pryStar(UUID operationId, UUID pokemonId, StarSocket socket) {
        Objects.requireNonNull(pokemonId);
        Objects.requireNonNull(socket);
        return run(operationId, "STAR_PRY|" + pokemonId + "|" + socket.id(), () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var held = loadStars(pokemonId);
            var next = starRules.pry(held, socket);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveStars(pokemonId, next, operationId);
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            return new Fresh(Kind.PRY_STAR, null, pokemonId, bumped, null, Map.of(), 0).moved(Map.of(), Map.of(), held.get(socket).definitionId());
        });
    }

    /** The id of the star item a mint with this operation ID makes, so the caller (and a replay) knows it without asking the store. */
    public static UUID starItemId(UUID operationId) {
        return UUID.nameUUIDFromBytes(("star_item|" + operationId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * Records a new star item in the ledger: one unused row for {@link #starItemId}. The caller then hands the player the item; a crash in between
     * leaves an unclaimed row that nobody holds and that harms nothing. Idempotent per operation ID.
     */
    public synchronized Outcome mintStarItem(UUID operationId, String starId) {
        Objects.requireNonNull(starId);
        starRules.star(starId);                                                    // an unknown star is refused before anything is written
        return run(operationId, "STAR_MINT|" + starId, () -> {
            try (var insert = db.prepareStatement("INSERT INTO star_items(item_id, star_id, state, minted_operation, created_at) VALUES(?, ?, 'minted', ?, ?)")) {
                insert.setString(1, starItemId(operationId).toString());
                insert.setString(2, starId);
                insert.setString(3, operationId.toString());
                insert.setLong(4, options.clock().millis());
                insert.executeUpdate();
            }
            return new Fresh(Kind.MINT_STAR, null, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), starId);
        });
    }

    /**
     * Crafts a star at the crafting table. The cores are the voucher items in the grid, so they come out of those batches and not out of the
     * wallet: {@code batches} is how many units each batch gives up, and together they must be exactly the star's cost. A batch that is unknown,
     * is not Star Cores or has too few units outstanding (a duplicated or already deposited stack) refuses the whole craft. The star's ledger row
     * for {@link #starItemId} is written in the same transaction. Idempotent per operation ID.
     */
    public synchronized Outcome craftStarItem(UUID operationId, UUID playerId, String playerName, String starId, Map<UUID, Long> batches) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(playerName);
        Objects.requireNonNull(starId);
        long cores = starRules.craftCores(starId);                                 // an unknown star is refused before anything is written
        var taken = new TreeMap<>(batches);
        if (taken.values().stream().anyMatch(units -> units < 1) || taken.values().stream().mapToLong(Long::longValue).sum() != cores)
            throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "That star takes " + cores + " Star Cores");
        return run(operationId, "STAR_CRAFT|" + playerId + "|" + starId + "|" + taken, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            burnVouchers(taken, MaterialId.STAR_CORE, "Star Cores");
            try (var insert = db.prepareStatement("INSERT INTO star_items(item_id, star_id, state, minted_operation, created_at) VALUES(?, ?, 'minted', ?, ?)")) {
                insert.setString(1, starItemId(operationId).toString());
                insert.setString(2, starId);
                insert.setString(3, operationId.toString());
                insert.setLong(4, options.clock().millis());
                insert.executeUpdate();
            }
            writeStarBook(playerId, starId);
            try (var first = db.prepareStatement("INSERT OR IGNORE INTO star_firsts(star_id, player_id, player_name, found_at) VALUES(?, ?, ?, ?)")) {
                first.setString(1, starId);
                first.setString(2, playerId.toString());
                first.setString(3, playerName);
                first.setLong(4, options.clock().millis());
                first.executeUpdate();
            }
            var spent = Map.of(MaterialId.STAR_CORE, cores);
            return new Fresh(Kind.CRAFT_STAR, playerId, null, null, loadWallet(playerId), spent, 0).moved(spent, Map.of(), starId);
        });
    }

    /**
     * Takes units out of voucher batches of one material: the items a player hands over. Only for use inside an operation, so a refusal (an
     * unknown batch, another material, or units already spent by a copy of the stack) rolls back every batch taken before it.
     */
    private void burnVouchers(Map<UUID, Long> taken, MaterialId material, String name) throws SQLException {
        for (var entry : taken.entrySet()) {
            var batch = loadVoucher(entry.getKey()).orElseThrow(() -> new StoreException(Code.UNKNOWN_VOUCHER, "No such voucher batch"));
            if (batch.material() != material)
                throw new CraftException(CraftException.Reason.INSUFFICIENT_FUNDS, "That voucher is not " + name);
            if (batch.outstanding() < entry.getValue())
                throw new CraftException(CraftException.Reason.INSUFFICIENT_FUNDS, "Those " + name + " were already used");
            try (var update = db.prepareStatement("UPDATE vouchers SET outstanding = outstanding - ? WHERE batch_id = ?")) {
                update.setLong(1, entry.getValue());
                update.setString(2, entry.getKey().toString());
                update.executeUpdate();
            }
        }
    }

    /** Adds a star to a player's book. Only for use inside an operation, so the finding commits with what earned it. */
    private void writeStarBook(UUID playerId, String starId) throws SQLException {
        try (var insert = db.prepareStatement("INSERT OR IGNORE INTO star_book(player_id, star_id, found_at) VALUES(?, ?, ?)")) {
            insert.setString(1, playerId.toString());
            insert.setString(2, starId);
            insert.setLong(3, options.clock().millis());
            insert.executeUpdate();
        }
    }

    /** The stars in a player's book: the ones they have crafted or set. */
    public synchronized Set<String> starBook(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT star_id FROM star_book WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                var found = new java.util.HashSet<String>();
                try (var rows = statement.executeQuery()) { while (rows.next()) found.add(rows.getString(1)); }
                return Set.copyOf(found);
            }
        });
    }

    /** Who made a star first. The name is kept as it was then. */
    public record FirstFound(UUID playerId, String playerName) {}

    /** The first crafter of every star anyone has made, by star id. */
    public synchronized Map<String, FirstFound> starFirsts() {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT star_id, player_id, player_name FROM star_firsts")) {
                var firsts = new java.util.HashMap<String, FirstFound>();
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) firsts.put(rows.getString(1), new FirstFound(UUID.fromString(rows.getString(2)), rows.getString(3)));
                }
                return Map.copyOf(firsts);
            }
        });
    }

    /** The star a ledger row stands for, or empty when the item id is unknown or already used (an unknown id is a forgery or a copy). */
    public synchronized java.util.Optional<String> unusedStarItem(UUID itemId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT star_id FROM star_items WHERE item_id = ? AND state = 'minted'")) {
                statement.setString(1, itemId.toString());
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? java.util.Optional.of(rows.getString(1)) : java.util.Optional.<String>empty();
                }
            }
        });
    }

    /**
     * Sets the star a ledger row stands for into its socket, and marks the row used, in one transaction. A refusal (socket closed or filled, the
     * Pokemon not prestiged) changes nothing and leaves the row unused, so the caller keeps the item. A row that is unknown or already used is refused
     * with STAR_ITEM_SPENT: that is how a duplicated item is stopped. The caller removes the item from the inventory after this returns.
     */
    public synchronized Outcome placeStarItem(UUID operationId, UUID playerId, UUID itemId, UUID pokemonId, int prestigeRank) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(itemId);
        Objects.requireNonNull(pokemonId);
        return run(operationId, "STAR_PLACE_ITEM|" + playerId + "|" + itemId + "|" + pokemonId + "|" + prestigeRank, () -> {
            String starId;
            try (var statement = db.prepareStatement("SELECT star_id FROM star_items WHERE item_id = ? AND state = 'minted'")) {
                statement.setString(1, itemId.toString());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) throw new CraftException(CraftException.Reason.STAR_ITEM_SPENT, "This star item was already used or is not real");
                    starId = rows.getString(1);
                }
            }
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var star = Star.plain(starId);
            var next = starRules.place(prestigeRank, loadStars(pokemonId), star);
            starRules.validate(prestigeRank, next);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveStars(pokemonId, next, operationId);
            try (var used = db.prepareStatement("UPDATE star_items SET state = 'used', used_on = ?, used_at = ? WHERE item_id = ? AND state = 'minted'")) {
                used.setString(1, pokemonId.toString());
                used.setLong(2, options.clock().millis());
                used.setString(3, itemId.toString());
                if (used.executeUpdate() != 1) throw new CraftException(CraftException.Reason.STAR_ITEM_SPENT, "This star item was already used");
            }
            writeStarBook(playerId, starId);                                        // setting one is finding it, though never a first
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            return new Fresh(Kind.PLACE_STAR, null, pokemonId, bumped, null, Map.of(), 0).moved(Map.of(), Map.of(), starId);
        });
    }

    /**
     * Corrupts the star set in a socket, once, for one Voidglass from the player's wallet. In one transaction the Voidglass is debited (too few
     * refuses and costs nothing), the outcome is drawn from a seed made of the operation ID and the Pokemon (a retry lands on the same result) and
     * recorded; a destroyed star stays in the socket as a husk. Read the result with {@link #stars}.
     */
    public synchronized Outcome corruptStar(UUID operationId, UUID playerId, UUID pokemonId, int prestigeRank, StarSocket socket) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(pokemonId);
        Objects.requireNonNull(socket);
        return run(operationId, "STAR_CORRUPT|" + playerId + "|" + pokemonId + "|" + socket.id(), () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            var held = loadStars(pokemonId);
            var star = held.get(socket);
            if (star == null) throw new CraftException(CraftException.Reason.STAR_SOCKET_EMPTY, "The " + socket.id() + " socket is empty");
            var result = starRules.corrupt(star, starRandom(operationId, pokemonId));
            var next = held.with(socket, result.star());
            starRules.validate(prestigeRank, next);
            var before = loadWallet(playerId);
            var cost = Map.of(MaterialId.VOIDGLASS, 1L);
            var after = before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveStars(pokemonId, next, operationId);
            var bumped = profile.bumped();
            updateProfile(bumped, profile.revision());
            saveWallet(playerId, before, after);
            return new Fresh(Kind.CORRUPT_STAR, playerId, pokemonId, bumped, after, cost, 0).moved(cost, Map.of(),
                    star.definitionId() + " " + result.outcome().id());
        });
    }

    // ---- Route Charters ------------------------------------------------------------------------------------

    /** A saved Charter. {@code revision} goes up with every change, so a confirm can name the Charter it showed. */
    public record CharterRecord(UUID id, Charter charter, String state, int revision) {
        public boolean held() { return state.equals("held"); }
    }

    /** The id of the Charter a mint with this operation ID makes, so the caller (and a replay) knows it without asking the store. */
    public static UUID charterId(UUID operationId) {
        return UUID.nameUUIDFromBytes(("charter|" + operationId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public synchronized Optional<CharterRecord> charter(UUID charterId) { return read(() -> loadCharter(charterId)); }

    public CharterRules charterRules() { return charterRules; }

    /** Rolls a new Charter. The caller then hands out the item; a crash in between leaves a row nobody holds. Idempotent per operation ID. */
    public synchronized Outcome mintCharter(UUID operationId, String type, int tier) {
        Objects.requireNonNull(type);
        var id = charterId(operationId);
        var charter = charterRules.roll(type, tier, charterRandom(operationId, id));   // a bad type or tier is refused before any write
        return run(operationId, "CHARTER_MINT|" + type + "|" + tier, () -> {
            insertCharter(id, charter, operationId);
            return new Fresh(Kind.MINT_CHARTER, null, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), type + " " + tier);
        });
    }

    private void insertCharter(UUID id, Charter charter, UUID operationId) throws SQLException {
        try (var insert = db.prepareStatement("""
                INSERT INTO charters(charter_id, type, tier, modifiers, state, revision, operation_id, created_at, updated_at)
                VALUES(?, ?, ?, ?, 'held', 1, ?, ?, ?)""")) {
            insert.setString(1, id.toString());
            insert.setString(2, charter.type());
            insert.setInt(3, charter.tier());
            insert.setString(4, encodeModifiers(charter));
            insert.setString(5, operationId.toString());
            insert.setLong(6, options.clock().millis());
            insert.setLong(7, options.clock().millis());
            insert.executeUpdate();
        }
    }

    /**
     * What the boss of a Charter run drops: a new Charter of any type, a tier above the run's ({@link CharterRules#bossDropTier}), and {@link CharterRules#CANDY_PERCENT} times in a
     * hundred a Cosmic Candy. One commit: the Charter waits among those to be handed over ({@link #atlasReturning}) and the candy among the
     * vouchers ({@link #undeliveredVouchers}), so a crash or a full inventory loses neither. The caller passes one operation ID for each Charter
     * run, which makes a second call change nothing. The candy is in the outcome's cost map when there was one.
     */
    public synchronized Outcome payBossSpoils(UUID operationId, UUID playerId, int runTier) {
        Objects.requireNonNull(playerId);
        int tier = CharterRules.bossDropTier(runTier);
        var id = charterId(operationId);
        var random = charterRandom(operationId, id);
        var type = com.cobbleascend.domain.Rules.TYPES.stream().sorted().toList().get(random.nextInt(com.cobbleascend.domain.Rules.TYPES.size()));
        var charter = charterRules.roll(type, tier, random);
        boolean candy = random.nextInt(100) < CharterRules.CANDY_PERCENT;
        return run(operationId, "BOSS_SPOILS|" + playerId + "|" + tier, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            insertCharter(id, charter, operationId);
            insertWaiting(id, playerId, "boss");
            var gained = candy ? Map.of(MaterialId.COSMIC_CANDY, 1L) : Map.<MaterialId, Long>of();
            if (candy) insertVoucher(rewardBatchId(operationId, MaterialId.COSMIC_CANDY), playerId, MaterialId.COSMIC_CANDY, 1);
            return new Fresh(Kind.BOSS_SPOILS, playerId, null, null, null, gained, 0).moved(Map.of(), gained, type + " " + tier);
        });
    }

    /**
     * What a finished map pays: a new Charter of any type, of the map's own tier, waiting to be handed over. The caller passes one operation ID for
     * each Charter run, other than the boss's, so a run can pay both and neither twice.
     */
    public synchronized Outcome payMapCharter(UUID operationId, UUID playerId, int tier) {
        Objects.requireNonNull(playerId);
        var id = charterId(operationId);
        var random = charterRandom(operationId, id);
        var type = com.cobbleascend.domain.Rules.TYPES.stream().sorted().toList().get(random.nextInt(com.cobbleascend.domain.Rules.TYPES.size()));
        var charter = charterRules.roll(type, tier, random);
        return run(operationId, "MAP_CHARTER|" + playerId + "|" + tier, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            insertCharter(id, charter, operationId);
            insertWaiting(id, playerId, "map");
            return new Fresh(Kind.MAP_CHARTER, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), type + " " + tier);
        });
    }

    /** Puts a new Charter among those to be handed over ({@link #atlasReturning}); {@code from} says where it came from. */
    private void insertWaiting(UUID id, UUID playerId, String from) throws SQLException {
        try (var insert = db.prepareStatement("INSERT INTO atlas_portals(charter_id, player_id, star_id, state, opened_at) VALUES(?, ?, ?, 'returning', ?)")) {
            insert.setString(1, id.toString());
            insert.setString(2, playerId.toString());
            insert.setString(3, from);
            insert.setLong(4, options.clock().millis());
            insert.executeUpdate();
        }
    }

    /**
     * The Route Charter a player's first celestial boss leaves them: tier 1, of any type, waiting to be handed over. The operation ID is made from
     * the player alone, so it happens once however many bosses they beat, and whether a boss or a person hands it over. A type the player has
     * chosen for it counts when it is paid.
     */
    public synchronized Outcome payFirstCharter(UUID playerId) {
        Objects.requireNonNull(playerId);
        var operationId = UUID.nameUUIDFromBytes(("first-charter|" + playerId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var id = charterId(operationId);
        var random = charterRandom(operationId, id);
        var any = com.cobbleascend.domain.Rules.TYPES.stream().sorted().toList().get(random.nextInt(com.cobbleascend.domain.Rules.TYPES.size()));
        var chosen = savedCharterType(playerId);
        var type = chosen != null && com.cobbleascend.domain.Rules.TYPES.contains(chosen) ? chosen : any;
        var charter = charterRules.roll(type, 1, random);
        return run(operationId, "FIRST_CHARTER|" + playerId, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            insertCharter(id, charter, operationId);
            insertWaiting(id, playerId, "first");
            return new Fresh(Kind.FIRST_CHARTER, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), type + " 1");
        });
    }

    // --- al-atlas: the Atlas's part of a season (rows: AtlasSeasonTable) -----------------------------------

    /** The type the player chose for their first Charter, or null. */
    private String savedCharterType(UUID playerId) {
        String type = seasonChoice(playerId, FIRST_CHARTER_CHOICE);
        return type.isEmpty() ? null : type;
    }

    /** Whether the player's first Charter was paid, by whichever way. */
    public synchronized boolean firstCharterPaid(UUID playerId) {
        return read(() -> lookupOperation(UUID.nameUUIDFromBytes(("first-charter|" + playerId).getBytes(StandardCharsets.UTF_8)))) != null;
    }

    /** Small things noted once per player, such as having stood on an island. They pay nothing. */
    public synchronized Set<String> marks(UUID playerId) { return read(() -> atlasSeason.marks(playerId)); }

    /** Notes one; true when it is new. */
    public synchronized boolean mark(UUID playerId, String mark) {
        if (mark == null || !mark.matches("[a-z0-9_:-]{1,64}")) throw new IllegalArgumentException("Not a mark: " + mark);
        return transaction(() -> atlasSeason.mark(Objects.requireNonNull(playerId), mark));
    }

    /** The most Star Cores meteors ever pay one player below the last level cap. */
    public static final int EARLY_CORES = 8;

    /**
     * What a meteor pays someone who has not reached the last level cap: one Star Core, {@link #EARLY_CORES} times ever, when they took a real part or
     * when it is the first meteor they helped with. {@code encounter} and {@code rewardKind} are those its full payment would have, so that nobody is
     * paid both for one meteor.
     *
     * @return {@code EARLY}, {@code EARLY_FULL} (a real part, but all of them are used up), {@code TOO_SMALL}, or {@code ALREADY_GRANTED} when it was
     *         paid in full before; a repeat gives the first answer
     */
    public synchronized String payEarlyCore(UUID encounter, String rewardKind, UUID playerId, boolean part) {
        var operationId = earlyOperation(encounter, playerId);
        if (read(() -> lookupOperation(EncounterRewards.operationId(encounter.toString(), playerId, rewardKind))) != null) return "ALREADY_GRANTED";
        run(operationId, "EARLY_CORE|" + encounter + "|" + playerId, () -> {
            boolean counts = part || atlasSeason.early(playerId, (String) null) == 0;
            var answer = !counts ? "TOO_SMALL" : atlasSeason.early(playerId, "EARLY") < EARLY_CORES ? "EARLY" : "EARLY_FULL";
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            atlasSeason.early(operationId, playerId, answer);
            var gained = answer.equals("EARLY") ? Map.of(MaterialId.STAR_CORE, 1L) : Map.<MaterialId, Long>of();
            if (!gained.isEmpty()) insertVoucher(rewardBatchId(operationId, MaterialId.STAR_CORE), playerId, MaterialId.STAR_CORE, 1);
            return new Fresh(Kind.EARLY_CORE, playerId, null, null, null, gained, 0).moved(Map.of(), gained, answer);
        });
        return read(() -> atlasSeason.early(operationId));
    }

    private static UUID earlyOperation(UUID encounter, UUID playerId) {
        return UUID.nameUUIDFromBytes(("early-core|" + encounter + "|" + playerId).getBytes(StandardCharsets.UTF_8));
    }

    /** What this meteor paid the player early ({@link #payEarlyCore}), or null when it did not. */
    public synchronized String earlyAnswer(UUID encounter, UUID playerId) { return read(() -> atlasSeason.early(earlyOperation(encounter, playerId))); }

    /** How many early Star Cores a player has had. */
    public synchronized int earlyCores(UUID playerId) { return read(() -> atlasSeason.early(playerId, "EARLY")); }

    /** A player's torn Charter: what is on it, settled the first time it is opened, how much was caught there, and whether it is finished for good. */
    public record Torn(int number, String contents, int caught, boolean finished) {}

    public synchronized Optional<Torn> torn(UUID playerId, int number) { return read(() -> Optional.ofNullable(atlasSeason.torn(playerId, number))); }

    /** Saves what a torn Charter holds, unless something is saved already; that is what comes back, so nobody can roll twice. */
    public synchronized Torn rollTorn(UUID playerId, int number, String contents) {
        Objects.requireNonNull(contents);
        return transaction(() -> {
            var there = atlasSeason.torn(playerId, number);
            if (there != null) return there;
            var fresh = new Torn(number, contents, 0, false);
            atlasSeason.torn(playerId, fresh);
            return fresh;
        });
    }

    /** Notes a catch on a torn Charter; false when its {@code limit} was used already. */
    public synchronized boolean tornCaught(UUID playerId, int number, int limit) {
        return transaction(() -> {
            var there = atlasSeason.torn(playerId, number);
            if (there == null || there.finished() || there.caught() >= limit) return false;
            atlasSeason.torn(playerId, new Torn(number, there.contents(), there.caught() + 1, false));
            return true;
        });
    }

    /** Ends a torn Charter for good. It is one operation for the player and the number, so what hangs on it is paid once, whatever is reset later. */
    public synchronized Outcome finishTorn(UUID playerId, int number) {
        return run(UUID.nameUUIDFromBytes(("torn-charter|" + playerId + "|" + number).getBytes(StandardCharsets.UTF_8)), "TORN_CHARTER|" + playerId + "|" + number, () -> {
            var there = atlasSeason.torn(playerId, number);
            if (there == null) throw new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "That torn Charter was never opened");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            atlasSeason.torn(playerId, new Torn(number, there.contents(), there.caught(), true));
            return new Fresh(Kind.TORN_CHARTER, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), String.valueOf(number));
        });
    }

    /** For an operator: the torn Charter is as if never opened. What finishing it paid is not paid again. */
    public synchronized boolean resetTorn(UUID playerId, int number) { return transaction(() -> atlasSeason.forgetTorn(playerId, number)); }

    // --- end of al-atlas -----------------------------------------------------------------------------------

    /**
     * What a celestial boss drops for one player: {@code percent} times in a hundred a tier 1 Route Charter of any
     * type, waiting to be handed over; otherwise nothing, and empty. The caller passes one operation ID for each boss and player. The ID and the
     * store's secret settle the roll, so a second call finds the same answer.
     */
    public synchronized Optional<Outcome> payCelestialCharter(UUID operationId, UUID playerId, int percent) {
        Objects.requireNonNull(playerId);
        var id = charterId(operationId);
        var random = charterRandom(operationId, id);
        if (random.nextInt(100) >= percent) return Optional.empty();
        var type = com.cobbleascend.domain.Rules.TYPES.stream().sorted().toList().get(random.nextInt(com.cobbleascend.domain.Rules.TYPES.size()));
        var charter = charterRules.roll(type, 1, random);
        return Optional.of(run(operationId, "CELESTIAL_CHARTER|" + playerId, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            insertCharter(id, charter, operationId);
            insertWaiting(id, playerId, "celestial");
            return new Fresh(Kind.CELESTIAL_CHARTER, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), type + " 1");
        }));
    }

    /**
     * The Charter materials a celestial boss drops for one player ({@link com.cobbleascend.domain.v1.CharterDrops#celestial}), waiting among the
     * vouchers to be handed over. The caller passes one operation ID for each boss and player, which settles the roll with the store's secret.
     */
    public synchronized Outcome payCelestialMaterials(UUID operationId, UUID playerId, com.cobbleascend.domain.v1.MeteorRewards.Size size) {
        Objects.requireNonNull(playerId);
        var drops = com.cobbleascend.domain.v1.CharterDrops.celestial(size, charterRandom(operationId, operationId));
        return run(operationId, "CELESTIAL_MATERIALS|" + playerId + "|" + size.id(), () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            for (var drop : drops.entrySet()) insertVoucher(rewardBatchId(operationId, drop.getKey()), playerId, drop.getKey(), drop.getValue());
            return new Fresh(Kind.CELESTIAL_MATERIALS, playerId, null, null, null, drops, 0).moved(Map.of(), drops, size.id());
        });
    }

    /**
     * What one chest of an expedition's place holds for one player's Charters ({@link com.cobbleascend.domain.v1.CharterDrops#place}): materials, and
     * from a vault now and then a tier 1 Route Charter of one of {@code types}. Empty when it holds nothing. One commit, and everything waits to be
     * handed over. The caller passes one operation ID for each chest and player, which settles the roll with the store's secret: asking again
     * finds the same answer and pays nothing more. The outcome's detail is the Charter's type, or empty.
     */
    public synchronized Optional<Outcome> payPlaceChest(UUID operationId, UUID playerId, com.cobbleascend.domain.v1.CharterDrops.PlaceChest chest, java.util.List<String> types) {
        Objects.requireNonNull(playerId);
        var random = charterRandom(operationId, operationId);
        var drops = com.cobbleascend.domain.v1.CharterDrops.place(chest, random);
        boolean found = chest == com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT && !types.isEmpty()
                && random.nextInt(100) < com.cobbleascend.domain.v1.CharterDrops.VAULT_CHARTER_PERCENT;
        if (drops.isEmpty() && !found) return Optional.empty();
        var id = charterId(operationId);
        var type = found ? types.get(random.nextInt(types.size())) : "";
        var charter = found ? charterRules.roll(type, 1, random) : null;
        return Optional.of(run(operationId, "PLACE_CHEST|" + playerId + "|" + chest, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            for (var drop : drops.entrySet()) insertVoucher(rewardBatchId(operationId, drop.getKey()), playerId, drop.getKey(), drop.getValue());
            if (found) {
                insertCharter(id, charter, operationId);
                insertWaiting(id, playerId, "place");
            }
            return new Fresh(Kind.PLACE_CHEST, playerId, null, null, null, drops, 0).moved(Map.of(), drops, type);
        }));
    }

    /** How many prestige reward boxes this player has been paid this UTC week. */
    public synchronized int prestigeBoxesThisWeek(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT used FROM prestige_boxes WHERE player_id = ? AND week = ?")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, com.cobbleascend.domain.v1.FieldResearch.utcWeek(options.clock().millis()));
                try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
            }
        });
    }

    /**
     * The reward box of one prestige ({@link com.cobbleascend.domain.v1.CharterDrops#prestigeBox}): empty when the player has had this week's, else
     * its materials wait among the vouchers. The operation ID is made from the Pokemon and the rank it reached, so each rank of a Pokemon pays one
     * box, whoever holds it. Server code only, once the prestige has happened.
     */
    public synchronized Optional<Outcome> payPrestigeBox(UUID playerId, UUID pokemonId, int rank) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(pokemonId);
        var operationId = UUID.nameUUIDFromBytes(("prestige-box|" + pokemonId + "|" + rank).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (prestigeBoxesThisWeek(playerId) >= com.cobbleascend.domain.v1.CharterDrops.BOXES_PER_WEEK) return Optional.empty();
        var drops = com.cobbleascend.domain.v1.CharterDrops.prestigeBox(charterRandom(operationId, operationId));
        return Optional.of(run(operationId, "PRESTIGE_BOX|" + pokemonId + "|" + rank, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            try (var count = db.prepareStatement("""
                    INSERT INTO prestige_boxes(player_id, week, used) VALUES(?, ?, 1)
                    ON CONFLICT(player_id, week) DO UPDATE SET used = used + 1""")) {
                count.setString(1, playerId.toString());
                count.setLong(2, com.cobbleascend.domain.v1.FieldResearch.utcWeek(options.clock().millis()));
                count.executeUpdate();
            }
            for (var drop : drops.entrySet()) insertVoucher(rewardBatchId(operationId, drop.getKey()), playerId, drop.getKey(), drop.getValue());
            return new Fresh(Kind.PRESTIGE_BOX, playerId, pokemonId, null, null, drops, 0).moved(Map.of(), drops, "rank " + rank);
        }));
    }

    /**
     * What a wild Pokemon beaten in a Charter's run drops: {@link CharterRules#SHARD_PERCENT} times in a hundred an Imprint Shard, which waits among
     * the vouchers ({@link #undeliveredVouchers}); otherwise nothing, and empty. The caller passes one operation ID for each wild. The ID and the
     * store's secret settle the roll, so a second call finds the same answer: a drop is not paid again, and a miss needs no record. A drop does not
     * wait for the disk: call {@link #saveNow} before anything is handed over.
     */
    public synchronized Optional<Outcome> payWildShard(UUID operationId, UUID playerId) {
        Objects.requireNonNull(playerId);
        if (charterRandom(operationId, operationId).nextInt(100) >= CharterRules.SHARD_PERCENT) return Optional.empty();
        return Optional.of(run(operationId, "WILD_SHARD|" + playerId, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            var gained = Map.of(MaterialId.IMPRINT_SHARD, 1L);
            insertVoucher(rewardBatchId(operationId, MaterialId.IMPRINT_SHARD), playerId, MaterialId.IMPRINT_SHARD, 1);
            return new Fresh(Kind.WILD_SHARD, playerId, null, null, null, gained, 0).moved(Map.of(), gained, "");
        }, true));
    }

    /** One Cosmic Candy out of the batch it came from. Only a committed result may feed anything; a copied stack is refused here. */
    public synchronized Outcome eatCandy(UUID operationId, UUID playerId, UUID pokemonId, UUID batchId) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(pokemonId);
        return run(operationId, "EAT_CANDY|" + playerId + "|" + pokemonId + "|" + batchId, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            burnVouchers(Map.of(batchId, 1L), MaterialId.COSMIC_CANDY, "Cosmic Candies");
            var spent = Map.of(MaterialId.COSMIC_CANDY, 1L);
            return new Fresh(Kind.EAT_CANDY, playerId, pokemonId, null, null, spent, 0).moved(spent, Map.of(), "");
        });
    }

    private void insertVoucher(UUID batchId, UUID playerId, MaterialId material, long units) throws SQLException {
        try (var statement = db.prepareStatement(
                "INSERT INTO vouchers(batch_id, player_id, material_id, minted, outstanding, delivered, created_at) VALUES(?, ?, ?, ?, ?, 0, ?)")) {
            statement.setString(1, batchId.toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, material.id());
            statement.setLong(4, units);
            statement.setLong(5, units);
            statement.setLong(6, options.clock().millis());
            statement.executeUpdate();
        }
    }

    /** Rolls the modifiers again (keeping the one at {@code locked}, null for none) for the Surveyor's Ink in {@code batches}. */
    public synchronized Outcome rerollCharter(UUID operationId, UUID playerId, UUID charterId, int revision, Integer locked,
                                              Map<UUID, Long> batches) {
        return changeCharter(operationId, Kind.REROLL_CHARTER, "CHARTER_REROLL|" + locked, playerId, charterId, revision,
                charterRules.rerollCost(locked), batches, held -> charterRules.reroll(held, locked, charterRandom(operationId, charterId)));
    }

    /** One Charter tier up for a Cartographer's Seal. */
    public synchronized Outcome upgradeCharter(UUID operationId, UUID playerId, UUID charterId, int revision, Map<UUID, Long> batches) {
        return changeCharter(operationId, Kind.UPGRADE_CHARTER, "CHARTER_UPGRADE", playerId, charterId, revision,
                charterRules.upgradeCost(), batches, held -> charterRules.upgrade(held, charterRandom(operationId, charterId)));
    }

    /** The one gamble, for Black Ink. A destroyed Charter keeps its row, marked destroyed. */
    public synchronized Outcome corruptCharter(UUID operationId, UUID playerId, UUID charterId, int revision, Map<UUID, Long> batches) {
        return changeCharter(operationId, Kind.CORRUPT_CHARTER, "CHARTER_CORRUPT", playerId, charterId, revision,
                charterRules.corruptCost(), batches, held -> charterRules.corrupt(held, charterRandom(operationId, charterId)));
    }

    /** How many of a Charter's rumors were read with ink. Kept apart from the Charter: a reroll changes its modifiers, never its map. */
    public synchronized int charterSurveys(UUID charterId) { return read(() -> loadSurveys(charterId)); }

    /**
     * Reads one more rumor of a Charter for ink. {@code unread} is how many the caller has left to show, so ink is never taken for nothing; the
     * revision goes up as with every paid change, so two requests from one screen cannot both pay.
     */
    public synchronized Outcome surveyCharter(UUID operationId, UUID playerId, UUID charterId, int revision, int unread, Map<UUID, Long> batches) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(charterId);
        var cost = charterRules.surveyCost();
        var material = MaterialId.fromId(cost.item());
        var taken = payment(cost, material, batches);
        return run(operationId, "CHARTER_SURVEY|" + playerId + "|" + charterId + "|" + revision + "|" + taken, () -> {
            var record = changeable(charterId, revision);
            if (unread < 1) throw new CraftException(CraftException.Reason.CHARTER_SURVEYED, "Everything on this chart is already read");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            burnVouchers(taken, material, CurrencyItems.spec(material).name());
            try (var add = db.prepareStatement("""
                    INSERT INTO charter_surveys(charter_id, bought) VALUES(?, 1) ON CONFLICT(charter_id) DO UPDATE SET bought = bought + 1""")) {
                add.setString(1, charterId.toString());
                add.executeUpdate();
            }
            saveCharter(record, record.charter(), "held", null, operationId);
            var spent = Map.of(material, (long) cost.count());
            return new Fresh(Kind.SURVEY_CHARTER, playerId, null, null, null, spent, 0).moved(spent, Map.of(), record.charter().type());
        });
    }

    private int loadSurveys(UUID charterId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT bought FROM charter_surveys WHERE charter_id = ?")) {
            statement.setString(1, charterId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
        }
    }

    /** Marks the Charter used: whoever opens a run does this first, and only a committed result may open anything. */
    public synchronized Outcome useCharter(UUID operationId, UUID playerId, UUID charterId, int revision) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(charterId);
        return run(operationId, "CHARTER_USE|" + playerId + "|" + charterId + "|" + revision, () -> {
            var record = changeable(charterId, revision);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveCharter(record, record.charter(), "used", playerId, operationId);
            return new Fresh(Kind.USE_CHARTER, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), record.charter().type());
        });
    }

    // ---- Charting Atlas --------------------------------------------------------------------------------------

    /** A Charter set in a star. {@code state} is "open" while its portal stands, "returning" until the Charter is handed back. */
    public record AtlasPortal(UUID charterId, UUID playerId, String starId, String state) {}

    /** A player's island in the atlas world and where its way back leads. */
    public record AtlasIsland(int slot, String returnDim, double returnX, double returnY, double returnZ, float returnYaw) {}

    public AtlasRules atlasRules() { return atlasRules; }

    /** The stars this player has lit, each with the type of the last Charter run there. Home is not listed. */
    public synchronized Map<String, String> atlasStars(UUID playerId) { return read(() -> loadAtlasStars(playerId)); }

    public synchronized Optional<AtlasPortal> atlasPortal(UUID playerId) {
        return read(() -> portals("state = 'open' AND player_id = ?", playerId.toString()).stream().findFirst());
    }

    /** Every portal standing, for closing them all when the server comes back. */
    public synchronized List<AtlasPortal> atlasOpenPortals() { return read(() -> portals("state = 'open'", null)); }

    /** The Charters waiting to be handed back to this player. */
    public synchronized List<AtlasPortal> atlasReturning(UUID playerId) {
        return read(() -> portals("state = 'returning' AND player_id = ?", playerId.toString()));
    }

    /**
     * Sets a Charter in a star: marks it used and records the open portal, in one change. Only a committed result may open anything.
     * One portal per player at a time.
     */
    public synchronized Outcome openAtlasPortal(UUID operationId, UUID playerId, UUID charterId, int revision, String starId) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(charterId);
        Objects.requireNonNull(starId);
        return run(operationId, "ATLAS_OPEN|" + playerId + "|" + charterId + "|" + revision + "|" + starId, () -> {
            var record = changeable(charterId, revision);
            if (!portals("state = 'open' AND player_id = ?", playerId.toString()).isEmpty())
                throw new CraftException(CraftException.Reason.ATLAS_BUSY, "You already have a portal open");
            var owner = legends.owner(charterId);
            if (owner.isPresent() && !owner.get().equals(playerId))
                throw new CraftException(CraftException.Reason.CHARTER_NOT_YOURS, "This free Charter works only for the player it was given to");
            atlasRules.check(starId, record.charter().tier(), loadAtlasStars(playerId).keySet());
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveCharter(record, record.charter(), "used", playerId, operationId);
            // a used Charter has no row here: one handed back and set again replaces nothing
            try (var insert = db.prepareStatement("""
                    INSERT OR REPLACE INTO atlas_portals(charter_id, player_id, star_id, state, opened_at) VALUES(?, ?, ?, 'open', ?)""")) {
                insert.setString(1, charterId.toString());
                insert.setString(2, playerId.toString());
                insert.setString(3, starId);
                insert.setLong(4, options.clock().millis());
                insert.executeUpdate();
            }
            return new Fresh(Kind.OPEN_ATLAS, playerId, null, null, null, Map.of(), 0)
                    .moved(Map.of(), Map.of(), starId + " " + record.charter().type());
        });
    }

    /** The owner stepped through: the star lights in the Charter's type colour and the portal is gone. */
    public synchronized Outcome enterAtlasPortal(UUID operationId, UUID playerId, UUID charterId) {
        return run(operationId, "ATLAS_ENTER|" + playerId + "|" + charterId, () -> {
            var portal = openPortalOf(playerId, charterId);
            var record = loadCharter(charterId)
                    .orElseThrow(() -> new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "This Charter is not real"));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            lightStar(playerId, portal.starId(), record.charter().type());
            deletePortal(charterId);
            return new Fresh(Kind.CHART_STAR, playerId, null, null, null, Map.of(), 0)
                    .moved(Map.of(), Map.of(), portal.starId() + " " + record.charter().type());
        });
    }

    /**
     * The owner stepped through to a hunt: the portal is gone and the Charter stays used, but the star stays dark until the hunt is finished
     * ({@link #chartAtlasStar}). Returns the star the portal was set in, so the run can light it. Until something is taken from the run or it ends
     * ({@link #settleAtlasRun}), a server that stops owes the Charter back ({@link #returnAtlasRun}).
     */
    public synchronized Outcome enterAtlasPortalForHunt(UUID operationId, UUID playerId, UUID charterId) {
        return run(operationId, "ATLAS_ENTER_HUNT|" + playerId + "|" + charterId, () -> {
            var portal = openPortalOf(playerId, charterId);
            var record = loadCharter(charterId)
                    .orElseThrow(() -> new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "This Charter is not real"));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            deletePortal(charterId);
            try (var insert = db.prepareStatement("INSERT OR REPLACE INTO atlas_runs(charter_id, player_id, star_id, entered_at) VALUES(?, ?, ?, ?)")) {
                insert.setString(1, charterId.toString());
                insert.setString(2, playerId.toString());
                insert.setString(3, portal.starId());
                insert.setLong(4, options.clock().millis());
                insert.executeUpdate();
            }
            return new Fresh(Kind.ENTER_ATLAS, playerId, null, null, null, Map.of(), 0)
                    .moved(Map.of(), Map.of(), portal.starId() + " " + record.charter().type());
        });
    }

    /** The runs nothing was taken from yet, by the Charters they were set out on. Asked when the server starts: runs live in memory, so all of these were cut off. */
    public synchronized List<AtlasPortal> atlasCutOffRuns() {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT charter_id, player_id, star_id FROM atlas_runs"); var rows = statement.executeQuery()) {
                var out = new ArrayList<AtlasPortal>();
                while (rows.next()) out.add(new AtlasPortal(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), rows.getString(3), "running"));
                return out;
            }
        });
    }

    /**
     * Something was taken from the run, or it ended: its Charter is spent for good. Harmless to repeat. Does not wait for the disk (many are beaten in
     * the same moment): the caller asks for {@link #saveNow} soon after. If a power cut comes first, the Charter is given back.
     */
    public synchronized void settleAtlasRun(UUID charterId) {
        withoutWaiting(() -> { deleteRun(charterId); return null; });
    }

    /**
     * The server stopped in the middle of a run that nothing was taken from: its Charter is held again (as a new revision) and waits to be handed
     * back. Works once for each time the Charter was set out on.
     */
    public synchronized Outcome returnAtlasRun(UUID operationId, UUID playerId, UUID charterId) {
        return run(operationId, "ATLAS_CUT_OFF|" + playerId + "|" + charterId, () -> {
            var cut = atlasCutOffRuns().stream().filter(r -> r.charterId().equals(charterId) && r.playerId().equals(playerId)).findFirst()
                    .orElseThrow(() -> new CraftException(CraftException.Reason.ATLAS_NO_PORTAL, "That run is over"));
            var record = loadCharter(charterId)
                    .orElseThrow(() -> new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "This Charter is not real"));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveCharter(record, record.charter(), "held", null, operationId);
            deleteRun(charterId);
            try (var insert = db.prepareStatement("INSERT OR REPLACE INTO atlas_portals(charter_id, player_id, star_id, state, opened_at) VALUES(?, ?, ?, 'returning', ?)")) {
                insert.setString(1, charterId.toString());
                insert.setString(2, playerId.toString());
                insert.setString(3, cut.starId());
                insert.setLong(4, options.clock().millis());
                insert.executeUpdate();
            }
            return new Fresh(Kind.RETURN_CHARTER, playerId, null, null, null, Map.of(), 0)
                    .moved(Map.of(), Map.of(), cut.starId() + " " + record.charter().type());
        });
    }

    private void deleteRun(UUID charterId) throws SQLException {
        try (var delete = db.prepareStatement("DELETE FROM atlas_runs WHERE charter_id = ?")) {
            delete.setString(1, charterId.toString());
            delete.executeUpdate();
        }
    }

    /**
     * A hunt was finished: the star lights in the type's colour. Server code only, once the run itself has seen the Quarry caught or beaten; one
     * operation ID per Charter makes a second call change nothing.
     */
    public synchronized Outcome chartAtlasStar(UUID operationId, UUID playerId, String starId, String type) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(type);
        return run(operationId, "ATLAS_CHART|" + playerId + "|" + starId + "|" + type, () -> {
            atlasRules.star(starId);
            if (type.isBlank()) throw new CraftException(CraftException.Reason.ATLAS_STAR, "A star is charted in a type");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            lightStar(playerId, starId, type);
            return new Fresh(Kind.CHART_STAR, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), starId + " " + type);
        });
    }

    private void lightStar(UUID playerId, String starId, String type) throws SQLException {
        try (var upsert = db.prepareStatement("""
                INSERT INTO atlas_stars(player_id, star_id, type, charted_at) VALUES(?, ?, ?, ?)
                ON CONFLICT(player_id, star_id) DO UPDATE SET type = excluded.type""")) {
            upsert.setString(1, playerId.toString());
            upsert.setString(2, starId);
            upsert.setString(3, type);
            upsert.setLong(4, options.clock().millis());
            upsert.executeUpdate();
        }
    }

    /** The portal closed unused: the Charter is held again (as a new revision) and waits to be handed back. */
    public synchronized Outcome closeAtlasPortal(UUID operationId, UUID playerId, UUID charterId) {
        return run(operationId, "ATLAS_CLOSE|" + playerId + "|" + charterId, () -> {
            var portal = openPortalOf(playerId, charterId);
            var record = loadCharter(charterId)
                    .orElseThrow(() -> new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "This Charter is not real"));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveCharter(record, record.charter(), "held", null, operationId);
            try (var update = db.prepareStatement("UPDATE atlas_portals SET state = 'returning' WHERE charter_id = ?")) {
                update.setString(1, charterId.toString());
                update.executeUpdate();
            }
            return new Fresh(Kind.RETURN_CHARTER, playerId, null, null, null, Map.of(), 0)
                    .moved(Map.of(), Map.of(), portal.starId() + " " + record.charter().type());
        });
    }

    /**
     * The Charter item is back in the player's hands. Handing it out and calling this are not one step, and need not be: a second item for the
     * same record is worthless, since only one can ever be set. For the same reason this does not wait for the disk.
     */
    public synchronized void atlasReturned(UUID playerId, UUID charterId) {
        withoutWaiting(() -> {
            try (var delete = db.prepareStatement("DELETE FROM atlas_portals WHERE charter_id = ? AND player_id = ? AND state = 'returning'")) {
                delete.setString(1, charterId.toString());
                delete.setString(2, playerId.toString());
                delete.executeUpdate();
            }
            return null;
        });
    }

    /** This player's island (the next free one the first time), now leading back to where they are about to leave from. */
    public synchronized AtlasIsland atlasIsland(UUID playerId, String dim, double x, double y, double z, float yaw) {
        transaction(() -> {
            try (var upsert = db.prepareStatement("""
                    INSERT INTO atlas_islands(player_id, slot, return_dim, return_x, return_y, return_z, return_yaw)
                    VALUES(?, (SELECT COALESCE(MAX(slot) + 1, 0) FROM atlas_islands), ?, ?, ?, ?, ?)
                    ON CONFLICT(player_id) DO UPDATE SET return_dim = excluded.return_dim, return_x = excluded.return_x,
                        return_y = excluded.return_y, return_z = excluded.return_z, return_yaw = excluded.return_yaw""")) {
                upsert.setString(1, playerId.toString());
                upsert.setString(2, dim);
                upsert.setDouble(3, x);
                upsert.setDouble(4, y);
                upsert.setDouble(5, z);
                upsert.setDouble(6, yaw);
                upsert.executeUpdate();
            }
            return null;
        });
        return atlasIsland(playerId).orElseThrow();
    }

    public synchronized Optional<AtlasIsland> atlasIsland(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement(
                    "SELECT slot, return_dim, return_x, return_y, return_z, return_yaw FROM atlas_islands WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(new AtlasIsland(rows.getInt(1), rows.getString(2), rows.getDouble(3), rows.getDouble(4),
                            rows.getDouble(5), rows.getFloat(6))) : Optional.<AtlasIsland>empty();
                }
            }
        });
    }

    /** Where a player came into The Arena from, and their Gym League run as the mod wrote it ("" for none). */
    public record ArenaPlayer(String returnDim, double returnX, double returnY, double returnZ, float returnYaw, String run) {}

    public synchronized Optional<ArenaPlayer> arenaPlayer(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT return_dim, return_x, return_y, return_z, return_yaw, run FROM arena_players WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(new ArenaPlayer(rows.getString(1), rows.getDouble(2), rows.getDouble(3), rows.getDouble(4), rows.getFloat(5), rows.getString(6)))
                            : Optional.<ArenaPlayer>empty();
                }
            }
        });
    }

    /** Remembers where the player steps into The Arena from; their run stays as it is. */
    public synchronized void arenaEntered(UUID playerId, String dim, double x, double y, double z, float yaw) {
        transaction(() -> {
            try (var upsert = db.prepareStatement("""
                    INSERT INTO arena_players(player_id, return_dim, return_x, return_y, return_z, return_yaw) VALUES(?, ?, ?, ?, ?, ?)
                    ON CONFLICT(player_id) DO UPDATE SET return_dim = excluded.return_dim, return_x = excluded.return_x,
                        return_y = excluded.return_y, return_z = excluded.return_z, return_yaw = excluded.return_yaw""")) {
                upsert.setString(1, playerId.toString());
                upsert.setString(2, dim);
                upsert.setDouble(3, x);
                upsert.setDouble(4, y);
                upsert.setDouble(5, z);
                upsert.setDouble(6, yaw);
                upsert.executeUpdate();
            }
            return null;
        });
    }

    /** Saves the run of a player who has been in The Arena; false when they never were. */
    public synchronized boolean arenaRun(UUID playerId, String run) {
        return transaction(() -> {
            try (var update = db.prepareStatement("UPDATE arena_players SET run = ? WHERE player_id = ?")) {
                update.setString(1, run);
                update.setString(2, playerId.toString());
                return update.executeUpdate() == 1;
            }
        });
    }

    /** A player's own gym as the mod wrote it, and its name. Either is "" while the player has not changed it. */
    public record ArenaGym(String name, String gym) {}

    public synchronized Optional<ArenaGym> arenaGym(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT name, gym FROM arena_gyms WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(new ArenaGym(rows.getString(1), rows.getString(2))) : Optional.<ArenaGym>empty();
                }
            }
        });
    }

    public synchronized void arenaGym(UUID playerId, String gym, long now) { arenaGym(playerId, "gym", gym, now); }

    public synchronized void arenaGymName(UUID playerId, String name, long now) { arenaGym(playerId, "name", name, now); }

    private void arenaGym(UUID playerId, String column, String value, long now) {
        transaction(() -> {
            try (var upsert = db.prepareStatement("INSERT INTO arena_gyms(player_id, " + column + ", changed_at) VALUES(?, ?, ?) ON CONFLICT(player_id) DO UPDATE SET "
                    + column + " = excluded." + column + ", changed_at = excluded.changed_at")) {
                upsert.setString(1, playerId.toString());
                upsert.setString(2, value);
                upsert.setLong(3, now);
                upsert.executeUpdate();
            }
            return null;
        });
    }

    // ---- Legends -----------------------------------------------------------------------------------------------

    /** Where a player stands with one legendary. {@code tries} are those already used of the Super Charter they are on. */
    public record LegendProgress(int marks, int charters, int tries, int fragments, int stars, int golden, int wins, int owned) {
        LegendProgress marks(int gained) {
            int all = marks + gained;
            return new LegendProgress(all % LegendRules.MARKS_PER_CHARTER, charters + all / LegendRules.MARKS_PER_CHARTER, tries, fragments, stars, golden, wins, owned);
        }

        LegendProgress charters(int more, int usedTries) { return new LegendProgress(marks, charters + more, usedTries, fragments, stars, golden, wins, owned); }

        LegendProgress fragments(int more) { return new LegendProgress(marks, charters, tries, fragments + more, stars, golden, wins, owned); }

        LegendProgress stars(int more, int moreGolden) { return new LegendProgress(marks, charters, tries, fragments, stars + more, golden + moreGolden, wins, owned); }
    }

    /** One battle for a legendary: {@code kind} is super, calling or golden, {@code state} open, won, lost or void. The last two are what a win paid. */
    public record LegendBattle(UUID id, UUID playerId, Legend legend, String kind, String state, int fragments, boolean lucky) {
        public boolean calling() { return !kind.equals("super"); }
    }

    /** A legendary that is a player's but was not put in their hands yet. The Pokemon must be made with this id. */
    public record LegendCatch(UUID pokemonId, UUID playerId, Legend legend, boolean shiny) {}

    /**
     * All a page needs. {@code open} once a tier III star is lit, {@code gift} while the first Super Charter waits for a legendary to be picked.
     * {@code freeAt} is when the next free Charter is ready (0 when this player has not met a celestial boss), {@code freeTier} the tier it would be.
     */
    public record LegendState(boolean open, boolean gift, Legend tracked, Map<Legend, LegendProgress> progress, int freeCharters, long freeAt, int freeTier) {}

    public synchronized LegendState legends(UUID playerId) {
        return read(() -> {
            var player = legends.player(playerId);
            var lit = loadAtlasStars(playerId).keySet();
            var progress = new EnumMap<Legend, LegendProgress>(Legend.class);
            for (var legend : Legend.values()) progress.put(legend, legends.progress(playerId, legend));
            boolean open = LegendRules.open(atlasRules, lit);
            Long since = freeSince(playerId, player);
            int free = since == null ? 0 : LegendRules.freeCharters(since, options.clock().millis());
            long at = since == null ? 0 : free == LegendRules.FREE_CHARTERS_WAITING ? options.clock().millis() : since + (free + 1) * LegendRules.FREE_CHARTER_MILLIS;
            return new LegendState(open, open && !player.gifted(), player.tracked(), progress, free, at, LegendRules.freeCharterTier(atlasRules, lit));
        });
    }

    /** Their first free Charter is ready the moment they have met a celestial boss, so the clock is set one wait back from there. */
    private Long freeSince(UUID playerId, LegendTable.Player player) throws SQLException {
        if (player.freeSince() != null) return player.freeSince();
        var first = UUID.nameUUIDFromBytes(("first-charter|" + playerId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Long began = legends.began(first, playerId);
        return began == null ? null : began - LegendRules.FREE_CHARTER_MILLIS;
    }

    /** Picks the legendary whose trail finished maps will find. The first pick ever also brings its first Super Charter. */
    public synchronized Outcome trackLegend(UUID operationId, UUID playerId, Legend legend) {
        Objects.requireNonNull(legend);
        return run(operationId, "LEGEND_TRACK|" + playerId + "|" + legend.id(), () -> {
            needLegends(playerId);
            var player = legends.player(playerId);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            if (!player.gifted()) legends.save(playerId, legend, legends.progress(playerId, legend).charters(1, legends.progress(playerId, legend).tries()));
            legends.save(playerId, new LegendTable.Player(legend, true, player.freeSince(), player.week()));
            return legendChange(Kind.LEGEND_TRACK, playerId, legend.id());
        });
    }

    /**
     * What a finished map leaves of the trail of the legendary its owner tracks; empty when it leaves nothing. The caller passes one operation ID for
     * each Charter run. Server code only, after the star is lit.
     */
    public synchronized Optional<Outcome> payTrailMarks(UUID operationId, UUID playerId, String mapType, int mapTier) {
        var tracked = read(() -> LegendRules.open(atlasRules, loadAtlasStars(playerId).keySet()) ? legends.player(playerId).tracked() : null);
        if (tracked == null || LegendRules.marks(tracked, mapType, mapTier) == 0) return Optional.empty();
        return Optional.of(run(operationId, "LEGEND_MARKS|" + playerId + "|" + mapType + "|" + mapTier, () -> {
            int marks = LegendRules.marks(tracked, mapType, mapTier);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            legends.save(playerId, tracked, legends.progress(playerId, tracked).marks(marks));
            return legendChange(Kind.LEGEND_MARKS, playerId, tracked.id() + " " + marks);
        }));
    }

    /** Begins a try with a Super Charter. The try is used from here on, so leaving does not save it; only {@link #voidLegendBattle} gives it back. */
    public synchronized Outcome openLegendTry(UUID battleId, UUID playerId, Legend legend) {
        return run(battleId, "LEGEND_TRY|" + playerId + "|" + legend.id(), () -> {
            var progress = readyFor(playerId, legend);
            if (progress.charters() < 1) throw new CraftException(CraftException.Reason.LEGEND_NOT_ENOUGH, "You need a Super Charter for this");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            legends.save(playerId, legend, progress.charters(0, progress.tries() + 1));
            legends.open(battleId, playerId, legend, "super", options.clock().millis());
            return legendChange(Kind.LEGEND_TRY, playerId, legend.id() + " try " + (progress.tries() + 1));
        });
    }

    /** Begins the battle a Calling Star opens. The star is spent only when the legendary is caught ({@link #catchLegend}). */
    public synchronized Outcome openCalling(UUID battleId, UUID playerId, Legend legend, boolean golden) {
        return run(battleId, "LEGEND_CALLING|" + playerId + "|" + legend.id() + "|" + golden, () -> {
            var progress = readyFor(playerId, legend);
            if ((golden ? progress.golden() : progress.stars()) < 1)
                throw new CraftException(CraftException.Reason.LEGEND_NOT_ENOUGH, "You need a " + (golden ? "Golden " : "") + "Calling Star for this");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            legends.open(battleId, playerId, legend, golden ? "golden" : "calling", options.clock().millis());
            return legendChange(Kind.LEGEND_TRY, playerId, legend.id() + (golden ? " golden" : " calling"));
        });
    }

    private LegendProgress readyFor(UUID playerId, Legend legend) throws SQLException {
        needLegends(playerId);
        if (legends.openBattle(playerId).isPresent()) throw new CraftException(CraftException.Reason.LEGEND_BUSY, "You are already in a battle for a legendary");
        return legends.progress(playerId, legend);
    }

    /** A battle is over, won or not. A Super Charter's win is paid here; a Calling is only ever lost here, at no cost. */
    public synchronized LegendBattle endLegendBattle(UUID battleId, boolean won) {
        var operationId = UUID.nameUUIDFromBytes(("legend-end|" + battleId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        run(operationId, "LEGEND_END|" + battleId, () -> {
            var battle = openLegendBattle(battleId);
            if (battle.calling() && won) throw new CraftException(CraftException.Reason.LEGEND_BUSY, "A Calling ends with a catch");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            var progress = legends.progress(battle.playerId(), battle.legend());
            int fragments = 0;
            boolean lucky = false;
            if (won) {
                var player = legends.player(battle.playerId());
                long week = com.cobbleascend.domain.v1.FieldResearch.utcWeek(options.clock().millis());
                fragments = LegendRules.fragments(progress.wins() == 0, player.week() < week);
                lucky = charterRandom(operationId, battleId).nextInt(100) < LegendRules.LUCKY_STAR_PERCENT;
                legends.save(battle.playerId(), new LegendTable.Player(player.tracked(), player.gifted(), player.freeSince(), Math.max(week, player.week())));
                progress = new LegendProgress(progress.marks(), progress.charters() - 1, 0, progress.fragments() + fragments, progress.stars() + (lucky ? 1 : 0),
                        progress.golden(), progress.wins() + 1, progress.owned());
            } else if (!battle.calling() && progress.tries() >= LegendRules.TRIES) {
                fragments = LegendRules.LOST_FRAGMENTS;
                progress = progress.charters(-1, 0).fragments(fragments).marks(LegendRules.LOST_MARKS);
            }
            legends.save(battle.playerId(), battle.legend(), progress);
            legends.close(battleId, won ? "won" : "lost", fragments, lucky);
            return legendChange(Kind.LEGEND_END, battle.playerId(), battle.legend().id() + (won ? " won" : " lost") + (lucky ? " lucky" : ""));
        });
        return legendBattle(battleId).orElseThrow();
    }

    /** The server stopped during this battle: it never happened, and its try is given back. */
    public synchronized void voidLegendBattle(UUID battleId) {
        transaction(() -> {
            var battle = legends.battle(battleId).orElse(null);
            if (battle == null || !battle.state().equals("open")) return null;
            var progress = legends.progress(battle.playerId(), battle.legend());
            if (!battle.calling()) legends.save(battle.playerId(), battle.legend(), progress.charters(0, Math.max(0, progress.tries() - 1)));
            legends.close(battleId, "void", 0, false);
            return null;
        });
    }

    /** Battles no run holds any more. Asked when the server starts, when that is all of them. */
    public synchronized List<LegendBattle> openLegendBattles() { return read(legends::openBattles); }

    public synchronized Optional<LegendBattle> legendBattle(UUID battleId) { return read(() -> legends.battle(battleId)); }

    /**
     * Whether the legendary this player's next Calling brings is shiny. It hangs on how many they own, not on the battle: a Calling that is lost costs
     * nothing, so a roll for each battle could be tried until it came up.
     */
    public synchronized boolean legendShiny(UUID playerId, Legend legend, boolean golden) {
        if (golden) return true;
        int owned = read(() -> legends.progress(playerId, legend)).owned();
        var next = UUID.nameUUIDFromBytes(("legend-shiny|" + playerId + "|" + legend.id() + "|" + owned).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return charterRandom(next, next).nextInt(100) < LegendRules.SHINY_PERCENT;
    }

    /** The id of the Pokemon this battle can end with, so that it can stand in the world before it is caught. */
    public static UUID legendPokemonId(UUID battleId) {
        return UUID.nameUUIDFromBytes(("legend-pokemon|" + battleId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * The legendary of a Calling was caught: the star is spent and the Pokemon is recorded as this player's, waiting to be handed over
     * ({@link #undeliveredLegends}). Its id comes from the battle, so there can only ever be one.
     */
    public synchronized LegendCatch catchLegend(UUID battleId) {
        var pokemonId = legendPokemonId(battleId);
        var operationId = UUID.nameUUIDFromBytes(("legend-catch|" + battleId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        run(operationId, "LEGEND_CATCH|" + battleId, () -> {
            var battle = openLegendBattle(battleId);
            if (!battle.calling()) throw new CraftException(CraftException.Reason.LEGEND_BUSY, "Only a Calling can end with a catch");
            boolean golden = battle.kind().equals("golden");
            boolean shiny = legendShiny(battle.playerId(), battle.legend(), golden);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            var p = legends.progress(battle.playerId(), battle.legend());
            legends.save(battle.playerId(), battle.legend(), new LegendProgress(p.marks(), p.charters(), p.tries(), p.fragments(), p.stars() - (golden ? 0 : 1),
                    p.golden() - (golden ? 1 : 0), p.wins(), p.owned() + 1));
            legends.caught(pokemonId, battle.playerId(), battle.legend(), shiny, options.clock().millis());
            legends.close(battleId, "won", 0, false);
            return new Fresh(Kind.LEGEND_CATCH, battle.playerId(), pokemonId, null, null, Map.of(), 0).moved(Map.of(), Map.of(), battle.legend().id() + (shiny ? " shiny" : ""));
        });
        return read(() -> legends.caughtAs(pokemonId)).orElseThrow();
    }

    /** Legendaries caught but not known to be in their owner's party or boxes. */
    public synchronized List<LegendCatch> undeliveredLegends(UUID playerId) { return read(() -> legends.undelivered(playerId)); }

    /** The Pokemon is saved with its owner. Until this is called it is offered again, so the caller must first look for one with this id. */
    public synchronized void legendDelivered(UUID pokemonId) {
        transaction(() -> { legends.delivered(pokemonId); return null; });
    }

    /** Turns fragments into a Calling Star, or into a golden one for a legendary they already own. */
    public synchronized Outcome makeCallingStar(UUID operationId, UUID playerId, Legend legend, boolean golden) {
        return run(operationId, "LEGEND_STAR|" + playerId + "|" + legend.id() + "|" + golden, () -> {
            needLegends(playerId);
            var progress = legends.progress(playerId, legend);
            int cost = golden ? LegendRules.FRAGMENTS_PER_GOLDEN_STAR : LegendRules.FRAGMENTS_PER_STAR;
            if (golden && progress.owned() == 0) throw new CraftException(CraftException.Reason.LEGEND_CLOSED, "Catch it once before you call a golden one");
            if (progress.fragments() < cost) throw new CraftException(CraftException.Reason.LEGEND_NOT_ENOUGH, "This takes " + cost + " fragments");
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            legends.save(playerId, legend, progress.fragments(-cost).stars(golden ? 0 : 1, golden ? 1 : 0));
            return legendChange(Kind.LEGEND_STAR, playerId, legend.id() + (golden ? " golden" : ""));
        });
    }

    /** One of the free Charters every player gets, of the tier they need next. Only they can use it. It waits to be handed over like any other. */
    public synchronized Outcome takeFreeCharter(UUID operationId, UUID playerId) {
        Objects.requireNonNull(playerId);
        var id = charterId(operationId);
        return run(operationId, "FREE_CHARTER|" + playerId, () -> {
            var player = legends.player(playerId);
            Long since = freeSince(playerId, player);
            long now = options.clock().millis();
            if (since == null) throw new CraftException(CraftException.Reason.FREE_CHARTER_WAIT, "Beat a celestial boss first");
            if (LegendRules.freeCharters(since, now) < 1) throw new CraftException(CraftException.Reason.FREE_CHARTER_WAIT, "Your next free Charter is not ready yet");
            var random = charterRandom(operationId, id);
            var types = com.cobbleascend.domain.Rules.TYPES.stream().sorted().toList();
            var charter = charterRules.roll(types.get(random.nextInt(types.size())), LegendRules.freeCharterTier(atlasRules, loadAtlasStars(playerId).keySet()), random);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            legends.save(playerId, new LegendTable.Player(player.tracked(), player.gifted(), LegendRules.afterFreeCharter(since, now), player.week()));
            insertCharter(id, charter, operationId);
            legends.bind(id, playerId);
            insertWaiting(id, playerId, "free");
            return legendChange(Kind.FREE_CHARTER, playerId, charter.type() + " " + charter.tier());
        });
    }

    /** The only player a Charter works for, if it is a free one. */
    public synchronized Optional<UUID> charterOwner(UUID charterId) { return read(() -> legends.owner(charterId)); }

    private LegendBattle openLegendBattle(UUID battleId) throws SQLException {
        return legends.battle(battleId).filter(battle -> battle.state().equals("open"))
                .orElseThrow(() -> new CraftException(CraftException.Reason.LEGEND_BUSY, "That battle is over"));
    }

    private void needLegends(UUID playerId) throws SQLException {
        if (!LegendRules.open(atlasRules, loadAtlasStars(playerId).keySet()))
            throw new CraftException(CraftException.Reason.LEGEND_CLOSED, "Light a tier III star to follow their trail");
    }

    private static Fresh legendChange(Kind kind, UUID playerId, String detail) {
        return new Fresh(kind, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), detail);
    }

    /** A place in a player's party plan: the type and the habitat they want there. It is a note to themselves and is worth nothing. */
    public record PlanSeat(String type, String habitat) {}

    /** The places this player has filled in, by number. */
    public synchronized Map<Integer, PlanSeat> partyPlan(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT seat, type, habitat FROM atlas_party_plans WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    var out = new TreeMap<Integer, PlanSeat>();
                    while (rows.next()) out.put(rows.getInt(1), new PlanSeat(rows.getString(2), rows.getString(3)));
                    return out;
                }
            }
        });
    }

    /** Writes one place of a party plan. The caller checks that the seat, type and habitat are real ones. */
    public synchronized void planSeat(UUID playerId, int seat, PlanSeat wanted) {
        transaction(() -> {
            try (var insert = db.prepareStatement("INSERT OR REPLACE INTO atlas_party_plans(player_id, seat, type, habitat) VALUES(?, ?, ?, ?)")) {
                insert.setString(1, playerId.toString());
                insert.setInt(2, seat);
                insert.setString(3, wanted.type());
                insert.setString(4, wanted.habitat());
                insert.executeUpdate();
            }
            return null;
        });
    }

    /** A Pokemon caught on an All or Nothing run, kept here until the run says whose it is. {@code data} is the Pokemon as its game saves it. */
    public record Stake(UUID pokemonId, String runId, byte[] data) {}

    private static final long STAKE_KEPT = 30L * 24 * 60 * 60 * 1000;

    /** Takes a caught Pokemon into keeping. The caller has already taken it from the player. Rows long settled are cleared on the way. */
    public synchronized void holdStake(UUID playerId, String runId, UUID pokemonId, byte[] data) {
        long now = options.clock().millis();
        transaction(() -> {
            try (var old = db.prepareStatement("DELETE FROM atlas_stakes WHERE state <> 'held' AND held_at < ?")) {
                old.setLong(1, now - STAKE_KEPT);
                old.executeUpdate();
            }
            // a Pokemon given back once can be caught again only as itself, so its settled row may be written over; a held one never is
            try (var insert = db.prepareStatement("""
                    INSERT INTO atlas_stakes(pokemon_id, player_id, run_id, data, state, held_at) VALUES(?, ?, ?, ?, 'held', ?)
                    ON CONFLICT(pokemon_id) DO UPDATE SET player_id = excluded.player_id, run_id = excluded.run_id, data = excluded.data,
                        state = 'held', held_at = excluded.held_at WHERE atlas_stakes.state <> 'held'""")) {
                insert.setString(1, pokemonId.toString());
                insert.setString(2, playerId.toString());
                insert.setString(3, runId);
                insert.setBytes(4, data);
                insert.setLong(5, now);
                if (insert.executeUpdate() != 1) throw new IllegalStateException("Already held: " + pokemonId);
            }
            return null;
        });
    }

    /** What is held for this player, over every run, oldest first. */
    public synchronized List<Stake> stakes(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT pokemon_id, run_id, data FROM atlas_stakes WHERE player_id = ? AND state = 'held' ORDER BY held_at, rowid")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    var out = new ArrayList<Stake>();
                    while (rows.next()) out.add(new Stake(UUID.fromString(rows.getString(1)), rows.getString(2), rows.getBytes(3)));
                    return out;
                }
            }
        });
    }

    /**
     * Marks a held Pokemon as given back; true for the one call that did it. Give it to the player only after that: a crash in between can then lose
     * one (its row still has it, for an operator), and can never make two.
     */
    public synchronized boolean returnStake(UUID pokemonId) { return settleStakes("returned", "pokemon_id", pokemonId.toString()) == 1; }

    /** The run was lost: everything still held for it is gone. Says how many that was. */
    public synchronized int loseStakes(String runId) { return settleStakes("lost", "run_id", runId); }

    private int settleStakes(String state, String column, String key) {
        return transaction(() -> {
            try (var update = db.prepareStatement("UPDATE atlas_stakes SET state = ? WHERE state = 'held' AND " + column + " = ?")) {
                update.setString(1, state);
                update.setString(2, key);
                return update.executeUpdate();
            }
        });
    }

    private Map<String, String> loadAtlasStars(UUID playerId) throws SQLException {
        var out = new TreeMap<String, String>();
        try (var statement = db.prepareStatement("SELECT star_id, type FROM atlas_stars WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) out.put(rows.getString(1), rows.getString(2));
            }
        }
        return out;
    }

    private List<AtlasPortal> portals(String where, String argument) throws SQLException {
        try (var statement = db.prepareStatement("SELECT charter_id, player_id, star_id, state FROM atlas_portals WHERE " + where)) {
            if (argument != null) statement.setString(1, argument);
            try (var rows = statement.executeQuery()) {
                var out = new ArrayList<AtlasPortal>();
                while (rows.next()) out.add(new AtlasPortal(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)),
                        rows.getString(3), rows.getString(4)));
                return out;
            }
        }
    }

    private AtlasPortal openPortalOf(UUID playerId, UUID charterId) throws SQLException {
        return portals("state = 'open' AND player_id = ?", playerId.toString()).stream()
                .filter(portal -> portal.charterId().equals(charterId)).findFirst()
                .orElseThrow(() -> new CraftException(CraftException.Reason.ATLAS_NO_PORTAL, "That portal has closed"));
    }

    private void deletePortal(UUID charterId) throws SQLException {
        try (var delete = db.prepareStatement("DELETE FROM atlas_portals WHERE charter_id = ?")) {
            delete.setString(1, charterId.toString());
            delete.executeUpdate();
        }
    }

    private Outcome changeCharter(UUID operationId, Kind kind, String request, UUID playerId, UUID charterId, int revision,
                                  CharterCost cost, Map<UUID, Long> batches, java.util.function.UnaryOperator<Charter> change) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(charterId);
        var material = MaterialId.fromId(cost.item());
        var taken = payment(cost, material, batches);
        return run(operationId, request + "|" + playerId + "|" + charterId + "|" + revision + "|" + taken, () -> {
            var record = changeable(charterId, revision);
            var next = change.apply(record.charter());
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            burnVouchers(taken, material, CurrencyItems.spec(material).name());
            saveCharter(record, next, next.corruption() == CharterCorruption.DESTROYED ? "destroyed" : "held", null, operationId);
            var spent = Map.of(material, (long) cost.count());
            return new Fresh(kind, playerId, null, null, null, spent, 0).moved(spent, Map.of(), next.type());
        });
    }

    /** The voucher batches offered, if they are the price and nothing else. */
    private static TreeMap<UUID, Long> payment(CharterCost cost, MaterialId material, Map<UUID, Long> batches) {
        var taken = new TreeMap<>(batches);
        if (taken.values().stream().anyMatch(units -> units < 1) || taken.values().stream().mapToLong(Long::longValue).sum() != cost.count())
            throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "That takes " + cost.count() + " " + CurrencyItems.spec(material).name());
        return taken;
    }

    /** The row, if it is real, still held (or only corrupted) and unchanged since it was shown. */
    private CharterRecord changeable(UUID charterId, int revision) throws SQLException {
        var record = loadCharter(charterId)
                .orElseThrow(() -> new CraftException(CraftException.Reason.CHARTER_UNKNOWN, "This Charter is not real"));
        if (record.state().equals("used")) throw new CraftException(CraftException.Reason.CHARTER_USED, "This Charter was already used");
        if (record.state().equals("destroyed"))
            throw new CraftException(CraftException.Reason.CHARTER_DESTROYED, "This Charter was destroyed");
        if (record.revision() != revision)
            throw new CraftException(CraftException.Reason.CHARTER_CHANGED, "This Charter changed since it was shown");
        return record;
    }

    private Optional<CharterRecord> loadCharter(UUID charterId) throws SQLException {
        try (var statement = db.prepareStatement(
                "SELECT type, tier, modifiers, corruption, unique_mod, granted, state, revision FROM charters WHERE charter_id = ?")) {
            statement.setString(1, charterId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                try {
                    var modifiers = new ArrayList<CharterModifier>();
                    for (var part : rows.getString(3).split(",")) {
                        var pair = part.split(":");
                        modifiers.add(new CharterModifier(pair[0], Integer.parseInt(pair[1])));
                    }
                    var charter = new Charter(rows.getString(1), rows.getInt(2), modifiers,
                            rows.getString(4) == null ? null : CharterCorruption.valueOf(rows.getString(4)),
                            rows.getString(5) == null ? null : CharterUnique.valueOf(rows.getString(5)),
                            rows.getString(6) == null ? null : CharterReward.valueOf(rows.getString(6)));
                    return Optional.of(new CharterRecord(charterId, charter, rows.getString(7), rows.getInt(8)));
                } catch (RuntimeException exception) {
                    throw new StoreException(Code.STORED_DATA_INVALID, "Stored Charter failed validation (preserved)", exception);
                }
            }
        }
    }

    private void saveCharter(CharterRecord record, Charter next, String state, UUID usedBy, UUID operationId) throws SQLException {
        try (var update = db.prepareStatement("""
                UPDATE charters SET tier = ?, modifiers = ?, corruption = ?, unique_mod = ?, granted = ?, state = ?, revision = ?,
                    used_by = ?, operation_id = ?, updated_at = ? WHERE charter_id = ? AND revision = ?""")) {
            update.setInt(1, next.tier());
            update.setString(2, encodeModifiers(next));
            update.setString(3, next.corruption() == null ? null : next.corruption().name());
            update.setString(4, next.unique() == null ? null : next.unique().name());
            update.setString(5, next.granted() == null ? null : next.granted().name());
            update.setString(6, state);
            update.setInt(7, record.revision() + 1);
            update.setString(8, usedBy == null ? null : usedBy.toString());
            update.setString(9, operationId.toString());
            update.setLong(10, options.clock().millis());
            update.setString(11, record.id().toString());
            update.setInt(12, record.revision());
            if (update.executeUpdate() != 1)
                throw new CraftException(CraftException.Reason.CHARTER_CHANGED, "This Charter changed since it was shown");
        }
    }

    private static String encodeModifiers(Charter charter) {
        var text = new StringBuilder();
        for (var modifier : charter.modifiers())
            text.append(text.length() == 0 ? "" : ",").append(modifier.id()).append(':').append(modifier.level());
        return text.toString();
    }

    /** The operation ID and the Charter pick the roll, mixed with the store's secret so nobody outside can work it out ahead. */
    private java.util.random.RandomGenerator charterRandom(UUID operationId, UUID charterId) {
        var digest = sha256(HexFormat.of().formatHex(wildSecret) + "|charter|" + operationId + "|" + charterId);
        return new SplittableRandom(Long.parseUnsignedLong(digest.substring(0, 16), 16));
    }

    // ---- a Unique that is given: one chosen Pokemon per player ------------------------------------------------------------

    /** The Pokemon that holds this player's given Unique now, if they have been given one. It may since have been traded away or fused. */
    public synchronized Optional<UUID> chosenPokemon(UUID playerId) {
        return read(() -> loadChosen(playerId));
    }

    private Optional<UUID> loadChosen(UUID playerId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT pokemon_id FROM chosen_pokemon WHERE player_id = ? AND current = 1")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(UUID.fromString(rows.getString(1))) : Optional.empty(); }
        }
    }

    /** Whether this operation has given its Unique already. */
    public synchronized boolean hasBestowed(UUID operationId) {
        return read(() -> lookupOperation(operationId) != null);
    }

    /**
     * Whether the given Unique in this Pokemon works for {@code ownerId}: only for the player it was given to. In a Transcendent it stays for good, whichever
     * of the two Pokemon brought it; otherwise it must also still be that player's chosen Pokemon. Ask only about a Pokemon that holds one.
     */
    public synchronized boolean worksFor(UUID pokemonId, UUID ownerId) {
        return read(() -> {
            var fusion = loadFusion("host_pokemon_id", pokemonId);
            try (var statement = db.prepareStatement("SELECT 1 FROM chosen_pokemon WHERE player_id = ? AND " + (fusion.isPresent() ? "pokemon_id IN (?, ?)" : "pokemon_id = ? AND current = 1"))) {
                statement.setString(1, ownerId.toString());
                statement.setString(2, pokemonId.toString());
                if (fusion.isPresent()) statement.setString(3, fusion.get().donorId().toString());
                try (var rows = statement.executeQuery()) { return rows.next(); }
            }
        });
    }

    /**
     * Gives a Pokemon a Unique that is only given, in place of the one it has, and takes it from the Pokemon this player chose before, all in one
     * transaction. A Pokemon that was fused keeps it: there the choice is spent. The operation ID stands for the one gift, so a retry with the same Pokemon is
     * a replay and one with another Pokemon is refused.
     */
    public synchronized Outcome bestow(UUID operationId, UUID playerId, UUID pokemonId, String uniqueId, long expectedProfileRevision) {
        Objects.requireNonNull(playerId);
        return run(operationId, "BESTOW|" + playerId + "|" + pokemonId + "|" + uniqueId, () -> {
            var profile = loadProfile(pokemonId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the Pokemon"));
            if (profile.revision() != expectedProfileRevision) throw new StoreException(Code.STALE_PROFILE, "Profile changed since it was shown");
            if (fused(pokemonId)) throw new StoreException(Code.REQUEST_REFUSED, "It is fused, and a Transcendent takes no other power.");
            var progression = new RankedProgression(rules);
            var before = loadChosen(playerId).orElse(null);
            boolean holds = profile.unique() != null && profile.unique().uniqueId().equals(uniqueId);
            if (holds && pokemonId.equals(before)) throw new StoreException(Code.REQUEST_REFUSED, "It holds this power already.");
            // One that sleeps in a traded Pokemon wakes for its new owner.
            var next = holds ? profile.bumped() : progression.bestowUnique(profile, uniqueId, operationId);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            updateProfile(next, profile.revision());
            try (var statement = db.prepareStatement("UPDATE chosen_pokemon SET current = 0 WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                statement.executeUpdate();
            }
            if (before != null && !before.equals(pokemonId) && !fused(before) && !isChosen(before)) {
                var old = loadProfile(before).orElse(null);
                if (old != null && old.unique() != null && old.unique().uniqueId().equals(uniqueId)) updateProfile(progression.withdrawUnique(old, uniqueId), old.revision());
            }
            try (var statement = db.prepareStatement("INSERT INTO chosen_pokemon(operation_id, player_id, pokemon_id, current, chosen_at) VALUES(?, ?, ?, 1, ?)")) {
                statement.setString(1, operationId.toString());
                statement.setString(2, playerId.toString());
                statement.setString(3, pokemonId.toString());
                statement.setLong(4, options.clock().millis());
                statement.executeUpdate();
            }
            return new Fresh(Kind.BESTOW_UNIQUE, playerId, pokemonId, next, null, Map.of(), 0).moved(Map.of(), Map.of(), uniqueId);
        });
    }

    private boolean fused(UUID pokemonId) throws SQLException {
        return loadFusion("host_pokemon_id", pokemonId).isPresent() || loadFusion("donor_pokemon_id", pokemonId).isPresent();
    }

    /** Whether it is any player's chosen Pokemon now. */
    private boolean isChosen(UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT 1 FROM chosen_pokemon WHERE pokemon_id = ? AND current = 1")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    // ---- trophies: an item a player wins once, and that is owed until it is safely in their inventory ---------------------------

    /** Records that the player won this trophy and is owed its item. True only the first time: every later call changes nothing. */
    public synchronized boolean winTrophy(UUID playerId, String trophy) { return saveTrophy(playerId, trophy, "DO NOTHING"); }

    /** Owes the player this trophy's item (again): a placed one that somebody took down goes home this way. */
    public synchronized void oweTrophy(UUID playerId, String trophy) { saveTrophy(playerId, trophy, "DO UPDATE SET owed = 1"); }

    private boolean saveTrophy(UUID playerId, String trophy, String conflict) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(trophy);
        return read(() -> {
            try (var statement = db.prepareStatement("INSERT INTO trophies(player_id, trophy, owed, won_at) VALUES(?, ?, 1, ?) ON CONFLICT(player_id, trophy) " + conflict)) {
                statement.setString(1, playerId.toString());
                statement.setString(2, trophy);
                statement.setLong(3, options.clock().millis());
                return statement.executeUpdate() == 1;
            }
        });
    }

    // --- the Smart Box ----------------------------------------------------------------------------------

    /** How long a Pokemon released through the Smart Box can be taken back. */
    public static final long RELEASE_KEEP_MILLIS = 7L * 86_400_000L;

    /**
     * A move a player made (docs/SIGNATURE-MOVES.md). It belongs to its author; Pokemon learn it from its TMs. {@code pokemonId} is the one it was designed on,
     * or null once that one knows another; {@code replaced} is the move whose place it took there. {@code shared}: in the TM library. {@code locked}: a TM may
     * exist, so its name and power are settled for good. {@code learned}: Pokemon taught by TM. {@code disabled}: staff took it down.
     */
    public record CustomMove(int num, UUID authorId, UUID pokemonId, String name, String spec, String script, String replaced, boolean disabled, boolean shared, boolean locked,
                             int learned, long createdAt) {}

    /** How many moves a player has made, and how many Master Discs they have used up on it. */
    public record CustomMoveCount(int made, int discs) {}

    public static final int FIRST_CUSTOM_MOVE = 20_001;
    private static final String MOVE_COLUMNS = "num, author_id, pokemon_id, name, spec, script, replaced, disabled, shared, locked, learned, created_at";

    public synchronized List<CustomMove> customMoves() {
        return read(() -> {
            var out = new ArrayList<CustomMove>();
            try (var statement = db.prepareStatement("SELECT " + MOVE_COLUMNS + " FROM custom_moves ORDER BY num"); var rows = statement.executeQuery()) {
                while (rows.next()) out.add(customMove(rows));
            }
            return out;
        });
    }

    private static CustomMove customMove(java.sql.ResultSet r) throws SQLException {
        return new CustomMove(r.getInt(1), UUID.fromString(r.getString(2)), r.getString(3) == null ? null : UUID.fromString(r.getString(3)), r.getString(4), r.getString(5), r.getString(6), r.getString(7),
                r.getInt(8) != 0, r.getInt(9) != 0, r.getInt(10) != 0, r.getInt(11), r.getLong(12));
    }

    private Optional<CustomMove> customMove(int num) throws SQLException {
        try (var statement = db.prepareStatement("SELECT " + MOVE_COLUMNS + " FROM custom_moves WHERE num = ?")) {
            statement.setInt(1, num);
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(customMove(rows)) : Optional.empty(); }
        }
    }

    public synchronized CustomMoveCount customMoveCount(UUID author) { return read(() -> countCustomMoves(author)); }

    private CustomMoveCount countCustomMoves(UUID author) throws SQLException {
        try (var statement = db.prepareStatement("SELECT (SELECT COUNT(*) FROM custom_moves WHERE author_id = ?1), COALESCE((SELECT used FROM custom_move_discs WHERE player_id = ?1), 0)")) {
            statement.setString(1, author.toString());
            try (var rows = statement.executeQuery()) { rows.next(); return new CustomMoveCount(rows.getInt(1), rows.getInt(2)); }
        }
    }

    /** Whether a move other than number {@code num}, and other than the Arena move of this Pokemon, has the name. */
    private boolean customNameTaken(String name, int num, UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT 1 FROM custom_moves WHERE name = ?1 AND num <> ?2 UNION ALL SELECT 1 FROM arena_moves WHERE name = ?1 AND pokemon_id <> ?3")) {
            statement.setString(1, name);
            statement.setInt(2, num);
            statement.setString(3, pokemonId == null ? "" : pokemonId.toString());
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    /**
     * Records a new move. Past the {@code free} ones and the discs used so far it takes a Master Disc from the wallet, in the same transaction; a
     * {@link CraftException} when there is none, and nothing has changed. Empty when the name is taken. The Pokemon must not be another move's. The move it had
     * for The Arena becomes this one: its name is free for it, and a takedown by staff stays.
     */
    public synchronized Optional<CustomMove> createCustomMove(UUID operationId, UUID author, UUID pokemonId, String name, String spec, String script, String replaced, int free) {
        var count = customMoveCount(author);
        if (read(() -> customNameTaken(name, 0, pokemonId))) return Optional.empty();
        if (count.made() < free + count.discs()) return transaction(() -> insertCustomMove(author, pokemonId, name, spec, script, replaced));
        var disc = Map.of(MaterialId.MASTER_DISC, 1L);
        run(operationId, "CUSTOM_MOVE|" + author + "|" + pokemonId + "|" + name, () -> {
            var before = loadWallet(author);
            var after = before.debit(disc);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(author, before, after);
            try (var statement = db.prepareStatement("INSERT INTO custom_move_discs(player_id, used) VALUES(?, 1) ON CONFLICT(player_id) DO UPDATE SET used = used + 1")) {
                statement.setString(1, author.toString());
                statement.executeUpdate();
            }
            insertCustomMove(author, pokemonId, name, spec, script, replaced);
            return new Fresh(Kind.SPEND, author, null, null, after, disc, 0).moved(disc, Map.of(), "custom_move");
        });
        return customMoves().stream().filter(m -> m.name().equals(name)).findFirst();
    }

    private Optional<CustomMove> insertCustomMove(UUID author, UUID pokemonId, String name, String spec, String script, String replaced) throws SQLException {
        int num = nextCustomMove();
        boolean disabled;
        try (var statement = db.prepareStatement("DELETE FROM arena_moves WHERE pokemon_id = ? RETURNING disabled")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) { disabled = rows.next() && rows.getInt(1) != 0; }
        }
        try (var statement = db.prepareStatement("INSERT INTO custom_moves(num, author_id, pokemon_id, name, spec, script, replaced, created_at, disabled) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setInt(1, num);
            statement.setString(2, author.toString());
            statement.setString(3, pokemonId.toString());
            statement.setString(4, name);
            statement.setString(5, spec);
            statement.setString(6, script);
            statement.setString(7, replaced);
            statement.setLong(8, options.clock().millis());
            statement.setInt(9, disabled ? 1 : 0);
            statement.executeUpdate();
        }
        return customMove(num);
    }

    private int nextCustomMove() throws SQLException {
        int num;
        // numbers are never used twice, not even after the newest move was deleted: an old TM or Pokemon must not come to mean another move
        try (var statement = db.prepareStatement("SELECT COALESCE(MAX(num) + 1, ?) FROM custom_moves")) {
            statement.setInt(1, FIRST_CUSTOM_MOVE);
            try (var rows = statement.executeQuery()) { rows.next(); num = rows.getInt(1); }
        }
        String last = meta("last_custom_move");
        if (last != null) num = Math.max(num, Integer.parseInt(last) + 1);
        try (var statement = db.prepareStatement("INSERT INTO meta(key, value) VALUES('last_custom_move', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
            statement.setString(1, "" + num);
            statement.executeUpdate();
        }
        return num;
    }

    // --- moves for The Arena only -------------------------------------------------------------------------

    /** A move that only works in The Arena: {@code move} without a Pokemon of its own outside, and the Pokemon it is for. */
    public record ArenaMove(UUID pokemonId, CustomMove move) {}

    private static final String ARENA_MOVE_COLUMNS = "num, author_id, NULL, name, spec, script, replaced, disabled, 0, 0, 0, created_at, pokemon_id";

    public synchronized List<ArenaMove> arenaMoves() {
        return read(() -> {
            var out = new ArrayList<ArenaMove>();
            try (var statement = db.prepareStatement("SELECT " + ARENA_MOVE_COLUMNS + " FROM arena_moves ORDER BY num"); var rows = statement.executeQuery()) {
                while (rows.next()) out.add(new ArenaMove(UUID.fromString(rows.getString(13)), customMove(rows)));
            }
            return out;
        });
    }

    private Optional<ArenaMove> arenaMove(UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT " + ARENA_MOVE_COLUMNS + " FROM arena_moves WHERE pokemon_id = ?")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(new ArenaMove(pokemonId, customMove(rows))) : Optional.empty(); }
        }
    }

    /** Records this Pokemon's Arena move, new or changed, for whoever has it now. A takedown by staff stays. Empty when the name is taken. */
    public synchronized Optional<ArenaMove> saveArenaMove(UUID author, UUID pokemonId, String name, String spec, String script, String replaced) {
        return transaction(() -> {
            if (customNameTaken(name, 0, pokemonId)) return Optional.<ArenaMove>empty();
            var had = arenaMove(pokemonId);
            int num = had.isPresent() ? had.get().move().num() : nextCustomMove();
            try (var statement = db.prepareStatement("INSERT INTO arena_moves(num, author_id, pokemon_id, name, spec, script, replaced, created_at) VALUES(?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8) "
                    + "ON CONFLICT(pokemon_id) DO UPDATE SET author_id = ?2, name = ?4, spec = ?5, script = ?6, replaced = ?7")) {
                statement.setInt(1, num);
                statement.setString(2, author.toString());
                statement.setString(3, pokemonId.toString());
                statement.setString(4, name);
                statement.setString(5, spec);
                statement.setString(6, script);
                statement.setString(7, replaced);
                statement.setLong(8, options.clock().millis());
                statement.executeUpdate();
            }
            return arenaMove(pokemonId);
        });
    }

    public synchronized boolean dropArenaMove(int num) {
        return transaction(() -> {
            try (var statement = db.prepareStatement("DELETE FROM arena_moves WHERE num = ?")) {
                statement.setInt(1, num);
                return statement.executeUpdate() == 1;
            }
        });
    }

    /** Staff take an Arena move down or put it back. */
    public synchronized void disableArenaMove(int num, boolean disabled) {
        transaction(() -> {
            try (var statement = db.prepareStatement("UPDATE arena_moves SET disabled = ? WHERE num = ?")) {
                statement.setInt(1, disabled ? 1 : 0);
                statement.setInt(2, num);
                return statement.executeUpdate();
            }
        });
    }

    /** Changes a move; once locked only its script does. Empty when the name is taken or the move is gone. A takedown by staff stays. */
    public synchronized Optional<CustomMove> changeCustomMove(int num, String name, String spec, String script) {
        return transaction(() -> {
            if (customNameTaken(name, num, null)) return Optional.<CustomMove>empty();
            try (var statement = db.prepareStatement("UPDATE custom_moves SET script = ?1, name = CASE locked WHEN 0 THEN ?2 ELSE name END, spec = CASE locked WHEN 0 THEN ?3 ELSE spec END WHERE num = ?4")) {
                statement.setString(1, script);
                statement.setString(2, name);
                statement.setString(3, spec);
                statement.setInt(4, num);
                statement.executeUpdate();
            }
            return customMove(num);
        });
    }

    /** Lets go of a move nobody can have a TM of, which frees its author's place for another. False when it is locked: it stays, off its Pokemon. */
    public synchronized boolean dropCustomMove(int num) {
        return transaction(() -> {
            try (var statement = db.prepareStatement("DELETE FROM custom_moves WHERE num = ? AND locked = 0")) {
                statement.setInt(1, num);
                if (statement.executeUpdate() > 0) return true;
            }
            updateCustomMove("pokemon_id = NULL", num);
            return false;
        });
    }

    public enum MoveChange {
        /** Its Pokemon knows another custom move now. */ PARK("pokemon_id = NULL"),
        /** Staff took it down. */ DISABLE("disabled = 1"), ENABLE("disabled = 0"),
        SHARE("shared = 1, locked = 1"), UNSHARE("shared = 0"),
        /** A TM of it was made. */ PRESS("locked = 1"),
        /** A Pokemon learned it from a TM. */ LEARN("learned = learned + 1");

        private final String set;
        MoveChange(String set) { this.set = set; }
    }

    /** Makes one change to a move and returns it as it is now; empty when it is gone. */
    public synchronized Optional<CustomMove> customMove(int num, MoveChange change) {
        return transaction(() -> { updateCustomMove(change.set, num); return customMove(num); });
    }

    private void updateCustomMove(String set, int num) throws SQLException {
        try (var statement = db.prepareStatement("UPDATE custom_moves SET " + set + " WHERE num = ?")) {
            statement.setInt(1, num);
            statement.executeUpdate();
        }
    }

    /**
     * Whether a finished Charter held a Master Disc: rolled once for each operation, with the store's secret in the dice, and paid as a voucher item. The answer
     * is true only the first time it is paid. A roll that found nothing is not recorded: asked again it finds nothing again.
     */
    public synchronized boolean payMasterDisc(UUID operationId, UUID playerId, int percent) {
        if (percent <= 0) return false;
        try {
            var mac = java.security.MessageDigest.getInstance("SHA-256");
            mac.update(wildSecret);
            mac.update(("master-disc|" + operationId + "|" + playerId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (Integer.remainderUnsigned(java.nio.ByteBuffer.wrap(mac.digest()).getInt(), 100) >= percent) return false;
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        var disc = Map.of(MaterialId.MASTER_DISC, 1L);
        boolean first = !grant(operationId, playerId, disc, "charter").replayed();
        // its own operation, so a crash between the two is mended by the next asking
        issueRewardVouchers(UUID.nameUUIDFromBytes(("voucher|" + operationId).getBytes(java.nio.charset.StandardCharsets.UTF_8)), playerId, disc);
        return first;
    }

    /** Every locked Pokemon and who locked it, for the in-memory mirror the event checks read. */
    public synchronized Map<UUID, UUID> keptPokemon() {
        return read(() -> {
            var out = new HashMap<UUID, UUID>();
            try (var statement = db.prepareStatement("SELECT pokemon_id, player_id FROM kept_pokemon"); var rows = statement.executeQuery()) {
                while (rows.next()) out.put(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)));
            }
            return out;
        });
    }

    /** Locks or unlocks a Pokemon. A lock belongs to whoever set it last, so one left behind by a former owner is taken over. */
    public synchronized void keepPokemon(UUID playerId, UUID pokemonId, boolean kept) {
        read(() -> {
            try (var statement = db.prepareStatement(kept
                    ? "INSERT INTO kept_pokemon(pokemon_id, player_id, kept_at) VALUES(?, ?, ?) ON CONFLICT(pokemon_id) DO UPDATE SET player_id = excluded.player_id, kept_at = excluded.kept_at"
                    : "DELETE FROM kept_pokemon WHERE pokemon_id = ?")) {
                statement.setString(1, pokemonId.toString());
                if (kept) {
                    statement.setString(2, playerId.toString());
                    statement.setLong(3, options.clock().millis());
                }
                return statement.executeUpdate();
            }
        });
    }

    /** A Pokemon a player let go, exactly as Cobblemon saved it. {@code body} is null in a listing. */
    public record Released(UUID pokemonId, UUID playerId, String label, String sprite, byte[] body, long releasedAt) {}

    /**
     * Writes down Pokemon about to be released, all or none. Call it BEFORE removing them from the player: a crash in between leaves the Pokemon in both
     * places, which {@link #forgetReleased} settles at the next login, never in neither.
     */
    public synchronized void recordReleased(List<Released> pokemon) {
        transaction(() -> {
            try (var statement = db.prepareStatement("INSERT INTO released_pokemon(pokemon_id, player_id, label, sprite, body, released_at) VALUES(?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(pokemon_id) DO UPDATE SET player_id = excluded.player_id, label = excluded.label, sprite = excluded.sprite, body = excluded.body, released_at = excluded.released_at")) {
                for (var p : pokemon) {
                    statement.setString(1, p.pokemonId().toString());
                    statement.setString(2, p.playerId().toString());
                    statement.setString(3, p.label());
                    statement.setString(4, p.sprite());
                    statement.setBytes(5, p.body());
                    statement.setLong(6, options.clock().millis());
                    statement.executeUpdate();
                }
            }
            return pokemon.size();
        });
    }

    /** What this player can still take back, newest first, without the bodies. */
    public synchronized List<Released> released(UUID playerId) {
        return read(() -> {
            var out = new ArrayList<Released>();
            try (var statement = db.prepareStatement("SELECT pokemon_id, label, sprite, released_at FROM released_pokemon WHERE player_id = ? AND released_at > ? ORDER BY released_at DESC, rowid DESC")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, options.clock().millis() - RELEASE_KEEP_MILLIS);
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) out.add(new Released(UUID.fromString(rows.getString(1)), playerId, rows.getString(2), rows.getString(3), null, rows.getLong(4)));
                }
            }
            return out;
        });
    }

    /** One released Pokemon with its body, if this player released it and the week is not over. */
    public synchronized Optional<Released> releasedPokemon(UUID playerId, UUID pokemonId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT label, sprite, body, released_at FROM released_pokemon WHERE player_id = ? AND pokemon_id = ? AND released_at > ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, pokemonId.toString());
                statement.setLong(3, options.clock().millis() - RELEASE_KEEP_MILLIS);
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(new Released(pokemonId, playerId, rows.getString(1), rows.getString(2), rows.getBytes(3), rows.getLong(4)))
                            : Optional.<Released>empty();
                }
            }
        });
    }

    /** Drops a released Pokemon's record (it is back with its owner). True for the one caller that dropped it, so it can be handed out only once. */
    public synchronized boolean forgetReleased(UUID pokemonId) {
        return read(() -> {
            try (var statement = db.prepareStatement("DELETE FROM released_pokemon WHERE pokemon_id = ?")) {
                statement.setString(1, pokemonId.toString());
                return statement.executeUpdate() == 1;
            }
        });
    }

    /** Clears out released Pokemon whose week is over; returns how many. */
    public synchronized int purgeReleased() {
        return read(() -> {
            try (var statement = db.prepareStatement("DELETE FROM released_pokemon WHERE released_at <= ?")) {
                statement.setLong(1, options.clock().millis() - RELEASE_KEEP_MILLIS);
                return statement.executeUpdate();
            }
        });
    }

    /** When each of these Pokemon was first recorded (caught, hatched or given); one without a record is missing from the map. */
    public synchronized Map<UUID, Long> recordedAt(java.util.Collection<UUID> pokemon) {
        if (pokemon.isEmpty()) return Map.of();
        return read(() -> {
            var out = new HashMap<UUID, Long>();
            // the partial index operations_acquired answers this without reading the operations themselves
            try (var statement = db.prepareStatement("SELECT MIN(committed_at) FROM operations WHERE pokemon_id = ? AND kind IN ('ACQUIRE', 'MIGRATE')")) {
                for (var id : pokemon) {
                    statement.setString(1, id.toString());
                    try (var rows = statement.executeQuery()) {
                        if (rows.next()) {
                            long at = rows.getLong(1);
                            if (!rows.wasNull()) out.put(id, at);
                        }
                    }
                }
            }
            return out;
        });
    }

    // --- Welcome Back ------------------------------------------------------------------------------------

    /** When a player was last here, what was noted down as they left, and whether they want the card. */
    public record LastSeen(long at, String note, boolean card) {}

    public synchronized Optional<LastSeen> lastSeen(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT seen_at, note, card FROM last_seen WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(new LastSeen(rows.getLong(1), rows.getString(2), rows.getInt(3) == 1)) : Optional.<LastSeen>empty();
                }
            }
        });
    }

    public synchronized void seen(UUID playerId, String note) {
        read(() -> {
            try (var statement = db.prepareStatement("INSERT INTO last_seen(player_id, seen_at, note) VALUES(?, ?, ?) "
                    + "ON CONFLICT(player_id) DO UPDATE SET seen_at = excluded.seen_at, note = excluded.note")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, options.clock().millis());
                statement.setString(3, note);
                return statement.executeUpdate();
            }
        });
    }

    /** Whether the player was told once that a level 100 Pokemon can have a move of their own. */
    public synchronized boolean customMoveTold(UUID playerId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT 1 FROM custom_move_told WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) { return rows.next(); }
            }
        });
    }

    public synchronized void tellCustomMove(UUID playerId) {
        read(() -> {
            try (var statement = db.prepareStatement("INSERT OR IGNORE INTO custom_move_told(player_id) VALUES(?)")) {
                statement.setString(1, playerId.toString());
                return statement.executeUpdate();
            }
        });
    }

    /** Turns the welcome card on or off for a player. */
    public synchronized void welcomeCard(UUID playerId, boolean on) {
        read(() -> {
            try (var statement = db.prepareStatement("INSERT INTO last_seen(player_id, seen_at, note, card) VALUES(?, ?, '', ?) ON CONFLICT(player_id) DO UPDATE SET card = excluded.card")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, options.clock().millis());
                statement.setInt(3, on ? 1 : 0);
                return statement.executeUpdate();
            }
        });
    }

    /** The trophies whose item this player has not received yet. */
    public synchronized List<String> owedTrophies(UUID playerId) {
        return read(() -> {
            var out = new ArrayList<String>();
            try (var statement = db.prepareStatement("SELECT trophy FROM trophies WHERE player_id = ? AND owed = 1 ORDER BY trophy")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) { while (rows.next()) out.add(rows.getString(1)); }
            }
            return List.copyOf(out);
        });
    }

    /** The item is in the player's saved inventory: nothing is owed any more. */
    public synchronized void trophyDelivered(UUID playerId, String trophy) {
        read(() -> {
            try (var statement = db.prepareStatement("UPDATE trophies SET owed = 0 WHERE player_id = ? AND trophy = ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, trophy);
                return statement.executeUpdate();
            }
        });
    }

    // ---- vouchers: wallet currency as tradable items -------------------------------------------------------

    /** The batch id a mint with this operation ID gets, so the caller (and a replay) knows it without asking the store. */
    public static UUID voucherBatchId(UUID operationId) {
        return UUID.nameUUIDFromBytes(("voucher|" + operationId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * Withdraws {@code amount} of a material from the wallet into a new voucher batch, in one transaction (the wallet pays the amount plus the
     * {@link CurrencyItems#withdrawalFee fee}, the batch holds the amount; a bound material such as a Tower Mark is refused): the debit and the batch row commit
     * together. The batch is not yet {@code delivered}; the caller hands the items over and then calls {@link #markVoucherDelivered}.
     * Idempotent per operation ID. At most {@link #MAX_MINT} units.
     */
    public synchronized Outcome mintVoucher(UUID operationId, UUID playerId, MaterialId material, long amount, long expectedWalletRevision) {
        if (amount < 1 || amount > MAX_MINT) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "A withdrawal is 1 to " + MAX_MINT);
        if (!CurrencyItems.spec(material).tradable())
            throw new CraftException(CraftException.Reason.INVALID_AMOUNT, CurrencyItems.spec(material).name() + " is bound to you and cannot be withdrawn");
        return run(operationId, "MINT|" + playerId + "|" + material.id() + "|" + amount + "|" + expectedWalletRevision, () -> {
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var debit = Map.of(material, amount + CurrencyItems.withdrawalFee(amount));
            var after = before.debit(debit);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            insertVoucher(voucherBatchId(operationId), playerId, material, amount);
            return new Fresh(Kind.MINT_VOUCHER, playerId, null, null, after, Map.of(material, amount), 0).moved(debit, Map.of(), "voucher");
        });
    }

    /** The batch id the reward-voucher issue with this operation ID gives one material. */
    public static UUID rewardBatchId(UUID operationId, MaterialId material) {
        return UUID.nameUUIDFromBytes(("reward_voucher|" + operationId + "|" + material.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * Physical rewards: moves a reward the wallet was just paid into voucher batches, so it reaches the player as items to read and deposit. One
     * transaction: the wallet is debited exactly these amounts (no withdrawal fee, it is not a withdrawal) and one undelivered batch per material is
     * opened; delivery then works like a withdrawal's ({@link #undeliveredVouchers}). Bound materials (Tower Marks) are skipped and stay in the wallet,
     * as do amounts over {@link #MAX_MINT}. Idempotent per operation ID. A crash before this commits leaves the reward in the wallet, never lost or doubled.
     *
     * @return the materials actually turned into vouchers
     */
    public synchronized Map<MaterialId, Long> issueRewardVouchers(UUID operationId, UUID playerId, Map<MaterialId, Long> paid) {
        var issued = new java.util.EnumMap<MaterialId, Long>(MaterialId.class);
        paid.forEach((material, amount) -> {
            if (amount != null && amount > 0 && amount <= MAX_MINT && CurrencyItems.spec(material).tradable()) issued.put(material, amount);
        });
        if (issued.isEmpty()) return Map.of();
        var canonical = new TreeMap<String, Long>();
        issued.forEach((id, amount) -> canonical.put(id.id(), amount));
        run(operationId, "REWARD_VOUCHERS|" + playerId + "|" + canonical, () -> {
            var before = loadWallet(playerId);
            var after = before.debit(issued);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            for (var entry : issued.entrySet()) insertVoucher(rewardBatchId(operationId, entry.getKey()), playerId, entry.getKey(), entry.getValue());
            return new Fresh(Kind.MINT_VOUCHER, playerId, null, null, after, Map.copyOf(issued), 0).moved(Map.copyOf(issued), Map.of(), "reward_voucher");
        });
        return Map.copyOf(issued);
    }

    /** Records that the items of a batch reached the player. Safe to repeat. */
    public synchronized void markVoucherDelivered(UUID batchId) {
        transaction(() -> {
            try (var statement = db.prepareStatement("UPDATE vouchers SET delivered = 1 WHERE batch_id = ?")) {
                statement.setString(1, batchId.toString());
                statement.executeUpdate();
            }
            return null;
        });
    }

    /**
     * The batch a waiting drop's items should carry so that they stack with the player's earlier ones: their first delivered batch of that
     * material, or the drop's own when there is none. Changes nothing.
     */
    public synchronized UUID stackingBatch(UUID batchId) {
        return read(() -> {
            var drop = loadVoucher(batchId).orElseThrow(() -> new StoreException(Code.UNKNOWN_VOUCHER, "No such voucher batch"));
            return stackingBatch(drop);
        });
    }

    private UUID stackingBatch(Voucher drop) throws SQLException {
        try (var statement = db.prepareStatement("SELECT batch_id FROM vouchers WHERE player_id = ? AND material_id = ? AND delivered = 1 AND batch_id <> ? "
                + "ORDER BY created_at, batch_id LIMIT 1")) {
            statement.setString(1, drop.playerId().toString());
            statement.setString(2, drop.material().id());
            statement.setString(3, drop.batchId().toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? UUID.fromString(rows.getString(1)) : drop.batchId(); }
        }
    }

    /**
     * Moves everything a waiting drop still has into its {@link #stackingBatch} and records it as delivered, in one commit; the caller then hands
     * over that many items of the batch returned. No unit is made or lost, and a drop already delivered moves nothing and answers empty. The units
     * join the older batch, never the other way round, so items the player already has stay good whatever happens next.
     */
    public synchronized Optional<UUID> stackVoucher(UUID batchId) {
        return transaction(() -> {
            var drop = loadVoucher(batchId).orElseThrow(() -> new StoreException(Code.UNKNOWN_VOUCHER, "No such voucher batch"));
            if (drop.delivered()) return Optional.<UUID>empty();
            var into = stackingBatch(drop);
            if (!into.equals(batchId)) {
                try (var add = db.prepareStatement("UPDATE vouchers SET minted = minted + ?, outstanding = outstanding + ? WHERE batch_id = ?")) {
                    add.setLong(1, drop.outstanding());
                    add.setLong(2, drop.outstanding());
                    add.setString(3, into.toString());
                    add.executeUpdate();
                }
            }
            try (var close = db.prepareStatement("UPDATE vouchers SET delivered = ?, outstanding = ? WHERE batch_id = ?")) {
                close.setInt(1, into.equals(batchId) ? 1 : 2);               // 2: moved into another batch, so no later drop joins this one
                close.setLong(2, into.equals(batchId) ? drop.outstanding() : 0);
                close.setString(3, batchId.toString());
                close.executeUpdate();
            }
            return Optional.of(into);
        });
    }

    /** Batches minted for this player whose items were never confirmed delivered (a crash or a full inventory): hand them over again. */
    public synchronized List<Voucher> undeliveredVouchers(UUID playerId) {
        return read(() -> {
            var out = new ArrayList<Voucher>();
            try (var statement = db.prepareStatement(
                    "SELECT batch_id, player_id, material_id, minted, outstanding, delivered, created_at FROM vouchers WHERE player_id = ? AND delivered = 0 AND outstanding > 0")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) { while (rows.next()) out.add(readVoucher(rows)); }
            }
            return out;
        });
    }

    public synchronized Optional<Voucher> voucher(UUID batchId) { return read(() -> loadVoucher(batchId)); }

    /** For use inside an operation: {@link #voucher} commits, which would keep whatever the operation had written so far. */
    private Optional<Voucher> loadVoucher(UUID batchId) throws SQLException {
        try (var statement = db.prepareStatement(
                "SELECT batch_id, player_id, material_id, minted, outstanding, delivered, created_at FROM vouchers WHERE batch_id = ?")) {
            statement.setString(1, batchId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(readVoucher(rows)) : Optional.<Voucher>empty(); }
        }
    }

    private Voucher readVoucher(java.sql.ResultSet rows) throws SQLException {
        return new Voucher(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), MaterialId.fromId(rows.getString(3)),
                rows.getLong(4), rows.getLong(5), rows.getInt(6) != 0, rows.getLong(7));
    }

    /**
     * Credits the redeemer for the units of a batch they hold, never more than the batch still has outstanding: the rest of {@code amount} are
     * counterfeit or already redeemed and credit nothing. The voucher is a bearer instrument, so the redeemer need not be the player it was
     * minted for. The credited amount comes back in {@link Outcome#cost()} (empty when nothing was left). Idempotent per operation ID. An unknown
     * batch throws {@link Code#UNKNOWN_VOUCHER} and records nothing.
     */
    public synchronized Outcome redeemVoucher(UUID operationId, UUID redeemerId, UUID batchId, long amount) {
        if (amount < 1) throw new CraftException(CraftException.Reason.INVALID_AMOUNT, "Nothing to redeem");
        return run(operationId, "REDEEM|" + redeemerId + "|" + batchId + "|" + amount, () -> {
            Voucher batch;
            try (var statement = db.prepareStatement(
                    "SELECT batch_id, player_id, material_id, minted, outstanding, delivered, created_at FROM vouchers WHERE batch_id = ?")) {
                statement.setString(1, batchId.toString());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) throw new StoreException(Code.UNKNOWN_VOUCHER, "No such voucher batch");
                    batch = readVoucher(rows);
                }
            }
            if (CharterRules.ITEMS_ONLY.contains(batch.material()))
                throw new CraftException(CraftException.Reason.INVALID_AMOUNT,
                        CurrencyItems.spec(batch.material()).name() + " stays an item and cannot be deposited");
            long credit = Math.min(amount, batch.outstanding());
            var before = loadWallet(redeemerId);
            if (credit < 1) return new Fresh(Kind.REDEEM_VOUCHER, redeemerId, null, null, before, Map.of(), 0);
            var after = before.credit(Map.of(batch.material(), credit));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(redeemerId, before, after);
            try (var statement = db.prepareStatement("UPDATE vouchers SET outstanding = outstanding - ? WHERE batch_id = ?")) {
                statement.setLong(1, credit);
                statement.setString(2, batchId.toString());
                statement.executeUpdate();
            }
            return new Fresh(Kind.REDEEM_VOUCHER, redeemerId, null, null, after, Map.of(batch.material(), credit), 0).moved(Map.of(), Map.of(batch.material(), credit), "voucher");
        });
    }

    /** Executes one confirmed craft: revision checks, domain transition, debit, writes and result record. */
    public synchronized Outcome craft(CraftRequest request) {
        return run(request.operationId(), request.canonical(), () -> {
            var profile = loadProfile(request.pokemonId())
                    .orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for that Pokemon"));
            if (profile.revision() != request.expectedProfileRevision())
                throw new StoreException(Code.STALE_PROFILE, "Profile changed since it was shown");
            MaterialWallet before = null;
            if (request.playerId() != null) {
                before = loadWallet(request.playerId());
                if (request.expectedWalletRevision() != CraftRequest.ANY_REVISION
                        && before.revision() != request.expectedWalletRevision())
                    throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            }
            var progression = new RankedProgression(rules);
            var random = options.random();
            ProfileV1 next;
            Map<MaterialId, Long> cost = Map.of();
            int credits = 0;
            switch (request.kind()) {
                case OBSERVE_LEVEL -> next = progression.observeLevel(profile, request.level()).profile();
                default -> {
                    var result = switch (request.kind()) {
                        case UPGRADE -> progression.upgrade(profile, request.target(), random);
                        case REFORGE -> progression.reforge(profile, request.target(), request.types(), random);
                        case REFINE -> progression.refine(profile, request.target(), random);
                        case PERFECT -> progression.perfect(profile, request.target());
                        case OVERREACH -> progression.overreach(profile, request.target(), random);
                        case PROMOTE -> progression.promote(profile, request.types(), random);
                        case AWARD_ATTUNEMENT -> progression.awardAttunement(profile, request.level());
                        case INSTALL_UNIQUE -> progression.installUnique(profile, request.target(), request.operationId());
                        case REPLACE_UNIQUE -> progression.replaceUnique(profile, request.target(), request.operationId());
                        case RESPEC_RANKS -> progression.respecRanks(profile, random);
                        case RESPEC_UNIQUE -> progression.respecUnique(profile, request.target(), request.operationId());
                        default -> throw new IllegalStateException("Unreachable craft kind");
                    };
                    next = result.profile();
                    cost = result.cost();
                    credits = result.creditsSpent();
                }
            }
            MaterialWallet after = before == null ? null : before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            if (next != profile) {
                updateProfile(next, profile.revision());
                var added = new TreeSet<>(next.awardedMilestones());
                added.removeAll(profile.awardedMilestones());
                recordMilestones(next.profileId(), added, request.operationId());
            }
            if (after != null && after != before) saveWallet(request.playerId(), before, after);
            return new Fresh(request.kind(), request.playerId(), request.pokemonId(), next, after, cost, credits).moved(cost, Map.of(), "");
        }, request.kind() == Kind.OBSERVE_LEVEL);
    }

    /** The fusion that made this Pokemon a Transcendent, if any. */
    public synchronized Optional<Fusion> fusion(UUID hostId) {
        return read(() -> loadFusion("host_pokemon_id", hostId));
    }

    /** The fusion that consumed this Pokemon as a donor, if any: the Pokemon must be gone, and the caller finishes removing it. */
    public synchronized Optional<Fusion> consumedBy(UUID donorId) {
        return read(() -> loadFusion("donor_pokemon_id", donorId));
    }

    /** Every Pokemon that is a Transcendent host or a consumed donor, in one read: a screen listing candidates asks this once, not once each. */
    public synchronized Set<UUID> fusedPokemon() {
        return read(() -> {
            var ids = new HashSet<UUID>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery("SELECT host_pokemon_id, donor_pokemon_id FROM fusions")) {
                while (rows.next()) {
                    ids.add(UUID.fromString(rows.getString(1)));
                    ids.add(UUID.fromString(rows.getString(2)));
                }
            }
            return ids;
        });
    }

    private Optional<Fusion> loadFusion(String column, UUID id) throws SQLException {
        try (var statement = db.prepareStatement("SELECT host_pokemon_id, donor_pokemon_id, host_species, donor_species, host_unique,"
                + " donor_unique, operation_id, fused_at FROM fusions WHERE " + column + " = ?")) {
            statement.setString(1, id.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new Fusion(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), rows.getString(3),
                        rows.getString(4), rows.getString(5), rows.getString(6), UUID.fromString(rows.getString(7)), rows.getLong(8)));
            }
        }
    }

    /**
     * Executes one confirmed fusion in one transaction: both revisions and the wallet are checked, {@link FusionRules} decides, the
     * price is debited, the fusion is recorded and the host revision advances. The donor profile row is left in place (like a
     * released Pokemon); the application service removes the donor Pokemon after this commits, and a replay of the same operation
     * ID returns the first result so an interrupted removal can be finished.
     */
    public synchronized Outcome fuse(FuseRequest request) {
        return fuse(request, false);
    }

    /**
     * As {@link #fuse(FuseRequest)}, for a fusion made at a Project Fusion Fuser: the same rules, price and record, plus a {@link Bond}
     * row in the same transaction. The donor is not consumed: it lives on inside the host, so the caller removes nothing. The price is
     * recorded so {@link #unbond} can refund exactly what was paid if the Fuser never finishes.
     */
    public synchronized Outcome bond(FuseRequest request) {
        return fuse(request, true);
    }

    /** The Fuser bond this Pokemon is the host or the donor of, if any. */
    public synchronized Optional<Bond> bondOf(UUID pokemonId) {
        return read(() -> {
            try (var statement = db.prepareStatement("SELECT host_pokemon_id, donor_pokemon_id, player_id, fuse_operation_id, price, bonded_at"
                    + " FROM bonds WHERE host_pokemon_id = ? OR donor_pokemon_id = ?")) {
                statement.setString(1, pokemonId.toString());
                statement.setString(2, pokemonId.toString());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) return Optional.empty();
                    return Optional.of(new Bond(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)),
                            UUID.fromString(rows.getString(3)), UUID.fromString(rows.getString(4)), decodePrice(rows.getString(5)), rows.getLong(6)));
                }
            }
        });
    }

    /**
     * Undoes a Fuser bond whose Fuser never finished (the server stopped mid-fusion, or the Fuser failed and handed both Pokemon back):
     * the fusion and bond rows are removed, the recorded price is credited back to the player who paid it, and the host revision
     * advances. Idempotent per operation ID; refused when {@code hostId} holds no bond.
     */
    public synchronized Outcome unbond(UUID operationId, UUID hostId) {
        return run(operationId, "UNBOND|" + hostId, () -> {
            Bond bond;
            try (var statement = db.prepareStatement("SELECT donor_pokemon_id, player_id, fuse_operation_id, price, bonded_at FROM bonds WHERE host_pokemon_id = ?")) {
                statement.setString(1, hostId.toString());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) throw new StoreException(Code.NOT_BONDED, "That Pokemon holds no Fuser bond");
                    bond = new Bond(hostId, UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), UUID.fromString(rows.getString(3)),
                            decodePrice(rows.getString(4)), rows.getLong(5));
                }
            }
            var host = loadProfile(hostId).orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the host"));
            for (String table : new String[] {"bonds", "fusions"}) {
                try (var statement = db.prepareStatement("DELETE FROM " + table + " WHERE host_pokemon_id = ?")) {
                    statement.setString(1, hostId.toString());
                    statement.executeUpdate();
                }
            }
            var before = loadWallet(bond.playerId());
            var after = before.credit(bond.price());
            var next = host.bumped();
            updateProfile(next, host.revision());
            saveWallet(bond.playerId(), before, after);
            return new Fresh(Kind.UNBOND, bond.playerId(), hostId, next, after, bond.price(), 0).moved(Map.of(), bond.price(), "");
        });
    }

    /** {@code DUST=600,FACET=30}: the price a bond row keeps, in material order. Package-visible for the tests. */
    static String encodePrice(Map<MaterialId, Long> price) {
        var out = new StringBuilder();
        new java.util.TreeMap<>(price).forEach((material, amount) -> {
            if (amount == null || amount <= 0) return;
            out.append(out.length() == 0 ? "" : ",").append(material.name()).append('=').append(amount);
        });
        return out.toString();
    }

    static Map<MaterialId, Long> decodePrice(String text) {
        var out = new java.util.EnumMap<MaterialId, Long>(MaterialId.class);
        if (text == null || text.isBlank()) return out;
        for (String part : text.split(",")) {
            int eq = part.indexOf('=');
            if (eq <= 0) throw new StoreException(Code.STORED_DATA_INVALID, "Unreadable bond price: " + text);
            try {
                out.merge(MaterialId.valueOf(part.substring(0, eq)), Long.parseLong(part.substring(eq + 1)), Long::sum);
            } catch (IllegalArgumentException exception) {
                throw new StoreException(Code.STORED_DATA_INVALID, "Unreadable bond price: " + text, exception);
            }
        }
        return out;
    }

    private Outcome fuse(FuseRequest request, boolean bond) {
        return run(request.operationId(), (bond ? "BOND|" : "") + request.canonical(), () -> {
            var host = loadProfile(request.hostId())
                    .orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the host"));
            var donor = loadProfile(request.donorId())
                    .orElseThrow(() -> new StoreException(Code.UNKNOWN_PROFILE, "No profile for the donor"));
            if (host.revision() != request.expectedHostRevision() || donor.revision() != request.expectedDonorRevision())
                throw new StoreException(Code.STALE_PROFILE, "A profile changed since it was shown");
            var before = loadWallet(request.playerId());
            if (request.expectedWalletRevision() != CraftRequest.ANY_REVISION && before.revision() != request.expectedWalletRevision())
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            boolean hostFused = loadFusion("host_pokemon_id", request.hostId()).isPresent() || loadFusion("donor_pokemon_id", request.hostId()).isPresent();
            boolean donorFused = loadFusion("host_pokemon_id", request.donorId()).isPresent() || loadFusion("donor_pokemon_id", request.donorId()).isPresent();
            FusionRules.check(host, hostFused, donor, donorFused, before);
            var cost = FusionRules.cost();
            var after = before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            try (var statement = db.prepareStatement("INSERT INTO fusions(host_pokemon_id, donor_pokemon_id, host_species, donor_species,"
                    + " host_unique, donor_unique, operation_id, fused_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, request.hostId().toString());
                statement.setString(2, request.donorId().toString());
                statement.setString(3, request.hostSpecies());
                statement.setString(4, request.donorSpecies());
                statement.setString(5, host.unique().uniqueId());
                statement.setString(6, donor.unique().uniqueId());
                statement.setString(7, request.operationId().toString());
                statement.setLong(8, options.clock().millis());
                statement.executeUpdate();
            }
            if (bond) {
                try (var statement = db.prepareStatement("INSERT INTO bonds(host_pokemon_id, donor_pokemon_id, player_id, fuse_operation_id, price, bonded_at)"
                        + " VALUES(?, ?, ?, ?, ?, ?)")) {
                    statement.setString(1, request.hostId().toString());
                    statement.setString(2, request.donorId().toString());
                    statement.setString(3, request.playerId().toString());
                    statement.setString(4, request.operationId().toString());
                    statement.setString(5, encodePrice(cost));
                    statement.setLong(6, options.clock().millis());
                    statement.executeUpdate();
                }
            }
            var next = host.bumped();
            updateProfile(next, host.revision());
            saveWallet(request.playerId(), before, after);
            return new Fresh(Kind.FUSE, request.playerId(), request.hostId(), next, after, cost, 0).moved(cost, Map.of(), "");
        });
    }

    // ---- Field Research (docs/FIELD-RESEARCH-DESIGN.md): research, Bench studies, bound items, serums ----------------------------------------
    //
    // Every change is one transaction under an operation ID, so a retried or doubled call replays. Refusals throw ResearchException before
    // anything is written: nothing is recorded and the same request can be made again. The domain classes hold the rules; this section only
    // loads the facts from the database (never from the caller where the database knows them) and writes the result.

    private void createResearchTables() throws SQLException {
        try (var statement = db.createStatement()) {
            // Points and boss research per (player, species); the family meter is always recomputed from these, capped by the current shares.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_awards(
                        player_id TEXT NOT NULL,
                        species TEXT NOT NULL,
                        points INTEGER NOT NULL DEFAULT 0 CHECK(points >= 0),
                        boss_percent INTEGER NOT NULL DEFAULT 0 CHECK(boss_percent BETWEEN 0 AND 100),
                        PRIMARY KEY(player_id, species)) STRICT""");
            // Per-player counters per UTC day or week (serum crafts, Beacons).
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_days(
                        player_id TEXT NOT NULL,
                        counter TEXT NOT NULL,
                        period INTEGER NOT NULL,
                        used INTEGER NOT NULL CHECK(used >= 0),
                        PRIMARY KEY(player_id, counter, period)) STRICT""");
            // Bound items: Boss Samples (per species) and Data Drives (species "").
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_items(
                        player_id TEXT NOT NULL,
                        item TEXT NOT NULL,
                        species TEXT NOT NULL,
                        count INTEGER NOT NULL CHECK(count >= 0),
                        PRIMARY KEY(player_id, item, species)) STRICT""");
            // One running study per player and per Pokemon: the unique keys are the hard guarantee behind the friendly checks.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_jobs(
                        job_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL UNIQUE,
                        pokemon_id TEXT NOT NULL UNIQUE,
                        species TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        started_at INTEGER NOT NULL,
                        ends_at INTEGER NOT NULL CHECK(ends_at > started_at)) STRICT""");
            // The Professor's daily goal (DailyGoal): one row per UTC day with its target, spotlight family and, once the goal fills, the boosted family; who gave how much; how
            // many studies each family got. All written inside the study's own collect transaction, so a study is counted once.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_goal_days(
                        day INTEGER PRIMARY KEY,
                        target INTEGER NOT NULL CHECK(target > 0),
                        spotlight TEXT NOT NULL,
                        progress INTEGER NOT NULL DEFAULT 0 CHECK(progress >= 0),
                        boost_family TEXT NOT NULL DEFAULT '',
                        boost_until INTEGER NOT NULL DEFAULT 0,
                        announced INTEGER NOT NULL DEFAULT 0) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_goal_players(
                        day INTEGER NOT NULL,
                        player_id TEXT NOT NULL,
                        n INTEGER NOT NULL CHECK(n > 0),
                        PRIMARY KEY(day, player_id)) STRICT""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_goal_families(
                        day INTEGER NOT NULL,
                        family TEXT NOT NULL,
                        n INTEGER NOT NULL CHECK(n > 0),
                        PRIMARY KEY(day, family)) STRICT""");
            // One armed serum per (player, family).
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_armed(
                        player_id TEXT NOT NULL,
                        family_id TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        stats TEXT NOT NULL,
                        arm_operation TEXT NOT NULL,
                        armed_at INTEGER NOT NULL,
                        PRIMARY KEY(player_id, family_id)) STRICT""");
            // What a serum did to a caught Pokemon: the IVs to project. A crash between this commit and the IV write is repaired from here
            // (the write only raises values, so applying it twice is harmless); the Pokemon's ID as the key means one serum per capture.
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS research_serum_uses(
                        pokemon_id TEXT PRIMARY KEY,
                        player_id TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        ivs TEXT NOT NULL,
                        raised TEXT NOT NULL,
                        projected INTEGER NOT NULL DEFAULT 0,
                        used_at INTEGER NOT NULL) STRICT""");
            statement.execute("CREATE INDEX IF NOT EXISTS research_serum_uses_pending ON research_serum_uses(projected)");
        }
    }

    /** One player's research. */
    public synchronized ResearchLedger researchLedger(UUID playerId) {
        return read(() -> loadResearch(playerId));
    }

    /** The bound items of one kind a player holds, by species ("" for a Data Drive); only positive counts. */
    public synchronized Map<String, Integer> researchItems(UUID playerId, FieldResearch.Item item) {
        return read(() -> loadItems(playerId, item));
    }

    /** The player's running Bench study, if any. */
    public synchronized Optional<BenchStudies.Study> researchStudy(UUID playerId) {
        return read(() -> loadStudy("player_id", playerId));
    }

    /** A trainer and the research points they have earned over every species (the facility's board). */
    public record ResearchLeader(UUID player, int points) {}

    /** The trainers with the most research points, most first (ties by player id, so the board never flickers); only those with any. */
    public synchronized List<ResearchLeader> researchLeaders(int limit) {
        return read(() -> {
            var out = new ArrayList<ResearchLeader>();
            try (var statement = db.prepareStatement("SELECT player_id, SUM(points) AS total FROM research_awards GROUP BY player_id HAVING total > 0 "
                    + "ORDER BY total DESC, player_id LIMIT ?")) {
                statement.setInt(1, Math.max(0, Math.min(limit, 50)));
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) out.add(new ResearchLeader(UUID.fromString(rows.getString(1)), rows.getInt(2)));
                }
            }
            return out;
        });
    }

    // ---- the Professor's daily goal (DailyGoal) ----------------------------------------------------------------------------------------

    /**
     * Today's goal, created if this is the first call of the UTC day: its target comes from how many trainers collected a study yesterday, its spotlight from
     * {@code spotlightCandidates} (the families that can spawn in the wild; every family of the catalog when a collect creates the day first). The boost is the latest
     * one still running, which may have been won yesterday.
     */
    public synchronized DailyGoal.State researchGoal(List<String> spotlightCandidates) {
        return read(() -> {
            long now = options.clock().millis(), day = DailyGoal.dayOf(now);
            ensureGoalDay(day, spotlightCandidates);
            return goalState(day, now);
        });
    }

    /** True once per boosted goal, for whoever should announce that it filled (so a restart or a second caller does not announce it again). */
    public synchronized boolean claimGoalAnnouncement(long day) {
        return read(() -> {
            try (var statement = db.prepareStatement("UPDATE research_goal_days SET announced = 1 WHERE day = ? AND announced = 0 AND boost_family <> ''")) {
                statement.setLong(1, day);
                return statement.executeUpdate() == 1;
            }
        });
    }

    /** How many counted studies each family got on a UTC day (the family that leads it wins the boost). */
    public synchronized Map<String, Integer> researchGoalFamilies(long day) {
        return read(() -> goalFamilies(day));
    }

    private void ensureGoalDay(long day, List<String> candidates) throws SQLException {
        int yesterday = 0;
        try (var statement = db.prepareStatement("SELECT COUNT(*) FROM research_goal_players WHERE day = ?")) {
            statement.setLong(1, day - 1);
            try (var rows = statement.executeQuery()) { if (rows.next()) yesterday = rows.getInt(1); }
        }
        try (var statement = db.prepareStatement("INSERT OR IGNORE INTO research_goal_days(day, target, spotlight) VALUES(?, ?, ?)")) {
            statement.setLong(1, day);
            statement.setInt(2, DailyGoal.targetFor(yesterday));
            statement.setString(3, DailyGoal.spotlight(candidates, day));
            statement.executeUpdate();
        }
    }

    private DailyGoal.State goalState(long day, long now) throws SQLException {
        int target = DailyGoal.MIN_TARGET, progress = 0;
        String spotlight = "";
        try (var statement = db.prepareStatement("SELECT target, progress, spotlight FROM research_goal_days WHERE day = ?")) {
            statement.setLong(1, day);
            try (var rows = statement.executeQuery()) {
                if (rows.next()) { target = rows.getInt(1); progress = rows.getInt(2); spotlight = rows.getString(3); }
            }
        }
        String boost = "";
        long until = 0;
        try (var statement = db.prepareStatement("SELECT boost_family, boost_until FROM research_goal_days WHERE boost_family <> '' AND boost_until > ? ORDER BY boost_until DESC LIMIT 1")) {
            statement.setLong(1, now);
            try (var rows = statement.executeQuery()) { if (rows.next()) { boost = rows.getString(1); until = rows.getLong(2); } }
        }
        return new DailyGoal.State(day, target, progress, spotlight, progress >= target, boost, until);
    }

    private Map<String, Integer> goalFamilies(long day) throws SQLException {
        var out = new TreeMap<String, Integer>();
        try (var statement = db.prepareStatement("SELECT family, n FROM research_goal_families WHERE day = ?")) {
            statement.setLong(1, day);
            try (var rows = statement.executeQuery()) { while (rows.next()) out.put(rows.getString(1), rows.getInt(2)); }
        }
        return out;
    }

    /** Counts one collected study toward today's goal (inside the collect's transaction): at most {@link DailyGoal#PLAYER_CAP} a trainer a day. */
    private void recordGoalStudy(UUID playerId, ResearchFamilies.Catalog catalog, String species) throws SQLException {
        var family = catalog.familyOf(species).map(ResearchFamilies.Family::id).orElse(null);
        if (family == null) return;
        long now = options.clock().millis(), day = DailyGoal.dayOf(now);
        ensureGoalDay(day, new ArrayList<>(catalog.families().keySet()));
        int given = 0;
        try (var statement = db.prepareStatement("SELECT n FROM research_goal_players WHERE day = ? AND player_id = ?")) {
            statement.setLong(1, day);
            statement.setString(2, playerId.toString());
            try (var rows = statement.executeQuery()) { if (rows.next()) given = rows.getInt(1); }
        }
        if (!DailyGoal.counts(given)) return;
        var before = goalState(day, now);
        int weight = DailyGoal.weight(family, before.spotlight());
        try (var statement = db.prepareStatement("INSERT INTO research_goal_players(day, player_id, n) VALUES(?, ?, 1) ON CONFLICT(day, player_id) DO UPDATE SET n = n + 1")) {
            statement.setLong(1, day);
            statement.setString(2, playerId.toString());
            statement.executeUpdate();
        }
        try (var statement = db.prepareStatement("INSERT INTO research_goal_families(day, family, n) VALUES(?, ?, 1) ON CONFLICT(day, family) DO UPDATE SET n = n + 1")) {
            statement.setLong(1, day);
            statement.setString(2, family);
            statement.executeUpdate();
        }
        try (var statement = db.prepareStatement("UPDATE research_goal_days SET progress = progress + ? WHERE day = ?")) {
            statement.setInt(1, weight);
            statement.setLong(2, day);
            statement.executeUpdate();
        }
        if (!before.complete() && before.progress() + weight >= before.target()) {                // this study filled it: the most studied family wins the boost
            String leader = DailyGoal.leadingFamily(goalFamilies(day), before.spotlight());
            try (var statement = db.prepareStatement("UPDATE research_goal_days SET boost_family = ?, boost_until = ? WHERE day = ?")) {
                statement.setString(1, leader);
                statement.setLong(2, now + DailyGoal.BOOST_MILLIS);
                statement.setLong(3, day);
                statement.executeUpdate();
            }
        }
    }

    /** The study a Pokemon is in, if any: the runtime refuses battle, trade, release, fusion and listings while one exists. */
    public synchronized Optional<BenchStudies.Study> researchStudyOfPokemon(UUID pokemonId) {
        return read(() -> loadStudy("pokemon_id", pokemonId));
    }

    /** Every Pokemon in a study, for the runtime's locks (one small query). */
    public synchronized Set<UUID> pokemonInResearch() {
        return read(() -> {
            var out = new HashSet<UUID>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery("SELECT pokemon_id FROM research_jobs")) {
                while (rows.next()) out.add(UUID.fromString(rows.getString(1)));
            }
            return out;
        });
    }

    /** The serums a player has armed, by family. */
    public synchronized Map<String, Serums.Armed> armedSerums(UUID playerId) {
        return read(() -> {
            var out = new TreeMap<String, Serums.Armed>();
            try (var statement = db.prepareStatement("SELECT family_id, kind, stats FROM research_armed WHERE player_id = ?")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) out.put(rows.getString(1), new Serums.Armed(Serums.Kind.fromId(rows.getString(2)), rows.getString(1), stats(rows.getString(3))));
                }
            }
            return out;
        });
    }

    /** How many times a counter was used this period (a serum kind's crafts today or this week, Beacons today). */
    public synchronized int researchCounter(UUID playerId, String counter, long period) {
        return read(() -> counter(playerId, counter, period));
    }

    /**
     * Credits research to a species (a Laboratory locker, an admin grant; raids and the Bench have their own calls). A full share is not an
     * error: the operation is recorded and nothing changes, so a retry still replays. Unknown species or a bad amount: {@link ResearchException}.
     */
    public synchronized Outcome grantResearch(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, String species, int amount, String reason) {
        String id = knownSpecies(catalog, species);
        if (amount < 1 || amount > FieldResearch.MAX_GRANT) throw new ResearchException(ResearchException.Reason.BAD_AMOUNT, Integer.toString(amount));
        Objects.requireNonNull(reason);
        return run(operationId, "RESEARCH_GRANT|" + playerId + "|" + id + "|" + amount + "|" + reason, () -> {
            creditResearch(playerId, catalog, id, amount);
            return new Fresh(Kind.RESEARCH, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "research:" + id + "+" + amount + ":" + reason);
        });
    }

    /**
     * Pays one player for one won raid (decision 11): research for the boss's species by tier and one Boss Sample of it, together. Use the
     * operation {@code FieldResearch.operation("raid", <boss entity UUID>, player)}, so a doubled callback pays once.
     */
    public synchronized Outcome settleResearchRaid(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, String bossSpecies,
                                                   FieldResearch.RaidTier tier) {
        String id = knownSpecies(catalog, bossSpecies);
        Objects.requireNonNull(tier);
        return run(operationId, "RESEARCH_RAID|" + playerId + "|" + id + "|" + tier, () -> {
            creditResearch(playerId, catalog, id, tier.research);
            addItem(playerId, FieldResearch.Item.BOSS_SAMPLE, id, 1);
            return new Fresh(Kind.RESEARCH, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "raid:" + id + ":" + tier);
        });
    }

    /** Gives a player bound research items (a Laboratory's Data Drive; an admin grant). Count 1 to 64. */
    public synchronized Outcome grantResearchItem(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, FieldResearch.Item item, String species, int count) {
        String id = item.perSpecies ? knownSpecies(catalog, species) : "";
        if (count < 1 || count > 64) throw new ResearchException(ResearchException.Reason.BAD_AMOUNT, Integer.toString(count));
        return run(operationId, "RESEARCH_ITEM|" + playerId + "|" + item.id + "|" + id + "|" + count, () -> {
            addItem(playerId, item, id, count);
            return new Fresh(Kind.RESEARCH, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "item:" + item.id + ":" + id + "+" + count);
        });
    }

    /**
     * Uses one Data Drive on a species the player chooses: {@link FieldResearch.Source#LAB_DATA_DRIVE} research. Refused (the drive kept) when
     * the player has none or the species' share is already full, so a drive is never burnt for nothing.
     */
    public synchronized Outcome useDataDrive(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, String species) {
        String id = knownSpecies(catalog, species);
        return run(operationId, "RESEARCH_DRIVE|" + playerId + "|" + id, () -> {
            if (loadResearch(playerId).roomFor(catalog, id) <= 0) throw new ResearchException(ResearchException.Reason.SHARE_FULL, id);
            takeItem(playerId, FieldResearch.Item.DATA_DRIVE, "", 1);
            creditResearch(playerId, catalog, id, FieldResearch.Source.LAB_DATA_DRIVE.points);
            return new Fresh(Kind.RESEARCH, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "drive:" + id);
        });
    }

    /**
     * Starts a Bench study. The caller (the runtime) has checked that the player owns the Pokemon, that it is in their party or PC and not in a
     * battle, and passes its species and Laboratory tier mark; everything else (a running study, room left, boss research, samples) is read
     * here. An analysis consumes one Boss Sample of the species now (recall loses it, follow-up decision 3).
     */
    public synchronized Outcome startResearchStudy(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, BenchStudies.Kind kind,
                                                   UUID pokemonId, String species, int zoneTier, UUID jobId) {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(pokemonId);
        Objects.requireNonNull(jobId);
        String id = ResearchFamilies.normalise(species);
        return run(operationId, "RESEARCH_STUDY|" + playerId + "|" + kind + "|" + pokemonId + "|" + id + "|" + zoneTier + "|" + jobId, () -> {
            var ledger = loadResearch(playerId);
            var request = new BenchStudies.Request(kind, playerId, pokemonId, id, catalog.knows(id), id == null ? 0 : ledger.roomFor(catalog, id),
                    id == null ? 0 : ledger.bossPercentOf(id), id == null ? 0 : loadItems(playerId, FieldResearch.Item.BOSS_SAMPLE).getOrDefault(id, 0),
                    zoneTier, loadStudy("player_id", playerId).isPresent(), loadStudy("pokemon_id", pokemonId).isPresent(), options.clock().millis());
            var check = BenchStudies.startCheck(request);
            if (check != BenchStudies.StartCheck.OK) throw new ResearchException(ResearchException.Reason.STUDY, check.name());
            var study = BenchStudies.start(request, jobId);
            if (kind == BenchStudies.Kind.ANALYSIS) takeItem(playerId, FieldResearch.Item.BOSS_SAMPLE, id, 1);
            try (var statement = db.prepareStatement(
                    "INSERT INTO research_jobs(job_id, player_id, pokemon_id, species, kind, started_at, ends_at) VALUES(?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, study.jobId().toString());
                statement.setString(2, playerId.toString());
                statement.setString(3, pokemonId.toString());
                statement.setString(4, study.species());
                statement.setString(5, kind.name());
                statement.setLong(6, study.startedMillis());
                statement.setLong(7, study.endsMillis());
                statement.executeUpdate();
            }
            return new Fresh(Kind.RESEARCH_STUDY, playerId, pokemonId, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "start:" + kind + ":" + id);
        });
    }

    /**
     * Collects the player's finished study: pays it (research for Quick and Standard, boss research for an analysis) and frees the Pokemon, in
     * one transaction under the study's own operation ({@link BenchStudies#payOperation}). Refused when there is no study or it has not
     * finished on the server clock.
     */
    public synchronized Outcome collectResearchStudy(UUID playerId, ResearchFamilies.Catalog catalog) {
        var study = read(() -> loadStudy("player_id", playerId)).orElseThrow(() -> new ResearchException(ResearchException.Reason.NOTHING_TO_COLLECT, ""));
        if (!study.finished(options.clock().millis()))
            throw new ResearchException(ResearchException.Reason.NOT_FINISHED, Long.toString(study.remainingMillis(options.clock().millis())));
        return run(BenchStudies.payOperation(study), "RESEARCH_COLLECT|" + study.jobId(), () -> {
            // Re-read inside the transaction: the study must still be the same one.
            var current = loadStudy("player_id", playerId);
            if (current.isEmpty() || !current.get().jobId().equals(study.jobId()))
                throw new ResearchException(ResearchException.Reason.NOTHING_TO_COLLECT, "");
            if (study.kind() == BenchStudies.Kind.ANALYSIS) {
                var ledger = loadResearch(playerId);
                if (catalog.knows(study.species()) && ledger.bossPercentOf(study.species()) < FieldResearch.BOSS_MAX_PERCENT)
                    saveResearch(playerId, ledger.analyze(catalog, study.species()).ledger(), study.species());
            } else if (catalog.knows(study.species())) {
                creditResearch(playerId, catalog, study.species(), study.kind().points);
            }
            recordGoalStudy(playerId, catalog, study.species());
            deleteStudy(study.jobId());
            return new Fresh(Kind.RESEARCH_STUDY, playerId, study.pokemon(), null, null, Map.of(), 0).moved(Map.of(), Map.of(), "collect:" + study.kind() + ":" + study.species());
        });
    }

    /** Recalls the Pokemon from the player's study early: the study ends and pays nothing (an analysis' sample is lost). */
    public synchronized Outcome recallResearchStudy(UUID operationId, UUID playerId) {
        return run(operationId, "RESEARCH_RECALL|" + playerId, () -> {
            var study = loadStudy("player_id", playerId).orElseThrow(() -> new ResearchException(ResearchException.Reason.NOTHING_TO_COLLECT, ""));
            deleteStudy(study.jobId());
            return new Fresh(Kind.RESEARCH_STUDY, playerId, study.pokemon(), null, null, Map.of(), 0).moved(Map.of(), Map.of(), "recall:" + study.kind() + ":" + study.species());
        });
    }

    /**
     * Crafts serums: the domain's craft check against the player's research, this period's count and their Boss Samples; the wallet cost and
     * the samples are taken, the serums credited to the wallet (tradable, decision 8) and the counter raised, all in one transaction, so two
     * crafts at once cannot both slip under the limit. Samples are taken from species already at 100% boss research first, then the most held.
     */
    public synchronized Outcome craftSerum(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, Serums.Kind kind, int quantity,
                                           long expectedWalletRevision) {
        Objects.requireNonNull(kind);
        return run(operationId, "SERUM_CRAFT|" + playerId + "|" + kind.id + "|" + quantity + "|" + expectedWalletRevision, () -> {
            long period = kind.periodOf(options.clock().millis());
            var ledger = loadResearch(playerId);
            var samples = loadItems(playerId, FieldResearch.Item.BOSS_SAMPLE);
            int held = samples.values().stream().mapToInt(Integer::intValue).sum();
            var check = Serums.craftCheck(kind, ledger.highestLevel(catalog), counter(playerId, kind.id, period), held, quantity);
            if (check != Serums.CraftCheck.OK) throw new ResearchException(ResearchException.Reason.CRAFT, check.name());
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var cost = Serums.costOf(kind, quantity);
            var after = before.debit(cost).credit(Map.of(kind.material(), (long) quantity));
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            int need = kind.bossSamples * quantity;
            var order = new ArrayList<>(samples.keySet());
            order.sort(Comparator.<String>comparingInt(s -> ledger.bossPercentOf(s) >= FieldResearch.BOSS_MAX_PERCENT ? 0 : 1)
                    .thenComparing(s -> -samples.get(s)).thenComparing(s -> s));
            for (var species : order) {
                if (need == 0) break;
                int take = Math.min(need, samples.get(species));
                takeItem(playerId, FieldResearch.Item.BOSS_SAMPLE, species, take);
                need -= take;
            }
            saveWallet(playerId, before, after);
            bumpCounter(playerId, kind.id, period, quantity);
            return new Fresh(Kind.SERUM, playerId, null, null, after, cost, 0).moved(cost, Map.of(kind.material(), (long) quantity), "craft:" + kind.id);
        });
    }

    // ---- the Reclaimer and the Wager Altar (docs/RECLAIMER-AND-ALTAR.md) ------------------------------------------------------------------

    /** The {@code threat_daily} counter of Pokemon reclaimed, per player and UTC day. */
    public static final String RECLAIM_COUNTER = "reclaim";

    /**
     * The one operation that may pay for reclaiming this Pokemon, whoever holds it: a retry, or a crash between paying and removing the Pokemon, replays
     * the first payment and never pays again.
     */
    public static UUID reclaimOperation(UUID pokemonId) {
        return UUID.nameUUIDFromBytes(("reclaim|" + pokemonId).getBytes(StandardCharsets.UTF_8));
    }

    /** What reclaiming this Pokemon would pay this player now: its rarity (Common when it has no profile) and the dust. Reads only. */
    public synchronized ReclaimQuote reclaimQuote(UUID playerId, UUID pokemonId) {
        return read(() -> {
            var rarity = loadProfile(pokemonId).map(ProfileV1::rarity).orElse(com.cobbleascend.domain.Rarity.COMMON);
            int used = threatCount(playerId, RECLAIM_COUNTER);
            return new ReclaimQuote(rarity, Reclaimer.payout(rarity, used), used);
        });
    }

    /** {@code reclaimedToday} counts the player's earlier reclaims this UTC day (the day's first {@link Reclaimer#FULL_PER_DAY} pay in full). */
    public record ReclaimQuote(com.cobbleascend.domain.Rarity rarity, long dust, int reclaimedToday) {}

    /**
     * Pays the player for reclaiming a Pokemon: dust by its profile's rarity alone ({@link Reclaimer}), never by what was invested in it, and one more on
     * today's reclaim count, in one transaction keyed by {@link #reclaimOperation}. The caller removes the Pokemon afterwards; the profile stays, as a
     * released Pokemon's does. A second call for the same Pokemon replays the first payment, and from another player it is refused (OPERATION_REUSED).
     */
    public synchronized Outcome reclaim(UUID playerId, UUID pokemonId) {
        return run(reclaimOperation(pokemonId), "RECLAIM|" + playerId + "|" + pokemonId, () -> {
            var rarity = loadProfile(pokemonId).map(ProfileV1::rarity).orElse(com.cobbleascend.domain.Rarity.COMMON);
            long dust = Reclaimer.payout(rarity, threatCount(playerId, RECLAIM_COUNTER));
            var paid = Map.of(MaterialId.RESONANCE_DUST, dust);
            var before = loadWallet(playerId);
            var after = before.credit(paid);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            bumpThreatCount(playerId, RECLAIM_COUNTER);
            return new Fresh(Kind.RECLAIM, playerId, pokemonId, null, after, paid, 0).moved(Map.of(), paid, "reclaim:" + rarity.name().toLowerCase(Locale.ROOT));
        });
    }

    /** The prize of an altar play that is not a wallet material: a capture ticket of a floor, or CobbleDollars. */
    /** An altar prize written down for delivery. {@code item} is set for {@link WagerAltar.Kind#ITEM} (kept in the {@code floor} column: no schema change). */
    public record AltarPrize(UUID playId, int index, WagerAltar.Kind kind, com.cobbleascend.domain.Rarity floor, int amount, String item) {}

    /**
     * One play of the Wager Altar: the stake is taken, {@link WagerAltar#roll} decides the prizes from the operation id, wallet prizes (Scouters, Respec
     * items) are credited and the others written to {@code altar_plays} undelivered, all in one transaction, so a crash can never take the stake without the
     * prize. The caller learns the outcome by rolling again with the same arguments ({@link #altarOutcome}), then delivers the undelivered prizes and
     * marks them ({@link #markAltarPrizeDelivered}). {@code cobbleDollars} says whether this server can pay CobbleDollars; it is part of the request.
     */
    public synchronized Outcome playAltar(UUID operationId, UUID playerId, WagerAltar.Tier tier, boolean cobbleDollars, long expectedWalletRevision) {
        return playAltar(operationId, playerId, tier, cobbleDollars, expectedWalletRevision, false);
    }

    /**
     * {@link #playAltar(UUID, UUID, WagerAltar.Tier, boolean, long)} while Jirachi is {@code awake} ({@link WishingHour}): the roll gives bright and great wishes
     * twice the chance. Whether it was awake is part of the request, so a repeat of the same operation rolls the same way.
     */
    public synchronized Outcome playAltar(UUID operationId, UUID playerId, WagerAltar.Tier tier, boolean cobbleDollars, long expectedWalletRevision, boolean awake) {
        Objects.requireNonNull(tier);
        return run(operationId, "ALTAR|" + playerId + "|" + tier + "|" + cobbleDollars + "|" + expectedWalletRevision + (awake ? "|awake" : ""), () -> {
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var outcome = altarOutcome(operationId, playerId, tier, cobbleDollars, awake);
            var won = new EnumMap<MaterialId, Long>(MaterialId.class);
            for (var prize : outcome.prizes()) if (prize.kind() == WagerAltar.Kind.MATERIAL) won.merge(prize.material(), prize.amount(), Long::sum);
            var after = before.debit(tier.stake());
            if (!won.isEmpty()) after = after.credit(won);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            int index = 0;
            for (var prize : outcome.prizes()) {
                if (prize.kind() == WagerAltar.Kind.MATERIAL) continue;
                try (var statement = db.prepareStatement(
                        "INSERT INTO altar_plays(play_id, idx, player_id, kind, floor, amount, delivered, created_at) VALUES(?, ?, ?, ?, ?, ?, 0, ?)")) {
                    statement.setString(1, operationId.toString());
                    statement.setInt(2, index++);
                    statement.setString(3, playerId.toString());
                    statement.setString(4, prize.kind().name());
                    statement.setString(5, prize.kind() == WagerAltar.Kind.ITEM ? prize.item() : prize.floor() == null ? null : prize.floor().name());
                    statement.setLong(6, prize.kind() == WagerAltar.Kind.COBBLEDOLLARS ? prize.cobbleDollars() : prize.amount());
                    statement.setLong(7, options.clock().millis());
                    statement.executeUpdate();
                }
            }
            return new Fresh(Kind.ALTAR, playerId, null, null, after, tier.stake(), 0)
                    .moved(tier.stake(), Map.copyOf(won), "altar:" + tier.name().toLowerCase(Locale.ROOT) + ":" + outcome.prizeClass().name().toLowerCase(Locale.ROOT));
        });
    }

    /** The outcome of the altar play with this operation id: the same seeded roll {@link #playAltar} made. */
    public static WagerAltar.Outcome altarOutcome(UUID operationId, UUID playerId, WagerAltar.Tier tier, boolean cobbleDollars) {
        return altarOutcome(operationId, playerId, tier, cobbleDollars, false);
    }

    /** {@link #altarOutcome(UUID, UUID, WagerAltar.Tier, boolean)} for a play made while Jirachi was awake or not. */
    public static WagerAltar.Outcome altarOutcome(UUID operationId, UUID playerId, WagerAltar.Tier tier, boolean cobbleDollars, boolean awake) {
        return WagerAltar.roll(operationId.toString(), playerId, tier, cobbleDollars, awake);
    }

    // ---- Jirachi's waking (WishingHour) -----------------------------------------------------------------------------------------------

    /** Today's meter, created if this is the first call of the UTC day: its target comes from how many trainers wished yesterday. */
    public synchronized WishingHour.State wishingHour() {
        return read(() -> {
            long now = options.clock().millis(), day = DailyGoal.dayOf(now);
            ensureWishingDay(day);
            return wishingState(day, now);
        });
    }

    /**
     * One wish at the shrine adds its charge to today's meter (at most {@link WishingHour#PLAYER_CAP} a trainer a day), unless Jirachi is awake or the meter is
     * already full. The wish that fills it wakes Jirachi for {@link WishingHour#AWAKE_MILLIS}; {@code woke} is true for that wish only, so one caller announces it.
     */
    public synchronized WishingHour.Update chargeWishingHour(UUID playerId, WagerAltar.Tier tier) {
        Objects.requireNonNull(tier);
        return transaction(() -> {
            long now = options.clock().millis(), day = DailyGoal.dayOf(now);
            ensureWishingDay(day);
            try (var statement = db.prepareStatement("INSERT OR IGNORE INTO wishing_players(day, player_id, n) VALUES(?, ?, 0)")) {   // a wisher counts for tomorrow's target even when nothing is added
                statement.setLong(1, day);
                statement.setString(2, playerId.toString());
                statement.executeUpdate();
            }
            var before = wishingState(day, now);
            if (before.awake(now) || before.full()) return new WishingHour.Update(before, 0, false);
            int given = 0;
            try (var statement = db.prepareStatement("SELECT n FROM wishing_players WHERE day = ? AND player_id = ?")) {
                statement.setLong(1, day);
                statement.setString(2, playerId.toString());
                try (var rows = statement.executeQuery()) { if (rows.next()) given = rows.getInt(1); }
            }
            int added = Math.min(WishingHour.counted(given, WishingHour.charge(tier)), before.target() - before.charge());
            if (added <= 0) return new WishingHour.Update(before, 0, false);
            try (var statement = db.prepareStatement("UPDATE wishing_players SET n = n + ? WHERE day = ? AND player_id = ?")) {
                statement.setInt(1, added);
                statement.setLong(2, day);
                statement.setString(3, playerId.toString());
                statement.executeUpdate();
            }
            boolean woke = before.charge() + added >= before.target();
            try (var statement = db.prepareStatement("UPDATE wishing_days SET charge = charge + ?, awake_until = MAX(awake_until, ?) WHERE day = ?")) {
                statement.setInt(1, added);
                statement.setLong(2, woke ? now + WishingHour.AWAKE_MILLIS : 0);
                statement.setLong(3, day);
                statement.executeUpdate();
            }
            return new WishingHour.Update(wishingState(day, now), added, woke);
        });
    }

    private void ensureWishingDay(long day) throws SQLException {
        int yesterday = 0;
        try (var statement = db.prepareStatement("SELECT COUNT(*) FROM wishing_players WHERE day = ?")) {
            statement.setLong(1, day - 1);
            try (var rows = statement.executeQuery()) { if (rows.next()) yesterday = rows.getInt(1); }
        }
        try (var statement = db.prepareStatement("INSERT OR IGNORE INTO wishing_days(day, target) VALUES(?, ?)")) {
            statement.setLong(1, day);
            statement.setInt(2, WishingHour.targetFor(yesterday));
            statement.executeUpdate();
        }
    }

    private WishingHour.State wishingState(long day, long now) throws SQLException {
        int target = WishingHour.MIN_TARGET, charge = 0;
        try (var statement = db.prepareStatement("SELECT target, charge FROM wishing_days WHERE day = ?")) {
            statement.setLong(1, day);
            try (var rows = statement.executeQuery()) { if (rows.next()) { target = rows.getInt(1); charge = rows.getInt(2); } }
        }
        long until = 0;
        try (var statement = db.prepareStatement("SELECT COALESCE(MAX(awake_until), 0) FROM wishing_days WHERE awake_until > ?")) {
            statement.setLong(1, now);
            try (var rows = statement.executeQuery()) { if (rows.next()) until = rows.getLong(1); }
        }
        return new WishingHour.State(day, target, charge, until);
    }

    /** The player's altar prizes never confirmed delivered (a crash, or CobbleDollars missing at the time), oldest first. */
    public synchronized List<AltarPrize> undeliveredAltarPrizes(UUID playerId) {
        return read(() -> {
            var out = new ArrayList<AltarPrize>();
            try (var statement = db.prepareStatement(
                    "SELECT play_id, idx, kind, floor, amount FROM altar_plays WHERE player_id = ? AND delivered = 0 ORDER BY created_at, play_id, idx")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) {
                        String floor = rows.getString(4);
                        var kind = WagerAltar.Kind.valueOf(rows.getString(3));
                        boolean item = kind == WagerAltar.Kind.ITEM;
                        out.add(new AltarPrize(UUID.fromString(rows.getString(1)), rows.getInt(2), kind,
                                item || floor == null ? null : com.cobbleascend.domain.Rarity.valueOf(floor), (int) rows.getLong(5), item ? floor : null));
                    }
                }
            }
            return out;
        });
    }

    /** Records that one altar prize reached the player. Safe to repeat. */
    public synchronized void markAltarPrizeDelivered(UUID playId, int index) {
        transaction(() -> {
            try (var statement = db.prepareStatement("UPDATE altar_plays SET delivered = 1 WHERE play_id = ? AND idx = ?")) {
                statement.setString(1, playId.toString());
                statement.setInt(2, index);
                statement.executeUpdate();
            }
            return null;
        });
    }


    // ---- the Professor's Requests (docs/PROFESSOR-REQUESTS.md) --------------------------------------------------------------------------------

    /** One slot of a player's board this period: its request, how many Pokemon are in (caught by the player, or not), and whether it was filled. */
    public record BoardSlot(ProfessorRequests.Period period, long periodNumber, int slot, int reroll, ProfessorRequests.Request request, int own,
                            int traded, boolean filled) {
        public int handedIn() { return own + traded; }
        public int remaining() { return Math.max(0, request.count() - own - traded); }
    }

    /** A player's standing with the professor: points, rank and requests filled. */
    public record Standing(long points, int rank, long filled) {}

    /** One Pokemon handed in: its species (research goes to it) and whether the player caught it. */
    public record TurnIn(UUID pokemonId, String species, boolean ownCatch) {}

    /** An item reward of a filled request (a capture ticket floor, or a candy item path) not yet confirmed in the player's hands. */
    public record ProfessorReward(UUID operationId, int index, String kind, String item, int amount) {}

    /** The UTC epoch day of the store's clock: the board's periods are counted from it. */
    public long epochDay() { return budgetDay(); }

    public synchronized Standing professorStanding(UUID playerId) {
        return read(() -> loadStanding(playerId));
    }

    /**
     * The player's board for the current day and week, generating any slot not posted yet from {@code pool} (the species a request may name). A slot
     * is posted once per period and then kept as it is, so a change to the pool or a rank-up mid-day never rewrites a request already shown.
     */
    public synchronized List<BoardSlot> professorBoard(UUID playerId, List<ProfessorRequests.SpeciesInfo> pool) {
        Objects.requireNonNull(pool);
        return transaction(() -> {
            long day = budgetDay();
            int rank = loadStanding(playerId).rank();
            var out = new ArrayList<BoardSlot>();
            for (var period : ProfessorRequests.Period.values()) {
                long number = period.of(day);
                int slots = period == ProfessorRequests.Period.DAILY ? ProfessorRequests.dailySlots(rank) : 1;
                for (int slot = 0; slot < slots; slot++) {
                    var have = loadSlot(playerId, period, number, slot);
                    if (have == null && !pool.isEmpty()) {
                        var request = ProfessorRequests.generate(ProfessorRequests.seed(playerId, period, number, slot, 0), period,
                                ProfessorRequests.targetTier(period, slot, rank), pool);
                        try (var statement = db.prepareStatement(
                                "INSERT INTO professor_board(player_id, period_kind, period, slot, reroll, spec) VALUES(?, ?, ?, ?, 0, ?)")) {
                            statement.setString(1, playerId.toString());
                            statement.setString(2, period.id);
                            statement.setLong(3, number);
                            statement.setInt(4, slot);
                            statement.setString(5, request.encode());
                            statement.executeUpdate();
                        }
                        have = new BoardSlot(period, number, slot, 0, request, 0, 0, false);
                    }
                    if (have != null) out.add(have);
                }
            }
            return out;
        });
    }

    /**
     * Puts {@code request} in one slot of the current period, replacing what was posted there, unless Pokemon were already handed in for it
     * (REQUEST_REFUSED). With {@code reset} the slot's progress is wiped too (the Pokemon handed in stay counted, so they can never count again).
     * For tests and admins: players only ever get generated requests.
     */
    public synchronized void postProfessorRequest(UUID playerId, ProfessorRequests.Period period, int slot, ProfessorRequests.Request request,
                                                  boolean reset) {
        Objects.requireNonNull(period);
        Objects.requireNonNull(request);
        transaction(() -> {
            long number = period.of(budgetDay());
            var have = loadSlot(playerId, period, number, slot);
            if (have != null && !reset && (have.handedIn() > 0 || have.filled()))
                throw new StoreException(Code.REQUEST_REFUSED, "Pokemon are already handed in for that request.");
            try (var statement = db.prepareStatement(have == null
                    ? "INSERT INTO professor_board(spec, player_id, period_kind, period, slot, reroll) VALUES(?, ?, ?, ?, ?, 0)"
                    : "UPDATE professor_board SET spec = ?, own = 0, traded = 0, filled_at = NULL WHERE player_id = ? AND period_kind = ? AND period = ? AND slot = ?")) {
                statement.setString(1, request.encode());
                statement.setString(2, playerId.toString());
                statement.setString(3, period.id);
                statement.setLong(4, number);
                statement.setInt(5, slot);
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** How many rerolls the player has bought this period (each doubles the next one's price). */
    public synchronized int professorRerolls(UUID playerId, ProfessorRequests.Period period) {
        return read(() -> counter(playerId, "professor_reroll_" + period.id, period.of(budgetDay())));
    }

    /**
     * Swaps one untouched request of the current period for a new one, for {@link ProfessorRequests#rerollCost} dust, in one transaction. A request
     * with Pokemon already handed in, or filled, cannot be rerolled (REQUEST_REFUSED).
     */
    public synchronized Outcome rerollProfessorRequest(UUID operationId, UUID playerId, ProfessorRequests.Period period, int slot,
                                                       List<ProfessorRequests.SpeciesInfo> pool, long expectedWalletRevision) {
        Objects.requireNonNull(period);
        return run(operationId, "PROFESSOR_REROLL|" + playerId + "|" + period.id + "|" + slot + "|" + expectedWalletRevision, () -> {
            long number = period.of(budgetDay());
            var have = loadSlot(playerId, period, number, slot);
            if (have == null) throw new StoreException(Code.REQUEST_REFUSED, "That request is no longer on your board.");
            if (have.filled()) throw new StoreException(Code.REQUEST_REFUSED, "That request is already filled.");
            if (have.handedIn() > 0) throw new StoreException(Code.REQUEST_REFUSED, "Pokemon are already handed in for that request.");
            if (pool.isEmpty()) throw new StoreException(Code.REQUEST_REFUSED, "The professor has nothing else to ask for.");
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            String counter = "professor_reroll_" + period.id;
            var cost = Map.of(MaterialId.RESONANCE_DUST, ProfessorRequests.rerollCost(period, counter(playerId, counter, number)));
            var after = before.debit(cost);
            int rank = loadStanding(playerId).rank();
            var tier = ProfessorRequests.targetTier(period, slot, rank);
            var request = ProfessorRequests.generate(ProfessorRequests.seed(playerId, period, number, slot, have.reroll() + 1), period, tier, pool);
            // another seed can still draw the request being replaced (few species, a broad tier): draw again rather than charge for no change
            for (int again = 1; again <= 32 && request.equals(have.request()); again++)
                request = ProfessorRequests.generate(ProfessorRequests.seed(playerId, period, number, slot, have.reroll() + 1 + 1000 * again), period,
                        tier, pool);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            bumpCounter(playerId, counter, number, 1);
            try (var statement = db.prepareStatement(
                    "UPDATE professor_board SET reroll = reroll + 1, spec = ? WHERE player_id = ? AND period_kind = ? AND period = ? AND slot = ?")) {
                statement.setString(1, request.encode());
                statement.setString(2, playerId.toString());
                statement.setString(3, period.id);
                statement.setLong(4, number);
                statement.setInt(5, slot);
                statement.executeUpdate();
            }
            return new Fresh(Kind.PROFESSOR_REROLL, playerId, null, null, after, cost, 0).moved(cost, Map.of(), "professor:reroll:" + period.id + ":" + slot);
        });
    }

    /**
     * Hands Pokemon in for one request of the current period. The caller has checked each Pokemon against the request with the live Pokemon
     * ({@link ProfessorRequests#unmet}); this records them, refusing a Pokemon handed in before (by anyone), more Pokemon than the request still needs,
     * or a filled request. When the request fills, it pays in the same transaction: dust to the wallet, research to the handed-in species, standing,
     * and item rewards written undelivered ({@link #undeliveredProfessorRewards}). The reward is {@link ProfessorRequests#reward} seeded with the
     * operation, so the caller recomputes it with {@link #professorReward}. The caller removes the Pokemon afterwards.
     */
    public synchronized Outcome turnInProfessorRequest(UUID operationId, UUID playerId, ProfessorRequests.Period period, int slot, List<TurnIn> pokemon,
                                                       ResearchFamilies.Catalog catalog) {
        Objects.requireNonNull(period);
        if (pokemon.isEmpty()) throw new StoreException(Code.REQUEST_REFUSED, "Choose Pokemon to hand in.");
        var canonical = new StringBuilder("PROFESSOR_TURN_IN|").append(playerId).append('|').append(period.id).append('|').append(slot);
        for (var p : pokemon) canonical.append('|').append(p.pokemonId()).append(':').append(p.species()).append(':').append(p.ownCatch());
        return run(operationId, canonical.toString(), () -> {
            long number = period.of(budgetDay());
            var have = loadSlot(playerId, period, number, slot);
            if (have == null) throw new StoreException(Code.REQUEST_REFUSED, "That request is no longer on your board.");
            if (have.filled()) throw new StoreException(Code.REQUEST_REFUSED, "That request is already filled.");
            if (pokemon.size() > have.remaining())
                throw new StoreException(Code.REQUEST_REFUSED, "That request needs only " + have.remaining() + " more.");
            var seen = new HashSet<UUID>();
            for (var p : pokemon) {
                if (!seen.add(p.pokemonId())) throw new StoreException(Code.REQUEST_REFUSED, "The same Pokemon was listed twice.");
                try (var statement = db.prepareStatement("SELECT 1 FROM professor_turnins WHERE pokemon_id = ?")) {
                    statement.setString(1, p.pokemonId().toString());
                    try (var rows = statement.executeQuery()) {
                        if (rows.next()) throw new StoreException(Code.REQUEST_REFUSED, "One of those Pokemon was handed in before.");
                    }
                }
            }
            long now = options.clock().millis();
            int own = have.own(), traded = have.traded();
            for (var p : pokemon) {
                try (var statement = db.prepareStatement("INSERT INTO professor_turnins(pokemon_id, player_id, period_kind, period, slot, species, own,"
                        + " created_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?)")) {
                    statement.setString(1, p.pokemonId().toString());
                    statement.setString(2, playerId.toString());
                    statement.setString(3, period.id);
                    statement.setLong(4, number);
                    statement.setInt(5, slot);
                    statement.setString(6, p.species());
                    statement.setInt(7, p.ownCatch() ? 1 : 0);
                    statement.setLong(8, now);
                    statement.executeUpdate();
                }
                if (p.ownCatch()) own++;
                else traded++;
            }
            boolean fills = own + traded >= have.request().count();
            try (var statement = db.prepareStatement("UPDATE professor_board SET own = ?, traded = ?, filled_at = ? WHERE player_id = ? AND period_kind = ?"
                    + " AND period = ? AND slot = ?")) {
                statement.setInt(1, own);
                statement.setInt(2, traded);
                if (fills) statement.setLong(3, now);
                else statement.setNull(3, Types.INTEGER);
                statement.setString(4, playerId.toString());
                statement.setString(5, period.id);
                statement.setLong(6, number);
                statement.setInt(7, slot);
                statement.executeUpdate();
            }
            var gained = Map.<MaterialId, Long>of();
            MaterialWallet after = null;
            String detail = "professor:" + period.id + ":" + slot + ":+" + pokemon.size();
            if (fills) {
                var reward = ProfessorRequests.reward(have.request(), period, own, traded, operationId.toString(), playerId);
                gained = Map.of(MaterialId.RESONANCE_DUST, reward.dust());
                var before = loadWallet(playerId);
                after = before.credit(gained);
                options.faults().at(Faults.Point.AFTER_VALIDATION);
                saveWallet(playerId, before, after);
                // research: shared across the handed-in Pokemon's species, the remainder to the first; species without a family get none
                var species = new ArrayList<String>();
                try (var statement = db.prepareStatement("SELECT species FROM professor_turnins WHERE player_id = ? AND period_kind = ? AND period = ?"
                        + " AND slot = ? ORDER BY created_at, pokemon_id")) {
                    statement.setString(1, playerId.toString());
                    statement.setString(2, period.id);
                    statement.setLong(3, number);
                    statement.setInt(4, slot);
                    try (var rows = statement.executeQuery()) { while (rows.next()) species.add(rows.getString(1)); }
                }
                var known = species.stream().map(ResearchFamilies::normalise).filter(s -> s != null && catalog.knows(s)).toList();
                for (int i = 0; i < known.size(); i++) {
                    int share = reward.research() / known.size() + (i == 0 ? reward.research() % known.size() : 0);
                    if (share > 0) creditResearch(playerId, catalog, known.get(i), share);
                }
                int earned = ProfessorRequests.standing(have.request(), period);
                try (var statement = db.prepareStatement("INSERT INTO professor_standing(player_id, points, filled) VALUES(?, ?, 1)"
                        + " ON CONFLICT(player_id) DO UPDATE SET points = points + excluded.points, filled = filled + 1")) {
                    statement.setString(1, playerId.toString());
                    statement.setLong(2, earned);
                    statement.executeUpdate();
                }
                int index = 0;
                for (var ticket : reward.tickets()) insertProfessorReward(operationId, index++, playerId, "ticket", ticket.id(), 1, now);
                for (var candy : reward.candies()) insertProfessorReward(operationId, index++, playerId, "candy", candy.item(), candy.count(), now);
                detail = "professor:" + period.id + ":" + slot + ":filled:" + have.request().tier().name().toLowerCase(Locale.ROOT);
            }
            return new Fresh(Kind.PROFESSOR_TURN_IN, playerId, null, null, after, gained, 0).moved(Map.of(), gained, detail);
        });
    }

    /** The reward the turn-in with this operation paid, if it filled the request: the same seeded roll {@link #turnInProfessorRequest} made. */
    public static ProfessorRequests.Reward professorReward(UUID operationId, UUID playerId, BoardSlot filled) {
        return ProfessorRequests.reward(filled.request(), filled.period(), filled.own(), filled.traded(), operationId.toString(), playerId);
    }

    private void insertProfessorReward(UUID operationId, int index, UUID playerId, String kind, String item, int amount, long now) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO professor_rewards(op_id, idx, player_id, kind, item, amount, delivered, created_at)"
                + " VALUES(?, ?, ?, ?, ?, ?, 0, ?)")) {
            statement.setString(1, operationId.toString());
            statement.setInt(2, index);
            statement.setString(3, playerId.toString());
            statement.setString(4, kind);
            statement.setString(5, item);
            statement.setInt(6, amount);
            statement.setLong(7, now);
            statement.executeUpdate();
        }
    }

    /** The player's request item rewards never confirmed delivered, oldest first. */
    public synchronized List<ProfessorReward> undeliveredProfessorRewards(UUID playerId) {
        return read(() -> {
            var out = new ArrayList<ProfessorReward>();
            try (var statement = db.prepareStatement(
                    "SELECT op_id, idx, kind, item, amount FROM professor_rewards WHERE player_id = ? AND delivered = 0 ORDER BY created_at, op_id, idx")) {
                statement.setString(1, playerId.toString());
                try (var rows = statement.executeQuery()) {
                    while (rows.next())
                        out.add(new ProfessorReward(UUID.fromString(rows.getString(1)), rows.getInt(2), rows.getString(3), rows.getString(4), rows.getInt(5)));
                }
            }
            return out;
        });
    }

    /** Records that one request item reward reached the player. Safe to repeat. */
    public synchronized void markProfessorRewardDelivered(UUID operationId, int index) {
        transaction(() -> {
            try (var statement = db.prepareStatement("UPDATE professor_rewards SET delivered = 1 WHERE op_id = ? AND idx = ?")) {
                statement.setString(1, operationId.toString());
                statement.setInt(2, index);
                statement.executeUpdate();
            }
            return null;
        });
    }

    private Standing loadStanding(UUID playerId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT points, filled FROM professor_standing WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return new Standing(0, 0, 0);
                long points = rows.getLong(1);
                return new Standing(points, ProfessorRequests.rankOf(points), rows.getLong(2));
            }
        }
    }

    private BoardSlot loadSlot(UUID playerId, ProfessorRequests.Period period, long number, int slot) throws SQLException {
        try (var statement = db.prepareStatement("SELECT reroll, spec, own, traded, filled_at FROM professor_board WHERE player_id = ? AND period_kind = ?"
                + " AND period = ? AND slot = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, period.id);
            statement.setLong(3, number);
            statement.setInt(4, slot);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                rows.getLong(5);
                boolean filled = !rows.wasNull();
                return new BoardSlot(period, number, slot, rows.getInt(1), ProfessorRequests.Request.decode(rows.getString(2)), rows.getInt(3),
                        rows.getInt(4), filled);
            }
        }
    }

    private int threatCount(UUID playerId, String counter) throws SQLException {
        try (var statement = db.prepareStatement("SELECT used FROM threat_daily WHERE player_id = ? AND day = ? AND counter = ?")) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, budgetDay());
            statement.setString(3, counter);
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
        }
    }

    private void bumpThreatCount(UUID playerId, String counter) throws SQLException {
        long day = budgetDay();
        try (var statement = db.prepareStatement("""
                INSERT INTO threat_daily(player_id, day, counter, used) VALUES(?, ?, ?, 1)
                ON CONFLICT(player_id, day, counter) DO UPDATE SET used = used + 1""")) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, day);
            statement.setString(3, counter);
            statement.executeUpdate();
        }
    }

    /** The {@code research_days} counter of Beacons used, per player and UTC day. */
    public static final String BEACON_COUNTER = FieldResearch.Item.BEACON.id;

    /**
     * Crafts one Research Beacon (owner, 2026-12-08): needs level 4 on some family; the wallet pays {@link FieldResearch#BEACON_COST} and the Beacon is
     * credited as a bound research item (never the wallet, so never tradable: decision 12), in one transaction.
     */
    public synchronized Outcome craftBeacon(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, long expectedWalletRevision) {
        return run(operationId, "BEACON_CRAFT|" + playerId + "|" + expectedWalletRevision, () -> {
            var check = FieldResearch.beaconCraftCheck(loadResearch(playerId).highestLevel(catalog));
            if (check != FieldResearch.BeaconCraftCheck.OK) throw new ResearchException(ResearchException.Reason.BEACON, check.name());
            var before = loadWallet(playerId);
            if (expectedWalletRevision != CraftRequest.ANY_REVISION && before.revision() != expectedWalletRevision)
                throw new StoreException(Code.STALE_WALLET, "Wallet changed since it was shown");
            var after = before.debit(FieldResearch.BEACON_COST);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            addItem(playerId, FieldResearch.Item.BEACON, "", 1);
            return new Fresh(Kind.RESEARCH, playerId, null, null, after, FieldResearch.BEACON_COST, 0)
                    .moved(FieldResearch.BEACON_COST, Map.of(), "craft:" + FieldResearch.Item.BEACON.id);
        });
    }

    /** Whether these players (owner first) could light a Beacon for this species now; reads only. Unknown species: {@link ResearchException}. */
    public synchronized FieldResearch.BeaconCheck beaconCheck(List<UUID> participants, ResearchFamilies.Catalog catalog, String species) {
        String id = knownSpecies(catalog, species);
        return read(() -> checkBeacon(participants, catalog, id));
    }

    /**
     * Lights a Beacon (decision 12; owner, 2026-12-08): checks again, then takes one Beacon from the owner (first in the list) and uses today's
     * Beacon of every participant, in one transaction. Call it once the raid has started, and end the raid if this throws: one attempt, win or lose.
     */
    public synchronized Outcome lightBeacon(UUID operationId, List<UUID> participants, ResearchFamilies.Catalog catalog, String species) {
        String id = knownSpecies(catalog, species);
        var players = List.copyOf(participants);
        if (players.isEmpty()) throw new ResearchException(ResearchException.Reason.BEACON, FieldResearch.BeaconCheck.NO_PARTICIPANTS.name());
        var owner = players.get(0);
        var names = new StringBuilder();
        players.forEach(p -> names.append(p).append(','));
        return run(operationId, "BEACON_LIGHT|" + names + "|" + id, () -> {
            var check = checkBeacon(players, catalog, id);
            if (check != FieldResearch.BeaconCheck.OK) throw new ResearchException(ResearchException.Reason.BEACON, check.name());
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            takeItem(owner, FieldResearch.Item.BEACON, "", 1);
            long day = FieldResearch.utcDay(options.clock().millis());
            for (var p : players) bumpCounter(p, BEACON_COUNTER, day, 1);
            return new Fresh(Kind.RESEARCH, owner, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "beacon:" + id + ":" + players.size());
        });
    }

    /**
     * Pays one player for a won Beacon raid: one Boss Sample of its species (decision 12a; owner, 2026-12-08: every winner). Research is not paid: every
     * participant already has the species fully researched, so it would only be wasted. Use one operation per (encounter, player).
     */
    public synchronized Outcome settleBeacon(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, String species) {
        String id = knownSpecies(catalog, species);
        return run(operationId, "BEACON_WIN|" + playerId + "|" + id, () -> {
            addItem(playerId, FieldResearch.Item.BOSS_SAMPLE, id, 1);
            return new Fresh(Kind.RESEARCH, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "beacon-win:" + id);
        });
    }

    private FieldResearch.BeaconCheck checkBeacon(List<UUID> participants, ResearchFamilies.Catalog catalog, String species) throws SQLException {
        if (participants == null || participants.isEmpty()) return FieldResearch.BeaconCheck.NO_PARTICIPANTS;
        if (participants.size() > FieldResearch.BEACON_MAX_PLAYERS) return FieldResearch.BeaconCheck.TOO_MANY_PLAYERS;
        var family = catalog.familyOf(species).map(ResearchFamilies.Family::id).orElse(species);
        long day = FieldResearch.utcDay(options.clock().millis());
        var standings = new ArrayList<FieldResearch.BeaconStanding>();
        for (var p : participants) {
            var ledger = loadResearch(p);
            standings.add(new FieldResearch.BeaconStanding(p, ledger.familyLevel(catalog, family), ledger.bossPercentOf(species), counter(p, BEACON_COUNTER, day)));
        }
        int held = loadItems(participants.get(0), FieldResearch.Item.BEACON).getOrDefault("", 0);
        return FieldResearch.beaconCheck(standings, held);
    }

    /**
     * Arms a serum from the wallet for one family (decision 6 and follow-up 1): the player's research on that family must be the serum's level,
     * the chosen stats valid and distinct, and no serum already armed for it. The serum leaves the wallet in the same transaction.
     *
     * @param familyExcluded whether every species of the family is excluded (the runtime knows the labels; Ditto's family, a legendary line)
     */
    public synchronized Outcome armSerum(UUID operationId, UUID playerId, ResearchFamilies.Catalog catalog, Serums.Kind kind, String familyId,
                                         List<Serums.Stat> chosen, boolean familyExcluded) {
        Objects.requireNonNull(kind);
        String family = ResearchFamilies.normalise(familyId);
        var stats = chosen == null ? List.<Serums.Stat>of() : new ArrayList<>(chosen);
        return run(operationId, "SERUM_ARM|" + playerId + "|" + kind.id + "|" + family + "|" + statsText(stats) + "|" + familyExcluded, () -> {
            boolean armed = armedFor(playerId, family);
            var check = Serums.armCheck(kind, catalog, family, stats, loadResearch(playerId).familyLevel(catalog, family), armed, familyExcluded);
            if (check != Serums.ArmCheck.OK) throw new ResearchException(ResearchException.Reason.ARM, check.name());
            var before = loadWallet(playerId);
            var cost = Map.of(kind.material(), 1L);
            var after = before.debit(cost);
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            saveWallet(playerId, before, after);
            try (var statement = db.prepareStatement(
                    "INSERT INTO research_armed(player_id, family_id, kind, stats, arm_operation, armed_at) VALUES(?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, family);
                statement.setString(3, kind.id);
                statement.setString(4, statsText(stats));
                statement.setString(5, operationId.toString());
                statement.setLong(6, options.clock().millis());
                statement.executeUpdate();
            }
            return new Fresh(Kind.SERUM, playerId, null, null, after, cost, 0).moved(cost, Map.of(), "arm:" + kind.id + ":" + family);
        });
    }

    /**
     * Disarms the serum armed for a family and puts it back in the wallet. Always allowed, also for a family a catalog change removed, so an
     * armed serum can never be stranded.
     */
    public synchronized Outcome disarmSerum(UUID operationId, UUID playerId, String familyId) {
        String family = ResearchFamilies.normalise(familyId);
        return run(operationId, "SERUM_DISARM|" + playerId + "|" + family, () -> {
            String kindId = null;
            try (var statement = db.prepareStatement("SELECT kind FROM research_armed WHERE player_id = ? AND family_id = ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, family);
                try (var rows = statement.executeQuery()) { if (rows.next()) kindId = rows.getString(1); }
            }
            if (kindId == null) throw new ResearchException(ResearchException.Reason.NOT_ARMED, family);
            var kind = Serums.Kind.fromId(kindId);
            try (var statement = db.prepareStatement("DELETE FROM research_armed WHERE player_id = ? AND family_id = ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, family);
                statement.executeUpdate();
            }
            var before = loadWallet(playerId);
            var refund = Map.of(kind.material(), 1L);
            var after = before.credit(refund);
            saveWallet(playerId, before, after);
            return new Fresh(Kind.SERUM, playerId, null, null, after, Map.of(), 0).moved(Map.of(), refund, "disarm:" + kind.id + ":" + family);
        });
    }

    /** What a serum did at a capture, as recorded: the IVs to write and the stats it raised. */
    public record SerumUse(UUID pokemonId, UUID playerId, Serums.Kind kind, int[] ivs, List<Serums.Stat> raised, boolean projected) {
        public SerumUse {
            ivs = ivs.clone();
            raised = List.copyOf(raised);
        }

        @Override public int[] ivs() { return ivs.clone(); }
    }

    /**
     * A wild capture: if the player has a serum armed for the caught Pokemon's family and it applies ({@link Serums#apply}, checked again here
     * with the player's current research), the serum is consumed and the IVs to write are recorded, in one transaction keyed by the Pokemon
     * (one serum per capture, a repeated call returns the same result). Empty when nothing applies; the serum then stays armed.
     */
    public synchronized Optional<SerumUse> useArmedSerum(UUID playerId, ResearchFamilies.Catalog catalog, Serums.CaptureFacts capture,
                                                         UUID pokemonId, int[] ivs) {
        Objects.requireNonNull(pokemonId);
        var recorded = read(() -> loadSerumUse(pokemonId));
        if (recorded.isPresent()) return recorded;
        if (capture == null || ivs == null) return Optional.empty();
        var family = catalog.familyOf(capture.species());
        if (family.isEmpty()) return Optional.empty();
        var armed = armedSerums(playerId).get(family.get().id());
        if (armed == null) return Optional.empty();
        String armOperation = read(() -> {
            try (var statement = db.prepareStatement("SELECT arm_operation FROM research_armed WHERE player_id = ? AND family_id = ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, family.get().id());
                try (var rows = statement.executeQuery()) { return rows.next() ? rows.getString(1) : null; }
            }
        });
        if (armOperation == null) return Optional.empty();
        var outcome = Serums.apply(armed, catalog, capture, loadResearchUnlocked(playerId).familyLevel(catalog, family.get().id()), ivs,
                Serums.seed(pokemonId, UUID.fromString(armOperation)));
        if (!outcome.applied()) return Optional.empty();
        var operation = FieldResearch.operation("serum-use", pokemonId.toString(), playerId);
        run(operation, "SERUM_USE|" + playerId + "|" + pokemonId + "|" + armed.kind().id + "|" + Arrays.toString(outcome.ivs()), () -> {
            if (loadSerumUse(pokemonId).isPresent()) throw new ResearchException(ResearchException.Reason.NOT_ARMED, "already used on this Pokemon");
            try (var statement = db.prepareStatement("DELETE FROM research_armed WHERE player_id = ? AND family_id = ? AND arm_operation = ?")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, family.get().id());
                statement.setString(3, armOperation);
                if (statement.executeUpdate() != 1) throw new ResearchException(ResearchException.Reason.NOT_ARMED, family.get().id());
            }
            try (var statement = db.prepareStatement(
                    "INSERT INTO research_serum_uses(pokemon_id, player_id, kind, ivs, raised, projected, used_at) VALUES(?, ?, ?, ?, ?, 0, ?)")) {
                statement.setString(1, pokemonId.toString());
                statement.setString(2, playerId.toString());
                statement.setString(3, armed.kind().id);
                statement.setString(4, ivsText(outcome.ivs()));
                statement.setString(5, statsText(outcome.raised()));
                statement.setLong(6, options.clock().millis());
                statement.executeUpdate();
            }
            return new Fresh(Kind.SERUM, playerId, pokemonId, null, null, Map.of(), 0).moved(Map.of(), Map.of(), "use:" + armed.kind().id + ":" + family.get().id());
        });
        return read(() -> loadSerumUse(pokemonId));
    }

    /** Serum results whose IVs were never confirmed written (a crash, an offline owner): write them again, then {@link #markSerumUseProjected}. */
    public synchronized List<SerumUse> unprojectedSerumUses() {
        return read(() -> {
            var out = new ArrayList<SerumUse>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery(
                    "SELECT pokemon_id, player_id, kind, ivs, raised, projected FROM research_serum_uses WHERE projected = 0")) {
                while (rows.next()) out.add(readSerumUse(rows));
            }
            return out;
        });
    }

    /** Records that a serum's IVs were written to the Pokemon. Safe to repeat. */
    public synchronized void markSerumUseProjected(UUID pokemonId) {
        transaction(() -> {
            try (var statement = db.prepareStatement("UPDATE research_serum_uses SET projected = 1 WHERE pokemon_id = ?")) {
                statement.setString(1, pokemonId.toString());
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** The serum recorded for a Pokemon, if one was ever used on it (the runtime writes the {@code ascensionlib_serum} mark from this). */
    public synchronized Optional<SerumUse> serumUse(UUID pokemonId) {
        return read(() -> loadSerumUse(pokemonId));
    }

    // research row access

    private String knownSpecies(ResearchFamilies.Catalog catalog, String species) {
        String id = ResearchFamilies.normalise(species);
        if (id == null || !catalog.knows(id)) throw new ResearchException(ResearchException.Reason.UNKNOWN_SPECIES, String.valueOf(species));
        return id;
    }

    private ResearchLedger loadResearch(UUID playerId) throws SQLException {
        var points = new HashMap<String, Integer>();
        var boss = new HashMap<String, Integer>();
        try (var statement = db.prepareStatement("SELECT species, points, boss_percent FROM research_awards WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    points.put(rows.getString(1), rows.getInt(2));
                    boss.put(rows.getString(1), rows.getInt(3));
                }
            }
        }
        return new ResearchLedger(points, boss);
    }

    /** {@link #loadResearch} for code outside a transaction. */
    private ResearchLedger loadResearchUnlocked(UUID playerId) {
        return read(() -> loadResearch(playerId));
    }

    private void creditResearch(UUID playerId, ResearchFamilies.Catalog catalog, String species, int amount) throws SQLException {
        var credit = loadResearch(playerId).credit(catalog, species, amount);
        if (credit.applied() > 0) saveResearch(playerId, credit.ledger(), species);
    }

    /** Writes one species' row from the ledger (points capped by the ledger, boss research clamped by it). */
    private void saveResearch(UUID playerId, ResearchLedger ledger, String species) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO research_awards(player_id, species, points, boss_percent) VALUES(?, ?, ?, ?)"
                + " ON CONFLICT(player_id, species) DO UPDATE SET points = excluded.points, boss_percent = excluded.boss_percent")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, species);
            statement.setInt(3, ledger.speciesPoints().getOrDefault(species, 0));
            statement.setInt(4, ledger.bossPercentOf(species));
            statement.executeUpdate();
        }
    }

    private Map<String, Integer> loadItems(UUID playerId, FieldResearch.Item item) throws SQLException {
        var out = new TreeMap<String, Integer>();
        try (var statement = db.prepareStatement("SELECT species, count FROM research_items WHERE player_id = ? AND item = ? AND count > 0")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, item.id);
            try (var rows = statement.executeQuery()) { while (rows.next()) out.put(rows.getString(1), rows.getInt(2)); }
        }
        return out;
    }

    private void addItem(UUID playerId, FieldResearch.Item item, String species, int count) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO research_items(player_id, item, species, count) VALUES(?, ?, ?, ?)"
                + " ON CONFLICT(player_id, item, species) DO UPDATE SET count = count + excluded.count")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, item.id);
            statement.setString(3, species);
            statement.setInt(4, count);
            statement.executeUpdate();
        }
    }

    /** Takes {@code count} items; refused (nothing written) when the player holds fewer. */
    private void takeItem(UUID playerId, FieldResearch.Item item, String species, int count) throws SQLException {
        try (var statement = db.prepareStatement("UPDATE research_items SET count = count - ? WHERE player_id = ? AND item = ? AND species = ? AND count >= ?")) {
            statement.setInt(1, count);
            statement.setString(2, playerId.toString());
            statement.setString(3, item.id);
            statement.setString(4, species);
            statement.setInt(5, count);
            if (statement.executeUpdate() != 1) throw new ResearchException(ResearchException.Reason.NO_ITEM, item.id + ":" + species);
        }
    }

    private Optional<BenchStudies.Study> loadStudy(String column, UUID id) throws SQLException {
        // column is one of two constants in this class, never caller text
        if (!column.equals("player_id") && !column.equals("pokemon_id")) throw new IllegalArgumentException(column);
        try (var statement = db.prepareStatement("SELECT job_id, player_id, pokemon_id, species, kind, started_at, ends_at FROM research_jobs WHERE " + column + " = ?")) {
            statement.setString(1, id.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new BenchStudies.Study(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), UUID.fromString(rows.getString(3)),
                        rows.getString(4), BenchStudies.Kind.valueOf(rows.getString(5)), rows.getLong(6), rows.getLong(7)));
            }
        }
    }

    private void deleteStudy(UUID jobId) throws SQLException {
        try (var statement = db.prepareStatement("DELETE FROM research_jobs WHERE job_id = ?")) {
            statement.setString(1, jobId.toString());
            statement.executeUpdate();
        }
    }

    private int counter(UUID playerId, String counter, long period) throws SQLException {
        try (var statement = db.prepareStatement("SELECT used FROM research_days WHERE player_id = ? AND counter = ? AND period = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, counter);
            statement.setLong(3, period);
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getInt(1) : 0; }
        }
    }

    private void bumpCounter(UUID playerId, String counter, long period, int by) throws SQLException {
        try (var statement = db.prepareStatement("INSERT INTO research_days(player_id, counter, period, used) VALUES(?, ?, ?, ?)"
                + " ON CONFLICT(player_id, counter, period) DO UPDATE SET used = used + excluded.used")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, counter);
            statement.setLong(3, period);
            statement.setInt(4, by);
            statement.executeUpdate();
        }
    }

    private boolean armedFor(UUID playerId, String family) throws SQLException {
        try (var statement = db.prepareStatement("SELECT 1 FROM research_armed WHERE player_id = ? AND family_id = ?")) {
            statement.setString(1, playerId.toString());
            statement.setString(2, family);
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    private Optional<SerumUse> loadSerumUse(UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT pokemon_id, player_id, kind, ivs, raised, projected FROM research_serum_uses WHERE pokemon_id = ?")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(readSerumUse(rows)) : Optional.empty(); }
        }
    }

    private static SerumUse readSerumUse(ResultSet rows) throws SQLException {
        return new SerumUse(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), Serums.Kind.fromId(rows.getString(3)),
                parseIvs(rows.getString(4)), stats(rows.getString(5)), rows.getInt(6) == 1);
    }

    private static String statsText(List<Serums.Stat> stats) {
        var names = new ArrayList<String>();
        for (var stat : stats) names.add(stat == null ? "null" : stat.name());
        return String.join(",", names);
    }

    private static List<Serums.Stat> stats(String text) {
        var out = new ArrayList<Serums.Stat>();
        if (text != null && !text.isEmpty()) for (var part : text.split(",")) out.add(Serums.Stat.valueOf(part));
        return out;
    }

    private static String ivsText(int[] ivs) {
        var parts = new ArrayList<String>();
        for (int v : ivs) parts.add(Integer.toString(v));
        return String.join(",", parts);
    }

    private static int[] parseIvs(String text) {
        var parts = text.split(",");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i]);
        return out;
    }

    // --- a season (rows: SeasonTable, counting: SeasonLedger, rules: SeasonRules) -----------------------------------------------------------

    /** The {@link #seasonChoice} that holds the type of a player's first Charter. */
    public static final String FIRST_CHARTER_CHOICE = "first_charter";
    private static final int MOST_CHOICES = 64;

    private volatile Supplier<SeasonDates.Moment> seasonClock;
    private volatile java.util.function.Function<SeasonFact, List<SeasonTick>> seasonMapper;
    private volatile java.util.function.BiConsumer<String, String> seasonListener;
    private volatile Consumer<String> seasonProblems = problem -> {};
    private final Set<String> seasonProblemsSaid = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Tells the store what time it is in the season; null, the start value, means there is no season and nothing is counted. */
    public void seasonClock(Supplier<SeasonDates.Moment> clock) { this.seasonClock = clock; }

    /** Turns an operation being committed into counts for the season, saved with it in the same commit; null for none. */
    public void seasonMapper(java.util.function.Function<SeasonFact, List<SeasonTick>> mapper) { this.seasonMapper = mapper; }

    /** Hears what happened in the season (a name and a small JSON object) once it is saved. It announces only: nothing may be paid from it. */
    public void onSeason(java.util.function.BiConsumer<String, String> listener) { this.seasonListener = listener; }

    /** Hears each kind of problem with the season's counting once. */
    public void onSeasonProblem(Consumer<String> listener) { this.seasonProblems = listener; }

    /** The marks and lanterns this server really has; until told otherwise, all of them. */
    public synchronized void seasonPlaces(SeasonRules.Places places) { ledger.places(places); }

    /** Brings a player's record in line with the places there are now: what they have done already may be enough since the last time. */
    public synchronized void settleSeasonPlayer(UUID playerId) {
        var moment = seasonNow();
        if (moment == null) return;
        seasonTransaction(() -> { ledger.settle(playerId, moment, options.clock().millis()); return null; });
    }

    /** Removes the records of small counts older than a day: only a retry within moments ever asks for one. Returns how many. */
    public synchronized int forgetSmallSeasonCounts() {
        return transaction(() -> season.forgetOperations(Kind.SEASON_SMALL, options.clock().millis() - 86_400_000L));
    }

    /** As {@link #finishSeasonChapter}, with the Starlight it really gave; empty when it did not end now. */
    public synchronized java.util.OptionalInt endSeasonChapter(UUID playerId, SeasonRules.Chapter chapter) {
        var moment = seasonNow();
        if (moment == null || moment.phase() == SeasonDates.Phase.BEFORE) return java.util.OptionalInt.empty();
        var row = read(() -> season.chapters(playerId).get(chapter.id()));
        if (row == null || row.paid() || !row.done() && !chapter.taskless()) return java.util.OptionalInt.empty();
        int[] given = {0};
        boolean again = run(seasonOperation(playerId, "chapter|" + chapter.id()), "SEASON_CHAPTER|" + playerId + "|" + chapter.id(), () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            given[0] = ledger.finish(playerId, chapter, moment, options.clock().millis());
            return seasonChange(Kind.SEASON_CHAPTER, playerId, chapter.id() + " end");
        }).replayed();
        return again ? java.util.OptionalInt.empty() : java.util.OptionalInt.of(given[0]);
    }

    private SeasonDates.Moment seasonNow() {
        var clock = seasonClock;
        return clock == null ? null : clock.get();
    }

    private void unknownSeasonTarget(String target) { seasonProblem("Nothing in the season counts '" + target + "'"); }

    private void seasonProblem(String problem) {
        if (seasonProblemsSaid.size() < 100 && seasonProblemsSaid.add(problem)) seasonProblems.accept(problem);
    }

    /** The season's part of any other operation. It sits in a savepoint: if it fails, the operation itself is still paid. */
    private void countForSeason(Fresh fresh, UUID operationId) throws SQLException {
        var mapper = seasonMapper;
        if (mapper == null || fresh.playerId() == null || fresh.kind().name().startsWith("SEASON")) return;
        int before = ledger.eventCount();
        try (var statement = db.createStatement()) {
            statement.execute("SAVEPOINT season");
            try {
                var moment = seasonNow();
                var ticks = moment == null ? null : mapper.apply(new SeasonFact(fresh.kind(), fresh.playerId(), operationId, fresh.pokemonId(), fresh.detail()));
                if (ticks != null && !ticks.isEmpty()) ledger.record(ticks, moment, options.clock().millis());
            } catch (RuntimeException | SQLException failure) {
                statement.execute("ROLLBACK TO season");
                ledger.dropEvents(before);
                seasonProblem("The season's part of " + fresh.kind() + " failed and was left out: " + failure);
            }
            statement.execute("RELEASE season");
        }
    }

    private void tellSeason() {
        if (together) { settled = ledger.eventCount(); return; }              // told once everything is on the disk
        var happened = ledger.takeEvents();
        var listener = seasonListener;
        if (listener == null) return;
        for (var event : happened) try {
            listener.accept(event.name(), event.json());
        } catch (RuntimeException failure) {
            seasonProblem("A season listener failed: " + failure);
        }
    }

    private <T> T seasonTransaction(Work<T> work) {
        T result = transaction(work);
        tellSeason();
        return result;
    }

    private static Fresh seasonChange(Kind kind, UUID playerId, String detail) {
        return new Fresh(kind, playerId, null, null, null, Map.of(), 0).moved(Map.of(), Map.of(), detail);
    }

    /**
     * The fixed operation ID of something in this season. It holds how often the player was reset by staff, so that a reset player can earn
     * everything again. {@code playerId} may be null.
     */
    public synchronized UUID seasonOperation(UUID playerId, String what) {
        long resets = playerId == null ? 0 : read(() -> season.stateNumber("resets:" + playerId));
        return SeasonLedger.operation((playerId == null ? "" : playerId + "|") + (resets == 0 ? "" : resets + "|") + what);
    }

    /**
     * Counts any number of things for any number of players in one commit, with everything they lead to. A repeat changes nothing, whatever it
     * holds. An empty list only uses the ID up. Outside a season nothing is counted.
     */
    public synchronized Outcome seasonRecord(UUID operationId, List<SeasonTick> ticks) { return seasonRecord(operationId, ticks, false); }

    /**
     * The same for small counts that are saved often, without waiting for the disk (a tenth of a second on a slow one). A crash of the game loses
     * nothing; a power cut can lose the last of them, whole operations only. The next ordinary commit makes them durable, so nothing is ever handed
     * over on the strength of a count that could still be lost.
     */
    public synchronized Outcome seasonRecordSmall(UUID operationId, List<SeasonTick> ticks) { return seasonRecord(operationId, ticks, true); }

    private Outcome seasonRecord(UUID operationId, List<SeasonTick> ticks, boolean quick) {
        var copy = List.copyOf(ticks);
        return run(operationId, "SEASON", () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            var moment = seasonNow();
            if (moment != null) ledger.record(copy, moment, options.clock().millis());
            return seasonChange(quick ? Kind.SEASON_SMALL : Kind.SEASON, null, Integer.toString(copy.size()));
        }, quick);
    }

    /** The marks counted for a challenge or another target of {@link SeasonTick}. */
    public synchronized Set<String> seasonMarks(UUID playerId, String target) { return read(() -> season.marks(playerId, target)); }

    /** What the calendar alone brings about: goals made, a lamp lit whose week has come, chapters opened, a new week. Cheap when nothing is due. */
    public synchronized void seasonTick() {
        var moment = seasonNow();
        if (moment == null) return;
        seasonTransaction(() -> { ledger.world(moment, options.clock().millis()); return null; });
    }

    /** Ends the count of the lamps and writes the ending. The first call decides; every later one gives the same answer. */
    public synchronized SeasonRules.Ending closeSeason() {
        var moment = seasonNow();
        String written = read(() -> season.state("ending"));
        if (!written.isEmpty()) return SeasonRules.Ending.valueOf(written.toUpperCase(java.util.Locale.ROOT));
        if (moment == null) throw new IllegalStateException("There is no season");
        return seasonTransaction(() -> {
            long now = options.clock().millis();
            var ending = ledger.close(moment, now);
            season.note(seasonEndingOperation(), Kind.SEASON_ENDING, now);
            return ending;
        });
    }

    private static UUID seasonEndingOperation() { return SeasonLedger.operation("ending"); }

    public synchronized SeasonView.World seasonWorld() { return read(this::loadSeasonWorld); }

    private SeasonView.World loadSeasonWorld() throws SQLException {
        var open = new java.util.LinkedHashSet<String>();
        for (var chapter : SeasonRules.CHAPTERS) if (ledger.isOpen(chapter)) open.add(chapter.id());
        return new SeasonView.World(season.lamps(), season.stateNumber("pool"), open, season.state("ending"));
    }

    /** Everything the season holds of one player. */
    public synchronized SeasonView season(UUID playerId) {
        var moment = seasonNow();
        return read(() -> new SeasonView(season.counts(playerId), season.finished(playerId), moment == null ? 0 : season.light(playerId, moment.lightDay()),
                season.light(playerId), season.gifts(playerId), season.chapters(playerId), season.active(playerId), season.joined(playerId), loadSeasonWorld()));
    }

    // chapters

    /**
     * Notes a player's first moment in the season, in the given week. True only the first time. {@code welcome} (items and amounts) is theirs then.
     */
    public synchronized boolean joinSeason(UUID playerId, int week, Map<String, Integer> welcome) {
        if (read(() -> season.joined(playerId)) >= 0) return false;
        return seasonTransaction(() -> {
            long now = options.clock().millis();
            if (!season.join(playerId, week)) return false;
            int n = 0;
            for (var item : welcome.entrySet()) season.gift(playerId, "welcome:" + n++, item.getKey(), item.getValue(), now, true);
            return true;
        });
    }

    /** Whether this chapter is open; if so it becomes the one the player is in, and its small task counts from now on. */
    public synchronized boolean openSeasonChapter(UUID playerId, SeasonRules.Chapter chapter) {
        var moment = seasonNow();
        if (moment == null || moment.phase() == SeasonDates.Phase.BEFORE || !read(() -> ledger.isOpen(chapter))) return false;
        var row = read(() -> season.chapters(playerId).get(chapter.id()));
        if (row != null && (row.paid() || read(() -> season.active(playerId)).equals(chapter.id()))) return true;
        return seasonTransaction(() -> {
            season.join(playerId, Math.max(0, moment.week()));
            ledger.enter(playerId, chapter, options.clock().millis());
            return true;
        });
    }

    /**
     * Counts for the small task of the chapter the player is in. False, using nothing up, when they are not in it, its task is done, or this
     * operation was counted before.
     */
    public synchronized boolean seasonTask(UUID operationId, UUID playerId, SeasonRules.Chapter chapter, int amount) {
        if (amount < 1 || seasonNow() == null) return false;
        var row = read(() -> season.chapters(playerId).get(chapter.id()));
        if (row == null || row.done() || !read(() -> season.active(playerId)).equals(chapter.id())) return false;
        return !run(operationId, "SEASON_TASK|" + playerId + "|" + chapter.id(), () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            ledger.task(playerId, chapter, amount, options.clock().millis());
            return seasonChange(Kind.SEASON_CHAPTER, playerId, chapter.id());
        }, true).replayed();
    }

    /** Remembers that a chapter's task is done already, for something that can be done only once and may come before the chapter opens. */
    public synchronized void seasonTaskEarly(UUID playerId, SeasonRules.Chapter chapter) {
        seasonTransaction(() -> season.mark(playerId, "early:" + chapter.id(), "done"));
    }

    /** Ends a chapter whose task is done (or that has none) and pays it. True only the first time; false when it cannot end yet. */
    public synchronized boolean finishSeasonChapter(UUID playerId, SeasonRules.Chapter chapter) {
        return endSeasonChapter(playerId, chapter).isPresent();
    }

    // gifts and choices

    /** Owes a player some of an item. It is handed over when they are online and have room. Works without a season. A repeat changes nothing. */
    public synchronized Outcome giveSeasonItem(UUID operationId, UUID playerId, String item, int amount) {
        Objects.requireNonNull(playerId);
        if (item == null || item.isBlank() || amount < 1) throw new IllegalArgumentException("Nothing to give: " + item + " x" + amount);
        return run(operationId, "SEASON_GIFT|" + playerId + "|" + item + "|" + amount, () -> {
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            season.gift(playerId, "item:" + operationId, item, amount, options.clock().millis(), true);
            return seasonChange(Kind.SEASON_GIFT, playerId, item);
        });
    }

    public synchronized List<SeasonView.Gift> seasonGifts(UUID playerId) { return read(() -> season.gifts(playerId)); }

    /** The player asks for the reward of a step. False when it is not earned; asking again is fine. */
    public synchronized boolean claimSeasonStep(UUID playerId, int step) {
        return transaction(() -> season.claim(playerId, "step:" + step, options.clock().millis()));
    }

    /** The gift has reached the player. */
    public synchronized void seasonGiftHanded(UUID playerId, String gift) {
        transaction(() -> { season.handed(playerId, gift, options.clock().millis()); return null; });
    }

    /** A small saved choice, "" when there is none. */
    public synchronized String seasonChoice(UUID playerId, String name) { return read(() -> season.choice(playerId, name)); }

    /** Saves a choice over the old one. False when this player has too many different ones. */
    public synchronized boolean chooseForSeason(UUID playerId, String name, String value) {
        return transaction(() -> {
            if (season.choice(playerId, name).isEmpty() && season.choices(playerId) >= MOST_CHOICES) return false;
            season.choose(playerId, name, value);
            return true;
        });
    }

    // the finale

    /** The gift of the finale in {@link #seasonGifts}: a look, so it has no item. */
    public static final String FINALE_GIFT = "finale";

    /** These players took part in the finale; it stays so. Many come in the same moment, so it does not wait for the disk, as {@link #seasonStateSmall}. */
    public synchronized void joinFinale(java.util.Collection<UUID> players) {
        withoutWaiting(() -> { for (var player : players) season.mark(player, FINALE_GIFT, "part"); return null; });
    }

    /** Everybody who took part in a show of the finale. */
    public synchronized List<UUID> finalePlayers() { return read(() -> season.marked(FINALE_GIFT, "part")); }

    /**
     * Gives the finale's gift to these players, all in one commit, and returns those who did not have it yet: once for each player, whichever way they
     * saw the finale. Nobody gets it before an ending is written.
     */
    public synchronized List<UUID> payFinale(java.util.Collection<UUID> players) {
        var operations = new LinkedHashMap<UUID, UUID>();       // before the transaction: each needs a read of its own
        for (var player : players) operations.put(player, seasonOperation(player, "season-finale-gift"));
        return transaction(() -> {
            var paid = new ArrayList<UUID>();
            if (season.state("ending").isEmpty()) return paid;
            options.faults().at(Faults.Point.AFTER_VALIDATION);
            long now = options.clock().millis();
            for (var player : operations.keySet()) {
                if (!season.giftOnce(player, FINALE_GIFT, now)) continue;
                season.note(operations.get(player), Kind.SEASON_GIFT, now);
                paid.add(player);
            }
            return paid;
        });
    }

    /** As {@link #seasonState(String, String)} for something saved often: a crash of the game loses nothing, a power cut can lose the last ones. */
    public synchronized void seasonStateSmall(String name, String value) { withoutWaiting(() -> { season.state(name, value); return null; }); }

    // staff

    public synchronized String seasonState(String name) { return read(() -> season.state(name)); }
    /** An empty value removes it. */
    public synchronized void seasonState(String name, String value) { transaction(() -> { season.state(name, value); return null; }); }

    /** Staff: lights a lamp without using any light up, or makes it dark again (its goal stays). */
    public synchronized void setSeasonLamp(int lamp, boolean lit) {
        seasonTransaction(() -> {
            if (lit) ledger.light(lamp, options.clock().millis());
            else season.saveLit(lamp, null);
            return null;
        });
    }

    /** Staff: sets a lamp's goal by hand. */
    public synchronized void setSeasonGoal(int lamp, long goal) {
        transaction(() -> { season.saveGoal(lamp, goal, -1, options.clock().millis()); return null; });
    }

    /** Staff: opens a chapter for everyone now. */
    public synchronized void openSeasonChapterForAll(SeasonRules.Chapter chapter) {
        seasonTransaction(() -> {
            if (!ledger.isOpen(chapter)) ledger.openForAll(chapter, options.clock().millis());
            return null;
        });
    }

    /** Staff: forgets a player's season, except items owed to them. Light they gave stays in the lamps. */
    public synchronized void resetSeasonPlayer(UUID playerId) {
        transaction(() -> {
            season.forget(playerId);
            season.state("resets:" + playerId, Long.toString(season.stateNumber("resets:" + playerId) + 1));
            return null;
        });
    }

    // --- transaction machinery ------------------------------------------------------------------------

    private Outcome run(UUID operationId, String canonicalRequest, Work<Fresh> work) { return run(operationId, canonicalRequest, work, false); }

    private Outcome run(UUID operationId, String canonicalRequest, Work<Fresh> work, boolean quick) {
        Objects.requireNonNull(operationId);
        String hash = sha256(canonicalRequest);
        long started = System.nanoTime();
        var committed = new Fresh[1];
        Work<Outcome> body = () -> {
            var prior = lookupOperation(operationId);
            if (prior != null) {
                if (!prior.hash().equals(hash))
                    throw new StoreException(Code.OPERATION_REUSED, "Operation ID was used for a different request");
                return decodeOutcome(operationId, prior).asReplay();
            }
            var fresh = work.run();
            committed[0] = fresh;
            countForSeason(fresh, operationId);
            String result = encodeOutcome(fresh);
            try (var statement = db.prepareStatement("""
                    INSERT INTO operations(operation_id, request_hash, kind, pokemon_id, committed_at, result)
                    VALUES(?, ?, ?, ?, ?, ?)""")) {
                statement.setString(1, operationId.toString());
                statement.setString(2, hash);
                statement.setString(3, fresh.kind().name());
                statement.setString(4, fresh.pokemonId() == null ? null : fresh.pokemonId().toString());
                statement.setLong(5, options.clock().millis());
                statement.setString(6, result);
                statement.executeUpdate();
            }
            return new Outcome(operationId, fresh.kind(), fresh.profile(), fresh.wallet(), fresh.cost(),
                    fresh.creditsSpent(), false);
        };
        var outcome = quick ? withoutWaiting(body) : transaction(body);   // listeners below may write too, and those wait for the disk again
        if (waits && !quick && committed[0] != null) loose = false;       // it wrote and waited, which takes all before it along
        notifyCommitted(committed[0], operationId, System.nanoTime() - started);
        tellSeason();
        return outcome;
    }

    private volatile Consumer<Committed> commitListener;

    /**
     * Reports every operation this store commits, once it is durable, to {@code listener} (null stops it). A replay is not reported: it changed nothing.
     * The listener runs on the committing thread while the store is locked, so it must only record and return; its failures are swallowed so a
     * logging fault can never undo or fail an economy change.
     */
    public void onCommit(Consumer<Committed> listener) { this.commitListener = listener; }

    private void notifyCommitted(Fresh fresh, UUID operationId, long nanos) {
        var listener = commitListener;
        if (listener == null || fresh == null || fresh.kind().name().startsWith("SEASON")) return;
        try {
            listener.accept(new Committed(fresh.kind(), operationId, fresh.playerId(), fresh.pokemonId(), fresh.detail(), fresh.spent(), fresh.gained(),
                    fresh.creditsSpent(), fresh.profile(), fresh.wallet(), nanos));
        } catch (RuntimeException ignored) {
            // observation only
        }
    }

    /**
     * Total of each material across every wallet: the economy's money supply, for balancing. One aggregate query; the balances of players who
     * never come back count as well.
     */
    public synchronized Map<MaterialId, Long> materialSupply() {
        var supply = new EnumMap<MaterialId, Long>(MaterialId.class);
        try (var statement = db.prepareStatement("SELECT material_id, SUM(amount) FROM wallet_balances GROUP BY material_id");
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                try {
                    supply.put(MaterialId.fromId(rows.getString(1)), rows.getLong(2));
                } catch (IllegalArgumentException unknown) {
                    // a material written by a newer build
                }
            }
        } catch (SQLException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Cannot total the wallets", exception);
        }
        return supply;
    }

    /** How many wallets exist (players who ever held a material). */
    public synchronized int walletCount() {
        try (var statement = db.prepareStatement("SELECT COUNT(*) FROM wallets"); var rows = statement.executeQuery()) {
            return rows.next() ? rows.getInt(1) : 0;
        } catch (SQLException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Cannot count the wallets", exception);
        }
    }

    private <T> T transaction(Work<T> work) {
        T result;
        try {
            result = work.run();
            options.faults().at(Faults.Point.BEFORE_COMMIT);
            db.commit();
            unflushed = true;
            loose |= !waits;
        } catch (RuntimeException | Error exception) {
            rollbackQuietly();
            throw exception;
        } catch (SQLException exception) {
            rollbackQuietly();
            throw new StoreException(Code.STORE_UNAVAILABLE, "Progression store write failed", exception);
        }
        options.faults().at(Faults.Point.AFTER_COMMIT);
        return result;
    }

    /** True while {@link #together} runs. Guarded by this store's lock, like the connection. */
    private boolean together;
    /** The season events of the operations that are committed in the running group. */
    private int settled;
    private boolean unflushed;
    /** Whether commits wait for the disk now, and whether something was committed without since the last that surely did (one that writes nothing may not). */
    private boolean waits = true, loose;

    /**
     * What was committed without waiting for the disk is on it when this returns: one wait for all of it, and none when a later commit took it along.
     * A crash of the game loses nothing of it either way; this is against a power cut.
     */
    public synchronized void saveNow() { if (loose && !together) flush(); }

    /**
     * Runs many operations and waits for the disk once, at the end, instead of after each. Every operation is still its own transaction with its own ID:
     * whatever stops the server in the middle, those that are recorded are whole, and doing the work again pays only the rest. When this returns
     * everything is on the disk. So show or hand over nothing from inside; do that afterwards. If it throws, treat the work as not done and repeat it.
     */
    public synchronized <T> T together(java.util.function.Supplier<T> work) {
        if (together) return work.get();
        waitForDisk(false);
        together = true;
        settled = 0;
        unflushed = false;
        try {
            return work.get();
        } finally {
            together = false;
            settled = 0;
            waitForDisk(true);
            if (unflushed) flush();
            tellSeason();
        }
    }

    /** A commit that waits for the disk takes every commit before it along: they are in the same log. */
    private void flush() {
        transaction(() -> {
            try (var statement = db.prepareStatement("INSERT INTO meta(key, value) VALUES('flushed', '1') "
                    + "ON CONFLICT(key) DO UPDATE SET value = CAST(CAST(value AS INTEGER) + 1 AS TEXT)")) {
                statement.executeUpdate();
            }
            return null;
        });
        loose = false;
    }

    /** One transaction whose commit does not wait for the disk. The setting cannot change inside a transaction, so both changes stand around it. */
    private <T> T withoutWaiting(Work<T> work) {
        if (together) return transaction(work);
        waitForDisk(false);
        try {
            return transaction(work);
        } finally {
            waitForDisk(true);
        }
    }

    private void waitForDisk(boolean wait) {
        try {
            db.setAutoCommit(true);
            try (var statement = db.createStatement()) {
                statement.execute("PRAGMA synchronous=" + (wait ? "FULL" : "NORMAL"));
            } finally {
                db.setAutoCommit(false);
            }
            waits = wait;
        } catch (SQLException exception) {
            throw new StoreException(Code.STORE_UNAVAILABLE, "Could not set how the progression store waits for the disk", exception);
        }
    }

    private void rollbackQuietly() {
        ledger.dropEvents(settled);                                          // what earlier operations of the same group did still stands
        try { db.rollback(); } catch (SQLException ignored) { }
    }

    // --- row access -----------------------------------------------------------------------------------

    private Optional<ProfileV1> loadProfile(UUID pokemonId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT body FROM profiles WHERE pokemon_id = ?")) {
            statement.setString(1, pokemonId.toString());
            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(decodeProfile(rows.getString(1), pokemonId)) : Optional.empty();
            }
        }
    }

    private ProfileV1 decodeProfile(String body, UUID pokemonId) {
        try {
            return codec.decode(body, pokemonId);
        } catch (RuntimeException exception) {
            throw new StoreException(Code.STORED_DATA_INVALID, "Stored profile failed validation (preserved)", exception);
        }
    }

    private void insertProfile(ProfileV1 profile) throws SQLException {
        try (var statement = db.prepareStatement(
                "INSERT INTO profiles(profile_id, pokemon_id, revision, body) VALUES(?, ?, ?, ?)")) {
            statement.setString(1, profile.profileId().toString());
            statement.setString(2, profile.pokemonId().toString());
            statement.setLong(3, profile.revision());
            statement.setString(4, codec.encode(profile));
            statement.executeUpdate();
        }
    }

    private void updateProfile(ProfileV1 next, long expectedRevision) throws SQLException {
        try (var statement = db.prepareStatement(
                "UPDATE profiles SET revision = ?, body = ? WHERE profile_id = ? AND revision = ?")) {
            statement.setLong(1, next.revision());
            statement.setString(2, codec.encode(next));
            statement.setString(3, next.profileId().toString());
            statement.setLong(4, expectedRevision);
            if (statement.executeUpdate() != 1)
                throw new StoreException(Code.STALE_PROFILE, "Profile changed during the operation");
        }
    }

    private void recordMilestones(UUID profileId, Collection<Integer> levels, UUID operationId) throws SQLException {
        for (int level : levels) {
            try (var statement = db.prepareStatement(
                    "INSERT INTO milestone_awards(profile_id, milestone_level, operation_id) VALUES(?, ?, ?)")) {
                statement.setString(1, profileId.toString());
                statement.setInt(2, level);
                statement.setString(3, operationId.toString());
                statement.executeUpdate();
            }
        }
    }

    private String migrationDigest(UUID profileId) throws SQLException {
        try (var statement = db.prepareStatement("SELECT source_digest FROM migrations WHERE profile_id = ?")) {
            statement.setString(1, profileId.toString());
            try (var rows = statement.executeQuery()) { return rows.next() ? rows.getString(1) : null; }
        }
    }

    private MaterialWallet loadWallet(UUID playerId) throws SQLException {
        long revision;
        try (var statement = db.prepareStatement("SELECT revision FROM wallets WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return MaterialWallet.EMPTY;
                revision = rows.getLong(1);
            }
        }
        var balances = new EnumMap<MaterialId, Long>(MaterialId.class);
        try (var statement = db.prepareStatement("SELECT material_id, amount FROM wallet_balances WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    try {
                        balances.put(MaterialId.fromId(rows.getString(1)), rows.getLong(2));
                    } catch (IllegalArgumentException exception) {
                        throw new StoreException(Code.STORED_DATA_INVALID, "Stored wallet has an unknown material", exception);
                    }
                }
            }
        }
        return new MaterialWallet(revision, balances);
    }

    private void saveWallet(UUID playerId, MaterialWallet before, MaterialWallet after) throws SQLException {
        if (before.revision() == 0) {
            try (var statement = db.prepareStatement("INSERT INTO wallets(player_id, revision) VALUES(?, ?)")) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, after.revision());
                statement.executeUpdate();
            }
        } else {
            try (var statement = db.prepareStatement("UPDATE wallets SET revision = ? WHERE player_id = ? AND revision = ?")) {
                statement.setLong(1, after.revision());
                statement.setString(2, playerId.toString());
                statement.setLong(3, before.revision());
                if (statement.executeUpdate() != 1)
                    throw new StoreException(Code.STALE_WALLET, "Wallet changed during the operation");
            }
        }
        for (var id : MaterialId.values()) {
            if (leftOutOfWallet(id, after)) {
                try (var statement = db.prepareStatement("DELETE FROM wallet_balances WHERE player_id = ? AND material_id = ?")) {
                    statement.setString(1, playerId.toString());
                    statement.setString(2, id.id());
                    statement.executeUpdate();
                }
                continue;
            }
            try (var statement = db.prepareStatement("""
                    INSERT INTO wallet_balances(player_id, material_id, amount) VALUES(?, ?, ?)
                    ON CONFLICT(player_id, material_id) DO UPDATE SET amount = excluded.amount""")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, id.id());
                statement.setLong(3, after.balance(id));
                statement.executeUpdate();
            }
        }
    }

    /**
     * A jar from before Charters refuses a stored wallet naming a material it does not know. The Charter materials live as items and are almost
     * never held as a balance, so they are written only while there is one.
     */
    private static boolean leftOutOfWallet(MaterialId id, MaterialWallet wallet) {
        return wallet.balance(id) == 0 && CharterRules.ITEMS_ONLY.contains(id);
    }

    private Recorded lookupOperation(UUID operationId) throws SQLException {
        try (var statement = db.prepareStatement(
                "SELECT request_hash, kind, pokemon_id, result FROM operations WHERE operation_id = ?")) {
            statement.setString(1, operationId.toString());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return null;
                String pokemon = rows.getString(3);
                return new Recorded(rows.getString(1), Kind.valueOf(rows.getString(2)),
                        pokemon == null ? null : UUID.fromString(pokemon), rows.getString(4));
            }
        }
    }

    // --- result encoding ------------------------------------------------------------------------------

    private String encodeOutcome(Fresh fresh) {
        var root = new JsonObject();
        root.addProperty("kind", fresh.kind().name());
        if (fresh.profile() != null) root.add("profile", JsonParser.parseString(codec.encode(fresh.profile())));
        if (fresh.wallet() != null) {
            var wallet = new JsonObject();
            wallet.addProperty("revision", fresh.wallet().revision());
            var balances = new JsonObject();
            for (var id : MaterialId.values())
                if (!leftOutOfWallet(id, fresh.wallet())) balances.addProperty(id.id(), fresh.wallet().balance(id));
            wallet.add("balances", balances);
            root.add("wallet", wallet);
        }
        var cost = new JsonObject();
        new TreeMap<String, Long>(toIds(fresh.cost())).forEach(cost::addProperty);
        root.add("cost", cost);
        root.addProperty("creditsSpent", fresh.creditsSpent());
        return root.toString();
    }

    private static Map<String, Long> toIds(Map<MaterialId, Long> amounts) {
        var result = new HashMap<String, Long>();
        amounts.forEach((id, amount) -> result.put(id.id(), amount));
        return result;
    }

    private Outcome decodeOutcome(UUID operationId, Recorded recorded) {
        try {
            var root = JsonParser.parseString(recorded.result()).getAsJsonObject();
            ProfileV1 profile = null;
            if (root.has("profile")) profile = codec.decode(root.get("profile").toString(), recorded.pokemonId());
            MaterialWallet wallet = null;
            if (root.has("wallet")) {
                var object = root.getAsJsonObject("wallet");
                var balances = new EnumMap<MaterialId, Long>(MaterialId.class);
                object.getAsJsonObject("balances").entrySet()
                        .forEach(e -> balances.put(MaterialId.fromId(e.getKey()), e.getValue().getAsLong()));
                wallet = new MaterialWallet(object.get("revision").getAsLong(), balances);
            }
            var cost = new EnumMap<MaterialId, Long>(MaterialId.class);
            root.getAsJsonObject("cost").entrySet()
                    .forEach(e -> cost.put(MaterialId.fromId(e.getKey()), e.getValue().getAsLong()));
            return new Outcome(operationId, recorded.kind(), profile, wallet, cost,
                    root.get("creditsSpent").getAsInt(), false);
        } catch (RuntimeException exception) {
            throw new StoreException(Code.STORED_DATA_INVALID, "Recorded operation result is unreadable (preserved)", exception);
        }
    }

    private static String sha256(String text) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
