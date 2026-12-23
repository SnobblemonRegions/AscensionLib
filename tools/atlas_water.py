"""The fifteen islands a Water expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/water/<name>.nbt. Run `python tools/atlas_water.py`.

Built with atlas_grass.py's Island class and walk checks, like atlas_fire.py. Water stands in still pools sealed by their own banks (a
pool's edge is closed by atlas_islands.check), a path across water becomes a boardwalk, and wild Pokemon wait on dry sand. The finale is
the Tidal Spire, a prismarine tower with a stair up its side to the ledge where the boss waits."""
import math

from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

ROCK = ['stone', 'prismarine', 'sandstone']
PAVE = 'smooth_sandstone'
SHORE = ['dead_bush'] * 3 + ['turtle_egg[eggs=2]', 'sandstone_slab[type=bottom]', 'prismarine_slab[type=bottom]', 'sea_pickle[pickles=2,waterlogged=false]']
CORALS = ('brain', 'tube', 'fire', 'bubble', 'horn')


class Tide(Island):
    """A Grass island's machinery on pale sand."""
    SOFT = {'sand', 'red_sand', 'sandstone', 'smooth_sandstone', 'gravel', 'clay', 'mud', 'coarse_dirt', 'dirt', 'stone', 'andesite', 'tuff'}

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'sand')
        kw.setdefault('soil', 'sandstone')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def pond(w, x, z, r, depth=2, bed='sand', edge=None, road_ok=False):
    """A pool of water flush with the ground; never within a block of a road unless {road_ok} (a boardwalk then crosses it)."""
    assert road_ok or all(math.hypot(x - a, z - b) > r + 1.0 for a, b in w.road), ("pond on a road", x, z)
    w.pool(x, z, r, depth, y=0, bed=bed, edge=edge)


def plants(w, x0, z0, within, count, kelp=True):
    """Kelp, seagrass and sea pickles standing in the water of an area, rooted on the bed."""
    for _ in range(count * 8):
        x, z = x0 + w.r.randint(-within, within), z0 + w.r.randint(-within, within)
        if w.get((x, 0, z)) != 'water' or w.get((x, 1, z)) is not None:
            continue
        floor = next((y for y in range(-1, -8, -1) if w.get((x, y, z)) not in (None, 'water')), None)
        if floor is None or floor > -1:
            continue
        pick = w.r.random()
        if pick < 0.45 and kelp and floor <= -2:
            for y in range(floor + 1, 0):
                w.put(x, y, z, f'kelp[age={w.r.randint(0, 25)}]')
        elif pick < 0.8:
            w.put(x, floor + 1, z, 'seagrass')
        elif floor + 2 <= 0:
            w.put(x, floor + 1, z, 'tall_seagrass[half=lower]')
            w.put(x, floor + 2, z, 'tall_seagrass[half=upper]')
        else:
            w.put(x, floor + 1, z, f'sea_pickle[pickles={w.r.randint(1, 4)},waterlogged=true]')
        count -= 1
        if count <= 0:
            break


def coral(w, x, z, kind=None, size=4):
    """A small bed of coral blocks on the bed of a pool, with fans on the sides that face water."""
    kind = kind or w.r.choice(CORALS)
    for _ in range(size):
        dx, dz = w.r.randint(-1, 1), w.r.randint(-1, 1)
        floor = next((y for y in range(-1, -8, -1) if w.get((x + dx, y, z + dz)) not in (None, 'water')), None)
        if floor is None or w.get((x + dx, 0, z + dz)) != 'water':
            continue
        w.put(x + dx, floor, z + dz, f'{kind}_coral_block')
        if floor + 1 <= -1 and w.r.random() < 0.6:
            w.put(x + dx, floor + 1, z + dz, f'{kind}_coral_block' if w.r.random() < 0.3 else f'{kind}_coral[waterlogged=true]')


