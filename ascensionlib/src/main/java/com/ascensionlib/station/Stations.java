package com.ascensionlib.station;

import com.ascensionlib.net.RateLimit;
import com.cobbleascend.domain.v1.CurrencyItems;
import java.util.ArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Reclaimer and the Wager Altar as placed things (docs/RECLAIMER-AND-ALTAR.md). Like the Research Bench, a station is a barrier block (solid,
 * invisible, immune to explosions and pistons, unbreakable in survival) dressed by {@link StationDisplays} and recorded in {@link StationSites}.
 * Right-click opens its page; its owner (or an operator) picks it up again by sneaking and right-clicking with an empty hand. A station holds nothing:
 * everything it pays goes through the store at once, so losing one loses nothing.
 *
 * <p>The Charting Atlas is the server's: only an operator places it or picks it up, and one serves everyone, each with their own stars and portal.
 */
public final class Stations {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Stations");
    /** Stations of one kind one player may have placed at once. */
    static final int MAX_PER_PLAYER = 2;
    private static final int REFRESH_TICKS = 20;
    private static final double VIEW_DISTANCE = 48;
    /** How far a player may be from the station they act on through its page. */
    public static final double REACH = 8;

    private static int ticks;

    private Stations() {}

    public static void register() {
        // A knowledge book used in the air is spent by vanilla: a station item never is.
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (kindOf(stack) == null) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer serverPlayer) resync(serverPlayer);
            return InteractionResultHolder.fail(stack);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            var site = StationSites.of(level.getServer()).at(level.dimension(), hit.getBlockPos());
            if (site != null && !site.kind().personal()) {
                if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;          // one action per click, not one per hand
                if (player.isSpectator()) return InteractionResult.FAIL;
                if (!RateLimit.allow(serverPlayer.getUUID(), "station.use", 3, 2)) return InteractionResult.SUCCESS;
                if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) pickUp(serverPlayer, level, site);
                else open(serverPlayer, site);
                return InteractionResult.SUCCESS;
            }
            var stack = player.getItemInHand(hand);
            var kind = kindOf(stack);
            if (site != null || kind == null || kind.personal()) return InteractionResult.PASS;          // a trophy waits for Trophies' turn
            place(serverPlayer, level, kind, stack, hit.getBlockPos(), hit.getDirection());
            resync(serverPlayer);
            return InteractionResult.SUCCESS;
        });
        // A creative player can break the barrier: that removes the station and its parts, with no item back (creative needs none).
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel level)) return;
            var sites = StationSites.of(level.getServer());
            var site = sites.at(level.dimension(), pos);
            if (site == null) return;
            StationDisplays.remove(level, pos);
            sites.remove(site);
            if (site.kind().personal()) Trophies.sendHome(level.getServer(), site);
        });
        Trophies.register();
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (++ticks % REFRESH_TICKS != 0) return;
            try {
                refreshAll(s);
            } catch (RuntimeException failure) {
                LOG.error("Refreshing the stations failed", failure);
            }
        });
    }

    static void open(ServerPlayer player, StationSites.Site site) {
        switch (site.kind()) {
            case RECLAIMER -> ReclaimerWeb.open(player, site);
            case ALTAR -> AltarWeb.open(player, site);
            case ATLAS -> com.ascensionlib.atlas.AtlasWeb.open(player, site);
            case TROPHY -> {}                                       // Trophies answers its clicks
        }
    }

    // ---- the items ---------------------------------------------------------------------------------------------------------------------------

    public static ItemStack create(Station kind) {
        var spec = kind.spec();
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(spec.baseItem())), 1);
        var inner = new CompoundTag();
        inner.putBoolean(kind.id, true);
        var tag = new CompoundTag();
        tag.put(CurrencyItems.TAG, inner);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(spec.model()));
        var plain = Style.EMPTY.withItalic(false);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(spec.name()).withStyle(plain.withColor(TextColor.fromRgb(spec.color()))));
        stack.set(DataComponents.LORE, new ItemLore(com.ascensionlib.charter.ItemTooltip.tool(spec)));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }

    /** The station this item places, or null. The base item must match too, so a renamed book with a copied tag places nothing. */
    public static Station kindOf(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var root = data.copyTag();
        if (!root.contains(CurrencyItems.TAG, Tag.TAG_COMPOUND)) return null;
        var inner = root.getCompound(CurrencyItems.TAG);
        String base = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (var kind : Station.values()) if (inner.getBoolean(kind.id) && base.equals(kind.spec().baseItem())) return kind;
        return null;
    }

    public static void give(ServerPlayer player, Station kind) {
        var stack = create(kind);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    /** The client may have predicted a vanilla use of the book: send the real inventory next tick. */
    static void resync(ServerPlayer player) {
        var s = player.getServer();
        if (s == null) return;
        s.execute(() -> {
            if (player.hasDisconnected()) return;
            player.inventoryMenu.sendAllDataToRemote();
            player.containerMenu.sendAllDataToRemote();
        });
    }

    // ---- placing and picking up -------------------------------------------------------------------------------------------------------------

    static void place(ServerPlayer player, ServerLevel level, Station kind, ItemStack stack, BlockPos clicked, Direction face) {
        var target = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
        String refusal = refusal(player, level, kind, stack, target, face);
        if (refusal != null) {
            player.displayClientMessage(Component.literal(refusal).withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!level.setBlock(target, Blocks.BARRIER.defaultBlockState(), 3)) {
            player.displayClientMessage(Component.literal("The " + kind.title + " cannot go there.").withStyle(ChatFormatting.RED), true);
            return;
        }
        float turn = kind.personal() ? 45f : 90f;
        float yaw = Math.round((player.getYRot() + 180f) / turn) * turn;                     // face the placer, square to the grid (a trophy may stand across it)
        var site = StationSites.of(level.getServer()).add(kind, level.dimension(), target, player.getUUID(), player.getGameProfile().getName(), yaw);
        if (!player.isCreative()) stack.shrink(1);
        StationDisplays.sync(level, target, site.yaw(), kind, label(site), level.getGameTime());
        level.playSound(null, target, kind != Station.RECLAIMER ? SoundEvents.AMETHYST_BLOCK_PLACE : SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
        player.displayClientMessage(Component.literal(kind.title + " placed. " + kind.hint).withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} placed a {} at {} {}", player.getGameProfile().getName(), kind.title, level.dimension().location(), target.toShortString());
    }

    /** Why a station cannot be placed at {@code target}, or null. */
    private static String refusal(ServerPlayer player, ServerLevel level, Station kind, ItemStack stack, BlockPos target, Direction face) {
        String the = "The " + kind.title;
        if (kind == Station.ATLAS && !player.hasPermissions(2)) return "The Charting Atlas stands at spawn, for everyone.";
        if (kind.personal()) {
            String others = Trophies.refusal(player, stack);
            if (others != null) return others;
        } else if (!player.hasPermissions(2)) return the + " stands only at its own landmark now, placed by an operator.";
        if (!level.isInWorldBounds(target)) return the + " cannot go there.";
        var state = level.getBlockState(target);
        if (!state.canBeReplaced() || !level.getFluidState(target).isEmpty()) return the + " needs an empty, dry space.";
        var below = target.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return the + " needs solid ground under it.";
        if (!player.mayUseItemAt(target, face, stack) || !level.mayInteract(player, target)) return "You cannot build here.";
        if (!level.isUnobstructed(Blocks.BARRIER.defaultBlockState(), target, CollisionContext.of(player))) return "Something is in the way.";
        if (kind.personal() && StationSites.of(level.getServer()).ownedBy(player.getUUID(), kind) > 0) return "Your " + kind.title + " stands somewhere already. Pick it up first.";
        if (StationSites.of(level.getServer()).ownedBy(player.getUUID(), kind) >= MAX_PER_PLAYER)
            return "You already have " + MAX_PER_PLAYER + " " + kind.title + "s placed. Pick one up first.";
        return null;
    }

    private static void pickUp(ServerPlayer player, ServerLevel level, StationSites.Site site) {
        if (site.kind() == Station.ATLAS && !player.hasPermissions(2)) {
            open(player, site);
            return;
        }
        if (!player.hasPermissions(2)) {                                                       // stations stay where they stand: only an operator moves one
            player.displayClientMessage(Component.literal(site.landmark() ? "This " + site.kind().title + " is part of the world."
                    : "This " + site.kind().title + " stays where it stands.").withStyle(ChatFormatting.RED), true);
            return;
        }
        StationDisplays.remove(level, site.pos());
        StationSites.of(level.getServer()).remove(site);
        level.setBlock(site.pos(), Blocks.AIR.defaultBlockState(), 3);
        level.playSound(null, site.pos(), SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
        give(player, site.kind());
        player.displayClientMessage(Component.literal(site.kind().title + " picked up.").withStyle(ChatFormatting.AQUA), true);
    }

    /** The name above it, or null for a trophy, which has none. */
    static Component label(StationSites.Site site) {
        if (site.kind().personal()) return null;
        if (site.landmark()) return Component.literal(site.kind().title).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(site.kind().color)).withBold(true));
        return Component.literal(site.kind().title).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(site.kind().color)).withBold(true))
                .append(Component.literal(site.kind() == Station.ATLAS ? "\nRight-click for your stars" : "\n" + site.ownerName() + "'s").withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY).withBold(false)));
    }

    private static void refreshAll(MinecraftServer s) {
        var sites = StationSites.of(s);
        for (var site : new ArrayList<>(sites.all())) {
            var level = s.getLevel(site.dimension());
            if (level == null || !level.isLoaded(site.pos())) continue;
            if (!level.getBlockState(site.pos()).is(Blocks.BARRIER)) {
                // the barrier went (a command, a world edit): the station goes with it, and its item drops where it stood
                StationDisplays.remove(level, site.pos());
                sites.remove(site);
                if (site.kind().personal()) Trophies.sendHome(s, site);
                else net.minecraft.world.level.block.Block.popResource(level, site.pos(), create(site.kind()));
                LOG.info("A {} at {} {} lost its block: removed and dropped", site.kind().title, site.dimension().location(), site.pos().toShortString());
                continue;
            }
            if (level.getNearestPlayer(site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5, VIEW_DISTANCE, false) == null) continue;
            StationDisplays.sync(level, site.pos(), site.yaw(), site.kind(), label(site), level.getGameTime());
        }
    }

    /** The station the player has open, if it still exists and they stand within reach of it. */
    public static StationSites.Site near(ServerPlayer player, String key, Station kind) {
        var server = player.getServer();
        if (server == null || key == null) return null;
        var site = StationSites.of(server).byKey(key);
        if (site == null || site.kind() != kind || !player.level().dimension().equals(site.dimension())) return null;
        return player.distanceToSqr(site.pos().getX() + 0.5, site.pos().getY() + 0.5, site.pos().getZ() + 0.5) <= REACH * REACH ? site : null;
    }
}
