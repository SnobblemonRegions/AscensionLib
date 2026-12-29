package com.cobbleascend.store;

import java.util.Objects;
import java.util.UUID;

/**
 * One thing to count for a season. {@code target} is a challenge id, or {@code light:<source>} for Starlight. With a {@code mark} it counts at most
 * once ever for that player and target; without one it adds {@code amount}.
 */
public record SeasonTick(UUID player, String target, String mark, int amount) {
    public SeasonTick {
        Objects.requireNonNull(player);
        Objects.requireNonNull(target);
        mark = mark == null ? "" : mark;
        if (amount < 1) throw new IllegalArgumentException("Nothing to count: " + amount);
    }
}
