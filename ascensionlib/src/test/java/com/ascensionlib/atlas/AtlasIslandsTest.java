package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.Rules;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The island files are written by tools/atlas_islands.py and tools/atlas_grass.py. The game reads a block it does not know as air, without a word. */
class AtlasIslandsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void everyDesignedTypeHasItsIslandItsBiomeAndItsSky() {
        for (var entry : AtlasIsland.DESIGNED.entrySet()) {
            assertTrue(Rules.TYPES.contains(entry.getKey()), entry.getKey());
            for (var file : files(entry.getKey()))
                assertNotNull(resource("structure/atlas/" + file + ".nbt"), file + " has no island; run the atlas tools");
            assertNotNull(resource("worldgen/biome/atlas_" + entry.getKey() + ".json"), entry.getKey() + " has no biome");
        }
        for (var sky : AtlasIsland.Sky.values()) {
            var name = sky.dimension.location().getPath();
            assertNotNull(resource("dimension/" + name + ".json"), name);
            assertNotNull(resource("dimension_type/" + name + ".json"), name);
        }
    }

    @Test void everyIslandIsMadeOfRealBlocksWithRoomToArrive() throws IOException {
        for (var type : AtlasIsland.DESIGNED.keySet()) {
            var island = AtlasIsland.Island.of(0, type);
            assertTrue(island.expedition(), type + " should have an expedition");
            var blocks = blocks(type + "/" + ExpeditionLayout.CAMP, AtlasExpedition.ORIGIN);
            var centre = island.centre();
            var ring = island.ring().subtract(centre);
            var arrival = BlockPos.containing(0.5, 1, island.arrivesAt());
            for (var feet : new BlockPos[] {ring, arrival}) {
                var floor = blocks.get(feet.below());
                assertNotNull(floor, type + ": nothing to stand on at " + feet.toShortString());
                assertTrue(!floor.equals("water") && !floor.equals("lava"), type + ": " + floor + " at " + feet.toShortString());
                assertTrue(!blocks.containsKey(feet) && !blocks.containsKey(feet.above()), type + ": no room at " + feet.toShortString());
            }
            assertTrue(blocks.containsValue("barrier"), type + " has no fence round it");
            // the lowest block stays above where a fallen player is picked up, and the marker stays under it
            int lowest = blocks.keySet().stream().mapToInt(BlockPos::getY).min().orElseThrow();
            assertTrue(AtlasIsland.FLOOR + lowest > AtlasIsland.LOST, type + " reaches down to " + (AtlasIsland.FLOOR + lowest));
        }
    }

    @Test void everyExpeditionIslandIsMadeOfRealBlocksWithADockToBridgeFromOnEachOpenSide() throws IOException {
        for (var name : ExpeditionLayout.ROSTERS.keySet().stream().flatMap(type -> files(type).stream()).toList()) {
            var blocks = blocks(name, AtlasExpedition.ORIGIN);
            int[][] docks = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            for (var side : docks) {
                if (name.endsWith("/" + ExpeditionLayout.CAMP) && side[1] == 1) continue;          // the way home, never bridged
                var feet = new BlockPos(side[0] * AtlasExpedition.DOCK, 1, side[1] * AtlasExpedition.DOCK);
                assertNotNull(blocks.get(feet.below()), name + ": no dock at " + feet.toShortString());
                assertTrue(!blocks.containsKey(feet) && !blocks.containsKey(feet.above()), name + ": no room at " + feet.toShortString());
            }
            assertTrue(blocks.containsValue("barrier"), name + " has no fence round it");
            // no island reaches into the next one's cell further than the bridge between them
            for (var at : blocks.keySet())
                assertTrue(Math.abs(at.getX()) <= 28 && Math.abs(at.getZ()) <= 28, name + " is too wide at " + at.toShortString());
        }
    }

    @Test void everyWildSpotIsOpenGroundOnItsOwnIsland() throws IOException {
        for (var type : ExpeditionLayout.ROSTERS.keySet()) wildSpotsAreOpenGround(type);
    }

    private void wildSpotsAreOpenGround(String type) throws IOException {
        var spots = ExpeditionHunt.spots(type);
        var islands = new ArrayList<>(ExpeditionLayout.roster(type).others());
        islands.add(ExpeditionLayout.roster(type).finale());
        assertEquals(Set.copyOf(islands), spots.keySet(), type + ": a spot list for every island but the camp");
        for (var entry : spots.entrySet()) {
            var name = entry.getKey();
            var blocks = blocks(type + "/" + name, AtlasExpedition.ORIGIN);
            assertTrue(entry.getValue().size() >= 4, name + " has too few places for wild Pokemon");
            for (var spot : entry.getValue()) {
                var feet = new BlockPos(spot.x(), spot.y(), spot.z());
                var floor = blocks.get(feet.below());
                assertNotNull(floor, name + ": nothing to stand on at " + feet.toShortString());
                assertTrue(solid(floor), name + ": " + floor + " is no ground, at " + feet.toShortString());
                for (var room : new BlockPos[] {feet, feet.above(), feet.above(2)}) {
                    var block = blocks.get(room);
                    assertTrue(block == null || !solid(block) && !block.equals("water") && !block.equals("lava"), name + ": " + block + " in the way at " + room.toShortString());
                }
            }
        }
    }

    private static boolean solid(String block) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(block)).defaultBlockState().blocksMotion();
    }

    @Test void whereAPlayerStandsSaysWhichIslandTheyAreOn() {
        for (var type : Rules.TYPES) {
            var island = AtlasIsland.Island.of(3, type);
            var centre = island.centre();
            int east = ExpeditionLayout.WIDE * AtlasExpedition.SPACING + 32, north = ExpeditionLayout.DEEP * AtlasExpedition.SPACING + 32;
            for (int[] off : new int[][] {{0, 0}, {-32, -32}, {31, 31}, {-east, -north}, {east, 31}})
                assertEquals(island, AtlasIsland.Island.at(centre.getX() + off[0], centre.getZ() + off[1]), type);
        }
        var plain = Rules.TYPES.stream().filter(t -> !AtlasIsland.DESIGNED.containsKey(t)).findFirst().orElseThrow();
        assertEquals(new AtlasIsland.Island(3, null), AtlasIsland.Island.of(3, plain), "a type with no design of its own gets the plain island");
    }

    private static InputStream resource(String path) {
        return AtlasIslandsTest.class.getResourceAsStream("/data/ascensionlib/" + path);
    }

    /** The structure files a type's ground is made of. */
    private static List<String> files(String type) {
        return ExpeditionLayout.roster(type).files().stream().map(name -> type + "/" + name).toList();
    }

    /** Block name by position, relative to the island's centre. */
    private static Map<BlockPos, String> blocks(String type, BlockPos origin) throws IOException {
        CompoundTag root;
        try (var in = resource("structure/atlas/" + type + ".nbt")) {
            root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
        var palette = root.getList("palette", Tag.TAG_COMPOUND);
        var names = new String[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            var entry = palette.getCompound(i);
            var id = ResourceLocation.parse(entry.getString("Name"));
            assertTrue(BuiltInRegistries.BLOCK.containsKey(id), type + ": no such block " + id);
            var definition = BuiltInRegistries.BLOCK.get(id).getStateDefinition();
            for (var property : entry.getCompound("Properties").getAllKeys()) {
                var known = definition.getProperty(property);
                assertNotNull(known, type + ": " + id + " has no property " + property);
                assertTrue(known.getValue(entry.getCompound("Properties").getString(property)).isPresent(), type + ": " + id + " " + property);
            }
            names[i] = id.getPath();
        }
        var blocks = new HashMap<BlockPos, String>();
        for (Tag tag : (ListTag) root.get("blocks")) {
            var block = (CompoundTag) tag;
            var at = block.getList("pos", Tag.TAG_INT);
            blocks.put(origin.offset(at.getInt(0), at.getInt(1), at.getInt(2)), names[block.getInt("state")]);
        }
        return blocks;
    }
}
