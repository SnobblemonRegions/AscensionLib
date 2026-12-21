"""The fifteen islands a Rock expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/rock/<name>.nbt. Run `python tools/atlas_rock.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A canyon country under the day sky: banded
terracotta, red sandstone, granite, andesite and stone brick. Nothing here holds items and nothing burns; there are no ores (a placed ore could be
mined for an item), no sand or gravel on show (they fall), and the light is lanterns and torches. The finale is the Monolith, a banded stone
spire with a stair up its flank to the ledge where the boss waits, a great balanced boulder on top."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

atlas_grass.THIN = atlas_grass.THIN + ('torch', 'iron_bars')

BANDS = ['red_terracotta', 'orange_terracotta', 'yellow_terracotta', 'white_terracotta', 'brown_terracotta', 'terracotta']
ROCK = ['stone', 'andesite', 'granite', 'dripstone_block', 'tuff']
PAVE = 'polished_andesite'
SB, CSB = 'stone_bricks', 'cracked_stone_bricks'
DECOR = ['cobblestone_wall'] * 2 + ['stone_brick_slab[type=bottom]'] * 3 + ['red_sandstone_slab[type=bottom]'] * 2 + ['andesite_slab[type=bottom]'] * 2 \
    + ['dead_bush'] * 2 + ['torch']
GROUND = {'terracotta', 'brown_terracotta', 'orange_terracotta', 'red_terracotta', 'yellow_terracotta', 'white_terracotta', 'stone', 'andesite',
          'granite', 'dripstone_block', 'tuff', 'polished_andesite', 'stone_bricks', 'coarse_dirt', 'dirt', 'red_sandstone', 'cut_red_sandstone',
          'smooth_red_sandstone', 'polished_granite', 'cobblestone', 'mossy_cobblestone', 'bone_block', 'smooth_stone'}


class Canyon(Island):
    """A Grass island's machinery on banded clay."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'terracotta')
        kw.setdefault('soil', 'brown_terracotta')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:                                       # never past the island's own edge, where the unseen fence stands
                continue
            w.put(x, 0, z, floor)
            for y in range(1, height + 1):
                w.clear(x, y, z)


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in."""
    for x, y, z in w.pois:
        if y == 1:
            w.clear(x, y, z)
            w.clear(x, y + 1, z)


def boulder(w, x, z, r, block='stone'):
    y = w.top(x, z)
    if y is None or w[(x, y, z)] not in w.SOFT:
        return False
    w.ball(x, y + 1 + int(r * 0.6), z, r, r * 0.8, block, holes=0.0)
    return True


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a cairn of stacked stones, and the way home behind them."""
    w = Canyon(1101, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'orange_wool'), (10, -9, 'brown_wool'), (-11, 8, 'yellow_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='oak_fence', light='lantern')
    for k, r in enumerate((1.9, 1.5, 1.1, 0.7)):                             # a cairn
        w.ball(4, 2 + k * 2, -9, r, r * 0.8, ['stone', 'andesite', 'granite', 'stone'][k])
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, SB if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two stone posts at the south end
        w.column(x, 14, 1, 4, 'stone_brick_wall')
        w.put(x, 5, 14, 'lantern')
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def monolith():
    """A banded spire of stone with a stair up its flank to the ledge where the boss waits, a great boulder balanced on top."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Canyon(1102, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
               r=20, hills=1.5, depth=16)
    for y in range(1, 40):
        rr = max(3.0, 5.8 - y * 0.07)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    w.put(dx, y, dz, BANDS[(y // 3) % 6] if noise(dx + y, dz, 9, 3) > 0.25 else 'stone')
    w.ball(0, 44, 0, 4.6, 3.4, 'granite')
    w.ball(0, 48, 0, 2.2, 1.8, 'polished_granite')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='stone_brick', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'cut_red_sandstone' if d < 6 else SB)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, SB)
                w.put(x, 16, z, 'cobblestone_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, 'lantern')
    w.line((0, 9, 0), (bx - 2, 14, bz), SB, 1)
    for a in range(0, 360, 72):                                              # fallen slabs leaning on the flank
        t = math.radians(a + 20)
        ex, ez = round(11 * math.cos(t)), round(11 * math.sin(t))
        w.line((round(5 * math.cos(t)), 20, round(5 * math.sin(t))), (ex, 3, ez), 'andesite', 1)
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    keep_clear(w)
    return w


def mesa():
    """A flat-topped hill in stepped terraces, each a different colour of baked clay, with a stair of stone up the front."""
    w = Canyon(1103, paths=roads(1103, [(0, 0), (-4, -6), (-8, -10)]), hills=1.0)
    w.scatter(DECOR, 80)
    cx, cz = -11, -10
    for step, (r, h) in enumerate(((7.2, 2), (5.6, 4), (4.0, 6))):
        for dx in range(-8, 9):
            for dz in range(-8, 9):
                if math.hypot(dx, dz) <= r and (cx + dx, cz + dz) in w.ground and (cx + dx, cz + dz) not in w.road:
                    for y in range(1, h + 1):
                        w.put(cx + dx, y, cz + dz, BANDS[(y + step) % 6])
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def stone_arch():
    """A natural arch, two fat legs and a lintel, with a boulder sitting in its crown and the road passing underneath."""
    w = Canyon(1104, paths=roads(1104), hills=1.2)
    w.scatter(DECOR, 90)
    z0 = -8
    for sx in (-6, 6):
        for dx in (-1, 0, 1):
            for dz in range(-1, 2):
                if (sx + dx, z0 + dz) not in w.road:
                    for y in range(1, 9):
                        w.put(sx + dx, y, z0 + dz, BANDS[(y // 2) % 6])
    for x in range(-7, 8):
        for dz in range(-1, 2):
            h = 9 - (1 if abs(x) < 3 else 0)
            for y in range(h, 11):
                w.put(x, y, z0 + dz, BANDS[(y // 2) % 6])
    w.ball(0, 12, z0, 2.4, 1.9, 'granite')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def balanced_rocks():
    """Stacks of boulders, each smaller than the one below, standing in impossible balance."""
    w = Canyon(1105, paths=roads(1105), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(400):
        if made >= 7:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 2.8):
            continue
        y = w.top(x, z)
        top = y
        for k, r in enumerate((2.2, 1.7, 1.3, 0.9)[: w.r.randint(2, 4)]):
            top += int(r * 1.6) + (1 if k else 0)
            w.ball(x, top, z, r, r * 0.85, ['stone', 'andesite', 'granite', 'stone'][k])
        made += 1
    assert made >= 4, ('too few stacks fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def canyon():
    """Two long walls of banded cliff either side of a dry bed, broken wherever the roads cross."""
    w = Canyon(1106, paths=roads(1106), hills=1.0)
    w.scatter(DECOR, 90)
    for z in range(-15, 16):
        for sx in (-8, 8):
            for dx in (0, 1) if sx > 0 else (-1, 0):
                x = sx + dx
                if (x, z) in w.road or (x, z) not in w.ground:
                    continue
                h = 4 + int(noise(x, z, 5, 2) * 4)
                for y in range(1, h + 1):
                    w.put(x, y, z, BANDS[(y + (z // 4)) % 6])
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def boulder_field():
    """Boulders of every size strewn over the ground, with narrow ways between them."""
    w = Canyon(1107, paths=roads(1107), hills=1.4)
    w.scatter(DECOR, 90)
    placed = []
    for _ in range(600):
        if len(placed) >= 26:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        r = w.r.choice((1.2, 1.6, 2.0, 2.6))
        if math.hypot(x, z) > 15 or not clear_of(w, x, z, r + 1.2) or any(math.hypot(x - a, z - b) < r + c + 1.5 for a, b, c in placed):
            continue
        if boulder(w, x, z, r, w.r.choice(['stone', 'andesite', 'granite'])):
            placed.append((x, z, r))
    assert len(placed) >= 12, ('too few boulders fit', len(placed))
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def stone_quarry():
    """A stepped pit cut into the rock, blocks of stone stacked at its rim, a wooden crane standing over it."""
    w = Canyon(1108, paths=roads(1108), hills=1.0)
    w.scatter(DECOR, 70)
    cx = cz = None
    for _ in range(400):
        x, z = w.r.randint(-13, 13), w.r.randint(-13, 13)
        if math.hypot(x, z) <= 13 and clear_of(w, x, z, 5.8):
            cx, cz = x, z
            break
    assert cx is not None, 'no room for a quarry'
    for dx in range(-7, 8):
        for dz in range(-7, 8):
            d = math.hypot(dx, dz)
            if d <= 4.8:
                depth = int((4.8 - d) / 1.6)
                for y in range(-depth + 1, 6):
                    w.clear(cx + dx, y, cz + dz)
                w.put(cx + dx, -depth, cz + dz, 'stone' if depth < 2 else 'andesite')
            elif d <= 5.8 and (cx + dx + cz + dz) % 3 == 0 and (cx + dx, cz + dz) not in w.road:
                for y in range(1, 3):
                    w.put(cx + dx, y, cz + dz, 'smooth_stone')
    w.column(cx + 5, cz, 1, 9, 'oak_log')                                    # the crane
    w.line((cx + 5, 9, cz), (cx, 9, cz), 'oak_log', 1)
    w.put(cx, 8, cz, 'chain')
    w.put(cx, 7, cz, 'lantern[hanging=true]')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def cave_mouth():
    """A cliff face with a tunnel into it, lanterns on the walls, and the dark going back further than the eye."""
    w = Canyon(1109, paths=roads(1109, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    x0, x1, z0, z1 = 9, 18, -15, -4
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:
                continue
            h = 7 - max(0, abs(z - (z0 + z1) // 2) - 3) // 2
            for y in range(1, h + 1):
                w.put(x, y, z, BANDS[(y // 2) % 6] if (x + y + z) % 5 else 'stone')
    tz = (z0 + z1) // 2
    for x in range(x0 - 1, x1 - 1):                                          # the tunnel, running east
        for dz in range(-1, 2):
            for y in range(0, 4):
                if y == 0:
                    w.put(x, 0, tz + dz, 'stone_bricks')
                else:
                    w.clear(x, y, tz + dz)
    for x in (x0 + 2, x0 + 5):
        w.put(x, 3, tz - 1, 'lantern')
        w.put(x, 3, tz + 1, 'lantern')
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, tz)]
    keep_clear(w)
    return w


def fossil_dig():
    """A dig in progress: string-lined squares, shallow pits with the bones of something huge half out of the earth, and tents."""
    w = Canyon(1110, paths=roads(1110), hills=1.0)
    w.scatter(DECOR, 70)
    for x0, z0, wool in ((-10, -9, 'white_wool'), (10, 9, 'light_gray_wool')):
        if clear_of(w, x0, z0, 4):
            tent(w, x0, z0, wool)
    bx, bz = 4, -12
    for k in range(9):                                                       # a spine and ribs lying in a pit
        x = bx + k * 2
        if clear_of(w, x, bz, 0.8):
            w.put(x, 0, bz, 'bone_block')
            for sz in (-2, -1, 1, 2):
                if clear_of(w, x, bz + sz, 0.6):
                    w.put(x, 0, bz + sz, 'bone_block' if sz in (-1, 1) else 'coarse_dirt')
    for x in range(bx - 1, bx + 18, 3):                                      # a line of posts marking the square
        for z in (bz - 4, bz + 4):
            if clear_of(w, x, z, 0.6):
                w.column(x, z, 1, 2, 'oak_fence')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def stone_circle():
    """A ring of standing stones, some with lintels still across them, round a flat slab with a low stone at its heart."""
    w = Canyon(1111, paths=roads(1111), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for a in range(0, 360, 30):
        x, z = round(10 * math.cos(math.radians(a))), round(10 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 1.4):
            w.column(x, z, 1, 5, 'andesite' if a % 60 else 'stone_bricks')
            if a % 60 == 0:
                x2, z2 = round(10 * math.cos(math.radians(a + 30))), round(10 * math.sin(math.radians(a + 30)))
                if clear_of(w, x2, z2, 1.0):
                    w.column(x2, z2, 1, 5, 'andesite')
                    w.line((x, 6, z), (x2, 6, z2), 'smooth_stone', 1)
            made += 1
    assert made >= 6, ('too few stones fit', made)
    w.disc(0, 0, 0, 3.4, 'smooth_stone')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def zen_garden():
    """Raked stripes of pale and dark stone round a few chosen boulders, a low wall of stone brick, a lantern at each corner."""
    w = Canyon(1112, paths=roads(1112), hills=0.4, top='coarse_dirt')
    w.scatter(DECOR, 40)
    for x in range(-14, 15):
        for z in range(-14, 15):
            if math.hypot(x, z) <= 14 and (x, z) not in w.road and (x, z) in w.ground and (x + z // 3 * 2) % 3 == 0:
                w.put(x, 0, z, 'andesite' if (x // 3) % 2 else 'polished_andesite')
    made = 0
    for x, z, r in ((8, -8, 1.8), (-9, 7, 1.4), (-6, -10, 1.2), (10, 9, 1.6)):
        if clear_of(w, x, z, r + 1):
            made += boulder(w, x, z, r, 'granite')
    assert made >= 2, ('too few rocks fit', made)
    for sx, sz in ((-14, -14), (14, -14), (-14, 14), (14, 14)):
        if (sx, sz) in w.ground and clear_of(w, sx, sz, 0.6):
            w.column(sx, sz, 1, 2, 'stone_brick_wall')
            w.put(sx, 3, sz, 'lantern')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def totem_poles():
    """Tall stacks of carved stone faces, six or eight high, in a loose line along the road."""
    w = Canyon(1113, paths=roads(1113), hills=1.2)
    w.scatter(DECOR, 90)
    faces = ['chiseled_stone_bricks', 'stone_bricks', 'polished_granite', 'andesite', 'chiseled_stone_bricks', 'mossy_stone_bricks']
    made = 0
    for _ in range(400):
        if made >= 7:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 1.8):
            continue
        h = w.r.randint(5, 8)
        for y in range(1, h + 1):
            w.put(x, y, z, faces[(y + made) % 6])
        w.put(x, h + 1, z, 'stone_brick_slab[type=bottom]')
        for dx in (-1, 1):
            w.put(x + dx, 1, z, 'stone_brick_slab[type=bottom]')
        made += 1
    assert made >= 4, ('too few totems fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def cliff_houses():
    """Square clay houses with flat roofs and doorways, stepped up a slope, ladders of stone slabs between the roofs."""
    w = Canyon(1114, paths=roads(1114, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    made = 0
    for _ in range(300):
        if made >= 5:
            break
        x, z = w.r.randint(-12, 12), w.r.randint(-12, 12)
        if math.hypot(x, z) > 12 or not clear_of(w, x, z, 3.6):
            continue
        y0 = w.top(x, z)
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                edge = abs(dx) == 2 or abs(dz) == 2
                for y in range(y0 + 1, y0 + 4):
                    if edge:
                        w.put(x + dx, y, z + dz, 'orange_terracotta' if y == y0 + 1 else 'red_terracotta' if y == y0 + 3 else 'terracotta')
                    else:
                        w.clear(x + dx, y, z + dz)
                w.put(x + dx, y0 + 4, z + dz, 'smooth_red_sandstone')
        for y in range(y0 + 1, y0 + 3):
            w.clear(x, y, z + 2)
            w.clear(x, y, z - 2)
        made += 1
    assert made >= 3, ('too few houses fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def watch_ruin():
    """The footing of a round watchtower, half its wall fallen, with a stair that climbs to nothing."""
    w = Canyon(1115, paths=roads(1115, [(0, 0), (4, -5), (8, -9)]), hills=1.2)
    w.scatter(DECOR, 80)
    cx, cz = 10, -9
    pad(w, cx - 5, cx + 5, cz - 5, cz + 5, SB, height=12)
    for dx in range(-4, 5):
        for dz in range(-4, 5):
            d = math.hypot(dx, dz)
            if 3.0 < d <= 4.2:
                n = noise(dx * 2, dz * 2, 12, 2)
                for y in range(1, 11):
                    if n + (10 - y) * 0.06 > 0.35 and not (dx == -4 and abs(dz) <= 1):
                        w.put(cx + dx, y, cz + dz, SB if n > 0.5 else CSB)
    for k in range(5):                                                       # a stair, climbing the inside wall
        w.put(cx + 2 - k // 2, 1 + k, cz + 2 - k, 'stone_brick_slab[type=bottom]')
        w.put(cx + 2 - k // 2, k, cz + 2 - k, SB)
    w.pave(PAVE)
    w.pois = [(cx - 6, 1, cz)]
    keep_clear(w)
    return w


PIECES = [camp, monolith, mesa, stone_arch, balanced_rocks, canyon, boulder_field, stone_quarry, cave_mouth, fossil_dig, stone_circle, zen_garden,
          totem_poles, cliff_houses, watch_ruin]

if __name__ == '__main__':
    write('rock', PIECES)
