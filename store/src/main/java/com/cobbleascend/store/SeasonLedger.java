package com.cobbleascend.store;

import com.cobbleascend.domain.v1.SeasonDates.Moment;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.domain.v1.SeasonRules.Chapter;
import com.cobbleascend.domain.v1.SeasonRules.Ending;
import com.cobbleascend.domain.v1.SeasonRules.Lamp;
import com.cobbleascend.domain.v1.SeasonRules.Light;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The counting of a season over {@link SeasonTable}'s rows. Every method runs inside a transaction of {@link ProgressionStore}, and works out
 * everything a count leads to (a finished challenge, its Starlight, a reward earned, a lamp lit, a chapter opened) in that same transaction, so a
 * crash can never leave one without the other. What happened is kept as events until the commit.
 */
final class SeasonLedger {
    /** One thing to tell the other mods once it is saved: its name and a small JSON object. */
    record Event(String name, String json) {}

    static final String LIGHT = "light:";
    /** Counts kept from the first day on that belong to no challenge. */
    static final String ROAD = "road_";

    private final SeasonTable table;
    private final Consumer<String> warn;
    private final List<Event> events = new ArrayList<>();

    SeasonLedger(SeasonTable table, Consumer<String> warn) {
        this.table = table;
        this.warn = warn;
    }

    /** The events since the last call. */
    List<Event> takeEvents() {
        var out = List.copyOf(events);
        events.clear();
        return out;
    }

    int eventCount() { return events.size(); }
    void dropEvents(int from) { events.subList(Math.min(from, events.size()), events.size()).clear(); }

    static UUID operation(String text) { return UUID.nameUUIDFromBytes(("season|" + text).getBytes(StandardCharsets.UTF_8)); }

    // --- counting -------------------------------------------------------------------------------------

    void record(List<SeasonTick> ticks, Moment moment, long now) throws SQLException {
        if (!moment.counting()) return;
        for (var tick : ticks) record(tick, moment, now);
        world(moment, now);
    }

    private void record(SeasonTick tick, Moment moment, long now) throws SQLException {
        var player = tick.player();
        if (tick.target().startsWith(LIGHT)) {
            var source = Light.of(tick.target().substring(LIGHT.length()));
            if (source.isEmpty() || source.get() == Light.FIRST || source.get() == Light.CHALLENGE) { warn.accept(tick.target()); return; }
            if (tick.mark().isEmpty() || table.mark(player, tick.target(), tick.mark())) light(player, source.get(), tick.amount(), moment, now);
            return;
        }
        if (tick.target().startsWith(ROAD)) {
            if (tick.mark().isEmpty() || table.mark(player, tick.target(), tick.mark()))
                table.saveCount(player, tick.target(), plus(table.count(player, tick.target()), tick.amount()));
            return;
        }
        var challenge = SeasonRules.challenge(tick.target());
        if (challenge.isEmpty() || tick.target().equals(SeasonRules.LIGHT_CHALLENGE)) { warn.accept(tick.target()); return; }
        if (!SeasonRules.counts(challenge.get(), moment.week()) || table.done(player, tick.target())) return;
        if (tick.mark().isEmpty() || table.mark(player, tick.target(), tick.mark())) count(player, challenge.get(), tick.amount(), moment, now);
    }

    private void count(UUID player, SeasonRules.Challenge challenge, int amount, Moment moment, long now) throws SQLException {
        if (table.done(player, challenge.id())) return;
        int count = Math.min(challenge.target(), plus(table.count(player, challenge.id()), amount));
        table.saveCount(player, challenge.id(), count);
        if (count < challenge.target()) return;
        int done = table.finish(player, challenge.id(), now);
        events.add(new Event("challenge.done", "{\"player\":\"" + player + "\",\"id\":\"" + challenge.id() + "\",\"done\":" + done + "}"));
        if (SeasonRules.STEPS.contains(done)) table.gift(player, "step:" + done, "", 0, now, false);
        light(player, Light.CHALLENGE, 1, moment, now);
    }

    private static int plus(int a, int b) { return (int) Math.min(Integer.MAX_VALUE, (long) a + b); }

    /** Gives Starlight within the day's limits; it goes to the lamps at once. Nothing is given any more once the ending is written. */
    private void light(UUID player, Light source, int times, Moment moment, long now) throws SQLException {
        if (!moment.counting() || !table.state("ending").isEmpty()) return;
        int day = moment.lightDay();
        int today = table.light(player, day);
        int given = 0;
        if (today == 0) given += give(player, Light.FIRST, 1, today, day);
        given += give(player, source, times, today + given, day);
        if (given == 0) return;
        table.state("pool", Long.toString(table.stateNumber("pool") + given));
        count(player, SeasonRules.challenge(SeasonRules.LIGHT_CHALLENGE).orElseThrow(), given, moment, now);
    }

    private int give(UUID player, Light source, int times, int today, int day) throws SQLException {
        int given = SeasonRules.given(source, times, table.light(player, day, source.id()), today, day);
        if (given > 0) table.addLight(player, day, source.id(), given);
        return given;
    }

    // --- lamps, chapters, weeks -----------------------------------------------------------------------

