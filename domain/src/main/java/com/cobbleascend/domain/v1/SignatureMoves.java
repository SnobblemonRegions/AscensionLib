package com.cobbleascend.domain.v1;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Signature Moves (docs/SIGNATURE-MOVES.md): what a player may build, what it costs, and the simulator's version of it. Every move has {@value #BUDGET} points.
 * Power, priority and extras cost; low accuracy and flaws give back, up to a cap. The prices are set so an official all-round move (Flamethrower: 90 power,
 * sure hit, 10% burn, 15 PP) costs exactly the budget: a signature is a sidegrade with a shape of its own, never simply better.
 *
 * <p>Pure logic. The simulator text is built only from these validated enums and numbers, never from anything a player typed.
 */
public final class SignatureMoves {
    private SignatureMoves() {}

    public static final int BUDGET = 100, MAX_REFUND = 35, MAX_REFUND_WITH_RECHARGE = 50, MAX_REFUND_WITH_PRIORITY = 15, MAX_EXTRAS = 2, MAX_FLAWS = 2;
    public static final int MIN_POWER = 20, MAX_POWER = 150, POWER_STEP = 5, SURE_HIT_POWER = 120, MAX_PRIORITY_POWER = 60;
    public static final List<Integer> ACCURACY = List.of(100, 90, 80, 70), PP = List.of(5, 10, 15);
    /** Only a Pokemon that has mastered everything can make a move (owner, 2026-12-26): what it makes can be shared with every player as a TM. */
    public static final int MIN_LEVEL = 100;

    public enum Kind { PHYSICAL, SPECIAL, STATUS }

    private enum Use { DAMAGE, SELF, FOE }

    /** What a move does besides damage. A status move is made of these alone, all aimed the same way. */
    public enum Extra {
        BURN_10("10% burn", 6, Use.DAMAGE, "brn", 10), POISON_10("10% poison", 5, Use.DAMAGE, "psn", 10), PARALYZE_10("10% paralysis", 7, Use.DAMAGE, "par", 10),
        FREEZE_10("10% freeze", 9, Use.DAMAGE, "frz", 10), FLINCH_20("20% flinch", 10, Use.DAMAGE, "", 20), CRIT("Strikes critically more often", 10, Use.DAMAGE, "", 0),
        DRAIN("Heals you by half the damage", 25, Use.DAMAGE, "", 0), LOWER_DEF("20% to lower Defense", 8, Use.DAMAGE, "def", 20),
        LOWER_SPD("20% to lower Sp. Def", 8, Use.DAMAGE, "spd", 20), LOWER_SPE("Lowers Speed", 25, Use.DAMAGE, "spe", 100),
        HEAL("Heals you by half", 70, Use.SELF, "", 0), RAISE_ATK("Raises your Attack", 35, Use.SELF, "atk", 1), RAISE_DEF("Raises your Defense", 35, Use.SELF, "def", 1),
        RAISE_SPA("Raises your Sp. Atk", 35, Use.SELF, "spa", 1), RAISE_SPD("Raises your Sp. Def", 35, Use.SELF, "spd", 1), RAISE_SPE("Raises your Speed", 45, Use.SELF, "spe", 1),
        BURN("Burns the target", 75, Use.FOE, "brn", 0), PARALYZE("Paralyzes the target", 80, Use.FOE, "par", 0), TOXIC("Badly poisons the target", 80, Use.FOE, "tox", 0),
        DROP_ATK("Sharply lowers Attack", 45, Use.FOE, "atk", -2), DROP_SPA("Sharply lowers Sp. Atk", 45, Use.FOE, "spa", -2), DROP_SPE("Sharply lowers Speed", 50, Use.FOE, "spe", -2);

        public final String label;
        public final int cost;
        private final Use use;
        private final String stat;
        private final int n;

        Extra(String label, int cost, Use use, String stat, int n) { this.label = label; this.cost = cost; this.use = use; this.stat = stat; this.n = n; }

        /** Whether this is a choice for that kind of move. */
        public boolean fits(Kind kind) { return (kind == Kind.STATUS) != (use == Use.DAMAGE); }

        /** Whether both can be on one move: aimed the same way, not two lasting conditions, and not two raised stats (a Dragon Dance for everyone). */
        public boolean goesWith(Extra other) { return use == other.use && !(major() && other.major()) && !(raises() && other.raises()); }

        private boolean raises() { return use == Use.SELF && this != HEAL; }

        private boolean major() { return this == BURN || this == PARALYZE || this == TOXIC; }
    }

    /** What a move does to its user; gives points back. Damaging moves only. */
    public enum Flaw {
        RECOIL("A third of the damage hits you too", 20), TIRES("Sharply lowers the stat it attacks with", 25), GUARD_DOWN("Lowers your Defense and Sp. Def", 15),
        SLOWS("Lowers your Speed", 10), RECHARGE("You must rest the next turn", 45);

