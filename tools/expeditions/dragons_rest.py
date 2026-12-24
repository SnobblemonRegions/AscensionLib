"""The Dragon's Rest (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/dragons_rest.py
The way in is x = 0, at the dragon's tail; its skull is at the far end. Someone who walks in has z = 0 on their left. Local y 11 is the Nether's lava sea.
[--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pool, ramp, road, structure, tables, walk, write_json      # noqa: E402
from shapes import Vox, spline                                         # noqa: E402

NAME = "dragons_rest"
SX, SY, SZ = 144, 72, 96
LAVA = 11
F = 16                                                                 # the floor of the cave
CZ = 48                                                                # the line from the way in to the skull
PIT = 12                                                               # the floor of the dig pit
DECK = 31                                                              # the platform beside the neck
START = (13, F + 1, CZ)
SIDE_X = 34                                                            # where the ways in from the left and the right are
ROCK = ["soul_soil", "basalt", "blackstone", "soul_soil", "netherrack", "smooth_basalt"]
BONE = ["bone_block", "bone_block", "calcite", "bone_block", "smooth_quartz", "bone_block"]
EARTH = ["soul_soil", "coarse_dirt", "soul_soil", "brown_terracotta"]
WOOD = ["dark_oak_planks", "spruce_planks", "dark_oak_planks"]
LAMP = "soul_lantern[hanging=false,waterlogged=false]"
WARM = "lantern[hanging=false,waterlogged=false]"
HUNG = "lantern[hanging=true,waterlogged=false]"
# DragonsRestVenue in the mod knows these: the light a missing rib and a dark eye are made of, and the colour of every rib
RIB_LIGHT, EYE_LIGHT = "light[level=10,waterlogged=false]", "light[level=11,waterlogged=false]"
RIBS = {"pale": "smooth_quartz", "burnt": "coal_block", "amber": "honeycomb_block", "red": "red_terracotta"}
GAP_BACK, GAP_SIDE, GAP_UP = 11, 3, 18                                 # how far from a gap's console its rib may be (DragonsRestVenue.GAP_*)
SPINE = [(12, 16, 70), (20, 20, 65), (30, 28, 57), (42, 37, 51), (56, 42, 48), (70, 42, 48), (82, 39, 48), (92, 35, 48), (101, 33, 48)]
SKULL = np.array([109.0, 33.0, 48.0])
at = None


def post(v, x, z, y=F, h=2, lamp=LAMP):
    v.put(v.box(x, y + 1, z, x, y + h, z), "dark_oak_fence")
    v.one(x, y + h + 1, z, lamp)


def cavern(v):
    """One long cave round the skeleton. Its shell keeps the lava sea and the Nether's own caves out."""
    n = v.noise(13, 60, 3)
    ry = np.where(v.Y < 30, 400, 32)
    d = np.sqrt((abs(v.X - 72) / 68) ** 2.6 + ((v.Y - 30) / ry) ** 2 + (abs(v.Z - CZ) / 42) ** 2.4) + (n - 0.5) * 0.13
    air = (d < 1) & v.box(5, F + 1, 5, SX - 5, SY - 5, SZ - 6)
    wob = (n - 0.5) * 6
    slope = 12 + np.floor(np.clip(v.X / 11, 0, 1) * 4)                 # the front falls to the lava sea like a shore, so it can be climbed from there
    air |= (v.X <= 22) & (((v.Z - CZ) / (22 + wob)) ** 2 + ((v.Y - F) / (24 + wob)) ** 2 < 1) & (v.Y > slope)
    side = (np.maximum(abs(v.X - SIDE_X) - 1, 0) ** 2 + (v.Y - F - 1) ** 2 < (5 + wob / 3) ** 2) & (v.Y > F) & (v.Y < F + 7)
    air |= side & (abs(v.Z - CZ) > 34)
    v.paint(v.grow(air, 3) & ~air, ROCK, 9, 0.35, 61)
    foot = (((v.X - 72) / 71) ** 2 + ((v.Z - CZ) / 46) ** 2 < 1)
    v.paint(v.box(0, 6, 0, SX, F, SZ) & foot & ~air, ROCK, 9, 0.35, 62)
    v.put(air, "air")
    # dunes along the walls, flat where people walk
    far = np.clip((abs(v.Z - CZ) - 27) / 9, 0, 1)
    far = np.maximum(far, 0)
    dune = F + np.floor(far * (1 + v.noise(16, 6, 2)[:, 0:1, :] * 6) * np.clip(abs(abs(v.X - SIDE_X)) / 5 - 0.8, 0, 1))
    v.paint(air & (v.Y <= dune) & (v.X > 20), ["soul_soil", "soul_sand", "soul_soil", "soul_sand", "brown_terracotta"], 8, 0.4, 1)
    ground = v.top(v.solid() & (v.Y <= F + 8)) & v.sh(v.a == v.b("air"), 0, -1, 0)
    v.paint(ground & (v.Y <= F), ["soul_soil", "soul_soil", "coarse_dirt", "soul_soil"], 7, 0.4, 65)
    r = np.random.default_rng(20)
    for _ in range(60):                                                # stalactites, a light at the end of some
        x, z = r.integers(8, SX - 8), r.integers(8, SZ - 8)
        col = np.where(air[x, :, z])[0]
        if not len(col) or col[-1] < 46:
            continue
        top, ln, w = col[-1] + 1, r.integers(4, 11), r.uniform(1.4, 3.0)
        v.paint((v.Y <= top) & (v.Y >= top - ln) & (v.rad(x, z) <= w * (1 - (top - v.Y) / (ln + 1))) & air, ROCK, 5, 0.4, 64)
        if r.random() < 0.6:
            v.one(x, top - ln - 1, z, "shroomlight")
    for _ in range(26):                                                # basalt teeth along the walls
        x, s = r.uniform(24, 130), r.choice([-1, 1])
        z, h = CZ + s * r.uniform(35, 41), r.uniform(4, 13)
        if abs(x - SIDE_X) > 7:
            v.paint((v.rad(x, z) <= 1.9 * (1 - (v.Y - F) / (h + 2))) & (v.Y >= F) & (v.Y <= F + h) & air, ["basalt[axis=y]", "basalt[axis=y]", "blackstone"], 4, 0.4, 18)
    return air


