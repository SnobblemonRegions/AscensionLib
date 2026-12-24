package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.SleepingColossus.Finder;
import com.cobbleascend.domain.v1.SleepingColossus.Game;
import com.cobbleascend.domain.v1.SleepingColossus.Picture;
import com.cobbleascend.domain.v1.SleepingColossus.Stones;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SleepingColossusTest {
    @Test
    void everyStartIsAsHardAndCanBePutRight() {
        var starts = new HashSet<Stones>();
        var pictures = new HashSet<Picture>();
        for (int i = 0; i < 2000; i++) {
            var player = new UUID(7, i);
            var stones = SleepingColossus.start("sleeping_colossus|minecraft:overworld/1,2", player);
            assertEquals(SleepingColossus.FAR, stones.far());
            var way = SleepingColossus.way(stones);
            assertEquals(SleepingColossus.FAR, way.size());
            for (int place : way) stones = stones.slide(place);
            assertTrue(stones.whole());
            starts.add(SleepingColossus.start("sleeping_colossus|minecraft:overworld/1,2", player));
            pictures.add(SleepingColossus.picture("sleeping_colossus|minecraft:overworld/1,2", player));
        }
        assertTrue(starts.size() > 300, "players get different starts: " + starts.size());
        assertEquals(Picture.values().length, pictures.size());
    }

    @Test
    void onlyAStoneBesideTheGapSlides() {
        var whole = Stones.WHOLE;
        assertTrue(whole.whole());
        assertEquals(0, whole.far());
        assertTrue(whole.next().isEmpty());
        assertEquals(List.of(5, 7), java.util.stream.IntStream.range(0, 9).filter(whole::slides).boxed().toList());
        assertThrows(IllegalArgumentException.class, () -> whole.slide(0));
        var moved = whole.slide(5);
        assertEquals(List.of(0, 1, 2, 3, 4, 8, 6, 7, 5), moved.places());
        assertEquals(8, moved.next().orElseThrow());
        assertEquals(whole, moved.slide(8), "and back again");
        assertFalse(new Stones(List.of(0, 1, 2, 3, 4, 8, 6, 7, 5)).slides(3), "the end of one row is not beside the start of the next");
    }

    @Test
    void aSaveComesBackAndNonsenseDoesNotLockAnybodyOut() {
        var start = SleepingColossus.start("s", new UUID(1, 2));
        var game = new Game(start, 0);
        for (int i = 0; i < 5; i++) game = game.slide(SleepingColossus.way(game.stones()).getFirst());
        assertEquals(5, game.moves());
        assertEquals(game, Game.load(game.save(), start));
        assertEquals(new Game(start, 0), Game.load(List.of(), start));
        for (var bad : List.of("stones:", "stones:01234567", "stones:001234567", "stones:abcdefghi", "stones:012345679", "moves:-3", "moves:x", "moves:99999999999"))
            assertEquals(new Game(start, 0), Game.load(List.of(bad), start), bad);
        assertEquals(start, Game.load(List.of("stones:102345678"), start).stones(), "two stones swapped can never be put right");
    }

    /** Two stones that look the same would make a finished picture that does not count. */
    @Test
    void everyStoneOfAPictureLooksDifferent() {
        for (var picture : Picture.values()) {
            var looks = new HashSet<String>();
            for (int stone = 0; stone <= SleepingColossus.GAP; stone++) {
                var look = new StringBuilder();
                for (int y = 0; y < SleepingColossus.GRAIN; y++) for (int x = 0; x < SleepingColossus.GRAIN; x++) look.append(picture.at(stone, x, y));
                assertTrue(looks.add(look.toString()), picture + ": stone " + stone + " looks like another");
                assertTrue(look.chars().filter(c -> c != '.').count() >= 3, picture + ": there is nothing on stone " + stone);
                assertTrue(look.chars().allMatch(c -> ".#o".indexOf(c) >= 0), picture + ": " + look);
            }
        }
    }

    @Test
    void everyFinderHasAStoneOfTheirOwnAndAMark() {
        assertEquals(3, Arrays.stream(Finder.values()).map(Finder::stone).distinct().count());
        assertTrue(Arrays.stream(Finder.values()).allMatch(finder -> finder.stone() != SleepingColossus.GAP));
        assertEquals(Arrays.stream(Finder.values()).map(Finder::post).collect(Collectors.toSet()), SleepingColossus.EXPEDITION.step(SleepingColossus.STONES).marks());
        assertEquals(List.of(Finder.TAMSIN, Finder.HEDDA), Finder.left(Set.of("brannoc")));
    }
}
