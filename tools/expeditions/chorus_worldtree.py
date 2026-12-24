"""The Chorus Worldtree (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/chorus_worldtree.py
A chorus plant the size of a hill on its own End island, with a village on its boughs and one walkway round the trunk to its crown. Front is z = 0. Angles run
clockwise seen from above: 270 is the front, 90 the back, 0 a visitor's left. [--grid FILE] also saves the build for the picture tool."""
import copy
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, chorus, hidden, lights_over, npc, pol, pool, road, skirt, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "chorus_worldtree"
SX, SY, SZ = 112, 106, 112
LAND = 24                                                              # the island's top: where the End's own ground should be
C = 56                                                                 # the middle, both ways
CROWN = 80
START = (56, LAND + 1, 3)

ES = ["end_stone", "end_stone", "end_stone", "end_stone_bricks", "end_stone"]
EB = ["end_stone_bricks", "end_stone_bricks", "end_stone", "end_stone_bricks"]
PUR = ["purpur_block", "purpur_block", "purpur_pillar[axis=y]", "purpur_block"]
BARK = ["purpur_pillar[axis=y]", "purpur_block", "purpur_pillar[axis=y]", "purpur_block"]
PLANK = ["birch_planks", "birch_planks", "stripped_birch_log[axis=x]", "birch_planks"]
PETAL = ["magenta_stained_glass", "pink_stained_glass", "pink_stained_glass", "magenta_stained_glass", "purple_stained_glass"]
RED = ["red_concrete", "red_nether_bricks", "red_concrete", "red_terracotta"]
WHITE = ["smooth_quartz", "quartz_block", "calcite", "quartz_bricks"]
BLACK = ["black_concrete", "polished_blackstone", "black_concrete"]
GLOW = "pearlescent_froglight[axis=y]"
ROD = "end_rod[facing=up]"
FENCE = "birch_fence"
LANTERN = "lantern[hanging=false,waterlogged=false]"
HUNG = "lantern[hanging=true,waterlogged=false]"
CHAIN = "chain[axis=y,waterlogged=false]"
CHEST = "chest[facing={},type=single,waterlogged=false]"
VINE, VINE_END = "cave_vines_plant[berries={}]", "cave_vines[age=25,berries=true]"
OPEN = ("air", "light", "birch_sign", "cave_vines", "cave_vines_plant")

# What WorldtreeVenue in the mod lights up for each player, verse by verse. It finds these blocks by their kind, so nothing else here may be made of them.
HEART = {1: "dead_brain_coral_block", 2: "dead_bubble_coral_block", 3: "dead_tube_coral_block"}

# The walkway, by the angle it has turned: how far out its middle runs, and how high. It is flat where a deck joins it.
OUT = [(296, 14.5), (407, 12.8), (555, 11.2), (705, 10.0), (872, 10.0), (930, 14.6), (990, 15.0)]
RISE = [(296, LAND), (302, LAND), (383, 34), (407, 34), (543, 47), (567, 47), (693, 58), (717, 58), (978, CROWN), (990, CROWN)]
TRUNK = [(20, 10.5), (26, 9.8), (32, 8.4), (45, 7.0), (60, 5.8), (CROWN, 5.0)]
# The decks: the angle of the walkway they join, their verse, their hut's roof
DECKS = {"lower": (395, 1, RED), "middle": (555, 2, ["blue_concrete", "lapis_block", "blue_concrete"]), "upper": (705, 3, ["black_concrete", "yellow_concrete", "black_concrete"])}
BELLS = (73, 27)                                                       # the middle of the bells' deck
RING = {"red": (-6, "red_concrete", "red_stained_glass"), "gold": (-2, "yellow_concrete", "yellow_stained_glass"),
        "blue": (2, "blue_concrete", "light_blue_stained_glass"), "white": (6, "white_concrete", "white_stained_glass")}
at = None
blooms = []
floors = None                                                          # every cell somebody is meant to stand in: only these get fences, nobody is kept from climbing a root


def turned(a, b):
    """How far apart two directions are, -180 to 180."""
    return (a - b + 180) % 360 - 180


def out(t):
    return np.interp(t, *zip(*OUT))


def rise(t):
    """The walkway's height, in half blocks."""
    return np.round(np.interp(t, *zip(*RISE)) * 2) / 2


def step(t, off=0.0):
    """The cell somebody stands in on the walkway, off: blocks to the outside."""
    x, z = pol(C, C, out(t) + off, t)
    return int(round(x)), int(np.ceil(rise(t))) + 1, int(round(z))


def deck_at(name):
    """A deck's middle and its hut's, the height of its floor."""
    t = DECKS[name][0]
    r = out(t) + 8.2
    (x, z), (hx, hz) = pol(C, C, r, t), pol(C, C, r + 6, t)
    return int(round(x)), int(round(z)), int(round(hx)), int(round(hz)), int(rise(t))


def aired(v):
    """The build with the open sky round it as air: cells nobody wrote would count as rock, and no edge of a deck as an edge."""
    u = copy.copy(v)
    u.a = np.where((v.a < 0) & (v.Y > LAND - 5), v.b("air"), v.a)
    return u


def keep(v, u, before):
    """Takes over what was changed in such a copy."""
    v.a[u.a != before] = u.a[u.a != before]


def floor(v, mask):
    """These blocks are walked on."""
    global floors
    floors |= v.sh(mask, dy=1) | v.sh(mask, dy=2)


