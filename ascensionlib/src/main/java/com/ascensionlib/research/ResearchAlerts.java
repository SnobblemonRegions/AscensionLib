package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.cobbleascend.domain.v1.BenchStudies;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells a trainer when their Bench study is finished (a finished study used to wait in silence until they thought to look). The player gets one chat line,
 * an action-bar line and a soft chime the moment it ends, or a few seconds after they log in if it ended while they were away; a study still running at login
 * gets a single "time left" line. Watches only the studies of players who are online, from memory: the store is asked once, when an alert is due.
 */
final class ResearchAlerts {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Research");
    /** How often the watch is checked (ticks), and how long after logging in the first line comes, so it is not lost in the join messages. */
    private static final int CHECK_TICKS = 20;
    static final long LOGIN_DELAY_MILLIS = 4000;

    /** One trainer's study as the watch knows it. {@code notBefore} holds an alert back (a login's grace). */
    private record Watch(UUID pokemon, String species, BenchStudies.Kind kind, long endsMillis, long notBefore) {}

    private static final Map<UUID, Watch> WATCH = new ConcurrentHashMap<>();
    private static final Set<UUID> TOLD = ConcurrentHashMap.newKeySet();
    private static int ticks;

    private ResearchAlerts() {}

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % CHECK_TICKS != 0 || WATCH.isEmpty()) return;
            try {
                check(server, System.currentTimeMillis());
            } catch (RuntimeException failure) {
                LOG.error("Checking the finished studies failed", failure);
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> loggedIn(handler.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer().getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> { WATCH.clear(); TOLD.clear(); });
    }

    /** A study has just started: watch it. */
    static void track(BenchStudies.Study study) {
        WATCH.put(study.player(), new Watch(study.pokemon(), study.species(), study.kind(), study.endsMillis(), 0));
        TOLD.remove(study.player());
    }

    /** The trainer's study is over (collected or recalled) or they left: stop watching. */
    static void forget(UUID player) {
        WATCH.remove(player);
        TOLD.remove(player);
    }

    /** Whether an alert is due: the study has ended, the trainer was not told yet, and any login grace has passed. */
    static boolean due(long now, long endsMillis, long notBefore, boolean told) {
        return !told && now >= endsMillis && now >= notBefore;
    }

    private static void loggedIn(ServerPlayer player) {
        if (player.hasDisconnected()) return;
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        var study = store.researchStudy(player.getUUID()).orElse(null);
        if (study == null) return;
        long now = System.currentTimeMillis();
        WATCH.put(player.getUUID(), new Watch(study.pokemon(), study.species(), study.kind(), study.endsMillis(), now + LOGIN_DELAY_MILLIS));
        TOLD.remove(player.getUUID());
        if (!study.finished(now)) {
            player.sendSystemMessage(Component.literal(FieldResearchRuntime.display(study.species()) + " is still being studied: "
                    + ResearchBench.clock(study.remainingMillis(now)) + " left.").withStyle(ChatFormatting.GRAY));
        }
    }

    private static void check(MinecraftServer server, long now) {
        for (var entry : WATCH.entrySet()) {
            var watch = entry.getValue();
            if (!due(now, watch.endsMillis(), watch.notBefore(), TOLD.contains(entry.getKey()))) continue;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;                                                      // offline: the login tells them
            var store = AscensionApi.store().orElse(null);
            var study = store == null ? null : store.researchStudy(entry.getKey()).orElse(null);
            if (study == null || !study.pokemon().equals(watch.pokemon())) {                   // collected, recalled or replaced somewhere we did not see
                forget(entry.getKey());
                continue;
            }
            TOLD.add(entry.getKey());
            tell(server, player, watch);
        }
    }

    private static void tell(MinecraftServer server, ServerPlayer player, Watch watch) {
        String where = BenchWeb.where(server, player.getUUID());
        String name = FieldResearchRuntime.display(watch.species());
        var line = Component.literal(name + "'s " + ResearchBench.kindName(watch.kind()).toLowerCase(java.util.Locale.ROOT) + " study is finished. Collect it at "
                + (where.isEmpty() ? "any Research Bench" : where) + ".").withStyle(ChatFormatting.GREEN);
        player.sendSystemMessage(Component.literal("[Research] ").withStyle(ChatFormatting.AQUA).append(line));
        player.displayClientMessage(Component.literal(name + " study finished!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8f, 1.3f);
    }
}
