package com.ascensionlib.atlas;

/**
 * How long the islands may be worked on in one tick, all of them together: what is left of the tick after everything else that ran in it, within limits.
 * Work comes in small pieces of a few kinds. A piece is begun only when one of its kind usually fits in what is left, but for the first of a tick, so
 * that the islands get on even while the server is short of time.
 */
final class RaiseBudget {
    enum Kind { CLEARING, ISLE, LANDMARK, BRIDGE, LEGEND_CLEARING, LEGEND }

    private static final long MS = 1_000_000;
    /** A tick, what of it is always left free, and the least and the most the islands get. */
    static final long TICK = 50 * MS, FREE = 5 * MS, LEAST = 2 * MS, MOST = 15 * MS;

    /** What one piece of each kind has taken of late: quick to rise and slow to fall. */
    static final class Pace {
        private final long[] usual = new long[Kind.values().length];

        long of(Kind kind) { return usual[kind.ordinal()]; }

        void learn(Kind kind, long took) {
            long was = usual[kind.ordinal()];
            usual[kind.ordinal()] = took > was ? (was + took) / 2 : was - (was - took) / 8;
        }
    }

    private final long allowance;
    private final Pace pace;
    private long spent;
    private int pieces;

    /** {@code elapsed} is how long this tick has already taken, in nanoseconds. */
    RaiseBudget(long elapsed, Pace pace) {
        this.allowance = allowance(elapsed);
        this.pace = pace;
    }

    static long allowance(long elapsed) { return Math.max(LEAST, Math.min(MOST, TICK - FREE - Math.max(0, elapsed))); }

    boolean allows(Kind kind) { return pieces == 0 || spent + pace.of(kind) <= allowance; }

    /** A piece was done. */
    void did(Kind kind, long took) {
        pieces++;
        spent += took;
        pace.learn(kind, took);
    }

    /** Time went by without anything being done: something was asked for and is not there yet. */
    void looked(long took) { spent += took; }

    long spent() { return spent; }
}