def along():
    path, _ = spline(SPINE)
    seg = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(path, axis=0), axis=1))])
    return path, seg, lambda s: np.array([np.interp(s, seg, path[:, i]) for i in range(3)])


def rib(p, w, side):
    """From the spine down to the ground: out, round and in again."""
    return [p, p + (0, 2.0, side * w * 0.5), p + (0.6, -6, side * w), p + (1.4, -17, side * w * 0.98), p + (2.0, -(p[1] - F) + 0.0, side * w * 0.66)]


def skeleton(v):
    path, seg, there = along()
    L = seg[-1]
    v.paint(v.tube(SPINE, [0.7, 1.1, 1.5, 1.7, 1.7, 1.7, 1.7, 1.6, 1.5]), BONE, 4, 0.5, 2)
    s = 3.0
    while s < L - 2:                                                   # vertebrae, their spines leaning to the left so that there is a way along the back
        p, q = there(s), 0.8 + 1.9 * np.sin(np.pi * min(1, s / L * 1.05) * 0.82)
        v.paint(v.ell(p, (1.5, q, q)), BONE, 3, 0.6, 3)
        v.paint(v.tube([p + (0, 0, -1), p + (-1.6, q * 2.7, -2.2)], [q * 0.55, 0.45]), BONE, 3, 0.6, 4)
        s += 4.2
    gaps = {}
    for i, x in enumerate(np.linspace(46, 85, 7)):
        p = path[np.argmin(abs(path[:, 0] - x))]
        w = 17.0 - abs(i - 2.6) * 1.1
        for side in (-1, 1):
            m = v.tube(rib(p, w, side), [1.5, 1.35, 1.2, 1.1, 0.95])
            v.paint(m, BONE, 4, 0.6, 5)
            if side < 0 and 2 <= i <= 5:                               # the four that are missing, 1 nearest the skull: a stump above and one below
                hole = m & (v.Y >= F + 3) & (v.Y <= F + 14)
                v.put(hole, RIB_LIGHT)
                foot = np.argwhere(m & (v.Y == F + 1)).mean(axis=0)
                gaps[6 - i] = (int(round(foot[0])), int(round(foot[2])), hole)
    for side in (-1, 1):                                               # shoulder blades and forelegs
        sh = there(L * 0.83)
        v.paint(v.tube([sh + (0, 1, side * 3), sh + (-6, 3, side * 9), sh + (-9, 1, side * 11)], [2.4, 2.2, 1.0]), BONE, 4, 0.6, 6)
        el, hand = np.array([sh[0] + 5, F + 11, CZ + side * 19]), np.array([sh[0] + 15, F + 1.5, CZ + side * 23])
        v.paint(v.tube([sh + (0, 0, side * 5), sh + (1, -5, side * 13), el], [1.9, 1.5, 2.1]), BONE, 4, 0.6, 7)
        v.paint(v.tube([el, (el + hand) / 2 + (0, 1.5, 0), hand], [1.9, 1.2, 1.7]), BONE, 4, 0.6, 7)
        for f in (-1, 0, 1):
            v.paint(v.tube([hand, hand + (5, 1.6, f * 3), hand + (9.5, -1.5, f * 4.2)], [1.4, 1.1, 0.5]), BONE, 4, 0.6, 8)
    return gaps


