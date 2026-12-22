"""The Guarded Security Lab: the Meridian Security Annex (ascensionlib:laboratory_guarded).

Meridian's security contractors never left. They still hold the Annex's gatehouse, atrium, barracks, armory and command centre, and they still guard
the vault. Trainers stand at posts and walk short patrols; one who sees a player shouts and challenges them (the mod's Garrison, docs/LABORATORY-DESIGN.md).
The Head of Security holds the command centre; beating them (once per player) opens that lab's vault.

  gatehouse (surface yard, intact, lit) -> shaft with a ladder -> ATRIUM (checkpoint, a service core with the ladder)
      west -> BARRACKS            east -> ARMORY            south -> COMMAND CENTRE (the Head) -> VAULT

Trainer markers are minecraft:light blocks (a survival player cannot hold one): level 1 a guard's post, 2 a lieutenant's, 3 the head's, 4 a lieutenant's
patrol, 5 a guard's patrol. The mod swaps each for air and a Cobblemon NPC when the chunk loads. Containers carry the same loot-table markers as the other
laboratories, plus ascensionlib:laboratory/vault for the three vault lockers.

Pure Python, deterministic. Run: python -I tools/laboratory_guarded.py [--peek <piece> [<out dir>]]
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)
from lab_kit import *  # noqa: E402,F401,F403
import lab_kit as K  # noqa: E402
import laboratory_complex as C  # noqa: E402  (the blast-door plugs and the biome list)
import laboratory_complex_rooms as R  # noqa: E402  (shell(), bunk(), locker_row())

GD = NS + ":laboratory_guarded"            # the structure's name: never rename (it is written into generated chunks)
PACK = "laboratory_guarded"
D = 12                                      # the gatehouse's shaft depth (the yard is the layer y = D)
TOP, SHAFTNAME = NS + ":gd_top", NS + ":gd_shaft"
LIGHT = "minecraft:light[level={},waterlogged=false]"


def pool_ref(name):
    return NS + ":" + PACK + "/" + name


def marker(p, x, z, level, y=1):
    """A trainer's marker (a light block, swapped for a Cobblemon NPC when the chunk loads). Needs two cells of air over it."""
    p.set(x, y, z, LIGHT.format(level))
    p.set(x, y + 1, z, "minecraft:air")
    p.set(x, y + 2, z, "minecraft:air")


def lit(p, y, spots):
    """Working lights: the security contractors keep their lamps on (few are dead)."""
    bulbs(p, y, spots, dead=0.05)


def core_ring(p, cx, cz, y0, y1, door_y=None, ladder_face="south"):
    """A 5 x 5 service core centred on (cx, cz): dark walls with copper bands, a 3 x 3 interior with a ladder up its north row."""
    for y in range(y0, y1 + 1):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                edge = abs(dx) == 2 or abs(dz) == 2
                if edge:
                    band = (y - y0) % 4 == 3
                    p.set(cx + dx, y, cz + dz, "minecraft:waxed_weathered_copper" if band else "minecraft:polished_blackstone_bricks")
                else:
                    p.set(cx + dx, y, cz + dz, "minecraft:air")
        p.set(cx, y, cz - 1, ladder(ladder_face))


