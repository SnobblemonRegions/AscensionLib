package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasDirector.Dials;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.level.block.Rotation;

/**
 * How an expedition's isles lie this time, decided by the Charter's seed and its {@link AtlasMap}. Isles sit on a grid north of the camp and are
 * joined by bridges between neighbouring cells; the map's shape decides which cells are used and which are joined. Every isle in
 * {@code islands} can be reached over {@code bridges}, except those a {@link Secret} leads to. The type's own fifteen islands are the landmarks;
 * the ground between them is wild isles, forged for this Charter alone ({@link IsleForge}).
 */
record ExpeditionLayout(List<Placed> islands, List<Bridge> bridges, List<Secret> secrets) {
    static final String CAMP = "camp";

    /**
     * The islands of one type's expedition: the camp every one starts on, the {@code finale} at the far end, and the {@code others} between
     * (tools/atlas_&lt;type&gt;.py writes one structure for each, under structure/atlas/&lt;type&gt;/). Names are unique across types, so one
     * table can say what players call them.
     */
    record Roster(String finale, List<String> others) {
        Roster {
            others = List.copyOf(others);
        }

        /** Every structure file the type's ground is made of. */
        List<String> files() {
            var all = new ArrayList<String>(List.of(CAMP, finale));
            all.addAll(others);
            return all;
        }
    }

