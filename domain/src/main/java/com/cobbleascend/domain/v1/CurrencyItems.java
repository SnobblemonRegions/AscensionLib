package com.cobbleascend.domain.v1;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Each wallet material as a vanilla item (design/currency-items.json): a base item, a custom model number a server resource pack maps to art, a
 * display name, a colour and lore. Pure data, no Minecraft types; the mod builds and reads the real item stacks from it.
 *
 * <p>An item with no batch is <b>loot form</b>: loot tables hand it out and the server absorbs it into the wallet when it is carried. An item
 * with a batch id is a <b>voucher</b>: minted by a wallet withdrawal, tradable, and redeemed only up to what its batch still has outstanding
 * (so a duplicated stack cannot inflate the currency).
 */
public final class CurrencyItems {
    /** The key of the tag in the item's custom data, under which {@code material} and the optional {@code batch} live. */
    public static final String TAG = "ascensionlib";
    public static final String MATERIAL_KEY = "material";
    public static final String BATCH_KEY = "batch";
    /** A voucher's custom model number is its loot-form number plus this, so the pack can draw the two differently (a paper tag and a seal on a voucher). */
    public static final int VOUCHER_MODEL_OFFSET = 1000;
    /** Every item stacks to this many. */
    public static final int STACK = 64;


    /** @param tradable false keeps the material out of vouchers (Tower Marks) */
    public record Spec(MaterialId material, String baseItem, int model, String name, int color, List<String> lore, boolean tradable, String rarity, String kind, Words words) {}

    /** The AscensionDex item: a base item, a custom model number the pack maps to art, a name, a colour and lore (not a currency, so not in {@link #all()}). */
    public record DexSpec(String baseItem, int model, String name, int color, List<String> lore, String rarity, String kind, Words words) {}

    /** One row of a tooltip's table: what the item is spent on, and what that gives. */
    public record Use(String on, String gives) {}

    /** The words of an item's tooltip: a table of uses, then plain lines. Both are empty for the Charter materials, whose table quotes their costs. */
    public record Words(List<Use> uses, List<String> notes) {}

    /** A rarity tier: the word on the tooltip and its colour (the same colours as the rarity tags on the pages). */
    public record Rarity(String id, String label, int color) {}

    private static final Map<MaterialId, Spec> SPECS = load();
    private static final DexSpec DEX = loadTool("dex");
    private static final DexSpec JOURNAL = loadTool("journal");
    private static final DexSpec CHARTER = loadTool("charter");
    private static final DexSpec BENCH = loadTool("bench");
    private static final DexSpec RECLAIMER = loadTool("reclaimer");
    private static final DexSpec ALTAR = loadTool("altar");
    private static final DexSpec ATLAS = loadTool("atlas");
    private static final DexSpec TROPHY = loadTool("trophy");
    private static final Map<com.cobbleascend.domain.Rarity, DexSpec> TICKETS = loadTickets();
    private static final Map<String, Rarity> RARITIES = loadRarities();

    private CurrencyItems() {}

    public static Spec spec(MaterialId material) {
        return SPECS.get(material);
    }

    /** The Route Charter item (not a currency): its record lives in the store, and its lore is written from that record. */
    public static DexSpec charter() { return CHARTER; }

    /**
     * The model number of a Charter of this type: its ribbon is in the type's colour. They follow the plain Charter's number, in the order of
     * {@code Rules.TYPES} (tools/pixel_art.py charter_types keeps the same order).
     */
    public static int charterModel(String type) {
        int index = com.cobbleascend.domain.Rules.TYPES.indexOf(type);
        if (index < 0) throw new IllegalArgumentException("Unknown type: " + type);
        return CHARTER.model() + 1 + index;
    }

    /** The fee for withdrawing {@code amount} units: a percent ({@link Tunables#withdrawalFeePercent}, 3 by default) taken in the same material, rounded up, so any withdrawal of one or more units costs at least one when the fee is above zero. */
    public static long withdrawalFee(long amount) {
        return amount < 1 ? 0 : (amount * Tunables.current().withdrawalFeePercent() + 99) / 100;
    }

    /** The rarity tier with this id (every item names one that exists; an unknown id falls back to common). */
    public static Rarity rarity(String id) {
        var found = RARITIES.get(id);
        return found != null ? found : RARITIES.get("common");
    }

    public static DexSpec dex() {
        return DEX;
    }

    /** The Research Journal: a tool like the Dex (same shape), opening the Field Research page. */
    public static DexSpec journal() {
        return JOURNAL;
    }

    /** The Research Bench: a tool item that places the Bench (the block and its displays live in the library). */
    public static DexSpec bench() {
        return BENCH;
    }

    /** The Reclaimer: a tool item that places the Reclaimer station (docs/RECLAIMER-AND-ALTAR.md). */
    public static DexSpec reclaimer() {
        return RECLAIMER;
    }

    /** The Wager Altar: a tool item that places the altar station. */
    public static DexSpec altar() {
        return ALTAR;
    }

    /** The Charting Atlas: a tool item that places the atlas station, where Charters are set in stars. */
    public static DexSpec atlas() {
        return ATLAS;
    }

    /** The Regigigas trophy: a keepsake one player wins once and places in their base (docs/EXPEDITIONS-DESIGN.md). */
    public static DexSpec trophy() {
        return TROPHY;
    }

