package com.ascensionlib.charter;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CharterDrops;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.MeteorRewards;
import com.cobbleascend.store.ProgressionStore;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hands out the inks and the seal: from celestial bosses and from the reward box of a prestige. Each payment is recorded in the store first, as
 * voucher items waiting for their owner, so being offline, a full inventory or a crash loses nothing.
 */
public final class CharterMaterials {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");

    private CharterMaterials() {}

    /** What a celestial boss drops for one player it pays; once for each boss and player. */
    public static void payCelestial(MinecraftServer server, ProgressionStore store, String encounterId, MeteorRewards.Size size, UUID owner) {
        var operation = UUID.nameUUIDFromBytes(("celestial-materials|" + encounterId + "|" + owner).getBytes(StandardCharsets.UTF_8));
        var paid = store.payCelestialMaterials(operation, owner, size);
        if (paid.replayed()) return;
        LOG.info("{} got {} from celestial boss {}", owner, list(paid.cost()), encounterId);
        com.ascensionlib.wallet.HandOvers.soon(owner, () -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;                                       // it waits, and is delivered when they join
            tell(player, "The celestial boss dropped " + list(paid.cost()) + ".");
            WalletItems.deliverPending(player);
        });
    }

    /** The reward box of a prestige that has just happened. Never throws: the prestige stands whatever becomes of the box. */
    public static void payPrestigeBox(ServerPlayer player, UUID pokemonId, int rank) {
        com.ascensionlib.season.counters.SeasonCounters.prestiged(player, pokemonId, rank);
        try {
            var store = AscensionApi.store().orElse(null);
            if (store == null) return;
            var paid = store.payPrestigeBox(player.getUUID(), pokemonId, rank).orElse(null);
            if (paid == null) {
                tell(player, "You have had your " + CharterDrops.BOXES_PER_WEEK + " prestige reward boxes this week. More from Monday (UTC).");
                return;
            }
            if (paid.replayed()) return;
            LOG.info("{} got a prestige reward box for {} at rank {}: {}", player.getUUID(), pokemonId, rank, list(paid.cost()));
            tell(player, "Prestige reward box (" + store.prestigeBoxesThisWeek(player.getUUID()) + " of " + CharterDrops.BOXES_PER_WEEK + " this week): "
                    + list(paid.cost()) + ".");
            WalletItems.deliverPending(player);
        } catch (RuntimeException failure) {
            LOG.error("The prestige reward box of {} for {} at rank {} could not be paid", player.getUUID(), pokemonId, rank, failure);
            tell(player, "Your prestige reward box could not be paid just now. Tell an admin: this is logged.");
        }
    }

    /**
     * What a chest of a Nether or End place holds for this player's Charters, besides its loot. Asked at every opening and settled once for each
     * chest and player, so a crash between the loot and this payment only means the next opening pays it. Never throws: the chest opens regardless.
     */
    public static void payPlaceChest(ServerPlayer player, String chestKey, com.ascensionlib.expedition.Expeditions.Thing thing) {
        var chest = switch (thing.chest().orElseThrow()) {
            case VAULT -> CharterDrops.PlaceChest.VAULT;
            case HIDDEN -> CharterDrops.PlaceChest.HIDDEN;
            case CRATE -> null;
        };
        if (chest == null) return;
        try {
            var store = AscensionApi.store().orElse(null);
            if (store == null) return;
            var operation = UUID.nameUUIDFromBytes(("place-chest|" + chestKey + "|" + player.getUUID()).getBytes(StandardCharsets.UTF_8));
            var paid = store.payPlaceChest(operation, player.getUUID(), chest, CharterDrops.PLACE_TYPES.getOrDefault(thing.expedition().id(), java.util.List.of())).orElse(null);
            if (paid == null || paid.replayed()) return;
            boolean charter = store.charter(ProgressionStore.charterId(operation)).isPresent();
            LOG.info("{} found {}{} in {}", player.getUUID(), list(paid.cost()), charter ? " and a Route Charter" : "", chestKey);
            if (!paid.cost().isEmpty()) {
                tell(player, "Also in the chest: " + list(paid.cost()) + ".");
                WalletItems.deliverPending(player);
            }
            if (charter) {
                tell(player, "And a Route Charter! Take it to the Charting Atlas at spawn.");
                com.ascensionlib.atlas.AtlasPortals.handOver(player, store);
            }
        } catch (RuntimeException failure) {
            LOG.error("What {} holds for {}'s Charters could not be paid; the next opening tries again", chestKey, player.getUUID(), failure);
        }
    }

    private static String list(Map<MaterialId, Long> materials) {
        return materials.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getValue() + " " + CurrencyItems.spec(entry.getKey()).name()).collect(Collectors.joining(", "));
    }

    private static void tell(ServerPlayer player, String line) {
        player.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