    static final Map<String, Roster> ROSTERS = Map.ofEntries(
            Map.entry("grass", new Roster("elder", List.of("shrine", "tanglewood", "hollow_log", "gorge", "highland", "caverns", "mushrooms", "orchard",
                    "lilypond", "bamboo", "watchtower", "terraces", "ruins"))),
            Map.entry("fire", new Roster("caldera", List.of("obsidian_spires", "lava_lake", "old_forge", "ember_grove", "ash_dunes", "magma_terraces",
                    "fossil_pit", "burnt_ruins", "glow_caverns", "cinder_chasm", "brazier_tower", "cinder_ridge", "sulphur_flats"))),
            Map.entry("water", new Roster("tidal_spire", List.of("coral_reef", "kelp_forest", "shipwreck", "tide_pools", "lagoon", "cascades", "mangrove",
                    "waterwheel", "pier", "lighthouse", "hot_spring", "drowned_ruins", "sea_arch"))),
            Map.entry("electric", new Roster("thunderhead", List.of("pylon_field", "generator", "static_meadow", "tesla_coils", "needle_hill",
                    "crystal_hollow", "struck_forest", "magnet_quarry", "glass_dunes", "storm_cloud", "scrapyard", "lab", "battery_stacks"))),
            Map.entry("ice", new Roster("glacier_peak", List.of("frozen_lake", "snow_forest", "ice_cave", "igloo_village", "ice_spires", "aurora_ridge",
                    "snowman_garden", "lodge", "frozen_falls", "frozen_ship", "observatory", "mammoth_bones", "snow_drifts"))),
            Map.entry("ghost", new Roster("bell_tower", List.of("graveyard", "haunted_manor", "dead_forest", "crypt", "wisp_marsh", "pumpkin_patch",
                    "chapel_ruins", "witch_hut", "carnival", "library", "seance_circle", "lantern_walk", "old_well"))),
            Map.entry("dragon", new Roster("roost", List.of("dragon_skull", "treasure_hoard", "egg_nest", "rib_cage", "obsidian_pillars", "purpur_ruins",
                    "scale_ridge", "meteor_crater", "dragon_shrine", "amethyst_fangs", "battle_ruins", "slayer_camp", "dragon_gate"))),
            Map.entry("fairy", new Roster("castle", List.of("mushroom_ring", "flower_meadow", "cherry_grove", "wishing_well", "fairy_houses", "rainbow_arch",
                    "sweet_grove", "moon_garden", "giant_stump", "maypole", "gem_garden", "tea_party", "fountain_court"))),
            Map.entry("rock", new Roster("monolith", List.of("mesa", "stone_arch", "balanced_rocks", "canyon", "boulder_field", "stone_quarry", "cave_mouth",
                    "fossil_dig", "stone_circle", "zen_garden", "totem_poles", "cliff_houses", "watch_ruin"))),
            Map.entry("poison", new Roster("venom_spire", List.of("toxic_pools", "spore_forest", "mangrove_bog", "spider_den", "alchemy_lab", "gas_vents",
                    "giant_cauldron", "herb_garden", "boardwalk", "frog_pond", "trash_heap", "sludge_falls", "swamp_hut"))),
            Map.entry("steel", new Roster("citadel", List.of("gear_works", "foundry", "rail_yard", "radar_station", "crane_dock", "turbine_field",
                    "bunker", "pipe_maze", "solar_field", "searchlight_tower", "robot_yard", "suspension_span", "boiler_room"))),
            Map.entry("normal", new Roster("grand_market", List.of("ranch", "windmill", "wheat_fields", "village_green", "covered_bridge", "barn", "picnic_hill",
                    "schoolhouse", "clock_square", "sunflower_rows", "duck_pond", "campground", "signpost_hill"))),
            Map.entry("fighting", new Roster("grand_dojo", List.of("sparring_ring", "training_posts", "waterfall_shrine", "banner_court", "stone_lanterns", "boulder_yard", "bamboo_court",
                    "tatami_hall", "gong_tower", "log_run", "meditation_garden", "champions_statue", "rope_bridges"))),
            Map.entry("ground", new Roster("sand_palace", List.of("oasis", "clay_pits", "termite_mounds", "cactus_garden", "dig_camp", "buried_temple", "dry_riverbed",
                    "sandstone_arch", "mud_village", "bone_field", "painted_hills", "drill_site", "hoodoo_grove"))),
            Map.entry("flying", new Roster("cloud_temple", List.of("kite_field", "windsock_hill", "balloon_dock", "feather_nest", "bird_houses", "cloud_bank", "airship",
                    "wind_chimes", "sky_lighthouse", "pinwheel_meadow", "perch_spires", "glider_ramp", "weather_station"))),
            Map.entry("psychic", new Roster("mind_spire", List.of("mirror_pool", "floating_cubes", "hypno_spiral", "crystal_ball", "chess_garden", "hourglass", "star_dial",
                    "levitating_stones", "impossible_stairs", "eye_gate", "prism_hall", "telescope_hill", "moon_arch"))),
            Map.entry("bug", new Roster("queens_hive", List.of("honeycomb_wall", "web_gallery", "giant_flowers", "ant_hill", "fallen_trunk", "cocoon_grove", "leaf_bridge",
                    "mushroom_logs", "beetle_statue", "dewdrop_meadow", "silk_looms", "butterfly_house", "bramble_maze"))),
            Map.entry("dark", new Roster("midnight_keep", List.of("shadow_market", "broken_moon", "crow_roost", "thorn_gate", "black_lake", "alley_ruins", "obelisk_row",
                    "masked_statues", "lamp_street", "smugglers_cove", "velvet_theatre", "eclipse_altar", "sunken_cells"))));

    /** The roster of a type that has an expedition. */
    static Roster roster(String type) {
        var roster = ROSTERS.get(type);
        if (roster == null) throw new IllegalArgumentException("No expedition for " + type);
        return roster;
    }

    /** The grid reaches this many cells east and west of the camp, and this many north of it. */
    static final int WIDE = 4, DEEP = 8;
    /** Isles on a map, about: the drawn shapes (spiral, ring, crown) have their own count. */
    static final int ISLES = 43, FEWER = 28, MORE = 48;
    /** Blocks from one layer of a map in tiers to the next, and the most a bridge may climb. */
    static final int TIER = 10, CLIMB = 12;

    /** A place on the grid: {@code x} east of the camp, {@code z} south of it, so never above 0. */
    record Cell(int x, int z) {
        List<Cell> neighbours() {
            var out = new ArrayList<Cell>(4);
            for (var next : new Cell[] {new Cell(x, z - 1), new Cell(x + 1, z), new Cell(x, z + 1), new Cell(x - 1, z)})
                if (Math.abs(next.x) <= WIDE && next.z <= 0 && next.z >= -DEEP) out.add(next);
            return out;
        }

