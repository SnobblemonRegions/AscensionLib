package com.ascensionlib.season.counters;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.season.counters.PlayRules.*;
import com.cobbleascend.store.SeasonTick;
import java.util.*;
import org.junit.jupiter.api.Test;

class PlayRulesTest {
    private static final UUID ANN = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666"), BEN = new UUID(1, 2), MON = new UUID(3, 4);

    private static Set<String> targets(List<SeasonTick> ticks) {
        var out = new TreeSet<String>();
        for (var tick : ticks) out.add(tick.target());
        return out;
    }

    private static String mark(List<SeasonTick> ticks, String target) {
        return ticks.stream().filter(t -> t.target().equals(target)).findFirst().orElseThrow().mark();
    }

    private static List<SeasonTick> caught(int y, int time, boolean snowy) {
        return PlayRules.caught(new Catch(ANN, MON, "cobblemon:snorunt", List.of("ice", "ghost"), "minecraft:snowy_plains", snowy, y, time));
    }

    @Test void aCatchCountsKindTypesPlaceAndTime() {
        var night = caught(70, 15000, true);
        assertEquals(Set.of("moon_night_catch", "moon_all_types", "moon_species_50", "moon_species_150", "winter_snow", "winter_biomes", "hours_day",
                "light:catch"), targets(night));
        assertEquals(2, night.stream().filter(t -> t.target().equals("moon_all_types")).count(), "both types tick");
        assertEquals(MON.toString(), mark(night, "moon_night_catch"), "each Pokemon once");
        assertEquals("cobblemon:snorunt", mark(night, "moon_species_50"), "each kind once");
        assertEquals("minecraft:snowy_plains", mark(night, "winter_biomes"));
        assertFalse(targets(caught(70, 6000, false)).contains("moon_night_catch"));
        assertFalse(targets(caught(70, 6000, false)).contains("winter_snow"));
    }

    @Test void highAndLowAreTwoDifferentMarks() {
        assertEquals("low", mark(caught(-1, 6000, false), "winter_high_low"));
        assertEquals("high", mark(caught(121, 6000, false), "winter_high_low"));
        for (int y : new int[] {0, 64, 120}) assertFalse(targets(caught(y, 6000, false)).contains("winter_high_low"));
    }

    @Test void theDayHasFourPartsAndAStillClockHasNone() {
        assertEquals("dawn", PlayRules.partOfDay(23500));
        assertEquals("dawn", PlayRules.partOfDay(0));
        assertEquals("day", PlayRules.partOfDay(6000));
        assertEquals("dusk", PlayRules.partOfDay(12500));
        assertEquals("night", PlayRules.partOfDay(18000));
        assertEquals("", PlayRules.partOfDay(PlayRules.NO_TIME));
        var parts = new HashMap<String, Integer>();
        for (int t = 0; t < 24000; t++) parts.merge(PlayRules.partOfDay(t), 1, Integer::sum);
        parts.values().forEach(length -> assertTrue(length >= 2400, "at least two minutes: " + parts));
        assertFalse(targets(caught(64, PlayRules.NO_TIME, false)).contains("hours_day"));
        assertFalse(PlayRules.night(PlayRules.NO_TIME) || PlayRules.day(PlayRules.NO_TIME));
    }

    @Test void evolvingCountsOnceForEachPokemonAndForm() {
        var one = PlayRules.evolved(ANN, MON, "cobblemon:ivysaur", "Normal");
        assertEquals(mark(one, "moon_evolve"), mark(PlayRules.evolved(ANN, MON, "cobblemon:ivysaur", "Normal"), "moon_evolve"));
        assertNotEquals(mark(one, "moon_evolve"), mark(PlayRules.evolved(ANN, MON, "cobblemon:venusaur", "Normal"), "moon_evolve"));
        assertTrue(targets(one).contains("light:grow"));
        assertEquals(Set.of("moon_hatch", "light:grow"), targets(PlayRules.hatched(ANN, MON)));
    }

    @Test void battlesWithPlayersAndCatchesAreNotWins() {
        assertTrue(PlayRules.countsAsWin(false, false, false));
        assertFalse(PlayRules.countsAsWin(false, true, false), "two friends taking turns");
        assertFalse(PlayRules.countsAsWin(true, false, false), "a catch is counted as a catch");
    }

    @Test void aStoryFightCountsForNothing() {
        assertFalse(PlayRules.countsAsWin(false, false, true), "no win, no knockouts, no Underdog, no chapter task");
        assertEquals("cobbleraids_story", PlayRules.STORY, "the name CobbleRaids writes");
    }

