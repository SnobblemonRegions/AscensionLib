package com.ascensionlib.atlas;

/**
 * Who may use the Charting Atlas: whoever has beaten the Elite Four, which raises the level cap to {@link #OPENS_AT}. Wilds there are level 50 to
 * 100, so nothing of it is for a player who may not field such a Pokemon. A Charter bought or found earlier waits in the bag.
 *
 * <p>It is asked for every request of the page and again at the portal's door, because a portal may stand while a cap changes. Which of the
 * player's own Pokemon may fight needs nothing here: every battle on the isles is started through Cobblemon, whose pre-start event the level cap
 * answers by itself (a raid skips that event and so has to do it alone).
 */
final class AtlasCap {
    static final int OPENS_AT = com.ascensionlib.charter.CharterTooltip.OPENS_AT;

    private AtlasCap() {}

    /** Why a player with this cap may not use the Atlas, or an empty text when they may. */
    static String locked(int cap) {
        return cap >= OPENS_AT ? "" : "The Charting Atlas opens after the Elite Four, at level cap " + OPENS_AT + ". Yours is " + cap + ".";
    }

    /** The same for someone at an open gate: the Charter is not lost. */
    static String turnedBack(int cap) { return locked(cap).isEmpty() ? "" : locked(cap) + " Your Charter is back."; }
}