def edges(u, seen):
    """Where somebody on our floors could step off, or slip off between two posts, and fall far."""
    kinds = [p.partition("[")[0] for p in u.pal]
    free = np.array([k in OPEN for k in kinds] + [False])[u.a]
    for x, y, z in seen:
        if not floors[x, y, z] or y < LAND + 9 or (u.get(x, y - 1, z) or "").startswith(FENCE):
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)):
            if 0 <= x + dx < SX and 0 <= z + dz < SZ and free[x + dx, y - 8:y + 2, z + dz].all():
                yield x, y, z
                break


def fences(v):
    """A fence at every such edge that has none. Returns how many it took."""
    placed = 0
    for _ in range(6):
        u = aired(v)
        seen, _ = walk(tall(u), START, {}, OPEN, ("ladder",), leap=True)
        cells = set(edges(u, seen))
        for x, y, z in cells:
            if u.get(x, y, z) != "air":
                sys.exit(f"An open edge at {(x, y, z)}, where {u.get(x, y, z)} stands")
            v.one(x, y, z, FENCE)
            if (v.get(x, y - 2, z) or "").startswith(FENCE):           # on a slope a second one goes on top of the first
                v.one(x, y - 1, z, FENCE)
        placed += len(cells)
        if not cells:
            break
    return placed


# ---------------------------------------------------------------- the plant
def land(v):
    v.island((C, LAND, C), 53, 52, 15, ES, None, 2, 0.25)
    skirt(v, LAND)


def plant(v):
    A, R = v.ang(C, C), v.rad(C, C)
    ribs = 1 + 0.07 * np.cos(np.radians(A * 7 + v.Y * 2.2))
    trunk = (R <= np.interp(v.Y, *zip(*TRUNK)) * ribs) & (v.Y >= LAND - 5) & (v.Y <= CROWN)
    v.paint(trunk, BARK, 5, 0.4, 1)
    for i, a in enumerate((8, 48, 88, 128, 166, 206, 242)):            # roots: over the ground in an arch, and over the island's edge
        pts = [(C, 30, C), (*pol(C, C, 13, a), 30), (*pol(C, C, 22, a + 6), 31), (*pol(C, C, 32, a + 12), 25.5), (*pol(C, C, 41, a + 15), 20), (*pol(C, C, 48, a + 20), 12), (*pol(C, C, 47, a + 24), 3 + i % 3 * 2)]
        v.paint(v.tube([pts[0]] + [(q[0], q[2], q[1]) for q in pts[1:]], [4.5, 3.4, 2.5, 2.1, 1.9, 1.3, 0.6]), BARK, 5, 0.4, 2 + i)


def bloom(v, p, q, verse, seed, hollow=False):
    """A great flower: lobes of glass round a heart that glows for whoever has rung its verse."""
    blooms.append((*p, q))
    d = v.dist((p[0], p[1] + q * 0.6, p[2]))
    lobes = q * (0.86 + 0.2 * np.cos(np.radians(v.ang(p[0], p[2]) * 5)))
    m = (d <= lobes) & (v.Y >= p[1] - 1)
    skin = v.skin(m)
    v.paint(skin, PETAL, 3, 0.5, 40 + seed)
    v.put(m & ~skin, "air")
    v.put(v.ell((p[0], p[1] + q * (0.6 if not hollow else 1.05), p[2]), q * (0.45 if not hollow else 0.34)), HEART[verse])
    v.paint(skin & (v.Y <= p[1] + 1), ["purpur_block", "purple_concrete"], 3, 0.5, 42)


def boughs(v):
    """(angle, height at the trunk, how far out, height at the tip, thickness, flower, its verse)"""
    tips = []
    for i, (a, y0, far, y1, thick, q, verse) in enumerate(((66, 43, 34, 53, 3.0, 6.5, 1), (240, 33, 34, 46, 3.2, 7.0, 1), (100, 47, 37, 64, 3.6, 8.0, 2), (145, 54, 33, 71, 3.0, 6.5, 2),
                                                          (225, 59, 35, 71, 3.2, 7.2, 2), (25, 66, 31, 76, 2.8, 6.0, 2))):
        p = [(*pol(C, C, r, a + b), y0 + (y1 - y0) * k) for r, b, k in ((2, 0, 0), (far * 0.5, -9, 0.2), (far * 0.85, -2, 0.55), (far, 0, 1))]
        v.paint(v.tube([(x, y, z) for x, z, y in p], [thick, thick * 0.8, thick * 0.6, 1.5]), BARK, 5, 0.4, 20 + i)
        tips.append(((p[-1][0], y1, p[-1][1]), q, verse))
        mx, mz, my = p[1]
        sx, sz = pol(mx, mz, far * 0.4, a + 62)                        # a side shoot
        tip = (sx, y0 + (y1 - y0) * 0.8, sz)
        v.paint(v.tube([(mx, my, mz), ((mx + sx) / 2, my + 1.5, (mz + sz) / 2), tip], [1.9, 1.5, 1.1]), BARK, 5, 0.4, 30 + i)
        tips.append((tip, q * 0.55, verse))
    for name, (t, verse, _) in DECKS.items():                          # and one that carries each deck, with a flower beyond the hut
        x, z, hx, hz, y = deck_at(name)
        far, up, q = {"lower": (41, 10, 7.5), "middle": (39, 3, 7.6), "upper": (40, 14, 7.0)}[name]
        tx, tz = pol(C, C, far, t)
        v.paint(v.tube([(C, y - 7, C), (pol(C, C, 12, t)[0], y - 4.5, pol(C, C, 12, t)[1]), (x, y - 3.4, z), (hx, y - 2.6, hz), (tx, y + up, tz)], [3.4, 3.0, 2.4, 2.0, 1.5]), BARK, 5, 0.4, 36 + verse)
        if name != "middle":
            tips.append(((tx, y + up, tz), q, 1 if name == "lower" else 2))
    for i, (p, q, verse) in enumerate(tips):
        bloom(v, p, q, verse, i)