    /** Everything the calendar and the light bring about for the whole server: goals made, lamps lit, chapters opened, a new week told. */
    void world(Moment moment, long now) throws SQLException {
        if (!moment.counting()) return;
        if (table.state("ending").isEmpty()) lamps(moment, now);
        var rows = table.lamps();
        for (var chapter : SeasonRules.CHAPTERS) {
            if (chapter.lamp() == 0 || !table.state(chapter.id()).isEmpty()) continue;
            var lamp = rows.get(chapter.lamp());
            if (SeasonRules.opens(chapter, lamp != null && lamp.litAt() > 0, moment.day())) openForAll(chapter, now);
        }
        if (table.stateNumber("week") != moment.week()) {
            table.state("week", Integer.toString(moment.week()));
            events.add(new Event("week", "{\"week\":" + moment.week() + "}"));
        }
    }

    void openForAll(Chapter chapter, long now) throws SQLException {
        table.state(chapter.id(), Long.toString(now));
        events.add(new Event("chapter.opened", "{\"id\":\"" + chapter.id() + "\"}"));
    }

    private void lamps(Moment moment, long now) throws SQLException {
        var rows = table.lamps();
        for (var lamp : SeasonRules.LAMPS)
            if ((!rows.containsKey(lamp.number()) || rows.get(lamp.number()).goal() == 0) && moment.lightDay() >= lamp.goalDay()) makeGoal(lamp, moment, now);
        rows = table.lamps();
        for (var lamp : SeasonRules.LAMPS) {                    // the oldest dark lamp drinks first
            var row = rows.get(lamp.number());
            if (row != null && row.litAt() > 0) continue;
            long pool = table.stateNumber("pool");
            if (row == null || row.goal() == 0 || moment.day() < lamp.storyDay() || pool < row.goal()) return;
            table.state("pool", Long.toString(pool - row.goal()));
            light(lamp.number(), now);
        }
    }

    void light(int lamp, long now) throws SQLException {
        table.saveLit(lamp, now);
        table.note(operation("lamp|" + lamp + "|lit"), Kind.SEASON_LAMP, now);
        events.add(new Event("lamp.lit", "{\"n\":" + lamp + "}"));
    }

    private void makeGoal(Lamp lamp, Moment moment, long now) throws SQLException {
        long goal, basis;
        if (lamp.number() == 1) {
            int players = (int) table.lightOfPlayers(0, lamp.goalDay()).stream().filter(given -> given >= SeasonRules.FIRST_MIN).count();
            basis = players;
            goal = SeasonRules.firstGoal(players);
        } else {
            var weeks = new ArrayList<>(table.lightOfPlayers(lamp.goalDay() - 14, lamp.goalDay() - 7));
            weeks.addAll(table.lightOfPlayers(lamp.goalDay() - 7, lamp.goalDay()));
            basis = weeks.stream().mapToLong(Integer::longValue).sum();
            goal = SeasonRules.laterGoal(lamp, weeks, moment.share());
        }
        table.saveGoal(lamp.number(), goal, basis, now);
        table.note(operation("lamp|" + lamp.number() + "|goal"), Kind.SEASON_LAMP, now);
    }

    /** Writes the ending from the lamps lit by now. Only the first call decides. */
    Ending close(Moment moment, long now) throws SQLException {
        String written = table.state("ending");
        if (!written.isEmpty()) return Ending.valueOf(written.toUpperCase(java.util.Locale.ROOT));
        lamps(moment, now);
        var ending = Ending.of((int) table.lamps().values().stream().filter(lamp -> lamp.litAt() > 0).count());
        table.state("ending", ending.id());
        events.add(new Event("finale", "{\"state\":\"closed\",\"ending\":\"" + ending.id() + "\"}"));
        return ending;
    }

    // --- chapters of one player -----------------------------------------------------------------------

    boolean isOpen(Chapter chapter) throws SQLException { return chapter.lamp() == 0 || !table.state(chapter.id()).isEmpty(); }

    /** Makes an open chapter the one this player is in, unless it is finished. A task done before the chapter opened and remembered counts now. */
    void enter(UUID player, Chapter chapter, long now) throws SQLException {
        table.startChapter(player, chapter.id(), now);
        var row = table.chapters(player).get(chapter.id());
        if (row.paid()) return;
        table.active(player, chapter.id());
        if (!row.done() && !table.marks(player, "early:" + chapter.id()).isEmpty()) taskDone(player, chapter, chapter.goal(), now);
    }

    /** Counts for the small task of the chapter the player is in; false when it is not that chapter or the task is done. */
    boolean task(UUID player, Chapter chapter, int amount, long now) throws SQLException {
        var row = table.chapters(player).get(chapter.id());
        if (row == null || row.done() || !table.active(player).equals(chapter.id())) return false;
        taskDone(player, chapter, Math.min(chapter.goal(), plus(row.count(), amount)), now);
        return true;
    }

    private void taskDone(UUID player, Chapter chapter, int count, long now) throws SQLException {
        boolean done = count >= chapter.goal();
        table.saveChapter(player, chapter.id(), count, done, now);
        if (done) events.add(new Event("chapter.ready", "{\"player\":\"" + player + "\",\"id\":\"" + chapter.id() + "\"}"));
    }

    /** The chapter is over: its Starlight, once. */
    void finish(UUID player, Chapter chapter, Moment moment, long now) throws SQLException {
        table.saveChapter(player, chapter.id(), chapter.goal(), true, now);
        table.payChapter(player, chapter.id(), now);
        if (table.active(player).equals(chapter.id())) table.active(player, "");
        if (moment == null) return;
        light(player, Light.CHALLENGE, 1, moment, now);
        world(moment, now);
    }
}
