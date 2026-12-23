package com.ascensionlib.laboratory;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * One player's own view of a laboratory container: the ordinary three-row chest window, to take from only. Any click on a currency stack collects
 * all the currency in the chest straight into the wallet, so the stack itself never leaves the window.
 */
final class LabChestMenu extends AbstractContainerMenu {
    private static final int CHEST = LabChests.SLOTS;

    private final SimpleContainer chest;
    private final Predicate<Player> valid;
    private final BooleanSupplier collect;
    private final Runnable closed;

    LabChestMenu(int id, Inventory inventory, SimpleContainer chest, Predicate<Player> valid, BooleanSupplier collect, Runnable closed) {
        super(MenuType.GENERIC_9x3, id);
        this.chest = chest;
        this.valid = valid;
        this.collect = collect;
        this.closed = closed;
        for (int slot = 0; slot < CHEST; slot++) addSlot(new TakeOnly(chest, slot, 8 + slot % 9 * 18, 18 + slot / 9 * 18));
        for (int slot = 0; slot < 27; slot++) addSlot(new Slot(inventory, slot + 9, 8 + slot % 9 * 18, 85 + slot / 9 * 18));
        for (int slot = 0; slot < 9; slot++) addSlot(new Slot(inventory, slot, 8 + slot * 18, 143));
    }

    private static final class TakeOnly extends Slot {
        TakeOnly(Container chest, int slot, int x, int y) { super(chest, slot, x, y); }
        @Override public boolean mayPlace(ItemStack stack) { return false; }
        @Override public boolean mayPickup(Player player) { return !LabChests.isCurrency(getItem()); }
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot >= 0 && slot < CHEST && LabChests.isCurrency(chest.getItem(slot))) {
            collect.getAsBoolean();
            sendAllDataToRemote();      // the client has already drawn the stack on its cursor or in the inventory: put it right
            return;
        }
        super.clicked(slot, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= CHEST) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (!moveItemStackTo(stack, CHEST, slots.size(), true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return before;
    }

    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) { return !LabChests.isCurrency(slot.getItem()); }

    @Override public boolean stillValid(Player player) { return valid.test(player); }

    @Override
    public void removed(Player player) {
        super.removed(player);
        closed.run();
    }
}
