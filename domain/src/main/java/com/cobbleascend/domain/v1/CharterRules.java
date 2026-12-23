package com.cobbleascend.domain.v1;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.random.RandomGenerator;

/**
 * The Route Charter rules: rolling, rerolling, upgrading and corrupting a Charter, and what the run it opens holds. Pure logic: no items, no
 * store, no Minecraft. The caller passes the random source and receives a new value; taking the cost and committing the Charter in one
 * transaction under an operation ID is the store's job.
 *
 * <p>Design: the Season Design Bible, "Pillar 2: Route Charters". Names and values are first-pass and live in charter-catalog.json.
 */
public final class CharterRules {
    /** The crafting materials. They live as item stacks only: spent on a Charter, never deposited. */
    public static final Set<MaterialId> MATERIALS = Collections.unmodifiableSet(
            EnumSet.of(MaterialId.SURVEYORS_INK, MaterialId.CARTOGRAPHERS_SEAL, MaterialId.BLACK_INK));
    /** Everything that is only ever an item: the crafting materials, and the candy a boss drops. No wallet holds any of them. */
    public static final Set<MaterialId> ITEMS_ONLY = Collections.unmodifiableSet(EnumSet.of(MaterialId.SURVEYORS_INK, MaterialId.CARTOGRAPHERS_SEAL,
            MaterialId.BLACK_INK, MaterialId.COSMIC_CANDY));
    /** How often a beaten boss drops a Cosmic Candy besides its Charter, in percent. */
    public static final int CANDY_PERCENT = 33;
    /** How often a celestial boss leaves each player it pays a tier 1 Route Charter, in percent: the way back in for someone who has none left. */
    public static final int CELESTIAL_CHARTER_PERCENT = 25;

    /** The same while a season runs: a bigger meteor leaves one more often. */
    public static int celestialCharterPercent(MeteorRewards.Size size) {
        return switch (size) {
            case SMALL -> 15;
            case MEDIUM -> 30;
            case LARGE -> 60;
        };
    }
    /** How often a wild Pokemon beaten in a Charter's run drops an Imprint Shard, in percent. */
    public static final int SHARD_PERCENT = 15;

    private static final Set<String> MODIFIER_IDS = Set.of("blind", "thin_herd", "spooked", "skittish", "few_balls", "short_night");

    /** One modifier's numbers, by level I to IV: what it takes ({@code values}) and what it pays ({@code rewards}). */
    private record Modifier(String id, String name, CharterReward reward, List<Integer> values, List<Integer> rewards) {}

    private final Map<String, Modifier> modifiers;
    private final List<Integer> scoutCosts;
    private final Map<CharterReward, Integer> base;
    private final Map<CharterReward, Integer> ceilings;
    private final Map<CharterReward, Integer> ascendedValues;
    private final int bossBase, bossPerRarityHalf, bossPerModifierLevel, bossMax;
    private final List<Integer> levelWeights;
    private final List<Integer> warpedLevelWeights;
    private final Map<CharterCorruption, Integer> corruptionWeights;
    private final CharterCost reroll, lockedReroll, upgrade, corrupt, survey;

