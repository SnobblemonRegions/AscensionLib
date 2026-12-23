package com.ascensionlib.charter;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.AtlasMaps;
import com.ascensionlib.season.AscensionSeason;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.ProgressionStore.CharterRecord;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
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

    /** {@code bound}: a free Charter, which works only for the player who took it, and says so. */
    public static ItemStack create(CharterRecord record, CharterRules rules, boolean bound) { return create(record, rules, bound, null); }

    /** The same for the player who gets it, whose tooltip says what they can do with it while that is not plain yet. */
    public static ItemStack create(CharterRecord record, CharterRules rules, boolean bound, ServerPlayer holder) {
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
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Charter: " + AtlasMaps.name(record.id(), charter.type()))
                .withStyle(plain.withColor(TextColor.fromRgb(spec.color()))));
        var lore = CharterTooltip.charter(charter, run, rules);
        if (bound) lore.add(CharterTooltip.bound());
        if (holder != null) lore.addAll(hint(holder));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    private static List<Component> hint(ServerPlayer holder) {
        // without a season nobody is told where to go; that the Atlas is still shut is said either way
        boolean opened = !AscensionSeason.enabled() || AscensionApi.store().map(store -> store.marks(holder.getUUID()).contains(GATE)).orElse(true);
        return CharterTooltip.hint(AscensionSeason.levelCap(holder.getUUID()), opened);
    }

    /** The note a player's first opened gate leaves. */
    public static final String GATE = "gate";

    /** Brings the tooltips of carried Charters up to date: they were written when the Charter was handed over, and the holder has gone on since. */
    public static void refresh(ServerPlayer player, ProgressionStore store) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            var id = parse(stack).orElse(null);
            var record = id == null ? null : store.charter(id).filter(CharterRecord::held).orElse(null);
            if (record == null) continue;
            var lore = create(record, store.charterRules(), store.charterOwner(id).isPresent(), player).get(DataComponents.LORE);
            if (!lore.equals(stack.get(DataComponents.LORE))) stack.set(DataComponents.LORE, lore);
        }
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
}
