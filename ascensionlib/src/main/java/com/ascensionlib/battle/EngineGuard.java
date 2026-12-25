package com.ascensionlib.battle;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

/**
 * Keeps the battle engine on disk safe beside the Asymmetric Battles API, which replaces seven of Cobblemon's Showdown files.
 *
 * <p>As shipped those files make CobbleRaids refuse the engine (raids, tower and ascension effects off), can freeze a raid, and
 * stay behind when the mod is removed, because Cobblemon unpacks its engine only once. So after that mod has written its files and
 * before CobbleRaids adds its own edits: the one version that was tested gets two repairs; any other version, or any failure, gets
 * Cobblemon's own files back; and with the mod gone its leftovers are replaced the same way. Plain {@code java.*} for the tests.
 */
public final class EngineGuard {
    public enum State { PLAIN, REPAIRED, REFUSED }

    static final String ASSETS = "assets/asymmetricbattles/showdown/";
    /** Every comment that mod puts in the files it changes starts like this. */
    static final String MARK = "ABA:";
    /** SHA-256 of the files in Asymmetric Battles API 1.5.8. Another version has to be tested before it is added. */
    static final Map<String, String> TESTED = Map.ofEntries(
            Map.entry("index.js", "dcfdb978feeba6173b15a9b9a46b6158ebf4f9e79cf00acc7252e99aeee4829e"),
            Map.entry("battle.js", "b2931e659eb694e64712364b2d56e56fd1765bed513ac07425ed996b6cd1ed1c"),
            Map.entry("battle-stream.js", "505e1c91a7df4954939a311b977bf4648f085ee89b5927f2699da86dbfa472b0"),
            Map.entry("side.js", "04dff6e79ccf297073dbe27629b12fc26aa443388b7c92b882812091f929e1b8"),
            Map.entry("teams.js", "9ad37d422f2503f3b644b8b6a49d567169b9916e1bf26eb8fd2762aef3b0ed48"),
            Map.entry("pokemon.js", "08c0562ec2bc7373a0726e265b8aed932f8c5378d474029795870391b80f7719"),
            Map.entry("dex-formats.js", "e2fa15996233841711f9f006ab548277c926d9454e2ca901174356c5f6cc627e"));

    private static final String COUNT = """
                if (this.gameType === "multi" || this.gameType.startsWith("raid_") || this.gameType === "freeforall" || this.gameType === "horde") this.playerCount = 4;
                else if (this.gameType === "raid") this.playerCount = 8;
                else this.playerCount = 2;
            """;
    /** The first line is Cobblemon's own, which CobbleRaids looks for and extends to a raid's real number of players. */
    private static final String COUNT_REPAIRED = """
                this.playerCount = this.gameType === "multi" || this.gameType === "freeforall" ? 4 : 2;
                if (this.gameType.startsWith("raid_") || this.gameType === "horde") this.playerCount = 4;
            """;
    private static final String CHOICE = "input.split(\",\").filter(str => str.trim() !== \"default\" && str.trim() !== \"\")";
    /** A choice that is only "default" has to stay, or a player whose time ran out can never be moved on. */
    private static final String CHOICE_REPAIRED =
            "input.split(\",\").filter((str, i, all) => all.length === 1 || str.trim() !== \"default\" && str.trim() !== \"\")";

    private static volatile State state = State.PLAIN;

    private EngineGuard() {}

    /** Whether battles that need the Asymmetric Battles engine may be started. */
    public static boolean ready() {
        return state == State.REPAIRED;
    }

