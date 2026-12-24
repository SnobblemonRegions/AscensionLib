package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.MirroredTemple.Guardian;
import com.cobbleascend.domain.v1.MirroredTemple.Lamp;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MirroredTempleTest {
    @Test
    void twoToFourLampsBurnAndNotTheSameForEveryone() {
        var seen = new HashSet<Set<Lamp>>();
        var sizes = new HashSet<Integer>();
        for (int i = 0; i < 3000; i++) {
            var player = new UUID(7, i);
            var burning = MirroredTemple.burning("the_end/1_2", player);
            assertEquals(burning, MirroredTemple.burning("the_end/1_2", player), "and always the same for one player");
            seen.add(burning);
            sizes.add(burning.size());
        }
        assertEquals(Set.of(2, 3, 4), sizes);
        assertEquals(15 + 20 + 15, seen.size());
        assertFalse(MirroredTemple.burning("a", new UUID(1, 1)).equals(MirroredTemple.burning("b", new UUID(1, 1))) && MirroredTemple.burning("a", new UUID(1, 2)).equals(MirroredTemple.burning("b", new UUID(1, 2))));
    }

    @Test
    void touchingALampTwiceChangesNothing() {
        Set<Lamp> none = Set.of();
        var sun = MirroredTemple.touch(none, Lamp.SUN);
        assertEquals(Set.of(Lamp.SUN), sun);
        assertEquals(Set.of(Lamp.SUN, Lamp.STAR), MirroredTemple.touch(sun, Lamp.STAR));
        assertEquals(none, MirroredTemple.touch(sun, Lamp.SUN));
        assertEquals("none", MirroredTemple.text(none));
        assertEquals("Sun, Star", MirroredTemple.text(List.of(Lamp.STAR, Lamp.SUN)));
    }

    @Test
    void whatIsSavedComesBackAndNonsenseDoesNot() {
        for (int i = 0; i < 64; i++) {
            Set<Lamp> lit = Set.of();
            for (var lamp : Lamp.values()) if ((i >> lamp.ordinal() & 1) == 1) lit = MirroredTemple.touch(lit, lamp);
            assertEquals(lit, MirroredTemple.load(MirroredTemple.save(lit)));
        }
        assertEquals(Set.of(Lamp.WAVE), MirroredTemple.load(List.of("wave", "wave", "3", "")));
    }

    @Test
    void theLampsWaitForBothGuardians() {
        var temple = MirroredTemple.EXPEDITION;
        assertEquals(List.of(Guardian.LIGHT, Guardian.DARK), Guardian.left(Set.of()));
        assertEquals(List.of(Guardian.LIGHT), Guardian.left(Set.of("dark")));
        var progress = temple.mark(Expedition.Progress.NONE, MirroredTemple.GUARDIANS, "dark").progress();
        assertTrue(temple.missing(temple.step(MirroredTemple.LAMPS), progress).isPresent());
        progress = temple.mark(progress, MirroredTemple.GUARDIANS, "light").progress();
        assertTrue(temple.missing(temple.step(MirroredTemple.LAMPS), progress).isEmpty());
        assertTrue(temple.missing(temple.step(Expedition.LEAD), progress).isPresent());
    }
}
