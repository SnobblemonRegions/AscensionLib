package com.ascensionlib.worldsmixin;

import com.ascensionlib.laboratory.GarrisonRuntime;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every monster asks this before it picks or keeps a target: a player in a trainer battle is none. */
@Mixin(LivingEntity.class)
abstract class TrainerBattleShelterMixin {
    @Inject(method = "canBeSeenAsEnemy", at = @At("HEAD"), cancellable = true)
    private void ascensionlib$shelter(CallbackInfoReturnable<Boolean> result) {
        if (GarrisonRuntime.sheltered((LivingEntity) (Object) this)) result.setReturnValue(false);
    }
}
