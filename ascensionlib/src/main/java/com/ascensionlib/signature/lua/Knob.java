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
    public enum Kind { COLOR, NUMBER, EFFECT, SOUND }

    public static final int MOST = 8;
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
                Kind kind = Catalog.color(v) >= 0 ? Kind.COLOR : catalog.effects().contains(v) ? Kind.EFFECT : catalog.sounds().contains(v) ? Kind.SOUND : null;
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

    /** One step up or down for the page's buttons: twenty steps across the range, whole numbers when the range is wide enough. */
    public String step(int by) {
        double step = max - min >= 10 ? Math.max(1, Math.round((max - min) / 20)) : (max - min) / 20;
        double v = Math.clamp(Double.parseDouble(value) + by * step, min, max);
        String t = String.format(Locale.ROOT, "%.2f", v);
        return t.contains(".") ? t.replaceAll("0+$", "").replaceAll("\\.$", "") : t;
    }

    /** The script with this setting changed, or unchanged when the value does not belong there. */
    public String set(String script, String to, Catalog catalog) {
        boolean ok = switch (kind) {
            case COLOR -> Catalog.color(to) >= 0;
            case EFFECT -> catalog.effects().contains(to);
            case SOUND -> catalog.sounds().contains(to);
            case NUMBER -> to.matches("-?\\d{1,6}(\\.\\d{1,4})?") && Double.parseDouble(to) >= min && Double.parseDouble(to) <= max;
        };
        String[] lines = script.split("\n", -1);
        Matcher m = ok && line < lines.length ? LINE.matcher(lines[line]) : null;
        if (m == null || !m.matches()) return script;
        lines[line] = m.group(1) + (kind == Kind.NUMBER ? to : "\"" + to + "\"") + m.group(4);
        return String.join("\n", lines);
    }
}