        int steps(Cell other) { return Math.abs(x - other.x) + Math.abs(z - other.z); }
    }

    /**
     * An isle where it stands. {@code island} is its structure, or for a wild isle ({@code kind} set) an id of its own on this map;
     * {@code height} is how far its ground is above the camp's, {@code region} which of the map's three regions it lies in.
     */
    record Placed(String island, Cell cell, Rotation turn, int height, int region, String name, IsleForge.Kind kind) {
        boolean wild() { return kind != null; }

        boolean camp() { return island.equals(CAMP); }
    }

    record Bridge(Cell from, Cell to) {
        boolean joins(Cell a, Cell b) { return from.equals(a) && to.equals(b) || from.equals(b) && to.equals(a); }

        boolean touches(Cell cell) { return from.equals(cell) || to.equals(cell); }

        Cell other(Cell cell) { return from.equals(cell) ? to : from; }
    }

    /** A bridge that is not there until something is done: {@code rumor} says what, null for a smuggler's signal ({@link Mechanic#SIGNALS}). */
    record Secret(Bridge bridge, Rumor rumor) {}

    private static final Cell HOME = new Cell(0, 0);

    /** The cells and links a shape gives, before anything is put on them. */
    private static final class Draft {
        final Set<Cell> cells = new LinkedHashSet<>(List.of(HOME));
        final List<Bridge> links = new ArrayList<>();
        final Map<Cell, Integer> region = new HashMap<>(), height = new HashMap<>();
        Cell finale;

        void link(Cell a, Cell b) {
            cells.add(a);
            cells.add(b);
            if (links.stream().noneMatch(l -> l.joins(a, b))) links.add(new Bridge(a, b));
        }

        void road(List<Cell> path) {
            for (int i = 1; i < path.size(); i++) link(path.get(i - 1), path.get(i));
        }

        /** Links between neighbouring cells that are not joined yet, among those that {@code may} be. */
        List<Bridge> spare(java.util.function.BiPredicate<Cell, Cell> may) {
            var out = new ArrayList<Bridge>();
            var list = List.copyOf(cells);
            for (int i = 0; i < list.size(); i++)
                for (int j = i + 1; j < list.size(); j++) {
                    var a = list.get(i);
                    var b = list.get(j);
                    if (a.steps(b) == 1 && may.test(a, b) && links.stream().noneMatch(l -> l.joins(a, b))) out.add(new Bridge(a, b));
                }
            return out;
        }

        /** Grows by single cells from {@code from} within {@code in}, until {@code until} of the given set are used. */
        void grow(Random random, Set<Cell> grown, Collection<Cell> in, int until) {
            while (grown.size() < until) {
                var open = new ArrayList<Bridge>();
                for (var cell : grown)
                    for (var next : cell.neighbours())
                        if (in.contains(next) && !cells.contains(next)) open.add(new Bridge(cell, next));
                if (open.isEmpty()) return;
                var chosen = open.get(random.nextInt(open.size()));
                link(chosen.from(), chosen.to());
                grown.add(chosen.to());
            }
        }
    }

    /** Any of the type's maps, for a caller that has only a seed. */
    static ExpeditionLayout of(long seed, String type) { return AtlasDirector.plan(seed, type).layout(); }

    static ExpeditionLayout of(long seed, AtlasMap map, List<Rumor> rumors, Dials dials) {
        var random = new Random(seed ^ 0x5DEECE66DL);
        int size = dials.reach() > 0 ? FEWER : dials.reach() < 0 ? MORE : ISLES;
        boolean small = dials.reach() > 0;
        var draft = switch (map.shape()) {
            case ARCHIPELAGO -> archipelago(random, size);
            case LATTICE -> lattice(random, size);
            case SPIRAL -> spiral(random, small);
            case RING -> ring(random, small);
            case CROWN -> crown(random, small);
            case SPINE -> spine(random, size);
            case TIERS -> tiers(random, size, descends(map.mechanic()) ? -TIER : TIER);
            case SPLIT -> split(random, size, map.mechanic() == Mechanic.MIRRORED);
        };
        // a drawn shape has no size to turn up, so more isles means side isles off its road
        boolean drawn = map.shape() == AtlasMap.Shape.SPIRAL || map.shape() == AtlasMap.Shape.RING || map.shape() == AtlasMap.Shape.CROWN;
        if (drawn && dials.reach() < 0) branches(draft, random, draft.cells.size() + MORE - ISLES);
        if (map.shape() != AtlasMap.Shape.TIERS) hills(draft, random);
        return furnish(draft, map, rumors, random);
    }

