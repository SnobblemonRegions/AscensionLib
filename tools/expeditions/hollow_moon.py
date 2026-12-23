"""The Hollow Moon (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/hollow_moon.py
A cracked moon lying on its own End island. Front (the crack) is z = 0. [--grid FILE] also saves the build for the picture tool."""
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pol, pool, ramp, road, structure, tables, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "hollow_moon"
SX, SY, SZ = 112, 98, 112
LAND = 24                                                              # the island's top: where the End's own ground should be
C = np.array([56.0, 50.0, 62.0])                                       # the moon
R, RI = 42, 34
FLOOR = 36                                                             # the town's ground
BALL = C + (0, 6, 0)
BR, BF = 9, 52                                                         # the Moon Ball, and the floor inside it (and of the balcony)
CAVE = 14                                                              # the geode's floor
START = (56, LAND + 1, 3)

CRUST = ["calcite", "end_stone", "diorite", "end_stone", "smooth_quartz"]
EB = ["end_stone_bricks", "end_stone_bricks", "end_stone", "end_stone_bricks"]
PUR = ["purpur_block", "purpur_block", "purpur_pillar[axis=y]", "purpur_block"]
RED = ["red_concrete", "red_nether_bricks", "red_concrete", "red_terracotta"]
BLUE = ["blue_concrete", "blue_terracotta", "blue_concrete"]
WHITE = ["smooth_quartz", "quartz_block", "calcite", "quartz_bricks"]
GOLD = ["gold_block", "raw_gold_block", "gold_block"]
AME = ["amethyst_block", "purple_concrete", "crying_obsidian", "amethyst_block"]
GLOW = "pearlescent_froglight[axis=y]"
ROD = "end_rod[facing=up]"
LANTERN = "lantern[hanging=false,waterlogged=false]"
# The lake's lights, by the side of the lake they stand on: the user's cell is towards that side. HollowMoon.Light in the mod names them by colour.
LIGHTS = {"rose": ("north", "pink"), "mint": ("east", "lime"), "gold": ("south", "yellow"), "sky": ("west", "light_blue")}
MOONS = ("new", "crescent", "half", "full")
DARK = "tinted_glass"                                                   # the part of a moon that does not shine; MoonVenue in the mod sends the same block
at = None


def lit(phase, u, y):
    """Whether a cell of a 5 x 5 moon disc shines. u runs to the viewer's right. HollowMoon.Phase.lit in the mod is the same rule."""
    if abs(u) == 2 and abs(y) == 2:
        return False
    return {"new": False, "crescent": u == 2 or u == 1 and abs(y) == 2, "half": u >= 0, "full": True}[phase]


def slab(v, x, z, h2, body, seed_block):
    """A step of a curved stair, in half blocks: h2 = 2 x floor height."""
    h = h2 // 2
    for y in range(h - 2, h + 1):
        v.one(x, y, z, body[(x * 7 + z * 13 + y) % len(body)])
    if h2 % 2:
        v.one(x, h + 1, z, seed_block + "_slab[type=bottom,waterlogged=false]")
    return h + (1 if h2 % 2 else 0)


