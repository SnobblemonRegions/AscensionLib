package com.ascensionlib.chartersmixin;

import com.ascensionlib.constellation.StarCrafting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A click on a star preview never reaches vanilla: the preview is not an item, clicking it is the craft. */
@Mixin(AbstractContainerMenu.class)
public abstract class StarCraftingClickMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void ascensionlib$craftStar(int slotId, int button, ClickType click, Player player, CallbackInfo callback) {
        if (slotId != 0 || !((Object) this instanceof CraftingMenu table) || !(player instanceof ServerPlayer serverPlayer)) return;
        if (!StarCrafting.isPreview(table.getSlot(0).getItem())) return;
        callback.cancel();                              // first, so no failure below can hand the preview out
        try {
            StarCrafting.take(serverPlayer, table, button, click);
        } catch (RuntimeException exception) {
            LoggerFactory.getLogger("ascensionlib").error("Star crafting failed for {}", serverPlayer.getGameProfile().getName(), exception);
        }
    }
}
