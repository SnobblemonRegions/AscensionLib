package com.ascensionlib.station;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.chartersmixin.PlayerListSaver;
import com.ascensionlib.net.RateLimit;
import com.cobbleascend.domain.v1.CurrencyItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The trophy a player gets for beating Regigigas the first time: a station of their own ({@link Station#TROPHY}). Its item names its owner, and only they can
 * place it, one at a time. The store owes them the item until it is in their saved inventory, so neither a crash nor a full inventory loses it.
 *
 * <p>A placed trophy is a barrier, which nobody can break. So that it cannot be used to wall somebody in, anyone who may build there can take it down; it
 * then goes home to its owner. Clicks are answered after every other mod had its say, so a claim's protection holds for trophies too.
 */
public final class Trophies {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Trophies");
    /** The item's owner, beside the station's tag. Never rename. */
    private static final String OWNER = "owner", OWNER_NAME = "owner_name";
    private static final ResourceLocation AFTER_CLAIMS = ResourceLocation.fromNamespaceAndPath("ascensionlib", "after_claims");

    /** Who may be owed an item: asked again every second while they are online. */
    private static final Set<UUID> OWED = new HashSet<>();
    /** Who has been told that their inventory is full. */
    private static final Set<UUID> TOLD = new HashSet<>();

    private Trophies() {}

    static void register() {
        UseBlockCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER_CLAIMS);
        UseBlockCallback.EVENT.register(AFTER_CLAIMS, (player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer clicker) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            var site = StationSites.of(level.getServer()).at(level.dimension(), hit.getBlockPos());
            if (site != null && site.kind().personal()) {
                if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
                if (player.isSpectator()) return InteractionResult.FAIL;
                if (!RateLimit.allow(clicker.getUUID(), "station.use", 3, 2)) return InteractionResult.SUCCESS;
                if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) takeDown(clicker, level, site);
                else admire(clicker, level, site);
                Stations.resync(clicker);
                return InteractionResult.SUCCESS;
            }
            var stack = player.getItemInHand(hand);
            var kind = Stations.kindOf(stack);
            if (kind == null || !kind.personal() || player.isSpectator()) return InteractionResult.PASS;
            Stations.place(clicker, level, kind, stack, hit.getBlockPos(), hit.getDirection());
            Stations.resync(clicker);
            return InteractionResult.SUCCESS;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> OWED.add(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            OWED.remove(handler.getPlayer().getUUID());
            TOLD.remove(handler.getPlayer().getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            OWED.clear();
            TOLD.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (OWED.isEmpty() || server.getTickCount() % 20 != 0) return;
            for (var id : new ArrayList<>(OWED)) {
                var player = server.getPlayerList().getPlayer(id);
                try {
                    if (player == null || deliver(player)) OWED.remove(id);
                } catch (RuntimeException failure) {
                    OWED.remove(id);                                                          // the store still owes it: the next login tries again
                    LOG.error("Could not hand a trophy to {}", id, failure);
                }
            }
        });
    }

    // ---- winning and receiving -----------------------------------------------------------------------------------------------------------------

    /** The player has beaten Regigigas: the first time ever, the trophy is theirs. */
    public static void won(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        try {
            if (!store.winTrophy(player.getUUID(), Station.TROPHY.id)) return;
            OWED.add(player.getUUID());
            LOG.info("{} won the {}", player.getGameProfile().getName(), Station.TROPHY.title);
        } catch (RuntimeException failure) {
            LOG.error("Could not record the trophy of {}", player.getGameProfile().getName(), failure);
        }
    }

    static void owe(UUID owner) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        store.oweTrophy(owner, Station.TROPHY.id);
        OWED.add(owner);
    }

    /** A placed trophy is gone: its owner gets it back, now or when they next log in. */
    static void sendHome(MinecraftServer server, StationSites.Site site) {
        try {
            owe(site.owner());
            LOG.info("The {} of {} at {} {} goes home", site.kind().title, site.ownerName(), site.dimension().location(), site.pos().toShortString());
        } catch (RuntimeException failure) {
            LOG.error("Could not send the trophy of {} home", site.ownerName(), failure);
        }
    }

    /** Hands over what is owed. False while something still is: the inventory is full, or its owner is dead. */
    private static boolean deliver(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return true;
        for (var trophy : store.owedTrophies(player.getUUID())) {
            var kind = Station.byId(trophy);
            if (kind == null || !kind.personal()) continue;
            if (!player.isAlive()) return false;                                              // their inventory has just been dropped
            if (player.getInventory().getFreeSlot() < 0) {
                if (TOLD.add(player.getUUID())) player.sendSystemMessage(Component.literal("Your " + kind.title + " is waiting for you: make room in your inventory.").withStyle(ChatFormatting.GOLD));
                return false;
            }
            player.getInventory().add(create(kind, player.getUUID(), player.getGameProfile().getName()));
            ((PlayerListSaver) player.server.getPlayerList()).ascensionlib$save(player);        // on the disk first, only then no longer owed
            store.trophyDelivered(player.getUUID(), trophy);
            TOLD.remove(player.getUUID());
            player.sendSystemMessage(Component.literal("You have the " + kind.title + ". Place it in your base: only you can.").withStyle(ChatFormatting.GOLD));
            player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1f);
            LOG.info("{} received the {}", player.getGameProfile().getName(), kind.title);
        }
        return true;
    }

    private static ItemStack create(Station kind, UUID owner, String name) {
        var stack = Stations.create(kind);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, root -> {
            var inner = root.getCompound(CurrencyItems.TAG);
            inner.putUUID(OWNER, owner);
            inner.putString(OWNER_NAME, name);
        });
        var lore = new ArrayList<>(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
        lore.add(Component.literal("Won by " + name + ". Only they can place it.").withStyle(Style.EMPTY.withItalic(false).withColor(ChatFormatting.GOLD)));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stack.set(DataComponents.FIRE_RESISTANT, Unit.INSTANCE);
        return stack;
    }

    // ---- the placed trophy ---------------------------------------------------------------------------------------------------------------------

    /** Why this player cannot place this trophy, or null. One without an owner (an operator's replacement) becomes theirs. */
    static String refusal(ServerPlayer player, ItemStack stack) {
        var inner = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(CurrencyItems.TAG);
        if (!inner.hasUUID(OWNER) || inner.getUUID(OWNER).equals(player.getUUID())) return null;
        return "Only " + inner.getString(OWNER_NAME) + " can place this trophy.";
    }

    private static void admire(ServerPlayer player, ServerLevel level, StationSites.Site site) {
        boolean own = site.owner().equals(player.getUUID());
        player.displayClientMessage(Component.literal(own ? "Regigigas knelt before you." : "Regigigas knelt before " + site.ownerName() + ".").withStyle(ChatFormatting.GOLD), true);
        level.playSound(null, site.pos(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.7f, 0.8f);
    }

    private static void takeDown(ServerPlayer player, ServerLevel level, StationSites.Site site) {
        boolean own = site.owner().equals(player.getUUID());
        if (!own && !player.hasPermissions(2) && (!player.mayBuild() || !level.mayInteract(player, site.pos()))) {
            player.displayClientMessage(Component.literal("You cannot build here.").withStyle(ChatFormatting.RED), true);
            return;
        }
        owe(site.owner());                                                                    // if this fails, the trophy stays where it stands
        StationDisplays.remove(level, site.pos());
        StationSites.of(level.getServer()).remove(site);
        level.setBlock(site.pos(), Blocks.AIR.defaultBlockState(), 3);
        level.playSound(null, site.pos(), SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
        if (own) return;
        player.displayClientMessage(Component.literal("The trophy goes back to " + site.ownerName() + ".").withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} took down the {} of {} at {}", player.getGameProfile().getName(), site.kind().title, site.ownerName(), site.pos().toShortString());
    }
}
