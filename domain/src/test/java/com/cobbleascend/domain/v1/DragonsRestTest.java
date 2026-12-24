package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.DragonsRest.Bones;
import com.cobbleascend.domain.v1.DragonsRest.Rib;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DragonsRestTest {
    private static final String SITE = "dragons_rest|minecraft:the_nether/80,-12";

    @Test
    void allThreeNotesFitOneOrderAndNoTwoDo() {
        assertEquals(24, DragonsRest.orders().size());
        var seen = new HashSet<List<Rib>>();
        for (int i = 0; i < 600; i++) {
            var player = new UUID(7, i);
            var notes = DragonsRest.notes(SITE, player);
            seen.add(DragonsRest.order(SITE, player));
            assertEquals(3, notes.size());
            assertEquals(List.of(DragonsRest.order(SITE, player)), DragonsRest.orders().stream().filter(order -> notes.stream().allMatch(note -> note.fits(order))).toList());
            for (var left : notes)
                assertTrue(DragonsRest.orders().stream().filter(order -> notes.stream().filter(note -> note != left).allMatch(note -> note.fits(order))).count() > 1, "two notes must not be enough");
            assertEquals(notes, DragonsRest.notes(SITE, player));
        }
        assertEquals(24, seen.size(), "everyone has their own order, and every order has its notes");
    }

    @Test
    void aRibIsCarriedSetSwappedAndLiftedOut() {
        var bones = Bones.NONE.take(Rib.PALE).swap(2);
        assertEquals(Rib.PALE, bones.set().get(2));
        assertTrue(bones.hand().isEmpty());
        assertEquals(bones, bones.take(Rib.PALE), "a rib in a gap is not in its crate");
        bones = bones.take(Rib.RED).take(Rib.AMBER);
        assertEquals(Optional.of(Rib.AMBER), bones.hand(), "only one rib is carried");
        bones = bones.swap(2);
        assertEquals(Rib.AMBER, bones.set().get(2));
        assertEquals(Optional.of(Rib.PALE), bones.hand());
        assertEquals(Optional.of(Rib.AMBER), bones.swap(1).swap(2).hand(), "with free hands, the rib comes out");
        assertEquals(bones, bones.swap(0).swap(5));
    }

    @Test
    void theOrderIsRightOnlyWithEveryRibInItsPlace() {
        var order = List.of(Rib.RED, Rib.PALE, Rib.AMBER, Rib.BURNT);
        var bones = Bones.NONE;
        for (int gap = 1; gap <= 4; gap++) {
            assertFalse(bones.right(order));
            bones = bones.take(order.get(gap - 1)).swap(gap);
        }
        assertTrue(bones.full() && bones.right(order));
        assertFalse(bones.right(List.of(Rib.PALE, Rib.RED, Rib.AMBER, Rib.BURNT)));
    }

    @Test
    void savesComeBackAndNonsenseIsLeftOut() {
        var bones = Bones.NONE.take(Rib.PALE).swap(3).take(Rib.RED);
        assertEquals(bones, Bones.load(bones.save()));
        assertEquals(bones, Bones.load(List.of("3:pale", "4:pale", "9:amber", "1:green", "junk", "hand:pale", "hand:red")));
        assertEquals(Bones.NONE, Bones.load(List.of()));
    }

    @Test
    void theBossWaitsForBothForemenAndTheSkeleton() {
        var rest = DragonsRest.EXPEDITION;
        var progress = rest.mark(Expedition.Progress.NONE, DragonsRest.GANG, DragonsRest.CAMP).progress();
        assertFalse(rest.mark(progress, Expedition.LEAD, Expedition.DONE).counted());
        progress = rest.mark(progress, DragonsRest.GANG, DragonsRest.PIT).progress();
        assertEquals("Read the field notes 0/3", rest.tracker(progress));
        progress = rest.mark(progress, DragonsRest.SKELETON, Expedition.DONE).progress();
        assertEquals("Face Boss Varga", rest.tracker(progress), "a whole skeleton makes the notes moot");
        progress = rest.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(rest.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }
}
