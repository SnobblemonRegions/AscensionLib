package com.ascensionlib.atlas;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** What the wild isles are called: a word of the type's and a word for the ground, so a clue can name an isle and mean only one. */
final class IsleNames {
    static final Map<IsleForge.Kind, List<String>> NOUNS = Map.ofEntries(
            Map.entry(IsleForge.Kind.MEADOW, List.of("Lea", "Common", "Field")), Map.entry(IsleForge.Kind.GROVE, List.of("Wood", "Copse", "Grove")),
            Map.entry(IsleForge.Kind.POND, List.of("Mere", "Pool", "Tarn")), Map.entry(IsleForge.Kind.RIDGE, List.of("Ridge", "Spine", "Crest")),
            Map.entry(IsleForge.Kind.MESA, List.of("Bluffs", "Tableland", "Steps")), Map.entry(IsleForge.Kind.RAVINE, List.of("Cleft", "Ravine", "Gash")),
            Map.entry(IsleForge.Kind.SPIRES, List.of("Needles", "Teeth", "Pinnacles")), Map.entry(IsleForge.Kind.HOLLOW, List.of("Hollow", "Dell", "Bowl")),
            Map.entry(IsleForge.Kind.ARCH, List.of("Arch", "Span", "Gate")), Map.entry(IsleForge.Kind.RUINS, List.of("Halls", "Remains", "Cloister")),
            Map.entry(IsleForge.Kind.BOULDERS, List.of("Boulders", "Tumble", "Scree")), Map.entry(IsleForge.Kind.TERRACES, List.of("Shelves", "Rows", "Stair")),
            Map.entry(IsleForge.Kind.TWINS, List.of("Twins", "Pair", "Narrows")), Map.entry(IsleForge.Kind.SHARDS, List.of("Shards", "Fragments", "Skerries")),
            Map.entry(IsleForge.Kind.CAVE, List.of("Burrow", "Vault", "Grotto")), Map.entry(IsleForge.Kind.CIRCLE, List.of("Circle", "Henge", "Crown")),
            Map.entry(IsleForge.Kind.CASCADE, List.of("Basin", "Fountains", "Spill")), Map.entry(IsleForge.Kind.OUTPOST, List.of("Bivouac", "Rest", "Halt")),
            Map.entry(IsleForge.Kind.LOOKOUT, List.of("Beacon Hill", "Lookout", "Turret")), Map.entry(IsleForge.Kind.GARDEN, List.of("Garden", "Beds", "Plots")),
            Map.entry(IsleForge.Kind.GIANT, List.of("Colossus", "Old One", "Giant")), Map.entry(IsleForge.Kind.MAZE, List.of("Maze", "Warren", "Tangle")));

    private IsleNames() {}

    /** A name no isle in {@code called} has yet. */
    static String name(String type, IsleForge.Kind kind, Random random, Set<String> called) {
        var words = IslePalettes.words(type);
        var nouns = NOUNS.get(kind);
        while (true) {
            var word = words.get(random.nextInt(words.size()));
            var name = "the " + word + " " + nouns.get(random.nextInt(nouns.size()));
            boolean taken = called.stream().anyMatch(name::equals);
            // the same first word twice on one map only when there is no other left
            if (taken || called.stream().filter(c -> c.startsWith("the " + word + " ")).count() > called.size() / words.size()) continue;
            called.add(name);
            return name;
        }
    }
}
