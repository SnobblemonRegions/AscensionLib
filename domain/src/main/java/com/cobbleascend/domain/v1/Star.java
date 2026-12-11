package com.cobbleascend.domain.v1;

import java.util.Objects;

/**
 * One crafted star as an item or a socket holds it: which kind it is and whether it has been corrupted. A plain star carries no variant,
 * a corrupted one names the written version it became, and a destroyed one is a dark husk that does nothing and cannot change again.
 */
public record Star(String definitionId, Corruption corruption, String variantId) {
    public Star {
        Objects.requireNonNull(definitionId);
        if (corruption == null) {
            if (variantId != null) throw new IllegalArgumentException("A plain star has no variant");
        } else if (Corruption.CHANGES.contains(corruption)) {
            if (variantId == null) throw new IllegalArgumentException("A corrupted star must name its version");
        } else if (variantId != null) {
            throw new IllegalArgumentException("A destroyed star has no version");
        }
    }

    public static Star plain(String definitionId) { return new Star(definitionId, null, null); }

    public boolean isPlain() { return corruption == null; }
    public boolean isDestroyed() { return corruption == Corruption.DESTROYED; }
    /** True once a Voidglass has been used on it, whatever the outcome: a star is corrupted at most once. */
    public boolean isCorrupted() { return corruption != null; }
}
