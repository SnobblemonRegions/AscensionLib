package com.ascensionlib.season;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/** The order in which a gift of items is handed over, so that it is neither lost nor given twice. No Minecraft in here. */
final class Handing {
    /** Handed over, but not marked yet: these are only saved and marked. */
    private final Set<String> given = ConcurrentHashMap.newKeySet();

    /**
     * Without {@code room} nothing is even written. {@code tryWrite} proves that the store can write now; whatever throws ends the attempt, and the next one goes on where it stopped. The player is
     * saved before the mark, so a crash cannot lose the gift. True once it is marked.
     */
    boolean hand(String key, BooleanSupplier room, Runnable tryWrite, Runnable give, Runnable savePlayer, Runnable mark) {
        if (!given.contains(key)) {
            if (!room.getAsBoolean()) return false;
            tryWrite.run();
            given.add(key);
            give.run();
        }
        savePlayer.run();                                       // again when it failed before, or the mark did
        mark.run();
        given.remove(key);
        return true;
    }

    /** A player is back with the gifts their file shows as given: exactly those are not given again. */
    void back(String player, Set<String> gifts) {
        given.removeIf(key -> key.startsWith(player + "|"));
        for (var gift : gifts) given.add(player + "|" + gift);
    }
}
