package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.signature.lua.Script;
import com.ascensionlib.signature.lua.Timeline;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.domain.v1.SignatureNames;
import com.cobbleascend.store.ProgressionStore.CustomMove;
import com.cobbleascend.store.ProgressionStore.MoveChange;
import com.cobbleascend.domain.v1.Tunables;
import com.bedrockk.molang.runtime.MoParams;
import com.bedrockk.molang.runtime.value.MoValue;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.moves.BenchedMove;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveSet;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectContext;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.ActionEffects;
import com.cobblemon.mod.common.api.moves.animations.TargetsProvider;
import com.cobblemon.mod.common.api.moves.animations.UsersProvider;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.molang.SingleExpression;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.runner.ShowdownService;
import com.cobblemon.mod.common.net.messages.client.data.MovesRegistrySyncPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlin.Unit;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Every signature move on the server (docs/SIGNATURE-MOVES.md): puts them into Cobblemon's move list, the battle simulator and the action effects as if they
 * came with the game, and puts them on Pokemon: the one a move was designed on, and any that learns it from its TM ({@link CustomTms}).
 *
 * <p>In battles between players, and when staff took it down, a signature move is swapped for the move it replaced. The
 * swap lasts only while the battle packs its teams, which is one call on the server thread; the Pokemon itself always keeps its move.
 */
public final class SignatureBook {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Signature");

    /** One registered move. The scripts are worked out when first needed, away from the server thread, and kept. */
    static final class Entry {
        final CustomMove row;
        final SignatureMoves.Spec spec;
        final MoveTemplate template;
        private CompletableFuture<Script.Result> hit, miss;

        /** The Pokemon a move for The Arena is for; null for every other move. */
        final UUID ace;
        /** A gym leader's ({@link AceMoves}). */
        final boolean house;

        Entry(CustomMove row, SignatureMoves.Spec spec) { this(row, spec, null, false); }

        Entry(CustomMove row, SignatureMoves.Spec spec, UUID ace, boolean house) {
            this.row = row;
            this.spec = spec;
            this.ace = ace;
            this.house = house;
            this.template = template(row, spec);
        }

        /** A player's signature move, to be learned from TMs; not one that only The Arena knows. */
        boolean real() { return ace == null && !house; }

        String id() { return SignatureNames.id(row.name()); }

        synchronized CompletableFuture<Script.Result> timeline(boolean missed) {
            if (missed) return miss == null ? miss = run(row.script(), true) : miss;
            return hit == null ? hit = run(row.script(), false) : hit;
        }
    }

    /** By the Pokemon each was designed on, as long as that one still knows it. */
    private static final Map<UUID, Entry> BY_ORIGIN = new HashMap<>();
    /** Moves for The Arena, by the Pokemon each is for. */
    private static final Map<UUID, Entry> BY_ACE = new HashMap<>();
    private static final Map<Integer, Entry> BY_NUM = new java.util.TreeMap<>();
    private static final Map<String, Entry> BY_MOVE = new HashMap<>();
    private static ExecutorService worker;
    /** Moves put aside while a battle starts, to give back. */
    private static final List<Runnable> GIVE_BACK = new ArrayList<>();

    private SignatureBook() {}

