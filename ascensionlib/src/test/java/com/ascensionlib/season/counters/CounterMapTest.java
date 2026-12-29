package com.ascensionlib.season.counters;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.season.counters.ChapterTasks.*;
import com.cobbleascend.store.Kind;
import com.cobbleascend.store.SeasonFact;
import com.cobbleascend.store.SeasonTick;
import java.util.*;
import org.junit.jupiter.api.Test;

class CounterMapTest {
    private static final UUID ANN = new UUID(1, 1), OP = UUID.nameUUIDFromBytes(new byte[] {1});

    private static List<String> targets(List<SeasonTick> ticks) { return ticks.stream().map(SeasonTick::target).toList(); }

    private static List<String> store(Kind kind, String detail) { return store(kind, detail, OP); }

    private static List<String> store(Kind kind, String detail, UUID op) { return targets(StoreCounts.map(new SeasonFact(kind, ANN, op, null, detail))); }

    @Test void reportsFromOtherModsBecomeChallengesAndLight() {
        assertEquals(List.of("fire_floors", "light:floor"), targets(CounterMap.map(ANN, "tower_floor", "fire/1/2027-01-05", 1)));
        assertEquals(List.of("fire_tower_tops"), targets(CounterMap.map(ANN, "tower_top", "fire", 1)));
        assertEquals(List.of("beacon_shared", "light:boss"), targets(CounterMap.map(ANN, "shared_boss", "b", 1)));
        assertEquals(List.of("stars_crater"), targets(CounterMap.map(ANN, "meteor_boss", "b", 1)), "its light came with shared_boss");
        assertEquals(List.of("fire_raids_5", "fire_raids_25", "light:raid"), targets(CounterMap.map(ANN, "raid", "r", 1)));
        assertEquals(List.of("beacon_together"), targets(CounterMap.map(ANN, "raid_together", "r", 1)));
        assertEquals(List.of("stars_torn", "light:charter"), targets(CounterMap.map(ANN, "torn_finish", "1", 1)));
    }

    @Test void nobodyCanNameAChallengeOrLightDirectly() {
        for (var name : List.of("light:catch", "moon_species_50", "", "nonsense")) assertTrue(CounterMap.map(ANN, name, "x", 1).isEmpty());
        assertTrue(CounterMap.map(ANN, "raid", "r", 0).isEmpty());
        assertTrue(CounterMap.map(ANN, "raid", "r", -5).isEmpty());
        assertTrue(CounterMap.map(null, "raid", "r", 1).isEmpty());
    }

    @Test void everythingSavedAtOnceHasAMarkSoATryAgainIsSafe() {
        for (var counter : List.of("tower_floor", "tower_top", "shared_boss", "meteor_boss", "raid", "raid_together", "torn_finish", "prestige", "hub_mark", "supply"))
            for (var tick : CounterMap.map(ANN, counter, "m", 1)) assertFalse(tick.mark().isEmpty(), counter);
        assertEquals("", CounterMap.map(ANN, "berries", "", 12).get(0).mark());
        assertEquals(12, CounterMap.map(ANN, "berries", "", 12).get(0).amount());
        assertTrue(CounterMap.small("berries"));
    }

    @Test void theHighestPrestigeRankIsTheNumberOfMarks() {
        assertEquals(List.of("1", "2", "3"), CounterMap.prestigeRanks(ANN, 3).stream().map(SeasonTick::mark).toList());
    }

    @Test void theStoresOwnOperations() {
        assertEquals(List.of("beacon_requests", "light:request"), store(Kind.PROFESSOR_TURN_IN, "professor:day:0:filled:easy"));
        assertEquals(List.of(), store(Kind.PROFESSOR_TURN_IN, "professor:day:0:+2"), "handing in a part is not finishing");
        assertEquals(List.of("hours_study"), store(Kind.RESEARCH_STUDY, "collect:deep:eevee"));
        assertEquals(List.of(), store(Kind.RESEARCH_STUDY, "start:deep:x"));
        assertEquals(List.of(), store(Kind.RESEARCH_STUDY, "recall:deep:eevee"));
        assertEquals(List.of("hours_traits"), store(Kind.UPGRADE, null));
        assertEquals(List.of("stars_make"), store(Kind.CRAFT_STAR, "ember"));
        assertEquals(List.of("stars_first_map", "light:charter"), store(Kind.MAP_CHARTER, "fire 1"));
        assertEquals(List.of("stars_crown"), store(Kind.BOSS_SPOILS, "fire 1"));
        assertEquals(List.of("stars_keeper"), store(Kind.LEGEND_END, "orrowl won lucky"));
        assertEquals(List.of(), store(Kind.LEGEND_END, "orrowl lost lucky"));
        assertEquals("orrowl", StoreCounts.map(new SeasonFact(Kind.LEGEND_TRY, ANN, OP, null, "orrowl try 2")).get(0).mark());
        assertEquals(List.of(), store(Kind.SPEND, "x"));
        assertEquals(List.of(), StoreCounts.map(new SeasonFact(Kind.CRAFT_STAR, null, OP, null, "x")), "no player, no count");
    }

