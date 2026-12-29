package com.cobbleascend.store;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Smart Box's locks and released Pokemon, and when a player was last here. */
class BoxStoreTest {
    private static final UUID AUTH = UUID.fromString("9d6bb263-d230-42d7-a9d0-ea4710df4bb5");
    private static final long DAY = 86_400_000L;

    @TempDir Path dir;
    private final UUID player = UUID.randomUUID(), friend = UUID.randomUUID(), mon = UUID.randomUUID();
    private long now = 1_800_000_000_000L;
    private ProgressionStore store;

    @BeforeEach void open() {
        var clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return Instant.ofEpochMilli(now); }
        };
        store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), AUTH, new ProgressionStore.Options(
                ProgressionStore.OpenMode.CREATE_IF_ABSENT, StoreConfig.defaults(), clock, RandomGenerator.getDefault(), Faults.NONE));
    }

    @AfterEach void close() { store.close(); }

    private ProgressionStore.Released body(UUID id, String label) {
        return new ProgressionStore.Released(id, player, label, "pidgey", new byte[]{1, 2, 3}, 0);
    }

    @Test void locksSurviveARestartAndFollowTheLastOwner() {
        store.keepPokemon(player, mon, true);
        store.keepPokemon(player, mon, true);
        assertEquals(Map.of(mon, player), store.keptPokemon());
        store.close();
        open();
        store.keepPokemon(friend, mon, true);
        assertEquals(Map.of(mon, friend), store.keptPokemon(), "a lock left by a former owner is taken over");
        store.keepPokemon(friend, mon, false);
        assertEquals(Map.of(), store.keptPokemon());
    }

    @Test void aReleasedPokemonCanBeTakenBackForAWeekByItsOwnerOnly() {
        store.recordReleased(List.of(body(mon, "Pidgey"), body(UUID.randomUUID(), "Rattata")));
        assertEquals(2, store.released(player).size());
        assertEquals(List.of(), store.released(friend));
        assertTrue(store.releasedPokemon(friend, mon).isEmpty());
        now += 7 * DAY - 1;
        assertArrayEquals(new byte[]{1, 2, 3}, store.releasedPokemon(player, mon).orElseThrow().body());
        assertEquals(0, store.purgeReleased());
        now += 1;
        assertTrue(store.releasedPokemon(player, mon).isEmpty());
        assertEquals(List.of(), store.released(player));
        assertEquals(2, store.purgeReleased());
    }

    @Test void itIsHandedOutOnce() {
        store.recordReleased(List.of(body(mon, "Pidgey")));
        assertTrue(store.forgetReleased(mon));
        assertFalse(store.forgetReleased(mon));
    }

    @Test void theWelcomeCardChoiceOutlivesTheVisits() {
        assertTrue(store.lastSeen(player).isEmpty());
        store.seen(player, "{}");
        assertEquals(new ProgressionStore.LastSeen(now, "{}", true), store.lastSeen(player).orElseThrow());
        store.welcomeCard(player, false);
        now += DAY;
        store.seen(player, "x");
        assertEquals(new ProgressionStore.LastSeen(now, "x", false), store.lastSeen(player).orElseThrow());
        store.welcomeCard(friend, false);
        assertFalse(store.lastSeen(friend).orElseThrow().card());
    }

    @Test void theCatchDateIsWhenTheProfileWasRecorded() {
        store.acquire(UUID.randomUUID(), mon, () -> new com.cobbleascend.domain.v1.RankedProgression(RankedRules.defaults()).create(mon, AUTH, com.cobbleascend.domain.Rarity.RARE, com.cobbleascend.domain.v1.Origin.of("wild_capture"), 30, List.of("rock"), new java.util.Random(5)));
        assertEquals(Map.of(mon, now), store.recordedAt(List.of(mon, friend)));
        assertEquals(Map.of(), store.recordedAt(List.of()));
    }

    private ProgressionStore.CustomMove make(UUID author, UUID on, String name) { return store.createCustomMove(UUID.randomUUID(), author, on, name, "{}", "wait(1)", "tackle", 1).orElseThrow(); }

    @Test void theFirstMoveIsFreeAndTheNextTakesAMasterDisc() {
        var other = UUID.randomUUID();
        var made = make(player, mon, "Ember Nova");
        assertEquals(ProgressionStore.FIRST_CUSTOM_MOVE, made.num());
        assertTrue(store.createCustomMove(UUID.randomUUID(), friend, other, "Ember Nova", "{}", "", "", 1).isEmpty(), "the name is taken");
        assertThrows(com.cobbleascend.domain.v1.CraftException.class, () -> make(player, other, "Iron Waltz"));
        assertEquals(1, store.customMoves().size());
        var disc = com.cobbleascend.domain.v1.MaterialId.MASTER_DISC;
        store.grant(UUID.randomUUID(), player, Map.of(disc, 2L), "test");
        var op = UUID.randomUUID();
        store.createCustomMove(op, player, other, "Iron Waltz", "{}", "", "", 1).orElseThrow();
        assertTrue(store.createCustomMove(op, player, other, "Iron Waltz", "{}", "", "", 1).isEmpty(), "a repeat pays nothing");
        assertEquals(1, store.wallet(player).balance(disc));
        assertEquals(new ProgressionStore.CustomMoveCount(2, 1), store.customMoveCount(player));
        assertFalse(store.customMoveTold(player));
        store.tellCustomMove(player);
        store.tellCustomMove(player);
        assertTrue(store.customMoveTold(player));
        // a move let go frees its place, disc or not
        assertTrue(store.dropCustomMove(made.num()));
        assertEquals(ProgressionStore.FIRST_CUSTOM_MOVE + 2, make(player, mon, "Frost Nova").num());
        assertEquals(1, store.wallet(player).balance(disc));
    }

    @Test void aMoveThatMayBeOnATmKeepsItsNameAndPowerForGood() {
        var made = make(player, mon, "Ember Nova");
        assertEquals("Ember Dirge", store.changeCustomMove(made.num(), "Ember Dirge", "{1}", "wait(2)").orElseThrow().name());
        store.customMove(made.num(), ProgressionStore.MoveChange.DISABLE);
        var shared = store.customMove(made.num(), ProgressionStore.MoveChange.SHARE).orElseThrow();
        assertTrue(shared.shared() && shared.locked() && shared.disabled());
        var changed = store.changeCustomMove(made.num(), "Iron Waltz", "{2}", "wait(3)").orElseThrow();
        assertEquals(List.of("Ember Dirge", "{1}", "wait(3)"), List.of(changed.name(), changed.spec(), changed.script()));
        assertFalse(store.dropCustomMove(made.num()));
        var kept = store.customMoves().getFirst();
        assertNull(kept.pokemonId());
        assertEquals(1, store.customMoveCount(player).made(), "it still counts");
        assertTrue(store.customMove(made.num(), ProgressionStore.MoveChange.UNSHARE).orElseThrow().locked());
        assertEquals(1, store.customMove(made.num(), ProgressionStore.MoveChange.LEARN).orElseThrow().learned());
    }

    @Test void anArenaMoveIsFreeAndBecomesTheRealOne() {
        var other = UUID.randomUUID();
        var first = store.saveArenaMove(player, mon, "Ember Nova", "{}", "wait(1)", "tackle").orElseThrow();
        assertEquals(mon, first.pokemonId());
        assertEquals(0, store.customMoveCount(player).made(), "it is no signature move yet");
        assertTrue(store.saveArenaMove(friend, other, "Ember Nova", "{}", "", "").isEmpty(), "the name is taken in The Arena");
        assertTrue(store.createCustomMove(UUID.randomUUID(), friend, other, "Ember Nova", "{}", "", "", 1).isEmpty(), "and outside");
        var changed = store.saveArenaMove(player, mon, "Ember Dirge", "{1}", "wait(2)", "growl").orElseThrow().move();
        assertEquals(List.of(first.move().num(), "Ember Dirge", "{1}", "growl"), List.of(changed.num(), changed.name(), changed.spec(), changed.replaced()));
        store.disableArenaMove(changed.num(), true);
        assertTrue(store.saveArenaMove(player, mon, "Ember Dirge", "{1}", "wait(2)", "growl").orElseThrow().move().disabled(), "a takedown stays");
        var real = make(player, mon, "Ember Dirge");
        assertTrue(real.disabled(), "also when it becomes a real one");
        assertTrue(real.num() > changed.num());
        assertTrue(store.arenaMoves().isEmpty());
        assertTrue(store.saveArenaMove(player, other, "Ember Dirge", "{}", "", "").isEmpty());
        var last = store.saveArenaMove(player, other, "Iron Waltz", "{}", "", "").orElseThrow().move();
        assertTrue(last.num() > real.num(), "numbers are shared");
        assertTrue(store.changeCustomMove(real.num(), "Iron Waltz", "{}", "").isEmpty());
        assertTrue(store.dropArenaMove(last.num()));
        assertFalse(store.dropArenaMove(last.num()));
    }

    @Test void aCharterPaysItsMasterDiscOnce() {
        var disc = com.cobbleascend.domain.v1.MaterialId.MASTER_DISC;
        var op = UUID.randomUUID();
        assertFalse(store.payMasterDisc(op, player, 0));
        assertTrue(store.payMasterDisc(op, player, 100));
        assertFalse(store.payMasterDisc(op, player, 100));
        assertEquals(0, store.wallet(player).balance(disc));
        assertEquals(List.of(1L), store.undeliveredVouchers(player).stream().filter(v -> v.material() == disc).map(Voucher::minted).toList());
        int found = 0;
        for (int i = 0; i < 2000; i++) if (store.payMasterDisc(UUID.nameUUIDFromBytes(("run" + i).getBytes()), friend, 5)) found++;
        assertTrue(found > 55 && found < 155, "" + found);
    }

    @Test void theArenaRemembersTheWayBackAndTheRun() {
        assertTrue(store.arenaPlayer(player).isEmpty());
        assertFalse(store.arenaRun(player, "{}"));                             // never been there
        store.arenaEntered(player, "minecraft:overworld", 1.5, 70, -3.25, 90f);
        assertEquals("", store.arenaPlayer(player).orElseThrow().run());
        assertTrue(store.arenaRun(player, "{\"hearts\":2}"));
        store.arenaEntered(player, "minecraft:the_nether", 8, 40, 9, 0f);
        assertEquals(new ProgressionStore.ArenaPlayer("minecraft:the_nether", 8, 40, 9, 0f, "{\"hearts\":2}"), store.arenaPlayer(player).orElseThrow());
        assertTrue(store.arenaPlayer(friend).isEmpty());
        assertTrue(store.arenaGym(player).isEmpty());
        store.arenaGymName(player, "Bolt House", 5);
        assertEquals(new ProgressionStore.ArenaGym("Bolt House", ""), store.arenaGym(player).orElseThrow());
        store.arenaGym(player, "{\"layout\":2}", 6);
        assertEquals(new ProgressionStore.ArenaGym("Bolt House", "{\"layout\":2}"), store.arenaGym(player).orElseThrow());
        store.arenaGymName(player, "", 7);
        assertEquals("", store.arenaGym(player).orElseThrow().name());
        assertTrue(store.arenaGym(friend).isEmpty());
    }
}
