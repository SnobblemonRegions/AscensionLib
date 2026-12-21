"""The fifteen islands an Ice expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/ice/<name>.nbt. Run `python tools/atlas_ice.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A bright frozen archipelago: snow blocks,
packed and blue ice, spruce, stone brick and light-blue glass. Nothing here melts (no plain ice, no snow layers, no light above 10 near any
ice: the lamps are soul lanterns), nothing holds items, and the roads are stone brick, because ice is slippery underfoot. The finale is the
Glacier Peak, a stepped mountain of ice with a stair up its flank to the ledge where the boss waits, under a crown of blue-ice crystals."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# bars, glass panes and the like are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'end_rod')

ROCK = ['packed_ice', 'stone', 'blue_ice', 'tuff']
SNOW, PACK, BLUE = 'snow_block', 'packed_ice', 'blue_ice'
PAVE = 'stone_bricks'
GLASS = 'light_blue_stained_glass'
DECOR = ['packed_ice'] * 3 + ['blue_ice'] * 2 + ['stone_slab[type=bottom]'] * 2 + ['spruce_fence']
GROUND = {'snow_block', 'packed_ice', 'blue_ice', 'stone', 'tuff', 'stone_bricks', 'spruce_planks', 'white_wool', 'smooth_quartz'}


class Frost(Island):
    """A Grass island's machinery on snow."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', SNOW)
        kw.setdefault('soil', PACK)
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.put(x, 0, z, floor)
            for y in range(1, height + 1):
                w.clear(x, y, z)


def spruce(w, x, z, h):
    """A spruce: a trunk, and tiers of needles narrowing to a point with a cap of snow."""
    y0 = w.top(x, z)
    if y0 is None or w[(x, y0, z)] not in w.SOFT:
        return False
    w.column(x, z, y0 + 1, y0 + h, 'spruce_log')
    for k, y in enumerate(range(y0 + 2, y0 + h + 1)):
        r = max(0, 3 - (k + 1) // 2) if k % 2 == 0 else max(0, 2 - k // 3)
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if (dx or dz) and abs(dx) + abs(dz) <= r + 1:
                    w.setdefault((x + dx, y, z + dz), 'spruce_leaves')
    w.put(x, y0 + h + 1, z, 'spruce_leaves')
    w.put(x, y0 + h + 2, z, SNOW)
    return True


def spike(w, x, z, h, r=2.4, core=BLUE, skin=PACK):
    """A tapering spike of ice with a core of the darker kind."""
    y0 = w.top(x, z)
    if y0 is None:
        return False
    for y in range(-2, h + 1):
        rr = max(0.6, r * (1 - y / (h + 2)))
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                if (x + dx, z + dz) in w.road:
                    continue
                if math.hypot(dx, dz) <= rr + (noise(x + dx + y, z + dz, 5, 2) - 0.5) * 0.8:
                    w.put(x + dx, y0 + y + 1, z + dz, core if math.hypot(dx, dz) < rr * 0.5 else skin)
    return True


def snowman(w, x, z, s=1):
    """Three snow balls and a pumpkin face; s is the size of the bottom ball."""
    y0 = w.top(x, z)
    if y0 is None:
        return False
    w.ball(x, y0 + 1 + s, z, s + 0.4, s + 0.4, SNOW)
    mid = y0 + 2 * s + 2
    w.ball(x, mid, z, s * 0.75 + 0.3, s * 0.75 + 0.3, SNOW)
    head = mid + s + 1
    w.ball(x, head, z, s * 0.55 + 0.3, s * 0.55 + 0.3, SNOW)
    w.put(x, head, z + 1 + (s > 1), 'carved_pumpkin[facing=south]')
    w.put(x, head + 1 + (s > 1), z, 'spruce_slab[type=bottom]')
    for sx in (-1, 1):
        w.line((x + sx * (s + 1), mid, z), (x + sx * (s + 3), mid + 2, z), 'spruce_fence')
    return True


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a snowman, and the way home behind them."""
    w = Frost(701, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'light_blue_wool'), (10, -9, 'white_wool'), (-11, 8, 'cyan_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='spruce_fence', light='soul_lantern')
    snowman(w, 4, -9)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'stone_bricks' if z <= 9 else 'smooth_quartz')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of spruce posts at the south end
        w.column(x, 14, 1, 4, 'spruce_log')
        w.put(x, 5, 14, 'soul_lantern')
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def glacier_peak():
    """A mountain of ice with a stair up its flank to a ledge where the boss waits, under a crown of crystals."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Frost(702, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 41):
        rr = max(3.0, 5.7 - y * 0.065)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    n = noise(dx + y, dz, 9, 3)
                    w.put(dx, y, dz, BLUE if n > 0.78 else PACK if n > 0.35 else SNOW)
    for dx in range(-3, 4):                                                  # the crown: a cluster of crystals on the summit
        for dz in range(-3, 4):
            for y in range(41, 41 + 9):
                if math.hypot(dx, dz) <= 2.6 - (y - 41) * 0.28 and (dx * dz) % 2 == 0:
                    w.put(dx, y, dz, BLUE if y % 2 else GLASS)
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='stone_brick', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'stone_bricks' if d < 6 else 'smooth_quartz')
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, 'smooth_quartz')
                w.put(x, 16, z, 'light_blue_stained_glass_pane')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, BLUE)
    w.line((0, 9, 0), (bx - 2, 14, bz), PACK, 1)
    for a in range(0, 360, 60):                                              # shelves of ice hanging off the flank, each with a spike
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 30, 0), (ex, 34, ez), PACK)
        w.ball(ex, 35, ez, 3, 2, SNOW, holes=0.12)
        w.column(ex, ez, 36, 39, BLUE)
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    return w


