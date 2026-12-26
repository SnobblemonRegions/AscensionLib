package com.ascensionlib.wallet;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PacedTasksTest {
    @Test void aFewPlayersATickAllTasksOfOneTogetherAndAtLeastOne() {
        var tasks = new PacedTasks();
        var done = new ArrayList<Integer>();
        long[] clock = {0};
        for (int round = 0; round < 2; round++)
            for (int player = 0; player < 5; player++) {
                int name = player;
                tasks.add(new UUID(0, player), () -> { done.add(name); clock[0] += 2; });
            }
        tasks.run(5, () -> clock[0], failure -> fail());
        assertEquals(List.of(0, 0, 1, 1), done);
        tasks.run(0, () -> clock[0], failure -> fail());
        assertEquals(6, done.size(), "a slow disk still moves one player on");
        tasks.run(1000, () -> clock[0], failure -> fail());
        assertEquals(10, done.size());
    }

    @Test void oneFailureStopsNobodyAndATaskMayAddAnother() {
        var tasks = new PacedTasks();
        var player = new UUID(0, 1);
        var failures = new ArrayList<RuntimeException>();
        int[] later = {0};
        tasks.add(player, () -> { throw new IllegalStateException(); });
        tasks.add(player, () -> tasks.add(player, () -> later[0]++));
        tasks.run(1000, () -> 0, failures::add);
        assertEquals(1, failures.size());
        assertEquals(1, later[0]);
        assertEquals(0, tasks.size());
    }
}
