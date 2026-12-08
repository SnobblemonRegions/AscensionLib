package com.ascensionlib;

import com.ascensionlib.research.FieldResearchRuntime;
import java.util.UUID;

/**
 * The Field Research contract for other mods. Signatures use only {@code java.*}, so a caller can reach it by reflection when the library is
 * optional for it (see {@link AscensionRewards}). Call on the server thread.
 *
 * <p>CobbleRaids: when a player throws a ball at a defeated raid boss, pass the catch chance it would use to {@link #raidCatchChance} and use
 * what comes back. See {@code docs/COBBLERAIDS-CATCH-HOOK-REQUEST.md}.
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
}
