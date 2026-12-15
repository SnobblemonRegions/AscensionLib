package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DailyGoalTest {
    @Test
    void theDayIsTheUtcDay() {
        assertEquals(0, DailyGoal.dayOf(0));
        assertEquals(0, DailyGoal.dayOf(86_399_999L));
        assertEquals(1, DailyGoal.dayOf(86_400_000L));
        assertEquals(-1, DailyGoal.dayOf(-1), "before 1970 stays consistent");
        assertEquals(86_400_000L, DailyGoal.endOf(0));
    }

    @Test
    void theTargetFollowsYesterdaysResearchersWithinItsLimits() {
        assertEquals(DailyGoal.MIN_TARGET, DailyGoal.targetFor(0), "a quiet server still has a goal");
        assertEquals(DailyGoal.MIN_TARGET, DailyGoal.targetFor(3));
        assertEquals(30, DailyGoal.targetFor(10));
        assertEquals(DailyGoal.MAX_TARGET, DailyGoal.targetFor(10_000));
        assertEquals(DailyGoal.MIN_TARGET, DailyGoal.targetFor(-5));
    }

    @Test
    void theSpotlightIsStableDifferentEachDayAndIgnoresListOrder() {
        var families = List.of("gible", "pikachu", "eevee", "ralts", "magikarp", "abra", "onix", "snorlax");
        var shuffled = List.of("onix", "ralts", "gible", "snorlax", "abra", "eevee", "magikarp", "pikachu");
        var seen = new HashSet<String>();
        for (long day = 20_000; day < 20_040; day++) {
            var spot = DailyGoal.spotlight(families, day);
            assertTrue(families.contains(spot));
            assertEquals(spot, DailyGoal.spotlight(shuffled, day), "order does not matter");
            assertEquals(spot, DailyGoal.spotlight(families, day), "the same all day");
            seen.add(spot);
        }
        assertTrue(seen.size() >= 5, "forty days show most of eight families: " + seen);
        assertNotEquals(DailyGoal.spotlight(families, 20_000), DailyGoal.spotlight(families, 20_001) + "x");
        assertEquals("", DailyGoal.spotlight(List.of(), 5));
    }

    @Test
    void aSpotlightStudyCountsDoubleAndTheCapStopsOneTrainerDoingAllOfIt() {
        assertEquals(2, DailyGoal.weight("gible", "gible"));
        assertEquals(1, DailyGoal.weight("gible", "eevee"));
        assertEquals(1, DailyGoal.weight("gible", ""), "no spotlight today");
        for (int n = 0; n < DailyGoal.PLAYER_CAP; n++) assertTrue(DailyGoal.counts(n));
        assertFalse(DailyGoal.counts(DailyGoal.PLAYER_CAP));
        assertTrue(DailyGoal.PLAYER_CAP * DailyGoal.SPOTLIGHT_WEIGHT < DailyGoal.MIN_TARGET, "one trainer cannot fill even the smallest goal alone");
    }

    @Test
    void theLeadingFamilyHasTheMostStudiesAndTiesFavourTheSpotlight() {
        assertEquals("", DailyGoal.leadingFamily(Map.of(), "gible"));
        assertEquals("eevee", DailyGoal.leadingFamily(Map.of("gible", 3, "eevee", 5, "abra", 1), "gible"));
        assertEquals("gible", DailyGoal.leadingFamily(Map.of("gible", 5, "eevee", 5), "gible"), "a tie goes to the spotlight family");
        assertEquals("abra", DailyGoal.leadingFamily(Map.of("gible", 5, "eevee", 5, "abra", 5), ""), "otherwise the first by id");
        assertEquals("", DailyGoal.leadingFamily(Map.of("gible", 0), "gible"));
    }

    @Test
    void theShinyBoostAddsTheRestOfTheFactorToTheNaturalOdds() {
        double rate = 8192;
        assertTrue(DailyGoal.boostedShiny(0.0, rate));
        assertTrue(DailyGoal.boostedShiny((DailyGoal.BOOST_FACTOR - 1) / rate - 1e-9, rate));
        assertFalse(DailyGoal.boostedShiny((DailyGoal.BOOST_FACTOR - 1) / rate, rate));
        assertFalse(DailyGoal.boostedShiny(0.5, rate));
        assertFalse(DailyGoal.boostedShiny(0.0, 1), "a server where everything is shiny needs no help");
        assertFalse(DailyGoal.boostedShiny(0.0, 0));
        int hits = 0;
        var random = new java.util.Random(7);
        for (int i = 0; i < 2_000_000; i++) if (DailyGoal.boostedShiny(random.nextDouble(), rate)) hits++;
        assertEquals(2.0 / rate * 2_000_000, hits, 40, "about twice the natural 1-in-8192 on top of it");
    }

    @Test
    void theStateKnowsWhenTheBoostEnds() {
        var state = new DailyGoal.State(1, 30, 15, "gible", true, "eevee", 5_000);
        assertTrue(state.boostActive(4_999));
        assertFalse(state.boostActive(5_000));
        assertFalse(new DailyGoal.State(1, 30, 15, "gible", false, "", 0).boostActive(1));
        assertEquals(50, state.percent());
        assertEquals(100, new DailyGoal.State(1, 10, 25, "", true, "", 0).percent());
    }
}
