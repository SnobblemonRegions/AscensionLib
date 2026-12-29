package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class CharterRulesTest {
    private final CharterRules rules = CharterRules.defaults();

    private static final String[] IDS = {"blind", "thin_herd", "spooked", "skittish", "few_balls", "short_night"};

    private static CraftException.Reason reasonOf(Runnable action) {
        return assertThrows(CraftException.class, action::run).reason();
    }

    private static CharterModifier mod(String id, int level) {
        return new CharterModifier(id, level);
    }

    /** A clean Charter carrying exactly these modifiers: two for tier I, three for II, four for III. */
    private static Charter charter(CharterModifier... modifiers) {
        return Charter.clean("water", modifiers.length - 1, List.of(modifiers));
    }

    private static Set<String> ids(Charter charter) {
        var ids = new HashSet<String>();
        for (var modifier : charter.modifiers()) ids.add(modifier.id());
        return ids;
    }

    private static Random seeded(long seed) {
        var random = new Random(seed);
        random.nextInt();
        return random;
    }

    // ---- rolling ------------------------------------------------------------------------------------------------

    @Test
    void aCharterTierSetsHowManyDifferentModifiersItRolls() {
        for (int tier = 1; tier <= 3; tier++) {
            for (long seed = 0; seed < 200; seed++) {
                Charter rolled = rules.roll("fire", tier, seeded(seed));
                assertEquals(tier + 1, rolled.modifiers().size());
                assertEquals(tier + 1, ids(rolled).size(), "no modifier twice");
                assertTrue(rolled.modifiers().stream().allMatch(m -> m.level() >= 1 && m.level() <= 3), "IV is for warped only");
                assertNull(rolled.corruption());
                assertNull(rolled.unique());
            }
        }
    }

    @Test
    void theSameSeedRollsTheSameCharter() {
        assertEquals(rules.roll("fire", 3, seeded(7)), rules.roll("fire", 3, seeded(7)));
    }

    @Test
    void onlyARealTypeAndTierCanBeRolled() {
        assertThrows(IllegalArgumentException.class, () -> rules.roll("sound", 1, seeded(1)));
        assertThrows(IllegalArgumentException.class, () -> rules.roll("fire", 0, seeded(1)));
        assertThrows(IllegalArgumentException.class, () -> rules.roll("fire", 4, seeded(1)));
    }

    // ---- what a run gets ----------------------------------------------------------------------------------------

    @Test
    void aRunStartsFromTwentyWildsFiveCatchesAndRarityTierOne() {
        CharterRun run = rules.run(charter(mod("few_balls", 1), mod("short_night", 1)));
        assertEquals(20, run.wilds());
        assertEquals(7, run.catches());
        assertEquals(2, run.rarityHalves(), "halves: 2 is tier 1");
        assertEquals(15, run.ballLimit());
        assertEquals(15, run.minuteLimit());
        assertEquals(1, run.scoutCost());
        assertEquals(-1, run.scoutLimit(), "unlimited");
        assertEquals(0, run.wildsPerKnockout());
        assertEquals(0, run.fleeAfterTurns(), "they never flee");
        assertFalse(run.evened());
        assertNull(run.unique());
    }

    @Test
    void blindMakesScoutingDearerThenScarceThenImpossible() {
        CharterRun one = rules.run(charter(mod("blind", 1), mod("few_balls", 1)));
        assertEquals(2, one.scoutCost());
        assertEquals(-1, one.scoutLimit());
        assertEquals(3, one.rarityHalves());
        CharterRun two = rules.run(charter(mod("blind", 2), mod("few_balls", 1)));
        assertEquals(1, two.scoutCost());
        assertEquals(5, two.scoutLimit());
        assertEquals(4, two.rarityHalves());
        CharterRun three = rules.run(charter(mod("blind", 3), mod("few_balls", 1)));
        assertEquals(0, three.scoutLimit());
        assertEquals(5, three.rarityHalves());
    }

    @Test
    void theOtherModifiersTakeTheirPriceAndPayTheirReward() {
        CharterRun herd = rules.run(charter(mod("thin_herd", 3), mod("spooked", 3)));
        assertEquals(20 - 12 + 15, herd.wilds());
        assertEquals(3, herd.wildsPerKnockout());
        assertEquals(5, herd.rarityHalves());
        CharterRun skittish = rules.run(charter(mod("skittish", 2), mod("short_night", 3)));
        assertEquals(30, skittish.wilds());
        assertEquals(4, skittish.fleeAfterTurns());
        assertEquals(8, skittish.catches());
        assertEquals(10, skittish.minuteLimit());
    }

    @Test
    void rewardsStopAtTheCeilings() {
        CharterRun run = rules.run(charter(mod("blind", 3), mod("thin_herd", 3), mod("spooked", 3), mod("skittish", 3)));
        assertEquals(6, run.rarityHalves(), "rarity tier 3");
        assertEquals(20 - 12 + 30, run.wilds());
        CharterRun wide = rules.run(charter(mod("few_balls", 3), mod("short_night", 3), mod("spooked", 3), mod("skittish", 3)));
        assertEquals(10, wide.catches());
        assertEquals(40, wide.wilds());
    }

    @Test
    void noCharterReachesAllThreeCeilings() {
        for (int a = 0; a < 6; a++) for (int b = a + 1; b < 6; b++) for (int c = b + 1; c < 6; c++) for (int d = c + 1; d < 6; d++) {
            CharterRun run = rules.run(charter(mod(IDS[a], 3), mod(IDS[b], 3), mod(IDS[c], 3), mod(IDS[d], 3)));
            int maxed = (run.rarityHalves() == 6 ? 1 : 0) + (run.wilds() == 40 ? 1 : 0) + (run.catches() == 10 ? 1 : 0);
            assertTrue(maxed <= 2, IDS[a] + " " + IDS[b] + " " + IDS[c] + " " + IDS[d]);
        }
    }

    @Test
    void theBossChanceRisesWithRarityAndWithHowHardTheModifiersAre() {
        assertEquals(5 + 3 * 2, rules.run(charter(mod("few_balls", 1), mod("short_night", 1))).bossPercent());
        assertEquals(5 + 5 + 3 * 2, rules.run(charter(mod("blind", 1), mod("short_night", 1))).bossPercent(), "half a tier, half of 10%");
        assertEquals(50, rules.run(charter(mod("blind", 3), mod("thin_herd", 3), mod("few_balls", 3), mod("short_night", 3))).bossPercent());
    }

    @Test
    void eachModifierReadsAsItsPriceAndItsReward() {
        assertEquals(new CharterRules.Line("Blind II", "Only 5 scouts", "+1 rarity"), rules.line(mod("blind", 2)));
        assertEquals(new CharterRules.Line("Blind I", "Scouting costs 2x", "+0.5 rarity"), rules.line(mod("blind", 1)));
        assertEquals(new CharterRules.Line("Blind III", "No Scouters", "+1.5 rarity"), rules.line(mod("blind", 3)));
        assertEquals(new CharterRules.Line("Thin Herd I", "4 fewer wild", "+0.5 rarity"), rules.line(mod("thin_herd", 1)));
        assertEquals(new CharterRules.Line("Spooked I", "KO/miss scares 1", "+5 wild"), rules.line(mod("spooked", 1)));
        assertEquals(new CharterRules.Line("Skittish III", "Flee after 3 turns", "+15 wild"), rules.line(mod("skittish", 3)));
        assertEquals(new CharterRules.Line("Few Balls I", "Only 15 balls", "+1 catch"), rules.line(mod("few_balls", 1)));
        assertEquals(new CharterRules.Line("Short Night IV", "8 minute limit", "+4 catches"), rules.line(mod("short_night", 4)));
    }

    // ---- crafting -----------------------------------------------------------------------------------------------

    @Test
    void aRerollKeepsTheTypeAndTierAndCostsOneInk() {
        Charter before = rules.roll("grass", 2, seeded(3));
        Charter after = rules.reroll(before, null, seeded(99));
        assertEquals("grass", after.type());
        assertEquals(2, after.tier());
        assertEquals(3, ids(after).size());
        assertEquals(new CharterCost("surveyors_ink", 1), rules.rerollCost(null));
    }

    @Test
    void aLockedModifierStaysInItsPlaceForDoubleTheInk() {
        Charter before = rules.roll("grass", 3, seeded(3));
        for (long seed = 0; seed < 200; seed++) {
            Charter after = rules.reroll(before, 1, seeded(seed));
            assertEquals(before.modifiers().get(1), after.modifiers().get(1));
            assertEquals(4, ids(after).size());
        }
        assertEquals(new CharterCost("surveyors_ink", 2), rules.rerollCost(1));
        assertEquals(CraftException.Reason.CHARTER_UNKNOWN_MODIFIER, reasonOf(() -> rules.reroll(before, 4, seeded(1))));
        assertEquals(CraftException.Reason.CHARTER_UNKNOWN_MODIFIER, reasonOf(() -> rules.reroll(before, -1, seeded(1))));
    }

    @Test
    void anUpgradeAddsOneModifierAndKeepsTheRest() {
        Charter before = rules.roll("ice", 1, seeded(5));
        Charter after = rules.upgrade(before, seeded(6));
        assertEquals(2, after.tier());
        assertEquals(before.modifiers(), after.modifiers().subList(0, 2));
        assertEquals(3, ids(after).size());
        Charter top = rules.upgrade(after, seeded(7));
        assertEquals(CraftException.Reason.CHARTER_MAX_TIER, reasonOf(() -> rules.upgrade(top, seeded(8))));
        assertEquals(new CharterCost("cartographers_seal", 1), rules.upgradeCost());
    }

    // ---- corruption ---------------------------------------------------------------------------------------------

    @Test
    void corruptionFallsOutAtItsStatedOdds() {
        Charter clean = rules.roll("dark", 3, seeded(11));
        var seen = new EnumMap<CharterCorruption, Integer>(CharterCorruption.class);
        var random = seeded(12);
        for (int i = 0; i < 40_000; i++) seen.merge(rules.corrupt(clean, random).corruption(), 1, Integer::sum);
        assertEquals(0.40, seen.get(CharterCorruption.WARPED) / 40_000.0, 0.01);
        assertEquals(0.25, seen.get(CharterCorruption.EVENED) / 40_000.0, 0.01);
        assertEquals(0.10, seen.get(CharterCorruption.ASCENDED) / 40_000.0, 0.01);
        assertEquals(0.25, seen.get(CharterCorruption.DESTROYED) / 40_000.0, 0.01);
        assertEquals(new CharterCost("black_ink", 1), rules.corruptCost());
    }

    @Test
    void everySurvivorGainsOneUniqueAndOnlyAWarpedOneChangesItsModifiers() {
        Charter clean = rules.roll("dark", 3, seeded(11));
        var random = seeded(13);
        boolean fourth = false;
        var uniques = EnumSet.noneOf(CharterUnique.class);
        for (int i = 0; i < 2_000; i++) {
            Charter result = rules.corrupt(clean, random);
            switch (result.corruption()) {
                case DESTROYED -> assertNull(result.unique());
                case WARPED -> {
                    assertEquals(4, ids(result).size());
                    fourth |= result.modifiers().stream().anyMatch(m -> m.level() == 4);
                    uniques.add(result.unique());
                }
                case EVENED, ASCENDED -> {
                    assertEquals(clean.modifiers(), result.modifiers());
                    assertNotNull(result.unique());
                }
            }
            assertEquals(result.corruption() == CharterCorruption.ASCENDED, result.granted() != null);
        }
        assertTrue(fourth, "a warped modifier can go past III");
        assertEquals(EnumSet.allOf(CharterUnique.class), uniques);
    }

    @Test
    void aCorruptedCharterTakesNoMoreChanges() {
        Charter clean = rules.roll("dark", 1, seeded(11));
        var random = seeded(14);
        for (int i = 0; i < 200; i++) {
            Charter result = rules.corrupt(clean, random);
            var expected = result.corruption() == CharterCorruption.DESTROYED
                    ? CraftException.Reason.CHARTER_DESTROYED : CraftException.Reason.CHARTER_CORRUPTED;
            assertEquals(expected, reasonOf(() -> rules.reroll(result, null, random)));
            assertEquals(expected, reasonOf(() -> rules.upgrade(result, random)));
            assertEquals(expected, reasonOf(() -> rules.corrupt(result, random)));
        }
    }

    @Test
    void anEvenedRunIsMarkedSoAndPaysNothingExtraForIt() {
        Charter clean = charter(mod("few_balls", 1), mod("short_night", 1));
        Charter evened = new Charter("water", 1, clean.modifiers(), CharterCorruption.EVENED, CharterUnique.LONE_HUNTER, null);
        CharterRun run = rules.run(evened);
        assertTrue(run.evened());
        assertEquals(rules.run(clean).catches(), run.catches());
        assertEquals(CharterUnique.LONE_HUNTER, run.unique());
    }

    @Test
    void anAscendedCharterGrantsOneRewardAtItsHighestValueWhateverItRolled() {
        var mods = List.of(mod("thin_herd", 3), mod("spooked", 1), mod("few_balls", 1), mod("blind", 1));
        CharterRun plain = rules.run(Charter.clean("water", 3, mods));
        CharterRun catches = rules.run(ascended(mods, CharterReward.CATCHES));
        assertEquals(12, catches.catches());
        assertEquals(plain.wilds(), catches.wilds(), "the other rewards are as rolled");
        CharterRun wilds = rules.run(ascended(mods, CharterReward.WILDS));
        assertEquals(50, wilds.wilds(), "even with Thin Herd on it");
        assertEquals(plain.catches(), wilds.catches());
        CharterRun rarity = rules.run(ascended(mods, CharterReward.RARITY));
        assertEquals(8, rarity.rarityHalves(), "rarity tier 4");
        assertEquals(plain.wilds(), rarity.wilds());
    }

    private static Charter ascended(List<CharterModifier> mods, CharterReward granted) {
        return new Charter("water", 3, mods, CharterCorruption.ASCENDED, CharterUnique.ONE_THROW, granted);
    }

    @Test
    void huntedMakesTheBossCertainAndAllOrNothingDoublesPastTheCeiling() {
        var mods = List.of(mod("few_balls", 3), mod("short_night", 3), mod("spooked", 1), mod("skittish", 1));
        assertEquals(100, rules.run(new Charter("water", 3, mods, CharterCorruption.EVENED, CharterUnique.HUNTED, null)).bossPercent());
        assertEquals(20, rules.run(new Charter("water", 3, mods, CharterCorruption.EVENED, CharterUnique.ALL_OR_NOTHING, null)).catches());
    }

    @Test
    void aDestroyedCharterOpensNoRun() {
        Charter gone = new Charter("water", 1, List.of(mod("few_balls", 1), mod("short_night", 1)), CharterCorruption.DESTROYED, null, null);
        assertEquals(CraftException.Reason.CHARTER_DESTROYED, reasonOf(() -> rules.run(gone)));
    }

    // ---- a Charter that could not exist --------------------------------------------------------------------------

    @Test
    void aCharterThatCouldNotHaveBeenMadeIsRefused() {
        var two = List.of(mod("few_balls", 1), mod("short_night", 1));
        assertThrows(IllegalArgumentException.class, () -> Charter.clean("water", 2, two), "tier II holds three");
        assertThrows(IllegalArgumentException.class, () -> Charter.clean("water", 1, List.of(mod("blind", 1), mod("blind", 2))));
        assertThrows(IllegalArgumentException.class, () -> Charter.clean("water", 1, List.of(mod("blind", 4), mod("few_balls", 1))));
        assertThrows(IllegalArgumentException.class, () -> new Charter("water", 1, two, CharterCorruption.EVENED, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Charter("water", 1, two, CharterCorruption.ASCENDED, CharterUnique.HUNTED, null));
        assertThrows(IllegalArgumentException.class, () -> rules.run(Charter.clean("water", 1, List.of(mod("gale", 1), mod("few_balls", 1)))));
    }

    @Test void theOddsShownBeforeACorruptionAreTheOnesItUses() {
        var odds = CharterRules.defaults().corruptionOdds();
        assertEquals(100.0, odds.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertEquals(40.0, odds.get(CharterCorruption.WARPED), 1e-9);
        assertEquals(25.0, odds.get(CharterCorruption.DESTROYED), 1e-9);
    }
}
