package com.cobbleascend.domain.v1;

/** The crafting items one action takes. */
public record CharterCost(String item, int count) {
    public CharterCost {
        if (item == null || item.isBlank() || count < 1) throw new IllegalArgumentException("A cost needs an item and a count");
    }
}
