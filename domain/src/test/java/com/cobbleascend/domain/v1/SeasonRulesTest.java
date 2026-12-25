package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.SeasonDates.Phase;
import com.cobbleascend.domain.v1.SeasonRules.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class SeasonRulesTest {
    private static final SeasonDates DATES = SeasonDates.of(LocalDate.of(2027, 1, 4));             // a Monday

    private static Instant ny(int month, int day, int hour, int minute) {
        return ZonedDateTime.of(2027, month, day, hour, minute, 0, 0, SeasonDates.ZONE).toInstant();
    }

    @Test void theBoardHasFortyChallengesAndTenOpenInWeekFive() {
        assertEquals(40, SeasonRules.CHALLENGES.size());
        var second = SeasonRules.CHALLENGES.stream().filter(c -> c.wave() == 2).map(Challenge::id).sorted().toList();
        assertEquals(List.of("beacon_supplies", "fire_raids_25", "fire_underdog", "hours_traits", "moon_berries", "moon_hatch", "stars_crown", "stars_make",
                "winter_high_low", "winter_ride"), second);
        for (var challenge : SeasonRules.CHALLENGES) {
            assertTrue(SeasonRules.GROUPS.contains(challenge.group()), challenge.id());
            assertEquals(challenge.wave() == 1, SeasonRules.counts(challenge, 4));
            assertTrue(SeasonRules.counts(challenge, 5));
        }
        assertEquals(3, SeasonRules.challenge("stars_torn").orElseThrow().opensWeek());
        assertTrue(SeasonRules.challenge("nothing").isEmpty());
    }

    @Test void aDayHoldsTwentyAndEverySourceHasItsOwnLimit() {
        assertEquals(5, SeasonRules.given(Light.CATCH, 9, 0, 5, 0));
        assertEquals(1, SeasonRules.given(Light.CATCH, 9, 4, 9, 0));
        assertEquals(10, SeasonRules.given(Light.BADGE, 2, 0, 10, 0));
        assertEquals(0, SeasonRules.given(Light.RAID, 1, 0, 20, 76));
        assertEquals(3, SeasonRules.given(Light.RAID, 1, 0, 20, 77));
        assertEquals(0, SeasonRules.given(Light.RAID, 1, 0, 30, 77));
        assertEquals(0, SeasonRules.given(Light.RAID, 1, 12, 0, 0));
        assertEquals(5, SeasonRules.given(Light.CATCH, Integer.MAX_VALUE, 0, 0, 0));
    }

    @Test void goalsFollowTheFormula() {
        assertEquals(30 * 40 * 2, SeasonRules.firstGoal(20));
        assertEquals(12 * 40 * 2, SeasonRules.firstGoal(8));
        assertEquals(1, SeasonRules.firstGoal(0));
        assertEquals(262, SeasonRules.laterGoal(SeasonRules.LAMPS.get(1), List.of(60, 40, 100, 40), 1.31));  // 100 counts as 60: 200 / 2 x 1.31 x 2
        assertEquals(131, SeasonRules.laterGoal(SeasonRules.LAMPS.get(3), List.of(60, 40, 60, 40), 1.31));   // one week
        assertEquals(1, SeasonRules.laterGoal(SeasonRules.LAMPS.get(1), List.of(), 1.31));
        assertEquals(List.of(2, 2, 2, 1, 2, 2), SeasonRules.LAMPS.stream().map(Lamp::weeks).toList());
    }

    @Test void paceComparesWithTheEvenShare() {
        var lamp = SeasonRules.LAMPS.get(1);
        assertEquals(Pace.WAITING, SeasonRules.pace(lamp, 0, 0, false, 10));
        assertEquals(Pace.LIT, SeasonRules.pace(lamp, 100, 100, true, 30));
        assertEquals(Pace.AHEAD, SeasonRules.pace(lamp, 100, 60, false, 21));
        assertEquals(Pace.CLOSE, SeasonRules.pace(lamp, 100, 50, false, 21));
        assertEquals(Pace.BEHIND, SeasonRules.pace(lamp, 100, 40, false, 21));
        assertEquals(Pace.BEHIND, SeasonRules.pace(lamp, 100, 99, false, 28.5));
        assertEquals(Ending.CAUGHT, Ending.of(6));
        assertEquals(Ending.SHATTERED, Ending.of(5));
    }

    @Test void chaptersOpenWithTheirLampOrOnTheLastDate() {
        var one = SeasonRules.chapter("chapter1").orElseThrow();
        assertFalse(SeasonRules.opens(one, false, 13));
        assertTrue(SeasonRules.opens(one, true, 8));
        assertTrue(SeasonRules.opens(one, false, 14));
        assertTrue(SeasonRules.opens(SeasonRules.chapter("prologue").orElseThrow(), false, 0));
        assertEquals(72, SeasonRules.chapter("chapter6").orElseThrow().lastDay());
    }

    @Test void theCalendarTurnsAtTheOpeningHourAcrossSummerTime() {
        assertEquals(Phase.BEFORE, DATES.phase(ny(1, 4, 18, 59)));
        assertEquals(Phase.RUNNING, DATES.phase(ny(1, 4, 19, 0)));
        assertEquals(0, DATES.day(ny(1, 5, 18, 59)));
        assertEquals(1, DATES.week(ny(1, 11, 18, 59)));
        assertEquals(2, DATES.week(ny(1, 11, 19, 0)));
        // summer time begins on 14 March 2027, the last Sunday of week 10
        assertEquals(10, DATES.week(ny(3, 15, 18, 59)));
        assertEquals(11, DATES.week(ny(3, 15, 19, 0)));
        assertEquals(ny(3, 15, 18, 0), DATES.lastMeteor());
        assertFalse(DATES.meteorsStopped(ny(3, 15, 18, 0)));
        assertTrue(DATES.meteorsStopped(ny(3, 15, 18, 1)));
        assertEquals(Phase.QUIET, DATES.phase(ny(3, 16, 12, 0)));
        assertEquals(ny(3, 27, 19, 0), DATES.finale());
        assertEquals(Phase.QUIET, DATES.phase(ny(3, 26, 23, 59)));
        assertEquals(Phase.FINALE, DATES.phase(ny(3, 27, 0, 0)));
        assertTrue(DATES.finaleDay(ny(3, 27, 23, 59)));
        assertFalse(DATES.finaleDay(ny(3, 28, 0, 0)));
        assertFalse(DATES.finaleDay(ny(3, 26, 20, 30)));                                         // already Saturday in UTC
        assertFalse(DATES.at(ny(3, 27, 18, 59), 1.31).lampsClosed());
        assertTrue(DATES.at(ny(3, 27, 19, 0), 1.31).lampsClosed());
        assertEquals(ny(3, 28, 0, 0), DATES.replay());
        assertEquals(ny(3, 28, 14, 0), DATES.secondShow());
        assertEquals(ny(3, 28, 20, 0), DATES.hook());
        assertEquals(Phase.AFTER, DATES.phase(ny(3, 29, 19, 0)));
        assertEquals(13, DATES.week(ny(3, 29, 19, 0)));
    }

    @Test void lightDaysAreUtcDaysFromTheOpening() {
        assertEquals(0, DATES.lightDay(ny(1, 4, 19, 0)));
        assertEquals(0, DATES.lightDay(ny(1, 5, 18, 59)));
        assertEquals(1, DATES.lightDay(ny(1, 5, 19, 0)));
        assertEquals(69, DATES.lightDay(ny(3, 15, 19, 30)));                                     // summer time: the week turns an hour before the UTC day
        assertEquals(70, DATES.lightDay(ny(3, 15, 20, 0)));
        var summer = SeasonDates.of(LocalDate.of(2027, 6, 7));
        assertEquals(0, summer.lightDay(ny(6, 7, 19, 30)));
        assertEquals(0, summer.lightDay(ny(6, 8, 19, 30)));
        assertEquals(1, summer.lightDay(ny(6, 8, 20, 30)));
    }

    @Test void aFirstDayCanBeFoundForAnyDayOfTheSeason() {
        for (int hour : new int[] {3, 18, 19, 23})
            for (int day : new int[] {0, 7, 70, 82}) {
                var now = ny(2, 10, hour, 30);
                assertEquals(day, SeasonDates.of(SeasonDates.firstDayFor(now, day)).day(now));
            }
        assertEquals(7.5, DATES.at(ny(1, 12, 7, 0), 1).dayPart(), 1e-9);
    }
}
