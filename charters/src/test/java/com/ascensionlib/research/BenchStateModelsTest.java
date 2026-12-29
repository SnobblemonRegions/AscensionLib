package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.PackArt;
import com.ascensionlib.wallet.ItemModelOverrides;
import java.io.DataInputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** The placed Bench's state models (BenchDisplays.Lamp) and the pack's files for them agree: numbers, child models, animated textures. */
class BenchStateModelsTest {
    @Test
    void eachLampShowsItsOwnModelNumberInOrder() {
        assertEquals(ItemModelOverrides.BENCH_STATES.size(), BenchDisplays.Lamp.values().length);
        for (var lamp : BenchDisplays.Lamp.values())
            assertEquals(ItemModelOverrides.BENCH_STATE_FIRST_MODEL + lamp.ordinal(), lamp.model(), lamp.name());
        assertEquals("studying", ItemModelOverrides.BENCH_STATES.get(BenchDisplays.Lamp.STUDYING.ordinal()));
    }

    @Test
    void eachStateModelIsAChildOfTheBenchWithItsAnimatedTextures() throws IOException {
        for (var state : ItemModelOverrides.BENCH_STATES) {
            var model = PackArt.json("models/item/research_bench_" + state + ".json");
            assertEquals("ascensionlib:item/research_bench", model.get("parent").getAsString(), state);
            assertEquals(2, model.getAsJsonObject("textures").size(), state + " swaps the screen and the glow");
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                var name = texture.getValue().getAsString().substring("ascensionlib:".length());
                var png = "textures/" + name + ".png";
                int[] size = pngSize(png);
                var mcmeta = png + ".mcmeta";
                if (PackArt.has(mcmeta)) {
                    // a strip of frames: the baked ones are not square, so the .mcmeta says how big each frame is, and the strip is a whole number of them
                    var animation = PackArt.json(mcmeta).getAsJsonObject("animation");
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

    private static int[] pngSize(String png) throws IOException {
        try (var in = new DataInputStream(PackArt.open(png))) {
            in.skipNBytes(16);                                                                    // signature, IHDR length and type
            return new int[] {in.readInt(), in.readInt()};
        }
    }
}
