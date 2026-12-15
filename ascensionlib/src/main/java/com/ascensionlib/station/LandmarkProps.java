package com.ascensionlib.station;

import com.ascensionlib.wallet.ItemModelOverrides;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * The model entities of a landmark (the sidecar's {@code props}): things a structure template cannot hold because they are not blocks. The Wishing Shrine's
 * Jirachi statue is the first: a Blockbench model after the anime Jirachi (tools/jirachi_art.py: white body, yellow star hood, flat flaps, teal wish strips) drawn by one scaled item display of a knowledge book with
 * {@link ItemModelOverrides#STATUE_MODEL}, floating over the plinth. When the server sends no resource pack the same spot gets a small statue of
 * vanilla block displays instead. Props belong to no station, so they are tagged apart from {@link StationDisplays} parts; building a landmark again
 * over itself removes the old ones first ({@link #clear}).
 */
final class LandmarkProps {
    static final String TAG = "ascensionlib_landmark_prop";

    /** A prop kind: its sidecar word, the size the model is drawn at (blocks per model block), how far it floats above its cell, and its vanilla fallback. */
    enum Prop {
        JIRACHI("jirachi", 5.5f, 1.2f, List.of(
                // the statue in vanilla blocks, about the model's proportions: a small white body on two stubby legs, a big white head under a yellow hood with a pointed top,
                // flat yellow flaps to the sides, big dark eyes and two teal strips
                new StationDisplays.Part("leg_l", "minecraft:smooth_quartz", -0.65f, 0f, -0.3f, 0.5f, 0.8f, 0.6f, false),
                new StationDisplays.Part("leg_r", "minecraft:smooth_quartz", 0.15f, 0f, -0.3f, 0.5f, 0.8f, 0.6f, false),
                new StationDisplays.Part("body_mid", "minecraft:quartz_block", -0.8f, 0.8f, -0.75f, 1.6f, 1.2f, 1.5f, false),
                new StationDisplays.Part("body_top", "minecraft:quartz_block", -0.7f, 2.0f, -0.65f, 1.4f, 0.6f, 1.3f, false),
                new StationDisplays.Part("head", "minecraft:quartz_block", -1.1f, 2.6f, -0.9f, 2.2f, 1.7f, 1.8f, false),
                new StationDisplays.Part("hood", "minecraft:yellow_concrete", -1.5f, 4.3f, -1.1f, 3.0f, 0.6f, 2.2f, false),
                new StationDisplays.Part("hood_l", "minecraft:yellow_concrete", -1.5f, 2.9f, -1.1f, 0.4f, 1.4f, 2.2f, false),
                new StationDisplays.Part("hood_r", "minecraft:yellow_concrete", 1.1f, 2.9f, -1.1f, 0.4f, 1.4f, 2.2f, false),
                new StationDisplays.Part("fin", "minecraft:yellow_concrete", -0.7f, 4.9f, -0.3f, 1.4f, 1.2f, 0.6f, false),
                new StationDisplays.Part("flap_l", "minecraft:yellow_concrete", -3.3f, 2.9f, -0.3f, 1.8f, 0.8f, 0.6f, false),
                new StationDisplays.Part("flap_r", "minecraft:yellow_concrete", 1.5f, 2.9f, -0.3f, 1.8f, 0.8f, 0.6f, false),
                new StationDisplays.Part("eye_l", "minecraft:black_concrete", -0.8f, 3.1f, 0.9f, 0.55f, 0.8f, 0.05f, false),
                new StationDisplays.Part("eye_r", "minecraft:black_concrete", 0.25f, 3.1f, 0.9f, 0.55f, 0.8f, 0.05f, false),
                new StationDisplays.Part("strip_l", "minecraft:cyan_concrete", -1.6f, 4.9f, -0.1f, 0.2f, 1.3f, 0.2f, false),
                new StationDisplays.Part("strip_r", "minecraft:cyan_concrete", 1.4f, 4.9f, -0.1f, 0.2f, 1.3f, 0.2f, false)));

        final String word;
        final float scale;
        final float lift;
        final List<StationDisplays.Part> parts;

        Prop(String word, float scale, float lift, List<StationDisplays.Part> parts) {
            this.word = word;
            this.scale = scale;
            this.lift = lift;
            this.parts = parts;
        }

        static Prop of(String word) {
            for (var p : values()) if (p.word.equals(word)) return p;
            return null;
        }
    }

    private LandmarkProps() {}

    static String siteTag(BlockPos pos) { return TAG + "_at." + pos.getX() + "." + pos.getY() + "." + pos.getZ(); }

    private static boolean packInstalled() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("polymer-resource-pack");
    }

    /** Removes the props inside {@code box} (a landmark being rebuilt over itself); how many displays went. */
    static int clear(ServerLevel level, BoundingBox box) {
        var area = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        var found = level.getEntitiesOfClass(Display.class, area, e -> e.getTags().contains(TAG));
        found.forEach(Entity::discard);
        return found.size();
    }

    /** Makes the prop stand over the cell {@code at}, turned {@code yaw} degrees (0 faces south). */
    static void place(ServerLevel level, BlockPos at, float yaw, Prop prop) {
        if (packInstalled()) spawnModel(level, at, yaw, prop);
        else for (var part : prop.parts) spawnBlock(level, at, yaw, prop, part);
    }

    private static CompoundTag base(BlockPos at, float yaw, String part) {
        var tag = new CompoundTag();
        var position = new ListTag();
        position.add(DoubleTag.valueOf(at.getX() + 0.5));
        position.add(DoubleTag.valueOf(at.getY()));
        position.add(DoubleTag.valueOf(at.getZ() + 0.5));
        tag.put("Pos", position);
        var rotation = new ListTag();
        rotation.add(FloatTag.valueOf(yaw));
        rotation.add(FloatTag.valueOf(0f));
        tag.put("Rotation", rotation);
        var tags = new ListTag();
        tags.add(StringTag.valueOf(TAG));
        tags.add(StringTag.valueOf(siteTag(at)));
        tags.add(StringTag.valueOf(TAG + "_part." + part));
        tag.put("Tags", tags);
        tag.putFloat("view_range", 2.5f);                       // a statue this tall is seen from the approach, far down the stairs
        return tag;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static CompoundTag transformation(float x, float y, float z, float sx, float sy, float sz, float angle) {
        var t = new CompoundTag();
        t.put("translation", floats(x, y, z));
        t.put("scale", floats(sx, sy, sz));
        float half = angle / 2;
        t.put("left_rotation", floats(0f, (float) Math.sin(half), 0f, (float) Math.cos(half)));
        t.put("right_rotation", floats(0f, 0f, 0f, 1f));
        return t;
    }

    private static CompoundTag light(int block, int sky) {
        var light = new CompoundTag();
        light.putInt("sky", sky);
        light.putInt("block", block);
        return light;
    }

    /**
     * The model, as StationDisplays draws a station's: the item shown with no display transform fills a block from its floor, item displays draw it turned
     * half a turn, so the transformation turns it back; here it is also scaled up and lifted so its floor floats {@code lift} blocks over the cell.
     */
    private static void spawnModel(ServerLevel level, BlockPos at, float yaw, Prop prop) {
        var tag = base(at, yaw, "model");
        var item = new CompoundTag();
        item.putString("id", "minecraft:" + ItemModelOverrides.STATUE_BASE);
        item.putInt("count", 1);
        var components = new CompoundTag();
        components.putInt("minecraft:custom_model_data", ItemModelOverrides.STATUE_MODEL);
        item.put("components", components);
        tag.put("item", item);
        tag.putString("item_display", "none");
        tag.put("transformation", transformation(0f, prop.lift + prop.scale * 0.5f, 0f, prop.scale, prop.scale, prop.scale, (float) Math.PI));
        tag.put("brightness", light(13, 12));                       // a pearl statue that does not go dark at night
        add(level, EntityType.ITEM_DISPLAY, tag);
    }

    private static void spawnBlock(ServerLevel level, BlockPos at, float yaw, Prop prop, StationDisplays.Part part) {
        var tag = base(at, yaw, part.name());
        var state = new CompoundTag();
        state.putString("Name", part.block());
        tag.put("block_state", state);
        tag.put("transformation", transformation(part.x(), prop.lift + part.y(), part.z(), part.sx(), part.sy(), part.sz(), 0f));
        if (part.glow()) tag.put("brightness", light(15, 15));
        add(level, EntityType.BLOCK_DISPLAY, tag);
    }

    private static void add(ServerLevel level, EntityType<?> type, CompoundTag tag) {
        Entity entity = type.create(level);
        if (entity == null) return;
        entity.load(tag);
        level.addFreshEntity(entity);
    }
}
