package com.ascensionlib.season;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.store.ProgressionStore;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeasonPlacesTest {
    private static final UUID ANN = new UUID(1, 1), BEN = new UUID(2, 2);
    @TempDir Path dir;

    private ProgressionStore open() { return ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), new UUID(5, 5)); }

    @Test void eachIsToldOncePerPlayerAlsoAfterARestart() {
        try (var store = open()) {
            assertEquals(List.of("place.enter"), SeasonPlaces.note(store, ANN, "meridian_gate", false));
            assertEquals(List.of(), SeasonPlaces.note(store, ANN, "meridian_gate", false));
            assertEquals(List.of("place.done"), SeasonPlaces.note(store, ANN, "meridian_gate", true));
        }
        try (var store = open()) {
            assertEquals(List.of(), SeasonPlaces.note(store, ANN, "meridian_gate", true));
            assertEquals(List.of(), SeasonPlaces.note(store, ANN, "meridian_gate", false), "entering again does not undo it");
            assertEquals(List.of("place.enter", "place.done"), SeasonPlaces.note(store, BEN, "meridian_gate", true));
            assertEquals("[{\"id\":\"meridian_gate\",\"entered\":true,\"done\":true},{\"id\":\"other\",\"entered\":false,\"done\":false}]",
                    SeasonPlaces.rows(store, ANN, List.of("meridian_gate", "other")).toString());
            store.resetSeasonPlayer(ANN);
            assertEquals(List.of("place.enter"), SeasonPlaces.note(store, ANN, "meridian_gate", false));
        }
    }

    @Test void nonsenseIsNotSavedAndNoPlaceMeansNoRow() {
        try (var store = open()) {
            for (var id : new String[] {null, "", "Gate", "a b", "x".repeat(41)}) assertEquals(List.of(), SeasonPlaces.note(store, ANN, id, true));
            assertNull(SeasonPlaces.view(store, ANN), "nothing is registered until a place is built");
        }
    }
}
