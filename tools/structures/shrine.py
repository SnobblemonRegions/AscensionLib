#!/usr/bin/env python3
"""The Jirachi Wishing Shrine: torii gates, a long stair up an embankment, a plaza with a floating Jirachi statue, and the shrine hall that holds the Wager Altar.

    py -3 tools/structures/shrine.py            writes data/ascensionlib/structure/wishing_shrine.nbt (+ .stations.json)
    py -3 tools/structures/shrine.py --preview  also renders previews into the scratch folder

The structure faces south: the approach comes in from +z and the hall is at the north end. Cell (x, y, z) is a template coordinate; GY is the first air layer above
the ground the shrine stands on (everything below is foundation).
"""
import hashlib
import math
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import vox
from vox import stairs, slab, mc, NORTH, EAST, SOUTH, WEST

X, Y, Z = 53, 52, 80
GY = 4                                  # first air layer above the ground
CX = 26                                 # the centre line
N = 14                                  # steps in the stair
ZS = 66                                 # z of the first step
PL = GY + N - 1                         # block level of the plaza surface (air from PL + 1)
OUT = pathlib.Path(__file__).resolve().parents[2] / 'ascensionlib/src/main/resources/data/ascensionlib/structure'


def h01(*a):
    """A stable pseudo-random number in [0, 1) from integers."""
    return int(hashlib.md5(repr(a).encode()).hexdigest()[:8], 16) / 0x100000000


def pick(options, *a):
    return options[int(h01(*a) * len(options)) % len(options)]


# ---- materials ---------------------------------------------------------------------------------------------------------------------------------
BRICK = 'stone_bricks'
MOSSY = 'mossy_stone_bricks'
RED = 'red_concrete'
RED_SOFT = 'red_terracotta'
BLACK = 'polished_blackstone'
TILE = 'deepslate_tile'                 # roof tiles: deepslate_tile_stairs / _slab
WOOD = 'spruce'
DARK = 'dark_oak'
LEAF = 'minecraft:cherry_leaves[distance=1,persistent=true,waterlogged=false]'


def torii(v, cx, z, hw, base, h, w=2):
    """A torii facing north-south: two pillars hw either side of cx, a tie beam (nuki), and a kasagi with upturned ends."""
    for sx in (-1, 1):
        px = cx + sx * hw
        for dx in range(w):
            for dz in range(w):
                x0 = px - w // 2 + dx
                for y in range(base, base + h):
                    v.set(x0, y, z + dz, RED if y > base + 1 else BLACK)
    nuki_y = base + h - 4
    for x in range(cx - hw - 1, cx + hw + 2):
        for dz in range(w):
            v.set(x, nuki_y, z + dz, RED)
    # shimaki (black under-beam) and kasagi (the top beam, wider, with its ends turned up)
    top = base + h
    for x in range(cx - hw - 3, cx + hw + 4):
        for dz in range(-1, w + 1):
            if dz in (-1, w) and abs(x - cx) > hw + 2:
                continue
            v.set(x, top, z + dz, BLACK)
    for x in range(cx - hw - 4, cx + hw + 5):
        end = abs(x - cx) > hw + 2
        for dz in range(-1, w + 1):
            if end and dz in (-1, w):
                continue
            y = top + 1 + (1 if abs(x - cx) > hw + 3 else 0)
            v.set(x, y, z + dz, 'polished_blackstone_slab[type=bottom,waterlogged=false]' if not end else BLACK)
    for x in range(cx - hw - 2, cx + hw + 3):
        v.set(x, top + 1, z - 1, stairs('polished_blackstone', SOUTH))
        v.set(x, top + 1, z + w, stairs('polished_blackstone', NORTH))
    v.set(cx, top + 2, z, 'minecraft:gold_block')
    v.set(cx, top + 2, z + w - 1, 'minecraft:gold_block')


