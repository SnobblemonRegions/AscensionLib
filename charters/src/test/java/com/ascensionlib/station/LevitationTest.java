package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LevitationTest {
    @Test
    void floatsFromRestUpThenDownAndBack() {
        assertEquals(0f, Levitation.at(0), 1e-6);
        assertEquals(Levitation.HEIGHT, Levitation.at(Levitation.PERIOD / 4), 1e-6);
        assertEquals(-Levitation.HEIGHT, Levitation.at(3 * Levitation.PERIOD / 4), 1e-6);
        assertEquals(0f, Levitation.at(Levitation.PERIOD), 1e-6);
    }

    @Test
    void movesInSmallStepsAndStaysClearOfThePlinth() {
        for (int t = 0; t < 2 * Levitation.PERIOD; t += Levitation.STEP)
            assertTrue(Math.abs(Levitation.at(t + Levitation.STEP) - Levitation.at(t)) < 0.15f, "a jump at " + t);
        assertTrue(Levitation.HEIGHT < LandmarkProps.Prop.JIRACHI.lift / 2);
    }

    @Test
    void isAtRestBeforeTheCordAppears() {
        assertTrue(Levitation.SETTLE < RiteScript.TAGS_APPEAR);
    }
}
