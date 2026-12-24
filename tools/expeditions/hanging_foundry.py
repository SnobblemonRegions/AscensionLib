"""The Hanging Foundry (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/hanging_foundry.py
The way in is z = 0; the crucible hangs in the middle and the Forgemaster's hall is at the far end. Local y 11 is the Nether's lava sea.
[--grid FILE] also saves the build for the picture tool."""
import copy
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pol, pool, ramp, road, structure, tables, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "hanging_foundry"
SX, SY, SZ = 112, 80, 128
LAVA = 11
F, G = 32, 33                                                          # the deck, and where people stand on it
CX, CZ = 56, 70                                                        # the crucible
CRANE = F + 24                                                         # the crane's deck
TAP = F - 12                                                           # the tapping floor, beside the pour
SLAG = 12                                                              # the slag bank on the lava
BALL = 43                                                              # the middle of the great Ball; the chest inside stands BALL - 4 (FoundryVenue)
START = (CX, 13, 1)
ROCK = ["netherrack", "blackstone", "basalt", "netherrack", "smooth_basalt", "blackstone"]
IRON = ["polished_basalt", "smooth_basalt", "polished_blackstone", "deepslate_tiles"]
BB = ["polished_blackstone_bricks", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "polished_blackstone"]
COPPER = ["waxed_cut_copper", "waxed_exposed_cut_copper", "waxed_weathered_cut_copper"]
OLD_COPPER = COPPER + ["waxed_oxidized_cut_copper"]
CHAIN = ["deepslate_tiles", "polished_blackstone", "blackstone"]
RAIL = "nether_brick_fence"
FENCE = RAIL + "[east=false,north=false,south=false,waterlogged=false,west=false]"
LAMP, HUNG = "lantern[hanging=false,waterlogged=false]", "lantern[hanging=true,waterlogged=false]"
# FoundryVenue in the mod knows these four: what each part of the unfinished Ball is made of. Nothing else within 8 blocks of its middle may use them.
RAW = {"red": "polished_andesite", "white": "smooth_stone", "black": "polished_deepslate", "gold": "chiseled_deepslate"}
VALVES = {"red": (-15, -15, "red_concrete"), "white": (15, -15, "white_concrete"), "black": (-15, 15, "black_concrete"), "gold": (15, 15, "yellow_concrete")}
LANE = [(0, 2), (1, 2), (2, 2), (2, 1), (2, 0), (2, -1), (2, -2), (1, -2), (0, -2), (-1, -2), (-2, -2), (-2, -1), (-2, 0), (-2, 1), (-2, 2), (-1, 2)]
at = None


def slope(v):
    return 12 + np.clip(v.Z - 3, 0, F - 12)


def cavern(v):
    """One great cave over the lava sea. Its shell keeps the Nether's own caves and lava out."""
    n = v.noise(13, 60, 3)
    wob = (n - 0.5) * 6
    ry = np.where(v.Y < 38, 60, 36)
    d = np.sqrt(((v.X - CX) / 50) ** 2 + ((v.Y - 38) / ry) ** 2 + ((v.Z - CZ) / 49) ** 2) + (n - 0.5) * 0.10
    air = (d < 1) & v.box(4, 9, 6, SX - 5, SY - 5, SZ - 6)
    shelf = (v.Y <= F) & ((v.Z < 37 + wob / 2) & (abs(v.X - CX) < 17 + wob / 2)                           # the yard before the bridge
                          | (abs(v.X - CX) > 42 + wob / 2) & (abs(v.Z - CZ) < 7 + wob / 2)                 # where the side ways come in
                          | (v.Z > 101 + wob / 2) & (abs(v.X - CX) < 16 + wob / 2))                        # under the casting hall
    air &= ~shelf
    air |= (v.Z <= 27) & (((v.X - CX) / (13 + wob)) ** 2 + ((v.Y - slope(v)) / (15 + wob)) ** 2 < 1) & (v.Y > slope(v))
    air |= (np.maximum(abs(v.Z - CZ) - 1, 0) ** 2 + (v.Y - G) ** 2 < (5 + wob / 3) ** 2) & (v.Y > F) & (abs(v.X - CX) > 40)
    v.paint(v.grow(air, 3) & ~air, ROCK, 9, 0.35, 61)
    v.paint(shelf & (v.Y > 4) & (d < 1.08) & ~air, ROCK, 9, 0.35, 62)
    v.put(air, "air")
    v.put(air & (v.Y <= LAVA) & (v.Z > 27), "lava")
    r = np.random.default_rng(20)
    for _ in range(80):                                                # stalactites, a light at the end of some
        x, z = r.integers(8, SX - 8), r.integers(26, SZ - 12)
        col = np.where(air[x, :, z])[0]
        if not len(col) or col[-1] < 50:
            continue
        top, ln, w = col[-1] + 1, r.integers(4, 11), r.uniform(1.4, 3.0)
        v.paint((v.Y <= top) & (v.Y >= top - ln) & (v.rad(x, z) <= w * (1 - (top - v.Y) / (ln + 1))) & air, ROCK, 5, 0.4, 64)
        if r.random() < 0.5:
            v.one(x, top - ln - 1, z, "shroomlight")
    for _ in range(26):                                                # basalt teeth in the lava along the walls
        x, z = pol(CX, CZ, r.uniform(37, 46), r.uniform(0, 360))
        h = r.uniform(3, 12)
        v.paint((v.rad(x, z) <= 2.2 * (1 - (v.Y - 8) / (h + 5))) & (v.Y >= 8) & (v.Y <= LAVA + h) & air, ["basalt[axis=y]", "basalt[axis=y]", "blackstone", "magma_block"], 4, 0.4, 18)


