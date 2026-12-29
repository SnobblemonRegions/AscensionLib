package com.ascensionlib.signature.lua;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The names scripts may use. The server fills it from the game's own files; a script can never name anything else. */
public record Catalog(Set<String> effects, Set<String> sounds) {
    /** Poses every Pokemon model answers to; one that lacks a pose simply stands still. */
    public static final List<String> POSES = List.of("physical", "special", "status", "recoil", "cry");

    public static final Map<String, Integer> COLORS = Map.ofEntries(Map.entry("red", 0xE5383B), Map.entry("orange", 0xFF7B00), Map.entry("gold", 0xFFC300), Map.entry("yellow", 0xFFF05A),
            Map.entry("lime", 0x9EF01A), Map.entry("green", 0x38B000), Map.entry("teal", 0x2EC4B6), Map.entry("cyan", 0x48E5FF), Map.entry("blue", 0x2667FF), Map.entry("navy", 0x1B1F6B),
            Map.entry("purple", 0x7B2CBF), Map.entry("violet", 0xC77DFF), Map.entry("pink", 0xFF70A6), Map.entry("white", 0xFFFFFF), Map.entry("silver", 0xB8C0CC), Map.entry("brown", 0x7F5539),
            Map.entry("black", 0x141414));

    /** Minecraft's own particles that end by themselves and need no settings, by their plain names. */
    public static final Set<String> VANILLA = Set.of("ash", "bubble_pop", "campfire_cosy_smoke", "cherry_leaves", "cloud", "crit", "damage_indicator", "dragon_breath", "electric_spark", "enchant",
            "enchanted_hit", "end_rod", "explosion", "firework", "flame", "glow", "gust", "happy_villager", "heart", "large_smoke", "lava", "nautilus", "note", "poof", "portal", "reverse_portal", "scrape",
            "sculk_charge_pop", "sculk_soul", "small_flame", "smoke", "snowflake", "sonic_boom", "soul", "soul_fire_flame", "splash", "squid_ink", "sweep_attack", "totem_of_undying", "wax_on", "white_ash", "witch");

    public static final Set<String> VANILLA_SOUNDS = Set.of("block.amethyst_block.chime", "block.anvil.land", "block.beacon.activate", "block.bell.use", "block.conduit.activate", "block.fire.extinguish",
            "block.glass.break", "block.respawn_anchor.charge", "block.sculk_shrieker.shriek", "entity.blaze.shoot", "entity.breeze.wind_burst", "entity.ender_dragon.flap", "entity.ender_dragon.growl",
            "entity.enderman.teleport", "entity.evoker.cast_spell", "entity.firework_rocket.blast", "entity.firework_rocket.launch", "entity.firework_rocket.twinkle", "entity.generic.explode", "entity.generic.splash",
            "entity.illusioner.mirror_move", "entity.lightning_bolt.impact", "entity.lightning_bolt.thunder", "entity.player.attack.sweep", "entity.warden.sonic_boom", "entity.wither.shoot", "item.trident.riptide_1",
            "item.trident.thunder");

    /** A colour name or #rrggbb, or -1. */
    public static int color(String text) {
        var named = COLORS.get(text);
        if (named != null) return named;
        return text.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(text.substring(1), 16) : -1;
    }
}
