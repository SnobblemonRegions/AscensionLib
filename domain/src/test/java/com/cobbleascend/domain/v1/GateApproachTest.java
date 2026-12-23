package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GateApproachTest {
    /** The given heights from the gate outwards; the last one goes on to the end. */
    private static int[] land(int... heights) {
        int[] ground = new int[GateApproach.LENGTH + 2];
        for (int out = 1; out < ground.length; out++) ground[out] = heights[Math.min(out, heights.length) - 1];
        return ground;
    }

    @Test
    void levelOrGentlyRollingLandNeedsNoSteps() {
        assertEquals(0, GateApproach.plan(land(0)).length);
        assertEquals(0, GateApproach.plan(land(1, 1, 2, 3, 3, 2)).length);
        assertEquals(0, GateApproach.plan(land(0, -1, -2, -3, -4, -5, -6)).length);
    }

    @Test
    void stepsGoDownToLowerLand() {
        assertArrayEquals(new int[] {0, -1, -2, -3, -4}, GateApproach.plan(land(-3, -3, -3, -4)));
        assertEquals(18, GateApproach.plan(land(-17)).length);
    }

    @Test
    void stepsClimbThroughABank() {
        assertArrayEquals(new int[] {0, 1, 2, 3}, GateApproach.plan(land(3)));
        int[] steep = GateApproach.plan(land(13, 15, 16, 18, 19, 19, 20));
        assertEquals(20, steep[steep.length - 1]);
    }

    @Test
    void landThatCannotBeReachedIsLeftAlone() {
        assertEquals(0, GateApproach.plan(land(-GateApproach.LENGTH)).length);
        assertEquals(0, GateApproach.plan(land(30)).length);
    }

    @Test
    void theStepsAreWalkableAndPlanningAgainAddsNothing() {
        var random = new Random(7);
        int planned = 0;
        for (int round = 0; round < 2000; round++) {
            int[] ground = new int[GateApproach.LENGTH + 2];
            int height = random.nextInt(25) - 14;
            for (int out = 1; out < ground.length; out++) ground[out] = height += random.nextInt(5) - 2;
            int[] steps = GateApproach.plan(ground);
            if (steps.length == 0) continue;
            planned++;
            assertEquals(0, steps[0]);
            for (int i = 1; i < steps.length; i++) assertTrue(Math.abs(steps[i] - steps[i - 1]) <= 1, () -> Arrays.toString(steps));
            assertEquals(ground[steps.length], steps[steps.length - 1]);
            assertTrue(Math.abs(ground[steps.length + 1] - steps[steps.length - 1]) <= 1);
            for (int i = 0; i < steps.length; i++) ground[i + 1] = steps[i];
            if (steps.length >= 6) assertEquals(0, GateApproach.plan(ground).length);
        }
        assertTrue(planned > 500, "only " + planned + " rounds had steps");
    }

    @Test
    void refusesTheWrongNumberOfHeights() {
        assertThrows(IllegalArgumentException.class, () -> GateApproach.plan(new int[5]));
    }
}
