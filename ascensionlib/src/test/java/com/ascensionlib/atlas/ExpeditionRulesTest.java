package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.atlas.AtlasDirector.Dials;
import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import com.ascensionlib.atlas.AtlasMap.Twist;
import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Cell;
import com.ascensionlib.atlas.Habitats.Traits;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterModifier;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CharterUnique;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The parts of a run that hold no game object: who stands where, which bridges may go, what lives where, and what a plan does to a Charter's terms. */
class ExpeditionRulesTest {
    private static final CharterRun PLAIN = ExpeditionWilds.PLAIN;

    /** Six places to every isle, so that no world is needed. */
    private static Map<String, List<ExpeditionHunt.Spot>> flat(ExpeditionLayout layout) {
        var out = new HashMap<String, List<ExpeditionHunt.Spot>>();
        for (var isle : layout.islands()) {
            var here = new ArrayList<ExpeditionHunt.Spot>();
            for (int i = 0; i < 6; i++) here.add(new ExpeditionHunt.Spot(i * 3 - 8, 1, i * 2 - 5));
            out.put(isle.island(), here);
        }
        return out;
    }

    @Test void onAnyMapWhateverOpensAGateIsOnGroundThatIsAlreadyOpen() {
        for (var map : AtlasMaps.ALL)
            for (long seed = 0; seed < 12; seed++) {
                var layout = AtlasDirector.plan(seed * 7919, map, null, null, Dials.NONE).layout();
                var stages = new ExpeditionStages(layout);
                var all = ExpeditionLayout.distances(new Cell(0, 0), layout.bridges()).keySet();
                assertEquals(all, stages.reach(stages.gates()), map.name() + " opens all the way");
                for (int gate = 0; gate < stages.gates(); gate++) {
                    var near = stages.reach(gate);
                    assertTrue(near.size() > 1, map.name() + " has an isle before gate " + gate + " for what opens it");
                    assertFalse(stages.gate(gate).isEmpty());
                    // with the gate's bridges gone, nothing past it can be walked to
                    var held = new HashSet<>(layout.bridges());
                    for (int i = gate; i < stages.gates(); i++) held.removeAll(stages.gate(i));
                    assertEquals(near, ExpeditionLayout.distances(new Cell(0, 0), List.copyOf(held)).keySet(), map.name() + " gate " + gate);
                }
            }
    }

    @Test void shufflingBridgesNeverCutsAnIsleOff() {
        var random = new Random(5);
        for (var map : AtlasMaps.ALL) {
            var layout = AtlasDirector.plan(41, map, null, null, Dials.NONE).layout();
            var all = ExpeditionLayout.distances(new Cell(0, 0), layout.bridges()).keySet();
            for (int i = 0; i < 20; i++) {
                var left = new ArrayList<Bridge>(layout.bridges());
                left.removeAll(ExpeditionStages.loose(layout, 1, random));
                assertEquals(all, ExpeditionLayout.distances(new Cell(0, 0), left).keySet(), map.name());
            }
        }
    }

    @Test void noTwoThingsAreGivenOnePlace() {
        for (var map : AtlasMaps.ALL) {
            var layout = AtlasDirector.plan(99, map, null, null, List.of(Rumor.HIDDEN_ISLE), Dials.NONE).layout();
            var places = new ExpeditionPlaces(layout, flat(layout), new Random(3));
            var taken = new HashSet<ExpeditionPlaces.Place>();
            for (var place : places.spread(8, true, p -> true)) assertTrue(taken.add(place));
            assertEquals(8, taken.stream().map(ExpeditionPlaces.Place::isle).distinct().count(), "things to find are an isle apart");
            assertTrue(taken.stream().noneMatch(p -> p.isle().wild() || p.isle().camp()), "and on landmarks while there are any");
            for (var place : places.crowd(40, new double[] {1, 1, 1})) {
                assertTrue(taken.add(place));
                assertFalse(layout.secret(place.isle().cell()), "nobody is put where only a secret bridge leads");
            }
            for (var isle : layout.islands()) assertNotNull(places.under(isle.cell().x() * 52 + 10, isle.cell().z() * 52 - 12));
            assertEquals(null, places.under(26 * 53, 26));
        }
    }

