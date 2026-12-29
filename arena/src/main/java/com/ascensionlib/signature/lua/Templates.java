package com.ascensionlib.signature.lua;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Ready-made animations to start from (resources {@code ascensionlib/signature/<id>.lua}), dressed in the colour, hit effect and sound of a type. */
public final class Templates {
    private Templates() {}

    public static final List<String> IDS = List.of("beam", "barrage", "meteor", "spiral", "nova", "slash", "vortex", "lightning");

    private static final Map<String, String> TYPE_COLORS = Map.ofEntries(Map.entry("normal", "silver"), Map.entry("fire", "orange"), Map.entry("water", "blue"), Map.entry("electric", "yellow"),
            Map.entry("grass", "green"), Map.entry("ice", "cyan"), Map.entry("fighting", "red"), Map.entry("poison", "purple"), Map.entry("ground", "brown"), Map.entry("flying", "#9db7f5"),
            Map.entry("psychic", "pink"), Map.entry("bug", "lime"), Map.entry("rock", "#b8a038"), Map.entry("ghost", "#735797"), Map.entry("dragon", "#6f35fc"), Map.entry("dark", "black"),
            Map.entry("steel", "#8fa3b8"), Map.entry("fairy", "#ee99ac"));

    /** The colour name (or #rrggbb) an animation starts with for a type. */
    public static String color(String type) { return TYPE_COLORS.getOrDefault(type, "white"); }

    /** Which template a script still is, whatever its settings say, or "" once its code was changed. */
    public static String which(String script) {
        String blank = Knob.blanked(script);
        for (String id : IDS) if (Knob.blanked(of(id, "normal")).equals(blank)) return id;
        return "";
    }

    /** Another template that keeps the colours, hit effect and sound of the script before it. */
    public static String carry(String id, String type, String before, Catalog catalog) {
        String out = of(id, type);
        var had = Knob.of(before, catalog);
        for (var kind : new Knob.Kind[]{Knob.Kind.COLOR, Knob.Kind.EFFECT, Knob.Kind.SOUND, Knob.Kind.SHAPE}) {
            var values = had.stream().filter(k -> k.kind() == kind).map(Knob::value).toList();
            var knobs = Knob.of(out, catalog).stream().filter(k -> k.kind() == kind).toList();
            for (int i = 0; i < Math.min(values.size(), knobs.size()); i++) out = knobs.get(i).set(out, values.get(i), catalog);
        }
        return out;
    }

    /** The script in another type's colour, hit effect and sound, wherever it still has those of the old type. */
    public static String redress(String script, String from, String to, Catalog catalog) {
        for (var k : Knob.of(script, catalog)) {
            String now = switch (k.kind()) {
                case COLOR -> k.value().equals(color(from)) ? color(to) : k.value();
                case EFFECT -> k.value().equals("impact_" + from) ? "impact_" + to : k.value();
                case SOUND -> k.value().equals("impact." + from) ? "impact." + to : k.value();
                case SHAPE -> k.value().equals(Sprites.ofType(from)) ? Sprites.ofType(to) : k.value();
                case NUMBER -> k.value();
            };
            if (!now.equals(k.value())) script = k.set(script, now, catalog);
        }
        return script;
    }

    public static String of(String id, String type) {
        if (!IDS.contains(id)) id = IDS.get(0);
        boolean known = TYPE_COLORS.containsKey(type);
        try (var in = Templates.class.getResourceAsStream("/ascensionlib/signature/" + id + ".lua")) {
            if (in == null) throw new IllegalStateException("The animation template " + id + " is missing from the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").stripTrailing().replace("@COLOR", TYPE_COLORS.getOrDefault(type, "white"))
                    .replace("@SHAPE", Sprites.ofType(type)).replace("@HIT", "impact_" + (known ? type : "normal")).replace("@SOUND", "impact." + (known ? type : "normal"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
