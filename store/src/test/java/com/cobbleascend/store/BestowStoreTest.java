package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.store.StoreException.Code;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Regigigas gives one Pokemon of each player a Unique: the store half. */
class BestowStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final String WILL = "colossal_will";

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final UUID player = UUID.randomUUID(), friend = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
    private ProgressionStore store;

    @BeforeEach void open() {
        store = ProgressionStore.open(dir.resolve("progression.db"), rules, AUTH);
        for (var id : List.of(a, b)) if (store.profile(id).isEmpty()) store.acquire(UUID.randomUUID(), id, () -> progression.create(id, AUTH, Rarity.RARE, Origin.of("wild_capture"), 30, List.of("rock"), new Random(5)));
    }

    @AfterEach void close() { store.close(); }

    private Outcome give(UUID op, UUID to, UUID pokemon) { return store.bestow(op, to, pokemon, WILL, revision(pokemon)); }
    private long revision(UUID pokemon) { return store.profile(pokemon).orElseThrow().revision(); }
    private String unique(UUID pokemon) { return Optional.ofNullable(store.profile(pokemon).orElseThrow().unique()).map(UniqueInstance::uniqueId).orElse(""); }
    private static Code codeOf(Runnable action) { return assertThrows(StoreException.class, action::run).code(); }

    @Test void aGiftIsMadeOnceAndSurvivesARestart() {
        var op = UUID.randomUUID();
        long before = revision(a);
        assertFalse(store.hasBestowed(op));
        store.bestow(op, player, a, WILL, before);
        assertTrue(store.bestow(op, player, a, WILL, before).replayed());
        assertEquals(Code.OPERATION_REUSED, codeOf(() -> give(op, player, b)));
        store.close();
        open();
        assertTrue(store.hasBestowed(op));
        assertEquals(WILL, unique(a));
        assertEquals("", unique(b));
        assertEquals(Optional.of(a), store.chosenPokemon(player));
        assertTrue(store.worksFor(a, player));
        assertFalse(store.worksFor(a, friend), "it sleeps for anybody else");
    }

    @Test void theNextGiftMovesThePower() {
        give(UUID.randomUUID(), player, a);
        give(UUID.randomUUID(), player, b);
        assertEquals("", unique(a));
        assertEquals(WILL, unique(b));
        assertFalse(store.worksFor(a, player));
        assertTrue(store.worksFor(b, player));
        assertEquals(Code.REQUEST_REFUSED, codeOf(() -> give(UUID.randomUUID(), player, b)), "it holds it already");
    }

    @Test void aStaleOrRefusedGiftChangesNothing() {
        give(UUID.randomUUID(), player, a);
        assertEquals(Code.STALE_PROFILE, codeOf(() -> store.bestow(UUID.randomUUID(), player, b, WILL, 99)));
        assertEquals(WILL, unique(a));
        assertEquals(Optional.of(a), store.chosenPokemon(player));
    }

    @Test void aTradedPokemonCanBeWokenByItsNewOwnersOwnGift() {
        give(UUID.randomUUID(), player, a);
        give(UUID.randomUUID(), friend, a);
        assertTrue(store.worksFor(a, friend));
        give(UUID.randomUUID(), player, b);
        assertEquals(WILL, unique(a), "the first player's next choice does not take it from the friend");
        assertTrue(store.worksFor(a, friend));
        assertTrue(store.worksFor(b, player));
    }

    @Test void aPrismCannotTurnItIntoAnotherUnique() {
        give(UUID.randomUUID(), player, a);
        assertThrows(CraftException.class, () -> progression.respecUnique(store.profile(a).orElseThrow(), "ashen_heart", UUID.randomUUID()));
    }
}
