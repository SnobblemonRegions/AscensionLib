package com.ascensionlib.laboratory;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Garrison;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class TrainerLinesTest {
    /** A trainer that says nothing after a win, and then looks past the player for minutes, seems broken. */
    @Test void aTrainerThatWonSaysWhenItMayBeTriedAgain() {
        var lines = new HashSet<String>();
        for (boolean gate : new boolean[] {true, false}) {
            for (var rank : Garrison.Rank.values()) {
                var line = GarrisonRuntime.lossLine(gate, rank);
                assertTrue(line.toLowerCase(java.util.Locale.ROOT).contains("in a few minutes"), line);
                assertTrue(line.length() <= 90, line);
                assertTrue(lines.add(line), "two trainers say the same");
            }
        }
        assertEquals(3 * 60 * 20L, Garrison.REST_TICKS, "the lines promise a few minutes");
    }
}
