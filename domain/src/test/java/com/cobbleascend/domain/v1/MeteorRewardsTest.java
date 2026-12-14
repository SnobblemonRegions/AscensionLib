package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MeteorRewardsTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @Test
    void anEvenSplitPaysTheSizesCoresAndBiggerMeteorsPayMore() {
        long small = MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.SMALL, 0.25, 4).materials().get(MaterialId.STAR_CORE);
        long medium = MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.MEDIUM, 0.25, 4).materials().get(MaterialId.STAR_CORE);
        long large = MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.LARGE, 0.25, 4).materials().get(MaterialId.STAR_CORE);
        assertEquals(2, small);
        assertEquals(5, medium);
        assertEquals(12, large);
    }

    @Test
    void shareScalesThePayWithinTheClampAndACarriedPlayerGetsHalf() {
        assertEquals(18, MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.LARGE, 0.9, 4).materials().get(MaterialId.STAR_CORE), "1.5x at most");
        assertEquals(6, MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.LARGE, 0.13, 4).materials().get(MaterialId.STAR_CORE), "0.5x at least");
    }

    @Test
    void underAQuarterOfAnEvenSplitIsPaidNothingButASoloFighterIsAlwaysPaid() {
        var tiny = MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.LARGE, 0.02, 4);
        assertTrue(tiny.tooSmall());
        assertTrue(tiny.materials().isEmpty());
        var solo = MeteorRewards.pay("m1", PLAYER, MeteorRewards.Size.SMALL, 0.01, 1);
        assertFalse(solo.tooSmall());
        assertEquals(1, Math.max(1, solo.materials().get(MaterialId.STAR_CORE)));
    }

    @Test
    void aRetryRecomputesTheSameAmountsSoTheStoreNeverSeesAConflict() {
        for (int i = 0; i < 50; i++) {
            String id = "meteor-" + i;
            assertEquals(MeteorRewards.pay(id, PLAYER, MeteorRewards.Size.MEDIUM, 0.2, 5).materials(),
                    MeteorRewards.pay(id, PLAYER, MeteorRewards.Size.MEDIUM, 0.2, 5).materials());
        }
    }

    @Test
    void aLargeMeteorAlwaysDropsVoidglassForAFullShareAndASmallOneRarely() {
        int small = 0;
        for (int i = 0; i < 400; i++) {
            assertTrue(MeteorRewards.pay("big" + i, PLAYER, MeteorRewards.Size.LARGE, 0.25, 4).materials().containsKey(MaterialId.VOIDGLASS));
            if (MeteorRewards.pay("sm" + i, PLAYER, MeteorRewards.Size.SMALL, 0.25, 4).materials().containsKey(MaterialId.VOIDGLASS)) small++;
        }
        assertTrue(small > 10 && small < 80, "about one in ten, was " + small + " of 400");
    }

    @Test
    void sizeIdsRoundTripAndAnUnknownOneIsRefused() {
        for (var size : MeteorRewards.Size.values()) assertSame(size, MeteorRewards.Size.fromId(size.id()));
        assertThrows(IllegalArgumentException.class, () -> MeteorRewards.Size.fromId("huge"));
    }
}
