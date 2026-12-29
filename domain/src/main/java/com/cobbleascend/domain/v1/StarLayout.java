package com.cobbleascend.domain.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The stars set into one Pokemon's sockets, as an immutable value. Every change returns a new layout, so a caller commits the old and new
 * layouts together in one transaction. A socket holds at most one star; a destroyed star stays as a husk until something replaces it.
 */
public record StarLayout(Map<StarSocket, Star> stars) {
    public static final StarLayout EMPTY = new StarLayout(Map.of());

    public StarLayout {
        var copy = new EnumMap<StarSocket, Star>(StarSocket.class);
        for (var entry : stars.entrySet()) copy.put(Objects.requireNonNull(entry.getKey()), Objects.requireNonNull(entry.getValue()));
        stars = Collections.unmodifiableMap(copy);
    }

    /** The star in a socket, or null when it is empty. */
    public Star get(StarSocket socket) { return stars.get(socket); }

    public boolean isEmpty() { return stars.isEmpty(); }

    public StarLayout with(StarSocket socket, Star star) {
        var next = new EnumMap<StarSocket, Star>(StarSocket.class);
        next.putAll(stars);
        next.put(socket, star);
        return new StarLayout(next);
    }

    public StarLayout without(StarSocket socket) {
        var next = new EnumMap<StarSocket, Star>(StarSocket.class);
        next.putAll(stars);
        next.remove(socket);
        return new StarLayout(next);
    }
}