def skull(v):
    """Cranium, snout, jaws, horns and teeth. The mouth stands open: it is the vault's hall. The cranium is hollow, and the left eye is the way in."""
    c = SKULL
    t = np.clip((v.X - c[0]) / 22.0, 0, 1)
    half = 8.2 - 3.9 * t
    round_ = half - np.maximum(0, v.Y - c[1] - 0.5) * 0.7 - np.maximum(0, v.X - c[0] - 19) * 0.9          # the snout's top edges and its tip
    sk = v.ell(c, (10, 8, 9))
    sk |= (v.X >= c[0]) & (v.X <= c[0] + 22) & (abs(v.Z - c[2]) <= round_) & (v.Y <= c[1] + 6 - 5 * t ** 0.8) & (v.Y >= c[1] - 5)
    v.paint(sk, BONE, 5, 0.5, 9)
    v.put(sk & (v.Y >= c[1] - 5) & (v.Y < c[1] - 3.5) & (abs(v.Z - c[2]) < half - 1.6) & (v.X > c[0] - 4) & (v.X < c[0] + 20), "pink_terracotta")          # the palate
    jaw = (v.X >= c[0] - 5) & (v.X <= c[0] + 21) & (v.Y >= F + 1) & (v.Y <= F + 3) & (abs(abs(v.Z - c[2]) - (half - 0.6)) <= 1.3)
    for side in (-1, 1):
        jaw |= v.tube([(c[0] - 3, c[1] - 3, CZ + side * 7.6), (c[0] - 5, F + 9, CZ + side * 8.2), (c[0] - 3, F + 2, CZ + side * 7.6)], 1.8)
    jaw |= v.ell((c[0] + 21, F + 1.5, CZ), (2.4, 2.4, 4.6)) & (v.Y > F)
    v.paint(jaw, BONE, 5, 0.5, 10)
    r = np.random.default_rng(3)
    for side in (-1, 1):
        for i in range(8):                                             # teeth, above and below
            x = c[0] + 1 + i * 2.7
            z = CZ + side * (8.2 - 3.9 * (x - c[0]) / 22 - 0.7)
            for up, y0, ln in ((True, c[1] - 5, 4.6 if i in (6, 2) else 2.8), (False, F + 3, 3.4 if i in (6, 3) else 1.8)):
                away = (y0 - v.Y) if up else (v.Y - y0)
                v.paint((v.rad(x, z) <= 1.05 * (1 - away / (ln + 0.9))) & (away >= 0) & (away <= ln), ["quartz_block", "smooth_quartz"], 3, 0.5, 13)
        v.paint(v.tube([c + (0, 6.4, side * 6.2), c + (6, 6.4, side * 7.4), c + (11, 4.0, side * 6.4)], [1.3, 1.5, 0.9]), BONE, 4, 0.5, 11)        # the brow
        v.put(v.ell(c + (19.5, 1.0, side * 3.4), (1.6, 1.3, 1.3)), "air")                                                                  # a nostril
        v.paint(v.tube([c + (-4, 6, side * 5), c + (-11, 12, side * 9), c + (-20, 15, side * 12), c + (-27, 21, side * 11)], [2.6, 2.2, 1.5, 0.5]),
                ["bone_block", "smooth_basalt", "polished_basalt", "blackstone"], 5, 0.35, 12, value=np.clip((c[0] - 4 - v.X) / 23, 0, 1))
    v.put(v.ell(c + (0, 0.5, 0), (7.4, 5.6, 6.4)) & (v.Y > c[1] - 3), "air")                                    # the hollow behind the eyes
    for side in (-1, 1):
        v.put(v.box(c[0] + 3, c[1] - 2, min(CZ + side * 5, CZ + side * 10), c[0] + 7, c[1] + 2, max(CZ + side * 5, CZ + side * 10)), "air")
        v.put(v.box(c[0] + 3, c[1] + 1, CZ + side * 6, c[0] + 7, c[1] + 2, CZ + side * 6), EYE_LIGHT)
        v.paint(v.box(c[0] + 2, c[1] - 3, min(CZ + side * 5, CZ + side * 9), c[0] + 8, c[1] - 3, max(CZ + side * 5, CZ + side * 9)), BONE, 3, 0.4, 14)


