package com.ascensionlib.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;

/**
 * What the hunt panel shows (Snobblemon GUI page {@code ascensionlib_hunt}, layout tools/gen_ui_hunt.py): the Quarry's name as far as the player has
 * earned it, the tracks and the clues they gave, the catches, and whether the star is lit. Only a plain description of the run goes in and JSON comes out,
 * so it can be tested without a server.
 *
 * <p>Threat model: the panel is sent to the run's owner alone and shows nothing they have not been told in chat. The Quarry's full name is never sent,
 * only the letters its first clue gave (the first letter and the length), so a modified client cannot read ahead. Distances and directions are of the
 * nearest unread track only, which its beam already shows. The panel has no buttons and sends nothing back, so it cannot be used to claim a track or
 * a catch.
 */
final class HuntPanel {
    private HuntPanel() {}

    /** Where the run stands, in plain values. {@code clues} are the texts of the tracks read so far, in reading order. */
    record Facts(String starId, String type, String quarryName, String floor, List<String> clues, int trackCount, String nextIsland,
                 int nextMetres, String nextWay, String quarryWhere, int caught, int limit, int secondsLeft, Outcome outcome, boolean charts) {}

    enum Outcome { HUNTING, CAUGHT, BEATEN, LOST }

    private static final int MAX_LETTERS = 16;

    /** The panel as the view takes it; {@code {"on": false}} when there is nothing to show. */
    static JsonObject json(Facts f) {
        var out = new JsonObject();
        if (f == null) {
            out.addProperty("on", false);
            return out;
        }
        out.addProperty("on", true);
        out.addProperty("chip", (f.starId() == null ? "Visit" : "Star " + f.starId()) + " \u00b7 " + capital(f.type()));
        var q = new JsonObject();
        q.addProperty("rarity", f.floor());
        q.addProperty("floor", capital(f.floor()) + " or better");
        q.addProperty("level", "Lv 100");
        if (!f.clues().isEmpty()) {
            // the first clue is the first letter and the length: the only part of the name the panel ever holds
            var slots = new JsonArray();
            int n = Math.min(MAX_LETTERS, f.quarryName().length());
            for (int i = 0; i < n; i++) slots.add(i == 0 ? f.quarryName().substring(0, 1).toUpperCase(Locale.ROOT) : "");
            q.add("slots", slots);
        }
        if (f.quarryWhere() != null && !f.quarryWhere().isEmpty()) q.addProperty("where", f.quarryWhere());
        out.add("q", q);
        var tracks = new JsonArray();
        for (int i = 0; i < f.trackCount(); i++) {
            var t = new JsonObject();
            t.addProperty("title", "Track " + (i + 1));
            if (i < f.clues().size()) {
                t.addProperty("state", "done");
                t.addProperty("text", f.clues().get(i));
            } else if (i == f.clues().size() && f.nextIsland() != null && f.outcome() == Outcome.HUNTING) {
                t.addProperty("state", "next");
                t.addProperty("title", "Track " + (i + 1) + " \u00b7 " + f.nextIsland());
                t.addProperty("text", f.nextMetres() + " m " + f.nextWay());
            } else {
                t.addProperty("state", "todo");
                t.addProperty("text", "Unread");
            }
            tracks.add(t);
        }
        out.add("tracks", tracks);
        out.addProperty("caught", f.caught());
        out.addProperty("limit", f.limit());
        if (f.secondsLeft() > 0) out.addProperty("night", clock(f.secondsLeft()));
        switch (f.outcome()) {
            case CAUGHT, BEATEN -> {
                out.addProperty("star", "lit");
                out.addProperty("starText", f.charts() ? "Star charted" : "Hunt complete");
            }
            case LOST -> {
                out.addProperty("star", "lost");
                out.addProperty("starText", f.charts() ? "The Quarry got away. The star stays dark." : "The Quarry got away.");
            }
            default -> {
                out.addProperty("star", "dark");
                out.addProperty("starText", f.charts() ? "Dark until the Quarry falls" : "Catch or beat the Quarry");
            }
        }
        return out;
    }

    /** Minutes and seconds, as the Short Night's countdown. */
    static String clock(int seconds) { return (seconds / 60) + ":" + String.format(Locale.ROOT, "%02d", seconds % 60); }

    /** A distance as the panel reports it: to the nearest 5 m, so it changes (and is sent) only as often as it means something. */
    static int metres(double blocks) { return (int) Math.max(5, Math.round(blocks / 5.0) * 5); }

    private static String capital(String word) { return word == null || word.isEmpty() ? "" : Character.toUpperCase(word.charAt(0)) + word.substring(1); }
}
