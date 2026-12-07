package com.cobbleascend.domain.v1;

/** A transition refused by the domain. The reason is a stable code for the future preview/confirm protocol. */
public final class CraftException extends IllegalArgumentException {
    public enum Reason {
        NO_PENDING_CREDIT, MAX_RANK, UNKNOWN_SLOT, NO_ELIGIBLE_AFFIX, INSUFFICIENT_ATTUNEMENT,
        MAX_RARITY, UNKNOWN_UNIQUE, UNIQUE_PRESENT, NO_UNIQUE, SAME_UNIQUE, INVALID_LEVEL,
        INSUFFICIENT_FUNDS, WALLET_OVERFLOW, INVALID_AMOUNT, UNKNOWN_SPECIES,
        FUSION_SAME_POKEMON, FUSION_HOST_RARITY, FUSION_HOST_RANKS, FUSION_DONOR_RARITY, ALREADY_TRANSCENDENT,
        NOT_MAX_RANK, AT_BAND_MAX, NOT_AT_BAND_MAX, SLOT_SEALED, RESPEC_SEALED, NOTHING_TO_RESPEC,
        /** Imprints: the Pokemon has no prestige rank yet, so no Imprint slot is unlocked. */
        NO_IMPRINT_SLOT,
        /** Imprints: a lock was asked for but there is no other Imprint to lock. */
        NOTHING_TO_LOCK,
        /** Imprints: every Imprint family is already taken by the Pokemon's other Imprints. */
        NO_ELIGIBLE_IMPRINT,
        /** Imprints: the prestige rank unlocks no new slot, or the slot it unlocks is already filled. */
        NOTHING_TO_GRANT
    }

    private final Reason reason;

    public CraftException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}
