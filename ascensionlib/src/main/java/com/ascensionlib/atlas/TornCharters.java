package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.battle.ProfileZones;
import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The torn Charters: a small trip to the sky islands for a player who has no Charter yet. It is not an item: a person of the season starts it for
 * the player ({@link #start}), as often as they like until it is finished, and never again after that.
 *
 * <p>Threat model. What lives there is rolled once for each player and saved before they see it, each Pokemon whole (its ID too, which also rolls its
 * rarity), so leaving and coming back shows the same ones. One Pokemon may be kept, ever: the store counts it in the capture itself, and one that was
 * kept is never set out again under its own ID. Finishing is one store operation for the player and the number, and what it pays hangs on IDs made
 * from the same two. A start is refused in a battle, on an island and while a portal stands, and is called off when the player walks away while the
 * ground forms, so it is no way out of anything. There is no boss, clock, drop or Charter in it.
 */
public final class TornCharters {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final int BALLS = 5, NEAR = 24;
    private static final int CATCHES = TornKind.CATCHES;

    private static CharterRun terms(TornKind kind) { return new CharterRun(kind.wilds(), CATCHES, 2, 0, 1, -1, 0, 0, 0, 0, false, null); }

    /** The season's week as its calendar tells it, or 0. */
    private static int week() {
        var week = com.google.gson.JsonParser.parseString(AscensionSeason.calendar()).getAsJsonObject().get("week");
        return week == null ? 0 : week.getAsInt();
    }

    /** Someone whose ground is forming, and where they asked from. */
    private static final class Waiting {
        final int number;
        final ResourceKey<Level> world;
        final Vec3 from;
        final AtlasDirector.Plan plan;
        final AtlasIsland.Island where;
        final Trip trip;
        int ticks;

        Waiting(int number, ServerPlayer player, AtlasDirector.Plan plan, AtlasIsland.Island where, Trip trip) {
            this.number = number;
            this.world = player.level().dimension();
            this.from = player.position();
            this.plan = plan;
            this.where = where;
            this.trip = trip;
        }
    }

    private static final Map<UUID, Waiting> WAITING = new HashMap<>();
    /** Whose catch could not be saved: they may not keep another before the server stops. */
    private static final Set<UUID> UNSAVED = new HashSet<>();

    private TornCharters() {}

    // ------------------------------------------------------------------------------------------------------------------ what others ask

    /**
     * Takes a player to a torn Charter's islands as soon as they have formed. Found by reflection, so it never throws.
     *
     * @return {@code ok}; or why not: {@code off}, {@code week} (it opens later in the season), {@code cap}, {@code finished}, {@code battle}, {@code island}, {@code portal}, {@code waiting},
     *         {@code soon} (asked too often), {@code unknown} (no such number) or {@code failed}
     */
    public static String start(ServerPlayer player, int number) {
        try {
            var owner = player.getUUID();
            var store = AscensionApi.store().orElse(null);
            if (store == null || !AscensionSeason.enabled()) return "off";
            var kind = TornKind.of(number);
            if (kind == null) return "unknown";
            if (kind.week > 1 && week() < kind.week) return "week";
            if (AscensionSeason.levelCap(owner) < kind.opensAt) return "cap";
            if (store.torn(owner, number).map(ProgressionStore.Torn::finished).orElse(false)) return "finished";
            if (WAITING.containsKey(owner)) return "waiting";
            if (!player.isAlive() || player.isSpectator() || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "battle";
            if (AtlasIsland.isAtlas(player.level()) || LegendRuns.away(owner)) return "island";
            if (AtlasPortals.standing(player) != null) return "portal";
            if (!RateLimit.allow(owner, "torn.start", 2, 1)) return "soon";
            var trip = trip(store, player, kind);
            var mine = store.atlasIsland(owner, player.level().dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot());
            var where = AtlasIsland.Island.of(mine.slot(), kind.ground.type());
            var plan = kind.ground.plan(ThreadLocalRandom.current().nextLong());                  // a new seed, so the ground is always raised afresh
            AtlasExpedition.prepare(where, plan, null);
            WAITING.put(owner, new Waiting(number, player, plan, where, trip));
            player.displayClientMessage(Component.literal("The islands are forming. Stay close by.").withStyle(ChatFormatting.AQUA), true);
            LOG.info("{} asked for torn Charter {}", owner, number);
            return "ok";
        } catch (Throwable failure) {
            LOG.error("Torn Charter {} of {} could not be opened", number, player.getUUID(), failure);
            return "failed";
        }
    }

    /**
     * Where a player stands with each torn Charter, as a JSON list: {@code n}, {@code owned} (their level cap and the week have opened it), {@code used}
     * (its one catch is gone) and {@code finished}.
     */
    public static String view(UUID player) {
        var out = new com.google.gson.JsonArray();
        int cap = AscensionSeason.levelCap(player), week = week();
        for (var kind : TornKind.values()) {
            var row = new com.google.gson.JsonObject();
            var torn = AscensionApi.store().flatMap(store -> store.torn(player, kind.number));
            row.addProperty("n", kind.number);
            row.addProperty("owned", cap >= kind.opensAt && (kind.week <= 1 || week >= kind.week));
            row.addProperty("used", torn.map(t -> t.caught() >= CATCHES).orElse(false));
            row.addProperty("finished", torn.map(ProgressionStore.Torn::finished).orElse(false));
            row.addProperty("opensWeek", kind.week);
            out.add(row);
        }
        return out.toString();
    }

    /** For an operator: as if it had never been opened. False when it had not been, or when the player is on it. What finishing it paid stays paid. */
    public static boolean reset(UUID player, int number) {
        var run = ExpeditionWilds.of(player);
        if (run != null && run.trip != null || WAITING.containsKey(player)) return false;
        return AscensionApi.store().map(store -> store.resetTorn(player, number)).orElse(false);
    }

    // ------------------------------------------------------------------------------------------------------------------ on the way

    static void tick(MinecraftServer server) {
        if (WAITING.isEmpty()) return;
        for (var entry : List.copyOf(WAITING.entrySet())) {
            var owner = entry.getKey();
            var waiting = entry.getValue();
            var player = server.getPlayerList().getPlayer(owner);
            try {
                step(owner, waiting, player);
            } catch (RuntimeException failure) {
                WAITING.remove(owner);
                LOG.error("The trip of {} to torn Charter {} broke", owner, waiting.number, failure);
                tell(player, "The islands could not form. Ask again in a moment.", ChatFormatting.RED);
            }
        }
    }

    private static void step(UUID owner, Waiting waiting, ServerPlayer player) {
        if (player == null) { forget(owner); return; }
        waiting.ticks++;
        if (!player.level().dimension().equals(waiting.world) || player.position().distanceToSqr(waiting.from) > NEAR * NEAR) {
            forget(owner);
            tell(player, "You walked away, so the trip was called off. You can ask again any time.", ChatFormatting.YELLOW);
            return;
        }
        if (!AtlasExpedition.ready(waiting.where.slot(), waiting.plan)) {
            int ahead = AtlasExpedition.ahead(waiting.where.slot(), waiting.plan);
            if (ahead < 0) {                                                                    // another trip took the ground over, or it could not be raised
                WAITING.remove(owner);
                tell(player, "The islands could not form. Ask again in a moment.", ChatFormatting.RED);
                return;
            }
            if (waiting.ticks % 40 == 0) player.displayClientMessage(Component.literal(AtlasExpedition.waiting(ahead)).withStyle(ChatFormatting.AQUA), true);
            if (waiting.ticks == 200) SeasonLink.post(player, "torn.wait", SeasonLink.and(SeasonLink.with("n", waiting.number), "ahead", ahead));
            return;
        }
        if (!player.isAlive() || player.isPassenger() || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return;     // as soon as they are free
        WAITING.remove(owner);
        AscensionApi.store().orElseThrow().atlasIsland(owner, player.level().dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot());
        if (!AtlasIsland.arrive(player, waiting.where.slot(), waiting.where.type())) {
            tell(player, "The islands could not form. Ask again in a moment.", ChatFormatting.RED);
            return;
        }
        try {
            ExpeditionWilds.start(player, waiting.where, AtlasExpedition.take(waiting.where.slot()), terms(waiting.trip.kind), waiting.trip);
        } catch (RuntimeException failure) {
            LOG.error("Torn Charter {} of {} could not begin", waiting.number, owner, failure);
        }
        var run = ExpeditionWilds.of(owner);
        if (run == null) {                                                                      // nothing of it was used: they can ask again
            AtlasIsland.home(player);
            tell(player, "The islands could not form. Ask again in a moment.", ChatFormatting.RED);
            return;
        }
        TornIsles.told(run, waiting.trip, "torn.arrive", player.position());
    }

    /** Whoever waited does not any more, and islands nobody has begun to raise for them are not raised. */
    static void forget(UUID player) {
        var waiting = WAITING.remove(player);
        if (waiting != null) AtlasExpedition.drop(waiting.where.slot(), waiting.plan);
    }

    static void forget() {
        WAITING.clear();
        UNSAVED.clear();
    }

    private static void tell(ServerPlayer player, String line, ChatFormatting colour) {
        if (player != null) player.sendSystemMessage(Component.literal(line).withStyle(colour));
    }

    // ------------------------------------------------------------------------------------------------------------------ what lives there

    /** One player's torn Charter while they are on it: who lives there, and what becomes of it. */
    static final class Trip {
        final UUID owner;
        final int number;
        final TornKind kind;
        final List<Pokemon> wilds;
        final Pokemon prize;
        /** Catches still to be had. */
        final int left;
        /** The Pokemon in a ball that will hold, until it is caught. */
        Pokemon held;

        private Trip(UUID owner, TornKind kind, List<Pokemon> wilds, Pokemon prize, int left) {
            this.owner = owner;
            this.number = kind.number;
            this.kind = kind;
            this.wilds = wilds;
            this.prize = prize;
            this.left = left;
        }

        ExpeditionQuests.Quest quest() { return kind == TornKind.ORCHARD ? new TornQuest(this) : new TornHunt(this); }

        /** One was kept: saved here and now, so that no other ever is. */
        void caught(Pokemon pokemon) {
            held = null;
            try {
                var store = AscensionApi.store().orElseThrow();
                store.together(() -> {
                    store.mark(owner, kept(pokemon));
                    return store.tornCaught(owner, number, CATCHES);
                });
                // it is in their party or PC by now, but on the disk only at Cobblemon's next save: a crash before that would take the one catch there is
                var player = com.ascensionlib.AscensionApi.server().getPlayerList().getPlayer(owner);
                if (player != null) com.ascensionlib.auction.AuctionGuard.saveSoon(player);
            } catch (RuntimeException failure) {
                UNSAVED.add(owner);
                LOG.error("The catch of {} on torn Charter {} could not be saved", owner, number, failure);
            }
            SeasonLink.post(owner, "torn.caught", SeasonLink.with("n", number));
        }

        /** The prize was caught or beaten: closed for good, and paid once. */
        void finished() {
            var store = AscensionApi.store().orElseThrow();
            boolean again = store.finishTorn(owner, number).replayed();
            AscensionSeason.count("season-torn/" + number + "/" + owner, owner, "torn_finish", Integer.toString(number), 1);
            AscensionSeason.gift(UUID.nameUUIDFromBytes(("torn-balls|" + owner + "|" + number).getBytes(java.nio.charset.StandardCharsets.UTF_8)), owner, "cobblemon:poke_ball", BALLS);
            if (again) return;
            LOG.info("{} finished torn Charter {}", owner, number);
            SeasonLink.post(owner, "torn.finished", SeasonLink.with("n", number));
        }
    }

    /** The note that this Pokemon was kept: by its ID, so that a trip an operator made new again starts without any. */
    private static String kept(Pokemon pokemon) { return "torn:" + pokemon.getUuid(); }

    /** What this player finds: as saved, or rolled now and saved first. */
    private static Trip trip(ProgressionStore store, ServerPlayer player, TornKind kind) throws IOException {
        int number = kind.number;
        var owner = player.getUUID();
        var access = player.registryAccess();
        var saved = store.torn(owner, number).orElse(null);
        if (saved == null) saved = store.rollTorn(owner, number, roll(access, kind, AscensionSeason.levelCap(owner)));
        var texts = TornRoll.read(saved.contents());
        var all = new ArrayList<Pokemon>();
        for (var text : texts) all.add(new Pokemon().loadFromNBT(access, NbtIo.readCompressed(new ByteArrayInputStream(text), NbtAccounter.create(1 << 20))));
        int caught = UNSAVED.contains(owner) ? CATCHES : saved.caught();
        var marks = store.marks(owner);
        boolean known = all.stream().anyMatch(one -> marks.contains(kept(one)));
        // one that was kept is with its owner under this ID, and must not stand here under it as well
        if (caught > 0 || known) for (var one : all) if (!known || marks.contains(kept(one))) one.setUuid(UUID.randomUUID());
        return new Trip(owner, kind, List.copyOf(all.subList(0, all.size() - 1)), all.get(all.size() - 1), known ? 0 : Math.max(0, CATCHES - caught));
    }

    private static String roll(RegistryAccess access, TornKind kind, int cap) throws IOException {
        var random = new Random();
        var out = new ArrayList<byte[]>();
        var kinds = there(kind.wild);
        Collections.shuffle(kinds, random);
        for (int i = 0; i < kind.wilds(); i++) out.add(save(access, make(kinds.get(i % kinds.size()), kind.level(cap, random), null)));
        var prizes = there(kind.prize);
        out.add(save(access, make(prizes.get(random.nextInt(prizes.size())), kind.prizeLevel(cap), Rarity.UNCOMMON)));
        return TornRoll.write(out);
    }

    /** Those of a list that this server has. */
    private static ArrayList<String> there(List<String> names) {
        var out = new ArrayList<String>();
        for (var name : names) {
            var species = PokemonSpecies.getByName(name);
            if (species != null && species.getImplemented()) out.add(name);
        }
        if (out.isEmpty()) throw new IllegalStateException("None of these Pokemon are on this server: " + names);
        return out;
    }

    private static Pokemon make(String species, int level, Rarity floor) {
        var properties = new PokemonProperties();
        properties.setSpecies(species);
        properties.setLevel(level);
        var pokemon = properties.create();
        if (floor != null) ProfileZones.markFloor(pokemon, floor);
        return pokemon;
    }

    private static byte[] save(RegistryAccess access, Pokemon pokemon) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(pokemon.saveToNBT(access, new CompoundTag()), bytes);
        return bytes.toByteArray();
    }
}
