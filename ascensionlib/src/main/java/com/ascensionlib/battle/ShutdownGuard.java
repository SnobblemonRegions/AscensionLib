package com.ascensionlib.battle;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

import java.util.ArrayList;

/**
 * Cobblemon removes a player's sent-out Pokemon the moment its owner stops seeing it. When the server stops during a battle, that moment comes while the
 * game is walking the very list the Pokemon stands in: the walk fails, the last save of the world is skipped and the server never quits. So they are
 * removed here first, before the game walks anything. They are safe in their owner's party, and are never saved with the world.
 */
public final class ShutdownGuard {
    private ShutdownGuard() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var level : server.getAllLevels()) {
                var out = new ArrayList<PokemonEntity>();
                for (var entity : level.getAllEntities())
                    if (entity instanceof PokemonEntity pokemon && pokemon.getOwnerUUID() != null && pokemon.getTethering() == null) out.add(pokemon);
                out.forEach(PokemonEntity::discard);
            }
        });
    }
}
