package com.ascensionlib.season;

import com.ascensionlib.atlas.AtlasPortals;
import com.ascensionlib.atlas.Keepers;
import com.ascensionlib.atlas.TornCharters;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.UUID;

/** What the Charting Atlas knows of a player's season, in the words of the view. */
final class SeasonParts {
    private static final int TORN = 2;

    private SeasonParts() {}

    /** The Torn Charters as the Atlas knows them, with the week each belongs to; one it does not know is not owned. */
    static JsonArray torn(UUID player) {
        var known = JsonParser.parseString(TornCharters.view(player)).getAsJsonArray();
        var out = new JsonArray();
        for (int n = 1; n <= TORN; n++) {
            var row = new JsonObject();
            row.addProperty("n", n);
            for (var field : List.of("owned", "used", "finished")) row.addProperty(field, false);
            for (var entry : known) if (entry.getAsJsonObject().get("n").getAsInt() == n) entry.getAsJsonObject().entrySet().forEach(e -> row.add(e.getKey(), e.getValue()));
            row.addProperty("opensWeek", n == 1 ? 1 : 3);
            out.add(row);
        }
        return out;
    }

    /** A small JSON object: owed, paid, type. */
    static JsonElement firstCharter(UUID player) { return JsonParser.parseString(AtlasPortals.firstCharterView(player)); }

    static List<String> keepersMet(UUID player) { return Keepers.met(player); }
}
