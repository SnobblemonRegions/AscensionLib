package com.ascensionlib.station;

import com.ascensionlib.wallet.ItemModelOverrides;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;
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
    /** The tag of a prop drawn as one model (not the vanilla-block fallback): only that has a face to change. */
    private static final String MODEL_TAG = TAG + "_part.model";
    /** How long the statue smiles after a wish: long enough to walk out of the hall and round to its face. */
    static final int HAPPY_TICKS = 20 * 45;
    /** How far from the Altar a statue hears the wish (blocks). */
    private static final double CHEER_REACH = 48;

    /** The statues smiling now, and until which server tick. Only touched on the server thread. */
    private static final Map<UUID, Smile> SMILING = new HashMap<>();

    private record Smile(ResourceKey<Level> dimension, int until) {}

    /** The model statues that are loaded, each with the tick its slow float counts from. Only touched on the server thread. */
    private static final Map<Display.ItemDisplay, Integer> FLOATING = new HashMap<>();
    /** The statues held at rest for a wish's show, and until which server tick. */
    private static final Map<UUID, Integer> STILL = new HashMap<>();

    /** Turns a smiling statue calm again when its time is up, and one that was saved smiling (a restart, an unloaded chunk) when it loads. */
    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var it = SMILING.entrySet().iterator(); it.hasNext(); ) {
                var smile = it.next();
                if (server.getTickCount() < smile.getValue().until()) continue;
                var level = server.getLevel(smile.getValue().dimension());
                Entity statue = level == null ? null : level.getEntity(smile.getKey());
                if (statue != null) wear(statue, ItemModelOverrides.STATUE_MODEL);
                it.remove();
            }
            if (server.getTickCount() % Levitation.STEP == 0) floatStatues(server.getTickCount());
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (!(entity instanceof Display.ItemDisplay statue) || !entity.getTags().contains(MODEL_TAG)) return;
            FLOATING.put(statue, level.getServer().getTickCount());
            if (!SMILING.containsKey(entity.getUUID())) wear(entity, ItemModelOverrides.STATUE_MODEL);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> FLOATING.remove(entity));
        // a landmark built into chunks still reading their entities cannot clear the old prop: it turns up afterwards beside the new one
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Display && entity.getTags().contains(TAG)) level.getServer().execute(() -> {
                if (!entity.isRemoved() && !level.getEntitiesOfClass(Display.class, entity.getBoundingBox().inflate(0.5),
                        other -> other != entity && other.getTags().equals(entity.getTags())).isEmpty()) entity.discard();
            });
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SMILING.clear();
            FLOATING.clear();
            STILL.clear();
        });
    }

    /** Every statue rises and falls on its own power, except while it holds the wish tags or is held still for them. */
    private static void floatStatues(int now) {
        for (var entry : FLOATING.entrySet()) {
            var statue = entry.getKey();
            if (holding(statue) || now < STILL.getOrDefault(statue.getUUID(), 0))
                entry.setValue(now + Levitation.STEP);                   // it starts again from rest, not from where it would have been
            else {
                float by = Levitation.at(now + Levitation.STEP - entry.getValue());
                raise(statue, by, Levitation.STEP);
                if (statue.level() instanceof ServerLevel level)
                    ShrineMotes.aroundStatue(level, statue.position(), statue.getY() + Prop.JIRACHI.lift + by, now);
            }
        }
    }

    /** A wish's show begins: the statue comes down to rest and stays there for {@code ticks}, where the cord will meet its hands. */
    static void still(ServerLevel level, Display.ItemDisplay statue, int ticks) {
        STILL.put(statue.getUUID(), level.getServer().getTickCount() + ticks);
        raise(statue, 0f, Levitation.SETTLE);
    }

    /** One hop of a laughing statue: up to {@code by} over {@code ticks}, or back down. */
    static void hop(Display.ItemDisplay statue, float by, int ticks) {
        if (!statue.isRemoved()) raise(statue, by, ticks);
    }

    /** Glides a statue's model to {@code by} blocks from its resting height over {@code ticks}. The entity itself never moves. */
    private static void raise(Display.ItemDisplay statue, float by, int ticks) {
        var tag = statue.saveWithoutId(new CompoundTag());
        var now = tag.getCompound("transformation").getList("translation", Tag.TAG_FLOAT);
        float y = height(Prop.JIRACHI) + by;
        if (now.size() == 3 && Math.abs(now.getFloat(1) - y) < 0.001f) return;
        tag.put("transformation", model(Prop.JIRACHI, y));
        tag.putInt("interpolation_duration", ticks);
        tag.putInt("start_interpolation", 0);
        statue.load(tag);
    }

    private static float height(Prop prop) { return prop.lift + prop.scale * 0.5f; }

    private static CompoundTag model(Prop prop, float y) {
        return transformation(0f, y, 0f, prop.scale, prop.scale, prop.scale, (float) Math.PI);
    }

    private static List<Display.ItemDisplay> statues(ServerLevel level, BlockPos near) {
        return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(near).inflate(CHEER_REACH), e -> e.getTags().contains(MODEL_TAG));
    }

    /** The statue nearest {@code pos}, or null where there is none drawn as a model (no statue, or a server without the resource pack). */
    static Display.ItemDisplay statue(ServerLevel level, BlockPos pos) {
        return statues(level, pos).stream()
                .min(java.util.Comparator.comparingDouble(s -> s.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))).orElse(null);
    }

    /** A wish was made at {@code altar}: the statues near it smile for a while, one holding the wish tags without letting go. Returns how many did. */
    static int cheer(ServerLevel level, BlockPos altar) {
        var statues = statues(level, altar);
        for (var statue : statues) {
            wear(statue, holding(statue) ? ItemModelOverrides.STATUE_CHEER_MODEL : ItemModelOverrides.STATUE_HAPPY_MODEL);
            smile(level, statue, HAPPY_TICKS);
        }
        return statues.size();
    }

    /**
     * The statue holds the wish tags' cord out. {@code ticks} is the longest it can stay that way: if the show never lets it {@link #rest} (the shrine
     * is rebuilt under it), it goes back to meditating then.
     */
    static void present(ServerLevel level, Display.ItemDisplay statue, int ticks) {
        wear(statue, ItemModelOverrides.STATUE_PRESENT_MODEL);
        smile(level, statue, ticks);
    }

    /** The tags are gone: the statue lets the cord go and stays smiling. */
    static void rest(ServerLevel level, Display.ItemDisplay statue) {
        if (statue.isRemoved()) return;
        wear(statue, ItemModelOverrides.STATUE_HAPPY_MODEL);
        smile(level, statue, HAPPY_TICKS);
    }

    private static void smile(ServerLevel level, Entity statue, int ticks) {
        SMILING.put(statue.getUUID(), new Smile(level.dimension(), level.getServer().getTickCount() + ticks));
    }

    private static boolean holding(Entity statue) {
        var model = statue.getSlot(0).get().get(DataComponents.CUSTOM_MODEL_DATA);
        return model != null && (model.value() == ItemModelOverrides.STATUE_PRESENT_MODEL || model.value() == ItemModelOverrides.STATUE_CHEER_MODEL);
    }

    /** Gives a statue's item the model number, if it has another. */
    private static void wear(Entity statue, int model) {
        var slot = statue.getSlot(0);                                   // an item display's one slot is the item it shows
        ItemStack shown = slot.get();
        var current = shown.get(DataComponents.CUSTOM_MODEL_DATA);
        if (shown.isEmpty() || current != null && current.value() == model) return;
        ItemStack changed = shown.copy();
        changed.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(model));
        slot.set(changed);
    }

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
        tag.put("transformation", model(prop, height(prop)));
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
