package com.cobbleascend.domain.v1;

import java.util.List;
import java.util.Map;

/**
 * The Professor's daily goal (owner, 2026-12-15): every collected Bench study adds to one server-wide target for the UTC day. Each day one family is in the
 * <em>spotlight</em> and its studies count double. When the target is met, the family with the most studies that day gets a boosted shiny chance for
 * {@link #BOOST_MILLIS}. Nothing here pays a currency: the prize is shared and comes from the world's own spawns.
 *
 * <p>Rules, all pure so they can be tested without a store:
 * <ul>
 *   <li>The target is {@link #TARGET_PER_RESEARCHER} per trainer who collected a study the day before, kept between {@link #MIN_TARGET} and {@link #MAX_TARGET}.</li>
 *   <li>One trainer adds at most {@link #PLAYER_CAP} collected studies a day, so a goal needs company (a spotlight study is worth 2, so at most 12 points each).</li>
 *   <li>The day is the UTC day, as the serum limits are.</li>
 * </ul>
 */
public final class DailyGoal {
    private DailyGoal() {}

    public static final int MIN_TARGET = 15, MAX_TARGET = 150, TARGET_PER_RESEARCHER = 3, PLAYER_CAP = 6, SPOTLIGHT_WEIGHT = 2;
    /** How long the shiny boost lasts from the moment the goal fills, and how many times likelier a shiny is on a boosted family's wild spawns. */
    public static final long BOOST_MILLIS = 24L * 3_600_000;
    public static final int BOOST_FACTOR = 3;
    private static final long DAY_MILLIS = 86_400_000L;

    /** The UTC day number (days since 1970-01-01). */
    public static long dayOf(long millis) { return Math.floorDiv(millis, DAY_MILLIS); }

    /** When the UTC day after {@code day} starts, in epoch millis (the goal's reset). */
    public static long endOf(long day) { return (day + 1) * DAY_MILLIS; }

    /** Today's target from the number of trainers who collected a study yesterday. */
    public static int targetFor(int researchersYesterday) {
        return Math.max(MIN_TARGET, Math.min(MAX_TARGET, Math.max(0, researchersYesterday) * TARGET_PER_RESEARCHER));
    }

    /**
     * The day's spotlight family: the same for everyone, different each day, and stable if the list is the same. {@code candidates} are family ids (any
     * order; sorted here), normally the families that can spawn in the wild. Empty when there is nobody to choose.
     */
    public static String spotlight(List<String> candidates, long day) {
        if (candidates.isEmpty()) return "";
        var sorted = candidates.stream().sorted().toList();
        long mixed = day * 0x9E3779B97F4A7C15L;                                              // a multiplicative hash, so neighbouring days land far apart
        mixed ^= mixed >>> 29;
        return sorted.get((int) Math.floorMod(mixed, (long) sorted.size()));
    }

    /** What one collected study adds to the goal: {@link #SPOTLIGHT_WEIGHT} in the spotlight family, else 1. */
    public static int weight(String familyId, String spotlight) {
        return !spotlight.isEmpty() && spotlight.equals(familyId) ? SPOTLIGHT_WEIGHT : 1;
    }

    /** How much of a trainer's collected study counts: nothing once they have given {@link #PLAYER_CAP} that day. */
    public static boolean counts(int collectedByPlayerToday) { return collectedByPlayerToday < PLAYER_CAP; }

    /** The family with the most counted studies; ties go to the spotlight family, then to the first by id. Empty when nothing was counted. */
    public static String leadingFamily(Map<String, Integer> studiesByFamily, String spotlight) {
        String best = "";
        int most = 0;
        for (var entry : new java.util.TreeMap<>(studiesByFamily).entrySet()) {
            int n = entry.getValue();
            if (n > most || (n == most && n > 0 && entry.getKey().equals(spotlight))) { best = entry.getKey(); most = n; }
        }
        return best;
    }

    /** Whether an extra shiny roll should turn this spawn shiny: {@code roll} is a uniform [0,1) number, {@code baseRate} Cobblemon's 1-in-N. */
    public static boolean boostedShiny(double roll, double baseRate) {
        if (baseRate <= 1) return false;
        return roll < (BOOST_FACTOR - 1) / baseRate;                                        // the natural roll already gave 1/N; this adds the rest of BOOST_FACTOR/N
    }

    /** The goal as the board and the commands show it. */
    public record State(long day, int target, int progress, String spotlight, boolean complete, String boostFamily, long boostUntilMillis) {
        public boolean boostActive(long now) { return !boostFamily.isEmpty() && now < boostUntilMillis; }
        public int percent() { return target <= 0 ? 0 : Math.min(100, progress * 100 / target); }
    }
}
