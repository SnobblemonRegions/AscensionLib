package com.ascensionlib.atlas;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.UUID;

/**
 * A way home beside the owner once the contract is over, won or lost, so that nobody walks the whole map back. Only the owner sees it, it is never
 * saved, and stepping through is the same as taking the ring at the camp. They may also stay: it waits for as long as the run goes on.
 */
final class ExpeditionGate {
    private static final int[] AWAY = {3, 4, 2, 5}, HEIGHTS = {0, 1, -1, 2, -2};

    private final ExpeditionRun run;
    private final String id = "home_beside_" + UUID.randomUUID();        // "home": the sweep of stray portals leaves it alone
    private BlockPos spot;
    private Direction facing;
    /** Set once the owner has been outside it, so that it never takes someone it opened around. */
    private boolean armed;
    /** From farther off nobody sees its window turn. */
    private static final double SEEN = 96;

    ExpeditionGate(ExpeditionRun run) { this.run = run; }

    /** True when the owner has stepped through. */
    boolean tick(ServerLevel level, ServerPlayer player) {
        if (run.outcome == HuntPanel.Outcome.HUNTING) return false;
        if (spot == null) {
            if (run.ticks % 10 == 0 && player.onGround() && !run.busy(player) && !run.rides.riding() && run.spans.under(player) == null) open(level, player);
            return false;
        }
        if (run.ticks % 20 == 0 && level.isPositionEntityTicking(spot) && AtlasDisplays.missing(level, spot, id)) draw(level);
        if (run.ticks % 10 == 0 && level.isLoaded(spot) && player.blockPosition().closerThan(spot, SEEN)) AtlasDisplays.animate(level, spot, id, 10);
        boolean inside = Math.abs(player.getX() - (spot.getX() + 0.5)) < 0.45 && Math.abs(player.getZ() - (spot.getZ() + 0.5)) < 0.45
                && player.getY() >= spot.getY() - 0.2 && player.getY() < spot.getY() + 1;
        if (!inside) armed = true;
        return inside && armed && !player.isPassenger() && run.goingHome(player);
    }

    void close(ServerLevel level) {
        if (spot != null && level != null && level.isLoaded(spot)) AtlasDisplays.remove(level, spot, id);
        spot = null;
    }

    private void open(ServerLevel level, ServerPlayer player) {
        int look = Math.round(player.getYRot() / 45f);
        for (int away : AWAY)
            for (int turn : new int[] {0, 1, -1, 2, -2, 3, -3, 4}) {
                double angle = Math.toRadians((look + turn) * 45);
                int dx = Mth.floor(-Math.sin(angle) * away + 0.5), dz = Mth.floor(Math.cos(angle) * away + 0.5);
                for (int up : HEIGHTS) {
                    var at = player.blockPosition().offset(dx, up, dz);
                    var faces = Direction.getNearest(-dx, 0, -dz);
                    if (!fits(level, at, faces)) continue;
                    spot = at;
                    facing = faces;
                    draw(level);
                    int more = run.about().isEmpty() ? 0 : run.catches.limit() - run.catches.caught();
                    run.say((more > 0 ? "You have " + more + (more == 1 ? " catch" : " catches") + " left. " : "") + "A way home stands beside you. Step through when you are ready.", ChatFormatting.AQUA);
                    run.sound(SoundEvents.END_PORTAL_FRAME_FILL, 0.8f);
                    return;
                }
            }
    }

    /** On an isle, on firm ground, with room for the gate's two blocks of width, and clear of anything to be found. */
    private boolean fits(ServerLevel level, BlockPos at, Direction faces) {
        if (run.places.under(at.getX() + 0.5 - run.camp.getX(), at.getZ() + 0.5 - run.camp.getZ()) == null) return false;
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        if (!AtlasPortals.room(level, at) || !AtlasPortals.room(level, at.relative(faces.getClockWise())) || !AtlasPortals.room(level, at.relative(faces.getCounterClockWise())))
            return false;
        return run.sites.all.stream().noneMatch(site -> !site.done && site.at.distanceToSqr(at.getCenter()) < 16);
    }

    private void draw(ServerLevel level) {
        AtlasDisplays.portal(level, spot, facing, AtlasDisplays.HOME, Component.literal("Way home").withColor(AtlasDisplays.HOME.rgb()), id, run.owner);
    }
}
