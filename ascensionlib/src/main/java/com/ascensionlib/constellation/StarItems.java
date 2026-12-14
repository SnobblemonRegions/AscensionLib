package com.ascensionlib.constellation;

import com.cobbleascend.domain.v1.StarDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * A crafted star as a real item (docs/STARS-DESIGN.md). It is a Nether Star carrying {@code ascensionlib_star: {item, star}} in its custom data;
 * {@code item} is a row of the store's star ledger, and that row, not the item, is what makes the star real: a copy finds the row already used
 * and is worth nothing. The item can be traded freely. It is used from the Constellation page, never by right-click.
 *
 * <p>All calls are on the server thread.
 */
public final class StarItems {
    /** The key in custom data. Never rename: items already in inventories carry it. */
    public static final String KEY = "ascensionlib_star";
    private static final String ITEM = "item";
    private static final String STAR = "star";

    private StarItems() {}

    /** What a stack is, when it is one of ours: a ledger row and the star it stands for. */
    public record Held(UUID itemId, String starId) {}

    /** One star of a player's inventory, for the page: what it is and the stack it came from. */
    public record Carried(Held held, StarDefinition definition) {}

    /** The item for a ledger row. */
    public static ItemStack create(UUID itemId, StarDefinition definition) {
        var stack = new ItemStack(Items.NETHER_STAR);
        var inner = new CompoundTag();
        inner.putString(ITEM, itemId.toString());
        inner.putString(STAR, definition.id());
        var tag = new CompoundTag();
        tag.put(KEY, inner);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);                      // each one is its own ledger row
        var plain = Style.EMPTY.withItalic(false);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(definition.name() + " Star").withStyle(plain.withColor(TextColor.fromRgb(familyColor(definition.family())))));
        var lore = new ArrayList<Component>();
        lore.add(Component.literal("STAR").withStyle(plain.withBold(true).withColor(TextColor.fromRgb(0xAF69FF)))
                .append(Component.literal(" · " + capital(definition.socket().id()) + " socket").withStyle(plain.withBold(false).withColor(ChatFormatting.DARK_GRAY))));
        lore.add(Component.literal(capital(definition.family())).withStyle(plain.withColor(ChatFormatting.GRAY)));
        lore.add(Component.literal(definition.phrase()).withStyle(plain.withColor(ChatFormatting.WHITE)));
        lore.add(Component.literal("Set it from the Constellation page of a").withStyle(plain.withColor(ChatFormatting.DARK_GRAY)));
        lore.add(Component.literal("prestiged Pokemon. Tradable until set.").withStyle(plain.withColor(ChatFormatting.DARK_GRAY)));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    /** Reads a stack: present only for our tag on a Nether Star. The ledger decides whether it is still good. */
    public static Optional<Held> parse(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.NETHER_STAR)) return Optional.empty();
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return Optional.empty();
        var root = data.copyTag();
        if (!root.contains(KEY, Tag.TAG_COMPOUND)) return Optional.empty();
        var inner = root.getCompound(KEY);
        try {
            return Optional.of(new Held(UUID.fromString(inner.getString(ITEM)), inner.getString(STAR)));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    /** The star items in the player's main inventory, in slot order. */
    public static List<Held> carried(ServerPlayer player) {
        var out = new ArrayList<Held>();
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.items.size(); slot++) parse(inventory.items.get(slot)).ifPresent(out::add);
        return out;
    }

    /** Takes the one stack that carries this ledger row. True when it was found and removed. */
    public static boolean take(ServerPlayer player, UUID itemId) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.items.size(); slot++) {
            var held = parse(inventory.items.get(slot));
            if (held.isPresent() && held.get().itemId().equals(itemId)) {
                inventory.items.set(slot, ItemStack.EMPTY);
                inventory.setChanged();
                return true;
            }
        }
        return false;
    }

    public static int familyColor(String family) {
        return switch (family) {
            case "tempo" -> 0xFFA65E;
            case "recovery" -> 0x7FE6A0;
            case "pivot" -> 0xCDA0FF;
            default -> 0x8FD6FF;
        };
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
