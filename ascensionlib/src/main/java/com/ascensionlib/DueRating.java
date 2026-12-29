package com.ascensionlib;

import com.cobbleascend.domain.v1.Origin;
import com.cobblemon.mod.common.pokemon.Pokemon;

/**
 * What a Pokemon's profile will be made from, written on the Pokemon itself while it waits for it. It is saved with the Pokemon, so whoever logs out, or a
 * server that stops, in between loses nothing: the next login finds the note and the Pokemon gets the rating it would have had.
 */
record DueRating(String origin, boolean rolled, int tier, boolean ticketable) {
    private static final String KEY = "ascension_due";

    String text() { return origin + "|" + rolled + "|" + tier + "|" + ticketable; }

    /** Null for anything that is not such a note. */
    static DueRating parse(String text) {
        var parts = text == null ? new String[0] : text.split("\\|", -1);
        if (parts.length != 4 || parts[0].isEmpty()) return null;
        try {
            int tier = Integer.parseInt(parts[2]);
            return tier < 1 ? null : new DueRating(parts[0], Boolean.parseBoolean(parts[1]), tier, Boolean.parseBoolean(parts[3]));
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    static boolean on(Pokemon pokemon) { return pokemon.getPersistentData().contains(KEY); }

    static DueRating of(Pokemon pokemon) { return on(pokemon) ? parse(pokemon.getPersistentData().getString(KEY)) : null; }

    /** Not on one that shows a profile already: it only moved. */
    void write(Pokemon pokemon) {
        if (pokemon.getPersistentData().contains(ProfileService.KEY) || text().equals(pokemon.getPersistentData().getString(KEY))) return;
        PokemonData.change(pokemon, data -> data.putString(KEY, text()));
        pokemon.onChange(null);
    }

    static void clear(Pokemon pokemon) {
        if (!on(pokemon)) return;
        PokemonData.change(pokemon, data -> data.remove(KEY));
        pokemon.onChange(null);
    }

    Origin from() { return Origin.of(origin); }
}
