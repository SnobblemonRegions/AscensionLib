package com.ascensionlib.atlas;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The islands still to be raised, one job for each player's ground, first come first served. The first {@link #AT_ONCE} are under way: the oldest is worked
 * on, and the next ones whenever it has to wait for something. The rest cost nothing until their turn.
 */
final class RaiseQueue<J> {
    static final int AT_ONCE = 3;

    /** By the player's slot, oldest first. */
    private final Map<Integer, J> jobs = new LinkedHashMap<>();

    J get(int slot) { return jobs.get(slot); }

    /** At the end of the line, in place of whatever was asked for on this ground before. */
    void add(int slot, J job) {
        jobs.remove(slot);
        jobs.put(slot, job);
    }

    /** Takes a job out, whether it is done, broken or not wanted any more. False when it was not this one's turn or place any longer. */
    boolean remove(int slot, J job) { return jobs.get(slot) == job && jobs.remove(slot) != null; }

    /** How many are raised before this one, or -1 when it is not among those to be raised. */
    int ahead(int slot) {
        int before = 0;
        for (int each : jobs.keySet()) {
            if (each == slot) return before;
            before++;
        }
        return -1;
    }

    /** Those under way. */
    List<J> front() {
        var out = new ArrayList<J>(AT_ONCE);
        for (var job : jobs.values()) {
            if (out.size() == AT_ONCE) break;
            out.add(job);
        }
        return out;
    }

    int size() { return jobs.size(); }

    void clear() { jobs.clear(); }
}
