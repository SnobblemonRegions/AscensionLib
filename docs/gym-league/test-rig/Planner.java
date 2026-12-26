package gym;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.*;
import com.cobblemon.mod.common.api.pokemon.stats.*;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import java.util.*;
/** A careful player: counts who wins the race, takes the knock-out when there is one, and leaves a losing match-up. */
final class Planner implements BattleAI {
  private final Set<String> hazards = new HashSet<>();
  private final boolean open; private final double fear, margin;
  Planner(boolean open, double fear, double margin) { this.open = open; this.fear = fear; this.margin = margin; }
  private int lastSwitch = -9;
  /** From -1 (I faint having done nothing) to 1 (it faints and I am untouched). wait: turns I spend before I start hitting. */
  static double race(double me, double foe, double hit, double threat, boolean first, int wait) {
    if (me <= 0) return -1; hit = Math.max(hit, .01); threat = Math.max(threat, .01);
    int n = (int) Math.ceil(foe / hit - 1e-6) + wait, k = (int) Math.ceil(me / threat - 1e-6);
    if (first ? n <= k : n < k) return 1 - Math.min(1, (first ? n - 1 : n) * threat / Math.max(me, .01)) * .6 * Math.max(me, .3);
    return -1 + Math.min(1, Math.max(0, (first ? k : k - 1) - wait) * hit / Math.max(foe, .01)) * .9;
  }
  static ShowdownActionResponse use(InBattleMove m, ActiveBattlePokemon a) {
    var ts = m.mustBeUsed() ? null : m.getTarget().getTargetList().invoke(a);
    if (ts == null || ts.isEmpty()) return new MoveActionResponse(m.getId(), null, null);
    for (var t : ts) if (!t.isAllied(a)) return new MoveActionResponse(m.getId(), t.getPNX(), null);
    return new MoveActionResponse(m.getId(), ts.get(0).getPNX(), null);
  }
  static BattlePokemon foe(ActiveBattlePokemon a) { for (var x : a.getActor().getSide().getOppositeSide().getActivePokemon()) if (x.getBattlePokemon() != null && x.getBattlePokemon().getHealth() > 0) return x.getBattlePokemon(); return null; }
  static List<BattlePokemon> bench(ActiveBattlePokemon a) { return a.getActor().getPokemonList().stream().filter(BattlePokemon::canBeSentOut).toList(); }
  private double arrive(PokemonBattle b, BattlePokemon s, BattlePokemon foe, BattlePokemon out) {
    if (foe == null) return Calc.hp(s);
    double hit = 0; for (var m : s.getMoveSet()) hit = Math.max(hit, Calc.damage(b, s, foe, m.getTemplate(), true) * Calc.accuracy(m.getTemplate()));
    double t = Calc.threat(b, foe, s); return race(Calc.hp(s) - (out == null ? 0 : Calc.entry(b, foe, out, s)), Calc.hp(foe), hit, t, Calc.faster(b, s, foe), 0);
  }
  static ShowdownActionResponse go(BattlePokemon s) { s.setWillBeSwitchedIn(true); return new SwitchActionResponse(s.getUuid()); }
  @Override public ShowdownActionResponse choose(ActiveBattlePokemon a, PokemonBattle b, BattleSide side, ShowdownMoveset ms, boolean force) {
    Calc.open = open; Calc.fear = fear; try { return think(a, b, side, ms, force); } finally { Calc.open = false; Calc.fear = 1; }
  }
  private ShowdownActionResponse think(ActiveBattlePokemon a, PokemonBattle b, BattleSide side, ShowdownMoveset ms, boolean force) {
    var foe = foe(a); var bench = bench(a); BattlePokemon in = null; double inV = -9; boolean out = force || a.isGone();
    for (var s : bench) { double v = arrive(b, s, foe, out ? null : a.getBattlePokemon()); if (v > inV) { inV = v; in = s; } }
    if (out) return in == null ? PassActionResponse.INSTANCE : go(in);
    if (ms == null) return PassActionResponse.INSTANCE;
    for (var m : ms.getMoves()) if (m.mustBeUsed()) return use(m, a);
    var me = a.getBattlePokemon(); var can = ms.getMoves().stream().filter(InBattleMove::canBeUsed).toList();
    if (can.isEmpty()) return new MoveActionResponse("struggle", null, null);
    if (foe == null) return use(can.get(0), a);
    double myHp = Calc.hp(me), foeHp = Calc.hp(foe), threat = Calc.threat(b, foe, me), best = 0; boolean first = Calc.faster(b, me, foe);
    var hit = new HashMap<InBattleMove, Double>();
    for (var m : can) { var t = Moves.INSTANCE.getByName(m.getId()); double d = t == null ? 0 : Calc.damage(b, me, foe, t, true) * (Calc.CHARGE.contains(m.getId()) ? .5 : m.getId().equals("suckerpunch") ? .75 : m.getId().equals("focuspunch") ? .2 : 1); hit.put(m, d); if (t != null) best = Math.max(best, d * Calc.accuracy(t)); }
    long foesLeft = a.getActor().getSide().getOppositeSide().getActors()[0].getPokemonList().stream().filter(p -> p.getHealth() > 0).count();
    InBattleMove pick = can.get(0); double top = -99;
    for (var m : can) {
      var t = Moves.INSTANCE.getByName(m.getId()); if (t == null) continue; double v = -5, d = hit.get(m), acc = Calc.accuracy(t); String id = m.getId();
      boolean f = t.getPriority() > 0 || first && t.getPriority() == 0;
      if (id.equals("fakeout")) d = 0;
      if (d > 0) {
        double after = foeHp - d * .97; boolean dies = !f && threat >= myHp;
        double land = after <= 0 ? 1 - (f ? 0 : .6 * Math.min(1, threat / Math.max(myHp, .01)) * Math.max(myHp, .3)) : race(myHp - threat, after, best, threat, first, 0) - .001;
        double miss = race(myHp - threat, foeHp, best, threat, first, 0);
        v = dies ? -1 : land * acc + miss * (1 - acc); v += Math.min(d, foeHp) * .15 * acc;
        if (id.equals("explosion") || id.equals("selfdestruct")) v = Math.min(1, d / foeHp) - .9;
        if (Calc.U.getPivotMoves().contains(id) && in != null) v = Math.max(v, inV * .8 + Math.min(d, foeHp) * .4);
      } else if (Calc.U.getSelfRecoveryMoves().contains(id) && myHp < .7) v = race(Math.min(1, myHp + .5) - threat, foeHp, best, threat, first, 0) - .05;
      else if (Calc.U.getSetupMoves().contains(id)) {
        double k = 1; boolean sp = first; for (var e : Calc.U.getBoostFromMoves().getOrDefault(id, Map.of()).entrySet()) { if (e.getKey() == Stats.SPEED && e.getValue() > 0) sp = true; else if ((e.getKey() == Stats.ATTACK || e.getKey() == Stats.SPECIAL_ATTACK) && e.getValue() > 0) k = Math.max(k, 1 + e.getValue() * .5 / Calc.boost(me, e.getKey())); }
        v = race(myHp - threat, foeHp, best * k, threat, sp, 0) + (k > 1 && threat < myHp * .45 ? .15 : -.05);
      } else if (Calc.U.getStatusMoves().containsKey(id)) {
        String s = Calc.U.getStatusMoves().get(id); boolean ok = Calc.status(foe).isEmpty() && Calc.eff(t.getElementalType(), foe) > 0 && Calc.U.canAffectWithStatus(s, foe.getEffectedPokemon().getTypes(), foe.getEffectedPokemon().getAbility());
        double th = threat, h = best; boolean sp = first; int w = 0; boolean big = true;
        if (s.equals("brn")) { h += .06; if (Calc.stat(foe, Stats.ATTACK, false) >= Calc.stat(foe, Stats.SPECIAL_ATTACK, false)) th *= .5; } else if (s.equals("par")) { sp = true; th *= .75; } else if (s.equals("tox")) h += .15; else if (s.equals("psn")) h += .12; else if (s.equals("slp")) th *= .35; else big = false;
        if (ok && big) v = acc * (race(myHp - threat, foeHp, h, th, sp, w) + .1) + (1 - acc) * race(myHp - threat, foeHp, best, threat, first, 0);
      } else if (Calc.U.getEntryHazards().contains(id) && !hazards.contains(id) && foesLeft >= 4) v = race(myHp - threat, foeHp, best, threat, first, 0) + .35;
      if (v > top) { top = v; pick = m; }
    }
    if (in != null && !ms.getTrapped() && b.getTurn() - lastSwitch > 1 && inV > top + margin && !(first && best >= foeHp)) { lastSwitch = b.getTurn(); return go(in); }
    if (Calc.U.getEntryHazards().contains(pick.getId())) hazards.add(pick.getId());
    return use(pick, a);
  }
  @Override public void onHealthChange(BattleHealthChangePacket p) {}
}
