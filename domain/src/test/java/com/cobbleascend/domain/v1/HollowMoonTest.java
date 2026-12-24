package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.HollowMoon.Folk;
import com.cobbleascend.domain.v1.HollowMoon.Light;
import com.cobbleascend.domain.v1.HollowMoon.Phase;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HollowMoonTest {
    @Test
    void everyPlayerHasTheirOwnAnswerWithEveryMoonOnce() {
        var answers = new HashSet<List<Phase>>();
        for (int i = 0; i < 400; i++) {
            var answer = HollowMoon.answer("hollow_moon|minecraft:the_end/3,4", new UUID(i, 7));
            assertEquals(answer, HollowMoon.answer("hollow_moon|minecraft:the_end/3,4", new UUID(i, 7)));
            assertEquals(Set.of(Phase.values()), Set.copyOf(answer));
            assertTrue(HollowMoon.plausible(answer));
            answers.add(answer);
        }
        assertEquals(24, answers.size());
        assertFalse(HollowMoon.plausible(List.of(Phase.NEW, Phase.NEW, Phase.HALF, Phase.FULL)));
    }

    /** The puzzle can be solved from what the townsfolk say: they name every light but one, and no two lights are alike. */
    @Test
    void theTownsfolkKnowAllLightsButOne() {
        var known = new HashSet<>(Arrays.stream(Folk.values()).map(Folk::knows).toList());
        assertEquals(Light.values().length - 1, known.size());
        assertFalse(known.contains(Light.SKY), "a hint says the Sky light is the one nobody named");
        assertEquals(HollowMoon.EXPEDITION.step(HollowMoon.TOWN).marks(), Set.copyOf(Arrays.stream(Folk.values()).map(Folk::id).toList()));
    }

    @Test
    void aWishIsGrantedByItsOwnDeedOnly() {
        assertTrue(Folk.BAKER.granted(Set.of(HollowMoon.CAMP), 0));
        assertFalse(Folk.BAKER.granted(Set.of(HollowMoon.MINE), 3));
        assertTrue(Folk.LAMPLIGHTER.granted(Set.of(HollowMoon.MINE), 0));
        assertFalse(Folk.CHILD.granted(Set.of(HollowMoon.CAMP, HollowMoon.MINE), 2));
        assertTrue(Folk.CHILD.granted(Set.of(), 3));
    }

    @Test
    void theMoonsGrow() {
        int before = -1;
        for (var phase : Phase.values()) {
            int lit = 0;
            for (int u = -2; u <= 2; u++) for (int y = -2; y <= 2; y++) if (phase.lit(u, y)) lit++;
            assertTrue(lit > before, phase + " shines no more than the one before");
            before = lit;
        }
        assertEquals(21, before);
        assertFalse(Phase.FULL.lit(2, -2));
        assertSame(Phase.NEW, Phase.FULL.next());
    }
}
