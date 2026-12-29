package com.ascensionlib.arena;

import com.ascensionlib.signature.AceMoves;
import com.cobblemon.mod.common.api.battles.interpreter.BattleContext;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.battles.ai.strongBattleAI.AIUtility;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * What a gym leader works out in its head: how much of the target's full health a hit takes, at level 50. Its own numbers are exact. The other side's are the
 * averages of the species, as a person would guess them, unless the leader {@code knows} the other team.
 *
 * @param fear  how much worse than the guess it expects a hit to be
 */
record BattleMath(boolean knows, double fear) {
    static final AIUtility KNOWN = AIUtility.INSTANCE;
    /** Moves that take two turns. */
    static final Set<String> CHARGE = Set.of("solarbeam", "meteorbeam", "skyattack", "fly", "dig", "bounce", "dive", "phantomforce", "geomancy");

    static double health(BattlePokemon p) { return Math.max(0, p.getHealth() / (double) p.getMaxHealth()); }

    static String status(BattlePokemon p) {
        var status = p.getEffectedPokemon().getStatus();
        return status == null ? "" : status.getStatus().getShowdownName();
    }

    static double accuracy(MoveTemplate move) { return move.getAccuracy() <= 0 ? 1 : Math.min(1, move.getAccuracy() / 100.0); }

    static double matchup(ElementalType type, BattlePokemon target) {
        double factor = 1;
        for (var own : target.getEffectedPokemon().getTypes()) factor *= KNOWN.getDamageMultiplier(type, own);
        return factor;
    }

    private static boolean absorbs(BattlePokemon target, ElementalType type) {
        return type.equals(KNOWN.getTypeImmuneAbilities().get(target.getEffectedPokemon().getAbility().getName()));
    }

    private static String first(PokemonBattle battle, BattleContext.Type type) {
        var there = battle.getContextManager().get(type);
        return there == null || there.isEmpty() ? "" : there.iterator().next().getId();
    }

    private static String item(BattlePokemon p) { return BuiltInRegistries.ITEM.getKey(p.getEffectedPokemon().heldItem().getItem()).getPath(); }

    /** Cobblemon keeps a battle's boosts as one entry per stage. */
    private static int steps(BattlePokemon p, BattleContext.Type type, Stat stat) {
        var there = p.getContextManager().get(type);
        int count = 0;
        if (there != null) for (var one : there) if (stat.equals(Stats.Companion.getStat(one.getId()))) count++;
        return count;
    }

    static double boost(BattlePokemon p, Stat stat) {
        int stage = Math.clamp(steps(p, BattleContext.Type.BOOST, stat) - steps(p, BattleContext.Type.UNBOOST, stat), -6, 6);
        return stage >= 0 ? (2 + stage) / 2.0 : 2 / (2.0 - stage);
    }

    double stat(BattlePokemon p, Stat stat, boolean own) {
        if (own || knows) return p.getEffectedPokemon().getStat(stat) * boost(p, stat);
        int base = p.getEffectedPokemon().getForm().getBaseStats().getOrDefault(stat, 50);
        return ((2 * base + 31 + 25) * .5 + 5) * boost(p, stat);
    }

    private double fullHealth(BattlePokemon p, boolean own) {
        return own || knows ? p.getMaxHealth() : (2 * p.getEffectedPokemon().getForm().getBaseStats().getOrDefault(Stats.HP, 50) + 31 + 25) * .5 + 60;
    }

