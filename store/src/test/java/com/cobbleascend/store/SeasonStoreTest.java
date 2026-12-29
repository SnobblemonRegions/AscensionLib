package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.SeasonDates.Moment;
import com.cobbleascend.domain.v1.SeasonDates.Phase;
import com.cobbleascend.domain.v1.SeasonRules.Ending;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A season's counts: each thing counts once, a crash leaves all or nothing, and a payment of the store never fails because of the season. */
class SeasonStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final UUID ANN = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666");
    private static final UUID BEN = UUID.fromString("0b0b0b0b-1111-4222-8333-444455556666");
    private static final SeasonDates DATES = SeasonDates.of(LocalDate.of(2027, 1, 4));

    @TempDir Path dir;
    private Instant now = DATES.opening().plusSeconds(60);
    private Faults faults = Faults.NONE;
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    };

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private Path file() { return dir.resolve("world").resolve("progression.db"); }

    private ProgressionStore open() {
        var store = ProgressionStore.open(file(), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock).withFaults(point -> faults.at(point)));
        opened.add(store);
        store.seasonClock(() -> DATES.at(now, SeasonRules.SHARE));
        store.onSeason((name, json) -> events.add(name + " " + json));
        store.onSeasonProblem(problems::add);
        return store;
    }

    private void day(int day) { now = DATES.start().plusDays(day).toInstant().plus(Duration.ofHours(2)); }

    private static SeasonTick tick(UUID player, String target, String mark, int amount) { return new SeasonTick(player, target, mark, amount); }

    private static void count(ProgressionStore store, UUID player, String target, int amount) {
        store.seasonRecord(UUID.randomUUID(), List.of(tick(player, target, "", amount)));
    }

    private static SeasonRules.Chapter chapter(int n) { return SeasonRules.CHAPTERS.get(n); }

    @Test void marksCountOnceAndAFinishedChallengeGivesStarlight() {
        var store = open();
        for (int i = 0; i < 3; i++) store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "beacon_trades", "ben", 1), tick(ANN, "beacon_trades", "cat", 1)));
        assertEquals(2, store.season(ANN).counts().get("beacon_trades"));
        assertEquals(Set.of("ben", "cat"), store.seasonMarks(ANN, "beacon_trades"));
        assertEquals(0, store.season(ANN).lightToday());
        store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "beacon_trades", "dan", 1)));
        var view = store.season(ANN);
        assertEquals(Set.of("beacon_trades"), view.done());
        assertEquals(10, view.lightToday());                                                     // the first of the day, and the challenge
        assertEquals(10, view.counts().get("beacon_light"));
        assertEquals(10, view.world().pool());
        assertTrue(events.contains("challenge.done {\"player\":\"" + ANN + "\",\"id\":\"beacon_trades\",\"done\":1}"), events.toString());
        assertEquals(Map.of(), store.season(BEN).counts());
    }

    @Test void anOperationCountsOnceAndAnEmptyOneOnlyUsesItsId() {
        var store = open();
        var id = store.seasonOperation(ANN, "raid|7");
        assertFalse(store.seasonRecord(id, List.of(tick(ANN, "fire_raids_5", "", 1))).replayed());
        assertTrue(store.seasonRecord(id, List.of(tick(ANN, "fire_raids_5", "", 3))).replayed());
        assertEquals(1, store.season(ANN).counts().get("fire_raids_5"));
        var basket = store.seasonOperation(ANN, "basket|1");
        assertFalse(store.seasonRecord(basket, List.of()).replayed());
        assertTrue(store.seasonRecord(basket, List.of()).replayed());
    }

    private static int waits(ProgressionStore store) throws Exception {
        var field = ProgressionStore.class.getDeclaredField("db");
        field.setAccessible(true);
        try (var statement = ((java.sql.Connection) field.get(store)).createStatement(); var rows = statement.executeQuery("PRAGMA synchronous")) {
            return rows.getInt(1);
        }
    }

    @Test void smallCountsDoNotWaitForTheDiskAndEverythingElseStillDoes() throws Exception {
        int full = 2, normal = 1;
        var store = open();
        var during = new ArrayList<Integer>();
        var after = new ArrayList<Integer>();
        faults = point -> {
            if (point == Faults.Point.BEFORE_COMMIT) try { during.add(waits(store)); } catch (Exception failure) { throw new AssertionError(failure); }
        };
        store.onSeason((name, json) -> { try { after.add(waits(store)); } catch (Exception failure) { throw new AssertionError(failure); } });
        assertEquals(full, waits(store));
        var id = UUID.randomUUID();
        store.seasonRecordSmall(id, List.of(new SeasonTick(ANN, "moon_night_catch", "", 10)));
        assertEquals(List.of(normal), during);
        assertFalse(after.isEmpty(), "the challenge is done");
        assertEquals(Set.of(full), new java.util.HashSet<>(after), "a listener's own writes wait again");
        assertTrue(store.seasonRecordSmall(id, List.of(new SeasonTick(ANN, "moon_night_catch", "", 10))).replayed());
        faults = point -> { if (point == Faults.Point.BEFORE_COMMIT) throw new IllegalStateException("crash"); };
        assertThrows(IllegalStateException.class, () -> store.seasonRecordSmall(UUID.randomUUID(), List.of(new SeasonTick(ANN, "fire_wins", "", 1))));
        faults = Faults.NONE;
        assertEquals(full, waits(store), "also after a failure");
        assertNull(store.season(ANN).counts().get("fire_wins"));
        during.clear();
        store.seasonRecord(UUID.randomUUID(), List.of(new SeasonTick(ANN, "fire_wins", "", 1)));
        assertEquals(1, store.season(ANN).counts().get("fire_wins"));
    }

    @Test void aDayHoldsTwentyAndTurnsWithTheUtcDay() {
        var store = open();
        count(store, ANN, "light:catch", 50);
        assertEquals(10, store.season(ANN).lightToday());
        count(store, ANN, "light:raid", 2);
        count(store, ANN, "light:badge", 1);
        assertEquals(20, store.season(ANN).lightToday());
        count(store, ANN, "light:boss", 1);
        assertEquals(20, store.season(ANN).lightTotal());
        day(1);
        assertEquals(0, store.season(ANN).lightToday());
        count(store, ANN, "light:grow", 1);
        assertEquals(26, store.season(ANN).lightTotal());
        day(77);
        count(store, ANN, "light:badge", 2);
        count(store, ANN, "light:charter", 3);
        assertEquals(30, store.season(ANN).lightToday());
    }

    @Test void aLightMarkCountsOnceEver() {
        var store = open();
        store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "light:badge", "1", 1)));
        day(1);
        store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "light:badge", "1", 1)));
        assertEquals(15, store.season(ANN).lightTotal());
    }

    @Test void theSecondWaveCountsFromWeekFive() {
        var store = open();
        count(store, ANN, "moon_berries", 10);
        day(27);
        count(store, ANN, "moon_berries", 10);
        assertNull(store.season(ANN).counts().get("moon_berries"));
        day(28);
        count(store, ANN, "moon_berries", 10);
        assertEquals(10, store.season(ANN).counts().get("moon_berries"));
    }

    @Test void nothingCountsBeforeOrAfterTheSeasonOrWithoutOne() {
        var store = open();
        now = DATES.opening().minusSeconds(1);
        count(store, ANN, "fire_wins", 5);
        now = DATES.end();
        count(store, ANN, "fire_wins", 5);
        store.seasonTick();
        store.seasonClock(null);
        count(store, ANN, "fire_wins", 5);
        store.seasonTick();
        assertEquals(Map.of(), store.season(ANN).counts());
        assertEquals(List.of(), events);
    }

    @Test void anUnknownTargetIsSkippedAndSaidOnce() {
        var store = open();
        for (int i = 0; i < 2; i++)
            store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "nothing", "", 1), tick(ANN, "light:nothing", "", 1), tick(ANN, "fire_wins", "", 1),
                    tick(ANN, "road_prestige", "1", 1)));
        assertEquals(2, store.season(ANN).counts().get("fire_wins"));
        assertEquals(1, store.season(ANN).counts().get("road_prestige"));
        assertEquals(2, problems.size());
    }

    @Test void theStepsAreEarnedInTheSameCommitAsTheTenthChallenge() {
        var store = open();
        var ten = SeasonRules.CHALLENGES.stream().filter(c -> c.wave() == 1 && !c.id().equals(SeasonRules.LIGHT_CHALLENGE)).limit(10).toList();
        var last = ten.get(9);
        for (var challenge : ten.subList(0, 9)) count(store, ANN, challenge.id(), challenge.target());
        assertEquals(List.of(), store.seasonGifts(ANN));
        assertFalse(store.claimSeasonStep(ANN, 10));
        faults = point -> { if (point == Faults.Point.BEFORE_COMMIT) throw new IllegalStateException("crash"); };
        var id = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> store.seasonRecord(id, List.of(tick(ANN, last.id(), "", last.target()))));
        faults = Faults.NONE;
        assertEquals(9, store.season(ANN).done().size());
        assertEquals(List.of(), store.seasonGifts(ANN));
        assertFalse(store.seasonRecord(id, List.of(tick(ANN, last.id(), "", last.target()))).replayed());
        assertEquals(List.of(new SeasonView.Gift("step:10", "", 0, false, false)), store.seasonGifts(ANN));
        assertTrue(store.claimSeasonStep(ANN, 10));
        assertTrue(store.claimSeasonStep(ANN, 10));
        store.seasonGiftHanded(ANN, "step:10");
        assertEquals(List.of(new SeasonView.Gift("step:10", "", 0, true, true)), store.seasonGifts(ANN));
        assertEquals(1, events.stream().filter(e -> e.contains(last.id())).count());
    }

    @Test void aCrashAfterTheCommitKeepsEverythingAndTheRepeatAddsNothing() {
        var store = open();
        faults = point -> { if (point == Faults.Point.AFTER_COMMIT) throw new IllegalStateException("crash"); };
        var id = UUID.randomUUID();
        var ticks = List.of(tick(ANN, "beacon_together", "", 3), tick(ANN, "light:raid", "", 1));
        assertThrows(IllegalStateException.class, () -> store.seasonRecord(id, ticks));
        faults = Faults.NONE;
        store.close();
        var again = open();
        assertTrue(again.seasonRecord(id, ticks).replayed());
        assertEquals(13, again.season(ANN).lightTotal());
        assertEquals(13, again.season(ANN).world().pool());
        assertEquals(Set.of("beacon_together"), again.season(ANN).done());
    }

    @Test void theStoresOwnOperationsCountInTheirCommitAndAreStillPaidWhenTheSeasonFails() {
        var store = open();
        store.seasonMapper(fact -> fact.kind() == Kind.MAP_CHARTER
                ? List.of(tick(fact.playerId(), "stars_first_map", "", 1), tick(fact.playerId(), "light:charter", "", 1)) : null);
        var map = UUID.randomUUID();
        store.payMapCharter(map, ANN, 1);
        assertTrue(store.payMapCharter(map, ANN, 1).replayed());
        assertEquals(1, store.season(ANN).counts().get("stars_first_map"));
        assertEquals(15, store.season(ANN).lightTotal());

        faults = point -> { if (point == Faults.Point.BEFORE_COMMIT) throw new IllegalStateException("crash"); };
        var second = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> store.payMapCharter(second, BEN, 1));
        faults = Faults.NONE;
        assertEquals(Map.of(), store.season(BEN).counts());
        assertFalse(store.hasOperation(second));

        // the season's part fails halfway: what it wrote is undone, the Charter is paid
        store.seasonMapper(fact -> { throw new IllegalStateException("broken mapper"); });
        assertFalse(store.payMapCharter(second, BEN, 1).replayed());
        assertEquals(1, store.atlasReturning(BEN).size());
        store.seasonMapper(fact -> Arrays.asList(tick(fact.playerId(), "stars_first_map", "", 1), null));
        store.payMapCharter(UUID.randomUUID(), BEN, 1);
        assertEquals(2, store.atlasReturning(BEN).size());
        assertEquals(Map.of(), store.season(BEN).counts());
        assertEquals(0, store.season(BEN).lightTotal());
        assertFalse(events.stream().anyMatch(e -> e.contains(BEN.toString())));
        assertEquals(2, problems.size());
    }

    @Test void lampsGetTheirGoalsOnceLightInOrderAndOpenTheirChapters() {
        var store = open();
        for (int d = 0; d < 3; d++) {
            day(d);
            for (var player : List.of(ANN, BEN)) { count(store, player, "light:floor", 10); count(store, player, "light:catch", 5); }
        }
        assertEquals(0, store.seasonWorld().goal(1));
        day(3);
        store.seasonTick();
        assertEquals(3 * 40 * 2, store.seasonWorld().goal(1));                                    // two players x 1.5 x 40 x 2 weeks
        store.setSeasonGoal(1, 100);
        store.seasonTick();
        assertFalse(store.seasonWorld().lit(1));                                                  // enough light, but not its week
        day(7);
        store.seasonTick();
        assertTrue(store.seasonWorld().lit(1));
        assertEquals(20, store.seasonWorld().pool());
        assertEquals(Set.of("prologue", "chapter1"), store.seasonWorld().openChapters());
        assertTrue(events.indexOf("lamp.lit {\"n\":1}") < events.indexOf("chapter.opened {\"id\":\"chapter1\"}"));
        assertTrue(events.contains("week {\"week\":2}"));
        int told = events.size();
        store.seasonTick();
        assertEquals(told, events.size());
        day(14);
        store.seasonTick();
        assertEquals((long) Math.ceil(120 / 2.0 * 1.31 * 2), store.seasonWorld().goal(2));        // 60 each in the first week, nothing in the second
        day(28);
        store.seasonTick();
        assertFalse(store.seasonWorld().lit(2));
        assertTrue(store.seasonWorld().openChapters().contains("chapter2"));                      // a dark lamp never holds a chapter back
        assertFalse(store.seasonWorld().openChapters().contains("chapter3"));
    }

    @Test void theEndingIsWrittenOnceAndStopsTheLight() {
        var store = open();
        for (int lamp = 1; lamp <= 5; lamp++) store.setSeasonLamp(lamp, true);
        day(82);
        store.seasonTick();
        faults = point -> { if (point == Faults.Point.BEFORE_COMMIT) throw new IllegalStateException("crash"); };
        assertThrows(IllegalStateException.class, store::closeSeason);
        faults = Faults.NONE;
        assertEquals("", store.seasonWorld().ending());
        assertEquals(Ending.SHATTERED, store.closeSeason());
        store.setSeasonLamp(6, true);
        assertEquals(Ending.SHATTERED, store.closeSeason());
        count(store, ANN, "light:boss", 1);
        count(store, ANN, "beacon_shared", 8);
        assertEquals(0, store.season(ANN).lightTotal());
        assertEquals(Set.of("beacon_shared"), store.season(ANN).done());
        assertEquals(1, events.stream().filter(e -> e.startsWith("finale")).count());
    }

    @Test void aChapterCountsOnlyWhileThePlayerIsInItAndIsPaidOnce() {
        var store = open();
        assertTrue(store.joinSeason(ANN, 1, Map.of()));
        assertFalse(store.openSeasonChapter(ANN, chapter(1)));
        assertFalse(store.finishSeasonChapter(ANN, chapter(0)));                                 // not begun
        assertTrue(store.openSeasonChapter(ANN, chapter(0)));
        assertTrue(store.finishSeasonChapter(ANN, chapter(0)));
        assertFalse(store.finishSeasonChapter(ANN, chapter(0)));
        assertEquals(10, store.season(ANN).lightTotal());

        store.openSeasonChapterForAll(chapter(1));
        store.openSeasonChapterForAll(chapter(2));
        var task = store.seasonOperation(ANN, "task|1");
        assertFalse(store.seasonTask(task, ANN, chapter(1), 1));                                 // open, but not begun: the ID is not used up
        assertTrue(store.openSeasonChapter(ANN, chapter(1)));
        assertEquals("chapter1", store.season(ANN).chapter());
        assertFalse(store.finishSeasonChapter(ANN, chapter(1)));
        assertTrue(store.seasonTask(task, ANN, chapter(1), 1));
        assertFalse(store.seasonTask(task, ANN, chapter(1), 1));
        assertFalse(store.seasonTask(UUID.randomUUID(), ANN, chapter(2), 1));
        assertTrue(store.seasonTask(UUID.randomUUID(), ANN, chapter(1), 99));
        assertFalse(store.seasonTask(UUID.randomUUID(), ANN, chapter(1), 1));
        assertEquals(new SeasonView.ChapterRow(3, true, false), store.season(ANN).chapters().get("chapter1"));
        assertTrue(store.finishSeasonChapter(ANN, chapter(1)));
        assertTrue(store.openSeasonChapter(ANN, chapter(1)));                                    // to read it again
        assertEquals("", store.season(ANN).chapter());
        assertEquals(15, store.season(ANN).lightTotal());

        store.seasonTaskEarly(ANN, chapter(2));
        assertTrue(store.openSeasonChapter(ANN, chapter(2)));
        assertTrue(store.season(ANN).chapters().get("chapter2").done());
    }

    private static final SeasonRules.Challenge MARKS = SeasonRules.challenge("winter_marks").orElseThrow();

    private static void finishAllBut(ProgressionStore store, UUID player, String... left) {
        var ticks = new ArrayList<SeasonTick>();
        for (var challenge : SeasonRules.CHALLENGES)
            if (!List.of(left).contains(challenge.id()) && !challenge.id().equals(SeasonRules.LIGHT_CHALLENGE)) ticks.add(tick(player, challenge.id(), "", challenge.target()));
        store.seasonRecord(UUID.randomUUID(), ticks);
    }

    /** Starlight's own challenge is only finished by giving light, twenty a day. */
    private void giveLight(ProgressionStore store, UUID player, int from) {
        for (int d = from; d < from + 7; d++) { day(d); count(store, player, "light:floor", 10); count(store, player, "light:catch", 5); }
    }

    @Test void theLanternsAskedForAreTheOnesThereAre() {
        var store = open();
        store.openSeasonChapterForAll(chapter(4));
        store.seasonPlaces(new SeasonRules.Places(6, 2));
        store.openSeasonChapter(ANN, chapter(4));
        store.seasonTask(UUID.randomUUID(), ANN, chapter(4), 1);
        assertFalse(store.finishSeasonChapter(ANN, chapter(4)));
        store.seasonTask(UUID.randomUUID(), ANN, chapter(4), 1);
        assertEquals(new SeasonView.ChapterRow(2, true, false), store.season(ANN).chapters().get("chapter4"));
        assertTrue(store.finishSeasonChapter(ANN, chapter(4)));
        store.seasonPlaces(new SeasonRules.Places(6, 0));
        store.openSeasonChapter(BEN, chapter(4));
        for (int i = 0; i < 3; i++) store.seasonTask(UUID.randomUUID(), BEN, chapter(4), 1);
        assertTrue(store.finishSeasonChapter(BEN, chapter(4)), "three nights instead");
    }

    @Test void aLanternTakenAwayDoesNotLeaveAPlayerStuck() {
        var store = open();
        store.openSeasonChapterForAll(chapter(4));
        store.joinSeason(ANN, 1, Map.of());
        store.openSeasonChapter(ANN, chapter(4));
        store.seasonTask(UUID.randomUUID(), ANN, chapter(4), 3);
        store.seasonPlaces(new SeasonRules.Places(6, 3));
        store.settleSeasonPlayer(ANN);
        assertTrue(store.season(ANN).chapters().get("chapter4").done());
    }

    @Test void theMarksAskedForAreTheOnesThereAre() {
        var store = open();
        store.seasonPlaces(new SeasonRules.Places(4, 4));
        for (int i = 0; i < 4; i++) store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, MARKS.id(), "m" + i, 1)));
        assertTrue(store.season(ANN).done().contains(MARKS.id()));
        store.seasonPlaces(SeasonRules.Places.ALL);
        for (int i = 0; i < 5; i++) store.seasonRecord(UUID.randomUUID(), List.of(tick(BEN, MARKS.id(), "m" + i, 1)));
        assertFalse(store.season(BEN).done().contains(MARKS.id()));
        store.seasonPlaces(new SeasonRules.Places(5, 4));
        store.settleSeasonPlayer(BEN);
        assertTrue(store.season(BEN).done().contains(MARKS.id()), "one was taken away");
    }

    @Test void theLastRewardCountsWhatCanBeDone() {
        var store = open();
        store.seasonPlaces(new SeasonRules.Places(0, 4));
        giveLight(store, ANN, 28);
        finishAllBut(store, ANN, MARKS.id());
        assertEquals(39, store.season(ANN).done().size());
        assertTrue(store.claimSeasonStep(ANN, 40));
        // with marks there are forty again, and thirty-nine are not enough
        store.seasonPlaces(SeasonRules.Places.ALL);
        giveLight(store, BEN, 28);
        finishAllBut(store, BEN, MARKS.id());
        assertFalse(store.claimSeasonStep(BEN, 40));
        store.seasonPlaces(new SeasonRules.Places(0, 4));
        store.settleSeasonPlayer(BEN);
        assertTrue(store.claimSeasonStep(BEN, 40));
        // thirty-nine that hold the marks, but not one that can still be done
        var eve = new UUID(7, 7);
        store.seasonPlaces(SeasonRules.Places.ALL);
        giveLight(store, eve, 28);
        finishAllBut(store, eve, "fire_wins");
        store.seasonPlaces(new SeasonRules.Places(0, 4));
        store.settleSeasonPlayer(eve);
        assertFalse(store.claimSeasonStep(eve, 40));
    }

    @Test void theEndingCanStillBeWrittenAfterTheSeason() {
        var store = open();
        for (int d = 0; d < 7; d++) { day(d); count(store, ANN, "light:floor", 10); }
        day(90);
        store.seasonTick();
        for (int lamp = 1; lamp <= 6; lamp++) store.setSeasonGoal(lamp, 10);
        assertEquals(Ending.CAUGHT, store.closeSeason(), "the light that was there fills them, as it would have at the finale");
        assertTrue(store.seasonWorld().openChapters().contains("chapter6"), "the last chapter is open for whoever comes back");
    }

    @Test void thePrologueWaitsForTheOpening() {
        var store = open();
        now = DATES.opening().minusSeconds(3600);
        assertFalse(store.openSeasonChapter(ANN, chapter(0)));
        assertFalse(store.finishSeasonChapter(ANN, chapter(0)));
        now = DATES.opening().plusSeconds(60);
        assertTrue(store.openSeasonChapter(ANN, chapter(0)));
        assertEquals(OptionalInt.of(10), store.endSeasonChapter(ANN, chapter(0)));
    }

    @Test void aChapterTellsTheStarlightItReallyGave() {
        var store = open();
        store.openSeasonChapter(ANN, chapter(0));
        for (int i = 0; i < 3; i++) store.seasonRecord(UUID.randomUUID(), List.of(tick(ANN, "light:floor", "", 10), tick(ANN, "light:catch", "", 5)));
        assertEquals(20, store.season(ANN).lightToday());
        assertEquals(OptionalInt.of(0), store.endSeasonChapter(ANN, chapter(0)));
        assertEquals(OptionalInt.empty(), store.endSeasonChapter(ANN, chapter(0)));
    }

    @Test void recordsOfSmallCountsGoAfterADay() {
        var store = open();
        var small = UUID.randomUUID();
        var fixed = UUID.randomUUID();
        store.seasonRecordSmall(small, List.of(tick(ANN, "fire_wins", "", 1)));
        store.seasonRecord(fixed, List.of(tick(ANN, "fire_wins", "", 1)));
        assertEquals(0, store.forgetSmallSeasonCounts());
        day(2);
        assertEquals(1, store.forgetSmallSeasonCounts());
        assertFalse(store.hasOperation(small));
        assertTrue(store.hasOperation(fixed));
        assertEquals(2, store.season(ANN).counts().get("fire_wins"));
    }

    @Test void aLatePlayerIsWelcomedOnceAndItemsWaitUntilHanded() {
        var store = open();
        assertTrue(store.joinSeason(ANN, 4, Map.of("cobblemon:poke_ball", 20)));
        assertFalse(store.joinSeason(ANN, 5, Map.of("cobblemon:poke_ball", 20)));
        assertEquals(4, store.season(ANN).joinedWeek());
        store.seasonClock(null);
        var id = UUID.randomUUID();
        store.giveSeasonItem(id, ANN, "cobblemon:potion", 5);
        assertTrue(store.giveSeasonItem(id, ANN, "cobblemon:potion", 5).replayed());
        assertEquals(2, store.seasonGifts(ANN).size());
        for (var gift : store.seasonGifts(ANN)) store.seasonGiftHanded(ANN, gift.gift());
        assertTrue(store.seasonGifts(ANN).stream().allMatch(SeasonView.Gift::handed));
    }

    @Test void theFirstCharterIsOfTheChosenType() {
        var store = open();
        assertTrue(store.chooseForSeason(ANN, ProgressionStore.FIRST_CHARTER_CHOICE, "dragon"));
        store.payFirstCharter(ANN);
        store.chooseForSeason(ANN, ProgressionStore.FIRST_CHARTER_CHOICE, "fire");
        assertTrue(store.payFirstCharter(ANN).replayed());
        assertEquals("dragon", store.charter(store.atlasReturning(ANN).get(0).charterId()).orElseThrow().charter().type());
        for (int i = 0; i < 63; i++) assertTrue(store.chooseForSeason(BEN, "n" + i, "1"));
        assertTrue(store.chooseForSeason(BEN, "last", "1"));
        assertFalse(store.chooseForSeason(BEN, "more", "1"));
        assertTrue(store.chooseForSeason(BEN, "last", "2"));
        assertEquals("2", store.seasonChoice(BEN, "last"));
    }

    @Test void aResetPlayerCanEarnEverythingAgainButKeepsItemsOwed() {
        var store = open();
        store.joinSeason(ANN, 1, Map.of("cobblemon:potion", 1));
        store.openSeasonChapter(ANN, chapter(0));
        store.finishSeasonChapter(ANN, chapter(0));
        var before = store.seasonOperation(ANN, "x");
        store.resetSeasonPlayer(ANN);
        assertNotEquals(before, store.seasonOperation(ANN, "x"));
        assertEquals(-1, store.season(ANN).joinedWeek());
        assertEquals(0, store.season(ANN).lightTotal());
        assertEquals(1, store.seasonGifts(ANN).size());
        store.openSeasonChapter(ANN, chapter(0));
        assertTrue(store.finishSeasonChapter(ANN, chapter(0)));
    }

    @Test void anExistingStoreGetsTheTablesAndKeepsItsRows() throws Exception {
        var store = open();
        store.chartAtlasStar(UUID.randomUUID(), ANN, store.atlasRules().stars().get(0).id(), "fire");
        store.close();
        try (var db = DriverManager.getConnection("jdbc:sqlite:" + file().toAbsolutePath()); var statement = db.createStatement()) {
            var tables = new ArrayList<String>();
            try (var rows = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'season\\_%' ESCAPE '\\'")) {
                while (rows.next()) tables.add(rows.getString(1));
            }
            assertEquals(10, tables.size());
            for (var table : tables) statement.execute("DROP TABLE " + table);                    // the file as an older build left it
        }
        var again = open();
        assertEquals(1, again.atlasStars(ANN).size());
        count(again, ANN, "fire_wins", 2);
        again.close();
        assertEquals(2, open().season(ANN).counts().get("fire_wins"));
    }

    /** The same three seasons as the simulation the numbers were chosen with: the same goals, and every lamp lit on the same day. */
    @Test void goalsAndLampsFollowTheSimulation() throws Exception {
        List<String> lines;
        try (var in = getClass().getResourceAsStream("/season-sim.txt")) {
            lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.startsWith("#")).toList();
        }
        assertEquals(3 * (2 + SeasonDates.FINALE_DAY), lines.size());
        for (int season = 0; season < 3; season++) {
            int at = season * (2 + SeasonDates.FINALE_DAY);
            var goals = lines.get(at).split(" ");
            var lit = lines.get(at + 1).split(" ");
            try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
                try (var statement = db.createStatement()) {
                    statement.execute("CREATE TABLE operations(operation_id TEXT PRIMARY KEY, request_hash TEXT, kind TEXT, pokemon_id TEXT, committed_at INTEGER, result TEXT)");
                }
                db.setAutoCommit(false);
                var table = new SeasonTable(db);
                table.create();
                var ledger = new SeasonLedger(table, warning -> fail(warning));
                for (int day = 0; day < SeasonDates.FINALE_DAY; day++) {
                    var given = lines.get(at + 2 + day).split(" ");
                    long sum = 0;
                    for (int p = 0; p < given.length; p++) {
                        int light = Integer.parseInt(given[p]);
                        sum += light;
                        if (light > 0) table.addLight(new UUID(0, p), day, "catch", light);
                    }
                    table.state("pool", Long.toString(table.stateNumber("pool") + sum));
                    ledger.world(new Moment(Phase.RUNNING, day / 7 + 1, day, day, day, false, SeasonRules.SHARE), day + 1);
                }
                var rows = table.lamps();
                for (int lamp = 1; lamp <= 6; lamp++) {
                    assertEquals(Math.ceil(Double.parseDouble(goals[lamp]) - 1e-6), rows.get(lamp).goal(), "goal " + lamp + " of season " + season);
                    assertEquals(lit[lamp].equals("-") ? 0 : Integer.parseInt(lit[lamp]) + 1, rows.get(lamp).litAt(), "lamp " + lamp + " of season " + season);
                }
            }
        }
    }

    @Test void theFinalesGiftIsPaidOnceAndACrashPaysAllOrNobody() {
        var store = open();
        store.joinFinale(List.of(ANN, BEN));
        store.joinFinale(List.of(ANN));
        assertEquals(List.of(ANN, BEN), store.finalePlayers());
        assertEquals(List.of(), store.payFinale(store.finalePlayers()), "no ending, no gift");
        store.seasonState("ending", "caught");
        for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
            faults = at -> { if (at == point) throw new IllegalStateException("crash"); };
            assertThrows(RuntimeException.class, () -> store.payFinale(List.of(ANN, BEN)));
            faults = Faults.NONE;
            assertEquals(List.of(), store.seasonGifts(ANN));
            assertEquals(List.of(), store.seasonGifts(BEN));
        }
        faults = at -> { if (at == Faults.Point.AFTER_COMMIT) throw new IllegalStateException("crash"); };
        assertThrows(RuntimeException.class, () -> store.payFinale(List.of(ANN)));
        faults = Faults.NONE;
        assertEquals(List.of(BEN), store.payFinale(List.of(ANN, BEN)), "Ann has it already");
        var gift = store.seasonGifts(ANN).get(0);
        assertEquals("finale", gift.gift());
        assertTrue(gift.claimed());
        assertFalse(gift.handed());
        store.seasonGiftHanded(ANN, "finale");
        assertTrue(open().seasonGifts(ANN).get(0).handed());
        store.resetSeasonPlayer(ANN);
        assertEquals(List.of(BEN), store.finalePlayers());
        assertEquals(List.of(ANN), store.payFinale(List.of(ANN)), "a player reset by staff can earn it again");
    }
}
