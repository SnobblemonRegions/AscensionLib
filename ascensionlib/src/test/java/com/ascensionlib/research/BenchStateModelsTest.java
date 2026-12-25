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
            assertEquals(2, model.getAsJsonObject("textures").size(), state + " swaps the screen and the glow");
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                var name = texture.getValue().getAsString().substring("ascensionlib:".length());
                var png = PACK.resolve("textures/" + name + ".png");
                int[] size = pngSize(png);
                var mcmeta = Path.of(png + ".mcmeta");
                if (Files.exists(mcmeta)) {
                    // a strip of frames: the baked ones are not square, so the .mcmeta says how big each frame is, and the strip is a whole number of them
                    var animation = JsonParser.parseString(Files.readString(mcmeta)).getAsJsonObject().getAsJsonObject("animation");
                    int frameW = animation.has("width") ? animation.get("width").getAsInt() : size[0];
                    int frameH = animation.has("height") ? animation.get("height").getAsInt() : size[0];
                    assertEquals(size[0], frameW, name + ": the frames fill the strip's width");
                    assertEquals(0, size[1] % frameH, name + ": whole frames");
                    assertTrue(size[1] > frameH, name + ": a .mcmeta is for more than one frame");
                } else {
                    // no .mcmeta: the game draws the whole picture as one frame, so it must be one frame (a stacked strip would be squashed into it)
                    assertTrue(size[0] % 16 == 0 && size[1] % 16 == 0, name + ": a still is a multiple of 16");
                }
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
