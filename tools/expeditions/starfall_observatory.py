"""The Starfall Observatory (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/starfall_observatory.py
A domed observatory on its own End island, in the middle of an orrery whose planets are Poke Balls. Front is z = 0. Angles run clockwise seen from above:
270 is the front, 90 the back, 0 a visitor's left. [--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, hidden, lights_over, npc, pol, pool, ramp, road, skirt, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "starfall_observatory"
SX, SY, SZ = 112, 84, 112
LAND = 24                                                              # the island's top: where the End's own ground should be
C = 56                                                                 # the middle, both ways
HALL, GALLERY, DOME = 26, 34, 43                                       # the three floors
SUN = np.array([56.0, 53.0, 56.0])                                     # the great sun, and the middle of the three orbits
RI, RO = 18, 20.4                                                      # the drum's wall
TOWER = 68                                                             # z of the telescope's tower, on the dome's floor
LIB = (34, 87)                                                         # the library
START = (56, LAND + 1, 3)

ES = ["end_stone", "end_stone", "end_stone", "end_stone_bricks", "end_stone"]
EB = ["end_stone_bricks", "end_stone_bricks", "end_stone", "end_stone_bricks"]
PUR = ["purpur_block", "purpur_block", "purpur_pillar[axis=y]", "purpur_block"]
RED = ["red_concrete", "red_nether_bricks", "red_concrete", "red_terracotta"]
BLUE = ["blue_concrete", "lapis_block", "blue_concrete"]
WHITE = ["smooth_quartz", "quartz_block", "calcite", "quartz_bricks"]
BLACK = ["black_concrete", "polished_blackstone", "black_concrete"]
CU = [f"waxed_{k}_cut_copper" for k in ("oxidized", "weathered", "oxidized", "exposed")]
GOLD = ["gold_block", "raw_gold_block", "gold_block"]
GLOW = "pearlescent_froglight[axis=y]"
ROD = "end_rod[facing=up]"
FENCE = "warped_fence"
LANTERN = "lantern[hanging=false,waterlogged=false]"
CHEST = "chest[facing={},type=single,waterlogged=false]"

# What ObservatoryVenue in the mod draws anew for each player. It finds these blocks by their kind, so nothing else here may be made of them.
DARK_SUN = "yellow_terracotta"
STAR, LINE, NIGHT = "light_blue_concrete", "blue_concrete", "black_terracotta"
BULB = {who: f"waxed_{kind}copper_bulb[lit=false,powered=false]" for who, kind in (("east", ""), ("south", "exposed_"), ("west", "weathered_"))}
# The little orrery over the hall: a planet's ring, how far out it stands and how big it is. StarfallObservatory.Planet in the mod has the same numbers.
RINGS = {"inner": (3.6, 1.5, "gold_block"), "middle": (7.0, 1.5, "waxed_oxidized_copper"), "outer": (10.6, 2.0, "purpur_block")}
STOPPED = {"inner": 0, "middle": 3, "outer": 5}
# The constellations in the order a planet passes them; the first stands at 22.5 degrees. As someone in the hall sees them.
HOUSES = (
    ("URSARING", "the Great Bear", ("*......", "+*.....", "..+*...", "...*++*", "...+..+", "...*++*", ".......")),
    ("SWANNA", "the Swan", ("...*...", "...+...", "*++*++*", "...+...", "...+...", "...*...", ".......")),
    ("PYROAR", "the Lion", ("..*+*..", "..+....", "..*+++*", "..+...+", "..*++.*", "*+....+", "......*")),
    ("DRAPION", "the Scorpion", ("*.*....", ".*.....", ".+.....", ".*....*", "..+...+", "..*+*+*", ".......")),
    ("KINGLER", "the Crab", ("*.....*", ".+...+.", "..*+*..", "...+...", "..+*+..", ".+...+.", "*.....*")),
    ("DRAGONAIR", "the Dragon", ("**.....", "**.....", "..+....", "..*+*..", ".....+.", "..*++*.", ".*.....")),
    ("RAPIDASH", "the Winged Horse", ("....*.*", "....+*.", "*++*+..", "+..+...", "*++*...", "+...+..", "*....*.")),
    ("TAUROS", "the Bull", ("*.....*", "+.....+", ".*...*.", "..+.+..", "...*...", "...+...", "...*...")),
)
house_angle = lambda i: 22.5 + 45 * i
# The three great orbits: how they lean, how far out they run, what they are made of, whose power lights them, and their planets (angle, size, kind).
ORBITS = (((0.18, 0.10), 27, GOLD, "west", ((240, 3.6, "poke"),)),
          ((-0.42, 0.20), 37, CU, "east", ((285, 5.0, "great"), (150, 2.6, "poke"))),
          ((0.30, -0.46), 47, ["purpur_pillar[axis=y]", "purpur_block", "gold_block"], "south", ((16, 6.4, "ultra"), (222, 5.0, "poke"))))
PYLONS = {"east": 330, "south": 90, "west": 210}
at = None


def on_orbit(lean, r, deg):
    """The point of a leaning orbit in this direction."""
    dx, dz = np.cos(np.radians(deg)), np.sin(np.radians(deg))
    k = -(lean[0] * dx + lean[1] * dz)
    q = r / np.hypot(1, k)
    return np.array([SUN[0] + q * dx, SUN[1] + q * k, SUN[2] + q * dz])


def turned(a, b):
    """How far apart two directions are, -180 to 180."""
    return (a - b + 180) % 360 - 180


def slab(v, x, z, h2, body, seed_block):
    """A step of a curved stair, in half blocks: h2 = 2 x floor height."""
    h = h2 // 2
    for y in range(h - 1, h + 1):
        v.one(x, y, z, body[(x * 7 + z * 13 + y) % len(body)])
    if h2 % 2:
        v.one(x, h + 1, z, seed_block + "_slab[type=bottom,waterlogged=false]")
    return h + (1 if h2 % 2 else 0)


def curved_stair(v, a0, a1, r0, r1, low, high, rail):
    """A stair round the middle from a0 up to a1, with a fence along the side at radius rail."""
    q, ang = v.rad(C, C)[:, 0, :], np.degrees(np.arctan2(v.Z - C, v.X - C))[:, 0, :] % 360
    along = turned(ang, a0) / (a1 - a0)
    height = lambda x, z: int(round(2 * (low + (high - low) * np.clip(along[x, z], 0, 1))))
    cells = [tuple(c) for c in np.argwhere((q >= r0) & (q <= r1) & (along >= 0) & (along <= 1))]
    cells = [(x, z) for x, z in cells if q[x, z] < RO or q[x, z] > 21.6 or v.get(x, height(x, z) // 2 + 2, z) in (None, "air")]       # the drum's pilasters stay
    for x, z in cells:
        h = height(x, z) // 2
        v.put(v.box(x, h + 1, z, x, h + 5, z), "air")
    for x, z in cells:
        top = slab(v, x, z, height(x, z), PUR if (x + z) % 3 else EB, "purpur")
        if abs(q[x, z] - rail) <= 0.72:
            v.one(x, top, z, "purpur_block")
            v.one(x, top + 1, z, FENCE)


def land(v):
    v.island((C, LAND, C), 55, 54, 15, ES, None, 2, 0.25)
    skirt(v, LAND)


def orrery(v):
    """The great orbits and their planets, seen from far away; the outermost can be walked on."""
    kinds = {"poke": (RED, WHITE, BLACK), "great": (BLUE, WHITE, BLACK), "ultra": (["black_concrete", "polished_blackstone", "yellow_concrete"], WHITE, ["yellow_concrete", "gold_block"])}
    A = v.ang(C, C)
    for i, (lean, r, body, who, planets) in enumerate(ORBITS):
        ring = v.torus(SUN, r, 1.35 if r == 47 else 1.15, (lean[0], 1, lean[1])) & ~v.solid()
        if r == 47:                                                    # broken where it hung over the road, or it would hide the dome from whoever arrives
            ring &= ~((A > 246 + (v.noise(3, 19) - 0.5) * 5) & (A < 298))
        v.paint(ring, body, 5, 0.4, 11 + i)
        v.put(ring & (A % 15 < 60 / r), BULB[who])
        for deg, q, kind in planets:
            p = on_orbit(lean, r, deg)
            top, bottom, band = kinds[kind]
            face = np.array([p[0] - C, 0, p[2] - C]) if deg != 285 else np.array([0, 0, -1.0])
            v.pokeball(p, q, top, bottom, band, [GLOW], axis=face / np.linalg.norm(face))


def pylons(v):
    """Each carries the copper orbit where it stands, so each has its own height."""
    lean, r = ORBITS[1][0], ORBITS[1][1]
    for who, deg in PYLONS.items():
        p = on_orbit(lean, r, deg)
        x, z, top = int(round(p[0])), int(round(p[2])), int(round(p[1])) - 2
        v.paint(v.box(x - 4, LAND - 4, z - 4, x + 4, LAND, z + 4), EB, 3, 0.4, 14)
        v.put(v.box(x - 7, LAND + 1, z - 7, x + 7, LAND + 5, z + 7) & (np.hypot(v.X - x, v.Z - z) <= 7.4) & ~v.solid(), "air")
        for y in range(LAND + 1, top + 1):
            w = 2.4 - (y - LAND) * 0.7 / (top - LAND)
            shaft = (abs(v.X - x) <= w) & (abs(v.Z - z) <= w) & (v.Y == y)
            v.paint(shaft, PUR if (y - LAND) % 8 else GOLD, 4, 0.3, 15)
            if (y - LAND) % 8 == 4:
                v.put(v.skin(shaft) & (abs(abs(v.X - x) - abs(v.Z - z)) >= 1), BULB[who])
        v.paint(v.box(x - 2, top - 1, z - 2, x + 2, top, z + 2) & ~v.torus(SUN, r, 1.15, (lean[0], 1, lean[1])), GOLD, 3, 0.4, 16)


def drum(v):
    R, A = v.rad(C, C), v.ang(C, C)
    v.paint(v.cyl(C, C, 27.5, LAND - 3, LAND + 1), EB, 5, 0.4, 1)
    v.paint(v.cyl(C, C, 26, LAND, HALL), EB, 5, 0.4, 1)
    v.paint(v.ring(C, C, 25, 26, HALL, HALL), PUR, 4, 0.5, 2)
    v.put(v.cyl(C, C, 28.5, HALL + 1, HALL + 5) | v.ring(C, C, 26, 28.5, LAND + 2, HALL), "air")
    v.put(v.ring(C, C, 27.5, 28.5, LAND + 1, LAND + 1), "air")
    v.put(v.cyl(C, C, RI, HALL + 1, DOME - 2), "air")
    v.pokeball_disc(C, C, 17.9, HALL, RED, WHITE, BLACK, [GLOW], ["gold_block"])
    wall = v.ring(C, C, RI, RO, HALL + 1, DOME)
    v.paint(wall, EB, 5, 0.4, 3)
    # sixteen bays: tall windows and the eight constellations take turns
    bay = np.radians(turned(A, np.round(A / 22.5) * 22.5)) * RI
    tall_one = np.round(A / 22.5) % 2 == 0
    arch = np.maximum(0, abs(bay) - 0.8) * 1.4
    win = wall & (abs(bay) <= 2.4) & (tall_one & (v.Y >= HALL + 3) & (v.Y <= DOME - 3 - arch) | ~tall_one & (v.Y >= HALL + 2) & (v.Y <= HALL + 6 - arch))
    v.put(win, "air")
    glass = win & (R > 18.7) & (R < 19.8)
    v.put(glass, "purple_stained_glass")
    v.put(glass & (v.noise(4, 4) > 0.62), "magenta_stained_glass")
    v.paint(v.ring(C, C, RO, 21.6, HALL, DOME) & (abs(bay) > 2.9), PUR, 4, 0.3, 4)
    v.paint(v.ring(C, C, RI, 22.2, DOME - 1, DOME + 1), PUR, 4, 0.4, 5)
    for i, (_, _, picture) in enumerate(HOUSES):
        u = np.round(np.radians(turned(A, house_angle(i))) * RI)
        panel = (abs(turned(A, house_angle(i))) < 11.4) & (R >= RI) & (R < RI + 1.5)
        for row, line in enumerate(picture):
            for col, mark in enumerate(line):
                v.put(panel & (u == col - 3) & (v.Y == GALLERY + 8 - row), {"*": STAR, "+": LINE, ".": NIGHT}[mark])


def inside(v):
    R, A = v.rad(C, C), v.ang(C, C)
    # the dome's floor
    floor = v.cyl(C, C, RI + 0.5, DOME - 1, DOME)
    v.paint(floor, ["end_stone_bricks", "purpur_block", "end_stone_bricks"], 4, 0.4, 20)
    v.put(floor & (v.Y == DOME) & (abs(turned(A, np.round(A / 45) * 45)) * R < 45) & (R > 5) & (R < 16), "gold_block")
    v.put(v.ring(C, C, 15.6, 16.8, DOME, DOME), "purpur_block")
    v.paint(v.cyl(C, C, 5, DOME, DOME), BLACK, 3, 0.3, 21)
    v.put(v.ring(C, C, 4, 5, DOME, DOME), "gold_block")
    # the gallery round the back of the hall, and two stairs up to it from beside the door
    back = abs(turned(A, 90)) <= 99
    ring = v.ring(C, C, 13.4, RI, GALLERY - 1, GALLERY) & back
    v.paint(ring, PUR, 4, 0.4, 22)
    v.put(ring & (v.Y == GALLERY - 1) & (A % 22.5 < 4) & (R < 15), GLOW)
    v.put(v.ring(C, C, 13.4, 14.5, GALLERY + 1, GALLERY + 1) & back, FENCE)
    v.put((R > 13.4) & (R < RI) & (v.Y == GALLERY + 1) & (abs(abs(turned(A, 90)) - 97.4) < 1.6) & (R < 14.9), FENCE)
    curved_stair(v, 300, 369, 14.9, RI - 0.05, HALL, GALLERY, 14.9)
    curved_stair(v, 240, 171, 14.9, RI - 0.05, HALL, GALLERY, 14.9)
    # the pillar and the little orrery
    v.paint(v.cyl(C, C, 1.6, HALL + 1, DOME - 2), PUR, 3, 0.4, 8)
    v.paint(v.cyl(C, C, 3.4, HALL + 1, HALL + 1) | v.cyl(C, C, 2.4, HALL + 2, HALL + 2) | v.cyl(C, C, 2.6, DOME - 3, DOME - 2), GOLD, 3, 0.4, 9)
    y = GALLERY + 1
    v.put(v.ell((C, y, C), 2.2), DARK_SUN)
    for name, (r, q, body) in RINGS.items():
        v.put((abs(R - r) <= 0.6) & (v.Y == y), body)
    for deg in range(0, 360, 90):
        for r in range(2, 11):
            x, z = pol(C, C, r, deg)
            if v.get(round(x), y, round(z)) == "air":
                v.one(x, y, z, f"iron_bars")
    # the door
    door = (abs(v.X - C) <= 3) & (v.Z < C) & (v.Y > HALL) & (v.Y <= HALL + 9 - np.maximum(0, abs(v.X - C) - 1) * 1.2) & (R > RI - 0.5) & (R < 23)
    frame = v.grow(door, 1) & (v.Z < C) & (R >= RI) & (R < 22.3) & (v.Y > HALL)
    v.paint(frame, GOLD, 3, 0.3, 23)
    v.put(door, "air")


def planet(v, name, house):
    """A planet of the little orrery at its constellation, for pictures: in the game ObservatoryVenue draws the same shape for every player."""
    r, q, _ = RINGS[name]
    x, z = pol(0, 0, r, house_angle(house))
    x, z, y, k = C + int(np.floor(x + 0.5)), C + int(np.floor(z + 0.5)), GALLERY + 1, int(q)
    top = {"inner": "red_concrete", "middle": "blue_concrete", "outer": "black_concrete"}[name]
    for dx in range(-k, k + 1):
        for dy in range(-k, k + 1):
            for dz in range(-k, k + 1):
                if dx * dx + dy * dy + dz * dz <= q * q:
                    v.one(x + dx, y + dy, z + dz, top if dy > 0 else ("yellow_concrete" if name == "outer" else "gray_concrete") if dy == 0 else "white_concrete")


def dome(v):
    A, D = v.ang(C, C), v.dist((C, DOME + 1, C))
    v.put((D < RI) & (v.Y > DOME), "air")
    shell = (D >= RI) & (D <= RO) & (v.Y > DOME)
    broken = (abs(turned(A, 285)) + (v.noise(6, 9) - 0.5) * 40 < 62) & (v.Y > DOME + 3)
    v.put(shell & broken, "air")
    v.paint(shell & ~broken, CU, 6, 0.45, 6)
    v.put(shell & ~broken & (A % 30 > 12) & (A % 30 < 23) & (v.Y > DOME + 5) & (v.Y < DOME + 13), "light_blue_stained_glass")
    v.paint((D >= RI - 0.4) & (D <= RO + 0.7) & (v.Y > DOME) & (A % 30 < 5.5) & ~(broken & (v.Y > DOME + 10)), GOLD, 4, 0.3, 7)
    # it floats: Altair looks out under it to both doors, and there is room to battle
    v.put(v.ell(SUN, 5.2) & (v.Y > SUN[1] - 5.1), DARK_SUN)
    # the telescope on its round tower, with the vault under it
    v.paint(v.cyl(C, TOWER, 4.3, DOME + 1, DOME + 6), EB, 3, 0.4, 24)
    v.paint(v.ring(C, TOWER, 3.7, 4.8, DOME + 6, DOME + 6), PUR, 3, 0.4, 25)
    v.put(v.cyl(C, TOWER, 3.1, DOME + 1, DOME + 5), "air")
    v.put(v.box(C - 1, DOME + 1, TOWER - 5, C + 1, DOME + 3, TOWER - 2), "air")
    v.put(v.box(C - 1, DOME + 4, TOWER - 5, C + 1, DOME + 4, TOWER - 4) & v.solid(), "gold_block")
    low, high = np.array([53.6, DOME + 9.4, 68.6]), np.array([70.0, DOME + 24.0, 61.0])
    v.put(v.tube([low + (high - low) * 0.45, high], 3.0) & (v.solid()) & (v.Y > DOME + 9), "air")
    v.paint(v.tube([low, high], [1.3, 1.9, 2.3]), CU, 4, 0.4, 26)
    for t in (0.12, 0.5, 0.97):
        p = low + (high - low) * t
        v.paint(v.tube([p, p + (high - low) * 0.05], 2.0 + 0.8 * t), GOLD, 3, 0.3, 27)
    end = high + (high - low) * 0.05
    v.put(v.tube([end, end + (high - low) * 0.01], 1.7), "light_blue_stained_glass")
    for s in (-1, 1):                                                  # the fork it swings in
        v.put(v.tube([(57 + s * 1.2, DOME + 7, 67.5 + s * 2.4), (58 + s * 1.0, DOME + 13, 66.6 + s * 2.4)], 0.6), "waxed_oxidized_copper")
    for y in range(DOME + 1, DOME + 7):
        v.one(C, y, TOWER + 4, "end_stone_bricks")
        v.one(C, y, TOWER + 5, "ladder[facing=south,waterlogged=false]")
    v.put(v.box(C, DOME + 7, TOWER + 2, C, DOME + 9, TOWER + 5), "air")


def outer_stairs(v):
    """From the back of the gallery, round the outside of the drum, up to the dome."""
    R, A = v.rad(C, C), v.ang(C, C)
    v.put(v.box(C - 1, GALLERY + 1, C + 16, C + 1, GALLERY + 3, C + 23), "air")
    deck = v.ring(C, C, RI, 25.6, GALLERY - 1, GALLERY) & (abs(turned(A, 90)) <= 9)
    v.paint(deck, PUR, 4, 0.4, 30)
    v.put(v.ring(C, C, 21.6, 25.6, GALLERY + 1, GALLERY + 5) & (abs(turned(A, 90)) <= 9), "air")
    v.put(v.ring(C, C, 24.7, 25.6, GALLERY + 1, GALLERY + 1) & (abs(turned(A, 90)) <= 9), FENCE)
    for s in (1, -1):
        curved_stair(v, 90 + s * 9, 90 + s * 78, RO, 25.6, GALLERY, DOME, 25.1)
        a = 90 + s * 87
        deck = v.ring(C, C, RO, 25.6, DOME - 1, DOME) & (abs(turned(A, a)) <= 9)
        v.paint(deck, PUR, 4, 0.4, 30)
        v.put(v.ring(C, C, 21.6, 25.6, DOME + 1, DOME + 5) & (abs(turned(A, a)) <= 9), "air")
        v.put(v.ring(C, C, 24.7, 25.6, DOME + 1, DOME + 1) & (abs(turned(A, a)) <= 9), FENCE)
        v.put(v.ring(C, C, 21.6, 25.6, DOME + 1, DOME + 1) & (abs(turned(A, 90 + s * 94.6)) <= 1.6), FENCE)
        side = v.X < C if s > 0 else v.X > C
        z = C + 23 * np.sin(np.radians(a))
        door = side & (abs(v.Z - round(z)) <= 1) & (R > 16.5) & (R < 22.4)
        v.paint(v.grow(door & (v.Y > DOME) & (v.Y <= DOME + 4), 1) & (R > RI - 0.4) & (R < 22.4) & (v.Y > DOME), GOLD, 3, 0.3, 31)
        v.put(door & (v.Y > DOME) & (v.Y <= DOME + 4), "air")
        v.put(door & (v.Y == DOME), "purpur_block")
        for k in (12, 34, 56, 78, 94):                                 # what carries them
            x, z = pol(C, C, 25.1, 90 + s * k)
            x, z = int(round(x)), int(round(z))
            y = max(j for j in range(GALLERY - 2, DOME + 1) if v.get(x, j, z) not in (None, "air", FENCE)) if v.get(x, GALLERY - 1, z) or k > 9 else GALLERY - 1
            low = min(j for j in range(GALLERY - 2, y + 1) if v.get(x, j, z) not in (None, "air", FENCE))
            v.put(v.box(x, HALL + 1, z, x, low - 1, z), "purpur_pillar[axis=y]")
            v.one(x, low - 1, z, "gold_block")


def library(v):
    x, z = LIB
    g = LAND
    v.paint(v.cyl(x, z, 8.6, g - 3, g), EB, 4, 0.4, 40)
    v.put(v.cyl(x, z, 9.6, g + 1, g + 6), "air")
    v.paint(v.ring(x, z, 5.8, 7.2, g + 1, g + 7), EB, 3, 0.4, 41)
    for a in range(0, 360, 45):
        px, pz = pol(x, z, 7.4, a + 22.5)
        v.put(v.box(round(px), g + 1, round(pz), round(px), g + 7, round(pz)), "purpur_pillar[axis=y]")
    v.put(v.cyl(x, z, 5.8, g + 1, g + 7), "air")
    v.paint(v.cyl(x, z, 5.8, g, g), ["stripped_dark_oak_log[axis=x]", "dark_oak_planks", "dark_oak_planks"], 3, 0.3, 42)
    v.paint(v.ring(x, z, 5.6, 8.0, g + 7, g + 7), PUR, 3, 0.4, 43)
    cap = v.ell((x, g + 7, z), (7.0, 5.4, 7.0)) & (v.Y > g + 7)
    v.paint(v.skin(cap), CU, 4, 0.4, 44)
    v.put(cap & ~v.skin(cap), "air")
    v.one(x, g + 13, z, "gold_block")
    v.one(x, g + 14, z, ROD)
    v.one(x, g + 11, z, "chain[axis=y]")
    v.one(x, g + 10, z, "chain[axis=y]")
    v.one(x, g + 9, z, "sea_lantern")
    shelves = v.ring(x, z, 4.7, 5.8, g + 1, g + 5)
    v.put(shelves, "bookshelf")
    v.put(shelves & (v.Y == g + 3) & (v.rand(shelves, 0.3, 45)), "chiseled_bookshelf[facing=north,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=false,slot_3_occupied=true,slot_4_occupied=false,slot_5_occupied=true]")
    v.put(v.box(x - 1, g + 1, z - 8, x + 1, g + 3, z - 4), "air")      # the door looks towards the dome
    v.put(v.box(x - 1, g + 4, z - 7, x + 1, g + 4, z - 6), "gold_block")
    # a bookcase in the room, and behind it the way down to the archive
    v.put(v.box(x - 2, g + 1, z + 2, x + 3, g + 4, z + 2), "bookshelf")
    v.paint(v.box(x - 4, g - 7, z - 3, x + 3, g - 1, z + 5), EB, 3, 0.4, 46)
    v.put(v.box(x - 3, g - 5, z - 2, x + 2, g - 2, z + 3), "air")
    v.put(v.box(x - 3, g - 5, z - 2, x - 3, g - 3, z + 1), "bookshelf")
    v.one(x - 2, g - 2, z - 2, "lantern[hanging=true,waterlogged=false]")
    v.put(v.box(x + 1, g - 5, z + 4, x + 1, g, z + 4), "end_stone_bricks")
    for y in range(g - 5, g + 1):
        v.one(x + 1, y, z + 3, "ladder[facing=north,waterlogged=false]")


def path(v, stops, half=1.5):
    """A paved way over the island's own ground."""
    line = v.tube([(x, LAND, z) for x, z in stops], half + 0.4)
    foot = line.any(axis=1)[:, None, :]
    v.put(foot & (v.Y > LAND) & (v.Y <= LAND + 4) & (v.rad(C, C) > 27.5) & (v.rad(*LIB) > 7.6), "air")
    v.paint(foot & (v.Y <= LAND) & (v.Y >= LAND - 2) & (v.rad(C, C) > 27.5), EB, 4, 0.4, 50)


