package com.ascensionlib.charter;

import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * The Charter's kind of tooltip for every other item: a rarity badge and what kind of item it is, a striped table of what it is used for and what
 * that gives, plain notes, then how it is held. AscensionLib's own words are in design/currency-items.json; tools/tooltip_art.py lays the same
 * lines out for the loot tables, and CurrencyLootTablesTest checks the two agree. Other mods come in through {@code AscensionTooltips}.
 */
public final class ItemTooltip {
    static final int HINT = 0xFFE27A;
    /** The gap kept between a row's two halves. */
    private static final int GAP = 6;

    private ItemTooltip() {}

    /** A wallet material: a voucher, or loot that joins the wallet by itself. */
    public static List<Component> material(MaterialId material, boolean voucher) {
        if (CharterRules.MATERIALS.contains(material)) return CharterTooltip.material(material);
        var spec = CurrencyItems.spec(material);
        String hint = null, held;
        if (material == MaterialId.COSMIC_CANDY) {
            held = "Tradable";
        } else if (voucher) {
            hint = "Right-click to deposit";
            held = "Tradable";
        } else {
            held = spec.tradable() ? "Tradable \u00b7 joins your wallet" : "Bound to you \u00b7 joins your wallet";
        }
        return build(spec.rarity(), spec.kind(), spec.words().uses(), spec.words().notes(), hint, held);
    }

    /** A tool or a ticket. */
    public static List<Component> tool(CurrencyItems.DexSpec spec) {
        return build(spec.rarity(), spec.kind(), spec.words().uses(), spec.words().notes(), null, null);
    }

    /**
     * Lays an item out. Every part may be left out (null or empty). Words that do not fit are wrapped, and a row whose halves would touch is
     * split over two lines, so no text a caller passes can run out of the box.
     */
    public static List<Component> build(String rarity, String kind, List<CurrencyItems.Use> uses, List<String> notes, String hint, String held) {
        var lore = new ArrayList<Component>();
        var top = new TooltipLine();
        boolean badge = rarity != null && TooltipLine.glyphs().containsKey("chip_" + rarity);
        if (badge) top.picture(0, "chip_" + rarity);
        int room = TooltipLine.WIDTH - (badge ? TooltipLine.glyph("chip_" + rarity).advance() + GAP : 0);
        if (kind != null && !kind.isBlank()) top.textRight(wrap(kind, room).getFirst(), CharterTooltip.MUTED);
        if (badge || kind != null && !kind.isBlank()) lore.add(top.build());
        if (!uses.isEmpty()) {
            lore.add(new TooltipLine().picture(0, "chip_use").pictureRight("chip_get").build());
            int index = 0;
            for (var use : uses) {
                String on = plain(use.on()), gives = plain(use.gives());
                if (TooltipLine.advance(on) + GAP + TooltipLine.advance(gives) <= TooltipLine.WIDTH) {
                    lore.add(CharterTooltip.row(index).text(1, on, CharterTooltip.WHITE).textRight(gives, CharterTooltip.GET).build());
                } else {
                    for (var part : wrap(on, TooltipLine.WIDTH - 1)) lore.add(CharterTooltip.row(index).text(1, part, CharterTooltip.WHITE).build());
                    for (var part : wrap(gives, TooltipLine.WIDTH - 1)) lore.add(CharterTooltip.row(index).textRight(part, CharterTooltip.GET).build());
                }
                index++;
            }
        }
        for (var note : notes) say(lore, note, CharterTooltip.MUTED);
        if (hint != null) say(lore, hint, HINT);
        if (held != null) say(lore, held, CharterTooltip.FAINT);
        return lore;
    }

    private static void say(List<Component> lore, String text, int color) {
        for (var part : wrap(text, TooltipLine.WIDTH)) lore.add(new TooltipLine().text(0, part, color).build());
    }

    /** Whole words to a line; a word longer than the line is cut into pieces. Always at least one line. */
    static List<String> wrap(String text, int width) {
        var lines = new ArrayList<String>();
        var line = new StringBuilder();
        for (var word : plain(text).trim().split(" +")) {
            if (!line.isEmpty() && TooltipLine.advance(line + " " + word) > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            for (char c : word.toCharArray()) {
                if (TooltipLine.advance(line.toString() + c) > width) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                line.append(c);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    /** Only letters whose width is known: accents are dropped, and anything else unknown becomes a question mark. */
    private static String plain(String text) {
        var out = new StringBuilder();
        for (char c : java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).toCharArray()) {
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (c >= ' ' && c <= '~' || c == '\u00b7') out.append(c);
            else if (c == '\u2019' || c == '\u2018') out.append('\'');
            else if (c == '\u2013' || c == '\u2014') out.append('-');
            else out.append(Character.isWhitespace(c) ? ' ' : '?');
        }
        return out.toString();
    }
}
