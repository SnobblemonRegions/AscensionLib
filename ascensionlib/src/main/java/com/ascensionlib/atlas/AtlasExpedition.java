package com.ascensionlib.atlas;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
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
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Raises an expedition a little each tick, from when its portal opens until it is whole: the player's ground is emptied of whatever the last
 * Charter left there, then the isles are set as the Charter's {@link AtlasDirector.Plan} has them, then the bridges between them. The landmarks are
 * structure files; the wild isles are forged on another thread meanwhile. Nobody is let through before it is done. One expedition is worked on at a
 * time, however many are waiting.
 */
final class AtlasExpedition {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    /** Blocks from one island's centre to the next. */
    static final int SPACING = 52;
    /** How far out from its centre an island's docks are (tools/atlas_grass.py and the other types' scripts, IsleForge). */
    static final int DOCK = 18;
    /** Where every island structure starts, from its island's centre, and the point it is turned about (tools/atlas_grass.py). */
    static final BlockPos ORIGIN = new BlockPos(-32, -32, -32);
    private static final BlockPos PIVOT = new BlockPos(32, 32, 32);

    private static final int CHUNKS_PER_TICK = 16, CLEARED_PER_TICK = 8000, SET_PER_TICK = 5000, BRIDGES_PER_TICK = 2;
    /** An island is set a strip at a time, this many to an island, so that no tick takes all of its blocks. */
    private static final int SLICES = 6, SLICE = 11;
    /** Holds the expedition's chunks in memory while it is raised, so none is read from disk in the middle of a tick. It lapses by itself. */
    private static final TicketType<ChunkPos> HOLD = TicketType.create("ascensionlib_expedition", Comparator.comparingLong(ChunkPos::toLong), 1200);
    /** How long to wait for a chunk to arrive in the background before reading it there and then. */
    private static final int PATIENCE = 400;

    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** What a run needs of the ground it is on: the plan, and by isle the places to stand ({@link ExpeditionHunt#spots}, and the forged ones). */
    record Ground(AtlasDirector.Plan plan, Map<String, List<ExpeditionHunt.Spot>> spots, Map<ExpeditionLayout.Bridge, ExpeditionBridge> bridges,
                  Map<ExpeditionLayout.Bridge, ExpeditionBridge> secrets) {
        /** {@code bridges} stand already; the secret ones are worked out here and do not. */
        static Ground of(AtlasDirector.Plan plan, Map<String, List<ExpeditionHunt.Spot>> spots, Map<ExpeditionLayout.Bridge, ExpeditionBridge> bridges) {
            var secrets = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
            for (var secret : plan.layout().secrets()) secrets.put(secret.bridge(), ExpeditionBridge.of(plan, secret.bridge()));
            return new Ground(plan, spots, bridges, secrets);
        }
    }

    private static final class Job {
        final AtlasIsland.Island where;
        final AtlasDirector.Plan plan;
        final ArrayList<long[]> chunks = new ArrayList<>();
        /** The wild isles, by their id, as they come from the forge. */
        final Map<String, CompletableFuture<IsleForge.Isle>> forged = new HashMap<>();
        /** The landmarks' files, each read into the server's own store of structures before its turn comes. */
        final Map<String, CompletableFuture<?>> files = new HashMap<>();
        final List<ExpeditionBridge> bridges = new ArrayList<>();
        Ground ground;
        /** An operator waiting to be taken there, with no portal. */
        UUID visitor;
        int chunk, island, slice, bridge, ticks, waited;
        long worked, worst;
        String worstAt = "";
        boolean done;

        Job(AtlasDirector.Plan plan, AtlasIsland.Island where) {
            this.where = where;
            this.plan = plan;
            var camp = where.centre();
            int east = ExpeditionLayout.WIDE * SPACING + 32, north = ExpeditionLayout.DEEP * SPACING + 32;
            for (int x = (camp.getX() - east) >> 4; x <= (camp.getX() + east) >> 4; x++)
                for (int z = (camp.getZ() - north) >> 4; z <= (camp.getZ() + 32) >> 4; z++) chunks.add(new long[] {x, z});
            for (var placed : plan.layout().islands())
                if (placed.wild()) forged.put(placed.island(), forge(plan, placed));
            for (var link : plan.layout().bridges()) bridges.add(ExpeditionBridge.of(plan, link));
        }
    }

    static IsleForge.Isle forgeNow(AtlasDirector.Plan plan, ExpeditionLayout.Placed placed) {
        return IsleForge.forge(placed.kind(), IslePalettes.of(plan.map(), placed.region()), plan.seed() * 31 + placed.cell().x() * 1009L + placed.cell().z() * 9176L);
    }

    private static CompletableFuture<IsleForge.Isle> forge(AtlasDirector.Plan plan, ExpeditionLayout.Placed placed) {
        return CompletableFuture.supplyAsync(() -> forgeNow(plan, placed), Util.backgroundExecutor());
    }

    /** By the player's slot, oldest first. */
    private static final Map<Integer, Job> JOBS = new LinkedHashMap<>();

    private AtlasExpedition() {}

    /** Starts raising this slot's expedition for this plan, unless that is already under way or done. */
    static void prepare(AtlasIsland.Island where, AtlasDirector.Plan plan, UUID visitor) {
        var job = JOBS.get(where.slot());
        if (job == null || !job.plan.equals(plan)) {
            JOBS.remove(where.slot());
            JOBS.put(where.slot(), job = new Job(plan, where));
        }
        job.visitor = visitor;
    }

    static boolean ready(int slot, AtlasDirector.Plan plan) {
        var job = JOBS.get(slot);
        return job != null && job.plan.equals(plan) && job.done;
    }

    /** How many expeditions are raised before this one, or -1 when it is not among those to be raised. */
    static int ahead(int slot, AtlasDirector.Plan plan) {
        int before = 0;
        for (var entry : JOBS.entrySet()) {
            if (entry.getKey() == slot) return entry.getValue().plan.equals(plan) ? before : -1;
            if (!entry.getValue().done) before++;
        }
        return -1;
    }

    /** The ground that stands on a slot, or null when none has been raised there since the server started. */
    static Ground ground(int slot) {
        var job = JOBS.get(slot);
        return job == null || !job.done ? null : job.ground;
    }

    /** An expedition worked out without a world, for tests: every isle's places to stand. */
    static Ground surveyed(AtlasDirector.Plan plan) {
        var spots = new HashMap<>(ExpeditionHunt.spots(plan.type()));
        for (var placed : plan.layout().islands()) if (placed.wild()) spots.put(placed.island(), forgeNow(plan, placed).spots());
        var bridges = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
        for (var link : plan.layout().bridges()) bridges.put(link, ExpeditionBridge.of(plan, link));
        return Ground.of(plan, spots, bridges);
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
        if (job.ticks++ == 0) {
            ExpeditionWilds.endSlot(server, job.where.slot());                           // the ground is about to go
            var store = level.getStructureManager();
            for (var placed : job.plan.layout().islands())
                if (!placed.wild()) job.files.put(placed.island(), CompletableFuture.runAsync(() -> store.get(file(job, placed)), Util.backgroundExecutor()));
        }
        var islands = job.plan.layout().islands();
        String stage = job.chunk < job.chunks.size() ? "clearing" : job.island < islands.size() ? "placing " + islands.get(job.island).name() : "bridging";
        if (job.chunk < job.chunks.size()) sweep(level, job, biome.get());
        else if (job.island < islands.size()) {
            var placed = islands.get(job.island);
            if (placed.wild()) {
                if (!scatter(level, job, placed)) return;                            // still in the forge
            } else {
                if (!job.files.get(placed.island()).isDone()) {
                    job.waited++;
                    return;
                }
                if (!slice(level, job, placed, job.slice)) { JOBS.remove(job.where.slot()); return; }
                if (++job.slice == SLICES) { job.slice = 0; job.island++; }
            }
        } else {
            for (int i = 0; i < BRIDGES_PER_TICK && job.bridge < job.bridges.size(); i++) {
                var bridge = job.bridges.get(job.bridge++);
                set(level, job.where.centre(), bridge.build());
                bridge.up = true;
            }
            job.done = job.bridge == job.bridges.size();
        }
        long took = System.nanoTime() - started;
        job.worked += took;
        if (took > job.worst) {
            job.worst = took;
            job.worstAt = stage + ", " + (collected() - collecting) + " ms of it Java's memory clean-up";
        }
        if (!job.done) return;
        var spots = new HashMap<>(ExpeditionHunt.spots(job.where.type()));
        job.forged.forEach((name, isle) -> spots.put(name, isle.join().spots()));
        var bridges = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
        for (var bridge : job.bridges) bridges.put(bridge.link, bridge);
        job.ground = Ground.of(job.plan, spots, bridges);
        job.forged.clear();
        LOG.info("Expedition \"{}\" ({}, {} isles) for slot {} raised in {} ticks ({} waiting on the background): {} ms of work, at most {} ms in one tick ({})",
                job.plan.map().name(), job.plan.map().shape(), islands.size(), job.where.slot(), job.ticks, job.waited, job.worked / 1_000_000,
                job.worst / 1_000_000, job.worstAt);
        if (job.visitor != null) {
            var player = server.getPlayerList().getPlayer(job.visitor);
            job.visitor = null;
            // an operator's visit hunts as a Charter with no modifiers would
            if (player != null && AtlasIsland.arrive(player, job.where.slot(), job.where.type()))
                ExpeditionWilds.start(player, job.where, job.ground, ExpeditionWilds.PLAIN);
        }
    }

    /** Sets blocks given relative to the camp. */
    static void set(ServerLevel level, BlockPos camp, List<ExpeditionBridge.Part> parts) {
        for (var part : parts) level.setBlock(camp.offset(part.at()), part.state(), QUIET);
    }

    /** The next few thousand blocks of a wild isle; false while the forge still has it. */
    private static boolean scatter(ServerLevel level, Job job, ExpeditionLayout.Placed placed) {
        var forged = job.forged.get(placed.island());
        if (!forged.isDone()) {
            job.waited++;
            return false;
        }
        var pieces = forged.join().pieces();
        var centre = centre(job.where.centre(), placed);
        var at = new BlockPos.MutableBlockPos();
        int end = Math.min(pieces.size(), (job.slice + 1) * SET_PER_TICK);
        for (int i = job.slice * SET_PER_TICK; i < end; i++) {
            var piece = pieces.get(i);
            int x = piece.x(), z = piece.z();
            switch (placed.turn()) {
                case CLOCKWISE_90 -> at.set(-z, 0, x);
                case CLOCKWISE_180 -> at.set(-x, 0, -z);
                case COUNTERCLOCKWISE_90 -> at.set(z, 0, -x);
                default -> at.set(x, 0, z);
            }
            at.set(centre.getX() + at.getX(), centre.getY() + piece.y(), centre.getZ() + at.getZ());
            level.setBlock(at, piece.state().rotate(placed.turn()), QUIET);
        }
        job.slice++;
        if (end == pieces.size()) { job.slice = 0; job.island++; }
        return true;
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

    static int empty(ServerLevel level, LevelChunk chunk) {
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

    private static BlockPos centre(BlockPos camp, ExpeditionLayout.Placed placed) {
        return camp.offset(placed.cell().x() * SPACING, placed.height(), placed.cell().z() * SPACING);
    }

    private static ResourceLocation file(Job job, ExpeditionLayout.Placed placed) { return AtlasIsland.id("atlas/" + job.where.type() + "/" + placed.island()); }

    /** The part of one island that lies in one strip of its cell, west to east. */
    private static boolean slice(ServerLevel level, Job job, ExpeditionLayout.Placed placed, int slice) {
        var id = file(job, placed);
        var template = level.getStructureManager().get(id);
        if (template.isEmpty()) {
            LOG.error("The island {} is missing from the jar", id);
            return false;
        }
        var centre = centre(job.where.centre(), placed);
        var origin = centre.offset(ORIGIN);
        int west = origin.getX() + slice * SLICE;
        var strip = new BoundingBox(west, origin.getY(), origin.getZ(), west + SLICE - 1, level.getMaxBuildHeight(), centre.getZ() + 32);
        var settings = new StructurePlaceSettings().setRotation(placed.turn()).setRotationPivot(PIVOT).setKnownShape(true).setBoundingBox(strip);
        template.get().placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        return true;
    }
}
