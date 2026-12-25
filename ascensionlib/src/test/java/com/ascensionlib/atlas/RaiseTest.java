package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The line in which islands are raised, and how much of a tick they may take. */
class RaiseTest {
    private static final long MS = 1_000_000;

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void whoAsksFirstIsServedFirst() {
        var queue = new RaiseQueue<String>();
        for (int slot = 0; slot < 5; slot++) queue.add(slot, ("job" + slot).intern());                 // a job is known by itself, not by what is in it
        assertEquals(0, queue.ahead(0));
        assertEquals(4, queue.ahead(4));
        assertEquals(-1, queue.ahead(9));
        assertEquals(List.of("job0", "job1", "job2"), queue.front());
        assertTrue(queue.remove(0, "job0"));
        assertEquals(List.of("job1", "job2", "job3"), queue.front());
        assertEquals(3, queue.ahead(4));
    }

    @Test void askingForOtherIslandsGoesToTheEndOfTheLine() {
        var queue = new RaiseQueue<String>();
        for (int slot = 0; slot < 3; slot++) queue.add(slot, ("job" + slot).intern());                 // a job is known by itself, not by what is in it
        queue.add(0, "another");
        assertEquals(2, queue.ahead(0));
        assertEquals(3, queue.size());
    }

    @Test void oneThatIsDroppedOrBrokenIsGoneAndHoldsUpNobody() {
        var queue = new RaiseQueue<String>();
        for (int slot = 0; slot < 4; slot++) queue.add(slot, ("job" + slot).intern());                 // a job is known by itself, not by what is in it
        assertTrue(queue.remove(1, "job1"));
        assertEquals(-1, queue.ahead(1));
        assertEquals(1, queue.ahead(2));
        assertEquals(List.of("job0", "job2", "job3"), queue.front());
        // the old job of someone who has asked again does not take the new one with it
        queue.add(2, "newer");
        assertFalse(queue.remove(2, "job2"));
        assertEquals("newer", queue.get(2));
    }

    @Test void theBudgetIsWhatTheTickLeaves() {
        assertEquals(RaiseBudget.MOST, RaiseBudget.allowance(0));
        assertEquals(RaiseBudget.MOST, RaiseBudget.allowance(30 * MS));
        assertEquals(5 * MS, RaiseBudget.allowance(40 * MS));
        assertEquals(RaiseBudget.LEAST, RaiseBudget.allowance(49 * MS));
        assertEquals(RaiseBudget.LEAST, RaiseBudget.allowance(900 * MS));
    }

    @Test void aPieceIsNotBegunWhenItsKindDoesNotFitAnyMore() {
        var pace = new RaiseBudget.Pace();
        pace.learn(RaiseBudget.Kind.LANDMARK, 20 * MS);                                  // taken as 10 from now on
        var budget = new RaiseBudget(0, pace);
        budget.looked(MS);
        assertTrue(budget.allows(RaiseBudget.Kind.LANDMARK), "the first piece of a tick is always done");
        budget.did(RaiseBudget.Kind.ISLE, 6 * MS);
        assertFalse(budget.allows(RaiseBudget.Kind.LANDMARK));
        assertTrue(budget.allows(RaiseBudget.Kind.BRIDGE));
        assertEquals(7 * MS, budget.spent());
    }

    @Test void oneSlowPieceIsForgottenAgain() {
        var pace = new RaiseBudget.Pace();
        pace.learn(RaiseBudget.Kind.ISLE, 200 * MS);
        for (int i = 0; i < 40; i++) pace.learn(RaiseBudget.Kind.ISLE, MS);
        assertTrue(pace.of(RaiseBudget.Kind.ISLE) < 2 * MS);
    }

    /** Twenty-five portals in two minutes, on a server whose ticks take 30 ms without them, with a second of work to each map, the most seen so far. */
    @Test void twentyFivePortalsInTwoMinutesWaitNoLongerThanAMinute() {
        var random = new Random(4);
        var queue = new RaiseQueue<int[]>();
        var pace = new RaiseBudget.Pace();
        var asked = new int[25];
        for (int i = 0; i < 25; i++) asked[i] = random.nextInt(2400);
        Arrays.sort(asked);
        int next = 0, worst = 0, done = 0;
        long longest = 0;
        for (int tick = 0; tick < 12_000 && done < 25; tick++) {
            for (; next < 25 && asked[next] <= tick; next++) queue.add(next, new int[] {1000, next});
            var budget = new RaiseBudget(30 * MS, pace);
            for (var job : queue.front()) {
                while (job[0] > 0 && budget.allows(RaiseBudget.Kind.ISLE)) {
                    job[0]--;
                    budget.did(RaiseBudget.Kind.ISLE, MS / 2 + random.nextInt((int) MS));
                }
                if (job[0] > 0) continue;
                queue.remove(job[1], job);
                done++;
                worst = Math.max(worst, tick - asked[job[1]]);
            }
            longest = Math.max(longest, budget.spent());
        }
        assertEquals(25, done);
        assertTrue(worst <= 1200, "waited " + worst / 20 + " s");
        assertTrue(longest <= 17 * MS, "a tick of " + longest / MS + " ms");
    }

    @Test void aLayoutsChunksLieInTheGridAndASmallOneHasFew() {
        var camp = new BlockPos(3 * AtlasIsland.SPACING, AtlasIsland.FLOOR, 5 * AtlasIsland.SPACING);
        var layout = TornIsles.AURORA.layout();
        var small = AtlasExpedition.chunks(layout, camp);
        assertTrue(small.contains(ChunkPos.asLong(camp)));
        assertTrue(small.size() < AtlasExpedition.grid(camp).size() / 2, "" + small.size());
        for (var placed : layout.islands())
            for (int dx : new int[] {-32, 32})
                for (int dz : new int[] {-32, 32})
                    assertTrue(small.contains(ChunkPos.asLong(camp.offset(placed.cell().x() * AtlasExpedition.SPACING + dx, 0, placed.cell().z() * AtlasExpedition.SPACING + dz))));
    }

    @Test void aSavedChunkOfAirIsBareAndOneWithABlockIsNot() {
        assertTrue(AtlasExpedition.bare(new CompoundTag()));
        assertTrue(AtlasExpedition.bare(saved("minecraft:air")));
        assertFalse(AtlasExpedition.bare(saved("minecraft:air", "minecraft:stone")));
    }

    private static CompoundTag saved(String... blocks) {
        var palette = new ListTag();
        for (var block : blocks) {
            var state = new CompoundTag();
            state.putString("Name", block);
            palette.add(state);
        }
        var states = new CompoundTag();
        states.put("palette", palette);
        var section = new CompoundTag();
        section.put("block_states", states);
        var sections = new ListTag();
        sections.add(new CompoundTag());
        sections.add(section);
        var chunk = new CompoundTag();
        chunk.put("sections", sections);
        return chunk;
    }

    @Test void whoWaitsIsToldTheirPlace() {
        assertEquals("The islands are forming.", AtlasExpedition.waiting(0));
        assertEquals("The islands are forming. 3 ahead of you.", AtlasExpedition.waiting(3));
    }
}
