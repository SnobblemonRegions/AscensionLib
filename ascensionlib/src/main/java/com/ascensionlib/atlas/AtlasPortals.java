package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.charter.CharterItems;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.Rules;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.MeteorRewards;
import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.station.Station;
import com.ascensionlib.station.StationSites;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobbleascend.store.ProgressionStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The standing portals. A portal is opened by setting a Charter in a star: the store marks the Charter used and records the portal before
 * anything appears. Only its owner can step through, within {@link #OPEN_TICKS} from when the
 * islands behind it are whole; if nobody does (time, logout, the Atlas picked up, a
 * restart), the Charter is held again and handed back, the next time there is room in the owner's inventory. One Atlas serves everyone, so only
 * its owner sees a portal, and any number stand in the same place at once.
 *
 * <p>Threat model: the client only names a Charter, a revision and a star (AtlasWeb); the store decides whether that may open. Stepping
 * through and closing are each one store change keyed by owner and Charter, so only one of them can happen. A Charter item is a pointer to
 * its row, so handing one back twice makes no second Charter.
 */
public final class AtlasPortals {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");
    static final int OPEN_TICKS = 2 * 60 * 20;
    /** The longest a portal waits for its islands before the Charter goes back. */
    private static final int FORMING_TICKS = 10 * 60 * 20;
    /** From how near the owner is told how the islands are coming on. */
    private static final int HEARS = 16;

    private static final class Standing {
        final UUID owner;
        final String ownerName;
        final UUID charterId;
        final String type;
        final String starId;
        final ResourceKey<Level> dimension;
        final BlockPos spot;
        final Direction facing;
        final String siteKey;
        /** The ground behind it; null when it could not even be asked for. */
        AtlasIsland.Island where;
        /** The server tick it closes on, or 0 while the islands behind it are still forming. */
        int closesAt;
        /** The place in the line the page was told last. */
        int told = -1;
        /** The server tick the portal was raised on, for its movement. */
        int raisedAt;
        /** Set once the owner has been outside the portal: one opened around them does not swallow them. */
        boolean armed;
        AtlasDirector.Dials dials = AtlasDirector.Dials.NONE;
        private AtlasDirector.Plan plan;

        Standing(UUID owner, String ownerName, UUID charterId, String type, String starId, ResourceKey<Level> dimension, Spot spot,
                 String siteKey) {
            this.owner = owner;
            this.ownerName = ownerName;
            this.charterId = charterId;
            this.type = type;
            this.starId = starId;
            this.dimension = dimension;
            this.spot = spot.pos();
            this.facing = spot.facing();
            this.siteKey = siteKey;
        }

        String id() { return charterId.toString(); }

        boolean ready() { return where != null && (!where.expedition() || AtlasExpedition.ready(where.slot(), plan())); }

        int ahead() { return AtlasExpedition.ahead(where.slot(), plan()); }

        /** How many form before it; never below 0, also when it is not in the line. */
        int line() { return where == null || !where.expedition() ? 0 : Math.max(0, ahead()); }

        /** Worked out once, and the same however often the portal is closed and opened: the seed is the Charter's id. */
        AtlasDirector.Plan plan() {
            if (plan == null) plan = AtlasDirector.plan(AtlasMaps.seed(charterId), type, dials);
            return plan;
        }
    }

    /** Where a portal can stand and which way it faces. */
    record Spot(BlockPos pos, Direction facing) {}

    private static final Map<UUID, Standing> PORTALS = new HashMap<>();
    /** Players who have a Charter waiting to be handed back. */
    private static final Set<UUID> WAITING = new HashSet<>();
    /** Whose Charter came back because the server stopped during their run, until they are told. */
    private static final Set<UUID> GIVEN_BACK = new HashSet<>();
    private static final Set<UUID> TOLD = new HashSet<>();
    private static final long HAND_NANOS = 10_000_000;
    /** Players whose save failed with a Charter in it, and the tick to try again. */
    private static final Map<UUID, Integer> UNSAVED = new HashMap<>();
    private static boolean recovered;
    private static int ticks;
    /** When this tick began, and what the islands' work usually takes. */
    private static long tickStarted;
    private static final RaiseBudget.Pace PACE = new RaiseBudget.Pace();
    /** What has failed in a tick, and in which tick that was last written down. */
    private static final Map<String, Integer> FAILED = new HashMap<>();

    private AtlasPortals() {}

    /** Runs one part of the tick: one that fails stops none of the others, and is written down at most once a minute. */
    private static void guard(String part, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            var last = FAILED.get(part);
            if (last != null && ticks - last < 1200) return;
            FAILED.put(part, ticks);
            LOG.error("A part of the atlas tick failed ({}); it is not written down again for a minute", part, failure);
        }
    }

    public static void register() {
        AtlasIsland.register();
        ExpeditionWilds.register();
        LegendRuns.register();
        com.ascensionlib.battle.ShutdownGuard.register();
        ServerLifecycleEvents.SERVER_STARTED.register(AtlasIsland::calm);
        ServerTickEvents.START_SERVER_TICK.register(server -> tickStarted = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> guard("the whole of it", () -> tick(server)));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            UUID id = handler.getPlayer().getUUID();
            AscensionApi.store().ifPresent(store -> {
                if (!store.atlasReturning(id).isEmpty()) WAITING.add(id);
                CharterItems.refresh(handler.getPlayer(), store);
            });
            AtlasIsland.cutOff(handler.getPlayer());
            SeasonRecords.changed(id);
        }));
        com.ascensionlib.Departures.onLeave((server, player) -> {
            var id = player.getUUID();
            TOLD.remove(id);
            UNSAVED.remove(id);
            SeasonRecords.forget(id);
            TornCharters.forget(id);
            var standing = PORTALS.get(id);
            if (standing != null) close(server, standing, null);
        });
        // a part of a portal that no longer stands (a crash, a chunk saved with one up) goes as soon as it loads
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            var id = AtlasDisplays.idOf(entity);
            if (id == null || id.startsWith("home") || PORTALS.values().stream().anyMatch(p -> p.id().equals(id))) return;
            level.getServer().execute(entity::discard);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PORTALS.clear();
            FAILED.clear();
            AtlasExpedition.forget();
            TornCharters.forget();
            ExpeditionWilds.forget();
            WAITING.clear();
            GIVEN_BACK.clear();
            TOLD.clear();
            UNSAVED.clear();
            recovered = false;
        });
    }

    /** The portal this player has standing, as (star, type, seconds left, islands ahead), or null. */
    static AtlasWeb.PortalView standing(ServerPlayer player) {
        var standing = PORTALS.get(player.getUUID());
        return standing == null ? null : new AtlasWeb.PortalView(standing.starId, standing.type,
                standing.closesAt == 0 ? OPEN_TICKS / 20 : Math.max(0, (standing.closesAt - player.getServer().getTickCount()) / 20),
                standing.closesAt > 0 ? -1 : standing.line());
    }

    /**
     * A free, open space with a floor near the atlas, facing the way the atlas does, so whoever opened it sees both whole. The gate is two
     * blocks wide: two blocks off and with clear shoulders first, then closer or tighter; to a side before behind, and in front only when there
     * is nothing else. Other players' portals do not count: nobody sees or enters them but their owners. An operator can choose the place
     * instead ({@link StationSites#setPortal}).
     */
    static Spot spot(ServerLevel level, StationSites.Site site) {
        if (site.portal() != null) return room(level, site.portal()) ? new Spot(site.portal(), site.portalFacing()) : null;
        Direction front = Direction.fromYRot(site.yaw());
        Direction[] sides = {front.getClockWise(), front.getCounterClockWise(), front.getOpposite(), front};
        for (boolean wide : new boolean[] {true, false})
            for (int away : new int[] {2, 1})
                for (var side : sides) {
                    var pos = site.pos().relative(side, away);
                    if (!room(level, pos) || (away == 2 && !room(level, site.pos().relative(side)))) continue;
                    if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
                    if (wide && !(room(level, pos.relative(front.getClockWise())) && room(level, pos.relative(front.getCounterClockWise())))) continue;
                    return new Spot(pos, front);
                }
        return null;
    }

    /** Open at head and foot, for a player to walk into. */
    static boolean room(ServerLevel level, BlockPos pos) {
        return open(level, pos) && open(level, pos.above());
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.empty()).isEmpty() && level.getFluidState(pos).isEmpty();
    }

    /** Raises the portal for a Charter the store has just marked used. */
    static void raise(ServerPlayer player, ServerLevel level, StationSites.Site site, Spot spot, UUID charterId, String type, String starId,
                      AtlasDirector.Dials dials) {
        var server = player.getServer();
        var standing = new Standing(player.getUUID(), player.getGameProfile().getName(), charterId, type, starId, level.dimension(), spot,
                site.key());
        standing.dials = dials;
        standing.raisedAt = server.getTickCount();
        PORTALS.put(standing.owner, standing);
        try {
            draw(level, standing);
        } catch (RuntimeException failure) {
            LOG.error("Raising an atlas portal for {} failed", standing.ownerName, failure);
            close(server, standing, "The portal could not form.");
            return;
        }
        try {
            prepare(player, standing);
        } catch (RuntimeException failure) {
            LOG.error("The islands of {} could not be asked for", standing.ownerName, failure);
            close(server, standing, "The islands could not form. Your Charter is back.");
            return;
        }
        note(standing.owner, CharterItems.GATE);
        player.playNotifySound(SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 1.2f, 0.7f);
        if (standing.ready()) opened(server, standing, player);
        else player.displayClientMessage(Component.literal(AtlasExpedition.waiting(standing.ahead())).withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} opened an atlas portal at {} ({} on star {}, charter {})", standing.ownerName, spot.pos().toShortString(), type, starId, charterId);
    }

    /** The islands are whole: from now on the portal can be stepped through, and its time runs. */
    private static void opened(MinecraftServer server, Standing standing, ServerPlayer player) {
        standing.closesAt = server.getTickCount() + OPEN_TICKS;
        AtlasWeb.portal(player, standing(player));
        var told = SeasonLink.with("endsAt", System.currentTimeMillis() + OPEN_TICKS * 50L);
        SeasonLink.and(told, "world", standing.dimension.location());
        SeasonLink.and(SeasonLink.and(SeasonLink.and(told, "x", standing.spot.getX()), "y", standing.spot.getY()), "z", standing.spot.getZ());
        SeasonLink.post(player, "gate.open", told);
        player.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.3f);
        player.displayClientMessage(Component.literal("Your portal is open. Step through within 2 minutes.").withStyle(ChatFormatting.AQUA), true);
    }

    /** A note only the page and the tooltips look at: one that cannot be made is logged, and stops nothing. */
    static void note(UUID player, String mark) {
        try {
            AscensionApi.store().ifPresent(store -> store.mark(player, mark));
        } catch (RuntimeException failure) {
            LOG.error("The note {} of {} could not be made", mark, player, failure);
        }
    }

    private static void draw(ServerLevel level, Standing standing) {
        AtlasDisplays.portal(level, standing.spot, standing.facing, AtlasDisplays.look(standing.type), label(level.getServer(), standing), standing.id(), standing.owner);
    }

    /** An expedition starts forming as soon as its portal opens. */
    private static void prepare(ServerPlayer player, Standing standing) {
        AscensionApi.store().ifPresent(store -> {
            var mine = store.atlasIsland(standing.owner, player.level().dimension().location().toString(),
                    player.getX(), player.getY(), player.getZ(), player.getYRot());
            standing.where = AtlasIsland.Island.of(mine.slot(), standing.type);
            if (standing.where.expedition()) AtlasExpedition.prepare(standing.where, standing.plan(), null);
        });
    }

    /** Closes the player's standing portal, handing the Charter back. */
    static boolean cancel(ServerPlayer player) {
        var standing = PORTALS.get(player.getUUID());
        if (standing == null) return false;
        close(player.getServer(), standing, "Portal closed. Your Charter is back.");
        return true;
    }

    private static Component label(MinecraftServer server, Standing standing) {
        var look = AtlasDisplays.look(standing.type);
        String type = Character.toUpperCase(standing.type.charAt(0)) + standing.type.substring(1);
        int seconds = Math.max(0, (standing.closesAt - server.getTickCount()) / 20), ahead = standing.closesAt > 0 || standing.where == null ? 0 : standing.ahead();
        String state = standing.closesAt > 0 ? seconds / 60 + ":" + String.format("%02d", seconds % 60) : ahead > 0 ? "forming, " + ahead + " ahead" : "forming";
        return Component.literal(type + " portal").withColor(AtlasModels.dye(AtlasModels.dye(look.rgb())))      // lifted twice: the dark types read too
                .append(Component.literal("\n" + standing.ownerName + " · " + state)
                        .withStyle(ChatFormatting.GRAY));
    }

    private static void close(MinecraftServer server, Standing standing, String message) {
        if (!PORTALS.remove(standing.owner, standing)) return;
        if (standing.where != null && standing.where.expedition()) AtlasExpedition.drop(standing.where.slot(), standing.plan());
        var level = server.getLevel(standing.dimension);
        if (level != null) AtlasDisplays.remove(level, standing.spot, standing.id());
        AscensionApi.store().ifPresent(store -> {
            try {
                store.closeAtlasPortal(UUID.randomUUID(), standing.owner, standing.charterId);
                WAITING.add(standing.owner);
            } catch (RuntimeException failure) {
                // the row stays open: the next start closes it
                LOG.error("Closing the atlas portal of {} failed", standing.ownerName, failure);
            }
        });
        SeasonLink.post(standing.owner, "gate.closed", null);
        SeasonRecords.changed(standing.owner);
        var player = server.getPlayerList().getPlayer(standing.owner);
        if (player == null || player.hasDisconnected()) return;
        AtlasWeb.portal(player, null);
        if (message != null)
            player.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.YELLOW), true);
    }

    private static void tick(MinecraftServer server) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        ticks++;
        if (!recovered) {
            // portals left standing by a stop or a crash: nobody stepped through them
            recovered = true;
            store.together(() -> { recover(server, store); return null; });                 // one wait for the disk, however many there are
        }
        // whose turn it is first changes from tick to tick, so that neither kind of island waits for all of the other
        var budget = new RaiseBudget(System.nanoTime() - tickStarted, PACE);
        if (ticks % 2 == 0) guard("raising legends' islands", () -> LegendIsland.tick(server, budget));
        guard("raising expeditions", () -> AtlasExpedition.tick(server, budget));
        if (ticks % 2 != 0) guard("raising legends' islands", () -> LegendIsland.tick(server, budget));
        guard("torn Charters", () -> TornCharters.tick(server));
        guard("the runs", () -> ExpeditionWilds.tick(server));
        guard("the legends", () -> LegendRuns.tick(server));
        for (var standing : new ArrayList<>(PORTALS.values()))
            try {
                step(server, standing);
            } catch (RuntimeException failure) {
                LOG.error("The atlas portal of {} broke and was closed", standing.ownerName, failure);
                guard("closing a broken portal", () -> close(server, standing, "The portal broke. Your Charter is back."));
            }
        for (var sky : AtlasIsland.Sky.values()) {
            var atlas = server.getLevel(sky.dimension);
            if (atlas == null) continue;
            for (var player : List.copyOf(atlas.players()))
                if (!player.isSpectator()) guard("a player on the islands", () -> AtlasIsland.tick(player));
        }
        if (ticks % 20 != 0) return;
        guard("the records", () -> SeasonRecords.tick(server));
        long start = System.nanoTime();
        for (var id : List.copyOf(WAITING)) {
            if (System.nanoTime() - start > HAND_NANOS) break;                                // each is saved with it; the rest a second later
            var player = server.getPlayerList().getPlayer(id);
            if (player != null) guard("handing a Charter over", () -> deliver(player, store));
        }
    }

    /** Charters that a stop or a crash caught in a portal or on a run go back to their players. */
    private static void recover(MinecraftServer server, ProgressionStore store) {
        for (var left : store.atlasOpenPortals()) {
            if (PORTALS.containsKey(left.playerId())) continue;
            try {
                store.closeAtlasPortal(UUID.randomUUID(), left.playerId(), left.charterId());
            } catch (RuntimeException failure) {                                    // one bad row must not keep the others' Charters
                LOG.error("Could not close the portal of Charter {} of {}", left.charterId(), left.playerId(), failure);
                continue;
            }
            if (server.getPlayerList().getPlayer(left.playerId()) != null) WAITING.add(left.playerId());
        }
        // and runs it cut off before anything was taken from them
        for (var cut : store.atlasCutOffRuns()) {
            try {
                store.returnAtlasRun(UUID.randomUUID(), cut.playerId(), cut.charterId());
                WAITING.add(cut.playerId());
                GIVEN_BACK.add(cut.playerId());
                LOG.info("Charter {} goes back to {}: the server stopped during its run", cut.charterId(), cut.playerId());
            } catch (RuntimeException failure) {
                LOG.error("Could not give back Charter {} of {}", cut.charterId(), cut.playerId(), failure);
            }
        }
    }

    private static void step(MinecraftServer server, Standing standing) {
        var player = server.getPlayerList().getPlayer(standing.owner);
        var level = server.getLevel(standing.dimension);
        if (player == null || level == null) { close(server, standing, null); return; }
        int age = server.getTickCount() - standing.raisedAt;
        if (standing.closesAt == 0) {
            if (standing.ready()) opened(server, standing, player);
            else if (standing.where == null || standing.ahead() < 0) { close(server, standing, "The islands could not form. Your Charter is back."); return; }
            else if (age > FORMING_TICKS) { close(server, standing, "The islands took too long to form. Your Charter is back."); return; }
            else if (age % 40 == 0 && player.level() == level && standing.spot.closerToCenterThan(player.position(), HEARS))
                player.displayClientMessage(Component.literal(AtlasExpedition.waiting(standing.ahead())).withStyle(ChatFormatting.AQUA), true);
        } else if (standing.closesAt <= server.getTickCount()) { close(server, standing, "The portal closed. Your Charter is back."); return; }
        if (standing.closesAt == 0 && ticks % 20 == 0 && standing.line() != standing.told) {
            standing.told = standing.line();
            AtlasWeb.portal(player, standing(player));
        }
        if (ticks % 20 == 0) {
            var site = StationSites.of(server).byKey(standing.siteKey);
            if (site == null || site.kind() != Station.ATLAS) { close(server, standing, "The Atlas is gone. Your Charter is back."); return; }
            if (level.isPositionEntityTicking(standing.spot) && AtlasDisplays.missing(level, standing.spot, standing.id())) draw(level, standing);
            else if (level.isLoaded(standing.spot)) AtlasDisplays.relabel(level, standing.spot, standing.id(), label(server, standing));
        }
        if (ticks % 3 == 0 && level.isLoaded(standing.spot)) sparks(level, standing, player);
        // from a few ticks old, so that clients have the gate before it is told to move
        if (age >= 3 && (age - 3) % 10 == 0 && level.isLoaded(standing.spot)) AtlasDisplays.animate(level, standing.spot, standing.id(), 10);
        boolean inside = player.level() == level && Math.abs(player.getX() - (standing.spot.getX() + 0.5)) < 0.45
                && Math.abs(player.getZ() - (standing.spot.getZ() + 0.5)) < 0.45
                && player.getY() >= standing.spot.getY() - 0.2 && player.getY() < standing.spot.getY() + 1;
        if (!inside) { standing.armed = true; return; }
        if (standing.closesAt == 0 || !standing.armed || player.isSpectator() || player.isPassenger() || !player.isAlive()
                || BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return;
        enter(player, standing);
    }

    private static void enter(ServerPlayer player, Standing standing) {
        var store = AscensionApi.store().orElseThrow();
        var server = player.getServer();
        var level = (ServerLevel) player.level();
        int cap = AscensionSeason.levelCap(standing.owner);
        if (!AtlasCap.locked(cap).isEmpty()) {
            close(server, standing, AtlasCap.turnedBack(cap));
            return;
        }
        var dimension = AtlasIsland.Island.of(0, standing.type).sky().dimension;
        if (server.getLevel(dimension) == null) {
            close(server, standing, "The sky world is missing. Your Charter is back.");
            LOG.error("The dimension {} is not loaded: atlas portals cannot be used", dimension.location());
            return;
        }
        var there = standing.where;
        // where the way home leads: here, turned to face away from where the portal stood. Written down only now that they really go
        // an expedition's star lights when its Quarry is caught or beaten, not on the way in; the rest light at the door
        store.together(() -> {
            store.atlasIsland(standing.owner, level.dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot());
            return there.expedition() ? store.enterAtlasPortalForHunt(UUID.randomUUID(), standing.owner, standing.charterId)
                    : store.enterAtlasPortal(UUID.randomUUID(), standing.owner, standing.charterId);
        });
        PORTALS.remove(standing.owner);
        try {
            AtlasDisplays.remove(level, standing.spot, standing.id());
            level.playSound(null, standing.spot, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.2f);
            SeasonLink.post(player, "gate.used");
            if (AtlasIsland.arrive(player, there.slot(), standing.type)) begin(server, store, player, standing);
        } catch (RuntimeException failure) {
            LOG.error("The run of {} on charter {} could not begin", standing.ownerName, standing.charterId, failure);
        }
        if (there.expedition() && ExpeditionWilds.of(standing.owner) == null) {
            turnBack(store, player, standing);
            return;
        }
        String way = AtlasIsland.DESIGNED.containsKey(standing.type) ? "The gold gate behind you leads home." : "Walk into the gold gate to go home.";
        player.displayClientMessage(Component.literal((there.expedition() ? "" : "A new island is charted. ") + way)
                .withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} stepped through to island {} (star {}, charter {})", standing.ownerName, there.slot(), standing.starId, standing.charterId);
    }

    /** The store has the run, but there is none: it is taken back there as after a restart, and the owner goes home. */
    private static void turnBack(ProgressionStore store, ServerPlayer player, Standing standing) {
        String told = "The islands could not be reached. Your Charter is back.";
        try {
            store.returnAtlasRun(UUID.randomUUID(), standing.owner, standing.charterId);
            WAITING.add(standing.owner);
        } catch (RuntimeException failure) {                                            // the row stays, and the next start gives the Charter back
            LOG.error("Could not give back Charter {} of {}", standing.charterId, standing.ownerName, failure);
            told = "The islands could not be reached. Your Charter comes back after the next restart.";
        }
        if (AtlasIsland.isAtlas(player.level())) AtlasIsland.home(player);
        player.sendSystemMessage(Component.literal(told).withStyle(ChatFormatting.YELLOW));
    }

    /** Sets the hunt going on the ground raised for this Charter. */
    private static void begin(MinecraftServer server, ProgressionStore store, ServerPlayer player, Standing standing) {
        var there = standing.where;
        if (there.expedition()) store.charter(standing.charterId).ifPresent(record -> {
            // one operation per Charter: however many times the callback runs, the star lights once
            var chart = UUID.nameUUIDFromBytes(("chart|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var spoils = UUID.nameUUIDFromBytes(("boss|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var map = UUID.nameUUIDFromBytes(("map|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ExpeditionWilds.start(player, there, AtlasExpedition.take(there.slot()), store.charterRules().run(record.charter()), record.charter().tier(),
                    () -> mapDone(server, store, standing, record.charter().tier(), chart, map), standing.starId,
                    () -> payBoss(server, store, spoils, standing.owner, record.charter().tier()),
                    beaten -> payWild(server, store, UUID.nameUUIDFromBytes(("shard|" + standing.charterId + "|" + beaten).getBytes(java.nio.charset.StandardCharsets.UTF_8)), standing.owner),
                    () -> store.settleAtlasRun(standing.charterId));
        });
    }

    /** All that a finished map writes down, with one wait for the disk, and only then what its owner hears. What can be recorded is, though a part fails. */
    private static void mapDone(MinecraftServer server, ProgressionStore store, Standing standing, int tier, UUID chart, UUID map) {
        var owner = standing.owner;
        var told = new ArrayList<Runnable>();
        var failed = new RuntimeException[1];
        try {
            store.together(() -> {
                try {
                    boolean open = store.legends(owner).open();
                    store.chartAtlasStar(chart, owner, standing.starId, standing.type);
                    if (!open && store.legends(owner).open()) told.add(() -> LegendRuns.opened(server, owner));
                    told.add(LegendRuns.trail(server, store, standing.charterId, owner, standing.type, tier));
                } catch (RuntimeException failure) {
                    failed[0] = failure;
                }
                try {
                    told.add(payMap(server, store, map, owner, tier));
                } catch (RuntimeException failure) {
                    if (failed[0] != null) failure.addSuppressed(failed[0]);
                    failed[0] = failure;
                }
                return null;
            });
        } catch (RuntimeException unsaved) {                                                    // recorded, but the disk did not take it: tried again, and handed over without a new login
            WAITING.add(owner);
            com.ascensionlib.SharedSave.now();
            throw unsaved;
        }
        for (var each : told)
            try {
                each.run();
            } catch (RuntimeException failure) {
                LOG.error("{} could not be told of a finished map; it is saved", standing.ownerName, failure);
            }
        if (failed[0] != null) throw failed[0];
    }

    /**
     * What finishing a map pays: a Charter of its own tier, so the next trip never depends on a boss. Recorded first; what this returns tells the
     * owner and hands it over, and is to be run once the record is on the disk.
     */
    private static Runnable payMap(MinecraftServer server, ProgressionStore store, UUID operation, UUID owner, int tier) {
        var paid = store.payMapCharter(operation, owner, tier);
        if (paid.replayed()) return () -> {};
        LOG.info("{} finished a Charter's map: charter {}, tier {}", owner, ProgressionStore.charterId(operation), tier);
        try {                                                                                   // one more finished map, for the Atlas page
            var next = AtlasTabs.next(store.marks(owner));
            if (next != null) store.mark(owner, next);
        } catch (RuntimeException failure) {
            LOG.error("The finished map of {} could not be noted", owner, failure);
        }
        return () -> {
            finished(store, owner);
            WAITING.add(owner);
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;
            player.sendSystemMessage(Component.literal("Map finished! You found a tier " + "I".repeat(tier) + " Route Charter.").withStyle(ChatFormatting.LIGHT_PURPLE));
            deliverSoon(server, store, owner);
        };
    }

    /** {@link #deliver} in one of the next ticks: it saves the player, and more than one may finish something in this one. */
    private static void deliverSoon(MinecraftServer server, ProgressionStore store, UUID owner) {
        com.ascensionlib.wallet.HandOvers.soon(owner, () -> {
            var player = server.getPlayerList().getPlayer(owner);
            if (player != null) deliver(player, store);
        });
    }

    /** One more finished map, told to the guide. */
    private static void finished(ProgressionStore store, UUID owner) {
        try {
            SeasonLink.post(owner, "map.finished", SeasonLink.with("count", AtlasTabs.maps(store.marks(owner), store.atlasStars(owner).size())));
            SeasonLink.post(owner, "charter.map", null);
            SeasonRecords.changed(owner);
        } catch (RuntimeException failure) {
            LOG.error("The finished map of {} could not be told", owner, failure);
        }
    }

    /** What a run's boss drops: recorded first, then handed over, now or as soon as there is room for it. */
    static void payBoss(MinecraftServer server, ProgressionStore store, UUID operation, UUID owner, int tier) {
        var paid = store.payBossSpoils(operation, owner, tier);
        if (paid.replayed()) return;
        boolean candy = paid.cost().containsKey(MaterialId.COSMIC_CANDY);
        SeasonLink.post(owner, "charter.boss", null);
        SeasonRecords.changed(owner);
        LOG.info("{} beat a Charter's boss: charter {}{}", owner, ProgressionStore.charterId(operation), candy ? " and a Cosmic Candy" : "");
        WAITING.add(owner);
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return;
        player.sendSystemMessage(Component.literal("It drops a tier " + "I".repeat(CharterRules.bossDropTier(tier)) + " Route Charter" + (candy ? " and a Cosmic Candy!" : ".")).withStyle(ChatFormatting.LIGHT_PURPLE));
        deliverSoon(server, store, owner);
        if (candy) com.ascensionlib.wallet.WalletItems.deliverSoon(server, owner);
    }

    /** The key of the choice what type the first Charter shall be ({@link AscensionSeason#choice}). */
    static final String FIRST_TYPE = "first_charter";

    private static String chosenType(UUID owner) {
        var type = AscensionSeason.choice(owner, FIRST_TYPE, null);
        return type != null && Rules.TYPES.contains(type) ? type : "";
    }

    /** Where a player's first Charter stands, for the season's view: {@code owed} means it can be handed over now. */
    public static String firstCharterView(UUID player) {
        var out = new com.google.gson.JsonObject();
        boolean paid = AscensionApi.store().map(store -> store.firstCharterPaid(player)).orElse(false);
        out.addProperty("owed", !paid && AscensionApi.store().isPresent() && AtlasCap.locked(AscensionSeason.levelCap(player)).isEmpty());
        out.addProperty("paid", paid);
        out.addProperty("type", chosenType(player));
        return out.toString();
    }

    /**
     * The first Charter as a person hands it over once the Elite Four are beaten. It is the same payment as a celestial boss's, so there is only ever
     * one. Found by reflection, so it never throws.
     *
     * @return {@code paid}, {@code already}, {@code choose} (no type was picked yet), {@code cap}, {@code off} or {@code failed}
     */
    public static String claimFirstCharter(ServerPlayer player) {
        try {
            var store = AscensionApi.store().orElse(null);
            if (store == null || !AscensionSeason.enabled()) return "off";
            var owner = player.getUUID();
            if (store.firstCharterPaid(owner)) return "already";
            if (!AtlasCap.locked(AscensionSeason.levelCap(owner)).isEmpty()) return "cap";
            if (chosenType(owner).isEmpty()) return "choose";
            if (store.payFirstCharter(owner).replayed()) return "already";
            LOG.info("{} was handed their first Route Charter", owner);
            handOver(player, store);
            SeasonLink.post(player, "charter.first");
            return "paid";
        } catch (Throwable failure) {
            LOG.error("The first Charter of {} could not be handed over", player.getUUID(), failure);
            return "failed";
        }
    }

    /**
     * The first celestial boss a player beats leaves them a Route Charter: once ever, whoever asks and however often. While a season runs it waits
     * until they have picked its type, so that the pick is never lost to a meteor.
     */
    public static void payFirstCharter(MinecraftServer server, ProgressionStore store, UUID owner) {
        if (AscensionSeason.enabled() && !store.firstCharterPaid(owner) && chosenType(owner).isEmpty()) return;
        var paid = store.payFirstCharter(owner);
        if (paid.replayed()) return;
        LOG.info("{} beat their first celestial boss: a Route Charter", owner);
        SeasonLink.post(owner, "charter.first", null);
        celestial(server, store, owner, "Your first celestial boss left you a Route Charter. Take it to the Charting Atlas at spawn.");
    }

    /** What any celestial boss may leave each player it pays: a Route Charter, now and then, settled once for each boss and player. */
    public static void payCelestialCharter(MinecraftServer server, ProgressionStore store, String encounterId, MeteorRewards.Size size, UUID owner) {
        var operation = UUID.nameUUIDFromBytes(("celestial-charter|" + encounterId + "|" + owner).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var paid = store.payCelestialCharter(operation, owner,
                AscensionSeason.enabled() ? CharterRules.celestialCharterPercent(size) : CharterRules.CELESTIAL_CHARTER_PERCENT).orElse(null);
        if (paid == null || paid.replayed()) return;
        LOG.info("{} found a Route Charter on celestial boss {}", owner, encounterId);
        SeasonLink.post(owner, "charter.celestial", null);
        celestial(server, store, owner, "The celestial boss dropped a Route Charter!");
    }

    private static void celestial(MinecraftServer server, ProgressionStore store, UUID owner, String message) {
        SeasonRecords.changed(owner);
        com.ascensionlib.wallet.HandOvers.soon(owner, () -> {                 // after what is paid now is on the disk
            WAITING.add(owner);
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;                                       // it waits in the store, and is handed over when they join
            player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.LIGHT_PURPLE));
            deliver(player, store);
        });
    }

    /** What a beaten wild drops now and then: an Imprint Shard, recorded first, then handed over, now or at the next delivery. True when it did. */
    static boolean payWild(MinecraftServer server, ProgressionStore store, UUID operation, UUID owner) {
        var paid = store.payWildShard(operation, owner).orElse(null);
        if (paid == null || paid.replayed()) return false;
        LOG.info("{} beat a Charter's wild: an Imprint Shard", owner);
        com.ascensionlib.SharedSave.now();
        com.ascensionlib.wallet.HandOvers.soon(owner, () -> {                          // after that save
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;
            player.sendSystemMessage(Component.literal("It drops an Imprint Shard!").withStyle(ChatFormatting.LIGHT_PURPLE));
            com.ascensionlib.wallet.WalletItems.deliverPending(player);
        });
        return true;
    }

    /** A slow swirl round the window, for its owner, unless they asked for calm effects. */
    private static void sparks(ServerLevel level, Standing standing, ServerPlayer viewer) {
        if (viewer.level() != level || AscensionApi.calmEffects(viewer.getUUID())) return;
        int rgb = AtlasDisplays.look(standing.type).rgb();
        var dust = new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), 0.8f);
        double turn = ticks * 0.18;
        boolean alongX = standing.facing.getAxis() == Direction.Axis.Z;          // the gate lies across the way it faces
        double x = standing.spot.getX() + 0.5 + standing.facing.getStepX() * 0.12;
        double z = standing.spot.getZ() + 0.5 + standing.facing.getStepZ() * 0.12;
        if (viewer.distanceToSqr(x, standing.spot.getY() + 1, z) > 32 * 32) return;
        for (int arm = 0; arm < 3; arm++) {
            double angle = turn + arm * Math.PI * 2 / 3;
            double across = Math.cos(angle) * 0.56, up = 1.0 + Math.sin(angle) * 0.56;
            level.sendParticles(viewer, dust, false, x + (alongX ? across : 0), standing.spot.getY() + up,
                    z + (alongX ? 0 : across), 1, 0.02, 0.02, 0.02, 0);
        }
    }

    /** Whether this player's Charter came back after a stop; true once. */
    static boolean givenBack(UUID player) { return GIVEN_BACK.remove(player); }

    /** A Charter of this player's was just put in the store: it is handed over now, or as soon as there is room for it. */
    public static void handOver(ServerPlayer player, ProgressionStore store) {
        WAITING.add(player.getUUID());
        SeasonRecords.changed(player.getUUID());
        deliver(player, store);
    }

    /** Saves the player. When that fails the Charter stays on record as waiting, and is looked at again in a while. */
    private static boolean saved(ServerPlayer player) {
        try {
            com.ascensionlib.wallet.PlayerSave.now(player);
            return true;
        } catch (IllegalStateException failure) {
            LOG.warn("{} could not be saved with their Charter; it is tried again: {}", player.getGameProfile().getName(), failure.getMessage());
            WAITING.add(player.getUUID());
            UNSAVED.put(player.getUUID(), ticks + 200);
            return false;
        }
    }

    /** Hands back the Charters waiting for this player, as far as their inventory has room. Not to the dead: what they carry has been dropped already. */
    private static void deliver(ServerPlayer player, ProgressionStore store) {
        if (!player.isAlive() || UNSAVED.getOrDefault(player.getUUID(), 0) > ticks) return;
        UNSAVED.remove(player.getUUID());
        for (var waiting : store.atlasReturning(player.getUUID())) {
            var record = store.charter(waiting.charterId()).orElse(null);
            if (record == null || !record.held()) { store.atlasReturned(player.getUUID(), waiting.charterId()); continue; }
            // after a crash the item itself may have come back with the rolled-back inventory: one Charter is one item
            if (AtlasWeb.slotOf(player, waiting.charterId()) >= 0) {
                if (!saved(player)) return;
                store.atlasReturned(player.getUUID(), waiting.charterId());
                continue;
            }
            var stack = CharterItems.create(record, store.charterRules(), store.charterOwner(record.id()).isPresent(), player);
            if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(stack)) {
                if (!TOLD.contains(player.getUUID())) SeasonLink.post(player, "charter.waiting", SeasonLink.with("waiting", true));
                if (TOLD.add(player.getUUID()))
                    player.sendSystemMessage(Component.literal("Make room in your inventory: a Route Charter is waiting for you.")
                            .withStyle(ChatFormatting.YELLOW));
                return;
            }
            // the player is saved with it before the record of it waiting is gone, so a crash can lose neither
            if (!saved(player)) return;
            store.atlasReturned(player.getUUID(), waiting.charterId());
        }
        WAITING.remove(player.getUUID());
        TOLD.remove(player.getUUID());
    }
}
