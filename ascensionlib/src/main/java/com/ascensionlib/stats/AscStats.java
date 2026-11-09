package com.ascensionlib.stats;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.store.Committed;
import com.google.gson.JsonObject;
import com.snobble.stats.Stats;
import com.snobble.stats.StatsSink;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AscensionLib's player statistics, kept by Snobble Stats under {@code <world>/snobblestats/ascensionlib/}: per-player
 * counters and an event log that names players by UUID and name, for developers only.
 *
 * <p>This sits beside the balance telemetry ({@link com.ascensionlib.telemetry.BalanceLog}), which stays as it was:
 * hashed players, for tuning. {@code BalanceLog}'s event methods call in here, so one hook feeds both. Every method is
 * a few map writes and a queue hand-over; none reads the disk, and none throws.
 */
public final class AscStats {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    public static final String MOD = "ascensionlib";

    private static volatile StatsSink sink = StatsSink.inert(MOD);
    private static final Map<UUID, Long> JOINED = new ConcurrentHashMap<>();

    private AscStats() {}

    public static StatsSink sink() {
        return sink;
    }

    public static void open(MinecraftServer server) {
        close();
        try {
            sink = StatsSink.open(MOD, server.getWorldPath(LevelResource.ROOT).normalize().resolve(StatsSink.FOLDER), FabricLoader.getInstance().getConfigDir());
            sink.event("server_start", e -> e.addProperty("players", server.getPlayerCount()));
        } catch (RuntimeException | LinkageError exception) {
            LOG.warn("Player stats could not be opened; continuing without them: {}", exception.toString());
            sink = StatsSink.inert(MOD);
        }
    }

    public static void close() {
        StatsSink current = sink;
        sink = StatsSink.inert(MOD);
        try {
            current.event("server_stop", e -> {});
            current.close();
        } catch (RuntimeException exception) {
            LOG.warn("Closing player stats failed: {}", exception.toString());
        }
        JOINED.clear();
    }

    /** The name a player is known by: online now, or from the profile cache; empty when unknown. */
    static String name(UUID id) {
        if (id == null) return "";
        MinecraftServer server = AscensionApi.server();
        if (server == null) return "";
        try {
            ServerPlayer online = server.getPlayerList().getPlayer(id);
            if (online != null) return online.getGameProfile().getName();
            var cache = server.getProfileCache();
            return cache == null ? "" : cache.get(id).map(p -> p.getName()).orElse("");
        } catch (RuntimeException exception) {
            return "";
        }
    }

    private static String lower(Object o) {
        return String.valueOf(o).toLowerCase(Locale.ROOT);
    }

    private static void guard(String what, Runnable action) {
        try {
            if (sink.enabled()) action.run();
        } catch (RuntimeException exception) {
            LOG.debug("Stat {} skipped: {}", what, exception.toString());
        }
    }

    // ------------------------------------------------------------------ store ledger (wallet in and out)

    public static void ledger(Committed c) {
        if (c.playerId() == null) return;
        guard("ledger", () -> {
            String name = name(c.playerId());
            String kind = lower(c.kind());
            sink.tally(c.playerId(), name, t -> {
                t.add(Stats.key("ledger", kind));
                c.gained().forEach((m, n) -> { if (n != null && n > 0) t.add(Stats.key("materials", "gained", m.id()), n); });
                c.spent().forEach((m, n) -> { if (n != null && n > 0) t.add(Stats.key("materials", "spent", m.id()), n); });
                if (c.creditsSpent() > 0) t.add("credits.spent", c.creditsSpent());
            });
            sink.event("ledger", c.playerId(), name, e -> {
                e.addProperty("kind", kind);
                e.addProperty("op", c.operationId().toString());
                if (c.pokemonId() != null) e.addProperty("pokemon", c.pokemonId().toString());
                if (!c.detail().isEmpty()) e.addProperty("detail", c.detail());
                if (!c.spent().isEmpty()) e.add("spent", materials(c.spent()));
                if (!c.gained().isEmpty()) e.add("gained", materials(c.gained()));
                if (c.creditsSpent() > 0) e.addProperty("credits", c.creditsSpent());
            });
        });
    }

    private static JsonObject materials(Map<MaterialId, Long> amounts) {
        JsonObject out = new JsonObject();
        amounts.forEach((id, n) -> { if (n != null && n > 0) out.addProperty(id.id(), n); });
        return out;
    }

    // ------------------------------------------------------------------ crafting

    /** A craft that committed. {@code fill} is the balance log's own description of it, reused as the event body. */
    public static void craft(UUID player, String kind, boolean replayed, String rarity, java.util.function.Consumer<JsonObject> fill) {
        if (replayed) return;
        guard("craft", () -> {
            String name = name(player);
            String k = lower(kind);
            sink.tally(player, name, t -> t.add("crafts.total").add(Stats.key("crafts", k)).add(Stats.key("crafts_on", rarity)));
            sink.event("craft", player, name, fill);
        });
    }

    public static void craftRefused(UUID player, String kind, String slot, String reason) {
        guard("craft_refused", () -> {
            String name = name(player);
            sink.tally(player, name, t -> t.add("crafts_refused.total").add(Stats.key("crafts_refused", lower(kind))));
            sink.event("craft_refused", player, name, e -> {
                e.addProperty("kind", kind);
                if (!slot.isEmpty()) e.addProperty("slot", slot);
                e.addProperty("reason", reason);
            });
        });
    }

