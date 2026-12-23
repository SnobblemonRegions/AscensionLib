package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.GateApproach;
import com.cobbleascend.domain.v1.LooseTrees;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Takes away the tree tops that world generation leaves hanging over the entrance of a laboratory. The entrance clears its own court, but the world is made chunk by
 * chunk: a neighbouring chunk can grow a tree into a finished part of the court afterwards and then lose the trunk to its own part of the entrance.
 * It also fells the trees that stand right in front of the gate, and on a slope builds steps from the gate to the land ({@link GateApproach}).
 *
 * <p>It runs when the ground round the entrance has been generated, and again when the entrance loads until somebody has spent time there (a second run finds
 * nothing left to do). It only removes natural tree parts that stand on nothing
 * ({@link LooseTrees}) or in the way. Land where anybody has spent time is never touched, so nothing a player built can be taken.
 */
public final class EntranceTidy {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Laboratory");
    /** How far round the court it looks; a tree that reaches further is left alone. */
    private static final int MARGIN = 10;
    /** How far below the court's floor it looks, so that trees on lower ground are seen with their roots. */
    private static final int BELOW = 6;
    /** The way to the gate that is kept free of trunks: this many blocks out from the wall, and this many to either side of the middle. */
    private static final int PATH_LENGTH = 6;
    private static final int PATH_HALF_WIDTH = 3;
    /** The steps before the gate are this wide to either side of the middle, with a kerb beyond that. */
    private static final int STEPS_HALF_WIDTH = 2;
    /** How far down the footing of the steps may go to find the ground. */
    private static final int DEEPEST_FOOTING = 40;
    private static final int TALLEST_TREE = 32;
    /** The height of the space over the court in the entrances' templates (RISE in laboratory_entrance.py, laboratory_security.py and laboratory_annex.py). */
    private static final int RISE = 24;
    /** Ticks a chunk may have had a player near it and still count as untouched. */
    private static final long UNTOUCHED = 1200;
    private static final int CHECK_EVERY = 20;
    /** Checks before giving up on an entrance whose surroundings were never fully generated; the next time it loads it is asked about again. */
    private static final int PATIENCE = 120;

    /** The laboratories whose entrance has a cleared court with its gate in the template's south wall. */
    private static final List<Laboratories.Kind> WITH_COURT = List.of(Laboratories.Kind.ANNEX, Laboratories.Kind.CAMPUS, Laboratories.Kind.GUARDED);

    private record Entrance(ResourceKey<Level> dimension, Laboratories.Kind kind, ChunkPos start) {}

    private static final Map<Entrance, Integer> PENDING = new HashMap<>();

    private EntranceTidy() {}

