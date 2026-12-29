package com.ascensionlib.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Writes one player to disk now. */
@Mixin(PlayerList.class)
public interface PlayerListAccessor {
    @Invoker("save")
    void ascensionlib$save(ServerPlayer player);
}
