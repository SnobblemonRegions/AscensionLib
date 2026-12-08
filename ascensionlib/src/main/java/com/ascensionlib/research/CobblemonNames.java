package com.ascensionlib.research;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.locale.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * English names for Cobblemon's moves, abilities, natures and items on a dedicated server, which has no client language. Read once from
 * Cobblemon's own {@code assets/cobblemon/lang/en_us.json} on the classpath (inside its jar), then from Minecraft's server language for
 * vanilla items; a key neither knows falls back to its id in title case ("swordsdance" becomes "Swordsdance"), so a page never shows a raw key.
 */
public final class CobblemonNames {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Research");
    private static volatile Map<String, String> table;

    private CobblemonNames() {}

    private static Map<String, String> table() {
        var t = table;
        if (t != null) return t;
        synchronized (CobblemonNames.class) {
            if (table != null) return table;
            var map = new HashMap<String, String>();
            try (InputStream in = com.cobblemon.mod.common.Cobblemon.class.getResourceAsStream("/assets/cobblemon/lang/en_us.json")) {
                if (in != null) {
                    JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    for (var e : json.entrySet())
                        if (e.getValue().isJsonPrimitive()) map.put(e.getKey(), e.getValue().getAsString());
                } else LOG.warn("Cobblemon's en_us language file is not on the classpath; the Boss Dossier shows ids instead of names");
            } catch (Exception failure) {
                LOG.warn("Could not read Cobblemon's language file: {}", failure.toString());
            }
            table = Map.copyOf(map);
            return table;
        }
    }

    /** The English text of a translation key, or the key's last segment in title case. */
    public static String of(String key) {
        if (key == null || key.isBlank()) return "";
        var hit = table().get(key);
        if (hit != null) return hit;
        var vanilla = Language.getInstance();
        if (vanilla.has(key)) return vanilla.getOrDefault(key);
        return title(key.substring(key.lastIndexOf('.') + 1));
    }

    public static String move(String id) { return of("cobblemon.move." + id.toLowerCase(Locale.ROOT)); }

    public static String ability(String id) { return of("cobblemon.ability." + id.toLowerCase(Locale.ROOT)); }

    static String title(String id) {
        var words = id.replace('_', ' ').trim().split(" +");
        var out = new StringBuilder();
        for (var w : words) {
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }
}
