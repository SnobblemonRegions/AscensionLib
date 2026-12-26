package com.ascensionlib.signature.lua;

import com.ascensionlib.signature.lua.Timeline.Event;
import com.ascensionlib.signature.lua.Timeline.Kind;
import com.ascensionlib.signature.lua.Timeline.Place;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import org.luaj.vm2.Globals;
import org.luaj.vm2.Lua;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.VarArgFunction;

/**
 * Runs a player's animation script and writes down what it did. The script never touches the game: it only fills a {@link Timeline}, and {@code wait}
 * moves a counter instead of a clock. So a script is run once, away from the server thread, and what plays in battles is the list.
 *
 * <p>Players write these, so the script is treated as hostile. It gets its own small set of functions and nothing of Java, files, loading, or the
 * string library; compiled chunks are refused; and it is stopped after {@value #STEPS} instructions, {@value #DEPTH} nested calls, or a text longer than
 * {@value #TEXT}. The stop is a Java Error, which no Lua code can catch.
 */
public final class Script {
    private Script() {}

    public static final int MAX_SOURCE = 16_000, STEPS = 300_000, DEPTH = 100, TEXT = 2_000;
    public static final int MAX_EVENTS = 900, MAX_PER_TICK = 60, MAX_SOUNDS = 20, MAX_POSES = 6, MAX_TICKS = 100, MAX_IMPACT = 60;
    /** Drawn particles cost a client more than dust; a pop counts as {@value #POP_COUNTS}. */
    public static final int MAX_DRAWN = 320, MAX_DRAWN_PER_TICK = 24, POP_COUNTS = 4;
    public static final double MAX_OFFSET = 8;

    /** @param error what to tell the author, or ""; with an error there is no timeline */
    public record Result(Timeline timeline, String error, int line) {
        public boolean ok() { return error.isEmpty(); }
    }

    private static final class Stop extends Error {
        final int line;
        Stop(String why, int line) { super(why, null, false, false); this.line = line; }
    }

    /** Runs it as a hit or as a miss. The same script and seed always give the same timeline. */
    public static Result run(String source, Catalog catalog, boolean missed, long seed) {
        if (source.length() > MAX_SOURCE) return new Result(null, "The script is longer than " + MAX_SOURCE + " characters.", 0);
        var run = new Run(catalog, new Random(seed));
        try {
            return new Result(run.go(source, missed), "", 0);
        } catch (Stop stop) {
            return new Result(null, stop.getMessage(), stop.line);
        } catch (LuaError e) {
            return failed(String.valueOf(e.getMessage()));
        } catch (StackOverflowError deep) {
            return new Result(null, "The script is nested too deeply.", 0);
        } catch (RuntimeException e) {
            return new Result(null, "The script could not be run.", 0);
        }
    }

    /** "move:12 message" or "move:12: message", as LuaJ words it, into a line and a message. */
    private static Result failed(String text) {
        var m = java.util.regex.Pattern.compile("^(?:org\\.luaj\\.vm2\\.LuaError: )?(?:\\[string \")?move(?:\"\\])?:(\\d+):?\\s*(.*)$").matcher(text.lines().findFirst().orElse("").strip());
        int line = 0;
        String msg = text.lines().findFirst().orElse("").strip();
        while (m.matches()) {
            line = Integer.parseInt(m.group(1));
            msg = m.group(2);
            m.reset(msg);
        }
        msg = plain(msg).replaceAll("[^\\x20-\\x7e]", "?");
        return new Result(null, msg.length() > 160 ? msg.substring(0, 160) : msg.isBlank() ? "Something is wrong here." : msg, line);
    }

