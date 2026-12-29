package com.ascensionlib.worldgen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * The land under an expedition that stands in the open in the overworld (docs/EXPEDITIONS-DESIGN.md). The game would put such a place anywhere in its biome: across a
 * river, half in a hillside, on top of a village. Here it is asked for level, dry land first and set at that land's own height; the game's terrain adaptation smooths what
 * is left, {@link #underpin} fills what is still hollow below, and {@link #overgrows} keeps the trees of the chunks around it out.
 *
 * <p>The bottom layer of such a place's templates is its ground.
 */
public final class OpenGround {
    private OpenGround() {}

    private static final String NAMESPACE = "ascensionlib";
    /** The places this is for, by structure name, and what each stands on. */
    private static final Map<String, On> PLACES = Map.of("midnight_carnival", On.LAND, "tidelight", On.SEA_BED, "sleeping_colossus", On.LAND);

    /** Level land, whose height the place takes; or the bed of a deep sea, where the place's height is set by the water's surface and the bed has to fit. */
    private enum On { LAND, SEA_BED }

    /** How far below the sea's level the lowest layer of a place on the sea bed is, which is its bed: 24 blocks under the topmost water (tools/expeditions/tidelight.py, SEA). */
    public static final int DEPTH = 25;
    /** How far the real bed may lie above or below that; a few points may be further off, but not by more than {@code FAR}. */
    private static final int SHOAL = 10, FAR = 14;
    /** The land is measured every {@code STEP} blocks across a place of seven tiles: {@code ACROSS} points each way. */
    private static final int STEP = 16, ACROSS = 8;
    /** A place may move this many chunks from where the game wanted it to find level land. More, and its far edge is out of the eight chunks the game looks for it in. */
    public static final int STRAY = 3;
    /** How far those points may be from the middle height: what the game's smoothing hides. A few may be further off or in the water, and are cut away or filled. */
    private static final int UNEVEN = 8, STEEP = 13, ODD = 6;
    /** How deep a hollow under the ground is filled. */
    private static final int FILL = 24, EARTH = 3;
    /** How many chunks these keep from ours: what they reach, and what we do. The laboratories lie deep below, so only their way in counts. */
    private static final Map<ResourceKey<net.minecraft.world.level.levelgen.structure.StructureSet>, Integer> NEIGHBOURS = Map.of(
            set("minecraft", "villages"), 9, set("minecraft", "pillager_outposts"), 6, set("minecraft", "ocean_monuments"), 8, set("minecraft", "shipwrecks"), 6,
            set(NAMESPACE, "laboratory"), 7, set(NAMESPACE, "laboratory_guarded"), 7, set(NAMESPACE, "laboratory_complex"), 7);

    private static ResourceKey<net.minecraft.world.level.levelgen.structure.StructureSet> set(String namespace, String path) {
        return ResourceKey.create(Registries.STRUCTURE_SET, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    /** Whether the structure that grows from this pool is one of them. */
    public static boolean standsOn(Holder<StructureTemplatePool> startPool) {
        return startPool.unwrapKey().map(ResourceKey::location).filter(id -> id.getNamespace().equals(NAMESPACE) && PLACES.containsKey(id.getPath().split("/")[0])).isPresent();
    }

    private static boolean standsOn(ResourceLocation structure) {
        return structure != null && structure.getNamespace().equals(NAMESPACE) && PLACES.containsKey(structure.getPath());
    }

    private static boolean standsOnLand(ResourceLocation structure) { return standsOn(structure) && PLACES.get(structure.getPath()) == On.LAND; }

    /** What is wrong with a spot. */
    public enum Fault { BIOME, CROWDED, WATER, UNEVEN }

    /** Where the place that grows from this pool stands if the game wants it in this chunk: on the nearest level ground of its kind. Empty if there is none, and then it is not built. */
    public static Optional<BlockPos> spot(Structure.GenerationContext context, Holder<StructureTemplatePool> startPool) {
        return new Search(context, startPool.unwrapKey().orElseThrow().location().getPath().split("/")[0]).nearest();
    }

    /** One look round for level land. The spots share their measured points, so looking at all of them costs four times as much as looking at one. */
    public static final class Search {
        private static final List<int[]> SPOTS = IntStream.range(0, (2 * STRAY + 1) * (2 * STRAY + 1)).mapToObj(i -> new int[] {i % (2 * STRAY + 1) - STRAY, i / (2 * STRAY + 1) - STRAY})
                .sorted(Comparator.comparingInt(at -> at[0] * at[0] + at[1] * at[1])).toList();
        private static final int WIDE = ACROSS + 2 * STRAY, UNKNOWN = Integer.MIN_VALUE, WET = Integer.MIN_VALUE + 1;
        private final Structure.GenerationContext context;
        private final On on;
        private final int[] tops = new int[WIDE * WIDE];
        /** What was wrong with the spots looked at so far, the one the game wanted first. */
        public final List<Fault> faults = new ArrayList<>();
        /** The middle height of the ground at each spot whose ground was measured to the end. */
        public final List<Integer> middles = new ArrayList<>();

        public Search(Structure.GenerationContext context, String place) {
            this.context = context;
            this.on = PLACES.getOrDefault(place, On.LAND);
            Arrays.fill(tops, UNKNOWN);
        }

        public Optional<BlockPos> nearest() {
            for (var spot : SPOTS) {
                var ground = level(spot[0], spot[1]);
                if (ground.isPresent()) return Optional.of(new BlockPos(context.chunkPos().getMinBlockX() + spot[0] * STEP, ground.getAsInt() + 1, context.chunkPos().getMinBlockZ() + spot[1] * STEP));
            }
            return Optional.empty();
        }

        private OptionalInt level(int dx, int dz) {
            var chunk = new ChunkPos(context.chunkPos().x + dx, context.chunkPos().z + dz);
            int x = chunk.getMinBlockX(), z = chunk.getMinBlockZ();
            // the game asks this again afterwards, but it is far cheaper than measuring the land
            var biome = context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(context.chunkGenerator().getSeaLevel() + 8), QuartPos.fromBlock(z), context.randomState().sampler());
            if (!context.validBiome().test(biome)) return refuse(Fault.BIOME);
            if (crowded(context, chunk)) return refuse(Fault.CROWDED);
            if (on == On.SEA_BED) return bed(dx, dz);
            var here = new int[ACROSS * ACROSS];
            int wet = 0, lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
            for (int i = 0; i < here.length; i++) {
                here[i] = top(i % ACROSS + STRAY + dx, i / ACROSS + STRAY + dz);
                if (here[i] == WET) {
                    if (++wet > ODD) return refuse(Fault.WATER);
                    here[i] = context.chunkGenerator().getSeaLevel() - 1;
                }
                lowest = Math.min(lowest, here[i]);
                highest = Math.max(highest, here[i]);
                if (highest - lowest > 2 * STEEP) return refuse(Fault.UNEVEN);
            }
            var ground = ground(here);
            return ground.isEmpty() ? refuse(Fault.UNEVEN) : ground;
        }

        /** The height a place on the sea bed always has, if the bed here is nowhere much too high or too low for it. */
        private OptionalInt bed(int dx, int dz) {
            int lowest = context.chunkGenerator().getSeaLevel() - DEPTH, odd = 0;
            var here = new int[ACROSS * ACROSS];
            for (int i = 0; i < here.length; i++) here[i] = top(i % ACROSS + STRAY + dx, i / ACROSS + STRAY + dz);
            var sorted = here.clone();
            Arrays.sort(sorted);
            middles.add(sorted[sorted.length / 2]);
            for (int top : here) {
                int off = Math.abs(top - lowest);
                if (off > FAR || off > SHOAL && ++odd > ODD) return refuse(top >= context.chunkGenerator().getSeaLevel() - 1 ? Fault.WATER : Fault.UNEVEN);
            }
            return OptionalInt.of(lowest);
        }

        private OptionalInt refuse(Fault fault) {
            faults.add(fault);
            return OptionalInt.empty();
        }

        private int top(int i, int j) {
            int at = j * WIDE + i;
            if (tops[at] == UNKNOWN) {
                int x = context.chunkPos().getMinBlockX() + (i - STRAY - ACROSS / 2) * STEP + STEP / 2, z = context.chunkPos().getMinBlockZ() + (j - STRAY - ACROSS / 2) * STEP + STEP / 2;
                int top = height(x, z, on == On.SEA_BED ? Heightmap.Types.OCEAN_FLOOR_WG : Heightmap.Types.WORLD_SURFACE_WG);
                tops[at] = on == On.SEA_BED ? top : top < context.chunkGenerator().getSeaLevel() && height(x, z, Heightmap.Types.OCEAN_FLOOR_WG) != top ? WET : top;
            }
            return tops[at];
        }

        private int height(int x, int z, Heightmap.Types what) { return context.chunkGenerator().getFirstOccupiedHeight(x, z, what, context.heightAccessor(), context.randomState()); }
    }

    /** The middle one of these heights, or empty if any is much too far from it, or more than a few are too far. */
    public static OptionalInt ground(int... tops) {
        var sorted = tops.clone();
        Arrays.sort(sorted);
        int ground = sorted[sorted.length / 2];
        boolean steep = sorted[sorted.length - 1] - ground > STEEP || ground - sorted[0] > STEEP;
        return steep || Arrays.stream(sorted).filter(top -> Math.abs(top - ground) > UNEVEN).count() > ODD ? OptionalInt.empty() : OptionalInt.of(ground);
    }

    /** Whether a village, an outpost or a laboratory stands too near: it is asked where each would be, and whether that is a biome for it. */
    private static boolean crowded(Structure.GenerationContext context, ChunkPos chunk) {
        var sets = context.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        for (var entry : NEIGHBOURS.entrySet()) {
            var set = sets.get(entry.getKey());
            if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) continue;
            int near = entry.getValue(), spacing = placement.spacing();
            for (int gx = Math.floorDiv(chunk.x - near, spacing); gx <= Math.floorDiv(chunk.x + near, spacing); gx++) {
                for (int gz = Math.floorDiv(chunk.z - near, spacing); gz <= Math.floorDiv(chunk.z + near, spacing); gz++) {
                    var other = placement.getPotentialStructureChunk(context.seed(), gx * spacing, gz * spacing);
                    if (other.getChessboardDistance(chunk) > near || !placement.applyAdditionalChunkRestrictions(other.x, other.z, context.seed())) continue;
                    var biome = context.biomeSource().getNoiseBiome(QuartPos.fromBlock(other.getMiddleBlockX()), QuartPos.fromBlock(context.chunkGenerator().getSeaLevel() + 8), QuartPos.fromBlock(other.getMiddleBlockZ()),
                            context.randomState().sampler());
                    if (set.structures().stream().anyMatch(one -> one.structure().value().biomes().contains(biome))) return true;
                }
            }
        }
        return false;
    }

    /** Fills the hollows below the ground of a place that has just been put into this chunk: a ravine's mouth, or a slope the game's smoothing did not reach. */
    public static void underpin(WorldGenLevel level, Structure structure, BoundingBox chunk, PiecesContainer pieces) {
        if (pieces.isEmpty() || !standsOn(level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure))) return;
        var box = pieces.calculateBoundingBox();
        var at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(box.minX(), chunk.minX()); x <= Math.min(box.maxX(), chunk.maxX()); x++) {
            for (int z = Math.max(box.minZ(), chunk.minZ()); z <= Math.min(box.maxZ(), chunk.maxZ()); z++) {
                if (hollow(level.getBlockState(at.set(x, box.minY(), z)))) continue;
                for (int down = 1; down <= FILL && box.minY() - down > level.getMinBuildHeight(); down++) {
                    if (!hollow(level.getBlockState(at.set(x, box.minY() - down, z)))) break;
                    level.setBlock(at, (down <= EARTH ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
                }
            }
        }
    }

    private static boolean hollow(BlockState state) { return !state.blocksMotion(); }

    /** How far from such a place's edge a tree has to stand, and how far inside its edge grass and flowers may still grow. */
    private static final int TREES = 7, GRASS = -6;

    /**
     * Whether this feature would grow into one of these places: a tree or a boulder on its ground or just beside it, or a patch of plants well inside. Only while land is
     * made: what players plant there later grows. The chunk being decorated is the one that is asked: features start in it, the structure's references reach twelve blocks
     * further than its pieces, and only from there are the chunks its references name sure to be at hand (the game stops the server for asking about others).
     */
    public static boolean overgrows(FeatureConfiguration config, WorldGenLevel level, BlockPos origin) {
        if (!(level instanceof WorldGenRegion region)) return false;
        var here = level.getChunk(region.getCenter().x, region.getCenter().z, ChunkStatus.STRUCTURE_REFERENCES);
        if (here.getAllReferences().isEmpty()) return false;
        var names = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : here.getAllReferences().entrySet()) {
            if (entry.getValue().isEmpty() || !standsOnLand(names.getKey(entry.getKey()))) continue;
            int margin = config instanceof RandomPatchConfiguration || config instanceof SimpleBlockConfiguration ? GRASS : TREES;
            for (long key : entry.getValue()) {
                var start = level.getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(entry.getKey());
                if (start == null || !start.isValid()) continue;
                var box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(piece -> piece.getBoundingBox())::iterator).orElseThrow();
                if (origin.getY() >= box.minY() - 2 && origin.getX() >= box.minX() - margin && origin.getX() <= box.maxX() + margin
                        && origin.getZ() >= box.minZ() - margin && origin.getZ() <= box.maxZ() + margin) return true;
            }
        }
        return false;
    }
}
