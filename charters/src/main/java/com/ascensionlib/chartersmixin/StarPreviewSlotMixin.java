package com.ascensionlib.chartersmixin;

import com.ascensionlib.constellation.StarCrafting;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The second lock on the preview: whatever path asks, a result slot showing one may not be picked up. */
@Mixin(Slot.class)
public abstract class StarPreviewSlotMixin {
    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void ascensionlib$lockPreview(Player player, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ResultSlot slot && StarCrafting.isPreview(slot.getItem())) callback.setReturnValue(false);
    }
}
