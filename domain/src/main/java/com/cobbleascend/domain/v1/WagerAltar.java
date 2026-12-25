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
 * <p>A small wish pays back a random amount of Resonance Dust (always less than a Bronze stake on average, so the altar stays a sink). Bigger wishes pay
 * things the economy is not already flooded with: capture-floor tickets, Respec items, Cobblemon's rarest consumables (Rare Candies, Ability Capsules and
 * Patches, a Master Ball as a great wish) and CobbleDollars. Never Cores, Apex Shards or Unique items. The balance sim (docs/BALANCE-SIM.md) sized the stakes and the odds: with 40 percent of players gambling, the late-game sink ratio is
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

    public enum Kind { MATERIAL, CAPTURE_TICKET, COBBLEDOLLARS, ITEM }

    /**
     * One prize: a wallet material (Scouters, Respec items), a capture-floor ticket of a rarity, or an amount of CobbleDollars. The unused fields are
     * null or zero.
     */
    public record Prize(Kind kind, MaterialId material, long amount, Rarity floor, int cobbleDollars, String item) {
        static Prize material(MaterialId material, long amount) { return new Prize(Kind.MATERIAL, material, amount, null, 0, null); }
        static Prize ticket(Rarity floor) { return new Prize(Kind.CAPTURE_TICKET, null, 1, floor, 0, null); }
        static Prize cobbleDollars(int amount) { return new Prize(Kind.COBBLEDOLLARS, null, 0, null, amount, null); }
        /** {@code count} of a Cobblemon item by its path ({@code cobblemon:<item>}). */
        static Prize item(String item, int count) { return new Prize(Kind.ITEM, null, count, null, 0, item); }
    }

    /** What one play paid: its class and prizes (empty for {@link PrizeClass#NOTHING}). */
    public record Outcome(Tier tier, PrizeClass prizeClass, List<Prize> prizes) {
        public Outcome { prizes = List.copyOf(prizes); }
    }

    /** Odds of each class in thousandths of a play: jackpot 0.2 percent, big 4, small 30, nothing 65.8. */
    public static final int JACKPOT_PERMILLE = 2, BIG_PERMILLE = 40, SMALL_PERMILLE = 300;

    /** Smallest and largest CobbleDollars a single prize may pay (the owner's 0-2,500 range). */
    public static final int MAX_COBBLEDOLLARS = 2_500;

    /** The Cobblemon items the altar pays, by their path under {@code cobblemon:}. */
    public static final String RARE_CANDY = "rare_candy", ABILITY_CAPSULE = "ability_capsule", ABILITY_PATCH = "ability_patch", MASTER_BALL = "master_ball";

    /** One way a class can pay: a weight among its alternatives, a recipe that draws the prizes, and whether it pays CobbleDollars and nothing else. */
    private record Option(int weight, Function<Random, List<Prize>> prizes, boolean onlyCobbleDollars, String label, String labelWithoutCobbleDollars) {}

    private static final Map<Tier, Map<PrizeClass, List<Option>>> TABLE = new EnumMap<>(Tier.class);

    static {
        TABLE.put(Tier.BRONZE, table(
                List.of(dust(500, 3_000)),
                List.of(ticket(Rarity.RARE), item(RARE_CANDY, 3), item(ABILITY_CAPSULE, 1)),
                List.of(ticketAndCd(Rarity.EPIC, 750, 1_500), item(MASTER_BALL, 1))));
        TABLE.put(Tier.SILVER, table(
                List.of(dust(800, 5_000)),
                List.of(ticket(Rarity.EPIC), item(ABILITY_PATCH, 1), item(RARE_CANDY, 5)),
                List.of(ticketAndCd(Rarity.LEGENDARY, 1_000, 2_000), item(MASTER_BALL, 1))));
        TABLE.put(Tier.GOLD, table(
                List.of(dust(2_000, 10_000)),
                List.of(ticket(Rarity.LEGENDARY), material(MaterialId.UNIQUE_RESPEC, 1), items(ABILITY_PATCH, 1, RARE_CANDY, 10)),
                List.of(ticketAndCd(Rarity.LEGENDARY, 1_250, MAX_COBBLEDOLLARS), itemAndTicket(MASTER_BALL, Rarity.LEGENDARY))));
    }

    private WagerAltar() {}

    /**
     * Rolls one play. The class comes first, then which alternative of that class, then any CobbleDollars amount, all from one seeded stream, so the same
     * (play, player, tier) always gives the same outcome.
     */
    public static Outcome roll(String playId, UUID player, Tier tier) { return roll(playId, player, tier, true); }

    /**
     * {@link #roll(String, UUID, Tier)} on a server with or without CobbleDollars. Without it, a CobbleDollars-only alternative is off the table (the
     * class's other alternatives share its weight) and a ticket that comes with CobbleDollars comes alone; the odds of each class do not change.
     */
    public static Outcome roll(String playId, UUID player, Tier tier, boolean cobbleDollars) { return roll(playId, player, tier, cobbleDollars, false); }

    /** A great wish's chance in a thousand, doubled while Jirachi is awake ({@link WishingHour}). */
    public static int jackpotPermille(boolean awake) { return JACKPOT_PERMILLE * (awake ? WishingHour.ODDS_FACTOR : 1); }

    /** A bright wish's chance in a thousand, doubled while Jirachi is awake. */
    public static int bigPermille(boolean awake) { return BIG_PERMILLE * (awake ? WishingHour.ODDS_FACTOR : 1); }

    /**
     * {@link #roll(String, UUID, Tier, boolean)} while Jirachi is {@code awake} or not: awake, the great and bright classes are twice as likely, at the expense of
     * the lost wishes (the small class keeps its share). The prizes inside a class are unchanged.
     */
    public static Outcome roll(String playId, UUID player, Tier tier, boolean cobbleDollars, boolean awake) {
        var random = new Random(RewardSeed.of("wager-altar", playId, player, tier));
        int draw = random.nextInt(1000);
        int jackpot = jackpotPermille(awake), big = bigPermille(awake);
        PrizeClass prizeClass = draw < jackpot ? PrizeClass.JACKPOT
                : draw < jackpot + big ? PrizeClass.BIG
                : draw < jackpot + big + SMALL_PERMILLE ? PrizeClass.SMALL : PrizeClass.NOTHING;
        if (prizeClass == PrizeClass.NOTHING) return new Outcome(tier, prizeClass, List.of());
        var options = TABLE.get(tier).get(prizeClass).stream().filter(o -> cobbleDollars || !o.onlyCobbleDollars()).toList();
        int total = 0;
        for (var option : options) total += option.weight();
        int pick = random.nextInt(total);
        for (var option : options) {
            pick -= option.weight();
            if (pick < 0) {
                var prizes = option.prizes().apply(random);
                return new Outcome(tier, prizeClass, cobbleDollars ? prizes : prizes.stream().filter(p -> p.kind() != Kind.COBBLEDOLLARS).toList());
            }
        }
        throw new IllegalStateException("unreachable");
    }

    /**
     * How many CobbleDollars a ranged prize pays, drawn from the play's own seeded stream, always within {@code min} to {@code max} inclusive. The range
     * leans low: the smaller of two uniform draws, so a prize averages about a third of the way up (467 for a 300-800 range, not 550) and the top of the
     * range is possible but rare. The altar is a sink, so the average prize is kept cheap; this is the knob that sets how much CobbleDollars it mints.
     */
    static int cobbleDollarsIn(Random random, int min, int max) { return leanLow(random, min, max); }

    /** A ranged amount that leans low: the smaller of two uniform draws in {@code min} to {@code max} inclusive (a small wish's dust uses it too). */
    static int leanLow(Random random, int min, int max) {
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

    private static Option dust(int min, int max) {
        String label = String.format(java.util.Locale.ROOT, "%,d-%,d Resonance Dust", min, max);
        return new Option(1, random -> List.of(Prize.material(MaterialId.RESONANCE_DUST, leanLow(random, min, max))), false, label, label);
    }

    private static Option item(String item, int count) {
        String label = itemLabel(item, count);
        return new Option(1, random -> List.of(Prize.item(item, count)), false, label, label);
    }

    private static Option items(String first, int firstCount, String second, int secondCount) {
        String label = itemLabel(first, firstCount) + " and " + itemLabel(second, secondCount);
        return new Option(1, random -> List.of(Prize.item(first, firstCount), Prize.item(second, secondCount)), false, label, label);
    }

    private static Option itemAndTicket(String item, Rarity floor) {
        String label = itemLabel(item, 1) + " and " + ticketName(floor);
        return new Option(1, random -> List.of(Prize.item(item, 1), Prize.ticket(floor)), false, label, label);
    }

    /** A Cobblemon item's name: "Master Ball", "Rare Candies" for more than one. */
    public static String itemName(String item, long count) {
        if (item.equals(RARE_CANDY)) return count == 1 ? "Rare Candy" : "Rare Candies";
        var out = new StringBuilder();
        for (String word : item.split("_")) out.append(out.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        return out + (count == 1 ? "" : "s");
    }

    private static String itemLabel(String item, int count) {
        return count == 1 ? article(itemName(item, 1)) : count + " " + itemName(item, count);
    }

    /** "a Master Ball", "an Ability Patch". */
    public static String article(String name) {
        return ("AEIOU".indexOf(Character.toUpperCase(name.charAt(0))) >= 0 ? "an " : "a ") + name;
    }

    private static Option material(MaterialId id, long amount) {
        String name = amount + " " + CurrencyItems.spec(id).name() + (amount == 1 || CurrencyItems.spec(id).name().endsWith("s") ? "" : "s");
        String label = amount == 1 ? article(CurrencyItems.spec(id).name()) : name;
        return new Option(1, random -> List.of(Prize.material(id, amount)), false, label, label);
    }

    private static Option ticket(Rarity floor) {
        String label = ticketName(floor);
        return new Option(1, random -> List.of(Prize.ticket(floor)), false, label, label);
    }

    private static Option cd(int min, int max) {
        return new Option(1, random -> List.of(Prize.cobbleDollars(cobbleDollarsIn(random, min, max))), true, cdRange(min, max), "");
    }

    private static Option ticketAndCd(Rarity floor, int min, int max) {
        return new Option(1, random -> List.of(Prize.ticket(floor), Prize.cobbleDollars(cobbleDollarsIn(random, min, max))), false,
                ticketName(floor) + " and " + cdRange(min, max), ticketName(floor));
    }

    /** What a capture-floor ticket is called on the page and the item. */
    public static String ticketName(Rarity floor) {
        String r = floor.displayName();                                          // the name players see: Awakened, not Legendary
        return ("AEIOU".indexOf(r.charAt(0)) >= 0 ? "an " : "a ") + r + " Capture Ticket";
    }

    private static String cdRange(int min, int max) { return String.format(java.util.Locale.ROOT, "%,d-%,d CobbleDollars", min, max); }

    /** What each alternative of a tier's class pays, in the order {@link #roll} weighs them (equal weights), for the page that lists the odds. */
    public static List<String> preview(Tier tier, PrizeClass prizeClass, boolean cobbleDollars) {
        if (prizeClass == PrizeClass.NOTHING) return List.of();
        var out = new java.util.ArrayList<String>();
        for (var option : TABLE.get(tier).get(prizeClass)) {
            if (cobbleDollars) out.add(option.label());
            else if (!option.onlyCobbleDollars()) out.add(option.labelWithoutCobbleDollars());
        }
        return out;
    }
}
