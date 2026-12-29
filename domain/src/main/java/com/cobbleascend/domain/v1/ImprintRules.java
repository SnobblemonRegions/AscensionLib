package com.cobbleascend.domain.v1;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.random.RandomGenerator;

/**
 * The Imprint catalog and its rules: which Imprints exist, how a Pokemon's prestige rank unlocks slots and raises the tier ceiling, and
 * how a roll and a reroll work (docs/IMPRINTS-DESIGN.md).
 *
 * <p>Pure logic: no wallet, no store, no Minecraft. The caller passes the Pokemon's prestige rank and the random source, and receives
 * the new slots and the cost; committing them in one store transaction under an operation ID is the store's job. A reroll never decides
 * its own randomness, so a repeated operation can be replayed from its seed.
 */
public final class ImprintRules {
    public static final int MAX_SLOTS = 4;

    private final int catalogVersion;
    private final Map<String, ImprintDefinition> imprints;
    private final List<Integer> slotUnlockRanks;
    private final int ranksPerTier;
    private final List<Integer> tierWeights;
    private final int rerollCostPerTier;
    private final int lockCostMultiplier;
    private final int pityThreshold;

    /** The result of a reroll: every slot as it stands now, what it costs in Imprint Shards, and the slots that used pity. */
    public record Reroll(List<ImprintSlot> slots, long cost, List<String> pitySlots) {
        public Reroll {
            slots = List.copyOf(slots);
            pitySlots = List.copyOf(pitySlots);
        }
    }

    public ImprintRules(int catalogVersion, List<ImprintDefinition> definitions, List<Integer> slotUnlockRanks, int ranksPerTier,
                        List<Integer> tierWeights, int rerollCostPerTier, int lockCostMultiplier, int pityThreshold) {
        if (catalogVersion < 1) throw new IllegalArgumentException("Invalid catalog version");
        this.catalogVersion = catalogVersion;
        var map = new LinkedHashMap<String, ImprintDefinition>();
        for (var definition : definitions) {
            if (map.put(definition.id(), definition) != null)
                throw new IllegalArgumentException("Duplicate imprint: " + definition.id());
        }
        if (map.isEmpty()) throw new IllegalArgumentException("The catalog needs at least one imprint");
        this.imprints = Collections.unmodifiableMap(map);
        this.slotUnlockRanks = List.copyOf(slotUnlockRanks);
        if (this.slotUnlockRanks.isEmpty() || this.slotUnlockRanks.size() > MAX_SLOTS)
            throw new IllegalArgumentException("Between 1 and " + MAX_SLOTS + " slot unlock ranks");
        for (int i = 0; i < this.slotUnlockRanks.size(); i++) {
            if (this.slotUnlockRanks.get(i) < 1 || (i > 0 && this.slotUnlockRanks.get(i) <= this.slotUnlockRanks.get(i - 1)))
                throw new IllegalArgumentException("Slot unlock ranks must be positive and strictly increasing");
        }
        if (this.slotUnlockRanks.get(0) != 1) throw new IllegalArgumentException("The first slot must unlock at prestige rank 1");
        if (ranksPerTier < 1) throw new IllegalArgumentException("ranksPerTier must be positive");
        this.ranksPerTier = ranksPerTier;
        this.tierWeights = List.copyOf(tierWeights);
        if (this.tierWeights.size() != ImprintDefinition.TIERS)
            throw new IllegalArgumentException("Exactly " + ImprintDefinition.TIERS + " tier weights");
        for (int weight : this.tierWeights) if (weight < 1) throw new IllegalArgumentException("Tier weights must be positive");
        if (rerollCostPerTier < 1 || lockCostMultiplier < 1 || pityThreshold < 1)
            throw new IllegalArgumentException("Reroll cost, lock multiplier and pity threshold must be positive");
        this.rerollCostPerTier = rerollCostPerTier;
        this.lockCostMultiplier = lockCostMultiplier;
        this.pityThreshold = pityThreshold;
    }

    public static ImprintRules defaults() { return parse(resource("imprint-catalog.json")); }

