package com.ascensionlib.signature.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The drawn particles of signature moves: a shape in a colour that moves the way such a thing does. Cobblemon's own particle player shows them, from effect files in the
 * server's resource pack ({@link #files()}); a client without the pack skips an effect it does not know, so a move keeps its dust there.
 *
 * <p>The pictures are drawn by tools/signature_fx_art.py: per shape one sheet, 4 frames across and a row per colour of {@link #PALETTE}, in that order.
 */
public final class Sprites {
    private Sprites() {}

    /** How a shape moves once it is there. */
    public enum Motion { STILL, RISE, FALL, SPIN }

    /**
     * @param life  seconds one is seen
     * @param speed blocks a second it starts with, in any direction
     * @param pull  blocks per second per second, up (or down when negative)
     * @param drag  how fast it slows down
     * @param turn  degrees a second
     */
    public record Shape(String id, Motion motion, double life, double speed, double pull, double drag, int turn) {}

    public static final List<Shape> SHAPES = List.of(new Shape("sparkle", Motion.SPIN, 0.55, 0.3, 0, 1, 90), new Shape("star", Motion.SPIN, 0.7, 0.6, 0, 1, 220), new Shape("fire", Motion.RISE, 0.6, 0.3, 4, 1.5, 0),
            new Shape("drop", Motion.FALL, 0.6, 0.6, -9, 0.5, 0), new Shape("bubble", Motion.RISE, 0.9, 0.5, 1.6, 1.5, 0), new Shape("snow", Motion.FALL, 1.0, 0.5, -1.2, 1.2, 80), new Shape("crystal", Motion.SPIN, 0.7, 0.2, 0, 1, 60),
            new Shape("leaf", Motion.FALL, 1.0, 0.9, -1.8, 1.6, 200), new Shape("petal", Motion.FALL, 1.1, 0.8, -1.3, 1.6, 150), new Shape("zap", Motion.STILL, 0.3, 0.1, 0, 1, 0), new Shape("stone", Motion.FALL, 0.7, 1.0, -12, 0.3, 160),
            new Shape("puff", Motion.RISE, 0.9, 0.4, 0.9, 2, 20), new Shape("love", Motion.RISE, 0.9, 0.3, 1.4, 1, 0), new Shape("skull", Motion.RISE, 0.9, 0.3, 1.2, 1, 0));

    private static final Map<String, Shape> BY_ID = new LinkedHashMap<>();
    static { for (var s : SHAPES) BY_ID.put(s.id(), s); }

    /** The colours that are drawn: the scripts' named ones and those of the types that have none of their own. Any other colour takes the nearest. */
    public static final Map<String, Integer> PALETTE = new LinkedHashMap<>();
    static {
        for (var n : List.of("red", "orange", "gold", "yellow", "lime", "green", "teal", "cyan", "blue", "navy", "purple", "violet", "pink", "white", "silver", "brown", "black")) PALETTE.put(n, Catalog.COLORS.get(n));
        PALETTE.put("sky", 0x9DB7F5);
        PALETTE.put("sand", 0xB8A038);
        PALETTE.put("dusk", 0x735797);
        PALETTE.put("indigo", 0x6F35FC);
        PALETTE.put("iron", 0x8FA3B8);
        PALETTE.put("rose", 0xEE99AC);
    }

    private static final Map<String, String> TYPES = Map.ofEntries(Map.entry("normal", "star"), Map.entry("fire", "fire"), Map.entry("water", "drop"), Map.entry("electric", "zap"), Map.entry("grass", "leaf"), Map.entry("ice", "snow"),
            Map.entry("fighting", "star"), Map.entry("poison", "bubble"), Map.entry("ground", "stone"), Map.entry("flying", "puff"), Map.entry("psychic", "sparkle"), Map.entry("bug", "leaf"), Map.entry("rock", "stone"),
            Map.entry("ghost", "skull"), Map.entry("dragon", "crystal"), Map.entry("dark", "puff"), Map.entry("steel", "crystal"), Map.entry("fairy", "love"));

    /** How many a pop throws, and from which size on the large pictures are used. */
    public static final int POP = 10;
    static final double LARGE = 1.3;

    public static Shape shape(String id) { return BY_ID.get(id); }

    /** The shape a type's animations start with. */
    public static String ofType(String type) { return TYPES.getOrDefault(type, "sparkle"); }

    /** The drawn colour nearest to this one. */
    public static String colour(int rgb) {
        String best = "white";
        long least = Long.MAX_VALUE;
        for (var e : PALETTE.entrySet()) {
            long r = (e.getValue() >> 16 & 255) - (rgb >> 16 & 255), g = (e.getValue() >> 8 & 255) - (rgb >> 8 & 255), b = (e.getValue() & 255) - (rgb & 255), d = 3 * r * r + 4 * g * g + 2 * b * b;
            if (d < least) { least = d; best = e.getKey(); }
        }
        return best;
    }

    /** The effect of the pack that shows it, without its namespace {@code ascensionlib}. */
    public static String effect(Timeline.Event e) { return name(e.what(), colour(e.color()), e.kind() == Timeline.Kind.POP ? "pop" : e.size() >= LARGE ? "large" : "small"); }

    private static String name(String shape, String colour, String how) { return "fx_" + shape + "_" + colour + "_" + how; }

    /** Every effect file for the pack: path to content. */
    public static Map<String, byte[]> files() {
        var out = new LinkedHashMap<String, byte[]>();
        for (var s : SHAPES) {
            int row = 0;
            for (var c : PALETTE.keySet()) {
                for (var how : List.of("small", "large", "pop")) out.put("assets/ascensionlib/bedrock/particles/fx/" + s.id() + "/" + c + "_" + how + ".particle.json", file(s, name(s.id(), c, how), row, how).toString().getBytes(StandardCharsets.UTF_8));
                row++;
            }
        }
        return out;
    }

    private static JsonObject file(Shape s, String name, int row, String how) {
        boolean pop = how.equals("pop");
        var parts = new JsonObject();
        parts.add("minecraft:emitter_lifetime_once", of("active_time", 0.1));
        parts.add("minecraft:emitter_rate_instant", of("num_particles", pop ? POP : 1));
        var from = of("radius", pop ? 0.25 : 0.05);
        from.addProperty("direction", "outwards");
        parts.add("minecraft:emitter_shape_sphere", from);
        parts.add("minecraft:particle_lifetime_expression", of("max_lifetime", "math.random(" + round(s.life() * 0.8) + ", " + round(s.life() * 1.2) + ")"));
        if (pop) parts.addProperty("minecraft:particle_initial_speed", "math.random(4, 8)");
        else parts.addProperty("minecraft:particle_initial_speed", s.speed());
        var motion = new JsonObject();
        motion.add("linear_acceleration", list(0, s.pull(), 0));
        motion.addProperty("linear_drag_coefficient", pop ? 3 + s.drag() : s.drag());
        parts.add("minecraft:particle_motion_dynamic", motion);
        if (s.turn() > 0) {
            var spin = of("rotation", "math.random(0, 360)");
            spin.addProperty("rotation_rate", "math.random(" + -s.turn() + ", " + s.turn() + ")");
            parts.add("minecraft:particle_initial_spin", spin);
        }
        double size = switch (how) { case "small" -> 0.16; case "large" -> 0.3; default -> 0.22; };
        var look = of("facing_camera_mode", "rotate_xyz");
        look.add("size", list(size, size));
        var frames = new JsonObject();
        frames.add("base_UV", list(0, 16 * row));
        frames.add("size_UV", list(16, 16));
        frames.add("step_UV", list(16, 0));
        frames.addProperty("frames_per_second", 8);
        frames.addProperty("max_frame", 4);
        frames.addProperty("stretch_to_lifetime", true);
        var uv = of("texture_width", 64);
        uv.addProperty("texture_height", 16 * PALETTE.size());
        uv.add("flipbook", frames);
        look.add("uv", uv);
        parts.add("minecraft:particle_appearance_billboard", look);

        var paint = of("material", "particles_alpha");
        paint.addProperty("texture", "ascensionlib:textures/particles/fx/" + s.id());
        var about = of("identifier", "ascensionlib:" + name);
        about.add("basic_render_parameters", paint);
        var effect = new JsonObject();
        effect.add("description", about);
        effect.add("components", parts);
        var file = of("format_version", "1.10.0");
        file.add("particle_effect", effect);
        return file;
    }

    private static double round(double d) { return Math.round(d * 100) / 100.0; }

    private static JsonArray list(Number... all) {
        var a = new JsonArray();
        for (var n : all) a.add(n);
        return a;
    }

    private static JsonObject of(String key, Object value) {
        var o = new JsonObject();
        if (value instanceof Number n) o.addProperty(key, n); else o.addProperty(key, value.toString());
        return o;
    }
}
