package gym;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.battles.ai.strongBattleAI.ActiveTracker;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
/** The game's own computer with its one switching bug mended: a Pokemon's first turn ends once it has had a turn. */
final class Fixed implements BattleAI {
  private final StrongBattleAI ai = new StrongBattleAI(5);
  @Override public ShowdownActionResponse choose(ActiveBattlePokemon a, PokemonBattle b, BattleSide side, ShowdownMoveset ms, boolean force) {
    var r = ai.choose(a, b, side, ms, force);
    if (!force && ms != null) try { var f = StrongBattleAI.class.getDeclaredField("activeTracker"); f.setAccessible(true); for (var t : ((ActiveTracker) f.get(ai)).getAlliedSide().getActivePokemon()) t.setFirstTurn(false); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    return r;
  }
  @Override public void onHealthChange(BattleHealthChangePacket p) { ai.onHealthChange(p); }
}
