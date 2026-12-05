package com.cobbleascend.domain.v1;

import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * The Yuletide affixes of the Snobblemas 2026 event (CobbleTowers P60, Tinselpeak; owner decisions of 4 Dec 2026): ten event-only powers bought with
 * Tinsel. A Yuletide sits in the same event slot as a Haunting ({@link EventFamily}): a Pokemon holds one event power at most, and rolling a
 * Yuletide replaces a Haunting it had. Pure rules, as {@link Hauntings}: what exists, how a roll is drawn, what a roll costs. The effects are in the
 * Showdown module (ascension-fx.js), built from the operations it already has (heal, cure, stat stage, weather, typed damage).
 *
 * <p>A roll first draws a Rare with a {@value #RARE_PERMILLE} in 1000 chance (North Star 25, Gift of Snow 15), and otherwise one of the eight
 * Commons by weight. The draw is a function of a seed, so a retried operation lands on the same Yuletide.
 */
public final class Yuletides {
    /** Out of 1000: the chance one roll is a Rare Yuletide. */
    public static final int RARE_PERMILLE = 40;
    /** The cost of the 1st, 2nd, 3rd and later rolls on one Pokemon, in Tinsel (owner, 4 Dec: 10, 30, 50, 80, then 80). */
    private static final long[] COSTS = {10, 30, 50, 80};

    private static final List<Hauntings.Haunting> ALL = List.of(
            new Hauntings.Haunting("hearthglow", "Hearthglow", false, 16, "At the end of each turn below half HP, restores 1/16 of its max HP."),
            new Hauntings.Haunting("cocoa_warmth", "Cocoa Warmth", false, 14, "Cannot be frozen, and takes 10% less damage from Ice moves."),
            new Hauntings.Haunting("jingle", "Jingle", false, 12, "When it knocks out a foe, its Sp. Atk rises by one stage."),
            new Hauntings.Haunting("peppermint", "Peppermint", false, 12, "Once per battle, cures its own status at the end of a turn."),
            new Hauntings.Haunting("mitten_guard", "Mitten Guard", false, 12, "The first contact hit it takes each battle deals 15% less."),
            new Hauntings.Haunting("snowball_volley", "Snowball Volley", false, 12, "Its Ice moves deal 10% more damage."),
            new Hauntings.Haunting("fireside", "Fireside", false, 12, "Its Fire moves deal 10% more damage."),
            new Hauntings.Haunting("sleigh_bells", "Sleigh Bells", false, 10, "The first time it enters the field each battle, its Speed rises by one stage."),
            new Hauntings.Haunting("north_star", "North Star", true, 25, "Once per battle, a hit that would knock it out leaves it at 1 HP instead."),
            new Hauntings.Haunting("gift_of_snow", "Gift of Snow", true, 15, "Starts Snow for 5 turns when it enters the field; its Ice moves deal 20% more in Snow."));

    private Yuletides() {}

    /** Every Yuletide, Commons first. */
    public static List<Hauntings.Haunting> all() { return ALL; }

    public static Optional<Hauntings.Haunting> byId(String id) {
        for (var yuletide : ALL) if (yuletide.id().equals(id)) return Optional.of(yuletide);
        return Optional.empty();
    }

    /** The Yuletide a seed draws: deterministic, so a replayed operation gets the same result. */
    public static Hauntings.Haunting roll(long seed) {
        var random = new SplittableRandom(seed);
        int draw = random.nextInt(1000);
        if (draw < RARE_PERMILLE) {
            int within = draw;
            for (var yuletide : ALL) {
                if (!yuletide.rare()) continue;
                if (within < yuletide.weight()) return yuletide;
                within -= yuletide.weight();
            }
        }
        int pick = random.nextInt(100);
        for (var yuletide : ALL) {
            if (yuletide.rare()) continue;
            if (pick < yuletide.weight()) return yuletide;
            pick -= yuletide.weight();
        }
        throw new IllegalStateException("The Common weights do not add up to 100");
    }

    /**
     * The number the Showdown module reads from the effect's percent field: the damage percents of Cocoa Warmth, Mitten Guard, Snowball Volley,
     * Fireside and Gift of Snow. The others are fixed in the module and travel as a plain "on" flag (1).
     */
    public static int effectPercent(String id) {
        return switch (id) {
            case "cocoa_warmth", "snowball_volley", "fireside" -> 10;
            case "mitten_guard" -> 15;
            case "gift_of_snow" -> 20;
            default -> 1;
        };
    }

    /** What the next roll costs, given how many Yuletide rolls this Pokemon has had already (0 for its first). */
    public static long cost(int rollsSoFar) {
        if (rollsSoFar < 0) throw new IllegalArgumentException("rolls cannot be negative");
        return COSTS[Math.min(rollsSoFar, COSTS.length - 1)];
    }
}
