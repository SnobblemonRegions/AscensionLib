package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.signature.lua.Script;
import com.ascensionlib.signature.lua.Timeline;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.domain.v1.SignatureNames;
import com.cobbleascend.store.ProgressionStore.SignatureMove;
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
 * came with the game, and keeps each one to the Pokemon it was made for.
 *
 * <p>In battles between players, for a Pokemon it does not belong to, and when staff took it down, a signature move is swapped for the move it replaced. The
 * swap lasts only while the battle packs its teams, which is one call on the server thread; the Pokemon itself always keeps its move.
 */
public final class SignatureBook {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Signature");

    /** One registered move. The scripts are worked out when first needed, away from the server thread, and kept. */
    static final class Entry {
        final SignatureMove row;
        final SignatureMoves.Spec spec;
        final MoveTemplate template;
        private CompletableFuture<Script.Result> hit, miss;

        Entry(SignatureMove row, SignatureMoves.Spec spec) { this.row = row; this.spec = spec; this.template = template(row, spec); }

        String id() { return SignatureNames.id(row.name()); }

        synchronized CompletableFuture<Script.Result> timeline(boolean missed) {
            if (missed) return miss == null ? miss = run(row.script(), true) : miss;
            return hit == null ? hit = run(row.script(), false) : hit;
        }
    }

    private static final Map<UUID, Entry> BY_POKEMON = new HashMap<>();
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
        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.HIGHEST, event -> { giveBack(); });
    }

    private static void open(MinecraftServer server) {
        BY_POKEMON.clear();
        BY_MOVE.clear();
        run(GameCatalog::load);
        AscensionApi.store().ifPresent(store -> {
            for (var row : store.signatureMoves()) {
                var spec = SignatureMoves.Spec.decode(row.spec());
                if (spec == null || !SignatureNames.valid(row.name())) LOG.error("The signature move {} of {} could not be read and is left out", row.name(), row.pokemonId());
                else index(row, spec);
            }
        });
        registerAll(server);
    }

    private static void close() {
        BY_POKEMON.clear();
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

    private static Entry index(SignatureMove row, SignatureMoves.Spec spec) {
        var entry = new Entry(row, spec);
        var old = BY_POKEMON.put(row.pokemonId(), entry);
        if (old != null && !old.id().equals(entry.id())) BY_MOVE.remove(old.id());
        BY_MOVE.put(entry.id(), entry);
        return entry;
    }

    static MoveTemplate template(SignatureMove row, SignatureMoves.Spec s) {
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

    static Entry of(UUID pokemon) { return BY_POKEMON.get(pokemon); }
    static Entry named(String name) { return BY_MOVE.get(SignatureNames.id(name)); }
    static List<Entry> all() { return List.copyOf(BY_POKEMON.values()); }

    /** Whether another Pokemon has not taken the name. Official moves are never in the lists of names, but a data pack may add one. */
    static boolean free(String name, UUID pokemon) {
        var entry = named(name);
        return entry == null ? Moves.getByName(SignatureNames.id(name)) == null || of(pokemon) != null && of(pokemon).row.name().equals(name) : entry.row.pokemonId().equals(pokemon);
    }

    /**
     * Saves a checked design and puts it on the Pokemon, in the slot given; the move it replaces goes to the Pokemon's other known moves. Changing a
     * signature keeps its slot and the share of PP left, so editing is no way to refill it. False when the name was taken meanwhile.
     */
    static boolean save(MinecraftServer server, UUID author, Pokemon pokemon, String name, SignatureMoves.Spec spec, String script, int slot) {
        var store = AscensionApi.store().orElseThrow();
        var old = of(pokemon.getUuid());
        var set = pokemon.getMoveSet();
        int at = old == null ? -1 : slotOf(set, old.id());
        boolean benched = old != null && at < 0;
        if (at < 0 && !benched) at = Math.clamp(slot, 0, 3);
        var before = at < 0 ? null : set.get(at);
        String replaced = old != null ? old.row.replaced() : before == null ? "" : before.getName();
        var row = store.saveSignature(pokemon.getUuid(), author, name, spec.encode(), script, replaced).orElse(null);
        if (row == null) return false;
        var entry = index(row, spec);
        register(server, List.of(entry));
        if (benched) {
            pokemon.getBenchedMoves().remove(old.template);
            pokemon.getBenchedMoves().add(new BenchedMove(entry.template, 0));
        } else {
            double left = before == null || before.getMaxPp() == 0 ? 1 : (double) before.getCurrentPp() / before.getMaxPp();
            if (old == null && before != null) pokemon.getBenchedMoves().add(new BenchedMove(before.getTemplate(), before.getRaisedPpStages()));
            set.setMove(at, entry.template.create((int) Math.floor(entry.template.getPp() * Math.min(1, left)), 0));
        }
        return true;
    }

    /** Takes the signature off the Pokemon for good; the move it replaced comes back. */
    static void remove(Pokemon pokemon) {
        var entry = BY_POKEMON.remove(pokemon.getUuid());
        if (entry == null) return;
        AscensionApi.store().orElseThrow().deleteSignature(pokemon.getUuid());
        BY_MOVE.remove(entry.id());
        pokemon.getBenchedMoves().remove(entry.template);
        int at = slotOf(pokemon.getMoveSet(), entry.id());
        if (at < 0) return;
        var now = pokemon.getMoveSet().get(at);
        double left = now.getMaxPp() == 0 ? 0 : Math.min(1, (double) now.getCurrentPp() / now.getMaxPp());
        var back = Moves.getByName(entry.row.replaced());
        if (back != null) pokemon.getBenchedMoves().remove(back);
        // known already in another slot: leave this one empty rather than have it twice
        boolean twice = back != null && slotOf(pokemon.getMoveSet(), back.getName()) >= 0;
        pokemon.getMoveSet().setMove(at, back == null || twice ? null : back.create((int) (back.getPp() * left), 0));
    }

    static void disable(UUID pokemon, boolean off) {
        var entry = BY_POKEMON.get(pokemon);
        if (entry == null) return;
        AscensionApi.store().orElseThrow().disableSignature(pokemon, off);
        var r = entry.row;
        index(new SignatureMove(r.pokemonId(), r.authorId(), r.name(), r.num(), r.spec(), r.script(), r.replaced(), off), entry.spec);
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
                if (entry == null || !pvp && !entry.row.disabled() && entry.row.pokemonId().equals(mon.getOriginalPokemon().getUuid())) continue;
                Move stand = standIn(set, entry, move);
                int slot = i;
                quietly(set, () -> set.setMove(slot, stand));
                GIVE_BACK.add(() -> quietly(set, () -> { if (set.get(slot) == stand) set.setMove(slot, move); }));
            }
        }
    }

    /** The replaced move with the same share of PP left; Tackle when that is gone or known already, so a team is never left without a move. */
    private static Move standIn(MoveSet set, Entry entry, Move move) {
        var back = Moves.getByName(entry.row.replaced());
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
