package com.ascensionlib.atlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Something large and black that crosses the sky once, high over the isles, and is gone. Its parts carry the run's tag, so whatever a stop leaves
 * behind is discarded as it loads.
 */
final class TornShadow {
    private static final int LASTS = 280, STEP = 20, REACH = 90, HEIGHT = 58;
    /** Each part: how far behind the front, to the side, and its length, height and width. */
    private static final float[][] PARTS = {{0, 0, 8, 3, 6}, {7, 0, 20, 5, 9}, {26, 0, 12, 3, 5}, {37, 0, 5, 1, 12}, {10, 9, 9, 1, 8}, {10, -9, 9, 1, 8}};

    private final Vec3 from;
    private final List<Display> parts = new ArrayList<>();
    private int age;

    /** Over the isles north of {@code watcher}, who looks that way. */
    TornShadow(ServerLevel level, Vec3 watcher, double floor, String tag) {
        from = new Vec3(watcher.x - REACH, floor + HEIGHT, watcher.z - 45);
        for (var part : PARTS) {
            var display = EntityType.BLOCK_DISPLAY.create(level);
            if (display == null) continue;
            var nbt = new CompoundTag();
            nbt.put("block_state", NbtUtils.writeBlockState(Blocks.BLACK_CONCRETE.defaultBlockState()));
            var shape = new CompoundTag();
            shape.put("translation", floats(-part[0] - part[2], -part[3] / 2, part[1] - part[4] / 2));
            shape.put("scale", floats(part[2], part[3], part[4]));
            shape.put("left_rotation", floats(0, 0, 0, 1));
            shape.put("right_rotation", floats(0, 0, 0, 1));
            nbt.put("transformation", shape);
            nbt.putInt("teleport_duration", STEP);
            nbt.putFloat("view_range", 5f);
            var dark = new CompoundTag();
            dark.putInt("sky", 0);
            dark.putInt("block", 0);
            nbt.put("brightness", dark);
            display.load(nbt);
            display.setPos(from);
            display.addTag(tag);
            if (level.addFreshEntity(display)) parts.add(display);
        }
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float value : values) list.add(FloatTag.valueOf(value));
        return list;
    }

    /** Once a tick; false when it has gone. */
    boolean tick() {
        if (++age >= LASTS) { gone(); return false; }
        if (age % STEP == 5) for (var part : parts) part.setPos(from.x + 2.0 * REACH * (age + STEP) / LASTS, from.y, from.z);
        return true;
    }

    void gone() {
        parts.forEach(Display::discard);
        parts.clear();
    }
}
