package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.signature.lua.Catalog;
import com.ascensionlib.signature.lua.Knob;
import com.ascensionlib.signature.lua.Preview;
import com.ascensionlib.signature.lua.Script;
import com.ascensionlib.signature.lua.Sprites;
import com.ascensionlib.signature.lua.Templates;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.domain.v1.SignatureMoves.Extra;
import com.cobbleascend.domain.v1.SignatureMoves.Flaw;
import com.cobbleascend.domain.v1.SignatureMoves.Kind;
import com.cobbleascend.domain.v1.SignatureMoves.Spec;
import com.cobbleascend.domain.v1.SignatureNames;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.phys.Vec3;

/**
 * The Signature Move page (native page {@code ascensionlib_signature}; docs/SIGNATURE-MOVES.md): four steps of pictures and sliders (who, look, power, name)
 * with the animation always playing above them, and the Lua code itself behind a button for those who want it. The draft lives here until it is saved, also while the page is closed and after the player
 * leaves; a server restart drops what was not saved.
 */
public final class SignatureWeb {
    static final int LINES = 17, MAX_LINE = 200, MAX_LINES = 400, BROWSE = 24, UNDO = 20;
    private static final int PAGE_CHARS = 1000, MAX_PAGES = 50;

    enum Tab { WHO, LOOK, POWER, NAME, CODE }

    static final class View {
        UUID pokemon;
        Tab tab = Tab.WHO;
        String name = "", find = "", script = "", browse = "", look = "";
        List<String> names = List.of();
        Spec spec;
        int slot = 3, line, top, page, knob = -1, checks;
        /** The check and aim the page last got its preview for. */
        int played = -1;
        final ArrayDeque<String> undo = new ArrayDeque<>();
        boolean dirty, removing;
        /** The step that settles the move for good and waits for a yes: "press", "share" or "". */
        String asking = "";
        /** The builder as The Arena opens it: the move is for this one Pokemon, there only, and costs nothing. */
        final boolean arena;
        /** The move on the Pokemon when it is the player's own, or 0; and whether only its look can still change. */
        int num;
        /** The move this Pokemon has for The Arena, or 0: the draft starts from it, and saving turns it into the real one. */
        int before;
        boolean locked;
        /** The last check of the script as it is now, or null while it runs. */
        Script.Result hit, miss;
        Note note;

        View(boolean arena) { this.arena = arena; }
    }

    record Note(boolean ok, String text) {}

    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>(), ARENA = new ConcurrentHashMap<>();
    /** Who has the page open for The Arena. */
    private static final Set<UUID> IN_ARENA = ConcurrentHashMap.newKeySet();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();
    private static final Random RANDOM = new Random();

    private SignatureWeb() {}