def palm(w, x, z, h=7, lean=1):
    y = w.top(x, z)
    if y is None or w.get((x, y, z)) not in w.SOFT or not w.free(x, z, 1.5):
        return False
    for k in range(1, h + 1):
        w.put(x + (lean if k > h // 2 else 0), y + k, z, 'jungle_log')
    w.put(x + lean, y + h // 2, z, 'jungle_log')
    tx, ty = x + lean, y + h + 1
    w.put(tx, ty, z, 'jungle_leaves')
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        for k in range(1, 4):
            w.put(tx + dx * k, ty - (1 if k > 1 else 0), z + dz * k, 'jungle_leaves')
    return True


def palms(w, count, clear=(), within=17):
    done = []
    for _ in range(count * 12):
        if len(done) >= count:
            break
        x, z = w.r.randint(-within, within), w.r.randint(-within, within)
        if math.hypot(x, z) > within or any(math.hypot(x - a, z - b) < 5 for a, b in done):
            continue
        if any(math.hypot(x - a, z - b) < c for a, b, c in clear) or any(math.hypot(x - a, z - b) < 5 for a, b in DOCKS):
            continue
        if palm(w, x, z, w.r.randint(5, 8), w.r.choice((-1, 1))):
            done.append((x, z))
    return done


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: canvas tents, lanterns, driftwood, and the way home behind them."""
    w = Tide(501, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'light_blue_wool'), (10, -9, 'white_wool'), (-11, 8, 'cyan_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='jungle_fence')
    for x, z in ((8, 6), (9, 6), (8, 8)):
        w.put(x, 1, z, 'stripped_jungle_wood')
    for x, z in ((5, 7), (6, 7), (7, 7)):
        w.put(x, 1, z, 'stripped_jungle_log[axis=x]')
    w.column(3, -8, 1, 2, 'jungle_fence')
    w.put(3, 3, -8, 'jungle_planks')
    palms(w, 7, clear=((0, 6, 11), (-10, -8, 5), (10, -9, 5), (-11, 8, 5)))
    w.pave(PAVE)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'prismarine_bricks' if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    w.scatter(SHORE, 90)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def tidal_spire():
    """The great spire: a stair winds up its side to a ledge where the boss waits, under a lantern of glass."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Tide(502, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
             r=20, hills=1.5, depth=16)
    for y in range(1, 41):
        rr = max(3.2, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    n = noise(dx + y, dz, 9, 3)
                    w.put(dx, y, dz, 'sea_lantern' if n > 0.95 else 'dark_prismarine' if y % 8 < 2 else 'prismarine' if n < 0.3 else 'prismarine_bricks')
    for dx in range(-7, 8):                                                  # a shell of glass over a lantern at the top
        for dy in range(-5, 6):
            for dz in range(-7, 8):
                e = (dx / 6.5) ** 2 + (dy / 4.5) ** 2 + (dz / 6.5) ** 2
                if 0.72 < e <= 1.0 and dy >= -1:
                    w.setdefault((dx, 44 + dy, dz), 'light_blue_stained_glass')
    w.put(0, 43, 0, 'sea_lantern')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='mangrove')
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'dark_prismarine' if d < 6 else 'prismarine_bricks')
                for y in range(16, 22):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, 'prismarine_bricks')
                w.put(x, 16, z, 'prismarine_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, 'sea_lantern')
    w.line((0, 9, 0), (bx - 2, 14, bz), 'prismarine_bricks', 1)
    for a in range(0, 360, 60):                                              # arms of stone reaching out, each ending in a lantern
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 30, 0), (ex, 36, ez), 'prismarine_bricks')
        w.ball(ex, 37, ez, 3.5, 2.2, 'prismarine', holes=0.1)
        w.put(ex, 35, ez, 'sea_lantern')
    w.scatter(SHORE, 90)
    w.pois = [(bx, 16, bz)]
    return w


