package com.ascensionlib.atlas;

import com.ascensionlib.battle.ProfileZones;
import com.cobbleascend.domain.Rarity;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/**
 * Where an expedition's wild Pokemon stand, how rare they are and how many may be caught, and where its hunt's tracks and Quarry lie. Holds no
 * game objects but positions, so it can be tested without a server ({@link ExpeditionWilds} is the part that touches one).
 */
final class ExpeditionHunt {
    private ExpeditionHunt() {}

    /** A place to stand: a block column and the height of the ground there. */
    record Spot(int x, int y, int z) {}

    /** By island name: places relative to the island's centre, as the island is built before turning (tools/atlas_grass.py). */
    static Map<String, List<Spot>> spots(String type) {
        var path = "/data/ascensionlib/atlas/" + type + "_spots.json";
        var stream = ExpeditionHunt.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalStateException("Missing from the jar: " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var out = new LinkedHashMap<String, List<Spot>>();
            for (var island : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                var at = new ArrayList<Spot>();
                for (var element : island.getValue().getAsJsonArray()) {
                    var xyz = element.getAsJsonArray();
                    at.add(new Spot(xyz.get(0).getAsInt(), xyz.get(1).getAsInt(), xyz.get(2).getAsInt()));
                }
                out.put(island.getKey(), List.copyOf(at));
            }
            return out;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read " + path, failure);
        }
    }

    /** An island's places as this layout turns and sets it, relative to the camp. */
    static List<Spot> placedSpots(ExpeditionLayout.Placed placed, Map<String, List<Spot>> spots) {
        var here = new ArrayList<Spot>();
        for (var spot : spots.getOrDefault(placed.island(), List.of())) {
            var turned = new BlockPos(spot.x(), 0, spot.z()).rotate(placed.turn());
            here.add(new Spot(placed.cell().x() * AtlasExpedition.SPACING + turned.getX(), placed.height() + spot.y(),
                    placed.cell().z() * AtlasExpedition.SPACING + turned.getZ()));
        }
        return here;
    }

    /** Up to {@code count} places relative to the camp, spread over the islands: each has one before any has two. */
    static List<Spot> plan(ExpeditionLayout layout, Map<String, List<Spot>> spots, int count, Random random) {
        var queues = new ArrayList<List<Spot>>();
        for (var placed : layout.islands()) {
            var here = layout.secret(placed.cell()) ? List.<Spot>of() : placedSpots(placed, spots);
            if (!here.isEmpty()) {
                Collections.shuffle(here, random);
                queues.add(here);
            }
        }
        var out = new ArrayList<Spot>();
        for (int round = 0; out.size() < count; round++) {
            Collections.shuffle(queues, random);
            int before = out.size();
            for (var queue : queues)
                if (round < queue.size() && out.size() < count) out.add(queue.get(round));
            if (out.size() == before) break;                                                     // every place is taken
        }
        return out;
    }

    /** How many tracks lead to the Quarry. */
    static final int TRACKS = 3;

    /** A track: the island it stands on and where, relative to the camp. */
    record Track(String island, Spot at) {}

    /** One run's hunt: its tracks, and the island and place where the Quarry waits. */
    record Trail(List<Track> tracks, String denIsland, Spot den) {}

