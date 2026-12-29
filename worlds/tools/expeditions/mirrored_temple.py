"""The Mirrored Temple (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/mirrored_temple.py
A white temple on an End island and the same temple in black upside down beneath it, so that a visitor walks on its ceiling. Front is z = 0. One half is built
and copied; whatever differs between the two is made afterwards, on purpose. [--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, aired, edges, fences, hidden, lights_over, npc, pol, pool, road, skirt, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "mirrored_temple"
M = 44                                                                 # the mirror: what stands at M + k hangs at M - k
SX, SY, SZ = 112, 2 * M + 1, 112
C = 56                                                                 # the middle, both ways, and the rift
LAND = M + 3                                                           # the island's top: where the End's own ground should be
FLOOR, CEIL = 8, 25                                                    # the white hall's floor and ceiling over the mirror
UP, DOWN = M + FLOOR + 1, M - CEIL + 1                                 # where somebody stands in the white hall, and in the dark one
HX, Z0, Z1 = 20, 30, 82                                                # the temple: half its width, its front and its back
WALL = 68                                                              # the wall before the sanctuary
START = (C, LAND + 1, 3)
SKY = LAND - 5                                                         # whatever the build leaves to the world above this is open air

ES = ["end_stone", "end_stone", "end_stone", "end_stone_bricks", "end_stone"]
EB = ["end_stone_bricks", "end_stone_bricks", "end_stone", "end_stone_bricks"]
Q = ["quartz_block", "smooth_quartz", "quartz_bricks", "smooth_quartz"]
PUR = ["purpur_block", "purpur_block", "purpur_pillar[axis=y]"]
GOLD = ["gold_block"]
RED, WHITE, BLACK = ["red_concrete", "red_concrete", "red_terracotta"], ["white_concrete", "white_wool"], ["black_concrete"]
PILLAR = "quartz_pillar[axis=y]"
GLOW = "pearlescent_froglight[axis=y]"
ROD = "end_rod[facing=up]"
CHEST = "chest[facing={},type=single,waterlogged=false]"
BARREL = "barrel[facing=up,open=false]"
WATER = "water[level=0]"
OPEN = ("air", "light", "birch_sign", "water")

# The same thing in the dark temple.
SHADE = {"quartz_block": "deepslate_bricks", "smooth_quartz": "deepslate_tiles", "quartz_bricks": "polished_blackstone_bricks", PILLAR: "polished_basalt[axis=y]",
         "purpur_block": "crying_obsidian", "purpur_pillar[axis=y]": "obsidian", "gold_block": "waxed_oxidized_cut_copper",
         "red_concrete": "purple_concrete", "red_terracotta": "purple_wool", "white_concrete": "light_gray_concrete", "white_wool": "light_gray_wool", GLOW: "verdant_froglight[axis=y]", ROD: "end_rod[facing=down]",
         "white_stained_glass": "gray_stained_glass"}

# Six lamps: where they stand and the colour of their bowl. TempleVenue in the mod lights them for each player. It finds the crystals by their kind and tells
# them apart by the console they stand nearest to, above and below alike, so nothing else here may be made of these two blocks.
LAMP = "dead_fire_coral_block"
SHADE[LAMP] = "dead_horn_coral_block"
LAMPS = {"sun": (-1, 40, "yellow_concrete"), "flame": (-1, 48, "orange_concrete"), "leaf": (-1, 64, "lime_concrete"),
         "moon": (1, 40, "light_blue_concrete"), "wave": (1, 48, "blue_concrete"), "star": (1, 64, "pink_concrete")}
DOOR = 9                                                               # the light level that marks the dark sanctuary's doorway: shut for whoever has not lit the lamps
SHAFT, TUBE = 8.3, (3.3, 4.3)                                          # the rift: its stair runs between the glass tube and the wall
# The stair, by the angle it has turned: down from the white hall to the dark one, and on up to the roof. 270 is the front.
RISE = [(-110, M + CEIL), (250, M + FLOOR), (290, M + FLOOR), (985, M - CEIL), (1000, M - CEIL)]
at = None
floors = None                                                          # every cell somebody is meant to stand in


def floor(v, mask):
    global floors
    floors |= v.sh(mask, dy=1) | v.sh(mask, dy=2)


# ---------------------------------------------------------------- one half
def half():
    """The white temple. y is the height over the mirror."""
    h = Vox(SX, M + 1, SZ, 26)
    n = h.noise(9, 1, 3)[:, 0:1, :]
    d = h.rad(C, C) / 52 + (n - 0.5) * 0.12
    h.paint((d < 1) & (h.Y <= 3), ES, 6, 0.4, 1)
    for i in range(5):                                                 # five steps all round
        g = 2 * (4 - i)
        m = h.box(C - HX - g, 0, Z0 - g, C + HX + g, 4 + i, Z1 + g)
        h.paint(m, Q, 5, 0.4, 2)
        h.paint(m & (h.Y == 4 + i) & ((abs(h.X - C) > HX + g - 1) | (h.Z < Z0 - g + 1) | (h.Z > Z1 + g - 1)), PUR, 4, 0.4, 6)
    inside = h.box(C - HX, 0, Z0, C + HX, M, Z1)
    h.paint(inside & (h.Y == FLOOR) & (((h.X - C) % 7 == 0) | ((h.Z - C) % 6 == 0)), PUR, 3, 0.3, 7)
    h.paint(inside & (h.Y == FLOOR) & ((h.X - C) % 7 == 0) & ((h.Z - C) % 6 == 0), GOLD, 3, 0.3, 7)
    h.pokeball_disc(C, C, 11.5, FLOOR, RED, WHITE, BLACK, BLACK, GOLD)
    # the ceiling is the dark temple's floor
    top = inside & (h.Y == CEIL)
    h.paint(top, Q, 4, 0.5, 8)
    h.paint(top & (((h.X - C) % 6 == 0) | ((h.Z - C) % 6 == 0)), PUR, 3, 0.3, 9)
    h.put(top & ((h.X - C) % 6 == 0) & ((h.Z - C) % 6 == 0), GLOW)
    # columns
    for x in (-17, -10, -5, 5, 10, 17):
        for z in (Z0 + 2, Z1 - 2):
            column(h, C + x, z)
    for z in (40, 48, 56, 64):
        for x in (-17, 17):
            column(h, C + x, z)
    # the sanctuary: walls, and a gate from floor to ceiling
    wall = h.box(C - 18, FLOOR + 1, WALL, C + 18, CEIL - 1, Z1 - 1) & ~h.box(C - 16, FLOOR + 1, WALL + 2, C + 16, CEIL - 1, Z1 - 3)
    h.paint(wall, Q, 5, 0.4, 13)
    for y in (FLOOR + 1, CEIL - 1):
        h.paint(wall & (h.Y == y), GOLD, 3, 0.3, 14)
    for z in (73, 77):
        h.put(h.box(C - 18, FLOOR + 4, z, C - 17, CEIL - 4, z) | h.box(C + 17, FLOOR + 4, z, C + 18, CEIL - 4, z), "purple_stained_glass")
    for s in (-1, 1):
        h.paint(h.box(min(C + s * 3, C + s * 4), FLOOR + 1, WALL - 1, max(C + s * 3, C + s * 4), CEIL - 1, WALL + 2), [PILLAR], 3, 0, 15)
        h.paint(h.box(C + s * 11 - 2, FLOOR + 1, WALL, C + s * 11 + 2, CEIL - 1, WALL), PUR, 3, 0.4, 16)              # blind arches
        h.put(h.box(C + s * 11 - 1, FLOOR + 3, WALL, C + s * 11 + 1, CEIL - 3, WALL), "white_stained_glass")
    h.put(h.box(C - 2, FLOOR + 1, WALL, C + 2, CEIL - 1, WALL + 1), "air")
    h.pokeball((C, (FLOOR + CEIL) / 2 + 1, Z1 - 2), 4.6, RED, WHITE, BLACK, [GLOW], axis=(0, 0, -1))
    for x in (C - 16, C - 7, C + 7, C + 16):                           # light in the corners and beside the Ball
        h.put(h.box(x, FLOOR + 3, Z1 - 3, x, CEIL - 3, Z1 - 3), GLOW)
    h.paint(h.box(C - 3, FLOOR + 1, 76, C + 3, FLOOR + 1, 77) | h.box(C - 2, FLOOR + 2, 76, C + 2, FLOOR + 2, 77), GOLD, 3, 0.4, 17)       # the altar
    h.put(h.box(C - 1, FLOOR + 3, 77, C + 1, FLOOR + 3, 77), GLOW)
    # what carries the roof, and the roof: broken open where the light of the rift goes through
    ring = h.box(C - HX - 2, CEIL, Z0 - 2, C + HX + 2, CEIL + 3, Z1 + 2) & ~h.box(C - HX + 2, CEIL + 1, Z0 + 2, C + HX - 2, CEIL + 3, Z1 - 2) & ~(inside & (h.Y == CEIL))
    h.paint(ring, Q, 5, 0.4, 18)
    h.paint(ring & h.skin(ring) & (h.Y == CEIL + 1), GOLD, 4, 0.3, 19)
    slope = CEIL + 4 + (HX + 2 - abs(h.X - C)) * 0.48
    long = (h.Z >= Z0 - 2) & (h.Z <= Z1 + 2) & (abs(h.X - C) <= HX + 2)
    torn = abs(h.Z - C) < 11 + 7 * h.noise(5, 5)
    h.paint(long & ~torn & (h.Y <= slope) & (h.Y > slope - 1.9) & (h.Y > CEIL + 3), PUR, 5, 0.4, 20)
    for z0, z1 in ((Z0 - 2, Z0 - 1), (Z1 + 1, Z1 + 2)):
        gable = long & (h.Z >= z0) & (h.Z <= z1) & (h.Y > CEIL + 3) & (h.Y <= slope)
        h.paint(gable & (h.Y <= slope - 1.9), Q, 5, 0.4, 21)
    for s, z in ((-1, Z0 - 2), (1, Z1 + 2)):
        h.pokeball((C, CEIL + 7.5, z), 4.3, RED, WHITE, BLACK, [GLOW], axis=(0, 0, s))
    for x in (C - HX - 7, C + HX + 7):                                 # four towers
        for z in (Z0 - 7, Z1 + 7):
            for y in range(0, M - 5):
                w = 2.6 - y * 0.045
                h.paint((abs(h.X - x) <= w) & (abs(h.Z - z) <= w) & (h.Y == y), GOLD if y % 9 == 5 else Q, 3, 0.4, 22)
            h.paint(h.ell((x, M - 3.4, z), 2.5), ["amethyst_block", GLOW], 2, 0.5, 23)
    for s, z, bowl in LAMPS.values():
        x = C + s * 13
        h.paint(h.box(x - 1, FLOOR + 1, z - 1, x + 1, FLOOR + 1, z + 1), GOLD, 3, 0.3, 24)
        h.one(x, FLOOR + 2, z, PILLAR)
        h.put(h.box(x - 1, FLOOR + 3, z - 1, x + 1, FLOOR + 3, z + 1), bowl)
        h.put(h.ell((x, FLOOR + 5, z), 1.5), LAMP)
    return h


def column(h, x, z):
    h.paint(h.cyl(x, z, 1.5, FLOOR + 1, CEIL - 1), [PILLAR], 3, 0, 11)
    for y in (FLOOR + 1, CEIL - 1):
        h.paint(h.box(x - 1, y, z - 1, x + 1, y, z + 1), GOLD, 3, 0.4, 12)


def mirrored(v, h):
    """The half as it is above the mirror, and in shadow below it."""
    up, dark = np.array([v.b(p) for p in h.pal]), np.array([v.b(SHADE.get(p, p)) for p in h.pal])
    v.a[:, M:, :] = np.where(h.a >= 0, up[h.a], -1)
    below = np.where(h.a >= 0, dark[h.a], -1)[:, ::-1, :]
    v.a[:, :M, :] = below[:, :M, :]


# ---------------------------------------------------------------- the island and what is round it
def around(v):
    """The End's own stone is left in a wide bowl round the dark temple, and the hill above is cleared away from the white one."""
    skirt(v, LAND)
    r = np.random.default_rng(12)
    for i in range(70):                                                # the island's underside
        a, q = r.uniform(0, 360), r.uniform(33, 47)
        x, z = pol(C, C, q, a)
        w = r.uniform(1.6, 4)
        v.paint(v.ell((x, M - 3, z), (w, r.uniform(3, 11), w)) & (v.Y < M - 1) & (v.a < 0), ES, 4, 0.4, 30 + i)
    bowl = v.ell((C, M - 2, C), (50, M - 2, 50)) & (v.Y < M) & (v.a < 0)
    v.put(bowl, "air")
    v.put(v.box(C - HX - 11, LAND + 1, Z0 - 11, C + HX + 11, SY - 1, Z1 + 11) & (v.a < 0), "air")
    for i in range(26):                                                # splinters of both temples drift round it
        a, q, y = r.uniform(0, 360), r.uniform(39, 50), M + r.choice([-1, 1]) * r.uniform(11, 34)
        x, z = pol(C, C, q, a)
        w = r.uniform(1.0, 2.6)
        if z > 24 or abs(x - C) > 14:
            v.paint(v.ell((x, y, z), (w, w * 0.8, w)) & ((v.a < 0) | (v.a == v.b("air"))), ["quartz_block", "end_stone", "purpur_block"] if y > M else ["deepslate_bricks", "crying_obsidian", "obsidian"], 2, 0.5, 110 + i)


