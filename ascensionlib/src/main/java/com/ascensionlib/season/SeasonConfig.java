package com.ascensionlib.season;

import com.ascensionlib.AscensionLib;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code config/ascensionlib-season.json}: whether a season runs, its first day, and the few things that depend on the server (docs/SEASON.md). Off until
 * somebody switches it on. A file that cannot be read means off, never a guess. {@code off} names single parts that should stay away.
 */
public record SeasonConfig(boolean enabled, LocalDate firstDay, double share, List<Spot> marks, List<Spot> baskets, List<Spot> lanterns, Map<String, Integer> welcome,
                           Map<Integer, String> cosmetics, String title, String finaleGift, Set<String> off) {
    /** A place the season uses, by a name of its own. */
    public record Spot(String id, String dimension, double x, double y, double z) {}

    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** {@code firstDay} is null until it is set. */
    public static final SeasonConfig DEFAULT = new SeasonConfig(false, null, SeasonRules.SHARE, List.of(), List.of(), List.of(),
            ordered("cobblemon:poke_ball", 20, "cobblemon:potion", 5, "cobblemon:revive", 2), Map.of(10, "little_lamp", 40, "comet_cloak"),
            "e2027:title_star_friend", "hand_of_the_star", Set.of());

    private static volatile SeasonConfig current = DEFAULT;

    public static SeasonConfig current() { return current; }

    /** Whether this single part of the season is wanted. */
    public boolean on(String part) { return !off.contains(part); }

    private static Map<String, Integer> ordered(String a, int na, String b, int nb, String c, int nc) {
        var out = new LinkedHashMap<String, Integer>();
        out.put(a, na);
        out.put(b, nb);
        out.put(c, nc);
        return java.util.Collections.unmodifiableMap(out);
    }

    static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("ascensionlib-season.json"); }

    /** Reads the file (writing one with the defaults when there is none) and makes the result current. */
    static SeasonConfig load(Path file) {
        var problems = new ArrayList<String>();
        var read = DEFAULT;
        try {
            if (Files.exists(file)) read = parse(GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class), problems);
            else write(file, DEFAULT.toJson());
        } catch (IOException | JsonParseException | IllegalStateException failure) {
            problems.add("could not read or write it: " + failure.getMessage() + " (the season stays off)");
        }
        for (var problem : problems) LOG.warn("config/{}: {}", file.getFileName(), problem);
        current = read;
        return read;
    }

    /** Switches the season on or off in the file as well, changing nothing else in it. */
    static SeasonConfig enable(Path file, boolean on) throws IOException {
        JsonObject root;
        try {
            root = Files.exists(file) ? GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class) : DEFAULT.toJson();
        } catch (JsonParseException unreadable) {
            throw new IOException("the file is not valid JSON; correct it first", unreadable);
        }
        if (root == null) root = DEFAULT.toJson();
        root.addProperty("enabled", on);
        write(file, root);
        return load(file);
    }

    static SeasonConfig parse(JsonObject root, List<String> problems) {
        if (root == null) { problems.add("the file is empty (the season stays off)"); return DEFAULT; }
        LocalDate first = null;
        String day = text(root, "firstDay", "");
        if (!day.isEmpty()) try {
            first = LocalDate.parse(day);
            if (!SeasonDates.isMonday(first)) { problems.add("firstDay " + day + " is not a Monday (the season stays off)"); first = null; }
        } catch (DateTimeException bad) {
            problems.add("firstDay '" + day + "' is not a date like 2027-01-04 (the season stays off)");
        }
        double share = number(root, "share", SeasonRules.SHARE, problems);
        if (!(share >= 0.5 && share <= 3)) { problems.add("share must be from 0.5 to 3; using " + SeasonRules.SHARE); share = SeasonRules.SHARE; }
        var welcome = new LinkedHashMap<String, Integer>();
        if (root.has("welcome") && root.get("welcome").isJsonObject()) {
            for (var entry : root.getAsJsonObject("welcome").entrySet()) {
                int amount = whole(entry.getValue());
                if (amount >= 1 && amount <= 640) welcome.put(entry.getKey(), amount);
                else problems.add("welcome." + entry.getKey() + " must be from 1 to 640; left out");
            }
        } else welcome.putAll(DEFAULT.welcome);
        var cosmetics = new LinkedHashMap<>(DEFAULT.cosmetics);
        if (root.has("cosmetics") && root.get("cosmetics").isJsonObject())
            for (int step : SeasonRules.STEPS) {
                String id = text(root.getAsJsonObject("cosmetics"), Integer.toString(step), "");
                if (!id.isEmpty()) cosmetics.put(step, id);
            }
        var off = new java.util.LinkedHashSet<String>();
        if (root.has("off") && root.get("off").isJsonArray())
            for (var part : root.getAsJsonArray("off")) if (part.isJsonPrimitive()) off.add(part.getAsString());
        boolean enabled = root.has("enabled") && root.get("enabled").isJsonPrimitive() && root.get("enabled").getAsBoolean();
        return new SeasonConfig(enabled, first, share, spots(root, "marks", problems), spots(root, "baskets", problems), spots(root, "lanterns", problems),
                java.util.Collections.unmodifiableMap(welcome), Map.copyOf(cosmetics), text(root, "title", DEFAULT.title), text(root, "finaleGift", DEFAULT.finaleGift), Set.copyOf(off));
    }

    private static List<Spot> spots(JsonObject root, String name, List<String> problems) {
        var out = new ArrayList<Spot>();
        if (!root.has(name) || !root.get(name).isJsonArray()) return List.of();
        int n = 0;
        for (var entry : root.getAsJsonArray(name)) {
            n++;
            if (!entry.isJsonObject()) { problems.add(name + " " + n + " is not a place; left out"); continue; }
            var spot = entry.getAsJsonObject();
            double x = number(spot, "x", Double.NaN, problems), y = number(spot, "y", Double.NaN, problems), z = number(spot, "z", Double.NaN, problems);
            if (Double.isNaN(x + y + z)) { problems.add(name + " " + n + " needs x, y and z; left out"); continue; }
            out.add(new Spot(text(spot, "id", Integer.toString(n)), text(spot, "dimension", "minecraft:overworld"), x, y, z));
        }
        return List.copyOf(out);
    }

    private static String text(JsonObject root, String name, String otherwise) {
        return root.has(name) && root.get(name).isJsonPrimitive() ? root.get(name).getAsString().strip() : otherwise;
    }

    private static double number(JsonObject root, String name, double otherwise, List<String> problems) {
        if (!root.has(name)) return otherwise;
        try {
            return root.get(name).getAsDouble();
        } catch (RuntimeException bad) {
            problems.add(name + " is not a number");
            return otherwise;
        }
    }

    private static int whole(JsonElement value) {
        try { return value.getAsInt(); } catch (RuntimeException bad) { return -1; }
    }

    JsonObject toJson() {
        var root = new JsonObject();
        root.addProperty("_about", "The season. enabled false: nothing of it exists. firstDay must be a Monday (2027-01-04); it opens at 7 pm New York time. See docs/SEASON.md.");
        root.addProperty("enabled", enabled);
        root.addProperty("firstDay", firstDay == null ? "" : firstDay.toString());
        root.addProperty("share", share);
        root.add("marks", spots(marks));
        root.add("baskets", spots(baskets));
        root.add("lanterns", spots(lanterns));
        var items = new JsonObject();
        welcome.forEach(items::addProperty);
        root.add("welcome", items);
        var looks = new JsonObject();
        cosmetics.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> looks.addProperty(Integer.toString(e.getKey()), e.getValue()));
        root.add("cosmetics", looks);
        root.addProperty("title", title);
        root.addProperty("finaleGift", finaleGift);
        var parts = new JsonArray();
        off.stream().sorted().forEach(parts::add);
        root.add("off", parts);
        return root;
    }

    private static JsonArray spots(List<Spot> spots) {
        var out = new JsonArray();
        for (var spot : spots) out.add(GSON.toJsonTree(spot));
        return out;
    }

    private static void write(Path file, JsonObject root) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        var temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(root) + "\n", StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
