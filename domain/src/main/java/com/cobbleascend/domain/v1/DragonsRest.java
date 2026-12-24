package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** The Dragon's Rest (docs/EXPEDITIONS-DESIGN.md): a giant skeleton in the Nether and the dig that poachers took over. Its goal, its steps, the four ribs and the field notes. */
public final class DragonsRest {
    private DragonsRest() {}

    public static final String GANG = "gang", NOTES = "notes", SKELETON = "skeleton";
    /** The posts of the two foremen, and their marks in {@link #GANG}. Written into saves: never rename. */
    public static final String CAMP = "camp", PIT = "pit";
    /** The gaps in the skeleton are numbered from the skull to the tail, 1 to this. */
    public static final int GAPS = 4;

    public static final Expedition EXPEDITION = new Expedition("dragons_rest", "The Dragon's Rest",
            "Poachers have taken over this dig. Beat their foremen, put the dragon's missing ribs back, and drive their boss out of its jaws.",
            "Dragon Scales, rare fossils and the TMs of dragons",
            List.of(
                    new Expedition.Step(GANG, "Beat the poachers' two foremen", Set.of(CAMP, PIT), Set.of(), "", List.of(
                            "Trapper Thorne runs the camp between the ribs. Follow the lamps from the tail.",
                            "Digger Gall is down in the dig pit, on the right behind the ribs.")),
                    new Expedition.Step(NOTES, "Read the field notes", Set.of("1", "2", "3"), Set.of(), SKELETON, List.of(
                            "Professor Odell kept one note at the tail. The poachers have the other two.",
                            "One note is in the camp between the ribs, one on the platform beside the neck: a ladder leads up.")),
                    new Expedition.Step(SKELETON, "Put the missing ribs back", Set.of(Expedition.DONE), Set.of(), "", List.of(
                            "Four crates hold one rib each. Take a rib from its crate and carry it to one of the four gaps in the left row of ribs.",
                            "The notes say which rib sat where. Gap 1 is nearest the skull, gap 4 nearest the tail. A rib in the wrong gap can be taken out again.")),
                    new Expedition.Step(Expedition.LEAD, "Face Boss Varga", Set.of(Expedition.DONE), Set.of(GANG, SKELETON), "", List.of(
                            "Boss Varga stands in the dragon's jaws, at the far end of the cave.",
                            "Follow the lamps along the left side of the skull and round to its front. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault in the dragon's throat", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "Walk into the dragon's mouth, past where Varga stood.",
                            "The vault chest stands at the end of the red carpet."))),
            Set.of("skull", "spine", "burrow"));

    /** The four missing ribs, told apart by colour. The names are part of generated chunks and saves: append only, never rename. */
    public enum Rib {
        PALE("pale", "Pale Rib"), BURNT("burnt", "Burnt Rib"), AMBER("amber", "Amber Rib"), RED("red", "Red Rib");

        private final String id, title;

        Rib(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Rib> of(String id) {
            return Arrays.stream(values()).filter(rib -> rib.id.equals(id)).findFirst();
        }
    }

    /** What a note can say about the ribs. */
    public enum Relation { NEAREST_SKULL, NEAREST_TAIL, RIGHT_BEHIND, FURTHER_FORWARD }

    /** One field note. {@code other} is the rib it is compared with, for the two relations that need one. */
    public record Note(Relation relation, Rib rib, Optional<Rib> other) {
        /** Whether ribs in this order, from the skull to the tail, agree with it. */
        public boolean fits(List<Rib> order) {
            int at = order.indexOf(rib);
            return switch (relation) {
                case NEAREST_SKULL -> at == 0;
                case NEAREST_TAIL -> at == order.size() - 1;
                case RIGHT_BEHIND -> at == order.indexOf(other.orElseThrow()) + 1;
                case FURTHER_FORWARD -> at < order.indexOf(other.orElseThrow());
            };
        }

        public String text() {
            return "the " + rib.title() + switch (relation) {
                case NEAREST_SKULL -> " sat nearest the skull";
                case NEAREST_TAIL -> " sat nearest the tail";
                case RIGHT_BEHIND -> " sat right behind the " + other.orElseThrow().title() + ", on its tail side";
                case FURTHER_FORWARD -> " sat somewhere nearer the skull than the " + other.orElseThrow().title();
            };
        }
    }

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** Where the ribs belong for this player here, from the skull to the tail. Everyone has their own. */
    public static List<Rib> order(String site, UUID player) {
        var ribs = new ArrayList<>(Arrays.asList(Rib.values()));
        Collections.shuffle(ribs, random("dragons_rest", site, player));
        return List.copyOf(ribs);
    }

