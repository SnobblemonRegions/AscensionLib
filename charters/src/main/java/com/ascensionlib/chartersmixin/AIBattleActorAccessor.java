package com.ascensionlib.chartersmixin;

import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.Mixin;

/** Lets a Charter's boss think for itself: a wild Pokemon's battle always gets the AI that picks moves at random. */
@Mixin(value = AIBattleActor.class, remap = false)
public interface AIBattleActorAccessor {
    @Mutable
    @Final
    @Accessor("battleAI")
    void ascensionlib$think(BattleAI ai);
}
