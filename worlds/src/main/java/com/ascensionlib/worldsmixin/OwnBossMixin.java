package com.ascensionlib.worldsmixin;

import com.ascensionlib.laboratory.BossFight;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game asks this before it tells a player about an entity: in a {@link BossFight} everybody has a boss of their own. */
@Mixin(Entity.class)
abstract class OwnBossMixin {
    @Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
    private void ascensionlib$ownBoss(ServerPlayer player, CallbackInfoReturnable<Boolean> result) {
        if (BossFight.hides((Entity) (Object) this, player)) result.setReturnValue(false);
    }
}
