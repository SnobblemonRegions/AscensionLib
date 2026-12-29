package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.PackArt;
import com.ascensionlib.wallet.ItemModelOverrides;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AtlasModelsTest {
    @Test void everyPartHasItsOwnNumberAndItsModelInThePack() {
        var parts = Stream.concat(AtlasModels.DEVICE.stream(), AtlasModels.GATE.stream()).toList();
        var names = Stream.concat(parts.stream().map(AtlasModels.Part::name), AtlasModels.SIDED.stream().map(n -> n + "_side")).toList();
        assertEquals(ItemModelOverrides.ATLAS_PARTS, names, "a part without a number, or a number without a part");
        for (float yaw : new float[] {0f, 90f})
            assertEquals(parts.size(), parts.stream().mapToInt(p -> p.model(yaw)).distinct().count());
        for (var name : names) assertTrue(PackArt.has("models/item/" + name + ".json"), name + " has no model; run tools/build_resourcepack.py");
    }

    /** A face naming a texture the model does not list is drawn as the magenta "missing" squares, with nothing in any log. */
    @Test void everyFaceNamesATextureThatIsThere() throws Exception {
        var names = new java.util.ArrayList<>(ItemModelOverrides.ATLAS_PARTS);
        names.add("charting_atlas");
        for (var name : names) {
            var model = PackArt.json("models/item/" + name + ".json");
            var textures = model.getAsJsonObject("textures");
            for (var entry : textures.entrySet()) {
                var file = entry.getValue().getAsString().replace("ascensionlib:", "textures/") + ".png";
                assertTrue(PackArt.has(file), name + ": " + file);
            }
            if (model.has("parent")) continue;                                 // a side picture over another part's cubes
            for (var element : model.getAsJsonArray("elements"))
                for (var face : element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                    var key = face.getValue().getAsJsonObject().get("texture").getAsString();
                    assertTrue(textures.has(key.substring(1)), name + " has no texture " + key);
                }
        }
    }

    @Test void aBallFacingEastOrWestTakesItsOtherPicture() {
        for (var part : Stream.concat(AtlasModels.DEVICE.stream(), AtlasModels.GATE.stream()).toList()) {
            for (float yaw : new float[] {180f, 360f, -180f}) assertEquals(part.model(0f), part.model(yaw), part.name());
            for (float yaw : new float[] {270f, -90f}) assertEquals(part.model(90f), part.model(yaw), part.name());
            assertEquals(AtlasModels.SIDED.contains(part.name()), part.model(0f) != part.model(90f), part.name());
        }
    }

    @Test void theDarkTypesStillGlow() {
        assertEquals(0xFFFFFF, AtlasModels.dye(0xFFFFFF));
        assertEquals(0x383838, AtlasModels.dye(0x000000));
    }
}
