"""The Emberwing Roost (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/emberwing_roost.py
The way in is z = 0; a stair winds twice round a spire of basalt, past the Hatchery inside it, up to the nest and the bird. Local y 11 is the Nether's lava sea.
[--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, hidden, lights_over, npc, pol, pool, rails, settle_nylium, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "emberwing_roost"
SX, SY, SZ = 112, 98, 112
C = 56                                                                 # the spire stands in the middle
LAVA = 11
BASE, LOW, UP, HALL, CROWN = 12, 18, 27, 32, 50                        # floors: the camp, the two terraces, the Hatchery, the nest
VAULT = 44
BIRD = 60                                                              # the bird's own middle along z: it stands behind the middle of the nest and faces the way in
START = (C, BASE + 1, 1)
OPEN = ("air", "light", "crimson_sign", "red_carpet")
ROCK = ["netherrack", "basalt", "blackstone", "netherrack", "crimson_nylium", "netherrack"]
STONE = ["polished_blackstone_bricks", "polished_blackstone_bricks", "red_nether_bricks", "cracked_polished_blackstone_bricks"]
BASALT = ["basalt[axis=y]", "basalt[axis=y]", "smooth_basalt", "blackstone"]
FLAME = ["red_nether_bricks", "red_concrete", "orange_concrete", "orange_concrete"]
EMBER, SPARK = "dead_fire_coral_block", "dead_horn_coral_block"        # the bird's cold feathertips: RoostVenue sets them alight
SHELL = "dead_tube_coral_block"                                        # the cold eggs, flecked with their own colour
GRATE = "waxed_copper_grate[waterlogged=false]"
STREAMS = ["deepslate", "cobbled_deepslate", "polished_deepslate", "chiseled_deepslate"]      # under the grates, a kind for each stream (RoostVenue)
EGGS = {"red": (-1, 0, "red_concrete", "east"), "gold": (0, 1, "yellow_concrete", "north"), "pale": (1, 0, "white_concrete", "west")}
FENCE = "nether_brick_fence[east=false,north=false,south=false,waterlogged=false,west=false]"
HUNG = "lantern[hanging=true,waterlogged=false]"
LAMP = "lantern[hanging=false,waterlogged=false]"
CHAIN = "chain[axis=y,waterlogged=false]"
CHEST = "chest[facing={},type=single,waterlogged=false]"
# the stair: how far along it (0 to 1, two turns from the north, first towards x+) and how high; flat where people stand
RISE = [(0, BASE), (0.03, BASE), (0.105, LOW), (0.145, LOW), (0.35, UP), (0.40, UP), (0.48, HALL), (0.52, HALL), (0.985, CROWN), (1, CROWN)]
at = None


def away(t):
    """How far the stair is from the middle, t of the way along."""
    return 36 - 19 * t


def rise(t):
    """The stair's height, in half blocks."""
    return np.round(np.interp(t, *zip(*RISE)) * 2) / 2


def step(t, off=0.0):
    """The cell somebody stands in, t of the way up the stair; off: blocks to the outside."""
    x, z = pol(C, C, away(t) + off, -90 + 720 * t)
    return int(round(x)), int(np.ceil(rise(t))) + 1, int(round(z))


def turns(v):
    """For both turns of the stair: how far along it each column is, how far from its middle line, and its height there."""
    r, a = v.rad(C, C), v.ang(C, C)
    for k in (0, 1):
        t = ((a + 90) % 360) / 720 + k / 2
        yield t, r - away(t), rise(t)


