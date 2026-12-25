package com.ascensionlib.signature.lua;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ScriptTest {
    static final Catalog CATALOG = new Catalog(Set.of("fire_burst", "flame"), Set.of("boom"));

    private static Script.Result run(String s) { return assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Script.run(s, CATALOG, false, 1)); }

    @Test void aScriptBecomesATimeline() {
        var r = run("""
                local color = "gold" -- Colour
                animate(user, "special")
                for i = 1, 10 do
                  dust(color, 1, at(i / 10, 0, 0.5))
                  wait(1)
                end
                impact()
                if not missed then spark("fire_burst", target) sound("boom", 1.2) end
                wait(5)
                """);
        assertEquals("", r.error());
        var t = r.timeline();
        assertEquals(10, t.impact());
        assertEquals(15, t.length());
        assertEquals(13, t.events().size());
        assertEquals(1.0, t.events().get(10).at().along());
        assertEquals(10, t.events().get(11).tick());
        assertEquals(0xFFC300, t.events().get(1).color());
    }

    @Test void togetherStartsEachPartAtTheSameTick() {
        var t = run("""
                wait(3)
                together(function() wait(4) spark("flame", user) end, function() spark("flame", target) wait(1) end)
                spark("flame", at(0.5))
                """).timeline();
        assertEquals(List.of(3, 7, 7), t.events().stream().map(Timeline.Event::tick).toList());
        assertEquals(7, t.impact(), "without impact() the hit lands at the end");
    }

    @Test void shapesAndRandomAreTheSameEveryRun() {
        String s = "spark('flame', circle(12, 2, target)) wait(1) spark('flame', ring(8, 1, user)) wait(1) spark('flame', spiral(20, 1, 3, user, target)) wait(1) spark('flame', burst(15, 1.5, target)) wait(1) spark('flame', line(5, user, near(target, random(1, 2), 1)))";
        assertEquals(60, run(s).timeline().events().size());
        assertEquals(run(s).timeline(), run(s).timeline());
    }

    /** Nothing that reaches Java, files, other code or unlimited work may be there. */
    @ParameterizedTest
    @ValueSource(strings = {"os.exit()", "io.open('x')", "luajava.bindClass('java.lang.System')", "require('os')", "load('return 1')()", "loadstring('x')", "dofile('x')", "string.rep('a', 1e9)",
            "('a'):rep(1e9)", "local s = 'a' local f = s.rep f(s, 9)", "local s = 'a' local function f() return s.rep end f()", "setmetatable({}, {})", "getmetatable('')", "rawset({}, 1, 1)",
            "pcall(function() end)", "coroutine.create(print)", "debug.sethook()", "package.path = ''", "collectgarbage()", "_G.x = 1"})
    void thereIsNoWayOut(String s) {
        var r = run(s);
        assertFalse(r.ok(), s);
        assertFalse(r.error().isBlank());
        assertEquals(1, r.line(), s + " -> " + r.error());
    }

    @ParameterizedTest
    @ValueSource(strings = {"while true do end", "for i = 1, 1e12 do end", "local function f() return f() end f()", "local function f() f() return 1 end f()", "local s = 'aaaaaaaaaa' for i = 1, 100 do s = s .. s end",
            "local t = {} while true do t[#t + 1] = {} end", "repeat until false", "goto x ::x:: goto x", "while true do together() end", "while true do wait(0) end", "while true do print('x') end"})
    void runawayScriptsAreStopped(String s) { assertFalse(run(s).ok(), s); }

    @ParameterizedTest
    @ValueSource(strings = {"spark('nope', target)", "spark('flame')", "spark('flame', {})  spark('flame', 5)", "dust('blurple', 1, target)", "dust('red', 99, target)", "dust('red', 0/0, target)", "wait(101)",
            "wait(-1)", "wait(61) impact()", "sound('nope')", "animate(user, 'backflip')", "at(1, 9)", "for i = 1, 61 do spark('flame', target) end", "for i = 1, 21 do sound('boom') end", "error('mine')", "x ="})
    void mistakesAreExplained(String s) {
        var r = run(s);
        assertFalse(r.ok(), s);
        assertTrue(r.error().matches("[\\x20-\\x7e]{4,160}"), s + " -> " + r.error());
        assertEquals(1, r.line(), s + " -> " + r.error());
    }

    @Test void theLineOfAMistakeIsTold() {
        assertEquals(3, run("wait(1)\nlocal a = 1\nspark('nope', target)\n").line());
        assertEquals("there is no effect \"nope\"", run("wait(1)\nlocal a = 1\nspark('nope', target)\n").error());
        assertEquals("there is one \"end\" too many", run("wait(1)\nend").error());
        assertEquals("\"end\" is missing here, to close the \"for\" on line 1", run("for i = 1, 3 do\nwait(1)").error());
        assertEquals("this calls something that does not exist; check the spelling", run("sprak('flame', target)").error());
        assertEquals("a text is needed here, not nothing", run("spark()").error());
        assertEquals(2, run("wait(1)\nwhile true do end\n").line());
    }

    @Test void compiledChunksAndDeepNestingAreRefused() {
        assertFalse(run("\u001bLuaR").ok());
        assertFalse(run("x = " + "(".repeat(7000) + "1" + ")".repeat(7000)).ok());
        assertFalse(run("x = " + "{".repeat(7000) + "}".repeat(7000)).ok());
        assertFalse(run("-".repeat(Script.MAX_SOURCE + 1)).ok());
    }

    @Test void knobsAreFoundAndSet() {
        String s = "-- my move\nlocal color = \"gold\" -- Colour\nlocal n = 12 -- Sparks (1 to 30)\nlocal fx = \"fire_burst\" -- Hit effect\nlocal quiet = 3\nlocal late = 1 -- not a knob, code came before\n";
        var knobs = Knob.of(s, CATALOG);
        assertEquals(List.of("color", "n", "fx"), knobs.stream().map(Knob::name).toList());
        assertEquals("Sparks", knobs.get(1).label());
        assertEquals("30", knobs.get(1).notch(20));
        assertEquals("16", new Knob(0, "n", "30", "x", Knob.Kind.NUMBER, 1, 30).notch(10));
        assertEquals(100, new Knob(0, "n", "30", "x", Knob.Kind.NUMBER, 1, 30).percent());
        assertEquals("1.1", new Knob(0, "n", "1", "x", Knob.Kind.NUMBER, 0, 2).notch(11));
        assertTrue(knobs.get(1).set(s, "20", CATALOG).contains("local n = 20 -- Sparks (1 to 30)"));
        assertTrue(knobs.get(0).set(s, "#112233", CATALOG).contains("\"#112233\" -- Colour"));
        assertEquals(s, knobs.get(1).set(s, "31", CATALOG));
        assertEquals(s, knobs.get(0).set(s, "red\" os.exit() --", CATALOG));
        assertEquals(s, knobs.get(2).set(s, "nope", CATALOG));
    }
}