    /** LuaJ's own words, said so that someone who never wrote code can act on them. */
    private static String plain(String msg) {
        if (msg.startsWith("'<eos>' expected")) return "there is one \"end\" too many";
        if (msg.startsWith("attempt to call nil")) return "this calls something that does not exist; check the spelling";
        if (msg.contains("expected, got nil") && msg.startsWith("index")) return "this uses a part of something that does not exist";
        if (msg.startsWith("unfinished string")) return "a text is missing its closing quote";
        if (msg.startsWith("syntax error")) return "this line is not complete, or a word is misspelled";
        if (msg.contains("attempt to perform arithmetic") || msg.contains("attempt to compare")) return "only numbers can be calculated with or compared";
        var odd = java.util.regex.Pattern.compile("^unexpected symbol \\d+ \\((.*)\\)$").matcher(msg);
        if (odd.matches()) return "\"" + odd.group(1) + "\" does not belong here";
        var open = java.util.regex.Pattern.compile("^'(.+?)' expected(?: \\(to close '(.+?)' at line (\\d+)\\))?$").matcher(msg);
        if (open.matches()) return "\"" + open.group(1) + "\" is missing here" + (open.group(2) == null ? "" : ", to close the \"" + open.group(2) + "\" on line " + open.group(3));
        var kind = java.util.regex.Pattern.compile("^bad argument: (\\w+) expected, got (.+)$").matcher(msg);
        if (kind.matches()) return "a " + kind.group(1).replace("string", "text") + " is needed here, not " + kind.group(2).replace("nil", "nothing").replace("string", "a text").replace("table", "a place or list").replace("number", "a number");
        return msg;
    }

    private static final class Guard extends DebugLib {
        private int steps, depth;
        private final LuaClosure[] calls = new LuaClosure[DEPTH + 1];
        private final LuaValue[][] stacks = new LuaValue[DEPTH + 1][];
        private int pc;

        @Override public void onCall(LuaFunction f) {}

        @Override public void onCall(LuaClosure c, Varargs args, LuaValue[] stack) {
            if (depth >= DEPTH) throw new Stop("Functions call each other too deeply.", line());
            calls[++depth] = c;
            stacks[depth] = stack;
        }

        @Override public void onReturn() { if (depth > 0) { calls[depth] = null; stacks[depth--] = null; } }

        @Override public String traceback(int level) { return ""; }

        @Override public void onInstruction(int pc, Varargs v, int top) {
            this.pc = pc;
            if (++steps > STEPS) throw new Stop("The script runs too long. Look for a loop that never ends.", line());
            var c = calls[depth];
            int i = c.p.code[pc];
            switch (Lua.GET_OPCODE(i)) {
                case Lua.OP_CONCAT -> {
                    long size = 0;
                    for (int r = Lua.GETARG_B(i); r <= Lua.GETARG_C(i); r++) size += stacks[depth][r].isstring() ? stacks[depth][r].checkstring().length() : 0;
                    if (size > TEXT) throw new Stop("That text gets too long.", line());
                }
                // text has no methods here, whatever another mod in the same game may have given it
                case Lua.OP_GETTABLE, Lua.OP_SELF -> { if (stacks[depth][Lua.GETARG_B(i)].type() == LuaValue.TSTRING) throw new Stop("Text has no functions here.", line()); }
                case Lua.OP_GETTABUP -> { if (c.upValues[Lua.GETARG_B(i)].getValue().type() == LuaValue.TSTRING) throw new Stop("Text has no functions here.", line()); }
                default -> { }
            }
        }

        int line() {
            var c = calls[depth];
            return c == null || c.p.lineinfo == null || pc >= c.p.lineinfo.length ? 0 : c.p.lineinfo[pc];
        }
    }

    private static final class Run {
        private final Catalog catalog;
        private final Random random;
        private final Guard guard = new Guard();
        private final List<Event> events = new ArrayList<>();
        private final int[] perTick = new int[MAX_TICKS + 1];
        private final List<String> printed = new ArrayList<>();
        private final int[] drawnPerTick = new int[MAX_TICKS + 1];
        private int now, end, impact = -1, sounds, poses, drawn;

        Run(Catalog catalog, Random random) { this.catalog = catalog; this.random = random; }

        Timeline go(String source, boolean missed) {
            var base = new Globals();
            base.load(new BaseLib());
            // the script's surroundings must be a Globals themselves: LuaJ takes the guard from there, and runs unguarded without one
            var env = new Globals();
            LuaC.install(env);
            env.debuglib = guard;
            for (var name : List.of("type", "tostring", "tonumber", "ipairs", "pairs", "next", "select", "assert", "error")) env.set(name, base.get(name));
            env.set("missed", LuaValue.valueOf(missed));
            env.set("user", place(new Place(0, 0, 0, 0)));
            env.set("target", place(new Place(1, 0, 0, 0)));
            math(env);
            shapes(env);
            actions(env);
            // text only: a compiled chunk could break the rules the compiler keeps
            env.load(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), "move", "t", env).invoke();
            end = Math.max(end, now);
            if (impact < 0) impact = Math.min(end, MAX_IMPACT);
            events.sort(Comparator.comparingInt(Event::tick));
            return new Timeline(List.copyOf(events), impact, end, List.copyOf(printed));
        }

