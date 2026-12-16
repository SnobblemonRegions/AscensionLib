package com.ascensionlib.station;

import com.cobbleascend.domain.v1.WagerAltar;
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
    static final int STAR = 0, COMET = 1, MOON = 2, CLOUD = 3, SPARK = 4;
    static final String[] SYMBOLS = {"★", "☄", "☾", "☁", "✧"};
    /** Ink on the tags' cream paper, one per symbol. */
    static final int[] INK = {0xB07A06, 0x136F8C, 0x3B3F8F, 0x6B6F78, 0xA8466B};

    // ticks from the moment the offering is made
    static final int LIGHT_FROM = 14, LIGHT_GAP = 8, TAGS_APPEAR = 62, FIRST_TURN = 76, TURN_GAP = 18, SLOW_EXTRA = 22, TO_REVEAL = 14, LINGER = 60;

    private RiteScript() {}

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

    static int revealAt(int[] tags) { return turnAt(tags, 2) + TO_REVEAL; }

    static int endAt(int[] tags) { return revealAt(tags) + LINGER; }
}
