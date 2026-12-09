package com.ascensionlib.station;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.WagerAltar;
import com.cobbleascend.store.StoreException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Wager Altar page ({@code altar.html}, the native page {@code ascensionlib_altar}): the three stake tiers, every prize group with its odds and
 * what it can pay, and a Stake button. A play is one store transaction ({@link com.cobbleascend.store.ProgressionStore#playAltar}): the stake goes,
 * wallet prizes arrive, and tickets and CobbleDollars are written down undelivered, then handed over and marked. Anything not handed over (a crash, a
 * full inventory is fine: items drop) is handed over at the next login.
 */
public final class AltarWeb {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/WagerAltar");

    private static final Map<UUID, String> OPEN = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private AltarWeb() {}

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OPEN.remove(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            try {
                int n = deliver(handler.getPlayer());
                if (n > 0) handler.getPlayer().sendSystemMessage(Component.literal("[Wager Altar] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(n + " prize" + (n == 1 ? "" : "s") + " from an earlier play delivered.").withStyle(ChatFormatting.WHITE)));
            } catch (RuntimeException failure) {
                LOG.error("Delivering altar prizes to {} at login failed", handler.getPlayer().getGameProfile().getName(), failure);
            }
        }));
        on("ascension_altar_ready", (player, o) -> {
            if (RateLimit.allow(player.getUUID(), "altar.view", 6, 3)) send(player, null);
        });
        on("ascension_altar_play", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "altar.act", 2, 1)) return;
            Result result;
            try {
                result = play(player, WebUi.str(o, "tier", 8), WebUi.num(o, "revision"));
            } catch (RuntimeException failure) {
                LOG.error("An altar play for {} failed", player.getGameProfile().getName(), failure);
                result = new Result(false, "The Altar flickered. Nothing was staked; try again.", "", List.of());
            }
            if (com.ascensionlib.research.RaidResearchTestCommand.ENABLED)
                LOG.info("Altar note for {}: {} {} [{}] {}", player.getGameProfile().getName(), result.ok() ? "OK" : "REFUSED", result.prizeClass(),
                        String.join("; ", result.prizes()), result.text());
            send(player, result);
        });
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    static void open(ServerPlayer player, StationSites.Site site) {
        if (AscensionApi.store().isEmpty()) {
            player.displayClientMessage(Component.literal("Ascension progression is not running.").withStyle(ChatFormatting.RED), true);
            return;
        }
        OPEN.put(player.getUUID(), site.key());
        if (!WebUi.open(player, "altar.html"))
            player.displayClientMessage(Component.literal("The Wager Altar page needs the Snobblemon client.").withStyle(ChatFormatting.RED), true);
    }

    /** Test seam: as if the player had opened this station's page. */
    static void openForTest(ServerPlayer player, StationSites.Site site) { OPEN.put(player.getUUID(), site.key()); }

    /** What a play did: {@code prizeClass} names the group ("nothing", "small", "big", "jackpot"), {@code prizes} what arrived. */
    public record Result(boolean ok, String text, String prizeClass, List<String> prizes) {}

    // ---- playing ------------------------------------------------------------------------------------------------------------------------------

    static Result play(ServerPlayer player, String tierName, long revision) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Result(false, "Ascension progression is not running.", "", List.of());
        if (Stations.near(player, OPEN.get(player.getUUID()), Station.ALTAR) == null) return new Result(false, "Stand by the Wager Altar to stake.", "", List.of());
        WagerAltar.Tier tier;
        try {
            tier = WagerAltar.Tier.valueOf(tierName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException bad) {
            return new Result(false, "Choose a stake.", "", List.of());
        }
        var wallet = store.wallet(player.getUUID());
        for (var cost : tier.stake().entrySet())
            if (wallet.balance(cost.getKey()) < cost.getValue()) return new Result(false, "You cannot cover the " + title(tier) + " stake.", "", List.of());
        boolean cd = CobbleDollarsBridge.available();
        var op = UUID.randomUUID();
        try {
            store.playAltar(op, player.getUUID(), tier, cd, revision <= 0 ? com.cobbleascend.store.CraftRequest.ANY_REVISION : revision);
        } catch (StoreException refused) {
            if (refused.code() == StoreException.Code.STALE_WALLET) return new Result(false, "Your wallet changed. Look again, then stake.", "", List.of());
            throw refused;
        } catch (com.cobbleascend.domain.v1.CraftException short_) {
            if (short_.reason() == com.cobbleascend.domain.v1.CraftException.Reason.INSUFFICIENT_FUNDS)
                return new Result(false, "You cannot cover the " + title(tier) + " stake.", "", List.of());
            throw short_;
        }
        var outcome = com.cobbleascend.store.ProgressionStore.altarOutcome(op, player.getUUID(), tier, cd);
        deliver(player);
        var prizes = new ArrayList<String>();
        for (var prize : outcome.prizes()) prizes.add(describe(prize));
        String cls = outcome.prizeClass().name().toLowerCase(Locale.ROOT);
        LOG.info("{} staked {} at the Wager Altar: {} {}", player.getGameProfile().getName(), tier, cls, prizes);
        switch (outcome.prizeClass()) {
            case NOTHING -> player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
            case SMALL -> player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1f);
            case BIG -> player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1f);
            case JACKPOT -> {
                player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 1f, 1f);
                var server = player.getServer();
                if (server != null) server.getPlayerList().broadcastSystemMessage(Component.literal("[Wager Altar] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(player.getGameProfile().getName() + " hit the jackpot: " + String.join(", ", prizes) + "!")
                                .withStyle(ChatFormatting.YELLOW)), false);
            }
        }
        String text = outcome.prizes().isEmpty() ? "The Altar keeps your stake. Nothing this time."
                : "You won " + String.join(", ", prizes) + ".";
        return new Result(true, text, cls, prizes);
    }

    /** Hands over every prize written down but not yet delivered; returns how many were. Items that do not fit drop at the player's feet. */
    static int deliver(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return 0;
        int n = 0;
        for (var prize : store.undeliveredAltarPrizes(player.getUUID())) {
            boolean done = switch (prize.kind()) {
                case CAPTURE_TICKET -> {
                    if (prize.floor() == null || com.cobbleascend.domain.v1.CurrencyItems.ticket(prize.floor()) == null) {
                        LOG.error("Altar prize {}#{} names no ticket ({}); marked so it is not retried", prize.playId(), prize.index(), prize.floor());
                        yield true;
                    }
                    CaptureTickets.give(player, prize.floor(), Math.max(1, prize.amount()));
                    yield true;
                }
                case COBBLEDOLLARS -> CobbleDollarsBridge.pay(player, prize.amount());       // not now: kept, and paid at a later login
                case MATERIAL -> true;                                                       // credited with the stake: never written down
            };
            if (!done) continue;
            // marked after handing over: the store commits at once while the inventory saves later, so the reverse order could lose a prize
            store.markAltarPrizeDelivered(prize.playId(), prize.index());
            n++;
        }
        return n;
    }

    private static String describe(WagerAltar.Prize prize) {
        return switch (prize.kind()) {
            case MATERIAL -> String.format(Locale.ROOT, "%,d", prize.amount()) + " " + materialName(prize.material(), prize.amount());
            case CAPTURE_TICKET -> WagerAltar.ticketName(prize.floor()).replaceFirst("^an? ", "");
            case COBBLEDOLLARS -> String.format(Locale.ROOT, "%,d", prize.cobbleDollars()) + " CobbleDollars";
        };
    }

    private static String materialName(MaterialId material, long amount) {
        var spec = com.cobbleascend.domain.v1.CurrencyItems.all().get(material);
        String name = spec == null ? material.id() : spec.name();
        return amount == 1 || name.endsWith("s") ? name : name + "s";
    }

    private static String title(WagerAltar.Tier tier) {
        String id = tier.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    // ---- the page ------------------------------------------------------------------------------------------------------------------------------

    /** One prize group of a tier: its odds in tenths of a percent and what it can pay. */
    public record Group(String id, int permille, List<String> prizes) {}

    public record Stake(String material, String name, long amount, long held) {}

    public record TierView(String id, String name, List<Stake> stake, boolean affordable, List<Group> groups) {}

    public record Page(long revision, boolean cobbleDollars, List<TierView> tiers, int undelivered, Result result) {}

    static void send(ServerPlayer player, Result result) {
        var store = AscensionApi.store().orElse(null);
        if (store == null || !OPEN.containsKey(player.getUUID())) return;
        var wallet = store.wallet(player.getUUID());
        boolean cd = CobbleDollarsBridge.available();
        var tiers = new ArrayList<TierView>();
        for (var tier : WagerAltar.Tier.values()) {
            var stake = new ArrayList<Stake>();
            boolean affordable = true;
            for (var cost : tier.stake().entrySet()) {
                long held = wallet.balance(cost.getKey());
                affordable &= held >= cost.getValue();
                stake.add(new Stake(cost.getKey().id(), materialName(cost.getKey(), cost.getValue()), cost.getValue(), held));
            }
            var groups = new ArrayList<Group>();
            int rest = 1000 - WagerAltar.JACKPOT_PERMILLE - WagerAltar.BIG_PERMILLE - WagerAltar.SMALL_PERMILLE;
            groups.add(new Group("jackpot", WagerAltar.JACKPOT_PERMILLE, WagerAltar.preview(tier, WagerAltar.PrizeClass.JACKPOT, cd)));
            groups.add(new Group("big", WagerAltar.BIG_PERMILLE, WagerAltar.preview(tier, WagerAltar.PrizeClass.BIG, cd)));
            groups.add(new Group("small", WagerAltar.SMALL_PERMILLE, WagerAltar.preview(tier, WagerAltar.PrizeClass.SMALL, cd)));
            groups.add(new Group("nothing", rest, List.of()));
            tiers.add(new TierView(tier.name().toLowerCase(Locale.ROOT), title(tier), stake, affordable, groups));
        }
        WebUi.emit(player, "altarView", new Page(wallet.revision(), cd, tiers, store.undeliveredAltarPrizes(player.getUUID()).size(), result));
    }
}
