package com.ascensionlib.season;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.season.SeasonConfig.Spot;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.domain.v1.SeasonRules.Places;
import com.cobbleascend.store.SeasonView;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Places that are missing, the order in which a gift is handed over, and an ending that comes late. */
class SeasonReviewTest {
    // --- gifts ----------------------------------------------------------------------------------------

    private final List<String> did = new ArrayList<>();
    private boolean canWrite = true, canMark = true, room = true;

    private boolean hand(Handing handing) {
        return handing.hand("ann|welcome:0", () -> room, () -> { if (!canWrite) throw new IllegalStateException("disk full"); did.add("try"); },
                () -> did.add("give"), () -> did.add("save"),
                () -> { if (!canWrite || !canMark) throw new IllegalStateException("disk full"); did.add("mark"); });
    }

    @Test void aGiftIsSavedWithThePlayerBeforeItIsMarked() {
        assertTrue(hand(new Handing()));
        assertEquals(List.of("try", "give", "save", "mark"), did);
    }

    @Test void aStoreThatCannotWriteHandsOutNothing() {
        var handing = new Handing();
        canWrite = false;
        for (int i = 0; i < 3; i++) assertThrows(IllegalStateException.class, () -> hand(handing));
        assertEquals(List.of(), did);
        canWrite = true;
        assertTrue(hand(handing));
        assertEquals(1, did.stream().filter("give"::equals).count());
    }

    @Test void aGiftThatCouldNotBeMarkedIsOnlyMarkedLater() {
        var handing = new Handing();
        canMark = false;
        for (int i = 0; i < 3; i++) assertThrows(IllegalStateException.class, () -> hand(handing));
        canMark = true;
        assertTrue(hand(handing));
        assertEquals(1, did.stream().filter("give"::equals).count());
        assertEquals("mark", did.get(did.size() - 1));
    }

    @Test void aGiftWhosePlayerCouldNotBeSavedIsNotMarkedAndNotGivenAgain() {
        var handing = new Handing();
        boolean[] full = {true};
        java.util.function.BooleanSupplier once = () -> handing.hand("ann|welcome:0", () -> true, () -> {}, () -> did.add("give"),
                () -> { if (full[0]) throw new IllegalStateException("disk full"); did.add("save"); }, () -> did.add("mark"));
        for (int i = 0; i < 3; i++) assertThrows(IllegalStateException.class, once::getAsBoolean);
        assertEquals(List.of("give"), did);
        full[0] = false;
        assertTrue(once.getAsBoolean());
        assertEquals(List.of("give", "save", "mark"), did);
    }

    @Test void afterALoginOnlyWhatThePlayersFileShowsCountsAsGiven() {
        var handing = new Handing();
        canMark = false;
        assertThrows(IllegalStateException.class, () -> hand(handing));
        canMark = true;
        handing.back("ann", java.util.Set.of());                // their file was never written: the gift is gone
        assertTrue(hand(handing));
        assertEquals(2, did.stream().filter("give"::equals).count());
        var restarted = new Handing();
        restarted.back("ann", java.util.Set.of("welcome:0"));   // saved with it, and the server stopped before the mark
        assertTrue(hand(restarted));
        assertEquals(2, did.stream().filter("give"::equals).count());
    }

    @Test void withoutRoomTheGiftWaits() {
        var handing = new Handing();
        room = false;
        assertFalse(hand(handing));
        assertEquals(List.of(), did, "not even a write, so a full bag costs nothing");
        room = true;
        assertTrue(hand(handing));
        assertEquals("mark", did.get(did.size() - 1));
    }

    // --- places ---------------------------------------------------------------------------------------

    private static SeasonConfig config(int marks, int lanterns, String... off) {
        var problems = new ArrayList<String>();
        var root = SeasonConfig.DEFAULT.toJson();
        for (var kind : Map.of("marks", marks, "lanterns", lanterns).entrySet())
            for (int i = 0; i < kind.getValue(); i++)
                root.getAsJsonArray(kind.getKey()).add(JsonParser.parseString("{\"id\":\"" + kind.getKey().charAt(0) + i + "\",\"x\":" + i + ",\"y\":64,\"z\":0}"));
        for (var part : off) root.getAsJsonArray("off").add(part);
        return SeasonConfig.parse(root, problems);
    }

    private static final java.util.function.Predicate<Spot> THERE = spot -> true;

    @Test void theGoalsFollowThePlacesThatExist() {
        assertEquals(new Places(0, 0), SeasonSpots.look(SeasonConfig.DEFAULT, THERE).places());
        assertEquals(new Places(5, 3), SeasonSpots.look(config(5, 3), THERE).places());
        assertEquals(Places.ALL, SeasonSpots.look(config(9, 4), THERE).places());
        assertEquals(new Places(0, 4), SeasonSpots.look(config(6, 4, "marks"), THERE).places());
        assertEquals(new Places(5, 4), SeasonSpots.look(config(6, 4), spot -> !spot.id().equals("m2")).places());
        assertEquals(39, new Places(0, 0).challenges());
        assertEquals(40, new Places(1, 0).challenges());
    }

    @Test void everyMissingPlaceIsNamed() {
        assertEquals(List.of(), SeasonSpots.look(config(6, 4, "baskets"), THERE).missing());
        var none = String.join("\n", SeasonSpots.look(SeasonConfig.DEFAULT, THERE).missing());
        assertTrue(none.contains("marks: 0 of 6") && none.contains("lanterns: 0 of 4"), none);
        var gone = String.join("\n", SeasonSpots.look(config(6, 4), spot -> !spot.id().equals("m2")).missing());
        assertTrue(gone.contains("marks: 5 of 6") && gone.contains("m2") && gone.contains("2 64 0") && !gone.contains("lanterns"), gone);
        var base = config(0, 4);
        var twice = new SeasonConfig(true, null, 1.31, List.of(new Spot("a", "d", 0, 0, 0), new Spot("a", "d", 1, 0, 0)), List.of(), base.lanterns(), Map.of(), Map.of(), "", "", Set.of());
        assertEquals(1, SeasonSpots.look(twice, THERE).places().marks(), "one id is one mark");
        assertTrue(String.join("\n", SeasonSpots.look(twice, THERE).missing()).contains("twice"));
    }

    // --- the ending -----------------------------------------------------------------------------------

    @Test void theEndingIsDueHoweverLateTheServerComesBack() {
        var dates = SeasonDates.of(LocalDate.of(2027, 1, 4));
        var dark = new SeasonView.World(Map.of(1, new SeasonView.LampRow(1, 100, 1, 0)), 5, Set.of(), "");
        var never = new SeasonView.World(Map.of(), 0, Set.of(), "");
        var written = new SeasonView.World(dark.lamps(), 5, Set.of(), "shattered");
        var before = dates.at(dates.finale().minusSeconds(1), SeasonRules.SHARE);
        var weekend = dates.at(dates.finale().plusSeconds(1), SeasonRules.SHARE);
        var late = dates.at(dates.end().plus(Duration.ofDays(10)), SeasonRules.SHARE);
        assertFalse(SeasonCalendar.endingDue(before, dark));
        assertTrue(SeasonCalendar.endingDue(weekend, dark));
        assertTrue(SeasonCalendar.endingDue(late, dark));
        assertFalse(SeasonCalendar.endingDue(late, written));
        assertFalse(SeasonCalendar.endingDue(late, never), "a world that never had this season");
    }
}
