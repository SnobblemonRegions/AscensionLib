package com.ascensionlib;

import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;

/**
 * Changes to the data a player's Pokemon carries. Cobblemon queues a Pokemon for the client as the living object and
 * the network thread reads this tag a moment later: a tag that changes meanwhile throws there and the player is
 * disconnected. So the tag itself is never changed, a changed copy takes its place.
 */
public final class PokemonData {
    private PokemonData() {}

    public static void change(Pokemon pokemon, Consumer<CompoundTag> change) {
        pokemon.setPersistentData$common(changed(pokemon.getPersistentData(), change));
    }

    static CompoundTag changed(CompoundTag data, Consumer<CompoundTag> change) {
        var copy = data.copy();
        change.accept(copy);
        return copy;
    }
}
