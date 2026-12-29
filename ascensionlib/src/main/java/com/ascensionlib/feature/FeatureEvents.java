package com.ascensionlib.feature;

import com.cobbleascend.domain.v1.CharterDrops;
import com.cobbleascend.domain.v1.LaboratoryLoot;
import com.cobbleascend.domain.v1.MeteorRewards;
import com.cobbleascend.store.ProgressionStore;
import java.util.Collection;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * What the library and the feature mods tell each other. A feature mod never names another one's classes: it fires or listens here. Called on the server
 * thread. A listener must not throw: whatever fired the event still has work to do.
 */
public final class FeatureEvents {
    private FeatureEvents() {}

    /** A raid was won and settled. May be told twice of one raid: pay by {@code encounterId}. */
    public static final Event<RaidWon> RAID_WON = EventFactory.createArrayBacked(RaidWon.class, all -> (encounterId, players) -> {
        for (var one : all) one.won(encounterId, players);
    });

    /** A defeated meteor boss paid this player. */
    public static final Event<MeteorPaid> METEOR_PAID = EventFactory.createArrayBacked(MeteorPaid.class, all -> (server, store, encounterId, size, player) -> {
        for (var one : all) one.paid(server, store, encounterId, size, player);
    });

    /** A player opens a vault or a hidden chest of an expedition's place. Told at every opening: pay by {@code chestKey} and player. */
    public static final Event<PlaceChestOpened> PLACE_CHEST_OPENED = EventFactory.createArrayBacked(PlaceChestOpened.class, all -> (player, chestKey, chest, expedition) -> {
        for (var one : all) one.opened(player, chestKey, chest, expedition);
    });

    /** A player opens a Laboratory's container. Told at every opening: pay by {@code containerKey} and player. */
    public static final Event<LabSearched> LAB_SEARCHED = EventFactory.createArrayBacked(LabSearched.class, all -> (player, containerKey, container) -> {
        for (var one : all) one.searched(player, containerKey, container);
    });

    /** A player has beaten the Sleeping Colossus. May be told again. */
    public static final Event<ColossusBeaten> COLOSSUS_BEATEN = EventFactory.createArrayBacked(ColossusBeaten.class, all -> player -> {
        for (var one : all) one.beaten(player);
    });

    @FunctionalInterface public interface RaidWon { void won(String encounterId, Collection<UUID> players); }

    @FunctionalInterface public interface MeteorPaid {
        void paid(MinecraftServer server, ProgressionStore store, String encounterId, MeteorRewards.Size size, UUID player);
    }

    @FunctionalInterface public interface PlaceChestOpened { void opened(ServerPlayer player, String chestKey, CharterDrops.PlaceChest chest, String expedition); }

    @FunctionalInterface public interface LabSearched { void searched(ServerPlayer player, String containerKey, LaboratoryLoot.Container container); }

    @FunctionalInterface public interface ColossusBeaten { void beaten(ServerPlayer player); }
}