def front(v):
    """The road, and the camp of a scholar who counts stones."""
    road(v, C - 4, C + 4, 0, 0, {z: LAND for z in range(1, Z0 - 7)}, "z", 97, 6, ("end_stone_bricks", "end_stone_bricks", "purpur_block", "end_stone_bricks"), "end_stone_brick")
    v.put(v.box(C + 5, LAND + 1, 9, C + 22, LAND + 6, 20), "air")
    v.paint(v.box(C + 5, LAND - 3, 9, C + 22, LAND, 20), ["end_stone", "end_stone_bricks", "end_stone"], 3, 0.4, 99)
    for i in range(5):                                                 # the steps, for those who walk
        z = Z0 - 2 * (4 - i)
        v.put(v.box(C - 4, LAND + 1 + i, z, C + 4, LAND + 1 + i, z), "quartz_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]")
    x, z = C + 17, 16                                                  # a tent, and what has been measured so far
    for k in range(4):
        for s in (-1, 1):
            v.put(v.box(x + s * k, LAND + 4 - k, z - 3, x + s * k, LAND + 4 - k, z + 3), "white_wool" if k % 2 else "light_gray_wool")
    v.one(x, LAND + 1, z + 1, "gray_carpet")
    v.one(C + 9, LAND + 1, 18, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    for i, (dx, dz, tall_) in enumerate(((7, 11, 2), (9, 11, 1), (12, 10, 3))):
        v.put(v.box(C + dx, LAND + 1, dz, C + dx, LAND + tall_, dz), PILLAR if i % 2 else "polished_basalt[axis=y]")
    for x in (C - 5, C + 5):
        for z in (4, 13, 21):
            v.put(v.box(x, LAND - 3, z, x, LAND, z), "end_stone_bricks")
            v.put(v.box(x, LAND + 1, z, x, LAND + 2, z), PILLAR if x < C else "polished_basalt[axis=y]")
            v.one(x, LAND + 3, z, GLOW if x < C else "verdant_froglight[axis=y]")


# ---------------------------------------------------------------- the rift
def rise(t):
    """The stair's height, in half blocks."""
    return np.round(np.interp(t, *zip(*RISE)) * 2) / 2


def rift(v):
    R, A = v.rad(C, C), v.ang(C, C)
    v.put((R <= SHAFT) & (v.Y > M - CEIL) & (v.Y < M + CEIL + 5), "air")
    foot = (R <= SHAFT) & (v.Y <= M - CEIL) & (v.Y > M - CEIL - 3)                # the dark floor has no hole: the rift ends in a pool
    v.paint(foot, ["deepslate_tiles", "deepslate_bricks"], 3, 0.5, 50)
    v.put((R <= TUBE[0]) & (v.Y == M - CEIL), WATER)
    rim = (R > SHAFT) & (R <= SHAFT + 1.2)
    v.paint(rim & (v.Y == M + FLOOR), GOLD, 3, 0.3, 51)
    v.paint((R > SHAFT) & (R <= SHAFT + 1.5) & (abs(v.Y - M) < FLOOR), ["obsidian", "crying_obsidian", "obsidian"], 4, 0.5, 52)
    band = (R > TUBE[1]) & (R <= SHAFT)
    for turn in range(-1, 4):
        t = A[:, :1, :] % 360 + 360 * turn
        h = np.where((t >= RISE[0][0]) & (t <= RISE[-1][0]), rise(t), -99)
        light = h >= M
        for m, stone, slab in ((light, Q, "quartz_slab"), (~light, ["deepslate_tiles", "deepslate_bricks", "polished_blackstone_bricks"], "deepslate_tile_slab")):
            v.paint(band & m & (v.Y <= np.floor(h)) & (v.Y > np.floor(h) - 2), stone, 3, 0.4, 53)
            v.put(band & m & (h > np.floor(h)) & (v.Y == np.floor(h) + 1), slab + "[type=bottom,waterlogged=false]")
        floor(v, band & (v.Y >= np.floor(h)) & (v.Y <= np.ceil(h)))
    tube = (R > TUBE[0]) & (R <= TUBE[1]) & (v.Y >= DOWN) & (v.Y <= M + CEIL + 4)
    ribbon = (A + v.Y * 9) % 180 < 90
    v.put(tube & ribbon, "purple_stained_glass")
    v.put(tube & ~ribbon, "white_stained_glass")
    near = abs(v.X - C) <= 1
    v.put(tube & near & (v.Z < C) & (v.Y >= UP) & (v.Y <= UP + 2), "air")            # where to leap
    v.put((R <= TUBE[1]) & (R > 2.6) & near & (v.Z < C) & (v.Y == M + FLOOR), "gold_block")
    v.put(tube & near & (v.Y >= DOWN) & (v.Y <= DOWN + 2), "air")                    # and the ways out at the bottom
    v.put((v.X == C) & (v.Z == C) & (v.Y >= M - CEIL) & (v.Y < SY - 2), GLOW)


# ---------------------------------------------------------------- where the two do not match
def differences(v):
    # the dark sanctuary's gate; the mod shows it shut
    for x in range(C - 2, C + 3):
        for y in range(DOWN, M - FLOOR):
            v.one(x, y, WALL, f"light[level={DOOR},waterlogged=false]")
    # a blind arch that is none, and the closet behind it
    x = C + 11
    v.put(v.box(x, DOWN, WALL, x, DOWN + 1, WALL + 1), "air")
    v.paint(v.box(x - 4, DOWN, WALL + 2, x + 5, DOWN + 4, WALL + 7), ["deepslate_bricks", "deepslate_tiles"], 3, 0.4, 60)
    v.put(v.box(x - 2, DOWN, WALL + 2, x + 3, DOWN + 2, WALL + 5), "air")
    floor(v, v.box(x - 2, DOWN - 1, WALL, x + 3, DOWN - 1, WALL + 5))
    # a room inside the island, under the white altar
    v.put(v.box(C - 5, M - 2, 71, C + 5, M + 2, 80), "air")
    shell = v.box(C - 6, M - 3, 70, C + 6, M + 3, 81) & ~v.box(C - 5, M - 2, 71, C + 5, M + 2, 80)
    v.paint(shell & (v.Y >= M), Q, 3, 0.4, 61)
    v.paint(shell & (v.Y < M), ["deepslate_bricks", "deepslate_tiles"], 3, 0.4, 62)
    v.put((v.Y == M) & shell, "purpur_block")
    v.put(v.box(C, M - 2, 79, C, M + FLOOR, 79), "ladder[facing=south,waterlogged=false]")
    v.paint(v.box(C, M - 2, 78, C, M + FLOOR, 78), Q, 3, 0.4, 63)
    for x in (C - 5, C + 5):
        for z in (71, 80):
            v.put(v.box(x, M - 2, z, x, M + 2, z), GLOW)


# ---------------------------------------------------------------- what works
def things(v):
    g = LAND + 1
    for x in (C - 4, C + 4):
        at.console(x, g, 9, "briefing", "north", ["MIRRORED TEMPLE", "What to do", "", "Right-click"])
    at.console(C + 9, g, 15, "folk_otto", "west", ["OTTO", "Scholar", "", "Right-click"])
    at.trainer(C + 7, g, 13, 7)
    at.thing(C + 17, g, 18, "supply", BARREL)
    for name, (s, z, _) in LAMPS.items():
        at.console(C + s * 10, UP, z, "lamp_" + name, "west" if s > 0 else "east", [name.upper() + " LAMP", "Of the white", "temple", "Right-click"])
        at.sign(C + s * 12, DOWN, z, [name.upper() + " LAMP", "Look up!", "Does it", "burn?"], 4 if s > 0 else 12)
    at.console(C, UP, 74, "inscription", "north", ["THE ALTAR", "As below,", "so above", "Right-click"])
    at.sign(C - 5, UP, 46, ["THE RIFT", "Stairs down,", "or leap into", "the light"], 8)
    at.sign(C - 5, DOWN, 46, ["THE RIFT", "Stairs up", "to the white", "temple"], 8)
    at.trainer(C, UP, 41, 2)                                           # the guardians, and the Oracle
    at.trainer(C, DOWN, 65, 4)
    at.trainer(C, DOWN, 72, 3)
    at.thing(C, DOWN, 78, "vault", CHEST.format("north"))
    for x, y, z in ((C - 12, UP, 34), (C + 12, UP, 78), (C + 12, DOWN, 34), (C - 12, DOWN, 56), (C - 12, DOWN, 78)):
        at.thing(x, y, z, "supply", BARREL)
    at.thing(C + 13, DOWN, WALL + 5, "secret_arch", CHEST.format("north"))
    at.thing(C, M - 2, 72, "secret_crypt", CHEST.format("south"))
    at.thing(C + 9, M + CEIL + 1, 76, "secret_roof", CHEST.format("north"))
    for x, y, z, level in ((C - 2, g, 17, 1), (C + 7, UP, 35, 1), (C - 11, UP, 56, 1), (C - 8, UP, 72, 1),
                           (C - 8, DOWN, 36, 5), (C + 9, DOWN, 42, 5), (C - 9, DOWN, 60, 5), (C + 11, DOWN, 56, 5)):
        at.trainer(x, y, z, level)


def build():
    global at, floors
    v = Vox(SX, SY, SZ, 25)
    floors = np.zeros(v.s, bool)
    at = Place(NAME, v, "birch", "purple", GLOW)
    mirrored(v, half())
    around(v)
    front(v)
    rift(v)
    differences(v)
    in_temple = (abs(v.X - C) <= HX + 2) & (v.Z >= Z0 - 2) & (v.Z <= Z1 + 2)
    floor(v, in_temple & (v.Y == M + FLOOR) | in_temple & (v.Y == M - CEIL))
    floor(v, (v.Y == M + CEIL) & (abs(v.X - C) <= HX - 2) & (v.Z >= Z0 + 2) & (v.Z <= Z1 - 2))
    things(v)
    print("fences set along the edges:", fences(v, START, floors, OPEN, lambda x, y, z: "birch_fence" if y > M else "warped_fence", SKY))
    for x, y, z in LEAP:                                               # the one edge that stays open, with lit tiles before it: the rift catches whoever leaps
        v.one(x, y, z, "air")
        v.one(x, UP - 1, z - 1, GLOW)
    u = aired(v, SKY)
    before = u.a.copy()
    print("hidden lights:", lights_over(u, START, OPEN, 12))
    for x in (-13, 0, 13):                                             # high up in both halls, so that the lamps can be made out before they burn
        for z in (36, 44, 60, 74):
            for y in (M + 19, M - 12, M - 17):
                hidden(u, C + x, y, z + (3 if x else 0), 12)
    v.a[u.a != before] = u.a[u.a != before]
    v.connect("birch_fence", "warped_fence")
    return v


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:end_highlands"], -LAND, project_start_to_heightmap="WORLD_SURFACE_WG")
    path = RES / "worldgen/structure_set/end_expeditions.json"         # the set every End expedition shares (hollow_moon.py writes it)
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    # everyone here has a name that reads the same from both ends
    write_json(RES / "npcs/mirror_light.json", npc(["Acolyte Anna", "Acolyte Elle", "Acolyte Bob", "Acolyte Ava"], 3, pool(2, 3, [
        ("persian", 8), ("furret", 8), ("ambipom", 8), ("lopunny", 6), ("cinccino", 6), ("swellow", 6), ("gumshoos", 6), ("miltank", 6)])))
    write_json(RES / "npcs/mirror_dark.json", npc(["Acolyte Eve", "Acolyte Asa", "Acolyte Viv", "Acolyte Izzi"], 3, pool(2, 3, [
        ("mightyena", 8), ("liepard", 8), ("murkrow", 8), ("sableye", 6), ("scrafty", 6), ("thievul", 6), ("malamar", 6), ("shiftry", 6)])))
    for who, name, team in (("aviva", "Guardian Aviva", (("blissey", 6), ("snorlax", 8), ("staraptor", 8), ("porygonz", 8), ("kangaskhan", 8))),
                            ("natan", "Guardian Natan", (("honchkrow", 8), ("weavile", 8), ("houndoom", 8), ("absol", 8), ("krookodile", 6)))):
        write_json(RES / f"npcs/mirror_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/mirror_head.json", npc(["Oracle Hannah"], 5, {"type": "simple", "pokemon": [
        "espeon level=58", "umbreon level=58", "porygonz level=60", "zoroark level=60", "ursaring level=60", "hydreigon level=62"]}))
    folk = npc(["Scholar"], 1, {"type": "simple", "pokemon": ["girafarig level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/mirror_folk.json", folk)
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("eevee", "uncommon", "15-32", 250.0), ("murkrow", "common", "15-32", 800.0), ("minccino", "common", "15-32", 800.0),
                                            ("girafarig", "common", "20-35", 600.0), ("inkay", "uncommon", "18-32", 300.0), ("absol", "rare", "36-42", 40.0))]})


