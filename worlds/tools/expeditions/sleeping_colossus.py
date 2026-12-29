"""The Sleeping Colossus (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/sleeping_colossus.py
Front (the giant's feet) is z = 0. It is built with the ground at y LOW, and everything below that is cut off at the end: local y 0 of the templates is the ground
(OpenGround.java). [--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, fences, hidden, npc, pol, pool, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "sleeping_colossus"
SX, SY, SZ = 112, 112, 112
LOW = 12                                                               # the ground
CX, BZ = 56, 15                                                        # the middle of the picture on the ground
APART = 4                                                              # its stones are 3 by 3 and this far apart (ColossusVenue)
WALL = 29                                                              # the front of the wall that shows it upright
LEDGE, SHOULDER = 66, 70                                               # the floors round its neck and on its shoulders
HEART = (56, 48, 72)
DOOR = 9                                                               # the light level that marks the seal's doorway (ColossusVenue)
START = (56, LOW + 1, 3)
BODY = ["smooth_stone", "polished_andesite", "smooth_stone", "stone_bricks", "polished_andesite", "smooth_stone", "cracked_stone_bricks"]
LIMB = ["polished_andesite", "stone_bricks", "polished_andesite", "smooth_stone", "stone_bricks", "polished_andesite"]
DARK = ["deepslate_bricks", "polished_deepslate", "deepslate_tiles", "cracked_deepslate_bricks"]
BRASS = ["waxed_oxidized_cut_copper", "waxed_weathered_cut_copper", "waxed_oxidized_cut_copper"]
GOLD = ["gold_block", "raw_gold_block", "gold_block"]
ROCK = ["stone", "andesite", "cobblestone", "stone", "mossy_cobblestone"]
STEP = ["stone_bricks", "mossy_stone_bricks", "stone_bricks", "polished_andesite"]
ASLEEP = "waxed_oxidized_copper_bulb[lit=false,powered=false]"          # what lights up when it wakes: nothing else may use it (ColossusVenue)
LANTERN = "lantern[hanging=false,waterlogged=false]"
SOUL = "soul_lantern[hanging=false,waterlogged=false]"
GRASS = "grass_block[snowy=false]"
OPEN = ("air", "light", "spruce_sign", "short_grass", "fern", "oxeye_daisy", "azure_bluet", "dandelion", "vine")
at = None
giant = None
floors = None                                                          # where people are meant to walk high up: these edges get a fence


def part(v, m, pal, seed, scale=5):
    v.paint(m, pal, scale, 0.45, seed)
    giant[m] = True


def limb(v, a, b, r0, r1, pal, seed, bands=()):
    """A tapering cylinder with seams and bands across it."""
    a, b = np.array(a, float), np.array(b, float)
    d = b - a
    length = np.linalg.norm(d)
    d /= length
    P = [v.X - a[0], v.Y - a[1], v.Z - a[2]]
    t = P[0] * d[0] + P[1] * d[1] + P[2] * d[2]
    q = np.sqrt(np.maximum(P[0] ** 2 + P[1] ** 2 + P[2] ** 2 - t ** 2, 0))
    R = r0 + (r1 - r0) * np.clip(t / length, 0, 1)
    m = (t >= 0) & (t <= length) & (q <= R)
    part(v, m, pal, seed)
    v.paint(m & (q > R - 1.2) & (np.floor(t) % 7 == 3), DARK, 4, 0.4, seed + 1)
    for f in bands:
        part(v, (abs(t - length * f) <= 1.6) & (q <= R + 1.3), BRASS, seed + 2)


def trail(v, points, wide, pal, seed, clear=5, deep=3, fence=True, slab="stone_brick_slab"):
    """A way through these points: half a block at a time, solid under foot, clear above. (x, floor block, z)."""
    P = np.array(points, float)
    for (x0, y0, z0), (x1, y1, z1) in zip(P, P[1:]):
        n = int(max(abs(x1 - x0), abs(z1 - z0), 2 * abs(y1 - y0)) * 2) + 1
        for t in np.linspace(0, 1, n):
            x, z, top = x0 + (x1 - x0) * t, z0 + (z1 - z0) * t, round((y0 + (y1 - y0) * t) * 2) / 2
            y = int(np.ceil(top))
            for i in range(int(x - wide) - 1, int(x + wide) + 2):
                for k in range(int(z - wide) - 1, int(z + wide) + 2):
                    if np.hypot(i - x, k - z) > wide or not (0 <= i < SX and 0 <= k < SZ):
                        continue
                    for h in range(y + 1, y + clear + 1):
                        v.one(i, h, k, "air")
                        giant[i, h, k] = floors[i, h, k] = False
                    for h in range(y, y - deep, -1):
                        if h == y or v.a[i, h, k] < 0 or v.get(i, h, k) == "air":
                            v.one(i, h, k, pal[(i * 7 + k * 5 + h * 3 + seed) % len(pal)])
                    if top != y:
                        v.one(i, y, k, f"{slab}[type=bottom,waterlogged=false]")
                    floors[i, y + 1, k] = fence


def land(v):
    """The meadow and the hill at its back. The rim is left to the land."""
    edge = np.minimum(np.minimum(v.X, SX - 1 - v.X), np.minimum(v.Z, SZ - 1 - v.Z))
    ours = edge >= v.noise(9, 1)[:, 0:1, :] * 4
    v.put(ours & (v.Y > LOW) & (v.Y <= LOW + 15), "air")
    hill = np.exp(-(((v.X - 56) / 42) ** 2 + ((v.Z - 91) / 19) ** 2)) * 42 * np.clip((edge - 1) / 15, 0, 1)
    H = LOW + np.where(hill > 1.5, hill + v.noise(7, 2, 2)[:, 0:1, :] * 3 - 1.5, 0)
    ground = ours & (v.Y <= H) & (v.Y >= LOW)
    v.paint(ground, ["stone", "stone", "andesite", "stone", "tuff"], 7, 0.4, 1)
    v.put(ground & (v.Y > H - 3), "dirt")
    v.put(v.top(ground), GRASS)
    v.paint(v.top(ground) & (v.noise(6, 3) > 0.74), ["moss_block", "podzol[snowy=false]", "coarse_dirt", "moss_block"], 4, 0.5, 2)
    v.paint(v.skin(ground) & ~v.top(ground) & (v.Y > LOW + 5) & (v.noise(5, 4) > 0.2), ROCK, 4, 0.5, 3)
    return ground


def torso_shape(v):
    tilt = (v.Y - 20) * 0.16
    prof = np.interp(v.Y, [12, 18, 26, 40, 54, 64, 70, 73], [15, 17, 17.5, 22, 25.5, 24, 17, 10])
    return np.sqrt((v.X - CX) ** 2 + ((v.Z - 66 - tilt) * 1.32) ** 2), prof


def torso(v):
    q, prof = torso_shape(v)
    m = (q <= prof) & (v.Y >= LOW) & (v.Y <= 73)
    part(v, m, BODY, 10)
    skin = m & (q > prof - 1.6)
    ang = np.degrees(np.arctan2(v.X - CX, -(v.Z - 66 - (v.Y - 20) * 0.16)))
    v.paint(skin & (abs((ang + 180) % 30 - 15) < 1.1), DARK, 4, 0.4, 11)
    v.paint(skin & ((v.Y == 34) | (v.Y == 48)), DARK, 4, 0.4, 12)
    part(v, (q <= prof + 1.5) & (v.Y >= 24) & (v.Y <= 27), BRASS, 13)
    part(v, (q <= prof + 1.3) & (v.Y >= 64) & (v.Y <= LEDGE), BRASS, 14)
    # ---- the seal in its chest: a Poke Ball gate, split by a crack
    cy, r = 48, np.hypot(v.X - CX, v.Y - 48)
    front = v.Z < 68
    part(v, front & (r <= 12.5) & (q > prof - 3) & (q <= prof + 1.2) & (v.Y < 63), DARK, 15)
    disc = front & (r <= 10.6) & (q > prof - 3) & (q <= prof + 1.9)
    part(v, disc & (v.Y > cy), ["red_terracotta", "red_concrete", "red_terracotta", "red_nether_bricks"], 16, 4)
    part(v, disc & (v.Y <= cy), ["calcite", "smooth_quartz", "diorite", "calcite"], 17, 4)
    v.paint(disc & (abs(v.Y - cy) <= 1.2), DARK, 3, 0.4, 18)
    v.paint(disc & (r <= 4.4), DARK, 3, 0.4, 19)
    v.put(disc & (r <= 2.9), ASLEEP)
    crack = abs((v.X - CX) - np.interp(v.Y, [36, 41, 44, 48, 52, 55, 60, 66], [-7, -3.5, -5, -0.5, 2.6, 1.2, 6, 9])) <= 0.9
    v.put(front & crack & (r <= 17) & (q > prof - 2) & (q <= prof + 2.2) & v.solid() & (r > 2.9), ASLEEP)
    part(v, front & (abs(r - 12) <= 1.0) & (q > prof - 3) & (q <= prof + 2.2), BRASS, 20)
    # ---- a ledge round its neck
    v.put((v.Y > LEDGE) & (v.Y <= 73) & (q > 12) & (q <= prof + 2), "air")
    giant[(v.Y > LEDGE) & (v.Y <= 73) & (q > 12) & (q <= prof + 2)] = False
    ledge = (v.Y == LEDGE) & (q > 12) & (q <= np.interp(LEDGE, [64, 70], [24, 17]) + 1.3)
    v.paint(ledge & (q <= 20.5), STEP, 4, 0.5, 21)
    floors[v.sh(ledge, dy=1)] = True


def head(v):
    hx, hy, hz = CX, 79, 70
    d = np.sqrt(((v.X - hx) / 11.5) ** 2 + ((v.Y - hy) / 10.5) ** 2 + ((v.Z - hz) / 11) ** 2)
    part(v, (d <= 1) & (v.Y >= 70), BODY, 30)
    part(v, (d <= 1.1) & (d > 0.5) & (abs(v.X - hx) <= 1.6) & (v.Y >= 80), BRASS, 31)
    part(v, (d <= 1.12) & (abs(v.Y - 74) <= 1.5), DARK, 32)
    visor = (d <= 1.0) & (d > 0.78) & (v.Z < hz - 3) & (abs(v.X - hx) <= 8.5) & (v.Y >= 76) & (v.Y <= 80)
    v.paint(visor, ["black_concrete", "polished_blackstone"], 3, 0.4, 33)
    for s in (-1, 1):
        v.put(visor & (abs(v.X - hx - s * 4.5) <= 1.7) & (v.Y >= 77) & (v.Y <= 78), ASLEEP)
        fin = (abs(v.X - hx - s * (11 + (v.Y - 78) * 0.35)) <= 1.4) & (v.Y >= 76) & (v.Y <= 90) & (abs(v.Z - hz) <= 5.5 - (v.Y - 76) * 0.33)
        part(v, fin, BRASS, 34)


def shoulders(v):
    for s in (-1, 1):
        c = (CX + s * 31, 60, 72)
        part(v, v.ell(c, (12.5, 11.5, 12)) & (v.Y <= SHOULDER), BODY, 36 + s)
        part(v, v.ell(c, (13.4, 12.4, 12.9)) & (abs(v.Y - 57) <= 1.6), BRASS, 38)
        top = v.cyl(c[0], c[2], 7.4, SHOULDER, SHOULDER)
        v.paint(top, STEP, 4, 0.5, 39)
        part(v, top, STEP, 39)
        floors[v.sh(top, dy=1)] = True
        for a in (30, 90, 150, 330) if s > 0 else (30, 90, 150, 210):  # studs at the back, clear of the ways on and off
            x, z = pol(c[0], c[2], 7.6, a)
            part(v, v.ell((x, SHOULDER + 1, z), (1.6, 3.4, 1.6)) & (v.Y > SHOULDER - 2), DARK, 39)


def arms(v):
    """The left one (west) hangs down to the ground, its hand open; the right one rests on the raised knee."""
    limb(v, (25, 56, 70), (14, 35, 60), 7.5, 7, LIMB, 40)
    part(v, v.ell((14, 34, 59), (8.5, 8.5, 8.5)) & (v.Y <= 42), BODY, 43)
    limb(v, (14, 33, 57), (14, 17, 32), 8.2, 9.6, LIMB, 44, (0.2, 0.62, 0.92))
    limb(v, (87, 56, 70), (98, 44, 56), 7.5, 7, LIMB, 50)
    part(v, v.ell((98, 43, 55), (8.5, 9.5, 8.5)) & (v.Y <= 51), BODY, 53)
    limb(v, (98, 42, 53), (87, 45, 31), 8, 9.4, LIMB, 54, (0.25, 0.65, 0.93))
    # ---- the open hand: a palm like a terrace, four fingers and a thumb. One finger has broken off and makes the steps up
    palm = v.box(4, 12, 14, 24, 19, 31) & (np.hypot(np.maximum(abs(v.X - 14) - 6, 0), np.maximum(abs(v.Z - 23) - 5, 0)) <= 4)
    part(v, palm, LIMB, 60)
    v.put(palm & (v.Y == 19) & (v.noise(4, 60) > 0.45), "moss_block")
    for i in (0, 2, 3):
        x = 6.5 + i * 5
        for z0, z1, y in ((9, 15, 16), (4, 9, 18), (2, 5, 21)):
            part(v, v.box(x - 1.7, max(LOW, y - 3), z0, x + 1.7, y + 1, z1 - 1), LIMB, 61 + i)
        v.paint(v.box(x - 1.7, 13, 9, x + 1.7, 20, 9), DARK, 3, 0.4, 66)
    part(v, v.tube([(24, 17, 26), (28, 19, 21), (28, 22, 15)], [2.6, 1.9]), LIMB, 67)


def legs(v):
    """The left one lies stretched out, the right knee is drawn up. The court is between them."""
    limb(v, (72, 22, 60), (84, 38, 34), 11, 9, LIMB, 70, (0.3,))
    part(v, v.ell((84, 38, 33), (10, 10, 10)), BODY, 73)
    limb(v, (84, 36, 32), (82, 14, 24), 9.5, 11, LIMB, 74, (0.35, 0.8))
    part(v, v.box(72, LOW, 7, 93, 17, 30) & (v.Y <= 17 - np.maximum(0, 14 - v.Z) * 0.55), LIMB, 78)
    v.paint(v.box(72, 16, 7, 93, 17, 24) & giant & (v.Z % 5 == 0), DARK, 3, 0.4, 79)
    limb(v, (43, 20, 58), (34, 15, 27), 10.5, 9, LIMB, 80, (0.35, 0.8))
    part(v, v.ell((38, 18, 41), (10.8, 9, 6)), BODY, 83)
    part(v, v.box(26, LOW, 20, 42, 26, 27) & (np.hypot(np.maximum(abs(v.X - 34) - 4, 0), np.maximum(v.Y - 22, 0)) <= 4), LIMB, 84)      # its foot
    v.paint(v.box(26, 23, 20, 42, 23, 20) & giant, DARK, 3, 0.4, 85)
    # ---- the hand on the knee, its fingers hanging over it
    part(v, v.box(76, 46, 26, 95, 51, 41) & (np.hypot(np.maximum(abs(v.X - 85.5) - 6, 0), np.maximum(abs(v.Z - 33) - 4, 0)) <= 4), LIMB, 86)
    for i in range(4):
        x = 78 + i * 5
        part(v, v.box(x - 1.7, 47, 21, x + 1.7, 50, 27) | v.box(x - 1.7, 40, 20, x + 1.7, 48, 23), LIMB, 87 + i)


def chest(v):
    """The hollow behind the seal, with the heart."""
    x, y, z = HEART
    hollow = v.ell((x, 47, 71), (16, 14, 13.4)) & (v.Y > 38)
    q, prof = torso_shape(v)
    v.paint(v.ell((x, 47, 71), (17.6, 15.6, 15)) & giant & (q < prof - 2.2) & (v.Z > 57), DARK, 4, 0.5, 22)
    v.put(hollow, "air")
    v.put(v.grow(hollow) & ~hollow & giant & (v.Z > 60) & ((v.Y == 46) | (v.Y == 54) & (v.X % 3 != 0)), ASLEEP)             # two bands that light the room once it is awake
    v.paint(v.ell((x, 47, 71), (17, 14, 14.4)) & (v.Y == 38), ["polished_deepslate", "deepslate_tiles", "chiseled_deepslate"], 3, 0.5, 23)
    v.put(v.box(54, 39, 48, 58, 43, 62), "air")                        # the way in, under the button
    v.paint(v.box(54, 38, 50, 58, 38, 58), DARK, 3, 0.4, 24)
    v.paint(v.ring(x, z, 5.8, 7.0, 38, 38), GOLD, 3, 0.4, 25)
    v.paint(v.cyl(x, z, 4.4, 39, 39), BRASS, 3, 0.4, 26)
    v.paint(v.cyl(x, z, 2.4, 40, 41), GOLD, 3, 0.4, 27)
    v.pokeball(HEART, 4.6, ["yellow_concrete", "black_concrete", "black_concrete"], ["white_concrete", "smooth_quartz", "calcite"], ["black_concrete", "polished_blackstone"], [ASLEEP], axis=(0, 0, -1))
    for a in (20, 70, 110, 160, 200, 250, 290, 340):
        px, pz = pol(x, 71, 1, a)
        px, pz = x + (px - x) * 12.2, 71 + (pz - 71) * 10.0
        if v.get(round(px), 39, round(pz)) == "air":
            v.one(px, 39, pz, "polished_deepslate")
            v.one(px, 40, pz, SOUL)
    at.thing(x, 39, 81, "vault", "chest[facing=south,type=single,waterlogged=false]")


def court(v):
    """The picture on the ground, the wall that shows it upright, and the two flights beside it that lead up to the seal."""
    v.paint(v.box(44, LOW, 5, 68, LOW, WALL + 6), STEP + ["andesite"], 4, 0.6, 100)
    v.put(v.box(44, LOW + 1, 0, 68, LOW + 12, WALL - 1) & ~giant, "air")
    v.paint(v.box(CX - 7, LOW, BZ - 7, CX + 7, LOW, BZ + 7), GOLD, 3, 0.4, 101)
    v.paint(v.box(CX - 6, LOW, BZ - 6, CX + 6, LOW, BZ + 6), ["polished_deepslate", "deepslate_tiles"], 3, 0.4, 102)
    for i in range(3):
        for j in range(3):
            v.put(v.box(CX + (i - 1) * APART - 1, LOW, BZ + (j - 1) * APART - 1, CX + (i - 1) * APART + 1, LOW, BZ + (j - 1) * APART + 1), "deepslate_tiles")
    # ---- the wall: 14 to 25 is the picture
    v.paint(v.box(44, LOW, WALL, 68, 27, WALL + 6), LIMB, 5, 0.5, 103)
    v.paint(v.box(CX - 7, 13, WALL, CX + 7, 26, WALL), GOLD, 3, 0.4, 104)
    v.paint(v.box(CX - 5.5, 14, WALL, CX + 6.5, 25, WALL), ["polished_deepslate", "deepslate_tiles"], 3, 0.4, 105)
    v.put(v.box(44, 28, WALL, 68, 34, WALL + 6), "air")
    for s in (-1, 1):
        x0, x1 = (45, 47) if s < 0 else (65, 67)
        for i in range(15):                                            # both flights rise along the court, a stair a step
            z, h = WALL - 14 + i, LOW + 1 + i
            v.paint(v.box(x0 - 1, LOW, z, x1 + 1, h, z), LIMB, 4, 0.5, 106)
            v.put(v.box(x0 - 1, h + 1, z, x1 + 1, h + 6, z), "air")
            v.put(v.box(x0, h, z, x1, h, z), "stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]")
            inner = x1 + 1 if s < 0 else x0 - 1
            for x in (x0 - 1, x1 + 1):
                v.one(x, h + 1, z, "stone_bricks" if x == inner or i % 4 == 0 else "mossy_stone_bricks")
            if i % 5 == 2:
                v.one(inner, h + 2, z, LANTERN)
    top = v.box(44, 27, WALL, 68, 27, WALL + 6)
    v.paint(top, STEP, 4, 0.5, 107)
    floors[v.sh(top, dy=1)] = True
    # ---- and the stair from there to the seal
    for z in range(WALL + 5, 47):
        h = 27 + (z - WALL - 3) * 11 / (46 - WALL - 3)
        m = v.box(52, LOW, z, 60, min(h, 38) - 1, z)
        v.paint(m & ~giant, STEP, 5, 0.5, 108)
    trail(v, [(CX, 27, WALL + 3), (CX, 38, 46), (CX, 38, 47)], 3.0, STEP, 1, clear=6)
    v.paint(v.box(53, LOW, 47, 59, 38, 52) & ~giant, STEP, 4, 0.5, 109)
    v.put(v.box(54, 39, 47, 58, 43, 54), "air")
    v.put(v.box(54, 39, 55, 58, 43, 55), f"light[level={DOOR},waterlogged=false]")


def spiral(v, cx, cz, end, y0, y1, turn):
    """The hunters' scaffold: a mast, a winding stair of slabs, four poles. end: the side it comes out on, in degrees. turn: 1 or -1."""
    begin = end - turn * (y1 - y0) / 9 * 360
    r, a = v.rad(cx, cz), v.ang(cx, cz)
    v.put((r <= 5.2) & (v.Y > y0) & (v.Y <= y1 + 5) & ~(v.a < 0), "air")
    giant[(r <= 5.2) & (v.Y > y0) & (v.Y <= y1 + 5)] = False
    for y in range(y0 + 1, y1 + 4):
        for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):       # thick, because right beside a thin one the steps would be too steep
            v.one(cx + dx, y, cz + dz, "stripped_spruce_log[axis=y]")
    for x, z in np.argwhere((r[:, 0, :] > 1.2) & (r[:, 0, :] <= 4.6)):
        at_turn = (turn * (a[x, 0, z] - begin)) % 360
        while (rise := at_turn / 360 * 9) < y1 - y0 + 0.25:
            top = y0 + 1 + max(0.5, round(rise * 2) / 2)
            y = int(np.ceil(top)) - 1
            if top <= y1 + 1:
                v.one(x, y, z, f"spruce_slab[type={'top' if top == int(top) else 'bottom'},waterlogged=false]")
                floors[x, y + 1, z] = True
            at_turn += 360
    for s in range(4):
        x, z = pol(cx, cz, 5.4, end - turn * 10 + 90 * s)
        for y in range(y1 + 2, LOW, -1):
            if v.solid()[round(x), y, round(z)]:
                break
            v.one(x, y, z, "spruce_fence")
    planks(v, (r <= 4.6) & (r > 1.2) & ((turn * (a - end)) % 360 > 4) & ((turn * (a - end)) % 360 < 95), y1)      # room to step off