def frozen_lake():
    """A lake frozen white and blue, crossed by stone causeways, with an ice-fishing hut on its shore."""
    w = Frost(703, paths=roads(703, [(0, 0), (4, -6), (7, -10)]), hills=1.0)
    for dx in range(-11, 12):
        for dz in range(-11, 12):
            d = math.hypot(dx, dz) + (noise(dx, dz, 12, 3) - 0.5) * 2
            if d <= 9.5:
                w.put(dx, 0, dz, BLUE if noise(dx * 2, dz * 2, 3, 2) > 0.72 else PACK)
                for y in range(1, 6):
                    w.clear(dx, y, dz)
    x0, x1, z0, z1 = 9, 15, -13, -7                                          # the hut, east of the lake
    pad(w, x0, x1, z0, z1, 'spruce_planks')
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and not (x == x0 and -11 <= z <= -9):
                for y in range(1, 4):
                    w.put(x, y, z, 'light_blue_stained_glass_pane' if y == 2 and (x + z) % 3 == 0 else 'spruce_planks')
            w.put(x, 4, z, 'spruce_slab[type=top]')
    w.put(x1 - 1, 1, z0 + 1, 'spruce_fence')
    w.put(x1 - 1, 2, z0 + 1, 'soul_lantern')
    w.pave(PAVE)
    w.scatter(DECOR, 90, on={SNOW})
    w.pois = [(12, 1, -10)]
    return w


def snow_forest():
    """A wood of tall spruce on deep snow, thick enough to lose the road."""
    w = Frost(704, paths=roads(704), hills=2.2)
    placed = []
    for _ in range(500):
        if len(placed) >= 30:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, 2.5) or any(math.hypot(x - a, z - b) < 4 for a, b in placed):
            continue
        if spruce(w, x, z, w.r.randint(6, 11)):
            placed.append((x, z))
    assert len(placed) >= 14, ('too few trees fit', len(placed))
    w.pave(PAVE)
    w.scatter(DECOR, 90)
    w.pois = [(0, 1, 0)]
    return w


