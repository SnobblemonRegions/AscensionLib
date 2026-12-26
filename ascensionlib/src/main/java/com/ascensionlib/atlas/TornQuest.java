package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionSites.Site;
import com.ascensionlib.atlas.HuntPanel.Row;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The first torn Charter's small survey: three landmarks, then the prize by the great tree. Who is there was rolled long before ({@link TornCharters}). */
final class TornQuest extends ExpeditionQuests.Quest {
    private final TornCharters.Trip trip;
    private final List<Site> points = new ArrayList<>();
    private boolean found;

    TornQuest(TornCharters.Trip trip) {
        super(Contract.SURVEY);
        this.trip = trip;
    }

    @Override int total() { return points.size(); }

    @Override public String told() { return "Stand a moment at " + points.size() + " landmarks (gold beams). Then the " + contract.prize + " shows itself."; }

    @Override public void begin(ExpeditionRun run) {
        for (var name : TornIsles.ORCHARD.marks()) {
            var place = run.places.middle(TornIsles.isle(run, name));
            points.add(run.sites.at(place, ExpeditionMarks.GOLD, ExpeditionQuests.b(Blocks.CHISELED_QUARTZ_BLOCK), () -> chart(run, place)).beam().dwell(50, "Charting"));
        }
        TornIsles.settle(run, this, trip, TornIsles.ORCHARD);
    }

    private void chart(ExpeditionRun run, Place place) {
        var at = place.at(run.camp);
        run.found(at, ExpeditionRun.capital(place.name()) + " is charted, " + (done + 1) + " of " + total() + ".");
        TornIsles.told(run, trip, "torn.landmark", at);
        step(run);
        if (done >= total()) run.say("The map is whole. The " + contract.prize + " is on " + prize.isle.name() + ".", ChatFormatting.AQUA);
    }

    @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (found || player == null || run.ticks % 10 != 0 || !player.onGround()) return;
        double dx = player.getX() - run.camp.getX() - 0.5 - TornIsles.BEHIND_X, dz = player.getZ() - run.camp.getZ() - 0.5 - TornIsles.BEHIND_Z;
        if (dx * dx + dz * dz > TornIsles.FINDS * TornIsles.FINDS) return;
        found = true;
        ExpeditionRumors.open(run, TornIsles.SECRET, "There is something behind the great tree.");
    }

    @Override void skip(ExpeditionRun run) {
        points.stream().filter(s -> !s.done).findFirst().ifPresent(site -> {
            site.done = true;
            chart(run, site.place);
        });
    }

    @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
        var near = nearest(player, points);
        var out = new ArrayList<Row>();
        out.add(near == null ? done("Landmarks", total() + " of " + total() + " charted") : todo("Landmarks", done + " of " + total() + " charted"));
        if (near != null) out.add(next(ExpeditionRun.capital(near.place.name()), run.toward(player, near.at)));
        return out;
    }

    @Override Vec3 goal(ExpeditionRun run, Vec3 from) {
        return points.stream().filter(s -> !s.done).map(s -> s.at).min(Comparator.comparingDouble(from::distanceToSqr)).orElse(prize.at);
    }
}
