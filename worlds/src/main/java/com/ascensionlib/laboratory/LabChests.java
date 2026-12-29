package com.ascensionlib.laboratory;

import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What each player has left in each laboratory container (docs/LABORATORY-DESIGN.md, "Personal chests"): the first look rolls that player's own
 * contents, and whatever they leave is still there next time. Kept in the world's saved data and dropped once it is empty; whether a player has
 * been paid a container's currency is the progression store's business ({@link LabContainers}), never this file's.
 */
public final class LabChests extends SavedData {
    static final String NAME = "ascensionlib_lab_chests";
    static final int SLOTS = 27;

    private final Map<String, Map<UUID, SimpleContainer>> open = new HashMap<>();

    public static LabChests get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LabChests::new, LabChests::load, null), NAME);
    }

    Optional<SimpleContainer> find(String container, UUID player) {
        return Optional.ofNullable(open.getOrDefault(container, Map.of()).get(player));
    }

    /** Files a player's freshly rolled contents. */
    SimpleContainer put(String container, UUID player, List<ItemStack> slots) {
        var chest = track(container, player, slots);
        setDirty();
        return chest;
    }

    private SimpleContainer track(String container, UUID player, List<ItemStack> slots) {
        var chest = new SimpleContainer(SLOTS);
        for (int slot = 0; slot < Math.min(SLOTS, slots.size()); slot++) chest.setItem(slot, slots.get(slot));
        chest.addListener(changed -> setDirty());
        open.computeIfAbsent(container, key -> new HashMap<>()).put(player, chest);
        return chest;
    }

    /** Forgets a container this player has emptied. */
    void dropIfEmpty(String container, UUID player) {
        var players = open.get(container);
        if (players == null) return;
        var chest = players.get(player);
        if (chest == null || !chest.isEmpty()) return;
        players.remove(player);
        if (players.isEmpty()) open.remove(container);
        setDirty();
    }

    /** The currency as loot-form stacks, then the items, dropped into random slots the way a loot chest looks. The same seed gives the same layout. */
    static List<ItemStack> scatter(Map<MaterialId, Long> materials, List<ItemStack> items, long seed) {
        var stacks = new ArrayList<ItemStack>();
        for (var entry : materials.entrySet()) {
            for (long left = entry.getValue(); left > 0; left -= CurrencyItems.STACK)
                stacks.add(WalletItems.create(entry.getKey(), (int) Math.min(left, CurrencyItems.STACK), null));
        }
        for (var item : items) if (!item.isEmpty() && stacks.size() < SLOTS) stacks.add(item);
        var order = new ArrayList<Integer>();
        for (int slot = 0; slot < SLOTS; slot++) order.add(slot);
        Collections.shuffle(order, new Random(seed));
        var slots = new ArrayList<>(Collections.nCopies(SLOTS, ItemStack.EMPTY));
        for (int i = 0; i < stacks.size(); i++) slots.set(order.get(i), stacks.get(i));
        return slots;
    }

    /** Whether a stack is currency that is collected into the wallet rather than carried off. */
    static boolean isCurrency(ItemStack stack) {
        return WalletItems.parse(stack).filter(parsed -> parsed.batch() == null).isPresent();
    }

    /** All the currency lying in a chest. */
    static Map<MaterialId, Long> currencyIn(SimpleContainer chest) {
        var materials = new EnumMap<MaterialId, Long>(MaterialId.class);
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            var stack = chest.getItem(slot);
            WalletItems.parse(stack).filter(parsed -> parsed.batch() == null)
                    .ifPresent(parsed -> materials.merge(parsed.material(), (long) stack.getCount(), Long::sum));
        }
        return materials;
    }

    static void clearCurrency(SimpleContainer chest) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) if (isCurrency(chest.getItem(slot))) chest.setItem(slot, ItemStack.EMPTY);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var chests = new ListTag();
        open.forEach((container, players) -> players.forEach((player, chest) -> {
            var entry = new CompoundTag();
            entry.putString("container", container);
            entry.putUUID("player", player);
            ContainerHelper.saveAllItems(entry, chest.getItems(), registries);
            chests.add(entry);
        }));
        tag.put("chests", chests);
        return tag;
    }

    static LabChests load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new LabChests();
        for (Tag raw : tag.getList("chests", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            if (!entry.hasUUID("player")) continue;     // a damaged entry is dropped rather than failing the whole world's load
            var slots = net.minecraft.core.NonNullList.withSize(SLOTS, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(entry, slots, registries);
            data.track(entry.getString("container"), entry.getUUID("player"), slots);
        }
        return data;
    }
}