def crucible(v):
    c, A = (CX, G, CZ), v.ang(CX, CZ)
    bowl = lambda r: ((v.X - CX) / r) ** 2 + ((v.Y - G) / (r - 3)) ** 2 + ((v.Z - CZ) / r) ** 2 <= 1
    low = v.Y <= G
    v.paint(bowl(16) & low, IRON, 5, 0.5, 1)
    v.paint(bowl(17.6) & low & ((A + 5) % 30 < 9), ["polished_basalt", "smooth_basalt", "polished_blackstone"], 4, 0.4, 2)
    v.paint(bowl(17.3) & (abs(v.Y - 27) < 1), COPPER, 6, 0.5, 3)
    v.put(v.skin(bowl(16.3) & (v.Y <= 25)) & (v.noise(4, 7) > 0.60), "magma_block")
    # the spout and its pour, beside the tapping floor
    v.paint(v.box(CX + 10, 25, CZ - 17, CX + 27, 29, CZ - 11), IRON, 5, 0.5, 5)
    v.put(bowl(13) & low, "air")
    v.put(bowl(13) & (v.Y <= F - 2), "lava")
    v.put(v.box(CX + 6, 27, CZ - 16, CX + 26, 27, CZ - 12) & ~bowl(13), "lava")
    v.put(v.box(CX + 12, 28, CZ - 16, CX + 26, 28, CZ - 12) & ~bowl(13), "air")
    v.put(v.box(CX + 27, LAVA + 1, CZ - 16, CX + 27, 27, CZ - 12), "lava[level=8]")
    v.put(v.box(CX + 27, 28, CZ - 16, CX + 27, 29, CZ - 12), "air")
    v.paint(v.box(CX + 26, 24, CZ - 18, CX + 28, 30, CZ - 17) | v.box(CX + 26, 24, CZ - 11, CX + 28, 30, CZ - 10), COPPER, 5, 0.4, 6)
    v.paint(v.ring(CX, CZ, 13, 17.8, G, G + 1), BB, 5, 0.5, 4)
    v.put(v.ring(CX, CZ, 14.6, 15.6, G + 1, G + 1) & ((A + 2) % 30 < 5), "shroomlight")
    v.put(v.ring(CX, CZ, 16.6, 17.8, G + 2, G + 2) & (A % 30 < 15), "polished_blackstone_wall")


def ring(v):
    deck = v.ring(CX, CZ, 21, 28, F, F)
    v.paint(deck, BB, 4, 0.5, 8)
    v.paint(v.ring(CX, CZ, 24, 25.2, F, F), ["gilded_blackstone", "chiseled_polished_blackstone", "polished_blackstone"], 3, 0.6, 9)
    v.paint(v.ring(CX, CZ, 26.4, 28, F - 2, F - 1) & (v.a == v.b("air")), IRON, 4, 0.5, 10)
    for k in range(8):                                                 # arms from the ring to the crucible, and struts under it
        a = 45 * k
        (x0, z0), (x1, z1), (x2, z2) = pol(CX, CZ, 16, a), pol(CX, CZ, 23, a), pol(CX, CZ, 11, a)
        v.paint(v.tube([(x0, F, z0), (x1, F, z1)], 1.6, square=True) & (v.a == v.b("air")) & (v.Y <= F), BB, 4, 0.5, 13)
        v.paint(v.tube([(x1, F - 1, z1), ((x1 + x2) / 2, 25, (z1 + z2) / 2), (x2, 22, z2)], 1.1) & (v.a == v.b("air")), IRON, 4, 0.5, 14)
        x, z = pol(CX, CZ, 27, a + 22.5)
        for y in range(F - 8, F - 2):
            v.one(x, y, z, "chain[axis=y,waterlogged=false]" if y > F - 8 else HUNG)
    for a in (45, 135, 246, 294):                                      # the four chains it hangs on
        (x, z), (X, Z) = pol(CX, CZ, 30.5, a), pol(CX, CZ, 37, a)
        v.links((x, F + 4, z), (X, 74, Z), CHAIN, 3.1, 0.8, 5.4)
        v.paint(v.cyl(x, z, 3.2, F - 3, F + 2), COPPER, 4, 0.6, 15)
    for a in (30, 60, 120, 150, 210, 330):
        x, z = pol(CX, CZ, 27.4, a)
        v.paint(v.cyl(round(x), round(z), 0.5, F, F + 4), ["polished_basalt"], 4, 0.4, 12)
        v.one(x, F + 5, z, "shroomlight")
    v.put(v.ring(CX, CZ, 21, 22.1, G, G) & v.sh(deck, dy=1), FENCE)     # nobody walks out over the arms
    for x0, x1, z0, z1 in ((CX - 3, CX + 3, 34, 44), (CX - 3, CX + 3, 96, 105), (CX - 45, CX - 26, CZ - 10, CZ + 10), (CX + 26, CX + 45, CZ - 10, CZ + 10)):
        m = v.box(x0, F, z0, x1, F, z1) & (v.rad(CX, CZ) >= 21)        # the bridges and the two side platforms
        v.paint(m, BB, 4, 0.5, 30)
        long_x = x1 - x0 > z1 - z0
        beam = v.box(x0, F - 2, z0, x1, F - 1, z1) & (v.a == v.b("air")) & (((v.Z - CZ) % 9 < 1.5) if long_x else (abs(v.X - CX) > 2))
        v.paint(beam & (v.rad(CX, CZ) > 25), IRON, 4, 0.5, 32)


