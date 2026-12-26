package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rules;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * A Charter: the type it hunts, its Charter tier (I to III) and the modifiers rolled on it. {@code corruption} is null until it is corrupted;
 * a Charter that survives corruption carries a {@code unique} modifier, and an ascended one names the reward it is {@code granted}.
 * A value that could not have been rolled or crafted is refused here, so a stored or received Charter is checked by building it.
 */
public record Charter(String type, int tier, List<CharterModifier> modifiers, CharterCorruption corruption, CharterUnique unique,
                      CharterReward granted) {
    public static final int MAX_TIER = 3;

    public Charter {
        Objects.requireNonNull(type);
        modifiers = List.copyOf(modifiers);
        if (!Rules.TYPES.contains(type)) throw new IllegalArgumentException("Unknown Pokemon type: " + type);
        if (tier < 1 || tier > MAX_TIER) throw new IllegalArgumentException("Invalid Charter tier: " + tier);
        if (modifiers.size() != modifierCount(tier))
            throw new IllegalArgumentException("A tier " + tier + " Charter holds " + modifierCount(tier) + " modifiers");
        var seen = new HashSet<String>();
        for (var modifier : modifiers) {
            if (!seen.add(modifier.id())) throw new IllegalArgumentException("A modifier twice: " + modifier.id());
            if (modifier.level() > CharterModifier.MAX_LEVEL && corruption != CharterCorruption.WARPED)
                throw new IllegalArgumentException("Only a warped Charter goes past tier III");
        }
        boolean survivedCorruption = corruption != null && corruption != CharterCorruption.DESTROYED;
        if (survivedCorruption != (unique != null)) throw new IllegalArgumentException("A corrupted Charter that survives has one unique");
        if ((corruption == CharterCorruption.ASCENDED) != (granted != null))
            throw new IllegalArgumentException("An ascended Charter, and no other, is granted a reward");
    }

    /** A Charter that has not been corrupted. */
    public static Charter clean(String type, int tier, List<CharterModifier> modifiers) {
        return new Charter(type, tier, modifiers, null, null, null);
    }

    public static int modifierCount(int tier) { return tier + 1; }
}
