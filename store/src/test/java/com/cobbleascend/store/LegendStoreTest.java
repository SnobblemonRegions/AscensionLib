package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The legends track: every payment happens once, a crash leaves all or nothing, and only the server stopping gives a try back. */
class LegendStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");
    private static final long DAY = 86_400_000L;

    @TempDir Path dir;
    private long now = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli();             // a Monday
    private Faults faults = Faults.NONE;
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
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock).withFaults(point -> faults.at(point)));
        opened.add(store);
        return store;
    }

    private static String star(ProgressionStore store, int tier) {
        return store.atlasRules().stars().stream().filter(s -> s.tier() == tier).findFirst().orElseThrow().id();
    }

    /** A player whose track is open and who follows {@code legend}, so holds one Super Charter. */
    private ProgressionStore tracking(Legend legend) {
        var store = open();
        store.chartAtlasStar(UUID.randomUUID(), PLAYER, star(store, 3), "fire");
        store.trackLegend(UUID.randomUUID(), PLAYER, legend);
        return store;
    }

    private static ProgressionStore.LegendProgress progress(ProgressionStore store, Legend legend) { return store.legends(PLAYER).progress().get(legend); }

    private static UUID begin(ProgressionStore store, Legend legend) {
        var battle = UUID.randomUUID();
        store.openLegendTry(battle, PLAYER, legend);
        return battle;
    }

    /** Beats {@code legend} until {@code fragments} are held, finding the trail each time. */
    private static void gather(ProgressionStore store, Legend legend, int fragments) {
        while (progress(store, legend).fragments() < fragments) {
            while (progress(store, legend).charters() == 0) store.payTrailMarks(UUID.randomUUID(), PLAYER, "normal", 3);
            store.endLegendBattle(begin(store, legend), true);
        }
    }

    private static Reason reasonOf(Runnable action) { return assertThrows(CraftException.class, action::run).reason(); }

    private static List<Object> state(ProgressionStore store) { return List.of(store.legends(PLAYER), store.openLegendBattles()); }

    @Test void theTrackOpensWithATierThreeStarAndGivesOneSuperCharter() {
        var store = open();
        store.chartAtlasStar(UUID.randomUUID(), PLAYER, star(store, 2), "fire");
        assertFalse(store.legends(PLAYER).open());
        assertEquals(Reason.LEGEND_CLOSED, reasonOf(() -> store.trackLegend(UUID.randomUUID(), PLAYER, Legend.ORROWL)));
        store.chartAtlasStar(UUID.randomUUID(), PLAYER, star(store, 3), "fire");
        assertTrue(store.legends(PLAYER).gift());
        store.trackLegend(UUID.randomUUID(), PLAYER, Legend.ORROWL);
        store.trackLegend(UUID.randomUUID(), PLAYER, Legend.ANVILOX);
        assertFalse(store.legends(PLAYER).gift());
        assertEquals(1, progress(store, Legend.ORROWL).charters());
        assertEquals(0, progress(store, Legend.ANVILOX).charters());
        assertEquals(Legend.ANVILOX, store.legends(PLAYER).tracked());
    }

    @Test void finishedMapsLeaveMarksOnceAndThreeMakeASuperCharter() {
        var store = tracking(Legend.RIMEWYRM);
        var map = UUID.randomUUID();
        assertFalse(store.payTrailMarks(map, PLAYER, "ice", 3).orElseThrow().replayed());
        assertTrue(store.payTrailMarks(map, PLAYER, "ice", 3).orElseThrow().replayed());
        assertEquals(2, progress(store, Legend.RIMEWYRM).marks());
        assertTrue(store.payTrailMarks(UUID.randomUUID(), PLAYER, "ice", 2).isEmpty());
        store.payTrailMarks(UUID.randomUUID(), PLAYER, "dragon", 3);
        assertEquals(1, progress(store, Legend.RIMEWYRM).marks());
        assertEquals(2, progress(store, Legend.RIMEWYRM).charters());
        store.trackLegend(UUID.randomUUID(), PLAYER, Legend.ORROWL);
        store.payTrailMarks(UUID.randomUUID(), PLAYER, "ice", 3);
        assertEquals(1, progress(store, Legend.RIMEWYRM).marks());
        assertEquals(1, progress(store, Legend.ORROWL).marks());
    }

    @Test void threeLostTriesUseTheCharterAndLeaveAFragmentAndAMark() {
        var store = tracking(Legend.ANVILOX);
        for (int i = 1; i <= 2; i++) {
            store.endLegendBattle(begin(store, Legend.ANVILOX), false);
            assertEquals(new ProgressionStore.LegendProgress(0, 1, i, 0, 0, 0, 0, 0), progress(store, Legend.ANVILOX));
        }
        var last = begin(store, Legend.ANVILOX);
        assertEquals(1, store.endLegendBattle(last, false).fragments());
        store.endLegendBattle(last, false);
        assertEquals(new ProgressionStore.LegendProgress(1, 0, 0, 1, 0, 0, 0, 0), progress(store, Legend.ANVILOX));
        assertEquals(Reason.LEGEND_NOT_ENOUGH, reasonOf(() -> begin(store, Legend.ANVILOX)));
    }

    @Test void aWinPaysOnceMoreTheFirstTimeAndMoreEachWeek() {
        var store = tracking(Legend.MYCELUNE);
        var battle = begin(store, Legend.MYCELUNE);
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> begin(store, Legend.MYCELUNE)));
        assertEquals(5, store.endLegendBattle(battle, true).fragments());
        assertEquals(5, store.endLegendBattle(battle, true).fragments());
        assertEquals("won", store.endLegendBattle(battle, false).state());                        // too late to change
        assertEquals(5, progress(store, Legend.MYCELUNE).fragments());
        assertEquals(0, progress(store, Legend.MYCELUNE).charters());
        gather(store, Legend.MYCELUNE, 7);
        assertEquals(7, progress(store, Legend.MYCELUNE).fragments());
        now += 7 * DAY;
        gather(store, Legend.MYCELUNE, 8);
        assertEquals(10, progress(store, Legend.MYCELUNE).fragments());
    }

    @Test void aServerThatStopsGivesTheTryBackButLeavingDoesNot() {
        var store = tracking(Legend.PHAROLUME);
        var battle = begin(store, Legend.PHAROLUME);
        store.close();
        var again = open();
        assertEquals(1, progress(again, Legend.PHAROLUME).tries());
        assertEquals(List.of(battle), again.openLegendBattles().stream().map(ProgressionStore.LegendBattle::id).toList());
        again.voidLegendBattle(battle);
        again.voidLegendBattle(battle);
        assertEquals(0, progress(again, Legend.PHAROLUME).tries());
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> again.endLegendBattle(battle, true)));
        again.endLegendBattle(begin(again, Legend.PHAROLUME), false);
        assertEquals(1, progress(again, Legend.PHAROLUME).tries());
    }

    @Test void aCallingSpendsItsStarOnlyWhenTheLegendaryIsCaught() {
        var store = tracking(Legend.CHRONUBIS);
        gather(store, Legend.CHRONUBIS, 12);
        int lucky = progress(store, Legend.CHRONUBIS).stars(), left = progress(store, Legend.CHRONUBIS).fragments() - 12;
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.CHRONUBIS, false);
        assertEquals(left, progress(store, Legend.CHRONUBIS).fragments());
        var lost = UUID.randomUUID();
        store.openCalling(lost, PLAYER, Legend.CHRONUBIS, false);
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> store.endLegendBattle(lost, true)));
        store.endLegendBattle(lost, false);
        assertEquals(lucky + 1, progress(store, Legend.CHRONUBIS).stars());
        assertEquals(Reason.LEGEND_BUSY, reasonOf(() -> store.catchLegend(lost)));
        var won = UUID.randomUUID();
        store.openCalling(won, PLAYER, Legend.CHRONUBIS, false);
        var caught = store.catchLegend(won);
        assertEquals(caught, store.catchLegend(won));
        assertEquals(lucky, progress(store, Legend.CHRONUBIS).stars());
        assertEquals(1, progress(store, Legend.CHRONUBIS).owned());
        store.close();
        var again = open();
        assertEquals(List.of(caught), again.undeliveredLegends(PLAYER));
        again.legendDelivered(caught.pokemonId());
        assertTrue(again.undeliveredLegends(PLAYER).isEmpty());
    }

    @Test void aGoldenStarNeedsOneCaughtAndIsAlwaysShiny() {
        var store = tracking(Legend.ORROWL);
        gather(store, Legend.ORROWL, 36);
        assertEquals(Reason.LEGEND_CLOSED, reasonOf(() -> store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, true)));
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, false);
        var first = UUID.randomUUID();
        store.openCalling(first, PLAYER, Legend.ORROWL, false);
        store.catchLegend(first);
        store.makeCallingStar(UUID.randomUUID(), PLAYER, Legend.ORROWL, true);
        var golden = UUID.randomUUID();
        store.openCalling(golden, PLAYER, Legend.ORROWL, true);
        assertTrue(store.catchLegend(golden).shiny());
        assertEquals(0, progress(store, Legend.ORROWL).golden());
    }

    @Test void aLostCallingCannotBeTriedAgainForAShiny() {
        var store = tracking(Legend.ORROWL);
        int shinies = 0;
        for (int i = 0; i < 2000; i++) {
            var player = new UUID(7, i);
            boolean shiny = store.legendShiny(player, Legend.ORROWL, false);
            assertEquals(shiny, store.legendShiny(player, Legend.ORROWL, false));
            if (shiny) shinies++;
        }
        assertTrue(shinies > 20 && shinies < 65, "about 1 in 50: " + shinies);
    }

    @Test void aFreeCharterComesEveryThreeDaysAndTwoCanWait() {
        var store = open();
        assertEquals(0, store.legends(PLAYER).freeCharters());
        assertEquals(Reason.FREE_CHARTER_WAIT, reasonOf(() -> store.takeFreeCharter(UUID.randomUUID(), PLAYER)));
        store.payFirstCharter(PLAYER);
        assertEquals(1, store.legends(PLAYER).freeCharters());
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        assertEquals(now + 3 * DAY, store.legends(PLAYER).freeAt());
        assertEquals(Reason.FREE_CHARTER_WAIT, reasonOf(() -> store.takeFreeCharter(UUID.randomUUID(), PLAYER)));
        now += 40 * DAY;
        assertEquals(2, store.legends(PLAYER).freeCharters());
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        store.takeFreeCharter(UUID.randomUUID(), PLAYER);
        assertEquals(0, store.legends(PLAYER).freeCharters());
        now -= 90 * DAY;                                                                            // a clock set back frees nothing
        assertEquals(0, store.legends(PLAYER).freeCharters());
    }

    @Test void aFreeCharterIsTheTierNeededNextAndWorksOnlyForItsOwner() {
        var store = open();
        store.payFirstCharter(PLAYER);
        var op = UUID.randomUUID();
        store.takeFreeCharter(op, PLAYER);
        assertTrue(store.takeFreeCharter(op, PLAYER).replayed());
        var charter = store.charter(ProgressionStore.charterId(op)).orElseThrow();
        assertEquals(1, charter.charter().tier());
        var start = store.atlasRules().stars().stream().filter(s -> store.atlasRules().reachable(s.id(), Set.of())).findFirst().orElseThrow().id();
        assertEquals(Reason.CHARTER_NOT_YOURS,
                reasonOf(() -> store.openAtlasPortal(UUID.randomUUID(), UUID.randomUUID(), charter.id(), charter.revision(), start)));
        store.openAtlasPortal(UUID.randomUUID(), PLAYER, charter.id(), charter.revision(), start);
        var lit = new HashSet<String>();
        for (int tier = 1; tier <= 3; tier++) {
            assertEquals(tier, LegendRules.freeCharterTier(store.atlasRules(), lit), "with " + lit);
            int at = tier;
            store.atlasRules().stars().stream().filter(s -> s.tier() == at).forEach(s -> lit.add(s.id()));
        }
    }

    @Test void aCrashAtAnyPointLeavesAllOrNothing() {
        var store = tracking(Legend.ORROWL);
        gather(store, Legend.ORROWL, 12);
        store.payTrailMarks(UUID.randomUUID(), PLAYER, "psychic", 3);
        store.payTrailMarks(UUID.randomUUID(), PLAYER, "psychic", 3);
        store.payFirstCharter(PLAYER);
        UUID map = UUID.randomUUID(), made = UUID.randomUUID(), attempt = UUID.randomUUID(), calling = UUID.randomUUID(), free = UUID.randomUUID();
        List<Consumer<ProgressionStore>> steps = List.of(
                s -> s.payTrailMarks(map, PLAYER, "steel", 3), s -> s.makeCallingStar(made, PLAYER, Legend.ORROWL, false),
                s -> s.openLegendTry(attempt, PLAYER, Legend.ORROWL), s -> s.endLegendBattle(attempt, true),
                s -> s.openCalling(calling, PLAYER, Legend.ORROWL, false), s -> s.catchLegend(calling), s -> s.takeFreeCharter(free, PLAYER));
        for (var step : steps) {
            var before = state(store);
            for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
                faults = at -> { if (at == point) throw new IllegalStateException("crash"); };
                assertThrows(IllegalStateException.class, () -> step.accept(store));
                faults = Faults.NONE;
                assertEquals(before, state(store));
            }
            faults = at -> { if (at == Faults.Point.AFTER_COMMIT) throw new IllegalStateException("crash"); };
            assertThrows(IllegalStateException.class, () -> step.accept(store));
            faults = Faults.NONE;
            var after = state(store);
            assertNotEquals(before, after);
            step.accept(store);                                                                     // the retry finds it done
            assertEquals(after, state(store));
        }
        assertEquals(1, store.undeliveredLegends(PLAYER).size());
    }
}