def cavern(v):
    n = v.noise(13, 60, 3)
    wob = (n - 0.5) * 6
    ry = np.where(v.Y < 46, 92, 47)
    d = np.sqrt(((v.X - C) / 51) ** 2 + ((v.Y - 46) / ry) ** 2 + ((v.Z - C) / 51) ** 2) + (n - 0.5) * 0.09
    air = (d < 1) & v.box(5, 9, 5, SX - 6, SY - 5, SZ - 6)
    camp = (v.Y <= BASE) & (v.Z < 19 + wob / 2) & (abs(v.X - C) < 17 + wob / 2)
    air &= ~camp
    air |= (v.Z <= 22) & (((v.X - C) / (13 + wob)) ** 2 + ((v.Y - BASE) / (14 + wob)) ** 2 < 1) & (v.Y > BASE)
    for x, floor in ((v.X > 88, LOW), (v.X < 24, UP)):                 # where the side ways come in
        air |= (np.maximum(abs(v.Z - C) - 1, 0) ** 2 + (v.Y - floor - 1) ** 2 < (5 + wob / 3) ** 2) & (v.Y > floor) & x
    v.paint(v.grow(air, 3) & ~air, ROCK, 9, 0.35, 61)
    v.paint(camp & (v.Y > 4) & (d < 1.1) & ~air, ROCK, 9, 0.35, 62)
    v.put(air, "air")
    v.put(air & (v.Y <= LAVA) & (v.Z > 14), "lava")
    r = np.random.default_rng(20)
    for _ in range(90):                                                # stalactites, a light at the end of some
        x, z = r.integers(8, SX - 8), r.integers(24, SZ - 8)
        col = np.where(air[x, :, z])[0]
        if not len(col) or col[-1] < 45 or np.hypot(x - C, z - C) < 20:
            continue
        top, ln, w = col[-1] + 1, r.integers(4, 10), r.uniform(1.4, 2.8)
        v.paint((v.Y <= top) & (v.Y >= top - ln) & (v.rad(x, z) <= w * (1 - (top - v.Y) / (ln + 1))) & air, ROCK, 5, 0.4, 64)
        if r.random() < 0.6:
            v.one(x, top - ln - 1, z, "shroomlight")
    for a in (40, 140, 215, 325):                                      # lavafalls down the cavern's walls
        x, z = (int(round(q)) for q in pol(C, C, 46, a))
        for dx in (0, 1):
            col = np.where(air[x + dx, :, z])[0]
            if not len(col):
                continue
            top = min(int(col[-1]), 66)
            v.paint((v.rad(x + dx, z) <= 2.2) & (v.Y >= top - 1) & (v.Y <= top + 3), BASALT, 3, 0.4, 65)
            v.put(v.box(x + dx, LAVA + 1, z, x + dx, top + 1, z), "lava[level=8]")
            v.one(x + dx, top + 2, z, "lava")


def spire(v):
    """Columns, as basalt cools: each as high as its place on the spire, a bit more or less."""
    r = np.random.default_rng(8)
    pts, sp = [], 4.3
    for i in range(-11, 12):
        for j in range(-13, 14):
            x = C + i * sp + (j % 2) * sp / 2 + r.uniform(-0.8, 0.8)
            z = C + j * sp * 0.87 + r.uniform(-0.8, 0.8)
            d = np.hypot(x - C, z - C)
            if d < 44:
                pts.append((x, z, CROWN if d < 15 else max(2, CROWN - (d - 15) * 1.75 + r.uniform(-3.5, 3.5)), r.integers(0, 100)))
    P = np.array(pts)
    gx, gz = np.meshgrid(np.arange(SX), np.arange(SZ), indexing="ij")
    D = np.stack([np.hypot(gx - p[0], gz - p[1]) for p in P])
    near = np.argsort(D, axis=0)[:2]
    two = np.take_along_axis(D, near, 0)
    top = np.where(np.hypot(gx - C, gz - C) > 42, 0, P[near[0], 2])[:, None, :]
    kind = np.broadcast_to(P[near[0], 3][:, None, :], v.s)
    seam = np.broadcast_to((two[1] - two[0])[:, None, :], v.s)
    col = (v.Y <= np.minimum(top, CROWN)) & (v.Y > 3) & (v.a >= 0)
    v.put(col, "basalt[axis=y]")
    v.put(col & (kind > 72), "smooth_basalt")
    v.put(col & (kind > 88), "blackstone")
    v.put(col & (seam < 0.55) & (v.Y < top - 2), "blackstone")
    v.paint(v.top(col), ["polished_basalt[axis=y]", "polished_basalt[axis=y]", "smooth_basalt", "polished_blackstone"], 4, 0.5, 1)
    v.put(col & (seam < 0.5) & (v.noise(7, 3) > 0.72) & (v.Y < top - 3), "magma_block")