def walkway(v):
    A, R = v.ang(C, C), v.rad(C, C)
    ways = []
    for k in (0, 1):
        t = 296 + (A - 296) % 360 + 360 * k
        ways.append((t, R - out(t), rise(t), t <= 990))
    for t, off, h, on in ways:
        v.put(on & (off >= -3.6) & (off <= 3.1) & (v.Y > h) & (v.Y <= h + 5) & (R > np.interp(v.Y, *zip(*TRUNK)) * 1.08), "air")
    core = np.interp(v.Y, *zip(*TRUNK)) * 0.85
    for t, off, h, on in ways:                                         # grown to the trunk, until the last stretch swings out round the crown
        full = np.floor(h)
        way = on & (off <= 3.1) & (R > core) & ((t <= 885) | (off >= -3.2))
        v.paint(way & (v.Y <= full) & (v.Y > full - 1), PLANK, 4, 0.4, 51)
        v.paint(way & (v.Y <= full) & (v.Y > full - 2) & ((off > 1.75) | (v.Y < full)), PUR, 4, 0.4, 52)
        v.put(way & (h > full) & (v.Y == full + 1), "birch_slab[type=bottom,waterlogged=false]")
        floor(v, way & (off <= 1.75) & (v.Y >= full) & (v.Y <= np.ceil(h)))
        rib = on & (abs(turned(t, np.round(t / 24) * 24)) * R < 48) & (off <= 1.8) & (h > LAND + 5)       # brackets back to the trunk
        v.paint(rib & (v.Y <= full - 2) & (v.Y > full - 2 - (2.4 - off) * 0.8) & (v.Y > full - 8) & ~v.solid(), BARK, 4, 0.4, 53)


def parapet(v):
    """A low wall with a fence on it along the walkway's open side. A fence alone would not do: from a step higher up somebody could walk onto it."""
    R = v.rad(C, C)
    decks = [deck_at(name)[:2] for name in DECKS]
    for k in (0, 1):
        t = 296 + (v.ang(C, C) - 296) % 360 + 360 * k
        off, h = R - out(t), rise(t)
        rim = (off > 1.75) & (off <= 3.1)
        rim |= (t > 885) & (t < 962) & (off < -1.65) & (off >= -3.2)    # inside too, where it has left the trunk
        rim |= (t > 874) & (t <= 885) & (off < -1.65) & (R > np.interp(v.Y, *zip(*TRUNK)) * 0.85)
        rim &= (t <= 990) & (h > LAND + 3) & (np.hypot(v.X - C, v.Z - 40) > 4.6)
        for (x, z), (at_t, _, _) in zip(decks, DECKS.values()):
            rim &= ~((v.rad(x, z) <= 7.4) & (abs(t - at_t) < 40))
        rim |= (t > 987) & (t <= 990) & (off > -1.5) & (off <= 3.1) & (v.Z < 42) & (v.X < C - 4)
        top = np.ceil(h) + 1
        v.put(rim & (v.Y == top), "purpur_block")
        v.put(rim & (v.Y == top + 1), FENCE)


def hut(v, x, z, y, roof, doors, r=3.6):
    """A round house under half a Poke Ball. doors: the angles it is open at."""
    a, d = v.ang(x, z), v.rad(x, z)
    v.paint((d <= r) & (v.Y > y) & (v.Y <= y + 4), EB, 3, 0.4, 52)
    v.put((d <= r - 1) & (v.Y > y) & (v.Y <= y + 4), "air")
    for k in range(8):
        w = (abs(turned(a, k * 45 + 22.5)) * d < 40) & (d <= r) & (d > r - 1) & (v.Y >= y + 2) & (v.Y <= y + 3)
        v.put(w, "magenta_stained_glass")
    dome = v.ell((x, y + 4.4, z), (r + 1.4, r + 0.6, r + 1.4)) & (v.Y > y + 4)
    v.paint(v.skin(dome), roof, 3, 0.5, 53)
    v.put(dome & ~v.skin(dome), "air")
    v.paint(dome & (v.Y == y + 5) & (d > r - 0.4), WHITE, 3, 0.4, 54)
    for deg in doors:                                                  # as wide as a player who does not aim
        u, w = (v.X - x) * np.cos(np.radians(deg)) + (v.Z - z) * np.sin(np.radians(deg)), -(v.X - x) * np.sin(np.radians(deg)) + (v.Z - z) * np.cos(np.radians(deg))
        v.put((abs(w) <= 1.1) & (u > 0) & (u <= r + 1) & (v.Y > y) & (v.Y <= y + 3), "air")
    v.one(x, y + 7, z, HUNG)
    for h in range(8, 12):
        if v.get(x, y + h, z) == "air":
            v.one(x, y + h, z, CHAIN)


