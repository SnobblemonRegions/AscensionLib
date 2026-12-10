package com.ascensionlib.research;

import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * What a Research Bench looks like: vanilla display entities around the barrier block, so every client draws it with no resource pack. A steel
 * base and plate, a glass capsule with a pink cap, a status lamp on the front, the studied Pokemon turning slowly inside the capsule (Cobblemon's
 * own model item), and a label above. Each part is tagged with its Bench and its name; {@link #sync} finds the parts by tag, makes any that are
 * missing, removes duplicates and updates what changed. It is idempotent, so a chunk reload, a crash or a {@code /kill} heals on the next pass.
 */
final class BenchDisplays {
    static final String TAG = "ascensionlib_bench";
    private static final String SITE_PREFIX = "ascensionlib_bench_at.";
    private static final String PART_PREFIX = "ascensionlib_bench_part.";

    /** What the lamp shows. */
    enum Lamp {
        EMPTY("minecraft:polished_blackstone"), STUDYING("minecraft:ochre_froglight"), READY("minecraft:verdant_froglight");

        final String block;

        Lamp(String block) { this.block = block; }
    }

    /** What a Bench should show right now. */
    record Look(Lamp lamp, ItemStack pokemon, Component label) {}

    /** A fixed block part: its block, where it sits (from the block's centre, before the Bench's turn) and its size. */
    private record Part(String name, String block, float x, float y, float z, float sx, float sy, float sz) {}

    private static final List<Part> PARTS = List.of(
            new Part("base", "minecraft:polished_deepslate", -0.46f, 0f, -0.46f, 0.92f, 0.30f, 0.92f),
            new Part("plate", "minecraft:smooth_quartz", -0.42f, 0.30f, -0.42f, 0.84f, 0.05f, 0.84f),
            new Part("capsule", "minecraft:light_blue_stained_glass", -0.31f, 0.35f, -0.31f, 0.62f, 0.52f, 0.62f),
            new Part("cap", "minecraft:pink_concrete", -0.17f, 0.87f, -0.17f, 0.34f, 0.07f, 0.34f),
            new Part("vent", "minecraft:smooth_quartz", -0.06f, 0.94f, -0.06f, 0.12f, 0.04f, 0.12f));

    private BenchDisplays() {}

    static String siteTag(BlockPos pos) { return SITE_PREFIX + pos.getX() + "." + pos.getY() + "." + pos.getZ(); }

    private static List<Display> parts(ServerLevel level, BlockPos pos) {
        String tag = siteTag(pos);
        return level.getEntitiesOfClass(Display.class, new AABB(pos).inflate(2), e -> e.getTags().contains(tag));
    }

    private static String partOf(Entity entity) {
        for (var t : entity.getTags()) if (t.startsWith(PART_PREFIX)) return t.substring(PART_PREFIX.length());
        return "";
    }

    /** Removes every part of the Bench at {@code pos}. */
    static void remove(ServerLevel level, BlockPos pos) {
        for (var e : parts(level, pos)) e.discard();
    }

    /** Makes the Bench at {@code pos} look like {@code look}: creates missing parts, drops duplicates, updates the lamp, Pokemon and label. */
    static void sync(ServerLevel level, BlockPos pos, float yaw, Look look, long gameTime) {
        var byPart = new HashMap<String, Display>();
        for (var e : parts(level, pos)) {
            String part = partOf(e);
            if (part.isEmpty() || byPart.containsKey(part)) e.discard();                       // a duplicate or a stray: keep one of each
            else byPart.put(part, e);
        }
        for (var part : PARTS) if (!byPart.containsKey(part.name)) spawnBlock(level, pos, yaw, part.name, part.block, part.x, part.y, part.z, part.sx, part.sy, part.sz);
        // the lamp: a small glowing panel on the front face, recoloured by state
        var lamp = byPart.get("lamp");
        if (lamp == null) spawnBlock(level, pos, yaw, "lamp", look.lamp().block, -0.07f, 0.10f, 0.455f, 0.14f, 0.10f, 0.02f);
        else if (!blockOf(lamp).equals(look.lamp().block)) setBlock(lamp, look.lamp().block);
        // the Pokemon: turning slowly; replaced when the picture changes, removed when the capsule is empty
        var mon = byPart.get("pokemon");
        if (look.pokemon().isEmpty()) {
            if (mon != null) mon.discard();
        } else {
            float angle = (float) ((gameTime % 400L) / 400.0 * Math.PI * 2);
            if (mon == null || !ItemStack.isSameItemSameComponents(itemOf(level, mon), look.pokemon())) {
                if (mon != null) mon.discard();
                spawnPokemon(level, pos, yaw, look.pokemon(), angle);
            } else {
                turn(mon, angle);
            }
        }
        // the label above, facing whoever looks at it
        var label = byPart.get("label");
        String json = Component.Serializer.toJson(look.label(), level.registryAccess());
        if (label == null) spawnLabel(level, pos, json);
        else if (!textOf(label).equals(json)) setText(label, json);
    }

    // ---- making parts: vanilla display entities are built from their saved form, so nothing here depends on private setters ------------------

    private static CompoundTag base(BlockPos pos, float yaw, double dy, String part) {
        var tag = new CompoundTag();
        var position = new ListTag();
        position.add(DoubleTag.valueOf(pos.getX() + 0.5));
        position.add(DoubleTag.valueOf(pos.getY() + dy));
        position.add(DoubleTag.valueOf(pos.getZ() + 0.5));
        tag.put("Pos", position);
        var rotation = new ListTag();
        rotation.add(FloatTag.valueOf(yaw));
        rotation.add(FloatTag.valueOf(0f));
        tag.put("Rotation", rotation);
        var tags = new ListTag();
        tags.add(StringTag.valueOf(TAG));
        tags.add(StringTag.valueOf(siteTag(pos)));
        tags.add(StringTag.valueOf(PART_PREFIX + part));
        tag.put("Tags", tags);
        tag.putFloat("view_range", 0.75f);
        return tag;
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

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static void spawnBlock(ServerLevel level, BlockPos pos, float yaw, String part, String block, float x, float y, float z, float sx, float sy, float sz) {
        var tag = base(pos, yaw, 0, part);
        var state = new CompoundTag();
        state.putString("Name", block);
        tag.put("block_state", state);
        tag.put("transformation", transformation(x, y, z, sx, sy, sz, 0f));
        if (part.equals("lamp")) {
            var light = new CompoundTag();
            light.putInt("sky", 15);
            light.putInt("block", 15);
            tag.put("brightness", light);
        }
        add(level, EntityType.BLOCK_DISPLAY, tag);
    }

    private static void spawnPokemon(ServerLevel level, BlockPos pos, float yaw, ItemStack picture, float angle) {
        var tag = base(pos, yaw, 0, "pokemon");
        tag.put("item", picture.save(level.registryAccess()));
        tag.putString("item_display", "fixed");
        tag.put("transformation", transformation(0f, 0.58f, 0f, 0.42f, 0.42f, 0.42f, angle));
        tag.putInt("interpolation_duration", 21);
        add(level, EntityType.ITEM_DISPLAY, tag);
    }

    private static void spawnLabel(ServerLevel level, BlockPos pos, String json) {
        var tag = base(pos, 0f, 1.25, "label");
        tag.putString("text", json);
        tag.putString("billboard", "center");
        tag.putInt("background", 0x55000000);
        tag.putInt("line_width", 160);
        tag.putFloat("view_range", 0.4f);
        add(level, EntityType.TEXT_DISPLAY, tag);
    }

    private static void add(ServerLevel level, EntityType<?> type, CompoundTag tag) {
        Entity entity = type.create(level);
        if (entity == null) return;
        entity.load(tag);
        level.addFreshEntity(entity);
    }

    // ---- updating parts in place ---------------------------------------------------------------------------------------------------------------

    private static CompoundTag saved(Entity e) { return e.saveWithoutId(new CompoundTag()); }

    private static String blockOf(Display e) { return saved(e).getCompound("block_state").getString("Name"); }

    private static void setBlock(Display e, String block) {
        var tag = saved(e);
        var state = new CompoundTag();
        state.putString("Name", block);
        tag.put("block_state", state);
        e.load(tag);
    }

    private static ItemStack itemOf(ServerLevel level, Display e) {
        var tag = saved(e);
        return tag.contains("item") ? ItemStack.parseOptional(level.registryAccess(), tag.getCompound("item")) : ItemStack.EMPTY;
    }

    /** A new turn for the Pokemon, which clients ease into over the next second. */
    private static void turn(Display e, float angle) {
        var tag = saved(e);
        tag.put("transformation", transformation(0f, 0.58f, 0f, 0.42f, 0.42f, 0.42f, angle));
        tag.putInt("interpolation_duration", 21);
        tag.putInt("start_interpolation", 0);
        e.load(tag);
    }

    private static String textOf(Display e) { return saved(e).getString("text"); }

    private static void setText(Display e, String json) {
        var tag = saved(e);
        tag.putString("text", json);
        e.load(tag);
    }
}
