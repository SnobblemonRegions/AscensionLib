package com.ascensionlib.atlas;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.world.level.block.Rotation;

/**
 * How an expedition's fifteen islands lie this time, decided by one seed (the Charter's) and its type's {@link Roster}. Islands sit on a grid
 * north of the camp and are joined by bridges between neighbouring cells; every island can be reached, a few extra bridges give other ways
 * round, and the finale (the Great Tree on Grass) stands as many bridges from the camp as any island does.
 */
record ExpeditionLayout(List<Placed> islands, List<Bridge> bridges) {
    static final String CAMP = "camp";

    /**
     * The islands of one type's expedition: the camp every one starts on, the {@code finale} the boss island at the far end, and the
     * {@code others} between (tools/atlas_grass.py, atlas_fire.py, atlas_water.py, atlas_electric.py, atlas_ice.py, atlas_ghost.py, atlas_dragon.py, atlas_fairy.py, atlas_rock.py, atlas_poison.py and atlas_steel.py write one structure for each, under
     * structure/atlas/&lt;type&gt;/). Names are unique across types, so one table can say what players call them.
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
                    "bunker", "pipe_maze", "solar_field", "searchlight_tower", "robot_yard", "suspension_span", "boiler_room"))));

    /** The roster of a type that has an expedition. */
    static Roster roster(String type) {
        var roster = ROSTERS.get(type);
        if (roster == null) throw new IllegalArgumentException("No expedition for " + type);
        return roster;
    }
    /** The grid reaches this many cells east and west of the camp, and this many north of it. */
    static final int WIDE = 2, DEEP = 4;
    private static final int LOOPS = 5;

    /** A place on the grid: {@code x} east of the camp, {@code z} south of it, so never above 0. */
    record Cell(int x, int z) {
        List<Cell> neighbours() {
            var out = new ArrayList<Cell>(4);
            for (var next : new Cell[] {new Cell(x, z - 1), new Cell(x + 1, z), new Cell(x, z + 1), new Cell(x - 1, z)})
                if (Math.abs(next.x) <= WIDE && next.z <= 0 && next.z >= -DEEP) out.add(next);
            return out;
        }
    }

    record Placed(String island, Cell cell, Rotation turn) {}

    record Bridge(Cell from, Cell to) {
        boolean joins(Cell a, Cell b) { return from.equals(a) && to.equals(b) || from.equals(b) && to.equals(a); }
    }

    /** Grass's layout for a seed. */
    static ExpeditionLayout of(long seed) { return of(seed, "grass"); }

    static ExpeditionLayout of(long seed, String type) {
        var roster = roster(type);
        var random = new Random(seed);
        var camp = new Cell(0, 0);
        var cells = new ArrayList<Cell>(List.of(camp));
        var bridges = new ArrayList<Bridge>();
        while (cells.size() < roster.others().size() + 2) {
            var open = new ArrayList<Bridge>();
            for (var cell : cells)
                for (var next : cell.neighbours())
                    if (!cells.contains(next)) open.add(new Bridge(cell, next));
            var grown = open.get(random.nextInt(open.size()));
            cells.add(grown.to());
            bridges.add(grown);
        }
        var spare = new ArrayList<Bridge>();
        for (var cell : cells)
            for (var next : cell.neighbours()) {
                boolean once = cells.indexOf(next) > cells.indexOf(cell);
                if (once && bridges.stream().noneMatch(b -> b.joins(cell, next))) spare.add(new Bridge(cell, next));
            }
        Collections.shuffle(spare, random);
        bridges.addAll(spare.subList(0, Math.min(LOOPS, spare.size())));

        var far = distances(camp, bridges);
        int furthest = Collections.max(far.values());
        var ends = cells.stream().filter(c -> far.get(c) == furthest).toList();
        var tree = ends.get(random.nextInt(ends.size()));

        var names = new ArrayList<>(roster.others());
        Collections.shuffle(names, random);
        var islands = new ArrayList<Placed>();
        int next = 0;
        for (var cell : cells) {
            if (cell.equals(camp)) islands.add(new Placed(CAMP, cell, Rotation.NONE));             // its south side is the way home
            else islands.add(new Placed(cell.equals(tree) ? roster.finale() : names.get(next++), cell, Rotation.getRandom(source(random))));
        }
        return new ExpeditionLayout(List.copyOf(islands), List.copyOf(bridges));
    }

    private static net.minecraft.util.RandomSource source(Random random) { return net.minecraft.util.RandomSource.create(random.nextLong()); }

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
