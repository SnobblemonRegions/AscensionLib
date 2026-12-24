"""The Cinder Colosseum (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/cinder_colosseum.py
Front (the way in) is z = 0, the Champion's box is at the far end. Local y 11 is the Nether's lava sea. [--grid FILE] also saves the build for the picture tool."""
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pol, pool, ramp, road, structure, tables, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "cinder_colosseum"
SX, SY, SZ = 112, 74, 128
LAVA = 11
F = 16                                                                 # the arena's floor, and the forecourt's
CX, CZ = 56, 68                                                        # the arena's middle
DECK = 29                                                              # the floor of the Champion's box and the trophy hall
STALL = 8                                                              # the floor of the stalls below
START = (56, F + 1, 13)
BB = ["polished_blackstone_bricks", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "blackstone", "polished_blackstone_bricks"]
ROCK = ["soul_soil", "netherrack", "basalt", "blackstone", "netherrack", "soul_soil"]
RED = ["red_nether_bricks", "red_nether_bricks", "crimson_planks", "red_concrete"]
WHITE = ["quartz_bricks", "smooth_quartz", "quartz_block", "calcite"]
DARKBAND = ["polished_blackstone", "black_concrete"]
FLOOR = ["polished_blackstone", "polished_blackstone_bricks", "polished_blackstone"]
SOUL = "soul_lantern[hanging=false,waterlogged=false]"
HUNG = "soul_lantern[hanging=true,waterlogged=false]"
# The braziers: the side of the arena they stand on, and their colour. ColosseumVenue in the mod uses the same colours on the carvings.
# x runs to the LEFT of someone who walks in.
BRAZIERS = {"ember": (-1, -1, "orange"), "tide": (1, -1, "light_blue"), "leaf": (-1, 1, "lime"), "spark": (1, 1, "yellow")}
BOWL = 38                                                              # where their flames burn: 21 above the console, 5 behind it (ColosseumVenue.BOWL_*)
at = None


def lamp(v, x, y, z):
    v.one(x, y, z, "polished_blackstone_wall")
    v.one(x, y + 1, z, SOUL)


def tier(x, z):
    """How high the seats are at a place in the unbroken stands."""
    return F + 3 + int(np.clip(np.floor((np.hypot(x - CX, z - CZ) - 25) / 2.0), 0, 8))


def cavern(v):
    """One great cave round the arena, open at the front. Its rock shell keeps the lava sea and the Nether's own caves out."""
    n = v.noise(13, 60, 3)
    ry = np.where(v.Y < 34, 400, 32)
    d = np.sqrt(((v.X - CX) / 51) ** 2 + ((v.Y - 34) / ry) ** 2 + ((v.Z - 66) / 56) ** 2) + (n - 0.5) * 0.12
    air = (d < 1) & v.box(5, F + 1, 5, SX - 6, SY - 5, SZ - 6)
    wob = (n - 0.5) * 6
    slope = 12 + np.floor(np.clip(v.Z / 11, 0, 1) * 4)                 # the front falls to the lava sea like a shore, so it can be climbed from there
    air |= (v.Z <= 24) & (((v.X - CX) / (25 + wob)) ** 2 + ((v.Y - F) / (27 + wob)) ** 2 < 1) & (v.Y > slope)
    side = (np.maximum(abs(v.Z - CZ) - 1, 0) ** 2 + (v.Y - F - 1) ** 2 < (5 + wob / 3) ** 2) & (v.Y > F) & (v.Y < F + 7)                     # the side ways in
    air |= side & (abs(v.X - CX) > 45)
    v.paint(v.grow(air, 3) & ~air, ROCK, 9, 0.35, 61)
    v.paint(v.box(0, 5, 0, SX, F, SZ) & (v.rad(CX, CZ) < 53) & ~air, ROCK, 9, 0.35, 62)
    v.paint(v.box(42, 5, 104, 70, 42, 126) & ~air, ROCK, 9, 0.35, 63)  # the rock behind the trophy hall
    v.put(air, "air")
    r = np.random.default_rng(20)
    for _ in range(40):                                                # stalactites
        x, z = r.integers(7, SX - 7), r.integers(20, SZ - 8)
        col = np.where(air[x, :, z])[0]
        if not len(col) or col[-1] < 50:
            continue
        top, ln, w = col[-1] + 1, r.integers(4, 12), r.uniform(1.4, 3.0)
        v.paint((v.Y <= top) & (v.Y >= top - ln) & (v.rad(x, z) <= w * (1 - (top - v.Y) / (ln + 1))) & air, ROCK, 5, 0.4, 64)
        if r.random() < 0.5:
            v.one(x, top - ln - 1, z, "shroomlight")
    ground = v.top(v.solid() & (v.Y <= F)) & v.sh(air, 0, -1, 0)
    v.paint(ground, ["soul_soil", "soul_sand", "soul_soil", "blackstone"], 7, 0.4, 65)
    return air


