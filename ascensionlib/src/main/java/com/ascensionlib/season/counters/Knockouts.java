package com.ascensionlib.season.counters;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Which kinds of a player's Pokemon knocked something out in a battle that still runs. Server thread only; no Minecraft in here. */
final class Knockouts {
    /** Battles that end without a word would stay forever; the oldest go first. */
    static final int MOST_BATTLES = 1024;

    private final Map<UUID, Map<UUID, Set<String>>> battles = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, Map<UUID, Set<String>>> eldest) { return size() > MOST_BATTLES; }
    };

    void add(UUID battle, UUID player, String species) {
        battles.computeIfAbsent(battle, b -> new java.util.HashMap<>()).computeIfAbsent(player, p -> new HashSet<>()).add(species);
    }

    /** The battle is over: what was kept for it, which may be nothing. */
    Map<UUID, Set<String>> end(UUID battle) {
        var kept = battles.remove(battle);
        return kept == null ? Map.of() : kept;
    }

    int size() { return battles.size(); }

    void clear() { battles.clear(); }
}
