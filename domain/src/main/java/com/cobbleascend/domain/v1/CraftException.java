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
        NOTHING_TO_GRANT,
        /** Stars: the socket is not open at this prestige rank. */
        STAR_ITEM_SPENT,
        STAR_SOCKET_CLOSED,
        /** Stars: the star belongs in a different socket. */
        STAR_WRONG_SOCKET,
        /** Stars: the socket already holds a working star. */
        STAR_SOCKET_FILLED,
        /** Stars: the socket holds no star. */
        STAR_SOCKET_EMPTY,
        /** Stars: a star can be corrupted once, and this one already has been. */
        STAR_ALREADY_CORRUPTED,
        /** Stars: a destroyed star cannot be used, set or corrupted. */
        STAR_DESTROYED,
        /** Stars: no star of this kind exists in the catalog. */
        UNKNOWN_STAR,
        /** Charters: the Charter was destroyed by a corruption. */
        CHARTER_DESTROYED,
        /** Charters: a corrupted Charter takes no more changes. */
        CHARTER_CORRUPTED,
        /** Charters: the Charter is already at the top Charter tier. */
        CHARTER_MAX_TIER,
        /** Charters: there is no modifier in that position to lock. */
        CHARTER_UNKNOWN_MODIFIER,
        /** Charters: no record has this id, so the item is forged. */
        CHARTER_UNKNOWN,
        /** Charters: the Charter already opened its run; this item is a copy or left over. */
        CHARTER_USED,
        /** Charting Atlas: no star has this id. */
        ATLAS_STAR,
        /** Charting Atlas: no route joins the star to a lit one. */
        ATLAS_UNREACHABLE,
        /** Charting Atlas: the star asks for a higher Charter tier. */
        ATLAS_TIER,
        /** Charting Atlas: the player already has a portal open. */
        ATLAS_BUSY,
        /** Charting Atlas: there is no portal of theirs to step through or close. */
        ATLAS_NO_PORTAL,
        /** Charters: the Charter changed since it was shown. */
        CHARTER_CHANGED,
        /** Every rumor on the Charter is already read. */
        CHARTER_SURVEYED,
        /** Charters: a free Charter works only for the player it was given to. */
        CHARTER_NOT_YOURS,
        /** Legends: no tier III star is lit yet, or there is no such legendary. */
        LEGEND_CLOSED,
        /** Legends: the player has none of what this costs. */
        LEGEND_NOT_ENOUGH,
        /** Legends: a try is already under way, or there is none to end. */
        LEGEND_BUSY,
        /** Free Charters: the next one is not ready. */
        FREE_CHARTER_WAIT
    }

    private final Reason reason;

    public CraftException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}
