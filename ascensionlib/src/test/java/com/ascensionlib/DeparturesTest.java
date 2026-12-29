package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DeparturesTest {
    /** Fabric calls that event on a network thread: only {@link Departures} may listen to it. */
    @Test void nobodyElseListensToAClosedConnection() throws Exception {
        var sources = Path.of("src/main/java");
        assertTrue(Files.isDirectory(sources), "run from the module's folder");
        try (var files = Files.walk(sources)) {
            for (var file : files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("Departures.java")).toList())
                assertFalse(Files.readString(file).contains("ServerPlayConnectionEvents.DISCONNECT"), file + " must use Departures.onLeave");
        }
    }
}
