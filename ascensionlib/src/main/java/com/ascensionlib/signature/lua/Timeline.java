package com.ascensionlib.signature.lua;

import java.util.List;

/**
 * What a script came to: every particle, sound and pose with its tick. Places are relative ({@link Place}), so one timeline plays between any two Pokemon.
 *
 * @param impact the tick the hit lands: the battle goes on from there while the rest plays out
 */
public record Timeline(List<Event> events, int impact, int length, List<String> printed) {
    public enum Kind { SPARK, DUST, SHOW, POP, SOUND, POSE }

    /**
     * A point near the line from the user's middle (along 0) to the target's (along 1), then moved in blocks: to the side, up, and forward
     * along the line.
     */
    public record Place(double along, double side, double up, double forward) {}

    /** {@code color}, {@code size}, {@code count} and {@code spread} are for dust; drawn particles ({@link Sprites}) have a colour and a size; a sound's volume and pitch are {@code size} and {@code spread}. */
    public record Event(int tick, Kind kind, String what, Place at, int color, double size, int count, double spread) {}
}