def coral_reef():
    """A shallow lagoon crowded with coral, crossed by boardwalks, with a small sand islet in the middle."""
    w = Tide(503, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=1.2)
    for x in range(-15, 16):
        for z in range(-15, 16):
            d = math.hypot(x, z) + (noise(x, z, 41, 4) - 0.5) * 3
            if 4 < d <= 13 and (x, z) in w.ground:
                deep = 3 if d < 9 else 2 if d < 11 else 1
                for y in range(1, 5):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'sand' if noise(x, z, 5, 3) > 0.35 else 'gravel')
    for a in range(0, 360, 30):                                              # coral beds ringing the middle
        r = 6.5 + 3.5 * ((a // 30) % 2)
        coral(w, round(r * math.cos(math.radians(a))), round(r * math.sin(math.radians(a))), size=5)
    plants(w, 0, 0, 12, 60)
    w.disc(0, 0, 0, 4, 'sand')
    w.put(0, 1, 0, 'sea_lantern')
    w.put(1, 1, 1, 'prismarine_slab[type=bottom]')
    w.pave('jungle_planks')
    palms(w, 6, clear=((0, 0, 15),))
    w.scatter(SHORE, 100, on={'sand'})
    w.pois = [(2, 1, 2)]
    return w


def kelp_forest():
    """A deep green pool full of tall kelp, with four sand islets to rest on and boardwalks between."""
    w = Tide(504, paths=roads(504, [(0, 0), (8, 8)], [(0, 0), (-8, 8)], [(0, 0), (8, -8)], [(0, 0), (-8, -8)]), hills=0.8, depth=18)
    for x in range(-18, 19):
        for z in range(-18, 19):
            if (x, z) not in w.ground:
                continue
            d = math.hypot(x, z) + (noise(x, z, 51, 4) - 0.5) * 3
            islet = any(math.hypot(x - a, z - b) < 4.2 for a, b in ((8, 8), (-8, 8), (8, -8), (-8, -8)))
            if 3 < d <= 15.5 and not islet:
                deep = 6 if d < 9 else 4 if d < 12 else 2
                for y in range(1, 5):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'sand' if noise(x, z, 6, 3) > 0.4 else 'mud')
    plants(w, 0, 0, 15, 170)
    w.disc(0, 0, 0, 3, 'sand')
    for a, b in ((8, 8), (-8, 8), (8, -8), (-8, -8)):
        w.disc(a, 0, b, 3.2, 'sand')
    w.pave('jungle_planks')
    for a, b in ((8, 8), (-8, -8)):
        palm(w, a, b, 6, 1)
    w.put(0, 1, 0, 'lantern')
    w.scatter(SHORE, 90, on={'sand'})
    w.pois = [(1, 1, 1)]
    return w


def shipwreck():
    """A merchant ship run aground: its hull half sunk in the sand, a broken mast, and a ramp up the stern."""
    w = Tide(505, paths=roads(505, [(0, 0), (2, -8)]), hills=1.4)
    cx, cz, length = 11, -9, 5.5                                             # the hull's middle, which lies off the roads
    for lx in range(-6, 7):
        half = 3.6 * math.sqrt(max(0.0, 1 - (lx / (length + 0.5)) ** 2))
        for lz in range(-4, 5):
            x, z = cx + lx, cz + lz
            if abs(lz) > half + 0.5:
                continue
            for y in range(-1, 7):
                w.clear(x, y, z)
            w.put(x, 1, z, 'dark_oak_planks')
            w.put(x, 2, z, 'dark_oak_planks' if noise(x, z, 4, 2) > 0.2 else 'spruce_planks')     # the deck
            if abs(abs(lz) - half) < 0.9:
                n = noise(x * 2, z * 2, 31, 3)
                for y in range(3, 6):
                    if n + (5 - y) * 0.1 > 0.38 and lx >= -4:                          # the stern is open, where the ramp comes up
                        w.put(x, y, z, 'spruce_planks' if n > 0.6 else 'dark_oak_planks')
    for k in range(1, 9):                                                    # a broken mast, and a rag of sail
        w.put(cx, 2 + k, cz, 'dark_oak_log')
    for y in range(5, 8):
        for z in (-1, 0, 1):
            if (y + z) % 3:
                w.put(cx + 1, y, cz + z, 'white_wool')
    w.put(cx + 3, 3, cz - 1, 'stripped_jungle_wood')
    w.put(cx + 3, 3, cz + 1, 'stripped_jungle_wood')
    w.put(cx - 3, 3, cz, 'lantern')
    w.pave(PAVE)
    for i, s_ in enumerate((1.5, 2.0, 2.5)):                                 # the ramp, up to the stern's deck (laid after the paving, which clears)
        for z in (0, 1):
            w.deck(cx - 9 + i, cz + z, s_, 'dark_oak')
    palms(w, 4, clear=((0, 0, 11), (cx, cz, 9)))
    w.scatter(SHORE, 120)
    w.pois = [(cx + 1, 3, cz + 1), (0, 1, 0)]
    return w


def tide_pools():
    """A flat of wet rock with pools of every size, each with something living in it."""
    w = Tide(506, paths=roads(506), top='stone', soil='tuff', rocks=['stone', 'andesite', 'tuff'], hills=1.4)
    made = 0
    for x, z, r in ((9, -9, 3), (-10, 8, 3), (10, 10, 3), (-9, -10, 2), (15, 3, 2), (-15, -3, 2), (3, -15, 2), (-4, 15, 2), (-14, -9, 2),
                    (14, -8, 2), (14, 9, 2), (-13, 12, 2)):
        if clear_of(w, x, z, r):
            pond(w, x, z, r, 2, bed='sand', edge='prismarine')
            coral(w, x, z, size=3)
            plants(w, x, z, r, 4, kelp=False)
            made += 1
    assert made >= 4, ('too few pools fit', made)
    w.pave('cobblestone')
    for x, z in ((-6, -6), (6, 6), (-7, 7)):
        if clear_of(w, x, z, 1.5):
            w.ball(x, 1, z, 2.2, 1.6, 'prismarine', holes=0.05)
    w.scatter(['sea_pickle[pickles=3,waterlogged=false]', 'prismarine_slab[type=bottom]', 'stone_slab[type=bottom]'], 130,
              on={'stone', 'andesite', 'tuff'})
    w.pois = [(0, 1, 0)]
    return w


def lagoon():
    """A bright lagoon with a hut on stilts over the water and palms all round the beach."""
    w = Tide(507, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=1.0)
    for x in range(-14, 15):
        for z in range(-14, 15):
            d = math.hypot(x, z) + (noise(x, z, 61, 4) - 0.5) * 2.5
            if d <= 11 and (x, z) in w.ground:
                deep = 4 if d < 6 else 3 if d < 8 else 2 if d < 10 else 1
                for y in range(1, 6):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'sand')
    w.disc(0, 0, 0, 3.6, 'jungle_planks')                                    # the pavilion: a plank floor over the water, posts, and a roof
    for x in (-3, 3):
        for z in (-3, 3):
            w.column(x, z, -3, 4, 'jungle_log')
    for x in range(-4, 5):
        for z in range(-4, 5):
            if abs(x) + abs(z) <= 6:
                w.put(x, 5, z, 'jungle_slab[type=bottom]')
    w.put(0, 4, 0, 'lantern')
    for x, z in ((-2, 2), (2, -2)):
        w.put(x, 1, z, 'stripped_jungle_wood')
    plants(w, 0, 0, 10, 60)
    w.pave('jungle_planks')
    palms(w, 10, clear=((0, 0, 13),))
    w.scatter(SHORE, 120, on={'sand'})
    w.pois = [(0, 1, 0)]
    return w


