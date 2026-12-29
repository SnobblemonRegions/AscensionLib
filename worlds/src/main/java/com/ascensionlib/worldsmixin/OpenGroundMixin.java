package com.ascensionlib.worldsmixin;

import com.ascensionlib.worldgen.OpenGround;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A place that stands in the open in the overworld looks for level land first, and stands at that land's height (see {@link OpenGround}). */
@Mixin(JigsawStructure.class)
abstract class OpenGroundMixin {
    @WrapOperation(method = "findGenerationPoint", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/pools/JigsawPlacement;addPieces(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;Lnet/minecraft/core/Holder;Ljava/util/Optional;ILnet/minecraft/core/BlockPos;ZLjava/util/Optional;ILnet/minecraft/world/level/levelgen/structure/pools/alias/PoolAliasLookup;Lnet/minecraft/world/level/levelgen/structure/pools/DimensionPadding;Lnet/minecraft/world/level/levelgen/structure/templatesystem/LiquidSettings;)Ljava/util/Optional;"))
    private Optional<Structure.GenerationStub> ascensionlib$levelLand(Structure.GenerationContext context, Holder<StructureTemplatePool> pool, Optional<ResourceLocation> name, int depth, BlockPos at,
            boolean hack, Optional<Heightmap.Types> heightmap, int distance, PoolAliasLookup aliases, DimensionPadding padding, LiquidSettings liquids, Operation<Optional<Structure.GenerationStub>> original) {
        if (!OpenGround.standsOn(pool)) return original.call(context, pool, name, depth, at, hack, heightmap, distance, aliases, padding, liquids);
        var spot = OpenGround.spot(context, pool);
        if (spot.isEmpty()) return Optional.empty();
        return original.call(context, pool, name, depth, spot.get(), hack, Optional.<Heightmap.Types>empty(), distance, aliases, padding, liquids);
    }
}
