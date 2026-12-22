package com.ascensionlib.charter;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

/**
 * One tooltip line in the {@code ascensionlib:tooltip} font: text and pictures put at chosen pixel columns. The pictures and their widths come
 * from tools/tooltip_art.py, which writes the font into the resource pack and the metrics read here. The server cannot measure text, so letter
 * widths are vanilla's, from the table below; the font takes vanilla's letters only, so Force Unicode does not change them.
 *
 * <p>A player without the server resource pack sees missing-character boxes, as they already see plain paper for the item itself.
 */
final class TooltipLine {
    static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath("ascensionlib", "tooltip");
    /** How far the game moves after each character from space (32) to tilde (126) in the vanilla font. */
    static final String ADVANCES = "42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247";

    record Glyph(String text, int advance) {}

    private static final Map<String, Glyph> GLYPHS = new LinkedHashMap<>();
    static final int WIDTH;

    static {
        var metrics = metrics();
        WIDTH = metrics.get("width").getAsInt();
        for (var entry : metrics.getAsJsonObject("glyphs").entrySet()) {
            var glyph = entry.getValue().getAsJsonObject();
            GLYPHS.put(entry.getKey(), new Glyph(glyph.get("char").getAsString(), glyph.get("advance").getAsInt()));
        }
    }

    private final MutableComponent line = Component.empty()
            .withStyle(Style.EMPTY.withItalic(false).withColor(TextColor.fromRgb(0xFFFFFF)).withFont(FONT));
    private int x;

    static Glyph glyph(String name) {
        var glyph = GLYPHS.get(name);
        if (glyph == null) throw new IllegalArgumentException("No tooltip picture: " + name);
        return glyph;
    }

    static Map<String, Glyph> glyphs() { return java.util.Collections.unmodifiableMap(GLYPHS); }

    /** How wide this text is, counting the one blank column after its last letter. */
    static int advance(String text) {
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '·') total += 2;
            else if (c >= ' ' && c <= '~') total += ADVANCES.charAt(c - ' ') - '0';
            else throw new IllegalArgumentException("No width for the character '" + c + "' in: " + text);
        }
        return total;
    }

    TooltipLine picture(int column, String name) {
        var glyph = glyph(name);
        moveTo(column);
        line.append(Component.literal(glyph.text()));
        x += glyph.advance();
        return this;
    }

    /** A picture whose right edge is the line's right edge. */
    TooltipLine pictureRight(String name) { return picture(WIDTH - glyph(name).advance() + 1, name); }

    TooltipLine text(int column, String text, int color) {
        moveTo(column);
        line.append(Component.literal(text).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color))));
        x += advance(text);
        return this;
    }

    TooltipLine textRight(String text, int color) { return text(WIDTH - advance(text) + 1, text, color); }

    /** The finished line. Every line is made the same width, so the box is exactly as wide as the layout. */
    Component build() {
        moveTo(WIDTH);
        return line;
    }

    /** Moves the cursor with space characters worth powers of two: U+F800 and up go back, U+F810 and up go forward. */
    private void moveTo(int column) {
        int distance = column - x;
        if (distance == 0) return;
        var moves = new StringBuilder();
        char first = distance < 0 ? '\uF800' : '\uF810';
        for (int bit = 8, left = Math.abs(distance); bit >= 0; bit--)
            for (; left >= 1 << bit; left -= 1 << bit) moves.append((char) (first + bit));
        line.append(Component.literal(moves.toString()));
        x = column;
    }

    private static JsonObject metrics() {
        var stream = TooltipLine.class.getResourceAsStream("/data/ascensionlib/tooltip/glyphs.json");
        if (stream == null) throw new IllegalStateException("Missing the tooltip picture widths: run tools/build_resourcepack.py");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read the tooltip picture widths", exception);
        }
    }
}
