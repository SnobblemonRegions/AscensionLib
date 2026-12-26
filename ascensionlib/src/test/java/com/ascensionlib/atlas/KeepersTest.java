package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.LegendRules.Legend;
import com.cobbleascend.store.ProgressionStore;
import com.google.gson.Gson;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Nothing about a legendary leaves the server before its player has met it, and nobody below the last cap uses the Atlas. */
class KeepersTest {
    private static final ProgressionStore.LegendProgress NONE = new ProgressionStore.LegendProgress(2, 1, 0, 0, 0, 0, 0, 0);

    @Test void theIdsAreTheSeasonsGroups() {
        assertEquals(List.of("moon", "winter", "fire", "light", "hours", "star"), Keepers.ids());
        for (var legend : Legend.values()) assertSame(legend, Keepers.of(legend).legend);
        for (var id : Keepers.ids()) assertEquals(id, Keepers.of(id).id());
        assertNull(Keepers.of("orrowl"), "a species name is not an id");
        assertNull(Keepers.of((String) null));
    }

    @Test void anUnmetOneIsNotToldOf() {
        for (var keeper : Keepers.values()) {
            var sent = new Gson().toJson(AtlasWeb.legendView(keeper, false, "Secret Island", true, NONE)).toLowerCase(Locale.ROOT);
            assertFalse(sent.contains(keeper.legend.id()), sent);
            assertFalse(sent.contains("secret island"), sent);
            assertTrue(sent.contains("\"types\":[]"), sent);
            assertTrue(sent.contains("\"met\":false") && sent.contains("\"id\":\"" + keeper.id() + "\"") && sent.contains("\"marks\":2"), sent);
            assertFalse(keeper.spoken(false).toLowerCase(Locale.ROOT).contains(keeper.legend.id()));
        }
    }

    @Test void aMetOneIs() {
        var met = AtlasWeb.legendView(Keepers.MOON, true, "Isle", true, NONE);
        assertEquals("mycelune", met.species());
        assertEquals("Mycelune", met.name());
        assertEquals("Isle", met.island());
        assertFalse(met.types().isEmpty());
        assertEquals("Mycelune", Keepers.MOON.spoken(true));
    }

    @Test void aTryAWinOrACatchMeansItWasMet() {
        assertFalse(LegendRuns.met(NONE));
        assertTrue(LegendRuns.met(new ProgressionStore.LegendProgress(0, 0, 1, 0, 0, 0, 0, 0)));
        assertTrue(LegendRuns.met(new ProgressionStore.LegendProgress(0, 0, 0, 0, 0, 0, 1, 0)));
    }

    @Test void theAtlasOpensAtTheLastCap() {
        for (int cap : new int[] {20, 32, 84}) {
            assertTrue(AtlasCap.locked(cap).contains("Elite Four") && AtlasCap.locked(cap).contains("Yours is " + cap));
            assertTrue(AtlasCap.turnedBack(cap).endsWith("Your Charter is back."));
        }
        for (int cap : new int[] {85, 90, 100}) {
            assertEquals("", AtlasCap.locked(cap));
            assertEquals("", AtlasCap.turnedBack(cap));
        }
    }
}
