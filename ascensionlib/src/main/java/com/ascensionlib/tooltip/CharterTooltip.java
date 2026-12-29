package com.ascensionlib.tooltip;

import com.cobbleascend.domain.v1.Charter;
import com.cobbleascend.domain.v1.CharterCorruption;
import com.cobbleascend.domain.v1.CharterCost;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * The tooltips of a Route Charter and its three materials: "you face" on the left, "you get" on the right, one line for each thing the run takes
 * and what it pays for it. Modifier names are not shown; the line says what the modifier does, and four small bars say its level.
 */
public final class CharterTooltip {
    static final int FACE = 0xFFD2C8, GET = 0x7EE08A, GOLD = 0xFFD36B, PURPLE = 0xD9A0FF, HARM = 0xFF8A75, WHITE = 0xFFFFFF;
    static final int MUTED = 0xC4A5A5, FAINT = 0x8F8590;
    /** Where a row's words start: after the level bars. */
    static final int ROW_TEXT = 16;

    /** The level cap from which the Charting Atlas is open to a player. */
    public static final int OPENS_AT = 85;

    private CharterTooltip() {}

    public static List<Component> charter(Charter charter, CharterRun run, CharterRules rules) {
        var lore = new ArrayList<Component>();
        var chips = new TooltipLine().picture(0, "chip_" + charter.type());
        var corruption = charter.corruption();
        if (corruption != null) chips.picture(TooltipLine.glyph("chip_" + charter.type()).advance() + 2, "chip_" + corruption.id());
        for (int tier = 0; tier < Charter.MAX_TIER; tier++)
            chips.picture(TooltipLine.WIDTH - 25 + tier * 9, tier < charter.tier() ? "pip_full" : "pip_empty");
        lore.add(chips.build());
        var stats = new TooltipLine();
        stat(stats, 0, "icon_wild", Integer.toString(run.wilds()));
        stat(stats, 44, "icon_catches", Integer.toString(run.catches()));
        stat(stats, 88, "icon_rarity", CharterRules.halves(run.rarityHalves()));
        stat(stats, 132, "icon_boss", run.bossPercent() + "%");
        lore.add(stats.build());
        lore.add(new TooltipLine().picture(0, "chip_face").pictureRight("chip_get").build());
        int rows = 0;
        for (var modifier : charter.modifiers()) {
            var line = rules.line(modifier);
            lore.add(row(rows++).picture(1, "level_" + modifier.level()).text(ROW_TEXT, line.price(), FACE).textRight(line.reward(), GET).build());
        }
        if (corruption == CharterCorruption.EVENED) {           // the bad outcome: it takes and pays nothing back
            lore.add(row(rows++).text(ROW_TEXT, "No traits or stars", HARM).build());
            lore.add(row(rows).text(ROW_TEXT, "Levels are capped", HARM).build());
        }
        if (charter.unique() != null) {
            var line = charter.unique().line();
            lore.add(new TooltipLine().picture(-1, "stripe_gold").picture(2, "icon_spark").text(ROW_TEXT, line.price(), GOLD)
                    .textRight(line.reward(), GET).build());
        }
        // the rows above do not explain the jump an Ascended Charter took, so say which number it was
        if (charter.granted() != null)
            lore.add(new TooltipLine().text(0, "Ascended: " + switch (charter.granted()) {
                case RARITY -> "highest rarity tier";
                case WILDS -> "most wild Pokemon";
                case CATCHES -> "most catches";
            }, PURPLE).build());
        return lore;
    }

    /** The last row of a free Charter. */
    public static Component bound() { return new TooltipLine().text(0, "Free: works only for its owner", GOLD).build(); }

    /** A Charter's last rows for whoever has not beaten the Elite Four, or has beaten it ({@code cap}) and never opened a gate; nothing for everybody else. */
    public static List<Component> hint(int cap, boolean opened) {
        return cap < OPENS_AT ? words("Opens after the Elite Four.", GOLD) : opened ? List.of() : words("Goes on the Charting Atlas in the Observatory.", GOLD);
    }

    private static List<Component> words(String text, int color) {
        return ItemTooltip.wrap(text, TooltipLine.WIDTH).stream().map(line -> new TooltipLine().text(0, line, color).build()).toList();
    }

    /** A material's tooltip: what each use spends and what it does. Only for {@link CharterRules#MATERIALS}. */
    public static List<Component> material(MaterialId material) {
        var rules = Rules.INSTANCE;
        var lore = new ArrayList<Component>();
        lore.add(new TooltipLine().picture(0, "chip_" + CurrencyItems.spec(material).rarity()).build());
        lore.add(new TooltipLine().picture(0, "chip_spend").pictureRight("chip_get").build());
        String gist;
        var notes = switch (material) {
            case SURVEYORS_INK -> {
                lore.add(use(0, rules.rerollCost(null), "ink", "all new modifiers"));
                lore.add(use(1, rules.rerollCost(0), "ink", "keep one of them"));
                gist = "Rolls a Charter's rules again. The map stays the same.";
                yield List.<String>of();
            }
            case CARTOGRAPHERS_SEAL -> {
                lore.add(use(0, rules.upgradeCost(), "seal", "one tier higher"));
                gist = "Lifts a Charter one tier. Higher tiers reach further islands.";
                yield List.of("Adds one more modifier.");
            }
            case BLACK_INK -> {
                lore.add(use(0, rules.corruptCost(), "ink", "one last gamble"));
                gist = "A gamble. It can destroy the Charter.";
                yield List.of("It may warp, even out,", "ascend or be destroyed.");
            }
            default -> throw new IllegalArgumentException("Not a Charter material: " + material.id());
        };
        for (var note : notes) lore.add(new TooltipLine().text(0, note, MUTED).build());
        lore.addAll(words(gist, GOLD));
        lore.add(new TooltipLine().text(0, "Tradable · spent from the stack", FAINT).build());
        return lore;
    }

    private static void stat(TooltipLine line, int column, String icon, String value) {
        line.picture(column, icon).text(column + 10, value, WHITE);
    }

    /** A row of the table; every other one sits on a darker stripe. */
    static TooltipLine row(int index) {
        var line = new TooltipLine();
        return index % 2 == 0 ? line.picture(-1, "stripe_row") : line;
    }

    private static Component use(int index, CharterCost cost, String noun, String gain) {
        var spend = cost.count() + " " + noun + (cost.count() == 1 ? "" : "s");
        return row(index).text(1, spend, WHITE).textRight(gain, GET).build();
    }

    /** The catalog the material tooltips quote their costs from, read once. */
    private static final class Rules {
        private static final CharterRules INSTANCE = CharterRules.defaults();
    }
}