    private CharterRules(JsonObject catalog) {
        Json.keys(catalog, Set.of("schemaVersion", "catalogVersion", "rules", "modifiers"), Set.of("status"));
        if (Json.integer(catalog.get("schemaVersion")) != 1) throw new IllegalArgumentException("Unknown charter catalog schema");
        var rules = Json.object(catalog.get("rules"));
        Json.keys(rules, Set.of("base", "ceilings", "ascendedValues", "boss", "levelWeights", "warpedLevelWeights", "scoutCosts",
                "corruptionWeights", "costs"), Set.of());
        base = rewards(rules, "base");
        ceilings = rewards(rules, "ceilings");
        ascendedValues = rewards(rules, "ascendedValues");
        var boss = Json.object(rules.get("boss"));
        Json.keys(boss, Set.of("base", "perRarityHalf", "perModifierLevel", "max"), Set.of());
        bossBase = Json.integer(boss.get("base"));
        bossPerRarityHalf = Json.integer(boss.get("perRarityHalf"));
        bossPerModifierLevel = Json.integer(boss.get("perModifierLevel"));
        bossMax = Json.integer(boss.get("max"));
        levelWeights = integers(rules, "levelWeights", CharterModifier.MAX_LEVEL);
        warpedLevelWeights = integers(rules, "warpedLevelWeights", CharterModifier.WARPED_MAX_LEVEL);
        scoutCosts = integers(rules, "scoutCosts", CharterModifier.WARPED_MAX_LEVEL);
        var weights = Json.object(rules.get("corruptionWeights"));
        Json.keys(weights, Set.of("warped", "evened", "ascended", "destroyed"), Set.of());
        var outcomes = new EnumMap<CharterCorruption, Integer>(CharterCorruption.class);
        for (var outcome : CharterCorruption.values()) {
            int weight = Json.integer(weights.get(outcome.id()));
            if (weight < 1) throw new IllegalArgumentException("A positive weight for every corruption outcome: " + outcome.id());
            outcomes.put(outcome, weight);
        }
        corruptionWeights = outcomes;
        var costs = Json.object(rules.get("costs"));
        Json.keys(costs, Set.of("reroll", "lockedReroll", "upgrade", "corrupt", "survey"), Set.of());
        reroll = cost(costs, "reroll");
        lockedReroll = cost(costs, "lockedReroll");
        survey = cost(costs, "survey");
        upgrade = cost(costs, "upgrade");
        corrupt = cost(costs, "corrupt");
        var map = new LinkedHashMap<String, Modifier>();
        for (var element : Json.array(catalog.get("modifiers"))) {
            var entry = Json.object(element);
            Json.keys(entry, Set.of("id", "name", "reward", "values", "rewards"), Set.of());
            var modifier = new Modifier(Json.string(entry.get("id")), Json.string(entry.get("name")), reward(Json.string(entry.get("reward"))),
                    integers(entry, "values", CharterModifier.WARPED_MAX_LEVEL), integers(entry, "rewards", CharterModifier.WARPED_MAX_LEVEL));
            if (map.put(modifier.id(), modifier) != null) throw new IllegalArgumentException("Duplicate modifier: " + modifier.id());
        }
        if (!map.keySet().equals(MODIFIER_IDS)) throw new IllegalArgumentException("The catalog must list exactly " + MODIFIER_IDS);
        modifiers = Collections.unmodifiableMap(map);
    }

    public static CharterRules defaults() {
        var stream = CharterRules.class.getResourceAsStream("/cobbleascend/charter-catalog.json");
        if (stream == null) throw new IllegalStateException("Missing rules resource: charter-catalog.json");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return parse(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read rules resource", exception);
        }
    }

    public static CharterRules parse(JsonObject catalog) { return new CharterRules(catalog); }

    /** One modifier as a player reads it: "Blind II", what it takes, and what it pays. The last two are short: they share a tooltip row. */
    public record Line(String title, String price, String reward) {}

    public Line line(CharterModifier held) {
        var modifier = modifier(held);
        int value = modifier.values().get(held.level() - 1);
        int reward = modifier.rewards().get(held.level() - 1);
        var price = switch (modifier.id()) {
            case "blind" -> value < 0 ? "Scouting costs 2x" : value == 0 ? "No Scouters" : "Only " + value + " scouts";
            case "thin_herd" -> value + " fewer wild";
            case "spooked" -> "KO/miss scares " + value;
            case "skittish" -> "Flee after " + value + " turns";
            case "few_balls" -> "Only " + value + " balls";
            case "short_night" -> value + " minute limit";
            default -> throw new IllegalStateException("No wording for modifier " + modifier.id());
        };
        var pays = switch (modifier.reward()) {
            case RARITY -> "+" + halves(reward) + " rarity";
            case WILDS -> "+" + reward + " wild";
            case CATCHES -> "+" + reward + (reward == 1 ? " catch" : " catches");
        };
        return new Line(modifier.name() + " " + List.of("I", "II", "III", "IV").get(held.level() - 1), price, pays);
    }

    /** A count of half tiers as a player reads it: 3 is "1.5", 4 is "2". */
    public static String halves(int count) { return count % 2 == 0 ? Integer.toString(count / 2) : count / 2 + ".5"; }

    private Modifier modifier(CharterModifier held) {
        var modifier = modifiers.get(held.id());
        if (modifier == null) throw new IllegalArgumentException("Unknown modifier: " + held.id());
        return modifier;
    }

