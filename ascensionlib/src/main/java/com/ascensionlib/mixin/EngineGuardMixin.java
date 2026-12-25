package com.ascensionlib.mixin;

import com.ascensionlib.battle.EngineGuard;
import com.cobblemon.mod.common.battles.runner.graal.GraalShowdownUnbundler;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After the Asymmetric Battles API has written its engine files (its own hook here has priority 1090) and before CobbleRaids edits
 * them for the last time, which it does once this method has returned. Must not throw: that would end the thread battles run on.
 */
@Mixin(value = GraalShowdownUnbundler.class, priority = 1200)
public abstract class EngineGuardMixin {
    @Inject(method = "attemptUnbundle", at = @At("TAIL"), remap = false)
    private void ascensionlib$settleEngine(CallbackInfo ci) {
        try {
            var loader = EngineGuard.class.getClassLoader();
            var state = EngineGuard.settle(Path.of("showdown"), FabricLoader.getInstance().isModLoaded("asymmetricbattles") ? loader : null, loader);
            if (state != EngineGuard.State.PLAIN) System.out.println("[AscensionLib] Battle engine with Asymmetric Battles API: " + state);
        } catch (Exception failed) {
            System.err.println("[AscensionLib] Could not settle the battle engine files: " + failed);
        }
    }
}
