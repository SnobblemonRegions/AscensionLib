package com.ascensionlib.battle;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EngineGuardTest {
    @TempDir Path dir;

    private static ClassLoader holding(Map<String, byte[]> files) {
        return new ClassLoader(null) {
            @Override public InputStream getResourceAsStream(String name) {
                return files.containsKey(name) ? new ByteArrayInputStream(files.get(name)) : null;
            }
        };
    }

    private static String path(String name) {
        return name.equals("index.js") ? name : "sim/" + name;
    }

    private static ClassLoader cobblemon() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String name : EngineGuard.TESTED.keySet()) {
                zip.putNextEntry(new ZipEntry(path(name)));
                zip.write(("cobblemon " + name).getBytes(StandardCharsets.UTF_8));
            }
        }
        return holding(Map.of("data/cobblemon/showdown.zip", bytes.toByteArray()));
    }

    private void onDisk(String text) throws IOException {
        Files.createDirectories(dir.resolve("sim"));
        for (String name : EngineGuard.TESTED.keySet()) Files.writeString(dir.resolve(path(name)), text);
    }

    private void isCobblemons() throws IOException {
        for (String name : EngineGuard.TESTED.keySet()) assertEquals("cobblemon " + name, Files.readString(dir.resolve(path(name))));
    }

    @Test void anotherVersionIsNeverUsed() throws IOException {
        onDisk("// ABA: files of an unknown version");
        assertEquals(EngineGuard.State.REFUSED, EngineGuard.settle(dir, holding(Map.of(EngineGuard.ASSETS + "index.js", new byte[] {1})), cobblemon()));
        assertFalse(EngineGuard.ready());
        isCobblemons();
    }

    @Test void whatTheRemovedModLeftIsReplaced() throws IOException {
        onDisk("// ABA: left behind");
        assertEquals(EngineGuard.State.PLAIN, EngineGuard.settle(dir, null, cobblemon()));
        isCobblemons();
    }

    @Test void aServerThatNeverHadTheModIsNotTouched() throws IOException {
        onDisk("the owner's own files");
        assertEquals(EngineGuard.State.PLAIN, EngineGuard.settle(dir, null, holding(Map.of())));
        assertEquals("the owner's own files", Files.readString(dir.resolve("index.js")));
    }

    @Test void aFileThatCannotBeRepairedIsRefused() {
        assertThrows(IOException.class, () -> EngineGuard.repair("side.js", "something else"));
        assertThrows(IOException.class, () -> EngineGuard.repair("dex-formats.js", "something else"));
    }
}
