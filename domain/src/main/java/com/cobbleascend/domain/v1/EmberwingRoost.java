package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Emberwing Roost (docs/EXPEDITIONS-DESIGN.md): a spire with a burning bird on its crown and three cold eggs in its heart. Its goal, its steps and the streams. */
public final class EmberwingRoost {
    private EmberwingRoost() {}

    public static final String CLIMB = "climb", NOTES = "notes", EGGS = "eggs";

    public static final Expedition EXPEDITION = new Expedition("emberwing_roost", "The Emberwing Roost",
            "The great bird sleeps and its three eggs have gone cold. Climb past the wardens, warm the eggs with lava, and face the bird's Keeper.",
            "Fire Stones, Flame Orbs, Heavy-Duty Boots, Razor Claws and the TMs of fire and wing",
            List.of(
                    new Expedition.Step(CLIMB, "Beat the wardens of the spire", Set.of(Warden.LOWER.post(), Warden.UPPER.post(), Warden.HATCHERY.post()), Set.of(), "", List.of(
                            "Follow the stair up and round the spire. The tracker names the warden who has not tested you yet.",
                            "Petra holds the first terrace and Corin the second. Isolde is in the Hatchery, the hall inside the spire right above where the stair begins.")),
                    new Expedition.Step(NOTES, "Read the keepers' notes", Set.of("1", "2", "3"), Set.of(), EGGS, List.of(
                            "Three notes tell how much heat the eggs need.",
                            "One note is on each of the two terraces of the stair, and one is in the Hatchery, beside the door.")),
                    new Expedition.Step(EGGS, "Warm the three eggs", Set.of(Expedition.DONE), Set.of(CLIMB), "", List.of(
                            "Four streams of lava come up in the Hatchery, with a heat of 1, 2, 3 and 4. Turn a sluice to choose the egg its stream runs to. All four must run.",
                            "One note gives the heat of one egg. Work out the other two from it, then share out 1, 2, 3 and 4 so that every egg gets exactly what it needs.")),
                    new Expedition.Step(Expedition.LEAD, "Face Keeper Solenne", Set.of(Expedition.DONE), Set.of(EGGS), "", List.of(
                            "The Keeper waits in the nest on the crown of the spire, at the feet of the bird.",
                            "Leave the Hatchery and follow the stair once more round the spire, to the very top. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault under the bird", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "Behind the Keeper, steps lead down under the bird.",
                            "The vault chest stands at the end of the little room below the nest."))),
            Set.of("falls", "spring", "heart"));

    /** The three who test whoever climbs. The post is also their mark in {@link #CLIMB}, and written into saves: never rename. */
    public enum Warden {
        LOWER("lower", "Warden Petra", "on the first terrace of the stair"),
        UPPER("upper", "Warden Corin", "on the second terrace, half way round and higher up"),
        HATCHERY("hatchery", "Warden Isolde", "in the Hatchery, the hall inside the spire");

        private final String post, title, where;

        Warden(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Warden> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(warden -> !beaten.contains(warden.post)).toList();
        }
    }

    /** The order is part of every player's answer and the ids are written into chunks and saves: append only. */
    public enum Egg {
        RED("red", "Red Egg"), GOLD("gold", "Gold Egg"), PALE("pale", "Pale Egg");

        private final String id, title;

        Egg(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Egg> of(String id) { return Arrays.stream(values()).filter(egg -> egg.id.equals(id)).findFirst(); }
    }

    /** Streams are numbered 1 to this, and a stream's number is its heat. */
    public static final int STREAMS = 4;

    /** Where each stream runs; one that is shut is not in it. */
    public record Flow(Map<Integer, Egg> to) {
        public static final Flow NONE = new Flow(Map.of());

        public Flow {
            for (int stream : to.keySet()) if (stream < 1 || stream > STREAMS) throw new IllegalArgumentException("No stream " + stream);
            to = Map.copyOf(to);
        }

        public Optional<Egg> of(int stream) { return Optional.ofNullable(to.get(stream)); }

