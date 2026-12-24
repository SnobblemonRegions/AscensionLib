package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.HangingFoundry.Log;
import com.cobbleascend.domain.v1.HangingFoundry.Pour;
import com.cobbleascend.domain.v1.HangingFoundry.Valve;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HangingFoundryTest {
    private static final String SITE = "hanging_foundry|minecraft:the_nether/80,-12";

    /** Every order the valves could have had, with whole five-minute gaps up to 25, that the logs allow. */
    private static Set<List<Valve>> allowed(List<Log> logs) {
        var out = new HashSet<List<Valve>>();
        for (int a = 0; a <= 75; a += 5) for (int b = 0; b <= 75; b += 5) for (int c = 0; c <= 75; c += 5) for (int d = 0; d <= 75; d += 5) {
            if (Math.min(Math.min(a, b), Math.min(c, d)) != 0 || Set.copyOf(new ArrayList<>(List.of(a, b, c, d))).size() < 4) continue;
            var times = new EnumMap<>(Map.of(Valve.RED, a, Valve.WHITE, b, Valve.BLACK, c, Valve.GOLD, d));
            if (logs.stream().allMatch(log -> log.fits(times))) out.add(times.keySet().stream().sorted(java.util.Comparator.comparing(times::get)).toList());
        }
        return out;
    }

    @Test
    void allThreeLogsGiveTheOrderAndNoTwoDo() {
        for (int i = 0; i < 12; i++) {
            var player = new UUID(7, i);
            var logs = HangingFoundry.logs(SITE, player);
            assertEquals(3, logs.size());
            assertEquals(Set.of(HangingFoundry.order(SITE, player)), allowed(logs));
            for (var left : logs) assertTrue(allowed(logs.stream().filter(log -> log != left).toList()).size() > 1, "two logs must not be enough");
        }
    }

    @Test
    void everyoneHasTheirOwnPourAndSomethingToWorkOut() {
        var seen = new HashSet<List<Valve>>();
        for (int i = 0; i < 600; i++) {
            var player = new UUID(9, i);
            var order = HangingFoundry.order(SITE, player);
            var logs = HangingFoundry.logs(SITE, player);
            seen.add(order);
            assertEquals(logs, HangingFoundry.logs(SITE, player));
            var times = HangingFoundry.times(SITE, player);
            assertTrue(logs.stream().allMatch(log -> log.fits(times) && log.minutes() >= 5));
            assertFalse(logs.stream().allMatch(log -> Math.abs(order.indexOf(log.valve()) - order.indexOf(log.other())) == 1), "the logs must not just read out the order");
        }
        assertEquals(24, seen.size());
    }

    @Test
    void thePourRunsAgainstTheClock() {
        var pour = Pour.NONE.open(Valve.GOLD, 1000);
        assertTrue(pour.running());
        assertEquals(Pour.SECONDS, pour.left(1000));
        assertEquals(Pour.SECONDS, pour.left(900), "a clock that ran backwards gives no extra time");
        pour = pour.open(Valve.RED, 1600);
        assertEquals(1000, pour.since(), "only the first valve starts the clock");
        assertEquals(pour, pour.open(Valve.RED, 1700));
        assertFalse(pour.set(1000 + 20 * Pour.SECONDS - 1));
        assertTrue(pour.set(1000 + 20 * Pour.SECONDS));
        var full = pour.open(Valve.WHITE, 1800).open(Valve.BLACK, 1900);
        assertTrue(full.full() && !full.running() && !full.set(999_999));
        assertTrue(full.right(List.of(Valve.GOLD, Valve.RED, Valve.WHITE, Valve.BLACK)));
        assertFalse(full.right(List.of(Valve.RED, Valve.GOLD, Valve.WHITE, Valve.BLACK)));
    }

    @Test
    void savesComeBackAndNonsenseIsLeftOut() {
        var pour = Pour.NONE.open(Valve.BLACK, 44).open(Valve.WHITE, 90);
        assertEquals(pour, Pour.load(pour.save()));
        assertEquals(pour, Pour.load(List.of("junk", "since:44", "black", "black", "white", "since:x")));
        assertEquals(Pour.NONE, Pour.load(List.of("since:12")));
        assertEquals(List.of(), Pour.NONE.save());
        assertTrue(Pour.load(List.of("red")).set(0), "a pour without its clock is over");
    }

    @Test
    void theValvesWaitForAllThreeKeys() {
        var foundry = HangingFoundry.EXPEDITION;
        var progress = Expedition.Progress.NONE;
        for (var post : List.of("bellows", "moulds")) progress = foundry.mark(progress, HangingFoundry.KEYS, post).progress();
        assertEquals(List.of(HangingFoundry.Foreman.CRANE), HangingFoundry.Foreman.left(progress.of(HangingFoundry.KEYS)));
        assertFalse(foundry.mark(progress, HangingFoundry.CAST, Expedition.DONE).counted());
        progress = foundry.mark(progress, HangingFoundry.KEYS, "crane").progress();
        assertEquals("Read the work logs 0/3", foundry.tracker(progress));
        progress = foundry.mark(progress, HangingFoundry.CAST, Expedition.DONE).progress();
        assertEquals("Face Forgemaster Hild", foundry.tracker(progress), "a finished Ball makes the logs moot");
        progress = foundry.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(foundry.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }
}
