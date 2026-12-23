package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.wallet.ItemModelOverrides;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class TornShadowTest {
    @Test void theWingsBeatTogetherAndStayAtTheirShoulders() {
        float lowest = 90, highest = -90;
        for (int age = 0; age <= TornShadow.LASTS; age += TornShadow.STEP) {
            var body = TornShadow.turn(0, age);
            for (int side : new int[] {-1, 1}) {
                var wing = TornShadow.turn(side, age);
                var shift = TornShadow.shift(side, age);
                var shoulder = new Vector3f(side * TornShadow.SHOULDER, 0, 0);
                assertEquals(0, wing.transform(new Vector3f(shoulder)).add(shift).distance(body.transform(new Vector3f(shoulder))), 1e-3);
                var tip = wing.transform(new Vector3f(side * TornShadow.SIZE / 2, 0, 0)).add(shift);
                body.invert(new Quaternionf()).transform(tip);
                assertEquals(Math.signum(TornShadow.raised(age)), Math.signum(tip.y), "both wings go the same way");
            }
            lowest = Math.min(lowest, TornShadow.raised(age));
            highest = Math.max(highest, TornShadow.raised(age));
        }
        assertTrue(lowest < -10 && highest > 20);
        assertEquals(1, TornShadow.turn(0, 0).transform(new Vector3f(0, 0, 1)).x, 1e-3, "it flies east with its wings swept back");
        assertTrue(TornShadow.turn(0, 0).transform(new Vector3f(0, -1, 0)).z > 0, "its underside leans to the south");
    }

    @Test void itsPicturesAreInThePack() throws Exception {
        var pack = Path.of("..", "resourcepack", "assets");
        if (!Files.isDirectory(pack)) return;                                       // the pack folder is not part of every checkout
        var base = Files.readString(pack.resolve("minecraft/models/item/" + ItemModelOverrides.ATLAS_PART_BASE + ".json"));
        for (var name : ItemModelOverrides.SKY_SHAPE) {
            assertTrue(base.contains("ascensionlib:item/" + name + "\""), name);
            var model = JsonParser.parseString(Files.readString(pack.resolve("ascensionlib/models/item/" + name + ".json"))).getAsJsonObject();
            var texture = model.getAsJsonObject("textures").get("0").getAsString().replace("ascensionlib:", "ascensionlib/textures/");
            assertTrue(Files.exists(pack.resolve(texture + ".png")), texture);
        }
    }
}
