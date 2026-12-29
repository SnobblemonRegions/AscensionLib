package com.ascensionlib.wallet;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.tooltip.ItemTooltip;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import java.util.List;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** The loot tables are generated from design/currency-items.json by tools/build_resourcepack.py; this keeps them from drifting from what the Java builds. */
class CurrencyLootTablesTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void everyMaterialHasALootTableMatchingItsItemSpec() throws Exception {
        for (var material : MaterialId.values()) {
            var spec = CurrencyItems.spec(material);
            var stream = getClass().getResourceAsStream("/data/ascensionlib/loot_table/currency/" + material.id() + ".json");
            if (CharterRules.ITEMS_ONLY.contains(material)) {
                assertNull(stream, material.id() + " is only ever a voucher item: a loose one would be absorbed into the wallet");
                continue;
            }
            assertNotNull(stream, "Missing loot table for " + material.id() + "; run tools/build_resourcepack.py");
            var table = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var entry = table.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject();
            assertEquals(spec.baseItem(), entry.get("name").getAsString());
            var components = entry.getAsJsonArray("functions").get(0).getAsJsonObject().getAsJsonObject("components");
            assertEquals(material.id(), components.getAsJsonObject("minecraft:custom_data").getAsJsonObject(CurrencyItems.TAG).get("material").getAsString());
            assertEquals(spec.model(), components.get("minecraft:custom_model_data").getAsInt());
            assertTrue(components.get("minecraft:custom_name").getAsString().contains(spec.name()));
            var lore = components.getAsJsonArray("minecraft:lore");
            var expected = ItemTooltip.material(material, false);
            assertEquals(expected.size(), lore.size(), material.id());
            for (int i = 0; i < expected.size(); i++)
                assertEquals(drawn(expected.get(i)), drawn(Component.Serializer.fromJson(lore.get(i).getAsString(), RegistryAccess.EMPTY)), material.id() + " line " + i);
            assertFalse(components.getAsJsonObject("minecraft:custom_data").getAsJsonObject(CurrencyItems.TAG).has(CurrencyItems.BATCH_KEY), "A loot table makes loot form, never a voucher");
        }
    }

    /** A line as the game draws it: each run of text with its colour, font and slant. */
    private static List<String> drawn(Component line) {
        var out = new java.util.ArrayList<String>();
        line.visit((style, text) -> {
            if (!text.isEmpty()) out.add(text + " " + style.getColor() + " " + style.getFont() + " " + style.isItalic());
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    @Test void everyMaterialHasAnIcon() {
        for (var material : MaterialId.values())
            assertTrue(java.nio.file.Files.exists(java.nio.file.Path.of("..", "art", "icons", material.id() + ".png")), "Missing icon for " + material.id());
    }
}
