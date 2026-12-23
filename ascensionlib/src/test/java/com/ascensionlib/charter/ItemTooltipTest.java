package com.ascensionlib.charter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ascensionlib.AscensionTooltips;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ItemTooltipTest {
    private static List<String> read(List<Component> lore) { return lore.stream().map(CharterTooltipTest::check).toList(); }

    @Test
    void everyMaterialFitsAndSaysWhatItIsFor() {
        for (var material : MaterialId.values()) {
            var spec = CurrencyItems.spec(material);
            for (boolean voucher : new boolean[] {false, true}) {
                var lines = read(ItemTooltip.material(material, voucher));
                if (CharterRules.MATERIALS.contains(material)) continue;
                assertTrue(lines.getFirst().equals(spec.kind() + "|"), material.id());
                assertTrue(!spec.words().uses().isEmpty(), material.id() + " needs a use");
                // the catalog's rows are written to fit: badge, headings, one line each for the uses and notes, and how it is held
                boolean hint = voucher && material != MaterialId.COSMIC_CANDY;
                assertEquals(3 + spec.words().uses().size() + spec.words().notes().size() + (hint ? 1 : 0), lines.size(), material.id());
                assertEquals(!spec.tradable() && !voucher, lines.getLast().startsWith("Bound to you"), material.id());
            }
        }
    }

    @Test
    void everyToolAndTicketFits() {
        for (var spec : List.of(CurrencyItems.dex(), CurrencyItems.journal(), CurrencyItems.bench(), CurrencyItems.reclaimer(), CurrencyItems.altar(), CurrencyItems.atlas()))
            assertEquals(2 + spec.words().uses().size() + spec.words().notes().size(), read(ItemTooltip.tool(spec)).size(), spec.name());
        for (var ticket : CurrencyItems.tickets().entrySet()) {
            var lines = read(ItemTooltip.tool(ticket.getValue()));
            assertEquals("Next catch|at least " + ticket.getKey().displayName() + "|", lines.get(3));
        }
        assertEquals("Next catch|at least Awakened|", read(ItemTooltip.tool(CurrencyItems.ticket(Rarity.LEGENDARY))).get(3));
    }

    @Test
    void theBadgesOtherModsNameExist() {
        for (var badge : List.of("raid_starter", "raid_powerhouse", "raid_legendary", "raid_mythical", "held", "tool", "choice", "random", "mystery"))
            TooltipLine.glyph("chip_" + badge);
        assertEquals(ItemTooltip.material(MaterialId.FACET, false), AscensionTooltips.material("facet"));
        assertEquals(List.of(), AscensionTooltips.material("no such material"));
    }

    @Test
    void anyWordsAnotherModPassesStayInTheBox() {
        var lines = read(AscensionTooltips.item("epic", "A kind of item with a very long name that cannot fit beside its badge",
                List.of("Something with a long name|a gain that is far too long to share the line", "No bar"),
                List.of("Pok\u00e9mon\u2019s note \u2013 \u2605", "W".repeat(90)), "Use it", "Held"));
        assertTrue(lines.contains("Pokemon's note - ?|"));
        assertEquals("Held|", lines.getLast());
        assertEquals(List.of(), AscensionTooltips.item(null, null, null, null, null, null));
        assertEquals(1, read(AscensionTooltips.item("no such rarity", "Coin", null, null, null, null)).size());
    }
}
