package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A trophy is won once, and owed until it has been handed over. */
class TrophyStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final String TROPHY = "regigigas_trophy";

    @TempDir Path dir;
    private final UUID player = UUID.randomUUID(), friend = UUID.randomUUID();
    private ProgressionStore store;

    @BeforeEach void open() { store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH); }
    @AfterEach void close() { store.close(); }

    @Test void itIsWonOnlyTheFirstTime() {
        assertEquals(List.of(), store.owedTrophies(player));
        assertTrue(store.winTrophy(player, TROPHY));
        assertFalse(store.winTrophy(player, TROPHY));
        assertEquals(List.of(TROPHY), store.owedTrophies(player));
        assertEquals(List.of(), store.owedTrophies(friend));
        store.trophyDelivered(player, TROPHY);
        assertEquals(List.of(), store.owedTrophies(player));
        assertFalse(store.winTrophy(player, TROPHY), "a second win gives no second trophy");
        assertEquals(List.of(), store.owedTrophies(player));
        assertTrue(store.winTrophy(friend, TROPHY), "everybody wins their own");
    }

    @Test void itStaysOwedThroughARestart() {
        store.winTrophy(player, TROPHY);
        store.close();
        open();
        assertEquals(List.of(TROPHY), store.owedTrophies(player));
    }

    @Test void onePickedUpIsOwedAgain() {
        store.winTrophy(player, TROPHY);
        store.trophyDelivered(player, TROPHY);
        store.oweTrophy(player, TROPHY);
        store.oweTrophy(player, TROPHY);
        assertEquals(List.of(TROPHY), store.owedTrophies(player), "owed once, however often it is asked");
        store.oweTrophy(friend, TROPHY);
        assertEquals(List.of(TROPHY), store.owedTrophies(friend), "an operator's replacement can be owed without a win");
    }
}
