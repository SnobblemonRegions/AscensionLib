package com.ascensionlib.atlas;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Raises expeditions a little each tick, from when a portal opens until its islands are whole: the player's ground is emptied of whatever the last
 * Charter left there, then the isles are set as the Charter's {@link AtlasDirector.Plan} has them, then the bridges between them. The landmarks are
 * structure files; the wild isles are forged on another thread meanwhile. Nobody is let through before it is done.
 *
 * <p>Whoever asked first is served first ({@link RaiseQueue}), and however many are waiting, one tick's work on all of them stays within one
 * {@link RaiseBudget}. No chunk is ever read from disk in the middle of a tick. A job that breaks is logged once and dropped: whoever waits for it finds it
 * neither {@link #ready} nor {@link #ahead} of anything, and gives the Charter back.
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

    /** Blocks of a wild isle set in one piece of work. */
    private static final int SET = 1000;
    /** A landmark is set a strip at a time, this many to an island, so that no tick takes all of its blocks. */
    private static final int SLICES = 6, SLICE = 11;
    /** Holds the expedition's chunks in memory while it is raised, so none is read from disk in the middle of a tick. It lapses by itself. */
    private static final TicketType<ChunkPos> HOLD = TicketType.create("ascensionlib_expedition", Comparator.comparingLong(ChunkPos::toLong), 1200);
    /** Ticks without anything getting done after which a job is given up: its chunks or files do not come. */
    private static final int PATIENCE = 2400;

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
        final long asked = System.nanoTime();
        /** Every chunk that is held in memory for it, and those of them still to be emptied. */
        final List<ChunkPos> held = new ArrayList<>();
        final ArrayDeque<ChunkPos> sweep = new ArrayDeque<>();
        /** Chunks further out that something was left standing in, as they are found on the disk; null once they are among the others. */
        CompletableFuture<List<ChunkPos>> leftovers;
        /** The wild isles, by their id, as they come from the forge. */
        final Map<String, CompletableFuture<IsleForge.Isle>> forged = new HashMap<>();
        /** The landmarks' files, each read into the server's own store of structures before its turn comes. */
        final Map<String, CompletableFuture<?>> files = new HashMap<>();
        final List<ExpeditionBridge> bridges = new ArrayList<>();
        final Map<String, List<ExpeditionHunt.Spot>> spots = new HashMap<>();
        /** An operator waiting to be taken there, with no portal. */
        UUID visitor;
        int island, slice, bridge, ticks, waited, idle;
        long worked, worst;
        String worstAt = "";
        boolean begun;

        Job(AtlasDirector.Plan plan, AtlasIsland.Island where) {
            this.where = where;
            this.plan = plan;
        }

        String stage() {
            var islands = plan.layout().islands();
            return leftovers != null || !sweep.isEmpty() ? "clearing" : island < islands.size() ? "placing " + islands.get(island).name() : "bridging";
        }

        RaiseBudget.Kind kind() {
            var islands = plan.layout().islands();
            return leftovers != null || !sweep.isEmpty() ? RaiseBudget.Kind.CLEARING : island == islands.size() ? RaiseBudget.Kind.BRIDGE
                    : islands.get(island).wild() ? RaiseBudget.Kind.ISLE : RaiseBudget.Kind.LANDMARK;
        }

        boolean done() { return begun && leftovers == null && sweep.isEmpty() && island == plan.layout().islands().size() && bridge == bridges.size(); }
    }

    /** Ground that is whole and waits for its player. */
    private record Raised(AtlasDirector.Plan plan, Ground ground) {}

    /** The chunks of a ground that may have blocks in them. {@code all} is false while others may have some too, from before the server started. */
    private record Stood(LongOpenHashSet chunks, boolean all) {}

    static IsleForge.Isle forgeNow(AtlasDirector.Plan plan, ExpeditionLayout.Placed placed) {
        return IsleForge.forge(placed.kind(), IslePalettes.of(plan.map(), placed.region()), plan.seed() * 31 + placed.cell().x() * 1009L + placed.cell().z() * 9176L);
    }

    private static CompletableFuture<IsleForge.Isle> forge(AtlasDirector.Plan plan, ExpeditionLayout.Placed placed) {
        return CompletableFuture.supplyAsync(() -> forgeNow(plan, placed), Util.backgroundExecutor());
    }

    private static final RaiseQueue<Job> QUEUE = new RaiseQueue<>();
    /** By the player's slot. */
    private static final Map<Integer, Raised> RAISED = new HashMap<>();
    private static final Map<AtlasIsland.Island, Stood> STOOD = new HashMap<>();

    private AtlasExpedition() {}

    /** Asks for this slot's expedition to be raised for this plan, unless that is already under way or done. */
    static void prepare(AtlasIsland.Island where, AtlasDirector.Plan plan, UUID visitor) {
        if (ready(where.slot(), plan) && visitor == null) return;
        var job = QUEUE.get(where.slot());
        if (job == null || !job.plan.equals(plan) || !job.where.equals(where)) {
            RAISED.remove(where.slot());
            QUEUE.add(where.slot(), job = new Job(plan, where));
        }
        job.visitor = visitor;
    }

    static boolean ready(int slot, AtlasDirector.Plan plan) {
        var raised = RAISED.get(slot);
        return raised != null && raised.plan.equals(plan);
    }

    /** How many expeditions are raised before this one, or -1 when it is not among those to be raised: it is ready, or it broke. */
    static int ahead(int slot, AtlasDirector.Plan plan) {
        var job = QUEUE.get(slot);
        return job == null || !job.plan.equals(plan) ? -1 : QUEUE.ahead(slot);
    }

    /** What someone who waits is told, from their place in the line. */
    static String waiting(int ahead) { return "The islands are forming." + (ahead <= 0 ? "" : " " + ahead + " ahead of you."); }

    /** Nobody waits for it any more. One that is under way is finished all the same, since the same Charter asks for the same ground. */
    static void drop(int slot, AtlasDirector.Plan plan) {
        var job = QUEUE.get(slot);
        if (job != null && !job.begun && job.plan.equals(plan)) QUEUE.remove(slot, job);
    }

    /** Hands over the ground that stands on a slot, to the one run it was raised for; null when none does. */
    static Ground take(int slot) {
        var raised = RAISED.remove(slot);
        return raised == null ? null : raised.ground;
    }

    /** An expedition worked out without a world, for tests: every isle's places to stand. */
    static Ground surveyed(AtlasDirector.Plan plan) {
        var spots = new HashMap<>(ExpeditionHunt.spots(plan.type()));
        for (var placed : plan.layout().islands()) if (placed.wild()) spots.put(placed.island(), forgeNow(plan, placed).spots());
        var bridges = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
        for (var link : plan.layout().bridges()) bridges.put(link, ExpeditionBridge.of(plan, link));
        return Ground.of(plan, spots, bridges);
    }

    static void forget() {
        QUEUE.clear();
        RAISED.clear();
        STOOD.clear();
    }

    static void tick(MinecraftServer server, RaiseBudget budget) {
        if (QUEUE.size() == 0) return;
        var front = QUEUE.front();
        for (var job : front) guarded(server, job, () -> tend(server, job));
        for (var job : front)
            if (QUEUE.get(job.where.slot()) == job) guarded(server, job, () -> work(server, job, budget));
    }

    private static void guarded(MinecraftServer server, Job job, Runnable part) {
        try {
            part.run();
        } catch (RuntimeException failure) {
            LOG.error("The expedition \"{}\" for slot {} could not be raised and was dropped ({})", job.plan.map().name(), job.where.slot(), job.stage(), failure);
            QUEUE.remove(job.where.slot(), job);
            var visitor = job.visitor == null ? null : server.getPlayerList().getPlayer(job.visitor);
            if (visitor != null) visitor.displayClientMessage(net.minecraft.network.chat.Component.literal("The islands could not form."), true);
        }
    }

    private static ServerLevel level(MinecraftServer server, Job job) {
        var level = server.getLevel(job.where.sky().dimension);
        if (level == null) throw new IllegalStateException("The world " + job.where.sky().dimension.location() + " is not loaded");
        return level;
    }

    /** What a job under way needs each tick, whether or not its turn to be worked on comes. */
    private static void tend(MinecraftServer server, Job job) {
        var level = level(server, job);
        if (!job.begun) begin(server, level, job);
        if (job.leftovers != null && job.leftovers.isDone()) {
            var more = job.leftovers.join();
            job.leftovers = null;
            job.sweep.addAll(more);
            job.held.addAll(more);
            hold(level, more);
            for (var pos : more) STOOD.get(job.where).chunks.add(pos.toLong());
        }
        if (++job.ticks % 600 == 0) hold(level, job.held);                               // should it ever take that long
        if (++job.idle > PATIENCE) throw new IllegalStateException("Nothing has moved for " + PATIENCE + " ticks: " + job.sweep.size() + " chunks to clear, waiting for the disk or the forge");
    }

    private static void hold(ServerLevel level, List<ChunkPos> chunks) { for (var pos : chunks) level.getChunkSource().addRegionTicket(HOLD, pos, 0, pos); }

    private static void begin(MinecraftServer server, ServerLevel level, Job job) {
        job.begun = true;
        ExpeditionWilds.endSlot(server, job.where.slot());                               // the ground is about to go
        var camp = job.where.centre();
        var needed = chunks(job.plan.layout(), camp);
        var before = STOOD.get(job.where);
        var touched = new LongOpenHashSet(needed);
        if (before != null) touched.addAll(before.chunks);
        boolean all = before != null && before.all;
        STOOD.put(job.where, new Stood(touched, all));                                   // until it is done, what stood there may still be there
        for (long at : touched) {
            job.held.add(new ChunkPos(at));
            job.sweep.add(new ChunkPos(at));
        }
        hold(level, job.held);
        if (!all) job.leftovers = leftovers(level, camp, touched);
        var store = level.getStructureManager();
        for (var placed : job.plan.layout().islands())
            if (placed.wild()) job.forged.put(placed.island(), forge(job.plan, placed));
            else job.files.put(placed.island(), CompletableFuture.runAsync(() -> store.get(file(job, placed)), Util.backgroundExecutor()));
        for (var link : job.plan.layout().bridges()) job.bridges.add(ExpeditionBridge.of(job.plan, link));
    }

    /** The chunks a layout's isles and bridges lie in, and one more all round so that nobody on them stands under another sky. */
    static LongOpenHashSet chunks(ExpeditionLayout layout, BlockPos camp) {
        var out = new LongOpenHashSet();
        int reach = 32 + 16;
        for (var placed : layout.islands()) {
            var centre = centre(camp, placed);
            for (int x = (centre.getX() - reach) >> 4; x <= (centre.getX() + reach) >> 4; x++)
                for (int z = (centre.getZ() - reach) >> 4; z <= (centre.getZ() + reach) >> 4; z++) out.add(ChunkPos.asLong(x, z));
        }
        return out;
    }

    /** Every chunk any layout can reach. */
    static LongOpenHashSet grid(BlockPos camp) {
        var out = new LongOpenHashSet();
        int east = ExpeditionLayout.WIDE * SPACING + 32, north = ExpeditionLayout.DEEP * SPACING + 32;
        for (int x = (camp.getX() - east) >> 4; x <= (camp.getX() + east) >> 4; x++)
            for (int z = (camp.getZ() - north) >> 4; z <= (camp.getZ() + 32) >> 4; z++) out.add(ChunkPos.asLong(x, z));
        return out;
    }

    /**
     * Which of the other chunks have something standing in them from before the server started. The saved chunks are looked into in the background,
     * and one that is empty or was never made is not loaded at all.
     */
    private static CompletableFuture<List<ChunkPos>> leftovers(ServerLevel level, BlockPos camp, LongOpenHashSet known) {
        var found = new ArrayList<CompletableFuture<ChunkPos>>();
        for (long at : grid(camp)) {
            if (known.contains(at)) continue;
            var pos = new ChunkPos(at);
            if (level.getChunkSource().getChunkNow(pos.x, pos.z) != null) found.add(CompletableFuture.completedFuture(pos));
            else found.add(level.getChunkSource().chunkMap.read(pos).handle((saved, failure) -> failure != null || saved.isPresent() && !bare(saved.get()) ? pos : null));
        }
        return CompletableFuture.allOf(found.toArray(CompletableFuture[]::new))
                .thenApply(nothing -> found.stream().map(CompletableFuture::join).filter(java.util.Objects::nonNull).toList());
    }

    /** Whether a chunk as it is saved holds nothing but air. */
    static boolean bare(CompoundTag chunk) {
        for (var section : chunk.getList("sections", Tag.TAG_COMPOUND))
            for (var state : ((CompoundTag) section).getCompound("block_states").getList("palette", Tag.TAG_COMPOUND))
                if (!((CompoundTag) state).getString("Name").equals("minecraft:air")) return false;
        return true;
    }

    /** Works on one job until it is done, has to wait, or the tick's time is up. */
    private static void work(MinecraftServer server, Job job, RaiseBudget budget) {
        var level = level(server, job);
        var biome = server.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, AtlasIsland.id("atlas_" + job.where.type())))
                .orElseThrow(() -> new IllegalStateException("The biome of the " + job.where.type() + " islands is missing"));
        long before = budget.spent(), collecting = collected();
        var stage = job.stage();
        while (!job.done()) {
            var kind = job.kind();
            if (!budget.allows(kind)) break;
            long started = System.nanoTime();
            boolean moved = switch (kind) {
                case CLEARING -> sweep(level, job, biome);
                case ISLE -> scatter(level, job, job.plan.layout().islands().get(job.island));
                case LANDMARK -> landmark(level, job, job.plan.layout().islands().get(job.island));
                default -> bridge(level, job);
            };
            long took = System.nanoTime() - started;
            if (!moved) {
                budget.looked(took);
                job.waited++;
                break;
            }
            job.idle = 0;
            budget.did(kind, took);
        }
        long took = budget.spent() - before;
        job.worked += took;
        if (took > job.worst) {
            job.worst = took;
            job.worstAt = stage + ", " + (collected() - collecting) + " ms of it Java's memory clean-up";
        }
        if (job.done()) finish(server, job);
    }

    private static void finish(MinecraftServer server, Job job) {
        var spots = new HashMap<>(ExpeditionHunt.spots(job.where.type()));
        spots.putAll(job.spots);
        var bridges = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
        for (var bridge : job.bridges) bridges.put(bridge.link, bridge);
        RAISED.put(job.where.slot(), new Raised(job.plan, Ground.of(job.plan, spots, bridges)));
        QUEUE.remove(job.where.slot(), job);
        STOOD.put(job.where, new Stood(chunks(job.plan.layout(), job.where.centre()), true));
        LOG.info("Expedition \"{}\" ({}, {} isles) for slot {} raised in {} ticks ({} waiting on the background), {} s after it was asked for, {} still in line: {} ms of work, at most {} ms in one tick ({})",
                job.plan.map().name(), job.plan.map().shape(), job.plan.layout().islands().size(), job.where.slot(), job.ticks, job.waited,
                (System.nanoTime() - job.asked) / 1_000_000_000, QUEUE.size(), job.worked / 1_000_000, job.worst / 1_000_000, job.worstAt);
        var player = job.visitor == null ? null : server.getPlayerList().getPlayer(job.visitor);
        // an operator's visit hunts as a Charter with no modifiers would
        if (player != null && AtlasIsland.arrive(player, job.where.slot(), job.where.type()))
            ExpeditionWilds.start(player, job.where, take(job.where.slot()), ExpeditionWilds.PLAIN);
    }

    private static boolean bridge(ServerLevel level, Job job) {
        var bridge = job.bridges.get(job.bridge);
        set(level, job.where.centre(), bridge.build());
        bridge.up = true;
        job.bridge++;
        return true;
    }

    /** Sets blocks given relative to the camp. */
    static void set(ServerLevel level, BlockPos camp, List<ExpeditionBridge.Part> parts) {
        for (var part : parts) level.setBlock(camp.offset(part.at()), part.state(), QUIET);
    }

    /** The next blocks of a wild isle; false while the forge still has it. */
    private static boolean scatter(ServerLevel level, Job job, ExpeditionLayout.Placed placed) {
        var forged = job.forged.get(placed.island());
        if (!forged.isDone()) return false;
        var isle = forged.join();
        var pieces = isle.pieces();
        var centre = centre(job.where.centre(), placed);
        var at = new BlockPos.MutableBlockPos();
        int end = Math.min(pieces.size(), (job.slice + 1) * SET);
        for (int i = job.slice * SET; i < end; i++) {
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
        if (end == pieces.size()) {
            job.spots.put(placed.island(), isle.spots());
            job.forged.remove(placed.island());                                          // its blocks are in the world now, and need not be kept as well
            job.slice = 0;
            job.island++;
        }
        return true;
    }

    /** Milliseconds Java has spent collecting garbage since it started. */
    private static long collected() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    /** Empties the next chunk that is there and gives it the expedition's biome; false while none of them is. */
    private static boolean sweep(ServerLevel level, Job job, Holder<Biome> biome) {
        for (int i = job.sweep.size(); i > 0; i--) {
            var pos = job.sweep.poll();
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) {                                                         // still loading: the others first
                job.sweep.add(pos);
                continue;
            }
            clean(level, chunk, biome);
            return true;
        }
        return false;
    }

    /** Leaves a chunk with nothing in it and this biome all over. One that is like that already is left alone, and so not saved again. */
    static void clean(ServerLevel level, LevelChunk chunk, Holder<Biome> biome) {
        int cleared = empty(level, chunk);
        // it is always painted whole, so one corner tells
        boolean painted = chunk.getNoiseBiome(QuartPos.fromBlock(chunk.getPos().getMinBlockX()), QuartPos.fromBlock(level.getMinBuildHeight()), QuartPos.fromBlock(chunk.getPos().getMinBlockZ())).equals(biome);
        if (cleared == 0 && painted) return;
        if (!painted) chunk.fillBiomesFromNoise((x, y, z, sampler) -> biome, level.getChunkSource().randomState().sampler());
        chunk.setUnsaved(true);
        if (!painted) level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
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

    /** The next strip of a landmark; false while its file is still being read. */
    private static boolean landmark(ServerLevel level, Job job, ExpeditionLayout.Placed placed) {
        if (!job.files.get(placed.island()).isDone()) return false;
        slice(level, job, placed, job.slice);
        if (++job.slice == SLICES) { job.slice = 0; job.island++; }
        return true;
    }

    /** The part of one island that lies in one strip of its cell, west to east. */
    private static void slice(ServerLevel level, Job job, ExpeditionLayout.Placed placed, int slice) {
        var id = file(job, placed);
        var template = level.getStructureManager().get(id);
        if (template.isEmpty()) throw new IllegalStateException("The island " + id + " is missing from the jar");
        var centre = centre(job.where.centre(), placed);
        var origin = centre.offset(ORIGIN);
        int west = origin.getX() + slice * SLICE;
        var strip = new BoundingBox(west, origin.getY(), origin.getZ(), west + SLICE - 1, level.getMaxBuildHeight(), centre.getZ() + 32);
        var settings = new StructurePlaceSettings().setRotation(placed.turn()).setRotationPivot(PIVOT).setKnownShape(true).setBoundingBox(strip);
        template.get().placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
    }
}
