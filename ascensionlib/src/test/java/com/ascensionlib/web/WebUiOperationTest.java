package com.ascensionlib.web;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WebUiOperationTest {
    private static final UUID ONE = UUID.fromString("0a0a0a0a-1111-4222-8333-444455556666"), OTHER = UUID.fromString("0b0b0b0b-1111-4222-8333-444455556666");

    @Test void theSameRequestIsTheSameOperation() {
        String asked = UUID.randomUUID().toString();
        assertEquals(WebUi.operation(ONE, asked), WebUi.operation(ONE, asked));
        assertNotEquals(WebUi.operation(ONE, asked), WebUi.operation(OTHER, asked));
    }

    /** The server's own IDs are names anyone can work out: a client that sends one must not end up using it. */
    @Test void aClientCannotUseUpAnIdTheServerNeeds() {
        for (var name : new String[]{"first-charter|" + ONE, "chart|" + OTHER, "trail|" + OTHER, "map|" + OTHER, "boss|" + OTHER}) {
            var needed = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
            assertNotEquals(needed, WebUi.operation(ONE, needed.toString()));
        }
        assertThrows(IllegalArgumentException.class, () -> WebUi.operation(ONE, "first-charter"));
    }
}