        public final String label;
        public final int refund;

        Flaw(String label, int refund) { this.label = label; this.refund = refund; }
    }

    /** One design. {@code type} is an elemental type id. */
    public record Spec(String type, Kind kind, int power, int accuracy, int pp, int priority, List<Extra> extras, List<Flaw> flaws) {
        public Spec {
            extras = extras == null ? List.of() : List.copyOf(extras);
            flaws = flaws == null ? List.of() : List.copyOf(flaws);
        }

        public String encode() { return new Gson().toJson(this); }

        /** Null when the text is not a design. */
        public static Spec decode(String text) {
            try {
                var s = new Gson().fromJson(text, Spec.class);
                return s == null || s.type == null || s.kind == null ? null : s;
            } catch (RuntimeException bad) {
                return null;
            }
        }
    }

    public static Spec start(String type, Kind kind) {
        return kind == Kind.STATUS ? new Spec(type, kind, 0, 100, 10, 0, List.of(Extra.RAISE_ATK), List.of()) : new Spec(type, kind, 80, 100, 10, 0, List.of(), List.of());
    }

    /** What the design costs before anything is given back. */
    public static int cost(Spec s) {
        int c = s.kind() == Kind.STATUS ? 0 : s.power();
        c += s.pp() >= 15 ? 4 : s.pp() >= 10 ? 2 : 0;
        c += s.priority() * 40;
        for (var e : s.extras()) c += e.cost;
        return c;
    }

    /** What low accuracy and flaws give back, capped. */
    public static int refund(Spec s) {
        // a move that only touches its user cannot miss, so accuracy gives nothing there
        int r = targetsSelf(s) ? 0 : switch (s.accuracy()) { case 90 -> 10; case 80 -> 18; case 70 -> 26; default -> 0; };
        for (var f : s.flaws()) r += f.refund;
        return Math.min(r, s.priority() > 0 ? MAX_REFUND_WITH_PRIORITY : s.flaws().contains(Flaw.RECHARGE) ? MAX_REFUND_WITH_RECHARGE : MAX_REFUND);
    }

    public static int total(Spec s) { return cost(s) - refund(s); }

    public static boolean targetsSelf(Spec s) { return s.kind() == Kind.STATUS && !s.extras().isEmpty() && s.extras().stream().allMatch(e -> e.use == Use.SELF); }

    /** The most power this attack could have as it is now, every rule kept; {@value #MIN_POWER} when nothing fits. */
    public static int strongest(Spec s, Set<String> types) {
        for (int p = MAX_POWER; p > MIN_POWER; p -= POWER_STEP)
            if (problem(new Spec(s.type(), s.kind(), p, s.accuracy(), s.pp(), s.priority(), s.extras(), s.flaws()), types).isEmpty()) return p;
        return MIN_POWER;
    }

    /** What is wrong with a design, for the player to read, or "". {@code types} are the Pokemon's own. */
    public static String problem(Spec s, Set<String> types) {
        if (!types.contains(s.type())) return "It must be one of your Pokemon's own types.";
        if (!ACCURACY.contains(s.accuracy()) || !PP.contains(s.pp()) || s.priority() < 0 || s.priority() > 1) return "That accuracy, PP or priority is not possible.";
        if (s.extras().size() > MAX_EXTRAS || EnumSet.copyOf(orAny(s.extras())).size() < s.extras().size()) return "At most " + MAX_EXTRAS + " different effects.";
        if (s.flaws().size() > MAX_FLAWS || s.flaws().stream().distinct().count() < s.flaws().size()) return "At most " + MAX_FLAWS + " different weaknesses.";
        for (var e : s.extras()) if (!e.fits(s.kind())) return "\"" + e.label + "\" is not for this kind of move.";
        if (s.kind() == Kind.STATUS) {
            if (s.power() != 0) return "A status move has no power.";
            if (s.extras().isEmpty()) return "A status move needs an effect.";
            if (!s.flaws().isEmpty()) return "Status moves cannot have weaknesses.";
            if (s.priority() > 0) return "Only attacks can strike first.";
            if (s.extras().stream().map(e -> e.use).distinct().count() > 1) return "Its effects must all be for you, or all for the target.";
            if (s.extras().stream().filter(Extra::major).count() > 1) return "Only one lasting condition.";
            if (s.extras().stream().filter(Extra::raises).count() > 1) return "A move can raise only one stat.";
        } else {
            if (s.power() < MIN_POWER || s.power() > MAX_POWER || s.power() % POWER_STEP != 0) return "Power goes from " + MIN_POWER + " to " + MAX_POWER + ".";
            if (s.power() > SURE_HIT_POWER && s.accuracy() == 100) return "Above " + SURE_HIT_POWER + " power it must be able to miss: 90 accuracy or less.";
            if (s.priority() > 0 && s.power() > MAX_PRIORITY_POWER) return "A move that strikes first can have at most " + MAX_PRIORITY_POWER + " power.";
            if (s.priority() > 0 && s.extras().contains(Extra.FLINCH_20)) return "A move that strikes first cannot make the target flinch.";
        }
        int over = total(s) - BUDGET;
        return over > 0 ? "It is " + over + " point" + (over == 1 ? "" : "s") + " over budget." : "";
    }

