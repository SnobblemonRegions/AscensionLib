package com.ascensionlib.atlas;

import com.cobbleascend.domain.v1.LegendRules.Legend;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The six islands of the legendaries: each a list of structure files of at most 48 blocks a side with a manifest beside them. An island is the same for
 * everyone and nothing on it can be changed, so it is set once, a little each tick, and lent out from then on; another copy is only made when all that
 * stand are in use. Which copies are whole is saved with the world, and one that stopped half way is started again.
 */
final class LegendIsland {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final int SPACING = 1024, SET = 1000;
    /** Ticks without anything getting done after which an island is given up, and how long its ground may take to come from the disk. */
    /** Players on islands of one legendary at a time, and so the most copies of it a world ever holds. */
    static final int COPIES = 16;
    private static final TicketType<ChunkPos> HOLD = TicketType.create("ascensionlib_legends", Comparator.comparingLong(ChunkPos::toLong), 1200);

    /** One legendary's island: {@code box} is every block of it, and the rest is where things stand, all from the point it is set at. */
    record Plan(Legend legend, String island, String name, AtlasIsland.Sky sky, BlockPos arrival, BlockPos gate, BlockPos anchor, int low, BlockPos from, BlockPos to,
                List<Piece> pieces, int version) {}

    private record Piece(String file, BlockPos offset) {}

    /** One copy of an island. */
    record Copy(Plan plan, int number) {
        BlockPos at(BlockPos local) { return local.offset(number * SPACING, 0, plan.legend().ordinal() * SPACING); }

        String id() { return "legend_" + plan.island() + "_" + number; }

        private String mark() { return plan.island() + "/" + number + "/" + plan.version(); }
    }

    private static final Map<Legend, String> ISLANDS = new EnumMap<>(Map.of(Legend.ORROWL, "observatory", Legend.RIMEWYRM, "crown", Legend.ANVILOX, "caldera",
            Legend.PHAROLUME, "wreckwater", Legend.MYCELUNE, "moonspore", Legend.CHRONUBIS, "hourglass"));
    private static final Map<Legend, Plan> PLANS = new EnumMap<>(Legend.class);

    private record Placed(int x, int y, int z, BlockState state) {}

    private static final class Job {
        final Copy copy;
        final List<ChunkPos> chunks = new ArrayList<>();
        CompletableFuture<List<Placed>> blocks;
        int chunk, block, ticks;
        final Patience patience = new Patience();
        long worked, worst;

        Job(Copy copy) {
            this.copy = copy;
            BlockPos from = copy.at(copy.plan().from()), to = copy.at(copy.plan().to());
            for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
        }
    }

    /** Copies that are whole, as far as is known, and whose ground is being read to see: since which tick. */
    private static final Map<String, Integer> LOOKING = new java.util.HashMap<>();
    /** Copies that could not be set, until whoever waits for one has been told. */
    private static final Set<String> BROKEN = new HashSet<>();
    /** By {@link Copy#id}, oldest first. */
    private static final Map<String, Job> JOBS = new LinkedHashMap<>();

    private LegendIsland() {}

    static boolean in(Level level) {
        return level.dimension().equals(AtlasIsland.Sky.LEGENDS.dimension) || level.dimension().equals(AtlasIsland.Sky.LEGENDS_DUSK.dimension);
    }

    /** Null when this build has no island for it, or its files are wrong. */
    static Plan plan(MinecraftServer server, Legend legend) {
        return PLANS.computeIfAbsent(legend, wanted -> {
            String island = ISLANDS.get(wanted);
            var file = server.getResourceManager().getResource(AtlasIsland.id("legends/" + island + ".json"));
            if (file.isEmpty()) return null;
            try (var in = new InputStreamReader(file.get().open(), StandardCharsets.UTF_8)) {
                var o = JsonParser.parseReader(in).getAsJsonObject();
                var pieces = new ArrayList<Piece>();
                for (var piece : o.getAsJsonArray("pieces")) pieces.add(new Piece(piece.getAsJsonObject().get("file").getAsString(), at(piece.getAsJsonObject(), "offset")));
                var box = o.getAsJsonArray("box");
                return new Plan(wanted, island, o.get("name").getAsString(), o.get("sky").getAsString().equals("dusk") ? AtlasIsland.Sky.LEGENDS_DUSK : AtlasIsland.Sky.LEGENDS,
                        at(o, "arrival"), at(o, "gate"), at(o, "boss"), box.get(0).getAsJsonArray().get(1).getAsInt() - 8,
                        at(box.get(0).getAsJsonArray()), at(box.get(1).getAsJsonArray()), pieces, o.toString().hashCode());
            } catch (IOException | RuntimeException wrong) {
                LOG.error("The island of {} cannot be read", wanted, wrong);
                return null;
            }
        });
    }

