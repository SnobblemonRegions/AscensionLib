package com.ascensionlib;

/** Lets something be said once a minute, however often it happens. */
public final class Seldom {
    static final long MINUTE = 60_000_000_000L;
    private boolean said;
    private long last;

    public synchronized boolean now(long nanos) {
        if (said && nanos - last < MINUTE) return false;
        said = true;
        last = nanos;
        return true;
    }
}