        private void actions(LuaTable env) {
            def(env, "wait", a -> {
                int t = a.checkint(1);
                if (t < 0) throw new LuaError("wait needs a number from 0 up");
                if (t > MAX_TICKS || now + t > MAX_TICKS) throw new LuaError("the animation is longer than " + MAX_TICKS + " ticks (5 seconds)");
                now += t;
                end = Math.max(end, now);
                return LuaValue.NONE;
            });
            def(env, "spark", a -> {
                String effect = known(a.checkjstring(1), catalog.effects(), "effect");
                for (var p : places(a.arg(2))) add(new Event(now, Kind.SPARK, effect, p, 0, 0, 1, 0));
                return LuaValue.NONE;
            });
            def(env, "dust", a -> {
                String c = a.checkjstring(1);
                int color = Catalog.color(c);
                if (color < 0) throw new LuaError("there is no colour \"" + clip(c) + "\"; use a name like \"gold\" or \"#ffcc00\"");
                double size = in(a.checkdouble(2), 0.2, 4, "size");
                int count = (int) in(a.optdouble(4, 1), 1, 30, "count");
                double spread = in(a.optdouble(5, 0), 0, 3, "spread");
                for (var p : places(a.arg(3))) add(new Event(now, Kind.DUST, "", p, color, size, count, spread));
                return LuaValue.NONE;
            });
            // show(shape, colour, size, place): one drawn particle at each place; pop(...): a handful that fly apart
            def(env, "show", a -> drawn(a, Kind.SHOW));
            def(env, "pop", a -> drawn(a, Kind.POP));
            def(env, "sound", a -> {
                String s = known(a.checkjstring(1), catalog.sounds(), "sound");
                if (++sounds > MAX_SOUNDS) throw new LuaError("at most " + MAX_SOUNDS + " sounds");
                Place at = a.arg(4).isnil() ? new Place(0.5, 0, 0, 0) : one(a.arg(4));
                add(new Event(now, Kind.SOUND, s, at, 0, in(a.optdouble(3, 0.8), 0, 1, "volume"), 1, in(a.optdouble(2, 1), 0.5, 2, "pitch")));
                return LuaValue.NONE;
            });
            def(env, "animate", a -> {
                String pose = known(a.checkjstring(2), java.util.Set.copyOf(Catalog.POSES), "pose");
                if (++poses > MAX_POSES) throw new LuaError("at most " + MAX_POSES + " poses");
                add(new Event(now, Kind.POSE, pose, new Place(one(a.arg(1)).along() < 0.5 ? 0 : 1, 0, 0, 0), 0, 0, 1, 0));
                return LuaValue.NONE;
            });
            def(env, "impact", a -> {
                if (now > MAX_IMPACT) throw new LuaError("the hit must land within " + MAX_IMPACT + " ticks (3 seconds)");
                if (impact < 0) impact = now;
                return LuaValue.NONE;
            });
            def(env, "together", a -> {
                // together(f, g, ...) or together(list of functions)
                boolean list = a.arg(1).istable();
                int from = now, last = now, n = Math.min(MAX_PER_TICK, list ? a.arg(1).length() : a.narg());
                for (int i = 1; i <= n; i++) {
                    now = from;
                    (list ? a.arg(1).get(i) : a.arg(i)).checkfunction().call();
                    last = Math.max(last, now);
                }
                now = last;
                return LuaValue.NONE;
            });
            def(env, "print", a -> {
                if (printed.size() < 10) printed.add(clip(a.arg(1).tojstring()));
                return LuaValue.NONE;
            });
        }

