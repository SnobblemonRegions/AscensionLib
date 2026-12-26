package com.ascensionlib.signature;

import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.signature.SignatureWeb.Note;
import com.ascensionlib.signature.lua.Preview;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.store.ProgressionStore.MoveChange;
import com.cobblemon.mod.common.Cobblemon;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/**
 * The TM library (native page {@code ascensionlib_tms}; docs/SIGNATURE-MOVES.md): every move players share, playing in the arena when picked, with who in the
 * party can learn it and a button that prints its TM on a Blank TM. "Mine" is the player's own moves, shared or not.
 */
public final class TmWeb {
    static final int CARDS = 9;

    static final class View {
        boolean mine, popular, removing, asking;
        String type = "", find = "";
        int page, num, plays;
        boolean sent;
        Note note;
    }

    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>();
    static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private TmWeb() {}

    static void register() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> VIEWS.clear());
        on("ready", (p, v, o) -> v.sent = false);
        on("list", (p, v, o) -> { v.mine = "mine".equals(WebUi.str(o, "k", 5)); v.page = 0; v.num = 0; });
        on("sort", (p, v, o) -> { v.popular = "popular".equals(WebUi.str(o, "k", 8)); v.page = 0; });
        on("type", (p, v, o) -> { String t = WebUi.str(o, "k", 12); v.type = t.equals(v.type) ? "" : t; v.page = 0; });
        on("find", (p, v, o) -> { v.find = WebUi.str(o, "q", 40).toLowerCase(Locale.ROOT).strip(); v.page = 0; });
        on("turn", (p, v, o) -> v.page = Math.max(0, v.page + (WebUi.str(o, "d", 4).equals("less") ? -1 : 1)));
        on("pick", (p, v, o) -> v.num = (int) WebUi.num(o, "n"));
        on("print", (p, v, o) -> {
            var e = seen(p, v);
            if (e == null) return;
            // the first TM of a move settles its name and power
            if (!e.row.locked() && !(v.asking && "1".equals(WebUi.str(o, "confirm", 1)))) { v.asking = true; return; }
            v.asking = false;
            String why = CustomTms.print(p, e);
            v.note = why.isEmpty() ? new Note(true, "You got the TM of " + e.row.name() + "! Use it on your Pokémon.") : new Note(false, why);
        });
        on("share", (p, v, o) -> { var e = own(p, v); if (e != null) { v.note = e.row.locked() ? share(e) : new Note(false, "Make a TM of it first."); } });
        on("drop", (p, v, o) -> {
            var e = own(p, v);
            if (e == null || e.row.locked()) return;
            if (!v.removing || !"1".equals(WebUi.str(o, "confirm", 1))) { v.removing = true; return; }
            v.removing = false;
            v.note = SignatureBook.drop(e) ? new Note(true, e.row.name() + " is gone. You can make a new move.") : new Note(false, "A Pokémon still knows it.");
        });
        on("build", (p, v, o) -> SignatureWeb.open(p));
    }

    private interface Action { void run(ServerPlayer player, View view, JsonObject message); }

    private static void on(String name, Action action) {
        WebUi.PageHandler handler = (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "tms", 20, 10)) return;
            var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View());
            view.note = null;
            if (!name.equals("print")) view.asking = false;
            if (!name.equals("drop")) view.removing = false;
            action.run(player, view, o);
            if (!name.equals("build")) send(player, view);
        };
        HANDLERS.put("ascension_tms_" + name, handler);
        WebUi.listen("ascension_tms_" + name, handler);
    }

    public static boolean open(ServerPlayer player) { return WebUi.open(player, "tms.html", "tms", TmWeb::open); }

    /** Puts a locked move of the player's own in the library, or takes it out; TMs already made keep working. */
    static Note share(SignatureBook.Entry e) {
        if (e.row.disabled()) return new Note(false, "Staff took this move down.");
        boolean on = !e.row.shared();
        SignatureBook.changed(e, on ? MoveChange.SHARE : MoveChange.UNSHARE);
        return new Note(true, on ? e.row.name() + " is in the TM library now!" : e.row.name() + " is out of the library. TMs of it still work.");
    }

    private static boolean visible(ServerPlayer p, SignatureBook.Entry e) { return e.real() && (e.row.authorId().equals(p.getUUID()) || e.row.shared() && !e.row.disabled()); }

    /** The picked move, if the player may still see it. */
    private static SignatureBook.Entry seen(ServerPlayer p, View v) { var e = SignatureBook.numbered(v.num); return e != null && visible(p, e) ? e : null; }

    private static SignatureBook.Entry own(ServerPlayer p, View v) { var e = SignatureBook.numbered(v.num); return e != null && e.real() && e.row.authorId().equals(p.getUUID()) ? e : null; }

    private static String author(ServerPlayer p, UUID id) {
        if (id.equals(p.getUUID())) return "You";
        var cache = p.getServer().getProfileCache();
        return cache == null ? "?" : cache.get(id).map(g -> g.getName()).orElse("?");
    }

    // ---- what the page shows ------------------------------------------------------------------------------------------------------------------------

    record Card(int n, String name, String type, String by, int power, int learned, boolean on, boolean off) {}
    record Part(String icon, String word, String name, boolean bad) {}
    record Mon(String sprite, String name, boolean can, boolean knows, String line) {}
    /** For the arena, which reads the same words as on the builder. */
    record Kind(String icon, boolean on) {}
    record Picked(int n, String by, boolean mine, boolean shared, boolean locked, boolean loose, boolean disabled, int power, int accuracy, int pp, boolean attack, boolean sure, List<Part> parts, List<Mon> party) {}
    record Page(boolean mine, boolean popular, String type, String find, List<Card> cards, int found, int page, int pages, boolean up, boolean down, Picked picked, String name, String sprite, List<Kind> types, int blanks, boolean asking,
                boolean removing, Note note) {}

    static Page page(ServerPlayer p, View v) {
        var order = v.popular ? Comparator.<SignatureBook.Entry>comparingInt(e -> -e.row.learned()).thenComparing(e -> -e.row.num()) : Comparator.<SignatureBook.Entry>comparingInt(e -> -e.row.num());
        var all = SignatureBook.all().stream().filter(SignatureBook.Entry::real).filter(e -> v.mine ? e.row.authorId().equals(p.getUUID()) : e.row.shared() && !e.row.disabled()).filter(e -> v.type.isEmpty() || e.spec.type().equals(v.type))
                .filter(e -> v.find.isEmpty() || e.row.name().toLowerCase(Locale.ROOT).contains(v.find) || author(p, e.row.authorId()).toLowerCase(Locale.ROOT).contains(v.find)).sorted(order).toList();
        int pages = Math.max(1, (all.size() + CARDS - 1) / CARDS);
        v.page = Math.clamp(v.page, 0, pages - 1);
        var shown = all.subList(v.page * CARDS, Math.min(all.size(), (v.page + 1) * CARDS));
        if (all.stream().noneMatch(e -> e.row.num() == v.num)) v.num = shown.isEmpty() ? 0 : shown.getFirst().row.num();
        var cards = shown.stream().map(e -> new Card(e.row.num(), e.row.name(), e.spec.type(), author(p, e.row.authorId()), e.spec.power(), e.row.learned(), e.row.num() == v.num, e.row.disabled())).toList();
        var e = seen(p, v);
        if (e == null) return new Page(v.mine, v.popular, v.type, v.find, cards, all.size(), v.page + 1, pages, false, false, null, "", "", List.of(), CustomTms.blanks(p), false, false, v.note);
        var s = e.spec;
        var parts = new ArrayList<Part>();
        parts.add(new Part("x_" + SignatureWeb.kindIcon(s.kind()), SignatureWeb.word(s.kind()), "", false));
        if (s.priority() > 0) parts.add(new Part("x_first", "First!", "Always moves first.", false));
        for (var x : s.extras()) parts.add(new Part("x_" + SignatureWeb.icon(x), SignatureWeb.word(x), x.label, false));
        for (var x : s.flaws()) parts.add(new Part("x_" + SignatureWeb.icon(x), SignatureWeb.word(x), x.label, true));
        var party = new ArrayList<Mon>();
        String star = "";
        for (var mon : Cobblemon.INSTANCE.getStorage().getParty(p)) if (mon != null) {
            String why = CustomTms.refusal(mon, e), sprite = BoxWeb.sprite(mon);
            boolean fits = why.isEmpty() || why.equals("Knows it");
            party.add(new Mon(sprite, mon.getDisplayName(false).getString(), why.isEmpty(), why.equals("Knows it"), why.isEmpty() ? "Can learn it" : why));
            if (star.isEmpty() || fits && party.stream().limit(party.size() - 1L).noneMatch(m -> m.can() || m.knows())) star = sprite;
        }
        boolean mine = e.row.authorId().equals(p.getUUID());
        var picked = new Picked(e.row.num(), author(p, e.row.authorId()), mine, e.row.shared(), e.row.locked(), e.row.pokemonId() == null, e.row.disabled(), s.power(), s.accuracy(), s.pp(), s.kind() != SignatureMoves.Kind.STATUS,
                SignatureMoves.targetsSelf(s), parts, party);
        return new Page(v.mine, v.popular, v.type, v.find, cards, all.size(), v.page + 1, pages, v.page > 0, v.page + 1 < pages, picked, e.row.name(), star, List.of(new Kind(s.type(), true)), CustomTms.blanks(p), v.asking, v.removing, v.note);
    }

    static View view(ServerPlayer p) { return VIEWS.get(p.getUUID()); }

    private static void send(ServerPlayer player, View v) {
        int before = v.plays;
        WebUi.emit(player, "tmsView", page(player, v));
        if (v.sent && before == v.num) return;
        v.sent = true;
        v.plays = v.num;
        var e = SignatureBook.numbered(v.num);
        if (e == null) return;
        var server = player.getServer();
        e.timeline(false).thenAccept(r -> server.execute(() -> {
            var now = server.getPlayerList().getPlayer(player.getUUID());
            if (now != null && r.ok() && v.num == e.row.num()) WebUi.emit(now, "signaturePlay", Preview.of(r.timeline(), 2 * e.row.num() + 1, SignatureMoves.targetsSelf(e.spec)));
        }));
    }
}
