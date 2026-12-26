package com.ascensionlib.atlas;

import com.cobbleascend.domain.Rarity;
import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The lights that lead a run's owner about: all sent to that one player, so an expedition costs nobody else anything. */
final class ExpeditionMarks {
    private static final int BEAM = 16;
    /** A marker's colours: {@code foot} the shaft where it stands, {@code top} above, {@code ring} what turns on the ground. */
    record Look(ParticleOptions foot, ParticleOptions top, ParticleOptions ring) {
        static Look of(int rgb) {
            var c = colour(rgb);
            // a shaft is bright at its foot and pales as it climbs; two bands are enough to read as shading
            var pale = new Vector3f(c).lerp(new Vector3f(1f, 1f, 1f), 0.6f);
            return new Look(new DustParticleOptions(c, 2.4f), new DustParticleOptions(pale, 1.6f), new DustParticleOptions(c, 0.9f));
        }
    }

    static final Look GOLD = Look.of(0xffc733), RED = Look.of(0xff334d), GREEN = Look.of(0x6ed278), BLUE = Look.of(0x5fb4ff), PINK = Look.of(0xff8ab0),
            VIOLET = Look.of(0xaf69ff), WHITE = Look.of(0xe8f0ff), ORANGE = Look.of(0xff8a3a), TEAL = Look.of(0x4fd6c4);

    /** The corners and middle of a small diamond, in blocks: the gem over the prize. */
    private static final double[][] GEM = {{0, 0.45}, {0.3, 0}, {0, -0.45}, {-0.3, 0}, {0, 0}};

    private ExpeditionMarks() {}

    static Vector3f colour(int rgb) { return new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f); }

    /** A shaft of light with a ring turning at its foot. The ring reads in daylight from far away, the shaft at night. */
    static void beam(ServerLevel level, ServerPlayer player, Vec3 at, Look look, int ticks, boolean calm) {
        // a speck of the shaft lives 12 ticks at the least and this is called every 4: every other one in turn leaves no gap
        for (int h = calm ? 0 : ticks / 4 % 2; h < BEAM; h += calm ? 3 : 2)
            level.sendParticles(player, h < BEAM / 2 ? look.foot() : look.top(), true, at.x, at.y + h, at.z, 1, 0.08, 0, 0.08, 0);
        ring(level, player, at, look, ticks, calm ? 6 : 12, 1.2);
    }

    static void ring(ServerLevel level, ServerPlayer player, Vec3 at, Look look, int ticks, int points, double radius) {
        for (int i = 0; i < points; i++) {
            double a = ticks / 20.0 + i * (Math.PI * 2 / points);
            level.sendParticles(player, look.ring(), true, at.x + Math.cos(a) * radius, at.y + 0.15, at.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    /** The rarity gem over the prize, so its floor is read before the fight. */
    static void gem(ServerLevel level, ServerPlayer player, Vec3 at, Rarity floor, int ticks) {
        var dust = new DustParticleOptions(gemColour(floor), 1.3f);
        double bob = Math.sin(ticks / 6.0) * 0.15;                                    // a speck lives about a second, so it is redrawn often
        for (double[] p : GEM) level.sendParticles(player, dust, true, at.x + p[0], at.y + 3.2 + bob + p[1], at.z, 1, 0, 0, 0, 0);
    }

    /** Something was found or done here: a wide ring and rays of light. */
    static void burst(ServerLevel level, ServerPlayer player, Vec3 at) {
        for (int i = 0; i < 24; i++) {
            double a = i * (Math.PI * 2 / 24);
            level.sendParticles(player, ParticleTypes.END_ROD, true, at.x + Math.cos(a) * 0.6, at.y + 0.3, at.z + Math.sin(a) * 0.6, 0,
                    Math.cos(a), 0.15, Math.sin(a), 0.25);
        }
        for (int i = 0; i < 6; i++) level.sendParticles(player, ParticleTypes.END_ROD, true, at.x, at.y + 0.5 + i * 0.5, at.z, 0, 0, 1, 0, 0.1);
    }

    static void puff(ServerLevel level, ServerPlayer player, Vec3 at) {
        level.sendParticles(player, ParticleTypes.CLOUD, true, at.x, at.y + 0.6, at.z, 14, 0.4, 0.4, 0.4, 0.02);
    }

    /** A line of light from one place toward another, {@code length} blocks of it. */
    static void ribbon(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 toward, double length, List<Look> looks) {
        var way = toward.subtract(from).normalize();
        for (double d = 0; d < length; d += 1.5) {
            var at = from.add(way.scale(d)).add(0, Math.sin(d / 7) * 2.5, 0);
            var look = looks.get((int) (d / 6) % looks.size());
            level.sendParticles(player, look.foot(), true, at.x, at.y, at.z, 2, 0.2, 0.9, 0.2, 0);
        }
    }

    /** The gem colour of a rarity (design/rarity-colors.json): Rare blue, Epic purple, Awakened gold, Radiant red. */
    static Vector3f gemColour(Rarity rarity) {
        var sparkle = sparkle(rarity);
        if (sparkle != null) return sparkle;
        return rarity == Rarity.RARE ? colour(0x5fb4ff) : rarity == Rarity.UNCOMMON ? colour(0x6ed278) : new Vector3f(0.78f, 0.78f, 0.78f);
    }

    /** The sparkle colour of a rarity (design/rarity-colors.json: Epic, Awakened, Radiant), or null for the ones that do not sparkle. */
    static Vector3f sparkle(Rarity rarity) {
        return switch (rarity) {
            case EPIC -> colour(0xaf69ff);
            case LEGENDARY -> colour(0xffd437);
            case MYTHICAL -> colour(0xff3448);
            default -> null;
        };
    }
}
