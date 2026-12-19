package com.cobbleascend.domain.v1;

import java.util.Locale;

/** The extra modifier every Charter that survives corruption gains. Each costs something and pays in a way ordinary modifiers cannot. */
public enum CharterUnique {
    ONE_THROW("One Throw", "One ball each; a miss and it flees", "Every catch is at least Epic"),
    LONE_HUNTER("Lone Hunter", "Bring a single Pokemon", "Triple shiny odds"),
    ALL_OR_NOTHING("All or Nothing", "A knocked-out team loses every catch", "Catches doubled"),
    HUNTED("Hunted", "A boss stalks the whole run", "A boss is certain");

    private final String title, price, reward;

    CharterUnique(String title, String price, String reward) {
        this.title = title;
        this.price = price;
        this.reward = reward;
    }

    public CharterRules.Line line() { return new CharterRules.Line(title, price, reward); }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
