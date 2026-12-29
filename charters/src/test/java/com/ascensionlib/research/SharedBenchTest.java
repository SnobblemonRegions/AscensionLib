package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A Bench shows every study started at it in turn (the facility has few Benches and a standard study lasts hours), and a world saved before that still loads. */
class SharedBenchTest {
    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theCapsuleTurnsThroughItsStudiesAndNeverPastTheLast() {
        assertEquals(0, ResearchBench.turn(123_456, 0));
        assertEquals(0, ResearchBench.turn(123_456, 1));
        for (int count = 2; count <= 7; count++) {
            var seen = new java.util.HashSet<Integer>();
            for (long now = 0; now < ResearchBench.TURN_MILLIS * count * 2; now += 500) {
                int shown = ResearchBench.turn(now, count);
                assertTrue(shown >= 0 && shown < count);
                seen.add(shown);
            }
            assertEquals(count, seen.size(), "every study gets its turn with " + count);
        }
        assertEquals(1, ResearchBench.turn(ResearchBench.TURN_MILLIS, 3));
        assertEquals(1, ResearchBench.turn(ResearchBench.TURN_MILLIS * 2 - 1, 3));
    }

    private static BenchSites.Site bench(BenchSites sites) {
        return sites.add(Level.OVERWORLD, new BlockPos(1, 64, 2), new UUID(0, 0), "", 90f);
    }

    @Test
    void severalStudiesShareOneBenchAndEachPlayerHasOne() {
        var sites = new BenchSites();
        var site = bench(sites);
        var alex = UUID.randomUUID();
        var sam = UUID.randomUUID();
        sites.occupy(site, alex, UUID.randomUUID(), ItemStack.EMPTY);
        sites.occupy(site, sam, UUID.randomUUID(), ItemStack.EMPTY);
        assertEquals(2, site.occupants().size());
        var second = UUID.randomUUID();
        sites.occupy(site, alex, second, ItemStack.EMPTY);                    // a player's new study replaces their old one
        assertEquals(2, site.occupants().size());
        assertEquals(second, site.occupantOf(alex).pokemon());
        assertSame(site, sites.occupiedBy(sam));
        assertTrue(sites.vacate(site, sam));
        assertFalse(sites.vacate(site, sam));
        assertNull(sites.occupiedBy(sam));
        assertTrue(sites.vacateIf(site, o -> o.player().equals(alex)));
        assertTrue(site.occupants().isEmpty());
    }

    private static void assertSame(Object a, Object b) { org.junit.jupiter.api.Assertions.assertSame(a, b); }

    @Test
    void occupantsSurviveASaveAndAnOldWorldLoadsItsSingleOccupant() {
        var sites = new BenchSites();
        var site = bench(sites);
        var alex = UUID.randomUUID();
        var sam = UUID.randomUUID();
        var alexMon = UUID.randomUUID();
        sites.occupy(site, alex, alexMon, ItemStack.EMPTY);
        sites.occupy(site, sam, UUID.randomUUID(), ItemStack.EMPTY);
        var back = BenchSites.load(sites.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        var loaded = back.at(Level.OVERWORLD, new BlockPos(1, 64, 2));
        assertNotNull(loaded);
        assertEquals(2, loaded.occupants().size());
        assertEquals(alexMon, loaded.occupantOf(alex).pokemon());
        assertTrue(loaded.landmark());

        // the 1.18.0 format: one occupant with its keys on the Bench itself
        var old = sites.save(new CompoundTag(), RegistryAccess.EMPTY);
        var entry = old.getList("benches", Tag.TAG_COMPOUND).getCompound(0);
        entry.remove("occupants");
        entry.putUUID("occupant", alex);
        entry.putUUID("occupant_pokemon", alexMon);
        var legacy = BenchSites.load(old, RegistryAccess.EMPTY).at(Level.OVERWORLD, new BlockPos(1, 64, 2));
        assertEquals(1, legacy.occupants().size());
        assertEquals(alexMon, legacy.occupantOf(alex).pokemon());
    }
}