    /** The average hit, before accuracy. {@code own}: the leader's Pokemon is the one hitting. */
    double damage(PokemonBattle battle, BattlePokemon user, BattlePokemon target, MoveTemplate move, boolean own) {
        var type = move.getElementalType();
        String name = move.getName();
        if (name.equals("seismictoss") || name.equals("nightshade")) return matchup(type, target) == 0 ? 0 : 50 / fullHealth(target, !own);
        if (move.getPower() <= 1 || move.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) return 0;
        double matchup = matchup(type, target);
        if (name.equals("freezedry")) for (var its : target.getEffectedPokemon().getTypes()) if (its.getName().equals("water")) matchup *= 4;
        if (matchup == 0 || absorbs(target, type)) return 0;

        boolean physical = move.getDamageCategory() == DamageCategories.INSTANCE.getPHYSICAL();
        double attack = switch (name) {
            case "bodypress" -> stat(user, Stats.DEFENCE, own);
            case "foulplay" -> stat(target, Stats.ATTACK, !own);
            default -> stat(user, physical ? Stats.ATTACK : Stats.SPECIAL_ATTACK, own);
        };
        double defence = stat(target, physical || name.equals("psyshock") ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE, !own);
        double power = move.getPower();
        if (name.equals("knockoff")) power *= 1.3;
        if (name.equals("facade") && !status(user).isEmpty()) power *= 2;
        var hits = KNOWN.getMultiHitMoves().get(name);
        if (hits != null) power *= hits.getFirst().equals(hits.getSecond()) ? hits.getFirst() : 3;

        double hit = 22 * power * attack / defence / 50 + 2;
        for (var its : user.getEffectedPokemon().getTypes()) if (its.equals(type)) hit *= 1.5;
        hit *= matchup;
        if (physical && status(user).equals("brn") && !name.equals("facade")) hit *= .5;
        String weather = first(battle, BattleContext.Type.WEATHER);
        if (weather.startsWith("sun")) hit *= type.getName().equals("fire") ? 1.5 : type.getName().equals("water") ? .5 : 1;
        if (weather.startsWith("rain")) hit *= type.getName().equals("water") ? 1.5 : type.getName().equals("fire") ? .5 : 1;
        if (own || knows) {
            String held = item(user);
            if (held.equals("life_orb")) hit *= 1.3;
            else if (held.equals("choice_band") && physical || held.equals("choice_specs") && !physical) hit *= 1.5;
        }
        return hit * .925 / fullHealth(target, !own);
    }

    /** What the other one can be expected to hit with: its real moves when known, else its own types at a normal strength. */
    double threat(PokemonBattle battle, BattlePokemon foe, BattlePokemon mine) {
        if (knows) {
            double most = .04;
            for (var move : foe.getMoveSet()) {
                var template = move.getTemplate();
                if (move.getCurrentPp() > 0) most = Math.max(most, damage(battle, foe, mine, template, false) * accuracy(template) * (CHARGE.contains(template.getName()) || AceMoves.rests(template.getName()) ? .5 : 1));
            }
            return most;
        }
        boolean physical = stat(foe, Stats.ATTACK, false) >= stat(foe, Stats.SPECIAL_ATTACK, false);
        double ratio = stat(foe, physical ? Stats.ATTACK : Stats.SPECIAL_ATTACK, false) / stat(mine, physical ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE, true)
                * (physical && status(foe).equals("brn") ? .5 : 1);
        double most = .06;
        for (var type : foe.getEffectedPokemon().getTypes())
            if (!absorbs(mine, type)) most = Math.max(most, (22 * 85 * ratio / 50 + 2) * 1.5 * matchup(type, mine) * .925 / mine.getMaxHealth());
        return fear * Math.max(most, (22 * 70 * ratio / 50 + 2) * .925 / mine.getMaxHealth());
    }

    /** The hit a Pokemon takes while coming in: the move meant for the one it replaces. */
    double entry(PokemonBattle battle, BattlePokemon foe, BattlePokemon out, BattlePokemon in) {
        if (!knows) return threat(battle, foe, in) * .85;
        MoveTemplate meant = null;
        double most = 0;
        for (var move : foe.getMoveSet()) {
            double hit = damage(battle, foe, out, move.getTemplate(), false) * accuracy(move.getTemplate());
            if (hit > most) {
                most = hit;
                meant = move.getTemplate();
            }
        }
        return meant == null ? 0 : damage(battle, foe, in, meant, false) * .8 + threat(battle, foe, in) * .2;
    }

    boolean faster(PokemonBattle battle, BattlePokemon mine, BattlePokemon foe) {
        double own = stat(mine, Stats.SPEED, true) * (status(mine).equals("par") ? .5 : 1) * (item(mine).equals("choice_scarf") ? 1.5 : 1);
        double its = stat(foe, Stats.SPEED, false) * (status(foe).equals("par") ? .5 : 1) * (knows && item(foe).equals("choice_scarf") ? 1.5 : 1);
        return first(battle, BattleContext.Type.ROOM).equals("trickroom") ? own < its : own > its;
    }
}
