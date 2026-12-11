package com.ascensionlib.station;

import com.ascensionlib.ProfileService;
import com.ascensionlib.wallet.WalletItems;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobbleascend.domain.v1.Origin;
import com.cobbleascend.domain.v1.ProfileV1;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CurrencyItems;
import java.util.ArrayList;
import java.util.Locale;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Capture tickets, the Wager Altar's prize (docs/RECLAIMER-AND-ALTAR.md). A ticket is a paper item tagged {@code {ascensionlib:{capture_ticket:"epic"}}}.
 * Right-clicking it arms it (it glints) and disarms every other ticket the player carries, so at most one stack is armed. When the player then catches a
 * wild Pokemon whose natural rating is below the ticket's floor, that profile is made at the floor and one ticket is used; a Pokemon that already meets
 * the floor keeps the ticket. Raid bosses, hatches and gifts never use one.
 *
 * <p>The ticket is taken before the profile is made and given back if making it fails, so a failure never loses the ticket and a ticket dropped at
 * the wrong moment is never used twice.
 */
public final class CaptureTickets {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/CaptureTickets");
    /** The tag key holding the floor (lower case). Part of the item contract: never rename. */
    public static final String KEY = "capture_ticket";
    static final String ARMED = "capture_ticket_armed";
    static final int MAX_STACK = 16;

    private CaptureTickets() {}

    public static void register() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            var floor = floorOf(stack);
            if (floor == null) return InteractionResultHolder.pass(stack);
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return InteractionResultHolder.success(stack);
            boolean arm = !armed(stack);
            for (var other : serverPlayer.getInventory().items) if (other != stack && floorOf(other) != null) setArmed(other, false);
            for (var other : serverPlayer.getInventory().offhand) if (other != stack && floorOf(other) != null) setArmed(other, false);
            setArmed(stack, arm);
            serverPlayer.level().playSound(null, serverPlayer.blockPosition(), arm ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.BOOK_PAGE_TURN,
                    SoundSource.PLAYERS, 0.8f, arm ? 1.4f : 1f);
            serverPlayer.displayClientMessage(Component.literal(arm
                    ? title(floor) + " armed: your next wild catch below " + display(floor) + " is raised to it."
                    : title(floor) + " put away.").withStyle(arm ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), true);
            return InteractionResultHolder.success(stack);
        });
    }

    // ---- the item ----------------------------------------------------------------------------------------------------------------------------

    public static ItemStack create(Rarity floor, int count) {
        var spec = CurrencyItems.ticket(floor);
        if (spec == null) throw new IllegalArgumentException("There is no " + floor + " capture ticket");
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(spec.baseItem())), Math.max(1, Math.min(MAX_STACK, count)));
        var inner = new CompoundTag();
        inner.putString(KEY, floor.name().toLowerCase(Locale.ROOT));
        var tag = new CompoundTag();
        tag.put(CurrencyItems.TAG, inner);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(spec.model()));
        var plain = Style.EMPTY.withItalic(false);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(spec.name()).withStyle(plain.withColor(TextColor.fromRgb(spec.color()))));
        var lore = new ArrayList<Component>();
        lore.add(WalletItems.rarityLine(spec.rarity(), spec.kind()));
        for (var line : spec.lore()) lore.add(Component.literal(line).withStyle(plain.withColor(ChatFormatting.GRAY)));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stack.set(DataComponents.MAX_STACK_SIZE, MAX_STACK);
        return stack;
    }

    /** The floor this item raises a catch to, or null when it is not a capture ticket (the base item must match too). */
    public static Rarity floorOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var root = data.copyTag();
        if (!root.contains(CurrencyItems.TAG, Tag.TAG_COMPOUND)) return null;
        var inner = root.getCompound(CurrencyItems.TAG);
        if (!inner.contains(KEY, Tag.TAG_STRING)) return null;
        Rarity floor;
        try {
            floor = Rarity.valueOf(inner.getString(KEY).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
        var spec = CurrencyItems.ticket(floor);
        if (spec == null || !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(spec.baseItem())) return null;
        return floor;
    }

    static boolean armed(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getCompound(CurrencyItems.TAG).getBoolean(ARMED);
    }

    private static void setArmed(ItemStack stack, boolean armed) {
        if (armed(stack) == armed) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            var inner = tag.getCompound(CurrencyItems.TAG);
            if (armed) inner.putBoolean(ARMED, true); else inner.remove(ARMED);
            tag.put(CurrencyItems.TAG, inner);
        });
        if (armed) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true); else stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
    }

    public static void give(ServerPlayer player, Rarity floor, int count) {
        int left = count;
        while (left > 0) {
            int n = Math.min(MAX_STACK, left);
            var stack = create(floor, n);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            left -= n;
        }
    }

    /** The player's armed ticket stack, or null. */
    static ItemStack armedStack(ServerPlayer player) {
        for (var stack : player.getInventory().items) if (floorOf(stack) != null && armed(stack)) return stack;
        for (var stack : player.getInventory().offhand) if (floorOf(stack) != null && armed(stack)) return stack;
        return null;
    }

    // ---- the catch ---------------------------------------------------------------------------------------------------------------------------

    /**
     * Makes the profile of a fresh wild catch, using the catcher's armed ticket when its floor beats the natural rating. Returns the profile, or null
     * when no ticket applied (the caller then acquires as usual). {@code player} must be the catcher, online.
     */
    public static ProfileV1 acquireWithTicket(ProfileService service, ServerPlayer player, Pokemon pokemon, Origin origin, int tier) {
        var stack = armedStack(player);
        if (stack == null) return null;
        var floor = floorOf(stack);
        if (service.reconcile(pokemon).isPresent()) return null;                                  // profiled already: nothing to raise
        var natural = service.naturalRarity(pokemon, tier);
        if (natural.ordinal() >= floor.ordinal()) {
            player.sendSystemMessage(Component.literal("[Ascend] ").withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(pokemon.getSpecies().getName() + " was already " + display(natural) + ": your " + title(floor) + " was kept.")
                            .withStyle(ChatFormatting.WHITE)));
            return null;
        }
        // take it first: a crash between here and the profile costs one ticket at worst, never makes two Pokemon from one ticket
        stack.shrink(1);
        try {
            var profile = service.acquireAtTierWithFloor(pokemon, origin, floor, tier);
            player.sendSystemMessage(Component.literal("[Ascend] ").withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(title(floor) + " used: " + pokemon.getSpecies().getName() + " was raised from " + display(natural) + " to "
                            + display(profile.rarity()) + ".").withStyle(ChatFormatting.WHITE)));
            LOG.info("{} used a {} capture ticket on {} ({} -> {})", player.getGameProfile().getName(), floor, pokemon.getUuid(), natural, profile.rarity());
            return profile;
        } catch (RuntimeException failure) {
            give(player, floor, 1);
            throw failure;
        }
    }

    private static String display(Rarity rarity) {
        String id = rarity.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    private static String title(Rarity floor) { return display(floor) + " Capture Ticket"; }
}
