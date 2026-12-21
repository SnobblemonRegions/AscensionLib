package com.ascensionlib.atlas;

import java.util.List;
import java.util.Locale;

/**
 * One of the named maps a Charter can lead to: three for each type (the table is {@link AtlasMaps}). A map fixes what makes it itself: how its
 * isles lie, its three regions and who lives in them, the contract it is known for, and the one mechanic no other map has. Everything else is
 * rolled for each Charter by {@link AtlasDirector}.
 */
record AtlasMap(String type, String name, Shape shape, Contract contract, Mechanic mechanic, List<Region> regions, String signature) {
    AtlasMap {
        regions = List.copyOf(regions);
        if (regions.size() != 3) throw new IllegalArgumentException(name + " needs three regions");
    }

    /** An area of a map and the habitat most of its wild Pokemon are drawn from. */
    record Region(String name, Habitat habitat) {}

    /** How the isles lie and join ({@link ExpeditionLayout}). */
    enum Shape {
        ARCHIPELAGO("Archipelago", "Scattered isles, many ways round"),
        LATTICE("Lattice", "A grid of isles, a choice at every corner"),
        SPIRAL("Spiral", "One long road winding to the heart"),
        RING("Ring", "A great ring with bridges to its centre"),
        CROWN("Crown", "Walls within walls, a gate in each"),
        SPINE("Spine", "A long road with side branches"),
        TIERS("Tiers", "Three layers, one above another"),
        SPLIT("Split seas", "Two halves and one isle between");

        final String label, line;

        Shape(String label, String line) {
            this.label = label;
            this.line = line;
        }
    }

    /** What lives in a region, told from the species' own base stats and evolution line ({@link Habitats}). */
    enum Habitat {
        SWIFT("Swift", 0x5fb4ff, "The fastest of the type"),
        BULWARK("Bulwark", 0x6ed278, "High HP and defences"),
        STRIKER("Striker", 0xff6a3a, "High Attack"),
        SAGE("Sage", 0xaf69ff, "High Sp. Atk"),
        SPROUT("Sprout", 0xc9e65a, "First stage of a line"),
        ELDER("Elder", 0xffd437, "Last stage of a line"),
        LONE("Lone", 0xd6c6a6, "Does not evolve"),
        HYBRID("Hybrid", 0xff8ab0, "Has a second type");

        final String label, line;
        final int rgb;

        Habitat(String label, int rgb, String line) {
            this.label = label;
            this.rgb = rgb;
            this.line = line;
        }
    }

    /** What a run is about. Each ends in one prize Pokemon, the {@code prize}, and catching or beating it charts the star. */
    enum Contract {
        HUNT("Hunt", "Quarry", "Read the tracks, then find the Quarry"),
        CENSUS("Census", "Paragon", "Catch or beat different species of one habitat"),
        BEACONS("Beacons", "Warden", "Beat each beacon's guardian, then the Warden"),
        MIGRATION("Migration", "Herd leader", "Cut off a travelling herd before it leaves"),
        GAUNTLET("Gauntlet", "Champion", "The Champion waits; the clock is short"),
        SURVEY("Survey", "Quarry", "Stand at every landmark to chart the map"),
        DEN("Den", "Den heir", "Find the hidden den and beat its guardian");

        final String label, prize, line;

        Contract(String label, String prize, String line) {
            this.label = label;
            this.prize = prize;
            this.line = line;
        }
    }

    /** Side finds, two or three to a map. They pay in catches or in information, and never past the run's one extra catch. */
    enum Rumor {
        CRYSTAL("Crystal", "A wild sealed in crystal. Beat its guard to free it"),
        DISTORTION("Distortion ring", "Step in, and three rarer wilds gather"),
        WANDERER("Wanderer", "It never stays long. Catch it before it goes"),
        SHRINE("Shrine", "Wait a minute in quiet, and learn where to look"),
        LOST_CUB("Lost cub", "A lone young wild. Fight it and it runs"),
        HIDDEN_ISLE("Hidden isle", "A bridge that shows itself later on"),
        WATCHTOWER("Watchtower", "From the top, every sparkle shows for a minute"),
        GLYPH_TRAIL("Glyph trail", "Three glyphs on three isles open a fourth"),
        ELDER_GUARDIAN("Elder guardian", "Something old and strong keeps a landmark"),
        WEATHER_VANE("Weather vane", "Turn the storm on one region or another");

        final String label, line;

        Rumor(String label, String line) {
            this.label = label;
            this.line = line;
        }
    }

    /** One rule that changes how the whole map plays. */
    enum Twist {
        MOONLESS("Moonless", "Wilds show only as sparkles until you are close"),
        STAMPEDE("Stampede", "Wilds never stand in one place for long"),
        FOG_OF_WAR("Fog of War", "No distances and no far beams"),
        ECHOES("Echoes", "A beaten wild returns once elsewhere, stronger"),
        RISING_FRONT("Rising front", "The element sweeps one region after another"),
        WILD_WEATHER("Wild weather", "Storms bring rarer wilds and poor sight"),
        LONGEST_DAY("Longest day", "Twice the time, half the wilds, each rarer"),
        GLASS_BRIDGES("Glass bridges", "A bridge breaks behind you, and mends in time"),
        MIRROR("Mirror", "Every direction you are told is the wrong way round"),
        SILENT_RUN("Silent run", "Clues are written on signs, not told to you");

        final String label, line;

        Twist(String label, String line) {
            this.label = label;
            this.line = line;
        }
    }

    /** Each map's own rule; what it does is in {@link ExpeditionMechanics}. */
    enum Mechanic {
        BOUNTIES, REST_STOPS, HERDS, VENTS, ASHFALL, PLATES, TIDE, BUBBLES, CURRENTS, STORM_FRONT, RAILS, CHARGE, VINES, THORNS, SEASONS, SLIDES,
        WHITEOUT, AURORA, MASTERS, BRACKET, PAR_TIME, GAS, VATS, BARGES, SHAFTS, SHIFTING_SANDS, GLOW_TRAIL, WIND_LANES, DISSOLVE, LAUNCH_NESTS,
        MIRRORED, MIND_PADS, LOW_GRAVITY, HEX_DOORS, SILK, SWARM, ROCKFALL, CRUMBLE, DIG_SITES, LANTERN_PATHS, DOORS, SEANCE, UPDRAFTS, RIBS,
        GREED_VAULT, LIGHTS_OUT, NIGHTFALL, SIGNALS, CONVEYORS, SIEGE_GATES, CRANE, FAIRY_RINGS, RAINBOW_STAIRS, RIDDLES
    }

    String slug() { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"); }
}
