package com.cobbleascend.store;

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

    private ProgressionStore(Path file, RankedRules rules, UUID authorityId, Options options, Connection db) {
        this.file = file;
        this.rules = rules;
        this.authorityId = authorityId;
        this.options = options;
        this.codec = new ProfileV1Codec(rules);
        this.db = db;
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
     * Writes a consistent copy of the live store to {@code target} (a new file), safe while the server runs: SQLite makes the copy itself, so it holds every
     * committed operation and none of an unfinished one. See {@link StoreBackups} for the dated snapshots the mod keeps.
     */
    public synchronized void backupTo(Path target) {
        try {
            if (target.getParent() != null) Files.createDirectories(target.getParent());
            db.commit();
            boolean was = db.getAutoCommit();
            db.setAutoCommit(true);   // VACUUM cannot run inside a transaction
            try {
                snapshot(db, target);
            } finally {
                db.setAutoCommit(was);
            }
        } catch (SQLException | java.io.IOException exception) {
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
            // Whom Regigigas has chosen: an extra table with no version bump, like the ones above.
            createChosenTable();
            createTrophiesTable();
            // The Smart Box (locks, the week's released Pokemon) and Welcome Back (when a player was last here): extra tables, no version bump.
            createBoxTables();
            if (meta("wild_secret") == null) {
                byte[] secret = new byte[32];
                new SecureRandom().nextBytes(secret);
                putMeta("wild_secret", HexFormat.of().formatHex(secret));
            }
            wildSecret = HexFormat.of().parseHex(meta("wild_secret"));
            db.commit();
        } catch (RuntimeException | SQLException exception) {
            db.rollback();
            throw exception;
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

    public synchronized void markProjected(UUID profileId, long revision) {
        transaction(() -> {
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

    private boolean customNameTaken(String name, int num) throws SQLException {
        try (var statement = db.prepareStatement("SELECT 1 FROM custom_moves WHERE name = ? AND num <> ?")) {
            statement.setString(1, name);
            statement.setInt(2, num);
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    /**
     * Records a new move. Past the {@code free} ones and the discs used so far it takes a Master Disc from the wallet, in the same transaction; a
     * {@link CraftException} when there is none, and nothing has changed. Empty when the name is taken. The Pokemon must not be another move's.
     */
    public synchronized Optional<CustomMove> createCustomMove(UUID operationId, UUID author, UUID pokemonId, String name, String spec, String script, String replaced, int free) {
        var count = customMoveCount(author);
        if (read(() -> customNameTaken(name, 0))) return Optional.empty();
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
        try (var statement = db.prepareStatement("INSERT INTO custom_moves(num, author_id, pokemon_id, name, spec, script, replaced, created_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?)")) {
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
        return customMove(num);
    }

    /** Changes a move; once locked only its script does. Empty when the name is taken or the move is gone. A takedown by staff stays. */
    public synchronized Optional<CustomMove> changeCustomMove(int num, String name, String spec, String script) {
        return transaction(() -> {
            if (customNameTaken(name, num)) return Optional.<CustomMove>empty();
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
            try (var statement = db.prepareStatement(
                    "INSERT INTO vouchers(batch_id, player_id, material_id, minted, outstanding, delivered, created_at) VALUES(?, ?, ?, ?, ?, 0, ?)")) {
                statement.setString(1, voucherBatchId(operationId).toString());
                statement.setString(2, playerId.toString());
                statement.setString(3, material.id());
                statement.setLong(4, amount);
                statement.setLong(5, amount);
                statement.setLong(6, options.clock().millis());
                statement.executeUpdate();
            }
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
            for (var entry : issued.entrySet()) {
                try (var statement = db.prepareStatement(
                        "INSERT INTO vouchers(batch_id, player_id, material_id, minted, outstanding, delivered, created_at) VALUES(?, ?, ?, ?, ?, 0, ?)")) {
                    statement.setString(1, rewardBatchId(operationId, entry.getKey()).toString());
                    statement.setString(2, playerId.toString());
                    statement.setString(3, entry.getKey().id());
                    statement.setLong(4, entry.getValue());
                    statement.setLong(5, entry.getValue());
                    statement.setLong(6, options.clock().millis());
                    statement.executeUpdate();
                }
            }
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

    public synchronized Optional<Voucher> voucher(UUID batchId) {
        return read(() -> {
            try (var statement = db.prepareStatement(
                    "SELECT batch_id, player_id, material_id, minted, outstanding, delivered, created_at FROM vouchers WHERE batch_id = ?")) {
                statement.setString(1, batchId.toString());
                try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(readVoucher(rows)) : Optional.<Voucher>empty(); }
            }
        });
    }

    private Voucher readVoucher(java.sql.ResultSet rows) throws SQLException {
        return new Voucher(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), MaterialId.fromId(rows.getString(3)),
                rows.getLong(4), rows.getLong(5), rows.getInt(6) == 1, rows.getLong(7));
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
        });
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

    // --- transaction machinery ------------------------------------------------------------------------

    private Outcome run(UUID operationId, String canonicalRequest, Work<Fresh> work) {
        Objects.requireNonNull(operationId);
        String hash = sha256(canonicalRequest);
        long started = System.nanoTime();
        var committed = new Fresh[1];
        var outcome = transaction(() -> {
            var prior = lookupOperation(operationId);
            if (prior != null) {
                if (!prior.hash().equals(hash))
                    throw new StoreException(Code.OPERATION_REUSED, "Operation ID was used for a different request");
                return decodeOutcome(operationId, prior).asReplay();
            }
            var fresh = work.run();
            committed[0] = fresh;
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
        });
        notifyCommitted(committed[0], operationId, System.nanoTime() - started);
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
        if (listener == null || fresh == null) return;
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

    private void rollbackQuietly() {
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
            for (var id : MaterialId.values()) balances.addProperty(id.id(), fresh.wallet().balance(id));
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
