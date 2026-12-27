package com.ascensionlib.arena;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.box.BoxWeb;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.signature.AceMoves;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.v1.Tunables;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Arena's page (native page {@code ascensionlib_arena}): the island as a menu, picking an Ace and a team, the gyms, and how a fight went. It only works while
 * the player stands in The Arena.
 */
final class ArenaWeb {
    record Note(boolean ok, String text) {}

    /** What the last fight brought; shown once. */
    record Result(String title, String line, String badge, String scene, String button, boolean won, boolean end) {}

    private static final class View {
        boolean league, asking;
        GymEditor editor;
        String gym = "";
        Result result;
        Note note;
    }

    private static final Map<UUID, View> VIEWS = new ConcurrentHashMap<>();
    static final Map<String, WebUi.PageHandler> HANDLERS = new ConcurrentHashMap<>();

    private ArenaWeb() {}

    static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VIEWS.remove(handler.getPlayer().getUUID()));
        on("ready", (p, v, o) -> {});
        on("league", (p, v, o) -> {
            v.league = true;
            v.result = null;
            if (run(p) == null) save(p.getUUID(), ArenaRun.start(Tunables.current().arena().hearts()));
        });
        on("home", (p, v, o) -> {
            v.league = false;
            v.result = null;
        });
        on("leave", (p, v, o) -> ArenaWorld.leave(p));
        on("mygym", (p, v, o) -> {
            v.league = false;
            v.result = null;
            v.editor = new GymEditor(p);
        });
        edit("tab", (p, e, o) -> e.tab(WebUi.str(o, "t", 16)));
        edit("page", (p, e, o) -> e.page(WebUi.str(o, "t", 16)));
        edit("spot", (p, e, o) -> e.spot(number(o, "n")));
        edit("style", (p, e, o) -> e.style(WebUi.str(o, "s", 16)));
        edit("layout", (p, e, o) -> e.layout(number(o, "n")));
        edit("paint", (p, e, o) -> e.paint(number(o, "n"), number(o, "c")));
        edit("put", (p, e, o) -> e.put(WebUi.str(o, "s", 16)));
        edit("everywhere", (p, e, o) -> e.everywhere());
        edit("emblem", (p, e, o) -> e.badge(WebUi.str(o, "s", 16)));
        edit("surprise", (p, e, o) -> e.surprise(ThreadLocalRandom.current()));
        edit("undo", (p, e, o) -> e.undo());
        edit("naming", (p, e, o) -> e.naming = !e.naming);
        edit("name", (p, e, o) -> {
            String refusal = e.name(WebUi.str(o, "s", 40));
            if (!refusal.isEmpty()) VIEWS.get(p.getUUID()).note = new Note(false, refusal);
        });
        edit("save", (p, e, o) -> {
            if (!e.save()) VIEWS.get(p.getUUID()).note = new Note(false, "That did not work. Try again.");
        });
        edit("stay", (p, e, o) -> { });
        // a look at it as a fight shows it: crowd, trainers and moving fire
        edit("look", (p, e, o) -> {
            if (!BattleStages.look(p, e.picture())) VIEWS.get(p.getUUID()).note = new Note(false, "That did not work. Try again.");
        });
        on("done", (p, v, o) -> {
            if (v.editor == null) return;
            if (v.editor.dirty() && !"1".equals(WebUi.str(o, "confirm", 1))) v.editor.leaving = true;
            else v.editor = null;
        });
        on("ace", (p, v, o) -> {
            var run = run(p);
            var mon = ArenaFight.owned(p, WebUi.id(o, "id"));
            if (run == null || mon == null || !choosingAce(p, run)) return;
            run.bring(mon.getUuid().toString(), species(mon), mon.getDisplayName(false).getString(), BoxWeb.sprite(mon));
            save(p.getUUID(), run);
        });
        on("other", (p, v, o) -> change(p, ArenaRun::anotherAce));
        on("draft", (p, v, o) -> { if (run(p) instanceof ArenaRun run && ArenaFight.owned(p, run.ace) != null) change(p, r -> r.draft(ThreadLocalRandom.current())); });
        on("build", (p, v, o) -> {
            var run = run(p);
            var mon = run == null || run.stage != ArenaRun.Stage.MOVE ? null : ArenaFight.owned(p, run.ace);
            if (mon == null) return;
            var known = AceMoves.of(p.getUUID(), mon);
            if (known == null || !known.real()) AceMoves.open(p, mon);
        });
        AceMoves.host(new AceMoves.Host() {
            @Override public String closed(ServerPlayer player, UUID pokemon) {
                var run = run(player);
                boolean now = ArenaWorld.here(player.level()) && run != null && run.stage == ArenaRun.Stage.MOVE && run.ace.equals(pokemon.toString());
                return now ? "" : "Pick this Pokemon as your Ace first.";
            }

            @Override public boolean settled(ServerPlayer player, UUID pokemon) {
                // with The Arena closed a player could not end the run
                if (!ArenaWorld.allowed(player)) return false;
                var run = run(player);
                return run != null && run.settled() && run.ace.equals(pokemon.toString());
            }

            @Override public com.cobblemon.mod.common.pokemon.Pokemon find(ServerPlayer player, UUID pokemon) { return ArenaFight.owned(player, pokemon.toString()); }

            @Override public void back(ServerPlayer player) { ArenaWeb.open(player); }
        });
        on("mark", (p, v, o) -> change(p, run -> run.mark(WebUi.str(o, "s", 32))));
        on("keep", (p, v, o) -> change(p, run -> run.keep(ThreadLocalRandom.current())));
        on("lead", (p, v, o) -> change(p, run -> run.lead(WebUi.str(o, "s", 32))));
        on("gym", (p, v, o) -> v.gym = WebUi.str(o, "g", 32));
        on("quit", (p, v, o) -> {
            if (!v.asking || !"1".equals(WebUi.str(o, "confirm", 1))) {
                v.asking = true;
                return;
            }
            v.asking = v.league = false;
            save(p.getUUID(), null);
        });
        on("again", (p, v, o) -> {
            var run = run(p);
            if (run == null || !run.finished()) return;
            v.result = null;
            save(p.getUUID(), ArenaRun.start(Tunables.current().arena().hearts()));
        });
        on("fight", (p, v, o) -> {
            var run = run(p);
            var gym = Gym.of(WebUi.str(o, "g", 32));
            if (run == null || gym == null || run.stage != ArenaRun.Stage.GYMS) return;
            String refusal = ArenaFight.begin(p, run, gym);
            if (!refusal.isEmpty()) say(p, false, refusal);
        });
    }

    /** A small number, which the page sends as text when it is the same for every press of a button; -1 for anything else. */
    private static int number(JsonObject o, String key) {
        String text = WebUi.str(o, key, 2);
        return text.matches("\\d{1,2}") ? Integer.parseInt(text) : -1;
    }

    private interface Edit { void run(ServerPlayer player, GymEditor editor, JsonObject message); }

    private static void edit(String name, Edit edit) {
        on(name, (p, v, o) -> {
            if (v.editor == null) return;
            v.editor.leaving = false;
            edit.run(p, v.editor, o);
        });
    }

    private interface Action { void run(ServerPlayer player, View view, JsonObject message); }

    private static void on(String name, Action action) {
        WebUi.PageHandler handler = (player, o) -> {
            if (!RateLimit.allow(player.getUUID(), "arena", 30, 15) || !ArenaWorld.here(player.level()) || ArenaFight.of(player.getUUID()) != null) return;
            var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View());
            if (!name.equals("ready")) view.note = null;
            if (!name.equals("quit")) view.asking = false;
            action.run(player, view, o);
            if (!name.equals("build") && ArenaWorld.here(player.level()) && ArenaFight.of(player.getUUID()) == null) WebUi.emit(player, "arenaView", page(player, view));
        };
        HANDLERS.put("ascension_arena_" + name, handler);
        WebUi.listen("ascension_arena_" + name, handler);
    }

    static boolean open(ServerPlayer player) {
        if (!ArenaWorld.here(player.level())) return false;
        return WebUi.open(player, "arena.html", "arena", ArenaWeb::open);
    }

    /** A word to the player on the page, or in chat when they are not in The Arena any more. */
    static void say(ServerPlayer player, boolean ok, String text) {
        VIEWS.computeIfAbsent(player.getUUID(), k -> new View()).note = new Note(ok, text);
        if (!open(player)) player.sendSystemMessage(Component.literal(text).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    /** The fight is over and saved. */
    static void result(ServerPlayer player, Gym gym, boolean won, boolean lost) {
        var run = run(player);
        if (run == null) return;
        if (!won && !lost) {
            say(player, true, "Nobody won. You keep your hearts.");
            return;
        }
        String scene = gym.place().name().toLowerCase(java.util.Locale.ROOT);
        Result result;
        if (run.stage == ArenaRun.Stage.WON) result = new Result("You won the League!", "All " + Gym.ALL.size() + " badges are yours", gym.badge(), scene, "New run", true, true);
        else if (won) result = new Result(gym.name() + " Badge", "You beat " + gym.leader(), gym.badge(), scene, "Next gym", true, false);
        else if (run.stage == ArenaRun.Stage.OVER) result = new Result("Run over", gym.leader() + " won. You got " + run.beaten.size() + " of " + Gym.ALL.size() + " badges", "", scene, "New run", false, true);
        else result = new Result("You lost a heart", gym.leader() + " won this one", "", scene, "Try again", false, false);
        var view = VIEWS.computeIfAbsent(player.getUUID(), k -> new View());
        view.league = true;
        view.editor = null;
        view.result = result;
        if (won) view.gym = "";
        if (!open(player)) player.sendSystemMessage(Component.literal(result.title + ". " + result.line + ".").withStyle(won ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    // ------------------------------------------------------------------ the run
    static ArenaRun run(ServerPlayer player) { return run(player.getUUID()); }

    static ArenaRun run(UUID player) { return AscensionApi.store().flatMap(store -> store.arenaPlayer(player)).map(row -> ArenaRun.load(row.run())).orElse(null); }

    static void save(UUID player, ArenaRun run) { AscensionApi.store().ifPresent(store -> store.arenaRun(player, run == null ? "" : run.save())); }

    private static void change(ServerPlayer player, java.util.function.Consumer<ArenaRun> change) {
        var run = run(player);
        if (run == null) return;
        change.accept(run);
        save(player.getUUID(), run);
    }

    /** Before the draft, and again whenever the Ace was traded, released or fused away. */
    private static boolean choosingAce(ServerPlayer player, ArenaRun run) {
        return run.stage == ArenaRun.Stage.ACE || !run.finished() && ArenaFight.owned(player, run.ace) == null;
    }

    private static String species(com.cobblemon.mod.common.pokemon.Pokemon mon) { return mon.getSpecies().getResourceIdentifier().getPath(); }

    // ------------------------------------------------------------------ what the page shows
    record Kind(String icon, String word) {}
    record Mon(String id, String sprite, String name, int level) {}
    record Card(String id, String sprite, String name, List<Kind> types, String word, String rarity, List<Kind> moves, boolean on) {}
    /** {@code kind}: ace, kept, fresh (marked just now) or none. */
    record Slot(String id, String sprite, String name, String kind, boolean lead) {}
    record GymCard(String id, String name, String leader, String face, String badge, String scene, String place, String leads, String line, String type, String aceSprite, String aceName, boolean won, boolean on, AceMoves.Shown move) {}
    record Page(String at, int hearts, List<Boolean> lives, boolean started, String button, Slot ace, int badges, List<GymCard> gyms, GymCard gym, List<Mon> party, List<Card> cards, int pack,
                List<String> packs, int keeps, int marked, List<Slot> slots, Result result, boolean asking, Note note, AceMoves.Shown move, GymEditor.Shown my) {}

    private static String name(String species) {
        var found = PokemonSpecies.INSTANCE.getByName(species);
        return found == null ? species : found.getTranslatedName().getString();
    }

    private static String sprite(String species) { return "s:" + species + ":0"; }

    private static String capital(String word) { return Character.toUpperCase(word.charAt(0)) + word.substring(1); }

    private static Card card(String species, boolean on) {
        var lent = LentPokemon.of(species);
        var moves = lent.moves().stream().map(Moves::getByName).filter(java.util.Objects::nonNull)
                .map(move -> new Kind(move.getElementalType().getName().toLowerCase(java.util.Locale.ROOT), move.getDisplayName().getString())).toList();
        return new Card(species, sprite(species), name(species), lent.types().stream().map(type -> new Kind(type, capital(type))).toList(), lent.word(), lent.rarity(), moves, on);
    }

    private static GymCard gym(Gym gym, ArenaRun run, boolean on) {
        return new GymCard(gym.id(), gym.name(), gym.leader(), gym.leader().toLowerCase(java.util.Locale.ROOT), gym.badge(), gym.place().name().toLowerCase(java.util.Locale.ROOT), gym.place().word, gym.leads().word, gym.leads().line,
                gym.type(), sprite(gym.ace()), name(gym.ace()), run != null && run.beaten.contains(gym.id()), on, AceMoves.of(gym.move().name()));
    }

    static Page page(ServerPlayer player, View view) {
        var run = run(player);
        boolean pickAce = run != null && choosingAce(player, run);
        if (run == null) view.league = false;
        String at = view.editor != null ? "mygym" : view.result != null ? "result" : !view.league ? "home" : pickAce ? "ace" : switch (run.stage) {
            case ACE -> "ace";
            case MOVE -> "move";
            case DRAFT -> "draft";
            case GYMS -> "gyms";
            case WON, OVER -> "over";
        };
        int most = run == null ? Tunables.current().arena().hearts() : run.mostHearts, left = run == null ? most : run.hearts;
        var lives = IntStream.range(0, most).mapToObj(i -> i < left).toList();
        String wanted = view.gym;
        var shown = Gym.ALL.stream().filter(gym -> gym.id().equals(wanted)).findFirst()
                .or(() -> Gym.ALL.stream().filter(gym -> run == null || !run.beaten.contains(gym.id())).findFirst()).orElse(Gym.ALL.getFirst());
        var gyms = Gym.ALL.stream().map(gym -> gym(gym, run, gym == shown)).toList();
        String button = run == null || run.finished() ? "New run" : "Continue run";

        var ace = run == null || run.ace.isEmpty() ? null : new Slot(ArenaRun.ACE, run.aceSprite, run.aceName, "ace", run.lead.equals(ArenaRun.ACE));
        var own = at.equals("move") ? ArenaFight.owned(player, run.ace) : null;
        var move = own == null ? null : AceMoves.of(player.getUUID(), own);
        var party = new ArrayList<Mon>();
        if (at.equals("ace")) for (var mon : Cobblemon.INSTANCE.getStorage().getParty(player))
            if (mon != null) party.add(new Mon(mon.getUuid().toString(), BoxWeb.sprite(mon), mon.getDisplayName(false).getString(), mon.getLevel()));

        var cards = new ArrayList<Card>();
        var slots = new ArrayList<Slot>();
        var packs = new ArrayList<String>();
        if (run != null) {
            for (String species : run.cards) cards.add(card(species, run.marked.contains(species)));
            slots.add(ace == null ? new Slot("", "", "", "none", false) : ace);
            for (String species : run.team) slots.add(new Slot(species, sprite(species), name(species), "kept", run.lead.equals(species)));
            for (String species : run.marked) slots.add(new Slot(species, sprite(species), name(species), "fresh", false));
            while (slots.size() < 6) slots.add(new Slot("", "", "", "none", false));
            for (int i = 0; i < ArenaRun.KEEP.size(); i++) packs.add(i < run.pack ? "done" : i == run.pack ? "now" : "later");
        }
        return new Page(at, left, lives, run != null && !run.finished(), button, ace, run == null ? 0 : run.beaten.size(), gyms, gym(shown, run, true), party, cards, run == null ? 0 : run.pack + 1, packs,
                run == null ? 0 : run.keeps(), run == null ? 0 : run.marked.size(), slots, view.result, view.asking, view.note, move, view.editor == null ? null : view.editor.shown());
    }

    static Page page(ServerPlayer player) { return page(player, VIEWS.computeIfAbsent(player.getUUID(), k -> new View())); }
}
