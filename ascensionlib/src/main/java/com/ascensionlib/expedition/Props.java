package com.ascensionlib.expedition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Things only one player sees that blocks cannot show: a turned mirror, a beam of light. Each is a block display that is never added to the world, only sent, so
 * nothing of it is saved, ticked or left behind.
 */
final class Props {
    /**
     * A stretched and turned block.
     *
     * @param at   what it turns round
     * @param from its corner, seen from there, before it is turned
     * @param size along its own three axes
     * @param ease the ticks a change of it takes
     */
    record Shape(BlockState block, Vec3 at, Vector3f from, Vector3f size, Quaternionf turn, int ease) {
        /** A flat plate that faces this way: its middle at {@code at}, {@code roll} degrees round its own middle, {@code ahead} blocks before it. */
        static Shape plate(Block block, Vec3 at, Vec3 facing, float wide, float high, float thick, float roll, float ahead, int ease) {
            return new Shape(block.defaultBlockState(), at, new Vector3f(-wide / 2, -high / 2, ahead - thick / 2), new Vector3f(wide, high, thick), towards(facing).rotateZ((float) Math.toRadians(roll)), ease);
        }

        /** A straight bar from one point to another. */
        static Shape bar(Block block, Vec3 one, Vec3 other, float thick, int ease) {
            var way = other.subtract(one);
            return new Shape(block.defaultBlockState(), one, new Vector3f(-thick / 2, -thick / 2, 0), new Vector3f(thick, thick, (float) way.length()), towards(way), ease);
        }

        /** The turn that points south to {@code way} without tilting it sideways. */
        private static Quaternionf towards(Vec3 way) {
            var unit = way.normalize();
            return new Quaternionf().rotationYXZ((float) Math.atan2(unit.x, unit.z), (float) -Math.asin(Math.clamp(unit.y, -1, 1)), 0);
        }

        private CompoundTag tag() {
            var tag = new CompoundTag();
            var position = new ListTag();
            for (double value : new double[] {at.x, at.y, at.z}) position.add(DoubleTag.valueOf(value));
            tag.put("Pos", position);
            tag.put("block_state", NbtUtils.writeBlockState(block));
            var shift = turn.transform(new Vector3f(from));
            var transformation = new CompoundTag();
            transformation.put("translation", floats(shift.x, shift.y, shift.z));
            transformation.put("scale", floats(size.x, size.y, size.z));
            transformation.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
            transformation.put("right_rotation", floats(0, 0, 0, 1));
            tag.put("transformation", transformation);
            tag.putInt("interpolation_duration", ease);
            tag.putInt("start_interpolation", 0);
            tag.putFloat("view_range", 4);
            var light = new CompoundTag();
            light.putInt("sky", 15);
            light.putInt("block", 15);
            tag.put("brightness", light);
            return tag;
        }

        private static ListTag floats(float... values) {
            var list = new ListTag();
            for (float value : values) list.add(FloatTag.valueOf(value));
            return list;
        }
    }

    private record Shown(Shape shape, Display.BlockDisplay entity) {}

    private final Map<String, Shown> shown = new HashMap<>();
    private ServerPlayer player;

    /** Makes the player see exactly these, by name. What stays the same costs nothing; what changed eases into its new shape. */
    void show(ServerPlayer player, Map<String, Shape> wanted) {
        if (this.player != player) {                                      // a respawned player's game has forgotten them all
            clear();
            this.player = player;
        }
        var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
        var gone = shown.entrySet().stream().filter(entry -> !wanted.containsKey(entry.getKey()) || !wanted.get(entry.getKey()).at().equals(entry.getValue().shape().at())).map(Map.Entry::getKey).toList();
        if (!gone.isEmpty()) packets.add(new ClientboundRemoveEntitiesPacket(gone.stream().mapToInt(name -> shown.remove(name).entity().getId()).toArray()));
        wanted.forEach((name, shape) -> {
            var now = shown.get(name);
            if (now != null && now.shape().equals(shape)) return;
            var entity = now == null ? new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, player.level()) : now.entity();
            entity.load(shape.tag());
            var changed = entity.getEntityData().packDirty();
            if (now == null) packets.add(new ClientboundAddEntityPacket(entity.getId(), entity.getUUID(), shape.at().x, shape.at().y, shape.at().z, 0, 0, entity.getType(), 0, Vec3.ZERO, 0));
            if (changed != null) packets.add(new ClientboundSetEntityDataPacket(entity.getId(), changed));
            shown.put(name, new Shown(shape, entity));
        });
        if (!packets.isEmpty()) player.connection.send(new ClientboundBundlePacket(packets));
    }

    void clear() {
        if (player != null && !shown.isEmpty() && !player.hasDisconnected())
            player.connection.send(new ClientboundRemoveEntitiesPacket(shown.values().stream().mapToInt(prop -> prop.entity().getId()).toArray()));
        shown.clear();
    }
}
