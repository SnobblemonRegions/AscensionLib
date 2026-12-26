package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.CraftException.Reason;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AtlasRulesTest {
    private final AtlasRules atlas = AtlasRules.defaults();

    private Reason refused(String star, int tier, Set<String> lit) {
        return assertThrows(CraftException.class, () -> atlas.check(star, tier, lit)).reason();
    }

    @Test void theMapIsHomeAndSeventeenStarsAllReachableFromHome() {
        assertEquals(18, atlas.stars().size());
        assertEquals(25, atlas.routes().size());
        var seen = new HashSet<String>();
        var queue = new ArrayDeque<String>();
        queue.add(AtlasRules.HOME);
        while (!queue.isEmpty()) {
            var next = queue.poll();
            if (!seen.add(next)) continue;
            for (var star : atlas.stars()) if (atlas.joined(next, star.id())) queue.add(star.id());
        }
        assertEquals(18, seen.size());
    }

    @Test void aNewPlayerCanOnlyChartTheStarsNextToHome() {
        for (var id : new String[] {"a1", "a2", "a3"}) atlas.check(id, 1, Set.of());
        assertEquals(Reason.ATLAS_UNREACHABLE, refused("a4", 1, Set.of()));
        assertEquals(Reason.ATLAS_UNREACHABLE, refused("b1", 3, Set.of()));
        assertEquals(Reason.ATLAS_UNREACHABLE, refused(AtlasRules.HOME, 3, Set.of()));
        assertEquals(Reason.ATLAS_STAR, refused("z9", 3, Set.of()));
    }

    @Test void aLitStarOpensItsNeighboursAndCanBeRunAgain() {
        atlas.check("a4", 1, Set.of("a1"));
        atlas.check("a1", 1, Set.of("a1"));
        atlas.check("b1", 2, Set.of("a1"));
    }

    @Test void aStarTakesItsTierOrBetter() {
        assertEquals(Reason.ATLAS_TIER, refused("b1", 1, Set.of("a1")));
        atlas.check("b1", 3, Set.of("a1"));
        assertEquals(Reason.ATLAS_TIER, refused("c1", 2, Set.of("b3")));
        atlas.check("c1", 3, Set.of("b3"));
    }
}
