package com.ascensionlib.worldsmixin;

import com.ascensionlib.worldgen.HabitatGuard;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cobblemon places its 17 habitats with this one feature, over whatever stands there (see {@link HabitatGuard}).
 *
 * <p>{@code method_13151} is {@code Feature.place} as installed; {@code require = 0}, so a Cobblemon update that moves it leaves our structures unprotected
 * (reported at start-up by {@link HabitatGuard#check}) instead of crashing the server.
 */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.world.feature.structure.CobblemonFeature", remap = false)
public abstract class CobblemonHabitatMixin {
    @Inject(method = "method_13151", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void ascensionlib$keepOut(FeaturePlaceContext<?> context, CallbackInfoReturnable<Boolean> cir) {
        if (HabitatGuard.reachesOurs(context.level(), context.origin())) cir.setReturnValue(false);
    }
}
