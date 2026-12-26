"""Generates the Abandoned Complex: the Meridian Resonance Institute's Deep Campus (docs/LABORATORY-DESIGN.md, "The Deep Campus").

Writes, under ascensionlib/src/main/resources/data/ascensionlib/:
  structure/laboratory_complex/*.nbt         the pieces (gzip NBT, Minecraft 1.21.1)
  worldgen/template_pool/laboratory_complex/ jigsaw pools
  worldgen/structure/laboratory_complex.json, worldgen/structure_set/laboratory_complex.json
  tags/worldgen/biome/has_structure/laboratory_complex.json
  spawn_pool_world/laboratory_complex.json   the guards (Cobblemon spawn file)
The containers carry the SAME marker loot tables as the Annex (ascensionlib:laboratory/<kind>), so the existing search rules apply unchanged.

Layout (all underground but the pavilion; every cell set, so no water or lava can come in):
  pavilion (surface ruin) -> shaft -> the CONCOURSE (49x32x49, three levels, a central core with the ladder; laboratory_hub.py) -> four wings, each:
  spine -> junction (two side rooms) -> a large end room; the spindle's ladder goes on down to the REACTOR hall.
Pure Python, deterministic. Run: python -I tools/laboratory_complex.py [--peek <piece> [<out dir>]]
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)
from lab_kit import *  # noqa: E402,F401,F403
import lab_kit as K  # noqa: E402

CX = NS + ":laboratory_complex"          # the structure's name: never rename (it is written into generated chunks)
PACK = "laboratory_complex"
UP, DOWN = NS + ":cx_top", NS + ":cx_down"
RAIL = "minecraft:iron_bars"


def pool_ref(name):
    return NS + ":" + PACK + "/" + name


# ================================================================ the concourse (the hub)
from laboratory_hub import concourse, VIEWS as HUB_VIEWS  # noqa: E402


# ================================================================ the pavilion (surface ruin + the shaft)
from laboratory_entrance import pavilion, SHAFT, VIEWS as ENTRANCE_VIEWS  # noqa: E402


# ================================================================ corridors and the junction
from laboratory_wings import junction, spine, VIEWS as WING_VIEWS  # noqa: E402  (the corridors and the transfer hall)


def plug(name, half, height, seed):
    """Seals a doorway nothing could be placed at (the piece did not fit): copper blast shutters in a deepslate wall. The connector itself turns to air, so
    the shutter stands one block behind it."""
    w = 2 * half + 3
    p = Piece(name, 3, height + 2, w, seed)
    p.fill(0, 0, 0, 2, height + 1, w - 1, "minecraft:deepslate_bricks")
    for z in range(1, w - 1):
        p.set(0, 0, z, "minecraft:polished_deepslate")
        for y in range(1, height + 1):
            p.set(0, y, z, "minecraft:air")
            p.set(1, y, z, "minecraft:waxed_chiseled_copper" if y == 3 and z % 2 == 0 else "minecraft:chiseled_tuff" if y == height else "minecraft:waxed_exposed_cut_copper" if y % 2 else "minecraft:waxed_cut_copper")
    p.jigsaw(0, 1, w // 2, "west_up", ENTER)
    return p


# ================================================================ the reactor hall (below the spindle)
from laboratory_reactor import reactor, VIEWS as REACTOR_VIEWS  # noqa: E402


PIECES_COMPLEX = []


# ================================================================ data
import laboratory_halls as E  # noqa: E402  (the end halls)
from laboratory_marks import mark  # noqa: E402
import laboratory_rooms as N  # noqa: E402  (the side rooms)


def all_pieces():
    pieces = [pavilion(), concourse(), reactor(), spine("cx_spine", 1201, "clean"), spine("cx_spine_collapsed", 1202, "collapsed"),
              spine("cx_spine_flooded", 1203, "flooded"), junction(), plug("cx_plug7", 3, 5, 1501), plug("cx_plug5", 2, 4, 1502)]
    pieces += [build() for build, _ in N.SIDE_ROOMS.values()]
    pieces += [build() for build, _ in E.END_HALLS.values()]
    return [mark(p) for p in pieces]


def pool(entries, fallback="minecraft:empty"):
    return {"fallback": fallback, "elements": [{"weight": w, "element": {"element_type": "minecraft:single_pool_element",
                                                                      "location": NS + ":" + PACK + "/" + piece, "projection": "rigid",
                                                                      "processors": NS + ":laboratory_decay"}} for piece, w in entries]}


def pools():
    side = [("cx_" + name, w) for name, (_, w) in N.SIDE_ROOMS.items()]
    ends = [("cx_" + name, w) for name, (_, w) in E.END_HALLS.items()]
    return {
        "start": pool([("cx_pavilion", 1)]), "concourse": pool([("cx_concourse", 1)]), "reactor": pool([("cx_reactor", 1)]),
        "spine": pool([("cx_spine", 5), ("cx_spine_collapsed", 2), ("cx_spine_flooded", 2)], pool_ref("plug7")),
        "junction": pool([("cx_junction", 1)], pool_ref("plug7")),
        "rooms": pool(side, pool_ref("plug5")), "ends": pool(ends, pool_ref("plug7")),
        "plug7": pool([("cx_plug7", 1)]), "plug5": pool([("cx_plug5", 1)]),
    }


BIOMES = {"replace": False, "values": ["#minecraft:is_forest", "#minecraft:is_taiga", "#minecraft:is_jungle", "#minecraft:is_savanna", "#minecraft:is_badlands",
                                         "minecraft:plains", "minecraft:sunflower_plains", "minecraft:desert", "minecraft:snowy_plains", "minecraft:meadow", "minecraft:swamp"]}


def spawn(pid, species, level, weight, bucket="common"):
    return {"id": "ascensionlib-laboratory-complex-" + pid, "pokemon": species, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket,
            "level": level, "weight": weight,
            "condition": {"structures": [CX], "canSeeSky": False, "maxSkyLight": 10}}


def json_files():
    files = {
        "worldgen/structure/laboratory_complex.json": {
            "type": "minecraft:jigsaw", "biomes": "#" + NS + ":has_structure/laboratory_complex", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging", "spawn_overrides": {},
            "terrain_adaptation": "none", "start_pool": pool_ref("start"), "size": 14, "start_height": {"absolute": -SHAFT},
            "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 128, "use_expansion_hack": False},
        "worldgen/structure_set/laboratory_complex.json": {
            "structures": [{"structure": CX, "weight": 1}],
            "placement": {"type": "minecraft:random_spread", "spacing": 80, "separation": 30, "salt": 1561284407,
                          "exclusion_zone": {"other_set": NS + ":laboratory", "chunk_count": 10}}},
        "tags/worldgen/biome/has_structure/laboratory_complex.json": BIOMES,
        "spawn_pool_world/laboratory_complex.json": {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
            spawn("porygon", "porygon", "20-38", 500.0), spawn("porygon2", "porygon2", "36-46", 160.0, "uncommon"), spawn("magnemite", "magnemite", "20-35", 800.0),
            spawn("magneton", "magneton", "32-44", 300.0), spawn("voltorb", "voltorb", "20-35", 800.0), spawn("electrode", "electrode", "34-44", 220.0),
            spawn("klink", "klink", "20-35", 600.0), spawn("klang", "klang", "34-44", 220.0), spawn("ditto", "ditto", "20-40", 300.0),
            spawn("grimer", "grimer", "22-36", 500.0), spawn("muk", "muk", "36-46", 140.0, "uncommon"), spawn("koffing", "koffing", "22-36", 500.0),
            spawn("weezing", "weezing", "36-46", 140.0, "uncommon"), spawn("elekid", "elekid", "20-34", 260.0), spawn("bronzor", "bronzor", "22-36", 300.0),
            spawn("rotom", "rotom", "28-40", 40.0, "rare"), spawn("beldum", "beldum", "20-34", 60.0, "rare")]},
    }
    for name, body in pools().items():
        files["worldgen/template_pool/" + PACK + "/" + name + ".json"] = body
    return files


def main():
    pieces = all_pieces()
    for piece in pieces:
        if piece.name != "cx_pavilion":      # the pavilion stands on the surface and keeps the terrain round it; everything below must be sealed
            sx, sy, sz = piece.size
            holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
            assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
            loose = K.hovering(piece)
            assert not loose, f"{piece.name} has things hanging in the air: {loose[:5]}"
        write("structure/" + PACK + "/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    files = json_files()
    for path, data in files.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    from collections import Counter
    totals = Counter()
    for piece in pieces:
        for state, nbt in piece.cells.values():
            if nbt and "LootTable" in nbt: totals[nbt["LootTable"].value.rsplit("/", 1)[-1]] += 1
    print("wrote", len(pieces), "templates and", len(files), "json files;", sum(len(p.cells) for p in pieces), "cells; containers across ALL pieces:", dict(totals))


def peek_views():
    return {
        "concourse": (concourse, [(name, *view, "day") for name, view in HUB_VIEWS.items()]),
        "pavilion": (pavilion, [(name, *view, "day") for name, view in ENTRANCE_VIEWS.items()]),
        **{"wing_" + name: (build, [("in", *view, "day")]) for name, (build, *view) in WING_VIEWS.items()},
        "reactor": (reactor, [(name, *view, "day") for name, view in REACTOR_VIEWS.items()]),
    }


def room_views():
    out = {}
    for name, (build, _) in list(N.SIDE_ROOMS.items()) + list(E.END_HALLS.items()):
        w, h, d = (N.W, N.H, N.D) if name in N.SIDE_ROOMS else (E.W, E.H, E.D)
        out[name] = (build, [("over", (w // 2, h + 5, d - 2), (w // 2, 0, 5), 82, "day")])
    return out


def main_peek(argv):
    name = argv[0]
    out = argv[1] if len(argv) > 1 else "L:/claude-cobbleraids-work/tmp/lab_peek"
    views_all = dict(peek_views()); views_all.update(room_views())
    build, views = views_all[name]
    for f in K.peek(build(), out, name, views, cut_ceiling=True):
        print("wrote", f)


if __name__ == "__main__":
    if "--peek" in sys.argv:
        main_peek(sys.argv[sys.argv.index("--peek") + 1:])
    else:
        main()
