package com.ascensionlib.station;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The quiet particles of the shrine while nobody's wish is playing: motes circling the floating Jirachi and rising under it, a glimmer on the pool and on
 * the crystal tips. Kept sparse on purpose (a few a second), and vanilla particles, so a client needs nothing for them. They stop for a wish's show, which
 * brings its own. Now and then a crystal chimes, and a star slips down through the skylight into the pool.
 */
final class ShrineMotes {
    /** Ticks for a mote to go once round the statue, and how far out it circles: just clear of the flaps. */
    private static final int ORBIT = 200;
    private static final double ORBIT_RADIUS = 3.8;
    /** How far around the tags' place the pool glimmers, in blocks. */
    private static final double POOL = 6;

    /** Ticks a falling star takes from the skylight to the pool. */
    static final int FLIGHT = 28;
    /** The pitches a crystal chimes at: a pentatonic run, so any two of them sound well together. */
    static final float[] PITCHES = {0.84f, 1.0f, 1.122f, 1.26f, 1.498f, 1.682f};

    private record Falling(ServerLevel level, Vec3 from, Vec3 to, int start) {}

    /** The stars in flight now. Only touched on the server thread. */
    private static final List<Falling> FALLING = new ArrayList<>();

    private ShrineMotes() {}

    /** How far along its fall a star is {@code t} ticks in, 0 to 1: it gathers speed, like something dropped. */
    static double fraction(int t) {
        double f = Math.max(0, Math.min(1, t / (double) FLIGHT));
        return f * f;
    }

    /** A crystal tip chimes, softly. */
    static void chime(ServerLevel level, Vec3 tip) {
        level.playSound(null, tip.x, tip.y + 1, tip.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.45f, PITCHES[level.random.nextInt(PITCHES.length)]);
    }

    /** A star starts down from {@code from} (in the skylight) to land in the pool at {@code to}. */
    static void fall(ServerLevel level, Vec3 from, Vec3 to, int now) {
        FALLING.add(new Falling(level, from, to, now));
        level.playSound(null, to.x, to.y, to.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 0.5f, 1.6f);     // heard from the pool, not from the sky
    }

    /** Draws the stars in flight; called every tick. */
    static void step(int now) {
        for (var it = FALLING.iterator(); it.hasNext(); ) {
            var star = it.next();
            int t = now - star.start();
            var at = star.from().add(star.to().subtract(star.from()).scale(fraction(t)));
            star.level().sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 2, 0.06, 0.06, 0.06, 0.0);
            star.level().sendParticles(ParticleTypes.WAX_ON, at.x, at.y + 0.4, at.z, 1, 0.1, 0.2, 0.1, 0.0);
            if (t < FLIGHT) continue;
            star.level().sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 14, 0.4, 0.15, 0.4, 0.04);
            star.level().playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.6f, 1.9f);
            it.remove();
        }
    }

    /** While Jirachi is awake every crystal tip sends a mote of light up; called twice a second with the tips. */
    static void awakeColumns(ServerLevel level, java.util.List<Vec3> tips) {
        for (var tip : tips) one(level, ParticleTypes.END_ROD, tip.x + spread(level, 0.4), tip.y + 0.5, tip.z + spread(level, 0.4), 1, 0.06);
    }

    /** Forgets the stars in flight (the server is stopping). */
    static void stop() { FALLING.clear(); }

    /** Around a floating statue whose model's floor is {@code floor} above the world; called every {@link Levitation#STEP} ticks. */
    static void aroundStatue(ServerLevel level, Vec3 statue, double floor, int tick) {
        int beat = tick / Levitation.STEP;
        // two motes on opposite sides, taking turns, drifting up and down as they circle
        double angle = 2 * Math.PI * (tick % ORBIT) / ORBIT + (beat % 2) * Math.PI;
        one(level, ParticleTypes.END_ROD, statue.x + ORBIT_RADIUS * Math.cos(angle), floor + 2.4 + 0.8 * Math.sin(2 * angle),
                statue.z + ORBIT_RADIUS * Math.sin(angle), 0, 0);
        // its power, rising from under it
        if (beat % 2 == 0) one(level, ParticleTypes.END_ROD, statue.x + spread(level, 1.3), floor - 0.3, statue.z + spread(level, 1.3), 1, 0.025);
        // a gold glint somewhere about the star
        if (beat % 4 == 1) one(level, ParticleTypes.WAX_ON, statue.x + spread(level, 3), floor + 1 + 4 * level.random.nextDouble(), statue.z + spread(level, 2), 0, 0);
    }

    /** Over the pool in front of the statue ({@code stage}) and on one of the crystal {@code tips}; called twice a second. */
    static void aboutShrine(ServerLevel level, Vec3 stage, Vec3 tip) {
        one(level, ParticleTypes.GLOW, stage.x + spread(level, POOL), stage.y - 0.6 + 0.8 * level.random.nextDouble(), stage.z + spread(level, POOL), 0, 0);
        if (tip != null) one(level, ParticleTypes.WAX_OFF, tip.x + spread(level, 0.5), tip.y + 0.6 + spread(level, 0.5), tip.z + spread(level, 0.5), 0, 0);
    }

    private static double spread(ServerLevel level, double reach) { return (level.random.nextDouble() * 2 - 1) * reach; }

    /** One particle, moving straight up at {@code speed} when {@code up} is 1. A count of 0 is what makes the offsets a direction. */
    private static void one(ServerLevel level, ParticleOptions particle, double x, double y, double z, double up, double speed) {
        level.sendParticles(particle, x, y, z, 0, 0, up, 0, speed);
    }
}
