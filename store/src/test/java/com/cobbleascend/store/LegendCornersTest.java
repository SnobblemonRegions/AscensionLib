package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The legends track: the cases {@link LegendStoreTest} leaves out. */
class LegendCornersTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");
    private static final UUID OTHER = UUID.fromString("0b0b0b0b-1111-4222-8333-444455556666");
    private static final long DAY = 86_400_000L;

    @TempDir Path dir;
    private long now = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli();
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now); }
    };

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open() {
        var store = ProgressionStore.open(dir.resolve("world").resolve("progression.db"), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock));
        opened.add(store);
        return store;
    }

    private static String star(ProgressionStore store, int tier) {
        return store.atlasRules().stars().stream().filter(s -> s.tier() == tier).findFirst().orElseThrow().id();
    }

    private static void track(ProgressionStore store, UUID player, Legend legend) {
        store.chartAtlasStar(UUID.randomUUID(), player, star(store, 3), "fire");
        store.trackLegend(UUID.randomUUID(), player, legend);
    }

    private static ProgressionStore.LegendProgress progress(ProgressionStore store, UUID player, Legend legend) { return store.legends(player).progress().get(legend); }

    private static void gather(ProgressionStore store, UUID player, Legend legend, int fragments) {
        while (progress(store, player, legend).fragments() < fragments) {
            while (progress(store, player, legend).charters() == 0) store.payTrailMarks(UUID.randomUUID(), player, "normal", 3);
            var battle = UUID.randomUUID();
            store.openLegendTry(battle, player, legend);
            store.endLegendBattle(battle, true);
        }
    }

    private static ProgressionStore.LegendCatch call(ProgressionStore store, UUID player, Legend legend, boolean golden) {
        var battle = UUID.randomUUID();
        store.openCalling(battle, player, legend, golden);
        return store.catchLegend(battle);
    }

    private static Reason reasonOf(Runnable action) { return assertThrows(CraftException.class, action::run).reason(); }

    private static UUID named(String name) { return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)); }

    // ---- the free Charters' clock

    /** The free Charters' clock starts at an operation with a known ID, whatever that operation was and whoever did it. */
    @Test void onlyACelestialBossStartsTheFreeCharters() {
        var store = open();
        track(store, OTHER, Legend.ORROWL);
        store.trackLegend(named("first-charter|" + PLAYER), OTHER, Legend.ORROWL);
        assertEquals(0, store.legends(PLAYER).freeCharters());
    }

    /** Someone whose clock runs from their first star (they never beat a celestial boss) loses a waiting Charter when that star is charted again. */
    @Test void chartingAStarAgainDoesNotTakeAWaitingFreeCharter() {
        var store = open();
        store.chartAtlasStar(UUID.randomUUID(), PLAYER, star(store, 1), "fire");
        now += 4 * DAY;
        assertEquals(2, store.legends(PLAYER).freeCharters());
        store.chartAtlasStar(UUID.randomUUID(), PLAYER, star(store, 1), "water");
        assertEquals(2, store.legends(PLAYER).freeCharters());
    }

    // ---- what holds

    @Test void aStarCostsTwelveAndAGoldenOneTwentyFour() {
        var store = open();
        track(store, PLAYER, Legend.ORROWL);
        gather(store, PLAYER, Legend.ORROWL, 12);
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, false);
        call(store, PLAYER, Legend.ORROWL, false);
        gather(store, PLAYER, Legend.ORROWL, 22);
        // wins pay two, or three once a week: stop short of 24 whatever the parity
        while (progress(store, PLAYER, Legend.ORROWL).fragments() >= 24) store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, false);
        var before = progress(store, PLAYER, Legend.ORROWL);
        assertTrue(before.fragments() >= 12 && before.fragments() < 24, before.toString());
        assertEquals(Reason.LEGEND_NOT_ENOUGH, reasonOf(() -> store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, true)));
        assertEquals(before, progress(store, PLAYER, Legend.ORROWL));
        gather(store, PLAYER, Legend.ORROWL, 24);
        var rich = progress(store, PLAYER, Legend.ORROWL);
        var operation = UUID.randomUUID();
        store.makeCallingStar(operation, PLAYER, Legend.ORROWL, true);
        assertTrue(store.makeCallingStar(operation, PLAYER, Legend.ORROWL, true).replayed());
        var after = progress(store, PLAYER, Legend.ORROWL);
        assertEquals(rich.fragments() - 24, after.fragments());
        assertEquals(rich.golden() + 1, after.golden());
        assertEquals(rich.stars(), after.stars());
        assertEquals(StoreException.Code.OPERATION_REUSED,
                assertThrows(StoreException.class, () -> store.makeCallingStar(operation, PLAYER, Legend.ORROWL, false)).code());
    }

    @Test void aGoldenAndAnOrdinaryStarAreSpentApart() {
        var store = open();
        track(store, PLAYER, Legend.ORROWL);
        gather(store, PLAYER, Legend.ORROWL, 48);
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, false);
        call(store, PLAYER, Legend.ORROWL, false);
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, false);
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, true);
        var held = progress(store, PLAYER, Legend.ORROWL);
        assertTrue(call(store, PLAYER, Legend.ORROWL, true).shiny());
        var one = progress(store, PLAYER, Legend.ORROWL);
        assertEquals(held.stars(), one.stars());
        assertEquals(held.golden() - 1, one.golden());
        boolean promised = store.legendShiny(PLAYER, Legend.ORROWL, false);
        assertEquals(promised, call(store, PLAYER, Legend.ORROWL, false).shiny());
        var none = progress(store, PLAYER, Legend.ORROWL);
        assertEquals(held.stars() - 1, none.stars());
        assertEquals(held.golden() - 1, none.golden());
        assertEquals(Reason.LEGEND_NOT_ENOUGH, reasonOf(() -> call(store, PLAYER, Legend.ORROWL, true)));
    }

    /** A shiny that was promised comes, however many Callings are lost and however often the server restarts; a golden star survives both too. */
    @Test void aShinyOutlivesALostCallingAndARestart() {
        var store = open();
        UUID lucky = null;
        for (int i = 0; lucky == null; i++) if (store.legendShiny(new UUID(7, i), Legend.ORROWL, false)) lucky = new UUID(7, i);
        var player = lucky;
        track(store, player, Legend.ORROWL);
        gather(store, player, Legend.ORROWL, 36);
        store.makeCallingStar(UUID.randomUUID(), player, Legend.ORROWL, false);
        var lost = UUID.randomUUID();
        store.openCalling(lost, player, Legend.ORROWL, false);
        store.endLegendBattle(lost, false);
        var cut = UUID.randomUUID();
        store.openCalling(cut, player, Legend.ORROWL, false);
        store.close();
        var again = open();
        for (var battle : again.openLegendBattles()) again.voidLegendBattle(battle.id());
        assertTrue(again.legendShiny(player, Legend.ORROWL, false));
        var caught = call(again, player, Legend.ORROWL, false);
        assertTrue(caught.shiny());

        again.makeCallingStar(UUID.randomUUID(), player, Legend.ORROWL, true);
        var golden = UUID.randomUUID();
        again.openCalling(golden, player, Legend.ORROWL, true);
        again.endLegendBattle(golden, false);
        var stopped = UUID.randomUUID();
        again.openCalling(stopped, player, Legend.ORROWL, true);
        again.close();
        var third = open();
        assertEquals(List.of(caught), third.undeliveredLegends(player));
        third.voidLegendBattle(stopped);
        assertEquals(1, progress(third, player, Legend.ORROWL).golden());
        var second = call(third, player, Legend.ORROWL, true);
        assertTrue(second.shiny());
        assertNotEquals(caught.pokemonId(), second.pokemonId());
        assertEquals(2, third.undeliveredLegends(player).size());
    }

    @Test void aWinDropsAWholeStarAboutOnceInTwentyAndTheRecordSaysSo() {
        var store = open();
        track(store, PLAYER, Legend.ORROWL);
        int lucky = 0;
        for (int i = 0; i < 600; i++) {
            while (progress(store, PLAYER, Legend.ORROWL).charters() == 0) store.payTrailMarks(UUID.randomUUID(), PLAYER, "psychic", 3);
            var battle = UUID.randomUUID();
            store.openLegendTry(battle, PLAYER, Legend.ORROWL);
            if (store.endLegendBattle(battle, true).lucky()) lucky++;
            assertEquals(lucky, progress(store, PLAYER, Legend.ORROWL).stars());
        }
        assertTrue(lucky > 10 && lucky < 55, "about 30 of 600: " + lucky);
    }

    /** The last of three tries, cut off by a stop, comes back as the last of three and not as a new Charter or a lost one. */
    @Test void theThirdTryCutOffByAStopIsStillTheThird() {
        var store = open();
        track(store, PLAYER, Legend.ANVILOX);
        for (int i = 0; i < 2; i++) {
            var battle = UUID.randomUUID();
            store.openLegendTry(battle, PLAYER, Legend.ANVILOX);
            store.endLegendBattle(battle, false);
        }
        var cut = UUID.randomUUID();
        store.openLegendTry(cut, PLAYER, Legend.ANVILOX);
        store.voidLegendBattle(cut);
        assertEquals(new ProgressionStore.LegendProgress(0, 1, 2, 0, 0, 0, 0, 0), progress(store, PLAYER, Legend.ANVILOX));
        assertEquals(0, store.legendBattle(cut).orElseThrow().fragments());
    }

    /** Two players on one legendary share nothing, and one battle at a time holds across all six. */
    @Test void playersAndLegendariesAreKeptApart() {
        var store = open();
        track(store, PLAYER, Legend.ORROWL);
        track(store, OTHER, Legend.ORROWL);
        UUID mine = UUID.randomUUID(), theirs = UUID.randomUUID();
        store.openLegendTry(mine, PLAYER, Legend.ORROWL);
        store.openLegendTry(theirs, OTHER, Legend.ORROWL);
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> store.openLegendTry(UUID.randomUUID(), PLAYER, Legend.ANVILOX)));
        store.endLegendBattle(theirs, true);
        assertEquals(0, progress(store, PLAYER, Legend.ORROWL).fragments());
        assertEquals("open", store.legendBattle(mine).orElseThrow().state());
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> store.catchLegend(mine)));
    }

    @Test void oneWaitingFreeCharterClaimedByManyAtOnceIsTakenOnce() throws Exception {
        var store = open();
        store.payFirstCharter(PLAYER);
        int before = store.atlasReturning(PLAYER).size(), many = 8;
        var gate = new CyclicBarrier(many);
        try (var pool = Executors.newFixedThreadPool(many)) {
            var tries = new ArrayList<Callable<Boolean>>();
            for (int i = 0; i < many; i++) tries.add(() -> {
                gate.await();
                try { store.takeFreeCharter(UUID.randomUUID(), PLAYER); return true; } catch (CraftException refused) { return false; }
            });
            int taken = 0;
            for (var done : pool.invokeAll(tries)) if (done.get()) taken++;
            assertEquals(1, taken);
        }
        assertEquals(before + 1, store.atlasReturning(PLAYER).size());
    }

    /** Taking one part of the way to the next keeps the time already waited; time past two is lost. */
    @Test void theFreeCharterClockKeepsAPartWait() {
        var store = open();
        store.payFirstCharter(PLAYER);
        long start = now;
        now += DAY;
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        assertEquals(start + 3 * DAY, store.legends(PLAYER).freeAt());
        now = start + 7 * DAY;
        assertEquals(2, store.legends(PLAYER).freeCharters());
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        assertEquals(Reason.FREE_CHARTER_WAIT, reasonOf(() -> store.takeFreeCharter(UUID.randomUUID(), PLAYER)));
        assertTrue(store.legends(PLAYER).freeAt() > now && store.legends(PLAYER).freeAt() <= now + 3 * DAY);
    }

    /** The owner is kept by the Charter's record, not by its item: a portal closed, a new revision and a restart all leave it bound. */
    @Test void aFreeCharterStaysBoundThroughAPortalAndARestart() {
        var store = open();
        store.payFirstCharter(PLAYER);
        var operation = UUID.randomUUID();
        store.takeFreeCharter(operation, PLAYER);
        var id = ProgressionStore.charterId(operation);
        var start = store.atlasRules().stars().stream().filter(s -> store.atlasRules().reachable(s.id(), Set.of())).findFirst().orElseThrow().id();
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, id, store.charter(id).orElseThrow().revision(), start);
        store.closeAtlasPortal(UUID.randomUUID(), PLAYER, id);
        store.close();
        var again = open();
        assertEquals(Optional.of(PLAYER), again.charterOwner(id));
        assertEquals(Reason.CHARTER_NOT_YOURS,
                reasonOf(() -> again.openAtlasPortal(UUID.randomUUID(), OTHER, id, again.charter(id).orElseThrow().revision(), start)));
        assertTrue(again.atlasReturning(OTHER).isEmpty());
    }
}
