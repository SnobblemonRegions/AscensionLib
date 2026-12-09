package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import org.junit.jupiter.api.Test;

/** The Reclaimer's payouts (docs/RECLAIMER-AND-ALTAR.md): rarity alone, a daily full-rate allowance, then a quarter. */
class ReclaimerTest {
    @Test void dustFollowsRarityAndNothingElse() {
        long[] expected = {3, 10, 35, 110, 400, 1500};
        for (var rarity : Rarity.values()) assertEquals(expected[rarity.ordinal()], Reclaimer.dust(rarity), rarity.name());
    }

    @Test void aHigherRarityAlwaysPaysMore() {
        for (var rarity : Rarity.values())
            if (rarity.ordinal() > 0) assertTrue(Reclaimer.dust(rarity) > Reclaimer.dust(Rarity.values()[rarity.ordinal() - 1]), rarity.name());
    }

    @Test void theFirstTwentyAreFullThenAQuarter() {
        assertEquals(110, Reclaimer.payout(Rarity.EPIC, 0));
        assertEquals(110, Reclaimer.payout(Rarity.EPIC, Reclaimer.FULL_PER_DAY - 1));
        assertEquals(27, Reclaimer.payout(Rarity.EPIC, Reclaimer.FULL_PER_DAY), "110 x 25% rounds down to 27");
        assertEquals(375, Reclaimer.payout(Rarity.MYTHICAL, 500));
    }

    @Test void aReducedPayoutIsNeverZero() {
        assertEquals(1, Reclaimer.payout(Rarity.COMMON, 99), "3 x 25% is under 1, so it pays 1");
        for (var rarity : Rarity.values()) assertTrue(Reclaimer.payout(rarity, 1000) >= 1, rarity.name());
    }

    @Test void aNegativeCountIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> Reclaimer.payout(Rarity.COMMON, -1));
    }

    @Test void aWholeTeamOfMythicalsCannotOutEarnTheDailyBudget() {
        // The allowance caps full-rate income, so recycling a huge PC in one day is bounded: 20 Mythicals in full, the rest a quarter.
        long total = 0;
        for (int i = 0; i < 100; i++) total += Reclaimer.payout(Rarity.MYTHICAL, i);
        assertEquals(20 * 1500 + 80 * 375, total);
    }
}
