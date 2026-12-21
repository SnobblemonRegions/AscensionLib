package com.ascensionlib.atlas;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Raises an expedition (Grass, Fire or Water) a little each tick, from when its portal opens until it is whole: the player's ground is emptied of
 * whatever the last Charter left there, then the fifteen islands are set as {@link ExpeditionLayout} has them, then the bridges between them. Nobody is
 * let through before it is done. One expedition is worked on at a time, however many are waiting.
 */
final class AtlasExpedition {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    /** Blocks from one island's centre to the next. */
    static final int SPACING = 52;
    /** How far out from its centre an island's docks are (tools/atlas_grass.py, atlas_fire.py, atlas_water.py). */
    static final int DOCK = 18;
    /** Where every island structure starts, from its island's centre, and the point it is turned about (tools/atlas_grass.py). */
    static final BlockPos ORIGIN = new BlockPos(-32, -32, -32);
    private static final BlockPos PIVOT = new BlockPos(32, 32, 32);

    private static final int CHUNKS_PER_TICK = 16, CLEARED_PER_TICK = 8000;
    /** An island is set a strip at a time, this many to an island, so that no tick takes all of its blocks. */
    private static final int SLICES = 6, SLICE = 11;
    /** Holds the expedition's chunks in memory while it is raised, so none is read from disk in the middle of a tick. It lapses by itself. */
    private static final TicketType<ChunkPos> HOLD = TicketType.create("ascensionlib_expedition", Comparator.comparingLong(ChunkPos::toLong), 1200);
    /** How long to wait for a chunk to arrive in the background before reading it there and then. */
    private static final int PATIENCE = 400;

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final class Job {
        final long seed;
        final AtlasIsland.Island where;
        final ExpeditionLayout layout;
        final ArrayList<long[]> chunks = new ArrayList<>();
        /** An operator waiting to be taken there, with no portal. */
        UUID visitor;
        int chunk, island, slice, bridge, ticks;
        long worked, worst;
        String worstAt = "";
        boolean done;

        Job(long seed, AtlasIsland.Island where) {
            this.seed = seed;
            this.where = where;
            this.layout = ExpeditionLayout.of(seed, where.type());
            var camp = where.centre();
            int east = ExpeditionLayout.WIDE * SPACING + 32, north = ExpeditionLayout.DEEP * SPACING + 32;
            for (int x = (camp.getX() - east) >> 4; x <= (camp.getX() + east) >> 4; x++)
                for (int z = (camp.getZ() - north) >> 4; z <= (camp.getZ() + 32) >> 4; z++) chunks.add(new long[] {x, z});
        }
    }

    /** By the player's slot, oldest first. */
    private static final Map<Integer, Job> JOBS = new LinkedHashMap<>();

    private AtlasExpedition() {}

    /** Starts raising this slot's expedition for this seed, unless that is already under way or done. */
    static void prepare(AtlasIsland.Island where, long seed, UUID visitor) {
        var job = JOBS.get(where.slot());
        if (job == null || job.seed != seed) {
            JOBS.remove(where.slot());
            JOBS.put(where.slot(), job = new Job(seed, where));
        }
        job.visitor = visitor;
    }

    static boolean ready(int slot, long seed) {
        var job = JOBS.get(slot);
        return job != null && job.seed == seed && job.done;
    }

    static void forget() { JOBS.clear(); }

