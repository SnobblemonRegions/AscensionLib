package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rarity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The Smart Box's rules (docs/SMART-BOX.md): searching and sorting a player's Pokemon, saying which are worth keeping and why, and picking the
 * spares a bulk clear may offer. Pure logic over {@link Mon} facts, so none of it needs a running server.
 */
public final class BoxRules {
    private BoxRules() {}

    /** A Pokemon trained this far is never offered as a spare. */
    public static final int TRAINED_LEVEL = 50;
    /** This many perfect IVs is worth keeping by itself. */
    public static final int GOOD_IVS = 5;
    /** This many modifiers of one theme (the first resonance step) is worth keeping by itself. */
    public static final int THEME_PIECES = 2;
    public static final int MAX_QUERY = 120;

    /**
     * What is known about one Pokemon. {@code rarity} is null without an ascension profile. {@code words} is every other thing a free word may match
     * (nickname, ability, nature, ball, modifier names), lower case. {@code reserved} says why it can never be released now ("" when it can);
     * {@code invested} what a player put into it ("" when nothing). {@code caughtAt} is 0 when unknown.
     */
    public record Mon(UUID id, String name, String species, List<String> types, int level, boolean shiny, boolean special, Rarity rarity,
                      Map<Resonance.Theme, Integer> themes, List<String> words, int perfectIvs, int ivPercent, boolean hidden, boolean unique, boolean fused,
                      boolean nicknamed, boolean holdsItem, boolean party, boolean locked, String reserved, String invested, int order, long caughtAt) {
        public Mon {
            types = List.copyOf(types);
            themes = Map.copyOf(themes);
            words = List.copyOf(words);
        }

        int bestTheme() { return themes.values().stream().mapToInt(Integer::intValue).max().orElse(0); }
    }

    // ---- searching ----------------------------------------------------------------------------------------------------------------------------

    /** A parsed search. {@code terms} is how each part was understood, for the page to show. */
    public record Query(List<String> terms, Predicate<Mon> test, Set<String> marks) {}

    private static final Set<String> TYPES = Set.of("normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison", "ground", "flying", "psychic",
            "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy");

