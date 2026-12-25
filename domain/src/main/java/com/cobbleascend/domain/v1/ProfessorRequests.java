package com.cobbleascend.domain.v1;

import com.cobbleascend.domain.Rarity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

/**
 * The Professor's Requests at the Reclaimer (docs/PROFESSOR-REQUESTS.md, owner decisions 2026-12-09): a board of requests per player, each asking for
 * Pokemon that meet a few conditions. Handing them in releases them for good and pays dust, Field Research points, Cobblemon candies and, for the hard
 * ones, a capture ticket. Every reward grows with the request's difficulty, which is the sum of its conditions' points. Filled requests raise the
 * player's standing with the professor, and a higher rank is offered harder, better paid requests.
 *
 * <p>Everything here is deterministic: a board slot is generated from a seed (the player, the period, the slot and its reroll count), and a reward is
 * rolled from the turn-in's operation id, so a replayed operation pays the same.
 */
public final class ProfessorRequests {
    private ProfessorRequests() {}

    // ---- periods ---------------------------------------------------------------------------------------------------------------------------------

    public enum Period {
        DAILY("daily"), WEEKLY("weekly");

        public final String id;

        Period(String id) { this.id = id; }

        /** The period number holding this UTC epoch day: the day itself, or the week starting on Monday (1970-01-01 was a Thursday). */
        public long of(long epochDay) { return this == DAILY ? epochDay : Math.floorDiv(epochDay + 3, 7); }

        public static Period fromId(String id) {
            for (var p : values()) if (p.id.equals(id)) return p;
            throw new IllegalArgumentException("Unknown request period " + id);
        }
    }

    // ---- difficulty ------------------------------------------------------------------------------------------------------------------------------

    /** A request's difficulty, from its points: the sum of its conditions' points. */
    public enum Tier {
        EASY("Easy", 0, 2), MODERATE("Moderate", 3, 4), HARD("Hard", 5, 6), EXPERT("Expert", 7, 9), MASTER("Master", 10, 13);

        public final String displayName;
        public final int minPoints, maxPoints;

        Tier(String displayName, int minPoints, int maxPoints) {
            this.displayName = displayName;
            this.minPoints = minPoints;
            this.maxPoints = maxPoints;
        }

        public static Tier of(int points) {
            for (int i = values().length - 1; i >= 0; i--) if (points >= values()[i].minPoints) return values()[i];
            return EASY;
        }
    }

    /** What each condition adds to a request's points. */
    public static final int SPECIES_POINTS = 2, EVOLVED_SPECIES_POINTS = 3, FAMILY_POINTS = 1, NATURE_POINTS = 2, HIDDEN_ABILITY_POINTS = 3,
            BALL_POINTS = 1;
    /** Minimum levels a request may ask for, and their points (index + 1). */
    public static final int[] LEVELS = {20, 35, 50};
    /** Points for a minimum profile rarity, by rarity ordinal (Common asks nothing). */
    private static final int[] RARITY_POINTS = {0, 1, 2, 4, 6, 8};
    /** Highest rarity a generated request asks for. */
    public static final Rarity MAX_ASKED_RARITY = Rarity.EPIC;

    // ---- the request -----------------------------------------------------------------------------------------------------------------------------

