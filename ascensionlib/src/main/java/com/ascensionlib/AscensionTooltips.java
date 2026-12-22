package com.ascensionlib;

import com.ascensionlib.charter.ItemTooltip;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Item tooltips in the Route Charter's look, for the other Snobblemon mods. They have no compile dependency on this one and call
 * {@link #item} by reflection, so its name and parameters must not change. The pictures are in AscensionLib's part of the server resource pack.
 */
public final class AscensionTooltips {
    private AscensionTooltips() {}

    /**
     * The lore lines of an item. Anything may be null or empty to leave it out.
     *
     * @param badge  a rarity (common, uncommon, rare, epic, legendary or mythical, which read as the Pokemon rarities do), a type, or one of
     *               BADGES in tools/tooltip_art.py; an unknown one is left out
     * @param kind   what sort of item it is, at the right of the badge
     * @param uses   the table, each row as "what it is used for|what that gives"
     * @param notes  plain lines under the table, wrapped when long
     * @param hint   how to use it, in yellow
     * @param held   the last line, in grey, such as "Tradable"
     */
    public static List<Component> item(String badge, String kind, List<String> uses, List<String> notes, String hint, String held) {
        var rows = new ArrayList<CurrencyItems.Use>();
        if (uses != null) for (var use : uses) {
            int bar = use.indexOf('|');
            rows.add(bar < 0 ? new CurrencyItems.Use(use, "") : new CurrencyItems.Use(use.substring(0, bar), use.substring(bar + 1)));
        }
        return ItemTooltip.build(badge, kind, rows, notes == null ? List.of() : notes, hint, held);
    }

    /** The lore of a wallet material as loot ("resonance_dust"), or an empty list when there is no such material. */
    public static List<Component> material(String id) {
        try {
            return ItemTooltip.material(MaterialId.fromId(id), false);
        } catch (IllegalArgumentException unknown) {
            return List.of();
        }
    }
}
