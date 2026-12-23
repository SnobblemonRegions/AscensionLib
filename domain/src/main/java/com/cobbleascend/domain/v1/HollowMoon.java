package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Hollow Moon (docs/EXPEDITIONS-DESIGN.md): a town inside a cracked moon, robbed by raiders. Its goal, its steps, its people's wishes and its lights. */
public final class HollowMoon {
    private HollowMoon() {}

    public static final String TOWN = "town", LIGHTS = "lights";
    /** The two raider captains, by post. */
    public static final String CAMP = "camp", MINE = "mine";
    public static final int CLEFFA = 3;

    public static final Expedition EXPEDITION = new Expedition("hollow_moon", "The Hollow Moon",
            "Raiders broke into the town in the moon. Help its people and wake the Moon Ball.",
            "Moon Stones, Dream Balls, Whipped Dreams, Sachets and the TMs of fairies",
            List.of(
                    new Expedition.Step(TOWN, "Help the townsfolk", Set.of("baker", "lamplighter", "child"), Set.of(), "", List.of(
                            "Odile, Wren and Tobin stand by their doors around the lake. Right-click them to hear what is wrong.",
                            "Odile needs the captain at the camp beaten, Tobin the captain in the cave below it. Wren's Cleffa are in three pink baskets.")),
                    new Expedition.Step(LIGHTS, "Set the four lights of the lake", Set.of(Expedition.DONE), Set.of(TOWN), "", List.of(
                            "Each of the townsfolk told you which moon one light wears. Right-click a light's console to change its moon.",
                            "No two lights are alike, so the Sky light wears the moon nobody named. The wall under the balcony shows all four.")),
                    new Expedition.Step(Expedition.LEAD, "Face Guardian Selene", Set.of(Expedition.DONE), Set.of(LIGHTS), "", List.of(
                            "Selene waits on the balcony behind the Moon Ball. A stair leads up along the wall on either side of the town.",
                            "Heal your team, then walk up to Selene to start the battle.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault in the Moon Ball", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The bridge behind Selene leads into the Moon Ball.",
                            "The vault chest stands inside, against the far wall."))),
            Set.of("crater", "geode", "shard"));

    /** The moons a light can wear. The order is part of every player's answer, and the names are written into saves: append only. */
    public enum Phase {
        NEW("New Moon"), CRESCENT("Crescent Moon"), HALF("Half Moon"), FULL("Full Moon");

        private final String title;

        Phase(String title) { this.title = title; }

        public String title() { return title; }
        public Phase next() { return values()[(ordinal() + 1) % values().length]; }

        /**
         * Whether a cell of the light's disc shines: five by five without its corners, {@code u} to the viewer's right and {@code y} up from the middle.
         * The wall that shows the moons is built by the same rule (tools/expeditions/hollow_moon.py, lit).
         */
        public boolean lit(int u, int y) {
            if (!onDisc(u, y)) return false;
            return switch (this) {
                case NEW -> false;
                case CRESCENT -> u == 2 || u == 1 && Math.abs(y) == 2;
                case HALF -> u >= 0;
                case FULL -> true;
            };
        }
    }

    public static boolean onDisc(int u, int y) {
        return Math.abs(u) <= 2 && Math.abs(y) <= 2 && Math.abs(u) + Math.abs(y) < 4;
    }

    /** The lights round the lake. The order is part of every player's answer: append only. */
    public enum Light {
        ROSE("rose", "Rose"), MINT("mint", "Mint"), GOLD("gold", "Gold"), SKY("sky", "Sky");

        private final String id, title;

        Light(String id, String title) {
            this.id = id;
            this.title = title;
        }

        /** Written into generated chunks ({@code light_rose}): never rename. */
        public String id() { return id; }
        public String title() { return title; }
    }

    /** The townsfolk, each with one wish and one light they know. The id is a post and a mark: never rename. */
    public enum Folk {
        BAKER("baker", "Odile", Light.ROSE), LAMPLIGHTER("lamplighter", "Tobin", Light.MINT), CHILD("child", "Wren", Light.GOLD);

        private final String id, title;
        private final Light knows;

        Folk(String id, String title, Light knows) {
            this.id = id;
            this.title = title;
            this.knows = knows;
        }

        public String id() { return id; }
        public String title() { return title; }
        public Light knows() { return knows; }

        /** Whether their wish is met: the captain who robbed them is beaten, or every Cleffa found. */
        public boolean granted(Set<String> beaten, int cleffaFound) {
            return switch (this) {
                case BAKER -> beaten.contains(CAMP);
                case LAMPLIGHTER -> beaten.contains(MINE);
                case CHILD -> cleffaFound >= CLEFFA;
            };
        }
    }

    /** What each light must wear for this player at this moon: all four moons, in the lights' order. Everyone has their own. */
    public static List<Phase> answer(String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes(("hollow_moon|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        var phases = new ArrayList<>(Arrays.asList(Phase.values()));
        // every light starts at the new moon, so an answer cannot be mistaken for the start: there are always three to change
        Collections.shuffle(phases, new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits()));
        return List.copyOf(phases);
    }

    /** All four lights differ, as they must, and are still wrong: worth telling the player. */
    public static boolean plausible(List<Phase> lights) {
        return Set.copyOf(lights).size() == lights.size();
    }
}
