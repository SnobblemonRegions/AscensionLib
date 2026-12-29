package com.ascensionlib.worldsmixin;

import com.ascensionlib.worldgen.OpenGround;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nothing hollow is left under a place that stands in the open (see {@link OpenGround#underpin}). */
@Mixin(Structure.class)
abstract class UnderpinMixin {
    @Inject(method = "afterPlace", at = @At("HEAD"))
    private void ascensionlib$underpin(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, PiecesContainer pieces, CallbackInfo ci) {
        if ((Object) this instanceof JigsawStructure jigsaw) OpenGround.underpin(level, jigsaw, box, pieces);
    }
}
