package com.ascensionlib.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The cord has to end in the statue's hands, and the tags have to hang clear of them. */
class WishCordTest {
    @Test void theCordEndsInsideBothHandsOfBothPresentingPoses() throws IOException {
        for (String pose : new String[] {"jirachi_statue_present", "jirachi_statue_cheer"}) {
            var model = JsonParser.parseString(Files.readString(Path.of("../resourcepack/assets/ascensionlib/models/item/" + pose + ".json"))).getAsJsonObject();
            for (int side : new int[] {-1, 1}) {
                double[] end = {8 + side * WishCord.HAND_OUT, WishCord.HAND_UP, 8 + WishCord.HAND_FORWARD};
                boolean held = false;
                for (var element : model.getAsJsonArray("elements")) {
                    var from = element.getAsJsonObject().getAsJsonArray("from");
                    var to = element.getAsJsonObject().getAsJsonArray("to");
                    boolean inside = true;
                    for (int axis = 0; axis < 3; axis++) inside &= end[axis] > from.get(axis).getAsDouble() && end[axis] < to.get(axis).getAsDouble();
                    held |= inside;
                }
                assertTrue(held, pose + ": nothing holds the cord's " + (side < 0 ? "left" : "right") + " end");
            }
        }
    }

    @Test void theTagsHangBetweenTheHandsWithoutTouching() {
        double wide = WishCord.TAG_SCALE * 10 / 16;
        for (int i = 1; i < WishCord.TAGS.length; i++) assertTrue(WishCord.TAGS[i] - WishCord.TAGS[i - 1] > wide, "tags overlap");
        assertTrue(WishCord.TAGS[2] + wide / 2 < WishCord.half() - 0.2, "the outer tags run into the hands");
    }

    @Test void theCordSagsBetweenTheHands() {
        assertEquals(WishCord.height(-WishCord.half()), WishCord.height(WishCord.half()), 1e-9);
        assertEquals(WishCord.height(WishCord.half()) - WishCord.SAG, WishCord.height(0), 1e-9);
    }

    @Test void turningFollowsTheWayTheStatueFaces() {
        assertEquals(1.5, WishCord.turned(0, 1.5, 0)[1], 1e-9);          // yaw 0: forward is south, +z
        assertEquals(-1.5, WishCord.turned(0, 1.5, 90)[0], 1e-9);        // yaw 90: forward is west, -x
    }
}
