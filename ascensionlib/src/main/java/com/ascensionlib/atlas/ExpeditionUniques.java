package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import com.ascensionlib.battle.AscensionBattles;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CharterUnique;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What a corrupted Charter does to its run: one of four uniques, and the traits, stars and levels an Evened one leaves at home. One Throw is mostly in
 * {@link ExpeditionRun} itself (a floor under every wild, and a failed ball that costs it), and Hunted is {@link ExpeditionStalker}.
 *
 * <p>Threat model:
 * <ul>
 * <li>All or Nothing, a catch traded, auctioned or stored before the wipe: a catch is taken from the player a tick after it lands and kept by the
 * store until the run is over, so there is nothing to move.</li>
 * <li>All or Nothing, leaving a battle that is being lost (running, walking off, a stopped battle, logging out, a warp): the run ends there with what
 * it holds. That is a choice the player may make, at the price of the rest of the run; it never leaves the run going.</li>
 * <li>A copy from a crash: a held catch is marked given back before it is given. A crash between the two loses one, which its row still has.</li>
 * <li>A full party and PC: the catch stays held and is offered again at the next login.</li>
 * <li>Lone Hunter, more Pokemon than one: judged as every battle starts, on the team Cobblemon is about to send, so swapping the party, a catch that
 * joins it, or another way to start a fight changes nothing. The hunter is settled on arrival and does not change.</li>
 * <li>One Throw, a second ball at a wild that broke one: refused from the moment the first one's result is rolled.</li>
 * </ul>
 */
final class ExpeditionUniques {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final int SHINY_TIMES = 3;

    private ExpeditionUniques() {}

