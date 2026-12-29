#!/usr/bin/env python3
"""The Jirachi Wishing Shrine: a canyon that winds into a cavern where Jirachi sleeps, among what is left of a shrine from long ago.

    py -3 tools/structures/shrine.py            writes data/ascensionlib/structure/wishing_shrine.nbt (+ .stations.json)
    py -3 tools/structures/shrine.py --preview  also renders previews into the scratch folder (--view=name for one, --night)

The structure faces south: the canyon mouth is at +z and the cavern at the north end. Cell (x, y, z) is a template coordinate; GY is the first air layer above
the ground the shrine stands on (everything below is foundation). It is placed on whatever ground is there, so it brings its own rock; outside the rock the
template is left unset and the world shows through.
"""
import hashlib
import json
import math
import os
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import vox
from blocks import opaque
from vox import stairs, slab, mc, NORTH, EAST, SOUTH, WEST

X, Y, Z = 61, 40, 100
GY = 4                                  # first air layer above the ground; the floor is GY - 1
CX = 30                                 # the centre line
CAVE_Z = 27                             # the middle of the cavern
STATUE_Z = 22
BEAM_Z = 18                             # the comet beam rises behind Jirachi
ALTAR_Z = 31
POOL_R = 11.0
CAVE_R = (19.0, 19.0, 18.0)             # the cavern's half width, height and half depth
ROCK_R = (26.0, 29.0, 24.0)             # the rock around it
MOUTH_Z = 44                            # where the canyon meets the cavern
OUT = pathlib.Path(__file__).resolve().parents[2] / 'src/main/resources/data/ascensionlib/structure'


def h01(*a):
    """A stable pseudo-random number in [0, 1) from integers."""
    return int(hashlib.md5(repr(a).encode()).hexdigest()[:8], 16) / 0x100000000


def pick(options, *a):
    return options[int(h01(*a) * len(options)) % len(options)]


_CORNERS = {}


def _corner(*key):
    v = _CORNERS.get(key)
    if v is None:
        v = _CORNERS[key] = h01(*key)
    return v


def noise(x, y, z, size, seed):
    """Smooth value noise in [-1, 1] with features about `size` blocks across."""
    fx, fy, fz = x / size, y / size, z / size
    ix, iy, iz = math.floor(fx), math.floor(fy), math.floor(fz)
    tx, ty, tz = (t * t * (3 - 2 * t) for t in (fx - ix, fy - iy, fz - iz))
    total = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (tx if dx else 1 - tx) * (ty if dy else 1 - ty) * (tz if dz else 1 - tz)
                total += w * _corner(ix + dx, iy + dy, iz + dz, seed)
    return total * 2 - 1


def path_x(z):
    """The canyon's centre line: straight at the cavern and at the mouth, two bends between."""
    if z <= MOUTH_Z:
        return float(CX)
    return CX + 8.0 * math.sin(2 * math.pi * (z - MOUTH_Z) / (Z - 1 - MOUTH_Z))


def hip_roof(v, x0, z0, x1, z1, y, mat, interior=True):
    """A hip roof of stairs, shrinking by one each layer from the rectangle (x0, z0)-(x1, z1) at level y until it closes with a ridge."""
    i = 0
    while x0 + i <= x1 - i and z0 + i <= z1 - i:
        a, b, c, d = x0 + i, z0 + i, x1 - i, z1 - i
        yy = y + i
        for x in range(a, c + 1):
            for zz in range(b, d + 1):
                edge = x in (a, c) or zz in (b, d)
                if not edge:
                    continue
                if a == c or b == d:                                       # the ridge
                    v.set(x, yy, zz, slab(mat, 'bottom'))
                    continue
                corner = (x in (a, c)) and (zz in (b, d))
                if corner:
                    f, s = {(a, b): (EAST, 'outer_right'), (c, b): (WEST, 'outer_left'), (a, d): (EAST, 'outer_left'), (c, d): (WEST, 'outer_right')}[(x, zz)]
                else:
                    f = EAST if x == a else WEST if x == c else SOUTH if zz == b else NORTH
                    s = 'straight'
                v.set(x, yy, zz, stairs(mat, f, 'bottom', s))
        i += 1
    return i


# ---- the rock ----------------------------------------------------------------------------------------------------------------------------------------

def cave_air(x, y, z):
    if y < GY:
        return False
    rx, ry, rz = CAVE_R
    d = math.sqrt(((x - CX) / rx) ** 2 + ((y - GY) / ry) ** 2 + ((z - CAVE_Z) / rz) ** 2)
    return d < 1 + 0.10 * noise(x, y, z, 6, 11) + 0.02 * noise(x, y, z, 2.5, 12)


