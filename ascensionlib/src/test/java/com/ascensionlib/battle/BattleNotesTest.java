package com.ascensionlib.battle;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class BattleNotesTest {
    @Test void aNoteReadsWithoutItsProtocolPrefix() {
        assertEquals("Greninja's constellation lights up!", BattleNotes.textOf("|-message|Greninja's constellation lights up!"));
    }

    @Test void aBarInsideTheNoteSurvives() {
        assertEquals("left | right", BattleNotes.textOf("|-message|left | right"));
    }

    @Test void anOverlongOrMissingNoteIsStillSafe() {
        assertEquals(BattleNotes.MAX_LENGTH, BattleNotes.textOf("|-message|" + "a".repeat(500)).length());
        assertEquals("", BattleNotes.textOf(null));
    }
}
