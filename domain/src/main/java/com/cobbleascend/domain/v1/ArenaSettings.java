package com.cobbleascend.domain.v1;

import com.google.gson.JsonObject;
import java.util.Set;

/**
 * The Arena and its Gym League (docs/gym-league/README.md).
 *
 * @param open    whether everyone may go in; while false only staff can, so the owner can try it first
 * @param hearts  how many lost fights end a run
 */
public record ArenaSettings(boolean open, int hearts) {
    public static final ArenaSettings DEFAULTS = new ArenaSettings(false, 3);
    public static final int MOST_HEARTS = 5;

    public ArenaSettings {
        if (hearts < 1 || hearts > MOST_HEARTS) throw new IllegalArgumentException("hearts is 1-" + MOST_HEARTS);
    }

    JsonObject toJson() {
        var o = new JsonObject();
        o.addProperty("open", open);
        o.addProperty("hearts", hearts);
        return o;
    }

    static ArenaSettings fromJson(JsonObject o, ArenaSettings base) {
        for (var key : o.keySet()) if (!Set.of("open", "hearts").contains(key) && !key.startsWith("_")) throw new IllegalArgumentException("unknown setting \"" + key + "\"");
        boolean open = base.open;
        var e = o.get("open");
        if (e != null && !e.isJsonNull()) {
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("open must be true or false");
            open = e.getAsBoolean();
        }
        return new ArenaSettings(open, Tunables.intOf(o, "hearts", base.hearts));
    }
}