def moon(v):
    D = v.dist(C)
    P = (v.X - C[0], v.Y - C[1], v.Z - C[2])
    r = np.random.default_rng(12)
    surf = R + (v.noise(9, 3, 3) - 0.5) * 2.4
    rim, dent = np.zeros(v.s, bool), np.zeros(v.s, np.float32)
    normals = [(r.normal(size=3), r.uniform(3, 9.5)) for _ in range(34)] + [(np.array([-34.0, -19, -13]), 6.5), (np.array([33.0, -18, 16]), 6.0), (np.array([-30.0, -17, 26]), 5.0)]
    for n, q in normals:                                               # craters; the last three can be walked to
        n = n / np.linalg.norm(n)
        along = P[0] * n[0] + P[1] * n[1] + P[2] * n[2]
        d = np.sqrt(np.maximum(D ** 2 - along ** 2, 0))
        dent = np.where((along > 0) & (d < q), np.maximum(dent, 2.6 * (1 - (d / q) ** 2) + 0.6), dent)
        rim |= (along > 0) & (d >= q) & (d < q + 1.7)
    surf = surf - dent + rim * 1.1
    shell = (D <= surf) & (D >= RI)
    n = np.array([-0.10, 0.17, -0.98])                                 # the crack
    n /= np.linalg.norm(n)
    cosw = (P[0] * n[0] + P[1] * n[1] + P[2] * n[2]) / np.maximum(D, 1)
    wound = np.degrees(np.arccos(np.clip(cosw, -1, 1))) + (v.noise(11, 8, 3) - 0.5) * 42 < 41
    whole = shell & ~wound
    v.put(D < RI, "air")
    v.put(wound & shell & (v.Y > LAND), "air")
    v.paint(whole, CRUST, 8, 0.35, 1)
    v.paint(whole & (dent > 0.5), ["light_gray_concrete", "diorite", "andesite", "tuff"], 5, 0.5, 2)
    v.paint(whole & (D < RI + 2), ["end_stone_bricks", "purpur_block", "end_stone", "amethyst_block"], 6, 0.45, 3)
    v.put(whole & (abs(v.noise(17, 14, 2) - 0.5) < 0.02) & (D > R - 5), GLOW)
    v.paint(v.grow(wound & shell, 2) & whole, AME, 4, 0.5, 4)
    for i in range(22):                                                # what broke away
        a = n + r.normal(scale=0.45, size=3)
        a /= np.linalg.norm(a)
        p, q = C + a * r.uniform(46, 58), r.uniform(1.2, 4.0)
        if p[1] < 52 and abs(p[0] - 56) < 18:                          # never in the way of whoever walks in
            continue
        v.paint(v.ell(p, (q * 1.3, q * 0.8, q)) & ~v.solid(), ["calcite", "end_stone", "diorite", "amethyst_block"], 3, 0.5, 5 + i)
    # the ground inside: solid from the town down, but for the geode
    v.paint((D < RI + 0.5) & (v.Y <= FLOOR) & ~(wound & (D > RI - 3)), ["end_stone", "calcite", "end_stone_bricks"], 5, 0.5, 40)
    v.paint((D < RI + 0.5) & (v.Y <= FLOOR) & (v.Y > LAND) & (wound & (D > RI - 3)) & (v.Z > 22), ["end_stone", "calcite", "end_stone"], 5, 0.5, 40)
    return whole, wound


def geode(v):
    n = v.noise(5, 71, 2)
    d = np.sqrt(((v.X - 56) / 20) ** 2 + ((v.Y - 20) / 8.5) ** 2 + ((v.Z - 64) / 16) ** 2) + (n - 0.5) * 0.22
    air = (d < 1) & (v.Y > CAVE) & (v.Y < 30)
    v.paint(v.grow(air, 2) & ~air, ["amethyst_block", "purple_concrete", "amethyst_block", "smooth_basalt", "crying_obsidian"], 5, 0.4, 72)
    v.put(air, "air")
    floor = v.box(0, CAVE, 0, SX, CAVE, SZ) & v.sh(air, dy=-1)
    v.paint(floor, ["smooth_basalt", "calcite", "amethyst_block", "calcite"], 5, 0.4, 73)
    r = np.random.default_rng(74)
    for x, z, h, lean in ((44, 58, 8, 1), (68, 58, 9, -1), (70, 68, 6, -1), (52, 53, 5, 0), (63, 76, 6, 0)):       # the moonstones the raiders came for
        v.paint(v.tube([(x, CAVE, z), (x + lean * 1.5, CAVE + h * 0.6, z + 0.5), (x + lean * 3, CAVE + h, z + 1)], [1.9, 1.3, 0.5]) & (air | floor),
                ["calcite", "pearlescent_froglight[axis=y]", "white_stained_glass", "calcite"], 3, 0.4, 75)
    top = v.on_top(floor, 0.10, ["amethyst_cluster[facing=up,waterlogged=false]", "large_amethyst_bud[facing=up,waterlogged=false]"], 76)
    ceil = v.under(v.grow(air, 1) & ~air & (v.Y > 22)) & air
    v.put(v.rand(ceil, 0.08, 77), "amethyst_cluster[facing=down,waterlogged=false]")
    v.put(v.rand(v.grow(air, 1) & ~air & (v.Y > CAVE), 0.035, 78), GLOW)
    return air


