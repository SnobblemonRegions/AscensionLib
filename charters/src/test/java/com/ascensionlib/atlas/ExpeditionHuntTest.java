package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpeditionHuntTest {
    @Test void everyWildIsBetweenLevelFiftyAndAHundred() {
        var random = new Random(2);
        var seen = new HashSet<Integer>();
        for (int i = 0; i < 5000; i++) seen.add(ExpeditionHunt.level(random));
        assertEquals(51, seen.size());
        assertEquals(50, java.util.Collections.min(seen));
        assertEquals(100, java.util.Collections.max(seen));
    }

    @Test void halfTiersAreACoinTossAndStayInRange() {
        var random = new Random(1);
        var seen = new HashSet<Integer>();
        for (int i = 0; i < 100; i++) {
            assertEquals(1, ExpeditionHunt.tier(2, random));
            assertEquals(5, ExpeditionHunt.tier(10, random));
            seen.add(ExpeditionHunt.tier(5, random));
        }
        assertEquals(java.util.Set.of(2, 3), seen);
        assertEquals(1, ExpeditionHunt.tier(0, random));
        assertEquals(10, ExpeditionHunt.tier(99, random));
    }

    @Test void noMoreCatchesThanTheCharterAllowsHoweverManyBallsAreInTheAir() {
        var catches = new ExpeditionHunt.Catches(2);
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var third = UUID.randomUUID();
        assertTrue(catches.reserve(first));
        assertFalse(catches.reserve(first), "one ball, one catch");
        assertTrue(catches.reserve(second));
        assertTrue(catches.spent());
        assertFalse(catches.reserve(third), "both catches are already in the air");
        catches.release(second);                                                   // it vanished without capturing
        assertFalse(catches.spent());
        assertTrue(catches.commit(first));
        assertFalse(catches.commit(first), "counted once");
        assertFalse(catches.commit(third), "a ball with no reservation is not a catch of this run");
        assertTrue(catches.reserve(third));
        assertTrue(catches.commit(third));
        assertEquals(2, catches.caught());
        assertTrue(catches.spent());
        assertFalse(catches.reserve(UUID.randomUUID()));
    }

    @Test void everyThrowCountsAgainstFewBallsAndAnUncountedBallCatchesNothing() {
        var balls = new ExpeditionHunt.Balls(2);
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var third = UUID.randomUUID();
        assertTrue(balls.launch(first));
        assertFalse(balls.launch(first), "a ball loaded again is not a second throw");
        assertEquals(1, balls.left());
        assertTrue(balls.launch(second));
        assertTrue(balls.spent());
        assertFalse(balls.launch(third));
        assertTrue(balls.counted(first));
        assertFalse(balls.counted(third));

        var unlimited = new ExpeditionHunt.Balls(0);
        for (int i = 0; i < 100; i++) assertTrue(unlimited.launch(UUID.randomUUID()));
        assertFalse(unlimited.spent());
        assertTrue(unlimited.counted(third));
    }

    @Test void aBlindRunLimitsOrPricesScouting() {
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();
        var limited = new ExpeditionHunt.Scouts(1, 1);
        assertEquals(1, limited.cost(one));
        limited.revealed(one);
        assertEquals(1, limited.cost(one), "one already scouted stays allowed");
        assertEquals(0, limited.cost(two), "no more wilds");
        assertEquals(0, new ExpeditionHunt.Scouts(0, 1).cost(one), "No Scouters");
        var dear = new ExpeditionHunt.Scouts(-1, 2);
        for (int i = 0; i < 20; i++) {
            var wild = UUID.randomUUID();
            assertEquals(2, dear.cost(wild));
            dear.revealed(wild);
        }
    }

    @Test void aSkittishWildsTurnsAddUpOverEveryBattle() {
        var turns = new ExpeditionHunt.Turns();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        assertEquals(0, turns.played(first, 0), "before the first turn");
        assertEquals(0, turns.played(first, 1));
        assertEquals(2, turns.played(first, 3));
        assertEquals(2, turns.played(first, 3), "asking again adds nothing");
        assertEquals(2, turns.played(second, 1), "a new battle does not start the count again");
        assertEquals(4, turns.played(second, 3));
    }

    @Test void aMissedBallOutsideBattleIsOneOfASkittishWildsTurns() {
        var turns = new ExpeditionHunt.Turns();
        var battle = UUID.randomUUID();
        assertEquals(1, turns.miss(), "before any battle");
        assertEquals(3, turns.played(battle, 3), "two played out in battle, one missed ball");
        assertEquals(4, turns.miss());
        assertEquals(4, turns.played(battle, 3), "the battle's own count does not lose the misses");
    }

    @Test void theCompassReadsNorthUpTheMap() {
        assertEquals("north", ExpeditionHunt.compass(0, -100));
        assertEquals("north-east", ExpeditionHunt.compass(100, -100));
        assertEquals("west", ExpeditionHunt.compass(-100, 5));
        assertEquals("south", ExpeditionHunt.compass(0, 100));
    }

    @Test void oneMoreCatchIsOneMoreAndARestStartsAWildsPatienceAgain() {
        var catches = new ExpeditionHunt.Catches(1);
        var ball = UUID.randomUUID();
        assertTrue(catches.reserve(ball) && catches.commit(ball) && catches.spent());
        catches.more();
        assertFalse(catches.spent());
        var turns = new ExpeditionHunt.Turns();
        var battle = UUID.randomUUID();
        assertEquals(4, turns.played(battle, 5));
        turns.miss();
        turns.clear();
        assertEquals(0, turns.played(battle, 5));
        assertEquals(2, turns.played(battle, 7));
    }

    @Test void everyIslandHasAName() {
        for (var roster : ExpeditionLayout.ROSTERS.values()) {
            for (var island : roster.others()) assertTrue(ExpeditionHunt.ISLAND_NAMES.containsKey(island), island);
            assertTrue(ExpeditionHunt.ISLAND_NAMES.containsKey(roster.finale()));
        }
    }

    @Test void theQuarryFloorIsRareOnATierOneCharterAndEpicAbove() {
        assertEquals(com.cobbleascend.domain.Rarity.RARE, ExpeditionHunt.quarryFloor(1));
        assertEquals(com.cobbleascend.domain.Rarity.EPIC, ExpeditionHunt.quarryFloor(2));
        assertEquals(com.cobbleascend.domain.Rarity.EPIC, ExpeditionHunt.quarryFloor(3));
    }

    @Test void theGemOverTheQuarryHasTheColourOfItsFloor() {
        var rare = ExpeditionMarks.gemColour(com.cobbleascend.domain.Rarity.RARE);
        var epic = ExpeditionMarks.gemColour(com.cobbleascend.domain.Rarity.EPIC);
        org.junit.jupiter.api.Assertions.assertTrue(rare.z > rare.x, "Rare is blue");
        org.junit.jupiter.api.Assertions.assertTrue(epic.x > 0.5f && epic.z > 0.9f, "Epic is purple");
        org.junit.jupiter.api.Assertions.assertNotEquals(rare, epic);
    }
}
