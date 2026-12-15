package com.cobbleascend.sim;

import com.cobbleascend.domain.v1.MaterialId;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** What a finished {@link Simulation} adds up to: the pacing, the ledger, the economy and its stability, as JSON and Markdown. */
public final class SimReport {

    /** Materials worth tracking: the four promotions spend. */
    public static final MaterialId[] TRACKED = {MaterialId.RESONANCE_DUST, MaterialId.FACET, MaterialId.ASCENSION_CORE, MaterialId.APEX_SHARD};

    public record Pacing(Archetype archetype, int players, double legendaryReached, double medianFirstLegendary,
                         double mythicReached, double medianFirstMythic) {}

    public record Flow(MaterialId material, long minted, long spent, double lateSinkRatio, long medianHeld) {}

    public final String ledgerProblem;
    public final List<Pacing> pacing = new ArrayList<>();
    public final List<Flow> flows = new ArrayList<>();
    /** Win rate by Threat gap -1..+2 (index 0..3 of the runs at gap -1, 0, +1, +2), Tower runs. */
    public final double[] towerWinByGap = new double[4];
    public final double bothActivitiesLastWeek;
    public final double coresPerApex;
    /** Null when every Field Research state stayed within its rules (or research was off). */
    public final String researchProblem;

    public SimReport(Simulation sim) {
        ledgerProblem = sim.ledger().check(sim.players());
        for (Archetype a : Archetype.values()) {
            List<SimPlayer> group = sim.players().stream().filter(p -> p.archetype == a).toList();
            if (group.isEmpty()) continue;
            pacing.add(new Pacing(a, group.size(),
                    share(group, p -> p.firstLegendaryDay >= 0), median(group, true),
                    share(group, p -> p.firstMythicDay >= 0), median(group, false)));
        }
        int late = Math.max(0, sim.days() - 30);
        for (MaterialId id : TRACKED) {
            long mintedLate = 0, spentLate = 0;
            for (int d = late; d < sim.days(); d++) {
                mintedLate += sim.ledger().mintedOn(d, id);
                spentLate += sim.ledger().spentOn(d, id);
            }
            List<Long> held = new ArrayList<>();
            for (SimPlayer p : sim.players()) held.add(p.wallet.getOrDefault(id, 0L));
            Collections.sort(held);
            flows.add(new Flow(id, sim.ledger().minted(id), sim.ledger().spent(id),
                    mintedLate == 0 ? 1.0 : (double) spentLate / mintedLate, held.isEmpty() ? 0 : held.get(held.size() / 2)));
        }
        long[] runs = new long[5], wins = new long[5];
        for (SimPlayer p : sim.players()) for (int g = 0; g < 5; g++) { runs[g] += p.runsByGap[g]; wins[g] += p.winsByGap[g]; }
        for (int g = 0; g < 4; g++) towerWinByGap[g] = runs[g + 1] == 0 ? Double.NaN : (double) wins[g + 1] / runs[g + 1];
        bothActivitiesLastWeek = share(sim.players(), p -> p.towerLastWeek && p.raidLastWeek)
                / Math.max(1e-9, share(sim.players(), p -> p.towerLastWeek || p.raidLastWeek));
        long apex = sim.ledger().minted(MaterialId.APEX_SHARD);
        coresPerApex = apex == 0 ? Double.NaN : (double) sim.ledger().minted(MaterialId.ASCENSION_CORE) / apex;
        researchProblem = sim.research == null ? null : sim.research.check();
    }

    public Pacing pacing(Archetype a) {
        return pacing.stream().filter(p -> p.archetype() == a).findFirst().orElseThrow();
    }

    public Flow flow(MaterialId id) {
        return flows.stream().filter(f -> f.material() == id).findFirst().orElseThrow();
    }

    private static double share(List<SimPlayer> group, java.util.function.Predicate<SimPlayer> test) {
        return group.isEmpty() ? 0 : (double) group.stream().filter(test).count() / group.size();
    }

    /** Median first day (1-based) among those who got there; NaN if nobody did. */
    private static double median(List<SimPlayer> group, boolean legendary) {
        List<Integer> daysTo = new ArrayList<>();
        for (SimPlayer p : group) {
            int d = legendary ? p.firstLegendaryDay : p.firstMythicDay;
            if (d >= 0) daysTo.add(d + 1);
        }
        if (daysTo.isEmpty()) return Double.NaN;
        Collections.sort(daysTo);
        int n = daysTo.size();
        return n % 2 == 1 ? daysTo.get(n / 2) : (daysTo.get(n / 2 - 1) + daysTo.get(n / 2)) / 2.0;
    }

