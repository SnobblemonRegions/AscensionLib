package com.ascensionlib.season.counters;

import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/** Which stacks count as a thing on the list, for counting and for taking alike. */
final class Wanted {
    private Wanted() {}

    /**
     * Only plain ones. Many special items are a common item with something written on it (a map on paper, for one), and a player must never lose
     * such a thing here: whatever differs from a fresh item in any way is not wanted.
     */
    static Predicate<ItemStack> of(Supplies.Supply supply) {
        if (supply.item().startsWith("#")) {
            var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(supply.item().substring(1)));
            return stack -> stack.is(tag) && plain(stack);
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(supply.item()));
        return stack -> stack.is(item) && plain(stack);
    }

    static boolean plain(ItemStack stack) { return stack.getComponentsPatch().isEmpty(); }
}
