package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.BoxRules.Mon;
import com.cobbleascend.domain.v1.Resonance.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BoxRulesTest {
    private int next;

    private Mon mon(String species, String type, int level, Rarity rarity, Map<Theme, Integer> themes) {
        return new Mon(UUID.randomUUID(), species, species, List.of(type), level, false, false, rarity, themes, List.of("iron resolve", "timid"), 1, 50,
                false, false, false, false, false, false, false, "", "", next++, next);
    }

    /** The same Pokemon with one flag changed. */
    private static Mon with(Mon m, String flag) {
        return new Mon(m.id(), m.name(), m.species(), m.types(), m.level(), flag.equals("shiny"), flag.equals("special"), m.rarity(), m.themes(), m.words(),
                flag.equals("ivs") ? 5 : m.perfectIvs(), m.ivPercent(), false, flag.equals("unique"), flag.equals("fused"), flag.equals("nick"), flag.equals("item"),
                flag.equals("party"), flag.equals("locked"), flag.equals("reserved") ? "On loan" : "", flag.equals("invested") ? "Upgraded" : "", m.order(), m.caughtAt());
    }

    private static boolean hit(String query, Mon m) { return BoxRules.parse(query).test().test(m); }

    @Test void theExampleFromTheDesignWorks() {
        var yes = mon("Squirtle", "water", 12, Rarity.EPIC, Map.of(Theme.BULWARK, 2));
        assertTrue(hit("Bulwark, Rare or better, Water", yes));
        assertTrue(hit("bulwark rare+ water", yes), "commas are optional");
        assertFalse(hit("Bulwark, Rare or better, Water", mon("Squirtle", "water", 12, Rarity.UNCOMMON, Map.of(Theme.BULWARK, 2))));
        assertFalse(hit("Bulwark, Rare or better, Water", mon("Vulpix", "fire", 12, Rarity.EPIC, Map.of(Theme.BULWARK, 2))));
        assertEquals(List.of("Bulwark", "Rare or better", "Water type"), BoxRules.parse("Bulwark, Rare or better, Water").terms());
    }

    @Test void rarityUsesTheNamesPlayersSee() {
        assertTrue(hit("awakened", mon("A", "fire", 1, Rarity.LEGENDARY, Map.of())));
        assertTrue(hit("radiant", mon("A", "fire", 1, Rarity.MYTHICAL, Map.of())));
        assertFalse(hit("legendary", mon("A", "fire", 1, Rarity.LEGENDARY, Map.of())), "legendary is the species");
        assertTrue(hit("legendary", with(mon("A", "fire", 1, null, Map.of()), "special")));
        assertFalse(hit("common+", mon("A", "fire", 1, null, Map.of())), "no profile is no rarity");
    }

    @Test void levelsThemesIvsAndNots() {
        var m = mon("Pidgey", "flying", 30, Rarity.COMMON, Map.of(Theme.TOXIN, 3));
        for (String q : List.of("lv30", "level 30", "lv 20+", "lv<31", "lv>29", "lv10-30", "level 20 or higher", "toxin 3+", "toxin", "1iv", "-fire", "-shiny", "", "  , ,"))
            assertTrue(hit(q, m), q);
        for (String q : List.of("lv31+", "lv<30", "lv>30", "toxin 4", "2iv", "-flying", "-toxin", "shiny", "party")) assertFalse(hit(q, m), q);
    }

    @Test void leftoverWordsAreOnePhrase() {
        var m = mon("Mr. Mime", "psychic", 30, Rarity.COMMON, Map.of());
        assertTrue(hit("mr. mime", m));
        assertTrue(hit("iron resolve", m));
        assertTrue(hit("timid, mime", m));
        assertFalse(hit("resolve iron", m));
        assertFalse(hit("-timid", m));
        assertEquals(List.of("\"iron resolve\"", "Psychic type"), BoxRules.parse("iron resolve, psychic").terms());
    }

    @Test void anyTextIsASearchAndNeverAnError() {
        var m = mon("Mew", "psychic", 30, Rarity.COMMON, Map.of());
        for (String q : List.of("-", "+", "lv", "level", "lv+", "lv-", "lv99999", "or better", "rare or", "((", "\\", "*", "7iv", "-,-", "lv 5-", "x".repeat(5000)))
            assertDoesNotThrow(() -> BoxRules.parse(q).test().test(m), q);
        assertDoesNotThrow(() -> BoxRules.parse(null).test().test(m));
    }

    @Test void marksAreHandedBack() {
        assertEquals(java.util.Set.of("spare"), BoxRules.parse("spare, water").marks());
        assertEquals(java.util.Set.of("-keep"), BoxRules.parse("-keep").marks());
    }

    @Test void sortsPutTheBestFirst() {
        var a = mon("Bidoof", "normal", 5, Rarity.COMMON, Map.of(Theme.TEMPO, 1));
        var b = mon("Abra", "psychic", 50, null, Map.of());
        var c = mon("Zubat", "poison", 20, Rarity.EPIC, Map.of(Theme.TOXIN, 3));
        var list = new ArrayList<>(List.of(a, b, c));
        list.sort(BoxRules.order(BoxRules.Sort.RARITY)); assertEquals(List.of(c, a, b), list);
        list.sort(BoxRules.order(BoxRules.Sort.THEME)); assertEquals(List.of(c, a, b), list);
        list.sort(BoxRules.order(BoxRules.Sort.LEVEL)); assertEquals(List.of(b, c, a), list);
        list.sort(BoxRules.order(BoxRules.Sort.NEWEST)); assertEquals(List.of(c, b, a), list);
        list.sort(BoxRules.order(BoxRules.Sort.NAME)); assertEquals(List.of(b, a, c), list);
        list.sort(BoxRules.order(BoxRules.Sort.BOX)); assertEquals(List.of(a, b, c), list);
        assertEquals(BoxRules.Sort.BOX, BoxRules.sort("nonsense"));
    }

    @Test void onlyTheBestOfASpeciesIsKeptForBeingTheBest() {
        var weak = mon("Pidgey", "flying", 40, Rarity.COMMON, Map.of());
        var strong = mon("Pidgey", "flying", 3, Rarity.RARE, Map.of());
        var twin = mon("Pidgey", "flying", 3, Rarity.RARE, Map.of());
        var only = mon("Abra", "psychic", 3, null, Map.of());
        var keep = BoxRules.worthKeeping(List.of(weak, strong, twin, only));
        assertEquals(List.of("Best of your 3"), keep.get(strong.id()));
        assertEquals(List.of("Your only one"), keep.get(only.id()));
        assertFalse(keep.containsKey(weak.id()));
        assertFalse(keep.containsKey(twin.id()), "of two equal ones exactly one is kept");
        assertEquals("", BoxRules.notSpare(weak, keep));
    }

    @Test void nothingAPlayerTouchedIsEverASpare() {
        var better = mon("Pidgey", "flying", 3, Rarity.MYTHICAL, Map.of());
        var plain = mon("Pidgey", "flying", 3, Rarity.COMMON, Map.of());
        for (String flag : List.of("shiny", "special", "unique", "fused", "invested", "ivs", "nick", "item", "party", "locked", "reserved")) {
            var m = with(plain, flag);
            assertNotEquals("", BoxRules.notSpare(m, BoxRules.worthKeeping(List.of(better, m))), flag);
        }
        var trained = mon("Pidgey", "flying", BoxRules.TRAINED_LEVEL, Rarity.COMMON, Map.of());
        assertNotEquals("", BoxRules.notSpare(trained, BoxRules.worthKeeping(List.of(better, trained))));
        var themed = mon("Pidgey", "flying", 3, Rarity.COMMON, Map.of(Theme.TEMPO, 2));
        assertEquals("2 Tempo modifiers", BoxRules.notSpare(themed, BoxRules.worthKeeping(List.of(better, themed))));
        assertEquals("", BoxRules.notSpare(plain, BoxRules.worthKeeping(List.of(better, plain))));
        for (String flag : List.of("locked", "party", "reserved", "fused", "item")) assertNotEquals("", BoxRules.refuseRelease(with(plain, flag)), flag);
        assertEquals("", BoxRules.refuseRelease(with(plain, "shiny")), "a shiny can still be let go by hand, one at a time");
    }

    @Test void pressedFiltersMustAllMatch() {
        var on = BoxRules.toggle(BoxRules.toggle(List.of(), "shiny"), "fire");
        assertEquals(List.of("shiny", "fire"), on);
        var plain = mon("Vulpix", "fire", 5, Rarity.RARE, Map.of());
        assertFalse(BoxRules.filter(on).test(plain));
        assertTrue(BoxRules.filter(on).test(with(plain, "shiny")));
        assertEquals(List.of("fire"), BoxRules.toggle(on, "shiny"), "a second press switches it off");
        assertTrue(BoxRules.filter(List.of()).test(plain), "no filter shows everything");
    }

    @Test void filtersThatCannotGoTogetherReplaceEachOther() {
        assertEquals(List.of("epic"), BoxRules.toggle(List.of("rare"), "epic"));
        assertEquals(List.of("rare"), BoxRules.toggle(List.of("epic"), "rare"));
        assertEquals(List.of("water", "ice"), BoxRules.toggle(List.of("fire", "water"), "ice"), "no Pokemon has three types");
        for (String id : List.of("", "none", "keep", "Fire", "fire,shiny", "x".repeat(500))) assertEquals(List.of("shiny"), BoxRules.toggle(List.of("shiny"), id), id);
    }

    @Test void everyFilterIsUnderstoodAsItsOwnTermNotAsAName() {
        BoxRules.FILTERS.forEach((id, search) -> {
            var q = BoxRules.parse(search);
            assertEquals(1, q.terms().size(), id);
            assertFalse(q.terms().get(0).startsWith("\""), id + " must not be looked for in names");
        });
        assertEquals(26, BoxRules.FILTERS.size());
    }
}
