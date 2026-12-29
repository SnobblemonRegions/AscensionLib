package com.ascensionlib.station;

/**
 * The meditating Jirachi's slow rise and fall on its own power: how far it is from its resting height, in blocks, so many ticks after it started to float.
 * The server only says where it will be {@link #STEP} ticks from now and the client glides there, so it looks continuous for four small packets a second.
 */
final class Levitation {
    /** One rise and fall, in ticks: six seconds. */
    static final int PERIOD = 120;
    /** Ticks between the heights sent. */
    static final int STEP = 5;
    /** How far it goes above and below its resting height, in blocks. */
    static final float HEIGHT = 0.45f;
    /** Ticks it takes to come back to rest before a wish's show. */
    static final int SETTLE = 20;

    private Levitation() {}

    /** Starts at rest and rises first. */
    static float at(int ticks) { return (float) (HEIGHT * Math.sin(2 * Math.PI * Math.floorMod(ticks, PERIOD) / PERIOD)); }
}
