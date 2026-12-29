package com.ascensionlib.atlas;

import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Everything on an expedition that is used by standing on it: tracks, landmarks to chart, shrines, pads that launch, plates that open a bridge.
 * There is nothing to click and nothing for a client to send, so a site can only be used by the run's owner being there.
 */
final class ExpeditionSites {
    static final double RANGE = 2.5;
    /** How far off a site's small ring is drawn; its beam, if it has one, is seen from as far as the run allows. */
    private static final double RING = 40;

    static final class Site {
        final Vec3 at;
        /** The isle it is on, or null for a pad at a bridge. */
        final Place place;
        final ExpeditionMarks.Look look;
        final Runnable then;
        double range = RANGE;
        /** Ticks to stand there, and what the owner is told meanwhile. */
        int dwell;
        Supplier<String> prompt = () -> null;
        /** Goes after one use; one that stays must be stepped off before it works again. */
        boolean once = true, beam;
        /** Whether it is there at all just now. */
        BooleanSupplier open = () -> true;
        boolean done;
        int readyAt;
        private int held;
        private boolean armed = true;

        private Site(Vec3 at, Place place, ExpeditionMarks.Look look, Runnable then) {
            this.at = at;
            this.place = place;
            this.look = look;
            this.then = then;
        }

        Site dwell(int ticks, String prompt) { return dwell(ticks, () -> prompt); }

        Site dwell(int ticks, Supplier<String> prompt) {
            this.dwell = ticks;
            this.prompt = prompt;
            return this;
        }

        Site beam() { beam = true; return this; }

        Site stays() { once = false; return this; }

        Site when(BooleanSupplier open) { this.open = open; return this; }

        boolean live() { return !done && open.getAsBoolean(); }
    }

    private record Paint(BlockPos at, BlockState state, boolean floor) {}

    private final ExpeditionRun run;
    final List<Site> all = new ArrayList<>();
    private final ArrayDeque<Paint> paints = new ArrayDeque<>();

    ExpeditionSites(ExpeditionRun run) { this.run = run; }

    Site at(Place place, ExpeditionMarks.Look look, BlockState floor, Runnable then) {
        var at = place.at(run.camp);
        if (floor != null) floor(at, floor);
        return keep(new Site(at, place, look, then));
    }

    Site at(Vec3 at, ExpeditionMarks.Look look, BlockState floor, Runnable then) {
        if (floor != null) floor(at, floor);
        var site = keep(new Site(at, null, look, then));
        site.range = 1.6;
        return site;
    }

    private Site keep(Site site) {
        all.add(site);
        return site;
    }

    /** Marks the ground: the block stood on and the four beside it, where they are level with it. */
    void floor(Vec3 at, BlockState state) {
        var under = BlockPos.containing(at.x, at.y - 0.5, at.z);
        paints.add(new Paint(under, state, true));
        for (var way : Direction.Plane.HORIZONTAL) paints.add(new Paint(under.relative(way), state, true));
    }

    /** Sets a block once its chunk is loaded. */
    void set(BlockPos at, BlockState state) { paints.add(new Paint(at.immutable(), state, false)); }

    void tick(ServerLevel level, ServerPlayer player) {
        for (int i = Math.min(12, paints.size()); i > 0; i--) {
            var paint = paints.remove();
            if (!level.isLoaded(paint.at())) { paints.add(paint); continue; }
            // a floor is only ever laid over ground, and never where something stands on it
            if (paint.floor() && (!level.getBlockState(paint.at()).isCollisionShapeFullBlock(level, paint.at())
                    || !level.getBlockState(paint.at().above()).getCollisionShape(level, paint.at().above()).isEmpty())) continue;
            level.setBlock(paint.at(), paint.state(), AtlasExpedition.QUIET);
        }
        if (player == null || run.rides.riding() || run.busy(player)) return;
        Site chosen = null;
        for (var site : List.copyOf(all)) {
            double dx = player.getX() - site.at.x, dz = player.getZ() - site.at.z;
            boolean on = dx * dx + dz * dz <= site.range * site.range && Math.abs(player.getY() - site.at.y) <= 3;
            if (!on) site.armed = true;
            if (!on || !site.live()) site.held = 0;
            else if (site.armed && chosen == null) chosen = site;                      // one a tick is plenty
        }
        if (chosen == null) return;
        if (chosen.readyAt > run.ticks) {
            if (run.ticks % 5 == 0) run.hint("Ready in " + ((chosen.readyAt - run.ticks) / 20 + 1) + " s");
            return;
        }
        chosen.held++;
        var prompt = chosen.prompt.get();
        if (chosen.dwell > 0 && prompt != null && run.ticks % 4 == 0) run.hint(prompt + "  " + bar(chosen.held, chosen.dwell));
        if (chosen.held < chosen.dwell) return;
        chosen.held = 0;
        chosen.armed = false;
        if (chosen.once) chosen.done = true;
        chosen.then.run();
    }

    /** Someone was set down here: a pad they landed on waits until they have stepped off it, so that no ride leads straight into the next. */
    void settle(Vec3 at) {
        for (var site : all) if (!site.once && site.at.distanceToSqr(at) <= 16) {
            site.armed = false;
            site.held = 0;
        }
    }

    static String bar(int held, int dwell) {
        int full = Math.min(10, held * 10 / Math.max(1, dwell));
        return "\u25a0".repeat(full) + "\u25a1".repeat(10 - full);
    }

    /** Beams on what is to be found, and small rings on what can be used nearby; the nearest few only. */
    void marks(ServerLevel level, ServerPlayer player, boolean calm) {
        int beams = 0;
        var near = all.stream().filter(Site::live).sorted(java.util.Comparator.comparingDouble(s -> s.at.distanceToSqr(player.position()))).toList();
        for (var site : near) {
            double d = Math.sqrt(site.at.distanceToSqr(player.position()));
            if (site.beam && d <= run.sight() && beams++ < 5) ExpeditionMarks.beam(level, player, site.at, site.look, run.ticks, calm);
            else if (!site.beam && d <= RING && run.ticks % 8 == 0) ExpeditionMarks.ring(level, player, site.at, site.look, run.ticks, calm ? 4 : 8, 1.0);
            else if (d > RING && beams >= 5) break;
        }
    }
}
