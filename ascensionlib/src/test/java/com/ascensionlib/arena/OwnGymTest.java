package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OwnGymTest {
    @Test void comesBackAsItWasSaved() {
        var gym = OwnGym.fresh().style("volcano").layout(5).paint(2, 4).put(7, "duck").put(0, "").badge("moon");
        assertEquals(gym, OwnGym.load(gym.save()));
        for (int seed = 0; seed < 200; seed++) {
            var any = OwnGym.surprise(new Random(seed));
            assertEquals(any, OwnGym.load(any.save()));
        }
    }

    @Test void whatIsNotInThePackIsNeverKept() {
        var gym = OwnGym.fresh();
        assertSame(gym, gym.style("moonbase"));
        assertSame(gym, gym.layout(-1));
        assertSame(gym, gym.layout(OwnGym.LAYOUTS.size()));
        assertSame(gym, gym.paint(4, 1));
        assertSame(gym, gym.paint(0, OwnGym.PAINTS + 1));
        assertSame(gym, gym.paint(0, -1));
        assertSame(gym, gym.put(gym.spots(), "duck"));
        assertSame(gym, gym.put(-1, "duck"));
        assertSame(gym, gym.put(0, "../../secret"));
        assertSame(gym, gym.badge(""));
        for (String bad : List.of("", "{", "[]", "{}", "{\"style\":\"classic\"}", gym.save().replace("statue", "bomb"), gym.save().replace("classic", "x"), gym.save().replace("\"layout\":0", "\"layout\":9"))) assertNull(OwnGym.load(bad), bad);
        assertNull(OwnGym.load(null));
    }

    @Test void aNewStyleLeavesThePlayersOwnPieces() {
        var gym = OwnGym.fresh().put(1, "duck").put(2, "").paint(0, 3).style("blossom");
        assertEquals(List.of("tree", "duck", "", "tree", "tree", "tree", "tree", "tree"), gym.decor());
        assertEquals(List.of(0, 0, 0, 0), gym.paint());
    }

    @Test void aSmallerLayoutForgetsNothing() {
        var gym = OwnGym.fresh().layout(5).put(7, "cake");
        var small = gym.layout(2);
        assertEquals(2, small.picture(-1).getAsJsonArray("decor").size());
        assertEquals(gym, small.layout(5));
    }

    @Test void everyDecorationHasACardAndATitle() {
        assertEquals(31, OwnGym.ALL.size());
        assertEquals(31, new HashSet<>(OwnGym.ALL).size());
        assertEquals(new HashSet<>(OwnGym.ALL), GymEditor.TITLES.keySet());
        for (String page : OwnGym.PAGES) assertTrue(OwnGym.CATALOGUE.get(page).size() <= 8, page);       // nine cards with the empty one
        for (String layout : OwnGym.LAYOUTS) assertTrue(layout.length() <= OwnGym.SPOTS && layout.chars().distinct().count() == layout.length());
    }
}
