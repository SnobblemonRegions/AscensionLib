package com.ascensionlib.worldsmixin;

import com.ascensionlib.laboratory.BossFight;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The same for NPCs, which answer for themselves: nobody sees the one whose post a boss stands at. {@code method_5680} is {@code Entity.broadcastToPlayer}, as
 * installed; {@code require = 0}, so after a Cobblemon update that changes this the NPC is merely seen.
 */
@Mixin(value = NPCEntity.class, remap = false)
abstract class UnseenBossKeeperMixin {
    @Inject(method = "method_5680", at = @At("HEAD"), cancellable = true, require = 0)
    private void ascensionlib$unseen(ServerPlayer player, CallbackInfoReturnable<Boolean> result) {
        if (BossFight.hides((Entity) (Object) this, player)) result.setReturnValue(false);
    }
}
