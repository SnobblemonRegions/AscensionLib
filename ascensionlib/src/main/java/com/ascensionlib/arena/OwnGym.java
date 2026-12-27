package com.ascensionlib.arena;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * How a player's own gym looks. It is only for show. The pictures are the Snobblemon Server's (textures/battle/gym, made by tools/battle_stage/gym_art.py): the names here are its names,
 * and {@link #LAYOUTS} its layouts in the same order. {@code paint}: floor, boxes, edge, seats, 0 for the style's own. {@code decor}: what stands on each spot, "" for nothing; a layout
 * with fewer spots leaves the last ones out, and they are there again when a bigger one is picked.
 */
record OwnGym(String style, int layout, List<Integer> paint, List<String> decor, String badge) {
    static final List<String> STYLES = List.of("classic", "blossom", "glacier", "volcano");
    static final List<String> BADGES = List.of("volt", "ember", "frost", "tide", "moss", "wyrm", "moon", "ghost", "mine");
    /** Decorations as the cards show them: a page each. */
    static final Map<String, List<String>> CATALOGUE = Map.of(
            "nature", List.of("flowers", "tree", "palm", "pine", "cactus", "mushroom", "bonsai", "coral"),
            "elements", List.of("torch", "campfire", "lantern", "rocks", "ice", "geode", "fountain"),
            "glory", List.of("flag", "statue", "trophy", "sword", "chest", "totem", "rocket", "speaker"),
            "party", List.of("snowman", "pumpkin", "gifts", "balloons", "cake", "candy", "teddy", "duck"));
    static final List<String> PAGES = List.of("nature", "elements", "glory", "party");
    static final List<String> ALL = PAGES.stream().flatMap(page -> CATALOGUE.get(page).stream()).toList();
    static final int PAINTS = 6, SPOTS = 8;
    /** The spots of each layout, by the pack's letters. */
    static final List<String> LAYOUTS = List.of("behlo", "ahlo", "ij", "hijl", "aceg", "bdfhijlo");
    private static final Map<String, List<String>> FIRST = Map.of("classic", List.of("statue"), "blossom", List.of("tree"), "glacier", List.of("ice"), "volcano", List.of("rocks", "torch"));
    private static final Gson GSON = new Gson();

    OwnGym {
        paint = List.copyOf(paint);
        decor = List.copyOf(decor);
    }

    static OwnGym fresh() { return of("classic"); }

    private static OwnGym of(String style) { return new OwnGym(style, 0, Collections.nCopies(4, 0), first(style), "volt"); }

    private static List<String> first(String style) {
        var set = FIRST.get(style);
        var decor = new ArrayList<String>();
        for (int i = 0; i < SPOTS; i++) decor.add(set.get(i % set.size()));
        return decor;
    }

    /** As it was saved, or null when it cannot be read or names something that is gone. */
    static OwnGym load(String json) {
        try {
            var gym = json == null || json.isEmpty() ? null : GSON.fromJson(json, OwnGym.class);
            return gym != null && gym.sound() ? gym : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private boolean sound() {
        return STYLES.contains(style) && BADGES.contains(badge) && layout >= 0 && layout < LAYOUTS.size() && paint.size() == 4 && paint.stream().allMatch(p -> p >= 0 && p <= PAINTS)
                && decor.size() == SPOTS && decor.stream().allMatch(piece -> piece.isEmpty() || ALL.contains(piece));
    }

    String save() { return GSON.toJson(this); }

    int spots() { return LAYOUTS.get(layout).length(); }

    /** Another style brings its own colours, and its own pieces wherever the old style's still stood. */
    OwnGym style(String next) {
        if (!STYLES.contains(next) || next.equals(style)) return this;
        var was = first(style);
        var now = new ArrayList<>(first(next));
        for (int i = 0; i < SPOTS; i++) if (!decor.get(i).equals(was.get(i))) now.set(i, decor.get(i));
        return new OwnGym(next, layout, Collections.nCopies(4, 0), now, badge);
    }

    OwnGym layout(int next) { return next < 0 || next >= LAYOUTS.size() ? this : new OwnGym(style, next, paint, decor, badge); }

    OwnGym paint(int part, int colour) {
        if (part < 0 || part > 3 || colour < 0 || colour > PAINTS) return this;
        var next = new ArrayList<>(paint);
        next.set(part, colour);
        return new OwnGym(style, layout, next, decor, badge);
    }

    OwnGym put(int spot, String piece) {
        if (spot < 0 || spot >= spots() || !piece.isEmpty() && !ALL.contains(piece)) return this;
        var next = new ArrayList<>(decor);
        next.set(spot, piece);
        return new OwnGym(style, layout, paint, next, badge);
    }

    OwnGym badge(String next) { return BADGES.contains(next) ? new OwnGym(style, layout, paint, decor, next) : this; }

    /** Two or three kinds of piece rather than eight, so that it looks meant. */
    static OwnGym surprise(RandomGenerator random) {
        var kinds = new ArrayList<String>();
        for (int i = 0; i < 3; i++) kinds.add(ALL.get(random.nextInt(ALL.size())));
        var decor = new ArrayList<String>();
        for (int i = 0; i < SPOTS; i++) decor.add(kinds.get(i % 3));
        var paint = new ArrayList<Integer>();
        for (int i = 0; i < 4; i++) paint.add(random.nextInt(PAINTS + 1));
        return new OwnGym(STYLES.get(random.nextInt(STYLES.size())), random.nextInt(LAYOUTS.size()), paint, decor, BADGES.get(random.nextInt(BADGES.size())));
    }

    /** What the client draws it from. {@code chosen}: the spot to point out, or -1 for none. */
    JsonObject picture(int chosen) {
        var o = new JsonObject();
        o.addProperty("style", style);
        o.addProperty("layout", layout);
        var colours = new JsonArray();
        paint.forEach(colours::add);
        o.add("paint", colours);
        var pieces = new JsonArray();
        decor.subList(0, spots()).forEach(pieces::add);
        o.add("decor", pieces);
        o.addProperty("badge", badge);
        if (chosen >= 0) o.addProperty("chosen", chosen);
        return o;
    }
}
