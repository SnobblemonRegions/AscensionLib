package com.ascensionlib.signature.lua;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A setting a script offers for changing without code: a line {@code local name = value -- Label} before the script's first other code. A number may
 * give its range in the label: {@code -- Sparks (1 to 30)}.
 */
public record Knob(int line, String name, String value, String label, Kind kind, double min, double max) {
    public enum Kind { COLOR, NUMBER, EFFECT, SOUND, SHAPE }

    public static final int MOST = 8, NOTCHES = 20;
    private static final Pattern LINE = Pattern.compile("^(\\s*local\\s+([A-Za-z_]\\w{0,30})\\s*=\\s*)(\"[^\"\\\\]{0,80}\"|-?\\d{1,6}(?:\\.\\d{1,4})?)(\\s*--\\s*(\\S.*))$");
    private static final Pattern RANGE = Pattern.compile("^(.*?)\\s*\\((-?\\d+(?:\\.\\d+)?) to (-?\\d+(?:\\.\\d+)?)\\)$");

    public static List<Knob> of(String script, Catalog catalog) {
        var out = new ArrayList<Knob>();
        String[] lines = script.split("\n", -1);
        for (int i = 0; i < lines.length && out.size() < MOST; i++) {
            String l = lines[i].strip();
            if (l.isEmpty() || l.startsWith("--")) continue;
            Matcher m = LINE.matcher(lines[i]);
            if (!m.matches()) break;
            String raw = m.group(3), label = m.group(5).strip();
            if (raw.startsWith("\"")) {
                String v = raw.substring(1, raw.length() - 1);
                Kind kind = Catalog.color(v) >= 0 ? Kind.COLOR : catalog.effects().contains(v) ? Kind.EFFECT : catalog.sounds().contains(v) ? Kind.SOUND : Sprites.shape(v) != null ? Kind.SHAPE : null;
                if (kind != null) out.add(new Knob(i, m.group(2), v, label, kind, 0, 0));
            } else {
                double min = 0, max = 100;
                Matcher r = RANGE.matcher(label);
                if (r.matches()) { label = r.group(1); min = Double.parseDouble(r.group(2)); max = Double.parseDouble(r.group(3)); }
                if (min < max) out.add(new Knob(i, m.group(2), raw, label, Kind.NUMBER, min, max));
            }
        }
        return out;
    }

    /** Whether the slider keeps to whole numbers: a range written in whole numbers that is not too narrow for it. */
    private boolean whole() { return min == Math.rint(min) && max == Math.rint(max) && max - min >= 3; }

    /** The value at a notch of the page's slider, 0 to {@value #NOTCHES}. */
    public String notch(int n) {
        double v = min + (max - min) * Math.clamp(n, 0, NOTCHES) / NOTCHES;
        String t = String.format(Locale.ROOT, "%.2f", whole() ? Math.rint(v) : v);
        return t.contains(".") ? t.replaceAll("0+$", "").replaceAll("\\.$", "") : t;
    }

    /** Where the value sits in its range, 0 to 100. */
    public double percent() { return kind == Kind.NUMBER ? Math.clamp((Double.parseDouble(value) - min) / (max - min) * 100, 0, 100) : 0; }

    /** Which small picture the page puts in front of the slider, told from the label. */
    public String icon() {
        String l = label.toLowerCase(Locale.ROOT);
        return switch (kind) {
            case COLOR -> "color";
            case EFFECT -> "hit";
            case SOUND -> "sound";
            case SHAPE -> "shape";
            case NUMBER -> has(l, "time", "tick", "wait", "charge") ? "time" : has(l, "speed", "fast") ? "speed" : has(l, "height", "high") ? "height" : has(l, "turn", "spin") ? "turns" : has(l, "jag", "wild") ? "wild"
                    : has(l, "size", "width", "radius", "reach", "wide", "big") ? "size" : "count";
        };
    }

    private static boolean has(String text, String... words) { for (String w : words) if (text.contains(w)) return true; return false; }

    /** The script with the value of every setting line blanked, to tell whether two scripts differ in more than their settings. */
    static String blanked(String script) {
        var out = new ArrayList<String>();
        boolean top = true;
        for (String l : script.split("\n", -1)) {
            Matcher m = top ? LINE.matcher(l) : null;
            if (m != null && m.matches()) out.add(m.group(1) + m.group(4));
            else { if (!l.isBlank() && !l.strip().startsWith("--")) top = false; out.add(l); }
        }
        return String.join("\n", out);
    }

    /** The script with this setting changed, or unchanged when the value does not belong there. */
    public String set(String script, String to, Catalog catalog) {
        boolean ok = switch (kind) {
            case COLOR -> Catalog.color(to) >= 0;
            case EFFECT -> catalog.effects().contains(to);
            case SOUND -> catalog.sounds().contains(to);
            case SHAPE -> Sprites.shape(to) != null;
            case NUMBER -> to.matches("-?\\d{1,6}(\\.\\d{1,4})?") && Double.parseDouble(to) >= min && Double.parseDouble(to) <= max;
        };
        String[] lines = script.split("\n", -1);
        Matcher m = ok && line < lines.length ? LINE.matcher(lines[line]) : null;
        if (m == null || !m.matches()) return script;
        lines[line] = m.group(1) + (kind == Kind.NUMBER ? to : "\"" + to + "\"") + m.group(4);
        return String.join("\n", lines);
    }
}
