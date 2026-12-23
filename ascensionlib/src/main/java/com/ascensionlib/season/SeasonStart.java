package com.ascensionlib.season;

import com.ascensionlib.season.counters.SeasonCounters;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.MinecraftServer;

/** The season's place in the library's life: called once when the game starts, and around every world. */
public final class SeasonStart {
    private SeasonStart() {}

    public static void register() {
        LevelCaps.register();
        SeasonCalendar.register();
        SeasonCounters.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(SeasonCommand.node()));
    }

    /** After the store of this world is open. */
    public static void start(MinecraftServer server) { SeasonCalendar.start(server); }

    /** Before the store closes. */
    public static void stop() { SeasonCalendar.stop(); }
}
