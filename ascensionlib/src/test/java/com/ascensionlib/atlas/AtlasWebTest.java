package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.cobbleascend.domain.v1.AtlasRules;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What the atlas page is told about each star and route. */
class AtlasWebTest {
    private final AtlasRules rules = AtlasRules.defaults();

    @Test void aNewSkyShowsHomeLitItsNeighboursOpenAndTheRestLocked() {
        var stars = AtlasWeb.starStates(rules, Set.of());
        assertEquals("lit", stars.get("home"));
        assertEquals("open", stars.get("a1"));
        assertEquals("locked", stars.get("a4"));
        var routes = AtlasWeb.routeStates(rules, Set.of());
        assertEquals("open", routes.get("home_a1"));
        assertEquals("locked", routes.get("a1_a4"));
    }

    @Test void lightingAStarChartsItsRouteAndOpensTheNextOnes() {
        var stars = AtlasWeb.starStates(rules, Set.of("a1"));
        assertEquals("lit", stars.get("a1"));
        assertEquals("open", stars.get("a4"));
        assertEquals("open", stars.get("b1"));
        var routes = AtlasWeb.routeStates(rules, Set.of("a1"));
        assertEquals("charted", routes.get("home_a1"));
        assertEquals("open", routes.get("a1_a4"));
        assertEquals("locked", routes.get("c6_c7"));
    }
}
