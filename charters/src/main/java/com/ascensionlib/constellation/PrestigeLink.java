package com.ascensionlib.constellation;

import com.cobblemon.mod.common.pokemon.Pokemon;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A soft link to SnobblePrestige's {@code PrestigeApi}, by reflection: this library needs nothing of that mod on its class path, and without
 * it every answer is empty. The prestige rules live there; this class only asks.
 */
final class PrestigeLink {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static final String API = "net.snobblemon.prestige.PrestigeApi";

    private static boolean resolved;
    private static Method status;
    private static Method prestige;

    private PrestigeLink() {}

    /** Whether this Pokemon can prestige now; empty when there is no prestige mod to ask. Changes nothing. */
    static Optional<Map<?, ?>> status(ServerPlayer player, Pokemon pokemon) {
        resolve();
        return call(status, player, pokemon);
    }

    /** Asks the prestige mod to prestige this Pokemon, which re-checks every rule. The caller has checked that it is the player's. */
    static Optional<Map<?, ?>> prestige(ServerPlayer player, Pokemon pokemon) {
        resolve();
        return call(prestige, player, pokemon);
    }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> api = Class.forName(API);
            status = api.getMethod("status", ServerPlayer.class, Pokemon.class);
            prestige = api.getMethod("prestige", ServerPlayer.class, Pokemon.class);
        } catch (ClassNotFoundException absent) {
            LOG.info("SnobblePrestige is not installed: the Constellation page offers no prestige");
        } catch (ReflectiveOperationException | LinkageError mismatch) {
            status = null;
            prestige = null;
            LOG.warn("SnobblePrestige's API does not match what AscensionLib expects: the Constellation page offers no prestige", mismatch);
        }
    }

    private static Optional<Map<?, ?>> call(Method method, ServerPlayer player, Pokemon pokemon) {
        if (method == null) return Optional.empty();
        try {
            return method.invoke(null, player, pokemon) instanceof Map<?, ?> answer ? Optional.of(answer) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOG.warn("SnobblePrestige failed for {}", pokemon.getUuid(), failure);
            return Optional.empty();
        }
    }
}
