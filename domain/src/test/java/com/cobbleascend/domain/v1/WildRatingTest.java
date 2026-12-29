package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.Rarity;
import java.util.*;
import org.junit.jupiter.api.Test;

class WildRatingTest {
    private final RankedRules rules = RankedRules.defaults();
    private final RankedProgression progression = new RankedProgression(rules);
    private final List<String> types = List.of("ghost", "poison");
    private final byte[] secret = "0123456789abcdef0123456789abcdef".getBytes();
    private final UUID authority = UUID.randomUUID();

    @Test void aPokemonAlwaysRatesTheSame() {
        var id = UUID.randomUUID();
        var first = progression.rateWild(secret, id, types, 22);
        for (int i = 0; i < 20; i++) assertEquals(first, progression.rateWild(secret, id, types, 22));
        assertEquals(first, new RankedProgression(RankedRules.defaults()).rateWild(secret.clone(), id, types, 22));
    }

    @Test void aScouterPreviewEqualsTheCaptureResult() {
        var random = new Random(9);
        for (int n = 0; n < 500; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            int level = 1 + random.nextInt(100);
            var preview = progression.rateWild(secret, id, types, level);
            var captured = progression.createWild(secret, id, authority, Origin.of("wild_capture"), level, types);
            assertEquals(preview.rarity(), captured.rarity());
            assertEquals(preview.rarity(), captured.initialRarity());
            assertEquals(preview.slots(), captured.ordinarySlots());
            assertEquals(preview.upgradesOnCapture(), captured.pendingCredits());
            assertTrue(captured.ordinarySlots().stream().allMatch(s -> s.rank() == 1), "Capture spends no upgrades");
            assertNull(captured.unique());
            rules.validate(captured);
        }
    }

    @Test void theRatingDoesNotDependOnLevelOnlyTheUpgradesDo() {
        var id = UUID.randomUUID();
        var low = progression.rateWild(secret, id, types, 5);
        var high = progression.rateWild(secret, id, types, 95);
        assertEquals(low.rarity(), high.rarity());
        assertEquals(low.slots(), high.slots());
        assertEquals(0, low.upgradesOnCapture());
        assertEquals(9, high.upgradesOnCapture());
    }

    @Test void theServerSecretAndPokemonIdBothMatter() {
        int differentSecret = 0, differentPokemon = 0;
        var random = new Random(3);
        var otherSecret = "fedcba9876543210fedcba9876543210".getBytes();
        for (int n = 0; n < 200; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            var base = progression.rateWild(secret, id, types, 30);
            if (!base.equals(progression.rateWild(otherSecret, id, types, 30))) differentSecret++;
            if (!base.equals(progression.rateWild(secret, new UUID(random.nextLong(), random.nextLong()), types, 30))) differentPokemon++;
        }
        assertTrue(differentSecret > 150, "A different secret rates Pokemon differently");
        assertTrue(differentPokemon > 150, "Different Pokemon rate differently");
    }

    @Test void rarityFollowsTheCaptureWeights() {
        var random = new Random(11);
        var counts = new EnumMap<Rarity, Integer>(Rarity.class);
        int samples = 60000;
        for (int n = 0; n < samples; n++)
            counts.merge(progression.rateWild(secret, new UUID(random.nextLong(), random.nextLong()), types, 1).rarity(), 1, Integer::sum);
        for (var rarity : Rarity.values()) {
            double expected = samples * rules.base().tier(rarity).weight() / (double) rules.base().totalWeight();
            assertEquals(expected, counts.getOrDefault(rarity, 0), Math.max(8, expected * 0.12), rarity.id());
        }
    }

    @Test void aContentVersionChangeIsAnExplicitChangeOfRating() {
        var bands = new LinkedHashMap<String, List<RankBand>>();
        rules.affixes().forEach(a -> bands.put(a.id(), a.bands()));
        var v2 = new RankedRules(rules.base(), 2, bands, List.of(new UniqueDefinition("ashen_heart", "Ashen Heart", 2)));
        var other = new RankedProgression(v2);
        int changed = 0;
        for (int n = 0; n < 100; n++) {
            var id = UUID.nameUUIDFromBytes(("p" + n).getBytes());
            if (!progression.rateWild(secret, id, types, 1).equals(other.rateWild(secret, id, types, 1))) changed++;
        }
        assertTrue(changed > 60);
    }

