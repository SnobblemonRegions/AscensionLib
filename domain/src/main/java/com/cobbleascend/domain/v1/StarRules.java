package com.cobbleascend.domain.v1;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.random.RandomGenerator;

/**
 * The star catalog and its rules: which stars exist, which sockets a prestige rank opens, how stars are set, pried out and corrupted, and how
 * the stars in the sockets read as one rule. Pure logic: no wallet, no store, no Minecraft. The caller passes the prestige rank and the random
 * source, and receives the new value; committing it in one store transaction under an operation ID is the store's job.
 *
 * <p>Design: the Season Design Bible, "Stars: sockets, meteors and corruption". The weights and wording are first-pass values for the rig.
 */
public final class StarRules {
    private final int catalogVersion;
    private final Map<String, StarDefinition> stars;
    private final List<Integer> socketUnlockRanks;
    private final Map<Corruption, Integer> corruptionWeights;
    private final Map<StarSocket, Integer> craftCores;
    private final Map<String, String> craftItems;
    private final Map<String, String> riddles;

    /** A Star Core in a crafting grid, as {@link #matchRecipe} reads it; an empty cell is "" and a plain item is its id. */
    public static final String CORE_CELL = "#core";

    /** What a corruption did: the star as it is now, and the outcome. */
    public record Corrupted(Star star, Corruption outcome) {}

    /**
     * The rule the stars in the sockets make, for the battle layer. The ids are the star's own, or its written version's after a corruption;
     * {@code twistId} and {@code crownId} are null when that socket is closed, empty or holds a destroyed star.
     */
    public record ActiveRule(String whenId, String thenId, String twistId, String crownId, String sentence) {}

    public StarRules(int catalogVersion, List<StarDefinition> definitions, List<Integer> socketUnlockRanks, Map<Corruption, Integer> corruptionWeights,
                     Map<StarSocket, Integer> craftCores, Map<String, String> craftItems, Map<String, String> riddles) {
        if (catalogVersion < 1) throw new IllegalArgumentException("Invalid catalog version");
        this.catalogVersion = catalogVersion;
        var map = new LinkedHashMap<String, StarDefinition>();
        var variantIds = new HashSet<String>();
        for (var definition : definitions) {
            if (map.put(definition.id(), definition) != null) throw new IllegalArgumentException("Duplicate star: " + definition.id());
            for (var variant : definition.variants())
                if (!variantIds.add(variant.id())) throw new IllegalArgumentException("Duplicate variant id: " + variant.id());
        }
        for (var socket : StarSocket.values())
            if (definitions.stream().noneMatch(d -> d.socket() == socket)) throw new IllegalArgumentException("No star fits the " + socket.id() + " socket");
        this.stars = Collections.unmodifiableMap(map);
        this.socketUnlockRanks = List.copyOf(socketUnlockRanks);
        if (this.socketUnlockRanks.size() != StarSocket.COUNT) throw new IllegalArgumentException("One unlock rank per socket");
        for (int i = 0; i < this.socketUnlockRanks.size(); i++) {
            if (this.socketUnlockRanks.get(i) < 1 || (i > 0 && this.socketUnlockRanks.get(i) < this.socketUnlockRanks.get(i - 1)))
                throw new IllegalArgumentException("Socket unlock ranks must be positive and never decrease");
        }
        if (this.socketUnlockRanks.get(0) != 1 || this.socketUnlockRanks.get(1) != 1)
            throw new IllegalArgumentException("When and Then must both open at prestige rank 1, or the first prestige gives no rule");
        var weights = new EnumMap<Corruption, Integer>(Corruption.class);
        for (var outcome : Corruption.values()) {
            Integer weight = corruptionWeights.get(outcome);
            if (weight == null || weight < 1) throw new IllegalArgumentException("A positive weight for every corruption outcome: " + outcome);
            weights.put(outcome, weight);
        }
        this.corruptionWeights = Collections.unmodifiableMap(weights);
        for (var socket : StarSocket.values()) {
            Integer cores = craftCores.get(socket);
            if (cores == null || (cores != 4 && cores != 8))
                throw new IllegalArgumentException("A star takes 4 or 8 cores, the two shapes a crafting grid has room for: " + socket.id());
        }
        this.craftCores = Collections.unmodifiableMap(new EnumMap<>(craftCores));
        if (!craftItems.keySet().equals(map.keySet())) throw new IllegalArgumentException("Every star needs its own item for the middle of the grid");
        if (new HashSet<>(craftItems.values()).size() != craftItems.size()) throw new IllegalArgumentException("Two stars share a crafting item");
        this.craftItems = Map.copyOf(craftItems);
        if (!riddles.keySet().equals(map.keySet()) || riddles.values().stream().anyMatch(String::isBlank))
            throw new IllegalArgumentException("Every star needs a riddle for the players who have not found it");
        this.riddles = Map.copyOf(riddles);
    }

