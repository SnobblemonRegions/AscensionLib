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

    public static String of(String id, String type) {
        if (!IDS.contains(id)) id = IDS.get(0);
        boolean known = TYPE_COLORS.containsKey(type);
        try (var in = Templates.class.getResourceAsStream("/ascensionlib/signature/" + id + ".lua")) {
            if (in == null) throw new IllegalStateException("The animation template " + id + " is missing from the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").stripTrailing().replace("@COLOR", TYPE_COLORS.getOrDefault(type, "white"))
                    .replace("@HIT", "impact_" + (known ? type : "normal")).replace("@SOUND", "impact." + (known ? type : "normal"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