def bowl_seats(v):
    """The stands and the outer wall, with the two places where they have come down."""
    R, A = v.rad(CX, CZ), np.degrees(np.arctan2(CZ - v.Z, v.X - CX)) % 360          # A: 0 right, 90 front, 180 left, as seen from above
    N = v.noise(6, 8, 3)
    away = lambda a: (A - a + 180) % 360 - 180
    fall = np.maximum(np.exp(-(away(45) / 26.0) ** 2), np.exp(-(away(200) / 14.0) ** 2) * 0.6)
    seats = np.clip(np.floor((R - 25) / 2.0), 0, 8)
    bank = (R >= 25) & (R <= 41.5) & (v.Y >= F - 1) & (v.Y <= F + 3 + seats)
    bank &= v.Y <= 28 - fall * 10 * (R > 29) + (N - 0.5) * 6 * fall
    v.paint(bank, ["polished_blackstone_bricks", "nether_bricks", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "blackstone"], 6, 0.45, 2)
    v.paint(v.top(bank) & ((R - 25) % 2 < 1), ["polished_blackstone", "nether_bricks", "cracked_nether_bricks", "gilded_blackstone"], 5, 0.5, 3)
    v.paint(v.top(bank) & ((A + 2) % 30 < 4), ["quartz_bricks", "polished_basalt", "smooth_basalt"], 4, 0.6, 4)
    topy = 43 - fall * 24 + (N - 0.5) * 9 * np.clip(fall * 3 + 0.25, 0, 1)
    wall = (R > 41) & (R <= 45.5) & (v.Y >= F - 2) & (v.Y <= topy)
    v.paint(wall, BB, 6, 0.45, 5)
    half = np.pi * 43.5 / 32
    bay = ((A / 360 * 32) % 1 - 0.5) * 2 * half                         # blocks from the middle of the arch
    for y0, y1, w in ((F, 25, 2.6), (30, 38, 2.2)):
        arch = wall & (abs(bay) <= w) & (v.Y >= y0) & (v.Y <= y1 - np.maximum(0, abs(bay) - w + 1.6) * 1.6)
        trim = v.grow(arch) & wall & ~arch & (R > 44.2)
        v.put(arch & ((R > 42.4) if y0 == F else (R > 0)), "air")
        v.paint(trim, ["chiseled_polished_blackstone", "polished_blackstone", "red_nether_bricks"], 4, 0.6, 6)
        if y0 == F:                                                    # the lower ones are niches with a cold flame in them
            v.put(arch & (R > 42.4) & (R < 43.4) & (v.Y == F), "soul_soil")
            v.put(arch & (R > 42.4) & (R < 43.4) & (v.Y == F + 1) & (v.noise(5, 71) > 0.42), "soul_fire")
            v.paint(arch & (R >= 43.4) & (v.Y == F), FLOOR, 3, 0.4, 7)
    v.paint(wall & ((v.Y == 27) | (v.Y == 28) | (v.Y >= 41)) & (R > 44), ["nether_bricks", "red_nether_bricks", "chiseled_nether_bricks"], 5, 0.5, 8)
    pil = (R > 45) & (R <= 46.8) & (abs(abs(bay) - half) < 1.0) & (v.Y >= F - 1) & (v.Y <= topy + 1)
    v.paint(pil, ["polished_basalt", "smooth_basalt", "polished_blackstone"], 5, 0.3, 9)
    for a in range(15, 360, 30):                                       # lamps up every aisle
        for q in (27, 30, 33, 36, 39):
            x, z = (round(c) for c in pol(CX, CZ, q, -a))
            col = np.where(bank[x, :, z])[0]
            if len(col) and fall[x, 0, z] < 0.5:
                v.one(x, col[-1], z, "sea_lantern" if q % 2 else "shroomlight")
                if q % 2:
                    v.one(x, col[-1] + 1, z, SOUL)
    r = np.random.default_rng(4)
    for _ in range(46):                                                # rubble of the fallen quarter
        x, z = pol(CX, CZ, r.uniform(28, 47), -r.normal(45, 22))
        q = r.uniform(0.8, 2.6)
        v.paint(v.ell((x, F + r.uniform(0, 2), z), (q * 1.3, q, q)) & ~v.solid(), BB, 3, 0.6, 20)


