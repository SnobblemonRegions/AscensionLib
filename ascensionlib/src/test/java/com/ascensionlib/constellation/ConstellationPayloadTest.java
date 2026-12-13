package com.ascensionlib.constellation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.StarRules;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConstellationPayloadTest {
    /** Every slot a player can carry a star in: 36 inventory, 4 armour and the off hand. */
    private static final int CARRIED = 41;

    @Test
    void aFullBookAndAnInventoryOfStarsStillFitOnePageEvent() {
        var rules = StarRules.defaults();
        var recipes = new ArrayList<ConstellationPayloads.Recipe>();
        var totals = new LinkedHashMap<String, Integer>();
        for (var star : rules.stars()) {
            recipes.add(new ConstellationPayloads.Recipe(star.name(), star.family(), star.socket().id(), rules.craftCores(star.id()),
                    rules.craftItem(star.id()), "A".repeat(16)));
            totals.merge(star.socket().id(), 1, Integer::sum);
        }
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
        var view = new ConstellationPayloads.View(UUID.randomUUID().toString(), "A".repeat(32), "cobblemon:fletchinder", List.of("shiny", "female"),
                100, 999, sockets, true, longest.phrase().repeat(4), items, 1_000_000L, odds, "A".repeat(120), recipes, 1_000_000L,
                rules.stars().size(), totals);

        int size = new Gson().toJson(view).length();
        assertTrue(size < WebUi.MAX_EVENT, "the page event would be dropped at " + size + " characters");
    }
}
