package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.WagerAltar.Kind;
import com.cobbleascend.domain.v1.WagerAltar.PrizeClass;
import com.cobbleascend.domain.v1.WagerAltar.Tier;
import java.util.EnumMap;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Wager Altar's rules (docs/RECLAIMER-AND-ALTAR.md): stakes on separate materials, the seeded roll, the class odds and what may be a prize. */
class WagerAltarTest {
    /** Materials the altar must never pay: the ones already in surplus and everything Unique. */
    private static final Set<MaterialId> NEVER_A_PRIZE = Set.of(MaterialId.ASCENSION_CORE, MaterialId.APEX_SHARD, MaterialId.RESONANCE_DUST, MaterialId.FACET,
            MaterialId.UNIQUE_FRAGMENT, MaterialId.UNIQUE_CATALYST, MaterialId.ASCENSION_SIGIL, MaterialId.TOWER_MARK);

    @Test void eachTierStakesItsOwnMaterials() {
        assertEquals(java.util.Map.of(MaterialId.RESONANCE_DUST, 2_000L), Tier.BRONZE.stake());
        assertEquals(java.util.Map.of(MaterialId.RESONANCE_DUST, 3_000L, MaterialId.FACET, 150L), Tier.SILVER.stake());
        assertEquals(java.util.Map.of(MaterialId.ASCENSION_CORE, 30L, MaterialId.APEX_SHARD, 60L), Tier.GOLD.stake());
        assertThrows(UnsupportedOperationException.class, () -> Tier.BRONZE.stake().put(MaterialId.FACET, 1L));
    }

    @Test void theClassOddsMatchTheDocumentedPercentages() {
        int samples = 400_000;
        var counts = new EnumMap<PrizeClass, Integer>(PrizeClass.class);
        for (int i = 0; i < samples; i++) counts.merge(WagerAltar.roll("odds-" + i, new UUID(1, i), Tier.SILVER).prizeClass(), 1, Integer::sum);
        assertEquals(0.002, counts.getOrDefault(PrizeClass.JACKPOT, 0) / (double) samples, 0.0005, "jackpot 0.2%");
        assertEquals(0.040, counts.getOrDefault(PrizeClass.BIG, 0) / (double) samples, 0.003, "big 4%");
        assertEquals(0.300, counts.getOrDefault(PrizeClass.SMALL, 0) / (double) samples, 0.005, "small 30%");
        assertEquals(0.658, counts.getOrDefault(PrizeClass.NOTHING, 0) / (double) samples, 0.005, "nothing 65.8%");
    }

    @Test void aPlayIsDeterministicPerPlayPlayerAndTier() {
        var player = UUID.randomUUID();
        for (var tier : Tier.values()) assertEquals(WagerAltar.roll("same", player, tier), WagerAltar.roll("same", player, tier), tier.name());
        boolean differs = false;
        for (int i = 0; i < 50 && !differs; i++) differs = !WagerAltar.roll("a" + i, player, Tier.GOLD).equals(WagerAltar.roll("b" + i, player, Tier.GOLD));
        assertTrue(differs, "different plays are rolled independently");
    }

    @Test void nothingPaysNothingAndEverythingElseGetsAPrize() {
        for (var tier : Tier.values()) for (int i = 0; i < 5000; i++) {
            var outcome = WagerAltar.roll("p-" + i, new UUID(2, i), tier);
            if (outcome.prizeClass() == PrizeClass.NOTHING) assertTrue(outcome.prizes().isEmpty());
            else assertFalse(outcome.prizes().isEmpty(), tier + " " + outcome.prizeClass());
        }
    }

    @Test void prizesAreNeverSurplusMaterialsOrUniqueItems() {
        for (var tier : Tier.values()) for (int i = 0; i < 20_000; i++) {
            for (var prize : WagerAltar.roll("safe-" + i, new UUID(3, i), tier).prizes()) {
                if (prize.kind() == Kind.MATERIAL) {
                    assertFalse(NEVER_A_PRIZE.contains(prize.material()), "a prize of " + prize.material());
                    assertTrue(prize.amount() > 0);
                }
            }
        }
    }

    @Test void ticketsAreCaptureFloorsFromRareToLegendaryOnly() {
        for (var tier : Tier.values()) for (int i = 0; i < 20_000; i++) {
            for (var prize : WagerAltar.roll("floor-" + i, new UUID(4, i), tier).prizes()) {
                if (prize.kind() != Kind.CAPTURE_TICKET) continue;
                assertTrue(prize.floor().ordinal() >= Rarity.RARE.ordinal() && prize.floor().ordinal() <= Rarity.LEGENDARY.ordinal(), "floor " + prize.floor());
            }
        }
    }

