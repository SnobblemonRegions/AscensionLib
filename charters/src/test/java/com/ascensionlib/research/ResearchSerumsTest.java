package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Serums;
import com.cobbleascend.store.ProgressionStore;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResearchSerumsTest {
    @Test void serumNamesAreReadHoweverAPlayerTypesThem() {
        assertEquals(Serums.Kind.FLOOR, ResearchSerums.kindOf("floor").orElseThrow());
        assertEquals(Serums.Kind.FOCUS, ResearchSerums.kindOf("Focus Serum").orElseThrow());
        assertEquals(Serums.Kind.PRIME, ResearchSerums.kindOf(" prime_serum ").orElseThrow());
        assertTrue(ResearchSerums.kindOf("serum").isEmpty());
        assertTrue(ResearchSerums.kindOf("").isEmpty());
    }

    @Test void whatASerumDidReadsAsThePlayerSeesIt() {
        var use = new ProgressionStore.SerumUse(UUID.randomUUID(), UUID.randomUUID(), Serums.Kind.FOCUS, new int[] {25, 4, 4, 4, 4, 25},
                List.of(Serums.Stat.SPEED, Serums.Stat.HP), false);
        assertEquals("Speed 25, HP 25 IV", ResearchSerums.describe(use));
        var none = new ProgressionStore.SerumUse(UUID.randomUUID(), UUID.randomUUID(), Serums.Kind.FLOOR, new int[] {31, 31, 31, 31, 31, 31},
                List.of(), false);
        assertEquals("its IVs already met the serum", ResearchSerums.describe(none));
    }

    @Test void costsNameEveryMaterialAndTheBossSamples() {
        String prime = ResearchSerums.cost(Serums.Kind.PRIME, 2);
        assertTrue(prime.contains("600"), prime);
        assertTrue(prime.contains("2 Boss Samples"), prime);
        assertTrue(ResearchSerums.cost(Serums.Kind.FLOOR, 1).contains("60"));
    }

    @Test void everyStatHasAName() {
        for (var stat : Serums.Stat.values()) assertFalse(ResearchSerums.statName(stat).isBlank());
        assertEquals("Speed and HP", ResearchSerums.statNames(List.of(Serums.Stat.SPEED, Serums.Stat.HP)));
    }
}
