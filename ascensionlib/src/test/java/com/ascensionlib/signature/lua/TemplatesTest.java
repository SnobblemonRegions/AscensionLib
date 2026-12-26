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

    /** A template is known by its code, whatever the sliders did; a changed line of code makes it the player's own. */
    @ParameterizedTest @MethodSource("ids") void templatesAreToldApart(String id) {
        var c = catalog();
        String s = Templates.of(id, "fire");
        assertEquals(id, Templates.which(s));
        for (var k : Knob.of(s, c)) if (k.kind() == Knob.Kind.NUMBER) s = k.set(s, k.notch(13), c);
        assertEquals(id, Templates.which(s));
        assertEquals("", Templates.which(s + "\nwait(1)"));
    }

    /** Every notch of every slider is a value the script takes, and the slider then stands where it was put. */
    @ParameterizedTest @MethodSource("ids") void everyNotchWorks(String id) {
        var c = catalog();
        String s = Templates.of(id, "water");
        for (var k : Knob.of(s, c)) if (k.kind() == Knob.Kind.NUMBER) for (int n = 0; n <= Knob.NOTCHES; n++) {
            String to = k.set(s, k.notch(n), c);
            var now = Knob.of(to, c).get(Knob.of(s, c).indexOf(k));
            assertEquals(Double.parseDouble(k.notch(n)), Double.parseDouble(now.value()), id + " " + k.label());
            assertEquals(n * 100.0 / Knob.NOTCHES, now.percent(), 100 * 0.51 / Math.min(k.max() - k.min(), 100) + 1, id + " " + k.label() + " " + n);
            assertTrue(Script.run(to, c, false, 7).ok());
        }
    }

    @ParameterizedTest @MethodSource("ids") void coloursAreKeptAndTypesRedress(String id) {
        var c = catalog();
        String s = Knob.of(Templates.of("beam", "fire"), c).get(0).set(Templates.of("beam", "fire"), "teal", c);
        assertEquals("teal", Knob.of(Templates.carry(id, "fire", s, c), c).get(0).value());
        assertEquals(Templates.of(id, "ghost"), Templates.redress(Templates.of(id, "ice"), "ice", "ghost", c));
        assertEquals("teal", Knob.of(Templates.redress(s, "fire", "water", c), c).get(0).value());
    }

    /** Any particle can go into any template, and stays when the template or the type changes, unless it was still the type's own. */
    @ParameterizedTest @MethodSource("ids") void particlesArePicked(String id) {
        var c = catalog();
        String s = Templates.of(id, "fire");
        var k = Knob.of(s, c).stream().filter(x -> x.kind() == Knob.Kind.SHAPE).findFirst().orElseThrow();
        assertEquals("fire", k.value());
        assertTrue(Knob.of(s, c).size() <= Knob.MOST);
        for (var shape : Sprites.SHAPES) assertTrue(Script.run(k.set(s, shape.id(), c), c, false, 7).ok());
        assertEquals(s, k.set(s, "nothing", c));
        String hearts = k.set(s, "love", c);
        assertEquals(id, Templates.which(hearts));
        for (var t : List.of(Templates.carry("nova", "fire", hearts, c), Templates.redress(hearts, "fire", "water", c))) assertTrue(t.contains("shape = \"love\""));
    }

    /** What the page draws stays small enough to send, inside the stage, and shows something for every template. */
    @ParameterizedTest @MethodSource("ids") void previewsFitThePage(String id) {
        var t = Script.run(Templates.of(id, "fire"), catalog(), false, 7).timeline();
        for (boolean self : new boolean[]{false, true}) {
            var p = Preview.of(t, 1, self);
            var all = p.g().values().stream().flatMap(List::stream).toList();
            assertTrue(all.size() > 40 && all.size() <= Preview.MOST, id + " " + all.size());
            assertEquals(java.util.Set.copyOf(Preview.GROUPS), p.g().keySet());
            assertTrue(p.g().entrySet().stream().anyMatch(e -> !e.getKey().startsWith("dust") && !e.getValue().isEmpty()), id + " shows its drawn particles");
            int long_ = new com.google.gson.Gson().toJson(p).length();
            assertTrue(long_ < 12_000, id + " " + long_);
            assertTrue(p.hit() < 0 && p.hit() > -p.loop(), id + " " + p.hit());
            for (var d : all) {
                assertTrue((int) d[0] >= -16 && (int) d[0] < Preview.WIDTH && (int) d[1] >= -16 && (int) d[1] < Preview.HEIGHT);
                var name = ((String) d[2]).split("_");
                assertTrue((name[0].equals("dot") || Sprites.shape(name[0]) != null) && Sprites.PALETTE.containsKey(name[1]), (String) d[2]);
            }
        }
        assertEquals(0x38B000, Preview.tint("impact_grass"));
    }

    private static String text(double d) { return d == Math.rint(d) ? "" + (long) d : "" + d; }
}