    public static void register() {
        ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) -> {
            if (!chunk.hasAnyStructureReferences()) return;
            for (var kind : WITH_COURT) {
                var structure = structure(level, kind);
                if (structure == null) continue;
                for (long start : chunk.getReferencesForStructure(structure)) {
                    var pos = new ChunkPos(start);
                    // the widest court is 33 blocks and starts in this chunk, and the steps reach 32 further: only the chunks round it matter, not the whole laboratory below
                    if (pos.getChessboardDistance(chunk.getPos()) <= 5) PENDING.put(new Entrance(level.dimension(), kind, pos), 0);
                }
            }
        });
        // an entrance that was left before all the land round it was there is taken up again when it next loads
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            if (!chunk.hasAnyStructureReferences() || chunk.getInhabitedTime() > UNTOUCHED) return;
            for (var kind : WITH_COURT) {
                var structure = structure(level, kind);
                var start = structure == null ? null : chunk.getStartForStructure(structure);
                if (start != null && start.isValid()) PENDING.putIfAbsent(new Entrance(level.dimension(), kind, chunk.getPos()), 0);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (PENDING.isEmpty() || server.getTickCount() % CHECK_EVERY != 0) return;
            for (Iterator<Map.Entry<Entrance, Integer>> all = PENDING.entrySet().iterator(); all.hasNext(); ) {
                var entry = all.next();
                var level = server.getLevel(entry.getKey().dimension());
                boolean done = true;
                try {
                    done = level == null || tidy(level, entry.getKey());
                } catch (RuntimeException failure) {
                    LOG.warn("Could not tidy up at the laboratory entrance in chunk {}", entry.getKey().start(), failure);
                }
                if (done || entry.setValue(entry.getValue() + 1) >= PATIENCE) all.remove();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
    }

    private static Structure structure(ServerLevel level, Laboratories.Kind kind) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(kind.structure());
    }

    /** Whether this entrance is finished with: tidied, or not to be touched. False while part of its surroundings is not there yet. */
    private static boolean tidy(ServerLevel level, Entrance which) {
        ChunkPos startChunk = which.start();
        LevelChunk home = level.getChunkSource().getChunkNow(startChunk.x, startChunk.z);
        if (home == null) return false;
        var structure = structure(level, which.kind());
        var start = structure == null ? null : home.getStartForStructure(structure);
        if (start == null || !start.isValid()) return true;
        var entrance = start.getPieces().getFirst();                                // a jigsaw's first piece is its start: the entrance
        BoundingBox court = entrance.getBoundingBox();
        if (!hasCourt(court.getYSpan())) return true;
        int x0 = court.minX() - MARGIN, z0 = court.minZ() - MARGIN, y0 = court.maxY() - RISE + 1 - BELOW;
        int sizeX = court.getXSpan() + 2 * MARGIN, sizeZ = court.getZSpan() + 2 * MARGIN;
        int sizeY = Math.min(level.getMaxBuildHeight(), court.maxY() + MARGIN) - y0;
        Direction out = entrance.getRotation().rotate(Direction.SOUTH);             // the gate is in the template's south wall
        int reach = GateApproach.LENGTH + 2 - MARGIN, reachX = out.getStepX() * reach, reachZ = out.getStepZ() * reach;
        for (int cx = SectionPos.blockToSectionCoord(x0 + Math.min(0, reachX)); cx <= SectionPos.blockToSectionCoord(x0 + sizeX - 1 + Math.max(0, reachX)); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(z0 + Math.min(0, reachZ)); cz <= SectionPos.blockToSectionCoord(z0 + sizeZ - 1 + Math.max(0, reachZ)); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return false;
                if (chunk.getInhabitedTime() > UNTOUCHED) return true;
            }
        }
        layApproach(level, court, out);
        int middleX = sizeX / 2, middleZ = sizeZ / 2, wall = court.getXSpan() / 2;
        LooseTrees.Path path = (x, y, z) -> {
            int away = (x - middleX) * out.getStepX() + (z - middleZ) * out.getStepZ() - wall;
            int aside = Math.abs((x - middleX) * out.getStepZ() + (z - middleZ) * out.getStepX());
            return away > 0 && away <= PATH_LENGTH && aside <= PATH_HALF_WIDTH;
        };
        var pos = new BlockPos.MutableBlockPos();
        var loose = LooseTrees.find(sizeX, sizeY, sizeZ, (x, y, z) -> partOf(level.getBlockState(pos.set(x0 + x, y0 + y, z0 + z))), path);
        for (var cell : loose) level.setBlock(new BlockPos(x0 + cell.x(), y0 + cell.y(), z0 + cell.z()), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (!loose.isEmpty()) LOG.info("Cleared {} tree blocks round the laboratory entrance at {}, {}", loose.size(), court.getCenter().getX(), court.getCenter().getZ());
        return true;
    }

    /**
     * Whether an entrance this tall is one with a court. Annexes made before 2026-12-22 start with a hut 24 blocks tall, shaft and all: what would be the
     * height of the court there is the bottom of the shaft, and steps would be dug under the ground.
     */
    static boolean hasCourt(int height) {
        return height > RISE + 1;
    }

    /** Builds steps from the gate to the land when it lies higher or lower: treads with a kerb and lanterns, on a footing or in an open cutting. */
    private static void layApproach(ServerLevel level, BoundingBox court, Direction out) {
        Direction side = out.getClockWise();
        int floor = court.maxY() - RISE + 1;
        var gate = new BlockPos((court.minX() + court.maxX()) / 2, floor, (court.minZ() + court.maxZ()) / 2).relative(out, court.getXSpan() / 2);
        int edge = STEPS_HALF_WIDTH + 1;
        int[][] tops = new int[GateApproach.LENGTH + 2][2 * edge + 1];
        int[] ground = new int[GateApproach.LENGTH + 2];
        for (int away = 1; away < ground.length; away++) {
            for (int aside = -edge; aside <= edge; aside++) tops[away][aside + edge] = groundAt(level, gate.relative(out, away).relative(side, aside)) - floor;
            int[] sorted = tops[away].clone();
            Arrays.sort(sorted);
            ground[away] = sorted[edge];                                            // the middle one of the row
        }
        int[] steps = GateApproach.plan(ground);
        if (steps.length == 0) return;

        var changes = new LinkedHashMap<BlockPos, BlockState>();
        for (int away = 1; away <= steps.length; away++) {
            int height = steps[away - 1], before = away == 1 ? 0 : steps[away - 2], after = away == steps.length ? ground[away + 1] : steps[away];
            BlockState tread = height > after ? stair(out.getOpposite()) : height > before ? stair(out) : Blocks.DEEPSLATE_TILES.defaultBlockState();
            for (int aside = -edge; aside <= edge; aside++) {
                boolean kerb = Math.abs(aside) == edge;
                var column = gate.relative(out, away).relative(side, aside);
                int top = kerb ? height + 1 : height;
                changes.put(column.above(height), kerb ? masonry(column.above(height)) : tread);
                if (kerb) changes.put(column.above(top), Blocks.POLISHED_DEEPSLATE.defaultBlockState());
                boolean lamp = kerb && away % 4 == 1;
                if (lamp) changes.put(column.above(top + 1), Blocks.LANTERN.defaultBlockState());
                int open = Math.max(height + 4, tops[away][aside + edge]);
                for (int y = top + (lamp ? 2 : 1); y <= open + TALLEST_TREE; y++) {
                    var cell = column.above(y);
                    if (y > open && partOf(level.getBlockState(cell)) != LooseTrees.Part.TRUNK) break;      // a tree in the way goes with its whole trunk
                    if (level.isEmptyBlock(cell)) continue;
                    if (mustStay(level, cell)) return;
                    changes.put(cell, Blocks.AIR.defaultBlockState());
                }
                for (int y = height - 1; y > height - DEEPEST_FOOTING; y--) {
                    var cell = column.above(y);
                    if (partOf(level.getBlockState(cell)) == LooseTrees.Part.GROUND) break;
                    changes.put(cell, masonry(cell));
                }
            }
        }
        changes.forEach((cell, state) -> level.setBlock(cell, state, Block.UPDATE_ALL));
        LOG.info("Built {} steps from the laboratory gate at {}, {} to the land {} blocks {}", steps.length, gate.getX(), gate.getZ(),
                Math.abs(steps[steps.length - 1]), steps[steps.length - 1] < 0 ? "below" : "above");
    }

    /** The height of the topmost block of land or water in this column, trees and plants aside. */
    private static int groundAt(ServerLevel level, BlockPos column) {
        var pos = column.mutable();
        for (int y = column.getY() + RISE; y > column.getY() - DEEPEST_FOOTING; y--) {
            var state = level.getBlockState(pos.setY(y));
            if (!state.getFluidState().isEmpty() || partOf(state) == LooseTrees.Part.GROUND) return y;
        }
        return column.getY() - DEEPEST_FOOTING;
    }

    /** Whether a cutting may not go through this block: it is part of a building, or would let water in. */
    private static boolean mustStay(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        if (state.hasBlockEntity() || state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS)
                || state.is(BlockTags.FENCES) || state.is(BlockTags.DOORS) || state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.COBBLESTONE)) return true;
        if (!state.getFluidState().isEmpty()) return true;
        for (var direction : Direction.values()) if (!level.getFluidState(cell.relative(direction)).isEmpty()) return true;
        return false;
    }

    private static BlockState stair(Direction highSide) {
        return Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, highSide);
    }

    private static BlockState masonry(BlockPos pos) {
        return switch (Math.floorMod(pos.getX() * 7 + pos.getY() * 13 + pos.getZ() * 5, 9)) {
            case 0, 4 -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            case 2 -> Blocks.TUFF_BRICKS.defaultBlockState();
            case 7 -> Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
            default -> Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        };
    }

    private static LooseTrees.Part partOf(BlockState state) {
        if (state.isAir()) return LooseTrees.Part.NOTHING;
        if (state.is(BlockTags.LOGS) || state.is(Blocks.MUSHROOM_STEM)) return LooseTrees.Part.TRUNK;
        if (state.is(Blocks.RED_MUSHROOM_BLOCK) || state.is(Blocks.BROWN_MUSHROOM_BLOCK)) return LooseTrees.Part.CROWN;
        if (state.is(BlockTags.LEAVES)) return state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT) ? LooseTrees.Part.GROUND : LooseTrees.Part.CROWN;
        return state.blocksMotion() ? LooseTrees.Part.GROUND : LooseTrees.Part.NOTHING;
    }
}
