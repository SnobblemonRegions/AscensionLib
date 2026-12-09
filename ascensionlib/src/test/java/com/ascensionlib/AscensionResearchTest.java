package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The raid catch hook's fallbacks: with no running library (as here, no store) it must hand CobbleRaids its own chance back. */
class AscensionResearchTest {
    private static final UUID PLAYER = new UUID(7, 7);

    @Test void withoutTheLibraryRunningTheBaseComesBack() {
        assertEquals(0.12, AscensionResearch.raidCatchChance(PLAYER, "cobblemon:garchomp", 0.12));
        assertEquals(0.40, AscensionResearch.raidCatchChance(PLAYER, "garchomp", 0.40));
    }

    @Test void badInputNeverThrowsAndNeverRaisesAChance() {
        assertEquals(0, AscensionResearch.raidCatchChance(PLAYER, "garchomp", Double.NaN));
        assertEquals(0, AscensionResearch.raidCatchChance(PLAYER, "garchomp", -1));
        assertEquals(1.0, AscensionResearch.raidCatchChance(PLAYER, "garchomp", 3));
        assertEquals(0.1, AscensionResearch.raidCatchChance(null, null, 0.1));
        assertEquals(0.1, AscensionResearch.raidCatchChance(PLAYER, "", 0.1));
    }

    @Test void researchQuestionsAnswerNoWithoutTheLibraryAndNeverThrow() {
        assertEquals(0, AscensionResearch.familyLevel(PLAYER, "cobblemon:garchomp"));
        assertEquals(0, AscensionResearch.familyLevel(null, null));
        assertFalse(AscensionResearch.fullyResearched(PLAYER, "garchomp"));
        assertFalse(AscensionResearch.fullyResearched(null, ""));
    }
}
