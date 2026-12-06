package com.ascensionlib.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.EventFamily;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SnobblemasEventTest {
    @Test void theWindowIsTheEighteenthOfDecemberToTheEndOfTheThirdOfJanuaryEastern() {
        assertFalse(SnobblemasEvent.isOpen(Instant.parse("2026-12-18T04:59:59Z")));
        assertTrue(SnobblemasEvent.isOpen(Instant.parse("2026-12-18T05:00:00Z")));
        assertTrue(SnobblemasEvent.isOpen(Instant.parse("2027-01-04T04:59:59Z")));
        assertFalse(SnobblemasEvent.isOpen(Instant.parse("2027-01-04T05:00:00Z")));
    }

    @Test void theEventRowOffersYuletidesDuringTheEventAndAfterwardsOnlyForTinselOrAYuletide() {
        assertEquals(EventFamily.YULETIDE, SnobblemasEvent.familyShown(0, false, true));
        assertEquals(EventFamily.YULETIDE, SnobblemasEvent.familyShown(5, false, false));
        assertEquals(EventFamily.YULETIDE, SnobblemasEvent.familyShown(0, true, false));
        assertEquals(EventFamily.HAUNTING, SnobblemasEvent.familyShown(0, false, false));
    }
}
