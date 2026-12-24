package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.MidnightCarnival.Clue;
import com.cobbleascend.domain.v1.MidnightCarnival.Game;
import com.cobbleascend.domain.v1.MidnightCarnival.Keeper;
import com.cobbleascend.domain.v1.MidnightCarnival.Plate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MidnightCarnivalTest {
    /** The promise on the rules sign: whoever thinks never has to guess, and never meets a Voltorb. */
    @Test
    void everyBoardCanBeSolvedWithoutAGuess() {
        var boards = new HashSet<String>();
        for (int i = 0; i < 3000; i++) {
            var board = MidnightCarnival.deal("overworld/1_2", new UUID(5, i), i % 4);
            var turned = board.safely();
            assertTrue(board.cleared(turned));
            assertEquals(MidnightCarnival.TWOS + MidnightCarnival.THREES, board.prizes().size());
            var all = new StringBuilder();
            int voltorbs = 0;
            for (int row = 0; row < MidnightCarnival.SIDE; row++)
                for (int column = 0; column < MidnightCarnival.SIDE; column++) {
                    int under = board.at(new Plate(column, row));
                    if (under == MidnightCarnival.VOLTORB) voltorbs++;
                    all.append(under);
                }
            assertEquals(MidnightCarnival.VOLTORBS, voltorbs);
            for (var plate : turned) assertNotEquals(MidnightCarnival.VOLTORB, board.at(plate));
            boards.add(all.toString());
        }
        assertTrue(boards.size() > 2900, "nearly everyone has a board of their own: " + boards.size());
    }

    @Test
    void theCluesAddUp() {
        var board = MidnightCarnival.deal("x", new UUID(1, 2), 0);
        int rows = 0, columns = 0, voltorbs = 0;
        for (int i = 0; i < MidnightCarnival.SIDE; i++) {
            rows += board.row(i).points();
            columns += board.column(i).points();
            voltorbs += board.row(i).voltorbs();
            int by = 0;
            for (int column = 0; column < MidnightCarnival.SIDE; column++) by += board.at(new Plate(column, i));
            assertEquals(by, board.row(i).points());
        }
        assertEquals(rows, columns);
        assertEquals(MidnightCarnival.VOLTORBS, voltorbs);
        assertEquals("1 point, 4 Voltorb", new Clue(1, 4).toString());
    }

    @Test
    void aVoltorbDealsAnotherBoardAndTheSameOneComesBack() {
        var player = new UUID(3, 9);
        var differ = 0;
        for (var plate : List.of("a1", "b2", "c3", "d4", "e5", "a5", "e1", "c1", "b4"))
            if (MidnightCarnival.deal("x", player, 0).at(Plate.of(plate).orElseThrow()) != MidnightCarnival.deal("x", player, 1).at(Plate.of(plate).orElseThrow())) differ++;
        assertTrue(differ > 0);
        assertEquals(MidnightCarnival.deal("x", player, 1).prizes(), MidnightCarnival.deal("x", player, 1).prizes());
        var game = Game.NEW.turn(new Plate(0, 0));
        assertEquals(new Game(1, Set.of()), game.next());
    }

    @Test
    void whatIsSavedComesBackAndNonsenseDoesNot() {
        var game = new Game(7, Set.of()).turn(new Plate(2, 1)).turn(new Plate(4, 4));
        assertEquals(List.of("deal:7", "c2", "e5"), game.save());
        assertEquals(game, Game.load(game.save()));
        assertEquals(Game.NEW, Game.load(List.of()));
        assertEquals(new Game(0, Set.of(new Plate(0, 0))), Game.load(List.of("deal:-3", "deal:99999999999", "f1", "a0", "a6", "", "a1", "A1")));
    }

    @Test
    void theBoardWaitsForTheThreeKeepers() {
        var fair = MidnightCarnival.EXPEDITION;
        assertEquals(List.of(Keeper.DIGLETT, Keeper.KARP), Keeper.left(Set.of("ball")));
        var progress = Expedition.Progress.NONE;
        for (var keeper : Keeper.values()) {
            assertTrue(fair.missing(fair.step(MidnightCarnival.BOARD), progress).isPresent());
            progress = fair.mark(progress, MidnightCarnival.STALLS, keeper.post()).progress();
        }
        assertFalse(fair.missing(fair.step(MidnightCarnival.BOARD), progress).isPresent());
        assertTrue(fair.missing(fair.step(Expedition.LEAD), progress).isPresent());
    }
}
