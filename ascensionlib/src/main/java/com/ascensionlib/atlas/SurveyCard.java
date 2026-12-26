package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasDirector.Dials;
import com.ascensionlib.atlas.AtlasDirector.Plan;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import com.cobbleascend.domain.v1.CharterModifier;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CharterRun;
import java.util.ArrayList;
import java.util.List;

/**
 * What a player may know of a Charter's map before the portal opens: the chart of the Atlas page.
 *
 * <p>Threat model: this is all of a plan that ever reaches a client, so whatever it leaves out cannot be read by a modified one. Left out are the
 * rumors not yet read (only how many there are), every isle behind a secret bridge until the rumor that tells of it is read, where the prize is
 * and what it is. The three regions and their habitats are the same on every copy of a map, so they are shown and never sold.
 */
record SurveyCard(String map, String shape, int isles, List<Region> regions, String contract, String contractLine, String twist, String twistLine,
                  List<Fact> rumors, int unread, String prize, String prizeFloor, int wilds, int catches, String rarity, List<Danger> face, Dials dials,
                  List<Isle> chart, List<Link> links) {
    /** {@code habitat} is its label, {@code key} its name in lower case, which the page has a picture for. */
    record Region(String name, String habitat, String key, String line) {}

    record Fact(String name, String line) {}

    /** One thing the run takes: {@code name} in a few words, {@code line} in full. {@code level} is the level of the modifier it comes from. */
    record Danger(String name, String line, int level) {}

    /** The level of what a corruption costs, and of a limit that comes from the map or a dial instead of a modifier. */
    static final int CORRUPTED = 0, UNLEVELLED = -1;

    /** {@code kind} is camp, finale, landmark, wild or hidden; {@code region} 0 to 2. */
    record Isle(int x, int z, int region, String kind) {}

    /** A bridge between two isles. */
    record Link(int x, int z, int toX, int toZ) {}

    /** The rumors every Charter shows from the start. */
    static final int FREE = 1;

    /** Which rumors are read once {@code bought} of them were paid for. */
    static List<Rumor> read(Plan plan, int bought) { return plan.rumors().subList(0, Math.min(plan.rumors().size(), FREE + Math.max(0, bought))); }

    static int unread(Plan plan, int bought) { return plan.rumors().size() - read(plan, bought).size(); }

    static SurveyCard of(Plan plan, CharterRun charter, List<CharterModifier> held, int charterTier, int bought) {
        var layout = plan.layout();
        var read = read(plan, bought);
        var unseen = new ArrayList<ExpeditionLayout.Cell>();
        for (var secret : layout.secrets()) if (secret.rumor() == null || !read.contains(secret.rumor())) unseen.add(secret.bridge().to());
        var finale = layout.finale(plan.type());
        var chart = new ArrayList<Isle>();
        for (var isle : layout.islands()) {
            if (unseen.contains(isle.cell())) continue;
            chart.add(new Isle(isle.cell().x(), isle.cell().z(), isle.region(), isle.camp() ? "camp" : isle.equals(finale) ? "finale"
                    : layout.secret(isle.cell()) ? "hidden" : isle.wild() ? "wild" : "landmark"));
        }
        var links = new ArrayList<Link>();
        for (var bridge : layout.bridges())
            links.add(new Link(bridge.from().x(), bridge.from().z(), bridge.to().x(), bridge.to().z()));
        var regions = plan.map().regions().stream()
                .map(r -> new Region(r.name(), r.habitat().label, r.habitat().name().toLowerCase(java.util.Locale.ROOT), r.habitat().line)).toList();
        var terms = AtlasDirector.terms(charter, plan);
        return new SurveyCard(plan.map().name(), plan.map().shape().label, chart.size(), regions, plan.contract().label, plan.contract().line,
                plan.twist().label, plan.twist().line, read.stream().map(r -> new Fact(r.label, r.line)).toList(), unread(plan, bought),
                plan.contract().prize, AtlasDirector.prizeFloor(charterTier, plan.dials()).displayName() + " or better",
                terms.wilds(), terms.catches(), "+" + CharterRules.halves(terms.rarityHalves()), face(terms, held), plan.dials(), List.copyOf(chart),
                List.copyOf(links));
    }

    /** The most dangers a run can have, and the longest name the page has room for: two in a row. */
    static final int MOST_DANGERS = 7, NAME_ROOM = 22;

    /** What the run takes, a corruption's cost first; {@link ExpeditionRun#costs} says it on arrival. */
    static List<Danger> face(CharterRun terms, List<CharterModifier> held) {
        var out = new ArrayList<Danger>();
        if (terms.unique() != null) out.add(switch (terms.unique()) {
            case ONE_THROW -> new Danger("Only 1 ball a wild", "One ball for each wild.", CORRUPTED);
            case LONE_HUNTER -> new Danger("Only your lead fights", "Only your first Pokemon fights.", CORRUPTED);
            case ALL_OR_NOTHING -> new Danger("A wipe loses it all", "A wipe loses every catch.", CORRUPTED);
            case HUNTED -> new Danger("A boss hunts you", "A boss hunts you.", CORRUPTED);
        });
        if (terms.evened()) out.add(new Danger("Level cap, no traits",
                "Your Pokemon fight without traits or stars, and no higher than the wild's level.", CORRUPTED));
        if (terms.minuteLimit() > 0) out.add(new Danger(terms.minuteLimit() + " minute limit", "The run ends after " + terms.minuteLimit() + " minutes.",
                level(held, "short_night")));
        if (terms.ballLimit() > 0) out.add(new Danger("Only " + terms.ballLimit() + " balls", "You can throw " + terms.ballLimit() + " balls in all.",
                level(held, "few_balls")));
        if (terms.fleeAfterTurns() > 0) out.add(new Danger("Flee after " + terms.fleeAfterTurns() + " turns",
                "Wilds flee after " + terms.fleeAfterTurns() + " turns.", level(held, "skittish")));
        if (terms.wildsPerKnockout() > 0) out.add(new Danger("KO/miss scares " + terms.wildsPerKnockout(),
                "Knockouts and misses scare " + terms.wildsPerKnockout() + " away.", level(held, "spooked")));
        if (terms.scoutLimit() == 0) out.add(new Danger("No Scouters", "Scouters do not work.", level(held, "blind")));
        else if (terms.scoutLimit() > 0) out.add(new Danger("Only " + terms.scoutLimit() + " scouts", "You can scout " + terms.scoutLimit() + " wilds.",
                level(held, "blind")));
        else if (terms.scoutCost() > 1) out.add(new Danger("Scouting costs " + terms.scoutCost() + "x", "Each scouting uses " + terms.scoutCost() + " Scouters.",
                level(held, "blind")));
        return out;
    }

    private static int level(List<CharterModifier> held, String id) {
        for (var modifier : held) if (modifier.id().equals(id)) return modifier.level();
        return UNLEVELLED;
    }
}