def stair(v):
    ways = list(turns(v))
    ends = ((C + away(0.125), LOW), (C - away(0.375), UP))
    for t, off, h in ways:                                             # room to walk, then what holds it up, then the way itself
        v.put((abs(off) <= 3.1) & (v.Y > h) & (v.Y <= h + 6) & (v.a >= 0), "air")
    for x, floor in ends:
        v.put((v.rad(x, C) <= 7) & (v.Y > floor) & (v.Y <= floor + 8), "air")
    for t, off, h in ways:
        way = abs(off) <= 2.6
        full = np.floor(h)
        v.paint(way & (v.Y <= full) & (v.Y > 4) & ~v.solid(), BASALT, 4, 0.4, 5)
        v.paint(way & (v.Y <= full) & (v.Y > full - 2), STONE, 4, 0.5, 3)
        v.put(way & (h > full) & (v.Y == full + 1), "polished_blackstone_brick_slab[type=bottom,waterlogged=false]")
    for i, (x, floor) in enumerate(ends):                              # the two terraces, and the bridges from the sides
        disc = v.rad(x, C) <= 6.6
        v.paint(disc & (v.Y <= floor) & (v.Y > 4) & (v.Y > floor - 3 - 3 * (6.6 - v.rad(x, C))) & ~v.solid(), BASALT, 4, 0.4, 6)
        v.paint(disc & (v.Y <= floor) & (v.Y > floor - 2), STONE, 4, 0.5, 7)
        v.pokeball_disc(int(round(x)), C, 3.6, floor, ["red_nether_bricks"], ["polished_diorite"], ["polished_blackstone"], ["shroomlight"], turn=90 if i else -90)
        far = SX - 1 if i == 0 else 0
        x0, x1 = min(far, x + (6 if i == 0 else -6)), max(far, x + (6 if i == 0 else -6))
        v.put(v.box(x0, floor + 1, C - 3, x1, floor + 5, C + 3), "air")
        v.paint(v.box(x0, floor - 1, C - 3, x1, floor, C + 3), STONE, 4, 0.5, 8)
        arch = v.box(x0, floor - 7, C - 1, x1, floor - 2, C + 1) & (v.a == v.b("air"))
        mid, half = (x0 + x1) / 2, (x1 - x0) / 2
        v.paint(arch & (v.Y > floor - 2 - 5 * (abs(v.X - mid) / half) ** 2), ["blackstone", "polished_blackstone", "basalt"], 3, 0.5, 9)
    # the landing before the nest
    v.put(v.box(C - 5, CROWN + 1, 36, C + 5, CROWN + 6, 45), "air")
    v.paint(v.box(C - 5, CROWN - 2, 36, C + 5, CROWN, 45), STONE, 4, 0.5, 10)
    for i in range(34):                                                # lamps along the outer edge
        t = 0.035 + i * 0.0285
        if min(abs(t - 0.125), abs(t - 0.375)) < 0.032:
            continue
        x, z = (int(round(q)) for q in pol(C, C, away(t) + 2.3, -90 + 720 * t))
        y = int(np.ceil(rise(t))) + 1
        v.one(x, y, z, "polished_blackstone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
        v.one(x, y + 1, z, LAMP)


def hatchery(v):
    """The hall in the heart of the spire: three cold eggs, four sluices, and the channels between them under copper grates."""
    G = HALL + 1
    dome = (v.rad(C, C) <= 13) & (v.Y > HALL) & (v.Y <= HALL + 6) | (v.Y > HALL + 6) & ((v.rad(C, C) / 13) ** 2 + ((v.Y - HALL - 6) / 4) ** 2 <= 1)
    v.paint(v.grow(dome, 2) & (v.Y >= HALL - 2) & (v.rad(C, C) < 16), ["blackstone", "polished_blackstone_bricks", "smooth_basalt"], 4, 0.5, 20)
    v.put(dome, "air")
    v.paint((v.rad(C, C) <= 13) & (v.Y == HALL), ["polished_blackstone", "polished_blackstone_bricks", "polished_blackstone"], 4, 0.5, 21)
    v.put(v.box(C - 2, G, 28, C + 2, G + 3, 45), "air")                # the door, from the stair
    v.paint(v.box(C - 2, HALL, 28, C + 2, HALL, 44), STONE, 4, 0.5, 22)
    v.put(v.box(C - 2, G + 4, 28, C + 2, G + 4, 45) & (v.Z % 5 == 2) & (v.X == C), "shroomlight")
    for a in range(15, 360, 30):                                       # pillars of basalt, embers behind them
        x, z = pol(C, C, 12.4, a)
        v.put(v.box(round(x), G, round(z), round(x), G + 6, round(z)), "polished_basalt[axis=y]")
        v.one(x, G + 3, z, "shroomlight")
    # the well in the middle, where the four streams come up
    v.put((v.rad(C, C) <= 3.1) & (v.Y == HALL), GRATE)
    v.paint((v.rad(C, C) <= 3.1) & (v.Y == HALL - 1), ["magma_block"], 3, 0, 23)
    v.put((v.rad(C, C) <= 1.5) & (v.Y == HALL - 1), "shroomlight")
    low, on = v.Y == HALL - 1, v.Y == HALL
    for i, (dx, dz) in enumerate(((-1, -1), (1, -1), (1, 1), (-1, 1))):                    # each stream from its sluice to the well
        run = (abs((v.X - C) * dx - (v.Z - C) * dz) <= 1) & ((v.X - C) * dx > 0) & ((v.Z - C) * dz > 0) & (v.rad(C, C) > 3.1) & (v.rad(C, C) <= 8.6)
        v.put(run & low, STREAMS[i])
        v.put(run & on, GRATE)
    for name, (dx, dz, colour, facing) in EGGS.items():
        ex, ez = C + 8 * dx, C + 8 * dz
        for i, side in enumerate((-3, -1, 1, 3)):                      # one lane for each stream, side by side
            along, across = (v.X - C) * dx + (v.Z - C) * dz, (v.X - C) * dz + (v.Z - C) * dx
            lane = (across == side) & (along >= (4 if abs(side) == 1 else 5)) & (along <= 6)
            v.put(lane & low, STREAMS[i])
            v.put(lane & on, GRATE)
        nest = (v.rad(ex, ez) <= 3.4) & (v.rad(ex, ez) > 2)
        v.paint(nest & (v.Y == G) & ((v.X - ex) * dx + (v.Z - ez) * dz > -1), ["crimson_hyphae[axis=x]", "nether_wart_block", "crimson_hyphae[axis=z]", "bone_block[axis=x]"], 2, 0.7, 24)
        v.put((v.rad(ex, ez) <= 2.6) & on, colour)
        egg = v.rad(ex, ez) <= np.interp(v.Y - G, (-1, 0, 1, 2, 3, 4, 5, 6), (0, 1.5, 2.3, 2.5, 2.3, 1.6, 0.9, 0))
        egg &= (v.Y >= G) & (v.Y <= G + 5)
        v.put(egg, SHELL)
        v.put(egg & (v.noise(2, 25) > 0.6), colour.replace("concrete", "terracotta"))
    for a in (45, 135, 225, 315):
        x, z = pol(C, C, 5.5, a)
        v.put(v.box(round(x), G + 7, round(z), round(x), G + 9, round(z)) & (v.a == v.b("air")), CHAIN)
        v.one(x, G + 6, z, HUNG)


def falls(v):
    """On the far side of the spire a lavafall comes down beside the stair, with a cave behind it that is entered round the corner."""
    y = int(np.floor(rise(0.25)))
    v.paint(v.box(C - 5, y - 3, 73, C + 8, y + 10, 84) & (v.rad(C, C) < 28.4), BASALT, 4, 0.4, 30)
    v.put(v.box(C - 3, y + 1, 74, C + 3, y + 4, 80), "air")            # the cave
    v.put(v.box(C - 2, y + 1, 81, C + 2, y + 8, 84), "air")            # its mouth, behind the fall
    v.put(v.box(C - 2, y - 1, 82, C + 2, y, 82), "lava")
    rock = ["blackstone", "smooth_basalt", "basalt[axis=y]"]
    v.paint(v.box(C - 3, y + 1, 82, C + 3, y + 12, 83), rock, 3, 0.5, 31)
    for dx, top, lip in ((-2, 5, 4), (-1, 8, 6), (0, 10, 8), (1, 9, 8), (2, 7, 5)):                 # ragged: each strand from its own height, behind its own lip
        v.put(v.box(C + dx, y + 1, 82, C + dx, y + top, 82), "lava[level=8]")
        v.one(C + dx, y + top + 1, 82, "lava")
        v.put(v.box(C + dx, y + 2, 83, C + dx, y + lip, 83), "air")
    v.paint(v.box(C - 3, y - 1, 83, C + 3, y + 1, 83), rock, 2, 0.6, 36)
    v.put(v.box(C - 3, y + 1, 81, C + 3, y + 1, 81), "blackstone")     # nobody steps from the cave into the fall
    v.put(v.box(C + 4, y + 1, 78, C + 6, y + 2, 78) | v.box(C + 6, y + 1, 78, C + 6, y + 2, 85), "air")
    v.paint(v.box(C + 4, y, 78, C + 6, y, 78) | v.box(C + 6, y, 78, C + 6, y, 83), ["blackstone"], 3, 0, 32)
    v.paint(v.box(C - 3, y, 74, C + 3, y, 80), ["blackstone", "netherrack", "basalt[axis=y]"], 2, 0.6, 33)
    v.one(C + 3, y + 1, 75, "shroomlight")
    v.one(C - 3, y + 1, 79, "gilded_blackstone")
    return y


def spring(v):
    """A crack above the Hatchery leads to where the hot spring rises, and to a window over the eggs."""
    y = int(np.ceil(rise(0.75)))
    for z in range(76, 69, -1):                                        # down a step at a time, a player high
        h = max(HALL + 6, y - (76 - z))
        v.put(v.box(C, h + 1, z, C, h + 2 + (z < 76), z), "air")
        v.paint(v.box(C - 1, h, z, C + 1, h, z), ["blackstone", "basalt[axis=y]"], 2, 0.5, 34)
    h = HALL + 6
    v.put(v.box(C - 2, h + 1, 70, C + 2, h + 2, 72), "air")
    v.paint(v.box(C - 2, h, 69, C + 2, h, 72), ["blackstone", "magma_block", "blackstone"], 2, 0.6, 35)
    v.put(v.box(C - 1, h - 1, 67, C + 1, h, 69), "air")
    v.put(v.box(C - 1, h + 1, 69, C + 1, h + 1, 69), "iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]")
    v.put(v.box(C - 1, h - 1, 69, C + 1, h, 69), "polished_blackstone_bricks")
    v.put(v.box(C - 1, h + 1, 67, C + 1, h + 1, 68), "air")
    v.one(C + 2, h + 1, 72, "shroomlight")
    return h


def crown(v):
    F = CROWN
    G = F + 1
    v.put((v.rad(C, C) <= 17) & (v.Y > F) & (v.Y < F + 7), "air")
    v.paint(v.cyl(C, C, 15.4, F - 2, F), ["blackstone", "smooth_basalt", "polished_blackstone"], 4, 0.5, 40)
    r = np.random.default_rng(9)
    twigs = ["crimson_hyphae[axis=x]", "stripped_crimson_hyphae[axis=z]", "nether_wart_block", "bone_block[axis=y]", "crimson_stem[axis=x]"]
    gate = (abs(v.X - C) <= 3) & (v.Z < C)                             # the nest is open where the stair comes in
    for i in range(110):
        a = r.uniform(0, 360)
        x0, z0 = pol(C, C, r.uniform(13.2, 15.6), a)
        x1, z1 = pol(C, C, r.uniform(13.2, 16.2), a + r.uniform(30, 60))
        y = r.uniform(F + 0.5, F + 4.5)
        v.put(v.tube([(x0, y, z0), ((x0 + x1) / 2 + (x0 + x1 - 2 * C) * 0.06, y + r.uniform(0, 1.4), (z0 + z1) / 2 + (z0 + z1 - 2 * C) * 0.06), (x1, y + r.uniform(-1, 1), z1)], 0.6)
              & ~gate & ~((v.Z < 46) & (v.X < C) & (v.rad(C, C) > 14.4)) & (v.rad(C, C) > np.where(v.Y <= F + 3, 13.6, 12.6)), twigs[i % 5])
    v.put(v.ring(C, C, 12.6, 13.8, G, G + 2) & ~gate & (v.a == v.b("air")), "nether_wart_block")                     # and closed everywhere else
    v.pokeball_disc(C, 46, 4.2, F, ["red_nether_bricks"], ["polished_diorite"], ["polished_blackstone"], ["shroomlight"])
    v.put((v.rad(C, C) <= 12) & (v.Y == F) & (v.noise(3, 41) > 0.72) & (v.Z > 52), "magma_block")
    # the vault under the bird, and the steps down to it
    v.paint(v.box(C - 5, VAULT - 1, 50, C + 5, F - 1, 66) & (v.a != v.b("air")), STONE, 4, 0.5, 42)
    v.put(v.box(C - 3, VAULT + 1, 57, C + 3, VAULT + 4, 64), "air")
    for i in range(6):
        z, y = 51 + i, F - 1 - i
        v.put(v.box(C - 1, y + 1, z, C + 1, min(F + 5, y + 5), z), "air")
        v.put(v.box(C - 1, y, z, C + 1, y, z), "polished_blackstone_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    v.paint(v.box(C - 3, VAULT, 57, C + 3, VAULT, 64), ["polished_blackstone"], 3, 0, 43)
    v.put(v.box(C, VAULT + 1, 57, C, VAULT + 1, 62), "red_carpet")
    for s in (-1, 1):
        v.put(v.box(C + s * 3, VAULT + 1, 60, C + s * 3, VAULT + 1, 64), "gold_block")
        v.put(v.box(C + s * 3, VAULT + 2, 62, C + s * 3, VAULT + 2, 63), "shroomlight")
        v.one(C + s * 2, VAULT + 4, 59, HUNG)
        v.put(v.box(C + s * 2, G, 50, C + s * 2, G, 55), "polished_blackstone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
        v.one(C + s * 2, G + 1, 50, LAMP)


def bird(v):
    """Body, neck, head, wings of feathers and a tail over the edge. Its tips, crest and eyes are cold until the eggs are warm."""
    cx, cz, b = C, BIRD, CROWN - 55
    sky = v.Y > CROWN + 4
    v.paint(v.ell((cx, 68 + b, cz), (4.4, 7.5, 4.8)), ["yellow_terracotta", "orange_terracotta", "orange_concrete", "red_concrete"], 4, 0.35, 6, value=(v.Y - 60 - b) / 16)
    v.paint(v.tube([(cx, 73 + b, cz - 1), (cx, 79 + b, cz - 2.5), (cx, 83 + b, cz - 3)], [3.2, 2.4, 2.5]), ["orange_concrete", "yellow_terracotta", "orange_terracotta"], 3, 0.5, 7)
    v.paint(v.ell((cx, 84 + b, cz - 4), (2.6, 2.7, 3.2)), ["yellow_terracotta", "orange_terracotta"], 3, 0.5, 8)
    v.put(v.tube([(cx, 84 + b, cz - 6.5), (cx, 83 + b, cz - 10), (cx, 81.6 + b, cz - 11.5)], [1.5, 0.9, 0.4]), "smooth_basalt")
    for s in (-1, 1):
        v.one(cx + s * 2, 85 + b, cz - 6, "black_concrete")
        v.one(cx + s * 2, 85 + b, cz - 5, EMBER)
        v.one(cx + s * 3, 85 + b, cz - 5, EMBER)
    def tips(m, d, end):
        """Feathers glow towards their ends, once they do."""
        v.put(m & (d > end * 0.72) & (d <= end * 0.88), EMBER)
        v.put(m & (d > end * 0.88), SPARK)
    for i, (dx, up, bk) in enumerate(((0, 6, 3), (-2.4, 5, 4), (2.4, 5, 4), (0, 4, 7))):
        m = v.tube([(cx, 86 + b, cz - 3), (cx + dx * 0.6, 86 + b + up * 0.6, cz - 2 + bk * 0.5), (cx + dx * 1.6, 86 + b + up, cz - 1 + bk)], [1.4, 1.1, 0.4])
        v.paint(m, FLAME[1:], 3, 0.4, 9, value=(v.Y - 86 - b) / 6)
        tips(m, v.Y - 85 - b, up + 1)
    for s in (-1, 1):
        sh = np.array([cx + s * 3.5, 73.0 + b, cz + 0.5])
        d = v.dist(sh)
        for i in range(9):
            a = np.radians(56 - i * 11.5)
            ln = 34 - abs(i - 3.2) * 2.2
            tip = sh + (s * np.cos(a) * ln, np.sin(a) * ln, 5.0 + i * 0.35)
            mid = sh + (s * np.cos(a + 0.28) * ln * 0.55, np.sin(a + 0.28) * ln * 0.55, 0.5)
            m = v.tube([sh, mid, tip], [1.7, 1.75, 0.5]) & sky
            v.paint(m, FLAME, 4, 0.3, 10 + i, value=d / 30.0)
            tips(m, d, np.linalg.norm(tip - sh))
        v.paint(v.tube([sh, sh + (s * 7, 8, -0.6), sh + (s * 12, 16, 1.4)], [2.8, 2.3, 1.3]), ["red_concrete", "red_nether_bricks", "orange_terracotta"], 4, 0.5, 30)
        v.paint(v.tube([(cx + s * 2.4, 61 + b, cz), (cx + s * 3, 56.6 + b, cz - 1.5)], 1.1), ["smooth_basalt", "polished_basalt[axis=y]"], 3, 0.4, 31)
        for dz in (-3, -2):
            v.one(cx + s * 3, CROWN + 1, cz + dz, "smooth_basalt")
    for i, dx in enumerate((-10, -5, 5, 10)):
        m = v.tube([(cx + dx * 0.2, 64 + b, cz + 3), (cx + dx * 0.6, 63 + b, cz + 9), (cx + dx, 57.5 + b, cz + 13.5), (cx + dx * 1.4, 54 + b, cz + 21)], [2.0, 1.7, 1.3, 0.5]) & (v.a >= 0)
        d = np.sqrt((v.Y - 64 - b) ** 2 + (v.Z - cz - 3) ** 2)
        free = m & (v.a == v.b("air"))
        v.paint(free, FLAME, 4, 0.3, 32 + i, value=d / 21)
        tips(free, d, 21)
    # it is hollow: up a ladder behind it, between the tail feathers, to its heart
    v.put(v.ell((cx, 67 + b, cz), (2.6, 4.2, 3.0)) & (v.Y > 63 + b), "air")
    v.put(v.box(cx - 1, CROWN + 1, cz + 7, cx + 1, 68 + b, cz + 8), "air")
    v.put(v.box(cx, CROWN + 1, cz + 6, cx, 64 + b, cz + 6), "polished_basalt[axis=y]")
    v.put(v.box(cx, CROWN + 1, cz + 7, cx, 64 + b, cz + 7), "ladder[facing=south,waterlogged=false]")
    for s in (-1, 1):                                                  # plates beside the way in, so nobody steps off the ladder's top
        v.put(v.box(cx + s, 63 + b, cz + 4, cx + s, 67 + b, cz + 7), "red_concrete")
    v.put(v.box(cx, 65 + b, cz + 2, cx, 67 + b, cz + 7), "air")
    v.put(v.box(cx - 1, 63 + b, cz - 2, cx + 1, 63 + b, cz + 2) | v.box(cx, 64 + b, cz + 2, cx, 64 + b, cz + 5), "orange_terracotta")
    v.put(v.box(cx - 1, 64 + b, cz - 2, cx + 1, 64 + b, cz + 1), "red_concrete")
    v.one(cx - 1, 65 + b, cz + 1, "shroomlight")
    return 65 + b


def camp(v):
    """Where the pilgrims rest before the climb, under a gate with the ball on it."""
    G = BASE + 1
    v.paint(v.box(C - 13, BASE - 1, 0, C + 13, BASE, 21) & (abs(v.X - C) < 4), STONE, 4, 0.5, 50)
    v.put(v.box(C - 3, G, 0, C + 3, G + 6, 21), "air")
    v.put(v.box(C - 12, G, 5, C + 12, G + 5, 15), "air")
    v.paint(v.box(C - 12, BASE - 1, 5, C + 12, BASE, 15) & (abs(v.X - C) >= 4), ["crimson_nylium", "netherrack", "blackstone"], 3, 0.6, 51)
    for s in (-1, 1):
        v.paint(v.box(C + s * 5 - 1, G, 16, C + s * 5 + 1, G + 8, 18), ["polished_blackstone_bricks", "red_nether_bricks"], 3, 0.5, 52)
        v.one(C + s * 5, G + 9, 17, "shroomlight")
        for i, z in enumerate((2, 8, 13)):
            v.one(C + s * 4, G, z, "polished_blackstone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]")
            v.one(C + s * 4, G + 1, z, LAMP)
    v.paint(v.box(C - 7, G + 7, 16, C + 7, G + 8, 18), ["red_nether_bricks", "polished_blackstone_bricks"], 3, 0.5, 53)
    face = np.hypot(v.X - C, v.Y - G - 7.5)                            # the ball on it, flat: the bird must stay in sight behind the gate
    disc = (face <= 3) & (v.Z >= 15) & (v.Z <= 16)
    v.put(disc & (v.Y > G + 7), "red_concrete")
    v.put(disc & (v.Y < G + 8), "white_concrete")
    v.put(disc & ((v.Y == G + 7) | (v.Y == G + 8)), "black_concrete")
    v.put((face <= 0.8) & (v.Z == 15), "shroomlight")
    v.put(v.box(C - 3, G, 14, C + 3, G + 5, 20) & v.solid(), "air")
    # the gate is the bird in small, the ball its breast: the real one is lost in the smoke from down here
    v.paint(v.tube([(C, G + 9, 17.5), (C, G + 13, 17), (C, G + 15, 16.5)], [2.2, 1.6, 1.4]), ["orange_concrete", "yellow_terracotta", "orange_terracotta"], 3, 0.5, 54)
    v.paint(v.ell((C, G + 16, 16), (1.8, 1.7, 2.1)), ["yellow_terracotta", "orange_concrete"], 3, 0.5, 55)
    v.put(v.tube([(C, G + 16, 14), (C, G + 15.3, 12.4)], [0.9, 0.5]), "smooth_basalt")
    for dx in (-1.5, 0, 1.5):
        v.paint(v.tube([(C + dx * 0.4, G + 17, 16.5), (C + dx, G + 19.5, 17.5), (C + dx * 1.8, G + 21, 19)], [0.8, 0.7, 0.4]), FLAME[1:], 3, 0.4, 56, value=(v.Y - G - 17) / 5)
    for s in (-1, 1):
        v.one(C + s * 2, G + 16, 15, "shroomlight")
        for i in range(6):
            a = np.radians(66 - i * 14)
            tip = (C + s * (3 + np.cos(a) * 11), G + 9 + np.sin(a) * 11, 18)
            v.paint(v.tube([(C + s * 3, G + 9, 17), (C + s * (3 + np.cos(a + 0.25) * 6), G + 9 + np.sin(a + 0.25) * 6, 17), tip], [1.1, 1.1, 0.5]), FLAME, 3, 0.35, 57 + i,
                    value=np.hypot(v.X - C, v.Y - G - 9) / 13)
            v.one(*(int(round(q)) for q in tip), "shroomlight")
    for x, z in ((C - 9, 13), (C + 9, 7)):                             # tents
        for i in range(3):
            v.put(v.box(x - 2 + i, G + i, z - 2, x - 2 + i, G + i, z + 2) | v.box(x + 2 - i, G + i, z - 2, x + 2 - i, G + i, z + 2), "red_wool" if i % 2 == 0 else "orange_wool")
    v.one(C + 8, G, 12, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")


def things(v, fall, window, heart):
    post = ["THE ROOST", "What to do", "", "Right-click"]
    note = lambda n: [f"NOTE {n}", "The keepers", "of the eggs", "Right-click"]
    for s in (-1, 1):
        at.console(C + s * 5, BASE + 1, 5, "briefing", "north", post)
    at.console(C + 52, LOW + 1, C + 3, "briefing", "north", post)
    at.console(C - 52, UP + 1, C + 3, "briefing", "north", post)
    at.console(C - 7, BASE + 1, 9, "folk_fenn", "east", ["FENN", "Pilgrim", "", "Right-click"])
    low, up = C + 34, C - 29
    at.console(low + 3, LOW + 1, C + 3, "note_1", "north", note(1))
    at.console(up - 3, UP + 1, C + 3, "note_2", "north", note(2))
    at.console(C - 5, HALL + 1, C - 11, "note_3", "south", note(3))
    for i, (dx, dz) in enumerate(((-1, -1), (1, -1), (1, 1), (-1, 1))):
        at.console(C + 7 * dx, HALL + 1, C + 7 * dz, f"sluice_{i + 1}", "north" if dz < 0 else "south", [f"STREAM {i + 1}", f"Heat {i + 1}", "Turn the sluice", "Right-click"])
    for name, (dx, dz, colour, facing) in EGGS.items():
        at.console(C + 4 * dx, HALL + 1, C + 4 * dz, "egg_" + name, facing, [name.upper() + " EGG", "How warm", "is it?", "Right-click"])
    at.thing(C, VAULT + 1, 63, "vault", CHEST.format("north"))
    at.sign(C + 2, VAULT + 1, 61, ["VAULT", "For whoever", "warms the eggs"], 8)
    at.sign(C + 2, HALL + 1, 34, ["HATCHERY", "Warm the eggs", "in here"], 8)
    for x, y, z in ((C + 11, BASE + 1, 12), (low + 2, LOW + 1, C - 5), (up - 2, UP + 1, C - 5), (C + 6, HALL + 1, C - 11), (C - 9, CROWN + 1, 50)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    x, y, z = step(0.68, -2)
    at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    at.thing(C - 2, fall + 1, 75, "secret_falls", CHEST.format("south"))
    at.thing(C - 2, window + 1, 71, "secret_spring", CHEST.format("east"))
    at.thing(C, heart, BIRD - 2, "secret_heart", CHEST.format("south"))
    for cell, level in (((low, LOW + 1, C), 2), ((up, UP + 1, C), 4), ((C, HALL + 1, C - 9), 6), ((C, CROWN + 1, 47), 3), ((C - 9, BASE + 1, 9), 7),
                        (step(0.06), 1), (step(0.28), 1), (step(0.60), 1), (step(0.90), 1), (step(0.20), 5), (step(0.45), 5)):
        x, y, z = cell
        for h in (y, y + 1):
            if (v.get(x, h, z) or "").startswith("red_carpet"):
                v.one(x, h, z, "air")
        at.trainer(x, y, z, level)


def glow(v):
    put = lights_over(v, START, OPEN, 13)
    for up in (56, 62, 68, 74, 80):                                    # round the bird, or the fog swallows it
        for a in range(0, 360, 45):
            x, z = pol(C, BIRD, 9, a + up)
            put += hidden(v, int(round(x)), up, int(round(z)), 15)
    for s in (-1, 1):
        for i in range(5):
            for q in (12, 20, 28):
                a = np.radians(56 - i * 23)
                put += hidden(v, int(round(C + s * (3.5 + np.cos(a) * q))), int(round(68 + np.sin(a) * q)), BIRD - 4, 14)
    return put


def build():
    global at
    v = Vox(SX, SY, SZ, 14)
    at = Place(NAME, v, sign_wood="crimson", sign_color="orange", lamp="shroomlight")
    cavern(v)
    spire(v)
    stair(v)
    camp(v)
    hatchery(v)
    crown(v)
    heart = bird(v)
    fall, window = falls(v), spring(v)
    things(v, fall, window, heart)
    print("fences set along the edges:", rails(v, START, OPEN, lambda x, y, z: FENCE))
    print("hidden lights:", glow(v))
    v.connect("nether_brick_fence", "iron_bars")
    settle_nylium(v)
    return v


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:crimson_forest", "minecraft:nether_wastes"], 32 - LAVA)
    path = RES / "worldgen/structure_set/nether_expeditions.json"      # the set every Nether expedition shares (meridian_gate.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/roost_grunt.json", npc(["Wingguard Tace", "Wingguard Isla", "Wingguard Bex", "Wingguard Orrin", "Wingguard Lark", "Wingguard Piers", "Wingguard Wynn"], 3, pool(2, 3, [
        ("fletchinder", 10), ("ponyta", 8), ("growlithe", 8), ("pidgeotto", 6), ("staravia", 8), ("magmar", 6), ("houndour", 6), ("charmeleon", 5), ("swellow", 6)])))
    for who, name, team in (("petra", "Warden Petra", (("staraptor", 8), ("braviary", 8), ("pidgeot", 8), ("unfezant", 6), ("noctowl", 5))),
                            ("corin", "Warden Corin", (("arcanine", 8), ("rapidash", 8), ("ninetales", 8), ("pyroar", 6), ("typhlosion", 6))),
                            ("isolde", "Warden Isolde", (("talonflame", 8), ("honchkrow", 8), ("houndoom", 8), ("altaria", 6), ("delphox", 6)))):
        write_json(RES / f"npcs/roost_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/roost_head.json", npc(["Keeper Solenne"], 5, {"type": "simple", "pokemon": [
        "talonflame level=60", "volcarona level=60", "staraptor level=58", "arcanine level=58", "blaziken level=60", "charizard level=62"]}))
    folk = npc(["Pilgrim"], 1, {"type": "simple", "pokemon": ["torchic level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/roost_folk.json", folk)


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
    lost += [("way in", p) for p in ((0, UP + 1, C), (SX - 1, LOW + 1, C), (C, BASE + 1, 0)) if p not in seen]
    for i in range(0, 201):                                            # nothing may stand in the middle of the stair, three wide
        for off in (-1, 0, 1):
            x, y, z = step(i / 200, off)
            if not any((x, y + dy, z) in seen for dy in (-1, 0, 1)) and v.get(x, y, z).partition("[")[0] != "nether_brick_fence":
                lost.append((f"the stair is blocked at {i / 2}%", (x, y, z)))
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "crimson_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
