package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.util.*;
import org.junit.jupiter.api.Test;

class ImprintRulesTest {
    private final ImprintRules rules = ImprintRules.defaults();

    private static List<RankBand> bands() {
        return List.of(new RankBand(1, 2), new RankBand(3, 4), new RankBand(5, 6), new RankBand(7, 8), new RankBand(9, 10));
    }

    private ImprintSlot slot(int index, String imprintId, int tier, int misses) {
        int value = rules.imprint(imprintId).band(tier).min();
        return new ImprintSlot(ImprintSlot.slotId(index), imprintId, tier, value, rules.catalogVersion(), misses);
    }

    // ---- the catalog -------------------------------------------------------------------------------------------

    @Test
    void theShippedCatalogLoadsAndEveryImprintHasFiveIncreasingTiers() {
        assertTrue(rules.imprints().size() >= 8);
        for (var imprint : rules.imprints()) {
            assertEquals(5, imprint.bands().size(), imprint.id());
            for (int tier = 2; tier <= 5; tier++) assertTrue(imprint.band(tier).min() > imprint.band(tier - 1).max(), imprint.id());
        }
    }

    @Test
    void theCatalogHasAtLeastFourFamiliesSoAFullSetCanAlwaysBeRolled() {
        var families = new HashSet<String>();
        rules.imprints().forEach(i -> families.add(i.family()));
        assertTrue(families.size() >= ImprintRules.MAX_SLOTS);
    }

    @Test
    void aDefinitionWithOverlappingOrMissingBandsIsRefused() {
        var overlapping = List.of(new RankBand(1, 5), new RankBand(5, 6), new RankBand(7, 8), new RankBand(9, 10), new RankBand(11, 12));
        assertThrows(IllegalArgumentException.class, () -> new ImprintDefinition("a", "A", "f", 1, "e", overlapping));
        assertThrows(IllegalArgumentException.class, () -> new ImprintDefinition("a", "A", "f", 1, "e", bands().subList(0, 4)));
        assertThrows(IllegalArgumentException.class, () -> new ImprintDefinition("A", "A", "f", 1, "e", bands()));
        assertThrows(IllegalArgumentException.class, () -> new ImprintDefinition("a", "A", "f", 0, "e", bands()));
    }

    @Test
    void parsingRefusesAnUnknownKeyAndAWrongSchema() {
        assertThrows(IllegalArgumentException.class, () -> ImprintRules.parse(JsonParser.parseString(
                "{\"schemaVersion\":2,\"catalogVersion\":1,\"rules\":{},\"imprints\":[]}").getAsJsonObject()));
        assertThrows(IllegalArgumentException.class, () -> ImprintRules.parse(JsonParser.parseString(
                "{\"schemaVersion\":1,\"catalogVersion\":1,\"rules\":{},\"imprints\":[],\"surprise\":1}").getAsJsonObject()));
    }

    // ---- slots and tier ceiling from the prestige rank ------------------------------------------------------------

    @Test
    void slotsUnlockAtRanksOneThreeSixAndTen() {
        int[] expected = {0, 1, 1, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4};
        for (int rank = 0; rank < expected.length; rank++) assertEquals(expected[rank], rules.slotsUnlocked(rank), "rank " + rank);
        assertEquals(4, rules.slotsUnlocked(500));
    }

    @Test
    void theTierCeilingRisesEveryThreeRanksAndStopsAtFive() {
        assertEquals(0, rules.tierCeiling(0));
        assertEquals(1, rules.tierCeiling(1));
        assertEquals(1, rules.tierCeiling(2));
        assertEquals(2, rules.tierCeiling(3));
        assertEquals(2, rules.tierCeiling(5));
        assertEquals(3, rules.tierCeiling(6));
        assertEquals(4, rules.tierCeiling(9));
        assertEquals(4, rules.tierCeiling(11));
        assertEquals(5, rules.tierCeiling(12));
        assertEquals(5, rules.tierCeiling(10_000));
    }

    @Test
    void rankForTierIsTheFirstRankWhoseCeilingReachesIt() {
        for (int tier = 1; tier <= 5; tier++) {
            int rank = rules.rankForTier(tier);
            assertTrue(rules.tierCeiling(rank) >= tier, "tier " + tier + " is open at rank " + rank);
            assertTrue(rules.tierCeiling(rank - 1) < tier, "and not one rank earlier");
        }
        assertThrows(IllegalArgumentException.class, () -> rules.rankForTier(6));
        assertEquals(List.of(1, 3, 6, 10), rules.slotUnlockRanks());
    }

