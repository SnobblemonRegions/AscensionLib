package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.DailyGoal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** What the board and /ascend research goal say about the day's goal. */
class ResearchGoalTest {
    private static final long NOW = Instant.parse("2026-12-15T12:00:00Z").toEpochMilli();

    @Test
    void aGoalInProgressShowsProgressSpotlightAndThePrize() {
        var lines = ResearchGoal.lines(new DailyGoal.State(1, 30, 12, "gible", false, "", 0), NOW);
        assertEquals("Today's goal: 12 / 30 studies (40%)", lines.get(0));
        assertEquals("Spotlight: Gible (counts double)", lines.get(1));
        assertTrue(lines.get(2).startsWith("Prize: 3x shiny"), lines.get(2));
        assertEquals(3, lines.size());
    }

    @Test
    void aFilledGoalShowsTheBoostAndWhenItEnds() {
        var until = Instant.parse("2026-12-16T09:30:00Z").toEpochMilli();
        var lines = ResearchGoal.lines(new DailyGoal.State(1, 30, 31, "gible", true, "eevee", until), NOW);
        assertEquals("Boost: wild Eevee 3x shiny till 09:30 UTC", lines.get(2));
    }

    @Test
    void anEndedBoostIsNotShownAndNoSpotlightLeavesOutItsLine() {
        var lines = ResearchGoal.lines(new DailyGoal.State(1, 30, 31, "", true, "eevee", NOW - 1), NOW);
        assertEquals(2, lines.size());
        assertTrue(lines.get(1).startsWith("Prize:"), lines.get(1));
    }
}