def ishidoro(v, cx, z, base):
    """A stone lantern: base, pillar, platform, lit lamp room, roof, finial."""
    v.set(cx, base, z, slab('stone_brick'))
    v.set(cx, base + 1, z, 'minecraft:stone_brick_wall')
    v.set(cx, base + 2, z, 'minecraft:stone_brick_wall')
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            v.set(cx + dx, base + 3, z + dz, slab('polished_andesite', 'bottom'))
    v.set(cx, base + 4, z, 'minecraft:lantern[hanging=false,waterlogged=false]')
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.set(cx + dx, base + 4, z + dz, 'minecraft:stone_brick_wall')
    for dx, dz, f in ((1, 0, WEST), (-1, 0, EAST), (0, 1, NORTH), (0, -1, SOUTH)):
        v.set(cx + dx, base + 5, z + dz, stairs('stone_brick', f))
    v.set(cx, base + 5, z, slab('stone_brick', 'bottom'))
    v.set(cx, base + 6, z, 'minecraft:stone_brick_wall')
    v.set(cx, base + 7, z, 'minecraft:end_rod[facing=up]')


def cherry_tree(v, x, y, z, rnd=0):
    """A cherry tree with its trunk's foot at level y."""
    th = 5 + int(h01(x, z, rnd) * 2)
    for i in range(th):
        v.set(x, y + i, z, mc('cherry_log', axis='y'))
    v.set(x + 1, y + th - 3, z, mc('cherry_log', axis='x'))
    v.set(x - 1, y + th - 2, z, mc('cherry_log', axis='x'))
    cy = y + th
    for dx in range(-4, 5):
        for dy in range(-2, 3):
            for dz in range(-4, 5):
                d = math.sqrt((dx / 1.0) ** 2 + (dy * 1.6) ** 2 + (dz / 1.0) ** 2)
                if d <= 3.9 - 0.6 * h01(x + dx, y + dy, z + dz, 1) and v.inside(x + dx, cy + dy, z + dz) and (not v.solid(x + dx, cy + dy, z + dz)):
                    v.set(x + dx, cy + dy, z + dz, LEAF)
    v.set(x, cy, z, mc('cherry_log', axis='y'))
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if h01(x, z, dx, dz) > 0.4 and v.get(x + dx, y, z + dz) is None:
            v.set(x + dx, y, z + dz, 'minecraft:pink_petals[facing=north,flower_amount=2]') if False else None


