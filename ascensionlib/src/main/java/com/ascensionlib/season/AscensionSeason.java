package com.ascensionlib.season;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.season.counters.SeasonCounters;
import com.cobbleascend.domain.Rules;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonDates.Phase;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * What the other mods may ask and tell the season (docs/SEASON.md). They find it by reflection, so every parameter and result is a {@code java.*} type
 * and no method ever throws. With the season off (the default) every question has a quiet answer and nothing is counted; {@link #levelCap} always works.
 */
public final class AscensionSeason {
    private static final Pattern KEY = Pattern.compile("[a-z0-9_.]{1,48}");
    private static final Pattern VALUE = Pattern.compile("[a-zA-Z0-9_.:-]{1,64}");
    private static final String KEEPER = "keeper";
    /** An operation that starts like this can be done only once, so it counts for its chapter even before the chapter is open. */
    private static final String ONCE_ONLY = "season-torn/";
    private static final long TREAT_MILLIS = 7L * 86_400_000L;
    private static final long KEEP_MILLIS = 1000;

    private record Kept(String view, long until) {}

    private static final List<BiConsumer<String, String>> LISTENERS = new CopyOnWriteArrayList<>();
    /** A page may ask several times in a moment; the same answer serves for a second. */
    private static final Map<UUID, Kept> VIEWS = new ConcurrentHashMap<>();

    private AscensionSeason() {}

    /** Whether a season runs in this world, from the moment it is switched on (also before its first day, see the calendar's phase). */
    public static boolean enabled() { return SeasonCalendar.isRunning(); }

    /** Everything a page shows of a player's season as JSON; {@code {}} when off. */
    public static String view(UUID player) {
        return safely("view", "{}", () -> {
            if (player == null) return "{}";
            var kept = VIEWS.get(player);
            if (kept != null && kept.until > System.currentTimeMillis()) return kept.view;
            var store = SeasonCalendar.store();
            var extras = new SeasonJson.Extras(LevelCaps.of(player), SeasonParts.torn(player), SeasonParts.firstCharter(player),
                    store.seasonChoice(player, KEEPER), SeasonParts.keepersMet(player), SeasonSpots.now(), SeasonPlaces.view(store, player), Finale.shows(SeasonCalendar.dates()));
            var view = SeasonJson.view(SeasonCalendar.dates(), SeasonCalendar.moment(), Instant.now(), store.season(player), extras).toString();
            VIEWS.put(player, new Kept(view, System.currentTimeMillis() + KEEP_MILLIS));
            return view;
        });
    }

    public static String calendar() { return safely("calendar", "{}", () -> SeasonJson.calendar(SeasonCalendar.dates(), Instant.now(), !SeasonCalendar.world().ending().isEmpty(), Finale.shows(SeasonCalendar.dates())).toString()); }

    /** The whole Saturday of week 12 in New York: no other World Boss that day. */
    public static boolean isFinaleDay() { return safely("isFinaleDay", false, () -> SeasonCalendar.dates().finaleDay(Instant.now())); }

    /** After the last meteor of the calendar, until the season is over. */
    public static boolean meteorsStopped() {
        return safely("meteorsStopped", false, () -> {
            var phase = SeasonCalendar.dates().phase(Instant.now());
            return phase == Phase.QUIET || phase == Phase.FINALE;
        });
    }

    /** The one safe reader of a player's level cap. Works without a season. */
    public static int levelCap(UUID player) {
        try {
            return LevelCaps.of(player);
        } catch (RuntimeException | LinkageError failure) {
            SeasonCalendar.say("levelCap", failure);
            return LevelCaps.LOWEST;
        }
    }

    /**
     * Something happened that may count. {@code mark} makes a thing count once ever. Small things are saved together a little later. False only when it
     * should have counted and was lost; true also when the season is off.
     */
    public static boolean count(String operationId, UUID player, String counter, String mark, int amount) {
        if (player == null || counter == null || amount < 1) return true;
        return !enabled() || safely("count " + counter, false, () -> SeasonCounters.count(operationId, player, counter, mark == null ? "" : mark, amount));
    }

    /** Whether the treat of a lamp is on: for seven days from its lighting. The sixth waits for the Sunday after the finale and needs no lit lamp. */
    public static boolean treatOn(int lamp) {
        return safely("treatOn", false, () -> {
            if (lamp == 6) {
                int day = SeasonCalendar.moment().day();
                return day > SeasonDates.FINALE_DAY && day <= SeasonDates.FINALE_DAY + 7;
            }
            var world = SeasonCalendar.world();
            return SeasonCalendar.moment().counting() && world.lit(lamp) && System.currentTimeMillis() - world.lamps().get(lamp).litAt() < TREAT_MILLIS;
        });
    }

    // --- chapters -------------------------------------------------------------------------------------

    /** The chapter this player is in now, from memory; "" when none. */
    public static String currentChapter(UUID player) { return player == null ? "" : safely("currentChapter", "", () -> SeasonCalendar.chapter(player)); }

    /** True when the chapter is open. The player is then in it, and its small task counts, until they end it or open another one. */
    public static boolean openChapter(UUID player, String chapter) {
        return safely("openChapter", false, () -> {
            var found = SeasonRules.chapter(chapter);
            if (player == null || found.isEmpty() || !SeasonCalendar.store().openSeasonChapter(player, found.get())) return false;
            changed(player);
            return true;
        });
    }

    /** Counts for the small task of the chapter the player is in. False when it is another one, the task is done, or this was counted before. */
    public static boolean chapterTask(String operationId, UUID player, String chapter, int amount) {
        return safely("chapterTask", false, () -> {
            var found = SeasonRules.chapter(chapter);
            if (player == null || operationId == null || found.isEmpty()) return false;
            var store = SeasonCalendar.store();
            if (!store.seasonTask(store.seasonOperation(player, "task|" + operationId), player, found.get(), amount)) {
                if (operationId.startsWith(ONCE_ONLY)) store.seasonTaskEarly(player, found.get());
                return false;
            }
            com.ascensionlib.SharedSave.now();
            changed(player);
            return true;
        });
    }

    /** Ends a chapter whose task is done and pays it, once. {@code first} is false when it was paid before or cannot end yet ({@code why}). */
    public static String finishChapter(UUID player, String chapter) {
        return safely("finishChapter", "{\"first\":false,\"paid\":[],\"why\":\"off\"}", () -> {
            var found = SeasonRules.chapter(chapter);
            var light = player == null || found.isEmpty() ? java.util.OptionalInt.empty() : SeasonCalendar.store().endSeasonChapter(player, found.get());
            boolean first = light.isPresent();
            var out = new JsonObject();
            out.addProperty("first", first);
            var paid = new JsonArray();
            if (first) {
                changed(player);
                if (found.get().lamp() == 0) paid.add(paid("pip_scarf", 1));
                if (light.getAsInt() > 0) paid.add(paid("starlight", light.getAsInt()));
            } else {
                var row = player == null || found.isEmpty() ? null : SeasonCalendar.store().season(player).chapters().get(chapter);
                out.addProperty("why", row == null ? "not_open" : row.paid() ? "paid" : "task");
            }
            out.add("paid", paid);
            return out.toString();
        });
    }

    private static JsonObject paid(String item, int count) {
        var out = new JsonObject();
        out.addProperty("item", item);
        out.addProperty("count", count);
        return out;
    }

    // --- rewards and choices --------------------------------------------------------------------------

    /** The player asks for the reward at 10, 20, 30 or 40 challenges. {@code why}: off, step, not_earned, slow_down. Asking again is fine. */
    public static String claim(UUID player, int step) {
        try {
            var store = AscensionApi.store().orElse(null);       // not the running season's: a reward earned is kept when the season is over or off
            if (store == null) return no("off");
            if (player == null || !SeasonRules.STEPS.contains(step)) return no("step");
            if (!RateLimit.allow(player, "season_claim", 5, 1)) return no("slow_down");
            if (!store.claimSeasonStep(player, step)) return no(enabled() ? "not_earned" : "off");
            changed(player);
            arrive(player);
            VIEWS.remove(player);
            return "{\"ok\":true}";
        } catch (RuntimeException | LinkageError failure) {
            SeasonCalendar.say("claim", failure);
            return no("off");
        }
    }

    /**
     * For this library: owes a player some of an item and hands it over at once if they are here with room, else as soon as they are. Works without a
     * season. A repeat of the operation changes nothing. Unlike everything else here it throws when the store cannot write, so the caller can try again.
     */
    public static void gift(UUID operationId, UUID player, String item, int amount) {
        AscensionApi.store().orElseThrow().giveSeasonItem(operationId, player, item, amount);
        arrive(player);
    }

    private static void arrive(UUID player) {
        SeasonGifts.look(player);
        var server = AscensionApi.server();
        var online = server == null ? null : server.getPlayerList().getPlayer(player);
        if (online != null && !online.isDeadOrDying()) SeasonCalendar.guarded("handing over a gift", () -> SeasonGifts.handOver(online));
    }

    private static String no(String why) { return "{\"ok\":false,\"why\":\"" + why + "\"}"; }

    /** The Keeper a player wants to find first, by its group: moon, winter, fire, light, hours, star. It may be changed. */
    public static boolean pickKeeper(UUID player, String keeper) {
        return safely("pickKeeper", false, () -> {
            if (player == null || keeper == null || !SeasonRules.GROUPS.contains(keeper) || !SeasonCalendar.store().chooseForSeason(player, KEEPER, keeper)) return false;
            changed(player);
            return true;
        });
    }

    /**
     * A small saved choice: with a value it is saved, with null it is only read. Returns what is saved afterwards, "" for nothing. The type of the first
     * Charter ({@code first_charter}) must be a real type and stays as it is once that Charter was paid.
     */
    public static String choice(UUID player, String key, String value) {
        return safely("choice", "", () -> {
            if (player == null || key == null || !KEY.matcher(key).matches()) return "";
            var store = SeasonCalendar.store();
            if (value != null && VALUE.matcher(value).matches() && allowed(store, player, key, value)) {
                store.chooseForSeason(player, key, value);
                changed(player);
            }
            return store.seasonChoice(player, key);
        });
    }

    private static boolean allowed(ProgressionStore store, UUID player, String key, String value) {
        if (key.equals(KEEPER)) return SeasonRules.GROUPS.contains(value);
        return !key.equals(ProgressionStore.FIRST_CHARTER_CHOICE) || Rules.TYPES.contains(value) && !store.firstCharterPaid(player);
    }

    // --- the finale show -------------------------------------------------------------------------------

    /** The running show as JSON: beat, round, since, endsAt, bar, pushed, again, fast, lit, ending, fighters, carriers. {@code {}} when none runs. */
    public static String finaleShow() { return safely("finaleShow", "{}", Finale::show); }

    /** Who is in the hub, every few seconds while a show runs. */
    public static void finalePresent(Collection<UUID> inHub) {
        safely("finalePresent", null, () -> { if (inHub != null) Finale.present(inHub); return null; });
    }

    /** One hit on the star, weighted by the level cap as an early meteor's is. */
    public static void finaleHit(UUID player, double weighted) {
        safely("finaleHit", null, () -> { if (player != null) Finale.hit(player, weighted); return null; });
    }

    /** One spark brought to a lamp. False when it came too soon after the last one, or no round runs. */
    public static boolean finaleSpark(UUID player) { return safely("finaleSpark", false, () -> player != null && Finale.spark(player)); }

    /** The finale's gift for somebody who has seen it again in the telescope. True when it is given now, false when they have it or there is no ending. */
    public static boolean finaleGift(UUID player) { return safely("finaleGift", false, () -> player != null && Finale.gift(player)); }

    // --- news -----------------------------------------------------------------------------------------

    /** Hears what happens in the season: a name and a small JSON object. Kept for as long as the game runs; it announces and never pays. */
    public static void listen(BiConsumer<String, String> listener) { if (listener != null && !LISTENERS.contains(listener)) LISTENERS.add(listener); }

    static void tell(String name, String json) {
        for (var listener : LISTENERS) try {
            listener.accept(name, json);
        } catch (RuntimeException | LinkageError failure) {
            SeasonCalendar.say("a listener for " + name, failure);
        }
    }

    // --- inside ---------------------------------------------------------------------------------------

    static void changed() { VIEWS.clear(); }

    static void changed(UUID player) {
        VIEWS.remove(player);
        SeasonCalendar.chapterChanged(player);
    }

    static void forget(UUID player) { VIEWS.remove(player); }

    private static <T> T safely(String what, T otherwise, Supplier<T> work) {
        if (!enabled()) return otherwise;
        try {
            return work.get();
        } catch (RuntimeException | LinkageError failure) {
            SeasonCalendar.say(what, failure);
            return otherwise;
        }
    }
}
