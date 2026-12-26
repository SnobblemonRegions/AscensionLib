package com.ascensionlib.atlas;

import com.cobbleascend.domain.Rarity;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;

/**
 * What the hunt panel shows (Snobblemon GUI page {@code ascensionlib_hunt}, layout tools/gen_ui_hunt.py): the map, the prize as far as the player has
 * earned it, the contract's steps, the catches, and whether the star is lit. Only a plain description of the run goes in and JSON comes out, so it
 * can be tested without a server.
 *
 * <p>Threat model: the panel is sent to the run's owner alone and shows nothing they have not been told in chat. The prize's name reaches this class
 * only as the letters that have been earned, so there is nothing here that could send the rest of it. Distances and directions are of what a beam
 * already shows. The panel has no buttons and sends nothing back, so it cannot be used to claim a step or a catch.
 */
final class HuntPanel {
    private HuntPanel() {}

    /** One line of the contract: {@code state} is done, next or todo. */
    record Row(String title, String text, String state) {}

    /** Where the run stands, in plain values. {@code letters} are the prize's name with blanks for what is not known, or null for none of it; {@code nearest}
     * is the way to the nearest wild when few are left, or null; {@code line} is what the contract asks while it is open, and why it was lost after. */
    record Facts(String starId, String map, String type, String prize, List<String> letters, Rarity floor, int level, String where, List<Row> rows,
                 String twist, int caught, int limit, int wilds, String nearest, int secondsLeft, Outcome outcome, String line, boolean charts) {}

    enum Outcome { HUNTING, CAUGHT, BEATEN, LOST }

    /** As many lines as the panel has room for. */
    static final int ROWS = 5;

    /** The panel as the view takes it; {@code {"on": false}} when there is nothing to show. */
    static JsonObject json(Facts f) {
        var out = new JsonObject();
        out.addProperty("on", f != null);
        if (f == null) return out;
        out.addProperty("chip", (f.starId() == null ? "Visit" : "Island " + f.starId()) + " \u00b7 " + ExpeditionRun.capital(f.type()));
        out.addProperty("title", f.map());
        out.addProperty("noun", f.prize());
        out.addProperty("twist", f.twist());
        var q = new JsonObject();
        q.addProperty("rarity", f.floor().name().toLowerCase(Locale.ROOT));
        q.addProperty("floor", f.floor().displayName() + " or better");
        q.addProperty("level", "Lv " + f.level());
        if (f.letters() != null) {
            var slots = new JsonArray();
            f.letters().forEach(slots::add);
            q.add("slots", slots);
        }
        if (f.where() != null) q.addProperty("where", f.where());
        out.add("q", q);
        var tracks = new JsonArray();
        for (var row : f.rows().subList(0, Math.min(ROWS, f.rows().size()))) {
            var t = new JsonObject();
            t.addProperty("title", ExpeditionRun.capital(row.title()));
            t.addProperty("state", row.state());
            t.addProperty("text", row.text());
            tracks.add(t);
        }
        out.add("tracks", tracks);
        out.addProperty("caught", f.caught());
        out.addProperty("limit", f.limit());
        out.addProperty("wilds", f.wilds());
        if (f.nearest() != null) out.addProperty("nearest", f.nearest());
        if (f.secondsLeft() > 0) out.addProperty("night", clock(f.secondsLeft()));
        out.addProperty("star", switch (f.outcome()) {
            case CAUGHT, BEATEN -> "lit";
            case LOST -> "lost";
            case HUNTING -> "dark";
        });
        out.addProperty("starText", switch (f.outcome()) {
            case CAUGHT, BEATEN -> f.charts() ? "Island charted" : "Contract complete";
            case LOST -> f.line() + (f.charts() ? " The island stays dark." : "");
            case HUNTING -> f.line();
        });
        return out;
    }

    /** Minutes and seconds, as the Short Night's countdown. */
    static String clock(int seconds) { return (seconds / 60) + ":" + String.format(Locale.ROOT, "%02d", seconds % 60); }

    /** A distance as the panel reports it: to the nearest 5 m, so it changes (and is sent) only as often as it means something. */
    static int metres(double blocks) { return (int) Math.max(5, Math.round(blocks / 5.0) * 5); }
}
