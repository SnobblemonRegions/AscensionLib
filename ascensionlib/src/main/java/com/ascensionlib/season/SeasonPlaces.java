package com.ascensionlib.season;

import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.server.level.ServerPlayer;

/**
 * The large places in other worlds that a player entered or finished while a season runs. Whoever builds a place calls {@link #exists} once at start,
 * and {@link #placeEntered} and {@link #placeDone} from the game's thread, after its own payment. Each is saved once per player and then told as the
 * facts {@code place.enter} and {@code place.done}. It pays nothing and never throws; without a season it does nothing.
 */
public final class SeasonPlaces {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,40}");
    private static final String KEY = "place.", ENTERED = "entered", DONE = "done";
    private static final Set<String> PLACES = Collections.synchronizedSet(new LinkedHashSet<>());

    private SeasonPlaces() {}

    /** This place is in the game; the view shows the places in the order they were told here. */
    public static void exists(String id) {
        if (id != null && ID.matcher(id).matches()) PLACES.add(id);
    }

    public static void placeEntered(ServerPlayer player, String id) { happened(player, id, false); }

    public static void placeDone(ServerPlayer player, String id) { happened(player, id, true); }

    private static void happened(ServerPlayer player, String id, boolean done) {
        try {
            if (player == null || !AscensionSeason.enabled()) return;
            var facts = note(SeasonCalendar.store(), player.getUUID(), id, done);
            if (facts.isEmpty()) return;
            exists(id);
            AscensionSeason.changed(player.getUUID());
            for (var fact : facts) SeasonLink.post(player, fact, SeasonLink.with("id", id));
        } catch (RuntimeException | LinkageError failure) {
            SeasonCalendar.say("the place " + id, failure);
        }
    }

    /** Saves it and answers the facts that are new: a place finished by someone never seen entering it tells both. */
    static List<String> note(ProgressionStore store, UUID player, String id, boolean done) {
        var facts = new ArrayList<String>();
        if (id == null || !ID.matcher(id).matches()) return facts;
        var before = store.seasonChoice(player, KEY + id);
        if (before.equals(DONE) || !done && before.equals(ENTERED)) return facts;
        store.chooseForSeason(player, KEY + id, done ? DONE : ENTERED);
        if (before.isEmpty()) facts.add("place.enter");
        if (done) facts.add("place.done");
        return facts;
    }

    /** For the view: {@code id}, {@code entered} and {@code done} of every place there is; null while there is none, and then the view leaves it out. */
    static JsonArray view(ProgressionStore store, UUID player) {
        List<String> places;
        synchronized (PLACES) { places = List.copyOf(PLACES); }
        return places.isEmpty() ? null : rows(store, player, places);
    }

    static JsonArray rows(ProgressionStore store, UUID player, List<String> places) {
        var out = new JsonArray();
        for (var id : places) {
            var state = store.seasonChoice(player, KEY + id);
            var row = new JsonObject();
            row.addProperty("id", id);
            row.addProperty("entered", !state.isEmpty());
            row.addProperty("done", state.equals(DONE));
            out.add(row);
        }
        return out;
    }
}
