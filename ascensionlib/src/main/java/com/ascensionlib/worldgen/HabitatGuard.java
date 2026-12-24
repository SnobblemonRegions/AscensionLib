package com.ascensionlib.worldgen;

import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.levelgen.feature.BasaltColumnsFeature;
import net.minecraft.world.level.levelgen.feature.BasaltPillarFeature;
import net.minecraft.world.level.levelgen.feature.ChorusPlantFeature;
import net.minecraft.world.level.levelgen.feature.DeltaFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.HugeFungusFeature;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps Cobblemon's habitats (chorus briars, fungal dwellings, rocky outcrops and the rest) out of our structures.
 *
 * <p>A habitat is a feature some 24 blocks across, air included. Our structures are placed last in their own chunk, but a chunk decorated later writes into its
 * neighbours, and a habitat there cut a hole through a finished Hollow Moon, a guard with it. Every chunk knows the structures that touch it before any
 * chunk is decorated, so a habitat that could reach one of ours is not placed at all. Vanilla's nether fossils do the same and stood in the Cinder Colosseum's
 * arena, and basalt deltas put lava pools on the Dragon's Rest's road; they ask here too.
 */
public final class HabitatGuard {
    private HabitatGuard() {}

    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Worldgen");
    private static final String NAMESPACE = "ascensionlib";
    /** Cobblemon's class for all its habitats; the mixin names it too. Checked against 1.8.2. */
    private static final String FEATURE = "com.cobblemon.mod.common.world.feature.structure.CobblemonFeature";

    /** Whether a habitat at {@code origin} could write into one of our structures. A feature may only write to the chunk being decorated and the eight around
     * it, and about others the game must not be asked: that stops the server. */
    public static boolean reachesOurs(WorldGenLevel level, BlockPos origin) {
        var registry = level.registryAccess().registry(Registries.STRUCTURE).orElse(null);
        if (registry == null) return false;
        int cx = SectionPos.blockToSectionCoord(origin.getX()), cz = SectionPos.blockToSectionCoord(origin.getZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (level instanceof WorldGenRegion region && region.getCenter().getChessboardDistance(new ChunkPos(cx + dx, cz + dz)) > 1) continue;
                var chunk = level.getChunk(cx + dx, cz + dz, ChunkStatus.STRUCTURE_REFERENCES, false);
                if (chunk != null && holdsOurs(chunk.getAllReferences(), registry::getKey)) return true;
            }
        }
        return false;
    }

    /**
     * Whether this vanilla feature leaves holes, lava or pillars in what it reaches: deltas, basalt columns and pillars, springs, lakes, geodes and monster rooms, and the
     * giant fungi of the crimson and warped forests, whose caps lay across the Emberwing Roost's stair, and wild chorus, which grew over the way along the Starfall Observatory's ring and left loose ends in its hall. The others (ores, mushrooms,
     * glowstone) only touch natural rock or empty floor and may stay; for fire see {@link #lights}.
     */
    public static boolean ruins(Feature<?> feature) {
        return feature instanceof DeltaFeature || feature instanceof BasaltColumnsFeature || feature instanceof BasaltPillarFeature || feature instanceof SpringFeature
                || feature instanceof LakeFeature || feature instanceof GeodeFeature || feature instanceof MonsterRoomFeature || feature instanceof HugeFungusFeature
                || feature instanceof ChorusPlantFeature;
    }

    /** Whether this is one of the Nether's patches of fire. They burn for ever on netherrack, and our camps are wool and wood. */
    public static boolean lights(FeatureConfiguration config) {
        return config instanceof RandomPatchConfiguration patch && patch.feature().value().feature().value().config() instanceof SimpleBlockConfiguration block
                && block.toPlace() instanceof SimpleStateProvider provider && provider.getState(RandomSource.create(0), BlockPos.ZERO).getBlock() instanceof BaseFireBlock;
    }

    static <S> boolean holdsOurs(Map<S, ? extends java.util.Collection<Long>> references, Function<S, ResourceLocation> names) {
        for (var entry : references.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            var name = names.apply(entry.getKey());
            if (name != null && name.getNamespace().equals(NAMESPACE)) return true;
        }
        return false;
    }

    /** Says so at start-up if an update of Cobblemon has moved what the mixin hooks: the structures still generate, only unprotected. */
    public static void check() {
        try {
            for (var method : Class.forName(FEATURE).getDeclaredMethods()) if (method.getName().contains("ascensionlib$keepOut")) return;
            LOG.warn("Cobblemon's habitats could not be hooked, so one may now and then be placed over an AscensionLib structure.");
        } catch (ClassNotFoundException | LinkageError gone) {
            LOG.warn("Cobblemon's habitat feature is not where it was, so a habitat may now and then be placed over an AscensionLib structure.");
        }
    }
}