def planks(v, m, y):
    v.put(m & (v.Y == y), "spruce_planks")
    v.put(m & (v.Y > y) & (v.Y <= y + 5) & ~v.box(0, 0, 0, 0, 0, 0), "air")
    giant[m & (v.Y > y) & (v.Y <= y + 5)] = False
    floors[m & (v.Y == y + 1)] = True


def ways(v):
    """Up the left arm, over both shoulders, and down the right arm to the knee; from there back to the seal's stair."""
    wood = ["spruce_planks"]
    trail(v, [(11.5, LOW, 1), (11.5, LOW, 3), (11.5, 19, 13), (13, 19, 17)], 1.6, STEP, 2, fence=False)
    trail(v, [(14, 19, 28), (14, 22, 35), (14, 42, 56)], 2.4, STEP, 3)
    elbow = v.Z >= 56                                                  # the way up ends there
    v.paint(v.cyl(14, 58, 6.6, 42, 42) & elbow, STEP, 4, 0.5, 110)
    floors[v.cyl(14, 58, 6.6, 43, 43) & elbow] = True
    v.put(v.cyl(14, 58, 6.6, 43, 46) & elbow, "air")
    spiral(v, 13, 60, 30, 42, SHOULDER, 1)
    spiral(v, 99, 58, 150, 51, SHOULDER, -1)
    v.paint(v.cyl(98, 55, 5.8, 51, 51) & giant, STEP, 4, 0.5, 111)
    floors[v.sh(v.cyl(98, 55, 5.8, 51, 51) & giant, dy=1)] = True
    for s, x in ((-1, 13), (1, 99)):                                   # planks from the scaffold to the shoulder
        planks(v, (v.box(11, 0, 61, 21, SY, 69) if s < 0 else v.box(91, 0, 59, 101, SY, 69)) & (v.rad(x, 60 if s < 0 else 58) > 4.6), SHOULDER)
        a, b = (28, 41) if s < 0 else (84, 71)
        trail(v, [(a, SHOULDER, 71), (a - s * 4, SHOULDER, 71), (b, LEDGE, 71)], 2.4, STEP, 4)
    trail(v, [(98, 51, 53), (94, 51, 44), (87, 51, 34)], 2.6, STEP, 5)
    deck = v.box(77, 51, 27, 94, 51, 40) & giant
    v.paint(deck, STEP, 4, 0.5, 112)
    v.put(deck & (v.noise(4, 61) > 0.55), "moss_block")
    floors[v.sh(deck, dy=1)] = True
    v.put(v.sh(deck, dy=1) | v.sh(deck, dy=2) | v.sh(deck, dy=3) | v.sh(deck, dy=4), "air")
    walk_down = [(83, 51, 40), (83, 47, 49), (76, 43, 54), (69, 39.5, 50), (58, 38, 46.5)]
    trail(v, walk_down, 1.9, wood, 0, deep=1, slab="spruce_slab")
    for x, h, z in walk_down[1:4]:                                     # its posts
        for y in range(int(h) - 1, LOW, -1):
            if v.solid()[x, y, z]:
                break
            v.one(x, y, z, "stripped_spruce_log[axis=y]")


