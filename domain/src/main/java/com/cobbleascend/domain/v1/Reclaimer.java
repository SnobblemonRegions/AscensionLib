package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rarity;

/**
 * What the Reclaimer pays for an unwanted Pokemon (docs/RECLAIMER-AND-ALTAR.md). The payout depends on the Pokemon's rarity and nothing else: never on
 * the materials invested in it, so promoting, trading and reclaiming can never loop into a profit (docs/ECONOMY.md). A player's first
 * {@link #FULL_PER_DAY} reclaimed Pokemon of a UTC day pay in full and later ones pay {@link #REDUCED_PERCENT} percent, the daily chest budget's rule.
 * Balance sim: about 50 dust per player per day, 6 percent of a finished player's income.
 */
public final class Reclaimer {
    /** Dust by rarity ordinal: Common, Uncommon, Rare, Epic, Legendary, Mythical. */
    private static final long[] DUST = {3, 10, 35, 110, 400, 1500};
    public static final int FULL_PER_DAY = 20;
    public static final int REDUCED_PERCENT = 25;

    private Reclaimer() {}

    /** Dust one Pokemon of this rarity pays at full rate. */
    public static long dust(Rarity rarity) { return DUST[rarity.ordinal()]; }

    /**
     * Dust for a Pokemon that is the {@code reclaimedToday + 1}th of the player's UTC day: full for the first {@link #FULL_PER_DAY}, then the reduced
     * share, at least 1 so a reclaim never pays nothing.
     */
    public static long payout(Rarity rarity, int reclaimedToday) {
        if (reclaimedToday < 0) throw new IllegalArgumentException("A count of reclaimed Pokemon cannot be negative");
        long full = dust(rarity);
        if (reclaimedToday < FULL_PER_DAY) return full;
        return Math.max(1, full * REDUCED_PERCENT / 100);
    }
}