    static void tick(MinecraftServer server) {
        var job = JOBS.values().stream().filter(j -> !j.done).findFirst().orElse(null);
        if (job == null) return;
        var level = server.getLevel(job.where.sky().dimension);
        var biome = server.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, AtlasIsland.id("atlas_" + job.where.type())));
        if (level == null || biome.isEmpty()) {
            LOG.error("The {} expedition's world or biome is missing", job.where.type());
            JOBS.remove(job.where.slot());
            return;
        }
        if (job.ticks % 600 == 0)                          // asked for at the start, and again should it ever take that long
            for (var at : job.chunks) {
                var pos = new ChunkPos((int) at[0], (int) at[1]);
                level.getChunkSource().addRegionTicket(HOLD, pos, 0, pos);
            }
        long started = System.nanoTime();
        long collecting = collected();
        if (job.ticks++ == 0) ExpeditionWilds.endSlot(server, job.where.slot());     // the ground is about to go
        String stage = job.chunk < job.chunks.size() ? "clearing" : job.island < job.layout.islands().size()
                ? "placing " + job.layout.islands().get(job.island).island() : "bridging";
        if (job.chunk < job.chunks.size()) sweep(level, job, biome.get());
        else if (job.island < job.layout.islands().size()) {
            if (!slice(level, job, job.layout.islands().get(job.island), job.slice)) { JOBS.remove(job.where.slot()); return; }
            if (++job.slice == SLICES) { job.slice = 0; job.island++; }
        } else {
            bridge(level, job.where.centre(), job.layout.bridges().get(job.bridge));
            job.done = ++job.bridge == job.layout.bridges().size();
        }
        long took = System.nanoTime() - started;
        job.worked += took;
        if (took > job.worst) {
            job.worst = took;
            job.worstAt = stage + ", " + (collected() - collecting) + " ms of it Java's memory clean-up";
        }
        if (!job.done) return;
        LOG.info("Expedition for slot {} raised in {} ticks: {} ms of work, at most {} ms in one tick ({})", job.where.slot(), job.ticks,
                job.worked / 1_000_000, job.worst / 1_000_000, job.worstAt);
        if (job.visitor != null) {
            var player = server.getPlayerList().getPlayer(job.visitor);
            job.visitor = null;
            // an operator's visit hunts as a Charter with no modifiers would
            if (player != null && AtlasIsland.arrive(player, job.where.slot(), job.where.type()))
                ExpeditionWilds.start(player, job.where, job.seed, ExpeditionWilds.PLAIN);
        }
    }

    /** Milliseconds Java has spent collecting garbage since it started. */
    private static long collected() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    /** Empties the next few chunks and gives them the expedition's biome. */
    private static void sweep(ServerLevel level, Job job, Holder<Biome> biome) {
        var painted = new ArrayList<ChunkAccess>();
        int cleared = 0;
        while (job.chunk < job.chunks.size() && painted.size() < CHUNKS_PER_TICK && cleared < CLEARED_PER_TICK) {
            var at = job.chunks.get(job.chunk);
            var chunk = level.getChunkSource().getChunkNow((int) at[0], (int) at[1]);
            if (chunk == null) {
                if (job.ticks < PATIENCE) break;                                       // still loading; carry on next tick
                chunk = level.getChunk((int) at[0], (int) at[1]);
            }
            job.chunk++;
            cleared += empty(level, chunk);
            chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> biome, level.getChunkSource().randomState().sampler());
            chunk.setUnsaved(true);
            painted.add(chunk);
        }
        level.getChunkSource().chunkMap.resendBiomesForChunks(painted);
    }

    private static int empty(ServerLevel level, LevelChunk chunk) {
        var air = Blocks.AIR.defaultBlockState();
        var pos = new BlockPos.MutableBlockPos();
        var sections = chunk.getSections();
        int cleared = 0;
        for (int s = 0; s < sections.length; s++) {
            if (sections[s].hasOnlyAir()) continue;
            int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(s));
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        if (sections[s].getBlockState(x, y, z).isAir()) continue;
                        level.setBlock(pos.set(chunk.getPos().getMinBlockX() + x, base + y, chunk.getPos().getMinBlockZ() + z), air, QUIET);
                        cleared++;
                    }
        }
        return cleared;
    }

    private static BlockPos centre(BlockPos camp, ExpeditionLayout.Cell cell) { return camp.offset(cell.x() * SPACING, 0, cell.z() * SPACING); }

    /** The part of one island that lies in one strip of its cell, west to east. */
    private static boolean slice(ServerLevel level, Job job, ExpeditionLayout.Placed placed, int slice) {
        var id = AtlasIsland.id("atlas/" + job.where.type() + "/" + placed.island());
        var template = level.getStructureManager().get(id);
        if (template.isEmpty()) {
            LOG.error("The island {} is missing from the jar", id);
            return false;
        }
        var centre = centre(job.where.centre(), placed.cell());
        var origin = centre.offset(ORIGIN);
        int west = origin.getX() + slice * SLICE;
        var strip = new BoundingBox(west, origin.getY(), origin.getZ(), west + SLICE - 1, level.getMaxBuildHeight(), centre.getZ() + 32);
        var settings = new StructurePlaceSettings().setRotation(placed.turn()).setRotationPivot(PIVOT).setKnownShape(true).setBoundingBox(strip);
        template.get().placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        return true;
    }

    /** A railed plank bridge from one island's dock to the next one's, which opens the fence round both. */
    private static void bridge(ServerLevel level, BlockPos camp, ExpeditionLayout.Bridge bridge) {
        var from = centre(camp, bridge.from());
        int dx = bridge.to().x() - bridge.from().x(), dz = bridge.to().z() - bridge.from().z();
        boolean alongX = dx != 0;
        var planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        var rail = Blocks.SPRUCE_FENCE.defaultBlockState()
                .setValue(alongX ? CrossCollisionBlock.EAST : CrossCollisionBlock.NORTH, true)
                .setValue(alongX ? CrossCollisionBlock.WEST : CrossCollisionBlock.SOUTH, true);
        BlockState beam = Blocks.SPRUCE_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, alongX ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
        for (int k = DOCK; k <= SPACING - DOCK; k++)
            for (int t = -2; t <= 2; t++) {
                var deck = from.offset(dx * k + Math.abs(dz) * t, 0, dz * k + Math.abs(dx) * t);
                level.setBlock(deck, planks, QUIET);
                if (Math.abs(t) < 2) {
                    for (int y = 1; y <= 6; y++) level.setBlock(deck.above(y), Blocks.AIR.defaultBlockState(), QUIET);
                    continue;
                }
                level.setBlock(deck.below(), beam, QUIET);
                level.setBlock(deck.above(), rail, QUIET);
                if ((k - DOCK) % 8 == 0)
                    level.setBlock(deck.above(2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false), QUIET);
            }
    }
}