def secrets(v):
    # ---- behind its eyes: in at the nape, up a ladder
    x = CX
    v.put(v.ell((x, 78, 71), (7.6, 6.2, 7.0)) & (v.Y >= 76), "air")
    v.paint(v.ell((x, 78, 71), (8.4, 7, 7.6)) & (v.Y == 75) & giant, DARK, 3, 0.4, 120)
    v.put(v.box(x - 1, LEDGE + 1, 78, x + 1, LEDGE + 3, 86), "air")
    v.paint(v.box(x - 1, LEDGE, 77, x + 1, LEDGE, 84), DARK, 3, 0.4, 121)
    v.put(v.box(x, LEDGE + 1, 77, x, 77, 77), "air")
    v.paint(v.box(x, LEDGE + 1, 76, x, 75, 76), DARK, 3, 0.4, 122)
    for y in range(LEDGE + 1, 76):
        v.one(x, y, 77, "ladder[facing=south,waterlogged=false]")
    v.one(x, 76, 77, "air")
    at.thing(x, 76, 66, "secret_eyes", "chest[facing=south,type=single,waterlogged=false]")
    v.one(x - 3, 76, 67, SOUL)
    # ---- in the heel of the stretched leg: a hole in its outer side
    trail(v, [(22, LOW, 41), (30, LOW, 42), (38, LOW, 43)], 1.5, ["mud_bricks", "packed_mud"], 7, clear=3, fence=False)
    v.put(v.ell((39, LOW + 1, 43), (3.6, 3.4, 3.6)) & (v.Y > LOW), "air")
    at.thing(41, LOW + 1, 43, "secret_heel", "chest[facing=west,type=single,waterlogged=false]")
    v.one(39, LOW + 1, 45, LANTERN)
    # ---- between its back and the hill: a tunnel in from the west
    trail(v, [(4, LOW, 90), (10, LOW + 3, 91), (22, LOW + 4, 93), (38, LOW + 7, 95), (52, LOW + 7, 94)], 1.7, ["stone", "mossy_cobblestone", "andesite"], 8, clear=4, fence=False)
    v.put(v.ell((55, LOW + 9, 94), (6.5, 4.6, 5)) & (v.Y > LOW + 7), "air")
    v.paint(v.ell((55, LOW + 9, 94), (7, 5, 5.4)) & (v.Y == LOW + 7), ["moss_block", "rooted_dirt", "moss_block"], 3, 0.5, 123)
    at.thing(59, LOW + 8, 94, "secret_back", "chest[facing=west,type=single,waterlogged=false]")
    v.one(57, LOW + 8, 97, LANTERN)
    v.one(32, LOW + 9, 94, "air")


