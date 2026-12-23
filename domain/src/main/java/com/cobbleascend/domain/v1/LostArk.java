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

/** The Lost Ark (docs/EXPEDITIONS-DESIGN.md): an airship in the End that pirates have taken. Its goal, its steps, the cargo and the captain's log. */
public final class LostArk {
    private LostArk() {}

    public static final String CREW = "crew", LOG = "log", KEY = "key";
    /** The posts of the two mates, and their marks in {@link #CREW}. Written into saves: never rename. */
    public static final String DECK = "deck", HOLD = "hold";

    public static final Expedition EXPEDITION = new Expedition("lost_ark", "The Lost Ark",
            "Sky pirates have taken this airship. Beat their mates, find the key its captain hid in the cargo, and win the Ark back.",
            "King's Rocks, Prism Scales, heaps of Relic Coins and the TMs of sea and storm",
            List.of(
                    new Expedition.Step(CREW, "Beat the pirates' two mates", Set.of(DECK, HOLD), Set.of(), "", List.of(
                            "Gunner Flint guards the hold. The boarding stairs by the camp lead to the hole in the hull.",
                            "Boatswain Brine has the deck. The stairs in the middle of the hold lead up to it.")),
                    new Expedition.Step(LOG, "Find the pages of the captain's log", Set.of("1", "2", "3"), Set.of(), "", List.of(
                            "First Mate Marin saved one page: it lies in the camp. The others are still on board.",
                            "One page is in the crew's cabin at the end of the hold, one in the small cabin at the bow, up on deck.")),
                    new Expedition.Step(KEY, "Find the captain's key in the cargo", Set.of(Expedition.DONE), Set.of(LOG), "", List.of(
                            "Twelve crates stand in the hold, each with a coloured cloth and its cargo. The three pages fit only one of them.",
                            "One page names the cloth. The other two say which cargo it is not. Marin at the camp remembers every page you read.")),
                    new Expedition.Step(Expedition.LEAD, "Face Captain Sable", Set.of(Expedition.DONE), Set.of(CREW, KEY), "", List.of(
                            "Captain Sable is in the wheelhouse, the big cabin at the stern.",
                            "Sable only battles whoever has beaten both mates and holds the key.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault under the wheelhouse", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "Stairs in the corner of the wheelhouse lead down to the strongroom.",
                            "The vault chest stands at the end of the strongroom."))),
            Set.of("balloon", "bilge", "mooring"));

    /** The cloth over a crate. Its id is part of a block's name in generated chunks: never rename. */
    public enum Cloth {
        RED("red"), BLUE("blue"), YELLOW("yellow");

        private final String id;

        Cloth(String id) { this.id = id; }

        public String id() { return id; }
    }

    /** What is in a crate. Its id is part of a block's name in generated chunks: never rename. */
    public enum Cargo {
        FRUIT("fruit"), FOSSILS("fossils"), COPPER("copper"), HONEY("honey");

        private final String id;

        Cargo(String id) { this.id = id; }

        public String id() { return id; }
    }

    /** One of the twelve crates in the hold: every cloth with every cargo. */
    public record Crate(Cloth cloth, Cargo cargo) {
        public String id() { return cloth.id() + "_" + cargo.id(); }

        public static Optional<Crate> of(String id) {
            return all().stream().filter(crate -> crate.id().equals(id)).findFirst();
        }

        public static List<Crate> all() {
            return Arrays.stream(Cloth.values()).flatMap(cloth -> Arrays.stream(Cargo.values()).map(cargo -> new Crate(cloth, cargo))).toList();
        }
    }

    /** What one page of the log says about the crate with the key: the cloth it is under, or what it is not with. */
    public record Page(Optional<Cloth> cloth, List<Cargo> not) {
        public boolean fits(Crate crate) { return cloth.map(crate.cloth()::equals).orElse(true) && !not.contains(crate.cargo()); }
    }

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** The crate that holds the key for this player here. Everyone has their own. */
    public static Crate answer(String site, UUID player) {
        var crates = Crate.all();
        return crates.get(random("lost_ark", site, player).nextInt(crates.size()));
    }

    /** The three pages as this player finds them, page 1 first. All three together fit one crate, and any two of them more than one. */
    public static List<Page> pages(String site, UUID player) {
        var answer = answer(site, player);
        var random = random("lost_ark/pages", site, player);
        var others = new ArrayList<>(Arrays.asList(Cargo.values()));
        others.remove(answer.cargo());
        Collections.shuffle(others, random);
        var pages = new ArrayList<>(List.of(new Page(Optional.of(answer.cloth()), List.of()), new Page(Optional.empty(), List.of(others.get(0), others.get(1))),
                new Page(Optional.empty(), List.of(others.get(2)))));
        Collections.shuffle(pages, random);
        return List.copyOf(pages);
    }
}
