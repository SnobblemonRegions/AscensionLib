package com.ascensionlib.research;

import com.cobbleascend.domain.v1.BenchStudies;
import com.cobbleascend.domain.v1.FieldResearch;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.ResearchFamilies;
import com.cobbleascend.domain.v1.ResearchLedger;
import com.cobbleascend.domain.v1.Serums;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * What the Research Journal page ({@code research.html}) shows, built from the store's reads. Pure Java (no Minecraft types), so the rules for
 * what a player may see are tested on their own: a family below level 1 is <i>unidentified</i>, so the page names only the species the player
 * researched and hides the rest of the evolution line until the family is identified.
 *
 * <p>The page is read-only. Everything here is information the player already owns; nothing in it is trusted back from the page.
 */
public final class ResearchView {
    /** At most this many families go to the page (the most researched first), to stay well under WebGUI's 32 KB event. */
    public static final int MAX_FAMILIES = 48;

    private ResearchView() {}

    /** One species in a family. {@code species} and {@code name} are empty for a stage the player may not see yet. */
    public record Stage(String species, String name, int points, int cap, String type, int boss) {}

    /**
     * One family's jar. {@code id} is the family id, or {@code "u<n>"} for an unidentified one (its root would name the line). {@code stages}
     * holds each evolution stage's species, earliest first.
     */
    public record Family(String id, String name, int points, int level, boolean known, int toNext, String next, List<List<Stage>> stages) {}

    /** The study on the Bench: species, kind, and its start and end on the server clock. */
    public record Study(String species, String name, String kind, long started, long ends) {}

    /** A serum kind on the rack: crafts used and allowed this period, when the period resets, how many the player holds, and whether its recipe is open. */
    public record Serum(String id, String name, int level, int used, int limit, String period, long resets, long held, boolean open) {}

    public record Armed(String family, String name, String kind) {}

    /** Boss research on a species: percent, the raid catch multiplier it gives, and Boss Samples held. */
    public record Boss(String species, String name, int percent, String multiplier, int samples) {}

    /** The whole page. {@code now} is the server clock, so the page counts down against it rather than the player's own clock. */
    public record Page(long now, int top, int identified, int more, List<Family> families, Study study, List<Serum> serums, List<Armed> armed,
                       int drives, List<Boss> boss, int samples) {}

    /** What the page needs from the server, gathered by {@link ResearchWeb}. {@code typeOf} gives a species' primary type id, or "". */
    public record Inputs(ResearchFamilies.Catalog catalog, ResearchLedger ledger, Map<String, Integer> samples, int drives,
                         Optional<BenchStudies.Study> study, Map<String, Serums.Armed> armed, Map<Serums.Kind, Integer> craftsThisPeriod,
                         Map<MaterialId, Long> held, long now, Function<String, String> typeOf) {}

