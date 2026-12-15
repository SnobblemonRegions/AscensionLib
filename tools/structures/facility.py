#!/usr/bin/env python3
"""The Professor's research facility: a courtyard, a copper-domed observatory atrium that holds the Request Desk, a gallery wing and a wing of bays for players'
Research Benches.

    py -3 tools/structures/facility.py            writes data/ascensionlib/structure/professor_facility.nbt (+ .stations.json)
    py -3 tools/structures/facility.py --preview  also renders previews (add --night, --view=<name>)

The entrance faces south (+z). GY is the first air layer above the ground; everything below it is foundation. The palette is the desk's: copper, steel, cork,
cream paper, warm lamps.
"""
import hashlib
import math
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import nbt
import vox
from vox import stairs, slab, mc, NORTH, EAST, SOUTH, WEST
from shrine import hip_roof

X, Y, Z = 41, 30, 46
GY = 3
CX = 20
CZ = 17                                  # the atrium's centre
R = 9                                    # its inner radius
OUT = pathlib.Path(__file__).resolve().parents[2] / 'ascensionlib/src/main/resources/data/ascensionlib/structure'

WALL = 'minecraft:smooth_quartz'
TRIM = 'minecraft:stripped_spruce_log'
PLINTH = 'minecraft:polished_andesite'
COPPER = 'minecraft:cut_copper'
TEAL = 'minecraft:oxidized_cut_copper'
WEATH = 'minecraft:weathered_cut_copper'
LIT_BULB = 'minecraft:copper_bulb[lit=true,powered=false]'
CORK = 'minecraft:jungle_planks'


def h01(*a):
    return int(hashlib.md5(repr(a).encode()).hexdigest()[:8], 16) / 0x100000000


def pick(options, *a):
    return options[int(h01(*a) * len(options)) % len(options)]


def sign(v, x, y, z, facing, lines, wall=True, material='spruce'):
    """A waxed sign with text (up to four lines)."""
    text = [f'{{"text":"{t}"}}' for t in (lines + ['', '', '', ''])[:4]]
    empty = ['{"text":""}'] * 4
    data = {'id': 'minecraft:sign', 'is_waxed': nbt.Byte(1),
            'front_text': {'messages': text, 'color': 'black', 'has_glowing_text': nbt.Byte(0)},
            'back_text': {'messages': empty, 'color': 'black', 'has_glowing_text': nbt.Byte(0)}}
    v.set(x, y, z, f'minecraft:{material}_wall_sign[facing={facing},waterlogged=false]', data)


def ring_z(x):
    """The z of the atrium's inner wall (north side) at column x."""
    return CZ - math.sqrt(max(0.0, (R + 0.5) ** 2 - (x - CX) ** 2))


def build():
    v = vox.Voxels(X, Y, Z)
    for x in range(X):
        for z in range(Z):
            for y in range(0, GY):
                v.set(x, y, z, 'minecraft:stone' if y < GY - 1 else 'minecraft:grass_block[snowy=false]')
            for y in range(GY, Y):
                v.set(x, y, z, 'minecraft:air')
    courtyard(v)
    wings(v)
    atrium(v)
    foyer(v)
    v.connect()
    return v


