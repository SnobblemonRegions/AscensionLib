package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.util.*;
import org.junit.jupiter.api.Test;

class StarRulesTest {
    private final StarRules rules = StarRules.defaults();

    private static CraftException.Reason reasonOf(Runnable action) {
        return assertThrows(CraftException.class, action::run).reason();
    }

    private StarLayout rule(String when, String then) {
        return StarLayout.EMPTY.with(StarSocket.WHEN, Star.plain(when)).with(StarSocket.THEN, Star.plain(then));
    }

    // ---- the catalog -------------------------------------------------------------------------------------------

    @Test
    void theShippedCatalogLoadsAndEverySocketHasStarsToFillIt() {
        for (var socket : StarSocket.values())
            assertTrue(rules.stars().stream().anyMatch(s -> s.socket() == socket), socket.id());
    }

    @Test
    void aStarCostsFourOrEightCoresByTheSocketItFits() {
        assertEquals(4, rules.craftCores("on_knockout"));
        assertEquals(4, rules.craftCores("set_rain"));
        assertEquals(8, rules.craftCores("pass_on"));
        assertEquals(8, rules.craftCores("second_fire"));
        assertEquals(CraftException.Reason.UNKNOWN_STAR, reasonOf(() -> rules.craftCores("nope")));
    }

    private static List<String> grid(String middle, Integer... cores) {
        var cells = new ArrayList<>(Collections.nCopies(9, ""));
        for (int i : cores) cells.set(i, StarRules.CORE_CELL);
        cells.set(4, middle);
        return cells;
    }

    @Test
    void theMiddleItemPicksTheStarAndTheCoresMakeItsShape() {
        assertEquals(Optional.of("on_knockout"), rules.matchRecipe(grid("minecraft:iron_sword", 1, 3, 5, 7)));
        assertEquals(Optional.of("pass_on"), rules.matchRecipe(grid("minecraft:lead", 0, 1, 2, 3, 5, 6, 7, 8)));
        for (var star : rules.stars()) {
            var cells = StarRules.coreCells(rules.craftCores(star.id())).toArray(Integer[]::new);
            assertEquals(Optional.of(star.id()), rules.matchRecipe(grid(rules.craftItem(star.id()), cells)), star.id());
        }
    }

    @Test
    void aWrongShapeAStrayItemOrNoMiddleItemMakesNothing() {
        assertEquals(Optional.empty(), rules.matchRecipe(grid("minecraft:iron_sword", 1, 3, 5)));                  // a core short
        assertEquals(Optional.empty(), rules.matchRecipe(grid("minecraft:iron_sword", 0, 1, 2, 3, 5, 6, 7, 8)));   // the ring is for eight
        assertEquals(Optional.empty(), rules.matchRecipe(grid("minecraft:lead", 1, 3, 5, 7)));
        assertEquals(Optional.empty(), rules.matchRecipe(grid("minecraft:flint", 1, 3, 5, 7)));
        assertEquals(Optional.empty(), rules.matchRecipe(grid("", 1, 3, 5, 7)));
        var stray = new ArrayList<>(grid("minecraft:sugar", 1, 3, 5, 7));
        stray.set(0, "minecraft:dirt");
        assertEquals(Optional.empty(), rules.matchRecipe(stray));
    }

    @Test
    void everyStarHasAWrittenVersionOfEveryKindOfCorruption() {
        for (var star : rules.stars())
            for (var kind : Corruption.CHANGES) assertFalse(star.variantsOf(kind).isEmpty(), star.id() + " " + kind);
    }

    @Test
    void aStarMissingAKindOfCorruptionIsRefused() {
        var variants = List.of(new StarDefinition.StarVariant("a_warped", Corruption.WARPED, "x"),
                new StarDefinition.StarVariant("a_inverted", Corruption.INVERTED, "y"));
        assertThrows(IllegalArgumentException.class, () -> new StarDefinition("a", "A", StarSocket.WHEN, "tempo", "p", variants));
    }

