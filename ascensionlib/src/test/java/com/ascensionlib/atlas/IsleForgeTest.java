package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.Rules;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Wild isles have no file to look over beforehand, so what makes one safe to stand on is tried on thousands of them. */
class IsleForgeTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void everyKindOfIsleInEveryTypesColoursCanBeWalkedAndHeldInAndHuntedOn() {
        long seed = 1;
        var plain = new HashMap<IsleForge.Kind, Integer>();
        for (var type : Rules.TYPES)
            for (int region = 0; region < 3; region++) {
                var palette = IslePalettes.of(type).get(region);
                for (var kind : IsleForge.Kind.values()) {
                    var isle = IsleForge.forge(kind, palette, seed += 7717);
                    if (isle.kind() != kind) plain.merge(kind, 1, Integer::sum);
                    check(isle, type + " " + region + " " + kind + " " + seed);
                }
            }
        // a kind that often cannot be made would quietly turn every map into meadows
        assertTrue(plain.values().stream().mapToInt(Integer::intValue).sum() <= 12, "gave up on " + plain);
    }

    private static void check(IsleForge.Isle isle, String what) {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var piece : isle.pieces()) blocks.put(new BlockPos(piece.x(), piece.y(), piece.z()), piece.state());
        for (int[] side : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
            var feet = new BlockPos(side[0] * AtlasExpedition.DOCK, 1, side[1] * AtlasExpedition.DOCK);
            assertTrue(blocks.containsKey(feet.below()), what + ": no dock");
            for (int up = 0; up < 3; up++) assertFalse(blocks.containsKey(feet.above(up)), what + ": no room on the dock");
        }
        for (var entry : blocks.entrySet()) {
            var at = entry.getKey();
            var block = entry.getValue().getBlock();
            assertTrue(Math.abs(at.getX()) <= 28 && Math.abs(at.getZ()) <= 28, what + " is too wide");
            assertTrue(at.getY() > -24, what + " reaches down too far");
            assertFalse(block instanceof FallingBlock || block instanceof EntityBlock && Clearable.class.isAssignableFrom(block.getClass()), what + ": " + block);
            if (block instanceof LiquidBlock)
                for (var by : new BlockPos[] {at.below(), at.north(), at.south(), at.east(), at.west()})
                    assertTrue(blocks.containsKey(by), what + " would pour out at " + at.toShortString());
        }
        assertTrue(isle.spots().size() >= 4, what + " has too few places for wild Pokemon");
        assertEquals(isle.spots().size(), new HashSet<>(isle.spots()).size(), what);
        for (var spot : isle.spots()) {
            var feet = new BlockPos(spot.x(), spot.y(), spot.z());
            assertTrue(blocks.get(feet.below()).blocksMotion(), what + ": nothing to stand on");
            for (int up = 0; up < 3; up++) {
                var in = blocks.get(feet.above(up));
                assertTrue(in == null || !in.blocksMotion() && !(in.getBlock() instanceof LiquidBlock), what + ": " + in + " in the way");
            }
        }
    }

    /** The isle that stands in when a seed is so unlucky that nothing comes of it: found once in every type's colours, it is found always. */
    @Test void everyPaletteHasAPlainIsleToFallBackOn() {
        for (var type : Rules.TYPES)
            for (var palette : IslePalettes.of(type)) check(IsleForge.plain(palette), type + " plain");
    }

    @Test void theSameSeedMakesTheSameIsleAndAnotherMakesAnother() {
        var palette = IslePalettes.of("grass").get(0);
        for (var kind : IsleForge.Kind.values()) {
            assertEquals(IsleForge.forge(kind, palette, 5), IsleForge.forge(kind, palette, 5));
            assertFalse(IsleForge.forge(kind, palette, 5).equals(IsleForge.forge(kind, palette, 6)), kind.name());
        }
    }
}
