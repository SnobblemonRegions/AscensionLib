package com.ascensionlib.atlas;

import com.cobbleascend.domain.Rules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;

/**
 * The atlas portal as display entities, with a name over it. When the server sends the resource pack it is the carved stone gate
 * ({@link AtlasModels#GATE}), two blocks wide, its window and runes in the Charter's colour; without it, an upright brass ring of vanilla
 * blocks with a pane of coloured glass. Every part carries {@link #TAG}; a standing portal's parts also carry its id, so a part left by a
 * crash can be told apart.
 */
final class AtlasDisplays {
    static final String TAG = "ascensionlib_atlas_portal";
    static final String ID_PREFIX = "ascensionlib_atlas_id.";
    private static final String PART_PREFIX = "ascensionlib_atlas_part.";

    /** A type's colour, for the pane's glass and the sparks. Keep in step with the page art (Snobblemon GUI tools/atlas_art.py). */
    record Look(int rgb, String glass) {}

    private static final Look[] LOOKS = {
            new Look(0xA8A77A, "light_gray"), new Look(0xF08030, "orange"), new Look(0x4F86EE, "blue"), new Look(0xF8D030, "yellow"),
            new Look(0x78C850, "lime"), new Look(0x8FD6D6, "light_blue"), new Look(0xC03028, "red"), new Look(0xA040A0, "purple"),
            new Look(0xD8B45C, "brown"), new Look(0xA890F0, "light_blue"), new Look(0xF85888, "pink"), new Look(0xA8B820, "green"),
            new Look(0xB8A038, "brown"), new Look(0x705898, "purple"), new Look(0x7038F8, "blue"), new Look(0x705848, "gray"),
            new Look(0xB8B8D0, "white"), new Look(0xEE99AC, "magenta")};
    private static final java.util.List<String> ORDER = java.util.List.of("normal", "fire", "water", "electric", "grass", "ice", "fighting",
            "poison", "ground", "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy");
    /** The way home from an island has no type. */
    static final Look HOME = new Look(0xFFD36B, "yellow");

    static {
        if (!new java.util.HashSet<>(ORDER).equals(new java.util.HashSet<>(Rules.TYPES)))
            throw new IllegalStateException("The atlas has no colour for every type");
    }

    private AtlasDisplays() {}

    static Look look(String type) {
        int i = ORDER.indexOf(type);
        return i < 0 ? HOME : LOOKS[i];
    }

    /**
     * Spawns a portal standing on the floor of {@code spot}, its front facing {@code facing}. {@code id} marks the parts of one portal.
     */
    static void portal(ServerLevel level, BlockPos spot, Direction facing, Look look, Component label, String id) {
        portal(level, spot, facing, look, label, id, null);
    }

    /** As above, but only {@code viewer} sees it, and it is never saved: any number can stand in one place, each its owner's own. */
    static void portal(ServerLevel level, BlockPos spot, Direction facing, Look look, Component label, String id, java.util.UUID viewer) {
        float yaw = facing.toYRot();
        if (modelled()) gate(level, spot, yaw, look, id, viewer);
        else ring(level, spot, yaw, look, id, viewer);

        // over the gate the words are smaller and lower, so they pass under the name of the atlas two blocks away
        var tag = base(spot, 0f, modelled() ? 2.08 : 2.45, id);
        if (modelled()) {
            var smaller = new CompoundTag();
            smaller.put("translation", floats(0f, 0f, 0f));
            smaller.put("scale", floats(0.7f, 0.7f, 0.7f));
            smaller.put("left_rotation", floats(0f, 0f, 0f, 1f));
            smaller.put("right_rotation", floats(0f, 0f, 0f, 1f));
            tag.put("transformation", smaller);
        }
        tag.putString("text", Component.Serializer.toJson(label, level.registryAccess()));
        tag.putString("billboard", "center");
        tag.putString("alignment", "center");                                       // left out, the game logs an error at every load
        tag.putInt("background", 0x90000000);
        add(level, EntityType.TEXT_DISPLAY, tag, viewer);
    }