    /** The names players read, for the islands of every type (the tools write one structure for each; a name is never used by two types). */
    static final Map<String, String> ISLAND_NAMES = Map.ofEntries(Map.entry("elder", "the Great Tree"), Map.entry("shrine", "the Shrine"),
            Map.entry("tanglewood", "the Tanglewood"), Map.entry("hollow_log", "the Hollow Log"), Map.entry("gorge", "the Gorge"),
            Map.entry("highland", "the Highland"), Map.entry("caverns", "the Caverns"), Map.entry("mushrooms", "the Mushroom Grove"),
            Map.entry("orchard", "the Orchard"), Map.entry("lilypond", "the Lily Pond"), Map.entry("bamboo", "the Bamboo Grove"),
            Map.entry("watchtower", "the Watchtower"), Map.entry("terraces", "the Terraces"), Map.entry("ruins", "the Ruins"),
            Map.entry("caldera", "the Caldera"), Map.entry("obsidian_spires", "the Obsidian Spires"), Map.entry("lava_lake", "the Lava Lake"),
            Map.entry("old_forge", "the Old Forge"), Map.entry("ember_grove", "the Ember Grove"), Map.entry("ash_dunes", "the Ash Dunes"),
            Map.entry("magma_terraces", "the Magma Terraces"), Map.entry("fossil_pit", "the Fossil Pit"),
            Map.entry("burnt_ruins", "the Burnt Ruins"), Map.entry("glow_caverns", "the Glow Caverns"),
            Map.entry("cinder_chasm", "the Cinder Chasm"), Map.entry("brazier_tower", "the Brazier Tower"),
            Map.entry("cinder_ridge", "the Cinder Ridge"), Map.entry("sulphur_flats", "the Sulphur Flats"),
            Map.entry("tidal_spire", "the Tidal Spire"), Map.entry("coral_reef", "the Coral Reef"), Map.entry("kelp_forest", "the Kelp Forest"),
            Map.entry("shipwreck", "the Shipwreck"), Map.entry("tide_pools", "the Tide Pools"), Map.entry("lagoon", "the Lagoon"),
            Map.entry("cascades", "the Cascades"), Map.entry("mangrove", "the Mangrove"), Map.entry("waterwheel", "the Waterwheel"),
            Map.entry("pier", "the Pier"), Map.entry("lighthouse", "the Lighthouse"), Map.entry("hot_spring", "the Hot Spring"),
            Map.entry("drowned_ruins", "the Drowned Ruins"), Map.entry("sea_arch", "the Sea Arch"),
            Map.entry("thunderhead", "the Thunderhead"), Map.entry("pylon_field", "the Pylon Field"), Map.entry("generator", "the Generator Hall"),
            Map.entry("static_meadow", "the Static Meadow"), Map.entry("tesla_coils", "the Tesla Coils"), Map.entry("needle_hill", "the Needle Hill"),
            Map.entry("crystal_hollow", "the Crystal Hollow"), Map.entry("struck_forest", "the Struck Forest"),
            Map.entry("magnet_quarry", "the Magnet Quarry"), Map.entry("glass_dunes", "the Glass Dunes"), Map.entry("storm_cloud", "the Storm Cloud"),
            Map.entry("scrapyard", "the Scrapyard"), Map.entry("lab", "the Lab"), Map.entry("battery_stacks", "the Battery Stacks"),
            Map.entry("glacier_peak", "the Glacier Peak"), Map.entry("frozen_lake", "the Frozen Lake"), Map.entry("snow_forest", "the Snow Forest"),
            Map.entry("ice_cave", "the Ice Cave"), Map.entry("igloo_village", "the Igloo Village"), Map.entry("ice_spires", "the Ice Spires"),
            Map.entry("aurora_ridge", "the Aurora Ridge"), Map.entry("snowman_garden", "the Snowman Garden"), Map.entry("lodge", "the Lodge"),
            Map.entry("frozen_falls", "the Frozen Falls"), Map.entry("frozen_ship", "the Frozen Ship"), Map.entry("observatory", "the Observatory"),
            Map.entry("mammoth_bones", "the Mammoth Bones"), Map.entry("snow_drifts", "the Snowdrifts"),
            Map.entry("bell_tower", "the Bell Tower"), Map.entry("graveyard", "the Graveyard"), Map.entry("haunted_manor", "the Haunted Manor"),
            Map.entry("dead_forest", "the Dead Forest"), Map.entry("crypt", "the Crypt"), Map.entry("wisp_marsh", "the Wisp Marsh"),
            Map.entry("pumpkin_patch", "the Pumpkin Patch"), Map.entry("chapel_ruins", "the Chapel Ruins"), Map.entry("witch_hut", "the Witch's Hut"),
            Map.entry("carnival", "the Carnival"), Map.entry("library", "the Library"), Map.entry("seance_circle", "the Seance Circle"),
            Map.entry("lantern_walk", "the Lantern Walk"), Map.entry("old_well", "the Old Well"),
            Map.entry("roost", "the Dragon's Roost"), Map.entry("dragon_skull", "the Dragon Skull"), Map.entry("treasure_hoard", "the Treasure Hoard"),
            Map.entry("egg_nest", "the Egg Nest"), Map.entry("rib_cage", "the Rib Cage"), Map.entry("obsidian_pillars", "the Obsidian Pillars"),
            Map.entry("purpur_ruins", "the Purpur Ruins"), Map.entry("scale_ridge", "the Scale Ridge"), Map.entry("meteor_crater", "the Meteor Crater"),
            Map.entry("dragon_shrine", "the Dragon Shrine"), Map.entry("amethyst_fangs", "the Amethyst Fangs"),
            Map.entry("battle_ruins", "the Battle Ruins"), Map.entry("slayer_camp", "the Slayer Camp"), Map.entry("dragon_gate", "the Dragon Gate"),
            Map.entry("castle", "the Fairy Castle"), Map.entry("mushroom_ring", "the Mushroom Ring"), Map.entry("flower_meadow", "the Flower Meadow"),
            Map.entry("cherry_grove", "the Cherry Grove"), Map.entry("wishing_well", "the Wishing Well"), Map.entry("fairy_houses", "the Fairy Houses"),
            Map.entry("rainbow_arch", "the Rainbow Arch"), Map.entry("sweet_grove", "the Sweet Grove"), Map.entry("moon_garden", "the Moon Garden"),
            Map.entry("giant_stump", "the Giant Stump"), Map.entry("maypole", "the Maypole"), Map.entry("gem_garden", "the Gem Garden"),
            Map.entry("tea_party", "the Tea Party"), Map.entry("fountain_court", "the Fountain Court"),
            Map.entry("monolith", "the Monolith"), Map.entry("mesa", "the Mesa"), Map.entry("stone_arch", "the Stone Arch"),
            Map.entry("balanced_rocks", "the Balanced Rocks"), Map.entry("canyon", "the Canyon"), Map.entry("boulder_field", "the Boulder Field"),
            Map.entry("stone_quarry", "the Stone Quarry"), Map.entry("cave_mouth", "the Cave Mouth"), Map.entry("fossil_dig", "the Fossil Dig"),
            Map.entry("stone_circle", "the Stone Circle"), Map.entry("zen_garden", "the Zen Garden"), Map.entry("totem_poles", "the Totem Poles"),
            Map.entry("cliff_houses", "the Cliff Houses"), Map.entry("watch_ruin", "the Watch Ruin"),
            Map.entry("venom_spire", "the Venom Spire"), Map.entry("toxic_pools", "the Toxic Pools"), Map.entry("spore_forest", "the Spore Forest"),
            Map.entry("mangrove_bog", "the Mangrove Bog"), Map.entry("spider_den", "the Spider Den"), Map.entry("alchemy_lab", "the Alchemy Lab"),
            Map.entry("gas_vents", "the Gas Vents"), Map.entry("giant_cauldron", "the Giant Cauldron"), Map.entry("herb_garden", "the Herb Garden"),
            Map.entry("boardwalk", "the Boardwalk"), Map.entry("frog_pond", "the Frog Pond"), Map.entry("trash_heap", "the Trash Heap"),
            Map.entry("sludge_falls", "the Sludge Falls"), Map.entry("swamp_hut", "the Swamp Hut"),
            Map.entry("citadel", "the Steel Citadel"), Map.entry("gear_works", "the Gear Works"), Map.entry("foundry", "the Foundry"),
            Map.entry("rail_yard", "the Rail Yard"), Map.entry("radar_station", "the Radar Station"), Map.entry("crane_dock", "the Crane Dock"),
            Map.entry("turbine_field", "the Turbine Field"), Map.entry("bunker", "the Bunker"), Map.entry("pipe_maze", "the Pipe Maze"),
            Map.entry("solar_field", "the Solar Field"), Map.entry("searchlight_tower", "the Searchlight Tower"),
            Map.entry("robot_yard", "the Robot Yard"), Map.entry("suspension_span", "the Suspension Span"), Map.entry("boiler_room", "the Boiler Room"));