    public static void register() {
        SignatureBook.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> { VIEWS.clear(); ARENA.clear(); IN_ARENA.clear(); });
        on("ready", (p, v, o) -> { v.played = -1; if (v.pokemon == null || mine(p, v) == null) first(p, v); else freshen(p, v); });
        on("pick", (p, v, o) -> { if (v.arena) return; var mon = mine(p, uuid(WebUi.id(o, "id"))); if (mon != null && !mon.getUuid().equals(v.pokemon)) load(p, v, mon); });
        on("tab", (p, v, o) -> { var t = pick(Tab.class, WebUi.str(o, "k", 10)); if (t != null && !(v.arena && t == Tab.WHO)) { v.tab = t; v.browse = ""; } });
        // the move
        on("find", (p, v, o) -> { v.find = WebUi.str(o, "q", 40); suggest(v); });
        on("name", (p, v, o) -> { String n = SignatureNames.find(WebUi.str(o, "k", 40)); if (settled(v)) return; if (n != null && SignatureBook.free(n, kept(v))) { v.name = n; v.dirty = true; } });
        on("type", (p, v, o) -> { if (settled(v)) return; String t = WebUi.str(o, "k", 12); var s = v.spec; if (types(mine(p, v)).contains(t)) { spec(v, new Spec(t, s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), s.extras(), s.flaws())); script(p, v, Templates.redress(v.script, s.type(), t, GameCatalog.get())); } });
        on("kind", (p, v, o) -> { var k = pick(Kind.class, WebUi.str(o, "k", 10)); if (k != null && k != v.spec.kind()) spec(v, k == Kind.STATUS || v.spec.kind() == Kind.STATUS ? SignatureMoves.start(v.spec.type(), k)
                : new Spec(v.spec.type(), k, v.spec.power(), v.spec.accuracy(), v.spec.pp(), v.spec.priority(), v.spec.extras(), v.spec.flaws())); });
        on("slide", (p, v, o) -> slide(p, v, WebUi.str(o, "k", 10), (int) WebUi.num(o, "n"), (int) WebUi.num(o, "i")));
        on("first", (p, v, o) -> { var s = v.spec; if (s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), 1 - s.priority(), s.extras(), s.flaws())); });
        on("extra", (p, v, o) -> { var e = pick(Extra.class, WebUi.str(o, "k", 20)); var s = v.spec; if (e != null && e.fits(s.kind())) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), toggled(s.extras().stream().filter(e::goesWith).toList(), e, SignatureMoves.MAX_EXTRAS), s.flaws())); });
        on("flaw", (p, v, o) -> { var f = pick(Flaw.class, WebUi.str(o, "k", 20)); var s = v.spec; if (f != null && s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), s.extras(), toggled(s.flaws(), f, SignatureMoves.MAX_FLAWS))); });
        on("slot", (p, v, o) -> { if (SignatureBook.known(mine(p, v)) == null) { v.slot = (int) Math.clamp(WebUi.num(o, "n"), 0, 3); if (v.arena) v.dirty = true; } });
        // the animation
        on("template", (p, v, o) -> { String t = WebUi.str(o, "k", 12); if (Templates.IDS.contains(t)) { script(p, v, Templates.carry(t, v.spec.type(), v.script, GameCatalog.get())); v.line = v.top = 0; } });
        on("paint", (p, v, o) -> { var k = knob(v, WebUi.num(o, "i")); String to = WebUi.str(o, "k", 70); if (k != null && k.kind() != Knob.Kind.NUMBER) { script(p, v, k.set(v.script, to, GameCatalog.get())); if (k.kind() == Knob.Kind.SOUND) hear(p, to); } });
        on("surprise", (p, v, o) -> surprise(p, v));
        on("line", (p, v, o) -> { v.line = (int) Math.clamp(WebUi.num(o, "n"), 0, lines(v).size() - 1); });
        on("scroll", (p, v, o) -> { v.top = Math.clamp(v.top + step(o) * (LINES - 3), 0, Math.max(0, lines(v).size() - LINES)); });
        on("goto", (p, v, o) -> { var bad = bad(v); if (bad != null && bad.line() > 0) go(v, bad.line() - 1); });
        on("set", (p, v, o) -> { var l = lines(v); l.set(v.line, clean(WebUi.str(o, "t", MAX_LINE))); put(p, v, l); });
        on("insert", (p, v, o) -> { var l = lines(v); if (l.size() < MAX_LINES) { l.add(v.line + 1, ""); go(v, v.line + 1); put(p, v, l); } });
        on("delete", (p, v, o) -> { var l = lines(v); if (l.size() > 1) l.remove(v.line); else l.set(0, ""); go(v, Math.min(v.line, l.size() - 1)); put(p, v, l); });
        on("undo", (p, v, o) -> { var before = v.undo.poll(); if (before != null) { v.script = before; go(v, Math.min(v.line, lines(v).size() - 1)); check(p, v); } });
        on("browse", (p, v, o) -> browse(v, WebUi.str(o, "k", 8), (int) WebUi.num(o, "i")));
        on("look", (p, v, o) -> { v.look = WebUi.str(o, "q", 30).toLowerCase(Locale.ROOT); v.page = 0; });
        on("turn", (p, v, o) -> v.page = Math.max(0, v.page + step(o)));
        on("use", (p, v, o) -> use(p, v, WebUi.str(o, "k", 70)));
        on("try", (p, v, o) -> tryOne(p, v, WebUi.str(o, "k", 70)));
        on("read", (p, v, o) -> readBook(p, v));
        on("write", (p, v, o) -> v.note = writeBook(p, v));
        on("watch", (p, v, o) -> watch(p, v, "miss".equals(WebUi.str(o, "k", 5))));
        on("save", (p, v, o) -> save(p, v));
        on("back", (p, v, o) -> { if (v.arena) AceMoves.host.back(p); });
        on("remove", (p, v, o) -> remove(p, v, "1".equals(WebUi.str(o, "confirm", 1))));
        on("keep", (p, v, o) -> { });
        on("press", (p, v, o) -> settle(p, v, "press", "1".equals(WebUi.str(o, "confirm", 1))));
        on("share", (p, v, o) -> settle(p, v, "share", "1".equals(WebUi.str(o, "confirm", 1))));
        on("library", (p, v, o) -> TmWeb.open(p));
        TmWeb.register();
        MasterCard.register();
    }

    private interface Action { void run(ServerPlayer player, View view, JsonObject message); }

    /** Every message: the view must have a Pokemon that is still the player's, and the page is sent again afterwards. */
    private static void on(String name, Action action) {
        WebUi.PageHandler handler = (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "signature", 20, 10)) return;
            var view = view(player);
            // these are for moves that exist outside The Arena
            if (view.arena && Set.of("remove", "press", "share", "library").contains(name)) return;
            boolean open = name.equals("ready") || name.equals("pick");
            if (!open && (view.pokemon == null || mine(player, view) == null)) { view.pokemon = null; send(player, view); return; }
            boolean removing = view.removing;
            view.note = null;
            view.removing = false;
            String asking = view.asking;
            view.asking = "";
            if (name.equals("remove")) view.removing = removing;
            if (name.equals(asking)) view.asking = asking;
            action.run(player, view, o);
            if (!name.equals("library") && !(view.arena && (name.equals("back") || name.equals("save") && view.note != null && view.note.ok()))) send(player, view);
        };
        HANDLERS.put("ascension_signature_" + name, handler);
        WebUi.listen("ascension_signature_" + name, handler);
    }

    public static boolean open(ServerPlayer player) {
        IN_ARENA.remove(player.getUUID());
        return show(player);
    }

    /** The page as it was last opened. */
    private static boolean show(ServerPlayer player) { return WebUi.open(player, "signature.html", "signature", SignatureWeb::show); }

    /** Opens the page to make or change this Pokemon's move for The Arena. */
    static boolean openArena(ServerPlayer player, Pokemon ace) {
        IN_ARENA.add(player.getUUID());
        var view = view(player);
        if (!ace.getUuid().equals(view.pokemon) || !view.dirty) load(player, view, ace);
        view.tab = Tab.LOOK;
        view.played = -1;
        return show(player);
    }

    /** Opens the page on this Pokemon, past the first step; on whatever it showed last when that Pokemon cannot have a move. */
    static boolean open(ServerPlayer player, Pokemon pokemon) {
        if (pokemon != null && refusal(player, pokemon).isEmpty()) {
            var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View(false));
            if (!pokemon.getUuid().equals(view.pokemon)) load(player, view, pokemon);
            view.tab = Tab.LOOK;
        }
        return open(player);
    }

    static View view(ServerPlayer player) {
        boolean arena = IN_ARENA.contains(player.getUUID());
        return (arena ? ARENA : VIEWS).computeIfAbsent(player.getUUID(), k -> new View(arena));
    }

    /** The move whose name the draft may keep: the one it changes, or the one from The Arena that it becomes. */
    private static SignatureBook.Entry kept(View v) { return SignatureBook.numbered(v.num != 0 ? v.num : v.before); }

    private static SignatureBook.Entry own(ServerPlayer player, View v, Pokemon p) { return v.arena ? SignatureBook.arena(player.getUUID(), p) : SignatureBook.own(player.getUUID(), p); }

    // ---- picking ------------------------------------------------------------------------------------------------------------------------------------

    private static UUID uuid(String text) {
        try { return text.length() == 36 ? UUID.fromString(text) : null; } catch (IllegalArgumentException bad) { return null; }
    }

    private static int step(JsonObject o) { return WebUi.str(o, "d", 4).equals("less") ? -1 : 1; }

    private static <E extends Enum<E>> E pick(Class<E> type, String name) {
        try { return Enum.valueOf(type, name); } catch (IllegalArgumentException unknown) { return null; }
    }

    /** With the choice put on or taken off; one too many pushes out the oldest. */
    private static <T> List<T> toggled(List<T> list, T one, int most) {
        var out = new ArrayList<>(list);
        if (!out.remove(one)) out.add(one);
        while (out.size() > most) out.removeFirst();
        return out;
    }

    /** The page's sliders send the notch they were pulled to, counted from the left. */
    private static void slide(ServerPlayer p, View v, String what, int n, int knob) {
        var s = v.spec;
        switch (what) {
            case "power" -> { if (s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), Math.clamp(SignatureMoves.MIN_POWER + (long) n * SignatureMoves.POWER_STEP, SignatureMoves.MIN_POWER, SignatureMoves.MAX_POWER), s.accuracy(), s.pp(), s.priority(), s.extras(), s.flaws())); }
            case "accuracy" -> { var all = SignatureMoves.ACCURACY.reversed(); spec(v, new Spec(s.type(), s.kind(), s.power(), all.get(Math.clamp(n, 0, all.size() - 1)), s.pp(), s.priority(), s.extras(), s.flaws())); }
            case "pp" -> spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), SignatureMoves.PP.get(Math.clamp(n, 0, SignatureMoves.PP.size() - 1)), s.priority(), s.extras(), s.flaws()));
            case "knob" -> { var k = knob(v, knob); if (k != null && k.kind() == Knob.Kind.NUMBER) script(p, v, k.set(v.script, k.notch(n), GameCatalog.get())); }
            default -> { }
        }
    }

    /** A whole look at random: another template, any colours, every slider somewhere. */
    private static void surprise(ServerPlayer p, View v) {
        String was = Templates.which(v.script), id;
        do id = Templates.IDS.get(RANDOM.nextInt(Templates.IDS.size())); while (id.equals(was));
        String to = Templates.of(id, v.spec.type());
        var colors = List.copyOf(Catalog.COLORS.keySet());
        for (var k : Knob.of(to, GameCatalog.get())) {
            if (k.kind() == Knob.Kind.COLOR) to = k.set(to, colors.get(RANDOM.nextInt(colors.size())), GameCatalog.get());
            else if (k.kind() == Knob.Kind.SHAPE) to = k.set(to, Sprites.SHAPES.get(RANDOM.nextInt(Sprites.SHAPES.size())).id(), GameCatalog.get());
            else if (k.kind() == Knob.Kind.NUMBER) to = k.set(to, k.notch(RANDOM.nextInt(3, Knob.NOTCHES - 2)), GameCatalog.get());
        }
        script(p, v, to);
        v.line = v.top = 0;
    }

    private static Pokemon mine(ServerPlayer player, UUID id) { return id == null ? null : Cobblemon.INSTANCE.getStorage().getParty(player).get(id); }

    private static Pokemon mine(ServerPlayer player, View v) { return v.arena && v.pokemon != null ? AceMoves.host.find(player, v.pokemon) : mine(player, v.pokemon); }

    static Set<String> types(Pokemon p) {
        var out = new LinkedHashSet<String>();
        for (var t : p.getTypes()) out.add(t.getName().toLowerCase(Locale.ROOT));
        return out;
    }

    /** Why this player cannot make or change a move on this Pokemon, or "". */
    static String refusal(ServerPlayer player, Pokemon p) {
        if (SignatureBook.own(player.getUUID(), p) != null) return "";
        if (p.getLevel() < SignatureMoves.MIN_LEVEL) return "Needs level " + SignatureMoves.MIN_LEVEL;
        if (p.getMoveSet().getMoves().isEmpty()) return "Knows no moves";
        return "";
    }

    private static void first(ServerPlayer player, View view) {
        view.pokemon = null;
        if (view.arena) return;
        for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (p != null && refusal(player, p).isEmpty()) { load(player, view, p); return; }
    }

    /** A page left open earlier may not know the move made for The Arena since. A draft somebody has worked on stays as it is. */
    private static void freshen(ServerPlayer player, View v) {
        if (v.arena || v.num != 0) return;
        var mon = mine(player, v);
        var made = SignatureBook.arena(player.getUUID(), mon);
        if (!v.dirty) load(player, v, mon);
        else v.before = made == null ? 0 : made.row.num();
    }

    private static void load(ServerPlayer player, View v, Pokemon p) {
        if (!v.arena && !refusal(player, p).isEmpty()) { v.note = new Note(false, p.getDisplayName(false).getString() + " cannot make a move yet: " + refusal(player, p).toLowerCase(Locale.ROOT) + "."); return; }
        v.pokemon = p.getUuid();
        v.undo.clear();
        v.browse = v.find = "";
        v.line = v.top = 0;
        v.dirty = false;
        var made = SignatureBook.arena(player.getUUID(), p);
        var saved = own(player, v, p);
        settle(v, saved);
        v.before = made == null ? 0 : made.row.num();
        if (saved == null && made != null) saved = made;               // ready to be taught as it is
        if (saved != null) {
            v.name = saved.row.name();
            v.spec = saved.spec;
            v.script = saved.row.script();
            v.slot = saved == made ? AceMoves.place(p, made.row.replaced()) : Math.max(0, SignatureBook.slotOf(p.getMoveSet(), saved.id()));
        } else {
            String type = types(p).iterator().next();
            v.name = "";
            v.spec = SignatureMoves.start(type, p.getAttack() > p.getSpecialAttack() ? Kind.PHYSICAL : Kind.SPECIAL);
            v.script = Templates.of("beam", type);
            var other = SignatureBook.known(p);
            v.slot = other == null ? 3 : Math.max(0, SignatureBook.slotOf(p.getMoveSet(), other.id()));
        }
        suggest(v);
        check(player, v);
    }

    private static void suggest(View v) { v.names = SignatureNames.suggest(v.find, 6, n -> !n.equals(v.name) && SignatureBook.free(n, kept(v)), RANDOM); }

    private static void spec(View v, Spec s) { if (!settled(v)) { v.spec = s; v.dirty = true; } }

    private static void settle(View v, SignatureBook.Entry own) { v.num = own == null ? 0 : own.row.num(); v.locked = own != null && own.row.locked(); }

    /** Whether the name and power are settled, and says so. */
    private static boolean settled(View v) {
        if (v.locked) v.note = new Note(false, "This move is on TMs, so only its look can change.");
        return v.locked;
    }

    // ---- the script ---------------------------------------------------------------------------------------------------------------------------------

    private static List<String> lines(View v) { return new ArrayList<>(Arrays.asList(v.script.split("\n", -1))); }

    /** One line as the script keeps it: no line breaks, no odd spaces or signs a book or chat may bring. */
    static String clean(String s) {
        String t = s.replace('\t', ' ').replace('\u00a0', ' ').replaceAll("[\\u201c\\u201d]", "\"").replaceAll("[\\u2018\\u2019]", "'").replaceAll("\\p{Cntrl}", "").stripTrailing();
        return t.length() > MAX_LINE ? t.substring(0, MAX_LINE) : t;
    }

    private static void go(View v, int line) {
        v.line = Math.max(0, line);
        if (v.line < v.top || v.line >= v.top + LINES) v.top = Math.max(0, v.line - LINES / 2);
    }

    private static void put(ServerPlayer player, View v, List<String> lines) { script(player, v, String.join("\n", lines)); }

    private static void script(ServerPlayer player, View v, String to) {
        if (to.equals(v.script)) return;
        if (to.length() > Script.MAX_SOURCE) { v.note = new Note(false, "The script is longer than " + Script.MAX_SOURCE + " characters."); return; }
        v.undo.push(v.script);
        if (v.undo.size() > UNDO) v.undo.removeLast();
        v.script = to;
        v.top = Math.clamp(v.top, 0, Math.max(0, lines(v).size() - 1));
        v.dirty = true;
        check(player, v);
    }

    /** Runs the script both ways off the server thread and shows the outcome; an answer for an older text is dropped. */
    private static void check(ServerPlayer player, View v) {
        int no = ++v.checks;
        v.hit = v.miss = null;
        String script = v.script;
        var server = player.getServer();
        SignatureBook.run(script, false).thenCombine(SignatureBook.run(script, true), List::of).thenAccept(r -> server.execute(() -> {
            if (v.checks != no) return;
            v.hit = r.get(0);
            v.miss = r.get(1);
            var now = server.getPlayerList().getPlayer(player.getUUID());
            if (now != null) send(now, v);
        }));
    }

    private static Script.Result bad(View v) { return v.hit != null && !v.hit.ok() ? v.hit : v.miss != null && !v.miss.ok() ? v.miss : null; }

    private static Knob knob(View v, long i) {
        var all = Knob.of(v.script, GameCatalog.get());
        return i < 0 || i >= all.size() ? null : all.get((int) i);
    }

    private static void browse(View v, String what, int knob) {
        v.browse = Set.of("effect", "sound", "color", "shape").contains(what) ? what : "";
        v.knob = knob;
        v.look = "";
        v.page = 0;
    }

    /** Sets the setting the browser was opened for, or writes a line that uses the choice below the selected one. */
    private static void use(ServerPlayer player, View v, String what) {
        if (v.browse.isEmpty() || !names(v).contains(what)) return;
        var k = knob(v, v.knob);
        if (k != null) script(player, v, k.set(v.script, what, GameCatalog.get()));
        else {
            var l = lines(v);
            if (l.size() >= MAX_LINES) return;
            String indent = l.get(v.line).replaceAll("\\S.*$", "");
            l.add(v.line + 1, indent + switch (v.browse) {
                case "effect" -> "spark(\"" + what + "\", target)";
                case "sound" -> "sound(\"" + what + "\")";
                case "shape" -> "pop(\"" + what + "\", \"" + Templates.color(v.spec.type()) + "\", 1.5, target)";
                default -> "dust(\"" + what + "\", 1.5, circle(12, 1, target))";
            });
            go(v, v.line + 1);
            put(player, v, l);
        }
        v.browse = "";
    }

    private static List<String> names(View v) {
        return switch (v.browse) { case "effect" -> GameCatalog.effects(); case "sound" -> GameCatalog.sounds(); case "color" -> Catalog.COLORS.keySet().stream().sorted().toList(); case "shape" -> Sprites.SHAPES.stream().map(Sprites.Shape::id).sorted().toList(); default -> List.of(); };
    }

    private static List<String> found(View v) {
        var words = v.look.replace(' ', '_').split("_");
        return names(v).stream().filter(n -> Arrays.stream(words).allMatch(n::contains)).toList();
    }

    // ---- books --------------------------------------------------------------------------------------------------------------------------------------

    private static void readBook(ServerPlayer player, View v) {
        var stack = player.getMainHandItem();
        List<String> pages = null;
        var writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
        var written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (writable != null) pages = writable.pages().stream().map(Filterable::raw).toList();
        else if (written != null) pages = written.pages().stream().map(f -> f.raw().getString()).toList();
        if (pages == null || pages.stream().allMatch(String::isBlank)) { v.note = new Note(false, "Hold a Book and Quill with your script in your main hand first."); return; }
        var out = new ArrayList<String>();
        for (var page : pages) for (var line : page.split("\r?\n", -1)) {
            if (clean(line).length() < line.stripTrailing().length() && line.length() > MAX_LINE) { v.note = new Note(false, "A line in the book is longer than " + MAX_LINE + " characters."); return; }
            out.add(clean(line));
        }
        while (out.size() > 1 && out.getLast().isBlank()) out.removeLast();
        if (out.size() > MAX_LINES) { v.note = new Note(false, "The book has more than " + MAX_LINES + " lines."); return; }
        v.line = v.top = 0;
        put(player, v, out);
        if (v.note == null) v.note = new Note(true, "Read " + out.size() + " lines from your book. Undo brings the old script back.");
    }

    /** Writes the script into an empty Book and Quill; one with writing in it is left alone. Lines are never split over two pages. */
    private static Note writeBook(ServerPlayer player, View v) {
        var stack = player.getMainHandItem();
        if (!stack.is(Items.WRITABLE_BOOK) || stack.getCount() != 1) return new Note(false, "Hold an empty Book and Quill in your main hand first.");
        var now = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
        if (now != null && now.pages().stream().anyMatch(p -> !p.raw().isBlank())) return new Note(false, "That book already has writing in it. Use an empty one.");
        var pages = pages(v.script);
        if (pages.size() > MAX_PAGES) return new Note(false, "The script does not fit in a book.");
        stack.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(pages.stream().map(Filterable::passThrough).toList()));
        return new Note(true, "Your script is in the book, on " + pages.size() + " pages. Edit it there and press Read book.");
    }

    static List<String> pages(String script) {
        var out = new ArrayList<String>();
        var page = new StringBuilder();
        int lines = 0, rows = 0;
        for (var line : script.split("\n", -1)) {
            int need = 1 + line.length() / 19;   // a page shows 14 rows of about 19 letters
            if (lines > 0 && (rows + need > 14 || page.length() + line.length() + 1 > PAGE_CHARS)) { out.add(page.toString()); page.setLength(0); lines = rows = 0; }
            if (lines++ > 0) page.append('\n');
            page.append(line);
            rows += need;
        }
        out.add(page.toString());
        return out;
    }

    /** {@code /ascend signature line <number> <code>}: chat takes pasted text, which the page's own field cannot. */
    static Note chatLine(ServerPlayer player, int number, String code) {
        var v = view(player);
        if (v.pokemon == null || mine(player, v) == null) return new Note(false, "Open /ascend signature and pick a Pokemon first.");
        var l = lines(v);
        if (number > l.size() + 1 || number > MAX_LINES) return new Note(false, "The script has " + l.size() + " lines.");
        if (number == l.size() + 1) l.add(clean(code)); else l.set(number - 1, clean(code));
        v.note = null;
        go(v, number - 1);
        put(player, v, l);
        send(player, v);
        return v.note != null ? v.note : new Note(true, "Line " + number + " is now: " + clean(code));
    }

    // ---- watching ---------------------------------------------------------------------------------------------------------------------------------

    /** Plays the draft in front of the author, to nobody else, and opens the page again when it is over. */
    private static void watch(ServerPlayer player, View v, boolean miss) {
        var r = miss ? v.miss : v.hit;
        if (r == null || !r.ok()) { v.note = new Note(false, "Fix the script first."); return; }
        if (!RateLimit.allow(player.getUUID(), "signature.watch", 2, 0.5)) return;
        var mon = mine(player, v);
        var entity = mon.getEntity();
        var look = new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z);
        look = look.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : look.normalize();
        var right = new Vec3(-look.z, 0, look.x);
        var middle = player.position().add(look.scale(7)).add(0, 1, 0);
        boolean out = entity != null && entity.level() == player.level() && entity.distanceTo(player) < 24;
        var from = out ? SignatureStage.middle(entity) : middle.subtract(right.scale(4));
        // from the Pokemon that is out: along the way it stands beside the player's view, so both ends can be seen
        var to = SignatureMoves.targetsSelf(v.spec) ? from : out ? from.add(right.scale(8)) : middle.add(right.scale(4));
        var id = player.getUUID();
        var server = player.getServer();
        SignatureStage.start(player.serverLevel(), r.timeline(), SignatureStage.Frame.of(from, to, look), out ? entity : null, null, id, () -> {}, () -> {
            var back = server.getPlayerList().getPlayer(id);
            if (back != null && back.isAlive() && back.containerMenu == back.inventoryMenu && BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(back) == null) show(back);
        });
        player.displayClientMessage(Component.literal(v.name.isEmpty() ? "Only you can see this" : v.name + " (only you can see this)"), true);
    }

    private static void tryOne(ServerPlayer player, View v, String what) { if (v.browse.equals("sound")) hear(player, what); }

    private static void hear(ServerPlayer player, String what) {
        if (GameCatalog.sounds().contains(what) && RateLimit.allow(player.getUUID(), "signature.try", 4, 3))
            Script.run("sound(\"" + what + "\", 1, 1, user)", GameCatalog.get(), false, 0).timeline().events().forEach(e -> SignatureStage.start(player.serverLevel(),
                    new com.ascensionlib.signature.lua.Timeline(List.of(e), 0, 0, List.of()), SignatureStage.Frame.of(player.getEyePosition(), player.getEyePosition(), player.getLookAngle()), null, null, player.getUUID(), () -> {}, () -> {}));
    }

    // ---- saving -----------------------------------------------------------------------------------------------------------------------------------

    private static void save(ServerPlayer player, View v) {
        String why = problem(player, v);
        if (!why.isEmpty()) { v.note = new Note(false, why); return; }
        var mon = mine(player, v);
        if (v.arena) { saveArena(player, v, mon); return; }
        boolean disc = v.num == 0 && SignatureBook.needsDisc(player.getUUID());
        boolean done;
        try {
            done = (!disc || CustomTms.discReady(player)) && SignatureBook.save(player.getServer(), player.getUUID(), mon, v.name, v.spec, v.script, v.slot);
        } catch (com.cobbleascend.domain.v1.CraftException none) {
            v.note = new Note(false, "Making another move takes a Master Disc.");
            return;
        }
        if (!done) { v.note = new Note(false, "Someone else just took that name."); suggest(v); return; }
        var own = SignatureBook.own(player.getUUID(), mon);
        settle(v, own);
        v.before = 0;
        v.slot = Math.max(0, SignatureBook.slotOf(mon.getMoveSet(), own.id()));
        v.dirty = false;
        boolean taken = own.row.disabled();
        v.note = new Note(!taken, taken ? "Saved, but staff took this move down, so it is not used in battles." : mon.getDisplayName(false).getString() + " now knows " + v.name + "." + (disc ? " You used a Master Disc." : ""));
    }

    /** Saves the move for The Arena and goes back there. Past the most a player can keep, the oldest one goes, which is asked first. */
    private static void saveArena(ServerPlayer player, View v, Pokemon mon) {
        var out = SignatureBook.crowdedOut(player.getUUID(), mon);
        if (out != null && !v.asking.equals("save")) {
            v.asking = "save";
            v.note = new Note(false, "You keep " + AceMoves.MOST + " Ace Moves. Press Save again and " + out.row.name() + ", your oldest, is gone.");
            return;
        }
        v.asking = "";
        if (!SignatureBook.saveArena(player.getServer(), player.getUUID(), mon, v.name, v.spec, v.script, v.slot)) { v.note = new Note(false, "Someone else just took that name."); suggest(v); return; }
        settle(v, SignatureBook.arena(player.getUUID(), mon));
        v.before = v.num;
        v.dirty = false;
        v.note = new Note(true, "Saved.");
        AceMoves.host.back(player);
    }

    /** What keeps the draft from being saved, or "". */
    static String problem(ServerPlayer player, View v) {
        var mon = mine(player, v);
        if (AscensionApi.store().isEmpty()) return "Ascension progression is not running.";
        if (mon == null) return "That Pokemon is no longer in your party.";
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return "Not during a battle.";
        if (com.ascensionlib.CraftLocks.locked(mon) || !mon.getUuid().equals(v.pokemon)) return "That Pokemon is on loan.";
        if (!v.arena && !refusal(player, mon).isEmpty()) return refusal(player, mon) + ".";
        var own = own(player, v, mon);
        if (v.arena) {
            String closed = AceMoves.host.closed(player, mon.getUuid());
            if (!closed.isEmpty()) return closed;
        } else if (AceMoves.host.settled(player, mon.getUuid()) && (own == null || !own.spec.equals(v.spec))) return "It is your Ace in The Arena. Finish or give up that run first.";
        if ((own == null ? 0 : own.row.num()) != v.num) return "Pick your Pokemon again: its move has changed.";
        if (v.name.isEmpty()) return "Pick a name.";
        if (!SignatureNames.valid(v.name) || !SignatureBook.free(v.name, kept(v))) return "That name is taken.";
        String why = v.locked ? "" : SignatureMoves.problem(v.spec, types(mon));
        if (!why.isEmpty()) return why;
        if (v.hit == null || v.miss == null) return "The script is still being checked.";
        if (bad(v) != null) return "The animation has a mistake.";
        return !v.arena && own == null && SignatureBook.needsDisc(player.getUUID()) && CustomTms.discs(player) < 1 ? "You made your free move. Find a Master Disc in Charters to make another." : "";
    }

    private static void remove(ServerPlayer player, View v, boolean sure) {
        var mon = mine(player, v);
        var known = SignatureBook.known(mon);
        if (known == null) return;
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) { v.removing = false; v.note = new Note(false, "Not during a battle."); return; }
        if (!sure || !v.removing) { v.removing = true; return; }
        v.removing = false;
        boolean gone = SignatureBook.remove(player.getUUID(), mon);
        settle(v, null);
        v.dirty = true;
        v.note = new Note(true, mon.getDisplayName(false).getString() + " forgot " + known.row.name() + "." + (gone ? " You can make a new one." : known.row.authorId().equals(player.getUUID()) ? " It is still in your TMs." : ""));
    }

    /** Makes a TM of the player's own move, or puts it in the library or takes it out. The first time either settles its name and power, so that is asked first. */
    private static void settle(ServerPlayer player, View v, String what, boolean sure) {
        boolean asked = !v.asking.isEmpty();
        v.asking = "";
        var own = SignatureBook.own(player.getUUID(), mine(player, v));
        if (own == null) return;
        if (v.dirty) { v.note = new Note(false, "Teach your changes first."); return; }
        if (!own.row.locked() && !(sure && asked)) { v.asking = what; return; }
        if (what.equals("press")) {
            String why = CustomTms.print(player, own);
            v.note = why.isEmpty() ? new Note(true, "Here is your TM of " + own.row.name() + "!") : new Note(false, why);
        } else v.note = TmWeb.share(own);
        settle(v, SignatureBook.numbered(own.row.num()));
    }

    // ---- what the page shows ------------------------------------------------------------------------------------------------------------------------

    record Mon(String id, String name, String sprite, String line, boolean on, boolean can) {}
    /** A picture to tap. {@code icon} names it, {@code word} stands under it, {@code name} says it in full; {@code ok} is false when the points left do not reach. */
    record Choice(String k, String name, String cost, boolean on, String icon, String word, boolean ok) {}
    record Number(int n, String name, boolean on) {}
    record Line(int n, int no, String text, boolean on, boolean bad) {}
    /** {@code at} is where the slider stands, 0 to 100. */
    record Turn(int i, String label, String value, String kind, String color, String icon, double at) {}
    /** A slider: what it shows, where it stands and, for power, how far the points reach (both 0 to 100). */
    record Slide(int value, double at, double reach) {}
    record Item(String k, String color) {}
    record Page(List<Mon> party, boolean ready, String pokemon, String sprite, String tab, String name, List<String> names, List<Choice> types, List<Choice> kinds, boolean attack, Slide power, Slide accuracy,
                boolean canMiss, Slide pp, boolean first, List<Choice> extras, List<Choice> flaws, List<Number> slots, boolean slotOpen, String replaced, int cost, int refund, int total, boolean over, String problem, boolean strong, String template, String typeColor, boolean canSave,
                boolean saved, boolean dirty, boolean removing, boolean disabled, boolean locked, boolean shared, String asking, String knows, boolean disc, long discs, int blanks, List<Line> lines, int lineNo, String lineText, int lineCount, boolean up, boolean down, List<Turn> knobs, boolean undo, String error, int errorLine, boolean fine, String stats,
                List<String> printed, String browse, List<Item> items, int pageNo, int pages, Note note, boolean arena) {}

    /** The page, and its little stage when the animation or its aim changed since the last time. */
    private static void send(ServerPlayer player, View v) {
        WebUi.emit(player, "signatureView", page(player, v));
        if (v.hit == null || !v.hit.ok() || v.spec == null) return;
        boolean self = SignatureMoves.targetsSelf(v.spec);
        int now = v.checks * 2 + (self ? 1 : 0);
        if (now == v.played) return;
        v.played = now;
        WebUi.emit(player, "signaturePlay", Preview.of(v.hit.timeline(), now, self));
    }

    private static final List<String> KIND_WORDS = List.of("Hit", "Blast", "Magic");
    private static final Map<Extra, String> EXTRA_WORDS = Map.ofEntries(Map.entry(Extra.BURN_10, "Burn"), Map.entry(Extra.POISON_10, "Poison"), Map.entry(Extra.PARALYZE_10, "Stun"), Map.entry(Extra.FREEZE_10, "Freeze"),
            Map.entry(Extra.FLINCH_20, "Flinch"), Map.entry(Extra.CRIT, "Critical"), Map.entry(Extra.DRAIN, "Drain"), Map.entry(Extra.LOWER_DEF, "Defense"), Map.entry(Extra.LOWER_SPD, "Sp. Def"), Map.entry(Extra.LOWER_SPE, "Speed"),
            Map.entry(Extra.HEAL, "Heal"), Map.entry(Extra.RAISE_ATK, "Attack"), Map.entry(Extra.RAISE_DEF, "Defense"), Map.entry(Extra.RAISE_SPA, "Sp. Atk"), Map.entry(Extra.RAISE_SPD, "Sp. Def"), Map.entry(Extra.RAISE_SPE, "Speed"),
            Map.entry(Extra.BURN, "Burn"), Map.entry(Extra.PARALYZE, "Stun"), Map.entry(Extra.TOXIC, "Poison"), Map.entry(Extra.DROP_ATK, "Attack"), Map.entry(Extra.DROP_SPA, "Sp. Atk"), Map.entry(Extra.DROP_SPE, "Speed"));
    private static final Map<Flaw, String> FLAW_WORDS = Map.of(Flaw.RECOIL, "Recoil", Flaw.TIRES, "Tired", Flaw.GUARD_DOWN, "No guard", Flaw.SLOWS, "Slower", Flaw.RECHARGE, "Rest");

    static String word(Extra e) { return EXTRA_WORDS.get(e); }
    static String word(Flaw f) { return FLAW_WORDS.get(f); }
    static String word(Kind k) { return KIND_WORDS.get(k.ordinal()); }
    static String kindIcon(Kind k) { return "kind_" + k.name().toLowerCase(Locale.ROOT); }
    static String icon(Enum<?> e) { return e.name().toLowerCase(Locale.ROOT).replaceAll("_\\d+$", ""); }

    private static Choice choice(Spec s, Extra e) {
        boolean on = s.extras().contains(e);
        var with = new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), toggled(s.extras().stream().filter(e::goesWith).toList(), e, SignatureMoves.MAX_EXTRAS), s.flaws());
        return new Choice(e.name(), e.label, "" + e.cost, on, e.name().toLowerCase(Locale.ROOT).replaceAll("_\\d+$", ""), EXTRA_WORDS.get(e), on || SignatureMoves.total(with) <= SignatureMoves.BUDGET);
    }

    private static String title(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static double tenth(double d) { return Math.round(d * 10) / 10.0; }

    private static double share(int n, int from, int to) { return tenth((n - from) * 100.0 / (to - from)); }

    private static String low(Enum<?> e) { return title(e.name().toLowerCase(Locale.ROOT)); }

    static Page page(ServerPlayer player, View v) {
        var party = new ArrayList<Mon>();
        if (!v.arena) for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (p != null) {
            var e = SignatureBook.known(p);
            String why = refusal(player, p);
            party.add(new Mon(p.getUuid().toString(), p.getDisplayName(false).getString(), BoxWeb.sprite(p), e != null ? e.row.name() : why.isEmpty() ? "Ready!" : why, p.getUuid().equals(v.pokemon), why.isEmpty()));
        }
        var mon = mine(player, v);
        if (mon == null) return new Page(party, false, "", "", "WHO", "", List.of(), List.of(), List.of(), true, null, null, true, null, false, List.of(), List.of(), List.of(), false, "", 0, 0, 0, false, "", false, "", "#cfc8bd", false, false,
                false, false, false, false, false, "", "", false, 0, 0, List.of(), 0, "", 0, false, false, List.of(), false, "", 0, false, "", List.of(), "", List.of(), 0, 0, v.note, v.arena);
        var s = v.spec;
        var saved = own(player, v, mon);
        var known = SignatureBook.known(mon);
        var lines = lines(v);
        v.line = Math.clamp(v.line, 0, lines.size() - 1);
        v.top = Math.clamp(v.top, 0, Math.max(0, lines.size() - 1));
        var bad = bad(v);
        var shown = new ArrayList<Line>();
        for (int i = v.top; i < Math.min(lines.size(), v.top + LINES); i++) shown.add(new Line(i, i + 1, lines.get(i), i == v.line, bad != null && bad.line() == i + 1));
        var knobs = new ArrayList<Turn>();
        int i = 0;
        for (var k : Knob.of(v.script, GameCatalog.get())) {
            int c = k.kind() == Knob.Kind.COLOR ? Catalog.color(k.value()) : 0;
            knobs.add(new Turn(i++, k.label().length() > 40 ? k.label().substring(0, 40) : k.label(), k.value(), k.kind().name().toLowerCase(Locale.ROOT), String.format("#%06x", c), k.icon(), tenth(k.percent())));
        }
        var slots = new ArrayList<Number>();
        for (int n = 0; n < 4; n++) { var m = mon.getMoveSet().get(n); slots.add(new Number(n, m == null ? "(empty)" : m.getDisplayName().getString(), n == v.slot)); }
        var found = found(v);
        int pages = Math.max(1, (found.size() + BROWSE - 1) / BROWSE);
        v.page = Math.clamp(v.page, 0, pages - 1);
        var items = found.stream().skip((long) v.page * BROWSE).limit(BROWSE).map(n -> new Item(n, v.browse.equals("color") ? String.format("#%06x", Catalog.color(n)) : "#000000")).toList();
        int total = SignatureMoves.total(s);
        String why = problem(player, v);
        var t = v.hit != null && v.hit.ok() ? v.hit.timeline() : null;
        return new Page(party, true, mon.getDisplayName(false).getString(), BoxWeb.sprite(mon), v.tab.name(), v.name, v.names,
                types(mon).stream().map(x -> new Choice(x, title(x), "", x.equals(s.type()), x, title(x), true)).toList(),
                Arrays.stream(Kind.values()).map(k -> new Choice(k.name(), low(k), "", k == s.kind(), "kind_" + k.name().toLowerCase(Locale.ROOT), KIND_WORDS.get(k.ordinal()), true)).toList(), s.kind() != Kind.STATUS,
                new Slide(s.power(), share(s.power(), SignatureMoves.MIN_POWER, SignatureMoves.MAX_POWER), share(SignatureMoves.strongest(s, types(mon)), SignatureMoves.MIN_POWER, SignatureMoves.MAX_POWER)),
                new Slide(s.accuracy(), share(s.accuracy(), SignatureMoves.ACCURACY.getLast(), SignatureMoves.ACCURACY.getFirst()), 100), !SignatureMoves.targetsSelf(s), new Slide(s.pp(), share(s.pp(), SignatureMoves.PP.getFirst(), SignatureMoves.PP.getLast()), 100), s.priority() > 0,
                Arrays.stream(Extra.values()).filter(e -> e.fits(s.kind())).map(e -> choice(s, e)).toList(),
                s.kind() == Kind.STATUS ? List.of() : Arrays.stream(Flaw.values()).map(f -> new Choice(f.name(), f.label, "" + f.refund, s.flaws().contains(f), f.name().toLowerCase(Locale.ROOT), FLAW_WORDS.get(f), true)).toList(),
                slots, known == null, known == null ? "" : standInName(mon, known), SignatureMoves.cost(s), SignatureMoves.refund(s), total, total > SignatureMoves.BUDGET, why, v.locked || SignatureMoves.problem(s, types(mon)).isEmpty(), Templates.which(v.script), String.format("#%06x", Math.max(0, Catalog.color(Templates.color(s.type())))), why.isEmpty() && (v.dirty || saved == null),
                saved != null, v.dirty, v.removing, saved != null && saved.row.disabled(), v.locked, saved != null && saved.row.shared(), v.asking, known == null ? "" : known.row.name(),
                !v.arena && saved == null && AscensionApi.store().isPresent() && SignatureBook.needsDisc(player.getUUID()), CustomTms.discs(player), CustomTms.blanks(player), shown, v.line + 1, lines.get(v.line), lines.size(), v.top > 0, v.top + LINES < lines.size(), knobs, !v.undo.isEmpty(),
                bad == null ? "" : (bad.line() > 0 ? "Line " + bad.line() + ": " : "") + bad.error(), bad == null ? 0 : bad.line(), v.hit != null && v.miss != null && bad == null,
                t == null ? "" : String.format(Locale.ROOT, "%.1f seconds, hit lands at %.1f, %d of %d particles", t.length() / 20.0, t.impact() / 20.0, t.events().size(), Script.MAX_EVENTS), t == null ? List.of() : t.printed().stream().limit(4).toList(),
                v.browse, items, v.page + 1, pages, v.note, v.arena);
    }

    private static String standInName(Pokemon mon, SignatureBook.Entry e) {
        var m = com.cobblemon.mod.common.api.moves.Moves.getByName(SignatureBook.replacedOn(mon, e));
        return m == null ? "Tackle" : m.getDisplayName().getString();
    }
}
