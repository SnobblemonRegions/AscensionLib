package com.ascensionlib.laboratory;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.expedition.ExpeditionRuntime;
import com.ascensionlib.expedition.Expeditions;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.LaboratoryLoot;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Laboratory containers are personal chests (owner decision 2026-12-22; until then a click paid the player directly): the block opens a window with
 * that player's own loot, rolled on the first look, and what they leave stays theirs ({@link LabChests}). Everyone who finds a lab can loot all of
 * it. The currency lies in the chest as items; a click on any of it moves all of it to the wallet in one store transaction keyed by (container,
 * player), the same one the old direct payment used, so a container searched before the change stays searched and none is ever paid twice.
 * The container itself never empties and cannot be broken by a survival player. Placing a hopper, a rail or a hopper minecart beside one is
 * refused, so nobody can strip its marker for everyone else.
 *
 * <p>Lootr, where installed, swaps the block for its own but keeps the marker table, and this handler answers the click before Lootr does; the
 * block is then told the player has opened it, so it wears Lootr's "opened" look for them.
 */
public final class LabContainers {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Laboratory");

    private LabContainers() {}

    /** A personal chest: a laboratory's container, or an expedition's ({@code thing}), which has loot of its own and no currency. */
    private record Personal(String title, Optional<LaboratoryLoot.Container> lab, Optional<Expeditions.Thing> thing) {}

    private static Optional<Personal> personal(BlockEntity block) {
        var thing = Expeditions.thingOf(block).filter(found -> found.chest().isPresent());
        if (thing.isPresent()) return Optional.of(new Personal(thing.get().chest().get().title(thing.get().expedition()), Optional.empty(), thing));
        return Laboratories.containerOf(block).map(container -> new Personal(container.displayName(), Optional.of(container), Optional.empty()));
    }