    /** The tier of the Charter a boss drops: one above the run's own, as far as tiers go. */
    public static int bossDropTier(int runTier) { return Math.min(Charter.MAX_TIER, runTier + 1); }

    /** A new Charter of this type and tier, with different modifiers at levels I to III. */
    public Charter roll(String type, int tier, RandomGenerator random) {
        if (tier < 1 || tier > Charter.MAX_TIER) throw new IllegalArgumentException("Invalid Charter tier: " + tier);
        return Charter.clean(type, tier, draw(Charter.modifierCount(tier), Set.of(), levelWeights, random));
    }

    /** Rolls every modifier again, except the one at {@code locked} (null for none), which stays where it is. */
    public Charter reroll(Charter charter, Integer locked, RandomGenerator random) {
        craftable(charter);
        var old = charter.modifiers();
        if (locked != null && (locked < 0 || locked >= old.size()))
            throw new CraftException(CraftException.Reason.CHARTER_UNKNOWN_MODIFIER, "No modifier " + (locked + 1) + " on this Charter");
        var rolled = new ArrayList<>(draw(old.size() - (locked == null ? 0 : 1),
                locked == null ? Set.of() : Set.of(old.get(locked).id()), levelWeights, random));
        if (locked != null) rolled.add(locked, old.get(locked));
        return Charter.clean(charter.type(), charter.tier(), rolled);
    }

    /** One Charter tier up: the modifiers stay and one new one joins them. */
    public Charter upgrade(Charter charter, RandomGenerator random) {
        craftable(charter);
        if (charter.tier() >= Charter.MAX_TIER)
            throw new CraftException(CraftException.Reason.CHARTER_MAX_TIER, "This Charter is already at the top tier");
        var held = new HashSet<String>();
        for (var modifier : charter.modifiers()) held.add(modifier.id());
        var next = new ArrayList<>(charter.modifiers());
        next.addAll(draw(1, held, levelWeights, random));
        return Charter.clean(charter.type(), charter.tier() + 1, next);
    }

    /** The one gamble. The result may be {@link CharterCorruption#DESTROYED}; either way the Charter takes no more changes. */
    public Charter corrupt(Charter charter, RandomGenerator random) {
        craftable(charter);
        var outcome = weighted(corruptionWeights, random);
        var held = charter.modifiers();
        if (outcome == CharterCorruption.DESTROYED) return new Charter(charter.type(), charter.tier(), held, outcome, null, null);
        var after = outcome == CharterCorruption.WARPED ? draw(held.size(), Set.of(), warpedLevelWeights, random) : held;
        var unique = CharterUnique.values()[random.nextInt(CharterUnique.values().length)];
        var granted = outcome == CharterCorruption.ASCENDED ? CharterReward.values()[random.nextInt(CharterReward.values().length)] : null;
        return new Charter(charter.type(), charter.tier(), after, outcome, unique, granted);
    }

    public CharterCost rerollCost(Integer locked) { return locked == null ? reroll : lockedReroll; }
    public CharterCost upgradeCost() { return upgrade; }
    public CharterCost corruptCost() { return corrupt; }
    /** What reading one more of a Charter's rumors takes. */
    public CharterCost surveyCost() { return survey; }

    /** The chance of every corruption outcome in percent, for the player to read before the gamble. */
    public Map<CharterCorruption, Double> corruptionOdds() {
        int total = 0;
        for (int weight : corruptionWeights.values()) total += weight;
        var odds = new EnumMap<CharterCorruption, Double>(CharterCorruption.class);
        for (var entry : corruptionWeights.entrySet()) odds.put(entry.getKey(), entry.getValue() * 100.0 / total);
        return odds;
    }

