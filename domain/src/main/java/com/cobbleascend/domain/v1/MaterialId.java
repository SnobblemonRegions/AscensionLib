package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Cost;
import java.util.EnumMap;
import java.util.Map;

/** Stable wallet material identifiers (specification section 4.2). The wallet itself is a later work package. */
public enum MaterialId {
    RESONANCE_DUST("resonance_dust"),
    FACET("facet"),
    ASCENSION_CORE("ascension_core"),
    /**
     * Earned only from raids (balance phase 1, docs/BALANCE-THREAT.md): with Ascension Cores from the Tower it pays for the two top promotions,
     * Overreach and Fusion when the Threat system is on, so both activities matter. Tradable like the Core.
     */
    APEX_SHARD("apex_shard"),
    UNIQUE_FRAGMENT("unique_fragment"),
    UNIQUE_CATALYST("unique_catalyst"),
    /** One use reveals one enemy for one encounter. Only granted as a CobbleTowers reward for now. */
    SCOUTER("scouter"),
    /** One use gives a Pokemon with no profile a profile with a rolled rarity, and is consumed. Rare loot from tower bosses. */
    ASCENSION_SIGIL("ascension_sigil"),
    /** Proof of a personal Tower clear. Never withdrawn as a voucher (design/currency-items.json, "tradable": false); spent on the top-end crafts. */
    TOWER_MARK("tower_mark"),
    /** The Hourglass of Undoing: resets one Pokemon's ranks and gives its upgrade credits back (docs/RESPEC-DESIGN.md). */
    RANK_RESPEC("rank_respec"),
    /** The Unbinding Prism: swaps a Pokemon's Unique for another without a Catalyst or a Mark. */
    UNIQUE_RESPEC("unique_respec"),
    /**
     * Halloween 2026 event material, earned from the CobbleRaids World Boss. Spent on /ascend haunt to give a Pokemon a random Haunting
     * (docs/HALLOWEEN-EVENT-DESIGN.md). Like every material it stays usable and tradable after the event; it just stops being earned.
     */
    SPOOKY_ESSENCE("spooky_essence"),
    /**
     * Snobblemas 2026 event material, earned in CobbleTowers' Tinselpeak (18 Dec to 3 Jan). Spent to give a Pokemon a random Yuletide affix, which
     * shares the event slot with a Haunting (docs/SNOBBLEMAS-EVENT-DESIGN.md). Stays usable and tradable after the event, as Spooky Essence does.
     */
    TINSEL("tinsel"),
    /**
     * Field Research serums (docs/FIELD-RESEARCH-DESIGN.md): crafted at the Research Bench, tradable as vouchers (owner decision 8), but only a
     * player with the serum's research level on a family can arm one for it ({@link Serums}). Ids match {@link Serums.Kind#id}: never rename.
     */
    FLOOR_SERUM("floor_serum"),
    FOCUS_SERUM("focus_serum"),
    PRIME_SERUM("prime_serum"),
    /**
     * Lets a player make one more move of their own, after the free one (docs/SIGNATURE-MOVES.md). Found now and then in a finished Route Charter
     * ({@link CustomMoveSettings}). Tradable like the other loot currencies.
     */
    MASTER_DISC("master_disc"),
    /**
     * Rerolls a prestiged Pokemon's Imprints (docs/IMPRINTS-DESIGN.md): two per tier of the Pokemon's tier ceiling, doubled to lock one Imprint. Dropped
     * now and then by the wild Pokemon beaten in a Charter's run ({@link CharterRules#SHARD_PERCENT}). Tradable like the other loot currencies.
     */
    IMPRINT_SHARD("imprint_shard"),
    /**
     * Corrupts one star set in a constellation socket (docs/STARS-DESIGN.md): the star is warped, inverted, ascended or destroyed. Spent one per
     * corruption inside the corruption's own transaction. Dropped by celestial bosses once meteor events exist; until then granted by an operator.
     * Tradable like the other loot currencies.
     */
    VOIDGLASS("voidglass"),
    /**
     * The core of a fallen star, dropped by a meteor's celestial boss ({@link MeteorRewards}); the season material that crafting a star will spend
     * (docs/STARS-DESIGN.md). Until players can craft stars, an operator grants it. Tradable like the other loot currencies.
     */
    STAR_CORE("star_core"),
    /**
     * Route Charter crafting (docs/CHARTERS-DESIGN.md): reroll, raise the Charter tier, corrupt. Items only: they are spent from the voucher
     * stack and cannot be deposited. Drops come with the Charter runs; until then an operator grants them.
     */
    SURVEYORS_INK("surveyors_ink"),
    CARTOGRAPHERS_SEAL("cartographers_seal"),
    BLACK_INK("black_ink"),
    /**
     * Gives a prestiged Pokemon a tenth of the way back to level 100 (docs/CHARTERS-DESIGN.md, "The boss"). Dropped only by the boss of a Charter
     * run, one win in ten. An item only, like the Charter materials, and tradable; eaten from the stack.
     */
    COSMIC_CANDY("cosmic_candy");

    private final String id;
    MaterialId(String id) { this.id = id; }
    public String id() { return id; }

    public static MaterialId fromId(String id) {
        for (var material : values()) if (material.id.equals(id)) return material;
        throw new IllegalArgumentException("Unknown material: " + id);
    }

    /** Converts a prototype cost into nonzero material entries. */
    public static Map<MaterialId, Long> of(Cost cost) {
        var result = new EnumMap<MaterialId, Long>(MaterialId.class);
        if (cost.dust() > 0) result.put(RESONANCE_DUST, (long) cost.dust());
        if (cost.facets() > 0) result.put(FACET, (long) cost.facets());
        if (cost.cores() > 0) result.put(ASCENSION_CORE, (long) cost.cores());
        if (cost.apex() > 0) result.put(APEX_SHARD, (long) cost.apex());
        return java.util.Collections.unmodifiableMap(result);
    }
}
