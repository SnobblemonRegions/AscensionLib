package com.ascensionlib.season.counters;

import com.cobbleascend.store.ProgressionStore;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The season's counters: what players do, turned into counts for challenges, Starlight and the chapters' tasks. */
public final class SeasonCounters {
    static final int PIECE = 250;

    private SeasonCounters() {}

    public static void register() {}
    public static void start(MinecraftServer server, ProgressionStore store) {}
    public static void stop() {}
    public static void flushNow() {}
    public static void count(String operationId, UUID player, String counter, String mark, int amount) {}
    public static void raidWon(String encounterId, String tier, Map<UUID, Double> shares) {}
    public static void prestiged(ServerPlayer player, UUID pokemonId, int rank) {}
}
