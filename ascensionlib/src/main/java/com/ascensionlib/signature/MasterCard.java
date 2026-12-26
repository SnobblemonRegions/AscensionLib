package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.GuiPresence;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.LevelUpEvent;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells players that a level 100 Pokemon can have a move of their own (owner, 2026-12-26: without it nobody knows where to go): a card (native page
 * {@code ascensionlib_master}) when one reaches level 100, with a button that opens the Signature Move page on it. It waits for battles, danger and open screens to
 * pass. A player who had such a Pokemon already gets it once, after joining. A chat line with the same button stays behind.
 */
final class MasterCard {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Signature");
    /** Ticks: after the level, after joining (the Welcome Back card goes first), how long to wait for a quiet moment, and quiet after a hit. */
    static final int LEVEL_TICKS = 40, JOIN_TICKS = 260, GIVE_UP_TICKS = 20 * 600, CALM_TICKS = 100;

    /** {@code pokemon} is null after joining: any in the party that can have a move. */
    record Due(UUID pokemon, int tick) {}
    record Page(String name, String sprite, boolean disc) {}

    static final Map<UUID, Due> DUE = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> SHOWN = new ConcurrentHashMap<>();
    static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private MasterCard() {}

    static void register() {
        CobblemonEvents.LEVEL_UP_EVENT.subscribe((Consumer<LevelUpEvent>) event -> {
            if (event.getOldLevel() >= SignatureMoves.MIN_LEVEL || event.getNewLevel() < SignatureMoves.MIN_LEVEL) return;
            var player = event.getPokemon().getOwnerPlayer();
            // the event can come before the level is applied: the card looks again when it opens
            if (player != null) DUE.put(player.getUUID(), new Due(event.getPokemon().getUuid(), player.server.getTickCount() + LEVEL_TICKS));
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> joined(handler.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { DUE.remove(handler.getPlayer().getUUID()); SHOWN.remove(handler.getPlayer().getUUID()); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { DUE.clear(); SHOWN.clear(); });
        ServerTickEvents.END_SERVER_TICK.register(MasterCard::tick);
        on("ready", player -> { var page = page(player); if (page != null) WebUi.emit(player, "masterView", page); });
        on("make", player -> { if (RateLimit.allow(player.getUUID(), "master", 3, 1)) SignatureWeb.open(player, party(player, SHOWN.get(player.getUUID()))); });
    }

    private static void on(String name, Consumer<ServerPlayer> action) {
        WebUi.PageHandler handler = (player, o) -> action.accept(player);
        HANDLERS.put("ascension_master_" + name, handler);
        WebUi.listen("ascension_master_" + name, handler);
    }

    static void joined(ServerPlayer player) {
        DUE.putIfAbsent(player.getUUID(), new Due(null, player.server.getTickCount() + JOIN_TICKS));
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (DUE.isEmpty() || now % 10 != 0) return;
        for (var en : DUE.entrySet()) {
            var due = en.getValue();
            if (due.tick() > now) continue;
            var player = server.getPlayerList().getPlayer(en.getKey());
            if (player == null) { DUE.remove(en.getKey(), due); continue; }
            boolean late = now - due.tick() >= GIVE_UP_TICKS;
            if (busy(player) && !late) continue;
            DUE.remove(en.getKey(), due);
            try { tell(player, due.pokemon(), !late); } catch (RuntimeException failure) { LOG.error("Telling {} about their level 100 Pokemon failed", player.getGameProfile().getName(), failure); }
        }
    }

    private static boolean busy(ServerPlayer player) {
        return GuiPresence.isOpen(player.getUUID()) || BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null || player.containerMenu != player.inventoryMenu || !player.isAlive()
                || player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < CALM_TICKS;
    }

    /** Whether this is a level 100 Pokemon that has no custom move and could get one. */
    private static boolean ready(ServerPlayer player, Pokemon p) {
        return p != null && p.getLevel() >= SignatureMoves.MIN_LEVEL && SignatureBook.known(p) == null && SignatureWeb.refusal(player, p).isEmpty();
    }

    private static Pokemon party(ServerPlayer player, UUID id) { return id == null ? null : Cobblemon.INSTANCE.getStorage().getParty(player).get(id); }

    /** Shows the card and leaves the chat line. {@code card} false: only the line. */
    static void tell(ServerPlayer player, UUID pokemon, boolean card) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        var mon = party(player, pokemon);
        if (pokemon == null) {                                                                   // joined: once ever, and only for the free move
            if (store.customMoveTold(player.getUUID()) || SignatureBook.needsDisc(player.getUUID())) return;
            for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (mon == null && ready(player, p)) mon = p;
        }
        if (!ready(player, mon)) return;                                                         // boxed or traded meanwhile: the next join tells them
        String name = mon.getDisplayName(false).getString();
        boolean needs = SignatureBook.needsDisc(player.getUUID());
        if (needs && CustomTms.discs(player) < 1) {
            player.sendSystemMessage(Component.literal(name + " reached level 100! Find a Master Disc in Charters to make a move for it.").withStyle(ChatFormatting.GOLD));
            return;
        }
        store.tellCustomMove(player.getUUID());
        player.sendSystemMessage(Component.literal(name + " is level 100! You can make a move of your own for it. ").withStyle(ChatFormatting.GOLD).append(button()));
        player.playNotifySound(CobblemonSounds.MOVE_LEARN, SoundSource.MASTER, 1, 1);
        if (!card || !WebUi.canShow(player)) return;
        SHOWN.put(player.getUUID(), mon.getUuid());
        WebUi.open(player, "master.html");
    }

    static Page page(ServerPlayer player) {
        var mon = party(player, SHOWN.get(player.getUUID()));
        return mon == null || AscensionApi.store().isEmpty() ? null : new Page(mon.getDisplayName(false).getString(), BoxWeb.sprite(mon), SignatureBook.needsDisc(player.getUUID()));
    }

    /** [Make a move], for a chat line. */
    static MutableComponent button() {
        return Component.literal("[Make a move]").withStyle(style -> style.withColor(ChatFormatting.AQUA).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ascend signature")).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("/ascend signature"))));
    }
}
