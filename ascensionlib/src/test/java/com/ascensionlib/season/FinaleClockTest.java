package com.ascensionlib.season;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.season.FinaleClock.Beat;
import com.ascensionlib.season.FinaleClock.Kind;
import com.ascensionlib.season.FinaleClock.Outcome;
import com.cobbleascend.domain.v1.SeasonDates;
import com.google.gson.JsonParser;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The finale's beats, its bar and what a break does to them. */
class FinaleClockTest {
    private static final long MINUTE = 60_000;
    private static final Outcome THREE = new Outcome("shattered", List.of(1, 2, 4));

    private long now = 1_000_000_000_000L;
    private int closed;
    private final List<String> beats = new ArrayList<>(), marks = new ArrayList<>();

    private FinaleClock show(boolean fast) { return new FinaleClock(new Kind("saturday", false, fast, false), null, 40, now, now + (fast ? 10_000 : 30 * MINUTE)); }

    private static UUID player(int n) { return new UUID(7, n); }
    private static List<UUID> players(int n) { return IntStream.range(0, n).mapToObj(FinaleClockTest::player).toList(); }

    private void step(FinaleClock clock) {
        clock.tick(now, () -> { closed++; return THREE; });
        for (var line : clock.takeNews()) {
            var json = JsonParser.parseString(line).getAsJsonObject();
            if (json.get("state").getAsString().equals("bar")) marks.add(json.get("at").getAsString());
            else beats.add(json.get("beat").getAsString() + (json.get("round").getAsInt() > 0 ? json.get("round").getAsString() : ""));
        }
    }

    /** Lets time pass until this beat (and round) runs. */
    private void until(FinaleClock clock, Beat beat, int round) {
        for (int i = 0; i < 20_000; i++) {
            step(clock);
            if (clock.beat() == beat && number(clock, "round") == round) return;
            now += 250;
        }
        fail("never came to " + beat + " " + round + ", but " + beats);
    }

    private static double number(FinaleClock clock, String name) { return clock.show().get(name).getAsDouble(); }

    @Test void withNobodyActingEveryBeatComesInOrderAndTheKeepersPushTheBar() {
        var clock = show(false);
        long began = now;
        until(clock, Beat.DONE, 0);
        assertEquals(List.of("doors", "gather", "keepers", "round1", "round2", "round3", "still", "ending", "party", "done"), beats);
        assertEquals(List.of("0"), marks, "a pushed bar tells no marks it did not earn");
        assertEquals(1, closed);
        assertTrue(clock.show().get("pushed").getAsBoolean());
        assertEquals(0, number(clock, "bar"));
        assertEquals(30 + 3 + 3 + 12 + 5 + 10, (now - began) / (double) MINUTE, 0.3);
        assertFalse(clock.over(now));
        assertTrue(clock.over(now + 5000));
    }

    @Test void aFastShowTakesAboutFourMinutes() {
        var clock = show(true);
        long began = now;
        until(clock, Beat.DONE, 0);
        assertEquals(10, beats.size());
        assertEquals(205, (now - began) / 1000.0, 5);
    }

    @Test void anEmptyBarStopsTheStarAtOnceInAnyRound() {
        for (int round = 1; round <= 3; round++) {
            beats.clear();
            marks.clear();
            var clock = show(false);
            until(clock, Beat.ROUND, round);
            clock.hit(player(1), 1e9, now);
            assertEquals(0, number(clock, "left"));
            assertEquals(Beat.ROUND, clock.beat(), "a hit never changes the beat by itself");
            assertFalse(clock.spark(player(2), now), "nothing is left to do");
            step(clock);
            assertEquals(Beat.STILL, clock.beat());
            assertFalse(clock.show().get("pushed").getAsBoolean());
            assertEquals(List.of("75", "50", "25", "0"), marks);
        }
    }

