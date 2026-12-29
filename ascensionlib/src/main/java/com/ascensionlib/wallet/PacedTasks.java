package com.ascensionlib.wallet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Work for single players that may take the disk's time, done a few players a tick, first come first served. No Minecraft in here; one thread. */
final class PacedTasks {
    private final Map<UUID, List<Runnable>> waiting = new LinkedHashMap<>();

    void add(UUID player, Runnable task) { waiting.computeIfAbsent(player, id -> new ArrayList<>()).add(task); }

    boolean waits(UUID player) { return waiting.containsKey(player); }

    int size() { return waiting.size(); }

    void clear() { waiting.clear(); }

    /** All the tasks of one player after another, until {@code nanos} are used up, but always at least one player's. */
    void run(long nanos, LongSupplier clock, Consumer<RuntimeException> failed) {
        if (waiting.isEmpty()) return;
        long start = clock.getAsLong();
        do {
            var first = waiting.keySet().iterator().next();
            for (var task : waiting.remove(first)) try { task.run(); } catch (RuntimeException failure) { failed.accept(failure); }
        } while (!waiting.isEmpty() && clock.getAsLong() - start < nanos);
    }
}
