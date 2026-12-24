package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The Mirrored Temple (docs/EXPEDITIONS-DESIGN.md): a white temple, its dark twin upside down beneath it, and six pairs of lamps. Its goal, its steps and the lamps. */
public final class MirroredTemple {
    private MirroredTemple() {}

    public static final String GUARDIANS = "guardians", LAMPS = "lamps";

    public static final Expedition EXPEDITION = new Expedition("mirrored_temple", "The Mirrored Temple",
            "Two temples share one island, white above and black below. Beat the guardian on each side of the rift, make the lamps above burn like those below, and face the Oracle.",
            "Dawn and Shiny Stones, both Scrolls, Destiny Knots and the TMs of shadow and masks",
            List.of(
                    new Expedition.Step(GUARDIANS, "Beat the guardians of both temples", Set.of(Guardian.LIGHT.post(), Guardian.DARK.post()), Set.of(), "", List.of(
                            "One guardian stands in the white hall, the other in the dark temple under the island.",
                            "The rift in the middle of the white hall leads down. Take its stair, or leap into the light: the pool at the bottom catches you.")),
                    new Expedition.Step(LAMPS, "Light the white lamps as the dark ones burn", Set.of(Expedition.DONE), Set.of(GUARDIANS), "", List.of(
                            "Six lamps hang from the ceiling of the dark hall. Look up: some of them burn. Each has its twin in the white hall, right above it.",
                            "Remember the lamps that burn below; the signs under them have their names. Then take the stair up, light the same ones in the white hall and put out the others.")),
                    new Expedition.Step(Expedition.LEAD, "Face Oracle Hannah", Set.of(Expedition.DONE), Set.of(LAMPS), "", List.of(
                            "The gate of the dark sanctuary is open. It is in the dark temple, behind the rift.",
                            "Go down once more and walk past where Guardian Natan stands. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault in the dark sanctuary", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The vault is in the sanctuary where the Oracle stands.",
                            "Walk past the Oracle to the back wall. The chest stands under the great Poke Ball."))),
            Set.of("arch", "crypt", "roof"));

    /** The two who hold the temples. The post is also their mark in {@link #GUARDIANS}, and written into saves: never rename. */
    public enum Guardian {
        LIGHT("light", "Guardian Aviva", "in the white hall"),
        DARK("dark", "Guardian Natan", "in the dark temple");

        private final String post, title, where;

        Guardian(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Guardian> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(guardian -> !beaten.contains(guardian.post)).toList();
        }
    }

    /** The order is part of every player's answer and the ids are written into chunks and saves: append only. */
    public enum Lamp {
        SUN("sun", "Sun"), FLAME("flame", "Flame"), LEAF("leaf", "Leaf"), MOON("moon", "Moon"), WAVE("wave", "Wave"), STAR("star", "Star");

        private final String id, title;

        Lamp(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Lamp> of(String id) { return Arrays.stream(values()).filter(lamp -> lamp.id.equals(id)).findFirst(); }
    }

    /** How many lamps burn below, at least and at most: never none, never all. */
    public static final int FEWEST = 2, MOST = 4;

    /** "Sun, Wave", or "none". */
    public static String text(Collection<Lamp> lamps) {
        return lamps.isEmpty() ? "none" : lamps.stream().sorted().map(Lamp::title).collect(Collectors.joining(", "));
    }

    /** The lamps that are lit after somebody has touched this one. */
    public static Set<Lamp> touch(Set<Lamp> lit, Lamp lamp) {
        var now = copy(lit);
        if (!now.remove(lamp)) now.add(lamp);
        return Collections.unmodifiableSet(now);
    }

    /** As it is written into saves. */
    public static List<String> save(Set<Lamp> lit) { return lit.stream().sorted().map(Lamp::id).toList(); }

    /** Anything that is no lamp is left out. */
    public static Set<Lamp> load(List<String> saved) {
        return Collections.unmodifiableSet(copy(saved.stream().map(Lamp::of).flatMap(Optional::stream).toList()));
    }

    /** The lamps that burn in the dark temple as this player sees it. Everyone sees others. */
    public static Set<Lamp> burning(String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes(("mirrored_temple|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        var random = new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
        var lamps = new ArrayList<>(List.of(Lamp.values()));
        Collections.shuffle(lamps, random);
        return Collections.unmodifiableSet(copy(lamps.subList(0, FEWEST + random.nextInt(MOST - FEWEST + 1))));
    }

    private static EnumSet<Lamp> copy(Collection<Lamp> lamps) {
        var out = EnumSet.noneOf(Lamp.class);
        out.addAll(lamps);
        return out;
    }
}
