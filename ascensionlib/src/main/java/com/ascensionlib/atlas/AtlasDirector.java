package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import com.ascensionlib.atlas.AtlasMap.Twist;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterRun;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Rolls what a Charter's run is, from the Charter's seed alone: which of its type's maps, what the run asks for, the side finds, the twist, and
 * the ground. Pure, so the item, the Atlas page, the builder and the run each work it out for themselves and always agree.
 *
 * <p>Threat model: the seed is the Charter's id, which the server makes, so a player cannot choose it; the same Charter always gives the same
 * plan, so closing a portal and opening it again rerolls nothing. The page is sent only what a player may know ({@link SurveyCard}).
 */
final class AtlasDirector {
    private AtlasDirector() {}

    /** What the player set on the Atlas before opening the portal. Each trades one thing for another; the middle of every dial changes nothing. */
    record Dials(int pool, int reach, int stakes) {
        static final Dials NONE = new Dials(0, 0, 0);

        Dials {
            if (Math.abs(pool) > 1 || Math.abs(reach) > 1 || Math.abs(stakes) > 1) throw new IllegalArgumentException("A dial has three places");
        }
    }

    record Plan(long seed, AtlasMap map, Contract contract, List<Rumor> rumors, Twist twist, Dials dials, ExpeditionLayout layout) {
        String type() { return map.type(); }

        boolean has(Rumor rumor) { return rumors.contains(rumor); }

        boolean has(Twist other) { return twist == other; }

        boolean has(Mechanic mechanic) { return map.mechanic() == mechanic; }
    }

    /** The clock a Gauntlet, high stakes and a map of many isles put on a run, in minutes. */
    static final int GAUNTLET_CLOCK = 12, MANY_ISLES_CLOCK = 18;
    private static final int FEWEST_WILDS = 8, MOST_WILDS = 60, MOST_HALVES = 20;

    /**
     * The Charter's terms as this plan plays them: its contract, its twist and the dials each take something for what they give. How many may be
     * caught is never touched here.
     */
    static CharterRun terms(CharterRun base, Plan plan) {
        double wilds = base.wilds(), clock = base.minuteLimit();
        int halves = base.rarityHalves(), scares = base.wildsPerKnockout(), patience = base.fleeAfterTurns();
        if (plan.contract() == Contract.GAUNTLET) {
            wilds *= 0.5;
            halves += 2;
            clock = shorter(clock, GAUNTLET_CLOCK);
        }
        if (plan.has(Twist.LONGEST_DAY)) {
            wilds *= 0.5;
            halves += 2;
            clock *= 2;
        }
        wilds *= plan.dials().pool() > 0 ? 0.75 : plan.dials().pool() < 0 ? 1.2 : 1;
        if (plan.dials().reach() > 0) clock *= 1.4;
        if (plan.dials().reach() < 0) clock = shorter(clock, MANY_ISLES_CLOCK);
        if (plan.dials().stakes() > 0) {
            halves += 2;
            scares++;
            clock = shorter(clock, GAUNTLET_CLOCK);
        }
        if (plan.dials().stakes() < 0) {
            halves--;
            scares = Math.max(0, scares - 1);
            if (patience > 0) patience += 2;
        }
        return new CharterRun(clamp((int) Math.round(wilds), FEWEST_WILDS, MOST_WILDS), base.catches(), clamp(halves, 1, MOST_HALVES), base.bossPercent(),
                base.scoutCost(), base.scoutLimit(), scares, patience, base.ballLimit(), (int) Math.round(clock), base.evened(), base.unique());
    }

    private static double shorter(double clock, int limit) { return clock == 0 ? limit : Math.min(clock, limit); }

    private static int clamp(int value, int least, int most) { return Math.max(least, Math.min(most, value)); }

    /** The rarity the prize is never below: Rare on a tier I Charter, Epic on a higher one, and one lower for gentle stakes. */
    static Rarity prizeFloor(int charterTier, Dials dials) {
        var floor = ExpeditionHunt.quarryFloor(charterTier);
        return dials.stakes() < 0 ? Rarity.values()[floor.ordinal() - 1] : floor;
    }

    /** How many wilds in a hundred are drawn from their region's habitat. */
    static int habitatShare(Dials dials) { return dials.pool() > 0 ? 90 : dials.pool() < 0 ? 40 : 70; }

    // each part has a stream of its own, so a change to how one is rolled does not change the others on Charters players already hold
    private static Random stream(long seed, int part) { return new Random(seed * 0x9E3779B97F4A7C15L + part * 0x632BE59BD9B4E019L); }

    static AtlasMap map(long seed, String type) {
        var maps = AtlasMaps.of(type);
        if (maps.isEmpty()) throw new IllegalArgumentException("No maps for " + type);
        return maps.get(stream(seed, 1).nextInt(maps.size()));
    }

    static Plan plan(long seed, String type) { return plan(seed, type, Dials.NONE); }