    @Test void cobbleDollarsStayInTheOwnersRange() {
        boolean seen = false;
        for (var tier : Tier.values()) for (int i = 0; i < 20_000; i++) {
            for (var prize : WagerAltar.roll("cd-" + i, new UUID(5, i), tier).prizes()) {
                if (prize.kind() != Kind.COBBLEDOLLARS) continue;
                seen = true;
                assertTrue(prize.cobbleDollars() >= 0 && prize.cobbleDollars() <= WagerAltar.MAX_COBBLEDOLLARS, "pays " + prize.cobbleDollars());
            }
        }
        assertTrue(seen, "CobbleDollars prizes exist");
    }

    @Test void aRangedPrizeLeansLowButCanReachBothEnds() {
        var random = new java.util.Random(11);
        int samples = 200_000, min = 300, max = 800;
        long sum = 0;
        boolean sawLow = false, sawHigh = false;
        for (int i = 0; i < samples; i++) {
            int v = WagerAltar.cobbleDollarsIn(random, min, max);
            assertTrue(v >= min && v <= max, "pays " + v);
            sum += v;
            sawLow |= v <= min + 2;
            sawHigh |= v >= max - 2;
        }
        double mean = sum / (double) samples;
        assertEquals(467, mean, 4, "the smaller of two draws averages a third of the way up, below the uniform 550");
        assertTrue(sawLow && sawHigh, "both ends of the range are reachable");
        assertEquals(700, WagerAltar.cobbleDollarsIn(random, 700, 700), "a single-value range pays that value");
        assertThrows(IllegalArgumentException.class, () -> WagerAltar.cobbleDollarsIn(random, 5, 4));
    }

    @Test void theRespecItemsAreOnlyInTheGoldTierAndTheJackpotIsAlwaysATicket() {
        for (var tier : Tier.values()) for (int i = 0; i < 30_000; i++) {
            var outcome = WagerAltar.roll("respec-" + i, new UUID(6, i), tier);
            for (var prize : outcome.prizes())
                if (prize.kind() == Kind.MATERIAL && (prize.material() == MaterialId.RANK_RESPEC || prize.material() == MaterialId.UNIQUE_RESPEC))
                    assertEquals(Tier.GOLD, tier, "Respec items are a deliberate cost, so only Gold pays them");
            if (outcome.prizeClass() == PrizeClass.JACKPOT)
                assertTrue(outcome.prizes().stream().anyMatch(p -> p.kind() == Kind.CAPTURE_TICKET), "a jackpot carries a ticket");
        }
    }

    @Test void withoutCobbleDollarsNoPlayPaysThemAndTheClassOddsHold() {
        var player = UUID.fromString("00000000-0000-0000-0000-00000000c0de");
        for (var tier : WagerAltar.Tier.values()) {
            var counts = new java.util.EnumMap<WagerAltar.PrizeClass, Integer>(WagerAltar.PrizeClass.class);
            for (int i = 0; i < 20_000; i++) {
                String id = "play-" + i;
                var with = WagerAltar.roll(id, player, tier, true);
                var without = WagerAltar.roll(id, player, tier, false);
                assertEquals(with.prizeClass(), without.prizeClass(), "the class never depends on CobbleDollars");
                assertTrue(without.prizes().stream().noneMatch(p -> p.kind() == WagerAltar.Kind.COBBLEDOLLARS));
                if (without.prizeClass() != WagerAltar.PrizeClass.NOTHING) assertFalse(without.prizes().isEmpty(), "a winning class always pays something");
                counts.merge(without.prizeClass(), 1, Integer::sum);
            }
            assertEquals(0.658, counts.get(WagerAltar.PrizeClass.NOTHING) / 20_000.0, 0.015);
        }
    }

    @Test void thePreviewNamesEveryAlternativeInWords() {
        assertEquals(java.util.List.of("3 Scouters", "100-400 CobbleDollars"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.SMALL, true));
        assertEquals(java.util.List.of("3 Scouters"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.SMALL, false));
        assertEquals(java.util.List.of("an Epic Capture Ticket and 750-1,500 CobbleDollars"),
                WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.JACKPOT, true));
        assertEquals(java.util.List.of("an Epic Capture Ticket"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.JACKPOT, false));
        assertTrue(WagerAltar.preview(WagerAltar.Tier.GOLD, WagerAltar.PrizeClass.BIG, true).contains("a Legendary Capture Ticket"));
        assertTrue(WagerAltar.preview(WagerAltar.Tier.SILVER, WagerAltar.PrizeClass.NOTHING, true).isEmpty());
    }
}
