"""The Lost Ark (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/lost_ark.py
An airship under a torn Poke Ball balloon, chained to its island. Bow at low x, stern at high x; the camp and the boarding stairs are on the side of low z.
[--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pool, skirt, structure, tables, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "lost_ark"
SX, SY, SZ = 128, 100, 112
LAND = 24                                                              # the island's top: where the End's own ground should be
CX, CZ = 64, 56                                                        # the middle of the ship
HOLD, DECK, FORE, AFT = 35, 43, 45, 46                                 # floors: the hold, the main deck, the bow cabin, the wheelhouse
STRONG = 36                                                            # the strongroom's floor
BALLOON = (62, 77, CZ)
START = (18, LAND + 1, CZ)

PLANKS = ["dark_oak_planks", "spruce_planks", "dark_oak_planks", "stripped_dark_oak_log[axis=x]"]
FLOORS = ["spruce_planks", "oak_planks", "spruce_planks"]
CU = ["waxed_oxidized_cut_copper", "waxed_weathered_cut_copper", "waxed_oxidized_cut_copper", "waxed_exposed_cut_copper"]
EB = ["end_stone_bricks", "end_stone_bricks", "end_stone", "end_stone_bricks"]
IRON = ["smooth_basalt", "deepslate_tiles"]
GLOW = "ochre_froglight[axis=y]"
LANTERN = "lantern[hanging=false,waterlogged=false]"
HUNG = "lantern[hanging=true,waterlogged=false]"
CARGO = {"fruit": "melon", "fossils": "bone_block[axis=y]", "copper": "waxed_copper_block", "honey": "honeycomb_block"}
# The twelve crates as they stand, from the bow: first the row at low z, then the other. LostArk.Crate in the mod has the same names.
ROWS = {-1: ("red_copper", "yellow_fruit", "blue_honey", "red_fossils", "blue_fruit", "yellow_copper"),
        1: ("yellow_honey", "blue_fossils", "red_fruit", "blue_copper", "yellow_fossils", "red_honey")}
at = None


def stairs(wood, facing):
    return f"{wood}_stairs[facing={facing},half=bottom,shape=straight,waterlogged=false]"


def chest(facing):
    return f"chest[facing={facing},type=single,waterlogged=false]"


def deck_at(x):
    """The deck's height over each x: it rises towards both ends, and the cabins stand on level floors."""
    if x <= 41:
        return FORE
    if x >= 81:
        return min(AFT, DECK + x - 80)
    return DECK + int(round(5 * abs((x - CX) / 44) ** 2.4))


def island(v):
    v.island((CX, LAND, CZ), 58, 52, 16, ["end_stone"], None, 2, 0.25)
    skirt(v, LAND)


