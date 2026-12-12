package com.cobbleascend.domain.v1;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** What a Voidglass does to a star. The first three change the star; {@link #DESTROYED} ends it for good. */
public enum Corruption {
    /** A stronger upside that comes with a drawback. */
    WARPED,
    /** The rule flips. */
    INVERTED,
    /** A rule found no other way, with no drawback. */
    ASCENDED,
    /** The star goes dark and does nothing. */
    DESTROYED;

    /** The outcomes that change a star into one of its written versions. */
    public static final Set<Corruption> CHANGES = EnumSet.of(WARPED, INVERTED, ASCENDED);

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