    /**
     * Reads a search such as {@code "bulwark, rare or better, water"}. Commas and spaces both separate; every part must match. A part starting with
     * {@code -} must not. Known words are types, themes ({@code bulwark 3+}), rarities by the name players see ({@code rare+}), {@code shiny},
     * {@code special} (Legendary, Mythical and Ultra Beast species), {@code locked}, {@code hidden}, {@code unique}, {@code fused}, {@code party},
     * {@code lv50+}, {@code lv<20}, {@code lv10-20}, {@code 5iv}; anything else is looked for in the name, species, ability, nature, ball and modifiers.
     * Marks {@code keep} and {@code spare} depend on the whole collection, so they are returned rather than tested here.
     */
    public static Query parse(String text) {
        String q = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        if (q.length() > MAX_QUERY) q = q.substring(0, MAX_QUERY);
        var terms = new ArrayList<String>();
        var marks = new java.util.LinkedHashSet<String>();
        Predicate<Mon> all = m -> true;
        for (String part : q.split(",")) {
            String[] w = part.strip().split("\\s+");
            var free = new ArrayList<String>();
            for (int i = 0; i < w.length; i++) {
                String word = w[i];
                if (word.isEmpty()) continue;
                boolean not = word.length() > 1 && word.charAt(0) == '-';
                if (not) word = word.substring(1);
                boolean orBetter = word.length() > 1 && word.endsWith("+");
                String bare = orBetter ? word.substring(0, word.length() - 1) : word;
                boolean spelled = i + 2 < w.length && w[i + 1].equals("or") && Set.of("better", "higher", "more", "above").contains(w[i + 2]);
                Predicate<Mon> p = null;
                String shown = null;
                int used = 0;
                var rarity = rarity(bare);
                var theme = theme(bare);
                if (rarity != null) {
                    boolean up = orBetter || spelled;
                    if (spelled) used = 2;
                    p = m -> m.rarity() != null && (up ? m.rarity().ordinal() >= rarity.ordinal() : m.rarity() == rarity);
                    shown = rarity.displayName() + (up ? " or better" : "");
                } else if (theme != null) {
                    int want = 1;
                    if (i + 1 < w.length && w[i + 1].matches("[1-6]\\+?")) { want = w[i + 1].charAt(0) - '0'; used = 1; }
                    int need = want;
                    p = m -> m.themes().getOrDefault(theme, 0) >= need;
                    shown = theme.display() + (need > 1 ? " x" + need : "");
                } else if (TYPES.contains(bare)) {
                    p = m -> m.types().contains(bare);
                    shown = capital(bare) + " type";
                } else if (bare.matches("[0-6]ivs?")) {
                    int need = bare.charAt(0) - '0';
                    p = m -> m.perfectIvs() >= need;
                    shown = need + " perfect IVs or more";
                } else if (bare.equals("lv") || bare.equals("level") || bare.startsWith("lv")) {
                    String range = bare.startsWith("lv") && bare.length() > 2 ? word.substring(2) : i + 1 < w.length ? w[i + 1] : "";
                    int[] r = range(range);
                    if (r != null) {
                        if (bare.equals("lv") || bare.equals("level")) used = 1;
                        if (i + used + 2 < w.length && w[i + used + 1].equals("or") && Set.of("better", "higher", "more", "above").contains(w[i + used + 2])) {
                            r[1] = Integer.MAX_VALUE;
                            used += 2;
                        }
                        int lo = r[0], hi = r[1];
                        p = m -> m.level() >= lo && m.level() <= hi;
                        shown = "Level " + (hi == Integer.MAX_VALUE ? lo + " or higher" : lo == hi ? "" + lo : lo + " to " + hi);
                    }
                } else {
                    switch (bare) {
                        case "shiny" -> { p = Mon::shiny; shown = "Shiny"; }
                        case "special", "legendary", "mythical" -> { p = Mon::special; shown = "Legendary, Mythical or Ultra Beast"; }
                        case "locked", "kept" -> { p = Mon::locked; shown = "Locked"; }
                        case "hidden" -> { p = Mon::hidden; shown = "Hidden ability"; }
                        case "unique" -> { p = Mon::unique; shown = "Holds a Unique"; }
                        case "fused" -> { p = Mon::fused; shown = "Fused"; }
                        case "party" -> { p = Mon::party; shown = "In your party"; }
                        case "keep", "spare" -> { marks.add((not ? "-" : "") + bare); terms.add((not ? "Not " : "") + (bare.equals("keep") ? "Worth keeping" : "Spare")); continue; }
                        default -> { }
                    }
                }
                if (p == null) { free.add((not ? "-" : "") + word); continue; }
                i += used;
                all = all.and(not ? p.negate() : p);
                terms.add((not ? "Not " : "") + shown);
            }
            // words left over in one part are one phrase: "iron resolve" is a modifier, not two searches
            if (!free.isEmpty()) {
                String phrase = String.join(" ", free);
                boolean not = phrase.startsWith("-");
                String needle = not ? phrase.substring(1) : phrase;
                Predicate<Mon> p = m -> has(m.name(), needle) || has(m.species(), needle) || m.words().stream().anyMatch(x -> has(x, needle));
                all = all.and(not ? p.negate() : p);
                terms.add((not ? "Not " : "") + "\"" + needle + "\"");
            }
        }
        return new Query(List.copyOf(terms), all, Set.copyOf(marks));
    }

    // ---- the filter list ----------------------------------------------------------------------------------------------------------------------

    /** The filters a press may switch on, by id, and the search each one stands for. Anything else the page sends is ignored. */
    public static final Map<String, String> FILTERS = filters();
    /** A Pokemon has at most two types, so a third would always find nothing. */
    static final int MAX_TYPES = 2;

