package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.battle.BossCrown;
import com.ascensionlib.battle.BossCrown.StarOut;
import com.ascensionlib.battle.ProfileZones;
import com.cobbleascend.domain.Rarity;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The boss some expeditions have: a wild one with a crown of three stars, fought by chasing it. A bout ends when a star goes out; it then flees to
 * another isle, keeps its wounds, and guards against the kind of move that hurt it most. Whoever catches up in time finds it winded. The last star
 * is fought to the end.
 *
 * <p>Threat model:
 * <ul>
 * <li>It is never caught: it is not one of the run's wilds, so {@link ExpeditionWilds} lets no ball hold it. It cannot be hurt outside a battle.</li>
 * <li>Two stars in one battle, or a knockout past them (one-hit moves, poison, Perish Song): the battle script stops all of it at the star's own
 * third ({@code applyBoss} in ascension-fx.js), and the battle is over once the star is out.</li>
 * <li>Wearing it down over many short fights: leaving or losing a bout heals it to where that bout began. Stars already out stay out, so nobody
 * starts again from nothing.</li>
 * <li>Someone else fighting it, brought here by command: a battle without the run's owner is refused.</li>
 * <li>Fleeing where nobody can follow: it goes only to an isle that can be walked to now, or that its owner has already stood on.</li>
 * <li>Being paid twice: its beating counts once, and what it drops is one operation per Charter in the store.</li>
 * </ul>
 */
final class ExpeditionBoss implements Part {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    private static final int LEVEL = 100, HARDER = 2;
    private static final float SIZE = 1.6f;
    /** Bridges it likes to put between itself and the player, at the start and when it flees. */
    private static final int LAIR = 4, FLIGHT = 3;
    /** Ticks to catch up in and find it winded: so many, and so many more for each bridge. */
    private static final int BREATH = 300, PER_BRIDGE = 500;
    /** Ticks the battle's own messages must have been still before it is broken off, and the most that is waited. */
    private static final int STILL = 15, LONGEST = 240;
    private static final int TRAIL = 240;
    /** Ticks its body may be missing before it is taken to be gone. */
    private static final int GONE = 60;
    private static final double MEETS = 26, STRAY = 6;
    private static final ExpeditionMarks.Look STAR = ExpeditionMarks.Look.of(0xffe27a);
    private static final DustParticleOptions CORE = new DustParticleOptions(ExpeditionMarks.colour(0xffe27a), 1.5f);

    private Species species;
    private Pokemon pokemon;
    private Placed isle;
    private Vec3 at;
    private UUID body;
    private final ExpeditionCrown crown = new ExpeditionCrown();
    private int stars = BossCrown.STARS;
    private final List<String> guards = new ArrayList<>();
    private boolean met, beaten;

    /** The bout under way, how much of its log has been read, and the star that went out in it. */
    private PokemonBattle fight;
    private int read, still, outAt, missing;
    private StarOut out;

    private int windedUntil, trailUntil;
    private Vec3 fled;
    /** The tier of the Charter it drops. */
    private int drops = 1;

    @Override public String told() { return "A Starcrowned " + species.getName() + " waits on " + isle.name() + ". Three stars guard it, and it cannot be caught. Beat it for a tier " + "I".repeat(drops) + " Charter."; }

    @Override public void begin(ExpeditionRun run) {
        species = run.habitats.hunter(run.random).species();
        drops = com.cobbleascend.domain.v1.CharterRules.bossDropTier(run.charterTier);
        settle(run, run.isle, LAIR);
    }

    /**
     * Takes an isle for its own: about {@code steps} bridges from another, one that can be walked to as the bridges stand (or its owner has been on),
     * and where nothing else is to be found if there is one.
     */
    private void settle(ExpeditionRun run, Placed from, int steps) {
        var far = ExpeditionLayout.distances(from.cell(), run.layout().bridges());
        var now = ExpeditionLayout.distances(run.isle.cell(), run.layout().bridges().stream().filter(run.spans::up).toList()).keySet();
        var open = run.places.open().stream().filter(p -> !p.equals(isle)).toList();
        var near = open.stream().filter(p -> run.seen.contains(p) || now.contains(p.cell()) && run.openAt(p, run.quest.done)).toList();
        if (near.isEmpty()) near = open;
        isle = near.stream().min(Comparator.comparingInt((Placed p) -> Math.abs(far.getOrDefault(p.cell(), 99) - steps) * 10 + run.random.nextInt(8))).orElse(from);
        var place = run.places.room(isle) > 1 ? run.places.any(isle) : run.places.stop(isle);
        at = place == null ? run.camp.getCenter() : place.at(run.camp);
    }

