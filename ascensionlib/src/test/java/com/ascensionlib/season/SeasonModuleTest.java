package com.ascensionlib.season;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonTick;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The season outside the store: the file, the level cap memory, what the pages read, and the methods the other mods look up. */
class SeasonModuleTest {
    private static final UUID ANN = new UUID(1, 1);
    @TempDir Path dir;

    // --- the methods other mods find by reflection -----------------------------------------------------

    private static void contract(String name, Class<?> returns, Class<?>... parameters) throws NoSuchMethodException {
        var method = AscensionSeason.class.getMethod(name, parameters);
        assertTrue(Modifier.isStatic(method.getModifiers()), name + " must stay static");
        assertEquals(returns, method.getReturnType(), name);
    }

    @Test void theFacadeKeepsItsSignatures() throws Exception {
        contract("enabled", boolean.class);
        contract("view", String.class, UUID.class);
        contract("calendar", String.class);
        contract("isFinaleDay", boolean.class);
        contract("meteorsStopped", boolean.class);
        contract("levelCap", int.class, UUID.class);
        contract("count", boolean.class, String.class, UUID.class, String.class, String.class, int.class);
        contract("openChapter", boolean.class, UUID.class, String.class);
        contract("chapterTask", boolean.class, String.class, UUID.class, String.class, int.class);
        contract("finishChapter", String.class, UUID.class, String.class);
        contract("claim", String.class, UUID.class, int.class);
        contract("pickKeeper", boolean.class, UUID.class, String.class);
        contract("choice", String.class, UUID.class, String.class, String.class);
        contract("listen", void.class, BiConsumer.class);
        contract("treatOn", boolean.class, int.class);
        contract("currentChapter", String.class, UUID.class);
        contract("finaleShow", String.class);
        contract("finalePresent", void.class, java.util.Collection.class);
        contract("finaleHit", void.class, UUID.class, double.class);
        contract("finaleSpark", boolean.class, UUID.class);
        contract("finaleGift", boolean.class, UUID.class);
    }

    @Test void withoutASeasonEveryQuestionHasAQuietAnswer() {
        assertFalse(AscensionSeason.enabled());
        assertEquals("{}", AscensionSeason.view(ANN));
        assertEquals("{}", AscensionSeason.calendar());
        assertFalse(AscensionSeason.isFinaleDay() || AscensionSeason.meteorsStopped() || AscensionSeason.treatOn(1));
        assertTrue(AscensionSeason.count("op", ANN, "raid", "", 1), "nothing was lost");
        AscensionSeason.count(null, null, null, null, 0);
        assertFalse(AscensionSeason.openChapter(ANN, "prologue"));
        assertFalse(AscensionSeason.chapterTask("op", ANN, "chapter1", 1));
        assertFalse(JsonParser.parseString(AscensionSeason.finishChapter(ANN, "chapter1")).getAsJsonObject().get("first").getAsBoolean());
        assertEquals("{\"ok\":false,\"why\":\"off\"}", AscensionSeason.claim(ANN, 10));
        assertFalse(AscensionSeason.pickKeeper(ANN, "moon"));
        assertEquals("", AscensionSeason.choice(ANN, "x", "y"));
        assertEquals(LevelCaps.NONE, AscensionSeason.levelCap(ANN), "no cap mod in this test");
    }

    // --- the level cap ---------------------------------------------------------------------------------

    @Test void aFailedReadNeverOpensEverything() {
        var said = new ArrayList<Throwable>();
        var memory = new LevelCaps.Memory(said::add);
        assertEquals(20, memory.read(ANN, () -> { throw new IllegalStateException("broken"); }), "nothing known yet: the lowest");
        assertEquals(55, memory.read(ANN, () -> 55));
        assertEquals(55, memory.read(ANN, () -> { throw new IllegalStateException("broken"); }), "the last good value");
        assertEquals(55, memory.read(ANN, () -> 0), "not a cap");
        assertEquals(55, memory.last(ANN));
        assertEquals(20, memory.last(new UUID(9, 9)));
        assertEquals(1, said.size(), "said once");
        assertEquals(40, memory.read(ANN, () -> 40), "a cap may also go down");
        assertEquals(100, memory.read(ANN, () -> 250));
    }

    // --- the file --------------------------------------------------------------------------------------

