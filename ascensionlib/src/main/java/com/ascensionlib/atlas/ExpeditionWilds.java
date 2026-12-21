package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.web.WebUi;
import com.ascensionlib.battle.ProfileZones;
import com.ascensionlib.scout.ScoutEncounters;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleFaintedEvent;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The wild Pokemon of a running expedition: set down on its islands when its owner arrives, gone when the owner takes the way home,
 * caught no more often than the Charter allows, and hunted on the terms of its modifiers ({@link CharterRun}).
 *
 * <p>Threat model: a run is worth as many Pokemon as its Charter says and no more.
 * <ul>
 * <li>Two balls in the air for the last catch: a catch is reserved when a ball's result is rolled, not when it lands.</li>
 * <li>A Pokemon captured and also saved with its chunk (a crash), or left over from an old run: every wild carries its run's tag, and a tagged
 * Pokemon whose run is not running is removed as it loads. Runs live in memory, so a restart ends them all.</li>
 * <li>Each wild is set down once and never again, so an unloaded one is never made twice.</li>
 * <li>Another player brought in by command: only the run's owner's balls can capture its wilds.</li>
 * <li>Cobblemon's own spawning and fishing would add Pokemon outside the limit, so neither happens in the atlas worlds.</li>
 * <li>Few Balls: a ball counts as it enters the world from the owner's hand, hit or miss, and only a counted ball can capture.</li>
 * <li>Skittish: a wild's turns add up over every battle it fights, so walking out and starting again does not reset them. A ball that misses it
 * outside battle is a turn too, or catching without a fight would cost nothing (in a battle the throw is already a turn).</li>
 * <li>Spooked: a knockout in battle and a ball that hits and fails both scare others; hitting a wild in the world scares nothing and pays
 * nothing.</li>
 * <li>Short Night: counted in server ticks from arrival, and it runs on while the player is away or offline.</li>
 * <li>Blind: asked where every Scouter is spent, so the command, the page and the battle cannot get round it.</li>
 * </ul>
 *
 * <p>The hunt (docs/CHARTERS-HUNT-DRAFT.md): three tracks and a Quarry per run, all in this run's memory.
 * <ul>
 * <li>A second bonus catch: the Quarry's catch is its own single reservation, taken like any ball's, so two balls in the air cannot both have it.</li>
 * <li>Reading a track twice, or another player's: a track is read once, only by the run's owner, standing next to it, and the clue it gives is the
 * next one in line, so the order players walk in cannot skip one.</li>
 * <li>Lighting a star without finishing: the star is lit by the server only when the run has seen the Quarry caught or knocked out, and once
 * (one operation ID per Charter). Leaving, the night ending, a flight of the Quarry or a restart leave it dark.</li>
 * <li>The Quarry set down early or twice: it is added to the waiting wilds only when the last track is read, and set down once like any wild.</li>
 * <li>Spooked scaring away the Quarry, or Skittish taking it too soon: the Quarry is never scared off, and flees after twice the turns.</li>
 * <li>A rarity floor that makes the rarest odds likelier: the floor only raises a lower draw ({@code RankedProgression.rateWildWithFloor}).</li>
 * </ul>
 */
final class ExpeditionWilds {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    private static final String TAG = "ascensionlib.expedition.";
    private static final int PER_TICK = 2, STRAY = 20;
    /** How often each kind of wild is drawn, by the spawn pool's own bucket names; far kinder to rare ones than the open world is. */
    private static final Map<String, Integer> BUCKETS = Map.of("common", 60, "uncommon", 28, "rare", 10, "ultra-rare", 2);
    /** One species is drawn at most this often in a run, so long as there are others. */
    private static final int REPEATS = 3;

    private record Candidate(Species species, String bucket) {}

    /** A wild still to be set down. {@code floor} (null for none) is the rarity it is never rated below; {@code quarry} marks the hunt's Quarry. */
    private record Wild(Vec3 at, ResourceLocation species, int level, int tier, Rarity floor, boolean quarry) {}

    /** A wild that has been set down: its spot, the Pokemon in the body, and the turns it has fought. */
    private record Placed(Wild wild, UUID pokemon, ExpeditionHunt.Turns turns) {}

    /** A ball that hit a wild and will not hold it, until it has broken open: the wild's body, and whether the throw was a battle's turn. */
    private record Miss(Entity ball, UUID wild, boolean inBattle) {}

    /** The terms of a Charter with no modifiers, which an operator's visit hunts under. */
    static final CharterRun PLAIN = new CharterRun(20, 5, 2, 0, 1, -1, 0, 0, 0, 0, false, null);