def arena(v):
    R, A = v.rad(CX, CZ), np.degrees(np.arctan2(CZ - v.Z, v.X - CX)) % 360
    v.paint((R <= 24.9) & (v.Y >= F - 3) & (v.Y <= F), ["blackstone", "polished_blackstone"], 5, 0.5, 10)
    v.put((R <= 24.9) & (v.Y > F) & (v.Y < 46), "air")
    v.paint(v.ring(CX, CZ, 24, 26, F, F + 4) & ((A + 4) % 45 > 3), ["polished_blackstone_bricks", "chiseled_polished_blackstone", "polished_blackstone_bricks"], 4, 0.4, 11)
    v.put(v.ring(CX, CZ, 25, 25.8, F + 5, F + 5) & ((A * 2) % 15 < 11) & v.sh(v.solid(), 0, 1, 0), "polished_blackstone_brick_wall")
    v.pokeball_disc(CX, CZ, 21, F, RED, WHITE, DARKBAND, ["shroomlight"], ["gilded_blackstone", "gold_block", "gilded_blackstone"])
    v.put(v.ring(CX, CZ, 24, 25, F + 2, F + 2) & ((A + 1.5) % 15 < 3) & v.solid(), "shroomlight")
    v.put((R > 19.4) & (R <= 21) & (v.Y == F) & ((A + 3) % 22.5 < 6), "shroomlight")                    # footlights in the rim
    for s in (-1, 1):                                                  # the trainers' boxes, painted on the floor
        b = v.box(CX + s * 17 - 3, F, CZ - 4, CX + s * 17 + 3, F, CZ + 4)
        v.paint(b, WHITE if s > 0 else DARKBAND, 3, 0.4, 12)
        v.paint(b & (abs(v.X - CX - s * 17) < 2.5) & (abs(v.Z - CZ) < 3.5), ["polished_blackstone_bricks", "gilded_blackstone"], 3, 0.6, 13)
    # ---- the rift: from under the seats at the front to a cave under those at Kell's side
    pts = [(38, F, 28), (42, F, 38), (47, F, 47), (58, F, 56), (64, F, 67), (67, F, 74), (75, F, 75), (94, F, 76)]
    rift = v.tube(pts, [2.0, 3.0, 3.0, 2.4, 2.6, 2.4, 2.0, 4.2]) & (R <= 34)
    edge = v.grow(rift, 1) & (v.Y <= F) & v.solid() & ~rift
    v.paint(edge, ["blackstone", "magma_block", "basalt"], 3, 0.6, 44)
    v.paint(edge & (v.Y == F), ["blackstone", "basalt", "cracked_polished_blackstone_bricks"], 3, 0.6, 45)          # nobody burns their feet beside it
    v.put(rift & (v.Y > 15), "air")
    v.put(rift & (v.Y <= 15), "lava")                                # one block below the floor, so it lights the arena and is seen from it
    v.put(v.grow(rift & (v.Y <= 15), 1) & (v.Y <= 15) & ~v.solid() & ~rift, "blackstone")
    v.paint(v.box(CX - 3, F - 1, 50, CX + 3, F, 62), ["polished_blackstone_bricks", "polished_blackstone", "gilded_blackstone"], 3, 0.4, 46)          # the bridge
    v.put(v.box(CX - 2, F, 50, CX + 2, F, 62), "crimson_planks")
    for x in (CX - 3, CX + 3):
        for z in (51, 61):
            lamp(v, x, F + 1, z)
    # ---- the four braziers
    for name, (sx, sz, colour) in BRAZIERS.items():
        x, z = CX + sx * 19, CZ + sz * 19
        for y in range(F, 37):
            w = 2.6 - (y - F) * 0.055
            v.paint((abs(v.X - x) <= w) & (abs(v.Z - z) <= w) & (v.Y == y), ["polished_blackstone_bricks", "polished_blackstone", "gilded_blackstone"], 4, 0.4, 14)
        for y in (22, 23, 31, 32):                                     # its colour, all round
            m = (abs(v.X - x) <= 2.6) & (abs(v.Z - z) <= 2.6) & (v.Y == y) & v.solid() & ((abs(v.X - x) <= 1) | (abs(v.Z - z) <= 1))
            v.put(m & (v.rad(x, z) < 3.2), colour + "_concrete")
            v.put(m & ((v.X == x) | (v.Z == z)), "sea_lantern")        # lit, so the colour reads through the valley's fog
        v.paint(v.box(x - 3, 36, z - 3, x + 3, 37, z + 3), ["chiseled_polished_blackstone", "polished_blackstone"], 3, 0.5, 15)
        v.put(v.box(x - 3, 36, z - 3, x + 3, 36, z + 3) & ((abs(v.X - x) == 3) & (v.Z == z) | (abs(v.Z - z) == 3) & (v.X == x)), colour + "_concrete")
        v.put(v.box(x - 2, 37, z - 2, x + 2, 37, z + 2), "soul_soil")
        v.put(v.box(x - 2, BOWL, z - 2, x + 2, BOWL, z + 2), "soul_fire")


