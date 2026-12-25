package com.ascensionlib.box;

import com.ascensionlib.AscensionApi;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.TradeEvent;
import com.cobblemon.mod.common.api.events.storage.ReleasePokemonEvent;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Smart Box's locks (docs/SMART-BOX.md): a Pokemon its owner locked cannot be released, traded, handed to the professor or consumed by a fusion until
 * they unlock it. Battles, training and crafting are not affected. The map mirrors the store's {@code kept_pokemon}, so the checks never read the database.
 * A lock counts only for the player who set it: a Pokemon that changed hands some other way (an auction) is not locked for its new owner.
 *
 * <p>Also keeps the week's released Pokemon honest: every release, from Cobblemon's own PC too, is written down so it can be taken back, and a record whose
 * Pokemon is still with its owner (a crash between the two steps) is dropped at login, so one Pokemon can never become two.
 */
public final class BoxLocks {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Box");
    private static final Map<UUID, UUID> LOCKED = new ConcurrentHashMap<>();
    public static final String REASON = "You locked this Pokemon. Unlock it in the Smart Box (/ascend box) first.";

    private BoxLocks() {}

    public static boolean locked(UUID owner, UUID pokemon) { return owner != null && pokemon != null && owner.equals(LOCKED.get(pokemon)); }

    public static boolean locked(Pokemon pokemon) { return pokemon != null && locked(pokemon.getOwnerUUID(), pokemon.getUuid()); }

    static void set(UUID owner, UUID pokemon, boolean on) {
        AscensionApi.store().orElseThrow().keepPokemon(owner, pokemon, on);
        if (on) LOCKED.put(pokemon, owner); else LOCKED.remove(pokemon);
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LOCKED.clear();
            AscensionApi.store().ifPresent(store -> {
                LOCKED.putAll(store.keptPokemon());
                int gone = store.purgeReleased();
                if (gone > 0) LOG.info("{} released Pokemon are past their week and were cleared out", gone);
            });
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LOCKED.clear());
        CobblemonEvents.POKEMON_RELEASED_EVENT_PRE.subscribe((Consumer<ReleasePokemonEvent.Pre>) event -> {
            if (!locked(event.getPokemon()) && !locked(event.getPlayer().getUUID(), event.getPokemon().getUuid())) return;
            event.cancel();
            event.getPlayer().sendSystemMessage(Component.literal(REASON).withStyle(ChatFormatting.RED));
        });
        CobblemonEvents.POKEMON_RELEASED_EVENT_POST.subscribe((Consumer<ReleasePokemonEvent.Post>) event -> {
            if (BoxWeb.releasing()) return;          // the Smart Box wrote its own down before removing them
            try {
                var store = AscensionApi.store().orElse(null);
                if (store != null) store.recordReleased(java.util.List.of(BoxWeb.record(event.getPlayer(), event.getPokemon())));
            } catch (RuntimeException failure) {
                LOG.error("A released Pokemon ({}) could not be written down; it cannot be taken back", event.getPokemon().getUuid(), failure);
            }
        });
        CobblemonEvents.TRADE_EVENT_PRE.subscribe((Consumer<TradeEvent.Pre>) event -> {
            if (!locked(event.getTradeParticipant1Pokemon()) && !locked(event.getTradeParticipant2Pokemon())) return;
            event.cancel();
            for (var pokemon : java.util.List.of(event.getTradeParticipant1Pokemon(), event.getTradeParticipant2Pokemon())) {
                var owner = pokemon.getOwnerPlayer();
                if (owner != null && locked(pokemon)) owner.sendSystemMessage(Component.literal(REASON).withStyle(ChatFormatting.RED));
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> settle(handler.getPlayer())));
    }

    /** Drops the release record of any Pokemon this player still has. */
    static void settle(ServerPlayer player) {
        try {
            var store = AscensionApi.store().orElse(null);
            if (store == null) return;
            var storage = Cobblemon.INSTANCE.getStorage();
            for (var released : store.released(player.getUUID()))
                if (storage.getPC(player).get(released.pokemonId()) != null || storage.getParty(player).get(released.pokemonId()) != null) {
                    store.forgetReleased(released.pokemonId());
                    LOG.warn("{} still has {}, which was written down as released (the server stopped in between); the record is dropped",
                            player.getGameProfile().getName(), released.pokemonId());
                }
        } catch (RuntimeException failure) {
            LOG.error("Settling released Pokemon for {} failed", player.getGameProfile().getName(), failure);
        }
    }
}