def tent(v, x0, z0, cloth):
    """A Poke Ball lying on its side: coloured cloth over white, a black ridge."""
    for i in range(4):
        v.put(v.box(x0, F + 1 + i, z0 + i, x0 + 7, F + 1 + i, z0 + i) | v.box(x0, F + 1 + i, z0 + 7 - i, x0 + 7, F + 1 + i, z0 + 7 - i), "white_wool" if i < 1 else f"{cloth}_wool")
    v.put(v.box(x0, F + 5, z0 + 3, x0 + 7, F + 5, z0 + 4), "black_wool")
    v.put(v.box(x0 - 0, F + 1, z0 + 1, x0 + 7, F + 3, z0 + 6) & ~v.solid(), "air")
    v.one(x0 + 3, F + 4, z0 + 3, HUNG)
    v.put(v.box(x0 + 1, F, z0 + 2, x0 + 6, F, z0 + 5), "dark_oak_planks")


def crate(v, rib_id, x, z, facing):
    """A packed rib: a console before a crate with a band of the rib's colour, which comes off for whoever has taken it (DragonsRestVenue.unpack)."""
    dx, dz = {"south": (0, 1), "north": (0, -1), "east": (1, 0), "west": (-1, 0)}[facing]
    for back in (1, 2, 3):
        for s in (-1, 0, 1):
            cx, cz = x - dx * back + dz * s, z - dz * back + dx * s
            v.one(cx, F_AT(x, z), cz, "spruce_planks" if back == 2 or s else "stripped_spruce_log[axis=y]")
            v.one(cx, F_AT(x, z) + 1, cz, RIBS[rib_id] if s == 0 else "spruce_planks")
            v.one(cx, F_AT(x, z) + 2, cz, RIBS[rib_id] if s == 0 else "spruce_slab[type=bottom,waterlogged=false]")
    for ahead in range(5):                                             # level ground before it, whatever the cavern's floor does there
        for s in (-2, -1, 0, 1, 2):
            cx, cz = x + dx * ahead + dz * s, z + dz * ahead + dx * s
            if ahead or abs(s) == 1:
                if v.get(cx, F_AT(x, z) - 1, cz) in (None, "air"):
                    v.one(cx, F_AT(x, z) - 1, cz, "coarse_dirt")
                v.put(v.box(cx, F_AT(x, z), cz, cx, F_AT(x, z) + 3, cz), "air")
    at.console(x, F_AT(x, z), z, "rib_" + rib_id, facing, [rib_id.upper() + " RIB", "", "", "Right-click"])


def F_AT(x, z):
    return PIT + 1 if 90 <= x <= 104 and 62 <= z <= 78 else F + 1


