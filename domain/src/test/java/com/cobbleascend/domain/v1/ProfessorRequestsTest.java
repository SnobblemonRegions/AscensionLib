package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.ProfessorRequests.Facts;
import com.cobbleascend.domain.v1.ProfessorRequests.Period;
import com.cobbleascend.domain.v1.ProfessorRequests.Request;
import com.cobbleascend.domain.v1.ProfessorRequests.SpeciesInfo;
import com.cobbleascend.domain.v1.ProfessorRequests.Tier;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Professor's Requests (docs/PROFESSOR-REQUESTS.md): generation stays inside its tier, rewards grow with difficulty, ranks gate the tiers. */
class ProfessorRequestsTest {
    private static final List<SpeciesInfo> POOL = List.of(
            new SpeciesInfo("charmander", "charmander", List.of("fire"), 0), new SpeciesInfo("charmeleon", "charmander", List.of("fire"), 1),
            new SpeciesInfo("pidgey", "pidgey", List.of("normal", "flying"), 0), new SpeciesInfo("geodude", "geodude", List.of("rock", "ground"), 0),
            new SpeciesInfo("oddish", "oddish", List.of("grass", "poison"), 0), new SpeciesInfo("gloom", "oddish", List.of("grass", "poison"), 1));
    private static final UUID PLAYER = new UUID(7, 7);

    @Test void generatedRequestsLandInTheirTier() {
        for (var period : Period.values())
            for (var tier : Tier.values()) {
                if (period == Period.WEEKLY && tier == Tier.EASY) continue;    // a weekly request's count alone is past Easy
                int hits = 0, n = 2000;
                for (int i = 0; i < n; i++) {
                    var r = ProfessorRequests.generate(ProfessorRequests.seed(PLAYER, period, 100, i, 0), period, tier, POOL);
                    assertTrue(r.points() <= tier.maxPoints, () -> tier + " overshot: " + r);
                    if (r.tier() == tier) hits++;
                }
                assertTrue(hits > n * 0.9, period + " " + tier + " hit its tier only " + hits + " of " + n);
            }
    }

    @Test void generationIsDeterministicAndARerollChangesIt() {
        long a = ProfessorRequests.seed(PLAYER, Period.DAILY, 20_000, 1, 0), b = ProfessorRequests.seed(PLAYER, Period.DAILY, 20_000, 1, 1);
        assertEquals(ProfessorRequests.generate(a, Period.DAILY, Tier.HARD, POOL), ProfessorRequests.generate(a, Period.DAILY, Tier.HARD, POOL));
        assertNotEquals(a, b);
    }

    @Test void encodingRoundTrips() {
        var r = new Request(3, "", "oddish", "", 35, "bold", true, "dusk_ball", Rarity.RARE, 9);
        assertEquals(r, Request.decode(r.encode()));
        for (int i = 0; i < 500; i++) {
            var g = ProfessorRequests.generate(i, Period.WEEKLY, Tier.MASTER, POOL);
            assertEquals(g, Request.decode(g.encode()));
        }
    }

    @Test void aRequestNamesExactlyOneSubject() {
        assertThrows(IllegalArgumentException.class, () -> new Request(1, "pidgey", "pidgey", "", 0, "", false, "", Rarity.COMMON, 2));
        assertThrows(IllegalArgumentException.class, () -> new Request(1, "", "", "", 0, "", false, "", Rarity.COMMON, 0));
    }

    @Test void everyConditionIsChecked() {
        var r = new Request(1, "", "oddish", "", 20, "bold", true, "dusk_ball", Rarity.UNCOMMON, 8);
        var ok = new Facts("gloom", "oddish", List.of("grass", "poison"), 22, "bold", true, "dusk_ball", Rarity.RARE, true);
        assertNull(ProfessorRequests.unmet(r, ok));
        assertNotNull(ProfessorRequests.unmet(r, new Facts("pidgey", "pidgey", List.of("normal"), 22, "bold", true, "dusk_ball", Rarity.RARE, true)));
        assertEquals("below level 20", ProfessorRequests.unmet(r, new Facts("gloom", "oddish", List.of("grass"), 19, "bold", true, "dusk_ball", Rarity.RARE, true)));
        assertNotNull(ProfessorRequests.unmet(r, new Facts("gloom", "oddish", List.of("grass"), 22, "calm", true, "dusk_ball", Rarity.RARE, true)));
        assertNotNull(ProfessorRequests.unmet(r, new Facts("gloom", "oddish", List.of("grass"), 22, "bold", false, "dusk_ball", Rarity.RARE, true)));
        assertNotNull(ProfessorRequests.unmet(r, new Facts("gloom", "oddish", List.of("grass"), 22, "bold", true, "poke_ball", Rarity.RARE, true)));
        assertNotNull(ProfessorRequests.unmet(r, new Facts("gloom", "oddish", List.of("grass"), 22, "bold", true, "dusk_ball", Rarity.COMMON, true)));
        var type = new Request(1, "", "", "poison", 0, "", false, "", Rarity.COMMON, 0);
        assertNull(ProfessorRequests.unmet(type, ok));
    }

