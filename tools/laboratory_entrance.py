"""The Deep Campus's entrance: a ruined station on the surface (25 x 48 x 25) and the ladder shaft under it, in the look of the rooms below.

A domed house stands over the hatch, its north-east quarter fallen in; round it a paved court with a broken wall, a gate in the south, a dish on a mast, a
guard booth and solar panels. The floor of the court is y = SHAFT. The whole space over the court is set to air, so no tree is left hanging there.
What the other pieces rely on: the connector at (12, 0, 12) and the ladder one cell north of the middle.

Preview: py -3 tools/laboratory_entrance.py --peek [out_dir] [view ...]
"""
import math
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from laboratory_structures import comp, lst, pot, s as text  # noqa: E402
from lab_kit import NS, Piece, DEAD_LAMP, bulb, ladder, lantern, sign, slab_state, stair, trapdoor  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, is_air, masonry, solid, state  # noqa: E402
from laboratory_rooms import CHISELED, GRATE, OLD_GRATE, SCREEN, STONE, TUFF, VALVE  # noqa: E402
from laboratory_wings import COPPER, OLD_COPPER  # noqa: E402

SHAFT, SIZE, C, RISE = 24, 25, 12, 24
DARK = "minecraft:waxed_weathered_cut_copper"
RED, BLACK, WHITE = "minecraft:red_concrete", "minecraft:black_concrete", "minecraft:smooth_quartz"
MOSSY = ("minecraft:moss_block", "minecraft:mossy_cobblestone")


def octo(x, z):
    a, b = abs(x - C), abs(z - C)
    return max(a, b, (a + b) / 1.42)


def fallen(x, z):
    """How far a spot lies inside the quarter that came down (north-east); above 0 it is gone."""
    a = math.atan2(-(z - C), x - C)
    return 0.62 - abs(a - math.pi / 4) + 0.10 * math.sin(3.1 * x + 1.7 * z)


def ground(p):
    D = SHAFT
    for x in range(SIZE):
        for z in range(SIZE):
            m = min(x, z, SIZE - 1 - x, SIZE - 1 - z)
            rib = m == 0 and (x if z in (0, SIZE - 1) else z) % 6 == 0
            for y in range(D - 8, D): p.set(x, y, z, BASALT if rib else "minecraft:tuff_bricks" if m == 0 and y == D - 1 else masonry(p))
            r = octo(x, z)
            if r < 6.5: s_ = STONE if x % 3 == 0 or z % 3 == 0 else "minecraft:deepslate_tiles"
            elif r < 7.6: s_ = "minecraft:tuff_bricks"
            else:
                green = 0.10 + 0.55 * max(0, (r - 9) / 6)
                s_ = p.pick(*MOSSY) if p.chance(green) else p.pick("minecraft:deepslate_tiles", "minecraft:deepslate_tiles", STONE, "minecraft:cobbled_deepslate", TUFF, "minecraft:cracked_deepslate_tiles")
            p.set(x, D, z, s_)
    for z in range(18, SIZE):                                       # the way in from the gate: a copper strip with lamps let into its edges
        for x in range(10, 15): p.set(x, D, z, STONE if x in (10, 14) else DARK)
        if z % 3 == 1:
            for x in (10, 14): p.set(x, D, z, bulb(0) if p.chance(0.8) else DEAD_LAMP)


def shaft(p):
    D = SHAFT
    for y in range(0, D + 1):
        for x in range(C - 2, C + 3):
            for z in range(C - 2, C + 3):
                a, b = abs(x - C), abs(z - C)
                if max(a, b) < 2: s_ = AIR
                elif a == b: s_ = BASALT
                elif y % 6 == 3 and b == 0: s_ = bulb(0)            # a pair of lamps every six blocks, in the wall and out of the climber's way
                elif y % 6 == 0: s_ = OLD_COPPER
                else: s_ = masonry(p)
                p.set(x, y, z, s_)
        p.set(C, y, C - 1, ladder("south"))
    for x in range(C - 2, C + 3):                                   # the rim: copper, a guard rail on three sides, the way off the ladder to the north
        for z in range(C - 2, C + 3):
            a, b = abs(x - C), abs(z - C)
            if max(a, b) != 2: continue
            p.set(x, D, z, STONE if a == b else DARK)
            if a == b: p.set(x, D + 1, z, GRATE)
            elif z == C - 2 and a == 0: continue
            else:
                side = "east" if x == C - 2 else "west" if x == C + 2 else "south" if z == C - 2 else "north"      # where the hatch lies
                p.set(x, D + 1, z, trapdoor("waxed_copper", OPP[side], "bottom", True))
    p.jigsaw(C, 0, C, "down_south", NS + ":cx_shaft", NS + ":laboratory_complex/concourse", NS + ":cx_top", joint="aligned")


