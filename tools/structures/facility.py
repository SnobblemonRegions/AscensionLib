#!/usr/bin/env python3
"""The Professor's research facility: a forecourt, an atrium under a Poke Ball dome that holds the Request Desk, a gallery wing and a wing of bays for players'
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
TRIM = 'minecraft:quartz_pillar'
PLINTH = 'minecraft:polished_andesite'
RED = 'minecraft:red_concrete'                 # the trim and the Poke Ball's red
ROOF = 'minecraft:red_nether_bricks'           # roofs and the dome: stairs and slabs exist for it (red_nether_brick)
BLACK = 'minecraft:black_concrete'
WHITE = 'minecraft:white_concrete'
LIT_BULB = 'minecraft:sea_lantern'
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
    boards(v)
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
                v.set(x, GY - 1, z, RED)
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


def wings(v):
    """A west gallery and an east wing of bench bays; each a long low hall with a hip roof of copper, joined to the atrium by an arch in the shared wall."""
    for west in (True, False):
        x0, x1 = (2, 10) if west else (30, 38)
        z0, z1 = 7, 28
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                edge = min(x - x0, x1 - x, z - z0, z1 - z) == 0
                v.set(x, GY - 1, z, PLINTH if edge else ('minecraft:birch_planks' if west else 'minecraft:smooth_stone'))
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
                    elif y == GY + 6:
                        v.set(x, y, z, RED)
                    elif GY + 2 <= y <= GY + 4 and (x in (x0, x1) and z % 5 in (3, 4) or z in (z0, z1) and x % 4 in (3, 0)):
                        v.set(x, y, z, 'minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]')
                    else:
                        v.set(x, y, z, WALL)
        for x in range(x0, x1 + 1):                                        # the ceiling, with a copper cornice, then the hip roof
            for z in range(z0, z1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                v.set(x, GY + 7, z, ROOF if edge else 'minecraft:spruce_planks')
        hip_roof(v, x0 - 1, z0 - 1, x1 + 1, z1 + 1, GY + 7, 'red_nether_brick')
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
            v.set(ax, GY + 5, CZ + dz, 'minecraft:quartz_pillar[axis=z]')
        door_x = (x0 + x1) // 2                                              # an iron door on the south side
        for dx in (0, 1):
            hinge = 'left' if dx == 0 else 'right'
            v.set(door_x + dx, GY, z1, f'minecraft:iron_door[facing=south,half=lower,hinge={hinge},open=false,powered=false]')
            v.set(door_x + dx, GY + 1, z1, f'minecraft:iron_door[facing=south,half=upper,hinge={hinge},open=false,powered=false]')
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
        v.station('research_bench', 34, GY, zc, WEST)                       # the bay's Research Bench, facing the arch
        sign(v, 31, GY + 2, zc, EAST, ['BENCH BAY', f'No. {i + 1}', 'Field research', 'Study here'])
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
    # floor: a Poke Ball medallion (red above, white below, a black seam, a white button), a red ring, white quartz with eight grey spokes, a stone border
    for x in range(cx - R - 1, cx + R + 2):
        for z in range(cz - R - 1, cz + R + 2):
            d = math.hypot(x - cx, z - cz)
            if d > R + 0.5:
                continue
            ang = math.degrees(math.atan2(z - cz, x - cx)) % 360
            spoke = min(ang % 45, 45 - ang % 45) < 4.5 and 4.0 < d < 7.2
            if d <= 2.6:
                if d <= 1.1:
                    m = WHITE
                elif d <= 1.7:
                    m = BLACK
                elif z == cz:
                    m = BLACK
                else:
                    m = RED if z < cz else WHITE
            elif 3.4 <= d < 4.0:
                m = RED
            elif 7.2 <= d <= 8.4:
                m = RED
            elif d > 8.4:
                m = 'minecraft:light_gray_concrete'
            elif spoke:
                m = 'minecraft:light_gray_concrete'
            else:
                m = 'minecraft:smooth_quartz'
            v.set(x, GY - 1, z, m)
    # pillars (quartz trim) every 22.5 degrees on the ring, wall windows between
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
                v.set(x, GY + H - 1, z, ROOF)
                v.set(x, GY, z, PLINTH)
    # the dome is a Poke Ball: a red shell, a black seam at its foot, and on the front a white button in a black ring; stairs on every terrace rim smooth it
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
                elev = math.degrees(math.asin(min(1.0, ny / n)))
                mat = BLACK if y == base_y else ROOF
                r = math.hypot(x - cx, (y - base_y) - 0.5)                     # the button sits on the seam, seen from the south
                if z > cz + 4 and r <= 2.8:
                    mat = WHITE if r <= 1.7 else BLACK
                    if r <= 0.7:
                        mat = 'minecraft:light_gray_concrete'
                if abs(x - cx) <= 1 and abs(z - cz) <= 1 and elev > 70:
                    mat = 'minecraft:glass'
                cells[(x, y, z)] = mat
    for (x, y, z), mat in cells.items():                                       # the exposed rim of each terrace becomes a stair, halving the step
        if mat == ROOF and (x, y + 1, z) not in cells and y > base_y:
            dx, dz = cx - x, cz - z
            f = (EAST if dx > 0 else WEST) if abs(dx) >= abs(dz) else (SOUTH if dz > 0 else NORTH)
            out = vox.OPP[f]
            ox, oz = x + vox.DIRV[out][0], z + vox.DIRV[out][1]
            if (ox, y, oz) not in cells:
                mat = stairs('red_nether_brick', f)
        v.set(x, y, z, mat)
    for x in range(cx - 4, cx + 5):                                            # the button carries on down the drum's front wall
        for z in range(cz + 8, cz + 13):
            for y in range(base_y - 4, base_y):
                if v.get(x, y, z) == WALL:
                    r = math.hypot(x - cx, (y - base_y) - 0.5)
                    if r <= 2.8:
                        v.set(x, y, z, 'minecraft:light_gray_concrete' if r <= 0.7 else WHITE if r <= 1.7 else BLACK)
    top = base_y + 12
    for y in range(top - 2, top + 3):
        v.set(cx, y, cz, 'minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]' if y >= top else WHITE)
    for dz2, dx2 in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if v.get(cx + dx2, top - 2, cz + dz2) in (None, 'minecraft:air'):
            v.set(cx + dx2, top - 2, cz + dz2, ROOF)
    Rd = 14        # the chain runs up to the oculus
    # hanging chandelier: chains and a ring of lanterns on a quartz hoop
    for y in range(GY + 5, base_y + 8):
        v.set(cx, y, cz, 'minecraft:chain[axis=y,waterlogged=false]')
    for k in range(8):
        a = math.radians(k * 45)
        lx, lz = round(cx + math.cos(a) * 3), round(cz + math.sin(a) * 3)
        v.set(lx, GY + 5, lz, 'minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]')
        v.set(lx, GY + 4, lz, 'minecraft:lantern[hanging=true,waterlogged=false]')
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.set(cx + dx, GY + 5, cz + dz, 'minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]')
    v.set(cx, GY + 5, cz, LIT_BULB)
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
            v.set(x, y, z, 'minecraft:red_concrete' if y == GY + 1 else 'minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]')
        v.set(x, GY + 3, z, 'minecraft:lantern[hanging=false,waterlogged=False]'.lower())
    # the south opening of the ring, five wide
    for x in range(cx - 2, cx + 3):
        for z in range(cz + R - 1, cz + R + 4):
            for y in range(GY, GY + 5):
                v.set(x, y, z, 'minecraft:air')
    # a red runner from the door to the dais
    for z in range(cz + 4, cz + R + 6):                                        # from the door to the medallion
        for x in (cx - 1, cx, cx + 1):
            v.set(x, GY, z, 'minecraft:red_carpet')


def boards(v):
    """The Professor's two boards on the atrium's side walls: a black panel (5 wide, 4 tall) in a red frame, with a text display over each (ascensionlib research/ResearchBoard).
    West shows the studies running on the server and the daily goal, east the top researchers; both are filled in live by the mod, so the panel itself is just dark glass."""
    for x, kind, facing in ((CX - 9, 'research_board_studies', EAST), (CX + 9, 'research_board_leaders', WEST)):
        for z in range(CZ - 3, CZ + 4):
            for y in range(GY, GY + 6):
                edge = z in (CZ - 3, CZ + 3) or y in (GY, GY + 5)
                v.set(x, y, z, RED if edge else BLACK)
        v.set(x, GY + 5, CZ, 'minecraft:red_concrete')
        v.prop(kind, x, GY + 2, CZ, facing)


def foyer(v):
    """The porch in front of the atrium's south opening: a red-roofed foyer with steps, two pillars and a sign."""
    cx = CX
    z0, z1 = CZ + R, CZ + R + 5
    for x in range(cx - 5, cx + 6):
        for z in range(z0, z1 + 1):
            v.set(x, GY - 1, z, PLINTH if (x + z) % 2 else 'minecraft:stone_bricks')
    for sx in (-4, 4):
        for sz in (z0 + 1, z1):
            for y in range(GY, GY + 6):
                v.set(cx + sx, y, sz, TRIM + '[axis=y]')
    for x in range(cx - 5, cx + 6):                                             # a red porch roof with a red fascia
        for z in range(z0, z1 + 2):
            v.set(x, GY + 6, z, RED if z == z1 + 1 else ROOF)
        v.set(x, GY + 7, z1 + 1, slab('red_nether_brick', 'bottom'))
    for dx in range(-4, 5):
        v.set(cx + dx, GY + 5, z1, 'minecraft:quartz_pillar[axis=x]')
    for dx in (-2, 2):
        v.set(cx + dx, GY + 4, z1, 'minecraft:lantern[hanging=true,waterlogged=false]')
    for dx in range(-4, 5):                                                     # the steps down to the forecourt
        v.set(cx + dx, GY - 1, z1 + 1, stairs('stone_brick', SOUTH))
        v.set(cx + dx, GY - 1, z1 + 2, 'minecraft:stone_bricks')
        v.set(cx + dx, GY - 2, z1 + 2, 'minecraft:stone_bricks')
    for dx, text in ((-2, ["PROFESSOR'S"]), (0, ['RESEARCH']), (2, ['FACILITY'])):  # the name, on the lintel's face
        sign(v, cx + dx, GY + 5, z1 + 1, SOUTH, [''] + text + ['Open to all'] if dx == 0 else [''] + text)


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
                 'fac_atrium': ((CX, 6, 30), (CX, 4, 6), 70), 'fac_side': ((CX - 50, 14, 40), (CX, 6, 22), 50),
                 'fac_south': ((CX, 7, 10), (CX, 5, 27), 74), 'fac_east': ((CX - 8, 6, 17), (CX + 9, 5, 17), 80)}
        which = [a for a in sys.argv if a.startswith('--view=')]
        for name, (eye, tgt, fov) in views.items():
            if which and f'--view={name}' not in which:
                continue
            preview.render(sc, str(base / f'{name}.png'), eye, tgt, fov=fov, size=(1000, 700), time='night' if '--night' in sys.argv else 'day')
            print('rendered', name)


if __name__ == '__main__':
    main()