    static String islandName(String island) { return ISLAND_NAMES.getOrDefault(island, "an island"); }

    /**
     * Where this run's tracks and Quarry lie. The Quarry waits on an island among the furthest from the camp (by bridges); each track stands on a
     * different island, none of them the camp or the Quarry's, at the place nearest its island's middle that no wild stands on ({@code taken}),
     * where the landmark is. Fewer than {@link #TRACKS} tracks when there are not enough islands with places.
     */
    static Trail trail(ExpeditionLayout layout, Map<String, List<Spot>> spots, Collection<Spot> taken, Random random) {
        var camp = new ExpeditionLayout.Cell(0, 0);
        var far = ExpeditionLayout.distances(camp, layout.bridges());
        var open = new ArrayList<ExpeditionLayout.Placed>();
        for (var placed : layout.islands())
            if (!placed.camp() && !layout.secret(placed.cell()) && !placedSpots(placed, spots).isEmpty()) open.add(placed);
        if (open.isEmpty()) return null;
        int furthest = open.stream().mapToInt(p -> far.getOrDefault(p.cell(), 0)).max().orElse(0);
        var dens = open.stream().filter(p -> far.getOrDefault(p.cell(), 0) >= Math.max(2, furthest - 1)).toList();
        var den = (dens.isEmpty() ? open : dens).get(random.nextInt((dens.isEmpty() ? open : dens).size()));
        var rest = new ArrayList<>(open);
        rest.remove(den);
        Collections.shuffle(rest, random);
        var tracks = new ArrayList<Track>();
        var used = new HashSet<>(taken);
        for (var placed : rest.subList(0, Math.min(TRACKS, rest.size()))) {
            var at = landmark(placed, spots, used);
            used.add(at);
            tracks.add(new Track(placed.name(), at));
        }
        var free = new ArrayList<>(placedSpots(den, spots));
        free.removeAll(used);
        var denSpots = free.isEmpty() ? placedSpots(den, spots) : free;
        return new Trail(List.copyOf(tracks), den.name(), denSpots.get(random.nextInt(denSpots.size())));
    }