def chorus(v, x, y, z, h, r):
    """A small chorus plant. It only branches at the very top: anywhere else the game itself would break it. Its joints are written out, because a template does not connect them."""
    arms = {(1, 0): ("east", "west"), (-1, 0): ("west", "east"), (0, 1): ("south", "north"), (0, -1): ("north", "south")}

    def plant(*on):
        return "chorus_plant[" + ",".join(f"{d}={'true' if d in on else 'false'}" for d in ("down", "east", "north", "south", "up", "west")) + "]"

    use = [list(arms)[i] for i in r.permutation(4)[:int(r.integers(1, 4))]]
    for i in range(h - 1):
        v.one(x, y + i, z, plant("down", "up"))
    v.one(x, y + h - 1, z, plant("down", *(arms[a][0] for a in use)))
    for i, (dx, dz) in enumerate(use):
        v.one(x + dx, y + h - 1, z + dz, plant(arms[dx, dz][1], "up"))
        if i == 0:
            v.one(x + dx, y + h, z + dz, plant("down", "up"))
        v.one(x + dx, y + h + (i == 0), z + dz, "chorus_flower[age=5]")


def garden(v):
    r = np.random.default_rng(60)
    soil = v.b("end_stone")
    for _ in range(900):
        a, q = r.uniform(0, 360), r.uniform(31, 48)
        x, z = (int(round(k)) for k in pol(C, C, q, a))
        column = np.argwhere(v.a[x, :LAND + 3, z] >= 0)
        if not len(column):
            continue
        y = int(column.max())
        around = v.a[x - 2:x + 3, y + 1:y + 10, z - 2:z + 3]
        if v.a[x, y, z] == soil and (around < 0).all() and abs(x - C) > 8:
            chorus(v, x, y + 1, z, int(r.integers(2, 5)), r)


