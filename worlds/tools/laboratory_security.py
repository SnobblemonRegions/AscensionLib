"""The six pieces of the Security Lab (laboratory_guarded.py puts them together), in the look of the Deep Campus: dark deepslate and tuff, copper, amber lamps.

What sets it apart: nobody left. Every lamp burns, nothing has fallen in, and red is the colour of the place. Its sign is the Poke Ball gate: the bunker over
the shaft and the vault's door are balls you walk through.

  gatehouse 33 x 36 x 33   a walled yard, a barrel-vaulted bunker over the hatch
  atrium    33 x 21 x 33   two storeys round the service core; west barracks, east training hall, south command centre
  barracks  21 x 12 x 21 | training hall and armory 29 x 17 x 29 | command centre 29 x 17 x 29 | vault 21 x 12 x 21

Trainers are `marker()`s: light blocks the mod swaps for Cobblemon NPCs. One faces, and patrols, along the longest free run of floor from where it stands,
so the row or column it is meant to use must stay clear.

Preview: py -3 tools/laboratory_security.py --peek [out_dir] [piece[:view] ...]
"""
import math
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
import laboratory_entrance as G  # noqa: E402  (the ladder shaft)
import laboratory_halls as E  # noqa: E402  (the shell of a hall, 29 and 33 wide)
import laboratory_rooms as N  # noqa: E402  (the shell of a room, 21 wide)
from laboratory_marks import BLACK, BLACK_GLASS, LIGHT, RED, RED_GLASS, WHITE, WHITE_GLASS, ball, banner, floor_ball, monitor, pc, wall_ball  # noqa: E402
from laboratory_structures import chest, pot  # noqa: E402
from lab_kit import NS, Piece, BARREL, bed, bulb, candle, chain, door, door_clear_inside, ladder, lantern, sign, slab_state, stair  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, is_air, masonry, railing, solid, state  # noqa: E402
from laboratory_rooms import CHISELED, GRATE, OLD_GRATE, SCREEN, STONE, TUFF, VALVE, WOOD, WOOD_TOP, desk  # noqa: E402
from laboratory_wings import COPPER, OLD_COPPER  # noqa: E402

YARD, RISE = 20, 24                                  # the yard's floor over the bottom of the shaft; the space kept clear over it (EntranceTidy.java knows RISE)
TILES, BARS = "minecraft:deepslate_tiles", "minecraft:iron_bars"
POOLS = "laboratory_guarded/"
WINGS = {"west": "light_blue", "east": "yellow", "south": "red"}


def marker(p, x, z, level, y=1):
    """A trainer: 1 a guard at a post, 2 a lieutenant, 3 the head, 4 a lieutenant on patrol, 5 a guard on patrol. Needs two cells of air over it."""
    assert all(is_air(p, x, y + i, z) for i in range(3)) and solid(p, x, y - 1, z), (p.name, "no room for a trainer", x, y, z)
    p.set(x, y, z, f"minecraft:light[level={level},waterlogged=false]")


def ball_gate(put, half, height, r, yc, colours=(RED, WHITE)):
    """A Poke Ball standing on the floor with a way through it: `put(i, y, state)` sets a block i along the wall and y up. The button sits over the way."""
    for y in range(1, yc + r + 1):
        for i in range(-r, r + 1):
            d = math.hypot(i, y - yc)
            if d > r + 0.4: continue
            if abs(i) <= half and y <= height: s_ = AIR
            elif i == 0 and y == yc: s_ = LIGHT
            elif d > r - 0.45 or y == yc or d < 1.5 or abs(i) == half + 1 and y <= height: s_ = BLACK
            else: s_ = colours[0] if y > yc else colours[1]
            put(i, y, s_)


def lift_lamps(p, cells):
    """Takes the rib lamps away again where they would hang in front of something."""
    for x, z in cells:
        for y in (4, 5, 6): p.set(x, y, z, AIR)


