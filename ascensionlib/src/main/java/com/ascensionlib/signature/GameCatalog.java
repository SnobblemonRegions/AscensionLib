package com.ascensionlib.signature;

import com.ascensionlib.signature.lua.Catalog;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Which effects and sounds animation scripts may use: read once from the Cobblemon jar on this server, so it always fits the installed version. Only
 * effects that end by themselves within {@value #MOST_SECONDS} seconds are taken; a looping one would stay in the world for good.
 */
final class GameCatalog {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Signature");
    private static final double MOST_SECONDS = 5;
    private static volatile Catalog catalog = new Catalog(Catalog.VANILLA, Catalog.VANILLA_SOUNDS);
    private static volatile List<String> effects = List.of(), sounds = List.of();

    private GameCatalog() {}

    static Catalog get() { return catalog; }
    /** Sorted, for the browser. */
    static List<String> effects() { return effects; }
    static List<String> sounds() { return sounds; }

    static void load() {
        var fx = new TreeSet<>(Catalog.VANILLA);
        var snd = new TreeSet<>(Catalog.VANILLA_SOUNDS);
        var mod = FabricLoader.getInstance().getModContainer("cobblemon").orElse(null);
        if (mod != null) {
            mod.findPath("assets/cobblemon/bedrock/particles").ifPresent(root -> {
                try (var files = Files.walk(root)) {
                    files.filter(f -> f.toString().endsWith(".json")).forEach(f -> {
                        String id = ending(f);
                        if (id != null) fx.add(id);
                    });
                } catch (IOException e) {
                    LOG.warn("Cobblemon's particles could not be read; animation scripts have only Minecraft's own", e);
                }
            });
            mod.findPath("assets/cobblemon/sounds.json").ifPresent(f -> {
                try {
                    // the moves' own sounds; cries, music and menu sounds are left out
                    for (var name : object(f).keySet()) if (name.startsWith("move.") || name.startsWith("impact.")) snd.add(name);
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Cobblemon's sounds could not be read", e);
                }
            });
        }
        effects = List.copyOf(fx);
        sounds = List.copyOf(snd);
        catalog = new Catalog(new java.util.HashSet<>(fx), new java.util.HashSet<>(snd));
        LOG.info("Signature moves: scripts can use {} effects and {} sounds", fx.size(), snd.size());
    }

    /** The effect's name without "cobblemon:", or null when it does not end by itself or is not a plain effect. */
    private static String ending(Path file) {
        try {
            var effect = object(file).getAsJsonObject("particle_effect");
            String id = effect.getAsJsonObject("description").get("identifier").getAsString();
            var once = effect.getAsJsonObject("components").getAsJsonObject("minecraft:emitter_lifetime_once");
            if (once == null || !id.matches("cobblemon:[a-z0-9_]{1,60}")) return null;
            var time = once.get("active_time");
            if (time != null && (!time.getAsJsonPrimitive().isNumber() || time.getAsDouble() > MOST_SECONDS)) return null;
            return id.substring("cobblemon:".length());
        } catch (IOException | RuntimeException odd) {
            return null;
        }
    }

    private static JsonObject object(Path file) throws IOException {
        try (Reader in = Files.newBufferedReader(file)) { return JsonParser.parseReader(in).getAsJsonObject(); }
    }
}
