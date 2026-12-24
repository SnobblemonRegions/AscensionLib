package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.StarfallObservatory.Astronomer;
import com.cobbleascend.domain.v1.StarfallObservatory.Chart;
import com.cobbleascend.domain.v1.StarfallObservatory.House;
import com.cobbleascend.domain.v1.StarfallObservatory.Planet;
import com.cobbleascend.domain.v1.StarfallObservatory.Sky;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class StarfallObservatoryTest {
    private static final String SITE = "starfall_observatory|minecraft:the_end/80,-12";

    /** The rule the hints teach: from the outermost ring inwards, turn each gear until its planet is right. */
    @Test
    void workingInwardsAlwaysSolvesIt() {
        for (int i = 0; i < 500; i++) {
            var answer = StarfallObservatory.answer(SITE, new UUID(5, i));
            var sky = Sky.STOPPED;
            int turns = 0;
            for (var planet : List.of(Planet.OUTER, Planet.MIDDLE, Planet.INNER))
                for (; sky.of(planet) != answer.of(planet); turns++) sky = sky.turn(planet);
            assertEquals(answer, sky);
            assertTrue(turns > 0 && turns <= 21, turns + " turns");
        }
    }

    @Test
    void aGearDragsTheNextRingInsideAlong() {
        var stopped = Sky.STOPPED;
        assertEquals(new Sky(List.of(House.SWANNA, House.DRAPION, House.DRAGONAIR)), stopped.turn(Planet.INNER));
        assertEquals(new Sky(List.of(House.SWANNA, House.KINGLER, House.DRAGONAIR)), stopped.turn(Planet.MIDDLE));
        assertEquals(new Sky(List.of(House.URSARING, House.KINGLER, House.RAPIDASH)), stopped.turn(Planet.OUTER));
        var round = stopped;
        for (int i = 0; i < House.values().length; i++) round = round.turn(Planet.OUTER);
        assertEquals(stopped, round, "eight turns are once round");
    }

    @Test
    void theChartsShowEveryPlanetOnceAndEveryoneHasTheirOwn() {
        var skies = new HashSet<Sky>();
        for (int i = 0; i < 500; i++) {
            var player = new UUID(6, i);
            var answer = StarfallObservatory.answer(SITE, player);
            var charts = StarfallObservatory.charts(SITE, player);
            skies.add(answer);
            assertEquals(charts, StarfallObservatory.charts(SITE, player));
            assertEquals(Set.of(Planet.values()), charts.stream().map(Chart::planet).collect(Collectors.toSet()));
            for (var chart : charts) assertEquals(answer.of(chart.planet()), chart.house());
            assertEquals(3, new HashSet<>(answer.at()).size(), "a constellation holds one planet");
            assertEquals(List.of(), Sky.STOPPED.right(answer), "nothing is right before anyone has turned a gear");
        }
        assertTrue(skies.size() > 150, "only " + skies.size() + " answers");
    }

    @Test
    void theSkyIsRememberedAndNonsenseIsNot() {
        var sky = Sky.STOPPED.turn(Planet.OUTER).turn(Planet.INNER);
        assertEquals(sky, Sky.load(sky.save()));
        assertEquals(Sky.STOPPED, Sky.load(List.of()));
        assertEquals(Sky.STOPPED, Sky.load(List.of("SWANNA", "PIDGEOT", "TAUROS")));
        assertEquals(List.of(Planet.MIDDLE), sky.right(new Sky(List.of(House.TAUROS, sky.of(Planet.MIDDLE), House.TAUROS))));
        assertThrows(IllegalArgumentException.class, () -> new Sky(List.of(House.TAUROS)));
    }

    @Test
    void theChartsAreMootOnceThePlanetsStandAndTheGearsNeedPower() {
        var place = StarfallObservatory.EXPEDITION;
        var progress = Expedition.Progress.NONE;
        assertEquals("Power the dome 0/3", place.tracker(progress));
        assertFalse(place.mark(progress, StarfallObservatory.PLANETS, Expedition.DONE).counted());
        for (var astronomer : Astronomer.values()) progress = place.mark(progress, StarfallObservatory.POWER, astronomer.post()).progress();
        assertEquals(List.of(), Astronomer.left(progress.of(StarfallObservatory.POWER)));
        assertEquals("Study the star charts 0/3", place.tracker(progress));
        progress = place.mark(progress, StarfallObservatory.PLANETS, Expedition.DONE).progress();
        assertEquals("Face Head Astronomer Altair", place.tracker(progress));
        progress = place.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(place.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }
}