    /** Maps in tiers that go down from the camp and not up. */
    static boolean descends(Mechanic mechanic) {
        return mechanic == Mechanic.BUBBLES || mechanic == Mechanic.SLIDES || mechanic == Mechanic.SHAFTS;
    }

    private static List<Cell> box(int west, int east, int south, int north) {
        var out = new ArrayList<Cell>();
        for (int z = south; z >= north; z--)
            for (int x = west; x <= east; x++) out.add(new Cell(x, z));
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------------------- the shapes

    private static Draft archipelago(Random random, int size) {
        var d = new Draft();
        d.grow(random, new LinkedHashSet<>(List.of(HOME)), box(-WIDE, WIDE, 0, -DEEP), size);
        loops(d, random, 0.4, (a, b) -> true);
        areas(d, random);
        d.finale = furthest(d, random, d.cells);
        return d;
    }

    private static Draft lattice(Random random, int size) {
        var d = new Draft();
        int half = size == FEWER ? 2 : 3;
        var in = box(-half, half, 0, size == MORE ? -6 : -5);
        d.grow(random, new LinkedHashSet<>(List.of(HOME)), in, in.size());
        loops(d, random, 0.75, (a, b) -> true);
        areas(d, random);
        d.finale = furthest(d, random, d.cells);
        return d;
    }

    private static Draft spiral(Random random, boolean small) {
        int[][] turns = small ? new int[][] {{0, 0}, {-3, 0}, {-3, -6}, {3, -6}, {3, -2}, {-1, -2}, {-1, -4}, {1, -4}}
                : new int[][] {{0, 0}, {-4, 0}, {-4, -8}, {4, -8}, {4, -2}, {-2, -2}, {-2, -6}, {2, -6}, {2, -4}, {0, -4}};
        int flip = random.nextBoolean() ? 1 : -1;
        var path = new ArrayList<Cell>(List.of(HOME));
        for (int i = 1; i < turns.length; i++) {
            var to = new Cell(turns[i][0] * flip, turns[i][1]);
            while (!path.get(path.size() - 1).equals(to)) {
                var at = path.get(path.size() - 1);
                path.add(new Cell(at.x() + Integer.signum(to.x() - at.x()), at.z() + Integer.signum(to.z() - at.z())));
            }
        }
        var d = new Draft();
        d.road(path);
        for (int i = 0; i < path.size(); i++) d.region.put(path.get(i), i * 3 / path.size());
        d.finale = path.get(path.size() - 1);
        // stepping stones across the gap between two turns: each cuts off a stretch of the road
        var gaps = new ArrayList<List<Cell>>();
        for (var cell : box(-WIDE, WIDE, -1, -DEEP + 1)) {
            if (d.cells.contains(cell)) continue;
            for (var pair : List.of(List.of(new Cell(cell.x() - 1, cell.z()), new Cell(cell.x() + 1, cell.z())),
                    List.of(new Cell(cell.x(), cell.z() - 1), new Cell(cell.x(), cell.z() + 1)))) {
                int a = path.indexOf(pair.get(0)), b = path.indexOf(pair.get(1));
                if (a > 0 && b > 0 && Math.abs(a - b) > 6 && Math.max(a, b) < path.size() - 2) gaps.add(List.of(pair.get(0), cell, pair.get(1)));
            }
        }
        Collections.shuffle(gaps, random);
        for (var gap : gaps.subList(0, Math.min(2, gaps.size()))) {
            if (d.cells.contains(gap.get(1))) continue;
            d.road(gap);
            d.region.put(gap.get(1), d.region.get(gap.get(0)));
        }
        return d;
    }

    private static List<Cell> square(Cell middle, int r) {
        return box(middle.x() - r, middle.x() + r, middle.z() + r, middle.z() - r).stream()
                .filter(c -> Math.max(Math.abs(c.x() - middle.x()), Math.abs(c.z() - middle.z())) == r).toList();
    }

    /** The square with its corners taken in, as near to a circle as a grid of bridges comes. */
    private static List<Cell> round(Cell middle, int r) {
        var out = new ArrayList<Cell>();
        for (var c : square(middle, r)) {
            int dx = c.x() - middle.x(), dz = c.z() - middle.z(), x = Math.abs(dx), z = Math.abs(dz);
            int cut = r > 3 ? 2 : 1;
            if (x + z > 2 * r - cut) out.add(new Cell(middle.x() + Integer.signum(dx) * (z == r && x == r ? r - 1 : z == r ? r - cut : r - 1),
                    middle.z() + Integer.signum(dz) * (z == r && x == r ? r - 1 : z == r ? r - 1 : r - cut)));
            else out.add(c);
        }
        return out;
    }

    private static void around(Draft d, Collection<Cell> square) {
        for (var a : square)
            for (var b : square)
                if (a.steps(b) == 1) d.link(a, b);
    }

    private static Draft ring(Random random, boolean small) {
        int r = small ? 3 : 4;
        var middle = new Cell(0, -r);
        var d = new Draft();
        var rim = round(middle, r);
        around(d, rim);
        for (int[] way : new int[][] {{-1, 0}, {1, 0}, {0, -1}}) {
            var chord = new ArrayList<Cell>();
            for (int k = r; k >= 0; k--) chord.add(new Cell(middle.x() + way[0] * k, middle.z() + way[1] * k));
            d.road(chord);
        }
        // the ring is broken once, off the camp's side, so that round one way is not as good as round the other
        var breaks = d.links.stream().filter(l -> rim.containsAll(List.of(l.from(), l.to())) && !l.touches(HOME)
                && l.from().z() < 0 && l.to().z() < 0).toList();
        d.links.remove(breaks.get(random.nextInt(breaks.size())));
        for (var cell : d.cells)
            d.region.put(cell, !rim.contains(cell) ? 2 : cell.z() >= middle.z() ? 0 : 1);
        d.finale = middle;
        return d;
    }

    private static Draft crown(Random random, boolean small) {
        int r = small ? 2 : 3;
        var middle = new Cell(0, -r);
        var d = new Draft();
        for (int k = r; k > 1; k--) around(d, square(middle, k));
        var ways = new ArrayList<>(List.of(new int[] {-1, 0}, new int[] {1, 0}, new int[] {0, -1}));
        for (int k = r; k > 1; k--) {
            Collections.shuffle(ways, random);
            for (var way : ways.subList(0, 2))
                d.link(new Cell(middle.x() + way[0] * k, middle.z() + way[1] * k), new Cell(middle.x() + way[0] * (k - 1), middle.z() + way[1] * (k - 1)));
        }
        if (small) around(d, square(middle, 1));
        for (var way : ways.subList(0, 2)) d.link(new Cell(way[0], middle.z() + way[1]), middle);
        for (var cell : d.cells) {
            int out = Math.max(Math.abs(cell.x()), Math.abs(cell.z() - middle.z()));
            d.region.put(cell, out == r ? 0 : out == r - 1 && !(small && cell.z() < middle.z()) ? 1 : 2);
        }
        d.finale = middle;
        return d;
    }

    private static Draft spine(Random random, int size) {
        var d = new Draft();
        int side = random.nextBoolean() ? 1 : -1;
        var path = new ArrayList<Cell>(List.of(HOME));
        for (int z = 0; z >= -DEEP; z -= 2) {                                          // sweeps from side to side, a row apart
            int to = side * (z == -DEEP ? random.nextInt(2) : 2 + random.nextInt(3));
            while (path.get(path.size() - 1).x() != to) {
                var at = path.get(path.size() - 1);
                path.add(new Cell(at.x() + Integer.signum(to - at.x()), at.z()));
            }
            if (z > -DEEP) for (int k = 1; k <= 2; k++) path.add(new Cell(to, z - k));
            side = -side;
        }
        while (path.size() > size * 3 / 4) path.remove(path.size() - 1);
        d.road(path);
        for (int i = 0; i < path.size(); i++) d.region.put(path.get(i), i * 3 / path.size());
        d.finale = path.get(path.size() - 1);
        branches(d, random, size);
        return d;
    }

    /** Grows side isles, one or two long, off the road and never back onto it, until there are {@code until}. */
    private static void branches(Draft d, Random random, int until) {
        for (int tries = 0; tries < 400 && d.cells.size() < until; tries++) {
            var from = List.copyOf(d.cells).get(random.nextInt(d.cells.size()));
            if (from.equals(d.finale) || from.equals(HOME)) continue;
            var open = from.neighbours().stream().filter(c -> !d.cells.contains(c)).toList();
            if (open.isEmpty()) continue;
            var to = open.get(random.nextInt(open.size()));
            d.link(from, to);
            d.region.put(to, d.region.get(from));
        }
    }

    private static Draft tiers(Random random, int size, int step) {
        var d = new Draft();
        var entry = HOME;
        List<Cell> below = null;
        for (int tier = 0; tier < 3; tier++) {
            int south = -3 * tier, north = south - 2;
            var in = box(-WIDE, WIDE, south, north);
            var grown = new LinkedHashSet<>(List.of(entry));
            d.grow(random, grown, in, size / 3 + (tier == 1 ? size % 3 : 0));
            if (tier < 2 && grown.stream().noneMatch(c -> c.z() == north)) {            // a way on needs an isle on the far side
                var last = grown.stream().min(Comparator.comparingInt(Cell::z)).orElseThrow();
                for (var at = last; at.z() > north; at = new Cell(at.x(), at.z() - 1)) {
                    d.link(at, new Cell(at.x(), at.z() - 1));
                    grown.add(new Cell(at.x(), at.z() - 1));
                }
            }
            var here = grown;
            loops(d, random, 0.35, (a, b) -> here.contains(a) && here.contains(b));
            for (var cell : grown) {
                d.region.put(cell, tier);
                d.height.put(cell, tier * step + (cell.equals(HOME) ? 0 : random.nextInt(3) - 1));
            }
            if (below != null) {                                                       // a second way up, where the two layers face each other
                var first = entry;
                var facing = below.stream().filter(c -> c.z() == south + 1 && c.x() != first.x() && grown.contains(new Cell(c.x(), c.z() - 1))).toList();
                if (!facing.isEmpty()) {
                    var from = facing.get(random.nextInt(facing.size()));
                    d.link(from, new Cell(from.x(), from.z() - 1));
                }
            }
            if (tier == 2) {
                d.finale = furthest(d, random, grown);
                break;
            }
            var exits = grown.stream().filter(c -> c.z() == north).toList();
            var exit = exits.get(random.nextInt(exits.size()));
            entry = new Cell(exit.x(), exit.z() - 1);
            d.link(exit, entry);
            below = List.copyOf(grown);
        }
        return d;
    }

    private static Draft split(Random random, int size, boolean mirrored) {
        var d = new Draft();
        var south = new LinkedHashSet<>(List.of(HOME));
        d.grow(random, south, box(-WIDE, WIDE, 0, -3), size / 2);
        if (south.stream().noneMatch(c -> c.z() == -3)) {
            var last = south.stream().min(Comparator.comparingInt(Cell::z)).orElseThrow();
            for (var at = last; at.z() > -3; at = new Cell(at.x(), at.z() - 1)) {
                d.link(at, new Cell(at.x(), at.z() - 1));
                south.add(new Cell(at.x(), at.z() - 1));
            }
        }
        loops(d, random, 0.4, (a, b) -> true);
        var shore = south.stream().filter(c -> c.z() == -3).toList();
        var gate = shore.get(random.nextInt(shore.size()));
        var seam = new Cell(gate.x(), -4);
        var over = new Cell(gate.x(), -5);
        var half = List.copyOf(d.links);
        d.link(gate, seam);
        d.link(seam, over);
        if (mirrored) {
            for (var link : half) d.link(new Cell(link.from().x(), -DEEP - link.from().z()), new Cell(link.to().x(), -DEEP - link.to().z()));
            d.finale = new Cell(0, -DEEP);
        } else {
            var north = new LinkedHashSet<>(List.of(over));
            d.grow(random, north, box(-WIDE, WIDE, -5, -DEEP), size - size / 2 - 1);
            loops(d, random, 0.4, (a, b) -> north.contains(a) && north.contains(b));
            d.finale = furthest(d, random, north);
        }
        for (var cell : d.cells) d.region.put(cell, cell.steps(seam) <= 2 ? 2 : cell.z() > -4 ? 0 : 1);
        return d;
    }

    private static void loops(Draft d, Random random, double share, java.util.function.BiPredicate<Cell, Cell> may) {
        var spare = d.spare(may);
        Collections.shuffle(spare, random);
        for (var link : spare.subList(0, (int) Math.round(spare.size() * share))) d.link(link.from(), link.to());
    }

    /** Three areas round three isles far apart, the first of them the camp, none too small to be one. */
    private static void areas(Draft d, Random random) {
        var cells = List.copyOf(d.cells);
        Map<Cell, Integer> best = null;
        int smallest = -1;
        for (int tries = 0; tries < 24; tries++) {
            var hearts = List.of(HOME, cells.get(random.nextInt(cells.size())), cells.get(random.nextInt(cells.size())));
            var region = new HashMap<Cell, Integer>();
            var count = new int[3];
            for (var cell : cells) {
                int nearest = 0;
                for (int i = 1; i < 3; i++) if (cell.steps(hearts.get(i)) < cell.steps(hearts.get(nearest))) nearest = i;
                region.put(cell, nearest);
                count[nearest]++;
            }
            int least = Math.min(count[0], Math.min(count[1], count[2]));
            if (least > smallest) {
                smallest = least;
                best = region;
            }
        }
        d.region.putAll(best);
    }

    private static Cell furthest(Draft d, Random random, Collection<Cell> among) {
        var far = distances(HOME, d.links);
        int most = among.stream().mapToInt(far::get).max().orElseThrow();
        var ends = among.stream().filter(c -> far.get(c) == most).toList();
        return ends.get(random.nextInt(ends.size()));
    }

    /** Gentle high and low ground: neighbours never differ by more than a bridge can climb. */
    private static void hills(Draft d, Random random) {
        long seed = random.nextLong();
        for (var cell : d.cells) {
            double wave = Math.sin(cell.x() * 1.3 + (seed & 7)) + Math.cos(cell.z() * 1.1 + (seed >> 3 & 7));
            d.height.put(cell, cell.equals(HOME) ? 0 : (int) Math.round(wave * 2.5) + new Random(seed + cell.x() * 31L + cell.z()).nextInt(3) + 3);
        }
        for (var cell : HOME.neighbours()) d.height.computeIfPresent(cell, (c, h) -> Math.min(h, 6));
    }

    // ------------------------------------------------------------------------------------------------------- what stands on each cell

    private static ExpeditionLayout furnish(Draft d, AtlasMap map, List<Rumor> rumors, Random random) {
        var roster = roster(map.type());
        var secrets = new ArrayList<Secret>();
        var hidden = new HashSet<Cell>();
        if (rumors.contains(Rumor.HIDDEN_ISLE)) hide(d, random, hidden, secrets, Rumor.HIDDEN_ISLE);
        if (rumors.contains(Rumor.GLYPH_TRAIL)) hide(d, random, hidden, secrets, Rumor.GLYPH_TRAIL);
        if (map.mechanic() == Mechanic.SIGNALS) for (int i = 0; i < 4; i++) hide(d, random, hidden, secrets, null);

        // the landmarks, spread over the three regions in turn
        var open = new ArrayList<List<Cell>>(List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
        for (var cell : d.cells) if (!cell.equals(HOME) && !cell.equals(d.finale) && !hidden.contains(cell)) open.get(d.region.get(cell)).add(cell);
        for (var region : open) Collections.shuffle(region, random);
        var names = new ArrayList<>(roster.others());
        Collections.shuffle(names, random);
        var landmark = new HashMap<Cell, String>();
        for (int i = 0, turn = 0; i < names.size() && open.stream().anyMatch(r -> !r.isEmpty()); turn++) {
            var region = open.get(turn % 3);
            if (!region.isEmpty()) landmark.put(region.remove(region.size() - 1), names.get(i++));
        }

        var called = new HashSet<String>();
        for (var name : roster.files()) called.add(ExpeditionHunt.islandName(name));                    // a wild isle never has a landmark's name
        var kinds = new ArrayList<IsleForge.Kind>();
        var islands = new ArrayList<Placed>();
        int wild = 0;
        for (var cell : d.cells) {
            int region = d.region.get(cell), height = d.height.get(cell);
            var turn = Rotation.values()[random.nextInt(4)];
            if (cell.equals(HOME)) {
                islands.add(new Placed(CAMP, cell, Rotation.NONE, 0, region, "the camp", null));        // its south side is the way home
                continue;
            }
            var stands = cell.equals(d.finale) ? roster.finale() : landmark.get(cell);
            if (stands != null) {
                islands.add(new Placed(stands, cell, turn, height, region, ExpeditionHunt.islandName(stands), null));
                continue;
            }
            if (kinds.isEmpty()) {                                                       // every kind once before any comes again
                kinds.addAll(List.of(IsleForge.Kind.values()));
                Collections.shuffle(kinds, random);
            }
            var kind = kinds.remove(kinds.size() - 1);
            islands.add(new Placed("wild_" + wild++, cell, turn, height, region, IsleNames.name(map.type(), kind, random, called), kind));
        }
        return new ExpeditionLayout(List.copyOf(islands), List.copyOf(d.links), List.copyOf(secrets));
    }

    /** One more isle at the edge, joined only by a bridge that is not there yet. */
    private static void hide(Draft d, Random random, Set<Cell> hidden, List<Secret> secrets, Rumor rumor) {
        var far = distances(HOME, d.links);
        var open = new ArrayList<Bridge>();
        for (var cell : d.cells) {
            if (hidden.contains(cell) || cell.equals(d.finale) || far.getOrDefault(cell, 0) < 2) continue;
            for (var next : cell.neighbours()) if (!d.cells.contains(next)) open.add(new Bridge(cell, next));
        }
        if (open.isEmpty()) return;
        var chosen = open.get(random.nextInt(open.size()));
        hidden.add(chosen.to());
        d.cells.add(chosen.to());
        d.region.put(chosen.to(), d.region.get(chosen.from()));
        d.height.put(chosen.to(), d.height.get(chosen.from()));
        secrets.add(new Secret(chosen, rumor));
    }

    Placed at(Cell cell) { return islands.stream().filter(p -> p.cell().equals(cell)).findFirst().orElse(null); }

    /** Whether an isle can only be reached by a secret bridge. */
    boolean secret(Cell cell) { return secrets.stream().anyMatch(s -> s.bridge().to().equals(cell)); }

    Placed finale(String type) { return islands.stream().filter(p -> p.island().equals(roster(type).finale())).findFirst().orElseThrow(); }

    /** How many bridges away each cell that can be reached from {@code start} is. */
    static Map<Cell, Integer> distances(Cell start, List<Bridge> bridges) {
        var links = new HashMap<Cell, List<Cell>>();
        for (var bridge : bridges) {
            links.computeIfAbsent(bridge.from(), c -> new ArrayList<>()).add(bridge.to());
            links.computeIfAbsent(bridge.to(), c -> new ArrayList<>()).add(bridge.from());
        }
        var far = new LinkedHashMap<Cell, Integer>();
        far.put(start, 0);
        var edge = new ArrayDeque<Cell>(List.of(start));
        while (!edge.isEmpty()) {
            var cell = edge.remove();
            for (var next : links.getOrDefault(cell, List.of()))
                if (far.putIfAbsent(next, far.get(cell) + 1) == null) edge.add(next);
        }
        return far;
    }
}
