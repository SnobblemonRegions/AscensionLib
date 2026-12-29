package gym;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.*;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.pokemon.stats.*;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.battles.interpreter.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.battles.ai.strongBattleAI.AIUtility;
import com.cobblemon.mod.common.api.battles.interpreter.BattleContext;
import java.util.*;
/** Damage as a share of the target's full health. Own numbers are exact; the other side's are the species' averages, as a person would guess them. */
final class Calc {
  /** Set while a player who has seen the other team's sheet is choosing. */
  static boolean open = false; static double fear = 1;
  static final AIUtility U = AIUtility.INSTANCE;
  static int stage(BattlePokemon p, Stat s) { return Math.max(-6, Math.min(6, count(p, BattleContext.Type.BOOST, s) - count(p, BattleContext.Type.UNBOOST, s))); }
  static int count(BattlePokemon p, BattleContext.Type t, Stat s) { var c = p.getContextManager().get(t); int n = 0; if (c != null) for (var x : c) if (s.equals(Stats.Companion.getStat(x.getId()))) n++; return n; }
  static double boost(BattlePokemon p, Stat s) { int b = stage(p, s); return b >= 0 ? (2 + b) / 2.0 : 2 / (2.0 - b); }
  static double stat(BattlePokemon p, Stat s, boolean exact) {
    if (exact || open) return p.getEffectedPokemon().getStat(s) * boost(p, s);
    int base = p.getEffectedPokemon().getForm().getBaseStats().getOrDefault(s, 50);
    return ((2 * base + 31 + 25) * .5 + 5) * boost(p, s);
  }
  static double hpOf(BattlePokemon p, boolean exact) { return exact || open ? p.getMaxHealth() : (2 * p.getEffectedPokemon().getForm().getBaseStats().getOrDefault(Stats.HP, 50) + 31 + 25) * .5 + 60; }
  static double hp(BattlePokemon p) { return Math.max(0, p.getHealth() / (double) p.getMaxHealth()); }
  static String status(BattlePokemon p) { var c = p.getEffectedPokemon().getStatus(); return c == null ? "" : c.getStatus().getShowdownName(); }
  static double eff(ElementalType t, BattlePokemon d) { double m = 1; for (var x : d.getEffectedPokemon().getTypes()) m *= U.getDamageMultiplier(t, x); return m; }
  static boolean absorbs(BattlePokemon d, ElementalType t) { return t.equals(U.getTypeImmuneAbilities().get(d.getEffectedPokemon().getAbility().getName())); }
  static String ctx(PokemonBattle b, BattleContext.Type t) { var c = b.getContextManager().get(t); return c == null || c.isEmpty() ? "" : c.iterator().next().getId(); }
  static String item(BattlePokemon p) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(p.getEffectedPokemon().heldItem().getItem()).getPath(); }
  static boolean stab(BattlePokemon a, ElementalType t) { for (var x : a.getEffectedPokemon().getTypes()) if (x.equals(t)) return true; return false; }
  static double accuracy(MoveTemplate m) { return m.getAccuracy() <= 0 ? 1 : Math.min(1, m.getAccuracy() / 100.0); }
  static final Set<String> CHARGE = Set.of("solarbeam", "meteorbeam", "skyattack", "fly", "dig", "bounce", "dive", "phantomforce", "geomancy");
  /** Average roll, before accuracy. */
  static double damage(PokemonBattle b, BattlePokemon a, BattlePokemon d, MoveTemplate m, boolean mine) {
    var t = m.getElementalType();
    if (m.getName().equals("seismictoss") || m.getName().equals("nightshade")) return eff(t, d) == 0 ? 0 : 50 / hpOf(d, !mine);
    if (m.getPower() <= 1 || m.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) return 0;
    double e = m.getName().equals("freezedry") && java.util.stream.StreamSupport.stream(d.getEffectedPokemon().getTypes().spliterator(), false).anyMatch(x -> x.getName().equals("water")) ? eff(t, d) * 4 : eff(t, d);
    if (e == 0 || absorbs(d, t)) return 0;
    boolean ph = m.getDamageCategory() == DamageCategories.INSTANCE.getPHYSICAL();
    double A = m.getName().equals("bodypress") ? stat(a, Stats.DEFENCE, mine) : m.getName().equals("foulplay") ? stat(d, Stats.ATTACK, !mine) : stat(a, ph ? Stats.ATTACK : Stats.SPECIAL_ATTACK, mine);
    double D = stat(d, ph || m.getName().equals("psyshock") ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE, !mine);
    double pow = m.getPower(); if (m.getName().equals("knockoff")) pow *= 1.3; if (m.getName().equals("facade") && !status(a).isEmpty()) pow *= 2;
    var hits = U.getMultiHitMoves().get(m.getName()); if (hits != null) pow *= hits.getFirst().equals(hits.getSecond()) ? hits.getFirst() : 3;
    double x = 22 * pow * A / D / 50 + 2;
    if (stab(a, t)) x *= 1.5; x *= e;
    if (ph && status(a).equals("brn") && !m.getName().equals("facade")) x *= .5;
    String w = ctx(b, BattleContext.Type.WEATHER);
    if (w.startsWith("sun")) x *= t.getName().equals("fire") ? 1.5 : t.getName().equals("water") ? .5 : 1; if (w.startsWith("rain")) x *= t.getName().equals("water") ? 1.5 : t.getName().equals("fire") ? .5 : 1;
    if (mine || open) { String i = item(a); if (i.equals("life_orb")) x *= 1.3; else if (i.equals("choice_band") && ph || i.equals("choice_specs") && !ph) x *= 1.5; }
    return x * .925 / hpOf(d, !mine);
  }
  /** What the other one can be expected to hit with: its own types at a normal strength. */
  static double threat(PokemonBattle b, BattlePokemon foe, BattlePokemon me) {
    if (open) { double most = .04; for (var m : foe.getMoveSet()) { var t = m.getTemplate(); if (m.getCurrentPp() > 0) most = Math.max(most, damage(b, foe, me, t, false) * accuracy(t) * (CHARGE.contains(t.getName()) ? .5 : 1)); } return most; }
    double best = .06; boolean ph = stat(foe, Stats.ATTACK, false) >= stat(foe, Stats.SPECIAL_ATTACK, false);
    double r = stat(foe, ph ? Stats.ATTACK : Stats.SPECIAL_ATTACK, false) / stat(me, ph ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE, true) * (ph && status(foe).equals("brn") ? .5 : 1);
    for (var t : foe.getEffectedPokemon().getTypes()) if (!absorbs(me, t)) best = Math.max(best, (22 * 85 * r / 50 + 2) * 1.5 * eff(t, me) * .925 / me.getMaxHealth());
    return fear * Math.max(best, (22 * 70 * r / 50 + 2) * .925 / me.getMaxHealth());
  }
  /** The hit a Pokemon takes while coming in: the move meant for the one it replaces. */
  static double entry(PokemonBattle b, BattlePokemon foe, BattlePokemon out, BattlePokemon in) {
    if (!open) return threat(b, foe, in) * .85;
    MoveTemplate pick = null; double most = 0; for (var m : foe.getMoveSet()) { double d = damage(b, foe, out, m.getTemplate(), false) * accuracy(m.getTemplate()); if (d > most) { most = d; pick = m.getTemplate(); } }
    return pick == null ? 0 : damage(b, foe, in, pick, false) * .8 + threat(b, foe, in) * .2;
  }
  static boolean faster(PokemonBattle b, BattlePokemon me, BattlePokemon foe) {
    double a = stat(me, Stats.SPEED, true) * (status(me).equals("par") ? .5 : 1) * (item(me).equals("choice_scarf") ? 1.5 : 1), z = stat(foe, Stats.SPEED, false) * (open && item(foe).equals("choice_scarf") ? 1.5 : 1) * (status(foe).equals("par") ? .5 : 1);
    return ctx(b, BattleContext.Type.ROOM).equals("trickroom") ? a < z : a > z;
  }
}