def cascades():
    """Steps of wet rock, each holding a pool, climbing to a spring and a ring of standing stones."""
    w = Tide(508, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], r=20, hills=0.0, top='stone', soil='tuff', rocks=['stone', 'andesite', 'tuff'])
    for x in range(-11, 12):
        for z in range(-11, 12):
            d = max(abs(x), abs(z))
            level = 3 if d <= 4 else 2 if d <= 7 else 1 if d <= 10 else 0
            for y in range(1, level + 1):
                w.put(x, y, z, 'stone' if y == level else 'mossy_cobblestone' if d % 3 == 1 else 'andesite')
    w.pave('stone_bricks')
    for i in range(4, 11):                                                   # the steps up each side
        s = 1 + min(3.0, (10 - i) * 0.5)
        for k in (0, 1):
            for x, z in ((k, -i), (k, i), (-i, k), (i, k)):
                w.deck(x, z, s, 'stone_brick')
    for x, z, y in ((-6, -6, 2), (6, -6, 2), (-6, 6, 2), (6, 6, 2), (-9, -9, 1), (9, 9, 1), (9, -9, 1), (-9, 9, 1)):
        for dx in (0, 1):
            for dz in (0, 1):
                w.put(x + dx, y, z + dz, 'water')
                for k in range(1, 4):
                    w.clear(x + dx, y + k, z + dz)
                w.put(x + dx, y - 1, z + dz, 'stone')
    for x, z in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        w.put(x, 3, z, 'water')
        w.put(x, 2, z, 'stone')
    for x, z in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.column(x, z, 4, 6, 'mossy_stone_brick_wall')
    w.put(0, 4, 0, 'prismarine_bricks')
    w.put(0, 5, 0, 'sea_lantern')
    w.scatter(['sea_pickle[pickles=2,waterlogged=false]', 'prismarine_slab[type=bottom]', 'stone_slab[type=bottom]', 'dead_bush'], 110,
              on={'stone'}, within=15)
    w.pois = [(3, 4, 2)]
    return w


