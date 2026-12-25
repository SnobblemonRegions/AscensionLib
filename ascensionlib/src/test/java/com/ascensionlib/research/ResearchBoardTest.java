package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The Professor's boards: what a name looks like on one, which kinds the landmark builder hands over, and that the world's list of boards survives a save. */
class ResearchBoardTest {
    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void namesAreShortenedToFitTheBoard() {
        assertEquals("Ash", ResearchBoard.shortName("Ash"));
        assertEquals("A".repeat(ResearchBoard.NAME_CHARS), ResearchBoard.shortName("A".repeat(ResearchBoard.NAME_CHARS)));
        var shortened = ResearchBoard.shortName("A".repeat(30));
        assertEquals(ResearchBoard.NAME_CHARS, shortened.length());
        assertTrue(shortened.endsWith("."));
        assertEquals("A trainer", ResearchBoard.shortName(""), "a name the server has forgotten");
        assertEquals("A trainer", ResearchBoard.shortName(null));
    }

    @Test
    void theTopThreeAreGoldSilverAndBronze() {
        assertEquals(ChatFormatting.GOLD, ResearchBoard.rankColour(1));
        assertEquals(ChatFormatting.GRAY, ResearchBoard.rankColour(2));
        assertEquals(ChatFormatting.RED, ResearchBoard.rankColour(3));
        assertEquals(ChatFormatting.WHITE, ResearchBoard.rankColour(4));
    }

    @Test
    void theTextStaysInsideThePanelHoweverMuchThereIs() {
        assertEquals(3, ResearchBoard.lineCount("TITLE\n\nfooter"), "a blank line is a line");
        assertEquals(3, ResearchBoard.lineCount("TITLE\nBoost: wild Crabominable 3x shiny till 22:47 UTC"), "a long line wraps");
        for (int lines = 1; lines <= 13; lines++) {                        // title, five studies, "+n more", a gap, the goal's three lines (one of them wrapped), and one spare
            double bottom = ResearchBoard.baseline(lines), top = bottom + lines * 0.25;
            assertTrue(bottom >= -1.0 && top <= 3.0, lines + " lines run from " + bottom + " to " + top + "; the panel runs from -1 to 3");
            assertEquals(1.0, (bottom + top) / 2, 1e-9, "centred on the panel");
        }
    }

    @Test
    void onlyTheTwoBoardsAreBoards() {
        assertTrue(ResearchBoard.isBoard(ResearchBoard.STUDIES));
        assertTrue(ResearchBoard.isBoard(ResearchBoard.LEADERS));
        assertFalse(ResearchBoard.isBoard("research_bench"));
        assertFalse(ResearchBoard.isBoard("jirachi"));
    }

    @Test
    void theListOfBoardsSurvivesASaveAndSkipsDamagedEntries() {
        var sites = new ResearchBoard.Sites();
        sites.add(new ResearchBoard.Site(Level.OVERWORLD, new BlockPos(911, 62, 872), 270f, ResearchBoard.STUDIES));
        sites.add(new ResearchBoard.Site(Level.OVERWORLD, new BlockPos(929, 62, 872), 90f, ResearchBoard.LEADERS));
        var tag = sites.save(new CompoundTag(), RegistryAccess.EMPTY);
        var damaged = new CompoundTag();                                   // an entry written by something else or cut short
        damaged.putString("dimension", "not a dimension!");
        damaged.putString("kind", ResearchBoard.STUDIES);
        ((ListTag) tag.get("boards")).add(damaged);
        var wrongKind = new CompoundTag();
        wrongKind.putString("dimension", "minecraft:overworld");
        wrongKind.putString("kind", "jukebox");
        ((ListTag) tag.get("boards")).add(wrongKind);
        assertEquals(4, tag.getList("boards", Tag.TAG_COMPOUND).size());

        var back = ResearchBoard.Sites.load(tag, RegistryAccess.EMPTY);
        assertEquals(2, back.all().size());
        var studies = back.all().stream().filter(s -> s.kind().equals(ResearchBoard.STUDIES)).findFirst().orElseThrow();
        assertEquals(new BlockPos(911, 62, 872), studies.pos());
        assertEquals(270f, studies.yaw());
        assertEquals(Level.OVERWORLD, studies.dimension());
    }
}