def gates(v):
    """The two passages under the stands, and the Champion's box over the far one."""
    for z0, z1 in ((21, 45), (91, 114)):
        for w, h, block in ((5, 27, None), (3, 25, "air")):
            m = v.box(CX - w, F, z0, CX + w, h, z1) & (v.Y <= h - np.maximum(0, abs(v.X - CX) - w + 2) * 1.5)
            if block:
                v.put(m & (v.Y > F), block)
                v.paint(m & (v.Y == F), FLOOR, 3, 0.5, 16)
            else:
                v.paint(m & (v.rad(CX, CZ) > 24), BB, 4, 0.5, 17)
        for z in range(z0 + 3, z1 - 2, 6):
            v.one(CX, 24, z, HUNG)
            v.one(CX, 25, z, "chain[axis=y,waterlogged=false]")
            for x in (CX - 4, CX + 4):
                v.one(x, 19, z, "sea_lantern")
    # the front of the gate: a Poke Ball over it, and red and white cloth down both sides
    ball = v.pokeball((CX, 35, 22), 6.3, ["red_concrete", "red_concrete", "red_nether_bricks"], WHITE, ["black_concrete"], ["black_concrete"], axis=(0, 0, -1))
    dx, dy = abs(v.X - CX), abs(v.Y - 35)
    face = ball & (v.Z < 20)
    v.put(face & (dx <= 2) & (dy <= 2) & (dx + dy < 4), "black_concrete")
    v.put(face & (dx <= 1) & (dy <= 1), "shroomlight")                 # a square button: a round one this small is a cross
    for s in (-1, 1):
        for i, dx in enumerate((9, 10, 11)):
            v.put(v.box(CX + s * dx, 20 + (i == 1) * -1, 21, CX + s * dx, 37, 24) & v.sh(v.solid(), 0, 0, -1) & ~v.solid(), "white_wool" if i == 1 else "red_wool")
    # ---- the box
    v.paint(v.box(CX - 9, 27, CZ + 32, CX + 9, DECK, CZ + 45), ["polished_blackstone_bricks", "red_nether_bricks"], 4, 0.4, 18)
    v.put(v.box(CX - 8, DECK + 1, CZ + 32, CX + 8, 40, CZ + 42), "air")
    for x in (-8, -4, 4, 8):
        v.put(v.box(CX + x, DECK + 1, CZ + 34, CX + x, 40, CZ + 34), "quartz_pillar[axis=y]")
    for i in range(5):
        v.paint(v.box(CX - 10 + i * 2, 41 + i, CZ + 32, CX + 10 - i * 2, 41 + i, CZ + 44), ["red_nether_bricks", "nether_bricks", "crimson_planks"], 4, 0.5, 19)
    v.paint(v.box(CX - 9, DECK + 1, CZ + 43, CX + 9, 40, CZ + 45), BB, 4, 0.5, 20)
    v.put(v.box(CX - 8, DECK + 1, CZ + 32, CX + 8, DECK + 1, CZ + 32), "polished_blackstone_brick_wall")
    v.put(v.box(CX - 2, DECK, CZ + 33, CX + 2, DECK, CZ + 45), "red_wool")
    v.pokeball((CX, 38, CZ + 42), 3.6, ["red_concrete", "red_nether_bricks"], WHITE, ["black_concrete"], ["shroomlight"], axis=(0, 0, -1))
    for x in (CX - 6, CX + 6):
        v.one(x, 40, CZ + 38, "chain[axis=y,waterlogged=false]")
        v.one(x, 39, CZ + 38, HUNG)
    # ---- the trophy hall in the rock behind it
    v.paint(v.box(CX - 8, DECK - 1, CZ + 45, CX + 8, 37, CZ + 55), BB, 4, 0.5, 21)
    v.put(v.box(CX - 6, DECK + 1, CZ + 46, CX + 6, 35, CZ + 53), "air")
    v.paint(v.box(CX - 6, DECK, CZ + 46, CX + 6, DECK, CZ + 53), ["polished_blackstone", "polished_blackstone_bricks"], 3, 0.4, 22)
    v.put(v.box(CX - 1, DECK, CZ + 43, CX + 1, DECK, CZ + 52), "red_wool")
    v.put(v.box(CX - 1, DECK + 1, CZ + 42, CX + 1, DECK + 3, CZ + 46), "air")
    for s in (-1, 1):
        v.put(v.box(CX + s * 2, DECK + 1, CZ + 42, CX + s * 2, DECK + 4, CZ + 42), "quartz_pillar[axis=y]")
        for z in (CZ + 47, CZ + 50):                                   # trophies on plinths
            v.one(CX + s * 5, DECK + 1, z, "chiseled_quartz_block")
            v.one(CX + s * 5, DECK + 2, z, "gold_block" if z == CZ + 47 else "raw_gold_block")
            v.one(CX + s * 5, DECK + 3, z, "lightning_rod[facing=up,powered=false,waterlogged=false]")
            v.put(v.box(CX + s * 7, DECK + 2, z, CX + s * 7, DECK + 4, z), "red_wool")
        v.one(CX + s * 3, 35, CZ + 49, HUNG)
        v.one(CX + s * 7, DECK + 5, CZ + 52, "sea_lantern")
    q, up = np.hypot(v.X - CX, v.Y - 33), v.Y - 33                     # and a Poke Ball on its back wall, lit from its button
    wall = (v.Z == CZ + 54) & (q <= 3.3)
    v.put(wall & (up > 0), "red_concrete")
    v.put(wall & (up < 0), "smooth_quartz")
    v.put(wall & ((up == 0) | (q < 1.5)), "black_concrete")
    v.put(wall & (q < 0.5), "shroomlight")


