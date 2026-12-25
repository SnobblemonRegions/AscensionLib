package com.ascensionlib;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What is to be done when a player leaves, on the server thread. Fabric tells of a closed connection on the network's own thread, beside the running
 * tick, so whatever touches the world, a battle or a plain map must ask here instead.
 *
 * <p>Nothing is done for a player who is already back on a new connection by then. A stopping server does what is still waiting before anything is
 * closed.
 *
 * <p>No such work may ask Cobblemon for the player's party or PC: it has let go of both and may still be writing them, so asking would read an old file,
 * keep it, and later write it over the good one. {@link #gone} is the question to ask first, on the server thread.
 */
public final class Departures {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static final List<BiConsumer<MinecraftServer, ServerPlayer>> WORK = new CopyOnWriteArrayList<>();
    private static final ConcurrentLinkedQueue<ServerGamePacketListenerImpl> LEFT = new ConcurrentLinkedQueue<>();

    private static volatile boolean stopping;

    private Departures() {}

    /**
     * Whether this player's party and PC must not be asked for any more. Cobblemon lets go of them in a task of the server thread that is only queued once
     * the connection is closed, which is before {@code hasDisconnected} turns true; and of everybody's as the server begins to stop.
     */
    public static boolean gone(ServerPlayer player) {
        return stopping || player.hasDisconnected() || player.connection == null || !player.connection.isAcceptingMessages();
    }

    /** In the order asked for, and each on its own: one that fails does not stop the others. */
    public static synchronized void onLeave(BiConsumer<MinecraftServer, ServerPlayer> work) {
        if (WORK.isEmpty()) {
            ServerPlayConnectionEvents.DISCONNECT.register((connection, server) -> {
                LEFT.add(connection);
                // not server.execute: a stopped server runs such a task at once, on the thread that asks
                if (server.isSameThread()) settle(server);
            });
            ServerTickEvents.END_SERVER_TICK.register(Departures::settle);
            ServerLifecycleEvents.SERVER_STARTING.register(server -> stopping = false);
            ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
                stopping = true;
                settle(server);
            });
            ServerLifecycleEvents.SERVER_STOPPED.register(Departures::settle);
        }
        WORK.add(work);
    }

    private static void settle(MinecraftServer server) {
        for (ServerGamePacketListenerImpl connection; (connection = LEFT.poll()) != null; ) {
            var player = connection.getPlayer();
            var now = server.getPlayerList().getPlayer(player.getUUID());
            if (now != null && now.connection != connection) continue;
            for (var work : WORK) {
                try {
                    work.accept(server, player);
                } catch (RuntimeException failure) {
                    LOG.error("Something was not tidied up after {} left", player.getGameProfile().getName(), failure);
                }
            }
        }
    }
}
