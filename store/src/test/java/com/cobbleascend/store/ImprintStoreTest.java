package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import com.cobbleascend.store.StoreException.Code;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Imprints (docs/IMPRINTS-DESIGN.md): the store half. The free grant on prestige and the paid, seeded, atomic reroll. */
class ImprintStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final ImprintRules imprintRules = ImprintRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final UUID player = UUID.randomUUID();
    private final UUID pokemon = UUID.randomUUID();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private Path file() { return dir.resolve("world").resolve("progression.db"); }

    private ProgressionStore open(Faults faults) {
        var store = ProgressionStore.open(file(), rules, AUTH, ProgressionStore.Options.defaults().withRandom(new Random(1)).withFaults(faults));
        opened.add(store);
        return store;
    }

    /** A store with one profiled Pokemon and {@code shards} Imprint Shards in the player's wallet. */
    private ProgressionStore stocked(long shards) {
        var store = open(Faults.NONE);
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30,
                List.of("ice"), new Random(5)));
        if (shards > 0) store.grant(UUID.randomUUID(), player, Map.of(MaterialId.IMPRINT_SHARD, shards), "test");
        return store;
    }

    private long shards(ProgressionStore store) { return store.wallet(player).balance(MaterialId.IMPRINT_SHARD); }

    // ---- the currency ------------------------------------------------------------------------------------------

    @Test void imprintShardsAreAnOrdinaryWalletMaterial() {
        var store = stocked(7);
        assertEquals(7, shards(store));
        assertEquals("imprint_shard", MaterialId.IMPRINT_SHARD.id());
        assertEquals(MaterialId.IMPRINT_SHARD, MaterialId.fromId("imprint_shard"));
    }

    // ---- the free grant on prestige ----------------------------------------------------------------------------

    @Test void aFirstPrestigeGrantsAFreeImprintAndRefreshesTheProfile() {
        var store = stocked(0);
        long revision = store.profile(pokemon).orElseThrow().revision();
        var outcome = store.grantImprint(UUID.randomUUID(), pokemon, 1);
        assertEquals(Kind.GRANT_IMPRINT, outcome.kind());
        assertNull(outcome.wallet(), "a grant touches no wallet");
        assertTrue(outcome.cost().isEmpty());
        var held = store.imprints(pokemon);
        assertEquals(1, held.size());
        assertEquals("imprint:0", held.get(0).slotId());
        assertEquals(1, held.get(0).tier(), "rank 1 rolls at tier 1");
        imprintRules.validate(1, held);
        assertEquals(revision + 1, store.profile(pokemon).orElseThrow().revision(), "the profile revision advances so caches refresh");
    }

    @Test void aReplayedGrantChangesNothingAndAnotherOperationForTheSamePrestigeIsRefused() {
        var store = stocked(0);
        var op = UUID.randomUUID();
        var first = store.grantImprint(op, pokemon, 1);
        var heldAfter = store.imprints(pokemon);
        long revision = store.profile(pokemon).orElseThrow().revision();
        var again = store.grantImprint(op, pokemon, 1);
        assertTrue(again.replayed());
        assertEquals(first.profile(), again.profile());
        assertEquals(heldAfter, store.imprints(pokemon));
        assertEquals(revision, store.profile(pokemon).orElseThrow().revision());
        // a different operation for the same rank finds the slot filled
        var refused = assertThrows(CraftException.class, () -> store.grantImprint(UUID.randomUUID(), pokemon, 1));
        assertEquals(Reason.NOTHING_TO_GRANT, refused.reason());
        assertEquals(heldAfter, store.imprints(pokemon));
        assertEquals(Code.OPERATION_REUSED, assertThrows(StoreException.class, () -> store.grantImprint(op, pokemon, 3)).code());
    }

    @Test void ranksThatUnlockNothingGrantNothing() {
        var store = stocked(0);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        for (int rank : new int[] {0, 2, 4, 5}) {
            var refused = assertThrows(CraftException.class, () -> store.grantImprint(UUID.randomUUID(), pokemon, rank), "rank " + rank);
            assertEquals(Reason.NOTHING_TO_GRANT, refused.reason());
        }
        assertEquals(1, store.imprints(pokemon).size());
    }

    @Test void aPokemonWithoutAProfileCannotBeGrantedOrRerolled() {
        var store = stocked(100);
        var stranger = UUID.randomUUID();
        assertEquals(Code.UNKNOWN_PROFILE, assertThrows(StoreException.class, () -> store.grantImprint(UUID.randomUUID(), stranger, 1)).code());
        assertEquals(Code.UNKNOWN_PROFILE, assertThrows(StoreException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, stranger, 1, null, CraftRequest.ANY_REVISION)).code());
        assertEquals(100, shards(store));
    }

    // ---- the paid reroll ---------------------------------------------------------------------------------------

    @Test void aRerollCostsTwoShardsPerTierOfTheCeilingAndKeepsTheSetValid() {
        var store = stocked(100);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        store.grantImprint(UUID.randomUUID(), pokemon, 3);
        long revision = store.profile(pokemon).orElseThrow().revision();
        var outcome = store.rerollImprints(UUID.randomUUID(), player, pokemon, 3, null, CraftRequest.ANY_REVISION);
        assertEquals(Kind.REROLL_IMPRINTS, outcome.kind());
        assertEquals(Map.of(MaterialId.IMPRINT_SHARD, 4L), outcome.cost(), "tier ceiling 2 at rank 3: 2 x 2");
        assertEquals(96, shards(store));
        var held = store.imprints(pokemon);
        assertEquals(2, held.size());
        imprintRules.validate(3, held);
        assertEquals(revision + 1, store.profile(pokemon).orElseThrow().revision());
    }

    @Test void lockingOneKeepsItExactlyAndDoublesTheCost() {
        var store = stocked(100);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        store.grantImprint(UUID.randomUUID(), pokemon, 3);
        var locked = store.imprints(pokemon).get(0);
        var outcome = store.rerollImprints(UUID.randomUUID(), player, pokemon, 3, "imprint:0", CraftRequest.ANY_REVISION);
        assertEquals(Map.of(MaterialId.IMPRINT_SHARD, 8L), outcome.cost());
        assertEquals(92, shards(store));
        assertEquals(locked, store.imprints(pokemon).get(0));
    }

    @Test void theSameOperationAlwaysDrawsTheSameResultAndAReplayChargesOnce() {
        var store = stocked(100);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        var op = UUID.randomUUID();
        long walletRevision = store.wallet(player).revision();
        var first = store.rerollImprints(op, player, pokemon, 1, null, walletRevision);
        var after = store.imprints(pokemon);
        var again = store.rerollImprints(op, player, pokemon, 1, null, walletRevision);
        assertTrue(again.replayed());
        assertEquals(first.profile(), again.profile());
        assertEquals(98, shards(store), "charged once");
        assertEquals(after, store.imprints(pokemon));
        assertEquals(Code.OPERATION_REUSED, assertThrows(StoreException.class,
                () -> store.rerollImprints(op, player, pokemon, 1, null, CraftRequest.ANY_REVISION)).code());
    }

    @Test void aRefusedRerollCostsNothingAndChangesNothing() {
        var store = stocked(1); // a rank-1 reroll costs 2
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        var held = store.imprints(pokemon);
        long revision = store.profile(pokemon).orElseThrow().revision();
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, pokemon, 1, null, CraftRequest.ANY_REVISION)).reason());
        assertEquals(Reason.NOTHING_TO_LOCK, assertThrows(CraftException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, pokemon, 1, "imprint:0", CraftRequest.ANY_REVISION)).reason());
        assertEquals(Reason.NO_IMPRINT_SLOT, assertThrows(CraftException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, pokemon, 0, null, CraftRequest.ANY_REVISION)).reason());
        assertEquals(1, shards(store));
        assertEquals(held, store.imprints(pokemon));
        assertEquals(revision, store.profile(pokemon).orElseThrow().revision());
    }

    @Test void aPokemonWithNoImprintsCannotBeRerolled() {
        var store = stocked(100);
        assertEquals(Reason.NO_IMPRINT_SLOT, assertThrows(CraftException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, pokemon, 5, null, CraftRequest.ANY_REVISION)).reason());
        assertEquals(100, shards(store));
    }

    @Test void aStaleWalletIsRefusedBeforeAnythingIsSpent() {
        var store = stocked(100);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        long seen = store.wallet(player).revision();
        store.grant(UUID.randomUUID(), player, Map.of(MaterialId.IMPRINT_SHARD, 1L), "another change");
        assertEquals(Code.STALE_WALLET, assertThrows(StoreException.class,
                () -> store.rerollImprints(UUID.randomUUID(), player, pokemon, 1, null, seen)).code());
        assertEquals(101, shards(store));
    }

    // ---- durability --------------------------------------------------------------------------------------------

    @Test void aCrashBeforeCommitLosesNeitherShardsNorImprintsAndTheRetrySucceeds() {
        var crash = new ProgressionStoreTest.CrashAt();
        var store = open(crash);
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30,
                List.of("ice"), new Random(5)));
        store.grant(UUID.randomUUID(), player, Map.of(MaterialId.IMPRINT_SHARD, 10L), "test");
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        var held = store.imprints(pokemon);

        var op = UUID.randomUUID();
        for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
            crash.armed = point;
            assertThrows(ProgressionStoreTest.SimulatedCrash.class,
                    () -> store.rerollImprints(op, player, pokemon, 1, null, CraftRequest.ANY_REVISION));
            assertEquals(10, shards(store), "nothing charged after a crash at " + point);
            assertEquals(held, store.imprints(pokemon), "the Imprints are untouched after a crash at " + point);
            assertFalse(store.hasOperation(op));
        }
        store.close();

        var reopened = open(Faults.NONE);
        assertEquals(10, reopened.wallet(player).balance(MaterialId.IMPRINT_SHARD));
        assertEquals(held, reopened.imprints(pokemon));
        var done = reopened.rerollImprints(op, player, pokemon, 1, null, CraftRequest.ANY_REVISION);
        assertFalse(done.replayed());
        assertEquals(8, reopened.wallet(player).balance(MaterialId.IMPRINT_SHARD));
    }

    @Test void imprintsSurviveARestartAndAreListedForTheBattlePayload() {
        var store = stocked(0);
        store.grantImprint(UUID.randomUUID(), pokemon, 1);
        var held = store.imprints(pokemon);
        store.close();
        var reopened = open(Faults.NONE);
        assertEquals(held, reopened.imprints(pokemon));
        assertEquals(Map.of(pokemon, held), reopened.imprintedPokemon());
        assertTrue(reopened.imprints(UUID.randomUUID()).isEmpty());
    }
}
