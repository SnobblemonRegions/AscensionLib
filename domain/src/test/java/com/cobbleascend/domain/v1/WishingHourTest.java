package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class WishingHourTest {
    @Test
    void dearerWishesChargeMore() {
        assertEquals(1, WishingHour.charge(WagerAltar.Tier.BRONZE));
        assertEquals(3, WishingHour.charge(WagerAltar.Tier.SILVER));
        assertEquals(8, WishingHour.charge(WagerAltar.Tier.GOLD));
    }

    @Test
    void theTargetFollowsYesterdaysWishersWithinItsLimits() {
        assertEquals(WishingHour.MIN_TARGET, WishingHour.targetFor(0), "a quiet server still has a meter");
        assertEquals(WishingHour.MIN_TARGET, WishingHour.targetFor(4));
        assertEquals(60, WishingHour.targetFor(10));
        assertEquals(WishingHour.MAX_TARGET, WishingHour.targetFor(10_000));
        assertEquals(WishingHour.MIN_TARGET, WishingHour.targetFor(-3));
    }

    @Test
    void oneTrainerCannotFillTheSmallestMeterAlone() {
        assertTrue(WishingHour.PLAYER_CAP * 2 < WishingHour.MIN_TARGET, "it takes at least three wishers");
        assertEquals(8, WishingHour.counted(0, 8));
        assertEquals(4, WishingHour.counted(8, 8), "only what is left under the cap counts");
        assertEquals(0, WishingHour.counted(WishingHour.PLAYER_CAP, 1));
        assertEquals(0, WishingHour.counted(WishingHour.PLAYER_CAP + 5, 8));
        assertEquals(8, WishingHour.counted(-4, 8), "a negative count is not credit");
    }

    @Test
    void theStateKnowsWhenJirachiIsAwake() {
        var state = new WishingHour.State(5, 40, 40, 1_000);
        assertTrue(state.awake(999));
        assertFalse(state.awake(1_000));
        assertTrue(state.full());
        assertEquals(100, state.percent());
        assertEquals(50, new WishingHour.State(5, 40, 20, 0).percent());
        assertFalse(new WishingHour.State(5, 40, 39, 0).full());
    }

    @Test
    void awakeJirachiDoublesTheBrightAndGreatOddsAndNothingElse() {
        assertEquals(WagerAltar.JACKPOT_PERMILLE * 2, WagerAltar.jackpotPermille(true));
        assertEquals(WagerAltar.BIG_PERMILLE * 2, WagerAltar.bigPermille(true));
        assertEquals(WagerAltar.JACKPOT_PERMILLE, WagerAltar.jackpotPermille(false));
        assertEquals(WagerAltar.BIG_PERMILLE, WagerAltar.bigPermille(false));
        int none = 1000 - WagerAltar.jackpotPermille(true) - WagerAltar.bigPermille(true) - WagerAltar.SMALL_PERMILLE;
        assertTrue(none > 0, "there is still a chance to lose: " + none);
    }

    @Test
    void theBoostedRollMatchesTheOddsOverManyWishes() {
        var player = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        int runs = 200_000;
        int[] normal = new int[4], awake = new int[4];
        for (int i = 0; i < runs; i++) {
            normal[WagerAltar.roll("odds-" + i, player, WagerAltar.Tier.BRONZE, false, false).prizeClass().ordinal()]++;
            awake[WagerAltar.roll("odds-" + i, player, WagerAltar.Tier.BRONZE, false, true).prizeClass().ordinal()]++;
        }
        int big = WagerAltar.PrizeClass.BIG.ordinal(), jackpot = WagerAltar.PrizeClass.JACKPOT.ordinal(), small = WagerAltar.PrizeClass.SMALL.ordinal();
        assertEquals(WagerAltar.BIG_PERMILLE / 1000.0, normal[big] / (double) runs, 0.004);
        assertEquals(WagerAltar.BIG_PERMILLE * 2 / 1000.0, awake[big] / (double) runs, 0.004);
        assertEquals(WagerAltar.JACKPOT_PERMILLE * 2 / 1000.0, awake[jackpot] / (double) runs, 0.002);
        assertEquals(WagerAltar.SMALL_PERMILLE / 1000.0, awake[small] / (double) runs, 0.006, "the small class keeps its share");
    }

    @Test
    void anOrdinaryRollIsUnchangedByTheBoostedOverload() {
        var player = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
        for (int i = 0; i < 500; i++)
            assertEquals(WagerAltar.roll("same-" + i, player, WagerAltar.Tier.SILVER, true),
                    WagerAltar.roll("same-" + i, player, WagerAltar.Tier.SILVER, true, false));
    }
}
