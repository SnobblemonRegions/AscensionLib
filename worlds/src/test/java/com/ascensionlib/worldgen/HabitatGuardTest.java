package com.ascensionlib.worldgen;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import net.minecraft.data.worldgen.features.FeatureUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import org.junit.jupiter.api.Test;

class HabitatGuardTest {
    private static boolean holds(Map<String, Set<Long>> references) { return HabitatGuard.holdsOurs(references, ResourceLocation::parse); }

    @Test
    void onlyOurStructuresKeepAHabitatOut() {
        assertTrue(holds(Map.of("minecraft:end_city", Set.of(1L), "ascensionlib:hollow_moon", Set.of(2L))));
        assertFalse(holds(Map.of("minecraft:end_city", Set.of(1L), "cobblemon:ruins/x", Set.of(3L))));
        assertFalse(holds(Map.of("ascensionlib:hollow_moon", Set.of())), "a chunk may keep the name of a structure that does not touch it");
        assertFalse(HabitatGuard.holdsOurs(Map.of("unknown", Set.of(1L)), name -> null));
    }

    /** Lava pools, pillars, springs and holes stay out of finished structures; ores and glowstone may stay. */
    @Test
    void whatRuinsAStructureIsKeptOut() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        for (var feature : java.util.List.of(Feature.DELTA_FEATURE, Feature.BASALT_COLUMNS, Feature.BASALT_PILLAR, Feature.SPRING, Feature.LAKE, Feature.GEODE, Feature.MONSTER_ROOM, Feature.HUGE_FUNGUS, Feature.CHORUS_PLANT))
            assertTrue(HabitatGuard.ruins(feature), feature.getClass().getSimpleName());
        for (var feature : java.util.List.of(Feature.ORE, Feature.GLOWSTONE_BLOB, Feature.REPLACE_BLOBS, Feature.RANDOM_PATCH, Feature.TREE))
            assertFalse(HabitatGuard.ruins(feature), feature.getClass().getSimpleName());
    }

    /** The Nether's fires would burn the camps down; its other patches (mushrooms, roots) may stay. */
    @Test
    void naturalFireIsKeptOut() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        assertTrue(HabitatGuard.lights(patch(Blocks.FIRE)));
        assertTrue(HabitatGuard.lights(patch(Blocks.SOUL_FIRE)));
        assertFalse(HabitatGuard.lights(patch(Blocks.BROWN_MUSHROOM)));
        assertFalse(HabitatGuard.lights(FeatureConfiguration.NONE));
    }

    private static FeatureConfiguration patch(Block block) {
        return FeatureUtils.simplePatchConfiguration(Feature.SIMPLE_BLOCK, new SimpleBlockConfiguration(BlockStateProvider.simple(block)));
    }
}
