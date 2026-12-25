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
 * anything appears. Only its owner can step through, within {@link #OPEN_TICKS}; if nobody does (time, logout, the Atlas picked up, a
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
        final int closesAt;
        /** The server tick the portal was raised on, for its movement. */
        int raisedAt;
        /** Set once the owner has been outside the portal: one opened around them does not swallow them. */
        boolean armed;
        AtlasDirector.Dials dials = AtlasDirector.Dials.NONE;
        private AtlasDirector.Plan plan;

        Standing(UUID owner, String ownerName, UUID charterId, String type, String starId, ResourceKey<Level> dimension, Spot spot,
                 String siteKey, int closesAt) {
            this.owner = owner;
            this.ownerName = ownerName;
            this.charterId = charterId;
            this.type = type;
            this.starId = starId;
            this.dimension = dimension;
            this.spot = spot.pos();
            this.facing = spot.facing();
            this.siteKey = siteKey;
            this.closesAt = closesAt;
        }

        String id() { return charterId.toString(); }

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
    private static boolean recovered;
    private static int ticks;

    private AtlasPortals() {}

    public static void register() {
        AtlasIsland.register();
        ExpeditionWilds.register();
        LegendRuns.register();
        com.ascensionlib.battle.ShutdownGuard.register();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            try {
                tick(server);
            } catch (RuntimeException failure) {
                LOG.error("The atlas tick failed", failure);
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
            UUID id = handler.getPlayer().getUUID();
            AscensionApi.store().ifPresent(store -> {
                if (!store.atlasReturning(id).isEmpty()) WAITING.add(id);
                CharterItems.refresh(handler.getPlayer(), store);
            });
            AtlasIsland.cutOff(handler.getPlayer());
            SeasonRecords.changed(id);
        }));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var standing = PORTALS.get(handler.getPlayer().getUUID());
            if (standing != null) close(server, standing, null);
            TOLD.remove(handler.getPlayer().getUUID());
            SeasonRecords.forget(handler.getPlayer().getUUID());
            TornCharters.forget(handler.getPlayer().getUUID());
        });
        // a part of a portal that no longer stands (a crash, a chunk saved with one up) goes as soon as it loads
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            var id = AtlasDisplays.idOf(entity);
            if (id == null || id.startsWith("home") || PORTALS.values().stream().anyMatch(p -> p.id().equals(id))) return;
            level.getServer().execute(entity::discard);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PORTALS.clear();
            AtlasExpedition.forget();
            TornCharters.forget();
            ExpeditionWilds.forget();
            WAITING.clear();
            GIVEN_BACK.clear();
            TOLD.clear();
            recovered = false;
        });
    }

    /** The portal this player has standing, as (star, type, seconds left), or null. */
    static AtlasWeb.PortalView standing(ServerPlayer player) {
        var standing = PORTALS.get(player.getUUID());
        return standing == null ? null : new AtlasWeb.PortalView(standing.starId, standing.type,
                Math.max(0, (standing.closesAt - player.getServer().getTickCount()) / 20));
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
                site.key(), server.getTickCount() + OPEN_TICKS);
        standing.dials = dials;
        standing.raisedAt = server.getTickCount();
        PORTALS.put(standing.owner, standing);
        try {
            draw(level, standing, OPEN_TICKS / 20);
        } catch (RuntimeException failure) {
            LOG.error("Raising an atlas portal for {} failed", standing.ownerName, failure);
            close(server, standing, "The portal could not form.");
            return;
        }
        prepare(player, standing);
        note(standing.owner, CharterItems.GATE);
        var told = SeasonLink.with("endsAt", System.currentTimeMillis() + OPEN_TICKS * 50L);
        SeasonLink.and(told, "world", level.dimension().location());
        SeasonLink.and(SeasonLink.and(SeasonLink.and(told, "x", spot.pos().getX()), "y", spot.pos().getY()), "z", spot.pos().getZ());
        SeasonLink.post(player, "gate.open", told);
        player.playNotifySound(SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 1.2f, 0.7f);
        player.displayClientMessage(Component.literal("Your portal is open. Step through within 2 minutes.").withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} opened an atlas portal at {} ({} on star {}, charter {})", standing.ownerName, spot.pos().toShortString(), type, starId, charterId);
    }

    /** A note only the page and the tooltips look at: one that cannot be made is logged, and stops nothing. */
    static void note(UUID player, String mark) {
        try {
            AscensionApi.store().ifPresent(store -> store.mark(player, mark));
        } catch (RuntimeException failure) {
            LOG.error("The note {} of {} could not be made", mark, player, failure);
        }
    }

    private static void draw(ServerLevel level, Standing standing, int seconds) {
        AtlasDisplays.portal(level, standing.spot, standing.facing, AtlasDisplays.look(standing.type), label(standing, seconds), standing.id(), standing.owner);
    }

    /** An expedition starts forming as soon as its portal opens. */
    private static void prepare(ServerPlayer player, Standing standing) {
        AscensionApi.store().ifPresent(store -> {
            var mine = store.atlasIsland(standing.owner, player.level().dimension().location().toString(),
                    player.getX(), player.getY(), player.getZ(), player.getYRot());
            var island = AtlasIsland.Island.of(mine.slot(), standing.type);
            if (island.expedition()) AtlasExpedition.prepare(island, standing.plan(), null);
        });
    }

    /** Closes the player's standing portal, handing the Charter back. */
    static boolean cancel(ServerPlayer player) {
        var standing = PORTALS.get(player.getUUID());
        if (standing == null) return false;
        close(player.getServer(), standing, "Portal closed. Your Charter is back.");
        return true;
    }

    private static Component label(Standing standing, int seconds) {
        var look = AtlasDisplays.look(standing.type);
        String type = Character.toUpperCase(standing.type.charAt(0)) + standing.type.substring(1);
        return Component.literal(type + " portal").withColor(AtlasModels.dye(AtlasModels.dye(look.rgb())))      // lifted twice: the dark types read too
                .append(Component.literal("\n" + standing.ownerName + " · " + seconds / 60 + ":" + String.format("%02d", seconds % 60))
                        .withStyle(ChatFormatting.GRAY));
    }

    private static void close(MinecraftServer server, Standing standing, String message) {
        if (PORTALS.remove(standing.owner) == null) return;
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
        if (player != null && !player.hasDisconnected() && message != null)
            player.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.YELLOW), true);
    }

    private static void tick(MinecraftServer server) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        ticks++;
        if (!recovered) {
            // portals left standing by a stop or a crash: nobody stepped through them
            recovered = true;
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
        AtlasExpedition.tick(server);
        TornCharters.tick(server);
        ExpeditionWilds.tick(server);
        LegendRuns.tick(server);
        for (var standing : new ArrayList<>(PORTALS.values())) step(server, standing);
        for (var sky : AtlasIsland.Sky.values()) {
            var atlas = server.getLevel(sky.dimension);
            if (atlas == null) continue;
            for (var player : List.copyOf(atlas.players()))
                if (!player.isSpectator()) AtlasIsland.tick(player);
        }
        if (ticks % 20 == 0) SeasonRecords.tick(server);
        if (ticks % 20 == 0)
            for (var id : List.copyOf(WAITING)) {
                var player = server.getPlayerList().getPlayer(id);
                if (player != null) deliver(player, store);
            }
    }

    private static void step(MinecraftServer server, Standing standing) {
        var player = server.getPlayerList().getPlayer(standing.owner);
        var level = server.getLevel(standing.dimension);
        if (player == null || level == null) { close(server, standing, null); return; }
        int left = standing.closesAt - server.getTickCount();
        if (left <= 0) { close(server, standing, "The portal closed. Your Charter is back."); return; }
        if (ticks % 20 == 0) {
            var site = StationSites.of(server).byKey(standing.siteKey);
            if (site == null || site.kind() != Station.ATLAS) { close(server, standing, "The Atlas is gone. Your Charter is back."); return; }
            if (level.isPositionEntityTicking(standing.spot) && AtlasDisplays.missing(level, standing.spot, standing.id())) draw(level, standing, left / 20);
            else if (level.isLoaded(standing.spot)) AtlasDisplays.relabel(level, standing.spot, standing.id(), label(standing, left / 20));
        }
        if (ticks % 3 == 0 && level.isLoaded(standing.spot)) sparks(level, standing, player);
        // from a few ticks old, so that clients have the gate before it is told to move
        int age = server.getTickCount() - standing.raisedAt;
        if (age >= 3 && (age - 3) % 10 == 0 && level.isLoaded(standing.spot)) AtlasDisplays.animate(level, standing.spot, standing.id(), 10);
        boolean inside = player.level() == level && Math.abs(player.getX() - (standing.spot.getX() + 0.5)) < 0.45
                && Math.abs(player.getZ() - (standing.spot.getZ() + 0.5)) < 0.45
                && player.getY() >= standing.spot.getY() - 0.2 && player.getY() < standing.spot.getY() + 1;
        if (!inside) { standing.armed = true; return; }
        if (!standing.armed || player.isSpectator() || player.isPassenger() || !player.isAlive()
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
        // where the way home leads: here, turned to face away from where the portal stood
        var island = store.atlasIsland(standing.owner, level.dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(), player.getYRot());
        var there = AtlasIsland.Island.of(island.slot(), standing.type);
        if (there.expedition() && !AtlasExpedition.ready(island.slot(), standing.plan())) {
            AtlasExpedition.prepare(there, standing.plan(), null);
            player.displayClientMessage(Component.literal("The islands are still forming...").withStyle(ChatFormatting.AQUA), true);
            return;
        }
        // an expedition's star lights when its Quarry is caught or beaten, not on the way in; the rest light at the door
        if (there.expedition()) store.enterAtlasPortalForHunt(UUID.randomUUID(), standing.owner, standing.charterId);
        else store.enterAtlasPortal(UUID.randomUUID(), standing.owner, standing.charterId);
        PORTALS.remove(standing.owner);
        AtlasDisplays.remove(level, standing.spot, standing.id());
        level.playSound(null, standing.spot, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.2f);
        SeasonLink.post(player, "gate.used");
        if (!AtlasIsland.arrive(player, island.slot(), standing.type)) {
            player.displayClientMessage(Component.literal("The island could not be raised.").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (there.expedition()) store.charter(standing.charterId).ifPresent(record -> {
            // one operation per Charter: however many times the callback runs, the star lights once
            var chart = UUID.nameUUIDFromBytes(("chart|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var spoils = UUID.nameUUIDFromBytes(("boss|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var map = UUID.nameUUIDFromBytes(("map|" + standing.charterId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ExpeditionWilds.start(player, there, AtlasExpedition.ground(there.slot()), store.charterRules().run(record.charter()), record.charter().tier(),
                    () -> {
                        try {
                            boolean open = store.legends(standing.owner).open();
                            store.chartAtlasStar(chart, standing.owner, standing.starId, standing.type);
                            if (!open && store.legends(standing.owner).open()) LegendRuns.opened(server, standing.owner);
                            LegendRuns.trail(server, store, standing.charterId, standing.owner, standing.type, record.charter().tier());
                        } finally {
                            payMap(server, store, map, standing.owner, record.charter().tier());
                        }
                    }, standing.starId,
                    () -> payBoss(server, store, spoils, standing.owner, record.charter().tier()),
                    beaten -> payWild(server, store, UUID.nameUUIDFromBytes(("shard|" + standing.charterId + "|" + beaten).getBytes(java.nio.charset.StandardCharsets.UTF_8)), standing.owner),
                    () -> store.settleAtlasRun(standing.charterId));
        });
        String way = AtlasIsland.DESIGNED.containsKey(standing.type) ? "The gold gate behind you leads home." : "Walk into the gold gate to go home.";
        player.displayClientMessage(Component.literal((there.expedition() ? "" : "A new star is charted. ") + way)
                .withStyle(ChatFormatting.AQUA), true);
        LOG.info("{} stepped through to island {} (star {}, charter {})", standing.ownerName, island.slot(), standing.starId, standing.charterId);
    }

    /** What finishing a map pays: a Charter of its own tier, so the next trip never depends on a boss. Recorded first, then handed over. */
    static void payMap(MinecraftServer server, ProgressionStore store, UUID operation, UUID owner, int tier) {
        var paid = store.payMapCharter(operation, owner, tier);
        if (paid.replayed()) return;
        LOG.info("{} finished a Charter's map: charter {}, tier {}", owner, ProgressionStore.charterId(operation), tier);
        finished(store, owner);
        WAITING.add(owner);
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return;
        player.sendSystemMessage(Component.literal("Map finished! You found a tier " + "I".repeat(tier) + " Route Charter.").withStyle(ChatFormatting.LIGHT_PURPLE));
        deliver(player, store);
    }

    /** One more finished map: noted for the Atlas page, and told to the guide. */
    private static void finished(ProgressionStore store, UUID owner) {
        try {
            var next = AtlasTabs.next(store.marks(owner));
            if (next != null) store.mark(owner, next);
            SeasonLink.post(owner, "map.finished", SeasonLink.with("count", AtlasTabs.maps(store.marks(owner), store.atlasStars(owner).size())));
            SeasonLink.post(owner, "charter.map", null);
            SeasonRecords.changed(owner);
        } catch (RuntimeException failure) {
            LOG.error("The finished map of {} could not be noted", owner, failure);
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
        deliver(player, store);
        if (candy) com.ascensionlib.wallet.WalletItems.deliverPending(player);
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
        server.execute(() -> {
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
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return true;
        player.sendSystemMessage(Component.literal("It drops an Imprint Shard!").withStyle(ChatFormatting.LIGHT_PURPLE));
        com.ascensionlib.wallet.WalletItems.deliverPending(player);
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

    /** Hands back the Charters waiting for this player, as far as their inventory has room. Not to the dead: what they carry has been dropped already. */
    private static void deliver(ServerPlayer player, ProgressionStore store) {
        if (!player.isAlive()) return;
        for (var waiting : store.atlasReturning(player.getUUID())) {
            var record = store.charter(waiting.charterId()).orElse(null);
            if (record == null || !record.held()) { store.atlasReturned(player.getUUID(), waiting.charterId()); continue; }
            // after a crash the item itself may have come back with the rolled-back inventory: one Charter is one item
            if (AtlasWeb.slotOf(player, waiting.charterId()) >= 0) { store.atlasReturned(player.getUUID(), waiting.charterId()); continue; }
            var stack = CharterItems.create(record, store.charterRules(), store.charterOwner(record.id()).isPresent(), player);
            if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(stack)) {
                if (!TOLD.contains(player.getUUID())) SeasonLink.post(player, "charter.waiting", SeasonLink.with("waiting", true));
                if (TOLD.add(player.getUUID()))
                    player.sendSystemMessage(Component.literal("Make room in your inventory: a Route Charter is waiting for you.")
                            .withStyle(ChatFormatting.YELLOW));
                return;
            }
            // the player is saved with it before the record of it waiting is gone, so a crash can lose neither
            ((com.ascensionlib.mixin.PlayerListAccessor) player.getServer().getPlayerList()).ascensionlib$save(player);
            store.atlasReturned(player.getUUID(), waiting.charterId());
        }
        WAITING.remove(player.getUUID());
        TOLD.remove(player.getUUID());
    }
}
