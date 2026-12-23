package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TornChartersTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void theGroundIsFiveIslesThatCanBeWalked() {
        var plan = TornIsles.plan(7);
        var layout = plan.layout();
        assertEquals(5, layout.islands().size());
        var far = ExpeditionLayout.distances(layout.islands().get(0).cell(), layout.bridges());
        for (var isle : layout.islands()) {
            boolean secret = layout.secret(isle.cell());
            assertEquals(!secret, far.containsKey(isle.cell()), isle.name());
            assertTrue(isle.camp() || ExpeditionLayout.roster("grass").files().contains(isle.island()), isle.island());
        }
        var ground = AtlasExpedition.surveyed(plan);                                  // builds every bridge: one too steep is refused
        assertEquals(3, ground.bridges().size());
        assertEquals(1, ground.secrets().size());
        assertFalse(ground.bridges().values().iterator().next().build().isEmpty());
    }

    @Test void thereIsRoomForEveryoneAndTheWayBehindTheTreeCanBeStoodOn() {
        var plan = TornIsles.plan(3);
        for (int seed = 0; seed < 50; seed++) {
            var places = new ExpeditionPlaces(plan.layout(), AtlasExpedition.surveyed(plan).spots(), new Random(seed));
            var taken = new HashSet<ExpeditionPlaces.Place>();
            for (var name : TornIsles.LANDMARKS) taken.add(places.middle(isle(plan, name)));
            taken.add(places.any(isle(plan, TornIsles.TREE_ISLE)));
            for (var name : TornIsles.HOMES) taken.add(places.any(isle(plan, name)));
            assertFalse(taken.contains(null));
            assertEquals(TornIsles.LANDMARKS.size() + 1 + TornRoll.WILDS, taken.size());
        }
        var tree = isle(plan, TornIsles.TREE_ISLE);
        assertTrue(ExpeditionHunt.placedSpots(tree, ExpeditionHunt.spots("grass")).stream()
                .anyMatch(s -> Math.hypot(s.x() - TornIsles.BEHIND_X, s.z() - TornIsles.BEHIND_Z) < TornIsles.FINDS - 2));
        assertNotNull(TornIsles.secret());
        assertEquals(TornRoll.WILDS, TornIsles.HOMES.size());
    }

    private static ExpeditionLayout.Placed isle(AtlasDirector.Plan plan, String name) {
        return plan.layout().islands().stream().filter(p -> p.island().equals(name)).findFirst().orElseThrow();
    }

    @Test void levelsAreUnderTheCapAndARollReadsBackAsItWas() {
        var random = new Random(1);
        var seen = new HashSet<Integer>();
        for (int i = 0; i < 500; i++) seen.add(TornRoll.level(32, random));
        assertEquals(new HashSet<>(List.of(27, 28, 29, 30)), seen);
        assertEquals(30, TornRoll.prizeLevel(32));
        var rolled = List.of(new byte[] {1, 2, -3}, new byte[] {0}, new byte[] {9, 9});
        var back = TornRoll.read(TornRoll.write(rolled));
        assertEquals(3, back.size());
        for (int i = 0; i < 3; i++) assertArrayEquals(rolled.get(i), back.get(i));
    }

    @Test void noKindIsOnBothLists() {
        assertEquals(TornRoll.WILD.size() + TornRoll.PRIZE.size(), new HashSet<>(java.util.stream.Stream.concat(TornRoll.WILD.stream(), TornRoll.PRIZE.stream()).toList()).size());
    }
}