    private static Map<String, String> filters() {
        var out = new LinkedHashMap<String, String>();
        out.put("shiny", "shiny");
        out.put("rare", "rare+");
        out.put("epic", "epic+");
        out.put("iv", GOOD_IVS + "iv");
        out.put("hidden", "hidden");
        out.put("unique", "unique");
        out.put("special", "special");
        out.put("locked", "locked");
        TYPES.stream().sorted().forEach(t -> out.put(t, t));
        return java.util.Collections.unmodifiableMap(out);
    }

    /**
     * The filters after {@code id} is pressed: switched off when it was on, otherwise added, and every one of them must match. "Rare or better" and "Epic or
     * better" replace each other, and a third type replaces the older of the two. An unknown id changes nothing.
     */
    public static List<String> toggle(List<String> on, String id) {
        if (!FILTERS.containsKey(id)) return List.copyOf(on);
        var out = new ArrayList<>(on);
        if (out.remove(id)) return List.copyOf(out);
        if (id.equals("rare")) out.remove("epic");
        if (id.equals("epic")) out.remove("rare");
        if (TYPES.contains(id)) {
            var types = out.stream().filter(TYPES::contains).toList();
            if (types.size() >= MAX_TYPES) out.remove(types.get(0));
        }
        out.add(id);
        return List.copyOf(out);
    }

    /** Whether a Pokemon passes every filter that is on. */
    public static Predicate<Mon> filter(List<String> on) {
        Predicate<Mon> all = m -> true;
        for (var id : on) if (FILTERS.containsKey(id)) all = all.and(parse(FILTERS.get(id)).test());
        return all;
    }

    private static boolean has(String text, String needle) { return text.toLowerCase(Locale.ROOT).contains(needle); }

    private static Rarity rarity(String word) {
        // the names players see; "legendary" and "mythical" mean the species, as everywhere else a player meets the words
        for (var r : Rarity.values()) if (r.displayName().toLowerCase(Locale.ROOT).equals(word)) return r;
        return null;
    }

    private static Resonance.Theme theme(String word) {
        for (var t : Resonance.Theme.values()) if (t.display().toLowerCase(Locale.ROOT).equals(word)) return t;
        return null;
    }

    /** "50+", ">50", "<20", "10-20" or "50" as an inclusive range, or null. */
    private static int[] range(String s) {
        try {
            if (s.matches("\\d{1,3}\\+")) return new int[]{Integer.parseInt(s.substring(0, s.length() - 1)), Integer.MAX_VALUE};
            if (s.matches(">\\d{1,3}")) return new int[]{Integer.parseInt(s.substring(1)) + 1, Integer.MAX_VALUE};
            if (s.matches("<\\d{1,3}")) return new int[]{0, Integer.parseInt(s.substring(1)) - 1};
            if (s.matches("\\d{1,3}-\\d{1,3}")) {
                int cut = s.indexOf('-');
                return new int[]{Integer.parseInt(s.substring(0, cut)), Integer.parseInt(s.substring(cut + 1))};
            }
            if (s.matches("\\d{1,3}")) return new int[]{Integer.parseInt(s), Integer.parseInt(s)};
        } catch (NumberFormatException never) {
            // the patterns allow only digits
        }
        return null;
    }

