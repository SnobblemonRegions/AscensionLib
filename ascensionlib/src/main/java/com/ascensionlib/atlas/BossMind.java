package com.ascensionlib.atlas;

import com.ascensionlib.mixin.AIBattleActorAccessor;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What makes a boss fight like one: four good moves from its own species' list, and Cobblemon's trainer AI to pick among them. */
public final class BossMind {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final int SKILL = 5, MOVES = 4;
    /** Strong enough to matter, reliable, and short of the ones that cost the user its next turn. */
    private static final double WEAKEST = 60, STRONGEST = 120, SUREST = 85;
    /** Moves in that range that recharge, charge up, lock in, wound or lower the user, or only work now and then. */
    private static final Set<String> SHUNNED = Set.of("solarbeam", "solarblade", "skyattack", "skullbash", "razorwind", "fly", "dig", "dive", "bounce", "phantomforce",
            "shadowforce", "meteorbeam", "electroshot", "focuspunch", "dreameater", "synchronoise", "futuresight", "doomdesire", "lastresort", "belch", "snore",
            "firstimpression", "suckerpunch", "thunderclap", "upperhand", "burnup", "doubleshock", "outrage", "petaldance", "thrash", "ragingfury", "hyperspacefury",
            "superpower", "closecombat", "headlongrush", "armorcannon", "bravebird", "flareblitz", "woodhammer", "wavecrash", "volttackle", "doubleedge", "takedown",
            "submission", "wildcharge", "headcharge", "beakblast", "shelltrap", "makeitrain", "spitup", "steelroller", "poltergeist", "skydrop",
            "fakeout", "avalanche", "revenge", "gigatonhammer", "bloodmoon", "dragonascent", "clangingscales", "hammerarm", "icehammer", "uproar", "comeuppance");

    private BossMind() {}

    /** The four moves it fights with: its best of each of its own types, then its best of other types. Left alone when there are too few. */
    static void teach(Pokemon boss) {
        var stats = boss.getForm().getBaseStats();
        boolean physical = stats.getOrDefault(Stats.ATTACK, 0) >= stats.getOrDefault(Stats.SPECIAL_ATTACK, 0);
        var known = boss.getForm().getMoves();
        var all = new HashSet<MoveTemplate>(known.getLevelUpMovesUpTo(boss.getLevel()));
        for (var more : List.of(known.getTmMoves(), known.getTutorMoves(), known.getEggMoves())) all.addAll(more);
        var own = new HashSet<String>();
        for (var type : boss.getTypes()) own.add(type.getName());
        var able = all.stream().filter(m -> m.getPower() >= WEAKEST && m.getPower() <= STRONGEST && (m.getAccuracy() >= SUREST || m.getAccuracy() < 0) && !SHUNNED.contains(m.getName()))
                .sorted(Comparator.comparingDouble((MoveTemplate m) -> -worth(m, physical, own)).thenComparing(MoveTemplate::getName)).toList();
        var types = new HashSet<String>();
        var chosen = new ArrayList<MoveTemplate>();
        for (var move : able) if (chosen.size() < MOVES && types.add(move.getElementalType().getName())) chosen.add(move);
        for (var move : able) if (chosen.size() < MOVES && !chosen.contains(move)) chosen.add(move);
        if (chosen.size() < 2) return;
        boss.getMoveSet().clear();
        for (var move : chosen) boss.getMoveSet().add(move.create());
    }

    private static double worth(MoveTemplate move, boolean physical, Set<String> own) {
        boolean suits = (move.getDamageCategory() == DamageCategories.INSTANCE.getPHYSICAL()) == physical;
        return Math.min(move.getPower(), 100) * (own.contains(move.getElementalType().getName()) ? 1.5 : 1) * (suits ? 1 : 0.6);
    }

    /** Gives the boss's side of a battle that is about to start the trainer AI. */
    public static void think(AIBattleActor actor) { ((AIBattleActorAccessor) actor).ascensionlib$think(new Careful(new StrongBattleAI(SKILL), actor.getBattleAI())); }

    /** The trainer AI was written for teams. Should it ever trip over a lone Pokemon, the wild one takes that turn. */
    private record Careful(BattleAI clever, BattleAI wild) implements BattleAI {
        @Override public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side, ShowdownMoveset moveset, boolean forceSwitch) {
            try {
                return clever.choose(active, battle, side, moveset, forceSwitch);
            } catch (RuntimeException failure) {
                LOG.debug("The trainer AI could not choose for a boss; the wild one does", failure);
                return wild.choose(active, battle, side, moveset, forceSwitch);
            }
        }

        @Override public void onHealthChange(BattleHealthChangePacket packet) {
            try {
                clever.onHealthChange(packet);
            } catch (RuntimeException ignored) { /* it only remembers less */ }
        }
    }
}
