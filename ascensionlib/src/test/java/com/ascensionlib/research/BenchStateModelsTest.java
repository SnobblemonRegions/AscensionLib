package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.wallet.ItemModelOverrides;
import com.google.gson.JsonParser;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The placed Bench's state models (BenchDisplays.Lamp) and the pack's files for them agree: numbers, child models, animated textures. */
class BenchStateModelsTest {
    private static final Path PACK = Path.of("..", "resourcepack", "assets", "ascensionlib");

    @Test
    void eachLampShowsItsOwnModelNumberInOrder() {
        assertEquals(ItemModelOverrides.BENCH_STATES.size(), BenchDisplays.Lamp.values().length);
        for (var lamp : BenchDisplays.Lamp.values())
            assertEquals(ItemModelOverrides.BENCH_STATE_FIRST_MODEL + lamp.ordinal(), lamp.model(), lamp.name());
        assertEquals("studying", ItemModelOverrides.BENCH_STATES.get(BenchDisplays.Lamp.STUDYING.ordinal()));
    }

    @Test
    void eachStateModelIsAChildOfTheBenchWithItsAnimatedTextures() throws IOException {
        if (!Files.isDirectory(PACK)) return;                                                   // the pack folder is not part of every checkout
        for (var state : ItemModelOverrides.BENCH_STATES) {
            var model = JsonParser.parseString(Files.readString(PACK.resolve("models/item/research_bench_" + state + ".json"))).getAsJsonObject();
            assertEquals("ascensionlib:item/research_bench", model.get("parent").getAsString(), state);
            assertEquals(2, model.getAsJsonObject("textures").size(), state + " swaps the screen and the palette");
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                var name = texture.getValue().getAsString().substring("ascensionlib:".length());
                var png = PACK.resolve("textures/" + name + ".png");
                int[] size = pngSize(png);
                assertEquals(16, size[0], name);
                assertEquals(0, size[1] % 16, name + ": whole 16x16 frames");
                // more than one frame needs its .mcmeta, or the game shows the stacked strip squashed into one square
                assertEquals(size[1] > 16, Files.exists(Path.of(png + ".mcmeta")), name + ": frames and .mcmeta go together");
            }
        }
    }

    private static int[] pngSize(Path png) throws IOException {
        assertTrue(Files.exists(png), png.toString());
        try (var in = new DataInputStream(Files.newInputStream(png))) {
            in.skipNBytes(16);                                                                    // signature, IHDR length and type
            return new int[] {in.readInt(), in.readInt()};
        }
    }
}