    @Test void aCrowdedRegionHoldsMore() {
        var map = AtlasMaps.of("grass").stream().filter(m -> m.name().equals("The Bloom Procession")).findFirst().orElseThrow();
        var layout = AtlasDirector.plan(4, map, null, null, Dials.NONE).layout();
        var count = new int[3];
        for (int i = 0; i < 50; i++)
            for (var place : new ExpeditionPlaces(layout, flat(layout), new Random(i)).crowd(20, new double[] {3, 2, 1})) count[place.isle().region()]++;
        assertTrue(count[0] > count[1] && count[1] > count[2], List.of(count[0], count[1], count[2]).toString());
    }

    @Test void aHabitatIsToldFromStatsAndLine() {
        var type = new ArrayList<Traits>();
        for (int i = 0; i < 10; i++) type.add(new Traits(10 + i * 10, 300 - i * 10, 50, i == 0 ? 150 : 40, i < 6, i < 4, i % 2 == 0));
        var homes = Habitats.homes(type);
        assertTrue(homes.get(9).contains(Habitat.SWIFT) && !homes.get(0).contains(Habitat.SWIFT));
        assertTrue(homes.get(0).containsAll(List.of(Habitat.BULWARK, Habitat.SAGE, Habitat.SPROUT, Habitat.HYBRID)));
        assertTrue(homes.get(5).contains(Habitat.LONE) && homes.get(9).contains(Habitat.ELDER));
        assertTrue(homes.stream().noneMatch(java.util.Set::isEmpty), "every species lives somewhere");
    }

    private static AtlasDirector.Plan plan(Contract contract, Twist twist, Dials dials) { return AtlasDirector.plan(8, AtlasMaps.of("grass").get(0), contract, twist, dials); }

    @Test void nothingAPlanDoesChangesHowManyMayBeCaught() {
        for (var contract : Contract.values())
            for (var twist : Twist.values())
                for (int dial = -1; dial <= 1; dial++) {
                    var terms = AtlasDirector.terms(PLAIN, plan(contract, twist, new Dials(dial, dial, dial)));
                    assertEquals(PLAIN.catches(), terms.catches());
                    assertTrue(terms.wilds() >= 8 && terms.wilds() <= 60 && terms.rarityHalves() >= 1);
                }
    }

    @Test void aChartTellsOnlyWhatWasRead() {
        var rumors = List.of(Rumor.CRYSTAL, Rumor.HIDDEN_ISLE, Rumor.GLYPH_TRAIL);
        for (var map : AtlasMaps.ALL) {
            var plan = AtlasDirector.plan(77, map, null, null, rumors, Dials.NONE);
            var first = SurveyCard.of(plan, PLAIN, List.of(), 1, 0);
            assertEquals(List.of("Crystal"), first.rumors().stream().map(SurveyCard.Fact::name).toList());
            assertEquals(2, first.unread());
            assertTrue(first.chart().stream().noneMatch(i -> i.kind().equals("hidden")), "an unread rumor's isle is not on the chart");
            int secrets = plan.layout().secrets().size();
            assertEquals(plan.layout().islands().size() - secrets, first.chart().size());
            long told = plan.layout().secrets().stream().filter(s -> s.rumor() == Rumor.HIDDEN_ISLE).count();
            assertEquals(told, SurveyCard.of(plan, PLAIN, List.of(), 1, 1).chart().stream().filter(i -> i.kind().equals("hidden")).count());
            var all = SurveyCard.of(plan, PLAIN, List.of(), 1, 9);
            assertEquals(0, all.unread());
            var known = new HashSet<List<Integer>>();
            for (var isle : first.chart()) assertTrue(known.add(List.of(isle.x(), isle.z())));
            for (var link : first.links()) assertTrue(known.contains(List.of(link.x(), link.z())) && known.contains(List.of(link.toX(), link.toZ())),
                    map.name() + ": no bridge to an isle that is not shown");
            assertEquals(1, first.chart().stream().filter(i -> i.kind().equals("finale")).count());
        }
    }

    @Test void aPartyPlanPointsAtAMapThatHasTheHabitat() {
        var seats = PartyPlan.seats(Map.of(), List.of());
        assertEquals(6, seats.size());
        assertEquals("swift", seats.get(0).habitat());
        assertEquals("", seats.get(0).map());
        var grass = AtlasMaps.of("grass").get(1);
        var home = grass.regions().get(1);
        var key = home.habitat().name().toLowerCase(java.util.Locale.ROOT);
        assertTrue(PartyPlan.valid(2, "grass", key));
        var seat = PartyPlan.seats(Map.of(2, new com.cobbleascend.store.ProgressionStore.PlanSeat("grass", key)), List.of(grass.name())).get(2);
        assertTrue(seat.carried());
        assertEquals(grass.name(), seat.map());
        assertTrue(seat.maps().contains(grass.name()) && seat.habitats().contains(key));
        assertEquals(grass.regions().stream().filter(r -> r.habitat() == home.habitat()).findFirst().orElseThrow().name(), seat.region());
        assertFalse(PartyPlan.valid(6, "grass", key) || PartyPlan.valid(0, "sound", key) || PartyPlan.valid(0, "grass", "nowhere"));
    }

