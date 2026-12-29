package com.ascensionlib.expedition;

import static org.junit.jupiter.api.Assertions.*;

import com.cobbleascend.domain.v1.CinderColosseum;
import com.cobbleascend.domain.v1.DragonsRest;
import com.cobbleascend.domain.v1.EmberwingRoost;
import com.cobbleascend.domain.v1.ChorusWorldtree;
import com.cobbleascend.domain.v1.SleepingColossus;
import com.cobbleascend.domain.v1.StarfallObservatory;
import com.cobbleascend.domain.v1.Tidelight;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.HangingFoundry;
import com.cobbleascend.domain.v1.HollowMoon;
import com.cobbleascend.domain.v1.LostArk;
import com.cobbleascend.domain.v1.MirroredTemple;
import com.cobbleascend.domain.v1.MeridianGate;
import com.cobbleascend.domain.v1.MidnightCarnival;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The expeditions as they ship (tools/expeditions/<name>.py writes them): everything a player needs to finish one is in its templates. */
class ExpeditionDataTest {
    /** Its tiles along x and z, the set it generates in, and the blocks that share a mark because any of them can finish the step. */
    private record Built(int tilesX, int tilesZ, String set, Set<String> shared) {}

    private static final Map<String, Built> BUILT = Map.ofEntries(Map.entry("meridian_gate", new Built(7, 6, "nether_expeditions", Set.of())),
            Map.entry("hollow_moon", new Built(7, 7, "end_expeditions", Set.of("light_rose", "light_mint", "light_gold", "light_sky"))),
            Map.entry("cinder_colosseum", new Built(7, 8, "nether_expeditions", Set.of("brazier_ember", "brazier_tide", "brazier_leaf", "brazier_spark"))),
            Map.entry("lost_ark", new Built(8, 7, "end_expeditions", LostArk.Crate.all().stream().map(crate -> "crate_" + crate.id()).collect(java.util.stream.Collectors.toSet()))),
            Map.entry("dragons_rest", new Built(9, 6, "nether_expeditions", Set.of("rib_pale", "rib_burnt", "rib_amber", "rib_red", "gap_1", "gap_2", "gap_3", "gap_4"))),
            Map.entry("hanging_foundry", new Built(7, 8, "nether_expeditions", Set.of("valve_red", "valve_white", "valve_black", "valve_gold"))),
            Map.entry("emberwing_roost", new Built(7, 7, "nether_expeditions", Set.of("sluice_1", "sluice_2", "sluice_3", "sluice_4"))),
            Map.entry("starfall_observatory", new Built(7, 7, "end_expeditions", Set.of("gear_inner", "gear_middle", "gear_outer"))),
            Map.entry("chorus_worldtree", new Built(7, 7, "end_expeditions", Set.of("bell_red", "bell_gold", "bell_blue", "bell_white"))),
            Map.entry("mirrored_temple", new Built(7, 7, "end_expeditions", Set.of("lamp_sun", "lamp_flame", "lamp_leaf", "lamp_moon", "lamp_wave", "lamp_star"))),
            Map.entry("midnight_carnival", new Built(7, 7, "overworld_expeditions", Set.of())),
            Map.entry("tidelight", new Built(7, 7, "ocean_expeditions", Set.of("mirror_coral", "mirror_amber", "mirror_kelp", "mirror_tide"))),
            Map.entry("sleeping_colossus", new Built(7, 7, "overworld_expeditions", Set.of())));

