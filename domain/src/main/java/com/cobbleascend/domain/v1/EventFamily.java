package com.cobbleascend.domain.v1;

import java.util.List;
import java.util.Optional;

/**
 * The families of event power that share a Pokemon's one event slot (owner, 4 Dec 2026: Yuletides share it with Hauntings). Each family has its
 * own powers, its own currency and its own price ladder; a roll in one family replaces a power of the other, and its price starts again at the
 * family's first step (the rolls counted are the ones in the family the Pokemon holds now).
 */
public enum EventFamily {
    /** Halloween 2026, bought with Spooky Essence. */
    HAUNTING("haunting", "Haunting", MaterialId.SPOOKY_ESSENCE, "Spooky Essence"),
    /** Snobblemas 2026, bought with Tinsel. */
    YULETIDE("yuletide", "Yuletide", MaterialId.TINSEL, "Tinsel");

    private final String id;
    private final String label;
    private final MaterialId currency;
    private final String currencyName;

    EventFamily(String id, String label, MaterialId currency, String currencyName) {
        this.id = id;
        this.label = label;
        this.currency = currency;
        this.currencyName = currencyName;
    }

    public String id() { return id; }
    /** The family's name as players read it: "Haunting", "Yuletide". */
    public String label() { return label; }
    public MaterialId currency() { return currency; }
    public String currencyName() { return currencyName; }

    public List<Hauntings.Haunting> all() { return this == HAUNTING ? Hauntings.all() : Yuletides.all(); }
    public int rarePermille() { return this == HAUNTING ? Hauntings.RARE_PERMILLE : Yuletides.RARE_PERMILLE; }
    public Hauntings.Haunting roll(long seed) { return this == HAUNTING ? Hauntings.roll(seed) : Yuletides.roll(seed); }
    public long cost(int rollsSoFar) { return this == HAUNTING ? Hauntings.cost(rollsSoFar) : Yuletides.cost(rollsSoFar); }

    /** The family a power id belongs to, if any. */
    public static Optional<EventFamily> of(String powerId) {
        if (powerId == null) return Optional.empty();
        if (Hauntings.byId(powerId).isPresent()) return Optional.of(HAUNTING);
        if (Yuletides.byId(powerId).isPresent()) return Optional.of(YULETIDE);
        return Optional.empty();
    }

    /** An event power of any family by id: what the battle payload and the screens look a stored id up with. */
    public static Optional<Hauntings.Haunting> power(String powerId) {
        var haunting = Hauntings.byId(powerId);
        return haunting.isPresent() ? haunting : Yuletides.byId(powerId);
    }

    /** The Showdown module's percent for a power of any family. */
    public static int effectPercent(String powerId) {
        return Yuletides.byId(powerId).isPresent() ? Yuletides.effectPercent(powerId) : Hauntings.effectPercent(powerId);
    }

    /**
     * How many rolls in {@code family} a Pokemon has had, given the power it holds and the rolls stored with it: the stored count when the held
     * power is of that family, otherwise 0 (a first Yuletide on a haunted Pokemon costs the first step).
     */
    public static int rollsIn(EventFamily family, String heldId, int storedRolls) {
        return of(heldId).filter(held -> held == family).isPresent() ? storedRolls : 0;
    }
}