    private static BlockPos at(JsonObject o, String key) { return at(o.getAsJsonArray(key)); }

    private static BlockPos at(JsonArray a) { return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()); }

    /** Whether this copy stands whole. One that does not is queued; one whose ground is still being read is neither yet. */
    static boolean ready(MinecraftServer server, Copy copy) {
        if (JOBS.containsKey(copy.id())) return false;
        if (Built.of(server).whole.contains(copy.mark())) {
            var stands = stands(server, copy);
            if (stands == null) return false;
            LOOKING.remove(copy.id());
            if (stands) return true;
        }
        JOBS.put(copy.id(), new Job(copy));
        return false;
    }

    /** Its floor is there where people and the boss will stand: a crash can save the mark and lose the ground. Null while that is still being read. */
    private static Boolean stands(MinecraftServer server, Copy copy) {
        var level = server.getLevel(copy.plan().sky().dimension);
        if (level == null) return false;
        int now = server.getTickCount();
        var since = LOOKING.get(copy.id());
        boolean ask = since == null || now - since > 600;                           // or nobody has looked for a while
        if (ask) LOOKING.put(copy.id(), now);
        boolean there = true, whole = true;
        for (var spot : List.of(copy.plan().arrival(), copy.plan().gate(), copy.plan().anchor())) {
            var at = copy.at(spot).below();
            var pos = new ChunkPos(at);
            if (ask) level.getChunkSource().addRegionTicket(HOLD, pos, 0, pos);
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) there = false;
            else if (chunk.getBlockState(at).isAir()) whole = false;
        }
        return there ? (Boolean) whole : null;
    }

    /** How far the copy has come, in percent. */
    static int progress(Copy copy) {
        var job = JOBS.get(copy.id());
        if (job == null) return LOOKING.containsKey(copy.id()) ? 0 : 100;
        int blocks = job.blocks != null && job.blocks.isDone() && !job.blocks.isCompletedExceptionally() ? 85 * job.block / Math.max(1, job.blocks.join().size()) : 0;
        return 15 * job.chunk / job.chunks.size() + blocks;
    }

    /** Whether the copy could not be set; true once. */
    static boolean broke(Copy copy) { return BROKEN.remove(copy.id()); }

    static boolean queued(Copy copy) { return JOBS.containsKey(copy.id()); }

    static void forget() {
        JOBS.clear();
        LOOKING.clear();
        BROKEN.clear();
        PLANS.clear();
    }

    static void tick(MinecraftServer server, RaiseBudget budget) {
        if (JOBS.isEmpty()) return;
        var job = JOBS.values().iterator().next();
        long before = budget.spent();
        boolean done;
        try {
            done = work(server, job, budget);
        } catch (RuntimeException failure) {
            LOG.error("The island {} could not be set", job.copy.id(), failure);
            BROKEN.add(job.copy.id());
            JOBS.remove(job.copy.id());
            return;
        }
        long took = budget.spent() - before;
        job.worked += took;
        job.worst = Math.max(job.worst, took);
        if (!done) return;
        JOBS.remove(job.copy.id());
        var built = Built.of(server);
        built.whole.removeIf(mark -> mark.startsWith(job.copy.plan().island() + "/" + job.copy.number() + "/"));
        built.whole.add(job.copy.mark());
        built.setDirty();
        LOG.info("The island {} was set: {} blocks in {} ticks, {} ms of work, at most {} ms in one tick", job.copy.id(), job.block, job.ticks, job.worked / 1_000_000, job.worst / 1_000_000);
    }

    private static boolean work(MinecraftServer server, Job job, RaiseBudget budget) {
        var plan = job.copy.plan();
        var level = server.getLevel(plan.sky().dimension);
        if (level == null) throw new IllegalStateException("The dimension " + plan.sky().dimension.location() + " is not loaded");
        if (job.blocks == null) {
            var known = server.registryAccess().lookupOrThrow(Registries.BLOCK);
            job.blocks = CompletableFuture.supplyAsync(() -> read(server, plan, known), Util.ioPool());
        }
        if (job.ticks++ % 600 == 0) for (var pos : job.chunks) level.getChunkSource().addRegionTicket(HOLD, pos, 0, pos);
        while (true) {
            boolean clearing = job.chunk < job.chunks.size();
            var kind = clearing ? RaiseBudget.Kind.LEGEND_CLEARING : RaiseBudget.Kind.LEGEND;
            if (!clearing && !job.blocks.isDone()) {
                job.patience.stuck("waiting for the island's file");
                return false;
            }
            if (!budget.allows(kind)) return false;
            long started = System.nanoTime();
            if (clearing ? !clear(server, level, job) : !set(level, job)) {
                job.patience.stuck((job.chunks.size() - job.chunk) + " chunks to clear, waiting for the disk");
                return false;
            }
            budget.did(kind, System.nanoTime() - started);
            job.patience.moved();
            if (!clearing && job.block == job.blocks.join().size()) return true;
        }
    }

    /** The next blocks of the island. */
    private static boolean set(ServerLevel level, Job job) {
        var blocks = job.blocks.join();
        var at = new BlockPos.MutableBlockPos();
        var origin = job.copy.at(BlockPos.ZERO);
        int end = Math.min(blocks.size(), job.block + SET);
        for (; job.block < end; job.block++) {
            var set = blocks.get(job.block);
            level.setBlock(at.set(origin.getX() + set.x, set.y, origin.getZ() + set.z), set.state, AtlasExpedition.QUIET);
        }
        return true;
    }

    /** The next chunk: whatever an older or half-made copy left goes, and the ground gets the island's own colours. False while it is not there yet. */
    private static boolean clear(MinecraftServer server, ServerLevel level, Job job) {
        var pos = job.chunks.get(job.chunk);
        var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        if (chunk == null) return false;
        var biome = server.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, AtlasIsland.id("legend_" + job.copy.plan().island())));
        if (biome.isPresent()) AtlasExpedition.clean(level, chunk, biome.get());
        else if (AtlasExpedition.empty(level, chunk) > 0) chunk.setUnsaved(true);
        job.chunk++;
        return true;
    }

    /** Every block of the island, liquids last, so that each finds its basin whole and stays in it. */
    private static List<Placed> read(MinecraftServer server, Plan plan, HolderLookup.RegistryLookup<Block> known) {
        HolderGetter<Block> blocks = known;
        List<Placed> solid = new ArrayList<>(), liquid = new ArrayList<>();
        for (var piece : plan.pieces()) {
            CompoundTag nbt;
            try (var in = server.getResourceManager().open(AtlasIsland.id("structure/legends/" + plan.island() + "/" + piece.file()))) {
                nbt = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            } catch (IOException missing) {
                throw new IllegalStateException("A piece of the island is missing: " + piece.file(), missing);
            }
            var states = new ArrayList<BlockState>();
            for (var state : nbt.getList("palette", Tag.TAG_COMPOUND)) states.add(NbtUtils.readBlockState(blocks, (CompoundTag) state));
            for (var entry : nbt.getList("blocks", Tag.TAG_COMPOUND)) {
                var block = (CompoundTag) entry;
                var pos = block.getList("pos", Tag.TAG_INT);
                var state = states.get(block.getInt("state"));
                if (state.isAir()) continue;
                (state.getBlock() instanceof LiquidBlock ? liquid : solid).add(new Placed(pos.getInt(0) + piece.offset().getX(), pos.getInt(1) + piece.offset().getY(),
                        pos.getInt(2) + piece.offset().getZ(), state));
            }
        }
        solid.addAll(liquid);
        return solid;
    }

    /** The copies that stand whole, by {@link Copy#mark}. */
    static final class Built extends SavedData {
        private static final Factory<Built> FACTORY = new Factory<>(Built::new, Built::load, null);
        final Set<String> whole = new HashSet<>();

        static Built of(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "ascensionlib_legend_islands"); }

        private static Built load(CompoundTag tag, HolderLookup.Provider registries) {
            var built = new Built();
            for (var mark : tag.getList("whole", Tag.TAG_STRING)) built.whole.add(mark.getAsString());
            return built;
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var list = new ListTag();
            whole.stream().sorted().forEach(mark -> list.add(StringTag.valueOf(mark)));
            tag.put("whole", list);
            return tag;
        }
    }
}
