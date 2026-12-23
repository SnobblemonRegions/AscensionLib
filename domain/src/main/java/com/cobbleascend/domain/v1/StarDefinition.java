package com.cobbleascend.domain.v1;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One kind of star: the socket it fits, the words it adds to a rule, and its hand-written corrupted versions.
 *
 * <p>{@code phrase} is a fragment that continues the rule's sentence. A When phrase follows "When", a Then phrase follows the comma, and a
 * Twist or Crown phrase starts with "and" or "but". Corruption changes what a star does, so every definition carries at least one
 * version of each kind of change ({@link Corruption#WARPED}, {@link Corruption#INVERTED}, {@link Corruption#ASCENDED}); none is generated.
 * What a star does in battle is the battle layer's business, keyed by the ids here.
 */
public record StarDefinition(String id, String name, StarSocket socket, String family, String phrase, List<StarVariant> variants) {
    private static final String KEY = "[a-z][a-z0-9_]{0,63}";

    /** A hand-written corrupted version of a star. */
    public record StarVariant(String id, Corruption kind, String phrase) {
        public StarVariant {
            Objects.requireNonNull(id);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(phrase);
            if (!id.matches(KEY)) throw new IllegalArgumentException("Invalid star variant id: " + id);
            if (kind == Corruption.DESTROYED) throw new IllegalArgumentException("A destroyed star has no variant: " + id);
            if (phrase.isBlank()) throw new IllegalArgumentException("A star variant needs a phrase: " + id);
        }
    }

    public StarDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(socket);
        Objects.requireNonNull(family);
        Objects.requireNonNull(phrase);
        variants = List.copyOf(variants);
        if (!id.matches(KEY) || !family.matches(KEY)) throw new IllegalArgumentException("Invalid star id or family: " + id);
        if (name.isBlank() || phrase.isBlank()) throw new IllegalArgumentException("A star needs a name and a phrase: " + id);
        Set<Corruption> covered = EnumSet.noneOf(Corruption.class);
        var seen = new java.util.HashSet<String>();
        for (var variant : variants) {
            covered.add(variant.kind());
            if (!seen.add(variant.id())) throw new IllegalArgumentException("Duplicate variant id: " + variant.id());
        }
        for (var kind : Corruption.CHANGES)
            if (!covered.contains(kind)) throw new IllegalArgumentException("Star " + id + " has no " + kind + " version");
    }

    /** Every corrupted version of one kind, in catalog order. */
    public List<StarVariant> variantsOf(Corruption kind) {
        return variants.stream().filter(v -> v.kind() == kind).toList();
    }

    public StarVariant variant(String variantId) {
        for (var variant : variants) if (variant.id().equals(variantId)) return variant;
        throw new IllegalArgumentException("Unknown variant " + variantId + " of star " + id);
    }
}
