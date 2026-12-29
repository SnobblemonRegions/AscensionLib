package com.ascensionlib.atlas;

import com.ascensionlib.wallet.ItemModelOverrides;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import org.joml.Quaternionf;

/**
 * The atlas and its gate as the pack's models (art/blockbench, made by tools/atlas_model.py and atlas_blockbench.py). Each model is one item
 * display, so that the parts that move in the design can move: a model cannot animate itself. The grey parts of the gate take the Charter's
 * colour as the item's dye.
 *
 * <p>A display is told where to be every few ticks and clients ease it there, so motion here is a function of the game time alone.
 */
public final class AtlasModels {
    /** GROW is still once open: the window swells to size as a portal forms. */
    public enum Motion { STILL, SPIN, ORBIT, BOB, SWIRL, GROW }

    /**
     * A model: where its middle sits from the middle of the block's floor (in blocks, the model's front towards +z), how it moves, whether it
     * is lit whatever the light around it, and whether it takes the Charter's colour.
     */
    public record Part(String name, float x, float y, float z, Motion motion, boolean glow, boolean tinted) {
        /** The pack's number for this part on a model facing {@code yaw}. */
        int model(float yaw) {
            boolean sideways = (Math.round(yaw / 90f) & 1) == 1;
            String shown = sideways && SIDED.contains(name) ? name + "_side" : name;
            return ItemModelOverrides.ATLAS_PART_FIRST_MODEL + ItemModelOverrides.ATLAS_PARTS.indexOf(shown);
        }

        public boolean moves() { return motion != Motion.STILL; }
    }

    /** The atlas itself. The offsets are the pivots of tools/atlas_model.py, in blocks. */
    public static final List<Part> DEVICE = List.of(
            new Part("atlas_isle", 0f, 0.5f, 0f, Motion.STILL, false, false),
            new Part("atlas_glow", 0f, 0.5f, 0f, Motion.STILL, true, false),
            new Part("atlas_water", 0f, 0.5f, 0f, Motion.STILL, false, false),
            new Part("atlas_lid", 0f, 27f / 16f, -1f / 16f, Motion.BOB, false, false),
            new Part("atlas_globe", 0f, 21.6f / 16f, 0f, Motion.SPIN, true, false),
            new Part("atlas_orbit", 0f, 21.6f / 16f, 0f, Motion.ORBIT, true, false),
            new Part("atlas_stars", 0f, 0.5f, 0f, Motion.BOB, true, false),
            new Part("atlas_beam", 0f, 0.5f, 0f, Motion.STILL, true, false));

    /** The gate a Charter opens. */
    static final List<Part> GATE = List.of(
            new Part("atlas_gate", 0f, 0.5f, 0f, Motion.STILL, false, false),
            new Part("atlas_gate_glow", 0f, 0.5f, 0f, Motion.STILL, true, true),
            new Part("atlas_gate_shards", 0f, 0.5f, 0f, Motion.BOB, true, true),
            new Part("atlas_gate_vortex", 0f, 1f, 0f, Motion.SWIRL, true, true),
            new Part("atlas_gate_window", 0f, 1f, 0f, Motion.GROW, true, false));

    /**
     * The parts with a painted Ball. The game lights faces looking east or west more dimly than north or south, so a Ball painted to read
     * round facing one way shows its voxel steps facing the other: each of these has a second picture, the model {@code <name>_side}.
     */
    static final List<String> SIDED = List.of("atlas_isle", "atlas_lid", "atlas_gate");

    private AtlasModels() {}

    /** The item a part's display holds, for a model facing {@code yaw}. */
    public static CompoundTag item(Part part, int rgb, float yaw) {
        var item = new CompoundTag();
        item.putString("id", "minecraft:" + ItemModelOverrides.ATLAS_PART_BASE);
        item.putInt("count", 1);
        var components = new CompoundTag();
        components.putInt("minecraft:custom_model_data", part.model(yaw));
        if (part.tinted()) {
            var dye = new CompoundTag();
            dye.putInt("rgb", dye(rgb));
            dye.putBoolean("show_in_tooltip", false);
            components.put("minecraft:dyed_color", dye);
        }
        item.put("components", components);
        return item;
    }

    /** A type's colour lifted towards white, so the dark types still glow. */
    static int dye(int rgb) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int channel = rgb >> shift & 255;
            out |= (channel + Math.round((255 - channel) * 0.22f)) << shift;
        }
        return out;
    }

    /**
     * Where a part is at {@code time}, at {@code scale}. Item displays draw their item turned half a turn
     * (DisplayRenderer.ItemDisplayRenderer), which the right rotation undoes, leaving the left one as the part's own movement.
     */
    public static CompoundTag transformation(Part part, long time, float scale) {
        var turn = new Quaternionf();
        float y = part.y();
        switch (part.motion()) {
            case SPIN -> turn.rotateY(angle(time, 240));
            // the orbit leans 22.5 degrees forward and turns against the globe
            case ORBIT -> turn.rotateX((float) Math.toRadians(22.5)).rotateY(-angle(time, 160));
            case SWIRL -> turn.rotateZ(-angle(time, 180));
            // the stars and shards rise as the lid sinks
            case BOB -> {
                boolean lid = part.name().endsWith("lid");
                y += (float) Math.sin(angle(time, 120) + (lid ? 0 : Math.PI)) * 0.6f / 16f;
                // the lid leans back; its model is upright, as its turned boxes have no second turn to give (tools/atlas_model.py)
                if (lid) turn.rotateX((float) Math.toRadians(-22.5));
            }
            default -> { }
        }
        var tag = new CompoundTag();
        tag.put("translation", floats(part.x(), y, part.z()));
        tag.put("scale", floats(scale, scale, scale));
        tag.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        tag.put("right_rotation", floats(0f, 1f, 0f, 0f));
        return tag;
    }

    private static float angle(long time, int period) {
        return (float) (Math.floorMod(time, (long) period) * Math.PI * 2 / period);
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }
}
