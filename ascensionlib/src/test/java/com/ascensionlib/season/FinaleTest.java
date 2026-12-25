package com.ascensionlib.season;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.Faults;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A show with a real store: what is written, what survives a break, and a gift that comes once. */
class FinaleTest {
    private static final SeasonDates DATES = SeasonDates.of(LocalDate.of(2027, 1, 4));
    private static final UUID ANN = new UUID(1, 1), BEN = new UUID(1, 2), CAT = new UUID(1, 3);

    @TempDir Path dir;
    private ProgressionStore store;
    private long now = DATES.finale().toEpochMilli() - 40 * 60_000;

    private boolean full;

    @BeforeEach void open() {
        store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), new UUID(5, 5),
                ProgressionStore.Options.defaults().withFaults(point -> { if (full && point == Faults.Point.BEFORE_COMMIT) throw new IllegalStateException("disk full"); }));
        store.seasonClock(() -> DATES.at(Instant.ofEpochMilli(now), SeasonRules.SHARE));
        Finale.begin(store, now);
    }

    @AfterEach void close() { Finale.forget(store); store.close(); }

    private void restartServer(boolean crash, long away) {
        if (!crash) Finale.end(store, now);
        store.close();
        now += away;
        open();
    }

    private void tick() {
        Finale.tick(store, DATES, now, () -> { store.closeSeason(); return Finale.written(store); }, () -> List.of(ANN));
    }

    private static JsonObject show() { return JsonParser.parseString(Finale.show()).getAsJsonObject(); }
    private static String beat() { var show = show(); return show.has("beat") ? show.get("beat").getAsString() + show.get("round").getAsInt() : ""; }

    private void until(String beat) {
        for (int i = 0; i < 100_000; i++) {
            tick();
            if (beat().equals(beat)) return;
            now += 1000;
        }
        fail("never came to '" + beat + "'");
    }

    private long gifts(UUID player) { return store.seasonGifts(player).stream().filter(gift -> gift.gift().equals("finale")).count(); }
    private void hit(UUID player) { clockHit(player, 1); }
    private void clockHit(UUID player, double weighted) { Finale.hit(player, weighted); tick(); }

    @Test void theGiftComesOnceAcrossBothShowsAndTheTelescope() {
        until("doors0");
        assertEquals("", store.seasonState("ending"), "the lamps still count");
        until("gather0");
        assertEquals("shattered", store.seasonState("ending"));
        until("round1");
        hit(ANN);
        assertTrue(Finale.spark(BEN));
        tick();
        assertEquals(List.of(ANN, BEN), store.finalePlayers());
        assertEquals(0, gifts(ANN));
        assertFalse(Finale.gift(store, DATES, CAT, now), "the telescope opens on Sunday");
        until("ending0");
        assertFalse(Finale.told());
        until("party0");
        assertTrue(Finale.told());
        assertEquals(1, gifts(ANN));
        assertEquals(1, gifts(BEN), "also for somebody who left");
        assertEquals(0, gifts(CAT));
        until("");
        assertEquals("", store.seasonState("finaleShow"));

        until("doors0");
        assertTrue(show().get("again").getAsBoolean());
        assertEquals("shattered", show().get("ending").getAsString());
        assertEquals(DATES.secondShow().toEpochMilli(), show().get("endsAt").getAsLong());
        until("round1");
        hit(ANN);
        until("party0");
        assertEquals(1, gifts(ANN));
        until("");
        assertFalse(Finale.gift(store, DATES, ANN, now));
        assertTrue(Finale.gift(store, DATES, CAT, now));
        assertFalse(Finale.gift(store, DATES, CAT, now));
        assertEquals(1, gifts(CAT));
        now += 90L * 86_400_000;
        assertTrue(Finale.gift(store, DATES, new UUID(1, 4), now), "after the season too");
        tick();
        assertEquals("", beat(), "no third show");
    }

    @Test void aCrashInARoundKeepsTheBarThePeopleAndTheEnding() {
        until("round2");
        clockHit(ANN, show().get("size").getAsDouble() * 0.4);
        for (int i = 0; i < 6; i++) { now += 1000; tick(); }
        double bar = show().get("bar").getAsDouble();
        restartServer(true, 5 * 60_000);
        assertEquals("round2", beat());
        assertEquals(bar, show().get("bar").getAsDouble(), 1e-6);
        assertEquals(List.of(ANN), store.finalePlayers());
        until("party0");
        restartServer(true, 60_000);
        assertEquals("party0", beat());
        tick();
        assertEquals(1, gifts(ANN));
    }

    @Test void afterMoreThanTwentyMinutesStaffDecide() {
        until("round2");
        hit(ANN);
        restartServer(false, 21 * 60_000);
        assertEquals("", beat());
        for (int i = 0; i < 100; i++) { now += 1000; tick(); }
        assertEquals("", beat(), "it waits, and no other show begins");
        assertTrue(Finale.status(store, DATES, now).contains("round"));
        assertTrue(Finale.resume(store, now, false).startsWith("The show goes on"));
        assertEquals("round2", beat());
        Finale.stop(store, now);
        tick();
        restartServer(true, 1000);
        assertEquals("", beat(), "stopped stays stopped");
        Finale.resume(store, now, true);
        assertEquals("gather0", beat());
        until("party0");
        assertEquals(1, gifts(ANN));
    }

    @Test void aServerThatWasDownAtSevenBeginsTenMinutesAfterItIsBack() {
        restartServer(true, 90 * 60_000);
        until("doors0");
        assertEquals(now + 10 * 60_000, show().get("endsAt").getAsLong());
        until("gather0");
        assertEquals("shattered", store.seasonState("ending"));
    }

    @Test void aTestShowWritesNothingAndPaysNothing() {
        now = DATES.opening().toEpochMilli() + 3 * 86_400_000L;
        var before = java.util.stream.Stream.of("ending", "finaleShow", "finalePlayed", "finaleMoved:saturday", "endingTold").map(store::seasonState).toList();
        for (var ending : List.of("caught", "shattered")) {
            Finale.open(store, DATES, true, ending, 0, false, now);
            assertTrue(show().get("test").getAsBoolean());
            until("round1");
            assertEquals(ending, show().get("ending").getAsString());
            assertEquals(ending.equals("caught") ? 6 : 3, show().getAsJsonArray("lit").size());
            hit(ANN);
            for (int i = 0; i < 8; i++) { now += 1000; tick(); }
            until("party0");
            until("");
        }
        assertEquals(before, java.util.stream.Stream.of("ending", "finaleShow", "finalePlayed", "finaleMoved:saturday", "endingTold").map(store::seasonState).toList());
        assertEquals(List.of(), store.finalePlayers());
        assertEquals(List.of(), store.seasonGifts(ANN));
        assertTrue(Finale.open(store, DATES, true, null, 0, false, now).startsWith("The finale is not today"), "a real one would end the lamps for good");
        assertEquals("", beat());
    }

    @Test void anEndingThatNoShowHasToldStaysHidden() {
        now = DATES.finale().toEpochMilli() + 60_000;
        store.closeSeason();                                                  // the server was away at seven
        until("doors0");
        assertEquals("", show().get("ending").getAsString());
        assertFalse(Finale.told());
        until("round2");
        Finale.stop(store, now);
        until("");
        assertFalse(Finale.told());
        restartServer(false, 1000);
        assertFalse(Finale.told());
        now = DATES.secondShow().toEpochMilli() - 60_000;
        until("doors0");
        assertEquals("", show().get("ending").getAsString(), "nor at the doors of Sunday");
        assertFalse(show().get("again").getAsBoolean());
        assertTrue(Finale.tellNow(store).contains("by itself"));
        Finale.stop(store, now);
        until("");
        Finale.tellNow(store);
        assertTrue(Finale.told());
        restartServer(true, 1000);
        assertTrue(Finale.told(), "and it stays told");
        Finale.forget(store);
        assertFalse(Finale.told());
    }

    @Test void nothingIsToldBeforeAnEndingIsWritten() {
        assertEquals("No ending is written.", Finale.tellNow(store));
        assertFalse(Finale.told());
    }

    @Test void aTestBeforeOtherPlayersNeedsASecondWord() {
        assertTrue(Finale.open(store, DATES, true, "caught", 2, false, now).startsWith("Refused: 2 players"));
        assertEquals("{}", Finale.show());
        Finale.open(store, DATES, true, "caught", 2, true, now);
        assertEquals("doors0", beat());
    }

    @Test void theLampsWaitForEveryFirstShowWithOpenDoors() {
        now = DATES.finale().toEpochMilli() - 15 * 60_000;
        Finale.stop(store, now);
        Finale.open(store, DATES, false, null, 0, false, now);                 // staff at 18:45: it starts at 19:15
        assertTrue(Finale.lampsWait(store, DATES, DATES.finale().toEpochMilli() + 5000));
        until("gather0");
        assertFalse(Finale.lampsWait(store, DATES, now));

        Finale.forget(store);
        store.seasonState("ending", "");
        now = DATES.finale().toEpochMilli() + 3_600_000;                        // back at eight
        assertTrue(Finale.lampsWait(store, DATES, now), "before its doors open too");
        until("doors0");
        assertTrue(Finale.lampsWait(store, DATES, now));
        Finale.stop(store, now);
        assertFalse(Finale.lampsWait(store, DATES, now), "a stopped show holds nothing");
        Finale.forget(store);
        assertFalse(Finale.lampsWait(store, DATES, DATES.finale().toEpochMilli() + FinaleClock.LATE_MILLIS), "nor one that can no longer come");
    }

    private JsonObject calendar() { return SeasonJson.calendar(DATES, Instant.ofEpochMilli(now), true, Finale.shows(DATES)); }
    private long minutes(String key, long from) { return (calendar().get(key).getAsLong() - from) / 60_000; }

    @Test void theCalendarHasTheRealStartsOfBothShows() {
        long saturday = DATES.finale().toEpochMilli(), sunday = DATES.secondShow().toEpochMilli(), hook = DATES.hook().toEpochMilli();
        assertEquals(List.of(0L, 0L, 0L), List.of(minutes("finaleAt", saturday), minutes("encoreAt", sunday), minutes("hookAt", hook)));
        Finale.move(store, DATES, 45, now);
        assertEquals(45, minutes("finaleAt", saturday), "before the doors open");
        until("doors0");
        Finale.move(store, DATES, 15, now);
        tick();
        assertEquals(60, minutes("finaleAt", saturday), "and while they are open");
        assertEquals(0, minutes("encoreAt", sunday));
        until("round1");
        assertEquals(60, minutes("finaleAt", saturday), "it stays the start of a show that began");
        until("");
        Finale.move(store, DATES, 6 * 60, now);
        assertEquals(6 * 60, minutes("encoreAt", sunday));
        assertEquals(60, minutes("hookAt", hook), "what comes after waits for a late second show");
        restartServer(true, 1000);
        assertEquals(60, minutes("finaleAt", saturday));
        assertEquals(6 * 60, minutes("encoreAt", sunday));
        Finale.forget(store);
        assertEquals(0, minutes("finaleAt", saturday));
        assertEquals(0, minutes("encoreAt", sunday));
    }

    @Test void aLateStartAndAMovedNeighbourAreInTheCalendarToo() {
        long saturday = DATES.finale().toEpochMilli(), sunday = DATES.secondShow().toEpochMilli();
        restartServer(true, 100 * 60_000);                                     // away from 18:20 to 20:00
        until("doors0");
        assertEquals((now - saturday) / 60_000 + 10, minutes("finaleAt", saturday));
        Finale.forget(store);
        now = saturday - 3_600_000;
        Finale.move(store, DATES, (int) ((sunday - saturday) / 60_000), now);
        assertEquals(120, minutes("encoreAt", sunday));
    }

    @Test void aSecondStopErasesNothing() {
        until("round2");
        Finale.stop(store, now);
        assertTrue(Finale.stop(store, now).contains("already"));
        tick();
        assertTrue(Finale.stop(store, now).contains("already"));
        until("");
        assertTrue(Finale.stop(store, now).contains("already"));
        Finale.open(store, DATES, true, "caught", 0, false, now);
        Finale.stop(store, now);
        until("");
        Finale.stop(store, now);
        Finale.resume(store, now, false);
        assertEquals("round2", beat());
        assertTrue(Finale.stopForGood(store).contains("running"));
        Finale.stop(store, now);
        tick();
        assertTrue(Finale.stopForGood(store).contains("erased"));
        until("");
        assertEquals("No show broke off.", Finale.resume(store, now, false));
        assertEquals("No show runs.", Finale.stop(store, now));
    }

    @Test void theSecondShowMovesOutOfTheWayAndBack() {
        long sunday = DATES.secondShow().toEpochMilli();
        int far = (int) ((sunday - DATES.finale().toEpochMilli()) / 60_000);
        assertTrue(Finale.move(store, DATES, 60, now).contains("stays at"));
        assertTrue(Finale.move(store, DATES, far, now).contains("moves to"));
        until("doors0");
        assertEquals(sunday + 3_600_000, show().get("endsAt").getAsLong());
        assertFalse(show().get("again").getAsBoolean());
        until("");
        until("doors0");
        assertEquals(sunday + 3 * 3_600_000, show().get("endsAt").getAsLong());
        assertTrue(show().get("again").getAsBoolean());
        until("");

        Finale.forget(store);
        now = DATES.finale().toEpochMilli() - 3_600_000;
        Finale.move(store, DATES, far, now);
        assertTrue(Finale.move(store, DATES, -far, now).contains("stays at"));
        assertEquals("", store.seasonState("finaleMoved:sunday"));
    }

    @Test void anEndThatCannotBeSavedIsTriedAgain() {
        until("party0");
        now += 600_000;
        full = true;
        for (int i = 0; i < 10; i++) { tick(); now += 1000; }
        assertEquals("done0", beat(), "it waits in its last beat");
        full = false;
        tick();
        assertEquals("", store.seasonState("finaleShow"));
        until("");
    }

    @Test void theRealShowTakesTheStageFromATest() {
        Finale.open(store, DATES, false, "caught", 0, false, now);
        until("doors0");
        now = DATES.finale().toEpochMilli() - 10 * 60_000;
        for (int i = 0; i < 12; i++) { now += 1000; tick(); }
        assertEquals("doors0", beat());
        assertFalse(show().get("test").getAsBoolean());
        assertEquals(DATES.finale().toEpochMilli(), show().get("endsAt").getAsLong());
    }

    @Test void aShowOpenedAfterOneThatWasStoppedAtTheDoorsStillWritesTheEnding() {
        until("doors0");
        Finale.stop(store, now);
        until("");
        now = DATES.finale().toEpochMilli() - 5 * 60_000;
        Finale.open(store, DATES, true, null, 0, false, now);
        assertFalse(show().get("again").getAsBoolean(), "nobody has seen the ending yet");
        until("gather0");
        assertEquals("shattered", store.seasonState("ending"));
    }

    @Test void movingTheStartKeepsTheLampsCounting() {
        Finale.move(store, DATES, 60, now);
        assertTrue(Finale.lampsWait(store, DATES, DATES.finale().toEpochMilli() + 1));
        until("doors0");
        assertEquals(DATES.finale().toEpochMilli() + 60 * 60_000, show().get("endsAt").getAsLong());
        Finale.move(store, DATES, -20, now);
        assertEquals(DATES.finale().toEpochMilli() + 40 * 60_000, show().get("endsAt").getAsLong());
        until("gather0");
        assertFalse(Finale.lampsWait(store, DATES, now));
        assertTrue(Finale.move(store, DATES, 5, now).contains("cannot be moved"));
    }
}