def stalls(v):
    """Where the arena's Pokemon used to rest, down a stair from the front gate."""
    v.paint(v.box(32, STALL - 2, 28, 52, 13, 62), ["blackstone", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "blackstone"], 5, 0.5, 30)
    v.put(v.box(40, STALL + 1, 30, 43, 12, 60), "air")
    v.paint(v.box(40, STALL, 30, 43, STALL, 60), ["polished_blackstone", "soul_soil", "polished_blackstone_bricks"], 3, 0.6, 31)
    for i, (z0, west, east) in enumerate(((36, "RHYHORN", "PONYTA"), (42, "MACHAMP", "TAUROS"), (48, "HOUNDOOM", "ONIX"), (54, "GOLEM", "ARCANINE"))):
        for s, who in ((-1, west), (1, east)):
            x0, x1 = (34, 38) if s < 0 else (45, 49)
            v.put(v.box(x0, STALL + 1, z0, x1, 12, z0 + 4), "air")
            v.paint(v.box(x0, STALL, z0, x1, STALL, z0 + 4), ["soul_soil", "packed_mud", "soul_soil"], 3, 0.5, 32 + i)
            front = 39 if s < 0 else 44
            v.put(v.box(front, STALL + 1, z0, front, 12, z0 + 4), "iron_bars[east=false,north=true,south=true,waterlogged=false,west=false]")
            v.put(v.box(front, STALL + 1, z0 + 2, front, STALL + 3, z0 + 2), "air")
            at.sign(43 if s > 0 else 40, STALL + 1, z0 + 4, ["STALL " + str(i * 2 + (s > 0) + 1), who], 4 if s > 0 else 12)
            back = x0 if s < 0 else x1
            v.one(back, STALL + 1, z0, "hay_block[axis=y]")
            v.one(back, STALL + 1, z0 + 1, "hay_block[axis=x]")
            v.one(back, STALL + 1, z0 + 4, "water_cauldron[level=3]")
            v.one(x0 + 2, 12, z0 + 2, HUNG)
    for z in range(32, 60, 4):
        v.one(41 + z // 4 % 2, 12, z, HUNG)


def carving(v, number, x, z, facing):
    """A stone tablet in the seats: two torches and an arrow between them. The panes get their colours from ColosseumVenue, for whoever has read it."""
    dx, dz = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}[facing]
    rx, rz = (dz, -dx)                                                 # to the right hand of whoever reads it
    y = tier(x, z)
    for u in range(-6, 7):                                             # level ground to read it from
        for k in range(-2, 4):
            px, pz = x + rx * u + dx * k, z + rz * u + dz * k
            v.put(v.box(px, y + 1, pz, px, y + 7, pz), "air")
            v.paint(v.box(px, F, pz, px, y, pz), FLOOR, 3, 0.5, 70)
    for u in range(-5, 6):
        px, pz = x - dx + rx * u, z - dz + rz * u
        v.paint(v.box(px, y + 1, pz, px, y + 6, pz), ["chiseled_polished_blackstone"] if abs(u) == 5 else ["polished_blackstone"], 3, 0.3, 71)
        if abs(u) == 5:
            v.one(px, y + 7, pz, SOUL)
        elif abs(u) in (3, 4):
            v.put(v.box(px, y + 3, pz, px, y + 5, pz), "gray_concrete")
            v.one(px, y + 2, pz, "smooth_quartz")
    for u, h in ((-2, 4), (-1, 4), (0, 4), (1, 4), (2, 4), (1, 5), (1, 3), (0, 6), (0, 2)):             # the arrow points to the reader's right
        v.one(x - dx + rx * u, y + h, z - dz + rz * u, "smooth_quartz")
    at.console(x, y + 1, z, f"carving_{number}", facing, ["OLD CARVING", "", "", "Right-click"])
    return y


