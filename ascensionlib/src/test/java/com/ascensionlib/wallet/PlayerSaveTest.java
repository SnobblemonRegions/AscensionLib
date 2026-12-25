package com.ascensionlib.wallet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The game swallows a failed save; this must not. */
class PlayerSaveTest {
    @TempDir Path dir;

    private void write(Path file, String text) {
        try {
            var fresh = Files.writeString(Files.createTempFile(dir, "ann-", ".dat"), text);
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Test void aSaveThatWroteNothingIsAFailure() throws Exception {
        var file = dir.resolve("ann.dat");
        assertThrows(IllegalStateException.class, () -> PlayerSave.proven(file, () -> {}), "no file at all");
        PlayerSave.proven(file, () -> write(file, "one"));
        assertThrows(IllegalStateException.class, () -> PlayerSave.proven(file, () -> {}), "the old file is no proof");
        Thread.sleep(20);
        PlayerSave.proven(file, () -> write(file, "two"));                     // as long as the one before
    }
}