def lamp(v, x, z):
    ground = np.argwhere(v.a[x, :LAND + 1, z] >= 0)
    y = int(ground.max()) if len(ground) else LAND - 4
    v.put(v.box(x, y + 1, z, x, LAND + 4, z), "air")
    v.put(v.box(x, y + 1, z, x, LAND + 2, z), "purpur_pillar[axis=y]")
    v.one(x, LAND + 3, z, LANTERN)


def to_the_ring(v):
    """Where the outermost orbit comes down to the island: broken steps up to its broken end, on the side away from the road."""
    for i, (x, z) in enumerate(((85, 22), (87, 22), (87, 20), (87, 18), (85, 17), (83, 16), (81, 15), (79, 15), (77, 15), (76, 16), (76, 18))):
        v.paint(v.box(x - 1, LAND - 7, z - 1, x, LAND - 3 + i, z), ES + ["purpur_block"], 3, 0.5, 65)
        v.put(v.box(x - 1, LAND - 2 + i, z - 1, x, LAND + 1 + i, z) & ~v.torus(SUN, 47, 1.35, (0.30, 1, -0.46)), "air")


def outermost_planet(v):
    """The Ultra Ball on the outermost orbit is hollow, and the orbit runs right through its wall."""
    lean, r, _, _, planets = ORBITS[2]
    deg, q, _ = planets[0]
    p = on_orbit(lean, r, deg)
    floor = int(round(p[1])) - 2
    D = v.dist(p)
    v.put((D < q - 1.3) & (v.Y > floor), "air")
    v.paint((D < q - 1) & (v.Y == floor), ["polished_blackstone", "black_concrete", "purpur_block"], 3, 0.4, 66)
    for a in np.arange(deg - 10, deg - 4, 0.4):
        x, y, z = on_orbit(lean, r, a)
        v.put(v.box(round(x) - 1, round(y) + 2, round(z) - 1, round(x) + 1, round(y) + 4, round(z) + 1) & (D < q + 1.5), "air")
    x, z = int(round(p[0])), int(round(p[2]))
    at.thing(x, floor + 1, z + 3, "secret_planet", CHEST.format("north"))
    v.one(x + 3, floor + 1, z, "sea_lantern")
    v.one(x - 3, floor + 1, z + 1, "sea_lantern")