def build():
    global at
    v = Vox(SX, SY, SZ, 21)
    at = Place(NAME, v, sign_wood="crimson", sign_color="white", lamp="sea_lantern")
    cavern(v)
    bowl_seats(v)
    arena(v)
    gates(v)
    # ---- the forecourt: a paved way, two great Poke Balls, and Pip's desk
    v.put(v.box(CX - 13, F + 1, 8, CX + 13, F + 9, 20), "air")
    court = v.box(CX - 13, F, 9, CX + 13, F, 20)
    v.paint(court & (v.noise(5, 81)[:, 0:1, :] > 0.3), ["polished_blackstone_bricks", "polished_blackstone", "cracked_polished_blackstone_bricks"], 4, 0.5, 80)
    for s in (-1, 1):
        x = CX + s * 14
        v.paint(v.box(x - 2, F, 12, x + 2, F + 2, 16), ["polished_blackstone", "chiseled_polished_blackstone"], 3, 0.4, 82)
        v.pokeball((x, F + 6, 14), 3.4, ["red_concrete", "red_nether_bricks"], WHITE, ["black_concrete"], ["shroomlight"], axis=(-s * 0.5, 0, -1))
    stalls(v)
    ways(v)
    things(v)
    return v


def ways(v):
    """Every road of the place. They come last, so nothing stands in them."""
    road(v, CX - 3, CX + 3, 0, 0, ramp([(0, 12), (4, 12), (12, F), (22, F)]), "z", 90, 7, FLOOR, "polished_blackstone")
    for z in (3, 9):
        for x in (CX - 4, CX + 4):
            h = 12 if z == 3 else 15
            v.paint(v.box(x, h - 4, z, x, h, z), ["polished_blackstone"], 3, 0, 91)
            lamp(v, x, h + 1, z)
    ring = v.ring(CX, CZ, 46.9, 50.4, F + 1, F + 6) & (v.Z <= CZ + 4)     # round the outside, from the side ways to the front
    v.put(ring, "air")
    v.paint(v.ring(CX, CZ, 46.9, 50.4, F, F) & (v.Z <= CZ + 4), ["blackstone", "polished_blackstone_bricks", "soul_soil"], 4, 0.6, 92)
    for m in (False, True):
        fx = (lambda c: SX - c) if m else (lambda c: c)
        flip = lambda d: {fx(c): h for c, h in d.items() if 0 <= fx(c) < SX}
        road(v, 0, 0, CZ - 2, CZ + 2, flip({x: F for x in range(0, 9)}), "x", 93, 5, FLOOR, "polished_blackstone")
        road(v, 0, 0, CZ - 2, CZ + 2, flip(ramp([(33, F), (32, F), (14, 27)])), "x", 94, 6, ["polished_blackstone_bricks", "quartz_bricks", "polished_blackstone_bricks"], "polished_blackstone_brick")
        for x, h in ((31, 17), (25, 20), (19, 24)):                    # lamps up both stairs
            for z in (CZ - 3, CZ + 3):
                v.paint(v.box(fx(x), F, z, fx(x), h + 2, z), ["polished_blackstone"], 3, 0, 95)
                v.one(fx(x), h + 3, z, SOUL)
        road(v, 0, 0, CZ + 33, CZ + 35, flip(ramp([(39, 25), (44, DECK), (47, DECK)])), "x", 96, 6, ["polished_blackstone_bricks", "red_nether_bricks"], "polished_blackstone_brick")
        z = CZ + 32
        for x in (43, 47):
            v.paint(v.box(fx(x), F, z, fx(x), DECK + (x == 47), z), ["polished_blackstone_bricks"], 3, 0, 97)
            v.one(fx(x), DECK + 1 + (x == 47), z, SOUL)
    road(v, 0, 0, 30, 32, ramp([(52, F), (51, F), (43, STALL)]), "x", 98, 4, FLOOR, "polished_blackstone")


