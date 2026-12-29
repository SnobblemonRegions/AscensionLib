package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.SignatureMoves.*;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SignatureMovesTest {
    private static final Set<String> FIRE = Set.of("fire");

    private static Spec attack(int power, int accuracy, int pp, int priority, List<Extra> extras, List<Flaw> flaws) {
        return new Spec("fire", Kind.SPECIAL, power, accuracy, pp, priority, extras, flaws);
    }

    @Test void anOfficialAllRounderIsExactlyTheBudget() {
        assertEquals(100, SignatureMoves.total(attack(90, 100, 15, 0, List.of(Extra.BURN_10), List.of())));
        assertEquals("", SignatureMoves.problem(attack(90, 100, 15, 0, List.of(Extra.BURN_10), List.of()), FIRE));
        assertEquals("It is 5 points over budget.", SignatureMoves.problem(attack(95, 100, 15, 0, List.of(Extra.BURN_10), List.of()), FIRE));
    }

    @Test void weaknessesGiveBackUpToTheCap() {
        assertEquals("", SignatureMoves.problem(attack(150, 90, 5, 0, List.of(), List.of(Flaw.RECHARGE)), FIRE));
        assertEquals(50, SignatureMoves.refund(attack(150, 70, 5, 0, List.of(), List.of(Flaw.RECHARGE, Flaw.TIRES))));
        assertEquals(15, SignatureMoves.refund(attack(60, 70, 5, 1, List.of(), List.of(Flaw.RECHARGE))));
    }

    @Test void theRulesHold() {
        assertNotEquals("", SignatureMoves.problem(attack(80, 100, 10, 0, List.of(), List.of()), Set.of("water")));
        assertNotEquals("", SignatureMoves.problem(attack(65, 100, 5, 1, List.of(), List.of()), FIRE));
        assertNotEquals("", SignatureMoves.problem(attack(40, 100, 5, 1, List.of(Extra.FLINCH_20), List.of()), FIRE));
        assertNotEquals("", SignatureMoves.problem(attack(40, 100, 5, 0, List.of(Extra.BURN_10, Extra.BURN_10), List.of()), FIRE));
        assertNotEquals("", SignatureMoves.problem(attack(40, 100, 5, 0, List.of(Extra.HEAL), List.of()), FIRE));
        assertNotEquals("", SignatureMoves.problem(attack(155, 100, 5, 0, List.of(), List.of()), FIRE));
        assertNotEquals("", SignatureMoves.problem(attack(40, 95, 5, 0, List.of(), List.of()), FIRE));
        var status = new Spec("fire", Kind.STATUS, 0, 100, 5, 0, List.of(Extra.RAISE_ATK, Extra.BURN), List.of());
        assertNotEquals("", SignatureMoves.problem(status, FIRE), "one for you and one for the target");
        assertNotEquals("", SignatureMoves.problem(new Spec("fire", Kind.STATUS, 0, 100, 5, 0, List.of(Extra.RAISE_ATK), List.of(Flaw.RECOIL)), FIRE));
        assertEquals("A move can raise only one stat.", SignatureMoves.problem(new Spec("fire", Kind.STATUS, 0, 100, 5, 0, List.of(Extra.RAISE_ATK, Extra.RAISE_SPE), List.of()), FIRE));
        assertFalse(Extra.RAISE_ATK.goesWith(Extra.RAISE_SPE));
        assertTrue(Extra.DROP_ATK.goesWith(Extra.BURN));
        assertEquals(0, SignatureMoves.refund(new Spec("fire", Kind.STATUS, 0, 70, 5, 0, List.of(Extra.HEAL), List.of())), "a self move cannot miss");
    }

    @Test void everyLegalDesignMakesSafeSimulatorText() {
        var random = new Random(4);
        int legal = 0;
        for (int i = 0; i < 200_000; i++) {
            var s = new Spec("fire", Kind.values()[random.nextInt(3)], random.nextInt(4) == 0 ? 0 : 5 * random.nextInt(32), SignatureMoves.ACCURACY.get(random.nextInt(4)),
                    SignatureMoves.PP.get(random.nextInt(3)), random.nextInt(2), random.ints(random.nextInt(3), 0, Extra.values().length).mapToObj(n -> Extra.values()[n]).toList(),
                    random.ints(random.nextInt(3), 0, Flaw.values().length).mapToObj(n -> Flaw.values()[n]).toList());
            if (!SignatureMoves.problem(s, FIRE).isEmpty()) continue;
            legal++;
            assertTrue(SignatureMoves.total(s) <= 100);
            // raw strength cannot be bought: damage expected per turn stays under Hyper Beam's class
            double rest = s.flaws().contains(Flaw.RECHARGE) ? 0.5 : 1;
            assertTrue(s.power() * s.accuracy() / 100.0 * rest <= 126, s.toString());
            String js = SignatureMoves.simulator(s, "Ember Nova", 20001);
            assertTrue(js.matches("[A-Za-z0-9 {}\\[\\],:'\\-]+"), js);
            assertEquals(s, Spec.decode(s.encode()));
        }
        assertTrue(legal > 1000, "" + legal);
        assertThrows(IllegalArgumentException.class, () -> SignatureMoves.simulator(attack(80, 100, 5, 0, List.of(), List.of()), "x'}); evil(", 1));
        assertNull(Spec.decode("nonsense"));
        assertNull(Spec.decode("{}"));
    }

    @Test void namesAreFoundHoweverTheyAreTyped() {
        assertEquals("Ember Nova", SignatureNames.find(" ember   NOVA"));
        assertNull(SignatureNames.find("Rude Word"));
        assertNull(SignatureNames.find("Phantom Force"), "an official move");
        assertNull(SignatureNames.find(""));
        assertTrue(SignatureNames.valid("Ember Nova"));
        for (var name : SignatureNames.HOUSE) {
            assertTrue(SignatureNames.valid(name));
            assertNull(SignatureNames.find(name), "no player can take a gym leader's");
            assertEquals(name, SignatureNames.all().get(SignatureNames.id(name)));
        }
        assertFalse(SignatureNames.valid("ember nova"));
        assertTrue(SignatureNames.all().size() > 9000, "" + SignatureNames.all().size());
        assertEquals(SignatureNames.FIRST.size(), SignatureNames.FIRST.stream().distinct().count());
        assertEquals(SignatureNames.SECOND.size(), SignatureNames.SECOND.stream().distinct().count());
        assertEquals(List.of("Ember Nova"), SignatureNames.suggest("ember nov", 5, n -> true, new Random(1)));
        assertEquals(6, SignatureNames.suggest("", 6, n -> true, new Random(1)).size());
        assertTrue(SignatureNames.suggest("ember", 6, n -> !n.equals("Ember Anthem"), new Random(1)).stream().allMatch(n -> n.startsWith("Ember") && !n.equals("Ember Anthem")));
    }

    @org.junit.jupiter.api.Test void strongestKeepsEveryRule() {
        var types = java.util.Set.of("fire");
        var sure = new SignatureMoves.Spec("fire", SignatureMoves.Kind.SPECIAL, 80, 100, 10, 0, java.util.List.of(), java.util.List.of());
        org.junit.jupiter.api.Assertions.assertEquals(95, SignatureMoves.strongest(sure, types));
        var first = new SignatureMoves.Spec("fire", SignatureMoves.Kind.SPECIAL, 80, 100, 5, 1, java.util.List.of(), java.util.List.of());
        org.junit.jupiter.api.Assertions.assertEquals(60, SignatureMoves.strongest(first, types));
        org.junit.jupiter.api.Assertions.assertTrue(SignatureMoves.Extra.RAISE_ATK.goesWith(SignatureMoves.Extra.HEAL));
        org.junit.jupiter.api.Assertions.assertFalse(SignatureMoves.Extra.RAISE_ATK.goesWith(SignatureMoves.Extra.BURN));
        org.junit.jupiter.api.Assertions.assertFalse(SignatureMoves.Extra.TOXIC.goesWith(SignatureMoves.Extra.BURN));
    }
}