def board(v, x0, x1, y0, y1, z):
    """A star chart on a wall that looks north."""
    r = np.random.default_rng(x0)
    v.put(v.box(x0, y0, z, x1, y1, z), "blue_wool")
    for _ in range((x1 - x0) * 2):
        v.one(int(r.integers(x0, x1 + 1)), int(r.integers(y0, y1 + 1)), z, "white_wool" if r.random() < 0.6 else "yellow_wool")


def things(v):
    g, h, up, d = LAND + 1, HALL + 1, GALLERY + 1, DOME + 1
    for x in (52, 60):
        at.console(x, g, 9, "briefing", "north", ["STARFALL", "OBSERVATORY", "Notice board", "Right-click"])
    # ---- the student's camp beside the road
    v.put(v.box(61, g, 14, 73, g + 4, 24), "air")
    v.paint(v.box(61, LAND - 3, 14, 73, LAND, 24), ["end_stone", "end_stone_bricks", "end_stone"], 3, 0.4, 70)
    for k in range(1, 5):                                              # and no cliff round it
        v.paint(v.box(61, LAND - k - 3, 14 - k, 73 + k, LAND - k, 24 + k) & (v.a < 0), ES, 3, 0.4, 70 + k)
    for i in range(3):
        v.put(v.box(69, g + i, 18 + i, 72, g + i, 18 + i) | v.box(69, g + i, 23 - i, 72, g + i, 23 - i), "purple_wool" if i < 2 else "yellow_wool")
    v.one(71, g, 20, LANTERN)
    v.one(67, g, 22, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    v.one(67, g, 16, "warped_fence")                                   # a little telescope of their own
    v.one(67, g + 1, 16, "lightning_rod[facing=south,powered=false,waterlogged=false]")
    at.console(65, g, 19, "folk_student", "west", ["TYCHO", "Student", "", "Right-click"])
    at.trainer(64, g, 17, 7)
    # ---- the charts
    board(v, 61, 63, h + 2, h + 4, 40)
    at.console(62, h, 41, "chart_1", "south", ["STAR CHART 1", "Where a planet", "belongs", "Right-click"])
    at.console(LIB[0], g, LIB[1] + 1, "chart_2", "north", ["STAR CHART 2", "Where a planet", "belongs", "Right-click"])
    at.console(68, up, 68, "chart_3", "north", ["STAR CHART 3", "Where a planet", "belongs", "Right-click"])
    # ---- the gears, at the back of the gallery: whoever turns them looks at the planets
    for x, name, title in ((52, "outer", "ULTRA PLANET"), (56, "middle", "GREAT PLANET"), (60, "inner", "POKE PLANET")):
        at.console(x, up, 70, "gear_" + name, "south", [title, name.capitalize() + " ring", "Turn the gear", "Right-click"])
        for dx in (-1, 1):
            v.one(x + dx, up, 70, FENCE)
    for i, (name, sky, _) in enumerate(HOUSES):
        x, z = (int(round(k)) for k in pol(C, C, 16.9, house_angle(i)))
        if v.get(x, GALLERY, z) == "air":
            v.put((v.rad(C, C) >= 16.4) & (v.rad(C, C) <= RI) & (abs(turned(v.ang(C, C), house_angle(i))) < 4) & (v.Y == GALLERY), "purpur_slab[type=top,waterlogged=false]")
            v.one(x, GALLERY, z, "purpur_block")
        at.sign(x, up, z, [name, sky], int(round((house_angle(i) + 90) / 22.5)) % 16)
    at.sign(C + 2, d, 63, ["VAULT", "For whoever", "wakes the sun"], 8)
    at.sign(C + 4, h, 39, ["THE GREAT ORRERY", "Stairs up to", "the gears", "left and right"], 8)
    at.thing(C, d, 70, "vault", CHEST.format("north"))
    for x in (C - 2, C + 2):
        v.one(x, d, 70, GLOW)
    at.thing(C - 2, DOME + 7, 70, "secret_lens", CHEST.format("north"))
    at.thing(LIB[0] - 2, g - 6, LIB[1] + 3, "secret_shelf", CHEST.format("north"))
    for x, y, z in ((72, g, 16), (45, h, 63), (LIB[0] + 3, g, LIB[1] - 1), (39, up, 60), (69, d, 63), (20, g, 40)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    for who, deg, level in (("east", 330, 2), ("south", 90, 4), ("west", 210, 6)):
        x, z = (int(round(k)) for k in pol(C, C, 31 if who == "south" else 30.4, deg + (0 if who == "south" else -4 if who == "east" else 4)))
        at.trainer(x, g, z, level)
    for (x, y, z), level in (((56, g, 24), 5), ((56, h, 45), 1), ((76, h, 71), 5), ((36, h, 69), 5), ((LIB[0] - 2, g, LIB[1] - 1), 1), ((66, up, 70), 1), ((C, d, 62), 3)):
        at.trainer(x, y, z, level)


def build():
    global at
    v = Vox(SX, SY, SZ, 21)
    at = Place(NAME, v, "warped", "light_blue", GLOW)
    land(v)
    drum(v)
    inside(v)
    dome(v)
    outer_stairs(v)
    orrery(v)
    pylons(v)
    library(v)
    for who, deg in PYLONS.items():
        path(v, [pol(C, C, 26, deg), pol(C, C, 32, deg)], 2)
    path(v, [pol(C, C, 26, 122), (36, 78), (34, 78)])
    path(v, [(20, 41), (24, 38), pol(C, C, 31, 212)], 1)
    way = {z: LAND for z in range(1, 29)} | {29: LAND + 1} | {z: HALL for z in range(30, 33)}
    road(v, 52, 60, 0, 0, way, "z", 60, 6, ("end_stone_bricks", "end_stone_bricks", "purpur_block", "end_stone_bricks"), "end_stone_brick")
    to_the_ring(v)
    outermost_planet(v)
    for x, y, z, q in ((7, 38, 62, 5), (104, 66, 26, 5), (102, 32, 100, 6), (12, 52, 102, 5)):
        v.island((x, y, z), q, q, q * 1.6, ES, None, x)
    for deg in range(12, 360, 24):
        x, z = (int(round(k)) for k in pol(C, C, 29, deg))
        if v.get(x, LAND + 1, z) in (None, "air") and abs(x - C) > 6 and min(abs(turned(deg, a)) for a in (90, 126, 210, 330)) > 9:
            lamp(v, x, z)
    things(v)
    for x in (51, 61):
        for z in (4, 14, 20, 26):
            lamp(v, x, z)
    garden(v)
    v.connect(FENCE, "iron_bars")
    print("hidden lights:", lights_over(v, START, OPEN, 11))
    for a in range(0, 360, 45):                                        # round the dark sun and up in the dome
        x, z = pol(C, C, 9, a)
        hidden(v, int(round(x)), 56, int(round(z)), 12)
    return v


OPEN = ("air", "light", "warped_sign")


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:end_highlands"], -LAND, project_start_to_heightmap="WORLD_SURFACE_WG")
    path = RES / "worldgen/structure_set/end_expeditions.json"         # the set every End expedition shares (hollow_moon.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/observatory_grunt.json", npc(["Stargazer Orla", "Stargazer Finn", "Stargazer Vela", "Stargazer Rigel", "Stargazer Nova", "Stargazer Cass"], 3, pool(2, 3, [
        ("solrock", 10), ("lunatone", 10), ("elgyem", 8), ("staryu", 8), ("kirlia", 6), ("gothorita", 6), ("duosion", 6), ("noctowl", 6), ("bronzor", 6)])))
    for who, name, team in (("lyra", "Astronomer Lyra", (("starmie", 8), ("clefable", 8), ("gardevoir", 8), ("altaria", 6), ("ninetales", 5))),
                            ("castor", "Astronomer Castor", (("gothitelle", 8), ("reuniclus", 8), ("beheeyem", 8), ("claydol", 6), ("grumpig", 5))),
                            ("mira", "Astronomer Mira", (("bronzong", 8), ("magnezone", 8), ("porygon2", 8), ("solrock", 6), ("electrode", 6)))):
        write_json(RES / f"npcs/observatory_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/observatory_head.json", npc(["Head Astronomer Altair"], 5, {"type": "simple", "pokemon": [
        "solrock level=58", "lunatone level=58", "alakazam level=60", "starmie level=60", "espeon level=60", "metagross level=62"]}))
    folk = npc(["Student"], 1, {"type": "simple", "pokemon": ["staryu level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/observatory_folk.json", folk)
    # what falls from the stars
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("minior", "common", "15-32", 900.0), ("solrock", "common", "18-35", 700.0), ("elgyem", "common", "15-32", 700.0),
                                            ("staryu", "uncommon", "15-32", 300.0), ("beheeyem", "uncommon", "36-42", 150.0), ("metang", "rare", "36-42", 40.0))]})