    /** The same test as the stations': with Polymer's resource pack, the players have the models. */
    private static boolean modelled() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("polymer-resource-pack");
    }

    private static void gate(ServerLevel level, BlockPos spot, float yaw, Look look, String id, java.util.UUID viewer) {
        for (var part : AtlasModels.GATE) {
            var tag = base(spot, yaw, 0, id);
            tag.getList("Tags", net.minecraft.nbt.Tag.TAG_STRING).add(StringTag.valueOf(PART_PREFIX + part.name()));
            tag.put("item", AtlasModels.item(part, look.rgb(), yaw));
            tag.putString("item_display", "none");
            // the window starts small and swells on the first animate()
            boolean opening = part.motion() == AtlasModels.Motion.SWIRL || part.motion() == AtlasModels.Motion.GROW;
            tag.put("transformation", AtlasModels.transformation(part, level.getGameTime(), opening ? 0.1f : 1f));
            if (part.glow()) tag.put("brightness", fullBright());
            add(level, EntityType.ITEM_DISPLAY, tag, viewer);
        }
    }

    /** Moves a standing gate's window and shards: call every {@code every} ticks, and clients ease between. */
    static void animate(ServerLevel level, BlockPos spot, String id, int every) {
        for (var display : parts(level, spot, id)) {
            var part = partOf(display);
            if (part == null || !part.moves()) continue;
            var tag = display.saveWithoutId(new CompoundTag());
            tag.put("transformation", AtlasModels.transformation(part, level.getGameTime() + every, 1f));
            tag.putInt("interpolation_duration", every + 1);
            tag.putInt("start_interpolation", 0);
            display.load(tag);
        }
    }

    private static AtlasModels.Part partOf(Entity entity) {
        for (var tag : entity.getTags())
            if (tag.startsWith(PART_PREFIX))
                for (var part : AtlasModels.GATE) if (tag.endsWith("." + part.name())) return part;
        return null;
    }

    private static void ring(ServerLevel level, BlockPos spot, float yaw, Look look, String id, java.util.UUID viewer) {
        // brass posts, a two-step arch and a foot
        block(level, spot, yaw, id, "minecraft:gold_block", -0.62f, 0f, -0.07f, 0.12f, 1.80f, 0.14f, false, viewer);
        block(level, spot, yaw, id, "minecraft:gold_block", 0.50f, 0f, -0.07f, 0.12f, 1.80f, 0.14f, false, viewer);
        block(level, spot, yaw, id, "minecraft:raw_gold_block", -0.56f, 1.74f, -0.08f, 0.22f, 0.22f, 0.16f, false, viewer);
        block(level, spot, yaw, id, "minecraft:raw_gold_block", 0.34f, 1.74f, -0.08f, 0.22f, 0.22f, 0.16f, false, viewer);
        block(level, spot, yaw, id, "minecraft:gold_block", -0.38f, 1.90f, -0.07f, 0.76f, 0.12f, 0.14f, false, viewer);
        block(level, spot, yaw, id, "minecraft:sea_lantern", -0.09f, 1.98f, -0.09f, 0.18f, 0.18f, 0.18f, true, viewer);
        block(level, spot, yaw, id, "minecraft:gold_block", -0.66f, 0f, -0.12f, 0.24f, 0.10f, 0.24f, false, viewer);
        block(level, spot, yaw, id, "minecraft:gold_block", 0.42f, 0f, -0.12f, 0.24f, 0.10f, 0.24f, false, viewer);
        // the sky inside
        block(level, spot, yaw, id, "minecraft:" + look.glass() + "_stained_glass", -0.50f, 0.02f, -0.02f, 1.00f, 1.90f, 0.04f, true, viewer);
    }

    /** Sets the words over a standing portal. */
    static void relabel(ServerLevel level, BlockPos spot, String id, Component label) {
        String json = Component.Serializer.toJson(label, level.registryAccess());
        for (var display : parts(level, spot, id)) {
            if (display.getType() != EntityType.TEXT_DISPLAY) continue;
            var tag = display.saveWithoutId(new CompoundTag());
            tag.putString("text", json);
            display.load(tag);
        }
    }

    /** Whether a standing portal has no parts left: one only its owner sees goes with its chunk. */
    static boolean missing(ServerLevel level, BlockPos spot, String id) {
        return parts(level, spot, id).isEmpty();
    }

    static void remove(ServerLevel level, BlockPos spot, String id) {
        for (var display : parts(level, spot, id)) display.discard();
    }

    private static java.util.List<Display> parts(ServerLevel level, BlockPos spot, String id) {
        String wanted = ID_PREFIX + id;
        return level.getEntitiesOfClass(Display.class, new AABB(spot).inflate(2), e -> e.getTags().contains(wanted));
    }

    /** The portal id an entity belongs to, or null when it is not one of our parts. */
    static String idOf(Entity entity) {
        if (!entity.getTags().contains(TAG)) return null;
        for (var tag : entity.getTags()) if (tag.startsWith(ID_PREFIX)) return tag.substring(ID_PREFIX.length());
        return "";
    }

    private static CompoundTag base(BlockPos pos, float yaw, double dy, String id) {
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
        tags.add(StringTag.valueOf(ID_PREFIX + id));
        tag.put("Tags", tags);
        tag.putFloat("view_range", 0.75f);
        return tag;
    }

    private static void block(ServerLevel level, BlockPos pos, float yaw, String id, String block,
                              float x, float y, float z, float sx, float sy, float sz, boolean glow, java.util.UUID viewer) {
        var tag = base(pos, yaw, 0, id);
        var state = new CompoundTag();
        state.putString("Name", block);
        tag.put("block_state", state);
        var transformation = new CompoundTag();
        transformation.put("translation", floats(x, y, z));
        transformation.put("scale", floats(sx, sy, sz));
        transformation.put("left_rotation", floats(0f, 0f, 0f, 1f));
        transformation.put("right_rotation", floats(0f, 0f, 0f, 1f));
        tag.put("transformation", transformation);
        if (glow) tag.put("brightness", fullBright());
        add(level, EntityType.BLOCK_DISPLAY, tag, viewer);
    }

    private static CompoundTag fullBright() {
        var light = new CompoundTag();
        light.putInt("sky", 15);
        light.putInt("block", 15);
        return light;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private static void add(ServerLevel level, EntityType<?> type, CompoundTag tag, java.util.UUID viewer) {
        Entity entity = viewer == null ? type.create(level) : only(level, type, viewer);
        if (entity == null) return;
        entity.load(tag);
        level.addFreshEntity(entity);
    }

    /** A display that one player sees and no save keeps. To clients it is an ordinary display of its type. */
    private static Display only(ServerLevel level, EntityType<?> type, java.util.UUID viewer) {
        if (type == EntityType.ITEM_DISPLAY) return new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level) {
            @Override public boolean broadcastToPlayer(ServerPlayer player) { return player.getUUID().equals(viewer); }
            @Override public boolean shouldBeSaved() { return false; }
        };
        if (type == EntityType.TEXT_DISPLAY) return new Display.TextDisplay(EntityType.TEXT_DISPLAY, level) {
            @Override public boolean broadcastToPlayer(ServerPlayer player) { return player.getUUID().equals(viewer); }
            @Override public boolean shouldBeSaved() { return false; }
        };
        return new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level) {
            @Override public boolean broadcastToPlayer(ServerPlayer player) { return player.getUUID().equals(viewer); }
            @Override public boolean shouldBeSaved() { return false; }
        };
    }
}
