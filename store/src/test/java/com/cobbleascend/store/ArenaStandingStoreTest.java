package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.store.ProgressionStore.ArenaStanding;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The ranks of The Arena: a fight is settled once and for both, nights and seasons run once. */
class ArenaStandingStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final ArenaStanding FRESH = new ArenaStanding(100, 0, 0, 100, 1200, 0, 0, 0, 0, false);
    private static final ProgressionStore.DuelRule RULE = (mine, other, won) -> new ArenaStanding(mine.total() + (won ? 20 : -15), 0, 0, 0, 1200, mine.fights() + 1, mine.wins() + (won ? 1 : 0), 5, 5, mine.fights() > 0);

    @TempDir Path dir;
    private final UUID ann = UUID.randomUUID(), ben = UUID.randomUUID(), cat = UUID.randomUUID();
    private ProgressionStore store;

    @BeforeEach void open() {
        store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH,
                new ProgressionStore.Options(ProgressionStore.OpenMode.CREATE_IF_ABSENT, StoreConfig.defaults(), Clock.systemUTC(), RandomGenerator.getDefault(), Faults.NONE));
    }

    @AfterEach void close() { store.close(); }

    private ProgressionStore.Fighter who(UUID id) { return new ProgressionStore.Fighter(id, "P", id == ann ? List.of("pichu", "abra") : List.of("zubat")); }

    private boolean fight(UUID id, UUID winner, UUID loser, int day) { return store.arenaDuel(id, "standard", day, who(winner), who(loser), FRESH, 3, 5, RULE).orElseThrow().counted(); }

    @Test void aFightIsSettledOnceForBothAndSurvivesARestart() {
        var id = UUID.randomUUID();
        assertTrue(fight(id, ann, ben, 1));
        assertTrue(store.arenaDuel(id, "standard", 1, who(ann), who(ben), FRESH, 3, 5, RULE).isEmpty());
        store.close();
        open();
        assertEquals(120, store.arenaStanding("standard", ann).orElseThrow().total());
        assertEquals(85, store.arenaStanding("standard", ben).orElseThrow().total());
        assertTrue(store.arenaStanding("draft", ann).isEmpty());
    }

    @Test void aRuleThatFailsChangesNobody() {
        assertThrows(IllegalStateException.class, () -> store.arenaDuel(UUID.randomUUID(), "standard", 1, who(ann), who(ben), FRESH, 3, 5, (mine, other, won) -> {
            if (!won) throw new IllegalStateException();
            return mine;
        }));
        assertTrue(store.arenaStanding("standard", ann).isEmpty());
        assertEquals(0, store.arenaDuels("standard", ann, ben, 1));
    }

    @Test void onlyThreeFightsADayAgainstTheSamePlayerCount() {
        assertTrue(fight(UUID.randomUUID(), ann, ben, 1));
        assertTrue(fight(UUID.randomUUID(), ben, ann, 1));
        assertTrue(fight(UUID.randomUUID(), ann, ben, 1));
        int before = store.arenaStanding("standard", ann).orElseThrow().total();
        assertFalse(fight(UUID.randomUUID(), ann, ben, 1));
        assertEquals(before, store.arenaStanding("standard", ann).orElseThrow().total());
        assertEquals(3, store.arenaDuels("standard", ben, ann, 1));
        assertTrue(fight(UUID.randomUUID(), ann, cat, 1));
        assertTrue(fight(UUID.randomUUID(), ann, ben, 2));
    }

    @Test void theBoardIsBestFirst() {
        fight(UUID.randomUUID(), ann, ben, 1);
        fight(UUID.randomUUID(), ann, cat, 1);
        fight(UUID.randomUUID(), cat, ben, 1);
        assertEquals(List.of(ann, cat, ben), store.arenaBoard("standard").stream().map(ProgressionStore.Ranked::playerId).toList());
        assertEquals(List.of(1, 2, 3), store.arenaBoard("standard").stream().map(ProgressionStore.Ranked::place).toList());
        fight(UUID.randomUUID(), UUID.randomUUID(), ann, 1);
        assertEquals(3, store.arenaBoard("standard").size(), "one fight gives no rank here");
    }

    @Test void whatIsUsedMostComesFirst() {
        fight(UUID.randomUUID(), ann, ben, 1);
        store.arenaDuel(UUID.randomUUID(), "standard", 1, who(ben), new ProgressionStore.Fighter(ann, "P", List.of("pichu")), FRESH, 3, 5, RULE);
        assertEquals(List.of("pichu", "abra"), store.arenaUsed("standard").get(ann));
        assertEquals(List.of("zubat"), store.arenaUsed("standard").get(ben));
    }

    @Test void everyNightRunsOnce() {
        fight(UUID.randomUUID(), ann, ben, 1);
        fight(UUID.randomUUID(), ann, ben, 1);
        java.util.function.BiFunction<List<ArenaStanding>, Integer, List<ArenaStanding>> less = (all, day) -> all.stream()
                .map(s -> new ArenaStanding(s.total() - 1, 0, 0, 0, 1200, s.fights(), s.wins(), 5, 5, true)).toList();
        assertEquals(0, store.arenaNights(List.of("standard"), 10, less));
        assertEquals(140, store.arenaStanding("standard", ann).orElseThrow().total());
        assertEquals(3, store.arenaNights(List.of("standard"), 13, less));
        assertEquals(0, store.arenaNights(List.of("standard"), 13, less));
        assertEquals(0, store.arenaNights(List.of("standard"), 12, less));
        assertEquals(137, store.arenaStanding("standard", ann).orElseThrow().total());
    }

    @Test void aNewSeasonMovesEverybody() {
        fight(UUID.randomUUID(), ann, ben, 1);
        assertEquals(1, store.arenaSeason());
        assertEquals(2, store.arenaNextSeason(List.of("standard", "draft"), s -> new ArenaStanding(s.total() / 2, 0, 0, 0, 1200, 0, 0, 5, 5, true)));
        assertEquals(2, store.arenaSeason());
        assertEquals(60, store.arenaStanding("standard", ann).orElseThrow().total());
    }
}