    private static String capital(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---- sorting ------------------------------------------------------------------------------------------------------------------------------

    public enum Sort { BOX, RARITY, THEME, LEVEL, NEWEST, NAME, IVS }

    public static Sort sort(String id) {
        try {
            return Sort.valueOf(id.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return Sort.BOX;
        }
    }

    public static Comparator<Mon> order(Sort sort) {
        Comparator<Mon> box = Comparator.comparingInt(Mon::order);
        Comparator<Mon> rarity = Comparator.comparingInt((Mon m) -> m.rarity() == null ? -1 : m.rarity().ordinal()).reversed();
        return switch (sort) {
            case BOX -> box;
            case RARITY -> rarity.thenComparing(Comparator.comparingInt(Mon::bestTheme).reversed()).thenComparing(box);
            case THEME -> Comparator.comparingInt(Mon::bestTheme).reversed().thenComparing(BoxRules::topTheme).thenComparing(rarity).thenComparing(box);
            case LEVEL -> Comparator.comparingInt(Mon::level).reversed().thenComparing(box);
            case NEWEST -> Comparator.comparingLong(Mon::caughtAt).reversed().thenComparing(box);
            case NAME -> Comparator.comparing((Mon m) -> m.species().toLowerCase(Locale.ROOT)).thenComparing(box);
            case IVS -> Comparator.comparingInt(Mon::ivPercent).reversed().thenComparing(box);
        };
    }

    private static int topTheme(Mon m) {
        int best = Resonance.Theme.values().length, pieces = 0;
        for (var t : Resonance.Theme.values()) if (m.themes().getOrDefault(t, 0) > pieces) { pieces = m.themes().get(t); best = t.ordinal(); }
        return best;
    }

    // ---- worth keeping, and spares --------------------------------------------------------------------------------------------------------------

    /** Why each Pokemon is worth keeping, best reason first; a Pokemon with no reason is not in the map. */
    public static Map<UUID, List<String>> worthKeeping(List<Mon> all) {
        var best = new HashMap<String, Mon>();
        var count = new HashMap<String, Integer>();
        for (var m : all) {
            count.merge(m.species(), 1, Integer::sum);
            best.merge(m.species(), m, (a, b) -> value(b) > value(a) || (value(b) == value(a) && b.order() < a.order()) ? b : a);
        }
        var out = new LinkedHashMap<UUID, List<String>>();
        for (var m : all) {
            var why = new ArrayList<String>();
            if (m.shiny()) why.add("Shiny");
            if (m.special()) why.add("Legendary, Mythical or Ultra Beast");
            if (m.unique()) why.add("Holds a Unique");
            if (m.fused()) why.add("Fused");
            if (!m.invested().isEmpty()) why.add(m.invested());
            for (var t : Resonance.Theme.values()) {
                int n = m.themes().getOrDefault(t, 0);
                if (n >= THEME_PIECES) why.add(n + " " + t.display() + " modifiers");
            }
            if (m.perfectIvs() >= GOOD_IVS) why.add(m.perfectIvs() + " perfect IVs");
            if (best.get(m.species()) == m) why.add(count.get(m.species()) == 1 ? "Your only one" : "Best of your " + count.get(m.species()));
            if (!why.isEmpty()) out.put(m.id(), List.copyOf(why));
        }
        return out;
    }

    /** What makes one Pokemon better than another of its species: rarity first, then its theme, its IVs and its level. */
    static long value(Mon m) {
        return (m.rarity() == null ? 0 : (m.rarity().ordinal() + 1) * 100_000L) + m.bestTheme() * 10_000L + m.ivPercent() * 50L + m.level();
    }

    /**
     * Why this Pokemon must not be offered as a spare, or "" when it may. Everything {@link #worthKeeping} names is out, and so is anything locked,
     * in the party, in use, trained, nicknamed or holding an item: a bulk clear may only ever offer what nobody has touched.
     */
    public static String notSpare(Mon m, Map<UUID, List<String>> keep) {
        if (m.locked()) return "Locked";
        if (m.party()) return "In your party";
        if (!m.reserved().isEmpty()) return m.reserved();
        var why = keep.get(m.id());
        if (why != null) return why.get(0);
        if (m.level() >= TRAINED_LEVEL) return "Trained to level " + m.level();
        if (m.nicknamed()) return "Has a nickname";
        if (m.holdsItem()) return "Holds an item";
        return "";
    }

    /** Why this one Pokemon may not be released now even when chosen by hand, or "". A locked, party or in-use Pokemon never can. */
    public static String refuseRelease(Mon m) {
        if (m.locked()) return "it is locked";
        if (m.party()) return "it is in your party";
        if (!m.reserved().isEmpty()) return m.reserved();
        if (m.fused()) return "it is fused";
        if (m.holdsItem()) return "it holds an item";
        return "";
    }
}