    public static Page build(Inputs in) {
        var catalog = in.catalog();
        var ledger = in.ledger();
        // every family the player has touched: research points, or a boss researched or sampled
        var touched = new LinkedHashSet<String>();
        for (var species : ledger.speciesPoints().keySet()) catalog.familyOf(species).ifPresent(f -> touched.add(f.id()));
        var order = new ArrayList<>(touched);
        order.sort(Comparator.<String>comparingInt(f -> -ledger.familyPoints(catalog, f)).thenComparing(f -> f));
        var families = new ArrayList<Family>();
        int unknown = 0, identified = 0;
        for (var id : order) {
            int points = ledger.familyPoints(catalog, id);
            if (FieldResearch.levelOf(points) > 0) identified++;
            if (families.size() >= MAX_FAMILIES) continue;
            var family = catalog.family(id).orElseThrow();
            boolean known = FieldResearch.levelOf(points) > 0;
            families.add(family(family, ledger, catalog, known ? id : "u" + (++unknown), known, in.typeOf()));
        }
        Study study = in.study().map(s -> new Study(s.species(), FieldResearchRuntime.display(s.species()),
                s.kind().name().toLowerCase(Locale.ROOT), s.startedMillis(), s.endsMillis())).orElse(null);
        int top = ledger.highestLevel(catalog);
        var serums = new ArrayList<Serum>();
        for (var kind : Serums.Kind.values()) {
            serums.add(new Serum(kind.id, serumName(kind), kind.level, in.craftsThisPeriod().getOrDefault(kind, 0), kind.limit,
                    kind.period.name().toLowerCase(Locale.ROOT), nextReset(kind.period, in.now()), in.held().getOrDefault(kind.material(), 0L),
                    top >= kind.level));
        }
        var armed = new ArrayList<Armed>();
        in.armed().forEach((family, a) -> armed.add(new Armed(family, FieldResearchRuntime.display(family), a.kind().id)));
        var boss = new ArrayList<Boss>();
        var bossSpecies = new java.util.TreeSet<String>(ledger.bossPercent().keySet());
        in.samples().forEach((species, n) -> { if (n > 0) bossSpecies.add(species); });
        for (var species : bossSpecies) {
            int percent = ledger.bossPercentOf(species);
            boss.add(new Boss(species, FieldResearchRuntime.display(species), percent,
                    String.format(Locale.ROOT, "%.2f", FieldResearch.raidCatchMultiplier(percent)), in.samples().getOrDefault(species, 0)));
        }
        boss.sort(Comparator.<Boss>comparingInt(b -> -b.percent()).thenComparing(Boss::species));
        int samples = in.samples().values().stream().mapToInt(Integer::intValue).sum();
        return new Page(in.now(), top, identified, Math.max(0, order.size() - families.size()), families, study, serums, armed, in.drives(), boss, samples);
    }

    private static Family family(ResearchFamilies.Family family, ResearchLedger ledger, ResearchFamilies.Catalog catalog, String id, boolean known,
                                 Function<String, String> typeOf) {
        int points = ledger.familyPoints(catalog, family.id());
        int level = FieldResearch.levelOf(points);
        var stages = new ArrayList<List<Stage>>();
        for (var stage : family.stages()) {
            var row = new ArrayList<Stage>();
            for (var species : stage) {
                int p = ledger.pointsOf(catalog, species);
                boolean visible = known || p > 0;          // an unidentified family shows only the species the player has researched
                row.add(new Stage(visible ? species : "", visible ? FieldResearchRuntime.display(species) : "", p, family.shareOf(species),
                        visible ? typeOf.apply(species) : "", visible ? ledger.bossPercentOf(species) : 0));
            }
            stages.add(row);
        }
        int toNext = level >= FieldResearch.MAX_LEVEL ? 0 : FieldResearch.LEVEL_THRESHOLDS[level] - points;
        return new Family(id, known ? FieldResearchRuntime.display(family.id()) + " family" : "Unidentified family", points, level, known, toNext,
                next(level, toNext), stages);
    }

    /** What the family's next level opens, in the player's words (docs/FIELD-RESEARCH-DESIGN.md, the level table). */
    static String next(int level, int toNext) {
        return switch (level) {
            case 0 -> toNext + (toNext == 1 ? " more point identifies" : " more points identify") + " this family and reveals its line";
            case 1 -> "Level 2 at 40: the Floor Serum recipe, and Floor Serums work on this family";
            case 2 -> "Level 3 at 100: the Focus Serum recipe";
            case 3 -> "Level 4 at 200: the Prime Serum recipe";
            default -> "Fully researched: every serum works on this family";
        };
    }

    static String serumName(Serums.Kind kind) {
        return switch (kind) {
            case FLOOR -> "Floor";
            case FOCUS -> "Focus";
            case PRIME -> "Prime";
        };
    }

    /** When the craft count resets: the next UTC midnight, or the start of the next research week ({@link FieldResearch#utcWeek}). */
    static long nextReset(Serums.Period period, long now) {
        long day = FieldResearch.utcDay(now);
        if (period == Serums.Period.DAY) return (day + 1) * 86_400_000L;
        long week = FieldResearch.utcWeek(now);
        return ((week + 1) * 7 - 3) * 86_400_000L;
    }
}