def courtyard(v):
    # paved forecourt with a curved path, hedges, lamps and a sign
    for x in range(2, 39):
        for z in range(33, 45):
            v.set(x, GY - 1, z, 'minecraft:grass_block[snowy=false]')
    for z in range(31, 46):
        half = 3 if z < 40 else 3 + (z - 39) // 2
        for x in range(CX - half, CX + half + 1):
            edge = abs(x - CX) >= half
            v.set(x, GY - 1, z, 'minecraft:polished_andesite' if edge else pick([PLINTH, 'minecraft:stone_bricks', PLINTH, 'minecraft:smooth_stone'], x, z))
    for x in range(CX - 2, CX + 3):
        for z in range(31, 46):
            if z % 4 == 0:
                v.set(x, GY - 1, z, COPPER)
    for side in (-1, 1):                                                   # hedges and lamp posts along the path
        for z in range(33, 45, 1):
            x = CX + side * 8
            if z % 6 == 3:
                for y in range(GY, GY + 4):
                    v.set(x, y, z, 'minecraft:spruce_fence')
                v.set(x, GY + 4, z, 'minecraft:lantern[hanging=false,waterlogged=false]')
            else:
                v.set(x, GY, z, 'minecraft:azalea_leaves[distance=1,persistent=true,waterlogged=false]')
                if h01(x, z) > 0.55:
                    v.set(x, GY + 1, z, 'minecraft:flowering_azalea_leaves[distance=1,persistent=true,waterlogged=false]')
    for side in (-1, 1):                                                   # flower beds and benches
        for x in range(CX + side * 12, CX + side * 17, side):
            for z in range(36, 42):
                v.set(x, GY - 1, z, 'minecraft:moss_block')
                if h01(x, z, 4) > 0.35:
                    v.set(x, GY, z, pick(['minecraft:poppy', 'minecraft:cornflower', 'minecraft:allium', 'minecraft:azure_bluet', 'minecraft:short_grass',
                                           'minecraft:oxeye_daisy', 'minecraft:fern'], x, z))
        for z in (35, 42):
            v.set(CX + side * 10, GY, z, stairs('spruce', WEST if side == 1 else EAST))
    # the signboard: two posts and a spruce board with the facility's name
    for sx in (-5, 5):
        for y in range(GY, GY + 4):
            v.set(CX + sx, y, 43, 'minecraft:stripped_dark_oak_log[axis=y]')
    for x in range(CX - 5, CX + 6):
        v.set(x, GY + 3, 43, 'minecraft:spruce_planks')
    for i, line in enumerate(('PROFESSOR\'S', 'RESEARCH FACILITY')):
        pass
    for x, text in ((CX - 3, ['PROFESSOR\'S', 'RESEARCH']), (CX + 3, ['FACILITY', 'Requests inside'])):
        sign(v, x, GY + 3, 44, SOUTH, ['', text[0], text[1], ''])


