package com.cobbleascend.domain.v1;

import java.util.Locale;

/**
 * The four sockets of a prestiged Pokemon's constellation. Together they make one rule that reads as a sentence: "When I score a knockout,
 * it starts raining, and my next teammate inherits it." Each socket takes only stars of its own kind.
 */
public enum StarSocket {
    /** The trigger. */
    WHEN,
    /** What happens when it triggers. */
    THEN,
    /** How the rule bends: a modifier on a complete When + Then. */
    TWIST,
    /** The one rule a star may break, on a complete rule. */
    CROWN;

    public static final int COUNT = values().length;

    /** The id a catalog and a battle payload use: lower case. */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static StarSocket parse(String id) {
        for (var socket : values()) if (socket.id().equals(id)) return socket;
        throw new IllegalArgumentException("Unknown star socket: " + id);
    }
}
