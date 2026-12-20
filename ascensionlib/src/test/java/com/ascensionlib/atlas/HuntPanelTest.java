package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class HuntPanelTest {
    private static HuntPanel.Facts facts(List<String> clues, String island, HuntPanel.Outcome outcome, boolean charts) {
        return new HuntPanel.Facts("a2", "grass", "Sceptile", "rare", clues, 3, island, 40, "north-east", null, 1, 5, 0, outcome, charts);
    }

    @Test void noHuntIsAnEmptyPanel() {
        assertFalse(HuntPanel.json(null).get("on").getAsBoolean());
    }

    @Test void theNameIsNeverSentBeforeTheFirstClue() {
        var before = HuntPanel.json(facts(List.of(), "the Gorge", HuntPanel.Outcome.HUNTING, true));
        assertFalse(before.getAsJsonObject("q").has("slots"), "no letters before a track is read");
        assertFalse(before.toString().contains("Sceptile"), "the species is never in the data");
        assertFalse(before.toString().toLowerCase().contains("sceptile"));
    }

    @Test void theFirstClueGivesTheFirstLetterAndTheLengthAndNothingElse() {
        var after = HuntPanel.json(facts(List.of("Its name begins with S and is 8 letters long."), "the Gorge", HuntPanel.Outcome.HUNTING, true));
        var slots = after.getAsJsonObject("q").getAsJsonArray("slots");
        assertEquals(8, slots.size());
        assertEquals("S", slots.get(0).getAsString());
        for (int i = 1; i < slots.size(); i++) assertEquals("", slots.get(i).getAsString());
        assertFalse(after.toString().toLowerCase().contains("sceptile"));
    }

    @Test void tracksAreDoneThenOneNextThenUnread() {
        var panel = HuntPanel.json(facts(List.of("clue one"), "the Gorge", HuntPanel.Outcome.HUNTING, true));
        var tracks = panel.getAsJsonArray("tracks");
        assertEquals(3, tracks.size());
        assertEquals("done", tracks.get(0).getAsJsonObject().get("state").getAsString());
        assertEquals("clue one", tracks.get(0).getAsJsonObject().get("text").getAsString());
        assertEquals("next", tracks.get(1).getAsJsonObject().get("state").getAsString());
        assertEquals("Track 2 \u00b7 the Gorge", tracks.get(1).getAsJsonObject().get("title").getAsString());
        assertEquals("40 m north-east", tracks.get(1).getAsJsonObject().get("text").getAsString());
        assertEquals("todo", tracks.get(2).getAsJsonObject().get("state").getAsString());
    }

    @Test void theStarLineFollowsTheOutcome() {
        assertEquals("dark", HuntPanel.json(facts(List.of(), "x", HuntPanel.Outcome.HUNTING, true)).get("star").getAsString());
        var lit = HuntPanel.json(facts(List.of("a", "b", "c"), null, HuntPanel.Outcome.CAUGHT, true));
        assertEquals("lit", lit.get("star").getAsString());
        assertEquals("Star charted", lit.get("starText").getAsString());
        assertEquals("Hunt complete", HuntPanel.json(facts(List.of("a", "b", "c"), null, HuntPanel.Outcome.BEATEN, false)).get("starText").getAsString());
        var lost = HuntPanel.json(facts(List.of(), "x", HuntPanel.Outcome.LOST, true));
        assertEquals("lost", lost.get("star").getAsString());
        assertTrue(lost.get("starText").getAsString().contains("stays dark"));
        assertFalse(lost.getAsJsonArray("tracks").get(0).getAsJsonObject().get("state").getAsString().equals("next"), "nothing to walk to once it is lost");
    }

    @Test void distancesAreToTheNearestFiveAndTheClockReads() {
        assertEquals(5, HuntPanel.metres(1));
        assertEquals(40, HuntPanel.metres(41.9));
        assertEquals(45, HuntPanel.metres(42.6));
        assertEquals("12:05", HuntPanel.clock(725));
        assertEquals("0:09", HuntPanel.clock(9));
    }

    @Test void theChipNamesTheStarOrAVisit() {
        assertEquals("Star a2 \u00b7 Grass", HuntPanel.json(facts(List.of(), "x", HuntPanel.Outcome.HUNTING, true)).get("chip").getAsString());
        var visit = new HuntPanel.Facts(null, "grass", "Sceptile", "epic", List.of(), 3, "x", 10, "north", null, 0, 5, 0, HuntPanel.Outcome.HUNTING, false);
        var json = HuntPanel.json(visit);
        assertEquals("Visit \u00b7 Grass", json.get("chip").getAsString());
        assertEquals("Epic or better", json.getAsJsonObject("q").get("floor").getAsString());
    }
}
