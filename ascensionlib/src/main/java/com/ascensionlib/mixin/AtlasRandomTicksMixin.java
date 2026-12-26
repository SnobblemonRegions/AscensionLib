package com.ascensionlib.mixin;

import com.ascensionlib.atlas.AtlasIsland;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** No random ticks on the Atlas's islands: they stay as they were built, and the game does not search their blocks for something to grow. */
@Mixin(ServerLevel.class)
abstract class AtlasRandomTicksMixin {
    @ModifyVariable(method = "tickChunk", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private int ascensionlib$still(int randomTicks) { return randomTicks == 0 || AtlasIsland.grows((ServerLevel) (Object) this) ? randomTicks : 0; }
}
