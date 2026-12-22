package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.atlas.AtlasDirector.Dials;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ExpeditionLayoutTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static List<AtlasMap> maps() { return AtlasMaps.ALL.stream().filter(m -> ExpeditionLayout.ROSTERS.containsKey(m.type())).toList(); }

    @Test void everyTypeHasFifteenIslandsAndNoNameIsSharedBetweenTypes() {
        var all = new HashSet<String>();
        for (var entry : ExpeditionLayout.ROSTERS.entrySet()) {
            var files = entry.getValue().files();
            assertEquals(15, files.size(), entry.getKey());
            assertEquals(15, new HashSet<>(files).size(), entry.getKey() + " repeats an island");
            for (var file : files)
                if (!file.equals(ExpeditionLayout.CAMP)) assertTrue(all.add(file), file + " is named by two types");
        }
    }

    @Test void everyMapIsBigAndWholeAndItsBridgesCanBeClimbed() {
        var count = new EnumMap<AtlasMap.Shape, int[]>(AtlasMap.Shape.class);
        for (var map : maps())
            for (int reach = -1; reach <= 1; reach++)
                for (long seed = 0; seed < 120; seed++) {
                    var plan = AtlasDirector.plan(seed * 7919 + 3, map, null, null, new Dials(0, reach, 0));
                    int isles = whole(plan, map.name() + " " + seed + " reach " + reach);
                    if (reach == 0) count.computeIfAbsent(map.shape(), s -> new int[] {99, 0});
                    if (reach == 0) count.get(map.shape())[0] = Math.min(count.get(map.shape())[0], isles);
                    if (reach == 0) count.get(map.shape())[1] = Math.max(count.get(map.shape())[1], isles);
                    assertTrue(isles >= (reach > 0 ? 24 : 38) && isles <= 58, map.name() + " " + seed + " reach " + reach + " has " + isles);
                }
        count.forEach((shape, range) -> System.out.println(shape + ": " + range[0] + " to " + range[1] + " isles"));
    }

    private static int whole(AtlasDirector.Plan plan, String what) {
        var layout = plan.layout();
        var names = new HashSet<String>();
        var ids = new HashSet<String>();
        var cells = new HashSet<ExpeditionLayout.Cell>();
        for (var placed : layout.islands()) {
            assertTrue(names.add(placed.name()), what + ": two isles called " + placed.name());
            assertTrue(ids.add(placed.island()), what);
            assertTrue(cells.add(placed.cell()), what + ": two isles on one cell");
            var cell = placed.cell();
            assertTrue(Math.abs(cell.x()) <= ExpeditionLayout.WIDE && cell.z() <= 0 && cell.z() >= -ExpeditionLayout.DEEP, what);
            // under a sunken isle there is still the line a fallen player is picked up at, and over a high one there is still sky
            assertTrue(AtlasIsland.FLOOR + placed.height() - 32 >= AtlasIsland.LOST && placed.height() <= 26, what + ": " + placed.height());
            assertTrue(placed.region() >= 0 && placed.region() < 3, what);
        }
        assertTrue(ids.containsAll(ExpeditionLayout.roster(plan.type()).files()), what + ": a landmark is missing");
        var camp = layout.islands().get(0);
        assertTrue(camp.camp() && camp.turn() == Rotation.NONE && camp.height() == 0, what);
        var links = new HashSet<java.util.Set<ExpeditionLayout.Cell>>();
        for (var bridge : layout.bridges()) {
            assertEquals(1, bridge.from().steps(bridge.to()), what);
            assertTrue(cells.contains(bridge.from()) && cells.contains(bridge.to()), what);
            assertTrue(links.add(java.util.Set.of(bridge.from(), bridge.to())), what + ": the same bridge twice");
            assertTrue(!bridge.touches(camp.cell()) || bridge.other(camp.cell()).z() <= 0, what + ": over the way home");
        }
        var far = ExpeditionLayout.distances(camp.cell(), layout.bridges());
        var secrets = new HashSet<ExpeditionLayout.Cell>();
        for (var secret : layout.secrets()) {
            assertTrue(far.containsKey(secret.bridge().from()) && !far.containsKey(secret.bridge().to()), what + ": a secret that is not one");
            secrets.add(secret.bridge().to());
        }
        var reached = new HashSet<>(far.keySet());
        reached.addAll(secrets);
        assertEquals(cells, reached, what + ": an isle is cut off");
        assertTrue(far.get(layout.finale(plan.type()).cell()) >= 3, what + ": the finale is next door");
        for (var link : layout.bridges()) assertNotNull(ExpeditionBridge.of(plan, link), what);            // refuses one too steep
        for (var secret : layout.secrets()) assertNotNull(ExpeditionBridge.of(plan, secret.bridge()), what);
        return layout.islands().size();
    }

    @Test void aSeedAlwaysLaysTheSameGroundAndAnotherSeedDoesNot() {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) {
            var seen = new HashSet<ExpeditionLayout>();
            for (long seed = 0; seed < 100; seed++) {
                assertEquals(AtlasDirector.plan(seed, type), AtlasDirector.plan(seed, type));
                seen.add(AtlasDirector.plan(seed, type).layout());
            }
            assertEquals(100, seen.size(), type);
        }
    }

    @Test void aBridgeRunsFromDockToDockWithEveryStepWalkable() {
        for (int climb = -ExpeditionLayout.CLIMB; climb <= ExpeditionLayout.CLIMB; climb++) {
            var a = new ExpeditionLayout.Cell(0, 0);
            for (var b : a.neighbours()) {
                var layout = new ExpeditionLayout(List.of(new ExpeditionLayout.Placed("camp", a, Rotation.NONE, 0, 0, "a", null),
                        new ExpeditionLayout.Placed("b", b, Rotation.NONE, climb, 0, "b", null)), List.of(new ExpeditionLayout.Bridge(a, b)), List.of());
                var plan = new AtlasDirector.Plan(1, AtlasMaps.of("grass").get(0), AtlasMap.Contract.HUNT, List.of(), AtlasMap.Twist.ECHOES, Dials.NONE, layout);
                var bridge = ExpeditionBridge.of(plan, layout.bridges().get(0));
                var set = new java.util.HashMap<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState>();
                for (var part : bridge.build()) set.put(part.at(), part.state());
                int y = 0;
                for (int k = AtlasExpedition.DOCK; k <= AtlasExpedition.SPACING - AtlasExpedition.DOCK; k++) {
                    int next = y;
                    for (int dy : new int[] {1, 0, -1}) {
                        var at = new net.minecraft.core.BlockPos(b.x() * k, y + dy, b.z() * k);
                        if (set.containsKey(at) && set.get(at).blocksMotion()) { next = y + dy; break; }
                    }
                    var at = new net.minecraft.core.BlockPos(b.x() * k, next, b.z() * k);
                    assertTrue(set.containsKey(at) && set.get(at).blocksMotion(), climb + ": a hole at " + k);
                    for (int up = 1; up <= 2; up++) assertTrue(set.get(at.above(up)).isAir(), climb + ": no headroom at " + k);
                    y = next;
                }
                assertEquals(climb, y, "it ends where the other isle is");
                assertEquals(net.minecraft.core.BlockPos.ZERO.offset(b.x() * AtlasExpedition.DOCK, 1, b.z() * AtlasExpedition.DOCK), bridge.landing(a));
                // taking it away leaves nothing of the span to stand on
                for (var part : bridge.remove()) set.put(part.at(), part.state());
                var middle = bridge.middle().below();
                assertNotEquals(true, set.get(middle).blocksMotion(), "still there");
            }
        }
    }
}