    @Test
    void aCatalogWithoutAStarForASocketOrWithDuplicateIdsIsRefused() {
        var all = new ArrayList<>(rules.stars());
        var noCrown = all.stream().filter(s -> s.socket() != StarSocket.CROWN).toList();
        var weights = Map.of(Corruption.WARPED, 1, Corruption.INVERTED, 1, Corruption.ASCENDED, 1, Corruption.DESTROYED, 1);
        assertThrows(IllegalArgumentException.class, () -> new StarRules(1, noCrown, List.of(1, 1, 6, 10), weights, rules.craftCoresBySocket(), rules.craftItems(), rules.riddles()));
        var twice = new ArrayList<>(all);
        twice.add(all.get(0));
        assertThrows(IllegalArgumentException.class, () -> new StarRules(1, twice, List.of(1, 1, 6, 10), weights, rules.craftCoresBySocket(), rules.craftItems(), rules.riddles()));
    }

    @Test
    void theFirstPrestigeMustOpenBothWhenAndThen() {
        var weights = Map.of(Corruption.WARPED, 1, Corruption.INVERTED, 1, Corruption.ASCENDED, 1, Corruption.DESTROYED, 1);
        assertThrows(IllegalArgumentException.class, () -> new StarRules(1, List.copyOf(rules.stars()), List.of(1, 3, 6, 10), weights, rules.craftCoresBySocket(), rules.craftItems(), rules.riddles()));
    }

    @Test
    void parseRefusesAnUnknownKeyAndAnUnknownSchema() {
        assertThrows(IllegalArgumentException.class, () -> StarRules.parse(JsonParser.parseString("{\"schemaVersion\":2,\"catalogVersion\":1,\"rules\":{},\"stars\":[]}").getAsJsonObject()));
        assertThrows(IllegalArgumentException.class, () -> StarRules.parse(JsonParser.parseString("{\"schemaVersion\":1,\"catalogVersion\":1,\"rules\":{},\"stars\":[],\"extra\":1}").getAsJsonObject()));
    }

    // ---- sockets -----------------------------------------------------------------------------------------------

    @Test
    void socketsOpenByPrestigeRank() {
        assertEquals(List.of(), rules.openSockets(0));
        assertEquals(List.of(StarSocket.WHEN, StarSocket.THEN), rules.openSockets(1));
        assertEquals(List.of(StarSocket.WHEN, StarSocket.THEN), rules.openSockets(5));
        assertEquals(List.of(StarSocket.WHEN, StarSocket.THEN, StarSocket.TWIST), rules.openSockets(6));
        assertEquals(List.of(StarSocket.values()), rules.openSockets(10));
        assertEquals(10, rules.rankForSocket(StarSocket.CROWN));
    }

    @Test
    void aStarGoesIntoTheSocketItsKindFitsAndOnlyWhenThatSocketIsOpen() {
        var layout = rules.place(1, StarLayout.EMPTY, Star.plain("on_knockout"));
        assertEquals(Star.plain("on_knockout"), layout.get(StarSocket.WHEN));
        assertEquals(CraftException.Reason.STAR_SOCKET_CLOSED, reasonOf(() -> rules.place(1, StarLayout.EMPTY, Star.plain("pass_on"))));
        assertEquals(CraftException.Reason.STAR_SOCKET_CLOSED, reasonOf(() -> rules.place(0, StarLayout.EMPTY, Star.plain("on_knockout"))));
        assertNotNull(rules.place(6, StarLayout.EMPTY, Star.plain("pass_on")).get(StarSocket.TWIST));
    }

    @Test
    void aWorkingStarIsNeverReplacedByAStrayPlacementButAHuskIs() {
        var layout = rules.place(1, StarLayout.EMPTY, Star.plain("on_knockout"));
        assertEquals(CraftException.Reason.STAR_SOCKET_FILLED, reasonOf(() -> rules.place(1, layout, Star.plain("on_low_hp"))));
        var husk = layout.with(StarSocket.WHEN, new Star("on_knockout", Corruption.DESTROYED, null));
        assertEquals(Star.plain("on_low_hp"), rules.place(1, husk, Star.plain("on_low_hp")).get(StarSocket.WHEN));
    }

