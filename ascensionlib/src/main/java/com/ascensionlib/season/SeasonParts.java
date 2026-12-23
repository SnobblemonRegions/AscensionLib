package com.ascensionlib.season;

import com.ascensionlib.atlas.AtlasPortals;
import com.ascensionlib.atlas.Keepers;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the Charting Atlas knows of a player's season, in the words of the view. */
final class SeasonParts {
    private static final int TORN = 2;

    private SeasonParts() {}

    static List<Map<String, Object>> torn(ProgressionStore store, UUID player) {
        var out = new ArrayList<Map<String, Object>>();
        for (int n = 1; n <= TORN; n++) {
            var row = new LinkedHashMap<String, Object>();
            var torn = store.torn(player, n);
            row.put("n", n);
            row.put("owned", false);
            row.put("used", false);
            row.put("finished", torn.map(ProgressionStore.Torn::finished).orElse(false));
            row.put("opensWeek", n == 1 ? 1 : 3);
            out.add(row);
        }
        return out;
    }

    /** A small JSON object: owed, paid, type. */
    static JsonElement firstCharter(UUID player) { return JsonParser.parseString(AtlasPortals.firstCharterView(player)); }

    static List<String> keepersMet(UUID player) { return Keepers.met(player); }
}
