package com.ascensionlib.season.counters;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.store.SeasonTick;
import java.util.*;
import org.junit.jupiter.api.Test;

class GathererTest {
    private static final UUID ANN = new UUID(1, 1), BEN = new UUID(2, 2);

    private record Saved(UUID id, List<SeasonTick> ticks) {}

    private final List<Saved> saved = new ArrayList<>();
    private boolean broken;
    private final Gatherer gatherer = new Gatherer((id, ticks) -> {
        saved.add(new Saved(id, ticks));
        if (broken) throw new IllegalStateException("disk full");
    });

    private static SeasonTick tick(UUID player, String target, String mark) { return new SeasonTick(player, target, mark, 1); }

    @Test void manySmallThingsBecomeOneOperation() {
        for (int i = 0; i < 30; i++) gatherer.add(List.of(tick(ANN, "fire_wins", ""), tick(ANN, "moon_all_types", "fire"), tick(BEN, "fire_wins", "")));
        gatherer.flush();
        assertEquals(1, saved.size());
        assertEquals(Set.of(new SeasonTick(ANN, "fire_wins", "", 30), tick(ANN, "moon_all_types", "fire"), new SeasonTick(BEN, "fire_wins", "", 30)),
                Set.copyOf(saved.get(0).ticks()));
        gatherer.add(List.of(tick(ANN, "moon_all_types", "fire")));
        assertTrue(gatherer.empty(), "the same mark again costs nothing");
        gatherer.forget(ANN);
        gatherer.add(List.of(tick(ANN, "moon_all_types", "fire")));
        assertTrue(gatherer.waitingFor(ANN));
        assertFalse(gatherer.waitingFor(BEN));
    }

    @Test void aFailedBatchKeepsItsIdAndLosesNothing() {
        gatherer.add(List.of(tick(ANN, "fire_wins", "")));
        broken = true;
        assertThrows(IllegalStateException.class, gatherer::flush);
        gatherer.add(List.of(tick(ANN, "fire_wins", "")));
        assertEquals(2, gatherer.size());
        broken = false;
        gatherer.flush();
        assertEquals(saved.get(0), saved.get(1), "the same batch under the same id");
        assertNotEquals(saved.get(1).id(), saved.get(2).id());
        assertTrue(gatherer.empty());
    }

    @Test void aBatchThatNeverSavesIsGivenUp() {
        gatherer.add(List.of(tick(ANN, "fire_wins", "")));
        broken = true;
        for (int i = 0; i < Gatherer.MOST_TRIES; i++) assertThrows(IllegalStateException.class, gatherer::flush);
        assertTrue(gatherer.empty());
    }

    @Test void savingStopsWhenItsTimeIsUp() {
        for (int i = 0; i < 100; i++) gatherer.add(List.of(tick(ANN, "moon_night_catch", "m" + i)));
        var clock = new long[1];
        assertTrue(gatherer.flush(10, 3, () -> clock[0]++), "one look at the clock before, one after each batch");
        assertEquals(3, saved.size());
        assertTrue(gatherer.flush(10, 0, () -> clock[0] += 1000));
        assertEquals(4, saved.size(), "a slow disk still gets one batch through");
        assertFalse(gatherer.flush(10, Long.MAX_VALUE, () -> clock[0]++));
        assertEquals(10, saved.size());
        assertTrue(gatherer.empty());
    }

    @Test void afterAResetThePlayerCountsAnewWithoutJoiningAgain() {
        gatherer.add(List.of(tick(ANN, "moon_all_types", "fire"), tick(BEN, "fire_wins", "")));
        gatherer.flush();
        gatherer.done(ANN, "fire_wins");
        gatherer.add(List.of(tick(ANN, "moon_all_types", "water"), tick(BEN, "moon_all_types", "water")));
        gatherer.drop(ANN);
        assertFalse(gatherer.waitingFor(ANN), "what was done before the reset is gone");
        assertTrue(gatherer.waitingFor(BEN));
        gatherer.add(List.of(tick(ANN, "moon_all_types", "fire"), tick(ANN, "fire_wins", "")));
        assertEquals(3, gatherer.size());
    }

