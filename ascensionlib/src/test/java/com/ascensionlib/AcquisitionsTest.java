package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Many new Pokemon at once: a few a tick, catches before gifts, and none lost. */
class AcquisitionsTest {
    private static final long MS = 1_000_000;
    private long now;
    private int groups;
    private long write = MS, disk;
    private final List<String> done = new ArrayList<>();
    private final Set<String> waiting = new HashSet<>();
    private final Acquisitions<String> queue = new Acquisitions<>();

    private static UUID id(String name) { return UUID.nameUUIDFromBytes(name.getBytes()); }
    private void add(String name, boolean urgent) { queue.put(id(name), name, urgent); }

    private void tick(int tick) {
        Consumer<Runnable> group = work -> { groups++; work.run(); now += disk; };
        queue.run(tick, () -> now, name -> waiting.contains(name) ? Acquisitions.State.WAIT : Acquisitions.State.READY, group, name -> { now += write; done.add(name); });
    }

    @Test void catchesComeBeforeGiftsAndEachKindInItsOrder() {
        for (var name : List.of("gift1", "catch1", "gift2", "catch2")) add(name, name.startsWith("catch"));
        tick(0);
        assertEquals(List.of("catch1", "catch2", "gift1", "gift2"), done);
        assertEquals(0, queue.size());
    }

    @Test void aTickTakesAtLeastOneHoweverSlowTheDiskIs() {
        write = 500 * MS;
        for (int i = 0; i < 3; i++) add("p" + i, false);
        int tick = 0;
        for (int group = 1; group <= 3; group++, tick += Acquisitions.MOST_REST) {
            tick(tick);
            assertEquals(group, done.size());
        }
        assertEquals(List.of("p0", "p1", "p2"), done);
    }

    @Test void aThousandAtOnceStayWithinTheBudgetAndAllArrive() {
        disk = 60 * MS;
        for (int i = 0; i < 1000; i++) add("p" + i, false);
        long worst = 0;
        int tick = 0;
        for (; queue.size() > 0; tick++) {
            assertTrue(tick < 20_000);
            long before = now;
            tick(tick);
            worst = Math.max(worst, now - before);
        }
        assertEquals(1000, new HashSet<>(done).size());
        assertEquals(1000, done.size());
        assertTrue(worst <= Acquisitions.WORK + write + disk, "one group: " + worst);
        assertTrue(now <= (tick + Acquisitions.MOST_REST) * Acquisitions.PER_TICK, "on average the groups take no more than their share");
    }

    @Test void whatIsNotReadyKeepsItsPlaceAndNobodyWaitsForIt() {
        add("unowned", true);
        add("gift", false);
        waiting.add("unowned");
        tick(0);
        assertEquals(List.of("gift"), done);
        assertEquals("unowned", queue.get(id("unowned")));
        int before = groups;
        tick(50);
        assertEquals(before, groups, "nothing to write, so the disk is left alone");
        waiting.clear();
        tick(51);
        assertEquals(List.of("gift", "unowned"), done);
    }

    @Test void aGroupThatWasNotWrittenIsDoneAgain() {
        add("a", true);
        add("b", true);
        assertThrows(IllegalStateException.class, () -> queue.run(0, () -> now, n -> Acquisitions.State.READY,
                work -> { work.run(); throw new IllegalStateException("disk full"); }, n -> { }));
        assertEquals(2, queue.size());
        tick(1);
        assertEquals(List.of(), done, "a failing disk is not asked every tick");
        tick(Acquisitions.MOST_REST);
        assertEquals(List.of("a", "b"), done);
    }

    @Test void aCatchTakesThePlaceOfTheGiftItWasTakenForAndALeaverIsDropped() {
        queue.put(id("x"), "gift", false);
        queue.put(id("x"), "catch", true);
        assertEquals(1, queue.size());
        assertEquals("catch", queue.get(id("x")));
        queue.replace(id("x"), "traded");
        assertEquals("traded", queue.get(id("x")));
        queue.removeIf("traded"::equals);
        assertEquals(0, queue.size());
    }

    @Test void aFailureIsSaidOnceAMinute() {
        var seldom = new Seldom();
        assertTrue(seldom.now(5));
        assertFalse(seldom.now(4 + Seldom.MINUTE));
        assertTrue(seldom.now(5 + Seldom.MINUTE));
    }

    @Test void theNoteOnAPokemonKeepsWhatItIsRatedAs() {
        var due = new DueRating("wild_capture", true, 3, true);
        assertEquals(due, DueRating.parse(due.text()));
        for (var bad : new String[] {null, "", "wild_capture", "a|true|x|false", "|true|1|false", "a|true|0|false"}) assertNull(DueRating.parse(bad));
    }
}
