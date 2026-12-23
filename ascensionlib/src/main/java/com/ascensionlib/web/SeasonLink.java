package com.ascensionlib.web;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.season.AscensionSeason;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells the season guide of the server's own mod what a player has just done ({@code net.snobblemon.server.season.SeasonFacts.post}), by reflection:
 * that mod is optional. It is called after the thing itself is saved, answers nothing and never throws, so nothing here can touch a payment, a
 * battle or a login. Without a season nothing is told.
 */
public final class SeasonLink {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static boolean resolved, said;
    private static Method post;

    private SeasonLink() {}

    public static void post(ServerPlayer player, String fact) { post(player, fact, null); }

    public static void post(UUID player, String fact, JsonObject with) {
        try {
            var server = AscensionApi.server();
            post(server == null || player == null ? null : server.getPlayerList().getPlayer(player), fact, with);
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    public static void post(ServerPlayer player, String fact, JsonObject with) {
        try {
            if (player == null || !AscensionSeason.enabled()) return;
            var method = method();
            if (method != null) method.invoke(null, player, fact, with == null ? "{}" : with.toString());
        } catch (Throwable failure) {
            failed(failure);
        }
    }

    /** One field, for the facts that have one. */
    public static JsonObject with(String key, Object value) { return and(new JsonObject(), key, value); }

    public static JsonObject and(JsonObject to, String key, Object value) {
        if (value instanceof Number number) to.addProperty(key, number);
        else if (value instanceof Boolean flag) to.addProperty(key, flag);
        else to.addProperty(key, String.valueOf(value));
        return to;
    }

    private static synchronized Method method() {
        if (resolved) return post;
        resolved = true;
        try {
            post = Class.forName("net.snobblemon.server.season.SeasonFacts").getMethod("post", ServerPlayer.class, String.class, String.class);
        } catch (ClassNotFoundException absent) {
            // a server without the guide
        } catch (ReflectiveOperationException | LinkageError unreadable) {
            failed(unreadable);
        }
        return post;
    }

    private static synchronized void failed(Throwable failure) {
        if (said) return;
        said = true;
        LOG.error("The season guide could not be told of something; later failures are not logged", failure);
    }
}