def spiral(v, x, z, y0, y1, first, doors):
    """A square tower with a stair round its core, from y0 up to y1. first: where on the lane it begins; doors: (dx, dz, floor)."""
    n = y1 - y0
    shell = v.box(x - 3, y0 - 1, z - 3, x + 3, y1 + 6, z + 3)
    v.paint(shell, BB, 4, 0.5, 40 + first)
    v.paint(shell & (abs(v.X - x) == 3) & (abs(v.Z - z) == 3), ["polished_basalt[axis=y]"], 3, 0, 41)
    v.paint(v.box(x - 3, y1 + 6, z - 3, x + 3, y1 + 7, z + 3), OLD_COPPER, 3, 0.5, 42)
    for k in range(1, 5):                                              # it hangs: its foot tapers off
        v.paint(v.box(x - 3 + k // 2, y0 - 1 - k, z - 3 + k // 2, x + 3 - k // 2, y0 - 1 - k, z + 3 - k // 2), IRON, 4, 0.5, 43)
    v.put(v.box(x - 2, y0 + 1, z - 2, x + 2, y1 + 5, z + 2) & ~v.box(x - 1, 0, z - 1, x + 1, SY, z + 1), "air")
    v.put(v.box(x - 2, y0, z - 2, x + 2, y0, z + 2), "polished_blackstone")
    cell = lambda j: (x + LANE[(first + j) % 16][0], z + LANE[(first + j) % 16][1])
    for j in range(n + 1, n + 12):                                     # the landing at the top
        v.one(cell(j)[0], y1, cell(j)[1], "polished_blackstone")
    for j in range(1, n + 1):
        (px, pz), (cx, cz) = cell(j - 1), cell(j)
        face = {(1, 0): "east", (-1, 0): "west", (0, 1): "south", (0, -1): "north"}[(cx - px, cz - pz)]
        v.one(cx, y0 + j, cz, "polished_blackstone" if j == n else f"polished_blackstone_brick_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]")
        if j > 1:
            v.one(cx, y0 + j - 1, cz, "polished_blackstone_bricks")
    for y in range(y0 + 3, y1 + 4, 5):                                 # lights in the core, on every side
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            v.one(x + dx, y, z + dz, "shroomlight")
        for dx, dz in ((3, 0), (-3, 0), (0, 3), (0, -3)):
            v.one(x + dx, y + 1, z + dz, "orange_stained_glass")
    for dx, dz, y in doors:
        X, Z = x + 3 * dx, z + 3 * dz
        v.put(v.box(X - abs(dz), y + 1, Z - abs(dx), X + abs(dz), y + 3, Z + abs(dx)), "air")
        v.put(v.box(X - abs(dz), y, Z - abs(dx), X + abs(dz), y, Z + abs(dx)), "polished_blackstone")


def crane(v):
    """Two copper rails on four legs, a walk along them, the cab, and the great Ball under it."""
    for z in (CZ - 29, CZ + 29):
        for s in (-1, 1):
            v.paint(v.box(CX + s * 7 - 1, F - 1, z - 1, CX + s * 7 + 1, CRANE + 1, z + 1), IRON, 4, 0.5, 16)
    v.put(v.box(CX - 24, CRANE + 1, CZ - 29, CX + 3, CRANE + 5, CZ - 26) | v.box(CX - 8, CRANE - 1, CZ - 29, CX + 8, CRANE + 5, CZ + 29), "air")
    v.paint(v.box(CX - 8, CRANE - 2, CZ - 30, CX - 6, CRANE, CZ + 30) | v.box(CX + 6, CRANE - 2, CZ - 30, CX + 8, CRANE, CZ + 30), OLD_COPPER, 7, 0.4, 18)
    for z in range(CZ - 26, CZ + 30, 6):
        v.paint(v.box(CX - 6, CRANE - 2, z, CX + 6, CRANE - 1, z), IRON, 4, 0.5, 19)
    v.paint(v.box(CX - 25, CRANE, CZ - 29, CX + 2, CRANE, CZ - 26) | v.box(CX - 2, CRANE, CZ - 29, CX + 2, CRANE, CZ - 6), BB, 4, 0.5, 21)
    v.paint(v.box(CX - 5, CRANE, CZ - 16, CX + 5, CRANE, CZ - 7), BB, 4, 0.5, 22)                         # room for a battle
    v.put((v.box(CX - 25, CRANE + 1, CZ - 29, CX + 2, CRANE + 1, CZ - 29) | v.box(CX - 19, CRANE + 1, CZ - 26, CX - 3, CRANE + 1, CZ - 26)
           | v.box(CX - 5, CRANE + 1, CZ - 16, CX + 5, CRANE + 1, CZ - 7) & (abs(v.X - CX) == 5)), FENCE)          # or along the rails
    # the cab
    v.paint(v.box(CX - 6, CRANE, CZ - 6, CX + 6, CRANE, CZ + 6), BB, 4, 0.5, 20)
    v.paint(v.box(CX - 6, CRANE + 1, CZ - 6, CX + 6, CRANE + 6, CZ + 6), OLD_COPPER, 5, 0.4, 23)
    v.put(v.box(CX - 5, CRANE + 1, CZ - 5, CX + 5, CRANE + 5, CZ + 5), "air")
    v.put(v.box(CX - 1, CRANE + 1, CZ - 6, CX + 1, CRANE + 3, CZ - 6), "air")
    v.put((v.box(CX - 6, CRANE + 2, CZ - 4, CX + 6, CRANE + 4, CZ + 4) & (abs(v.X - CX) == 6) | v.box(CX - 4, CRANE + 2, CZ + 6, CX + 4, CRANE + 4, CZ + 6)) & ((v.X + v.Z) % 4 != 0), "orange_stained_glass")
    for s in (-1, 1):
        v.one(CX + s * 4, CRANE + 5, CZ - 3, HUNG)
        v.one(CX + s * 4, CRANE + 5, CZ + 4, HUNG)
    # the Ball: a hollow casting, in bare metal until somebody pours it
    c = (CX, BALL, CZ)
    v.pokeball(c, 7.5, [RAW["red"]], [RAW["white"]], [RAW["black"]], [RAW["gold"]], axis=(0, 0, -1))
    v.put(v.skin(v.dist(c) <= 7.5) & (v.Y < BALL - 5) & (v.noise(3, 21) > 0.5), "magma_block")
    v.put(v.dist(c) <= 5.9, "air")
    v.paint(v.cyl(CX, CZ, 5.6, BALL - 5, BALL - 5) & (v.dist(c) <= 7), IRON[:2], 3, 0.5, 24)
    for dx, dz in ((3, 0), (-3, 0), (0, -3)):
        v.one(CX + dx, BALL - 5, CZ + dz, "shroomlight")
    # its hanger: a caged ladder from a hatch in the cab's floor
    top = BALL + 7
    v.put(v.box(CX - 1, top, CZ + 1, CX + 1, CRANE - 1, CZ + 3), "iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]")
    for s in (-1, 1):
        v.links((CX + s * 4, CRANE - 4, CZ), (CX + s * 4, BALL + 6, CZ), CHAIN, 1.6, 0.7, 2.6)
    v.put(v.box(CX, BALL - 4, CZ + 3, CX, CRANE - 1, CZ + 3), "polished_basalt[axis=y]")
    v.put(v.box(CX, BALL - 4, CZ + 2, CX, CRANE, CZ + 2), "ladder[facing=north,waterlogged=false]")


def stations(v):
    # ---- the bellows, on the left
    for s in (-1, 1):
        z = CZ + s * 7
        for x in range(CX - 43, CX - 31):
            h = 2 + (x - (CX - 43)) // 3
            v.paint(v.box(x, G, z - 2, x, G + h, z + 2), ["brown_terracotta", "brown_terracotta", "terracotta"] if x % 2 else ["brown_concrete", "brown_terracotta"], 3, 0.4, 50)
            v.put(v.box(x, G + h + 1, z - 2, x, G + h + 1, z + 2), "waxed_cut_copper_slab[type=bottom,waterlogged=false]")
        v.paint(v.tube([(CX - 31, G + 3, z), (CX - 29, G + 7, z), (CX - 23, G + 7, CZ + s * 5), (CX - 17, G + 2, CZ + s * 4)], 1.0), COPPER, 4, 0.4, 51)
    v.put(v.box(CX - 41, G, CZ + 6, CX - 33, G + 1, CZ + 8), "air")    # one of them is hollow, and open at the back
    v.put(v.box(CX - 43, G, CZ + 7, CX - 42, G + 1, CZ + 7), "air")
    v.one(CX - 36, G, CZ + 6, "shroomlight")
    # ---- the mould shop, on the right
    for s, block in ((-1, ["red_concrete"]), (1, ["white_concrete"])):
        c = (CX + 38, F, CZ + s * 6)
        half = (v.dist(c) <= 3.6) & (v.Y > F)
        v.paint(half, block, 3, 0.4, 52)
        v.put(half & (v.Y == G), "black_concrete")
        v.paint((v.rad(c[0], c[2]) <= 4.6) & (v.Y == F), ["polished_deepslate"], 3, 0, 53)
        v.put(v.box(c[0] + 5, G, c[2] - 1, c[0] + 6, G, c[2] + 1), "smooth_stone")
    for i, z in enumerate(range(CZ - 9, CZ + 10, 3)):                   # finished ones on the shelf at the back
        if abs(z - CZ) > 3:
            v.put(v.box(CX + 30, G, z, CX + 30, G + 2, z), "polished_basalt[axis=y]")
            v.one(CX + 30, G + 3, z, ["red_concrete", "shroomlight"][i % 2])
    # ---- the tapping floor, down beside the pour
    v.put(v.box(CX + 26, TAP + 1, CZ - 29, CX + 41, TAP + 6, CZ - 18), "air")
    v.paint(v.box(CX + 26, TAP - 1, CZ - 29, CX + 41, TAP, CZ - 18), BB, 4, 0.5, 54)
    v.paint(v.box(CX + 29, 8, CZ - 27, CX + 30, TAP - 2, CZ - 26) | v.box(CX + 38, 8, CZ - 27, CX + 39, TAP - 2, CZ - 26) | v.box(CX + 29, 8, CZ - 20, CX + 30, TAP - 2, CZ - 19), IRON, 3, 0.4, 55)
    for i in range(4):                                                 # ingot moulds, some still hot
        x = CX + 29 + i * 3
        v.put(v.box(x, TAP + 1, CZ - 20, x + 1, TAP + 1, CZ - 19), "polished_blackstone_slab[type=bottom,waterlogged=false]")
        v.put(v.box(x, TAP, CZ - 20, x + 1, TAP, CZ - 19), ["magma_block", "waxed_copper_block", "iron_block", "magma_block"][i])


def slag(v):
    """A bank of slag under the mould shop, and the castings that went wrong."""
    c = (CX + 36, SLAG, CZ)
    bank = (((v.X - c[0]) / 9) ** 2 + ((v.Z - c[2]) / 11) ** 2 + (v.noise(5, 70)[:, 0:1, :] - 0.5) * 0.5 < 1) & (v.Y >= 7) & (v.Y <= SLAG)
    v.put((((v.X - c[0]) / 9) ** 2 + ((v.Z - c[2]) / 11) ** 2 < 1.1) & (v.Y > SLAG) & (v.Y < SLAG + 13) & (v.a != v.b("air")) & (v.X < CX + 48), "air")
    v.paint(bank, ["blackstone", "basalt", "blackstone", "gilded_blackstone"], 3, 0.6, 71)
    road(v, CX + 37, CX + 39, 0, 0, ramp([(CZ - 18, TAP), (CZ - 10, SLAG), (CZ - 7, SLAG)]), "z", 72, 5, ["blackstone", "polished_blackstone", "basalt"], "polished_blackstone")
    b = (CX + 35, SLAG + 4, CZ + 2)
    v.pokeball(b, 5.6, ["red_concrete", "red_nether_bricks"], ["white_concrete", "diorite"], ["black_concrete"], ["shroomlight"], axis=(-1, 0.3, 0.4), up=(0.35, 1, 0.3))
    v.put((v.dist(b) <= 4.4) & (v.Y > SLAG), "air")
    v.put((v.dist(b) <= 6) & (abs(v.X - b[0] - 1) < 1.6 + v.noise(3, 73)) & (v.Z < b[2]) & (v.Y > SLAG) & (v.Y < SLAG + 5), "air")          # it burst
    v.pokeball((CX + 30, SLAG + 1, CZ - 6), 2.4, ["red_nether_bricks"], ["diorite"], ["black_concrete"], ["blackstone"], axis=(0.4, 1, 0.2), up=(1, 0.2, 0.3))
    v.one(CX + 41, SLAG + 1, CZ - 4, LAMP)


def hall(v):
    """The Forgemaster's casting hall, and the vault behind it."""
    v.paint(v.box(CX - 13, F - 3, 104, CX + 13, F + 15, 119), BB, 4, 0.5, 24)
    v.paint(v.box(CX - 6, F - 2, 118, CX + 6, F + 8, 126), BB, 4, 0.5, 25)
    v.put(v.box(CX - 11, G, 106, CX + 11, F + 13, 117), "air")
    v.paint(v.box(CX - 11, F, 106, CX + 11, F, 117), ["polished_blackstone", "polished_blackstone_bricks", "polished_blackstone"], 4, 0.5, 26)
    v.pokeball_disc(CX, 111, 4.6, F, ["red_concrete"], ["white_concrete"], ["black_concrete"], ["shroomlight"])
    v.put(v.box(CX - 2, G, 103, CX + 2, F + 6, 105), "air")
    for x in range(CX - 13, CX + 14, 5):                               # pillars, and hot windows between them
        v.paint(v.box(x, F, 103, x, F + 16, 103) & ~v.box(CX - 2, 0, 0, CX + 2, F + 6, SZ), ["polished_basalt[axis=y]"], 4, 0, 27)
        if abs(x + 2 - CX) > 4 and x < CX + 12:
            v.put(v.box(x + 1, F + 4, 104, x + 4, F + 9, 105), "orange_stained_glass")
    v.pokeball((CX, F + 11, 103), 3.2, ["red_concrete"], ["white_concrete"], ["black_concrete"], ["shroomlight"], axis=(0, 0, -1))
    v.put(v.box(CX - 11, G, 106, CX + 11, F + 13, 117) & (v.dist((CX, F + 11, 103)) <= 3.2), "air")
    for i in range(4):                                                 # a stepped copper roof
        v.paint(v.box(CX - 14 + i * 2, F + 16 + i, 102 + i, CX + 14 - i * 2, F + 16 + i, 120 - i), OLD_COPPER, 5, 0.5, 28)
    for s in (-1, 1):
        for z in (108, 112, 116):                                      # the furnaces
            v.paint(v.box(CX + s * 11, G, z - 1, CX + s * 11, F + 5, z + 1), ["bricks", "red_nether_bricks", "nether_bricks"], 3, 0.5, 29)
            v.put(v.box(CX + s * 11, G + 1, z, CX + s * 11, G + 2, z), "shroomlight")
            v.one(CX + s * 10, G, z, f"blast_furnace[facing={'west' if s > 0 else 'east'},lit=true]")
        for z in (108, 114):
            v.put(v.box(CX + s * 6, F + 10, z, CX + s * 6, F + 13, z), "chain[axis=y,waterlogged=false]")
            v.one(CX + s * 6, F + 9, z, HUNG)
        v.one(CX + s * 5, G, 116, "anvil[facing=north]")
    v.put(v.box(CX - 1, G, 117, CX + 1, G + 2, 119), "air")
    v.put(v.box(CX - 4, G, 120, CX + 4, G + 4, 124), "air")
    v.paint(v.box(CX - 4, F, 118, CX + 4, F, 124), ["polished_blackstone"], 3, 0, 31)
    v.put(v.box(CX, G, 114, CX, G, 122), "red_carpet")
    for s in (-1, 1):
        v.put(v.box(CX + s * 4, G, 121, CX + s * 4, G, 123), "iron_block")
        v.put(v.box(CX + s * 4, G + 1, 122, CX + s * 4, G + 1, 123), "raw_iron_block")
        v.one(CX + s * 3, G + 4, 122, HUNG)


def ways(v):
    road(v, CX - 3, CX + 3, 0, 0, ramp([(0, 12), (3, 12), (23, F), (34, F)]), "z", 90, 6, BB, "polished_blackstone_brick")
    for z in (3, 9, 15, 21, 28):
        y = 12 + max(0, min(z - 3, F - 12))
        for s in (-1, 1):
            v.paint(v.box(CX + s * 4, y - 3, z, CX + s * 4, y + 2, z), ["polished_basalt[axis=y]"], 3, 0, 91)
            v.one(CX + s * 4, y + 3, z, LAMP)
    for s in (-1, 1):
        flip = lambda x: x if s < 0 else SX - 1 - x
        road(v, 0, 0, CZ - 2, CZ + 2, {flip(x): F for x in range(0, 14)}, "x", 92, 5, BB, "polished_blackstone_brick")
    v.paint(v.box(CX - 24, F, CZ - 20, CX - 16, F, CZ - 18) | v.box(CX + 16, F, CZ - 20, CX + 24, F, CZ - 18), BB, 4, 0.5, 93)               # from the ring to both towers


def things(v):
    # ---- the yard: the office with the first log, and the apprentice
    for x in (CX - 5, CX + 5):
        at.console(x, G, 26, "briefing", "north", ["THE FOUNDRY", "What to do", "", "Right-click"])
    for s in (-1, 1):
        at.console(CX + s * 44, G, CZ + 3 * s, "briefing", "north" if s > 0 else "south", ["THE FOUNDRY", "What to do", "", "Right-click"])
    v.put(v.box(CX - 13, G, 27, CX + 13, G + 5, 34) & (abs(v.X - CX) > 4), "air")
    v.paint(v.box(CX - 13, F, 27, CX + 13, F, 34), BB, 4, 0.5, 94)
    at.console(CX - 8, G, 30, "folk_nell", "east", ["NELL", "Apprentice", "", "Right-click"])
    o = v.box(CX + 8, G, 28, CX + 13, G + 4, 34)
    v.paint(o, ["bricks", "red_nether_bricks", "bricks"], 3, 0.5, 95)
    v.put(v.box(CX + 8, G, 29, CX + 12, G + 3, 33), "air")
    v.put(v.box(CX + 8, G + 3, 28, CX + 8, G + 3, 34), "waxed_cut_copper")
    v.one(CX + 10, G + 3, 31, HUNG)
    log = lambda n: [f"WORK LOG {n}", "The last", "good pour", "Right-click"]
    at.console(CX + 12, G, 31, "log_1", "west", log(1))
    at.console(CX - 4, CRANE + 1, CZ, "log_2", "east", log(2))
    at.console(CX + 34, TAP + 1, CZ - 28, "log_3", "south", log(3))
    # ---- the four valves on the ring, each with its pipe
    for name, (dx, dz, colour) in VALVES.items():
        x, z, s = CX + dx, CZ + dz, (1 if dz > 0 else -1)
        v.paint(v.box(x - 2, F, min(z, z + s * 3), x + 2, F, max(z, z + s * 3)), BB, 3, 0.5, 96)
        v.put(v.box(x - 2, G, min(z, z + s * 3), x + 2, G + 3, max(z, z + s * 3)), "air")
        ex, ez = pol(CX, CZ, 15.5, np.degrees(np.arctan2(dz, dx)))
        pipe = v.tube([(x, G + 1, z - s * 1.4), ((x + ex) / 2, G + 3, (z + ez) / 2), (ex, G + 1.5, ez)], 1.1)
        v.put(pipe & (v.Y > F) & (s * (v.Z - z) < 0), colour)
        at.console(x, G, z, "valve_" + name, "south" if s > 0 else "north", [name.upper() + " VALVE", "", "", "Right-click"])
        back = v.box(x - 2, G, z - s, x + 2, G + 3, z - s)               # the manifold behind it, too high to climb
        v.paint(back, COPPER, 3, 0.4, 97)
        v.put(back & (abs(v.X - x) <= 1) & (v.Y > G) & (v.Y < G + 3) | v.box(x - 1, G, z, x - 1, G + 1, z) | v.box(x + 1, G, z, x + 1, G + 1, z), colour)
    at.sign(CX - 7, G, 45, ["CRANE", "up the tower", "Log 2"], 8)
    at.sign(CX + 7, G, 45, ["TAPPING FLOOR", "down the tower", "Log 3"], 8)
    # ---- the vault, and the chests
    at.thing(CX, G, 123, "vault", "chest[facing=north,type=single,waterlogged=false]")
    at.sign(CX + 2, G, 123, ["VAULT", "For whoever", "finishes the Ball"], 8)
    for x, y, z in ((CX + 9, G, 33), (CX - 34, G, CZ - 3), (CX + 32, G, CZ + 9), (CX + 40, TAP + 1, CZ - 28), (CX + 5, CRANE + 1, CZ - 4), (CX - 9, G, 106)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    v.one(CX - 1, CRANE + 1, CZ + 1, "waxed_copper_block")             # what stands round the hatch
    v.one(CX, CRANE + 1, CZ + 1, "raw_iron_block")
    v.one(CX - 1, CRANE + 1, CZ + 2, "raw_iron_block")
    v.one(CX - 1, CRANE + 2, CZ + 2, "waxed_copper_block")
    chest = "chest[facing={},type=single,waterlogged=false]"
    at.thing(CX, BALL - 4, CZ, "secret_ball", chest.format("south"))
    at.thing(CX + 35, SLAG + 1, CZ + 5, "secret_slag", chest.format("north"))
    at.thing(CX - 34, G, CZ + 7, "secret_bellows", chest.format("west"))
    # ---- the people: light blocks (FoundryVenue)
    for (x, y, z), level in (((CX - 38, G, CZ), 2), ((CX + 38, G, CZ), 4), ((CX, CRANE + 1, CZ - 11), 6), ((CX, G, 113), 3), ((CX - 10, G, 32), 7),
                             ((CX + 6, G, 32), 1), ((CX + 7, G, 108), 1), ((CX + 33, TAP + 1, CZ - 23), 1), ((CX - 24, G, CZ + 6), 5), ((CX + 24, G, CZ + 6), 5)):
        if v.get(x, y, z) == "red_carpet":
            v.one(x, y, z, "air")
        at.trainer(x, y, z, level)


OPEN = ("air", "light", "crimson_sign", "red_carpet")


def tall(v):
    """The build with nothing free on top of a fence or a wall: they are half a block too high to climb."""
    w = copy.copy(v)
    w.a = v.a.copy()
    w.ix, w.pal = dict(v.ix), list(v.pal)
    high = np.array([p.startswith(RAIL) or p.partition("[")[0].endswith("_wall") for p in v.pal] + [False])[v.a]
    w.a[v.sh(high, dy=1) & (v.a == v.b("air"))] = w.b("barrier")
    return w


def details(v):
    """What makes it a Poke Ball foundry. It comes before the working blocks and the people, who clear or claim their own cells."""
    lit = "shroomlight"
    # ---- the yard: a gate with the Ball on it, and stock waiting to be shipped
    for s in (-1, 1):
        v.paint(v.box(CX + s * 9 - 1, G, 23, CX + s * 9 + 1, G + 8, 25) & (v.a == v.b("air")), IRON, 3, 0.4, 110)
        v.pokeball((CX + s * 13, G + 1, 25), 1.9, ["red_concrete"], ["white_concrete"], ["black_concrete"], [lit], axis=(-s, 0, 0.4))
    v.paint(v.box(CX - 10, G + 8, 23, CX + 10, G + 10, 25) & (v.a == v.b("air")), OLD_COPPER, 4, 0.4, 111)
    v.pokeball((CX, G + 10, 23), 3.0, ["red_concrete"], ["white_concrete"], ["black_concrete"], [lit], axis=(0, 0, -1))
    v.put((v.dist((CX, G + 10, 23)) <= 3.2) & (v.Z > 25), "air")
    # ---- the office: a desk, shelves, plans on the wall
    v.one(CX + 9, G, 29, "chiseled_bookshelf[facing=south,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=false,slot_3_occupied=true,slot_4_occupied=true,slot_5_occupied=false]")
    v.one(CX + 9, G + 1, 29, "chiseled_bookshelf[facing=south,slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=true,slot_4_occupied=true,slot_5_occupied=true]")
    v.one(CX + 10, G, 29, "cartography_table")
    # ---- the bellows: copper frames, a fire between hose and lung, and gauges
    for s in (-1, 1):
        z = CZ + s * 7
        for x in (CX - 43, CX - 38, CX - 32):
            h = 2 + (x - (CX - 43)) // 3
            v.put(v.box(x, G, z - 2, x, G + h, z + 2) & (abs(v.Z - z) == 2), "waxed_cut_copper")
        for x, y in ((CX - 40, G + 1), (CX - 36, G + 2), (CX - 34, G + 2)):
            v.put(v.box(x, y, z - s * 2, x, y, z - s * 2), lit)
        v.paint(v.box(CX - 30, G, z - 1, CX - 28, G + 4, z + 1) & (v.a == v.b("air")), ["bricks", "red_nether_bricks", "nether_bricks"], 3, 0.5, 112)
        v.one(CX - 30, G + 1, z - s, "magma_block")
        v.put(v.box(CX - 29, G + 5, z, CX - 29, G + 9, z) & (v.a == v.b("air")), "polished_basalt[axis=y]")
        v.put(v.box(CX - 29, G + 10, z, CX - 29, G + 10, z) & (v.a == v.b("air")), lit)
    # ---- the mould shop: a rail with shells on hooks, and light
    for x in (CX + 31, CX + 45):
        for z in (CZ - 4, CZ + 4):
            v.put(v.box(x, G, z, x, G + 8, z) & (v.a == v.b("air")), "polished_basalt[axis=y]")
    v.paint((v.box(CX + 31, G + 9, CZ - 4, CX + 45, G + 9, CZ - 4) | v.box(CX + 31, G + 9, CZ + 4, CX + 45, G + 9, CZ + 4)) & (v.a == v.b("air")), COPPER, 3, 0.4, 113)
    for i, x in enumerate((CX + 34, CX + 38, CX + 42)):
        for z in (CZ - 4, CZ + 4):
            v.one(x, G + 8, z, "chain[axis=y,waterlogged=false]")
            v.pokeball((x, G + 6, z), 1.4, ["red_concrete"], ["white_concrete"], ["black_concrete"], [lit], axis=(0, 0, 1 if z < CZ else -1))
        for z in (CZ - 4, CZ + 4):
            v.one(x + 2, G + 8, z, HUNG) if i < 2 else None
    # ---- the casting hall: the Ball in glass and copper over the vault's door, beams, racks of new Balls
    d = np.hypot(v.X - CX, v.Y - (F + 9))
    wall = v.Z == 118
    v.paint(wall & (d <= 5.2), COPPER, 3, 0.4, 114)
    v.put(wall & (d <= 4.4) & (v.Y > F + 9), "red_concrete")
    v.put(wall & (d <= 4.4) & (v.Y < F + 9), "white_concrete")
    v.put(wall & (d <= 4.4) & (v.Y == F + 9), "black_concrete")
    v.put(wall & (d <= 1.5), "black_concrete")
    v.put(wall & (d <= 0.6), lit)
    for z in (107, 111, 115):
        v.paint(v.box(CX - 10, F + 13, z, CX + 10, F + 13, z), IRON, 3, 0.4, 115)
        for s in (-1, 1):
            v.one(CX + s * 3, F + 12, z, "chain[axis=y,waterlogged=false]")
            v.one(CX + s * 3, F + 11, z, HUNG)
    for s in (-1, 1):
        for x in (7, 9):
            v.put(v.box(CX + s * x, G, 117, CX + s * x, G, 117), "polished_basalt[axis=y]")
            v.pokeball((CX + s * x, G + 2, 117), 1.1, ["red_concrete"], ["white_concrete"], ["black_concrete"], [lit], axis=(0, 0, -1))
    # ---- the vault: light, and what it is guarding
    for s in (-1, 1):
        v.one(CX + s * 4, G + 2, 120, lit)
        v.one(CX + s * 4, G, 120, "waxed_chiseled_copper")
        v.one(CX + s * 4, G + 1, 120, "polished_basalt[axis=y]")
        v.one(CX + s * 4, G + 2, 122, "gold_block")
        v.one(CX + s * 2, G, 124, "waxed_chiseled_copper")
        v.one(CX + s * 2, G + 1, 124, LAMP)


def rails(v):
    """A fence wherever somebody on foot could step or slip off into the lava, or fall far. Diagonal gaps count: a player fits between two posts."""
    placed = 0
    for _ in range(6):
        w = tall(v)
        seen, _ = walk(w, START, {}, OPEN, ("ladder",))
        kinds = [p.partition("[")[0] for p in w.pal]
        free = np.array([k in OPEN for k in kinds] + [False])[w.a]
        safe = np.array([k == "ladder" for k in kinds] + [False])[w.a]
        lava = np.array([k == "lava" for k in kinds] + [False])[w.a]
        edges = set()
        for x, y, z in seen:
            if safe[x, y, z] or safe[x, y - 1, z]:
                continue
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    X, Z = x + dx, z + dz
                    if not (dx or dz) or not (0 <= X < SX and 0 <= Z < SZ) or not (free[X, y, Z] and free[X, y + 1, Z]):
                        continue
                    b = y - 1
                    while b > 0 and free[X, b, Z]:
                        b -= 1
                    if lava[X, b, Z] or y - 1 - b > 7:
                        edges.add((x, y, z))
        if not edges:
            return placed
        for x, y, z in edges:
            if v.get(x, y, z) != "air":
                sys.exit(f"An open edge at {(x, y, z)}, where {v.get(x, y, z)} stands")
            v.one(x, y, z, FENCE if y > SLAG + 2 else "blackstone_wall")
        placed += len(edges)
    sys.exit(f"{len(edges)} open edges are left, one at {next(iter(edges))}")


def glow(v):
    """Light nobody sees the source of: over every walkway, round the great Ball, and on the hall's Ball. Without it the deltas' fog swallows the place."""
    put = 0
    def light(x, y, z, level):
        nonlocal put
        if 0 <= x < SX and 0 <= y < SY and 0 <= z < SZ and v.get(x, y, z) == "air":
            v.one(x, y, z, f"light[level={level},waterlogged=false]")
            put += 1
            return True
        return False
    seen, _ = walk(tall(v), START, {}, OPEN, ("ladder",))
    for x, y, z in sorted(seen):
        if x % 5 == 1 and z % 5 == 0:
            light(x, y + 3, z, 13) or light(x, y + 2, z, 13)
    for up in range(-2, 3):
        for a in range(0, 360, 30):
            high = up * 32
            x, z = pol(CX, CZ, 10.5 * np.cos(np.radians(high)), a + 15 * (up % 2))
            light(int(round(x)), int(round(BALL + 10.5 * np.sin(np.radians(high)))), int(round(z)), 15)
    for a in range(0, 360, 45):
        light(int(round(CX + 5 * np.cos(np.radians(a)))), int(round(F + 9 + 5 * np.sin(np.radians(a)))), 116, 14)
    return put


def build():
    global at
    v = Vox(SX, SY, SZ, 17)
    at = Place(NAME, v, sign_wood="crimson", sign_color="orange", lamp="shroomlight")
    cavern(v)
    crucible(v)
    ring(v)
    crane(v)
    stations(v)
    slag(v)
    hall(v)
    ways(v)
    spiral(v, CX - 22, CZ - 22, F, CRANE, 0, ((0, 1, F), (0, -1, CRANE)))
    spiral(v, CX + 22, CZ - 22, TAP, F, 4, ((1, 0, TAP), (0, 1, F)))
    details(v)
    things(v)
    print("fences set along the edges:", rails(v))
    print("hidden lights:", glow(v))
    v.connect(RAIL, "iron_bars")
    return v


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:basalt_deltas", "minecraft:nether_wastes"], 32 - LAVA)
    path = RES / "worldgen/structure_set/nether_expeditions.json"      # the set every Nether expedition shares (meridian_gate.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/foundry_grunt.json", npc(["Smelter Oz", "Smelter Brynn", "Smelter Cole", "Smelter Ash", "Smelter Greta", "Smelter Flint", "Smelter Ida"], 3, pool(2, 3, [
        ("magneton", 10), ("klang", 8), ("lairon", 8), ("slugma", 6), ("rolycoly", 6), ("mawile", 8), ("varoom", 8), ("bronzor", 6)])))
    for who, name, team in (("bessa", "Foreman Bessa", (("magmortar", 8), ("torkoal", 8), ("coalossal", 8), ("camerupt", 6), ("magcargo", 5))),
                            ("tarn", "Foreman Tarn", (("aggron", 8), ("bronzong", 8), ("copperajah", 8), ("probopass", 5), ("orthworm", 6))),
                            ("pike", "Foreman Pike", (("magnezone", 8), ("klinklang", 8), ("electivire", 8), ("skarmory", 6), ("revavroom", 6)))):
        write_json(RES / f"npcs/foundry_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/foundry_head.json", npc(["Forgemaster Hild"], 5, {"type": "simple", "pokemon": [
        "tinkaton level=60", "corviknight level=60", "heatmor level=58", "magnezone level=58", "aggron level=60", "metagross level=62"]}))
    folk = npc(["Apprentice"], 1, {"type": "simple", "pokemon": ["magnemite level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/foundry_folk.json", folk)


if __name__ == "__main__":
    v = build()
    lava = np.argwhere(np.array([p.startswith("lava") for p in v.pal] + [False])[v.a])
    for kind, cells in at.used.items():                                # nobody stands at the lava's edge to use something
        for c in cells:
            near = np.abs(lava - np.array(c[:3]))
            near = lava[(near.max(axis=1) <= 4) & (near[:, 1] <= 1)]
            if len(near):
                sys.exit(f"{kind} at {tuple(c[:3])} has lava beside it, at {tuple(near[0])}")
    seen, lost = walk(tall(v), START, at.used, OPEN, ("ladder",))
    lost += [("way in", p) for p in ((0, G, CZ), (SX - 1, G, CZ), (CX, 13, 0)) if p not in seen]
    for a in range(0, 360, 5):                                         # the pour is a race round the ring: nothing may block it
        x, z = (int(round(c)) for c in pol(CX, CZ, 24.5, a))
        if (x, G, z) not in seen:
            lost.append(("the ring is blocked", (x, G, z)))
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "crimson_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
