package com.ascensionlib.wallet;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.store.*;
import com.cobbleascend.store.EncounterRewards.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Handing rewards over, with the server stopped at every step, by a kill: a reward arrives once, whatever was saved last. */
class DeliveryTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5"), ANN = new UUID(3, 1);
    @TempDir Path dir;
    private int copies;

    private static final class Killed extends Error {}

    /** An inventory of stacks, and the player's file: what a restart brings back. */
    private static class Pack implements Delivery.Bag {
        record Stack(MaterialId material, UUID batch, long units) {}
        final List<Stack> stacks = new ArrayList<>();
        List<Stack> file = List.of();
        int slots = 36, saves;
        Runnable step = () -> {};

        @Override public int freeSlots() { return slots - stacks.size(); }
        @Override public boolean carries(MaterialId material) { return stacks.stream().anyMatch(s -> s.material() == material); }
        @Override public long carried(UUID batch) { return stacks.stream().filter(s -> s.batch().equals(batch)).mapToLong(Stack::units).sum(); }
        @Override public long room(MaterialId material, UUID batch) { return freeSlots() * 64L; }
        @Override public void give(MaterialId material, int units, UUID batch) {
            step.run();
            stacks.add(new Stack(material, batch, units));
            step.run();
        }
        @Override public void save() {
            step.run();
            file = List.copyOf(stacks);
            saves++;
            step.run();
        }
    }

    private ProgressionStore open(Path file, Faults faults) {
        return ProgressionStore.open(file, RankedRules.defaults(), AUTH, ProgressionStore.Options.defaults().withFaults(faults));
    }

    private static void pay(ProgressionStore store, String encounter, Map<MaterialId, Long> what) {
        var rewards = new EncounterRewards(store);
        rewards.physicalRewards(() -> true);
        rewards.settle(new Settlement(encounter, EncounterOutcome.VICTORY, "meteor_large", List.of(new Payout(ANN, what))));
    }

    /** Two meteors: cores, more dust than a stack, and items that never go to the wallet, twice. */
    private static void owe(ProgressionStore store) {
        pay(store, "one", Map.of(MaterialId.STAR_CORE, 3L, MaterialId.RESONANCE_DUST, 100L));
        pay(store, "two", Map.of(MaterialId.STAR_CORE, 2L));
        for (int i = 0; i < 2; i++) store.payCelestialMaterials(new UUID(5, i), ANN, MeteorRewards.Size.LARGE);
    }

    /** What the player can really use of each material: the wallet, and the carried items as far as their batch still pays. */
    private static Map<MaterialId, Long> worth(ProgressionStore store, Pack pack) {
        var out = new TreeMap<MaterialId, Long>();
        for (var material : MaterialId.values()) if (store.wallet(ANN).balance(material) > 0) out.put(material, store.wallet(ANN).balance(material));
        var batches = new HashMap<UUID, MaterialId>();
        pack.stacks.forEach(stack -> batches.put(stack.batch(), stack.material()));
        batches.forEach((batch, material) -> {
            assertEquals(store.voucher(batch).orElseThrow().outstanding(), pack.carried(batch), "items and record agree: " + material);
            out.merge(material, pack.carried(batch), Long::sum);
        });
        assertTrue(store.undeliveredVouchers(ANN).isEmpty());
        return out;
    }

    private Path copy(Path from) {
        try {
            var to = Files.createDirectories(dir.resolve("copy" + copies++)).resolve("p.db");
            Files.copy(from, to);
            var log = from.resolveSibling("p.db-wal");
            if (Files.exists(log)) Files.copy(log, to.resolveSibling("p.db-wal"));
            return to;
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test void aKillAtAnyStepLosesNothingAndGivesNothingTwice() throws IOException {
        var owed = Files.createDirectories(dir.resolve("owed")).resolve("p.db");
        try (var store = open(owed, Faults.NONE)) { owe(store); }
        Map<MaterialId, Long> right;
        try (var store = open(copy(owed), Faults.NONE)) {
            var pack = new Pack();
            var done = Delivery.run(store, ANN, pack, new HashSet<>());
            right = worth(store, pack);
            assertEquals(5, right.get(MaterialId.STAR_CORE));
            assertEquals(100, right.get(MaterialId.RESONANCE_DUST));
            assertEquals(36, store.wallet(ANN).balance(MaterialId.RESONANCE_DUST), "one stack as items, the rest in the wallet");
            assertTrue(done.given().size() >= 5 && done.problems().isEmpty());
            assertEquals(1, pack.saves, "one save for all of it");
            assertTrue(Delivery.run(store, ANN, pack, new HashSet<>()).given().isEmpty());
        }
        int steps = 0;
        for (boolean stopped = true; stopped; steps++) {
            stopped = false;
            var live = copy(owed);
            var pack = new Pack();
            int[] left = {Integer.MAX_VALUE};
            Path[] taken = new Path[1];
            Runnable step = () -> {
                if (left[0]-- != 0) return;
                taken[0] = copy(live);
                throw new Killed();
            };
            pack.step = step;
            try (var store = open(live, point -> step.run())) {
                left[0] = steps;
                Delivery.run(store, ANN, pack, new HashSet<>());
            } catch (Killed expected) {
                stopped = true;
            }
            if (!stopped) break;
            var again = new Pack();
            again.stacks.addAll(pack.file);                                   // the player as last saved
            try (var store = open(taken[0], Faults.NONE)) {
                Delivery.run(store, ANN, again, new HashSet<>());
                assertEquals(right, worth(store, again), "killed at step " + steps);
            }
        }
        assertTrue(steps > 25, "steps: " + steps);
    }

    @Test void aRecordThatFailsWhileTheServerRunsGivesNothingTwice() {
        boolean[] broken = {false};
        try (var store = open(dir.resolve("p.db"), point -> { if (broken[0]) throw new IllegalStateException("disk"); })) {
            owe(store);
            var pack = new Pack();
            var unconfirmed = new HashSet<UUID>();
            int[] saves = {0};
            pack.step = () -> { if (++saves[0] > 0 && pack.saves == 1) broken[0] = true; };
            assertThrows(RuntimeException.class, () -> Delivery.run(store, ANN, pack, unconfirmed));
            broken[0] = false;
            pack.step = () -> {};
            int before = pack.stacks.size();
            Delivery.run(store, ANN, pack, unconfirmed);
            assertEquals(before, pack.stacks.size());
            assertEquals(5, worth(store, pack).get(MaterialId.STAR_CORE));
            assertTrue(unconfirmed.isEmpty());
        }
    }

    @Test void itemsMovedAwayBeforeTheRecordAreWorthNothingTheSecondTime() {
        try (var store = open(dir.resolve("p.db"), Faults.NONE)) {
            pay(store, "one", Map.of(MaterialId.STAR_CORE, 3L));
            var chest = new Pack();
            var batch = store.undeliveredVouchers(ANN).get(0).batchId();
            chest.give(MaterialId.STAR_CORE, 3, batch);                        // saved with the chest, then the server was killed
            Delivery.run(store, ANN, new Pack(), new HashSet<>());
            for (int i = 0; i < 2; i++) store.redeemVoucher(UUID.randomUUID(), ANN, batch, 3);
            assertEquals(3, store.wallet(ANN).balance(MaterialId.STAR_CORE));
        }
    }

    @Test void aFullInventorySendsMaterialsToTheWalletAndLetsItemsWait() {
        try (var store = open(dir.resolve("p.db"), Faults.NONE)) {
            owe(store);
            var pack = new Pack();
            pack.slots = 0;
            Delivery.run(store, ANN, pack, new HashSet<>());
            assertEquals(5, store.wallet(ANN).balance(MaterialId.STAR_CORE));
            assertTrue(store.undeliveredVouchers(ANN).stream().allMatch(v -> CharterRules.ITEMS_ONLY.contains(v.material())));
            assertFalse(store.undeliveredVouchers(ANN).isEmpty());
            assertEquals(0, pack.saves);
        }
    }

    @Test void aPlayerWhoCouldNotBeSavedHasNothingMarkedAndGetsNothingTwice() {
        try (var store = open(dir.resolve("p.db"), Faults.NONE)) {
            owe(store);
            boolean[] full = {true};
            var pack = new Pack() {
                @Override public void save() { if (full[0]) throw new IllegalStateException("disk full"); super.save(); }
            };
            var unconfirmed = new HashSet<UUID>();
            for (int i = 0; i < 3; i++) assertThrows(IllegalStateException.class, () -> Delivery.run(store, ANN, pack, unconfirmed));
            var due = store.undeliveredVouchers(ANN).stream().map(Voucher::batchId).toList();
            assertFalse(pack.stacks.isEmpty());
            for (var stack : pack.stacks) assertTrue(due.contains(stack.batch()), "items that are not saved are still due");
            int stacks = pack.stacks.size();
            full[0] = false;
            Delivery.run(store, ANN, pack, unconfirmed);
            assertEquals(stacks, pack.stacks.size());
            assertEquals(5, worth(store, pack).get(MaterialId.STAR_CORE));
            assertTrue(unconfirmed.isEmpty());
        }
    }
}
