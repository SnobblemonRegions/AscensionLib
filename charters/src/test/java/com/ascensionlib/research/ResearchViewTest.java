package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.BenchStudies;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.ResearchFamilies;
import com.cobbleascend.domain.v1.ResearchLedger;
import com.cobbleascend.domain.v1.Serums;
import com.google.gson.Gson;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResearchViewTest {
    private static final ResearchFamilies.Catalog CATALOG = ResearchFamilies.fromPreEvolutions(Map.of(
            "gible", "", "gabite", "gible", "garchomp", "gabite",
            "charmander", "", "charmeleon", "charmander", "charizard", "charmeleon",
            "eevee", "", "vaporeon", "eevee", "jolteon", "eevee"));
    private static final long NOW = 1_796_000_000_000L;

    private static ResearchView.Page page(ResearchLedger ledger, Map<String, Integer> samples, Optional<BenchStudies.Study> study, int highest) {
        var crafts = new HashMap<Serums.Kind, Integer>();
        crafts.put(Serums.Kind.FLOOR, 3);
        return ResearchView.build(new ResearchView.Inputs(CATALOG, ledger, samples, 2, study, Map.of(), crafts,
                Map.of(MaterialId.fromId("floor_serum"), 4L), NOW, s -> "dragon"));
    }

    @Test void anIdentifiedFamilyShowsItsWholeLineMostResearchedFirst() {
        var ledger = new ResearchLedger(Map.of("gible", 50, "gabite", 30, "charmander", 12), Map.of());
        var page = page(ledger, Map.of(), Optional.empty(), 0);
        assertEquals(2, page.families().size());
        var gible = page.families().get(0);
        assertEquals("gible", gible.id());
        assertEquals("Gible family", gible.name());
        assertEquals(80, gible.points());
        assertEquals(2, gible.level());
        assertEquals(20, gible.toNext());
        assertEquals(3, gible.stages().size());
        assertEquals("Garchomp", gible.stages().get(2).get(0).name(), "an identified family names every stage");
        assertEquals("dragon", gible.stages().get(2).get(0).type());
        assertEquals(2, page.identified());
    }

    @Test void anUnidentifiedFamilyHidesItsLineAndItsRoot() {
        var ledger = new ResearchLedger(Map.of("charmeleon", 6), Map.of());
        var family = page(ledger, Map.of(), Optional.empty(), 0).families().get(0);
        assertFalse(family.known());
        assertEquals("u1", family.id(), "the family id is its root, so it would name the line");
        assertEquals("Unidentified family", family.name());
        assertEquals("", family.stages().get(0).get(0).species(), "the root stays hidden");
        assertEquals("Charmeleon", family.stages().get(1).get(0).name(), "the species the player researched is named");
        assertEquals("", family.stages().get(2).get(0).name());
        assertEquals(4, family.toNext());
        String json = new Gson().toJson(family);
        assertFalse(json.contains("charmander") || json.contains("charizard"), json);
    }

    @Test void serumsShowCraftsLeftAndOnlyOpenAtTheirLevel() {
        var ledger = new ResearchLedger(Map.of("gible", 50), Map.of());          // level 2 on Gible: Floor opens, Focus and Prime do not
        var serums = page(ledger, Map.of(), Optional.empty(), 2).serums();
        assertEquals(List.of("floor_serum", "focus_serum", "prime_serum"), serums.stream().map(ResearchView.Serum::id).toList());
        var floor = serums.get(0);
        assertTrue(floor.open());
        assertEquals(3, floor.used());
        assertEquals(5, floor.limit());
        assertEquals(4, floor.held());
        assertFalse(serums.get(1).open());
        assertTrue(floor.resets() > NOW && floor.resets() - NOW <= 86_400_000L);
        assertTrue(serums.get(2).resets() > NOW && serums.get(2).resets() - NOW <= 7 * 86_400_000L);
    }

    @Test void bossResearchListsSampledSpeciesWithTheirMultiplier() {
        var ledger = new ResearchLedger(Map.of(), Map.of("garchomp", 60));
        var page = page(ledger, Map.of("garchomp", 2, "dragonite", 1), Optional.empty(), 0);
        assertEquals(3, page.samples());
        assertEquals("garchomp", page.boss().get(0).species());
        assertEquals("1.60", page.boss().get(0).multiplier());
        assertEquals(0, page.boss().get(1).percent());
    }

    @Test void theStudyCarriesItsServerTimes() {
        var study = new BenchStudies.Study(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "gabite", BenchStudies.Kind.QUICK, NOW - 1000, NOW + 60_000);
        var page = page(ResearchLedger.EMPTY, Map.of(), Optional.of(study), 0);
        assertEquals("quick", page.study().kind());
        assertEquals(NOW + 60_000, page.study().ends());
        assertEquals(NOW, page.now());
    }

    @Test void aLargeShelfStaysWellUnderTheEventLimit() {
        var points = new HashMap<String, Integer>();
        var pre = new HashMap<String, String>();
        for (int i = 0; i < 400; i++) { pre.put("root_" + i, ""); pre.put("mid_" + i, "root_" + i); pre.put("end_" + i, "mid_" + i); points.put("root_" + i, 50); points.put("mid_" + i, 20); }
        var catalog = ResearchFamilies.fromPreEvolutions(pre);
        var page = ResearchView.build(new ResearchView.Inputs(catalog, new ResearchLedger(points, Map.of()), Map.of(), 0, Optional.empty(), Map.of(),
                Map.of(), Map.of(), NOW, s -> "normal"));
        assertEquals(ResearchView.MAX_FAMILIES, page.families().size());
        assertEquals(400 - ResearchView.MAX_FAMILIES, page.more());
        assertTrue(new Gson().toJson(page).length() < 30_000, "the page must fit one WebGUI event");
    }

    private static final BossIntel.Entry GARCHOMP_SEEN = new BossIntel.Entry(List.of(new BossIntel.Move("Earthquake", "ground"),
            new BossIntel.Move("Dragon Claw", "dragon"), new BossIntel.Move("Swords Dance", "normal"), new BossIntel.Move("Fire Fang", "fire")),
            "Rough Skin", "Jolly", "Choice Band", 60, 3, NOW);

    private static ResearchView.Page dossierPage(ResearchLedger ledger, Map<String, Integer> samples) {
        return ResearchView.build(new ResearchView.Inputs(CATALOG, ledger, samples, 0, Optional.empty(), Map.of(), Map.of(), Map.of(), NOW,
                s -> "dragon", s -> new ResearchView.BossSource(List.of("dragon", "ground"), s.equals("garchomp") ? GARCHOMP_SEEN : null)));
    }

    @Test void theDossierStaysClosedBelowFamilyLevelTwo() {
        var page = dossierPage(new ResearchLedger(Map.of("gible", 15), Map.of("garchomp", 20)), Map.of("garchomp", 1));
        var garchomp = page.boss().get(0);
        assertNull(garchomp.dossier());
        assertEquals("Research the Gible family to level 2 to open its Dossier", garchomp.opens());
    }

    @Test void anOpenDossierListsWeaknessesFirstAndTheSeenBuild() {
        var page = dossierPage(new ResearchLedger(Map.of("gible", 40), Map.of("garchomp", 20)), Map.of("garchomp", 1));
        var dossier = page.boss().get(0).dossier();
        assertNotNull(dossier);
        assertEquals("", page.boss().get(0).opens());
        assertEquals(List.of("dragon", "ground"), dossier.types());
        assertEquals(new ResearchView.Matchup("ice", "4x", 0), dossier.matchups().get(0));
        assertTrue(dossier.matchups().contains(new ResearchView.Matchup("electric", "0", 4)));
        assertTrue(dossier.matchups().contains(new ResearchView.Matchup("fairy", "2x", 1)));
        assertEquals(4, dossier.moves().size());
        assertEquals("Rough Skin", dossier.ability());
        assertEquals(60, dossier.level());
        assertEquals(3, dossier.wins());
        String json = new Gson().toJson(page);                          // what WebUi sends the page
        assertTrue(json.contains("\"name\":\"Dragon Claw\",\"type\":\"dragon\""), json);
        assertTrue(json.contains("\"level\":60"), json);
    }

    @Test void anOpenDossierWithNoRecordedRaidStillShowsTheChart() {
        var page = dossierPage(new ResearchLedger(Map.of("gible", 40, "charmander", 40), Map.of("charizard", 10)), Map.of("charizard", 1));
        var dossier = page.boss().get(0).dossier();
        assertEquals("charizard", page.boss().get(0).species());
        assertTrue(dossier.moves().isEmpty());
        assertEquals(0, dossier.level());
        assertFalse(dossier.matchups().isEmpty());
    }

    @Test void onlyTheTopBossesCarryTheirDossierAndThePageStillFitsOneEvent() {
        var pre = new HashMap<String, String>();
        var points = new HashMap<String, Integer>();
        var percent = new HashMap<String, Integer>();
        var samples = new HashMap<String, Integer>();
        for (int i = 0; i < 40; i++) {
            pre.put("boss_" + i, "");
            points.put("boss_" + i, 200);
            percent.put("boss_" + i, 100 - i);
            samples.put("boss_" + i, 3);
        }
        var catalog = ResearchFamilies.fromPreEvolutions(pre);
        var page = ResearchView.build(new ResearchView.Inputs(catalog, new ResearchLedger(points, percent), samples, 0, Optional.empty(), Map.of(),
                Map.of(), Map.of(), NOW, s -> "dragon", s -> new ResearchView.BossSource(List.of("dragon", "ground"), GARCHOMP_SEEN)));
        assertEquals(40, page.boss().size());
        assertEquals(ResearchView.MAX_DOSSIERS, page.boss().stream().filter(b -> b.dossier() != null).count());
        assertNotNull(page.boss().get(0).dossier());
        assertNull(page.boss().get(ResearchView.MAX_DOSSIERS).dossier());
        assertTrue(page.boss().get(ResearchView.MAX_DOSSIERS).opens().startsWith("Dossier open"));
        assertTrue(new Gson().toJson(page).length() < 30_000, "the page must fit one WebGUI event: " + new Gson().toJson(page).length());
    }

    @org.junit.jupiter.api.Test
    void nextLevelNamesTheBeaconAndRespectsLinesSerumsSkip() {
        assertTrue(ResearchView.next(3, 50, true).contains("Prime Serum") && ResearchView.next(3, 50, true).contains("Research Beacon"));
        assertEquals("Level 4 at 200: the Research Beacon", ResearchView.next(3, 50, false));
        assertFalse(ResearchView.next(1, 10, false).contains("Floor Serum"));
        assertFalse(ResearchView.next(4, 0, false).contains("every serum"));
        assertTrue(ResearchView.next(4, 0, true).contains("light a Beacon"));
        assertEquals("1 more point identifies this family and reveals its line", ResearchView.next(0, 1, true));
    }
}
