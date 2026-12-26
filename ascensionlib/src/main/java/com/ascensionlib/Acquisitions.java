package com.ascensionlib;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Pokemon waiting for their profile, and how many of them one tick may give one: catches and hatches before gifts, each in the order they came. A group is
 * written with one wait for the disk. On a slow disk that wait is most of the time, so the ticks after a group stay free until it has been paid for. No
 * Minecraft in here; one thread.
 */
final class Acquisitions<T> {
    enum State { READY, WAIT, DROP }

    /** How long a group is added to, and what the groups may take of a tick on average, both in nanoseconds. */
    static final long WORK = 8_000_000, PER_TICK = 10_000_000;
    /** However long a group took, the next one comes after this many ticks. */
    static final int MOST_REST = 20;

    private final LinkedHashMap<UUID, T> first = new LinkedHashMap<>(), later = new LinkedHashMap<>();
    private int next = Integer.MIN_VALUE;

    /** Puts this in place of whatever waited under the same ID. */
    void put(UUID id, T item, boolean urgent) {
        first.remove(id);
        later.remove(id);
        (urgent ? first : later).put(id, item);
    }

    /** Puts this where the one with the same ID stands. */
    void replace(UUID id, T item) { if (first.replace(id, item) == null) later.replace(id, item); }

    T get(UUID id) {
        var item = first.get(id);
        return item == null ? later.get(id) : item;
    }

    int size() { return first.size() + later.size(); }

    void removeIf(Predicate<T> which) {
        first.values().removeIf(which);
        later.values().removeIf(which);
    }

    void clear() {
        first.clear();
        later.clear();
        next = Integer.MIN_VALUE;
    }

    /**
     * One tick's share: always at least one of those that are ready, unless the ticks since the last group have not paid for it yet.
     *
     * @param group runs what it is given and returns once all of it is on the disk. If it throws, the whole group waits on and is done again later
     */
    void run(int tick, LongSupplier clock, Function<T, State> state, Consumer<Runnable> group, Consumer<T> work) {
        if (size() == 0) return;
        var ready = new ArrayList<UUID>();
        for (var from : List.of(first, later))
            for (var it = from.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                switch (state.apply(entry.getValue())) {
                    case READY -> ready.add(entry.getKey());
                    case DROP -> it.remove();
                    case WAIT -> { }
                }
            }
        if (ready.isEmpty() || tick < next) return;
        long start = clock.getAsLong();
        var done = new ArrayList<UUID>();
        boolean written = false;
        try {
            group.accept(() -> {
                for (var id : ready) {
                    if (!done.isEmpty() && clock.getAsLong() - start >= WORK) break;
                    done.add(id);
                    work.accept(get(id));
                }
            });
            written = true;
            for (var id : done) {
                first.remove(id);
                later.remove(id);
            }
        } finally {
            next = tick + (!written ? MOST_REST : (int) Math.max(1, Math.min(MOST_REST, (clock.getAsLong() - start + PER_TICK - 1) / PER_TICK)));
        }
    }
}
