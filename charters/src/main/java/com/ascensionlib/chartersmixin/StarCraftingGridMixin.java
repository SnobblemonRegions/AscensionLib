package com.ascensionlib.chartersmixin;

import com.ascensionlib.constellation.StarCrafting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After vanilla works out a crafting table's result, offers a star when the grid makes one. */
@Mixin(CraftingMenu.class)
public abstract class StarCraftingGridMixin {
    @Inject(method = "slotChangedCraftingGrid", at = @At("TAIL"))
    private static void ascensionlib$previewStar(AbstractContainerMenu menu, Level level, Player player, CraftingContainer grid, ResultContainer result,
                                                 RecipeHolder<CraftingRecipe> recipe, CallbackInfo callback) {
        if (level.isClientSide || !(menu instanceof CraftingMenu table) || !(player instanceof ServerPlayer serverPlayer)) return;
        try {
            StarCrafting.showPreview(table, serverPlayer, grid, result);
        } catch (RuntimeException exception) {
            LoggerFactory.getLogger("ascensionlib").error("Star preview failed", exception);
        }
    }
}