    @Test void weakOrMissingSecretsAreRefused() {
        var id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(new byte[8], id, types, 10));
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(null, id, types, 10));
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(secret, id, List.of("shadow"), 10));
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(secret, id, List.of(), 10));
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(secret, id, types, 0));
    }

    // --- zone tiers ------------------------------------------------------------------------------------

    @Test void tierOneIsExactlyTheOrdinaryRatingSoExistingRatingsNeverMove() {
        var random = new Random(9);
        for (int n = 0; n < 200; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            assertEquals(progression.rateWild(secret, id, types, 30), progression.rateWild(secret, id, types, 30, 1));
        }
    }

    @Test void aDeeperTierIsADeterministicRatingOfItsOwn() {
        var id = UUID.randomUUID();
        var first = progression.rateWild(secret, id, types, 30, 4);
        for (int i = 0; i < 20; i++) assertEquals(first, progression.rateWild(secret, id, types, 30, 4));
        assertThrows(IllegalArgumentException.class, () -> progression.rateWild(secret, id, types, 30, 0));
    }

    @Test void everyTierIsRarerThanTheOneBeforeItAllTheWayUp() {
        int trials = 6000;
        double[] mean = new double[11];
        var random = new Random(21);
        for (int n = 0; n < trials; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            for (int tier = 1; tier <= 10; tier++) mean[tier] += progression.rateWild(secret, id, types, 30, tier).rarity().ordinal();
        }
        for (int tier = 2; tier <= 10; tier++) assertTrue(mean[tier] > mean[tier - 1], "Tier " + tier + " is rarer than tier " + (tier - 1) + " on average");
    }

    @Test void theRaritiesDrawnMatchTheTierTable() {
        // 20000 ratings at tier 5 land within a point of the table in docs/ALL-WILD-PROFILES-DESIGN.md (9.5 / 16.1 / 23.0 / 25.4 / 19.0 / 7.0).
        var random = new Random(77);
        int[] counts = new int[6];
        int trials = 20000;
        for (int n = 0; n < trials; n++)
            counts[progression.rateWild(secret, new UUID(random.nextLong(), random.nextLong()), types, 30, 5).rarity().ordinal()]++;
        double[] expected = {9.54, 16.13, 22.95, 25.40, 18.97, 7.00};
        for (int i = 0; i < 6; i++) assertEquals(expected[i], counts[i] * 100.0 / trials, 1.0, "rarity " + i);
    }

    @Test void aCaptureAtATierGivesExactlyTheRatingThePreviewShowed() {
        var random = new Random(4);
        for (int n = 0; n < 100; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            int tier = 1 + random.nextInt(8);
            var preview = progression.rateWild(secret, id, types, 25, tier);
            var profile = progression.createWild(secret, id, authority, Origin.of("wild_capture"), 25, types, tier);
            assertEquals(preview.rarity(), profile.rarity());
            assertEquals(preview.slots(), profile.ordinarySlots());
        }
    }

    @Test void aFloorRaisesALowDrawAndLeavesTheRestAlone() {
        var random = new Random(21);
        int raised = 0, same = 0;
        for (int n = 0; n < 2000; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            var plain = progression.rateWild(secret, id, types, 80, 3);
            var floored = progression.rateWildWithFloor(secret, id, types, 80, 3, Rarity.EPIC);
            assertTrue(floored.rarity().ordinal() >= Rarity.EPIC.ordinal(), "never below the floor");
            if (plain.rarity().ordinal() >= Rarity.EPIC.ordinal()) {
                assertEquals(plain, floored, "a draw at or above the floor is the ordinary rating, slots and all");
                same++;
            } else {
                assertEquals(Rarity.EPIC, floored.rarity(), "a lower draw becomes the floor itself, never something higher");
                raised++;
            }
        }
        assertTrue(raised > 1000 && same > 100, "both cases were exercised: " + raised + " raised, " + same + " kept");
    }

    @Test void aFloorKeepsTheRarestOddsWhereTheTierPutsThem() {
        var random = new Random(5);
        int plainRadiant = 0, flooredRadiant = 0, plainTop = 0, flooredTop = 0;
        for (int n = 0; n < 20000; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            var plain = progression.rateWild(secret, id, types, 80, 3).rarity();
            var floored = progression.rateWildWithFloor(secret, id, types, 80, 3, Rarity.EPIC).rarity();
            if (plain == Rarity.MYTHICAL) plainRadiant++;
            if (floored == Rarity.MYTHICAL) flooredRadiant++;
            if (plain.ordinal() >= Rarity.LEGENDARY.ordinal()) plainTop++;
            if (floored.ordinal() >= Rarity.LEGENDARY.ordinal()) flooredTop++;
        }
        assertEquals(plainRadiant, flooredRadiant, "the same Pokemon are Radiant with or without a floor");
        assertEquals(plainTop, flooredTop, "and the same ones are Awakened or better");
    }

    @Test void aFlooredScouterPreviewEqualsTheCapture() {
        var random = new Random(77);
        for (int n = 0; n < 300; n++) {
            var id = new UUID(random.nextLong(), random.nextLong());
            var preview = progression.rateWildWithFloor(secret, id, types, 90, 2, Rarity.RARE);
            var captured = progression.createWildWithFloor(secret, id, authority, Origin.of("wild_capture"), 90, types, 2, Rarity.RARE);
            assertEquals(preview.rarity(), captured.rarity());
            assertEquals(preview.slots(), captured.ordinarySlots());
            rules.validate(captured);
        }
    }

    @Test void noFloorIsTheOrdinaryRating() {
        var id = UUID.randomUUID();
        assertEquals(progression.rateWild(secret, id, types, 50, 2), progression.rateWildWithFloor(secret, id, types, 50, 2, null));
        assertEquals(progression.createWild(secret, id, authority, Origin.of("wild_capture"), 50, types, 2).rarity(),
                progression.createWildWithFloor(secret, id, authority, Origin.of("wild_capture"), 50, types, 2, null).rarity());
    }
}
