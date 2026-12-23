package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.CinderColosseum.Flame;
import com.cobbleascend.domain.v1.CinderColosseum.HandOff;
import com.cobbleascend.domain.v1.CinderColosseum.Round;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CinderColosseumTest {
    private static final Expedition CUP = CinderColosseum.EXPEDITION;

    private static Expedition.Progress with(Expedition.Progress progress, String step, String... marks) {
        for (var mark : marks) progress = CUP.mark(progress, step, mark).progress();
        return progress;
    }

    @Test
    void theRoundsAreFoughtInOrder() {
        assertEquals(Optional.of(Round.FIRST), Round.next(Set.of()));
        assertEquals(Optional.of(Round.SECOND), Round.next(Set.of("round_1")));
        assertEquals(Optional.of(Round.THIRD), Round.next(Set.of("round_1", "round_2")));
        assertEquals(Optional.empty(), Round.next(Set.of("round_1", "round_2", "round_3", "lead")));
        assertEquals(Optional.of(Round.THIRD), Round.ofPost("round_3"));
        assertEquals(Optional.empty(), Round.ofPost(""));
        var marks = new HashSet<String>();
        for (var round : Round.values()) marks.add(round.mark());
        assertEquals(CUP.step(CinderColosseum.ROUNDS).marks(), marks);
    }

    /** The puzzle can always be solved: starting from the flame nobody passed fire to, the carvings lead through all four. */
    @Test
    void theCarvingsGiveTheOrder() {
        for (int i = 0; i < 500; i++) {
            var player = new UUID(7, i);
            var next = new HashMap<Flame, Flame>();
            for (var hand : CinderColosseum.carvings("site", player)) assertNull(next.put(hand.from(), hand.to()));
            assertEquals(3, next.size());
            var starts = new ArrayList<>(List.of(Flame.values()));
            starts.removeAll(next.values());
            assertEquals(1, starts.size());
            var order = new ArrayList<Flame>();
            for (var flame = starts.getFirst(); flame != null; flame = next.get(flame)) order.add(flame);
            assertEquals(CinderColosseum.order("site", player), order);
        }
    }

    @Test
    void everyoneHasTheirOwnOrder() {
        var player = new UUID(1, 2);
        assertEquals(CinderColosseum.order("a", player), CinderColosseum.order("a", player));
        assertEquals(CinderColosseum.carvings("a", player), CinderColosseum.carvings("a", player));
        var orders = new HashSet<List<Flame>>();
        var firstCarving = new HashSet<Integer>();
        for (int i = 0; i < 400; i++) {
            var order = CinderColosseum.order("a", new UUID(3, i));
            orders.add(order);
            HandOff first = CinderColosseum.carvings("a", new UUID(3, i)).getFirst();
            firstCarving.add(order.indexOf(first.from()));
        }
        assertEquals(24, orders.size());
        assertEquals(Set.of(0, 1, 2), firstCarving, "a tablet's place says nothing about the order");
    }

    @Test
    void theChampionWantsTheCupAndTheFlames() {
        var rounds = with(Expedition.Progress.NONE, CinderColosseum.ROUNDS, "1", "2", "3");
        assertEquals(CinderColosseum.CARVINGS, CUP.current(rounds).orElseThrow().id());
        assertEquals(CinderColosseum.FLAMES, CUP.missing(CUP.step(Expedition.LEAD), rounds).orElseThrow().id());
        var flames = with(Expedition.Progress.NONE, CinderColosseum.FLAMES, Expedition.DONE);
        assertEquals(CinderColosseum.ROUNDS, CUP.missing(CUP.step(Expedition.LEAD), flames).orElseThrow().id(), "the braziers may come first");
        var both = with(rounds, CinderColosseum.FLAMES, Expedition.DONE);
        assertEquals(Expedition.LEAD, CUP.current(both).orElseThrow().id(), "nobody has to read carvings they no longer need");
        assertTrue(CUP.complete(with(with(both, Expedition.LEAD, Expedition.DONE), Expedition.VAULT, Expedition.DONE)));
    }
}