    @Test
    void aDestroyedStarCannotBeSet() {
        assertEquals(CraftException.Reason.STAR_DESTROYED,
                reasonOf(() -> rules.place(1, StarLayout.EMPTY, new Star("on_knockout", Corruption.DESTROYED, null))));
    }

    @Test
    void aStarOfAnUnknownKindIsRefused() {
        assertEquals(CraftException.Reason.UNKNOWN_STAR, reasonOf(() -> rules.place(1, StarLayout.EMPTY, Star.plain("not_a_star"))));
    }

    @Test
    void pryingEmptiesTheSocketAndAnEmptySocketCannotBePried() {
        var layout = rule("on_knockout", "set_rain");
        var pried = rules.pry(layout, StarSocket.THEN);
        assertNull(pried.get(StarSocket.THEN));
        assertNotNull(pried.get(StarSocket.WHEN));
        assertEquals(CraftException.Reason.STAR_SOCKET_EMPTY, reasonOf(() -> rules.pry(pried, StarSocket.THEN)));
        assertNotNull(layout.get(StarSocket.THEN), "the old layout is unchanged");
    }

    // ---- corruption --------------------------------------------------------------------------------------------

    @Test
    void aSeededCorruptionIsRepeatable() {
        var first = rules.corrupt(Star.plain("set_rain"), new Random(7));
        var again = rules.corrupt(Star.plain("set_rain"), new Random(7));
        assertEquals(first, again);
    }

    @Test
    void aStarIsCorruptedOnceAndADestroyedOneNeverAgain() {
        var done = new Star("set_rain", Corruption.WARPED, "set_rain_warped");
        assertEquals(CraftException.Reason.STAR_ALREADY_CORRUPTED, reasonOf(() -> rules.corrupt(done, new Random(2))));
        var husk = new Star("set_rain", Corruption.DESTROYED, null);
        assertEquals(CraftException.Reason.STAR_DESTROYED, reasonOf(() -> rules.corrupt(husk, new Random(2))));
    }

    @Test
    void everyOutcomeLandsOnAValidStarOfTheRightKind() {
        var random = new Random(99);
        var seen = EnumSet.noneOf(Corruption.class);
        for (int i = 0; i < 400; i++) {
            var result = rules.corrupt(Star.plain("echo"), random);
            seen.add(result.outcome());
            assertEquals(result.outcome(), result.star().corruption());
            if (result.outcome() == Corruption.DESTROYED) assertNull(result.star().variantId());
            else assertEquals(result.outcome(), rules.star("echo").variant(result.star().variantId()).kind());
            rules.validate(10, StarLayout.EMPTY.with(StarSocket.TWIST, result.star()));
        }
        assertEquals(EnumSet.allOf(Corruption.class), seen);
    }

