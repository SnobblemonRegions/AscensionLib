package com.ascensionlib.constellation;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.PrestigeRank;
import com.ascensionlib.ProfileService;
import com.ascensionlib.craft.CraftNet;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.SeasonLink;
import com.ascensionlib.web.WebSprites;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.CharterDrops;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.StarRules;
import com.cobbleascend.domain.v1.StarSocket;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Constellation page's channels: a Pokemon's star sockets as its own sky, setting a carried star item, corrupting a star with Voidglass,
 * prying a star out and, when the prestige mod is installed, prestiging the Pokemon. The page ({@code constellation.html}, the native
 * page {@code ascensionlib_constellation}) is opened from the Traits page; it never decides a change.
 */
public final class ConstellationNet {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");

    /** The Pokemon each player's page should show once it reports that it has loaded. */
    private static final Map<UUID, String> PENDING = new ConcurrentHashMap<>();

    private ConstellationNet() {}

    /** Forgets the page state of a player who left. */
    public static void forget(UUID player) { PENDING.remove(player); }

    public static void register() {
        WebUi.listen("ascension_constellation_ready", (player, o) -> {
            var id = PENDING.get(player.getUUID());
            if (id == null) return;
            // Each open scans the player's party and PC and reads the store: a page must not be able to spam it.
            if (!RateLimit.allow(player.getUUID(), "constellation.open", 6, 3)) return;
            try {
                CraftNet.findOwned(player, id).ifPresent(pokemon -> sendView(player, pokemon, ""));
            } catch (RuntimeException exception) {
                LOG.error("Constellation open failed for {}", player.getGameProfile().getName(), exception);
            }
        });
        WebUi.listen("ascension_constellation_open", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "constellation.openpage", 4, 2)) return;
            CraftNet.findOwned(player, WebUi.id(o, "pokemonId")).ifPresent(pokemon -> openFor(player, pokemon));
        });
        WebUi.listen("ascension_constellation_pry", (player, o) ->
                change(player, "pry", WebUi.id(o, "operationId"), WebUi.id(o, "pokemonId"), WebUi.str(o, "socket", 8), ""));
        WebUi.listen("ascension_constellation_corrupt", (player, o) ->
                change(player, "corrupt", WebUi.id(o, "operationId"), WebUi.id(o, "pokemonId"), WebUi.str(o, "socket", 8), ""));
        WebUi.listen("ascension_constellation_prestige", (player, o) ->
                change(player, "prestige", WebUi.id(o, "operationId"), WebUi.id(o, "pokemonId"), "", ""));
        WebUi.listen("ascension_constellation_place", (player, o) ->
                change(player, "place", WebUi.id(o, "operationId"), WebUi.id(o, "pokemonId"), "", WebUi.id(o, "itemId")));
    }

    /** Opens the page for this Pokemon. Returns false (and says why to the player) when it is lent, has no profile, or the page cannot be shown. */
    public static boolean openFor(ServerPlayer player, Pokemon pokemon) {
        var service = AscensionApi.service().orElse(null);
        if (service == null) return false;
        var locked = CraftLocks.reason(pokemon);
        if (locked.isPresent()) { player.sendSystemMessage(Component.literal(locked.get())); return false; }
        if (service.canonical(pokemon).isEmpty()) {
            player.sendSystemMessage(Component.literal("That Pokémon has no ascension profile."));
            return false;
        }
        String id = pokemon.getUuid().toString();
        PENDING.put(player.getUUID(), id);
        SeasonLink.post(player, "constellation.open");
        // Back reopens it by id, so a Pokemon released or traded since is refused by the same checks
        return WebUi.open(player, "constellation.html", "constellation:" + id,
                p -> CraftNet.findOwned(p, id).map(again -> openFor(p, again)).orElse(false));
    }

    static void sendView(ServerPlayer player, Pokemon pokemon, String message) {
        var service = AscensionApi.service().orElse(null);
        if (service == null || CraftLocks.locked(pokemon)) return;
        if (service.reconcile(pokemon).isEmpty()) return;     // also catches up anything a recent prestige left owing
        var view = view(player, pokemon, service, message);
        WebSprites.feed(player, List.of(view.speciesId()));
        WebUi.emit(player, "constellationView", view);
    }

    private static ConstellationPayloads.View view(ServerPlayer player, Pokemon pokemon, ProfileService service, String message) {
        var rules = service.starRules();
        int rank = PrestigeRank.of(pokemon);
        var layout = service.starsOf(pokemon.getUuid());
        var sockets = new ArrayList<ConstellationPayloads.Socket>();
        for (var socket : StarSocket.values()) {
            boolean open = rules.socketOpen(rank, socket);
            var star = layout.get(socket);
            if (!open || star == null) {
                sockets.add(new ConstellationPayloads.Socket(socket.id(), socket.ordinal(), open, rules.rankForSocket(socket), open ? "empty" : "locked",
                        "", "", "", ""));
                continue;
            }
            var definition = rules.star(star.definitionId());
            String state = star.isCorrupted() ? star.corruption().id() : "plain";
            sockets.add(new ConstellationPayloads.Socket(socket.id(), socket.ordinal(), true, rules.rankForSocket(socket), state, star.definitionId(),
                    definition.name(), definition.family(), rules.phrase(star)));
        }
        var rule = rules.activeRule(rank, layout);
        var items = new ArrayList<ConstellationPayloads.Item>();
        for (var held : StarItems.carried(player)) {
            try {
                var definition = rules.star(held.starId());
                items.add(new ConstellationPayloads.Item(held.itemId().toString(), definition.id(), definition.name(), definition.family(),
                        definition.socket().id(), definition.phrase()));
            } catch (RuntimeException unknownStar) {
                // an item of a star a newer catalog dropped: not offered
            }
        }
        var odds = new ArrayList<ConstellationPayloads.Odd>();
        rules.corruptionOdds().forEach((outcome, chance) -> odds.add(new ConstellationPayloads.Odd(outcome.id(), Math.round(chance * 10) / 10.0)));
        long voidglass = service.store().wallet(player.getUUID()).balance(MaterialId.VOIDGLASS);
        var firsts = new LinkedHashMap<String, String>();
        service.store().starFirsts().forEach((id, first) -> firsts.put(id, first.playerName()));
        var costs = new LinkedHashMap<String, Integer>();
        rules.craftCoresBySocket().forEach((socket, cores) -> costs.put(socket.id(), cores));
        return new ConstellationPayloads.View(pokemon.getUuid().toString(), pokemon.getDisplayName(false).getString(),
                pokemon.getSpecies().getResourceIdentifier().toString(), new ArrayList<>(pokemon.getAspects()), pokemon.getLevel(), rank, sockets,
                rule.isPresent(), rule.map(r -> r.sentence()).orElse(""), items, voidglass, odds, message,
                book(rules, service.store().starBook(player.getUUID()), firsts),
                service.store().wallet(player.getUUID()).balance(MaterialId.STAR_CORE), costs, offer(player, pokemon, rules, rank));
    }

    /** What the page may offer for this Pokemon, or null when it may offer nothing. */
    private static ConstellationPayloads.Prestige offer(ServerPlayer player, Pokemon pokemon, StarRules rules, int rank) {
        if (CraftLocks.locked(pokemon)) return null;
        var answer = PrestigeLink.status(player, pokemon).orElse(null);
        if (answer == null) return null;
        return new ConstellationPayloads.Prestige(Boolean.TRUE.equals(answer.get("ready")), Boolean.TRUE.equals(answer.get("levelReached")),
                Boolean.TRUE.equals(answer.get("champion")), Boolean.TRUE.equals(answer.get("outOfBattle")), String.valueOf(answer.get("message")),
                answer.get("xpMultiplier") instanceof Integer multiplier ? multiplier : 1,
                openSockets(rules, rank), openSockets(rules, rank + 1),
                Math.max(0, CharterDrops.BOXES_PER_WEEK - AscensionApi.store().map(store -> store.prestigeBoxesThisWeek(player.getUUID())).orElse(0)),
                CharterDrops.BOXES_PER_WEEK);
    }

    /** How many star sockets a Pokemon of this prestige rank has open. */
    static int openSockets(StarRules rules, int rank) {
        int open = 0;
        for (var socket : StarSocket.values()) if (rules.socketOpen(rank, socket)) open++;
        return open;
    }

    /**
     * The star book for a player who has found {@code found}: every star, in catalog order. A star they have not found is its socket, its riddle
     * and who got there first, and nothing else: its name and item are not in the data, so a changed client has nothing to read.
     */
    static List<ConstellationPayloads.Entry> book(StarRules rules, Set<String> found, Map<String, String> firsts) {
        var out = new ArrayList<ConstellationPayloads.Entry>();
        for (var star : rules.stars()) {
            String socket = star.socket().id(), first = firsts.get(star.id());
            out.add(found.contains(star.id())
                    ? new ConstellationPayloads.Entry(socket, star.phrase(), star.name(), star.family(), rules.craftItem(star.id()), first)
                    : new ConstellationPayloads.Entry(socket, rules.riddle(star.id()), null, null, null, first));
        }
        return out;
    }

    /** For the test command: the page's Prestige button, pressed for this Pokemon. */
    public static void pressPrestige(ServerPlayer player, Pokemon pokemon) {
        change(player, "prestige", UUID.randomUUID().toString(), pokemon.getUuid().toString(), "", "");
    }

    /** The changes the page can ask for. Each is one store transaction, bounded in rate, and re-checked here whatever the page says. */
    private static void change(ServerPlayer player, String kind, String operationId, String pokemonId, String socketId, String itemId) {
        // Every distinct operation id is a store transaction (an fsync): bound how fast one player can submit them.
        if (!RateLimit.allow(player.getUUID(), "constellation.change", 4, 2)) { fail(player, kind, operationId, "Too many requests. Wait a moment."); return; }
        var service = AscensionApi.service().orElse(null);
        UUID operation;
        try { operation = WebUi.operation(player, operationId); } catch (IllegalArgumentException e) { return; }
        if (service == null) { fail(player, kind, operationId, "Progression is unavailable."); return; }
        var found = CraftNet.findOwned(player, pokemonId);
        if (found.isEmpty()) { fail(player, kind, operationId, "That Pokémon is no longer yours to change."); return; }
        var pokemon = found.get();
        try {
            ConstellationPayloads.Done done;
            switch (kind) {
                case "place" -> {
                    UUID item;
                    try { item = UUID.fromString(itemId); } catch (IllegalArgumentException e) { fail(player, kind, operationId, "That is not a star item."); return; }
                    var carried = StarItems.carried(player).stream().filter(h -> h.itemId().equals(item)).findFirst();
                    if (carried.isEmpty()) { fail(player, kind, operationId, "You are not carrying that star."); return; }
                    String name = service.starRules().star(carried.get().starId()).name();
                    var socket = service.starRules().star(carried.get().starId()).socket();
                    service.placeStarItem(player, pokemon, item, operation);
                    // Only after the ledger row is used does the item leave the inventory: a refusal above changed nothing and the player keeps it.
                    StarItems.take(player, item);
                    SeasonLink.post(player, "star.set", SeasonLink.with("full", service.starRules().activeRule(PrestigeRank.of(pokemon), service.starsOf(pokemon.getUuid())).isPresent()));
                    com.ascensionlib.atlas.SeasonRecords.starSet(player.getUUID());
                    LOG.info("Player {} set star item {} ({}) on Pokemon {} from the Constellation page", player.getUUID(), item, carried.get().starId(), pokemon.getUuid());
                    done = new ConstellationPayloads.Done(operationId, true, "", kind, socket.id(), name, "");
                }
                case "corrupt" -> {
                    StarSocket socket = StarSocket.parse(socketId);
                    var before = service.starsOf(pokemon.getUuid()).get(socket);
                    String name = before == null ? "" : service.starRules().star(before.definitionId()).name();
                    var after = service.corruptStar(player, pokemon, socket, operation).get(socket);
                    String outcome = after == null || after.corruption() == null ? "" : after.corruption().id();
                    if (after == null) SeasonLink.post(player, "star.broken");
                    com.ascensionlib.atlas.SeasonRecords.changed(player.getUUID());
                    LOG.info("Player {} corrupted the {} star of Pokemon {}: {} (operation {})", player.getUUID(), socket.id(), pokemon.getUuid(), outcome, operation);
                    done = new ConstellationPayloads.Done(operationId, true, "", kind, socket.id(), name, outcome);
                }
                case "prestige" -> {
                    // Ownership was established above; a loan is refused here, everything else by the prestige mod at this moment.
                    if (CraftLocks.locked(pokemon)) { fail(player, kind, operationId, CraftLocks.REASON); return; }
                    var answer = PrestigeLink.prestige(player, pokemon).orElse(null);
                    if (answer == null) { fail(player, kind, operationId, "Prestige is not available right now."); return; }
                    if (!Boolean.TRUE.equals(answer.get("ok"))) {
                        fail(player, kind, operationId, String.valueOf(answer.get("message")));
                        sendView(player, pokemon, "");
                        return;
                    }
                    LOG.info("Player {} prestiged Pokemon {} from the Constellation page (operation {})", player.getUUID(), pokemon.getUuid(), operation);
                    done = new ConstellationPayloads.Done(operationId, true, "", kind, "", pokemon.getDisplayName(false).getString(),
                            String.valueOf(answer.get("rank")));
                    com.ascensionlib.charter.CharterMaterials.payPrestigeBox(player, pokemon.getUuid(), PrestigeRank.of(pokemon));
                    SeasonLink.post(player, "prestige", SeasonLink.with("rank", PrestigeRank.of(pokemon)));
                    com.ascensionlib.atlas.SeasonRecords.changed(player.getUUID());
                }
                default -> {
                    StarSocket socket = StarSocket.parse(socketId);
                    var held = service.starsOf(pokemon.getUuid()).get(socket);
                    String name = held == null ? "" : service.starRules().star(held.definitionId()).name();
                    service.pryStar(player, pokemon, socket, operation);
                    LOG.info("Player {} pried the {} star out of Pokemon {} from the Constellation page (operation {})", player.getUUID(), socket.id(), pokemon.getUuid(), operation);
                    done = new ConstellationPayloads.Done(operationId, true, "", kind, socket.id(), name, "");
                }
            }
            WebUi.emit(player, "constellationDone", done);
            sendView(player, pokemon, "");
        } catch (IllegalArgumentException | IllegalStateException exception) {
            fail(player, kind, operationId, exception.getMessage());
            sendView(player, pokemon, "");
        } catch (StoreException exception) {
            fail(player, kind, operationId, "That could not be done: " + exception.getMessage());
            sendView(player, pokemon, "");
        } catch (RuntimeException exception) {
            LOG.error("Constellation {} failed for {}", kind, pokemon.getUuid(), exception);
            fail(player, kind, operationId, "Something went wrong; nothing changed.");
        }
    }

    private static void fail(ServerPlayer player, String kind, String operationId, String message) {
        WebUi.emit(player, "constellationDone",
                new ConstellationPayloads.Done(operationId, false, message == null ? "Not allowed." : message, kind, "", "", ""));
    }
}
