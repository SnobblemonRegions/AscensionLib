package com.ascensionlib.atlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Carries the run's owner from one place to another: they sit on a display entity that follows a path worked out beforehand, which clients draw
 * smoothly, so nothing depends on how a client moves. Whatever interrupts it (a sneak, a full stop, the entity gone), they are set down at the end of
 * the path, never in the air.
 */
final class ExpeditionRides {
    private final ExpeditionRun run;
    private Display carrier;
    private List<Vec3> path = List.of();
    private Vec3 end;
    private int step;

    ExpeditionRides(ExpeditionRun run) { this.run = run; }

    boolean riding() { return end != null; }

    /** A leap: up and over, {@code rise} blocks above the higher end. */
    static List<Vec3> arc(Vec3 from, Vec3 to, double rise, double speed) {
        double flat = Math.hypot(to.x - from.x, to.z - from.z);
        int n = Math.max(10, (int) Math.ceil((flat + rise) / speed));
        double top = Math.max(from.y, to.y) + rise;
        // the height is a parabola through both ends and the top
        var out = new ArrayList<Vec3>();
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n, lift = 4 * t * (1 - t);
            double straight = from.y + (to.y - from.y) * t;
            out.add(new Vec3(from.x + (to.x - from.x) * t, straight + lift * (top - (from.y + to.y) / 2), from.z + (to.z - from.z) * t));
        }
        return out;
    }

    /** Along a line of corners, {@code rise} blocks above them, setting off and arriving on the ground. */
    static List<Vec3> line(List<Vec3> corners, double rise, double speed) {
        var out = new ArrayList<Vec3>();
        double total = 0, gone = 0;
        for (int i = 1; i < corners.size(); i++) total += corners.get(i).distanceTo(corners.get(i - 1));
        for (int i = 1; i < corners.size(); i++) {
            Vec3 a = corners.get(i - 1), b = corners.get(i);
            double length = a.distanceTo(b);
            int n = Math.max(1, (int) Math.ceil(length / speed));
            for (int s = 1; s <= n; s++) {
                double at = gone + length * s / n, ease = Math.min(1, Math.min(at, total - at) / 6);
                out.add(a.lerp(b, s / (double) n).add(0, rise * ease, 0));
            }
            gone += length;
        }
        return out;
    }

    /** {@code platform} is what they are seen to ride on, or null for nothing. */
    void go(ServerLevel level, ServerPlayer player, List<Vec3> way, BlockState platform, SoundEvent sound) {
        if (riding() || way.isEmpty()) return;
        if (player.isPassenger()) player.stopRiding();
        end = way.get(way.size() - 1);
        path = way;
        step = 0;
        carrier = display(level, player.position(), platform);
        if (carrier == null || !player.startRiding(carrier, true)) finish(level, player);
        else level.playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, 1f);
    }

    /** Straight there: a ring, a pad or a door. */
    void step(ServerLevel level, ServerPlayer player, Vec3 to) {
        if (riding()) return;
        ExpeditionMarks.puff(level, player, player.position());
        end = to;
        finish(level, player);
        ExpeditionMarks.burst(level, player, to);
        level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    void tick(ServerLevel level, ServerPlayer player) {
        if (!riding()) return;
        if (player == null) { stop(); return; }                                       // gone from the world: they arrive again at the camp
        if (step >= path.size() || carrier == null || carrier.isRemoved() || player.getVehicle() != carrier) { finish(level, player); return; }
        var at = path.get(step++);
        carrier.setPos(at.x, at.y, at.z);
    }

    private void finish(ServerLevel level, ServerPlayer player) {
        var to = end;
        stop();
        player.stopRiding();
        player.teleportTo(level, to.x, to.y + 0.1, to.z, java.util.Set.of(), player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.fallDistance = 0;
        run.sites.settle(to);
    }

    /** Ends a ride where it is; the rider is somebody else's to place. */
    void stop() {
        if (carrier != null) carrier.discard();
        carrier = null;
        end = null;
        path = List.of();
    }

    /** A block display wearing the run's tag, so one left behind goes as it loads, like a wild of an old run. */
    Display display(ServerLevel level, Vec3 at, BlockState block) {
        var display = EntityType.BLOCK_DISPLAY.create(level);
        if (display == null) return null;
        var tag = display.saveWithoutId(new CompoundTag());
        if (block != null) tag.put("block_state", NbtUtils.writeBlockState(block));
        var shape = new CompoundTag();
        shape.put("translation", floats(-1.25f, -0.35f, -1.25f));
        shape.put("scale", floats(2.5f, 0.3f, 2.5f));
        shape.put("left_rotation", floats(0f, 0f, 0f, 1f));
        shape.put("right_rotation", floats(0f, 0f, 0f, 1f));
        tag.put("transformation", shape);
        tag.putInt("teleport_duration", 2);
        display.load(tag);
        display.setPos(at.x, at.y, at.z);
        display.addTag(run.tag);
        return level.addFreshEntity(display) ? display : null;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }
}
