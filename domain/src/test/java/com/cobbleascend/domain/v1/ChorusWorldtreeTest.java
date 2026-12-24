package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.ChorusWorldtree.Bell;
import com.cobbleascend.domain.v1.ChorusWorldtree.Outcome;
import com.cobbleascend.domain.v1.ChorusWorldtree.Ranger;
import com.cobbleascend.domain.v1.ChorusWorldtree.Ringing;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChorusWorldtreeTest {
    private static final String SITE = "chorus_worldtree|minecraft:the_end/80,-12";
    private static final List<List<Bell>> TUNE = List.of(List.of(Bell.RED, Bell.BLUE, Bell.RED), List.of(Bell.GOLD, Bell.GOLD, Bell.WHITE), List.of(Bell.BLUE, Bell.RED, Bell.GOLD));

    @Test
    void ringingWhatTheVersesSayAlwaysFinishesTheTune() {
        for (int i = 0; i < 500; i++) {
            var tune = ChorusWorldtree.tune(SITE, new UUID(3, i));
            var ringing = Ringing.NONE;
            var outcomes = new ArrayList<Outcome>();
            for (var verse : tune) for (var note : verse) {
                var rung = ringing.ring(note, tune);
                ringing = rung.now();
                outcomes.add(rung.outcome());
            }
            assertEquals(List.of(Outcome.NOTE, Outcome.NOTE, Outcome.VERSE, Outcome.NOTE, Outcome.NOTE, Outcome.VERSE, Outcome.NOTE, Outcome.NOTE, Outcome.DONE), outcomes);
            assertEquals(ChorusWorldtree.VERSE_COUNT, ringing.verses());
        }
    }

    @Test
    void aWrongVerseIsOnlyToldAtItsEndAndCostsOnlyThatVerse() {
        var second = new Ringing(1, List.of());
        var one = second.ring(Bell.RED, TUNE);
        assertEquals(Outcome.NOTE, one.outcome(), "a wrong note is not told apart from a right one");
        var three = one.now().ring(Bell.GOLD, TUNE).now().ring(Bell.WHITE, TUNE);
        assertEquals(Outcome.WRONG, three.outcome());
        assertEquals(second, three.now(), "the first verse stays rung");
        assertEquals(Outcome.DONE, new Ringing(3, List.of()).ring(Bell.RED, TUNE).outcome());
    }

    @Test
    void everyoneHasATuneOfTheirOwn() {
        var tunes = new HashSet<List<List<Bell>>>();
        for (int i = 0; i < 500; i++) {
            var tune = ChorusWorldtree.tune(SITE, new UUID(4, i));
            assertEquals(tune, ChorusWorldtree.tune(SITE, new UUID(4, i)));
            assertEquals(3, new HashSet<>(tune).size(), "no verse comes twice");
            for (var verse : tune) assertTrue(new HashSet<>(verse).size() > 1, "one bell three times over is no tune");
            tunes.add(tune);
        }
        assertTrue(tunes.size() > 490, "only " + tunes.size() + " tunes");
        assertEquals("Red, Blue, Red", ChorusWorldtree.text(TUNE.getFirst()));
    }

    @Test
    void whatWasRungIsRememberedAndNonsenseIsNot() {
        for (var ringing : List.of(Ringing.NONE, new Ringing(1, List.of(Bell.RED, Bell.WHITE)), new Ringing(3, List.of()))) assertEquals(ringing, Ringing.load(ringing.save()));
        for (var bad : List.of(List.<String>of(), List.of("4"), List.of("red"), List.of("1", "green"), List.of("1", "red", "red", "red"))) assertEquals(Ringing.NONE, Ringing.load(bad));
    }

    @Test
    void theVersesAreMootOnceTheTreeBloomsAndTheBellsNeedTheRangers() {
        var place = ChorusWorldtree.EXPEDITION;
        var progress = Expedition.Progress.NONE;
        assertEquals("Beat the rangers of the tree 0/3", place.tracker(progress));
        assertFalse(place.mark(progress, ChorusWorldtree.BELLS, Expedition.DONE).counted());
        for (var ranger : Ranger.values()) progress = place.mark(progress, ChorusWorldtree.CLIMB, ranger.post()).progress();
        assertEquals(List.of(), Ranger.left(progress.of(ChorusWorldtree.CLIMB)));
        assertEquals("Learn the villagers' tune 0/3", place.tracker(progress));
        progress = place.mark(progress, ChorusWorldtree.BELLS, Expedition.DONE).progress();
        assertEquals("Face Elder Yarrow", place.tracker(progress));
        progress = place.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(place.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }
}