    static Plan plan(long seed, String type, Dials dials) { return plan(seed, map(seed, type), contract(seed, map(seed, type)), null, dials); }

    /** A plan with parts of it chosen: null leaves one to the seed. For the test command as well. */
    static Plan plan(long seed, AtlasMap map, Contract contract, Twist twist, Dials dials) { return plan(seed, map, contract, twist, null, dials); }

    static Plan plan(long seed, AtlasMap map, Contract contract, Twist twist, List<Rumor> found, Dials dials) {
        var asked = contract == null ? contract(seed, map) : contract;
        var turn = twist == null ? twist(seed, map, asked) : twist;
        var rumors = found == null ? rumors(seed, map, asked, turn) : List.copyOf(found);
        return new Plan(seed, map, asked, rumors, turn, dials, ExpeditionLayout.of(seed, map, rumors, dials));
    }

    /** The contract the map is known for, two times in five; any of the others the rest. */
    private static Contract contract(long seed, AtlasMap map) {
        var random = stream(seed, 2);
        if (random.nextInt(5) < 2) return map.contract();
        var others = new ArrayList<>(List.of(Contract.values()));
        others.remove(map.contract());
        return others.get(random.nextInt(others.size()));
    }

    private static final Set<Mechanic> MOVING_BRIDGES = EnumSet.of(Mechanic.PLATES, Mechanic.TIDE, Mechanic.VINES, Mechanic.CHARGE, Mechanic.THORNS,
            Mechanic.LANTERN_PATHS, Mechanic.CRUMBLE, Mechanic.ROCKFALL, Mechanic.SHIFTING_SANDS, Mechanic.HEX_DOORS, Mechanic.SILK, Mechanic.DISSOLVE,
            Mechanic.SIGNALS, Mechanic.SIEGE_GATES, Mechanic.MASTERS, Mechanic.RAINBOW_STAIRS, Mechanic.RIDDLES, Mechanic.BRACKET);
    private static final Set<Mechanic> WEATHER = EnumSet.of(Mechanic.ASHFALL, Mechanic.STORM_FRONT, Mechanic.WHITEOUT, Mechanic.GAS, Mechanic.NIGHTFALL,
            Mechanic.LIGHTS_OUT);

    /** Whether a twist is a rule of its own on this map, and not the map's mechanic over again or in its way. */
    static boolean suits(Twist twist, AtlasMap map, Contract contract) {
        return switch (twist) {
            case GLASS_BRIDGES -> !MOVING_BRIDGES.contains(map.mechanic());
            case RISING_FRONT, WILD_WEATHER -> !WEATHER.contains(map.mechanic());
            case MOONLESS -> !EnumSet.of(Mechanic.WHITEOUT, Mechanic.NIGHTFALL, Mechanic.LIGHTS_OUT).contains(map.mechanic());
            case STAMPEDE -> map.mechanic() != Mechanic.SWARM && contract != Contract.MIGRATION;
            case ECHOES -> map.mechanic() != Mechanic.SEANCE;
            case MIRROR -> map.mechanic() != Mechanic.MIRRORED && contract != Contract.GAUNTLET;
            case SILENT_RUN -> contract == Contract.HUNT || contract == Contract.DEN;                 // the ones with clues to write down
            case LONGEST_DAY -> contract != Contract.GAUNTLET;                                        // whose clock is the point
            case FOG_OF_WAR -> map.mechanic() != Mechanic.AURORA;
        };
    }

    private static Twist twist(long seed, AtlasMap map, Contract contract) {
        var open = List.of(Twist.values()).stream().filter(t -> suits(t, map, contract)).toList();
        return open.get(stream(seed, 3).nextInt(open.size()));
    }

    /** Whether a rumor can happen in this run: each needs something the run has. */
    static boolean suits(Rumor rumor, AtlasMap map, Contract contract, Twist twist) {
        return switch (rumor) {
            case SHRINE -> contract != Contract.GAUNTLET && contract != Contract.MIGRATION;           // where the prize is, is no secret there
            case HIDDEN_ISLE, GLYPH_TRAIL -> map.mechanic() != Mechanic.SIGNALS;                      // whose hidden bridges are the map itself
            case WEATHER_VANE -> !WEATHER.contains(map.mechanic()) && twist != Twist.WILD_WEATHER && twist != Twist.RISING_FRONT;
            case CRYSTAL -> map.mechanic() != Mechanic.GREED_VAULT;                                   // the vault is the same bargain
            default -> true;
        };
    }

    private static List<Rumor> rumors(long seed, AtlasMap map, Contract contract, Twist twist) {
        var random = stream(seed, 4);
        var open = new ArrayList<Rumor>();
        for (var rumor : Rumor.values()) if (suits(rumor, map, contract, twist)) open.add(rumor);
        Collections.shuffle(open, random);
        int count = 2 + random.nextInt(2);
        return open.stream().limit(count).sorted().toList();
    }
}
