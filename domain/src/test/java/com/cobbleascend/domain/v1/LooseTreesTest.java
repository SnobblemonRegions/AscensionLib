package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.LooseTrees.Cell;
import com.cobbleascend.domain.v1.LooseTrees.Part;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LooseTreesTest {
    private final Map<Cell, Part> world = new HashMap<>();

    private void put(Part part, int x, int y, int z) { world.put(new Cell(x, y, z), part); }

    /** Ground on layer 1 of a 12 x 12 x 12 box. */
    private List<Cell> find() {
        return LooseTrees.find(12, 12, 12, (x, y, z) -> world.getOrDefault(new Cell(x, y, z), y <= 1 ? Part.GROUND : Part.NOTHING));
    }

    @Test
    void aStandingTreeStays() {
        for (int y = 2; y < 6; y++) put(Part.TRUNK, 5, y, 5);
        for (int x = 4; x <= 6; x++) put(Part.CROWN, x, 6, 5);
        assertEquals(List.of(), find());
    }

    @Test
    void aCrownWithoutItsTrunkGoesAndTheTreeBesideItStays() {
        put(Part.CROWN, 3, 6, 3);
        put(Part.CROWN, 4, 7, 4);                      // touches the first only at a corner: the same crown
        for (int y = 2; y < 6; y++) put(Part.TRUNK, 8, y, 8);
        put(Part.CROWN, 8, 6, 8);
        assertEquals(List.of(new Cell(3, 6, 3), new Cell(4, 7, 4)), find());
    }

    @Test
    void aTrunkCutOffInTheAirGoesWithItsCrown() {
        put(Part.TRUNK, 5, 5, 5);
        put(Part.TRUNK, 5, 6, 5);
        put(Part.CROWN, 5, 7, 5);
        assertEquals(3, find().size());
    }

    @Test
    void whatReachesTheSideOfTheBoxIsLeftAlone() {
        for (int x = 0; x < 5; x++) put(Part.CROWN, x, 6, 5);
        assertEquals(List.of(), find(), "its trunk may stand outside the box");
    }

    @Test
    void aCrownRestingOnABuildingIsStillLoose() {
        put(Part.GROUND, 5, 4, 5);                     // a wall top
        put(Part.CROWN, 5, 5, 5);
        assertEquals(List.of(new Cell(5, 5, 5)), find());
        put(Part.TRUNK, 5, 5, 5);                      // but a log lying on something is not
        assertEquals(List.of(), find());
    }

    @Test
    void aTreeOnThePathIsFelledWholeAndItsNeighbourStays() {
        for (int y = 2; y < 6; y++) {
            for (int x = 4; x <= 5; x++) {
                for (int z = 4; z <= 5; z++) put(Part.TRUNK, x, y, z);          // two wide: only half of it is on the path
            }
            put(Part.TRUNK, 9, y, 9);
        }
        put(Part.CROWN, 4, 6, 4);
        put(Part.CROWN, 9, 6, 9);
        var found = LooseTrees.find(12, 12, 12, (x, y, z) -> world.getOrDefault(new Cell(x, y, z), y <= 1 ? Part.GROUND : Part.NOTHING), (x, y, z) -> x == 4);
        assertEquals(17, found.size(), "sixteen trunk blocks and the crown");
        assertTrue(found.stream().allMatch(cell -> cell.x() < 6), "the neighbour was touched");
        assertEquals(found.size(), found.stream().distinct().count(), "a block came back twice");
    }

    @Test
    void onlyATrunkOnThePathFellsATree() {
        for (int y = 2; y < 6; y++) put(Part.TRUNK, 5, y, 5);
        for (int x = 2; x <= 6; x++) put(Part.CROWN, x, 6, 5);
        assertEquals(List.of(), LooseTrees.find(12, 12, 12, (x, y, z) -> world.getOrDefault(new Cell(x, y, z), y <= 1 ? Part.GROUND : Part.NOTHING), (x, y, z) -> x == 2),
                "leaves over the path are no obstacle");
    }

    @Test
    void anEmptyBoxHasNothing() {
        assertTrue(find().isEmpty());
        assertTrue(LooseTrees.find(1, 1, 1, (x, y, z) -> Part.CROWN).isEmpty(), "a one-block box is all edge");
    }
}
