package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.signature.lua.Catalog;
import com.ascensionlib.signature.lua.Knob;
import com.ascensionlib.signature.lua.Script;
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
 * The Signature Move page (native page {@code ascensionlib_signature}; docs/SIGNATURE-MOVES.md): build the move from points on one tab, its animation on the other,
 * with ready templates, settings to turn, or the Lua code itself. The draft lives here until it is saved, also while the page is closed and after the player
 * leaves; a server restart drops what was not saved.
 */
public final class SignatureWeb {
    static final int LINES = 17, MAX_LINE = 200, MAX_LINES = 400, BROWSE = 24, UNDO = 20;
    /** How many signature moves one player may have made at a time. */
    static final int MOST_PER_PLAYER = 12;
    private static final int PAGE_CHARS = 1000, MAX_PAGES = 50;

    enum Tab { BUILD, ANIMATE }

    static final class View {
        UUID pokemon;
        Tab tab = Tab.BUILD;
        String name = "", find = "", script = "", browse = "", look = "";
        List<String> names = List.of();
        Spec spec;
        int slot = 3, line, top, page, knob = -1, checks;
        final ArrayDeque<String> undo = new ArrayDeque<>();
        boolean dirty, removing;
        /** The last check of the script as it is now, or null while it runs. */
        Script.Result hit, miss;
        Note note;
    }

    record Note(boolean ok, String text) {}

    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>();
    public static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();
    private static final Random RANDOM = new Random();

    private SignatureWeb() {}

