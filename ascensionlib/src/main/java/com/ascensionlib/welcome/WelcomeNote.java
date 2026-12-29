package com.ascensionlib.welcome;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What is written down as a player leaves, so Welcome Back can say what changed: their auction listings, the boards they lead, and their place in research.
 * Pure data and comparisons.
 */
public record WelcomeNote(Map<String, String> listings, Map<String, String> firsts, int researchRank) {
    private static final Gson GSON = new Gson();
    public static final WelcomeNote EMPTY = new WelcomeNote(Map.of(), Map.of(), 0);

    /** A listing as the auction file has it now. {@code price} is 0 when unknown. */
    public record Listing(String id, String state, String label, long price) {}

    public String encode() { return GSON.toJson(this); }

    /** Anything unreadable is an empty note: the card then only shows what needs no comparison. */
    public static WelcomeNote decode(String text) {
        try {
            var n = GSON.fromJson(text, WelcomeNote.class);
            return n == null ? EMPTY : new WelcomeNote(n.listings == null ? Map.of() : n.listings, n.firsts == null ? Map.of() : n.firsts, n.researchRank);
        } catch (RuntimeException bad) {
            return EMPTY;
        }
    }

    public static Map<String, String> active(List<Listing> now) {
        var out = new LinkedHashMap<String, String>();
        for (var l : now) if (l.state().equals("ACTIVE")) out.put(l.id(), l.label());
        return out;
    }

    /** The noted listings that are now in {@code state}. */
    public List<Listing> became(List<Listing> now, String state) {
        return now.stream().filter(l -> listings.containsKey(l.id()) && l.state().equals(state)).toList();
    }

    /** The noted listings the auction no longer has at all. */
    public List<String> gone(List<Listing> now) {
        var out = new ArrayList<String>();
        for (var en : listings.entrySet()) if (now.stream().noneMatch(l -> l.id().equals(en.getKey()))) out.add(en.getValue());
        return out;
    }

    /** Boards led when leaving and no longer led: the board's title, by its id. */
    public Map<String, String> lost(Map<String, String> firstsNow) {
        var out = new LinkedHashMap<String, String>();
        firsts.forEach((id, title) -> { if (!firstsNow.containsKey(id)) out.put(id, title); });
        return out;
    }

    /** "3 days", "5 hours": how long somebody was away. */
    public static String away(long millis) {
        long hours = millis / 3_600_000L;
        if (hours < 1) return "less than an hour";
        if (hours < 48) return hours + " hour" + (hours == 1 ? "" : "s");
        return hours / 24 + " days";
    }

    /** "Pidgey", "Pidgey and Eevee", "Pidgey, Eevee and 3 more". */
    public static String names(List<String> names) {
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        if (names.size() == 2) return names.get(0) + " and " + names.get(1);
        return names.get(0) + ", " + names.get(1) + " and " + (names.size() - 2) + " more";
    }
}
