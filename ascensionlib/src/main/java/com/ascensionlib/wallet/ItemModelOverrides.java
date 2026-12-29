package com.ascensionlib.wallet;

import com.cobbleascend.domain.v1.CurrencyItems;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The server resource pack's half of the item art, with no Polymer in it so it can be tested alone. The items are vanilla items with a
 * {@code custom_model_data} number (1.21.1 has no item model component), so each base item's model file
 * {@code assets/minecraft/models/item/<base>.json} must carry one {@code overrides} entry per number. Two packs that both ship the same
 * base item's file overwrite each other whole, so the entries are MERGED into whatever file is already there instead of replacing it.
 */
public final class ItemModelOverrides {
    public static final String NAMESPACE = "ascensionlib";
    public static final String MODEL_DIRECTORY = "assets/minecraft/models/item/";

    /**
     * The World Boss dome's glass panels, drawn by CobbleRaids as item displays of this vanilla item with these model numbers: three
     * swirl variants, then the flash a panel shows when someone crosses the wall. CobbleRaids's {@code WorldBossDome} hard-codes the same
     * numbers, so they are frozen like every other model number here.
     */
    public static final String DOME_BASE = "ender_eye";
    public static final int DOME_FIRST_MODEL = 8201;
    public static final int DOME_VARIANTS = 4;
    /**
     * The placed Research Bench's states (research/BenchDisplays.Lamp, in order): child models of the Bench's model with animated screen and
     * glow textures (tools/bench_art.py STATE_FIRST_MODEL, STATES). On the Bench's base item, after every lower number: model numbers match
     * as "at least", so the last match wins and the highest numbers go last.
     */
    public static final int BENCH_STATE_FIRST_MODEL = 8211;
    public static final java.util.List<String> BENCH_STATES = java.util.List.of("idle", "studying", "ready");

    /**
     * The Jirachi statue of the Wishing Shrine: no item of its own, one model (tools/jirachi_art.py) that station/LandmarkCommands draws with an
     * item display of this base item, scaled up. Frozen like the other numbers.
     */
    public static final String STATUE_BASE = "knowledge_book";
    public static final int STATUE_MODEL = 8301;
    /** The statue standing and smiling (it otherwise meditates): it wears this for a while after a wish. A pack from before it shows the other one (numbers match "at least"). */
    public static final int STATUE_HAPPY_MODEL = 8302;
    /** The statue holding the cord of wish tags out while a wish turns, eyes open; then the same, smiling. */
    public static final int STATUE_PRESENT_MODEL = 8303;
    public static final int STATUE_CHEER_MODEL = 8304;
    /**
     * The wish tags that hang from that cord (tools/wish_tag_art.py): a model per paper (left, middle, right) and face (the five symbols in
     * station/RiteScript's order, then the blank one), numbered {@code FIRST + paper * faces + face}. Frozen; after the statue, as higher numbers go last.
     */
    public static final int WISH_TAG_FIRST_MODEL = 8311;
    /** The lit eyes of a placed Regigigas trophy, drawn over it at full brightness (tools/trophy_art.py; the trophy itself is its item's model, 8331). */
    public static final int TROPHY_EYES_MODEL = 8332;
    public static final java.util.List<String> WISH_TAG_PAPERS = java.util.List.of("teal", "gold", "rose");
    public static final java.util.List<String> WISH_TAG_FACES = java.util.List.of("star", "comet", "moon", "cloud", "spark", "blank");

    /**
     * The models of the Charting Atlas and its gate (tools/atlas_model.py), one per part that is drawn or moved by itself, as item displays of
     * this item (atlas/AtlasModels). Leather horse armour because the game colours its model by the item's dye: the gate's grey parts take the
     * Charter's colour. Frozen numbers, in this order.
     */
    public static final String ATLAS_PART_BASE = "leather_horse_armor";
    public static final int ATLAS_PART_FIRST_MODEL = 8301;
    public static final java.util.List<String> ATLAS_PARTS = java.util.List.of("atlas_isle", "atlas_glow", "atlas_water", "atlas_lid",
            "atlas_globe", "atlas_orbit", "atlas_stars", "atlas_beam", "atlas_gate", "atlas_gate_glow", "atlas_gate_shards",
            "atlas_gate_vortex", "atlas_gate_window", "atlas_isle_side", "atlas_lid_side", "atlas_gate_side");

    /** The stars over a Starcrowned boss (atlas/ExpeditionCrown), burning and out: more models of {@link #ATLAS_PART_BASE}, after its last number. */
    public static final int CROWN_FIRST_MODEL = 8321;
    public static final java.util.List<String> CROWN_STARS = java.util.List.of("crown_star", "crown_star_out");

    /** The dark shape that crosses the sky of the second torn Charter (atlas/TornShadow), one flat picture for each part that moves by itself. */
    public static final int SKY_FIRST_MODEL = 8331;
    public static final java.util.List<String> SKY_SHAPE = java.util.List.of("sky_shape_body", "sky_shape_left", "sky_shape_right");