    /** What the run this Charter opens holds and forbids. */
    public CharterRun run(Charter charter) {
        if (charter.corruption() == CharterCorruption.DESTROYED)
            throw new CraftException(CraftException.Reason.CHARTER_DESTROYED, "This Charter was destroyed");
        var totals = new EnumMap<>(base);
        int levels = 0, removed = 0, perKnockout = 0, flee = 0, balls = 0, minutes = 0, scoutCost = 1, scoutLimit = -1;
        for (var held : charter.modifiers()) {
            var modifier = modifier(held);
            int value = modifier.values().get(held.level() - 1);
            totals.merge(modifier.reward(), modifier.rewards().get(held.level() - 1), Integer::sum);
            levels += held.level();
            switch (modifier.id()) {
                case "blind" -> {
                    scoutCost = scoutCosts.get(held.level() - 1);
                    scoutLimit = value;
                }
                case "thin_herd" -> removed = value;
                case "spooked" -> perKnockout = value;
                case "skittish" -> flee = value;
                case "few_balls" -> balls = value;
                case "short_night" -> minutes = value;
                default -> throw new IllegalStateException("No effect for modifier " + modifier.id());
            }
        }
        // Wilds a modifier takes away come off before the ceiling, so they cannot be hidden under it.
        totals.merge(CharterReward.WILDS, -removed, Integer::sum);
        for (var reward : CharterReward.values())
            totals.put(reward, reward == charter.granted() ? ascendedValues.get(reward) : Math.min(totals.get(reward), ceilings.get(reward)));
        var unique = charter.unique();
        // Unique rewards go past the ceilings, so they are applied after them.
        if (unique == CharterUnique.ALL_OR_NOTHING) totals.put(CharterReward.CATCHES, totals.get(CharterReward.CATCHES) * 2);
        int rarity = totals.get(CharterReward.RARITY);
        int boss = unique == CharterUnique.HUNTED ? 100 : Math.min(bossMax,
                bossBase + bossPerRarityHalf * (rarity - base.get(CharterReward.RARITY)) + bossPerModifierLevel * levels);
        return new CharterRun(totals.get(CharterReward.WILDS), totals.get(CharterReward.CATCHES), rarity, boss, scoutCost, scoutLimit,
                perKnockout, flee, balls, minutes, charter.corruption() == CharterCorruption.EVENED, unique);
    }

    private static void craftable(Charter charter) {
        if (charter.corruption() == CharterCorruption.DESTROYED)
            throw new CraftException(CraftException.Reason.CHARTER_DESTROYED, "This Charter was destroyed");
        if (charter.corruption() != null)
            throw new CraftException(CraftException.Reason.CHARTER_CORRUPTED, "A corrupted Charter cannot be changed");
    }

    private List<CharterModifier> draw(int count, Set<String> excluded, List<Integer> weights, RandomGenerator random) {
        var pool = new ArrayList<>(modifiers.keySet());
        pool.removeAll(excluded);
        var drawn = new ArrayList<CharterModifier>();
        for (int i = 0; i < count; i++) {
            var id = pool.remove(random.nextInt(pool.size()));
            var levels = new LinkedHashMap<Integer, Integer>();
            for (int level = 1; level <= weights.size(); level++) levels.put(level, weights.get(level - 1));
            drawn.add(new CharterModifier(id, weighted(levels, random)));
        }
        return drawn;
    }

    private static <T> T weighted(Map<T, Integer> weights, RandomGenerator random) {
        int total = 0;
        for (int weight : weights.values()) total += weight;
        int roll = random.nextInt(total);
        for (var entry : weights.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        throw new IllegalStateException("No outcome for the roll");
    }

    private static Map<CharterReward, Integer> rewards(JsonObject rules, String key) {
        var json = Json.object(rules.get(key));
        Json.keys(json, Set.of("rarity", "wilds", "catches"), Set.of());
        var map = new EnumMap<CharterReward, Integer>(CharterReward.class);
        for (var reward : CharterReward.values()) map.put(reward, Json.integer(json.get(reward.id())));
        return map;
    }

    private static CharterReward reward(String id) {
        for (var reward : CharterReward.values()) if (reward.id().equals(id)) return reward;
        throw new IllegalArgumentException("Unknown reward: " + id);
    }

    private static List<Integer> integers(JsonObject object, String key, int size) {
        var list = new ArrayList<Integer>();
        for (var item : Json.array(object.get(key))) list.add(Json.integer(item));
        if (list.size() != size) throw new IllegalArgumentException(key + " needs " + size + " numbers");
        return List.copyOf(list);
    }

    private static CharterCost cost(JsonObject costs, String key) {
        var json = Json.object(costs.get(key));
        Json.keys(json, Set.of("item", "count"), Set.of());
        return new CharterCost(Json.string(json.get("item")), Json.integer(json.get("count")));
    }
}
