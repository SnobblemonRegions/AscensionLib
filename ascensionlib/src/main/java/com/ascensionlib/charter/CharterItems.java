package com.ascensionlib.charter;

import com.cobbleascend.domain.v1.CharterCorruption;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.store.ProgressionStore.CharterRecord;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

/**
 * A Route Charter as an item (docs/CHARTERS-DESIGN.md). The paper carries only {@code ascensionlib_charter: {id}}; the store's row for that id is
 * the Charter. The text on the item is written from the row and never read back.
 */
public final class CharterItems {
    /** The key in custom data. Never rename: items already in inventories carry it. */
    public static final String KEY = "ascensionlib_charter";
    private static final String ID = "id";

    private CharterItems() {}

    public static ItemStack create(CharterRecord record, CharterRules rules) {
        var spec = CurrencyItems.charter();
        var charter = record.charter();
        var run = rules.run(charter);
        var stack = new ItemStack(Items.PAPER);
        var inner = new CompoundTag();
        inner.putString(ID, record.id().toString());
        var tag = new CompoundTag();
        tag.put(KEY, inner);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(CurrencyItems.charterModel(charter.type())));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);                       // each one is its own row
        var plain = Style.EMPTY.withItalic(false);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(capital(charter.type()) + " Charter")
                .withStyle(plain.withColor(TextColor.fromRgb(spec.color()))));
        var lore = new ArrayList<Component>();
        var corrupted = charter.corruption();
        lore.add(Component.literal("CHARTER").withStyle(plain.withBold(true).withColor(TextColor.fromRgb(0xFFD36B)))
                .append(Component.literal(" · Tier " + "I".repeat(charter.tier())
                        + (corrupted == null ? "" : " · " + capital(corrupted.id()))).withStyle(plain.withBold(false)
                        .withColor(corrupted == null ? ChatFormatting.GRAY : ChatFormatting.LIGHT_PURPLE))));
        lore.add(Component.literal(run.wilds() + " wild · " + run.catches() + " catches · rarity tier " + CharterRules.halves(run.rarityHalves())
                + " · boss chance " + run.bossPercent() + "%").withStyle(plain.withColor(ChatFormatting.WHITE)));
        for (var modifier : charter.modifiers()) add(lore, rules.line(modifier), ChatFormatting.AQUA);
        if (charter.unique() != null) add(lore, charter.unique().line(), ChatFormatting.LIGHT_PURPLE);
        if (corrupted == CharterCorruption.EVENED)
            lore.add(Component.literal("Evened: no traits or stars, levels capped").withStyle(plain.withColor(ChatFormatting.RED)));
        // the modifiers above do not explain the jump an Ascended Charter took, so say which number it was
        if (charter.granted() != null)
            lore.add(Component.literal("Ascended: " + switch (charter.granted()) {
                case RARITY -> "the highest rarity tier";
                case WILDS -> "the most wild Pokemon";
                case CATCHES -> "the most catches";
            }).withStyle(plain.withColor(ChatFormatting.LIGHT_PURPLE)));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    /** The row a stack names: present only for our tag on paper. Whether it is real is the store's to say. */
    public static Optional<UUID> parse(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.PAPER)) return Optional.empty();
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return Optional.empty();
        var root = data.copyTag();
        if (!root.contains(KEY, Tag.TAG_COMPOUND)) return Optional.empty();
        try {
            return Optional.of(UUID.fromString(root.getCompound(KEY).getString(ID)));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    private static void add(ArrayList<Component> lore, CharterRules.Line line, ChatFormatting color) {
        var plain = Style.EMPTY.withItalic(false);
        lore.add(Component.literal(line.title()).withStyle(plain.withColor(color))
                .append(Component.literal("  " + line.reward()).withStyle(plain.withColor(ChatFormatting.GREEN))));
        lore.add(Component.literal("  " + line.price()).withStyle(plain.withColor(ChatFormatting.GRAY)));
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