def deck(v, name):
    t, verse, roof = DECKS[name]
    x, z, hx, hz, y = deck_at(name)
    foot = (v.rad(x, z) <= 7.8) | (v.rad(hx, hz) <= 5.2)
    v.put(foot & (v.Y > y) & (v.Y <= y + 6), "air")
    v.paint(foot & (v.Y == y), PLANK, 4, 0.4, 55)
    v.paint(foot & (v.Y == y - 1), PUR, 3, 0.4, 56)
    floor(v, foot & (v.Y == y))
    v.paint(v.skin(foot & (v.Y >= y - 1) & (v.Y <= y)) & (v.Y == y) & ((v.rad(x, z) > 6.8) & (v.rad(hx, hz) > 4.2)), PUR, 3, 0.4, 57)
    v.pokeball_disc(x, z, 4.2, y, roof, ["smooth_quartz"], ["polished_blackstone"], [GLOW], turn=t % 360 - 90)
    hut(v, hx, hz, y, roof, (t % 360 + 180, t % 360) if name == "middle" else (t % 360 + 180,))
    for b in (60, 120, 240, 300):
        lx, lz = pol(x, z, 7.0, t + b)
        for k in range(2, 5):
            if v.get(round(lx), y - k, round(lz)) in (None, "air"):
                v.one(lx, y - k, lz, CHAIN if k < 4 else HUNG)


def bells(v):
    """The four flower bells hang from a bough over a deck of their own."""
    bx, bz = BELLS
    y = deck_at("upper")[4]
    x3, z3 = deck_at("upper")[:2]
    v.paint(v.tube([(C, 62, C), (63, 69, 44), (68, 72, 34), (bx, 73, bz - 5)], [3.2, 2.6, 2.2, 1.7]), BARK, 5, 0.4, 60)
    v.paint(v.tube([(bx - 8, 71, bz - 5), (bx, 73, bz - 5), (bx + 8, 71, bz - 5)], [0.8, 1.4, 0.8]), BARK, 5, 0.4, 61)
    bloom(v, (bx, 75, bz - 6), 6.5, 2, 30)
    v.put((v.rad(bx, bz) <= 8.6) & (v.Y > y) & (v.Y <= y + 5), "air")
    v.paint((v.rad(bx, bz) <= 8.6) & (v.Y == y), PLANK, 4, 0.4, 62)
    v.paint((v.rad(bx, bz) <= 8.6) & (v.rad(bx, bz) > 7.5) & (v.Y == y), PUR, 3, 0.4, 63)
    v.paint((v.rad(bx, bz) <= 7.4) & (v.Y == y - 1), PUR, 3, 0.4, 64)
    floor(v, (v.rad(bx, bz) <= 8.6) & (v.Y == y))
    v.pokeball_disc(bx, bz, 4.6, y, RED, ["smooth_quartz"], ["polished_blackstone"], [GLOW])
    for s in (-1, 1):                                                  # what it hangs by
        v.put(v.box(bx + s * 8, y + 1, bz - 2, bx + s * 8, 71, bz - 2), CHAIN)
        v.paint(v.tube([(bx + s * 7.6, 71, bz - 5), (bx + s * 8, 71.6, bz - 2)], 0.8), BARK, 3, 0.4, 65)
    for name, (dx, body, glass) in RING.items():
        x, z, top = bx + dx, bz - 5, 69
        v.put(v.box(x, top, z, x, 71, z) & (v.a != v.b("purpur_block")) & ~v.solid(), CHAIN)
        prof = np.interp(v.Y, (63, 64, 65, 66, 67, 68), (1.9, 1.5, 1.5, 1.4, 1.1, 0.6))
        bell = (v.rad(x, z) <= prof) & (v.Y >= 63) & (v.Y <= 68)
        v.put(bell, body)
        v.put(bell & (v.Y <= 65) & (v.rad(x, z) <= prof - 0.9), "air")
        v.put(bell & (v.Y == 65), glass)
        v.one(x, 64, z, GLOW)                                          # its clapper
    # the hanging bridge from the third deck, a little lower in its middle
    z0, z1 = bz + 7, z3 - 6
    for z in range(z0, z1 + 1):
        h = y - round(2 * 1.5 * np.sin(np.pi * (z - z0) / (z1 - z0))) / 2
        full = int(np.floor(h))
        v.put(v.box(bx - 2, y - 1, z, bx + 2, y + 5, z) & (v.Y > full), "air")
        v.paint(v.box(bx - 2, full, z, bx + 2, full, z), PLANK, 3, 0.4, 66)
        floor(v, v.box(bx - 2, full, z, bx + 2, full + 1, z))
        if h > full:
            v.put(v.box(bx - 2, full + 1, z, bx + 2, full + 1, z), "birch_slab[type=bottom,waterlogged=false]")


