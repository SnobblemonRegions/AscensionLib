package com.ascensionlib.season;

import com.ascensionlib.AscensionLib;
import com.ascensionlib.season.FinaleClock.Beat;
import com.ascensionlib.season.FinaleClock.Kind;
import com.ascensionlib.season.FinaleClock.Outcome;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The finale's show on this server: opens it when it is due, saves it, tells its beats, remembers who took part and pays the gift. The beats themselves
 * are {@link FinaleClock}'s. Everything is called on the server thread. A test show (its ending was given) never touches the store.
 */
final class Finale {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    /** Names in the store: the running show, the shows that began, and the starts staff chose. */
    private static final String SAVED = "finaleShow", PLAYED = "finalePlayed", MOVED = "finaleMoved:", TOLD = "endingTold";
    private static final long SAVE_MILLIS = 5000, LIST_MILLIS = 30_000, LOOK_MILLIS = 2000;
    /** How many battle at once: the World Boss's own limit, which its load test stopped at. */
    private static final int PLACES = 40;

    private static volatile FinaleClock clock;
    private static long savedAt, listAt, lookedAt;
    private static boolean paid;
    /** Whether the end of the running show is saved. */
    private static boolean ended;
    /** The second show begins at least this long after the first, so that its doors open when the first is over. */
    private static final long APART_MILLIS = 7_200_000;
    /** Whether a show has told the ending; until then no other mod hears it outside a show. */
    private static volatile boolean told;
    /** The real starts of the shows that do not start as planned. */
    private static volatile Map<String, Long> moved = Map.of();

    private Finale() {}

    // --- with the season ------------------------------------------------------------------------------

    /** The season begins: a show that broke off goes on, or waits for staff. */
    static void begin(ProgressionStore store, long now) {
        clock = null;
        listAt = now;
        lookedAt = 0;
        told = !store.seasonState(TOLD).isEmpty();
        moved = loadMoved(store);
        var saved = saved(store);
        if (saved == null) return;
        if (FinaleClock.goesOn(saved, now)) use(FinaleClock.resume(saved, PLACES, now));
        else LOG.warn("The finale broke off in '{}' and waits. /season finale resume goes on, restart begins again, stop ends it", saved.get("beat").getAsString());
    }

    /** The season ends or the server stops: the show is kept as it is now. */
    static void end(ProgressionStore store, long now) {
        var show = clock;
        clock = null;
        if (show == null || show.kind().test()) return;
        join(store, show);
        if (show.beat() == Beat.DONE) { if (!ended) finish(store, show); return; }
        store.seasonState(SAVED, show.save(now).toString());
    }

    /** Another date, or the ending forgotten: every show is still to come. */
    static void forget(ProgressionStore store) {
        clock = null;
        told = false;
        moved = Map.of();
        for (var name : List.of(SAVED, PLAYED, TOLD, MOVED + FinaleClock.SATURDAY, MOVED + FinaleClock.SUNDAY)) store.seasonState(name, "");
    }

    /** Whether the lamps still count although the finale's hour has come: a real show has its doors open, or the first one is still to come. */
    static boolean lampsWait(ProgressionStore store, SeasonDates dates, long now) {
        var show = clock;
        if (show != null && !show.kind().test() && show.beat() == Beat.DOORS) return true;
        var next = FinaleClock.next(dates, played(store), moved, now);
        return next != null && next.name().equals(FinaleClock.SATURDAY);
    }

    /** {@code close} ends the count of the lamps, or gives the ending that is written. {@code online} stands in when nobody says who is in the hub. */
    static void tick(ProgressionStore store, SeasonDates dates, long now, Supplier<Outcome> close, Supplier<Collection<UUID>> online) {
        var show = clock;
        if (show != null && show.over(now) && (show.kind().test() || ended)) show = clock = null;
        if ((show == null || show.kind().test()) && now - lookedAt >= LOOK_MILLIS) {
            lookedAt = now;
            var due = FinaleClock.due(dates, played(store), moved, now);
            if (due != null && show != null) show.stop(now);           // the real one needs the stage
            else if (due != null) show = open(store, due.name(), false, null, now, due.start().toEpochMilli());
        }
        if (show == null) return;
        if (now - listAt > LIST_MILLIS) show.present(online.get(), now);
        show.tick(now, close);
        boolean real = !show.kind().test();
        String name = show.kind().name();
        if (real && show.beat() == Beat.DOORS && (name.equals(FinaleClock.SATURDAY) || name.equals(FinaleClock.SUNDAY))
                && moved.getOrDefault(name, FinaleClock.planned(dates, name)) != show.endsAt()) {
            long at = show.endsAt();                               // moved by staff, or late
            SeasonCalendar.guarded("noting the finale's start", () -> start(store, dates, name, at));
        }
        var news = show.takeNews();
        if (real) {
            join(store, show);
            var last = show;
            if (show.beat() == Beat.DONE) { if (!ended) SeasonCalendar.guarded("saving the finale's end", () -> finish(store, last)); }
            else if (!news.isEmpty()) save(store, show, now, true);
            else if (now - savedAt >= SAVE_MILLIS) save(store, show, now, false);
            if (show.beat() == Beat.PARTY && !told) SeasonCalendar.guarded("noting that the ending is told", () -> tell(store));
            if (show.beat() == Beat.PARTY && !paid) pay(store);
        }
        for (var json : news) AscensionSeason.tell("finale", json);
    }