        private Varargs drawn(Varargs a, Kind kind) {
            String shape = a.checkjstring(1), c = a.checkjstring(2);
            if (Sprites.shape(shape) == null) throw new LuaError("there is no particle \"" + clip(shape) + "\"; use one like \"star\", \"fire\" or \"leaf\"");
            int color = Catalog.color(c), counts = kind == Kind.POP ? POP_COUNTS : 1;
            if (color < 0) throw new LuaError("there is no colour \"" + clip(c) + "\"; use a name like \"gold\" or \"#ffcc00\"");
            double size = in(a.checkdouble(3), 0.2, 4, "size");
            for (var p : places(a.arg(4))) {
                if ((drawn += counts) > MAX_DRAWN) throw new LuaError("too many drawn particles; at most " + MAX_DRAWN + ", and each pop counts as " + POP_COUNTS);
                if ((drawnPerTick[now] += counts) > MAX_DRAWN_PER_TICK) throw new LuaError("too many drawn particles at once; at most " + MAX_DRAWN_PER_TICK + ", and each pop counts as " + POP_COUNTS);
                add(new Event(now, kind, shape, p, color, size, 1, 0));
            }
            return LuaValue.NONE;
        }

        private void shapes(LuaTable env) {
            // at(along, side, up, forward): any place; near(who, side, up, forward): blocks away from one
            def(env, "at", a -> place(checked(a.checkdouble(1), a.optdouble(2, 0), a.optdouble(3, 0), a.optdouble(4, 0))));
            def(env, "near", a -> { var p = one(a.arg(1)); return place(checked(p.along(), p.side() + a.optdouble(2, 0), p.up() + a.optdouble(3, 0), p.forward() + a.optdouble(4, 0))); });
            def(env, "line", a -> {
                int n = count(a, 1);
                Place f = one(a.arg(2)), t = one(a.arg(3));
                return list(n, i -> mix(f, t, n == 1 ? 1 : (double) i / (n - 1)));
            });
            // circle lies flat like a pool; ring stands up facing the line, like a hoop to fly through
            def(env, "circle", a -> around(a, true));
            def(env, "ring", a -> around(a, false));
            def(env, "spiral", a -> {
                int n = count(a, 1);
                double r = in(a.checkdouble(2), 0, MAX_OFFSET, "radius"), turns = in(a.checkdouble(3), -20, 20, "turns");
                Place f = one(a.arg(4)), t = one(a.arg(5));
                return list(n, i -> {
                    double k = n == 1 ? 1 : (double) i / (n - 1), w = 2 * Math.PI * turns * k;
                    var p = mix(f, t, k);
                    return checked(p.along(), p.side() + r * Math.cos(w), p.up() + r * Math.sin(w), p.forward());
                });
            });
            def(env, "burst", a -> {
                int n = count(a, 1);
                double r = in(a.checkdouble(2), 0, MAX_OFFSET, "radius");
                Place c = one(a.arg(3));
                return list(n, i -> {
                    double x = random.nextGaussian(), y = random.nextGaussian(), z = random.nextGaussian(), l = Math.max(1e-6, Math.sqrt(x * x + y * y + z * z));
                    return checked(c.along(), c.side() + r * x / l, c.up() + r * y / l, c.forward() + r * z / l);
                });
            });
        }

        private Varargs around(Varargs a, boolean flat) {
            int n = count(a, 1);
            double r = in(a.checkdouble(2), 0, MAX_OFFSET, "radius"), start = a.optdouble(4, 0) * 2 * Math.PI;
            Place c = one(a.arg(3));
            return list(n, i -> {
                double w = start + 2 * Math.PI * i / n;
                return flat ? checked(c.along(), c.side() + r * Math.cos(w), c.up(), c.forward() + r * Math.sin(w)) : checked(c.along(), c.side() + r * Math.cos(w), c.up() + r * Math.sin(w), c.forward());
            });
        }

