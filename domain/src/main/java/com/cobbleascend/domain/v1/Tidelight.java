package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Tidelight (docs/EXPEDITIONS-DESIGN.md): a lighthouse in the open sea whose light once woke a pearl in a hall below it. Its goal, its steps and the four mirrors. */
public final class Tidelight {
    private Tidelight() {}

    public static final String LENSES = "lenses", LAMP = "lamp", PEARL = "pearl";

    public static final Expedition EXPEDITION = new Expedition("tidelight", "The Tidelight",
            "Bring the light back to the pearl. Take the lamp's lenses from the wreckers, light it, and send its light through the hall below.",
            "Ice Stones, Never-Melt Ice, Azure Balls, Clear Amulets and the TMs of ice and tide",
            List.of(
                    new Expedition.Step(LENSES, "Take back the lamp's lenses", Set.of(Mate.GANNET.post(), Mate.HOLLIS.post(), Mate.DREDGE.post()), Set.of(), "", List.of(
                            "Three of the wreckers' mates carry a lens each. Walk up to one and battle.",
                            "Gannet guards the steps between the jetty and the tower, Hollis has moved into the keeper's house, and Dredge is at the very top of the tower.")),
                    new Expedition.Step(LAMP, "Light the great lamp", Set.of(Expedition.DONE), Set.of(LENSES), "", List.of(
                            "The lamp is at the top of the tower. The stair winds up from the door.",
                            "The console stands beside the great Poke Ball. Right-click it to put the lenses back.")),
                    new Expedition.Step(PEARL, "Carry the light to the pearl", Set.of(Expedition.DONE), Set.of(LAMP), "", List.of(
                            "The light falls down the glass pipe in the tower to the hall on the sea bed. Follow the stair down, past the door you came in by.",
                            "Right-click a mirror to turn it to the next one. The pearl only wakes to light that has been through all four mirrors, and no light gets through a black sail.",
                            "Look which lines the sails hang across. Start at the mirror the light falls on, and ask of each one: which way is still open?")),
                    new Expedition.Step(Expedition.LEAD, "Face Captain Morwen", Set.of(Expedition.DONE), Set.of(PEARL), "", List.of(
                            "Captain Morwen stands before the great shell, in the hall on the sea bed.",
                            "There is no other way to the pearl's treasure. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the pearl's chest", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The shell has opened. The chest lies in it, at the pearl's foot.",
                            "Walk up the steps in front of the shell."))),
            Set.of("wreck", "cave", "shell"));

    /** The three who took a lens. The post is also their mark in {@link #LENSES}, and written into saves: never rename. */
    public enum Mate {
        GANNET("gannet", "Mate Gannet", "on the steps to the tower"),
        HOLLIS("hollis", "Mate Hollis", "in the keeper's house"),
        DREDGE("dredge", "Mate Dredge", "at the top of the tower");

        private final String post, title, where;

        Mate(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Mate> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(mate -> !beaten.contains(mate.post)).toList();
        }
    }

    // ------------------------------------------------------------------ the mirrors
    /** Where light can go in the hall. The names are written into saves. */
    public enum Spot {
        CORAL("coral", "Coral Mirror"), AMBER("amber", "Amber Mirror"), KELP("kelp", "Kelp Mirror"), TIDE("tide", "Tide Mirror"), PEARL("pearl", "pearl");

        /** The four that can be turned, in the order a player meets them. */
        public static final List<Spot> MIRRORS = List.of(CORAL, AMBER, KELP, TIDE);

        private final String id, title;

        Spot(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Spot> of(String id) { return Arrays.stream(values()).filter(spot -> spot.id.equals(id)).findFirst(); }
    }

    /** The way between two spots, the same both ways. */
    public record Line(Spot one, Spot other) {
        public Line {
            if (one == other) throw new IllegalArgumentException("No line from " + one + " to itself");
            if (one.compareTo(other) > 0) {
                var first = other;
                other = one;
                one = first;
            }
        }
    }

    /** How many black sails hang in a hall. */
    public static final int SAILS = 3;

    /** One player's hall: the mirror the light falls on, and the lines a sail hangs across. */
    public record Hall(Spot first, Set<Line> sails) {
        public Hall { sails = Collections.unmodifiableSet(new LinkedHashSet<>(sails)); }

        public boolean open(Spot from, Spot to) { return !sails.contains(new Line(from, to)); }

        /** Every order of the four mirrors that brings the light to the pearl. */
        public List<List<Spot>> ways() {
            var out = new ArrayList<List<Spot>>();
            follow(new ArrayList<>(List.of(first)), out);
            return out;
        }

        private void follow(List<Spot> way, List<List<Spot>> out) {
            var last = way.getLast();
            if (way.size() == Spot.MIRRORS.size()) {
                if (open(last, Spot.PEARL)) out.add(List.copyOf(way));
                return;
            }
            for (var next : Spot.MIRRORS) {
                if (way.contains(next) || !open(last, next)) continue;
                way.add(next);
                follow(way, out);
                way.removeLast();
            }
        }
    }

