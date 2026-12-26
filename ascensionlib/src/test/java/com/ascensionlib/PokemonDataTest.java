package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class PokemonDataTest {
    @Test void theTagTheNetworkThreadMayBeReadingStaysAsItWas() {
        var old = new CompoundTag();
        old.putString("kept", "yes");
        var inner = new CompoundTag();
        inner.putInt("gained", 1);
        old.put("growth", inner);

        var now = PokemonData.changed(old, data -> { data.putString("new", "x"); data.getCompound("growth").putInt("gained", 2); data.remove("kept"); });

        assertEquals(2, old.size());
        assertEquals(1, old.getCompound("growth").getInt("gained"));
        assertEquals(2, now.getCompound("growth").getInt("gained"));
        assertFalse(now.contains("kept"));
        assertTrue(now.contains("new"));
    }
}
