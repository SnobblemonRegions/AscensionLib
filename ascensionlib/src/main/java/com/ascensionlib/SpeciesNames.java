package com.ascensionlib;

/** How species are written for players. */
public final class SpeciesNames {
    private SpeciesNames() {}

    /** A species id as players read it: {@code mr_mime} -> {@code Mr Mime}, {@code mymod:fakemon} -> {@code Fakemon}. */
    public static String display(String species) {
        if (species == null || species.isEmpty()) return "?";
        String name = species.substring(species.indexOf(':') + 1);                       // an addon species reads by its name alone
        if (name.isEmpty()) return "?";
        var words = name.replace('_', ' ').replace('-', ' ').split(" ");
        var out = new StringBuilder();
        for (var word : words) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
