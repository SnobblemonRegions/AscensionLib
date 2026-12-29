package com.ascensionlib.laboratory;

import com.ascensionlib.npc.TrainerLooks;

import com.ascensionlib.expedition.ExpeditionRecords;
import com.ascensionlib.expedition.ExpeditionRuntime;
import com.ascensionlib.expedition.Expeditions;
import com.ascensionlib.expedition.Venue;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.npc.NPCClasses;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.entity.npc.NPCBattleActor;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Security Annex's trainers (docs/LABORATORY-DESIGN.md, "The Security Lab"). Cobblemon NPCs that hold a post or walk a short patrol; one that has
 * line of sight to a player shouts, walks up and challenges them to a battle, as in the games. Beating the Head of Security (once per player) opens the
 * lab's vault lockers; the guards pay nothing, so the whole lab is a sink and not a faucet.
 *
 * <p>The structure's templates carry trainers as {@code minecraft:light} marker blocks ({@link Garrison#markerFor}); when a chunk holding some loads, each
 * marker inside a guarded laboratory is swapped for air and a trainer stands there. A trainer's state that must outlive a restart (rank, post, patrol,
 * lab, tier) rides on entity tags; everything else (who it is chasing, rest timers) is rebuilt from them on load and is cheap to lose. All of this runs on
 * the server thread. The rules (what a trainer notices, how a challenge runs) are the pure {@link Garrison}.
 */
public final class GarrisonRuntime {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Garrison");

    static final String TAG = "ascensionlib_garrison";
    static final String RANK_PREFIX = "ascensionlib_rank:";
    static final String HOME_PREFIX = "ascensionlib_home:";       // x,y,z,yaw
    static final String PATROL_PREFIX = "ascensionlib_patrol:";   // dx,dz,length
    static final String LAB_PREFIX = "ascensionlib_lab:";
    static final String TIER_PREFIX = "ascensionlib_tier:";
    static final String POST_PREFIX = "ascensionlib_post:";       // at an expedition: who this is ("west", "lead", "baker"), absent for a guard

    /** How often trainers think, in ticks (spotting is the costly part, and four ticks is quick enough to feel alert). */
    private static final int THINK_EVERY = 4;
    private static final int CHUNKS_PER_TICK = 3;
    /** A new chunk is announced a moment before the world hands it out, so a scan that comes too early is tried again, once a tick. */
    private static final int SCAN_TRIES = 200;

    private static final Map<UUID, Trainer> TRAINERS = new HashMap<>();
    private static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    private static final Map<UUID, Long> BATTLE_ENDED = new HashMap<>();      // game time each player's last trainer battle ended
    private static final Map<UUID, Arrival> ARRIVING = new HashMap<>();       // players who joined and have not settled in yet
    private static final java.util.Set<UUID> SHELTERED = new java.util.HashSet<>();     // players in one of these battles right now, near their opponent
    private static final ArrayDeque<NPCEntity> TWINS = new ArrayDeque<>();                 // trainers to take away: their post has one already
    private static boolean missingClassLogged;

    private GarrisonRuntime() {}

    /** A chunk to look through for markers, and how often it may still be asked for. */
    private record Pending(ServerLevel level, ChunkPos pos, int tries) {
        Pending(ServerLevel level, ChunkPos pos) { this(level, pos, SCAN_TRIES); }
    }

    /** Where a player stood and looked when they joined, and on which server tick. */
    private record Arrival(int tick, double x, double z, float yaw, float pitch) {}

    /** Whether this player's client may still be loading: see {@link Garrison#settledIn}. */
    private static boolean arriving(ServerPlayer player) {
        var arrival = ARRIVING.get(player.getUUID());
        if (arrival == null) return false;
        boolean moved = Math.abs(player.getX() - arrival.x) > 0.05 || Math.abs(player.getZ() - arrival.z) > 0.05
                || Math.abs(player.getYRot() - arrival.yaw) > 0.5f || Math.abs(player.getXRot() - arrival.pitch) > 0.5f;
        if (!Garrison.settledIn(player.server.getTickCount() - arrival.tick, moved)) return true;
        ARRIVING.remove(player.getUUID());
        return false;
    }

    /** Whether monsters must leave this player alone just now: see {@link Garrison#sheltered}. */
    public static boolean sheltered(net.minecraft.world.entity.LivingEntity entity) {
        return !SHELTERED.isEmpty() && entity instanceof ServerPlayer player && SHELTERED.contains(player.getUUID());
    }

    private static void shelter(net.minecraft.server.MinecraftServer server) {
        SHELTERED.clear();
        for (var player : server.getPlayerList().getPlayers()) if (BossFight.fights(player)) SHELTERED.add(player.getUUID());
        for (var t : TRAINERS.values()) {
            if (t.state != State.BATTLE || t.target == null || t.npc.isRemoved()) continue;
            var player = server.getPlayerList().getPlayer(t.target);
            if (player == null || player.level() != t.npc.level()) continue;
            if (Garrison.sheltered(t.npc.isInBattle() && BattleRegistry.getBattleByParticipatingPlayer(player) != null, t.npc.distanceTo(player))) SHELTERED.add(player.getUUID());
        }
    }

