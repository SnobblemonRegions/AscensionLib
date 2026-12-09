package com.ascensionlib.scout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.domain.v1.Transcendence;
import org.junit.jupiter.api.Test;

/** What the inspect page shows for a Transcendent is the same text the Fuser showed before the bond. */
class TranscendViewTest {
    private static final Transcendence BOOK = Transcendence.defaults();
    private static final RankedRules RULES = RankedRules.defaults();

    @Test void thePowerCarriesEveryPartOfWhatTheTranscendentGrants() {
        var t = BOOK.resolve("charizard", "ashen_heart", "gyarados", "last_breath");
        var power = TranscendView.powerOf(t, RULES);
        assertEquals(t.signature().core(), power.core());
        assertEquals(t.signature().clutch(), power.clutch());
        assertEquals(t.signature().drawback(), power.drawback());
        assertEquals(t.twist().name(), power.twistName());
        assertEquals(t.blurb(), power.blurb());
        assertEquals(t.benefitPercent(), power.benefit());
        assertEquals(t.drawbackPercent(), power.drawbackPercent());
        assertEquals(t.harmony().name().toLowerCase(java.util.Locale.ROOT), power.harmony());
        assertFalse(power.twistText().isBlank(), "the Twist is described, not just named");
        assertTrue(power.riderText().matches(".+ [+][0-9]+%"), "the Rider reads like \"Name +N%\": " + power.riderText());
    }

    @Test void theRiderIsScaledByTheHarmony() {
        var t = BOOK.resolve("pikachu", "ashen_heart", "bulbasaur", "last_breath");
        long scaled = Math.round(t.rider().value() * t.benefitPercent() / 100f);
        assertTrue(TranscendView.riderText(t, RULES).endsWith("+" + scaled + "%"));
    }

    @Test void aNamedRecipeKeepsItsOwnTwistAndName() {
        var t = BOOK.resolve("kyogre", "ashen_heart", "groudon", "last_breath");
        assertEquals("primordial_clash", t.recipeId(), "this pair has a recipe of its own, not the lore fallback");
        var power = TranscendView.powerOf(t, RULES);
        assertEquals(t.twist().name(), power.twistName());
        assertFalse(power.twistText().isBlank());
        assertEquals(t.blurb(), power.blurb());
        assertTrue(power.riderText().matches(".+ [+][0-9]+%"), power.riderText());
    }

    @Test void theSameSignatureReadsTheSameEveryTime() {
        var a = TranscendView.powerOf(BOOK.resolve("charizard", "ashen_heart", "gyarados", "last_breath"), RULES);
        var b = TranscendView.powerOf(BOOK.resolve("charizard", "ashen_heart", "gyarados", "last_breath"), RULES);
        assertEquals(a, b);
    }
}
