package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.WebSprites;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.BenchStudies;
import com.cobbleascend.domain.v1.FieldResearch;
import com.cobbleascend.domain.v1.ResearchException;
import com.cobbleascend.domain.v1.Serums;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The Research Bench page ({@code bench.html}): the study in the capsule, the party to study from, and the serum rack. Every action comes back
 * through a listener here and is checked again on the server: the page names a Pokemon by its UUID and a serum by its id, never an amount or a
 * result, and the player must stand within {@link ResearchBench#REACH} of the Bench they opened.
 */
public final class BenchWeb {
    /** The Bench each player last opened (its site key): the page acts on that Bench only. */
    private static final Map<UUID, String> OPEN = new ConcurrentHashMap<>();
    /** Every page action by its channel, so the test seam ({@link BenchTestCommand}) drives the very handlers the page does. */
    static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private BenchWeb() {}

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.getPlayer().getUUID()));
        on("ascension_bench_ready", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "bench.view", 6, 3)) send(player, null);
        });
        on("ascension_bench_start", (player, o) -> act(player, () -> start(player, WebUi.id(o, "pokemon"), WebUi.str(o, "kind", 16))));
        on("ascension_bench_collect", (player, o) -> act(player, () -> collect(player)));
        on("ascension_bench_recall", (player, o) -> act(player, () -> recall(player)));
        on("ascension_bench_craft", (player, o) -> act(player, () -> {
            var kind = ResearchSerums.kindOf(WebUi.str(o, "serum", 24));
            long count = number(o, "count");
            if (kind.isEmpty() || count < 1 || count > kind.get().limit) return note(false, "Choose a serum and how many.");
            return from(ResearchSerums.craft(player, kind.get(), (int) count));
        }));
        on("ascension_bench_arm", (player, o) -> act(player, () -> {
            var kind = ResearchSerums.kindOf(WebUi.str(o, "serum", 24));
            String family = WebUi.str(o, "family", 64);
            if (kind.isEmpty() || family.isEmpty()) return note(false, "Choose a serum and a family.");
            // the page sends the chosen stats as one comma-separated string ("hp,speed"): its messages carry strings only
            var stats = new ArrayList<Serums.Stat>();
            String chosen = WebUi.str(o, "stats", 96);
            if (chosen.isBlank()) return note(false, "Choose " + kind.get().chosen + " stat" + (kind.get().chosen == 1 ? "" : "s") + " first.");
            for (var part : chosen.split(",")) {
                if (part.isBlank() || stats.size() >= Serums.Stat.values().length) continue;
                try {
                    stats.add(Serums.Stat.fromId(part));
                } catch (RuntimeException bad) {
                    return note(false, "Unknown stat.");
                }
            }
            return from(ResearchSerums.arm(player, kind.get(), family, stats));
        }));
        on("ascension_bench_beacon_craft", (player, o) -> act(player, () -> from(ResearchBeacon.craft(player))));
        on("ascension_bench_beacon_light", (player, o) -> act(player, () -> {
            String species = WebUi.str(o, "species", 64);
            if (species.isEmpty()) return note(false, "Choose a species to light the Beacon for.");
            var lit = ResearchBeacon.light(player, species);
            return lit.ok() ? note(true, "Beacon lit for " + FieldResearchRuntime.display(species) + ". Close the page: the lobby is in chat, and the boss comes in "
                    + ResearchBeacon.LOBBY_TICKS / 20 + " seconds.") : from(lit);
        }));
        on("ascension_bench_disarm", (player, o) -> act(player, () -> {
            String family = WebUi.str(o, "family", 64);
            return family.isEmpty() ? note(false, "Choose a family.") : from(ResearchSerums.disarm(player, family));
        }));
    }

    /** A whole number sent as a JSON number or as a string (the native page sends strings), or -1. */
    static long number(JsonObject o, String key) {
        long n = WebUi.num(o, key);
        if (n >= 0) return n;
        String text = WebUi.str(o, key, 9).trim();
        try {
            return text.isEmpty() ? -1 : Long.parseLong(text);
        } catch (NumberFormatException bad) {
            return -1;
        }
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    /** Opens the page for this Bench. */
    static void open(ServerPlayer player, BenchSites.Site site) {
        if (AscensionApi.store().isEmpty()) {
            player.displayClientMessage(Component.literal("Ascension progression is not running.").withStyle(ChatFormatting.RED), true);
            return;
        }
        OPEN.put(player.getUUID(), site.key());
        if (!WebUi.open(player, "bench.html"))
            player.displayClientMessage(Component.literal("The Bench page needs the Snobblemon client.").withStyle(ChatFormatting.RED), true);
    }

    /** A line for the page's toast. */
    public record Note(boolean ok, String text) {}

    private static Note note(boolean ok, String text) { return new Note(ok, text); }

    private static Note from(ResearchSerums.Result result) { return new Note(result.ok(), result.message()); }

    /** Runs one page action, rate-limited, and answers with the page's data and a note. */
    private static void act(ServerPlayer player, java.util.function.Supplier<Note> action) {
        if (!RateLimit.allow(player.getUUID(), "bench.act", 4, 2)) return;
        Note result;
        try {
            result = action.get();
        } catch (IllegalStateException refused) {
            result = note(false, refused.getMessage());
        }
        if (RaidResearchTestCommand.ENABLED && result != null)
            org.slf4j.LoggerFactory.getLogger("AscensionLib/Test").info("Bench note for {}: {} {}", player.getGameProfile().getName(),
                    result.ok() ? "OK" : "REFUSED", result.text());
        send(player, result);
    }

    /** The Bench the player opened, if it still exists and they stand by it. */
    private static BenchSites.Site site(ServerPlayer player) {
        var server = player.getServer();
        if (server == null) return null;
        var site = BenchSites.of(server).byKey(OPEN.get(player.getUUID()));
        return site != null && ResearchBench.near(player, site) ? site : null;
    }

    // ---- actions -----------------------------------------------------------------------------------------------------------------------------

    private static Note start(ServerPlayer player, String pokemonId, String kindText) {
        var site = site(player);
        if (site == null) return note(false, "Stand by the Bench to start a study.");
        BenchStudies.Kind kind;
        UUID id;
        try {
            kind = BenchStudies.Kind.valueOf(kindText.toUpperCase(Locale.ROOT));
            id = UUID.fromString(pokemonId);
        } catch (IllegalArgumentException bad) {
            return note(false, "Choose a Pokemon and a study.");
        }
        Pokemon pokemon = null;
        for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (p != null && p.getUuid().equals(id)) pokemon = p;
        if (pokemon == null) return note(false, "That Pokemon is not in your party.");
        try {
            var study = FieldResearchRuntime.start(player, pokemon, kind);
            var level = player.serverLevel().getServer().getLevel(site.dimension());
            if (level != null) ResearchBench.occupy(level, site, player.getUUID(), pokemon);
            player.level().playSound(null, site.pos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.6f, 1.6f);
            return note(true, FieldResearchRuntime.display(study.species()) + " is in the capsule: " + ResearchBench.kindName(kind).toLowerCase(Locale.ROOT)
                    + " study, " + ResearchBench.clock(study.remainingMillis(System.currentTimeMillis())) + ".");
        } catch (ResearchException refused) {
            return note(false, refused.detail().startsWith("NEEDS_DUST:")
                    ? (kind == BenchStudies.Kind.OVERNIGHT ? "An " : "A ") + ResearchBench.kindName(kind).toLowerCase(Locale.ROOT) + " study costs " + kind.dustFee + " Resonance Dust to start." : startRefusal(refused.detail()));
        }
    }

    private static Note collect(ServerPlayer player) {
        try {
            var collected = FieldResearchRuntime.collect(player);
            player.sendSystemMessage(Component.literal(collected.message()).withStyle(collected.paid() ? ChatFormatting.AQUA : ChatFormatting.YELLOW));
            var site = site(player);
            if (site != null) player.level().playSound(null, site.pos(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.7f, 1.4f);
            return note(collected.paid(), collected.message());
        } catch (ResearchException refused) {
            return note(false, refused.reason() == ResearchException.Reason.NOT_FINISHED
                    ? "Not finished yet: " + ResearchBench.clock(parse(refused.detail())) + " left." : "Nothing is being studied.");
        }
    }

    private static Note recall(ServerPlayer player) {
        try {
            var study = FieldResearchRuntime.recall(player);
            return note(true, FieldResearchRuntime.display(study.species()) + " recalled: the study ended with nothing learned.");
        } catch (ResearchException refused) {
            return note(false, "Nothing is being studied.");
        }
    }

    private static long parse(String millis) {
        try {
            return Long.parseLong(millis);
        } catch (NumberFormatException bad) {
            return 0;
        }
    }

    /** A refused study, in the player's words. */
    /** Where a player's study shows: "your Bench at 10, 128, 8" or "Alex's Bench at ...", naming any dimension but the overworld. */
    static String where(net.minecraft.server.MinecraftServer server, UUID player) {
        var site = BenchSites.of(server).occupiedBy(player);
        if (site == null) return "";
        String owner = site.landmark() ? "the Research Bench" : site.owner().equals(player) || site.ownerName().isBlank() ? "your Bench" : site.ownerName() + "'s Bench";
        String dimension = site.dimension().equals(net.minecraft.world.level.Level.OVERWORLD) ? ""
                : " in the " + site.dimension().location().getPath().replace('_', ' ');
        return owner + " at " + site.pos().getX() + ", " + site.pos().getY() + ", " + site.pos().getZ() + dimension;
    }

    static String startRefusal(String check) {
        return switch (check) {
            case "PLAYER_BUSY" -> "You already have a study running. Collect or recall it first.";
            case "POKEMON_BUSY" -> "That Pokemon is already being studied.";
            case "UNKNOWN_SPECIES" -> "That species cannot be researched.";
            case "SHARE_FULL" -> "Your research on that species is full. Study another species of the line.";
            case "BOSS_RESEARCH_COMPLETE" -> "Boss research on that species is already complete.";
            case "NO_BOSS_SAMPLE" -> "An analysis needs a Boss Sample of that species. Win its raid to collect one.";
            case "BAD_CLOCK" -> "The server clock looks wrong. Try again later.";
            case "NEEDS_DUST" -> "This study costs Resonance Dust to start.";
            default -> "The study could not start (" + check + ").";
        };
    }

    // ---- the page's data ---------------------------------------------------------------------------------------------------------------------

    /** One way to study a Pokemon: whether it can start, and why not. */
    public record Choice(String kind, boolean ok, String why) {}

    public record Member(String id, String species, String name, int level, boolean shiny, int points, int cap, int familyLevel, int boss,
                         int samples, List<Choice> choices) {}

    public record Kind(String id, String name, int minutes, int labMinutes, int points, int fee) {}

    public record SerumCard(String id, String name, int level, int chosen, int floor, int perfect, String cost, int used, int limit, String period,
                            long resets, long held, boolean open) {}

    /**
     * A line on the arming desk. {@code armable} is false for a line serums never work on (a legendary line, Ditto's), which is listed only for its
     * Beacon; {@code bosses} are its species that have a CobbleRaids raid, for the Beacon tab.
     */
    public record Family(String id, String name, int level, String armed, boolean armable, List<Boss> bosses) {}

    /** A raid species of a line: ready to light a Beacon for, or {@code why} not. */
    public record Boss(String id, String name, boolean ready, String why) {}

    /** The player's Beacons: held, used today of the daily limit, the craft cost and whether it can be crafted, and whether Beacons can be lit here at all. */
    public record Beacon(int held, int used, int perDay, String cost, boolean craftOk, String craftWhy, boolean lightable, boolean lit) {}

    /** {@code where} names the Bench whose capsule shows the study, "" when none does (a study started by command). */
    public record Study(String species, String name, String kind, long started, long ends, boolean here, String where) {}

    public record Page(long now, String owner, boolean mine, Study study, List<Member> party, List<Kind> kinds, List<SerumCard> serums,
                       List<Family> families, int top, int samples, Beacon beacon, Note note) {}

    private static void send(ServerPlayer player, Note note) {
        var store = AscensionApi.store().orElse(null);
        var server = player.getServer();
        if (store == null || server == null) return;
        var id = player.getUUID();
        long now = System.currentTimeMillis();
        var catalog = ResearchCatalog.get();
        var ledger = store.researchLedger(id);
        var samples = store.researchItems(id, FieldResearch.Item.BOSS_SAMPLE);
        var running = store.researchStudy(id);
        var site = BenchSites.of(server).byKey(OPEN.get(id));

        Study study = running.map(s -> new Study(s.species(), FieldResearchRuntime.display(s.species()), s.kind().name().toLowerCase(Locale.ROOT),
                s.startedMillis(), s.endsMillis(), site != null && site.occupantOf(id) != null && s.pokemon().equals(site.occupantOf(id).pokemon()),
                where(server, id))).orElse(null);

        var dustWallet = store.wallet(id);
        var carried = com.ascensionlib.wallet.WalletItems.carriedVouchers(player);
        var party = new ArrayList<Member>();
        var sprites = new ArrayList<String>();
        if (study != null) sprites.add(ResearchWeb.spriteId(study.species()));
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null) continue;
            String species = FieldResearchRuntime.speciesOf(pokemon);
            String normal = com.cobbleascend.domain.v1.ResearchFamilies.normalise(species);
            boolean known = normal != null && catalog.familyOf(normal).isPresent();
            int samplesOf = known ? samples.getOrDefault(normal, 0) : 0;
            var choices = new ArrayList<Choice>();
            for (var kind : BenchStudies.Kind.values()) {
                String why;
                if (pokemon.isBattleClone()) why = "Not available.";
                else if (com.ascensionlib.CraftLocks.locked(pokemon)) why = com.ascensionlib.CraftLocks.REASON;
                else {
                    var check = BenchStudies.startCheck(new BenchStudies.Request(kind, id, pokemon.getUuid(), known ? normal : species, known,
                            known ? ledger.roomFor(catalog, normal) : 0, known ? ledger.bossPercentOf(normal) : 0, samplesOf,
                            pokemon.getPersistentData().getInt(BenchStudies.ZONE_TIER_KEY), running.isPresent(),
                            ResearchLocks.locked(pokemon.getUuid()), now));
                    why = check != BenchStudies.StartCheck.OK ? startRefusal(check.name())
                            : kind.dustFee > 0 && !com.ascensionlib.wallet.WalletItems.canAffordWithCarried(dustWallet, carried, kind.fee())
                            ? "Needs " + kind.dustFee + " Resonance Dust (you have " + (dustWallet.balance(com.cobbleascend.domain.v1.MaterialId.RESONANCE_DUST)
                                    + carried.getOrDefault(com.cobbleascend.domain.v1.MaterialId.RESONANCE_DUST, 0L)) + ")." : "";
                }
                choices.add(new Choice(kind.name().toLowerCase(Locale.ROOT), why.isEmpty(), why));
            }
            var nickname = pokemon.getNickname();
            party.add(new Member(pokemon.getUuid().toString(), known ? normal : species,
                    nickname != null ? nickname.getString() : FieldResearchRuntime.display(species), pokemon.getLevel(), pokemon.getShiny(),
                    known ? ledger.pointsOf(catalog, normal) : 0, known ? catalog.shareOf(normal) : 0,
                    known ? ledger.levelForSpecies(catalog, normal) : 0, known ? ledger.bossPercentOf(normal) : 0, samplesOf, choices));
            if (known) sprites.add(ResearchWeb.spriteId(normal));
        }

        var kinds = new ArrayList<Kind>();
        for (var kind : BenchStudies.Kind.values())
            kinds.add(new Kind(kind.name().toLowerCase(Locale.ROOT), ResearchBench.kindName(kind), (int) (kind.durationMillis / 60_000),
                    (int) (kind.labDurationMillis / 60_000), kind.points, kind.dustFee));

        int top = ledger.highestLevel(catalog);
        var wallet = store.wallet(id);
        var serums = new ArrayList<SerumCard>();
        for (var kind : Serums.Kind.values()) {
            serums.add(new SerumCard(kind.id, ResearchSerums.name(kind), kind.level, kind.chosen, kind.floor, kind.randomPerfect,
                    ResearchSerums.cost(kind, 1), store.researchCounter(id, kind.id, kind.periodOf(now)), kind.limit,
                    kind.period.name().toLowerCase(Locale.ROOT), ResearchView.nextReset(kind.period, now), wallet.balance(kind.material()),
                    top >= kind.level));
        }

        // families a serum can be armed for: identified to level 2 or more, most researched first, plus any armed one a catalog change dropped
        var armed = store.armedSerums(id);
        var families = new ArrayList<Family>();
        var seen = new java.util.HashSet<String>();
        var order = new ArrayList<String>();
        for (var species : ledger.speciesPoints().keySet()) catalog.familyOf(species).ifPresent(f -> { if (seen.add(f.id())) order.add(f.id()); });
        order.sort(java.util.Comparator.<String>comparingInt(f -> -ledger.familyPoints(catalog, f)).thenComparing(f -> f));
        for (var family : order) {
            int level = FieldResearch.levelOf(ledger.familyPoints(catalog, family));
            var a = armed.get(family);
            if (level < Serums.Kind.FLOOR.level && a == null) continue;
            var f = catalog.family(family).orElse(null);
            boolean armable = f == null || !ResearchSerums.excluded(f);
            if (!armable && a == null && level < FieldResearch.BEACON_LEVEL) continue;             // a line serums never touch shows only for its Beacon
            families.add(new Family(family, FieldResearchRuntime.display(family), level, a == null ? "" : a.kind().id, armable,
                    bosses(server, ledger, f, level)));
            if (families.size() >= 40) break;
        }
        armed.forEach((family, a) -> {
            if (!seen.contains(family)) families.add(new Family(family, FieldResearchRuntime.display(family), 0, a.kind().id, true, List.of()));
        });

        int held = store.researchItems(id, FieldResearch.Item.BEACON).getOrDefault("", 0);
        int used = store.researchCounter(id, com.cobbleascend.store.ProgressionStore.BEACON_COUNTER, FieldResearch.utcDay(now));
        boolean craftOk = FieldResearch.beaconCraftCheck(top) == FieldResearch.BeaconCraftCheck.OK;
        var beacon = new Beacon(held, used, FieldResearch.BEACONS_PER_DAY, ResearchBeacon.cost(), craftOk,
                craftOk ? "" : "Reach family level " + FieldResearch.BEACON_LEVEL + " on any line (your best is L" + top + ").",
                ResearchBeacon.api().isPresent(), ResearchBeacon.lit(id));

        int sampleCount = samples.values().stream().mapToInt(Integer::intValue).sum();
        String owner = site == null ? "" : site.ownerName();
        boolean mine = site != null && site.owner().equals(id);
        WebSprites.feed(player, sprites);
        WebUi.emit(player, "benchView", new Page(now, owner, mine, study, party, kinds, serums, families, top, sampleCount, beacon, note));
    }

    /** A line's species that have a CobbleRaids raid, each ready for a Beacon or with what it still needs. */
    private static List<Boss> bosses(net.minecraft.server.MinecraftServer server, com.cobbleascend.domain.v1.ResearchLedger ledger,
                                     com.cobbleascend.domain.v1.ResearchFamilies.Family family, int level) {
        if (family == null) return List.of();
        var out = new ArrayList<Boss>();
        for (var stage : family.stages()) {
            for (var species : stage) {
                if (ResearchBeacon.definitionOf(server, species).isEmpty()) continue;
                int boss = ledger.bossPercentOf(species);
                String why = level < FieldResearch.BEACON_LEVEL ? "Needs L" + FieldResearch.BEACON_LEVEL + " on this line (now L" + level + ")."
                        : boss < FieldResearch.BOSS_MAX_PERCENT ? "Boss research " + boss + "/100%: analyse its Boss Samples at the Bench." : "";
                out.add(new Boss(species, FieldResearchRuntime.display(species), why.isEmpty(), why));
                if (out.size() >= 6) return out;
            }
        }
        return out;
    }
}