def crown(v):
    """The greatest flower of all: seven petals round its floor, and a gap where the walkway comes up."""
    A, R, y = v.ang(C, C), v.rad(C, C), CROWN
    v.paint((R <= np.interp(v.Y, (CROWN - 6, CROWN - 2, CROWN - 1), (5, 11, 12.6))) & (v.Y >= y - 2) & (v.Y < y), BARK, 4, 0.4, 70)
    v.put((R <= 12.6) & (v.Y > y) & (v.Y <= y + 9), "air")
    v.paint((R <= 12.6) & (v.Y == y), ["purpur_block", "magenta_terracotta", "purpur_block", "purple_terracotta"], 3, 0.5, 71)
    v.put((R <= 12.6) & (R > 11.4) & (v.Y == y), "purpur_pillar[axis=y]")
    v.pokeball_disc(C, 48, 3.8, y, RED, ["smooth_quartz"], ["polished_blackstone"], [GLOW])
    v.put(v.box(C - 4, y + 1, C - 17, C + 4, y + 6, C - 9) & ~v.solid(), "air")
    v.paint(v.box(C - 4, y - 1, C - 16, C + 4, y, C - 10) & (R < 17.2) & (v.a != v.b("purpur_pillar[axis=y]")), PUR, 3, 0.4, 72)
    floor(v, ((R <= 12.6) | v.box(C - 4, y, C - 16, C + 4, y, C - 10) & (R < 17.2)) & (v.Y == y))
    H = v.Y - y
    lean = np.interp(H, (0, 3, 8, 13, 17), (12.6, 15.8, 19.2, 20.0, 18.6))
    wide = np.interp(H, (0, 3, 8, 12, 15, 17), (3.6, 4.8, 6.0, 5.2, 3.0, 0.8))
    for i in range(7):
        lie = 302 + 43.5 * i
        side = np.radians(turned(A, lie)) * R
        petal = (abs(R - lean) <= 0.9) & (abs(side) <= wide) & (H >= 0) & (H <= 17)
        v.paint(petal, PETAL, 3, 0.5, 73 + i)
        v.put(petal & (abs(side) <= 0.7), HEART[3])
        v.put(petal & (H > 5) & (abs(abs(side) - (H - 4) * 0.42) <= 0.55) & (abs(side) < wide - 0.8), HEART[3])
        v.paint(petal & (H <= 1), ["purpur_block", "purple_concrete"], 2, 0.5, 81)
        for end in (16, 17):
            x, z = pol(C, C, 18.7, lie)
            v.one(x, y + end, z, HEART[3])
    # its heart, with the vault inside
    d = np.sqrt(((v.X - C) / 4.6) ** 2 + ((v.Y - y) / 7.0) ** 2 + ((v.Z - 58) / 4.6) ** 2)
    pod = (d <= 1) & (v.Y > y)
    shell = pod & (np.sqrt(((v.X - C) / 3.6) ** 2 + ((v.Y - y) / 5.6) ** 2 + ((v.Z - 58) / 3.6) ** 2) > 1)
    v.put(pod, "air")
    v.paint(shell, ["purple_stained_glass", "magenta_stained_glass", "purple_concrete"], 2, 0.5, 82)
    v.put(shell & (v.noise(2, 83) > 0.62), HEART[3])
    v.put(v.box(C - 1, y + 1, 52, C + 1, y + 3, 56), "air")
    v.put(v.box(C - 2, y + 4, 53, C + 2, y + 4, 54) & (abs(v.X - C) <= 2), "gold_block")
    v.put(v.box(C - 2, y, 55, C + 2, y, 61) & (v.rad(C, 58) <= 3.6), "polished_blackstone")
    for i, a in enumerate(range(0, 360, 60)):                          # stamens
        x, z = pol(C, 58, 2.2, a)
        ex, ez = pol(C, 58, 5.5 + i % 2 * 1.5, a)
        v.put(v.tube([(x, y + 6, z), ((x + ex) / 2, y + 11, (z + ez) / 2), (ex, y + 14 + i % 3, ez)], 0.55) & ~pod, "purpur_pillar[axis=y]")
        v.put(v.ell((ex, y + 15 + i % 3, ez), 1.4), HEART[3])


# ---------------------------------------------------------------- what is hidden
def curtain(v, x, y, z, long=2):
    """Vines anybody walks through."""
    for k in range(long):
        v.one(x, y - k, z, VINE.format("true" if k == 0 else "false") if k < long - 1 else VINE_END)


def hollow(v):
    """A hollow in the trunk, behind vines where the walkway passes between the first two decks."""
    t = 470
    x, y, z = step(t)
    y = int(np.floor(rise(t))) + 1
    v.put(v.ell((C, y + 0.5, C), (4.6, 3.4, 4.6)) & (v.Y >= y), "air")
    v.paint(v.cyl(C, C, 4.6, y - 1, y - 1), ["purple_terracotta", "purpur_block", "moss_block"], 2, 0.6, 90)
    d, b = np.cos(np.radians(t)), np.sin(np.radians(t))
    along, across = (v.X - C) * d + (v.Z - C) * b, abs(-(v.X - C) * b + (v.Z - C) * d)
    gap = (along > 2) & (along <= out(t) - 1.5) & (across <= 1.0)
    v.put(gap & (v.Y >= y) & (v.Y <= y + 1), "air")
    v.put(gap & (v.Y == y - 1) & ~v.solid(), "purpur_block")
    door = np.argwhere(gap & (v.Y == y + 1) & (along > np.interp(y, *zip(*TRUNK)) - 1.3) & (along <= np.interp(y, *zip(*TRUNK)) + 0.1))
    for cx, cy, cz in door:
        if v.get(cx, cy + 1, cz) in (None, "air"):
            v.one(cx, cy + 1, cz, "purpur_block")
        curtain(v, cx, cy, cz)
    v.one(C + 3, y, C - 2, "shroomlight")
    return y


