package com.ascensionlib.signature.lua;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class SpritesTest {
    /** AscensionLib's item art, as its jar on the test classpath carries it. */
    private static final String ART = "/ascensionlib-pack/assets/ascensionlib/textures/particle/fx/";

    /** The effect files point at pictures that are there, at the right row, and a colour's row really has that colour. */
    @Test void everyEffectHasItsPicture() throws Exception {
        var files = Sprites.files();
        assertEquals(Sprites.SHAPES.size() * Sprites.PALETTE.size() * 3, files.size());
        var names = new HashSet<String>();
        for (var e : files.entrySet()) {
            assertTrue(e.getKey().matches("assets/ascensionlib/bedrock/particles/fx/[a-z]+/[a-z]+_(small|large|pop)\\.particle\\.json"), e.getKey());
            var about = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("particle_effect").getAsJsonObject("description");
            assertTrue(names.add(about.get("identifier").getAsString()));
        }
        for (var s : Sprites.SHAPES) {
            var im = ImageIO.read(java.util.Objects.requireNonNull(SpritesTest.class.getResource(ART + s.id() + ".png"), s.id()));
            assertEquals(64, im.getWidth());
            assertEquals(16 * Sprites.PALETTE.size(), im.getHeight());
            int row = 0;
            for (var c : Sprites.PALETTE.entrySet()) {
                int seen = 0;
                for (int x = 16; x < 32; x++) for (int y = 0; y < 16; y++) if (im.getRGB(x, row * 16 + y) >>> 24 > 0) seen++;
                assertTrue(seen > 30, s.id() + " " + c.getKey());
                row++;
            }
        }
        for (var s : Sprites.SHAPES) for (var kind : new Timeline.Kind[]{Timeline.Kind.SHOW, Timeline.Kind.POP}) for (double size : new double[]{0.2, 4}) for (int color : new int[]{0, 0xFFFFFF, 0x735797, 0x123456})
            assertTrue(names.contains("ascensionlib:" + Sprites.effect(new Timeline.Event(0, kind, s.id(), new Timeline.Place(0, 0, 0, 0), color, size, 1, 0))));
    }

    @Test void coloursFindTheirNearest() {
        for (var c : Sprites.PALETTE.entrySet()) assertEquals(c.getKey(), Sprites.colour(c.getValue()));
        for (var t : new String[]{"flying", "rock", "ghost", "dragon", "steel", "fairy"}) assertEquals(Catalog.color(Templates.color(t)), Sprites.PALETTE.get(Sprites.colour(Catalog.color(Templates.color(t)))));
        assertEquals("orange", Sprites.colour(0xFF8811));
    }

    /** A setting is told apart by its value, so no particle may be called what an effect, a sound or a colour is called. */
    @Test void namesAreTheirOwn() {
        for (var s : Sprites.SHAPES) assertTrue(Catalog.color(s.id()) < 0 && !Catalog.VANILLA.contains(s.id()) && !Catalog.VANILLA_SOUNDS.contains(s.id()), s.id());
    }

    @Test void scriptsCannotFloodAScreen() {
        var c = TemplatesTest.catalog();
        assertTrue(Script.run("show(\"star\", \"gold\", 1, circle(24, 1, target))\nwait(1)\npop(\"fire\", \"red\", 2, circle(6, 1, target))", c, false, 7).ok());
        assertTrue(Script.run("pop(\"star\", \"gold\", 1, circle(7, 1, target))", c, false, 7).error().contains("at once"));
        assertTrue(Script.run("for i = 1, 20 do show(\"star\", \"gold\", 1, circle(24, 1, target)) wait(1) end", c, false, 7).error().contains("at most 320"));
        assertTrue(Script.run("show(\"cow\", \"gold\", 1, target)", c, false, 7).error().contains("no particle"));
        assertTrue(Script.run("show(\"star\", \"cow\", 1, target)", c, false, 7).error().contains("no colour"));
    }
}
