package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.Rules;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.item.interactive.PokerodItem;
import java.util.ArrayList;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The atlas worlds and their islands. A Charter of a designed type ({@link #DESIGNED}) leads to a place of its own under its own biome: Grass
 * to an expedition of fifteen islands, laid out afresh for each Charter ({@link AtlasExpedition}, {@code tools/atlas_grass.py}); Fire and
 * Water to one island each, placed once from {@code data/ascensionlib/structure/atlas/<type>.nbt} ({@code tools/atlas_islands.py}). The other
 * types still lead to one plain test island. An expedition has the Charter's wild Pokemon, catch limit and rarity ({@link ExpeditionWilds});
 * the rest of a run (its other limits, boss and rewards) is not built. Each player has
 * their own ground for each type, a long way from the next, in void worlds with one fixed time of day each. Nothing on an island can be
 * broken or built.
 */
public final class AtlasIsland {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("ascensionlib", path); }

    /** A dimension per time of day, since a dimension's time is fixed. */
    enum Sky {
        NIGHT("atlas"), DAY("atlas_day"), DUSK("atlas_dusk");

        final ResourceKey<Level> dimension;

        Sky(String path) { dimension = ResourceKey.create(Registries.DIMENSION, id(path)); }
    }

    static final Map<String, Sky> DESIGNED = Map.of("grass", Sky.DAY, "water", Sky.DAY, "fire", Sky.DUSK);
    static final int SPACING = 1024, FLOOR = 64;
    /** Where every island structure starts, from its island's centre (tools/atlas_islands.py). */
    static final BlockPos ORIGIN = new BlockPos(-32, -24, -32);
    private static final int RADIUS = 13;
    /** Below this a player has fallen off. */
    static final int LOST = 40;

    private AtlasIsland() {}

    /**
     * One player's island: {@code type} is null for the plain one. Slots lie along x and types along z, so where a player stands says which
     * island they are on.
     */
    record Island(int slot, String type) {
        static Island of(int slot, String type) { return new Island(slot, type != null && DESIGNED.containsKey(type) ? type : null); }

        static Island at(double x, double z) {
            int row = (int) Math.round(z / SPACING);
            return of(Math.max(0, (int) Math.round(x / SPACING)), row < 1 || row > Rules.TYPES.size() ? null : Rules.TYPES.get(row - 1));
        }

        Sky sky() { return type == null ? Sky.NIGHT : DESIGNED.get(type); }

        BlockPos centre() { return new BlockPos(slot * SPACING, FLOOR, type == null ? 0 : (Rules.TYPES.indexOf(type) + 1) * SPACING); }

        /** Many islands, raised for each Charter; the centre is then the camp's. */
        boolean expedition() { return "grass".equals(type); }

        /** Where the way home stands: across the plain island from the arrival, behind the player on a designed one. */
        BlockPos ring() { return centre().offset(0, 1, type == null ? -7 : expedition() ? 12 : 19); }

        Direction ringFaces() { return type == null ? Direction.SOUTH : Direction.NORTH; }

        /** How far south of the centre a player arrives, looking north. */
        double arrivesAt() { return type == null ? 4.5 : expedition() ? 7.5 : 15.5; }

        String homeId() { return type == null ? "home" + slot : "home" + slot + "_" + type; }
    }

    static boolean isAtlas(Level level) {
        for (var sky : Sky.values())
            if (level.dimension().equals(sky.dimension)) return true;
        return false;
    }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !isAtlas(world) || player.isCreative());
        // lava, magma and drops are scenery: nothing on an island costs a player what they carry
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer && isAtlas(entity.level())
                && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FALL))));
        // a bucket takes and pours water and lava without using it on a block; a Poke Rod would fish up Pokemon no Charter counts; and a ball
        // thrown with no catch left would only be wasted
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (!isAtlas(world)) return InteractionResultHolder.pass(stack);
            var refusal = stack.getItem() instanceof PokeBallItem && player instanceof ServerPlayer thrower ? ExpeditionWilds.refusal(thrower) : null;
            boolean barred = !player.isCreative() && (stack.getItem() instanceof BucketItem || stack.getItem() instanceof PokerodItem);
            if (refusal == null && !barred) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.containerMenu.sendAllDataToRemote();
                if (refusal != null) serverPlayer.displayClientMessage(refusal, true);
            }
            return InteractionResultHolder.fail(stack);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!isAtlas(world) || player.isCreative()) return InteractionResult.PASS;
            var item = player.getItemInHand(hand).getItem();
            boolean changesBlocks = item instanceof BlockItem || item instanceof BucketItem || item instanceof DiggerItem
                    || item instanceof BoneMealItem || item instanceof FlintAndSteelItem || item instanceof FireChargeItem;
            if (!changesBlocks) return InteractionResult.PASS;
            if (player instanceof ServerPlayer serverPlayer) serverPlayer.containerMenu.sendAllDataToRemote();
            return InteractionResult.FAIL;
        });
    }

    /** An operator's look at a type's island, without a Charter; its way home leads back to where they stood. */
    public static boolean visit(ServerPlayer player, String type) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return false;
        if (isAtlas(player.level())) home(player);                    // the ground may be about to be rebuilt under them
        var mine = store.atlasIsland(player.getUUID(), player.level().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(), player.getYRot());
        var island = Island.of(mine.slot(), type);
        if (!island.expedition()) return arrive(player, island);
        AtlasExpedition.prepare(island, player.getRandom().nextLong(), player.getUUID());
        player.displayClientMessage(Component.literal("The islands are forming. You will be taken there."), true);
        return true;
    }

    /** Takes {@code player} to their island for this type, building it the first time. */
    static boolean arrive(ServerPlayer player, int slot, String type) { return arrive(player, Island.of(slot, type)); }

    private static boolean arrive(ServerPlayer player, Island island) {
        ServerLevel level = player.getServer().getLevel(island.sky().dimension);
        if (level == null) return false;
        var centre = island.centre();
        if (island.type() == null) build(level, centre, island.slot());
        else if (!island.expedition() && !place(level, island)) return false;      // an expedition is raised beforehand
        var ring = island.ring();
        AtlasDisplays.remove(level, ring, island.homeId());
        AtlasDisplays.portal(level, ring, island.ringFaces(), AtlasDisplays.HOME,
                Component.literal("Way home").withColor(AtlasDisplays.HOME.rgb()), island.homeId());
        player.teleportTo(level, centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + island.arrivesAt(), Set.of(), 180f, 0f);
        player.fallDistance = 0;
        return true;
    }

    /** Places a designed island and its biome, once: a marker under it, out of anyone's reach, says it is there. */
    private static boolean place(ServerLevel level, Island island) {
        var centre = island.centre();
        var marker = centre.below(30);
        if (level.getBlockState(marker).is(Blocks.STRUCTURE_VOID)) return true;
        var template = level.getStructureManager().get(id("atlas/" + island.type()));
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, id("atlas_" + island.type())));
        if (template.isEmpty() || biome.isEmpty()) {
            LOG.error("The {} island's structure or biome is missing from the jar", island.type());
            return false;
        }
        paint(level, centre, biome.get());
        var origin = centre.offset(ORIGIN);
        template.get().placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_CLIENTS);
        level.setBlock(marker, Blocks.STRUCTURE_VOID.defaultBlockState(), Block.UPDATE_CLIENTS);
        return true;
    }

    /** Gives every chunk an island touches its biome, for its grass, water, sky and drifting particles. */
    private static void paint(ServerLevel level, BlockPos centre, Holder<Biome> biome) {
        var chunks = new ArrayList<ChunkAccess>();
        for (int x = (centre.getX() + ORIGIN.getX() - 16) >> 4; x <= (centre.getX() - ORIGIN.getX() + 16) >> 4; x++)
            for (int z = (centre.getZ() + ORIGIN.getZ() - 16) >> 4; z <= (centre.getZ() - ORIGIN.getZ() + 16) >> 4; z++) {
                var chunk = level.getChunk(x, z, ChunkStatus.FULL, true);
                chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> biome, level.getChunkSource().randomState().sampler());
                chunk.setUnsaved(true);
                chunks.add(chunk);
            }
        level.getChunkSource().chunkMap.resendBiomesForChunks(chunks);
    }

    /** Each tick, for one player in an atlas world: the ring takes them home, and the void gives them back their island. */
    static void tick(ServerPlayer player) {
        var island = Island.at(player.getX(), player.getZ());
        var ring = island.ring();
        boolean here = island.sky().dimension.equals(player.level().dimension());          // an admin may wander a world's empty rows
        boolean inRing = here && Math.abs(player.getX() - (ring.getX() + 0.5)) < 0.5 && Math.abs(player.getZ() - (ring.getZ() + 0.5)) < 0.35
                && player.getY() >= ring.getY() - 0.1 && player.getY() < ring.getY() + 1;
        if (inRing) { home(player); return; }
        if (here && player.tickCount % 10 == 0) AtlasDisplays.animate((ServerLevel) player.level(), ring, island.homeId(), 10);
        if (player.getY() < LOST && !player.isCreative()) {                           // an admin may fly under an island
            var mine = AscensionApi.store().flatMap(store -> store.atlasIsland(player.getUUID()));
            if (here && mine.isPresent() && arrive(player, new Island(mine.get().slot(), island.type()))) return;
            home(player);
        }
    }

    /** Back to where the player stepped through, or to the world's spawn when that world is gone. */
    static void home(ServerPlayer player) {
        var server = player.getServer();
        ExpeditionWilds.end(server, player.getUUID());
        var island = AscensionApi.store().flatMap(store -> store.atlasIsland(player.getUUID()));
        player.fallDistance = 0;
        if (island.isPresent()) {
            var where = island.get();
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(where.returnDim())));
            if (level != null) {
                player.teleportTo(level, where.returnX(), where.returnY(), where.returnZ(), Set.of(), where.returnYaw(), 0f);
                return;
            }
        }
        spawn(server, player);
    }

    private static void spawn(MinecraftServer server, ServerPlayer player) {
        var overworld = server.overworld();
        var at = overworld.getSharedSpawnPos();
        player.teleportTo(overworld, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), overworld.getSharedSpawnAngle(), 0f);
    }

    /** A round floating island, shaped by its slot so it is the same every time it is checked. */
    private static void build(ServerLevel level, BlockPos centre, int slot) {
        if (level.getBlockState(centre.below()).is(Blocks.DIRT)) return;          // the path covers the top, not what is under it
        var random = new Random(slot * 31L + 7);
        for (int dx = -RADIUS; dx <= RADIUS; dx++)
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                double distance = Math.sqrt(dx * dx + dz * dz) + random.nextDouble() * 1.2;
                if (distance > RADIUS) continue;
                level.setBlock(centre.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                int depth = 2 + (int) ((RADIUS - distance) * 0.7) + random.nextInt(2);
                for (int dy = 1; dy <= depth; dy++)
                    level.setBlock(centre.offset(dx, -dy, dz), (dy <= 2 ? Blocks.DIRT : random.nextInt(5) == 0 ? Blocks.ANDESITE : Blocks.STONE)
                            .defaultBlockState(), 2);
                if (distance > 4 && distance < RADIUS - 2 && Math.abs(dx) > 1 && random.nextInt(9) == 0)
                    level.setBlock(centre.offset(dx, 1, dz), (random.nextBoolean() ? Blocks.OXEYE_DAISY : random.nextBoolean()
                            ? Blocks.CORNFLOWER : Blocks.SHORT_GRASS).defaultBlockState(), 2);
            }
        // one tree and two lamps, so there is something to see and somewhere lit to arrive
        var trunk = centre.offset(7, 1, 2);
        for (int y = 3; y <= 5; y++)
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++)
                    if (Math.abs(x) + Math.abs(z) + Math.max(0, y - 3) < 4)
                        level.setBlock(trunk.offset(x, y, z), Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), 2);
        for (int y = 0; y <= 3; y++) level.setBlock(trunk.above(y), Blocks.CHERRY_LOG.defaultBlockState(), 2);
        for (int x : new int[] {-3, 3}) {
            var post = centre.offset(x, 1, 3);
            level.setBlock(post, Blocks.DARK_OAK_FENCE.defaultBlockState(), 2);
            level.setBlock(post.above(), Blocks.LANTERN.defaultBlockState(), 2);
        }
        for (int dz = -6; dz <= 4; dz++) level.setBlock(centre.offset(0, 0, dz), Blocks.DIRT_PATH.defaultBlockState(), 2);
    }
}
