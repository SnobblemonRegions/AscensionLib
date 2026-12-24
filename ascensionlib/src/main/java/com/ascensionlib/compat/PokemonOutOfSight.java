package com.ascensionlib.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.server.TickTask;
import net.minecraft.world.entity.Entity.RemovalReason;
import org.slf4j.Logger;

/**
 * Cobblemon recalls a player's Pokemon the moment its owner no longer sees it, by removing the entity on the spot. The server asks who sees whom while it walks its map
 * of tracked entities ({@code ChunkMap.tick}), so a player who teleported away from their Pokemon changed that map in the middle of the walk, and now and then the server
 * crashed ("this.wrapped is null" in {@code Int2ObjectOpenHashMap}). The Pokemon is still removed, only after the walk.
 */
public final class PokemonOutOfSight {
    private PokemonOutOfSight() {}

    public static void recall(PokemonEntity pokemon, RemovalReason reason) {
        var server = pokemon.getServer();
        // one that is gone already is in no map any more; and a stopping server runs no more tasks
        if (pokemon.isRemoved() || server == null || !server.isRunning()) {
            pokemon.remove(reason);
            return;
        }
        // not execute(): on the server's own thread that runs at once
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (!pokemon.isRemoved()) pokemon.remove(reason);
        }));
    }

    /** Says so at start-up if an update of Cobblemon has moved what the mixin hooks. */
    public static void check(Logger log) {
        for (var method : PokemonEntity.class.getDeclaredMethods()) if (method.getName().contains("ascensionlib$recall")) return;
        log.warn("Cobblemon's recall of a Pokemon out of sight could not be hooked, so teleporting away from one may now and then crash the server.");
    }
}