def wings(v):
    """A west gallery and an east wing of bench bays; each a long low hall with a hip roof of copper, joined to the atrium by an arch in the shared wall."""
    for west in (True, False):
        x0, x1 = (2, 10) if west else (30, 38)
        z0, z1 = 7, 28
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                edge = min(x - x0, x1 - x, z - z0, z1 - z) == 0
                v.set(x, GY - 1, z, PLINTH if edge else ('minecraft:dark_oak_planks' if west else 'minecraft:smooth_stone'))
        for y in range(GY, GY + 7):
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    if not (x in (x0, x1) or z in (z0, z1)):
                        continue
                    pillar = (x in (x0, x1) and z in (z0, z1)) or (z % 5 == 2 and x in (x0, x1)) or (x % 4 == 2 and z in (z0, z1))
                    if pillar:
                        v.set(x, y, z, TRIM + '[axis=y]')
                    elif y == GY:
                        v.set(x, y, z, PLINTH)
                    elif GY + 2 <= y <= GY + 4 and (x in (x0, x1) and z % 5 in (3, 4) or z in (z0, z1) and x % 4 in (3, 0)):
                        v.set(x, y, z, 'minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]')
                    else:
                        v.set(x, y, z, WALL)
        for x in range(x0, x1 + 1):                                        # the ceiling, with a copper cornice, then the hip roof
            for z in range(z0, z1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                v.set(x, GY + 7, z, WEATH if edge else 'minecraft:spruce_planks')
        hip_roof(v, x0 - 1, z0 - 1, x1 + 1, z1 + 1, GY + 7, 'oxidized_cut_copper')
        for z in range(z0 + 2, z1 - 1, 4):                                  # lit copper bulbs under the ceiling
            v.set(x0 + 1 if west else x1 - 1, GY + 6, z, LIT_BULB)
            v.set((x0 + x1) // 2, GY + 6, z, LIT_BULB)
        ax = x1 if west else x0                                              # the arch through the shared wall into the atrium
        for dz in range(-1, 2):
            for y in range(GY, GY + 5):
                v.set(ax, y, CZ + dz, 'minecraft:air')
        for dz in (-2, 2):
            for y in range(GY, GY + 5):
                v.set(ax, y, CZ + dz, TRIM + '[axis=y]')
        for dz in range(-2, 3):
            v.set(ax, GY + 5, CZ + dz, 'minecraft:stripped_dark_oak_log[axis=z]')
        door_x = (x0 + x1) // 2                                              # a copper door on the south side
        for dx in (0, 1):
            hinge = 'left' if dx == 0 else 'right'
            v.set(door_x + dx, GY, z1, f'minecraft:copper_door[facing=south,half=lower,hinge={hinge},open=false,powered=false]')
            v.set(door_x + dx, GY + 1, z1, f'minecraft:copper_door[facing=south,half=upper,hinge={hinge},open=false,powered=false]')
        v.set(door_x - 1, GY + 2, z1 + 1, 'minecraft:lantern[hanging=false,waterlogged=false]')
    # the gallery: shelves along the wall, display cases, a map table and workshop blocks
    x0, x1 = 2, 10
    for z in range(9, 27):
        if z in range(14, 21):
            continue
        for y in (GY, GY + 1, GY + 2):
            v.set(x0 + 1, y, z, 'minecraft:bookshelf' if y < GY + 2 else 'minecraft:chiseled_bookshelf[facing=east,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=true,slot_3_occupied=true,slot_4_occupied=true,slot_5_occupied=true]')
    for z in range(10, 27, 4):                                              # display cases: a quartz plinth under a glass box
        for x in (5, 7):
            v.set(x, GY, z, 'minecraft:smooth_quartz')
            v.set(x, GY + 1, z, 'minecraft:amethyst_cluster[facing=up,waterlogged=false]' if h01(x, z) > 0.5 else 'minecraft:potted_azalea_bush')
            v.set(x, GY + 2, z, 'minecraft:glass')
            v.set(x, GY + 3, z, 'minecraft:glass')
    for z in range(9, 13):
        v.set(9, GY, z, 'minecraft:cartography_table')
    v.set(9, GY, 23, 'minecraft:loom[facing=west]')
    v.set(9, GY, 24, 'minecraft:fletching_table')
    for z in (12, 24):
        v.set(6, GY + 6, z, 'minecraft:lantern[hanging=true,waterlogged=false]')
    # the east wing: four bench bays on steel pads, split by iron bars, each with its sign
    for i, zc in enumerate((10, 14, 20, 24)):
        for dx in range(-1, 2):
            for dz in range(-1, 2):
                v.set(34 + dx, GY - 1, zc + dz, 'minecraft:smooth_stone' if (dx, dz) != (0, 0) else 'minecraft:polished_andesite')
        for dz in (-2, 2):
            for x in range(32, 37):
                for y in (GY, GY + 1):
                    v.set(x, y, zc + dz, 'minecraft:iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]')
        v.set(34, GY + 5, zc, LIT_BULB)
        sign(v, 31, GY + 2, zc, EAST, ['BENCH BAY', f'No. {i + 1}', 'Place your', 'Research Bench'])
    v.set(37, GY, 17, 'minecraft:barrel[facing=up,open=false]')
    v.set(37, GY + 1, 17, 'minecraft:barrel[facing=up,open=false]')
    v.set(37, GY, 18, 'minecraft:barrel[facing=up,open=false]')


def atrium(v):
    H = 8
    cx, cz = CX, CZ
    # ring wall, then carve the interior
    for x in range(cx - 12, cx + 13):
        for z in range(cz - 12, cz + 13):
            d = math.hypot(x - cx, z - cz)
            if d <= R + 1.6:
                for y in range(GY - 1, GY + H):
                    if d <= R + 0.5:
                        v.set(x, y, z, 'minecraft:air' if y >= GY else v.get(x, y, z))
                    else:
                        v.set(x, y, z, WALL)
                if d <= R + 0.5:
                    pass
    # floor: a medallion. A stone disc, a spruce ring, birch field with eight spruce spokes, a copper ring and a spruce border
    for x in range(cx - R - 1, cx + R + 2):
        for z in range(cz - R - 1, cz + R + 2):
            d = math.hypot(x - cx, z - cz)
            if d > R + 0.5:
                continue
            ang = math.degrees(math.atan2(z - cz, x - cx)) % 360
            spoke = min(ang % 45, 45 - ang % 45) < 4.5 and 4.0 < d < 7.2
            if d <= 2.6:
                m = 'minecraft:polished_andesite' if d > 1.2 else 'minecraft:smooth_quartz'
            elif 3.4 <= d < 4.0 or 8.4 < d:
                m = 'minecraft:spruce_planks'
            elif 7.2 <= d <= 8.4:
                m = COPPER
            elif spoke:
                m = 'minecraft:spruce_planks'
            else:
                m = 'minecraft:birch_planks'
            v.set(x, GY - 1, z, m)
    # pillars (spruce trim) every 22.5 degrees on the ring, wall windows between
    for k in range(16):
        a = math.radians(k * 22.5)
        px, pz = round(cx + math.cos(a) * (R + 1)), round(cz + math.sin(a) * (R + 1))
        for y in range(GY, GY + H):
            v.set(px, y, pz, TRIM + '[axis=y]')
    for k in range(16):
        a = math.radians(k * 22.5 + 11.25)
        px, pz = round(cx + math.cos(a) * (R + 1)), round(cz + math.sin(a) * (R + 1))
        for y in range(GY + 2, GY + 6):
            if v.get(px, y, pz) == WALL:
                v.set(px, y, pz, 'minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]')
    # a floor-to-ceiling cornice band
    for x in range(cx - R - 3, cx + R + 4):
        for z in range(cz - R - 3, cz + R + 4):
            d = math.hypot(x - cx, z - cz)
            if R + 0.5 < d <= R + 1.6:
                v.set(x, GY + H - 1, z, WEATH)
                v.set(x, GY, z, PLINTH)
    # the dome: a tall verdigris-copper shell on the drum, sixteen ribs, one ring of windows, a gold band at its foot and a finial
    Rd = R + 1.8
    Rv = 11.0
    base_y = GY + H
    cells = {}
    for x in range(cx - 13, cx + 14):
        for z in range(cz - 13, cz + 14):
            for y in range(base_y, base_y + 14):
                nx, ny, nz = (x - cx) / Rd, (y - base_y + 0.5) / Rv, (z - cz) / Rd
                n = math.sqrt(nx * nx + ny * ny + nz * nz)
                if not (1.0 - 1.3 / Rd < n <= 1.0):
                    continue
                ang = math.degrees(math.atan2(z - cz, x - cx)) % 360
                rib = min(ang % 45, 45 - ang % 45) < 3.4 and math.hypot(x - cx, z - cz) > 1.8
                elev = math.degrees(math.asin(min(1.0, ny / n)))
                if y == base_y:
                    mat = 'minecraft:waxed_cut_copper'
                elif 26 <= elev <= 40 and not rib:
                    mat = 'minecraft:light_blue_stained_glass'
                elif rib:
                    mat = COPPER
                else:
                    mat = TEAL
                if abs(x - cx) <= 1 and abs(z - cz) <= 1 and elev > 70:
                    mat = 'minecraft:glass'
                cells[(x, y, z)] = mat
    for (x, y, z), mat in cells.items():                                       # the exposed rim of each terrace becomes a stair, halving the step
        if (x, y + 1, z) not in cells and y > base_y and mat != 'minecraft:glass' and 'stained_glass' not in mat:
            dx, dz = cx - x, cz - z
            f = (EAST if dx > 0 else WEST) if abs(dx) >= abs(dz) else (SOUTH if dz > 0 else NORTH)
            out = vox.OPP[f]
            ox, oz = x + vox.DIRV[out][0], z + vox.DIRV[out][1]
            if (ox, y, oz) not in cells:
                mat = stairs(mat.replace('minecraft:', ''), f)
        v.set(x, y, z, mat)
    top = base_y + 12
    for y in range(top - 2, top + 3):
        v.set(cx, y, cz, 'minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]' if y >= top else 'minecraft:waxed_copper_block')
    for dz2, dx2 in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if v.get(cx + dx2, top - 2, cz + dz2) in (None, 'minecraft:air'):
            v.set(cx + dx2, top - 2, cz + dz2, 'minecraft:waxed_cut_copper')
    Rd = 14        # the chain runs up to the oculus
    # hanging chandelier: chains and a ring of lanterns on a copper hoop
    for y in range(GY + 5, base_y + 8):
        v.set(cx, y, cz, 'minecraft:chain[axis=y,waterlogged=false]')
    for k in range(8):
        a = math.radians(k * 45)
        lx, lz = round(cx + math.cos(a) * 3), round(cz + math.sin(a) * 3)
        v.set(lx, GY + 5, lz, 'minecraft:waxed_cut_copper_slab[type=bottom,waterlogged=false]')
        v.set(lx, GY + 4, lz, 'minecraft:lantern[hanging=true,waterlogged=false]')
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.set(cx + dx, GY + 5, cz + dz, 'minecraft:waxed_cut_copper_slab[type=bottom,waterlogged=false]')
    v.set(cx, GY + 5, cz, 'minecraft:copper_bulb[lit=true,powered=false]')
    # the desk dais against the north wall, the cork notice wall behind it, bookshelves and the station
    for x in range(cx - 5, cx + 6):
        z0 = math.ceil(ring_z(x))
        for z in range(z0, z0 + 5):
            if math.hypot(x - cx, z - cz) <= R + 0.5:
                v.set(x, GY, z, 'minecraft:stone_bricks' if (x + z) % 3 else 'minecraft:polished_andesite')
    for x in range(cx - 5, cx + 6):                                          # the step down
        zs = math.ceil(ring_z(x)) + 5
        if math.hypot(x - cx, zs - cz) <= R + 0.5:
            v.set(x, GY, zs, stairs('stone_brick', SOUTH))
    for x in range(cx - 6, cx + 7):                                          # cork wall: planks, a spruce frame, pinned "cards" (open trapdoors)
        z0 = math.ceil(ring_z(x))
        if math.hypot(x - cx, z0 - cz) > R + 0.5:
            continue
        for y in range(GY + 1, GY + 6):
            frame = x in (cx - 6, cx + 6) or y in (GY + 1, GY + 5)
            v.set(x, y, z0, TRIM + '[axis=y]' if frame else CORK)
            if not frame and h01(x, y, 9) > 0.45:
                kind = pick(['birch', 'jungle', 'oak', 'bamboo'], x, y)
                v.set(x, y, z0 + 1, f'minecraft:{kind}_trapdoor[facing=north,half=bottom,open=true,powered=false,waterlogged=false]') if False else None
    for x in range(cx - 6, cx + 7):                                          # cards: thin cream trapdoors on the board
        z0 = math.ceil(ring_z(x))
        if math.hypot(x - cx, z0 - cz) > R + 0.5:
            continue
        for y in range(GY + 2, GY + 5):
            if h01(x, y, 3) > 0.5 and abs(x - cx) <= 5:
                v.set(x, y, z0 + 1, 'minecraft:birch_trapdoor[facing=south,half=bottom,open=true,powered=false,waterlogged=false]')
    for side in (-1, 1):                                                     # bookshelves and lecterns flanking the desk
        for dx in (7, 8):
            x = cx + side * dx
            z0 = math.ceil(ring_z(x))
            if math.hypot(x - cx, z0 - cz) <= R + 0.5:
                for y in range(GY + 1, GY + 4):
                    v.set(x, y, z0, 'minecraft:bookshelf')
        x = cx + side * 5
        z = math.ceil(ring_z(x)) + 2
        v.set(x, GY + 1, z, 'minecraft:lectern[facing=south,has_book=false,powered=false]')
    dz = math.ceil(ring_z(cx)) + 2
    v.station('reclaimer', cx, GY + 1, dz, SOUTH)
    # a copper hoop light over the desk, and lamps on the dais corners
    for sx in (-1, 1):
        x = cx + sx * 4
        z = math.ceil(ring_z(x)) + 4
        for y in range(GY + 1, GY + 3):
            v.set(x, y, z, 'minecraft:copper_block' if y == GY + 1 else 'minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]')
        v.set(x, GY + 3, z, 'minecraft:lantern[hanging=false,waterlogged=False]'.lower())
    # the south opening of the ring, five wide
    for x in range(cx - 2, cx + 3):
        for z in range(cz + R - 1, cz + R + 4):
            for y in range(GY, GY + 5):
                v.set(x, y, z, 'minecraft:air')
    # a cyan runner from the door to the dais
    for z in range(cz - 1, cz + R + 6):
        for x in (cx - 1, cx, cx + 1):
            v.set(x, GY, z, 'minecraft:cyan_carpet')


def foyer(v):
    """The porch in front of the atrium's south opening: a copper-roofed foyer with steps, two pillars and a sign."""
    cx = CX
    z0, z1 = CZ + R, CZ + R + 5
    for x in range(cx - 5, cx + 6):
        for z in range(z0, z1 + 1):
            v.set(x, GY - 1, z, PLINTH if (x + z) % 2 else 'minecraft:stone_bricks')
    for sx in (-4, 4):
        for sz in (z0 + 1, z1):
            for y in range(GY, GY + 6):
                v.set(cx + sx, y, sz, TRIM + '[axis=y]')
    for x in range(cx - 5, cx + 6):
        for z in range(z0, z1 + 2):
            v.set(x, GY + 6, z, COPPER if (x + z) % 4 else WEATH)
        v.set(x, GY + 7, z1 + 1, slab('weathered_cut_copper', 'bottom'))
    for dx in range(-4, 5):
        v.set(cx + dx, GY + 5, z1, 'minecraft:stripped_dark_oak_log[axis=x]')
    for dx in (-2, 2):
        v.set(cx + dx, GY + 4, z1, 'minecraft:lantern[hanging=true,waterlogged=false]')
    for dx in range(-4, 5):                                                     # the steps down to the forecourt
        v.set(cx + dx, GY - 1, z1 + 1, stairs('stone_brick', SOUTH))
        v.set(cx + dx, GY - 1, z1 + 2, 'minecraft:stone_bricks')
        v.set(cx + dx, GY - 2, z1 + 2, 'minecraft:stone_bricks')
    for sx in (-1, 1):
        sign(v, cx + sx * 6, GY + 2, z0 + 1, SOUTH, ['', 'PROFESSOR', 'Open to all', ''])


def main():
    v = build()
    OUT.mkdir(parents=True, exist_ok=True)
    n = v.write(OUT / 'professor_facility.nbt', OUT / 'professor_facility.stations.json', anchor=(CX, GY, Z - 1))
    print(f'professor_facility: {n} blocks, palette {len(v.palette)}, size {v.size}')
    if '--preview' in sys.argv:
        import preview
        sc = preview.Scene(v, ground=GY)
        base = pathlib.Path('L:/claude-cobbleraids-work/tmp')
        views = {'fac_front': ((CX + 34, 22, 78), (CX, 8, 20), 50), 'fac_air': ((CX + 60, 56, 70), (CX, 6, 20), 48),
                 'fac_atrium': ((CX, 6, 30), (CX, 4, 6), 70), 'fac_side': ((CX - 50, 14, 40), (CX, 6, 22), 50)}
        which = [a for a in sys.argv if a.startswith('--view=')]
        for name, (eye, tgt, fov) in views.items():
            if which and f'--view={name}' not in which:
                continue
            preview.render(sc, str(base / f'{name}.png'), eye, tgt, fov=fov, size=(1000, 700), time='night' if '--night' in sys.argv else 'day')
            print('rendered', name)


if __name__ == '__main__':
    main()
