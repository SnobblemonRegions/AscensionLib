package com.ascensionlib.station;

import com.cobbleascend.domain.v1.CurrencyItems;
import java.util.List;
import java.util.function.Supplier;

/**
 * The kinds of placeable station (docs/RECLAIMER-AND-ALTAR.md): each has its item, the tag key that marks that item (never rename), what it looks
 * like ({@link StationDisplays.Part}s of vanilla blocks, so every client draws it without a resource pack) and the page it opens.
 */
public enum Station {
    RECLAIMER("reclaimer", "Reclaimer", CurrencyItems::reclaimer, "ascensionlib_reclaimer", 0x7fd3c4,
            "Right-click it to turn unwanted Pokemon into Resonance Dust.", List.of(
            new StationDisplays.Part("base", "minecraft:polished_deepslate", -0.46f, 0f, -0.46f, 0.92f, 0.16f, 0.92f, false),
            new StationDisplays.Part("body", "minecraft:oxidized_copper", -0.40f, 0.16f, -0.40f, 0.80f, 0.46f, 0.80f, false),
            new StationDisplays.Part("band", "minecraft:iron_block", -0.42f, 0.36f, -0.42f, 0.84f, 0.06f, 0.84f, false),
            new StationDisplays.Part("hopper", "minecraft:hopper", -0.36f, 0.62f, -0.36f, 0.72f, 0.40f, 0.72f, false),
            new StationDisplays.Part("lamp", "minecraft:verdant_froglight", -0.20f, 0.22f, 0.405f, 0.12f, 0.10f, 0.02f, true),
            new StationDisplays.Part("chute", "minecraft:iron_block", 0.06f, 0.18f, 0.40f, 0.18f, 0.08f, 0.14f, false),
            new StationDisplays.Part("dust", "minecraft:glowstone", 0.08f, 0.0f, 0.50f, 0.16f, 0.06f, 0.12f, true)), null),
    ALTAR("wager_altar", "Wager Altar", CurrencyItems::altar, "ascensionlib_altar", 0xf2c14e,
            "Right-click it to stake surplus materials on a prize.", List.of(
            new StationDisplays.Part("base", "minecraft:obsidian", -0.46f, 0f, -0.46f, 0.92f, 0.16f, 0.92f, false),
            new StationDisplays.Part("body", "minecraft:polished_blackstone", -0.36f, 0.16f, -0.36f, 0.72f, 0.42f, 0.72f, false),
            new StationDisplays.Part("band", "minecraft:gold_block", -0.38f, 0.40f, -0.38f, 0.76f, 0.06f, 0.76f, false),
            new StationDisplays.Part("top", "minecraft:chiseled_polished_blackstone", -0.42f, 0.58f, -0.42f, 0.84f, 0.08f, 0.84f, false),
            new StationDisplays.Part("gem", "minecraft:redstone_block", -0.05f, 0.41f, 0.375f, 0.10f, 0.05f, 0.02f, true),
            new StationDisplays.Part("candle_l", "minecraft:white_candle", -0.40f, 0.66f, -0.40f, 0.22f, 0.30f, 0.22f, false),
            new StationDisplays.Part("candle_r", "minecraft:white_candle", 0.18f, 0.66f, 0.18f, 0.22f, 0.30f, 0.22f, false)),
            new StationDisplays.Spin("orb", "minecraft:gold_block", 0.98f, 0.26f));

    /** The tag key on the station's item and its saved id. */
    public final String id;
    public final String title;
    final Supplier<CurrencyItems.DexSpec> item;
    /** The native page the station opens (SnobblemonServer). */
    public final String page;
    final int color;
    final String hint;
    final List<StationDisplays.Part> parts;
    /** A part that turns slowly, or null. */
    final StationDisplays.Spin spin;

    Station(String id, String title, Supplier<CurrencyItems.DexSpec> item, String page, int color, String hint, List<StationDisplays.Part> parts,
            StationDisplays.Spin spin) {
        this.id = id;
        this.title = title;
        this.item = item;
        this.page = page;
        this.color = color;
        this.hint = hint;
        this.parts = parts;
        this.spin = spin;
    }

    public CurrencyItems.DexSpec spec() { return item.get(); }

    static Station byId(String id) {
        for (var s : values()) if (s.id.equals(id)) return s;
        return null;
    }
}