def ice_cave():
    """A hollow hill of packed and blue ice, hung with icicles, with a floor of snow; the way in is on the west."""
    w = Frost(705, paths=roads(705, [(0, 0), (-1, -4), (3, -7)]), hills=1.2)
    cx, cz = 10, -7
    ceiling = {}
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            for y in range(0, 9):
                d = math.sqrt(dx * dx + dz * dz + y * y)
                if d > 7.6:
                    continue
                x, z = cx + dx, cz + dz
                if d > 6.4:
                    w.put(x, y, z, PACK)
                elif d > 5.5:
                    w.put(x, y, z, BLUE if (x + y + z) % 4 else GLASS)
                elif y == 0:
                    w.put(x, 0, z, SNOW)
                else:
                    w.clear(x, y, z)
                    ceiling[(x, z)] = y
    for dz in (-1, 0, 1):                                                    # the way in
        for dx in range(-9, -3):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
            w.put(cx + dx, 0, cz + dz, SNOW)
    for _ in range(26):                                                      # icicles from the ceiling, stalagmites from the floor
        x, z = cx + w.r.randint(-4, 4), cz + w.r.randint(-4, 4)
        if math.hypot(x - cx, z - cz) < 4.2 and (x - cx > -3 or abs(z - cz) > 1) and (x, z) in ceiling and (x, z) != (cx, cz + 1):
            top = ceiling[(x, z)]
            for k in range(w.r.randint(1, 3)):
                if top - k >= 3:
                    w.put(x, top - k, z, PACK if k else BLUE)
            if w.r.random() < 0.3:
                w.put(x, 1, z, BLUE)
    w.pave(PAVE)
    w.scatter(DECOR, 50)
    w.pois = [(cx, 1, cz + 1)]
    return w


def igloo_village():
    """Three snow-block igloos round a square, each with a wooden floor, a lamp and a door toward the middle."""
    w = Frost(706, paths=roads(706), hills=1.2)
    made = 0
    for x, z in ((-9, -9), (10, -8), (-10, 9), (9, 10)):
        if not clear_of(w, x, z, 4.2):
            continue
        dirx, dirz = (-1 if x > 0 else 1, 0) if abs(x) > abs(z) else (0, -1 if z > 0 else 1)
        for dx in range(-5, 6):
            for dz in range(-5, 6):
                for y in range(0, 5):
                    d = math.sqrt(dx * dx + dz * dz + y * y)
                    if d <= 3.4:
                        if y == 0:
                            w.put(x + dx, 0, z + dz, 'spruce_planks')
                        else:
                            w.clear(x + dx, y, z + dz)
                    elif d <= 4.4 and y >= 1:
                        w.put(x + dx, y, z + dz, SNOW)
                    elif d <= 4.4 and y == 0:
                        w.put(x + dx, 0, z + dz, SNOW)
        for k in range(3, 6):                                                # the door, a tunnel two high
            for side in (-0, 1):
                px = x + dirx * k + (side if dirz else 0)
                pz = z + dirz * k + (side if dirx else 0)
                for y in range(1, 3):
                    w.clear(px, y, pz)
                w.put(px, 0, pz, 'spruce_planks')
        w.put(x, 1, z, 'spruce_fence')
        w.put(x, 2, z, 'soul_lantern')
        made += 1
    assert made >= 3, ('too few igloos fit', made)
    w.pave(PAVE)
    w.scatter(DECOR, 80)
    w.pois = [(0, 1, 0)]
    return w


def ice_spires():
    """Needles of blue and packed ice of every height, thin enough to walk between."""
    w = Frost(707, paths=roads(707), hills=1.8)
    made = 0
    for x, z, h in ((10, -9, 19), (-11, 8, 24), (9, 10, 14), (-10, -11, 21), (14, 3, 10), (-15, -3, 12), (4, -14, 9), (-3, 14, 9), (-14, -4, 11),
                    (6, -15, 12), (13, -3, 13), (-6, -14, 15)):
        if clear_of(w, x, z, 2.0) and spike(w, x, z, h, r=2.2 + h / 18):
            made += 1
    assert made >= 5, ('too few spires fit', made)
    w.pave(PAVE)
    w.scatter(DECOR, 130)
    w.pois = [(0, 1, 0)]
    return w


