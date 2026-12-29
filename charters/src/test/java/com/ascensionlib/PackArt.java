package com.ascensionlib;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The item art as AscensionLib ships it: in its jar, which is on the test classpath. */
public final class PackArt {
    private static final String ROOT = "/ascensionlib-pack/assets/ascensionlib/";

    private PackArt() {}

    public static boolean has(String path) { return PackArt.class.getResource(ROOT + path) != null; }

    public static InputStream open(String path) {
        var in = PackArt.class.getResourceAsStream(ROOT + path);
        assertNotNull(in, path + " is not in AscensionLib's item art; run tools/build_resourcepack.py there");
        return in;
    }

    public static JsonObject json(String path) throws IOException {
        try (var in = open(path)) { return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject(); }
    }
}