    // ------------------------------------------------------------------ profiles

    public static void acquired(UUID owner, String origin, String rarity, int rarityOrdinal, boolean shiny, String species, int level,
                                int tier, String dimension) {
        guard("acquire", () -> {
            String name = name(owner);
            sink.tally(owner, name, t -> {
                t.add("profiles.acquired").add(Stats.key("profiles", "origin", origin)).add(Stats.key("profiles", "rarity", rarity))
                        .max("profiles.best_rarity", rarityOrdinal);
                if (shiny) t.add("profiles.shiny");
            });
            sink.event("acquire", owner, name, e -> {
                e.addProperty("origin", origin);
                e.addProperty("rarity", rarity);
                e.addProperty("species", species);
                e.addProperty("level", level);
                e.addProperty("shiny", shiny);
                e.addProperty("tier", tier);
                if (dimension != null) e.addProperty("dimension", dimension);
            });
        });
    }

    // ------------------------------------------------------------------ encounters and settlements

    public static void encounter(String kind, String id, Map<String, Object> parameters, Collection<UUID> players, double teamRarity) {
        if (players == null || players.isEmpty()) return;
        guard("encounter", () -> {
            String k = lower(kind);
            for (UUID player : players) sink.tally(player, name(player), t -> t.add(Stats.key("encounters", k)));
            sink.event("encounter", e -> {
                e.addProperty("kind", kind);
                e.addProperty("id", id);
                if (teamRarity >= 0) e.addProperty("teamRarity", Math.round(teamRarity * 100.0) / 100.0);
                var list = new com.google.gson.JsonArray();
                players.forEach(p -> list.add(p.toString()));
                e.add("players", list);
                parameters.forEach((key, value) -> {
                    if (value instanceof Boolean b) e.addProperty(key, b);
                    else if (value instanceof Number n) e.addProperty(key, n);
                    else e.addProperty(key, String.valueOf(value));
                });
            });
        });
    }

    /** How a reward settlement ended for each participant: {@code settlements.<kind>.<status>} and one event line. */
    public static void settlement(String kind, UUID encounterId, String outcome, Map<UUID, String> statuses) {
        guard("settlement", () -> {
            String k = lower(kind);
            statuses.forEach((player, status) -> sink.tally(player, name(player),
                    t -> t.add(Stats.key("settlements", k, lower(status))).add(Stats.key("settlements", k, "total"))));
            sink.event("settlement", e -> {
                e.addProperty("kind", kind);
                e.addProperty("id", encounterId.toString());
                e.addProperty("outcome", outcome);
                JsonObject players = new JsonObject();
                statuses.forEach((p, s) -> players.addProperty(p.toString(), s));
                e.add("players", players);
            });
        });
    }

    // ------------------------------------------------------------------ scouting

    /** A Scouter use: {@code revealed}, {@code already_scouted} or {@code no_scouters}. {@code shared} for a boss revealed to the party. */
    public static void scouterUsed(UUID player, String encounterId, String subject, String result, boolean shared, boolean wild) {
        guard("scout", () -> {
            String name = name(player);
            sink.tally(player, name, t -> {
                t.add(Stats.key("scout", lower(result)));
                if (wild) t.add("scout.wild_uses");
                if (shared && "revealed".equals(result)) t.add("scout.shared_reveals");
            });
            sink.event("scout_use", player, name, e -> {
                e.addProperty("encounter", encounterId);
                e.addProperty("subject", subject);
                e.addProperty("result", result);
                e.addProperty("shared", shared);
            });
        });
    }

    public static void wildLooked(UUID player) {
        guard("scout_wild", () -> sink.tally(player, name(player), t -> t.add("scout.wild_looked")));
    }

    public static void encounterLeft(String encounterId, UUID player) {
        guard("encounter_left", () -> {
            String name = name(player);
            sink.tally(player, name, t -> t.add("encounters.left_early"));
            sink.event("encounter_left", player, name, e -> e.addProperty("encounter", encounterId));
        });
    }

    // ------------------------------------------------------------------ sessions

    public static void joined(ServerPlayer player) {
        guard("join", () -> {
            UUID id = player.getUUID();
            long now = System.currentTimeMillis();
            JOINED.put(id, now);
            String name = player.getGameProfile().getName();
            sink.tally(id, name, t -> t.add("sessions.count").last("sessions.last_join_at", now));
            sink.event("join", id, name, e -> e.addProperty("dimension", player.level().dimension().location().toString()));
        });
    }

    public static void left(ServerPlayer player) {
        guard("leave", () -> {
            UUID id = player.getUUID();
            Long since = JOINED.remove(id);
            long now = System.currentTimeMillis();
            String name = player.getGameProfile().getName();
            long ms = since == null ? -1 : Math.max(0, now - since);
            sink.tally(id, name, t -> {
                t.last("sessions.last_leave_at", now);
                if (ms >= 0) t.add("sessions.online_ms", ms).max("sessions.longest_ms", ms);
            });
            sink.event("leave", id, name, e -> { if (ms >= 0) e.addProperty("seconds", ms / 1000); });
        });
    }

    /** For a test or a tool: where this world's stats live. */
    public static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).normalize().resolve(StatsSink.FOLDER).resolve(MOD);
    }
}