def roots(v):
    """At the back, under an arched root, steps go down below the tree."""
    way = {z: max(14, 24 - (82 - z)) for z in range(60, 83)}
    cave = v.ell((C, 17, C), (8.5, 5, 7.5)) & (v.Y >= 15)
    v.paint(v.grow(cave, 2) & (v.Y < LAND - 1), ["end_stone", "end_stone_bricks", "purpur_block", "end_stone"], 4, 0.5, 91)
    v.paint(v.box(C - 3, 11, 60, C + 3, 23, 82) & (v.Y <= 16 + np.maximum(0, v.Z - 72)) & (v.a < 0), ES, 4, 0.5, 92)
    v.put(cave, "air")
    road(v, C - 1, C + 1, 0, 0, way, "z", 93, 4, ("end_stone_bricks", "end_stone", "end_stone_bricks"), "end_stone_brick")
    v.put(cave, "air")
    v.paint(cave & (v.Y == 15) & (v.rad(C, C) > 9), ES, 3, 0.4, 94)
    r = np.random.default_rng(12)
    for i, a in enumerate((20, 75, 150, 200, 250, 300, 335)):          # root ends that come through its roof
        x, z = (int(round(k)) for k in pol(C, C, 5.6, a))
        for y in range(22, 14 if i % 3 == 0 else 17 + i % 2, -1):
            v.one(x, y, z, "purpur_pillar[axis=y]")
    v.one(C + 4, 15, C + 3, "shroomlight")
    v.one(C - 4, 15, C - 4, "shroomlight")


def bough(v):
    """Behind the hut of the second deck: a back door, a path along the bough, and a flower big enough to stand in."""
    t = DECKS["middle"][0]
    x, z, hx, hz, y = deck_at("middle")
    r0 = np.hypot(hx - C, hz - C)
    fx, fz = pol(C, C, 40.5, t)
    fx, fz = int(round(fx)), int(round(fz))
    bloom(v, (fx, y + 2, fz), 8.4, 2, 31, hollow=True)
    d, b = np.cos(np.radians(t)), np.sin(np.radians(t))
    along, across = (v.X - C) * d + (v.Z - C) * b, abs(-(v.X - C) * b + (v.Z - C) * d)
    h = np.round(np.interp(along, (r0 + 3, r0 + 8.5), (y, y + 3)) * 2) / 2
    lane = (across <= 2.3) & (along > r0 + 4) & (along <= 40)
    v.put(lane & (v.Y > h) & (v.Y <= h + 4) & ((across <= 1.7) | (v.Y > h + 1)), "air")
    v.paint(lane & (v.Y <= np.floor(h)) & (v.Y > np.floor(h) - 2), BARK, 3, 0.4, 95)
    v.put(lane & (h > np.floor(h)) & (v.Y == np.floor(h) + 1), "purpur_slab[type=bottom,waterlogged=false]")
    floor(v, (lane | (v.rad(fx, fz) <= 5.4)) & (v.Y >= y) & (v.Y <= y + 3))
    v.paint((v.rad(fx, fz) <= 5.4) & (v.Y == y + 3), ["purple_terracotta", "magenta_terracotta", "purpur_block"], 2, 0.5, 96)
    v.put((v.rad(fx, fz) <= 4.4) & (v.Y > y + 3) & (v.Y <= y + 6), "air")
    # vines hide the hut's back door
    back = np.argwhere((v.rad(hx, hz) > 2.6) & (v.rad(hx, hz) <= 3.6) & (across <= 1.1) & (along > r0) & (v.Y == y + 3))
    for cx, cy, cz in back:
        curtain(v, cx, cy, cz, 3)
    return fx, y + 4, fz


def garden(v):
    r = np.random.default_rng(60)
    soil = v.b("end_stone")
    for _ in range(900):
        a, q = r.uniform(0, 360), r.uniform(20, 48)
        x, z = (int(round(k)) for k in pol(C, C, q, a))
        column = np.argwhere(v.a[x, :LAND + 3, z] >= 0)
        if not len(column):
            continue
        y = int(column.max())
        around = v.a[x - 2:x + 3, y + 1:y + 10, z - 2:z + 3]
        if v.a[x, y, z] == soil and (around < 0).all() and abs(x - C) > 8 and not (abs(x - C) < 5 and z > 70):
            chorus(v, x, y + 1, z, int(r.integers(2, 6)), r)


