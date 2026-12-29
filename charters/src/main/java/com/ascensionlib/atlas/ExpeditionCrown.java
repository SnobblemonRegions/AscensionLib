package com.ascensionlib.atlas;

import com.ascensionlib.battle.BossCrown;
import com.ascensionlib.wallet.ItemModelOverrides;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * The three stars circling a Starcrowned boss's head: gold while they burn, dark once they are out. They are its health, read from across an isle,
 * so each one turns to face whoever looks. Every star is an item display that is moved along the circle; clients ease it from place to place.
 *
 * <p>They wear the run's tag, so any left behind by a stopped server or an unloaded chunk go as they load, like a wild of an old run.
 */
final class ExpeditionCrown {
    /** Ticks between two calls of {@link #show}, and so the time clients take over each step. */
    private static final int STEP = 4;
    private static final float SIZE = 1.15f, THICK = 1.8f;

    /** How far a star leans back, in radians: the game lights an upright face by as little as half, and one that looks up a little far better. */
    private static final double LEAN = Math.toRadians(20);

    private final Entity[] stars = new Entity[BossCrown.STARS];
    private final boolean[] lit = new boolean[BossCrown.STARS];

    /** Whether players have the stars' models: they come with Polymer's resource pack. */
    static boolean modelled() { return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("polymer-resource-pack"); }

    /** Where star {@code i} is, over something {@code width} wide and {@code height} tall. */
    static Vec3 at(int i, int ticks, Vec3 feet, float width, float height) {
        double turn = ticks / 18.0 + i * Math.PI * 2 / BossCrown.STARS, round = Math.max(1.25, width * 0.7);
        return feet.add(Math.cos(turn) * round, height + 1.0 + Math.sin(ticks / 11.0 + i * 2) * 0.1, Math.sin(turn) * round);
    }

    void show(ExpeditionRun run, ServerLevel level, Entity over, int burning) {
        for (int i = 0; i < stars.length; i++) {
            var at = at(i, run.ticks, over.position(), over.getBbWidth(), over.getBbHeight());
            boolean burns = i < burning;
            if (stars[i] != null && (stars[i].isRemoved() || lit[i] != burns)) drop(run, i);
            if (stars[i] == null) {
                stars[i] = make(run, level, at, burns);
                lit[i] = burns;
            } else stars[i].setPos(at);
        }
    }

    void hide(ExpeditionRun run) {
        for (int i = 0; i < stars.length; i++) drop(run, i);
    }

    private void drop(ExpeditionRun run, int i) {
        if (stars[i] == null) return;
        run.gone.add(stars[i].getUUID());                                                      // one its chunk took with it goes as it loads
        stars[i].discard();
        stars[i] = null;
    }

    private static Entity make(ExpeditionRun run, ServerLevel level, Vec3 at, boolean burns) {
        var display = EntityType.ITEM_DISPLAY.create(level);
        if (display == null) return null;
        var tag = display.saveWithoutId(new CompoundTag());
        var model = new CompoundTag();
        model.putInt("minecraft:custom_model_data", ItemModelOverrides.CROWN_FIRST_MODEL + (burns ? 0 : 1));
        var undyed = new CompoundTag();                                                       // left out, the game colours the picture as leather
        undyed.putInt("rgb", 0xffffff);
        undyed.putBoolean("show_in_tooltip", false);
        model.put("minecraft:dyed_color", undyed);
        var item = new CompoundTag();
        item.putString("id", "minecraft:" + ItemModelOverrides.ATLAS_PART_BASE);
        item.putInt("count", 1);
        item.put("components", model);
        tag.put("item", item);
        tag.putString("item_display", "none");
        tag.putString("billboard", "vertical");
        tag.putInt("teleport_duration", STEP + 1);
        tag.putFloat("view_range", 1.5f);
        var shape = new CompoundTag();
        shape.put("translation", floats(0f, 0f, 0f));
        shape.put("scale", floats(SIZE, SIZE, SIZE * THICK));
        shape.put("left_rotation", floats((float) -Math.sin(LEAN / 2), 0f, 0f, (float) Math.cos(LEAN / 2)));
        shape.put("right_rotation", floats(0f, 1f, 0f, 0f));                                   // the game draws an item display's item turned half round
        tag.put("transformation", shape);
        if (burns) {
            var light = new CompoundTag();
            light.putInt("sky", 15);
            light.putInt("block", 15);
            tag.put("brightness", light);
        }
        display.load(tag);
        display.setPos(at);
        display.addTag(run.tag);
        return level.addFreshEntity(display) ? display : null;
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }
}
