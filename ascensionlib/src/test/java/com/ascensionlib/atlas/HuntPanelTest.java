package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.atlas.HuntPanel.Outcome;
import com.ascensionlib.atlas.HuntPanel.Row;
import com.cobbleascend.domain.Rarity;
import java.util.List;
import org.junit.jupiter.api.Test;

class HuntPanelTest {
    private static final List<Row> ROWS = List.of(new Row("Track 1", "clue one", "done"), new Row("Track 2 \u00b7 the Gorge", "40 m north-east", "next"), new Row("Track 3", "Unread", "todo"));

    private static HuntPanel.Facts facts(String star, List<String> letters, List<Row> rows, Outcome outcome) {
        return new HuntPanel.Facts(star, "The Canopy Crown", "grass", "Quarry", letters, Rarity.RARE, 100, null, rows, "Mirror", 1, 6, 14, null, 0, outcome, outcome == Outcome.LOST ? "The night is over." : "Read the tracks", star != null);
    }

    @Test void noRunIsAnEmptyPanel() { assertFalse(HuntPanel.json(null).get("on").getAsBoolean()); }

    @Test void thePrizeShowsOnlyTheLettersThatWereEarned() {
        assertFalse(HuntPanel.json(facts("a2", null, ROWS, Outcome.HUNTING)).getAsJsonObject("q").has("slots"));
        var slots = HuntPanel.json(facts("a2", List.of("S", "", "", ""), ROWS, Outcome.HUNTING)).getAsJsonObject("q").getAsJsonArray("slots");
        assertEquals(4, slots.size());
        assertEquals("S", slots.get(0).getAsString());
        assertEquals("", slots.get(3).getAsString());
    }

    @Test void stepsKeepTheirOrderAndNeverOutgrowThePanel() {
        var tracks = HuntPanel.json(facts("a2", null, ROWS, Outcome.HUNTING)).getAsJsonArray("tracks");
        assertEquals(3, tracks.size());
        assertEquals("done", tracks.get(0).getAsJsonObject().get("state").getAsString());
        assertEquals("40 m north-east", tracks.get(1).getAsJsonObject().get("text").getAsString());
        assertEquals("todo", tracks.get(2).getAsJsonObject().get("state").getAsString());
        var many = java.util.Collections.nCopies(9, ROWS.get(0));
        assertEquals(HuntPanel.ROWS, HuntPanel.json(facts("a2", null, many, Outcome.HUNTING)).getAsJsonArray("tracks").size());
    }

    @Test void theStarLineFollowsTheOutcome() {
        assertEquals("Read the tracks", HuntPanel.json(facts("a2", null, ROWS, Outcome.HUNTING)).get("starText").getAsString());
        var lit = HuntPanel.json(facts("a2", null, ROWS, Outcome.CAUGHT));
        assertEquals("lit", lit.get("star").getAsString());
        assertEquals("Island charted", lit.get("starText").getAsString());
        assertEquals("Contract complete", HuntPanel.json(facts(null, null, ROWS, Outcome.BEATEN)).get("starText").getAsString());
        var lost = HuntPanel.json(facts("a2", null, ROWS, Outcome.LOST));
        assertEquals("lost", lost.get("star").getAsString());
        assertEquals("The night is over. The island stays dark.", lost.get("starText").getAsString());
    }

    @Test void distancesAreToTheNearestFiveAndTheClockReads() {
        assertEquals(5, HuntPanel.metres(1));
        assertEquals(40, HuntPanel.metres(41.9));
        assertEquals(45, HuntPanel.metres(42.6));
        assertEquals("12:05", HuntPanel.clock(725));
        assertEquals("0:09", HuntPanel.clock(9));
    }

    @Test void theHeadNamesTheMapTheStarAndTheFloor() {
        var json = HuntPanel.json(facts("a2", null, ROWS, Outcome.HUNTING));
        assertEquals("Island a2 \u00b7 Grass", json.get("chip").getAsString());
        assertEquals("The Canopy Crown", json.get("title").getAsString());
        assertEquals("Quarry", json.get("noun").getAsString());
        assertEquals("Rare or better", json.getAsJsonObject("q").get("floor").getAsString());
        assertEquals("rare", json.getAsJsonObject("q").get("rarity").getAsString());
        assertEquals("Visit \u00b7 Grass", HuntPanel.json(facts(null, null, ROWS, Outcome.HUNTING)).get("chip").getAsString());
    }
}