    /**
     * The balls on the dials of the Meridian Gate (expedition/GateConsoleMenu), in {@link com.cobbleascend.domain.v1.MeridianGate.Symbol}'s order: Cobblemon's
     * own item models on a vanilla item. A real ball would do but for its tooltip: Cobblemon's client writes the catch rate under every item of its own, and
     * no component turns that off. Without the pack the dial shows a snowball.
     */
    public static final String DIAL_BASE = "snowball";
    public static final int DIAL_FIRST_MODEL = 8341;

    private ItemModelOverrides() {}

    /** The overrides AscensionLib needs, by base item name (without the namespace): every material, its voucher form when tradable, the Dex and the Research Journal. */
    public static Map<String, JsonArray> required() {
        var byBase = new LinkedHashMap<String, JsonArray>();
        for (var spec : CurrencyItems.all().values()) {
            var list = byBase.computeIfAbsent(baseName(spec.baseItem()), k -> new JsonArray());
            list.add(entry(spec.model(), spec.material().id()));
            if (spec.tradable()) list.add(entry(spec.model() + CurrencyItems.VOUCHER_MODEL_OFFSET, spec.material().id() + "_voucher"));
        }
        var dex = CurrencyItems.dex();
        byBase.computeIfAbsent(baseName(dex.baseItem()), k -> new JsonArray()).add(entry(dex.model(), "ascension_dex"));
        var journal = CurrencyItems.journal();
        byBase.computeIfAbsent(baseName(journal.baseItem()), k -> new JsonArray()).add(entry(journal.model(), "research_journal"));
        var bench = CurrencyItems.bench();
        byBase.computeIfAbsent(baseName(bench.baseItem()), k -> new JsonArray()).add(entry(bench.model(), "research_bench"));
        var reclaimer = CurrencyItems.reclaimer();
        byBase.computeIfAbsent(baseName(reclaimer.baseItem()), k -> new JsonArray()).add(entry(reclaimer.model(), "reclaimer"));
        var altar = CurrencyItems.altar();
        byBase.computeIfAbsent(baseName(altar.baseItem()), k -> new JsonArray()).add(entry(altar.model(), "wager_altar"));
        var atlas = CurrencyItems.atlas();
        byBase.computeIfAbsent(baseName(atlas.baseItem()), k -> new JsonArray()).add(entry(atlas.model(), "charting_atlas"));
        CurrencyItems.tickets().forEach((floor, ticket) -> byBase.computeIfAbsent(baseName(ticket.baseItem()), k -> new JsonArray())
                .add(entry(ticket.model(), "capture_ticket_" + floor.name().toLowerCase(java.util.Locale.ROOT))));
        // after the tickets, which share paper: the higher number goes last
        var charter = CurrencyItems.charter();
        var charters = byBase.computeIfAbsent(baseName(charter.baseItem()), k -> new JsonArray());
        charters.add(entry(charter.model(), "charter"));
        for (var type : com.cobbleascend.domain.Rules.TYPES) charters.add(entry(CurrencyItems.charterModel(type), "charter_" + type));
        var dome = byBase.computeIfAbsent(DOME_BASE, k -> new JsonArray());
        for (int variant = 0; variant < DOME_VARIANTS; variant++) dome.add(entry(DOME_FIRST_MODEL + variant, "world_event_dome_" + variant));
        var states = byBase.computeIfAbsent(baseName(bench.baseItem()), k -> new JsonArray());
        for (int i = 0; i < BENCH_STATES.size(); i++) states.add(entry(BENCH_STATE_FIRST_MODEL + i, "research_bench_" + BENCH_STATES.get(i)));
        byBase.computeIfAbsent(STATUE_BASE, k -> new JsonArray()).add(entry(STATUE_MODEL, "jirachi_statue"));
        byBase.computeIfAbsent(STATUE_BASE, k -> new JsonArray()).add(entry(STATUE_HAPPY_MODEL, "jirachi_statue_happy"));
        byBase.computeIfAbsent(STATUE_BASE, k -> new JsonArray()).add(entry(STATUE_PRESENT_MODEL, "jirachi_statue_present"));
        byBase.computeIfAbsent(STATUE_BASE, k -> new JsonArray()).add(entry(STATUE_CHEER_MODEL, "jirachi_statue_cheer"));
        var tags = byBase.computeIfAbsent(STATUE_BASE, k -> new JsonArray());
        for (int paper = 0; paper < WISH_TAG_PAPERS.size(); paper++) {
            for (int face = 0; face < WISH_TAG_FACES.size(); face++) {
                tags.add(entry(WISH_TAG_FIRST_MODEL + paper * WISH_TAG_FACES.size() + face,
                        "wish_tag_" + WISH_TAG_PAPERS.get(paper) + "_" + WISH_TAG_FACES.get(face)));
            }
        }
        var parts = byBase.computeIfAbsent(ATLAS_PART_BASE, k -> new JsonArray());
        for (int i = 0; i < ATLAS_PARTS.size(); i++) parts.add(entry(ATLAS_PART_FIRST_MODEL + i, ATLAS_PARTS.get(i)));
        for (int i = 0; i < CROWN_STARS.size(); i++) parts.add(entry(CROWN_FIRST_MODEL + i, CROWN_STARS.get(i)));
        var trophy = CurrencyItems.trophy();
        byBase.computeIfAbsent(baseName(trophy.baseItem()), k -> new JsonArray()).add(entry(trophy.model(), "regigigas_trophy"));
        byBase.computeIfAbsent(baseName(trophy.baseItem()), k -> new JsonArray()).add(entry(TROPHY_EYES_MODEL, "regigigas_trophy_eyes"));
        for (int i = 0; i < SKY_SHAPE.size(); i++) parts.add(entry(SKY_FIRST_MODEL + i, SKY_SHAPE.get(i)));
        var dials = byBase.computeIfAbsent(DIAL_BASE, k -> new JsonArray());
        for (var symbol : com.cobbleascend.domain.v1.MeridianGate.Symbol.values())
            dials.add(entry(DIAL_FIRST_MODEL + symbol.ordinal(), "cobblemon", symbol.item()));
        return byBase;
    }