def pit(v):
    """The dig: a square hole with a stair, planks along its edge, bones still in the ground."""
    v.paint(v.box(88, 6, 60, 106, F, 80), ["soul_soil", "coarse_dirt", "packed_mud", "soul_soil"], 5, 0.5, 40)
    v.put(v.box(90, PIT + 1, 62, 104, F + 12, 78), "air")
    v.paint(v.box(90, PIT, 62, 104, PIT, 78), EARTH + ["bone_block"], 3, 0.6, 41)
    for x0, x1, z0, z1 in ((89, 105, 61, 61), (89, 105, 79, 79), (89, 89, 61, 79), (105, 105, 61, 79)):
        v.paint(v.box(x0, F, z0, x1, F, z1), WOOD, 3, 0.4, 42)
    for x, z in ((89, 61), (105, 61), (89, 79), (105, 79), (97, 79)):
        post(v, x, z, F, 2, WARM)
    v.paint(v.tube([(99, PIT + 0.5, 66), (102, PIT + 1.2, 69), (103, PIT + 0.5, 74)], 0.9) & (v.Y > PIT), BONE, 3, 0.4, 43)              # a tail club nobody has lifted yet
    v.paint(v.ell((92, PIT + 0.5, 76), (2.2, 1.6, 2.0)) & (v.Y > PIT), BONE, 3, 0.4, 44)
    for x, z in ((91, 70), (103, 63)):
        v.one(x, PIT + 1, z, WARM)


def den(v):
    """The hoard in the mouth, under the palate."""
    x0 = int(SKULL[0]) - 5
    v.paint(v.box(x0 - 4, F, CZ - 8, 132, F, CZ + 8) & (abs(v.Z - CZ) <= 8.2 - 3.9 * np.clip((v.X - SKULL[0]) / 22.0, 0, 1)), ["polished_blackstone", "blackstone", "polished_blackstone_bricks"], 4, 0.4, 50)
    v.paint(v.box(x0 - 5, F + 1, CZ - 7, x0 - 3, F + 12, CZ + 7) & (((v.Z - CZ) / 7.6) ** 2 + ((v.Y - F) / 12.5) ** 2 < 1), ["netherrack", "soul_soil", "nether_wart_block", "netherrack"], 4, 0.5, 51)   # the throat
    back_ = (((v.Z - CZ) / 8.2) ** 2 + ((v.Y - F) / 13.5) ** 2 < 1) & (v.Y > F)
    v.paint(v.box(x0 - 6, F + 1, CZ - 8, x0 - 4, F + 13, CZ + 8) & back_, BONE, 5, 0.5, 53)                  # bone from outside, with the neck's ridges
    for z in (CZ - 5, CZ, CZ + 5):
        v.paint(v.tube([(x0 - 4, F + 14, CZ + (z - CZ) * 0.6), (x0 - 7, F + 7, z), (x0 - 6, F + 1, z)], 1.2) & (v.Y > F), BONE, 4, 0.5, 54)
    r = np.random.default_rng(8)
    for _ in range(15):                                                # a dragon's hoard, in heaps along both sides
        x, s = r.uniform(x0 - 1, x0 + 14), r.choice([-1, 1])
        q = r.uniform(1.0, 2.1)
        z = CZ + s * (6.6 - 2.6 * max(0, x - SKULL[0]) / 22 - r.uniform(0, 0.8))
        v.paint(v.ell((x, F + 0.6, z), (q, q * 0.95, q)) & (v.Y > F) & (abs(v.Z - CZ) >= 3) & (v.a == v.b("air")), ["raw_gold_block", "gold_block", "raw_gold_block", "gilded_blackstone", "bone_block"], 2, 0.8, 52)
    v.put(v.box(125, F + 1, CZ - 1, 134, F + 5, CZ + 1), "air")          # the poachers have broken a way through the chin
    v.put(v.box(x0 - 1, F, CZ - 1, 135, F, CZ + 1), "red_wool")
    for x in (112, 120):
        v.one(x, int(SKULL[1]) - 6, CZ, HUNG)
        for s in (-1, 1):
            v.one(x, F + 1, CZ + s * 3, "dark_oak_fence")
            v.one(x, F + 2, CZ + s * 3, WARM)