        private void math(LuaTable env) {
            var m = new LuaTable();
            m.set("pi", LuaValue.valueOf(Math.PI));
            num(m, "sin", Math::sin);
            num(m, "cos", Math::cos);
            num(m, "abs", Math::abs);
            num(m, "floor", Math::floor);
            num(m, "ceil", Math::ceil);
            num(m, "sqrt", Math::sqrt);
            def(m, "min", a -> { double v = a.checkdouble(1); for (int i = 2; i <= a.narg(); i++) v = Math.min(v, a.checkdouble(i)); return LuaValue.valueOf(v); });
            def(m, "max", a -> { double v = a.checkdouble(1); for (int i = 2; i <= a.narg(); i++) v = Math.max(v, a.checkdouble(i)); return LuaValue.valueOf(v); });
            env.set("math", m);
            // random(a, b): any number between the two; a fresh script run always draws the same ones
            def(env, "random", a -> { double lo = a.optdouble(1, 0), hi = a.optdouble(2, a.arg(1).isnil() ? 1 : 0); return LuaValue.valueOf(lo + (hi - lo) * random.nextDouble()); });
            var t = new LuaTable();
            def(t, "insert", a -> { var list = a.checktable(1); list.set(list.length() + 1, a.arg(2)); return LuaValue.NONE; });
            env.set("table", t);
        }

        private void add(Event e) {
            if (events.size() >= MAX_EVENTS) throw new LuaError("the animation uses more than " + MAX_EVENTS + " particles");
            if (e.kind() != Kind.SOUND && e.kind() != Kind.POSE && ++perTick[e.tick()] > MAX_PER_TICK) throw new LuaError("more than " + MAX_PER_TICK + " particles at once; put a wait(1) between them");
            events.add(e);
        }

        private int count(Varargs a, int i) { return (int) in(a.checkdouble(i), 1, MAX_PER_TICK, "number of points"); }

        private List<Place> places(LuaValue v) {
            if (!v.istable()) throw new LuaError("a place is missing; use target, user, at(...) or a shape like circle(...)");
            if (!v.get("along").isnil()) return List.of(one(v));
            int n = v.length();
            if (n > MAX_PER_TICK) throw new LuaError("more than " + MAX_PER_TICK + " places at once");
            var out = new ArrayList<Place>(n);
            for (int i = 1; i <= n; i++) out.add(one(v.get(i)));
            return out;
        }

        private static Place one(LuaValue v) {
            if (!v.istable() || v.get("along").isnil()) throw new LuaError("a place is missing; use target, user or at(...)");
            return checked(v.get("along").checkdouble(), v.get("side").optdouble(0), v.get("up").optdouble(0), v.get("forward").optdouble(0));
        }

        private static Place checked(double along, double side, double up, double forward) {
            in(along, -0.5, 1.5, "place along the way");
            in(side, -MAX_OFFSET, MAX_OFFSET, "side");
            in(up, -MAX_OFFSET, MAX_OFFSET, "up");
            in(forward, -MAX_OFFSET, MAX_OFFSET, "forward");
            return new Place(along, side, up, forward);
        }

        private static Place mix(Place a, Place b, double k) {
            return checked(a.along() + (b.along() - a.along()) * k, a.side() + (b.side() - a.side()) * k, a.up() + (b.up() - a.up()) * k, a.forward() + (b.forward() - a.forward()) * k);
        }

        private static LuaTable place(Place p) {
            var t = new LuaTable();
            t.set("along", p.along());
            t.set("side", p.side());
            t.set("up", p.up());
            t.set("forward", p.forward());
            return t;
        }

        private static LuaTable list(int n, java.util.function.IntFunction<Place> f) {
            var t = new LuaTable();
            for (int i = 0; i < n; i++) t.set(i + 1, place(f.apply(i)));
            return t;
        }

        private static double in(double v, double min, double max, String what) {
            // also refuses "not a number"
            if (!(v >= min && v <= max)) throw new LuaError("the " + what + " must be from " + trim(min) + " to " + trim(max));
            return v;
        }

        private static String trim(double d) { return d == Math.rint(d) ? "" + (long) d : "" + d; }

        private static String known(String name, java.util.Set<String> all, String what) {
            if (!all.contains(name)) throw new LuaError("there is no " + what + " \"" + clip(name) + "\"");
            return name;
        }

        private static String clip(String s) { return s.length() > 60 ? s.substring(0, 60) + "..." : s; }

        private static void num(LuaTable t, String name, java.util.function.DoubleUnaryOperator f) { def(t, name, a -> LuaValue.valueOf(f.applyAsDouble(a.checkdouble(1)))); }

        private static void def(LuaTable t, String name, Function<Varargs, Varargs> f) {
            t.set(name, new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) { return f.apply(args); }
                @Override public String tojstring() { return "function: " + name; }
            });
        }
    }
}
