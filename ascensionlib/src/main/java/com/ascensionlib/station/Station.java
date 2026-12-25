package com.ascensionlib.station;

import com.cobbleascend.domain.v1.CurrencyItems;
import java.util.List;
import java.util.function.Supplier;

/**
 * The kinds of placeable station (docs/RECLAIMER-AND-ALTAR.md): each has its item, the tag key that marks that item (never rename), what it looks
 * like ({@link StationDisplays.Part}s of vanilla blocks, so every client draws it without a resource pack, or one modelled display when the server
 * sends the pack) and the page it opens. The Reclaimer's id and tag stay "reclaimer"; players know it as the Professor's Request Desk.
 */
public enum Station {
    RECLAIMER("reclaimer", "Professor's Request Desk", CurrencyItems::reclaimer, "ascensionlib_reclaimer", 0x7fd3c4,
            "Right-click it to read the Professor's requests and hand in Pokemon for rewards.", List.of(
            // without the resource pack: the same desk in vanilla blocks (a spruce top on a dark oak pedestal, a corkboard with two request
            // cards, a banker's lamp and a Poke Ball)
            new StationDisplays.Part("pedestal", "minecraft:dark_oak_planks", -0.44f, 0f, -0.30f, 0.32f, 0.68f, 0.74f, false),
            new StationDisplays.Part("leg_front", "minecraft:stripped_dark_oak_log", 0.34f, 0f, 0.30f, 0.10f, 0.68f, 0.10f, false),
            new StationDisplays.Part("leg_back", "minecraft:stripped_dark_oak_log", 0.34f, 0f, -0.28f, 0.10f, 0.68f, 0.10f, false),
            new StationDisplays.Part("top", "minecraft:spruce_planks", -0.50f, 0.68f, -0.38f, 1.00f, 0.10f, 0.88f, false),
            new StationDisplays.Part("blotter", "minecraft:green_terracotta", -0.40f, 0.78f, -0.15f, 0.80f, 0.01f, 0.58f, false),
            new StationDisplays.Part("board", "minecraft:stripped_dark_oak_log", -0.47f, 0.78f, -0.38f, 0.94f, 0.92f, 0.08f, false),
            new StationDisplays.Part("cork", "minecraft:packed_mud", -0.40f, 0.85f, -0.31f, 0.80f, 0.76f, 0.02f, false),
            new StationDisplays.Part("card_a", "minecraft:white_concrete", -0.32f, 1.25f, -0.295f, 0.24f, 0.22f, 0.01f, false),
            new StationDisplays.Part("card_b", "minecraft:white_concrete", 0.04f, 1.30f, -0.295f, 0.26f, 0.22f, 0.01f, false),
            new StationDisplays.Part("card_c", "minecraft:white_concrete", -0.30f, 0.94f, -0.295f, 0.24f, 0.20f, 0.01f, false),
            new StationDisplays.Part("ink_a", "minecraft:green_concrete", -0.32f, 1.44f, -0.29f, 0.24f, 0.03f, 0.01f, false),
            new StationDisplays.Part("ink_b", "minecraft:purple_concrete", 0.04f, 1.49f, -0.29f, 0.26f, 0.03f, 0.01f, false),
            new StationDisplays.Part("ink_c", "minecraft:blue_concrete", -0.30f, 1.11f, -0.29f, 0.24f, 0.03f, 0.01f, false),
            new StationDisplays.Part("form", "minecraft:white_concrete", -0.26f, 0.785f, 0.02f, 0.26f, 0.01f, 0.34f, false),
            new StationDisplays.Part("lamp_stem", "minecraft:gold_block", 0.24f, 0.78f, -0.18f, 0.04f, 0.26f, 0.04f, false),
            new StationDisplays.Part("lamp_shade", "minecraft:green_concrete", 0.08f, 1.04f, -0.24f, 0.36f, 0.09f, 0.18f, false),
            new StationDisplays.Part("lamp_glow", "minecraft:ochre_froglight", 0.10f, 1.03f, -0.22f, 0.32f, 0.01f, 0.14f, true),
            new StationDisplays.Part("ball_low", "minecraft:white_concrete", 0.18f, 0.78f, 0.12f, 0.18f, 0.09f, 0.18f, false),
            new StationDisplays.Part("ball_high", "minecraft:red_concrete", 0.18f, 0.87f, 0.12f, 0.18f, 0.09f, 0.18f, false),
            new StationDisplays.Part("ball_band", "minecraft:black_concrete", 0.175f, 0.86f, 0.115f, 0.19f, 0.02f, 0.19f, false)), null,
            // with the resource pack: the modelled desk (tools/desk_art.py), drawn by one display of the station's own item
            true, 1.85f, 1.85f),
    ALTAR("wager_altar", "Wager Altar", CurrencyItems::altar, "ascensionlib_altar", 0xf2c14e,
            "Right-click it to stake surplus materials on a prize.", List.of(
            new StationDisplays.Part("base", "minecraft:obsidian", -0.46f, 0f, -0.46f, 0.92f, 0.16f, 0.92f, false),
            new StationDisplays.Part("body", "minecraft:polished_blackstone", -0.36f, 0.16f, -0.36f, 0.72f, 0.42f, 0.72f, false),
            new StationDisplays.Part("band", "minecraft:gold_block", -0.38f, 0.40f, -0.38f, 0.76f, 0.06f, 0.76f, false),
            new StationDisplays.Part("top", "minecraft:chiseled_polished_blackstone", -0.42f, 0.58f, -0.42f, 0.84f, 0.08f, 0.84f, false),
            new StationDisplays.Part("gem", "minecraft:redstone_block", -0.05f, 0.41f, 0.375f, 0.10f, 0.05f, 0.02f, true),
            new StationDisplays.Part("candle_l", "minecraft:white_candle", -0.40f, 0.66f, -0.40f, 0.22f, 0.30f, 0.22f, false),
            new StationDisplays.Part("candle_r", "minecraft:white_candle", 0.18f, 0.66f, 0.18f, 0.22f, 0.30f, 0.22f, false)),
            // the orb hovers over the offering bowl, which the pack's model (tools/altar_art.py: a wishing shrine under a bamboo gate with the
            // wish tags, 1.9 blocks tall) puts at 0.8 blocks; the name floats above the gate when the model is drawn
            new StationDisplays.Spin("orb", "minecraft:gold_block", 0.98f, 0.26f), true, 1.35f, 2.1f),
    ATLAS("charting_atlas", "Charting Atlas", CurrencyItems::atlas, "ascensionlib_atlas", 0x8fb4ff,
            "Right-click it to set a Route Charter in a star.", List.of(
            // a stepped stone plinth, a brass-rimmed table of night sky, and a few stars on it
            new StationDisplays.Part("step", "minecraft:polished_deepslate", -0.46f, 0f, -0.46f, 0.92f, 0.14f, 0.92f, false),
            new StationDisplays.Part("pillar", "minecraft:deepslate_tiles", -0.24f, 0.14f, -0.24f, 0.48f, 0.48f, 0.48f, false),
            new StationDisplays.Part("collar", "minecraft:gold_block", -0.28f, 0.56f, -0.28f, 0.56f, 0.06f, 0.56f, false),
            new StationDisplays.Part("rim", "minecraft:gold_block", -0.50f, 0.62f, -0.50f, 1.00f, 0.12f, 1.00f, false),
            new StationDisplays.Part("sky", "minecraft:blue_concrete", -0.42f, 0.74f, -0.42f, 0.84f, 0.012f, 0.84f, true),
            new StationDisplays.Part("cloud", "minecraft:purple_concrete", -0.30f, 0.752f, -0.10f, 0.44f, 0.004f, 0.30f, true),
            new StationDisplays.Part("route_a", "minecraft:yellow_concrete", -0.24f, 0.756f, 0.10f, 0.30f, 0.006f, 0.025f, true),
            new StationDisplays.Part("route_b", "minecraft:yellow_concrete", 0.06f, 0.756f, -0.18f, 0.025f, 0.006f, 0.30f, true),
            new StationDisplays.Part("star_a", "minecraft:sea_lantern", -0.28f, 0.756f, 0.075f, 0.07f, 0.03f, 0.07f, true),
            new StationDisplays.Part("star_b", "minecraft:sea_lantern", 0.035f, 0.756f, 0.075f, 0.07f, 0.03f, 0.07f, true),
            new StationDisplays.Part("star_c", "minecraft:sea_lantern", 0.035f, 0.756f, -0.22f, 0.07f, 0.03f, 0.07f, true),
            new StationDisplays.Part("post_l", "minecraft:gold_block", -0.47f, 0.74f, -0.03f, 0.04f, 0.44f, 0.06f, false),
            new StationDisplays.Part("post_r", "minecraft:gold_block", 0.43f, 0.74f, -0.03f, 0.04f, 0.44f, 0.06f, false),
            new StationDisplays.Part("ring_top", "minecraft:gold_block", -0.43f, 1.18f, -0.02f, 0.86f, 0.035f, 0.04f, false)),
            new StationDisplays.Spin("armillary", "minecraft:nether_star", 1.04f, 0.34f),
            // with the resource pack: the floating isle and its open Ball (atlas/AtlasModels), in place of all of the above
            true, 1.62f, 2.45f),
    /** The Regigigas trophy: no landmark and no page, but one player's keepsake ({@link Trophies}). It has no name floating above it: a click tells whose it is. */
    TROPHY("regigigas_trophy", "Regigigas Trophy", CurrencyItems::trophy, "", 0xf0bc3c, "Its eyes never go out.", List.of(
            // without the resource pack: a small kneeling giant in vanilla blocks
            new StationDisplays.Part("base", "minecraft:polished_deepslate", -0.46f, 0f, -0.46f, 0.92f, 0.10f, 0.92f, false),
            new StationDisplays.Part("rim", "minecraft:gold_block", -0.43f, 0.10f, -0.43f, 0.86f, 0.03f, 0.86f, false),
            new StationDisplays.Part("leg_a", "minecraft:moss_block", -0.24f, 0.13f, 0.02f, 0.18f, 0.22f, 0.22f, false),
            new StationDisplays.Part("leg_b", "minecraft:moss_block", 0.06f, 0.13f, -0.30f, 0.18f, 0.14f, 0.32f, false),
            new StationDisplays.Part("arm_a", "minecraft:quartz_block", -0.40f, 0.35f, -0.08f, 0.15f, 0.30f, 0.30f, false),
            new StationDisplays.Part("arm_b", "minecraft:quartz_block", 0.25f, 0.13f, 0.00f, 0.16f, 0.52f, 0.18f, false),
            new StationDisplays.Part("body", "minecraft:quartz_block", -0.23f, 0.33f, -0.16f, 0.46f, 0.52f, 0.28f, false),
            new StationDisplays.Part("shoulder_a", "minecraft:gold_block", -0.38f, 0.62f, -0.20f, 0.15f, 0.30f, 0.32f, false),
            new StationDisplays.Part("shoulder_b", "minecraft:gold_block", 0.23f, 0.62f, -0.20f, 0.15f, 0.30f, 0.32f, false),
            new StationDisplays.Part("face", "minecraft:gold_block", -0.07f, 0.52f, -0.10f, 0.14f, 0.48f, 0.27f, false),
            new StationDisplays.Part("eye_high", "minecraft:ochre_froglight", -0.02f, 0.91f, 0.165f, 0.04f, 0.04f, 0.01f, true),
            new StationDisplays.Part("eye_low", "minecraft:ochre_froglight", -0.02f, 0.76f, 0.165f, 0.04f, 0.04f, 0.01f, true)), null, true, 0f, 0f);

