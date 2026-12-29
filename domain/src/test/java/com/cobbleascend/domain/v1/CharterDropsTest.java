package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** The inks and the seal: the rates the owner approved. */
class CharterDropsTest {
    private static void check(Function<RandomGenerator, Map<MaterialId, Long>> drop, long ink, int sealPercent, int blackInkPercent) {
        var random = new SplittableRandom(7);
        int rolls = 20_000;
        long seals = 0, black = 0;
        for (int i = 0; i < rolls; i++) {
            var got = drop.apply(random);
            assertEquals(ink, got.get(MaterialId.SURVEYORS_INK));
            assertTrue(CharterRules.MATERIALS.containsAll(got.keySet()), "only Charter materials: " + got);
            seals += got.getOrDefault(MaterialId.CARTOGRAPHERS_SEAL, 0L);
            black += got.getOrDefault(MaterialId.BLACK_INK, 0L);
        }
        assertEquals(sealPercent, seals * 100.0 / rolls, 1.5);
        assertEquals(blackInkPercent, black * 100.0 / rolls, 1.5);
    }

    @Test void aCelestialBossDropsMoreTheBiggerItsMeteor() {
        check(random -> CharterDrops.celestial(MeteorRewards.Size.SMALL, random), 1, 10, 5);
        check(random -> CharterDrops.celestial(MeteorRewards.Size.MEDIUM, random), 2, 25, 15);
        check(random -> CharterDrops.celestial(MeteorRewards.Size.LARGE, random), 4, 100, 50);
    }

    @Test void aPrestigeBoxAlwaysHoldsASeal() { check(CharterDrops::prestigeBox, 3, 100, 25); }
}