    /** The capture ticket of a floor (Rare, Epic or Legendary), or null for any other rarity: there is no ticket for it. */
    public static DexSpec ticket(com.cobbleascend.domain.Rarity floor) {
        return TICKETS.get(floor);
    }

    /** Every capture ticket, lowest floor first. */
    public static Map<com.cobbleascend.domain.Rarity, DexSpec> tickets() {
        return TICKETS;
    }

    public static Map<MaterialId, Spec> all() {
        return SPECS;
    }

    /** A batch id is a canonical UUID; anything else is not a voucher. */
    public static UUID parseBatch(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Map<String, Rarity> loadRarities() {
        var stream = CurrencyItems.class.getResourceAsStream("/cobbleascend/currency-items.json");
        if (stream == null) throw new IllegalStateException("currency-items.json is missing from the jar");
        var rarities = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("rarities");
        if (rarities == null || !rarities.has("common")) throw new IllegalStateException("currency-items.json needs a rarities table with common");
        var out = new java.util.LinkedHashMap<String, Rarity>();
        for (var entry : rarities.entrySet()) {
            var r = entry.getValue().getAsJsonObject();
            out.put(entry.getKey(), new Rarity(entry.getKey(), r.get("label").getAsString(), Integer.parseInt(r.get("color").getAsString().substring(1), 16)));
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** A tool item (not a currency) from the top-level object {@code key} of currency-items.json: the Dex, the Research Journal. */
    private static DexSpec loadTool(String key) {
        var stream = CurrencyItems.class.getResourceAsStream("/cobbleascend/currency-items.json");
        if (stream == null) throw new IllegalStateException("currency-items.json is missing from the jar");
        var dex = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject(key);
        if (dex == null) throw new IllegalStateException("No " + key + " item in currency-items.json");
        var lore = new java.util.ArrayList<String>();
        dex.getAsJsonArray("lore").forEach(line -> lore.add(line.getAsString()));
        return new DexSpec(dex.get("base").getAsString(), dex.get("model").getAsInt(), dex.get("name").getAsString(),
                Integer.parseInt(dex.get("color").getAsString().substring(1), 16), List.copyOf(lore),
                dex.get("rarity").getAsString(), dex.get("kind").getAsString(), words(dex, ""));
    }

    /** The capture tickets from {@code capture_tickets}: one entry per floor, sharing one lore template where {floor} names the floor. */
    private static Map<com.cobbleascend.domain.Rarity, DexSpec> loadTickets() {
        var stream = CurrencyItems.class.getResourceAsStream("/cobbleascend/currency-items.json");
        if (stream == null) throw new IllegalStateException("currency-items.json is missing from the jar");
        var tickets = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("capture_tickets");
        if (tickets == null) throw new IllegalStateException("No capture_tickets in currency-items.json");
        var out = new EnumMap<com.cobbleascend.domain.Rarity, DexSpec>(com.cobbleascend.domain.Rarity.class);
        for (var floor : com.cobbleascend.domain.Rarity.values()) {
            var t = tickets.getAsJsonObject(floor.name().toLowerCase(java.util.Locale.ROOT));
            if (t == null) continue;
            String word = floor.displayName();                                     // Awakened, not Legendary
            var lore = new java.util.ArrayList<String>();
            tickets.getAsJsonArray("lore").forEach(line -> lore.add(line.getAsString().replace("{floor}", word)));
            out.put(floor, new DexSpec(t.get("base").getAsString(), t.get("model").getAsInt(), t.get("name").getAsString(),
                    Integer.parseInt(t.get("color").getAsString().substring(1), 16), List.copyOf(lore), t.get("rarity").getAsString(), t.get("kind").getAsString(),
                    words(tickets, word)));
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** An item's {@code uses} and {@code notes}, with {floor} filled in. */
    private static Words words(com.google.gson.JsonObject item, String floor) {
        var uses = new java.util.ArrayList<Use>();
        var notes = new java.util.ArrayList<String>();
        if (item.has("uses")) for (var use : item.getAsJsonArray("uses")) {
            var pair = use.getAsJsonArray();
            uses.add(new Use(pair.get(0).getAsString().replace("{floor}", floor), pair.get(1).getAsString().replace("{floor}", floor)));
        }
        if (item.has("notes")) item.getAsJsonArray("notes").forEach(note -> notes.add(note.getAsString().replace("{floor}", floor)));
        return new Words(List.copyOf(uses), List.copyOf(notes));
    }

    private static Map<MaterialId, Spec> load() {
        var stream = CurrencyItems.class.getResourceAsStream("/cobbleascend/currency-items.json");
        if (stream == null) throw new IllegalStateException("currency-items.json is missing from the jar");
        var items = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("items");
        var out = new EnumMap<MaterialId, Spec>(MaterialId.class);
        for (var material : MaterialId.values()) {
            var item = items.getAsJsonObject(material.id());
            if (item == null) throw new IllegalStateException("No currency item for " + material.id());
            var lore = new java.util.ArrayList<String>();
            item.getAsJsonArray("lore").forEach(line -> lore.add(line.getAsString()));
            out.put(material, new Spec(material, item.get("base").getAsString(), item.get("model").getAsInt(), item.get("name").getAsString(),
                    Integer.parseInt(item.get("color").getAsString().substring(1), 16), List.copyOf(lore),
                    !item.has("tradable") || item.get("tradable").getAsBoolean(), item.get("rarity").getAsString(), item.get("kind").getAsString(),
                    words(item, "")));
        }
        return java.util.Collections.unmodifiableMap(out);
    }
}
