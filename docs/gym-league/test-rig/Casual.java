package gym;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
/** Knows the type chart, clicks the biggest number, never switches by choice. */
final class Casual implements BattleAI {
  @Override public ShowdownActionResponse choose(ActiveBattlePokemon a, PokemonBattle b, BattleSide side, ShowdownMoveset ms, boolean force) {
    var bench = Planner.bench(a); if (force || a.isGone()) return bench.isEmpty() ? PassActionResponse.INSTANCE : Planner.go(bench.get(Bench.RND.nextInt(bench.size())));
    if (ms == null) return PassActionResponse.INSTANCE; for (var m : ms.getMoves()) if (m.mustBeUsed()) return Planner.use(m, a);
    var can = ms.getMoves().stream().filter(InBattleMove::canBeUsed).toList(); if (can.isEmpty()) return new MoveActionResponse("struggle", null, null);
    var foe = Planner.foe(a); InBattleMove pick = can.get(Bench.RND.nextInt(can.size())); double top = 0; if (foe == null || Bench.RND.nextInt(10) == 0) return Planner.use(pick, a);
    for (var m : can) { var t = Moves.INSTANCE.getByName(m.getId()); if (t == null || t.getPower() <= 1) continue; double v = t.getPower() * Calc.eff(t.getElementalType(), foe) * (Calc.stab(a.getBattlePokemon(), t.getElementalType()) ? 1.5 : 1); if (v > top) { top = v; pick = m; } }
    return Planner.use(pick, a);
  }
  @Override public void onHealthChange(BattleHealthChangePacket p) {}
}
