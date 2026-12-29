package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** When a finished study is announced: once it ends, once per trainer, and never during a login's grace. */
class ResearchAlertsTest {
    @Test
    void anAlertIsDueOnlyAfterTheEndAndOnlyOnce() {
        assertFalse(ResearchAlerts.due(999, 1000, 0, false), "still running");
        assertTrue(ResearchAlerts.due(1000, 1000, 0, false), "the moment it ends");
        assertTrue(ResearchAlerts.due(5000, 1000, 0, false), "a study that ended while the trainer was away");
        assertFalse(ResearchAlerts.due(5000, 1000, 0, true), "already told");
    }

    @Test
    void aLoginHoldsTheAlertBackForItsGrace() {
        long loggedIn = 10_000;
        long notBefore = loggedIn + ResearchAlerts.LOGIN_DELAY_MILLIS;
        assertFalse(ResearchAlerts.due(loggedIn, 1000, notBefore, false));
        assertFalse(ResearchAlerts.due(notBefore - 1, 1000, notBefore, false));
        assertTrue(ResearchAlerts.due(notBefore, 1000, notBefore, false));
    }
}