    private JsonObject json(String path) {
        var stream = getClass().getResourceAsStream("/data/ascensionlib/" + path);
        assertNotNull(stream, "Missing " + path + "; run its script in tools/expeditions");
        return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private CompoundTag tile(String name, int x, int z) {
        try (var stream = getClass().getResourceAsStream("/data/ascensionlib/structure/" + name + "/t" + x + "_" + z + ".nbt")) {
            assertNotNull(stream, "Missing tile " + x + "," + z);
            return NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap());
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
    }

    /** The markers in all its tiles, and how many of each person's marker. */
    private void read(String name, Map<String, Integer> markers, Map<Integer, Integer> trainers, Set<String> joints) {
        for (int x = 0; x < BUILT.get(name).tilesX(); x++) {
            for (int z = 0; z < BUILT.get(name).tilesZ(); z++) {
                var tile = tile(name, x, z);
                var palette = tile.getList("palette", Tag.TAG_COMPOUND);
                for (Tag raw : tile.getList("blocks", Tag.TAG_COMPOUND)) {
                    var block = (CompoundTag) raw;
                    var state = palette.getCompound(block.getInt("state"));
                    if (state.getString("Name").equals("minecraft:light")) trainers.merge(Integer.parseInt(state.getCompound("Properties").getString("level")), 1, Integer::sum);
                    var data = block.getCompound("nbt");
                    if (data.contains("LootTable")) markers.merge(data.getString("LootTable"), 1, Integer::sum);
                    if (data.getString("id").equals("minecraft:jigsaw") && !data.getString("pool").equals("minecraft:empty")) joints.add(data.getString("pool"));
                }
            }
        }
    }

    @Test
    void everythingTheStepsAskForStandsInTheTemplates() {
        assertEquals(BUILT.keySet(), new HashSet<>(Expeditions.all().stream().map(Expedition::id).toList()));
        for (var expedition : Expeditions.all()) {
            var markers = new HashMap<String, Integer>();
            var people = new HashMap<Integer, Integer>();
            read(expedition.id(), markers, people, new HashSet<>());
            var venue = Expeditions.venue(expedition);
            var done = new HashSet<String>();
            var secrets = new HashSet<String>();
            for (var entry : markers.entrySet()) {
                var id = ResourceLocation.parse(entry.getKey());
                var thing = Expeditions.thing(id);
                assertTrue(thing.isPresent(), "nothing answers to " + id);
                assertSame(expedition, thing.get().expedition());
                assertEquals(0, json("loot_table/" + id.getPath() + ".json").getAsJsonArray("pools").size(), "a marker must stay empty, so unpacking one yields nothing");
                thing.get().secret().ifPresent(secrets::add);
                thing.get().mark().ifPresent(mark -> {
                    assertTrue(expedition.step(mark[0]).marks().contains(mark[1]), id.toString());
                    assertEquals(1, entry.getValue(), id + " must stand there once");
                    assertTrue(done.add(mark[0] + "/" + mark[1]) || BUILT.get(expedition.id()).shared().contains(thing.get().id()), id + " gives what another block gives");
                });
            }
            done.add(Expedition.LEAD + "/" + Expedition.DONE);              // a battle, below
            if (expedition == CinderColosseum.EXPEDITION) for (var round : CinderColosseum.Round.values()) if (venue.person(round.post()).isPresent()) done.add(CinderColosseum.ROUNDS + "/" + round.mark());
            if (expedition == LostArk.EXPEDITION) for (var post : List.of(LostArk.DECK, LostArk.HOLD)) if (venue.person(post).isPresent()) done.add(LostArk.CREW + "/" + post);
            if (expedition == DragonsRest.EXPEDITION) for (var post : List.of(DragonsRest.CAMP, DragonsRest.PIT)) if (venue.person(post).isPresent()) done.add(DragonsRest.GANG + "/" + post);
            if (expedition == HangingFoundry.EXPEDITION) for (var foreman : HangingFoundry.Foreman.values()) if (venue.person(foreman.post()).isPresent()) done.add(HangingFoundry.KEYS + "/" + foreman.post());
            if (expedition == EmberwingRoost.EXPEDITION) for (var warden : EmberwingRoost.Warden.values()) if (venue.person(warden.post()).isPresent()) done.add(EmberwingRoost.CLIMB + "/" + warden.post());
            if (expedition == StarfallObservatory.EXPEDITION) for (var who : StarfallObservatory.Astronomer.values()) if (venue.person(who.post()).isPresent()) done.add(StarfallObservatory.POWER + "/" + who.post());
            if (expedition == ChorusWorldtree.EXPEDITION) for (var who : ChorusWorldtree.Ranger.values()) if (venue.person(who.post()).isPresent()) done.add(ChorusWorldtree.CLIMB + "/" + who.post());
            if (expedition == MirroredTemple.EXPEDITION) for (var who : MirroredTemple.Guardian.values()) if (venue.person(who.post()).isPresent()) done.add(MirroredTemple.GUARDIANS + "/" + who.post());
            if (expedition == MidnightCarnival.EXPEDITION) for (var who : MidnightCarnival.Keeper.values()) if (venue.person(who.post()).isPresent()) done.add(MidnightCarnival.STALLS + "/" + who.post());
            if (expedition == Tidelight.EXPEDITION) for (var who : Tidelight.Mate.values()) if (venue.person(who.post()).isPresent()) done.add(Tidelight.LENSES + "/" + who.post());
            if (expedition == SleepingColossus.EXPEDITION) for (var who : SleepingColossus.Finder.values()) if (venue.person(who.post()).isPresent()) done.add(SleepingColossus.STONES + "/" + who.post());
            for (var step : expedition.steps()) for (var mark : step.marks()) assertTrue(done.contains(step.id() + "/" + mark), "nothing gives " + step.id() + "/" + mark);
            assertEquals(expedition.secrets(), secrets);
            for (var person : venue.people()) if (!person.post().isEmpty()) assertEquals(1, people.get(person.level()), person.post() + " stands there once");
            for (int level : people.keySet()) if (level <= Venue.HIGHEST_MARKER) assertTrue(venue.person(level).isPresent(), "nobody for marker " + level);
        }
    }

    @Test
    void theTilesHangTogether() {
        for (var entry : BUILT.entrySet()) {
            var name = entry.getKey();
            var joints = new HashSet<String>();
            read(name, new HashMap<>(), new HashMap<>(), joints);
            assertEquals(entry.getValue().tilesX() * entry.getValue().tilesZ() - 1, joints.size(), "every tile but the first is reached from another");
            for (var pool : joints) json("worldgen/template_pool/" + ResourceLocation.parse(pool).getPath() + ".json");
            var structure = json("worldgen/structure/" + name + ".json");
            assertEquals("ascensionlib:" + name + "/t3_3", structure.get("start_pool").getAsString());
            assertEquals("top_layer_modification", structure.get("step").getAsString());
            assertEquals("ignore_waterlogging", structure.get("liquid_settings").getAsString());
            assertTrue(json("worldgen/structure_set/" + entry.getValue().set() + ".json").getAsJsonArray("structures").toString().contains("ascensionlib:" + name + "\""));
            assertTrue(json("tags/worldgen/biome/has_structure/" + name + ".json").getAsJsonArray("values").size() > 0);
        }
    }

    /** How rare the owner wants them (2026-12-24): a find, yet not one most players never make. Measured walks are in docs/EXPEDITIONS-DESIGN.md. */
    @Test
    void thePlacesAreAsRareAsAgreedAndNeverOverlap() {
        var agreed = Map.of("nether_expeditions", List.of(64, 24), "end_expeditions", List.of(32, 12), "overworld_expeditions", List.of(128, 48));
        for (var entry : agreed.entrySet()) {
            var set = json("worldgen/structure_set/" + entry.getKey() + ".json");
            var placement = set.getAsJsonObject("placement");
            assertEquals(entry.getValue(), List.of(placement.get("spacing").getAsInt(), placement.get("separation").getAsInt()), entry.getKey());
            for (var structure : set.getAsJsonArray("structures")) assertEquals(1, structure.getAsJsonObject().get("weight").getAsInt(), "no place is favoured");
            // a place grows from its fourth tile, turned any way: two of them reach at most this many chunks towards each other
            int widest = BUILT.values().stream().filter(built -> built.set().equals(entry.getKey())).mapToInt(built -> Math.max(built.tilesX(), built.tilesZ())).max().orElseThrow();
            int stray = entry.getKey().equals("overworld_expeditions") ? com.ascensionlib.worldgen.OpenGround.STRAY : 0;      // those look for level land
            assertTrue(2 * (widest - 3 + stray) + 1 <= placement.get("separation").getAsInt(), entry.getKey() + " could overlap");
        }
    }

    @Test
    void everyoneHasTheirClassAndTheirWords() {
        for (var expedition : Expeditions.all()) {
            var venue = Expeditions.venue(expedition);
            for (var person : venue.people()) {
                var npc = json("npcs/" + person.npcClass() + ".json");
                assertTrue(npc.get("invulnerable").getAsBoolean());
                assertTrue(npc.getAsJsonArray("names").size() > 0);
                assertEquals(!person.friendly(), npc.getAsJsonObject("battleConfiguration").get("canChallenge").getAsBoolean(), person.npcClass());
                if (!person.friendly()) for (int pick : new int[] {0, 1}) assertFalse(venue.shout(person, pick).isBlank());
            }
            var lead = venue.person(Expedition.LEAD).orElseThrow();
            assertEquals(lead.title(), json("npcs/" + lead.npcClass() + ".json").getAsJsonArray("names").get(0).getAsString());
        }
    }

    /** What a player on the moon can do next always sparkles, whichever wish they grant first. */
    @Test
    void theMoonAlwaysShowsSomethingToDo() {
        var moon = Expeditions.venue(HollowMoon.EXPEDITION);
        var things = List.of("folk_baker", "folk_lamplighter", "folk_child", "cleffa_1", "cleffa_2", "cleffa_3").stream().map(id -> new Expeditions.Thing(HollowMoon.EXPEDITION, id)).toList();
        java.util.function.Function<ExpeditionRecords.Visit, List<String>> shown = visit -> things.stream().filter(thing -> moon.wants(visit, thing)).map(Expeditions.Thing::id).toList();
        var visit = new ExpeditionRecords.Visit();
        assertEquals(6, shown.apply(visit).size());
        visit.notes.addAll(List.of("asked_baker", "asked_child", "asked_lamplighter"));
        assertEquals(List.of("cleffa_1", "cleffa_2", "cleffa_3"), shown.apply(visit));
        assertEquals("Help the townsfolk 0/3", moon.tracker(visit));
        visit.beaten.add(HollowMoon.CAMP);
        assertTrue(shown.apply(visit).contains("folk_baker"));
        assertEquals("Go back to Odile 0/3", moon.tracker(visit));
        assertFalse(moon.standsDown(visit));
        visit.progress = HollowMoon.EXPEDITION.mark(visit.progress, HollowMoon.TOWN, "baker").progress();
        assertEquals("Help the townsfolk 1/3", moon.tracker(visit));
        visit.notes.addAll(List.of("cleffa_1", "cleffa_2", "cleffa_3"));
        assertEquals(List.of("folk_child"), shown.apply(visit));
        assertEquals("Go back to Wren 1/3", moon.tracker(visit));
        var light = new Expeditions.Thing(HollowMoon.EXPEDITION, "light_sky");
        assertFalse(moon.wants(visit, light));
        for (var who : List.of("child", "lamplighter")) visit.progress = HollowMoon.EXPEDITION.mark(visit.progress, HollowMoon.TOWN, who).progress();
        assertTrue(moon.wants(visit, light));
        visit.beaten.add(HollowMoon.MINE);
        assertTrue(moon.standsDown(visit));
    }

    /** The bracket is fought in order, a duelist whose round has not come waits, and the tracker always names who or what is next. */
    @Test
    void theCupIsFoughtInOrder() {
        var cup = Expeditions.venue(CinderColosseum.EXPEDITION);
        java.util.function.BiFunction<ExpeditionRecords.Visit, String, Boolean> waits = (visit, post) -> cup.notYet(visit, cup.person(post).orElseThrow());
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Round 1 of 3: beat Duelist Kell", cup.tracker(visit));
        assertFalse(waits.apply(visit, "round_1"));
        for (var post : List.of("round_2", "round_3", Expedition.LEAD)) assertTrue(waits.apply(visit, post), post);
        visit.beaten.add("round_1");
        visit.progress = CinderColosseum.EXPEDITION.mark(visit.progress, CinderColosseum.ROUNDS, "1").progress();
        assertEquals("Round 2 of 3: beat Duelist Amara", cup.tracker(visit));
        assertFalse(waits.apply(visit, "round_1"), "beaten is not waiting");
        assertFalse(waits.apply(visit, "round_2"));
        visit.beaten.addAll(List.of("round_2", "round_3"));
        for (var mark : List.of("2", "3")) visit.progress = CinderColosseum.EXPEDITION.mark(visit.progress, CinderColosseum.ROUNDS, mark).progress();
        assertEquals("Read the old carvings 0/3", cup.tracker(visit));
        assertTrue(waits.apply(visit, Expedition.LEAD));
        var tide = new Expeditions.Thing(CinderColosseum.EXPEDITION, "brazier_tide");
        assertFalse(cup.wants(visit, tide), "the carvings first");
        for (var mark : List.of("1", "2", "3")) visit.progress = CinderColosseum.EXPEDITION.mark(visit.progress, CinderColosseum.CARVINGS, mark).progress();
        assertTrue(cup.wants(visit, tide));
        visit.dials = new java.util.ArrayList<>(List.of("TIDE", "TIDE", "SMOKE"));
        assertEquals(List.of(CinderColosseum.Flame.TIDE), ColosseumVenue.lit(visit), "nonsense in a save is left out");
        assertFalse(cup.wants(visit, tide));
        assertEquals("Rekindle the four braziers 1/4", cup.tracker(visit));
        visit.progress = CinderColosseum.EXPEDITION.mark(visit.progress, CinderColosseum.FLAMES, Expedition.DONE).progress();
        assertEquals("Face Champion Vesna", cup.tracker(visit));
        assertFalse(waits.apply(visit, Expedition.LEAD));
    }

    /** The crates sparkle once every page is read, but not one the player has looked into; the pirates give up with their mates. */
    @Test
    void theArksCargoWaitsForTheLog() {
        var ark = Expeditions.venue(LostArk.EXPEDITION);
        var visit = new ExpeditionRecords.Visit();
        var crate = new Expeditions.Thing(LostArk.EXPEDITION, "crate_red_fruit");
        var captain = ark.person(Expedition.LEAD).orElseThrow();
        assertFalse(ark.wants(visit, crate));
        assertTrue(ark.wants(visit, new Expeditions.Thing(LostArk.EXPEDITION, "log_2")));
        for (var page : List.of("1", "2", "3")) visit.progress = LostArk.EXPEDITION.mark(visit.progress, LostArk.LOG, page).progress();
        assertTrue(ark.wants(visit, crate));
        visit.dials = new java.util.ArrayList<>(List.of("red_fruit", "nonsense"));
        assertEquals(List.of("red_fruit"), ArkVenue.opened(visit).stream().map(LostArk.Crate::id).toList(), "nonsense in a save is left out");
        assertFalse(ark.wants(visit, crate));
        visit.progress = LostArk.EXPEDITION.mark(visit.progress, LostArk.KEY, Expedition.DONE).progress();
        assertTrue(ark.notYet(visit, captain));
        visit.beaten.add(LostArk.HOLD);
        assertFalse(ark.standsDown(visit));
        visit.beaten.add(LostArk.DECK);
        assertTrue(ark.standsDown(visit));
        for (var mark : List.of(LostArk.DECK, LostArk.HOLD)) visit.progress = LostArk.EXPEDITION.mark(visit.progress, LostArk.CREW, mark).progress();
        assertFalse(ark.notYet(visit, captain));
        assertEquals("not with the fruit, and not with the honey", ArkVenue.clue(new LostArk.Page(java.util.Optional.empty(), List.of(LostArk.Cargo.FRUIT, LostArk.Cargo.HONEY))));
    }

    /** The crates sparkle until a rib is in hand, then the empty gaps do, and with every gap filled but not rightly, all of them; the tracker says what is carried. */
    @Test
    void theRibsAreCarriedToTheirGaps() {
        var rest = Expeditions.venue(DragonsRest.EXPEDITION);
        var things = java.util.stream.Stream.of("rib_pale", "rib_burnt", "rib_amber", "rib_red", "gap_1", "gap_2", "gap_3", "gap_4").map(id -> new Expeditions.Thing(DragonsRest.EXPEDITION, id)).toList();
        java.util.function.Function<ExpeditionRecords.Visit, List<String>> shown = visit -> things.stream().filter(thing -> rest.wants(visit, thing)).map(Expeditions.Thing::id).toList();
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Beat the poachers' two foremen 0/2", rest.tracker(visit));
        assertEquals(List.of(), shown.apply(visit), "the notes first");
        for (var mark : List.of(DragonsRest.CAMP, DragonsRest.PIT)) visit.progress = DragonsRest.EXPEDITION.mark(visit.progress, DragonsRest.GANG, mark).progress();
        for (var mark : List.of("1", "2", "3")) visit.progress = DragonsRest.EXPEDITION.mark(visit.progress, DragonsRest.NOTES, mark).progress();
        assertEquals("Put the missing ribs back 0/4", rest.tracker(visit));
        assertEquals(List.of("rib_pale", "rib_burnt", "rib_amber", "rib_red"), shown.apply(visit));
        visit.dials = new java.util.ArrayList<>(List.of("2:pale", "hand:red", "nonsense"));
        assertEquals("Carry the Red Rib to a gap 1/4", rest.tracker(visit));
        assertEquals(List.of("gap_1", "gap_3", "gap_4"), shown.apply(visit));
        visit.dials = new java.util.ArrayList<>(List.of("1:red", "2:pale", "3:amber", "4:burnt"));
        assertEquals("Ribs in the wrong gaps: swap them", rest.tracker(visit));
        assertEquals(List.of("gap_1", "gap_2", "gap_3", "gap_4"), shown.apply(visit));
        visit.progress = DragonsRest.EXPEDITION.mark(visit.progress, DragonsRest.SKELETON, Expedition.DONE).progress();
        assertEquals("Face Boss Varga", rest.tracker(visit));
        assertEquals(List.of(), shown.apply(visit));
        assertFalse(rest.notYet(visit, rest.person(Expedition.LEAD).orElseThrow()));
    }

    /** The tracker names the next astronomer; the gears wait for the charts, and only planets the player has read about are counted. */
    @Test
    void theObservatorysGearsWaitForTheCharts() {
        var observatory = Expeditions.venue(StarfallObservatory.EXPEDITION);
        var gear = new Expeditions.Thing(StarfallObservatory.EXPEDITION, "gear_outer");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Power the dome: beat Astronomer Lyra 0/3", observatory.tracker(visit));
        for (var astronomer : StarfallObservatory.Astronomer.values()) {
            visit.beaten.add(astronomer.post());
            visit.progress = StarfallObservatory.EXPEDITION.mark(visit.progress, StarfallObservatory.POWER, astronomer.post()).progress();
        }
        assertFalse(observatory.standsDown(visit), "the dome is still guarded");
        assertEquals("Study the star charts 0/3", observatory.tracker(visit));
        assertFalse(observatory.wants(visit, gear), "the charts first");
        for (var mark : List.of("1", "2", "3")) visit.progress = StarfallObservatory.EXPEDITION.mark(visit.progress, StarfallObservatory.CHARTS, mark).progress();
        assertTrue(observatory.wants(visit, gear));
        assertEquals("Set the planets", observatory.tracker(visit));
        assertTrue(observatory.notYet(visit, observatory.person(Expedition.LEAD).orElseThrow()));
        visit.progress = StarfallObservatory.EXPEDITION.mark(visit.progress, StarfallObservatory.PLANETS, Expedition.DONE).progress();
        assertFalse(observatory.notYet(visit, observatory.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Head Astronomer Altair", observatory.tracker(visit));
        assertFalse(observatory.wants(visit, gear));
    }

    /** The tracker names the next ranger, then the verse to ring and what has been rung of it; the bells wait for the verses. */
    /** A trainer is dressed again whenever it is loaded, and then only its post, its rank and its NPC class are known. */
    @Test
    void everyGuardIsKnownAgainByTheirClass() {
        for (var expedition : Expeditions.all()) {
            var venue = Expeditions.venue(expedition);
            for (var person : venue.people()) {
                var again = venue.personFor(person.post(), person.marker().rank(), person.npcClass());
                assertEquals(person.skin(), again.skin(), expedition.id());
                assertEquals(person.title(), again.title(), expedition.id());
            }
        }
    }

    /** The tracker names the next stall, then the board and how much of it is open; the Ringmaster waits for the lights. */
    @Test
    void theCarnivalsBoardWaitsForThreeTickets() {
        var fair = Expeditions.venue(MidnightCarnival.EXPEDITION);
        var rules = new Expeditions.Thing(MidnightCarnival.EXPEDITION, "rules");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Win at the stalls: Keeper Milo, at the yellow stall, first on the right 0/3", fair.tracker(visit));
        assertFalse(fair.wants(visit, rules));
        for (var keeper : MidnightCarnival.Keeper.values()) {
            visit.beaten.add(keeper.post());
            visit.progress = MidnightCarnival.EXPEDITION.mark(visit.progress, MidnightCarnival.STALLS, keeper.post()).progress();
        }
        assertTrue(fair.wants(visit, rules));
        assertEquals("Voltorb Flip: turn over every 2 and 3", fair.tracker(visit));
        visit.dials = MidnightCarnival.Game.NEW.turn(new MidnightCarnival.Plate(0, 0)).save();
        assertEquals("Voltorb Flip: turn over every 2 and 3 (1 plate open)", fair.tracker(visit));
        assertTrue(fair.notYet(visit, fair.person(Expedition.LEAD).orElseThrow()));
        visit.progress = MidnightCarnival.EXPEDITION.mark(visit.progress, MidnightCarnival.BOARD, Expedition.DONE).progress();
        assertFalse(fair.notYet(visit, fair.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Ringmaster Barnaby", fair.tracker(visit));
    }

    /** The tracker names the next lens, then the lamp, then how many mirrors the light goes through; the mirrors sparkle once there is light. */
    @Test
    void theTidelightsMirrorsWaitForTheLamp() {
        var tide = Expeditions.venue(Tidelight.EXPEDITION);
        var lamp = new Expeditions.Thing(Tidelight.EXPEDITION, "lamp");
        var mirror = new Expeditions.Thing(Tidelight.EXPEDITION, "mirror_coral");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Get the lens from Mate Gannet, on the steps to the tower 0/3", tide.tracker(visit));
        assertFalse(tide.wants(visit, lamp));
        for (var mate : Tidelight.Mate.values()) {
            visit.beaten.add(mate.post());
            visit.progress = Tidelight.EXPEDITION.mark(visit.progress, Tidelight.LENSES, mate.post()).progress();
        }
        assertEquals("Light the great lamp", tide.tracker(visit));
        assertTrue(tide.wants(visit, lamp));
        assertFalse(tide.wants(visit, mirror));
        visit.progress = Tidelight.EXPEDITION.mark(visit.progress, Tidelight.LAMP, Expedition.DONE).progress();
        visit.dials = List.of("coral>kelp", "lit:2");
        assertTrue(tide.wants(visit, mirror));
        assertEquals("Carry the light to the pearl: through 2 of 4 mirrors", tide.tracker(visit));
        visit.dials = List.of("coral>kelp", "lit:4");
        assertEquals("Carry the light to the pearl: turn the last mirror to it", tide.tracker(visit));
        assertTrue(tide.notYet(visit, tide.person(Expedition.LEAD).orElseThrow()));
        visit.progress = Tidelight.EXPEDITION.mark(visit.progress, Tidelight.PEARL, Expedition.DONE).progress();
        assertFalse(tide.notYet(visit, tide.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Captain Morwen", tide.tracker(visit));
    }

    /** The tracker names the next stone, then how to slide them; the notes sparkle until the first one is pushed, and the chief waits for the giant to wake. */
    @Test
    void theColossusPictureWaitsForThreeStones() {
        var giant = Expeditions.venue(SleepingColossus.EXPEDITION);
        var rules = new Expeditions.Thing(SleepingColossus.EXPEDITION, "rules");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Get the stone from Hunter Brannoc, at the camp in the giant's open hand 0/3", giant.tracker(visit));
        assertFalse(giant.wants(visit, rules));
        for (var finder : SleepingColossus.Finder.values()) {
            visit.beaten.add(finder.post());
            visit.progress = SleepingColossus.EXPEDITION.mark(visit.progress, SleepingColossus.STONES, finder.post()).progress();
        }
        assertTrue(giant.wants(visit, rules));
        assertEquals("Slide the picture together: crouch on a stone beside the gap", giant.tracker(visit));
        visit.dials = new SleepingColossus.Game(SleepingColossus.Stones.WHOLE.slide(5), 1).save();
        assertFalse(giant.wants(visit, rules));
        assertTrue(giant.notYet(visit, giant.person(Expedition.LEAD).orElseThrow()));
        visit.progress = SleepingColossus.EXPEDITION.mark(visit.progress, SleepingColossus.PICTURE, Expedition.DONE).progress();
        assertFalse(giant.notYet(visit, giant.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Regigigas", giant.tracker(visit));
    }

    /** What a place in the open stands on: the middle height of its land, and nowhere at all if any of it is too far from that. */
    /** With the battle mod Regigigas calls its golems, without it their NPC class sends out the same four one after the other. */
    @Test
    void theColossusBossIsTheSameWithAndWithoutTheBattleMod() throws Exception {
        var boss = ColossusVenue.REGIGIGAS;
        var team = new java.util.ArrayList<String>();
        json("npcs/colossus_boss.json").getAsJsonObject("party").getAsJsonArray("pokemon").forEach(mon -> team.add(mon.getAsString()));
        assertEquals(boss.pokemon(), team.getFirst());
        assertEquals(boss.companions(), team.subList(1, team.size()));
    }

    @Test
    void theOpenPlacesAskForLevelLand() {
        assertEquals(java.util.OptionalInt.of(68), com.ascensionlib.worldgen.OpenGround.ground(66, 70, 68, 69, 67));
        assertEquals(java.util.OptionalInt.of(68), com.ascensionlib.worldgen.OpenGround.ground(68, 68, 68, 68, 80), "one knoll is cut away");
        assertTrue(com.ascensionlib.worldgen.OpenGround.ground(68, 68, 68, 68, 54).isEmpty(), "but not a cliff");
        var slope = java.util.stream.IntStream.range(0, 64).map(i -> 60 + i / 3).toArray();
        assertTrue(com.ascensionlib.worldgen.OpenGround.ground(slope).isEmpty(), "nor a hillside");
        var land = json("worldgen/structure/midnight_carnival.json");
        assertEquals("beard_box", land.get("terrain_adaptation").getAsString());
        assertTrue(land.get("max_distance_from_center").getAsInt() <= 116, "the game refuses more with an adapted terrain");
    }

    @Test
    void theTemplesLampsWaitForBothGuardians() {
        var temple = Expeditions.venue(MirroredTemple.EXPEDITION);
        var lamp = new Expeditions.Thing(MirroredTemple.EXPEDITION, "lamp_sun");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Beat both guardians: Guardian Aviva, in the white hall 0/2", temple.tracker(visit));
        assertFalse(temple.wants(visit, lamp));
        for (var guardian : MirroredTemple.Guardian.values()) {
            visit.beaten.add(guardian.post());
            visit.progress = MirroredTemple.EXPEDITION.mark(visit.progress, MirroredTemple.GUARDIANS, guardian.post()).progress();
        }
        assertTrue(temple.wants(visit, lamp));
        assertEquals("Light the white lamps as the dark ones burn (lit: none)", temple.tracker(visit));
        visit.dials = List.of("star", "sun");
        assertEquals("Light the white lamps as the dark ones burn (lit: Sun, Star)", temple.tracker(visit));
        assertTrue(temple.notYet(visit, temple.person(Expedition.LEAD).orElseThrow()));
        visit.progress = MirroredTemple.EXPEDITION.mark(visit.progress, MirroredTemple.LAMPS, Expedition.DONE).progress();
        assertFalse(temple.notYet(visit, temple.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Oracle Hannah", temple.tracker(visit));
        assertFalse(temple.wants(visit, lamp));
    }

    @Test
    void theWorldtreesBellsWaitForTheVerses() {
        var tree = Expeditions.venue(ChorusWorldtree.EXPEDITION);
        var bell = new Expeditions.Thing(ChorusWorldtree.EXPEDITION, "bell_red");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Climb the tree: beat Ranger Hazel 0/3", tree.tracker(visit));
        for (var ranger : ChorusWorldtree.Ranger.values()) {
            visit.beaten.add(ranger.post());
            visit.progress = ChorusWorldtree.EXPEDITION.mark(visit.progress, ChorusWorldtree.CLIMB, ranger.post()).progress();
        }
        assertEquals("Learn the villagers' tune 0/3", tree.tracker(visit));
        assertFalse(tree.wants(visit, bell), "the verses first");
        for (var mark : List.of("1", "2", "3")) visit.progress = ChorusWorldtree.EXPEDITION.mark(visit.progress, ChorusWorldtree.VERSES, mark).progress();
        assertTrue(tree.wants(visit, bell));
        assertEquals("Ring the flower bells: verse 1 of 3", tree.tracker(visit));
        visit.dials = List.of("1", "red", "gold");
        assertEquals("Ring the flower bells: verse 2 of 3 (Red, Gold)", tree.tracker(visit));
        assertTrue(tree.notYet(visit, tree.person(Expedition.LEAD).orElseThrow()));
        visit.progress = ChorusWorldtree.EXPEDITION.mark(visit.progress, ChorusWorldtree.BELLS, Expedition.DONE).progress();
        assertFalse(tree.notYet(visit, tree.person(Expedition.LEAD).orElseThrow()));
        assertEquals("Face Elder Yarrow", tree.tracker(visit));
        assertFalse(tree.wants(visit, bell));
    }

    /** The tracker names the next warden; the sluices wait for the notes, and the chest in the bird's heart for the bird. */
    @Test
    void theRoostsBirdWakesWhenItsEggsAreWarm() {
        var roost = Expeditions.venue(EmberwingRoost.EXPEDITION);
        var sluice = new Expeditions.Thing(EmberwingRoost.EXPEDITION, "sluice_2");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Climb the spire: beat Warden Petra 0/3", roost.tracker(visit));
        for (var warden : EmberwingRoost.Warden.values()) {
            visit.beaten.add(warden.post());
            visit.progress = EmberwingRoost.EXPEDITION.mark(visit.progress, EmberwingRoost.CLIMB, warden.post()).progress();
        }
        assertFalse(roost.standsDown(visit), "the stair to the nest is still guarded");
        assertFalse(roost.wants(visit, sluice), "the notes first");
        for (var mark : List.of("1", "2", "3")) visit.progress = EmberwingRoost.EXPEDITION.mark(visit.progress, EmberwingRoost.NOTES, mark).progress();
        assertTrue(roost.wants(visit, sluice));
        assertEquals("Warm the three eggs", roost.tracker(visit));
        visit.dials = new java.util.ArrayList<>(EmberwingRoost.Flow.NONE.turn(2).turn(4).save());
        assertEquals("Warm the eggs: Red 6, Gold 0, Pale 0", roost.tracker(visit));
        assertTrue(roost.shut(visit, "heart").isPresent());
        assertTrue(roost.shut(visit, "falls").isEmpty());
        visit.progress = EmberwingRoost.EXPEDITION.mark(visit.progress, EmberwingRoost.EGGS, Expedition.DONE).progress();
        assertTrue(roost.shut(visit, "heart").isEmpty());
        assertEquals("Face Keeper Solenne", roost.tracker(visit));
        assertFalse(roost.wants(visit, sluice));
    }

    @Test
    void theFoundrysMetalRunsAgainstTheClock() {
        var foundry = Expeditions.venue(HangingFoundry.EXPEDITION);
        var red = new Expeditions.Thing(HangingFoundry.EXPEDITION, "valve_red");
        var gold = new Expeditions.Thing(HangingFoundry.EXPEDITION, "valve_gold");
        var visit = new ExpeditionRecords.Visit();
        assertEquals("Beat Foreman Bessa for a valve key 0/3", foundry.tracker(visit, 5));
        for (var foreman : HangingFoundry.Foreman.values()) {
            assertFalse(foundry.standsDown(visit));
            visit.beaten.add(foreman.post());
            visit.progress = HangingFoundry.EXPEDITION.mark(visit.progress, HangingFoundry.KEYS, foreman.post()).progress();
        }
        assertTrue(foundry.standsDown(visit));
        assertEquals("Read the work logs 0/3", foundry.tracker(visit, 5));
        assertFalse(foundry.wants(visit, red), "the logs first");
        for (var mark : List.of("1", "2", "3")) visit.progress = HangingFoundry.EXPEDITION.mark(visit.progress, HangingFoundry.LOGS, mark).progress();
        assertTrue(foundry.wants(visit, red));
        visit.dials = new java.util.ArrayList<>(List.of("since:1000", "red"));
        assertFalse(foundry.wants(visit, red));
        assertTrue(foundry.wants(visit, gold));
        assertEquals("Valves open 1/4: the metal sets in 80 s", foundry.tracker(visit, 1200));
        assertEquals("Pour the great Poke Ball", foundry.tracker(visit, 1000 + 20 * 90));
        assertTrue(foundry.shut(visit, "ball").isPresent());
        assertTrue(foundry.shut(visit, "slag").isEmpty());
        visit.progress = HangingFoundry.EXPEDITION.mark(visit.progress, HangingFoundry.CAST, Expedition.DONE).progress();
        assertTrue(foundry.shut(visit, "ball").isEmpty());
        assertEquals("Face Forgemaster Hild", foundry.tracker(visit, 1200));
        assertFalse(foundry.wants(visit, gold));
    }

    /** Every place has its own loot, and none of the laboratories': no currency, and an emptied chest is remembered rather than filled again. */
    @Test
    void everyExpeditionHasItsOwnLoot() {
        var owner = new HashMap<String, String>();
        for (var expedition : Expeditions.all()) {
            for (var chest : Expeditions.Chest.values()) {
                var table = json("loot_table/" + chest.tables(expedition).getFirst() + ".json");
                assertFalse(table.getAsJsonArray("pools").isEmpty());
                assertFalse(table.toString().contains("cobblemon-cards"), "an unknown item would void the whole table on a server without that mod");
                assertFalse(table.toString().contains("ascensionlib:"), "no wallet currency");
                for (var pool : table.getAsJsonArray("pools"))
                    for (var entry : pool.getAsJsonObject().getAsJsonArray("entries")) {
                        var item = entry.getAsJsonObject();
                        var name = item.get("name").getAsString().equals("cobblemon:technical_machine") ? item.toString() : item.get("name").getAsString();
                        assertEquals(expedition.id(), owner.computeIfAbsent(name, n -> expedition.id()), name + " is in two places");
                    }
                if (chest != Expeditions.Chest.CRATE) assertEquals("cobblemon-cards", json("loot_table/" + chest.tables(expedition).get(1) + ".json").getAsJsonArray("fabric:load_conditions")
                        .get(0).getAsJsonObject().getAsJsonArray("values").get(0).getAsString());
            }
        }
    }

    /** A place's Charters are of its card packs' types; one that is missing here would never hold a Charter. */
    @Test
    void everyExpeditionHasItsCharterTypes() {
        for (var expedition : Expeditions.all()) {
            var types = com.cobbleascend.domain.v1.CharterDrops.PLACE_TYPES.get(expedition.id());
            assertNotNull(types, expedition.id());
            var packs = json("loot_table/" + Expeditions.Chest.VAULT.tables(expedition).get(1) + ".json").toString();
            assertFalse(types.isEmpty(), expedition.id());
            assertTrue(com.cobbleascend.domain.Rules.TYPES.containsAll(types), expedition.id() + " " + types);
            // the overworld places hold card packs of a generation, which have no type to agree with
            if (packs.contains("booster_pack_gen")) continue;
            for (var type : types) assertTrue(packs.contains("booster_pack_" + type), type);
        }
    }

    @Test
    void recordsSurviveASave() {
        var player = new java.util.UUID(3, 4);
        var records = new ExpeditionRecords();
        var visit = records.visit("meridian_gate|x/1,2", player);
        visit.welcomed = true;
        visit.beaten.add("west");
        visit.opened.add(-77L);
        visit.progress = MeridianGate.EXPEDITION.secret(MeridianGate.EXPEDITION.mark(visit.progress, "generators", "west").progress(), "ring");
        visit.dials = new java.util.ArrayList<>(List.of("GREAT", "POKE", "DUSK", "NONSENSE"));
        visit.notes.add("asked_baker");
        records.rememberPost("meridian_gate|x/1,2", "lead", new net.minecraft.core.BlockPos(1, -2, 3));
        var again = ExpeditionRecords.load(records.save(new CompoundTag(), null), null);
        var back = again.visit("meridian_gate|x/1,2", player);
        assertTrue(back.welcomed);
        assertEquals(visit.progress, back.progress);
        assertEquals(visit.beaten, back.beaten);
        assertEquals(visit.opened, back.opened);
        assertEquals(visit.dials, back.dials);
        assertEquals(visit.notes, back.notes);
        assertEquals(List.of(MeridianGate.Symbol.GREAT, MeridianGate.Symbol.POKE, MeridianGate.Symbol.DUSK, MeridianGate.Symbol.POKE), GateConsoleMenu.dials(back));
        assertEquals(java.util.Collections.nCopies(4, HollowMoon.Phase.NEW), MoonVenue.lights(back));
        assertEquals(new net.minecraft.core.BlockPos(1, -2, 3), again.post("meridian_gate|x/1,2", "lead").orElseThrow());
    }
}
