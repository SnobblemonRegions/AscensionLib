package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.PrestigeRank;
import com.ascensionlib.charter.CharterItems;
import com.ascensionlib.charter.CharterPayment;
import com.ascensionlib.constellation.StarItems;
import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.StarSocket;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.Cobblemon;
import com.google.gson.JsonObject;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Where a player stands with Charters, stars and Keepers, told to the season guide at login and after a change, never on a clock: whoever changes
 * something says {@link #changed}, and the next second's tick reads the numbers once. The Pokemon counted are those in the party.
 */
public final class SeasonRecords {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final Set<UUID> CHANGED = ConcurrentHashMap.newKeySet();
    private static boolean said;

    private SeasonRecords() {}

    public static void changed(UUID player) { if (player != null && AscensionSeason.enabled()) CHANGED.add(player); }

    /** A star was set in a Pokemon: noted for the Atlas page, which shows corrupting from then on. */
    public static void starSet(UUID player) {
        AtlasPortals.note(player, AtlasTabs.STAR_SET);
        changed(player);
    }

    static void forget(UUID player) { CHANGED.remove(player); }

    static void tick(MinecraftServer server) {
        if (CHANGED.isEmpty()) return;
        for (var id : Set.copyOf(CHANGED)) {
            CHANGED.remove(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player == null || com.ascensionlib.Departures.gone(player)) continue;
            try {
                AscensionApi.store().ifPresent(store -> SeasonLink.post(player, "records", of(player, store)));
            } catch (RuntimeException failure) {
                if (!said) LOG.error("The season records of {} could not be read; later failures are not logged", id, failure);
                said = true;
            }
        }
    }

    /** Whether a star has been set, by the note or, for who did it before notes were made, by a look at the party. */
    static boolean hasSetStar(ServerPlayer player, Set<String> marks) {
        if (marks.contains(AtlasTabs.STAR_SET)) return true;
        var service = AscensionApi.service().orElse(null);
        if (service == null || com.ascensionlib.Departures.gone(player)) return false;
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) if (!service.starsOf(pokemon.getUuid()).isEmpty()) return true;
        return false;
    }

    private static JsonObject of(ServerPlayer player, ProgressionStore store) {
        var id = player.getUUID();
        var out = new JsonObject();
        var carried = new HashSet<UUID>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) CharterItems.parse(inventory.getItem(i)).ifPresent(carried::add);
        var marks = store.marks(id);
        int lit = store.atlasStars(id).size();
        out.addProperty("charters", carried.size());
        out.addProperty("waiting", !store.atlasReturning(id).isEmpty());
        out.addProperty("gates", marks.contains(CharterItems.GATE) ? 1 : 0);
        out.addProperty("maps", AtlasTabs.maps(marks, lit));
        out.addProperty("starsLit", lit);
        long wallet = store.wallet(id).balance(MaterialId.STAR_CORE);
        out.addProperty("cores", wallet + CharterPayment.carried(player, MaterialId.STAR_CORE));
        out.addProperty("walletCores", wallet);
        out.addProperty("starsMade", store.starBook(id).size());
        var state = store.legends(id);
        int calling = 0;
        var shards = new JsonObject();
        for (var keeper : Keepers.values()) {
            var progress = state.progress().get(keeper.legend);
            calling += progress.stars() + progress.golden();
            if (progress.fragments() > 0) shards.addProperty(keeper.id(), progress.fragments());
        }
        out.addProperty("callingStars", calling);
        out.add("shards", shards);
        out.addProperty("freeCharter", state.freeCharters() > 0);
        out.addProperty("tierThree", state.open());
        AscensionApi.service().ifPresent(service -> {
            var rules = service.starRules();
            var empty = EnumSet.noneOf(StarSocket.class);
            int open = 0, set = 0, prestiges = 0, best = 0;
            for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                int rank = PrestigeRank.of(pokemon);
                var stars = service.starsOf(pokemon.getUuid());
                prestiges += rank;
                best = Math.max(best, rank);
                set += stars.stars().size();
                for (var socket : StarSocket.values())
                    if (rules.socketOpen(rank, socket) && stars.get(socket) == null) {
                        open++;
                        empty.add(socket);
                    }
            }
            boolean fits = false;
            var held = StarItems.carried(player);
            for (var star : held) {
                try {
                    fits |= empty.contains(rules.star(star.starId()).socket());
                } catch (RuntimeException unknownStar) {
                    // a star a newer catalog dropped fits nowhere
                }
            }
            out.addProperty("sockets", open);
            out.addProperty("fits", fits);
            out.addProperty("starsHeld", held.size());
            out.addProperty("starsSet", set);
            out.addProperty("prestiges", prestiges);
            out.addProperty("bestRank", best);
        });
        return out;
    }
}
