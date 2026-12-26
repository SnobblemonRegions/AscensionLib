package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Miss;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import com.ascensionlib.scout.ScoutEncounters;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CharterUnique;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleFaintedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The runs that are under way, and what the game tells them: a ball thrown, a ball that rolled its result, a capture, a knockout. A run itself is
 * {@link ExpeditionRun}.
 *
 * <p>Threat model: a run is worth as many Pokemon as its Charter says, one prize, and one more at most; never items or
 * money, but for what its boss drops ({@link ExpeditionBoss}).
 * <ul>
 * <li>Two balls in the air for the last catch: a catch is reserved when a ball's result is rolled, not when it lands.</li>
 * <li>A Pokemon captured and also saved with its chunk (a crash), or left over from an old run: every wild carries its run's tag, and a tagged
 * entity whose run is not running is removed as it loads. Runs live in memory, so a restart ends them all.</li>
 * <li>Each wild is one Pokemon for its whole life. One that moves to another isle leaves its body: a loaded body goes at once and an unloaded one as
 * it loads, and a ball that still hits a body its wild has left cannot capture it.</li>
 * <li>Rerolling: nothing re-rolls a wild. A tier is raised once in a wild's life, whatever asks. The one rule that swaps wilds for others (the
 * Alchemist's vats) does so once to a floor, and keeps each one's level and tier.</li>
 * <li>Another player brought in by command: only the run's owner's balls can capture its wilds, and only the owner can use a site.</li>
 * <li>Cobblemon's own spawning and fishing would add Pokemon outside the limit, so neither happens in the atlas worlds.</li>
 * <li>Few Balls: a ball counts as it enters the world from the owner's hand, hit or miss, and only a counted ball can capture.</li>
 * <li>Skittish: a wild's turns add up over every battle it fights, so walking out and starting again does not reset them. A ball that misses it
 * outside battle is a turn too, or catching without a fight would cost nothing (in a battle the throw is already a turn).</li>
 * <li>Spooked: a knockout in battle and a ball that hits and fails both scare others; hitting a wild in the world scares nothing and pays
 * nothing.</li>
 * <li>Short Night: counted in server ticks from arrival, and it runs on while the player is offline. It stands still in a battle, where
 * nothing else of the run can be done, and a fall costs some of it.</li>
 * <li>Blind: asked where every Scouter is spent, so the command, the page and the battle cannot get round it.</li>
 * </ul>
 *
 * <p>Contracts, side finds, twists and map rules:
 * <ul>
 * <li>A second bonus catch: every find that gives one asks {@link ExpeditionRun#bonusCatch}, which gives it once to a run. The prize's own catch is
 * a single reservation, taken like any ball's.</li>
 * <li>Lighting a star without finishing: the star is lit by the server only when the prize was caught or knocked out, and once (one operation ID
 * per Charter). Leaving, the night ending, a flight of the prize or a restart leave it dark.</li>
 * <li>Setting the prize down early or twice: it joins the waiting wilds when the last step is done, and not again.</li>
 * <li>Using a site from afar, or many times: sites are used by standing on them, judged by the server's own position of the owner, not while
 * they ride, fight or spectate. There is no packet for it. A site that gives something works once.</li>
 * <li>Walking round a gate: Pokemon cannot be ridden here, wings, pearls and chorus do not work, and the fences on every isle are unseen barriers
 * ({@link AtlasIsland}). Whoever is carried is on the server's own entity along the server's own path.</li>
 * <li>Being locked out: what opens a gate is always on ground that is already open ({@link ExpeditionStages}), and the void leads back only to
 * an isle that standing bridges join to the camp, else to the camp itself.</li>
 * <li>Falling to skip ahead: the void gives back the isle last stood on, never one only flown past, and at the end they came in by.</li>
 * <li>A Charter given back after a restart and played twice: it comes back only while nothing was caught, dropped, finished or lost
 * ({@link ExpeditionRun#spend}), and every payment is one operation per Charter besides.</li>
 * <li>Dying: nothing on an isle costs a player what they carry, so a death puts them back like a fall. Leaving the world ends the run.</li>
 * <li>Reading ahead: the prize's name is sent letter by letter as it is earned, and where it is only once it is out or a clue has said so.</li>
 * <li>A rarity floor that makes the rarest odds likelier: the floor only raises a lower draw ({@code RankedProgression.rateWildWithFloor}).</li>
 * </ul>
 */
final class ExpeditionWilds {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    /** The terms of a Charter with no modifiers, which an operator's visit hunts under. */
    static final CharterRun PLAIN = new CharterRun(20, 5, 2, 0, 1, -1, 0, 0, 0, 0, false, null);

    /** By owner. */
    private static final Map<UUID, ExpeditionRun> RUNS = new HashMap<>();

    private ExpeditionWilds() {}

    static void register() {
        CobblemonEvents.POKEMON_ENTITY_SPAWN.subscribe((Consumer<SpawnEvent<PokemonEntity>>) event -> {
            if (AtlasIsland.isAtlas(event.getEntity().level())) event.cancel();
        });
        // last, so that nothing turns a refused capture back into one
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.subscribe(Priority.LOWEST,
                (Consumer<PokeBallCaptureCalculatedEvent>) ExpeditionWilds::rolled);
        CobblemonEvents.POKEMON_CAPTURED.subscribe((Consumer<PokemonCapturedEvent>) ExpeditionWilds::captured);
        CobblemonEvents.BATTLE_FAINTED.subscribe((Consumer<BattleFaintedEvent>) ExpeditionWilds::fainted);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof EmptyPokeBallEntity ball && ball.getOwner() instanceof ServerPlayer thrower) launched(thrower, ball);
            var tag = tagOf(entity);
            if (tag == null) return;
            var run = run(tag);
            if (run == null || run.gone.contains(entity.getUUID())) level.getServer().execute(entity::discard);
        });
        ExpeditionUniques.register();
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe((Consumer<BattleStartedEvent.Pre>) ExpeditionBoss::starting);
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> ExpeditionMechanics.ground(player));
        ScoutEncounters.wildTerms(new ScoutEncounters.WildTerms() {
            @Override public int cost(UUID player, UUID pokemon) {
                var run = RUNS.get(player);
                var wild = run == null ? null : wild(run, pokemon);
                return wild == null ? 1 : run.unscoutable.contains(wild.isle.region()) ? 0 : run.scouts.cost(pokemon);
            }

            @Override public void revealed(UUID player, UUID pokemon) {
                var run = RUNS.get(player);
                if (run != null && wild(run, pokemon) != null) run.scouts.revealed(pokemon);
            }
        });
    }

    /** An operator's visit: a hunt as a tier I Charter with no modifiers would be, and no star to light. */
    static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms) {
        start(player, where, ground, terms, 1, null, null, null, null, null);
    }

    /**
     * Begins a run for the player standing on their expedition, ending the one they had. {@code onCharted} lights the star the Charter was set in;
     * it runs once, when the prize is caught or beaten, and never otherwise. {@code onSpoils} pays what the run's boss drops, when it is beaten,
     * and {@code onBeaten} what each beaten wild may drop. {@code onSpent} hears, once, that the Charter cannot be given back any more.
     */
    static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms, int charterTier, Runnable onCharted, String starId,
                      Runnable onSpoils, IntConsumer onBeaten, Runnable onSpent) {
        start(player, where, ground, terms, charterTier, onCharted, starId, onSpoils, onBeaten, onSpent, null);
    }

    /** Begins a torn Charter's run: the Pokemon are the trip's own, and it pays by itself. */
    static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms, TornCharters.Trip trip) {
        start(player, where, ground, terms, 1, null, null, null, null, null, trip);
    }

    private static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms, int charterTier, Runnable onCharted, String starId,
                              Runnable onSpoils, IntConsumer onBeaten, Runnable onSpent, TornCharters.Trip trip) {
        end(player.getServer(), player.getUUID());
        var habitats = Habitats.of(where.type());
        if (habitats.isEmpty()) {
            LOG.error("No wild {} species to set on an expedition", where.type());
            return;
        }
        var run = new ExpeditionRun(player.getUUID(), where, ground, habitats, terms, charterTier, onCharted, starId, onSpoils, onBeaten, onSpent, trip);
        try {
            run.begin();
        } catch (RuntimeException failure) {                                           // nothing was hunted yet: whoever asked for it gives the Charter back
            run.scrap(player.getServer());
            throw failure;
        }
        RUNS.put(run.owner, run);
        try {
            run.greet(player);
        } catch (RuntimeException failure) {
            LOG.error("The words of welcome of slot {} failed; the hunt goes on", where.slot(), failure);
        }
        LOG.info("Expedition hunt for slot {}: {}, {}", where.slot(), run.state(), run.terms);
    }

    /** Ends the player's run, if any: its wilds go, and nothing more of it can be caught. */
    static void end(MinecraftServer server, UUID owner) {
        var run = RUNS.remove(owner);
        if (run == null) return;
        try {
            run.end(server);
        } catch (RuntimeException failure) {                                           // it is over all the same, and must not hold up what comes after
            LOG.error("The end of the expedition of slot {} was not clean", run.where.slot(), failure);
        }
    }

    /** Ends whatever run is on this slot's ground, which is about to be rebuilt. */
    static void endSlot(MinecraftServer server, int slot) {
        for (var run : List.copyOf(RUNS.values()))
            if (run.where.slot() == slot) end(server, run.owner);
    }

    static void forget() { RUNS.clear(); }

    static void tick(MinecraftServer server) {
        for (var run : List.copyOf(RUNS.values())) {
            var level = server.getLevel(run.dimension);
            if (level == null) continue;
            try {
                if (run.over == null) run.tick(level);
                if (run.over == null) continue;
            } catch (RuntimeException failure) {                                        // one broken run must not stop the server, nor the others
                LOG.error("The expedition of slot {} ({}) broke and was ended", run.where.slot(), run.state(), failure);
            }
            over(server, run);
        }
    }

    private static void over(MinecraftServer server, ExpeditionRun run) {
        var player = server.getPlayerList().getPlayer(run.owner);
        LOG.info("Expedition hunt for slot {}: {} after {} ticks", run.where.slot(), run.over == null ? "broke" : "ended early (" + run.over + ")", run.ticks);
        end(server, run.owner);
        if (player != null && player.level().dimension().equals(run.dimension)) AtlasIsland.home(player);     // nobody is left on isles whose bridges have stopped; someone already out on a legend's trip stays there
        if (player != null) player.sendSystemMessage(red(((run.over == null ? "" : run.over) + " The expedition is over.").trim()));
    }

    // ------------------------------------------------------------------------------------------------------------------ for the test command

    static ExpeditionRun of(UUID owner) { return RUNS.get(owner); }

    /** The player's run again, on the same ground, under other terms. False when they have none. */
    static boolean restart(ServerPlayer player, UnaryOperator<CharterRun> change) {
        var run = RUNS.get(player.getUUID());
        if (run == null || run.trip != null) return false;
        start(player, run.where, run.ground, change.apply(run.charter), run.charterTier, run.onCharted, run.starId, run.onSpoils, run.onBeaten, null);
        return true;
    }

    /** The player's run again, as a Charter set in this star would run it, lighting the star when the prize falls. */
    static boolean restartCharting(ServerPlayer player, String star) {
        var run = RUNS.get(player.getUUID());
        if (run == null || run.trip != null) return false;
        var owner = player.getUUID();
        start(player, run.where, run.ground, run.charter, run.charterTier, () -> AscensionApi.store().ifPresent(store ->
                store.chartAtlasStar(UUID.nameUUIDFromBytes(("test-chart|" + owner + "|" + star).getBytes(StandardCharsets.UTF_8)), owner, star, run.where.type())), star, run.onSpoils, run.onBeaten, null);
        return true;
    }

    static String state(UUID owner) {
        var run = RUNS.get(owner);
        return run == null ? "no run" : run.state();
    }

    // ------------------------------------------------------------------------------------------------------------------ what the game tells

    /** Why this player, on their expedition, may not throw another ball, or null when they may. */
    static Component refusal(ServerPlayer player) {
        var run = RUNS.get(player.getUUID());
        if (run == null || !run.dimension.equals(player.level().dimension())) return null;
        if (run.catches.spent() && !run.prizeOpen()) return red(run.trip != null ? run.trip.kind.prizeOnly && run.trip.left > 0 ? "Only the " + run.quest.contract.prize + " can be kept here." : "You have kept your one Pokemon from here." : "You have no catches left on this Charter.");
        return run.throwsAllowed.spent() ? red("You have no throws left on this Charter.") : null;
    }

    private static Component red(String text) { return Component.literal(text).withStyle(ChatFormatting.RED); }

    /** A ball has left a hunter's hand. */
    private static void launched(ServerPlayer thrower, EmptyPokeBallEntity ball) {
        var run = RUNS.get(thrower.getUUID());
        if (run == null || !run.dimension.equals(ball.level().dimension()) || !run.throwsAllowed.launch(ball.getUUID())) return;
        if (run.throwsAllowed.limited()) run.hint("Throws left: " + run.throwsAllowed.left());
        if (run.trip != null && (!run.catches.spent() || run.prizeOpen())) SeasonLink.post(thrower, "torn.ball", SeasonLink.with("n", run.trip.number));
        // asked a moment later, when the ball has left the bag
        thrower.getServer().execute(() -> {
            if (run.throwsAllowed.spent() || thrower.getInventory().items.stream().noneMatch(s -> s.getItem() instanceof com.cobblemon.mod.common.item.PokeBallItem)
                    && !(thrower.getOffhandItem().getItem() instanceof com.cobblemon.mod.common.item.PokeBallItem)) run.tell("island.last_ball", null);
        });
    }

    /** A ball has rolled its result against a Pokemon. */
    private static void rolled(PokeBallCaptureCalculatedEvent event) {
        var body = event.getPokemonEntity();
        var tag = tagOf(body);
        var result = event.getCaptureResult();
        if (tag == null) return;
        var run = run(tag);
        var thrower = event.getThrower() instanceof ServerPlayer player ? player : null;
        var ball = event.getPokeBallEntity();
        boolean owns = run != null && thrower != null && thrower.getUUID().equals(run.owner);
        var wild = run == null ? null : run.out.get(body.getUUID());
        if (!result.isSuccessfulCapture()) {
            if (owns && wild != null) {
                run.missed.put(ball.getUUID(), new Miss(ball, body.getUUID(), body.isBattling()));
                if (run.terms.unique() == CharterUnique.ONE_THROW) wild.wary = true;
            }
            return;
        }
        boolean counted = owns && run.throwsAllowed.counted(ball.getUUID());
        boolean prize = owns && wild != null && wild == run.quest.prize && run.prizeOpen();
        boolean boss = run != null && run.boss != null && run.boss.is(body.getUUID());
        boolean hunter = run != null && run.unique instanceof ExpeditionStalker stalker && stalker.is(body.getUUID());
        if (counted && wild != null && !wild.wary && (prize ? run.prizeCatch : run.catches).reserve(ball.getUUID())) {
            run.held.put(ball.getUUID(), ball);
            if (run.trip != null) run.trip.held = body.getPokemon();
            if (prize) run.heldPrize.add(ball.getUUID());
            return;
        }
        event.setCaptureResult(new CaptureContext(Math.min(result.getNumberOfShakes(), 3), false, false));
        if (owns && boss) run.tell("island.starcrowned", null);
        else if (counted && wild != null && !wild.wary) run.tell("island.no_catches", null);
        if (thrower != null) thrower.displayClientMessage(red(!owns ? "This Pokemon is part of someone else's expedition." : boss ? "A Starcrowned Pokemon cannot be caught." : hunter ? "The hunter cannot be caught." : wild != null && wild.wary ? "One ball was all it had." : wild == null ? "It has already moved on."
                : counted && run.trip != null ? run.trip.kind.prizeOnly ? "Only the " + run.quest.contract.prize + " can be kept here." : "You have kept your one Pokemon from here."
                : counted ? "You have no catches left on this Charter." : "You have no throws left on this Charter."), true);
    }

    private static void captured(PokemonCapturedEvent event) {
        var run = RUNS.get(event.getPlayer().getUUID());
        var ball = event.getPokeBallEntity().getUUID();
        if (run == null || !(run.heldPrize.remove(ball) ? run.prizeCatch : run.catches).commit(ball)) return;
        run.held.remove(ball);
        if (run.trip != null) run.trip.caught(event.getPokemon());                    // before anything else: it is the only one they may keep
        run.spend();
        var wild = wild(run, event.getPokemon().getUuid());
        if (wild != null) run.out.remove(wild.body);
        if (wild != run.quest.prize) run.hint("Caught " + run.catches.caught() + " of " + run.catches.limit() + ".");
        if (wild != null) run.gone(wild, How.CAUGHT);
        run.tell("island.caught", SeasonLink.and(SeasonLink.and(SeasonLink.with("left", Math.max(0, run.catches.limit() - run.catches.caught())),
                "wilds", run.about().stream().filter(w -> w != run.quest.prize).count()), "limit", run.catches.limit()));
    }

    /** A wild of a run was knocked out. */
    private static void fainted(BattleFaintedEvent event) {
        var pokemon = event.getKilled().getOriginalPokemon().getUuid();
        for (var run : List.copyOf(RUNS.values())) {
            if (run.unique instanceof ExpeditionStalker hunter && hunter.fainted(run, pokemon) || run.boss != null && run.boss.fainted(run, pokemon)) return;
            var wild = wild(run, pokemon);
            var server = AscensionApi.server();
            var level = server == null || wild == null ? null : server.getLevel(run.dimension);
            if (level == null) continue;
            run.out.remove(wild.body);
            run.gone(wild, How.BEATEN);                                               // it counts before others are scared off by it
            if (wild != run.quest.prize && run.terms.wildsPerKnockout() > 0) run.scare(level, null, "knockout");     // the prize scares nothing: the contract is over
            return;
        }
    }

    /** The run whose boss (or hunter) this Pokemon is, or null. */
    static ExpeditionRun bossed(UUID pokemon) {
        for (var run : RUNS.values())
            if (run.boss != null && run.boss.fights(pokemon) || run.unique instanceof ExpeditionStalker hunter && hunter.fights(pokemon)) return run;
        return null;
    }

    /** The run's wild with this Pokemon in it, or null. */
    private static Wild wild(ExpeditionRun run, UUID pokemon) {
        for (var wild : run.out.values()) if (wild.pokemon != null && wild.pokemon.getUuid().equals(pokemon)) return wild;
        return null;
    }

    private static String tagOf(Entity entity) {
        for (var tag : entity.getTags())
            if (tag.startsWith(ExpeditionRun.TAG)) return tag;
        return null;
    }

    private static ExpeditionRun run(String tag) {
        for (var run : RUNS.values())
            if (run.tag.equals(tag)) return run;
        return null;
    }
}
