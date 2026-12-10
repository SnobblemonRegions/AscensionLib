package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.CraftException.Reason;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tinsel buys a random Yuletide in the event slot a Haunting uses (CobbleTowers P60, Snobblemas 2026): the store half. */
class YuletideStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final UUID player = UUID.randomUUID();
    private final UUID pokemon = UUID.randomUUID();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore stocked(long tinsel, long essence) {
        var store = ProgressionStore.open(dir.resolve("world").resolve("progression.db"), rules, AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)));
        opened.add(store);
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30,
                List.of("ice"), new Random(5)));
        var grant = new EnumMap<MaterialId, Long>(MaterialId.class);
        if (tinsel > 0) grant.put(MaterialId.TINSEL, tinsel);
        if (essence > 0) grant.put(MaterialId.SPOOKY_ESSENCE, essence);
        if (!grant.isEmpty()) store.grant(UUID.randomUUID(), player, grant, "test");
        return store;
    }

    @Test void aYuletideCostsTenTinselAndIsTheSeededDraw() {
        var store = stocked(100, 0);
        var op = UUID.randomUUID();
        store.haunt(op, player, pokemon, CraftRequest.ANY_REVISION, EventFamily.YULETIDE);
        assertEquals(90, store.wallet(player).balance(MaterialId.TINSEL));
        var record = store.haunting(pokemon).orElseThrow();
        assertEquals(Yuletides.roll(Hauntings.seed(op, pokemon)).id(), record.hauntingId());
        assertEquals(1, record.rolls());
    }

    @Test void reRollsClimbTheTinselLadder() {
        var store = stocked(10 + 30 + 50 + 80 + 80, 0);
        for (int i = 0; i < 5; i++) store.haunt(UUID.randomUUID(), player, pokemon, CraftRequest.ANY_REVISION, EventFamily.YULETIDE);
        assertEquals(0, store.wallet(player).balance(MaterialId.TINSEL));
        assertEquals(5, store.haunting(pokemon).orElseThrow().rolls());
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.haunt(UUID.randomUUID(), player, pokemon, CraftRequest.ANY_REVISION, EventFamily.YULETIDE)).reason());
    }

    @Test void aYuletideReplacesAHauntingAndStartsAtTheFirstStepWithoutTouchingSpookyEssence() {
        var store = stocked(10, 1 + 3 + 5);
        for (int i = 0; i < 3; i++) store.haunt(UUID.randomUUID(), player, pokemon, CraftRequest.ANY_REVISION);
        assertEquals(EventFamily.HAUNTING, EventFamily.of(store.haunting(pokemon).orElseThrow().hauntingId()).orElseThrow());
        store.haunt(UUID.randomUUID(), player, pokemon, CraftRequest.ANY_REVISION, EventFamily.YULETIDE);
        var record = store.haunting(pokemon).orElseThrow();
        assertEquals(EventFamily.YULETIDE, EventFamily.of(record.hauntingId()).orElseThrow(), "one slot: the Haunting is gone");
        assertEquals(1, record.rolls(), "the Yuletide ladder starts again");
        assertEquals(0, store.wallet(player).balance(MaterialId.TINSEL), "10 Tinsel, the first step");
        assertEquals(0, store.wallet(player).balance(MaterialId.SPOOKY_ESSENCE));
        assertEquals(1, store.hauntedPokemon().size());
    }

    @Test void spookyEssenceNeverPaysForAYuletide() {
        var store = stocked(0, 100);
        assertEquals(Reason.INSUFFICIENT_FUNDS, assertThrows(CraftException.class,
                () -> store.haunt(UUID.randomUUID(), player, pokemon, CraftRequest.ANY_REVISION, EventFamily.YULETIDE)).reason());
        assertTrue(store.haunting(pokemon).isEmpty());
        assertEquals(100, store.wallet(player).balance(MaterialId.SPOOKY_ESSENCE));
    }

    @Test void aReplayedYuletideOperationChargesOnce() {
        var store = stocked(100, 0);
        var op = UUID.randomUUID();
        long revision = store.wallet(player).revision();
        store.haunt(op, player, pokemon, revision, EventFamily.YULETIDE);
        var again = store.haunt(op, player, pokemon, revision, EventFamily.YULETIDE);
        assertTrue(again.replayed());
        assertEquals(90, store.wallet(player).balance(MaterialId.TINSEL));
    }
}
