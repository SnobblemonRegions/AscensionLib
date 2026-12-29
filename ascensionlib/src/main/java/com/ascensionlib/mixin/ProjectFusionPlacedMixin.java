package com.ascensionlib.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the worlds of the Atlas and its legends, and the towers' world ({@code cobbletowers:tower}), out of Project Fusion's list of placed
 * blocks. It notes every stone, ore and earth block that is set, so that a placed
 * one gives no Chimerite when mined, and it reads a world's whole list back on that world's first change. An expedition or a tower floor sets
 * tens of thousands at a time and nobody can mine there, so the list only grew; on the test server 610,002 entries held the server thread for seven seconds.
 * Same targeting rules as {@link ProjectFusionServiceMixin}: a renamed method only brings the list back. Checked against Project Fusion 2.1.0.
 */
@Pseudo
@Mixin(targets = "com.bigdadguys.projectfusion.chimerite.PlacedBlocks", remap = false)
public abstract class ProjectFusionPlacedMixin {
    @Inject(method = "changed", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void ascensionlib$notInTheAtlas(ServerLevel level, BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        var world = level.dimension().location();
        boolean atlas = world.getNamespace().equals("ascensionlib") && (world.getPath().startsWith("atlas") || world.getPath().startsWith("legends"));
        boolean tower = world.getNamespace().equals("cobbletowers") && world.getPath().equals("tower");
        if (atlas || tower) ci.cancel();
    }
}
