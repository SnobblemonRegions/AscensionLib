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
import java.util.stream.Collectors;

/** The Chorus Worldtree (docs/EXPEDITIONS-DESIGN.md): a chorus plant the size of a hill, a village on its boughs, and a tune that makes it bloom. Its goal, its steps and the tune. */
public final class ChorusWorldtree {
    private ChorusWorldtree() {}

    public static final String CLIMB = "climb", VERSES = "verses", BELLS = "bells";

    public static final Expedition EXPEDITION = new Expedition("chorus_worldtree", "The Chorus Worldtree",
            "The Worldtree has forgotten how to bloom. Climb from deck to deck past its rangers, ring the flower bells in the villagers' tune, and face the Elder in its crown.",
            "Leaf Stones, nature Mints, Bright Powder and the TMs of leaf and root",
            List.of(
                    new Expedition.Step(CLIMB, "Beat the rangers of the tree", Set.of(Ranger.LOWER.post(), Ranger.MIDDLE.post(), Ranger.UPPER.post()), Set.of(), "", List.of(
                            "Follow the walkway up and round the trunk. The tracker names the ranger who has not tested you yet.",
                            "Hazel holds the first deck, Linden the second and Bramble the third. Every deck has a hut with a round roof.")),
                    new Expedition.Step(VERSES, "Learn the villagers' tune", Set.of("1", "2", "3"), Set.of(), BELLS, List.of(
                            "The tune has three verses, and the villagers wrote one down on each deck.",
                            "Look for the lit music stand beside the hut: verse 1 on the first deck, verse 2 on the second, verse 3 on the third.")),
                    new Expedition.Step(BELLS, "Ring the flower bells", Set.of(Expedition.DONE), Set.of(CLIMB), "", List.of(
                            "Four flower bells hang on a deck of their own. A hanging bridge leads there from the third deck.",
                            "Ring the three notes of verse 1 in their order, then verse 2, then verse 3. After a wrong verse, ring that verse again. The songbook beside the bells repeats what you have read.")),
                    new Expedition.Step(Expedition.LEAD, "Face Elder Yarrow", Set.of(Expedition.DONE), Set.of(BELLS), "", List.of(
                            "The Elder waits inside the great flower at the very top of the tree.",
                            "Go back over the hanging bridge and follow the walkway on from the third deck to its end. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault in the crown", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "Behind the Elder stands the heart of the flower, and it has a door.",
                            "The vault chest is inside, in the middle of the crown."))),
            Set.of("roots", "hollow", "bough"));

    /** The three who test whoever climbs. The post is also their mark in {@link #CLIMB}, and written into saves: never rename. */
    public enum Ranger {
        LOWER("lower", "Ranger Hazel", "on the first deck"),
        MIDDLE("middle", "Ranger Linden", "on the second deck"),
        UPPER("upper", "Ranger Bramble", "on the third deck");

        private final String post, title, where;

        Ranger(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Ranger> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(ranger -> !beaten.contains(ranger.post)).toList();
        }
    }

    /** The order is part of every player's tune and the ids are written into chunks and saves: append only. */
    public enum Bell {
        RED("red", "Red"), GOLD("gold", "Gold"), BLUE("blue", "Blue"), WHITE("white", "White");

        private final String id, title;

        Bell(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Bell> of(String id) { return Arrays.stream(values()).filter(bell -> bell.id.equals(id)).findFirst(); }
    }

    /** A tune has this many verses of this many notes. */
    public static final int VERSE_COUNT = 3, NOTES = 3;

    /** "Red, Blue, Red". */
    public static String text(List<Bell> notes) { return notes.stream().map(Bell::title).collect(Collectors.joining(", ")); }

    /** What ringing a bell did: one more note, or a third one that finished a verse, spoilt it, or finished the tune. */
    public enum Outcome { NOTE, WRONG, VERSE, DONE }

    /** @param verses how many have been rung right; @param notes what has been rung of the next one */
    public record Ringing(int verses, List<Bell> notes) {
        public static final Ringing NONE = new Ringing(0, List.of());

        public Ringing {
            if (verses < 0 || verses > VERSE_COUNT || notes.size() >= NOTES) throw new IllegalArgumentException(verses + " verses and " + notes);
            notes = verses == VERSE_COUNT ? List.of() : List.copyOf(notes);
        }

        /** Rings a bell. The tree answers whole verses only: if single notes were told right from wrong, nobody would have to learn the tune. */
        public Rung ring(Bell bell, List<List<Bell>> tune) {
            if (verses == VERSE_COUNT) return new Rung(this, Outcome.DONE);
            var rung = new ArrayList<>(notes);
            rung.add(bell);
            if (rung.size() < NOTES) return new Rung(new Ringing(verses, rung), Outcome.NOTE);
            if (!rung.equals(tune.get(verses))) return new Rung(new Ringing(verses, List.of()), Outcome.WRONG);
            return new Rung(new Ringing(verses + 1, List.of()), verses + 1 == VERSE_COUNT ? Outcome.DONE : Outcome.VERSE);
        }

        /** As it is written into saves: "1", "red", "gold". */
        public List<String> save() {
            var out = new ArrayList<>(List.of(String.valueOf(verses)));
            for (var note : notes) out.add(note.id());
            return out;
        }

        /** Anything that makes no sense starts the tune again. */
        public static Ringing load(List<String> saved) {
            if (saved.isEmpty() || !saved.getFirst().matches("[0-" + VERSE_COUNT + "]") || saved.size() > NOTES) return NONE;
            var notes = saved.stream().skip(1).map(Bell::of).toList();
            return notes.stream().allMatch(Optional::isPresent) ? new Ringing(saved.getFirst().charAt(0) - '0', notes.stream().map(Optional::orElseThrow).toList()) : NONE;
        }
    }

    public record Rung(Ringing now, Outcome outcome) {}

    /** Every verse worth singing: one bell three times over is not a tune. */
    static final List<List<Bell>> SINGABLE = singable();

    private static List<List<Bell>> singable() {
        var all = new ArrayList<List<Bell>>();
        for (var a : Bell.values()) for (var b : Bell.values()) for (var c : Bell.values()) if (a != b || b != c) all.add(List.of(a, b, c));
        return List.copyOf(all);
    }

    /** The tune as this player finds it here: three verses, no two alike. Everyone has their own. */
    public static List<List<Bell>> tune(String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes(("chorus_worldtree|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        var verses = new ArrayList<>(SINGABLE);
        Collections.shuffle(verses, new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits()));
        return List.copyOf(verses.subList(0, VERSE_COUNT));
    }
}
