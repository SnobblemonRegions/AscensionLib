package com.ascensionlib.chartersmixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Saves one player now, as the autosave would: for an item that must be on the disk before the store stops owing it. */
@Mixin(PlayerList.class)
public interface PlayerListSaver {
    @Invoker("save")
    void ascensionlib$save(ServerPlayer player);
}