def mangrove():
    """A swamp of mangroves on stilted roots, with still water between them and boardwalks over the mud."""
    w = Tide(509, paths=roads(509, [(0, 0), (6, 6), (10, 10)]), top='mud', soil='mud', rocks=['stone', 'mud', 'dirt'], hills=1.2)
    w.SOFT = set(Tide.SOFT) | {'mud', 'mangrove_roots'}
    made = 0
    for x, z, r in ((-9, -9, 3), (8, -12, 2), (-12, 7, 2), (12, 4, 2), (-3, 13, 2), (-13, -12, 2), (13, -10, 2), (-14, 13, 2), (3, -15, 2)):
        if clear_of(w, x, z, r):
            pond(w, x, z, r, 2, bed='mud')
            for _ in range(8):
                px, pz = x + w.r.randint(-r, r), z + w.r.randint(-r, r)
                if w.get((px, 0, pz)) == 'water' and w.get((px, 1, pz)) is None:
                    w.put(px, 1, pz, 'lily_pad')
            made += 1
    assert made >= 3, ('too few pools fit', made)
    done = []
    for _ in range(300):
        if len(done) >= 14:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or any(math.hypot(x - a, z - b) < 5 for a, b in done) or not w.free(x, z, 2.5):
            continue
        if any(math.hypot(x - a, z - b) < 5 for a, b in DOCKS) or math.hypot(x - 10, z - 10) < 4:
            continue
        y = w.top(x, z)
        if y is None or w.get((x, y, z)) not in ('mud', 'sand'):
            continue
        h = w.r.randint(4, 7)
        w.column(x, z, y + 1, y + h, 'mangrove_log')
        w.ball(x, y + h, z, 3, 2.2, 'mangrove_leaves', holes=0.12)
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1)):
            if (x + dx, z + dz) not in w.road and w.get((x + dx, y + 1, z + dz)) is None:
                w.put(x + dx, y + 1, z + dz, 'mangrove_roots')
                if w.r.random() < 0.5 and w.get((x + dx * 2, y + 1, z + dz * 2)) is None and (x + dx * 2, z + dz * 2) not in w.road:
                    w.put(x + dx * 2, y + 1, z + dz * 2, 'mangrove_roots')
        done.append((x, z))
    w.disc(10, 0, 10, 3, 'sand')
    w.put(10, 1, 10, 'lantern')
    w.pave('jungle_planks')
    w.scatter(['fern', 'brown_mushroom', 'dead_bush', 'short_grass'], 80, on={'mud'})
    w.pois = [(10, 1, 10)]
    return w