    private Pokemon pokemon(ExpeditionRun run) {
        if (pokemon == null) {
            var properties = new PokemonProperties();
            properties.setSpecies(species.getResourceIdentifier().toString());
            properties.setLevel(LEVEL);
            pokemon = properties.create();
            pokemon.setScaleModifier(SIZE);
            BossMind.teach(pokemon);
            pokemon.getPersistentData().putInt(ProfileZones.POKEMON_TIER_KEY,
                    Math.min(ExpeditionHunt.tier(run.terms.rarityHalves(), run.random) + HARDER, ProfileZones.MAX_TIER));
            ProfileZones.markFloor(pokemon, Rarity.LEGENDARY);
        }
        return pokemon;
    }

    boolean is(UUID entity) { return entity.equals(body); }

    boolean fights(UUID id) { return !beaten && pokemon != null && pokemon.getUuid().equals(id); }

    /** A battle with it is about to start: it is as whole as its stars say, and the script is told what it guards against. */
    void ready(ExpeditionRun run, Pokemon self) {
        freshen(self);
        new BossCrown(stars, guards, run.ticks < windedUntil).mark(self);
    }

    /** Whole again as far as its stars go: no status, every move, and the health its next star begins with. */
    private void freshen(Pokemon self) {
        self.heal();
        self.setCurrentHealth(Math.max(1, self.getMaxHealth() * stars / BossCrown.STARS));
    }

    /** The boss of whichever run is about to be fought, if the battle is with one: only its owner may, and it fights with its wits about it. */
    static void starting(BattleStartedEvent.Pre event) {
        for (var actor : event.getBattle().getActors())
            for (var member : actor.getPokemonList()) {
                var self = member.getOriginalPokemon();
                var run = ExpeditionWilds.bossed(self.getUuid());
                if (run == null) continue;
                boolean owns = false;
                for (var other : event.getBattle().getActors()) owns |= other.getUuid().equals(run.owner);
                if (!owns) {
                    event.setReason(Component.literal("This fight is someone else's.").withStyle(ChatFormatting.RED));
                    event.cancel();
                    return;
                }
                if (run.boss != null && run.boss.fights(self.getUuid())) run.boss.ready(run, self);
                else new BossCrown(0, List.of(), false).mark(self);
                if (actor instanceof AIBattleActor thinking) BossMind.think(thinking);
                return;
            }
    }

