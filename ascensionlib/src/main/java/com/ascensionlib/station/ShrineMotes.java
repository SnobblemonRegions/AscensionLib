package com.ascensionlib.station;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The quiet particles of the shrine while nobody's wish is playing: motes circling the floating Jirachi and rising under it, a glimmer on the pool and on
 * the crystal tips. Kept sparse on purpose (a few a second), and vanilla particles, so a client needs nothing for them. They stop for a wish's show, which
 * brings its own.
 */
final class ShrineMotes {
    /** Ticks for a mote to go once round the statue, and how far out it circles: just clear of the flaps. */
    private static final int ORBIT = 200;
    private static final double ORBIT_RADIUS = 3.8;
    /** How far around the tags' place the pool glimmers, in blocks. */
    private static final double POOL = 6;

    private ShrineMotes() {}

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
