package com.cobbleascend.domain.v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LostArkTest {
    private static final String SITE = "lost_ark|minecraft:the_end/80,-12";

    @Test
    void allThreePagesFitOneCrateAndNoTwoDo() {
        for (int i = 0; i < 300; i++) {
            var player = new UUID(7, i);
            var pages = LostArk.pages(SITE, player);
            assertEquals(3, pages.size());
            var fits = LostArk.Crate.all().stream().filter(crate -> pages.stream().allMatch(page -> page.fits(crate))).toList();
            assertEquals(java.util.List.of(LostArk.answer(SITE, player)), fits);
            for (var left : pages)
                assertTrue(LostArk.Crate.all().stream().filter(crate -> pages.stream().filter(page -> page != left).allMatch(page -> page.fits(crate))).count() > 1, "two pages must not be enough");
        }
    }

    @Test
    void everyoneHasTheirOwnCrateAndPagesInTheirOwnOrder() {
        var answers = new HashSet<LostArk.Crate>();
        var clothPage = new HashSet<Integer>();
        for (int i = 0; i < 300; i++) {
            var player = new UUID(3, i);
            answers.add(LostArk.answer(SITE, player));
            assertEquals(LostArk.pages(SITE, player), LostArk.pages(SITE, player));
            for (int p = 0; p < 3; p++) if (LostArk.pages(SITE, player).get(p).cloth().isPresent()) clothPage.add(p);
        }
        assertEquals(12, answers.size());
        assertEquals(3, clothPage.size());
    }

    @Test
    void cratesHaveNamesOfTheirOwn() {
        assertEquals(12, new HashSet<>(LostArk.Crate.all().stream().map(LostArk.Crate::id).toList()).size());
        for (var crate : LostArk.Crate.all()) assertEquals(crate, LostArk.Crate.of(crate.id()).orElseThrow());
        assertTrue(LostArk.Crate.of("green_fruit").isEmpty());
    }

    @Test
    void theCaptainWaitsForBothMatesAndTheKey() {
        var ark = LostArk.EXPEDITION;
        var progress = Expedition.Progress.NONE;
        assertFalse(ark.mark(progress, LostArk.KEY, Expedition.DONE).counted(), "the log first");
        for (var page : java.util.List.of("1", "2", "3")) progress = ark.mark(progress, LostArk.LOG, page).progress();
        progress = ark.mark(progress, LostArk.KEY, Expedition.DONE).progress();
        assertEquals("Beat the pirates' two mates 0/2", ark.tracker(progress), "the key can be found first");
        progress = ark.mark(progress, LostArk.CREW, LostArk.HOLD).progress();
        assertFalse(ark.mark(progress, Expedition.LEAD, Expedition.DONE).counted());
        progress = ark.mark(progress, LostArk.CREW, LostArk.DECK).progress();
        assertEquals("Face Captain Sable", ark.tracker(progress));
        progress = ark.mark(progress, Expedition.LEAD, Expedition.DONE).progress();
        assertTrue(ark.mark(progress, Expedition.VAULT, Expedition.DONE).complete());
    }
}
