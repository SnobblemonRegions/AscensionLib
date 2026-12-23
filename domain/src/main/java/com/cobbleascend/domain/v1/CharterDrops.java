package com.cobbleascend.domain.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Where the materials that change a Charter come from (owner, 21 Dec 2026): celestial bosses, by the meteor's size, and the reward box a prestige
 * pays. Nothing else drops them. Pure: the caller brings the dice, and must settle each drop once.
 */
public final class CharterDrops {
    private CharterDrops() {}

    /** Prestige reward boxes a player is paid in one UTC week (from Monday), so nobody prestiges only for the boxes. */
    public static final int BOXES_PER_WEEK = 3;

    /** What one celestial boss drops for one player it pays. */
    public static Map<MaterialId, Long> celestial(MeteorRewards.Size size, RandomGenerator random) {
        return switch (size) {
            case SMALL -> roll(1, 10, 5, random);
            case MEDIUM -> roll(2, 25, 15, random);
            case LARGE -> roll(4, 100, 50, random);
        };
    }

    /** What one prestige reward box holds. */
    public static Map<MaterialId, Long> prestigeBox(RandomGenerator random) { return roll(3, 100, 25, random); }

    private static Map<MaterialId, Long> roll(long ink, int sealPercent, int blackInkPercent, RandomGenerator random) {
        var drops = new EnumMap<MaterialId, Long>(MaterialId.class);
        drops.put(MaterialId.SURVEYORS_INK, ink);
        if (random.nextInt(100) < sealPercent) drops.put(MaterialId.CARTOGRAPHERS_SEAL, 1L);
        if (random.nextInt(100) < blackInkPercent) drops.put(MaterialId.BLACK_INK, 1L);
        return Collections.unmodifiableMap(drops);
    }
}