    /** Which way each mirror is turned. */
    public record Mirrors(Map<Spot, Spot> facing) {
        public Mirrors {
            var whole = new EnumMap<Spot, Spot>(Spot.class);
            for (var mirror : Spot.MIRRORS) {
                var to = facing.get(mirror);
                whole.put(mirror, to == null || to == mirror ? next(mirror, mirror) : to);
            }
            facing = Collections.unmodifiableMap(whole);
        }

        public Spot of(Spot mirror) { return facing.get(mirror); }

        /** This mirror turned to the next spot. */
        public Mirrors turn(Spot mirror) {
            var now = new EnumMap<>(facing);
            now.put(mirror, next(mirror, of(mirror)));
            return new Mirrors(now);
        }

        private static Spot next(Spot mirror, Spot from) {
            var all = Spot.values();
            var to = all[(from.ordinal() + 1) % all.length];
            return to == mirror ? all[(to.ordinal() + 1) % all.length] : to;
        }

        /** Every mirror turned along this way, and the last to the pearl. */
        public static Mirrors along(List<Spot> way) {
            var facing = new EnumMap<Spot, Spot>(Spot.class);
            for (int i = 0; i < way.size(); i++) facing.put(way.get(i), i + 1 < way.size() ? way.get(i + 1) : Spot.PEARL);
            return new Mirrors(facing);
        }

        /** As it is written into saves. */
        public List<String> save() { return Spot.MIRRORS.stream().map(mirror -> mirror.id() + ">" + of(mirror).id()).toList(); }

        /** Anything that makes no sense is left out; a mirror nothing is known about stands as in {@code start}. */
        public static Mirrors load(List<String> saved, Mirrors start) {
            var facing = new EnumMap<>(start.facing);
            for (var line : saved) {
                var parts = line.split(">", -1);
                if (parts.length != 2) continue;
                var mirror = Spot.of(parts[0]).filter(Spot.MIRRORS::contains);
                var to = Spot.of(parts[1]);
                if (mirror.isPresent() && to.isPresent() && mirror.get() != to.get()) facing.put(mirror.get(), to.get());
            }
            return new Mirrors(facing);
        }
    }

    /** What became of the light. */
    public enum End { AWAKE, TOO_FEW, SAIL, ROUND }

    /**
     * The light's way through the hall.
     *
     * @param through the mirrors it went through, the first one first
     * @param to      where the last of them sent it
     * @param end     whether it woke the pearl, reached it through too few mirrors, was stopped by a sail, or fell on a mirror it had already been through
     */
    public record Beam(List<Spot> through, Spot to, End end) {}

    public static Beam shine(Hall hall, Mirrors mirrors) {
        var through = new ArrayList<Spot>();
        for (var at = hall.first(); ; ) {
            through.add(at);
            var to = mirrors.of(at);
            if (!hall.open(at, to)) return new Beam(List.copyOf(through), to, End.SAIL);
            if (to == Spot.PEARL) return new Beam(List.copyOf(through), to, through.size() == Spot.MIRRORS.size() ? End.AWAKE : End.TOO_FEW);
            if (through.contains(to)) return new Beam(List.copyOf(through), to, End.ROUND);
            at = to;
        }
    }

    /** This player's hall here. There is exactly one way through it. */
    public static Hall hall(String site, UUID player) {
        var random = random(site, player, "hall");
        var lines = new ArrayList<Line>();
        for (var one : Spot.values()) for (var other : Spot.values()) if (one.compareTo(other) < 0) lines.add(new Line(one, other));
        while (true) {
            Collections.shuffle(lines, random);
            var hall = new Hall(Spot.MIRRORS.get(random.nextInt(Spot.MIRRORS.size())), new LinkedHashSet<>(lines.subList(0, SAILS)));
            if (hall.ways().size() == 1) return hall;
        }
    }

    /** How the wreckers left this player's mirrors: none of them as it has to stand. */
    public static Mirrors start(String site, UUID player) {
        var answer = answer(site, player);
        var random = random(site, player, "start");
        var facing = new EnumMap<Spot, Spot>(Spot.class);
        for (var mirror : Spot.MIRRORS) {
            var others = Arrays.stream(Spot.values()).filter(to -> to != mirror && to != answer.of(mirror)).toList();
            facing.put(mirror, others.get(random.nextInt(others.size())));
        }
        return new Mirrors(facing);
    }

    public static Mirrors answer(String site, UUID player) { return Mirrors.along(hall(site, player).ways().getFirst()); }

    private static Random random(String site, UUID player, String what) {
        var seed = UUID.nameUUIDFromBytes(("tidelight|" + site + "|" + player + "|" + what).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }
}
