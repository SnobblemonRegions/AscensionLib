package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.battle.ProfileZones;
import com.cobbleascend.domain.Rarity;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The boss of a Hunted run. It crosses the map an isle at a time toward its prey, says how close it is, and when it stands on the same isle it
 * comes for them and starts the fight itself. Beaten, it is gone for good; if it wins, or the player gets away, it is back in two minutes.
 *
 * <p>Threat model: it is fought and never caught (it is not one of the run's wilds, so no ball can hold it). It never comes to the camp, nor to an
 * isle behind a secret bridge, so there is always somewhere to rest; it leaves alone whoever rides, fights or has just fought. It is one Pokemon for
 * the whole run and is healed when it slips away, so it cannot be worn down over many short fights. Its beating counts once,
 * and pays what any Charter's boss drops.
 */
final class ExpeditionStalker implements Part {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    /** Ticks: before it sets out, on each isle, before it follows off an isle, before it comes back, and to rest after any fight. */
    private static final int SETS_OUT = 1200, CROSSES = 240, FOLLOWS = 60, RETURNS = 2400, REST = 200;
    /** Ticks it is seen before it can strike, and after which it no longer cares for walls. */
    private static final int WARNS = 60, LEAPS = 400;
    private static final double STRIKES = 5, NEAR = 12, FAR = 26;
    private static final int LEVEL = 100, HARDER = 2;
    private static final float SIZE = 1.5f;

    private Species species;
    private Pokemon pokemon;
    private Placed isle;
    private UUID body, fight;
    private int next = SETS_OUT, came;
    private boolean beaten;

    @Override public String told() { return "Something hunts you here. It never comes to the camp, and it cannot be caught."; }

    @Override public void begin(ExpeditionRun run) {
        species = run.habitats.hunter(run.random).species();
        isle = lair(run);
    }

    /** The open isle farthest from the player's. */
    private static Placed lair(ExpeditionRun run) {
        var far = ExpeditionLayout.distances(run.isle.cell(), run.layout().bridges());
        return run.places.open().stream().max(Comparator.comparingInt(p -> far.getOrDefault(p.cell(), 0))).orElse(run.isle);
    }

    boolean is(UUID entity) { return entity.equals(body); }

    boolean fights(UUID id) { return !beaten && pokemon != null && pokemon.getUuid().equals(id); }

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

    /** Hurries it to the player's isle, for the test command. */
    void hurry(ExpeditionRun run) {
        next = run.ticks;
        if (body == null && !run.isle.camp()) isle = run.isle;
    }

    /** A Pokemon was knocked out; true when it was this one. */
    boolean fainted(ExpeditionRun run, UUID id) {
        if (!fights(id)) return false;
        beaten = true;
        body = null;
        fight = null;
        LOG.info("Expedition hunt for slot {}: the hunter {} was beaten", run.where.slot(), species.getName());
        run.say("The hunter, " + species.getName() + ", is beaten. Nothing follows you now.", ChatFormatting.GOLD);
        run.sound(SoundEvents.PLAYER_LEVELUP, 0.8f);
        run.spoils();
        return true;
    }

    @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (beaten) return;
        if (fight != null) {
            if (BattleRegistry.getBattle(fight) != null) return;
            fight = null;
            slip(run, level, player);
            return;
        }
        if (player == null || run.rides.riding()) {
            hide(run, level);
            next = Math.max(next, run.ticks + FOLLOWS);
            return;
        }
        if (run.busy(player)) {
            next = Math.max(next, run.ticks + REST);
            came = Math.max(came, run.ticks + REST - WARNS);
            return;
        }
        if (body == null) cross(run, level, player);
        else close(run, level, player);
    }

    /** An isle nearer, or onto the player's own. */
    private void cross(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (run.ticks < next) return;
        next = run.ticks + CROSSES;
        var far = ExpeditionLayout.distances(run.isle.cell(), run.layout().bridges());
        if (run.isle.camp() || run.layout().secret(run.isle.cell()) || !far.containsKey(isle.cell())) return;
        if (!isle.equals(run.isle)) {
            var step = Stream.concat(run.places.beside(isle).stream(), Stream.of(run.isle).filter(p -> far.get(isle.cell()) == 1))
                    .min(Comparator.comparingInt(p -> far.getOrDefault(p.cell(), 99))).orElse(null);
            if (step == null || far.getOrDefault(step.cell(), 99) >= far.get(isle.cell())) return;
            isle = step;
        }
        if (!isle.equals(run.isle)) {
            int left = far.get(isle.cell());
            if (left > 3) return;
            var at = new Vec3(run.camp.getX() + isle.cell().x() * AtlasExpedition.SPACING, 0, run.camp.getZ() + isle.cell().z() * AtlasExpedition.SPACING);
            run.hint("The hunter is " + left + (left == 1 ? " isle" : " isles") + " away, " + run.way(at.x - player.getX(), at.z - player.getZ()));
            run.sound(SoundEvents.WARDEN_HEARTBEAT, 1.3f - left * 0.2f);
            return;
        }
        var place = IntStream.range(0, 12).mapToObj(i -> run.places.stop(isle)).filter(p -> p != null).max(Comparator.comparingDouble(p -> {
            double from = p.at(run.camp).distanceTo(player.position());
            return from < NEAR ? from - 100 : from > FAR ? -from : from;
        })).orElse(null);
        if (place == null || !level.isPositionEntityTicking(BlockPos.containing(place.at(run.camp)))) return;
        stand(run, level, player, place);
    }

    private void stand(ExpeditionRun run, ServerLevel level, ServerPlayer player, Place place) {
        var at = place.at(run.camp);
        var entity = new PokemonEntity(level, pokemon(run), CobblemonEntities.POKEMON);
        entity.setGlowingTag(true);
        entity.moveTo(at.x, at.y, at.z, 0f, 0f);
        entity.setPersistenceRequired();
        entity.addTag(run.tag);
        if (!level.addFreshEntity(entity)) return;
        body = entity.getUUID();
        came = run.ticks;
        run.title(player, "Hunted", species.getName() + ", " + run.toward(player, at), 40);
        run.sound(SoundEvents.WARDEN_ROAR, 1.2f);
        LOG.info("Expedition hunt for slot {}: the hunter {} stands on {}", run.where.slot(), species.getName(), isle.name());
    }

    /** It comes for the player, and strikes when it is near enough. */
    private void close(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        if (!(level.getEntity(body) instanceof PokemonEntity entity) || !isle.equals(run.isle)) {
            hide(run, level);
            next = run.ticks + FOLLOWS;
            return;
        }
        if (entity.isBattling() || entity.isBusy()) return;
        int seen = run.ticks - came;
        if (seen < WARNS) return;
        if (seen > LEAPS) entity.teleportTo(player.getX(), player.getY(), player.getZ());
        if (seen > LEAPS || entity.distanceToSqr(player) <= STRIKES * STRIKES) strike(run, level, player, entity);
        else if (run.ticks % 10 == 0) entity.getNavigation().moveTo(player, 1.2);
    }

    private void strike(ExpeditionRun run, ServerLevel level, ServerPlayer player, PokemonEntity entity) {
        if (BattleBuilder.INSTANCE.pve(player, entity) instanceof SuccessfulBattleStart started) {
            fight = started.getBattle().getBattleId();
            run.sound(SoundEvents.WARDEN_SONIC_BOOM, 0.8f);
        } else slip(run, level, player);                                                  // nobody left to fight it: it has already won
    }

    /** It leaves, whole again, for the far end of the map. */
    private void slip(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
        hide(run, level);
        pokemon.heal();
        isle = lair(run);
        next = run.ticks + RETURNS;
        if (player != null) run.say("The hunter slips away. It will be back.", ChatFormatting.RED);
    }

    private void hide(ExpeditionRun run, ServerLevel level) {
        if (body == null) return;
        run.gone.add(body);                                                               // one whose chunk is not loaded goes as it loads
        var entity = level.getEntity(body);
        body = null;
        if (entity == null) return;
        var player = run.player();
        if (player != null) ExpeditionMarks.puff(level, player, entity.position());
        entity.discard();
    }

    @Override public void end(ExpeditionRun run, ServerPlayer player) {
        var server = AscensionApi.server();
        var level = server == null ? null : server.getLevel(run.dimension);
        var battle = fight == null ? null : BattleRegistry.getBattle(fight);
        if (battle != null) battle.stop();
        if (level != null) hide(run, level);                                             // elsewhere its body goes as it loads: no run has its tag
    }

    Placed isle() { return isle; }

    String name() { return species.getName(); }

    @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
        if (body != null && fight == null && level.getEntity(body) instanceof PokemonEntity entity)
            ExpeditionMarks.ring(level, player, entity.position(), ExpeditionMarks.RED, run.ticks, calm ? 8 : 16, 1.8);
    }

    String state(ExpeditionRun run) {
        return species.getName() + (beaten ? " beaten" : body != null ? " here on " + isle.name() : " on " + isle.name() + ", next in " + (next - run.ticks) / 20 + " s");
    }
}