def skylight(x, y, z):
    """The ragged opening above Jirachi and the comet beam."""
    return y >= GY + 10 and math.hypot(x - CX, z - (STATUE_Z - 1)) < 6.0 + 1.8 * noise(x, y, z, 4, 13)


def canyon_air(x, y, z):
    if y < GY or z < CAVE_Z + 8:
        return False
    d = abs(x - path_x(z))
    if z <= MOUTH_Z + 2:                                                      # the way into the cavern: a tall, narrow cleft, roofed over
        return d < 3.4 + 0.9 * noise(x, y, z, 3, 14) - max(0, y - GY - 6) * 0.55 and y < GY + 11
    near = (z - MOUTH_Z) / (Z - 1 - MOUTH_Z)
    return d < 3.4 + 2.0 * near + 0.11 * (y - GY) + 1.3 * noise(x, y, z, 5, 15) + 0.4 * noise(x, y, z, 2, 16)


def rock_at(x, y, z):
    """Whether rock stands here (before the cavern and canyon are cut out of it)."""
    rx, ry, rz = ROCK_R
    dome = math.sqrt(((x - CX) / rx) ** 2 + ((y - GY + 2) / ry) ** 2 + ((z - CAVE_Z) / rz) ** 2)
    if dome < 1 + 0.13 * noise(x, y, z, 8, 21) + 0.05 * noise(x, y, z, 3, 22):
        return True
    if z < CAVE_Z:
        return False
    d = abs(x - path_x(z))
    near = min(1.0, max(0.0, (z - MOUTH_Z) / (Z - 1 - MOUTH_Z)))             # walls sink from the cavern to the mouth
    height = 21 - 14 * near + 3.5 * noise(x, 0, z, 6, 23) + 1.5 * noise(x, 0, z, 2.5, 24)
    edge = 13 - 4 * near + 3 * noise(x, y, z, 7, 25)
    if d > edge:
        return False
    return y - GY < height * (1 - max(0.0, (d - 7) / (edge - 6)) ** 2)


def stone(x, y, z):
    """The rock's strata: bands that wander, darker at the foot."""
    band = int(y - GY + 2.6 * noise(x, y, z, 9, 31) + 1.1 * noise(x, y, z, 3, 32)) % 11
    if y < GY + 2:
        return pick(['tuff', 'tuff', 'cobbled_deepslate', 'mossy_cobblestone'], x, y, z)
    if band in (0, 1):
        return pick(['tuff', 'tuff', 'tuff', 'andesite'], x, y, z)
    patch = noise(x, y, z, 4, 33)
    if y >= GY + 12 and math.hypot(x - CX, z - CAVE_Z) < 22:                  # overhead in the cavern it darkens, so the eye goes to the light
        return 'deepslate' if patch > 0.25 else 'tuff'
    if band == 5 and patch > 0.3:
        return 'calcite'
    if band in (6, 7):
        return 'andesite' if patch > -0.3 else 'stone'
    if band == 9:
        return 'tuff'
    return 'cobblestone' if patch > 0.55 else 'stone'


OLD = ('tuff_bricks', 'tuff_bricks', 'cracked_stone_bricks', 'mossy_stone_bricks', 'stone_bricks', 'mossy_cobblestone')


def old(x, y, z):
    """A block of the ancient shrine's masonry."""
    return pick(OLD, x, y, z, 5)


def full(v, x, y, z):
    """A full block something can hang from or cling to."""
    s = v.get(x, y, z)
    return s is not None and s != vox.AIR and opaque(s)


ROCK = {'stone', 'andesite', 'tuff', 'cobblestone', 'deepslate', 'calcite', 'mossy_cobblestone', 'cobbled_deepslate', 'moss_block'}


def rocky(v, x, y, z):
    """Natural rock: what vines, lichen and crystals cling to (not the shrine's own wood and masonry)."""
    s = v.get(x, y, z)
    return s is not None and vox.split_state(s)[0].split(':')[-1] in ROCK