# ================================================================ the gatehouse
def gatehouse():
    S, C, D, E_ = 33, 16, YARD, 31                   # E_: the row of the south wall; the row in front of it is the threshold, with the banners
    p = Piece("gd_gate", S, D + RISE, S, 3101)
    for x in range(S):
        for z in range(S):
            m = min(x, z, S - 1 - x, S - 1 - z)
            for y in range(D + 1, D + RISE): p.set(x, y, z, AIR)
            rib = m == 0 and (x if z in (0, S - 1) else z) % 8 == 0
            for y in range(0, D): p.set(x, y, z, BASALT if rib else "minecraft:tuff_bricks" if m == 0 and y == D - 1 else masonry(p))
            p.set(x, D, z, TUFF if m == 0 else STONE if x % 4 == 0 or z % 4 == 0 else TILES)
    G.shaft(p, D, C, ("gd_shaft", POOLS + "hub", "gd_top"))
    # ---- the bunker: a barrel vault whose front is a ball
    zs, z0, z1 = range(9, 23), 9, 22
    for z in zs:
        for x in range(C - 7, C + 8):
            for y in range(1, 11):
                d = math.hypot(x - C, y - 4)
                if d > 6.45: continue
                end, rib = z in (z0, z1), z % 4 == 1
                if d <= 5.45 and not end: s_ = AIR
                elif z == z0: s_ = "minecraft:tuff_bricks" if d > 5.45 else "minecraft:orange_stained_glass" if y in (4, 5) and abs(x - C) in (2, 3) else masonry(p)
                elif rib: s_ = OLD_COPPER if y > 6 else BASALT
                else: s_ = "minecraft:polished_deepslate" if y == 1 else "minecraft:waxed_weathered_cut_copper" if y > 8 else TILES
                p.set(x, D + y, z, s_)
        for x, side in ((C - 7, "east"), (C + 7, "west")):              # a skirting course, stepped
            if z not in (z0, z1): p.set(x, D + 1, z, stair("polished_deepslate", side))
    ball_gate(lambda i, y, s_: p.set(C + i, D + y, z1, s_), 1, 3, 6, 4)
    for x in range(C - 1, C + 2):
        for z in (z1, z1 - 1): p.set(x, D, z, "minecraft:waxed_weathered_cut_copper")
    for z in (12, 16, 20):                                              # lamps under the crown of the vault
        for x in (C - 1, C, C + 1): p.set(x, D + 9, z, bulb(0) if x == C else OLD_COPPER)
    for z in (11, 15, 19): p.set(C, D + 10, z, bulb(0))                 # and in its ridge, so that nothing stands on the roof at night
    p.set(C - 4, D + 1, 19, STONE); p.set(C - 4, D + 1, 20, STONE); monitor(p, C - 4, D + 2, 19, "east"); p.set(C - 4, D + 2, 20, lantern(False))
    for z in (10, 11, 12):
        for x in (C - 4, C + 4): p.set(x, D + 1, z, VALVE if z % 2 else TUFF); p.set(x, D + 2, z, OLD_COPPER)
    sign(p, C + 4, D + 2, 21, "north", ["SHAFT A", "Badge on entry.", "Lift out of order:", "use the ladder."], wood="dark_oak")
    # ---- the wall: whole, posts every four blocks, a lantern on every other one; four towers
    for i in range(S):
        for side, x, z in (("n", i, 0), ("s", i, E_), ("w", 0, i), ("e", S - 1, i)):
            if z > E_ or side == "s" and C - 3 <= x <= C + 3: continue
            post = i % 4 == 0
            for y in range(1, 5): p.set(x, D + y, z, (STONE if y == 1 else CHISELED if y == 4 else BASALT) if post else TUFF if y == 1 else "minecraft:tuff_bricks" if y == 4 else masonry(p))
            p.set(x, D + 5, z, (lantern(False) if i % 8 == 4 else slab_state("polished_deepslate")) if post else AIR)
    for tx, tz in ((0, 0), (S - 5, 0), (0, E_ - 4), (S - 5, E_ - 4)):
        for x in range(tx, tx + 5):
            for z in range(tz, tz + 5):
                a, b = abs(x - tx - 2), abs(z - tz - 2)
                for y in range(1, 9):
                    if a == b == 2: s_ = BASALT if y > 1 else STONE
                    elif max(a, b) == 2: s_ = TUFF if y == 1 else "minecraft:chiseled_tuff_bricks" if y == 4 else OLD_COPPER if y == 8 else "minecraft:orange_stained_glass" if y in (6, 7) and min(a, b) == 0 else masonry(p)
                    else: s_ = LIGHT if y == 5 and a == b == 0 else masonry(p) if y in (4, 5) else AIR if y > 5 else masonry(p)
                    p.set(x, D + y, z, s_)
                p.set(x, D + 9, z, slab_state("polished_deepslate") if max(a, b) == 2 else "minecraft:waxed_weathered_cut_copper")
        p.set(tx + 2, D + 10, tz + 2, bulb(0))
    # ---- the gate: two piers, a beam, a portcullis drawn up under it
    for sx in (-1, 1):
        for x in (C + 4 * sx, C + 5 * sx):
            for z in (E_ - 1, E_):
                for y in range(1, 9): p.set(x, D + y, z, STONE if y == 1 else OLD_COPPER if y == 8 else CHISELED if y == 5 else BASALT if x == C + 4 * sx else masonry(p))
        p.set(C + 4 * sx, D + 9, E_, bulb(0)); p.set(C + 5 * sx, D + 9, E_, slab_state("polished_deepslate")); p.set(C + 4 * sx, D + 9, E_ - 1, slab_state("polished_deepslate")); p.set(C + 5 * sx, D + 9, E_ - 1, slab_state("polished_deepslate"))
        banner(p, C + 4 * sx, D + 7, E_ + 1, "south"); banner(p, C + 9 * sx, D + 4, E_ + 1, "south")
    for x in range(C - 3, C + 4):
        p.set(x, D + 8, E_, OLD_COPPER); p.set(x, D + 7, E_, RED if x != C else LIGHT); p.set(x, D + 6, E_, BARS); p.set(x, D + 5, E_, BARS)
        p.set(x, D, E_, "minecraft:yellow_terracotta" if x % 2 else "minecraft:polished_blackstone")
    sign(p, C - 5, D + 3, E_ + 1, "south", ["MERIDIAN", "Pok\u00e9mon Laboratory", "SECURITY ANNEX", "Restricted area"], wood="dark_oak")
    sign(p, C + 5, D + 3, E_ + 1, "south", ["TRAINERS", "will be", "CHALLENGED", ""], wood="dark_oak")
    for z in range(z1 + 1, S):                                          # the way in, copper with lamps let into its edges
        if z == E_: continue
        for x in range(C - 2, C + 3): p.set(x, D, z, STONE if abs(x - C) == 2 else "minecraft:waxed_weathered_cut_copper")
        if z % 3 == 1:
            for x in (C - 2, C + 2): p.set(x, D, z, bulb(0))
    # ---- the guard's booth, its door facing the yard
    for x in range(3, 9):
        for z in range(22, 27):
            wall, post = x in (3, 8) or z in (22, 26), x in (3, 8) and z in (22, 26)
            for y in range(1, 5):
                s_ = AIR if not wall or x == 8 and z == 25 and y <= 3 else BASALT if post else TUFF if y == 1 else "minecraft:orange_stained_glass" if y in (2, 3) else masonry(p)
                p.set(x, D + y, z, s_)
            p.set(x, D + 5, z, bulb(0) if (x, z) == (5, 24) else OLD_COPPER if wall else "minecraft:waxed_weathered_cut_copper")
    p.set(4, D + 1, 23, STONE); p.set(5, D + 1, 23, STONE); monitor(p, 4, D + 2, 23, "south"); p.set(5, D + 2, 23, lantern(False))
    # ---- the pens along the north wall, for the Pokemon that walk the yard at night
    for n, x0 in enumerate((8, 13, 18)):
        for x in range(x0, x0 + 6):
            for z in range(1, 6):
                post, side, front = x in (x0, x0 + 5), x in (x0, x0 + 5), z == 5
                p.set(x, D, z, "minecraft:packed_mud" if not side and not front else STONE)
                for y in range(1, 5):
                    if y == 4: s_ = OLD_COPPER if side or front else "minecraft:waxed_weathered_cut_copper"
                    elif post and front: s_ = BASALT
                    elif side: s_ = BARS if z < 5 else BASALT
                    elif front: s_ = AIR if x in (x0 + 2, x0 + 3) else BARS
                    else: s_ = AIR
                    p.set(x, D + y, z, s_)
        p.set(x0 + 1, D + 1, 1, "minecraft:hay_block[axis=x]"); p.set(x0 + 2, D + 1, 1, "minecraft:hay_block[axis=x]"); p.set(x0 + 4, D + 1, 1, "minecraft:water_cauldron[level=3]")
        p.set(x0 + 3, D + 3, 3, lantern(True))
    sign(p, 13, D + 3, 6, "south", ["PENS 1-3", "Do not feed", "the Growlithe.", "They will tell."], wood="dark_oak")
    # ---- floodlights, solar panels, stores, planting along the bunker
    for x, z in ((27, 21), (5, 16), (27, 10)):
        for y in range(1, 8): p.set(x, D + y, z, STONE if y == 1 else OLD_COPPER if y == 7 else BASALT)
        for ax, az in SIDES.values(): p.set(x + ax, D + 7, z + az, bulb(0)); p.set(x + ax, D + 1, z + az, stair("polished_deepslate", {(1, 0): "west", (-1, 0): "east", (0, 1): "north", (0, -1): "south"}[(ax, az)]))
    for z in (8, 10, 12):
        for x in (2, 3, 4): p.set(x, D + 1, z, OLD_COPPER if x % 2 else VALVE); p.set(x, D + 2, z, "minecraft:daylight_detector[inverted=false,power=0]")
    for x, z, h in ((29, 14, 2), (30, 14, 2), (29, 15, 1), (30, 15, 2), (30, 16, 1), (28, 14, 1)):
        for y in range(1, h + 1): p.set(x, D + y, z, "minecraft:stripped_spruce_wood[axis=y]" if (x + y) % 2 else "minecraft:stripped_spruce_wood[axis=x]")
    p.set(30, D + 1, 17, pot())
    for x0 in (7, 24):                                                  # two beds in stone kerbs
        for x in (x0, x0 + 1):
            for z in range(11, 21):
                if z in (11, 15, 20): p.set(x, D + 1, z, STONE); p.set(x, D + 2, z, lantern(False) if x == x0 and z == 15 else AIR)
                else: p.set(x, D + 1, z, "minecraft:moss_block"); p.set(x, D + 2, z, p.pick("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:fern", "minecraft:fern"))
    marker(p, 6, 25, 1, y=D + 1)                                        # looks out of the booth's door
    marker(p, C, 28, 5, y=D + 1)                                        # walks the yard behind the gate
    return p


