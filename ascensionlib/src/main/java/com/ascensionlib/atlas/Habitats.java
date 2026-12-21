package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * The wild species of one type and the habitats each belongs to, told from its base stats and its evolution line. A habitat by stats is the best
 * third or so of the type at it, so every type has fast ones and sturdy ones, whatever other types can do.
 */
final class Habitats {
    /** How often each kind of wild is drawn, by the spawn pool's own bucket names; far kinder to rare ones than the open world is. */
    private static final Map<String, Integer> BUCKETS = Map.of("common", 60, "uncommon", 28, "rare", 10, "ultra-rare", 2);
    /** One species is drawn at most this often in a run, so long as there are others. */
    private static final int REPEATS = 3;
    /** The share of a type that counts as its fastest, sturdiest and strongest, and the fewest species a habitat can be drawn from. */
    static final double BAND = 0.35;
    static final int FEWEST = 3;

    record Candidate(Species species, String bucket, Set<Habitat> homes) {
        boolean rare() { return bucket.equals("rare") || bucket.equals("ultra-rare"); }

        ResourceLocation id() { return species.getResourceIdentifier(); }
    }

    /** What a species' numbers and line say about it, with no game object in it. */
    record Traits(int speed, int bulk, int attack, int special, boolean young, boolean grows, boolean second) {}

    private final List<Candidate> all;

    private Habitats(List<Candidate> all) { this.all = List.copyOf(all); }

    boolean isEmpty() { return all.isEmpty(); }

    List<Candidate> all() { return all; }

    /** Species of this type that spawn in the wild and are not Legendary, Mythical, Ultra Beasts or Paradox. */
    static Habitats of(String type) {
        var buckets = new LinkedHashMap<Species, String>();
        for (var detail : CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL().getDetails()) {
            if (!(detail instanceof PokemonSpawnDetail spawn) || spawn.getPokemon().getSpecies() == null) continue;
            var species = species(spawn.getPokemon().getSpecies());
            if (species == null || !ordinary(species) || !hasType(species, type)) continue;
            var bucket = BUCKETS.containsKey(spawn.getBucket()) ? spawn.getBucket() : "rare";
            // a species with several entries is as common as its commonest
            buckets.merge(species, bucket, (a, b) -> BUCKETS.get(a) >= BUCKETS.get(b) ? a : b);
        }
        var traits = new ArrayList<Traits>();
        for (var species : buckets.keySet()) traits.add(traits(species));
        var homes = homes(traits);
        var out = new ArrayList<Candidate>();
        int i = 0;
        for (var entry : buckets.entrySet()) out.add(new Candidate(entry.getKey(), entry.getValue(), homes.get(i++)));
        return new Habitats(out);
    }

    private static Traits traits(Species species) {
        var stats = species.getBaseStats();
        return new Traits(stats.getOrDefault(Stats.SPEED, 0), stats.getOrDefault(Stats.HP, 0) + stats.getOrDefault(Stats.DEFENCE, 0) + stats.getOrDefault(Stats.SPECIAL_DEFENCE, 0),
                stats.getOrDefault(Stats.ATTACK, 0), stats.getOrDefault(Stats.SPECIAL_ATTACK, 0), species.getPreEvolution() == null, !species.getEvolutions().isEmpty(),
                species.getSecondaryType() != null);
    }

    /** The habitats of each of a type's species, in the same order. */
    static List<Set<Habitat>> homes(List<Traits> type) {
        int swift = cut(type.stream().map(Traits::speed).toList()), bulk = cut(type.stream().map(Traits::bulk).toList());
        int attack = cut(type.stream().map(Traits::attack).toList()), special = cut(type.stream().map(Traits::special).toList());
        var out = new ArrayList<Set<Habitat>>();
        for (var t : type) {
            var homes = EnumSet.noneOf(Habitat.class);
            if (t.speed() >= swift) homes.add(Habitat.SWIFT);
            if (t.bulk() >= bulk) homes.add(Habitat.BULWARK);
            if (t.attack() >= attack) homes.add(Habitat.STRIKER);
            if (t.special() >= special) homes.add(Habitat.SAGE);
            if (t.young() && t.grows()) homes.add(Habitat.SPROUT);
            if (!t.young() && !t.grows()) homes.add(Habitat.ELDER);
            if (t.young() && !t.grows()) homes.add(Habitat.LONE);
            if (t.second()) homes.add(Habitat.HYBRID);
            out.add(homes);
        }
        return out;
    }

    /** The value that the best {@link #BAND} of these reach. */
    private static int cut(List<Integer> values) {
        if (values.isEmpty()) return 0;
        var sorted = new ArrayList<>(values);
        sorted.sort(Collections.reverseOrder());
        return sorted.get(Math.min(sorted.size() - 1, Math.max(0, (int) Math.ceil(sorted.size() * BAND) - 1)));
    }

