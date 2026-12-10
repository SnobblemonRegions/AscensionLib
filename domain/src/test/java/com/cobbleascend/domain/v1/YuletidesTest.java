package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Yuletides of Snobblemas 2026 (CobbleTowers P60) and the event slot they share with the Hauntings. */
class YuletidesTest {

    @Test void thereAreTenWithTwoRaresAndIdsMatchTheShowdownModuleAndNeverClashWithAHaunting() {
        var all = Yuletides.all();
        assertEquals(10, all.size());
        assertEquals(2, all.stream().filter(Hauntings.Haunting::rare).count());
        var ids = new HashSet<String>();
        for (var yuletide : all) {
            assertTrue(ids.add(yuletide.id()), "duplicate id " + yuletide.id());
            assertTrue(Hauntings.byId(yuletide.id()).isEmpty(), yuletide.id() + " is also a Haunting");
            assertFalse(yuletide.effect().isBlank());
        }
        assertEquals(Set.of("hearthglow", "cocoa_warmth", "jingle", "peppermint", "mitten_guard", "snowball_volley", "fireside", "sleigh_bells",
                "north_star", "gift_of_snow"), ids);
    }

    @Test void theWeightsAddUpAndNorthStarIsTwoAndAHalfPercentGiftOfSnowOneAndAHalf() {
        assertEquals(100, Yuletides.all().stream().filter(h -> !h.rare()).mapToInt(Hauntings.Haunting::weight).sum());
        assertEquals(Yuletides.RARE_PERMILLE, Yuletides.all().stream().filter(Hauntings.Haunting::rare).mapToInt(Hauntings.Haunting::weight).sum());
        assertEquals(25, Yuletides.byId("north_star").orElseThrow().weight());
        assertEquals(15, Yuletides.byId("gift_of_snow").orElseThrow().weight());
    }

    @Test void overManyRollsEveryYuletideAppearsAtAboutItsOdds() {
        int rolls = 200_000;
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < rolls; i++) seen.merge(Yuletides.roll(i * 7919L + 13).id(), 1, Integer::sum);
        for (var yuletide : Yuletides.all()) {
            double expected = yuletide.rare() ? yuletide.weight() / 1000.0 : (1000 - Yuletides.RARE_PERMILLE) / 1000.0 * yuletide.weight() / 100.0;
            assertEquals(expected, seen.getOrDefault(yuletide.id(), 0) / (double) rolls, expected * 0.2 + 0.002, yuletide.id());
        }
        for (long seed = 0; seed < 200; seed++) assertSame(Yuletides.roll(seed), Yuletides.roll(seed));
    }

    @Test void theRollCostsAreTenThirtyFiftyThenEighty() {
        assertEquals(10, Yuletides.cost(0));
        assertEquals(30, Yuletides.cost(1));
        assertEquals(50, Yuletides.cost(2));
        assertEquals(80, Yuletides.cost(3));
        assertEquals(80, Yuletides.cost(50));
        assertThrows(IllegalArgumentException.class, () -> Yuletides.cost(-1));
    }

    @Test void theFamiliesShareOneSlotAndCountTheirOwnRolls() {
        assertEquals(EventFamily.YULETIDE, EventFamily.of("north_star").orElseThrow());
        assertEquals(EventFamily.HAUNTING, EventFamily.of("wisp").orElseThrow());
        assertTrue(EventFamily.of("not_a_power").isEmpty());
        assertEquals("North Star", EventFamily.power("north_star").orElseThrow().name());
        assertEquals("Wisp", EventFamily.power("wisp").orElseThrow().name());
        assertEquals(MaterialId.TINSEL, EventFamily.YULETIDE.currency());
        assertEquals(MaterialId.SPOOKY_ESSENCE, EventFamily.HAUNTING.currency());
        // a haunted Pokemon's first Yuletide costs the first step; its third Yuletide costs the third
        assertEquals(0, EventFamily.rollsIn(EventFamily.YULETIDE, "wisp", 3));
        assertEquals(2, EventFamily.rollsIn(EventFamily.YULETIDE, "jingle", 2));
        assertEquals(0, EventFamily.rollsIn(EventFamily.HAUNTING, "jingle", 2));
        assertEquals(20, EventFamily.effectPercent("gift_of_snow"));
        assertEquals(20, EventFamily.effectPercent("wisp"));
        assertEquals(1, EventFamily.effectPercent("north_star"));
    }
}
