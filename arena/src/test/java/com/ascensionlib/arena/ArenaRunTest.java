package com.ascensionlib.arena;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.signature.lua.Catalog;
import com.ascensionlib.signature.lua.Script;
import com.cobbleascend.domain.v1.SignatureMoves;
import com.cobbleascend.domain.v1.SignatureNames;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ArenaRunTest {
    @BeforeAll static void game() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ArenaRun drafted(long seed) {
        var random = new Random(seed);
        var run = ArenaRun.start(3);
        run.bring("id", "garchomp", "Chompy", "s:garchomp:0");
        assertTrue(run.cards.isEmpty(), "no card before the Ace and its move are settled");
        run.draft(random);
        while (run.stage == ArenaRun.Stage.DRAFT) {
            for (int i = 0; i < run.keeps(); i++) run.mark(run.cards.get(i));
            assertTrue(run.keep(random));
        }
        return run;
    }

    @Test void theGymsUseLentPokemonThatExist() {
        assertEquals(136, LentPokemon.all().size());
        assertEquals(3, Gym.ALL.size());
        assertEquals(List.of(Gym.Leads.EASY, Gym.Leads.MEDIUM, Gym.Leads.HARD), Gym.ALL.stream().map(Gym::leads).toList());
        for (var gym : Gym.ALL) {
            assertEquals(6, new HashSet<>(gym.team()).size(), gym.id());
            assertNotNull(gym.place(), gym.id());
            for (String species : gym.team()) assertNotNull(LentPokemon.of(species), species);
            assertNotNull(getClass().getResource("/ascensionlib/trainer_skins/" + gym.skin() + ".png"), gym.skin());
        }
        for (var lent : LentPokemon.all()) {
            assertEquals(4, lent.moves().size(), lent.species());
            assertEquals(6, lent.evs().size(), lent.species());
            assertFalse(lent.word().isEmpty());
        }
    }

    @Test void threePacksGiveFiveDifferentPokemonAndNeverTheAce() {
        for (long seed = 0; seed < 300; seed++) {
            var run = drafted(seed);
            assertEquals(ArenaRun.Stage.GYMS, run.stage);
            assertEquals(5, new HashSet<>(run.team).size());
            assertEquals(15, new HashSet<>(run.seen).size());
            assertFalse(run.seen.contains("garchomp"));
            assertEquals(6, run.order().size());
        }
    }

    @Test void theAceCanChangeUntilTheFirstCards() {
        var run = ArenaRun.start(3);
        run.bring("id", "garchomp", "Chompy", "");
        assertEquals(ArenaRun.Stage.MOVE, run.stage);
        assertFalse(run.settled());
        assertEquals(ArenaRun.Stage.MOVE, ArenaRun.load(run.save()).stage);
        run.anotherAce();
        assertEquals(ArenaRun.Stage.ACE, run.stage);
        run.draft(new Random(1));
        assertEquals(ArenaRun.Stage.ACE, run.stage, "no draft without an Ace");
        run.bring("other", "pikachu", "Pika", "");
        run.draft(new Random(1));
        assertTrue(run.settled());
        run.anotherAce();
        assertEquals(ArenaRun.Stage.DRAFT, run.stage);
    }

    /** The leaders' own moves cost what a player's would, fit their Ace, and play. */
    @Test void theLeadersKeepThePlayersRules() {
        var effects = new HashSet<>(Catalog.VANILLA);
        var sounds = new HashSet<>(Catalog.VANILLA_SOUNDS);
        for (var gym : Gym.ALL) {
            effects.add("impact_" + gym.type());
            sounds.add("impact." + gym.type());
        }
        for (var gym : Gym.ALL) {
            var move = gym.move();
            var ace = LentPokemon.of(gym.ace());
            assertTrue(SignatureNames.HOUSE.contains(move.name()), move.name());
            assertEquals(gym.type(), move.spec().type());
            assertEquals("", SignatureMoves.problem(move.spec(), new HashSet<>(ace.types())), move.name());
            assertTrue(SignatureMoves.total(move.spec()) > 90, move.name());
            assertTrue(ace.moves().contains(move.instead()), move.instead());
            for (boolean missed : new boolean[]{false, true}) {
                var played = Script.run(gym.script(), new Catalog(effects, sounds), missed, 7);
                assertEquals("", played.error(), gym.id() + " line " + played.line());
                assertTrue(played.timeline().events().size() > 40 && played.timeline().impact() > 0);
            }
        }
    }

    @Test void aMarkTooManyReplacesTheOldest() {
        var run = ArenaRun.start(3);
        assertFalse(run.keep(new Random(1)));
        run.bring("id", "garchomp", "Chompy", "");
        run.draft(new Random(1));
        var cards = List.copyOf(run.cards);
        assertFalse(run.keep(new Random(1)));
        run.mark(cards.get(0));
        run.mark(cards.get(1));
        run.mark(cards.get(2));
        assertEquals(cards.subList(1, 3), run.marked);
        run.mark(cards.get(1));
        run.mark("not a card");
        assertEquals(List.of(cards.get(2)), run.marked);
    }

    @Test void threeLossesEndTheRunAndThreeWinsWinIt() {
        var run = drafted(5);
        run.lost();
        run.lost();
        assertEquals(1, run.hearts);
        run.won("blossom");
        run.won("blossom");                                                 // a badge counts once
        assertEquals(List.of("blossom"), run.beaten);
        assertFalse(run.open("blossom"));
        assertTrue(run.open("volcano"));                                    // in any order
        run.lost();
        assertEquals(ArenaRun.Stage.OVER, run.stage);
        run.won("volcano");
        assertEquals(1, run.beaten.size());

        var other = drafted(6);
        for (var gym : Gym.ALL) other.won(gym.id());
        assertEquals(ArenaRun.Stage.WON, other.stage);
        assertEquals(3, other.hearts);
    }

    @Test void aSavedRunComesBackAsItWas() {
        var run = ArenaRun.start(3);
        run.bring("id", "garchomp", "Chompy", "s:garchomp:0");
        run.draft(new Random(9));
        run.mark(run.cards.getFirst());
        var back = ArenaRun.load(run.save());
        assertEquals(run.save(), back.save());
        assertEquals(run.cards, back.cards);
        assertNull(ArenaRun.load(""));
        assertNull(ArenaRun.load("{broken"));
        assertNull(ArenaRun.load(run.save().replace(run.cards.getFirst(), "notapokemon")));
        assertNull(ArenaRun.load("{\"stage\":\"NEVER\"}"));
    }

    @Test void theOneWhoLeadsGoesOutFirst() {
        var run = drafted(3);
        assertEquals(ArenaRun.ACE, run.order().getFirst());
        run.lead(run.team.get(2));
        assertEquals(run.team.get(2), run.order().getFirst());
        assertEquals(6, new HashSet<>(run.order()).size());
        run.lead("mewthree");
        assertEquals(run.team.get(2), run.order().getFirst());
        // another Ace in the middle of a run leaves the team alone
        run.bring("other", "pikachu", "Pika", "");
        assertEquals(ArenaRun.Stage.GYMS, run.stage);
        assertEquals(5, run.team.size());
    }

    @Test void theRaceKnowsWhoWins() {
        assertTrue(LeaderMind.race(1, .4, .5, .3, true) > 0);
        assertTrue(LeaderMind.race(1, 1, .2, .6, false) < 0);
        assertEquals(-1, LeaderMind.race(0, 1, 1, 0, true));
        assertTrue(LeaderMind.race(.5, .5, .5, .5, true) > 0 && LeaderMind.race(.5, .5, .5, .5, false) < 0);
    }

    @Test void theIslandAndThePitchesHoldAPlayer() {
        var hub = ArenaHub.draw();
        for (int z = ArenaHub.ARRIVE_Z; z >= 0; z--) assertFalse(hub.empty(0, 0, z), "a hole in the way at " + z);
        assertTrue(hub.empty(0, 1, ArenaHub.ARRIVE_Z) && hub.empty(0, 2, ArenaHub.ARRIVE_Z));
        assertFalse(hub.empty(ArenaHub.GATE_X, 1, ArenaHub.GATE_Z + 3));
        for (int y = 2; y < 5; y++) assertTrue(hub.empty(ArenaHub.GATE_X, y, ArenaHub.GATE_Z + 2));
        for (var place : ArenaPitch.Place.values()) {
            var pitch = ArenaPitch.draw(place);
            for (int x = -ArenaPitch.FIELD; x <= ArenaPitch.FIELD; x++) for (int z = -ArenaPitch.FIELD; z <= ArenaPitch.FIELD; z++)
                if (Math.hypot(x, z) < ArenaPitch.FIELD) assertTrue(!pitch.empty(x, 0, z) && pitch.empty(x, 1, z) && pitch.empty(x, 2, z), place + " " + x + " " + z);
        }
    }
}
