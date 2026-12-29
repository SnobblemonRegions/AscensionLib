package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import java.nio.file.Path;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Atlas's part of a season: nothing is paid twice, a repeat gives the first answer, and a crash leaves all or nothing. */
class AtlasSeasonStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID PLAYER = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666"), OTHER = new UUID(1, 2);
    private static final String KIND = "meteor_small";

    @TempDir Path dir;
    private Faults faults = Faults.NONE;
    private ProgressionStore store;

    @BeforeEach void open() {
        store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withFaults(point -> faults.at(point)));
    }

    @AfterEach void close() { store.close(); }

    private long cores(UUID player) {
        return store.undeliveredVouchers(player).stream().filter(v -> v.material() == MaterialId.STAR_CORE).mapToLong(v -> v.outstanding()).sum();
    }

    @Test void theFirstMeteorAlwaysPaysAndLaterOnesNeedARealPart() {
        var first = UUID.randomUUID();
        assertEquals("EARLY", store.payEarlyCore(first, KIND, PLAYER, false));
        assertEquals("TOO_SMALL", store.payEarlyCore(UUID.randomUUID(), KIND, PLAYER, false));
        assertEquals("EARLY", store.payEarlyCore(UUID.randomUUID(), KIND, PLAYER, true));
        assertEquals("EARLY", store.payEarlyCore(first, KIND, PLAYER, true), "a repeat is the first answer");
        assertEquals(2, cores(PLAYER));
        assertEquals("EARLY", store.payEarlyCore(first, KIND, OTHER, false), "each player for themself");
    }

    @Test void eightEarlyCoresAndNoMore() {
        for (int i = 0; i < 8; i++) assertEquals("EARLY", store.payEarlyCore(UUID.randomUUID(), KIND, PLAYER, true));
        var ninth = UUID.randomUUID();
        assertEquals("EARLY_FULL", store.payEarlyCore(ninth, KIND, PLAYER, true));
        assertEquals("EARLY_FULL", store.payEarlyCore(ninth, KIND, PLAYER, true));
        assertEquals("TOO_SMALL", store.payEarlyCore(UUID.randomUUID(), KIND, PLAYER, false));
        assertEquals(8, cores(PLAYER));
        assertEquals(8, store.earlyCores(PLAYER));
        assertEquals("EARLY_FULL", store.earlyAnswer(ninth, PLAYER));
        assertNull(store.earlyAnswer(UUID.randomUUID(), PLAYER));
    }

    @Test void aMeteorPaidInFullIsNotPaidAgainEarly() {
        var meteor = UUID.randomUUID();
        new EncounterRewards(store).settle(new EncounterRewards.Settlement(meteor.toString(), EncounterRewards.EncounterOutcome.VICTORY, KIND,
                java.util.List.of(new EncounterRewards.Payout(PLAYER, java.util.Map.of(MaterialId.STAR_CORE, 2L)))));
        assertEquals("ALREADY_GRANTED", store.payEarlyCore(meteor, KIND, PLAYER, true));
        assertEquals(0, cores(PLAYER));
    }

    @Test void aCrashPaysAllOrNothing() {
        for (var point : Faults.Point.values()) {
            var meteor = UUID.randomUUID();
            faults = at -> { if (at == point) throw new IllegalStateException("crash"); };
            try { store.payEarlyCore(meteor, KIND, OTHER, true); } catch (RuntimeException crash) { /* asked again below */ }
            faults = Faults.NONE;
            assertEquals("EARLY", store.payEarlyCore(meteor, KIND, OTHER, true));
        }
        assertEquals(Faults.Point.values().length, cores(OTHER));
        assertEquals(Faults.Point.values().length, store.earlyCores(OTHER));
    }

    @Test void marksAreNotedOnce() {
        assertTrue(store.mark(PLAYER, "met:moon"));
        assertFalse(store.mark(PLAYER, "met:moon"));
        assertEquals(java.util.Set.of("met:moon"), store.marks(PLAYER));
        assertTrue(store.marks(OTHER).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.mark(PLAYER, "Not A Mark"));
    }

    @Test void aTornCharterIsRolledOnceCaughtOnceAndFinishedForGood() {
        assertTrue(store.torn(PLAYER, 1).isEmpty());
        assertFalse(store.tornCaught(PLAYER, 1, 1), "nothing is caught on a map that was never opened");
        assertThrows(CraftException.class, () -> store.finishTorn(PLAYER, 1));
        assertEquals("first", store.rollTorn(PLAYER, 1, "first").contents());
        assertEquals("first", store.rollTorn(PLAYER, 1, "second").contents(), "leaving and coming back does not roll again");
        assertTrue(store.tornCaught(PLAYER, 1, 1));
        assertFalse(store.tornCaught(PLAYER, 1, 1));
        assertFalse(store.finishTorn(PLAYER, 1).replayed());
        assertTrue(store.finishTorn(PLAYER, 1).replayed());
        assertEquals(new ProgressionStore.Torn(1, "first", 1, true), store.torn(PLAYER, 1).orElseThrow());
        assertTrue(store.resetTorn(PLAYER, 1));
        store.rollTorn(PLAYER, 1, "third");
        assertTrue(store.finishTorn(PLAYER, 1).replayed(), "what it paid is not paid again after a reset");
    }

    @Test void theFirstCharterIsPaidOnceWhicheverWayItComes() {
        assertFalse(store.firstCharterPaid(PLAYER));
        assertFalse(store.payFirstCharter(PLAYER).replayed());
        assertTrue(store.firstCharterPaid(PLAYER));
        assertTrue(store.payFirstCharter(PLAYER).replayed());
        assertEquals(1, store.atlasReturning(PLAYER).size());
    }

    @Test void aBiggerMeteorLeavesACharterMoreOften() {
        int[] found = new int[3];
        for (int i = 0; i < 400; i++)
            for (var size : MeteorRewards.Size.values()) {
                var op = UUID.nameUUIDFromBytes((size + "|" + i).getBytes());
                if (store.payCelestialCharter(op, PLAYER, CharterRules.celestialCharterPercent(size)).isPresent()) found[size.ordinal()]++;
            }
        assertEquals(60, found[0], 25);
        assertEquals(120, found[1], 32);
        assertEquals(240, found[2], 35);
    }
}
