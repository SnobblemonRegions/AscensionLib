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
    @Test
    void prizeNamesTakeTheRightArticle() {
        assertEquals("an Ability Patch", WagerAltar.article("Ability Patch"));
        assertEquals("an Unbinding Prism", WagerAltar.article("Unbinding Prism"));
        assertEquals("a Master Ball", WagerAltar.article("Master Ball"));
    }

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
                if (prize.kind() == Kind.MATERIAL && prize.material() != MaterialId.RESONANCE_DUST) {
                    assertFalse(NEVER_A_PRIZE.contains(prize.material()), "a prize of " + prize.material());
                    assertTrue(prize.amount() > 0);
                }
                assertFalse(prize.kind() == Kind.MATERIAL && prize.material() == MaterialId.SCOUTER, "Scouters are no longer a prize (owner, 2026-12-10)");
            }
        }
    }

    @Test void aSmallWishPaysOnlyDustAndOnAverageLessThanTheBronzeStake() {
        long paid = 0, wins = 0;
        for (var tier : Tier.values()) for (int i = 0; i < 20_000; i++) {
            var outcome = WagerAltar.roll("dust-" + i, new UUID(9, i), tier);
            for (var prize : outcome.prizes()) {
                boolean dust = prize.kind() == Kind.MATERIAL && prize.material() == MaterialId.RESONANCE_DUST;
                assertEquals(outcome.prizeClass() == PrizeClass.SMALL, dust, "dust is the small wish's prize and only its prize");
                if (dust && tier == Tier.BRONZE) {
                    assertTrue(prize.amount() >= 500 && prize.amount() <= 3_000, "Bronze dust " + prize.amount());
                    paid += prize.amount();
                    wins++;
                }
            }
        }
        assertTrue(paid / (double) wins < Tier.BRONZE.stake().get(MaterialId.RESONANCE_DUST), "a small wish returns less dust than it took, on average");
    }

    @Test void itemPrizesAreCobblemonConsumablesWithANameAndACount() {
        var allowed = Set.of(WagerAltar.RARE_CANDY, WagerAltar.ABILITY_CAPSULE, WagerAltar.ABILITY_PATCH, WagerAltar.MASTER_BALL);
        boolean masterBall = false;
        for (var tier : Tier.values()) for (int i = 0; i < 60_000; i++) {
            for (var prize : WagerAltar.roll("item-" + i, new UUID(10, i), tier).prizes()) {
                if (prize.kind() != Kind.ITEM) continue;
                assertTrue(allowed.contains(prize.item()), prize.item());
                assertTrue(prize.amount() >= 1);
                masterBall |= prize.item().equals(WagerAltar.MASTER_BALL);
            }
        }
        assertTrue(masterBall, "the great wish can pay a Master Ball");
        assertEquals("Rare Candies", WagerAltar.itemName(WagerAltar.RARE_CANDY, 3));
        assertEquals("Master Ball", WagerAltar.itemName(WagerAltar.MASTER_BALL, 1));
        assertEquals("Ability Patch", WagerAltar.itemName(WagerAltar.ABILITY_PATCH, 1));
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

    @Test void theRespecItemsAreOnlyInTheGoldTierAndTheJackpotIsATicketOrAMasterBall() {
        for (var tier : Tier.values()) for (int i = 0; i < 30_000; i++) {
            var outcome = WagerAltar.roll("respec-" + i, new UUID(6, i), tier);
            for (var prize : outcome.prizes())
                if (prize.kind() == Kind.MATERIAL && (prize.material() == MaterialId.RANK_RESPEC || prize.material() == MaterialId.UNIQUE_RESPEC))
                    assertEquals(Tier.GOLD, tier, "Respec items are a deliberate cost, so only Gold pays them");
            if (outcome.prizeClass() == PrizeClass.JACKPOT)
                assertTrue(outcome.prizes().stream().anyMatch(p -> p.kind() == Kind.CAPTURE_TICKET || WagerAltar.MASTER_BALL.equals(p.item())),
                        "a jackpot carries a ticket or a Master Ball");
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
        assertEquals(java.util.List.of("500-3,000 Resonance Dust"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.SMALL, true));
        assertEquals(java.util.List.of("500-3,000 Resonance Dust"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.SMALL, false));
        assertEquals(java.util.List.of("a Rare Capture Ticket", "3 Rare Candies", "an Ability Capsule"),
                WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.BIG, true));
        assertEquals(java.util.List.of("an Epic Capture Ticket and 750-1,500 CobbleDollars", "a Master Ball"),
                WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.JACKPOT, true));
        assertEquals(java.util.List.of("an Epic Capture Ticket", "a Master Ball"), WagerAltar.preview(WagerAltar.Tier.BRONZE, WagerAltar.PrizeClass.JACKPOT, false));
        assertTrue(WagerAltar.preview(WagerAltar.Tier.GOLD, WagerAltar.PrizeClass.BIG, true).contains("an Awakened Capture Ticket"), "players see Awakened, not Legendary (owner, 2026-12-10)");
        assertTrue(WagerAltar.preview(WagerAltar.Tier.SILVER, WagerAltar.PrizeClass.NOTHING, true).isEmpty());
    }
}