    @Test void onlyAFinishedCharterCountsForItsType() {
        assertEquals("water", StoreCounts.map(new SeasonFact(Kind.CHART_STAR, ANN, OP, null, "c1 water")).get(0).mark());
        assertEquals(List.of(), store(Kind.CHART_STAR, "c1 water", UUID.randomUUID()), "lit at the door: walk in and leave");
        assertEquals(List.of(), store(Kind.CHART_STAR, "c1"));
    }

    // --- chapters

    private static Deed caught(String species, int time, boolean cave) { return new Deed(What.CATCH, "mon", species, time, cave); }

    private static Deed won(int time, boolean cave) { return new Deed(What.WIN, "battle", "", time, cave); }

    @Test void chapterOneWantsTheDark() {
        assertEquals(new Task("catch:mon", 1), ChapterTasks.of("chapter1", caught("a", 18000, false)));
        assertEquals(new Task("win:battle", 1), ChapterTasks.of("chapter1", won(6000, true)));
        assertNull(ChapterTasks.of("chapter1", won(6000, false)));
        assertEquals(ChapterTasks.ALL, ChapterTasks.of("chapter1", Deed.other(What.CHARTER, "c")).amount());
        assertNull(ChapterTasks.of("chapter1", Deed.other(What.METEOR, "m")));
    }

    @Test void chapterTwoWantsDifferentKinds() {
        assertEquals(ChapterTasks.of("chapter2", caught("a", 1, false)), ChapterTasks.of("chapter2", new Deed(What.CATCH, "other", "a", 9, true)), "the same kind is the same task");
        assertNotEquals(ChapterTasks.of("chapter2", caught("a", 1, false)), ChapterTasks.of("chapter2", caught("b", 1, false)));
        assertNull(ChapterTasks.of("chapter2", won(18000, true)));
        assertEquals(ChapterTasks.ALL, ChapterTasks.of("chapter2", Deed.other(What.METEOR, "m")).amount());
    }

    @Test void theLaterChapters() {
        assertEquals(1, ChapterTasks.of("chapter3", won(6000, false)).amount());
        assertEquals(ChapterTasks.ALL, ChapterTasks.of("chapter3", Deed.other(What.RAID, "r")).amount());
        assertEquals(ChapterTasks.ALL, ChapterTasks.of("chapter4", Deed.other(What.FLOOR, "f")).amount());
        assertNull(ChapterTasks.of("chapter4", won(6000, false)));
        assertEquals(new ChapterTasks.Task("lantern:north", 1), ChapterTasks.of("chapter4", Deed.other(What.LANTERN, "north")), "the same lantern has the same id");
        assertNull(ChapterTasks.of("chapter3", Deed.other(What.LANTERN, "north")));
        assertNull(ChapterTasks.of("chapter4", won(18000, false), true));
        assertEquals(1, ChapterTasks.of("chapter4", won(18000, false), false).amount());       // a server without lanterns
        assertEquals(1, ChapterTasks.of("chapter4", caught("a", 6000, true), false).amount());
        assertNull(ChapterTasks.of("chapter4", won(6000, false), false));
        assertEquals(ChapterTasks.ALL, ChapterTasks.of("chapter4", Deed.other(What.FLOOR, "f"), false).amount());
        assertEquals("day", ChapterTasks.of("chapter5", caught("a", 6000, false)).id());
        assertEquals("night", ChapterTasks.of("chapter5", caught("a", 18000, false)).id());
        assertNull(ChapterTasks.of("chapter5", caught("a", PlayRules.NO_TIME, false)));
        for (var chapter : List.of("prologue", "chapter6", "")) assertNull(ChapterTasks.of(chapter, caught("a", 18000, true)));
    }
}
