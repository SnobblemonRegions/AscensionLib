package com.ascensionlib.signature.lua;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * A timeline as the page's little stage shows it: small pictures that come, move and go, seen from the side with the user on the left and the target on the right. It is the
 * script's own particles, thinned out to {@value #MOST}, so every slider and every change to the code can be seen at once. Named effects of the game have no picture on the
 * page; a pop in the shape and colour of their type stands in.
 *
 * @param loop how long one round takes, in milliseconds; one of {@link #LOOPS}
 * @param hit  when the hit lands, counted back from the end of the round (the page starts its flinch motion that far in)
 * @param g    the pictures by how they move and how large they are ({@link #GROUPS}), each one [x, y, picture, delay in milliseconds]
 */
public record Preview(int no, int loop, int hit, Map<String, List<Object[]>> g) {
    public static final int MOST = 280, DUST_AT_LEAST = 110;
    public static final int[] LOOPS = {2500, 4000, 7000};
    /** Page pixels: the middle of the user and the target on the stage, and one block. */
    public static final int USER_X = 300, TARGET_X = 760, MID_Y = 178, BLOCK = 56, WIDTH = 1052, HEIGHT = 290;
    /** A motion and a size in page pixels; "out0" to "out7" fly off in eight directions, clockwise from the right. */
    public static final List<String> GROUPS;
    static {
        var all = new ArrayList<>(List.of("dust8", "dust16", "dust24"));
        for (var m : List.of("still", "rise", "fall", "spin")) { all.add(m + "16"); all.add(m + "32"); }
        for (int i = 0; i < 8; i++) all.add("out" + i);
        GROUPS = List.copyOf(all);
    }

    private record Dot(String group, Object[] what) {}

    public static Preview of(Timeline t, int no, boolean self) {
        int need = t.length() * 50 + 700, loop = LOOPS[LOOPS.length - 1];
        for (int l : LOOPS) if (l >= need) { loop = l; break; }
        var dust = new ArrayList<Dot>();
        var drawn = new ArrayList<Dot>();
        var random = new Random(7);
        for (var e : t.events()) {
            int ms = e.tick() * 50;
            switch (e.kind()) {
                case DUST -> {
                    int size = e.size() < 0.9 ? 8 : e.size() < 1.9 ? 16 : 24;
                    for (int i = 0; i < Math.min(3, Math.max(1, e.count())); i++) {
                        double s = i == 0 ? 0 : e.spread() * BLOCK;
                        dot(dust, "dust" + size, self, e.at(), s * random.nextGaussian(), s * random.nextGaussian(), size, "dot", e.color(), ms, loop);
                    }
                }
                case SHOW -> {
                    int size = e.size() >= Sprites.LARGE ? 32 : 16;
                    dot(drawn, Sprites.shape(e.what()).motion().name().toLowerCase(java.util.Locale.ROOT) + size, self, e.at(), 0, 0, size, e.what(), e.color(), ms, loop);
                }
                case POP -> pop(drawn, self, e.at(), e.what(), e.color(), ms, loop);
                case SPARK -> pop(drawn, self, e.at(), stand(e.what()), tint(e.what()), ms, loop);
                default -> { }
            }
        }
        int room = Math.max(DUST_AT_LEAST, MOST - drawn.size());
        var g = new TreeMap<String, List<Object[]>>();
        for (var name : GROUPS) g.put(name, new ArrayList<>());
        for (var d : thin(dust, room)) g.get(d.group()).add(d.what());
        for (var d : thin(drawn, MOST - Math.min(room, dust.size()))) g.get(d.group()).add(d.what());
        return new Preview(no, loop, Math.min(t.impact() * 50, loop) - loop, g);
    }

    /** Every so-manieth, so that what is left still covers the whole move. */
    private static List<Dot> thin(List<Dot> all, int most) {
        if (all.size() <= most) return all;
        var out = new ArrayList<Dot>();
        for (int i = 0; i < most; i++) out.add(all.get((int) ((long) i * all.size() / most)));
        return out;
    }

    private static void pop(List<Dot> out, boolean self, Timeline.Place p, String shape, int color, int ms, int loop) {
        for (int i = 0; i < 8; i++) dot(out, "out" + i, self, p, 0, 0, 32, shape, color, ms, loop);
    }

    private static void dot(List<Dot> out, String group, boolean self, Timeline.Place p, double dx, double dy, int size, String picture, int color, int ms, int loop) {
        double x = (self ? USER_X : USER_X + p.along() * (TARGET_X - USER_X)) + p.forward() * BLOCK + p.side() * 16 + dx;
        double y = MID_Y - p.up() * BLOCK + p.side() * 20 + dy;   // to the side is towards the viewer: a little lower
        if (x < 0 || y < 0 || x > WIDTH - size || y > HEIGHT - size || ms > loop - 700) return;
        out.add(new Dot(group, new Object[]{(int) Math.round(x - size / 2.0), (int) Math.round(y - size / 2.0), picture + "_" + Sprites.colour(color), ms}));
    }

    /** The shape that stands in for a named effect: that of the first type in its name. */
    static String stand(String effect) {
        for (String word : effect.split("[_.]")) if (!Templates.color(word).equals("white")) return Sprites.ofType(word);
        return effect.contains("flame") || effect.contains("lava") ? "fire" : effect.contains("heart") ? "love" : effect.contains("smoke") || effect.contains("explosion") || effect.contains("cloud") ? "puff" : "sparkle";
    }

    /** A colour for a named effect: that of the first type or colour word in its name. */
    static int tint(String effect) {
        for (String word : effect.split("[_.]")) {
            int c = Catalog.color(word);
            if (c < 0 && !Templates.color(word).equals("white")) c = Catalog.color(Templates.color(word));
            if (c >= 0) return c;
        }
        return effect.contains("flame") || effect.contains("lava") ? 0xFF7B00 : effect.contains("heart") ? 0xFF70A6 : 0xFFF3C4;
    }
}