    /** The tag key on the station's item and its saved id. */
    public final String id;
    public final String title;
    final Supplier<CurrencyItems.DexSpec> item;
    /** The native page the station opens (SnobblemonServer), or empty when it has none. */
    public final String page;
    final int color;
    final String hint;
    final List<StationDisplays.Part> parts;
    /** A part that turns slowly, or null. */
    final StationDisplays.Spin spin;
    /** Whether the resource pack has a model of the whole station (its item's model, see {@link StationDisplays#modelled}). */
    final boolean modelled;
    /** How high the name floats above the block, and how high when the pack's model is drawn (it can be taller than the block parts). */
    final float labelY;
    final float modelLabelY;

    Station(String id, String title, Supplier<CurrencyItems.DexSpec> item, String page, int color, String hint, List<StationDisplays.Part> parts,
            StationDisplays.Spin spin, boolean modelled, float labelY, float modelLabelY) {
        this.id = id;
        this.title = title;
        this.item = item;
        this.page = page;
        this.color = color;
        this.hint = hint;
        this.parts = parts;
        this.spin = spin;
        this.modelled = modelled;
        this.labelY = labelY;
        this.modelLabelY = modelLabelY;
    }

    /** Whether it belongs to the player who won it, and only they can place it. Every other station is a landmark that operators place. */
    boolean personal() { return this == TROPHY; }

    /** The number of a second model drawn over the first at full brightness, for what glows in the dark (a model cannot light some of its faces), or 0. */
    int glowModel() { return this == TROPHY ? com.ascensionlib.wallet.ItemModelOverrides.TROPHY_EYES_MODEL : 0; }

    public CurrencyItems.DexSpec spec() { return item.get(); }

    /** The models that draw a modelled station part by part, or none when one model of its own item does. */
    List<com.ascensionlib.atlas.AtlasModels.Part> pieces() {
        return this == ATLAS ? com.ascensionlib.atlas.AtlasModels.DEVICE : List.of();
    }

    static Station byId(String id) {
        for (var s : values()) if (s.id.equals(id)) return s;
        return null;
    }
}
