package com.cobbleascend.domain.v1;

import java.util.Locale;

/** The extra modifier every Charter that survives corruption gains. Each costs something and pays in a way ordinary modifiers cannot. */
public enum CharterUnique {
    ONE_THROW("One Throw", "One ball each", "Epic or better"),
    LONE_HUNTER("Lone Hunter", "Only 1 Pokemon", "3x shiny odds"),
    ALL_OR_NOTHING("All or Nothing", "Wipe loses all", "2x catches"),
    HUNTED("Hunted", "A boss stalks you", "sure boss");

    private final String title, price, reward;

    CharterUnique(String title, String price, String reward) {
        this.title = title;
        this.price = price;
        this.reward = reward;
    }

    public CharterRules.Line line() { return new CharterRules.Line(title, price, reward); }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