    /** Until this is saved the show stays in its last beat, so that a restart cannot bring back one that is over. */
    private static void finish(ProgressionStore store, FinaleClock show) {
        store.seasonState(SAVED, show.stopped() ? kept(store) : "");
        ended = true;
    }

    /** A stopped show can still be resumed or restarted, so what was saved last stays, marked as stopped. */
    private static String kept(ProgressionStore store) {
        var saved = saved(store);
        if (saved == null) return "";
        saved.addProperty("savedAt", 0);
        saved.addProperty("stopped", true);
        return saved.toString();
    }

    private static void save(ProgressionStore store, FinaleClock show, long now, boolean surely) {
        savedAt = now;
        var json = show.save(now).toString();
        SeasonCalendar.guarded("saving the finale", () -> { if (surely) store.seasonState(SAVED, json); else store.seasonStateSmall(SAVED, json); });
    }

    private static void join(ProgressionStore store, FinaleClock show) {
        var joined = show.takeJoined();
        if (joined.isEmpty() || show.kind().test()) return;
        try {
            store.joinFinale(joined);
        } catch (RuntimeException failure) {
            show.joinedAgain(joined);
            SeasonCalendar.say("saving who takes part in the finale", failure);
        }
    }

    private static void tell(ProgressionStore store) {
        store.seasonState(TOLD, "1");
        told = true;
        AscensionSeason.changed();
    }

    /** Whether the ending may be read outside a show. */
    static boolean told() { return told; }

    private static void pay(ProgressionStore store) {
        SeasonCalendar.guarded("the finale's gift", () -> {
            var now = store.payFinale(store.finalePlayers());
            paid = true;
            now.forEach(SeasonGifts::look);
            LOG.info("The finale's gift goes to {} players", now.size());
        });
    }

    private static FinaleClock open(ProgressionStore store, String name, boolean fast, Outcome given, long now, long start) {
        boolean again = given == null && !name.equals(FinaleClock.SATURDAY) && told;
        var known = given != null ? given : again ? written(store) : null;
        if (given == null) {
            var began = new LinkedHashSet<>(played(store));
            began.add(name);
            store.seasonState(PLAYED, String.join(",", began));
        }
        var show = new FinaleClock(new Kind(name, again, fast, given != null), known, PLACES, now, start);
        use(show);
        LOG.info("The finale's doors are open ({}{}{})", name, fast ? ", fast" : "", given != null ? ", a test: nothing is written" : "");
        return show;
    }

    private static void use(FinaleClock show) {
        paid = ended = false;
        savedAt = 0;
        clock = show;
    }

    // --- what the store holds -------------------------------------------------------------------------

    /** The ending with its lamps, or null while none is written. */
    static Outcome written(ProgressionStore store) {
        var world = store.seasonWorld();
        return world.ending().isEmpty() ? null : new Outcome(world.ending(), java.util.stream.IntStream.rangeClosed(1, 6).filter(world::lit).boxed().toList());
    }

    private static JsonObject saved(ProgressionStore store) {
        String json = store.seasonState(SAVED);
        if (json.isEmpty()) return null;
        try {
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException unreadable) {
            LOG.error("The saved finale cannot be read and is left out", unreadable);
            store.seasonState(SAVED, "");
            return null;
        }
    }

    private static Set<String> played(ProgressionStore store) {
        String names = store.seasonState(PLAYED);
        return names.isEmpty() ? Set.of() : Set.of(names.split(","));
    }

    private static Map<String, Long> loadMoved(ProgressionStore store) {
        var out = new HashMap<String, Long>();
        for (var name : List.of(FinaleClock.SATURDAY, FinaleClock.SUNDAY)) {
            String at = store.seasonState(MOVED + name);
            if (!at.isEmpty()) out.put(name, Long.parseLong(at));
        }
        return Map.copyOf(out);
    }

