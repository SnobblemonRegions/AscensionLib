package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GarrisonTest {
    @Test void markersMapToRanksAndPatrols() {
        assertEquals(new Garrison.Marker(Garrison.Rank.GRUNT, false), Garrison.markerFor(1).orElseThrow());
        assertEquals(new Garrison.Marker(Garrison.Rank.LIEUTENANT, false), Garrison.markerFor(2).orElseThrow());
        assertEquals(new Garrison.Marker(Garrison.Rank.HEAD, false), Garrison.markerFor(3).orElseThrow());
        assertEquals(new Garrison.Marker(Garrison.Rank.LIEUTENANT, true), Garrison.markerFor(4).orElseThrow());
        assertEquals(new Garrison.Marker(Garrison.Rank.GRUNT, true), Garrison.markerFor(5).orElseThrow());
        for (int level : new int[] {0, 6, 8, 15}) assertTrue(Garrison.markerFor(level).isEmpty(), "level " + level + " is an ordinary light");
    }

    @Test void rankIdsRoundTripAndAreFrozen() {
        assertEquals("grunt", Garrison.Rank.GRUNT.id());
        assertEquals("lieutenant", Garrison.Rank.LIEUTENANT.id());
        assertEquals("head", Garrison.Rank.HEAD.id());
        for (var rank : Garrison.Rank.values()) assertEquals(rank, Garrison.Rank.fromId(rank.id()));
    }

    @Test void aTrainerSeesInFrontOfItAndNotBehind() {
        // yaw 0 faces south (+z)
        assertTrue(Garrison.notices(0, 0, 8, 0f, false));
        assertFalse(Garrison.notices(0, 0, -8, 0f, false), "behind it");
        assertFalse(Garrison.notices(8, 0, 0.5, 0f, false), "off to the side, outside the cone");
        // yaw 90 faces west (-x)
        assertTrue(Garrison.notices(-8, 0, 0, 90f, false));
        assertFalse(Garrison.notices(8, 0, 0, 90f, false));
        // yaw 180 faces north, yaw 270 faces east
        assertTrue(Garrison.notices(0, 0, -8, 180f, false));
        assertTrue(Garrison.notices(8, 0, 0, 270f, false));
    }

    @Test void theConeIsAboutOneHundredAndTenDegreesWide() {
        double r = 8;
        for (double deg : new double[] {0, 30, 50, -50}) {
            double a = Math.toRadians(deg);
            assertTrue(Garrison.notices(r * Math.sin(a), 0, r * Math.cos(a), 0f, false), deg + " degrees off its line is inside");
        }
        for (double deg : new double[] {60, -60, 90, 135}) {
            double a = Math.toRadians(deg);
            assertFalse(Garrison.notices(r * Math.sin(a), 0, r * Math.cos(a), 0f, false), deg + " degrees off its line is outside");
        }
    }

    @Test void rangeAndHeightLimitWhatIsSeen() {
        assertTrue(Garrison.notices(0, 0, 11.9, 0f, false));
        assertFalse(Garrison.notices(0, 0, 12.5, 0f, false));
        assertTrue(Garrison.notices(0, 0, 5.9, 0f, true), "a sneaking player is seen from half as far");
        assertFalse(Garrison.notices(0, 0, 8, 0f, true));
        assertFalse(Garrison.notices(0, 6, 4, 0f, false), "too far above");
        assertFalse(Garrison.notices(0, -6, 4, 0f, false), "too far below");
        assertTrue(Garrison.notices(0, 2, 4, 0f, false));
    }

    @Test void somebodyBesideATrainerIsNeverMissed() {
        for (float yaw : new float[] {0, 90, 180, 270}) assertTrue(Garrison.notices(0.5, 0, -1.0, yaw, true));
    }

    @Test void yawTowardFacesTheOffset() {
        assertEquals(0f, Garrison.yawToward(0, 5), 0.01f);
        assertEquals(90f, Garrison.yawToward(-5, 0), 0.01f);
        assertEquals(-90f, Garrison.yawToward(5, 0), 0.01f);
        assertEquals(180f, Math.abs(Garrison.yawToward(0, -5)), 0.01f);
        // what a trainer turns to must be a direction it then notices
        for (double[] off : new double[][] {{3, 4}, {-6, 2}, {1, -7}, {-5, -5}}) {
            float yaw = Garrison.yawToward(off[0], off[1]);
            assertTrue(Garrison.notices(off[0], 0, off[1], yaw, false));
        }
    }

    @Test void aChallengeRunsSurpriseChaseBattle() {
        assertEquals(Garrison.Step.WAIT, Garrison.next(0, 10, 0));
        assertEquals(Garrison.Step.WAIT, Garrison.next(Garrison.SURPRISE_TICKS - 1, 10, 0));
        assertEquals(Garrison.Step.CHASE, Garrison.next(Garrison.SURPRISE_TICKS, 10, 0));
        assertEquals(Garrison.Step.CHASE, Garrison.next(60, 8, 0));
        assertEquals(Garrison.Step.BATTLE, Garrison.next(60, 2.9, 0));
        assertEquals(Garrison.Step.BATTLE, Garrison.next(Garrison.SURPRISE_TICKS, 3.0, 0));
    }

    @Test void aTrainerThatCannotReachSquaresUpAndOneThatLosesYouGivesUp() {
        assertEquals(Garrison.Step.CHASE, Garrison.next(119, 6, 0));
        assertEquals(Garrison.Step.BATTLE, Garrison.next(120, 6, 0));
        assertEquals(Garrison.Step.CHASE, Garrison.next(120, 9, 0));
        assertEquals(Garrison.Step.GIVE_UP, Garrison.next(Garrison.MAX_CHASE_TICKS + 1, 9, 0));
        assertEquals(Garrison.Step.GIVE_UP, Garrison.next(40, 9, Garrison.MAX_BLIND_TICKS + 1));
        assertEquals(Garrison.Step.GIVE_UP, Garrison.next(40, Garrison.GIVE_UP_DISTANCE + 1, 0));
        assertEquals(Garrison.Step.CHASE, Garrison.next(40, 9, Garrison.MAX_BLIND_TICKS), "a short glance away is not losing you");
    }

    @Test void restAndTheHeadsOneRule() {
        assertTrue(Garrison.mayChallenge(Garrison.Rank.GRUNT, false, 0, false), "never fought: yes");
        assertFalse(Garrison.mayChallenge(Garrison.Rank.GRUNT, false, Garrison.REST_TICKS - 1, true), "just fought");
        assertTrue(Garrison.mayChallenge(Garrison.Rank.GRUNT, false, Garrison.REST_TICKS, true), "rested");
        assertTrue(Garrison.mayChallenge(Garrison.Rank.GRUNT, true, Garrison.REST_TICKS, true), "beating the head does not stop the guards");
        assertTrue(Garrison.mayChallenge(Garrison.Rank.HEAD, false, Garrison.REST_TICKS, true), "a head that beat you is rematch-able after a rest");
        assertFalse(Garrison.mayChallenge(Garrison.Rank.HEAD, true, 10_000_000L, true), "a head you beat never challenges you again");
    }

    @Test void patrolsWalkOutAndBack() {
        assertEquals(Garrison.PATROL_LENGTH, Garrison.patrolTarget(0, Garrison.PATROL_LENGTH));
        assertEquals(0, Garrison.patrolTarget(1, Garrison.PATROL_LENGTH));
        assertEquals(5, Garrison.patrolTarget(2, 5));
        assertEquals(0, Garrison.patrolTarget(3, 5));
    }

    @Test
    void aFightIsFollowedByABreather() {
        assertFalse(Garrison.breathing(null, 500));
        assertTrue(Garrison.breathing(500L, 500));
        assertTrue(Garrison.breathing(500L, 500 + Garrison.BREATHER_TICKS - 1));
        assertFalse(Garrison.breathing(500L, 500 + Garrison.BREATHER_TICKS));
        assertFalse(Garrison.breathing(500L, 20), "a clock that went back must not make a player untouchable");
    }

    @Test
    void trainersInOnePlaceHaveDifferentNamesWhileTheyLast() {
        var names = java.util.List.of("Osei", "Petrov", "Nakai");
        var taken = new java.util.HashSet<String>();
        for (int i = 0; i < 3; i++) assertTrue(taken.add(Garrison.unusedName(names, taken, 7 * i - 3)));
        assertTrue(names.contains(Garrison.unusedName(names, taken, -9)));
    }

    @Test
    void nobodyIsChallengedWhileTheirGameIsStillLoading() {
        assertFalse(Garrison.settledIn(0, false));
        assertFalse(Garrison.settledIn(Garrison.ARRIVAL_TICKS - 1, true));
        assertFalse(Garrison.settledIn(100 * Garrison.ARRIVAL_TICKS, false), "a client that loads for minutes must be safe as well");
        assertTrue(Garrison.settledIn(Garrison.ARRIVAL_TICKS, true));
    }

    @Test
    void monstersLeaveAPlayerAloneOnlyDuringTheBattleAndNearTheTrainer() {
        assertTrue(Garrison.sheltered(true, 5));
        assertTrue(Garrison.sheltered(true, Garrison.SHELTER_RANGE));
        assertFalse(Garrison.sheltered(true, Garrison.SHELTER_RANGE + 1), "a battle left open must not protect a walk through the Nether");
        assertFalse(Garrison.sheltered(false, 5));
    }
}
