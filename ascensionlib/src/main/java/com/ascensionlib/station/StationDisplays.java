package com.ascensionlib.station;

import com.ascensionlib.atlas.AtlasModels;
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
import net.minecraft.world.phys.AABB;

/**
 * What a station looks like: vanilla display entities around its barrier block (the Research Bench's approach, BenchDisplays), so every client draws it
 * with no resource pack. Each part is tagged with its station and its name; {@link #sync} finds the parts by tag, makes any that are missing, removes
 * duplicates and strays, and updates the label and the turning part. Idempotent: a chunk reload, a crash or a {@code /kill} heals on the next pass.
 */
final class StationDisplays {
    static final String TAG = "ascensionlib_station";
    private static final String SITE_PREFIX = "ascensionlib_station_at.";
    private static final String PART_PREFIX = "ascensionlib_station_part.";

    /** A fixed block part: its block, where it sits (from the block's centre, before the station's turn), its size, and whether it glows. */
    record Part(String name, String block, float x, float y, float z, float sx, float sy, float sz, boolean glow) {}

    /** A part that turns slowly above the station: an item drawn as a block, at a height and a size. */
    record Spin(String name, String item, float y, float scale) {}

    private StationDisplays() {}

    /**
     * Whether stations with a model are drawn with it: when Polymer's resource pack is installed, the pack carries AscensionLib's models
     * (wallet/PolymerPack), so the server's clients have them. Without Polymer the vanilla-block parts draw the station for everyone.
     * Switching either way heals on the next {@link #sync}: parts the current look does not use are removed.
     */
    static boolean modelled(Station kind) {
        return kind.modelled && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("polymer-resource-pack");
    }

    static String siteTag(BlockPos pos) { return SITE_PREFIX + pos.getX() + "." + pos.getY() + "." + pos.getZ(); }

    private static List<Display> parts(ServerLevel level, BlockPos pos) {
        String tag = siteTag(pos);
        return level.getEntitiesOfClass(Display.class, new AABB(pos).inflate(2), e -> e.getTags().contains(tag));
    }

    private static String partOf(Entity entity) {
        for (var t : entity.getTags()) if (t.startsWith(PART_PREFIX)) return t.substring(PART_PREFIX.length());
        return "";
    }

    /** Removes every part of the station at {@code pos}. */
    static void remove(ServerLevel level, BlockPos pos) {
        for (var e : parts(level, pos)) e.discard();
    }

    /** Makes the station at {@code pos} look as its kind does, with {@code label} above it (none when null). */
    static void sync(ServerLevel level, BlockPos pos, float yaw, Station kind, Component label, long gameTime) {
        var byPart = new HashMap<String, Display>();
        for (var e : parts(level, pos)) {
            String part = partOf(e);
            if (part.isEmpty() || byPart.containsKey(part)) e.discard();
            else byPart.put(part, e);
        }
        var known = new java.util.HashSet<String>();
        boolean modelled = modelled(kind);
        boolean pieced = modelled && !kind.pieces().isEmpty();
        if (pieced) {
            for (var piece : kind.pieces()) {
                known.add(piece.name());
                var display = byPart.get(piece.name());
                if (display == null) spawnPiece(level, pos, yaw, piece, gameTime);
                else if (piece.moves()) movePiece(display, piece, gameTime);
            }
        } else if (modelled) {
            known.add(MODEL);
            if (!byPart.containsKey(MODEL)) spawnModel(level, pos, yaw, kind, MODEL, kind.spec().model(), false);
            if (kind.glowModel() != 0) {
                known.add(GLOW);
                if (!byPart.containsKey(GLOW)) spawnModel(level, pos, yaw, kind, GLOW, kind.glowModel(), true);
            }
        } else {
            for (var part : kind.parts) {
                known.add(part.name());
                if (!byPart.containsKey(part.name())) spawnBlock(level, pos, yaw, part);
            }
        }
        if (kind.spin != null && !pieced) {
            known.add(kind.spin.name());
            float angle = (float) ((gameTime % 200L) / 200.0 * Math.PI * 2);
            var spin = byPart.get(kind.spin.name());
            if (spin == null) spawnSpin(level, pos, yaw, kind.spin, angle);
            else turn(spin, kind.spin, angle);
        }
        if (label != null) label(level, pos, kind, label, byPart.get("label"), known);
        // a part this kind no longer has (an older build's): remove it
        byPart.forEach((name, e) -> { if (!known.contains(name)) e.discard(); });
    }

    private static void label(ServerLevel level, BlockPos pos, Station kind, Component label, Display text, java.util.Set<String> known) {
        known.add("label");
        String json = Component.Serializer.toJson(label, level.registryAccess());
        float labelY = modelled(kind) ? kind.modelLabelY : kind.labelY;
        if (text == null) spawnLabel(level, pos, json, labelY);
        else {
            if (!saved(text).getString("text").equals(json)) setText(text, json);
            if (Math.abs(text.getY() - (pos.getY() + labelY)) > 1e-3) text.setPos(pos.getX() + 0.5, pos.getY() + labelY, pos.getZ() + 0.5);
        }
    }

