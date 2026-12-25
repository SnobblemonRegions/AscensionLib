package com.ascensionlib.season;

import java.util.Collection;
import java.util.UUID;

/** The finale show on the server. Its beats are not built yet: nothing runs. */
final class Finale {
    private Finale() {}

    static String show() { return "{}"; }
    static void present(Collection<UUID> inHub) {}
    static void hit(UUID player, double weighted) {}
    static boolean spark(UUID player) { return false; }
    static boolean gift(UUID player) { return false; }
}
