package com.ascensionlib.worldsmixin;

import com.ascensionlib.worldgen.HabitatGuard;
import com.ascensionlib.worldgen.OpenGround;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Deltas, springs, fires and the like, placed for the next chunk over, reach into a structure that is already finished (see {@link HabitatGuard#ruins}), and trees grow into it ({@link OpenGround}). */
@Mixin(Feature.class)
abstract class RuinousFeatureMixin {
    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/configurations/FeatureConfiguration;Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void ascensionlib$keepOut(FeatureConfiguration config, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin, CallbackInfoReturnable<Boolean> cir) {
        if (OpenGround.overgrows(config, level, origin) || (HabitatGuard.ruins((Feature<?>) (Object) this) || HabitatGuard.lights(config)) && HabitatGuard.reachesOurs(level, origin)) cir.setReturnValue(false);
    }
}
