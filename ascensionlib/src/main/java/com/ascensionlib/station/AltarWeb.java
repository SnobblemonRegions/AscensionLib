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
        LandmarkProps.register();
        ShrineRite.register();
        com.ascensionlib.Departures.onLeave((server, player) -> OPEN.remove(player.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            tick++;
            for (var it = LATER.iterator(); it.hasNext(); ) {
                Later l = it.next();
                if (l.due() > tick) continue;
                it.remove();
                try { l.task().run(); } catch (RuntimeException failure) { LOG.error("A delayed altar reveal failed", failure); }
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            if (com.ascensionlib.Departures.gone(handler.getPlayer())) return;
            try {
                int n = deliver(handler.getPlayer());
                if (n > 0) handler.getPlayer().sendSystemMessage(Component.literal("[Wishing Shrine] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(n + " prize" + (n == 1 ? "" : "s") + " from an earlier wish delivered.").withStyle(ChatFormatting.WHITE)));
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

    /** What a play did: {@code prizeClass} names the group ("nothing", "small", "big", "jackpot"), {@code prizes} what arrived, {@code tier} the stake
     *  played ("bronze", "silver", "gold"; empty when refused), so the page spins that machine's reels. */
    public record Result(boolean ok, String text, String prizeClass, List<String> prizes, String tier) {
        public Result(boolean ok, String text, String prizeClass, List<String> prizes) { this(ok, text, prizeClass, prizes, ""); }
    }

    /** The page's reels stop on the result 2.1 s after it arrives (SnobblemonServer gen_ui_altar.py REEL_STOP_MS); the result sound and the jackpot
     *  announcement wait for them, so neither gives the outcome away while the reels still spin. */
    static final int REVEAL_TICKS = 42;
    private static final java.util.concurrent.ConcurrentLinkedQueue<Later> LATER = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static long tick;

    private record Later(long due, Runnable task) {}

    private static void later(Runnable task) { LATER.add(new Later(tick + REVEAL_TICKS, task)); }

    // ---- playing ------------------------------------------------------------------------------------------------------------------------------

    /** A play that was rolled and paid for, with nothing handed over yet; or why there was none ({@code refusal}, then the rest is empty). */
    record Committed(String refusal, WagerAltar.Outcome outcome, List<String> prizes) {
        static Committed refused(String why) { return new Committed(why, null, List.of()); }
    }

    /**
     * One play in one store transaction: the stake goes, wallet prizes arrive, and everything else is written down undelivered. The caller hands it
     * over with {@link #deliver} when the player has been shown the result.
     */
    static Committed commit(ServerPlayer player, WagerAltar.Tier tier, long revision) { return commit(player, tier, revision, false); }

    /** {@link #commit(ServerPlayer, WagerAltar.Tier, long)} while Jirachi is {@code awake}: bright and great wishes are twice as likely. */
    static Committed commit(ServerPlayer player, WagerAltar.Tier tier, long revision, boolean awake) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return Committed.refused("Ascension progression is not running.");
        var wallet = store.wallet(player.getUUID());
        for (var cost : tier.stake().entrySet())
            if (wallet.balance(cost.getKey()) < cost.getValue()) return Committed.refused("You cannot cover the " + title(tier) + " stake.");
        boolean cd = CobbleDollarsBridge.available();
        var op = UUID.randomUUID();
        try {
            store.playAltar(op, player.getUUID(), tier, cd, revision <= 0 ? com.cobbleascend.store.CraftRequest.ANY_REVISION : revision, awake);
        } catch (StoreException refused) {
            if (refused.code() == StoreException.Code.STALE_WALLET) return Committed.refused("Your wallet changed. Look again, then stake.");
            throw refused;
        } catch (com.cobbleascend.domain.v1.CraftException short_) {
            if (short_.reason() == com.cobbleascend.domain.v1.CraftException.Reason.INSUFFICIENT_FUNDS)
                return Committed.refused("You cannot cover the " + title(tier) + " stake.");
            throw short_;
        }
        var outcome = com.cobbleascend.store.ProgressionStore.altarOutcome(op, player.getUUID(), tier, cd, awake);
        var prizes = new ArrayList<String>();
        for (var prize : outcome.prizes()) prizes.add(describe(prize));
        return new Committed(null, outcome, List.copyOf(prizes));
    }

    static Result play(ServerPlayer player, String tierName, long revision) {
        var altar = Stations.near(player, OPEN.get(player.getUUID()), Station.ALTAR);
        if (altar == null) return new Result(false, "Stand by the Wager Altar to stake.", "", List.of());
        WagerAltar.Tier tier;
        try {
            tier = WagerAltar.Tier.valueOf(tierName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException bad) {
            return new Result(false, "Choose a stake.", "", List.of());
        }
        var committed = commit(player, tier, revision);
        if (committed.refusal() != null) return new Result(false, committed.refusal(), "", List.of());
        var outcome = committed.outcome();
        var prizes = committed.prizes();
        deliver(player);
        String cls = outcome.prizeClass().name().toLowerCase(Locale.ROOT);
        LOG.info("{} staked {} at the Wager Altar: {} {}", player.getGameProfile().getName(), tier, cls, prizes);
        var level = player.level();
        var pos = player.blockPosition();
        var server = player.getServer();
        String who = player.getGameProfile().getName();
        var kind = outcome.prizeClass();
        var wishedIn = player.serverLevel();
        later(() -> {
            LandmarkProps.cheer(wishedIn, altar.pos());               // Jirachi smiles at a wish, whatever it brought
            switch (kind) {
                case NOTHING -> level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
                case SMALL -> level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1f);
                case BIG -> level.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1f);
                case JACKPOT -> {
                    level.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 1f, 1f);
                    if (server != null) server.getPlayerList().broadcastSystemMessage(Component.literal("[Wager Altar] ").withStyle(ChatFormatting.GOLD)
                            .append(Component.literal(who + " hit the jackpot: " + String.join(", ", prizes) + "!").withStyle(ChatFormatting.YELLOW)), false);
                }
            }
        });
        String text = prizes.isEmpty() ? "The Altar keeps your stake. Nothing this time." : "You won " + String.join(", ", prizes) + ".";
        return new Result(true, text, cls, prizes, tier.name().toLowerCase(Locale.ROOT));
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
                case ITEM -> {
                    var item = prize.item() == null ? null
                            : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("cobblemon", prize.item())).orElse(null);
                    if (item == null) LOG.error("Altar prize {}#{}: no item cobblemon:{}; marked so it is not retried", prize.playId(), prize.index(), prize.item());
                    else {
                        int left = Math.max(1, prize.amount());
                        while (left > 0) {
                            var stack = new net.minecraft.world.item.ItemStack(item, Math.min(left, item.getDefaultMaxStackSize()));
                            left -= stack.getCount();
                            if (!player.getInventory().add(stack)) player.drop(stack, false);
                        }
                    }
                    yield true;
                }
            };
            if (!done) continue;
            // marked after handing over: the store commits at once while the inventory saves later, so the reverse order could lose a prize
            store.markAltarPrizeDelivered(prize.playId(), prize.index());
            n++;
        }
        return n;
    }

    static String describe(WagerAltar.Prize prize) {
        return switch (prize.kind()) {
            case MATERIAL -> String.format(Locale.ROOT, "%,d", prize.amount()) + " " + materialName(prize.material(), prize.amount());
            case CAPTURE_TICKET -> WagerAltar.ticketName(prize.floor()).replaceFirst("^an? ", "");
            case COBBLEDOLLARS -> String.format(Locale.ROOT, "%,d", prize.cobbleDollars()) + " CobbleDollars";
            case ITEM -> prize.amount() == 1 ? WagerAltar.article(WagerAltar.itemName(prize.item(), 1)) : prize.amount() + " " + WagerAltar.itemName(prize.item(), prize.amount());
        };
    }

    static String materialName(MaterialId material, long amount) {
        var spec = com.cobbleascend.domain.v1.CurrencyItems.all().get(material);
        return plural(spec == null ? material.id() : spec.name(), amount);
    }

    /** A material's name for an amount: "2 Facets", but "2,000 Resonance Dust" (dust is uncountable, never "Dusts"). */
    static String plural(String name, long amount) {
        return amount == 1 || name.endsWith("s") || name.endsWith("Dust") ? name : name + "s";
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
