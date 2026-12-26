package com.ascensionlib.arena;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.v1.Tunables;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;

/**
 * The Arena is a world of its own on the same server: a void with one stadium island everybody shares, and a pitch far away from it for every fight that is on.
 * Nothing can be broken, built, hurt or caught in it, and leaving puts a player back exactly where they came from.
 */
final class ArenaWorld {
    static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("ascensionlib", "arena"));
    static final BlockPos HUB = new BlockPos(0, 64, 0);
    private static final int PITCHES_FROM = 2048, PITCH_SPACING = 256;
    /** Below this a player has fallen off. */
    private static final int LOST = 30;
    /** Columns of the island raised in a tick, and which drawing of it stands there (hidden in the light level of a block inside it; raise it when the island changes). */
    private static final int COLUMNS = 700, DRAWING = 1;
    private static final BlockPos MARK = HUB.offset(0, -10, 0);
    private static final String SIGN = "ascensionlib_arena_sign";
    /** Worlds a player may not step out of: something there is waiting for them to finish. */
    private static final Set<String> BUSY = Set.of("cobbletowers", "cobbleraids");
    private static final int HURT_TICKS = 200;

    private static Blueprint raising;
    private static int column;
    private static final Set<UUID> WAITING = new LinkedHashSet<>();
    /** Who has already been shown the page for standing at the gate. */
    private static final Set<UUID> AT_GATE = new HashSet<>();

    private ArenaWorld() {}

    static boolean here(Level level) { return level.dimension().equals(DIMENSION); }

    static ServerLevel level(MinecraftServer server) { return server.getLevel(DIMENSION); }

    static BlockPos pitch(int slot) { return new BlockPos(PITCHES_FROM + slot * PITCH_SPACING, HUB.getY(), 0); }

    static boolean atPitch(Entity entity) { return entity.getX() > PITCHES_FROM - PITCH_SPACING / 2.0; }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !here(world) || player.isCreative());
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !here(entity.level()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> here(world) && !player.isCreative() ? InteractionResult.FAIL : InteractionResult.PASS);
        // a lent Pokemon is touched by nobody, and neither is a leader
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> here(world) && !player.isCreative()
                && !(entity instanceof PokemonEntity mon && player.getUUID().equals(mon.getOwnerUUID()) && !mon.isBattleClone()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (!here(world) || player.isCreative() || stack.has(net.minecraft.core.component.DataComponents.FOOD)) return InteractionResultHolder.pass(stack);
            resend(player);
            return InteractionResultHolder.fail(stack);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!here(world) || player.isCreative()) return InteractionResult.PASS;
            resend(player);
            return InteractionResult.FAIL;
        });
        CobblemonEvents.POKEMON_ENTITY_SPAWN.subscribe((Consumer<SpawnEvent<PokemonEntity>>) event -> { if (here(event.getEntity().level())) event.cancel(); });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (here(world) && ArenaFight.stray(entity)) world.getServer().execute(entity::discard);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> joined(handler.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            WAITING.remove(handler.getPlayer().getUUID());
            AT_GATE.remove(handler.getPlayer().getUUID());
        });
        ServerTickEvents.END_SERVER_TICK.register(ArenaWorld::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(ArenaWorld::finishGround);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            raising = null;
            WAITING.clear();
            AT_GATE.clear();
        });
    }

    /** The client has already shown the item as used. */
    private static void resend(Player player) { if (player instanceof ServerPlayer server) server.containerMenu.sendAllDataToRemote(); }

    static boolean allowed(ServerPlayer player) { return Tunables.current().arena().open() || player.hasPermissions(2); }

    /** Takes a player to the island and opens the menu there, or says why not. */
    static void enter(ServerPlayer player) {
        var level = level(player.getServer());
        var store = AscensionApi.store().orElse(null);
        String refusal = !allowed(player) ? "The Arena is not open yet." : level == null || store == null ? "The Arena is closed right now."
                : BattleRegistry.getBattleByParticipatingPlayer(player) != null ? "Finish your battle first." : null;
        if (refusal == null && !here(player.level())) refusal = busy(player);
        if (refusal != null) {
            player.sendSystemMessage(Component.literal(refusal).withStyle(ChatFormatting.RED));
            return;
        }
        if (ArenaFight.of(player.getUUID()) != null) return;
        if (here(player.level()) && !atPitch(player)) {
            ArenaWeb.open(player);
            return;
        }
        if (!here(player.level())) store.arenaEntered(player.getUUID(), player.level().dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot());
        if (standing(level)) arrive(player, true);
        else {
            WAITING.add(player.getUUID());
            player.displayClientMessage(Component.literal("The Arena is being built. You will be there in a moment."), true);
            raise();
        }
    }

    private static String busy(ServerPlayer player) {
        var world = player.level().dimension().location();
        if (world.getNamespace().equals("ascensionlib") && world.getPath().startsWith("atlas")) return "Finish your Charter first.";
        if (BUSY.contains(world.getNamespace())) return "Finish what you are doing here first.";
        if (player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < HURT_TICKS) return "Get out of danger first.";
        return null;
    }

    static void arrive(ServerPlayer player, boolean page) {
        var level = level(player.getServer());
        if (level == null) return;
        player.stopRiding();
        AT_GATE.remove(player.getUUID());
        player.teleportTo(level, HUB.getX() + .5, HUB.getY() + 1, HUB.getZ() + ArenaHub.ARRIVE_Z + .5, Set.of(), 180f, 0f);
        player.fallDistance = 0;
        if (page) ArenaWeb.open(player);
    }

    /** Back to where the player came in from, or to the world's spawn when that place is gone. */
    static void leave(ServerPlayer player) {
        if (!here(player.level()) || ArenaFight.of(player.getUUID()) != null) return;
        var server = player.getServer();
        var from = AscensionApi.store().flatMap(store -> store.arenaPlayer(player.getUUID())).orElse(null);
        var level = from == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(from.returnDim())));
        player.stopRiding();
        player.fallDistance = 0;
        if (level != null) {
            player.teleportTo(level, from.returnX(), from.returnY(), from.returnZ(), Set.of(), from.returnYaw(), 0f);
            return;
        }
        var spawn = server.overworld().getSharedSpawnPos();
        player.teleportTo(server.overworld(), spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5, Set.of(), server.overworld().getSharedSpawnAngle(), 0f);
    }

    /** Whoever comes back while standing on a pitch has no fight there any more. */
    private static void joined(ServerPlayer player) { if (here(player.level()) && atPitch(player) && ArenaFight.of(player.getUUID()) == null) arrive(player, false); }

    // ------------------------------------------------------------------ the island
    static boolean standing(ServerLevel level) {
        var mark = level.getBlockState(MARK);
        return mark.is(Blocks.LIGHT) && mark.getValue(LightBlock.LEVEL) == DRAWING;
    }

    /** Raises the island, or mends it where it differs from its drawing. */
    static void raise() {
        if (raising != null) return;
        raising = ArenaHub.draw();
        raising.put(0, MARK.getY() - HUB.getY(), 0, Blocks.AIR);                 // the mark is set last: an island half raised when the server stops is begun again
        column = 0;
    }

    /** Minecraft waits for ever on ground that is half made when it stops, and a pitch is new ground the first time it is used: let it be finished first. */
    private static void finishGround(MinecraftServer server) {
        var level = level(server);
        if (level == null || level.players().isEmpty()) return;
        long now = System.nanoTime(), latest = now + 5_000_000_000L, quiet = now;
        while (now < latest && now - quiet < 300_000_000L) {
            if (level.getChunkSource().pollTask()) quiet = System.nanoTime();
            else java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
            now = System.nanoTime();
        }
    }

    private static void tick(MinecraftServer server) {
        var level = level(server);
        if (level == null) return;
        if (raising != null) {
            raising.raise(level, HUB, column, column + COLUMNS);
            column += COLUMNS;
            if (column >= raising.columns()) {
                raising = null;
                signs(level);
                level.setBlock(MARK, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, DRAWING), 2);
                for (var id : List.copyOf(WAITING)) {
                    var player = server.getPlayerList().getPlayer(id);
                    if (player != null && (here(player.level()) || busy(player) == null)) arrive(player, true);
                }
                WAITING.clear();
            }
        }
        for (var player : new ArrayList<>(level.players())) {
            if (player.getY() < LOST && !player.isCreative() && !player.isSpectator()) {
                if (ArenaFight.of(player.getUUID()) == null) arrive(player, false);
                else ArenaFight.setBack(player);
            }
            if (atGate(player)) {
                if (AT_GATE.add(player.getUUID())) ArenaWeb.open(player);
            } else AT_GATE.remove(player.getUUID());
        }
    }

    private static boolean atGate(ServerPlayer player) {
        double x = player.getX() - HUB.getX() - ArenaHub.GATE_X, z = player.getZ() - HUB.getZ() - ArenaHub.GATE_Z, y = player.getY() - HUB.getY();
        return Math.abs(x) < 6 && z > .5 && z < 4.5 && y > 1 && y < 6;
    }

    /** Names float over the four places. Only the Gym League can be used yet. */
    private static void signs(ServerLevel level) {
        for (var entity : level.getEntities(EntityType.TEXT_DISPLAY, display -> display.getTags().contains(SIGN))) entity.discard();
        sign(level, ArenaHub.GATE_X, 21, ArenaHub.GATE_Z + 1, "Gym League", "Step up to begin", ChatFormatting.GOLD);
        sign(level, ArenaHub.SHOP_X, 21, ArenaHub.SHOP_Z + 8, "My Gym", "Opens later", ChatFormatting.GRAY);
        sign(level, ArenaHub.HALL_X, 23, ArenaHub.HALL_Z, "Hall of Fame", "Opens later", ChatFormatting.GRAY);
        sign(level, ArenaHub.TOWER_X, 28, ArenaHub.TOWER_Z, "Watch", "Opens later", ChatFormatting.GRAY);
    }

    private static void sign(ServerLevel level, int x, int y, int z, String name, String line, ChatFormatting color) {
        var text = Component.literal(name).withStyle(color, ChatFormatting.BOLD).append(Component.literal("\n" + line).withStyle(style -> style.withColor(ChatFormatting.WHITE).withBold(false)));
        var tag = new CompoundTag();
        tag.putString("text", ComponentSerialization.CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), text).getOrThrow().toString());
        tag.putString("billboard", "center");
        tag.putString("alignment", "center");
        tag.putFloat("view_range", 4f);
        tag.putInt("background", 0x90000000);
        var display = EntityType.TEXT_DISPLAY.create(level);
        if (display == null) return;
        var size = new net.minecraft.nbt.CompoundTag();
        size.put("translation", floats(0, 0, 0));
        size.put("scale", floats(4, 4, 4));
        size.put("left_rotation", floats(0, 0, 0, 1));
        size.put("right_rotation", floats(0, 0, 0, 1));
        tag.put("transformation", size);
        display.load(tag);
        display.setPos(HUB.getX() + x + .5, HUB.getY() + y, HUB.getZ() + z + .5);
        display.addTag(SIGN);
        level.addFreshEntity(display);
    }

    private static net.minecraft.nbt.ListTag floats(float... values) {
        var out = new net.minecraft.nbt.ListTag();
        for (float value : values) out.add(net.minecraft.nbt.FloatTag.valueOf(value));
        return out;
    }
}
