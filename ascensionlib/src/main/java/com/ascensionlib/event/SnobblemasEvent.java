package com.ascensionlib.event;

import com.cobbleascend.domain.v1.EventFamily;
import java.time.Instant;

/**
 * The Snobblemas 2026 window (CobbleTowers P60, Tinselpeak; owner decisions of 4 Dec 2026): 18 Dec 00:00 to the end of 3 Jan, Eastern time, written
 * in UTC. It decides which event family the upgrade screen's event row offers. Nothing here gates what a player may do: Tinsel and Yuletide
 * affixes stay usable after the event, as Spooky Essence and Hauntings did. The same instants are CobbleTowers' {@code towers/christmas.json} window.
 *
 * <p>For a look before the 18th, start the server with {@code -Dascensionlib.snobblemas=true} (or {@code false} to force it off).
 */
public final class SnobblemasEvent {
    public static final Instant START = Instant.parse("2026-12-18T05:00:00Z");
    public static final Instant END = Instant.parse("2027-01-04T05:00:00Z");
    private static final String OVERRIDE = "ascensionlib.snobblemas";

    private SnobblemasEvent() {}

    /** Whether {@code now} is inside the window (start included, end excluded). */
    public static boolean isOpen(Instant now) { return !now.isBefore(START) && now.isBefore(END); }

    /** The window now, honouring the {@code ascensionlib.snobblemas} override. */
    public static boolean isOpen() {
        String forced = System.getProperty(OVERRIDE);
        if (forced != null) return Boolean.parseBoolean(forced);
        return isOpen(Instant.now());
    }

    /**
     * Which family the event row offers for this Pokemon: Yuletides while Snobblemas is on, and afterwards for a player who still holds Tinsel or a
     * Pokemon that already has a Yuletide (so a Yuletide stays readable and leftover Tinsel spendable); Hauntings otherwise. The server decides it
     * on every view and every roll, so the page can never pick the family (or the price) itself.
     */
    public static EventFamily familyShown(long tinsel, boolean holdsYuletide, boolean eventOpen) {
        return eventOpen || holdsYuletide || tinsel > 0 ? EventFamily.YULETIDE : EventFamily.HAUNTING;
    }
}
