package com.ascensionlib.station;

import com.cobbleascend.domain.v1.WagerAltar;
import java.util.List;
import java.util.Random;

/**
 * What a wish at the shrine shows, apart from Minecraft: which three tags come up and when each thing happens. The outcome is already decided and paid
 * when this runs; nothing here can change it.
 *
 * <p>Three matching Wishing Stars are the great wish, Comet Shards a bright wish, Crescent Moons a small one. A miss draws its three tags uniformly from
 * all five symbols and only rejects three of a kind, so two matching tags come up as often as chance makes them and no more: the shrine never stages a
 * near miss.
 */
final class RiteScript {
    static final int STAR = 0, COMET = 1, MOON = 2, CLOUD = 3, SPARK = 4, BLANK = 5;
    static final String[] SYMBOLS = {"★", "☄", "☾", "☁", "✦"};
    /** Ink on the tags' cream paper, one per symbol. */
    static final int[] INK = {0xB07A06, 0x136F8C, 0x3B3F8F, 0x6B6F78, 0xA8466B};

    // ticks from the moment the offering is made
    static final int LIGHT_FROM = 14, LIGHT_GAP = 8, TAGS_APPEAR = 62, FIRST_TURN = 92, TURN_GAP = 18, SLOW_EXTRA = 22, TO_REVEAL = 14, LINGER = 60;

    /** The hung tags start flipping this long after the offering, and a flip takes this long. */
    static final int SPIN_FROM = TAGS_APPEAR + 6, FLIP = 5;

    /** A lost wish stays up this long after the reveal instead, so Jirachi's laugh can be read. */
    static final int LINGER_LOST = 90;
    /** Jirachi starts laughing this long after a lost reveal, and hops this many times, this many ticks each. */
    static final int LAUGH_AFTER = 8, HOPS = 5, HOP_TICKS = 8;
    /** How long the meter stays over a player's hotbar once it appears, in ticks: 15 seconds, then it fades. */
    static final int BAR_TICKS = 15 * 20;

    /** Whether a meter line first shown at tick {@code since} is still wanted at tick {@code now}. */
    static boolean barShowing(long since, long now) { return now - since < BAR_TICKS; }

    /** Jirachi's waking show after the wish that fills the meter: lamps, a comet and a burst. */
    static final int WAKING_TICKS = 96;

    /** How high each hop of the laugh goes, in blocks: small, so the cord stays in its hands. */
    static final float HOP = 0.15f;

    /** What Jirachi says when a wish is lost, one at random. Short: each is read off a bubble over its head. */
    static final List<String> BANTER = List.of(
            "Teehee! Maybe next time!",
            "So close! Well... not really. Maybe next time!",
            "The stars were napping! Maybe next time!",
            "Hehe, I'll look after that. Maybe next time!",
            "Aww, don't pout! Maybe next time!");

    private RiteScript() {}

    static boolean lost(int[] tags) { return tags[0] != tags[1] || tags[1] != tags[2]; }

    static int[] tags(WagerAltar.PrizeClass prize, Random random) {
        int match = switch (prize) {
            case JACKPOT -> STAR;
            case BIG -> COMET;
            case SMALL -> MOON;
            case NOTHING -> -1;
        };
        if (match >= 0) return new int[] {match, match, match};
        int[] tags = new int[3];
        do {
            for (int i = 0; i < 3; i++) tags[i] = random.nextInt(SYMBOLS.length);
        } while (tags[0] == tags[1] && tags[1] == tags[2]);
        return tags;
    }

    /** When tag {@code i} turns: the third takes longer when the first two match. */
    static int turnAt(int[] tags, int i) {
        return FIRST_TURN + TURN_GAP * i + (i == 2 && tags[0] == tags[1] ? SLOW_EXTRA : 0);
    }

    /**
     * When tag {@code i} flips over while it waits to be turned, showing {@link #spinFace} each time: a flip every {@code FLIP} ticks (slower for a third
     * tag that could make three of a kind), each over before the turn that lands it begins.
     */
    static java.util.List<Integer> spins(int[] tags, int i) {
        int step = i == 2 && tags[0] == tags[1] ? FLIP + 3 : FLIP;
        var spins = new java.util.ArrayList<Integer>();
        for (int at = SPIN_FROM + 2 * i; at + FLIP <= turnAt(tags, i) - 4; at += step) spins.add(at);
        return spins;
    }

    /** The symbol the {@code n}th flip of tag {@code i} shows: round the five in turn, each tag from its own place. It says nothing about the outcome. */
    static int spinFace(int i, int n) { return Math.floorMod(2 * i + n, SYMBOLS.length); }

    static int revealAt(int[] tags) { return turnAt(tags, 2) + TO_REVEAL; }

    static int endAt(int[] tags) { return revealAt(tags) + (lost(tags) ? LINGER_LOST : LINGER); }
}
