package com.cobbleascend.domain.v1;

import java.util.Locale;
import java.util.Set;

/**
 * The road from a finished tier III map to owning one of the six Charter legendaries (docs/LEGENDS-TRACK.md). Every number that can be turned is
 * here. None of it is an item: marks, Super Charters, fragments and Calling Stars are counts kept for a player, so there is nothing to trade or copy.
 */
public final class LegendRules {
    private LegendRules() {}

    /** The six, each with the Charter types whose maps find its trail twice as fast. */
    public enum Legend {
        ORROWL("psychic", "steel"), RIMEWYRM("dragon", "ice"), ANVILOX("fire", "steel"),
        PHAROLUME("water", "ghost"), MYCELUNE("poison", "fairy"), CHRONUBIS("ground", "ghost");

        private final Set<String> types;

        Legend(String first, String second) { types = Set.of(first, second); }

        public Set<String> types() { return types; }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        /** Null for an id that is none of them: ids come from clients. */
        public static Legend of(String id) {
            for (var legend : values()) if (legend.id().equals(id)) return legend;
            return null;
        }
    }

    /** The tier of the star that opens the track, and of the maps that leave trail marks. */
    public static final int OPENS_AT_TIER = 3;
    public static final int MARKS_PER_CHARTER = 3;
    public static final int TRIES = 3;
    public static final int FRAGMENTS_PER_STAR = 12;
    public static final int FRAGMENTS_PER_GOLDEN_STAR = 24;
    /** In a hundred: a win that drops a whole Calling Star, and a Calling that is answered by a shiny. */
    public static final int LUCKY_STAR_PERCENT = 5, SHINY_PERCENT = 2;
    /** What losing the last try leaves. */
    public static final int LOST_FRAGMENTS = 1, LOST_MARKS = 1;
    public static final long FREE_CHARTER_MILLIS = 3 * 86_400_000L;
    public static final int FREE_CHARTERS_WAITING = 2;

    /** Trail marks one finished map leaves for the legendary its owner is tracking. */
    public static int marks(Legend tracked, String mapType, int mapTier) {
        return mapTier < OPENS_AT_TIER ? 0 : tracked.types().contains(mapType) ? 2 : 1;
    }

    /** Fragments one win pays: more the first time it is ever beaten, and one more for the first win of the week. */
    public static int fragments(boolean firstEver, boolean firstThisWeek) { return (firstEver ? 4 : 2) + (firstThisWeek ? 1 : 0); }

    /** How many free Charters wait for a player whose clock last started at {@code since}. */
    public static int freeCharters(long since, long now) {
        return (int) Math.clamp((now - since) / FREE_CHARTER_MILLIS, 0, FREE_CHARTERS_WAITING);
    }

    /** Where the clock stands once one is taken. Time past the most that can wait is lost, not saved up. */
    public static long afterFreeCharter(long since, long now) {
        return Math.max(since, now - FREE_CHARTERS_WAITING * FREE_CHARTER_MILLIS) + FREE_CHARTER_MILLIS;
    }

    /** The tier a free Charter is: the best star this player could set one in, so it is always the one they need next. */
    public static int freeCharterTier(AtlasRules atlas, Set<String> lit) {
        return atlas.stars().stream().filter(star -> atlas.reachable(star.id(), lit)).mapToInt(AtlasRules.Star::tier).max().orElse(1);
    }

    public static boolean open(AtlasRules atlas, Set<String> lit) {
        return lit.stream().anyMatch(id -> atlas.star(id).tier() >= OPENS_AT_TIER);
    }
}
