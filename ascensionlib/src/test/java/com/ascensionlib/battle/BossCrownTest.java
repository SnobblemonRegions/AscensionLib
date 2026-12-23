package com.ascensionlib.battle;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A Charter boss's battle terms: what is sent to the battle script, and the one line that is read back from it. */
class BossCrownTest {
    @Test void theLineThatPutsAStarOutIsReadWithTheTypeItTaught() {
        assertEquals("Fighting", BossCrown.starOut("|-message|Mr. Mime's crown loses a star! It guards against Fighting moves from now on.").learned());
        assertEquals("", BossCrown.starOut("|-message|Farfetch'd's crown loses a star!").learned());
        assertNull(BossCrown.starOut("|-message|Garchomp is still winded!"));
        assertNull(BossCrown.starOut("|move|p1a: x's crown loses a star!|Tackle"));
        assertNull(BossCrown.starOut(null));
    }

    @Test void theScriptStillSaysThatLine() throws IOException {
        try (var script = BossCrown.class.getResourceAsStream("/assets/ascensionlib/showdown/ascension-fx.js")) {
            var text = new String(script.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("${this.name}'s crown loses a star! It guards against ${worst[0]} moves from now on."));
            for (var effect : new BossCrown(1, List.of("Fire"), true).effects()) assertTrue(text.contains("'" + effect.affixId() + "'"), effect.affixId());
        }
    }

    @Test void aHunterHasTheHideAndNoCrown() {
        assertEquals(List.of("boss_hide"), new BossCrown(0, List.of("Fire"), true).effects().stream().map(e -> e.affixId()).toList());
        assertEquals(List.of("boss_hide", "crown", "crown_guard", "crown_guard"), new BossCrown(2, List.of("Fire", "Ice"), false).effects().stream().map(e -> e.affixId()).toList());
    }
}