def build():
    v = vox.Voxels(X, Y, Z)
    hollow = np.zeros((X, Y, Z), bool)                                        # the walkable space: cavern, canyon, skylight
    rock = np.zeros((X, Y, Z), bool)
    for x in range(X):
        for z in range(Z):
            for y in range(GY, Y):
                if cave_air(x, y, z) or canyon_air(x, y, z) or skylight(x, y, z):
                    hollow[x, y, z] = True
                elif rock_at(x, y, z):
                    rock[x, y, z] = True
    for x in range(X):
        for z in range(Z):
            if not rock[x, :, z].any() and not hollow[x, GY, z]:
                continue
            for y in range(0, GY):                                            # foundation and floor
                v.set(x, y, z, 'stone')
            for y in range(GY, Y):
                if rock[x, y, z]:
                    v.set(x, y, z, stone(x, y, z))
                elif hollow[x, y, z]:
                    v.set(x, y, z, 'air')
            top = max((y for y in range(GY, Y) if rock[x, y, z]), default=None)
            if top is None:
                continue
            for y in range(top + 1, min(Y, top + 6)):                         # clear what grew where the rock now stands
                if v.get(x, y, z) is None:
                    v.set(x, y, z, 'air')
            if top + 1 < Y and not hollow[x, top + 1, z]:                     # moss, grass and scrub on the heights
                n = noise(x, 0, z, 5, 41)
                if n > -0.25:
                    v.set(x, top, z, 'moss_block')
                    r = h01(x, z, 42)
                    if r > 0.93:
                        v.set(x, top + 1, z, 'azalea_leaves[distance=1,persistent=true,waterlogged=false]')
                    elif r > 0.86:
                        v.set(x, top + 1, z, pick(['moss_carpet', 'short_grass', 'fern', 'azalea'], x, z, 43))

    # ---- floors ----------------------------------------------------------------------------------------------------------------------------------
    for x in range(X):
        for z in range(Z):
            if not hollow[x, GY, z]:
                continue
            n = noise(x, 0, z, 4, 51)
            floor = 'moss_block' if n > 0.15 else pick(['tuff', 'tuff', 'stone', 'cobblestone', 'mossy_cobblestone'], x, z, 52)
            if z >= CAVE_Z + 8 and abs(x - path_x(z)) < 1.8 and h01(x, z, 53) > 0.28:          # the old road, half lost
                floor = old(x, 0, z)
            ring = math.hypot(x - CX, z - STATUE_Z - 1)
            if POOL_R + 0.5 <= ring < POOL_R + 4.5 and h01(x, z, 54) > 0.3 + 0.35 * (n > 0.2):  # the old pavement round the pool
                floor = old(x, 0, z)
            v.set(x, GY - 1, z, floor)
            if v.get(x, GY, z) == vox.AIR and floor == 'moss_block' and h01(x, z, 55) > 0.8:
                v.set(x, GY, z, pick(['moss_carpet', 'moss_carpet', 'short_grass', 'fern', 'azalea'], x, z, 56))

    pool(v)
    offerings(v, crystals(v))
    ruins(v)
    canyon_dressing(v)
    cave_dressing(v, hollow)
    v.connect()
    light_floors(v, hollow)
    v.prop('jirachi', CX, GY + 1, STATUE_Z, SOUTH)                            # the Blockbench statue entity (see station/LandmarkProps) floats over its island
    return v


def pool(v):
    """A still pool lit from its floor, with the island Jirachi sleeps over."""
    cz = STATUE_Z + 1
    for x in range(CX - 13, CX + 14):
        for z in range(cz - 13, cz + 14):
            d = math.hypot(x - CX, z - cz) - 0.8 * noise(x, 0, z, 4, 61)
            if d > POOL_R + 1:
                continue
            if d > POOL_R:
                v.set(x, GY - 1, z, pick(['tuff_bricks', 'tuff_bricks', 'chiseled_tuff', 'mossy_cobblestone'], x, z, 62))
                v.set(x, GY, z, 'air')
                continue
            lamp = x % 3 == 0 and z % 3 == 0 and d < POOL_R - 1
            v.set(x, GY - 2, z, 'sea_lantern' if lamp else pick(['dark_prismarine', 'polished_deepslate', 'prismarine_bricks', 'polished_deepslate'], x, z, 63))
            v.set(x, GY - 1, z, 'water[level=0]')
            v.set(x, GY, z, 'air')
            if 5.5 < d < POOL_R - 1 and h01(x, z, 64) > 0.95:
                v.set(x, GY, z, 'lily_pad')
    for x in range(CX - 6, CX + 7):                                           # the island: two worn courses
        for z in range(STATUE_Z - 6, STATUE_Z + 7):
            d = math.hypot(x - CX, z - STATUE_Z)
            if d <= 4.6:
                v.set(x, GY - 2, z, 'stone')
                v.set(x, GY - 1, z, 'chiseled_tuff_bricks' if d > 3.6 else old(x, 1, z))
            if d <= 2.8:
                v.set(x, GY, z, 'chiseled_tuff' if d > 1.8 else 'calcite')
    for dx, dz in ((-4, 1), (4, 1), (-3, 3), (3, 3), (-4, -2), (4, -2)):
        v.set(CX + dx, GY, STATUE_Z + dz, 'amethyst_cluster[facing=up,waterlogged=false]')


