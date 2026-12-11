package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The type chart (generation 6 onward, the one Cobblemon battles use): how much a move of one type does to a Pokemon of one or two types.
 * The Boss Dossier reads it to list a raid boss's weaknesses and resistances. Type ids are {@link Rules#TYPES}, lower case; an unknown id
 * counts as neutral, so a type a datapack adds never breaks a page.
 */
public final class TypeChart {
    private TypeChart() {}

    /** One attacking type against the defender, with its multiplier: 0, 0.25, 0.5, 2 or 4 (a neutral 1 is never listed). */
    public record Matchup(String type, double multiplier) {
        /** "4x", "2x", "1/2", "1/4" or "0", as a player reads it. */
        public String label() {
            if (multiplier == 0) return "0";
            if (multiplier >= 1) return ((int) multiplier) + "x";
            return "1/" + Math.round(1 / multiplier);
        }
    }

    private enum Effect { DOUBLE, HALF, NONE }

    /** attacker -> (defender -> effect); every pair not listed is neutral. */
    private static final Map<String, Map<String, Effect>> CHART = new HashMap<>();

    private static void row(String attacker, String doubled, String halved, String none) {
        var effects = new HashMap<String, Effect>();
        for (var t : split(doubled)) effects.put(t, Effect.DOUBLE);
        for (var t : split(halved)) effects.put(t, Effect.HALF);
        for (var t : split(none)) effects.put(t, Effect.NONE);
        CHART.put(attacker, effects);
    }

    private static List<String> split(String types) { return types.isBlank() ? List.of() : List.of(types.split(" ")); }

    static {
        row("normal", "", "rock steel", "ghost");
        row("fire", "grass ice bug steel", "fire water rock dragon", "");
        row("water", "fire ground rock", "water grass dragon", "");
        row("electric", "water flying", "electric grass dragon", "ground");
        row("grass", "water ground rock", "fire grass poison flying bug dragon steel", "");
        row("ice", "grass ground flying dragon", "fire water ice steel", "");
        row("fighting", "normal ice rock dark steel", "poison flying psychic bug fairy", "ghost");
        row("poison", "grass fairy", "poison ground rock ghost", "steel");
        row("ground", "fire electric poison rock steel", "grass bug", "flying");
        row("flying", "grass fighting bug", "electric rock steel", "");
        row("psychic", "fighting poison", "psychic steel", "dark");
        row("bug", "grass psychic dark", "fire fighting poison flying ghost steel fairy", "");
        row("rock", "fire ice flying bug", "fighting ground steel", "");
        row("ghost", "psychic ghost", "dark", "normal");
        row("dragon", "dragon", "steel", "fairy");
        row("dark", "psychic ghost", "fighting dark fairy", "");
        row("steel", "ice rock fairy", "fire water electric steel", "");
        row("fairy", "fighting dragon dark", "fire poison steel", "");
    }

    /** The multiplier of an attacking type against a defender of these types (one or two; blanks and unknown ids are neutral). */
    public static double multiplier(String attacker, Collection<String> defender) {
        var row = CHART.get(norm(attacker));
        if (row == null) return 1;
        double total = 1;
        for (var type : defender) {
            var effect = row.get(norm(type));
            if (effect == null) continue;
            total *= switch (effect) {
                case DOUBLE -> 2;
                case HALF -> 0.5;
                case NONE -> 0;
            };
        }
        return total;
    }

    /**
     * Every attacking type that is not neutral against the defender: weaknesses first (4x before 2x), then resistances (1/2 before 1/4),
     * then immunities, each group in {@link Rules#TYPES} order.
     */
    public static List<Matchup> matchups(Collection<String> defender) {
        var out = new ArrayList<Matchup>();
        for (var attacker : Rules.TYPES) {
            double m = multiplier(attacker, defender);
            if (m != 1) out.add(new Matchup(attacker, m));
        }
        out.sort(Comparator.comparingInt((Matchup m) -> rank(m.multiplier())).thenComparingInt(m -> Rules.TYPES.indexOf(m.type())));
        return List.copyOf(out);
    }

    /** Sort order: 4x, 2x, 1/2, 1/4, 0. */
    private static int rank(double m) {
        if (m >= 4) return 0;
        if (m >= 2) return 1;
        if (m >= 0.5) return 2;
        if (m > 0) return 3;
        return 4;
    }

    private static String norm(String type) { return type == null ? "" : type.trim().toLowerCase(Locale.ROOT); }

    /** For tests: every type has a row and every row names only known types. */
    static Map<String, Integer> rowSizes() {
        var sizes = new java.util.TreeMap<String, Integer>();
        CHART.forEach((k, v) -> sizes.put(k, v.size()));
        return sizes;
    }
}