    public String json() {
        JsonObject root = new JsonObject();
        root.addProperty("ledger", ledgerProblem == null ? "balanced" : ledgerProblem);
        JsonArray p = new JsonArray();
        for (Pacing x : pacing) {
            JsonObject o = new JsonObject();
            o.addProperty("archetype", x.archetype().name());
            o.addProperty("players", x.players());
            o.addProperty("legendaryReached", x.legendaryReached());
            o.addProperty("medianFirstLegendaryDay", x.medianFirstLegendary());
            o.addProperty("mythicReached", x.mythicReached());
            o.addProperty("medianFirstMythicDay", x.medianFirstMythic());
            p.add(o);
        }
        root.add("pacing", p);
        JsonArray f = new JsonArray();
        for (Flow x : flows) {
            JsonObject o = new JsonObject();
            o.addProperty("material", x.material().id());
            o.addProperty("minted", x.minted());
            o.addProperty("spent", x.spent());
            o.addProperty("last30SinkRatio", x.lateSinkRatio());
            o.addProperty("medianHeldAtEnd", x.medianHeld());
            f.add(o);
        }
        root.add("economy", f);
        JsonArray w = new JsonArray();
        for (double v : towerWinByGap) w.add(v);
        root.add("towerWinByGapMinus1To2", w);
        root.addProperty("bothActivitiesLastWeek", bothActivitiesLastWeek);
        root.addProperty("coresPerApex", coresPerApex);
        if (researchProblem != null) root.addProperty("researchProblem", researchProblem);
        return new GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues().create().toJson(root);
    }

    public String markdown(Simulation sim) {
        StringBuilder md = new StringBuilder();
        md.append("# Balance simulation\n\n");
        md.append(String.format(Locale.ROOT, "Seed %d, %d players, %d days. Ledger: **%s**.%n%n", sim.seed(), sim.players().size(), sim.days(),
                ledgerProblem == null ? "balanced" : ledgerProblem));
        md.append("## Pacing (target: Regular first Legendary 8-12 days, first Mythic 14-21)\n\n");
        md.append("| Archetype | Players | Reached Legendary | Median day | Reached Mythic | Median day |\n|---|---|---|---|---|---|\n");
        for (Pacing x : pacing) md.append(String.format(Locale.ROOT, "| %s | %d | %.0f%% | %s | %.0f%% | %s |%n", x.archetype(), x.players(),
                100 * x.legendaryReached(), num(x.medianFirstLegendary()), 100 * x.mythicReached(), num(x.medianFirstMythic())));
        md.append("\n## Economy and stability (last-30-day sink ratio: spent / minted)\n\n");
        md.append("| Material | Minted | Spent | Last 30 days sink | Median held at end |\n|---|---|---|---|---|\n");
        for (Flow x : flows) md.append(String.format(Locale.ROOT, "| %s | %d | %d | %.2f | %d |%n", x.material().id(), x.minted(), x.spent(),
                x.lateSinkRatio(), x.medianHeld()));
        md.append(String.format(Locale.ROOT, "%nTower win rate by Threat gap -1 / 0 / +1 / +2: %s / %s / %s / %s (model: 95 / 85 / 50 / 15%%).%n",
                pct(towerWinByGap[0]), pct(towerWinByGap[1]), pct(towerWinByGap[2]), pct(towerWinByGap[3])));
        md.append(String.format(Locale.ROOT, "Active players doing both Towers and raids in the last week: %s (target over 50%%).%n", pct(bothActivitiesLastWeek)));
        md.append(String.format(Locale.ROOT, "Cores minted per Apex Shard minted: %.2f.%n", coresPerApex));
        if (sim.sinksOn()) {
            var s = sim.sinks;
            int players = Math.max(1, sim.players().size());
            md.append("\n## Sink prototypes (not shipped rules)\n\n");
            long filled = java.util.Arrays.stream(s.filledByTier).sum();
            md.append(String.format(Locale.ROOT, "Professor's Requests: %d filled by %d players (Easy %d, Moderate %d, Hard %d, Expert %d, Master %d; %d weekly).%n",
                    filled, s.reclaimers.size(), s.filledByTier[0], s.filledByTier[1], s.filledByTier[2], s.filledByTier[3], s.filledByTier[4], s.weeklyFilled));
            md.append(String.format(Locale.ROOT, "Paid %d dust (%.1f per player per day), %d research, %d candies; tickets Rare %d, Epic %d, Legendary %d.%n",
                    s.requestDust, (double) s.requestDust / players / sim.days(), s.requestResearch, s.candies, s.ticketsByFloor[2], s.ticketsByFloor[3],
                    s.ticketsByFloor[4]));
            md.append(String.format(Locale.ROOT, "Rerolls: %d, burning %d dust. Final ranks (Field Assistant to Professor's Partner): %s.%n", s.rerolls, s.rerollDust,
                    java.util.Arrays.toString(s.finalRanks)));
            md.append(String.format(Locale.ROOT, "Wager Altar: %d plays by %d players (Bronze %d, Silver %d, Gold %d).%n", s.plays, s.gamblers.size(),
                    s.playsByTier[0], s.playsByTier[1], s.playsByTier[2]));
            md.append(String.format(Locale.ROOT, "Staked per player per day: %.0f dust, %.1f facets, %.2f Cores, %.1f Apex.%n", (double) s.stakedDust / players / sim.days(),
                    (double) s.stakedFacets / players / sim.days(), (double) s.stakedCores / players / sim.days(), (double) s.stakedApex / players / sim.days()));
            md.append(String.format(Locale.ROOT, "Prizes: %d small, %d big, %d jackpots (%.0f%% of the stakes' assumed value back).%n",
                    s.small, s.big, s.jackpots, s.stakeValue == 0 ? 0.0 : 100 * s.prizeValue / s.stakeValue));
        }
        if (sim.researchOn()) research(md, sim);
        return md.toString();
    }

