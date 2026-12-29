package com.ascensionlib.charter;

import com.ascensionlib.atlas.AtlasPortals;
import com.ascensionlib.constellation.ConstellationNet;
import com.ascensionlib.constellation.StarItems;
import com.ascensionlib.feature.AscensionFeature;
import com.ascensionlib.feature.FeatureEvents;
import com.ascensionlib.feature.Features;
import com.ascensionlib.research.FieldResearchRuntime;
import com.ascensionlib.research.ResearchCommands;
import com.ascensionlib.research.ResearchLocks;
import com.ascensionlib.station.CaptureTickets;
import com.ascensionlib.station.LandmarkCommands;
import com.ascensionlib.station.Trophies;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Charters and their islands, the stations, Field Research and the constellations, plugged into AscensionLib. */
public final class ChartersFeature implements AscensionFeature {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");

    @Override public void register() {
        ConstellationNet.register();
        // Field Research: the species catalog, raid and Laboratory research, the Bench locks; it also starts the stations and the Atlas.
        FieldResearchRuntime.register();
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ConstellationNet.forget(handler.getPlayer().getUUID()));

        // /ascend research [family <species> | drive <species>]: the player's Field Research (docs/FIELD-RESEARCH-DESIGN.md).
        Features.addCommand(ResearchCommands::player);
        Features.addAdminCommand(ResearchCommands::admin);
        Features.addAdminCommand(LandmarkCommands::admin);
        Features.addAdminCommand(CharterCommands::admin);
        Features.addTestCommand(com.ascensionlib.research.RaidResearchTestCommand::node);
        Features.addTestCommand(com.ascensionlib.research.SerumCaptureTestCommand::node);
        Features.addTestCommand(com.ascensionlib.research.BenchTestCommand::node);
        Features.addTestCommand(com.ascensionlib.research.GoalTestCommand::node);
        Features.addTestCommand(com.ascensionlib.research.BeaconTestCommand::node);
        Features.addTestCommand(com.ascensionlib.station.StationTestCommand::node);
        Features.addTestCommand(com.ascensionlib.atlas.ExpeditionTestCommand::node);

        Features.addBusy(ResearchLocks::reason);
        Features.setWildCatch(CaptureTickets::acquireWithTicket);
        Features.setStarItem(StarItems::create);
        Features.setResearch(new Features.Research() {
            @Override public double raidCatchChance(UUID player, String speciesId, double base) { return FieldResearchRuntime.raidCatchChance(player, speciesId, base); }

            @Override public int familyLevel(UUID player, String speciesId) { return FieldResearchRuntime.familyLevel(player, speciesId); }

            @Override public boolean fullyResearched(UUID player, String speciesId) { return FieldResearchRuntime.fullyResearched(player, speciesId); }
        });

        FeatureEvents.RAID_WON.register(FieldResearchRuntime::raidWon);
        FeatureEvents.LAB_SEARCHED.register(FieldResearchRuntime::labSearched);
        FeatureEvents.PLACE_CHEST_OPENED.register(CharterMaterials::payPlaceChest);
        FeatureEvents.COLOSSUS_BEATEN.register(Trophies::won);
        FeatureEvents.METEOR_PAID.register((server, store, encounterId, size, player) -> {
            // three payments of their own: one that fails must not take the others with it
            try {
                AtlasPortals.payFirstCharter(server, store, player);
            } catch (RuntimeException failure) {                           // the next meteor tries again
                LOG.error("The first Charter of {} could not be paid", player, failure);
            }
            try {
                AtlasPortals.payCelestialCharter(server, store, encounterId, player);
            } catch (RuntimeException failure) {
                LOG.error("The Charter meteor {} dropped for {} could not be paid", encounterId, player, failure);
            }
            try {
                CharterMaterials.payCelestial(server, store, encounterId, size, player);
            } catch (RuntimeException failure) {
                LOG.error("The Charter materials meteor {} dropped for {} could not be paid", encounterId, player, failure);
            }
        });
    }
}