def check(v):
    """What the mod counts on: the planets never touch each other or the gallery, wherever they stand."""
    wrong = []
    spots = {}
    for name, (r, q, _) in RINGS.items():
        for i in range(8):
            x, z = (int(np.floor(k + 0.5)) for k in pol(0, 0, r, house_angle(i)))
            k = int(q)
            spots[name, i] = {(x + a, b, z + c) for a in range(-k, k + 1) for b in range(-k, k + 1) for c in range(-k, k + 1) if a * a + b * b + c * c <= q * q}
    for (n, i), a in spots.items():
        for (m, j), b in spots.items():
            if n < m and a & b:
                wrong.append(("planets touch", (n, i, m, j)))
        for x, y, z in a:
            block = (v.get(C + x, GALLERY + 1 + y, C + z) or "").partition("[")[0]
            if block not in ("air", "light", "iron_bars", DARK_SUN) and block not in [b for _, _, b in RINGS.values()]:
                wrong.append((f"{n} planet at {i} runs into {block}", (C + x, GALLERY + 1 + y, C + z)))
    return wrong


def falls(v, seen):
    """Where somebody could step off a gallery, a stair or the dome's floor and fall far."""
    free = lambda x, y, z: (v.get(x, y, z) or "air").partition("[")[0] in OPEN
    out = []
    for x, y, z in seen:
        if y <= HALL + 7 or np.hypot(x - C, z - C) > 26.5 or (v.get(x, y - 2, z) or "").startswith(FENCE) or (v.get(x, y - 1, z) or "").startswith("crafter"):        # whoever stands up there climbed it on purpose
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if free(x + dx, y, z + dz) and free(x + dx, y + 1, z + dz) and all(free(x + dx, y - k, z + dz) for k in range(1, 8)):
                out.append(("open edge", (x, y, z)))
                break
    return out


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        real = v.a.copy()
        for name, house in STOPPED.items():
            planet(v, name, house)
        pal = ["air" if p.startswith(("light[", "warped_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
        v.a = real
    seen, lost = walk(tall(v), START, at.used, OPEN, ("ladder",), sky=LAND - 8)
    lost += check(v) + falls(v, seen)
    edge = {int(np.degrees(np.arctan2(z - C, x - C)) // 10) % 36 for x, y, z in seen if y <= LAND - 3 and np.hypot(x - C, z - C) > 44}
    print("ways up from lower ground, of 36 directions:", len(edge))
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
