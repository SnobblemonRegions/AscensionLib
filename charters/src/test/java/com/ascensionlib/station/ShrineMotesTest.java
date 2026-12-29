package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ShrineMotesTest {
    @Test
    void aFallingStarStartsAtRestInTheSkylightAndLandsInThePool() {
        assertEquals(0.0, ShrineMotes.fraction(0), 1e-9);
        assertEquals(1.0, ShrineMotes.fraction(ShrineMotes.FLIGHT), 1e-9);
        assertEquals(1.0, ShrineMotes.fraction(ShrineMotes.FLIGHT + 10), 1e-9);       // never past the water
        assertEquals(0.0, ShrineMotes.fraction(-3), 1e-9);
    }

    @Test
    void aFallingStarGathersSpeed() {
        double last = 0, lastStep = 0;
        for (int t = 1; t <= ShrineMotes.FLIGHT; t++) {
            double now = ShrineMotes.fraction(t), step = now - last;
            assertTrue(step >= lastStep - 1e-9, "each tick covers at least as much ground as the one before: " + t);
            last = now;
            lastStep = step;
        }
    }

    @Test
    void theCrystalsChimeInKey() {
        assertTrue(ShrineMotes.PITCHES.length >= 5);
        for (float pitch : ShrineMotes.PITCHES) assertTrue(pitch >= 0.5f && pitch <= 2f, "a note a sound event can play: " + pitch);
    }
}
