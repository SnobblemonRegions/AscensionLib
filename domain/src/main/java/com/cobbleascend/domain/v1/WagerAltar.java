package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rarity;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Wager Altar's rules (docs/RECLAIMER-AND-ALTAR.md): three stake tiers, each a bundle on its own materials so one cannot starve another, a seeded roll
 * that lands in one prize class, and the prizes of that class. Pure: it spends and grants nothing; a caller turns the {@link Outcome} into one store
 * transaction. The roll is seeded from the play id and the player, so a retried play recomputes the same outcome.
 *
 * <p>Prizes are things the economy is not already flooded with: Scouters, Respec items, capture-floor tickets and CobbleDollars. Never Cores, Apex Shards
 * or Unique items. The balance sim (docs/BALANCE-SIM.md) sized the stakes and the odds: with 40 percent of players gambling, the late-game sink ratio is
 * about 0.4 on dust, facets, Cores and Apex Shards, and nobody's pacing changes.
 */
public final class WagerAltar {
    /** A stake tier and what one play of it costs. */
    public enum Tier {
        BRONZE(Map.of(MaterialId.RESONANCE_DUST, 2_000L)),
        SILVER(Map.of(MaterialId.RESONANCE_DUST, 3_000L, MaterialId.FACET, 150L)),
        GOLD(Map.of(MaterialId.ASCENSION_CORE, 30L, MaterialId.APEX_SHARD, 60L));

        private final Map<MaterialId, Long> stake;

        Tier(Map<MaterialId, Long> stake) {
            var copy = new EnumMap<MaterialId, Long>(MaterialId.class);
            copy.putAll(stake);
            this.stake = Collections.unmodifiableMap(copy);
        }

        public Map<MaterialId, Long> stake() { return stake; }
    }

    /** Which prize group a play landed in. */
    public enum PrizeClass { NOTHING, SMALL, BIG, JACKPOT }

    public enum Kind { MATERIAL, CAPTURE_TICKET, COBBLEDOLLARS }

    /**
     * One prize: a wallet material (Scouters, Respec items), a capture-floor ticket of a rarity, or an amount of CobbleDollars. The unused fields are
     * null or zero.
     */
    public record Prize(Kind kind, MaterialId material, long amount, Rarity floor, int cobbleDollars) {
        static Prize material(MaterialId material, long amount) { return new Prize(Kind.MATERIAL, material, amount, null, 0); }
        static Prize ticket(Rarity floor) { return new Prize(Kind.CAPTURE_TICKET, null, 1, floor, 0); }
        static Prize cobbleDollars(int amount) { return new Prize(Kind.COBBLEDOLLARS, null, 0, null, amount); }
    }

    /** What one play paid: its class and prizes (empty for {@link PrizeClass#NOTHING}). */
    public record Outcome(Tier tier, PrizeClass prizeClass, List<Prize> prizes) {
        public Outcome { prizes = List.copyOf(prizes); }
    }

    /** Odds of each class in thousandths of a play: jackpot 0.2 percent, big 4, small 30, nothing 65.8. */
    public static final int JACKPOT_PERMILLE = 2, BIG_PERMILLE = 40, SMALL_PERMILLE = 300;

    /** Smallest and largest CobbleDollars a single prize may pay (the owner's 0-2,500 range). */
    public static final int MAX_COBBLEDOLLARS = 2_500;

    /** One way a class can pay: a weight among its alternatives and a recipe that draws the prizes. */
    private record Option(int weight, Function<Random, List<Prize>> prizes) {}

    private static final Map<Tier, Map<PrizeClass, List<Option>>> TABLE = new EnumMap<>(Tier.class);

    static {
        TABLE.put(Tier.BRONZE, table(
                List.of(scouters(3), cd(100, 400)),
                List.of(ticket(Rarity.RARE)),
                List.of(ticketAndCd(Rarity.EPIC, 750, 1_500))));
        TABLE.put(Tier.SILVER, table(
                List.of(scouters(5), cd(300, 800)),
                List.of(ticket(Rarity.EPIC)),
                List.of(ticketAndCd(Rarity.LEGENDARY, 1_000, 2_000))));
        TABLE.put(Tier.GOLD, table(
                List.of(material(MaterialId.RANK_RESPEC, 1), cd(600, 1_200)),
                List.of(material(MaterialId.UNIQUE_RESPEC, 1), ticket(Rarity.LEGENDARY)),
                List.of(ticketAndCd(Rarity.LEGENDARY, 1_250, MAX_COBBLEDOLLARS))));
    }

    private WagerAltar() {}

    /**
     * Rolls one play. The class comes first, then which alternative of that class, then any CobbleDollars amount, all from one seeded stream, so the same
     * (play, player, tier) always gives the same outcome.
     */
    public static Outcome roll(String playId, UUID player, Tier tier) {
        var random = new Random(RewardSeed.of("wager-altar", playId, player, tier));
        int draw = random.nextInt(1000);
        PrizeClass prizeClass = draw < JACKPOT_PERMILLE ? PrizeClass.JACKPOT
                : draw < JACKPOT_PERMILLE + BIG_PERMILLE ? PrizeClass.BIG
                : draw < JACKPOT_PERMILLE + BIG_PERMILLE + SMALL_PERMILLE ? PrizeClass.SMALL : PrizeClass.NOTHING;
        if (prizeClass == PrizeClass.NOTHING) return new Outcome(tier, prizeClass, List.of());
        var options = TABLE.get(tier).get(prizeClass);
        int total = 0;
        for (var option : options) total += option.weight();
        int pick = random.nextInt(total);
        for (var option : options) {
            pick -= option.weight();
            if (pick < 0) return new Outcome(tier, prizeClass, option.prizes().apply(random));
        }
        throw new IllegalStateException("unreachable");
    }

    /**
     * How many CobbleDollars a ranged prize pays, drawn from the play's own seeded stream, always within {@code min} to {@code max} inclusive. The range
     * leans low: the smaller of two uniform draws, so a prize averages about a third of the way up (467 for a 300-800 range, not 550) and the top of the
     * range is possible but rare. The altar is a sink, so the average prize is kept cheap; this is the knob that sets how much CobbleDollars it mints.
     */
    static int cobbleDollarsIn(Random random, int min, int max) {
        if (min > max) throw new IllegalArgumentException("min is above max");
        int span = max - min + 1;
        return min + Math.min(random.nextInt(span), random.nextInt(span));
    }

    // ---- table building ----------------------------------------------------------------------------------------------------------------

    private static Map<PrizeClass, List<Option>> table(List<Option> small, List<Option> big, List<Option> jackpot) {
        var map = new EnumMap<PrizeClass, List<Option>>(PrizeClass.class);
        map.put(PrizeClass.SMALL, small);
        map.put(PrizeClass.BIG, big);
        map.put(PrizeClass.JACKPOT, jackpot);
        return map;
    }

    private static Option scouters(int count) { return material(MaterialId.SCOUTER, count); }

    private static Option material(MaterialId id, long amount) { return new Option(1, random -> List.of(Prize.material(id, amount))); }

    private static Option ticket(Rarity floor) { return new Option(1, random -> List.of(Prize.ticket(floor))); }

    private static Option cd(int min, int max) { return new Option(1, random -> List.of(Prize.cobbleDollars(cobbleDollarsIn(random, min, max)))); }

    private static Option ticketAndCd(Rarity floor, int min, int max) {
        return new Option(1, random -> List.of(Prize.ticket(floor), Prize.cobbleDollars(cobbleDollarsIn(random, min, max))));
    }
}
