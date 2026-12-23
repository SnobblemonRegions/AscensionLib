package com.ascensionlib.charter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobbleascend.domain.Rules;
import com.cobbleascend.domain.v1.Charter;
import com.cobbleascend.domain.v1.CharterCorruption;
import com.cobbleascend.domain.v1.CharterModifier;
import com.cobbleascend.domain.v1.CharterReward;
import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CharterUnique;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

class CharterTooltipTest {
    private static final CharterRules RULES = CharterRules.defaults();
    private static final List<String> MODIFIERS = List.of("blind", "thin_herd", "spooked", "skittish", "few_balls", "short_night");

    /** Reads a finished line the way the game draws it: words must not touch each other, and the line must end at the box's width. */
    static String check(Component line) {
        var pictures = new HashMap<Character, Integer>();
        TooltipLine.glyphs().values().forEach(glyph -> pictures.put(glyph.text().charAt(0), glyph.advance()));
        var words = new ArrayList<int[]>();
        var read = new StringBuilder();
        var cursor = new int[1];
        line.visit((style, string) -> {
            assertEquals(TooltipLine.FONT, style.getFont(), "every part of the line is in the tooltip font");
            if (string.isEmpty()) return Optional.empty();
            char first = string.charAt(0);
            if (first >= '\uF800') {
                for (char c : string.toCharArray()) cursor[0] += c >= '\uF810' ? 1 << (c - '\uF810') : -(1 << (c - '\uF800'));
            } else if (first >= '\uE000') {
                cursor[0] += pictures.get(first);
            } else {
                int end = cursor[0] + TooltipLine.advance(string);
                for (var word : words) assertTrue(end + 2 <= word[0] || cursor[0] >= word[1] + 2, "words collide in: " + read + " / " + string);
                assertTrue(cursor[0] >= 0 && end <= TooltipLine.WIDTH + 1, "runs out of the box: " + string);
                words.add(new int[] {cursor[0], end});
                read.append(string).append('|');
                cursor[0] = end;
            }
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(TooltipLine.WIDTH, cursor[0], "line width: " + read);
        return read.toString();
    }

    private static List<String> read(Charter charter) {
        return CharterTooltip.charter(charter, RULES.run(charter), RULES).stream().map(CharterTooltipTest::check).toList();
    }

    @Test
    void everyModifierAndUniqueFitsItsRow() {
        for (var id : MODIFIERS)
            for (int level = 1; level <= CharterModifier.WARPED_MAX_LEVEL; level++) {
                var other = id.equals("blind") ? "thin_herd" : "blind";
                var held = List.of(new CharterModifier(id, level), new CharterModifier(other, level));
                for (var unique : CharterUnique.values()) read(new Charter("fighting", 1, held, CharterCorruption.WARPED, unique, null));
            }
    }

    @Test
    void aFreeCharterSaysWhoItWorksFor() { assertTrue(check(CharterTooltip.bound()).contains("only for its owner")); }

    @Test
    void aCharterSaysWhatItsHolderCanDoWithIt() {
        assertEquals("Opens after the Elite Four.", String.join(" ", CharterTooltip.hint(84, true).stream().map(CharterTooltipTest::check).toList()).replace("|", ""));
        assertEquals("Goes on the Charting Atlas in the Observatory.",
                String.join(" ", CharterTooltip.hint(85, false).stream().map(CharterTooltipTest::check).toList()).replace("|", ""));
        assertTrue(CharterTooltip.hint(85, true).isEmpty());
    }

    @Test
    void theRowsSayWhatIsFacedAndWhatIsGot() {
        var lines = read(Charter.clean("ghost", 1, List.of(new CharterModifier("skittish", 2), new CharterModifier("short_night", 3))));
        assertEquals(5, lines.size());                        // chips, stats, the two headings, one row each
        assertEquals("Flee after 4 turns|+10 wild|", lines.get(3));
        assertEquals("10 minute limit|+3 catches|", lines.get(4));
    }

    @Test
    void everyTypeAndOutcomeHasItsPictures() {
        var held = List.of(new CharterModifier("spooked", 1), new CharterModifier("few_balls", 1), new CharterModifier("blind", 1),
                new CharterModifier("thin_herd", 1));
        for (var type : Rules.TYPES) {
            read(Charter.clean(type, 3, held));
            read(new Charter(type, 3, held, CharterCorruption.WARPED, CharterUnique.HUNTED, null));
            var evened = read(new Charter(type, 3, held, CharterCorruption.EVENED, CharterUnique.ONE_THROW, null));
            assertTrue(evened.contains("No traits or stars|") && evened.contains("Levels are capped|"));
            for (var granted : CharterReward.values())
                assertTrue(read(new Charter(type, 3, held, CharterCorruption.ASCENDED, CharterUnique.LONE_HUNTER, granted))
                        .getLast().startsWith("Ascended: "));
        }
    }

    @Test
    void everyMaterialSaysWhatItSpends() {
        for (var material : CharterRules.MATERIALS) {
            var lines = CharterTooltip.material(material).stream().map(CharterTooltipTest::check).toList();
            assertTrue(lines.getLast().startsWith("Tradable"), material.id());
        }
    }

    @Test
    void theFontInTheJarDefinesEveryPicture() throws IOException {
        assertEquals(95, TooltipLine.ADVANCES.length());      // space to tilde
        var root = "/ascensionlib-pack/assets/ascensionlib/";
        var stream = getClass().getResourceAsStream(root + "font/tooltip.json");
        assertNotNull(stream, "processResources must copy font/** into the pack folder");
        var defined = new HashMap<String, String>();
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (var element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("providers")) {
                var provider = element.getAsJsonObject();
                if (!provider.get("type").getAsString().equals("bitmap")) continue;
                var file = provider.get("file").getAsString().replace("ascensionlib:", "");
                assertNotNull(getClass().getResource(root + "textures/" + file), file);
                defined.put(provider.getAsJsonArray("chars").get(0).getAsString(), file);
            }
        }
        for (Map.Entry<String, TooltipLine.Glyph> glyph : TooltipLine.glyphs().entrySet())
            assertEquals("font/tooltip/" + glyph.getKey() + ".png", defined.get(glyph.getValue().text()));
    }
}