def aurora_ridge():
    """A ridge of snow under ribbons of coloured glass hung in the air like the northern lights."""
    w = Frost(708, paths=roads(708), hills=3.2)
    colours = ('cyan_stained_glass', 'lime_stained_glass', GLASS, 'purple_stained_glass')
    for band in range(4):
        for x in range(-15, 16):
            y = 13 + band * 2 + round(3 * math.sin(x / 4.5 + band))
            z = -10 + band * 6 + round(2 * math.sin(x / 7 + band * 2))
            for k in range(3):
                w.put(x, y + k, z, colours[band])
    for x in (-15, 15):                                                      # the ribbons' ends stand on pillars of blue ice
        for z in (-10, 8):
            y = w.top(x, z)
            if y is not None:
                w.column(x, z, y + 1, y + 10, BLUE)
    w.pave(PAVE)
    w.scatter(DECOR, 130)
    w.pois = [(0, 1, 0)]
    return w


def snowman_garden():
    """A garden of snowmen of every size round one great snowman."""
    w = Frost(709, paths=roads(709), hills=1.4)
    if clear_of(w, 10, -9, 4.5):
        snowman(w, 10, -9, 2)
    made = 0
    for x, z, s in ((-10, -10, 1), (-12, 5, 1), (8, 11, 1), (-4, 13, 1), (14, 2, 1), (-14, -3, 1), (3, -14, 1), (13, 9, 1), (-9, 12, 1)):
        if clear_of(w, x, z, 2.8) and snowman(w, x, z, s):
            made += 1
    assert made >= 5, ('too few snowmen fit', made)
    w.pave(PAVE)
    w.scatter(DECOR, 100)
    w.pois = [(0, 1, 0)]
    return w


