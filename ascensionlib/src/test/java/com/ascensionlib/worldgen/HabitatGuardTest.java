package com.ascensionlib.worldgen;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class HabitatGuardTest {
    private static boolean holds(Map<String, Set<Long>> references) { return HabitatGuard.holdsOurs(references, ResourceLocation::parse); }

    @Test
    void onlyOurStructuresKeepAHabitatOut() {
        assertTrue(holds(Map.of("minecraft:end_city", Set.of(1L), "ascensionlib:hollow_moon", Set.of(2L))));
        assertFalse(holds(Map.of("minecraft:end_city", Set.of(1L), "cobblemon:ruins/x", Set.of(3L))));
        assertFalse(holds(Map.of("ascensionlib:hollow_moon", Set.of())), "a chunk may keep the name of a structure that does not touch it");
        assertFalse(HabitatGuard.holdsOurs(Map.of("unknown", Set.of(1L)), name -> null));
    }
}