def ways(v):
    """Every road of the place. They come last, so nothing stands in them."""
    road(v, 0, 0, CZ - 3, CZ + 3, ramp([(0, 12), (4, 12), (12, F), (20, F)]), "x", 90, 7, ["blackstone", "polished_blackstone", "blackstone"], "polished_blackstone")
    for x, h in ((3, 12), (9, 15)):
        for z in (CZ - 4, CZ + 4):
            v.paint(v.box(x, h - 4, z, x, h, z), ["polished_blackstone"], 3, 0, 91)
            post(v, x, z, h)
    for z0, z1 in ((0, 14), (SZ - 15, SZ - 1)):
        road(v, SIDE_X - 2, SIDE_X + 2, 0, 0, {z: F for z in range(z0, z1 + 1)}, "z", 93, 5, ["blackstone", "soul_soil", "polished_blackstone"], "polished_blackstone")
    # planks laid from the tail to the skull, round its left side and to its jaws
    walkway = v.tube([(16, F, CZ), (34, F, 47), (48, F, 46), (66, F, 45), (83, F, 43), (89, F, 34), (95, F, 30), (104, F, 30), (118, F, 34), (128, F, 38), (135, F, 44), (136, F, CZ)], 2.3) & (v.Y == F)
    walkway |= v.tube([(84, F, 44), (86, F, 54), (88, F, 60)], 2.0) & (v.Y == F)
    walkway |= v.tube([(84, F, 43), (94, F, 42)], 1.4) & (v.Y == F)      # to the ladder of the platform
    v.put(v.sh(walkway, 0, 1) & ~v.solid(), "air")
    v.paint(walkway & (v.noise(4, 83)[:, 0:1, :] > 0.18), WOOD + ["coarse_dirt"], 3, 0.6, 94)
    for x, z in ((24, 45), (24, 51), (40, 43), (40, 50), (56, 50), (74, 49), (88, 46), (97, 42), (92, 27), (103, 26), (112, 28), (123, 33), (132, 38), (138, 43), (138, 53), (86, 62)):
        for y in (F + 1, F + 2, F + 3):
            if v.get(x, y, z) not in (None, "air"):
                break
        else:
            post(v, x, z)
    # the stair into the pit
    road(v, 0, 0, 66, 68, ramp([(86, F), (88, F), (92, PIT), (93, PIT)]), "x", 95, 5, ["packed_mud", "dark_oak_planks"], "dark_oak")


def scaffold(v):
    """The ladder and the platform beside the neck."""
    z0, z1 = CZ - 14, CZ - 9
    v.paint(v.box(92, DECK, z0, 100, DECK, z1), WOOD, 3, 0.4, 70)
    v.put(v.box(92, DECK + 1, z0, 100, DECK + 5, z1) & ~v.solid(), "air")
    v.put(v.box(93, DECK + 1, z0 + 1, 99, DECK + 4, z1 - 1), "air")
    for x in (92, 100):
        for z in (z0, z1):
            v.put(v.box(x, F + 1, z, x, DECK, z) & ~v.box(0, F + 1, 0, SX, F + 4, 38) | v.box(x, F + 1, z, x, DECK, z), "dark_oak_log[axis=y]")
    v.put((v.box(92, DECK + 1, z0, 100, DECK + 1, z0) | v.box(92, DECK + 1, z0, 92, DECK + 1, z1)) & ~v.solid(), "dark_oak_fence")
    for x in (92, 100):
        v.one(x, DECK + 1, z0, "dark_oak_fence")
        v.one(x, DECK + 2, z0, WARM)
    lx, lz = 94, z1                                                    # up the log at its near edge
    v.put(v.box(lx, F + 1, lz, lx, DECK, lz), "dark_oak_log[axis=y]")
    v.put(v.box(lx, F + 1, lz + 1, lx, DECK, lz + 1), "ladder[facing=south,waterlogged=false]")
    v.put(v.box(lx, DECK + 1, lz, lx, DECK + 3, lz + 1), "air")


def back(v):
    """The way up the dragon's back: from the tail's tip, along the right of its spines, to the highest vertebra. Nothing points at it."""
    path, seg, there = along()
    floor = {}
    for p in path:
        if p[0] <= 68:
            floor[int(round(p[0]))] = (int(np.ceil(p[1] + 1.4)), int(round(p[2])) + 1)
    xs = sorted(floor)
    h = max(F, floor[xs[0]][0] - 1)
    prev = None
    for x in range(xs[0] - 3, xs[-1] + 1):
        y, z = floor.get(x, (F, floor[xs[0]][1]))
        h = min(h + 1, max(y, h)) if x >= xs[0] else F
        zs = range(min(z, prev or z), max(z, prev or z) + 2)
        for q in zs:
            v.put(v.box(x, h + 1, q, x, h + 3, q), "air")
            v.one(x, h, q, BONE[(x + q) % len(BONE)])
        prev = z
    return xs[-1], h, prev


