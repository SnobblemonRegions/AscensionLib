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
SHAFT = 24                                # the pavilion's shaft depth (floor of the pavilion is y=SHAFT)
UP, DOWN = NS + ":cx_top", NS + ":cx_down"
RAIL = "minecraft:iron_bars"


def pool_ref(name):
    return NS + ":" + PACK + "/" + name


# ================================================================ the concourse (the hub)
from laboratory_hub import concourse, VIEWS as HUB_VIEWS  # noqa: E402


# ================================================================ the pavilion (surface ruin + the shaft)
def pavilion():
    D = SHAFT
    p = Piece("cx_pavilion", 25, D + 24, 25, 1101)
    stoneish = lambda: p.pick("minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:cobblestone", "minecraft:mossy_cobblestone")
    # foundation: a podium under the whole footprint so a slope never leaves it hanging
    p.fill(0, D - 8, 0, 24, D - 1, 24, stoneish)
    # the shaft: 5x5 walls, 3x3 interior, a ladder up the north face, dead lamps between
    for y in range(0, D):
        for x in range(10, 15):
            for z in range(10, 15):
                inner = 11 <= x <= 13 and 11 <= z <= 13
                p.set(x, y, z, "minecraft:air" if inner else "minecraft:stone_bricks" if p.chance(0.85) else "minecraft:cracked_stone_bricks")
    for y in range(0, D + 2): p.set(12, y, 11, ladder("south"))
    for y in (3, 9, 15, 21): p.set(13, y, 12, bulb(0) if y in (3, 21) else bulb(1) if y == 9 else DEAD_LAMP)
    p.jigsaw(12, 0, 12, "down_south", NS + ":cx_shaft", pool_ref("concourse"), UP, joint="aligned")
    # the paved court
    for x in range(0, 25):
        for z in range(0, 25):
            p.set(x, D, z, p.pick("minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:cracked_stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:gravel"))
    for x in range(11, 14):
        for z in range(11, 14): p.set(x, D, z, "minecraft:air")
    p.set(12, D, 11, ladder("south")); p.set(12, D + 1, 11, ladder("south"))
    # a ruined wall round the court, tallest at the corners, with a gate in the south
    for i in range(25):
        for x, z in ((i, 0), (i, 24), (0, i), (24, i)):
            h = 1 + (2 if (x in (0, 24) and z in (0, 24)) else 0) + (1 if i % 6 == 0 else 0) + p.rng.randint(0, 2)
            if z == 24 and 10 <= x <= 14: continue
            for y in range(D + 1, D + 1 + h): p.set(x, y, z, stoneish())
    for x in (9, 15):                                  # gate pillars, one still carrying its lamp
        for y in range(D + 1, D + 7): p.set(x, y, 24, "minecraft:polished_deepslate")
    p.set(9, D + 7, 24, "minecraft:lantern[hanging=false,waterlogged=false]"); p.set(15, D + 6, 24, "minecraft:polished_deepslate_slab[type=top,waterlogged=false]")
    for x in range(10, 15):
        if p.chance(0.5): p.set(x, D + 4, 24, slab_state("polished_deepslate", "top"))
    sign(p, 9, D + 3, 23, "north", ["MERIDIAN", "RESONANCE INSTITUTE", "Deep Campus", "AUTHORISED ONLY"], wood="dark_oak")
    sign(p, 15, D + 3, 23, "north", ["CLOSED", "pending review", "-- The Board", ""], wood="dark_oak")
    # the shaft house: standing walls round the hatch, a collapsed roof, a railing, a dead console
    for i in range(7, 18):
        for x, z in ((i, 7), (i, 17), (7, i), (17, i)):
            if z == 17 and 11 <= x <= 13: continue
            h = p.rng.randint(2, 6)
            for y in range(D + 1, D + 1 + h): p.set(x, y, z, "minecraft:stone_bricks" if p.chance(0.8) else "minecraft:cracked_stone_bricks")
    for x in range(8, 17):
        for z in range(8, 17):
            if p.chance(0.4) and not (10 <= x <= 14 and 10 <= z <= 14): p.set(x, D + 6, z, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
    for i in range(10, 15):                            # a parapet on three sides of the hatch; the ladder leans on its solid middle block
        for x, z in ((i, 10), (10, i), (14, i)): p.set(x, D + 1, z, K.wall_block("stone_brick"))
    p.set(12, D + 1, 10, "minecraft:chiseled_stone_bricks"); p.set(10, D + 2, 14, lantern(False)); p.set(14, D + 2, 10, lantern(False))
    p.set(9, D + 1, 9, lectern("east"))
    # the guard booth (east of the gate) with a barrier arm
    for x in range(18, 22):
        for z in range(19, 23):
            for y in range(D + 1, D + 5):
                edge = x in (18, 21) or z in (19, 22)
                p.set(x, y, z, ("minecraft:white_concrete" if y != D + 3 else "minecraft:glass_pane") if edge else "minecraft:air")
    for x in range(18, 22):
        for z in range(19, 23): p.set(x, D + 5, z, "minecraft:gray_concrete")
    p.set(18, D + 1, 21, "minecraft:air"); p.set(18, D + 2, 21, "minecraft:air")
    p.set(20, D + 1, 20, lectern("west"))
    for x in range(15, 19): p.set(x, D + 2, 22, "minecraft:red_concrete" if x % 2 else "minecraft:white_concrete")
    # the antenna: a mast with a weathered dish
    for y in range(D + 1, D + 11): p.set(3, y, 3, "minecraft:polished_deepslate" if y < D + 3 else K.wall_block("polished_deepslate") if y % 4 else "minecraft:waxed_weathered_cut_copper")
    for dx in range(-2, 3):                            # the dish: a bowl whose rim stands half a block above its floor
        for dz in range(-2, 3):
            if abs(dx) + abs(dz) == 4: continue
            rim = max(abs(dx), abs(dz)) == 2
            p.set(3 + dx, D + 11, 3 + dz, "minecraft:waxed_oxidized_cut_copper" if not (dx or dz) else slab_state("waxed_oxidized_cut_copper", "top" if rim else "bottom"))
    for y in (D + 12, D + 13): p.set(3, y, 3, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    # solar panels in rows (some knocked askew), crates, a sign, moss and ferns taking over
    for row in range(2):
        for k in range(5):
            x, z = 5 + k * 3, 19 + row * 3
            if p.chance(0.3): continue
            p.set(x, D + 1, z, "minecraft:daylight_detector[inverted=false,power=0]" if row == 0 else "minecraft:daylight_detector[inverted=true,power=0]")
            p.set(x + 1, D + 1, z, "minecraft:daylight_detector[inverted=false,power=0]")
    for x, z in ((20, 5), (21, 5), (21, 6), (20, 6), (22, 5)):
        for y in range(D + 1, D + 1 + p.rng.randint(1, 2)): p.set(x, y, z, "minecraft:stripped_spruce_wood[axis=y]")
    for _ in range(40):
        x, z = p.rng.randint(1, 23), p.rng.randint(1, 23)
        if p.cells.get((x, D + 1, z), ("minecraft:air",))[0] == "minecraft:air" and p.cells[(x, D, z)][0] != "minecraft:air":
            p.set(x, D + 1, z, p.pick("minecraft:moss_carpet", "minecraft:fern", "minecraft:short_grass", "minecraft:dead_bush", "minecraft:moss_carpet"))
    for _ in range(14):
        x, z = p.rng.choice((0, 24)), p.rng.randint(1, 23)
        for y in range(D + 2, D + 5):
            if p.cells.get((x, y, z), ("",))[0].endswith("bricks") and p.chance(0.6): p.set(x, y, z, "minecraft:mossy_stone_bricks")
    for x in range(25):                                # the court is open to the sky: a tree that grew here would lose its trunk to the floor and hang in the air
        for z in range(25):
            for y in range(D + 1, D + 24):
                if (x, y, z) not in p.cells: p.set(x, y, z, "minecraft:air")
    return p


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
import laboratory_rooms as N  # noqa: E402  (the side rooms)


def all_pieces():
    pieces = [pavilion(), concourse(), reactor(), spine("cx_spine", 1201, "clean"), spine("cx_spine_collapsed", 1202, "collapsed"),
              spine("cx_spine_flooded", 1203, "flooded"), junction(), plug("cx_plug7", 3, 5, 1501), plug("cx_plug5", 2, 4, 1502)]
    pieces += [build() for build, _ in N.SIDE_ROOMS.values()]
    pieces += [build() for build, _ in E.END_HALLS.values()]
    return pieces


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
                          "exclusion_zone": {"other_set": NS + ":laboratory", "chunk_count": 8}}},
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
        "pavilion": (pavilion, [("out", (-14, SHAFT + 18, -10), (12, SHAFT + 2, 12), 62, "day"), ("court", (12, SHAFT + 3, 3), (12, SHAFT + 2, 20), 70, "day")]),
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
