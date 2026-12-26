package gym;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.abilities.Abilities;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.stats.*;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.actor.TrainerBattleActor;
import com.cobblemon.mod.common.battles.ai.*;
import com.cobblemon.mod.common.battles.dispatch.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
/** gym=out file;seed;pairs;at once;brainA-brainB,... */
public class Bench {
  static Random RND = new Random(1);
  static final Stat[] ORDER = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
  static final Map<String, int[]> SEEN = new TreeMap<>();
  static final Map<String, Integer> SAID = new TreeMap<>();
  static int[] seen(String k) { return SEEN.computeIfAbsent(k, x -> new int[12]); }
  static BattleAI brain(String n) { return switch (n) { case "game" -> new StrongBattleAI(5); case "fixed" -> new Fixed(); case "random" -> new RandomBattleAI(); case "casual" -> new Casual(); case "careful" -> new Planner(false, 1, .45); case "c4" -> new Planner(false, 1.4, .45); case "c9" -> new Planner(false, 1.4, .9); case "s2" -> new Planner(true, 1, .2); case "s4" -> new Planner(true, 1, .45); case "s9" -> new Planner(true, 1, .9); default -> throw new IllegalArgumentException(n); }; }
  /** Counts what a brain does. 0 choices 1 missed sure KO 2 no effect 3 under half of best 4 switches 5 errors 6 non-damaging 7 sure KOs on offer 8 total us 9 protect */
  record Watch(String name, BattleAI ai) implements BattleAI {
    @Override public ShowdownActionResponse choose(ActiveBattlePokemon a, PokemonBattle b, BattleSide side, ShowdownMoveset ms, boolean force) {
      var s = seen(name); ShowdownActionResponse r; long t = System.nanoTime();
      try { r = ai.choose(a, b, side, ms, force); } catch (RuntimeException e) { s[5]++; SAID.merge(name + " " + e, 1, Integer::sum); r = new RandomBattleAI().choose(a, b, side, ms, force); }
      s[8] += (int) ((System.nanoTime() - t) / 1000);
      var foe = Planner.foe(a); if (force || a.isGone() || ms == null || foe == null || ms.getMoves().stream().anyMatch(InBattleMove::mustBeUsed)) return r;
      s[0]++; double best = 0; Set<String> kos = new HashSet<>(); var me = a.getBattlePokemon(); var hit = new HashMap<String, Double>(); boolean first = Calc.faster(b, me, foe);
      for (var m : ms.getMoves()) if (m.canBeUsed()) { var x = Moves.INSTANCE.getByName(m.getId()); if (x == null) continue; double d = Calc.CHARGE.contains(m.getId()) || m.getId().equals("suckerpunch") || m.getId().equals("focuspunch") ? 0 : Calc.damage(b, me, foe, x, true); hit.put(m.getId(), d); best = Math.max(best, d);
        if (d * .85 >= Calc.hp(foe) && Calc.accuracy(x) >= .95 && (first || x.getPriority() > 0)) kos.add(m.getId()); }
      if (!kos.isEmpty()) s[7]++;
      if (r instanceof SwitchActionResponse) { s[4]++; if (!kos.isEmpty()) s[1]++; }
      else if (r instanceof MoveActionResponse mr) { var x = Moves.INSTANCE.getByName(mr.getMoveName()); double d = hit.getOrDefault(mr.getMoveName(), 0.0); boolean hits = x != null && x.getPower() > 1;
        if (!kos.isEmpty() && !kos.contains(mr.getMoveName()) && d < Calc.hp(foe)) { s[1]++; SAID.merge(name + " missed KO with " + mr.getMoveName(), 1, Integer::sum); }
        if (hits && d == 0 && best > 0 && !Calc.CHARGE.contains(mr.getMoveName()) && !mr.getMoveName().equals("suckerpunch") && !mr.getMoveName().equals("focuspunch")) { s[2]++; SAID.merge(name + " no effect " + mr.getMoveName(), 1, Integer::sum); } else if (hits && d < best * .5) s[3]++;
        if (!hits) s[6]++; if (Calc.U.getProtectMoves().contains(mr.getMoveName())) s[9]++; }
      return r;
    }
    @Override public void onHealthChange(BattleHealthChangePacket p) { try { ai.onHealthChange(p); } catch (RuntimeException e) { seen(name)[5]++; SAID.merge(name + " health " + e, 1, Integer::sum); } }
  }
  static final List<JsonObject> SETS = new ArrayList<>();
  static Pokemon make(JsonObject s) {
    var p = PokemonProperties.Companion.parse(s.get("species").getAsString() + " level=50 nature=" + s.get("nature").getAsString()).create();
    var ev = s.getAsJsonArray("evs"); for (int i = 0; i < 6; i++) { p.setIV(ORDER[i], 31); p.setEV(ORDER[i], 0); } for (int i = 0; i < 6; i++) p.setEV(ORDER[i], ev.get(i).getAsInt());
    var t = Abilities.INSTANCE.get(s.get("ability").getAsString()); if (t == null) SAID.merge("no ability " + s.get("ability"), 1, Integer::sum); else p.updateAbility(t.create(true, Priority.LOWEST));
    p.getMoveSet().clear(); for (var m : s.getAsJsonArray("moves")) { var x = Moves.INSTANCE.getByName(m.getAsString()); if (x == null) SAID.merge("no move " + m, 1, Integer::sum); else p.getMoveSet().add(x.create()); }
    if (s.has("item") && !s.get("item").getAsString().isBlank()) { var it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(s.get("item").getAsString())); if (it == net.minecraft.world.item.Items.AIR) SAID.merge("no item " + s.get("item"), 1, Integer::sum); p.swapHeldItem(new ItemStack(it), false, false); }
    p.heal(); return p;
  }
  static List<JsonObject> team() {
    var out = new ArrayList<JsonObject>(); var had = new HashSet<String>();
    while (out.size() < 6) { int r = RND.nextInt(100); String w = r < 45 ? "common" : r < 70 ? "uncommon" : r < 88 ? "rare" : r < 97 ? "epic" : "legendary"; var c = SETS.stream().filter(s -> s.get("rarity").getAsString().equals(w)).toList(); var s = c.get(RND.nextInt(c.size())); if (had.add(s.get("species").getAsString())) out.add(s); }
    return out;
  }
  record Fight(String pair, int n, boolean swap, PokemonBattle b, BattleActor x, long at, int[] idle, Object[] held) { long quiet(Object w) { long now = System.currentTimeMillis(); if (held[0] != w) { held[0] = w; held[1] = now; } return now - (Long) held[1]; } }
  static final class Seat extends TrainerBattleActor {
    boolean asked; Seat(String n, UUID u, List<BattlePokemon> p, BattleAI a) { super(n, u, p, a); }
    @Override public void onChoiceRequested() { asked = true; }
    void answer() { asked = false; super.onChoiceRequested(); }
  }
  /** Both seats are marked as thinking before either answers, as with a real player in one of them. */
  static void answer(PokemonBattle b) { var w = new ArrayList<Seat>(); for (var z : b.getActors()) if (z instanceof Seat q && q.asked && q.getRequest() != null) w.add(q); for (var q : w) q.setMustChoose(true); for (var q : w) q.answer(); }
  static BattleActor actor(String n, List<JsonObject> t) { return new Seat(n, UUID.randomUUID(), t.stream().map(s -> BattlePokemon.Companion.safeCopyOf(make(s))).toList(), new Watch(n, brain(n))); }
  @GameTest(template = "fabric-gametest-api-v1:empty", timeoutTicks = 100000000)
  public void bench(GameTestHelper h) throws Exception {
    var a = System.getProperty("gym").split(";"); Path out = Path.of(a[0]); RND = new Random(Long.parseLong(a[1])); int pairs = Integer.parseInt(a[2]), wide = Integer.parseInt(a[3]);
    try (var d = Files.list(Path.of("../../sets"))) { for (var f : d.sorted().toList()) SETS.add(JsonParser.parseString(Files.readString(f)).getAsJsonObject()); }
    record Job(String pair, int n, boolean swap, List<JsonObject> t, List<JsonObject> u) {}
    var jobs = new ArrayDeque<Job>(); for (int i = 0; i < pairs; i++) for (var p : a[4].split(",")) { var t = team(); var u = team(); jobs.add(new Job(p, i, false, t, u)); jobs.add(new Job(p, i, true, u, t)); }
    int total = jobs.size(); var live = new ArrayList<Fight>(); var rows = new ArrayList<String>(); long t0 = System.currentTimeMillis();
    boolean[] over = {false};
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(srv -> { if (over[0]) return;
      while (live.size() < wide && !jobs.isEmpty()) { var j = jobs.poll(); var n = j.pair.split("-"); var x = actor(n[0], j.t); var y = actor(n[1], j.u);
        var r = BattleRegistry.INSTANCE.startBattle(BattleFormat.Companion.getGEN_9_SINGLES(), new BattleSide(x), new BattleSide(y), true);
        r.ifSuccessful(b -> { for (var z : List.of(x, y)) z.getActivePokemon().get(0).setBattlePokemon(z.getPokemonList().get(0)); live.add(new Fight(j.pair, j.n, j.swap, b, x, System.currentTimeMillis(), new int[]{0, (int) (System.currentTimeMillis() - t0)}, new Object[]{null, 0L})); return kotlin.Unit.INSTANCE; }); if (!(r instanceof SuccessfulBattleStart)) SAID.merge("not started " + r, 1, Integer::sum); }
      for (var it = live.iterator(); it.hasNext(); ) { var f = it.next(); var b = f.b;
        for (int k = 0; k < 200 && !b.getEnded(); k++) { if (b.getDispatchResult() instanceof WaitDispatch w) { boolean here = true; for (var z : b.getActors()) here &= z.getRequest() != null; if (!here && !w.canProceed() && f.quiet(w) < 80) break; } if (b.getDispatchResult() instanceof WaitDispatch) b.setDispatchResult(DispatchResultKt.getGO()); if (b.getDispatches().isEmpty()) break; b.tick(); } if (!b.getEnded()) answer(b);
        if (f.idle[0] != b.getTurn()) { f.idle[0] = b.getTurn(); f.idle[1] = (int) (System.currentTimeMillis() - t0); }
        boolean stuck = !b.getEnded() && (System.currentTimeMillis() - t0 - f.idle[1] > 6000 || b.getTurn() > 150);
        if (b.getEnded() || stuck) { long left = f.x.getPokemonList().stream().filter(p -> p.getHealth() > 0).count(), theirs = f.x.getSide().getOppositeSide().getActors()[0].getPokemonList().stream().filter(p -> p.getHealth() > 0).count();
          rows.add(String.join(",", f.pair, "" + f.n, "" + f.swap, stuck ? (b.getTurn() > 150 ? "long" : "stuck") : b.getWinners().contains(f.x) ? "win" : "loss", "" + b.getTurn(), "" + left, "" + theirs)); it.remove();
          if (stuck) { for (var z : b.getActors()) System.out.println("GYM? " + z.getShowdownId() + " must=" + z.getMustChoose() + " req=" + (z.getRequest() == null ? null : new Gson().toJson(z.getRequest()).substring(0, 300)) + " resp=" + z.getResponses() + " act=" + z.getActivePokemon().get(0).getBattlePokemon()); System.out.println("GYM? " + b.getDispatches().size() + " " + b.getDispatchResult() + " " + b.getStarted()); var bl = b.getBattleLog(); bl.subList(Math.max(0, bl.size() - 14), bl.size()).forEach(q -> System.out.println("GYM? " + q.replace("\n", " / "))); SAID.merge("stuck at turn " + b.getTurn() + " " + f.pair, 1, Integer::sum); b.stop(); }
          if (rows.size() % 20 == 0) { System.out.println("GYM " + rows.size() + "/" + total + " in " + (System.currentTimeMillis() - t0) / 1000 + "s"); save(out, rows); } } }
      if (jobs.isEmpty() && live.isEmpty()) { save(out, rows); System.out.println("GYM done " + rows.size() + " in " + (System.currentTimeMillis() - t0) / 1000 + "s"); over[0] = true; h.succeed(); }
    });
  }
  static void save(Path out, List<String> rows) { try { var l = new ArrayList<>(rows); SEEN.forEach((k, v) -> l.add("#seen," + k + "," + Arrays.toString(v).replaceAll("[\\[\\] ]", ""))); SAID.forEach((k, v) -> l.add("#said," + v + "," + k)); Files.write(out, l); } catch (java.io.IOException e) { throw new RuntimeException(e); } }
}
