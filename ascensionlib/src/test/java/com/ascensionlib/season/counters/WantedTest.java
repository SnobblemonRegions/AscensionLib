package com.ascensionlib.season.counters;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WantedTest {
    @BeforeAll static void game() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ItemStack special() {
        var data = new CompoundTag();
        data.putString("kind", "map");
        var stack = new ItemStack(Items.PAPER, 8);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    /** With the game's own routine, which the inventory uses for its slots, the crafting grid and the stack on the cursor. */
    @Test void paperWithSomethingWrittenOnItIsNeitherCountedNorTaken() {
        var wanted = Wanted.of(Supplies.byId("paper"));
        var bag = new SimpleContainer(special(), new ItemStack(Items.PAPER, 9), new ItemStack(Items.BREAD, 5));
        assertEquals(9, ContainerHelper.clearOrCountMatchingItems(bag, wanted, 0, true));
        assertEquals(8, ContainerHelper.clearOrCountMatchingItems(bag, wanted, 8, false));
        assertEquals(8, bag.getItem(0).getCount(), "the special one stays whole");
        assertEquals(1, bag.getItem(1).getCount());
        assertEquals(5, bag.getItem(2).getCount());

        assertEquals(0, ContainerHelper.clearOrCountMatchingItems(special(), wanted, 0, true), "on the cursor");
        assertEquals(3, ContainerHelper.clearOrCountMatchingItems(new ItemStack(Items.PAPER, 3), wanted, 0, true));
    }

    @Test void anyDifferenceFromAFreshItemCounts() {
        var named = new ItemStack(Items.BREAD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky bread"));
        var drawn = new ItemStack(Items.BREAD);
        drawn.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(7));
        var wanted = Wanted.of(Supplies.byId("bread"));
        assertFalse(wanted.test(named));
        assertFalse(wanted.test(drawn));
        assertTrue(wanted.test(new ItemStack(Items.BREAD)));
        assertFalse(Wanted.plain(special()), "the lines that ask for a tag use the same check");
    }
}