    /** The place on an island nearest its middle, one that is not {@code used} if any is free. */
    private static Spot landmark(ExpeditionLayout.Placed placed, Map<String, List<Spot>> spots, Collection<Spot> used) {
        var here = placedSpots(placed, spots);
        var free = here.stream().filter(spot -> !used.contains(spot)).toList();
        int mx = placed.cell().x() * AtlasExpedition.SPACING, mz = placed.cell().z() * AtlasExpedition.SPACING;
        return (free.isEmpty() ? here : free).stream()
                .min(Comparator.comparingInt(spot -> (spot.x() - mx) * (spot.x() - mx) + (spot.z() - mz) * (spot.z() - mz))).orElseThrow();
    }

    /** The compass point of a place relative to the camp; north is up the grid, to negative z. */
    static String compass(int dx, int dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz));                                  // 0 is north, 90 is east
        String[] points = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return points[(int) Math.floorMod(Math.round(angle / 45), 8L)];
    }

    /**
     * What the {@code n}th track a player reads tells them (0, 1, 2) about the Quarry: how its name starts, which way it lies and how far, and
     * where it waits. The reader has no say in the order, so every track is worth reading and none gives the answer on its own.
     */
    static String clue(int n, String species, Trail trail) {
        return switch (n) {
            case 0 -> "Its name begins with " + Character.toUpperCase(species.charAt(0)) + " and is " + species.length() + " letters long.";
            case 1 -> "It waits far to the " + compass(trail.den().x(), trail.den().z()) + ", about "
                    + Math.max(10, Math.round(Math.hypot(trail.den().x(), trail.den().z()) / 10.0) * 10) + " blocks from camp.";
            default -> "It waits on " + trail.denIsland() + ".";
        };
    }

    /** The rarity a Charter's Quarry is never below: Rare on a tier I Charter, Epic on a higher one. */
    static Rarity quarryFloor(int charterTier) { return charterTier <= 1 ? Rarity.RARE : Rarity.EPIC; }

    /** A Charter's wilds are all high level, whatever their species spawns at in the open world. */
    static final int LOWEST_LEVEL = 50, HIGHEST_LEVEL = 100;

    static int level(Random random) { return LOWEST_LEVEL + random.nextInt(HIGHEST_LEVEL - LOWEST_LEVEL + 1); }

    /** A Charter counts rarity in half tiers; a half left over is a coin toss for each Pokemon. */
    static int tier(int rarityHalves, Random random) {
        int tier = rarityHalves / 2 + (rarityHalves % 2 != 0 && random.nextBoolean() ? 1 : 0);
        return Math.max(1, Math.min(tier, ProfileZones.MAX_TIER));
    }

    /**
     * The catches of one run. A ball reserves a catch the moment its result is rolled, so that two in the air cannot both take the last one,
     * and gives it back if it vanishes without capturing anything.
     */
    static final class Catches {
        private final int limit;
        private final Set<UUID> reserved = new HashSet<>();
        private int caught;

        Catches(int limit) { this.limit = limit; }

        boolean reserve(UUID ball) { return !spent() && reserved.add(ball); }

        /** True when the ball held a reservation, which is now a catch. */
        boolean commit(UUID ball) {
            if (!reserved.remove(ball)) return false;
            caught++;
            return true;
        }

        void release(UUID ball) { reserved.remove(ball); }

        boolean spent() { return caught + reserved.size() >= limit; }

        int caught() { return caught; }

        int limit() { return limit; }
    }

    /** A Few Balls run's throws. A ball counts as it leaves the hand, whether or not it hits; a limit of 0 is none. */
    static final class Balls {
        private final int limit;
        private final Set<UUID> thrown = new HashSet<>();

        Balls(int limit) { this.limit = limit; }

        /** Counts this ball, unless none is left. */
        boolean launch(UUID ball) { return !spent() && thrown.add(ball); }

        /** Whether this ball may capture: every ball may where there is no limit, else only one that was counted. */
        boolean counted(UUID ball) { return limit == 0 || thrown.contains(ball); }

        boolean spent() { return limit > 0 && thrown.size() >= limit; }

        boolean limited() { return limit > 0; }

        int left() { return Math.max(0, limit - thrown.size()); }
    }

    /** What a Blind run lets be scouted: {@code limit} different wilds (-1 is any number) at {@code cost} Scouters each. */
    static final class Scouts {
        private final int limit, cost;
        private final Set<UUID> seen = new HashSet<>();

        Scouts(int limit, int cost) {
            this.limit = limit;
            this.cost = cost;
        }

        /** The Scouters revealing this wild costs, or 0 when the run allows no more. One already counted stays allowed. */
        int cost(UUID wild) { return seen.contains(wild) || limit < 0 || seen.size() < limit ? cost : 0; }

        void revealed(UUID wild) { seen.add(wild); }
    }

    /** The turns of battle one Skittish wild has stood through, over every battle: walking out of one does not start the count again. */
    static final class Turns {
        private UUID battle;
        private int earlier, current, missed;

        /** Takes the battle's turn counter, which reads 1 during the first turn, and returns the turns that have been played out. */
        int played(UUID battle, int turn) {
            if (!battle.equals(this.battle)) {
                earlier += current;
                current = 0;
                this.battle = battle;
            }
            current = Math.max(current, turn - 1);
            return earlier + current + missed;
        }

        /** A ball thrown outside battle failed to hold the wild, which counts as a turn. Returns the turns that have been played out. */
        int miss() {
            missed++;
            return earlier + current + missed;
        }
    }
}
