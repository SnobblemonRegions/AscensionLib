package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.MeteorRewards;
import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.store.EncounterRewards.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** A payout of a whole encounter with one wait for the disk: the server is stopped at every step of it, by a kill and by a power cut, and pays again. */
class PayoutTogetherTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final List<UUID> PLAYERS = List.of(new UUID(7, 1), new UUID(7, 2), new UUID(7, 3));
    @TempDir Path dir;
    private int copies;

    private static final class Killed extends Error {}

    /** Every store starts as a copy of one, since what a drop holds depends on the store's own secret. */
    private ProgressionStore open(Path file, Faults faults) {
        var first = dir.resolve("first.db");
        try {
            if (!Files.exists(first)) ProgressionStore.open(first, RankedRules.defaults(), AUTH).close();
            if (!Files.exists(file)) Files.copy(first, file);
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
        return ProgressionStore.open(file, RankedRules.defaults(), AUTH, ProgressionStore.Options.defaults().withFaults(faults));
    }

    private static UUID id(String text) { return UUID.nameUUIDFromBytes(text.getBytes()); }

    /** What a meteor pays: the cores as vouchers, a first Charter, the Charter materials, and an early core for one more. */
    private static void pay(ProgressionStore store, Collection<UUID> players) {
        store.together(() -> {
            var rewards = new EncounterRewards(store);
            rewards.physicalRewards(() -> true);
            var payouts = new ArrayList<Payout>();
            for (var player : players) payouts.add(new Payout(player, Map.of(MaterialId.STAR_CORE, 3L)));
            rewards.settle(new Settlement("meteor-1", EncounterOutcome.VICTORY, "meteor_large", payouts));
            for (var player : players) {
                store.payFirstCharter(player);
                store.payCelestialMaterials(id("materials|" + player), player, MeteorRewards.Size.LARGE);
            }
            return null;
        });
    }

    /** Everything a player owns, however it is held. */
    private static Map<String, Long> owned(ProgressionStore store, UUID player) {
        var out = new TreeMap<String, Long>();
        for (var material : MaterialId.values()) if (store.wallet(player).balance(material) > 0) out.merge(material.id(), store.wallet(player).balance(material), Long::sum);
        for (var voucher : store.undeliveredVouchers(player)) out.merge(voucher.material().id(), voucher.outstanding(), Long::sum);
        out.put("charters", (long) store.atlasReturning(player).size());
        return out;
    }

    private Path copy(Path from) throws IOException {
        var to = Files.createDirectories(dir.resolve("copy" + copies++)).resolve("p.db");
        Files.copy(from, to);
        var log = from.resolveSibling("p.db-wal");
        if (Files.exists(log)) Files.copy(log, to.resolveSibling("p.db-wal"));
        return to;
    }

    private void paysExactlyTheRest(Path stopped, List<Map<String, Long>> right, String where) {
        try (var store = open(stopped, Faults.NONE)) {
            pay(store, PLAYERS);
            pay(store, PLAYERS);
            for (int i = 0; i < PLAYERS.size(); i++) assertEquals(right.get(i), owned(store, PLAYERS.get(i)), where);
        }
    }

    private List<Map<String, Long>> right() {
        try (var store = open(dir.resolve("right.db"), Faults.NONE)) {
            pay(store, PLAYERS);
            var out = new ArrayList<Map<String, Long>>();
            for (var player : PLAYERS) out.add(owned(store, player));
            assertEquals(3L, out.get(0).get("star_core"));
            assertEquals(1L, out.get(0).get("charters"));
            assertTrue(out.get(0).size() >= 3, "and Charter materials: " + out);
            return out;
        }
    }

    @Test void aKillAtAnyStepLosesNothingAndPaysNothingTwice() throws Exception {
        var right = right();
        int steps = 0;
        for (boolean stopped = true; stopped; steps++) {
            stopped = false;
            var file = Files.createDirectories(dir.resolve("live" + steps)).resolve("p.db");
            int[] left = {Integer.MAX_VALUE};
            Path[] taken = new Path[1];
            try (var store = open(file, point -> {
                if (left[0]-- != 0) return;
                try { taken[0] = copy(file); } catch (IOException failure) { throw new AssertionError(failure); }
                throw new Killed();
            })) {
                left[0] = steps;
                pay(store, PLAYERS);
            } catch (Killed expected) {
                stopped = true;
            }
            if (stopped) paysExactlyTheRest(taken[0], right, "killed at step " + steps);
        }
        assertTrue(steps > 30, "steps: " + steps);
    }

    @Test void aPowerCutThatTakesAnyPartOfTheLogLosesWholeOperationsOnly() throws Exception {
        var right = right();
        var file = Files.createDirectories(dir.resolve("power")).resolve("p.db");
        long before, after;
        Path whole;
        try (var store = open(file, Faults.NONE)) {
            before = Files.size(file.resolveSibling("p.db-wal"));
            pay(store, PLAYERS);
            after = Files.size(file.resolveSibling("p.db-wal"));
            whole = copy(file);
        }
        assertTrue(after > before);
        for (int cut = 0; cut <= 24; cut++) {
            var part = copy(whole);
            try (var log = java.nio.channels.FileChannel.open(part.resolveSibling("p.db-wal"), StandardOpenOption.WRITE)) {
                log.truncate(before + (after - before) * cut / 24);
            }
            paysExactlyTheRest(part, right, "log cut at " + cut + " of 24");
        }
    }

    @Test void oneFailedOperationLeavesTheOthersAndTheStoreWaitsForTheDiskAgain() throws Exception {
        try (var store = open(dir.resolve("p.db"), Faults.NONE)) {
            int[] waits = new int[2];
            store.together(() -> {
                store.grant(id("a"), PLAYERS.get(0), Map.of(MaterialId.FACET, 1L), "t");
                assertThrows(StoreException.class, () -> store.grant(id("a"), PLAYERS.get(0), Map.of(MaterialId.FACET, 2L), "t"));
                store.together(() -> store.grant(id("b"), PLAYERS.get(0), Map.of(MaterialId.FACET, 4L), "t"));
                waits[0] = waits(store);
                return null;
            });
            waits[1] = waits(store);
            assertArrayEquals(new int[] {1, 2}, waits, "NORMAL inside, FULL after");
            assertEquals(5, store.wallet(PLAYERS.get(0)).balance(MaterialId.FACET));
            assertThrows(IllegalStateException.class, () -> store.together(() -> { throw new IllegalStateException(); }));
            assertEquals(2, waits(store));
        }
    }

    private static int waits(ProgressionStore store) {
        try {
            var field = ProgressionStore.class.getDeclaredField("db");
            field.setAccessible(true);
            var db = (java.sql.Connection) field.get(store);
            try (var statement = db.createStatement(); var rows = statement.executeQuery("PRAGMA synchronous")) { return rows.getInt(1); } finally { db.commit(); }
        } catch (ReflectiveOperationException | java.sql.SQLException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test void onlyOldOperationsThatCannotComeAgainAreForgotten() {
        var file = dir.resolve("old.db");
        var spent = UUID.randomUUID();
        var fixed = id("fixed");
        var paid = UUID.randomUUID();
        var start = Instant.parse("2027-01-04T10:00:00Z");
        for (int day : new int[] {0, 13, 15}) {
            var options = ProgressionStore.Options.defaults().withClock(Clock.fixed(start.plus(Duration.ofDays(day)), ZoneOffset.UTC));
            try (var store = ProgressionStore.open(file, RankedRules.defaults(), AUTH, options)) {
                if (day == 0) {
                    store.seasonRecordSmall(spent, List.of());
                    store.seasonRecord(fixed, List.of());
                    store.grant(paid, PLAYERS.get(0), Map.of(MaterialId.FACET, 1L), "t");
                }
                assertEquals(day < 15, store.hasOperation(spent));
                assertTrue(store.hasOperation(fixed));
                assertTrue(store.hasOperation(paid), "a payment is never forgotten");
            }
        }
    }

    @Test void theKeeperEmptiesTheLogAndCopiesTheStoreWhilePaymentsGoOn() throws Exception {
        try (var store = open(dir.resolve("p.db"), Faults.NONE); var keeper = new StoreKeeper(store, problem -> fail(problem))) {
            for (int i = 0; i < 50; i++) store.grant(UUID.randomUUID(), PLAYERS.get(0), Map.of(MaterialId.FACET, 1L), "t");
            assertEquals(0, keeper.writeBackNow().get(20, TimeUnit.SECONDS));
            var copying = keeper.backup(dir.resolve("backups"), Clock.systemUTC());
            int more = 0;
            do { store.grant(UUID.randomUUID(), PLAYERS.get(0), Map.of(MaterialId.FACET, 1L), "t"); more++; } while (!copying.isDone() && more < 2000);
            var made = copying.get(20, TimeUnit.SECONDS);
            assertEquals(50 + more, store.wallet(PLAYERS.get(0)).balance(MaterialId.FACET));
            try (var again = open(made, Faults.NONE)) {
                long has = again.wallet(PLAYERS.get(0)).balance(MaterialId.FACET);
                assertTrue(has >= 50 && has <= 50 + more, "one moment of the store: " + has);
            }
            try (var files = Files.list(dir.resolve("backups"))) { assertTrue(files.noneMatch(f -> f.toString().endsWith(".part"))); }
        }
    }

    /** A measurement, on the drive this folder is on. */
    @Test @EnabledIfEnvironmentVariable(named = "PAYOUT_COST", matches = ".+") void cost() throws Exception {
        var folder = Files.createTempDirectory(Path.of("build").toAbsolutePath(), "payout-cost");
        var out = new StringBuilder();
        for (int count : new int[] {25, 40}) try (var store = open(folder.resolve(count + ".db"), Faults.NONE); var keeper = new StoreKeeper(store, out::append)) {
            var players = new ArrayList<UUID>();
            for (int i = 0; i < count; i++) players.add(new UUID(count, i));
            long start = System.nanoTime();
            {                                                                // as it was: each operation waits
                var rewards = new EncounterRewards(store);
                rewards.physicalRewards(() -> true);
                for (var player : players) {
                    rewards.settle(new Settlement("old", EncounterOutcome.VICTORY, "meteor_large", List.of(new Payout(player, Map.of(MaterialId.STAR_CORE, 3L)))));
                    store.payFirstCharter(player);
                    store.payCelestialMaterials(UUID.randomUUID(), player, MeteorRewards.Size.LARGE);
                }
                out.append("PAYOUT before, ").append(count).append(" players: ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
                players.replaceAll(player -> new UUID(99 + count, player.getLeastSignificantBits()));
                start = System.nanoTime();
            }
            pay(store, players);
            out.append("PAYOUT now, ").append(count).append(" players: ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
            var waiting = store.undeliveredVouchers(players.get(0));
            start = System.nanoTime();
            for (var voucher : waiting) store.markVoucherDelivered(voucher.batchId());
            out.append("PAYOUT marks of one player one by one, ").append(waiting.size()).append(": ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
            var others = store.undeliveredVouchers(players.get(1));
            start = System.nanoTime();
            store.together(() -> { for (var voucher : others) store.markVoucherDelivered(voucher.batchId()); return null; });
            out.append("PAYOUT marks of one player together, ").append(others.size()).append(": ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
            start = System.nanoTime();
            keeper.writeBackNow().get();
            out.append("PAYOUT writing the log back, now in the background: ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
            start = System.nanoTime();
            keeper.backup(folder.resolve("copies" + count), Clock.systemUTC()).get();
            out.append("PAYOUT snapshot, now in the background: ").append((System.nanoTime() - start) / 1000 / 1000.0).append(" ms\n");
        }
        System.out.print(out);
        try (var files = Files.walk(folder)) { for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file); }
    }
}