# ================================================================ the atrium
DECK = 8


def atrium():
    S, C = 33, 16
    with E.sized(S, 21, 8):
        p = E.shell("gd_hub", 3201, dead=0.0, entrance=False)
        for x in range(S):                                              # the ball in the floor, the core its button
            for z in range(S):
                d = math.hypot(x - C, z - C)
                if d > 9.4: continue
                p.set(x, 0, z, BLACK if d > 8.4 or z == C or d < 4.6 else RED if z < C else WHITE)
        for side, (ax, az) in SIDES.items():                            # a line in the wing's own colour to each door
            if side == "north": continue
            for k in range(10, 17): p.set(C + ax * k, 0, C + az * k, LIGHT if k % 3 == 1 else f"minecraft:{WINGS[side]}_terracotta")
        # ---- the service core: a glass-sided shaft from floor to roof, open to the south
        for y in range(1, 21):
            for x in range(C - 2, C + 3):
                for z in range(C - 2, C + 3):
                    a, b = abs(x - C), abs(z - C)
                    if max(a, b) < 2: s_ = AIR
                    elif z == C + 2 and a <= 1 and y <= 3: s_ = AIR
                    elif a == b: s_ = BASALT
                    elif y in (1, 4, 8, 9, 14, 20): s_ = OLD_COPPER
                    elif b == 0: s_ = bulb(0) if y in (3, 11, 17) else "minecraft:cyan_stained_glass"
                    elif a == 0 and z < C: s_ = "minecraft:deepslate_tiles"          # the ladder's back
                    else: s_ = "minecraft:cyan_stained_glass" if y > 4 or a == b else "minecraft:polished_deepslate"
                    p.set(x, y, z, s_)
            p.set(C, y, C - 1, ladder("south"))
        p.jigsaw(C, 20, C, "up_south", NS + ":gd_top", joint="aligned")
        for ax, az, f in ((0, 1, "south"), (1, 0, "east"), (-1, 0, "west")): banner(p, C + 3 * ax, 7, C + 3 * az, f)
        # ---- the doors, each under a lit bar in its wing's colour
        for side, half, height, pool in (("west", 2, 4, "barracks"), ("east", 3, 5, "armory"), ("south", 3, 5, "command")):
            door(p, side, C, half=half, height=height, pool=NS + ":" + POOLS + pool, frame="minecraft:tuff_bricks")
            for y in range(1, 8): E.on(p, side, C, y, 1, AIR)            # no rib across the door
            for i in range(C - 3, C + 4):
                E.on(p, side, i, 7, 0, LIGHT); E.on(p, side, i, 7, 1, f"minecraft:{WINGS[side]}_stained_glass"); E.on(p, side, i, 6, 1, OLD_COPPER)
            for i in (C - 6, C + 6):
                x, z = {"west": (1, i), "east": (S - 2, i), "south": (i, S - 2)}[side]
                banner(p, x, 5, z, OPP[side])
        # ---- the gallery: a ring five wide, two flights up to it on the north side
        steps = [(x, 1 + i, z, f) for i in range(DECK) for z in (6, 7) for x, f in ((14 - i, "west"), (18 + i, "east"))]
        cells = {(x, z) for x in range(1, S - 1) for z in range(1, S - 1) if min(x, z, S - 1 - x, S - 1 - z) <= 5 or z in (6, 7) and x in (6, S - 7)}
        cells = {c for c in cells if is_air(p, c[0], DECK, c[1])}
        for x, z in sorted(cells):
            m = min(x, z, S - 1 - x, S - 1 - z)
            p.set(x, DECK, z, STONE if m >= 5 else bulb(0) if m == 3 and (x + z) % 5 == 0 else TILES if m == 1 else OLD_GRATE if (x * 7 + z * 3) % 5 == 0 else GRATE)
        for x, y, z, f in steps:
            p.set(x, y, z, stair("deepslate_brick", f))
            if y > 1: p.set(x, y - 1, z, stair("deepslate_brick", OPP[f], "top"))
        for i in (5, 10, 22, 27):                                       # the pillars under its edge
            for x, z in ((5, i), (S - 6, i), (i, S - 6)) + (((i, 5),) if i in (5, 27) else ()):
                for y in range(1, DECK): p.set(x, y, z, STONE if y == 1 else OLD_COPPER if y == DECK - 1 else BASALT)
        railing(p, DECK, cells)
        # ---- the ground floor: a counter either side of the way south, lockers, stores and pipes in the bays
        for sx in (-1, 1):
            for k in range(4, 9): p.set(C + sx * k, 1, 24, VALVE if k % 4 == 0 else STONE); p.set(C + sx * k, 2, 24, slab_state("polished_deepslate") if k not in (5, 7) else AIR)
            p.set(C + sx * 7, 1, 24, STONE); p.set(C + sx * 5, 1, 24, STONE)
            monitor(p, C + sx * 5, 2, 24, "south"); p.set(C + sx * 7, 2, 24, lantern(False)); p.set(C + sx * 5, 1, 25, stair("dark_oak", "south"))
        for side, n in (("west", 0), ("east", 0), ("south", 0), ("south", 3)):
            for i in E.bay(side, n): E.on(p, side, i, 1, 1, TUFF if i % 2 else VALVE); E.on(p, side, i, 2, 1, OLD_COPPER if i % 2 else COPPER); E.on(p, side, i, 3, 1, slab_state("polished_deepslate"))
        E.pipes(p, "west", 3, 7); E.pipes(p, "east", 3, 7)
        for n in (0, 3): E.window(p, "north", n, "red", 2, 6)
        for i in (*range(10, 16), *range(17, 23)):                      # the board of notices behind the flights
            for y in (1, 2, 3, 4, 5): E.on(p, "north", i, y, 1, WOOD if y in (1, 5) else "minecraft:bookshelf" if (i * 3 + y) % 4 else VALVE)
        # ---- the gallery's own furniture: windows, benches, the duty officer's desk with the stores behind it
        for side in ("west", "east", "south"):
            for n in (1, 2): E.window(p, side, n, WINGS[side], 9, 13)
        for n in (0, 3): E.window(p, "north", n, "cyan", 9, 13)
        for x in range(C - 3, C + 4): p.set(x, 9, 4, STONE if abs(x - C) < 3 else VALVE)
        monitor(p, C - 1, 10, 4, "north"); p.set(C + 1, 10, 4, SCREEN); p.set(C + 3, 10, 4, lantern(False)); p.set(C, 9, 3, stair("dark_oak", "south"))
        p.container(C + 5, 9, 1, "supply", BARREL)
        for x in (C + 4, C + 6): p.set(x, 9, 1, TUFF); p.set(x, 10, 1, "minecraft:waxed_oxidized_copper_grate")
        for side, i0 in (("west", 7), ("east", 7), ("west", 23), ("east", 23)):
            for i in (i0, i0 + 1):
                x = 1 if side == "west" else S - 2
                if is_air(p, x, 9, i): p.set(x, 9, i, stair("dark_oak", side))
        sign(p, 13, 6, 1, "south", ["SECURITY", "Visitors report", "to the desk.", "All visitors."], wood="dark_oak")
        sign(p, 19, 6, 1, "south", ["Blue: barracks", "Yellow: training", "Red: command", "Badge required"], wood="dark_oak")
        E.finish(p, 0)
        door_clear_inside(p, "west", C, 2, 4, depth=2); door_clear_inside(p, "east", C, 3, 5, depth=2); door_clear_inside(p, "south", C, 3, 5, depth=2)
        for x in (8, 16, 24):                                           # lamps over the gallery, on the ribs
            for z, f in ((2, "north"), (S - 3, "south")):
                if is_air(p, x, 12, z) and solid(p, x, 12, 1 if z == 2 else S - 2): p.set(x, 12, z, bulb(0)); p.set(x, 13, z, slab_state("tuff_brick")); p.set(x, 11, z, stair("polished_deepslate", f, "top"))
    marker(p, 12, 22, 1); marker(p, 20, 22, 1); marker(p, 7, 10, 5)
    return p


