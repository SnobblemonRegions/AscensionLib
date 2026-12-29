package com.cobbleascend.domain.v1;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A stable Imprint position on one Pokemon. Like {@link OrdinarySlot}, the slot ID outlives the Imprint occupying it; never address
 * a slot by list index.
 *
 * <p>{@code pityMisses} counts consecutive rerolls of this slot that missed the top two tiers available at the time. At the catalog's
 * pity threshold the next roll is forced into those top two tiers and the counter resets, so bad luck cannot run on forever.
 */
public record ImprintSlot(String slotId, String imprintId, int tier, int rolledValue, int definitionVersion, int pityMisses) {
    private static final Pattern ID = Pattern.compile("imprint:[0-3]");

    public ImprintSlot {
        Objects.requireNonNull(slotId);
        Objects.requireNonNull(imprintId);
        if (!ID.matcher(slotId).matches()) throw new IllegalArgumentException("Invalid imprint slot ID: " + slotId);
        if (tier < 1 || tier > ImprintDefinition.TIERS) throw new IllegalArgumentException("Tier outside 1-5");
        if (rolledValue < 0 || rolledValue > 100 || definitionVersion < 1 || pityMisses < 0)
            throw new IllegalArgumentException("Invalid imprint roll, definition version or pity counter");
    }

    public static String slotId(int index) { return "imprint:" + index; }

    public int index() { return Integer.parseInt(slotId.substring(slotId.indexOf(':') + 1)); }
}
