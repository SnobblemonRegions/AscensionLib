package com.ascensionlib.season;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.AscensionLib;
import com.ascensionlib.season.counters.SeasonCounters;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonView;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the season of the world that is open: starts and stops its counting, lets the store do what the date brings (goals, lamps, chapters, weeks),
 * closes the lamps when the finale begins, and welcomes players. Everything here is quiet while the season is off.
 */
final class SeasonCalendar {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final int EVERY_TICKS = 100;
    private static final int FINALE_TICKS = 5;
    /** The name in the store of a first day set by staff; it wins over the file's. */
    private static final String STAFF_DAY = "firstDay";
    /** The first day the season last ran with. */
    private static final String USED_DAY = "usedDay";

    /** A running season: {@code world} is what the store said last. */
    private record Running(ProgressionStore store, SeasonDates dates, double share) {}

    private static volatile Running running;
    private static volatile SeasonView.World world;
    /** The chapter each online player is in; a player is here once the season has met them. */
    private static final Map<UUID, String> CHAPTERS = new ConcurrentHashMap<>();
    private static final Set<String> SAID = ConcurrentHashMap.newKeySet();

    private SeasonCalendar() {}

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % EVERY_TICKS == 37) guarded("the calendar", () -> tick(server));
            if (server.getTickCount() % FINALE_TICKS == 3) guarded("the finale", () -> finale(server));
            if (server.getTickCount() % EVERY_TICKS == 71) guarded("handing over gifts", () -> SeasonGifts.tick(server));
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> guarded("the start", () -> begin(server)));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            guarded("a player's arrival", () -> meet(handler.getPlayer()));
            SeasonGifts.look(handler.getPlayer().getUUID());
        });
        com.ascensionlib.Departures.onLeave((server, player) -> {
            CHAPTERS.remove(player.getUUID());
            AscensionSeason.forget(player.getUUID());
        });
    }

    /** After the store of this world is open. The season itself begins once the server is up: before that there are no worlds and no player list. */
    static void start() { SeasonConfig.load(SeasonConfig.file()); }

    /** Before the store closes. */
    static void stop() {
        guarded("the end", SeasonCalendar::end);
        SeasonGifts.clear();
        SAID.clear();
    }

    /** Starts, or starts again after a change of the file or the date. */
    static void begin(MinecraftServer server) {
        end();
        var config = SeasonConfig.current();
        var store = AscensionApi.store().orElse(null);
        if (!config.enabled() || store == null) return;
        var first = staffDay(store);
        if (first == null) first = config.firstDay();
        if (first == null) {
            LOG.warn("The season is switched on but has no first day, so it does not run. Set firstDay in config/ascensionlib-season.json.");
            return;
        }
        var next = new Running(store, SeasonDates.of(first), config.share());
        store.seasonClock(() -> next.dates.at(Instant.now(), next.share));
        store.onSeason((name, json) -> { AscensionSeason.changed(); AscensionSeason.tell(name, json); });
        store.onSeasonProblem(problem -> LOG.error("Season: {}", problem));
        world = store.seasonWorld();
        running = next;
        LOG.info("The season runs from {} to {}; it is week {} ({})", next.dates.opening(), next.dates.end(), next.dates.week(Instant.now()),
                next.dates.phase(Instant.now()).id());
        sameDay(next, first);
        store.forgetSmallSeasonCounts();
        places(server, next);
        SeasonCounters.start(server, store);
        guarded("going on with the finale", () -> Finale.begin(store, System.currentTimeMillis()));
        tick(server);
    }

    private static void end() {
        var was = running;
        if (was == null) return;
        guarded("keeping the finale", () -> Finale.end(was.store, System.currentTimeMillis()));
        try {
            SeasonCounters.stop();                              // saves what is still in memory, so the season must still be there
        } finally {
            running = null;
            was.store.seasonClock(null);
            was.store.seasonMapper(null);
            was.store.onSeason(null);
            CHAPTERS.clear();
            SeasonSpots.clear();
            AscensionSeason.changed();
        }
    }

    private static void tick(MinecraftServer server) {
        var now = running;
        if (now == null) return;
        now.store.seasonTick();
        world = now.store.seasonWorld();
        var moment = moment();
        if (endingDue(moment, world) && !Finale.lampsWait(now.store, now.dates, System.currentTimeMillis())) close();
        if (!moment.counting()) return;
        if (places(server, now)) CHAPTERS.clear();                // so everybody online is met again, with the new goals
        for (var player : server.getPlayerList().getPlayers()) if (!CHAPTERS.containsKey(player.getUUID())) meetSoon(server, player.getUUID());
        if (dates().finaleDay(Instant.now()) && now.store.seasonState("finaleTold").isEmpty()) {
            now.store.seasonState("finaleTold", "day");
            AscensionSeason.tell("finale", "{\"state\":\"day\"}");
        }
    }

    private static void finale(MinecraftServer server) {
        var now = running;
        if (now == null) return;
        Finale.tick(now.store, now.dates, System.currentTimeMillis(), () -> { close(); return Finale.written(now.store); },
                () -> server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList());
    }

    private static boolean places(MinecraftServer server, Running now) {
        boolean changed = SeasonSpots.refresh(server);
        now.store.seasonPlaces(SeasonSpots.now());
        if (changed) AscensionSeason.changed();
        return changed;
    }

    /** Starlight is kept by season day, so another first day mixes the days of two counts. */
    private static void sameDay(Running now, LocalDate first) {
        String last = now.store.seasonState(USED_DAY), day = first.toString();
        if (last.equals(day)) return;
        if (!last.isEmpty() && (!world.lamps().isEmpty() || world.pool() > 0))
            LOG.warn("The season's first day was {} and is now {}. Starlight already given stays with its old season days, so limits and lamp goals can be wrong", last, day);
        now.store.seasonState(USED_DAY, day);
    }

    /** Whether the ending is due and not written, however late. A world without a single lamp goal never had this season. */
    static boolean endingDue(SeasonDates.Moment moment, SeasonView.World world) {
        return moment.lampsClosed() && world.ending().isEmpty() && !world.lamps().isEmpty();
    }

    /** Saves the last light, then ends the count of the lamps and writes the ending. */
    static String close() {
        var now = running;
        guarded("the last light", SeasonCounters::flushNow);
        var ending = now.store.closeSeason();
        world = now.store.seasonWorld();
        LOG.info("The lamps are closed: {} of 6 lit, the ending is {}", world.lampsLit(), ending.id());
        return ending.id();
    }

    /** A player's first moment in the season is noted once. Someone new to the server while chapter 1 or later is open gets the welcome gift. */
    /** In one of the next ticks, a few players a tick: as the season opens it is everybody at once, and each is written down. */
    private static void meetSoon(MinecraftServer server, UUID id) {
        com.ascensionlib.wallet.HandOvers.soon(id, () -> {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null && !CHAPTERS.containsKey(id)) guarded("a player's arrival", () -> meet(player));
        });
    }

    private static void meet(ServerPlayer player) {
        var now = running;
        if (now == null || !moment().counting()) return;
        var id = player.getUUID();
        boolean isNew = player.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) == 0;
        boolean late = isNew && world.openChapters().size() > 1;
        var config = SeasonConfig.current();
        now.store.joinSeason(id, moment().week(), late && config.on("welcome") ? config.welcome() : Map.of());
        now.store.settleSeasonPlayer(id);
        CHAPTERS.put(id, now.store.season(id).chapter());
        SeasonGifts.look(id);
    }

    static boolean isRunning() { return running != null; }
    static SeasonDates dates() { return running.dates; }
    static ProgressionStore store() { return running.store; }
    static SeasonDates.Moment moment() { return running.dates.at(Instant.now(), running.share); }
    /** What the store said of the lamps and chapters a few seconds ago at most. */
    static SeasonView.World world() { return world; }
    static void look() { if (running != null) world = running.store.seasonWorld(); }

    static String chapter(UUID player) { return running == null ? "" : CHAPTERS.getOrDefault(player, ""); }
    static void chapterChanged(UUID player) {
        if (running != null) CHAPTERS.computeIfPresent(player, (id, old) -> running.store.season(id).chapter());
    }
    static void forget(UUID player) { CHAPTERS.remove(player); }

    /** The first day staff set for this world, or null. */
    static LocalDate staffDay(ProgressionStore store) {
        String day = store.seasonState(STAFF_DAY);
        try {
            return day.isEmpty() ? null : LocalDate.parse(day);
        } catch (DateTimeException unreadable) {
            return null;
        }
    }

    /** Null goes back to the file's first day. */
    static void staffDay(ProgressionStore store, LocalDate day) { store.seasonState(STAFF_DAY, day == null ? "" : day.toString()); }

    /** A fault of the season is said once and never reaches a login, a battle or the server's tick. */
    static void guarded(String what, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError failure) {
            say(what, failure);
        }
    }

    static void say(String what, Throwable failure) {
        if (SAID.size() < 100 && SAID.add(what)) LOG.error("Season: {} failed (said once)", what, failure);
    }
}
