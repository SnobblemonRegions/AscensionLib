package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.*;
import com.cobbleascend.domain.v1.ProfessorRequests.Period;
import com.cobbleascend.domain.v1.ProfessorRequests.SpeciesInfo;
import com.cobbleascend.store.ProgressionStore.TurnIn;
import com.cobbleascend.store.StoreException.Code;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Professor's Requests in the store (docs/PROFESSOR-REQUESTS.md): a board kept per period, each Pokemon counted once, a filled request paid once. */
class ProfessorStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final ResearchFamilies.Catalog CATALOG = ResearchFamilies.fromPreEvolutions(Map.of(
            "gible", "", "gabite", "gible", "garchomp", "gabite", "voltorb", "", "electrode", "voltorb"));
    private static final List<SpeciesInfo> POOL = List.of(new SpeciesInfo("gible", "gible", List.of("dragon", "ground"), 0),
            new SpeciesInfo("gabite", "gible", List.of("dragon", "ground"), 1), new SpeciesInfo("voltorb", "voltorb", List.of("electric"), 0));
    private static final long DAY = 86_400_000L;

    @TempDir Path dir;
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final ResearchStoreTest.HandClock clock = new ResearchStoreTest.HandClock();
    private final UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open() {
        var store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock));
        opened.add(store);
        return store;
    }

    private static long dust(ProgressionStore store, UUID player) { return store.wallet(player).balance(MaterialId.RESONANCE_DUST); }

    private static ProgressionStore.BoardSlot slot(List<ProgressionStore.BoardSlot> board, Period period, int slot) {
        return board.stream().filter(s -> s.period() == period && s.slot() == slot).findFirst().orElseThrow();
    }

    private static List<TurnIn> pokemon(int n, boolean own) {
        var out = new ArrayList<TurnIn>();
        for (int i = 0; i < n; i++) out.add(new TurnIn(UUID.randomUUID(), "gible", own));
        return out;
    }

    @Test void theBoardIsPostedOncePerPeriodAndKept() {
        var store = open();
        var board = store.professorBoard(alice, POOL);
        assertEquals(ProfessorRequests.dailySlots(0) + 1, board.size());
        assertEquals(board, store.professorBoard(alice, POOL), "the same board when looked at again");
        assertEquals(board, store.professorBoard(alice, List.of(POOL.get(2))), "a changed pool never rewrites a posted request");
        assertNotEquals(board, store.professorBoard(bob, POOL), "each player has a board of their own");
        for (var s : board) assertTrue(s.request().tier().ordinal() <= ProfessorRequests.maxTier(0).ordinal(), "a new player is offered nothing past " +
                ProfessorRequests.maxTier(0));
        clock.advance(DAY);
        var tomorrow = store.professorBoard(alice, POOL);
        assertNotEquals(slot(board, Period.DAILY, 0).periodNumber(), slot(tomorrow, Period.DAILY, 0).periodNumber());
    }

    @Test void aPostedRequestReplacesAnUntouchedSlotOnly() {
        var store = open();
        store.professorBoard(alice, POOL);
        var wanted = new ProfessorRequests.Request(2, "gible", "", "", 0, "", false, "", com.cobbleascend.domain.Rarity.COMMON, 2);
        store.postProfessorRequest(alice, Period.DAILY, 0, wanted, false);
        assertEquals(wanted, slot(store.professorBoard(alice, POOL), Period.DAILY, 0).request());
        store.postProfessorRequest(bob, Period.DAILY, 1, wanted, false);
        assertEquals(wanted, slot(store.professorBoard(bob, POOL), Period.DAILY, 1).request(), "posted before the board was ever looked at");
        store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 0, pokemon(1, true), CATALOG);
        var refused = assertThrows(StoreException.class, () -> store.postProfessorRequest(alice, Period.DAILY, 0, wanted, false));
        assertEquals(Code.REQUEST_REFUSED, refused.code());
        store.postProfessorRequest(alice, Period.DAILY, 0, wanted, true);
        var fresh = slot(store.professorBoard(alice, POOL), Period.DAILY, 0);
        assertEquals(0, fresh.handedIn(), "a reset wipes the progress");
        assertFalse(fresh.filled());
    }

    @Test void fillingARequestPaysOnceAndRaisesStanding() {
        var store = open();
        var first = slot(store.professorBoard(alice, POOL), Period.DAILY, 0);
        int n = first.request().count();
        var op = UUID.randomUUID();
        var turnIn = pokemon(n, true);
        var outcome = store.turnInProfessorRequest(op, alice, Period.DAILY, 0, turnIn, CATALOG);
        assertFalse(outcome.replayed());
        var filled = slot(store.professorBoard(alice, POOL), Period.DAILY, 0);
        assertTrue(filled.filled());
        var reward = ProgressionStore.professorReward(op, alice, filled);
        assertEquals(reward.dust(), dust(store, alice));
        assertEquals(reward.research(), store.researchLedger(alice).pointsOf(CATALOG, "gible"));
        assertEquals(ProfessorRequests.standing(first.request(), Period.DAILY), store.professorStanding(alice).points());
        assertEquals(1, store.professorStanding(alice).filled());
        assertEquals(reward.candies().size() + reward.tickets().size(), store.undeliveredProfessorRewards(alice).size());

        assertTrue(store.turnInProfessorRequest(op, alice, Period.DAILY, 0, turnIn, CATALOG).replayed(), "a retry replays");
        assertEquals(reward.dust(), dust(store, alice), "and pays nothing more");
        var again = assertThrows(StoreException.class, () -> store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 0, pokemon(1, true), CATALOG));
        assertEquals(Code.REQUEST_REFUSED, again.code());
    }

    @Test void aPokemonCountsOnceEverForAnyone() {
        var store = open();
        var used = new TurnIn(UUID.randomUUID(), "voltorb", true);
        store.professorBoard(alice, POOL);
        store.professorBoard(bob, POOL);
        store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0, List.of(used), CATALOG);
        var refused = assertThrows(StoreException.class, () -> store.turnInProfessorRequest(UUID.randomUUID(), bob, Period.WEEKLY, 0,
                List.of(new TurnIn(used.pokemonId(), "voltorb", false)), CATALOG));
        assertEquals(Code.REQUEST_REFUSED, refused.code());
        var twice = assertThrows(StoreException.class, () -> store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0,
                List.of(new TurnIn(UUID.fromString("00000000-0000-0000-0000-000000000001"), "gible", true),
                        new TurnIn(UUID.fromString("00000000-0000-0000-0000-000000000001"), "gible", true)), CATALOG));
        assertEquals(Code.REQUEST_REFUSED, twice.code());
    }

    @Test void aWeeklyRequestFillsOverSeveralTurnInsAndTradedPokemonPayHalf() {
        var store = open();
        var weekly = slot(store.professorBoard(alice, POOL), Period.WEEKLY, 0);
        int n = weekly.request().count();
        assertTrue(n >= 3);
        assertEquals(Code.REQUEST_REFUSED, assertThrows(StoreException.class,
                () -> store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0, pokemon(n + 1, true), CATALOG)).code());
        store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0, pokemon(1, false), CATALOG);
        assertEquals(0, dust(store, alice), "nothing is paid before the request fills");
        var op = UUID.randomUUID();
        store.turnInProfessorRequest(op, alice, Period.WEEKLY, 0, pokemon(n - 1, true), CATALOG);
        var filled = slot(store.professorBoard(alice, POOL), Period.WEEKLY, 0);
        assertEquals(n - 1, filled.own());
        assertEquals(1, filled.traded());
        var reward = ProgressionStore.professorReward(op, alice, filled);
        long full = ProfessorRequests.preview(filled.request().tier(), Period.WEEKLY).dust();
        assertEquals(full * (2L * (n - 1) + 1) / (2L * n), reward.dust());
        assertEquals(reward.dust(), dust(store, alice));
    }

    @Test void aRerollCostsDoublingDustAndOnlyForAnUntouchedRequest() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 1_000L), "t");
        var before = slot(store.professorBoard(alice, POOL), Period.DAILY, 1);
        store.rerollProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 1, POOL, CraftRequest.ANY_REVISION);
        assertEquals(900, dust(store, alice));
        var between = slot(store.professorBoard(alice, POOL), Period.DAILY, 1);
        assertNotEquals(before.request(), between.request());
        store.rerollProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 1, POOL, CraftRequest.ANY_REVISION);
        assertEquals(700, dust(store, alice));
        var after = slot(store.professorBoard(alice, POOL), Period.DAILY, 1);
        assertEquals(2, after.reroll());
        assertEquals(2, store.professorRerolls(alice, Period.DAILY));
        assertNotEquals(between.request(), after.request());          // it may come back round to the first one, never stay the same

        store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0, pokemon(1, true), CATALOG);
        assertEquals(Code.REQUEST_REFUSED, assertThrows(StoreException.class,
                () -> store.rerollProfessorRequest(UUID.randomUUID(), alice, Period.WEEKLY, 0, POOL, CraftRequest.ANY_REVISION)).code());
        assertEquals(700, dust(store, alice), "a refused reroll takes nothing");
        long revision = store.wallet(alice).revision();
        assertEquals(Code.STALE_WALLET, assertThrows(StoreException.class,
                () -> store.rerollProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 2, POOL, revision - 1)).code());
    }

    @Test void aPaidRerollNeverHandsBackTheRequestItReplaces() {
        var store = open();
        for (int i = 0; i < 100; i++) {                 // fixed players: with three species several of them draw the same request again by chance
            var player = new UUID(7, i);
            store.grant(UUID.randomUUID(), player, Map.of(MaterialId.RESONANCE_DUST, 1_000L), "t");
            var before = slot(store.professorBoard(player, POOL), Period.DAILY, 1);
            store.rerollProfessorRequest(UUID.randomUUID(), player, Period.DAILY, 1, POOL, CraftRequest.ANY_REVISION);
            assertNotEquals(before.request(), slot(store.professorBoard(player, POOL), Period.DAILY, 1).request(), "player " + i);
        }
    }

    @Test void itemRewardsWaitUntilDelivered() {
        var store = open();
        var first = slot(store.professorBoard(alice, POOL), Period.DAILY, 0);
        store.turnInProfessorRequest(UUID.randomUUID(), alice, Period.DAILY, 0, pokemon(first.request().count(), true), CATALOG);
        var waiting = store.undeliveredProfessorRewards(alice);
        assertFalse(waiting.isEmpty(), "an Easy request still pays candies");
        for (var r : waiting) store.markProfessorRewardDelivered(r.operationId(), r.index());
        assertTrue(store.undeliveredProfessorRewards(alice).isEmpty());
    }

    @Test void aHigherRankAddsADailySlot() {
        var store = open();
        // standing comes only from filled requests; fill weekly and daily requests over many days until rank 4
        int days = 0;
        while (store.professorStanding(alice).rank() < 4 && days++ < 400) {
            for (var s : store.professorBoard(alice, POOL))
                if (!s.filled()) store.turnInProfessorRequest(UUID.randomUUID(), alice, s.period(), s.slot(), pokemon(s.remaining(), true), CATALOG);
            clock.advance(DAY);
        }
        assertEquals(4, store.professorStanding(alice).rank());
        assertEquals(ProfessorRequests.dailySlots(4) + 1, store.professorBoard(alice, POOL).size());
    }
}
