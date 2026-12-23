package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Meridian Gate (docs/EXPEDITIONS-DESIGN.md): a ring gate between worlds, burst open. Its goal, its steps and its lock. */
public final class MeridianGate {
    private MeridianGate() {}

    public static final String GENERATORS = "generators", SYMBOLS = "symbols", LOCK = "lock", LEAD = "lead", VAULT = "vault";
    public static final String WEST = "west", EAST = "east", DONE = "done";

    public static final Expedition EXPEDITION = new Expedition("meridian_gate", "The Meridian Gate",
            "A gate between worlds is tearing open. Power it, set it, and stop the one who broke it.",
            "Beast Balls, Dusk Stones, Reaper Cloths and the TMs of ghosts and warped space",
            List.of(
                    new Expedition.Step(GENERATORS, "Restart the generators", Set.of(WEST, EAST), Set.of(), "", List.of(
                            "The generators are the two glass towers on either side of the gate.",
                            "Beat the technician who guards a generator, then use the console at its foot.")),
                    new Expedition.Step(SYMBOLS, "Find the gate's symbols", Set.of("1", "2", "3", "4"), Set.of(), LOCK, List.of(
                            "Survey posts around the site each carry one of the gate's four symbols. They sparkle until you have read them.",
                            "Look on the pier, on the terrace on both sides of the great stair, and beside the control bunker.")),
                    new Expedition.Step(LOCK, "Set the symbols at the gate console", Set.of(DONE), Set.of(GENERATORS), "", List.of(
                            "The gate console stands at the top of the great stair. Click a dial to change its symbol.",
                            "Each survey post names its symbol and its place. The console lists the ones you have found.")),
                    new Expedition.Step(LEAD, "Defeat Director Voss", Set.of(DONE), Set.of(LOCK), "", List.of(
                            "Director Voss waits before the ring, at the top of the great stair.",
                            "Heal your team, then walk up to Voss to start the battle.")),
                    new Expedition.Step(VAULT, "Open the vault in the control bunker", Set.of(DONE), Set.of(LEAD), "", List.of(
                            "The control bunker is the low building with the Poke Ball on its roof.",
                            "The vault locker stands inside, against the back wall."))),
            Set.of("ring", "pier", "generator"));

    /** The marks on the gate's dials. The order is part of every player's code: append only. */
    public enum Symbol {
        POKE("Poke Ball", "poke_ball"), GREAT("Great Ball", "great_ball"), ULTRA("Ultra Ball", "ultra_ball"),
        PREMIER("Premier Ball", "premier_ball"), DUSK("Dusk Ball", "dusk_ball"), LUXURY("Luxury Ball", "luxury_ball");

        private final String title, item;

        Symbol(String title, String item) {
            this.title = title;
            this.item = item;
        }

        public String title() { return title; }
        /** The Cobblemon item that shows it. */
        public String item() { return item; }
        public Symbol next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public static final int DIALS = 4;

    /**
     * Who a trainer marker stands for here (the markers are {@link Garrison#markerFor}'s light levels). The two technicians and the Director are people a
     * player beats once, so each has a post of their own; a guard has none.
     */
    public static String postFor(int lightLevel) {
        return switch (lightLevel) {
            case 2 -> WEST;
            case 4 -> EAST;
            case 3 -> LEAD;
            default -> "";
        };
    }

    /** This player's code at this gate: four different symbols. Every player has their own, so an answer passed on is no use to anyone else. */
    public static List<Symbol> code(String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes(("meridian_gate|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        var symbols = new ArrayList<>(Arrays.asList(Symbol.values()));
        Collections.shuffle(symbols, new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits()));
        return List.copyOf(symbols.subList(0, DIALS));
    }

    /** How many dials show the right symbol. */
    public static int right(List<Symbol> code, List<Symbol> dials) {
        int right = 0;
        for (int i = 0; i < DIALS; i++) if (code.get(i) == dials.get(i)) right++;
        return right;
    }
}