def waterwheel():
    """A mill on a pond: a stone house, a great wheel turning in the water, and sacks stacked by the door."""
    w = Tide(510, paths=roads(510, [(0, 0), (-5, 5), (-9, 9)]), hills=1.2)
    for x in range(-18, 19):
        for z in range(-18, 19):
            d = math.hypot(x - 8, z + 8) + (noise(x, z, 71, 4) - 0.5) * 2
            if d <= 7 and (x, z) in w.ground and w.free(x, z, 0):
                deep = 3 if d < 4 else 2 if d < 6 else 1
                for y in range(1, 8):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'sand')
    x0, x1, z0, z1 = -14, -7, 4, 12
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            w.put(x, 0, z, 'stone_bricks')
            for y in range(1, 9):
                w.clear(x, y, z)
            if edge and not (x == x1 and 7 <= z <= 9):                       # the door, on the east wall, facing the road
                for y in range(1, 5):
                    w.put(x, y, z, 'stripped_jungle_log' if x in (x0, x1) and z in (z0, z1) else 'white_terracotta' if y == 2 else 'cobblestone')
    for x in range(x0 - 1, x1 + 2):
        for z in range(z0 - 1, z1 + 2):
            w.put(x, 5, z, 'jungle_slab[type=bottom]' if (x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)) else 'jungle_planks')
    cx, cy, cz = 6, 4, -8                                                    # the wheel, turning across the pond
    for t in range(0, 360, 6):
        y = cy + round(4.2 * math.sin(math.radians(t)))
        z = cz + round(4.2 * math.cos(math.radians(t)))
        for x in (cx - 1, cx, cx + 1):
            w.put(x, y, z, 'spruce_planks' if x == cx else 'spruce_trapdoor[facing=east,half=bottom,open=true]')
    for r in range(1, 4):
        for t in range(0, 360, 45):
            w.put(cx, cy + round(r * math.sin(math.radians(t))), cz + round(r * math.cos(math.radians(t))), 'spruce_fence')
    w.put(cx, cy, cz, 'stripped_spruce_log[axis=x]')
    w.put(-12, 1, 5, 'stripped_jungle_wood')
    w.put(-9, 1, 5, 'stripped_jungle_wood')
    w.put(-11, 4, 8, 'lantern')
    w.pave('jungle_planks')
    palms(w, 5, clear=((-10, 8, 8), (8, -8, 9), (0, 0, 7)))
    w.scatter(SHORE, 100, on={'sand'})
    w.pois = [(-10, 1, 8)]
    return w


def pier():
    """A fishing pier: planks on stilts over a bay, a hut at the end, a moored boat, and a beach round the shore."""
    w = Tide(511, paths=roads(511), hills=1.0)
    for x in range(-18, 19):
        for z in range(-18, 19):
            d = math.hypot(x, z) + (noise(x, z, 81, 4) - 0.5) * 2
            if d <= 12.5 and (x, z) in w.ground:
                deep = 3 if d < 8 else 2 if d < 10.5 else 1
                for y in range(1, 6):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'sand')
    for z in range(-3, 4):                                                   # the pier runs out from the east shore across the bay
        for x in range(-6, 13):
            w.put(x, 0, z, 'jungle_planks')
            for y in range(1, 5):
                w.clear(x, y, z)
        if z in (-3, 3):
            for x in range(-6, 13, 4):
                w.column(x, z, -3, -1, 'jungle_log')
                w.put(x, 1, z, 'jungle_fence')
                w.put(x, 2, z, 'lantern')
    for x in range(-12, -5):                                                 # the hut at the far end
        for z in range(-3, 4):
            w.put(x, 0, z, 'jungle_planks')
            if x in (-12, -6) or abs(z) == 3:
                if not (x == -6 and abs(z) < 2):
                    for y in range(1, 4):
                        w.put(x, y, z, 'jungle_planks')
            for y in range(1, 4):
                if (x, y, z) not in w:
                    w.clear(x, y, z)
            w.put(x, 4, z, 'jungle_slab[type=bottom]')
    w.put(-9, 1, 0, 'stripped_jungle_wood')
    w.put(-11, 1, 2, 'stripped_jungle_wood')
    w.put(-9, 3, -2, 'lantern')
    for x in range(4, 11):                                                   # a moored boat, alongside
        for z in (6, 7, 8):
            w.put(x, 0, z, 'spruce_planks')
    for x in range(4, 11):
        w.put(x, 1, 5, 'spruce_slab[type=bottom]')
        w.put(x, 1, 9, 'spruce_slab[type=bottom]')
        w.put(x, 0, 5, 'spruce_planks')
        w.put(x, 0, 9, 'spruce_planks')
    w.put(7, 1, 7, 'stripped_jungle_wood')
    plants(w, 0, 0, 12, 50, kelp=False)
    w.pave('jungle_planks')
    palms(w, 7, clear=((0, 0, 14),))
    w.scatter(SHORE, 100, on={'sand'})
    w.pois = [(-9, 1, 1)]
    return w


