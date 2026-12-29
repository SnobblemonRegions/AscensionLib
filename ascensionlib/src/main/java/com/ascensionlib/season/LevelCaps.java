package com.ascensionlib.season;

import com.ascensionlib.AscensionLib;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one reader of a player's level cap, from CobbleLvlCap ({@code com.floye.LevelCapService.getCapFor}) by reflection: that mod is optional.
 * Not installed means there is no cap. Installed but unreadable never means "no cap": the player keeps their last good value, or the lowest cap.
 * It works whether or not a season runs.
 */
public final class LevelCaps {
    /** The first cap of the ladder, and the answer when nothing is known about a player. */
    public static final int LOWEST = 20;
    /** No cap at all. */
    public static final int NONE = 100;

    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final String CLASS = "com.floye.LevelCapService";

    private static final Memory MEMORY = new Memory(failure -> LOG.error("Reading a level cap failed; the last good value counts instead", failure));
    private static volatile MinecraftServer server;
    private static boolean resolved;
    private static boolean installed;
    private static Method getCapFor;

    private LevelCaps() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(started -> server = started);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> { server = null; MEMORY.clear(); });
    }

    /** The cap of a player, online or not (an offline player's is the last one read since the server started, else the lowest). */
    public static int of(UUID player) {
        if (!installed()) return NONE;
        var running = server;
        var online = running == null || player == null ? null : running.getPlayerList().getPlayer(player);
        return online == null ? MEMORY.last(player) : of(online);
    }

    public static int of(ServerPlayer player) {
        return installed() ? MEMORY.read(player.getUUID(), () -> call(player)) : NONE;
    }

    private static int call(ServerPlayer player) {
        if (getCapFor == null) throw new IllegalStateException("CobbleLvlCap has no readable cap");
        try {
            return ((Number) getCapFor.invoke(null, player)).intValue();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static synchronized boolean installed() {
        if (!resolved) {
            resolved = true;
            installed = true;
            try {
                getCapFor = Class.forName(CLASS).getMethod("getCapFor", ServerPlayer.class);
            } catch (ClassNotFoundException absent) {
                installed = false;
            } catch (ReflectiveOperationException | LinkageError unreadable) {
                LOG.error("CobbleLvlCap is installed but its cap cannot be read; every player counts as cap {}", LOWEST, unreadable);
            }
        }
        return installed;
    }

    /** What is remembered between reads, without Minecraft so it can be tested. A failure is said once, not on every call. */
    static final class Memory {
        private final Map<UUID, Integer> good = new ConcurrentHashMap<>();
        private final Consumer<Throwable> log;
        private volatile boolean said;

        Memory(Consumer<Throwable> log) { this.log = log; }

        int read(UUID player, IntSupplier source) {
            try {
                int cap = source.getAsInt();
                if (cap < 1) throw new IllegalStateException("not a level cap: " + cap);
                good.put(player, Math.min(NONE, cap));
            } catch (RuntimeException | LinkageError failure) {
                if (!said) { said = true; log.accept(failure); }
            }
            return last(player);
        }

        int last(UUID player) { return player == null ? LOWEST : good.getOrDefault(player, LOWEST); }

        void clear() { good.clear(); said = false; }
    }
}