    @Test
    void theOutcomesFollowTheCatalogOdds() {
        var random = new Random(2024);
        var counts = new EnumMap<Corruption, Integer>(Corruption.class);
        int runs = 40_000;
        for (int i = 0; i < runs; i++) counts.merge(rules.corrupt(Star.plain("speed_up"), random).outcome(), 1, Integer::sum);
        for (var entry : rules.corruptionOdds().entrySet()) {
            double observed = counts.getOrDefault(entry.getKey(), 0) * 100.0 / runs;
            assertEquals(entry.getValue(), observed, 1.5, entry.getKey().toString());
        }
        assertEquals(100.0, rules.corruptionOdds().values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
    }

    // ---- the rule the sockets make -----------------------------------------------------------------------------

    @Test
    void whenAndThenTogetherMakeTheRuleAndOneAloneDoesNot() {
        assertTrue(rules.activeRule(1, StarLayout.EMPTY).isEmpty());
        assertTrue(rules.activeRule(1, StarLayout.EMPTY.with(StarSocket.WHEN, Star.plain("on_knockout"))).isEmpty());
        assertTrue(rules.activeRule(1, StarLayout.EMPTY.with(StarSocket.THEN, Star.plain("set_rain"))).isEmpty());
        var rule = rules.activeRule(1, rule("on_knockout", "set_rain")).orElseThrow();
        assertEquals("When I score a knockout, it starts raining.", rule.sentence());
        assertEquals("on_knockout", rule.whenId());
        assertEquals("set_rain", rule.thenId());
        assertNull(rule.twistId());
        assertNull(rule.crownId());
    }

    @Test
    void twistAndCrownExtendTheSentence() {
        var layout = rule("on_knockout", "set_rain").with(StarSocket.TWIST, Star.plain("pass_on")).with(StarSocket.CROWN, Star.plain("second_fire"));
        var rule = rules.activeRule(10, layout).orElseThrow();
        assertEquals("When I score a knockout, it starts raining, and my next teammate inherits it, and it can fire a second time in a battle.",
                rule.sentence());
        assertEquals("pass_on", rule.twistId());
        assertEquals("second_fire", rule.crownId());
    }

    @Test
    void aSocketTheRankHasNotOpenedAddsNothing() {
        var layout = rule("on_knockout", "set_rain").with(StarSocket.TWIST, Star.plain("pass_on"));
        assertNull(rules.activeRule(1, layout).orElseThrow().twistId(), "a Pokemon traded down in rank cannot use a socket it has not earned");
        assertEquals("pass_on", rules.activeRule(6, layout).orElseThrow().twistId());
    }

    @Test
    void aDestroyedStarLeavesTheRestOfTheRuleWorkingOnlyIfItWasNotWhenOrThen() {
        var husk = new Star("pass_on", Corruption.DESTROYED, null);
        var withDeadTwist = rule("on_knockout", "set_rain").with(StarSocket.TWIST, husk);
        assertEquals("When I score a knockout, it starts raining.", rules.activeRule(6, withDeadTwist).orElseThrow().sentence());
        var deadThen = rule("on_knockout", "set_rain").with(StarSocket.THEN, new Star("set_rain", Corruption.DESTROYED, null));
        assertTrue(rules.activeRule(6, deadThen).isEmpty());
    }

    @Test
    void aCorruptedStarReadsAndFiresAsItsWrittenVersion() {
        var inverted = new Star("set_rain", Corruption.INVERTED, "set_rain_inverted");
        var layout = rule("on_low_hp", "set_rain").with(StarSocket.THEN, inverted);
        var rule = rules.activeRule(1, layout).orElseThrow();
        assertEquals("When I drop below half HP, the weather clears.", rule.sentence());
        assertEquals("set_rain_inverted", rule.thenId());
        assertEquals("on_low_hp", rule.whenId());
    }

    // ---- validation --------------------------------------------------------------------------------------------

    @Test
    void validateAcceptsEveryLegalLayoutAndRefusesBrokenOnes() {
        rules.validate(10, rule("on_knockout", "set_rain").with(StarSocket.TWIST, Star.plain("echo")).with(StarSocket.CROWN, Star.plain("second_fire")));
        rules.validate(0, StarLayout.EMPTY);
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, StarLayout.EMPTY.with(StarSocket.WHEN, Star.plain("set_rain"))),
                "a Then star in the When socket");
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1, rule("on_knockout", "set_rain").with(StarSocket.TWIST, Star.plain("echo"))),
                "a socket the rank has not opened");
        assertThrows(IllegalArgumentException.class, () -> rules.validate(1,
                StarLayout.EMPTY.with(StarSocket.WHEN, new Star("on_knockout", Corruption.WARPED, "on_knockout_inverted"))), "a version of another kind");
    }

    @Test
    void starAndLayoutRecordsRefuseInconsistentValues() {
        assertThrows(IllegalArgumentException.class, () -> new Star("set_rain", null, "set_rain_warped"));
        assertThrows(IllegalArgumentException.class, () -> new Star("set_rain", Corruption.WARPED, null));
        assertThrows(IllegalArgumentException.class, () -> new Star("set_rain", Corruption.DESTROYED, "set_rain_warped"));
        assertTrue(StarLayout.EMPTY.isEmpty());
    }
}
