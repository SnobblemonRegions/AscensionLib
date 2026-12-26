package com.ascensionlib;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * What still has to be looked at after logins: everybody's party first, then the boxes, one from each player in turn, so a player with full boxes keeps
 * nobody waiting. Nothing is ever dropped: it holds no more than the online players own. No Minecraft in here; one thread.
 */
final class LoginSweep<T> {
    private final LinkedHashMap<UUID, ArrayDeque<T>> parties = new LinkedHashMap<>(), boxes = new LinkedHashMap<>();

    void add(UUID player, Iterable<? extends T> party, Iterable<? extends T> box) {
        remove(player);
        put(parties, player, party);
        put(boxes, player, box);
    }

    private void put(LinkedHashMap<UUID, ArrayDeque<T>> to, UUID player, Iterable<? extends T> all) {
        var queue = new ArrayDeque<T>();
        for (var each : all) queue.add(each);
        if (!queue.isEmpty()) to.put(player, queue);
    }

    /** The next one, or null when all is done. */
    T next() {
        var from = parties.isEmpty() ? boxes : parties;
        if (from.isEmpty()) return null;
        var player = from.keySet().iterator().next();
        var queue = from.remove(player);
        var next = queue.poll();
        if (!queue.isEmpty()) from.put(player, queue);                       // to the back of the line
        return next;
    }

    void remove(UUID player) {
        parties.remove(player);
        boxes.remove(player);
    }

    void clear() {
        parties.clear();
        boxes.clear();
    }
}
