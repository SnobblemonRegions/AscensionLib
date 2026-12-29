package com.ascensionlib.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What each type's wild isles are made of, one palette for each region of a map (tools/atlas_palettes.py writes the file). */
final class IslePalettes {
    record Tree(BlockState log, BlockState leaf, String form) {}

    record Palette(List<BlockState> top, BlockState soil, List<BlockState> rocks, BlockState path, List<BlockState> spires, List<BlockState> walls,
                   BlockState pillar, BlockState post, BlockState light, BlockState glow, BlockState accent, BlockState planks, BlockState liquid,
                   BlockState bed, List<BlockState> cloth, List<BlockState> plants, List<Tree> trees) {}

    private static JsonObject file;
    private static final Map<String, List<Palette>> READ = new HashMap<>();

    private IslePalettes() {}

    private static synchronized JsonObject file() {
        if (file != null) return file;
        try (var stream = IslePalettes.class.getResourceAsStream("/data/ascensionlib/atlas/palettes.json")) {
            if (stream == null) throw new IllegalStateException("Missing from the jar: palettes.json");
            return file = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read palettes.json", failure);
        }
    }

    /** A type's three palettes. */
    static synchronized List<Palette> of(String type) {
        return READ.computeIfAbsent(type, t -> {
            var entry = file().getAsJsonObject(t);
            var out = new ArrayList<Palette>();
            for (var region : entry.getAsJsonArray("regions")) {
                var all = entry.getAsJsonObject("base").deepCopy();
                region.getAsJsonObject().entrySet().forEach(e -> all.add(e.getKey(), e.getValue()));
                out.add(read(all));
            }
            return List.copyOf(out);
        });
    }

    /** The palette of one region of a map: the type's three, in an order of the map's own. */
    static Palette of(AtlasMap map, int region) { return of(map.type()).get((region + AtlasMaps.of(map.type()).indexOf(map) + 1) % 3); }

    /** The words a type's wild isles are named with. */
    static List<String> words(String type) {
        var out = new ArrayList<String>();
        for (var word : file().getAsJsonObject(type).getAsJsonArray("words")) out.add(word.getAsString());
        return out;
    }

    private static Palette read(JsonObject o) {
        var trees = new ArrayList<Tree>();
        for (var tree : o.getAsJsonArray("trees")) {
            var parts = tree.getAsJsonArray();
            trees.add(new Tree(state(parts.get(0)), state(parts.get(1)), parts.get(2).getAsString()));
        }
        return new Palette(states(o, "top"), one(o, "soil"), states(o, "rocks"), one(o, "path"), states(o, "spires"), states(o, "walls"), one(o, "pillar"),
                one(o, "post"), one(o, "light"), one(o, "glow"), one(o, "accent"), one(o, "planks"), one(o, "liquid"), one(o, "bed"), states(o, "cloth"),
                states(o, "plants"), List.copyOf(trees));
    }

    private static BlockState one(JsonObject o, String key) { return state(o.get(key)); }

    private static List<BlockState> states(JsonObject o, String key) {
        var out = new ArrayList<BlockState>();
        for (var element : (JsonArray) o.get(key)) out.add(state(element));
        return Collections.unmodifiableList(out);                    // List.copyOf would refuse to be asked about an empty place
    }

    private static BlockState state(JsonElement name) {
        try {
            var state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), "minecraft:" + name.getAsString(), false).blockState();
            return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
        } catch (CommandSyntaxException unknown) {
            throw new IllegalStateException("No such block: " + name, unknown);
        }
    }
}