    @Test void theReachDialGivesMoreIslesOrFewerOnEveryMap() {
        for (var map : AtlasMaps.ALL)
            for (long seed = 0; seed < 6; seed++) {
                int[] isles = new int[3];
                for (int reach = -1; reach <= 1; reach++)
                    isles[reach + 1] = AtlasDirector.plan(seed * 104729 + 5, map, null, null, List.of(), new Dials(0, reach, 0)).layout().islands().size();
                assertTrue(isles[0] >= isles[1] + 3 && isles[1] >= isles[2] + 6, map.name() + " seed " + seed + ": more, even, fewer isles are " + java.util.Arrays.toString(isles));
            }
    }

    @Test void everyDialTakesForWhatItGives() {
        var even = AtlasDirector.terms(PLAIN, plan(Contract.HUNT, Twist.MIRROR, Dials.NONE));
        assertEquals(PLAIN, even, "the middle of every dial changes nothing");
        var narrow = AtlasDirector.terms(PLAIN, plan(Contract.HUNT, Twist.MIRROR, new Dials(1, 0, 0)));
        assertTrue(narrow.wilds() < even.wilds());
        var high = AtlasDirector.terms(PLAIN, plan(Contract.HUNT, Twist.MIRROR, new Dials(0, 0, 1)));
        assertTrue(high.rarityHalves() > even.rarityHalves() && high.minuteLimit() > 0 && high.wildsPerKnockout() > even.wildsPerKnockout());
        var low = AtlasDirector.terms(PLAIN, plan(Contract.HUNT, Twist.MIRROR, new Dials(0, 0, -1)));
        assertTrue(low.rarityHalves() < even.rarityHalves());
        assertEquals(Rarity.UNCOMMON, AtlasDirector.prizeFloor(1, new Dials(0, 0, -1)));
        assertEquals(Rarity.EPIC, AtlasDirector.prizeFloor(3, Dials.NONE));
        // a clock is only ever made shorter by a contract or by stakes, never given to one that had less
        var brief = new CharterRun(20, 5, 2, 0, 1, -1, 0, 0, 0, 8, false, null);
        assertEquals(8, AtlasDirector.terms(brief, plan(Contract.GAUNTLET, Twist.MIRROR, Dials.NONE)).minuteLimit());
    }

    @Test void theChartSaysWhatACorruptionCosts() {
        var plan = AtlasDirector.plan(7, AtlasMaps.ALL.get(0), null, null, Dials.NONE);
        for (var unique : CharterUnique.values())
            for (boolean evened : new boolean[]{false, true}) {
                var charter = new CharterRun(20, 5, 2, 0, 1, -1, 0, 0, 0, 0, evened, unique);
                assertEquals(evened ? 2 : 1, ExpeditionUniques.costs(charter).size());
                assertEquals(evened ? 2 : 1, SurveyCard.face(charter, List.of()).size());
                // a tier III Charter's four modifiers, and the clock high stakes add
                var held = List.of(new CharterModifier("blind", 1), new CharterModifier("spooked", 4), new CharterModifier("skittish", 2),
                        new CharterModifier("few_balls", 3));
                var worst = SurveyCard.face(new CharterRun(20, 5, 2, 0, 2, -1, 4, 3, 12, 20, evened, unique), held);
                assertEquals(evened ? SurveyCard.MOST_DANGERS : SurveyCard.MOST_DANGERS - 1, worst.size());
                for (var danger : worst) assertTrue(danger.name().length() <= SurveyCard.NAME_ROOM, danger.name());
                assertEquals(List.of(-1, 3, 2, 4, 1), worst.stream().map(SurveyCard.Danger::level).filter(l -> l != SurveyCard.CORRUPTED).toList(),
                        "each danger has the level of its own modifier, and one from a dial has none");
                assertEquals(unique, AtlasDirector.terms(charter, plan).unique(), "a plan never takes the unique away");
            }
        assertTrue(ExpeditionUniques.costs(PLAIN).isEmpty());
        assertFalse(ExpeditionUniques.luck(PLAIN));
    }
}
