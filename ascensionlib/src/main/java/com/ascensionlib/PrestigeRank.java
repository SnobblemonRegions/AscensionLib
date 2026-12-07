package com.ascensionlib;

import com.cobblemon.mod.common.pokemon.Pokemon;

/**
 * A Pokemon's prestige rank, as SnobblePrestige stores it: an int on the Pokemon's persistent data under {@link #TAG}, absent for one that has never
 * prestiged. The tag is the whole contract, as with {@link CraftLocks}: neither mod calls the other, so neither needs the other installed.
 * AscensionLib only ever reads it; Imprint slots and the tier ceiling come from it (docs/IMPRINTS-DESIGN.md).
 */
public final class PrestigeRank {
    /** The persistent-data key (an int). Part of the contract: never rename it in place. */
    public static final String TAG = "snobbleprestige_rank";

    private PrestigeRank() {}

    /** The Pokemon's prestige rank, 0 when it has never prestiged. */
    public static int of(Pokemon pokemon) {
        return Math.max(0, pokemon.getPersistentData().getInt(TAG));
    }
}
