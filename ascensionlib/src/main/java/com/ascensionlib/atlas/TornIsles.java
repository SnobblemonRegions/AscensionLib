package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Region;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import com.ascensionlib.atlas.AtlasMap.Shape;
import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Cell;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionLayout.Secret;
import com.ascensionlib.atlas.ExpeditionRun.Role;
import com.ascensionlib.web.SeasonLink;
import com.cobbleascend.domain.Rarity;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/**
 * The ground of the torn Charters, laid by hand. They have neither a mechanic nor a twist, which is what tells their plans from a Charter's.
 *
 * <p>The first: the camp, an orchard, a pond to one side, the great tree, and behind the tree an isle whose bridge is not there until someone looks.
 * The second: a snow forest with a cave to one side and a lake to the other; the short bridge north is shut, and the long way past the lake and the
 * observatory leads to the ridge behind it and on to the peak.
 */
final class TornIsles {
    /** What one of them is made of: the isles to stand on for its steps, the one the prize is on, and the isle of each wild. */
    record Ground(String type, AtlasMap map, ExpeditionLayout layout, List<String> marks, String prize, List<String> homes) {
        AtlasDirector.Plan plan(long seed) { return new AtlasDirector.Plan(seed, map, map.contract(), List.of(), null, AtlasDirector.Dials.NONE, layout); }
    }

    private static final Cell CAMP = new Cell(0, 0);
    private static final Placed START = new Placed(ExpeditionLayout.CAMP, CAMP, Rotation.NONE, 0, 0, "the camp", null);

    // the first
    private static final Cell FRUIT = new Cell(0, -1), POND = new Cell(1, -1), TREE = new Cell(0, -2), BEHIND = new Cell(0, -3);
    static final Bridge SECRET = new Bridge(TREE, BEHIND);
    /** Behind the great tree, from the camp: a player this near it on the ground finds the bridge. */
    static final int BEHIND_X = 4, BEHIND_Z = 2 * -AtlasExpedition.SPACING - 13;
    static final double FINDS = 5;
    static final Ground ORCHARD = new Ground("grass", map("grass", "The Drifting Orchard", Contract.SURVEY),
            new ExpeditionLayout(List.of(START, isle("orchard", FRUIT, 3), isle("lilypond", POND, 1), isle("elder", TREE, 8), isle("mushrooms", BEHIND, 6)),
                    List.of(new Bridge(CAMP, FRUIT), new Bridge(FRUIT, POND), new Bridge(FRUIT, TREE)), List.of(new Secret(SECRET, Rumor.HIDDEN_ISLE))),
            List.of("orchard", "lilypond", "elder"), "elder", List.of("orchard", "orchard", "lilypond", "lilypond", "elder", "mushrooms"));

    // the second
    private static final Cell WOOD = new Cell(0, -1), CAVE = new Cell(-1, -1), LAKE = new Cell(1, -1), TOWER = new Cell(1, -2), HIGH = new Cell(0, -2), PEAK = new Cell(0, -3);
    static final Bridge GATE = new Bridge(WOOD, HIGH);
    static final String RIDGE = "aurora_ridge";
    static final Ground AURORA = new Ground("ice", map("ice", "The Broken Aurora", Contract.HUNT),
            new ExpeditionLayout(List.of(START, isle("snow_forest", WOOD, 3), isle("ice_cave", CAVE, 1), isle("frozen_lake", LAKE, 2), isle("observatory", TOWER, 7),
                    isle(RIDGE, HIGH, 9), isle("glacier_peak", PEAK, 14)),
                    List.of(new Bridge(CAMP, WOOD), new Bridge(WOOD, CAVE), new Bridge(WOOD, LAKE), new Bridge(LAKE, TOWER), new Bridge(TOWER, HIGH), GATE, new Bridge(HIGH, PEAK)), List.of()),
            List.of("ice_cave", "frozen_lake", "observatory"), "glacier_peak",
            List.of("snow_forest", "snow_forest", "ice_cave", "ice_cave", "frozen_lake", "observatory", RIDGE, RIDGE));

    private TornIsles() {}

    private static AtlasMap map(String type, String name, Contract contract) {
        var region = new Region(name, Habitat.SPROUT);
        return new AtlasMap(type, name, Shape.SPINE, contract, null, List.of(region, region, region), "");
    }

    private static Placed isle(String name, Cell cell, int height) { return new Placed(name, cell, Rotation.NONE, height, 0, ExpeditionHunt.islandName(name), null); }

    static Placed isle(ExpeditionLayout layout, String name) {
        return layout.islands().stream().filter(p -> p.island().equals(name)).findFirst().orElseThrow();
    }

    static Placed isle(ExpeditionRun run, String name) { return isle(run.layout(), name); }

    /** Sets out who the trip has: the prize kept back until the steps are done, the wilds at once. */
    static void settle(ExpeditionRun run, ExpeditionQuests.Quest quest, TornCharters.Trip trip, Ground ground) {
        quest.prize = run.saved(run.places.any(isle(run, ground.prize())), trip.prize, Role.PRIZE, Rarity.UNCOMMON);
        quest.prize.glows = true;
        run.waiting.remove(quest.prize);
        for (int i = 0; i < trip.wilds.size(); i++)
            run.saved(run.places.any(isle(run, ground.homes().get(i % ground.homes().size()))), trip.wilds.get(i), Role.WILD, null);
    }

    /** Tells the season guide of the arrival or of a step done, with the place to go to next, seen from {@code from}: that is where its light stands. */
    static void told(ExpeditionRun run, TornCharters.Trip trip, String fact, Vec3 from) {
        if (run.player() instanceof ServerPlayer player)
            SeasonLink.post(player, fact, place(trip.number, player.serverLevel().dimension().location().toString(), run.quest.goal(run, from)));
    }

    static JsonObject place(int number, String world, Vec3 at) {
        var out = SeasonLink.and(SeasonLink.with("n", number), "world", world);
        SeasonLink.and(out, "x", (int) Math.floor(at.x));
        SeasonLink.and(out, "y", (int) Math.floor(at.y));
        return SeasonLink.and(out, "z", (int) Math.floor(at.z));
    }
}
