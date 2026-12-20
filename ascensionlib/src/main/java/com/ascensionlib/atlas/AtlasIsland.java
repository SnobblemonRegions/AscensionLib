package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/**
 * The atlas world and its islands. For now every island is the same plain test island with a ring that leads home; the run a Charter describes
 * (its wild Pokemon, limits and rewards) is not built. Each player has one island, a long way from the next, in a void world of its own
 * ({@code data/ascensionlib/dimension/atlas.json}). Nothing on an island can be broken or built.
 */
public final class AtlasIsland {
    public static final ResourceKey<Level> DIMENSION =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("ascensionlib", "atlas"));
    static final int SPACING = 1024, FLOOR = 64;
    private static final int RADIUS = 13;
    /** Below this a player has fallen off. */
    private static final int LOST = 40;

    private AtlasIsland() {}

    static BlockPos centre(int slot) { return new BlockPos(slot * SPACING, FLOOR, 0); }

    /** Where the way home stands, on an island's north side. */
    static BlockPos ring(BlockPos centre) { return centre.offset(0, 1, -7); }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                !world.dimension().equals(DIMENSION) || player.isCreative());
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!world.dimension().equals(DIMENSION) || player.isCreative()) return InteractionResult.PASS;
            var item = player.getItemInHand(hand).getItem();
            boolean changesBlocks = item instanceof BlockItem || item instanceof BucketItem || item instanceof DiggerItem
                    || item instanceof BoneMealItem || item instanceof FlintAndSteelItem || item instanceof FireChargeItem;
            if (!changesBlocks) return InteractionResult.PASS;
            if (player instanceof ServerPlayer serverPlayer) serverPlayer.containerMenu.sendAllDataToRemote();
            return InteractionResult.FAIL;
        });
    }

    /** Takes {@code player} to their island, building it the first time. */
    static boolean arrive(ServerPlayer player, int slot) {
        ServerLevel level = player.getServer().getLevel(DIMENSION);
        if (level == null) return false;
        var centre = centre(slot);
        build(level, centre, slot);
        var ring = ring(centre);
        AtlasDisplays.remove(level, ring, homeId(slot));
        AtlasDisplays.portal(level, ring, Direction.SOUTH, AtlasDisplays.HOME,
                Component.literal("Way home").withColor(AtlasDisplays.HOME.rgb()), homeId(slot));
        player.teleportTo(level, centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 4.5, Set.of(), 180f, 0f);
        player.fallDistance = 0;
        return true;
    }

    static String homeId(int slot) { return "home" + slot; }

    /** Each tick, for one player in the atlas world: the ring takes them home, and the void gives them back their island. */
    static void tick(ServerPlayer player) {
        int slot = Math.max(0, Math.round((float) player.getX() / SPACING));
        var ring = ring(centre(slot));
        boolean inRing = Math.abs(player.getX() - (ring.getX() + 0.5)) < 0.5 && Math.abs(player.getZ() - (ring.getZ() + 0.5)) < 0.35
                && player.getY() >= ring.getY() - 0.1 && player.getY() < ring.getY() + 1;
        if (inRing) { home(player); return; }
        if (player.tickCount % 10 == 0) AtlasDisplays.animate((ServerLevel) player.level(), ring, homeId(slot), 10);
        if (player.getY() < LOST && !player.isCreative()) {                           // an admin may fly under an island
            var mine = AscensionApi.store().flatMap(store -> store.atlasIsland(player.getUUID()));
            if (mine.isPresent() && arrive(player, mine.get().slot())) return;
            home(player);
        }
    }

    /** Back to where the player stepped through, or to the world's spawn when that world is gone. */
    static void home(ServerPlayer player) {
        var server = player.getServer();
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
