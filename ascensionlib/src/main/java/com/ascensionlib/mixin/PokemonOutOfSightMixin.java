package com.ascensionlib.mixin;

import com.ascensionlib.compat.PokemonOutOfSight;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * See {@link PokemonOutOfSight}. {@code method_5742} is {@code Entity.stopSeenByPlayer} and {@code method_5650} is {@code Entity.remove}, as installed; {@code require = 0},
 * so a Cobblemon update that changes this leaves its own behaviour instead of stopping the server (reported by {@link PokemonOutOfSight#check}).
 */
@Mixin(value = PokemonEntity.class, remap = false)
public abstract class PokemonOutOfSightMixin {
    @Redirect(method = "method_5742", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;method_5650(Lnet/minecraft/class_1297$class_5529;)V"), require = 0)
    private void ascensionlib$recall(PokemonEntity pokemon, Entity.RemovalReason reason) {
        PokemonOutOfSight.recall(pokemon, reason);
    }
}