def bamboo_tanzaku(v, x, y, z, height=14):
    """A bamboo pole hung with wish strips (tanzaku): bamboo with leaves at the top, coloured glass strips on chains."""
    for i in range(height):
        leaves = 'large' if i >= height - 3 else 'small' if i == height - 4 else 'none'
        v.set(x, y + i, z, mc('bamboo', age=1, leaves=leaves, stage=1))
    colors = ['yellow', 'pink', 'light_blue', 'lime', 'white']
    for k in range(7):
        yy = y + height - 3 - (k % 4) * 2 - k // 4
        side = (-1, 1)[k % 2]
        zz = z + (k % 3) - 1
        xx = x + side * (1 + (k // 2) % 2)
        color = colors[(k + int(h01(x, z) * 5)) % 5]
        v.set(xx, yy, z + (k % 3) - 1, 'minecraft:chain[axis=y,waterlogged=false]')
        for i in (1, 2, 3):
            v.set(xx, yy - i, z + (k % 3) - 1, f'minecraft:{color}_stained_glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]')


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
                    v.set(x, yy, zz, slab(mat, 'bottom') if False else mat + '_slab[type=bottom,waterlogged=false]')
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


def box_pillar(v, x, z, y0, y1, mat=RED):
    for y in range(y0, y1 + 1):
        v.set(x, y, z, mat)


def build():
    v = vox.Voxels(X, Y, Z)
    # ---- the terrain: an embankment, then a stone-faced plaza -----------------------------------------------------------------------------------
    px0, px1, pz0 = 3, 49, 3
    height = {}

    def hh(x, z):
        if not (px0 <= x <= px1 and pz0 <= z <= ZS + 1):
            return GY - 1
        if z <= ZS - N:                                                # the plaza
            return PL
        return min(PL, GY - 1 + (ZS + 1 - z))                          # the embankment, rising with the stairs
    for x in range(px0, px1 + 1):
        for z in range(pz0, ZS + 2):
            top = hh(x, z)
            on_edge = x in (px0, px1) or z == pz0
            for y in range(0, top + 1):
                if y < GY - 1:
                    v.set(x, y, z, 'minecraft:stone')
                elif on_edge and y >= GY - 1:
                    v.set(x, y, z, pick([BRICK, BRICK, MOSSY, 'minecraft:cobblestone'], x, y, z))
                elif y == top and top < PL:
                    v.set(x, y, z, pick(['minecraft:moss_block'] * 5 + ['minecraft:grass_block[snowy=false]'], x, z, 9))
                elif y == top:
                    v.set(x, y, z, 'minecraft:moss_block')
                else:
                    v.set(x, y, z, 'minecraft:dirt')
    for x in range(px0, px1 + 1):                                       # the wall's cap course
        for z in (pz0,):
            v.set(x, PL + 1, z, slab('stone_brick', 'bottom'))
    for z in range(pz0, ZS - N + 1):
        for x in (px0, px1):
            v.set(x, PL + 1, z, slab('stone_brick', 'bottom'))
    # air over the whole footprint above the ground (so the structure clears what stood there)
    for x in range(0, X):
        for z in range(0, Z):
            for y in range(GY, Y):
                if v.grid[x, y, z] < 0:
                    v.set(x, y, z, 'minecraft:air')

    # ---- the approach path, its lanterns and the first two torii ---------------------------------------------------------------------------------
    for z in range(ZS + 2, Z):
        for x in range(CX - 3, CX + 4):
            v.set(x, GY - 1, z, pick([BRICK, 'minecraft:polished_andesite', BRICK], x, z) if abs(x - CX) <= 2 else MOSSY)
    for z in range(0, Z):
        pass
    torii(v, CX, 76, 4, GY, 9, 2)
    torii(v, CX, 71, 3, GY, 8, 2)
    for zl in (74, 68):
        for sx in (-1, 1):
            ishidoro(v, CX + sx * 6, zl, GY)
    # ---- the stair ---------------------------------------------------------------------------------------------------------------------------------
    sx0, sx1 = CX - 6, CX + 6
    for k in range(N):
        z = ZS - k
        lvl = GY + k
        for x in range(sx0, sx1 + 1):
            v.set(x, lvl, z, stairs('stone_brick', NORTH))
            for y in range(GY - 1, lvl):
                v.set(x, y, z, BRICK)
        for side, x in ((-1, sx0 - 1), (1, sx1 + 1)):                   # the cheeks: a wall that rises with the stair, a lantern every fourth step
            v.set(x, lvl, z, pick([BRICK, MOSSY], x, z))
            v.set(x, lvl + 1, z, 'minecraft:stone_brick_wall')
            if k % 4 == 1:
                v.set(x, lvl + 2, z, 'minecraft:lantern[hanging=false,waterlogged=false]')
            for y in range(GY - 1, lvl):
                v.set(x, y, z, BRICK)
    v.connect()
    torii(v, CX, ZS - 8, 8, GY + 8, 9, 2)                              # the gate halfway up (its feet on the cheeks' level)
    # ---- the plaza -----------------------------------------------------------------------------------------------------------------------------------
    for x in range(px0, px1 + 1):
        for z in range(pz0, ZS - N + 1):
            edge = min(x - px0, px1 - x, z - pz0)
            if edge < 2:
                v.set(x, PL, z, pick([BRICK, MOSSY], x, z))
            elif abs(x - CX) <= 4 and z >= 24:
                v.set(x, PL, z, pick([BRICK, BRICK, 'minecraft:polished_andesite'], x, z))
            elif edge < 3:
                v.set(x, PL, z, 'minecraft:polished_andesite')
            else:
                v.set(x, PL, z, pick(['minecraft:smooth_stone', 'minecraft:smooth_stone', 'minecraft:stone'], x, z))
    statue_z = 36
    # the ring path round the statue
    for x in range(CX - 12, CX + 13):
        for z in range(statue_z - 12, statue_z + 13):
            d = math.hypot(x - CX, z - statue_z)
            if 9 <= d <= 11.5:
                v.set(x, PL, z, pick([BRICK, 'minecraft:polished_andesite'], x, z))
    # moss gardens at the sides
    for gx0, gx1 in ((7, 17), (35, 45)):
        for x in range(gx0, gx1 + 1):
            for z in range(26, 45):
                if min(x - gx0, gx1 - x, z - 26, 44 - z) >= 0:
                    inner = min(x - gx0, gx1 - x, z - 26, 44 - z) >= 1
                    v.set(x, PL, z, 'minecraft:moss_block' if inner else 'minecraft:mossy_cobblestone')
                    if inner and h01(x, z, 7) > 0.62:
                        v.set(x, PL + 1, z, pick(['minecraft:short_grass', 'minecraft:fern', 'minecraft:moss_carpet', 'minecraft:azalea'], x, z, 3))
    for tx, tz in ((10, 32), (14, 40), (42, 32), (38, 40)):
        cherry_tree(v, tx, PL + 1, tz)
    bamboo_tanzaku(v, 12, PL + 1, 36)
    bamboo_tanzaku(v, 40, PL + 1, 36)
    # ---- lanterns along the main path ---------------------------------------------------------------------------------------------------------------
    for zl in (44, 24):
        for sx in (-1, 1):
            ishidoro(v, CX + sx * 6, zl, PL + 1)
    # ---- the statue plinth and Jirachi -------------------------------------------------------------------------------------------------------------
    plinth(v, CX, statue_z)
    jirachi(v, CX, statue_z, PL + 6)
    # ---- the hall ------------------------------------------------------------------------------------------------------------------------------------
    hall(v)
    temizuya(v, 9, 14)
    v.connect()
    return v


def plinth(v, cx, cz):
    """A round, three-step plinth with a gold ring and four lamps."""
    for i, (r, mat) in enumerate(((7.2, 'minecraft:stone_bricks'), (5.8, 'minecraft:polished_andesite'), (4.4, 'minecraft:smooth_stone'))):
        y = PL + 1 + i
        for x in range(cx - 8, cx + 9):
            for z in range(cz - 8, cz + 9):
                d = math.hypot(x - cx, z - cz)
                if d <= r:
                    v.set(x, y, z, mat)
                    if i == 0 and d > r - 1.1:
                        v.set(x, y, z, pick([BRICK, MOSSY], x, z))
    for x in range(cx - 8, cx + 9):
        for z in range(cz - 8, cz + 9):
            d = math.hypot(x - cx, z - cz)
            if 3.0 <= d <= 3.7:
                v.set(x, PL + 4, z, 'minecraft:gold_block' if False else 'minecraft:smooth_stone')
            if 3.7 < d <= 4.4:
                v.set(x, PL + 3, z, 'minecraft:polished_andesite')
    for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        x, z = cx + sx * 6, cz + sz * 6
        for y in range(PL + 1, PL + 4):
            v.set(x, y, z, 'minecraft:stone_brick_wall')
        v.set(x, PL + 4, z, 'minecraft:lantern[hanging=false,waterlogged=false]')


def jirachi(v, cx, cz, y0):
    """A floating Jirachi of white stone: round body, big head with closed eyes, a golden star crown, long dangling arms with gold hands, and a glowing third eye."""
    # local frame: (u, w, t) = (x - cx, y - y0, z - cz); the face looks toward +z

    def ell(u, w, t, c, r):
        return math.sqrt(((u - c[0]) / r[0]) ** 2 + ((w - c[1]) / r[1]) ** 2 + ((t - c[2]) / r[2]) ** 2) - 1.0

    def seg(p, a, b, ra, rb):
        """Distance to a tapered capsule from a to b (radius ra at a, rb at b), minus its radius."""
        ax, ay, az = a
        bx, by, bz = b
        dx, dy, dz = bx - ax, by - ay, bz - az
        l2 = dx * dx + dy * dy + dz * dz
        t = max(0.0, min(1.0, ((p[0] - ax) * dx + (p[1] - ay) * dy + (p[2] - az) * dz) / l2)) if l2 else 0
        qx, qy, qz = ax + dx * t, ay + dy * t, az + dz * t
        return math.dist(p, (qx, qy, qz)) - (ra + (rb - ra) * t)

    body_c, body_r = (0.0, 3.8, 0.0), (3.5, 3.2, 3.1)
    head_c, head_r = (0.0, 9.8, 0.2), (4.4, 3.7, 3.8)
    crown_parts = []
    for sgn in (-1, 1):
        crown_parts.append(((sgn * 3.6, 10.6, -0.6), (sgn * 12.0, 13.4, -0.6), 1.5, 0.0))         # the long side points
    crown_parts.append(((0.0, 12.2, -0.9), (0.0, 16.4, -0.9), 1.4, 0.0))                          # the top point
    arm_parts = []
    for sgn in (-1, 1):
        arm_parts.append(((sgn * 3.6, 5.6, 0.2), (sgn * 6.4, 1.6, 0.8), 1.15, 0.9))
    boxm = (-14, -2, -14, 14, 22, 14)

    def region(u, w, t):
        """Which part of the statue a cell centre is in: 'body', 'head', 'crown', 'arm', 'hand', 'foot' or None."""
        p = (u, w, t)
        best = None
        if ell(u, w, t, body_c, body_r) <= 0:
            best = 'body'
        if ell(u, w, t, head_c, head_r) <= 0:
            best = 'head'
        for a, b, ra, rb in crown_parts:
            if seg(p, a, b, ra, rb) <= 0:
                best = 'crown'
        for a, b, ra, rb in arm_parts:
            if seg(p, a, b, ra, rb) <= 0:
                best = 'arm'
        for sgn in (-1, 1):
            if ell(u, w, t, (sgn * 6.7, 1.0, 0.9), (1.7, 1.4, 1.5)) <= 0:
                best = 'hand'
            if ell(u, w, t, (sgn * 1.9, 0.4, 0.6), (1.4, 1.3, 1.4)) <= 0:
                best = 'foot'
        return best
    cells = {}
    for x in range(cx - 14, cx + 15):
        for y in range(y0 - 1, y0 + 22):
            for z in range(cz - 14, cz + 15):
                r = region(x - cx, y - y0, z - cz)
                if r:
                    cells[(x, y, z)] = r
    for (x, y, z), r in cells.items():
        u, w, t = x - cx, y - y0, z - cz
        n = h01(x, y, z, 5)
        if r in ('crown', 'hand'):
            mat = 'minecraft:gold_block' if n > 0.12 else 'minecraft:raw_gold_block'
        elif r == 'foot':
            mat = 'minecraft:smooth_quartz'
        else:
            mat = 'minecraft:smooth_quartz' if n > 0.3 else 'minecraft:calcite'
        v.set(x, y, z, mat)
    # the face: closed eyes (two short dark arcs) on the front of the head, and the third eye on the belly
    def front_z(x, y):
        zs = [z for (xx, yy, z), r in cells.items() if xx == x and yy == y and r in ('head', 'body')]
        return max(zs) if zs else None
    for sgn in (-1, 1):
        for du, dw in ((2, 0), (3, 0)):
            x, y = cx + sgn * du, y0 + 9 + dw
            fz = front_z(x, y)
            if fz is not None:
                v.set(x, y, fz, 'minecraft:black_concrete')
        x, y = cx + sgn * 4, y0 + 7
        fz = front_z(x, y)
        if fz is not None:
            v.set(x, y, fz, 'minecraft:pink_terracotta')                  # cheeks
    for dw in (3, 4, 5):
        fz = front_z(cx, y0 + dw)
        if fz is not None:
            v.set(cx, y0 + dw, fz, 'minecraft:sea_lantern' if dw != 4 else 'minecraft:glowstone')
            for sgn in (-1, 1):
                fz2 = front_z(cx + sgn, y0 + dw)
                if fz2 is not None and dw == 4:
                    v.set(cx + sgn, y0 + dw, fz2, 'minecraft:gold_block')
    # a halo of floating lights under it
    for ang in range(0, 360, 45):
        x = cx + round(math.cos(math.radians(ang)) * 3)
        z = cz + round(math.sin(math.radians(ang)) * 3)
        v.set(x, y0 - 1, z, 'minecraft:end_rod[facing=down]')


def hall(v):
    """The shrine hall: a raised stone base, red pillars with white wall panels and lattice windows, an open centre bay, a low skirt roof, a white clerestory and a hip roof of deepslate tile."""
    bx0, bx1, bz0, bz1 = 14, 38, 6, 25
    x0, x1, z0, z1 = 18, 34, 10, 20
    for x in range(bx0, bx1 + 1):
        for z in range(bz0, bz1 + 1):
            edge = min(x - bx0, bx1 - x, z - bz0, bz1 - z) == 0
            v.set(x, PL + 1, z, pick([BRICK, BRICK, MOSSY], x, z) if edge else BRICK)
            v.set(x, PL + 2, z, 'minecraft:stone_bricks' if edge else 'minecraft:polished_andesite')
    fl = PL + 3                                                            # first air layer inside the hall
    for x in range(x0, x1 + 1):                                            # the floor: spruce with a dark border and a red runner
        for z in range(z0, z1 + 1):
            border = min(x - x0, x1 - x, z - z0, z1 - z) == 0
            v.set(x, PL + 2, z, 'minecraft:dark_oak_planks' if border else pick(['minecraft:spruce_planks', 'minecraft:spruce_planks', 'minecraft:birch_planks'], x, z))
            if abs(x - CX) <= 1 and not border:
                v.set(x, fl, z, 'minecraft:red_carpet')
    ceiling = fl + 6
    pil_x = [18, 22, 26, 30, 34]
    pil_z = [10, 15, 20]
    for px in pil_x:
        for pz in (z0, z1):
            box_pillar(v, px, pz, fl, ceiling - 1)
            v.set(px, fl - 1, pz, BLACK)
    for pz in pil_z:
        for px in (x0, x1):
            box_pillar(v, px, pz, fl, ceiling - 1)
    trap = lambda f: f'minecraft:spruce_trapdoor[facing={f},half=bottom,open=true,powered=false,waterlogged=false]'
    for y in range(fl, ceiling):
        low = y - fl < 3
        for x in range(x0, x1 + 1):                                        # the back wall
            if x not in pil_x:
                v.set(x, y, z0, 'minecraft:white_concrete')
        for z in range(z0, z1 + 1):                                        # the side walls: panel, lattice, panel
            if z not in pil_z:
                panel = y - fl < 2 or y - fl >= 5
                v.set(x0, y, z, 'minecraft:white_concrete' if panel else trap(EAST))
                v.set(x1, y, z, 'minecraft:white_concrete' if panel else trap(WEST))
        for x in range(x0, x1 + 1):                                        # the front: panels and lattice in the side bays, the centre open
            if x not in pil_x and abs(x - CX) > 2:
                v.set(x, y, z1, 'minecraft:white_concrete' if low else 'minecraft:spruce_fence')
    for x in range(x0, x1 + 1):                                            # the dark tie beam (nuki) and the ceiling
        for z in (z0, z1):
            v.set(x, ceiling - 2, z, BLACK)
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            v.set(x, ceiling - 2, z, BLACK)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            v.set(x, ceiling, z, 'minecraft:spruce_planks' if (x + z) % 5 else 'minecraft:dark_oak_planks')
    for x in range(x0 - 1, x1 + 2):                                        # the beam ends under the eave
        for z in (z0 - 1, z1 + 1):
            v.set(x, ceiling - 1, z, 'minecraft:dark_oak_fence' if False else BLACK)
    # the skirt (three layers), the white clerestory, and the main hip roof
    layers = 0
    for i in range(3):
        a, b, c, d = x0 - 3 + i, z0 - 3 + i, x1 + 3 - i, z1 + 3 - i
        for x in range(a, c + 1):
            for z in range(b, d + 1):
                if not (x in (a, c) or z in (b, d)):
                    continue
                corner = x in (a, c) and z in (b, d)
                if corner:
                    f, s = {(a, b): (EAST, 'outer_right'), (c, b): (WEST, 'outer_left'), (a, d): (EAST, 'outer_left'), (c, d): (WEST, 'outer_right')}[(x, z)]
                else:
                    f, s = (EAST if x == a else WEST if x == c else SOUTH if z == b else NORTH), 'straight'
                v.set(x, ceiling - 1 + i, z, stairs(TILE, f, 'bottom', s))
    for x in range(x0 - 1, x1 + 2):                                        # clerestory: white walls with a dark band
        for z in range(z0 - 1, z1 + 2):
            if x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1):
                v.set(x, ceiling + 2, z, 'minecraft:white_concrete')
                v.set(x, ceiling + 3, z, BLACK)
    for x in range(x0 - 1, x1 + 2):                                        # a lit lattice in the clerestory's front and back
        for z in (z0 - 1, z1 + 1):
            if (x - x0) % 4 == 1:
                v.set(x, ceiling + 2, z, trap(SOUTH if z == z1 + 1 else NORTH))
    n = hip_roof(v, x0 - 2, z0 - 2, x1 + 2, z1 + 2, ceiling + 4, TILE)
    ridge_y = ceiling + 4 + n - 1
    zc = (z0 + z1) // 2
    for xe in (x0 - 2 + n - 1, x1 + 2 - (n - 1)):                         # gold finials at the ridge ends
        v.set(xe, ridge_y + 1, zc, 'minecraft:gold_block')
        v.set(xe, ridge_y + 2, zc, 'minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]')
    # inside: hanging lanterns, the dais, the altar
    for x in (22, 30):
        for z in (13, 18):
            v.set(x, ceiling - 1, z, 'minecraft:chain[axis=y,waterlogged=false]')
            v.set(x, ceiling - 2, z, 'minecraft:lantern[hanging=true,waterlogged=false]')
    for x in range(CX - 3, CX + 4):
        for z in range(z0 + 1, z0 + 5):
            v.set(x, fl, z, 'minecraft:polished_andesite')
    for x in range(CX - 2, CX + 3):
        v.set(x, fl, z0 + 5, stairs('polished_andesite', NORTH)) if abs(x - CX) <= 2 else None
    v.station('wager_altar', CX, fl + 1, z0 + 3, SOUTH)
    # steps up to the hall, the offering box and the bell
    for z, top in ((bz1 + 1, PL + 1), (bz1 + 2, PL)):
        for x in range(CX - 3, CX + 4):
            v.set(x, top, z, stairs('stone_brick', NORTH))
            for y in range(PL - 1 if z == bz1 + 2 else PL, top):
                v.set(x, y, z, BRICK)
    v.set(CX, fl, z1 + 2, 'minecraft:barrel[facing=up,open=false]')
    v.set(CX, ceiling - 1, z1, 'minecraft:bell[attachment=ceiling,facing=north,powered=false]')
    for sx in (-1, 1):
        ishidoro(v, CX + sx * 9, bz1 + 4, PL + 1)
    for sx in (-1, 1):                                                     # lanterns on the front pillars
        for px in (22, 30):
            v.set(CX + sx * abs(px - CX), ceiling - 3, z1 + 1, 'minecraft:lantern[hanging=true,waterlogged=false]')


def temizuya(v, cx, cz):
    """The purification pavilion: four posts, a small hip roof, a stone basin."""
    for sx in (-2, 2):
        for sz in (-2, 2):
            for y in range(PL + 1, PL + 5):
                v.set(cx + sx, y, cz + sz, mc('stripped_spruce_log', axis='y'))
    hip_roof(v, cx - 3, cz - 3, cx + 3, cz + 3, PL + 5, TILE)
    v.set(cx, PL + 1, cz, 'minecraft:water_cauldron[level=3]')
    for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.set(cx + sx, PL + 1, cz + sz, slab('stone_brick', 'bottom'))
    v.set(cx, PL + 3, cz, 'minecraft:chain[axis=y,waterlogged=false]')
    v.set(cx, PL + 2, cz, 'minecraft:lantern[hanging=true,waterlogged=false]')


def main():
    v = build()
    OUT.mkdir(parents=True, exist_ok=True)
    n = v.write(OUT / 'wishing_shrine.nbt', OUT / 'wishing_shrine.stations.json', anchor=(CX, GY, Z - 1))
    print(f'wishing_shrine: {n} blocks, palette {len(v.palette)}, size {v.size}')
    if '--preview' in sys.argv:
        import preview
        sc = preview.Scene(v, ground=GY)
        base = pathlib.Path('L:/claude-cobbleraids-work/tmp')
        views = {'shrine_front': ((CX + 36, 36, 118), (CX, 24, 42), 52), 'shrine_stairs': ((CX + 20, 24, 96), (CX, 18, 56), 50),
                 'shrine_statue': ((CX + 18, 30, 62), (CX, 28, 36), 46), 'shrine_hall': ((CX - 30, 30, 62), (CX, 24, 14), 50),
                 'shrine_air': ((CX + 55, 70, 100), (CX, 18, 36), 52)}
        which = [a for a in sys.argv if a.startswith('--view=')]
        for name, (eye, tgt, fov) in views.items():
            if which and f'--view={name}' not in which:
                continue
            preview.render(sc, str(base / f'{name}.png'), eye, tgt, fov=fov, size=(1000, 700), time='night' if '--night' in sys.argv else 'day')
            print('rendered', name)


if __name__ == '__main__':
    main()
