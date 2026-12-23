package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * How the six legendaries are called outside the store until a player has stood on their island: a neutral id and a title. The store's own id is the
 * species' name, so it never leaves the server for someone who has not met it. The ids are saved by other mods: never rename one.
 */
public enum Keepers {
    MOON(Legend.MYCELUNE, "the Moon Keeper"), WINTER(Legend.RIMEWYRM, "the Winter Keeper"), FIRE(Legend.ANVILOX, "the Fire Keeper"),
    LIGHT(Legend.PHAROLUME, "the Light Keeper"), HOURS(Legend.CHRONUBIS, "the Keeper of Hours"), STAR(Legend.ORROWL, "the Star Keeper");

    final Legend legend;
    private final String title;

    Keepers(Legend legend, String title) {
        this.legend = legend;
        this.title = title;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Null for an id that is none of them: ids come from clients. */
    public static Keepers of(String id) {
        for (var keeper : values()) if (keeper.id().equals(id)) return keeper;
        return null;
    }

    static Keepers of(Legend legend) {
        for (var keeper : values()) if (keeper.legend == legend) return keeper;
        throw new IllegalArgumentException("No Keeper for " + legend);
    }

    /** Those whose island this player has stood on, by id. */
    public static List<String> met(UUID player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return List.of();
        var marks = store.marks(player);
        var progress = store.legends(player).progress();
        return Arrays.stream(values()).filter(k -> marks.contains(k.mark()) || LegendRuns.met(progress.get(k.legend))).map(Keepers::id).toList();
    }

    /** The note a player's first step on the island leaves. */
    String mark() { return "met:" + id(); }

    /** What a player who has or has not met it reads: "Orrowl", or "the Star Keeper". */
    String spoken(boolean met) { return met ? LegendRuns.name(legend) : title; }

    /** Every id, in the order of the lamps. */
    public static List<String> ids() { return Arrays.stream(values()).map(Keepers::id).toList(); }
}