    // ---- making parts from their saved form, so nothing here depends on private setters -------------------------------------------------------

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

    private static CompoundTag fullBright() {
        var light = new CompoundTag();
        light.putInt("sky", 15);
        light.putInt("block", 15);
        return light;
    }

    private static void spawnBlock(ServerLevel level, BlockPos pos, float yaw, Part part) {
        var tag = base(pos, yaw, 0, part.name());
        var state = new CompoundTag();
        state.putString("Name", part.block());
        tag.put("block_state", state);
        tag.put("transformation", transformation(part.x(), part.y(), part.z(), part.sx(), part.sy(), part.sz(), 0f));
        if (part.glow()) tag.put("brightness", fullBright());
        add(level, EntityType.BLOCK_DISPLAY, tag);
    }

    /** The name of the single part that draws a modelled station. */
    static final String MODEL = "model";
    /** The part that draws {@link Station#glowModel()}. */
    private static final String GLOW = "glow";

    /**
     * The station's own item, shown with no display transform: the model's 16 texels fill the block from its floor. Item displays draw their
     * item turned half a turn (DisplayRenderer.ItemDisplayRenderer), so the transformation turns it back, and the model's front (south) faces
     * the way the station does, like the block parts.
     */
    private static void spawnModel(ServerLevel level, BlockPos pos, float yaw, Station kind, String part, int model, boolean bright) {
        var spec = kind.spec();
        var tag = base(pos, yaw, 0, part);
        var item = new CompoundTag();
        item.putString("id", spec.baseItem());
        item.putInt("count", 1);
        var components = new CompoundTag();
        components.putInt("minecraft:custom_model_data", model);
        item.put("components", components);
        tag.put("item", item);
        tag.putString("item_display", "none");
        tag.put("transformation", transformation(0f, 0.5f, 0f, 1f, 1f, 1f, (float) Math.PI));
        if (bright) tag.put("brightness", fullBright());
        add(level, EntityType.ITEM_DISPLAY, tag);
    }

    private static void spawnPiece(ServerLevel level, BlockPos pos, float yaw, AtlasModels.Part piece, long gameTime) {
        var tag = base(pos, yaw, 0, piece.name());
        tag.put("item", AtlasModels.item(piece, 0, yaw));
        tag.putString("item_display", "none");
        tag.put("transformation", AtlasModels.transformation(piece, gameTime, 1f));
        if (piece.glow()) tag.put("brightness", fullBright());
        add(level, EntityType.ITEM_DISPLAY, tag);
    }

    /** Where a moving part should be a second from now, which clients ease into until then. */
    private static void movePiece(Display e, AtlasModels.Part piece, long gameTime) {
        var tag = saved(e);
        tag.put("transformation", AtlasModels.transformation(piece, gameTime + 20, 1f));
        tag.putInt("interpolation_duration", 21);
        tag.putInt("start_interpolation", 0);
        e.load(tag);
    }

    private static CompoundTag spinTransform(Spin spin, float angle) {
        return transformation(0f, spin.y(), 0f, spin.scale(), spin.scale(), spin.scale(), angle);
    }

    private static void spawnSpin(ServerLevel level, BlockPos pos, float yaw, Spin spin, float angle) {
        var tag = base(pos, yaw, 0, spin.name());
        var item = new CompoundTag();
        item.putString("id", spin.item());
        item.putInt("count", 1);
        tag.put("item", item);
        tag.putString("item_display", "fixed");
        tag.put("transformation", spinTransform(spin, angle));
        tag.putInt("interpolation_duration", 21);
        tag.put("brightness", fullBright());
        add(level, EntityType.ITEM_DISPLAY, tag);
    }

    private static void spawnLabel(ServerLevel level, BlockPos pos, String json, float y) {
        var tag = base(pos, 0f, y, "label");
        tag.putString("text", json);
        tag.putString("billboard", "center");
        tag.putString("alignment", "center");                                       // left out, the game logs an error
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

    private static CompoundTag saved(Entity e) { return e.saveWithoutId(new CompoundTag()); }

    /** A new turn for the spinning part, which clients ease into over the next second. */
    private static void turn(Display e, Spin spin, float angle) {
        var tag = saved(e);
        tag.put("transformation", spinTransform(spin, angle));
        tag.putInt("interpolation_duration", 21);
        tag.putInt("start_interpolation", 0);
        e.load(tag);
    }

    private static void setText(Display e, String json) {
        var tag = saved(e);
        tag.putString("text", json);
        e.load(tag);
    }
}