# ================================================================ the barracks
def barracks():
    p = N.shell("gd_barracks", 3301, dead=0.0)
    for side, z, inward in (("north", 1, 1), ("south", 19, -1)):        # bunks in every bay, red under white, a locker between two
        for n in range(4):
            cells = N.bay(side, n)
            for x in cells:
                if x in (cells[0], cells[-1]):
                    for y, colour in ((1, "red"), (3, "white")): p.set(x, y, z, bed(colour, side, "head")); p.set(x, y, z + inward, bed(colour, side, "foot"))
                    for zz in (z, z + inward): p.set(x, 2, zz, WOOD_TOP)
                else: p.set(x, 1, z, VALVE); p.set(x, 2, z, OLD_COPPER); p.set(x, 3, z, lantern(False) if x == cells[1] else AIR)
                N.on(p, side, x, 5, 1, bulb(0) if x % 5 == 3 else OLD_COPPER)
    for x in range(6, 14):                                              # the mess table with its benches
        p.set(x, 1, 10, "minecraft:stripped_dark_oak_log[axis=y]" if x in (6, 13) else WOOD_TOP)
        what = p.pick(AIR, AIR, candle(2, True), "minecraft:flower_pot", candle(1, True))
        if what != AIR: p.set(x, 2, 10, what)
        for dz, f in ((-1, "north"), (1, "south")):
            if 6 < x < 13: p.set(x, 1, 10 + dz, stair("dark_oak", f))
    for x in (7, 12): N.lamp_ring(p, x, 10, 7)
    for (a, b), colour in ball(3).items(): p.set(16 + b, 0, 10 + a, {"r": RED, "w": WHITE, "b": BLACK, "l": LIGHT}[colour])
    for y in range(1, 8): p.set(19, y, 10, AIR)
    wall_ball(p, "east", 19, 10, 4, 3)                                  # and one on the wall you see from the door
    N.cabinet(p, "east", 0); N.cabinet(p, "east", 3)
    pc(p, 18, 1, 5, "west"); p.set(18, 1, 15, "minecraft:smoker[facing=west,lit=true]"); p.set(18, 1, 16, "minecraft:water_cauldron[level=2]")
    p.container(18, 1, 4, "supply", BARREL)
    sign(p, 1, 3, 7, "east", ["BARRACKS", "Lights out: 22:00", "(It is always", "22:00.)"], wood="dark_oak")
    sign(p, 1, 3, 13, "east", ["ROTA", "Nights: Okabe", "Gate: everyone", "Kitchen: not Okabe"], wood="dark_oak")
    N.finish(p, 0)
    lift_lamps(p, [(18, 10)])
    marker(p, 15, 14, 1); marker(p, 3, 6, 5)
    return p