    private static SeasonConfig parse(String json, List<String> problems) { return SeasonConfig.parse(JsonParser.parseString(json).getAsJsonObject(), problems); }

    @Test void theSeasonIsOffUntilSwitchedOn() throws IOException {
        var file = dir.resolve("config/season.json");
        assertFalse(SeasonConfig.load(file).enabled());
        assertTrue(Files.exists(file), "a file to fill in");
        var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        root.addProperty("firstDay", "2027-01-04");
        root.addProperty("mine", "kept");
        Files.writeString(file, root.toString());
        var on = SeasonConfig.enable(file, true);
        assertTrue(on.enabled());
        assertEquals(LocalDate.of(2027, 1, 4), on.firstDay());
        assertTrue(Files.readString(file).contains("\"mine\""), "nothing else is changed");
        assertFalse(SeasonConfig.enable(file, false).enabled());
        Files.writeString(file, "{ broken");
        assertFalse(SeasonConfig.load(file).enabled());
        assertThrows(IOException.class, () -> SeasonConfig.enable(file, true));
        assertEquals("{ broken", Files.readString(file), "a file somebody is editing is not overwritten");
        SeasonConfig.load(dir.resolve("other.json"));
    }

    @Test void whatIsWrittenIsWhatIsRead() {
        var problems = new ArrayList<String>();
        assertEquals(SeasonConfig.DEFAULT, SeasonConfig.parse(SeasonConfig.DEFAULT.toJson(), problems));
        var full = parse("{\"enabled\":true,\"firstDay\":\"2027-01-04\",\"marks\":[{\"id\":\"roof\",\"x\":1,\"y\":2.5,\"z\":-3}],\"off\":[\"welcome\"]}", problems);
        assertEquals(new SeasonConfig.Spot("roof", "minecraft:overworld", 1, 2.5, -3), full.marks().get(0));
        assertFalse(full.on("welcome"));
        assertEquals(full, SeasonConfig.parse(full.toJson(), problems));
        assertEquals(List.of(), problems);
    }

    @Test void aMistakeIsSaidAndNeverGuessed() {
        var problems = new ArrayList<String>();
        assertNull(parse("{\"enabled\":true,\"firstDay\":\"2027-01-05\"}", problems).firstDay(), "a Tuesday");
        assertNull(parse("{\"firstDay\":\"soon\"}", problems).firstDay());
        assertEquals(SeasonRules.SHARE, parse("{\"share\":50}", problems).share());
        assertEquals(List.of(), parse("{\"marks\":[{\"x\":1},7]}", problems).marks());
        assertEquals(0, parse("{\"welcome\":{\"cobblemon:poke_ball\":-4}}", problems).welcome().size());
        assertEquals(6, problems.size(), problems.toString());
    }

    // --- what the pages read --------------------------------------------------------------------------

    private static Set<String> keys(JsonObject object) { return new HashSet<>(object.keySet()); }