    @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (beaten) return;
        boolean vanished = vanished(run, level);
        if (vanished && fight != null) fight.stop();
        if (fight != null) {
            if (!vanished && bout(run)) return;
            boolean won = out != null;
            fight = null;
            if (won) flee(run, level, player);
            else gather(run, level);
            return;
        }
        if (player != null && !run.busy(player)) countdown(run, player);
        if (body == null) {
            if (level.isPositionEntityTicking(BlockPos.containing(at))) stand(run, level);
            return;
        }
        if (!(level.getEntity(body) instanceof PokemonEntity entity)) return;                 // its ground is not loaded
        if (entity.getBattleId() != null && BattleRegistry.getBattle(entity.getBattleId()) instanceof PokemonBattle begun) {
            fight = begun;
            read = still = 0;
            out = null;
            return;
        }
        if (run.ticks % 40 == 0 && entity.position().distanceToSqr(at) > STRAY * STRAY && !entity.isBusy()) entity.teleportTo(at.x, at.y, at.z);
        if (!met && player != null && !run.busy(player) && entity.distanceToSqr(player) < MEETS * MEETS) {
            met = true;
            run.title(player, "Starcrowned " + species.getName(), "Put out its three stars", 60);
            run.sound(SoundEvents.BELL_RESONATE, 0.7f);
        }
    }

    /**
     * Whether its body has gone: from loaded ground, which nothing here does to it, or in a battle with its ground, when the player has fallen off
     * the isle and been put back in camp. Cobblemon would wait for it for ever. It is set down again, so that neither a battle nor the hunt hangs on it.
     */
    private boolean vanished(ExpeditionRun run, ServerLevel level) {
        boolean here = body == null || level.getEntity(body) != null || fight == null && !level.isPositionEntityTicking(BlockPos.containing(at));
        missing = here ? 0 : missing + 1;
        if (missing < GONE) return false;
        LOG.warn("Expedition hunt for slot {}: the boss {} vanished and is set down again", run.where.slot(), species.getName());
        hide(run, level);
        missing = 0;
        return true;
    }

    /** Reads the battle on; true while it lasts. Once a star is out and the last of it has been shown, the battle is broken off. */
    private boolean bout(ExpeditionRun run) {
        var log = fight.getShowdownMessages();
        for (; read < log.size(); read++) {
            for (var line : log.get(read).split("\n")) {
                var star = BossCrown.starOut(line);
                if (star == null || out != null) continue;
                out = star;
                outAt = run.ticks;
            }
        }
        if (BattleRegistry.getBattle(fight.getBattleId()) == null) return false;
        if (out == null) return true;
        still = fight.getDispatches().isEmpty() ? still + 1 : 0;
        if (still < STILL && run.ticks - outAt < LONGEST) return true;
        if (run.unique != null) run.unique.stopped(fight.getBattleId());
        fight.stop();
        return false;
    }

    /** The bout was lost or left: it gathers itself, and what it had lost in this bout comes back. */
    private void gather(ExpeditionRun run, ServerLevel level) {
        windedUntil = 0;
        if (body != null && level.getEntity(body) instanceof PokemonEntity entity) freshen(entity.getPokemon());
        run.say(species.getName() + " gathers itself. " + (stars == 1 ? "Its last star burns" : stars + " stars burn") + " as bright as before.", ChatFormatting.RED);
    }

    /** A star is out: away to another isle, guarding against what hurt it. */
    private void flee(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        stars--;
        var learned = out.learned();
        if (!learned.isEmpty() && !guards.contains(learned)) guards.add(learned);
        else learned = "";
        var from = isle;
        fled = at;
        if (body != null && level.getEntity(body) instanceof PokemonEntity entity) {
            pokemon = entity.getPokemon();                                                    // the one its chunk may have brought back
            fled = entity.position();
        }
        hide(run, level);
        settle(run, from, FLIGHT);
        int bridges = Math.max(1, ExpeditionLayout.distances(from.cell(), run.layout().bridges()).getOrDefault(isle.cell(), 1));
        int time = BREATH + PER_BRIDGE * bridges;
        windedUntil = run.ticks + time;
        trailUntil = run.ticks + TRAIL;
        LOG.info("Expedition hunt for slot {}: the boss {} lost a star, guards {} and fled {} bridges to {}", run.where.slot(), species.getName(), guards, bridges, isle.name());
        if (player == null) return;
        ExpeditionMarks.burst(level, player, fled);
        run.title(player, stars == 1 ? "One star left" : stars + " stars left", species.getName() + " flees to " + isle.name() + ", " + run.toward(player, at), 60);
        run.sound(SoundEvents.TRIDENT_THUNDER.value(), 1.5f);
        run.say("A star goes out, and " + species.getName() + " flees to " + isle.name() + ", " + run.toward(player, at) + "."
                + (learned.isEmpty() ? "" : " It guards against " + learned + " moves now.")
                + " Reach it within " + clock(time) + " and it will still be winded.", ChatFormatting.GOLD);
    }

    /** What the player reads over the hotbar while it is still out of breath. */
    private void countdown(ExpeditionRun run, ServerPlayer player) {
        int left = windedUntil - run.ticks;
        if (left < 0 || run.rides.riding()) return;
        if (left == 0) run.hint(species.getName() + " has its breath back");
        else if (left % 20 == 0) run.hint(species.getName() + " is winded for " + clock(left) + "  \u00b7  " + run.toward(player, at));
    }

    static String clock(int ticks) { return ticks / 1200 + ":" + String.format(java.util.Locale.ROOT, "%02d", ticks / 20 % 60); }

    private void stand(ExpeditionRun run, ServerLevel level) {
        var entity = new PokemonEntity(level, pokemon(run), CobblemonEntities.POKEMON);
        freshen(pokemon);
        entity.setGlowingTag(true);
        entity.setInvulnerable(true);
        entity.moveTo(at.x, at.y, at.z, run.random.nextFloat() * 360f, 0f);
        entity.setPersistenceRequired();
        entity.addTag(run.tag);
        body = entity.getUUID();
        if (!level.addFreshEntity(entity)) body = null;
        else {
            LOG.info("Expedition hunt for slot {}: the boss {} stands on {} at {}", run.where.slot(), species.getName(), isle.name(), ExpeditionRun.at(at));
            run.tell("island.boss", null);
        }
    }

    /** A Pokemon was knocked out; true when it was this one. */
    boolean fainted(ExpeditionRun run, UUID id) {
        if (!fights(id)) return false;
        beaten = true;
        crown.hide(run);
        fight = null;
        body = null;
        stars = 0;
        LOG.info("Expedition hunt for slot {}: the boss {} was beaten", run.where.slot(), species.getName());
        var player = run.player();
        if (player != null) {
            ExpeditionMarks.burst(player.serverLevel(), player, at);
            run.title(player, "The last star is out", "Starcrowned " + species.getName() + " is beaten", 70);
        }
        run.say("Starcrowned " + species.getName() + " is beaten.", ChatFormatting.GOLD);
        run.sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        run.spoils();
        return true;
    }

    private void hide(ExpeditionRun run, ServerLevel level) {
        crown.hide(run);
        if (body == null) return;
        run.gone.add(body);                                                                   // one whose chunk is not loaded goes as it loads
        var entity = level.getEntity(body);
        body = null;
        if (entity != null) entity.discard();
    }

    @Override public void end(ExpeditionRun run, ServerPlayer player) {
        var server = AscensionApi.server();
        var level = server == null ? null : server.getLevel(run.dimension);
        if (fight != null && BattleRegistry.getBattle(fight.getBattleId()) != null) fight.stop();
        fight = null;
        if (level != null) hide(run, level);
    }

    @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
        if (beaten) return;
        if (run.ticks < trailUntil && !calm) ExpeditionMarks.ribbon(level, player, fled.add(0, 6, 0), at.add(0, 6, 0), Math.min(48, fled.distanceTo(at)), List.of(STAR, ExpeditionMarks.WHITE));
        var entity = body != null && level.getEntity(body) instanceof PokemonEntity here ? here : null;
        var where = entity == null ? at : entity.position();
        double away = where.distanceTo(player.position());
        if (fight == null && away > 14 && away <= run.sight()) ExpeditionMarks.beam(level, player, where, STAR, run.ticks, calm);
        if (entity != null && away < 48) crown(run, level, player, entity, calm);
    }

    /** Its crown, with sparks over the stars that burn. The star that goes out in a bout goes dark there and then. */
    private void crown(ExpeditionRun run, ServerLevel level, ServerPlayer player, PokemonEntity entity, boolean calm) {
        int burning = stars - (out == null || fight == null ? 0 : 1);
        boolean modelled = ExpeditionCrown.modelled();
        if (modelled) crown.show(run, level, entity, burning);
        for (int i = 0; i < burning; i++) {
            var star = ExpeditionCrown.at(i, run.ticks, entity.position(), entity.getBbWidth(), entity.getBbHeight());
            if (!modelled) level.sendParticles(player, CORE, true, star.x, star.y, star.z, 1, 0, 0, 0, 0);
            if (!calm && run.ticks % 12 == 0) level.sendParticles(player, ParticleTypes.END_ROD, false, star.x, star.y, star.z, 0, 0, -0.03, 0, 1);
        }
    }

    Placed isle() { return isle; }

    String name() { return species.getName(); }

    Vec3 at() { return at; }

    String state() {
        return species.getName() + (beaten ? " beaten" : " with " + stars + " stars on " + isle.name() + " at " + ExpeditionRun.at(at) + (body == null ? " (not set down)" : "") + ", guards " + guards)
                + (fight == null ? "" : ", fighting");
    }

    /** For the test command: what it fights with. */
    String moves() {
        return pokemon == null ? "none yet" : String.join(", ", pokemon.getMoveSet().getMoves().stream().map(m -> m.getTemplate().getName()).toList()) + "; health "
                + pokemon.getCurrentHealth() + " of " + pokemon.getMaxHealth();
    }
}