def spire(v, x, z, height, lean_x=0.0, glass='light_blue_stained_glass', seed=0):
    """A crystal: a thick calcite foot that turns to glass, ending in a point."""
    heart = (int(height * 0.35), int(height * 0.6))
    for i in range(height):
        px = x + int(round(lean_x * i / max(1, height - 1)))
        y = GY - 1 + i
        f = i / height
        v.set(px, y, z, 'calcite' if f < 0.2 else 'sea_lantern' if i in heart else glass)
        if f < 0.72:
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                if h01(x, z, dx, dz, seed) * 0.6 + 0.2 > f:
                    v.set(px + dx, y, z + dz, 'calcite' if f < 0.2 else glass)
    tip = [x + int(round(lean_x)), GY - 1 + height, z]
    v.set(*tip, 'amethyst_cluster[facing=up,waterlogged=false]')
    return tip


def crystals(v):
    """The crystal crown behind the island, and the comet beam rising between its two tallest points."""
    tips = [spire(v, CX - 3, BEAM_Z, 11, -1.2, seed=1),
            spire(v, CX + 3, BEAM_Z, 12, 1.2, seed=2),
            spire(v, CX - 6, BEAM_Z + 2, 7, -1.0, glass='cyan_stained_glass', seed=3),
            spire(v, CX + 6, BEAM_Z + 2, 8, 1.0, glass='cyan_stained_glass', seed=4),
            spire(v, CX - 1, BEAM_Z - 3, 9, -0.8, seed=5),
            spire(v, CX + 2, BEAM_Z - 3, 7, 0.8, glass='white_stained_glass', seed=6)]
    for dx in (-1, 0, 1):                                                     # the beacon under the pool: a real beam, tinted by the glass over it
        for dz in (-1, 0, 1):
            v.set(CX + dx, GY - 3, BEAM_Z + dz, 'iron_block')
    v.set(CX, GY - 2, BEAM_Z, 'beacon')
    v.set(CX, GY - 1, BEAM_Z, 'light_blue_stained_glass')
    for y in range(GY, Y):
        v.set(CX, y, BEAM_Z, 'air')
    return [tips[i] for i in (2, 3, 4, 5, 0, 1)]                              # the order they light in: the front ones first, the crown last


def offerings(v, tips):
    """A stone landing out into the pool with the three offering stones on it: the wish is made face to face with Jirachi (station/ShrineRite)."""
    for z in range(ALTAR_Z - 1, STATUE_Z + 1 + int(POOL_R) + 3):
        for x in range(CX - 5, CX + 6):
            if abs(x - CX) <= (4 if z <= ALTAR_Z + 2 else 2) or (abs(x - CX) == (5 if z <= ALTAR_Z + 2 else 3) and h01(x, z, 71) > 0.55):
                v.set(x, GY - 2, z, 'stone')
                v.set(x, GY - 1, z, 'chiseled_tuff_bricks' if x == CX else old(x, 2, z))
                v.set(x, GY, z, 'air')
    stones = []
    for tier, dx in (('bronze', -3), ('silver', 0), ('gold', 3)):
        v.set(CX + dx, GY, ALTAR_Z, 'barrier')                                # the stone itself is display entities the build command adds
        stones.append({'tier': tier, 'pos': [CX + dx, GY, ALTAR_Z]})
    for sx in (-5, 5):
        v.set(CX + sx, GY - 2, ALTAR_Z + 1, 'stone')
        v.set(CX + sx, GY - 1, ALTAR_Z + 1, 'chiseled_tuff_bricks')
        v.set(CX + sx, GY, ALTAR_Z + 1, 'tuff_brick_wall')
        v.set(CX + sx, GY + 1, ALTAR_Z + 1, 'lantern[hanging=false,waterlogged=false]')
    v.rite = {'facing': SOUTH, 'stones': stones, 'stage': [CX, GY + 1, STATUE_Z + 5], 'comet': [CX, GY + 24, BEAM_Z], 'lights': tips}


def lantern(v, x, z, lit=True):
    """A stone lantern, or what is left of one."""
    v.set(x, GY, z, 'mossy_stone_brick_wall')
    if not lit:
        v.set(x + 1, GY, z, 'mossy_stone_brick_slab[type=bottom,waterlogged=false]')
        v.set(x + 1, GY, z + 1, 'stone_brick_wall')
        return
    v.set(x, GY + 1, z, 'tuff_brick_wall')
    v.set(x, GY + 2, z, 'lantern[hanging=false,waterlogged=false]')
    v.set(x, GY + 3, z, slab('mossy_stone_brick'))