    @Test
    void rerollCostIsTwoPerTierAndLockingDoublesIt() {
        assertEquals(2, rules.rerollCost(1, false));
        assertEquals(4, rules.rerollCost(3, false));
        assertEquals(10, rules.rerollCost(12, false));
        assertEquals(20, rules.rerollCost(12, true));
        assertEquals(4, rules.rerollCost(1, true));
    }

    // ---- rolling ----------------------------------------------------------------------------------------------

    @Test
    void aRollNeverExceedsTheCeilingAndAlwaysLandsInItsBand() {
        var random = new Random(11);
        for (int ceilingRank : new int[] {1, 3, 6, 9, 12}) {
            int ceiling = rules.tierCeiling(ceilingRank);
            for (int i = 0; i < 2000; i++) {
                var granted = rules.grantOnPrestige(1, List.of(), random).orElseThrow();
                assertEquals(1, granted.tier()); // rank 1 grants at the rank-1 ceiling
                var slots = List.of(granted);
                var rerolled = rules.reroll(ceilingRank, slots, null, random).slots().get(0);
                assertTrue(rerolled.tier() >= 1 && rerolled.tier() <= ceiling);
                assertTrue(rules.imprint(rerolled.imprintId()).band(rerolled.tier()).contains(rerolled.rolledValue()));
            }
        }
    }

    @Test
    void lowTiersAreCommonerThanHighTiers() {
        var random = new Random(5);
        var counts = new int[6];
        var start = List.of(slot(0, "tidebound", 1, 0));
        for (int i = 0; i < 20_000; i++) counts[rules.reroll(12, start, null, random).slots().get(0).tier()]++;
        for (int tier = 2; tier <= 5; tier++) assertTrue(counts[tier - 1] > counts[tier], "tier " + (tier - 1) + " vs " + tier);
        assertTrue(counts[5] > 0, "tier 5 must be reachable at the ceiling");
    }

    @Test
    void theSameSeedGivesTheSameRoll() {
        var start = List.of(slot(0, "tidebound", 1, 0), slot(1, "last_stand", 1, 0));
        var a = rules.reroll(6, start, null, new Random(99));
        var b = rules.reroll(6, start, null, new Random(99));
        assertEquals(a, b);
    }

    @Test
    void rolledImprintsNeverShareAFamily() {
        var random = new Random(3);
        var start = List.of(slot(0, "tidebound", 1, 0), slot(1, "last_stand", 1, 0), slot(2, "second_wind", 1, 0),
                slot(3, "pivot_guard", 1, 0));
        for (int i = 0; i < 3000; i++) {
            var result = rules.reroll(12, start, null, random);
            rules.validate(12, result.slots());
            var families = new HashSet<String>();
            result.slots().forEach(s -> assertTrue(families.add(rules.imprint(s.imprintId()).family())));
        }
    }

    @Test
    void aFullSetOfFourFamiliesCanStillBeRolledWhenOnlyFourFamiliesExist() {
        // A catalog with exactly four families must still reroll four slots, since each slot takes one family.
        var small = new ImprintRules(1, List.of(
                new ImprintDefinition("a", "A", "f1", 1, "e", bands()), new ImprintDefinition("b", "B", "f2", 1, "e", bands()),
                new ImprintDefinition("c", "C", "f3", 1, "e", bands()), new ImprintDefinition("d", "D", "f4", 1, "e", bands())),
                List.of(1, 3, 6, 10), 3, List.of(50, 28, 14, 6, 2), 2, 2, 8);
        var start = List.of(new ImprintSlot("imprint:0", "a", 1, 1, 1, 0), new ImprintSlot("imprint:1", "b", 1, 1, 1, 0),
                new ImprintSlot("imprint:2", "c", 1, 1, 1, 0), new ImprintSlot("imprint:3", "d", 1, 1, 1, 0));
        var result = small.reroll(12, start, null, new Random(1));
        assertEquals(4, result.slots().stream().map(ImprintSlot::imprintId).distinct().count());
    }

    // ---- prestige grants -------------------------------------------------------------------------------------------

