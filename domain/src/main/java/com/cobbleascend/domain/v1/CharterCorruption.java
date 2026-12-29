package com.cobbleascend.domain.v1;

import java.util.Locale;

/** What a corruption did to a Charter. A Charter can be corrupted once; {@link #DESTROYED} ends it. */
public enum CharterCorruption {
    /** Every modifier rolls again and can go past tier III. */
    WARPED,
    /** The bad one: the run takes no traits or stars and levels are capped, with no reward for it. */
    EVENED,
    /** One reward is granted at a value past its ceiling, whatever the modifiers rolled. */
    ASCENDED,
    /** The Charter is gone. */
    DESTROYED;

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
