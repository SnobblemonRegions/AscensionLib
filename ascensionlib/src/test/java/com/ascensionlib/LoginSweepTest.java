package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LoginSweepTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    @Test void partiesComeFirstThenTheBoxesInTurn() {
        var sweep = new LoginSweep<String>();
        sweep.add(A, List.of("a1", "a2"), List.of("a3", "a4", "a5"));
        sweep.add(B, List.of("b1"), List.of("b2"));
        var order = new ArrayList<String>();
        for (String next; (next = sweep.next()) != null; ) order.add(next);
        assertEquals(List.of("a1", "b1", "a2", "a3", "b2", "a4", "a5"), order);
    }

    @Test void nothingIsDroppedHoweverManyLogInAndWhoLeavesIsForgotten() {
        var sweep = new LoginSweep<Integer>();
        for (int player = 0; player < 60; player++) sweep.add(new UUID(1, player), List.of(1, 2, 3, 4, 5, 6), IntStream.range(0, 1200).boxed().toList());
        sweep.remove(new UUID(1, 7));
        sweep.add(new UUID(1, 8), List.of(1), List.of(2));                   // back again: looked at once
        int count = 0;
        while (sweep.next() != null) count++;
        assertEquals(58 * 1206 + 2, count);
    }
}
