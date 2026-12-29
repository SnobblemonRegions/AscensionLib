package com.ascensionlib.laboratory;

import com.ascensionlib.npc.TrainerLooks;

import com.ascensionlib.expedition.Expeditions;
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
    void everyoneHasTheirSkins() throws Exception {
        var kinds = new java.util.HashSet<String>();
        for (var rank : Garrison.Rank.values()) kinds.add(TrainerLooks.labKind(rank));
        for (var expedition : Expeditions.all()) for (var person : Expeditions.venueOf(expedition.id() + "|x").orElseThrow().people()) kinds.add(person.skin());
        assertEquals(TrainerLooks.SKINS.keySet(), kinds, "no skin is missing, and none is left over");
        for (var kind : kinds) {
            for (int pick = 0; pick < TrainerLooks.SKINS.get(kind); pick++) {
                String file = TrainerLooks.file(kind, pick);
                var skin = ImageIO.read(TrainerLooks.class.getResource(file));
                assertEquals(64, skin.getWidth(), file);
                assertEquals(64, skin.getHeight(), file);
                assertEquals(255, skin.getRGB(9, 12) >>> 24, file + " has no face");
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
        var classes = new java.util.HashSet<String>();
        for (var rank : Garrison.Rank.values()) classes.add("lab_" + rank.id());
        for (var expedition : Expeditions.all()) for (var person : Expeditions.venueOf(expedition.id() + "|x").orElseThrow().people()) classes.add(person.npcClass());
        for (String who : classes) {
            String file = "/data/ascensionlib/npcs/" + who + ".json";
            try (var in = new InputStreamReader(TrainerLooks.class.getResourceAsStream(file), StandardCharsets.UTF_8)) {
                assertEquals(TrainerLooks.PERSON.toString(), JsonParser.parseReader(in).getAsJsonObject().get("resourceIdentifier").getAsString(), file);
            }
        }
    }
}