    public static ImprintRules parse(JsonObject catalog) {
        Json.keys(catalog, Set.of("schemaVersion", "catalogVersion", "rules", "imprints"), Set.of("status"));
        if (Json.integer(catalog.get("schemaVersion")) != 1) throw new IllegalArgumentException("Unknown imprint catalog schema");
        var rules = Json.object(catalog.get("rules"));
        Json.keys(rules, Set.of("slotUnlockRanks", "ranksPerTier", "tierWeights", "rerollCostPerTier", "lockCostMultiplier",
                "pityThreshold"), Set.of());
        var definitions = new ArrayList<ImprintDefinition>();
        for (var element : Json.array(catalog.get("imprints"))) {
            var entry = Json.object(element);
            Json.keys(entry, Set.of("id", "name", "family", "weight", "effect", "bands"), Set.of());
            var bands = new ArrayList<RankBand>();
            for (var pair : Json.array(entry.get("bands"))) {
                var range = Json.array(pair);
                if (range.size() != 2) throw new IllegalArgumentException("A band is [min, max]");
                bands.add(new RankBand(Json.integer(range.get(0)), Json.integer(range.get(1))));
            }
            definitions.add(new ImprintDefinition(Json.string(entry.get("id")), Json.string(entry.get("name")),
                    Json.string(entry.get("family")), Json.integer(entry.get("weight")), Json.string(entry.get("effect")), bands));
        }
        return new ImprintRules(Json.integer(catalog.get("catalogVersion")), definitions,
                integers(rules.get("slotUnlockRanks")), Json.integer(rules.get("ranksPerTier")),
                integers(rules.get("tierWeights")), Json.integer(rules.get("rerollCostPerTier")),
                Json.integer(rules.get("lockCostMultiplier")), Json.integer(rules.get("pityThreshold")));
    }

    private static List<Integer> integers(com.google.gson.JsonElement element) {
        var list = new ArrayList<Integer>();
        for (var item : Json.array(element)) list.add(Json.integer(item));
        return list;
    }