    static void register() {
        // before a player can join; the store is open since SERVER_STARTING
        ServerLifecycleEvents.SERVER_STARTED.register(SignatureBook::open);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> { if (success) registerAll(server); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> close());
        ServerTickEvents.END_SERVER_TICK.register(server -> { giveBack(); SignatureStage.tick(server); });
        // last, so another mod's refusal of the battle comes first
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.LOWEST, event -> { if (!event.isCanceled()) putAside(event.getBattle()); });
        CustomTms.register();
        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.HIGHEST, event -> { giveBack(); });
    }

    private static void open(MinecraftServer server) {
        BY_ORIGIN.clear();
        BY_NUM.clear();
        BY_ACE.clear();
        BY_MOVE.clear();
        run(GameCatalog::load);
        for (var leader : AceMoves.house()) index(leader);
        AscensionApi.store().ifPresent(store -> {
            for (var row : store.customMoves()) {
                var spec = SignatureMoves.Spec.decode(row.spec());
                if (spec == null || !SignatureNames.valid(row.name())) LOG.error("The signature move {} of {} could not be read and is left out", row.name(), row.authorId());
                else index(new Entry(row, spec));
            }
            for (var made : store.arenaMoves()) {
                var spec = SignatureMoves.Spec.decode(made.move().spec());
                if (spec == null || !SignatureNames.valid(made.move().name())) LOG.error("The Arena move {} of {} could not be read and is left out", made.move().name(), made.move().authorId());
                else index(new Entry(made.move(), spec, made.pokemonId(), false));
            }
        });
        registerAll(server);
    }

    private static void close() {
        BY_ORIGIN.clear();
        BY_NUM.clear();
        BY_ACE.clear();
        BY_MOVE.clear();
        GIVE_BACK.clear();
        SignatureStage.clear();
        synchronized (SignatureBook.class) {
            if (worker != null) worker.shutdownNow();
            worker = null;
        }
    }

    // ---- scripts, away from the server thread ---------------------------------------------------------------------------------------------------

    static synchronized void run(Runnable task) {
        if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
            // room for the compiler on deeply nested scripts; past it the sandbox reports an error
            var t = new Thread(null, r, "AscensionLib signature scripts", 4L << 20);
            t.setDaemon(true);
            return t;
        });
        worker.execute(task);
    }

    /** Never fails: a problem is in the result. The seed is the script's own, so a move looks the same each time. */
    static CompletableFuture<Script.Result> run(String script, boolean missed) {
        var out = new CompletableFuture<Script.Result>();
        run(() -> {
            try {
                out.complete(Script.run(script, GameCatalog.get(), missed, script.hashCode()));
            } catch (Throwable failure) {
                out.complete(new Script.Result(null, "The script could not be run.", 0));
                LOG.error("An animation script failed outside its own rules", failure);
            }
        });
        return out;
    }

    // ---- the registries -------------------------------------------------------------------------------------------------------------------------

    /** Puts a move, new or changed, into the lists in place of what they had under its number. */
    private static Entry index(CustomMove row, SignatureMoves.Spec spec) { return index(new Entry(row, spec)); }

    private static Entry index(Entry entry) {
        var row = entry.row;
        forget(row.num());
        BY_NUM.put(row.num(), entry);
        BY_MOVE.put(entry.id(), entry);
        if (row.pokemonId() != null) BY_ORIGIN.put(row.pokemonId(), entry);
        if (entry.ace != null) BY_ACE.put(entry.ace, entry);
        return entry;
    }

    private static void forget(int num) {
        var old = BY_NUM.remove(num);
        if (old == null) return;
        BY_MOVE.remove(old.id(), old);
        if (old.ace != null) BY_ACE.remove(old.ace, old);
        if (old.row.pokemonId() != null) BY_ORIGIN.remove(old.row.pokemonId(), old);
    }

    static MoveTemplate template(CustomMove row, SignatureMoves.Spec s) {
        boolean self = SignatureMoves.targetsSelf(s);
        var category = switch (s.kind()) {
            case PHYSICAL -> DamageCategories.INSTANCE.getPHYSICAL();
            case SPECIAL -> DamageCategories.INSTANCE.getSPECIAL();
            case STATUS -> DamageCategories.INSTANCE.getSTATUS();
        };
        return new MoveTemplate(SignatureNames.id(row.name()), row.num(), ElementalTypes.getOrException(s.type()), category, s.power(), self ? MoveTarget.self : MoveTarget.normal,
                self ? -1 : s.accuracy(), s.pp(), s.priority(), s.extras().contains(SignatureMoves.Extra.CRIT) ? 2 : 1, SignatureMoves.chances(s), 1f);
    }

    /** Puts every signature move back after Cobblemon loaded its own moves, which empties the lists. */
    private static void registerAll(MinecraftServer server) {
        if (BY_MOVE.isEmpty()) return;
        register(server, List.copyOf(BY_MOVE.values()));
        LOG.info("Registered {} signature moves", BY_MOVE.size());
    }

    private static void register(MinecraftServer server, List<Entry> entries) {
        var js = new HashMap<String, String>();
        for (var e : entries) {
            js.put(e.id(), SignatureMoves.simulator(e.spec, e.row.name(), e.row.num()));
            ActionEffects.INSTANCE.getActionEffects().put(effectId(e.id()), new ActionEffectTimeline(List.of(new Animation(e.id())), new SingleExpression(new com.bedrockk.molang.ast.NumberExpression(1.0))));
        }
        var templates = entries.stream().map(e -> e.template).toList();
        Moves.INSTANCE.receiveSyncPacket$common(templates);
        ShowdownService.Companion.getService().sendRegistryData(js, "move");
        for (var player : server.getPlayerList().getPlayers()) new MovesRegistrySyncPacket(templates).sendToPlayer(player);
    }

    private static ResourceLocation effectId(String move) { return ResourceLocation.fromNamespaceAndPath("cobblemon", move); }

    /** The one keyframe of a signature move's action effect: finds the two Pokemon and plays the author's animation; the battle goes on when the hit lands. */
    private record Animation(String move) implements ActionEffectKeyframe {
        @Override public CompletableFuture<Unit> play(ActionEffectContext context) {
            var done = new CompletableFuture<Unit>();
            var entry = BY_MOVE.get(move);
            var user = context.getProviders().stream().filter(UsersProvider.class::isInstance).flatMap(p -> ((UsersProvider) p).getEntities().stream()).findFirst().orElse(null);
            var target = context.getProviders().stream().filter(TargetsProvider.class::isInstance).flatMap(p -> ((TargetsProvider) p).getEntities().stream()).findFirst().orElse(user);
            var server = user == null ? null : user.getServer();
            if (entry == null || server == null) return CompletableFuture.completedFuture(Unit.INSTANCE);
            boolean missed = missed(context);
            entry.timeline(missed).thenAccept(result -> server.execute(() -> {
                if (result.ok() && !user.isRemoved()) SignatureStage.play(user, target, result.timeline(), () -> done.complete(Unit.INSTANCE));
                else done.complete(Unit.INSTANCE);
            }));
            return done;
        }

        private static boolean missed(ActionEffectContext context) {
            try {
                var env = context.getRuntime().getEnvironment();
                var ask = env.query.getFunctions().get("missed");
                return ask != null && ask.apply(new MoParams(env, List.of())) instanceof MoValue v && v.asDouble() != 0;
            } catch (RuntimeException unknown) {
                return false;
            }
        }
    }

    // ---- on Pokemon -----------------------------------------------------------------------------------------------------------------------------

    static Entry named(String name) { return BY_MOVE.get(SignatureNames.id(name)); }
    static Entry byId(String move) { return BY_MOVE.get(move); }
    static Entry numbered(int num) { return BY_NUM.get(num); }
    /** Every player's move, those for The Arena too. */
    static List<Entry> all() { return BY_NUM.values().stream().filter(e -> !e.house).toList(); }

    /** The move this player made for this Pokemon in The Arena; null for none. */
    static Entry arena(UUID player, Pokemon pokemon) {
        var entry = BY_ACE.get(pokemon.getUuid());
        return entry != null && entry.row.authorId().equals(player) ? entry : null;
    }

    /** The one that would go to make room for another Arena move of this player: the oldest, once they have {@link AceMoves#MOST}. Null while there is room. */
    static Entry crowdedOut(UUID player, Pokemon pokemon) {
        if (arena(player, pokemon) != null) return null;
        var mine = BY_NUM.values().stream().filter(e -> e.ace != null && e.row.authorId().equals(player)).toList();
        return mine.size() < AceMoves.MOST ? null : mine.getFirst();
    }

    /** Records a checked design as this Pokemon's move for The Arena. The Pokemon itself learns nothing. False when the name was taken meanwhile. */
    static boolean saveArena(MinecraftServer server, UUID author, Pokemon pokemon, String name, SignatureMoves.Spec spec, String script, int slot) {
        var store = AscensionApi.store().orElseThrow();
        var out = crowdedOut(author, pokemon);
        var before = pokemon.getMoveSet().get(Math.clamp(slot, 0, 3));
        var made = store.saveArenaMove(author, pokemon.getUuid(), name, spec.encode(), script, before == null ? "" : before.getName()).orElse(null);
        if (made == null) return false;
        if (out != null && store.dropArenaMove(out.row.num())) forget(out.row.num());
        register(server, List.of(index(new Entry(made.move(), spec, made.pokemonId(), false))));
        return true;
    }

    /** The custom move this Pokemon knows, in a slot or not; null for none. It never knows two. */
    static Entry known(Pokemon pokemon) {
        for (var move : pokemon.getMoveSet()) { var e = move == null ? null : BY_MOVE.get(move.getName()); if (e != null) return e; }
        for (var move : pokemon.getBenchedMoves()) { var e = BY_MOVE.get(move.getMoveTemplate().getName()); if (e != null) return e; }
        return null;
    }

    /** The move this player designed on this Pokemon and may change there; null for none. */
    static Entry own(UUID author, Pokemon pokemon) {
        var entry = BY_ORIGIN.get(pokemon.getUuid());
        return entry != null && entry.row.authorId().equals(author) && entry == known(pokemon) ? entry : null;
    }

    /** Whether no other move has the name. Official moves are never in the lists of names, but a data pack may add one. */
    static boolean free(String name, Entry except) {
        var entry = named(name);
        return entry == null ? Moves.getByName(SignatureNames.id(name)) == null : entry == except;
    }

    static boolean needsDisc(UUID author) {
        var count = AscensionApi.store().orElseThrow().customMoveCount(author);
        return count.made() >= Tunables.current().customMoves().freeMoves() + count.discs();
    }

    /**
     * Records a checked design and puts it on the Pokemon. A new one goes in the slot given (or where another custom move was) and the move there goes to the
     * Pokemon's other known moves; a changed one keeps its slot and its share of PP, so editing is no way to refill it. False when the name was taken
     * meanwhile. A {@link com.cobbleascend.domain.v1.CraftException} when it takes a Master Disc and there is none.
     */
    static boolean save(MinecraftServer server, UUID author, Pokemon pokemon, String name, SignatureMoves.Spec spec, String script, int slot) {
        var store = AscensionApi.store().orElseThrow();
        var own = own(author, pokemon);
        if (own != null) {
            var row = store.changeCustomMove(own.row.num(), name, spec.encode(), script).orElse(null);
            if (row == null) return false;
            var entry = index(row, SignatureMoves.Spec.decode(row.spec()));
            register(server, List.of(entry));
            swap(pokemon, own, entry);
            return true;
        }
        var other = known(pokemon);
        var stale = BY_ORIGIN.get(pokemon.getUuid());                  // designed here once, by another owner or before a TM took its place
        if (stale != null) changed(stale, MoveChange.PARK);
        int at = other == null ? Math.clamp(slot, 0, 3) : slotOf(pokemon.getMoveSet(), other.id());
        var before = at < 0 ? null : pokemon.getMoveSet().get(at);
        String replaced = other != null ? substitute(pokemon) : before == null ? "" : before.getName();
        var row = store.createCustomMove(UUID.randomUUID(), author, pokemon.getUuid(), name, spec.encode(), script, replaced, Tunables.current().customMoves().freeMoves()).orElse(null);
        if (row == null) return false;
        var arena = BY_ACE.get(pokemon.getUuid());                     // the store turned it into this one
        if (arena != null) forget(arena.row.num());
        var entry = index(row, spec);
        register(server, List.of(entry));
        put(pokemon, entry, other, at);
        return true;
    }

    /** Teaches a move from its TM. The other custom move, if any, is gone from the Pokemon; it stays its author's. */
    static void teach(Pokemon pokemon, Entry entry) {
        var other = known(pokemon);
        var stale = BY_ORIGIN.get(pokemon.getUuid());
        if (stale != null && stale != entry) changed(stale, MoveChange.PARK);
        var set = pokemon.getMoveSet();
        int at = -1;
        if (other != null) at = slotOf(set, other.id());
        else for (int i = 0; i < 4 && at < 0; i++) if (set.get(i) == null) at = i;
        put(pokemon, entry, other, at);
        changed(entry, MoveChange.LEARN);
    }

    /** Into slot {@code at}, or among the other known moves when that is -1, in place of the custom move the Pokemon had or beside the move that was there. */
    private static void put(Pokemon pokemon, Entry entry, Entry other, int at) {
        if (other != null && swap(pokemon, other, entry)) return;
        if (at < 0) { pokemon.getBenchedMoves().add(new BenchedMove(entry.template, 0)); return; }
        var set = pokemon.getMoveSet();
        var before = set.get(at);
        if (before != null) pokemon.getBenchedMoves().add(new BenchedMove(before.getTemplate(), before.getRaisedPpStages()));
        set.setMove(at, entry.template.create((int) Math.floor(entry.template.getPp() * left(before)), 0));
    }

    /** One custom move for another where it stands, with its share of PP left. */
    private static boolean swap(Pokemon pokemon, Entry from, Entry to) {
        int at = slotOf(pokemon.getMoveSet(), from.id());
        if (at < 0) {
            pokemon.getBenchedMoves().remove(from.template);
            pokemon.getBenchedMoves().add(new BenchedMove(to.template, 0));
        } else pokemon.getMoveSet().setMove(at, to.template.create((int) Math.floor(to.template.getPp() * left(pokemon.getMoveSet().get(at))), 0));
        return true;
    }

    private static double left(Move move) { return move == null || move.getMaxPp() == 0 ? 1 : Math.min(1, (double) move.getCurrentPp() / move.getMaxPp()); }

    /** Takes the custom move off the Pokemon; the move it replaced comes back. When its author does this and nobody can have a TM of it, the move is gone; true when so. */
    static boolean remove(UUID who, Pokemon pokemon) {
        var entry = known(pokemon);
        if (entry == null) return false;
        boolean gone = false;
        String back = replacedOn(pokemon, entry);
        if (pokemon.getUuid().equals(entry.row.pokemonId())) {
            entry = changed(entry, MoveChange.PARK);
            gone = entry.row.authorId().equals(who) && drop(entry);
        }
        pokemon.getBenchedMoves().remove(entry.template);
        int at = slotOf(pokemon.getMoveSet(), entry.id());
        if (at < 0) return gone;
        double left = left(pokemon.getMoveSet().get(at));
        var move = Moves.getByName(back);
        if (move != null) pokemon.getBenchedMoves().remove(move);
        // known already in another slot: leave this one empty rather than have it twice
        boolean twice = move != null && slotOf(pokemon.getMoveSet(), move.getName()) >= 0;
        pokemon.getMoveSet().setMove(at, move == null || twice ? null : move.create((int) (move.getPp() * left), 0));
        return gone;
    }

    /** Deletes a move that is on no Pokemon and on no TM, which frees its author's place for another. False when it must stay. */
    static boolean drop(Entry entry) {
        if (entry.row.pokemonId() != null || !AscensionApi.store().orElseThrow().dropCustomMove(entry.row.num())) return false;
        forget(entry.row.num());
        return true;
    }

    /** Makes one change to a move in the store and here. */
    static Entry changed(Entry entry, MoveChange change) {
        if (entry.ace != null) {
            if (change != MoveChange.DISABLE && change != MoveChange.ENABLE) return entry;
            AscensionApi.store().orElseThrow().disableArenaMove(entry.row.num(), change == MoveChange.DISABLE);
            return AscensionApi.store().orElseThrow().arenaMoves().stream().filter(m -> m.move().num() == entry.row.num()).findFirst().map(m -> index(new Entry(m.move(), entry.spec, m.pokemonId(), false))).orElse(entry);
        }
        return AscensionApi.store().orElseThrow().customMove(entry.row.num(), change).map(row -> index(row, entry.spec)).orElse(entry);
    }

    /** What stands in for the custom move on this Pokemon: the move it replaced there, or one of its other known moves when a TM taught it. */
    static String replacedOn(Pokemon pokemon, Entry entry) {
        return pokemon.getUuid().equals(entry.row.pokemonId()) && !entry.row.replaced().isEmpty() ? entry.row.replaced() : substitute(pokemon);
    }

    /** The strongest move the Pokemon knows and does not have ready; Tackle when there is none. */
    private static String substitute(Pokemon pokemon) {
        MoveTemplate best = null;
        for (var benched : pokemon.getBenchedMoves()) {
            var t = benched.getMoveTemplate();
            if (!BY_MOVE.containsKey(t.getName()) && slotOf(pokemon.getMoveSet(), t.getName()) < 0 && (best == null || t.getPower() > best.getPower())) best = t;
        }
        return best == null ? "tackle" : best.getName();
    }

    static int slotOf(MoveSet set, String move) {
        for (int i = 0; i < 4; i++) {
            var m = set.get(i);
            if (m != null && m.getName().equals(move)) return i;
        }
        return -1;
    }

    // ---- where signatures are not allowed -------------------------------------------------------------------------------------------------------

    /** Swaps signature moves for the ones they replaced where they may not be used, until the teams are packed. */
    private static void putAside(PokemonBattle battle) {
        if (BY_MOVE.isEmpty()) return;
        boolean pvp = battle.isPvP();
        for (var actor : battle.getActors()) for (var mon : actor.getPokemonList()) {
            var set = mon.getEffectedPokemon().getMoveSet();
            for (int i = 0; i < 4; i++) {
                Move move = set.get(i);
                var entry = move == null ? null : BY_MOVE.get(move.getName());
                if (entry == null || !pvp && !entry.row.disabled()) continue;
                Move stand = standIn(set, replacedOn(mon.getEffectedPokemon(), entry), move);
                int slot = i;
                quietly(set, () -> set.setMove(slot, stand));
                GIVE_BACK.add(() -> quietly(set, () -> { if (set.get(slot) == stand) set.setMove(slot, move); }));
            }
        }
    }

    /** The replaced move with the same share of PP left; Tackle when that is gone or known already, so a team is never left without a move. */
    private static Move standIn(MoveSet set, String replaced, Move move) {
        var back = Moves.getByName(replaced);
        if (back == null || slotOf(set, back.getName()) >= 0 || BY_MOVE.containsKey(back.getName())) back = Moves.getByNameOrDummy("tackle");
        return back.create((int) Math.ceil(back.getPp() * Math.min(1.0, move.getMaxPp() == 0 ? 0 : (double) move.getCurrentPp() / move.getMaxPp())), 0);
    }

    private static void quietly(MoveSet set, Runnable change) {
        set.doWithoutEmitting(() -> { change.run(); return Unit.INSTANCE; });
    }

    private static void giveBack() {
        if (GIVE_BACK.isEmpty()) return;
        for (var one : GIVE_BACK) one.run();
        GIVE_BACK.clear();
    }
}
