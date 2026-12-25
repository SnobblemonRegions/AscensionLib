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

    @Test void aSignatureMoveIsOnePerPokemonAndItsNameIsUnique() {
        var other = UUID.randomUUID();
        var made = store.saveSignature(mon, player, "Ember Nova", "{}", "wait(1)", "tackle").orElseThrow();
        assertEquals(ProgressionStore.FIRST_SIGNATURE_NUM, made.num());
        assertTrue(store.saveSignature(other, friend, "Ember Nova", "{}", "", "").isEmpty(), "the name is taken");
        assertEquals(ProgressionStore.FIRST_SIGNATURE_NUM + 1, store.saveSignature(other, friend, "Iron Waltz", "{}", "", "").orElseThrow().num());
        store.disableSignature(mon, true);
        var changed = store.saveSignature(mon, friend, "Ember Dirge", "{1}", "wait(2)", "tackle").orElseThrow();
        assertEquals(made.num(), changed.num());
        assertEquals("Ember Dirge", changed.name());
        assertTrue(changed.disabled(), "a takedown stays when the move is changed");
        assertEquals(2, store.signatureMoves().size());
        store.deleteSignature(mon);
        assertEquals(List.of("Iron Waltz"), store.signatureMoves().stream().map(ProgressionStore.SignatureMove::name).toList());
    }
}