    /** Remembers when a show really starts, or did, unless that is the planned time. */
    private static void start(ProgressionStore store, SeasonDates dates, String name, long at) {
        boolean usual = at == FinaleClock.planned(dates, name);
        store.seasonState(MOVED + name, usual ? "" : Long.toString(at));
        var next = new HashMap<>(moved);
        if (usual) next.remove(name); else next.put(name, at);
        moved = Map.copyOf(next);
        AscensionSeason.changed();
    }

    /** What the calendar says of the two shows: their real starts, and whether the ending is told. */
    record Shows(boolean told, long first, long second) {
        static Shows planned(SeasonDates dates, boolean told) {
            return new Shows(told, FinaleClock.planned(dates, FinaleClock.SATURDAY), FinaleClock.planned(dates, FinaleClock.SUNDAY));
        }
    }

    static Shows shows(SeasonDates dates) {
        var now = moved;
        return new Shows(told, now.getOrDefault(FinaleClock.SATURDAY, FinaleClock.planned(dates, FinaleClock.SATURDAY)),
                now.getOrDefault(FinaleClock.SUNDAY, FinaleClock.planned(dates, FinaleClock.SUNDAY)));
    }

    // --- staff ----------------------------------------------------------------------------------------

    /**
     * Opens a show now: a real one starts in half an hour ({@code fast}: in ten seconds), one with a given ending is only a test. A test shows a whole
     * ending, so with {@code others} (players who are not staff) on the server it needs {@code anyway}.
     */
    static String open(ProgressionStore store, SeasonDates dates, boolean fast, String ending, int others, boolean anyway, long now) {
        if (clock != null && clock.beat() != Beat.DONE) return "A show is running. /season finale stop ends it.";
        long start = now + (fast ? Beat.DOORS.fastMillis : Beat.DOORS.millis);
        if (ending != null) {
            if (others > 0 && !anyway) return "Refused: " + others + (others == 1 ? " player who is" : " players who are")
                    + " not staff could see a whole ending. Add 'anyway' to show it all the same.";
            var world = store.seasonWorld();
            var lit = java.util.stream.IntStream.rangeClosed(1, 6).filter(n -> ending.equals("caught") || world.lit(n)).boxed().toList();
            if (ending.equals("shattered") && (lit.isEmpty() || lit.size() == 6)) lit = List.of(1, 2, 4);
            open(store, "test", fast, new Outcome(ending, lit), now, start);
            return "A test show with the ending '" + ending + "' runs. It writes nothing and pays nothing.";
        }
        if (now < dates.replay().minusSeconds(86_400).toEpochMilli() && written(store) == null)
            return "The finale is not today, and a real show would end the count of the lamps for good. For a test, add caught or shattered.";
        var played = played(store);
        String name = !played.contains(FinaleClock.SATURDAY) ? FinaleClock.SATURDAY
                : now >= dates.replay().toEpochMilli() && !played.contains(FinaleClock.SUNDAY) ? FinaleClock.SUNDAY : "extra";
        open(store, name, fast, null, now, start);
        return "The doors are open (" + name + "). This is a real show: it writes the ending if there is none, and pays the gift.";
    }

    static String resume(ProgressionStore store, long now, boolean fromTheStart) {
        var show = clock;
        if (show != null && show.kind().test()) return "A test show runs. Stop it first.";
        boolean running = show != null && show.beat() != Beat.DONE;
        if (running && !fromTheStart) return "The show is running.";
        var saved = running ? show.save(now) : saved(store);
        if (saved == null) return "No show broke off.";
        if (running) join(store, show);
        use(fromTheStart ? FinaleClock.restart(saved, PLACES, now) : FinaleClock.resume(saved, PLACES, now));
        if (clock.beat() == Beat.DOORS) return "The doors are open. The show starts at " + SeasonCommand.time(clock.endsAt()) + ".";
        return fromTheStart ? "The show begins again, with a full bar." : "The show goes on: " + status(store, null, now);
    }

    /** For a show that can never run: the ending may be read, and the telescope opens on Sunday. */
    static String tellNow(ProgressionStore store) {
        if (written(store) == null) return "No ending is written.";
        if (told) return "The ending is told already.";
        var show = clock;
        if (show != null && !show.kind().test() && show.beat() != Beat.DONE) return "A show is running and tells it by itself.";
        tell(store);
        return "The ending is told. The telescope can show it from the finale's Sunday on.";
    }

