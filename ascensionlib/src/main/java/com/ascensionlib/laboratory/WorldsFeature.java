package com.ascensionlib.laboratory;

import com.ascensionlib.feature.AscensionFeature;
import com.ascensionlib.feature.Features;
import com.ascensionlib.worldgen.HabitatGuard;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Laboratories, Expeditions and the guards of their ground, plugged into AscensionLib. */
public final class WorldsFeature implements AscensionFeature {
    @Override public void register() {
        // Abandoned Laboratories: per-player container searches and guard tiers (the structure itself is datapack data in the jar).
        LabContainers.register();
        LabGuards.register();
        GarrisonRuntime.register();
        EntranceTidy.register();
        // Expeditions: the goal, the tracker and the working blocks of the Nether and End structures.
        com.ascensionlib.expedition.ExpeditionRuntime.register();
        Features.addOpponentTier(GarrisonRuntime::tierOf);
        Features.addTestCommand(GarrisonTestCommand::node);
        Features.addTestCommand(com.ascensionlib.expedition.ExpeditionTestCommand::node);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> HabitatGuard.check());
    }
}