    public static StarRules defaults() { return parse(resource("star-catalog.json")); }

    public static StarRules parse(JsonObject catalog) {
        Json.keys(catalog, Set.of("schemaVersion", "catalogVersion", "rules", "stars"), Set.of("status"));
        if (Json.integer(catalog.get("schemaVersion")) != 1) throw new IllegalArgumentException("Unknown star catalog schema");
        var rules = Json.object(catalog.get("rules"));
        Json.keys(rules, Set.of("socketUnlockRanks", "corruptionWeights", "craftCost", "craftItems", "riddles"), Set.of());
        var ranks = new ArrayList<Integer>();
        for (var item : Json.array(rules.get("socketUnlockRanks"))) ranks.add(Json.integer(item));
        var weightsJson = Json.object(rules.get("corruptionWeights"));
        Json.keys(weightsJson, Set.of("warped", "inverted", "ascended", "destroyed"), Set.of());
        var weights = new EnumMap<Corruption, Integer>(Corruption.class);
        for (var outcome : Corruption.values()) weights.put(outcome, Json.integer(weightsJson.get(outcome.id())));
        var costsJson = Json.object(rules.get("craftCost"));
        Json.keys(costsJson, Set.of("when", "then", "twist", "crown"), Set.of());
        var costs = new EnumMap<StarSocket, Integer>(StarSocket.class);
        for (var socket : StarSocket.values()) costs.put(socket, Json.integer(costsJson.get(socket.id())));
        var items = new LinkedHashMap<String, String>();
        for (var entry : Json.object(rules.get("craftItems")).entrySet()) items.put(entry.getKey(), Json.string(entry.getValue()));
        var riddles = new LinkedHashMap<String, String>();
        for (var entry : Json.object(rules.get("riddles")).entrySet()) riddles.put(entry.getKey(), Json.string(entry.getValue()));
        var definitions = new ArrayList<StarDefinition>();
        for (var element : Json.array(catalog.get("stars"))) {
            var entry = Json.object(element);
            Json.keys(entry, Set.of("id", "name", "socket", "family", "phrase", "variants"), Set.of("behaviour"));
            var variants = new ArrayList<StarDefinition.StarVariant>();
            for (var v : Json.array(entry.get("variants"))) {
                var variant = Json.object(v);
                // "behaviour" is what the star does in battle: tools/build_stars.py checks it and builds the battle module from it.
                Json.keys(variant, Set.of("id", "kind", "phrase"), Set.of("behaviour"));
                variants.add(new StarDefinition.StarVariant(Json.string(variant.get("id")), kind(Json.string(variant.get("kind"))),
                        Json.string(variant.get("phrase"))));
            }
            definitions.add(new StarDefinition(Json.string(entry.get("id")), Json.string(entry.get("name")),
                    StarSocket.parse(Json.string(entry.get("socket"))), Json.string(entry.get("family")), Json.string(entry.get("phrase")), variants));
        }
        return new StarRules(Json.integer(catalog.get("catalogVersion")), definitions, ranks, weights, costs, items, riddles);
    }

    private static Corruption kind(String id) {
        for (var kind : Corruption.values()) if (kind.id().equals(id)) return kind;
        throw new IllegalArgumentException("Unknown corruption kind: " + id);
    }