    @Test void rewardsGrowWithDifficulty() {
        long lastDust = 0;
        int lastResearch = 0;
        for (var tier : Tier.values()) {
            var p = ProfessorRequests.preview(tier, Period.DAILY);
            assertTrue(p.dust() > lastDust && p.research() > lastResearch, tier + " pays no more than the tier below");
            lastDust = p.dust();
            lastResearch = p.research();
        }
        assertNull(ProfessorRequests.preview(Tier.MODERATE, Period.DAILY).ticket());
        assertEquals(Rarity.RARE, ProfessorRequests.preview(Tier.EXPERT, Period.DAILY).ticket());
        assertEquals(Rarity.EPIC, ProfessorRequests.preview(Tier.MASTER, Period.DAILY).ticket());
        assertEquals(2 * ProfessorRequests.preview(Tier.HARD, Period.DAILY).dust(), ProfessorRequests.preview(Tier.HARD, Period.WEEKLY).dust());
    }

    @Test void expertAndMasterAlwaysPayATicketHardSometimes() {
        var expert = new Request(1, "charmeleon", "", "", 0, "bold", false, "", Rarity.UNCOMMON, 7);
        var master = new Request(1, "charmeleon", "", "", 0, "bold", true, "", Rarity.UNCOMMON, 10);
        var hard = new Request(1, "", "", "fire", 35, "", false, "", Rarity.RARE, 5);
        var floors = new EnumMap<Rarity, Integer>(Rarity.class);
        int hardTickets = 0, n = 4000;
        for (int i = 0; i < n; i++) {
            assertEquals(List.of(Rarity.RARE), ProfessorRequests.reward(expert, Period.DAILY, 1, 0, "e" + i, PLAYER).tickets());
            var m = ProfessorRequests.reward(master, Period.DAILY, 1, 0, "m" + i, PLAYER).tickets();
            assertEquals(1, m.size());
            floors.merge(m.get(0), 1, Integer::sum);
            hardTickets += ProfessorRequests.reward(hard, Period.DAILY, 1, 0, "h" + i, PLAYER).tickets().size();
        }
        assertEquals(n, floors.getOrDefault(Rarity.EPIC, 0) + floors.getOrDefault(Rarity.LEGENDARY, 0));
        assertTrue(floors.getOrDefault(Rarity.LEGENDARY, 0) > n * 0.03 && floors.getOrDefault(Rarity.LEGENDARY, 0) < n * 0.07);
        assertTrue(hardTickets > n * 0.17 && hardTickets < n * 0.23, "Hard tickets " + hardTickets);
    }

    @Test void tradedPokemonCountHalf() {
        var r = new Request(4, "", "", "fire", 0, "", false, "", Rarity.COMMON, 3);
        var own = ProfessorRequests.reward(r, Period.DAILY, 4, 0, "op", PLAYER);
        var half = ProfessorRequests.reward(r, Period.DAILY, 2, 2, "op", PLAYER);
        var traded = ProfessorRequests.reward(r, Period.DAILY, 0, 4, "op", PLAYER);
        assertEquals(own.dust() * 3 / 4, half.dust());
        assertEquals(own.dust() / 2, traded.dust());
        assertFalse(half.candies().isEmpty());
        assertTrue(traded.candies().isEmpty() && traded.tickets().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> ProfessorRequests.reward(r, Period.DAILY, 1, 0, "op", PLAYER));
    }

    @Test void aReplayedTurnInPaysTheSame() {
        var r = new Request(1, "gloom", "", "", 0, "", true, "", Rarity.UNCOMMON, 7);
        assertEquals(ProfessorRequests.reward(r, Period.WEEKLY, 1, 0, "same", PLAYER), ProfessorRequests.reward(r, Period.WEEKLY, 1, 0, "same", PLAYER));
    }

    @Test void ranksGateTheTiersOnOffer() {
        assertEquals(0, ProfessorRequests.rankOf(0));
        assertEquals(1, ProfessorRequests.rankOf(25));
        assertEquals(5, ProfessorRequests.rankOf(1_000_000));
        assertEquals(Tier.MODERATE, ProfessorRequests.maxTier(0));
        assertEquals(Tier.MASTER, ProfessorRequests.maxTier(3));
        for (int rank = 0; rank <= 5; rank++)
            for (int slot = 0; slot < ProfessorRequests.dailySlots(rank); slot++)
                assertTrue(ProfessorRequests.targetTier(Period.DAILY, slot, rank).ordinal() <= ProfessorRequests.maxTier(rank).ordinal());
        assertEquals(Tier.EASY, ProfessorRequests.targetTier(Period.DAILY, 0, 5));
        assertEquals(4, ProfessorRequests.dailySlots(4));
        assertEquals(ProfessorRequests.RANK_POINTS.length, ProfessorRequests.RANK_NAMES.size());
    }

    @Test void rerollsDoubleAndWeeksBeginOnMonday() {
        assertEquals(100, ProfessorRequests.rerollCost(Period.DAILY, 0));
        assertEquals(400, ProfessorRequests.rerollCost(Period.DAILY, 2));
        assertEquals(6_400, ProfessorRequests.rerollCost(Period.DAILY, 50));
        long monday = java.time.LocalDate.of(2026, 12, 7).toEpochDay(), sunday = monday + 6;
        assertEquals(Period.WEEKLY.of(monday), Period.WEEKLY.of(sunday));
        assertEquals(Period.WEEKLY.of(monday) + 1, Period.WEEKLY.of(sunday + 1));
    }
}