    /**
     * One request. Exactly one subject is set: a {@code species}, a {@code family} (any member), or a {@code type} (any Pokemon of it). The other
     * conditions are optional: {@code minLevel} 0, {@code nature} "", {@code ball} "" and {@code minRarity} Common mean "any". Ids are lower-case
     * resource paths ("charmander", "fire", "bold", "dusk_ball").
     */
    public record Request(int count, String species, String family, String type, int minLevel, String nature, boolean hiddenAbility, String ball,
                          Rarity minRarity, int points) {
        public Request {
            if (count < 1 || count > 9) throw new IllegalArgumentException("A request asks for 1 to 9 Pokemon");
            species = clean(species);
            family = clean(family);
            type = clean(type);
            nature = clean(nature);
            ball = clean(ball);
            Objects.requireNonNull(minRarity);
            int subjects = (species.isEmpty() ? 0 : 1) + (family.isEmpty() ? 0 : 1) + (type.isEmpty() ? 0 : 1);
            if (subjects != 1) throw new IllegalArgumentException("A request names exactly one species, family or type");
            if (minLevel < 0 || minLevel > 100) throw new IllegalArgumentException("Bad level");
            if (points < 0) throw new IllegalArgumentException("Bad points");
        }

        public Tier tier() { return Tier.of(points); }

        /** The stored form: one line of {@code key=value} pairs. Never change a key: saved boards hold them. */
        public String encode() {
            return "c=" + count + ";s=" + species + ";f=" + family + ";t=" + type + ";l=" + minLevel + ";n=" + nature + ";h=" + (hiddenAbility ? 1 : 0)
                    + ";b=" + ball + ";r=" + minRarity.id() + ";p=" + points;
        }

        public static Request decode(String text) {
            var map = new LinkedHashMap<String, String>();
            for (var part : text.split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0) map.put(part.substring(0, eq), part.substring(eq + 1));
            }
            return new Request(Integer.parseInt(map.getOrDefault("c", "1")), map.getOrDefault("s", ""), map.getOrDefault("f", ""),
                    map.getOrDefault("t", ""), Integer.parseInt(map.getOrDefault("l", "0")), map.getOrDefault("n", ""), "1".equals(map.get("h")),
                    map.getOrDefault("b", ""), Rarity.fromId(map.getOrDefault("r", "common")), Integer.parseInt(map.getOrDefault("p", "0")));
        }
    }

    private static String clean(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    /** What the server knows about a Pokemon offered for a request. {@code ownCatch}: the player is its original trainer. */
    public record Facts(String species, String family, List<String> types, int level, String nature, boolean hiddenAbility, String ball, Rarity rarity,
                        boolean ownCatch) {
        public Facts {
            species = clean(species);
            family = clean(family);
            types = types.stream().map(ProfessorRequests::clean).toList();
            nature = clean(nature);
            ball = clean(ball);
            Objects.requireNonNull(rarity);
        }
    }

    /** Why this Pokemon does not meet the request, in a few words for the page, or null when it does. */
    public static String unmet(Request r, Facts f) {
        if (!r.species().isEmpty() && !r.species().equals(f.species())) return "not the species asked for";
        if (!r.family().isEmpty() && !r.family().equals(f.family())) return "not of the family asked for";
        if (!r.type().isEmpty() && !f.types().contains(r.type())) return "not of the type asked for";
        if (f.level() < r.minLevel()) return "below level " + r.minLevel();
        if (!r.nature().isEmpty() && !r.nature().equals(f.nature())) return "not the nature asked for";
        if (r.hiddenAbility() && !f.hiddenAbility()) return "no hidden ability";
        if (!r.ball().isEmpty() && !r.ball().equals(f.ball())) return "caught in another ball";
        if (f.rarity().ordinal() < r.minRarity().ordinal()) return "below " + r.minRarity().displayName() + " rarity";
        return null;
    }

    // ---- generating a board ----------------------------------------------------------------------------------------------------------------------

    /** A species a request may ask for: it can be caught in the wild and has a research family. {@code stage} 0 is a family's first stage. */
    public record SpeciesInfo(String id, String family, List<String> types, int stage) {
        public SpeciesInfo {
            id = clean(id);
            family = clean(family);
            types = types.stream().map(ProfessorRequests::clean).toList();
        }
    }

    /** The natures and balls a request may ask for: the common ones, so every condition can be met. */
    public static final List<String> NATURES = List.of("hardy", "lonely", "brave", "adamant", "naughty", "bold", "docile", "relaxed", "impish", "lax",
            "timid", "hasty", "serious", "jolly", "naive", "modest", "mild", "quiet", "bashful", "rash", "calm", "gentle", "sassy", "careful", "quirky");
    public static final List<String> BALLS = List.of("great_ball", "ultra_ball", "quick_ball", "dusk_ball", "net_ball", "nest_ball", "premier_ball",
            "luxury_ball", "heal_ball");

    /** How many daily requests the board holds at this rank. */
    public static int dailySlots(int rank) { return rank >= 4 ? 4 : 3; }

    /** The tier a board slot aims for: daily slots climb from easy to the rank's best; the weekly request is always the rank's best. */
    public static Tier targetTier(Period period, int slot, int rank) {
        Tier best = maxTier(rank);
        if (period == Period.WEEKLY) return best;
        Tier aim = switch (slot) {
            case 0 -> Tier.EASY;
            case 1 -> Tier.MODERATE;
            case 2 -> Tier.HARD;
            default -> Tier.EXPERT;
        };
        if (slot == 2 && best.ordinal() > Tier.HARD.ordinal()) aim = best == Tier.MASTER ? Tier.EXPERT : best;
        if (slot >= 3) aim = best;
        return aim.ordinal() > best.ordinal() ? best : aim;
    }

    /** The seed of one board slot: a reroll changes it. A new seed can still draw the old request, so the store draws again when it does. */
    public static long seed(UUID player, Period period, long periodNumber, int slot, int reroll) {
        return RewardSeed.of("professor-request", player + "|" + period.id + "|" + periodNumber + "|" + slot + "|" + reroll);
    }

    /**
     * Generates a request of the given tier: a subject, then conditions added at random while the points stay inside the tier. A weekly request asks for
     * several Pokemon, and its count is part of its points. {@code pool} must not be empty.
     */
    public static Request generate(long seed, Period period, Tier tier, List<SpeciesInfo> pool) {
        if (pool.isEmpty()) throw new IllegalArgumentException("No species to ask for");
        var random = new Random(seed);
        int count = period == Period.WEEKLY ? 3 + random.nextInt(3) : 1;
        int points = period == Period.WEEKLY ? count - 1 : 0;
        var pick = pool.get(random.nextInt(pool.size()));
        String species = "", family = "", type = "";
        // the subject: a broad one leaves room for conditions; a hard tier may name a species outright
        int subject = random.nextInt(tier.ordinal() >= Tier.HARD.ordinal() ? 3 : 2);
        if (subject == 2 && points + (pick.stage() > 0 ? EVOLVED_SPECIES_POINTS : SPECIES_POINTS) <= tier.maxPoints) {
            species = pick.id();
            points += pick.stage() > 0 ? EVOLVED_SPECIES_POINTS : SPECIES_POINTS;
        } else if (subject == 1 && points + FAMILY_POINTS <= tier.maxPoints) {
            family = pick.family();
            points += FAMILY_POINTS;
        } else {
            type = pick.types().isEmpty() ? "normal" : pick.types().get(random.nextInt(pick.types().size()));
        }
        // daily requests may ask for a second or third Pokemon as a condition
        int minLevel = 0;
        String nature = "", ball = "";
        boolean hidden = false;
        Rarity rarity = Rarity.COMMON;
        var conditions = new ArrayList<>(List.of("count", "level", "nature", "hidden", "ball", "rarity"));
        Collections.shuffle(conditions, random);
        for (int round = 0; round < 3 && points < tier.minPoints; round++) {
            for (var condition : conditions) {
                if (points >= tier.minPoints) break;
                int room = tier.maxPoints - points;
                switch (condition) {
                    case "count" -> {
                        if (period == Period.DAILY && count < 3 && room >= 1) { count++; points++; }
                    }
                    case "level" -> {
                        int step = minLevel == 0 ? 0 : indexOf(minLevel) + 1;
                        if (step < LEVELS.length && room >= 1) { minLevel = LEVELS[step]; points++; }
                    }
                    case "nature" -> {
                        if (nature.isEmpty() && room >= NATURE_POINTS) { nature = NATURES.get(random.nextInt(NATURES.size())); points += NATURE_POINTS; }
                    }
                    case "hidden" -> {
                        if (!hidden && room >= HIDDEN_ABILITY_POINTS) { hidden = true; points += HIDDEN_ABILITY_POINTS; }
                    }
                    case "ball" -> {
                        if (ball.isEmpty() && room >= BALL_POINTS) { ball = BALLS.get(random.nextInt(BALLS.size())); points += BALL_POINTS; }
                    }
                    case "rarity" -> {
                        if (rarity.ordinal() < MAX_ASKED_RARITY.ordinal()) {
                            var next = Rarity.values()[rarity.ordinal() + 1];
                            int add = RARITY_POINTS[next.ordinal()] - RARITY_POINTS[rarity.ordinal()];
                            if (add <= room) { rarity = next; points += add; }
                        }
                    }
                    default -> throw new IllegalStateException(condition);
                }
            }
        }
        return new Request(count, species, family, type, minLevel, nature, hidden, ball, rarity, points);
    }

    private static int indexOf(int level) {
        for (int i = 0; i < LEVELS.length; i++) if (LEVELS[i] == level) return i;
        return -1;
    }

    // ---- rewards ---------------------------------------------------------------------------------------------------------------------------------

    /** Cobblemon's candies by their item path. */
    public static final String XS = "exp_candy_xs", S = "exp_candy_s", M = "exp_candy_m", L = "exp_candy_l", XL = "exp_candy_xl", RARE = "rare_candy";

    /** One candy bundle a reward may roll: the candy and how many. */
    public record Candy(String item, int count) {}

    /** A tier's fixed rewards and its candy and ticket rolls. {@code ticketPercent} of a {@code ticket} floor, else none. */
    private record Table(long dust, int research, int candyRolls, List<Candy> candies, Rarity ticket, int ticketPercent, Rarity bonusTicket,
                         int bonusPercent) {}

    private static final Map<Tier, Table> TABLE = Map.of(
            Tier.EASY, new Table(25, 4, 1, List.of(new Candy(XS, 3), new Candy(S, 2)), null, 0, null, 0),
            Tier.MODERATE, new Table(60, 8, 1, List.of(new Candy(S, 3), new Candy(M, 2)), null, 0, null, 0),
            Tier.HARD, new Table(120, 15, 2, List.of(new Candy(M, 2), new Candy(L, 1)), Rarity.RARE, 20, null, 0),
            Tier.EXPERT, new Table(240, 25, 2, List.of(new Candy(L, 2), new Candy(XL, 1)), Rarity.RARE, 100, null, 0),
            Tier.MASTER, new Table(480, 40, 2, List.of(new Candy(XL, 2), new Candy(RARE, 1)), Rarity.EPIC, 100, Rarity.LEGENDARY, 5));
    /** A weekly request pays this many times its tier's dust and research, and rolls one more candy. */
    public static final int WEEKLY_MULTIPLIER = 2;

    /** What a filled request pays. Tickets are floors ({@link Rarity#RARE} and up); candies are item paths with counts. */
    public record Reward(long dust, int research, List<Rarity> tickets, List<Candy> candies) {}

    /** What a request of this tier pays at most, for the page: the fixed dust and research, the candy pool, and the ticket chance. */
    public record Preview(long dust, int research, int candyRolls, List<Candy> candies, Rarity ticket, int ticketPercent, Rarity bonusTicket,
                          int bonusPercent) {}

    public static Preview preview(Tier tier, Period period) {
        var t = TABLE.get(tier);
        int m = period == Period.WEEKLY ? WEEKLY_MULTIPLIER : 1;
        return new Preview(t.dust() * m, t.research() * m, t.candyRolls() + (m - 1), t.candies(), t.ticket(), t.ticketPercent(), t.bonusTicket(),
                t.bonusPercent());
    }

    /**
     * What filling this request pays. Pokemon the player did not catch count half (owner decision 2, 2026-12-09): dust and research are scaled by
     * {@code (own + traded / 2) / count}, and the candies and the ticket need at least half of the Pokemon caught by the player. Seeded from the
     * operation, so a replay pays the same.
     */
    public static Reward reward(Request request, Period period, int own, int traded, String operation, UUID player) {
        if (own < 0 || traded < 0 || own + traded != request.count()) throw new IllegalArgumentException("The handed-in Pokemon must fill the request");
        var t = TABLE.get(request.tier());
        int m = period == Period.WEEKLY ? WEEKLY_MULTIPLIER : 1;
        // scaled in halves: (2 * own + traded) / (2 * count)
        long dust = t.dust() * m * (2L * own + traded) / (2L * request.count());
        int research = (int) ((long) t.research() * m * (2L * own + traded) / (2L * request.count()));
        var random = new Random(RewardSeed.of("professor-reward", operation, player, request.encode()));
        var candies = new ArrayList<Candy>();
        var tickets = new ArrayList<Rarity>();
        boolean full = 2 * own >= request.count();
        int rolls = t.candyRolls() + (m - 1);
        for (int i = 0; i < rolls; i++) {
            var c = t.candies().get(random.nextInt(t.candies().size()));
            if (full) candies.add(c);
        }
        if (t.ticket() != null) {
            boolean won = random.nextInt(100) < t.ticketPercent();
            boolean bonus = t.bonusTicket() != null && random.nextInt(100) < t.bonusPercent();
            if (full && won) tickets.add(bonus ? t.bonusTicket() : t.ticket());
        }
        return new Reward(Math.max(1, dust), Math.max(1, research), List.copyOf(tickets), merge(candies));
    }

    private static List<Candy> merge(List<Candy> candies) {
        var counts = new LinkedHashMap<String, Integer>();
        for (var c : candies) counts.merge(c.item(), c.count(), Integer::sum);
        var out = new ArrayList<Candy>();
        counts.forEach((item, count) -> out.add(new Candy(item, count)));
        return List.copyOf(out);
    }

    // ---- standing with the professor -------------------------------------------------------------------------------------------------------------

    /** Standing points needed for each rank, and the ranks' names. */
    public static final int[] RANK_POINTS = {0, 25, 90, 250, 600, 1400};
    public static final List<String> RANK_NAMES = List.of("Field Assistant", "Research Aide", "Junior Researcher", "Researcher", "Senior Researcher",
            "Professor's Partner");

    public static int rankOf(long standing) {
        for (int i = RANK_POINTS.length - 1; i >= 0; i--) if (standing >= RANK_POINTS[i]) return i;
        return 0;
    }

    /** The hardest tier the professor offers at this rank. */
    public static Tier maxTier(int rank) {
        return switch (Math.max(0, rank)) {
            case 0 -> Tier.MODERATE;
            case 1 -> Tier.HARD;
            case 2 -> Tier.EXPERT;
            default -> Tier.MASTER;
        };
    }

    /** Standing a filled request earns: its points plus one, twice for a weekly request. */
    public static int standing(Request request, Period period) {
        return (request.points() + 1) * (period == Period.WEEKLY ? WEEKLY_MULTIPLIER : 1);
    }

    // ---- rerolling -------------------------------------------------------------------------------------------------------------------------------

    /** Dust to swap a request for another: doubling with each reroll this period, the board's sink. */
    public static long rerollCost(Period period, int rerollsThisPeriod) {
        long base = period == Period.WEEKLY ? 400 : 100;
        return base << Math.min(Math.max(0, rerollsThisPeriod), 6);
    }
}