def lighthouse():
    """A tower banded red and white with a stair winding up it, and a great lamp under a red cap."""
    w = Tide(512, paths=roads(512), hills=1.8)
    for y in range(1, 14):
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= 5.4 - y * 0.03:
                    w.put(dx, y, dz, 'red_concrete' if (y // 3) % 2 else 'white_concrete')
    w.pave(PAVE)
    w.spiral(6.0, 8.4, 90, 355, 1, 14, wood='mangrove', rail=True)
    w.disc(0, 13, 0, 6.4, 'smooth_quartz')
    for y in range(14, 19):
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if 2.0 < math.hypot(dx, dz) <= 2.9:
                    w.put(dx, y, dz, 'glass')
    for y in (14, 15, 16, 17):
        w.put(0, y, 0, 'sea_lantern')
    for y, r in ((19, 3.4), (20, 2.6), (21, 1.6), (22, 0.8)):
        w.disc(0, y, 0, r, 'red_concrete')
    w.put(0, 23, 0, 'lightning_rod')
    palms(w, 6, clear=((0, 0, 14),))
    w.scatter(SHORE, 120)
    w.pois = [(5, 14, 0)]
    return w


def hot_spring():
    """Steaming pools in the rock, a bathhouse of bamboo, and a campfire's smoke drifting over it all."""
    w = Tide(513, paths=roads(513, [(0, 0), (4, 5), (8, 10)]), top='stone', soil='tuff', rocks=['stone', 'andesite', 'tuff'], hills=1.6)
    made = 0
    for x, z, r in ((10, -9, 3), (-9, -9, 3), (-11, 9, 2), (14, 3, 2), (-13, -13, 2), (3, -15, 2), (-4, 15, 2)):
        if clear_of(w, x, z, r):
            pond(w, x, z, r, 2, bed='gravel', edge='smooth_basalt')
            w.put(x + r + 2, 1, z, 'campfire')
            made += 1
    assert made >= 3, ('too few springs fit', made)
    for x in range(5, 13):                                                   # the bathhouse
        for z in range(8, 15):
            edge = x in (5, 12) or z in (8, 14)
            w.put(x, 0, z, 'spruce_planks')
            for y in range(1, 6):
                w.clear(x, y, z)
            if edge and not (z == 8 and 7 <= x <= 9):
                for y in range(1, 4):
                    w.put(x, y, z, 'bamboo_planks' if y != 2 or (x + z) % 2 else 'bamboo_fence')
    for x in range(4, 14):
        for z in range(7, 16):
            w.put(x, 4, z, 'bamboo_slab[type=bottom]' if (x in (4, 13) or z in (7, 15)) else 'bamboo_planks')
    pond(w, 9, 12, 1, 1, bed='stone', road_ok=True)
    w.put(10, 1, 13, 'lantern')
    w.pave('stone_bricks')
    w.scatter(['fern', 'dead_bush', 'smooth_basalt', 'stone_slab[type=bottom]'], 100, on={'stone', 'andesite'})
    w.pois = [(8, 1, 10)]
    return w


def drowned_ruins():
    """A temple court flooded knee-deep: pillars and arches of prismarine, with kelp between them."""
    w = Tide(514, hills=1.2)
    for x in range(-11, 12):
        for z in range(-11, 12):
            if math.hypot(x, z) <= 10.5:
                n = noise(x, z, 91, 3)
                w.put(x, -1, z, 'cracked_stone_bricks' if n < 0.3 else 'prismarine_bricks' if n < 0.75 else 'dark_prismarine')
                w.put(x, 0, z, 'water')
                for y in range(1, 7):
                    w.clear(x, y, z)
    for x, z, h in ((-9, -4, 6), (-9, 4, 6), (9, -4, 6), (9, 4, 3), (-4, -9, 5), (4, -9, 5), (-4, 9, 2), (4, 9, 6), (-4, 0, 4), (4, 0, 5)):
        w.column(x, z, 0, h, 'prismarine_bricks')
        w.put(x, h + 1, z, 'sea_lantern') if h > 4 else None
    for z in range(-4, 5):
        w.put(-9, 7, z, 'prismarine_wall' if z % 3 == 0 else 'prismarine_bricks')
    for x in range(-4, 5):
        w.put(x, 6, -9, 'dark_prismarine' if x % 2 else 'prismarine_bricks')
    w.disc(0, -1, 0, 2, 'dark_prismarine')
    plants(w, 0, 0, 9, 50, kelp=False)
    w.pave('prismarine_bricks')
    palms(w, 5, clear=((0, 0, 13),))
    w.scatter(SHORE, 120)
    w.pois = [(3, 1, 3)]
    return w


def sea_arch():
    """A great arch of rock the road runs under, with sea stacks standing off the shore."""
    w = Tide(515, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=1.0)
    for x in range(-12, 13):
        for z in range(-4, 5):
            for y in range(1, 15):
                inner = ((x / 7.0) ** 2 + ((y - 1) / 9.0) ** 2) < 1.0       # the opening, a tall ellipse
                outer = ((x / 11.0) ** 2 + ((y - 1) / 13.0) ** 2) < 1.0 and abs(z) <= 4 - y // 5
                if outer and not inner:
                    n = noise(x + y, z, 17, 3)
                    w.put(x, y, z, 'prismarine' if n > 0.82 else 'andesite' if n > 0.5 else 'stone')
    for y in range(15, 22):
        for x in range(-3, 4):
            if abs(x) <= 3 - (y - 15) // 3:
                w.put(x, y, 0, 'stone')
    w.put(0, 13, 0, 'sea_lantern')
    for x, z, h in ((13, 9, 9), (-13, 10, 7), (-12, -10, 8), (12, -11, 6)):
        if (x, z) in w.ground:
            for y in range(-2, h):
                for dx in range(-2, 3):
                    for dz in range(-2, 3):
                        if math.hypot(dx, dz) <= 2.2 - y / (h + 2):
                            w.put(x + dx, y, z + dz, 'stone' if y % 3 else 'andesite')
    for x, z in ((6, 6), (-6, 6), (6, -9), (-7, -9)):
        if clear_of(w, x, z, 2.5):
            pond(w, x, z, 2, 2, bed='sand', edge='prismarine')
            plants(w, x, z, 2, 3, kelp=False)
    w.pave(PAVE)
    palms(w, 4, clear=((0, 0, 9),))
    w.scatter(SHORE, 120)
    w.pois = [(0, 1, 0)]
    return w


PIECES = [camp, tidal_spire, coral_reef, kelp_forest, shipwreck, tide_pools, lagoon, cascades, mangrove, waterwheel, pier, lighthouse, hot_spring,
          drowned_ruins, sea_arch]

if __name__ == '__main__':
    write('water', PIECES)
