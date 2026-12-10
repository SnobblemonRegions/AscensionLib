package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AltarWebTest {
    @Test
    void dustStaysSingularAndCountableNamesTakeAnS() {
        assertEquals("Resonance Dust", AltarWeb.plural("Resonance Dust", 2000), "the Wishing Shrine said '2,000 Resonance Dusts' in a client");
        assertEquals("Facets", AltarWeb.plural("Facet", 150));
        assertEquals("Facet", AltarWeb.plural("Facet", 1));
        assertEquals("Apex Shards", AltarWeb.plural("Apex Shard", 60));
        assertEquals("Ability Capsules", AltarWeb.plural("Ability Capsules", 3));
    }
}