def paths(v):
    """A lit path round the whole island, so every way up leads to the camp."""
    spot = lambda deg, a, b: (int(round(CX + a * np.cos(np.radians(deg)))), int(round(CZ + b * np.sin(np.radians(deg)))))
    m = np.zeros((SX, SZ), bool)
    for deg in np.arange(0, 360, 0.5):
        x, z = spot(deg, 46, 42)
        m[x - 1:x + 2, z - 1:z + 2] = True
    m = m[:, None, :]
    v.put(m & (v.Y > LAND) & (v.Y <= LAND + 4), "air")
    v.paint(m & (v.Y <= LAND) & (v.Y >= LAND - 2), EB, 4, 0.4, 70)
    for deg in range(9, 360, 18):
        x, z = spot(deg, 49, 45)
        v.paint(v.box(x, LAND - 3, z, x, LAND, z), EB, 3, 0.4, 71)
        v.put(v.box(x, LAND + 1, z, x, LAND + 4, z), "air")
        v.put(v.box(x, LAND + 1, z, x, LAND + 2, z), "end_stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
        v.one(x, LAND + 3, z, LANTERN)


def ship(v):
    t = (v.X - CX) / 44.0
    half = 12.0 * np.clip(1 - np.abs(t) ** 3.2, 0, 1) ** 0.5
    top = np.array([deck_at(x) for x in range(SX)], np.float32)[:, None, None]
    keel = 30 + 9 * np.abs(t) ** 3
    k = np.clip((top - v.Y) / np.maximum(top - keel, 1), 0, 1)
    wid = half * np.clip(1 - k ** 3.2, 0, 1) ** 0.5
    across = abs(v.Z - CZ)
    hull = (np.abs(t) < 1) & (v.Y <= top) & (v.Y >= keel) & (across <= wid)
    near = v.grow((np.abs(t) < 1) & (v.Y >= LAND + 1) & (v.Y <= top + 6) & (across <= half), 3)
    v.put(near & (v.Y > LAND) & ~hull, "air")                          # she floats free, however the land lies
    v.paint(hull, PLANKS, 6, 0.4, 1)
    room = (v.X >= 31) & (v.X <= 98) & (v.Y > HOLD) & (v.Y < top) & (across <= wid - 1.6)
    v.put(room, "air")
    v.paint(hull & (v.Y == HOLD) & (across <= wid - 0.9) & (v.X > 30) & (v.X < 99), FLOORS, 4, 0.5, 2)
    v.paint(hull & (v.Y == top) & (across <= half - 1), FLOORS, 4, 0.5, 2)
    outside = v.grow(hull) & ~hull & ~room & (v.Y < top)
    ribs = outside & (v.X % 8 < 1.5) & (across > 1)
    v.paint(ribs, CU, 4, 0.5, 3)
    v.paint(outside & (across <= 1) & (v.Y < top - 2), CU, 4, 0.5, 4)
    v.paint(hull & (v.Y == top - 1) & (across > wid - 1.2), CU, 5, 0.5, 4)            # a copper line under the rail
    port = v.skin(hull) & ~room & (abs(v.Y - 39) < 1.2) & ((v.X + 3) % 8 < 2.2) & (np.abs(t) < 0.8) & (across > 3)
    v.put(port, "yellow_stained_glass")
    plan = (np.abs(t) < 0.97)[:, 0, :] & (across <= half)[:, 0, :]
    core = plan.copy()
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            core &= np.roll(np.roll(plan, dx, 0), dz, 1)
    v.put((plan & ~core)[:, None, :] & (v.Y == top + 1), "dark_oak_fence")
    # the hole in her flank, and the boards that are left of it
    hole = v.ell((77, 38.5, CZ - 12), (6.5, 4.2, 6)) & ((v.noise(3, 6) > 0.25) | (abs(v.X - 77) <= 2)) & (v.Y > HOLD)
    v.put(hole & (hull | outside), "air")
    # propellers, rudder, bowsprit
    v.paint(v.tube([(22, 47, CZ), (6, 53, CZ)], [1.6, 0.6]), ["stripped_dark_oak_log[axis=x]"], 3, 0, 8)
    for s in (-1, 1):
        px, py, pz = 102, 39, CZ + s * 14
        v.paint(v.tube([(94, 40, CZ + s * 7), (px, py, pz)], 1.2) & ~room, CU, 3, 0.4, 9)
        v.paint(v.tube([(px - 4, py, pz), (px + 2, py, pz)], 2.0), ["polished_deepslate", "deepslate_tiles"], 3, 0.4, 10)
        v.paint(v.torus((px + 3, py, pz), 8, 0.9, (1, 0, 0)), CU, 3, 0.5, 11)
        for a in (20, 110, 200, 290):
            if s > 0 and a == 110:                                     # a lost blade
                continue
            y1, z1 = py + 7.4 * np.sin(np.radians(a)), pz + 7.4 * np.cos(np.radians(a))
            v.paint(v.tube([(px + 3, py, pz), (px + 3, y1, z1)], [1.0, 1.5]), ["stripped_spruce_log[axis=y]", "spruce_planks"], 3, 0.4, 12)
    v.paint(v.box(107, 37, CZ - 0.5, 117, 53, CZ + 0.5) & (v.X - 106 <= (v.Y - 34) * 0.6), ["red_wool", "red_concrete"], 4, 0.5, 13)
    return room


def balloon(v):
    c, er = np.array(BALLOON, float), (54.0, 18.0, 18.0)
    e = np.sqrt(((v.X - c[0]) / er[0]) ** 2 + ((v.Y - c[1]) / er[1]) ** 2 + ((v.Z - c[2]) / er[2]) ** 2)
    shell = (e <= 1) & (e >= 0.915)
    ang = np.degrees(np.arctan2(v.Y - c[1], v.Z - c[2])) % 360
    frame = (e <= 0.99) & (e >= 0.89) & ((v.X % 11 < 1.2) | (ang % 30 < 3.0))
    tear = (v.ell((88, 83, CZ - 16), (15, 11, 13)) | v.ell((30, 71, CZ - 14), (8, 6, 8)) | v.ell((66, 93, CZ + 6), (9, 6, 8))) & (v.noise(4, 12) > 0.16)
    v.paint(shell & (v.Y > c[1]), ["red_wool", "red_wool", "red_concrete", "red_terracotta"], 6, 0.4, 14)
    v.paint(shell & (v.Y <= c[1]), ["white_wool", "white_wool", "white_concrete", "white_terracotta"], 6, 0.4, 15)
    v.put(shell & (abs(v.Y - c[1]) <= 1.6), "black_wool")
    disc = np.hypot(v.X - c[0], v.Y - c[1])
    for r, block in ((9, "black_wool"), (6.4, "white_wool"), (4, "pearlescent_froglight[axis=y]")):
        v.put(shell & (disc <= r), block)
    v.a[tear & shell] = -1
    v.paint(frame & tear, CU, 4, 0.5, 16)
    v.hang(shell & tear & v.solid(), 0.2, "red_wool", 1, 4, 5)
    for x in range(28, 100, 9):                                        # the rigging
        for s in (-1, 1):
            ty = c[1] - 18 * np.sqrt(max(0, 1 - ((x - 62) / 54) ** 2 - 0.25))
            hw = np.floor(12.0 * (1 - abs((x - CX) / 44) ** 3.2) ** 0.5)
            by = deck_at(x) + 2
            for f in np.linspace(0, 1, 60):
                p = (x, by + (ty - by) * f, CZ + s * hw + s * (9 - hw) * f)
                if v.get(*np.round(p)) in (None, "air"):
                    v.one(*p, "chain[axis=y,waterlogged=false]")


def cabin(v, x0, x1, floor, h, half, door):
    """A cabin on deck: glass all round, a copper roof, a door on the side towards the middle of the ship."""
    box = v.box(x0, floor + 1, CZ - half, x1, floor + h, CZ + half)
    v.paint(box, ["spruce_planks", "dark_oak_planks"], 4, 0.4, 6)
    v.paint(v.box(x0, floor, CZ - half, x1, floor, CZ + half), FLOORS, 3, 0.5, 6)
    v.put(v.box(x0 + 1, floor + 1, CZ - half + 1, x1 - 1, floor + h - 1, CZ + half - 1), "air")
    wall = box & ~v.box(x0 + 1, 0, CZ - half + 1, x1 - 1, SY, CZ + half - 1) & (v.Y >= floor + 3) & (v.Y <= floor + h - 2)
    v.put(wall & ((v.X + v.Z) % 4 != 0), "light_blue_stained_glass")
    v.put(v.box(x0, floor + 1, CZ - half, x0, floor + h, CZ - half) | v.box(x1, floor + 1, CZ - half, x1, floor + h, CZ - half)
          | v.box(x0, floor + 1, CZ + half, x0, floor + h, CZ + half) | v.box(x1, floor + 1, CZ + half, x1, floor + h, CZ + half), "dark_oak_log[axis=y]")
    v.paint(v.box(x0 - 1, floor + h + 1, CZ - half - 1, x1 + 1, floor + h + 1, CZ + half + 1) | v.box(x0 + 1, floor + h + 2, CZ - half + 1, x1 - 1, floor + h + 2, CZ + half - 1), CU, 4, 0.5, 7)
    v.put(v.box(door, floor + 1, CZ - 1, door, floor + 3, CZ + 1), "air")


def flag(v, x, y, z):
    """The pirates' colours: a Poke Ball with crossed-out eyes."""
    v.put(v.box(x, DECK + 3, z, x, y + 5, z), "dark_oak_fence")
    art = ["#########", "###www###", "##wwwww##", "##w#w#w##", "##wwwww##", "###w#w###", "#########"]
    for i, row in enumerate(art):
        for j, c in enumerate(row):
            v.one(x + 1 + j, y + 5 - i, z, "white_wool" if c == "w" else "black_wool")


def crate(v, name, x, side):
    """One of the twelve: a console with its name on it, the cargo behind it, and a cloth over the lot (ArkVenue.uncover in the mod takes it off). side: -1 or 1, the wall it stands at."""
    cloth, cargo = name.split("_")
    stuff, wool = CARGO[cargo], cloth + "_wool"
    f, z = HOLD + 1, lambda d: CZ + side * d
    for d in (7, 8):
        for dx in (-1, 0, 1):
            v.one(x + dx, f, z(d), "spruce_planks" if dx or d == 8 else stuff)
            v.one(x + dx, f + 1, z(d), wool if dx else stuff)
            v.one(x + dx, f + 2, z(d), wool)
    v.one(x, f + 3, z(8), stuff)
    at.console(x, f, z(6), "crate_" + name, "south" if side < 0 else "north", [cloth.upper() + " CLOTH", cargo.capitalize(), "", "Right-click"])


def inside(v):
    f = HOLD + 1
    # ---- walls below: the crew's cabin at the bow, the strongroom at the stern
    room = (v.a == v.b("air")) & (v.Y > HOLD) & (v.Y < 47)
    for x, stuff in ((42, ["spruce_planks", "dark_oak_planks"]), (85, ["polished_deepslate", "deepslate_tiles"])):
        v.paint(room & (v.X == x) & (abs(v.Z - CZ) < 12) & (v.Y < deck_at(x)), stuff, 3, 0.4, 20)
    v.put(v.box(42, f, CZ - 1, 42, f + 2, CZ + 1), "air")
    v.paint(room & (v.Y == STRONG) & (v.X > 85), ["polished_deepslate", "deepslate_tiles"], 3, 0.4, 21)
    # ---- the hold: twelve crates, and the stairs up through the hatch
    for side, names in ROWS.items():
        for i, name in enumerate(names):
            crate(v, name, 46 + 4 * i, side)
    v.put(v.box(54, DECK, CZ - 1, 61, DECK, CZ + 1), "air")
    for i in range(DECK - HOLD):
        x, y = 54 + i, f + i
        v.paint(v.box(x, f, CZ - 1, x, y - 1, CZ + 1), ["dark_oak_planks"], 3, 0, 22)
        v.put(v.box(x, y, CZ - 1, x, y, CZ + 1), stairs("dark_oak", "east"))
    v.put((v.box(53, DECK + 1, CZ - 2, 61, DECK + 1, CZ + 2)) & ~v.box(54, 0, CZ - 1, 61, SY, CZ + 1), "dark_oak_fence")
    for x in (45, 51, 65, 71, 77, 82):
        for s in (-3, 3):
            v.one(x, DECK - 1, CZ + s, "chain[axis=y,waterlogged=false]")
            v.one(x, DECK - 2, CZ + s, HUNG)
    # what is left of the cargo by the hole
    for x, y, z in ((82, f, 49), (83, f, 49), (83, f + 1, 49), (83, f, 64), (82, f, 64), (71, f, 64), (72, f, 65), (83, f, 56), (72, f, CZ + 3), (72, f, CZ + 2)):
        v.one(x, y, z, "barrel[facing=up,open=false]" if (x + z) % 2 else "spruce_planks")
    # ---- the crew's cabin: hammocks, a table, and a hatch in the corner
    for z in (CZ - 5, CZ + 5):
        for x in (34, 35, 36):
            v.one(x, f + 1, z, "white_wool" if x == 34 else "light_gray_wool")
        for x in (33, 37):
            v.put(v.box(x, f, z, x, f + 2, z), "dark_oak_fence")
    v.one(39, f, CZ - 6, "barrel[facing=up,open=false]")
    v.one(35, FORE - 1, CZ, "chain[axis=y,waterlogged=false]")
    v.one(35, FORE - 2, CZ, HUNG)
    at.console(33, f, CZ, "log_2", "east", ["CAPTAIN'S LOG", "Page 2", "", "Right-click"])
    # ---- the bilge, under that hatch
    v.put(v.box(40, 33, CZ - 2, 63, 34, CZ + 2), "air")
    v.paint(v.box(39, 32, CZ - 2, 64, 32, CZ + 2), ["dark_oak_planks", "mossy_cobblestone", "spruce_planks"], 3, 0.5, 23)
    v.put(v.box(41, 33, CZ + 2, 41, 34, CZ + 2), "ladder[facing=north,waterlogged=false]")
    v.paint(v.box(40, 33, CZ + 3, 42, 34, CZ + 3), ["dark_oak_planks"], 3, 0, 23)
    v.one(41, HOLD, CZ + 2, "spruce_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]")
    for x in (46, 53, 60):
        v.one(x, 32, CZ - 1, GLOW)
    for x, z in ((44, CZ - 2), (49, CZ + 2), (50, CZ + 2), (56, CZ - 2), (61, CZ + 2)):
        v.one(x, 33, z, "barrel[facing=up,open=false]")
    at.thing(62, 33, CZ, "secret_bilge", chest("west"))
    # ---- the strongroom under the wheelhouse, and the stairs down to it
    s0, z0, z1 = 88, CZ + 3, CZ + 4                                    # the lowest step, and the stairs' width
    for i in range(AFT - STRONG):
        x, y = s0 + i, STRONG + 1 + i
        v.put(v.box(x, y, z0, x, AFT + 3, z1), "air")
        v.paint(v.box(x, STRONG, z0, x, y - 1, z1), ["polished_deepslate", "deepslate_tiles"], 3, 0.4, 24)
        if y <= AFT:
            v.put(v.box(x, y, z0, x, y, z1), stairs("polished_deepslate", "east"))
    for x in (89, 93):
        v.one(x, STRONG + 5, CZ, "sea_lantern")
    at.thing(96, STRONG + 1, CZ - 1, "vault", chest("west"))
    for z in (CZ - 3, CZ + 1):
        v.one(96, STRONG + 1, z, "gold_block")
        v.one(96, STRONG + 2, z, LANTERN)
    v.put(v.box(90, STRONG, CZ - 1, 95, STRONG, CZ - 1), "red_wool")
    for x, y, z, b in ((92, 1, CZ - 4, "gold_block"), (91, 1, CZ - 4, "raw_gold_block"), (92, 2, CZ - 4, "raw_gold_block"), (88, 1, CZ - 4, "barrel[facing=up,open=false]"), (94, 1, CZ - 4, "emerald_block")):
        v.one(x, STRONG + y, z, b)
    at.sign(94, STRONG + 1, CZ + 1, ["VAULT", "For the crew", "of the Ark"], 4)


def topside(v):
    d = DECK + 1
    # ---- the two cabins
    cabin(v, 31, 40, FORE, 6, 5, 40)
    cabin(v, 84, 99, AFT, 8, 6, 84)
    v.put(v.box(41, FORE, CZ - 1, 41, FORE, CZ + 1), stairs("dark_oak", "west"))
    v.put(v.box(40, FORE + 1, CZ - 1, 41, FORE + 3, CZ + 1), "air")
    for x in (81, 82, 83):                                             # up to the wheelhouse
        m = (v.X == x) & (v.Y == deck_at(x)) & v.solid() & (abs(v.Z - CZ) < 11)
        v.put(m, stairs("dark_oak", "east"))
    # the bow cabin: charts and the third page
    v.one(35, FORE + 6 - 1, CZ, HUNG)
    at.console(33, FORE + 1, CZ, "log_3", "east", ["CAPTAIN'S LOG", "Page 3", "", "Right-click"])
    for z in (CZ - 4, CZ + 4):
        v.put(v.box(34, FORE + 1, z, 36, FORE + 2, z), "bookshelf")
        v.one(37, FORE + 1, z, "cartography_table")
    # the wheelhouse: the wheel at the stern window
    w = AFT + 1
    v.put(v.box(97, w, CZ, 97, w + 1, CZ), "dark_oak_log[axis=y]")
    for y in range(-2, 3):                                             # five by five: a rim, four spokes, and handles where they meet it
        for z in range(-2, 3):
            if abs(y) + abs(z) < 4 and (max(abs(y), abs(z)) == 2 or not y or not z):
                v.one(97, w + 3 + y, CZ + z, "gold_block" if not y and not z else "stripped_spruce_log[axis=x]" if y and z else "stripped_birch_log[axis=x]")
    for x, z in ((88, CZ - 4), (94, CZ - 4), (88, CZ + 1)):
        v.one(x, w + 6, z, "sea_lantern")
    v.put(v.box(86, w, CZ - 5, 89, w, CZ - 5), "bookshelf")
    v.put(v.box(91, w, CZ - 5, 92, w + 1, CZ - 5), "barrel[facing=south,open=false]")
    v.put(v.box(85, AFT, CZ - 1, 94, AFT, CZ + 1), "red_wool")
    s0 = 88                                                            # the rail round the stairs down; they are entered from the stern side
    v.a[v.box(s0, AFT, CZ + 3, s0 + 9, AFT + 3, CZ + 4) & (v.a == v.b("dark_oak_fence"))] = v.b("air")
    v.put(v.box(s0 - 1, w, CZ + 2, s0 + 8, w, CZ + 2) | v.box(s0 - 1, w, CZ + 2, s0 - 1, w, CZ + 5), "dark_oak_fence")
    at.sign(96, w, CZ + 2, ["STRONGROOM", "Down the stairs"], 4)
    # ---- the deck: lamps, cargo, a Poke Ball in the boards
    for z in (CZ - 3, CZ + 3):                                         # with cargo either side the boatswain faces the hatch: trainers look along the longest clear line
        v.one(65, d, z, "barrel[facing=up,open=false]")
        v.one(65, d + 1, z, "spruce_planks")
    v.pokeball_disc(75, CZ, 3.6, DECK, ["red_concrete"], ["white_concrete"], ["black_concrete"], ["pearlescent_froglight[axis=y]"])
    for x in (46, 56, 68, 78):
        for s in (-1, 1):
            z = CZ + s * 10
            y = deck_at(x) + 1
            v.put(v.box(x, y, z, x, y + 2, z), "dark_oak_fence")
            v.one(x, y + 3, z, LANTERN)
    r = np.random.default_rng(4)
    for x in (48, 49, 50, 58, 59, 65, 72, 73, 74, 80):
        for s in (-1, 1):
            if r.random() < 0.75:
                y = deck_at(x) + 1
                v.one(x, y, CZ + s * 9, ["barrel[facing=up,open=false]", "spruce_planks", "barrel[facing=east,open=false]"][r.integers(3)])
                if r.random() < 0.4:
                    v.one(x, y + 1, CZ + s * 9, "barrel[facing=up,open=false]")
    flag(v, 104, 56, CZ)
    # ---- the mast, and the way up it into the balloon
    v.put(v.box(68, DECK, CZ, 68, 66, CZ), "stripped_spruce_log[axis=y]")
    v.put(v.box(69, d, CZ, 69, 66, CZ), "air")
    v.paint(v.box(70, 62, CZ - 1, 87, 62, CZ + 1), CU, 3, 0.4, 25)
    v.put(v.box(69, 63, CZ - 1, 87, 66, CZ + 1), "air")
    v.put(v.box(69, d, CZ, 69, 63, CZ), "ladder[facing=east,waterlogged=false]")
    v.put(v.box(68, 63, CZ, 68, 66, CZ), "stripped_spruce_log[axis=y]")
    for x in (72, 79, 86):
        v.one(x, 62, CZ, GLOW)
    at.thing(87, 63, CZ, "secret_balloon", chest("west"))


def ashore(v):
    g = LAND + 1
    # ---- the boarding stairs, from the camp to the hole
    v.put(v.box(74, g, 27, 80, 43, 44), "air")
    for i in range(HOLD - LAND):
        z, y = 31 + i, g + i
        v.paint(v.box(75, y - 1, z, 79, y - 1, z), FLOORS, 3, 0.4, 30)
        v.put(v.box(75, y, z, 79, y, z), stairs("spruce", "south"))
        if i % 4 == 3:
            for x in (75, 79):
                v.put(v.box(x, LAND + 1, z, x, y - 2, z), "dark_oak_log[axis=y]")
    v.paint(v.box(75, HOLD, 42, 79, HOLD, 50), FLOORS, 3, 0.4, 30)
    v.put(v.box(75, HOLD + 1, 42, 79, HOLD + 3, 50), "air")
    for z in (31, 36, 41):
        for x in (74, 80):
            y = max(g, z - 31 + g)
            v.put(v.box(x, LAND + 1, z, x, y + 1, z), "dark_oak_fence")
            v.one(x, y + 2, z, LANTERN)
    # ---- the camp
    v.put(v.box(54, g, 13, 88, g + 8, 30), "air")
    v.put(v.box(54, LAND - 1, 13, 88, LAND, 30) & (v.a < 0), "end_stone")
    v.paint(v.box(60, LAND, 16, 81, LAND, 30) & (v.noise(3, 31) > 0.3), EB, 3, 0.4, 32)
    for x0, z0 in ((55, 18), (82, 18)):
        for i in range(4):
            v.put(v.box(x0, g + i, z0 + i, x0 + 6, g + i, z0 + i) | v.box(x0, g + i, z0 + 7 - i, x0 + 6, g + i, z0 + 7 - i), "white_wool" if i < 2 else "red_wool")
        v.paint(v.box(x0, LAND, z0, x0 + 6, LAND, z0 + 7), ["spruce_planks", "end_stone"], 3, 0.6, 17)
        v.one(x0 + 3, g + 2, z0 + 3, HUNG)
    v.one(69, g, 21, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    for x, z in ((66, 21), (72, 21), (69, 24)):
        v.one(x, g, z, "stripped_dark_oak_log[axis=x]")
    at.console(65, g, 27, "folk_mate", "north", ["MARIN", "First mate", "", "Right-click"])
    at.trainer(63, g, 26, 6)
    at.console(71, g, 27, "log_1", "north", ["CAPTAIN'S LOG", "Page 1", "", "Right-click"])
    for x, z, facing in ((66, 17, "north"), (21, CZ, "west"), (107, CZ, "east"), (CX, 95, "south")):
        at.console(x, g, z, "briefing", facing, ["THE LOST ARK", "Notice board", "", "Right-click"])
    # ---- the chains: links as big as a player, from her ribs to two rocks
    for a, b, rock in (((34, 27, 77), (38, 36, 68), (33, LAND + 2, 79)), ((95, 27, 36), (94, 37, 44), (95, LAND + 2, 34))):
        m = v.ell(rock, (6.5, 5.5, 6.5)) & (v.Y > LAND - 6)
        v.paint(m, ["smooth_basalt", "deepslate", "tuff", "deepslate"], 4, 0.5, 33)
        v.links(a, b, IRON, 2.0, 0.8, 3.4)
    # the hidden chest in the bow's rock: the way in is on the side away from everything
    v.put(v.box(31, g, 78, 35, g + 2, 81), "air")
    v.put(v.box(32, g, 81, 33, g + 1, 87), "air")
    v.paint(v.box(31, LAND, 78, 35, LAND, 87), ["deepslate", "tuff"], 3, 0.5, 33)
    v.one(35, LAND, 79, GLOW)
    at.thing(35, g, 80, "secret_mooring", chest("west"))


def people_and_chests(v):
    g, f = LAND + 1, HOLD + 1
    for (x, y, z), level in (((81, g, 28), 1), ((77, f, CZ + 3), 4), ((69, f, CZ - 3), 1), ((49, f, CZ - 3), 5), ((38, f, CZ + 3), 1),
                             ((50, deck_at(50) + 1, CZ - 4), 5), ((78, DECK + 1, CZ + 6), 1), ((65, DECK + 1, CZ), 2), ((94, AFT + 1, CZ - 1), 3)):
        at.trainer(x, y, z, level)
    for x, y, z in ((85, g, 21), (70, f, CZ - 7), (37, f, CZ - 6), (48, deck_at(48) + 1, CZ + 5), (90, AFT + 1, CZ - 5)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")


def build():
    global at
    v = Vox(SX, SY, SZ, 22)
    at = Place(NAME, v, "dark_oak", "white", GLOW)
    island(v)
    paths(v)
    room = ship(v)
    balloon(v)
    topside(v)
    inside(v)
    ashore(v)
    people_and_chests(v)
    poking = room & np.isin(v.a, [v.b(b) for b in IRON]) & (v.X < 85)
    assert not poking.any(), "a chain comes through the wall"
    v.connect("dark_oak_fence")
    return v


OPEN = ("air", "light", "dark_oak_sign")
CLIMB = ("ladder", "spruce_trapdoor")                                  # whoever climbs opens the hatch too


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:end_highlands"], -LAND, project_start_to_heightmap="WORLD_SURFACE_WG")
    path = RES / "worldgen/structure_set/end_expeditions.json"         # the set every End expedition shares (hollow_moon.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/ark_grunt.json", npc(["Pirate Gull", "Pirate Rigg", "Pirate Maren", "Pirate Squall", "Pirate Teak"], 3, pool(2, 3, [
        ("pelipper", 10), ("krabby", 8), ("kingler", 6), ("carvanha", 8), ("floatzel", 8), ("persian", 6), ("cramorant", 5)])))
    for who, name, team in (("brine", "Boatswain Brine", (("sharpedo", 8), ("tentacruel", 8), ("barraskewda", 8), ("poliwrath", 6), ("toxapex", 4))),
                            ("flint", "Gunner Flint", (("electrode", 8), ("octillery", 8), ("clawitzer", 8), ("magcargo", 6), ("torkoal", 6)))):
        write_json(RES / f"npcs/ark_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/ark_head.json", npc(["Captain Sable"], 5, {"type": "simple", "pokemon": [
        "honchkrow level=60", "gyarados level=60", "drifblim level=58", "krookodile level=58", "blastoise level=60", "dhelmise level=62"]}))
    folk = npc(["First Mate"], 1, {"type": "simple", "pokemon": ["wingull level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/ark_folk.json", folk)
    # what the wind brings to the ship
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("drifloon", "common", "10-27", 900.0), ("wingull", "common", "10-25", 700.0), ("swablu", "common", "12-30", 700.0),
                                            ("emolga", "uncommon", "18-35", 300.0), ("drifblim", "uncommon", "28-40", 200.0), ("altaria", "rare", "35-42", 40.0))]})


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "dark_oak_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    seen, lost = walk(v, START, at.used, OPEN, CLIMB, sky=LAND - 8)
    edge = {int(np.degrees(np.arctan2(z - CZ, x - CX)) // 10) % 36 for x, y, z in seen if y <= LAND - 3 and ((x - CX) / 58) ** 2 + ((z - CZ) / 52) ** 2 > 0.6}
    print("ways up from lower ground, of 36 directions:", len(edge))
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
