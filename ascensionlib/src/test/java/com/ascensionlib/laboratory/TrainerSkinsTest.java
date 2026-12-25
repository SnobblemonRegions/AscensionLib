package com.ascensionlib.laboratory;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.Garrison;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The skins are drawn by tools/trainer_skins.py; this keeps them in step with the Java that hands them out. */
class TrainerSkinsTest {
    @Test void everySkinIsAWholeSmallPlayerSkin() throws Exception {
        assertEquals(10, TrainerSkins.all().size());
        for (var name : TrainerSkins.all()) {
            byte[] bytes = TrainerSkins.read(name);
            assertTrue(bytes.length > 0, "Missing " + name + "; run tools/trainer_skins.py");
            // it travels to every client near the trainer, and the client reads it through a 64 KB buffer
            assertTrue(bytes.length < 8 * 1024, name + " is " + bytes.length + " bytes");
            var picture = ImageIO.read(new ByteArrayInputStream(bytes));
            assertEquals(64, picture.getWidth(), name);
            assertEquals(64, picture.getHeight(), name);
            int[][] fronts = {{8, 8, 8, 8}, {20, 20, 8, 12}, {44, 20, 4, 12}, {36, 52, 4, 12}, {4, 20, 4, 12}, {20, 52, 4, 12}};
            for (int[] f : fronts)
                for (int x = f[0]; x < f[0] + f[2]; x++)
                    for (int y = f[1]; y < f[1] + f[3]; y++) assertEquals(255, picture.getRGB(x, y) >>> 24, name + " has a hole at " + x + "," + y);
            for (int y : new int[] {1, 3, 5}) assertEquals(255, picture.getRGB(1, y) >>> 24, name + " has no eyelids or mouth, which Cobblemon's model takes from the corner");
        }
    }

    @Test void everyRankHasItsSkinAndAGuardStaysTheSamePerson() {
        var seen = new HashSet<String>();
        for (int i = 0; i < 200; i++) {
            var id = new UUID(i * 7919L, i * 104729L);
            for (boolean gate : new boolean[] {true, false}) {
                for (var rank : Garrison.Rank.values()) {
                    var name = TrainerSkins.nameFor(gate, rank, id);
                    assertEquals(name, TrainerSkins.nameFor(gate, rank, id));
                    seen.add(name);
                }
            }
        }
        assertEquals(new HashSet<>(TrainerSkins.all()), seen);
    }

    @Test void everyTrainerClassIsDrawnWithThePlayerModelAndCannotBeHurt() {
        for (var place : new String[] {"gate_", "lab_"}) {
            for (var rank : Garrison.Rank.values()) {
                var path = "/data/ascensionlib/npcs/" + place + rank.id() + ".json";
                var json = JsonParser.parseReader(new InputStreamReader(getClass().getResourceAsStream(path), StandardCharsets.UTF_8)).getAsJsonObject();
                assertEquals("cobblemon:standard", json.get("resourceIdentifier").getAsString(), path);
                // Cobblemon passes over a key it does not know, so a misspelt one would leave them open to a sword
                assertTrue(json.get("isInvulnerable").getAsBoolean(), path);
                assertTrue(json.get("isMovable").getAsBoolean(), path);
            }
        }
    }
}
