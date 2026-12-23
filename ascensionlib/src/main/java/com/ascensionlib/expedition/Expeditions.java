package com.ascensionlib.expedition;

import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.LaboratoryLoot;
import com.cobbleascend.domain.v1.MeridianGate;
import java.util.List;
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
 * Where the expeditions (docs/EXPEDITIONS-DESIGN.md) are in the world, and which of their blocks do something. Such a block is a container (a crafter, a
 * chest) whose loot table is an empty MARKER, {@code ascensionlib:expedition/<expedition>/<thing>}, like a laboratory's: a survival player cannot make one.
 * Never rename a thing or an expedition: both are written into generated chunks.
 */
public final class Expeditions {
    public static final String NAMESPACE = "ascensionlib";
    public static final String MARKER_PREFIX = "expedition/";

    /** One expedition standing in the world. The key names its start chunk, so it is stable for the life of the world. */
    public record Site(Expedition expedition, String key) {}

    /** A block that does something: {@code symbol_3} of the Meridian Gate. */
    public record Thing(Expedition expedition, String id) {
        /** The step a thing belongs to and its mark there, or empty for a hidden chest. */
        public Optional<String[]> mark() {
            if (id.startsWith("generator_")) return Optional.of(new String[] {MeridianGate.GENERATORS, id.substring(10)});
            if (id.startsWith("symbol_")) return Optional.of(new String[] {MeridianGate.SYMBOLS, id.substring(7)});
            return switch (id) {
                case "console" -> Optional.of(new String[] {MeridianGate.LOCK, MeridianGate.DONE});
                case "vault" -> Optional.of(new String[] {MeridianGate.VAULT, MeridianGate.DONE});
                default -> Optional.empty();
            };
        }

        public Optional<String> secret() {
            return id.startsWith("secret_") ? Optional.of(id.substring(7)) : Optional.empty();
        }

        /** The loot it holds, if it is a chest. Provisional: the laboratories' own containers, until the owner sets the expeditions' loot. */
        public Optional<LaboratoryLoot.Container> chest() {
            if (id.equals("vault")) return Optional.of(LaboratoryLoot.Container.VAULT);
            if (id.equals("supply")) return Optional.of(LaboratoryLoot.Container.SUPPLY);
            if (id.equals("terminal")) return Optional.of(LaboratoryLoot.Container.TERMINAL);
            return secret().isPresent() ? Optional.of(LaboratoryLoot.Container.SPECIMEN) : Optional.empty();
        }
    }

    private static final List<Expedition> ALL = List.of(MeridianGate.EXPEDITION);

    private Expeditions() {}

    public static List<Expedition> all() { return ALL; }

    public static Optional<Expedition> byId(String id) {
        return ALL.stream().filter(expedition -> expedition.id().equals(id)).findFirst();
    }

    /** The expedition the position lies inside. The chunk must be loaded. */
    public static Optional<Site> siteAt(ServerLevel level, BlockPos pos) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var expedition : ALL) {
            Structure structure = registry.get(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(NAMESPACE, expedition.id())));
            if (structure == null) continue;
            var start = level.structureManager().getStructureWithPieceAt(pos, structure);
            if (!start.isValid()) continue;
            var chunk = start.getChunkPos();
            return Optional.of(new Site(expedition, expedition.id() + "|" + level.dimension().location() + "/" + chunk.x + "," + chunk.z));
        }
        return Optional.empty();
    }

    /** What this block is to an expedition, if it still carries a marker. */
    public static Optional<Thing> thingOf(BlockEntity block) {
        if (!(block instanceof RandomizableContainerBlockEntity container) || container.getLootTable() == null) return Optional.empty();
        return thing(container.getLootTable().location());
    }

    static Optional<Thing> thing(ResourceLocation table) {
        if (!NAMESPACE.equals(table.getNamespace()) || !table.getPath().startsWith(MARKER_PREFIX)) return Optional.empty();
        var parts = table.getPath().substring(MARKER_PREFIX.length()).split("/");
        if (parts.length != 2) return Optional.empty();
        return byId(parts[0]).map(expedition -> new Thing(expedition, parts[1]));
    }
}
