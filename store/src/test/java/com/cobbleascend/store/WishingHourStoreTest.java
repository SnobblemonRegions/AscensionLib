package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WishingHourStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");

    static final class HandClock extends Clock {
        volatile long millis = Instant.parse("2026-12-16T10:00:00Z").toEpochMilli();
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public long millis() { return millis; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
        void advance(long ms) { millis += ms; }
    }

    @TempDir Path dir;
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final HandClock clock = new HandClock();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open() {
        var store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock));
        opened.add(store);
        return store;
    }

    private static UUID player(int n) { return new UUID(9, n); }

    /** Fills today's meter with gold wishes from enough trainers. Returns the wish that woke Jirachi. */
    private static WishingHour.Update fill(ProgressionStore store, int firstPlayer) {
        for (int p = firstPlayer; p < firstPlayer + 20; p++)
            for (int w = 0; w < 4; w++) {
                var update = store.chargeWishingHour(player(p), WagerAltar.Tier.GOLD);
                if (update.woke()) return update;
            }
        throw new AssertionError("twenty trainers could not fill the meter");
    }

    @Test void aFreshDayStartsEmptyAtTheSmallestTarget() {
        var state = open().wishingHour();
        assertEquals(0, state.charge());
        assertEquals(WishingHour.MIN_TARGET, state.target());
        assertFalse(state.awake(clock.millis()));
    }

    @Test void everyWishChargesByItsTierAndALostWishCountsToo() {
        var store = open();
        assertEquals(1, store.chargeWishingHour(player(1), WagerAltar.Tier.BRONZE).added());
        assertEquals(3, store.chargeWishingHour(player(1), WagerAltar.Tier.SILVER).added());
        assertEquals(8, store.chargeWishingHour(player(2), WagerAltar.Tier.GOLD).added());
        assertEquals(12, store.wishingHour().charge());
    }

    @Test void oneTrainerStopsAddingAtTheCapAndTheMeterNeedsCompany() {
        var store = open();
        int total = 0;
        for (int i = 0; i < 10; i++) total += store.chargeWishingHour(player(1), WagerAltar.Tier.GOLD).added();
        assertEquals(WishingHour.PLAYER_CAP, total);
        assertFalse(store.wishingHour().full(), "one trainer cannot fill it");
        assertEquals(0, store.chargeWishingHour(player(1), WagerAltar.Tier.GOLD).added());
        assertEquals(8, store.chargeWishingHour(player(2), WagerAltar.Tier.GOLD).added(), "someone else still can");
    }

    @Test void theWishThatFillsTheMeterWakesJirachiForAnHourAndNoOtherDoes() {
        var store = open();
        var woke = fill(store, 1);
        assertTrue(woke.woke());
        assertTrue(woke.state().full());
        assertEquals(woke.state().target(), woke.state().charge(), "the meter stops at its target");
        assertTrue(woke.state().awake(clock.millis()));
        assertEquals(clock.millis() + WishingHour.AWAKE_MILLIS, woke.state().awakeUntilMillis());
        assertFalse(store.chargeWishingHour(player(30), WagerAltar.Tier.GOLD).woke(), "a later wish does not wake it again");
        assertEquals(0, store.chargeWishingHour(player(31), WagerAltar.Tier.GOLD).added(), "and does not charge it");
    }

    @Test void theHourEndsAndJirachiSleepsTheRestOfTheDay() {
        var store = open();
        fill(store, 1);
        clock.advance(WishingHour.AWAKE_MILLIS - 1);
        assertTrue(store.wishingHour().awake(clock.millis()));
        clock.advance(1);
        assertFalse(store.wishingHour().awake(clock.millis()), "the hour is over");
        assertFalse(store.chargeWishingHour(player(40), WagerAltar.Tier.GOLD).woke(), "it wakes at most once a day");
    }

    @Test void aWakingSurvivesARestart() {
        var store = open();
        fill(store, 1);
        store.close();
        opened.remove(store);
        var again = open();
        assertTrue(again.wishingHour().awake(clock.millis()));
    }

    @Test void aWakingLateInTheDayRunsPastMidnightWithoutRecharging() {
        clock.millis = Instant.parse("2026-12-16T23:30:00Z").toEpochMilli();
        var store = open();
        fill(store, 1);
        clock.advance(40 * 60_000L);                                           // 00:10 the next UTC day
        var state = store.wishingHour();
        assertTrue(state.awake(clock.millis()), "still awake into the new day");
        assertEquals(0, state.charge(), "but the new day's meter is its own");
        assertFalse(store.chargeWishingHour(player(50), WagerAltar.Tier.GOLD).woke());
        assertEquals(0, store.chargeWishingHour(player(50), WagerAltar.Tier.GOLD).added(), "wishes during the hour do not charge it");
    }

    @Test void tomorrowsTargetFollowsTodaysWishers() {
        var store = open();
        for (int p = 1; p <= 10; p++) store.chargeWishingHour(player(p), WagerAltar.Tier.BRONZE);
        clock.advance(24 * 3_600_000L);
        var state = store.wishingHour();
        assertEquals(0, state.charge());
        assertEquals(WishingHour.targetFor(10), state.target());
    }

    @Test void aWisherWhoWasCappedOrWishedDuringTheHourStillCountsForTomorrow() {
        var store = open();
        var wishers = new java.util.HashSet<UUID>();
        for (int p = 1; p <= 8; p++) { store.chargeWishingHour(player(p), WagerAltar.Tier.BRONZE); wishers.add(player(p)); }
        for (int i = 0; i < 4; i++) store.chargeWishingHour(player(1), WagerAltar.Tier.GOLD);       // player 1 reaches the cap
        WishingHour.Update update = null;
        for (int p = 100; update == null || !update.woke(); p++) {                                  // others fill the rest
            update = store.chargeWishingHour(player(p), WagerAltar.Tier.GOLD);
            wishers.add(player(p));
        }
        assertTrue(store.wishingHour().awake(clock.millis()));
        store.chargeWishingHour(player(99), WagerAltar.Tier.BRONZE);                                // wishes while awake: adds nothing
        wishers.add(player(99));
        clock.advance(24 * 3_600_000L);
        assertTrue(wishers.size() >= 11, "enough wishers to tell the target from the minimum: " + wishers.size());
        assertEquals(WishingHour.targetFor(wishers.size()), store.wishingHour().target(), "every trainer who wished counts, capped or not");
    }

    @Test void anAwakeAltarPlayRollsTheBoostedWayAndRepeatsTheSame() {
        var op = UUID.randomUUID();
        var normal = ProgressionStore.altarOutcome(op, player(1), WagerAltar.Tier.BRONZE, false);
        var awake = ProgressionStore.altarOutcome(op, player(1), WagerAltar.Tier.BRONZE, false, true);
        assertEquals(normal, ProgressionStore.altarOutcome(op, player(1), WagerAltar.Tier.BRONZE, false, false));
        assertEquals(awake, ProgressionStore.altarOutcome(op, player(1), WagerAltar.Tier.BRONZE, false, true), "deterministic");
    }
}