def vines(v, cells, g, lo, hi):
    """Strands down the giant's side. The game takes away a vine that hangs on nothing, so the first one of each is flat against stone."""
    solid = v.solid()
    for x, y, z in cells:
        for side, (dx, dz) in (("north", (0, -1)), ("south", (0, 1)), ("east", (1, 0)), ("west", (-1, 0))):
            if 0 <= x + dx < SX and 0 <= z + dz < SZ and solid[x + dx, y, z + dz] and giant[x + dx, y, z + dz]:
                state = ",".join(f"{k}={'true' if k == side else 'false'}" for k in ("east", "north", "south", "up", "west"))
                for k in range(int(g.integers(lo, hi))):
                    if y - k <= LOW + 1 or v.get(x, y - k, z) not in (None, "air") or floors[x, y - k, z] or floors[x, y - k - 1, z]:
                        break
                    v.one(x, y - k, z, f"vine[{state}]")
                break


def growth(v):
    keep = np.isin(v.a, [v.b(k) for k in (ASLEEP, "black_concrete", "polished_blackstone", *BRASS, *GOLD, "red_terracotta", "red_concrete", "red_nether_bricks", "calcite", "smooth_quartz", "diorite",
                                          "yellow_concrete", "white_concrete", "polished_deepslate", "deepslate_tiles", "chiseled_deepslate")])
    full = ~np.array([("_slab[" in p or "_stairs[" in p or "[facing" in p or p.startswith(("light", "lantern", "soul", "spruce", "ladder"))) for p in v.pal] + [False])[v.a]
    skin = v.skin(giant) & v.solid() & ~keep & full & giant
    inside = v.ell((CX, 47, 71), (18, 16, 15.4)) | v.ell((CX, 78, 71), (8.6, 7.2, 7.8))
    skin &= ~inside
    v.paint(skin & (v.noise(7, 60) > 0.84), ["mossy_stone_bricks", "mossy_cobblestone"], 4, 0.5, 90)
    v.paint(skin & (v.Y < 24) & (v.noise(4, 62) + (24 - v.Y) * 0.05 > 0.85), ["mossy_cobblestone", "moss_block", "mossy_stone_bricks"], 3, 0.5, 91)
    v.put(v.top(giant) & skin & (v.noise(8, 63) > 0.6) & ~v.sh(floors, dy=-1), "moss_block")
    free = (v.a < 0) | (v.a == v.b("air"))
    side = v.grow(giant & v.solid()) & free & ~inside & (v.Y > 22) & v.grow(v.top(giant))
    side &= ~((v.Z < 66) & (np.hypot(v.X - CX, v.Y - 48) < 15 + (v.Y > 48) * 6) & (abs(v.X - CX) < 14)) & ~((v.Z < 68) & (v.Y > 72) & (abs(v.X - CX) < 10))     # the seal and the eyes stay clear
    g = np.random.default_rng(3)
    vines(v, np.argwhere(v.rand(side, 0.07, 5)), g, 3, 13)


