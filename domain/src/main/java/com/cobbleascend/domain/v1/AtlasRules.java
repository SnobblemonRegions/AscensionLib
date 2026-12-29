package com.cobbleascend.domain.v1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Charting Atlas: a fixed map of stars joined by routes, the same for every player, each player lighting their own. Home is always lit.
 * A Charter may be set in a star that is lit, or that a route joins to a lit one, and whose tier is no higher than the Charter's: the further
 * out a star, the better the Charter it asks for. Positions are not here: the page draws them (Snobblemon GUI tools/atlas_art.py keeps the
 * same star ids and routes).
 */
public final class AtlasRules {
    public static final String HOME = "home";

    /** A star: its id and the lowest Charter tier it takes (0 for home, which takes none). */
    public record Star(String id, int tier) {}

    /** A route between two stars; it has no direction. */
    public record Route(String from, String to) {
        public String id() { return from + "-" + to; }
    }

    private static final String ROUTES = "home-a1 home-a2 home-a3 a1-a4 a1-b1 a2-b1 a3-b3 a4-b2 b1-b2 b1-b3 b2-b5 b2-b4 b3-b4 b3-c1 b4-b6 b5-c2 "
            + "b6-c2 b6-c3 b6-c1 c2-c4 c3-c4 c3-c5 c4-c6 c5-c6 c6-c7";

    private final Map<String, Star> stars = new LinkedHashMap<>();
    private final List<Route> routes = new ArrayList<>();

    private AtlasRules() {
        stars.put(HOME, new Star(HOME, 0));
        int[] perTier = {4, 6, 7};
        for (int tier = 1; tier <= perTier.length; tier++)
            for (int i = 1; i <= perTier[tier - 1]; i++) {
                String id = String.valueOf((char) ('a' + tier - 1)) + i;
                stars.put(id, new Star(id, tier));
            }
        for (var pair : ROUTES.split(" ")) {
            var ends = pair.split("-");
            if (!stars.containsKey(ends[0]) || !stars.containsKey(ends[1])) throw new IllegalStateException("Atlas route to no star: " + pair);
            routes.add(new Route(ends[0], ends[1]));
        }
    }

    private static final AtlasRules DEFAULTS = new AtlasRules();

    public static AtlasRules defaults() { return DEFAULTS; }

    public List<Star> stars() { return List.copyOf(stars.values()); }

    public List<Route> routes() { return List.copyOf(routes); }

    public Star star(String id) {
        var star = stars.get(id);
        if (star == null) throw new CraftException(CraftException.Reason.ATLAS_STAR, "There is no such star");
        return star;
    }

    /** Whether a route joins these two stars. */
    public boolean joined(String a, String b) {
        for (var route : routes)
            if (route.from().equals(a) && route.to().equals(b) || route.from().equals(b) && route.to().equals(a)) return true;
        return false;
    }

    /** Whether a player who has lit {@code lit} (home aside) can set a Charter here, whatever its tier. */
    public boolean reachable(String starId, Set<String> lit) {
        var star = star(starId);
        if (star.tier() == 0) return false;
        if (lit.contains(starId)) return true;
        if (joined(HOME, starId)) return true;
        for (var other : lit) if (joined(other, starId)) return true;
        return false;
    }

    /** Refuses a Charter of {@code charterTier} for this star, saying why. */
    public void check(String starId, int charterTier, Set<String> lit) {
        var star = star(starId);
        if (!reachable(starId, lit)) throw new CraftException(CraftException.Reason.ATLAS_UNREACHABLE, "Chart an island next to this one first");
        if (charterTier < star.tier())
            throw new CraftException(CraftException.Reason.ATLAS_TIER, "This island needs a tier " + "I".repeat(star.tier()) + " Charter");
    }
}