# ================================================================ the gatehouse (surface)
def gatehouse():
    W = 33
    p = Piece("gd_gate", W, D + 16, W, 3101)
    c = W // 2
    paving = lambda: p.pick("minecraft:polished_andesite", "minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:gray_concrete", "minecraft:cracked_stone_bricks")
    p.fill(0, D - 7, 0, W - 1, D - 1, W - 1, "minecraft:polished_blackstone_bricks")       # a podium, so a slope never leaves it hanging
    for x in range(W):
        for z in range(W): p.set(x, D, z, paving())
    # the shaft: 5 x 5 walls, a 3 x 3 interior, a ladder up the north row; the hatch is a hole in the yard
    for y in range(0, D):
        for x in range(c - 2, c + 3):
            for z in range(c - 2, c + 3):
                inner = abs(x - c) <= 1 and abs(z - c) <= 1
                p.set(x, y, z, "minecraft:air" if inner else "minecraft:polished_blackstone_bricks")
    for x in range(c - 1, c + 2):
        for z in range(c - 1, c + 2): p.set(x, D, z, "minecraft:air")
    for y in range(0, D + 2): p.set(c, y, c - 1, ladder("south"))
    p.set(c, D + 1, c - 2, "minecraft:polished_blackstone")                              # something for the top rung to hang on
    for y in (3, 7, 11): p.set(c + 1, y, c, "minecraft:waxed_copper_bulb[lit=true,powered=false]")
    p.jigsaw(c, 0, c, "down_south", SHAFTNAME, pool_ref("hub"), TOP, joint="aligned")
    # the yard wall: 3 high, a bar cap, corner towers, a gate in the south with a boom barrier and lit pillars
    for i in range(W):
        for x, z in ((i, 0), (i, W - 1), (0, i), (W - 1, i)):
            if z == W - 1 and c - 3 <= x <= c + 3: continue
            p.set(x, D + 1, z, "minecraft:gray_concrete"); p.set(x, D + 2, z, "minecraft:light_gray_concrete")
            p.set(x, D + 3, z, RAIL if i % 2 else "minecraft:polished_blackstone")
    for tx, tz in ((0, 0), (W - 5, 0), (0, W - 5), (W - 5, W - 5)):                      # four corner towers, 5 x 5, a lamp on each roof
        for y in range(D + 1, D + 8):
            for x in range(tx, tx + 5):
                for z in range(tz, tz + 5):
                    edge = x in (tx, tx + 4) or z in (tz, tz + 4)
                    if y == D + 7: p.set(x, y, z, "minecraft:smooth_stone_slab[type=top,waterlogged=false]" if edge else "minecraft:gray_concrete")
                    elif edge: p.set(x, y, z, "minecraft:white_concrete" if y not in (D + 3, D + 4) else "minecraft:light_blue_stained_glass_pane" if (x + z) % 2 else "minecraft:white_concrete")
                    else: p.set(x, y, z, "minecraft:air")
        p.set(tx + 2, D + 8, tz + 2, "minecraft:sea_lantern")
    for i in (-4, 4):                                                                    # the gate pillars
        for y in range(D + 1, D + 7): p.set(c + i, y, W - 1, "minecraft:polished_blackstone_bricks")
        p.set(c + i, D + 7, W - 1, "minecraft:sea_lantern")
    for x in range(c - 3, c + 4): p.set(x, D + 6, W - 1, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]")
    for x in range(c - 3, c + 0): p.set(x, D + 2, W - 2, "minecraft:red_concrete" if x % 2 else "minecraft:white_concrete")   # the boom arm, raised
    sign(p, c - 5, D + 2, W - 2, "north", ["MERIDIAN", "SECURITY ANNEX", "Restricted area", "Stay in the yard"], wood="dark_oak")
    sign(p, c + 5, D + 2, W - 2, "north", ["TRESPASSERS", "WILL BE", "CHALLENGED", ""], wood="dark_oak")
    # a hazard line across the gate, lit bollards either side of the way in
    for x in range(c - 3, c + 4): p.set(x, D, W - 4, "minecraft:yellow_concrete" if x % 2 else "minecraft:black_concrete")
    for z in range(W - 3, W - 10, -2):
        for x in (c - 4, c + 4): p.set(x, D + 1, z, "minecraft:polished_blackstone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]"); p.set(x, D + 2, z, lantern(False))
    # the shaft house: an intact hatch building, 11 x 11, a south door, lamps inside
    X0, X1 = c - 5, c + 5
    for y in range(D + 1, D + 7):
        for x in range(X0, X1 + 1):
            for z in range(X0, X1 + 1):
                edge = x in (X0, X1) or z in (X0, X1)
                if y == D + 6: p.set(x, y, z, "minecraft:gray_concrete")
                elif edge:
                    window = y in (D + 3, D + 4) and ((x - X0) % 3 == 1 or (z - X0) % 3 == 1) and not (x in (X0, X1) and z in (X0, X1))
                    p.set(x, y, z, "minecraft:light_blue_stained_glass_pane" if window else ("minecraft:polished_blackstone" if y == D + 1 else "minecraft:white_concrete"))
                else: p.set(x, y, z, "minecraft:air")
    for y in range(D + 1, D + 4):
        for x in range(c - 1, c + 2): p.set(x, y, X1, "minecraft:air")                   # the door, 3 wide, 3 high
    p.set(c, D + 4, X1, "minecraft:red_concrete")
    for x, z in ((X0 + 1, X0 + 1), (X1 - 1, X0 + 1), (X0 + 1, X1 - 1), (X1 - 1, X1 - 1)): p.set(x, D + 5, z, "minecraft:sea_lantern")
    for x in range(c - 2, c + 3):                                                        # a rail round the hatch inside, open to the south and the ladder side
        for z in range(c - 2, c + 3):
            edge = abs(x - c) == 2 or abs(z - c) == 2
            if edge and not (z == c + 2 and x == c) and not (z == c - 2 and x == c): p.set(x, D + 1, z, RAIL)
    sign(p, c - 3, D + 3, X1 - 1, "north", ["SHAFT A", "Badge on entry", "Lift: out of order", "Use the ladder"], wood="dark_oak")
    p.set(c + 3, D + 1, c + 3, lectern("north")); p.set(c + 3, D + 2, c + 3, "minecraft:tinted_glass")
    # the guard booth in the south-west: glass, a desk, the post of the yard's guard
    for x in range(3, 10):
        for z in range(20, 27):
            for y in range(D + 1, D + 6):
                edge = x in (3, 9) or z in (20, 26)
                if y == D + 5: p.set(x, y, z, "minecraft:gray_concrete")
                elif edge: p.set(x, y, z, "minecraft:light_blue_stained_glass" if y in (D + 2, D + 3) else "minecraft:white_concrete")
                else: p.set(x, y, z, "minecraft:air")
    for y in range(D + 1, D + 4): p.set(9, y, 23, "minecraft:air")                       # a door on the east face
    p.set(6, D + 1, 21, "minecraft:gray_concrete"); p.set(6, D + 2, 21, "minecraft:tinted_glass"); p.set(7, D + 2, 21, lantern(False)); p.set(5, D + 4, 23, "minecraft:sea_lantern")
    p.set(4, D + 1, 21, "minecraft:gray_concrete"); p.set(4, D + 2, 21, lantern(False))
    # solar panels, a mast, crates, a vent
    for k in range(5):
        p.set(23 + (k % 3) * 2, D + 1, 5 + (k // 3) * 3, "minecraft:daylight_detector[inverted=false,power=0]")
    for y in range(D + 1, D + 14): p.set(27, y, 12, RAIL if y % 2 else "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    p.set(27, D + 14, 12, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x, z in ((24, 22), (25, 22), (25, 23), (24, 23), (26, 22)):
        for y in range(D + 1, D + 1 + (1 if (x + z) % 2 else 2)): p.set(x, y, z, "minecraft:stripped_spruce_wood[axis=y]")
    # trainers: the booth guard at its desk, and one walking the yard
    marker(p, 6, 24, 1, y=D + 1)
    marker(p, c, W - 8, 5, y=D + 1)
    return p


# ================================================================ the atrium (the checkpoint)
def hub():
    W, H = 33, 14
    p = Piece("gd_hub", W, H, W, 3201)
    p.box(0, 0, 0, W - 1, H - 1, W - 1, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, W - 1, H - 1, W - 1, "red")
    pokeball_emblem(p, 16.5, 16.5, 13.5)
    for x in range(W):
        for z in range(W):
            if abs(x - 16) <= 1 and (z <= 13 or z >= 19): p.set(x, 0, z, "minecraft:red_concrete")
            if abs(z - 16) <= 1 and (x <= 13 or x >= 19): p.set(x, 0, z, "minecraft:red_concrete")
    # the service core: ladder to the shaft, a south door at the floor, a jigsaw in its ceiling
    core_ring(p, 16, 16, 1, H - 1)
    for y in (1, 2, 3):
        for x in range(15, 18): p.set(x, y, 18, "minecraft:air")                  # the doorway, 3 wide, 3 high
    for x in range(15, 18):
        for z in range(15, 18): p.set(x, H - 1, z, "minecraft:air")
    for y in range(1, H): p.set(16, y, 15, ladder("south"))
    p.jigsaw(16, H - 1, 16, "up_south", TOP, joint="aligned")
    for y in (2, 6, 10): p.set(17, y, 16, "minecraft:sea_lantern")
    sign(p, 14, 3, 19, "south", ["SERVICE SHAFT", "Staff and visitors", "check in first", ""], wood="crimson")
    # four columns round the core, lights between
    for x, z in ((9, 9), (23, 9), (9, 23), (23, 23)): column(p, x, z, 1, H - 2, band="waxed_weathered_copper", every=3, size=2)
    lit(p, H - 1, [(x, z) for x in (4, 10, 22, 28) for z in (4, 10, 22, 28)] + [(16, 5), (16, 27), (5, 16), (27, 16)])
    # the checkpoint: two desks with scanner arches either side of the way to the west wing
    for z in (5, 27):
        for x in (6, 7, 8): desk(p, x, 1, z)
    for z in (11, 21):
        for x in (3, 5):
            for y in range(1, 5): p.set(x, y, z, RAIL if y > 1 else "minecraft:gray_concrete")
        for x in (3, 4, 5): p.set(x, 5, z, "minecraft:sea_lantern" if x == 4 else RAIL)
    for z in (11, 21):                                                  # the same on the east
        for x in (27, 29):
            for y in range(1, 5): p.set(x, y, z, RAIL if y > 1 else "minecraft:gray_concrete")
        for x in (27, 28, 29): p.set(x, 5, z, "minecraft:sea_lantern" if x == 28 else RAIL)
    for x in range(12, 21):                                             # a long reception counter on the south side, tidy
        if x in (15, 16, 17): continue
        p.set(x, 1, 24, "minecraft:gray_concrete"); p.set(x, 2, 24, slab_state("smooth_quartz", "bottom") if x % 2 else "minecraft:smooth_quartz")
    for x in (13, 19): p.set(x, 3, 24, lantern(False))
    # a wall of notices and a map table
    bookwall(p, 10, 1, 22, 1, 2, 3, "south")
    sign(p, 12, 5, 1, "south", ["SECURITY CHECKPOINT", "All visitors report", "to the desk. All", "visitors."], wood="crimson")
    sign(p, 20, 5, 1, "south", ["WEST: Barracks", "EAST: Armory", "SOUTH: Command", "Badge required"], wood="crimson")
    table(p, 24, 2, 5, 3, 3, top="dark_oak")
    p.set(25, 3, 6, "minecraft:cartography_table")
    # the supply crate, in a staff locker beside the east door (clear of the doors)
    p.container(30, 1, 5, "supply", BARREL)
    # exits: west barracks, east armory, south command centre
    door(p, "west", 16, half=2, height=4, pool=pool_ref("barracks"))
    door(p, "east", 16, half=2, height=4, pool=pool_ref("armory"))
    door(p, "south", 16, half=2, height=4, pool=pool_ref("command"))
    for side in ("west", "east", "south"): door_clear_inside(p, side, 16, 2, 4, depth=3)
    # trainers: two at the core door, one walking the atrium
    marker(p, 12, 22, 1); marker(p, 20, 22, 1)
    marker(p, 9, 14, 5)
    return p


# ================================================================ the wings
def barracks():
    p = R.shell("gd_barracks", 3301, "light_blue", w=25, h=10, d=25, dead=0.05)
    for k in range(5):                                                   # bunks along the north wall, heads east
        R.bunk(p, 3 + k * 4, 2, "east", "light_blue" if k % 2 else "blue")
    for k in range(5):                                                   # and the south wall
        R.bunk(p, 3 + k * 4, 22, "east", "light_blue" if k % 2 else "blue")
    R.locker_row(p, 23, 1, 4, 7, "z", "west")                           # lockers on the east wall
    table(p, 9, 2, 10, 7, 3, top="spruce")                              # the mess table with stools
    for x in range(9, 16):
        chair(p, x, 1, 9, "south"); chair(p, x, 1, 13, "north")
    for x, z in ((8, 11), (16, 11)): p.set(x, 3, z, lantern(False))
    p.set(21, 1, 20, "minecraft:blast_furnace[facing=west,lit=false]"); p.set(21, 1, 19, "minecraft:smoker[facing=west,lit=false]")
    p.set(21, 1, 21, "minecraft:crafting_table"); p.set(20, 1, 21, "minecraft:cauldron")
    p.set(21, 2, 22, candle(2, True))
    for x in range(7, 18):                                              # a rug under the mess table, a rec corner with a sofa and a lit screen
        for z in range(8, 15): p.set(x, 1, z, "minecraft:light_blue_carpet" if (x + z) % 3 else "minecraft:blue_carpet")
    for x in range(3, 8): p.set(x, 1, 17, stair("dark_oak", "south") if x in (3, 7) else slab_state("dark_oak", "bottom"))
    p.set(2, 1, 17, "minecraft:potted_azalea_bush"); p.set(8, 1, 17, "minecraft:potted_fern")
    for x in range(4, 7): p.set(x, 2, 20, "minecraft:tinted_glass" if x != 5 else "minecraft:sea_lantern"); p.set(x, 1, 20, "minecraft:gray_concrete")
    for z in (8, 15):
        p.set(1, 1, z, "minecraft:potted_dead_bush" if z == 8 else "minecraft:potted_fern")
    p.container(20, 1, 12, "supply", BARREL)                            # the sergeant's footlocker, by the east wall
    sign(p, 9, 4, 1, "south", ["BARRACKS", "Lights out: 22:00", "(It is always", "22:00.)"], wood="crimson")
    sign(p, 17, 4, 1, "south", ["ROTA", "Nights: Okabe", "Gate: everyone", "Kitchen: not Okabe"], wood="crimson")
    for x in (6, 12, 18): p.set(x, 8, 12, "minecraft:sea_lantern")
    marker(p, 6, 17, 1); marker(p, 18, 12, 5)
    return R.finish(p)


def armory():
    p = R.shell("gd_armory", 3302, "yellow", w=25, h=10, d=25, dead=0.05)
    # the range: a lane along the south side with straw targets at the far end and a firing line of hazard stripes
    for z in range(17, 24):
        for x in range(1, 24): p.set(x, 0, z, "minecraft:gray_concrete" if (x + z) % 2 else "minecraft:polished_andesite")
    for z in (18, 20, 22):
        p.set(22, 1, z, "minecraft:target"); p.set(22, 2, z, "minecraft:hay_block")
    for z in range(17, 24): p.set(7, 0, z, "minecraft:yellow_concrete" if z % 2 else "minecraft:black_concrete")
    for x in range(1, 24): p.set(x, 1, 16, "minecraft:iron_bars" if x % 3 else "minecraft:gray_concrete")
    p.set(4, 1, 16, "minecraft:air"); p.set(5, 1, 16, "minecraft:air")      # a gap to the lane
    # racks along the north wall: dark posts and bars, lanterns between
    for k in range(6):
        x = 3 + k * 3
        for y in range(1, 5): p.set(x, y, 2, "minecraft:stripped_dark_oak_log[axis=y]")
        for y in (2, 3, 4): p.set(x + 1, y, 2, RAIL); p.set(x + 2, y, 2, RAIL)
        p.set(x + 1, 1, 2, "minecraft:blast_furnace[facing=south,lit=false]" if k % 2 else "minecraft:smithing_table")
        p.set(x + 1, 5, 3, lantern(True))
        for y in (6, 7, 8): p.set(x + 1, y, 3, chain())
    # crates (stripped logs and composters), a workbench row on the east
    for k in range(4):
        p.set(20, 1, 4 + k * 2, "minecraft:grindstone[face=floor,facing=west]"); p.set(21, 1, 4 + k * 2, "minecraft:anvil[facing=north]")
    # the cage: iron bars round two supply crates, a gate of iron doors
    for x in range(14, 19):
        for z in range(9, 14):
            edge = x in (14, 18) or z in (9, 13)
            for y in range(1, 5):
                if edge: p.set(x, y, z, RAIL)
    for y in (1, 2): p.set(14, y, 11, "minecraft:air")
    p.set(14, 1, 11, iron_door("west", "lower")); p.set(14, 2, 11, iron_door("west", "upper"))
    for x in range(14, 19): p.set(x, 5, 9, "minecraft:gray_concrete")
    p.container(16, 1, 10, "supply", BARREL); p.container(16, 1, 12, "supply", BARREL)
    p.set(16, 4, 11, lantern(True))
    sign(p, 11, 4, 1, "south", ["ARMORY", "Sign out. Sign in.", "Count them twice.", "-- Quartermaster"], wood="spruce")
    sign(p, 18, 4, 8, "south", ["RANGE: lane 1-3", "Ear protection", "required. Nobody", "uses it."], wood="spruce")
    marker(p, 12, 8, 2); marker(p, 4, 12, 1); marker(p, 12, 20, 5)
    return R.finish(p)


def command():
    W, H, DD = 29, 13, 29
    p = R.shell("gd_command", 3303, "red", w=W, h=H, d=DD, half=2, height=4, dead=0.05, grid=5)
    # the monitor wall (north): a bank of lit screens above a long console
    for x in range(3, W - 3):
        for y in (4, 5, 6):
            p.set(x, y, 1, "minecraft:tinted_glass" if (x + y) % 5 else "minecraft:sea_lantern")
        p.set(x, 1, 1, "minecraft:gray_concrete"); p.set(x, 2, 1, slab_state("smooth_quartz", "bottom") if x % 2 else "minecraft:smooth_quartz")
    # the tactical table in the middle: a sunk map with a rim
    for x in range(10, 17):
        for z in range(11, 18):
            rim = x in (10, 16) or z in (11, 17)
            p.set(x, 1, z, "minecraft:gray_concrete"); p.set(x, 2, z, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]" if rim else "minecraft:cartography_table" if (x + z) % 3 == 0 else "minecraft:white_concrete")
    p.set(13, 3, 14, "minecraft:lectern[facing=south,has_book=false,powered=false]"); p.set(12, 3, 13, candle(3, True))
    # the Head's dais at the east end: a step up, a rug, desks either side of the way to the vault door, lamps on posts
    for x in range(22, 26):
        for z in range(10, 19): p.set(x, 1, z, "minecraft:polished_blackstone_bricks")
    for x in range(23, 26):
        for z in range(11, 18): p.set(x, 1, z, "minecraft:red_concrete")
    for z in range(12, 17): p.set(21, 1, z, stair("polished_blackstone_brick", "east"))
    for z in (11, 12, 16, 17):
        p.set(25, 2, z, "minecraft:gray_concrete"); p.set(25, 3, z, "minecraft:tinted_glass" if z % 2 else DEAD_LAMP)
    for z in (10, 18):
        for y in range(1, 6): p.set(26, y, z, "minecraft:polished_blackstone_bricks")
        p.set(26, 6, z, lantern(True))
    # flags of the wing colours down both sides, columns, lights
    for x, z in ((6, 6), (22, 6), (6, 22), (22, 22)): column(p, x, z, 1, H - 2, band="waxed_weathered_copper", every=3, size=1)
    for z in (3, 25):
        for x in range(4, 25, 4): desk(p, x, 1, z)
    sign(p, 12, 8, 1, "south", ["COMMAND CENTRE", "Head of Security", "Hale", "Knock. Then wait."], wood="crimson")
    sign(p, 1, 3, 7, "east", ["STANDING ORDERS", "1. Hold the vault", "2. Hold the vault", "3. See 1 and 2"], wood="crimson")
    p.container(3, 1, 20, "terminal", chest("east"))                        # the security terminal (the lab's one terminal)
    p.set(2, 1, 20, "minecraft:gray_concrete"); p.set(2, 2, 20, "minecraft:tinted_glass")
    # the vault: east wall, behind the dais
    door(p, "east", 14, half=2, height=4, pool=pool_ref("vault"))
    door_clear_inside(p, "east", 14, 2, 4, depth=2)
    # the vault door itself: a heavy frame of bars and an iron door set one cell in
    for z in range(12, 17):
        for y in range(1, 5): p.set(W - 3, y, z, RAIL)
    p.set(W - 3, 1, 14, "minecraft:air"); p.set(W - 3, 2, 14, "minecraft:air")
    # trainers: two lieutenants flank the dais, one patrols the floor, the Head stands on the dais
    marker(p, 20, 8, 2); marker(p, 20, 20, 2)
    marker(p, 8, 14, 4)
    marker(p, 24, 14, 3, y=2)
    return R.finish(p)


def vault():
    W, H, DD = 21, 11, 21
    p = R.shell("gd_vault", 3401, "yellow", w=W, h=H, d=DD, half=2, height=4, dead=0.0)
    for x in range(W):
        for z in range(DD):
            if x in (1, W - 2) or z in (1, DD - 2): p.set(x, 0, z, "minecraft:yellow_concrete" if (x + z) % 2 else "minecraft:black_concrete")
    # safe-deposit walls: rows of iron trapdoors over gray, three tiers, along the north and south walls
    for x in range(3, W - 2):
        for y in (2, 3, 4):
            p.set(x, y, 1, "minecraft:iron_trapdoor[facing=south,half=bottom,open=false,powered=false,waterlogged=false]" if x % 2 else "minecraft:gray_concrete")
            p.set(x, y, DD - 2, "minecraft:iron_trapdoor[facing=north,half=bottom,open=false,powered=false,waterlogged=false]" if x % 2 else "minecraft:gray_concrete")
    # three pedestals with the vault lockers, spotlit; barred alcoves in the corners
    for k, z in enumerate((5, 10, 15)):
        x = 15
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1): p.set(x + dx, 1, z + dz, "minecraft:polished_blackstone_bricks")
        p.container(x, 2, z, "vault", chest("west"))
        p.set(x + 1, 2, z, "minecraft:gray_concrete")
        p.set(x, 8, z, "minecraft:sea_lantern")
        for dz in (-1, 1): p.set(x + 1, 2, z + dz, lantern(False))
    # a long table of ledgers, a sign, a rug
    for x in range(5, 11):
        for z in range(8, 13): p.set(x, 1, z, "minecraft:red_carpet" if (x + z) % 2 == 0 else "minecraft:black_carpet")
    table(p, 6, 2, 9, 4, 3, top="dark_oak")
    p.set(7, 3, 10, "minecraft:lectern[facing=east,has_book=false,powered=false]")
    sign(p, 4, 5, 1, "south", ["VAULT", "Authorised: Head", "of Security only.", "(Hale is him.)"], wood="crimson")
    sign(p, 16, 5, DD - 2, "north", ["Contents sealed", "by Order.", "Do not tell the", "Board."], wood="crimson")
    for x in range(3, W - 2, 3): p.set(x, H - 2, 10, "minecraft:sea_lantern")
    return R.finish(p)


# ================================================================ data
def all_pieces():
    return [gatehouse(), hub(), barracks(), armory(), command(), vault(), C.plug("gd_plug5", 2, 4, 3501), C.plug("gd_plug7", 3, 5, 3502)]


def pool(entries, fallback="minecraft:empty"):
    return {"fallback": fallback, "elements": [{"weight": w, "element": {"element_type": "minecraft:single_pool_element",
                                                                      "location": NS + ":" + PACK + "/" + piece, "projection": "rigid",
                                                                      "processors": NS + ":laboratory_decay"}} for piece, w in entries]}


def pools():
    return {"start": pool([("gd_gate", 1)]), "hub": pool([("gd_hub", 1)], pool_ref("plug5")),
            "barracks": pool([("gd_barracks", 1)], pool_ref("plug5")), "armory": pool([("gd_armory", 1)], pool_ref("plug5")),
            "command": pool([("gd_command", 1)], pool_ref("plug5")), "vault": pool([("gd_vault", 1)], pool_ref("plug5")),
            "plug5": pool([("gd_plug5", 1)]), "plug7": pool([("gd_plug7", 1)])}


def item(name, weight, lo=1, hi=1):
    entry = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1: entry["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    return entry


def json_files():
    files = {
        "worldgen/structure/laboratory_guarded.json": {
            "type": "minecraft:jigsaw", "biomes": "#" + NS + ":has_structure/laboratory_guarded", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging", "spawn_overrides": {},
            "terrain_adaptation": "none", "start_pool": pool_ref("start"), "size": 8, "start_height": {"absolute": -D},
            "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 110, "use_expansion_hack": False},
        "worldgen/structure_set/laboratory_guarded.json": {
            "structures": [{"structure": GD, "weight": 1}],
            "placement": {"type": "minecraft:random_spread", "spacing": 56, "separation": 20, "salt": 1844674407,
                          "exclusion_zone": {"other_set": NS + ":laboratory", "chunk_count": 5}}},
        "tags/worldgen/biome/has_structure/laboratory_guarded.json": C.BIOMES,
        # The vault marker table is empty on purpose, like the other markers: the mod pays a search itself, and only to a player who beat the head.
        "loot_table/laboratory/vault.json": {"type": "minecraft:chest", "pools": []},
        "loot_table/chests/laboratory/vault.json": {"type": "minecraft:chest", "random_sequence": NS + ":chests/laboratory", "pools": [
            {"rolls": {"type": "minecraft:uniform", "min": 3, "max": 4}, "entries": [
                item("cobblemon:ultra_ball", 8, 2, 4), item("cobblemon:rare_candy", 5), item("cobblemon:exp_candy_l", 6, 1, 2), item("cobblemon:max_revive", 3),
                item("cobblemon:full_restore", 3), item("cobblemon:ability_capsule", 1), item("minecraft:diamond", 4, 1, 3), item("minecraft:emerald", 6, 3, 7),
                item("minecraft:experience_bottle", 6, 4, 9), item("minecraft:golden_apple", 2)]}]},
    }
    for name, body in pools().items():
        files["worldgen/template_pool/" + PACK + "/" + name + ".json"] = body
    return files


def main():
    pieces = all_pieces()
    for piece in pieces:
        if piece.name != "gd_gate":          # the gatehouse stands on the surface and keeps the terrain round it; everything below must be sealed
            sx, sy, sz = piece.size
            holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
            assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
        write("structure/" + PACK + "/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    files = json_files()
    for path, data in files.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    from collections import Counter
    totals, trainers = Counter(), Counter()
    for piece in pieces:
        for state, nbt in piece.cells.values():
            if nbt and "LootTable" in nbt: totals[nbt["LootTable"].value.rsplit("/", 1)[-1]] += 1
            if state.startswith("minecraft:light["): trainers[state] += 1
    print("wrote", len(pieces), "templates and", len(files), "json files;", sum(len(p.cells) for p in pieces), "cells; containers:", dict(totals), "| trainer markers:", dict(trainers))


def peek_views():
    return {
        "gate": (gatehouse, [("out", (-12, D + 20, -10), (16, D + 2, 16), 65, "day"), ("yard", (16, D + 4, 2), (16, D + 2, 28), 70, "day")]),
        "hub": (hub, [("over", (16, 13, 31), (16, 0, 8), 85, "day"), ("core", (4, 4, 28), (16, 5, 16), 70, "night")]),
        "barracks": (barracks, [("over", (12, 14, 23), (12, 0, 5), 82, "day")]),
        "armory": (armory, [("over", (12, 14, 23), (12, 0, 5), 82, "day")]),
        "command": (command, [("over", (4, 17, 27), (20, 0, 10), 82, "day"), ("dais", (6, 5, 14), (24, 3, 14), 70, "night")]),
        "vault": (vault, [("over", (4, 14, 19), (14, 0, 8), 82, "day")]),
    }


def main_peek(argv):
    name = argv[0]
    out = argv[1] if len(argv) > 1 else "L:/claude-cobbleraids-work/tmp/lab_peek"
    build, views = peek_views()[name]
    for f in K.peek(build(), out, "gd_" + name, views, cut_ceiling=True):
        print("wrote", f)


if __name__ == "__main__":
    if "--peek" in sys.argv:
        main_peek(sys.argv[sys.argv.index("--peek") + 1:])
    else:
        main()