LEAP = [(x, UP, 53) for x in (C - 1, C, C + 1)]


def faults(v, u, seen):
    """What the mod and the players count on."""
    wrong = []
    consoles = {k: c[0] for k, c in at.used.items() if k.startswith("lamp_")}
    for block in (LAMP, SHADE[LAMP]):
        near = {k: 0 for k in consoles}
        for x, y, z in np.argwhere(v.a == v.b(block)).tolist():
            k = min(consoles, key=lambda k: np.hypot(x - consoles[k][0], z - consoles[k][2]))
            near[k] += 1
            if np.hypot(x - consoles[k][0], z - consoles[k][2]) > 5:
                wrong.append(("a lamp far from its console", (x, y, z)))
        print(block, sorted(near.values()))
        if len(set(near.values())) != 1 or not min(near.values()):
            wrong.append(("lamps of different sizes", near))
    if len([1 for p in np.argwhere(v.a == v.b(f"light[level={DOOR},waterlogged=false]"))]) != 5 * (M - FLOOR - DOWN):
        wrong.append(("the dark gate is not whole", None))
    for t in range(-90, 996, 3):                                      # nothing stands on the stair
        x, z = pol(C, C, 5.8, t)
        x, z, y = int(round(x)), int(round(z)), int(np.ceil(rise(t))) + 1
        if not any((x, y + k, z) in seen for k in (-1, 0, 1)):
            wrong.append((f"the stair is blocked at {t} degrees by {u.get(x, y, z)}", (x, y, z)))
    for x, y, z in LEAP:                                               # a step from the lit tiles into the rift, and nothing in the way down to the pool
        fall = [v.get(x, k, 56 - 2) for k in range(DOWN + 1, UP + 2)]
        if v.get(x, y, z) != "air" or v.get(x, y + 1, z) != "air" or (x, y, z - 1) not in seen or any(b.partition("[")[0] not in ("air", "light", "water") for b in fall):
            wrong.append(("nobody can leap here", (x, y, z)))
    return wrong + [("open edge", c) for c in edges(u, seen, floors, OPEN) if tuple(c) not in LEAP]


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "birch_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    u = aired(v, SKY)
    seen, lost = walk(tall(u), START, at.used, OPEN, ("ladder",))
    lost += faults(v, u, seen)
    print("cells a player can walk:", len(seen), "| wrong:", len(lost), lost[:12] or "nothing")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
