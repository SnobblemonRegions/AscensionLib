package com.ascensionlib.arena;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.PassActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.SwitchActionResponse;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.net.messages.client.battle.BattleHealthChangePacket;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How a gym leader plays. It counts who wins the race to the knock-out, takes the knock-out when there is one, and leaves a losing match-up. The numbers were
 * settled in 2,142 test fights (docs/gym-league/README.md): the easy leader is Cobblemon's own trainer AI, the middle one is this one guessing at the other team,
 * and the hard one is this one knowing it.
 */
final class LeaderMind implements BattleAI {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");
    private static final int COBBLEMON_SKILL = 5;
    /** How much better a Pokemon on the bench must stand before the leader gives up a turn for it. */
    private static final double SWITCH_MARGIN = .45;

    private final BattleMath math;
    private final Set<String> trapsSet = new HashSet<>();
    private int lastSwitch = -9;

    LeaderMind(boolean knows, double fear) { math = new BattleMath(knows, fear); }

    static BattleAI of(Gym.Leads leads) {
        return new Careful(switch (leads) {
            case EASY -> new StrongBattleAI(COBBLEMON_SKILL);
            case MEDIUM -> new LeaderMind(false, 1.4);
            case HARD -> new LeaderMind(true, 1);
        }, new RandomBattleAI());
    }

    /** Should a leader ever trip over a move it does not understand, that turn is played at random rather than left hanging. */
    record Careful(BattleAI clever, BattleAI random) implements BattleAI {
        @Override public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side, ShowdownMoveset moveset, boolean forceSwitch) {
            try {
                return clever.choose(active, battle, side, moveset, forceSwitch);
            } catch (RuntimeException failure) {
                LOG.warn("A gym leader could not choose; this turn is played at random", failure);
                return random.choose(active, battle, side, moveset, forceSwitch);
            }
        }

