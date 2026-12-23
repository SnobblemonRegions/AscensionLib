package com.ascensionlib.mixin;

import com.ascensionlib.worldgen.HabitatGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.NetherFossilPieces;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A nether fossil widens the box it may write to and so reaches into the next chunk, over what already stands there (see {@link HabitatGuard}). */
@Mixin(NetherFossilPieces.NetherFossilPiece.class)
abstract class NetherFossilMixin {
    @Inject(method = "postProcess", at = @At("HEAD"), cancellable = true)
    private void ascensionlib$keepOut(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pivot, CallbackInfo ci) {
        if (HabitatGuard.reachesOurs(level, chunk.getWorldPosition())) ci.cancel();
    }
}
