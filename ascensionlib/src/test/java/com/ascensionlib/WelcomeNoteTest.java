package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.auction.AuctionListings;
import com.ascensionlib.welcome.WelcomeNote;
import com.ascensionlib.welcome.WelcomeNote.Listing;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WelcomeNoteTest {
    private static Listing listing(String id, String state) { return new Listing(id, state, "Mon " + id, 100); }

    @Test void auctionsAreComparedWithTheLeaveNote() {
        var note = new WelcomeNote(WelcomeNote.active(List.of(listing("a", "ACTIVE"), listing("b", "ACTIVE"), listing("c", "ACTIVE"), listing("old", "SOLD"))), Map.of(), 0);
        assertEquals(3, note.listings().size(), "one already sold is no news");
        var now = List.of(listing("a", "SOLD"), listing("b", "ACTIVE"), listing("new", "SOLD"));
        assertEquals(List.of("a"), note.became(now, "SOLD").stream().map(Listing::id).toList());
        assertEquals(List.of("Mon c"), note.gone(now));
    }

    @Test void recordsAreLostOnce() {
        var note = new WelcomeNote(Map.of(), Map.of("fastest_win", "Fastest win", "raids_won", "Raids won"), 3);
        assertEquals(Map.of("fastest_win", "Fastest win"), note.lost(Map.of("raids_won", "Raids won")));
    }

    @Test void aNoteSurvivesTheDatabaseAndNonsense() {
        var note = new WelcomeNote(Map.of("a", "Pidgey"), Map.of("b", "Raids won"), 4);
        assertEquals(note, WelcomeNote.decode(note.encode()));
        for (String bad : new String[]{"", "x", "[]", "{", "null", "{\"listings\":3}"}) assertEquals(WelcomeNote.EMPTY, WelcomeNote.decode(bad), bad);
        assertEquals(new WelcomeNote(Map.of(), Map.of(), 2), WelcomeNote.decode("{\"researchRank\":2}"));
    }

    @Test void listingsOfASellerAreReadTolerantly() {
        var me = UUID.randomUUID();
        var out = AuctionListings.of("[{\"id\":\"1\",\"state\":\"SOLD\",\"seller\":\"" + me + "\",\"species\":\"Pidgey\",\"price\":250.0},{\"id\":\"2\",\"state\":\"ACTIVE\",\"seller\":\"" + me
                + "\",\"price\":\"?\"},{\"id\":\"3\",\"state\":\"SOLD\",\"seller\":\"" + UUID.randomUUID() + "\"},7,{}]", me);
        assertEquals(List.of(new Listing("1", "SOLD", "Pidgey", 250), new Listing("2", "ACTIVE", "Your listing", 0)), out);
        assertEquals(List.of(), AuctionListings.of("{", me));
    }

    @Test void wordsReadNaturally() {
        assertEquals("5 hours", WelcomeNote.away(5 * 3_600_000L));
        assertEquals("3 days", WelcomeNote.away(80 * 3_600_000L));
        assertEquals("A and B", WelcomeNote.names(List.of("A", "B")));
        assertEquals("A, B and 2 more", WelcomeNote.names(List.of("A", "B", "C", "D")));
    }
}
