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

    // ---- the boss: what it drops, and the candy ---------------------------------------------------------------------------------------------------

    private static UUID run(String name) { return UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    @Test void aBeatenBossDropsOneCharterATierUpWaitingToBeHandedOver() {
        var store = open(Faults.NONE);
        var op = run("boss|a");
        assertEquals(Kind.BOSS_SPOILS, store.payBossSpoils(op, PLAYER, 2).kind());
        var record = store.charter(ProgressionStore.charterId(op)).orElseThrow();
        assertTrue(record.held());
        assertEquals(3, record.charter().tier());
        assertEquals(List.of(record.id()), store.atlasReturning(PLAYER).stream().map(ProgressionStore.AtlasPortal::charterId).toList());
        assertTrue(store.atlasPortal(PLAYER).isEmpty(), "it is not a portal standing open");
        assertTrue(store.payBossSpoils(op, PLAYER, 2).replayed(), "a second beating of the same run pays nothing");
        assertEquals(1, store.atlasReturning(PLAYER).size());
        store.atlasReturned(PLAYER, record.id());
        assertTrue(store.payBossSpoils(op, PLAYER, 2).replayed(), "nor after it was handed over");
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
    }

    @Test void aDroppedCharterCanBeSetInAStarLikeAnyOther() {
        var store = open(Faults.NONE);
        var op = run("boss|b");
        store.payBossSpoils(op, PLAYER, 1);
        var id = ProgressionStore.charterId(op);
        store.atlasReturned(PLAYER, id);
        var star = store.atlasRules().stars().stream().filter(s -> { try { store.atlasRules().check(s.id(), 1, Set.of()); return true; } catch (CraftException no) { return false; } }).findFirst().orElseThrow();
        assertEquals(Kind.OPEN_ATLAS, store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, star.id()).kind());
    }

    @Test void aboutOneBossInThreeDropsACandyAndEveryTypeOfCharterComesUp() {
        var store = open(Faults.NONE);
        int candies = 0, bosses = 1500;
        var types = new HashSet<String>();
        for (int i = 0; i < bosses; i++) {
            var op = run("boss|many|" + i);
            candies += store.payBossSpoils(op, PLAYER, 1).cost().getOrDefault(MaterialId.COSMIC_CANDY, 0L);
            types.add(store.charter(ProgressionStore.charterId(op)).orElseThrow().charter().type());
        }
        assertTrue(candies > bosses * 0.28 && candies < bosses * 0.38, candies + " candies from " + bosses);
        assertEquals(18, types.size());
        assertEquals(candies, store.undeliveredVouchers(PLAYER).stream().filter(v -> v.material() == MaterialId.COSMIC_CANDY).mapToLong(v -> v.outstanding()).sum(),
                "each waits to be handed over");
        assertEquals(0, store.wallet(PLAYER).balance(MaterialId.COSMIC_CANDY), "and none is in the wallet");
    }

    @Test void aCrashWhilePayingLeavesNothingAndTheNextTryPaysInFull() {
        var op = run("boss|crash");
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        assertThrows(RuntimeException.class, () -> crashing.payBossSpoils(op, PLAYER, 3));
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(store.charter(ProgressionStore.charterId(op)).isEmpty());
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
        assertFalse(store.payBossSpoils(op, PLAYER, 3).replayed());
        assertEquals(1, store.atlasReturning(PLAYER).size());
    }

    @Test void theTopTiersBossDropsTheTopTier() {
        var store = open(Faults.NONE);
        for (int tier = 1; tier <= 3; tier++) {
            store.payBossSpoils(run("boss|tier|" + tier), PLAYER, tier);
            assertEquals(Math.min(3, tier + 1), store.charter(ProgressionStore.charterId(run("boss|tier|" + tier))).orElseThrow().charter().tier());
        }
    }

    // ---- a finished map: a Charter of its own tier, every time ----------------------------------------------------------------------------------------

    @Test void aFinishedMapPaysOneCharterOfItsOwnTierBesideTheBosss() {
        var store = open(Faults.NONE);
        for (int tier = 1; tier <= 3; tier++) {
            var op = run("map|" + tier);
            assertEquals(Kind.MAP_CHARTER, store.payMapCharter(op, PLAYER, tier).kind());
            var record = store.charter(ProgressionStore.charterId(op)).orElseThrow();
            assertTrue(record.held());
            assertEquals(tier, record.charter().tier());
            store.atlasReturned(PLAYER, record.id());
            assertTrue(store.payMapCharter(op, PLAYER, tier).replayed(), "finishing the same map again pays nothing");
            assertTrue(store.atlasReturning(PLAYER).isEmpty());
        }
        store.payMapCharter(run("map|both"), PLAYER, 1);
        store.payBossSpoils(run("boss|both"), PLAYER, 1);
        assertEquals(List.of(1, 2), store.atlasReturning(PLAYER).stream().map(p -> store.charter(p.charterId()).orElseThrow().charter().tier()).sorted().toList());
    }

    @Test void aCrashWhileAMapPaysLeavesNothingAndTheNextTryPaysIt() {
        var op = run("map|crash");
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        assertThrows(RuntimeException.class, () -> crashing.payMapCharter(op, PLAYER, 2));
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
        assertFalse(store.payMapCharter(op, PLAYER, 2).replayed());
        assertEquals(1, store.atlasReturning(PLAYER).size());
    }

    // ---- the first Charter: once ever, from a player's first celestial boss ------------------------------------------------------------------------

    @Test void theFirstCharterIsPaidOnceEverAndWaitsToBeHandedOver() {
        var store = open(Faults.NONE);
        assertFalse(store.payFirstCharter(PLAYER).replayed());
        for (int boss = 0; boss < 3; boss++) assertTrue(store.payFirstCharter(PLAYER).replayed(), "later bosses leave none");
        var waiting = store.atlasReturning(PLAYER);
        assertEquals(1, waiting.size());
        var record = store.charter(waiting.get(0).charterId()).orElseThrow();
        assertTrue(record.held());
        assertEquals(1, record.charter().tier());
        store.atlasReturned(PLAYER, record.id());
        store.payFirstCharter(PLAYER);
        assertTrue(store.atlasReturning(PLAYER).isEmpty(), "handed over once");
        assertFalse(store.payFirstCharter(UUID.randomUUID()).replayed(), "everyone gets their own");
    }

    @Test void aCrashWhileTheFirstCharterIsPaidLeavesNothingAndTheNextBossPaysIt() {
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        assertThrows(RuntimeException.class, () -> crashing.payFirstCharter(PLAYER));
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
        assertFalse(store.payFirstCharter(PLAYER).replayed());
        assertEquals(1, store.atlasReturning(PLAYER).size());
    }

    // ---- any celestial boss: a Charter now and then --------------------------------------------------------------------------------------------------

    @Test void aboutOneCelestialBossInFourDropsATierOneCharterAndARetryNeverRollsAgain() {
        var store = open(Faults.NONE);
        int fell = 0, bosses = 2000;
        for (int i = 0; i < bosses; i++) {
            var op = run("celestial|" + i);
            var paid = store.payCelestialCharter(op, PLAYER, CharterRules.CELESTIAL_CHARTER_PERCENT);
            var again = store.payCelestialCharter(op, PLAYER, CharterRules.CELESTIAL_CHARTER_PERCENT);
            assertEquals(paid.isPresent(), again.isPresent(), "a retry has the same answer");
            if (paid.isEmpty()) { assertTrue(store.charter(ProgressionStore.charterId(op)).isEmpty()); continue; }
            fell++;
            assertEquals(Kind.CELESTIAL_CHARTER, paid.get().kind());
            assertTrue(again.get().replayed());
            assertEquals(1, store.charter(ProgressionStore.charterId(op)).orElseThrow().charter().tier());
        }
        assertTrue(fell > bosses * 0.21 && fell < bosses * 0.29, fell + " Charters from " + bosses);
        assertEquals(fell, store.atlasReturning(PLAYER).size(), "each waits to be handed over, once");
    }

    @Test void aCrashWhileACelestialCharterIsPaidLeavesNothingAndTheRetryPaysIt() {
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        UUID op = null;
        for (int i = 0; op == null; i++) {
            var next = run("celestial|crash|" + i);
            try { crashing.payCelestialCharter(next, PLAYER, CharterRules.CELESTIAL_CHARTER_PERCENT); } catch (RuntimeException crash) { op = next; }
        }
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
        assertFalse(store.payCelestialCharter(op, PLAYER, CharterRules.CELESTIAL_CHARTER_PERCENT).orElseThrow().replayed());
        assertEquals(1, store.atlasReturning(PLAYER).size());
    }

    // ---- the inks and the seal: celestial bosses and prestige boxes ----------------------------------------------------------------------------------

    private static Map<MaterialId, Long> waiting(ProgressionStore store, UUID player) {
        var held = new EnumMap<MaterialId, Long>(MaterialId.class);
        for (var voucher : store.undeliveredVouchers(player)) held.merge(voucher.material(), voucher.outstanding(), Long::sum);
        return held;
    }

    @Test void aCelestialBossPaysItsMaterialsOnceAsItemsWaitingToBeHandedOver() {
        var store = open(Faults.NONE);
        for (var size : MeteorRewards.Size.values()) {
            var player = UUID.randomUUID();
            var op = run("materials|" + size);
            var paid = store.payCelestialMaterials(op, player, size);
            assertEquals(Kind.CELESTIAL_MATERIALS, paid.kind());
            assertTrue(store.payCelestialMaterials(op, player, size).replayed());
            assertEquals(paid.cost(), waiting(store, player), "each once, as items");
            for (var material : CharterRules.MATERIALS) assertEquals(0, store.wallet(player).balance(material), "and none in the wallet");
        }
    }

    // ---- the chests of the Nether and End places ---------------------------------------------------------------------------------------------------

    @Test void aVaultHoldsItsMaterialsAndOneInTwentyATierOneCharterOfThePlacesTypesAndNeverTwice() {
        var store = open(Faults.NONE);
        var types = java.util.List.of("electric", "ghost");
        int vaults = 2000, charters = 0;
        for (int i = 0; i < vaults; i++) {
            var op = run("vault|" + i);
            var paid = store.payPlaceChest(op, PLAYER, com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT, types).orElseThrow();
            assertEquals(Kind.PLACE_CHEST, paid.kind());
            assertEquals(1L, paid.cost().get(MaterialId.SURVEYORS_INK));
            assertTrue(store.payPlaceChest(op, PLAYER, com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT, types).orElseThrow().replayed());
            var charter = store.charter(ProgressionStore.charterId(op));
            if (charter.isEmpty()) continue;
            charters++;
            assertEquals(1, charter.get().charter().tier());
            assertTrue(types.contains(charter.get().charter().type()), charter.get().charter().type());
        }
        assertTrue(charters > vaults * 0.03 && charters < vaults * 0.07, charters + " Charters from " + vaults);
        assertEquals(charters, store.atlasReturning(PLAYER).size(), "each waits to be handed over, once");
        assertEquals((long) vaults, waiting(store, PLAYER).get(MaterialId.SURVEYORS_INK), "the ink too");
    }

    @Test void aHiddenChestHoldsAnInkOneTimeInFiveAndNeverACharter() {
        var store = open(Faults.NONE);
        int inks = 0;
        for (int i = 0; i < 2000; i++) {
            var op = run("hidden|" + i);
            var paid = store.payPlaceChest(op, PLAYER, com.cobbleascend.domain.v1.CharterDrops.PlaceChest.HIDDEN, java.util.List.of("ghost"));
            if (paid.isPresent()) { inks++; assertEquals(Map.of(MaterialId.SURVEYORS_INK, 1L), paid.get().cost()); }
        }
        assertTrue(inks > 320 && inks < 480, inks + " inks from 2000");
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
    }

    @Test void aCrashWhileAVaultIsPaidLeavesNothingAndTheNextOpeningPaysIt() {
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        var op = run("vault|crash");
        assertThrows(RuntimeException.class, () -> crashing.payPlaceChest(op, PLAYER, com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT, java.util.List.of("ghost")));
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(waiting(store, PLAYER).isEmpty());
        assertFalse(store.payPlaceChest(op, PLAYER, com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT, java.util.List.of("ghost")).orElseThrow().replayed());
        assertEquals(1L, waiting(store, PLAYER).get(MaterialId.SURVEYORS_INK));
    }

    @Test void inkFromACelestialBossPaysForAReroll() {
        var store = open(Faults.NONE);
        var id = mint(store, "water", 1);
        var op = run("materials|spend");
        store.payCelestialMaterials(op, PLAYER, MeteorRewards.Size.SMALL);
        var ink = ProgressionStore.rewardBatchId(op, MaterialId.SURVEYORS_INK);
        assertEquals(Kind.REROLL_CHARTER, store.rerollCharter(UUID.randomUUID(), PLAYER, id, 1, null, Map.of(ink, 1L)).kind());
        assertEquals(0, outstanding(store, ink));
    }

    @Test void aPlayerIsPaidThreePrestigeBoxesAWeekAndThenAgainFromMonday() {
        var now = new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-12-25T12:00:00Z"));      // a Friday
        var clock = new java.time.Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public java.time.Instant instant() { return now.get(); }
        };
        var store = ProgressionStore.open(dir.resolve("world").resolve("progression.db"), rules, AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock));
        opened.add(store);
        for (int box = 1; box <= 3; box++) {
            assertEquals(Kind.PRESTIGE_BOX, store.payPrestigeBox(PLAYER, UUID.randomUUID(), 1).orElseThrow().kind());
            assertEquals(box, store.prestigeBoxesThisWeek(PLAYER));
        }
        now.set(java.time.Instant.parse("2026-12-27T23:59:00Z"));
        assertTrue(store.payPrestigeBox(PLAYER, UUID.randomUUID(), 1).isEmpty(), "a fourth this week");
        assertEquals(9, waiting(store, PLAYER).get(MaterialId.SURVEYORS_INK));
        assertEquals(3, waiting(store, PLAYER).get(MaterialId.CARTOGRAPHERS_SEAL));
        assertTrue(store.payPrestigeBox(UUID.randomUUID(), UUID.randomUUID(), 1).isPresent(), "someone else's are their own");
        now.set(java.time.Instant.parse("2026-12-28T00:00:00Z"));
        assertTrue(store.payPrestigeBox(PLAYER, UUID.randomUUID(), 1).isPresent());
    }

    @Test void oneRankOfAPokemonPaysOneBoxWhoeverHoldsIt() {
        var store = open(Faults.NONE);
        var pokemon = UUID.randomUUID();
        assertFalse(store.payPrestigeBox(PLAYER, pokemon, 1).orElseThrow().replayed());
        assertTrue(store.payPrestigeBox(PLAYER, pokemon, 1).orElseThrow().replayed());
        var friend = UUID.randomUUID();
        assertTrue(store.payPrestigeBox(friend, pokemon, 1).orElseThrow().replayed());
        assertTrue(waiting(store, friend).isEmpty());
        assertEquals(0, store.prestigeBoxesThisWeek(friend));
        assertEquals(1, store.prestigeBoxesThisWeek(PLAYER), "a repeat uses up no box");
        assertFalse(store.payPrestigeBox(PLAYER, pokemon, 2).orElseThrow().replayed(), "the next rank pays its own");
    }

    @Test void aCrashWhileMaterialsArePaidLeavesNothingAndTheRetryPaysThem() {
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        var pokemon = UUID.randomUUID();
        var op = run("materials|crash");
        assertThrows(RuntimeException.class, () -> crashing.payCelestialMaterials(op, PLAYER, MeteorRewards.Size.LARGE));
        assertThrows(RuntimeException.class, () -> crashing.payPrestigeBox(PLAYER, pokemon, 1));
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(waiting(store, PLAYER).isEmpty());
        assertEquals(0, store.prestigeBoxesThisWeek(PLAYER));
        assertFalse(store.payCelestialMaterials(op, PLAYER, MeteorRewards.Size.LARGE).replayed());
        assertFalse(store.payPrestigeBox(PLAYER, pokemon, 1).orElseThrow().replayed());
    }

    // ---- the wilds: an Imprint Shard now and then ---------------------------------------------------------------------------------------------------

    private static UUID dropping(ProgressionStore store) {
        for (int i = 0; ; i++) if (store.payWildShard(run("shard|look|" + i), PLAYER).isPresent()) return run("shard|look|" + i);
    }

    @Test void aboutOneBeatenWildInSevenDropsAShardAndASecondCallChangesNothing() {
        var store = open(Faults.NONE);
        int shards = 0, wilds = 3000;
        for (int i = 0; i < wilds; i++) {
            var op = run("shard|many|" + i);
            var paid = store.payWildShard(op, PLAYER);
            paid.ifPresent(outcome -> {
                assertEquals(Kind.WILD_SHARD, outcome.kind());
                assertEquals(Map.of(MaterialId.IMPRINT_SHARD, 1L), outcome.cost());
                assertFalse(outcome.replayed());
            });
            shards += paid.isPresent() ? 1 : 0;
            var again = store.payWildShard(op, PLAYER);
            assertEquals(paid.isPresent(), again.isPresent(), "a miss stays a miss");
            again.ifPresent(outcome -> assertTrue(outcome.replayed()));
        }
        assertTrue(shards > wilds * 0.12 && shards < wilds * 0.18, shards + " shards from " + wilds);
        assertEquals(shards, store.undeliveredVouchers(PLAYER).stream().filter(v -> v.material() == MaterialId.IMPRINT_SHARD).mapToLong(v -> v.outstanding()).sum(),
                "each waits to be handed over, once");
        assertEquals(0, store.wallet(PLAYER).balance(MaterialId.IMPRINT_SHARD), "and none is in the wallet before it is deposited");
    }

    @Test void aDroppedShardIsDepositedOnceHoweverManyCopiesThereAre() {
        var store = open(Faults.NONE);
        dropping(store);
        var batch = store.undeliveredVouchers(PLAYER).get(0).batchId();
        store.redeemVoucher(UUID.randomUUID(), PLAYER, batch, 1);
        store.redeemVoucher(UUID.randomUUID(), PLAYER, batch, 1);
        assertEquals(1, store.wallet(PLAYER).balance(MaterialId.IMPRINT_SHARD));
    }

    @Test void aCrashWhileAShardDropsLeavesNothingAndTheNextTryPaysIt() {
        var crashing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        UUID op = null;                                                                      // the first that would drop one: only that reaches the fault
        for (int i = 0; op == null; i++) {
            var tried = run("shard|crash|" + i);
            try { crashing.payWildShard(tried, PLAYER); } catch (RuntimeException crash) { op = tried; }
        }
        crashing.close();
        var store = open(Faults.NONE);
        assertTrue(store.undeliveredVouchers(PLAYER).isEmpty());
        assertFalse(store.payWildShard(op, PLAYER).orElseThrow().replayed());
        assertEquals(1, store.undeliveredVouchers(PLAYER).size());
    }

    @Test void aCandyIsEatenOnceHoweverManyCopiesThereAre() {
        var store = open(Faults.NONE);
        var batch = batch(store, MaterialId.COSMIC_CANDY, 2);
        var pokemon = UUID.randomUUID();
        assertEquals(Kind.EAT_CANDY, store.eatCandy(UUID.randomUUID(), PLAYER, pokemon, batch).kind());
        store.eatCandy(UUID.randomUUID(), UUID.randomUUID(), pokemon, batch);                  // whoever holds it may eat it: it is tradable
        assertEquals(0, outstanding(store, batch));
        assertEquals(Reason.INSUFFICIENT_FUNDS, reasonOf(() -> store.eatCandy(UUID.randomUUID(), PLAYER, pokemon, batch)));
        assertEquals(Code.UNKNOWN_VOUCHER, assertThrows(StoreException.class, () -> store.eatCandy(UUID.randomUUID(), PLAYER, pokemon, UUID.randomUUID())).code());
        var ink = batch(store, MaterialId.SURVEYORS_INK, 1);
        assertEquals(Reason.INSUFFICIENT_FUNDS, reasonOf(() -> store.eatCandy(UUID.randomUUID(), PLAYER, pokemon, ink)));
        assertEquals(1, outstanding(store, ink), "and nothing else can be eaten in its place");
    }

    @Test void aCandyCannotBeDeposited() {
        var store = open(Faults.NONE);
        var batch = batch(store, MaterialId.COSMIC_CANDY, 1);
        assertEquals(Reason.INVALID_AMOUNT, reasonOf(() -> store.redeemVoucher(UUID.randomUUID(), PLAYER, batch, 1)));
    }

    // ---- drops that stack ------------------------------------------------------------------------------------

    @Test void laterDropsJoinTheFirstBatchSoTheyStack() {
        var store = open(Faults.NONE);
        for (int i = 0; i < 3; i++) store.payCelestialMaterials(UUID.nameUUIDFromBytes(("stack" + i).getBytes()), PLAYER, MeteorRewards.Size.SMALL);
        var drops = store.undeliveredVouchers(PLAYER).stream().filter(v -> v.material() == MaterialId.SURVEYORS_INK).toList();
        assertEquals(3, drops.size());
        var home = store.stackVoucher(drops.get(0).batchId()).orElseThrow();
        assertEquals(drops.get(0).batchId(), home, "the first drop keeps its own batch");
        for (var drop : drops.subList(1, 3)) {
            assertEquals(home, store.stackingBatch(drop.batchId()));
            assertEquals(home, store.stackVoucher(drop.batchId()).orElseThrow());
            assertTrue(store.stackVoucher(drop.batchId()).isEmpty(), "a drop moves once");
        }
        assertTrue(store.undeliveredVouchers(PLAYER).stream().noneMatch(v -> v.material() == MaterialId.SURVEYORS_INK));
        // three units, no more: the merged batch pays for three single-ink changes and refuses a fourth
        var charter = mint(store, "fire", 1);
        for (int i = 0; i < 3; i++) store.rerollCharter(UUID.randomUUID(), PLAYER, charter, store.charter(charter).orElseThrow().revision(), null, Map.of(home, 1L));
        assertThrows(CraftException.class, () -> store.rerollCharter(UUID.randomUUID(), PLAYER, charter, store.charter(charter).orElseThrow().revision(), null, Map.of(home, 1L)));
        assertThrows(CraftException.class, () -> store.rerollCharter(UUID.randomUUID(), PLAYER, charter, store.charter(charter).orElseThrow().revision(), null,
                Map.of(drops.get(1).batchId(), 1L)), "the emptied batch is worth nothing");
    }

    @Test void dropsStackOnlyWithTheSamePlayersSameMaterial() {
        var store = open(Faults.NONE);
        var friend = UUID.randomUUID();
        store.payCelestialMaterials(UUID.randomUUID(), friend, MeteorRewards.Size.LARGE);
        for (var drop : store.undeliveredVouchers(friend)) store.stackVoucher(drop.batchId());
        store.payCelestialMaterials(UUID.randomUUID(), PLAYER, MeteorRewards.Size.LARGE);
        for (var drop : store.undeliveredVouchers(PLAYER)) assertEquals(drop.batchId(), store.stackVoucher(drop.batchId()).orElseThrow());
    }
}