    /** {@code assets/minecraft/models/item/glowstone_dust.json} for {@code glowstone_dust}. */
    public static String path(String base) {
        return MODEL_DIRECTORY + base + ".json";
    }

    /** The base item name a model path is for, or null when the path is not an item model file. */
    public static String baseOf(String path) {
        if (!path.startsWith(MODEL_DIRECTORY) || !path.endsWith(".json")) return null;
        var name = path.substring(MODEL_DIRECTORY.length(), path.length() - ".json".length());
        return name.indexOf('/') >= 0 ? null : name;
    }

    /**
     * {@code existing} (the file another pack or vanilla already put there, or null) with every entry of {@code ours} added once. Entries
     * another pack owns are untouched and stay first; an entry of ours that is already present is not repeated, so merging twice changes nothing.
     * A custom_model_data number another pack already maps to a DIFFERENT model is a clash and throws: the numbers are frozen, so the owner of
     * that other pack has to move.
     */
    public static byte[] merge(String base, byte[] existing, JsonArray ours) {
        JsonObject model = existing == null ? defaultModel(base) : JsonParser.parseString(new String(existing, StandardCharsets.UTF_8)).getAsJsonObject();
        var overrides = model.has("overrides") ? model.getAsJsonArray("overrides") : new JsonArray();
        for (var wanted : ours) {
            boolean present = false;
            for (var have : overrides) {
                if (number(have.getAsJsonObject()) != number(wanted.getAsJsonObject())) continue;
                if (!have.getAsJsonObject().get("model").equals(wanted.getAsJsonObject().get("model"))) {
                    throw new IllegalStateException("custom_model_data " + number(wanted.getAsJsonObject()) + " on " + base + " is already mapped to "
                            + have.getAsJsonObject().get("model").getAsString() + " by another pack; AscensionLib needs it for "
                            + wanted.getAsJsonObject().get("model").getAsString());
                }
                present = true;
            }
            if (!present) overrides.add(wanted);
        }
        model.add("overrides", sortedByNumber(overrides));
        return (model + "\n").getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The game treats a {@code custom_model_data} predicate as "this number or higher" and lets the LAST matching entry win, so the entries
     * must run from the lowest number to the highest. Appending ours after another pack's larger numbers (a crate's 7286001) would make our
     * 8107 match and beat them. The sort is stable, so entries with equal numbers (a pack listing one twice) keep their order.
     */
    private static JsonArray sortedByNumber(JsonArray overrides) {
        var entries = new java.util.ArrayList<com.google.gson.JsonElement>();
        overrides.forEach(entries::add);
        entries.sort(java.util.Comparator.comparingInt(e -> number(e.getAsJsonObject())));
        var sorted = new JsonArray();
        entries.forEach(sorted::add);
        return sorted;
    }

    private static JsonObject defaultModel(String base) {
        var model = new JsonObject();
        model.addProperty("parent", "minecraft:item/generated");
        var textures = new JsonObject();
        textures.addProperty("layer0", "minecraft:item/" + base);
        model.add("textures", textures);
        return model;
    }

    private static JsonObject entry(int number, String model) {
        return entry(number, NAMESPACE, model);
    }

    private static JsonObject entry(int number, String namespace, String model) {
        var predicate = new JsonObject();
        predicate.addProperty("custom_model_data", number);
        var entry = new JsonObject();
        entry.add("predicate", predicate);
        entry.addProperty("model", namespace + ":item/" + model);
        return entry;
    }

    private static int number(JsonObject entry) {
        var predicate = entry.has("predicate") ? entry.getAsJsonObject("predicate") : null;
        return predicate != null && predicate.has("custom_model_data") ? predicate.get("custom_model_data").getAsInt() : -1;
    }

    private static String baseName(String itemId) {
        int colon = itemId.indexOf(':');
        return colon < 0 ? itemId : itemId.substring(colon + 1);
    }
}
