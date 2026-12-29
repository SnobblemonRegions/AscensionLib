package com.ascensionlib.charter;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CosmicCandyTest {
    @Test void aCandyIsATenthOfTheWholeWay() {
        int whole = 1_000_000;                                       // a medium fast Pokemon at level 100
        assertEquals(100_000, CosmicCandy.worth(1, whole));
        assertEquals(46, (int) Math.cbrt(1 + CosmicCandy.worth(1, whole)));      // the owner's own examples: level 1 to about 46, level 90 to about 93
        assertEquals(93, (int) Math.cbrt(729_000 + CosmicCandy.worth(729_000, whole)));
    }

    @Test void theLastOneGivesWhatIsLeftAndTenAreEnough() {
        assertEquals(500, CosmicCandy.worth(999_500, 1_000_000));
        assertEquals(0, CosmicCandy.worth(1_000_000, 1_000_000));
        assertEquals(0, CosmicCandy.worth(1_200_000, 1_000_000));
        int now = 0, whole = 1_059_860, eaten = 0;
        while (now < whole) { now += CosmicCandy.worth(now, whole); eaten++; }
        assertEquals(10, eaten);
    }
}