# ================================================================ the training hall and armory
def training_hall():
    p = E.shell("gd_armory", 3302, dead=0.0)
    x0, x1, z0, z1, cx, cz = 6, 22, 8, 20, 14, 14
    for x in range(x0, x1 + 1):                                         # a battle court: packed mud, white lines, a ball in the middle, a box for each trainer
        for z in range(z0, z1 + 1):
            line = x in (x0, x1, cx) or z in (z0, z1) or x in (x0 + 3, x1 - 3) and 11 <= z <= 17 or z in (11, 17) and (x <= x0 + 3 or x >= x1 - 3)
            p.set(x, 0, z, WHITE if line else "minecraft:packed_mud")
    rng = random.Random("gd_armory")
    floor_ball(p, rng, cx, cz, 3, bare=0)
    for x, z in ((8, 8), (20, 8), (8, 20), (20, 20)): E.fitting(p, x, z, 10)
    for z in range(cz - 6, cz + 7):                                     # the scoreboard: a lit wall of glass with a ball in it
        for y in range(2, 11):
            frame = z in (cz - 6, cz + 6) or y in (2, 10)
            E.on(p, "east", z, y, 1, (BASALT if z in (cz - 6, cz + 6) else OLD_COPPER) if frame else "minecraft:cyan_stained_glass")
            if not frame: E.on(p, "east", z, y, 0, LIGHT)
        E.on(p, "east", z, 1, 1, STONE)
    glass = {"r": RED_GLASS, "w": WHITE_GLASS, "b": BLACK_GLASS, "l": WHITE_GLASS}
    for (a, b), colour in ball(3).items(): E.on(p, "east", cz + a, 6 + b, 1, glass[colour]); E.on(p, "east", cz + a, 6 + b, 0, STONE if colour == "b" else LIGHT)
    for x in range(8, 21):                                              # the stands along the south side, three rows
        if x == 14: continue
        for k, z in enumerate((25, 26, 27)):
            for y in range(1, k + 1): p.set(x, y, z, TUFF if y == 1 else "minecraft:tuff_bricks")
            p.set(x, k + 1, z, stair("dark_oak", "south"))
    for k, z in enumerate((25, 26, 27)):                                # with an aisle of steps up the middle
        for y in range(1, k + 1): p.set(14, y, z, "minecraft:tuff_bricks")
        p.set(14, k + 1, z, stair("polished_deepslate", "south") if k < 2 else STONE)
    # ---- the armory: a barred cage along the north wall, its door standing open
    for x in range(13, 28):
        for z in range(1, 6):
            if z != 5 and x != 13: continue
            if not is_air(p, x, 1, z): continue
            post = x in (13, 17, 20, 24, 27) and z == 5
            for y in range(1, 6):
                if x in (18, 19) and z == 5 and y <= 3: s_ = AIR
                else: s_ = BASALT if post else OLD_COPPER if y == 5 else BARS
                p.set(x, y, z, s_)
    for n in (2, 3):                                                    # crates and coils on the shelves inside
        for i in E.bay("north", n):
            for y in range(1, 6): E.on(p, "north", i, y, 1, WOOD if y in (1, 3, 5) else p.pick("minecraft:stripped_spruce_wood[axis=x]", VALVE, "minecraft:waxed_exposed_copper", "minecraft:stripped_spruce_wood[axis=y]", AIR))
    p.container(22, 1, 3, "supply", BARREL); p.container(25, 1, 3, "supply", BARREL)
    p.set(23, 1, 3, pot()); p.set(26, 1, 3, TUFF); p.set(26, 2, 3, lantern(False)); p.set(15, 1, 3, "minecraft:smithing_table"); p.set(16, 1, 3, "minecraft:anvil[facing=north]")
    for n in (0, 1):                                                    # kit benches outside it, straw targets in the corner
        for i in E.bay("north", n):
            if i > 11: continue
            E.on(p, "north", i, 1, 1, WOOD); E.on(p, "north", i, 4, 1, GRATE if i % 2 else OLD_COPPER); E.on(p, "north", i, 5, 1, slab_state("polished_deepslate", "top"))
    for x, s_ in ((3, SCREEN), (5, lantern(False)), (9, "minecraft:grindstone[face=floor,facing=north]"), (11, lantern(False))): p.set(x, 2, 1, s_)
    monitor(p, 10, 2, 1, "south")
    for z in (23, 25):
        p.set(3, 1, z, "minecraft:hay_block[axis=y]"); p.set(3, 2, z, "minecraft:target[power=0]")
    E.pipes(p, "west", 0); E.window(p, "west", 3, "yellow"); E.window(p, "south", 0, "yellow"); E.window(p, "south", 3, "yellow")
    for z in (9, 19): banner(p, 1, 7, z, "east")
    sign(p, 1, 3, 9, "east", ["TRAINING HALL", "One on one.", "No items.", "No crying."], wood="dark_oak")
    sign(p, 17, 3, 6, "south", ["ARMORY", "Sign out. Sign in.", "Count them twice.", "-- Quartermaster"], wood="dark_oak")
    E.finish(p, 0)
    lift_lamps(p, [(26, 14)])
    marker(p, 21, 14, 2)                                                # the lieutenant waits in the far trainer's box
    marker(p, 21, 7, 1); marker(p, 9, 22, 5)
    return p


