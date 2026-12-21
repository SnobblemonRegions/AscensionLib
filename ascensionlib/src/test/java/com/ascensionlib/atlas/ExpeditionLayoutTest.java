package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

class ExpeditionLayoutTest {
    private static final int SEEDS = 2000;

    @Test void fifteenDifferentIslandsAllJoinedToTheCamp() {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) fifteenIslandsJoined(type);
    }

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

    private static void fifteenIslandsJoined(String type) {
        for (long seed = 0; seed < SEEDS; seed++) {
            var layout = ExpeditionLayout.of(seed, type);
            assertEquals(15, layout.islands().size(), "seed " + seed);
            var names = new HashSet<String>();
            var cells = new HashSet<ExpeditionLayout.Cell>();
            for (var placed : layout.islands()) {
                names.add(placed.island());
                cells.add(placed.cell());
                var cell = placed.cell();
                assertTrue(Math.abs(cell.x()) <= ExpeditionLayout.WIDE && cell.z() <= 0 && cell.z() >= -ExpeditionLayout.DEEP, "seed " + seed);
            }
            assertEquals(15, names.size(), "seed " + seed);
            assertEquals(15, cells.size(), "seed " + seed);
            var camp = layout.islands().get(0);
            assertEquals(ExpeditionLayout.CAMP, camp.island());
            assertEquals(new ExpeditionLayout.Cell(0, 0), camp.cell());
            assertEquals(Rotation.NONE, camp.turn());
            for (var bridge : layout.bridges()) {
                assertEquals(1, Math.abs(bridge.from().x() - bridge.to().x()) + Math.abs(bridge.from().z() - bridge.to().z()), "seed " + seed);
                assertTrue(cells.contains(bridge.from()) && cells.contains(bridge.to()), "seed " + seed);
            }
            var far = ExpeditionLayout.distances(camp.cell(), layout.bridges());
            assertEquals(cells, far.keySet(), "seed " + seed + ": an island is cut off");
            var tree = layout.islands().stream().filter(p -> p.island().equals(ExpeditionLayout.roster(type).finale())).findFirst().orElseThrow();
            int furthest = far.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
            assertEquals(furthest, far.get(tree.cell()), "seed " + seed + ": the tree should be furthest");
            assertTrue(furthest >= 2, "seed " + seed);
        }
    }

    @Test void aSeedAlwaysLaysTheSameGroundAndAnotherSeedUsuallyDoesNot() {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) {
            var seen = new HashSet<ExpeditionLayout>();
            for (long seed = 0; seed < 200; seed++) {
                assertEquals(ExpeditionLayout.of(seed, type), ExpeditionLayout.of(seed, type));
                seen.add(ExpeditionLayout.of(seed, type));
            }
            assertEquals(200, seen.size(), type);
        }
    }
}