def tree(v, x, y, z, h, r, log, leaf, seed):
    g = np.random.default_rng(seed)
    free = lambda: (v.a < 0) | (v.a == v.b("air"))
    v.put(v.tube([(x, y, z), (x + g.uniform(-1, 1), y + h * 0.5, z + g.uniform(-1, 1)), (x + g.uniform(-2, 2), y + h, z + g.uniform(-2, 2))], [1.0, 0.7]) & free(), log)
    for _ in range(5):
        c = (x + g.uniform(-r, r) * 0.7, y + h + g.uniform(-1, r * 0.6), z + g.uniform(-r, r) * 0.7)
        v.put(v.ell(c, (r * 0.75, r * 0.55, r * 0.75)) & free() & ~floors & ~v.sh(floors, dy=1) & (v.noise(2.2, seed) > 0.18), leaf)


def meadow(v, ground):
    leaf = "{}_leaves[distance=7,persistent=true,waterlogged=false]"
    tree(v, 22, SHOULDER + 1, 77, 8, 4.6, "oak_log[axis=y]", leaf.format("oak"), 1)
    tree(v, 92, SHOULDER + 1, 77, 7, 4.2, "oak_log[axis=y]", leaf.format("flowering_azalea"), 2)
    tree(v, 60, 89, 73, 6, 3.6, "cherry_log[axis=y]", leaf.format("cherry"), 3)
    g = np.random.default_rng(12)
    placed = []
    for i in range(500):
        x, z = int(g.uniform(6, 106)), int(g.uniform(5, 106))
        col = np.where(ground[x, :, z])[0]
        if not len(col) or any(np.hypot(x - a, z - b) < 8 for a, b in placed):
            continue
        y = int(col.max()) + 1
        near = giant[max(0, x - 5):x + 6, y + 1:y + 15, max(0, z - 5):z + 6].any() or v.solid()[x, y:y + 5, z].any() or floors[max(0, x - 5):x + 6, y:y + 15, max(0, z - 5):z + 6].any()
        if near or 20 < x < 97 and z < 62 or x < 28 and z < 48 or x < 16 and z > 82 or "grass" not in (v.get(x, y - 1, z) or ""):
            continue
        tree(v, x, y, z, g.uniform(7, 11), g.uniform(3.6, 4.8), "oak_log[axis=y]" if i % 3 else "jungle_log[axis=y]", leaf.format("oak" if i % 3 else "jungle"), 50 + i)
        placed.append((x, z))
    lawn = v.sh(v.a == v.b(GRASS), dy=1) & (v.a == v.b("air"))
    for name, share, seed in (("short_grass", 0.16, 31), ("fern", 0.05, 32), ("oxeye_daisy", 0.015, 33), ("azure_bluet", 0.015, 34), ("dandelion", 0.012, 35)):
        v.put(v.rand(lawn, share, seed) & (v.a == v.b("air")), name)
    print(len(placed), "trees")


