package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.store.StoreException.Code;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Reclaimer and the Wager Altar in the store (docs/RECLAIMER-AND-ALTAR.md, step 2): each pays once, and a play never takes a stake without its prize. */
class ReclaimAltarStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");

    @TempDir Path dir;
    private final RankedRules rules = RankedRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final List<ProgressionStore> opened = new ArrayList<>();
    private final ResearchStoreTest.HandClock clock = new ResearchStoreTest.HandClock();
    private final UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();

    @AfterEach void close() {
        for (var store : opened) try { store.close(); } catch (RuntimeException ignored) { }
    }

    private ProgressionStore open() { return open(Faults.NONE); }

    private ProgressionStore open(Faults faults) {
        var store = ProgressionStore.open(dir.resolve("progression.db"), rules, AUTH,
                ProgressionStore.Options.defaults().withRandom(new Random(1)).withClock(clock).withFaults(faults));
        opened.add(store);
        return store;
    }

    private UUID profiled(ProgressionStore store, Rarity rarity) {
        var pokemon = UUID.randomUUID();
        store.acquire(UUID.randomUUID(), pokemon, () -> progression.create(pokemon, AUTH, rarity, Origin.of("wild_capture"), 30, List.of("dragon"),
                new Random(5)));
        return pokemon;
    }

    private long dust(ProgressionStore store, UUID player) { return store.wallet(player).balance(MaterialId.RESONANCE_DUST); }

    /** The first operation id (of a fixed sequence) whose play of this tier lands on an outcome the test needs. */
    private UUID playWhere(UUID player, WagerAltar.Tier tier, boolean cd, Predicate<WagerAltar.Outcome> wanted) {
        for (int i = 0; i < 100_000; i++) {
            var op = UUID.nameUUIDFromBytes(("play|" + i).getBytes(StandardCharsets.UTF_8));
            if (wanted.test(ProgressionStore.altarOutcome(op, player, tier, cd))) return op;
        }
        throw new AssertionError("no such play in the sequence");
    }

    private static boolean pays(WagerAltar.Outcome o, WagerAltar.Kind kind) { return o.prizes().stream().anyMatch(p -> p.kind() == kind); }

    // ---- the Reclaimer ---------------------------------------------------------------------------------------------------------------------

    @Test void aReclaimPaysByRarityExactlyOnceAndOnlyToOnePlayer() {
        var store = open();
        var epic = profiled(store, Rarity.EPIC);
        assertEquals(110, store.reclaimQuote(alice, epic).dust());
        var first = store.reclaim(alice, epic);
        assertFalse(first.replayed());
        assertEquals(110, dust(store, alice));
        assertTrue(store.reclaim(alice, epic).replayed(), "a retry after a crash replays the payment");
        assertEquals(110, dust(store, alice));
        assertEquals(Code.OPERATION_REUSED, assertThrows(StoreException.class, () -> store.reclaim(bob, epic)).code(),
                "a Pokemon reclaimed but not removed cannot be traded on and reclaimed again");
        assertEquals(0, dust(store, bob));
        assertEquals(1, store.reclaimQuote(alice, profiled(store, Rarity.COMMON)).reclaimedToday());
        assertTrue(store.profile(epic).isPresent(), "the profile stays, as a released Pokemon's does");
    }

    @Test void aPokemonWithoutAProfilePaysTheCommonRate() {
        var store = open();
        var bare = UUID.randomUUID();
        assertEquals(Rarity.COMMON, store.reclaimQuote(alice, bare).rarity());
        store.reclaim(alice, bare);
        assertEquals(3, dust(store, alice));
    }

    @Test void theTwentyFirstReclaimOfADayPaysAQuarterAndTheNextDayIsFullAgain() {
        var store = open();
        for (int i = 0; i < Reclaimer.FULL_PER_DAY; i++) store.reclaim(alice, profiled(store, Rarity.EPIC));
        assertEquals(20 * 110, dust(store, alice));
        var late = profiled(store, Rarity.EPIC);
        assertEquals(27, store.reclaimQuote(alice, late).dust());
        store.reclaim(alice, late);
        assertEquals(20 * 110 + 27, dust(store, alice));
        clock.advance(86_400_000L);
        store.reclaim(alice, profiled(store, Rarity.EPIC));
        assertEquals(20 * 110 + 27 + 110, dust(store, alice));
    }

    // ---- the Wager Altar -------------------------------------------------------------------------------------------------------------------

    @Test void aLosingPlayTakesTheStakeAndPaysNothing() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_500L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, true, o -> o.prizeClass() == WagerAltar.PrizeClass.NOTHING);
        store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION);
        assertEquals(500, dust(store, alice));
        assertTrue(store.undeliveredAltarPrizes(alice).isEmpty());
    }

    @Test void aWalletPrizeIsCreditedWithTheStakeInOneStep() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_000L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, true, o -> pays(o, WagerAltar.Kind.MATERIAL));
        long won = ProgressionStore.altarOutcome(op, alice, WagerAltar.Tier.BRONZE, true).prizes().get(0).amount();
        store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION);
        assertTrue(won >= 500 && won <= 3_000, "a small wish's dust: " + won);
        assertEquals(won, dust(store, alice), "the stake out and the small wish's dust back, in one step");
        assertTrue(store.undeliveredAltarPrizes(alice).isEmpty());
    }

    @Test void aTicketAndCobbleDollarsWaitUndeliveredUntilMarkedAndAReplayAddsNothing() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_000L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, true, o -> o.prizeClass() == WagerAltar.PrizeClass.JACKPOT && pays(o, WagerAltar.Kind.CAPTURE_TICKET));
        var outcome = ProgressionStore.altarOutcome(op, alice, WagerAltar.Tier.BRONZE, true);
        store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION);
        assertTrue(store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION).replayed());
        assertEquals(0, dust(store, alice), "a replay takes no second stake");
        var waiting = store.undeliveredAltarPrizes(alice);
        assertEquals(2, waiting.size(), "the jackpot's ticket and its CobbleDollars");
        assertEquals(WagerAltar.Kind.CAPTURE_TICKET, waiting.get(0).kind());
        assertEquals(Rarity.EPIC, waiting.get(0).floor());
        assertEquals(WagerAltar.Kind.COBBLEDOLLARS, waiting.get(1).kind());
        assertEquals(outcome.prizes().get(1).cobbleDollars(), waiting.get(1).amount());
        store.markAltarPrizeDelivered(op, 0);
        store.markAltarPrizeDelivered(op, 0);
        assertEquals(1, store.undeliveredAltarPrizes(alice).size());
        store.markAltarPrizeDelivered(op, 1);
        assertTrue(store.undeliveredAltarPrizes(alice).isEmpty());
        assertTrue(store.undeliveredAltarPrizes(bob).isEmpty());
    }

    @Test void withoutCobbleDollarsNoCobbleDollarsAreOwed() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_000L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, false, o -> o.prizeClass() == WagerAltar.PrizeClass.JACKPOT && pays(o, WagerAltar.Kind.CAPTURE_TICKET));
        store.playAltar(op, alice, WagerAltar.Tier.BRONZE, false, CraftRequest.ANY_REVISION);
        var waiting = store.undeliveredAltarPrizes(alice);
        assertEquals(1, waiting.size());
        assertEquals(WagerAltar.Kind.CAPTURE_TICKET, waiting.get(0).kind());
    }

    @Test void aStakeThePlayerCannotPayOrAStaleWalletChangesNothing() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 1_999L), "t");
        assertThrows(CraftException.class, () -> store.playAltar(UUID.randomUUID(), alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION));
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 1L), "t");
        long revision = store.wallet(alice).revision();
        assertEquals(Code.STALE_WALLET, assertThrows(StoreException.class,
                () -> store.playAltar(UUID.randomUUID(), alice, WagerAltar.Tier.BRONZE, true, revision - 1)).code());
        assertThrows(CraftException.class, () -> store.playAltar(UUID.randomUUID(), alice, WagerAltar.Tier.SILVER, true, revision),
                "Silver also needs facets");
        assertEquals(2_000, dust(store, alice));
        assertTrue(store.undeliveredAltarPrizes(alice).isEmpty());
    }

    @Test void aCrashBeforeTheCommitTakesNoStakeAndAfterItReplays() {
        var crash = new ProgressionStoreTest.CrashAt();
        var store = open(crash);
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_000L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, true, o -> o.prizeClass() == WagerAltar.PrizeClass.BIG && pays(o, WagerAltar.Kind.CAPTURE_TICKET));
        for (var point : List.of(Faults.Point.AFTER_VALIDATION, Faults.Point.BEFORE_COMMIT)) {
            crash.armed = point;
            assertThrows(ProgressionStoreTest.SimulatedCrash.class, () -> store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION));
            assertEquals(2_000, dust(store, alice), point.name());
            assertTrue(store.undeliveredAltarPrizes(alice).isEmpty(), point.name());
        }
        crash.armed = Faults.Point.AFTER_COMMIT;
        assertThrows(ProgressionStoreTest.SimulatedCrash.class, () -> store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION));
        crash.armed = null;
        assertTrue(store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION).replayed());
        assertEquals(0, dust(store, alice));
        assertEquals(1, store.undeliveredAltarPrizes(alice).size(), "the Rare ticket waits, once");
    }

    @Test void anItemPrizeWaitsUndeliveredWithItsItemAndCount() {
        var store = open();
        store.grant(UUID.randomUUID(), alice, Map.of(MaterialId.RESONANCE_DUST, 2_000L), "t");
        var op = playWhere(alice, WagerAltar.Tier.BRONZE, true, o -> pays(o, WagerAltar.Kind.ITEM));
        var prize = ProgressionStore.altarOutcome(op, alice, WagerAltar.Tier.BRONZE, true).prizes().get(0);
        store.playAltar(op, alice, WagerAltar.Tier.BRONZE, true, CraftRequest.ANY_REVISION);
        var waiting = store.undeliveredAltarPrizes(alice);
        assertEquals(1, waiting.size());
        assertEquals(WagerAltar.Kind.ITEM, waiting.get(0).kind());
        assertEquals(prize.item(), waiting.get(0).item());
        assertEquals(prize.amount(), waiting.get(0).amount());
        assertEquals(null, waiting.get(0).floor(), "an item prize names no ticket floor");
    }
}
