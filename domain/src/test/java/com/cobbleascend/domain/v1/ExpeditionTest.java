package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Expedition.Progress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpeditionTest {
    private static final Expedition GATE = MeridianGate.EXPEDITION;

    private static Progress did(Progress from, String step, String... marks) {
        for (var mark : marks) {
            var outcome = GATE.mark(from, step, mark);
            assertTrue(outcome.counted(), step + "/" + mark);
            from = outcome.progress();
        }
        return from;
    }

    @Test
    void theTrackerLeadsFromTheFirstStepToTheLast() {
        assertEquals("Restart the generators 0/2", GATE.tracker(Progress.NONE));
        var p = did(Progress.NONE, "generators", "west");
        assertEquals("Restart the generators 1/2", GATE.tracker(p));
        p = did(p, "generators", "east");
        assertEquals("Find the gate's symbols 0/4", GATE.tracker(p));
        p = did(p, "symbols", "1", "2", "3", "4");
        assertEquals("Set the symbols at the gate console", GATE.tracker(p));
        p = did(p, "lock", "done");
        assertEquals("Defeat Director Voss", GATE.tracker(p));
        p = did(p, "lead", "done");
        assertFalse(GATE.complete(p));
        p = did(p, "vault", "done");
        assertTrue(GATE.complete(p));
        assertEquals("The Meridian Gate: complete. Secrets found 0/3", GATE.tracker(p));
        assertEquals(1f, GATE.share(p));
    }

    @Test
    void whatIsDoneEarlyCountsWhenItsTurnComes() {
        var p = did(Progress.NONE, "symbols", "3", "1", "2", "4");
        assertEquals("Restart the generators 0/2", GATE.tracker(p));
        assertEquals("Set the symbols at the gate console", GATE.tracker(did(p, "generators", "east", "west")));
    }

    @Test
    void aStepWhoseTurnHasNotComeSaysWhatIsMissing() {
        var outcome = GATE.mark(did(Progress.NONE, "generators", "west"), "lock", "done");
        assertFalse(outcome.counted());
        assertEquals("generators", outcome.missing().orElseThrow().id());
        assertEquals("lock", GATE.mark(did(Progress.NONE, "generators", "west", "east"), "lead", "done").missing().orElseThrow().id());
    }

    @Test
    void solvingTheLockWithoutEverySymbolDoesNotLeaveTheTrackerBehind() {
        var p = did(did(Progress.NONE, "generators", "west", "east"), "symbols", "2");
        p = did(p, "lock", "done");
        assertEquals("Defeat Director Voss", GATE.tracker(p));
    }

    @Test
    void theSameThingTwiceCountsOnceAndAStepFinishesOnce() {
        var p = did(Progress.NONE, "generators", "west");
        assertFalse(GATE.mark(p, "generators", "west").counted());
        assertEquals("generators", GATE.mark(p, "generators", "east").finished().orElseThrow().id());
    }

    /** Whatever order a player tries things in, there is always something left that counts, until it is complete. */
    @Test
    void noOrderOfDoingThingsGetsAPlayerStuck() {
        var all = new ArrayList<String[]>();
        for (var step : GATE.steps()) for (var mark : step.marks()) all.add(new String[] {step.id(), mark});
        for (int seed = 0; seed < 500; seed++) {
            var random = new Random(seed);
            var p = Progress.NONE;
            float share = 0;
            while (!GATE.complete(p)) {
                Collections.shuffle(all, random);
                boolean moved = false;
                for (var thing : all) {
                    var outcome = GATE.mark(p, thing[0], thing[1]);
                    if (!outcome.counted()) continue;
                    p = outcome.progress();
                    moved = true;
                    break;
                }
                assertTrue(moved, "stuck at " + GATE.tracker(p));
                assertTrue(GATE.share(p) >= share);
                share = GATE.share(p);
            }
        }
    }

    @Test
    void secretsAreCountedAndNeverNamed() {
        var p = GATE.secret(GATE.secret(Progress.NONE, "ring"), "ring");
        assertEquals("Secrets found 1/3", GATE.secretsLine(p));
        assertSame(p, GATE.secret(p, "ring"));
        assertThrows(IllegalArgumentException.class, () -> GATE.secret(p, "attic"));
        for (var step : GATE.steps()) for (var hint : step.hints()) assertFalse(hint.toLowerCase().matches(".*(secret|hidden).*"), hint);
    }

    @Test
    void hintsWaitFiveMinutesAndThenGrowPlainer() {
        assertEquals(0, Expedition.hintsDue(5999, 2));
        assertEquals(1, Expedition.hintsDue(6000, 2));
        assertEquals(1, Expedition.hintsDue(9599, 2));
        assertEquals(2, Expedition.hintsDue(9600, 2));
        assertEquals(2, Expedition.hintsDue(Integer.MAX_VALUE, 2));
    }

    @Test
    void aBrokenDefinitionIsRefused() {
        var hint = List.of("h");
        assertThrows(IllegalArgumentException.class, () -> new Expedition.Step("a", "A", Set.of(), Set.of(), "", hint));
        assertThrows(IllegalArgumentException.class, () -> new Expedition.Step("a", "A", Set.of("x"), Set.of(), "", List.of()));
        var needsLater = new Expedition.Step("a", "A", Set.of("x"), Set.of("b"), "", hint);
        var b = new Expedition.Step("b", "B", Set.of("x"), Set.of(), "", hint);
        assertThrows(IllegalArgumentException.class, () -> new Expedition("e", "E", "g", "k", List.of(needsLater, b), Set.of()));
        var settled = new Expedition.Step("a", "A", Set.of("x"), Set.of(), "b", hint);
        var needsSettled = new Expedition.Step("b", "B", Set.of("x"), Set.of("a"), "", hint);
        assertThrows(IllegalArgumentException.class, () -> new Expedition("e", "E", "g", "k", List.of(settled, needsSettled), Set.of()));
    }

    @Test
    void everyLineFitsTheTracker() {
        for (var place : List.of(GATE, HollowMoon.EXPEDITION)) {
            for (var step : place.steps()) assertTrue(step.task().length() <= 40, step.task());
            assertTrue(place.goal().length() <= 90, place.goal());
            assertTrue(place.knownFor().length() <= 90, place.knownFor());
        }
    }

    @Test
    void everyPlayerHasTheirOwnCodeOfFourDifferentSymbols() {
        var codes = new HashSet<List<MeridianGate.Symbol>>();
        for (int i = 0; i < 400; i++) {
            var player = new UUID(i, 7);
            var code = MeridianGate.code("minecraft:the_nether/3,4", player);
            assertEquals(code, MeridianGate.code("minecraft:the_nether/3,4", player));
            assertEquals(4, new HashSet<>(code).size());
            assertEquals(4, MeridianGate.right(code, code));
            codes.add(code);
        }
        assertTrue(codes.size() > 200, "only " + codes.size() + " of 360 codes used");
        assertNotEquals(MeridianGate.code("a", new UUID(1, 1)), MeridianGate.code("b", new UUID(1, 1)));
    }
}