def lodge():
    """A spruce lodge with a stepped roof, a chimney and lanterns, its door toward the road."""
    w = Frost(710, paths=roads(710, [(0, 0), (4, -6), (7, -10)]), hills=1.2)
    x0, x1, z0, z1 = 9, 18, -15, -6
    pad(w, x0, x1, z0, z1, 'spruce_planks', height=10)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            if edge and not (x == x0 and -11 <= z <= -9):                    # the door, on the west wall
                for y in range(1, 5):
                    w.put(x, y, z, 'light_blue_stained_glass_pane' if y == 2 and (x + z) % 3 == 0 else 'spruce_log' if (x + z) % 4 == 0 else 'spruce_planks')
    for k in range(5):                                                       # a roof that steps in: slabs, ring by ring
        for x in range(x0 + k, x1 - k + 1):
            for z in range(z0 + k, z1 - k + 1):
                if x in (x0 + k, x1 - k) or z in (z0 + k, z1 - k):
                    w.put(x, 5 + k, z, 'dark_oak_slab[type=bottom]' if k < 4 else 'dark_oak_planks')
    for k in range(1, 9):
        w.put(x1 - 2, k, z0 + 2, 'stone_bricks')                             # the chimney
    w.put(x1 - 2, 9, z0 + 2, 'stone_brick_wall')
    w.put(x0 + 2, 1, z0 + 2, 'spruce_fence')
    w.put(x0 + 2, 2, z0 + 2, 'soul_lantern')
    for x in range(x0 + 3, x1 - 2):                                          # a rug of red wool down the middle
        w.put(x, 0, (z0 + z1) // 2, 'red_wool')
    w.put(x1 - 3, 1, z1 - 1, 'bookshelf')
    w.put(x1 - 4, 1, z1 - 1, 'bookshelf')
    w.pave(PAVE)
    w.scatter(DECOR, 90)
    w.pois = [(13, 1, -10)]
    return w


def frozen_falls():
    """A rock mound with a waterfall frozen down its south side in ribbons of blue ice, and a stair up the north."""
    w = Frost(711, paths=roads(711), hills=1.0)
    for cx, cz in ((-10, -10), (10, -10), (-10, 10), (10, 10)):
        if clear_of(w, cx, cz, 7):
            break
    else:
        raise AssertionError('no room for a mound')
    for dx in range(-8, 9):
        for dz in range(-8, 9):
            d = math.hypot(dx, dz)
            if d <= 6.8:
                top = int(6 * (1 - d / 6.8))
                for y in range(1, top + 1):
                    streak = dz > 0 and abs(dx) <= 2 and (dx + y) % 2 == 0
                    w.put(cx + dx, y, cz + dz, BLUE if streak else (SNOW if y == top else 'stone'))
    for dx in range(-2, 3):                                                  # the source: a basin of blue ice on the top
        w.put(cx + dx, 6, cz, BLUE)
    w.put(cx, 7, cz, GLASS)
    for dx in (-3, 3):                                                       # icicles hanging off the shelf
        for dz in (1, 2):
            w.column(cx + dx, cz + dz, 1, 2, PACK)
    w.pave(PAVE)
    w.scatter(DECOR, 90)
    w.pois = [(cx, 7, cz - 1)]
    return w


def frozen_ship():
    """A ship caught in the ice: its hull half sunk in a block of packed ice, a broken mast, and a ramp up the stern."""
    w = Frost(712, paths=roads(712, [(0, 0), (2, -8)]), hills=1.4)
    cx, cz, length = 11, -9, 5.5
    for lx in range(-6, 7):
        half = 3.6 * math.sqrt(max(0.0, 1 - (lx / (length + 0.5)) ** 2))
        for lz in range(-4, 5):
            x, z = cx + lx, cz + lz
            if abs(lz) > half + 0.5:
                continue
            for y in range(-1, 7):
                w.clear(x, y, z)
            w.put(x, 1, z, 'dark_oak_planks')
            w.put(x, 2, z, 'spruce_planks' if noise(x, z, 4, 2) > 0.3 else 'dark_oak_planks')
            if abs(abs(lz) - half) < 0.9:
                n = noise(x * 2, z * 2, 31, 3)
                for y in range(3, 6):
                    if n + (5 - y) * 0.1 > 0.38 and lx >= -4:                # the stern is open, where the ramp comes up
                        w.put(x, y, z, 'dark_oak_planks' if n > 0.6 else 'spruce_planks')
    for lx in range(-8, 9):                                                  # the ice it froze in, banked round the hull
        for lz in range(-6, 7):
            x, z = cx + lx, cz + lz
            if lx >= -5 and any((x + a, 1, z + b) in w for a in (-1, 0, 1) for b in (-1, 0, 1)):
                for y in (0, 1):
                    w.setdefault((x, y, z), PACK)
    for k in range(1, 9):
        w.put(cx, 2 + k, cz, 'dark_oak_log')
    for y in range(5, 8):
        for z in (-1, 0, 1):
            if (y + z) % 3:
                w.put(cx + 1, y, cz + z, 'white_wool')
    w.put(cx - 3, 3, cz, 'soul_lantern')
    w.pave(PAVE)
    for i, s in enumerate((1.5, 2.0, 2.5)):                                  # the ramp, laid after the paving, which clears
        for z in (0, 1):
            w.deck(cx - 9 + i, cz + z, s, 'spruce')
    w.scatter(DECOR, 90)
    w.pois = [(cx + 1, 3, cz + 1), (0, 1, 0)]
    return w


def observatory():
    """A round tower of quartz with an open roof, windows of glass, and a long telescope of iron."""
    w = Frost(713, paths=roads(713, [(0, 0), (-3, -4), (-6, -8)]), hills=1.0)
    cx, cz = -10, -9
    for dx in range(-8, 9):
        for dz in range(-8, 9):
            d = math.hypot(dx, dz)
            x, z = cx + dx, cz + dz
            if d <= 5.4:
                w.put(x, 0, z, 'smooth_quartz')
                for y in range(1, 9):
                    w.clear(x, y, z)
            elif d <= 6.4:
                w.put(x, 0, z, 'smooth_quartz')
                for y in range(1, 7):
                    ang = round(math.degrees(math.atan2(dz, dx))) % 60
                    w.put(x, y, z, GLASS if 2 <= y <= 4 and 14 < ang < 46 else 'quartz_block')
                w.put(x, 7, z, 'quartz_slab[type=bottom]')
    for dz in (-1, 0, 1):                                                    # the door, on the east side, toward the road
        for dx in range(5, 8):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
            w.put(cx + dx, 0, cz + dz, 'smooth_quartz')
    w.put(cx - 1, 1, cz, 'iron_block')
    w.line((cx - 1, 2, cz), (cx - 4, 8, cz - 1), 'iron_bars')
    w.put(cx - 4, 8, cz - 1, 'iron_block')
    for dx, dz in ((3, 3), (-3, 3), (3, -3)):
        w.put(cx + dx, 1, cz + dz, 'spruce_fence')
        w.put(cx + dx, 2, cz + dz, 'soul_lantern')
    w.pave(PAVE)
    w.scatter(DECOR, 80)
    w.pois = [(cx + 3, 1, cz)]
    return w


def mammoth_bones():
    """The ribs of something enormous standing out of the snow in arches, with a skull and two curved tusks at one end."""
    w = Frost(714, paths=roads(714), hills=1.6)
    cx, cz = -3, -10
    for rib in range(5):
        z = cz + rib * 2
        for ang in range(0, 181, 6):
            a = math.radians(ang)
            x, y = cx + round(5 * math.cos(a)), round(5 * math.sin(a) * (1 - rib * 0.05))
            if y >= 0:
                w.put(x, max(1, y + 1), z, 'bone_block')
    w.column(cx, cz - 1, 1, 6, 'bone_block')                                 # the spine
    for z in range(cz, cz + 10):
        w.put(cx, 6, z, 'bone_block')
    w.ball(cx, 3, cz - 4, 3, 2.5, 'bone_block')                              # the skull
    for dx in (-1, 1):
        w.put(cx + dx, 4, cz - 7, 'blackstone')
    for sx in (-1, 1):                                                       # the tusks, curving out and up
        w.line((cx + sx * 3, 2, cz - 5), (cx + sx * 6, 1, cz - 9), 'bone_block')
        w.line((cx + sx * 6, 1, cz - 9), (cx + sx * 7, 5, cz - 12), 'bone_block')
    w.pave(PAVE)
    w.scatter(DECOR + ['bone_block'] * 3, 100)
    w.pois = [(0, 1, 0)]
    return w


def snow_drifts():
    """Open rolling drifts with boulders of ice, the widest ground of any island here for wild Pokemon."""
    w = Frost(715, paths=roads(715), hills=3.6)
    for x, z, r in ((10, -9, 2.5), (-11, 8, 3), (8, 11, 2.2), (-9, -11, 2.5), (14, 2, 2), (-15, -3, 2)):
        if clear_of(w, x, z, r):
            y = w.top(x, z)
            w.ball(x, y + 1, z, r, r * 0.8, BLUE if noise(x, z, 3, 2) > 0.5 else PACK, holes=0.08)
    w.pave(PAVE)
    w.scatter(DECOR, 150)
    w.pois = [(0, 1, 0)]
    return w


PIECES = [camp, glacier_peak, frozen_lake, snow_forest, ice_cave, igloo_village, ice_spires, aurora_ridge, snowman_garden, lodge,
          frozen_falls, frozen_ship, observatory, mammoth_bones, snow_drifts]

if __name__ == '__main__':
    write('ice', PIECES)