    private static JsonObject resource(String name) {
        var stream = StarRules.class.getResourceAsStream("/cobbleascend/" + name);
        if (stream == null) throw new IllegalStateException("Missing rules resource: " + name);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read rules resource", exception);
        }
    }

    public int catalogVersion() { return catalogVersion; }
    public Collection<StarDefinition> stars() { return stars.values(); }
    public List<Integer> socketUnlockRanks() { return socketUnlockRanks; }

    public StarDefinition star(String id) {
        var result = stars.get(id);
        if (result == null) throw new CraftException(CraftException.Reason.UNKNOWN_STAR, "Unknown star: " + id);
        return result;
    }

    public Map<StarSocket, Integer> craftCoresBySocket() { return craftCores; }
    public Map<String, String> craftItems() { return craftItems; }
    public Map<String, String> riddles() { return riddles; }

    /** How many Star Cores this star takes. */
    public int craftCores(String starId) { return craftCores.get(star(starId).socket()); }

    /** The item that goes in the middle of the grid for this star. */
    public String craftItem(String starId) {
        star(starId);
        return craftItems.get(starId);
    }

    /** The line that points at this star's item without naming it: all a player is told before they find it. */
    public String riddle(String starId) {
        star(starId);
        return riddles.get(starId);
    }

    /** Which of the nine grid cells (row by row, the middle is 4) hold cores: a plus for 4, the whole ring for 8. */
    public static List<Integer> coreCells(int cores) { return cores == 4 ? List.of(1, 3, 5, 7) : List.of(0, 1, 2, 3, 5, 6, 7, 8); }

    /** The star a 3x3 crafting grid makes: its item in the middle, cores in exactly its shape and nothing anywhere else. */
    public Optional<String> matchRecipe(List<String> grid) {
        if (grid.size() != 9) return Optional.empty();
        for (var entry : craftItems.entrySet()) {
            if (!entry.getValue().equals(grid.get(4))) continue;
            var cells = coreCells(craftCores(entry.getKey()));
            for (int i = 0; i < 9; i++) {
                if (i == 4) continue;
                if (!grid.get(i).equals(cells.contains(i) ? CORE_CELL : "")) return Optional.empty();
            }
            return Optional.of(entry.getKey());
        }
        return Optional.empty();
    }

    // ---- sockets -------------------------------------------------------------------------------------------------

    public boolean socketOpen(int prestigeRank, StarSocket socket) { return prestigeRank >= socketUnlockRanks.get(socket.ordinal()); }

    /** The sockets a Pokemon of this prestige rank has open, in socket order. Empty before its first prestige. */
    public List<StarSocket> openSockets(int prestigeRank) {
        var open = new ArrayList<StarSocket>();
        for (var socket : StarSocket.values()) if (socketOpen(prestigeRank, socket)) open.add(socket);
        return open;
    }

    /** The prestige rank at which a socket opens: what a page says about a socket that is still closed. */
    public int rankForSocket(StarSocket socket) { return socketUnlockRanks.get(socket.ordinal()); }

    // ---- setting, prying, corrupting -----------------------------------------------------------------------------

    /**
     * Sets a star into the socket its kind fits. A husk (a destroyed star) is replaced; a working star is not, so a star is never lost by
     * a stray click: pry it out first.
     */
    public StarLayout place(int prestigeRank, StarLayout layout, Star star) {
        if (star.isDestroyed()) throw new CraftException(CraftException.Reason.STAR_DESTROYED, "A destroyed star cannot be set");
        var socket = star(star.definitionId()).socket();
        if (!socketOpen(prestigeRank, socket))
            throw new CraftException(CraftException.Reason.STAR_SOCKET_CLOSED, "The " + socket.id() + " socket opens at prestige rank " + rankForSocket(socket));
        var held = layout.get(socket);
        if (held != null && !held.isDestroyed())
            throw new CraftException(CraftException.Reason.STAR_SOCKET_FILLED, "The " + socket.id() + " socket already holds a star");
        validateStar(star);
        return layout.with(socket, star);
    }

    /** Pries the star out of a socket. It is destroyed, so the caller gets no star back: this only empties the socket. */
    public StarLayout pry(StarLayout layout, StarSocket socket) {
        if (layout.get(socket) == null) throw new CraftException(CraftException.Reason.STAR_SOCKET_EMPTY, "The " + socket.id() + " socket is empty");
        return layout.without(socket);
    }

    /**
     * Corrupts a star with one Voidglass. A star can be corrupted once. The outcome is drawn from the catalog weights; a changed star
     * becomes one of its hand-written versions of that kind, chosen evenly, and a destroyed star keeps no power at all.
     */
    public Corrupted corrupt(Star star, RandomGenerator random) {
        if (star.isDestroyed()) throw new CraftException(CraftException.Reason.STAR_DESTROYED, "A destroyed star cannot be corrupted");
        if (star.isCorrupted()) throw new CraftException(CraftException.Reason.STAR_ALREADY_CORRUPTED, "This star has already been corrupted");
        validateStar(star);
        var definition = star(star.definitionId());
        int total = 0;
        for (int weight : corruptionWeights.values()) total += weight;
        int pick = random.nextInt(total);
        var outcome = Corruption.DESTROYED;
        for (var candidate : Corruption.values()) {
            pick -= corruptionWeights.get(candidate);
            if (pick < 0) {
                outcome = candidate;
                break;
            }
        }
        if (outcome == Corruption.DESTROYED) return new Corrupted(new Star(definition.id(), Corruption.DESTROYED, null), outcome);
        var options = definition.variantsOf(outcome);
        var variant = options.get(random.nextInt(options.size()));
        return new Corrupted(new Star(definition.id(), outcome, variant.id()), outcome);
    }

    /** The chance of each outcome in percent, for the page that shows the odds before a player confirms. Sums to 100 only if the weights do. */
    public Map<Corruption, Double> corruptionOdds() {
        double total = 0;
        for (int weight : corruptionWeights.values()) total += weight;
        var odds = new EnumMap<Corruption, Double>(Corruption.class);
        for (var entry : corruptionWeights.entrySet()) odds.put(entry.getKey(), entry.getValue() * 100.0 / total);
        return odds;
    }

    // ---- reading the sockets as a rule ---------------------------------------------------------------------------

    /** The words a star adds to a rule right now: its own, its corrupted version's, or nothing for a husk. */
    public String phrase(Star star) {
        var definition = star(star.definitionId());
        if (star.isDestroyed()) return "";
        return star.isCorrupted() ? definition.variant(star.variantId()).phrase() : definition.phrase();
    }

    /** The id a battle reads for a star: its own when plain, its written version's when corrupted, null for a husk. */
    public String battleId(Star star) {
        if (star.isDestroyed()) return null;
        star(star.definitionId());
        return star.isCorrupted() ? star.variantId() : star.definitionId();
    }

    /**
     * The rule the sockets make, or empty when it is incomplete. A rule needs working stars in both When and Then; Twist and Crown only
     * add to it. A closed socket counts as empty, so a Pokemon that traded down in rank cannot keep using a socket it has not earned.
     */
    public Optional<ActiveRule> activeRule(int prestigeRank, StarLayout layout) {
        var when = working(prestigeRank, layout, StarSocket.WHEN);
        var then = working(prestigeRank, layout, StarSocket.THEN);
        if (when == null || then == null) return Optional.empty();
        var twist = working(prestigeRank, layout, StarSocket.TWIST);
        var crown = working(prestigeRank, layout, StarSocket.CROWN);
        var sentence = new StringBuilder("When ").append(phrase(when)).append(", ").append(phrase(then));
        if (twist != null) sentence.append(", ").append(phrase(twist));
        if (crown != null) sentence.append(", ").append(phrase(crown));
        sentence.append('.');
        return Optional.of(new ActiveRule(battleId(when), battleId(then), twist == null ? null : battleId(twist),
                crown == null ? null : battleId(crown), sentence.toString()));
    }

    /** The id prefix a star travels under in the battle payload, so it never collides with an affix or an Imprint of the same name. */
    public static final String BATTLE_PREFIX = "star_";

    /**
     * The effects a rule adds to a battle: one per working star, as {@code star_<id>} (the star's written version's id after a corruption), each
     * with the plain "on" flag 1. Empty when the sockets make no rule, so a half-built constellation does nothing in battle.
     */
    public List<BattleFx.Effect> battleEffects(int prestigeRank, StarLayout layout) {
        var rule = activeRule(prestigeRank, layout);
        if (rule.isEmpty()) return List.of();
        var effects = new ArrayList<BattleFx.Effect>();
        for (var id : new String[] {rule.get().whenId(), rule.get().thenId(), rule.get().twistId(), rule.get().crownId()})
            if (id != null) effects.add(new BattleFx.Effect(BATTLE_PREFIX + id, 1, null));
        return List.copyOf(effects);
    }

    private Star working(int prestigeRank, StarLayout layout, StarSocket socket) {
        var star = layout.get(socket);
        return star == null || star.isDestroyed() || !socketOpen(prestigeRank, socket) ? null : star;
    }

    /** Throws {@link IllegalArgumentException} when a Pokemon's stars break any rule at its prestige rank. */
    public void validate(int prestigeRank, StarLayout layout) {
        for (var entry : layout.stars().entrySet()) {
            var star = entry.getValue();
            validateStar(star);
            if (star(star.definitionId()).socket() != entry.getKey())
                throw new IllegalArgumentException("A " + star.definitionId() + " star is in the wrong socket: " + entry.getKey().id());
            if (!socketOpen(prestigeRank, entry.getKey()))
                throw new IllegalArgumentException("A star in the " + entry.getKey().id() + " socket, which this prestige rank has not opened");
        }
    }

    private void validateStar(Star star) {
        var definition = star(star.definitionId());
        if (star.isCorrupted() && !star.isDestroyed()) {
            var variant = definition.variant(star.variantId());
            if (variant.kind() != star.corruption())
                throw new IllegalArgumentException("Star " + star.definitionId() + " is " + star.corruption() + " but its version is " + variant.kind());
        }
    }
}
