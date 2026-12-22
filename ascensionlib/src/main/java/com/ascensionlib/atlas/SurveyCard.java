package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasDirector.Dials;
import com.ascensionlib.atlas.AtlasDirector.Plan;
import com.ascensionlib.atlas.AtlasMap.Rumor;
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
                  List<Fact> rumors, int unread, String prize, String numbers, List<String> face, Dials dials, List<Isle> chart, List<Link> links) {
    /** {@code habitat} is its label, {@code key} its name in lower case, which the page has a picture for. */
    record Region(String name, String habitat, String key, String line) {}

    record Fact(String name, String line) {}

    /** {@code kind} is camp, finale, landmark, wild or hidden; {@code region} 0 to 2. */
    record Isle(int x, int z, int region, String kind) {}

    /** A bridge between two isles. */
    record Link(int x, int z, int toX, int toZ) {}

    /** The rumors every Charter shows from the start. */
    static final int FREE = 1;

    /** Which rumors are read once {@code bought} of them were paid for. */
    static List<Rumor> read(Plan plan, int bought) { return plan.rumors().subList(0, Math.min(plan.rumors().size(), FREE + Math.max(0, bought))); }

    static int unread(Plan plan, int bought) { return plan.rumors().size() - read(plan, bought).size(); }

    static SurveyCard of(Plan plan, CharterRun charter, int charterTier, int bought) {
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
                plan.contract().prize + ": " + AtlasDirector.prizeFloor(charterTier, plan.dials()).displayName() + " or better",
                terms.wilds() + " wilds, " + terms.catches() + " catches, " + "rarity +" + CharterRules.halves(terms.rarityHalves()),
                face(terms), plan.dials(), List.copyOf(chart), List.copyOf(links));
    }

    /** How much of {@link #face} the page has room for: three lines. */
    static final int FACE_ROOM = 150;

    /** What the run takes, in few words, a corruption's cost first; {@link ExpeditionRun#costs} says it in full on arrival. */
    static List<String> face(CharterRun terms) {
        var out = new ArrayList<String>();
        if (terms.unique() != null) out.add(switch (terms.unique()) {
            case ONE_THROW -> "One ball for each wild.";
            case LONE_HUNTER -> "Only your first Pokemon fights.";
            case ALL_OR_NOTHING -> "A wipe loses every catch.";
            case HUNTED -> "A boss hunts you.";
        });
        if (terms.evened()) out.add("Level cap, no traits/stars.");
        if (terms.minuteLimit() > 0) out.add(terms.minuteLimit() + " minutes.");
        if (terms.ballLimit() > 0) out.add(terms.ballLimit() + " balls.");
        if (terms.fleeAfterTurns() > 0) out.add("Wilds flee after " + terms.fleeAfterTurns() + " turns.");
        if (terms.wildsPerKnockout() > 0) out.add("Knockouts and misses scare " + terms.wildsPerKnockout() + " away.");
        if (terms.scoutLimit() == 0) out.add("No Scouters.");
        else if (terms.scoutLimit() > 0) out.add("Scout " + terms.scoutLimit() + " wilds.");
        else if (terms.scoutCost() > 1) out.add("Scouting costs " + terms.scoutCost() + ".");
        return out;
    }
}
