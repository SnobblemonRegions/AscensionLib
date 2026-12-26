package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionSites.Site;
import com.ascensionlib.atlas.HuntPanel.Row;
import com.ascensionlib.web.SeasonLink;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The second torn Charter's hunt: three tracks tell of the prize, the short way north is shut until its far side is reached by the long one, and
 * something crosses the sky once. Only the prize may be kept.
 */
final class TornHunt extends ExpeditionQuests.Quest {
    private final TornCharters.Trip trip;
    private final List<Site> signs = new ArrayList<>();
    private boolean open;
    private TornShadow shadow;

    TornHunt(TornCharters.Trip trip) {
        super(Contract.HUNT);
        this.trip = trip;
    }

    @Override int total() { return signs.size(); }

    @Override public String told() { return "Find " + signs.size() + " tracks (gold beams) to learn where the " + contract.prize + " hides."; }

    @Override public void rules(ExpeditionRun run) { run.spans.want(TornIsles.GATE, false); }

    @Override public void begin(ExpeditionRun run) {
        for (var name : TornIsles.AURORA.marks()) {
            var place = run.places.middle(TornIsles.isle(run, name));
            signs.add(run.sites.at(place, ExpeditionMarks.GOLD, ExpeditionQuests.b(Blocks.CHISELED_STONE_BRICKS), () -> read(run, place)).beam());
        }
        TornIsles.settle(run, this, trip, TornIsles.AURORA);
    }

    private void read(ExpeditionRun run, Place place) {
        var clue = switch (done) {
            case 0 -> "Its name starts with " + prize.name().charAt(0) + ".";
            case 1 -> "It went north, past the ridge.";
            default -> "It waits on " + prize.isle.name() + ". Follow the red beam.";
        };
        var at = place.at(run.camp);
        run.found(at, "Track " + (done + 1) + " of " + total() + ": " + clue);
        TornIsles.told(run, trip, "torn.landmark", at);
        step(run);
    }

    @Override public String shut(ExpeditionRun run, Bridge link) {
        return !open && link.equals(TornIsles.GATE) ? "This way is shut from the other side. There is a longer way round, past the lake." : null;
    }

    @Override public void entered(ExpeditionRun run, Placed isle) {
        if (open || !isle.island().equals(TornIsles.RIDGE)) return;
        open = true;
        run.spans.want(TornIsles.GATE, true);
        run.say("The short way back is open now.", ChatFormatting.AQUA);
        if (run.player() instanceof ServerPlayer player) {
            shadow = new TornShadow(player.serverLevel(), player.position(), run.camp.getY(), run.tag);
            SeasonLink.post(player, "torn.shape", SeasonLink.with("n", trip.number));
        }
    }

    @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (shadow != null && !shadow.tick()) shadow = null;
    }

    /** An aurora in the north. It points at nothing: the tracks do that. */
    @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
        super.marks(run, level, player, calm);
        if (run.ticks % 8 != 0) return;
        var from = player.position().add(-30, 24, -20);
        ExpeditionMarks.ribbon(level, player, from, from.add(60, 0, 0), 60, List.of(ExpeditionMarks.GREEN, ExpeditionMarks.TEAL, ExpeditionMarks.VIOLET));
    }

    @Override public void end(ExpeditionRun run, ServerPlayer player) {
        if (shadow != null) shadow.gone();
        shadow = null;
    }

    @Override void skip(ExpeditionRun run) {
        signs.stream().filter(s -> !s.done).findFirst().ifPresent(site -> {
            site.done = true;
            read(run, site.place);
        });
    }

    @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
        var near = nearest(player, signs);
        var out = new ArrayList<Row>();
        out.add(near == null ? done("Tracks", total() + " of " + total() + " found") : todo("Tracks", done + " of " + total() + " found"));
        if (near != null) out.add(next(ExpeditionRun.capital(near.place.name()), run.toward(player, near.at)));
        return out;
    }

    @Override Vec3 goal(ExpeditionRun run, Vec3 from) {
        return signs.stream().filter(s -> !s.done).map(s -> s.at).min(Comparator.comparingDouble(from::distanceToSqr)).orElse(prize.at);
    }
}