def things(v):
    G = F + 1
    # ---- guidance, and the herald at the sign-up desk
    for x in (CX - 5, CX + 5):
        at.console(x, G, 18, "briefing", "north", ["THE EMBER CUP", "Rules", "", "Right-click"])
    v.paint(v.box(CX - 11, G, 16, CX - 7, G, 16), ["crimson_planks"], 3, 0, 100)
    at.console(CX - 9, G, 16, "folk_herald", "north", ["SIGN UP HERE", "Pip, herald", "", "Right-click"])
    for i, x in enumerate(range(CX - 12, CX - 5)):
        v.put(v.box(x, G + 4, 15, x, G + 4, 19), "red_wool" if i % 2 else "white_wool")
    for x in (CX - 12, CX - 6):
        v.put(v.box(x, G, 19, x, G + 3, 19), "crimson_fence[east=false,north=false,south=false,waterlogged=false,west=false]")
        v.put(v.box(x, G, 15, x, G + 3, 15), "crimson_fence[east=false,north=false,south=false,waterlogged=false,west=false]")
    # ---- the duelists' corners: posts beside and behind them, so each looks across the arena
    kell, amara, rusk = (CX + 17, G, CZ), (CX - 17, G, CZ), (CX, G, CZ + 20)
    for x, z in ((CX + 17, CZ - 3), (CX + 17, CZ + 3), (CX + 21, CZ), (CX - 17, CZ - 3), (CX - 17, CZ + 3), (CX - 21, CZ), (CX, CZ + 23), (CX - 5, CZ + 20), (CX + 5, CZ + 20)):
        lamp(v, x, G, z)
    for n, (x, z), rot in ((1, (CX + 17, CZ - 5), 8), (2, (CX - 14, CZ - 5), 8), (3, (CX - 4, CZ + 19), 8)):
        at.sign(x + (n == 1) * -3, G, z, [f"ROUND {n}", ("KELL", "AMARA", "RUSK")[n - 1]], rot)
    # ---- the braziers' consoles
    for name, (sx, sz, colour) in BRAZIERS.items():
        at.console(CX + sx * 19, G, CZ + sz * 14, "brazier_" + name, "south" if sz < 0 else "north", [name.upper() + " FLAME", "", "", "Right-click"])
    # ---- the carvings in the stands
    carving(v, 1, 22, 82, "east")
    carving(v, 2, 90, 82, "west")
    carving(v, 3, 42, 37, "south")
    # ---- the vault in the trophy hall
    at.thing(CX, DECK + 1, CZ + 53, "vault", "chest[facing=north,type=single,waterlogged=false]")
    at.sign(CX + 3, DECK + 1, CZ + 52, ["VAULT", "For the winner", "of the cup"], 8)
    v.put(v.box(CX - 2, DECK + 1, CZ + 53, CX - 2, DECK + 2, CZ + 53) | v.box(CX + 2, DECK + 1, CZ + 53, CX + 2, DECK + 2, CZ + 53), "quartz_pillar[axis=y]")
    for x in (CX - 2, CX + 2):
        v.one(x, DECK + 3, CZ + 53, SOUL)
    # ---- the changing room under the box
    v.paint(v.box(CX - 8, F - 1, 100, CX + 8, 24, 112), BB, 4, 0.5, 101)
    v.put(v.box(CX - 7, G, 101, CX + 7, 22, 111), "air")
    v.paint(v.box(CX - 7, F, 101, CX + 7, F, 111), FLOOR, 3, 0.5, 102)
    v.put(v.box(CX - 3, G, 99, CX + 3, 22, 101), "air")
    v.pokeball_disc(CX, 106, 3, F, ["red_concrete"], ["smooth_quartz"], ["black_concrete"], ["shroomlight"])
    for s in (-1, 1):
        for z in range(102, 111, 2):
            v.put(v.box(CX + s * 7, G, z, CX + s * 7, G + 1, z), "chiseled_bookshelf[facing=" + ("east" if s < 0 else "west") + ",slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=true,slot_4_occupied=false,slot_5_occupied=true]")
        v.put(v.box(CX + s * 4, G, 103, CX + s * 4, G, 109), "crimson_slab[type=bottom,waterlogged=false]")
        v.one(CX + s * 5, 22, 106, HUNG)
        v.one(CX + s * 8, 20, 106, "sea_lantern")
    # ---- the chests on the way
    for x, y, z in ((CX + 9, G, 17), (36, STALL + 1, 51), (CX + 6, G, 110)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    for x, z in ((25, 82), (87, 82)):
        at.thing(x - 3 * (x < 56) + 3 * (x > 56), tier(22, 82) + 1, z + 4, "supply", "barrel[facing=up,open=false]")
    at.thing(CX - 7, DECK + 1, CZ + 41, "supply", "barrel[facing=up,open=false]")
    # ---- the hidden ones: behind a stall, in an upper arch, on the Champion's roof
    v.put(v.box(27, STALL + 1, 55, 32, STALL + 3, 57), "air")
    v.paint(v.box(26, STALL, 54, 32, STALL, 58) | v.box(26, STALL + 4, 54, 32, STALL + 4, 58), ROCK[:4], 3, 0.5, 103)
    v.put(v.box(33, STALL + 1, 56, 33, STALL + 2, 56), "air")
    v.put(v.box(33, STALL + 3, 56, 33, STALL + 3, 56), "cracked_polished_blackstone_bricks")
    v.one(34, STALL + 1, 57, "hay_block[axis=z]")
    v.one(34, STALL + 2, 57, "hay_block[axis=y]")
    v.one(31, STALL + 1, 57, "shroomlight")
    at.thing(27, STALL + 1, 56, "secret_stall", "chest[facing=east,type=single,waterlogged=false]")
    x, z = (int(round(c)) for c in pol(CX, CZ, 43.6, -174.4))
    v.put(v.box(x - 3, 30, z - 1, x + 3, 32, z + 1), "air")
    v.paint(v.box(x - 2, 27, z - 1, x + 2, 29, z + 1), BB, 3, 0.5, 104)
    v.put(v.box(x + 3, 28, z, x + 3, 28, z), "cracked_polished_blackstone_bricks")
    v.put(v.box(x + 3, 29, z, x + 5, 32, z), "air")
    v.put(v.box(x - 2, 30, z - 1, x - 2, 31, z + 1), "polished_blackstone_brick_wall")
    at.thing(x, 30, z + 1, "secret_arcade", "chest[facing=north,type=single,waterlogged=false]")
    at.thing(CX, 46, CZ + 38, "secret_roof", "chest[facing=north,type=single,waterlogged=false]")
    # ---- the people: light blocks (ColosseumVenue)
    for (x, y, z), level in ((kell, 2), (amara, 4), (rusk, 6), ((CX, DECK + 1, CZ + 38), 3), ((CX - 11, G, 14), 7),
                             ((42, STALL + 1, 47), 1), ((CX, G, 103), 1), ((24, tier(22, 82) + 1, 79), 1), ((CX + 9, G, 12), 5)):
        at.trainer(x, y, z, level)


OPEN = ("air", "light", "crimson_sign")
FLIGHT = ("secret_roof",)                                              # meant for whoever builds or flies


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:soul_sand_valley", "minecraft:basalt_deltas"], 32 - LAVA)
    path = RES / "worldgen/structure_set/nether_expeditions.json"      # the set every Nether expedition shares (meridian_gate.py writes it)
    import json
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/cup_grunt.json", npc(["Fighter Dax", "Fighter Odette", "Fighter Moss", "Fighter Renn", "Fighter Juno"], 3, pool(2, 3, [
        ("machoke", 10), ("primeape", 8), ("hitmonlee", 8), ("hitmonchan", 8), ("hariyama", 8), ("breloom", 6), ("medicham", 5)])))
    for who, name, team in (("kell", "Duelist Kell", (("machamp", 8), ("hawlucha", 8), ("infernape", 8), ("mienshao", 6), ("hitmontop", 5))),
                            ("amara", "Duelist Amara", (("aegislash", 8), ("gallade", 8), ("bisharp", 8), ("falinks", 6), ("sirfetchd", 5))),
                            ("rusk", "Duelist Rusk", (("conkeldurr", 8), ("toxicroak", 8), ("crabominable", 6), ("pangoro", 8), ("heracross", 8), ("poliwrath", 5)))):
        write_json(RES / f"npcs/cup_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/cup_head.json", npc(["Champion Vesna"], 5, {"type": "simple", "pokemon": [
        "lucario level=60", "ceruledge level=60", "annihilape level=60", "kommoo level=58", "blaziken level=58", "kingambit level=62"]}))
    folk = npc(["Herald"], 1, {"type": "simple", "pokemon": ["tyrogue level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/cup_folk.json", folk)


if __name__ == "__main__":
    v = build()
    lava = np.argwhere(v.a == v.b("lava"))
    for kind, cells in at.used.items():                                # nobody stands at the lava's edge to use something
        for c in cells:
            near = np.abs(lava - np.array(c[:3]))
            near = lava[(near.max(axis=1) <= 4) & (near[:, 1] <= 3)]
            if len(near):
                sys.exit(f"{kind} at {tuple(c[:3])} has lava beside it, at {tuple(near[0])}")
    seen, lost = walk(v, START, at.used, OPEN, ("ladder",))
    lost = [x for x in lost if x[0] not in FLIGHT] + [("way in", p) for p in ((0, F + 1, CZ), (SX - 1, F + 1, CZ), (CX, 13, 0)) if p not in seen]
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "crimson_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
