package com.ascensionlib.season.counters;

import com.cobbleascend.store.SeasonTick;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Keeps small counts in memory until they are saved together as one operation. A batch keeps its operation id until it is saved, so trying again
 * after a fault can never count twice. Used on the server thread only. No Minecraft in here.
 */
final class Gatherer {
    /** Saves one batch, or throws. */
    interface Sink { void save(UUID operationId, List<SeasonTick> ticks); }

    /** More than this waiting means the store has been failing for long: new things are dropped rather than filling the memory. */
    static final int MOST_WAITING = 20_000;
    /** A batch that fails this often is given up, so one bad row cannot stop the counting for good. */
    static final int MOST_TRIES = 20;

    private record Key(UUID player, String target, String mark) {}

    private final Sink sink;
    private final Map<Key, Integer> waiting = new LinkedHashMap<>();
    private List<SeasonTick> batch = List.of();
    private UUID batchId;
    private int tries;
    /** For each online player, the marks already counted since they joined, so the same biome or square costs nothing the second time. */
    private final Map<UUID, Set<String>> seen = new HashMap<>();
    /** For each online player, the challenges they have finished. */
    private final Map<UUID, Set<String>> done = new HashMap<>();
    private boolean secondWave;

    Gatherer(Sink sink) { this.sink = sink; }

    void secondWave(boolean open) { secondWave = open; }

    boolean secondWave() { return secondWave; }

    void done(UUID player, String challenge) { done.computeIfAbsent(player, p -> new HashSet<>()).add(challenge); }

    void forget(UUID player) { seen.remove(player); done.remove(player); }

    /** The counts that can still change something. */
    List<SeasonTick> useful(List<SeasonTick> ticks) {
        var out = new ArrayList<SeasonTick>(ticks.size());
        for (var tick : ticks) {
            if (!secondWave && CounterMap.SECOND_WAVE.contains(tick.target())) continue;
            var finished = done.get(tick.player());
            if (finished != null && finished.contains(tick.target())) continue;
            out.add(tick);
        }
        return out;
    }

    void add(List<SeasonTick> ticks) {
        for (var tick : useful(ticks)) {
            if (waiting.size() >= MOST_WAITING) return;
            if (tick.mark().isEmpty()) waiting.merge(new Key(tick.player(), tick.target(), ""), tick.amount(), Integer::sum);
            else if (seen.computeIfAbsent(tick.player(), p -> new HashSet<>()).add(tick.target() + "|" + tick.mark()))
                waiting.put(new Key(tick.player(), tick.target(), tick.mark()), tick.amount());
        }
    }

    /** The player starts anew: nothing is remembered, and what waits for them is dropped. A batch that failed keeps its contents and its id. */
    void drop(UUID player) {
        forget(player);
        waiting.keySet().removeIf(key -> key.player().equals(player));
    }

    boolean empty() { return waiting.isEmpty() && batch.isEmpty(); }

    int size() { return waiting.size() + batch.size(); }

    boolean waitingFor(UUID player) {
        for (var tick : batch) if (tick.player().equals(player)) return true;
        for (var key : waiting.keySet()) if (key.player().equals(player)) return true;
        return false;
    }

    /** Saves everything. What cannot be saved now stays for the next time, under the same operation id. */
    void flush() { while (!empty()) flush(Integer.MAX_VALUE); }

    /** Saves batches of at most {@code most} counts until {@code nanos} are used up, but always one. True when more is waiting. */
    boolean flush(int most, long nanos, LongSupplier clock) {
        long start = clock.getAsLong();
        boolean more;
        do more = flush(most); while (more && clock.getAsLong() - start < nanos);
        return more;
    }

    /** Saves one batch of at most {@code most} counts, the oldest first. True when more is waiting. */
    boolean flush(int most) {
        if (batch.isEmpty()) {
            if (waiting.isEmpty()) return false;
            var next = new ArrayList<SeasonTick>(Math.min(most, waiting.size()));
            for (var entries = waiting.entrySet().iterator(); entries.hasNext() && next.size() < most; ) {
                var entry = entries.next();
                next.add(new SeasonTick(entry.getKey().player(), entry.getKey().target(), entry.getKey().mark(), entry.getValue()));
                entries.remove();
            }
            batch = next;
            batchId = UUID.randomUUID();
        }
        save();                                                 // an older batch that failed goes first, unchanged
        return !waiting.isEmpty();
    }

    private void save() {
        try {
            sink.save(batchId, batch);
        } catch (RuntimeException failure) {
            if (++tries < MOST_TRIES) throw failure;
            clearBatch();
            throw new IllegalStateException("Given up after " + MOST_TRIES + " tries; these counts are lost", failure);
        }
        clearBatch();
    }

    private void clearBatch() {
        batch = List.of();
        batchId = null;
        tries = 0;
    }
}
