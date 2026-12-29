package com.ascensionlib.worldsmixin;

import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.net.serverhandling.ChallengeHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cobblemon's send-out key, pressed while looking at a Pokemon that can be battled, asks for a battle and names the party Pokemon. At one of our bosses that
 * means what a click means. {@code require = 0}: if an update moves it, {@link com.ascensionlib.laboratory.BossFight} still refuses the battle.
 */
@Mixin(value = ChallengeHandler.class, remap = false)
public abstract class BossChallengeMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/server/BattleChallengePacket;Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At("HEAD"), cancellable = true, remap = true, require = 0)
    private void ascensionlib$boss(BattleChallengePacket packet, MinecraftServer server, ServerPlayer player, CallbackInfo info) {
        var target = player.level().getEntity(packet.getTargetedEntityId());
        if (target != null && GarrisonRuntime.challengedBoss(target, player, packet.getSelectedPokemonId())) info.cancel();
    }
}