    @Test void eachMarkIsToldOnceAndWhatIsLeftNeverFallsBelowZero() {
        var clock = show(false);
        until(clock, Beat.ROUND, 1);
        double size = number(clock, "size");
        clock.hit(player(1), size * 0.2, now); step(clock);
        assertEquals(List.of(), marks);
        clock.hit(player(1), size * 0.1, now); step(clock); step(clock);
        assertEquals(List.of("75"), marks);
        clock.hit(player(1), size * 0.5, now); step(clock);
        assertEquals(List.of("75", "50", "25"), marks);
        for (double bad : new double[]{0, -5, Double.NaN, Double.POSITIVE_INFINITY}) clock.hit(player(1), bad, now);
        assertEquals(0.2, number(clock, "bar"), 1e-3);
    }

    @Test void theBarFitsOneFortyAndAHundredPeople() {
        var sizes = Map.of(1, 12 * 0.6 * 1700, 40, 12 * 0.6 * 20 * 1700, 100, 12 * 0.6 * (40 * 1700 + 10 * 1050));
        sizes.forEach((people, size) -> {
            var clock = show(false);
            until(clock, Beat.KEEPERS, 0);
            clock.present(players(people), now);
            until(clock, Beat.ROUND, 1);
            assertEquals(size, number(clock, "size"), 0.01, people + " people");
            assertEquals(1, number(clock, "bar"));
        });
    }

    @Test void theNextRoundIsMadeForThoseWhoActedAndTheBarKeepsItsShare() {
        var clock = show(false);
        until(clock, Beat.KEEPERS, 0);
        clock.present(players(100), now);
        until(clock, Beat.ROUND, 1);
        for (int n = 0; n < 40; n++) clock.hit(player(n), number(clock, "size") / 100, now);
        for (int n = 40; n < 60; n++) assertTrue(clock.spark(player(n), now));
        assertTrue(clock.spark(player(0), now));
        double share = number(clock, "left") / number(clock, "size");
        until(clock, Beat.ROUND, 2);
        assertEquals(8 * 0.6 * (40 * 1700 + 20 * 1050), number(clock, "size"), 0.01);
        assertEquals(share, number(clock, "left") / number(clock, "size"), 1e-9);
        assertEquals(40, number(clock, "fighters"));
        assertEquals(20, number(clock, "carriers"));
        until(clock, Beat.ROUND, 3);
        assertEquals(4 * 0.6 * 1700, number(clock, "size"), 0.01, "nobody acted: made for one");
        assertEquals(share, number(clock, "left") / number(clock, "size"), 1e-9);
    }

    @Test void whenPeopleLeaveTheBarShrinksAndKeepsItsShare() {
        var clock = show(false);
        until(clock, Beat.KEEPERS, 0);
        clock.present(players(40), now);
        until(clock, Beat.ROUND, 1);
        double full = number(clock, "size");
        clock.hit(player(1), full / 4, now);
        clock.present(players(20), now);
        assertEquals(full / 2, number(clock, "size"), 0.01);
        assertEquals(0.75, number(clock, "bar"), 1e-3);
        clock.present(players(80), now);
        assertEquals(full / 2, number(clock, "size"), 0.01, "it never grows within a round");
        clock.present(List.of(), now);
        assertEquals(full / 2, number(clock, "size"), 0.01, "an empty list is no news");
        for (int n = 30; n < 40; n++) clock.hit(player(n), 1, now);
        clock.present(players(1), now);
        assertEquals(7.2 * 6 * 1700, number(clock, "size"), 0.01, "who hit a moment ago is still here");
    }

