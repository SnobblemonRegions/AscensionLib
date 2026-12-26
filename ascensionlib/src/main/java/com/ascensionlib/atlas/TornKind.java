package com.ascensionlib.atlas;

import java.util.List;
import java.util.Random;

/** The torn Charters there are, and what may live on each: ordinary Pokemon at their first stage, a little under the player's level cap. */
enum TornKind {
    /** One may be kept, a wild or the prize. */
    ORCHARD(1, 32, 1, false, 2, 5, TornIsles.ORCHARD, List.of("hoppip", "oddish", "bellsprout", "sunkern", "seedot", "lotad", "cherubi", "budew", "skiddo", "bounsweet",
            "fomantis", "gossifleur", "paras", "caterpie", "sewaddle", "combee"), List.of("shroomish", "petilil", "cottonee", "foongus", "applin", "capsakid", "smoliv", "deerling")),
    /** Only the prize may be kept. */
    AURORA(2, 52, 3, true, 1, 4, TornIsles.AURORA, List.of("swinub", "snorunt", "spheal", "seel", "shellder", "snom", "cetoddle", "sneasel", "smoochum"),
            List.of("bergmite", "cubchoo", "snover", "vanillite"));

    /** Pokemon one player may keep of each. */
    static final int CATCHES = 1;

    final int number, opensAt, week;
    final boolean prizeOnly;
    private final int nearest, furthest;
    final TornIsles.Ground ground;
    final List<String> wild, prize;

    TornKind(int number, int opensAt, int week, boolean prizeOnly, int nearest, int furthest, TornIsles.Ground ground, List<String> wild, List<String> prize) {
        this.number = number;
        this.opensAt = opensAt;
        this.week = week;
        this.prizeOnly = prizeOnly;
        this.nearest = nearest;
        this.furthest = furthest;
        this.ground = ground;
        this.wild = wild;
        this.prize = prize;
    }

    /** The one with this number, or null. */
    static TornKind of(int number) {
        for (var kind : values()) if (kind.number == number) return kind;
        return null;
    }

    int wilds() { return ground.homes().size(); }

    /** So far under the cap that it can join the player's team at once. */
    int level(int cap, Random random) { return Math.max(1, cap - nearest - random.nextInt(furthest - nearest + 1)); }

    int prizeLevel(int cap) { return Math.max(1, cap - nearest); }
}
