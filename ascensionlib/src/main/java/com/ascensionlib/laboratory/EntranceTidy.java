package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.LooseTrees;
import java.util.HashMap;
import java.util.Iterator;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Takes away the tree tops that world generation leaves hanging over a Deep Campus's entrance. The entrance clears its own court, but the world is made chunk by
 * chunk: a neighbouring chunk can grow a tree into a finished part of the court afterwards and then lose the trunk to its own part of the entrance.
 * It also fells the trees that stand right in front of the gate.
 *
 * <p>It runs once, straight after the ground round the entrance has been generated, and only removes natural tree parts that stand on nothing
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
    /** The height of the space over the court in the entrance's template (laboratory_entrance.py: RISE). */
    private static final int RISE = 24;
    /** Ticks a chunk may have had a player near it and still count as untouched. */
    private static final long UNTOUCHED = 600;
    private static final int CHECK_EVERY = 20;
    /** Checks before giving up on an entrance whose surroundings were never fully generated; the next chunk made there asks again. */
    private static final int PATIENCE = 120;

    private record Entrance(ResourceKey<Level> dimension, ChunkPos start) {}

    private static final Map<Entrance, Integer> PENDING = new HashMap<>();

    private EntranceTidy() {}

    public static void register() {
        ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) -> {
            if (!chunk.hasAnyStructureReferences()) return;
            var structure = campus(level);
            if (structure == null) return;
            for (long start : chunk.getReferencesForStructure(structure)) {
                var pos = new ChunkPos(start);
                // the court is 25 wide and starts in this chunk: only the chunks round it matter, not the whole Campus below
                if (pos.getChessboardDistance(chunk.getPos()) <= 3) PENDING.put(new Entrance(level.dimension(), pos), 0);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (PENDING.isEmpty() || server.getTickCount() % CHECK_EVERY != 0) return;
            for (Iterator<Map.Entry<Entrance, Integer>> all = PENDING.entrySet().iterator(); all.hasNext(); ) {
                var entry = all.next();
                var level = server.getLevel(entry.getKey().dimension());
                boolean done = true;
                try {
                    done = level == null || tidy(level, entry.getKey().start());
                } catch (RuntimeException failure) {
                    LOG.warn("Could not tidy the trees at the laboratory entrance in chunk {}", entry.getKey().start(), failure);
                }
                if (done || entry.setValue(entry.getValue() + 1) >= PATIENCE) all.remove();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
    }

    private static Structure campus(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(Laboratories.Kind.CAMPUS.structure());
    }

    /** Whether this entrance is finished with: tidied, or not to be touched. False while part of its surroundings is not there yet. */
    private static boolean tidy(ServerLevel level, ChunkPos startChunk) {
        LevelChunk home = level.getChunkSource().getChunkNow(startChunk.x, startChunk.z);
        if (home == null) return false;
        var structure = campus(level);
        var start = structure == null ? null : home.getStartForStructure(structure);
        if (start == null || !start.isValid()) return true;
        var entrance = start.getPieces().getFirst();                                // a jigsaw's first piece is its start: the entrance
        BoundingBox court = entrance.getBoundingBox();
        int x0 = court.minX() - MARGIN, z0 = court.minZ() - MARGIN, y0 = court.maxY() - RISE + 1 - BELOW;
        int sizeX = court.getXSpan() + 2 * MARGIN, sizeZ = court.getZSpan() + 2 * MARGIN;
        int sizeY = Math.min(level.getMaxBuildHeight(), court.maxY() + MARGIN) - y0;
        for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x0 + sizeX - 1); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z0 + sizeZ - 1); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return false;
                if (chunk.getInhabitedTime() > UNTOUCHED) return true;
            }
        }
        Direction out = entrance.getRotation().rotate(Direction.SOUTH);             // the gate is in the template's south wall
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

    private static LooseTrees.Part partOf(BlockState state) {
        if (state.isAir()) return LooseTrees.Part.NOTHING;
        if (state.is(BlockTags.LOGS) || state.is(Blocks.MUSHROOM_STEM)) return LooseTrees.Part.TRUNK;
        if (state.is(Blocks.RED_MUSHROOM_BLOCK) || state.is(Blocks.BROWN_MUSHROOM_BLOCK)) return LooseTrees.Part.CROWN;
        if (state.is(BlockTags.LEAVES)) return state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT) ? LooseTrees.Part.GROUND : LooseTrees.Part.CROWN;
        return state.blocksMotion() ? LooseTrees.Part.GROUND : LooseTrees.Part.NOTHING;
    }
}