    private static JsonObject resource(String name) {
        var stream = ImprintRules.class.getResourceAsStream("/cobbleascend/" + name);
        if (stream == null) throw new IllegalStateException("Missing rules resource: " + name);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read rules resource", exception);
        }
    }

    public int catalogVersion() { return catalogVersion; }
    public Collection<ImprintDefinition> imprints() { return imprints.values(); }
    public int pityThreshold() { return pityThreshold; }

    public ImprintDefinition imprint(String id) {
        var result = imprints.get(id);
        if (result == null) throw new IllegalArgumentException("Unknown imprint: " + id);
        return result;
    }

    /** How many Imprint slots a Pokemon of this prestige rank has. Zero before its first prestige. */
    public int slotsUnlocked(int prestigeRank) {
        int count = 0;
        for (int unlock : slotUnlockRanks) if (prestigeRank >= unlock) count++;
        return count;
    }

    /** The highest tier this prestige rank can roll: 0 before the first prestige, then one more every {@code ranksPerTier} ranks, up to 5. */
    public int tierCeiling(int prestigeRank) {
        if (prestigeRank < 1) return 0;
        return Math.min(ImprintDefinition.TIERS, 1 + prestigeRank / ranksPerTier);
    }

    /** The lowest prestige rank whose tier ceiling reaches {@code tier} (1 to 5): what a page says to explain a tier that is still closed. */
    public int rankForTier(int tier) {
        if (tier < 1 || tier > ImprintDefinition.TIERS) throw new IllegalArgumentException("Tier outside 1-5: " + tier);
        return tier == 1 ? 1 : (tier - 1) * ranksPerTier;
    }

    /** The prestige ranks at which each Imprint slot opens, in slot order. */
    public List<Integer> slotUnlockRanks() { return slotUnlockRanks; }

    /** The cost of one reroll in Imprint Shards: a fixed amount per tier of the ceiling, multiplied when one Imprint is locked. */
    public long rerollCost(int prestigeRank, boolean lockingOne) {
        long base = (long) rerollCostPerTier * tierCeiling(prestigeRank);
        return lockingOne ? base * lockCostMultiplier : base;
    }

    /**
     * The Imprint a prestige to {@code newRank} grants, if that rank unlocks a new slot, rolled for free. Empty when the rank unlocks
     * nothing, or when that slot is already filled (so a repeated prestige callback cannot grant twice).
     */
    public Optional<ImprintSlot> grantOnPrestige(int newRank, List<ImprintSlot> existing, RandomGenerator random) {
        int now = slotsUnlocked(newRank);
        if (now == slotsUnlocked(newRank - 1)) return Optional.empty();
        String slotId = ImprintSlot.slotId(now - 1);
        for (var slot : existing) if (slot.slotId().equals(slotId)) return Optional.empty();
        return Optional.of(roll(slotId, tierCeiling(newRank), familiesOf(existing, null), 0, random).slot());
    }

    /**
     * Rerolls every Imprint of a Pokemon except an optionally locked one, for one cost. Slots are rolled in index order and a rolled
     * family blocks later slots, so the result is always a valid set. All or nothing: a refusal changes nothing.
     *
     * @param lockedSlotId the one slot to keep as it is, or null to reroll them all
     */
    public Reroll reroll(int prestigeRank, List<ImprintSlot> slots, String lockedSlotId, RandomGenerator random) {
        int ceiling = tierCeiling(prestigeRank);
        if (ceiling < 1 || slots.isEmpty())
            throw new CraftException(CraftException.Reason.NO_IMPRINT_SLOT, "This Pokemon has no Imprint to reroll");
        if (lockedSlotId != null) {
            if (slots.stream().noneMatch(s -> s.slotId().equals(lockedSlotId)))
                throw new CraftException(CraftException.Reason.UNKNOWN_SLOT, "Unknown Imprint slot: " + lockedSlotId);
            if (slots.size() < 2)
                throw new CraftException(CraftException.Reason.NOTHING_TO_LOCK, "A single Imprint cannot be locked");
        }
        var ordered = new ArrayList<>(slots);
        ordered.sort(Comparator.comparingInt(ImprintSlot::index));
        var result = new ArrayList<ImprintSlot>();
        var taken = new HashSet<String>();
        if (lockedSlotId != null) {
            for (var slot : ordered) if (slot.slotId().equals(lockedSlotId)) taken.add(imprint(slot.imprintId()).family());
        }
        var pity = new ArrayList<String>();
        for (var slot : ordered) {
            if (slot.slotId().equals(lockedSlotId)) {
                result.add(slot);
                continue;
            }
            var rolled = roll(slot.slotId(), ceiling, taken, slot.pityMisses(), random);
            taken.add(imprint(rolled.slot().imprintId()).family());
            if (rolled.pityApplied()) pity.add(slot.slotId());
            result.add(rolled.slot());
        }
        return new Reroll(result, rerollCost(prestigeRank, lockedSlotId != null), pity);
    }

    /**
     * The unlock ranks whose free Imprint a Pokemon of {@code prestigeRank} should hold but does not, in ascending order. A prestige can happen
     * (or a Pokemon can arrive by trade) between two syncs, so the caller grants each one in turn rather than trusting that it saw every rank.
     * Each is the rank to pass to {@link #grantOnPrestige}: it rolls at the ceiling that rank had.
     */
    public List<Integer> dueGrantRanks(int prestigeRank, List<ImprintSlot> held) {
        var have = new HashSet<String>();
        for (var slot : held) have.add(slot.slotId());
        var due = new ArrayList<Integer>();
        for (int i = 0; i < slotUnlockRanks.size(); i++) {
            int unlock = slotUnlockRanks.get(i);
            if (prestigeRank >= unlock && !have.contains(ImprintSlot.slotId(i))) due.add(unlock);
        }
        return due;
    }

    /** The id prefix an Imprint travels under in the battle payload, so it never collides with an affix of the same name (`last_stand`). */
    public static final String BATTLE_PREFIX = "imprint_";

    /** The effect an Imprint adds to a battle: its prefixed id and rolled value. Empty for an Imprint this catalog does not know (a newer world). */
    public Optional<BattleFx.Effect> battleEffect(ImprintSlot slot) {
        if (!imprints.containsKey(slot.imprintId()) || slot.rolledValue() <= 0) return Optional.empty();
        return Optional.of(new BattleFx.Effect(BATTLE_PREFIX + slot.imprintId(), slot.rolledValue(), null));
    }

    /** A line for a player: the Imprint's name, tier and rolled value, then its effect with the value filled in. */
    public String describe(ImprintSlot slot) {
        var definition = imprint(slot.imprintId());
        return definition.name() + " (tier " + slot.tier() + "): " + definition.effect().replace("value", Integer.toString(slot.rolledValue()));
    }

    /** Throws {@link IllegalArgumentException} when a Pokemon's Imprints break any rule at its prestige rank. */
    public void validate(int prestigeRank, List<ImprintSlot> slots) {
        if (slots.size() > slotsUnlocked(prestigeRank))
            throw new IllegalArgumentException("More Imprints than the prestige rank unlocks");
        int ceiling = tierCeiling(prestigeRank);
        var indexes = new TreeSet<Integer>();
        var families = new HashSet<String>();
        for (var slot : slots) {
            if (!indexes.add(slot.index())) throw new IllegalArgumentException("Duplicate slot ID: " + slot.slotId());
            var definition = imprint(slot.imprintId());
            if (slot.definitionVersion() != catalogVersion)
                throw new IllegalArgumentException("Imprint content version requires an explicit migration");
            if (slot.tier() > ceiling) throw new IllegalArgumentException("Tier above the prestige rank's ceiling");
            if (!definition.band(slot.tier()).contains(slot.rolledValue()))
                throw new IllegalArgumentException("Roll outside its tier band: " + slot.slotId());
            if (slot.pityMisses() > pityThreshold) throw new IllegalArgumentException("Pity counter above the threshold");
            if (!families.add(definition.family())) throw new IllegalArgumentException("Two Imprints share a family");
        }
        int expected = 0;
        for (int index : indexes) if (index != expected++) throw new IllegalArgumentException("Slot IDs must be contiguous");
    }

    private Set<String> familiesOf(List<ImprintSlot> slots, String exceptSlotId) {
        var families = new HashSet<String>();
        for (var slot : slots) if (!slot.slotId().equals(exceptSlotId)) families.add(imprint(slot.imprintId()).family());
        return families;
    }

    private record Rolled(ImprintSlot slot, boolean pityApplied) {}

    private Rolled roll(String slotId, int ceiling, Set<String> blockedFamilies, int pityMisses, RandomGenerator random) {
        var eligible = new ArrayList<ImprintDefinition>();
        for (var definition : imprints.values()) if (!blockedFamilies.contains(definition.family())) eligible.add(definition);
        if (eligible.isEmpty())
            throw new CraftException(CraftException.Reason.NO_ELIGIBLE_IMPRINT, "No Imprint is left that fits this Pokemon");
        int total = 0;
        for (var definition : eligible) total += definition.weight();
        int pick = random.nextInt(total);
        ImprintDefinition chosen = eligible.get(eligible.size() - 1);
        for (var definition : eligible) {
            pick -= definition.weight();
            if (pick < 0) {
                chosen = definition;
                break;
            }
        }
        int topTwoFloor = Math.max(1, ceiling - 1);
        boolean pity = pityMisses >= pityThreshold;
        int lowest = pity ? topTwoFloor : 1;
        int tierTotal = 0;
        for (int tier = lowest; tier <= ceiling; tier++) tierTotal += tierWeights.get(tier - 1);
        int tierPick = random.nextInt(tierTotal);
        int tier = ceiling;
        for (int candidate = lowest; candidate <= ceiling; candidate++) {
            tierPick -= tierWeights.get(candidate - 1);
            if (tierPick < 0) {
                tier = candidate;
                break;
            }
        }
        int value = chosen.band(tier).roll(random);
        int misses = tier >= topTwoFloor ? 0 : pityMisses + 1;
        return new Rolled(new ImprintSlot(slotId, chosen.id(), tier, value, catalogVersion, misses), pity);
    }
}
