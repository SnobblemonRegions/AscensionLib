package com.ascensionlib.atlas;

import com.ascensionlib.wallet.ItemModelOverrides;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Something large and black that crosses the sky once, high over the isles, and is gone: a soft outline on slowly beating wings, three flat pictures
 * of the pack (art/sky_shape). They carry the run's tag, so whatever a stop leaves behind is discarded as it loads.
 */
final class TornShadow {
    static final int LASTS = 280, STEP = 10;
    private static final int REACH = 62, NORTH = 70, HEIGHT = 48, LEAN = 55, BEAT = 100;
    /** How wide the picture is in blocks (the wings span about three quarters of it), and where on it a wing meets the body, from the middle. */
    static final float SIZE = 44f, SHOULDER = SIZE / 8f;

    private final Vec3 from;
    private final List<Display> parts = new ArrayList<>();
    private int age;

    /** Over the isles north of {@code watcher}, who looks that way: far and low enough that the whole bird is seen, and near enough for six chunks of sight. */
    TornShadow(ServerLevel level, Vec3 watcher, double floor, String tag) {
        from = new Vec3(watcher.x - REACH, floor + HEIGHT, watcher.z - NORTH);
        for (int i = 0; i < ItemModelOverrides.SKY_SHAPE.size(); i++) {
            var display = EntityType.ITEM_DISPLAY.create(level);
            if (display == null) continue;
            var components = new CompoundTag();
            components.putInt("minecraft:custom_model_data", ItemModelOverrides.SKY_FIRST_MODEL + i);
            var item = new CompoundTag();
            item.putString("id", "minecraft:" + ItemModelOverrides.ATLAS_PART_BASE);
            item.putInt("count", 1);
            item.put("components", components);
            var nbt = new CompoundTag();
            nbt.put("item", item);
            nbt.put("transformation", pose(side(i), 0));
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
        if (parts.size() < ItemModelOverrides.SKY_SHAPE.size()) gone();             // all of it or none
    }

    /** The body, the left wing, the right wing. */
    private static int side(int part) { return part == 0 ? 0 : part == 1 ? -1 : 1; }

    /** How far a wing is raised at {@code age}, in degrees. */
    static float raised(int age) { return 6 + 20 * (float) Math.sin(Math.PI * 2 * age / BEAT); }

    /** The turn of one part: it flies east with its wings swept back (the foot of the picture leads), its underside leaning well over to the watcher, or it would be seen from the edge. */
    static Quaternionf turn(int side, int age) {
        return new Quaternionf().rotateX((float) Math.toRadians(-LEAN)).rotateY((float) (Math.PI / 2)).rotateZ((float) Math.toRadians(side * raised(age)));
    }

    /** What keeps a turned wing at its shoulder. */
    static Vector3f shift(int side, int age) {
        var shoulder = new Vector3f(side * SHOULDER, 0, 0);
        return turn(0, age).transform(new Vector3f(shoulder)).sub(turn(side, age).transform(shoulder));
    }

    private static CompoundTag pose(int side, int age) {
        var turn = turn(side, age);
        var shift = shift(side, age);
        var out = new CompoundTag();
        out.put("translation", floats(shift.x, shift.y, shift.z));
        out.put("scale", floats(SIZE, SIZE, SIZE));
        out.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        out.put("right_rotation", floats(0, 1, 0, 0));                              // undoes the half turn every item display is drawn with
        return out;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float value : values) list.add(FloatTag.valueOf(value));
        return list;
    }

    /** Once a tick; false when it has gone. */
    boolean tick() {
        if (++age >= LASTS) { gone(); return false; }
        if (age % STEP != 5) return true;                                           // the client eases each step until the next
        double x = from.x + 2.0 * REACH * (age + STEP) / LASTS;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            var tag = part.saveWithoutId(new CompoundTag());
            tag.put("transformation", pose(side(i), age + STEP));
            tag.putInt("interpolation_duration", STEP);
            tag.putInt("start_interpolation", 0);
            part.load(tag);
            part.setPos(x, from.y, from.z);
        }
        return true;
    }

    void gone() {
        parts.forEach(Display::discard);
        parts.clear();
    }
}
