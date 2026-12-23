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
import java.util.List;
import net.minecraft.world.level.block.Rotation;

/**
 * The ground of the first torn Charter, laid by hand: the camp, an orchard, a pond to one side, the great tree, and behind the tree an isle whose
 * bridge is not there until someone looks. It has neither a mechanic nor a twist, which is what tells its plan from a Charter's.
 */
final class TornIsles {
    private static final Cell CAMP = new Cell(0, 0), ORCHARD = new Cell(0, -1), POND = new Cell(1, -1), TREE = new Cell(0, -2), BEHIND = new Cell(0, -3);
    static final String TREE_ISLE = "elder";
    /** Where to stand, one after another in any order. */
    static final List<String> LANDMARKS = List.of("orchard", "lilypond", TREE_ISLE);
    /** The isle of each wild. */
    static final List<String> HOMES = List.of("orchard", "orchard", "lilypond", "lilypond", TREE_ISLE, "mushrooms");
    /** Behind the great tree, from the camp: a player this near it on the ground finds the bridge. */
    static final int BEHIND_X = 4, BEHIND_Z = 2 * -AtlasExpedition.SPACING - 13;
    static final double FINDS = 5;

    static final AtlasMap MAP = new AtlasMap("grass", "The Drifting Orchard", Shape.SPINE, Contract.SURVEY, null,
            List.of(new Region("The orchard", Habitat.SPROUT), new Region("The pond", Habitat.SPROUT), new Region("The great tree", Habitat.SPROUT)), "");

    static final ExpeditionLayout LAYOUT = new ExpeditionLayout(List.of(
            new Placed(ExpeditionLayout.CAMP, CAMP, Rotation.NONE, 0, 0, "the camp", null),
            isle("orchard", ORCHARD, 3), isle("lilypond", POND, 1), isle(TREE_ISLE, TREE, 8), isle("mushrooms", BEHIND, 6)),
            List.of(new Bridge(CAMP, ORCHARD), new Bridge(ORCHARD, POND), new Bridge(ORCHARD, TREE)),
            List.of(new Secret(new Bridge(TREE, BEHIND), Rumor.HIDDEN_ISLE)));

    private TornIsles() {}

    private static Placed isle(String name, Cell cell, int height) { return new Placed(name, cell, Rotation.NONE, height, 0, ExpeditionHunt.islandName(name), null); }

    static AtlasDirector.Plan plan(long seed) { return new AtlasDirector.Plan(seed, MAP, Contract.SURVEY, List.of(), null, AtlasDirector.Dials.NONE, LAYOUT); }

    static Bridge secret() { return LAYOUT.secrets().get(0).bridge(); }
}