    private static final class Run {
        final UUID owner;
        final AtlasIsland.Island where;
        final AtlasExpedition.Ground ground;
        final CharterRun terms;
        final String tag = TAG + UUID.randomUUID();
        final ResourceKey<Level> dimension;
        final ExpeditionHunt.Catches catches;
        final ExpeditionHunt.Balls throwsAllowed;
        final ExpeditionHunt.Scouts scouts;
        /** Charter tier, which sets the Quarry's rarity floor. */
        final int charterTier;
        /** Lights the star the Charter was set in, once the hunt is finished; null where there is no star (an operator's visit). */
        final Runnable onCharted;
        /** The tracks, where they stand in the world, and which have been read. Null where no track could be placed. */
        List<Track> tracks = List.of();
        final Set<Integer> read = new HashSet<>();
        /** The Quarry, until its last track is read it is only planned. */
        Wild quarry;
        UUID quarryBody;
        String quarryName = "";
        Vec3 quarryAt;
        ExpeditionHunt.Trail trail;
        /** Balls whose catch is the Quarry's own. */
        final Set<UUID> heldQuarry = new HashSet<>();
        /** The star the Charter was set in (null for an operator's visit), the clues read so far in reading order, how the hunt ended, and the panel. */
        String starId;
        final List<String> clues = new ArrayList<>();
        HuntPanel.Outcome outcome = HuntPanel.Outcome.HUNTING;
        String lastPanel = "";
        boolean panelOpen, panelTried;
        final ExpeditionHunt.Catches quarryCatch = new ExpeditionHunt.Catches(1);
        boolean quarryLost, finished;
        /** The rarity each set-down wild would be caught as, by body, worked out once. */
        final Map<UUID, Rarity> rarities = new HashMap<>();
        final List<Wild> waiting = new ArrayList<>();
        /** By the body's entity ID. */
        final Map<UUID, Placed> out = new LinkedHashMap<>();
        /** Bodies scared off or fled. One whose chunk was unloaded at the time goes when it next loads. */
        final Set<UUID> gone = new HashSet<>();
        /** Balls that hold a reserved catch, until they capture or vanish. */
        final Map<UUID, Entity> held = new HashMap<>();
        /** Balls that failed and have not broken open yet, by ball. */
        final Map<UUID, Miss> missed = new LinkedHashMap<>();
        int ticks;

        Run(UUID owner, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms, int charterTier, Runnable onCharted) {
            this.owner = owner;
            this.where = where;
            this.ground = ground;
            this.terms = terms;
            this.charterTier = charterTier;
            this.onCharted = onCharted;
            this.dimension = where.sky().dimension;
            this.catches = new ExpeditionHunt.Catches(terms.catches());
            this.throwsAllowed = new ExpeditionHunt.Balls(terms.ballLimit());
            this.scouts = new ExpeditionHunt.Scouts(terms.scoutLimit(), terms.scoutCost());
        }

        boolean has(UUID pokemon) { return out.values().stream().anyMatch(placed -> placed.pokemon().equals(pokemon)); }
    }

    /** By owner. */
    private static final Map<UUID, Run> RUNS = new HashMap<>();

    /** A track in the world: where it stands, absolute. */
    private record Track(String island, Vec3 at) {}

