package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Charting Atlas: a Charter is used by the portal, comes back if nobody steps through, and lights its star if someone does. */
class AtlasStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");
    private static final UUID OTHER = UUID.fromString("0b0b0b0b-1111-4222-8333-444455556666");

    @TempDir Path dir;
    private final List<ProgressionStore> opened = new ArrayList<>();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open(Faults faults) {
        var store = ProgressionStore.open(dir.resolve("world").resolve("progression.db"), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withFaults(faults));
        opened.add(store);
        return store;
    }

    private UUID mint(ProgressionStore store, String type, int tier) {
        var op = UUID.randomUUID();
        store.mintCharter(op, type, tier);
        return ProgressionStore.charterId(op);
    }

    private static Reason reasonOf(Runnable action) {
        return assertThrows(CraftException.class, action::run).reason();
    }

    @Test void theWholeTripUsesTheCharterAndLightsTheStar() {
        var store = open(Faults.NONE);
        var id = mint(store, "water", 1);
        var op = UUID.randomUUID();
        assertEquals(Kind.OPEN_ATLAS, store.openAtlasPortal(op, PLAYER, id, 1, "a2").kind());
        assertTrue(store.openAtlasPortal(op, PLAYER, id, 1, "a2").replayed());
        assertEquals("used", store.charter(id).orElseThrow().state());
        assertEquals("a2", store.atlasPortal(PLAYER).orElseThrow().starId());
        assertTrue(store.atlasStars(PLAYER).isEmpty(), "nothing is lit until someone steps through");

        store.enterAtlasPortal(UUID.randomUUID(), PLAYER, id);
        assertEquals(Map.of("a2", "water"), store.atlasStars(PLAYER));
        assertTrue(store.atlasPortal(PLAYER).isEmpty());
        assertEquals("used", store.charter(id).orElseThrow().state());
        assertTrue(store.atlasStars(OTHER).isEmpty());

        // a lit star can be run again, and takes the new type
        var fire = mint(store, "fire", 2);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, fire, 1, "a2");
        store.enterAtlasPortal(UUID.randomUUID(), PLAYER, fire);
        assertEquals(Map.of("a2", "fire"), store.atlasStars(PLAYER));
    }

    @Test void aPartyPlanIsThePlayersOwnAndOutlivesARestart() {
        var store = open(Faults.NONE);
        assertTrue(store.partyPlan(PLAYER).isEmpty());
        store.planSeat(PLAYER, 0, new ProgressionStore.PlanSeat("grass", "swift"));
        store.planSeat(PLAYER, 5, new ProgressionStore.PlanSeat("fire", "elder"));
        store.planSeat(PLAYER, 0, new ProgressionStore.PlanSeat("steel", "bulwark"));
        store.close();
        var again = open(Faults.NONE);
        assertEquals(Map.of(0, new ProgressionStore.PlanSeat("steel", "bulwark"), 5, new ProgressionStore.PlanSeat("fire", "elder")), again.partyPlan(PLAYER));
        assertTrue(again.partyPlan(OTHER).isEmpty());
    }

    @Test void aHuntLightsItsStarOnlyWhenItIsFinished() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a3");
        assertEquals(Kind.ENTER_ATLAS, store.enterAtlasPortalForHunt(UUID.randomUUID(), PLAYER, id).kind());
        assertTrue(store.atlasPortal(PLAYER).isEmpty(), "the portal is gone");
        assertEquals("used", store.charter(id).orElseThrow().state());
        assertTrue(store.atlasStars(PLAYER).isEmpty(), "the star waits for the hunt");
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.enterAtlasPortalForHunt(UUID.randomUUID(), PLAYER, id)),
                "a portal can be stepped through once");

        var chart = UUID.randomUUID();
        assertEquals(Kind.CHART_STAR, store.chartAtlasStar(chart, PLAYER, "a3", "grass").kind());
        assertEquals(Map.of("a3", "grass"), store.atlasStars(PLAYER));
        assertTrue(store.chartAtlasStar(chart, PLAYER, "a3", "grass").replayed(), "the same operation changes nothing twice");
        assertTrue(store.atlasStars(OTHER).isEmpty());
        assertEquals(Reason.ATLAS_STAR, reasonOf(() -> store.chartAtlasStar(UUID.randomUUID(), PLAYER, "z9", "grass")));
        assertEquals(Reason.ATLAS_STAR, reasonOf(() -> store.chartAtlasStar(UUID.randomUUID(), PLAYER, "a3", " ")));
    }

    @Test void aRunTheServerCutOffGivesItsCharterBackOnce() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a3");
        store.enterAtlasPortalForHunt(UUID.randomUUID(), PLAYER, id);
        store.close();
        var again = open(Faults.NONE);
        assertEquals(List.of(id), again.atlasCutOffRuns().stream().map(ProgressionStore.AtlasPortal::charterId).toList());
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> again.returnAtlasRun(UUID.randomUUID(), OTHER, id)), "only to who set out on it");
        again.returnAtlasRun(UUID.randomUUID(), PLAYER, id);
        assertTrue(again.charter(id).orElseThrow().held());
        assertEquals(List.of(id), again.atlasReturning(PLAYER).stream().map(ProgressionStore.AtlasPortal::charterId).toList());
        assertTrue(again.atlasCutOffRuns().isEmpty());
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> again.returnAtlasRun(UUID.randomUUID(), PLAYER, id)), "once");
        assertTrue(again.atlasStars(PLAYER).isEmpty());
    }

    @Test void aRunThatGaveSomethingKeepsItsCharter() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a3");
        store.enterAtlasPortalForHunt(UUID.randomUUID(), PLAYER, id);
        store.settleAtlasRun(id);
        store.settleAtlasRun(id);
        assertTrue(store.atlasCutOffRuns().isEmpty());
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.returnAtlasRun(UUID.randomUUID(), PLAYER, id)));
        assertEquals("used", store.charter(id).orElseThrow().state());
    }

    @Test void whatManyRunsTakeInOneMomentWaitsForTheDiskOnceAndOutlivesACrash() throws Exception {
        try (var store = open(Faults.NONE)) {
            var ids = new java.util.ArrayList<UUID>();
            for (int i = 0; i < 5; i++) {
                var player = new UUID(3, i);
                ids.add(mint(store, "grass", 1));
                store.openAtlasPortal(UUID.randomUUID(), player, ids.get(i), 1, "a3");
                store.enterAtlasPortalForHunt(UUID.randomUUID(), player, ids.get(i));
            }
            store.saveNow();
            int before = flushes(store);
            for (var id : ids) store.settleAtlasRun(id);
            var shard = UUID.randomUUID();
            while (store.payWildShard(shard, PLAYER).isEmpty()) shard = UUID.randomUUID();
            assertEquals(before, flushes(store), "nothing waited yet");
            store.saveNow();
            store.saveNow();
            assertEquals(before + 1, flushes(store), "all of it once");
            assertTrue(store.payWildShard(shard, PLAYER).orElseThrow().replayed(), "and paid once");
            assertEquals(1, store.undeliveredVouchers(PLAYER).size());
            store.settleAtlasRun(ids.get(0));
            store.together(() -> { store.settleAtlasRun(ids.get(1)); return null; });
            assertEquals(before + 2, flushes(store));
            store.saveNow();
            assertEquals(before + 2, flushes(store), "a group takes along what was written before it");
            store.settleAtlasRun(ids.get(0));
            mint(store, "grass", 1);
            store.saveNow();
            assertEquals(before + 2, flushes(store), "and so does a payment");
        }
        try (var again = open(Faults.NONE)) { assertTrue(again.atlasCutOffRuns().isEmpty()); }
    }

    private static int flushes(ProgressionStore store) throws Exception {
        var field = ProgressionStore.class.getDeclaredField("db");
        field.setAccessible(true);
        var db = (java.sql.Connection) field.get(store);
        try (var statement = db.createStatement(); var rows = statement.executeQuery("SELECT value FROM meta WHERE key = 'flushed'")) {
            return rows.next() ? Integer.parseInt(rows.getString(1)) : 0;
        } finally {
            db.commit();
        }
    }

    @Test void aPortalNobodyEntersGivesTheCharterBack() {
        var store = open(Faults.NONE);
        var id = mint(store, "grass", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a1");
        store.closeAtlasPortal(UUID.randomUUID(), PLAYER, id);
        var record = store.charter(id).orElseThrow();
        assertTrue(record.held());
        assertEquals(3, record.revision(), "a page showing the Charter from before cannot set it again");
        assertEquals(List.of(id), store.atlasReturning(PLAYER).stream().map(ProgressionStore.AtlasPortal::charterId).toList());
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.enterAtlasPortal(UUID.randomUUID(), PLAYER, id)));
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.closeAtlasPortal(UUID.randomUUID(), PLAYER, id)));
        assertTrue(store.atlasStars(PLAYER).isEmpty());

        // set again before the item is handed back: the new portal replaces the waiting row, so nothing is handed back twice
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 3, "a1");
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
        store.closeAtlasPortal(UUID.randomUUID(), PLAYER, id);
        store.atlasReturned(OTHER, id);
        assertEquals(1, store.atlasReturning(PLAYER).size(), "only its owner's hand-back clears it");
        store.atlasReturned(PLAYER, id);
        assertTrue(store.atlasReturning(PLAYER).isEmpty());
    }

    @Test void aRefusedPortalLeavesTheCharterAlone() {
        var store = open(Faults.NONE);
        var low = mint(store, "fire", 1);
        assertEquals(Reason.ATLAS_UNREACHABLE, reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), PLAYER, low, 1, "a4")));
        assertEquals(Reason.CHARTER_CHANGED, reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), PLAYER, low, 2, "a1")));
        assertEquals(Reason.CHARTER_UNKNOWN, reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), PLAYER, UUID.randomUUID(), 1, "a1")));
        var other = mint(store, "water", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, other, 1, "a1");
        assertEquals(Reason.ATLAS_BUSY, reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), PLAYER, low, 1, "a2")));
        assertEquals(Reason.CHARTER_USED, reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), OTHER, other, 1, "a1")));
        assertTrue(store.charter(low).orElseThrow().held());
        assertEquals(1, store.charter(low).orElseThrow().revision());
        // someone else can neither step through nor close it
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.enterAtlasPortal(UUID.randomUUID(), OTHER, other)));
        assertEquals(Reason.ATLAS_NO_PORTAL, reasonOf(() -> store.closeAtlasPortal(UUID.randomUUID(), OTHER, other)));
    }

    @Test void aCrashWhileOpeningLeavesTheCharterInHand() {
        var id = mint(open(Faults.NONE), "water", 1);
        opened.get(0).close();
        var failing = open(point -> { if (point == Faults.Point.AFTER_VALIDATION) throw new IllegalStateException("crash"); });
        assertThrows(RuntimeException.class, () -> failing.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a1"));
        failing.close();
        var store = open(Faults.NONE);
        assertTrue(store.charter(id).orElseThrow().held());
        assertTrue(store.atlasPortal(PLAYER).isEmpty());
    }

    @Test void anOpenPortalAndAnIslandSurviveARestart() {
        var store = open(Faults.NONE);
        var id = mint(store, "water", 1);
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, 1, "a3");
        assertEquals(0, store.atlasIsland(PLAYER, "minecraft:overworld", 1, 2, 3, 90f).slot());
        assertEquals(1, store.atlasIsland(OTHER, "minecraft:overworld", 1, 2, 3, 0f).slot());
        var moved = store.atlasIsland(PLAYER, "minecraft:the_end", 4, 5, 6, 0f);
        assertEquals(0, moved.slot(), "an island is for keeps");
        store.close();
        var again = open(Faults.NONE);
        assertEquals(1, again.atlasOpenPortals().size());
        assertEquals(moved, again.atlasIsland(PLAYER).orElseThrow());
    }

    @Test void aHeldCatchIsGivenBackOnceOrLostWithItsRun() {
        var store = open(Faults.NONE);
        UUID one = UUID.randomUUID(), two = UUID.randomUUID(), three = UUID.randomUUID();
        store.holdStake(PLAYER, "run-1", one, new byte[]{1, 2, 3});
        store.holdStake(PLAYER, "run-1", two, new byte[]{4});
        store.holdStake(OTHER, "run-2", three, new byte[]{5});
        assertThrows(RuntimeException.class, () -> store.holdStake(PLAYER, "run-1", one, new byte[]{9}), "a held Pokemon is never written over");
        store.close();

        var again = open(Faults.NONE);                                                     // a restart keeps them
        assertEquals(List.of(one, two), again.stakes(PLAYER).stream().map(ProgressionStore.Stake::pokemonId).toList());
        assertArrayEquals(new byte[]{1, 2, 3}, again.stakes(PLAYER).get(0).data());
        assertTrue(again.returnStake(one));
        assertFalse(again.returnStake(one), "given back once");
        assertEquals(1, again.loseStakes("run-1"), "only what is still held can be lost");
        assertEquals(0, again.loseStakes("run-1"));
        assertFalse(again.returnStake(two), "a lost catch does not come back");
        assertTrue(again.stakes(PLAYER).isEmpty());
        assertEquals(1, again.stakes(OTHER).size(), "another player's run is not touched");
        again.holdStake(PLAYER, "run-3", one, new byte[]{7});                              // it went back, so it can be staked again
        assertEquals("run-3", again.stakes(PLAYER).get(0).runId());
    }
}
