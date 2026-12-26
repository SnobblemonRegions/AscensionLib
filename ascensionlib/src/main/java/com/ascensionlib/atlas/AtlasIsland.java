package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.Rules;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.RidePokemonEvent;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.item.interactive.PokerodItem;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ChorusFruitItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/**
 * The atlas worlds and the ground in them. Every type's Charter leads to an expedition under the type's own biome and sky ({@link #DESIGNED}),
 * laid out for that Charter by {@link AtlasDirector}, raised by {@link AtlasExpedition} and played by {@link ExpeditionRun}. Each player has their
 * own ground for each type, a long way from the next, in void worlds with one fixed time of day each. Nothing on an island can be broken or built.
 */
public final class AtlasIsland {

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("ascensionlib", path); }

    /** A dimension per time of day, since a dimension's time is fixed. */
    enum Sky {
        NIGHT("atlas"), DAY("atlas_day"), DUSK("atlas_dusk"),
        /** The islands of the six legendaries ({@link LegendIsland}). */
        LEGENDS("legends"), LEGENDS_DUSK("legends_dusk");

        final ResourceKey<Level> dimension;

        Sky(String path) { dimension = ResourceKey.create(Registries.DIMENSION, id(path)); }
    }

    static final Map<String, Sky> DESIGNED = Map.ofEntries(
            Map.entry("grass", Sky.DAY),
            Map.entry("water", Sky.DAY),
            Map.entry("fire", Sky.DUSK),
            Map.entry("electric", Sky.NIGHT),
            Map.entry("ice", Sky.DAY),
            Map.entry("ghost", Sky.DUSK),
            Map.entry("dragon", Sky.NIGHT),
            Map.entry("fairy", Sky.DAY),
            Map.entry("rock", Sky.DAY),
            Map.entry("poison", Sky.DUSK),
            Map.entry("steel", Sky.NIGHT),
            Map.entry("normal", Sky.DAY),
            Map.entry("fighting", Sky.DUSK),
            Map.entry("ground", Sky.DAY),
            Map.entry("flying", Sky.DAY),
            Map.entry("psychic", Sky.NIGHT),
            Map.entry("dark", Sky.NIGHT),
            Map.entry("bug", Sky.DUSK));
    static final int SPACING = 1024, FLOOR = 64;
    private static final int RADIUS = 13;
    /** Below this a player has fallen off. */
    static final int LOST = 10;

    /** What does nothing in the hand here: it would take from the ground, fish up Pokemon no Charter counts, or carry its holder over a gate. */
    private static final List<Class<? extends Item>> BARRED = List.of(BucketItem.class, PokerodItem.class, EnderpearlItem.class, ChorusFruitItem.class,
            TridentItem.class, WindChargeItem.class);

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

        /** Many islands, raised for each Charter; the centre is then the camp's. Every designed type has one. */
        boolean expedition() { return type != null; }

        /** Where the way home stands: across the plain island from the arrival, behind the player on a designed one. */
        BlockPos ring() { return centre().offset(0, 1, type == null ? -7 : expedition() ? 12 : 19); }

        Direction ringFaces() { return type == null ? Direction.SOUTH : Direction.NORTH; }

        /** How far south of the centre a player arrives, looking north. */
        double arrivesAt() { return type == null ? 4.5 : expedition() ? 7.5 : 15.5; }

        String homeId() { return type == null ? "home" + slot : "home" + slot + "_" + type; }
    }

    static boolean isAtlas(Level level) { return WORLDS.contains(level.dimension()); }

    private static final Set<ResourceKey<Level>> WORLDS = java.util.Arrays.stream(Sky.values()).map(sky -> sky.dimension).collect(java.util.stream.Collectors.toUnmodifiableSet());

    /**
     * How far from a player, in chunks, the expeditions' worlds move. A Pokemon is shown to a player up to 80 blocks off, so one beyond this stands
     * still unseen. The ground itself is shown as far as anywhere else.
     */
    private static final int MOVES = 6;

    /** Nothing but a run's own Pokemon lives in these worlds, and nothing in them grows, so the game need not look for either. */
    static void calm(MinecraftServer server) {
        for (var sky : Sky.values()) {
            var level = server.getLevel(sky.dimension);
            if (level == null) continue;
            level.getChunkSource().setSpawnSettings(false, false);
            if (sky != Sky.LEGENDS && sky != Sky.LEGENDS_DUSK)
                level.getChunkSource().setSimulationDistance(Math.min(MOVES, server.getPlayerList().getSimulationDistance()));
        }
    }

    /** Whether grass, leaves, ice and the like change by themselves in this world. For the mixin. */
    public static boolean grows(Level level) { return !isAtlas(level); }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !isAtlas(world) || player.isCreative());
        // lava, magma and drops are scenery: nothing on an island costs a player what they carry
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer && isAtlas(entity.level())
                && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FALL))));
        // a run's wild Pokemon are caught or beaten in battle, never worn down by a sword or the scenery: the contract would wait for one that is gone
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !isAtlas(entity.level()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || entity.getTags().stream().noneMatch(tag -> tag.startsWith(ExpeditionRun.TAG)));
        // and nobody dies there: they are set down again as after a fall. An operator's /kill still kills
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer player) || !isAtlas(player.level()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
            player.setHealth(player.getMaxHealth());
            player.getServer().execute(() -> { if (isAtlas(player.level())) setBack(player, "You were knocked down."); });
            return false;
        });
        // the ways across are the maps' own: nobody flies over a gate on wings or on a Pokemon's back
        EntityElytraEvents.ALLOW.register(entity -> !isAtlas(entity.level()) || entity instanceof Player player && player.isCreative());
        CobblemonEvents.RIDE_EVENT_PRE.subscribe((Consumer<RidePokemonEvent.Pre>) event -> {
            if (!isAtlas(event.getPlayer().level()) || event.getPlayer().isCreative()) return;
            event.cancel();
            event.getPlayer().displayClientMessage(Component.literal("Pokemon will not be ridden here. The way is on foot."), true);
        });
        // a bucket takes and pours water and lava without using it on a block; a Poke Rod would fish up Pokemon no Charter counts; and a ball
        // thrown with no catch left would only be wasted
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (!isAtlas(world)) return InteractionResultHolder.pass(stack);
            var refusal = stack.getItem() instanceof PokeBallItem && player instanceof ServerPlayer thrower ? ExpeditionWilds.refusal(thrower) : null;
            boolean barred = !player.isCreative() && BARRED.stream().anyMatch(kind -> kind.isInstance(stack.getItem()));
            if (refusal == null && !barred) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.containerMenu.sendAllDataToRemote();
                if (refusal != null) serverPlayer.displayClientMessage(refusal, true);
            }
            return InteractionResultHolder.fail(stack);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!isAtlas(world) || player.isCreative()) return InteractionResult.PASS;
            // a campfire, furnace or any other block that keeps what is put in it would keep a traveller's things when the ground is cleared
            if (world.getBlockEntity(hit.getBlockPos()) instanceof net.minecraft.world.Clearable) {
                if (player instanceof ServerPlayer serverPlayer) serverPlayer.containerMenu.sendAllDataToRemote();
                return InteractionResult.FAIL;
            }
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
        long seed = player.getRandom().nextLong();
        return visit(player, type, DESIGNED.containsKey(type) ? AtlasDirector.plan(seed, type) : null);
    }

    static boolean visit(ServerPlayer player, String type, AtlasDirector.Plan plan) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return false;
        if (isAtlas(player.level())) home(player);                    // the ground may be about to be rebuilt under them
        var mine = store.atlasIsland(player.getUUID(), player.level().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(), player.getYRot());
        var island = Island.of(mine.slot(), type);
        if (!island.expedition()) return arrive(player, island);
        AtlasExpedition.prepare(island, plan, player.getUUID());
        player.displayClientMessage(Component.literal("The islands are forming. You will be taken there."), true);
        return true;
    }

    /** Takes {@code player} to their island for this type, building it the first time. */
    static boolean arrive(ServerPlayer player, int slot, String type) { return arrive(player, Island.of(slot, type)); }

    private static boolean arrive(ServerPlayer player, Island island) {
        ServerLevel level = player.getServer().getLevel(island.sky().dimension);
        if (level == null) return false;
        var centre = island.centre();
        if (island.type() == null) build(level, centre, island.slot());              // an expedition is raised beforehand
        var ring = island.ring();
        AtlasDisplays.remove(level, ring, island.homeId());
        AtlasDisplays.portal(level, ring, island.ringFaces(), AtlasDisplays.HOME,
                Component.literal("Way home").withColor(AtlasDisplays.HOME.rgb()), island.homeId());
        player.teleportTo(level, centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + island.arrivesAt(), Set.of(), 180f, 0f);
        player.fallDistance = 0;
        return true;
    }

    /** Each tick, for one player in an atlas world: the ring takes them home, and the void gives them back their island. */
    static void tick(ServerPlayer player) {
        if (LegendIsland.in(player.level())) { LegendRuns.tick(player); return; }
        var island = Island.at(player.getX(), player.getZ());
        var ring = island.ring();
        boolean here = island.sky().dimension.equals(player.level().dimension());          // an admin may wander a world's empty rows
        boolean inRing = here && Math.abs(player.getX() - (ring.getX() + 0.5)) < 0.5 && Math.abs(player.getZ() - (ring.getZ() + 0.5)) < 0.35
                && player.getY() >= ring.getY() - 0.1 && player.getY() < ring.getY() + 1;
        if (inRing) {
            var run = ExpeditionWilds.of(player.getUUID());
            if (run == null || !run.where.equals(island) || run.goingHome(player)) home(player);
            return;
        }
        if (here && player.tickCount % 10 == 0) AtlasDisplays.animate((ServerLevel) player.level(), ring, island.homeId(), 10);
        if (player.getY() < LOST && !player.isCreative()) {                           // an admin may fly under an island
            setBack(player, "You fell.");
        }
    }

    /** On an expedition, back to the isle last stood on when there is a way off it; else to where the island is entered, and else home. */
    private static void setBack(ServerPlayer player, String why) {
        com.ascensionlib.web.SeasonLink.post(player, "island.fell");
        if (LegendIsland.in(player.level())) { LegendRuns.setBack(player, why); return; }
        var island = Island.at(player.getX(), player.getZ());
        boolean here = island.sky().dimension.equals(player.level().dimension());
        var run = ExpeditionWilds.of(player.getUUID());
        if (here && run != null && run.where.equals(island) && run.setBack(player, why)) return;
        var mine = AscensionApi.store().flatMap(store -> store.atlasIsland(player.getUUID()));
        if (here && mine.isPresent() && arrive(player, new Island(mine.get().slot(), island.type()))) {
            player.displayClientMessage(Component.literal(why + " Back to the camp.").withStyle(net.minecraft.ChatFormatting.GOLD), true);
            return;
        }
        home(player);
    }

    /** Someone who joins on an expedition that is no longer running (the server stopped meanwhile) is taken home rather than left among empty isles. */
    static void cutOff(ServerPlayer player) {
        boolean back = AtlasPortals.givenBack(player.getUUID());                       // asked first: it is told once, wherever they are
        if (back) player.sendSystemMessage(Component.literal("The server restarted, so your expedition ended. Your Charter is back.").withStyle(net.minecraft.ChatFormatting.YELLOW));
        if (LegendIsland.in(player.level()) && !player.isCreative() && !player.isSpectator()) { home(player); return; }
        if (!isAtlas(player.level()) || player.isCreative() || player.isSpectator() || ExpeditionWilds.of(player.getUUID()) != null
                || !Island.at(player.getX(), player.getZ()).expedition()) return;
        home(player);
        if (!back) player.sendSystemMessage(Component.literal("Your expedition ended while you were away.").withStyle(net.minecraft.ChatFormatting.YELLOW));
    }

    /** Back to where the player stepped through, or to the world's spawn when that world is gone. */
    static void home(ServerPlayer player) {
        var server = player.getServer();
        ExpeditionWilds.end(server, player.getUUID());
        LegendRuns.end(player.getUUID());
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