    @Test void aBigHeapIsSavedInPieces() {
        for (int i = 0; i < 25; i++) gatherer.add(List.of(tick(ANN, "moon_night_catch", "m" + i)));
        assertTrue(gatherer.flush(10));
        assertTrue(gatherer.flush(10));
        assertFalse(gatherer.flush(10));
        assertEquals(List.of(10, 10, 5), saved.stream().map(s -> s.ticks().size()).toList());
        assertEquals(3, saved.stream().map(Saved::id).distinct().count());
        assertFalse(gatherer.flush(10));
        assertEquals(3, saved.size(), "nothing waits, nothing is saved");
    }

    @Test void theSecondWaveWaitsForWeekFive() {
        gatherer.add(List.of(tick(ANN, "winter_ride", "a")));
        assertTrue(gatherer.empty());
        gatherer.secondWave(true);
        gatherer.add(List.of(tick(ANN, "winter_ride", "a")));
        assertEquals(1, gatherer.size(), "a square ridden before week 5 can still count after it");
    }

    @Test void finishedChallengesSendNothingMore() {
        gatherer.done(ANN, "fire_wins");
        gatherer.add(List.of(tick(ANN, "fire_wins", ""), tick(ANN, "light:battle", ""), tick(BEN, "fire_wins", "")));
        assertEquals(2, gatherer.size());
    }

    @Test void memoryHasALimit() {
        for (int i = 0; i < Gatherer.MOST_WAITING + 50; i++) gatherer.add(List.of(tick(ANN, "moon_night_catch", "m" + i)));
        assertEquals(Gatherer.MOST_WAITING, gatherer.size());
    }

    @Test void knockoutsAreKeptByBattleAndPlayer() {
        var kept = new Knockouts();
        UUID battle = new UUID(9, 9);
        kept.add(battle, ANN, "a");
        kept.add(battle, ANN, "a");
        kept.add(battle, BEN, "b");
        assertEquals(Map.of(ANN, Set.of("a"), BEN, Set.of("b")), kept.end(battle));
        assertEquals(Map.of(), kept.end(battle));
        for (int i = 0; i < Knockouts.MOST_BATTLES + 10; i++) kept.add(new UUID(0, i), ANN, "a");
        assertEquals(Knockouts.MOST_BATTLES, kept.size());
    }

    /** An hour of 100 very busy players: a catch every 20 s, a win every 30 s, a new square every 3 s. */
    @Test void anHourOfAHundredBusyPlayersCostsLittle() {
        gatherer.secondWave(true);
        var random = new Random(5);
        var players = new ArrayList<UUID>();
        for (int i = 0; i < 100; i++) players.add(new UUID(7, i));
        long worst = 0, start = System.nanoTime();
        for (int second = 0; second < 3600; second++) {
            long one = System.nanoTime();
            for (int i = 0; i < 100; i++) {
                var who = players.get(i);
                if ((second + i) % 20 == 0) gatherer.add(PlayRules.caught(new PlayRules.Catch(who, new UUID(random.nextLong(), 1), "k" + random.nextInt(300),
                        List.of("t" + random.nextInt(18)), "b" + random.nextInt(40), false, 64, random.nextInt(24000))));
                if ((second + i) % 30 == 0) gatherer.add(PlayRules.won(new PlayRules.Win(who, List.of("k" + random.nextInt(6)), 50, List.of(50), false)));
                if ((second + i) % 3 == 0) gatherer.add(List.of(tick(who, "winter_ride", "s" + random.nextInt(4000))));
            }
            if (second % 15 == 0) gatherer.flush();
            worst = Math.max(worst, System.nanoTime() - one);
        }
        double average = (System.nanoTime() - start) / 1e6 / 3600;
        int most = saved.stream().mapToInt(s -> s.ticks().size()).max().orElse(0);
        System.out.printf("season counters, 100 busy players: %.4f ms a second on average, worst second %.2f ms, %d batches, largest %d rows%n",
                average, worst / 1e6, saved.size(), most);
        assertTrue(average < 2, "memory work for one second of play: " + average + " ms");
        assertTrue(saved.size() <= 241);
    }
}