def village(v):
    """What the ground has of it: the road, a lost Poke Ball, and Clover's corner."""
    way = {z: LAND for z in range(1, 47)}
    road(v, C - 4, C + 4, 0, 0, way, "z", 97, 6, ("end_stone_bricks", "end_stone_bricks", "purpur_block", "end_stone_bricks"), "end_stone_brick")
    v.put((v.rad(C, C) <= 20) & (v.rad(C, C) > 10) & (abs(turned(v.ang(C, C), 285)) < 26) & (v.Y > LAND) & (v.Y <= LAND + 4), "air")
    v.paint((v.rad(C, C) <= 18) & (v.rad(C, C) > 10) & (abs(turned(v.ang(C, C), 285)) < 26) & (v.Y <= LAND) & (v.Y > LAND - 3), EB, 4, 0.4, 98)
    v.put(v.box(61, LAND + 1, 11, 77, LAND + 6, 25), "air")
    v.paint(v.box(61, LAND - 3, 11, 77, LAND, 25), ["end_stone", "end_stone_bricks", "end_stone"], 3, 0.4, 99)
    for k in range(1, 6):                                              # and no cliff round it
        v.paint(v.box(61, LAND - k - 3, 11 - k, 77 + k, LAND - k, 25 + k) & (v.a < 0), ES, 3, 0.4, 99 + k)
    hut(v, 72, 20, LAND, RED, (180,))
    v.pokeball((40, 28, 26), 6, RED, WHITE, BLACK, [GLOW], axis=(0.55, 0.1, -1), up=(0.35, 1, 0.1))
    v.one(68, LAND + 1, 14, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")


# ---------------------------------------------------------------- what works
def side(dx, dz):
    return ("east" if dx > 0 else "west") if abs(dx) > abs(dz) else ("south" if dz > 0 else "north")


def things(v, room, flower):
    g = LAND + 1
    for x in (C - 4, C + 4):
        at.console(x, g, 9, "briefing", "north", ["THE WORLDTREE", "What to do", "", "Right-click"])
    at.console(66, g, 18, "folk_clover", "west", ["CLOVER", "Villager", "", "Right-click"])
    at.trainer(65, g, 15, 7)
    at.sign(60, g, 38, ["THE WAY UP", "Round the trunk,", "from deck", "to deck"], 8)
    at.thing(72, g, 22, "supply", "barrel[facing=up,open=false]")
    for name, (t, verse, _) in DECKS.items():
        x, z, hx, hz, y = deck_at(name)
        a = t % 360
        spin = {"lower": 72, "middle": -72, "upper": 72}[name]          # beside the hut
        nx, nz = (int(round(k)) for k in pol(x, z, 5.6, a + spin))
        at.console(nx, y + 1, nz, f"verse_{verse}", side(x - nx, z - nz), [f"VERSE {verse}", "Of the tune", "of the tree", "Right-click"])
        bx, bz = (int(round(k)) for k in pol(hx, hz, 2.2, a + (115 if name == "middle" else 0)))
        at.thing(bx, y + 1, bz, "supply", "barrel[facing=up,open=false]")
        at.trainer(x, y + 1, z, {"lower": 2, "middle": 4, "upper": 6}[name])
    bx, bz = BELLS
    y = deck_at("upper")[4] + 1
    for name, (dx, _, _) in RING.items():
        at.console(bx + dx, y, bz - 3, "bell_" + name, "south", [name.upper(), "Flower bell", "Ring it", "Right-click"])
    at.console(bx + 6, y, bz + 3, "songbook", "west", ["SONGBOOK", "All verses you", "have read", "Right-click"])
    at.thing(bx - 6, y, bz + 3, "supply", "barrel[facing=up,open=false]")
    c = CROWN + 1
    at.trainer(C, c, 48, 3)
    at.thing(C, c, 60, "vault", CHEST.format("north"))
    at.sign(C + 3, c, 52, ["VAULT", "For whoever", "makes the", "tree bloom"], 8)
    at.thing(C + 8, c, 60, "supply", "barrel[facing=up,open=false]")
    at.thing(C - 2, room, C - 2, "secret_hollow", CHEST.format("south"))
    at.thing(C, 15, C - 5, "secret_roots", CHEST.format("south"))
    fx, fy, fz = flower
    at.thing(fx - 3, fy, fz, "secret_bough", CHEST.format("east"))
    for t, level in ((345, 1), (442, 5), (515, 1), (632, 1), (775, 5), (850, 1), (925, 1)):
        x, y, z = step(t)
        while v.get(x, y - 1, z) == "air":                             # onto the very step, wherever rounding put it
            y -= 1
        while v.get(x, y, z) != "air":
            y += 1
        at.trainer(x, y, z, level)
    at.trainer(56, g, 27, 5)


def drape(v, seen):
    """Vines with glow berries under the decks and boughs, and lamps on the walkway. Nothing hangs where somebody walks."""
    r = np.random.default_rng(31)
    bark = np.isin(v.a, [v.b(k) for k in set(BARK + PUR + PLANK)])
    free = (v.a < 0) | (v.a == v.b("air"))
    under = bark & v.sh(free, dy=1) & (v.Y > LAND + 10) & (v.Y < CROWN - 1) & (v.rad(C, C) > 7)
    feet = {(x, z): [] for x, _, z in seen}
    for x, y, z in seen:
        feet[x, z].append(y)
    for x, y, z in np.argwhere(v.rand(under, 0.045, 32)).tolist():
        long = int(r.integers(2, 7))
        if not all(y - k > LAND + 3 and free[x, y - k, z] for k in range(1, long + 2)) or any(y - long - 3 <= f <= y for f in feet.get((x, z), ())):
            continue
        for k in range(1, long + 1):
            v.one(x, y - k, z, VINE_END if k == long else VINE.format("true" if r.random() < 0.3 else "false"))


def lamps(v):
    for t in range(330, 975, 25):                                      # on the parapet
        x, z = (int(round(k)) for k in pol(C, C, out(t) + 2.1, t))
        y = int(np.ceil(rise(t))) + 2
        if v.get(x, y, z) == FENCE:
            v.one(x, y, z, "purpur_block")
            v.one(x, y + 1, z, LANTERN)
    for x in (C - 5, C + 5):
        for z in (4, 14, 24, 34):
            v.put(v.box(x, LAND - 3, z, x, LAND, z), "end_stone_bricks")
            v.put(v.box(x, LAND + 1, z, x, LAND + 2, z), "purpur_pillar[axis=y]")
            v.one(x, LAND + 3, z, LANTERN)


def build():
    global at, floors
    v = Vox(SX, SY, SZ, 24)
    floors = np.zeros(v.s, bool)
    at = Place(NAME, v, "birch", "pink", GLOW)
    land(v)
    plant(v)
    village(v)
    boughs(v)
    walkway(v)
    for name in DECKS:
        deck(v, name)
    bells(v)
    crown(v)
    room = hollow(v)
    roots(v)
    flower = bough(v)
    parapet(v)
    things(v, room, flower)
    lamps(v)
    garden(v)
    print("fences set along the edges:", fences(v))
    u = aired(v)
    seen, _ = walk(tall(u), START, {}, OPEN, ("ladder",))
    drape(v, seen)
    u = aired(v)
    before = u.a.copy()
    print("hidden lights:", lights_over(u, START, OPEN, 11))
    for x, y, z, q in blooms:                                          # in the great flowers, or they would be black until they glow
        for k in range(0, 360, 72):
            ex, ez = pol(x, z, q * 0.62, k + 36)
            hidden(u, int(round(ex)), int(round(y + q * 0.6)), int(round(ez)), 11)
    for a in range(0, 360, 60):                                        # in the crown, and round the bells
        for h, q in ((5, 9), (10, 13)):
            x, z = pol(C, C, q, a + 30)
            hidden(u, int(round(x)), CROWN + h, int(round(z)), 13)
    keep(v, u, before)
    r = np.random.default_rng(3)
    for _ in range(90):                                                # drifting blossoms
        x, y, z = (int(k) for k in (r.uniform(12, 100), r.uniform(36, 100), r.uniform(12, 100)))
        if v.get(x, y, z) is None and np.hypot(x - C, z - C) > 20:
            v.one(x, y, z, ROD)
    v.connect(FENCE)
    return v


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:end_highlands"], -LAND, project_start_to_heightmap="WORLD_SURFACE_WG")
    path = RES / "worldgen/structure_set/end_expeditions.json"         # the set every End expedition shares (hollow_moon.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/tree_grunt.json", npc(["Bough Scout Reed", "Bough Scout Ivy", "Bough Scout Ash", "Bough Scout Willow", "Bough Scout Laurel", "Bough Scout Birch", "Bough Scout Myrtle"], 3, pool(2, 3, [
        ("gloom", 8), ("weepinbell", 8), ("ivysaur", 6), ("swadloon", 8), ("beedrill", 8), ("butterfree", 8), ("roselia", 8), ("ariados", 6), ("whirlipede", 6)])))
    for who, name, team in (("hazel", "Ranger Hazel", (("vileplume", 8), ("victreebel", 8), ("tangrowth", 8), ("exeggutor", 6), ("ludicolo", 5))),
                            ("linden", "Ranger Linden", (("scizor", 8), ("heracross", 8), ("vespiquen", 8), ("galvantula", 6), ("yanmega", 6))),
                            ("bramble", "Ranger Bramble", (("roserade", 8), ("drapion", 8), ("ferrothorn", 8), ("scolipede", 6), ("toxicroak", 6)))):
        write_json(RES / f"npcs/tree_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/tree_head.json", npc(["Elder Yarrow"], 5, {"type": "simple", "pokemon": [
        "leavanny level=58", "volcarona level=60", "roserade level=60", "breloom level=58", "scizor level=60", "venusaur level=62"]}))
    folk = npc(["Villager"], 1, {"type": "simple", "pokemon": ["oddish level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/tree_folk.json", folk)
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("oddish", "common", "15-32", 900.0), ("sewaddle", "common", "15-32", 700.0), ("combee", "common", "15-32", 700.0),
                                            ("roselia", "uncommon", "18-35", 300.0), ("heracross", "uncommon", "30-42", 150.0), ("tropius", "rare", "36-42", 40.0))]})