    @Test void sparksNeedARoundAndAFewSeconds() {
        var clock = show(false);
        assertFalse(clock.spark(player(1), now));
        clock.hit(player(1), 100, now);
        assertEquals(List.of(), clock.takeJoined(), "nobody takes part before the first round");
        until(clock, Beat.ROUND, 1);
        double left = number(clock, "left");
        assertTrue(clock.spark(player(1), now));
        assertFalse(clock.spark(player(1), now + 7999));
        assertTrue(clock.spark(player(2), now + 1));
        assertTrue(clock.spark(player(1), now + 8000));
        assertEquals(left - 3 * 350, number(clock, "left"), 1e-9);
        assertEquals(List.of(player(1), player(2)), clock.takeJoined());
        clock.hit(player(1), 1, now);
        assertEquals(List.of(), clock.takeJoined(), "once each");
        assertEquals(1, number(clock, "fighters"));
        assertEquals(1, number(clock, "carriers"));
    }

    @Test void afterABreakItGoesOnAtTheStartOfTheSameBeatWithTheSameBar() {
        for (var beat : List.of(Beat.GATHER, Beat.KEEPERS, Beat.ROUND, Beat.STILL, Beat.ENDING, Beat.PARTY))
            for (int round = beat == Beat.ROUND ? 1 : 0; round <= (beat == Beat.ROUND ? 3 : 0); round++) {
                var clock = show(false);
                until(clock, Beat.ROUND, 1);
                clock.hit(player(1), number(clock, "size") * 0.4, now);
                clock.spark(player(2), now);
                if (beat.ordinal() < Beat.ROUND.ordinal()) clock = show(false);
                until(clock, beat, round);
                double bar = number(clock, "bar"), size = number(clock, "size");
                var saved = JsonParser.parseString(clock.save(now + 4000).toString()).getAsJsonObject();
                now += 4000 + 20 * MINUTE;
                assertTrue(FinaleClock.goesOn(saved, now));
                assertFalse(FinaleClock.goesOn(saved, now + 1), "after twenty minutes staff decide");
                beats.clear();
                marks.clear();
                closed = 0;
                var next = FinaleClock.resume(saved, 40, now);
                assertEquals(beat, next.beat());
                assertEquals(round, number(next, "round"));
                assertEquals(now, number(next, "since"));
                assertEquals(bar, number(next, "bar"), 1e-9);
                assertEquals(size, number(next, "size"), 1e-9);
                assertEquals("shattered", next.show().get("ending").getAsString());
                assertEquals(3, next.show().getAsJsonArray("lit").size());
                step(next);
                assertEquals(1, beats.size(), "the others hear where it goes on");
                assertFalse(marks.contains("75"), "told before the break");
                until(next, Beat.DONE, 0);
                assertEquals(0, closed, "the lamps are not closed again");
            }
    }

    @Test void aBreakBeforeTheStartLosesNothing() {
        var clock = show(false);
        var saved = clock.save(now);
        long start = clock.endsAt();
        now += 25 * MINUTE;
        assertTrue(FinaleClock.goesOn(saved, now));
        assertEquals(start, FinaleClock.resume(saved, 40, now).endsAt());
        now = start + MINUTE;
        assertEquals(now + 10 * MINUTE, FinaleClock.resume(saved, 40, now).endsAt(), "down at the start: ten minutes later");
        assertFalse(FinaleClock.goesOn(saved, start + FinaleClock.LATE_MILLIS));
    }

    @Test void aShowThatStaffStoppedNeverGoesOnByItself() {
        var clock = show(false);
        until(clock, Beat.ROUND, 2);
        var saved = clock.save(now);
        saved.addProperty("stopped", true);
        assertFalse(FinaleClock.goesOn(saved, now));
        clock.stop(now);
        step(clock);
        assertEquals("done", beats.get(beats.size() - 1));
        assertEquals(Beat.ROUND, FinaleClock.resume(saved, 40, now).beat());
    }

