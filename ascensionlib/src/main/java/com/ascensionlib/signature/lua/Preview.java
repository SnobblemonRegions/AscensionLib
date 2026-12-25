package com.ascensionlib.signature.lua;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * A timeline as the page's little stage shows it: coloured squares that come and go, seen from the side with the user on the left and the target on the right.
 * It is the script's own particles, thinned out to {@value #MOST}, so every slider and every change to the code can be seen at once. Named effects have no
 * picture on the page; a burst in the colour of their type stands in.
 *
 * @param loop how long one round takes, in milliseconds; one of {@link #LOOPS}
 * @param hit  when the hit lands, counted back from the end of the round (the page starts its flinch motion that far in)
 * @param dots each one [x, y, size, colour, delay in milliseconds]
 */
public record Preview(int no, int loop, int hit, List<Object[]> dots) {
    public static final int MOST = 280;
    public static final int[] LOOPS = {2500, 4000, 7000};
    /** Page pixels: the middle of the user and the target on the stage, and one block. */
    public static final int USER_X = 300, TARGET_X = 760, MID_Y = 178, BLOCK = 56, WIDTH = 1052, HEIGHT = 290;

    public static Preview of(Timeline t, int no, boolean self) {
        int need = t.length() * 50 + 700, loop = LOOPS[LOOPS.length - 1];
        for (int l : LOOPS) if (l >= need) { loop = l; break; }
        var all = new ArrayList<Object[]>();
        var random = new Random(7);
        for (var e : t.events()) {
            int ms = e.tick() * 50;
            if (e.kind() == Timeline.Kind.DUST) {
                for (int i = 0; i < Math.min(3, Math.max(1, e.count())); i++) {
                    double s = i == 0 ? 0 : e.spread() * BLOCK;
                    dot(all, self, e.at(), s * random.nextGaussian(), s * random.nextGaussian(), Math.clamp(Math.round(e.size() * 7), 3, 22), e.color(), ms, loop);
                }
            } else if (e.kind() == Timeline.Kind.SPARK) {
                int color = tint(e.what());
                for (int i = 0; i < 9; i++) {
                    double a = i * Math.TAU / 9, r = i % 2 == 0 ? 34 : 18;
                    dot(all, self, e.at(), r * Math.cos(a), r * Math.sin(a), i % 2 == 0 ? 6 : 9, color, ms + (i % 2 == 0 ? 90 : 0), loop);
                }
            }
        }
        var shown = all;
        if (all.size() > MOST) {
            shown = new ArrayList<>();
            for (int i = 0; i < MOST; i++) shown.add(all.get((int) ((long) i * all.size() / MOST)));
        }
        return new Preview(no, loop, Math.min(t.impact() * 50, loop) - loop, shown);
    }

    private static void dot(List<Object[]> out, boolean self, Timeline.Place p, double dx, double dy, int size, int color, int ms, int loop) {
        double x = (self ? USER_X : USER_X + p.along() * (TARGET_X - USER_X)) + p.forward() * BLOCK + p.side() * 16 + dx;
        double y = MID_Y - p.up() * BLOCK + p.side() * 20 + dy;   // to the side is towards the viewer: a little lower
        if (x < 0 || y < 0 || x > WIDTH - size || y > HEIGHT - size || ms > loop - 700) return;
        out.add(new Object[]{(int) Math.round(x - size / 2.0), (int) Math.round(y - size / 2.0), size, String.format(Locale.ROOT, "#%06x", color & 0xFFFFFF), ms});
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
