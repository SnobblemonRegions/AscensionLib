package com.ascensionlib.atlas;

import com.ascensionlib.battle.ProfileZones;
import com.cobbleascend.domain.Rarity;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/**
 * The counting rules of an expedition: where there is room to stand, how rare its wilds are, and how many may be caught, thrown at and scouted. Holds
 * no game objects but positions, so it can be tested without a server ({@link ExpeditionRun} is the part that touches one).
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
            Map.entry("robot_yard", "the Robot Yard"), Map.entry("suspension_span", "the Suspension Span"), Map.entry("boiler_room", "the Boiler Room"),
            Map.entry("grand_market", "the Grand Market"), Map.entry("ranch", "the Ranch"), Map.entry("windmill", "the Windmill"),
            Map.entry("wheat_fields", "the Wheat Fields"), Map.entry("village_green", "the Village Green"), Map.entry("covered_bridge", "the Covered Bridge"),
            Map.entry("barn", "the Barn"), Map.entry("picnic_hill", "the Picnic Hill"), Map.entry("schoolhouse", "the Schoolhouse"),
            Map.entry("clock_square", "the Clock Square"), Map.entry("sunflower_rows", "the Sunflower Rows"), Map.entry("duck_pond", "the Duck Pond"),
            Map.entry("campground", "the Campground"), Map.entry("signpost_hill", "the Signpost Hill"),
            Map.entry("grand_dojo", "the Grand Dojo"), Map.entry("sparring_ring", "the Sparring Ring"), Map.entry("training_posts", "the Training Posts"),
            Map.entry("waterfall_shrine", "the Waterfall Shrine"), Map.entry("banner_court", "the Banner Court"), Map.entry("stone_lanterns", "the Stone Lanterns"),
            Map.entry("boulder_yard", "the Boulder Yard"), Map.entry("bamboo_court", "the Bamboo Court"), Map.entry("tatami_hall", "the Tatami Hall"),
            Map.entry("gong_tower", "the Gong Tower"), Map.entry("log_run", "the Log Run"), Map.entry("meditation_garden", "the Meditation Garden"),
            Map.entry("champions_statue", "the Champion's Statue"), Map.entry("rope_bridges", "the Rope Bridges"),
            Map.entry("sand_palace", "the Sand Palace"), Map.entry("oasis", "the Oasis"), Map.entry("clay_pits", "the Clay Pits"),
            Map.entry("termite_mounds", "the Termite Mounds"), Map.entry("cactus_garden", "the Cactus Garden"), Map.entry("dig_camp", "the Dig Camp"),
            Map.entry("buried_temple", "the Buried Temple"), Map.entry("dry_riverbed", "the Dry Riverbed"), Map.entry("sandstone_arch", "the Sandstone Arch"),
            Map.entry("mud_village", "the Mud Village"), Map.entry("bone_field", "the Bone Field"), Map.entry("painted_hills", "the Painted Hills"),
            Map.entry("drill_site", "the Drill Site"), Map.entry("hoodoo_grove", "the Hoodoo Grove"),
            Map.entry("cloud_temple", "the Cloud Temple"), Map.entry("kite_field", "the Kite Field"), Map.entry("windsock_hill", "the Windsock Hill"),
            Map.entry("balloon_dock", "the Balloon Dock"), Map.entry("feather_nest", "the Feather Nest"), Map.entry("bird_houses", "the Bird Houses"),
            Map.entry("cloud_bank", "the Cloud Bank"), Map.entry("airship", "the Airship"), Map.entry("wind_chimes", "the Wind Chimes"),
            Map.entry("sky_lighthouse", "the Sky Lighthouse"), Map.entry("pinwheel_meadow", "the Pinwheel Meadow"), Map.entry("perch_spires", "the Perch Spires"),
            Map.entry("glider_ramp", "the Glider Ramp"), Map.entry("weather_station", "the Weather Station"),
            Map.entry("mind_spire", "the Mind Spire"), Map.entry("mirror_pool", "the Mirror Pool"), Map.entry("floating_cubes", "the Floating Cubes"),
            Map.entry("hypno_spiral", "the Hypno Spiral"), Map.entry("crystal_ball", "the Crystal Ball"), Map.entry("chess_garden", "the Chess Garden"),
            Map.entry("hourglass", "the Hourglass"), Map.entry("star_dial", "the Star Dial"), Map.entry("levitating_stones", "the Levitating Stones"),
            Map.entry("impossible_stairs", "the Impossible Stairs"), Map.entry("eye_gate", "the Eye Gate"), Map.entry("prism_hall", "the Prism Hall"),
            Map.entry("telescope_hill", "the Telescope Hill"), Map.entry("moon_arch", "the Moon Arch"),
            Map.entry("queens_hive", "the Queen's Hive"), Map.entry("honeycomb_wall", "the Honeycomb Wall"), Map.entry("web_gallery", "the Web Gallery"),
            Map.entry("giant_flowers", "the Giant Flowers"), Map.entry("ant_hill", "the Ant Hill"), Map.entry("fallen_trunk", "the Fallen Trunk"),
            Map.entry("cocoon_grove", "the Cocoon Grove"), Map.entry("leaf_bridge", "the Leaf Bridge"), Map.entry("mushroom_logs", "the Mushroom Logs"),
            Map.entry("beetle_statue", "the Beetle Statue"), Map.entry("dewdrop_meadow", "the Dewdrop Meadow"), Map.entry("silk_looms", "the Silk Looms"),
            Map.entry("butterfly_house", "the Butterfly House"), Map.entry("bramble_maze", "the Bramble Maze"),
            Map.entry("midnight_keep", "the Midnight Keep"), Map.entry("shadow_market", "the Shadow Market"), Map.entry("broken_moon", "the Broken Moon"),
            Map.entry("crow_roost", "the Crow Roost"), Map.entry("thorn_gate", "the Thorn Gate"), Map.entry("black_lake", "the Black Lake"),
            Map.entry("alley_ruins", "the Alley Ruins"), Map.entry("obelisk_row", "the Obelisk Row"), Map.entry("masked_statues", "the Masked Statues"),
            Map.entry("lamp_street", "the Lamp Street"), Map.entry("smugglers_cove", "the Smuggler's Cove"), Map.entry("velvet_theatre", "the Velvet Theatre"),
            Map.entry("eclipse_altar", "the Eclipse Altar"), Map.entry("sunken_cells", "the Sunken Cells"));

    static String islandName(String island) { return ISLAND_NAMES.getOrDefault(island, "an island"); }

    /** The compass point of a place relative to the camp; north is up the grid, to negative z. */
    static String compass(int dx, int dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz));                                  // 0 is north, 90 is east
        String[] points = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return points[(int) Math.floorMod(Math.round(angle / 45), 8L)];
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
        private int limit;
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

        /** One more may be caught: what a run finds, once ({@link ExpeditionRun#bonusCatch}). */
        void more() { limit++; }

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

        /** Its patience begins again; the battle it is in, if any, counts from here. */
        void clear() {
            earlier = -current;
            missed = 0;
        }

        /** A ball thrown outside battle failed to hold the wild, which counts as a turn. Returns the turns that have been played out. */
        int miss() {
            missed++;
            return earlier + current + missed;
        }
    }
}
