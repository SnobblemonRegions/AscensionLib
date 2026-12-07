package com.cobbleascend.store;

/** Every kind of committed operation the store records. */
public enum Kind {
    ACQUIRE, MIGRATE, GRANT, SPEND, ASSEMBLE_CATALYST,
    OBSERVE_LEVEL, UPGRADE, REFORGE, REFINE, PROMOTE, INSTALL_UNIQUE, REPLACE_UNIQUE,
    AWARD_ATTUNEMENT, FUSE, USE_SIGIL, PERFECT, OVERREACH, MINT_VOUCHER, REDEEM_VOUCHER, RESPEC_RANKS, RESPEC_UNIQUE, EXCHANGE, HAUNT, UNBOND,
    /** Imprints (docs/IMPRINTS-DESIGN.md): the free Imprint a prestige grants, and a paid reroll of a Pokemon's Imprints. */
    GRANT_IMPRINT, REROLL_IMPRINTS
}
