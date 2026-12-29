package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SharedSaveTest {
    private final SharedSave.Due due = new SharedSave.Due();
    private int saves;

    private boolean tick() { return due.tick(() -> saves++); }

    @Test void progressOfManyIsSavedOnceASecondAndARewardAtTheEndOfItsTick() {
        for (int i = 0; i < 100; i++) assertTrue(tick());
        assertEquals(0, saves, "nothing was asked for");
        for (int tick = 0; tick < 100; tick++) {
            due.within(SharedSave.SECOND);
            due.within(SharedSave.SECOND);
            tick();
        }
        assertTrue(saves >= 4 && saves <= 5, "saves: " + saves);
        saves = 0;
        due.within(SharedSave.SECOND);
        due.within(0);
        due.within(0);
        tick();
        assertEquals(1, saves);
        for (int i = 0; i < 40; i++) tick();
        assertEquals(1, saves, "the later save has nothing left to do");
    }

    @Test void nothingIsHandedOverUntilAFailedSaveWorked() {
        due.within(0);
        assertFalse(due.tick(() -> { throw new IllegalStateException("disk"); }));
        for (int i = 1; i < SharedSave.SECOND; i++) {
            due.within(0);
            assertFalse(tick(), "tried again only after a second");
        }
        assertEquals(0, saves);
        assertTrue(tick());
        assertEquals(1, saves);
    }
}