    @Test void anEndingIsHiddenUntilItIsTold() {
        var dates = SeasonDates.of(LocalDate.of(2027, 1, 4));
        var now = dates.replay();
        try (var store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), new UUID(5, 5))) {
            store.seasonClock(() -> dates.at(now, SeasonRules.SHARE));
            var heard = new ArrayList<String>();
            store.onSeason((name, json) -> { if (name.equals("finale")) heard.add(json); });
            store.closeSeason();
            assertEquals(List.of("{\"state\":\"closed\"}"), heard, "nor does the news name it");
            for (boolean told : new boolean[]{false, true}) {
                var view = SeasonJson.view(dates, dates.at(now, SeasonRules.SHARE), now, store.season(ANN),
                        new SeasonJson.Extras(45, List.of(), new JsonObject(), "", List.of(), SeasonRules.Places.ALL, null, Finale.Shows.planned(dates, told)));
                assertEquals(told ? "shattered" : "", view.get("ending").getAsString());
                assertEquals(told ? dates.replay().toEpochMilli() : 0, view.getAsJsonObject("calendar").get("replayAt").getAsLong());
            }
        }
    }

    @Test void theViewHasEveryFieldThePagesRead() {
        var dates = SeasonDates.of(LocalDate.of(2027, 1, 4));
        var now = dates.opening().plus(Duration.ofHours(30));
        try (var store = ProgressionStore.open(dir.resolve("progression.db"), RankedRules.defaults(), new UUID(5, 5))) {
            store.seasonClock(() -> dates.at(now, SeasonRules.SHARE));
            store.seasonTick();
            store.seasonRecord(new UUID(3, 3), List.of(new SeasonTick(ANN, "moon_night_catch", "", 4)));
            var view = SeasonJson.view(dates, dates.at(now, SeasonRules.SHARE), now, store.season(ANN),
                    new SeasonJson.Extras(45, List.of(), new JsonObject(), "", List.of(), SeasonRules.Places.ALL, null, Finale.Shows.planned(dates, true)));
            assertFalse(view.has("places"));
            assertTrue(keys(view).containsAll(Set.of("calendar", "cap", "badges", "challenges", "done", "steps", "light", "lamps", "chapters", "torn", "firstCharter",
                    "keeperPick", "keepersMet", "chapter", "ending", "roads")), view.toString());
            assertEquals(45, view.get("cap").getAsInt());
            assertEquals("running", view.getAsJsonObject("calendar").get("phase").getAsString());
            assertEquals(1, view.getAsJsonObject("calendar").get("week").getAsInt());
            assertEquals(2, view.getAsJsonObject("calendar").get("day").getAsInt());
            var challenges = view.getAsJsonArray("challenges");
            assertEquals(40, challenges.size());
            JsonObject dex = null;
            for (var row : challenges) {
                assertEquals(Set.of("id", "group", "count", "goal", "done", "open", "opensWeek"), keys(row.getAsJsonObject()));
                if (row.getAsJsonObject().get("id").getAsString().equals("moon_night_catch")) dex = row.getAsJsonObject();
            }
            assertEquals(4, dex.get("count").getAsInt());
            assertEquals(10, dex.get("goal").getAsInt());
            assertTrue(dex.get("open").getAsBoolean() && !dex.get("done").getAsBoolean());
            assertEquals(4, view.getAsJsonArray("steps").size());
            assertEquals(Set.of("at", "need", "earned", "claimed", "handed"), keys(view.getAsJsonArray("steps").get(0).getAsJsonObject()));
            assertEquals(6, view.getAsJsonArray("lamps").size());
            assertEquals(Set.of("n", "goal", "light", "lit", "litAt", "opensWeek", "pace"), keys(view.getAsJsonArray("lamps").get(0).getAsJsonObject()));
            assertEquals("waiting", view.getAsJsonArray("lamps").get(0).getAsJsonObject().get("pace").getAsString());
            assertEquals(SeasonRules.CHAPTERS.size(), view.getAsJsonArray("chapters").size());
            assertEquals("prologue", view.getAsJsonArray("chapters").get(0).getAsJsonObject().get("id").getAsString());
            assertTrue(view.getAsJsonArray("chapters").get(0).getAsJsonObject().get("open").getAsBoolean());
            assertTrue(view.getAsJsonObject("light").get("resetsAt").getAsLong() > now.toEpochMilli());
        }
    }

    // --- the staff command ----------------------------------------------------------------------------

    @Test void theStaffCommandReadsWhatTheDocsSay() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        dispatcher.register(SeasonCommand.node());
        var commands = dispatcher.getRoot().getChild("season");
        assertEquals(Set.of("status", "enable", "week", "lamp", "chapter", "finale", "count", "reset"),
                new HashSet<>(commands.getChildren().stream().map(node -> node.getName()).toList()));
        for (var line : List.of("enable on", "enable off", "status", "week 3", "week 3 2", "week real", "lamp 2 light", "lamp 2 dark", "lamp 2 goal 100", "chapter 1 open",
                "finale day", "finale close", "finale clear", "finale show", "finale show fast", "finale show caught", "finale show fast shattered",
                "finale resume", "finale restart", "finale stop", "finale stop forget", "finale tell", "finale show fast caught anyway", "finale move 15")) {
            var node = commands;
            for (var word : line.split(" ")) {
                var named = node.getChild(word);
                node = named != null ? named : node.getChildren().stream().filter(child -> child instanceof com.mojang.brigadier.tree.ArgumentCommandNode).findFirst().orElseThrow();
            }
            assertNotNull(node.getCommand(), line);
        }
    }
}
