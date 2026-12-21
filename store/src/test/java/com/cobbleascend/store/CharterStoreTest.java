package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import com.cobbleascend.store.StoreException.Code;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Route Charters: the saved record. The row is the Charter, every change is paid, atomic and replayable. */
class CharterStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final List<ProgressionStore> opened = new ArrayList<>();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open(Faults faults) {
        var store = ProgressionStore.open(dir.resolve("world").resolve("progression.db"), rules, AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withFaults(faults));
        opened.add(store);
        return store;
    }

    /** A voucher batch of {@code units} of a material, as a player holds it. */
    private UUID batch(ProgressionStore store, MaterialId material, long units) {
        store.grant(UUID.randomUUID(), PLAYER, Map.of(material, units + CurrencyItems.withdrawalFee(units)), "test");
        var op = UUID.randomUUID();
        store.mintVoucher(op, PLAYER, material, units, CraftRequest.ANY_REVISION);
        return ProgressionStore.voucherBatchId(op);
    }

    private UUID mint(ProgressionStore store, String type, int tier) {
        var op = UUID.randomUUID();
        store.mintCharter(op, type, tier);
        return ProgressionStore.charterId(op);
    }

    private static long outstanding(ProgressionStore store, UUID batch) {
        return store.voucher(batch).orElseThrow().outstanding();
    }

    private static Reason reasonOf(Runnable action) {
        return assertThrows(CraftException.class, action::run).reason();
    }

    @Test void aNewCharterIsOneHeldRowThatSurvivesARestart() {
        var store = open(Faults.NONE);
        var op = UUID.randomUUID();
        assertEquals(Kind.MINT_CHARTER, store.mintCharter(op, "water", 2).kind());
        var record = store.charter(ProgressionStore.charterId(op)).orElseThrow();
        assertEquals("water", record.charter().type());
        assertEquals(2, record.charter().tier());
        assertEquals(1, record.revision());
        assertTrue(record.held());
        assertTrue(store.mintCharter(op, "water", 2).replayed());
        assertEquals(record, store.charter(record.id()).orElseThrow());
        assertEquals(Code.OPERATION_REUSED, assertThrows(StoreException.class, () -> store.mintCharter(op, "fire", 2)).code());
        store.close();
        assertEquals(record, open(Faults.NONE).charter(record.id()).orElseThrow());
    }

    @Test void aRerollBurnsItsInkAndChangesTheRowOnce() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 3);
        var ink = batch(store, MaterialId.SURVEYORS_INK, 5);
        var op = UUID.randomUUID();
        var outcome = store.rerollCharter(op, PLAYER, id, 1, null, Map.of(ink, 1L));
        assertEquals(Kind.REROLL_CHARTER, outcome.kind());
        assertEquals(Map.of(MaterialId.SURVEYORS_INK, 1L), outcome.cost());
        var after = store.charter(id).orElseThrow();
        assertEquals(2, after.revision());
        assertEquals(4, outstanding(store, ink));
        assertTrue(store.rerollCharter(op, PLAYER, id, 1, null, Map.of(ink, 1L)).replayed());
        assertEquals(after, store.charter(id).orElseThrow());
        assertEquals(4, outstanding(store, ink), "a replay pays nothing");
    }

    @Test void readingARumorTakesOneInkOnceAndLeavesTheCharterAsItWas() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 2);
        var before = store.charter(id).orElseThrow();
        var ink = batch(store, MaterialId.SURVEYORS_INK, 3);
        var op = UUID.randomUUID();
        assertEquals(Kind.SURVEY_CHARTER, store.surveyCharter(op, PLAYER, id, 1, 2, Map.of(ink, 1L)).kind());
        assertTrue(store.surveyCharter(op, PLAYER, id, 1, 2, Map.of(ink, 1L)).replayed());
        assertEquals(1, store.charterSurveys(id));
        assertEquals(2, outstanding(store, ink));
        assertEquals(before.charter(), store.charter(id).orElseThrow().charter());
        // a second request from the same screen names the old revision
        assertEquals(CraftException.Reason.CHARTER_CHANGED, assertThrows(CraftException.class,
                () -> store.surveyCharter(UUID.randomUUID(), PLAYER, id, 1, 1, Map.of(ink, 1L))).reason());
        // nothing left to read takes nothing, and a reroll of the modifiers forgets nothing that was read
        assertEquals(CraftException.Reason.CHARTER_SURVEYED, assertThrows(CraftException.class,
                () -> store.surveyCharter(UUID.randomUUID(), PLAYER, id, 2, 0, Map.of(ink, 1L))).reason());
        assertEquals(2, outstanding(store, ink));
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 2, null, Map.of(ink, 1L));
        assertEquals(1, store.charterSurveys(id));
    }

    @Test void aLockedRerollCostsTwoAndKeepsThatModifier() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 2);
        var kept = store.charter(id).orElseThrow().charter().modifiers().get(1);
        var ink = batch(store, MaterialId.SURVEYORS_INK, 2);
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, 1, Map.of(ink, 2L));
        assertEquals(kept, store.charter(id).orElseThrow().charter().modifiers().get(1));
        assertEquals(0, outstanding(store, ink));
    }

    @Test void theWrongPaymentIsRefusedAndNothingChanges() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        var before = store.charter(id).orElseThrow();
        var ink = batch(store, MaterialId.SURVEYORS_INK, 3);
        var seal = batch(store, MaterialId.CARTOGRAPHERS_SEAL, 1);
        assertEquals(Reason.INVALID_AMOUNT, reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(ink, 2L))));
        assertEquals(Reason.INSUFFICIENT_FUNDS, reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(seal, 1L))));
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(ink, 1L));
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 2, null, Map.of(ink, 1L));
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 3, null, Map.of(ink, 1L));
        var spent = store.charter(id).orElseThrow();
        assertEquals(Reason.INSUFFICIENT_FUNDS, reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, id, 4, null, Map.of(ink, 1L))),
                "a copy of a spent stack buys nothing");
        assertEquals(spent, store.charter(id).orElseThrow());
        assertEquals(1, outstanding(store, seal));
        assertEquals(before.id(), spent.id());
    }

    @Test void aStaleOrForgedCharterIsRefusedAndTheInkKept() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        var ink = batch(store, MaterialId.SURVEYORS_INK, 3);
        store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(ink, 1L));
        assertEquals(Reason.CHARTER_CHANGED, reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(ink, 1L))));
        assertEquals(Reason.CHARTER_UNKNOWN,
                reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, UUID.randomUUID(), 1, null, Map.of(ink, 1L))));
        assertEquals(2, outstanding(store, ink));
    }

    @Test void anUpgradeTakesASealAndAddsOneModifier() {
        var store = open(Faults.NONE);
        var id = mint(store, "ice", 1);
        var held = store.charter(id).orElseThrow().charter().modifiers();
        var seal = batch(store, MaterialId.CARTOGRAPHERS_SEAL, 1);
        assertEquals(Kind.UPGRADE_CHARTER, store.upgradeCharter(UUID.randomUUID(), PLAYER, id, 1, Map.of(seal, 1L)).kind());
        var after = store.charter(id).orElseThrow();
        assertEquals(2, after.charter().tier());
        assertEquals(held, after.charter().modifiers().subList(0, 2));
        assertEquals(0, outstanding(store, seal));
    }

    @Test void aCorruptionIsRecordedAndEndsAllChanges() {
        var store = open(Faults.NONE);
        var ink = batch(store, MaterialId.BLACK_INK, 60);
        var surveyor = batch(store, MaterialId.SURVEYORS_INK, 1);
        var seen = EnumSet.noneOf(CharterCorruption.class);
        for (int i = 0; i < 60; i++) {
            var id = mint(store, "dark", 3);
            var op = UUID.randomUUID();
            store.corruptCharter(op, PLAYER, id, 1, Map.of(ink, 1L));
            var after = store.charter(id).orElseThrow();
            var outcome = after.charter().corruption();
            seen.add(outcome);
            assertEquals(outcome != CharterCorruption.DESTROYED, after.held());
            assertTrue(store.corruptCharter(op, PLAYER, id, 1, Map.of(ink, 1L)).replayed());
            assertEquals(after, store.charter(id).orElseThrow(), "a retry lands on the same result");
            var expected = outcome == CharterCorruption.DESTROYED ? Reason.CHARTER_DESTROYED : Reason.CHARTER_CORRUPTED;
            assertEquals(expected, reasonOf(() -> store.rerollCharter(UUID.randomUUID(), PLAYER, id, 2, null, Map.of(surveyor, 1L))));
        }
        assertEquals(EnumSet.allOf(CharterCorruption.class), seen, "warped and unique values survive the round trip");
        assertEquals(0, outstanding(store, ink));
        assertEquals(1, outstanding(store, surveyor));
    }

    @Test void aCharterOpensOneRunAndThenDoesNothing() {
        var store = open(Faults.NONE);
        var id = mint(store, "rock", 1);
        var op = UUID.randomUUID();
        assertEquals(Kind.USE_CHARTER, store.useCharter(op, PLAYER, id, 1).kind());
        assertFalse(store.charter(id).orElseThrow().held());
        assertTrue(store.useCharter(op, PLAYER, id, 1).replayed());
        assertEquals(Reason.CHARTER_USED, reasonOf(() -> store.useCharter(UUID.randomUUID(), PLAYER, id, 2)), "a copy of the item");
        var seal = batch(store, MaterialId.CARTOGRAPHERS_SEAL, 1);
        assertEquals(Reason.CHARTER_USED, reasonOf(() -> store.upgradeCharter(UUID.randomUUID(), PLAYER, id, 2, Map.of(seal, 1L))));
    }

    @Test void aCrashBeforeTheCommitKeepsBothTheCharterAndTheInk() {
        var crash = new ProgressionStoreTest.CrashAt();
        var store = open(crash);
        var id = mint(store, "grass", 1);
        var ink = batch(store, MaterialId.SURVEYORS_INK, 1);
        var before = store.charter(id).orElseThrow();
        var op = UUID.randomUUID();
        for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
            crash.armed = point;
            assertThrows(ProgressionStoreTest.SimulatedCrash.class, () -> store.rerollCharter(op, PLAYER, id, 1, null, Map.of(ink, 1L)));
            assertEquals(before, store.charter(id).orElseThrow(), "unchanged after a crash at " + point);
            assertEquals(1, outstanding(store, ink));
        }
    }

    @Test void charterMaterialsStayItemsAndCannotBeDeposited() {
        var store = open(Faults.NONE);
        for (var material : List.of(MaterialId.SURVEYORS_INK, MaterialId.CARTOGRAPHERS_SEAL, MaterialId.BLACK_INK)) {
            var held = batch(store, material, 1);
            assertEquals(Reason.INVALID_AMOUNT, reasonOf(() -> store.redeemVoucher(UUID.randomUUID(), PLAYER, held, 1)));
            assertEquals(1, outstanding(store, held));
        }
    }

    /**
     * A jar from before Charters refuses a wallet naming a material it does not know, so a wallet names a Charter material only while it holds
     * some. Then a server can go back to that jar as long as nobody has a balance of one.
     */
    @Test void aWalletNamesACharterMaterialOnlyWhileItHoldsSome() throws Exception {
        var store = open(Faults.NONE);
        store.grant(UUID.randomUUID(), PLAYER, Map.of(MaterialId.RESONANCE_DUST, 5L), "test");
        assertEquals(List.of(), charterRows());
        batch(store, MaterialId.BLACK_INK, 1);      // granted, then all of it withdrawn as an item (and its fee)
        assertEquals(List.of(), charterRows());
        store.grant(UUID.randomUUID(), PLAYER, Map.of(MaterialId.SURVEYORS_INK, 2L), "test");
        assertEquals(List.of("surveyors_ink=2"), charterRows());
        assertEquals(2, store.wallet(PLAYER).balance(MaterialId.SURVEYORS_INK));
    }

    private List<String> charterRows() throws Exception {
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("world").resolve("progression.db").toAbsolutePath());
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT material_id, amount FROM wallet_balances "
                     + "WHERE material_id IN ('surveyors_ink', 'cartographers_seal', 'black_ink') ORDER BY material_id")) {
            var out = new ArrayList<String>();
            while (rows.next()) out.add(rows.getString(1) + "=" + rows.getLong(2));
            return out;
        }
    }
}
