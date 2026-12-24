package com.ascensionlib.expedition;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Garrison;
import com.cobbleascend.domain.v1.MeridianGate;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The Meridian Gate as it ships (tools/expeditions/meridian_gate.py writes it): everything a player needs to finish it is in the templates, once. */
class ExpeditionDataTest {
    private static final String GATE = "meridian_gate";

    private JsonObject json(String path) {
        var stream = getClass().getResourceAsStream("/data/ascensionlib/" + path);
        assertNotNull(stream, "Missing " + path + "; run tools/expeditions/meridian_gate.py");
        return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private CompoundTag tile(int x, int z) {
        try (var stream = getClass().getResourceAsStream("/data/ascensionlib/structure/" + GATE + "/t" + x + "_" + z + ".nbt")) {
            assertNotNull(stream, "Missing tile " + x + "," + z);
            return NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap());
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
    }

    /** The markers in all 42 tiles, and how many of each trainer marker. */
    private void read(Map<String, Integer> markers, Map<Integer, Integer> trainers, Set<String> joints) {
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 6; z++) {
                var tile = tile(x, z);
                var palette = tile.getList("palette", Tag.TAG_COMPOUND);
                for (Tag raw : tile.getList("blocks", Tag.TAG_COMPOUND)) {
                    var block = (CompoundTag) raw;
                    var state = palette.getCompound(block.getInt("state"));
                    if (state.getString("Name").equals("minecraft:light")) trainers.merge(Integer.parseInt(state.getCompound("Properties").getString("level")), 1, Integer::sum);
                    var data = block.getCompound("nbt");
                    if (data.contains("LootTable")) markers.merge(data.getString("LootTable"), 1, Integer::sum);
                    if (data.getString("id").equals("minecraft:jigsaw") && !data.getString("pool").equals("minecraft:empty")) joints.add(data.getString("pool"));
                }
            }
        }
    }

    @Test
    void everythingTheStepsAskForStandsInTheTemplates() {
        var markers = new HashMap<String, Integer>();
        var trainers = new HashMap<Integer, Integer>();
        read(markers, trainers, new HashSet<>());
        var done = new HashSet<String>();
        var secrets = new HashSet<String>();
        for (var entry : markers.entrySet()) {
            var id = ResourceLocation.parse(entry.getKey());
            var thing = Expeditions.thing(id);
            assertTrue(thing.isPresent(), "nothing answers to " + id);
            assertEquals(0, json("loot_table/" + id.getPath() + ".json").getAsJsonArray("pools").size(), "a marker must stay empty, so unpacking one yields nothing");
            thing.get().secret().ifPresent(secrets::add);
            thing.get().mark().ifPresent(mark -> {
                assertTrue(MeridianGate.EXPEDITION.step(mark[0]).marks().contains(mark[1]), id.toString());
                assertEquals(1, entry.getValue(), id + " must stand there once");
                done.add(mark[0] + "/" + mark[1]);
            });
        }
        done.add(MeridianGate.LEAD + "/" + MeridianGate.DONE);          // a battle, below
        for (var step : MeridianGate.EXPEDITION.steps()) for (var mark : step.marks()) assertTrue(done.contains(step.id() + "/" + mark), "nothing gives " + step.id() + "/" + mark);
        assertEquals(MeridianGate.EXPEDITION.secrets(), secrets);
        for (int level : List.of(2, 3, 4)) assertEquals(1, trainers.get(level), "each named trainer stands there once: " + MeridianGate.postFor(level));
        for (int level : trainers.keySet()) assertTrue(Garrison.markerFor(level).isPresent());
    }

    @Test
    void theTilesHangTogether() {
        var joints = new HashSet<String>();
        read(new HashMap<>(), new HashMap<>(), joints);
        assertEquals(41, joints.size(), "every tile but the first is reached from another");
        for (var pool : joints) json("worldgen/template_pool/" + ResourceLocation.parse(pool).getPath() + ".json");
        var structure = json("worldgen/structure/" + GATE + ".json");
        assertEquals("ascensionlib:" + GATE + "/t3_3", structure.get("start_pool").getAsString());
        assertEquals("top_layer_modification", structure.get("step").getAsString());
        assertEquals("ignore_waterlogging", structure.get("liquid_settings").getAsString());
        assertEquals("ascensionlib:" + GATE, json("worldgen/structure_set/nether_expeditions.json").getAsJsonArray("structures").get(0).getAsJsonObject().get("structure").getAsString());
        assertTrue(json("tags/worldgen/biome/has_structure/" + GATE + ".json").getAsJsonArray("values").size() > 0);
    }

    @Test
    void everyRankHasItsTrainer() {
        for (var rank : Garrison.Rank.values()) {
            var npc = json("npcs/gate_" + rank.id() + ".json");
            assertTrue(npc.get("invulnerable").getAsBoolean());
            assertTrue(npc.getAsJsonArray("names").size() > 0);
        }
        assertEquals("Director Voss", json("npcs/gate_head.json").getAsJsonArray("names").get(0).getAsString());
    }

    /** Every place has its own loot, and none of the laboratories': no currency, and an emptied chest is remembered rather than filled again. */
    @Test
    void everyExpeditionHasItsOwnLoot() {
        var owner = new HashMap<String, String>();
        for (var expedition : Expeditions.all()) {
            for (var chest : Expeditions.Chest.values()) {
                var table = json("loot_table/" + chest.tables(expedition).getFirst() + ".json");
                assertFalse(table.getAsJsonArray("pools").isEmpty());
                assertFalse(table.toString().contains("cobblemon-cards"), "an unknown item would void the whole table on a server without that mod");
                assertFalse(table.toString().contains("ascensionlib:"), "no wallet currency");
                for (var pool : table.getAsJsonArray("pools"))
                    for (var entry : pool.getAsJsonObject().getAsJsonArray("entries")) {
                        var item = entry.getAsJsonObject();
                        var name = item.get("name").getAsString().equals("cobblemon:technical_machine") ? item.toString() : item.get("name").getAsString();
                        assertEquals(expedition.id(), owner.computeIfAbsent(name, n -> expedition.id()), name + " is in two places");
                    }
                if (chest != Expeditions.Chest.CRATE) assertEquals("cobblemon-cards", json("loot_table/" + chest.tables(expedition).get(1) + ".json").getAsJsonArray("fabric:load_conditions")
                        .get(0).getAsJsonObject().getAsJsonArray("values").get(0).getAsString());
            }
        }
    }

    /** A place's Charters are of its card packs' types; one that is missing here would never hold a Charter. */
    @Test
    void everyExpeditionHasItsCharterTypes() {
        for (var expedition : Expeditions.all()) {
            var types = com.cobbleascend.domain.v1.CharterDrops.PLACE_TYPES.get(expedition.id());
            assertNotNull(types, expedition.id());
            var packs = json("loot_table/" + Expeditions.Chest.VAULT.tables(expedition).get(1) + ".json").toString();
            for (var type : types) assertTrue(packs.contains("booster_pack_" + type), type);
        }
    }

    @Test
    void recordsSurviveASave() {
        var player = new java.util.UUID(3, 4);
        var records = new ExpeditionRecords();
        var visit = records.visit("meridian_gate|x/1,2", player);
        visit.welcomed = true;
        visit.beaten.add("west");
        visit.opened.add(-77L);
        visit.progress = MeridianGate.EXPEDITION.secret(MeridianGate.EXPEDITION.mark(visit.progress, "generators", "west").progress(), "ring");
        visit.dials.set(2, MeridianGate.Symbol.DUSK);
        records.rememberPost("meridian_gate|x/1,2", "lead", new net.minecraft.core.BlockPos(1, -2, 3));
        var again = ExpeditionRecords.load(records.save(new CompoundTag(), null), null);
        var back = again.visit("meridian_gate|x/1,2", player);
        assertTrue(back.welcomed);
        assertEquals(visit.progress, back.progress);
        assertEquals(visit.beaten, back.beaten);
        assertEquals(visit.opened, back.opened);
        assertEquals(visit.dials, back.dials);
        assertEquals(new net.minecraft.core.BlockPos(1, -2, 3), again.post("meridian_gate|x/1,2", "lead").orElseThrow());
    }
}
