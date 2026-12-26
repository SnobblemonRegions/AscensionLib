package com.ascensionlib.season.counters;

import java.util.List;

/** The five common things Tamsin asks for ("Supply Run"). Each can be brought once. */
final class Supplies {
    private Supplies() {}

    /** {@code item} is an item id, or a tag with {@code #} in front; {@code icon} is an item to draw. */
    record Supply(String id, String name, String item, String icon, int count) {}

    static final List<Supply> LIST = List.of(
            new Supply("berries", "berries", "#cobblemon:berries", "cobblemon:oran_berry", 8),
            new Supply("apricorns", "apricorns", "#cobblemon:apricorns", "cobblemon:red_apricorn", 8),
            new Supply("wool", "wool", "#minecraft:wool", "minecraft:white_wool", 8),
            new Supply("bread", "bread", "minecraft:bread", "minecraft:bread", 4),
            new Supply("paper", "paper", "minecraft:paper", "minecraft:paper", 8));

    /** The common berries a Moon Basket holds. */
    static final List<String> BASKET = List.of("cobblemon:oran_berry", "cobblemon:cheri_berry", "cobblemon:pecha_berry", "cobblemon:chesto_berry", "cobblemon:rawst_berry");

    static Supply byId(String id) {
        for (var supply : LIST) if (supply.id().equals(id)) return supply;
        return null;
    }
}