    public static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
            var pos = hit.getBlockPos();
            var held = player.getItemInHand(hand);
            if (isExtractor(held) && (nearMarked(level, pos) || nearMarked(level, pos.relative(hit.getDirection())))) {
                serverPlayer.displayClientMessage(Component.literal("The wiring sparks: nothing can be attached to these containers.")
                        .withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
            var container = personal(level.getBlockEntity(pos));
            if (container.isEmpty()) return InteractionResult.PASS;
            if (player.isSpectator()) return InteractionResult.FAIL;
            open(serverPlayer, level, pos, container.get());
            return InteractionResult.SUCCESS;
        });
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (world.isClientSide() || player.isCreative()) return true;
            if (personal(blockEntity).isEmpty()) return true;
            player.displayClientMessage(Component.literal("This container is bolted down.").withStyle(ChatFormatting.RED), true);
            return false;
        });
    }

    /** Opens this player's own chest. What is said while its window is up goes to the chat: the window covers the line above the hotbar. */
    private static void open(ServerPlayer player, ServerLevel level, BlockPos clicked, Personal container) {
        var service = AscensionApi.service();
        if (service.isEmpty()) {
            player.displayClientMessage(Component.literal("The " + container.title() + " is sealed (Ascension progression is not running).")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        var pos = clicked.immutable();
        var thing = container.thing();
        if (thing.isPresent()) {
            if (!ExpeditionRuntime.chestOpens(player, level, pos, thing.get())) return;
        } else if (container.lab().get() == LaboratoryLoot.Container.VAULT && !vaultOpenTo(player, level, pos)) {
            player.displayClientMessage(Component.literal("The vault locker is sealed. The Head of Security holds the key.").withStyle(ChatFormatting.RED), true);
            level.playSound(null, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 0.8f);
            return;
        }
        String key = Laboratories.containerKey(level, pos);
        var chests = LabChests.get(level.getServer());
        SimpleContainer chest;
        try {
            var kept = chests.find(key, player.getUUID());
            if (kept.isPresent()) {
                chest = kept.get();
            } else if (thing.isPresent() ? ExpeditionRuntime.wasFilled(player, level, pos) : service.get().store().hasOperation(LaboratoryLoot.claimOperation(key, player.getUUID()))) {
                chest = new SimpleContainer(LabChests.SLOTS);       // emptied, or searched before the chests were personal
                player.displayClientMessage(Component.literal("You have already emptied this " + (thing.isPresent() ? "chest" : container.title()) + ".")
                        .withStyle(ChatFormatting.GRAY), false);
            } else {
                chest = chests.put(key, player.getUUID(), roll(player, level, pos, container, key));
                if (thing.isPresent()) ExpeditionRuntime.filled(player, level, pos);
            }
        } catch (RuntimeException failure) {
            LOG.error("Could not open the {} at {} for {}", container.title(), key, player.getGameProfile().getName(), failure);
            player.displayClientMessage(Component.literal("The " + container.title() + " jammed. Try again in a moment.")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // Field Research from the same container (a Data Drive, specimen notes): once per container and player, however often it is opened.
        thing.ifPresent(place -> placeChest(player, key, place));
        container.lab().ifPresent(lab -> com.ascensionlib.feature.FeatureEvents.LAB_SEARCHED.invoker().searched(player, key, lab));
        var opened = player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new LabChestMenu(id, inventory, chest,
                who -> who.level() == level && who.canInteractWithBlock(pos, 4.0) && personal(level.getBlockEntity(pos)).isPresent(),
                () -> container.lab().isPresent() && collect(player, container.lab().get(), key, chest),
                () -> {
                    chests.dropIfEmpty(key, player.getUUID());
                    lid(player, level, pos, false);
                }), Component.literal(container.title())));
        if (opened.isEmpty()) return;
        lid(player, level, pos, true);
        tellLootr(level.getBlockEntity(pos), player);
    }

    /** Tells the Charters what kind of chest of an expedition's place this player opens; a crate is none. */
    private static void placeChest(ServerPlayer player, String key, Expeditions.Thing thing) {
        var chest = switch (thing.chest().orElseThrow()) {
            case VAULT -> com.cobbleascend.domain.v1.CharterDrops.PlaceChest.VAULT;
            case HIDDEN -> com.cobbleascend.domain.v1.CharterDrops.PlaceChest.HIDDEN;
            case CRATE -> null;
        };
        if (chest != null) com.ascensionlib.feature.FeatureEvents.PLACE_CHEST_OPENED.invoker().opened(player, key, chest, thing.expedition().id());
    }

    /** What the container holds for this player: a laboratory's currency, filler and Project Fusion items, or an expedition's own pool. */
    private static List<ItemStack> roll(ServerPlayer player, ServerLevel level, BlockPos pos, Personal chest, String key) {
        long seed = LaboratoryLoot.claimOperation(key, player.getUUID()).getMostSignificantBits();
        if (chest.thing().isPresent()) {
            var found = new ArrayList<ItemStack>();
            for (var table : chest.thing().get().chest().get().tables(chest.thing().get().expedition())) found.addAll(items(player, level, pos, table, seed ^ table.hashCode()));
            return LabChests.scatter(Map.of(), found, seed);
        }
        var container = chest.lab().get();
        var items = new ArrayList<ItemStack>(items(player, level, pos, Laboratories.FILLER_PREFIX + container.id(), seed));
        items.addAll(items(player, level, pos, Laboratories.FUSION_PREFIX + container.id(), ~seed));
        return LabChests.scatter(LaboratoryLoot.roll(container, key, player.getUUID()), items, seed);
    }

    /** Moves all of a chest's currency into the wallet, once per (container, player). False if it could not be paid; the currency then stays put. */
    private static boolean collect(ServerPlayer player, LaboratoryLoot.Container container, String key, SimpleContainer chest) {
        var service = AscensionApi.service();
        var materials = LabChests.currencyIn(chest);
        if (materials.isEmpty()) return false;
        try {
            if (service.isEmpty()) throw new IllegalStateException("progression is not running");
            var store = service.get().store();
            var operation = LaboratoryLoot.claimOperation(key, player.getUUID());
            // Already paid means a crash brought back an older copy of this chest: the currency in it is gone, not owed.
            if (store.hasOperation(operation)) {
                player.displayClientMessage(Component.literal("This was already added to your wallet.").withStyle(ChatFormatting.GRAY), false);
            } else {
                store.grant(operation, player.getUUID(), materials, "laboratory_" + container.id());
                player.displayClientMessage(Component.literal("Wallet: " + describe(materials)).withStyle(ChatFormatting.AQUA), false);
                player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
            LabChests.clearCurrency(chest);
            return true;
        } catch (RuntimeException failure) {
            LOG.error("Could not pay {} the currency of the {} at {}", player.getGameProfile().getName(), container.id(), key, failure);
            player.displayClientMessage(Component.literal("Your wallet could not be reached. Try again in a moment.").withStyle(ChatFormatting.RED), false);
            return false;
        }
    }

    /** Lifts or drops the lid, for this player only (it is their chest): packets, so nothing changes in the world. */
    private static void lid(ServerPlayer player, ServerLevel level, BlockPos pos, boolean open) {
        if (player.hasDisconnected() || player.level() != level || !level.isLoaded(pos)) return;
        var state = level.getBlockState(pos);
        boolean barrel = state.hasProperty(BlockStateProperties.OPEN);
        if (barrel) player.connection.send(new ClientboundBlockUpdatePacket(pos, open ? state.setValue(BlockStateProperties.OPEN, true) : state));
        else player.connection.send(new ClientboundBlockEventPacket(pos, state.getBlock(), 1, open ? 1 : 0));
        var sound = barrel ? open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE : open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE;
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.5f, 0.9f + level.random.nextFloat() * 0.1f);
    }

    /** Lootr draws a container differently for a player who has opened it. Not a dependency: its two methods are looked up by name. */
    private static void tellLootr(BlockEntity block, ServerPlayer player) {
        if (block == null || !block.getClass().getName().startsWith("noobanidus.mods.lootr.")) return;
        try {
            block.getClass().getMethod("addOpener", Player.class).invoke(block, player);
            block.getClass().getMethod("performOpen", ServerPlayer.class).invoke(block, player);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError other) {
            if (!lootrWarned) LOG.warn("Lootr's opened look could not be set on laboratory containers (the loot is not affected): {}", other.toString());
            lootrWarned = true;
        }
    }

    private static boolean lootrWarned;

    /** A vault locker opens only to a player who has beaten the Head of Security of the laboratory it stands in. */
    static boolean vaultOpenTo(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var lab = Laboratories.labKey(level, pos);
        return lab.isPresent() && GarrisonRecords.get(level.getServer()).hasBeaten(lab.get(), player.getUUID());
    }

    /** Rolls one of the item tables. An absent one (Project Fusion's, without that mod) is empty, and one that fails costs only its own items. */
    private static List<ItemStack> items(ServerPlayer player, ServerLevel level, BlockPos pos, String path, long seed) {
        try {
            var table = level.getServer().reloadableRegistries().getLootTable(
                    ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(Laboratories.NAMESPACE, path)));
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                    .withParameter(LootContextParams.THIS_ENTITY, player)
                    .withLuck(player.getLuck())
                    .create(LootContextParamSets.CHEST);
            return table.getRandomItems(params, seed);
        } catch (RuntimeException failure) {
            LOG.warn("Laboratory loot {} could not be rolled", path, failure);
            return List.of();
        }
    }

    static String describe(Map<MaterialId, Long> materials) {
        var text = new StringBuilder();
        for (var entry : materials.entrySet()) {
            if (!text.isEmpty()) text.append(", ");
            text.append(entry.getValue()).append(' ').append(CurrencyItems.spec(entry.getKey()).name());
        }
        return text.append('.').toString();
    }

    private static boolean isExtractor(ItemStack held) {
        return held.is(Items.HOPPER) || held.is(Items.HOPPER_MINECART) || held.is(ItemTags.RAILS);
    }

    private static boolean nearMarked(ServerLevel level, BlockPos center) {
        for (var pos : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
            if (personal(level.getBlockEntity(pos)).isPresent()) return true;
        }
        return false;
    }

    /** For tests and admin tools: which container a block entity is. */
    public static Optional<LaboratoryLoot.Container> kindAt(ServerLevel level, BlockPos pos) {
        return Laboratories.containerOf(level.getBlockEntity(pos));
    }
}
