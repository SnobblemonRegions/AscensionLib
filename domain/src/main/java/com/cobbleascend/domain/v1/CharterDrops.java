package com.cobbleascend.domain.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Where the materials that change a Charter come from (owner, 21 Dec 2026): celestial bosses, by the meteor's size, and the reward box a prestige
 * pays; and, rarely, the chests of the expeditions' places (owner, 23 and 25 Dec 2026). Nothing else drops them. Pure: the caller brings the dice, and must settle each drop once.
 */
public final class CharterDrops {
    private CharterDrops() {}

    /** Prestige reward boxes a player is paid in one UTC week (from Monday), so nobody prestiges only for the boxes. */
    public static final int BOXES_PER_WEEK = 3;

    /** What one celestial boss drops for one player it pays. */
    public static Map<MaterialId, Long> celestial(MeteorRewards.Size size, RandomGenerator random) {
        return switch (size) {
            case SMALL -> roll(1, 10, 5, random);
            case MEDIUM -> roll(2, 25, 15, random);
            case LARGE -> roll(4, 100, 50, random);
        };
    }

    /** What one prestige reward box holds. */
    public static Map<MaterialId, Long> prestigeBox(RandomGenerator random) { return roll(3, 100, 25, random); }

    /** How often a hidden chest of an expedition's place holds one Surveyor's Ink: few, since nobody has to be beaten for one. */
    public static final int HIDDEN_INK_PERCENT = 20;
    /** How often such a place's vault, which only opens once its boss is beaten, holds a tier 1 Route Charter of one of the place's types. */
    public static final int VAULT_CHARTER_PERCENT = 5;

    /** The chests of an expedition's place that may hold something for Charters; the crates on the way never do. */
    public enum PlaceChest { HIDDEN, VAULT }

    /** The types of Charter each place may hold: the ones its card packs have (tools/expeditions/loot.py). */
    public static final Map<String, List<String>> PLACE_TYPES = Map.ofEntries(
            Map.entry("chorus_worldtree", List.of("bug", "grass", "poison")),
            Map.entry("cinder_colosseum", List.of("fighting")),
            Map.entry("dragons_rest", List.of("dragon", "ground", "rock")),
            Map.entry("emberwing_roost", List.of("fire", "flying")),
            Map.entry("hanging_foundry", List.of("steel")),
            Map.entry("hollow_moon", List.of("fairy")),
            Map.entry("lost_ark", List.of("ice", "water")),
            Map.entry("meridian_gate", List.of("electric", "ghost")),
            Map.entry("midnight_carnival", List.of("ghost", "normal")),
            Map.entry("mirrored_temple", List.of("dark", "normal")),
            Map.entry("sleeping_colossus", List.of("ground", "rock")),
            Map.entry("starfall_observatory", List.of("psychic")),
            Map.entry("tidelight", List.of("ice", "water")));

    /** What one player finds in one chest: a vault's materials are a small celestial boss's. */
    public static Map<MaterialId, Long> place(PlaceChest chest, RandomGenerator random) {
        return switch (chest) {
            case HIDDEN -> random.nextInt(100) < HIDDEN_INK_PERCENT ? Map.of(MaterialId.SURVEYORS_INK, 1L) : Map.of();
            case VAULT -> roll(1, 10, 5, random);
        };
    }

    private static Map<MaterialId, Long> roll(long ink, int sealPercent, int blackInkPercent, RandomGenerator random) {
        var drops = new EnumMap<MaterialId, Long>(MaterialId.class);
        drops.put(MaterialId.SURVEYORS_INK, ink);
        if (random.nextInt(100) < sealPercent) drops.put(MaterialId.CARTOGRAPHERS_SEAL, 1L);
        if (random.nextInt(100) < blackInkPercent) drops.put(MaterialId.BLACK_INK, 1L);
        return Collections.unmodifiableMap(drops);
    }
}
