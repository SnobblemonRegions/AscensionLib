package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.WagerAltar;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The three tags tell the truth: a win shows its own symbol three times, a miss never does, and near misses are only as common as chance. */
class RiteScriptTest {
    @Test
    void aWinShowsItsSymbolThreeTimes() {
        var random = new Random(1);
        assertArrayEquals(new int[] {RiteScript.STAR, RiteScript.STAR, RiteScript.STAR}, RiteScript.tags(WagerAltar.PrizeClass.JACKPOT, random));
        assertArrayEquals(new int[] {RiteScript.COMET, RiteScript.COMET, RiteScript.COMET}, RiteScript.tags(WagerAltar.PrizeClass.BIG, random));
        assertArrayEquals(new int[] {RiteScript.MOON, RiteScript.MOON, RiteScript.MOON}, RiteScript.tags(WagerAltar.PrizeClass.SMALL, random));
    }

    @Test
    void aMissNeverShowsThreeOfAKindAndStagesNoNearMiss() {
        var random = new Random(2);
        int draws = 100_000, pairs = 0;
        for (int i = 0; i < draws; i++) {
            var tags = RiteScript.tags(WagerAltar.PrizeClass.NOTHING, random);
            assertFalse(tags[0] == tags[1] && tags[1] == tags[2]);
            if (tags[0] == tags[1]) pairs++;
        }
        // five symbols, triples rejected: the first two match in (25 - 5) of the (125 - 5) draws left
        assertEquals(20.0 / 120.0, pairs / (double) draws, 0.006);
    }

    @Test
    void theThirdTagTakesLongerOnlyAfterAPair() {
        int[] pair = {RiteScript.STAR, RiteScript.STAR, RiteScript.MOON}, none = {RiteScript.STAR, RiteScript.COMET, RiteScript.MOON};
        assertEquals(RiteScript.turnAt(none, 2) + RiteScript.SLOW_EXTRA, RiteScript.turnAt(pair, 2));
        assertEquals(RiteScript.turnAt(none, 1), RiteScript.turnAt(pair, 1));
        assertTrue(RiteScript.revealAt(pair) <= 20 * 9, "the answer comes within about eight seconds");
        assertTrue(RiteScript.TAGS_APPEAR > RiteScript.LIGHT_FROM + RiteScript.LIGHT_GAP * 5, "all six crystals are lit before the tags hang");
    }

    @Test void theHungTagsStopFlippingBeforeTheyLand() {
        for (int[] tags : new int[][] {{0, 0, 0}, {1, 2, 3}, {2, 2, 4}}) {
            for (int i = 0; i < 3; i++) {
                var spins = RiteScript.spins(tags, i);
                assertTrue(spins.size() > 0, "tag " + i + " never flips");
                assertTrue(spins.get(0) > RiteScript.TAGS_APPEAR + 2);
                for (int n = 1; n < spins.size(); n++) assertTrue(spins.get(n) - spins.get(n - 1) >= RiteScript.FLIP, "flips run into each other");
                assertTrue(spins.get(spins.size() - 1) + RiteScript.FLIP <= RiteScript.turnAt(tags, i) - 4, "still flipping as it lands");
            }
        }
    }

    @Test
    void onlyALostWishStaysUpForTheLaugh() {
        int[] won = {RiteScript.STAR, RiteScript.STAR, RiteScript.STAR}, lost = {RiteScript.STAR, RiteScript.STAR, RiteScript.MOON};
        assertEquals(RiteScript.LINGER, RiteScript.endAt(won) - RiteScript.revealAt(won));
        assertEquals(RiteScript.LINGER_LOST, RiteScript.endAt(lost) - RiteScript.revealAt(lost));
        // the hops are over before the statue lets go of the cord
        assertTrue(RiteScript.LAUGH_AFTER + RiteScript.HOPS * RiteScript.HOP_TICKS < RiteScript.LINGER_LOST - 1);
        assertTrue(RiteScript.HOP <= 0.2f);
    }

    @Test
    void everyTauntIsShortAndSaysMaybeNextTime() {
        for (var line : RiteScript.BANTER) {
            assertTrue(line.endsWith("Maybe next time!"), line);
            assertTrue(line.length() <= 50, line);
        }
    }

    @Test
    void theWakingShowOutlastsItsComet() {
        // the comet starts 34 ticks in, flies 36 and bursts 3 later; the show must not end before the burst has been seen
        assertTrue(RiteScript.WAKING_TICKS >= 34 + 36 + 3 + 10, "the waking show has room for its comet: " + RiteScript.WAKING_TICKS);
    }

    @Test
    void theMeterLineFadesAfterFifteenSeconds() {
        assertTrue(RiteScript.barShowing(1_000, 1_000));
        assertTrue(RiteScript.barShowing(1_000, 1_299), "still there just before 15 seconds");
        assertFalse(RiteScript.barShowing(1_000, 1_300), "gone at 15 seconds");
        assertFalse(RiteScript.barShowing(1_000, 5_000));
    }
}
