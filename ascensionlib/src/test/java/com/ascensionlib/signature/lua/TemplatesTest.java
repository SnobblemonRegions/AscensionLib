package com.ascensionlib.signature.lua;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class TemplatesTest {
    private static final List<String> TYPES = List.of("normal", "fire", "water", "electric", "grass", "ice", "fighting", "poison", "ground", "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy");

    static List<String> ids() { return Templates.IDS; }

    static Catalog catalog() {
        var fx = new HashSet<>(Catalog.VANILLA);
        var snd = new HashSet<>(Catalog.VANILLA_SOUNDS);
        for (var t : TYPES) { fx.add("impact_" + t); snd.add("impact." + t); }
        return new Catalog(fx, snd);
    }

    /** Every template must play for every type, as a hit and as a miss, and with every knob at both ends. */
    @ParameterizedTest @MethodSource("ids") void everyTemplatePlaysAtEveryKnobSetting(String id) {
        var c = catalog();
        for (var type : TYPES) {
            String s = Templates.of(id, type);
            assertFalse(s.contains("@"), s);
            for (boolean missed : new boolean[]{false, true}) {
                var r = Script.run(s, c, missed, 7);
                assertEquals("", r.error(), id + " line " + r.line());
                assertTrue(r.timeline().events().size() > 40);
                assertTrue(r.timeline().impact() > 0, id);
            }
        }
        String s = Templates.of(id, "fire");
        var knobs = Knob.of(s, c);
        assertTrue(knobs.size() >= 5, id + " " + knobs);
        assertTrue(knobs.stream().anyMatch(k -> k.kind() == Knob.Kind.COLOR) && knobs.stream().anyMatch(k -> k.kind() == Knob.Kind.EFFECT) && knobs.stream().anyMatch(k -> k.kind() == Knob.Kind.SOUND));
        var numbers = knobs.stream().filter(k -> k.kind() == Knob.Kind.NUMBER).toList();
        for (int mask = 0; mask < 1 << numbers.size(); mask++) {
            String t = s;
            for (int i = 0; i < numbers.size(); i++) t = numbers.get(i).set(t, text((mask >> i & 1) == 1 ? numbers.get(i).max() : numbers.get(i).min()), c);
            var r = Script.run(t, c, false, 7);
            assertEquals("", r.error(), id + " line " + r.line() + "\n" + t.substring(0, 400));
        }
    }

    private static String text(double d) { return d == Math.rint(d) ? "" + (long) d : "" + d; }
}
