package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpeditionHuntTest {
    @Test void wildsAreSpreadOverTheIslandsAndNeverShareAPlace() {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) wildsSpread(type);
    }

    private static void wildsSpread(String type) {
        var spots = ExpeditionHunt.spots(type);
        int places = spots.values().stream().mapToInt(java.util.List::size).sum();
        for (long seed = 0; seed < 300; seed++) {
            var layout = ExpeditionLayout.of(seed, type);
            for (int count : new int[] {0, 14, 20, 50, places + 30}) {
                var plan = ExpeditionHunt.plan(layout, spots, count, new Random(seed));
                assertEquals(Math.min(count, places), plan.size());
                assertEquals(plan.size(), new HashSet<>(plan).size(), "two wilds on one place");
                var perIsland = new java.util.HashMap<ExpeditionLayout.Cell, Integer>();
                for (var spot : plan) {
                    var cell = new ExpeditionLayout.Cell(Math.round(spot.x() / (float) AtlasExpedition.SPACING),
                            Math.round(spot.z() / (float) AtlasExpedition.SPACING));
                    assertTrue(Math.abs(spot.x() - cell.x() * AtlasExpedition.SPACING) <= 24
                            && Math.abs(spot.z() - cell.z() * AtlasExpedition.SPACING) <= 24, "off its island: " + spot);
                    perIsland.merge(cell, 1, Integer::sum);
                }
                assertFalse(perIsland.containsKey(new ExpeditionLayout.Cell(0, 0)), "nothing waits at the camp");
                if (count == 14) assertEquals(14, perIsland.size(), "one on each island before any has two");
            }
        }
    }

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

    @Test void aTrailHasThreeTracksOnDifferentIslandsAndADenFarFromTheCamp() {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) trailChecked(type);
    }

    private static void trailChecked(String type) {
        var spots = ExpeditionHunt.spots(type);
        for (long seed = 0; seed < 300; seed++) {
            var layout = ExpeditionLayout.of(seed, type);
            var random = new Random(seed);
            var taken = ExpeditionHunt.plan(layout, spots, 30, random);
            var trail = ExpeditionHunt.trail(layout, spots, taken, random);
            assertEquals(ExpeditionHunt.TRACKS, trail.tracks().size());
            var islands = new HashSet<String>();
            for (var track : trail.tracks()) {
                assertTrue(islands.add(track.island()), "two tracks on one island");
                assertFalse(track.island().equals(ExpeditionLayout.CAMP), "a track at the camp");
                assertFalse(track.island().equals(trail.denIsland()), "a track on the Quarry's island");
                assertFalse(taken.contains(track.at()), "a track under a wild's feet: " + track.at());
            }
            assertFalse(trail.denIsland().equals(ExpeditionLayout.CAMP));
            assertFalse(taken.contains(trail.den()), "the Quarry on a wild's place");
            var far = ExpeditionLayout.distances(new ExpeditionLayout.Cell(0, 0), layout.bridges());
            int furthest = far.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
            var cell = layout.islands().stream().filter(p -> p.island().equals(trail.denIsland())).findFirst().orElseThrow().cell();
            assertTrue(far.get(cell) >= Math.max(2, furthest - 1), "the den is " + far.get(cell) + " bridges out of " + furthest);
            var placed = layout.islands().stream().filter(p -> p.island().equals(trail.denIsland())).findFirst().orElseThrow();
            assertTrue(ExpeditionHunt.placedSpots(placed, spots).contains(trail.den()), "the den is on a known place of its island");
        }
    }

    @Test void aTrailIsTheSameForTheSameSeed() {
        var spots = ExpeditionHunt.spots("grass");
        var layout = ExpeditionLayout.of(5);
        var a = ExpeditionHunt.trail(layout, spots, java.util.List.of(), new Random(9));
        var b = ExpeditionHunt.trail(layout, spots, java.util.List.of(), new Random(9));
        assertEquals(a, b);
    }

    @Test void theThreeCluesNameTheLettersTheWayAndTheIsland() {
        var trail = new ExpeditionHunt.Trail(java.util.List.of(), "hollow_log", new ExpeditionHunt.Spot(100, 2, -100));
        assertEquals("Its name begins with G and is 6 letters long.", ExpeditionHunt.clue(0, "Gligar", trail));
        assertEquals("It waits far to the north-east, about 140 blocks from camp.", ExpeditionHunt.clue(1, "Gligar", trail));
        assertEquals("It waits on the Hollow Log.", ExpeditionHunt.clue(2, "Gligar", trail));
        assertEquals("north", ExpeditionHunt.compass(0, -50));
        assertEquals("east", ExpeditionHunt.compass(50, 0));
        assertEquals("south-west", ExpeditionHunt.compass(-30, 30));
        assertEquals("north-west", ExpeditionHunt.compass(-40, -45));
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
        var rare = ExpeditionWilds.gemColour(com.cobbleascend.domain.Rarity.RARE);
        var epic = ExpeditionWilds.gemColour(com.cobbleascend.domain.Rarity.EPIC);
        org.junit.jupiter.api.Assertions.assertTrue(rare.z > rare.x, "Rare is blue");
        org.junit.jupiter.api.Assertions.assertTrue(epic.x > 0.5f && epic.z > 0.9f, "Epic is purple");
        org.junit.jupiter.api.Assertions.assertNotEquals(rare, epic);
    }
}
