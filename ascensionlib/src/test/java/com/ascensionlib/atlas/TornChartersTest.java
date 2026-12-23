package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test void theGroundCanBeWalked() {
        for (var kind : TornKind.values()) {
            var plan = kind.ground.plan(7);
            var layout = plan.layout();
            assertEquals(kind == TornKind.ORCHARD ? 5 : 7, layout.islands().size());
            var far = ExpeditionLayout.distances(layout.islands().get(0).cell(), layout.bridges());
            for (var isle : layout.islands()) {
                assertEquals(!layout.secret(isle.cell()), far.containsKey(isle.cell()), isle.name());
                assertTrue(isle.camp() || ExpeditionLayout.roster(kind.ground.type()).files().contains(isle.island()), isle.island());
            }
            var ground = AtlasExpedition.surveyed(plan);                              // builds every bridge: one too steep is refused
            assertEquals(layout.bridges().size(), ground.bridges().size());
            assertEquals(layout.secrets().size(), ground.secrets().size());
            for (var bridge : ground.bridges().values()) assertFalse(bridge.build().isEmpty());
        }
    }

    @Test void theShutWayIsNeverTheOnlyOne() {
        var bridges = new java.util.ArrayList<>(TornIsles.AURORA.layout().bridges());
        assertTrue(bridges.remove(TornIsles.GATE));
        var start = TornIsles.AURORA.layout().islands().get(0).cell();
        assertEquals(7, ExpeditionLayout.distances(start, bridges).size());
        assertEquals(4, ExpeditionLayout.distances(start, bridges).get(TornIsles.isle(TornIsles.AURORA.layout(), TornIsles.RIDGE).cell()));
    }

    @Test void thereIsRoomForEveryone() {
        for (var kind : TornKind.values()) {
            var ground = kind.ground;
            var plan = ground.plan(3);
            for (int seed = 0; seed < 50; seed++) {
                var places = new ExpeditionPlaces(plan.layout(), AtlasExpedition.surveyed(plan).spots(), new Random(seed));
                var taken = new HashSet<ExpeditionPlaces.Place>();
                for (var name : ground.marks()) taken.add(places.middle(TornIsles.isle(plan.layout(), name)));
                taken.add(places.any(TornIsles.isle(plan.layout(), ground.prize())));
                for (var name : ground.homes()) taken.add(places.any(TornIsles.isle(plan.layout(), name)));
                assertFalse(taken.contains(null));
                assertEquals(ground.marks().size() + 1 + kind.wilds(), taken.size());
            }
        }
        assertEquals(6, TornKind.ORCHARD.wilds());
        assertEquals(8, TornKind.AURORA.wilds());
    }

    /** The guide draws a light only for a place with a world. */
    @Test void aPlaceIsToldWithItsWorld() {
        assertEquals("{\"n\":2,\"world\":\"minecraft:overworld\",\"x\":-13,\"y\":200,\"z\":40}",
                TornIsles.place(2, "minecraft:overworld", new net.minecraft.world.phys.Vec3(-12.5, 200, 40.9)).toString());
    }

    @Test void theWayBehindTheTreeCanBeStoodOn() {
        assertTrue(ExpeditionHunt.placedSpots(TornIsles.isle(TornIsles.ORCHARD.layout(), "elder"), ExpeditionHunt.spots("grass")).stream()
                .anyMatch(s -> Math.hypot(s.x() - TornIsles.BEHIND_X, s.z() - TornIsles.BEHIND_Z) < TornIsles.FINDS - 2));
    }

    @Test void levelsAreUnderTheCapAndARollReadsBackAsItWas() {
        var random = new Random(1);
        var seen = new HashSet<Integer>();
        for (int i = 0; i < 500; i++) seen.add(TornKind.ORCHARD.level(32, random));
        assertEquals(new HashSet<>(List.of(27, 28, 29, 30)), seen);
        seen.clear();
        for (int i = 0; i < 500; i++) seen.add(TornKind.AURORA.level(52, random));
        assertEquals(new HashSet<>(List.of(48, 49, 50, 51)), seen);
        assertEquals(30, TornKind.ORCHARD.prizeLevel(32));
        var rolled = List.of(new byte[] {1, 2, -3}, new byte[] {0}, new byte[] {9, 9});
        var back = TornRoll.read(TornRoll.write(rolled));
        assertEquals(3, back.size());
        for (int i = 0; i < 3; i++) assertArrayEquals(rolled.get(i), back.get(i));
    }

    @Test void noKindIsOnBothLists() {
        for (var kind : TornKind.values())
            assertEquals(kind.wild.size() + kind.prize.size(), new HashSet<>(java.util.stream.Stream.concat(kind.wild.stream(), kind.prize.stream()).toList()).size());
    }
}
