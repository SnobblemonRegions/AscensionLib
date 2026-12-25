package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** When an island counts as stuck, and when a legendary counts as delivered. */
class PatienceTest {
    @Test void onlyTriesInARowThatMoveNothingRunOut() {
        var patience = new Patience();
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < Patience.TRIES; i++) patience.stuck("the disk");
            patience.moved();
        }
        for (int i = 0; i < Patience.TRIES; i++) patience.stuck("the disk");
        assertThrows(IllegalStateException.class, () -> patience.stuck("the disk"));
    }

    @Test void aCatchIsStruckOffAtLogoutOnlyWhenItSurelyLeftItsPlayer() {
        UUID ann = new UUID(1, 1), bob = new UUID(1, 2);
        assertFalse(HandedOver.settledOnLeaving(ann, ann, false), "still with them, but not known to be saved");
        assertFalse(HandedOver.settledOnLeaving(ann, null, false), "no place proves nothing: their next login looks");
        assertTrue(HandedOver.settledOnLeaving(ann, null, true), "released or listed while they were here");
        assertTrue(HandedOver.settledOnLeaving(ann, bob, false), "traded");
    }
}