        @Override public void onHealthChange(BattleHealthChangePacket packet) {
            try {
                clever.onHealthChange(packet);
            } catch (RuntimeException ignored) { /* it only remembers less */ }
        }
    }

    /**
     * How a one-on-one ends, from -1 (mine faints having done nothing) to 1 (the other faints and mine is untouched). Health and hits are shares of full health.
     *
     * @param first  mine moves first
     */
    static double race(double mine, double foe, double hit, double threat, boolean first) {
        if (mine <= 0) return -1;
        hit = Math.max(hit, .01);
        threat = Math.max(threat, .01);
        int toWin = (int) Math.ceil(foe / hit - 1e-6), toLose = (int) Math.ceil(mine / threat - 1e-6);
        if (first ? toWin <= toLose : toWin < toLose)
            return 1 - Math.min(1, (first ? toWin - 1 : toWin) * threat / Math.max(mine, .01)) * .6 * Math.max(mine, .3);
        return -1 + Math.min(1, Math.max(0, first ? toLose : toLose - 1) * hit / Math.max(foe, .01)) * .9;
    }

    private static ShowdownActionResponse use(InBattleMove move, ActiveBattlePokemon active) {
        var targets = move.mustBeUsed() ? null : move.getTarget().getTargetList().invoke(active);
        if (targets == null || targets.isEmpty()) return new MoveActionResponse(move.getId(), null, null);
        for (var target : targets) if (!target.isAllied(active)) return new MoveActionResponse(move.getId(), target.getPNX(), null);
        return new MoveActionResponse(move.getId(), targets.getFirst().getPNX(), null);
    }

    private static ShowdownActionResponse send(BattlePokemon next) {
        next.setWillBeSwitchedIn(true);
        return new SwitchActionResponse(next.getUuid());
    }

    private static BattlePokemon opponent(ActiveBattlePokemon active) {
        for (var one : active.getActor().getSide().getOppositeSide().getActivePokemon())
            if (one.getBattlePokemon() != null && one.getBattlePokemon().getHealth() > 0) return one.getBattlePokemon();
        return null;
    }

    /** How a Pokemon from the bench would do. {@code out}: the one it would replace, or null when it comes in for free. */
    private double arrive(PokemonBattle battle, BattlePokemon next, BattlePokemon foe, BattlePokemon out) {
        if (foe == null) return BattleMath.health(next);
        double hit = 0;
        for (var move : next.getMoveSet()) hit = Math.max(hit, math.damage(battle, next, foe, move.getTemplate(), true) * BattleMath.accuracy(move.getTemplate()));
        double health = BattleMath.health(next) - (out == null ? 0 : math.entry(battle, foe, out, next));
        return race(health, BattleMath.health(foe), hit, math.threat(battle, foe, next), math.faster(battle, next, foe));
    }

    @Override public ShowdownActionResponse choose(ActiveBattlePokemon active, PokemonBattle battle, BattleSide side, ShowdownMoveset moveset, boolean forceSwitch) {
        var foe = opponent(active);
        boolean gone = forceSwitch || active.isGone();
        BattlePokemon next = null;
        double nextWorth = -9;
        for (var one : active.getActor().getPokemonList()) {
            if (!one.canBeSentOut()) continue;
            double worth = arrive(battle, one, foe, gone ? null : active.getBattlePokemon());
            if (worth > nextWorth) {
                nextWorth = worth;
                next = one;
            }
        }
        if (gone) return next == null ? PassActionResponse.INSTANCE : send(next);
        if (moveset == null) return PassActionResponse.INSTANCE;
        for (var move : moveset.getMoves()) if (move.mustBeUsed()) return use(move, active);
        var usable = moveset.getMoves().stream().filter(InBattleMove::canBeUsed).toList();
        if (usable.isEmpty()) return new MoveActionResponse("struggle", null, null);
        if (foe == null) return use(usable.getFirst(), active);

        var turn = new Turn(battle, active.getBattlePokemon(), foe, usable, next == null ? -9 : nextWorth);
        InBattleMove best = usable.getFirst();
        double bestWorth = -99;
        for (var move : usable) {
            var template = Moves.getByName(move.getId());
            if (template == null) continue;
            double worth = turn.worth(move, template);
            if (worth > bestWorth) {
                bestWorth = worth;
                best = move;
            }
        }
        boolean finishes = turn.first && turn.strongest >= turn.foeHealth;
        if (next != null && !moveset.getTrapped() && battle.getTurn() - lastSwitch > 1 && nextWorth > bestWorth + SWITCH_MARGIN && !finishes) {
            lastSwitch = battle.getTurn();
            return send(next);
        }
        if (BattleMath.KNOWN.getEntryHazards().contains(best.getId())) trapsSet.add(best.getId());
        return use(best, active);
    }

    /** One turn as the leader sees it, and what each move would be worth in it, on the scale of {@link #race}. */
    private final class Turn {
        final BattlePokemon mine, foe;
        final double health, foeHealth, threat, benchWorth, strongest;
        final boolean first;
        final long foesLeft;
        final Map<InBattleMove, Double> hits = new HashMap<>();

        Turn(PokemonBattle battle, BattlePokemon mine, BattlePokemon foe, List<InBattleMove> usable, double benchWorth) {
            this.mine = mine;
            this.foe = foe;
            this.benchWorth = benchWorth;
            health = BattleMath.health(mine);
            foeHealth = BattleMath.health(foe);
            threat = math.threat(battle, foe, mine);
            first = math.faster(battle, mine, foe);
            foesLeft = foe.getActor().getPokemonList().stream().filter(one -> one.getHealth() > 0).count();
            double most = 0;
            for (var move : usable) {
                var template = Moves.getByName(move.getId());
                double hit = template == null ? 0 : math.damage(battle, mine, foe, template, true) * switch (move.getId()) {
                    case "suckerpunch" -> .75;
                    case "focuspunch" -> .2;
                    default -> BattleMath.CHARGE.contains(move.getId()) ? .5 : 1;
                };
                hits.put(move, hit);
                if (template != null) most = Math.max(most, hit * BattleMath.accuracy(template));
            }
            strongest = most;
        }

        /** The race from the next turn on, after taking one more hit. */
        private double after(double myHealth, double hit, double itsThreat, boolean faster) { return race(myHealth - threat, foeHealth, hit, itsThreat, faster); }

        double worth(InBattleMove move, MoveTemplate template) {
            String id = move.getId();
            double hit = id.equals("fakeout") ? 0 : hits.get(move);
            if (hit > 0) return attack(id, template, hit);
            var known = BattleMath.KNOWN;
            if (known.getSelfRecoveryMoves().contains(id) && health < .7) return after(Math.min(1, health + .5), strongest, threat, first) - .05;
            if (known.getSetupMoves().contains(id)) return setup(id);
            if (known.getStatusMoves().containsKey(id)) return status(known.getStatusMoves().get(id), template);
            if (known.getEntryHazards().contains(id) && !trapsSet.contains(id) && foesLeft >= 4) return after(health, strongest, threat, first) + .35;
            return -5;
        }

        private double attack(String id, MoveTemplate template, double hit) {
            double accuracy = BattleMath.accuracy(template), left = foeHealth - hit * .97, dealt = Math.min(hit, foeHealth);
            boolean goesFirst = template.getPriority() > 0 || first && template.getPriority() == 0;
            if (id.equals("explosion") || id.equals("selfdestruct")) return Math.min(1, hit / foeHealth) - .9;
            double worth = -1;                                              // it faints before it moves
            if (goesFirst || threat < health) {
                double lands = left <= 0 ? 1 - (goesFirst ? 0 : .6 * Math.min(1, threat / Math.max(health, .01)) * Math.max(health, .3))
                        : race(health - threat, left, strongest, threat, first) - .001;
                worth = lands * accuracy + after(health, strongest, threat, first) * (1 - accuracy);
            }
            worth += dealt * .15 * accuracy;
            if (BattleMath.KNOWN.getPivotMoves().contains(id) && benchWorth > -9) worth = Math.max(worth, benchWorth * .8 + dealt * .4);
            return worth;
        }

        private double setup(String id) {
            double stronger = 1;
            boolean faster = first;
            Map<Stat, Integer> boosts = BattleMath.KNOWN.getBoostFromMoves().getOrDefault(id, Map.of());
            for (var boost : boosts.entrySet()) {
                if (boost.getValue() <= 0) continue;
                if (boost.getKey() == Stats.SPEED) faster = true;
                else if (boost.getKey() == Stats.ATTACK || boost.getKey() == Stats.SPECIAL_ATTACK)
                    stronger = Math.max(stronger, 1 + boost.getValue() * .5 / BattleMath.boost(mine, boost.getKey()));
            }
            return after(health, strongest * stronger, threat, faster) + (stronger > 1 && threat < health * .45 ? .15 : -.05);
        }

        private double status(String kind, MoveTemplate template) {
            var its = foe.getEffectedPokemon();
            boolean takes = BattleMath.status(foe).isEmpty() && BattleMath.matchup(template.getElementalType(), foe) > 0
                    && BattleMath.KNOWN.canAffectWithStatus(kind, its.getTypes(), its.getAbility());
            if (!takes) return -5;
            double itsThreat = threat, hit = strongest;
            boolean faster = first;
            switch (kind) {
                case "brn" -> {
                    hit += .06;
                    if (math.stat(foe, Stats.ATTACK, false) >= math.stat(foe, Stats.SPECIAL_ATTACK, false)) itsThreat *= .5;
                }
                case "par" -> {
                    faster = true;
                    itsThreat *= .75;
                }
                case "tox" -> hit += .15;
                case "psn" -> hit += .12;
                case "slp" -> itsThreat *= .35;
                default -> { return -5; }
            }
            double accuracy = BattleMath.accuracy(template);
            return accuracy * (after(health, hit, itsThreat, faster) + .1) + (1 - accuracy) * after(health, strongest, threat, first);
        }
    }

    @Override public void onHealthChange(BattleHealthChangePacket packet) {}
}