    /** Every order the ribs could be in. */
    static List<List<Rib>> orders() {
        var out = new ArrayList<List<Rib>>();
        for (var a : Rib.values()) for (var b : Rib.values()) for (var c : Rib.values()) for (var d : Rib.values())
            if (List.of(a, b, c, d).stream().distinct().count() == GAPS) out.add(List.of(a, b, c, d));
        return out;
    }

    private static boolean settles(List<Note> notes) {
        return orders().stream().filter(order -> notes.stream().allMatch(note -> note.fits(order))).count() == 1;
    }

    /** The three notes as this player finds them. All three together fit one order, and any two of them more than one. */
    public static List<Note> notes(String site, UUID player) {
        var order = order(site, player);
        var all = new ArrayList<Note>();
        all.add(new Note(Relation.NEAREST_SKULL, order.getFirst(), Optional.empty()));
        all.add(new Note(Relation.NEAREST_TAIL, order.getLast(), Optional.empty()));
        for (int front = 0; front < order.size(); front++)
            for (int back = front + 1; back < order.size(); back++)
                all.add(back == front + 1 ? new Note(Relation.RIGHT_BEHIND, order.get(back), Optional.of(order.get(front)))
                        : new Note(Relation.FURTHER_FORWARD, order.get(front), Optional.of(order.get(back))));
        Collections.shuffle(all, random("dragons_rest/notes", site, player));
        for (int a = 0; a < all.size(); a++) for (int b = a + 1; b < all.size(); b++) for (int c = b + 1; c < all.size(); c++) {
            Note x = all.get(a), y = all.get(b), z = all.get(c);
            if (settles(List.of(x, y, z)) && !settles(List.of(x, y)) && !settles(List.of(y, z)) && !settles(List.of(x, z))) return List.of(x, y, z);
        }
        throw new IllegalStateException("No three notes settle " + order);
    }

    /** The ribs as one player has them: which gap holds which, and the one they carry. */
    public record Bones(Map<Integer, Rib> set, Optional<Rib> hand) {
        public static final Bones NONE = new Bones(Map.of(), Optional.empty());

        public Bones {
            set = Collections.unmodifiableMap(new TreeMap<>(set));
        }

        /** Takes a rib from its crate; one already carried goes back to its own. A rib that sits in a gap stays there. */
        public Bones take(Rib rib) {
            return set.containsValue(rib) ? this : new Bones(set, Optional.of(rib));
        }

        /** Uses a gap: the rib carried goes in, and the one that was in it comes out. */
        public Bones swap(int gap) {
            if (gap < 1 || gap > GAPS) return this;
            var next = new TreeMap<>(set);
            var out = Optional.ofNullable(next.remove(gap));
            hand.ifPresent(rib -> next.put(gap, rib));
            return new Bones(next, out);
        }

        public boolean full() { return set.size() == GAPS; }

        public boolean right(List<Rib> order) {
            for (int gap = 1; gap <= GAPS; gap++) if (set.get(gap) != order.get(gap - 1)) return false;
            return true;
        }

        /** As it is written into saves: "1:pale", "hand:red". */
        public List<String> save() {
            var out = new ArrayList<String>();
            set.forEach((gap, rib) -> out.add(gap + ":" + rib.id()));
            hand.ifPresent(rib -> out.add("hand:" + rib.id()));
            return out;
        }

        /** Leaves out what makes no sense: an unknown rib, a gap that is not there, a rib in two places. */
        public static Bones load(List<String> saved) {
            var set = new TreeMap<Integer, Rib>();
            Optional<Rib> hand = Optional.empty();
            for (var entry : saved) {
                var parts = entry.split(":", 2);
                var rib = parts.length == 2 ? Rib.of(parts[1]) : Optional.<Rib>empty();
                if (rib.isEmpty() || set.containsValue(rib.get()) || hand.equals(rib)) continue;
                if (parts[0].equals("hand")) hand = rib;
                else if (parts[0].matches("[1-" + GAPS + "]")) set.putIfAbsent(Integer.parseInt(parts[0]), rib.get());
            }
            return new Bones(set, hand);
        }
    }
}