def faults(v, u, seen):
    """What the mod and the players count on."""
    wrong = []
    for i in range(0, 691):                                            # nothing stands in the middle of the walkway, three wide
        for off in (-0.9, 0, 0.9):
            x, y, z = step(298 + i, off) if 298 + i <= 984 else step(984, off)
            if not any((x, y + d, z) in seen for d in (-1, 0, 1)):
                wrong.append((f"the walkway is blocked at {298 + i} degrees by {u.get(x, y, z)}", (x, y, z)))
    vault = at.used["vault"][0]
    for verse, block in HEART.items():                                 # WorldtreeVenue looks for them this far round the vault
        cells = np.argwhere(v.a == v.b(block))
        far = np.abs(cells - np.array(vault))
        if not len(cells) or far[:, [0, 2]].max() > 62 or (cells[:, 1] - vault[1]).min() < -46 or (cells[:, 1] - vault[1]).max() > 26:
            wrong.append((f"flowers of verse {verse} out of the mod's reach", vault))
        print(f"verse {verse} lights {len(cells)} blocks")
    return wrong + [("open edge", c) for c in edges(u, seen)]


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "birch_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    u = aired(v)
    seen, lost = walk(tall(u), START, at.used, OPEN, ("ladder",))
    lost += faults(v, u, seen)
    print("cells a player can walk:", len(seen), "| wrong:", len(lost), lost[:12] or "nothing")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
