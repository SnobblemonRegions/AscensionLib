package com.ascensionlib.signature;

import com.ascensionlib.signature.lua.Catalog;
import com.ascensionlib.signature.lua.Sprites;
import com.ascensionlib.signature.lua.Timeline;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormParticlePacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Plays {@link Timeline}s in the world, a tick at a time, to the players near enough to see. It only sends packets: nothing is spawned or changed. */
public final class SignatureStage {
    static final double SEEN_FROM = 48;

    /** Where a timeline plays: both middles, and the directions the script's side, up and forward mean there. */
    record Frame(Vec3 user, Vec3 target, Vec3 side, Vec3 forward) {
        static Frame of(Vec3 user, Vec3 target, Vec3 facing) {
            var along = new Vec3(target.x - user.x, 0, target.z - user.z);
            if (along.lengthSqr() < 0.01) along = new Vec3(facing.x, 0, facing.z);
            var forward = along.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : along.normalize();
            return new Frame(user, target, new Vec3(-forward.z, 0, forward.x), forward);
        }

        Vec3 at(Timeline.Place p) {
            return user.lerp(target, p.along()).add(side.scale(p.side())).add(0, p.up(), 0).add(forward.scale(p.forward()));
        }
    }

    private static final class Playing {
        ServerLevel level;
        Timeline timeline;
        Frame frame;
        int user = -1, target = -1, tick, next;
        /** Only this player sees it, or null for everyone near. */
        UUID only;
        Runnable onImpact, onEnd;
        boolean landed;
    }

    private static final List<Playing> PLAYING = new ArrayList<>();

    private SignatureStage() {}

    static Vec3 middle(Entity e) { return e.getBoundingBox().getCenter(); }

    /** In a battle: from one entity to another (the same one when the move is for its user). {@code onImpact} always runs, within the timeline's impact time. */
    static void play(Entity user, Entity target, Timeline timeline, Runnable onImpact) {
        if (!(user.level() instanceof ServerLevel level)) { onImpact.run(); return; }
        start(level, timeline, Frame.of(middle(user), middle(target), user.getLookAngle()), user, target, null, onImpact, () -> {});
    }

    static void start(ServerLevel level, Timeline timeline, Frame frame, Entity user, Entity target, UUID only, Runnable onImpact, Runnable onEnd) {
        var p = new Playing();
        p.level = level;
        p.timeline = timeline;
        p.frame = frame;
        if (user instanceof PokemonEntity) p.user = user.getId();
        if (target instanceof PokemonEntity) p.target = target.getId();
        p.only = only;
        p.onImpact = onImpact;
        p.onEnd = onEnd;
        PLAYING.add(p);
        if (only == null) for (var v : viewers(level.getServer(), p)) onStage.starts(v, frame.user(), frame.target());
    }

    static void tick(MinecraftServer server) {
        if (PLAYING.isEmpty()) return;
        // what a callback starts plays from the next tick
        for (var p : List.copyOf(PLAYING)) {
            var viewers = viewers(server, p);
            var events = p.timeline.events();
            while (p.next < events.size() && events.get(p.next).tick() <= p.tick) show(p, events.get(p.next++), viewers);
            if (!p.landed && p.tick >= p.timeline.impact()) { p.landed = true; p.onImpact.run(); }
            if (p.tick++ >= p.timeline.length()) {
                PLAYING.remove(p);
                p.onEnd.run();
            }
        }
    }

    /** Hears of every move that starts in a battle, for each player who sees it: where its user and its target are. */
    public interface OnStage { void starts(ServerPlayer viewer, Vec3 user, Vec3 target); }

    private static OnStage onStage = (viewer, user, target) -> {};

    public static void onStage(OnStage listener) { onStage = listener; }

    static void clear() { PLAYING.clear(); }

    private static List<ServerPlayer> viewers(MinecraftServer server, Playing p) {
        if (p.only != null) {
            var one = server.getPlayerList().getPlayer(p.only);
            return one == null || one.serverLevel() != p.level ? List.of() : List.of(one);
        }
        var mid = p.frame.user().lerp(p.frame.target(), 0.5);
        return p.level.getPlayers(x -> x.position().distanceToSqr(mid) <= SEEN_FROM * SEEN_FROM);
    }

    private static void show(Playing p, Timeline.Event e, List<ServerPlayer> viewers) {
        if (viewers.isEmpty()) return;
        var at = p.frame.at(e.at());
        switch (e.kind()) {
            case DUST -> {
                var c = new Vector3f((e.color() >> 16 & 255) / 255f, (e.color() >> 8 & 255) / 255f, (e.color() & 255) / 255f);
                vanilla(viewers, new DustParticleOptions(c, (float) e.size()), at, e.count(), (float) e.spread());
            }
            case SPARK -> {
                if (Catalog.VANILLA.contains(e.what())) {
                    if (BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.withDefaultNamespace(e.what())) instanceof ParticleOptions simple) vanilla(viewers, simple, at, 1, 0);
                } else {
                    var packet = new SpawnSnowstormParticlePacket(ResourceLocation.fromNamespaceAndPath("cobblemon", e.what()), at);
                    for (var v : viewers) packet.sendToPlayer(v);
                }
            }
            case SHOW, POP -> {
                var packet = new SpawnSnowstormParticlePacket(ResourceLocation.fromNamespaceAndPath("ascensionlib", Sprites.effect(e)), at);
                for (var v : viewers) packet.sendToPlayer(v);
            }
            case SOUND -> {
                var id = ResourceLocation.fromNamespaceAndPath(Catalog.VANILLA_SOUNDS.contains(e.what()) ? "minecraft" : "cobblemon", e.what());
                var packet = new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(id)), SoundSource.NEUTRAL, at.x, at.y, at.z, (float) e.size(), (float) e.spread(), p.level.random.nextLong());
                for (var v : viewers) v.connection.send(packet);
            }
            case POSE -> {
                int id = e.at().along() < 0.5 ? p.user : p.target;
                if (id < 0) return;
                var packet = new PlayPosableAnimationPacket(id, Set.of(e.what()), List.of());
                for (var v : viewers) packet.sendToPlayer(v);
            }
        }
    }

    private static void vanilla(List<ServerPlayer> viewers, ParticleOptions options, Vec3 at, int count, float spread) {
        var packet = new ClientboundLevelParticlesPacket(options, true, at.x, at.y, at.z, spread, spread, spread, 0, count);
        for (var v : viewers) v.connection.send(packet);
    }
}
