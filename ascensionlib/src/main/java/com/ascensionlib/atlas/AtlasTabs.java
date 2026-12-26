package com.ascensionlib.atlas;

import java.util.Set;

/**
 * Which parts of the Atlas page a player has reached by playing, while a season runs: a part that is not open is not drawn, so a first visit shows
 * one thing to do. It only spares the page; no request is refused for it. Pure: what a player did is passed in.
 */
record AtlasTabs(boolean craft, boolean dials, boolean upgrade, boolean plan, boolean corrupt, boolean legends) {
    static final AtlasTabs ALL = new AtlasTabs(true, true, true, true, true, true);
    /** Finished maps after which rerolling, then the dials and upgrading, then the party plan are shown. */
    static final int CRAFT = 2, DIALS = 3, PLAN = 5;
    /** The note that a player has set a star in a Pokemon. */
    static final String STAR_SET = "starset";
    private static final String MAP = "map:";
    /** Finished maps are noted no further than this: nothing asks for more. */
    static final int NOTED = 10;

    static AtlasTabs of(boolean season, int maps, boolean starSet, boolean legends) {
        return season ? new AtlasTabs(maps >= CRAFT, maps >= DIALS, maps >= DIALS, maps >= PLAN, starSet, legends) : ALL;
    }

    /** Maps finished: as noted, or one for each star lit, for who played before notes were made. */
    static int maps(Set<String> marks, int lit) { return Math.max(lit, noted(marks)); }

    private static int noted(Set<String> marks) {
        int n = 0;
        while (marks.contains(MAP + (n + 1))) n++;
        return n;
    }

    /** The note for one more finished map, or null when enough are noted. */
    static String next(Set<String> marks) {
        int n = noted(marks);
        return n >= NOTED ? null : MAP + (n + 1);
    }
}
