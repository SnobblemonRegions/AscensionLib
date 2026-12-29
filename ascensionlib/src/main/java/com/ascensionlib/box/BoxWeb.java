package com.ascensionlib.box;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.ProfileService;
import com.ascensionlib.auction.AuctionGuard;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.feature.Features;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.BoxRules;
import com.cobbleascend.domain.v1.BoxRules.Mon;
import com.cobbleascend.domain.v1.ProfileV1;
import com.cobbleascend.domain.v1.Resonance;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.storage.ReleasePokemonEvent;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Smart Box page ({@code box.html}, the native page {@code ascensionlib_box}; docs/SMART-BOX.md): every Pokemon in the party and the PC as one searchable,
 * sortable list; what is worth keeping and why; locks; and a bulk clear that offers only untouched spares, shows them all, and releases them only after a second
 * press. Released Pokemon can be taken back for a week.
 *
 * <p>The page holds no state: the search, the tab, the picks and the armed list are here, and everything is looked up again from the live storage
 * before anything is released. A release is written down first and removed second (see {@link ProgressionStore#recordReleased}).
 */
public final class BoxWeb {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Box");
    static final int PER_PAGE = 30;
    /** Pokemon read per tick while a collection loads: a profile is a database read and a JSON parse. */
    static final int LOAD_PER_TICK = 120;
    static final int BOX_SLOTS = 30;
    /** The most one press may release. */
    static final int MAX_RELEASE = 300;

    enum Tab { ALL, KEEP, SPARE, RELEASED }

    /** One player's open page. */
    static final class View {
        String query = "";
        /** The filters pressed in the list (ids of {@link BoxRules#FILTERS}); they and the search must both match. */
        List<String> filters = List.of();
        BoxRules.Sort sort = BoxRules.Sort.BOX;
        Tab tab = Tab.ALL;
        int page;
        UUID chosen;
        /** Spares the player took off the list. */
        final Set<UUID> spared = new HashSet<>();
        /** What the last press of Release named; the second press releases exactly these, checked again. Null when not armed. */
        List<UUID> armed;
        final Map<UUID, Mon> mons = new LinkedHashMap<>();
        /** The modifiers of the Pokemon shown so far, as {@link BoxWeb#mods} gives them. */
        final Map<UUID, List<String>> mods = new java.util.HashMap<>();
        final ArrayDeque<Seat> loading = new ArrayDeque<>();
        int total;
        Map<UUID, List<String>> keep = Map.of();
    }

    record Seat(UUID id, boolean party, int order) {}

    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();
    private static boolean releasing;

    private BoxWeb() {}

    static boolean releasing() { return releasing; }

    public static void register() {
        BoxLocks.register();
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VIEWS.remove(handler.getPlayer().getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(BoxWeb::tick);
        on("ascension_box_ready", (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "box.load", 4, 1)) return;
            begin(player);
            if (!step(player, LOAD_PER_TICK)) send(player, null);
        });
        on("ascension_box_find", (player, o) -> change(player, v -> { v.query = WebUi.str(o, "q", BoxRules.MAX_QUERY); v.page = 0; }));
        on("ascension_box_filter", (player, o) -> change(player, v -> {
            String id = WebUi.str(o, "k", 12);
            v.filters = id.equals("none") ? List.of() : BoxRules.toggle(v.filters, id);
            v.page = 0;
        }));
        on("ascension_box_sort", (player, o) -> change(player, v -> { v.sort = BoxRules.sort(WebUi.str(o, "k", 12)); v.page = 0; }));
        on("ascension_box_tab", (player, o) -> change(player, v -> { v.tab = tab(WebUi.str(o, "k", 12)); v.page = 0; v.chosen = null; }));
        on("ascension_box_page", (player, o) -> change(player, v -> v.page = (int) Math.max(0, Math.min(1000, WebUi.num(o, "n")))));
        on("ascension_box_pick", (player, o) -> change(player, v -> v.chosen = uuid(WebUi.id(o, "id"))));
        on("ascension_box_spare", (player, o) -> change(player, v -> {
            var id = uuid(WebUi.id(o, "id"));
            if (id != null && !v.spared.remove(id)) v.spared.add(id);
        }));
        on("ascension_box_disarm", (player, o) -> change(player, v -> { }));
        on("ascension_box_lock", (player, o) -> act(player, v -> lock(player, v, uuid(WebUi.id(o, "id")))));
        on("ascension_box_release", (player, o) -> act(player, v -> release(player, v, uuid(WebUi.id(o, "id")), "1".equals(WebUi.str(o, "confirm", 1)))));
        on("ascension_box_restore", (player, o) -> act(player, v -> restore(player, v, uuid(WebUi.id(o, "id")))));
    }

    private static void on(String channel, WebUi.PageHandler handler) {
        HANDLERS.put(channel, handler);
        WebUi.listen(channel, handler);
    }

    public static boolean open(ServerPlayer player) { return WebUi.open(player, "box.html", "box", BoxWeb::open); }

    public record Note(boolean ok, String text) {}

    /** A change of what is shown. Anything but the second press of Release disarms it. */
    private static void change(ServerPlayer player, java.util.function.Consumer<View> change) {
        var view = VIEWS.get(player.getUUID());
        if (view == null || !RateLimit.allow(player.getUUID(), "box.view", 12, 8)) return;
        view.armed = null;
        change.accept(view);
        if (view.loading.isEmpty()) send(player, null);
    }

    private static void act(ServerPlayer player, java.util.function.Function<View, Note> action) {
        var view = VIEWS.get(player.getUUID());
        if (view == null || !view.loading.isEmpty() || !RateLimit.allow(player.getUUID(), "box.act", 5, 3)) return;
        Note note;
        try {
            note = action.apply(view);
        } catch (RuntimeException failure) {
            LOG.error("A Smart Box action for {} failed", player.getGameProfile().getName(), failure);
            view.armed = null;
            note = new Note(false, "Something went wrong. Check your boxes before trying again.");
        }
        send(player, note);
    }

    static UUID uuid(String text) {
        try {
            return text.length() == 36 ? UUID.fromString(text) : null;
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    static Tab tab(String id) {
        try {
            return Tab.valueOf(id.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return Tab.ALL;
        }
    }

    // ---- reading the collection ---------------------------------------------------------------------------------------------------------------

    /** Starts reading the player's party and PC; a search, sort and tab already chosen stay as they are. */
    static void begin(ServerPlayer player) {
        var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View());
        view.armed = null;
        view.mons.clear();
        view.mods.clear();
        view.loading.clear();
        var storage = Cobblemon.INSTANCE.getStorage();
        int i = 0;
        for (var p : storage.getParty(player)) if (p != null) view.loading.add(new Seat(p.getUuid(), true, i++));
        var boxes = storage.getPC(player).getBoxes();
        for (int b = 0; b < boxes.size(); b++)
            for (int s = 0; s < BOX_SLOTS; s++) {
                var p = boxes.get(b).get(s);
                if (p != null) view.loading.add(new Seat(p.getUuid(), false, 100 + b * BOX_SLOTS + s));
            }
        view.total = view.loading.size();
    }

    private static void tick(MinecraftServer server) {
        if (VIEWS.isEmpty()) return;
        for (var en : VIEWS.entrySet()) {
            if (en.getValue().loading.isEmpty()) continue;
            var player = server.getPlayerList().getPlayer(en.getKey());
            if (player == null) continue;
            try {
                step(player, LOAD_PER_TICK);
            } catch (RuntimeException failure) {
                LOG.error("Reading the boxes of {} failed", player.getGameProfile().getName(), failure);
                en.getValue().loading.clear();
            }
        }
    }

    /** Reads the next few; true once the collection is complete (and the page has been sent). */
    static boolean step(ServerPlayer player, int most) {
        var view = VIEWS.get(player.getUUID());
        var store = AscensionApi.store().orElse(null);
        if (view == null) return true;
        var batch = new ArrayList<Seat>();
        while (batch.size() < most && !view.loading.isEmpty()) batch.add(view.loading.poll());
        Map<UUID, Long> dates = store == null ? Map.of() : store.recordedAt(batch.stream().map(Seat::id).toList());
        for (var seat : batch) {
            var live = find(player, seat.id());
            if (live != null) view.mons.put(seat.id(), facts(player, live, seat.party(), seat.order(), dates.getOrDefault(seat.id(), 0L)));
        }
        if (!view.loading.isEmpty()) return false;
        view.keep = BoxRules.worthKeeping(List.copyOf(view.mons.values()));
        send(player, null);
        return true;
    }

    private static Pokemon find(ServerPlayer player, UUID id) {
        var storage = Cobblemon.INSTANCE.getStorage();
        var p = storage.getParty(player).get(id);
        return p != null ? p : storage.getPC(player).get(id);
    }

    static Mon facts(ServerPlayer player, Pokemon p, boolean party, int order, long caughtAt) {
        var service = AscensionApi.service().orElse(null);
        var store = AscensionApi.store().orElse(null);
        ProfileV1 profile = store == null ? null : store.profile(p.getUuid()).orElse(null);
        var types = new ArrayList<String>();
        for (var t : p.getTypes()) types.add(t.getName().toLowerCase(Locale.ROOT));
        int perfect = 0, sum = 0;
        for (var stat : new Stats[]{Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED}) {
            Integer iv = p.getIvs().get(stat);
            int v = iv == null ? 0 : iv;
            sum += v;
            if (v >= 31) perfect++;
        }
        var words = new ArrayList<String>();
        words.add(low(p.getAbility().getName()));
        words.add(low(p.getNature().getName().getPath()));
        words.add(low(p.getCaughtBall().getName().getPath().replace('_', ' ')));
        for (var move : p.getMoveSet().getMoves()) words.add(low(move.getName()));
        if (profile != null && service != null) {
            for (var slot : profile.ordinarySlots()) words.add(low(service.rules().affix(slot.affixId()).base().name()));
            if (profile.unique() != null) service.rules().unique(profile.unique().uniqueId()).ifPresent(u -> words.add(low(u.name())));
        }
        String invested = "";
        if (profile != null && profile.spentUpgradeCredits() > 0) invested = "You upgraded it";
        else if (profile != null && profile.rarity().ordinal() > profile.initialRarity().ordinal()) invested = "You promoted it";
        boolean fused = store != null && store.fusion(p.getUuid()).isPresent() || com.ascensionlib.compat.FusionNbt.isFusion(p);
        return new Mon(p.getUuid(), p.getDisplayName(false).getString(), p.getSpecies().getTranslatedName().getString(), types, p.getLevel(), p.getShiny(),
                p.isLegendary() || p.isMythical() || p.isUltraBeast(), profile == null ? null : profile.rarity(),
                profile == null ? Map.of() : Resonance.pieces(profile.ordinarySlots()), words, perfect, Math.round(sum * 100f / 186), p.getAbility().getPriority() == Priority.LOW,
                profile != null && profile.unique() != null, fused, p.getNickname() != null, !p.heldItem().isEmpty() || !p.getCosmeticItem().isEmpty(), party,
                BoxLocks.locked(player.getUUID(), p.getUuid()), reserved(p), invested, order, caughtAt);
    }

    /** Why this Pokemon cannot be let go whatever the player wants, or "". */
    static String reserved(Pokemon p) {
        if (p.isBattleClone()) return "it is in a battle";
        if (CraftLocks.locked(p)) return "it is on loan";
        if (!p.getTradeable()) return "it cannot be given away";
        if (Features.busy(p).isPresent()) return "it is in a Research Bench study";
        return "";
    }

    private static String low(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }

    /** Reads one Pokemon again after it changed. */
    private static void refresh(ServerPlayer player, View view, UUID id) {
        var old = view.mons.get(id);
        var live = find(player, id);
        view.mods.remove(id);
        if (live == null) view.mons.remove(id);
        else if (old != null) view.mons.put(id, facts(player, live, old.party(), old.order(), old.caughtAt()));
        view.keep = BoxRules.worthKeeping(List.copyOf(view.mons.values()));
    }

    // ---- actions ------------------------------------------------------------------------------------------------------------------------------

    private static Note lock(ServerPlayer player, View view, UUID id) {
        view.armed = null;
        var live = id == null ? null : find(player, id);
        if (live == null) return new Note(false, "That Pokémon is no longer yours.");
        if (AscensionApi.store().isEmpty()) return new Note(false, "Ascension progression is not running.");
        boolean on = !BoxLocks.locked(player.getUUID(), id);
        BoxLocks.set(player.getUUID(), id, on);
        refresh(player, view, id);
        String name = live.getDisplayName(false).getString();
        return new Note(true, on ? name + " is locked. It cannot be released, traded, handed in or fused away." : name + " is unlocked.");
    }

    /** The spares on the list now: what the search shows, without those the player took off. */
    static List<Mon> spares(View view) {
        return shown(view, Tab.SPARE).stream().filter(m -> !view.spared.contains(m.id())).toList();
    }

    /**
     * Releases one Pokemon ({@code one}) or the ticked spares (null). The first press names them; the second, unchanged, does it. Everything is read again
     * from the live storage in between, so what was locked, moved or trained meanwhile stays.
     */
    private static Note release(ServerPlayer player, View view, UUID one, boolean confirm) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Note(false, "Ascension progression is not running.");
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return new Note(false, "Not during a battle.");
        if (!confirm) {
            var ids = one != null ? List.of(one) : spares(view).stream().limit(MAX_RELEASE).map(Mon::id).toList();
            if (ids.isEmpty()) return new Note(false, "There is nothing to release.");
            if (one != null) {
                var m = view.mons.get(one);
                if (m == null) return new Note(false, "That Pokémon is no longer yours.");
                String why = BoxRules.refuseRelease(m);
                if (!why.isEmpty()) return new Note(false, m.name() + " cannot be released: " + why + ".");
            }
            view.armed = ids;
            return null;
        }
        var armed = view.armed;
        view.armed = null;
        if (armed == null || (one == null) != (armed.size() > 1 || view.tab == Tab.SPARE) || (one != null && !armed.equals(List.of(one))))
            return new Note(false, "Your boxes changed. Look again before releasing.");
        for (var id : armed) refresh(player, view, id);
        var pc = Cobblemon.INSTANCE.getStorage().getPC(player);
        var going = new ArrayList<Pokemon>();
        int kept = 0;
        for (var id : armed) {
            var m = view.mons.get(id);
            var live = pc.get(id);
            String why = m == null || live == null ? "gone" : one != null ? BoxRules.refuseRelease(m) : BoxRules.notSpare(m, view.keep);
            if (!why.isEmpty()) { kept++; continue; }
            // other mods may refuse a release through Cobblemon's own event, as they would at the PC
            var pre = new ReleasePokemonEvent.Pre(player, live, pc);
            CobblemonEvents.POKEMON_RELEASED_EVENT_PRE.emit(pre);
            if (pre.isCanceled()) { kept++; continue; }
            going.add(live);
        }
        if (going.isEmpty()) return new Note(false, "Nothing was released.");
        store.recordReleased(going.stream().map(p -> record(player, p)).toList());
        int gone = 0;
        releasing = true;
        try {
            for (var p : going) {
                if (!pc.remove(p)) {           // written down but not removed: it stays, so the record must go
                    store.forgetReleased(p.getUuid());
                    kept++;
                    continue;
                }
                gone++;
                view.mons.remove(p.getUuid());
                CobblemonEvents.POKEMON_RELEASED_EVENT_POST.emit(new ReleasePokemonEvent.Post(player, p, pc));
            }
        } finally {
            releasing = false;
        }
        view.keep = BoxRules.worthKeeping(List.copyOf(view.mons.values()));
        view.chosen = null;
        AuctionGuard.flush(player.server);
        LOG.info("{} released {} Pokemon through the Smart Box ({} stayed)", player.getGameProfile().getName(), gone, kept);
        return new Note(gone > 0, (one != null && gone == 1 ? going.get(0).getDisplayName(false).getString() + " was released." : "Released " + gone + ".")
                + (kept > 0 ? " " + kept + " stayed." : "") + " You can take " + (gone == 1 ? "it" : "them") + " back for 7 days.");
    }

    static ProgressionStore.Released record(ServerPlayer player, Pokemon p) {
        try {
            var bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(p.saveToNBT(player.registryAccess(), new CompoundTag()), bytes);
            return new ProgressionStore.Released(p.getUuid(), player.getUUID(), p.getDisplayName(false).getString() + ", level " + p.getLevel(), sprite(p), bytes.toByteArray(), 0);
        } catch (IOException impossible) {
            throw new IllegalStateException("could not write down " + p.getUuid(), impossible);
        }
    }

    private static Note restore(ServerPlayer player, View view, UUID id) {
        var store = AscensionApi.store().orElse(null);
        var record = store == null || id == null ? null : store.releasedPokemon(player.getUUID(), id).orElse(null);
        if (record == null) return new Note(false, "That Pokémon can no longer be taken back.");
        if (find(player, id) != null) {
            store.forgetReleased(id);
            return new Note(false, "That Pokémon is already with you.");
        }
        var pc = Cobblemon.INSTANCE.getStorage().getPC(player);
        if (pc.getFirstAvailablePosition() == null) return new Note(false, "Your PC is full. Make room first.");
        Pokemon pokemon;
        try {
            pokemon = new Pokemon().loadFromNBT(player.registryAccess(), NbtIo.readCompressed(new ByteArrayInputStream(record.body()), NbtAccounter.unlimitedHeap()));
        } catch (IOException | RuntimeException unreadable) {
            LOG.error("Released Pokemon {} of {} could not be read back; its record is kept", id, player.getGameProfile().getName(), unreadable);
            return new Note(false, "It could not be brought back. Please tell staff.");
        }
        if (!pokemon.getUuid().equals(id) || !pc.add(pokemon)) return new Note(false, "It could not be brought back. Please tell staff.");
        AuctionGuard.flush(player.server);
        store.forgetReleased(id);
        var at = pokemon.getStoreCoordinates().get();
        int order = at != null && at.getPosition() instanceof com.cobblemon.mod.common.api.storage.pc.PCPosition seat ? 100 + seat.getBox() * BOX_SLOTS + seat.getSlot() : 99_999;
        view.mons.put(id, facts(player, pokemon, false, order, store.recordedAt(List.of(id)).getOrDefault(id, 0L)));
        view.keep = BoxRules.worthKeeping(List.copyOf(view.mons.values()));
        LOG.info("{} took back released Pokemon {}", player.getGameProfile().getName(), id);
        return new Note(true, pokemon.getDisplayName(false).getString() + " is back in your PC.");
    }

    // ---- the page -----------------------------------------------------------------------------------------------------------------------------

    /** One Pokemon on the page. {@code ped} is its rarity's id, or none; {@code tag} is the short reason under it, {@code on} whether it is ticked (spares) or chosen.
     *  {@code line} is its rarity and level in words, {@code mods} its modifiers for the hover card. */
    public record Tile(String id, String sprite, String name, int level, boolean shiny, String color, String ped, boolean locked, boolean on, String tag, String theme, String line, List<String> mods) {}

    public record TraitView(String name, String text, String theme) {}

    /** The chosen Pokemon in full. {@code ped} is the pedestal it stands on: its rarity's id, or none. */
    public record Detail(String id, String sprite, String ped, String name, String species, String line, String rarity, String color, String where, String caught, String ivs, boolean locked,
                         List<TraitView> traits, List<String> why, String noRelease, boolean canRelease, boolean armed) {}

    public record Page(boolean loading, int read, int total, String tab, String sort, String query, List<String> terms, int matches, int page, int pageNo, int prev, int next, int pages, List<Tile> tiles,
                       String empty, Detail chosen, boolean noChosen, int spares, int ticked, String goLabel, boolean canGo, boolean armed, String armedText, int released, int keepers,
                       Map<String, Boolean> f, boolean filtered, String sortName, Note note) {}

    /** What a tab lists, searched and sorted. */
    static List<Mon> shown(View view, Tab tab) {
        var q = BoxRules.parse(view.query);
        var filter = BoxRules.filter(view.filters);
        var out = new ArrayList<Mon>();
        for (var m : view.mons.values()) {
            boolean keep = view.keep.containsKey(m.id()), spare = BoxRules.notSpare(m, view.keep).isEmpty();
            if (tab == Tab.KEEP && !keep || tab == Tab.SPARE && !spare || !q.test().test(m) || !filter.test(m)) continue;
            if (q.marks().contains("keep") && !keep || q.marks().contains("-keep") && keep || q.marks().contains("spare") && !spare || q.marks().contains("-spare") && spare) continue;
            out.add(m);
        }
        out.sort(BoxRules.order(view.sort));
        return out;
    }

    static void send(ServerPlayer player, Note note) {
        var view = VIEWS.get(player.getUUID());
        if (view != null) WebUi.emit(player, "boxView", page(player, view, note));
    }

    static Page page(ServerPlayer player, View view, Note note) {
        var store = AscensionApi.store().orElse(null);
        var released = store == null ? List.<ProgressionStore.Released>of() : store.released(player.getUUID());
        boolean loading = !view.loading.isEmpty();
        var tiles = new ArrayList<Tile>();
        int matches;
        if (view.tab == Tab.RELEASED) {
            matches = released.size();
            view.page = Math.max(0, Math.min(view.page, (matches - 1) / PER_PAGE));
            for (var r : released.subList(Math.min(matches, view.page * PER_PAGE), Math.min(matches, (view.page + 1) * PER_PAGE)))
                tiles.add(new Tile(r.pokemonId().toString(), r.sprite(), clip(r.label().replaceFirst(", level \\d+$", ""), 18), 0, r.sprite().endsWith(":1"), "#8FA0BC", "none", false,
                        r.pokemonId().equals(view.chosen), left(r.releasedAt()), "", "Released", List.of()));
        } else {
            var list = loading ? List.<Mon>of() : shown(view, view.tab);
            matches = list.size();
            view.page = Math.max(0, Math.min(view.page, (matches - 1) / PER_PAGE));
            for (var m : list.subList(Math.min(matches, view.page * PER_PAGE), Math.min(matches, (view.page + 1) * PER_PAGE))) {
                var why = view.keep.get(m.id());
                boolean on = view.tab == Tab.SPARE ? !view.spared.contains(m.id()) : m.id().equals(view.chosen);
                tiles.add(new Tile(m.id().toString(), sprite(player, m), clip(m.name(), 18), m.level(), m.shiny(), color(m.rarity()), ped(m.rarity()), m.locked(), on,
                        view.tab == Tab.SPARE ? "Box " + ((m.order() - 100) / BOX_SLOTS + 1) : why == null ? "" : why.get(0), theme(m),
                        (m.rarity() == null ? "No rarity" : m.rarity().displayName()) + ", level " + m.level(), view.mods.computeIfAbsent(m.id(), BoxWeb::mods)));
            }
        }
        int spareCount = loading ? 0 : (int) view.mons.values().stream().filter(m -> BoxRules.notSpare(m, view.keep).isEmpty()).count(), ticked = loading ? 0 : Math.min(MAX_RELEASE, spares(view).size());
        boolean bulkArmed = view.armed != null && view.tab == Tab.SPARE;
        int n = view.armed == null ? 0 : view.armed.size();
        String empty = !tiles.isEmpty() ? "" : loading ? "Reading your boxes..." : switch (view.tab) {
            case RELEASED -> "Nothing released in the last 7 days.";
            case SPARE -> view.query.isBlank() && view.filters.isEmpty() ? "No spares. Everything you have is worth something." : "No spares match.";
            default -> view.mons.isEmpty() ? "You have no Pokémon yet." : "No Pokémon match.";
        };
        var detail = detail(player, view, released);
        var on = new LinkedHashMap<String, Boolean>();
        for (var id : view.filters) on.put(id, true);
        return new Page(loading, view.mons.size(), loading ? view.total : view.mons.size(), view.tab.name().toLowerCase(Locale.ROOT), view.sort.name().toLowerCase(Locale.ROOT), view.query,
                BoxRules.parse(view.query).terms(), matches, view.page, view.page + 1, Math.max(0, view.page - 1), view.page + 1, Math.max(1, (matches + PER_PAGE - 1) / PER_PAGE), tiles, empty, detail, detail == null, spareCount, ticked,
                "Release " + ticked + "...", ticked > 0 && !bulkArmed, bulkArmed,
                bulkArmed ? "Release these " + n + " Pokémon? You can take them back for 7 days." : "", released.size(), loading ? 0 : view.keep.size(), on, !on.isEmpty(), sortName(view.sort), note);
    }

    private static Detail detail(ServerPlayer player, View view, List<ProgressionStore.Released> released) {
        if (view.chosen == null || view.tab == Tab.SPARE) return null;
        if (view.tab == Tab.RELEASED) {
            for (var r : released) if (r.pokemonId().equals(view.chosen))
                return new Detail(r.pokemonId().toString(), r.sprite(), "none", r.label(), "", "Released", "", "#8FA0BC", left(r.releasedAt()), "", "", false, List.of(), List.of(), "", false, false);
            return null;
        }
        var m = view.mons.get(view.chosen);
        var live = m == null ? null : find(player, m.id());
        if (live == null) return null;
        var traits = new ArrayList<TraitView>();
        ProfileService service = AscensionApi.service().orElse(null);
        if (service != null) AscensionApi.store().flatMap(s -> s.profile(m.id())).ifPresent(profile -> {
            for (var slot : profile.ordinarySlots()) {
                var row = com.ascensionlib.scout.CaptureRevealNet.slotOf(service, slot);
                traits.add(new TraitView(row.name() + " " + roman(slot.rank()), clip(row.condition(), 150), row.theme() == null ? "" : row.theme()));
            }
        });
        String why = BoxRules.refuseRelease(m);
        String where = m.party() ? "In your party" : "Box " + ((m.order() - 100) / BOX_SLOTS + 1) + ", slot " + ((m.order() - 100) % BOX_SLOTS + 1);
        return new Detail(m.id().toString(), sprite(live), ped(m.rarity()), m.name(), m.species(), "Level " + m.level() + " · " + capitals(String.join(" / ", m.types())),
                m.rarity() == null ? "No rarity" : m.rarity().displayName(), color(m.rarity()), where, m.caughtAt() == 0 ? "" : "Yours since " + java.time.LocalDate.ofInstant(java.time.Instant.ofEpochMilli(m.caughtAt()), java.time.ZoneOffset.UTC),
                m.ivPercent() + "% IVs, " + m.perfectIvs() + " perfect", m.locked(), traits, view.keep.getOrDefault(m.id(), List.of()),
                why.isEmpty() ? "" : "Cannot be released: " + why + ".", why.isEmpty(), view.armed != null && view.armed.equals(List.of(m.id())));
    }

    /** Its modifiers as "mod_id|Name II", and "|Fire" for a modifier of one type: the page's glossary has what each one does, so thirty trays stay a small message. */
    private static List<String> mods(UUID id) {
        var service = AscensionApi.service().orElse(null);
        if (service == null) return List.of();
        return AscensionApi.store().flatMap(s -> s.profile(id)).map(profile -> profile.ordinarySlots().stream()
                .map(slot -> "mod_" + slot.affixId() + "|" + com.ascensionlib.scout.CaptureRevealNet.slotOf(service, slot).name() + " " + roman(slot.rank())
                        + (slot.type() == null ? "" : "|" + capitals(slot.type()))).toList()).orElse(List.of());
    }

    static String roman(int rank) { return switch (rank) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; default -> "V"; }; }

    /** The rarity's id as the pictures are named, or none. */
    private static String ped(Rarity rarity) { return rarity == null ? "none" : rarity.name().toLowerCase(Locale.ROOT); }

    static String sortName(BoxRules.Sort sort) {
        return switch (sort) {
            case BOX -> "By box";
            case RARITY -> "Rarest first";
            case THEME -> "By theme";
            case LEVEL -> "Highest level";
            case NEWEST -> "Newest first";
            case NAME -> "A to Z";
            case IVS -> "Best IVs";
        };
    }

    /** The rarity colours of the Snobblemon pages (AscViews.RARITY there). */
    public static String color(Rarity rarity) {
        if (rarity == null) return "#8FA0BC";
        return switch (rarity) {
            case COMMON -> "#C1C5CF";
            case UNCOMMON -> "#1BD7E8";
            case RARE -> "#38CCEF";
            case EPIC -> "#AF69FF";
            case LEGENDARY -> "#FFD437";
            case MYTHICAL -> "#C4B0FF";
        };
    }

    private static String theme(Mon m) {
        for (var t : Resonance.Theme.values()) if (m.themes().getOrDefault(t, 0) >= BoxRules.THEME_PIECES) return t.display();
        return "";
    }

    private static String left(long releasedAt) {
        long hours = Math.max(1, (releasedAt + ProgressionStore.RELEASE_KEEP_MILLIS - System.currentTimeMillis()) / 3_600_000L);
        return hours >= 24 ? hours / 24 + "d left" : hours + "h left";
    }

    private static String clip(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }

    private static String capitals(String s) {
        var out = new StringBuilder();
        boolean up = true;
        for (char c : s.toCharArray()) { out.append(up ? Character.toUpperCase(c) : c); up = !Character.isLetter(c); }
        return out.toString();
    }

    private static String sprite(ServerPlayer player, Mon m) {
        var live = find(player, m.id());
        return live == null ? "" : sprite(live);
    }

    /** The picture key the Snobblemon pages use (RaidViews.spriteKey there). */
    public static String sprite(Pokemon p) {
        String key = p.getSpecies().getResourceIdentifier().getPath().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "");
        return key.isEmpty() || key.length() > 40 ? "" : "s:" + key + ":" + (p.getShiny() ? "1" : "0");
    }
}
