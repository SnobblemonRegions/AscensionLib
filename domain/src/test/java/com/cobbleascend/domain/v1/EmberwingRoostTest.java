package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.EmberwingRoost.Egg;
import com.cobbleascend.domain.v1.EmberwingRoost.Flow;
import com.cobbleascend.domain.v1.EmberwingRoost.Note;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmberwingRoostTest {
    private static final String SITE = "emberwing_roost|minecraft:the_nether/80,-12";

    /** Every way to let all four streams run. */
    private static List<Flow> all() {
        var out = new ArrayList<Flow>();
        for (var a : Egg.values()) for (var b : Egg.values()) for (var c : Egg.values()) for (var d : Egg.values()) out.add(new Flow(Map.of(1, a, 2, b, 3, c, 4, d)));
        return out;
    }

    private static List<Flow> allowed(List<Note> notes) { return all().stream().filter(flow -> notes.stream().allMatch(note -> note.fits(flow.heats()))).toList(); }

    @Test
    void theNotesGiveOneWayAndNoNoteAloneDoes() {
        for (int i = 0; i < 300; i++) {
            var player = new UUID(7, i);
            var notes = EmberwingRoost.notes(SITE, player);
            assertEquals(3, notes.size());
            assertEquals(notes, EmberwingRoost.notes(SITE, player));
            assertEquals(1, notes.stream().filter(note -> note.than().isEmpty()).count(), "one egg to start from");
            assertEquals(List.of(EmberwingRoost.answer(SITE, player)), allowed(notes));
            for (var note : notes) {
                assertTrue(allowed(List.of(note)).size() > 1, note.text());
                assertNotEquals(0, note.heat(), "no two eggs need the same");
            }
        }
    }

    @Test
    void everyoneHasTheirOwnEggs() {
        var seen = new HashSet<Flow>();
        for (int i = 0; i < 1500; i++) seen.add(EmberwingRoost.answer(SITE, new UUID(9, i)));
        assertEquals(new HashSet<>(EmberwingRoost.FAIR), seen);
        assertTrue(seen.size() >= 24, "only " + seen.size() + " answers");
        for (var flow : seen) assertTrue(flow.full() && !flow.heats().containsValue(0));
    }

    @Test
    void aSluiceGoesRoundAndRound() {
        var flow = Flow.NONE;
        var met = new ArrayList<Object>();
        for (int i = 0; i < 4; i++) {
            flow = flow.turn(3);
            met.add(flow.of(3).orElse(null));
        }
        assertEquals(java.util.Arrays.asList(Egg.RED, Egg.GOLD, Egg.PALE, null), met);
        assertEquals(Flow.NONE, flow);
        flow = Flow.NONE.turn(1).turn(4).turn(2).turn(2);
        assertEquals(5, flow.heat(Egg.RED));
        assertEquals("Red 5, Gold 2, Pale 0", flow.text());
        assertFalse(flow.full());
        assertTrue(flow.turn(3).full());
    }

    @Test
    void savesComeBackAndNonsenseIsLeftOut() {
        var flow = new Flow(new HashMap<>(Map.of(1, Egg.PALE, 4, Egg.RED)));
        assertEquals(List.of("1:pale", "4:red"), flow.save());
        assertEquals(flow, Flow.load(flow.save()));
        assertEquals(flow, Flow.load(List.of("junk", "0:red", "5:gold", "1:pale", "2:blue", "4:red", "")));
        assertThrows(IllegalArgumentException.class, () -> new Flow(Map.of(5, Egg.RED)));
    }

    @Test
    void theEggsWaitForTheWardensAndTheKeeperForTheEggs() {
        var roost = EmberwingRoost.EXPEDITION;
        var progress = Expedition.Progress.NONE;
        for (var post : List.of("lower", "upper")) progress = roost.mark(progress, EmberwingRoost.CLIMB, post).progress();
        assertEquals(List.of(EmberwingRoost.Warden.HATCHERY), EmberwingRoost.Warden.left(progress.of(EmberwingRoost.CLIMB)));
        assertFalse(roost.mark(progress, EmberwingRoost.EGGS, Expedition.DONE).counted());
        progress = roost.mark(progress, EmberwingRoost.CLIMB, "hatchery").progress();
        assertEquals("Read the keepers' notes 0/3", roost.tracker(progress));
        assertFalse(roost.mark(progress, Expedition.LEAD, Expedition.DONE).counted());
        progress = roost.mark(progress, EmberwingRoost.EGGS, Expedition.DONE).progress();
        assertEquals("Face Keeper Solenne", roost.tracker(progress), "warm eggs make the notes moot");
        progress = roost.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(roost.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }

    @Test
    void theNotesReadWell() {
        assertEquals("the Red Egg needs a heat of exactly 5", new Note(Egg.RED, 5, java.util.Optional.empty()).text());
        assertEquals("the Gold Egg needs 3 less heat than the Pale Egg", new Note(Egg.GOLD, -3, java.util.Optional.of(Egg.PALE)).text());
        assertEquals("the Pale Egg needs 1 more heat than the Red Egg", new Note(Egg.PALE, 1, java.util.Optional.of(Egg.RED)).text());
    }
}