    private static void research(StringBuilder md, Simulation sim) {
        var r = sim.research;
        var s = r.stats;
        int researchers = Math.max(1, r.researchers());
        double perDay = (double) researchers * sim.days();
        md.append("\n## Field Research prototype (docs/FIELD-RESEARCH-DESIGN.md)\n\n");
        md.append(String.format(Locale.ROOT, "%d researchers of %d players. Research checks: **%s**.%n", r.researchers(), sim.players().size(),
                r.check() == null ? "every meter, share and limit held" : r.check()));
        md.append(String.format(Locale.ROOT, "Studies: %d overnight, %d quick, %d Boss Sample analyses; %d raid grants, %d labs; %d points wasted on full shares.%n",
                s.standardStudies, s.quickStudies, s.analyses, s.raidGrants, s.labGrants, s.wasted));
        if (sim.studyLengths())
            md.append(String.format(Locale.ROOT, "Study lengths on: %d Field and %d Overnight studies, **%.1f dust a researcher a day** paid in study fees.%n",
                    s.fieldStudies, s.overnightStudies, s.studyDust / perDay));
        md.append(String.format(Locale.ROOT, "Serums crafted: %d Floor, %d Focus, %d Prime (%.2f a researcher a day).%n", s.crafted[0], s.crafted[1], s.crafted[2],
                (s.crafted[0] + s.crafted[1] + s.crafted[2]) / perDay));
        md.append(String.format(Locale.ROOT, "Spent per researcher per day: %.0f dust, %.2f facets, %.3f Tower Marks; %d Boss Samples used.%n",
                s.dust / perDay, s.facets / perDay, s.marks / perDay, s.samplesSpent));
        for (int level = 2; level <= 4; level++) {
            var days = s.firstDayAtLevel.getOrDefault(level, java.util.List.of());
            var sorted = new ArrayList<>(days);
            Collections.sort(sorted);
            md.append(String.format(Locale.ROOT, "First family at level %d: %.0f%% of researchers, median day %s.%n", level, 100.0 * days.size() / researchers,
                    sorted.isEmpty() ? "never" : String.valueOf(sorted.get(sorted.size() / 2))));
        }
        md.append(String.format(Locale.ROOT, "At the end: %.1f families at level 4 and %.1f raid bosses at 100%% boss research per researcher.%n",
                (double) s.familiesAtLevel4 / researchers, (double) s.bossComplete / researchers));
        md.append(String.format(Locale.ROOT, "Research Beacons: %d lit, %d won (%.3f a researcher a day); they burnt %.0f dust and %.2f facets per researcher per day.%n",
                s.beacons, s.beaconWins, s.beacons / perDay, s.beaconDust / perDay, s.beaconFacets / perDay));
    }

    private static String num(double v) { return Double.isNaN(v) ? "never" : String.format(Locale.ROOT, "%.1f", v); }

    private static String pct(double v) { return Double.isNaN(v) ? "n/a" : String.format(Locale.ROOT, "%.0f%%", 100 * v); }
}