def curved_stair(v, a0, a1, r0, r1, height, body, step, cut):
    """A stair round the moon's axis. height(angle) in half blocks. cut(angle): how high above a step is cleared."""
    q, ang = v.rad(C[0], C[2])[:, 0, :], np.degrees(np.arctan2(v.Z - C[2], v.X - C[0]))[:, 0, :] % 360
    lo, hi = min(a0, a1), max(a0, a1)
    cells = [tuple(c) for c in np.argwhere((q >= r0) & (q <= r1) & (ang >= lo) & (ang <= hi))]
    tops = {}
    for x, z in cells:
        h2 = height(ang[x, z])
        v.put(v.box(x, h2 // 2 + 1, z, x, h2 // 2 + cut(ang[x, z]), z), "air")
    for x, z in cells:
        tops[x, z] = slab(v, x, z, height(ang[x, z]), body, step)
    return tops


def house(v, deg, r, q, roof, seed):
    x, z = pol(C[0], C[2], r, deg)
    y = FLOOR
    v.paint(v.cyl(x, z, q, y - 1, y + 4), EB, 3, 0.4, seed)
    v.put(v.cyl(x, z, q - 1.2, y + 1, y + 4), "air")
    v.paint(v.cyl(x, z, q - 1.2, y, y), ["cherry_planks", "stripped_cherry_log[axis=x]", "cherry_planks"], 3, 0.3, seed)
    dome = v.ell((x, y + 4.6, z), (q + 0.6, q * 0.95, q + 0.6)) & (v.Y > y + 4)
    v.paint(v.skin(dome), roof, 4, 0.5, seed + 1)
    v.put(dome & ~v.skin(dome), "air")
    eave = v.ring(x, z, q - 0.2, q + 0.9, y + 5, y + 5)
    v.put(eave, "smooth_quartz")
    dx, dz = (C[0] - x) / r, (C[2] - z) / r
    ahead, across = (v.X - x) * dx + (v.Z - z) * dz, abs((v.X - x) * dz - (v.Z - z) * dx)
    v.put((across <= 1.2) & (ahead > 0) & (v.rad(x, z) <= q + 1) & (v.Y > y) & (v.Y <= y + 3), "air")
    v.put((across <= 1.2) & (ahead > 0) & (v.rad(x, z) <= q + 1) & (v.Y == y), "end_stone_bricks")
    ring = (v.rad(x, z) <= q) & (v.rad(x, z) > q - 1.2) & (v.Y >= y + 2) & (v.Y <= y + 3)
    v.put(ring & (abs(ahead) <= 0.8), "yellow_stained_glass")         # a warm window on either side
    v.one(x, y + 5 + q, z, ROD)
    v.one(x, y + 1, z + 0, "air")
    top = max(k for k in range(y + 5, y + 12) if v.get(x, k, z) not in ("air", None) and k < y + 5 + q)
    v.one(x, top - 1, z, "lantern[hanging=true,waterlogged=false]")
    return int(x), int(z), (dx, dz)


def tree(v, x, z, h, seed):
    v.put(v.box(x, FLOOR + 1, z, x, FLOOR + h, z), "cherry_log[axis=y]")
    m = (v.ell((x, FLOOR + h + 1.2, z), (3.7, 2.3, 3.7)) | v.ell((x + 1.4, FLOOR + h + 2.4, z - 1), (2.5, 1.6, 2.5))) & (v.noise(2.2, seed) > 0.22)
    v.put(m & ~v.solid(), "cherry_leaves[distance=1,persistent=true,waterlogged=false]")


def disc(v, cx, cy, cz, along, phase, right=1, back=0):
    """A moon as a 5 x 5 disc. along: the axis it spreads on; right: which way the viewer's right hand is on that axis.
    back: where the wall is that it hangs on, which then gets a night sky behind the glass."""
    for u in range(-2, 3):
        for y in range(-2, 3):
            if abs(u) == 2 and abs(y) == 2:
                continue
            x, z = (cx + u * right, cz) if along == "x" else (cx, cz + u * right)
            v.one(x, cy + y, z, "sea_lantern" if lit(phase, u, y) else DARK)
            if back:
                v.one(x + (0 if along == "x" else back), cy + y, z + (back if along == "x" else 0), "blue_concrete")


def lamp(v, x, y, z):
    v.one(x, y, z, "end_stone_brick_wall")
    v.one(x, y + 1, z, "end_stone_brick_wall")
    v.one(x, y + 2, z, LANTERN)


def skirt(v):
    """The island's edge slopes down, so whoever comes over lower ground can walk up; the End's own land meets it anywhere, or nowhere."""
    ground = (v.a >= 0).any(axis=1)
    depth = np.zeros(ground.shape, int)                                # steps from the edge of the island
    inner = ground.copy()
    for _ in range(12):
        inner = inner & np.roll(inner, 1, 0) & np.roll(inner, -1, 0) & np.roll(inner, 1, 1) & np.roll(inner, -1, 1)
        inner[[0, -1], :] = inner[:, [0, -1]] = False
        depth += inner
    top = LAND - 6 + (depth + 1) // 2                                  # one down for every two out
    slope = (depth < 12)[:, None, :]
    v.a[slope & (v.Y > top[:, None, :])] = -1
    lone = ground[:, None, :] & slope & (v.Y <= top[:, None, :]) & (v.Y >= top[:, None, :] - 2)
    v.put(lone & (v.a < 0), "end_stone")


def trail(v, whole):
    """A lit path round the foot of the moon to the road, whichever side a player comes from."""
    foot = np.zeros((SX, SZ), bool)
    line = [(56 + 40 * np.sin(np.radians(a)), 62 - 40 * np.cos(np.radians(a))) for a in np.arange(27, 334, 0.5)]
    for side in (1, -1):
        stops = [(56 + side * 18.2, 26.4), (56 + side * 17, 12), (56 + side * 5, 6)]
        for (x0, z0), (x1, z1) in zip(stops, stops[1:]):
            line += [(x0 + (x1 - x0) * t, z0 + (z1 - z0) * t) for t in np.linspace(0, 1, 40)]
    for x, z in line:
        i, k = int(round(x)), int(round(z))
        foot[i - 1:i + 2, k - 1:k + 2] = True
    foot = foot[:, None, :]
    v.put(foot & (v.Y > LAND) & (v.Y <= LAND + 4) & ~whole, "air")
    v.paint(foot & (v.Y <= LAND) & (v.Y >= LAND - 2), EB, 4, 0.4, 70)
    for a in range(36, 330, 18):
        x, z = 56 + 43 * np.sin(np.radians(a)), 62 - 43 * np.cos(np.radians(a))
        x, z = int(round(x)), int(round(z))
        v.paint(v.box(x, LAND - 3, z, x, LAND, z), EB, 3, 0.4, 71)
        v.put(v.box(x, LAND + 1, z, x, LAND + 4, z), "air")
        lamp(v, x, LAND + 1, z)


def build():
    global at
    v = Vox(SX, SY, SZ, 23)
    at = Place(NAME, v, "dark_oak", "white", GLOW)
    v.island((56, LAND, 57), 55, 54, 15, ["end_stone"], None, 2, 0.25)
    skirt(v)
    whole, wound = moon(v)
    rad = v.rad(C[0], C[2])
    trail(v, whole)
    # ---- the slope up to the crack
    clear = v.box(44, LAND + 1, 0, 68, 52, 26)
    v.put(clear & ~whole, "air")
    way = {z: LAND for z in range(1, 11)} | ramp([(10, LAND), (23, FLOOR), (49, FLOOR)])
    for z, h in way.items():                                           # broken ground either side of the road, so it does not hang in the air
        half = 13 - min(z, 24) * 0.12 + (v.noise(6, 33)[:, 0:1, :] - 0.5) * 6
        if z < 30:
            v.paint(v.box(0, 0, z, SX, h - 1, z) & (abs(v.X - 56) < half) & ~whole & (v.Y > LAND - 12 + abs(v.X - 56) * 0.6), ["end_stone", "calcite", "end_stone", "amethyst_block"], 5, 0.4, 34)
    # ---- the town's ground: moss and petals, a lake, a ring road
    grass = v.top((v.Y <= FLOOR) & (v.dist(C) < RI) & v.solid()) & (v.Y == FLOOR)
    v.paint(grass, ["moss_block"], 6, 0, 41)
    v.put(grass & (rad > 27) & (v.noise(5, 24)[:, 0:1, :] > 0.62), "end_stone")
    lake = rad + (v.noise(5, 22)[:, 0:1, :] - 0.5) * 2 < 10.3
    v.put(lake & (v.Y >= 32) & (v.Y <= FLOOR - 1), "water")
    v.put(lake & (v.Y == FLOOR), "air")
    v.put(lake & (v.Y == 31), GLOW)
    v.paint(v.grow(lake & (v.Y == FLOOR), 1) & ~lake & (v.Y <= FLOOR) & (v.Y >= 30), EB, 3, 0.4, 42)
    ring = (rad >= 11.4) & (rad <= 15.6) & (v.Y == FLOOR)
    v.paint(ring, EB, 4, 0.4, 43)
    v.put(v.ring(C[0], C[2], 15.6, 16.4, FLOOR, FLOOR), "purpur_block")
    # ---- the houses
    homes = [house(v, a, 22.0, q, roof, 44 + 2 * i) for i, (a, q, roof) in enumerate(((215, 4.7, RED), (325, 4.7, BLUE), (172, 4.3, BLUE), (130, 4.7, RED), (50, 4.7, BLUE)))]
    for x, z, (dx, dz) in homes:
        v.put(v.tube([(x + dx * 4, FLOOR, z + dz * 4), (x + dx * 8, FLOOR, z + dz * 8)], 1.4) & (v.Y == FLOOR) & ~lake, "end_stone_bricks")
    for x, z, h in ((30, 58, 5), (47, 40, 5), (66, 39, 5), (82, 57, 5), (33, 76, 4), (79, 77, 4), (52, 92, 4), (28, 66, 4)):
        tree(v, x, z, h, x)
    # ---- the Moon Ball
    v.pokeball(BALL, BR, ["blue_concrete", "lapis_block", "blue_terracotta"], WHITE, ["black_concrete", "polished_blackstone", "black_concrete"], [GLOW], axis=(0, 0, -1))
    db = v.dist(BALL)
    skin = v.skin(db <= BR)
    v.put(skin & (v.Y > BALL[1] + 1.5) & (v.dist(BALL + (-3.0, 5.2, -6.4)) < 5.0) & (v.dist(BALL + (-0.6, 6.8, -6.4)) > 4.2), "yellow_concrete")
    v.put((db < BR - 1.4) & (v.Y > BF), "air")
    v.paint((db < BR - 1) & (v.Y == BF), ["polished_diorite", "smooth_quartz", "polished_diorite"], 3, 0.4, 51)
    v.paint(v.torus(BALL, 14, 1.0, (0.12, 1, -0.26)), GOLD, 4, 0.4, 52)
    v.paint(v.torus(BALL, 18, 0.8, (-0.2, 1, -0.2)), PUR, 4, 0.4, 53)
    # ---- two stairs along the wall, up to the balcony behind it
    rise = lambda far: lambda a: int(round(2 * (FLOOR + (BF - FLOOR) * np.clip((abs(a - 90) - 26) / (far - 26), 0, 1) * -1 + (BF - FLOOR))))
    for a0, a1 in ((166, 114), (14, 66)):
        curved_stair(v, a0, a1, 26.6, 30.4, rise(76), ["end_stone_bricks", "purpur_block", "end_stone_bricks"], "purpur", lambda a: 5)
    ang = np.degrees(np.arctan2(v.Z - C[2], v.X - C[0])) % 360
    deck = (rad >= 17) & (rad <= 31) & (abs(ang - 90) <= 27)
    v.put(deck & (v.Y > BF) & (v.Y <= BF + 5) & (v.dist(C) < RI), "air")
    v.paint(deck & (v.Y <= BF) & (v.Y >= BF - 1), PUR, 4, 0.4, 54)
    v.put(deck & (v.Y == BF) & (rad < 18), "chiseled_quartz_block")
    v.pokeball_disc(56, 85, 4, BF, ["blue_concrete"], ["smooth_quartz"], ["black_concrete"], [GLOW])
    v.paint(v.box(54, BF - 1, 70, 58, BF, 80), PUR, 4, 0.4, 55)       # the bridge
    v.put(v.box(54, BF + 1, 69, 58, BF + 4, 80), "air")
    v.put(v.box(55, BF + 1, 67, 57, BF + 3, 72), "air")
    v.put(v.box(55, BF, 67, 57, BF, 70), "purpur_block")
    rail = deck & (rad < 18) & (abs(v.X - 56) > 2) | v.box(53, 0, 72, 59, SY, 79) & (abs(v.X - 56) == 3) & (rad < 17)
    v.put(rail & (v.Y == BF), "purpur_block")
    v.put(rail & (v.Y == BF + 1), "end_stone_brick_wall")
    v.put(rail & (v.Y == BF + 2) & ((v.X % 4) == 1), LANTERN)
    v.hang(whole & (v.dist(C) < RI + 3) & (v.Y > C[1] + 14), 0.02, "chain[axis=y]", 2, 8, 7, end="soul_lantern[hanging=true]")
    # ---- below: the geode, and the raiders' way down to it
    geode(v)
    down = lambda a: int(round(2 * np.interp(a, (12, 58, 60, 152, 160), (FLOOR, FLOOR - 13, FLOOR - 13, CAVE, CAVE))))
    curved_stair(v, 12, 158, 15.9, 19.2, down, ["smooth_basalt", "calcite", "deepslate_tiles"], "end_stone_brick", lambda a: 12 if a < 30 else 4)
    for a in (42, 62, 84, 106, 128, 148):
        x, z = pol(C[0], C[2], 19.9, a)
        v.one(int(round(x)), down(a) // 2 + 2, int(round(z)), GLOW)
    # ---- the road in comes last, so nothing stands in it
    road(v, 52, 60, 0, 0, way, "z", 60, 7, ("end_stone_bricks", "end_stone_bricks", "purpur_block", "end_stone_bricks"), "end_stone_brick")
    v.put(v.box(52, FLOOR, 50, 60, FLOOR + 4, 51) & lake & (v.Y > FLOOR), "air")
    for z in (4, 12, 18, 24, 32, 40):
        for x in (51, 61):
            y = way[z]
            v.paint(v.box(x, y - 3, z, x, y, z), EB, 3, 0.4, 61)
            lamp(v, x, y + 1, z)
    things(v)
    return v


def things(v):
    F = FLOOR + 1
    # ---- guidance
    for x in (52, 60):
        at.console(x, LAND + 1, 9, "briefing", "north", ["THE HOLLOW MOON", "Notice board", "", "Right-click"])
    # ---- the townsfolk, each at their own door (the light levels: HollowMoon.postFor)
    for who, title, (x, y, z), facing, stand, level in (
            ("baker", "ODILE", (42, F, 50), "east", (43, F, 52), 6), ("child", "WREN", (70, F, 50), "west", (69, F, 52), 8), ("lamplighter", "TOBIN", (44, F, 75), "north", (46, F, 75), 7)):
        at.console(x, y, z, "folk_" + who, facing, [title, {"baker": "Baker", "child": "Needs help", "lamplighter": "Lamplighter"}[who], "", "Right-click"])
        at.trainer(*stand, level)
    # ---- the lake's lights: a console on the shore, and a moon standing in the water before it
    for name, (side, colour) in LIGHTS.items():
        dx, dz = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}[side]
        x, z = 56 + dx * 12, 62 + dz * 12
        at.console(x, F, z, "light_" + name, side, [name.upper() + " LIGHT", "", "", "Right-click"])
        cx, cz = 56 + dx * 7, 62 + dz * 7
        v.put(v.box(cx, 32, cz, cx, FLOOR + 1, cz), "purpur_pillar[axis=y]")
        for u in (-2, 2):                                              # its colour: the corners of the disc, and a foot to stand on
            for y in (2, 6):
                v.one(cx + (u if dz else 0), FLOOR + y, cz + (u if dx else 0), colour + "_concrete")
        for u in (-1, 1):
            v.one(cx + (u if dz else 0), FLOOR + 1, cz + (u if dx else 0), colour + "_stained_glass")
        for u in (-1, 0, 1):
            v.one(cx + (u if dz else 0), FLOOR + 7, cz + (u if dx else 0), "smooth_quartz_slab[type=bottom,waterlogged=false]")
        disc(v, cx, FLOOR + 4, cz, "x" if dz else "z", "new")
    # ---- the wall that explains them, under the balcony
    v.paint(v.box(43, F, 87, 69, F + 7, 87), PUR, 4, 0.4, 62)
    v.put(v.box(43, F, 82, 69, F + 7, 86) & (v.rad(C[0], C[2]) > 16.5), "air")
    for i, phase in enumerate(MOONS):
        cx = 65 - i * 6                                                # the viewer looks south: their right hand is west
        disc(v, cx, F + 4, 87, "x", phase, -1, 1)
        at.sign(cx, F, 86, [["NEW", "CRESCENT", "HALF", "FULL"][i], "MOON"], 8)
    at.sign(56, F, 85, ["Four lights,", "four moons,", "no two", "alike"], 8)
    # ---- the vault, in the Moon Ball
    at.thing(56, BF + 1, 56, "vault", "chest[facing=south,type=single,waterlogged=false]")
    for x in (54, 58):
        v.one(x, BF + 1, 57, "polished_diorite")
        v.one(x, BF + 2, 57, ROD)
    at.sign(58, BF + 1, 60, ["VAULT", "For friends of", "the moon"], 0)
    v.one(56, BF + 9, 62, GLOW)
    for x, z in ((51, 62), (61, 62)):
        v.one(x, BF + 1, z, "sea_lantern")
    # ---- the raiders' camp by their pit, east of the lake
    for x, z in ((79, 55), (80, 59)):
        for dx in (-1, 0, 1):
            v.put(v.box(x - 1, F + 1 - abs(dx), z + dx, x + 1, F + 1 - abs(dx), z + dx), "purple_wool" if dx else "gray_wool")
    v.one(76, F, 58, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    for x, z in ((71, 72), (76, 66), (77, 69), (74, 74)):              # what they dug up, heaped round the pit
        if v.get(x, F, z) in ("air", "moss_carpet") and v.get(x, F - 1, z) not in ("air", None):
            v.one(x, F, z, "amethyst_block" if x % 2 else "calcite")
    for x, z in ((75, 64), (70, 70)):
        if v.get(x, F - 1, z) not in ("air", None):
            lamp(v, x, F, z)
    at.sign(74, F, 63, ["DIG SITE", "Keep out!", "", "- the Captain"], 14)
    at.thing(78, F, 62, "supply", "barrel[facing=up,open=false]")
    v.one(79, F, 63, "barrel[facing=east,open=false]")
    # ---- the chests on the way
    for x, y, z in ((59, LAND + 1, 4), (67, CAVE + 1, 62), (45, CAVE + 1, 66), (70, F, 80), (36, F, 48)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    # ---- the child's Cleffa, hiding in their baskets
    for i, (x, y, z) in enumerate(((31, F, 62), (49, F, 84), (57, CAVE + 1, 73)), 1):
        at.thing(x, y, z, f"cleffa_{i}", "pink_shulker_box[facing=up]")
    # ---- the hidden ones: in a crater outside, on a shelf in the geode, on a piece in the sky
    v.put(v.ell((22.5, LAND + 4.5, 50.5), (6.5, 3.6, 4.6)) & (v.Y > LAND), "air")
    v.paint(v.ell((22.5, LAND + 4.5, 50.5), (7.5, 4.6, 5.6)) & (v.Y == LAND) & v.solid(), ["andesite", "tuff", "light_gray_concrete"], 3, 0.5, 63)
    at.thing(27, LAND + 1, 51, "secret_crater", "chest[facing=west,type=single,waterlogged=false]")
    v.put(v.box(37, 21, 59, 41, 23, 62), "air")
    v.paint(v.box(36, 20, 58, 41, 20, 63), ["amethyst_block", "smooth_basalt"], 3, 0.4, 64)
    for k, (x, z) in enumerate(((47, 61), (46, 61), (45, 61), (44, 61), (43, 61), (42, 61))):
        v.paint(v.box(x, CAVE, z - 1, x, CAVE + 1 + k, z), ["amethyst_block", "calcite"], 3, 0.4, 65)
        v.put(v.box(x, CAVE + 2 + k, z - 1, x, CAVE + 5 + k, z), "air")
    at.thing(37, 21, 60, "secret_geode", "chest[facing=east,type=single,waterlogged=false]")
    v.paint(v.ell((82, 62, 12), (4.4, 2.8, 3.6)), ["calcite", "end_stone", "diorite", "amethyst_block"], 3, 0.5, 66)
    v.put(v.box(80, 65, 10, 84, 67, 14), "air")
    v.paint(v.box(81, 64, 11, 83, 64, 13), ["calcite", "diorite"], 3, 0.5, 66)
    at.thing(82, 65, 12, "secret_shard", "chest[facing=north,type=single,waterlogged=false]")
    # ---- the raiders and the guardian
    for (x, y, z), level in (((56, FLOOR + 1, 27), 5), ((42, F, 64), 5), ((49, CAVE + 1, 68), 5), ((38, F, 84), 1),
                             ((77, F, 60), 2), ((56, CAVE + 1, 63), 4), ((56, BF + 1, 82), 3)):
        at.trainer(x, y, z, level)
    # petals and moss on whatever is left of the lawn
    v.on_top(v.top(v.solid()) & (v.Y == FLOOR) & (v.a == v.b("moss_block")), 0.30, ["pink_petals[facing=north,flower_amount=4]", "moss_carpet", "pink_petals[facing=east,flower_amount=2]", "moss_carpet"], 9)


OPEN = ("air", "light", "dark_oak_sign", "pink_petals", "moss_carpet", "amethyst_cluster", "large_amethyst_bud")
FLIGHT = ("secret_shard",)                                             # meant for whoever builds or flies


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:end_highlands"], -LAND, project_start_to_heightmap="WORLD_SURFACE_WG")
    # one set for every End expedition, like nether_expeditions: the next one joins this list. Not on top of an End City.
    write_json(RES / "worldgen/structure_set/end_expeditions.json", {"structures": [{"structure": f"ascensionlib:{NAME}", "weight": 1}],
               "placement": {"type": "minecraft:random_spread", "spacing": 40, "separation": 16, "salt": 1207716,
                             "exclusion_zone": {"other_set": "minecraft:end_cities", "chunk_count": 6}}})
    write_json(RES / "npcs/moon_grunt.json", npc(["Raider Ferro", "Raider Nix", "Raider Sorrel", "Raider Quill", "Raider Bram"], 3, pool(2, 3, [
        ("murkrow", 10), ("golbat", 8), ("sneasel", 8), ("scraggy", 8), ("mightyena", 8), ("liepard", 6), ("sableye", 4)])))
    write_json(RES / "npcs/moon_lieutenant.json", npc(["Captain Brack", "Captain Ysolde", "Captain Torrin"], 4, pool(3, 4, [
        ("honchkrow", 8), ("weavile", 8), ("scrafty", 8), ("crobat", 8), ("drapion", 6), ("krookodile", 6), ("bisharp", 5), ("skuntank", 5)])))
    write_json(RES / "npcs/moon_head.json", npc(["Guardian Selene"], 5, {"type": "simple", "pokemon": [
        "umbreon level=60", "lunatone level=58", "gardevoir level=60", "musharna level=58", "togekiss level=60", "clefable level=62"]}))
    folk = npc(["Townsfolk"], 1, {"type": "simple", "pokemon": ["cleffa level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/moon_folk.json", folk)
    # the moon's own wild Pokemon
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("cleffa", "common", "10-25", 900.0), ("clefairy", "common", "18-35", 700.0), ("lunatone", "common", "20-36", 700.0),
                                            ("munna", "uncommon", "18-35", 300.0), ("minior", "uncommon", "25-38", 200.0), ("clefable", "rare", "36-42", 40.0))]})


if __name__ == "__main__":
    v = build()
    seen, lost = walk(v, START, at.used, OPEN, ("ladder",), sky=LAND - 8)
    lost = [x for x in lost if x[0] not in FLIGHT]
    edge = {}                                                          # how much of the island's rim leads to the town on foot
    for x, y, z in seen:
        if y <= LAND - 3 and (x - 56) ** 2 + (z - 57) ** 2 > 44 ** 2:
            edge[int(np.degrees(np.arctan2(z - 57, x - 56)) // 10) % 36] = True
    print("ways up from lower ground, of 36 directions:", len(edge))
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "dark_oak_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
