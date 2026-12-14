package com.cobbleascend.domain.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * What a fallen meteor's celestial boss pays (docs/STARS-DESIGN.md, "Meteors"): Star Cores for everyone who took a real part, and now and then
 * Voidglass. Pure: the caller passes the meteor's size, the player's share of the damage and the number of fighters, and gets the amounts back.
 * The rolls are seeded by the encounter and the player, so a retry after a crash recomputes exactly the same amounts and the store's idempotent
 * settlement never sees a conflict.
 *
 * <p>The numbers are first-pass values for the rig, in the same shape as {@link RaidRewardBands}: they scale with {@code share x players} clamped
 * to 0.5-1.5, and a player under a quarter of an even split is paid nothing.
 */
public final class MeteorRewards {
    private MeteorRewards() {}

    /** How big the meteor was. Ids are saved and sent between mods: never rename. */
    public enum Size {
        SMALL("small", 2, 10),
        MEDIUM("medium", 5, 35),
        LARGE("large", 12, 100);

        private final String id;
        private final int cores;
        private final int voidglassPercent;

        Size(String id, int cores, int voidglassPercent) {
            this.id = id;
            this.cores = cores;
            this.voidglassPercent = voidglassPercent;
        }

        public String id() { return id; }

        /** Star Cores an even-split fighter earns. */
        public int cores() { return cores; }

        /** Percent chance of one Voidglass (before the share multiplier is applied to it, capped at 100). */
        public int voidglassPercent() { return voidglassPercent; }

        public static Size fromId(String id) {
            for (Size size : values()) if (size.id.equals(id)) return size;
            throw new IllegalArgumentException("Unknown meteor size: " + id);
        }
    }

    /** One player's payment: nothing when the share was too small. */
    public record Pay(Map<MaterialId, Long> materials, boolean tooSmall) {}

    /**
     * @param encounterId the meteor boss's own id
     * @param share       the player's share of the boss's damage, 0 to 1; missing or invalid counts as an even split
     * @param players     everyone who dealt damage
     */
    public static Pay pay(String encounterId, UUID player, Size size, double share, int players) {
        if (RaidRewardBands.tooSmall(share, players)) return new Pay(Map.of(), true);
        double m = RaidRewardBands.multiplier(share, players);
        var random = new Random(RewardSeed.of("meteor", encounterId, player));
        var materials = new EnumMap<MaterialId, Long>(MaterialId.class);
        long cores = Math.max(1L, Math.round(size.cores * m));
        materials.put(MaterialId.STAR_CORE, cores);
        // Rolled after the cores, so the cores a seed pays never depend on the Voidglass roll.
        double voidglass = Math.min(1.0, size.voidglassPercent / 100.0 * Math.min(1.0, m));
        if (random.nextDouble() < voidglass) materials.put(MaterialId.VOIDGLASS, 1L);
        return new Pay(Collections.unmodifiableMap(materials), false);
    }
}
