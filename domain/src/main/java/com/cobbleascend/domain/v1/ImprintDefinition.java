package com.cobbleascend.domain.v1;

import java.util.List;
import java.util.Objects;

/**
 * One Imprint a prestiged Pokemon can roll: a build-defining trait with a value band for each of five tiers.
 *
 * <p>An Imprint's tier ceiling comes from the Pokemon's prestige rank (see {@link ImprintRules#tierCeiling}), not from spent
 * upgrade credits. {@code family} groups Imprints that cannot share a Pokemon; {@code effect} is the player-facing wording, with
 * {@code value} standing for the rolled number. What an effect does in battle is the battle layer's business, not this record's.
 */
public record ImprintDefinition(String id, String name, String family, int weight, String effect, List<RankBand> bands) {
    public static final int TIERS = 5;
    private static final String KEY = "[a-z][a-z0-9_]{0,63}";

    public ImprintDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(family);
        Objects.requireNonNull(effect);
        bands = List.copyOf(bands);
        if (!id.matches(KEY) || !family.matches(KEY)) throw new IllegalArgumentException("Invalid imprint id or family: " + id);
        if (name.isBlank() || effect.isBlank()) throw new IllegalArgumentException("Imprint needs a name and an effect: " + id);
        if (weight < 1) throw new IllegalArgumentException("Imprint weight must be positive: " + id);
        if (bands.size() != TIERS)
            throw new IllegalArgumentException("Imprint must define exactly " + TIERS + " tier bands: " + id);
        for (int i = 1; i < bands.size(); i++) {
            if (bands.get(i).min() <= bands.get(i - 1).max())
                throw new IllegalArgumentException("Tier bands must strictly increase without overlap: " + id);
        }
    }

    /** The roll band of a tier, 1 to {@link #TIERS}. */
    public RankBand band(int tier) {
        if (tier < 1 || tier > TIERS) throw new IllegalArgumentException("Tier outside 1-" + TIERS + ": " + tier);
        return bands.get(tier - 1);
    }
}