    /** Runs after every mod's own file writes. {@code mod} finds that mod's files, or is null when it is not installed. */
    public static synchronized State settle(Path showdown, ClassLoader mod, ClassLoader cobblemon) throws IOException {
        if (mod != null) {
            Map<String, byte[]> files = null;
            try {
                files = repaired(mod);
            } catch (IOException unknown) {
                System.err.println("[AscensionLib] Asymmetric Battles API is not the tested version (" + unknown.getMessage()
                        + "). Its battle engine is NOT used: Cobblemon's own files go back, and special boss battles are ordinary ones.");
            }
            if (files != null) {
                try {
                    if (state != State.REPAIRED || leftovers(showdown, true)) write(showdown, files);
                    return state = State.REPAIRED;
                } catch (IOException halfWritten) {              // never leave a mixture of two engines
                    System.err.println("[AscensionLib] Could not write the repaired battle engine (" + halfWritten + "); putting Cobblemon's own back.");
                }
            }
            state = State.REFUSED;
            write(showdown, originals(cobblemon));
            return state;
        }
        if (leftovers(showdown, false)) {
            write(showdown, originals(cobblemon));
            System.out.println("[AscensionLib] Asymmetric Battles API was removed: put Cobblemon's own battle engine files back.");
        }
        return state = State.PLAIN;
    }

    static String repair(String name, String text) throws IOException {
        return switch (name) {
            case "dex-formats.js" -> once(text, COUNT, COUNT_REPAIRED, name);
            case "side.js" -> once(text, CHOICE, CHOICE_REPAIRED, name);
            default -> text;
        };
    }

    private static String once(String text, String from, String to, String name) throws IOException {
        int at = text.indexOf(from);
        if (at < 0 || text.indexOf(from, at + 1) >= 0) throw new IOException(name + " cannot be repaired");
        return text.substring(0, at) + to + text.substring(at + from.length());
    }

    private static Map<String, byte[]> repaired(ClassLoader mod) throws IOException {
        var out = new LinkedHashMap<String, byte[]>();
        for (var entry : TESTED.entrySet()) {
            try (InputStream in = mod.getResourceAsStream(ASSETS + entry.getKey())) {
                if (in == null) throw new IOException(entry.getKey() + " is missing");
                byte[] raw = in.readAllBytes();
                if (!sha256(raw).equals(entry.getValue())) throw new IOException(entry.getKey() + " is different");
                String text = new String(raw, StandardCharsets.UTF_8).replace("\r\n", "\n");
                out.put(entry.getKey(), repair(entry.getKey(), text).getBytes(StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    /** Whether a file still carries that mod's changes; {@code unrepaired}: only its own untouched files count. */
    private static boolean leftovers(Path showdown, boolean unrepaired) throws IOException {
        for (var entry : TESTED.entrySet()) {
            Path file = at(showdown, entry.getKey());
            if (!Files.isRegularFile(file)) continue;
            byte[] now = Files.readAllBytes(file);
            if (unrepaired ? sha256(now).equals(entry.getValue()) : new String(now, StandardCharsets.UTF_8).contains(MARK)) return true;
        }
        return false;
    }

    private static Map<String, byte[]> originals(ClassLoader cobblemon) throws IOException {
        var out = new HashMap<String, byte[]>();
        try (InputStream in = cobblemon.getResourceAsStream("data/cobblemon/showdown.zip")) {
            if (in == null) throw new IOException("Cobblemon's showdown.zip was not found");
            var zip = new ZipInputStream(new ByteArrayInputStream(in.readAllBytes()));
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                for (String name : TESTED.keySet()) if (entry.getName().equals(relative(name))) out.put(name, zip.readAllBytes());
            }
        }
        if (out.size() != TESTED.size()) throw new IOException("Cobblemon's showdown.zip lacks some of " + TESTED.keySet());
        return out;
    }

    private static void write(Path showdown, Map<String, byte[]> files) throws IOException {
        for (var entry : files.entrySet()) {
            Path file = at(showdown, entry.getKey());
            Files.createDirectories(file.getParent());
            Files.write(file, entry.getValue());
        }
    }

    private static Path at(Path showdown, String name) {
        return showdown.resolve(relative(name));
    }

    private static String relative(String name) {
        return name.equals("index.js") ? name : "sim/" + name;
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