    private static List<Extra> orAny(List<Extra> list) { return list.isEmpty() ? List.of(Extra.BURN) : list; }

    /** The move as the simulator reads it: a JavaScript object. {@code name} must come from {@link SignatureNames}. */
    public static String simulator(Spec s, String name, int num) {
        if (!SignatureNames.valid(name)) throw new IllegalArgumentException("Not a signature name");
        if (!s.type().matches("[a-z]{3,10}")) throw new IllegalArgumentException("Not a type");
        boolean self = targetsSelf(s), attack = s.kind() != Kind.STATUS;
        var o = new LinkedHashMap<String, String>();
        o.put("num", "" + num);
        o.put("name", quote(name));
        o.put("type", quote(title(s.type())));
        o.put("category", quote(title(s.kind().name().toLowerCase(Locale.ROOT))));
        o.put("basePower", "" + s.power());
        o.put("accuracy", self ? "true" : "" + s.accuracy());
        o.put("pp", "" + s.pp());
        o.put("priority", "" + s.priority());
        o.put("target", quote(self ? "self" : "normal"));
        // one Pokemon's own move: nothing may copy, call or repeat it
        o.put("noSketch", "true");
        var flags = new ArrayList<String>(List.of("failcopycat:1", "failinstruct:1", "failmimic:1", "noassist:1", "nosleeptalk:1"));
        if (!self) flags.add("protect:1");
        if (self) flags.add("snatch:1");
        if (!self && !attack) flags.add("reflectable:1");
        if (s.kind() == Kind.PHYSICAL) flags.add("contact:1");
        if (s.extras().contains(Extra.DRAIN) || s.extras().contains(Extra.HEAL)) flags.add("heal:1");
        if (s.flaws().contains(Flaw.RECHARGE)) flags.add("recharge:1");
        o.put("flags", "{" + String.join(",", flags) + "}");
        var secondary = new ArrayList<String>();
        var boosts = new ArrayList<String>();
        for (var e : s.extras()) switch (e) {
            case BURN_10, POISON_10, PARALYZE_10, FREEZE_10 -> secondary.add("{chance:" + e.n + ",status:" + quote(e.stat) + "}");
            case FLINCH_20 -> secondary.add("{chance:20,volatileStatus:'flinch'}");
            case LOWER_DEF, LOWER_SPD, LOWER_SPE -> secondary.add("{chance:" + e.n + ",boosts:{" + e.stat + ":-1}}");
            case CRIT -> o.put("critRatio", "2");
            case DRAIN -> o.put("drain", "[1,2]");
            case HEAL -> o.put("heal", "[1,2]");
            case BURN, PARALYZE, TOXIC -> o.put("status", quote(e.stat));
            default -> boosts.add(e.stat + ":" + e.n);
        }
        if (!boosts.isEmpty()) o.put("boosts", "{" + String.join(",", boosts) + "}");
        if (attack) o.put("secondaries", secondary.isEmpty() ? "null" : "[" + String.join(",", secondary) + "]");
        var drops = new ArrayList<String>();
        var own = new ArrayList<String>();
        for (var f : s.flaws()) switch (f) {
            case RECOIL -> o.put("recoil", "[33,100]");
            case TIRES -> drops.add((s.kind() == Kind.PHYSICAL ? "atk" : "spa") + ":-2");
            case GUARD_DOWN -> { drops.add("def:-1"); drops.add("spd:-1"); }
            case SLOWS -> drops.add("spe:-1");
            case RECHARGE -> own.add("volatileStatus:'mustrecharge'");
        }
        if (!drops.isEmpty()) own.add("boosts:{" + String.join(",", drops) + "}");
        if (!own.isEmpty()) o.put("self", "{" + String.join(",", own) + "}");
        var out = new StringBuilder("{");
        for (Map.Entry<String, String> en : o.entrySet()) out.append(out.length() > 1 ? "," : "").append(en.getKey()).append(':').append(en.getValue());
        return out.append('}').toString();
    }

    /** The chances shown beside the move, as Cobblemon's move template lists them. */
    public static Double[] chances(Spec s) {
        return s.kind() == Kind.STATUS ? new Double[0] : s.extras().stream().filter(e -> e.n > 0).map(e -> (double) e.n).toArray(Double[]::new);
    }

    private static String quote(String s) {
        if (!s.matches("[A-Za-z ]{0,40}")) throw new IllegalArgumentException("Unsafe text");
        return "'" + s + "'";
    }

    private static String title(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