    /** The species of a habitat; everything when there are too few to be worth calling one. */
    List<Candidate> in(Habitat home) {
        if (home == null) return all;
        var here = all.stream().filter(c -> c.homes().contains(home)).toList();
        return here.size() < FEWEST ? all : here;
    }

    /** One wild: from {@code home} so many times in a hundred, from the whole type the rest. {@code drawn} counts what has been drawn so far. */
    Candidate draw(Habitat home, int percent, Map<Species, Integer> drawn, Random random) {
        var pool = random.nextInt(100) < percent ? in(home) : all;
        var pick = draw(pool, drawn, random);
        drawn.merge(pick.species(), 1, Integer::sum);
        return pick;
    }

    private static Candidate draw(List<Candidate> pool, Map<Species, Integer> drawn, Random random) {
        var open = pool.stream().filter(c -> drawn.getOrDefault(c.species(), 0) < REPEATS).toList();
        if (open.isEmpty()) open = pool;
        var buckets = open.stream().map(Candidate::bucket).distinct().sorted().toList();
        int roll = random.nextInt(buckets.stream().mapToInt(BUCKETS::get).sum());
        String bucket = buckets.get(0);
        for (var each : buckets) {
            bucket = each;
            roll -= BUCKETS.get(each);
            if (roll < 0) break;
        }
        var chosen = bucket;
        var within = open.stream().filter(c -> c.bucket().equals(chosen)).toList();
        return within.get(random.nextInt(within.size()));
    }

    /** A rare one of a habitat, or any of it when none of them is rare. */
    Candidate prize(Habitat home, Random random) {
        var here = in(home);
        var rare = here.stream().filter(Candidate::rare).toList();
        var pool = rare.isEmpty() ? here : rare;
        return pool.get(random.nextInt(pool.size()));
    }

    /** One to be feared: fully grown, from the quarter of the type that hits hardest and moves fastest. */
    Candidate hunter(Random random) {
        var grown = all.stream().filter(c -> c.homes().contains(Habitat.ELDER) || c.homes().contains(Habitat.LONE))
                .sorted(java.util.Comparator.comparingInt((Candidate c) -> -bite(c.species())).thenComparing(c -> c.species().getName())).toList();
        if (grown.isEmpty()) return prize(Habitat.ELDER, random);
        return grown.get(random.nextInt(Math.min(grown.size(), Math.max(4, grown.size() / 4))));
    }

    private static int bite(Species species) {
        var stats = species.getBaseStats();
        return Math.max(stats.getOrDefault(Stats.ATTACK, 0), stats.getOrDefault(Stats.SPECIAL_ATTACK, 0)) + stats.getOrDefault(Stats.SPEED, 0) / 2;
    }

    /** One with a whole line above it: the first stage of a species that evolves, or null when the type has none in the wild. */
    Candidate line(Random random) {
        var young = all.stream().filter(c -> c.homes().contains(Habitat.SPROUT) && !last(c.species()).equals(c.species())).toList();
        return young.isEmpty() ? null : young.get(random.nextInt(young.size()));
    }

    /** The last stage a species grows into, by the first way it can. */
    static Species last(Species species) {
        for (int i = 0; i < 4; i++) {
            var next = species.getEvolutions().stream().map(e -> e.getResult().getSpecies()).filter(java.util.Objects::nonNull).sorted().map(Habitats::species)
                    .filter(s -> s != null && ordinary(s)).findFirst().orElse(null);
            if (next == null || next.equals(species)) return species;
            species = next;
        }
        return species;
    }

    /** The species of one line that live in the wild here, {@code species} among them. */
    List<Candidate> family(Species species) {
        var first = first(species);
        var out = all.stream().filter(c -> first(c.species()).equals(first)).toList();
        return out.isEmpty() ? all.stream().filter(c -> c.species().equals(species)).toList() : out;
    }

    private static Species first(Species species) {
        for (int i = 0; i < 4 && species.getPreEvolution() != null; i++) species = species.getPreEvolution().getSpecies();
        return species;
    }

    Candidate find(ResourceLocation id) { return all.stream().filter(c -> c.id().equals(id)).findFirst().orElse(null); }

    static Species species(String name) { return PokemonSpecies.getByIdentifier(ResourceLocation.parse(name.contains(":") ? name : "cobblemon:" + name)); }

    private static boolean ordinary(Species species) {
        var labels = species.getLabels();
        return species.getImplemented() && !labels.contains("legendary") && !labels.contains("mythical") && !labels.contains("ultra_beast") && !labels.contains("paradox");
    }

    private static boolean hasType(Species species, String type) {
        return species.getPrimaryType().getName().equalsIgnoreCase(type)
                || species.getSecondaryType() != null && species.getSecondaryType().getName().equalsIgnoreCase(type);
    }
}