def house(p):
    D = SHAFT
    ring = {(x, z) for x in range(SIZE) for z in range(SIZE) if 6.0 <= octo(x, z) < 7.0}
    for x, z in sorted(ring):
        a, b = abs(x - C), abs(z - C)
        door = z > C and a <= 1
        rib = a == 3 and b == 6 or b == 3 and a == 6
        gone = fallen(x, z)
        top = 6 if gone <= 0 else max(1, round(3.6 - 6 * gone))
        for y in range(1, top + 1):
            if door and y <= 4: s_ = AIR
            elif rib or door and False: s_ = BASALT if y > 1 else STONE
            elif y == 1: s_ = TUFF
            elif y == 6: s_ = OLD_COPPER
            elif y == 5: s_ = "minecraft:chiseled_tuff_bricks"
            elif min(a, b) <= 1 and y in (2, 3, 4) and not door: s_ = "minecraft:cyan_stained_glass"
            else: s_ = masonry(p)
            p.set(x, D + y, z, s_)
    for x in range(C - 7, C + 8):                                   # the dome: copper courses stepping in, darker toward the eaves, basalt ribs under them
        for z in range(C - 7, C + 8):
            r = octo(x, z)
            for y, r0, r1 in ((7, 5.0, 7.6), (8, 4.0, 6.0), (9, 3.0, 5.0), (10, 1.6, 4.0), (11, 0, 2.4)):
                if not r0 <= r < r1 or fallen(x, z) > -0.04 * (11 - y): continue
                rib = min(abs(x - C), abs(z - C)) == 0
                p.set(x, D + y, z, COPPER if rib else "minecraft:waxed_oxidized_cut_copper" if y == 7 else DARK if y in (8, 9) else OLD_COPPER)
    if state(p, C, D + 11, C) != AIR and solid(p, C, D + 11, C):
        p.set(C, D + 10, C, OLD_COPPER)
        p.set(C, D + 9, C, bulb(0))
        for ax, az in SIDES.values(): p.set(C + ax, D + 9, C + az, OLD_GRATE if fallen(C + ax, C + az) > 0 else bulb(0)); p.set(C + ax, D + 10, C + az, OLD_COPPER)
        p.set(C, D + 12, C, VALVE); p.set(C, D + 13, C, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x in range(C + 1, C + 8):                                   # what came down lies where it fell: a heap against the broken wall, thinning toward the hatch
        for z in range(C - 7, C):
            d = math.hypot(x - (C + 5), z - (C - 5))
            if d > 3.9 or max(abs(x - C), abs(z - C)) < 4: continue
            h = max(0, round(2.7 - 0.75 * d + p.rng.uniform(-0.4, 0.5)))
            for y in range(1, h + 1):
                if is_air(p, x, D + y, z): p.set(x, D + y, z, p.pick("minecraft:waxed_oxidized_cut_copper", DARK, "minecraft:cobbled_deepslate", "minecraft:deepslate_tiles", "minecraft:mossy_cobblestone") if y < h or p.chance(0.6) else slab_state("cobbled_deepslate"))
    for x in (C - 4, C - 3, C - 2):                                 # the porter's desk in the north-west, facing the hatch
        p.set(x, D + 1, C - 4, STONE)
    p.set(C - 3, D + 2, C - 4, SCREEN); p.set(C - 4, D + 2, C - 4, lantern(False)); p.set(C - 3, D + 1, C - 5, stair("dark_oak", "north"))
    for sx, sz in ((-1, 1), (1, 1), (-1, -1)):                      # lamps on the ribs, inside
        for x, z, side in ((C + 5 * sx, C + 3 * sz, "east" if sx > 0 else "west"),):
            if solid(p, x + sx, D + 4, z) and is_air(p, x, D + 4, z):
                p.set(x, D + 4, z, bulb(0)); p.set(x, D + 5, z, slab_state("tuff_brick")); p.set(x, D + 3, z, stair("polished_deepslate", side, "top"))
    for x in (C - 2, C + 2):                                        # the doorway: basalt jambs, a copper hood, a lamp either side
        for y in range(1, 6): p.set(x, D + y, C + 7, BASALT if y < 4 else bulb(0) if y == 4 else OLD_COPPER)
    for x in (C - 1, C, C + 1): p.set(x, D + 5, C + 7, OLD_COPPER)
    for x in range(C - 1, C + 2): p.set(x, D, C + 7, DARK); p.set(x, D, C + 6, DARK)


def court(p):
    D, E = SHAFT, SIZE - 1
    for i in range(SIZE):                                           # the wall: tall at its posts, worn down in smooth sags between them
        for side, x, z in (("n", i, 0), ("s", i, E), ("w", 0, i), ("e", E, i)):
            if side == "s" and 8 <= x <= 16: continue
            if side in "we" and z in (0, E): continue
            worn = 2.4 + 1.5 * math.sin(i * 0.55 + {"n": 0.4, "s": 2.2, "w": 1.1, "e": 3.6}[side])
            post = i % 6 == 0
            h = max(1, min(5, round(worn + (1.6 if post else 0))))
            if x in (0, E) and z in (0, E): h = 5 if (x, z) != (E, 0) else 2
            for y in range(1, h + 1):
                p.set(x, D + y, z, (STONE if y == 1 else CHISELED if y == h else BASALT) if post else TUFF if y == 1 else "minecraft:mossy_cobblestone" if p.chance(0.12) else masonry(p))
            if i % 12 == 6: p.set(x, D + h + 1, z, lantern(False))           # a lamp on every other post
            elif not post and p.chance(0.45): p.set(x, D + h + 1, z, slab_state("cobbled_deepslate" if p.chance(0.5) else "deepslate_tile"))
    for sx in (-1, 1):                                              # the gate: two piers, a copper beam that has lost its middle
        for x in (C + 3 * sx, C + 4 * sx):
            for y in range(1, 8): p.set(x, D + y, 23, STONE if y == 1 else OLD_COPPER if y == 7 else CHISELED if y == 5 else masonry(p) if x == C + 4 * sx else BASALT)
        p.set(C + 3 * sx, D + 8, 23, bulb(0) if sx < 0 else DEAD_LAMP); p.set(C + 4 * sx, D + 8, 23, slab_state("polished_deepslate"))
    for x in (10, 11, 14): p.set(x, D + 7, 23, OLD_COPPER)
    sign(p, 9, D + 3, 24, "south", ["MERIDIAN", "Pok\u00e9mon", "Laboratory", "AUTHORISED ONLY"], wood="dark_oak")
    sign(p, 15, D + 3, 24, "south", ["CLOSED", "Trainers keep out", "pending review.", "-- The Board"], wood="dark_oak")
    mx, mz, my = 5, 5, 13                                           # the dish: a stone foot, a copper mast, a bowl nine wide tipped toward the south-east sky
    for ax in (-1, 0, 1):
        for az in (-1, 0, 1): p.set(mx + ax, D + 1, mz + az, STONE if ax == 0 or az == 0 else slab_state("polished_deepslate"))
    for ax, az in SIDES.values(): p.set(mx + ax, D + 2, mz + az, stair("polished_deepslate", {(1, 0): "west", (-1, 0): "east", (0, 1): "north", (0, -1): "south"}[(ax, az)]))
    for y in range(2, my): p.set(mx, D + y, mz, VALVE if y == 7 else GRATE if y in (6, 8) else BASALT if y < 6 else OLD_COPPER)
    n = math.sqrt(0.6 ** 2 * 2 + 0.75 ** 2); d = (0.6 / n, 0.75 / n, 0.6 / n)
    for x in range(0, 13):
        for y in range(my - 6, my + 8):
            for z in range(0, 13):
                v = (x - mx, y - my, z - mz); along = sum(i * k for i, k in zip(v, d)); r = math.sqrt(max(0, sum(i * i for i in v) - along * along))
                if r <= 4.6 and abs(along - r * r / 8.5) < 0.62 and not (r > 3.4 and x > mx + 1 and z < mz - 1):      # a bite out of the rim
                    p.set(x, D + y, z, OLD_COPPER if r > 3.9 else DARK if r < 1.2 else "minecraft:waxed_oxidized_cut_copper")
    for (x, y, z), s_ in K.hovering(p):                             # rim blocks that would touch the bowl only at a corner
        if y > D + 6 and s_ == OLD_COPPER: p.set(x, y, z, AIR)
    at, k = (mx, my, mz), 0.0                                       # the feed horn on its stalk, one step at a time so that every block touches the last
    while k < 4.0:
        k += 0.1
        to = tuple(round(c + k * i) for c, i in zip((mx, my, mz), d))
        for axis in range(3):
            if to[axis] != at[axis]:
                at = tuple(to[n_] if n_ == axis else at[n_] for n_ in range(3))
                if k > 0.8: p.set(at[0], D + at[1], at[2], GRATE)
    p.set(at[0], D + at[1], at[2], bulb(0))
    for x in range(18, 23):                                         # the guard booth by the gate
        for z in range(18, 22):
            wall = x in (18, 22) or z in (18, 21)
            post = x in (18, 22) and z in (18, 21)
            p.set(x, D, z, STONE)
            for y in range(1, 5):
                if not wall: s_ = AIR
                elif x == 18 and z == 20 and y <= 2: s_ = AIR
                elif post: s_ = BASALT
                else: s_ = TUFF if y == 1 else "minecraft:orange_stained_glass" if y in (2, 3) and x != 22 else masonry(p)
                p.set(x, D + y, z, s_)
            p.set(x, D + 5, z, bulb(0) if (x, z) == (20, 19) else OLD_COPPER if wall else DARK)
    p.set(21, D + 1, 19, STONE); p.set(21, D + 2, 19, SCREEN); p.set(21, D + 1, 20, stair("dark_oak", "south"))
    for z, n in ((16, 5), (20, 5)):                                 # two rows of solar panels on copper stands
        for x in range(2, 2 + n):
            p.set(x, D + 1, z, OLD_COPPER if x % 2 else VALVE)
            if (x, z) != (4, 20): p.set(x, D + 2, z, "minecraft:daylight_detector[inverted=false,power=0]")
    for x, z, h in ((21, 4, 2), (22, 4, 1), (21, 5, 1), (22, 5, 2), (20, 4, 1)):       # a pallet of crates nobody came for
        for y in range(1, h + 1): p.set(x, D + y, z, "minecraft:stripped_spruce_wood[axis=y]" if (x + y) % 2 else "minecraft:stripped_spruce_wood[axis=x]")
    p.set(20, D + 1, 5, pot())
    for x in range(1, E):                                           # what grows back, thicker toward the wall
        for z in range(1, E):
            if octo(x, z) < 8.2 or 9 <= x <= 15 and z > C or not is_air(p, x, D + 1, z): continue
            if state(p, x, D, z) in ("minecraft:moss_block",): p.set(x, D + 1, z, p.pick("minecraft:fern", "minecraft:short_grass", "minecraft:short_grass", "minecraft:azalea", "minecraft:moss_carpet", "minecraft:flowering_azalea"))
            elif p.chance(0.08): p.set(x, D + 1, z, "minecraft:moss_carpet")


def banner(p, x, y, z, facing):
    """A white wall banner with a Poke Ball on it."""
    layers = (("red", "half_horizontal"), ("black", "stripe_middle"), ("white", "circle"), ("black", "border"))
    p.set(x, y, z, "minecraft:white_wall_banner[facing=" + facing + "]",
          {"id": text("minecraft:banner"), "patterns": lst(10, [comp({"color": text(colour), "pattern": text("minecraft:" + shape)}) for colour, shape in layers])})


def machine(p, x, y, z, front, state):
    """A Cobblemon machine; its `facing` is the side its back is on. The natural ones, as in Cobblemon's villages, do not
    drop themselves when mined, only a few iron ingots."""
    p.set(x, y, z, "cobblemon:" + state.replace("[", "[facing=" + OPP[front] + ",", 1))


def marks(p):
    """What says that this was a Pokemon laboratory. It only repaints or adds to the finished building and has its own dice, so nothing else moves.
    The roof is the upper half of a Poke Ball, its paint flaking off the copper, with the button over the door."""
    D, rng = SHAFT, random.Random(1102)
    worn = lambda x, y, z: math.sin(x * 0.9 + y * 1.3) + math.sin(z * 0.8 - y * 0.7 + 1.1) + rng.uniform(-0.35, 0.35)
    for x in range(C - 7, C + 8):
        for z in range(C - 7, C + 8):
            for y in range(5, 12):
                was = state(p, x, D + y, z)
                if octo(x, z) >= {8: 6.0, 9: 5.0, 10: 4.0, 11: 2.4}.get(y, 7.6): continue      # the dome's own steps, not the dish beside it
                if y >= 7 and "copper" not in was or y < 7 and not 6.0 <= octo(x, z) < 7.0 or was == AIR or was == BASALT and y < 7: continue
                if "bulb" in was or "grate" in was or y >= 9 and octo(x, z) < 1.6 and y < 11: continue      # the lamps under the crown
                if y > 7:
                    flake = worn(x, y, z)
                    if flake < 1.0: p.set(x, D + y, z, RED if flake < 0.45 else "minecraft:red_terracotta")
                elif y == 7: p.set(x, D + y, z, BLACK)
                elif y < 7: p.set(x, D + y, z, WHITE if rng.random() < 0.8 else "minecraft:calcite")
    for x in (C - 1, C, C + 1):                                 # the button, over the door
        for y in (6, 7, 8): p.set(x, D + y, C + 7, "minecraft:sea_lantern" if (x, y) == (C, 7) else BLACK)
    for x in range(C - 6, C + 7):                                   # the floor of the house: a ball whose button is the hatch
        for z in range(C - 6, C + 7):
            a, b = abs(x - C), abs(z - C)
            if octo(x, z) >= 6.0 or max(a, b) <= 2 or rng.random() < 0.07: continue
            p.set(x, D, z, BLACK if max(a, b) == 3 or b <= 1 else RED if z < C else WHITE)
    machine(p, C - 5, D + 1, C + 2, "east", "healing_machine[charge=0,natural=true]")
    for part, y in (("bottom", 1), ("top", 2)): machine(p, C - 5, D + y, C - 2, "east", "pc[natural=true,on=false,part=" + part + "]")
    p.set(C + 5, D + 1, C + 2, STONE)
    machine(p, C + 5, D + 2, C + 2, "west", "damaged_monitor[screen=glitching]")
    for x in (C - 4, C + 4): banner(p, x, D + 5, 24, "south")


def pavilion():
    p = Piece("cx_pavilion", SIZE, SHAFT + RISE, SIZE, 1101)
    for x in range(SIZE):
        for z in range(SIZE):
            for y in range(SHAFT + 1, SHAFT + RISE): p.set(x, y, z, AIR)
    ground(p)
    house(p)
    shaft(p)
    court(p)
    marks(p)
    return p


VIEWS = {"gate": ((12.5, SHAFT + 3.2, 35), (12, SHAFT + 6, 12), 78), "air": ((33, SHAFT + 19, 34), (11, SHAFT + 3, 11), 62), "back": ((31, SHAFT + 13, -7), (12, SHAFT + 4, 12), 66),
         "inside": ((12.5, SHAFT + 2.7, 16.8), (12.5, SHAFT + 3.2, 8), 95), "court": ((22.5, SHAFT + 2.7, 15.5), (8, SHAFT + 8, 5), 95), "west": ((-12, SHAFT + 9, 27), (9, SHAFT + 7, 9), 70), "down": ((13.5, SHAFT + 2.7, 14.5), (12.3, SHAFT - 6, 11.6), 85)}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    p = pavilion()
    for f in K.peek(p, out, "new_entrance", [(name + ("_night" if when else ""), *VIEWS[name], when or "day") for name, _, when in (a.partition(":") for a in argv[1:] or VIEWS)], size=(1500, 800)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
