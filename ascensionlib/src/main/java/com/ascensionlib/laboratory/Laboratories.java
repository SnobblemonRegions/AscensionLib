package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.LaboratoryLoot;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Abandoned Laboratories (docs/LABORATORY-DESIGN.md): an overworld structure from the mod's own datapack ({@code worldgen/structure/laboratory},
 * templates under {@code structure/laboratory/}). Its containers are recognised by a loot-table MARKER ({@code ascensionlib:laboratory/<kind>},
 * an empty table, so a hopper or an explosion that unpacks one yields nothing); a survival player cannot make a container that carries one.
 * Guards are Pokemon that spawn inside it ({@code spawn_pool_world/laboratory.json}); each is marked with its structure's {@link Kind#guardTier()} when it spawns.
 * The Deep Campus ({@code laboratory_complex}, docs/LABORATORY-DESIGN.md) shares the containers, marker tables and guards' rules.
 */
public final class Laboratories {
    public static final String NAMESPACE = "ascensionlib";
    public static final ResourceKey<Structure> STRUCTURE =
            ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(NAMESPACE, "laboratory"));
    /** The marker tables' folder: {@code ascensionlib:laboratory/supply} and so on. Never rename: it is written into generated chunks. */
    public static final String MARKER_PREFIX = "laboratory/";
    /** The vanilla and Cobblemon items each container also holds: {@code ascensionlib:chests/laboratory/<kind>}. */
    public static final String FILLER_PREFIX = "chests/laboratory/";
    /** Project Fusion's items, in tables of their own that load only with that mod: one unknown item would void a whole table. */
    public static final String FUSION_PREFIX = "chests/laboratory/fusion/";
    /** The profile tier an Annex guard is rated at (the tier-3 row of the zone rarity table, {@code ZoneRarity}). Provisional, 2026-11-20. */
    public static final int GUARD_TIER = 3;

    /**
     * The kinds of laboratory structure. The name is the structure's id under {@code ascensionlib:} (never rename: it is written into generated
     * chunks) and the tier is what its wild guards are rated at. The Deep Campus is bigger and deeper than the Annex, so its guards are one tier up.
     */
    public enum Kind {
        ANNEX("laboratory", GUARD_TIER),
        CAMPUS("laboratory_complex", 4),
        /** The Security Annex: held by trainers ({@link GarrisonRuntime}); no wild guards spawn there, its trainers are rated at this tier. */
        GUARDED("laboratory_guarded", 4);

        private final ResourceKey<Structure> structure;
        private final int guardTier;

        Kind(String id, int guardTier) {
            this.structure = ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(NAMESPACE, id));
            this.guardTier = guardTier;
        }

        public ResourceKey<Structure> structure() { return structure; }
        public int guardTier() { return guardTier; }
    }

    private Laboratories() {}

    /** The laboratory container this block entity is, if it still carries a marker. */
    public static Optional<LaboratoryLoot.Container> containerOf(BlockEntity blockEntity) {
        if (!(blockEntity instanceof RandomizableContainerBlockEntity container)) return Optional.empty();
        var table = container.getLootTable();
        if (table == null) return Optional.empty();
        var id = table.location();
        var expedition = com.ascensionlib.expedition.Expeditions.thingOf(blockEntity);
        if (expedition.isPresent()) return expedition.get().chest();
        if (!NAMESPACE.equals(id.getNamespace()) || !id.getPath().startsWith(MARKER_PREFIX)) return Optional.empty();
        try {
            return Optional.of(LaboratoryLoot.Container.fromId(id.getPath().substring(MARKER_PREFIX.length())));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }

    /** Where a container is, stable for the life of the world: the claim key every player's search is paid under. */
    public static String containerKey(ServerLevel level, BlockPos pos) {
        return level.dimension().location() + "/" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    /** Which laboratory the position lies inside, by its pieces (not merely its outer bounds). The chunk must be loaded. */
    public static Optional<Kind> kindAt(ServerLevel level, BlockPos pos) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var kind : Kind.values()) {
            Structure structure = registry.get(kind.structure());
            if (structure != null && level.structureManager().getStructureWithPieceAt(pos, structure).isValid()) return Optional.of(kind);
        }
        return Optional.empty();
    }

    /**
     * A guarded laboratory's identity: its dimension and start chunk, stable for the life of the world. Present only inside a {@link Kind#GUARDED}
     * structure's pieces; the key {@link GarrisonRecords} files a beaten Head of Security under.
     */
    public static Optional<String> labKey(ServerLevel level, BlockPos pos) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(Kind.GUARDED.structure());
        if (structure == null) return Optional.empty();
        var start = level.structureManager().getStructureWithPieceAt(pos, structure);
        if (!start.isValid()) return Optional.empty();
        var chunk = start.getChunkPos();
        return Optional.of(level.dimension().location() + "/" + chunk.x + "," + chunk.z);
    }

    /** Whether the position lies inside any laboratory's pieces. */
    public static boolean isInside(ServerLevel level, BlockPos pos) {
        return kindAt(level, pos).isPresent();
    }
}