def old_torii(v, cx, z, hw, height, whole):
    """A torii from long ago: one pillar still standing with its stub of beam, the other broken off. `whole` is the side (-1 or 1) that stands."""
    def wood(y):
        return 'stripped_mangrove_log[axis=y]' if h01(cx, y, z, 81) > 0.3 else 'red_terracotta'
    for side in (-1, 1):
        px = cx + side * hw
        v.set(px, GY, z, 'polished_blackstone')
        for y in range(GY + 1, GY + (height if side == whole else 3)):
            v.set(px, y, z, wood(y + side))
    top = GY + height
    for i in range(0, hw + 3):                                                # the beam reaches from the standing pillar and breaks off
        x = cx + whole * (hw + 2 - i)
        v.set(x, top, z, 'polished_blackstone' if i < hw else 'polished_blackstone_slab[type=bottom,waterlogged=false]')
        if i <= hw - 2:
            v.set(x, top - 2, z, 'mangrove_planks')


def ruins(v):
    """The remnants: a ring of broken pillars, the fallen gate before the pool, a toppled roof, bell and finial."""
    old_torii(v, CX, STATUE_Z + 1 + int(POOL_R) + 3, 5, 9, -1)
    for i in range(6):                                                        # its fallen beam, lying where it fell
        v.set(CX + 7 + i, GY, 40 - i // 3, 'stripped_mangrove_log[axis=x]' if i % 4 else 'red_terracotta')
    pillars = ((200, 8), (232, 3), (258, 10), (283, 5), (305, 2), (335, 7), (160, 4), (25, 6), (50, 2), (128, 3))
    for i, (angle, height) in enumerate(pillars):
        a = math.radians(angle)
        x, z = int(round(CX + 14.5 * math.cos(a))), int(round(STATUE_Z + 2 + 13.5 * math.sin(a)))
        for dx in (0, 1):
            for dz in (0, 1):
                v.set(x + dx, GY - 1, z + dz, old(x, i, z))
                jag = height - int(3 * h01(x, dx, dz, i))
                for y in range(GY, GY + height + 1):
                    if y < GY + max(1, jag):
                        v.set(x + dx, y, z + dz, 'chiseled_tuff' if y == GY + 1 else old(x + dx, y, z + dz))
        if height >= 7:                                                       # a capital still on the tall ones
            for dx in (-1, 0, 1, 2):
                for dz in (-1, 0, 1, 2):
                    if dx in (0, 1) or dz in (0, 1):
                        v.set(x + dx, GY + height, z + dz, slab('tuff_brick'))
        else:                                                                 # the rest of it, tumbled beside
            for k in range(3):
                tx, tz = x + int(4 * h01(i, k, 82)) - 2, z + 2 + int(2 * h01(i, k, 83))
                if v.get(tx, GY, tz) == vox.AIR:
                    v.set(tx, GY, tz, pick(['tuff_bricks', 'chiseled_tuff', 'tuff_brick_slab[type=bottom,waterlogged=false]', 'cracked_stone_bricks'], i, k, 84))
    for x in range(CX - 18, CX - 11):                                         # a corner of the old roof, fallen in the west
        for z in range(27, 35):
            d = (x - (CX - 18)) + abs(z - 31) * 0.7
            if d < 6 and h01(x, z, 85) > 0.25:
                y = GY + int(max(0, 3 - d / 2))
                for yy in range(GY, y):
                    v.set(x, yy, z, 'deepslate_tiles')
                v.set(x, y, z, stairs('deepslate_tile', pick([EAST, EAST, NORTH, SOUTH], x, z, 86)) if h01(x, z, 87) > 0.3 else slab('deepslate_tile'))
    v.set(CX - 11, GY, 33, 'gold_block')                                      # its finial
    v.set(CX - 10, GY, 33, 'lightning_rod[facing=east,powered=false,waterlogged=false]')
    v.set(CX + 13, GY, 31, 'bell[attachment=floor,facing=west,powered=false]')   # the bell, on the ground
    v.set(CX + 14, GY, 32, 'mossy_cobblestone')
    lantern(v, CX - 7, 38)
    lantern(v, CX + 8, 36, lit=False)
    lantern(v, CX - 14, 22)
    lantern(v, CX + 14, 20)


def wish_line(v, z, y):
    """Wish tags strung across the canyon."""
    left = right = int(round(path_x(z)))
    while left > 1 and v.get(left - 1, y, z) == vox.AIR:
        left -= 1
    while right < X - 2 and v.get(right + 1, y, z) == vox.AIR:
        right += 1
    for x in range(left, right + 1):
        v.set(x, y, z, 'mangrove_fence[east=true,north=false,south=false,waterlogged=false,west=true]')
    for x in range(left + 1, right):
        if (x - left) % 2 == 1:
            sign = 'warped_hanging_sign' if h01(x, z, 91) > 0.3 else 'birch_hanging_sign'
            v.set(x, y - 1, z, f'{sign}[attached=true,rotation=0,waterlogged=false]')


def bamboo(v, x, z, height):
    if v.get(x, GY, z) not in (vox.AIR, 'minecraft:moss_carpet', 'minecraft:short_grass', 'minecraft:fern'):
        return
    v.set(x, GY - 1, z, 'moss_block')
    for i in range(height):
        if i and v.get(x, GY + i, z) not in (vox.AIR, None):
            return
        leaves = 'large' if i >= height - 3 else 'small' if i == height - 4 else 'none'
        v.set(x, GY + i, z, mc('bamboo', age=1, leaves=leaves, stage=1))


def canyon_dressing(v):
    old_torii(v, int(round(path_x(92))), 92, 4, 10, 1)
    for i in range(5):                                                        # the fallen half of the first gate
        v.set(int(round(path_x(96))) - 6 + i // 2, GY, 93 + i, 'stripped_mangrove_log[axis=z]' if i % 3 else 'red_terracotta')
    for k, z in enumerate((86, 74, 63, 52)):
        side = -1 if k % 2 else 1
        lantern(v, int(round(path_x(z) + side * 2.8)), z, lit=k != 2)
    wish_line(v, 80, GY + 7)
    wish_line(v, 67, GY + 8)
    wish_line(v, 55, GY + 9)
    for z in range(50, 96):
        for side in (-1, 1):
            if h01(z, side, 92) > 0.72:
                bamboo(v, int(round(path_x(z) + side * 3.2)), z, 4 + int(5 * h01(z, side, 93)))
    for z in range(MOUTH_Z + 3, Z):                                           # vines down the walls
        for y in range(GY + 2, GY + 18):
            for x in range(1, X - 1):
                if v.get(x, y, z) != vox.AIR or noise(x, y, z, 3, 94) < 0.35:
                    continue
                for dx, face in ((-1, 'west'), (1, 'east')):
                    if rocky(v, x + dx, y, z):
                        v.set(x, y, z, mc('vine', **{f: (f == face) for f in ('east', 'north', 'south', 'up', 'west')}))
                        break


def cave_dressing(v, hollow):
    """What has grown in a thousand quiet years: glow berries and spore blossoms from the roof, lichen and crystals on the walls."""
    for x in range(1, X - 1):
        for z in range(1, MOUTH_Z + 2):
            for y in range(GY + 4, Y - 1):
                if v.get(x, y, z) != vox.AIR or not rocky(v, x, y + 1, z) or not hollow[x, y, z]:
                    continue
                r = h01(x, y, z, 101)
                if r > 0.95:
                    drop = 1 + int(5 * h01(x, z, 102))
                    length = 0
                    while length < drop and v.get(x, y - length, z) == vox.AIR and y - length > GY + 3:
                        length += 1
                    for i in range(length):
                        end = i == length - 1
                        berries = end or h01(x, y - i, z, 103) > 0.6
                        v.set(x, y - i, z, mc('cave_vines', age=25, berries=berries) if end else mc('cave_vines_plant', berries=berries))
                elif r > 0.905 and math.hypot(x - CX, z - STATUE_Z) < 14:
                    v.set(x, y, z, 'spore_blossom')
                elif r > 0.925 and math.hypot(x - CX, z - STATUE_Z) < 16:
                    v.set(x, y, z, 'amethyst_cluster[facing=down,waterlogged=false]')
            for y in range(GY, Y - 1):
                if v.get(x, y, z) != vox.AIR or not hollow[x, y, z]:
                    continue
                for dx, dz, face, out in ((-1, 0, 'west', 'east'), (1, 0, 'east', 'west'), (0, -1, 'north', 'south'), (0, 1, 'south', 'north')):
                    if not rocky(v, x + dx, y, z + dz):
                        continue
                    if h01(x, y, z, 104) > 0.988:
                        v.set(x, y, z, f'amethyst_cluster[facing={out},waterlogged=false]')
                    elif noise(x, y, z, 3, 105) > 0.55:
                        v.set(x, y, z, mc('glow_lichen', waterlogged=False, **{f: (f == face) for f in ('down', 'east', 'north', 'south', 'up', 'west')}))
                    break
    for x, z in ((CX - 16, 17), (CX + 16, 26), (CX - 9, 41), (CX + 11, 39), (CX + 15, 13), (CX - 13, 11)):
        for dx, dz in ((0, 0), (1, 0), (0, 1)):
            if v.get(x + dx, GY, z + dz) == vox.AIR:
                v.set(x + dx, GY - 1, z + dz, 'moss_block')
                v.set(x + dx, GY, z + dz, pick(['flowering_azalea', 'azalea', 'flowering_azalea'], x + dx, z + dz))
    for x, z, h in ((CX - 15, 30, 7), (CX + 15, 33, 6), (CX - 13, 36, 5), (CX + 12, 14, 8), (CX - 12, 13, 6)):
        bamboo(v, x, z, h)


EMITS = {'lantern': 15, 'sea_lantern': 15, 'glow_lichen': 7, 'amethyst_cluster': 5, 'beacon': 15}


def emit(state):
    name, props = vox.split_state(state)
    short = name.split(':')[-1]
    if short.startswith('cave_vines'):
        return 14 if props.get('berries') == 'true' else 0
    return EMITS.get(short, 0)


MIN_LIGHT, FILL_LIGHT = 8, 12


def light_floors(v, hollow):
    """The shrine is lit at night and nothing hostile spawns in it: an unseen light block wherever a floor or ledge would otherwise be dim."""
    lit = np.zeros((X, Y, Z), np.int8)

    def flood(x, y, z, level):
        frontier = [(x, y, z)]
        lit[x, y, z] = max(lit[x, y, z], level)
        while frontier and level > 1:
            level -= 1
            nxt = []
            for a, b, c in frontier:
                for d, e, f in ((a + 1, b, c), (a - 1, b, c), (a, b + 1, c), (a, b - 1, c), (a, b, c + 1), (a, b, c - 1)):
                    if v.inside(d, e, f) and lit[d, e, f] < level and not full(v, d, e, f):
                        lit[d, e, f] = level
                        nxt.append((d, e, f))
            frontier = nxt

    for x in range(X):
        for y in range(Y):
            for z in range(Z):
                s = v.get(x, y, z)
                if s is not None and s != vox.AIR and emit(s):
                    flood(x, y, z, emit(s))
    added = 0
    for y in range(GY, Y - 2):
        for x in range(1, X - 1):
            for z in range(1, Z - 1):
                if not (hollow[x, y, z] and v.get(x, y, z) == vox.AIR and full(v, x, y - 1, z)) or lit[x, y, z] >= MIN_LIGHT:
                    continue
                at = y + 2 if v.get(x, y + 1, z) == vox.AIR and v.get(x, y + 2, z) == vox.AIR else y
                v.set(x, at, z, f'light[level={FILL_LIGHT},waterlogged=false]')
                flood(x, at, z, FILL_LIGHT)
                added += 1
    v.fill_lights = added


STAND_IN_COLOURS = {'pearl': 'white_concrete', 'cream': 'white_concrete', 'gold': 'yellow_concrete', 'gold_d': 'orange_concrete', 'glow': 'light_blue_concrete',
                    'ink': 'black_concrete', 'blue': 'cyan_concrete', 'blue_d': 'cyan_concrete', 'yellow': 'yellow_concrete', 'halo': 'light_gray_concrete',
                    'white': 'white_concrete', 'blush': 'pink_concrete'}
STATUE_SCALE, STATUE_LIFT = 5.5, 1.2    # station/LandmarkProps.Prop.JIRACHI


def stand_ins(v):
    """For previews only: the altar as a plain block, the beacon's beam as a thin column, and the blocks the statue's colours are taken from."""
    for stone in v.rite['stones']:
        x, y, z = stone['pos']
        v.set(x, y, z, {'bronze': 'waxed_copper_block', 'silver': 'iron_block', 'gold': 'gold_block'}[stone['tier']])
    for y in range(GY, Y):
        v.set(CX, y, BEAM_Z, 'light_blue_stained_glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]')
    for name in sorted(set(STAND_IN_COLOURS.values())):
        v._id(name)


def paint_statue(v, scene):
    """For previews only: the calm Blockbench statue written into the renderer's quarter-block grid."""
    # the statue's art is AscensionLib's: this repo's parent folder, a checkout beside it, or ASCENSIONLIB_DIR
    here = pathlib.Path(__file__).resolve().parents[2]
    places = [pathlib.Path(os.environ['ASCENSIONLIB_DIR'])] if 'ASCENSIONLIB_DIR' in os.environ else [here.parent, here.parent / 'AscensionLib']
    root = next((p for p in places if (p / 'art/blockbench/jirachi_statue.json').exists()), None)
    if root is None: raise SystemExit('The statue needs an AscensionLib checkout: set ASCENSIONLIB_DIR to it.')
    sys.path.insert(0, str(root / 'tools'))
    import jirachi_art
    model = json.loads((root / 'art/blockbench/jirachi_statue.json').read_text(encoding='utf-8'))
    cubes = [e for e in model['elements'] if not e['name'].startswith('happy')]
    cubes.sort(key=lambda e: -math.prod(e['to'][k] - e['from'][k] for k in range(3)))          # small features are painted last, over the body
    sub = 4
    px_per_block = 16 / STATUE_SCALE
    origin = np.array([CX + 0.5, GY + 1 + STATUE_LIFT + STATUE_SCALE * 0.5, STATUE_Z + 0.5])
    half = px_per_block / sub / 2
    lo = ((origin - STATUE_SCALE * 1.2) * sub).astype(int)
    hi = ((origin + STATUE_SCALE * 1.2) * sub).astype(int)
    grid = np.stack(np.meshgrid(*[np.arange(lo[k], hi[k]) for k in range(3)], indexing='ij'), axis=-1)
    points = ((grid + 0.5) / sub - origin) * px_per_block + 8
    for e in cubes:
        face = e['faces'].get('south') or e['faces'].get('north') or next(iter(e['faces'].values()))
        u, w = face['uv'][0], face['uv'][1]
        name = jirachi_art.NAMES[int(u // 4) + 4 * int(w // 4)]
        value = v._id(STAND_IN_COLOURS.get(name, 'white_concrete')) + 1
        p = points
        rot = e.get('rotation')
        if rot and rot.get('angle'):
            a = -math.radians(rot['angle'])
            ax = 'xyz'.index(rot['axis'])
            i0, i1 = [(1, 2), (2, 0), (0, 1)][ax]
            c = np.array(rot['origin'], float)
            d = points - c
            p = d.copy()
            p[..., i0] = d[..., i0] * math.cos(a) - d[..., i1] * math.sin(a)
            p[..., i1] = d[..., i0] * math.sin(a) + d[..., i1] * math.cos(a)
            p += c
        inside = np.all((p >= np.array(e['from']) - half * 0.8) & (p <= np.array(e['to']) + half * 0.8), axis=-1)
        cells = grid[inside]
        scene.occ[cells[:, 0], cells[:, 1], cells[:, 2]] = value
    a, b = lo // sub, hi // sub + 1                                          # the display's own brightness: block light 13 (LandmarkProps.spawnModel)
    box = scene.light_block[a[0]:b[0], a[1]:b[1], a[2]:b[2]]
    np.maximum(box, 13, out=box)


def main():
    v = build()
    OUT.mkdir(parents=True, exist_ok=True)
    n = v.write(OUT / 'wishing_shrine.nbt', OUT / 'wishing_shrine.stations.json', anchor=(CX, GY, Z - 1))
    print(f'wishing_shrine: {n} blocks, palette {len(v.palette)}, size {v.size}, {v.fill_lights} unseen lights')
    if '--preview' in sys.argv:
        import preview
        stand_ins(v)
        sc = preview.Scene(v, ground=GY - 1)                                  # the outside ground sits low enough that the pool is not painted over
        paint_statue(v, sc)
        base = pathlib.Path('L:/claude-cobbleraids-work/tmp/shade')
        px = path_x
        views = {'air': ((CX + 62, 72, 122), (CX, 6, 46), 48), 'mouth': ((CX + 1, GY + 3.5, 108), (CX, GY + 6, 80), 62),
                 'canyon': ((px(73), GY + 2.6, 73), (px(58), GY + 5, 58), 75), 'entry': ((CX + 0.5, GY + 2.6, 44), (CX + 0.5, GY + 5, 22), 75),
                 'sanctum': ((CX + 9, GY + 7, 35), (CX - 2, GY + 3, 19), 80), 'altar': ((CX + 0.5, GY + 1.7, 35), (CX + 0.5, GY + 4.6, 22), 75),
                 'ruins': ((CX + 10, GY + 7, 36), (CX - 9, GY + 1, 24), 78)}
        which = [a.split('=')[1] for a in sys.argv if a.startswith('--view=')]
        for name, (eye, tgt, fov) in views.items():
            if which and name not in which:
                continue
            preview.render(sc, str(base / f'cave_{name}.png'), eye, tgt, fov=fov, size=(1000, 700), time='night' if '--night' in sys.argv else 'day')
            print('rendered', name)


if __name__ == '__main__':
    main()
