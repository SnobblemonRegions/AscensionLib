package com.ascensionlib;

import com.ascensionlib.research.FieldResearchRuntime;
import java.util.UUID;

/**
 * The Field Research contract for other mods. Signatures use only {@code java.*}, so a caller can reach it by reflection when the library is
 * optional for it (see {@link AscensionRewards}). Call on the server thread.
 *
 * <p>CobbleRaids: when a player throws a ball at a defeated raid boss, pass the catch chance it would use to {@link #raidCatchChance} and use
 * what comes back. See {@code docs/COBBLERAIDS-CATCH-HOOK-REQUEST.md}. CobbleTowers: {@link #familyLevel} and {@link #fullyResearched} answer the
 * research questions in {@code docs/COBBLETOWERS-REQUESTS.md}.
 */
public final class AscensionResearch {
    private AscensionResearch() {}

    /**
     * The raid catch chance with the player's boss research on that species (design decision 19): {@code min(base x (1 + research), 25%)},
     * where research is the player's boss research on the species, 0 to 100%. It never lowers a chance: a base already above 25% comes back
     * unchanged, as does any base when the library is not running, the species is unknown or the player has no research on it.
     *
     * @param player    the player throwing the ball
     * @param speciesId the boss's species, such as {@code cobblemon:garchomp} (a bare {@code garchomp} also works)
     * @param base      the chance CobbleRaids would use, 0 to 1
     * @return the chance to use, 0 to 1; NaN or a negative base gives 0
     */
    public static double raidCatchChance(UUID player, String speciesId, double base) {
        return FieldResearchRuntime.raidCatchChance(player, speciesId, base);
    }

    /**
     * A player's research level on the family of a species: 0 (none) to 4 (full, 200 points). Level 2 opens the Boss Dossier and the Floor Serum,
     * 3 the Focus Serum, 4 the Prime Serum and the Research Beacon. 0 when the library is not running or the species is unknown; never throws.
     *
     * @param speciesId such as {@code cobblemon:garchomp} (a bare {@code garchomp} also works); any stage of the family gives the same answer
     */
    public static int familyLevel(UUID player, String speciesId) {
        return FieldResearchRuntime.familyLevel(player, speciesId);
    }

    /**
     * Whether a player has this species fully researched: family level 4 and 100% boss research on the species itself (what a Research Beacon
     * needs). False when the library is not running or the species is unknown; never throws.
     */
    public static boolean fullyResearched(UUID player, String speciesId) {
        return FieldResearchRuntime.fullyResearched(player, speciesId);
    }
}
