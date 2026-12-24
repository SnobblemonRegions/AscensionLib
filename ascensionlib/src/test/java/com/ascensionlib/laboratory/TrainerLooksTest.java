package com.ascensionlib.laboratory;

import com.cobbleascend.domain.v1.Garrison;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** A trainer whose look Cobblemon does not know is drawn as a green doll, so every kind must name a known one and have its skins. */
class TrainerLooksTest {
    @Test
    void everyRankHasItsSkins() throws Exception {
        for (boolean gate : new boolean[] {true, false}) {
            for (var rank : Garrison.Rank.values()) {
                String kind = TrainerLooks.kind(gate, rank);
                for (int pick = 0; pick < TrainerLooks.SKINS.get(kind); pick++) {
                    String file = TrainerLooks.file(kind, pick);
                    var skin = ImageIO.read(TrainerLooks.class.getResource(file));
                    assertEquals(64, skin.getWidth(), file);
                    assertEquals(64, skin.getHeight(), file);
                    assertEquals(255, skin.getRGB(9, 12) >>> 24, file + " has no face");
                }
            }
        }
    }

    @Test
    void anyNumberPicksASkinThatExists() {
        for (int pick : new int[] {0, 1, 7, -1, Integer.MIN_VALUE, Integer.MAX_VALUE})
            for (var kind : TrainerLooks.SKINS.keySet()) assertNotNull(TrainerLooks.class.getResource(TrainerLooks.file(kind, pick)), kind + " " + pick);
    }

    @Test
    void everyTrainerClassNamesALookTheGameKnows() throws Exception {
        for (String who : new String[] {"gate_", "lab_"}) {
            for (var rank : Garrison.Rank.values()) {
                String file = "/data/ascensionlib/npcs/" + who + rank.id() + ".json";
                try (var in = new InputStreamReader(TrainerLooks.class.getResourceAsStream(file), StandardCharsets.UTF_8)) {
                    assertEquals(TrainerLooks.PERSON.toString(), JsonParser.parseReader(in).getAsJsonObject().get("resourceIdentifier").getAsString(), file);
                }
            }
        }
    }
}