    @Test void restartBeginsAgainWithAFullBarAndTheSamePeople() {
        var clock = show(false);
        until(clock, Beat.ROUND, 1);
        clock.hit(player(1), number(clock, "size") * 0.6, now);
        until(clock, Beat.ROUND, 2);
        var next = FinaleClock.restart(clock.save(now), 40, now);
        marks.clear();
        beats.clear();
        until(next, Beat.ROUND, 1);
        assertEquals(List.of("gather", "keepers", "round1"), beats);
        assertEquals(1, number(next, "bar"));
        assertEquals(1, number(next, "fighters"));
        next.hit(player(1), number(next, "size") * 0.3, now);
        step(next);
        assertEquals(List.of("75"), marks);
        assertEquals(1, closed);
    }

    @Test void restartAtTheDoorsNeverClosesTheLampsEarly() {
        var clock = show(false);
        long start = clock.endsAt();
        var next = FinaleClock.restart(clock.save(now), 40, now + MINUTE);
        assertEquals(Beat.DOORS, next.beat());
        assertEquals(start, next.endsAt());
        now = start + MINUTE;
        next = FinaleClock.restart(clock.save(now), 40, now);
        assertEquals(now + 10 * MINUTE, next.endsAt());
        step(next);
        assertEquals(0, closed);
    }

    @Test void lampsThatCannotBeClosedKeepTheDoorsOpen() {
        var clock = show(true);
        now += 10_000;
        for (int i = 0; i < 3; i++) assertThrows(IllegalStateException.class, () -> clock.tick(now, () -> { throw new IllegalStateException("disk full"); }));
        assertEquals(Beat.DOORS, clock.beat());
        step(clock);
        assertEquals(Beat.GATHER, clock.beat());
    }

    @Test void onlyTheDoorsCanBeMoved() {
        var clock = show(false);
        long start = clock.endsAt();
        assertEquals(start + 15 * MINUTE, clock.move(15 * MINUTE, now));
        assertEquals(now, clock.move(-90 * MINUTE, now), "never into the past");
        step(clock);
        assertEquals(-1, clock.move(MINUTE, now));
    }

    @Test void theShowsAreDueOnSaturdayAndSunday() {
        var dates = SeasonDates.of(LocalDate.of(2027, 1, 4));
        long saturday = ZonedDateTime.of(2027, 3, 27, 19, 0, 0, 0, SeasonDates.ZONE).toInstant().toEpochMilli();
        long sunday = ZonedDateTime.of(2027, 3, 28, 14, 0, 0, 0, SeasonDates.ZONE).toInstant().toEpochMilli();
        assertNull(FinaleClock.due(dates, Set.of(), Map.of(), saturday - 30 * MINUTE - 1));
        var first = FinaleClock.due(dates, Set.of(), Map.of(), saturday - 30 * MINUTE);
        assertEquals("saturday", first.name());
        assertEquals(saturday, first.start().toEpochMilli());
        assertEquals(saturday + 70 * MINUTE, FinaleClock.due(dates, Set.of(), Map.of(), saturday + 60 * MINUTE).start().toEpochMilli(), "back late: ten minutes");
        assertNull(FinaleClock.due(dates, Set.of("saturday"), Map.of(), saturday));
        var second = FinaleClock.due(dates, Set.of("saturday"), Map.of(), sunday - 30 * MINUTE);
        assertEquals("sunday", second.name());
        assertEquals(sunday, second.start().toEpochMilli());
        assertEquals("sunday", FinaleClock.due(dates, Set.of(), Map.of(), sunday - MINUTE).name(), "a Saturday that was missed does not come on Sunday");
        assertNull(FinaleClock.due(dates, Set.of("saturday", "sunday"), Map.of(), sunday));
        assertNull(FinaleClock.next(dates, Set.of(), Map.of(), sunday + FinaleClock.LATE_MILLIS));
        assertNull(FinaleClock.due(dates, Set.of(), Map.of("saturday", saturday + 60 * MINUTE), saturday), "staff moved it");
        assertEquals(saturday - 60 * MINUTE, FinaleClock.due(dates, Set.of(), Map.of("saturday", saturday - 60 * MINUTE), saturday - 61 * MINUTE).start().toEpochMilli());
    }
}
