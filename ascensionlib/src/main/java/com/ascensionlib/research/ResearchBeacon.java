package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.wallet.WalletItems;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.FieldResearch;
import com.cobbleascend.domain.v1.ResearchException;
import com.cobbleascend.store.CraftRequest;
import com.cobbleascend.store.StoreException;
import com.google.gson.JsonParser;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Research Beacon (docs/FIELD-RESEARCH-DESIGN.md, decision 12; owner, 2026-12-08): a bound item crafted for wallet materials and lit for a species
 * the player has fully researched, which calls that species' raid boss through CobbleRaids' encounter API. One attempt, win or lose; one Beacon per
 * player per UTC day, and joining a group Beacon uses a member's day too. The boss is catchable at normal raid odds; CobbleRaids' own loot and raid
 * history are off; every winner gets one Boss Sample of the species.
 *
 * <p>Lighting opens a short lobby: fully researched players nearby are offered a clickable join, and the raid starts when the owner says so or the
 * lobby closes. Nothing is spent until CobbleRaids has started the encounter; if the store then refuses (a race), the encounter is aborted.
 *
 * <p>CobbleRaids is optional for this library, so its API is reached by reflection, as {@code WorldBossLink} does: without it, or at another API
 * version, Beacons can be crafted but not lit. The boss's raid definition is found by reading CobbleRaids' own data files
 * ({@code data/cobbleraids/raids/*.json}) through the server's resources, never its internals.
 */
public final class ResearchBeacon {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Beacon");
    private static final String PKG = "com.cobbleraids.api.encounter.";
    private static final int SUPPORTED_API_VERSION = 1;
    /** Who owns the encounters, as CobbleRaids logs them. */
    static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("ascensionlib", "research_beacon");
    /** How long a lit Beacon waits for others before the raid starts on its own. */
    static final int LOBBY_TICKS = 30 * 20;
    /** How near the Beacon a player must be to be offered a place, and to join. */
    static final double JOIN_RADIUS = 24;

    private static final Map<UUID, Lobby> LOBBIES = new LinkedHashMap<>();                  // by owner; server thread only
    private static final Map<UUID, Fight> FIGHTS = new ConcurrentHashMap<>();               // by encounter id

    private static volatile Api api;
    private static volatile boolean apiLooked;
    private static volatile ResourceManager definitionsFor;
    private static volatile Map<String, Definition> definitions = Map.of();

    private ResearchBeacon() {}

    /** A lit Beacon waiting for players. The owner is always the first member. */
    static final class Lobby {
        final UUID owner;
        final String species;
        final Definition definition;
        final ResourceKey<Level> dimension;
        final Vec3 at;
        final LinkedHashSet<UUID> members = new LinkedHashSet<>();
        long ticksLeft = LOBBY_TICKS;

        Lobby(UUID owner, String species, Definition definition, ResourceKey<Level> dimension, Vec3 at) {
            this.owner = owner;
            this.species = species;
            this.definition = definition;
            this.dimension = dimension;
            this.at = at;
            members.add(owner);
        }
    }

    /** A Beacon raid in progress: who fought it, for the payout. */
    record Fight(String species, List<UUID> players) {}

    /** A CobbleRaids raid definition for one species: its id and the level its boss fights at. */
    record Definition(ResourceLocation id, int level) {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ResearchBeacon::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { LOBBIES.clear(); FIGHTS.clear(); definitionsFor = null; });
    }

    // ---- crafting ------------------------------------------------------------------------------------------------------------------------

    /** Crafts one Beacon; wallet vouchers the player carries pay any shortfall. */
    public static ResearchSerums.Result craft(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new ResearchSerums.Result(false, "Ascension progression is not running.");
        try {
            WalletItems.depositShortfall(player, FieldResearch.BEACON_COST);
            store.craftBeacon(UUID.randomUUID(), player.getUUID(), ResearchCatalog.get(), CraftRequest.ANY_REVISION);
            return new ResearchSerums.Result(true, "Crafted a Research Beacon. Light it for a species you have fully researched: /ascend research beacon light <species>.");
        } catch (ResearchException refused) {
            return new ResearchSerums.Result(false, "NEEDS_FAMILY_LEVEL_4".equals(refused.detail())
                    ? "A Research Beacon needs family level 4 on any family." : "Could not craft: " + refused.detail());
        } catch (CraftException refused) {
            return new ResearchSerums.Result(false, refused.reason() == CraftException.Reason.INSUFFICIENT_FUNDS
                    ? "Not enough materials: a Beacon costs " + cost() + "." : "Could not craft: " + refused.getMessage());
        } catch (StoreException refused) {
            return new ResearchSerums.Result(false, "Could not craft: " + refused.getMessage());
        }
    }

    /** The Beacon's price as words, such as "250 Resonance Dust and 2 Facets". */
    static String cost() {
        var parts = new ArrayList<String>();
        new TreeMap<>(FieldResearch.BEACON_COST).forEach((material, n) -> {
            String name = com.cobbleascend.domain.v1.CurrencyItems.spec(material).name();
            parts.add(n + " " + (n == 1 || name.endsWith("Dust") || name.endsWith("s") ? name : name + "s"));
        });
        return String.join(" and ", parts);
    }

    // ---- lighting and the lobby ----------------------------------------------------------------------------------------------------------

    /** Lights a Beacon for {@code species}: checks everything that can be checked now, then opens the lobby. Spends nothing. */
    public static ResearchSerums.Result light(ServerPlayer owner, String species) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return fail("Ascension progression is not running.");
        var catalog = ResearchCatalog.get();
        if (!catalog.knows(species)) return fail("Unknown species: " + species + ".");
        String id = com.cobbleascend.domain.v1.ResearchFamilies.normalise(species);
        if (busy(owner.getUUID())) return fail("You are already in a Beacon raid or its lobby.");
        if (BattleRegistry.getBattleByParticipatingPlayer(owner) != null) return fail("Finish your battle first.");
        var check = store.beaconCheck(List.of(owner.getUUID()), catalog, id);
        if (check != FieldResearch.BeaconCheck.OK) return fail(refusal(check, id));
        if (api().isEmpty()) return fail("Research Beacons need CobbleRaids with its encounter API, which this server does not have.");
        var definition = definitionOf(owner.server, id);
        if (definition.isEmpty()) return fail("CobbleRaids has no raid for " + FieldResearchRuntime.display(id) + ", so no Beacon can call one.");
        var lobby = new Lobby(owner.getUUID(), id, definition.get(), owner.level().dimension(), owner.position());
        LOBBIES.put(owner.getUUID(), lobby);
        String name = FieldResearchRuntime.display(id);
        owner.sendSystemMessage(Component.literal("Your Beacon is lit for " + name + " (Lv " + definition.get().level + "). It calls the boss in "
                        + LOBBY_TICKS / 20 + " seconds; fully researched players nearby may join. ").withStyle(ChatFormatting.GOLD)
                .append(button("[Start now]", "/ascend research beacon start", "Call the boss now", ChatFormatting.GREEN))
                .append(Component.literal(" "))
                .append(button("[Put it out]", "/ascend research beacon cancel", "Cancel: nothing is spent", ChatFormatting.RED)));
        offer(owner, lobby, name);
        return new ResearchSerums.Result(true, "");
    }

    /** Offers a place to every player near the Beacon who could join it now. */
    private static void offer(ServerPlayer owner, Lobby lobby, String name) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        for (var other : owner.server.getPlayerList().getPlayers()) {
            if (other == owner || other.level().dimension() != lobby.dimension || other.position().distanceTo(lobby.at) > JOIN_RADIUS) continue;
            if (busy(other.getUUID())) continue;
            var members = new ArrayList<>(lobby.members);
            members.add(other.getUUID());
            if (store.beaconCheck(members, ResearchCatalog.get(), lobby.species) != FieldResearch.BeaconCheck.OK) continue;
            other.sendSystemMessage(Component.literal(owner.getGameProfile().getName() + " lit a Research Beacon for " + name
                            + ". Joining uses your Beacon for today; win and you get a Boss Sample. ").withStyle(ChatFormatting.GOLD)
                    .append(button("[Join]", "/ascend research beacon join " + owner.getGameProfile().getName(), "Join the Beacon raid", ChatFormatting.GREEN)));
        }
    }

    /** Joins the lobby of the Beacon {@code ownerName} lit. */
    public static ResearchSerums.Result join(ServerPlayer player, String ownerName) {
        var owner = player.server.getPlayerList().getPlayerByName(ownerName);
        var lobby = owner == null ? null : LOBBIES.get(owner.getUUID());
        if (lobby == null) return fail("No Beacon of " + ownerName + " is waiting for players.");
        if (lobby.members.contains(player.getUUID())) return fail("You are already in it.");
        if (busy(player.getUUID())) return fail("You are already in a Beacon raid or its lobby.");
        if (player.level().dimension() != lobby.dimension || player.position().distanceTo(lobby.at) > JOIN_RADIUS) return fail("Go closer to the Beacon to join.");
        if (lobby.members.size() >= FieldResearch.BEACON_MAX_PLAYERS) return fail("That Beacon raid is full.");
        var store = AscensionApi.store().orElse(null);
        if (store == null) return fail("Ascension progression is not running.");
        var members = new ArrayList<>(lobby.members);
        members.add(player.getUUID());
        var check = store.beaconCheck(members, ResearchCatalog.get(), lobby.species);
        if (check != FieldResearch.BeaconCheck.OK) return fail(check == FieldResearch.BeaconCheck.MEMBER_DAILY_LIMIT || check == FieldResearch.BeaconCheck.MEMBER_NOT_RESEARCHED
                ? memberRefusal(check, lobby.species) : refusal(check, lobby.species));
        lobby.members.add(player.getUUID());
        tellLobby(player.server, lobby, Component.literal(player.getGameProfile().getName() + " joined the Beacon raid (" + lobby.members.size() + "/"
                + FieldResearch.BEACON_MAX_PLAYERS + ").").withStyle(ChatFormatting.GOLD));
        return new ResearchSerums.Result(true, "");
    }

    /** Leaves a lobby; the owner leaving puts the Beacon out (nothing is spent). */
    public static ResearchSerums.Result leave(ServerPlayer player) {
        if (LOBBIES.containsKey(player.getUUID())) return cancel(player);
        for (var lobby : LOBBIES.values()) {
            if (lobby.members.remove(player.getUUID())) {
                tellLobby(player.server, lobby, Component.literal(player.getGameProfile().getName() + " left the Beacon raid.").withStyle(ChatFormatting.GRAY));
                return new ResearchSerums.Result(true, "You left the Beacon raid.");
            }
        }
        return fail("You are not waiting for a Beacon raid.");
    }

    /** Puts the owner's lit Beacon out before the raid starts: nothing is spent. */
    public static ResearchSerums.Result cancel(ServerPlayer owner) {
        var lobby = LOBBIES.remove(owner.getUUID());
        if (lobby == null) return fail("You have no lit Beacon.");
        tellLobby(owner.server, lobby, Component.literal("The Beacon was put out. Nothing was spent.").withStyle(ChatFormatting.GRAY));
        return new ResearchSerums.Result(true, "");
    }

    /** Calls the boss now instead of waiting for the lobby to close. */
    public static ResearchSerums.Result start(ServerPlayer owner) {
        var lobby = LOBBIES.remove(owner.getUUID());
        if (lobby == null) return fail("You have no lit Beacon.");
        launch(owner.server, lobby);
        return new ResearchSerums.Result(true, "");
    }

    private static void tick(MinecraftServer server) {
        if (LOBBIES.isEmpty()) return;
        var due = new ArrayList<Lobby>();
        for (var lobby : LOBBIES.values()) if (--lobby.ticksLeft <= 0) due.add(lobby);
        for (var lobby : due) {
            LOBBIES.remove(lobby.owner);
            launch(server, lobby);
        }
    }

    private static void left(ServerPlayer player) {
        var own = LOBBIES.remove(player.getUUID());
        if (own != null) {
            own.members.remove(player.getUUID());
            tellLobby(player.server, own, Component.literal("The Beacon went out: " + player.getGameProfile().getName() + " left. Nothing was spent.")
                    .withStyle(ChatFormatting.GRAY));
        }
        for (var lobby : LOBBIES.values()) lobby.members.remove(player.getUUID());
    }

    // ---- the raid ------------------------------------------------------------------------------------------------------------------------

    /** Starts the raid for a closed lobby: members who left or are fighting stay behind; the owner must still be able to go. */
    static void launch(MinecraftServer server, Lobby lobby) {
        var players = new ArrayList<ServerPlayer>();
        for (var id : lobby.members) {
            var player = server.getPlayerList().getPlayer(id);
            boolean ok = player != null && player.level().dimension() == lobby.dimension && BattleRegistry.getBattleByParticipatingPlayer(player) == null;
            if (ok) players.add(player);
            else if (id.equals(lobby.owner)) {
                tellLobby(server, lobby, Component.literal("The Beacon went out: its owner is away or in a battle. Nothing was spent.").withStyle(ChatFormatting.GRAY));
                return;
            } else if (player != null) player.sendSystemMessage(Component.literal("You were left out of the Beacon raid: be free of battles and in the same world.")
                    .withStyle(ChatFormatting.GRAY));
        }
        var owner = players.get(0);
        var store = AscensionApi.store().orElse(null);
        var bridge = api().orElse(null);
        if (store == null || bridge == null) {
            tellLobby(server, lobby, Component.literal("The Beacon cannot call a raid on this server now. Nothing was spent.").withStyle(ChatFormatting.RED));
            return;
        }
        var ids = players.stream().map(ServerPlayer::getUUID).toList();
        var catalog = ResearchCatalog.get();
        var check = store.beaconCheck(ids, catalog, lobby.species);
        if (check != FieldResearch.BeaconCheck.OK) {
            tellLobby(server, lobby, Component.literal("The Beacon went out: " + refusal(check, lobby.species) + " Nothing was spent.").withStyle(ChatFormatting.RED));
            return;
        }
        UUID encounterId = UUID.randomUUID();
        FIGHTS.put(encounterId, new Fight(lobby.species, ids));
        Optional<String> refused;
        try {
            refused = bridge.start(encounterId, players, lobby.definition, (ServerLevel) owner.level(), spawnAt(owner));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            FIGHTS.remove(encounterId);
            LOG.error("CobbleRaids could not start the Beacon raid for {} ({})", owner.getGameProfile().getName(), lobby.species, failure);
            tellLobby(server, lobby, Component.literal("The Beacon could not call the raid. Nothing was spent.").withStyle(ChatFormatting.RED));
            return;
        }
        if (refused.isPresent()) {
            FIGHTS.remove(encounterId);
            LOG.warn("CobbleRaids refused the Beacon raid for {} ({}): {}", owner.getGameProfile().getName(), lobby.species, refused.get());
            tellLobby(server, lobby, Component.literal("The Beacon could not call the raid: " + refused.get() + ". Nothing was spent.").withStyle(ChatFormatting.RED));
            return;
        }
        try {
            store.lightBeacon(FieldResearch.operation("beacon_light", encounterId.toString(), owner.getUUID()), ids, catalog, lobby.species);
        } catch (RuntimeException failure) {
            // Checked a moment ago on this thread, so only a store failure lands here: end the raid rather than run it for free.
            FIGHTS.remove(encounterId);
            bridge.abort(encounterId);
            LOG.error("The Beacon raid {} was started but could not be paid for; it was ended", encounterId, failure);
            tellLobby(server, lobby, Component.literal("The Beacon failed and the raid was called off. Nothing was spent.").withStyle(ChatFormatting.RED));
            return;
        }
        LOG.info("{} lit a Research Beacon: {} at level {} for {} player(s), encounter {}", owner.getGameProfile().getName(), lobby.definition.id,
                lobby.definition.level, ids.size(), encounterId);
        for (var player : players) player.sendSystemMessage(Component.literal("The Beacon calls " + FieldResearchRuntime.display(lobby.species)
                + "! One attempt: win and each of you gets a Boss Sample, and it can be caught.").withStyle(ChatFormatting.GOLD));
    }

    /** Where the boss appears: four blocks ahead of the owner if that space is open, else where the owner stands. */
    static Vec3 spawnAt(ServerPlayer owner) {
        var look = owner.getLookAngle();
        var flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1.0E-4) return owner.position();
        var ahead = owner.position().add(flat.normalize().scale(4));
        var level = owner.level();
        var pos = BlockPos.containing(ahead);
        boolean open = level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(pos.above(2)).getCollisionShape(level, pos.above(2)).isEmpty();
        return open ? ahead : owner.position();
    }

    /** CobbleRaids reports the end of a Beacon raid: a victory pays every player still in it one Boss Sample, once. */
    static void ended(MinecraftServer server, UUID encounterId, String outcome, Collection<UUID> remaining) {
        var fight = FIGHTS.remove(encounterId);
        if (fight == null) return;
        String name = FieldResearchRuntime.display(fight.species());
        if (!"VICTORY".equals(outcome)) {
            for (var id : fight.players()) message(server, id, Component.literal("The Beacon raid against " + name + " ended without a win. The Beacon is spent.")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        var store = AscensionApi.store().orElse(null);
        for (var id : fight.players()) {
            if (!remaining.contains(id)) continue;
            if (store == null) {
                LOG.warn("Beacon raid {} won, but progression is not running: no Boss Sample for {}", encounterId, id);
                continue;
            }
            try {
                store.settleBeacon(FieldResearch.operation("beacon", encounterId.toString(), id), id, ResearchCatalog.get(), fight.species());
                message(server, id, Component.literal("Beacon raid won: +1 " + name + " Boss Sample.").withStyle(ChatFormatting.GREEN));
            } catch (RuntimeException failure) {
                LOG.error("Could not pay the Boss Sample of Beacon raid {} to {}", encounterId, id, failure);
            }
        }
    }

    /**
     * Test seam ({@link BeaconTestCommand}): reports {@code outcome} for every running Beacon fight as CobbleRaids would, with {@code absent} left out of
     * the players still in it, then has CobbleRaids abort the real encounter. Its own end report then finds the fight settled and does nothing.
     * Returns how many fights were ended.
     */
    static int testEnd(MinecraftServer server, String outcome, Set<UUID> absent) {
        int ended = 0;
        for (var entry : List.copyOf(FIGHTS.entrySet())) {
            var remaining = new java.util.HashSet<>(entry.getValue().players());
            remaining.removeAll(absent);
            ended(server, entry.getKey(), outcome, remaining);
            api().ifPresent(bridge -> bridge.abort(entry.getKey()));
            ended++;
        }
        return ended;
    }

    // ---- status --------------------------------------------------------------------------------------------------------------------------

    /** What the player can do with Beacons now: held, used today, and the species they could light one for. */
    public static MutableComponent status(ServerPlayer player) {
        var text = Component.literal("Research Beacons").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
        var store = AscensionApi.store().orElse(null);
        if (store == null) return text.append(Component.literal("\nAscension progression is not running.").withStyle(ChatFormatting.GRAY));
        int held = store.researchItems(player.getUUID(), FieldResearch.Item.BEACON).getOrDefault("", 0);
        int used = store.researchCounter(player.getUUID(), com.cobbleascend.store.ProgressionStore.BEACON_COUNTER, FieldResearch.utcDay(System.currentTimeMillis()));
        text.append(Component.literal("\nHeld: " + held + " · used today: " + used + "/" + FieldResearch.BEACONS_PER_DAY + " · craft: " + cost()).withStyle(ChatFormatting.WHITE));
        var ready = new ArrayList<String>();
        var catalog = ResearchCatalog.get();
        var ledger = store.researchLedger(player.getUUID());
        for (var species : ledger.speciesPoints().keySet()) {
            var family = catalog.familyOf(species).map(com.cobbleascend.domain.v1.ResearchFamilies.Family::id).orElse(species);
            if (FieldResearch.fullyResearched(ledger.familyLevel(catalog, family), ledger.bossPercentOf(species))
                    && definitionOf(player.server, species).isPresent()) ready.add(species);
        }
        if (ready.isEmpty()) text.append(Component.literal("\nNo species is ready: a Beacon needs family level 4 and 100% boss research on the species.")
                .withStyle(ChatFormatting.GRAY));
        else {
            text.append(Component.literal("\nReady to light: ").withStyle(ChatFormatting.GRAY));
            for (int i = 0; i < ready.size(); i++) {
                if (i > 0) text.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
                text.append(button(FieldResearchRuntime.display(ready.get(i)), "/ascend research beacon light " + ready.get(i), "Light a Beacon for it",
                        ChatFormatting.GOLD));
            }
        }
        if (api().isEmpty()) text.append(Component.literal("\nThis server has no CobbleRaids encounter API, so Beacons cannot be lit here.").withStyle(ChatFormatting.RED));
        return text;
    }

    // ---- CobbleRaids' raid definitions ---------------------------------------------------------------------------------------------------

    /** The raid definition CobbleRaids loaded for a species, if any: the file named after it when there is one, else the first by id. */
    static Optional<Definition> definitionOf(MinecraftServer server, String species) {
        var resources = server.getResourceManager();
        if (definitionsFor != resources) {                                                     // a /reload brings a new manager
            definitions = scan(resources);
            definitionsFor = resources;
        }
        return Optional.ofNullable(definitions.get(com.cobbleascend.domain.v1.ResearchFamilies.normalise(species)));
    }

    static Map<String, Definition> scan(ResourceManager resources) {
        var found = new TreeMap<ResourceLocation, Definition>();
        var speciesOf = new HashMap<ResourceLocation, String>();
        resources.listResources("raids", path -> path.getNamespace().equals("cobbleraids") && path.getPath().endsWith(".json")).forEach((path, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                if (!json.has("species")) return;
                var species = ResourceLocation.tryParse(json.get("species").getAsString());
                if (species == null) return;
                String relative = path.getPath().substring("raids/".length(), path.getPath().length() - ".json".length());
                var id = ResourceLocation.fromNamespaceAndPath(path.getNamespace(), relative);
                int level = json.has("level") ? json.get("level").getAsInt() : 50;
                found.put(id, new Definition(id, Math.max(1, Math.min(100, level))));
                speciesOf.put(id, species.getPath().toLowerCase(Locale.ROOT));
            } catch (Exception unreadable) {
                LOG.debug("Skipped the raid definition {}: {}", path, unreadable.toString());
            }
        });
        var out = new HashMap<String, Definition>();
        found.forEach((id, definition) -> {
            String species = speciesOf.get(id);
            if (id.getPath().equals(species)) out.put(species, definition);                    // the file named after the species wins
            else out.putIfAbsent(species, definition);                                          // else the first by id (found is sorted)
        });
        return Map.copyOf(out);
    }

    // ---- CobbleRaids' encounter API, by reflection ---------------------------------------------------------------------------------------

    static Optional<Api> api() {
        if (!apiLooked) {
            synchronized (ResearchBeacon.class) {
                if (!apiLooked) {
                    api = Api.load();
                    apiLooked = true;
                }
            }
        }
        return Optional.ofNullable(api);
    }

    /** The parts of {@code com.cobbleraids.api.encounter} a Beacon uses. */
    static final class Api {
        final Method start, abort;
        final Constructor<?> request;
        final Object policy;
        final Class<?> listener;
        final Method refusedReason;
        final Class<?> refusedType;

        private Api(Method start, Method abort, Constructor<?> request, Object policy, Class<?> listener, Class<?> refusedType, Method refusedReason) {
            this.start = start;
            this.abort = abort;
            this.request = request;
            this.policy = policy;
            this.listener = listener;
            this.refusedType = refusedType;
            this.refusedReason = refusedReason;
        }

        static Api load() {
            try {
                Class<?> encounters = Class.forName(PKG + "CobbleRaidsEncounters");
                int version = encounters.getField("API_VERSION").getInt(null);
                if (version != SUPPORTED_API_VERSION) {
                    LOG.warn("CobbleRaids' encounter API is version {}, not {}: Research Beacons cannot be lit.", version, SUPPORTED_API_VERSION);
                    return null;
                }
                Class<?> requestType = Class.forName(PKG + "EncounterRequest");
                Class<?> policyType = Class.forName(PKG + "EncounterPolicy");
                Class<?> listenerType = Class.forName(PKG + "EncounterListener");
                Class<?> refused = Class.forName(PKG + "StartResult$Refused");
                // The boss is catchable at normal raid odds and the win gives experience (owner, 2026-12-08); CobbleRaids' loot stays off (decision
                // 12a) and so does its raid history, so a daily Beacon never counts toward its raid titles. Health and PP are not carried back.
                Object policy = policyType.getMethod("none").invoke(null);
                policy = policyType.getMethod("withCatchable", boolean.class).invoke(policy, true);
                policy = policyType.getMethod("withProgression", boolean.class).invoke(policy, true);
                policy = policyType.getMethod("withRaidRewards", boolean.class).invoke(policy, false);
                policy = policyType.getMethod("withRaidHistory", boolean.class).invoke(policy, false);
                return new Api(encounters.getMethod("start", requestType, listenerType), encounters.getMethod("abort", UUID.class),
                        requestType.getConstructor(ResourceLocation.class, UUID.class, List.class, ResourceLocation.class, ServerLevel.class, Vec3.class,
                                int.class, OptionalLong.class, policyType),
                        policy, listenerType, refused, refused.getMethod("reason"));
            } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException absent) {
                LOG.debug("CobbleRaids has no encounter API here ({}); Research Beacons cannot be lit.", absent.toString());
                return null;
            } catch (ReflectiveOperationException | LinkageError unexpected) {
                LOG.warn("CobbleRaids' encounter API could not be reached ({}); Research Beacons cannot be lit.", unexpected.toString());
                return null;
            }
        }

        /** Starts the encounter; empty when it started, else CobbleRaids' reason. */
        Optional<String> start(UUID encounterId, List<ServerPlayer> players, Definition definition, ServerLevel level, Vec3 at) throws ReflectiveOperationException {
            var server = level.getServer();
            Object listen = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (self, method, args) -> {
                switch (method.getName()) {
                    case "onEnded" -> {
                        try {
                            Object result = args[0];
                            Object outcome = result.getClass().getMethod("outcome").invoke(result);
                            @SuppressWarnings("unchecked") Set<UUID> remaining = (Set<UUID>) result.getClass().getMethod("remainingParticipants").invoke(result);
                            ended(server, encounterId, String.valueOf(outcome), remaining == null ? Set.of() : remaining);
                        } catch (Exception failure) {
                            LOG.error("Could not settle Beacon raid {}", encounterId, failure);
                        }
                        return null;
                    }
                    case "toString" -> { return "AscensionLib Research Beacon " + encounterId; }
                    case "hashCode" -> { return System.identityHashCode(self); }
                    case "equals" -> { return self == args[0]; }
                    default -> { return null; }
                }
            });
            Object request = this.request.newInstance(OWNER, encounterId, List.copyOf(players), definition.id(), level, at, definition.level(),
                    OptionalLong.empty(), policy);
            Object result;
            try {
                result = start.invoke(null, request, listen);
            } catch (InvocationTargetException thrown) {
                return Optional.of(thrown.getCause() == null ? "it failed" : thrown.getCause().getMessage());
            }
            if (refusedType.isInstance(result)) return Optional.of(String.valueOf(refusedReason.invoke(result)));
            return Optional.empty();
        }

        void abort(UUID encounterId) {
            try {
                abort.invoke(null, encounterId);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LOG.error("Could not end Beacon raid {}", encounterId, failure);
            }
        }
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------------

    /** Whether the player has a lit Beacon waiting in its lobby. */
    static boolean lit(UUID player) { return LOBBIES.containsKey(player); }

    static boolean busy(UUID player) {
        for (var lobby : LOBBIES.values()) if (lobby.members.contains(player)) return true;
        for (var fight : FIGHTS.values()) if (fight.players().contains(player)) return true;
        return false;
    }

    static String refusal(FieldResearch.BeaconCheck check, String species) {
        String name = FieldResearchRuntime.display(species);
        return switch (check) {
            case NEEDS_FAMILY_LEVEL_4 -> "A Beacon needs family level 4 on " + name + "'s family.";
            case NEEDS_FULL_BOSS_RESEARCH -> "A Beacon needs 100% boss research on " + name + ". Analyse its Boss Samples at the Bench.";
            case NO_BEACON -> "You have no Research Beacon. Craft one with /ascend research beacon craft (" + cost() + ").";
            case DAILY_LIMIT -> "You have used your Beacon for today. Beacons refresh at midnight UTC.";
            case MEMBER_NOT_RESEARCHED, MEMBER_DAILY_LIMIT -> memberRefusal(check, species);
            case DUPLICATE_PLAYER -> "A player is listed twice.";
            case TOO_MANY_PLAYERS -> "A Beacon raid takes at most " + FieldResearch.BEACON_MAX_PLAYERS + " players.";
            case NO_PARTICIPANTS -> "Nobody is there to fight.";
            case OK -> "";
        };
    }

    static String memberRefusal(FieldResearch.BeaconCheck check, String species) {
        return check == FieldResearch.BeaconCheck.MEMBER_DAILY_LIMIT ? "Someone has already used their Beacon for today."
                : "Every player needs " + FieldResearchRuntime.display(species) + " fully researched: family level 4 and 100% boss research.";
    }

    private static ResearchSerums.Result fail(String message) { return new ResearchSerums.Result(false, message); }

    private static MutableComponent button(String label, String command, String hover, ChatFormatting colour) {
        return Component.literal(label).withStyle(style -> style.withColor(colour).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    private static void tellLobby(MinecraftServer server, Lobby lobby, Component text) {
        for (var id : lobby.members) message(server, id, text);
    }

    private static void message(MinecraftServer server, UUID id, Component text) {
        var player = server.getPlayerList().getPlayer(id);
        if (player != null) player.sendSystemMessage(text);
    }
}
