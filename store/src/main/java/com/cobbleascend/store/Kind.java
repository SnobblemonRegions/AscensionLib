package com.cobbleascend.store;

/** Every kind of committed operation the store records. */
public enum Kind {
    ACQUIRE, MIGRATE, GRANT, SPEND, ASSEMBLE_CATALYST,
    OBSERVE_LEVEL, UPGRADE, REFORGE, REFINE, PROMOTE, INSTALL_UNIQUE, REPLACE_UNIQUE,
    AWARD_ATTUNEMENT, FUSE, USE_SIGIL, PERFECT, OVERREACH, MINT_VOUCHER, REDEEM_VOUCHER, RESPEC_RANKS, RESPEC_UNIQUE, EXCHANGE, HAUNT, UNBOND,
    /** Field Research (docs/FIELD-RESEARCH-DESIGN.md): research and bound items, Bench studies, serums. */
    RESEARCH, RESEARCH_STUDY, SERUM,
    /** The Reclaimer and the Wager Altar (docs/RECLAIMER-AND-ALTAR.md). */
    RECLAIM, ALTAR,
    /** The Professor's Requests at the Reclaimer (docs/PROFESSOR-REQUESTS.md): a turn-in, a reroll. */
    PROFESSOR_TURN_IN, PROFESSOR_REROLL,
    /** Imprints (docs/IMPRINTS-DESIGN.md): the free Imprint a prestige grants, and a paid reroll of a Pokemon's Imprints. */
    GRANT_IMPRINT, REROLL_IMPRINTS,
    /** Stars (Season Design Bible): set a crafted star in a socket, pry one out (it is destroyed), corrupt one with a Voidglass. */
    PLACE_STAR, PRY_STAR, CORRUPT_STAR, MINT_STAR, CRAFT_STAR,
    /** Route Charters (docs/CHARTERS-DESIGN.md): a new Charter, the three paid changes, and opening its run. */
    MINT_CHARTER, REROLL_CHARTER, UPGRADE_CHARTER, CORRUPT_CHARTER, USE_CHARTER,
    /**
     * Charting Atlas: a portal opened (the Charter is used), stepped through (the star is lit, or for a hunt not yet: ENTER_ATLAS), a hunt finished
     * (the star is lit: CHART_STAR), or the portal closed unused (the Charter comes back).
     */
    OPEN_ATLAS, CHART_STAR, ENTER_ATLAS, RETURN_CHARTER,
    /** One more of a Charter's rumors read, for Surveyor's Ink. */
    SURVEY_CHARTER,
    /** The boss of a Charter run was beaten (a new Charter, and now and then a Cosmic Candy), and a Cosmic Candy eaten. */
    BOSS_SPOILS, EAT_CANDY,
    /** A wild Pokemon beaten in a Charter's run dropped an Imprint Shard. One that drops nothing is not recorded. */
    WILD_SHARD,
    /** The Route Charter a player's first celestial boss leaves them, once ever. */
    FIRST_CHARTER,
    /** The Charter a finished map pays, of the map's own tier. */
    MAP_CHARTER,
    /** The Route Charter a celestial boss drops now and then. One that drops none is not recorded. */
    CELESTIAL_CHARTER,
    /** Charter materials: what a celestial boss drops, and a prestige's reward box. */
    CELESTIAL_MATERIALS, PRESTIGE_BOX,
    /**
     * The legends track (docs/LEGENDS-TRACK.md): a legendary tracked, the marks a finished map leaves, a try begun and ended, a Calling Star made,
     * a legendary caught, and a free Charter taken.
     */
    LEGEND_TRACK, LEGEND_MARKS, LEGEND_TRY, LEGEND_END, LEGEND_STAR, LEGEND_CATCH, FREE_CHARTER,
    /** A meteor paid a player below the last level cap (one Star Core, or nothing any more), and a torn Charter was finished. */
    EARLY_CORE, TORN_CHARTER,
    /**
     * A season (docs/SEASON.md): counts saved together, a lamp's goal made or a lamp lit, the ending written, a chapter's task and its end, and a gift
     * earned. They are not reported to the commit listener. The small ones are removed after a day.
     */
    SEASON, SEASON_SMALL, SEASON_LAMP, SEASON_ENDING, SEASON_CHAPTER, SEASON_GIFT,
    /** A chest or vault of a place in the Nether or the End, opened once by each player. */
    PLACE_CHEST
}