    static String stop(ProgressionStore store, long now) {
        var show = clock;
        if (show != null && show.beat() != Beat.DONE) {
            show.stop(now);
            return show.kind().test() ? "The test show is over." : "The show is over. /season finale resume or restart brings it back. Nobody loses a gift: whoever took part gets it at the next party.";
        }
        if (saved(store) != null) return "The show is stopped already. /season finale resume or restart brings it back, stop forget erases it.";
        return show != null ? "The show is over already." : "No show runs.";
    }

    /** Erases a show that was stopped or broke off. */
    static String stopForGood(ProgressionStore store) {
        var show = clock;
        if (show != null && !show.kind().test() && show.beat() != Beat.DONE) return "A show is running. /season finale stop first.";
        if (saved(store) == null) return "No show is kept.";
        store.seasonState(SAVED, "");
        ended = true;
        return "The show is erased. Whoever took part still gets the gift at the next party.";
    }

    static String move(ProgressionStore store, SeasonDates dates, int minutes, long now) {
        var show = clock;
        long at;
        String second = "";
        if (show != null && show.beat() != Beat.DONE) {
            at = show.move(minutes * 60_000L, now);
            if (at < 0) return "The show has begun and cannot be moved.";
            if (show.kind().test()) return "The test show starts at " + SeasonCommand.time(at) + ".";
            if (show.kind().name().equals(FinaleClock.SATURDAY)) second = second(store, dates, at);
        } else {
            var next = FinaleClock.next(dates, played(store), moved, now);
            if (next == null) return "No show is to come.";
            at = Math.max(now, next.start().toEpochMilli() + minutes * 60_000L);
            start(store, dates, next.name(), at);
            if (next.name().equals(FinaleClock.SATURDAY)) second = second(store, dates, at);
        }
        return "The show starts at " + SeasonCommand.time(at) + ". The lamps count until then if no ending is written." + second;
    }

    /** Keeps the second show clear of the first, whose new start is {@code first}, and says when it is. */
    private static String second(ProgressionStore store, SeasonDates dates, long first) {
        if (played(store).contains(FinaleClock.SUNDAY)) return "";
        long usual = dates.secondShow().toEpochMilli(), at = Math.max(usual, first + APART_MILLIS);
        start(store, dates, FinaleClock.SUNDAY, at);
        return at == usual ? " The second show stays at " + SeasonCommand.time(at) + "." : " The second show would be in the way, so it moves to " + SeasonCommand.time(at) + ".";
    }

    /** One line for staff. */
    static String status(ProgressionStore store, SeasonDates dates, long now) {
        var show = clock;
        if (show != null) {
            var json = show.show();
            return json.get("beat").getAsString() + (json.get("round").getAsInt() > 0 ? " " + json.get("round") : "") + " until " + SeasonCommand.time(show.endsAt())
                    + ", bar " + Math.round(json.get("bar").getAsDouble() * 100) + "%, " + json.get("fighters") + " fought and " + json.get("carriers") + " carried"
                    + (show.kind().test() ? ", a test" : "");
        }
        var saved = saved(store);
        if (saved != null) return "broke off or was stopped in " + saved.get("beat").getAsString() + ", waits for /season finale resume, restart or stop";
        var next = dates == null ? null : FinaleClock.next(dates, played(store), moved, now);
        return next == null ? "none to come" : "next show " + next.name() + " at " + SeasonCommand.time(next.start().toEpochMilli());
    }

    // --- the facade's part ----------------------------------------------------------------------------

    static String show() { var show = clock; return show == null ? "{}" : show.show().toString(); }

    static void present(Collection<UUID> inHub) {
        listAt = System.currentTimeMillis();
        var show = clock;
        if (show != null) show.present(inHub, listAt);
    }

    static void hit(UUID player, double weighted) { var show = clock; if (show != null) show.hit(player, weighted, System.currentTimeMillis()); }

    static boolean spark(UUID player) { var show = clock; return show != null && show.spark(player, System.currentTimeMillis()); }

    static boolean gift(UUID player) { return SeasonCalendar.isRunning() && gift(SeasonCalendar.store(), SeasonCalendar.dates(), player, System.currentTimeMillis()); }

    /** The telescope shows the finale from the Sunday on. */
    static boolean gift(ProgressionStore store, SeasonDates dates, UUID player, long now) {
        if (now < dates.replay().toEpochMilli() || store.payFinale(List.of(player)).isEmpty()) return false;
        SeasonGifts.look(player);
        return true;
    }
}
