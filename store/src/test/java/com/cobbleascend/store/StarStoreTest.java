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

/** Stars (Season Design Bible, "Stars"): the store half. Setting, prying and corrupting stars, each atomic and replayable. */
class StarStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final List<ProgressionStore> opened = new ArrayList<>();
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");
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

    private ProgressionStore stocked() {
        var store = open(Faults.NONE);
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30,
                List.of("ice"), new Random(5)));
        store.grant(UUID.randomUUID(), PLAYER, Map.of(MaterialId.VOIDGLASS, 500L), "test");
        return store;
    }

    @Test void aStarIsSetAndTheProfileRevisionAdvances() {
        var store = stocked();
        long revision = store.profile(pokemon).orElseThrow().revision();
        var outcome = store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_knockout"));
        assertEquals(Kind.PLACE_STAR, outcome.kind());
        assertNull(outcome.wallet());
        assertEquals(Star.plain("on_knockout"), store.stars(pokemon).get(StarSocket.WHEN));
        assertEquals(revision + 1, store.profile(pokemon).orElseThrow().revision());
    }

    @Test void aReplayedPlacementChangesNothingAndAnotherOperationFindsTheSocketFilled() {
        var store = stocked();
        var op = UUID.randomUUID();
        store.placeStar(op, pokemon, 1, Star.plain("on_knockout"));
        long revision = store.profile(pokemon).orElseThrow().revision();
        assertTrue(store.placeStar(op, pokemon, 1, Star.plain("on_knockout")).replayed());
        assertEquals(revision, store.profile(pokemon).orElseThrow().revision());
        var refused = assertThrows(CraftException.class, () -> store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_low_hp")));
        assertEquals(Reason.STAR_SOCKET_FILLED, refused.reason());
        assertEquals(Code.OPERATION_REUSED, assertThrows(StoreException.class,
                () -> store.placeStar(op, pokemon, 1, Star.plain("set_rain"))).code());
        assertEquals(Star.plain("on_knockout"), store.stars(pokemon).get(StarSocket.WHEN));
    }

    @Test void aClosedSocketAndAnUnknownStarAreRefusedWithoutAChange() {
        var store = stocked();
        assertEquals(Reason.STAR_SOCKET_CLOSED, assertThrows(CraftException.class,
                () -> store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("pass_on"))).reason());
        assertEquals(Reason.UNKNOWN_STAR, assertThrows(CraftException.class,
                () -> store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("nope"))).reason());
        assertTrue(store.stars(pokemon).isEmpty());
        assertEquals(Code.UNKNOWN_PROFILE, assertThrows(StoreException.class,
                () -> store.placeStar(UUID.randomUUID(), UUID.randomUUID(), 1, Star.plain("on_knockout"))).code());
    }

    @Test void pryingEmptiesTheSocketAndAnEmptySocketIsRefused() {
        var store = stocked();
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_knockout"));
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("set_rain"));
        var outcome = store.pryStar(UUID.randomUUID(), pokemon, StarSocket.WHEN);
        assertEquals(Kind.PRY_STAR, outcome.kind());
        assertNull(store.stars(pokemon).get(StarSocket.WHEN));
        assertNotNull(store.stars(pokemon).get(StarSocket.THEN), "the other socket keeps its star");
        assertEquals(Reason.STAR_SOCKET_EMPTY, assertThrows(CraftException.class,
                () -> store.pryStar(UUID.randomUUID(), pokemon, StarSocket.WHEN)).reason());
    }

    @Test void aCorruptionIsSeededSoARetryLandsOnTheSameResultAndHappensOnce() {
        var store = stocked();
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("set_rain"));
        var op = UUID.randomUUID();
        var first = store.corruptStar(op, PLAYER, pokemon, 1, StarSocket.THEN);
        assertEquals(Kind.CORRUPT_STAR, first.kind());
        var after = store.stars(pokemon).get(StarSocket.THEN);
        assertTrue(after.isCorrupted());
        assertTrue(store.corruptStar(op, PLAYER, pokemon, 1, StarSocket.THEN).replayed());
        assertEquals(after, store.stars(pokemon).get(StarSocket.THEN));
        var again = assertThrows(CraftException.class, () -> store.corruptStar(UUID.randomUUID(), PLAYER, pokemon, 1, StarSocket.THEN));
        assertEquals(after.isDestroyed() ? Reason.STAR_DESTROYED : Reason.STAR_ALREADY_CORRUPTED, again.reason());
        assertEquals(after, store.stars(pokemon).get(StarSocket.THEN), "a second corruption changes nothing");
    }

    @Test void theCorruptionOutcomeIsTheOneTheRulesDrawForThatSeed() {
        var store = stocked();
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_low_hp"));
        var op = UUID.randomUUID();
        var expected = store.starRules().corrupt(Star.plain("on_low_hp"), ProgressionStore.starRandom(op, pokemon)).star();
        store.corruptStar(op, PLAYER, pokemon, 1, StarSocket.WHEN);
        assertEquals(expected, store.stars(pokemon).get(StarSocket.WHEN));
    }

    @Test void aDestroyedStarStaysAsAHuskThatAnotherStarMayReplace() {
        var store = stocked();
        for (int attempt = 0; attempt < 200; attempt++) {
            var op = UUID.randomUUID();
            if (store.stars(pokemon).get(StarSocket.WHEN) == null)
                store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_knockout"));
            store.corruptStar(op, PLAYER, pokemon, 1, StarSocket.WHEN);
            if (store.stars(pokemon).get(StarSocket.WHEN).isDestroyed()) break;
            store.pryStar(UUID.randomUUID(), pokemon, StarSocket.WHEN);
        }
        assertTrue(store.stars(pokemon).get(StarSocket.WHEN).isDestroyed(), "a destroyed outcome came up");
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_low_hp"));
        assertEquals(Star.plain("on_low_hp"), store.stars(pokemon).get(StarSocket.WHEN));
    }

    @Test void aCrashMidChangeLeavesTheStarsUntouchedAndTheOperationRetryable() {
        var crash = new ProgressionStoreTest.CrashAt();
        var store = open(crash);
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30,
                List.of("ice"), new Random(5)));
        var op = UUID.randomUUID();
        for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
            crash.armed = point;
            assertThrows(ProgressionStoreTest.SimulatedCrash.class, () -> store.placeStar(op, pokemon, 1, Star.plain("on_knockout")));
            assertTrue(store.stars(pokemon).isEmpty(), "no star after a crash at " + point);
            assertFalse(store.hasOperation(op));
        }
        store.close();
        var reopened = open(Faults.NONE);
        assertFalse(reopened.placeStar(op, pokemon, 1, Star.plain("on_knockout")).replayed());
        assertEquals(Star.plain("on_knockout"), reopened.stars(pokemon).get(StarSocket.WHEN));
    }

    @Test void starsSurviveARestartAndAreListedForTheBattlePayload() {
        var store = stocked();
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("on_knockout"));
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("set_rain"));
        store.corruptStar(UUID.randomUUID(), PLAYER, pokemon, 1, StarSocket.THEN);
        var layout = store.stars(pokemon);
        store.close();
        var reopened = open(Faults.NONE);
        assertEquals(layout, reopened.stars(pokemon));
        assertEquals(Map.of(pokemon, layout), reopened.starredPokemon());
        assertTrue(reopened.stars(UUID.randomUUID()).isEmpty());
    }

    @Test void aCorruptionCostsOneVoidglassAndTooFewRefusesAndCostsNothing() {
        var store = stocked();
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("set_rain"));
        long before = store.wallet(PLAYER).balance(MaterialId.VOIDGLASS);
        var outcome = store.corruptStar(UUID.randomUUID(), PLAYER, pokemon, 1, StarSocket.THEN);
        assertEquals(before - 1, store.wallet(PLAYER).balance(MaterialId.VOIDGLASS));
        assertEquals(before - 1, outcome.wallet().balance(MaterialId.VOIDGLASS));

        var broke = UUID.randomUUID();
        var star = store.stars(pokemon).get(StarSocket.THEN);
        store.pryStar(UUID.randomUUID(), pokemon, StarSocket.THEN);
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("heal_small"));
        var refused = assertThrows(CraftException.class, () -> store.corruptStar(UUID.randomUUID(), broke, pokemon, 1, StarSocket.THEN));
        assertEquals(Reason.INSUFFICIENT_FUNDS, refused.reason());
        assertEquals(Star.plain("heal_small"), store.stars(pokemon).get(StarSocket.THEN), "no Voidglass, no corruption");
        assertNotNull(star);
    }

    @Test void aStarItemIsMintedOnceAndSetsItsStarOnce() {
        var store = stocked();
        var mintOp = UUID.randomUUID();
        store.mintStarItem(mintOp, "on_knockout");
        var item = ProgressionStore.starItemId(mintOp);
        assertEquals(Optional.of("on_knockout"), store.unusedStarItem(item));
        assertTrue(store.mintStarItem(mintOp, "on_knockout").replayed(), "a replayed mint makes no second row");

        store.placeStarItem(UUID.randomUUID(), PLAYER, item, pokemon, 1);
        assertEquals(Star.plain("on_knockout"), store.stars(pokemon).get(StarSocket.WHEN));
        assertTrue(store.unusedStarItem(item).isEmpty(), "the row is used");

        store.pryStar(UUID.randomUUID(), pokemon, StarSocket.WHEN);
        var copy = assertThrows(CraftException.class, () -> store.placeStarItem(UUID.randomUUID(), PLAYER, item, pokemon, 1));
        assertEquals(Reason.STAR_ITEM_SPENT, copy.reason(), "a copy of a used item does nothing");
        assertTrue(store.stars(pokemon).isEmpty());
        var forged = assertThrows(CraftException.class, () -> store.placeStarItem(UUID.randomUUID(), PLAYER, UUID.randomUUID(), pokemon, 1));
        assertEquals(Reason.STAR_ITEM_SPENT, forged.reason());
    }

    @Test void aRefusedPlacementLeavesTheItemUsable() {
        var store = stocked();
        var mintOp = UUID.randomUUID();
        store.mintStarItem(mintOp, "set_rain");
        var item = ProgressionStore.starItemId(mintOp);
        store.placeStar(UUID.randomUUID(), pokemon, 1, Star.plain("set_rain"));
        var refused = assertThrows(CraftException.class, () -> store.placeStarItem(UUID.randomUUID(), PLAYER, item, pokemon, 1));
        assertEquals(Reason.STAR_SOCKET_FILLED, refused.reason());
        assertEquals(Optional.of("set_rain"), store.unusedStarItem(item), "the item is still good");
        assertThrows(CraftException.class, () -> store.mintStarItem(UUID.randomUUID(), "nope"));
    }

    // ---- crafting ----

    /** Cores as they reach the crafting grid: granted, then withdrawn as one voucher batch. */
    private UUID voucher(ProgressionStore store, MaterialId material, long amount) {
        store.grant(UUID.randomUUID(), PLAYER, Map.of(material, amount * 2), "test");
        var op = UUID.randomUUID();
        store.mintVoucher(op, PLAYER, material, amount, store.wallet(PLAYER).revision());
        return store.undeliveredVouchers(PLAYER).stream().filter(v -> v.material() == material && v.outstanding() == amount)
                .reduce((first, last) -> last).map(v -> { store.markVoucherDelivered(v.batchId()); return v.batchId(); }).orElseThrow();
    }

    private long outstanding(ProgressionStore store, UUID batch) { return store.voucher(batch).orElseThrow().outstanding(); }

    @Test void craftingAStarTakesTheCoresFromTheVouchersAndLeavesTheWalletAlone() {
        var store = stocked();
        var batch = voucher(store, MaterialId.STAR_CORE, 6);
        long inWallet = store.wallet(PLAYER).balance(MaterialId.STAR_CORE);
        var op = UUID.randomUUID();
        assertEquals(Kind.CRAFT_STAR, store.craftStarItem(op, PLAYER, "Carson", "on_knockout", Map.of(batch, 4L)).kind());
        assertEquals(2L, outstanding(store, batch));
        assertEquals(inWallet, store.wallet(PLAYER).balance(MaterialId.STAR_CORE));
        assertEquals(Optional.of("on_knockout"), store.unusedStarItem(ProgressionStore.starItemId(op)));
    }

    @Test void coresFromTwoBatchesMakeOneStarAndAReplayTakesThemOnce() {
        var store = stocked();
        var first = voucher(store, MaterialId.STAR_CORE, 3);
        var second = voucher(store, MaterialId.STAR_CORE, 5);
        var op = UUID.randomUUID();
        store.craftStarItem(op, PLAYER, "Carson", "on_knockout", Map.of(first, 3L, second, 1L));
        assertTrue(store.craftStarItem(op, PLAYER, "Carson", "on_knockout", Map.of(first, 3L, second, 1L)).replayed());
        assertEquals(0L, outstanding(store, first));
        assertEquals(4L, outstanding(store, second));
    }

    /** Batches are taken in id order, so the refusal is put on the later one: the earlier has already been debited inside the transaction. */
    @Test void aCraftRefusedOnItsSecondBatchGivesTheFirstOneBack() {
        var store = stocked();
        var one = voucher(store, MaterialId.STAR_CORE, 2);
        var two = voucher(store, MaterialId.STAR_CORE, 2);
        var taken = one.compareTo(two) < 0 ? one : two;
        var refused = taken.equals(one) ? two : one;
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(taken, 1L, refused, 3L))).reason());
        assertEquals(2L, outstanding(store, taken), "a refused craft costs nothing");
        assertEquals(2L, outstanding(store, refused));
    }

    @Test void duplicatedForeignOrShortVouchersCraftNothingAndCostNothing() {
        var store = stocked();
        var good = voucher(store, MaterialId.STAR_CORE, 2);
        var dust = voucher(store, MaterialId.RESONANCE_DUST, 9);
        var op = UUID.randomUUID();
        // a duplicated stack claims more than the batch holds, after a good batch in the same craft
        var more = voucher(store, MaterialId.STAR_CORE, 3);
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.craftStarItem(op, PLAYER, "Carson", "on_knockout", Map.of(good, 3L, more, 1L))).reason());
        // a cheap voucher whose item was forged to look like a core
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(dust, 4L))).reason());
        assertEquals(Code.UNKNOWN_VOUCHER, assertThrows(StoreException.class,
                () -> store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(UUID.randomUUID(), 4L))).code());
        assertEquals(Reason.INVALID_AMOUNT, assertThrows(CraftException.class,
                () -> store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(more, 3L))).reason());
        assertEquals(2L, outstanding(store, good));
        assertEquals(3L, outstanding(store, more));
        assertEquals(9L, outstanding(store, dust));
        assertEquals(Optional.empty(), store.unusedStarItem(ProgressionStore.starItemId(op)));
    }

    private static final UUID OTHER = UUID.fromString("0b0b0b0b-1111-4222-8333-444455556666");

    @Test void craftingPutsTheStarInTheCraftersBookAndOnlyTheFirstCrafterIsFirst() {
        var store = stocked();
        var cores = voucher(store, MaterialId.STAR_CORE, 8);
        assertEquals(Set.of(), store.starBook(PLAYER));
        store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(cores, 4L));
        store.craftStarItem(UUID.randomUUID(), OTHER, "Robin", "on_knockout", Map.of(cores, 4L));     // vouchers are bearer items
        assertEquals(Set.of("on_knockout"), store.starBook(PLAYER));
        assertEquals(Set.of("on_knockout"), store.starBook(OTHER));
        assertEquals(new ProgressionStore.FirstFound(PLAYER, "Carson"), store.starFirsts().get("on_knockout"));
        store.close();
        var reopened = open(Faults.NONE);
        assertEquals(Set.of("on_knockout"), reopened.starBook(PLAYER));
        assertEquals("Carson", reopened.starFirsts().get("on_knockout").playerName());
    }

    @Test void settingAStarFillsTheBookButNobodyIsFirstUntilOneIsCrafted() {
        var store = stocked();
        var mint = UUID.randomUUID();
        store.mintStarItem(mint, "on_knockout");
        store.placeStarItem(UUID.randomUUID(), PLAYER, ProgressionStore.starItemId(mint), pokemon, 1);
        assertEquals(Set.of("on_knockout"), store.starBook(PLAYER));
        assertEquals(Map.of(), store.starFirsts());
    }

    @Test void aRefusedCraftOrPlacementFindsNothing() {
        var store = stocked();
        var cores = voucher(store, MaterialId.STAR_CORE, 2);
        assertThrows(CraftException.class, () -> store.craftStarItem(UUID.randomUUID(), PLAYER, "Carson", "on_knockout", Map.of(cores, 4L)));
        var mint = UUID.randomUUID();
        store.mintStarItem(mint, "echo");     // a Twist star: its socket is closed at rank 1
        assertThrows(CraftException.class, () -> store.placeStarItem(UUID.randomUUID(), PLAYER, ProgressionStore.starItemId(mint), pokemon, 1));
        assertEquals(Set.of(), store.starBook(PLAYER));
        assertEquals(Map.of(), store.starFirsts());
    }
}
