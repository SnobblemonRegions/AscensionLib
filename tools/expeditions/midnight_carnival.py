"""The Midnight Carnival (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/midnight_carnival.py
Front (the gate) is z = 0. Local y 0 is the ground itself: OpenGround.java finds level land for it and fills what is hollow below. [--grid FILE] also saves the build for
the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, npc, pol, pool, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox, spline                                         # noqa: E402

NAME = "midnight_carnival"
SX, SY, SZ = 112, 72, 112
BX, BZ = 56, 52                                                        # the middle of the Voltorb Flip board (CarnivalVenue.AHEAD, APART)
TX, TZ, TR = 22, 52, 18                                                # the big top
CX, CZ, CR = 91, 50, 12                                                # the carousel
WX, WY, WZ, WR = 56, 37, 86, 29                                        # the Ferris wheel (CarnivalVenue.HUB_*)
START = (56, 1, 2)
GLOW, OFF, DOOR = "ochre_froglight[axis=y]", "redstone_lamp[lit=false]", 9          # DOOR: the light level of the big top's doorway (CarnivalVenue.DOOR)
RED = ["red_concrete", "red_concrete", "red_terracotta"]
WHITE = ["white_concrete", "smooth_quartz", "white_concrete"]
BLACK = ["black_concrete"]
GOLD = ["gold_block", "raw_gold_block", "gold_block"]
BALLS = {"poke": (RED, WHITE), "great": (["blue_concrete", "blue_concrete", "light_blue_concrete"], WHITE), "premier": (WHITE, WHITE), "ultra": (["black_concrete", "yellow_concrete", "black_concrete"], WHITE),
         "heal": (["pink_concrete", "pink_wool"], ["light_blue_concrete"]), "luxury": (["black_concrete", "gray_concrete"], ["black_concrete"]),
         "friend": (["lime_concrete", "green_concrete"], WHITE), "dive": (["cyan_concrete", "light_blue_concrete"], WHITE)}
at = None


def ball(v, c, r, kind, axis=(0, 0, -1), up=(0, 1, 0)):
    top, bottom = BALLS[kind]
    return v.pokeball(c, r, top, bottom, ["gold_block"] if kind == "luxury" else RED if kind == "premier" else BLACK, ["pearlescent_froglight[axis=y]"], axis=axis, up=up)


def post(v, x, z, y0, y1, name):
    for y in range(int(y0), int(y1) + 1):
        v.one(x, y, z, name)


def bulbs(v, p0, p1, sag, every=4):
    """A string of lanterns between two points, on chains."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    k = int(np.linalg.norm(p1 - p0) * 1.4)
    axis = "x" if abs(p1[0] - p0[0]) > abs(p1[2] - p0[2]) else "z"
    for i in range(k + 1):
        t = i / k
        x, y, z = p0 * (1 - t) + p1 * t - np.array([0, sag * 4 * t * (1 - t), 0])
        v.one(x, y, z, f"chain[axis={axis},waterlogged=false]")
        if i % every == 2:
            v.one(x, y - 1, z, ("lantern[hanging=true,waterlogged=false]", OFF, "lantern[hanging=true,waterlogged=false]", GLOW)[i // every % 4])


def unseen(v, x, y, z, level):
    """A light nobody sees the source of, in a cell nothing stands in."""
    if 0 <= x < SX and 0 < y < SY and 0 <= z < SZ and v.get(x, y, z) in (None, "air"):
        v.one(x, y, z, f"light[level={level},waterlogged=false]")


def ground(v):
    """Grass, the ways, and nothing above them: whatever the land has there makes room."""
    edge = np.minimum(np.minimum(v.X, SX - 1 - v.X), np.minimum(v.Z, SZ - 1 - v.Z))
    ragged = (v.noise(9, 1)[:, 0:1, :] * 4)
    ours = edge >= ragged                                              # the rim is left to the land
    v.put(ours & (v.Y == 0), "grass_block[snowy=false]")
    v.put(ours & (v.Y > 0) & (v.Y <= 14), "air")
    n = v.noise(4, 2)[:, 0:1, :]
    way = (abs(v.X - BX) <= 6 + (n - 0.5) * 2) & (v.Z <= BZ) | (v.rad(BX, BZ) <= 19 + n * 2) | (abs(v.Z - BZ) <= 4) & (v.X > 40) & (v.X < 80)
    way |= (abs(v.X - BX) <= 6) & (v.Z > BZ) & (v.Z < 78)
    for s, end in ((-1, 0), (1, SX - 1)):                              # the side ways in, and the ways round the stalls to the coaster and behind the tent
        way |= (abs(v.Z - 28) <= 2.5 + n) & ((v.X - BX) * s >= 0) & ((v.X - BX) * s <= 56)
    for s, z in ((-1, 18), (1, 18), (-1, 33), (1, 33)):                # up to the counters
        way |= ((v.X - BX) * s >= 0) & ((v.X - BX) * s <= 9) & (abs(v.Z - z) <= 4 + n)
    way |= (v.X >= 58) & (v.X <= 65) & (v.Z >= 7) & (v.Z <= 14)
    way |= (abs(v.X - 82 - (v.Z - 66) * 0.55) <= 2 + n) & (v.Z >= 60) & (v.Z <= 78)
    v.paint(way & (v.Y == 0), ["packed_mud", "packed_mud", "coarse_dirt", "packed_mud", "brown_terracotta", "packed_mud"], 3, 0.6, 2)


def board(v):
    """Five by five plates with lanes between them, a sign for every row and column. The mod shows each player what is under theirs (CarnivalVenue.plates)."""
    v.paint(v.box(BX - 13, 0, BZ - 13, BX + 13, 0, BZ + 13), ["polished_deepslate", "deepslate_tiles", "polished_deepslate"], 3, 0.5, 3)
    clue = ["red_concrete", "lime_concrete", "yellow_concrete", "light_blue_concrete", "magenta_concrete"]
    for i in range(5):
        for j in range(5):                                             # column i from the left, row j from the front; x runs to the left of somebody who walks in
            v.put(v.box(BX + (2 - i) * 4 - 1, 0, BZ + (j - 2) * 4 - 1, BX + (2 - i) * 4 + 1, 0, BZ + (j - 2) * 4 + 1), "green_concrete")
            v.one(BX + (2 - i) * 4, 0, BZ + (j - 2) * 4, "verdant_froglight[axis=y]")       # a shut plate glows
            unseen(v, BX + (2 - i) * 4, 6, BZ + (j - 2) * 4, 15)       # and an open one can be read at night
        for (x, z), rot, text in (((BX + (2 - i) * 4, BZ - 12), 8, f"COLUMN {'ABCDE'[i]}"), ((BX - 12, BZ + (i - 2) * 4), 12, f"ROW {i + 1}")):
            v.put(v.box(x - 1, 0, z - 1, x + 1, 0, z + 1), clue[i])
            v.one(x, 0, z, "sea_lantern")
            at.sign(x, 1, z, [text, "?"], rot)
    for s in (-1, 1):                                                  # a low wall on the two sides nobody has to come from
        v.put(v.box(BX + 14 * s, 1, BZ - 12, BX + 14 * s, 1, BZ + 12) & (abs(v.Z - BZ) > 4) & (v.Z % 7 != 0), "polished_deepslate_wall")
    for q in range(4):
        x, z = pol(BX, BZ, 21.5, 45 + 90 * q)
        post(v, round(x), round(z), 1, 12, "dark_oak_fence")
    pts = [pol(BX, BZ, 21.5, 45 + 90 * q) for q in range(4)]
    for q in range(4):
        (x0, z0), (x1, z1) = pts[q], pts[(q + 1) % 4]
        bulbs(v, (x0, 12, z0), (x1, 12, z1), 2)


def wheel(v):
    X, Y, Z = v.X - WX, v.Y - WY, v.Z - WZ
    r = np.hypot(X, Y)
    a = np.degrees(np.arctan2(Y, X)) % 360
    arc = np.radians(1) * r
    for dz in (-3, 3):
        plane, front = abs(Z - dz) < 0.6, abs(Z - dz - np.sign(dz)) < 0.6
        v.paint(plane & (abs(r - WR) <= 0.9), ["white_concrete", "smooth_quartz"], 4, 0.4, 5)
        v.paint(plane & (abs(r - WR * 0.62) <= 0.6), RED, 4, 0.4, 6)
        v.paint(plane & (abs(((a + 11.25) % 22.5) - 11.25) * arc <= 0.62) & (r < WR), ["white_concrete", "iron_block"], 3, 0.4, 7)
        rim = front & (abs(r - WR) <= 0.7) & (abs((a % 7.5) - 3.75) * arc <= 0.5)
        v.put(rim, GLOW)                                               # half of them still burn, so the wheel is seen from far away
        v.put(rim & (np.floor(a / 7.5) % 2 == 0), OFF)
        v.put(front & (abs(r - WR * 0.62) <= 0.6) & (abs((a % 15) - 7.5) * arc <= 0.55), OFF)
        v.put(front & (abs(((a + 11.25) % 22.5) - 11.25) * arc <= 0.62) & ((abs(r - 24) < 0.6) | (abs(r - 12.5) < 0.6)), OFF)
        v.paint(front & (r <= 7.5 * (0.62 + 0.38 * np.cos(np.radians(a * 5 - 90)))), GOLD, 3, 0.4, 8)
        v.put(front & (r <= 2.2), OFF)
    v.put((r <= 1.6) & (abs(Z) <= 6), "polished_blackstone")
    kinds = ["poke", "great", "premier", "ultra", "heal", "luxury", "friend", "dive"]
    for k in range(12):
        t = np.radians(k * 30 + 15)
        x, y = WX + WR * np.cos(t), WY + WR * np.sin(t)
        if k == 9:                                                     # this one has come down
            continue
        v.put((abs(v.X - round(x)) < 0.6) & (abs(v.Y - round(y)) < 0.6) & (abs(Z) <= 3), "iron_block")
        c = (round(x), round(y) - 4, WZ)
        ball(v, c, 3.9, kinds[k % 8])
        v.put(v.ell(c, 2.4), "air")
        for q in (-4, 0, 4):                                           # its shell is lit from outside, or it is black at night
            for h in (-3, 3):
                for w in (-1, 1):
                    unseen(v, c[0] + q, c[1] + h, round(c[2] + 5.5 * w), 14)
    for s in (-1, 1):                                                  # the frame
        for dz in (-6, 6):
            v.paint(v.tube([(WX + s * 17, 0, WZ + dz * 1.15), (WX + s * 8.5, WY / 2, WZ + dz), (WX, WY, WZ + dz)], 1.1), RED, 4, 0.4, 9)
        v.paint(v.box(min(WX + s * 9, WX + s * 8), WY - 19, WZ - 6, max(WX + s * 9, WX + s * 8), WY - 18, WZ + 6), RED, 4, 0.4, 10)
    stage = v.box(WX - 20, 1, WZ - 9, WX + 20, 2, WZ + 9) & ~v.box(WX + 13, 0, 0, WX + 20, 9, WZ - 7)
    v.paint(stage & ~v.solid(), ["spruce_planks", "stripped_spruce_wood[axis=x]"], 4, 0.5, 11)
    v.paint(v.box(WX - 20, 1, WZ - 9, WX + 12, 2, WZ - 9), RED, 4, 0.4, 12)
    for i in range(2):
        v.put(v.box(WX - 5, 1, WZ - 11 + i, WX + 5, i, WZ - 11 + i), "spruce_planks")
        v.put(v.box(WX - 5, i + 1, WZ - 11 + i, WX + 5, i + 1, WZ - 11 + i), "spruce_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]")
    v.put(v.box(WX - 5, 3, WZ - 10, WX + 5, 5, WZ - 9), "air")
    for s in (-1, 1):                                                  # lightning goes here, and not into the tents
        v.one(WX, WY + WR + 1, WZ + s * 3, "lightning_rod[facing=up,powered=false,waterlogged=false]")


def fallen_car(v):
    """The one car that came down lies beside the stage, open at the back."""
    c = (76, 2.6, 69)
    ball(v, c, 3.6, "poke", axis=(-0.6, 0.35, -0.7), up=(0.55, 0.8, 0.1))
    v.put(v.ell(c, 2.5) & (v.Y >= 1), "air")
    v.put(v.box(74, 0, 67, 78, 0, 71), "coarse_dirt")
    for x, z in ((78, 71), (79, 72), (79, 71), (78, 72), (77, 71), (78, 70), (80, 72), (79, 73), (80, 73)):
        v.put(v.box(x, 1, z, x, 2, z), "air")
    at.thing(75, 1, 68, "secret_car", "chest[facing=south,type=single,waterlogged=false]")


def big_top(v):
    tr, ta = v.rad(TX, TZ), v.ang(TX, TZ)
    stripe = (np.floor(ta / 15) % 2) == 0
    share = 1 - np.clip(tr / TR, 0, 1)
    inside = tr <= TR - 1
    roof = (tr <= TR + 1.4) & (abs(v.Y - (9 + share ** 1.55 * 22)) <= 1.0 + share * 1.6)
    v.put(inside & (v.Y > 0) & (v.Y < 9 + share ** 1.55 * 22), "air")
    wall = v.ring(TX, TZ, TR - 1, TR, 1, 9)
    door = (abs(v.Z - TZ) <= 4 - np.maximum(0, v.Y - 5) * 0.8) & (v.X > TX) & (v.Y <= 8) & (v.Y > 0)
    v.put(v.cyl(TX, TZ, TR - 1, 0, 0), "red_sandstone")
    v.paint(v.cyl(TX, TZ, TR - 1, 0, 0), ["red_sandstone", "smooth_red_sandstone", "orange_terracotta"], 3, 0.5, 20)
    v.pokeball_disc(TX, TZ, 9, 0, RED, WHITE, BLACK, [GLOW], GOLD, turn=90)
    for m in (roof, wall & ~door):
        v.put(m & stripe, "red_wool")
        v.put(m & ~stripe, "white_wool")
    v.put((tr <= TR + 1.6) & (tr > TR) & (v.Y == 8) & (np.floor(ta / 5) % 2 == 0) & ~door, "yellow_wool")
    v.put((tr <= TR + 1.6) & (tr > TR) & (v.Y == 8) & (np.floor(ta / 5) % 4 == 1) & ~door, OFF)
    for i in range(4):                                                 # the seats, open where the ring's way runs through
        v.put(v.ring(TX, TZ, 10.6 + i * 1.6, 12.3 + i * 1.6, 1, 1 + i) & (abs(v.Z - TZ) > 5) & inside, "spruce_planks" if i % 2 else "red_concrete")
    for k in range(4):
        x, z = pol(TX, TZ, 10, 45 + 90 * k)
        x, z = round(x), round(z)
        top = np.where(roof[x, :, z])[0].min()
        post(v, x, z, 1, top, "stripped_birch_log[axis=y]")
        for y in range(5, top, 5):
            v.one(x, y, z, "shroomlight")
    post(v, TX, TZ, 29, 38, "stripped_birch_log[axis=y]")
    for i in range(5):
        v.put(v.box(TX + 1 + i, 35 + (i + 1) // 2, TZ, TX + 1 + i, 38 - i // 2, TZ), "yellow_wool")
    for (x, y) in ((17, 27), (27, 27)):                                # a trapeze over the ring
        for z in (TZ - 1, TZ + 1):
            top = np.where(roof[x, :, z])[0].min()
            post(v, x, z, 13, top - 1, "chain[axis=y,waterlogged=false]")
        v.put(v.box(x, 12, TZ - 1, x, 12, TZ + 1), "stripped_birch_log[axis=z]")
    v.put(wall & door, f"light[level={DOOR},waterlogged=false]")
    v.put(v.box(39, 1, TZ - 5, 44, 8, TZ + 5) & door & ~wall & ~v.solid(), "air")
    for z in (TZ - 5, TZ + 5):                                         # two lamps beside the way in
        post(v, 41, z, 1, 3, "polished_blackstone_wall")
        v.one(41, 4, z, GLOW)
    # ---- the grand prize, on a stand between two golden Poke Balls
    v.put(v.box(5, 0, TZ - 4, 10, 0, TZ + 4) & inside, "gold_block")
    v.put(v.box(5, 0, TZ - 3, 9, 0, TZ + 3) & inside, "red_concrete")
    at.thing(7, 1, TZ, "vault", "chest[facing=east,type=single,waterlogged=false]")
    at.sign(8, 1, TZ + 2, ["GRAND PRIZE", "For whoever", "beats the", "Ringmaster"], 12)
    for s in (-1, 1):
        v.pokeball((7, 3, TZ + s * 5), 2.2, GOLD, WHITE, BLACK, [GLOW], axis=(1, 0, 0))
    for ang in range(0, 360, 30):                                      # light nobody sees the source of
        for q, h in ((21.5, 14), (14, 13), (8, 20), (7, 5), (13, 7)):
            x, z = pol(TX, TZ, q, ang)
            x, z = round(x), round(z)
            if not (abs(z - TZ) < 6 and x > 36):                       # the doorway's own lights mark it
                unseen(v, x, h, z, 13)


def pony(v, x, y, z, deg, mane):
    c, s = round(np.cos(np.radians(deg))), round(np.sin(np.radians(deg)))
    cell = lambda f, u, w=0: (x + c * f - s * w, y + u, z + s * f + c * w)
    for f in range(-2, 2):
        v.one(*cell(f, 2), "white_concrete")
        v.one(*cell(f, 3), "white_wool" if f else "red_wool")
    for f in (-2, 1):
        v.one(*cell(f, 1), "white_concrete")
    for f, u in ((2, 4), (2, 5), (3, 5)):
        v.one(*cell(f, u), "white_concrete")
    for f, u in ((1, 4), (1, 5), (1, 6), (2, 6), (-3, 3), (-3, 4), (-4, 4)):
        v.one(*cell(f, u), mane)


def carousel(v):
    r, a = v.rad(CX, CZ), v.ang(CX, CZ)
    v.paint(v.cyl(CX, CZ, CR, 1, 1), ["birch_planks", "stripped_birch_wood[axis=x]"], 3, 0.5, 14)
    v.paint(v.ring(CX, CZ, CR - 0.8, CR + 0.5, 1, 1), GOLD, 3, 0.4, 15)
    v.paint(v.cyl(CX, CZ, 3.4, 2, 12), ["smooth_quartz", "light_blue_concrete", "gold_block", "smooth_quartz"], 2, 0.5, 16)
    for y in (6, 9):
        v.put(v.ring(CX, CZ, 2.6, 3.6, y, y), GLOW if y == 6 else OFF)
    canopy = (r <= CR + 1.5) & (abs(v.Y - (12 + (1 - r / CR) * 7)) <= 1.0)
    stripe = (np.floor(a / 22.5) % 2) == 0
    v.put(canopy & stripe, "light_blue_wool")
    v.put(canopy & ~stripe, "pink_wool")
    rim = v.ring(CX, CZ, CR + 0.3, CR + 1.6, 10, 11)
    v.paint(rim, GOLD, 3, 0.4, 17)
    v.put(rim & (v.Y == 10) & (np.floor(a / 7.5) % 2 == 0), OFF)
    v.put(rim & (v.Y == 10) & (np.floor(a / 7.5) % 4 == 0), GLOW)
    ball(v, (CX, 21, CZ), 2.6, "premier")
    for k in range(8):
        x, z = (round(c) for c in pol(CX, CZ, 8.4, 45 * k + 20))
        h = 1 + (k % 2) * 2
        pony(v, x, h, z, 45 * k + 110, "orange_concrete" if k % 2 else "light_blue_concrete")
        for y in range(h + 4, 14):
            if v.get(x, y, z) in (None, "air"):
                v.one(x, y, z, "end_rod[facing=up]")
    v.put(v.cyl(CX, CZ, 2.2, 2, 4), "air")                             # the organ inside its column, with a way in at the back
    v.put(v.box(CX + 2, 2, CZ, CX + 4, 3, CZ), "air")
    v.one(CX, 5, CZ, "shroomlight")
    v.one(CX - 1, 2, CZ + 1, "note_block[instrument=harp,note=0,powered=false]")
    v.one(CX - 1, 2, CZ - 1, "note_block[instrument=harp,note=0,powered=false]")
    at.thing(CX - 1, 2, CZ, "secret_carousel", "chest[facing=east,type=single,waterlogged=false]")
    for ang in range(0, 360, 30):
        for q, h in ((15, 4), (13, 18), (7, 22), (6, 8)):
            x, z = (round(c) for c in pol(CX, CZ, q, ang))
            unseen(v, x, h, z, 13)


def stall(v, x, z, colour, side):
    """A game stall 9 wide and 6 deep, open towards side (+1 or -1 in x). Its shelf stays empty for what the stall offers."""
    v.put(v.box(x - 3, 0, z - 4, x + 3, 0, z + 4), "spruce_planks")
    v.put(v.box(x - 3, 1, z - 4, x + 3, 7, z + 4), "air")
    for sx in (-3, 3):
        for sz in (-4, 4):
            post(v, x + sx, z + sz, 1, 5, "stripped_spruce_log[axis=y]")
    back = x - 3 * side
    v.put(v.box(back, 1, z - 4, back, 5, z + 4), "spruce_planks")
    v.put(v.box(x + 3 * side, 1, z - 3, x + 3 * side, 1, z + 1), colour)
    for i in range(5):                                                 # the striped roof falls to the front
        m = (abs(v.X - (back + side * (i * 1.6))) <= 0.9) & (v.Y == 8 - i // 2) & (abs(v.Z - z) <= 5)
        v.put(m & (v.Z % 4 < 2), colour)
        v.put(m & (v.Z % 4 >= 2), "white_wool")
    v.put((v.X == x + side * 5) & (v.Y == 5) & (abs(v.Z - z) <= 5) & (v.Z % 2 == 0), colour)
    for dx, dz in ((0, 0), (2, -3), (2, 3)):
        y = np.where(v.a[x + side * dx, :10, z + dz] >= 0)[0]
        y = [k for k in y if v.get(x + side * dx, k, z + dz).endswith("_wool")]
        v.one(x + side * dx, min(y) - 1, z + dz, "lantern[hanging=true,waterlogged=false]")


def stalls(v):
    R, L = BX - 12, BX + 12
    stall(v, R, 18, "yellow_wool", 1)
    stall(v, L, 18, "lime_wool", -1)
    stall(v, R, 34 - 1, "blue_wool", 1)
    stall(v, L, 34 - 1, "magenta_wool", -1)
    for i, kind in enumerate(("red", "blue", "yellow", "lime")):       # Milo: balls to throw at
        z = 15 + i * 2
        v.one(R - 2, 2, z, "white_concrete")
        v.one(R - 2, 3, z, "black_concrete")
        v.one(R - 2, 4, z, kind + "_concrete")
        v.one(R - 2, 1, z, "spruce_planks")
    for i, z in enumerate((15, 17, 19, 21)):                           # Roxy: Diglett to whack
        v.put(v.box(L + 1, 1, z, L + 2, 1, z), "coarse_dirt")
        if i != 2:                                                     # one has ducked
            v.one(L + 1, 2, z, "brown_terracotta")
        if i == 0:
            v.one(L + 1, 3, z, "brown_terracotta")
    for z in range(30, 37):                                            # Trixie: a pond of Magikarp
        v.one(R - 2, 1, z, "blue_stained_glass")
        v.one(R - 1, 1, z, "blue_stained_glass" if z in (30, 36) else "water[level=0]")
        v.one(R, 1, z, "blue_stained_glass")
    for z in (31, 33, 35):
        v.one(R - 1, 2, z, "orange_concrete" if z != 33 else "gold_block")
        v.one(R - 1, 3, z, "light_weighted_pressure_plate[power=0]")   # its crown
    for i, z in enumerate((30, 32, 34, 36)):                           # the sweets, whose keeper has gone home
        v.one(L + 2, 1, z, "spruce_planks")
        v.one(L + 2, 2, z, ("pink_concrete", "white_concrete", "magenta_concrete", "light_blue_concrete")[i])
        v.one(L + 2, 3, z, "red_concrete" if i % 2 else "white_wool")
    at.sign(L - 4, 1, 35, ["BACK SOON", "Help yourself", "to nothing"], 4)
    at.thing(L + 1, 1, 31, "supply", "barrel[facing=up,open=false]")
    at.sign(R + 4, 1, 20, ["BALL TOSS", "Keeper Milo"], 12)
    at.sign(L - 4, 1, 20, ["DIGLETT WHACK", "Keeper Roxy"], 4)
    at.sign(R + 4, 1, 35, ["KARP POND", "Keeper Trixie"], 12)
    for x, z, level in ((R + 4, 18, 2), (L - 4, 18, 4), (R + 4, 33, 6)):
        at.trainer(x, 1, z, level)


def gate(v):
    for s in (-1, 1):
        v.paint(v.box(BX + s * 9 - 2, 0, 5, BX + s * 9 + 2, 15, 9), ["purple_concrete", "magenta_concrete", "purple_concrete"], 4, 0.4, 18)
        for y in range(2, 15, 2):
            for q in (-2, 2):
                v.one(BX + s * 9 + q, y, 4, GLOW if (y // 2 + q // 2) % 2 else OFF)
        c = (BX + s * 9, 20.5, 7)                                      # a Voltorb: red over white, no band, and a scowl
        m = v.ell(c, 5.2)
        v.put(m & (v.Y > c[1] - 1), "red_concrete")
        v.put(m & (v.Y <= c[1] - 1), "white_concrete")
        face = m & ~v.sh(m, dz=1) & (v.Z < c[2] - 2)
        for e in (-1, 1):
            u = (v.X - c[0]) * e
            eye = face & (u >= 1) & (u <= 3.2) & (v.Y >= c[1]) & (v.Y <= c[1] + 0.2 + u * 0.7)
            v.put(eye, "white_concrete")
            v.put(eye & (u <= 1.2) & (v.Y <= c[1] + 0.1), "black_concrete")
        for q in (-3, 3):
            for h in (17, 23):
                v.one(c[0] + q, h, 0, "light[level=14,waterlogged=false]")
    q = np.hypot(v.X - BX, (v.Y - 9) * 0.95)
    aa = np.degrees(np.arctan2(v.Y - 9, v.X - BX))
    arch = (abs(q - 10.5) <= 1.9) & (v.Y >= 12) & (v.Z >= 6) & (v.Z <= 8) & ~v.solid()
    v.put(arch & (np.floor(aa / 15) % 2 == 0), "yellow_concrete")
    v.put(arch & (np.floor(aa / 15) % 2 != 0), "red_concrete")
    ring = (abs(q - 12.4) <= 0.6) & (v.Y >= 12) & (v.Z == 5)
    v.put(ring & (np.floor(aa / 5) % 2 == 0), "shroomlight")
    v.put(ring & (np.floor(aa / 5) % 4 == 1), OFF)
    for dx in (-6, 0, 6):
        for h in (15, 21):
            v.one(BX + dx, h, 3, "light[level=14,waterlogged=false]")
    for z, to in ((9, 24), (24, 37), (37, None)):                      # the first ones hang between the pillars
        for s in (-1, 1) if z > 9 else ():
            post(v, BX + s * 7, z, 1, 10, "dark_oak_fence")
        bulbs(v, (BX - 7, 10, z), (BX + 7, 10, z), 1.6, 5)
        for s in (-1, 1) if to else ():
            bulbs(v, (BX + s * 7, 10, z + (z == 9)), (BX + s * 7, 10, to), 1.2)


TRACK = [(95, 0, 70), (100, 3, 76), (105, 10, 88), (101, 18, 100), (88, 26, 105), (72, 33, 105), (56, 37, 105), (42, 33, 105), (28, 24, 105), (14, 14, 101), (7, 6, 90), (6, 1, 79), (8, 0, 74)]


def coaster(v):
    """The coaster behind the wheel. Its bed can be walked, between rails a block high; the train has stopped at the top."""
    p, _ = spline([(x, y, z) for x, y, z in TRACK], 1.0, samples=40)
    best = {}
    for x, y, z in p:
        for ix in range(int(x) - 3, int(x) + 4):
            for iz in range(int(z) - 3, int(z) + 4):
                d = np.hypot(ix - x, iz - z)
                if d < best.get((ix, iz), (9, 0))[0]:
                    best[ix, iz] = (d, y)
    bed = {}
    for (x, z), (d, y) in best.items():
        if d <= 2.1 and 0 <= x < SX and 0 <= z < SZ:
            h = int(round(y))
            bed[x, z] = (d, h)
            if h < 1:
                v.one(x, 0, z, "spruce_planks")
                continue
            v.one(x, h, z, "red_concrete" if d > 1.05 else "spruce_planks" if (x + z) % 2 else "white_concrete")
            if d > 1.05:
                v.one(x, h + 1, z, "red_concrete")
            for up in range(1 + (d > 1.05), 4):
                v.one(x, h + up, z, "air")
    for i in range(0, len(p), 26):                                     # the posts, and a lamp under the bed at each
        x, y, z = p[i]
        d = p[min(i + 1, len(p) - 1)] - p[max(i - 1, 0)]
        n = np.hypot(d[0], d[2])
        if y < 3:
            continue
        for s in (-1.6, 1.6):
            px, pz = round(x - d[2] / n * s), round(z + d[0] / n * s)
            if 0 <= px < SX and 0 <= pz < SZ and (px, pz) in bed:
                post(v, px, pz, 0, bed[px, pz][1] - 1, "stripped_birch_log[axis=y]")
        v.one(x, round(y) - 1, z, OFF if i % 52 else GLOW)
    top = 105
    for i, colour in enumerate(("yellow", "blue", "red")):             # the train, along x at the crest: its middle stays open to walk through
        x0 = 59 - i * 6
        y = bed[x0, top][1]
        for x in range(x0 - 2, x0 + 3):
            low = bed[x, top][1]
            for z in (top - 2, top + 2):
                v.put(v.box(x, low + 1, z, x, y + 2, z), colour + "_concrete")
            v.put(v.box(x, low + 1, top - 1, x, low + 3, top + 1), "air")
        for z in (top - 1, top + 1):
            v.one(x0, bed[x0, top][1] + 1, z, "spruce_slab[type=bottom,waterlogged=false]")
    last = 59 - 12
    at.thing(last - 1, bed[last - 1, top][1] + 1, top, "secret_coaster", "chest[facing=east,type=single,waterlogged=false]")
    # ---- the station
    v.put(v.box(91, 1, 68, 91, 3, 68), "dark_oak_fence")
    at.sign(93, 1, 67, ["THE GYARADOS", "OUT OF ORDER", "", "No refunds"], 8)


def tree(v, x, z, h, r, seed):
    for y in range(1, h + 1):
        v.one(x, y, z, "dark_oak_log[axis=y]")
    crown = (v.ell((x, h + 0.6, z), (r, r * 0.72, r))) & (v.rand(v.ell((x, h + 0.6, z), (r, r * 0.72, r)), 0.86, seed)) & ~v.solid() & (v.Y > 3)
    v.put(crown, "dark_oak_leaves[distance=7,persistent=true,waterlogged=false]")


def edges_of_the_fair(v):
    """A picket fence with three ways in, some trees along it, and what lies about."""
    open_at = lambda x, z: abs(x - BX) <= 7 and z < 20 or abs(z - 28) <= 3
    line = [(x, z) for x in range(6, 106) for z in (6, 108)] + [(x, z) for x in (5, 106) for z in range(6, 109)]
    for x, z in line:
        if not open_at(x, z) and v.get(x, 0, z) and v.get(x, 1, z) == "air" and "grass" in v.get(x, 0, z):
            v.one(x, 1, z, "spruce_fence")
            if (x + z) % 9 == 0:
                v.one(x, 2, z, "lantern[hanging=false,waterlogged=false]")
    r = np.random.default_rng(9)
    placed = []
    for i in range(500):
        x, z = int(r.integers(7, SX - 7)), int(r.integers(9, SZ - 7))
        if min(x, SX - 1 - x) > 13 and z > 14 and z < 96 or abs(x - BX) < 18 or abs(z - 28) < 8 or any(np.hypot(x - a, z - b) < 8 for a, b in placed) or len(placed) >= 9:
            continue
        near = v.a[max(0, x - 4):x + 5, 1:13, max(0, z - 4):z + 5]
        if (near[near >= 0] != v.b("air")).any() or "grass" not in (v.get(x, 0, z) or ""):
            continue
        tree(v, x, z, int(r.integers(6, 9)), r.uniform(3.0, 4.0), i)
        placed.append((x, z))
    lawn = v.sh((v.a == v.b("grass_block[snowy=false]")), dy=1) & (v.a == v.b("air")) & (v.Y == 1)
    for name, share, seed in (("short_grass", 0.10, 1), ("fern", 0.02, 2), ("poppy", 0.012, 3), ("allium", 0.012, 4)):
        v.put(v.rand(lawn, share, seed) & (v.a == v.b("air")), name)
    print(len(placed), "trees")


def things(v):
    # ---- Penny's booth, just inside the gate on the left
    v.put(v.box(60, 0, 10, 64, 0, 13), "spruce_planks")
    v.put(v.box(60, 1, 10, 64, 1, 10), "purple_concrete")
    for x in (60, 64):
        post(v, x, 10, 1, 4, "stripped_spruce_log[axis=y]")
        post(v, x, 13, 1, 4, "stripped_spruce_log[axis=y]")
    for x in range(59, 66):
        v.put(v.box(x, 5, 9, x, 5, 14), "purple_wool" if x % 2 else "white_wool")
    v.one(62, 4, 11, "lantern[hanging=true,waterlogged=false]")
    at.console(61, 1, 10, "folk_penny", "north", ["TICKETS", "Penny", "", "Right-click"])
    at.trainer(63, 1, 12, 7)
    at.console(BX - 4, 1, 11, "briefing", "north", ["MIDNIGHT", "CARNIVAL", "", "Right-click"])
    for x, facing in ((9, "west"), (102, "east")):                     # and at both side ways in
        at.console(x, 1, 26, "briefing", facing, ["MIDNIGHT", "CARNIVAL", "", "Right-click"])
    at.console(BX, 1, BZ - 14, "rules", "north", ["VOLTORB FLIP", "The rules", "", "Right-click"])
    # ---- the chests on the way
    for x, y, z in ((R_BACK, 1, 20), (50, 3, 82), (101, 2, 56), (24, 1, 73), (87, 1, 71)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")
    # ---- the clowns, and the Ringmaster
    for x, y, z, level in ((56, 1, 26, 5), (45, 1, 70, 1), (56, 1, 73, 5), (74, 1, 52, 1), (90, 1, 66, 1), (98, 1, 30, 5), (13, 1, 30, 1), (TX - 7, 1, TZ, 3)):
        at.trainer(x, y, z, level)


R_BACK = BX - 12 - 5


def settle(v):
    """Grass lives only under the open air; the game would turn the rest into dirt block by block."""
    thin = ("air", "light", "short_grass", "fern", "poppy", "allium", "spruce_fence", "dark_oak_fence", "spruce_sign", "lantern", "polished_deepslate_wall", "dark_oak_log")
    open_above = np.array([p.partition("[")[0] in thin for p in v.pal] + [True])[v.a]
    v.put((v.a == v.b("grass_block[snowy=false]")) & ~v.sh(open_above, dy=-1), "dirt")


def build():
    global at
    v = Vox(SX, SY, SZ, 32)
    at = Place(NAME, v, sign_wood="spruce", sign_color="yellow", lamp="sea_lantern")
    ground(v)
    board(v)
    wheel(v)
    big_top(v)
    carousel(v)
    coaster(v)
    stalls(v)
    gate(v)
    fallen_car(v)
    things(v)
    edges_of_the_fair(v)
    settle(v)
    v.connect("dark_oak_fence", "spruce_fence")
    return v


OPEN = ("air", "light", "spruce_sign", "short_grass", "fern", "poppy", "allium")


def whole(v):
    """For walking: the rim that is left to the land is level ground, and nobody climbs a fence."""
    w = tall(v)
    w.a[(w.a < 0) & (v.Y == 0)] = w.b("grass_block[snowy=false]")
    return w


def faults(v, seen):
    """What the mod and the players count on."""
    wrong = []
    for i in range(5):                                                 # every plate whole, bare and within reach
        for j in range(5):
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    x, z = BX + (2 - i) * 4 + dx, BZ + (j - 2) * 4 + dz
                    if v.get(x, 0, z) != ("green_concrete" if dx or dz else "verdant_froglight[axis=y]") or (x, 1, z) not in seen:
                        wrong.append(("a plate nobody can use", (x, 0, z)))
    if (v.a[:, 0] == v.b("green_concrete")).sum() != 200:
        wrong.append(("green concrete beside the board", None))
    doors = np.argwhere(v.a == v.b(f"light[level={DOOR},waterlogged=false]"))
    if len(doors) < 60 or np.abs(doors[:, 0] - 39).max() > 5 or np.abs(doors[:, 2] - TZ).max() > 5 or doors[:, 1].max() > 9:
        wrong.append(("the big top's doorway", (len(doors), doors.min(0).tolist(), doors.max(0).tolist())))
    lamps = int((v.a == v.b(OFF)).sum())
    if not 200 < lamps < 3500:
        wrong.append(("lamps", lamps))
    shut = whole(v)                                                    # with the door shut nobody gets into the tent
    shut.a[tuple(doors.T)] = shut.b("barrier")
    outside, _ = walk(shut, START, {}, OPEN, ("ladder",), sky=0)
    if any((x, 1, z) in outside for x, z in ((TX, TZ), (TX - 7, TZ))):
        wrong.append(("a way into the shut tent", None))
    print(lamps, "lamps,", len(doors), "cells of doorway")
    return wrong


def data():
    tables(NAME, at.used)
    structure(NAME, ["#c:is_plains", "#minecraft:is_savanna", "minecraft:forest", "minecraft:flower_forest", "minecraft:birch_forest"], 0, project_start_to_heightmap="WORLD_SURFACE_WG", terrain_adaptation="beard_box", max_distance_from_center=116)
    path = RES / "worldgen/structure_set/overworld_expeditions.json"   # the set every overworld expedition shares
    shared = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"structures": []}
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    shared["placement"] = {"type": "minecraft:random_spread", "spacing": 128, "separation": 48, "salt": 1207717}
    write_json(path, shared)
    write_json(RES / "npcs/fair_clown.json", npc(["Clown Bobo", "Clown Jingles", "Clown Pogo", "Clown Zazu", "Clown Tumble", "Clown Fizz", "Clown Wobble"], 3, pool(2, 3, [
        ("mrmime", 8), ("electrode", 8), ("drifblim", 8), ("ludicolo", 6), ("jynx", 6), ("wobbuffet", 4), ("togedemaru", 6), ("grafaiai", 5)])))
    for who, name, team in (("milo", "Keeper Milo", (("cinccino", 8), ("ambipom", 8), ("electrode", 8), ("passimian", 8), ("blastoise", 6))),
                            ("roxy", "Keeper Roxy", (("dugtrio", 10), ("excadrill", 8), ("diggersby", 8), ("mudsdale", 8), ("krookodile", 5))),
                            ("trixie", "Keeper Trixie", (("gyarados", 10), ("seaking", 8), ("whiscash", 8), ("lanturn", 8), ("milotic", 5)))):
        write_json(RES / f"npcs/fair_{who}.json", npc([name], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/fair_head.json", npc(["Ringmaster Barnaby"], 5, {"type": "simple", "pokemon": [
        "electrode level=58", "rapidash level=58", "mrrime level=60", "delphox level=60", "pyroar level=60", "chandelure level=62"]}))
    folk = npc(["Ticket Seller"], 1, {"type": "simple", "pokemon": ["pachirisu level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/fair_folk.json", folk)
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("voltorb", "common", "12-28", 800.0), ("ponyta", "common", "12-28", 700.0), ("drifloon", "common", "12-28", 700.0),
                                            ("mimejr", "uncommon", "12-25", 300.0), ("togedemaru", "uncommon", "18-30", 250.0), ("rotom", "rare", "28-38", 40.0))]})


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith("spruce_sign") else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    seen, lost = walk(whole(v), START, at.used, OPEN, ("ladder",), sky=0)
    lost += faults(v, seen)
    print("cells a player can walk:", len(seen), "| wrong:", len(lost), lost[:12] or "nothing")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 0, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