    @Test
    void aPrestigeGrantsAFreeImprintOnlyWhenItUnlocksASlot() {
        var random = new Random(2);
        var slots = new ArrayList<ImprintSlot>();
        var granted = new ArrayList<Integer>();
        for (int rank = 1; rank <= 14; rank++) {
            var grant = rules.grantOnPrestige(rank, slots, random);
            if (grant.isPresent()) {
                granted.add(rank);
                slots.add(grant.get());
            }
        }
        assertEquals(List.of(1, 3, 6, 10), granted);
        assertEquals(4, slots.size());
        rules.validate(14, slots);
    }

    @Test
    void aRepeatedPrestigeCallbackCannotGrantTwice() {
        var random = new Random(8);
        var first = rules.grantOnPrestige(1, List.of(), random).orElseThrow();
        assertTrue(rules.grantOnPrestige(1, List.of(first), random).isEmpty());
        assertTrue(rules.grantOnPrestige(0, List.of(), random).isEmpty());
    }

    // ---- catching up and describing --------------------------------------------------------------------------------

    @Test
    void dueGrantsAreTheUnlockRanksReachedWhoseSlotIsStillEmpty() {
        assertEquals(List.of(), rules.dueGrantRanks(0, List.of()));
        assertEquals(List.of(1), rules.dueGrantRanks(1, List.of()));
        assertEquals(List.of(1), rules.dueGrantRanks(2, List.of()));
        assertEquals(List.of(1, 3), rules.dueGrantRanks(4, List.of()));
        assertEquals(List.of(1, 3, 6, 10), rules.dueGrantRanks(500, List.of()));
        // a Pokemon that already holds the first two slots is only owed the rest
        var held = List.of(slot(0, "tidebound", 1, 0), slot(1, "last_stand", 1, 0));
        assertEquals(List.of(6, 10), rules.dueGrantRanks(12, held));
        assertEquals(List.of(), rules.dueGrantRanks(5, held));
    }

    @Test
    void grantingEveryDueRankInOrderFillsExactlyTheUnlockedSlots() {
        var random = new Random(40);
        var held = new ArrayList<ImprintSlot>();
        for (int unlock : rules.dueGrantRanks(12, held)) held.add(rules.grantOnPrestige(unlock, held, random).orElseThrow());
        assertEquals(4, held.size());
        rules.validate(12, held);
        assertTrue(rules.dueGrantRanks(12, held).isEmpty());
    }

    @Test
    void describeFillsInTheValue() {
        var line = rules.describe(new ImprintSlot("imprint:0", "tidebound", 2, 7, rules.catalogVersion(), 0));
        assertEquals("Tidebound (tier 2): In rain, your Water moves deal +7% damage.", line);
    }

    // ---- locking and refusals --------------------------------------------------------------------------------------

    @Test
    void aLockedImprintIsKeptExactlyAndPaidFor() {
        var start = List.of(slot(0, "tidebound", 2, 3), slot(1, "last_stand", 1, 0), slot(2, "second_wind", 1, 0));
        var result = rules.reroll(6, start, "imprint:1", new Random(4));
        assertEquals(start.get(1), result.slots().get(1));
        assertEquals(rules.rerollCost(6, true), result.cost());
        assertEquals(12, result.cost());
        // The kept Imprint's family (tempo) is closed to the other two, and they still differ from each other.
        var families = new HashSet<String>();
        for (var s : result.slots()) assertTrue(families.add(rules.imprint(s.imprintId()).family()));
        assertEquals(3, families.size());
    }

    @Test
    void aSingleImprintCannotBeLockedAndNothingIsRolledForANonPrestigedPokemon() {
        var one = List.of(slot(0, "tidebound", 1, 0));
        var refusedLock = assertThrows(CraftException.class, () -> rules.reroll(1, one, "imprint:0", new Random(1)));
        assertEquals(CraftException.Reason.NOTHING_TO_LOCK, refusedLock.reason());
        var none = assertThrows(CraftException.class, () -> rules.reroll(0, one, null, new Random(1)));
        assertEquals(CraftException.Reason.NO_IMPRINT_SLOT, none.reason());
        var empty = assertThrows(CraftException.class, () -> rules.reroll(5, List.of(), null, new Random(1)));
        assertEquals(CraftException.Reason.NO_IMPRINT_SLOT, empty.reason());
        var unknown = assertThrows(CraftException.class,
                () -> rules.reroll(5, List.of(one.get(0), slot(1, "last_stand", 1, 0)), "imprint:3", new Random(1)));
        assertEquals(CraftException.Reason.UNKNOWN_SLOT, unknown.reason());
    }

