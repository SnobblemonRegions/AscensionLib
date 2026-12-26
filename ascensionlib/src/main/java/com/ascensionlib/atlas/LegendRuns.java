package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.battle.BossFights;
import com.ascensionlib.battle.ProfileZones;
import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.LegendRules;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleFaintedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.item.HealingSource;
import com.cobblemon.mod.common.api.item.PokemonAndMoveSelectingItem;
import com.cobblemon.mod.common.api.item.PokemonSelectingItem;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.RevivalHerbItem;
import com.cobblemon.mod.common.item.battle.BagItemLike;
import com.cobblemon.mod.common.item.battle.DireHitItem;
import com.cobblemon.mod.common.item.battle.GuardSpecItem;
import com.cobblemon.mod.common.item.battle.XStatItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The trips to the six legendaries (docs/LEGENDS-TRACK.md): a player is taken to its island, walks to it and fights it, with a Super Charter for its
 * fragments or with a Calling Star to catch it.
 *
 * <p>Threat model:
 * <ul>
 * <li>Leaving a fight that goes badly: the try is used in the store as the battle starts, so running, logging out and walking off all lose it. Only the
 * server stopping gives it back.</li>
 * <li>A win paid twice: the knockout ends one store battle, once.</li>
 * <li>Healing out of the bag: refused before Cobblemon takes the item, so a fight is won by the team and not by five Full Restores.</li>
 * <li>Someone else in the fight: any other player in the battle has it refused, and only the owner's ball can catch.</li>
 * <li>A second one from a Calling: the Pokemon's id comes from the battle, the star is spent in the same change that records it, and it is handed over
 * by that id. It counts as handed over only after Cobblemon has saved it, so a crash gives it again rather than losing it, and until then nothing but a
 * crash can bring a second one.</li>
 * <li>Trading one: it is made untradeable, and nothing here lifts that.</li>
 * </ul>
 */
public final class LegendRuns {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final String TAG = "ascensionlib_legend";
    private static final int CAUGHT_LEVEL = 70, PERFECT_IVS = 3;
    /** How far a player may stray from where they set out while the island forms. */
    private static final double WAITS = 24;
    private static final double MEETS = 60;
    private static final int GOLD = 0xffd76a;
    private static final Map<Legend, String> SIGNATURE = Map.of(Legend.ORROWL, "grandalignment", Legend.RIMEWYRM, "auroracollapse", Legend.ANVILOX, "hammerfall",
            Legend.PHAROLUME, "lastbeacon", Legend.MYCELUNE, "midnightbloom", Legend.CHRONUBIS, "turntheglass");

    enum Kind { SUPER, CALLING, GOLDEN }

    private enum Stage { FORMING, THERE, OFFERED, CAUGHT, OVER }

    private static final class Run {
        final UUID owner;
        final Legend legend;
        final Kind kind;
        final LegendIsland.Copy copy;
        final Vec3 left;
        final String leftWorld;
        final List<BlockPos> gates = new ArrayList<>();
        Stage stage = Stage.FORMING;
        int ticks, startedAt, homeAt, missing, toldAt = -100;
        /** The store's battle under way, and Cobblemon's. */
        UUID trying;
        PokemonBattle fight;
        boolean worn, met;
        Pokemon boss;
        UUID body;
        EmptyPokeBallEntity ball;
        Vec3 safe, safer;

        Run(ServerPlayer player, Legend legend, Kind kind, LegendIsland.Copy copy) {
            this.owner = player.getUUID();
            this.legend = legend;
            this.kind = kind;
            this.copy = copy;
            this.left = player.position();
            this.leftWorld = player.level().dimension().location().toString();
        }

        Vec3 stands() { return Vec3.atBottomCenterOf(copy.at(copy.plan().anchor())); }
    }

    private static final Map<UUID, Run> RUNS = new HashMap<>();
    /** Handed over and not yet known to be saved: the Pokemon, whose it is and when. */
    private static final class Given {
        final UUID player;
        final int at;
        Pokemon pokemon;
        /** Not with its player at the last look, while they were here: released, listed or traded. */
        boolean letGo;

        Given(UUID player, int at, Pokemon pokemon) {
            this.player = player;
            this.at = at;
            this.pokemon = pokemon;
        }

        /** Whose party or boxes it says it is in; the storage itself is not asked. */
        UUID lies() {
            var place = pokemon.getStoreCoordinates().get();
            return place == null ? null : place.getStore().getUuid();
        }
    }
    private static final Map<UUID, Given> GIVEN = new HashMap<>();
    /** Whose try came back because the server stopped, until they are told. */
    private static final Set<UUID> TRY_BACK = new HashSet<>();
    private static int ticks;
    private static boolean recovered;

    private LegendRuns() {}

    static String name(Legend legend) { return legend.name().charAt(0) + legend.id().substring(1); }

    /** Whether this player has stood on its island. A win or a catch says so too, for players from before the first step was noted. */
    static boolean met(ProgressionStore store, UUID owner, Legend legend) {
        return store.marks(owner).contains(Keepers.of(legend).mark()) || met(store.legends(owner).progress().get(legend));
    }

