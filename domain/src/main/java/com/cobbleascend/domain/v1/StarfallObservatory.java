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

/** The Starfall Observatory (docs/EXPEDITIONS-DESIGN.md): a stopped orrery whose planets are Poke Balls, under a sun that has gone out. Its goal, its steps and the gears. */
public final class StarfallObservatory {
    private StarfallObservatory() {}

    public static final String POWER = "power", CHARTS = "charts", PLANETS = "planets";

    public static final Expedition EXPEDITION = new Expedition("starfall_observatory", "The Starfall Observatory",
            "The great orrery has stopped and its sun has gone out. Beat the astronomers to power the dome, set the planets as the star charts show, and face the Head Astronomer.",
            "Sun Stones, Wide Lenses, Scope Lenses, Star Sweets and the TMs of mind and meteor",
            List.of(
                    new Expedition.Step(POWER, "Power the dome", Set.of(Astronomer.EAST.post(), Astronomer.SOUTH.post(), Astronomer.WEST.post()), Set.of(), "", List.of(
                            "Three pylons stand around the dome. The astronomer at the foot of each one lights it for whoever beats them.",
                            "Follow the paved ring around the dome. Lyra is left of the entrance, Mira right of it, and Castor behind the dome.")),
                    new Expedition.Step(CHARTS, "Study the star charts", Set.of("1", "2", "3"), Set.of(), PLANETS, List.of(
                            "Three star charts show where the three planets belong.",
                            "One chart is in the hall beside the door, one in the round library behind the dome, and one on the gallery above the hall.")),
                    new Expedition.Step(PLANETS, "Set the planets", Set.of(Expedition.DONE), Set.of(POWER), "", List.of(
                            "The three gears are on the gallery, at the back. The planet you turn moves on by one constellation, and the stars shine in every constellation you have read about.",
                            "Every gear drags the next ring inside it along. So set the Ultra Planet first, then the Great Planet, and the Poke Planet last.")),
                    new Expedition.Step(Expedition.LEAD, "Face Head Astronomer Altair", Set.of(Expedition.DONE), Set.of(PLANETS), "", List.of(
                            "Altair waits under the open dome, beside the great telescope.",
                            "Two stairs lead up from the back of the gallery to the dome. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault under the telescope", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The telescope stands on a round tower. Its door is behind Altair.",
                            "The vault chest is in the little room under the telescope."))),
            Set.of("planet", "lens", "shelf"));

    /** The three who guard the pylons. The post is also their mark in {@link #POWER}, and written into saves: never rename. Left and right are a visitor's, coming in. */
    public enum Astronomer {
        EAST("east", "Astronomer Lyra", "at the pylon left of the entrance"),
        SOUTH("south", "Astronomer Castor", "at the pylon behind the dome"),
        WEST("west", "Astronomer Mira", "at the pylon right of the entrance");

        private final String post, title, where;

        Astronomer(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }

        /** Whoever a player has not beaten yet. */
        public static List<Astronomer> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(astronomer -> !beaten.contains(astronomer.post)).toList();
        }
    }

    /** The constellations in the order a planet passes them, clockwise seen from above. Part of every player's answer and written into saves: append nothing, rename nothing. */
    public enum House {
        URSARING("Ursaring", "the Great Bear"), SWANNA("Swanna", "the Swan"), PYROAR("Pyroar", "the Lion"), DRAPION("Drapion", "the Scorpion"),
        KINGLER("Kingler", "the Crab"), DRAGONAIR("Dragonair", "the Dragon"), RAPIDASH("Rapidash", "the Winged Horse"), TAUROS("Tauros", "the Bull");

        private final String title, sky;

        House(String title, String sky) {
            this.title = title;
            this.sky = sky;
        }

        public String title() { return title; }
        public String sky() { return sky; }

        public House next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /** From the inside out. The ids are written into chunks: never rename. */
    public enum Planet {
        INNER("inner", "Poke Planet"), MIDDLE("middle", "Great Planet"), OUTER("outer", "Ultra Planet");

        private final String id, title;

        Planet(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Planet> of(String id) { return Arrays.stream(values()).filter(planet -> planet.id.equals(id)).findFirst(); }
    }

    /** Where the planets stand, one house for each of them from the inside out. */
    public record Sky(List<House> at) {
        /** How everyone finds the orrery. */
        public static final Sky STOPPED = new Sky(List.of(House.URSARING, House.DRAPION, House.DRAGONAIR));

        public Sky {
            at = List.copyOf(at);
            if (at.size() != Planet.values().length) throw new IllegalArgumentException("Every planet stands somewhere: " + at);
        }

        public House of(Planet planet) { return at.get(planet.ordinal()); }

        /** One turn of a planet's gear: it moves on by one house and drags the next ring inside it along. */
        public Sky turn(Planet planet) {
            var next = new ArrayList<>(at);
            for (int ring = planet.ordinal(); ring >= Math.max(0, planet.ordinal() - 1); ring--) next.set(ring, next.get(ring).next());
            return new Sky(next);
        }

        /** The planets that stand where {@code answer} has them. */
        public List<Planet> right(Sky answer) { return Arrays.stream(Planet.values()).filter(planet -> of(planet) == answer.of(planet)).toList(); }

        /** As it is written into saves. */
        public List<String> save() { return at.stream().map(House::name).toList(); }

        /** Anything that makes no sense is the stopped orrery. */
        public static Sky load(List<String> saved) {
            var houses = saved.stream().flatMap(name -> Arrays.stream(House.values()).filter(house -> house.name().equals(name))).toList();
            return houses.size() == Planet.values().length ? new Sky(houses) : STOPPED;
        }
    }

    /** One star chart: a planet and the constellation it belongs to. */
    public record Chart(Planet planet, House house) {
        public String text() { return "the " + planet.title() + " belongs in " + house.title() + ", " + house.sky(); }
    }

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** Where this player must set the planets here: three different constellations, none where its planet already stood. Everyone has their own. */
    public static Sky answer(String site, UUID player) {
        var random = random("starfall_observatory", site, player);
        while (true) {
            var houses = new ArrayList<>(Arrays.asList(House.values()));
            Collections.shuffle(houses, random);
            var sky = new Sky(houses.subList(0, Planet.values().length));
            if (sky.right(Sky.STOPPED).isEmpty()) return sky;
        }
    }

    /** The three charts as this player finds them. */
    public static List<Chart> charts(String site, UUID player) {
        var answer = answer(site, player);
        var planets = new ArrayList<>(Arrays.asList(Planet.values()));
        Collections.shuffle(planets, random("starfall_observatory/charts", site, player));
        return planets.stream().map(planet -> new Chart(planet, answer.of(planet))).toList();
    }
}
