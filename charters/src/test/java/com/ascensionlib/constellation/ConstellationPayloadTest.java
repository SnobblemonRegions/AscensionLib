package com.ascensionlib.constellation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.StarRules;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ConstellationPayloadTest {
    /** Every slot a player can carry a star in: 36 inventory, 4 armour and the off hand. */
    private static final int CARRIED = 41;

    /** Nobody has found a star, and each has already been made by someone: the most an unfound entry can say. */
    private static Map<String, String> allTaken(StarRules rules) {
        return rules.stars().stream().collect(Collectors.toMap(s -> s.id(), s -> "A".repeat(16)));
    }

    @Test
    void anUnfoundStarSendsItsRiddleAndNeverItsNameOrItem() {
        var rules = StarRules.defaults();
        var book = ConstellationNet.book(rules, Set.of(), Map.of());
        assertEquals(rules.stars().size(), book.size());
        var json = new Gson().toJson(book);
        for (var field : List.of("\"name\"", "\"family\"", "\"item\"", "\"firstBy\""))
            assertFalse(json.contains(field), field + " reached the page for a star nobody found");
        for (var item : rules.craftItems().values()) assertFalse(json.contains(item), item + " reached the page");
        var order = List.copyOf(rules.stars());
        for (int i = 0; i < order.size(); i++) assertEquals(rules.riddle(order.get(i).id()), book.get(i).words());
    }

    @Test
    void aFoundStarSaysWhatItDoesAndHowToMakeIt() {
        var rules = StarRules.defaults();
        var entry = ConstellationNet.book(rules, Set.of("on_knockout"), Map.of("on_knockout", "Ashen")).get(0);
        assertEquals("Knockout", entry.name());
        assertEquals("minecraft:iron_sword", entry.item());
        assertEquals(rules.star("on_knockout").phrase(), entry.words());
        assertEquals("Ashen", entry.firstBy());
    }

    @Test
    void theOfferCountsTheSocketsThisPrestigeWouldOpen() {
        var rules = StarRules.defaults();
        assertEquals(0, ConstellationNet.openSockets(rules, 0));
        assertEquals(2, ConstellationNet.openSockets(rules, 1));
        assertEquals(2, ConstellationNet.openSockets(rules, 5));
        assertEquals(3, ConstellationNet.openSockets(rules, 6));
        assertEquals(4, ConstellationNet.openSockets(rules, 10));
    }

    @Test
    void withoutThePrestigeModThereIsNoOfferAndNothingToPerform() {
        // the mod is not on the test class path: both answers are empty and the arguments are never touched
        assertTrue(PrestigeLink.status(null, null).isEmpty());
        assertTrue(PrestigeLink.prestige(null, null).isEmpty());
    }

    @Test
    void aFullOrAnEmptyBookAndAnInventoryOfStarsStillFitOnePageEvent() {
        var rules = StarRules.defaults();
        var everything = rules.stars().stream().map(s -> s.id()).collect(Collectors.toSet());
        var longest = rules.stars().stream().max(Comparator.comparingInt(s -> s.id().length() + s.name().length() + s.phrase().length())).orElseThrow();
        var items = new ArrayList<ConstellationPayloads.Item>();
        for (int i = 0; i < CARRIED; i++)
            items.add(new ConstellationPayloads.Item(UUID.randomUUID().toString(), longest.id(), longest.name(), longest.family(),
                    longest.socket().id(), longest.phrase()));
        var sockets = new ArrayList<ConstellationPayloads.Socket>();
        for (int i = 0; i < 4; i++)
            sockets.add(new ConstellationPayloads.Socket("twist", i, true, 10, "ascended", longest.id(), longest.name(), longest.family(), longest.phrase()));
        var odds = List.of(new ConstellationPayloads.Odd("warped", 40), new ConstellationPayloads.Odd("inverted", 25),
                new ConstellationPayloads.Odd("ascended", 10), new ConstellationPayloads.Odd("destroyed", 25));
        for (var found : List.of(everything, Set.<String>of())) {
            var view = new ConstellationPayloads.View(UUID.randomUUID().toString(), "A".repeat(32), "cobblemon:fletchinder",
                    List.of("shiny", "female"), 100, 999, sockets, true, longest.phrase().repeat(4), items, 1_000_000L, odds, "A".repeat(120),
                    ConstellationNet.book(rules, found, allTaken(rules)), 1_000_000L, Map.of("when", 4, "then", 4, "twist", 8, "crown", 8),
                    new ConstellationPayloads.Prestige(false, false, false, false, "A".repeat(120), 3, 4, 4, 0, 3));
            int size = new Gson().toJson(view).length();
            System.out.println("Constellation page event with " + found.size() + " stars found: " + size + " characters");
            assertTrue(size < WebUi.MAX_EVENT, "the page event would be dropped at " + size + " characters");
        }
    }
}