    static boolean met(ProgressionStore.LegendProgress progress) { return progress.wins() > 0 || progress.owned() > 0 || progress.tries() > 0; }

    /** Its name for a player who has met it, and its title for one who has not: the name is what they are to find out. */
    private static String called(ProgressionStore store, UUID owner, Legend legend) { return Keepers.of(legend).spoken(met(store, owner, legend)); }

    private static String capital(String line) { return Character.toUpperCase(line.charAt(0)) + line.substring(1); }

    static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.LOWEST, (Consumer<BattleStartedEvent.Pre>) LegendRuns::starting);
        CobblemonEvents.BATTLE_STARTED_POST.subscribe((Consumer<BattleStartedEvent.Post>) event -> {
            var run = facing(event.getBattle());
            if (run != null) run.fight = event.getBattle();
        });
        CobblemonEvents.BATTLE_FAINTED.subscribe((Consumer<BattleFaintedEvent>) event -> {
            for (var run : RUNS.values())
                if (run.trying != null && run.boss != null && run.boss.getUuid().equals(event.getKilled().getOriginalPokemon().getUuid())) {
                    if (run.kind == Kind.SUPER) won(run);
                    else run.worn = true;                                                     // no move should get this far, but the player has done their part
                    return;
                }
        });
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.subscribe(Priority.LOWEST, (Consumer<PokeBallCaptureCalculatedEvent>) LegendRuns::rolled);
        CobblemonEvents.POKEMON_CAPTURED.subscribe((Consumer<PokemonCapturedEvent>) event -> {
            var run = RUNS.get(event.getPlayer().getUUID());
            if (run != null && run.stage == Stage.CAUGHT) event.getPlayer().getServer().execute(() -> yours(run));
        });
        // a click on a Pokemon that is out asks the first, and may be sent again as the second
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> barred(player, player.getItemInHand(hand)) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            return barred(player, stack) ? InteractionResultHolder.fail(stack) : InteractionResultHolder.pass(stack);
        });
        BossFights.onYield(battle -> { var run = facing(battle); if (run != null) run.worn = true; });
        // a body left by a crash, or saved with its chunk, belongs to no trip
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getTags().contains(TAG) && RUNS.values().stream().noneMatch(run -> entity.getUUID().equals(run.body))) level.getServer().execute(entity::discard);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            var player = handler.getPlayer();
            if (com.ascensionlib.Departures.gone(player)) return;
            leaving(player.getUUID());                                                         // of a visit that ended as this one began
            AscensionApi.store().ifPresent(store -> {
                deliver(player, store);
                if (store.legends(player.getUUID()).freeCharters() > 0) {
                    say(player, "A free Route Charter is waiting for you at the Charting Atlas.", ChatFormatting.AQUA);
                    SeasonLink.post(player, "L16");
                }
            });
            if (TRY_BACK.remove(player.getUUID())) say(player, "The server restarted during your fight, so that try was not used.", ChatFormatting.YELLOW);
        }));
        com.ascensionlib.Departures.onLeave((server, player) -> {
            try {
                end(player.getUUID());
            } finally {
                leaving(player.getUUID());
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            // before anybody is disconnected: a stop is nobody's loss
            AscensionApi.store().ifPresent(store -> RUNS.values().forEach(run -> { if (run.trying != null) store.voidLegendBattle(run.trying); run.trying = null; }));
            for (var player : server.getPlayerList().getPlayers()) leaving(player.getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RUNS.clear();
            GIVEN.clear();
            TRY_BACK.clear();
            LegendIsland.forget();
            recovered = false;
        });
    }

    // ------------------------------------------------------------------------------------------------------------------ setting out

    /** Sets out for a legendary's island; the answer is why not, or null. Whoever asks has seen to it that the player stands at an Atlas. */
    static String go(ServerPlayer player, Legend legend, Kind kind) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return "Progression is unavailable.";
        if (RUNS.containsKey(player.getUUID())) return "You are already on your way.";
        var state = store.legends(player.getUUID());
        var progress = state.progress().get(legend);
        if (!state.open()) return "Light a tier III star to follow their trail.";
        if (kind == Kind.SUPER && progress.charters() < 1) return "You need a Super Charter for " + called(store, player.getUUID(), legend) + ".";
        if (kind == Kind.CALLING && progress.stars() < 1 || kind == Kind.GOLDEN && progress.golden() < 1) return "You need a Calling Star for " + called(store, player.getUUID(), legend) + ".";
        var plan = LegendIsland.plan(player.getServer(), legend);
        if (plan == null || BossFights.create(legend.id()) == null) return capital(called(store, player.getUUID(), legend)) + " has not been seen yet.";
        for (int number = 0; number < LegendIsland.COPIES; number++) {
            var copy = new LegendIsland.Copy(plan, number);
            if (RUNS.values().stream().anyMatch(run -> run.copy.id().equals(copy.id()))) continue;
            RUNS.put(player.getUUID(), new Run(player, legend, kind, copy));
            SeasonLink.post(player, "legend.leaving", SeasonLink.and(SeasonLink.with("call", kind != Kind.SUPER), "healing", carriesHealing(player)));
            return null;
        }
        return "Too many trainers are on that trail right now. Try again in a few minutes.";
    }

    /** Whether this player is on a legend's trip, or about to be. */
    static boolean away(UUID player) { return RUNS.containsKey(player); }

    /** Whether the player carries anything this fight will not let them use. */
    private static boolean carriesHealing(ServerPlayer player) {
        for (var stack : player.getInventory().items) if (!stack.isEmpty() && restores(stack.getItem().getClass())) return true;
        return false;
    }

    /** A tier III star was lit for the first time. */
    static void opened(MinecraftServer server, UUID owner) {
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return;
        say(player, "A trail leads off the map. The Legends tab is open at the Charting Atlas, and a Super Charter is waiting.", ChatFormatting.LIGHT_PURPLE);
        sound(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        SeasonLink.post(player, "legend.near");
    }

    /** A finished map leaves marks of the tracked legendary's trail: once for each Charter. Returns what its owner is to be told once it is saved. */
    static Runnable trail(MinecraftServer server, ProgressionStore store, UUID charterId, UUID owner, String type, int tier) {
        var before = store.legends(owner);
        var operation = UUID.nameUUIDFromBytes(("trail|" + charterId).getBytes(StandardCharsets.UTF_8));
        var paid = store.payTrailMarks(operation, owner, type, tier).orElse(null);
        if (paid == null || paid.replayed()) return () -> {};
        var tracked = before.tracked();
        var now = store.legends(owner).progress().get(tracked);
        String whose = called(store, owner, tracked);
        LOG.info("{} found the trail of {}: {}", owner, tracked.id(), now);
        boolean whole = now.charters() > before.progress().get(tracked).charters();
        return () -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;
            SeasonLink.post(player, "legend.trail", SeasonLink.with("marks", whole ? LegendRules.MARKS_PER_CHARTER : now.marks()));
            say(player, whole ? "You found the trail of " + whose + ", and it leads all the way. A Super Charter is waiting at the Atlas."
                    : "You found the trail of " + whose + ". " + now.marks() + " of " + LegendRules.MARKS_PER_CHARTER + " marks.", ChatFormatting.LIGHT_PURPLE);
        };
    }

    private static void arrive(Run run, ServerPlayer player, ServerLevel level) {
        var store = AscensionApi.store().orElseThrow();
        String locked = AtlasCap.locked(AscensionSeason.levelCap(run.owner));
        if (!locked.isEmpty()) {                                                                // the cap fell while the island formed
            RUNS.remove(run.owner);
            say(player, locked, ChatFormatting.RED);
            return;
        }
        store.atlasIsland(run.owner, run.leftWorld, player.getX(), player.getY(), player.getZ(), player.getYRot());
        var plan = run.copy.plan();
        gate(run, level, run.copy.at(plan.gate()));
        run.stage = Stage.THERE;
        run.safe = run.safer = Vec3.atBottomCenterOf(run.copy.at(plan.arrival()));
        player.teleportTo(level, run.safe.x, run.safe.y, run.safe.z, Set.of(), 180f, 0f);
        player.fallDistance = 0;
        note(store, run);
        SeasonLink.post(player, "legend.arrive", SeasonLink.with("keeper", Keepers.of(run.legend).id()));
        title(player, plan.name(), run.kind == Kind.SUPER ? name(run.legend) + " waits at the far end" : name(run.legend) + " hears your call", 70);
        say(player, "Healing items do not work in this fight. Held items and healing moves do.", ChatFormatting.GRAY);
        sound(player, SoundEvents.PORTAL_TRAVEL, 1.6f, 0.25f);
        LOG.info("{} set out to {} ({}) on {}", player.getGameProfile().getName(), run.legend.id(), run.kind, run.copy.id());
    }

    /** From here on the page and the chat may call it by its name. A note that fails is only a name learned later: the trip goes on. */
    private static void note(ProgressionStore store, Run run) {
        try {
            store.mark(run.owner, Keepers.of(run.legend).mark());
        } catch (RuntimeException failure) {
            LOG.error("Could not note that {} met {}", run.owner, run.legend.id(), failure);
        }
    }

    private static String home(Run run, int gate) { return "home_" + run.copy.id() + (gate == 0 ? "" : "_" + gate); }

    private static void gate(Run run, ServerLevel level, BlockPos at) {
        String id = home(run, run.gates.size());
        AtlasDisplays.remove(level, at, id);
        AtlasDisplays.portal(level, at, Direction.NORTH, AtlasDisplays.HOME, Component.literal("Way home").withColor(AtlasDisplays.HOME.rgb()), id);
        run.gates.add(at);
    }

    /** When it is done, a second gate opens near where the boss stood: the first dry ground from there towards the way in, clear of the player. */
    private static void wayOut(Run run, ServerPlayer player) {
        var level = player.serverLevel();
        var anchor = run.copy.at(run.copy.plan().anchor());
        for (int z = 0; z <= 48; z++) for (int y = 8; y >= -12; y--) {
            var at = anchor.offset(0, y, z);
            if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) continue;
            boolean clear = true;
            for (int side = -1; side <= 1; side++) for (int up = 0; up < 3; up++) clear &= level.getBlockState(at.offset(side, up, 0)).isAir();
            if (!clear || player.distanceToSqr(Vec3.atBottomCenterOf(at)) < 9) continue;
            gate(run, level, at);
            say(player, "A gold gate has opened here. It leads home.", ChatFormatting.GRAY);
            return;
        }
        say(player, "The gold gate where you came in leads home.", ChatFormatting.GRAY);
    }

    /** The trip is over, whichever way: a battle still open is lost, and nothing of it is left standing. */
    static void end(UUID owner) {
        var run = RUNS.remove(owner);
        if (run == null) return;
        if (run.fight != null && BattleRegistry.getBattle(run.fight.getBattleId()) != null) run.fight.stop();
        var store = AscensionApi.store().orElse(null);
        if (run.trying != null && store != null) store.endLegendBattle(run.trying, false);
        run.trying = null;
        var server = AscensionApi.server();
        var level = server == null ? null : server.getLevel(run.copy.plan().sky().dimension);
        if (level == null) return;
        hide(run, level);
        if (run.ball != null && !run.ball.isRemoved()) run.ball.discard();
        for (int i = 0; i < run.gates.size(); i++) AtlasDisplays.remove(level, run.gates.get(i), home(run, i));
        var player = server.getPlayerList().getPlayer(owner);
        SeasonLink.post(player, "legend.leave");
        if (run.stage == Stage.CAUGHT && player != null && store != null) deliver(player, store);
    }

    // ------------------------------------------------------------------------------------------------------------------ each tick

    static void tick(MinecraftServer server) {
        ticks++;
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        if (!recovered) {
            recovered = true;
            store.together(() -> {
                for (var cut : store.openLegendBattles()) {
                    store.voidLegendBattle(cut.id());
                    if (!cut.calling()) TRY_BACK.add(cut.playerId());
                }
                return null;
            });
        }
        for (var run : List.copyOf(RUNS.values())) {
            try {
                step(server, store, run);
            } catch (RuntimeException failure) {                                                // one broken trip must not stop the server, nor the others
                LOG.error("The trip of {} to {} broke and was ended", run.owner, run.legend.id(), failure);
                var player = server.getPlayerList().getPlayer(run.owner);
                if (run.trying != null) store.voidLegendBattle(run.trying);
                run.trying = null;
                end(run.owner);
                if (player != null && LegendIsland.in(player.level())) AtlasIsland.home(player);
            }
        }
        look(server);
        if (ticks % 20 == 0) {
            int saved = (Cobblemon.INSTANCE.getConfig().getPokemonSaveIntervalSeconds() + 15) * 20;
            saved(given -> ticks - given.at > saved);
        }
    }

    private static void step(MinecraftServer server, ProgressionStore store, Run run) {
        run.ticks++;
        var player = server.getPlayerList().getPlayer(run.owner);
        if (player == null) { end(run.owner); return; }
        var level = server.getLevel(run.copy.plan().sky().dimension);
        if (level == null) throw new IllegalStateException("The islands' world is not loaded");
        if (run.stage == Stage.FORMING) { form(server, run, player, level); return; }
        if (player.level() != level) { end(run.owner); return; }
        if (run.homeAt > 0 && run.ticks >= run.homeAt) { AtlasIsland.home(player); return; }
        if (run.fight != null) {
            if (run.worn) {
                if (BattleRegistry.getBattle(run.fight.getBattleId()) != null) run.fight.stop();
                run.fight = null;
                offer(run, player, level);
            } else if (BattleRegistry.getBattle(run.fight.getBattleId()) == null) {
                run.fight = null;
                if (run.trying != null) lost(store, run, player, level);
            }
            return;
        }
        if (run.trying != null && run.stage == Stage.THERE && run.ticks - run.startedAt > 100) {
            store.voidLegendBattle(run.trying);                                                 // it was refused after all, and never began
            run.trying = null;
        }
        if (run.stage == Stage.THERE || run.stage == Stage.OFFERED) stand(run, player, level);
        if (run.stage == Stage.CAUGHT && run.ball != null && run.ball.isRemoved() && run.ticks - run.startedAt > 200) yours(run);
    }

    private static void form(MinecraftServer server, Run run, ServerPlayer player, ServerLevel level) {
        if (!player.isAlive() || !player.level().dimension().location().toString().equals(run.leftWorld) || player.position().distanceTo(run.left) > WAITS) {
            RUNS.remove(run.owner);
            player.displayClientMessage(Component.literal("You walked away, so the trip was called off.").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        if (LegendIsland.broke(run.copy) && run.ticks > 1) {
            RUNS.remove(run.owner);
            player.displayClientMessage(Component.literal("The island could not form. Nothing was used. Tell an admin: this is logged.").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (run.ticks == 1 || !LegendIsland.queued(run.copy)) {
            if (LegendIsland.ready(server, run.copy)) {
                if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) == null) arrive(run, player, level);
                return;
            }
        }
        if (run.ticks % 10 == 1)
            player.displayClientMessage(Component.literal((met(AscensionApi.store().orElseThrow(), run.owner, run.legend) ? run.copy.plan().name() : "The island") + " is coming into view... " + LegendIsland.progress(run.copy) + "%").withStyle(ChatFormatting.AQUA), true);
    }

    /** Keeps the boss, or what it left to be caught, where it belongs, and greets whoever comes near. */
    private static void stand(Run run, ServerPlayer player, ServerLevel level) {
        var at = run.stands();
        if (run.body == null) {
            if (!level.isPositionEntityTicking(run.copy.at(run.copy.plan().anchor()))) return;
            if (run.boss == null) run.boss = run.kind == Kind.SUPER ? BossFights.create(run.legend.id()) : BossFights.createCalling(run.legend.id());
            if (run.kind != Kind.SUPER && run.stage == Stage.THERE)
                run.boss.setShiny(AscensionApi.store().orElseThrow().legendShiny(run.owner, run.legend, run.kind == Kind.GOLDEN));
            set(run, level, run.boss, at, 0f);
            return;
        }
        boolean gone = level.getEntity(run.body) == null && level.isPositionEntityTicking(run.copy.at(run.copy.plan().anchor()));
        run.missing = gone ? run.missing + 1 : 0;
        if (run.missing > 60) { run.body = null; run.missing = 0; return; }                       // set down again
        if (!run.met && player.distanceToSqr(at) < MEETS * MEETS) {
            run.met = true;
            title(player, name(run.legend), run.kind == Kind.SUPER ? "Send out your team to fight it" : "Wear it down, then throw a Poké Ball", 60);
            if (level.getEntity(run.body) instanceof PokemonEntity entity) entity.cry();
        }
        if (run.stage == Stage.OFFERED && run.ticks % 40 == 0)
            player.displayClientMessage(Component.literal("Throw any Poké Ball. It will hold.").withColor(GOLD), true);
    }

    private static void set(Run run, ServerLevel level, Pokemon pokemon, Vec3 at, float yaw) {
        var entity = new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON);
        entity.moveTo(at.x, at.y, at.z, yaw, 0f);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setNoAi(true);
        entity.setInvulnerable(true);
        entity.setPersistenceRequired();
        entity.addTag(TAG);
        run.body = entity.getUUID();
        if (!level.addFreshEntity(entity)) run.body = null;
    }

    private static void hide(Run run, ServerLevel level) {
        var entity = run.body == null ? null : level.getEntity(run.body);
        run.body = null;
        if (entity != null) entity.discard();
    }

    // ------------------------------------------------------------------------------------------------------------------ the fight

    private static Run facing(PokemonBattle battle) {
        for (var actor : battle.getActors())
            for (var member : actor.getPokemonList())
                for (var run : RUNS.values()) if (run.boss != null && run.boss.getUuid().equals(member.getOriginalPokemon().getUuid())) return run;
        return null;
    }

    private static void starting(BattleStartedEvent.Pre event) {
        var run = facing(event.getBattle());
        if (run == null || event.isCanceled()) return;
        String refusal = null;
        for (var actor : event.getBattle().getActors()) if (actor.getType() == ActorType.PLAYER && !actor.getUuid().equals(run.owner)) refusal = "This fight is someone else's.";
        if (event.getBattle().getActor(run.owner) == null) refusal = "This fight is someone else's.";
        if (run.stage == Stage.OFFERED) refusal = "It has bowed its head. Throw a Poké Ball.";
        var store = AscensionApi.store().orElse(null);
        if (refusal == null && (store == null || run.stage != Stage.THERE || run.trying != null)) refusal = "You cannot fight it now.";
        if (refusal == null) {
            var battle = UUID.randomUUID();
            try {
                if (run.kind == Kind.SUPER) store.openLegendTry(battle, run.owner, run.legend);
                else store.openCalling(battle, run.owner, run.legend, run.kind == Kind.GOLDEN);
                run.trying = battle;
                run.startedAt = run.ticks;
                run.worn = false;
            } catch (CraftException | StoreException refused) {
                refusal = refused.getMessage();
            }
        }
        if (refusal == null) return;
        event.setReason(Component.literal(refusal).withStyle(ChatFormatting.RED));
        event.cancel();
    }

    /** Whether an item gives a Pokemon back what the fight took: health, status, PP or its feet. The X items only sharpen it, and are welcome. */
    static boolean restores(Class<?> item) {
        if (DireHitItem.class.isAssignableFrom(item) || GuardSpecItem.class.isAssignableFrom(item) || XStatItem.class.isAssignableFrom(item)) return false;
        for (var kind : List.of(HealingSource.class, PokemonSelectingItem.class, PokemonAndMoveSelectingItem.class, BagItemLike.class, RevivalHerbItem.class))
            if (kind.isAssignableFrom(item)) return true;
        return false;
    }

    /** No healing out of the bag in a legendary's fight. It is answered before Cobblemon looks at the item, so nothing is used up and the turn is still theirs. */
    private static boolean barred(Player user, ItemStack stack) {
        if (RUNS.isEmpty() || !(user instanceof ServerPlayer player) || !restores(stack.getItem().getClass())) return false;
        var battle = BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player);
        var run = battle == null ? null : facing(battle);
        if (run == null) return false;
        player.containerMenu.sendAllDataToRemote();
        if (run.ticks - run.toldAt >= 10 || run.toldAt > run.ticks) {
            say(player, "Healing items do not work in this fight. Yours was not used.", ChatFormatting.RED);
            SeasonLink.post(player, "legend.barred");
        }
        run.toldAt = run.ticks;
        return true;
    }

    private static void won(Run run) {
        var store = AscensionApi.store().orElseThrow();
        var result = store.endLegendBattle(run.trying, true);
        run.trying = null;
        run.stage = Stage.OVER;
        run.body = null;
        var now = store.legends(run.owner).progress().get(run.legend);
        LOG.info("{} beat {}: {} fragments{}", run.owner, run.legend.id(), result.fragments(), result.lucky() ? " and a Calling Star" : "");
        var player = player(run);
        if (player == null) return;
        SeasonLink.post(player, "legend.won", SeasonLink.and(SeasonLink.with("keeper", Keepers.of(run.legend).id()), "shards", now.fragments()));
        SeasonRecords.changed(run.owner);
        title(player, name(run.legend) + " is beaten", "+" + result.fragments() + " fragments", 80);
        say(player, name(run.legend) + " is beaten. " + result.fragments() + " fragments, " + now.fragments() + " of " + LegendRules.FRAGMENTS_PER_STAR + ".", ChatFormatting.GOLD);
        if (result.lucky()) say(player, "A whole Calling Star falls from the sky!", ChatFormatting.LIGHT_PURPLE);
        else if (now.fragments() >= LegendRules.FRAGMENTS_PER_STAR) say(player, "That is enough for a Calling Star. Make it at the Charting Atlas.", ChatFormatting.LIGHT_PURPLE);
        wayOut(run, player);
        sound(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
    }

    private static void lost(ProgressionStore store, Run run, ServerPlayer player, ServerLevel level) {
        var result = store.endLegendBattle(run.trying, false);
        run.trying = null;
        var now = store.legends(run.owner).progress().get(run.legend);
        LOG.info("{} lost to {} ({}): {}", run.owner, run.legend.id(), run.kind, now);
        if (run.boss != null) {
            run.boss.heal();
            run.boss.setForcedAspects(Set.of());
        }
        if (!com.ascensionlib.Departures.gone(player)) Cobblemon.INSTANCE.getStorage().getParty(player).heal();
        SeasonRecords.changed(run.owner);
        if (run.kind == Kind.SUPER) SeasonLink.post(player, "legend.lost", SeasonLink.with("left", result.fragments() == 0 ? LegendRules.TRIES - now.tries() : 0));
        if (run.kind != Kind.SUPER) {
            say(player, "The Calling Star still shines. Your team is healed: try again when you are ready.", ChatFormatting.YELLOW);
            return;
        }
        if (result.fragments() == 0) {
            int left = LegendRules.TRIES - now.tries();
            title(player, left == 1 ? "1 try left" : left + " tries left", "Your team is healed", 60);
            say(player, name(run.legend) + " heals its wounds. " + (left == 1 ? "1 try" : left + " tries") + " left. Your team is healed.", ChatFormatting.YELLOW);
            return;
        }
        run.stage = Stage.OVER;
        run.homeAt = run.ticks + 120;
        title(player, name(run.legend) + " drives you off", "You keep 1 fragment and 1 trail mark", 80);
        say(player, name(run.legend) + " drives you off. You keep 1 fragment and 1 trail mark.", ChatFormatting.YELLOW);
    }

    // ------------------------------------------------------------------------------------------------------------------ the catch

    /** Worn down in a Calling: the boss gives way to the Pokemon itself, on the same spot, for one ball. */
    private static void offer(Run run, ServerPlayer player, ServerLevel level) {
        var at = run.body != null && level.getEntity(run.body) instanceof PokemonEntity entity ? entity.position() : run.stands();
        boolean shiny = run.boss.getShiny();
        hide(run, level);
        run.stage = Stage.OFFERED;
        run.boss = made(ProgressionStore.legendPokemonId(run.trying), run.legend, shiny);
        run.boss.setScaleModifier(BossFights.size(run.legend.id()));
        set(run, level, run.boss, at, 0f);
        title(player, name(run.legend) + " bows its head", "Throw a Poké Ball", 80);
        SeasonLink.post(player, "legend.offer");
        sound(player, SoundEvents.BELL_RESONATE, 0.8f);
    }

    /** The Pokemon a Calling ends with: no boss, only strong for its level, and its owner's for good. */
    private static Pokemon made(UUID id, Legend legend, boolean shiny) {
        var pokemon = PokemonProperties.Companion.parse(legend.id() + " level=" + CAUGHT_LEVEL + " min_perfect_ivs=" + PERFECT_IVS).create();
        pokemon.setUuid(id);
        pokemon.setShiny(shiny);
        pokemon.setTradeable(false);
        ProfileZones.markFloor(pokemon, Rarity.LEGENDARY);
        var own = Moves.getByName(SIGNATURE.get(legend));
        var known = pokemon.getMoveSet();
        if (own == null) LOG.warn("{} has no signature move here", legend.id());
        else if (known.getMoves().stream().noneMatch(move -> move.getTemplate() == own)) {
            if (known.getMoves().size() < 4) known.add(own.create());
            else known.setMove(3, own.create());
        }
        return pokemon;
    }

    private static void rolled(PokeBallCaptureCalculatedEvent event) {
        for (var run : RUNS.values()) {
            if (!event.getPokemonEntity().getUUID().equals(run.body)) continue;
            boolean owns = event.getThrower() != null && event.getThrower().getUUID().equals(run.owner), holds = false;
            if (owns && run.stage == Stage.OFFERED && run.trying != null) {
                try {
                    AscensionApi.store().orElseThrow().catchLegend(run.trying);                  // theirs from here on, whatever becomes of the ball
                    run.trying = null;
                    run.stage = Stage.CAUGHT;
                    run.ball = event.getPokeBallEntity();
                    run.startedAt = run.ticks;
                    run.boss = event.getPokemonEntity().getPokemon();                             // another object when its chunk was loaded again since
                    run.boss.setScaleModifier(1f);
                    holds = true;
                } catch (RuntimeException failure) {
                    LOG.error("The catch of {} by {} could not be saved", run.legend.id(), run.owner, failure);
                }
            }
            event.setCaptureResult(holds ? new CaptureContext(4, true, false) : new CaptureContext(1, false, false));
            return;
        }
    }

    private static void yours(Run run) {
        if (run.stage != Stage.CAUGHT) return;
        run.stage = Stage.OVER;
        var player = player(run);
        var server = AscensionApi.server();
        var level = server == null ? null : server.getLevel(run.copy.plan().sky().dimension);
        if (level != null) hide(run, level);                                                   // theirs is on its way: nothing may be left standing to be caught again
        var store = AscensionApi.store().orElse(null);
        if (player == null || store == null) return;
        deliver(player, store);
        SeasonLink.post(player, "legend.caught");
        SeasonRecords.changed(run.owner);
        title(player, name(run.legend) + " is yours", run.boss.getShiny() ? "And it shines" : "It will never leave you", 100);
        sound(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.8f);
        wayOut(run, player);
        for (var hears : player.getServer().getPlayerList().getPlayers())                      // told by its title to those who have yet to meet it
            hears.sendSystemMessage(Component.literal(player.getGameProfile().getName() + " answered the call and caught "
                    + (run.boss.getShiny() ? "a shiny " : "") + called(store, hears.getUUID(), run.legend) + "!").withColor(GOLD));
        LOG.info("{} caught {}{} ({})", player.getGameProfile().getName(), run.boss.getShiny() ? "a shiny " : "", run.legend.id(), run.boss.getUuid());
    }

    /** Puts every legendary that is this player's and not with them yet in their party or boxes. */
    static void deliver(ServerPlayer player, ProgressionStore store) {
        if (com.ascensionlib.Departures.gone(player)) return;                                  // at their next login
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var due : store.undeliveredLegends(player.getUUID())) {
            if (GIVEN.containsKey(due.pokemonId())) continue;
            var running = RUNS.get(player.getUUID());
            if (running != null && running.stage == Stage.CAUGHT && running.boss.getUuid().equals(due.pokemonId())) continue;
            var pokemon = with(player, due.pokemonId());
            if (pokemon == null) {
                pokemon = made(due.pokemonId(), due.legend(), due.shiny());
                pokemon.setOriginalTrainer(player.getUUID());
                if (!storage.getParty(player).add(pokemon)) {
                    say(player, name(due.legend()) + " is waiting for you. Make room in your PC and log in again.", ChatFormatting.RED);
                    continue;
                }
                say(player, name(due.legend()) + " joined you.", ChatFormatting.GREEN);
            }
            GIVEN.put(due.pokemonId(), new Given(player.getUUID(), ticks, pokemon));
        }
    }

    /** The Pokemon in this player's party or boxes, or null. Slot by slot, because Cobblemon's own index can keep one that has left. */
    private static Pokemon with(ServerPlayer player, UUID id) {
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var each : storage.getParty(player)) if (each.getUuid().equals(id)) return each;
        for (var each : storage.getPC(player)) if (each.getUuid().equals(id)) return each;
        return null;
    }

    /** Whether those handed over are still with their players, seen each tick while it can be known. The boxes are only read when one has lost its place. */
    private static void look(MinecraftServer server) {
        for (var entry : GIVEN.entrySet()) {
            var given = entry.getValue();
            var player = server.getPlayerList().getPlayer(given.player);
            if (player == null || com.ascensionlib.Departures.gone(player)) continue;
            if (given.player.equals(given.lies())) { given.letGo = false; continue; }
            if (given.letGo && ticks % 20 != 0) continue;
            var found = with(player, entry.getKey());
            given.letGo = found == null;
            if (found != null) given.pokemon = found;
        }
    }

    /**
     * Their party is only written after this and must not be asked for any more, so the Pokemon itself is asked where it is. One that is still with them
     * stays on record as due: the next login finds it there and settles it. One they let go of was theirs, and must not be given again.
     */
    private static void leaving(UUID owner) {
        for (var entry : List.copyOf(GIVEN.entrySet())) {
            var given = entry.getValue();
            if (!given.player.equals(owner)) continue;
            GIVEN.remove(entry.getKey());
            if (HandedOver.settledOnLeaving(owner, given.lies(), given.letGo)) AscensionApi.store().ifPresent(store -> store.legendDelivered(entry.getKey()));
        }
    }

    /** Those whose owner's party has been saved by now need not be given again. */
    private static void saved(java.util.function.Predicate<Given> which) {
        if (GIVEN.isEmpty()) return;
        AscensionApi.store().ifPresent(store -> GIVEN.entrySet().removeIf(entry -> {
            if (!which.test(entry.getValue())) return false;
            store.legendDelivered(entry.getKey());
            return true;
        }));
    }

    // ------------------------------------------------------------------------------------------------------------------ a player on an island

    /** Each tick, for one player in the islands' worlds: the gold gate takes them home, and the void gives them back the ground. */
    static void tick(ServerPlayer player) {
        var run = RUNS.get(player.getUUID());
        if (run == null || run.stage == Stage.FORMING) {
            if (!player.isCreative() && player.getY() < AtlasIsland.LOST) AtlasIsland.home(player);
            return;
        }
        var level = player.serverLevel();
        for (int i = 0; i < run.gates.size(); i++) {
            var gate = run.gates.get(i);
            if (Math.abs(player.getX() - (gate.getX() + 0.5)) < 0.5 && Math.abs(player.getZ() - (gate.getZ() + 0.5)) < 0.35 && player.getY() >= gate.getY() - 0.1
                    && player.getY() < gate.getY() + 1 && run.fight == null) {
                AtlasIsland.home(player);
                return;
            }
            if (player.tickCount % 10 == 0) AtlasDisplays.animate(level, gate, home(run, i), 10);
        }
        if (player.getY() < run.copy.plan().low() && !player.isCreative()) { setBack(player, "You fell."); return; }
        if (player.tickCount % 20 == 0 && player.onGround()) {
            run.safer = run.safe;
            run.safe = player.position();
        }
    }

    static void setBack(ServerPlayer player, String why) {
        var run = RUNS.get(player.getUUID());
        if (run == null || run.safer == null) { AtlasIsland.home(player); return; }
        player.fallDistance = 0;
        player.teleportTo(player.serverLevel(), run.safer.x, run.safer.y, run.safer.z, Set.of(), player.getYRot(), 0f);
        run.safe = run.safer;
        player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.GOLD), true);
    }

    // ------------------------------------------------------------------------------------------------------------------ for the test command

    static String state(UUID owner) {
        var run = RUNS.get(owner);
        return run == null ? "no trip" : run.legend.id() + " " + run.kind + " " + run.stage + " on " + run.copy.id() + (run.body == null ? ", nothing set down" : ", stands")
                + (run.trying == null ? "" : ", trying") + (run.fight == null ? "" : ", fighting") + (LegendIsland.queued(run.copy) ? ", forming " + LegendIsland.progress(run.copy) + "%" : "");
    }

    /** Puts the player ten blocks in front of the boss. */
    static boolean approach(ServerPlayer player) {
        var run = RUNS.get(player.getUUID());
        if (run == null || run.stage == Stage.FORMING) return false;
        var at = run.stands().add(0, 0, 12);
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), 180f, 0f);
        return true;
    }

    static PokemonEntity body(ServerPlayer player) {
        var run = RUNS.get(player.getUUID());
        return run != null && run.body != null && player.serverLevel().getEntity(run.body) instanceof PokemonEntity entity ? entity : null;
    }

    // ------------------------------------------------------------------------------------------------------------------ telling

    private static ServerPlayer player(Run run) {
        var server = AscensionApi.server();
        var player = server == null ? null : server.getPlayerList().getPlayer(run.owner);
        return player == null || com.ascensionlib.Departures.gone(player) ? null : player;
    }

    private static void say(ServerPlayer player, String line, ChatFormatting colour) { player.sendSystemMessage(Component.literal(line).withStyle(colour)); }

    private static void title(ServerPlayer player, String title, String under, int stay) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, stay, 20));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(under).withStyle(ChatFormatting.WHITE)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title).withColor(GOLD)));
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) { sound(player, sound, pitch, 1f); }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch, float volume) { player.playNotifySound(sound, SoundSource.PLAYERS, volume, pitch); }
}