    static void register() {
        AscensionBattles.plainTeams(player -> {
            var run = ExpeditionWilds.of(player);
            return run != null && run.terms.evened() && run.player() != null;
        });
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe((Consumer<BattleStartedEvent.Pre>) ExpeditionUniques::starting);
        CobblemonEvents.BATTLE_VICTORY.subscribe((Consumer<BattleVictoryEvent>) ExpeditionUniques::decided);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            if (!handler.getPlayer().hasDisconnected()) giveBack(handler.getPlayer());
        }));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var run = ExpeditionWilds.of(handler.getPlayer().getUUID());
            if (run != null && part(run) instanceof Staked staked && staked.fighting != null) run.over = "";
        });
    }

    /** The part a Charter's unique adds to its run, or null. */
    static Part of(CharterUnique unique) {
        return switch (unique) {
            case null -> null;
            case ONE_THROW -> new OneThrow();
            case LONE_HUNTER -> new Lone();
            case ALL_OR_NOTHING -> new Staked();
            case HUNTED -> new ExpeditionStalker();
        };
    }

    /** What a corruption takes from the player, a sentence for each, as the chart and the arrival tell it. */
    static List<String> costs(CharterRun terms) {
        var out = new ArrayList<String>();
        if (terms.unique() != null) out.add(switch (terms.unique()) {
            case ONE_THROW -> "One ball for each wild: if it breaks out, the wild flees.";
            case LONE_HUNTER -> "Only your first Pokemon may fight.";
            case ALL_OR_NOTHING -> "If your team is knocked out, every catch is lost.";
            case HUNTED -> "Something hunts you, isle by isle.";
        });
        if (terms.evened()) out.add("Your Pokemon fight without traits or stars, and no higher than the wild's level.");
        return out;
    }

    /** Whether a new wild is made shiny by a Lone Hunter's better odds; the usual roll has already been made and lost. */
    static boolean luck(CharterRun terms) {
        if (terms.unique() != CharterUnique.LONE_HUNTER) return false;
        float rate = Cobblemon.INSTANCE.getConfig().getShinyRate();
        return rate > 0 && java.util.concurrent.ThreadLocalRandom.current().nextFloat() < (SHINY_TIMES - 1) / rate;
    }

    private static Part part(ExpeditionRun run) { return run.unique; }

    private static void starting(BattleStartedEvent.Pre event) {
        for (var actor : event.getBattle().getActors()) {
            var run = ExpeditionWilds.of(actor.getUuid());
            if (run == null || !(part(run) instanceof Lone lone) || run.player() == null) continue;
            var team = actor.getPokemonList();
            if (team.isEmpty()) continue;
            if (!team.get(0).getOriginalPokemon().getUuid().equals(lone.hunter)) {
                event.setReason(Component.literal(lone.hunter == null ? "You came without a Pokemon." : "Only " + lone.name + " may fight here.").withStyle(ChatFormatting.RED));
                event.cancel();
                return;
            }
            keepFirst(team);
        }
    }

    /** The team list is Cobblemon's own, not yet sent to the battle. */
    private static void keepFirst(List<BattlePokemon> team) { team.subList(1, team.size()).clear(); }

    private static void decided(BattleVictoryEvent event) {
        for (var actor : event.getBattle().getActors()) {
            var run = ExpeditionWilds.of(actor.getUuid());
            if (run == null || !(part(run) instanceof Staked staked)) continue;
            staked.settled.add(event.getBattle().getBattleId());
            if (!event.getWasWildCapture() && event.getLosers().stream().anyMatch(l -> l.getUuid().equals(run.owner))) staked.wiped = true;
        }
    }

    /** Gives a player everything held for them by a run that is no longer under way. */
    static void giveBack(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        var running = ExpeditionWilds.of(player.getUUID());
        int given = 0, left = 0;
        for (var stake : store.stakes(player.getUUID())) {
            if (running != null && running.tag.equals(stake.runId())) continue;
            if (give(store, player, stake)) given++;
            else left++;
        }
        if (given > 0) player.sendSystemMessage(Component.literal(given == 1 ? "Your catch is yours to keep." : "Your " + given + " catches are yours to keep.").withStyle(ChatFormatting.GREEN));
        if (left > 0) player.sendSystemMessage(Component.literal(left + (left == 1 ? " catch is" : " catches are") + " held for you. Make room in your PC and log in again.").withStyle(ChatFormatting.RED));
    }

    private static boolean give(ProgressionStore store, ServerPlayer player, ProgressionStore.Stake stake) {
        Pokemon pokemon;
        try {
            pokemon = new Pokemon().loadFromNBT(player.registryAccess(), NbtIo.readCompressed(new ByteArrayInputStream(stake.data()), NbtAccounter.unlimitedHeap()));
        } catch (IOException | RuntimeException unreadable) {
            LOG.error("Held catch {} of {} cannot be read; its row is kept", stake.pokemonId(), player.getUUID(), unreadable);
            return false;
        }
        if (!store.returnStake(stake.pokemonId())) return true;                           // given back already
        if (Cobblemon.INSTANCE.getStorage().getParty(player).add(pokemon)) return true;
        store.holdStake(player.getUUID(), stake.runId(), stake.pokemonId(), stake.data());
        return false;
    }

    // ------------------------------------------------------------------------------------------------------------------ the parts

    private static final class OneThrow implements Part {
        @Override public String told() { return "Every wild here is Epic or better, and each has one ball in it. If it breaks out, it flees."; }
    }

    /** One Pokemon fights the whole run: the first one that can, as the player arrives. */
    private static final class Lone implements Part {
        UUID hunter;
        private String name;

        @Override public void begin(ExpeditionRun run) {
            var player = run.player();
            if (player == null) return;
            Pokemon first = null;
            for (var member : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (first == null) first = member;
                if (member.isFainted()) continue;
                first = member;
                break;
            }
            if (first == null) return;
            hunter = first.getUuid();
            name = first.getDisplayName(false).getString();
        }

        @Override public String told() {
            return hunter == null ? "You came without a Pokemon, and none may join you." : name + " hunts alone here: the rest of your team stays out of every fight. Shinies are three times as likely.";
        }
    }

    /** Every catch is held until the run is over, and lost if the team is knocked out. */
    private static final class Staked implements Part {
        private static final int GRACE = 10, AWAY = 100;

        /** Caught, and still with the player. */
        private final Set<UUID> landed = new LinkedHashSet<>();
        /** Battles that were won, lost or ended by the run itself. */
        final Set<UUID> settled = new HashSet<>();
        UUID fighting;
        boolean wiped;
        private UUID ended;
        private int endedAt, away, held;

        @Override public String told() { return "Your catches are held until you leave. If your team is knocked out, they are gone. Break off a fight and the run ends with what you hold."; }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) { if (how == How.CAUGHT) landed.add(wild.pokemon().getUuid()); }

        @Override public void stopped(UUID battle) { settled.add(battle); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (player == null) {
                var gone = level.getServer().getPlayerList().getPlayer(run.owner);
                if (gone != null && gone.isAlive() && !gone.level().dimension().equals(run.dimension) && ++away > AWAY) run.over = "You left the expedition.";
                return;
            }
            away = 0;
            var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            var now = battle == null ? null : battle.getBattleId();
            if (fighting != null && !fighting.equals(now)) {
                ended = fighting;
                endedAt = run.ticks;
            }
            fighting = now;
            if (now == null) for (var id : List.copyOf(landed)) {
                landed.remove(id);
                hold(run, player, id);
            }
            if (wiped && now == null) {
                wiped = false;
                int lost = AscensionApi.store().map(store -> store.loseStakes(run.tag)).orElse(0);
                held = 0;
                run.title(player, "All or Nothing", lost == 0 ? "Your team was knocked out" : lost == 1 ? "Your catch is gone" : "All " + lost + " catches are gone", 70);
                run.say("Your team was knocked out. " + (lost == 0 ? "You held no catches." : lost == 1 ? "The catch you held is gone." : "All " + lost + " catches you held are gone."), ChatFormatting.RED);
                run.sound(SoundEvents.WITHER_DEATH, 1.2f);
                LOG.info("Expedition hunt for slot {}: the team was knocked out and {} catches were lost", run.where.slot(), lost);
            }
            if (ended != null && run.ticks - endedAt >= GRACE) {
                if (!settled.remove(ended)) run.over = "You broke off the fight.";
                ended = null;
            }
        }

        /** Takes a catch from the player's party or PC into the store's keeping. */
        private void hold(ExpeditionRun run, ServerPlayer player, UUID id) {
            var store = AscensionApi.store().orElse(null);
            var storage = Cobblemon.INSTANCE.getStorage();
            for (PokemonStore<?> from : store == null ? List.<PokemonStore<?>>of() : List.of(storage.getParty(player), storage.getPC(player))) {
                Pokemon found = null;
                for (var each : from) if (each.getUuid().equals(id)) { found = each; break; }
                if (found == null) continue;
                try {
                    var bytes = new ByteArrayOutputStream();
                    NbtIo.writeCompressed(found.saveToNBT(player.registryAccess(), new CompoundTag()), bytes);
                    found.recall();
                    if (!from.remove(found)) break;
                    try {
                        store.holdStake(run.owner, run.tag, id, bytes.toByteArray());
                    } catch (RuntimeException refused) {
                        from.add(found);
                        throw refused;
                    }
                    run.hint(++held == 1 ? "1 catch at stake" : held + " catches at stake");
                } catch (IOException | RuntimeException failure) {
                    LOG.error("Could not hold catch {} of slot {}; the player keeps it", id, run.where.slot(), failure);
                }
                return;
            }
            LOG.warn("Catch {} of slot {} was not with its player to be held", id, run.where.slot());
        }

        @Override public void end(ExpeditionRun run, ServerPlayer player) {
            if (wiped) AscensionApi.store().ifPresent(store -> store.loseStakes(run.tag));   // knocked out and gone in the same tick
            if (player != null && !player.hasDisconnected()) giveBack(player);               // else at the next login
        }
    }
}
