package com.ascensionlib.season.counters;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonTick;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** The counters with the real store: its own operations are counted in the same commit, and a big batch stays quick. */
class StoreCountsTest {
    private static final UUID AUTH = new UUID(5, 5), ANN = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666"), BEN = new UUID(1, 2);
    private static final SeasonDates DATES = SeasonDates.of(LocalDate.of(2027, 1, 4));

    @TempDir Path dir;
    private ProgressionStore store;
    private int week = 1;

    @BeforeEach void open() {
        store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH);
        store.seasonClock(() -> DATES.at(DATES.start().plusDays((week - 1) * 7L).toInstant().plus(Duration.ofDays(1)), SeasonRules.SHARE));
        store.seasonMapper(StoreCounts::map);
    }

    @AfterEach void close() { store.close(); }

    private Map<String, Integer> counts(UUID player) { return store.season(player).counts(); }

    private static UUID name(String text) { return UUID.nameUUIDFromBytes(text.getBytes()); }

    @Test void aFinishedCharterCountsWithItsPayment() {
        for (int i = 0; i < 2; i++) {                                       // the second time is a retry
            store.chartAtlasStar(name("chart"), ANN, "c1", "water");
            store.payMapCharter(name("map"), ANN, 1);
        }
        assertEquals(1, counts(ANN).get("stars_first_map"));
        assertEquals(Set.of("water"), store.seasonMarks(ANN, "stars_six_types"));
        assertEquals(15, store.season(ANN).lightToday(), "the first of the day, the Charter and the challenge");
        store.chartAtlasStar(UUID.randomUUID(), ANN, "c2", "fire");
        assertEquals(Set.of("water"), store.seasonMarks(ANN, "stars_six_types"), "a star lit at the door");
    }

    @Test void bossesCountFromWeekFive() {
        store.payBossSpoils(name("b1"), ANN, 1);
        assertNull(counts(ANN).get("stars_crown"));
        week = 5;
        store.payBossSpoils(name("b2"), ANN, 1);
        assertEquals(1, counts(ANN).get("stars_crown"));
    }

    @Test void everyTargetIsOneTheSeasonKnows() {
        var problems = new ArrayList<String>();
        store.onSeasonProblem(problems::add);
        week = 5;
        var ticks = new ArrayList<SeasonTick>();
        for (var counter : List.of("tower_floor", "tower_top", "shared_boss", "meteor_boss", "raid", "raid_together", "torn_finish", "prestige", "hub_mark",
                "supply", "berries")) ticks.addAll(CounterMap.map(ANN, counter, "m", 1));
        ticks.addAll(CounterMap.prestigeRanks(ANN, 3));
        ticks.addAll(PlayRules.caught(new PlayRules.Catch(ANN, BEN, "a", List.of("fire"), "b", true, -5, 15000)));
        ticks.addAll(PlayRules.caught(new PlayRules.Catch(ANN, ANN, "a", List.of("fire"), "b", true, 200, 15000)));
        ticks.addAll(PlayRules.won(new PlayRules.Win(ANN, List.of("a"), 10, List.of(30), false)));
        ticks.addAll(PlayRules.evolved(ANN, BEN, "a", "b"));
        ticks.addAll(PlayRules.hatched(ANN, BEN));
        ticks.addAll(PlayRules.raised(ANN, BEN, new PlayRules.Growth("x", 50), 100));
        for (int step = 1; step <= 10; step++) ticks.addAll(PlayRules.climbed(ANN, step));
        ticks.add(new SeasonTick(ANN, "beacon_trades", BEN.toString(), 1));
        ticks.add(new SeasonTick(ANN, "winter_ride", "minecraft:overworld/1,2", 1));
        store.seasonRecord(UUID.randomUUID(), ticks);
        assertEquals(List.of(), problems);
        assertEquals(3, counts(ANN).get("road_prestige"));
        assertEquals(8, counts(ANN).get("winter_badges"));
        var fromPlay = new TreeSet<>(counts(ANN).keySet());
        // everything else comes from the store's own operations, and beacon_light from the store itself
        var missing = new TreeSet<String>();
        for (var challenge : SeasonRules.CHALLENGES) if (!fromPlay.contains(challenge.id())) missing.add(challenge.id());
        assertEquals(new TreeSet<>(List.of("beacon_requests", "hours_study", "hours_traits", "stars_make", "stars_first_map", "stars_six_types", "stars_crown",
                "stars_keeper")), missing);
    }

    @Test void theSameBatchOnceMoreChangesNothing() {
        var gatherer = new Gatherer((id, ticks) -> {
            store.seasonRecord(id, ticks);
            if (counts(ANN).get("fire_wins") == 1 && store.seasonMarks(BEN, "x").isEmpty() && first) { first = false; throw new IllegalStateException("answer lost"); }
        });
        gatherer.add(List.of(new SeasonTick(ANN, "fire_wins", "", 1)));
        assertThrows(IllegalStateException.class, gatherer::flush);
        gatherer.flush();
        assertEquals(1, counts(ANN).get("fire_wins"));
    }

    private boolean first = true;

    @Test void fifteenSecondsOfAHundredPlayersAreSavedQuickly() {
        var gatherer = new Gatherer(store::seasonRecord);
        var random = new Random(3);
        var times = new ArrayList<Long>();
        for (int round = 0; round < 60; round++) {
            for (int i = 0; i < 100; i++) {                                 // everybody catches one and wins one in 15 seconds: far more than real play
                var who = new UUID(8, i);
                gatherer.add(PlayRules.caught(new PlayRules.Catch(who, new UUID(random.nextLong(), 0), "k" + random.nextInt(300),
                        List.of("t" + random.nextInt(18)), "b" + random.nextInt(40), false, 64, random.nextInt(24000))));
                gatherer.add(PlayRules.won(new PlayRules.Win(who, List.of("k" + random.nextInt(6)), 50, List.of(50), false)));
            }
            for (boolean more = true; more; ) {                             // one piece in each server tick
                long start = System.nanoTime();
                more = gatherer.flush(SeasonCounters.PIECE);
                times.add(System.nanoTime() - start);
            }
        }
        Collections.sort(times);
        System.out.printf("season saves for 100 busy players: middle %.1f ms, 95 of 100 under %.1f ms, slowest %.1f ms, about %d ticks in every 15 s%n", at(times, 50),
                at(times, 95), at(times, 100), times.size() / 60);
        assertTrue(at(times, 50) < 100, "middle save " + at(times, 50) + " ms");
    }

    private static double at(List<Long> sorted, int percent) { return sorted.get((sorted.size() - 1) * percent / 100) / 1e6; }
}