    public static void register() {
        SignatureBook.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> VIEWS.clear());
        on("ready", (p, v, o) -> { if (v.pokemon == null || mine(p, v.pokemon) == null) first(p, v); });
        on("pick", (p, v, o) -> { var mon = mine(p, uuid(WebUi.id(o, "id"))); if (mon != null && !mon.getUuid().equals(v.pokemon)) load(p, v, mon); });
        on("tab", (p, v, o) -> { v.tab = "animate".equals(WebUi.str(o, "k", 10)) ? Tab.ANIMATE : Tab.BUILD; v.browse = ""; });
        // the move
        on("find", (p, v, o) -> { v.find = WebUi.str(o, "q", 40); suggest(v); });
        on("name", (p, v, o) -> { String n = SignatureNames.find(WebUi.str(o, "k", 40)); if (n != null && SignatureBook.free(n, v.pokemon)) { v.name = n; v.dirty = true; } });
        on("type", (p, v, o) -> { String t = WebUi.str(o, "k", 12); var s = v.spec; if (types(mine(p, v.pokemon)).contains(t)) spec(v, new Spec(t, s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), s.extras(), s.flaws())); });
        on("kind", (p, v, o) -> { var k = pick(Kind.class, WebUi.str(o, "k", 10)); if (k != null && k != v.spec.kind()) spec(v, k == Kind.STATUS || v.spec.kind() == Kind.STATUS ? SignatureMoves.start(v.spec.type(), k)
                : new Spec(v.spec.type(), k, v.spec.power(), v.spec.accuracy(), v.spec.pp(), v.spec.priority(), v.spec.extras(), v.spec.flaws())); });
        on("power", (p, v, o) -> { var s = v.spec; if (s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), Math.clamp(s.power() + SignatureMoves.POWER_STEP * step(o), SignatureMoves.MIN_POWER, SignatureMoves.MAX_POWER), s.accuracy(), s.pp(), s.priority(), s.extras(), s.flaws())); });
        on("accuracy", (p, v, o) -> { int n = (int) WebUi.num(o, "n"); var s = v.spec; if (SignatureMoves.ACCURACY.contains(n)) spec(v, new Spec(s.type(), s.kind(), s.power(), n, s.pp(), s.priority(), s.extras(), s.flaws())); });
        on("pp", (p, v, o) -> { int n = (int) WebUi.num(o, "n"); var s = v.spec; if (SignatureMoves.PP.contains(n)) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), n, s.priority(), s.extras(), s.flaws())); });
        on("first", (p, v, o) -> { var s = v.spec; if (s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), 1 - s.priority(), s.extras(), s.flaws())); });
        on("extra", (p, v, o) -> { var e = pick(Extra.class, WebUi.str(o, "k", 20)); var s = v.spec; if (e != null && e.fits(s.kind())) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), toggled(s.extras(), e), s.flaws())); });
        on("flaw", (p, v, o) -> { var f = pick(Flaw.class, WebUi.str(o, "k", 20)); var s = v.spec; if (f != null && s.kind() != Kind.STATUS) spec(v, new Spec(s.type(), s.kind(), s.power(), s.accuracy(), s.pp(), s.priority(), s.extras(), toggled(s.flaws(), f))); });
        on("slot", (p, v, o) -> { if (SignatureBook.of(v.pokemon) == null) v.slot = (int) Math.clamp(WebUi.num(o, "n"), 0, 3); });
        // the animation
        on("template", (p, v, o) -> { String t = WebUi.str(o, "k", 12); if (Templates.IDS.contains(t)) { script(p, v, Templates.of(t, v.spec.type())); v.line = v.top = 0; } });
        on("knob", (p, v, o) -> { var k = knob(v, WebUi.num(o, "i")); if (k != null && k.kind() == Knob.Kind.NUMBER) script(p, v, k.set(v.script, k.step(step(o)), GameCatalog.get())); });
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
        on("remove", (p, v, o) -> remove(p, v, "1".equals(WebUi.str(o, "confirm", 1))));
        on("keep", (p, v, o) -> { });
    }

    private interface Action { void run(ServerPlayer player, View view, JsonObject message); }

    /** Every message: the view must have a Pokemon that is still the player's, and the page is sent again afterwards. */
    private static void on(String name, Action action) {
        WebUi.PageHandler handler = (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "signature", 20, 10)) return;
            var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View());
            boolean open = name.equals("ready") || name.equals("pick");
            if (!open && (view.pokemon == null || mine(player, view.pokemon) == null)) { view.pokemon = null; send(player, view); return; }
            boolean removing = view.removing;
            view.note = null;
            view.removing = false;
            if (name.equals("remove")) view.removing = removing;
            action.run(player, view, o);
            send(player, view);
        };
        HANDLERS.put("ascension_signature_" + name, handler);
        WebUi.listen("ascension_signature_" + name, handler);
    }

    public static boolean open(ServerPlayer player) { return WebUi.open(player, "signature.html", "signature", SignatureWeb::open); }

    static View view(ServerPlayer player) { return VIEWS.get(player.getUUID()); }

    // ---- picking ------------------------------------------------------------------------------------------------------------------------------------

    private static UUID uuid(String text) {
        try { return text.length() == 36 ? UUID.fromString(text) : null; } catch (IllegalArgumentException bad) { return null; }
    }

    private static int step(JsonObject o) { return WebUi.str(o, "d", 4).equals("less") ? -1 : 1; }

    private static <E extends Enum<E>> E pick(Class<E> type, String name) {
        try { return Enum.valueOf(type, name); } catch (IllegalArgumentException unknown) { return null; }
    }

    private static <T> List<T> toggled(List<T> list, T one) {
        var out = new ArrayList<>(list);
        if (!out.remove(one)) out.add(one);
        return out;
    }

    private static Pokemon mine(ServerPlayer player, UUID id) { return id == null ? null : Cobblemon.INSTANCE.getStorage().getParty(player).get(id); }

    static Set<String> types(Pokemon p) {
        var out = new LinkedHashSet<String>();
        for (var t : p.getTypes()) out.add(t.getName().toLowerCase(Locale.ROOT));
        return out;
    }

    /** Why this Pokemon cannot have a signature move, or "". One that has one can always change it. */
    static String refusal(Pokemon p) {
        if (SignatureBook.of(p.getUuid()) != null) return "";
        if (p.getLevel() < SignatureMoves.MIN_LEVEL) return "Needs level " + SignatureMoves.MIN_LEVEL;
        if (p.getEvolutions().iterator().hasNext()) return "Not fully evolved";
        if (p.getMoveSet().getMoves().isEmpty()) return "Knows no moves";
        return "";
    }

    private static void first(ServerPlayer player, View view) {
        view.pokemon = null;
        for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (p != null && refusal(p).isEmpty()) { load(player, view, p); return; }
    }

    private static void load(ServerPlayer player, View v, Pokemon p) {
        if (!refusal(p).isEmpty()) { v.note = new Note(false, p.getDisplayName(false).getString() + " cannot have a signature move yet: " + refusal(p).toLowerCase(Locale.ROOT) + "."); return; }
        v.pokemon = p.getUuid();
        v.undo.clear();
        v.browse = v.find = "";
        v.line = v.top = 0;
        v.dirty = false;
        var saved = SignatureBook.of(p.getUuid());
        if (saved != null) {
            v.name = saved.row.name();
            v.spec = saved.spec;
            v.script = saved.row.script();
            v.slot = Math.max(0, SignatureBook.slotOf(p.getMoveSet(), saved.id()));
        } else {
            String type = types(p).iterator().next();
            v.name = "";
            v.spec = SignatureMoves.start(type, p.getAttack() > p.getSpecialAttack() ? Kind.PHYSICAL : Kind.SPECIAL);
            v.script = Templates.of("beam", type);
            v.slot = 3;
        }
        suggest(v);
        check(player, v);
    }

    private static void suggest(View v) { v.names = SignatureNames.suggest(v.find, 6, n -> !n.equals(v.name) && SignatureBook.free(n, v.pokemon), RANDOM); }

    private static void spec(View v, Spec s) { v.spec = s; v.dirty = true; }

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
        v.browse = Set.of("effect", "sound", "color").contains(what) ? what : "";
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
                default -> "dust(\"" + what + "\", 1.5, circle(12, 1, target))";
            });
            go(v, v.line + 1);
            put(player, v, l);
        }
        v.browse = "";
    }

    private static List<String> names(View v) {
        return switch (v.browse) { case "effect" -> GameCatalog.effects(); case "sound" -> GameCatalog.sounds(); case "color" -> Catalog.COLORS.keySet().stream().sorted().toList(); default -> List.of(); };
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
        var v = VIEWS.get(player.getUUID());
        if (v == null || v.pokemon == null || mine(player, v.pokemon) == null) return new Note(false, "Open /ascend signature and pick a Pokemon first.");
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
        var mon = mine(player, v.pokemon);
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
            if (back != null && back.isAlive() && back.containerMenu == back.inventoryMenu && BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(back) == null) open(back);
        });
        player.displayClientMessage(Component.literal(v.name.isEmpty() ? "Only you can see this" : v.name + " (only you can see this)"), true);
    }

    private static void tryOne(ServerPlayer player, View v, String what) {
        if (v.browse.equals("sound") && GameCatalog.sounds().contains(what) && RateLimit.allow(player.getUUID(), "signature.try", 4, 3))
            Script.run("sound(\"" + what + "\", 1, 1, user)", GameCatalog.get(), false, 0).timeline().events().forEach(e -> SignatureStage.start(player.serverLevel(),
                    new com.ascensionlib.signature.lua.Timeline(List.of(e), 0, 0, List.of()), SignatureStage.Frame.of(player.getEyePosition(), player.getEyePosition(), player.getLookAngle()), null, null, player.getUUID(), () -> {}, () -> {}));
    }

    // ---- saving -----------------------------------------------------------------------------------------------------------------------------------

    private static void save(ServerPlayer player, View v) {
        String why = problem(player, v);
        if (!why.isEmpty()) { v.note = new Note(false, why); return; }
        var mon = mine(player, v.pokemon);
        if (!SignatureBook.save(player.getServer(), player.getUUID(), mon, v.name, v.spec, v.script, v.slot)) { v.note = new Note(false, "Someone else just took that name."); suggest(v); return; }
        v.slot = Math.max(0, SignatureBook.slotOf(mon.getMoveSet(), SignatureNames.id(v.name)));
        v.dirty = false;
        var taken = SignatureBook.of(v.pokemon).row.disabled();
        v.note = new Note(!taken, taken ? "Saved, but staff took this move down, so it is not used in battles." : mon.getDisplayName(false).getString() + " now knows " + v.name + ".");
    }

    /** What keeps the draft from being saved, or "". */
    static String problem(ServerPlayer player, View v) {
        var mon = mine(player, v.pokemon);
        if (AscensionApi.store().isEmpty()) return "Ascension progression is not running.";
        if (mon == null) return "That Pokemon is no longer in your party.";
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return "Not during a battle.";
        if (com.ascensionlib.CraftLocks.locked(mon) || !mon.getUuid().equals(v.pokemon)) return "That Pokemon is on loan.";
        if (!refusal(mon).isEmpty()) return refusal(mon) + ".";
        if (v.name.isEmpty()) return "Pick a name.";
        if (!SignatureNames.valid(v.name) || !SignatureBook.free(v.name, v.pokemon)) return "That name is taken.";
        String why = SignatureMoves.problem(v.spec, types(mon));
        if (!why.isEmpty()) return why;
        if (v.hit == null || v.miss == null) return "The script is still being checked.";
        if (bad(v) != null) return "The animation has a mistake.";
        long made = SignatureBook.all().stream().filter(e -> e.row.authorId().equals(player.getUUID()) && !e.row.pokemonId().equals(v.pokemon)).count();
        return made >= MOST_PER_PLAYER ? "You already have " + MOST_PER_PLAYER + " signature moves. Remove one first." : "";
    }

    private static void remove(ServerPlayer player, View v, boolean sure) {
        if (SignatureBook.of(v.pokemon) == null) return;
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) { v.removing = false; v.note = new Note(false, "Not during a battle."); return; }
        if (!sure || !v.removing) { v.removing = true; return; }
        v.removing = false;
        var mon = mine(player, v.pokemon);
        String name = SignatureBook.of(v.pokemon).row.name();
        SignatureBook.remove(mon);
        v.dirty = true;
        v.note = new Note(true, mon.getDisplayName(false).getString() + " forgot " + name + ". The design stays here until you leave it.");
    }

    // ---- what the page shows ------------------------------------------------------------------------------------------------------------------------

    record Mon(String id, String name, String sprite, String line, boolean on, boolean can) {}
    record Choice(String k, String name, String cost, boolean on) {}
    record Number(int n, String name, boolean on) {}
    record Line(int n, int no, String text, boolean on, boolean bad) {}
    record Turn(int i, String label, String value, String kind, String color) {}
    record Item(String k, String color) {}
    record Page(List<Mon> party, boolean ready, String pokemon, String sprite, String tab, String name, List<String> names, List<Choice> types, List<Choice> kinds, boolean attack, int power, List<Number> accuracy,
                boolean canMiss, List<Number> pp, boolean first, List<Choice> extras, List<Choice> flaws, List<Number> slots, boolean slotOpen, String replaced, int cost, int refund, int total, int bar, boolean over, String problem, boolean canSave,
                boolean saved, boolean dirty, boolean removing, boolean disabled, List<Line> lines, int lineNo, String lineText, int lineCount, boolean up, boolean down, List<Turn> knobs, boolean undo, String error, int errorLine, boolean fine, String stats,
                List<String> printed, String browse, List<Item> items, int pageNo, int pages, Note note) {}

    private static void send(ServerPlayer player, View v) { WebUi.emit(player, "signatureView", page(player, v)); }

    private static String low(Enum<?> e) { String s = e.name().toLowerCase(Locale.ROOT); return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    static Page page(ServerPlayer player, View v) {
        var party = new ArrayList<Mon>();
        for (var p : Cobblemon.INSTANCE.getStorage().getParty(player)) if (p != null) {
            var e = SignatureBook.of(p.getUuid());
            String why = refusal(p);
            party.add(new Mon(p.getUuid().toString(), p.getDisplayName(false).getString(), BoxWeb.sprite(p), e != null ? e.row.name() : why.isEmpty() ? "No signature yet" : why, p.getUuid().equals(v.pokemon), why.isEmpty()));
        }
        var mon = mine(player, v.pokemon);
        if (mon == null) return new Page(party, false, "", "", "BUILD", "", List.of(), List.of(), List.of(), true, 0, List.of(), true, List.of(), false, List.of(), List.of(), List.of(), false, "", 0, 0, 0, 0, false, "", false, false,
                false, false, false, List.of(), 0, "", 0, false, false, List.of(), false, "", 0, false, "", List.of(), "", List.of(), 0, 0, v.note);
        var s = v.spec;
        var saved = SignatureBook.of(v.pokemon);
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
            knobs.add(new Turn(i++, k.label().length() > 40 ? k.label().substring(0, 40) : k.label(), k.value(), k.kind().name().toLowerCase(Locale.ROOT), String.format("#%06x", c)));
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
                types(mon).stream().map(x -> new Choice(x, Character.toUpperCase(x.charAt(0)) + x.substring(1), "", x.equals(s.type()))).toList(),
                Arrays.stream(Kind.values()).map(k -> new Choice(k.name(), low(k), "", k == s.kind())).toList(), s.kind() != Kind.STATUS, s.power(),
                SignatureMoves.ACCURACY.stream().map(n -> new Number(n, n + "%", n == s.accuracy())).toList(), !SignatureMoves.targetsSelf(s), SignatureMoves.PP.stream().map(n -> new Number(n, n + " PP", n == s.pp())).toList(), s.priority() > 0,
                Arrays.stream(Extra.values()).filter(e -> e.fits(s.kind())).map(e -> new Choice(e.name(), e.label, "" + e.cost, s.extras().contains(e))).toList(),
                s.kind() == Kind.STATUS ? List.of() : Arrays.stream(Flaw.values()).map(f -> new Choice(f.name(), f.label, "" + f.refund, s.flaws().contains(f))).toList(),
                slots, saved == null, saved == null ? "" : standInName(saved), SignatureMoves.cost(s), SignatureMoves.refund(s), total, Math.clamp(total, 0, SignatureMoves.BUDGET) * 4, total > SignatureMoves.BUDGET, why, why.isEmpty() && (v.dirty || saved == null),
                saved != null, v.dirty, v.removing, saved != null && saved.row.disabled(), shown, v.line + 1, lines.get(v.line), lines.size(), v.top > 0, v.top + LINES < lines.size(), knobs, !v.undo.isEmpty(),
                bad == null ? "" : (bad.line() > 0 ? "Line " + bad.line() + ": " : "") + bad.error(), bad == null ? 0 : bad.line(), v.hit != null && v.miss != null && bad == null,
                t == null ? "" : String.format(Locale.ROOT, "%.1f seconds, hit lands at %.1f, %d of %d particles", t.length() / 20.0, t.impact() / 20.0, t.events().size(), Script.MAX_EVENTS), t == null ? List.of() : t.printed().stream().limit(4).toList(),
                v.browse, items, v.page + 1, pages, v.note);
    }

    private static String standInName(SignatureBook.Entry e) {
        var m = com.cobblemon.mod.common.api.moves.Moves.getByName(e.row.replaced());
        return m == null ? "Tackle" : m.getDisplayName().getString();
    }
}
