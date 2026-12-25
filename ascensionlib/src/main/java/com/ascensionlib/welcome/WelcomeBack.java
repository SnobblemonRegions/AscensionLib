package com.ascensionlib.welcome;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.auction.AuctionGuard;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.web.GuiPresence;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Welcome Back (docs/WELCOME-BACK.md): one card a few seconds after login when somebody was away for a few hours and something happened: auctions sold or ended,
 * a study finished, rewards waiting for room, records beaten. Nothing to say means no card. One press closes it, another turns it off for good.
 *
 * <p>Other mods add their own lines with {@link #source}; a source that fails is skipped and logged.
 */
public final class WelcomeBack {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Welcome");
    /** Away for less than this is not worth a card. */
    static final long MIN_AWAY_MILLIS = 4L * 3_600_000L;
    /** Ticks after login: the overlay opens and pending rewards are handed out first. */
    static final int DELAY_TICKS = 160, GIVE_UP_TICKS = 20 * 90;
    /** How often the leave note is refreshed, so a crash loses little. */
    static final int NOTE_TICKS = 20 * 60 * 5;
    static final int MAX_LINES = 8;

    /** One line of the card. {@code color} is #RRGGBB. {@code button} is "" for none; {@code press} then runs on the server thread and must check everything itself. */
    public record Line(String icon, String color, String title, String text, String button, Consumer<ServerPlayer> press) {
        public Line(String color, String title, String text, String button, Consumer<ServerPlayer> press) { this("star", color, title, text, button, press); }

        public Line(String color, String title, String text) { this("star", color, title, text, "", null); }

        /** The same line with one of the card's pictures: star, coin, unsold, study, gift, raid, rank, upgrade or released. */
        public Line with(String picture) { return new Line(picture, color, title, text, button, press); }
    }

    /** Says what happened to a player since {@code sinceMillis}; empty when nothing. Called on the server thread at most once per login; keep it quick. */
    public interface Source { List<Line> lines(ServerPlayer player, long sinceMillis); }

    private record Due(int tick, long since, WelcomeNote note) {}

    private static final Map<String, Source> SOURCES = new LinkedHashMap<>();
    private static final Map<UUID, Due> DUE = new ConcurrentHashMap<>();
    private static final Map<UUID, List<Line>> SHOWN = new ConcurrentHashMap<>();
    private static final Map<UUID, Page> PAGES = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private WelcomeBack() {}

    /** Adds (or replaces) a source of lines, shown after the built-in ones in the order they were added. */
    public static synchronized void source(String id, Source source) { SOURCES.put(id, source); }

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> joined(handler.getPlayer())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var id = handler.getPlayer().getUUID();
            // gone before the card came: keep the old note, so the next login still tells them
            if (DUE.remove(id) == null) note(handler.getPlayer());
            SHOWN.remove(id);
            PAGES.remove(id);
        });
        // the store is closed before the players are disconnected, so a stop writes everyone's note itself, ahead of every other stop handler
        var first = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ascensionlib", "welcome_first");
        ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        ServerLifecycleEvents.SERVER_STOPPING.register(first, server -> {
            for (var player : server.getPlayerList().getPlayers()) if (DUE.remove(player.getUUID()) == null) note(player);
            DUE.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(WelcomeBack::tick);
        on("ascension_welcome_ready", (player, o) -> {
            var page = PAGES.get(player.getUUID());
            if (page != null) WebUi.emit(player, "welcomeView", page);
        });
        on("ascension_welcome_press", (player, o) -> {
            var lines = SHOWN.get(player.getUUID());
            int n = (int) WebUi.num(o, "n");
            if (lines == null || n < 0 || n >= lines.size() || lines.get(n).press() == null || !RateLimit.allow(player.getUUID(), "welcome", 3, 1)) return;
            lines.get(n).press().accept(player);
        });
        on("ascension_welcome_off", (player, o) -> set(player, false));
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    /** Turns the card on or off for a player and tells them. */
    public static int set(ServerPlayer player, boolean on) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return 0;
        store.welcomeCard(player.getUUID(), on);
        player.sendSystemMessage(Component.literal(on ? "Welcome Back is on." : "Welcome Back is off. Turn it on again with /ascend welcome on.").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    static void joined(ServerPlayer player) {
        try {
            var store = AscensionApi.store().orElse(null);
            var last = store == null ? null : store.lastSeen(player.getUUID()).orElse(null);
            if (last == null || !last.card() || System.currentTimeMillis() - last.at() < MIN_AWAY_MILLIS) return;
            DUE.put(player.getUUID(), new Due(player.server.getTickCount() + DELAY_TICKS, last.at(), WelcomeNote.decode(last.note())));
        } catch (RuntimeException failure) {
            LOG.error("Reading when {} was last here failed", player.getGameProfile().getName(), failure);
        }
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % NOTE_TICKS == 0) for (var player : server.getPlayerList().getPlayers()) if (!DUE.containsKey(player.getUUID())) note(player);
        if (DUE.isEmpty() || now % 10 != 0) return;
        for (var en : DUE.entrySet()) {
            var due = en.getValue();
            if (due.tick() > now) continue;
            var player = server.getPlayerList().getPlayer(en.getKey());
            if (player == null) { DUE.remove(en.getKey()); continue; }
            boolean busy = GuiPresence.isOpen(player.getUUID()) || BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null || player.containerMenu != player.inventoryMenu;
            if (busy && now - due.tick() < GIVE_UP_TICKS) continue;
            DUE.remove(en.getKey());
            if (!busy) show(player, due.since(), due.note());
        }
    }

    /** Writes down what the next visit is compared with. */
    static void note(ServerPlayer player) {
        try {
            var store = AscensionApi.store().orElse(null);
            if (store == null) return;
            var id = player.getUUID();
            store.seen(id, new WelcomeNote(WelcomeNote.active(AuctionGuard.listingsOf(id)), firsts(RaidBoards.leaders(names(player.server)), id), rank(store, id)).encode());
        } catch (RuntimeException failure) {
            LOG.error("Noting that {} was here failed", player.getGameProfile().getName(), failure);
        }
    }

    private static java.util.function.Function<UUID, String> names(MinecraftServer server) {
        return id -> server.getProfileCache() == null ? "" : server.getProfileCache().get(id).map(com.mojang.authlib.GameProfile::getName).orElse("");
    }

    private static Map<String, String> firsts(Map<String, String[]> leaders, UUID player) {
        var out = new LinkedHashMap<String, String>();
        leaders.forEach((board, row) -> { if (row[0].equals(player.toString())) out.put(board, row[2]); });
        return out;
    }

    /** The player's place on the research board's top ten, 0 when lower. */
    private static int rank(ProgressionStore store, UUID player) {
        var top = store.researchLeaders(10);
        for (int i = 0; i < top.size(); i++) if (top.get(i).player().equals(player)) return i + 1;
        return 0;
    }

    /** Everything worth saying; most important first. */
    static List<Line> lines(ServerPlayer player, long since, WelcomeNote note) {
        var out = new ArrayList<Line>();
        var store = AscensionApi.store().orElse(null);
        if (store == null) return out;
        var id = player.getUUID();
        safely("auctions", () -> {
            var now = AuctionGuard.listingsOf(id);
            var sold = note.became(now, "SOLD");
            if (!sold.isEmpty()) {
                long money = sold.stream().mapToLong(WelcomeNote.Listing::price).sum();
                out.add(line("coin", "#ffcf5a", sold.size() + (sold.size() == 1 ? " auction sold" : " auctions sold"),
                        WelcomeNote.names(sold.stream().map(WelcomeNote.Listing::label).toList()) + (money > 0 ? String.format(", for %,d", money) : "") + "."));
            }
            var gone = note.gone(now);
            if (!gone.isEmpty()) out.add(line("coin", "#ffcf5a", gone.size() + (gone.size() == 1 ? " auction finished" : " auctions finished"),
                    WelcomeNote.names(gone) + (gone.size() == 1 ? " is" : " are") + " no longer listed. Your balance shows what sold."));
            var expired = note.became(now, "EXPIRED");
            if (!expired.isEmpty()) out.add(line("unsold", "#ff9d6b", expired.size() + (expired.size() == 1 ? " auction ended unsold" : " auctions ended unsold"),
                    WelcomeNote.names(expired.stream().map(WelcomeNote.Listing::label).toList()) + ". Collect it at the auction house."));
        });
        safely("study", () -> store.researchStudy(id).filter(s -> s.finished(System.currentTimeMillis())).ifPresent(s ->
                out.add(line("study", "#5fe0b7", "Your study is finished", com.ascensionlib.research.FieldResearchRuntime.display(s.species()) + " is ready to collect at your Research Bench."))));
        safely("rewards", () -> {
            int waiting = store.undeliveredVouchers(id).size() + store.undeliveredAltarPrizes(id).size() + store.undeliveredProfessorRewards(id).size() + store.owedTrophies(id).size();
            if (waiting > 0) out.add(line("gift", "#5fe0b7", waiting + (waiting == 1 ? " reward waiting" : " rewards waiting"), "Make room in your inventory and they arrive by themselves the next time you join."));
        });
        safely("records", () -> {
            var leaders = RaidBoards.leaders(names(player.server));
            for (var lost : note.lost(firsts(leaders, id)).entrySet())
                if (leaders.containsKey(lost.getKey()))          // a board nobody leads or that cannot be read says nothing
                    out.add(line("raid", "#ff6b6b", "Your raid record was beaten", lost.getValue() + ": " + leaders.get(lost.getKey())[1] + " leads now."));
            int now = rank(store, id);
            if (note.researchRank() > 0 && (now == 0 || now > note.researchRank()))
                out.add(line("rank", "#ff6b6b", "You were passed in research", "You were #" + note.researchRank() + (now == 0 ? " and left the top ten." : " and are #" + now + " now.")));
        });
        safely("upgrades", () -> {
            int credits = 0;
            for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) credits += store.profile(pokemon.getUuid()).map(p -> p.pendingCredits()).orElse(0);
            if (credits > 0) out.add(new Line("upgrade", "#af69ff", credits + (credits == 1 ? " upgrade to spend" : " upgrades to spend"), "Your party earned them. Open a Pokemon in the AscensionDex.", "Open the Dex",
                    com.ascensionlib.dex.PartyWeb::open));
        });
        safely("released", () -> {
            long soon = System.currentTimeMillis() - ProgressionStore.RELEASE_KEEP_MILLIS + 86_400_000L;
            long n = store.released(id).stream().filter(r -> r.releasedAt() < soon).count();
            if (n > 0) out.add(new Line("released", "#8fa0bc", n + " released Pokemon leave" + (n == 1 ? "s" : "") + " for good soon", "This is the last day to take " + (n == 1 ? "it" : "them") + " back.", "Open the Smart Box",
                    com.ascensionlib.box.BoxWeb::open));
        });
        List<Map.Entry<String, Source>> others;
        synchronized (WelcomeBack.class) { others = List.copyOf(SOURCES.entrySet()); }
        for (var en : others) safely(en.getKey(), () -> out.addAll(en.getValue().lines(player, since)));
        return out.size() > MAX_LINES ? new ArrayList<>(out.subList(0, MAX_LINES)) : out;
    }

    private static void safely(String what, Runnable part) {
        try { part.run(); } catch (RuntimeException | LinkageError failure) { LOG.error("The Welcome Back lines for {} failed", what, failure); }
    }

    private static Line line(String icon, String color, String title, String text) { return new Line(icon, color, title, text, "", null); }

    public record LineView(int n, String icon, String color, String title, String text, String button) {}

    public record Page(String name, String away, List<LineView> lines) {}

    /** Shows the card; false when there is nothing to say or the player cannot see pages (they get it as chat lines instead). */
    static boolean show(ServerPlayer player, long since, WelcomeNote note) {
        var lines = lines(player, since, note);
        if (lines.isEmpty()) return false;
        String away = WelcomeNote.away(System.currentTimeMillis() - since);
        if (!WebUi.canShow(player)) {
            player.sendSystemMessage(Component.literal("Welcome back! You were away for " + away + ".").withStyle(ChatFormatting.GOLD));
            for (var l : lines) player.sendSystemMessage(Component.literal(" " + l.title() + ": ").withStyle(ChatFormatting.YELLOW).append(Component.literal(l.text()).withStyle(ChatFormatting.WHITE)));
            return true;
        }
        SHOWN.put(player.getUUID(), lines);
        var views = new ArrayList<LineView>();
        for (int i = 0; i < lines.size(); i++) {
            var l = lines.get(i);
            views.add(new LineView(i, l.icon().matches("[a-z]{1,12}") ? l.icon() : "star", l.color().matches("#[0-9a-fA-F]{6}") ? l.color() : "#8fa0bc", clip(l.title(), 60), clip(l.text(), 160), l.press() == null ? "" : clip(l.button(), 24)));
        }
        PAGES.put(player.getUUID(), new Page(player.getGameProfile().getName(), away, views));
        return WebUi.open(player, "welcome.html");
    }

    /** {@code /ascend welcome}: the card for the last day, whenever asked. */
    public static int showNow(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return 0;
        var last = store.lastSeen(player.getUUID()).orElse(null);
        boolean shown = show(player, last == null ? System.currentTimeMillis() - 86_400_000L : last.at(), last == null ? WelcomeNote.EMPTY : WelcomeNote.decode(last.note()));
        if (!shown) player.sendSystemMessage(Component.literal("Nothing is waiting for you.").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static String clip(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }
}
