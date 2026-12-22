"""The Deep Campus wings between the hub and the rooms: the corridor (cx_spine, three states) and the transfer hall (cx_junction), in the look of
laboratory_reactor.py and laboratory_hub.py.

What other pieces rely on: a corridor is entered from the west and leaves east, 7 wide and 5 tall, with the floor at y=0 (the reactor lies directly below
the first corridor blocks, so nothing may go lower). The transfer hall stays 23 x 21 with its doors in the middle of each side: a 21-wide side room hangs
entirely inside its length.

Preview: py -3 tools/laboratory_wings.py --peek [out_dir] [view ...]
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from lab_kit import (Piece, NS, DEAD_LAMP, ROCK, RUBBLE, bulb, chain, door, door_clear_inside, lantern, lectern, sign, slab_state, stair, trapdoor)  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, is_air, masonry, railing, solid, state  # noqa: E402

POOL = NS + ":laboratory_complex/"
COPPER, OLD_COPPER = "minecraft:waxed_cut_copper", "minecraft:waxed_exposed_cut_copper"


def berries(p, x, y, z, n):
    """Glow berries hanging down from cell y, at most n long."""
    for i in range(n):
        if not is_air(p, x, y - i, z): return
        lit = "true" if i % 2 or p.chance(0.3) else "false"
        last = i == n - 1 or not is_air(p, x, y - i - 1, z)
        p.set(x, y - i, z, f"minecraft:cave_vines[age=25,berries={lit}]" if last else f"minecraft:cave_vines_plant[berries={lit}]")
        if last: return


# ================================================================ the corridor
L, SH, D = 21, 11, 13                              # length (west to east), height, width
MID = D // 2


def vault(y, rib):
    """How far the solid reaches in from each side wall at this height."""
    t = {7: 1, 8: 2, 9: 3}.get(y, 1)
    if y >= 10: return MID + 1
    return t + (1 if y < 7 else 2) if rib else t


def spine(name, seed, mood):
    """`mood`: clean, collapsed (part of the vault is down, passable on the south side) or flooded (standing water in a sunken floor, growth, dead lamps)."""
    p = Piece(name, L, SH, D, seed)
    for x in range(L):
        rib = x % 5 == 0
        for z in range(D):
            v = min(z, D - 1 - z)
            for y in range(SH):
                if y == 0:
                    if rib: s_ = "minecraft:polished_deepslate"
                    elif v == 3: s_ = bulb(1) if x % 5 in (2, 3) and x % 2 == 0 else OLD_COPPER
                    elif v == MID: s_ = "minecraft:chiseled_deepslate" if x % 5 == 2 else "minecraft:polished_deepslate"
                    elif v > 3: s_ = "minecraft:deepslate_tiles" if (x + z) % 2 else "minecraft:polished_deepslate"
                    else: s_ = "minecraft:polished_tuff" if v < 2 else "minecraft:deepslate_tiles"
                elif x in (0, L - 1) and (y > 6 or v < 2): s_ = "minecraft:chiseled_tuff_bricks" if y == 7 else "minecraft:tuff_bricks" if y > 5 else masonry(p) if y > 1 else "minecraft:polished_tuff"   # closed above the door: a plug is only seven tall
                elif v >= vault(y, rib) or (y == 9 and v >= MID - 1): s_ = AIR
                elif rib:
                    if y >= 7: s_ = "minecraft:waxed_exposed_cut_copper" if v == vault(y, rib) - 1 else "minecraft:tuff_bricks"
                    else: s_ = "minecraft:polished_deepslate" if y == 1 else "minecraft:chiseled_tuff" if y == 6 else BASALT
                elif y == SH - 1: s_ = "minecraft:sea_lantern" if v >= MID - 1 and x % 5 in (2, 3) else masonry(p)
                elif y == 1: s_ = "minecraft:polished_tuff"
                elif y == 6: s_ = "minecraft:tuff_bricks"
                elif y == 7: s_ = "minecraft:chiseled_tuff_bricks"
                else: s_ = masonry(p)
                p.set(x, y, z, s_)
        if x in (0, L - 1): continue
        for z in range(MID - 1, MID + 2):                          # the light trough: lamps between copper grates, a solid boss where a rib crosses
            p.set(x, SH - 2, z, bulb(0) if mood != "flooded" else p.pick(bulb(0), bulb(2), DEAD_LAMP)) if z == MID and x % 5 in (2, 3) else p.set(x, SH - 2, z, "minecraft:waxed_exposed_cut_copper" if rib else "minecraft:waxed_copper_grate" if p.chance(0.7) else "minecraft:waxed_exposed_copper_grate")
    for x in range(1, L - 1):                                      # two service pipes along the shoulders of the vault, collared at each rib
        for z in (1, D - 2):
            if is_air(p, x, 7, z): p.set(x, 7, z, "minecraft:waxed_copper_block" if (x // 5 + z) % 3 else "minecraft:waxed_exposed_copper")
    lamps = 0
    for n in range(4):
        for side, z, inward in (("north", 0, 1), ("south", D - 1, -1)):
            bay(p, 5 * n + 1, z, inward, side, (n + (0 if side == "north" else 2)) % 4, mood)
    for x in (5, 10, 15):                                          # a lamp on every rib
        for z, face in ((2, "north"), (D - 3, "south")):
            lamps += 1
            dead = mood == "flooded" and lamps % 3 == 0 or mood == "collapsed" and x == 10
            p.set(x, 5, z, DEAD_LAMP if dead else bulb(0)); p.set(x, 6, z, slab_state("tuff_brick")); p.set(x, 4, z, stair("polished_deepslate", face, "top"))
    door(p, "west", MID, half=3, height=5, enter=True, frame="minecraft:tuff_bricks")
    door(p, "east", MID, half=3, height=5, pool=POOL + "junction", frame="minecraft:tuff_bricks")
    if mood == "collapsed": collapse(p)
    if mood == "flooded": flood(p)
    door_clear_inside(p, "west", MID, 3, 5, depth=2); door_clear_inside(p, "east", MID, 3, 5, depth=2)
    return p


def bay(p, x0, z, inward, side, kind, mood):
    """One four-wide bay of the corridor wall between two ribs. The cell in front of the wall is free: the ribs stand one block proud."""
    f = z + inward
    if kind == 0:                                                  # a window on the coolant main: cyan glass over light
        for i in range(4):
            for y in (2, 3, 4, 5):
                if i in (1, 2) and y in (3, 4): p.set(x0 + i, y, z, "minecraft:sea_lantern"); p.set(x0 + i, y, f, "minecraft:cyan_stained_glass")
                else: p.set(x0 + i, y, f, OLD_COPPER if y in (2, 5) else "minecraft:chiseled_tuff")
            p.set(x0 + i, 1, f, "minecraft:polished_deepslate")
    elif kind == 1:                                                # pipes: two mains with a valve
        for i in range(4):
            p.set(x0 + i, 2, f, "minecraft:waxed_weathered_copper"); p.set(x0 + i, 4, f, "minecraft:waxed_exposed_copper")
        p.set(x0 + 1, 3, f, "minecraft:waxed_chiseled_copper"); p.set(x0 + 1, 1, f, "minecraft:waxed_weathered_copper")
        p.set(x0 + 3, 5, f, "minecraft:waxed_exposed_copper"); p.set(x0 + 3, 6, f, "minecraft:waxed_exposed_copper")
    elif kind == 2:                                                # a bench under a notice
        for i in range(4): p.set(x0 + i, 5, f, slab_state("polished_deepslate", "top"))
        for i in (1, 2): p.set(x0 + i, 1, f, stair("dark_oak", side))
        p.set(x0, 1, f, "minecraft:waxed_chiseled_copper"); p.set(x0, 2, f, lantern(False))
        if mood == "clean" and side == "south": sign(p, x0 + 2, 3, f, OPP[side], ["TRANSFER HALL", "straight ahead.", "Please keep to", "the right."], wood="dark_oak")
        if mood == "collapsed": sign(p, x0 + 2, 3, f, OPP[side], ["CAUTION", "Ceiling work in", "progress.", "(Since 2019.)"], wood="dark_oak")
        if mood == "flooded": sign(p, x0 + 2, 3, f, OPP[side], ["WET FLOOR", "Pump 2 offline.", "Pump 1 too.", ""], wood="dark_oak")
    else:                                                          # a sealed service hatch between vents
        for i in range(4):
            for y in (1, 2, 3, 4):
                p.set(x0 + i, y, f, "minecraft:waxed_chiseled_copper" if i in (1, 2) and y == 3 else COPPER if i in (1, 2) else "minecraft:polished_deepslate" if y != 3 else "minecraft:waxed_exposed_copper_grate")
            p.set(x0 + i, 5, f, "minecraft:chiseled_tuff_bricks")


def collapse(p):
    def bump(x, z): return math.sin(x * 1.9 + z) * 0.6 + math.sin(z * 1.4 - x) * 0.4
    for x in range(6, 16):                                         # the hole in the vault: rock, lit by what grows in it
        for z in range(1, D - 3):
            d = math.hypot((x - 10.5) / 5, (z - 4) / 4.4) + bump(x, z) * 0.1
            if d > 1: continue
            for y in range(7, SH): p.set(x, y, z, p.pick(*ROCK) if y == SH - 1 or y == SH - 2 and d > 0.55 or z < 3 and y > 7 else AIR)
    for x in range(5, 17):                                         # what fell: high against the north wall, open along the south
        for z in range(1, 8):
            d = math.hypot((x - 10.5) / 6, (z - 1) / 6.2)
            for y in range(1, 1 + max(0, int(round((1 - d) * 5.4 + bump(x, z) * 0.7)))):
                if is_air(p, x, y, z) and state(p, x, y - 1, z) != AIR:
                    p.set(x, y, z, p.pick(*RUBBLE, *ROCK, "minecraft:deepslate_tiles", "minecraft:polished_deepslate", OLD_COPPER))
    for i in range(6):                                             # a rib's beam lies down the slope
        y = max(1, 5 - i)
        if not is_air(p, 9, y, 2 + i): y += 1
        p.set(9, y, 2 + i, OLD_COPPER if i % 2 else BASALT)
    for x in range(6, 16):
        for z in range(1, 9):
            y = next((y for y in range(SH - 2, 6, -1) if is_air(p, x, y, z)), None)
            if y and solid(p, x, y + 1, z) and p.chance(0.28):
                if p.chance(0.3): p.set(x, y, z, "minecraft:hanging_roots[waterlogged=false]")
                else: berries(p, x, y, z, p.rng.randint(2, 4))
    webs(p, 5)


def flood(p):
    for x in range(4, 17):                                         # waterlogged slabs: the water stands level with the floor and cannot run anywhere
        for z in range(2, D - 2):
            d = math.hypot((x - 10) / 6.5, (z - MID) / 4.4) + math.sin(x * 1.3 + z * 1.9) * 0.12
            if d < 0.95 and state(p, x, 0, z) != AIR: p.set(x, 0, z, "minecraft:" + p.pick("cobbled_deepslate", "deepslate_tile", "mossy_cobblestone") + "_slab[type=bottom,waterlogged=true]")
            elif d < 1.15: p.set(x, 0, z, p.pick("minecraft:mossy_cobblestone", "minecraft:moss_block", "minecraft:cracked_deepslate_tiles"))
            if 0.95 <= d < 1.15 and is_air(p, x, 1, z) and p.chance(0.4): p.set(x, 1, z, "minecraft:moss_carpet")
    for x, z in ((6, 5), (13, 8), (12, 4)):                        # stepping stones off the ceiling
        p.set(x, 0, z, "minecraft:polished_deepslate"); p.set(x, 1, z, slab_state("deepslate_tile"))
    for x in range(2, L - 2):
        for z in (2, 3, 4, D - 5, D - 4, D - 3):
            y = next((y for y in range(9, 5, -1) if is_air(p, x, y, z)), None)
            if y and solid(p, x, y + 1, z) and p.chance(0.3): berries(p, x, y, z, p.rng.randint(1, 4))
    webs(p, 6)


def webs(p, n):
    sx, sy, sz = p.size
    spots = [(x, y, z) for x in range(1, sx - 1) for y in range(4, sy - 1) for z in range(1, sz - 1) if is_air(p, x, y, z) and solid(p, x, y + 1, z)
             and sum(solid(p, x + ax, y, z + az) for ax, az in SIDES.values()) >= 1]
    for pos in p.rng.sample(spots, min(n, len(spots))): p.set(*pos, "minecraft:cobweb")


# ================================================================ the transfer hall
JW, JH, JD, CX, CZ, DECK = 23, 15, 21, 11, 10, 7


def junction():
    """Two storeys round a glowing riser: in from the west (7 wide), on to the east, a 5-wide door north and south; two flights up to a ring of catwalk."""
    p = Piece("cx_junction", JW, JH, JD, 1301)
    def inset(x, z): return min(x, JW - 1 - x), min(z, JD - 1 - z)
    def rib(x, z):
        a, b = inset(x, z)
        return a <= 1 and abs(z - CZ) in (5, 8) or b <= 1 and abs(x - CX) in (4, 8)
    for x in range(JW):
        for z in range(JD):
            a, b = inset(x, z)
            corner_ = a + b
            for y in range(JH):
                k = y if y < DECK else y - DECK
                step = max(0, y - 11)                               # the roof steps in twice
                d = math.hypot(x - CX, z - CZ)
                if y == 0: s_ = floor_of_hall(x, z, d)
                elif y == JH - 1: s_ = masonry(p) if d > 5.5 or d < 2.5 else "minecraft:waxed_exposed_cut_copper" if not 3.2 <= d < 4.8 else "minecraft:sea_lantern" if (x + z) % 2 else DEAD_LAMP if p.chance(0.3) else "minecraft:sea_lantern"
                elif min(a, b) == 0: s_ = wall_of_hall(p, k, rib(x, z), y)
                elif corner_ < 4 and y < 12: s_ = BASALT if k > 1 else "minecraft:polished_deepslate"       # no deeper: the catwalk turns the corner here
                elif min(a, b) == 1 and rib(x, z): s_ = "minecraft:polished_deepslate" if k in (0, 1) else "minecraft:chiseled_tuff" if k == 6 else BASALT
                elif step and (min(a, b) <= step + 1 or corner_ < 6 + step * 2):
                    lip = min(a, b) == step + 1
                    s_ = bulb(0) if lip and (x + z) % 5 == 0 else OLD_COPPER if lip else "minecraft:tuff_bricks"
                else: s_ = AIR
                p.set(x, y, z, s_)
    windows(p)
    riser(p)
    hall_decks(p)
    for side, c, half, h, pool in (("west", CZ, 3, 5, None), ("east", CZ, 3, 5, "ends"), ("north", CX, 2, 4, "rooms"), ("south", CX, 2, 4, "rooms")):
        door(p, side, c, half=half, height=h, pool=POOL + pool if pool else None, enter=pool is None, frame="minecraft:tuff_bricks")
    for side, c, half, h, text in (("north", CX, 2, 4, "SIDE ROOM"), ("south", CX, 2, 4, "SIDE ROOM"), ("east", CZ, 3, 5, "WING END"), ("west", CZ, 3, 5, "TO THE HUB")):
        ax, az = SIDES[side]
        wx, wz = (JW - 1 if ax > 0 else 0, c) if ax else (c, JD - 1 if az > 0 else 0)
        for u in (-(half + 1), half + 1):                          # a lamp on each jamb and the name of what lies beyond
            x, z = wx - ax + (u if az else 0), wz - az + (u if ax else 0)
            p.set(x, 4, z, bulb(0)); p.set(x, 5, z, slab_state("tuff_brick")); p.set(x, 3, z, stair("polished_deepslate", side, "top"))
        u = half + 2
        x, z = wx - ax + (u if az else 0), wz - az + (u if ax else 0)
        if is_air(p, x, 3, z) and solid(p, x + ax, 3, z + az): sign(p, x, 3, z, OPP[side], ["", text, "", ""], wood="dark_oak")
        door_clear_inside(p, side, c, half, h, depth=2)
    hall_furniture(p)
    webs(p, 7)
    return p


def floor_of_hall(x, z, d):
    if d <= 2.9: return "minecraft:sea_lantern" if (x + z) % 2 and d > 2 else "minecraft:waxed_weathered_cut_copper"
    if d <= 6.4:
        if abs(z - CZ) == 0: return "minecraft:polished_blackstone"
        return COPPER if z < CZ else "minecraft:smooth_stone"
    if d <= 7.4: return "minecraft:polished_blackstone"
    return "minecraft:deepslate_tiles" if (x // 2 + z // 2) % 2 else "minecraft:polished_deepslate"


def wall_of_hall(p, k, rib, y):
    if rib: return BASALT if k not in (0, 1) else "minecraft:polished_deepslate"
    if y >= 12: return "minecraft:tuff_bricks"
    return {0: "minecraft:polished_deepslate", 1: "minecraft:polished_tuff", 5: "minecraft:tuff_bricks", 6: "minecraft:chiseled_tuff_bricks"}.get(k) or masonry(p)


def windows(p):
    """Lit cyan windows upstairs in the middle of each side, blast shutters and pipes in the bays beside them."""
    for side, (ax, az) in SIDES.items():
        c, wall = (CZ, JW - 1 if ax > 0 else 0) if ax else (CX, JD - 1 if az > 0 else 0)
        def put(u, y, depth, s_):
            along = c + u
            p.set(wall - ax * depth if ax else along, y, along if ax else wall - az * depth, s_)
        for u in range(-3, 4):
            for y in range(DECK + 2, DECK + 5):
                if abs(u) in (1, 2): put(u, y, 0, "minecraft:sea_lantern"); put(u, y, 1, "minecraft:cyan_stained_glass")
                else: put(u, y, 1, "minecraft:polished_deepslate" if abs(u) == 3 else BASALT)
            put(u, DECK + 1, 1, OLD_COPPER)
        for u in ((-7, -6), (6, 7)) if ax else ((-7, -6, -5), (5, 6, 7)):
            for i in u:
                for y in (2, 3, 4): put(i, y, 0, "minecraft:waxed_chiseled_copper" if y == 3 and i == u[len(u) // 2] else COPPER if y != 4 else "minecraft:chiseled_tuff")
            m = u[len(u) // 2]                                      # one riser pipe from the deck to the roof, with collars and a valve
            for y in range(DECK + 1, 12): put(m, y, 1, OLD_COPPER if y in (DECK + 1, 11) else "minecraft:waxed_chiseled_copper" if y == DECK + 3 else "minecraft:waxed_exposed_copper")


def riser(p):
    """The wing's coolant riser, floor to roof: the hub core's little sibling, three across, ringed with copper."""
    for x in range(CX - 2, CX + 3):
        for z in range(CZ - 2, CZ + 3):
            a, b = abs(x - CX), abs(z - CZ)
            for y in range(1, JH - 1):
                if a + b == 0: s_ = "minecraft:sea_lantern"
                elif a + b == 1: s_ = OLD_COPPER if y in (1, 2, 6, 7, 12, 13) else "minecraft:cyan_stained_glass" if y != 9 else "minecraft:light_blue_stained_glass"
                elif a == b == 1: s_ = BASALT if y not in (2, 6, 12) else "minecraft:chiseled_tuff"
                elif a + b == 2 and y in (1, 7, 13): s_ = stair("polished_deepslate", ("west" if x > CX else "east") if a else ("north" if z > CZ else "south"), "bottom" if y == 1 else "top")
                else: continue
                p.set(x, y, z, s_)


def hall_flights():
    """(x, y, z, facing): a flight along the north side climbing west, and the same turned half round."""
    out = []
    for i in range(DECK):
        for z in (4, 5):
            out.append((9 - i, 1 + i, z, "west")); out.append((JW - 1 - 9 + i, 1 + i, JD - 1 - z, "east"))
    return out


def hall_decks(p):
    steps = hall_flights()
    head = {(x, y + up, z) for x, y, z, _ in steps for up in range(4)}
    cells = set()
    for x in range(1, JW - 1):
        for z in range(1, JD - 1):
            m = min(x, JW - 1 - x, z, JD - 1 - z)
            if m > 3 or not is_air(p, x, DECK + 1, z) or (x, DECK, z) in head: continue
            p.set(x, DECK, z, "minecraft:polished_deepslate" if m == 3 else bulb(0) if m == 2 and (x + z) % 6 == 0 else p.pick("minecraft:waxed_copper_grate", "minecraft:waxed_copper_grate", "minecraft:waxed_exposed_copper_grate"))
            cells.add((x, z))
    for x, y, z, facing in steps:
        p.set(x, y, z, stair("deepslate_brick", facing))
        if is_air(p, x, y - 1, z): p.set(x, y - 1, z, stair("deepslate_brick", OPP[facing], "top"))
    for x, z in ((4, 7), (18, 13), (4, 13), (18, 7)):              # hangers: the deck's inner corners are held from the roof
        x = 3 if x == 4 else JW - 4
        if (x, z) in cells:
            for y in range(1, DECK): p.set(x, y, z, "minecraft:polished_deepslate" if y == 1 else OLD_COPPER if y == DECK - 1 else BASALT)
    railing(p, DECK, cells)


def hall_furniture(p):
    for x, z in ((4, 5), (5, 5), (4, 4), (5, 4)):                  # stores under the high end of each flight
        for sx, sz in ((x, z), (JW - 1 - x, JD - 1 - z)):
            for y in (1, 2):
                if is_air(p, sx, y, sz): p.set(sx, y, sz, "minecraft:waxed_chiseled_copper" if (x + z + y) % 3 == 0 else "minecraft:polished_tuff" if y == 1 else "minecraft:waxed_oxidized_copper_grate")
    for x, z, facing in [(x, 1, "north") for x in (16, 17, 18)] + [(x, JD - 2, "south") for x in (4, 5, 6)]:      # benches stand in the wall bays
        if is_air(p, x, 1, z): p.set(x, 1, z, stair("dark_oak", facing))
    for x, z in ((6, 6), (16, 14)):
        for y in range(10, JH - 1):
            if is_air(p, x, y, z): p.set(x, y, z, chain())
        p.set(x, 9, z, lantern(True))


VIEWS = {
    "clean": (lambda: spine("cx_spine", 1201, "clean"), (1.2, 2.7, 6.5), (16, 4.2, 6.2), 85),
    "clean_side": (lambda: spine("cx_spine", 1201, "clean"), (15.5, 2.7, 9.6), (7, 3.6, 0), 88),
    "collapsed": (lambda: spine("cx_spine_collapsed", 1202, "collapsed"), (1.6, 2.7, 9), (13, 4, 4), 88),
    "flooded": (lambda: spine("cx_spine_flooded", 1203, "flooded"), (1.6, 2.7, 7.5), (13, 2.2, 6), 88),
    "hall": (junction, (1.6, 2.7, 11.5), (16, 5, 8), 92),
    "hall_deck": (junction, (2.6, DECK + 2.7, 17.5), (15, 5, 6), 92),
    "hall_stairs": (junction, (17.5, 2.7, 9.5), (5, 5, 3), 92),
    "hall_top": (junction, (20.2, DECK + 2.7, 3.5), (7, 8, 14), 92),
}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    for name in argv[1:] or VIEWS:
        build, *view = VIEWS[name]
        for f in K.peek(build(), out, "new_wing", [(name, *view, "day")], size=(1600, 850)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