# ================================================================ the command centre
def command_centre():
    p = E.shell("gd_command", 3303, dead=0.0)
    cz = 14
    for x in range(2, 27): p.set(x, 0, cz, "minecraft:red_terracotta" if x % 4 else LIGHT)
    for x in range(3, 26):                                              # the map wall: land and sea in glass, a red light for every laboratory
        for y in range(2, 10):
            frame = x in (3, 25) or y in (2, 9)
            land = math.sin(x * 0.62) + 0.8 * math.sin(y * 1.1 + x * 0.33) + 0.5 * math.cos(x * 0.21 - y) > 0.35
            E.on(p, "north", x, y, 1, (BASALT if x in (3, 25) else OLD_COPPER) if frame else RED_GLASS if (x, y) in ((7, 5), (13, 7), (20, 4)) else "minecraft:green_stained_glass" if land else "minecraft:cyan_stained_glass")
            if not frame: E.on(p, "north", x, y, 0, LIGHT)
        E.on(p, "north", x, 1, 1, STONE)
    desk(p, [(x, 4) for x in range(5, 24) if x not in (10, 18)], screens=[(x, 4) for x in (6, 12, 15, 22)], lamps=[(8, 4), (20, 4)])
    for x in (9, 14, 19): monitor(p, x, 2, 4, "south")
    for x in (6, 9, 12, 14, 15, 19, 22): p.set(x, 1, 5, stair("dark_oak", "south"))
    for x in range(6, 12):                                              # the table: the annex itself in glass, lit from inside
        for z in range(cz - 3, cz + 4):
            rim = x in (6, 11) or z in (cz - 3, cz + 3)
            if rim: p.set(x, 1, z, STONE); continue
            p.set(x, 0, z, LIGHT); p.set(x, 1, z, "minecraft:cyan_stained_glass" if (x + z) % 3 else "minecraft:light_blue_stained_glass")
            if (x, z) in ((8, cz), (9, cz), (8, cz - 1), (9, cz + 1)): p.set(x, 2, z, "minecraft:light_blue_stained_glass" if x == 8 else RED_GLASS)
    p.set(6, 2, cz - 3, lantern(False)); p.set(11, 2, cz + 3, lantern(False))
    E.fitting(p, 8, cz, 10); E.fitting(p, 19, 8, 10); E.fitting(p, 19, 20, 10)
    for x in range(15, 24):                                             # the Head's platform: one step up, a ball in its floor
        for z in range(cz - 4, cz + 5):
            a, b = abs(x - 19), abs(z - cz)
            if max(a, b) == 4:
                if a == b: p.set(x, 1, z, STONE); p.set(x, 2, z, lantern(False))
                else: p.set(x, 1, z, stair("polished_deepslate", "east" if x == 15 else "west" if x == 23 else "south" if z < cz else "north"))
            else: p.set(x, 1, z, "minecraft:polished_blackstone_bricks")
    for (a, b), colour in ball(3).items(): p.set(19 + b, 1, cz + a, {"r": RED, "w": WHITE, "b": BLACK, "l": LIGHT}[colour])
    # ---- the vault's door: a ball you walk through
    door(p, "east", cz, half=2, height=4, pool=NS + ":" + POOLS + "vault", frame="minecraft:polished_blackstone_bricks")
    for y in range(1, 12): p.set(27, y, cz, AIR)
    ball_gate(lambda i, y, s_: p.set(27, y, cz + i, s_), 2, 4, 6, 5)
    # ---- the south wall: server racks, and among them the terminal
    for n in range(4):
        for i in E.bay("south", n):
            for y in range(1, 8):
                E.on(p, "south", i, y, 1, "minecraft:polished_blackstone_bricks" if y in (1, 4) else OLD_COPPER if y == 7 else "minecraft:cyan_stained_glass" if y == 3 else p.pick(bulb(3), bulb(3, False), "minecraft:chiseled_deepslate", "minecraft:polished_blackstone"))
    for x in (12, 16): p.set(x, 1, 26, STONE); p.set(x, 2, 26, SCREEN)
    for x in (13, 15): p.set(x, 1, 26, VALVE)
    p.container(14, 1, 26, "terminal", chest("north"))
    pc(p, 18, 1, 26, "north")
    for side, n in (("west", 0), ("west", 3)): E.window(p, side, n, "red")
    for z in (9, 19): banner(p, 1, 7, z, "east")
    for z in (4, 24): banner(p, 27, 7, z, "west")
    sign(p, 1, 3, 9, "east", ["COMMAND CENTRE", "Head of Security:", "Hale", "Knock. Then wait."], wood="dark_oak")
    sign(p, 1, 3, 19, "east", ["STANDING ORDERS", "1. Hold the vault", "2. Hold the vault", "3. See 1 and 2"], wood="dark_oak")
    E.finish(p, 0)
    lift_lamps(p, [(7, 2), (14, 2), (21, 2), (14, 26), (26, 14)])
    door_clear_inside(p, "east", cz, 2, 4, depth=2)
    marker(p, 21, cz, 3, y=2)
    marker(p, 25, 8, 2); marker(p, 25, 20, 2); marker(p, 4, 22, 4)
    return p