    @Test void onlyFightersThatKnockedSomethingOutCount() {
        var ticks = PlayRules.won(new Win(ANN, List.of("cobblemon:pidgey"), 20, List.of(18), false));
        assertEquals(List.of("cobblemon:pidgey"), ticks.stream().filter(t -> t.target().equals("fire_team")).map(SeasonTick::mark).toList());
        assertTrue(PlayRules.won(new Win(ANN, List.of(), 20, List.of(18), false)).stream().noneMatch(t -> t.target().equals("fire_team")));
    }

    @Test void theUnderdogNeedsFiveLevelsAndItsOwnTeam() {
        var ticks = PlayRules.won(new Win(ANN, List.of(), 20, List.of(24, 25, 40), false));
        assertEquals(2, ticks.stream().filter(t -> t.target().equals("fire_underdog")).findFirst().orElseThrow().amount());
        assertFalse(targets(PlayRules.won(new Win(ANN, List.of(), 20, List.of(24), false))).contains("fire_underdog"));
        assertFalse(targets(PlayRules.won(new Win(ANN, List.of(), 20, List.of(60), true))).contains("fire_underdog"), "a rental team");
    }

    @Test void levelsCountFromTheDayItCameToYou() {
        var growth = new Growth("", 0);
        for (int level = 50; level < 64; level++) growth = growth.levelled("ann", level, level + 1);
        assertEquals(14, growth.gained());
        assertTrue(PlayRules.raised(ANN, MON, growth, 64).isEmpty());
        assertEquals(Set.of("hours_raise"), targets(PlayRules.raised(ANN, MON, growth.levelled("ann", 64, 65), 65)));
        var traded = growth.levelled("ben", 64, 65);
        assertEquals(new Growth("ben", 1), traded, "a new owner starts at nothing");
        assertEquals(new Growth("ann", 1), traded.levelled("ann", 65, 66), "and so does the first one when it comes back");
        assertEquals(growth, growth.levelled("ann", 100, 1), "a prestige takes nothing away");
    }

    @Test void levelAHundredNeedsThirtyLevelsWithYou() {
        assertTrue(PlayRules.raised(BEN, MON, new Growth("ben", 1), 100).isEmpty(), "traded at 99");
        assertFalse(targets(PlayRules.raised(BEN, MON, new Growth("ben", 29), 100)).contains("hours_hundred"));
        assertTrue(targets(PlayRules.raised(BEN, MON, new Growth("ben", 30), 100)).contains("hours_hundred"));
        assertFalse(targets(PlayRules.raised(BEN, MON, new Growth("ben", 60), 99)).contains("hours_hundred"));
    }

    @Test void theLadderListsEveryStepOnce() {
        assertEquals(List.of(), PlayRules.ladder(0, false, false));
        assertEquals(List.of(1, 2, 3), PlayRules.ladder(3, false, false));
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), PlayRules.ladder(12, true, true));
        assertEquals(List.of(9), PlayRules.ladder(0, true, false), "a title does not invent badges");
        assertEquals(Set.of("winter_badges", "light:badge"), targets(PlayRules.climbed(ANN, 8)));
        assertEquals(Set.of("winter_elite", "light:badge"), targets(PlayRules.climbed(ANN, PlayRules.ELITE)));
        assertEquals(Set.of("light:badge"), targets(PlayRules.climbed(ANN, PlayRules.CHAMPION)));
    }

    @Test void aRaidNeedsAQuarterOfAnEvenPart() {
        var shares = new LinkedHashMap<UUID, Double>();
        shares.put(ANN, 0.9);
        shares.put(BEN, 0.1);
        assertEquals(Map.of(ANN, false), PlayRules.raid("starter", shares), "one hit and standing still: not Ben, and not together for Ann");
        shares.put(ANN, 0.87);
        shares.put(BEN, 0.13);
        assertEquals(Map.of(ANN, true, BEN, true), PlayRules.raid("starter", shares));
        assertEquals(Map.of(ANN, false), PlayRules.raid("legendary", Map.of(ANN, 1.0)));
        assertTrue(PlayRules.raid("world_boss", shares).isEmpty());
        var unknown = new HashMap<UUID, Double>();
        unknown.put(ANN, null);
        assertEquals(1, PlayRules.raid("starter", unknown).size(), "an unknown share counts as an even one, as the pay does");
    }
}