        /** One turn of a sluice: shut, then each egg in turn, then shut again. */
        public Flow turn(int stream) {
            var next = new HashMap<>(to);
            int egg = of(stream).map(Egg::ordinal).orElse(-1) + 1;
            if (egg == Egg.values().length) next.remove(stream);
            else next.put(stream, Egg.values()[egg]);
            return new Flow(next);
        }

        public int heat(Egg egg) { return to.entrySet().stream().filter(entry -> entry.getValue() == egg).mapToInt(Map.Entry::getKey).sum(); }

        public boolean full() { return to.size() == STREAMS; }

        public Map<Egg, Integer> heats() {
            var out = new EnumMap<Egg, Integer>(Egg.class);
            for (var egg : Egg.values()) out.put(egg, heat(egg));
            return out;
        }

        /** "Red 4, Gold 2, Pale 0". */
        public String text() {
            return heats().entrySet().stream().map(entry -> entry.getKey().title().replace(" Egg", " ") + entry.getValue()).collect(java.util.stream.Collectors.joining(", "));
        }

        /** As it is written into saves: "1:red", "4:pale". */
        public List<String> save() { return to.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(entry -> entry.getKey() + ":" + entry.getValue().id()).toList(); }

        /** Leaves out what makes no sense. */
        public static Flow load(List<String> saved) {
            var to = new HashMap<Integer, Egg>();
            for (var entry : saved) if (entry.matches("[1-" + STREAMS + "]:.+")) Egg.of(entry.substring(2)).ifPresent(egg -> to.put(entry.charAt(0) - '0', egg));
            return new Flow(to);
        }
    }

    /** One keeper's note: what an egg needs, either outright ({@code than} empty) or against another egg. */
    public record Note(Egg egg, int heat, Optional<Egg> than) {
        public boolean fits(Map<Egg, Integer> needs) { return needs.get(egg) - than.map(needs::get).orElse(0) == heat; }

        public String text() {
            return "the " + egg.title() + " needs " + (than.isEmpty() ? "a heat of exactly " + heat : Math.abs(heat) + (heat > 0 ? " more" : " less") + " heat than the " + than.get().title());
        }
    }

    /** Every way to share out the streams that warms all eggs and that nobody could mistake for another: no other way gives the same heats. */
    static final List<Flow> FAIR = fair();

    private static List<Flow> fair() {
        var all = new ArrayList<Flow>();
        int eggs = Egg.values().length;
        for (int n = 0; n < Math.pow(eggs, STREAMS); n++) {
            var to = new HashMap<Integer, Egg>();
            for (int stream = 1, rest = n; stream <= STREAMS; stream++, rest /= eggs) to.put(stream, Egg.values()[rest % eggs]);
            all.add(new Flow(to));
        }
        return all.stream().filter(flow -> !flow.heats().containsValue(0) && all.stream().filter(other -> other.heats().equals(flow.heats())).count() == 1).toList();
    }

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** Where this player must send the streams here. Everyone has their own. */
    public static Flow answer(String site, UUID player) { return FAIR.get(random("emberwing_roost", site, player).nextInt(FAIR.size())); }

    /** The three notes as this player finds them: one egg's heat, and two comparisons that lead from it to the others. No single note is enough. */
    public static List<Note> notes(String site, UUID player) {
        var needs = answer(site, player).heats();
        var random = random("emberwing_roost/notes", site, player);
        var eggs = new ArrayList<>(Arrays.asList(Egg.values()));
        Collections.shuffle(eggs, random);
        var notes = new ArrayList<Note>();
        notes.add(new Note(eggs.get(0), needs.get(eggs.get(0)), Optional.empty()));
        for (int i = 1; i < eggs.size(); i++) notes.add(new Note(eggs.get(i), needs.get(eggs.get(i)) - needs.get(eggs.get(i - 1)), Optional.of(eggs.get(i - 1))));
        Collections.shuffle(notes, random);
        return List.copyOf(notes);
    }
}
