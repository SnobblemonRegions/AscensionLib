package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AtlasTabsTest {
    private static AtlasTabs after(int maps) { return AtlasTabs.of(true, maps, false, false); }

    @Test void withoutASeasonEverythingIsThere() { assertEquals(AtlasTabs.ALL, AtlasTabs.of(false, 0, false, false)); }

    @Test void partsOpenOneAfterAnother() {
        assertEquals(new AtlasTabs(false, false, false, false, false, false), after(1));
        assertEquals(new AtlasTabs(true, false, false, false, false, false), after(2));
        assertEquals(new AtlasTabs(true, true, true, false, false, false), after(3));
        assertEquals(new AtlasTabs(true, true, true, true, false, false), after(5));
        assertEquals(new AtlasTabs(false, false, false, false, true, true), AtlasTabs.of(true, 0, true, true));
    }

    @Test void mapsAreNotedOneByOneAndVeteransCountByTheirStars() {
        var marks = new HashSet<String>();
        for (int i = 1; i <= AtlasTabs.NOTED; i++) {
            marks.add(AtlasTabs.next(marks));
            assertEquals(i, AtlasTabs.maps(marks, 0));
        }
        assertNull(AtlasTabs.next(marks));
        assertEquals(17, AtlasTabs.maps(Set.of("map:1"), 17));
        assertEquals(0, AtlasTabs.maps(Set.of("gate", "met:moon"), 0));
    }
}
