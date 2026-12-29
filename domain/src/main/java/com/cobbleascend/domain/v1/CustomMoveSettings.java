package com.cobbleascend.domain.v1;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Set;

/**
 * How many moves of their own a player may make (docs/SIGNATURE-MOVES.md; owner, 2026-12-26): the first is free, every further one takes a Master Disc, which a
 * finished Route Charter holds now and then.
 *
 * @param freeMoves    moves a player may make without a disc
 * @param discPercent  how often a finished Charter pays a Master Disc, by its tier from 1
 */
public record CustomMoveSettings(int freeMoves, List<Integer> discPercent) {
    public static final int TIERS = 3;
    public static final CustomMoveSettings DEFAULTS = new CustomMoveSettings(1, List.of(3, 5, 8));

    public CustomMoveSettings {
        discPercent = List.copyOf(discPercent);
        if (freeMoves < 0 || freeMoves > 100) throw new IllegalArgumentException("freeMoves is 0-100");
        if (discPercent.size() != TIERS || discPercent.stream().anyMatch(p -> p < 0 || p > 100)) throw new IllegalArgumentException("A Master Disc chance is 0-100 percent");
    }

    public int percent(int tier) { return discPercent.get(Math.clamp(tier, 1, TIERS) - 1); }

    JsonObject toJson() {
        var o = new JsonObject();
        o.addProperty("freeMoves", freeMoves);
        for (int t = 1; t <= TIERS; t++) o.addProperty("masterDiscPercentTier" + t, percent(t));
        return o;
    }

    static CustomMoveSettings fromJson(JsonObject o, CustomMoveSettings base) {
        var known = Set.of("freeMoves", "masterDiscPercentTier1", "masterDiscPercentTier2", "masterDiscPercentTier3");
        for (var key : o.keySet()) if (!known.contains(key) && !key.startsWith("_")) throw new IllegalArgumentException("unknown setting \"" + key + "\"");
        return new CustomMoveSettings(Tunables.intOf(o, "freeMoves", base.freeMoves),
                java.util.stream.IntStream.rangeClosed(1, TIERS).mapToObj(t -> Tunables.intOf(o, "masterDiscPercentTier" + t, base.percent(t))).toList());
    }
}
