package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rules;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TypeChartTest {
    private static Map<String, String> labels(List<String> defender) {
        var out = new LinkedHashMap<String, String>();
        for (var m : TypeChart.matchups(defender)) out.put(m.type(), m.label());
        return out;
    }

    @Test
    void everyTypeHasARowNamingOnlyKnownTypes() {
        assertEquals(Rules.TYPES.size(), TypeChart.rowSizes().size());
        for (var attacker : Rules.TYPES)
            for (var defender : Rules.TYPES) {
                double m = TypeChart.multiplier(attacker, List.of(defender));
                assertTrue(m == 0 || m == 0.5 || m == 1 || m == 2, attacker + " vs " + defender + " = " + m);
            }
    }

    @Test
    void fireFlyingDoublesRockAndIsImmuneToGround() {
        var charizard = labels(List.of("fire", "flying"));
        assertEquals(List.of("rock", "water", "electric", "fire", "fighting", "steel", "fairy", "grass", "bug", "ground"),
                List.copyOf(charizard.keySet()));
        assertEquals("4x", charizard.get("rock"));
        assertEquals("2x", charizard.get("water"));
        assertEquals("1/4", charizard.get("grass"));
        assertEquals("1/2", charizard.get("fire"));
        assertEquals("0", charizard.get("ground"));
    }

    @Test
    void ghostPoisonIgnoresNormalAndFighting() {
        var gengar = labels(List.of("ghost", "poison"));
        assertEquals("2x", gengar.get("ground"));
        assertEquals("2x", gengar.get("psychic"));
        assertEquals("2x", gengar.get("ghost"));
        assertEquals("2x", gengar.get("dark"));
        assertEquals("0", gengar.get("normal"));
        assertEquals("0", gengar.get("fighting"));
        assertEquals("1/4", gengar.get("bug"));
        assertEquals("1/4", gengar.get("poison"));
        assertEquals("1/2", gengar.get("fairy"));
    }

    @Test
    void knownChartCells() {
        assertEquals(0, TypeChart.multiplier("dragon", List.of("fairy")));
        assertEquals(0, TypeChart.multiplier("psychic", List.of("dark")));
        assertEquals(0, TypeChart.multiplier("poison", List.of("steel")));
        assertEquals(4, TypeChart.multiplier("ice", List.of("dragon", "ground")));       // Garchomp
        assertEquals(4, TypeChart.multiplier("fairy", List.of("dragon", "dark")));      // Hydreigon
        assertEquals(0.5, TypeChart.multiplier("Steel", List.of("WATER")));
    }

    @Test
    void unknownTypesAreNeutral() {
        assertEquals(1, TypeChart.multiplier("shadow", List.of("fire")));
        assertEquals(2, TypeChart.multiplier("water", List.of("fire", "shadow")));
        assertEquals(1, TypeChart.multiplier(null, List.of("fire")));
        assertTrue(TypeChart.matchups(List.of()).isEmpty());
    }
}
