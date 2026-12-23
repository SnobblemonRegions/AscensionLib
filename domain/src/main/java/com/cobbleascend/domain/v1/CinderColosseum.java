package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Cinder Colosseum (docs/EXPEDITIONS-DESIGN.md): an old League arena in the Nether. Its goal, its steps, the bracket and the braziers' order. */
public final class CinderColosseum {
    private CinderColosseum() {}

    public static final String ROUNDS = "rounds", CARVINGS = "carvings", FLAMES = "flames";

    public static final Expedition EXPEDITION = new Expedition("cinder_colosseum", "The Cinder Colosseum",
            "The Ember Cup is still fought here. Win its three rounds, rekindle the four braziers, and face the Champion.",
            "Choice Bands, Life Orbs, Focus Sashes and the TMs of fighters",
            List.of(
                    new Expedition.Step(ROUNDS, "Win the Ember Cup", Set.of("1", "2", "3"), Set.of(), "", List.of(
                            "The duelists wait on the arena floor, straight through the gate. Walk up to the one the tracker names.",
                            "Kell stands to the left of the lava, Amara to the right across the bridge, Rusk at the far end. They battle in that order.")),
                    new Expedition.Step(CARVINGS, "Read the old carvings", Set.of("1", "2", "3"), Set.of(), FLAMES, List.of(
                            "Three stone tablets stand in the stands. Stairs lead up from the left and the right of the arena floor.",
                            "Each tablet shows which flame passed its fire to which. One is in the left stand, one in the right, one near the front gate.")),
                    new Expedition.Step(FLAMES, "Rekindle the four braziers", Set.of(Expedition.DONE), Set.of(), "", List.of(
                            "Put the three carvings together: the first flame is the one nobody passed fire to. Then use the four consoles in that order.",
                            "The consoles stand at the foot of the four great pillars. If the order is wrong all four go cold, and you can start again.")),
                    new Expedition.Step(Expedition.LEAD, "Face Champion Vesna", Set.of(Expedition.DONE), Set.of(ROUNDS, FLAMES), "", List.of(
                            "The Champion waits in the box under the great Poke Ball, at the far end of the arena.",
                            "Go up into the stands on either side and walk round to the back: a short stair leads into the box. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault in the trophy hall", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The door behind the Champion leads into the trophy hall.",
                            "The vault chest stands at the end of the red carpet."))),
            Set.of("stall", "arcade", "roof"));

    /** The bracket, in the order it is fought. The post and the mark are written into saves: never rename. */
    public enum Round {
        FIRST("round_1", "1", "Duelist Kell", "to the left of the lava"),
        SECOND("round_2", "2", "Duelist Amara", "to the right, across the bridge"),
        THIRD("round_3", "3", "Duelist Rusk", "at the far end of the arena");

        private final String post, mark, duelist, where;

        Round(String post, String mark, String duelist, String where) {
            this.post = post;
            this.mark = mark;
            this.duelist = duelist;
            this.where = where;
        }

        public String post() { return post; }
        public String mark() { return mark; }
        public String duelist() { return duelist; }
        /** Seen from the front gate. */
        public String where() { return where; }

        public static Optional<Round> ofPost(String post) {
            return Arrays.stream(values()).filter(round -> round.post.equals(post)).findFirst();
        }

        /** The round a player fights next, or empty once they have won the cup. */
        public static Optional<Round> next(Set<String> beaten) {
            return Arrays.stream(values()).filter(round -> !beaten.contains(round.post)).findFirst();
        }
    }

    /** The four braziers. The order is part of every player's answer, and the names are written into saves: append only. */
    public enum Flame {
        EMBER("ember", "Ember"), TIDE("tide", "Tide"), LEAF("leaf", "Leaf"), SPARK("spark", "Spark");

        private final String id, title;

        Flame(String id, String title) {
            this.id = id;
            this.title = title;
        }

        /** Written into generated chunks ({@code brazier_ember}): never rename. */
        public String id() { return id; }
        public String title() { return title; }
    }

    /** What one carving shows: this flame gave its fire to that one. */
    public record HandOff(Flame from, Flame to) {}

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** The order in which this player must light the braziers here. Everyone has their own. */
    public static List<Flame> order(String site, UUID player) {
        var flames = new ArrayList<>(Arrays.asList(Flame.values()));
        Collections.shuffle(flames, random("cinder_colosseum", site, player));
        return List.copyOf(flames);
    }

    /** What the three carvings show this player. Together they give the whole order; the tablets are not in the order of the flames, or two would do. */
    public static List<HandOff> carvings(String site, UUID player) {
        var order = order(site, player);
        var shown = new ArrayList<HandOff>();
        for (int i = 0; i + 1 < order.size(); i++) shown.add(new HandOff(order.get(i), order.get(i + 1)));
        Collections.shuffle(shown, random("cinder_colosseum/carvings", site, player));
        return List.copyOf(shown);
    }
}