    /** How near the owner must stand to read a track, and how tall the markers are. */
    private static final double READ_RANGE = 2.5;
    private static final int BEAM = 16;
    private static final double SPARKLE_RANGE = 32;
    // a shaft is bright at its foot and pales as it climbs (the concept board's shaded light shaft); two bands are enough to read as shading
    private static final ParticleOptions TRACK_FOOT = new DustParticleOptions(new Vector3f(1f, 0.78f, 0.2f), 2.4f);
    private static final ParticleOptions TRACK_TOP = new DustParticleOptions(new Vector3f(1f, 0.95f, 0.7f), 1.6f);
    private static final ParticleOptions QUARRY_FOOT = new DustParticleOptions(new Vector3f(1f, 0.2f, 0.3f), 2.6f);
    private static final ParticleOptions QUARRY_TOP = new DustParticleOptions(new Vector3f(1f, 0.7f, 0.75f), 1.7f);
    private static final ParticleOptions TRACK_RING = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.35f), 0.9f);
    private static final ParticleOptions QUARRY_RING = new DustParticleOptions(new Vector3f(1f, 0.3f, 0.4f), 0.9f);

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
        ScoutEncounters.wildTerms(new ScoutEncounters.WildTerms() {
            @Override public int cost(UUID player, UUID pokemon) {
                var run = RUNS.get(player);
                return run != null && run.has(pokemon) ? run.scouts.cost(pokemon) : 1;
            }

            @Override public void revealed(UUID player, UUID pokemon) {
                var run = RUNS.get(player);
                if (run != null && run.has(pokemon)) run.scouts.revealed(pokemon);
            }
        });
    }

    /** An operator's visit: a hunt as a tier I Charter with no modifiers would be, and no star to light. */
    static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms) {
        start(player, where, ground, terms, 1, null, null);
    }

    /**
     * Begins a run for the player standing on their expedition, ending the one they had. {@code onCharted} lights the star the Charter was set in;
     * it runs once, when the Quarry is caught or beaten, and never otherwise.
     */
    static void start(ServerPlayer player, AtlasIsland.Island where, AtlasExpedition.Ground ground, CharterRun terms, int charterTier, Runnable onCharted, String starId) {
        end(player.getServer(), player.getUUID());
        var candidates = candidates(where.type());
        if (candidates.isEmpty()) {
            LOG.error("No wild {} species to set on an expedition", where.type());
            return;
        }
        var random = new Random();
        var run = new Run(player.getUUID(), where, ground, terms, Math.max(1, charterTier), onCharted);
        run.starId = starId;
        var drawn = new HashMap<Species, Integer>();
        var camp = where.centre();
        var layout = ground.plan().layout();
        var spots = ground.spots();
        var planned = ExpeditionHunt.plan(layout, spots, terms.wilds(), random);
        for (var spot : planned) {
            var pick = draw(candidates, drawn, random);
            drawn.merge(pick.species(), 1, Integer::sum);
            var at = new Vec3(camp.getX() + spot.x() + 0.5, camp.getY() + spot.y(), camp.getZ() + spot.z() + 0.5);
            run.waiting.add(new Wild(at, pick.species().getResourceIdentifier(), ExpeditionHunt.level(random),
                    ExpeditionHunt.tier(terms.rarityHalves(), random), null, false));
        }
        planHunt(run, layout, spots, planned, camp, candidates, random);
        RUNS.put(run.owner, run);
        player.sendSystemMessage(Component.literal(run.waiting.size() + " wild " + capital(where.type()) + " Pokemon are about. You may catch "
                + terms.catches() + ".").withStyle(ChatFormatting.GREEN));
        if (run.trail != null)
            player.sendSystemMessage(Component.literal("A Quarry hides on this island. Find its " + run.tracks.size()
                    + " tracks (gold beams) to learn where, then catch or beat it to chart the star.").withStyle(ChatFormatting.AQUA));
        var costs = costs(terms);
        if (!costs.isEmpty()) player.sendSystemMessage(Component.literal(String.join(" ", costs)).withStyle(ChatFormatting.GOLD));
        LOG.info("Expedition hunt for slot {}: {} wild {}, {}", where.slot(), run.waiting.size(), where.type(), terms);
    }

    /** Where the tracks stand and what the Quarry is: a rare species at level 100, never Legendary or Mythical, rated no lower than the floor. */
    private static void planHunt(Run run, ExpeditionLayout layout, Map<String, List<ExpeditionHunt.Spot>> spots,
                                 List<ExpeditionHunt.Spot> taken, BlockPos camp, List<Candidate> candidates, Random random) {
        var trail = ExpeditionHunt.trail(layout, spots, taken, random);
        if (trail == null) {
            run.finished = true;                                                      // nothing to hunt on this ground: the star is the player's
            if (run.onCharted != null) lightStar(run);
            return;
        }
        var rare = candidates.stream().filter(c -> c.bucket().equals("rare") || c.bucket().equals("ultra-rare")).toList();
        var pool = rare.isEmpty() ? candidates : rare;
        var pick = pool.get(random.nextInt(pool.size()));
        var at = new Vec3(camp.getX() + trail.den().x() + 0.5, camp.getY() + trail.den().y(), camp.getZ() + trail.den().z() + 0.5);
        run.trail = trail;
        run.quarryAt = at;
        run.quarryName = pick.species().getName();
        run.quarry = new Wild(at, pick.species().getResourceIdentifier(), 100, ExpeditionHunt.tier(run.terms.rarityHalves(), random),
                ExpeditionHunt.quarryFloor(run.charterTier), true);
        var tracks = new ArrayList<Track>();
        for (var track : trail.tracks())
            tracks.add(new Track(track.island(), new Vec3(camp.getX() + track.at().x() + 0.5, camp.getY() + track.at().y(), camp.getZ() + track.at().z() + 0.5)));
        run.tracks = List.copyOf(tracks);
        if (run.tracks.isEmpty()) run.waiting.add(run.quarry);
    }

    /** The star lights, once: the store makes sure a repeat changes nothing, and a failure leaves it dark rather than breaking the run. */
    private static void lightStar(Run run) {
        try {
            run.onCharted.run();
        } catch (RuntimeException failure) {
            LOG.error("Could not chart the star for slot {}", run.where.slot(), failure);
        }
    }

    /** The hunt is won: the Quarry was caught or beaten. */
    private static void finish(MinecraftServer server, Run run, String how) {
        if (run.finished) return;
        run.finished = true;
        run.outcome = how.equals("caught") ? HuntPanel.Outcome.CAUGHT : HuntPanel.Outcome.BEATEN;
        var player = server.getPlayerList().getPlayer(run.owner);
        LOG.info("Expedition hunt for slot {}: the Quarry {} {}", run.where.slot(), run.quarryName, how);
        if (run.onCharted != null) lightStar(run);
        if (player == null) return;
        panel(server, run);
        boolean star = run.onCharted != null;
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(star ? "Star charted" : "Hunt complete").withStyle(ChatFormatting.GOLD)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("The Quarry, " + run.quarryName + ", was " + how)
                .withStyle(ChatFormatting.YELLOW)));
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1f);
        player.sendSystemMessage(Component.literal("The Quarry, " + run.quarryName + ", was " + how + ". "
                + (star ? "The star is charted." : "Hunt complete.")).withStyle(ChatFormatting.GOLD));
    }

    /** True while there is a Quarry still to catch or beat, so one catch of its own may be thrown for after the Charter's are spent. */
    private static boolean quarryOpen(Run run) {
        return run.quarryBody != null && !run.finished && !run.quarryLost && !run.quarryCatch.spent();
    }

    /** What this run takes from the player, a sentence for each. */
    private static List<String> costs(CharterRun terms) {
        var out = new ArrayList<String>();
        if (terms.ballLimit() > 0) out.add("You may throw " + terms.ballLimit() + " Poke Balls.");
        if (terms.minuteLimit() > 0) out.add("The night ends in " + terms.minuteLimit() + " minutes.");
        if (terms.wildsPerKnockout() > 0) out.add("Each knockout or missed ball scares " + terms.wildsPerKnockout() + " more away.");
        if (terms.fleeAfterTurns() > 0) out.add("A wild flees after " + terms.fleeAfterTurns() + " turns, and a missed ball is one.");
        if (terms.scoutLimit() == 0) out.add("No Scouters work here.");
        else if (terms.scoutLimit() > 0) out.add("You may scout " + terms.scoutLimit() + " wilds.");
        else if (terms.scoutCost() > 1) out.add("Scouting costs " + terms.scoutCost() + " Scouters.");
        return out;
    }

    /** Ends the player's run, if any: its wilds go, and nothing more of it can be caught. */
    static void end(MinecraftServer server, UUID owner) {
        var run = RUNS.remove(owner);
        if (run == null) return;
        var leaver = server.getPlayerList().getPlayer(owner);
        if (leaver != null && run.panelOpen) {
            WebUi.emitTo(leaver, PANEL, "hunt", "{\"on\":false}");               // a bridge that cannot close the layer still empties it
            WebUi.closeLayer(leaver, PANEL);
        }
        if (!run.finished && !run.quarryLost && run.onCharted != null && leaver != null)
            leaver.sendSystemMessage(red("The hunt is over, and the star stays dark."));
        var level = server.getLevel(run.dimension);
        if (level == null) return;
        for (var id : run.out.keySet()) {
            run.gone.add(id);
            if (!(level.getEntity(id) instanceof PokemonEntity pokemon)) continue;          // unloaded ones go as they load
            if (pokemon.isBattling()) {
                var battle = BattleRegistry.getBattle(pokemon.getBattleId());
                if (battle != null) battle.stop();
            }
            pokemon.discard();
        }
    }

    /** Ends whatever run is on this slot's ground, which is about to be rebuilt. */
    static void endSlot(MinecraftServer server, int slot) {
        for (var run : List.copyOf(RUNS.values()))
            if (run.where.slot() == slot) end(server, run.owner);
    }

    static void forget() { RUNS.clear(); }

    /** For the test command: the player's run again, on the same ground, under other terms. False when they have none. */
    static boolean restart(ServerPlayer player, UnaryOperator<CharterRun> change) {
        var run = RUNS.get(player.getUUID());
        if (run == null) return false;
        start(player, run.where, run.ground, change.apply(run.terms), run.charterTier, run.onCharted, run.starId);
        return true;
    }

    /** For the test command: the player's run again, as a Charter set in this star would run it, lighting the star when the Quarry falls. */
    static boolean restartCharting(ServerPlayer player, String star, String type) {
        var run = RUNS.get(player.getUUID());
        if (run == null) return false;
        var owner = player.getUUID();
        start(player, run.where, run.ground, run.terms, run.charterTier, () -> AscensionApi.store().ifPresent(store ->
                store.chartAtlasStar(UUID.nameUUIDFromBytes(("test-chart|" + owner + "|" + star).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        owner, star, type)), star);
        return true;
    }

    /** For the test command: how the player's run stands. */
    static String state(UUID owner) {
        var run = RUNS.get(owner);
        return run == null ? "no run" : "waiting " + run.waiting.size() + ", set down " + run.out.size() + ", caught " + run.catches.caught()
                + " of " + run.catches.limit() + ", throws left " + (run.throwsAllowed.limited() ? run.throwsAllowed.left() : "any")
                + ", seconds " + run.ticks / 20 + hunt(run);
    }

    private static String hunt(Run run) {
        if (run.trail == null) return "";
        return ", tracks read " + run.read.size() + " of " + run.tracks.size() + ", quarry " + run.quarryName + (run.finished ? " (done)"
                : run.quarryLost ? " (lost)" : run.quarryBody != null ? " (out)" : run.quarryAt == null ? "" : " (hidden)")
                + " at " + (int) run.quarryAt.x + " " + (int) run.quarryAt.y + " " + (int) run.quarryAt.z
                + (run.tracks.stream().map(t -> " track " + t.island() + " " + (int) t.at().x + " " + (int) t.at().y + " " + (int) t.at().z)
                        .reduce("", String::concat));
    }

    /** Why this player, on their expedition, may not throw another ball, or null when they may. */
    static Component refusal(ServerPlayer player) {
        var run = RUNS.get(player.getUUID());
        if (run == null || !run.dimension.equals(player.level().dimension())) return null;
        if (run.catches.spent() && !quarryOpen(run)) return red("You have no catches left on this Charter.");
        return run.throwsAllowed.spent() ? red("You have no throws left on this Charter.") : null;
    }

    private static Component red(String text) { return Component.literal(text).withStyle(ChatFormatting.RED); }

    static void tick(MinecraftServer server) {
        for (var run : List.copyOf(RUNS.values())) {
            var level = server.getLevel(run.dimension);
            if (level == null || nightOver(server, run)) continue;
            run.held.entrySet().removeIf(ball -> {
                if (!ball.getValue().isRemoved()) return false;
                run.catches.release(ball.getKey());
                run.quarryCatch.release(ball.getKey());
                run.heldQuarry.remove(ball.getKey());
                return true;
            });
            brokenOpen(level, run);
            if (run.terms.fleeAfterTurns() > 0) flee(level, run);
            readTracks(server, level, run);
            setDown(level, run);
            if (run.ticks % 40 == 0) bringBack(level, run);
            if (run.ticks % 4 == 0) markers(server, level, run, run.ticks % 20 == 0);
            if (run.ticks % 20 == 0 || run.ticks == 1) panel(server, run);
        }
    }

    /**
     * The owner reads a track by standing next to it. Each is read once, in whatever order they walk; the clue is the next one in line, so the
     * third always names the island and sets the Quarry down.
     */
    private static void readTracks(MinecraftServer server, ServerLevel level, Run run) {
        if (run.trail == null || run.finished || run.quarryLost || run.read.size() >= run.tracks.size()) return;
        var player = server.getPlayerList().getPlayer(run.owner);
        if (player == null || !player.level().dimension().equals(run.dimension)) return;
        for (int i = 0; i < run.tracks.size(); i++) {
            var track = run.tracks.get(i);
            double dx = player.getX() - track.at().x, dz = player.getZ() - track.at().z;
            if (run.read.contains(i) || dx * dx + dz * dz > READ_RANGE * READ_RANGE || Math.abs(player.getY() - track.at().y) > 3) continue;
            int number = run.read.size();
            run.read.add(i);
            var last = run.read.size() == run.tracks.size();
            var clue = ExpeditionHunt.clue(Math.min(number, 2), run.quarryName, run.trail);
            run.clues.add(clue);
            panel(server, run);
            player.sendSystemMessage(Component.literal("Track " + run.read.size() + " of " + run.tracks.size() + ": "
                    + clue + (last ? " The Quarry is set down; follow the red beam." : ""))
                    .withStyle(ChatFormatting.AQUA));
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f);
            pulse(level, player, track.at());
            if (last) run.waiting.add(0, run.quarry);                                // set down once, like any wild
            return;                                                                   // one a tick is plenty
        }
    }

    /**
     * What only the owner sees, twice a second: gold beams on the tracks not yet read, a red one on the Quarry once it is out, and a sparkle in the
     * rarity colour over wilds that are Epic or better. Sent to the owner alone, so a hunt costs the other players nothing.
     */
    private static void markers(MinecraftServer server, ServerLevel level, Run run, boolean sparkles) {
        var player = server.getPlayerList().getPlayer(run.owner);
        if (player == null || !player.level().dimension().equals(run.dimension)) return;
        boolean calm = AscensionApi.calmEffects(player.getUUID());
        if (run.trail != null && !run.finished && !run.quarryLost) {
            for (int i = 0; i < run.tracks.size(); i++)
                if (!run.read.contains(i)) beam(level, player, run.tracks.get(i).at(), TRACK_FOOT, TRACK_TOP, TRACK_RING, run.ticks, calm);
            if (run.read.size() >= run.tracks.size()) {
                var at = run.quarryBody != null && level.getEntity(run.quarryBody) != null ? level.getEntity(run.quarryBody).position() : run.quarryAt;
                beam(level, player, at, QUARRY_FOOT, QUARRY_TOP, QUARRY_RING, run.ticks, calm);
                // the rarity gem over the Quarry: a small diamond of dust in its floor's colour, so the rarity is read before the fight
                var gem = new DustParticleOptions(gemColour(ExpeditionHunt.quarryFloor(run.charterTier)), 1.3f);
                double bob = Math.sin(run.ticks / 6.0) * 0.15;   // every 4 ticks: a dust speck lives about a second, so the gem is redrawn often
                for (double[] p : GEM) level.sendParticles(player, gem, true, at.x + p[0], at.y + 3.2 + bob + p[1], at.z, 1, 0, 0, 0, 0);
            }
        }
        var service = AscensionApi.service();
        if (!sparkles || service.isEmpty()) return;
        for (var entry : run.out.entrySet()) {
            if (!(level.getEntity(entry.getKey()) instanceof PokemonEntity body) || body.isBattling()) continue;
            if (body.distanceToSqr(player) > SPARKLE_RANGE * SPARKLE_RANGE) continue;
            var rarity = run.rarities.computeIfAbsent(entry.getKey(), id -> {
                try {
                    return service.get().previewWild(body.getPokemon(), Math.max(1, entry.getValue().wild().tier())).rarity();
                } catch (RuntimeException failure) {
                    return Rarity.COMMON;
                }
            });
            var colour = sparkle(rarity);
            if (colour == null) continue;
            level.sendParticles(player, new DustParticleOptions(colour, 1.2f), false, body.getX(), body.getY() + body.getBbHeight() + 0.4, body.getZ(),
                    calm ? 1 : 3, 0.25, 0.15, 0.25, 0);
        }
    }

    /** The hunt panel's page: a HUD layer of the Snobblemon GUI (layout tools/gen_ui_hunt.py there). */
    private static final String PANEL = "hunt.html";

    /**
     * Sends the hunt panel to the owner when it changed: opened at the first send (once per run; a player without the Snobblemon Client or with an old
     * one simply has no panel, and the chat lines say the same things), a short JSON only when it differs from the last, and an empty one when the hunt
     * is gone. Distances are to the nearest 5 m so a walk does not send a message every tick.
     */
    private static void panel(MinecraftServer server, Run run) {
        if (run.trail == null) return;
        var player = server.getPlayerList().getPlayer(run.owner);
        if (player == null || !player.level().dimension().equals(run.dimension)) return;
        if (!run.panelOpen) {
            if (run.panelTried) return;
            run.panelTried = true;
            run.panelOpen = WebUi.openLayer(player, PANEL);
            if (!run.panelOpen) return;
        }
        String json = HuntPanel.json(facts(player, run)).toString();
        if (json.equals(run.lastPanel)) return;
        run.lastPanel = json;
        WebUi.emitTo(player, PANEL, "hunt", json);
    }

    private static HuntPanel.Facts facts(ServerPlayer player, Run run) {
        String island = null, way = null;
        int metres = 0;
        if (run.read.size() < run.tracks.size()) {
            Track nearest = null;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < run.tracks.size(); i++) {
                if (run.read.contains(i)) continue;
                double d = run.tracks.get(i).at().distanceToSqr(player.position());
                if (d < best) { best = d; nearest = run.tracks.get(i); }
            }
            if (nearest != null) {
                island = nearest.island();
                metres = HuntPanel.metres(Math.sqrt(best));
                way = ExpeditionHunt.compass((int) (nearest.at().x - player.getX()), (int) (nearest.at().z - player.getZ()));
            }
        }
        String where = null;
        if (run.outcome == HuntPanel.Outcome.HUNTING && run.read.size() >= run.tracks.size() && run.quarryAt != null) {
            var body = run.quarryBody != null ? player.serverLevel().getEntity(run.quarryBody) : null;
            var at = body != null ? body.position() : run.quarryAt;
            where = "Out there \u00b7 " + HuntPanel.metres(Math.sqrt(at.distanceToSqr(player.position()))) + " m "
                    + ExpeditionHunt.compass((int) (at.x - player.getX()), (int) (at.z - player.getZ()));
        }
        int seconds = run.terms.minuteLimit() > 0 && run.outcome == HuntPanel.Outcome.HUNTING
                ? Math.max(0, (run.terms.minuteLimit() * 1200 - run.ticks) / 20) : 0;
        return new HuntPanel.Facts(run.starId, run.where.type(), run.quarryName, ExpeditionHunt.quarryFloor(run.charterTier).name().toLowerCase(java.util.Locale.ROOT),
                List.copyOf(run.clues), run.tracks.size(), island, metres, way, where, run.catches.caught(), run.catches.limit(), seconds, run.outcome,
                run.onCharted != null);
    }

    /** The corners and middle of a small diamond, in blocks, in the plane facing the owner roughly (the gem is a flat shape over the Quarry). */
    private static final double[][] GEM = {{0, 0.45}, {0.3, 0}, {0, -0.45}, {-0.3, 0}, {0, 0}};

    /**
     * A marker: a shaft that is bright at the foot and pale above, with a ring on the ground turning around its foot. The ring is the part that reads in
     * daylight from far away; the shaft is the part that reads at night. Sent to the owner alone.
     */
    private static void beam(ServerLevel level, ServerPlayer player, Vec3 at, ParticleOptions foot, ParticleOptions top, ParticleOptions ring, int ticks,
                             boolean calm) {
        for (int h = 0; h < BEAM; h += calm ? 3 : 1)
            level.sendParticles(player, h < BEAM / 2 ? foot : top, true, at.x, at.y + h, at.z, 1, 0.08, 0, 0.08, 0);
        int points = calm ? 6 : 12;
        double turn = ticks / 20.0;
        for (int i = 0; i < points; i++) {
            double a = turn + i * (Math.PI * 2 / points);
            level.sendParticles(player, ring, true, at.x + Math.cos(a) * 1.2, at.y + 0.15, at.z + Math.sin(a) * 1.2, 1, 0, 0, 0, 0);
        }
    }

    /** A track just read: a wide ring and rays of light, a moment to see that it counted (sent to the owner alone). */
    private static void pulse(ServerLevel level, ServerPlayer player, Vec3 at) {
        for (int i = 0; i < 24; i++) {
            double a = i * (Math.PI * 2 / 24);
            level.sendParticles(player, ParticleTypes.END_ROD, true, at.x + Math.cos(a) * 0.6, at.y + 0.3, at.z + Math.sin(a) * 0.6, 0,
                    Math.cos(a), 0.15, Math.sin(a), 0.25);
        }
        for (int i = 0; i < 6; i++) level.sendParticles(player, ParticleTypes.END_ROD, true, at.x, at.y + 0.5 + i * 0.5, at.z, 0, 0, 1, 0, 0.1);
    }

    /** The gem colour of a rarity (design/rarity-colors.json): Rare blue, Epic purple, Awakened gold, Radiant red. */
    static Vector3f gemColour(Rarity rarity) {
        var sparkle = sparkle(rarity);
        if (sparkle != null) return sparkle;
        return rarity == Rarity.RARE ? new Vector3f(0x5f / 255f, 0xb4 / 255f, 1f) : new Vector3f(0.78f, 0.78f, 0.78f);
    }

    /** The sparkle colour of a rarity (design/rarity-colors.json: Epic, Awakened, Radiant), or null for the ones that do not sparkle. */
    static Vector3f sparkle(Rarity rarity) {
        return switch (rarity) {
            case EPIC -> new Vector3f(0xaf / 255f, 0x69 / 255f, 1f);
            case LEGENDARY -> new Vector3f(1f, 0xd4 / 255f, 0x37 / 255f);
            case MYTHICAL -> new Vector3f(1f, 0x34 / 255f, 0x48 / 255f);
            default -> null;
        };
    }

    /** Counts the tick against a Short Night, warning as it runs down; true once it is over and the run with it. */
    private static boolean nightOver(MinecraftServer server, Run run) {
        run.ticks++;
        if (run.terms.minuteLimit() == 0) return false;
        int left = run.terms.minuteLimit() * 1200 - run.ticks;
        var player = server.getPlayerList().getPlayer(run.owner);
        if (left > 0) {
            var warning = left == 6000 ? "5 minutes" : left == 1200 ? "1 minute" : left == 200 ? "10 seconds" : null;
            if (warning != null && player != null) player.sendSystemMessage(red("The night ends in " + warning + "."));
            return false;
        }
        end(server, run.owner);
        LOG.info("Expedition hunt for slot {}: the night is over", run.where.slot());
        if (player != null) player.sendSystemMessage(red("The night is over, and the wild Pokemon have gone."));
        return true;
    }

    /** Wilds that have fought for as long as a Skittish run lets them break off and are gone. */
    private static void flee(ServerLevel level, Run run) {
        for (var body : List.copyOf(run.out.keySet())) {
            if (!(level.getEntity(body) instanceof PokemonEntity pokemon) || !pokemon.isBattling()) continue;
            var battle = BattleRegistry.getBattle(pokemon.getBattleId());
            var placed = run.out.get(body);
            if (battle != null && placed.turns().played(battle.getBattleId(), battle.getTurn()) >= patience(run, placed))
                leaves(level, run, body);
        }
    }

    /** How many turns a Skittish run lets this wild fight: the Quarry, which is worth the hunt, lasts twice as long. */
    private static int patience(Run run, Placed placed) {
        return run.terms.fleeAfterTurns() * (placed.wild().quarry() ? 2 : 1);
    }

    /** A wild that has had enough breaks off and is gone. */
    private static void leaves(ServerLevel level, Run run, UUID body) {
        if (!(level.getEntity(body) instanceof PokemonEntity pokemon)) return;
        var name = pokemon.getPokemon().getSpecies().getName();
        var was = run.out.get(body);
        if (was != null && was.wild().quarry()) {
            run.quarryLost = true;
            run.outcome = HuntPanel.Outcome.LOST;
        }
        run.out.remove(body);
        run.gone.add(body);
        if (pokemon.isBattling()) {
            var battle = BattleRegistry.getBattle(pokemon.getBattleId());
            if (battle != null) battle.stop();
        }
        pokemon.discard();
        LOG.info("Expedition hunt for slot {}: {} fled after {} turns", run.where.slot(), name, run.terms.fleeAfterTurns());
        var player = level.getServer().getPlayerList().getPlayer(run.owner);
        if (player != null) player.sendSystemMessage(red(run.quarryLost && was != null && was.wild().quarry()
                ? "The Quarry got away. The star stays dark." : "The wild " + name + " fled."));
    }

    /** Balls that failed and have now broken open cost what a Skittish or Spooked run takes for a miss. */
    private static void brokenOpen(ServerLevel level, Run run) {
        for (var each = run.missed.values().iterator(); each.hasNext(); ) {
            var miss = each.next();
            if (!miss.ball().isRemoved()) continue;
            each.remove();
            var placed = run.out.get(miss.wild());
            if (run.terms.wildsPerKnockout() > 0) scare(level.getServer(), run, miss.wild(), "miss");
            if (run.terms.fleeAfterTurns() > 0 && !miss.inBattle() && placed != null
                    && placed.turns().miss() >= patience(run, placed)) leaves(level, run, miss.wild());
        }
    }

    /** A wild of a run was knocked out. */
    private static void fainted(BattleFaintedEvent event) {
        var pokemon = event.getKilled().getOriginalPokemon().getUuid();
        for (var run : RUNS.values()) {
            var quarry = new boolean[1];
            if (!run.out.values().removeIf(placed -> {
                boolean match = placed.pokemon().equals(pokemon);
                if (match) quarry[0] = placed.wild().quarry();
                return match;
            })) continue;
            var server = AscensionApi.server();
            if (server == null) return;
            if (quarry[0]) finish(server, run, "beaten");                       // the Quarry scares nothing away: the hunt is over
            else if (run.terms.wildsPerKnockout() > 0) scare(server, run, null, "knockout");
            return;
        }
    }

    /** On a Spooked run others leave: unseen ones first, then those farthest from the player, never {@code spared}. */
    private static void scare(MinecraftServer server, Run run, UUID spared, String cause) {
        int scare = run.terms.wildsPerKnockout(), left = scare;
        for (; left > 0; left--) {
            int last = run.waiting.size() - 1;
            while (last >= 0 && run.waiting.get(last).quarry()) last--;           // the Quarry is never scared off
            if (last < 0) break;
            run.waiting.remove(last);
        }
        var level = server.getLevel(run.dimension);
        var player = server.getPlayerList().getPlayer(run.owner);
        if (level != null && left > 0) {
            Vec3 from = player != null ? player.position() : Vec3.ZERO;
            var far = run.out.entrySet().stream().filter(entry -> {
                if (entry.getKey().equals(spared) || entry.getValue().wild().quarry()) return false;
                var body = level.getEntity(entry.getKey());
                return !(body instanceof PokemonEntity wild) || !wild.isBattling() && !wild.isBusy();
            }).sorted(Comparator.comparingDouble((Map.Entry<UUID, Placed> entry) -> -entry.getValue().wild().at().distanceToSqr(from)))
                    .limit(left).map(Map.Entry::getKey).toList();
            for (var id : far) {
                run.out.remove(id);
                run.gone.add(id);
                var body = level.getEntity(id);
                if (body != null) body.discard();
                left--;
            }
        }
        int fled = scare - left;
        LOG.info("Expedition hunt for slot {}: a {} scared {} away", run.where.slot(), cause, fled);
        if (player != null && fled > 0) player.sendSystemMessage(red("The " + cause + " scared " + fled + " more wild Pokemon away."));
    }

    /** A ball has left a hunter's hand. */
    private static void launched(ServerPlayer thrower, EmptyPokeBallEntity ball) {
        var run = RUNS.get(thrower.getUUID());
        if (run == null || !run.dimension.equals(ball.level().dimension()) || !run.throwsAllowed.launch(ball.getUUID())) return;
        if (run.throwsAllowed.limited())
            thrower.displayClientMessage(Component.literal("Throws left: " + run.throwsAllowed.left()).withStyle(ChatFormatting.GOLD), true);
    }

    /** A few of the waiting wilds, wherever the ground is loaded enough to hold them. */
    private static void setDown(ServerLevel level, Run run) {
        int done = 0;
        for (var waiting = run.waiting.iterator(); waiting.hasNext() && done < PER_TICK; ) {
            var wild = waiting.next();
            if (!level.isPositionEntityTicking(BlockPos.containing(wild.at()))) continue;
            waiting.remove();
            done++;
            try {
                var properties = new PokemonProperties();
                properties.setSpecies(wild.species().toString());
                properties.setLevel(wild.level());
                var entity = properties.createEntity(level);
                if (wild.tier() > 1) entity.getPokemon().getPersistentData().putInt(ProfileZones.POKEMON_TIER_KEY, wild.tier());
                if (wild.floor() != null) ProfileZones.markFloor(entity.getPokemon(), wild.floor());
                if (wild.quarry()) entity.setGlowingTag(true);                      // a glow the owner can find it by from a way off
                entity.moveTo(wild.at().x, wild.at().y, wild.at().z, level.getRandom().nextFloat() * 360f, 0f);
                entity.setPersistenceRequired();                                  // it waits for the player however long they take
                entity.addTag(run.tag);
                if (level.addFreshEntity(entity)) {
                    run.out.put(entity.getUUID(), new Placed(wild, entity.getPokemon().getUuid(), new ExpeditionHunt.Turns()));
                    if (wild.quarry()) run.quarryBody = entity.getUUID();
                } else LOG.warn("The world would not take a wild {} at {}", wild.species(), BlockPos.containing(wild.at()));
            } catch (RuntimeException failure) {
                LOG.error("Could not set down a wild {}", wild.species(), failure);
            }
        }
    }

    /** Wilds that fell, flew or walked off are put back where they were. */
    private static void bringBack(ServerLevel level, Run run) {
        run.out.forEach((id, placed) -> {
            var wild = placed.wild();
            if (!(level.getEntity(id) instanceof PokemonEntity pokemon) || pokemon.isBattling() || pokemon.isBusy()) return;
            double dx = pokemon.getX() - wild.at().x, dz = pokemon.getZ() - wild.at().z;
            if (pokemon.getY() >= AtlasIsland.LOST && dx * dx + dz * dz <= STRAY * STRAY) return;
            pokemon.teleportTo(wild.at().x, wild.at().y, wild.at().z);
            pokemon.setDeltaMovement(Vec3.ZERO);
            pokemon.fallDistance = 0;
        });
    }

    /** A ball has rolled its result against a Pokemon. */
    private static void rolled(PokeBallCaptureCalculatedEvent event) {
        var tag = tagOf(event.getPokemonEntity());
        var result = event.getCaptureResult();
        if (tag == null) return;
        var run = run(tag);
        var thrower = event.getThrower() instanceof ServerPlayer player ? player : null;
        var ball = event.getPokeBallEntity();
        boolean owns = run != null && thrower != null && thrower.getUUID().equals(run.owner);
        if (!result.isSuccessfulCapture()) {
            var wild = event.getPokemonEntity();
            if (owns) run.missed.put(ball.getUUID(), new Miss(ball, wild.getUUID(), wild.isBattling()));
            return;
        }
        boolean counted = owns && run.throwsAllowed.counted(ball.getUUID());
        // the Quarry's catch is its own, on top of the Charter's: one reservation, so two balls in the air cannot both have it
        boolean quarry = run.quarryBody != null && event.getPokemonEntity().getUUID().equals(run.quarryBody) && !run.finished && !run.quarryLost;
        if (counted && (quarry ? run.quarryCatch : run.catches).reserve(ball.getUUID())) {
            run.held.put(ball.getUUID(), ball);
            if (quarry) run.heldQuarry.add(ball.getUUID());
            return;
        }
        event.setCaptureResult(new CaptureContext(Math.min(result.getNumberOfShakes(), 3), false, false));
        if (thrower != null) thrower.displayClientMessage(red(!owns ? "This Pokemon is part of someone else's expedition."
                : counted ? "You have no catches left on this Charter." : "You have no throws left on this Charter."), true);
    }

    private static void captured(PokemonCapturedEvent event) {
        var run = RUNS.get(event.getPlayer().getUUID());
        var ball = event.getPokeBallEntity().getUUID();
        if (run == null) return;
        boolean quarry = run.heldQuarry.remove(ball);
        if (!(quarry ? run.quarryCatch : run.catches).commit(ball)) return;
        run.held.remove(ball);
        run.out.values().removeIf(placed -> placed.pokemon().equals(event.getPokemon().getUuid()));
        if (quarry) {
            finish(event.getPlayer().getServer(), run, "caught");
            return;
        }
        event.getPlayer().displayClientMessage(Component.literal("Caught " + run.catches.caught() + " of " + run.catches.limit() + ".")
                .withStyle(ChatFormatting.GREEN), true);
    }

    private static String tagOf(Entity entity) {
        for (var tag : entity.getTags())
            if (tag.startsWith(TAG)) return tag;
        return null;
    }

    private static Run run(String tag) {
        for (var run : RUNS.values())
            if (run.tag.equals(tag)) return run;
        return null;
    }

    /** Species of this type that spawn in the wild and are not Legendary, Mythical, Ultra Beasts or Paradox. */
    private static List<Candidate> candidates(String type) {
        var out = new LinkedHashMap<Species, Candidate>();
        for (var detail : CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL().getDetails()) {
            if (!(detail instanceof PokemonSpawnDetail spawn) || spawn.getPokemon().getSpecies() == null) continue;
            var name = spawn.getPokemon().getSpecies();
            var species = PokemonSpecies.getByIdentifier(ResourceLocation.parse(name.contains(":") ? name : "cobblemon:" + name));
            if (species == null || !species.getImplemented() || !hasType(species, type)) continue;
            var labels = species.getLabels();
            if (labels.contains("legendary") || labels.contains("mythical") || labels.contains("ultra_beast") || labels.contains("paradox")) continue;
            var bucket = BUCKETS.containsKey(spawn.getBucket()) ? spawn.getBucket() : "rare";
            // a species with several entries is as common as its commonest
            out.merge(species, new Candidate(species, bucket), (a, b) -> BUCKETS.get(a.bucket()) >= BUCKETS.get(b.bucket()) ? a : b);
        }
        return new ArrayList<>(out.values());
    }

    private static boolean hasType(Species species, String type) {
        return species.getPrimaryType().getName().equalsIgnoreCase(type)
                || species.getSecondaryType() != null && species.getSecondaryType().getName().equalsIgnoreCase(type);
    }

    private static Candidate draw(List<Candidate> candidates, Map<Species, Integer> drawn, Random random) {
        var open = candidates.stream().filter(c -> drawn.getOrDefault(c.species(), 0) < REPEATS).toList();
        if (open.isEmpty()) open = candidates;
        var buckets = open.stream().map(Candidate::bucket).distinct().sorted().toList();
        int roll = random.nextInt(buckets.stream().mapToInt(BUCKETS::get).sum());
        String bucket = buckets.get(0);
        for (var each : buckets) {
            bucket = each;
            roll -= BUCKETS.get(each);
            if (roll < 0) break;
        }
        var chosen = bucket;
        var within = open.stream().filter(c -> c.bucket().equals(chosen)).toList();
        return within.get(random.nextInt(within.size()));
    }

    private static String capital(String word) { return Character.toUpperCase(word.charAt(0)) + word.substring(1); }
}