    /** What a monster shot before the battle, and the fire it left, do no harm either. Lava, falls and everything else still do. */
    private static boolean harms(net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
        if (!sheltered(entity)) return true;
        return !(source.getEntity() instanceof net.minecraft.world.entity.Mob) && !source.is(net.minecraft.world.damagesource.DamageTypes.IN_FIRE)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.ON_FIRE);
    }

    private enum State { IDLE, ALERT, BATTLE, RETURN }

    /** One live trainer. */
    static final class Trainer {
        final NPCEntity npc;
        final Garrison.Rank rank;
        final double homeX, homeY, homeZ;
        final float homeYaw;
        final int patrolDx, patrolDz, patrolLength;
        final String lab;                                  // a laboratory's key, or an expedition's site key
        final String post;
        final Venue.Person person;                         // who this is at an expedition, null in a laboratory
        final Venue venue;
        State state = State.IDLE;
        UUID target;
        long alertStart, battleStart, returnStart, waitUntil;
        int blindTicks, legs;
        final java.util.Set<UUID> told = new java.util.HashSet<>();     // who has heard why there is no battle yet
        final Map<UUID, Long> lastWith = new HashMap<>();   // game time of the last challenge or give-up with each player

        Trainer(NPCEntity npc, Garrison.Rank rank, double[] home, int[] patrol, String lab, String post) {
            this.npc = npc;
            this.rank = rank;
            this.homeX = home[0];
            this.homeY = home[1];
            this.homeZ = home[2];
            this.homeYaw = (float) home[3];
            this.patrolDx = patrol[0];
            this.patrolDz = patrol[1];
            this.patrolLength = patrol[2];
            this.lab = lab;
            this.post = post;
            this.venue = Expeditions.venueOf(lab).orElse(null);
            this.person = venue == null ? null : venue.personFor(post, rank, npc.getNpc().getId().getPath());
        }

        boolean atExpedition() { return venue != null; }

        /** The Pokemon that stands here as the boss, or null. */
        BossFight.Boss boss() { return person == null ? null : venue.boss(person); }

        boolean friendly() { return person != null && person.friendly(); }

        String title() { return person != null ? person.title() : rank.title(); }

        boolean patrols() { return patrolLength > 0; }
    }

    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            if (chunk.hasAnyStructureReferences()) PENDING.add(new Pending(level, chunk.getPos()));
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof NPCEntity npc && npc.getTags().contains(TAG)) adopt(npc);
            else BossFight.loaded(entity);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (TRAINERS.remove(entity.getUUID()) != null) BossFight.unload(entity.getUUID());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            BossFight.tick();
            int scanned = 0;
            for (int left = PENDING.size(); left > 0 && scanned < CHUNKS_PER_TICK; left--) {
                var next = PENDING.poll();
                if (scanChunk(next)) scanned++;
                else if (next.tries() > 0) PENDING.add(new Pending(next.level(), next.pos(), next.tries() - 1));
            }
            for (var twin = TWINS.poll(); twin != null; twin = TWINS.poll()) if (!twin.isRemoved()) twin.discard();
            if (server.getTickCount() % THINK_EVERY == 0) shelter(server);
            if (server.getTickCount() % THINK_EVERY == 0 && !TRAINERS.isEmpty()) {
                for (var trainer : new java.util.ArrayList<>(TRAINERS.values())) {
                    try {
                        think(trainer);
                    } catch (RuntimeException failure) {
                        LOG.warn("A laboratory trainer's turn failed", failure);
                    }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TRAINERS.clear();
            PENDING.clear();
            TWINS.clear();
            SHELTERED.clear();
            ARRIVING.clear();
            BATTLE_ENDED.clear();
            BossFight.clear();
        });
        BossFight.register();
        CobblemonEvents.BATTLE_VICTORY.subscribe((Consumer<BattleVictoryEvent>) GarrisonRuntime::onVictory);
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> harms(entity, source));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var player = handler.player;
            ARRIVING.put(player.getUUID(), new Arrival(server.getTickCount(), player.getX(), player.getZ(), player.getYRot(), player.getXRot()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ARRIVING.remove(handler.player.getUUID()));
    }

    // ------------------------------------------------------------------ markers to trainers
    /** Puts trainers in place of the chunk's markers. False when the chunk is not there (yet). */
    private static boolean scanChunk(Pending pending) {
        ServerLevel level = pending.level();
        LevelChunk chunk = level.getChunkSource().getChunkNow(pending.pos().x, pending.pos().z);
        if (chunk == null) return false;
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            var section = sections[i];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.LIGHT))) continue;
            int baseY = (chunk.getMinSection() + i) << 4;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        var state = section.getBlockState(x, y, z);
                        if (!state.is(Blocks.LIGHT)) continue;
                        int light = state.getValue(LightBlock.LEVEL);
                        if (light == 0 || light > Venue.HIGHEST_MARKER) continue;
                        var pos = new BlockPos(pending.pos().getMinBlockX() + x, baseY + y, pending.pos().getMinBlockZ() + z);
                        try {
                            spawnFor(level, pos, light);
                        } catch (RuntimeException failure) {
                            LOG.error("Could not put a trainer at {}", pos, failure);
                        }
                    }
                }
            }
        }
        return true;
    }

    /** Swaps the marker at {@code pos} for a trainer, if it lies inside a guarded laboratory or an expedition. The marker is only removed once the trainer exists. */
    static void spawnFor(ServerLevel level, BlockPos pos, int light) {
        var lab = Laboratories.labKey(level, pos);
        Venue.Person person = null;
        if (lab.isEmpty()) {
            lab = Expeditions.siteAt(level, pos).map(Expeditions.Site::key);
            person = lab.flatMap(Expeditions::venueOf).flatMap(venue -> venue.person(light)).orElse(null);
            if (person == null) return;                              // a light block somebody placed, not a marker
        }
        var known = person == null ? Garrison.markerFor(light) : java.util.Optional.of(person.marker());
        if (known.isEmpty()) return;
        spawn(level, pos, lab.get(), known.get(), person);
    }

    /** @param person who it is at an expedition, null in a laboratory */
    private static void spawn(ServerLevel level, BlockPos pos, String site, Garrison.Marker marker, Venue.Person person) {
        String post = person == null ? "" : person.post();
        if (!post.isEmpty()) ExpeditionRecords.get(level.getServer()).rememberPost(site, post, pos);
        if (at(site, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) != null) {      // the marker came back after a crash, its trainer was saved
            if (level.getBlockState(pos).is(Blocks.LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            return;
        }
        var rankId = ResourceLocation.fromNamespaceAndPath(Laboratories.NAMESPACE, person == null ? "lab_" + marker.rank().id() : person.npcClass());
        var npcClass = NPCClasses.getByIdentifier(rankId);
        if (npcClass == null) {
            if (!missingClassLogged) LOG.error("The NPC class {} is missing, so the laboratory's trainers cannot spawn (is the datapack loaded?)", rankId);
            missingClassLogged = true;
            return;
        }
        int[] best = bestLine(level, pos);                           // {direction index, free cells}
        Direction facing = post.isEmpty() ? Direction.from2DDataValue(best[0]) : consoleFront(level, pos).orElse(Direction.from2DDataValue(best[0]));
        if (person != null && person.backToWay()) facing = facing.getOpposite();
        if (person != null && person.look() != null) facing = Expeditions.turnOf(level, pos).rotate(person.look());
        float yaw = facing.toYRot();
        int length = marker.patrol() ? Math.min(Garrison.PATROL_LENGTH, best[1] - 1) : 0;
        if (length < 2) length = 0;

        var npc = new NPCEntity(level);
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0f);
        npc.setNpc(npcClass);
        var names = npcClass.getNames().stream().map(Component::getString).toList();
        if (person != null && !person.name().isEmpty()) npc.setCustomName(Component.literal(person.name()));
        else if (!names.isEmpty()) {
            var taken = new java.util.HashSet<String>();
            for (var other : TRAINERS.values()) if (other.lab.equals(site)) taken.add(other.npc.getName().getString());
            npc.setCustomName(Component.literal(Garrison.unusedName(names, taken, level.getRandom().nextInt(1 << 16))));
        }
        // Cobblemon adds an entry's levelVariation to this level, and only where the entry names no level of its own.
        npc.initialize(marker.rank().level());
        turn(npc, yaw);
        TrainerLooks.dress(npc, person == null ? TrainerLooks.labKind(marker.rank()) : person.skin());
        npc.addTag(TAG);
        npc.addTag(RANK_PREFIX + marker.rank().id());
        npc.addTag(HOME_PREFIX + (pos.getX() + 0.5) + "," + pos.getY() + "," + (pos.getZ() + 0.5) + "," + yaw);
        npc.addTag(PATROL_PREFIX + (length > 0 ? facing.getStepX() + "," + facing.getStepZ() + "," + length : "0,0,0"));
        npc.addTag(LAB_PREFIX + site);
        npc.addTag(TIER_PREFIX + Laboratories.Kind.GUARDED.guardTier());
        if (!post.isEmpty()) npc.addTag(POST_PREFIX + post);
        if (!level.addFreshEntity(npc)) {
            LOG.warn("The world refused a trainer at {}", pos);
            return;
        }
        if (level.getBlockState(pos).is(Blocks.LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
    }

    /**
     * Brings an expedition's named trainer back if it is gone (killed by a command, lost to another mod), so nobody is ever locked out for want of an
     * opponent. Called where the player stands at that trainer's console, and only once the post's entities are loaded.
     */
    public static void ensurePost(ServerLevel level, String site, String post) {
        for (var trainer : TRAINERS.values()) if (trainer.lab.equals(site) && trainer.post.equals(post) && !trainer.npc.isRemoved()) return;
        var home = ExpeditionRecords.get(level.getServer()).post(site, post);
        if (home.isEmpty() || !level.isPositionEntityTicking(home.get())) return;
        LOG.info("The {} trainer of {} was gone; putting a new one at {}", post, site, home.get().toShortString());
        Expeditions.venueOf(site).flatMap(venue -> venue.person(post)).ifPresent(person -> spawn(level, home.get(), site, person.marker(), person));
    }

    /** Who this is, if it is someone at an expedition who does not battle: their post. */
    public static java.util.Optional<String> friendlyPost(Entity entity) {
        var trainer = TRAINERS.get(entity.getUUID());
        return trainer != null && trainer.friendly() ? java.util.Optional.of(trainer.post) : java.util.Optional.empty();
    }

    /** Whoever has this post looks at the player for a moment. */
    public static void turnTo(String site, String post, ServerPlayer player) {
        for (var t : TRAINERS.values()) {
            if (!t.lab.equals(site) || !t.post.equals(post) || t.npc.level() != player.level()) continue;
            face(t.npc, player);
            t.waitUntil = player.level().getGameTime() + 100;
        }
    }

    /** The side a player uses the nearest console from: a named trainer stands by one, and faces whoever walks up to it. */
    private static java.util.Optional<Direction> consoleFront(ServerLevel level, BlockPos pos) {
        return BlockPos.findClosestMatch(pos, 6, 1, at -> level.getBlockState(at).is(Blocks.CRAFTER))
                .map(at -> level.getBlockState(at).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ORIENTATION).front())
                .filter(front -> front.getAxis().isHorizontal());
    }

    /** The direction (as a 2D data value) with the longest run of walkable cells from {@code pos}, and how long that run is (up to 14). */
    private static int[] bestLine(ServerLevel level, BlockPos pos) {
        int bestDir = 0, bestRun = -1;
        for (int d = 0; d < 4; d++) {
            var dir = Direction.from2DDataValue(d);
            int run = 0;
            for (int k = 1; k <= 14; k++) {
                var at = pos.relative(dir, k);
                if (!standable(level, at)) break;
                run++;
            }
            if (run > bestRun) {
                bestRun = run;
                bestDir = d;
            }
        }
        return new int[] {bestDir, bestRun};
    }

    private static boolean standable(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
    }

    /**
     * The trainer whose post this is, or null. The world saves its blocks and its entities apart, so a crash between the two can bring a marker back beside
     * the trainer it already became; without this look there would be two of them on one spot.
     */
    private static Trainer at(String lab, double x, double y, double z) {
        for (var t : TRAINERS.values())
            if (t.lab.equals(lab) && Math.abs(t.homeX - x) < 0.1 && Math.abs(t.homeY - y) < 0.1 && Math.abs(t.homeZ - z) < 0.1 && !t.npc.isRemoved()) return t;
        return null;
    }

    // ------------------------------------------------------------------ loading a trainer back
    private static void adopt(NPCEntity npc) {
        Garrison.Rank rank = null;
        double[] home = null;
        int[] patrol = {0, 0, 0};
        String lab = "", post = "";
        for (String tag : npc.getTags()) {
            try {
                if (tag.startsWith(RANK_PREFIX)) rank = Garrison.Rank.fromId(tag.substring(RANK_PREFIX.length()));
                else if (tag.startsWith(HOME_PREFIX)) {
                    var parts = tag.substring(HOME_PREFIX.length()).split(",");
                    home = new double[] {Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3])};
                } else if (tag.startsWith(PATROL_PREFIX)) {
                    var parts = tag.substring(PATROL_PREFIX.length()).split(",");
                    patrol = new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
                } else if (tag.startsWith(LAB_PREFIX)) lab = tag.substring(LAB_PREFIX.length());
                else if (tag.startsWith(POST_PREFIX)) post = tag.substring(POST_PREFIX.length());
            } catch (RuntimeException damaged) {
                LOG.warn("A trainer carries an unreadable tag '{}'", tag);
            }
        }
        if (rank == null || home == null) return;
        var twin = lab.isEmpty() ? null : at(lab, home[0], home[1], home[2]);
        if (twin != null && twin.npc != npc) {
            LOG.info("Two trainers have the post at {} {} {}; keeping one", home[0], home[1], home[2]);
            TWINS.add(npc);
            return;
        }
        var trainer = new Trainer(npc, rank, home, patrol, lab, post);
        TRAINERS.put(npc.getUUID(), trainer);
        TrainerLooks.dress(npc, trainer.person == null ? TrainerLooks.labKind(rank) : trainer.person.skin());         // every time, so trainers from before the skins get theirs too
    }

    /** The tier a laboratory trainer is rated at in battle, or 0 for any other entity. */
    public static int tierOf(Entity entity) {
        if (entity == null) return 0;
        for (String tag : entity.getTags()) {
            if (tag.startsWith(TIER_PREFIX)) {
                try {
                    return Integer.parseInt(tag.substring(TIER_PREFIX.length()));
                } catch (NumberFormatException damaged) {
                    return 0;
                }
            }
        }
        return 0;
    }

    /** How many trainers are standing in loaded chunks (for tests and admin tools). */
    public static int liveTrainers() {
        return TRAINERS.size();
    }

    // ------------------------------------------------------------------ a trainer's turn
    private static void think(Trainer t) {
        var npc = t.npc;
        if (npc.isRemoved() || !(npc.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (t.boss() != null) {
            npc.setPos(t.homeX, t.homeY, t.homeZ);                    // the boss it stands inside pushes it away
            BossFight.stand(npc, t.boss());
        }
        switch (t.state) {
            case IDLE -> {
                if (npc.isInBattle()) return;
                if (t.friendly()) {
                    if (now >= t.waitUntil) holdPost(t);
                    return;
                }
                var seen = spot(t, level, now);
                if (seen != null) {
                    alert(t, level, seen, now);
                    return;
                }
                if (t.patrols()) patrol(t, level, now);
                else holdPost(t);
            }
            case ALERT -> chase(t, level, now);
            case BATTLE -> {
                if (now - t.battleStart > 40 && !npc.isInBattle()) startReturn(t, now);
            }
            case RETURN -> goHome(t, level, now);
        }
    }

    private static ServerPlayer spot(Trainer t, ServerLevel level, long now) {
        var npc = t.npc;
        var records = GarrisonRecords.get(level.getServer());
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || !player.isAlive()) continue;
            double dx = player.getX() - npc.getX(), dy = player.getY() - npc.getY(), dz = player.getZ() - npc.getZ();
            if (!Garrison.notices(dx, dy, dz, npc.getYRot(), player.isCrouching())) continue;
            Long last = t.lastWith.get(player.getUUID());
            if (!t.post.isEmpty() && !ExpeditionRuntime.wouldBattle(level.getServer(), t.lab, player.getUUID(), t.post)) {
                if (ExpeditionRuntime.notYet(level.getServer(), t.lab, player.getUUID(), t.post) && npc.hasLineOfSight(player) && t.told.add(player.getUUID())) {
                    face(npc, player);
                    player.sendSystemMessage(Component.literal("[" + t.title() + "] ").withStyle(ChatFormatting.RED).append(Component.literal(
                            t.venue.waits(t.person)).withStyle(ChatFormatting.WHITE)));
                }
                continue;
            }
            if (t.atExpedition() && t.post.isEmpty() && ExpeditionRuntime.standDown(level.getServer(), t.lab, player.getUUID())) continue;
            boolean beatHead = !t.atExpedition() && !t.lab.isEmpty() && records.hasBeaten(t.lab, player.getUUID());
            if (arriving(player)) continue;
            if (Garrison.breathing(BATTLE_ENDED.get(player.getUUID()), now)) continue;
            if (!Garrison.mayChallenge(t.rank, beatHead, last == null ? 0 : now - last, last != null)) continue;
            if (BattleRegistry.getBattleByParticipatingPlayer(player) != null || !hasFightingPokemon(player)) continue;
            if (!npc.hasLineOfSight(player)) continue;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    private static boolean hasFightingPokemon(ServerPlayer player) {
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (!pokemon.isFainted()) return true;
        }
        return false;
    }

    private static void alert(Trainer t, ServerLevel level, ServerPlayer player, long now) {
        t.state = State.ALERT;
        t.target = player.getUUID();
        t.alertStart = now;
        t.blindTicks = 0;
        var npc = t.npc;
        npc.getNavigation().stop();
        face(npc, player);
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, npc.getX(), npc.getY() + npc.getBbHeight() + 0.4, npc.getZ(), 4, 0.25, 0.1, 0.25, 0.0);
        level.playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0f, 0.7f);
        player.sendSystemMessage(Component.literal("[" + t.title() + "] ").withStyle(ChatFormatting.RED)
                .append(Component.literal(t.atExpedition() ? t.venue.shout(t.person, level.getRandom().nextInt(2)) : shout(t.rank, level.getRandom().nextInt(3))).withStyle(ChatFormatting.WHITE)));
    }

    private static String shout(Garrison.Rank rank, int pick) {
        return switch (rank) {
            case GRUNT -> new String[] {"Halt! This is a restricted area!", "You there! Hold it right there!", "Intruder! You are not on my list!"}[pick];
            case LIEUTENANT -> new String[] {"Stop right there. You are not cleared for this level.", "Eyes on the intruder. I will handle this.", "That is far enough, trainer."}[pick];
            case HEAD -> new String[] {"So you came this far. I am Hale, Head of Security. Nobody reaches the vault without getting past me.",
                    "You walked through my whole Annex. Let us see what you are made of.", "The vault is not for visitors. Battle me, or leave."}[pick];
        };
    }

    /** How close a player comes to a boss that is a Pokemon before it battles them: it is several blocks wide. */
    private static final double BOSS_REACH = 9;

    private static void chase(Trainer t, ServerLevel level, long now) {
        var npc = t.npc;
        var player = t.target == null ? null : level.getServer().getPlayerList().getPlayer(t.target);
        if (player == null || player.level() != level || player.isSpectator() || !player.isAlive() || npc.isInBattle()) {
            giveUp(t, level, player, now);
            return;
        }
        double dx = player.getX() - npc.getX(), dz = player.getZ() - npc.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        t.blindTicks = npc.hasLineOfSight(player) ? 0 : t.blindTicks + THINK_EVERY;
        face(npc, player);
        switch (Garrison.next((int) (now - t.alertStart), distance, t.blindTicks)) {
            case WAIT -> npc.getNavigation().stop();
            case CHASE -> {
                if (t.boss() == null) npc.getNavigation().moveTo(player, 1.25);
                else if (distance <= BOSS_REACH) startBattle(t, level, player, now);        // it does not leave its post
            }
            case GIVE_UP -> giveUp(t, level, player, now);
            case BATTLE -> startBattle(t, level, player, now);
        }
    }

    private static void startBattle(Trainer t, ServerLevel level, ServerPlayer player, long now) {
        var npc = t.npc;
        npc.getNavigation().stop();
        if (arriving(player) || BattleRegistry.getBattleByParticipatingPlayer(player) != null || !hasFightingPokemon(player)) {
            giveUp(t, level, player, now);
            return;
        }
        var result = bossBattle(player, npc, t.boss());
        t.lastWith.put(player.getUUID(), now);
        if (result instanceof SuccessfulBattleStart) {
            t.state = State.BATTLE;
            t.battleStart = now;
        } else {
            LOG.warn("A {} could not start its battle with {}: {}", t.rank.id(), player.getGameProfile().getName(), describeErrors(result, player));
            giveUp(t, level, player, now);
        }
    }

    /** A boss that is a Pokemon calls its companions into the fight where that is possible; every other trainer, and every other player, battles as usual. */
    static com.cobblemon.mod.common.battles.BattleStartResult bossBattle(ServerPlayer player, NPCEntity npc, BossFight.Boss boss) {
        if (boss != null && BossFight.possible(player)) {
            try {
                return BossFight.start(player, npc, boss);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LOG.error("The special boss battle could not start; an ordinary one is used", failure);
                var begun = BattleRegistry.getBattleByParticipatingPlayer(player);
                if (begun != null) begun.stop();
            }
        }
        return BattleBuilder.INSTANCE.pvn(player, npc, null, BattleFormat.Companion.getGEN_9_SINGLES(), false);
    }

    /** Whether the boss with this NPC's post still stands there for this player. */
    public static boolean bossStands(UUID npc, ServerPlayer player) {
        var t = TRAINERS.get(npc);
        return t == null || !ExpeditionRuntime.hasBeaten(player.server, t.lab, player.getUUID(), t.post);
    }

    /** Whether the boss with this NPC's post kneels before this player, who has beaten it, until they have chosen a Pokemon. */
    public static boolean bossKneels(UUID npc, ServerPlayer player) {
        var t = TRAINERS.get(npc);
        return t != null && ExpeditionRuntime.kneels(player, t.lab);
    }

    /** Whether this NPC's post is one where a Pokemon stands as the boss. Read from its tags: it may not have been adopted yet. */
    public static boolean keepsBoss(Entity npc) {
        if (!npc.getTags().contains(POST_PREFIX + Expedition.LEAD)) return false;
        for (String tag : npc.getTags()) if (tag.startsWith(LAB_PREFIX))
            return Expeditions.venueOf(tag.substring(LAB_PREFIX.length())).flatMap(venue -> venue.person(Expedition.LEAD).map(venue::boss)).isPresent();
        return false;
    }

    public static void copyTier(Entity from, Entity to) {
        for (String tag : from.getTags()) if (tag.startsWith(TIER_PREFIX)) to.addTag(tag);
    }

    /** A click on a boss is a challenge: whoever lost to it need not wait until it notices them again. */
    public static boolean clickedBoss(Entity entity, ServerPlayer player) { return challengedBoss(entity, player, null); }

    /** As {@link #clickedBoss}, by the key that sends out a Pokemon: {@code named} is the one the player has selected. */
    public static boolean challengedBoss(Entity entity, ServerPlayer player, UUID named) {
        var npc = BossFight.clicked(entity);
        var t = npc == null ? null : TRAINERS.get(npc);
        if (t == null) return false;
        if (!player.isSpectator() && player.distanceTo(entity) < 12 && ExpeditionRuntime.wouldBattle(player.server, t.lab, player.getUUID(), t.post))
            startBattle(t, player.serverLevel(), player, player.level().getGameTime());
        else if (!player.isSpectator() && player.distanceTo(entity) < 12 && ExpeditionRuntime.kneels(player, t.lab)) ExpeditionRuntime.kneeling(player, entity, named);
        return true;
    }

    private static String describeErrors(com.cobblemon.mod.common.battles.BattleStartResult result, ServerPlayer player) {
        if (!(result instanceof com.cobblemon.mod.common.battles.ErroredBattleStart errored)) return String.valueOf(result);
        var text = new StringBuilder();
        for (var error : errored.getGeneralErrors()) text.append(error.getMessageFor(player).getString()).append("; ");
        for (var entry : errored.getParticipantErrors().entrySet())
            for (var error : entry.getValue()) text.append(entry.getKey().getName().getString()).append(": ").append(error.getMessageFor(player).getString()).append("; ");
        return text.toString();
    }

    private static void giveUp(Trainer t, ServerLevel level, ServerPlayer player, long now) {
        if (player != null) t.lastWith.put(player.getUUID(), now - Garrison.REST_TICKS + Garrison.GIVE_UP_REST_TICKS);
        t.npc.getNavigation().stop();
        startReturn(t, now);
    }

    private static void startReturn(Trainer t, long now) {
        t.state = State.RETURN;
        t.returnStart = now;
        t.target = null;
    }

    private static void goHome(Trainer t, ServerLevel level, long now) {
        var npc = t.npc;
        double dx = t.homeX - npc.getX(), dz = t.homeZ - npc.getZ();
        if (dx * dx + dz * dz < 2.25) {
            arriveHome(t, npc);
            return;
        }
        if (now - t.returnStart > 240) {                         // stuck: put it back rather than leave it wandering off its post
            npc.getNavigation().stop();
            npc.moveTo(t.homeX, t.homeY, t.homeZ, t.homeYaw, 0.0f);
            arriveHome(t, npc);
            return;
        }
        if (npc.getNavigation().isDone()) npc.getNavigation().moveTo(t.homeX, t.homeY, t.homeZ, 1.0);
    }

    private static void arriveHome(Trainer t, NPCEntity npc) {
        t.state = State.IDLE;
        t.legs = 0;
        t.waitUntil = 0;
        turn(npc, t.homeYaw);
    }

    /** Turns all of a trainer. The three are separate: a body left behind stays up to 75 degrees off, and the head then settles back towards it. */
    private static void turn(NPCEntity npc, float yaw) {
        npc.setYRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
    }

    private static void holdPost(Trainer t) {
        var npc = t.npc;
        double dx = t.homeX - npc.getX(), dz = t.homeZ - npc.getZ();
        if (dx * dx + dz * dz > 4.0 && npc.getNavigation().isDone()) {       // nudged off its post: walk back
            npc.getNavigation().moveTo(t.homeX, t.homeY, t.homeZ, 0.8);
            return;
        }
        if (npc.getNavigation().isDone() && Math.abs(Math.floorMod((int) (npc.getYRot() - t.homeYaw) + 180, 360) - 180) > 8) {
            turn(npc, t.homeYaw);
        }
    }

    private static void patrol(Trainer t, ServerLevel level, long now) {
        var npc = t.npc;
        if (!npc.getNavigation().isDone() || now < t.waitUntil) return;
        int step = Garrison.patrolTarget(t.legs++, t.patrolLength);
        double tx = t.homeX + t.patrolDx * step, tz = t.homeZ + t.patrolDz * step;
        npc.getNavigation().moveTo(tx, t.homeY, tz, 0.6);
        t.waitUntil = now + 50;
    }

    private static void face(NPCEntity npc, ServerPlayer player) {
        float yaw = Garrison.yawToward(player.getX() - npc.getX(), player.getZ() - npc.getZ());
        turn(npc, yaw);
        npc.getLookControl().setLookAt(player, 30.0f, 30.0f);
    }

    // ------------------------------------------------------------------ after a battle
    private static void onVictory(BattleVictoryEvent event) {
        try {
            startBreather(event);
            for (var loser : event.getLosers()) {
                var npc = loser instanceof NPCBattleActor npcActor ? npcActor.getNpc().getUUID() : BossFight.npcOf(event.getBattle(), loser);
                var trainer = npc == null ? null : TRAINERS.get(npc);
                if (trainer == null) continue;
                for (var winner : event.getWinners()) {
                    if (!(winner instanceof com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor<?> backed) || !(backed.getEntity() instanceof ServerPlayer player)) continue;
                    trainerBeaten(trainer, player);
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("Could not record a laboratory trainer's defeat", failure);
        }
    }

    /** Won or lost: whoever just fought one of ours is left alone for a moment. */
    private static void startBreather(BattleVictoryEvent event) {
        boolean ours = false;
        var players = new java.util.ArrayList<ServerPlayer>();
        for (var actor : event.getBattle().getActors()) {
            if (actor instanceof NPCBattleActor npc) ours |= TRAINERS.containsKey(npc.getNpc().getUUID());
            else if (BossFight.npcOf(event.getBattle(), actor) != null) ours = true;
            else if (actor instanceof com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor<?> backed && backed.getEntity() instanceof ServerPlayer player) players.add(player);
        }
        if (ours) for (var player : players) BATTLE_ENDED.put(player.getUUID(), player.level().getGameTime());
    }

    private static void trainerBeaten(Trainer trainer, ServerPlayer player) {
        var level = (ServerLevel) player.level();
        trainer.lastWith.put(player.getUUID(), level.getGameTime());
        if (!trainer.post.isEmpty()) {
            // A player can also start the battle themself, before its time or again: such a win must not count, or the real one never could.
            if (!ExpeditionRuntime.wouldBattle(level.getServer(), trainer.lab, player.getUUID(), trainer.post)) {
                trainer.lastWith.remove(player.getUUID());          // no rest after a battle that did not count: they are ready the moment it would
                player.sendSystemMessage(Component.literal("[" + trainer.title() + "] ").withStyle(ChatFormatting.RED).append(Component.literal(
                        ExpeditionRuntime.notYet(level.getServer(), trainer.lab, player.getUUID(), trainer.post) ? trainer.venue.tooEarly(trainer.person)
                                : "You have beaten me already. Leave me be.").withStyle(ChatFormatting.WHITE)));
                return;
            }
            player.sendSystemMessage(Component.literal("[" + trainer.title() + "] ").withStyle(ChatFormatting.RED).append(Component.literal(
                    trainer.venue.yields(trainer.person)).withStyle(ChatFormatting.WHITE)));
            ExpeditionRuntime.beaten(player, BlockPos.containing(trainer.homeX, trainer.homeY, trainer.homeZ), trainer.post);
            return;
        }
        if (trainer.rank != Garrison.Rank.HEAD || trainer.lab.isEmpty()) {
            player.sendSystemMessage(Component.literal("[" + trainer.title() + "] ").withStyle(ChatFormatting.RED)
                    .append(Component.literal("Tch. Move along, then.").withStyle(ChatFormatting.WHITE)));
            return;
        }
        boolean first = GarrisonRecords.get(level.getServer()).beat(trainer.lab, player.getUUID());
        player.sendSystemMessage(Component.literal("[" + trainer.rank.title() + "] ").withStyle(ChatFormatting.RED)
                .append(Component.literal("Impressive. The vault is yours. I will not stop you.").withStyle(ChatFormatting.WHITE)));
        if (first) {
            player.sendSystemMessage(Component.literal("You beat the Head of Security: this laboratory's vault lockers are open to you.").withStyle(ChatFormatting.GOLD));
            level.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
        }
    }

    // ------------------------------------------------------------------ for tests and admin tools
    /** What the loaded trainers are doing, one line each. */
    public static java.util.List<String> describe() {
        var lines = new java.util.ArrayList<String>();
        for (var t : TRAINERS.values()) {
            var n = t.npc;
            lines.add((t.friendly() ? "folk" : t.rank.id()) + (t.post.isEmpty() ? "" : ":" + t.post) + (t.patrols() ? " patrol" : " post") + " " + t.state + " at " + n.blockPosition().toShortString() + " home " + (int) t.homeX + "," + (int) t.homeY + ","
                    + (int) t.homeZ + " yaw " + (int) n.getYRot() + " lab " + t.lab + " party " + partySize(n) + " body " + Math.round(net.minecraft.util.Mth.wrapDegrees(n.yBodyRot)));
        }
        return lines;
    }

    private static int partySize(NPCEntity npc) {
        int count = 0;
        if (npc.getParty() != null) for (var ignored : npc.getParty()) count++;
        return count;
    }

    /**
     * Runs the after-battle handling for the nearest loaded trainer of {@code rank}, as if {@code player} had just beaten it (an admin tool: it skips the
     * battle itself, not what follows it). False when none is loaded.
     */
    public static boolean simulateWin(ServerPlayer player, Garrison.Rank rank) {
        Trainer nearest = null;
        double best = Double.MAX_VALUE;
        for (var t : TRAINERS.values()) {
            if (t.rank != rank || t.friendly() || t.npc.level() != player.level()) continue;
            double d = t.npc.distanceToSqr(player);
            if (d < best) {
                best = d;
                nearest = t;
            }
        }
        if (nearest == null) return false;
        trainerBeaten(nearest, player);
        return true;
    }

    /** Scans a chunk now, as if it had just loaded (an admin tool: the normal path is the queue). */
    public static void rescan(ServerLevel level, ChunkPos pos) {
        scanChunk(new Pending(level, pos));
    }
}
