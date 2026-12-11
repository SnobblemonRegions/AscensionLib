package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class BossIntelTest {
    @Test void aWinWithTheBossGoneKeepsTheBuildAndCountsTheWin() {
        var intel = new BossIntel();
        intel.put("garchomp", new BossIntel.Entry(List.of(new BossIntel.Move("Earthquake", "ground")), "Rough Skin", "Jolly", "", 60, 2, 5L));
        intel.record("garchomp", null, 9L);
        var e = intel.get("garchomp");
        assertEquals(3, e.wins());
        assertEquals(9L, e.seen());
        assertEquals("Rough Skin", e.ability());
        assertEquals(1, e.moves().size());
        intel.record("dragonite", null, 9L);
        assertEquals(1, intel.get("dragonite").wins());
        assertTrue(intel.get("dragonite").moves().isEmpty());
        assertTrue(intel.isDirty());
    }

    @Test void theWorldSaveLoadsBackTheSame() {
        var intel = new BossIntel();
        var entry = new BossIntel.Entry(List.of(new BossIntel.Move("Dragon Claw", "dragon"), new BossIntel.Move("Fire Fang", "fire")),
                "Rough Skin", "Jolly", "Choice Band", 60, 4, 1_796_000_000_000L);
        intel.put("garchomp", entry);
        var loaded = BossIntel.load(intel.save(new net.minecraft.nbt.CompoundTag(), null), null);
        assertEquals(entry, loaded.get("garchomp"));
        assertNull(loaded.get("gible"));
        assertNull(loaded.get(null));
    }
}
