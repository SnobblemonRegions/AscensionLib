"""The nine pieces of the Meridian Research Annex, the small and common laboratory (laboratory_structures.py holds its pools, loot and guards).

The look of the other two: dark deepslate and tuff, copper, amber lamps. What sets it apart is the surge that ended it. Lightning split the dome of its
entrance, lamps are dead, ceilings are down, and every room shows one Pokemon thing from its door: the open ball of the Resonance pod, a Porygon in the
screens, the night shift's Voltorb, what is left of the subject in Cell B.

  hut   23 x 44 x 23   a walled yard round a bunker that is a ball sunk to its band; the ladder shaft
  hub   25 x 13 x 25   reception, under the shaft: halls to the west and east, the core lab to the south
  hall, hall_webbed 11 x 9 x 11 | storage, dorm, server_room, containment 19 x 12 x 19 | core 25 x 16 x 25

Every door is 5 wide and 4 tall. The piece names, and the containers in each piece, are fixed: names are in generated chunks, containers set the loot rates.

Preview: py -3 tools/laboratory_annex.py --peek [out_dir] [piece[:view] ...]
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
import laboratory_halls as E  # noqa: E402  (wall helpers for a room of any size)
import laboratory_rooms as N  # noqa: E402  (bunks)
import laboratory_wings as W  # noqa: E402  (corridor bays)
from laboratory_marks import BLACK, BLACK_GLASS, LIGHT, RED, RED_GLASS, WHITE, WHITE_GLASS, ball, banner, floor_ball, healer, monitor, pc, wall_ball  # noqa: E402
from laboratory_structures import RUBBLE, ROCK, chest, pot  # noqa: E402
from lab_kit import NS, Piece, BARREL, DEAD_LAMP, bulb, candle, chain, door, door_clear_inside, ladder, lantern, lectern, sign, slab_state, stair  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, is_air, masonry, solid, state  # noqa: E402
from laboratory_rooms import CHISELED, GRATE, OLD_GRATE, SCREEN, STONE, TUFF, VALVE, WOOD, WOOD_TOP  # noqa: E402
from laboratory_wings import COPPER, OLD_COPPER, webs  # noqa: E402

YARD, RISE = 20, 24                                  # the yard's floor over the bottom of the shaft; the space kept clear over it (EntranceTidy.java knows RISE)
TILES, DARK, BARS = "minecraft:deepslate_tiles", "minecraft:waxed_weathered_cut_copper", "minecraft:iron_bars"
POOLS = "laboratory/"
ROOM, WIDE = (19, 12, 6), (25, 13, 8)                # width, height, distance between the ribs


# ================================================================ the shell of a room
def shell(name, seed, size, dead=0.25, entrance=True):
    """A square room of three bays a side: basalt ribs, a stepped ceiling with a copper lip, beams, lamps. Use it inside `E.sized(*size)`."""
    w, h, step = size
    p, mid = Piece(name, w, h, w, seed), w // 2
    for x in range(w):
        for z in range(w):
            a, b = min(x, w - 1 - x), min(z, w - 1 - z)
            m, along = min(a, b), z if a <= b else x
            rib, beam = along % step == 0, x % step == 0 or z % step == 0
            for y in range(h):
                if y == 0: s_ = STONE if m <= 1 or beam else TILES
                elif y == h - 1: s_ = STONE if beam else masonry(p)
                elif m == 0: s_ = {1: TUFF, h - 6: "minecraft:tuff_bricks", h - 5: "minecraft:chiseled_tuff_bricks"}.get(y) or masonry(p)
                elif m == 1 and (rib or a == b): s_ = STONE if y == 1 else CHISELED if y == h - 5 else BASALT
                elif y == h - 4 and m == 1 or y == h - 3 and m <= 2: s_ = "minecraft:tuff_bricks" if m < y - h + 5 else OLD_COPPER
                elif y == h - 2 and m <= 3: s_ = "minecraft:tuff_bricks" if m < 3 else (bulb(0) if p.chance(1 - dead) else DEAD_LAMP) if along % step == step // 2 else OLD_COPPER
                elif y == h - 2 and beam: s_ = STONE
                else: s_ = AIR
                p.set(x, y, z, s_)
    for x in (mid - w // 4, mid, mid + w // 4):
        for z in (mid - w // 4, mid, mid + w // 4): p.set(x, h - 1, z, DEAD_LAMP if p.chance(dead) else bulb(0))
    if entrance: door(p, "west", mid, half=2, height=4, enter=True, frame="minecraft:tuff_bricks")
    return p


def finish(p, web, doors=("west",), bare=()):
    """Lamps on the ribs that are still free (not on those at the cells in `bare`), clear doorways, cobwebs."""
    w, mid = p.size[0], p.size[0] // 2
    for i in (E.STEP, 2 * E.STEP):
        for side, (ax, az) in SIDES.items():
            x, z = (i, 2 if az < 0 else w - 3) if az else (2 if ax < 0 else w - 3, i)
            if (x, z) in bare or not all(is_air(p, x, y, z) for y in (4, 5, 6)) or not solid(p, x + ax, 5, z + az): continue
            p.set(x, 5, z, bulb(0)); p.set(x, 6, z, slab_state("tuff_brick")); p.set(x, 4, z, stair("polished_deepslate", side, "top"))
    for side in doors: door_clear_inside(p, side, mid, 2, 4, depth=2)
    webs(p, web)
    return p


def worn(p, colour, bare=0.12):
    """The three colours of a ball after years without a painter; the bare spots show the wall."""
    if colour in "bl": return {"b": BLACK, "l": LIGHT}[colour]
    if p.chance(bare): return OLD_COPPER if colour == "r" else TUFF
    return RED if colour == "r" and p.chance(0.8) else "minecraft:red_terracotta" if colour == "r" else WHITE if p.chance(0.8) else "minecraft:calcite"


def round_ball(p, cx, cz, r, bare=0.14):
    """A worn ball in the floor, its red half to the north."""
    for x in range(cx - r - 1, cx + r + 2):
        for z in range(cz - r - 1, cz + r + 2):
            d = math.hypot(x - cx, z - cz)
            if d > r + 0.4 or not solid(p, x, 0, z): continue
            edge = d > r - 0.6 or abs(z - cz) <= (1 if r > 6 else 0) or d < (3.4 if r > 6 else 1.5)
            p.set(x, 0, z, BLACK if edge else worn(p, "r" if z < cz else "w", bare))


def fallen_in(p, cx, cz, r, height):
    """The ceiling has come down here: rock shows where the panels were, and what fell lies in a heap under the hole, highest against the wall."""
    w, h, d = p.size
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            far = math.hypot(x - cx, z - cz) + p.rng.uniform(-0.35, 0.35)
            if far > r: continue
            for y in range(h - 5, h):
                if y == h - 1 or not is_air(p, x, y, z) and min(x, z, w - 1 - x, d - 1 - z) <= 1: p.set(x, y, z, p.pick(*ROCK))
                elif y == h - 2 and far > r * 0.5: p.set(x, y, z, p.pick(*ROCK))
                elif y > h - 5: p.set(x, y, z, AIR)
            for y in range(1, 1 + max(0, round(height * (1 - far / r) + 0.3))):
                if is_air(p, x, y, z) and state(p, x, y - 1, z) != AIR:
                    p.set(x, y, z, p.pick(*RUBBLE, "minecraft:deepslate_tiles", "minecraft:polished_deepslate", OLD_COPPER))


# ================================================================ the entrance
def hut():
    S, C, D = 23, 11, YARD
    p = Piece("hut", S, D + RISE, S, 4101)
    for x in range(S):
        for z in range(S):
            m = min(x, z, S - 1 - x, S - 1 - z)
            for y in range(D + 1, D + RISE): p.set(x, y, z, AIR)
            rib = m == 0 and (x if z in (0, S - 1) else z) in (0, 4, 8, 14, 18, 22)
            for y in range(0, D): p.set(x, y, z, BASALT if rib else "minecraft:tuff_bricks" if m == 0 and y == D - 1 else masonry(p))
            r = math.hypot(x - C, z - C)
            green = 0.05 + 0.5 * max(0, (r - 9) / 6)
            p.set(x, D, z, TUFF if m == 0 else p.pick("minecraft:mossy_cobblestone", "minecraft:moss_block") if r > 7 and p.chance(green)
                  else p.pick(TILES, TILES, STONE, "minecraft:cobbled_deepslate", "minecraft:cracked_deepslate_tiles") if r > 7 else TILES)
    G.shaft(p, D, C, ("lab_hut_bottom", POOLS + "hub", "lab_hub_top"))
    # ---- the bunker: a ball sunk into the ground to its band. Lightning took a piece out of the north-east of the dome
    YC = 5
    def struck(x, y, z):
        """Above 0 the shell is gone here: a rift that runs from the crown down the north-east side, ragged at its edges."""
        a = math.atan2(-(z - C), x - C) - math.pi / 4
        return 0.16 + 0.10 * (y - 4) - abs(a) * 0.62 + 0.10 * math.sin(2.7 * x + 1.9 * z + 1.3 * y) if y >= 4 else -1
    for x in range(C - 7, C + 8):
        for z in range(C - 7, C + 8):
            flat = math.hypot(x - C, z - C)
            for y in range(1, 13):
                d = flat if y <= YC else math.hypot(flat, y - YC)
                if not 5.45 < d <= 6.45 or struck(x, y, z) > 0: continue
                if y == YC: s_ = BLACK
                elif y > YC: s_ = worn(p, "r", 0.10)
                elif y == 1: s_ = TUFF
                elif min(abs(x - C), abs(z - C)) <= 1 and y in (2, 3) and z <= C: s_ = "minecraft:orange_stained_glass"
                else: s_ = worn(p, "w", 0.22)
                p.set(x, D + y, z, s_)
    for x in range(C - 2, C + 3):                                       # the way in, with the button over it
        for z in range(C + 5, C + 8):
            for y in range(1, 8):
                a, front = abs(x - C), z == C + 6
                if a <= 1 and y <= 3: s_ = AIR
                elif z == C + 7: continue
                elif not front: continue
                elif a == 2: s_ = BASALT if y <= 3 else BLACK if y == YC else WHITE if y == 4 else RED if y == 6 else None
                else: s_ = LIGHT if (a, y) == (0, YC) else BLACK if 4 <= y <= 6 else None
                if s_: p.set(x, D + y, z, s_)
        if abs(x - C) <= 1:
            for z in (C + 4, C + 5, C + 6): p.set(x, D, z, DARK)
    for (x, y, z), _ in K.hovering(p):                                  # blocks at the rift's edge that touch nothing
        if y > D: p.set(x, y, z, AIR)
    for ax, az in ((-1, -1), (1, 1), (-1, 1)):                          # lamps inside, on the band
        x, z = C + 4 * ax, C + 3 * az
        if is_air(p, x, D + 4, z) and solid(p, x + ax, D + 4, z): p.set(x, D + 4, z, bulb(0) if (ax, az) != (-1, 1) else DEAD_LAMP)
    p.set(C, D + 10, C, OLD_COPPER) if is_air(p, C, D + 10, C) and solid(p, C, D + 11, C) else None
    if solid(p, C, D + 10, C): p.set(C, D + 9, C, bulb(0))
    p.set(C - 2, D + 11, C, bulb(0)); p.set(C - 4, D + 9, C - 2, bulb(0))        # two lamps in the dome, so that nothing stands on it at night
    p.set(C - 4, D + 1, C - 1, STONE); p.set(C - 4, D + 1, C, STONE); p.set(C - 4, D + 1, C + 1, STONE)          # the porter's counter along the west side
    monitor(p, C - 4, D + 2, C, "east"); p.set(C - 4, D + 2, C - 1, lantern(False)); p.set(C - 4, D + 2, C + 1, "minecraft:potted_dead_bush")
    for x in range(C + 1, C + 9):                                       # what came off the dome, inside the wall and out of it
        for z in range(C - 8, C):
            r = math.hypot(x - (C + 5), z - (C - 5))
            if r > 3.2 or max(abs(x - C), abs(z - C)) < 4: continue
            for y in range(1, 1 + max(0, round(2.4 - 0.8 * r + p.rng.uniform(-0.3, 0.5)))):
                if is_air(p, x, D + y, z): p.set(x, D + y, z, p.pick(RED, "minecraft:red_terracotta", "minecraft:cobbled_deepslate", TILES, OLD_COPPER, "minecraft:red_terracotta"))
    # ---- the yard's wall: posts, sagging masonry between them, a gate to the south
    for i in range(S):
        for side, x, z in (("n", i, 0), ("s", i, S - 1), ("w", 0, i), ("e", S - 1, i)):
            if side == "s" and C - 3 <= x <= C + 3 or side in "we" and z in (0, S - 1): continue
            post = i in (0, 4, 8, 14, 18, 22)
            h = 4 if post else max(1, min(3, round(2.3 + 1.1 * math.sin(i * 0.8 + {"n": 0.4, "s": 2.2, "w": 1.4, "e": 3.9}[side]))))
            for y in range(1, h + 1): p.set(x, D + y, z, (STONE if y == 1 else CHISELED if y == h else BASALT) if post else TUFF if y == 1 else "minecraft:mossy_cobblestone" if p.chance(0.1) else masonry(p))
            p.set(x, D + h + 1, z, (lantern(False) if i in (4, 18) else slab_state("polished_deepslate")) if post else slab_state("deepslate_tile") if p.chance(0.4) else AIR)
    for sx in (-1, 1):                                                  # two piers with a banner each; the beam between them has lost its middle
        for x in (C + 3 * sx, C + 4 * sx):
            for y in range(1, 7): p.set(x, D + y, S - 2, STONE if y == 1 else OLD_COPPER if y == 6 else CHISELED if y == 4 else BASALT if x == C + 3 * sx else masonry(p))
            for y in range(1, 7): p.set(x, D + y, S - 1, AIR)
        p.set(C + 3 * sx, D + 7, S - 2, bulb(0) if sx < 0 else DEAD_LAMP); p.set(C + 4 * sx, D + 7, S - 2, slab_state("polished_deepslate"))
        p.set(C + 4 * sx, D, S - 1, STONE); p.set(C + 3 * sx, D, S - 1, STONE)
        banner(p, C + 3 * sx, D + 5, S - 1, "south")
    for x in (C - 2, C + 2): p.set(x, D + 6, S - 2, OLD_COPPER)
    p.set(C - 1, D + 6, S - 2, OLD_GRATE)
    sign(p, C - 4, D + 2, S - 1, "south", ["MERIDIAN", "RESEARCH ANNEX", "Closed by order", "of the Director"], wood="dark_oak")
    sign(p, C + 4, D + 2, S - 1, "south", ["DANGER", "High voltage.", "Magnemite nesting", "beyond this gate."], wood="dark_oak")
    for z in range(C + 7, S):                                           # a copper strip from the gate to the door, with lamps let into its edges
        for x in range(C - 2, C + 3): p.set(x, D, z, STONE if abs(x - C) == 2 else DARK)
        if z % 3 == 1:
            for x in (C - 2, C + 2): p.set(x, D, z, bulb(0))
    # ---- the coil in the north-west corner that called the storm: a stone foot, a mast, two hoops, a rod
    mx, mz = 4, 4
    for ax in (-1, 0, 1):
        for az in (-1, 0, 1): p.set(mx + ax, D + 1, mz + az, STONE); p.set(mx + ax, D + 2, mz + az, STONE if ax == az == 0 else slab_state("polished_deepslate"))
    for y in range(2, 14): p.set(mx, D + y, mz, BASALT if y < 5 else VALVE if y in (5, 9, 12) else "minecraft:waxed_oxidized_copper" if y > 9 else OLD_COPPER)
    for y in (9, 12):
        for ax in range(-2, 3):
            for az in range(-2, 3):
                far = max(abs(ax), abs(az))
                if (ax == 0 or az == 0) and far == 1: p.set(mx + ax, D + y, mz + az, GRATE)
                elif far == 2 and abs(ax) + abs(az) < 4 and not (y == 12 and ax >= -1 and az >= -1 and ax + az > 0): p.set(mx + ax, D + y, mz + az, "minecraft:waxed_oxidized_cut_copper" if y == 9 else DARK)
    p.set(mx, D + 14, mz, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for z in range(6, C + 1): p.set(mx, D + 1, z, "minecraft:waxed_exposed_copper" if z % 3 else VALVE)                          # its feed runs to the bunker
    # ---- the transformers against the east wall, stores, a bench
    for z in (12, 15, 18):
        for dx in (0, 1): p.set(19 + dx, D + 1, z, TUFF); p.set(19 + dx, D + 2, z, OLD_COPPER if dx else VALVE); p.set(19 + dx, D + 1, z + 1, TUFF); p.set(19 + dx, D + 2, z + 1, OLD_COPPER)
        p.set(20, D + 3, z, BASALT); p.set(20, D + 4, z, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x, z, h in ((2, 17, 2), (3, 17, 1), (2, 18, 1), (2, 19, 2), (3, 19, 1)):
        for y in range(1, h + 1): p.set(x, D + y, z, "minecraft:stripped_spruce_wood[axis=" + ("y" if (x + y + z) % 2 else "x") + "]")
    p.set(4, D + 1, 19, pot()); p.set(6, D + 1, 19, stair("dark_oak", "south")); p.set(7, D + 1, 19, stair("dark_oak", "south"))
    return p


# ================================================================ reception
def hub():
    w, h, step = WIDE
    with E.sized(*WIDE):
        p, C = shell("hub", 4201, WIDE, entrance=False), w // 2
        round_ball(p, C, C, 8)
        for side, pool, colour in (("west", "halls", "light_blue"), ("east", "halls", "light_blue"), ("south", "core", "red")):
            door(p, side, C, half=2, height=4, pool=NS + ":" + POOLS + pool, frame="minecraft:tuff_bricks")
            ax, az = SIDES[side]
            for k in range(9, 12): p.set(C + ax * k, 0, C + az * k, LIGHT if k == 10 else f"minecraft:{colour}_terracotta")
            for i in range(C - 2, C + 3): E.on(p, side, i, 6, 1, f"minecraft:{colour}_stained_glass"); E.on(p, side, i, 6, 0, LIGHT)
            for i in range(C - 3, C + 4): E.on(p, side, i, 5, 1, OLD_COPPER); E.on(p, side, i, 7, 1, OLD_COPPER)
            for i in (C - 3, C + 3): E.on(p, side, i, 6, 1, OLD_COPPER)
        for x in range(C - 2, C + 3):                                   # the hatch, and the mast that carries the ladder down from it
            for z in range(C - 2, C + 3):
                far = max(abs(x - C), abs(z - C))
                p.set(x, h - 1, z, AIR if far < 2 else BASALT if abs(x - C) == abs(z - C) else OLD_COPPER)
                p.set(x, h - 2, z, AIR if far < 2 else OLD_COPPER)
        p.jigsaw(C, h - 1, C, "up_south", NS + ":lab_hub_top", joint="aligned")
        for y in range(1, h):
            for x in (C - 1, C, C + 1): p.set(x, y, C - 2, (BASALT if x != C else masonry(p)) if y not in (1, 7) else OLD_COPPER if y == 7 else STONE)
            p.set(C, y, C - 1, ladder("south"))
        for a in range(0, 360, 5):                                      # a hoop of lamps round the mast; a third of it is gone
            x, z = round(C + 5 * math.cos(math.radians(a))), round(C + 5 * math.sin(math.radians(a)))
            if 15 < a < 75: continue
            p.set(x, 8, z, bulb(0) if (x + z) % 3 == 0 else OLD_COPPER)
        for x, z in ((C - 5, C), (C, C - 5), (C - 4, C + 3), (C + 3, C - 4)):
            if not is_air(p, x, 8, z):
                for y in range(9, h - 1):
                    if is_air(p, x, y, z): p.set(x, y, z, chain())
        # ---- the counter, under a ball of light on the north wall
        wall_ball(p, "north", 1, C, 5, 3)
        for x in range(C - 5, C + 6):
            for z in (4, 5) if abs(x - C) == 5 else (5,):
                p.set(x, 1, z, STONE if abs(x - C) in (5, 0) else VALVE if x % 2 else OLD_COPPER); p.set(x, 2, z, slab_state("polished_deepslate"))
        for x in (C - 3, C + 3): p.set(x, 2, 5, STONE)
        monitor(p, C - 3, 3, 5, "north"); p.set(C + 3, 3, 5, lantern(False))
        for x in (C - 3, C - 1, C + 3): p.set(x, 1, 3, stair("dark_oak", "north"))
        for x, texts in ((C - 5, ["MERIDIAN", "RESEARCH ANNEX", "Resonance Study", "Level B1"]), (C + 5, ["Visitors sign in.", "Do not feed the", "Magnemite.", ""])):
            p.set(x, 2, 5, STONE); sign(p, x, 2, 6, "south", texts, wood="dark_oak")
        # ---- north-east: the healing station. north-west: the waiting bench
        for z in (3, 5): p.set(w - 3, 1, z, STONE)
        healer(p, w - 3, 1, 4, "west"); pc(p, w - 3, 1, 6, "west"); p.set(w - 3, 2, 3, lantern(False)); p.set(w - 3, 2, 5, "minecraft:potted_dead_bush")
        for z in (3, 4, 5, 6): p.set(2, 1, z, stair("dark_oak", "west"))
        p.set(2, 1, 2, VALVE); p.set(2, 2, 2, "minecraft:potted_dead_bush"); p.set(3, 1, 2, pot())
        E.window(p, "west", 0, "cyan", 3, 7); E.window(p, "north", 0, "cyan", 3, 7); E.window(p, "north", 2, "cyan", 3, 7); E.window(p, "east", 0, "cyan", 3, 7)
        # ---- south-west: lockers and a bench. south-east: the ceiling is down
        E.pipes(p, "west", 2, 8); E.pipes(p, "south", 0, 8)
        fallen_in(p, 21, 21, 5.2, 4.5)
        for x, z in ((4, 19), (5, 19), (6, 19)): p.set(x, 1, z, STONE)
        p.set(4, 2, 19, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=false]"); p.set(5, 2, 19, SCREEN); p.set(6, 2, 19, lantern(False)); p.set(5, 1, 20, stair("dark_oak", "south"))
        p.set(3, 1, 17, "minecraft:cauldron")
        finish(p, 8, ("west", "east", "south"), bare=((step, 2), (2 * step, 2)))
        sign(p, C - 4, 3, w - 3, "north", ["CORE LAB", "Authorised staff", "only", "->"], wood="dark_oak")
        sign(p, C + 4, 3, w - 3, "north", ["NOTICE", "Power is lost.", "All staff leave by", "the shaft. -Dir."], wood="dark_oak")
        for u in (-4, 4): p.set(C + u, 4, w - 3, AIR); p.set(C + u, 5, w - 3, AIR); p.set(C + u, 6, w - 3, AIR); banner(p, C + u, 6, w - 3, "north")
    return p


# ================================================================ the halls
def hall(name, seed, down=False):
    L, H, D, MID = 11, 9, 11, 5
    p = Piece(name, L, H, D, seed)
    for x in range(L):
        rib, end = x % 5 == 0, x in (0, L - 1)
        for z in range(D):
            v = min(z, D - 1 - z)
            for y in range(H):
                reach = (2 if rib else 1) if y < 6 else (2 if y == 6 else 3)
                if y == 0: s_ = STONE if rib or v == MID else bulb(1) if v == 3 and x in (2, 8) else OLD_COPPER if v == 3 else TILES if v > 1 else TUFF
                elif y == H - 1: s_ = STONE if rib else masonry(p)
                elif end and (y > 5 or v < 2): s_ = "minecraft:chiseled_tuff_bricks" if y == 6 else "minecraft:tuff_bricks" if y > 4 else masonry(p) if y > 1 else TUFF
                elif v >= reach: s_ = (bulb(0) if x % 5 in (2, 3) else OLD_COPPER if rib else GRATE) if y == H - 2 and v == MID else AIR
                elif v == reach - 1 and y >= 6: s_ = OLD_COPPER
                elif rib and v == 1: s_ = STONE if y == 1 else CHISELED if y == 5 else BASALT
                else: s_ = TUFF if y == 1 else "minecraft:tuff_bricks" if y >= 5 else masonry(p)
                p.set(x, y, z, s_)
    for n, (north, south) in enumerate(((0, 3), (1, 2))):
        W.bay(p, 5 * n + 1, 0, 1, "north", north, "annex"); W.bay(p, 5 * n + 1, D - 1, -1, "south", south, "annex")
    door(p, "west", MID, half=2, height=4, enter=True, frame="minecraft:tuff_bricks")
    door(p, "east", MID, half=2, height=4, pool=NS + ":" + POOLS + "rooms", frame="minecraft:tuff_bricks")
    if down:                                                            # the vault is down on the north side; the south side is free, under old webs
        for x in range(2, 9):
            for z in range(1, 6):
                far = math.hypot((x - 5) / 3.6, (z - 1) / 4.6) + p.rng.uniform(-0.06, 0.06)
                if far > 1: continue
                for y in range(6, H): p.set(x, y, z, p.pick(*ROCK) if y == H - 1 or far > 0.7 else AIR)
                for y in range(1, 1 + max(0, round(4.4 * (1 - far) + 0.3))):
                    if z > 1 and is_air(p, x, y, z) and state(p, x, y - 1, z) != AIR: p.set(x, y, z, p.pick(*RUBBLE, TILES, OLD_COPPER))
        for x in range(2, 9):                                           # the hollows behind the heap are full of stones too
            for y in range(1, 5):
                if is_air(p, x, y, 1) and not is_air(p, x, y, 2): p.set(x, y, 1, p.pick(*ROCK))
        p.set(3, H - 2, MID, DEAD_LAMP); p.set(8, 0, 3, OLD_COPPER)
        sign(p, 8, 3, D - 2, "north", ["CAUTION", "Ceiling work", "booked for spring.", "(No year given.)"], wood="dark_oak")
        webs(p, 9)
    else:
        floor_ball(p, random.Random(seed), MID, MID, 2)
        sign(p, 8, 3, D - 2, "north", ["ANNEX WING", "Follow the copper.", "Mind the Voltorb.", ""], wood="dark_oak")
        webs(p, 2)
    for side in ("west", "east"): door_clear_inside(p, side, MID, 2, 4, depth=1)
    return p


# ================================================================ the side rooms
def storage():
    with E.sized(*ROOM):
        p, C = shell("storage", 4301, ROOM), 9
        for x in range(1, 17):
            p.set(x, 0, C, LIGHT if x % 5 == 2 else "minecraft:yellow_terracotta")
        def goods(): return p.pick("minecraft:stripped_spruce_wood[axis=y]", "minecraft:stripped_spruce_wood[axis=x]", RED, WHITE, RED, WHITE, pot(), AIR, AIR)
        for z in (4, 14):                                               # two racks of ball crates, three boards high; the end of the southern one has come down
            for x in range(4, 14):
                gone = z == 14 and x > 9
                for y in range(1, 7):
                    if x in (4, 9, 13): s_ = AIR if gone else "minecraft:stripped_dark_oak_log[axis=y]"
                    elif gone: s_ = AIR
                    else: s_ = WOOD_TOP if y in (2, 4, 6) else goods()
                    p.set(x, y, z, s_)
                    if x in (4, 9, 13) or gone: continue
                    if y in (2, 4): p.set(x, y, z + (1 if z == 4 else -1), WOOD_TOP)
                for y in (3, 5):                                        # the second row of crates, on the boards' front half
                    if not gone and x not in (4, 9, 13) and p.chance(0.5): p.set(x, y, z + (1 if z == 4 else -1), goods())
        for x, y, z in ((10, 1, 13), (11, 1, 13), (11, 1, 12), (13, 1, 12), (11, 2, 13), (12, 1, 13)): p.set(x, y, z, p.pick(RED, WHITE, "minecraft:stripped_spruce_wood[axis=x]", "minecraft:stripped_spruce_wood[axis=z]"))
        for x in (11, 12, 13): p.set(x, 1, 14, "minecraft:stripped_dark_oak_log[axis=x]")
        p.set(10, 1, 12, WOOD_TOP.replace("top", "bottom")); p.set(12, 1, 12, WOOD_TOP.replace("top", "bottom"))
        for side in ("north", "south"):                                 # shelves in the wall behind them
            for n in (0, 1, 2):
                for i in E.bay(side, n):
                    for y in range(1, 7): E.on(p, side, i, y, 1, WOOD if y in (3, 6) else p.pick("minecraft:stripped_spruce_wood[axis=y]", "minecraft:hay_block[axis=x]", TUFF, VALVE) if y in (1, 4) else p.pick(AIR, pot(), AIR))
        # ---- the loading bay: a roller door with the ball painted on it, the crates that still hold something
        for z in range(7, 12):
            for y in range(1, 8): p.set(17, y, z, "minecraft:waxed_exposed_cut_copper" if y < 7 else BASALT)
        for (a, b), colour in ball(2).items(): p.set(17, 4 + b, C + a, worn(p, colour, 0))
        for x in (14, 15, 16):
            for z in range(6, 13): p.set(x, 0, z, "minecraft:yellow_terracotta" if (x + z) % 4 < 2 else "minecraft:polished_blackstone")
        p.container(16, 1, 5, "supply", BARREL); p.container(16, 1, 13, "supply", BARREL)
        p.set(17, 1, 4, STONE); p.set(17, 1, 5, STONE); p.set(16, 1, 4, "minecraft:stonecutter[facing=west]"); p.set(16, 1, 14, pot())
        E.window(p, "east", 0, "orange", 2, 6); E.window(p, "east", 2, "orange", 2, 6)
        for x in range(3, 16): p.set(x, 9, C, OLD_COPPER if x % 3 else VALVE)          # a crane rail with a pallet left hanging from it
        for x in (10, 12): p.set(x, 8, C, chain())
        for x in (10, 11, 12): p.set(x, 7, C, "minecraft:stripped_spruce_wood[axis=x]"); p.set(x, 7, C - 1, RED); p.set(x, 7, C + 1, WHITE)
        sign(p, 16, 3, 6, "west", ["STORES", "Poke Balls: 0", "Potions: 0", "Ask Quartermaster"], wood="dark_oak")
        return finish(p, 5)


def dorm():
    with E.sized(*ROOM):
        p, C = shell("dorm", 4302, ROOM), 9
        for z0, inward in ((1, 1), (17, -1)):                           # three timber cabins a side, a bunk in each
            for n, x0 in enumerate((1, 6, 12)):
                x1 = (6, 12, 17)[n]
                for i in range(4):
                    z = z0 + i * inward
                    for x in range(x0, x1 + 1):
                        if x in (6, 12):
                            for y in range(1, 6): p.set(x, y, z, "minecraft:stripped_dark_oak_log[axis=y]" if i == 3 else WOOD if y in (1, 5) else "minecraft:spruce_planks")
                        elif is_air(p, x, 6, z): p.set(x, 6, z, WOOD_TOP)
                    if i == 3:
                        for x in range(x0 + 1, x1): p.set(x, 5, z, "minecraft:stripped_dark_oak_log[axis=x]")
                N.bunk(p, x0 + 1, z0, ("light_blue", "cyan", "blue")[n])
                bx = x1 - 1
                p.set(bx, 1, z0, VALVE); p.set(bx, 2, z0, lantern(False) if (n + z0) % 2 else "minecraft:potted_dead_bush")
                p.set(bx, 1, z0 + 2 * inward, stair("dark_oak", "east"))
                p.set(x0 + 3, 5, z0 + 2 * inward, lantern(True))
        # ---- the night shift's Voltorb: wool, seven blocks across, and it looks at whoever comes in
        cx, cy, cz, r = 14, 4, C, 3
        for x in range(cx - r, cx + r + 1):
            for y in range(cy - r, cy + r + 1):
                for z in range(cz - r, cz + r + 1):
                    if math.dist((x, y, z), (cx, cy, cz)) > 3.45 or not is_air(p, x, y, z): continue
                    p.set(x, y, z, "minecraft:red_wool" if y >= cy else "minecraft:white_wool")
        def face(y, z, colour):                                         # one block of the face, on whatever is foremost there
            x = next(x for x in range(cx - r, cx + 1) if state(p, x, y, z) != AIR)
            p.set(x, y, z, "minecraft:" + colour + "_wool")
        for side in (-1, 1):                                            # its eyes slant down to the middle
            face(cy + 1, cz + side, "black"); face(cy + 1, cz + 2 * side, "white"); face(cy + 2, cz + 2 * side, "white")
        for x in range(4, 10):                                          # a rug in the ball's colours, a low table, cushions
            for z in range(7, 12):
                if (x in (4, 9)) + (z in (7, 11)) < 2: p.set(x, 1, z, "minecraft:" + ("black" if x in (6, 7) else "white" if x < 6 else "red") + "_carpet")
        for x in (6, 7): p.set(x, 1, C, WOOD); p.set(x, 2, C, candle(3) if x == 6 else "minecraft:flower_pot")
        pc(p, 16, 1, 5, "west")
        p.container(16, 1, 13, "supply", BARREL)
        sign(p, 2, 3, 12, "east", ["Lights out 22:00", "", "Leave the Voltorb", "alone. -Night shift"], wood="dark_oak")
        return finish(p, 5)


# Porygon as the screens show it: p pink, b blue, k its eye, . the dark of the screen
PORYGON = ("...ppp.....",
           "..ppkpb....",
           ".bbppp...p.",
           "...ppppppb.",
           "...bbbbbp..",
           "...b...b...")


def server_room():
    with E.sized(*ROOM):
        p, C = shell("server_room", 4303, ROOM), 9
        for x in range(2, 15): p.set(x, 0, C, LIGHT if x % 4 == 2 else DARK)
        for x in (4, 7, 10):                                            # six racks, cables over them
            for zs in ((2, 3, 4, 5), (13, 14, 15, 16)):
                for z in zs:
                    wreck = x == 7 and z in (13, 14)
                    for y in range(1, 7):
                        if wreck and y > 1: s_ = AIR
                        elif y == 1: s_ = "minecraft:polished_blackstone_bricks"
                        elif y == 6: s_ = OLD_COPPER
                        elif z in (zs[0], zs[-1]): s_ = BASALT
                        elif y in (3, 5): s_ = p.pick(bulb(3), bulb(3), bulb(3, False), "minecraft:chiseled_deepslate")
                        elif y == 4: s_ = "minecraft:cyan_stained_glass"
                        else: s_ = "minecraft:polished_blackstone"
                        p.set(x, y, z, s_)
        for x, y, z in ((8, 1, 13), (8, 1, 12), (6, 1, 13), (8, 1, 14)): p.set(x, y, z, p.pick("minecraft:polished_blackstone", "minecraft:chiseled_deepslate", bulb(3, False)))
        for z in (4, 14):
            for x in range(3, 15):
                p.set(x, 8, z, GRATE if p.chance(0.7) else OLD_GRATE)
                if x in (4, 7, 10): p.set(x, 7, z, chain())
                if x % 4 == 1:
                    for y in (9, 10):
                        if is_air(p, x, y, z): p.set(x, y, z, chain())
        # ---- NODE 3: a wall of screens, and what lives in it
        for z in range(3, 16):
            for y in range(1, 9):
                edge = z in (3, 15) or y in (1, 8)
                if edge: p.set(16, y, z, BASALT if z in (3, 15) else OLD_COPPER); p.set(17, y, z, STONE) if y < 8 else None; continue
                pixel = PORYGON[7 - y][z - 4]
                glitch = (y, z) in ((3, 13), (5, 4), (6, 12), (2, 9))
                p.set(16, y, z, "minecraft:" + ("white" if glitch else {"p": "pink", "b": "light_blue", "k": "black", ".": "blue"}[pixel]) + "_stained_glass")
                p.set(17, y, z, LIGHT if pixel != "k" else BLACK)
        for z in range(7, 12): p.set(13, 1, z, STONE if z != C else VALVE)          # the operator's desk
        monitor(p, 13, 2, 8, "west"); p.set(13, 2, 10, SCREEN); p.set(13, 2, 11, lantern(False)); p.set(12, 1, 8, stair("dark_oak", "west")); p.set(12, 1, 10, stair("dark_oak", "west"))
        E.pipes(p, "north", 0, 7); E.pipes(p, "south", 0, 7); E.window(p, "north", 1, "cyan", 2, 6); E.window(p, "south", 1, "cyan", 2, 6); E.pipes(p, "north", 2, 7); E.pipes(p, "south", 2, 7)
        pc(p, 14, 1, 3, "west"); p.container(14, 1, 15, "supply", BARREL)
        sign(p, 2, 3, 12, "east", ["NODE 3", "Data corrupted.", "Something is living", "in the network."], wood="dark_oak")
        return finish(p, 4)


def containment():
    with E.sized(*ROOM):
        p, C = shell("containment", 4304, ROOM), 9
        for cz, broken in ((4, False), (14, True)):                     # two drums from floor to ledge; the southern one is open
            for x in range(8, 15):
                for z in range(cz - 3, cz + 4):
                    d, post = math.hypot(x - 11, z - cz), abs(x - 11) == abs(z - cz)
                    if d > 3.3: continue
                    wall = d > 2.4
                    for y in range(1, 9):
                        if y == 8: s_ = OLD_COPPER if wall or (x + z) % 2 else LIGHT
                        elif y == 1: s_ = OLD_COPPER if wall else LIGHT if (x + z) % 2 else TUFF
                        elif wall:
                            s_ = BASALT if post else VALVE if y == 5 and min(abs(x - 11), abs(z - cz)) == 0 else OLD_COPPER if y in (2, 7) else "minecraft:purple_stained_glass"
                            if broken and not post and z < cz and 2 <= y <= 6: s_ = AIR
                        else: s_ = AIR if broken else "minecraft:water[level=0]"
                        if is_air(p, x, y, z) or not solid(p, x, y, z) or wall is False or y < 8: p.set(x, y, z, s_)
                    if d <= 1.5 and is_air(p, x, 9, z): p.set(x, 9, z, "minecraft:waxed_exposed_copper"); p.set(x, 10, z, "minecraft:waxed_exposed_copper")
        # ---- Cell B's subject, as it lies on the floor: a puddle with a face, and the trail behind it
        def ooze(): return "minecraft:purple_concrete" if p.chance(0.14) else "minecraft:magenta_concrete"
        for x in range(2, 13):
            for z in range(5, 13):
                d = math.hypot((x - 6.5) / 3.6, (z - C) / 3.3) + 0.10 * math.sin(2.2 * math.atan2(z - C, x - 6.5) * 2)
                if d < 1: p.set(x, 0, z, ooze())
        for x, z in ((10, 11), (10, 10), (11, 11), (9, 11), (11, 10)): p.set(x, 0, z, ooze())
        for z in (C - 1, C + 1): p.set(8, 0, z, BLACK)                   # two dots and a smile
        for x, z in ((6, C - 2), (5, C - 1), (5, C), (5, C + 1), (6, C + 2)): p.set(x, 0, z, BLACK)
        # ---- the far wall: the ball, and the specimen locker under it
        wall_ball(p, "east", 17, C, 5, 2)
        for z in (7, 8, 10, 11): p.set(17, 1, z, STONE); p.set(17, 2, z, slab_state("polished_deepslate"))
        p.set(17, 1, C, STONE); p.set(17, 2, C, STONE)
        p.container(16, 1, C, "specimen", chest("west"))
        for z in range(6, 13): p.set(14, 0, z, "minecraft:yellow_terracotta" if z % 2 else "minecraft:polished_blackstone")
        for z in (3, 4): p.set(3, 1, z, STONE)
        monitor(p, 3, 2, 3, "east"); p.set(3, 2, 4, lantern(False)); p.set(4, 1, 3, stair("dark_oak", "east"))
        p.set(2, 1, 15, TUFF); p.set(3, 1, 15, VALVE); p.set(2, 2, 15, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]"); p.set(3, 2, 15, lantern(False))
        E.window(p, "north", 0, "purple", 2, 6); E.window(p, "south", 0, "purple", 2, 6); E.pipes(p, "east", 0, 7); E.pipes(p, "east", 2, 7); E.window(p, "north", 2, "purple", 2, 6); E.window(p, "south", 2, "purple", 2, 6)
        sign(p, 2, 3, 6, "east", ["CELL A", "Subject stable.", "Feed at 08:00.", ""], wood="dark_oak")
        sign(p, 2, 3, 12, "east", ["CELL B", "Subject: unknown.", "It changes shape.", "DO NOT TOUCH."], wood="dark_oak")
        return finish(p, 4)


# ================================================================ the core lab
CORE = (25, 16, 8)


def core():
    w, h, step = CORE
    with E.sized(*CORE):
        p, C = shell("core", 4401, CORE), w // 2
        for x in range(w):                                              # scorch marks out from the pod
            for z in range(w):
                d, a = math.hypot(x - C, z - C), math.atan2(z - C, x - C)
                if not 4.5 < d < 10 or min(x, z, w - 1 - x, w - 1 - z) < 2: continue
                if abs(math.sin(a * 4 + 0.5 * math.sin(d))) < 0.10 + 0.5 / d: p.set(x, 0, z, "minecraft:polished_blackstone")
                elif d > 9: continue
                elif d < 5.7: p.set(x, 0, z, "minecraft:yellow_terracotta" if int((a + math.pi) / (math.pi / 10)) % 2 else "minecraft:polished_blackstone")
        for a, b in ((7, 0), (5, 5), (0, 7), (-5, 5), (-7, 0), (-5, -5), (0, -7), (5, -5)): p.set(C + a, 0, C + b, LIGHT)      # lamps let into the floor round it
        # ---- the Resonance pod: a ball nine wide, standing open; the beam it held still runs between its halves
        lo, hi, r = 4, 8, 4
        for x in range(C - 5, C + 6):
            for z in range(C - 5, C + 6):
                flat = math.hypot(x - C, z - C)
                for y in range(1, 13):
                    dy = y - lo if y <= lo else y - hi if y >= hi else 0
                    d = math.hypot(flat, dy) if y <= lo or y >= hi else 99
                    if flat <= 1.1 and y < 12 and not (y > hi and d > r - 0.6):
                        s_ = LIGHT if y in (1, 3, 9) and flat == 0 else "minecraft:light_blue_stained_glass" if flat > 0 and 2 <= y <= 10 else "minecraft:end_rod[facing=up]" if flat == 0 else OLD_COPPER
                    elif r - 0.55 < d <= r + 0.4: s_ = BLACK if y in (lo, hi) else WHITE if y < lo else RED
                    elif d <= r - 0.55 and y == 1: s_ = OLD_COPPER
                    else: continue
                    p.set(x, y, z, s_)
        for x in (C - 4, C + 4):                                        # its button, on both sides of the lower rim
            p.set(x, lo, C, LIGHT); p.set(x, lo - 1, C, BLACK); p.set(x, lo, C - 1, BLACK); p.set(x, lo, C + 1, BLACK)
        for ax in (-1, 1):                                              # four copper legs hold the upper half
            for az in (-1, 1):
                for y in range(1, 9):
                    p.set(C + 4 * ax, y, C + 4 * az, STONE if y == 1 else VALVE if y == 5 else BASALT if y < 8 else OLD_COPPER)
                p.set(C + 3 * ax, 8, C + 4 * az, OLD_COPPER); p.set(C + 4 * ax, 8, C + 3 * az, OLD_COPPER)
        for y in range(12, h - 1):                                      # the coil over it, up into the roof
            for ax in (-1, 0, 1):
                for az in (-1, 0, 1):
                    if y in (12, 14) or ax == az == 0: p.set(C + ax, y, C + az, OLD_COPPER if ax or az else VALVE)
        # ---- the research terminal: a bank of screens the width of the east wall's middle bay
        for z in range(C - 3, C + 4):
            for y in range(1, 9):
                picture = 3 <= y <= 7
                dead = (y, z) in ((3, C - 3), (7, C + 3), (6, C + 3))
                p.set(23, y, z, "minecraft:tinted_glass" if picture and dead else "minecraft:light_blue_stained_glass" if picture else OLD_COPPER if y in (2, 8) else STONE)
                if picture: p.set(24, y, z, STONE if dead else LIGHT)
        for (a, b), colour in ball(2).items():
            p.set(23, 5 + b, C + a, {"r": RED_GLASS, "w": WHITE_GLASS, "b": BLACK_GLASS, "l": WHITE_GLASS}[colour]); p.set(24, 5 + b, C + a, STONE if colour == "b" else LIGHT)
        for z in range(C - 4, C + 5):
            if abs(z - C) > 1: p.set(20, 1, z, STONE if z % 2 else VALVE)
        monitor(p, 20, 2, C - 3, "west"); monitor(p, 20, 2, C + 3, "west"); p.set(20, 2, C - 4, lantern(False)); p.set(20, 2, C + 4, SCREEN)
        p.set(19, 1, C - 3, stair("dark_oak", "west")); p.set(19, 1, C + 3, stair("dark_oak", "west"))
        for z in (C - 1, C, C + 1): p.set(22, 1, z, STONE)
        p.container(22, 2, C, "terminal", chest("west")); p.set(21, 1, C, stair("polished_deepslate", "east")); p.set(22, 2, C - 1, lectern("west")); p.set(22, 2, C + 1, lantern(False))
        # ---- benches, coils, pipes along the other walls; the north-west ceiling is down
        for side in ("north", "south"): E.window(p, side, 1, "cyan", 3, 8); E.pipes(p, side, 2, 10)
        E.pipes(p, "south", 0, 10); E.window(p, "west", 2, "cyan", 3, 8); E.pipes(p, "east", 0, 10); E.pipes(p, "east", 2, 10)
        for x, z in ((19, 4), (19, 20), (5, 20)):                       # coils like the one in the yard
            for y in range(1, 8): p.set(x, y, z, STONE if y == 1 else BASALT if y < 4 else VALVE if y == 4 else "minecraft:waxed_oxidized_copper")
            for y in (5, 7):
                for ax in (-1, 0, 1):
                    for az in (-1, 0, 1):
                        if ax or az: p.set(x + ax, y, z + az, "minecraft:waxed_oxidized_cut_copper" if y == 5 else OLD_COPPER)
            p.set(x, 8, z, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
        for z0 in (3, 21):
            for x in range(10, 15): p.set(x, 1, z0, STONE if x % 2 else TUFF)
            p.set(10, 2, z0, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]"); p.set(12, 2, z0, SCREEN); p.set(14, 2, z0, lantern(False))
        fallen_in(p, 3, 3, 5.0, 4.5)
        p.container(3, 1, 18, "supply", BARREL)
        finish(p, 8, bare=((22, step), (22, 2 * step)))
        sign(p, 22, 3, step, "west", ["LOG 114", "Surge at 03:12.", "Every Magnemite", "came to us."], wood="dark_oak")
        for z in (step, 2 * step): banner(p, 2, 8, z, "east") if is_air(p, 2, 8, z) and is_air(p, 2, 7, z) else None      # not where the ceiling came down
        return p


PIECES = {"hut": hut, "hub": hub, "hall": lambda: hall("hall", 4501), "hall_webbed": lambda: hall("hall_webbed", 4502, down=True), "storage": storage, "dorm": dorm,
          "server_room": server_room, "containment": containment, "core": core}
DOORWAY, BACK = ((1.4, 2.7, 9.5), (12, 3.6, 9.4), 95), ((16, 4.2, 15.4), (4, 2.4, 5), 95)
VIEWS = {
    "hut": {"front": ((11.5, YARD + 3.2, 34), (11, YARD + 5, 11), 70), "air": ((31, YARD + 17, 33), (10, YARD + 2, 10), 60), "rift": ((27, YARD + 12, -5), (10, YARD + 4, 11), 65),
            "inside": ((11.5, YARD + 2.7, 15.6), (10, YARD + 4.2, 8), 100), "night": ((11.5, YARD + 3.2, 34), (11, YARD + 5, 11), 70, "night")},
    "hub": {"counter": ((12.5, 2.7, 21), (12, 4.6, 2), 90), "ladder": ((12.5, 2.7, 12.5), (12.5, 3.6, 24), 95), "corner": ((3.5, 6.5, 3.5), (15, 1.5, 15), 95), "heal": ((14.5, 2.7, 9), (23, 2, 3), 85)},
    "hall": {"door": ((0.6, 2.7, 5.5), (10, 3, 5.4), 90)}, "hall_webbed": {"door": ((0.6, 2.7, 6.5), (10, 3, 4.5), 90)},
    "storage": {"door": DOORWAY, "back": BACK}, "dorm": {"door": DOORWAY, "back": ((9.5, 5.4, 12), (3, 1.5, 3), 95)}, "server_room": {"door": DOORWAY, "back": BACK},
    "containment": {"door": DOORWAY, "back": BACK, "face": ((13.5, 6.8, 9.5), (5, 0, 9.4), 85)},
    "core": {"door": ((1.4, 2.7, 12.5), (14, 5, 12.4), 92), "terminal": ((17.2, 3.2, 15.5), (23.5, 4.2, 11.5), 95), "high": ((21.5, 9.5, 21.5), (9, 4, 9), 95), "corner": ((20.5, 2.7, 5.5), (4, 5, 17), 95)},
}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    for name in argv[1:] or PIECES:
        name, _, only = name.partition(":")
        views = [(label, *view[:3], view[3] if len(view) > 3 else "day") for label, view in VIEWS[name].items() if not only or label == only]
        for f in K.peek(PIECES[name](), out, "annex_" + name, views, size=(1200, 640)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