def things(v, gaps):
    G = F + 1
    # ---- guidance, and the professor's camp at the tail
    for z in (CZ - 5, CZ + 5):
        at.console(16, G, z, "briefing", "west", ["DRAGON'S REST", "Dig site", "", "Right-click"])
    for z, facing in ((13, "north"), (SZ - 14, "south")):
        at.console(SIDE_X + 4, G, z, "briefing", facing, ["DRAGON'S REST", "Dig site", "", "Right-click"])
    tent(v, 18, 31, "light_blue")
    at.console(25, G, 41, "folk_prof", "south", ["PROF. ODELL", "Dig leader", "", "Right-click"])
    at.console(29, G, 41, "note_1", "south", ["FIELD NOTE", "Number 1", "", "Right-click"])
    v.one(20, G, 40, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    for x, z in ((18, 41), (22, 41)):
        v.one(x, G, z, "stripped_dark_oak_log[axis=x]")
    # ---- the poachers' camp between the ribs, on the right
    for x, z, cloth in ((52, 52, "red"), (64, 53, "white"), (76, 52, "red")):
        tent(v, x, z, cloth)
    for x, z in ((60, 51), (74, 45)):
        v.one(x, G, z, "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]" if x == 74 else "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    at.console(61, G, 54, "note_2", "north", ["FIELD NOTE", "Number 2", "", "Right-click"])
    # ---- the gaps, each at the foot of its rib
    for n, (x, z, hole) in gaps.items():
        console = (x, G, z + 3)
        end = ("Nearest skull" if n == 1 else "Nearest tail" if n == 4 else "")
        at.console(*console, f"gap_{n}", "south", [f"GAP {n}", end, "", "Right-click"])
        cells = np.argwhere(hole)
        ok = (abs(cells[:, 0] - console[0]) <= GAP_SIDE) & (console[2] - cells[:, 2] >= 0) & (console[2] - cells[:, 2] <= GAP_BACK) & (cells[:, 1] - G >= 0) & (cells[:, 1] - G <= GAP_UP)
        assert ok.all(), (n, console, cells[~ok][:3].tolist())
    # ---- the four crates
    crate(v, "red", 86, 49, "west")
    crate(v, "pale", 24, 79, "north")
    crate(v, "burnt", 101, 75, "north")
    crate(v, "amber", 121, 24, "south")
    for x, z in ((21, 77), (27, 77), (118, 26), (125, 27)):
        post(v, x, z)
    # ---- the third note on the platform
    at.console(97, DECK + 1, CZ - 13, "note_3", "south", ["FIELD NOTE", "Number 3", "", "Right-click"])
    # ---- the vault
    x0 = int(SKULL[0]) - 5
    at.thing(x0, G, CZ, "vault", "chest[facing=east,type=single,waterlogged=false]")
    at.sign(x0 + 1, G, CZ + 2, ["VAULT", "Touch it", "and Varga bites"], 12)
    for z in (CZ - 2, CZ + 2):
        v.one(x0 - 1, G, z, "gold_block")
        v.one(x0 - 1, G + 1, z, WARM)
    # ---- the chests on the way
    for x, y, z in ((23, G, 34), (57, G, 55), (69, G, 56), (98, PIT + 1, 77), (134, G, 55)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    # ---- the hidden ones: behind the eyes, on the back, and in a burrow off the pit
    at.thing(int(SKULL[0]) - 5, int(SKULL[1]) - 2, CZ, "secret_skull", "chest[facing=east,type=single,waterlogged=false]")
    x, y, z = back(v)
    at.thing(x, y + 1, z, "secret_spine", "chest[facing=west,type=single,waterlogged=false]")
    v.paint(v.box(103, PIT - 1, 80, 116, PIT + 5, 88), ROCK, 4, 0.5, 80)
    v.put(v.box(104, PIT + 1, 78, 104, PIT + 2, 84) | v.box(104, PIT + 1, 84, 113, PIT + 2, 84) | v.box(110, PIT + 1, 82, 114, PIT + 3, 86), "air")
    v.one(112, PIT + 1, 86, "shroomlight")
    v.put(v.box(103, PIT + 1, 77, 103, PIT + 2, 78), "bone_block[axis=y]")
    at.thing(114, PIT + 1, 84, "secret_burrow", "chest[facing=west,type=single,waterlogged=false]")
    # ---- a way along the cheek to the left eye, for whoever wonders where the platform's far edge leads
    for x in range(101, int(SKULL[0]) + 8):
        v.put(v.box(x, DECK, CZ - 11, x, DECK, CZ - 10), "bone_block[axis=x]")
        v.put(v.box(x, DECK + 1, CZ - 11, x, DECK + 3, CZ - 10), "air")
    v.put(v.box(100, DECK + 1, CZ - 11, 100, DECK + 3, CZ - 10), "air")
    # ---- the people: light blocks (DragonsRestVenue)
    for (x, y, z), level in (((66, G, 45), 2), ((97, PIT + 1, 70), 4), ((126, G, CZ), 3), ((27, G, 42), 6),
                             ((42, G, 47), 1), ((50, G, 44), 5), ((84, G, 57), 1), ((106, G, 31), 5), ((24, G, 75), 1), ((121, G, 28), 1)):
        at.trainer(x, y, z, level)


def build():
    global at
    v = Vox(SX, SY, SZ, 13)
    at = Place(NAME, v, sign_wood="spruce", sign_color="orange", lamp="shroomlight")
    cavern(v)
    pit(v)
    gaps = skeleton(v)
    skull(v)
    den(v)
    ways(v)
    scaffold(v)
    things(v, gaps)
    for x, y, z in np.argwhere(v.rand(v.top((v.a == v.b("soul_soil")) & (v.Y > F)), 0.03, 3)):          # small fires and small bones on the dunes
        if v.get(x, y + 1, z) == "air" and abs(z - CZ) > 30:
            v.one(x, y + 1, z, ["soul_fire", "bone_block", "wither_rose", "soul_fire"][(x + z) % 4])
    v.connect("dark_oak_fence")
    return v


OPEN = ("air", "light", "spruce_sign", "soul_fire", "wither_rose")


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:soul_sand_valley", "minecraft:nether_wastes"], 32 - LAVA)
    path = RES / "worldgen/structure_set/nether_expeditions.json"      # the set every Nether expedition shares (meridian_gate.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/rest_grunt.json", npc(["Poacher Nix", "Poacher Sorrel", "Poacher Flick", "Poacher Dregs", "Poacher Vane", "Poacher Harrow", "Poacher Moth"], 3, pool(2, 3, [
        ("sandslash", 10), ("mightyena", 8), ("vibrava", 8), ("fraxure", 8), ("krokorok", 8), ("shelgon", 5), ("drilbur", 8)])))
    for who, name, team in (("thorne", "Trapper Thorne", (("krookodile", 8), ("drapion", 8), ("houndoom", 8), ("flygon", 6), ("scrafty", 6))),
                            ("gall", "Digger Gall", (("excadrill", 8), ("tyrantrum", 6), ("aurorus", 6), ("rampardos", 8), ("bastiodon", 8), ("steelix", 5)))):
        write_json(RES / f"npcs/rest_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/rest_head.json", npc(["Boss Varga"], 5, {"type": "simple", "pokemon": [
        "haxorus level=60", "garchomp level=60", "hydreigon level=58", "aerodactyl level=58", "tyranitar level=60", "dragapult level=62"]}))
    folk = npc(["Professor"], 1, {"type": "simple", "pokemon": ["cubone level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/rest_folk.json", folk)


if __name__ == "__main__":
    v = build()
    seen, lost = walk(v, START, at.used, OPEN, ("ladder",))
    lost += [("way in", p) for p in ((SIDE_X, F + 1, 0), (SIDE_X, F + 1, SZ - 1), (0, 13, CZ)) if p not in seen]
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "spruce_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