    // ---- pity ----------------------------------------------------------------------------------------------------

    @Test
    void afterTheThresholdOfMissesTheNextRollIsForcedIntoTheTopTwoTiers() {
        int ceiling = rules.tierCeiling(12); // 5, so the top two tiers are 4 and 5
        var random = new Random(21);
        for (int i = 0; i < 3000; i++) {
            var primed = List.of(slot(0, "tidebound", 1, rules.pityThreshold()));
            var result = rules.reroll(12, primed, null, random);
            assertTrue(result.slots().get(0).tier() >= ceiling - 1);
            assertEquals(0, result.slots().get(0).pityMisses());
            assertEquals(List.of("imprint:0"), result.pitySlots());
        }
    }

    @Test
    void aMissCountsUpAndATopTwoResultResetsIt() {
        var random = new Random(77);
        var slots = List.of(slot(0, "tidebound", 1, 0));
        boolean sawForced = false;
        for (int i = 0; i < 2000; i++) {
            int before = slots.get(0).pityMisses();
            var next = rules.reroll(12, slots, null, random).slots().get(0);
            if (before >= rules.pityThreshold()) {
                sawForced = true;
                assertTrue(next.tier() >= 4, "a forced roll lands in the top two tiers");
            }
            // A top-two result (tier 4 or 5 at ceiling 5) resets the counter; anything lower adds one.
            assertEquals(next.tier() >= 4 ? 0 : before + 1, next.pityMisses(), "roll " + i);
            assertTrue(next.pityMisses() <= rules.pityThreshold());
            slots = List.of(next);
        }
        assertTrue(sawForced, "2000 rerolls at an 8% top-two rate must hit the pity threshold at least once");
    }

    @Test
    void pityNeverTriggersWhereTheOnlyTierIsTheTopTier() {
        var random = new Random(31);
        var slots = List.of(slot(0, "tidebound", 1, 0));
        for (int i = 0; i < 200; i++) {
            var result = rules.reroll(1, slots, null, random);
            assertEquals(1, result.slots().get(0).tier());
            assertEquals(0, result.slots().get(0).pityMisses());
            assertTrue(result.pitySlots().isEmpty());
        }
    }

    // ---- validation ----------------------------------------------------------------------------------------------

    @Test
    void validateRefusesEachKindOfBadState() {
        var ok = List.of(slot(0, "tidebound", 1, 0));
        rules.validate(1, ok);
        assertThrows(IllegalArgumentException.class, () -> rules.validate(0, ok)); // no slot unlocked yet
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, List.of(slot(0, "tidebound", 2, 0)))); // above ceiling
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, List.of(
                new ImprintSlot("imprint:0", "tidebound", 1, 99, 1, 0)))); // outside the band
        assertThrows(IllegalArgumentException.class, () -> rules.validate(3, List.of(
                slot(0, "tidebound", 1, 0), slot(1, "emberbound", 1, 0)))); // same family
        assertThrows(IllegalArgumentException.class, () -> rules.validate(3, List.of(
                slot(0, "tidebound", 1, 0), slot(2, "last_stand", 1, 0)))); // a gap in the slot IDs
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, List.of(
                slot(0, "tidebound", 1, rules.pityThreshold() + 1)))); // pity above the threshold
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, List.of(
                new ImprintSlot("imprint:0", "tidebound", 1, 3, 2, 0)))); // another catalog version
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, List.of(
                new ImprintSlot("imprint:0", "no_such_thing", 1, 3, 1, 0)))); // unknown imprint
    }

    @Test
    void aSlotIdMustBeOneOfTheFourImprintPositions() {
        assertThrows(IllegalArgumentException.class, () -> new ImprintSlot("imprint:4", "tidebound", 1, 3, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new ImprintSlot("prefix:0", "tidebound", 1, 3, 1, 0));
        assertEquals(2, new ImprintSlot("imprint:2", "tidebound", 1, 3, 1, 0).index());
    }
}