# ================================================================ the vault
def vault():
    p = N.shell("gd_vault", 3401, dead=0.0)
    purple, magenta = "minecraft:purple_concrete", "minecraft:magenta_concrete"
    for x in range(2, 19):
        for z in range(2, 19):
            if x in (2, 18) or z in (2, 18): p.set(x, 0, z, "minecraft:yellow_terracotta" if (x + z) % 4 < 2 else "minecraft:polished_blackstone")
    for x in range(1, 17): p.set(x, 0, 10, LIGHT if x % 4 == 1 else "minecraft:purple_terracotta")
    for side in ("north", "south"):                                     # deposit boxes from floor to ledge, one row of lamps
        for n in range(4):
            for i in N.bay(side, n):
                for y in range(1, 8): N.on(p, side, i, y, 1, TUFF if y == 1 else OLD_COPPER if y == 7 else (bulb(0) if i % 5 == 3 else "minecraft:polished_blackstone_bricks") if y == 4 else "minecraft:waxed_exposed_chiseled_copper" if i % 2 else "minecraft:waxed_weathered_chiseled_copper")
    for y in range(1, 8): p.set(19, y, 10, AIR)
    wall_ball(p, "east", 19, 10, 4, 3)                                  # the ball behind the lockers is a Master Ball
    for (a, b), colour in ball(3).items():
        if colour == "r": p.set(19, 4 + b, 10 + a, magenta if (abs(a), b) == (2, 1) else purple)
    for n in (0, 3): N.window(p, "east", n, "purple")
    for z in (5, 10, 15):                                               # three lockers on plinths, each under its own lamp
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                p.set(15 + dx, 1, z + dz, "minecraft:polished_blackstone_bricks" if dx == 0 or dz == 0 else STONE)
        p.container(15, 2, z, "vault", chest("west"))
        for dz in (-1, 1): p.set(16, 2, z + dz, lantern(False))
        N.lamp_ring(p, 15, z, 7)
    for z in range(1, 20):                                              # the last barrier: bars from floor to beam, its gate open
        for y in range(1, 9):
            post = z in (4, 8, 12, 16)
            if not is_air(p, 9, y, z): continue
            if 9 <= z <= 11 and y <= 4: continue
            if y == 8: continue
            p.set(9, y, z, BASALT if post else OLD_COPPER if y == 7 else BARS)
    for z in (4, 16):                                                   # the clerk's desks this side of it
        for x in (4, 5, 6): p.set(x, 1, z, STONE)
        p.set(5, 1, z + (1 if z == 16 else -1), stair("dark_oak", "south" if z == 16 else "north"))
    monitor(p, 5, 2, 4, "north"); p.set(4, 2, 4, lantern(False)); p.set(5, 2, 16, SCREEN); p.set(6, 2, 16, lantern(False)); p.set(4, 2, 16, "minecraft:potted_fern")
    for n in (0, 3): N.cabinet(p, "west", n)
    for z in (6, 14): banner(p, 1, 6, z, "east")
    sign(p, 1, 3, 7, "east", ["VAULT", "Authorised: Head", "of Security only.", "(Hale is him.)"], wood="dark_oak")
    sign(p, 1, 3, 13, "east", ["Prototype M", "is not a rumour.", "Do not tell", "the Board."], wood="dark_oak")
    N.finish(p, 0)
    lift_lamps(p, [(18, 10)])
    return p


