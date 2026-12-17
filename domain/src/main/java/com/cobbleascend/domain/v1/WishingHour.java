package com.cobbleascend.domain.v1;

/**
 * Jirachi's waking (owner, 2026-12-16): every wish made at the Wishing Shrine adds to one server-wide meter for the UTC day, a lost wish as much as a won one.
 * When the meter is full Jirachi wakes, and for the next hour every wish at the shrine has its bright and great odds doubled. The stakes still go to the
 * stars as before, and more offerings are the point: the hour is paid for by wishes, not by a faucet.
 *
 * <p>Rules, all pure so they can be tested without a store:
 * <ul>
 *   <li>A bronze wish adds {@link #BRONZE_CHARGE}, a silver one {@link #SILVER_CHARGE}, a gold one {@link #GOLD_CHARGE}.</li>
 *   <li>One trainer adds at most {@link #PLAYER_CAP} a day, so the meter needs company (it takes at least three wishers to fill the smallest target).</li>
 *   <li>The target is {@link #TARGET_PER_WISHER} per trainer who wished the day before, kept between {@link #MIN_TARGET} and {@link #MAX_TARGET}.</li>
 *   <li>The meter resets with the UTC day, and Jirachi wakes at most once a day. Wishes made while it is awake do not charge it again.</li>
 * </ul>
 */
public final class WishingHour {
    private WishingHour() {}

    public static final int MIN_TARGET = 30, MAX_TARGET = 240, TARGET_PER_WISHER = 6, PLAYER_CAP = 12;
    public static final int BRONZE_CHARGE = 1, SILVER_CHARGE = 3, GOLD_CHARGE = 8;
    /** How long Jirachi stays awake from the wish that fills the meter, and how many times likelier a bright or a great wish is meanwhile. */
    public static final long AWAKE_MILLIS = 3_600_000L;
    public static final int ODDS_FACTOR = 2;

    /** What one wish of this tier adds to the meter. */
    public static int charge(WagerAltar.Tier tier) {
        return switch (tier) {
            case BRONZE -> BRONZE_CHARGE;
            case SILVER -> SILVER_CHARGE;
            case GOLD -> GOLD_CHARGE;
        };
    }

    /** Today's target from the number of trainers who made a wish yesterday. */
    public static int targetFor(int wishersYesterday) {
        return Math.max(MIN_TARGET, Math.min(MAX_TARGET, Math.max(0, wishersYesterday) * TARGET_PER_WISHER));
    }

    /** How much of a wish's charge counts for a trainer who has already given {@code givenToday}: all of it, a part up to the cap, or nothing. */
    public static int counted(int givenToday, int charge) {
        return Math.max(0, Math.min(charge, PLAYER_CAP - Math.max(0, givenToday)));
    }

    /** The meter as the stones and the commands show it. {@code awakeUntilMillis} is the end of the latest waking, which may have begun yesterday. */
    public record State(long day, int target, int charge, long awakeUntilMillis) {
        public boolean awake(long now) { return now < awakeUntilMillis; }
        public boolean full() { return charge >= target; }
        public int percent() { return target <= 0 ? 0 : Math.min(100, charge * 100 / target); }
    }

    /** What one wish did to the meter: its state after, how much it added, and whether it was the wish that woke Jirachi. */
    public record Update(State state, int added, boolean woke) {}
}
