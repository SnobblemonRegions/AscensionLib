package com.ascensionlib.feature;

import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;

/** Told when a Route Charter's map is finished, so other parts can add a find of their own (Master Discs do). May be told twice of one run: pay by {@code operation}. */
@FunctionalInterface
public interface CharterFinished {
    Event<CharterFinished> EVENT = EventFactory.createArrayBacked(CharterFinished.class, listeners -> (server, operation, owner, tier) -> {
        for (var listener : listeners) listener.finished(server, operation, owner, tier);
    });

    void finished(MinecraftServer server, UUID operation, UUID owner, int tier);
}
