package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Tidelight.End;
import com.cobbleascend.domain.v1.Tidelight.Hall;
import com.cobbleascend.domain.v1.Tidelight.Line;
import com.cobbleascend.domain.v1.Tidelight.Mirrors;
import com.cobbleascend.domain.v1.Tidelight.Spot;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TidelightTest {
    private static final String SITE = "tidelight|minecraft:overworld/1,2";

    @Test
    void everyHallHasOneWayAndTheMirrorsStartWrong() {
        var answers = new HashSet<Mirrors>();
        for (int i = 0; i < 3000; i++) {
            var player = new UUID(7, i);
            var hall = Tidelight.hall(SITE, player);
            assertEquals(Tidelight.SAILS, hall.sails().size());
            assertEquals(1, hall.ways().size());
            var answer = Tidelight.answer(SITE, player);
            assertEquals(new Tidelight.Beam(hall.ways().getFirst(), Spot.PEARL, End.AWAKE), Tidelight.shine(hall, answer));
            var start = Tidelight.start(SITE, player);
            for (var mirror : Spot.MIRRORS) assertNotEquals(answer.of(mirror), start.of(mirror));
            assertNotEquals(End.AWAKE, Tidelight.shine(hall, start).end());
            assertEquals(hall, Tidelight.hall(SITE, player), "the same every time");
            assertEquals(start, Tidelight.start(SITE, player));
            answers.add(answer);
        }
        assertEquals(24, answers.size(), "every order of the mirrors comes up");
    }

    /** Only one set of the mirrors in all 256 wakes the pearl. */
    @Test
    void nothingButTheAnswerWakesThePearl() {
        for (int i = 0; i < 100; i++) {
            var hall = Tidelight.hall(SITE, new UUID(9, i));
            int awake = 0;
            var mirrors = new Mirrors(Map.of());
            for (int n = 0; n < 256; n++) {
                if (Tidelight.shine(hall, mirrors).end() == End.AWAKE) awake++;
                for (int m = 0, turned = n + 1; m < 4; m++, turned /= 4) {
                    mirrors = mirrors.turn(Spot.MIRRORS.get(m));
                    if (turned % 4 != 0) break;
                }
            }
            assertEquals(1, awake);
        }
    }

    @Test
    void theLightEndsWhereItShould() {
        var hall = new Hall(Spot.CORAL, Set.of(new Line(Spot.TIDE, Spot.CORAL)));
        assertFalse(hall.open(Spot.CORAL, Spot.TIDE));
        assertFalse(hall.open(Spot.TIDE, Spot.CORAL));
        var mirrors = Mirrors.along(List.of(Spot.CORAL, Spot.TIDE, Spot.KELP, Spot.AMBER));
        assertEquals(new Tidelight.Beam(List.of(Spot.CORAL), Spot.TIDE, End.SAIL), Tidelight.shine(hall, mirrors));
        assertEquals(End.TOO_FEW, Tidelight.shine(hall, new Mirrors(Map.of(Spot.CORAL, Spot.PEARL))).end());
        assertEquals(new Tidelight.Beam(List.of(Spot.CORAL, Spot.KELP), Spot.CORAL, End.ROUND), Tidelight.shine(hall, new Mirrors(Map.of(Spot.CORAL, Spot.KELP, Spot.KELP, Spot.CORAL))));
    }

    @Test
    void aMirrorTurnsThroughAllTheOthersAndThePearl() {
        var mirrors = new Mirrors(Map.of(Spot.KELP, Spot.PEARL));
        var seen = new HashSet<Spot>();
        for (int i = 0; i < 4; i++) {
            seen.add(mirrors.of(Spot.KELP));
            mirrors = mirrors.turn(Spot.KELP);
        }
        assertEquals(Set.of(Spot.CORAL, Spot.AMBER, Spot.TIDE, Spot.PEARL), seen);
        assertEquals(Spot.PEARL, mirrors.of(Spot.KELP));
    }

    @Test
    void savesAreReadBackAndNonsenseIsLeftOut() {
        var start = Tidelight.start(SITE, new UUID(1, 1));
        var turned = start.turn(Spot.CORAL).turn(Spot.TIDE);
        assertEquals(turned, Mirrors.load(turned.save(), start));
        assertEquals(start, Mirrors.load(List.of(), start));
        assertEquals(start, Mirrors.load(List.of("coral", "coral>coral", "pearl>coral", "x>y", ">", "kelp>nowhere"), start));
    }

    @Test
    void theStepsFollowEachOther() {
        var steps = Tidelight.EXPEDITION.steps();
        assertEquals(List.of(Tidelight.LENSES, Tidelight.LAMP, Tidelight.PEARL, Expedition.LEAD, Expedition.VAULT), steps.stream().map(Expedition.Step::id).toList());
        for (int i = 1; i < steps.size(); i++) assertEquals(Set.of(steps.get(i - 1).id()), steps.get(i).needs());
        assertEquals(3, Tidelight.EXPEDITION.secrets().size());
        assertEquals(List.of(Tidelight.Mate.GANNET, Tidelight.Mate.DREDGE), Tidelight.Mate.left(Set.of("hollis")));
    }
}
