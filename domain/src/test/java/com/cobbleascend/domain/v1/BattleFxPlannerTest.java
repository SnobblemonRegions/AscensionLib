package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.BattleFxPlanner.Actor;
import com.cobbleascend.domain.v1.BattleFxPlanner.Combatant;
import com.cobbleascend.domain.v1.BattleFxPlanner.Kind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BattleFxPlannerTest {
    private final RankedRules rules = RankedRules.defaults();
    private final EnemyGenerator generator = new EnemyGenerator(rules);
    private final EnemyTier tier = EnemyTiers.defaults().tier("trial_rank_3");

    private CombatSnapshot snapshot(String id) {
        return generator.generate(id, 0, EnemySpec.regular(tier), List.of("fire"));
    }

    private static Combatant mon(String effected) { return new Combatant(effected, UUID.nameUUIDFromBytes(effected.getBytes())); }

    private static Optional<CombatSnapshot> none(UUID id) { return Optional.empty(); }

    private final Combatant mine = mon("mine");
    private final Combatant wildOne = mon("wild");
    private final Combatant boss = mon("boss");

    @Test void aPlayersPokemonActsFromItsProfileAndOneWithoutDoesNot() {
        var other = mon("other");
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine, other)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null,
                id -> id.equals(mine.originalId()) ? Optional.of(snapshot("p")) : Optional.empty(), BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("mine"), plan.keySet());
    }

    @Test void pvpNeverActs() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.PLAYER, List.of(mon("foe"))));
        var plan = BattleFxPlanner.plan(actors, true, false, true, null, id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w")));
        assertTrue(plan.isEmpty());
    }

    @Test void inAProfileZoneAWildPokemonActsFromItsDerivedRating() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, BattleFxPlannerTest::none, id -> Optional.of(snapshot("w")));
        assertEquals(java.util.Set.of("wild"), plan.keySet());
    }

    @Test void anOrdinaryWildFightOutsideAProfileZoneIsNativeForBothSides() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, false, null,
                id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w")));
        assertTrue(plan.isEmpty(), "neither the player's profile nor a wild rating acts in an ordinary wild fight");
    }

    @Test void aRaidAndAnArmedEncounterActOutsideAProfileZone() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(boss)));
        var declared = snapshot("boss");
        var raid = BattleFxPlanner.plan(actors, false, true, false, List.of(declared), id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("mine", "boss"), raid.keySet());
        var tower = BattleFxPlanner.plan(actors, false, false, false, List.of(declared), id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("mine", "boss"), tower.keySet());
    }

    @Test void pvpStaysNativeEvenInAProfileZone() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.PLAYER, List.of(mon("foe"))));
        assertTrue(BattleFxPlanner.plan(actors, true, false, true, null, id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none).isEmpty());
    }

    @Test void aTrainersPokemonIsRatedLikeAWildOneAndAnArmedEncounterStillOverridesIt() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.NPC, List.of(mon("trainer"))));
        var rated = BattleFxPlanner.plan(actors, false, false, true, null, BattleFxPlannerTest::none, id -> Optional.of(snapshot("w")));
        assertEquals(java.util.Set.of("trainer"), rated.keySet(), "a trainer's Pokemon acts from its derived rating");
        var armed = BattleFxPlanner.plan(actors, false, false, true, List.of(snapshot("e")), BattleFxPlannerTest::none, BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("trainer"), armed.keySet());
        assertEquals(BattleFx.effectsOf(snapshot("e")), armed.get("trainer"), "the declared enemy wins over a rating");
    }

    @Test void aDimensionSwitchedOffIsNativeForWildAndTrainerAlike() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.NPC, List.of(mon("trainer"))), new Actor(Kind.WILD, List.of(wildOne)));
        assertTrue(BattleFxPlanner.plan(actors, false, false, false, null, id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w"))).isEmpty());
    }

    @Test void pvpIsNativeEvenWhenTheOpponentIsATrainer() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.PLAYER, List.of(mon("other"))), new Actor(Kind.NPC, List.of(mon("trainer"))));
        assertTrue(BattleFxPlanner.plan(actors, true, false, true, null, id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w"))).isEmpty());
    }

    @Test void anArmedEncounterOverridesTheWildRatingAndItsEnemyIsTheDeclaredOne() {
        var declared = snapshot("declared");
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, List.of(declared), BattleFxPlannerTest::none,
                id -> Optional.of(snapshot("not-this")));
        assertEquals(BattleFx.effectsOf(declared), plan.get("wild"));
    }

    @Test void anArmedEncounterWithNoEnemiesMeansExplicitlyNative() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, List.of(), BattleFxPlannerTest::none, id -> Optional.of(snapshot("w")));
        assertTrue(plan.isEmpty(), "an Echo duel armed as native gets no wild rating");
    }

    @Test void aRaidBossIsNeverRatedAsWildButTakesItsDeclaredEnemy() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(boss)));
        assertTrue(BattleFxPlanner.plan(actors, false, true, true, null, BattleFxPlannerTest::none, id -> Optional.of(snapshot("w"))).isEmpty());
        var declared = snapshot("boss");
        var plan = BattleFxPlanner.plan(actors, false, true, true, List.of(declared), BattleFxPlannerTest::none, BattleFxPlannerTest::none);
        assertEquals(BattleFx.effectsOf(declared), plan.get("boss"));
    }

    @Test void fewerDeclaredEnemiesThanOpponentsLeavesTheRestNative() {
        var second = mon("second");
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne, second)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, List.of(snapshot("only")), BattleFxPlannerTest::none, BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("wild"), plan.keySet());
    }

    @Test void theKeyIsThePackedUuidNotTheRealOne() {
        var clone = new Combatant("clone-uuid", UUID.randomUUID());
        var actors = List.of(new Actor(Kind.PLAYER, List.of(clone)));
        var plan = BattleFxPlanner.plan(actors, false, true, true, List.of(), id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        assertEquals(java.util.Set.of("clone-uuid"), plan.keySet());
    }

    // ---- Imprints --------------------------------------------------------------------------------------------------

    private static final ImprintRules IMPRINTS = ImprintRules.defaults();

    private static List<BattleFx.Effect> imprintEffects() {
        return List.of(new BattleFx.Effect("imprint_tidebound", 7, null), new BattleFx.Effect("imprint_last_stand", 4, null));
    }

    @Test void imprintsGoFirstInAPlayersPokemonsListAndLeaveTheRestAlone() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        int before = plan.get("mine").size();
        var withImprints = BattleFxPlanner.withImprints(plan, actors, id -> imprintEffects());
        var list = withImprints.get("mine");
        assertEquals(before + 2, list.size());
        assertEquals("imprint_tidebound", list.get(0).affixId());
        assertEquals("imprint_last_stand", list.get(1).affixId());
        assertEquals(plan.get("mine"), list.subList(2, list.size()), "the profile's effects follow, unchanged and in order");
        assertEquals(before, plan.get("mine").size(), "the plan passed in is not touched");
    }

    @Test void aPokemonWhoseOnlyEffectsAreImprintsStillActs() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)));
        var withImprints = BattleFxPlanner.withImprints(java.util.Map.of(), actors, id -> imprintEffects());
        assertEquals(imprintEffects(), withImprints.get("mine"));
    }

    @Test void onlyAPlayersPokemonHoldsImprints() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)), new Actor(Kind.NPC, List.of(boss)));
        var withImprints = BattleFxPlanner.withImprints(java.util.Map.of(), actors, id -> imprintEffects());
        assertEquals(java.util.Set.of("mine"), withImprints.keySet());
    }

    @Test void aPokemonWithNoImprintsIsUntouched() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        assertEquals(plan, BattleFxPlanner.withImprints(plan, actors, id -> List.of()));
    }

    @Test void imprintEffectsReachThePayloadAndAFullTeamStillFitsOneField() {
        var team = new java.util.ArrayList<Combatant>();
        for (int i = 0; i < 6; i++) team.add(mon("mine" + i));
        var actors = List.of(new Actor(Kind.PLAYER, team), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w")));
        var four = List.of(new BattleFx.Effect("imprint_tidebound", 20, null), new BattleFx.Effect("imprint_last_stand", 20, null),
                new BattleFx.Effect("imprint_second_wind", 30, null), new BattleFx.Effect("imprint_pivot_guard", 30, null));
        var payload = BattleFx.payload(BattleFxPlanner.withImprints(plan, actors, id -> four), rules.base());
        assertNotNull(payload);
        assertTrue(payload.contains("\"i\":\"imprint_tidebound\",\"p\":20"), payload);
        assertTrue(payload.length() <= BattleFx.MAX_PAYLOAD_CHARS, "six Pokemon with four Imprints each: " + payload.length() + " chars");
    }

    @Test void imprintBattleEffectsCarryAPrefixedIdAndTheRolledValue() {
        var slot = new ImprintSlot("imprint:0", "tidebound", 2, 7, IMPRINTS.catalogVersion(), 0);
        assertEquals(new BattleFx.Effect("imprint_tidebound", 7, null), IMPRINTS.battleEffect(slot).orElseThrow());
        assertTrue(IMPRINTS.battleEffect(new ImprintSlot("imprint:0", "from_a_newer_world", 1, 3, 1, 0)).isEmpty(), "an unknown Imprint is skipped");
        for (var imprint : IMPRINTS.imprints()) {
            var effect = IMPRINTS.battleEffect(new ImprintSlot("imprint:0", imprint.id(), 1, imprint.band(1).min(), 1, 0)).orElseThrow();
            assertTrue(effect.affixId().startsWith(ImprintRules.BATTLE_PREFIX), imprint.id());
            assertFalse(rules.affixes().stream().anyMatch(a -> a.id().equals(effect.affixId())), "no ordinary affix is called " + effect.affixId());
        }
    }

    // ---- stars ---------------------------------------------------------------------------------------------------

    private static final StarRules STARS = StarRules.defaults();

    private static StarLayout fullRule() {
        return StarLayout.EMPTY.with(StarSocket.WHEN, Star.plain("on_knockout")).with(StarSocket.THEN, Star.plain("set_rain"))
                .with(StarSocket.TWIST, Star.plain("echo")).with(StarSocket.CROWN, new Star("second_fire", Corruption.ASCENDED, "second_fire_ascended"));
    }

    @Test void aCompleteRuleSendsOneEffectPerWorkingStarWithTheCorruptedVersionsId() {
        var effects = STARS.battleEffects(10, fullRule());
        assertEquals(List.of("star_on_knockout", "star_set_rain", "star_echo", "star_second_fire_ascended"),
                effects.stream().map(BattleFx.Effect::affixId).toList());
        for (var effect : effects) assertEquals(1, effect.percent());
    }

    @Test void aHalfBuiltRuleAndAClosedSocketSendNothingOrLess() {
        assertTrue(STARS.battleEffects(1, StarLayout.EMPTY.with(StarSocket.WHEN, Star.plain("on_knockout"))).isEmpty(), "a When alone is no rule");
        assertEquals(2, STARS.battleEffects(1, fullRule()).size(), "rank 1 has not opened Twist or Crown");
        var husk = fullRule().with(StarSocket.THEN, new Star("set_rain", Corruption.DESTROYED, null));
        assertTrue(STARS.battleEffects(10, husk).isEmpty(), "a destroyed Then leaves no rule");
    }

    @Test void starEffectsGoFirstAheadOfImprintsAndTheProfile() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, id -> Optional.of(snapshot("p")), BattleFxPlannerTest::none);
        var withBoth = BattleFxPlanner.withStars(BattleFxPlanner.withImprints(plan, actors, id -> imprintEffects()), actors, id -> STARS.battleEffects(10, fullRule()));
        var list = withBoth.get("mine");
        assertEquals("star_on_knockout", list.get(0).affixId());
        assertEquals("imprint_tidebound", list.get(4).affixId());
        assertEquals(plan.get("mine"), list.subList(6, list.size()), "the profile's effects follow, unchanged");
    }

    @Test void onlyAPlayersPokemonHoldsStars() {
        var actors = List.of(new Actor(Kind.PLAYER, List.of(mine)), new Actor(Kind.WILD, List.of(wildOne)), new Actor(Kind.NPC, List.of(boss)));
        assertEquals(java.util.Set.of("mine"), BattleFxPlanner.withStars(java.util.Map.of(), actors, id -> STARS.battleEffects(10, fullRule())).keySet());
    }

    @Test void aFullTeamWithImprintsAndStarsStillFitsOneField() {
        var team = new java.util.ArrayList<Combatant>();
        for (int i = 0; i < 6; i++) team.add(mon("mine" + i));
        var actors = List.of(new Actor(Kind.PLAYER, team), new Actor(Kind.WILD, List.of(wildOne)));
        var plan = BattleFxPlanner.plan(actors, false, false, true, null, id -> Optional.of(snapshot("p")), id -> Optional.of(snapshot("w")));
        var four = List.of(new BattleFx.Effect("imprint_tidebound", 20, null), new BattleFx.Effect("imprint_last_stand", 20, null),
                new BattleFx.Effect("imprint_second_wind", 30, null), new BattleFx.Effect("imprint_pivot_guard", 30, null));
        var withImprints = BattleFxPlanner.withImprints(plan, actors, id -> four);
        var payload = BattleFx.payload(BattleFxPlanner.withStars(withImprints, actors, id -> STARS.battleEffects(10, fullRule())), rules.base());
        assertNotNull(payload);
        assertTrue(payload.contains("\"i\":\"star_set_rain\",\"p\":1"), payload);
        assertTrue(payload.length() <= BattleFx.MAX_PAYLOAD_CHARS, "six Pokemon with four Imprints and four stars each: " + payload.length() + " chars");
    }
}
