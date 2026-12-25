package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * The landmark templates (tools/structures) and their station lists agree: each template is a vanilla structure file for 1.21.1, its anchor is inside it,
 * and every station the sidecar lists stands on a barrier block (that is what {@link Stations} treats a station as).
 */
class LandmarkTemplatesTest {
    private static final int DATA_VERSION_1_21_1 = 3955;

    @Test
    void everyLandmarkTemplateMatchesItsStationList() throws IOException {
        for (var landmark : LandmarkCommands.Landmark.values()) {
            String base = "/data/ascensionlib/structure/" + landmark.template;
            var nbtStream = LandmarkTemplatesTest.class.getResourceAsStream(base + ".nbt");
            if (nbtStream == null) continue;                                                  // a landmark that is not generated yet
            CompoundTag root;
            try (nbtStream) {
                root = NbtIo.readCompressed(nbtStream, NbtAccounter.unlimitedHeap());
            }
            assertEquals(DATA_VERSION_1_21_1, root.getInt("DataVersion"), landmark.template);
            var size = root.getList("size", Tag.TAG_INT);
            assertEquals(3, size.size(), landmark.template);
            var palette = root.getList("palette", Tag.TAG_COMPOUND);
            var blocks = root.getList("blocks", Tag.TAG_COMPOUND);
            assertTrue(blocks.size() > 100, landmark.template + " has blocks");
            for (int i = 0; i < blocks.size(); i++) {
                var block = blocks.getCompound(i);
                int state = block.getInt("state");
                assertTrue(state >= 0 && state < palette.size(), landmark.template + ": block state in the palette");
                var pos = block.getList("pos", Tag.TAG_INT);
                for (int axis = 0; axis < 3; axis++)
                    assertTrue(pos.getInt(axis) >= 0 && pos.getInt(axis) < size.getInt(axis), landmark.template + ": block inside its size");
            }
            var sidecarStream = LandmarkTemplatesTest.class.getResourceAsStream(base + ".stations.json");
            assertNotNull(sidecarStream, landmark.template + " needs its station list");
            try (var in = new InputStreamReader(sidecarStream, StandardCharsets.UTF_8)) {
                var sidecar = JsonParser.parseReader(in).getAsJsonObject();
                var anchor = sidecar.getAsJsonArray("anchor");
                for (int axis = 0; axis < 3; axis++)
                    assertTrue(anchor.get(axis).getAsInt() >= 0 && anchor.get(axis).getAsInt() < size.getInt(axis), landmark.template + ": the anchor is inside");
                if (sidecar.has("props")) for (var entry : sidecar.getAsJsonArray("props")) {
                    var prop = entry.getAsJsonObject();
                    assertTrue(LandmarkProps.Prop.of(prop.get("kind").getAsString()) != null || com.ascensionlib.research.ResearchBoard.isBoard(prop.get("kind").getAsString()), "a known prop kind: " + prop);
                    var at = prop.getAsJsonArray("pos");
                    for (int axis = 0; axis < 3; axis++)
                        assertTrue(at.get(axis).getAsInt() >= 0 && at.get(axis).getAsInt() < size.getInt(axis), landmark.template + ": a prop stands inside the template " + prop);
                }
                var stations = sidecar.getAsJsonArray("stations");
                assertTrue(stations.size() >= 1 || sidecar.has("rite"), landmark.template + " has a station or a rite");
                if (sidecar.has("rite")) {
                    var rite = sidecar.getAsJsonObject("rite");
                    var inside = new java.util.ArrayList<com.google.gson.JsonElement>();
                    var tiers = new java.util.HashSet<String>();
                    for (var entry : rite.getAsJsonArray("stones")) {
                        var stone = entry.getAsJsonObject();
                        tiers.add(stone.get("tier").getAsString().toUpperCase(java.util.Locale.ROOT));
                        inside.add(stone.get("pos"));
                        var p = stone.getAsJsonArray("pos");
                        boolean barrier = false;
                        for (int i = 0; i < blocks.size() && !barrier; i++) {
                            var pos = blocks.getCompound(i).getList("pos", Tag.TAG_INT);
                            if (pos.getInt(0) == p.get(0).getAsInt() && pos.getInt(1) == p.get(1).getAsInt() && pos.getInt(2) == p.get(2).getAsInt())
                                barrier = palette.getCompound(blocks.getCompound(i).getInt("state")).getString("Name").equals("minecraft:barrier");
                        }
                        assertTrue(barrier, landmark.template + ": an offering stone stands on a barrier block " + stone);
                    }
                    assertEquals(java.util.Set.of("BRONZE", "SILVER", "GOLD"), tiers, landmark.template + ": one stone for each stake");
                    inside.add(rite.get("stage"));
                    inside.add(rite.get("comet"));
                    rite.getAsJsonArray("lights").forEach(inside::add);
                    for (var at : inside)
                        for (int axis = 0; axis < 3; axis++) {
                            int v = at.getAsJsonArray().get(axis).getAsInt();
                            assertTrue(v >= 0 && v < size.getInt(axis), landmark.template + ": the rite stays inside the template " + at);
                        }
                }
                for (var entry : stations) {
                    var s = entry.getAsJsonObject();
                    assertTrue(Station.byId(s.get("kind").getAsString()) != null || com.ascensionlib.research.ResearchBench.STATION_KIND.equals(s.get("kind").getAsString()), "a known station kind: " + s);
                    var p = s.getAsJsonArray("pos");
                    boolean barrier = false;
                    for (int i = 0; i < blocks.size() && !barrier; i++) {
                        var pos = blocks.getCompound(i).getList("pos", Tag.TAG_INT);
                        if (pos.getInt(0) == p.get(0).getAsInt() && pos.getInt(1) == p.get(1).getAsInt() && pos.getInt(2) == p.get(2).getAsInt())
                            barrier = palette.getCompound(blocks.getCompound(i).getInt("state")).getString("Name").equals("minecraft:barrier");
                    }
                    assertTrue(barrier, landmark.template + ": a station stands on a barrier block " + s);
                }
            }
        }
    }

    @Test
    void stationYawFollowsFacing() {
        assertEquals(0f, LandmarkCommands.yawOf("south"));
        assertEquals(90f, LandmarkCommands.yawOf("west"));
        assertEquals(180f, LandmarkCommands.yawOf("north"));
        assertEquals(270f, LandmarkCommands.yawOf("east"));
    }
}
