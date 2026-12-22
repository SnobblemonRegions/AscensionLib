package com.cobbleascend.domain.v1;

import java.util.Locale;

/** The three things a Charter modifier can pay in. */
public enum CharterReward {
    RARITY, WILDS, CATCHES;

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