PIECES = {"gate": gatehouse, "hub": atrium, "barracks": barracks, "armory": training_hall, "command": command_centre, "vault": vault}
VIEWS = {
    "gate": {"front": ((16.5, YARD + 3.2, 44), (16, YARD + 5, 20), 75), "air": ((40, YARD + 20, 44), (15, YARD + 2, 14), 60), "yard": ((26, YARD + 2.7, 29), (12, YARD + 4, 14), 90), "inside": ((16.5, YARD + 2.7, 21), (16, YARD + 3.5, 10), 95),
             "pens": ((29, YARD + 2.7, 8.5), (12, YARD + 2, 4), 85), "night": ((16.5, YARD + 3.2, 44), (16, YARD + 5, 20), 75, "night")},
    "hub": {"core": ((16.5, 2.7, 19.5), (16.5, 4, 32), 90), "south": ((16.5, 2.7, 30), (16, 6, 12), 90), "deck": ((3.5, 11.7, 29.5), (18, 5, 12), 90), "west": ((29, 2.7, 16.5), (4, 5, 15), 90), "stairs": ((16.5, 2.7, 10.5), (6, 7, 4), 95)},
    "barracks": {"door": N.VIEW, "back": ((17.5, 2.7, 15.5), (3, 2.5, 5), 95)},
    "armory": {"door": E.DOOR, "stands": ((10.5, 6.4, 24.4), (18, 1, 4), 95), "high": ((3, 8, 25), (20, 1, 8), 85)},
    "command": {"door": E.DOOR, "vault": ((13, 4, 14.5), (27, 5, 14), 80), "map": ((14.5, 3, 11), (14, 5, 1), 95), "high": ((25, 9, 25), (6, 1, 8), 85)},
    "vault": {"door": N.VIEW, "lockers": ((11, 2.7, 13.5), (18, 3, 9), 95)},
}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    for name in argv[1:] or PIECES:
        name, _, only = name.partition(":")
        views = [(label, *view[:3], view[3] if len(view) > 3 else "day") for label, view in VIEWS[name].items() if not only or label == only]
        for f in K.peek(PIECES[name](), out, "gd2_" + name, views, size=(1200, 640)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