def camp(v):
    """The hunters' tent in the open hand, and what they have dug out."""
    for i in range(5):
        m = v.box(5 + i, 20 + i, 20, 6 + i, 20 + i, 26) | v.box(13 - i, 20 + i, 20, 14 - i, 20 + i, 26)
        v.put(m & (v.Z % 4 < 2), "orange_wool")
        v.put(m & (v.Z % 4 >= 2), "white_wool")
    v.put(v.box(8, 20, 20, 11, 21, 26), "air")
    v.one(19, 20, 17, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    at.thing(9, 20, 25, "supply", "barrel[facing=up,open=false]")


def people(v):
    g = LOW + 1
    at.console(50, g, 5, "folk_nesta", "north", ["EXPLORER", "Nesta", "", "Right-click"])
    at.trainer(48, g, 5, 7)
    at.console(62, g, 5, "rules", "north", ["THE PICTURE", "Field notes", "", "Right-click"])
    at.console(65, g, 5, "briefing", "north", ["THE SLEEPING", "COLOSSUS", "", "Right-click"])
    at.console(61, 28, WALL + 4, "briefing", "west", ["THE SLEEPING", "COLOSSUS", "", "Right-click"])
    at.trainer(16, 20, 21, 2)                                          # Brannoc
    at.trainer(18, 20, 28, 1)
    at.trainer(10, 43, 57, 5)
    at.trainer(26, SHOULDER + 1, 70, 4)                                # Tamsin
    at.trainer(CX, LEDGE + 1, 57, 1)
    at.trainer(86, SHOULDER + 1, 70, 5)
    at.trainer(87, 52, 32, 6)                                          # Hedda
    at.trainer(CX + 7, 28, WALL + 2, 1)
    at.trainer(CX, 39, 63, 3)                                          # Regigigas
    at.trainer(54, 39, 52, 8)                                          # Chief Dagmar, hiding in the way in
    for x, y, z in ((18, 43, 57), (29, SHOULDER + 1, 75), (83, SHOULDER + 1, 75), (91, 52, 36), (46, 39, 74)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")


def lights(v):
    seen, _ = walk(tall(v), START, {}, OPEN, ("ladder",), sky=LOW, leap=True)
    n = sum(hidden(v, x, y + 3, z, 12) or hidden(v, x, y + 2, z, 12) for x, y, z in sorted(seen) if x % 6 == 1 and z % 6 == 0)
    for h, q in ((42, 10), (48, 12), (54, 9)):
        for a in range(0, 360, 45):
            x, z = pol(HEART[0], 71, q, a + 22)
            n += hidden(v, round(x), h, round(71 + (z - 71) * 0.85), 14)
    for x in range(48, 66, 4):                                         # the wall and the picture before it, at night
        for y, z in ((19, WALL - 3), (LOW + 5, BZ), (LOW + 5, BZ - 6)):
            v.one(x, y, z, "light[level=14,waterlogged=false]") if v.get(x, y, z) in (None, "air") else None
    for x, y, z in ((56, 47, 45), (48, 48, 47), (64, 48, 47), (56, 57, 46), (56, 78, 54), (49, 80, 56), (63, 80, 56), (40, 60, 52), (72, 60, 52), (30, 45, 45), (84, 58, 24), (14, 30, 20), (99, 40, 30)):
        if v.get(x, y, z) in (None, "air"):                            # its chest and face, seen from afar
            v.one(x, y, z, "light[level=15,waterlogged=false]")
            n += 1
    print(n, "hidden lights")


def cut(v):
    """The build without what lies below the ground."""
    w = Vox.__new__(Vox)
    w.__dict__.update(v.__dict__)
    w.s = (SX, SY - LOW, SZ)
    w.a = v.a[:, LOW:, :].copy()
    w.X, w.Y, w.Z = (g[:, :SY - LOW, :] for g in (v.X, v.Y, v.Z))
    w.ents = {(x, y - LOW, z): e for (x, y, z), e in v.ents.items()}
    w._n = {}
    assert all(y >= 0 for _, y, _ in w.ents)
    return w


def build():
    global at, giant, floors
    v = Vox(SX, SY, SZ, 33)
    at = Place(NAME, v, sign_wood="spruce", sign_color="orange", lamp="ochre_froglight[axis=y]")
    giant, floors = np.zeros(v.s, bool), np.zeros(v.s, bool)
    ground = land(v)
    torso(v)
    head(v)
    shoulders(v)
    arms(v)
    legs(v)
    chest(v)
    court(v)
    ways(v)
    camp(v)
    secrets(v)
    for up in range(5):                                                # whatever the land has where people walk makes room
        v.put(v.sh(floors, dy=up) & (v.a < 0), "air")
    growth(v)
    people(v)
    n = fences(v, START, floors, OPEN, lambda x, y, z: "spruce_fence", LOW)
    print(n, "fences")
    for x, y, z in np.argwhere(v.a == v.b("spruce_fence")):            # none stands on half a block
        below = v.get(x, y - 1, z) or ""
        if "_slab[type=bottom" in below:
            v.one(x, y - 1, z, below.replace("type=bottom", "type=double"))
    meadow(v, ground)
    v.connect("spruce_fence")
    lights(v)
    return v


def faults(v, seen):
    """What the mod and the players count on."""
    wrong = []
    door = np.argwhere(v.a == v.b(f"light[level={DOOR},waterlogged=false]"))
    if len(door) != 25:
        wrong.append(("the seal's doorway", len(door)))
    bulbs = np.argwhere(v.a == v.b(ASLEEP))
    if not 60 < len(bulbs) < 400 or sum(1 for x, y, z in bulbs if 77 <= y <= 78 and z < 66) < 8:
        wrong.append(("what lights up", len(bulbs)))
    shut = tall(v)
    shut.a[shut.a == shut.b(f"light[level={DOOR},waterlogged=false]")] = shut.b("barrier")
    outside, _ = walk(shut, START, {}, OPEN, ("ladder",), sky=LOW)
    if any(38 < y < 60 and v.ell((CX, 47, 71), (16, 14, 13.4))[x, y, z] for x, y, z in outside):
        wrong.append(("a way round the shut seal", None))
    for i in range(3):
        for j in range(3):
            if (CX + (i - 1) * APART, LOW + 1, BZ + (j - 1) * APART) not in seen:
                wrong.append(("nobody can stand on a stone", (i, j)))
    free = np.array([p.partition("[")[0] in OPEN for p in v.pal] + [False])[v.a]
    if not free[CX - 6:CX + 7, 14:26, WALL - 1].all():
        wrong.append(("something hangs before the wall", None))
    if not free[CX - 6:CX + 7, LOW + 1:LOW + 5, BZ - 6:BZ + 7].all():
        wrong.append(("something stands on the picture", None))
    return wrong


def data():
    tables(NAME, at.used)
    structure(NAME, ["#minecraft:is_jungle", "#minecraft:is_taiga", "minecraft:windswept_forest", "minecraft:windswept_hills", "minecraft:old_growth_birch_forest", "minecraft:dark_forest", "minecraft:meadow"], 0,
              project_start_to_heightmap="WORLD_SURFACE_WG", terrain_adaptation="beard_box", max_distance_from_center=116)
    path = RES / "worldgen/structure_set/overworld_expeditions.json"   # the set every overworld expedition on land shares
    shared = json.loads(path.read_text(encoding="utf-8"))
    shared["structures"] = [s for s in shared["structures"] if s["structure"] != f"ascensionlib:{NAME}"] + [{"structure": f"ascensionlib:{NAME}", "weight": 1}]
    write_json(path, shared)
    write_json(RES / "npcs/relic_grunt.json", npc([f"Relic Hunter {n}" for n in ("Flint", "Cobb", "Marl", "Shale", "Peat", "Slate")], 3, pool(2, 3, [
        ("sandslash", 8), ("graveler", 8), ("marowak", 8), ("boldore", 6), ("krokorok", 6), ("onix", 6), ("claydol", 5), ("lycanroc", 5)])))
    for who, team in (("brannoc", (("golem", 10), ("donphan", 8), ("mudsdale", 8), ("gigalith", 8), ("hippowdon", 5))),
                      ("tamsin", (("excadrill", 10), ("bronzong", 8), ("carbink", 6), ("sigilyph", 8), ("cofagrigus", 6))),
                      ("hedda", (("kabutops", 10), ("omastar", 8), ("aerodactyl", 6), ("cradily", 8), ("armaldo", 8)))):
        write_json(RES / f"npcs/relic_{who}.json", npc([f"Hunter {who.title()}"], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/colossus_boss.json", npc(["Regigigas"], 5, {"type": "simple", "pokemon": [
        "regigigas level=64 moves=bodypress,rockslide,earthquake,heavyslam held_item=cobblemon:focus_sash", "regirock level=60", "regice level=60", "registeel level=60"]}))   # the same as ColossusVenue.REGIGIGAS
    folk = npc(["Explorer"], 1, {"type": "simple", "pokemon": ["baltoy level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/relic_folk.json", folk)
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, bucket, levels, weight in (("geodude", "common", "12-28", 800.0), ("baltoy", "common", "14-28", 700.0), ("nosepass", "common", "14-28", 600.0),
                                            ("golett", "uncommon", "18-32", 350.0), ("cranidos", "uncommon", "16-28", 200.0), ("larvitar", "rare", "22-34", 40.0))]})


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith("spruce_sign") else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    seen, lost = walk(tall(v), START, at.used, OPEN, ("ladder",), sky=LOW)
    lost += faults(v, seen)
    print("cells a player can walk:", len(seen), "| wrong:", len(lost), *(lost[:24] or ["nothing"]), sep="\n  ")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = cut(v).tiles(NAME, (3, 3), 0, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
