"""The fifteen islands a Fighting expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/fighting/<name>.nbt. Run `python tools/atlas_fighting.py`.

Built with atlas_grass.py's Island class and its walk checks, and with the builder's kit in atlas_normal.py, so the same rules hold: every dock
and point of interest can be walked to and back from, every island has open ground for wild Pokemon, and the camp's south side is the way home.
A mountain of dojos at dusk: stone brick and granite, dark oak and spruce, red and white concrete, dark tiled roofs with lifted corners, lanterns
at every eave, a little gold, maples and layered pines. The dress is that of any school of martial arts, with no emblem of a nation or a faith.
The finale is the Grand Dojo: a hall in four tiers with a wide stair down to the open floor where the boss waits."""
import math

from atlas_common import clear_of
from atlas_grass import D, DOCKS, cells, walkable, wild_spots, write
from atlas_islands import noise
from atlas_normal import (WAYS, Land, Stamp, box, crown, full_of, hollow, homeward, keep_clear, pick, pond, stair, wood)

ROCK = ['granite', 'stone', 'andesite', 'stone', 'granite']
STONE = ('stone_bricks', 'stone_bricks', 'andesite', 'cracked_stone_bricks', 'stone_bricks', 'mossy_stone_bricks')
FLAG = ('stone_bricks', 'polished_andesite', 'andesite', 'stone_bricks', 'cobblestone')
TRACK = ('packed_mud', 'packed_mud', 'coarse_dirt', 'packed_mud', 'granite')
TURF = ('grass_block', 'grass_block', 'coarse_dirt', 'grass_block', 'grass_block', 'podzol')
PLANTS = ['short_grass'] * 8 + ['fern'] * 3 + ['tall_grass', 'poppy', 'azure_bluet']
PAPER = ('calcite', 'white_concrete', 'calcite', 'smooth_quartz')
POST, BEAM = 'stripped_dark_oak_log', 'red_concrete'
TILE = 'deepslate_tile'
BOARDS = ('spruce_planks', 'spruce_planks', 'dark_oak_planks')
GLOW = 'shroomlight'


class Peak(Land):
    """A mountain island: thin turf over granite and stone."""

    def __init__(self, seed, **kw):
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)

    def shape(self, height, soil='dirt', rocks=ROCK):
        """Gives each column the height the function says, cutting down or building up; None leaves a column be."""
        for x, z in list(self.ground):
            h, old = height(x, z), self.ground[(x, z)]
            if h is None or h == old:
                continue
            top = self.get((x, old, z), 'grass_block')
            for y in range(min(h, old) + 1, max(h, old) + 4):
                self.clear(x, y, z)
            for y in range(min(old - 2, h - 5), h + 1):
                self.put(x, y, z, top if y == h else soil if y > h - 2 and soil else pick(rocks, x, y, z, 3))
            self.ground[(x, z)] = h


# ------------------------------------------------------------------- roofs, halls, stones

def eaves(w, x0, x1, z0, z1, y, rise=2, reach=2, tile=TILE, lamps=True, beam=BEAM):
    """A tiled roof over walls (x0..x1, z0..z1) whose top course is y - 1: shallow at the eave and steep above, each corner lifted, with a
    lantern under it. It stops {rise} blocks up, for the next storey to stand in, or closes in a ridge."""
    a, b, c, d = x0 - reach, x1 + reach, z0 - reach, z1 + reach
    for x in range(a, b + 1):
        for z in range(c, d + 1):
            dx, dz = min(x - a, b - x), min(z - c, d - z)
            k, along = min(dx, dz), max(dx, dz)
            up = k - reach + 1
            if up > rise:
                continue
            closing = k == min((b - a) // 2, (d - c) // 2)
            if k < reach:
                s = k + (2 if along == k == 0 else 1 if along <= 1 + k else 0)                      # half blocks, lifted at the corners
                w.put(x, y + s // 2, z, f'{tile}_slab[type={"top" if s % 2 else "bottom"}]')
                if s >= 2:
                    w.put(x, y, z, full_of(tile))
                continue
            if k == reach:
                w.put(x, y, z, beam)
            way = 'south' if dz == k and z - c == k else 'north' if dz == k else 'east' if x - a == k else 'west'
            if closing and rise > 2:
                w.put(x, y + up, z, full_of(tile))
                w.put(x, y + up + 1, z, f'{tile}_slab[type=bottom]')
            else:
                w.put(x, y + up, z, stair(tile, way))
    for x in (a, b) if lamps else ():
        for z in (c, d):
            w.put(x, y - 1, z, 'lantern[hanging=true]')
    if rise > 2:                                                             # gold at the ends of the ridge
        k = min((b - a) // 2, (d - c) // 2)
        top = y + k - reach + 2
        for x, z in ((a + k, c + k), (b - k, d - k)):
            w.put(x, top, z, 'gold_block')
            w.put(x, top + 1, z, f'{tile}_slab[type=bottom]')


def storey(w, x0, x1, z0, z1, y, h, doors=(), bay=3, panel=PAPER, floor=None, screens=True):
    """One storey of a hall: posts every {bay} blocks, pale panels with lit screens between them, a red beam along the top. {doors} are
    (side, from, to) openings along x or z."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            sides = [s for s, on in (('north', z == z0), ('south', z == z1), ('west', x == x0), ('east', x == x1)) if on]
            if floor:
                w.put(x, y - 1, z, pick(floor, x, 0, z))
            for k in range(y, y + h):
                w.clear(x, k, z)
            if not sides:
                continue
            level = sides[0] in ('north', 'south')
            at, end = (x - x0, x1 - x0) if level else (z - z0, z1 - z0)
            post = len(sides) == 2 or min(at, end - at) % bay == 0 and at != 0
            here = x if level else z
            open_way = any(s in sides and a <= here <= b for s, a, b in doors) and len(sides) == 1
            for k in range(y, y + h):
                if k == y + h - 1:
                    b = BEAM
                elif open_way:
                    continue
                elif post:
                    b = POST
                elif k == y:
                    b = 'spruce_planks'
                elif screens and k < y + h - 2 and min(at, end - at) % bay == (1 if bay < 4 else 2):
                    b = 'yellow_stained_glass'
                else:
                    b = pick(panel, x, k, z)
                w.put(x, k, z, b)


def stone_lantern(w, x, z, size=1):
    """A lantern carved from stone, on a foot, under a cap."""
    y = w.ground.get((x, z))
    if y is None:
        return False
    if size == 1:
        w.put(x, y + 1, z, 'stone_brick_wall')
        w.put(x, y + 2, z, 'chiseled_stone_bricks')
        w.put(x, y + 3, z, 'lantern')
        return True
    w.disc(x, y + 1, z, 1.0, 'stone_bricks')
    w.column(x, z, y + 2, y + 3, 'polished_andesite')
    w.disc(x, y + 4, z, 1.0, 'stone_brick_slab[type=top]')
    w.put(x, y + 4, z, 'stone_bricks')
    w.put(x, y + 5, z, GLOW)
    for a, b in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        w.put(x + a, y + 5, z + b, 'stone_brick_wall')
    w.disc(x, y + 6, z, 1.6, 'andesite_slab[type=bottom]')
    for a in range(-1, 2):
        for b in range(-1, 2):
            w.put(x + a, y + 6, z + b, 'polished_andesite')
    w.put(x, y + 7, z, 'stone_bricks')
    w.put(x, y + 8, z, 'stone_brick_wall')
    return True


def maple(w, x, z):
    crown(w, x, z, h=w.r.randint(4, 6), r=w.r.choice((2.4, 2.8)), limbs=3, log='dark_oak_log')


def pine(w, x, z, h=None):
    """An old pine: a leaning trunk and flat pads of needles."""
    y = w.ground.get((x, z))
    if y is None:
        return False
    h = h or w.r.randint(6, 9)
    lean = w.r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
    for k in range(1, h + 1):
        off = (k * 2) // h
        w.put(x + lean[0] * off, y + k, z + lean[1] * off, 'spruce_log')
    for i, k in enumerate(range(3, h + 2, 2)):
        a = i * 2.4 + x
        off = (k * 2) // h
        far = 0 if k >= h else 2
        cx, cz = x + lean[0] * off + round(far * math.cos(a)), z + lean[1] * off + round(far * math.sin(a))
        r = 2.6 - (0.5 if k >= h else 0)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= r:
                    w.setdefault((cx + dx, y + k, cz + dz), 'spruce_leaves')
                    if math.hypot(dx, dz) <= r - 1.4:
                        w.setdefault((cx + dx, y + k + 1, cz + dz), 'spruce_leaves')
    return True


def boulder(w, x, y, z, r, mats=('granite', 'polished_granite', 'granite', 'stone', 'andesite'), squash=0.85, keep=None):
    for a in range(-int(r) - 1, int(r) + 2):
        for b in range(-int(r) - 1, int(r) + 2):
            for c in range(-int(r) - 1, int(r) + 2):
                d = math.sqrt(a * a + (b / squash) ** 2 + c * c) + (noise(x + a + b * 3, z + c - b * 2, 31, 3) - 0.5) * r * 0.35
                if d <= r and (keep is None or keep(a, b, c)):
                    w.put(x + a, y + b, z + c, pick(mats, x + a, y + b, z + c, 3))


def dummy(w, x, z, turn=0):
    """A wooden post to strike, with arms of its own."""
    y = w.ground.get((x, z))
    if y is None:
        return
    s = Stamp(w, x, z, turn, y)
    s.put(0, 1, 0, 'stripped_spruce_log')
    s.put(0, 2, 0, 'stripped_spruce_log')
    s.put(0, 3, 0, 'hay_block')
    s.put(1, 2, 0, 'dark_oak_fence')
    s.put(-1, 2, 0, 'dark_oak_fence')
    s.put(0, 2, 1, 'dark_oak_fence')


def drum(w, x, z, turn=0):
    """A great drum on a cradle, faced in pale hide."""
    y = w.ground.get((x, z), 0)
    s = Stamp(w, x, z, turn, y)
    for a in range(-2, 3):
        for b in range(-2, 3):
            if math.hypot(a, b) <= 2.3:
                for v in (-1, 0, 1):
                    s.put(a, 4 + b, v, ('smooth_sandstone' if math.hypot(a, b) < 1.8 else 'gold_block') if v else 'red_terracotta' if math.hypot(a, b) > 1.8 else 'red_concrete')
    for a in (-2, 2):
        s.put(a, 1, 0, 'dark_oak_planks')
        s.put(a, 2, 0, 'dark_oak_planks')
    s.put(-1, 1, 0, 'dark_oak_planks')
    s.put(1, 1, 0, 'dark_oak_planks')


def cloth(w, x, y, z, colour, trim, sign, long=8, turn=0, wide=3):
    """A long banner of wool hung from an arm, with a bold plain figure on it."""
    s = Stamp(w, x, z, turn, y)
    for a in range(wide):
        for k in range(long):
            if k == long - 1 and a % 2 == 1:
                continue
            on = {'bars': k % 3 == 1, 'chevron': k in (2 + abs(a - wide // 2), 5 + abs(a - wide // 2)), 'pole': a == wide // 2 and 1 < k < long - 2,
                  'steps': 1 < k < long - 2 and (k - 2) * wide // (long - 4) == a, 'half': k > long // 2}[sign]
            s.put(1 + a, -k, 0, trim if on or k == 0 else colour)


def mast(w, x, z, h, colour, trim, sign, turn=0, long=8, wide=3):
    y = w.ground.get((x, z), 0)
    for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        w.put(x + a, y + 1, z + b, 'stone_brick_slab[type=bottom]') if (x + a, z + b) not in w.road and w.ground.get((x + a, z + b)) == y else None
    w.put(x, y + 1, z, 'chiseled_stone_bricks')
    w.column(x, z, y + 2, y + h, 'stripped_dark_oak_log')
    w.put(x, y + h + 1, z, 'gold_block')
    s = Stamp(w, x, z, turn, y)
    for a in range(1, wide + 1):
        s.put(a, h, 0, 'dark_oak_log[axis=x]')
    cloth(w, x, y + h - 1, z, colour, trim, sign, long, turn, wide)


def gate(w, x, z, turn=0, wide=3, h=6, y=0):
    """Two red posts, a beam between them and a little tiled roof on top."""
    s = Stamp(w, x, z, turn, y)
    for a in (-wide, wide):
        s.put(a, 1, 0, 'polished_andesite')
        s.column(a, 0, 2, h, 'red_concrete')
    for a in range(-wide - 1, wide + 2):
        s.put(a, h - 1, 0, 'dark_oak_log[axis=x]') if abs(a) != wide else None
        s.put(a, h + 1, 0, 'red_concrete')
        s.put(a, h + 2, -1, stair(TILE, 'south'))
        s.put(a, h + 2, 1, stair(TILE, 'north'))
        s.put(a, h + 2, 0, 'deepslate_tiles')
    for a in (-wide - 2, wide + 2):
        for b in (-1, 0, 1):
            s.put(a, h + 3, b, f'{TILE}_slab[type=bottom]')
            s.put(a, h + 2, b, f'{TILE}_slab[type=top]')
    for a in (-1, 1):
        s.put(a, h - 2, 0, 'lantern[hanging=true]')
    s.put(0, h, 0, 'gold_block')


def rope_bridge(w, a, b, sag=1.5, wood='spruce', wide=1, lights=4):
    """A bridge of planks slung between two edges, {a} and {b} given as (x, standing height, z), with a rope rail on posts."""
    n = int(max(abs(b[0] - a[0]), abs(b[2] - a[2])))
    ux, uz = (b[0] - a[0]) / math.dist((a[0], a[2]), (b[0], b[2])), (b[2] - a[2]) / math.dist((a[0], a[2]), (b[0], b[2]))
    deck, side = {}, {}
    for s in range(n * 2 + 1):
        t = s / (n * 2)
        h = round((a[1] + (b[1] - a[1]) * t - sag * 4 * t * (1 - t)) * 2) / 2
        x, z = a[0] + (b[0] - a[0]) * t, a[2] + (b[2] - a[2]) * t
        for k in range(-wide * 2 - 2, wide * 2 + 3):
            cell = (round(x - uz * k / 2), round(z + ux * k / 2))
            (side if abs(k) > wide * 2 else deck).setdefault(cell, (h, s))
    for (x, z), (h, _) in deck.items():
        w.deck(x, z, h, wood)
    for (x, z), (h, s) in side.items():
        if (x, z) in deck or w.ground.get((x, z), -99) + 1 >= h - 0.5:
            continue
        y = math.floor(h)
        w.put(x, y - 1, z, f'{wood}_slab[type=top]')
        w.put(x, y, z, f'{wood}_fence')
        if s // 2 % lights == lights // 2 and s % 2 == 0:
            w.put(x, y + 1, z, 'lantern')


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: a school's guest camp under two pines, with tents, a rack of staves, a small gong, and the way home behind them."""
    w = Peak(2401, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]],
             blobs=((0, 0, 18, 18), (12, 10, 9, 8), (-13, -11, 8, 9), (0, 12, 9, 10)), hills=1.2)
    w.cover(TURF)
    w.flora(PLANTS, 150)
    w.pave(TRACK)
    gate(w, 0, -11, 0, wide=3, h=6)
    for x, z, a, b in ((-12, -10, 'white_wool', 'red_wool'), (12, -9, 'black_wool', 'gray_wool'), (-13, 8, 'red_wool', 'black_wool')):
        w.found(x - 3, x + 3, z - 3, z + 3, None, height=7)                  # a ridge tent with a trimmed hem
        for dx in range(-3, 4):
            for k in range(4):
                for dz in (-3 + k, 3 - k):
                    w.put(x + dx, 1 + k, z + dz, b if k == 0 or abs(dx) == 3 else a)
        for dx in range(-2, 3):
            w.put(x + dx, 0, z, 'spruce_planks')
        w.put(x, 3, z, 'lantern[hanging=true]')
    w.found(8, 15, 6, 13, ('packed_mud', 'coarse_dirt', 'packed_mud'))       # the practice corner
    for x in (9, 15):
        w.column(x, 6, 1, 3, POST)
    for x in range(10, 15):
        w.put(x, 3, 6, 'dark_oak_log[axis=x]')
        w.put(x, 1, 6, 'dark_oak_slab[type=bottom]')
        w.put(x, 2, 6, 'bamboo_fence')
    dummy(w, 10, 11, 0)
    dummy(w, 14, 11, 0)
    for x in (-9, -5):
        w.column(x, -4, 1, 5, 'red_concrete') if clear_of(w, x, -4, 0) else None
    for x in range(-10, -3):                                                 # a gong on a frame, seen from the road
        w.put(x, 6, -4, 'dark_oak_log[axis=x]')
    for a in range(-1, 2):
        for b in range(-1, 2):
            w.put(-7 + a, 3 + b, -4, 'gold_block' if abs(a) + abs(b) < 2 else 'raw_gold_block')
    w.put(-7, 5, -4, 'chain')
    for x, z in ((-3, -5), (4, -6), (-4, 9), (4, 9)):
        stone_lantern(w, x, z)
    wood(w, (pine, maple, pine), 7, keep=((0, 8, 12), (12, 9, 12), (-12, -10, 7), (12, -9, 7), (-13, 8, 7), (-7, -4, 5), (0, -11, 7)))
    homeward(w, ('packed_mud', 'coarse_dirt', 'packed_mud'), ('stone_bricks', 'polished_andesite', 'mossy_stone_bricks'), 'red_concrete', GLOW)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    keep_clear(w)
    return w


def grand_dojo():
    """The finale: a hall in four tiers on a stone terrace, entered from the road behind, and a wide stair down to the fighting floor."""
    w = Peak(2402, blobs=((0, 0, 21, 20), (0, -9, 22, 11), (0, 9, 19, 12)), hills=0.0, depth=19, rough=0.12,
             paths=[[(0, -D), (0, -14)], [(D, 0), (13, 4), (6, 6)], [(-D, 0), (-13, 4), (-6, 6)], [(0, D), (0, 7)]])
    w.cover(TURF)
    w.flora(PLANTS, 120)
    w.pave(FLAG)
    w.round_court(0, 7, 8.6, BOARDS, rim=('red_concrete', 'red_terracotta'), height=9)
    for x in range(-8, 9):                                                   # the floor: mats laid turn about, and a gold mark at the centre
        for z in range(-8, 9):
            d = math.hypot(x, z)
            if d <= 7.7:
                lay = (x // 2 + z // 2) % 2
                b = 'gold_block' if d < 1 else 'dark_oak_planks' if d < 2.3 else 'stripped_birch_log[axis=x]' if lay else 'stripped_birch_log[axis=z]'
                if 5.6 < d <= 6.5:
                    b = 'red_terracotta'
                w.put(x, 0, z + 7, b)
    w.found(-14, 15, -14, -4, FLAG, height=32)                               # the terrace, three blocks up
    for x in range(-14, 16):
        for z in range(-14, -3):
            edge = x in (-14, 15) or z in (-14, -4)
            for y in range(1, 4):
                w.put(x, y, z, pick(STONE, x, y, z) if y < 3 or edge else pick(('polished_andesite', 'stone_bricks', 'andesite'), x, 0, z))
            w.ground[(x, z)] = 3
            if edge and not -7 <= x <= 8:
                w.put(x, 4, z, 'stone_brick_wall')
    for x in range(-6, 8):                                                   # the wide stair, in front
        for k in range(3):
            z = -3 + k
            for y in range(1, 3 - k):
                w.put(x, y, z, pick(STONE, x, y, z))
            w.put(x, 3 - k, z, stair('polished_andesite' if -1 <= x <= 2 else 'stone_brick', 'north'))
            w.ground[(x, z)] = 3 - k
            for y in range(4 - k, 8):
                w.clear(x, y, z)
    for x in (-7, 8):
        for z in (-3, -2):
            box(w, x, x, 1, 3, z, z, STONE)
        w.put(x, 4, -3, 'chiseled_stone_bricks')
        w.put(x, 5, -3, 'lantern')
    for x in range(-1, 3):                                                   # and the steps up from the north road
        for y in range(1, 9):
            w.clear(x, y, -14)
            w.clear(x, y, -13) if y > 2 else None
            w.clear(x, y, -12) if y > 3 else None
        w.put(x, 1, -14, stair('stone_brick', 'south'))
        w.put(x, 2, -13, stair('stone_brick', 'south'))
        w.put(x, 1, -13, 'stone_bricks')
        w.ground[(x, -14)], w.ground[(x, -13)] = 1, 2
    storey(w, -10, 11, -12, -5, 4, 6, doors=(('north', -1, 2), ('south', -3, 4), ('west', -9, -8), ('east', -9, -8)), floor=BOARDS)
    eaves(w, -10, 11, -12, -5, 10, rise=2)
    for x in (-6, 7):                                                        # pillars down the hall, a drum at either end
        for z in (-10, -7):
            w.column(x, z, 4, 9, 'red_concrete')
    for x in range(-9, 11):
        for z in range(-11, -5):
            w.put(x, 10, z, 'dark_oak_planks')
            if -5 < x < 6 and -10 < z < -6:
                w.put(x, 3, z, 'bamboo_mosaic' if (x // 2 + z // 2) % 2 else 'birch_planks')
    for x in (-3, 4):
        w.put(x, 9, -8, 'chain')
        w.put(x, 8, -8, 'lantern[hanging=true]')
    for x in (-8, 9):
        w.put(x, 4, -10, 'gold_block')
        w.put(x, 5, -10, 'lantern')
    storey(w, -7, 8, -11, -6, 11, 5)
    eaves(w, -7, 8, -11, -6, 16, rise=2)
    storey(w, -4, 5, -10, -7, 17, 5)
    eaves(w, -4, 5, -10, -7, 22, rise=2)
    storey(w, -1, 2, -10, -7, 23, 4, bay=3)
    eaves(w, -1, 2, -10, -7, 27, rise=9, reach=3)
    for x, z in ((0, -9), (1, -9), (0, -8), (1, -8)):                        # a finial of gold
        w.put(x, 32, z, 'gold_block')
    w.column(0, -9, 33, 35, 'end_rod')
    for x in (-3, 4):                                                        # and gold over the door
        w.put(x, 13, -5, 'gold_block')
    for x, z, c, t, g in ((-10, 1, 'red_wool', 'white_wool', 'chevron'), (-11, 11, 'black_wool', 'yellow_wool', 'bars'), (11, 1, 'white_wool', 'black_wool', 'pole'),
                          (12, 11, 'red_wool', 'yellow_wool', 'steps')):
        if (x, z) in w.ground:
            mast(w, x, z, 11, c, t, g, turn=2 if x < 0 else 0, long=8)
    for x, z in ((-9, 14), (10, 14), (-13, 7), (14, 7)):
        stone_lantern(w, x, z, 2) if clear_of(w, x, z, 1) and (x, z) in w.ground else None
    wood(w, (pine, maple), 6, keep=((0, 7, 12), (0, -8, 17), (-12, 1, 5), (13, 1, 5), (-13, 11, 5), (14, 11, 5)))
    w.pois = [(0, 1, 7), (0, 4, -7), (6, 1, 10)]
    keep_clear(w)
    return w


def sparring_ring():
    """A bowl of stone benches round a raised ring, its ropes strung between four coloured posts and lanterns crossing overhead."""
    def tier(x, z):
        u, v = abs(x - 0.5), abs(z - 0.5)
        if min(u, v) < 3 or max(u, v) < 8 or any(math.hypot(x - a, z - b) < 5.4 for a, b in DOCKS):
            return 0
        return min(6, int((max(u, v) - 8) / 1.5) + 1)
    w = Peak(2403, blobs=((0, 0, 20.5, 20.5),), hills=0.0, rough=0.06, depth=20, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    w.shape(tier, soil=None, rocks=['stone', 'andesite', 'granite'])
    for (x, z), h in list(w.ground.items()):
        u, v = abs(x - 0.5), abs(z - 0.5)
        if h:                                                                # each row: a bench along its front edge, stone behind
            out = ('east' if x > 0 else 'west') if u >= v else ('south' if z > 0 else 'north')
            dx, dz = WAYS[out]
            for y in range(1, h + 1):
                w.put(x, y, z, pick(STONE, x, y, z))
            if w.ground.get((x - dx, z - dz), 0) < h:
                w.put(x, h, z, stair('spruce' if (x + z) % 5 else 'dark_oak', out))
        elif max(u, v) < 9:
            w.put(x, 0, z, pick(('coarse_dirt', 'packed_mud', 'packed_mud', 'terracotta'), x, 0, z, 2))
        elif min(u, v) < 3:
            w.put(x, 0, z, pick(FLAG, x, 0, z, 2))
    for (x, z), h in list(w.ground.items()):                                 # a parapet round the top, broken by posts with lanterns
        if h > 3 and any((x + a, z + b) not in w.ground for a, b in WAYS.values()):
            w.put(x, h + 1, z, 'stone_brick_wall' if (x * 3 + z) % 7 else 'chiseled_stone_bricks')
            w.put(x, h + 2, z, 'lantern') if (x * 3 + z) % 7 == 0 else None
    w.flora(PLANTS, 20)
    for x in range(-5, 7):                                                   # the ring
        for z in range(-5, 7):
            u, v = abs(x - 0.5), abs(z - 0.5)
            w.put(x, 1, z, 'red_concrete' if max(u, v) > 5 else 'dark_oak_planks' if max(u, v) > 4 else 'smooth_sandstone' if (x // 2 + z // 2) % 2 else 'birch_planks')
            for y in range(2, 9):
                w.clear(x, y, z)
    for (x, z), c in zip(((-5, -5), (6, -5), (6, 6), (-5, 6)), ('red_concrete', 'white_concrete', 'black_concrete', 'yellow_concrete')):
        w.column(x, z, 2, 5, c)
        w.put(x, 6, z, 'gold_block')
        for k in range(-4, 6):
            if k not in (-1, 0, 1, 2):
                w.put(k, 3, z, 'chain[axis=x]')
                w.put(x, 3, k, 'chain[axis=z]')
    for k in range(4):                                                       # a step up to it on each side
        for u, v in ((-1 + k, -6), (-1 + k, 7), (-6, -1 + k), (7, -1 + k)):
            w.put(u, 1, v, 'spruce_slab[type=bottom]')
    for x, z in ((-9, -9), (10, -9), (10, 10), (-9, 10)):                    # masts in the stands, and the lines of lanterns
        w.column(x, z, w.ground[(x, z)] + 1, 13, POST)
        w.put(x, 14, z, 'gold_block')
    for a, b in (((-9, 13, -9), (10, 13, 10)), ((10, 13, -9), (-9, 13, 10))):
        for s in range(1, 20):
            t = s / 20
            x, z, y = round(a[0] + (b[0] - a[0]) * t), round(a[2] + (b[2] - a[2]) * t), round(13 - 3 * 4 * t * (1 - t) / 1.0)
            w.put(x, y, z, 'chain')
            if s % 3 == 1:
                w.put(x, y - 1, z, 'lantern[hanging=true]')
    for x, z, c in ((-12, -12, 'red_wool'), (13, -12, 'white_wool'), (13, 13, 'black_wool'), (-12, 13, 'yellow_wool')):
        if (x, z) in w.ground:                                               # each corner's colours at the back of its stand
            y = w.ground[(x, z)]
            s = Stamp(w, x, z, 0)
            for k in range(-1, 2):
                w.put(x + k, y + 5, z, 'dark_oak_log[axis=x]')
                for j in range(1, 5):
                    w.put(x + k, y + j, z, c if (k + j) % 3 else 'red_terracotta' if c != 'red_wool' else 'white_wool')
    w.pois = [(0, 2, 0), (8, 1, 1)]
    keep_clear(w)
    return w


def training_posts():
    """Drill ground: ranks of wooden posts to strike, poles of every height to step across, and one practice post built for giants."""
    w = Peak(2404, blobs=((3, 3, 19, 17), (-9, -9, 13, 12), (12, -12, 8, 8)), hills=0.6,
             spurs=([(0, 0), (-5, -4), (-6, -8)],))
    w.cover(('packed_mud', 'coarse_dirt', 'terracotta', 'packed_mud'), 3, area=lambda x, z: math.hypot(x - 9, z - 9) < 8 or math.hypot(x + 10, z + 10) < 7.5)
    w.cover(TURF)
    w.flora(PLANTS, 150)
    w.pave(TRACK)
    for x in range(5, 16, 3):                                                # the ranks
        for z in range(5, 16, 3):
            if clear_of(w, x, z, 0.8) and math.hypot(x, z) < 20 and (x, z) in w.ground:
                dummy(w, x, z, (x + z) % 4)
    gx, gz = -11, -10                                                        # the giant: a post with arms, a padded chest and a belt
    w.found(gx - 5, gx + 6, gz - 5, gz + 6, ('packed_mud', 'coarse_dirt', 'packed_mud'), height=20)
    for y in range(1, 17):
        for x in range(-2, 4):
            for z in range(-2, 4):
                d = math.hypot(x - 0.5, z - 0.5)
                r = 3.1 if y in (1, 2) else 2.6 if 6 <= y <= 11 else 1.8
                if d <= r:
                    w.put(gx + x, y, gz + z, 'polished_andesite' if y < 3 else 'gold_block' if y == 7 and z > 2 and x in (0, 1) else 'black_wool' if y == 7
                          else pick(('red_wool', 'red_wool', 'red_terracotta'), x, y, z) if 6 <= y <= 11 and d > 1.8 else 'stripped_spruce_log' if d <= 1.8 else 'red_wool')
    for (dx, dz), y in (((1, 0), 13), ((-1, 0), 13), ((0, 1), 9), ((0, 1), 13), ((1, 0), 5)):
        for k in range(2, 8):
            for j in (0, 1):
                x, z = (0 if dx == 0 else dx * k + (dx > 0)), (0 if dz == 0 else dz * k + (dz > 0))
                w.put(gx + x + (j if dz else 0), y, gz + z + (j if dx else 0), f'stripped_dark_oak_log[axis={"x" if dx else "z"}]' if k < 7 else 'red_concrete')
    for y, r in ((17, 2.2), (18, 1.2)):
        for x in range(-3, 5):
            for z in range(-3, 5):
                if math.hypot(x - 0.5, z - 0.5) <= r:
                    w.put(gx + x, y, gz + z, 'hay_block')
    for x, z, h in ((-14, 5, 1), (-12, 6, 1), (-13, 8, 2), (-11, 9, 3), (-9, 7, 3), (-7, 8, 4), (-8, 10, 4), (-6, 12, 3), (-8, 13, 2), (-10, 12, 2), (-11, 14, 1), (-6, 5, 2),
                    (-9, 4, 1), (-4, 14, 2)):                                # the stepping poles, a jump apart
        if clear_of(w, x, z, 0) and (x, z) in w.ground:
            y = w.ground[(x, z)]
            w.column(x, z, y + 1, y + h, 'stripped_dark_oak_log')
            w.put(x, y + h, z, 'dark_oak_log')
    cx, cz = 12, -11                                                         # an open shed where the staves are kept
    w.found(cx - 5, cx + 5, cz - 4, cz + 3, BOARDS, height=12)
    for x in (-4, 0, 4):
        w.column(cx + x, cz - 3, 1, 4, POST)
        w.column(cx + x, cz + 2, 1, 4, POST)
    for x in range(-4, 5):
        if x % 4:
            box(w, cx + x, cx + x, 1, 4, cz - 3, cz - 3, PAPER)
            w.put(cx + x, 2, cz - 2, 'bamboo_fence')
            w.put(cx + x, 1, cz - 2, 'dark_oak_slab[type=bottom]')
            w.put(cx + x, 3, cz - 2, 'bamboo_fence')
        w.put(cx + x, 4, cz + 2, BEAM)
    eaves(w, cx - 4, cx + 4, cz - 3, cz + 2, 5, rise=9)
    for x, z in ((3, 4), (-3, -5), (4, -8), (3, 14)):
        stone_lantern(w, x, z) if clear_of(w, x, z, 0) else None
    wood(w, (maple, pine), 6, keep=((9, 9, 11), (gx, gz, 9), (-9, 9, 8), (cx, cz, 9)))
    w.pois = [(-6, 1, -5), (cx, 1, cz)]
    keep_clear(w)
    return w


def waterfall_shrine():
    """A cliff with a river falling off it into a pool, a hollow behind the falling water to stand and train in, and a hall across the way."""
    fx = (6, 11)

    def cliff(x, z):
        d = math.hypot((x - 9) / 12.5, (z + 15) / 8.0) + (noise(x, z, 5, 4) - 0.5) * 0.3
        if min(math.hypot(x - a, z - b) for a, b in DOCKS) < 5 or z > -8 or x < 4:
            return None
        return round(15 - max(0, d - 0.75) * 26 - noise(x, z, 6, 5) * 2) if d < 1.2 else None
    w = Peak(2405, blobs=((0, 0, 19, 19), (12, -13, 11, 9), (-11, 8, 9, 9)), hills=0.8, depth=18,
             paths=[[(0, -D), (-1, -8), (0, 4)], [(D, 0), (12, 5), (0, 4)], [(0, D), (0, 4)], [(-D, 0), (-8, 2), (0, 4)], [(-8, 2), (-10, -4)]])
    w.cover(TURF)
    w.flora(PLANTS, 170)
    w.pave(TRACK)
    w.shape(lambda x, z: max(w.ground[(x, z)], cliff(x, z) or 0) if (x, z) not in w.road else None, soil=None, rocks=['stone', 'granite', 'andesite', 'stone', 'mossy_cobblestone'])
    for (x, z), h in list(w.ground.items()):
        if h > 2:
            w.put(x, h, z, pick(('grass_block', 'moss_block', 'grass_block', 'stone'), x, h, z, 3))
    pond(w, lambda x, z: math.hypot((x - 8.5) / 6.4, (z + 3.4) / 4.4) + (noise(x, z, 8, 4) - 0.5) * 0.2, deep=2, rim=('mossy_cobblestone', 'moss_block', 'andesite', 'stone'))
    box(w, fx[0] - 4, fx[1] + 4, 1, 13, -13, -9, ('stone', 'granite', 'andesite', 'stone', 'mossy_cobblestone'), 3)
    for x in range(fx[0] - 4, fx[1] + 5):
        for z in range(-13, -8):
            w.ground[(x, z)] = 13
            w.put(x, 0, z, 'stone')
            for y in range(14, 19):
                w.clear(x, y, z)
            w.put(x, 14, z, pick(('grass_block', 'moss_block', 'stone'), x, 0, z, 2)) if not fx[0] <= x <= fx[1] else None
            w.ground[(x, z)] = 14 if not fx[0] <= x <= fx[1] else 13
    for x in range(fx[0], fx[1] + 1):                                        # the river: a walled bed on top, then the fall
        for z in range(-12, -8):
            w.put(x, 13, z, 'water[level=0]')
            w.put(x, 12, z, 'stone')
        w.put(x, 13, -13, 'mossy_cobblestone')
        w.put(x, 14, -13, 'moss_block')
        w.put(x, 13, -8, 'water[level=1]')
        for y in range(1, 13):
            w.put(x, y, -8, 'water[level=8]')
        for z in (-8, -7):                                                   # the pool reaches under it
            w.put(x, 0, z, 'water')
            w.put(x, -1, z, 'stone')
            w.ground[(x, z)] = -1
    for x in (fx[0] - 1, fx[1] + 1):
        for z in (-8, -7):
            h = 13 if z == -8 else 7
            w.column(x, z, 0, h, 'mossy_cobblestone')
            w.ground[(x, z)] = h
        w.put(x, 14, -8, 'moss_block')
    for x in range(fx[0] - 1, fx[1] + 2):                                    # the hollow behind it
        for z in range(-12, -8):
            for y in range(1, 5):
                if x not in (fx[0] - 1, fx[1] + 1) or y < 4:
                    w.clear(x, y, z)
            w.put(x, 0, z, pick(('polished_andesite', 'stone_bricks', 'mossy_stone_bricks'), x, 0, z))
    w.put(fx[0] + 1, 4, -11, 'lantern[hanging=true]')
    w.put(fx[1] - 1, 4, -11, 'lantern[hanging=true]')
    w.put(fx[0] + 2, 1, -12, 'chiseled_stone_bricks')
    w.put(fx[0] + 3, 1, -12, 'chiseled_stone_bricks')
    w.put(fx[0] + 2, 2, -12, 'gold_block')
    w.put(fx[0] + 3, 2, -12, 'gold_block')
    for x in range(1, fx[0]):                                                # a passage into it through the cliff's west flank
        for z in (-11, -10):
            for y in range(1, 4):
                w.clear(x, y, z)
            w.put(x, 0, z, pick(TRACK, x, 0, z)) if (x, z) in w.ground else None
    cx, cz = -11, -10                                                        # the hall across the way
    w.found(cx - 7, cx + 7, cz - 6, cz + 5, FLAG, height=16)
    for x in range(cx - 6, cx + 7):
        for z in range(cz - 5, cz + 4):
            w.put(x, 1, z, pick(BOARDS, x, 0, z) if abs(x - cx) < 6 and cz - 5 < z < cz + 3 else 'stone_bricks')
    storey(w, cx - 4, cx + 4, cz - 4, cz + 1, 2, 5, doors=(('south', cx - 1, cx + 1),))
    eaves(w, cx - 4, cx + 4, cz - 4, cz + 1, 7, rise=9)
    for x in (cx - 1, cx, cx + 1):
        w.put(x, 1, cz + 4, stair('stone_brick', 'north'))
    w.put(cx, 6, cz - 1, 'lantern[hanging=true]')
    w.put(cx, 7, cz - 1, 'dark_oak_planks')
    w.put(cx, 2, cz - 3, 'chiseled_stone_bricks')
    w.put(cx, 3, cz - 3, 'gold_block')
    for x, z in ((3, 1), (14, 3), (-5, -4), (-14, -2), (3, 10)):
        stone_lantern(w, x, z, 2 if x == 3 and z == 10 else 1) if clear_of(w, x, z, 0) and w.ground.get((x, z), 9) < 2 else None
    wood(w, (maple, pine, pine), 9, keep=((8, -8, 12), (cx, cz, 10), (8, -3, 9)))
    w.pois = [(fx[0] + 2, 1, -10), (cx, 2, cz)]
    keep_clear(w)
    return w


def banner_court():
    """A long paved court between two files of banners, each a school's colours twice the height of a man and more, with a drum house at its head."""
    w = Peak(2406, blobs=((0, 0, 14, 20), (0, 0, 20, 9), (-8, -10, 9, 10), (9, -10, 9, 10), (-8, 11, 8, 8), (9, 11, 8, 8)), rough=0.08, hills=0.0,
             paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    w.cover(TURF)
    w.flora(PLANTS, 90)
    w.pave(FLAG)
    w.found(-10, 11, -14, 14, FLAG, height=20)
    for x in range(-10, 12):
        for z in range(-14, 15):
            u = abs(x - 0.5)
            if u < 2:
                w.put(x, 0, z, pick(('red_terracotta', 'red_terracotta', 'red_concrete'), x, 0, z))
            elif u < 3:
                w.put(x, 0, z, 'polished_blackstone' if z % 4 else 'gold_block')
            elif u > 9.8 or z in (-14, 14):
                w.put(x, 0, z, 'polished_andesite')
            elif (x + z) % 6 == 0 or (x - z) % 6 == 0:
                w.put(x, 0, z, 'smooth_stone')
    colours = (('red_wool', 'yellow_wool', 'chevron'), ('white_wool', 'black_wool', 'bars'), ('black_wool', 'red_wool', 'steps'), ('yellow_wool', 'black_wool', 'pole'),
               ('blue_wool', 'white_wool', 'chevron'), ('green_wool', 'yellow_wool', 'bars'), ('white_wool', 'red_wool', 'pole'), ('purple_wool', 'white_wool', 'steps'))
    for i, z in enumerate((-10, -5, 5, 10)):
        for side in (0, 1):
            c, t, g = colours[i * 2 + side]
            x = -9 if side == 0 else 10
            mast(w, x, z, 14 if z in (-10, 10) else 12, c, t, g, turn=0 if side == 0 else 2, long=9, wide=4)
    for x, z in ((-5, -14), (6, -14), (-5, 14), (6, 14), (-6, 0), (7, 0)):
        if clear_of(w, x, z, 0.5):
            stone_lantern(w, x, z, 2)
    for z0, turn in ((-9, 0),):                                              # the drum house: an open roof on red posts over the way
        for x in (-4, 5):
            for z in (z0 - 3, z0 + 3):
                w.put(x, 1, z, 'chiseled_stone_bricks')
                w.column(x, z, 2, 7, 'red_concrete')
        for x in range(-4, 6):
            for z in (z0 - 3, z0 + 3):
                w.put(x, 8, z, 'dark_oak_log[axis=x]')
        for z in range(z0 - 2, z0 + 3):
            for x in (-4, 5):
                w.put(x, 8, z, 'dark_oak_log[axis=z]')
        eaves(w, -4, 5, z0 - 3, z0 + 3, 9, rise=2)
        storey(w, -2, 3, z0 - 1, z0 + 1, 10, 4, bay=5)
        eaves(w, -2, 3, z0 - 1, z0 + 1, 14, rise=9)
        for x in range(-4, 6):
            for z in range(z0 - 3, z0 + 4):
                w.put(x, 9, z, 'dark_oak_planks') if -3 < x < 4 else None
        for x in (0, 1):
            w.put(x, 8, z0, 'chain')
            w.put(x, 7, z0, 'lantern[hanging=true]')
    for x, t in ((-7, 1), (8, 3)):
        drum(w, x, -12, 0)
    for x, z, c in ((-14, -3, 'red'), (-14, 4, 'white'), (15, -3, 'black'), (15, 4, 'yellow')):      # small flags on the side lawns
        if (x, z) in w.ground and clear_of(w, x, z, 0):
            y = w.ground[(x, z)]
            w.column(x, z, y + 1, y + 3, 'dark_oak_fence')
            w.put(x, y + 4, z, 'dark_oak_planks')
            w.put(x, y + 5, z, f'{c}_banner[rotation={4 if x > 0 else 12}]')
    wood(w, (maple,), 5, keep=((0, 0, 14.5),), edge=1.0)
    w.pois = [(0, 1, 0), (0, 1, -9)]
    keep_clear(w)
    return w


def stone_lanterns():
    """A mossy wood of stone lanterns, dozens of them along the path, and one so great that the road runs between its feet."""
    w = Peak(2407, blobs=((0, 0, 18, 19), (-11, 9, 10, 10), (11, 8, 9, 9), (0, -10, 12, 11)), hills=2.4,
             paths=[[(0, -D), (0, 0)], [(D, 0), (11, 6), (5, 7), (0, 0)], [(0, D), (-6, 13), (-9, 7), (0, 0)], [(-D, 0), (-12, -6), (-6, -7), (0, 0)]])
    w.cover(('moss_block', 'grass_block', 'moss_block', 'podzol', 'grass_block'), 4)
    w.flora(['fern'] * 5 + ['short_grass'] * 5 + ['azure_bluet', 'lily_of_the_valley'], 210)
    w.pave(('mossy_cobblestone', 'cobblestone', 'packed_mud', 'andesite'))
    w.round_court(0, 0, 7, ('stone_bricks', 'mossy_stone_bricks', 'andesite', 'stone_bricks'), rim=('mossy_cobblestone', 'polished_andesite'), height=26)
    s = ('stone_bricks', 'andesite', 'stone_bricks', 'polished_andesite', 'mossy_stone_bricks')
    for x in range(-7, 9):                                                   # the great lantern: four splayed feet, a waist, a lit house, a broad cap
        for z in range(-7, 9):
            u, v = abs(x - 0.5), abs(z - 0.5)
            m, d = max(u, v), math.hypot(u, v)
            for y in range(1, 7):
                spread = 5.2 - y * 0.42
                if spread - 1.4 <= u <= spread + 0.4 and spread - 1.4 <= v <= spread + 0.4:
                    w.put(x, y, z, pick(s, x, y, z))
            if m <= 4:
                w.put(x, 7, z, pick(s, x, 7, z))
            if m <= 5 and not (u > 4 and v > 4):
                w.put(x, 8, z, 'polished_andesite' if m > 4 else 'stone_bricks')
            if m <= 3:
                for y in range(9, 13):
                    if u > 2 and v > 2:
                        w.put(x, y, z, 'chiseled_stone_bricks' if y == 9 else 'stone_bricks')
                    elif m > 2:
                        w.put(x, y, z, 'orange_stained_glass' if 9 < y < 12 and min(u, v) < 2 else pick(s, x, y, z))
                    elif m < 1.6:
                        w.put(x, y, z, GLOW)
            for y, r in ((13, 6.6), (14, 5.4), (15, 4.2), (16, 2.8)):
                if m <= r and d <= r + (2.4 if y == 13 else 1.2):
                    w.put(x, y, z, pick(('deepslate_tiles', 'polished_deepslate', 'deepslate_tiles'), x, y, z) if m > r - 1.2 or y == 13 else 'stone')
            if u > 6 and v > 6:
                w.put(x, 13, z, 'deepslate_tiles')
                w.put(x, 14, z, 'deepslate_tile_slab[type=bottom]')
            if m < 1:
                w.column(x, z, 17, 18, 'polished_andesite')
                w.put(x, 19, z, 'gold_block')
    for x in (0, 1):
        w.put(x, 6, 0, 'lantern[hanging=true]')
    spots = sorted({(x + a, z + b) for x, z in w.road for a in (-2, 3) for b in (-2, 3)})
    done = []
    for x, z in spots:                                                       # a lantern every few paces, on alternate sides
        if clear_of(w, x, z, 0) and min(math.hypot(x - a, z - b) for a, b in DOCKS) > 5 and math.hypot(x, z) > 8.6 and all(math.hypot(x - a, z - b) > 4.2 for a, b in done):
            stone_lantern(w, x, z, 2 if len(done) % 3 == 0 and clear_of(w, x, z, 1.4) else 1)
            done.append((x, z))
    for x, z in ((-13, 12), (12, 12), (-9, -13), (10, -12), (14, 5), (-15, 5)):
        if (x, z) in w.ground and all(math.hypot(x - a, z - b) > 4 for a, b in done) and clear_of(w, x, z, 1.6):
            stone_lantern(w, x, z, 2)
            done.append((x, z))
    wood(w, (maple, maple, pine), 11, keep=[(0, 0, 11)] + [(a, b, 3) for a, b in done])
    w.pois = [(0, 1, 0), (0, 1 + w.ground[(0, 8)], 8)]
    keep_clear(w)
    return w


def boulder_yard():
    """Where strength is tried: a boulder as big as a house, split by one blow, stones slung from frames, and rows of round weights."""
    w = Peak(2408, blobs=((0, 0, 19, 17), (9, 9, 12, 11), (-12, -9, 9, 10)), hills=1.4,
             paths=[[(0, -D), (-2, -9), (0, 0)], [(D, 0), (9, -2), (0, 0)], [(0, D), (1, 9), (0, 0)], [(-D, 0), (-9, 2), (0, 0)], [(0, 0), (-3, -8), (-10, -9)]])
    w.cover(('terracotta', 'coarse_dirt', 'packed_mud', 'granite', 'coarse_dirt'), 4, area=lambda x, z: math.hypot(x - 2, z) < 13)
    w.cover(('coarse_dirt', 'grass_block', 'grass_block', 'granite'), 4)
    w.flora(['short_grass'] * 5 + ['dead_bush', 'fern'], 110)
    w.pave(TRACK)
    bx, bz = -10, -9                                                         # the split boulder, the way in cut clean through it
    w.found(bx - 7, bx + 7, bz - 7, bz + 7, ('coarse_dirt', 'packed_mud', 'granite'), height=16)
    cut = lambda a, b, c: abs(c - a * 0.12 + b * 0.1) > 2.2 + max(0, b) * 0.2
    boulder(w, bx, 5, bz, 8.2, ('granite', 'granite', 'stone', 'polished_granite', 'andesite'), squash=0.95, keep=lambda a, b, c: cut(a, b, c) and b > -5)
    for a in range(-8, 9):                                                   # the faces of the cut, smooth and pale
        for y in range(1, 14):
            for c in (-1, 1):
                for k in range(1, 6):
                    at = (bx + a, y, bz + c * k)
                    if at in w and cut(a, y - 5, c * k):
                        if not cut(a, y - 5, c * (k - 1)):
                            w.put(*at, pick(('polished_granite', 'polished_granite', 'granite', 'terracotta'), a, y, c, 2))
                        break
    for a in (-5, 0, 5):
        for c in (-1, 0, 1):
            w.put(bx + a, 0, bz + c, 'shroomlight') if c == 0 and a else None
    for x, z, r, t in ((10, 9, 2.8, 0), (7, -10, 1.8, 0)):   # stones slung from tripods
        w.found(x - 4, x + 4, z - 3, z + 3, ('coarse_dirt', 'packed_mud', 'terracotta'), height=12) if clear_of(w, x, z, 2) else None
        if not clear_of(w, x, z, 2):
            continue
        h = 9 if r > 2 else 7
        s = Stamp(w, x, z, t)
        for a in (-4, 4):
            for k in range(1, h + 1):
                s.put(a - (k // 4) * (1 if a > 0 else -1), k, -2 + round(2 * k / h), POST)
                s.put(a - (k // 4) * (1 if a > 0 else -1), k, 2 - round(2 * k / h), POST)
        for a in range(-4, 5):
            s.put(a, h + 1, 0, 'dark_oak_log[axis=x]')
        top = round(3 + r) + 1
        boulder(w, x, 3 + (r < 2), z, r, ('stone', 'andesite', 'granite', 'polished_andesite'))
        for y in range(top, h + 1):
            w.put(x, y, z, 'chain') if (x, y, z) not in w else None
        s.put(-4, h, 0, 'lantern[hanging=true]') if h < 8 else None
    for i in range(4):                                                       # the weights, small to large
        x, z, r = -13 + i * 3, 9, 0.8 + i * 0.35
        if clear_of(w, x, z, r) and (x, z) in w.ground:
            boulder(w, x, w.ground[(x, z)] + 1 + round(r * 0.8), z, r + 0.4, ('smooth_stone', 'polished_andesite', 'stone'), squash=1)
            w.put(x, w.ground[(x, z)] + 2 + round(r * 2), z, 'iron_block' if i > 1 else 'dark_oak_fence')
    for x, z, r in ((15, -8, 2.6), (-15, 4, 2.0), (6, 16, 1.8), (-6, 14, 1.8)):
        if (x, z) in w.ground and clear_of(w, x, z, r):
            boulder(w, x, w.ground[(x, z)] + 1, z, r)
    for x, z in ((3, 4), (-4, 4), (4, -5), (3, 13)):
        stone_lantern(w, x, z) if clear_of(w, x, z, 0) else None
    wood(w, (pine,), 6, keep=((bx, bz, 12), (10, 9, 9), (7, -10, 7), (15, -8, 5), (-8, 9, 8), (-15, 4, 4), (6, 16, 4)))
    w.pois = [(bx, 1, bz), (0, 1, 0)]
    keep_clear(w)
    return w


def bamboo_court():
    """Tall bamboo on every side, a sunk court cut out of it, and a lookout on stilts with a stair winding up to its roofed deck."""
    trails = [[(0, -D), (0, -11), (6, -9), (5, 0)], [(D, 0), (5, 0)], [(0, D), (-2, 12), (3, 7), (0, 0)], [(-D, 0), (-11, 3), (-5, 0), (0, 0)], [(5, 0), (0, 0)], [(-5, 0), (-9, -7)]]
    w = Peak(2409, blobs=((0, 0, 19, 19), (13, 11, 9, 9), (-10, -11, 10, 9)), hills=1.2, paths=trails)
    w.cover(('podzol', 'grass_block', 'podzol', 'coarse_dirt', 'moss_block'), 4)
    w.pave(('coarse_dirt', 'packed_mud', 'packed_mud'))
    w.round_court(0, 0, 7, ('bamboo_mosaic', 'bamboo_planks', 'bamboo_mosaic'), rim=('stripped_bamboo_block', 'bamboo_block'), height=12)
    for x in range(-6, 7):
        for z in range(-6, 7):
            if math.hypot(x, z) <= 6.2:
                lay = (x // 3 + z // 3) % 2
                w.put(x, 0, z, 'stripped_bamboo_block[axis=x]' if lay and z % 3 else 'stripped_bamboo_block[axis=z]' if not lay and x % 3 else 'bamboo_mosaic')
    for a in range(0, 360, 30):                                              # a low rail and lanterns round the court
        t = math.radians(a + 15)
        x, z = round(7.6 * math.cos(t)), round(7.6 * math.sin(t))
        if clear_of(w, x, z, 0):
            y = w.ground.get((x, z), 0)
            w.column(x, z, y + 1, y + 3, 'bamboo_block')
            w.put(x, y + 4, z, 'lantern')
    tx, tz = -11, -10                                                        # the lookout
    w.found(tx - 5, tx + 5, tz - 5, tz + 5, ('podzol', 'coarse_dirt', 'podzol'), height=24)
    for a in (-3, 3):
        for b in (-3, 3):
            w.column(tx + a, tz + b, 1, 15, 'bamboo_block')
    for y in (4, 8):
        for k in range(-3, 4):
            for a, b, ax in ((k, -3, 'x'), (k, 3, 'x'), (-3, k, 'z'), (3, k, 'z')):
                if abs(k) < 3:
                    w.put(tx + a, y, tz + b, f'bamboo_block[axis={ax}]') if not (y == 4 and b == 3) else None
    ring = [(x, 4) for x in range(-1, 5)] + [(4, z) for z in range(3, -5, -1)] + [(x, -4) for x in range(3, -5, -1)] + [(-4, z) for z in range(-3, 5)]
    for i, (x, z) in enumerate(ring):                                        # the stair round its outside
        h = 1 + min(11.0, (i + 1) * 0.5)
        ox, oz = x + (x == 4) - (x == -4), z + (z == 4) - (z == -4)
        for a, b in ((x, z), (ox, oz)):
            y, kind = (int(h) - 1, 'top') if h == int(h) else (int(h), 'bottom')
            w.put(tx + a, y, tz + b, f'bamboo_mosaic_slab[type={kind}]')
            for k in range(1, 4):
                w.clear(tx + a, y + k, tz + b) if 'bamboo_block' not in w.get((tx + a, y + k, tz + b), '') else None
    for x in range(-4, 5):
        for z in range(-4, 5):
            if max(abs(x), abs(z)) <= 3 or (x == -4 and z > 1) or (z == 4 and x < 0 and x > -5):
                w.put(tx + x, 11, tz + z, 'bamboo_planks')
                for y in range(12, 15):
                    w.clear(tx + x, y, tz + z) if not (abs(x) == 3 and abs(z) == 3) else None
                if max(abs(x), abs(z)) == 3 and not (x == -3 and z > 0) and not (abs(x) == 3 and abs(z) == 3):
                    w.put(tx + x, 12, tz + z, 'bamboo_fence')
    eaves(w, tx - 3, tx + 3, tz - 3, tz + 3, 16, rise=9, tile='bamboo_mosaic', beam='bamboo_block')
    w.put(tx, 16, tz, 'bamboo_planks')
    w.put(tx, 15, tz, 'lantern[hanging=true]')
    for z in (-2, 4):                                                        # a gate of bamboo where the east road comes in
        w.column(12, z, 1, 6, 'bamboo_block')
        w.put(12, 7, z, 'lantern')
    for z in range(-3, 6):
        w.put(12, 6, z, 'bamboo_block[axis=z]') if z not in (-2, 4) else None
    for (x, z), h in sorted(w.ground.items()):                               # the grove
        if math.hypot(x, z) < 9 or not clear_of(w, x, z, 0.4) or max(abs(x - tx), abs(z - tz)) <= 7 or (x == 12 and abs(z) < 7):
            continue
        dense = noise(x, z, 44, 5)
        if dense > 0.36 and w.r.random() < 0.62 and w.get((x, h, z)) in ('podzol', 'grass_block', 'coarse_dirt', 'moss_block') and (x, h + 1, z) not in w:
            tall = w.r.randint(6, 12)
            for k in range(1, tall + 1):
                leaf = 'large' if k >= tall - 1 else 'small' if k == tall - 2 else 'none'
                w.put(x, h + k, z, f'bamboo[age=1,leaves={leaf},stage=1]')
    w.flora(['fern', 'fern', 'short_grass'], 90)
    for x, z in ((8, 6), (-8, 7), (3, -13)):
        stone_lantern(w, x, z) if clear_of(w, x, z, 0) and (x, w.ground.get((x, z), 0) + 1, z) not in w else None
    w.pois = [(0, 1, 0), (tx, 12, tz)]
    keep_clear(w)
    return w


def tatami_hall():
    """A broad low hall of mats and paper screens standing open at both ends across the road, with a verandah and a carp pond beside it."""
    w = Peak(2410, blobs=((0, 0, 20, 18), (12, 9, 10, 10), (-12, -9, 9, 9)), hills=1.0, depth=15,
             paths=[[(0, -D), (0, -9)], [(D, 0), (16, 5), (12, 13), (0, 13)], [(0, D), (0, 9)], [(-D, 0), (-16, 6), (-10, 12), (0, 13)]])
    w.cover(('grass_block', 'moss_block', 'grass_block', 'coarse_dirt'), 4)
    w.flora(PLANTS, 150)
    w.pave(('polished_andesite', 'andesite', 'packed_mud', 'cobblestone'))
    x0, x1, z0, z1 = -9, 10, -7, 6
    w.found(x0 - 3, x1 + 3, z0 - 3, z1 + 3, ('andesite', 'cobblestone', 'polished_andesite', 'coarse_dirt'), height=22)
    for x in range(x0 - 2, x1 + 3):
        for z in range(z0 - 2, z1 + 3):
            inside = x0 <= x <= x1 and z0 <= z <= z1
            w.put(x, 1, z, 'spruce_planks' if not inside else 'dark_oak_planks')
            if x0 < x < x1 and z0 < z < z1:                                  # the mats: pale rectangles bound in green
                u, v = (x - x0 - 1) % 6, (z - z0 - 1) % 4
                w.put(x, 1, z, 'green_terracotta' if u == 5 or v == 3 else 'bamboo_mosaic' if (u // 3 + (z - z0) // 4) % 2 else 'birch_planks')
    for z, way in ((z0 - 3, 'south'), (z1 + 3, 'north')):
        for x in range(-2, 4):
            w.put(x, 1, z, stair('polished_andesite', way))
    storey(w, x0, x1, z0, z1, 2, 6, doors=(('north', -2, 3), ('south', -4, 5), ('west', -2, 1), ('east', -2, 1)), bay=4)
    for x in range(x0 - 2, x1 + 3):                                          # verandah posts
        for z in (z0 - 2, z1 + 2):
            if (x - x0 + 2) % 5 == 0 and not -3 < x < 4:
                w.column(x, z, 2, 6, 'dark_oak_fence')
                w.put(x, 7, z, 'dark_oak_planks')
    eaves(w, x0, x1, z0, z1, 8, rise=3, reach=3)
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            if x in (x0 + 5, x1 - 5) and z in (-3, 2):
                w.column(x, z, 2, 7, 'red_concrete')
    storey(w, x0 + 3, x1 - 3, z0 + 3, z1 - 3, 10, 3, bay=2)                  # a low clerestory, and the great roof above it
    eaves(w, x0 + 3, x1 - 3, z0 + 3, z1 - 3, 13, rise=9)
    for x in (-3, 4):
        for z in (-3, 2):
            w.put(x, 7, z, 'dark_oak_log[axis=x]')
            w.put(x, 6, z, 'lantern[hanging=true]')
    for z in (3, 4):                                                         # racks of staves by both side walls
        w.put(x1 - 1, 2, z, 'dark_oak_slab[type=bottom]')
        w.put(x1 - 1, 3, z, 'bamboo_fence')
        w.put(x0 + 1, 2, z, 'dark_oak_slab[type=bottom]')
        w.put(x0 + 1, 3, z, 'bamboo_fence')
    wet = pond(w, lambda x, z: math.hypot((x - 17) / 4.2, (z - 11) / 7) + (noise(x, z, 4, 3) - 0.5) * 0.3 if x > 13 else 2, deep=2, rim=('mossy_cobblestone', 'andesite', 'moss_block'))
    for i, (x, z) in enumerate(sorted(wet)):
        if i % 9 == 4:
            w.put(x, w.ground[(x, z)], z, ('orange_concrete', 'white_concrete', 'red_concrete')[i % 3])
        elif i % 11 == 5:
            w.put(x, 1, z, 'lily_pad')
    for x, z in ((7, 16), (-4, 14), (4, -14), (-5, -13), (-16, -6)):
        stone_lantern(w, x, z, 2 if x in (-16, 7) else 1) if clear_of(w, x, z, 0.6) and (x, z) in w.ground else None
    wood(w, (maple, pine), 8, keep=((0, 0, 15), (17, 11, 7)), edge=1.0)
    w.pois = [(0, 2, 0), (0, 1, 13)]
    keep_clear(w)
    return w


def gong_tower():
    """A stepped mound of stone with a stair on every side, four red pillars on top of it, and hung between them a gong you can hear islands away."""
    w = Peak(2411, blobs=((0, 0, 17, 17), (12, 12, 8, 8), (-12, -12, 8, 8), (12, -12, 7, 7), (-12, 12, 7, 7)), hills=0.0, rough=0.1, depth=20,
             paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    w.cover(TURF)
    w.flora(PLANTS, 130)
    w.pave(FLAG)

    def step(x, z):
        m = max(abs(x - 0.5), abs(z - 0.5))
        lane = min(abs(x - 0.5), abs(z - 0.5)) < 2
        if lane and m > 5.6:
            return max(0, min(6, round(6 - (m - 6.5))))
        return 6 if m < 7 else 4 if m < 9 else 2 if m < 11 else None
    w.shape(step, soil=None, rocks=['stone', 'andesite', 'granite'])
    for x in range(-12, 14):
        for z in range(-12, 14):
            h = w.ground.get((x, z), 0)
            m = max(abs(x - 0.5), abs(z - 0.5))
            if m > 12 or h == 0:
                continue
            lane = min(abs(x - 0.5), abs(z - 0.5)) < 2 and m > 5.6
            for y in range(1, h + 1):
                w.put(x, y, z, pick(STONE, x, y, z))
            if lane:
                way = ('east' if x < 0 else 'west') if abs(x - 0.5) > abs(z - 0.5) else ('south' if z < 0 else 'north')
                w.put(x, h, z, stair('polished_andesite', way)) if h < 6 or m > 6 else None
            elif m in (8.5, 10.5) or m == 6.5:
                w.put(x, h, z, 'polished_andesite')
                edge_corner = abs(abs(x - 0.5) - abs(z - 0.5)) < 0.1
                if edge_corner:
                    w.put(x, h + 1, z, 'chiseled_stone_bricks')
                    w.put(x, h + 2, z, 'lantern')
                elif m == 6.5:
                    w.put(x, h + 1, z, 'stone_brick_wall')
            else:
                w.put(x, h, z, pick(('grass_block', 'moss_block', 'stone_bricks'), x, h, z, 3) if 7 < m else pick(BOARDS, x, h, z))
    for x in (-4, 5):                                                        # the frame
        for z in (-3, 4):
            for a in (0, 1 if x < 0 else -1):
                w.put(x + a, 7, z, 'polished_andesite')
                w.column(x + a, z, 8, 17, 'red_concrete' if a == 0 else 'red_terracotta')
    for y in (17, 18):
        for x in range(-5, 7):
            for z in (-3, 4):
                w.put(x, y, z, 'dark_oak_log[axis=x]' if y == 17 else BEAM)
        for z in range(-3, 5):
            for x in (-4, 5):
                w.put(x, y, z, 'dark_oak_log[axis=z]' if y == 17 else BEAM)
    for x in range(-4, 6):
        for z in (0, 1):
            w.put(x, 17, z, 'dark_oak_log[axis=x]')
    eaves(w, -4, 5, -3, 4, 19, rise=2, reach=3)
    storey(w, -2, 3, -1, 2, 20, 4, bay=5)
    eaves(w, -2, 3, -1, 2, 24, rise=9)
    for x in range(-4, 6):                                                   # the gong
        for y in range(8, 17):
            d = math.hypot(x - 0.5, y - 11.9)
            if d <= 3.7:
                for z in (0, 1):
                    w.put(x, y, z, 'gold_block' if d > 2.9 or d < 1.2 else 'raw_gold_block' if 1.9 < d <= 2.9 else 'yellow_terracotta')
    for x in (-2, 3):
        w.put(x, 16, 0, 'chain')
        w.put(x, 15, 0, 'chain') if (x, 15, 0) not in w else None
    for z in range(3, 7):                                                    # and the log that strikes it, slung on chains
        w.put(0, 12, z, 'stripped_dark_oak_log[axis=z]')
        w.put(1, 12, z, 'stripped_dark_oak_log[axis=z]')
    for x in (0, 1):
        for y in range(13, 17):
            w.put(x, y, 4, 'chain')
    for x, z in ((-13, -13), (13, 13), (-12, 13), (13, -12)):
        stone_lantern(w, x, z, 2) if (x, z) in w.ground and clear_of(w, x, z, 1.4) else None
    wood(w, (maple, pine), 8, keep=((0.5, 0.5, 14.5), (-13, -13, 3.5), (13, 13, 3.5), (-12, 13, 3.5), (13, -12, 3.5)), apart=4, edge=0.8)
    w.pois = [(0, 7, 3), (3, 7, -5)]
    keep_clear(w)
    return w


def log_run():
    """An obstacle course over a mud pit: a ramp, a beam under swinging logs, a hanging bridge, a wall of rope, and a bell tower at the finish."""
    w = Peak(2412, blobs=((0, 0, 19, 18), (-11, 10, 10, 9), (12, -10, 10, 10)), hills=0.6, depth=16,
             paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    w.cover(('mud', 'packed_mud', 'mud', 'coarse_dirt'), 3, area=lambda x, z: 5 < max(abs(x), abs(z)) < 14)
    w.cover(TURF)
    w.flora(PLANTS, 110)
    w.pave(TRACK)

    def stage(x, z, h=4, r=2):
        w.found(x - r, x + r, z - r, z + r, ('coarse_dirt', 'packed_mud'), height=10)
        for a in range(-r, r + 1):
            for b in range(-r, r + 1):
                if abs(a) == abs(b) == r:
                    w.column(x + a, z + b, 1, h + 2, POST)
                    w.put(x + a, h + 3, z + b, 'lantern')
                w.put(x + a, h, z + b, pick(BOARDS, a, 0, b)) if not abs(a) == abs(b) == r else None
        for a in range(-r + 1, r):
            for b, c in ((a, -r), (a, r), (-r, a), (r, a)):
                w.put(x + b, h - 1, z + c, f'dark_oak_log[axis={"x" if abs(c) == r else "z"}]')
    corners = ((-11, 11), (-11, -10), (12, -10), (12, 11))
    for x, z in corners[:3]:
        stage(x, z)
    for k in range(4):                                                       # the ramp up to the start, faced with cleats
        for a in (-1, 0, 1):
            z = 11 - a
            w.put(-11 + 6 - k, 1 + k, z, stair('spruce', 'west'))
            for y in range(1, 1 + k):
                w.put(-11 + 6 - k, y, z, 'dark_oak_planks')
            for y in range(2 + k, 7):
                w.clear(-11 + 6 - k, y, z)
    for z in range(-7, 9):                                                   # the beam, and the logs that swing across it
        w.put(-11, 4, z, 'stripped_spruce_log[axis=z]')
        w.put(-10, 4, z, 'stripped_spruce_log[axis=z]')
        w.column(-11, z, 1, 3, 'spruce_fence') if z in (-4, 5) else None
        w.column(-10, z, 1, 3, 'spruce_fence') if z in (-4, 5) else None
    for z in (-5, 5):
        for x in (-14, -7):
            if (x, z) in w.ground:
                w.column(x, z, w.ground[(x, z)] + 1, 11, POST)
        for x in range(-14, -6):
            w.put(x, 12, z, 'dark_oak_log[axis=x]')
    for x in (-14, -7):
        for z in range(-5, 6):
            w.put(x, 12, z, 'dark_oak_log[axis=z]')
    for i, z in enumerate((-3, 0, 3)):
        for x in range(-13, -7):
            w.put(x, 12, z, 'dark_oak_log[axis=x]')
        side = (-13, -8, -13)[i]
        for y in range(8, 12):
            w.put(side, y, z, 'chain')
        for a in (0, 1):
            for b in (0, 1):
                w.put(side - a if side < -10 else side + a, 7 - b, z, 'stripped_oak_log[axis=z]')
                w.put(side - a if side < -10 else side + a, 7 - b, z + 1, 'red_concrete')
    rope_bridge(w, (-8, 5, -10), (9, 5, -10), sag=1.0, lights=5)             # the hanging bridge, over the north road
    for i, z in enumerate(range(-7, 6)):                                     # planks set edge to edge, no two at the same height
        h = (5, 5.5, 6, 6, 5.5, 5, 5, 5, 5, 5.5, 6, 6.5, 7)[i]
        for a in (0, 1):
            w.deck(11 + a, z, h, 'dark_oak' if i % 2 else 'spruce')
        if i % 4 == 0 and abs(z) > 2:
            w.column(11, z, 1, math.ceil(h) - 2, 'dark_oak_fence')
            w.column(12, z, 1, math.ceil(h) - 2, 'dark_oak_fence')
    tx, tz = 12, 9                                                           # the tower at the finish
    w.found(tx - 3, tx + 4, tz - 3, tz + 6, ('coarse_dirt', 'packed_mud'), height=24)
    for a in (-3, 3):
        for b in (-3, 3):
            w.column(tx + a, tz + b, 1, 15, POST)
    for a in range(-3, 4):
        for b in range(-3, 4):
            if not (abs(a) == 3 and abs(b) == 3):
                w.put(tx + a, 6, tz + b, pick(BOARDS, a, 1, b))
                if max(abs(a), abs(b)) == 3:
                    w.put(tx + a, 14, tz + b, BEAM)
                    w.put(tx + a, 5, tz + b, f'dark_oak_log[axis={"x" if abs(b) == 3 else "z"}]')
                    if b != -3 and not (b == 3 and a in (-1, 0, 1)):
                        w.put(tx + a, 7, tz + b, 'dark_oak_fence')
    eaves(w, tx - 3, tx + 3, tz - 3, tz + 3, 15, rise=9)
    for y, r in ((12, 0.4), (11, 1.0), (10, 1.0), (9, 1.4)):                 # its bell
        w.disc(tx, y, tz, r, 'gold_block' if y != 10 else 'raw_gold_block')
    w.put(tx, 13, tz, 'chain')
    w.put(tx, 14, tz, 'dark_oak_log[axis=x]')
    w.put(tx + 1, 14, tz, 'dark_oak_log[axis=x]')
    w.put(tx - 1, 14, tz, 'dark_oak_log[axis=x]')
    w.put(tx + 2, 14, tz, 'dark_oak_log[axis=x]')
    w.put(tx - 2, 14, tz, 'dark_oak_log[axis=x]')
    for k in range(6):                                                       # and the way down
        for a in (-1, 0, 1):
            w.found(tx + a, tx + a, tz + 4 + k, tz + 4 + k, ('coarse_dirt',), height=12) if (tx + a, tz + 4 + k) not in w.ground else None
            w.put(tx + a, 6 - k, tz + 4 + k, stair('spruce', 'north'))
            for y in range(7 - k, 12):
                w.clear(tx + a, y, tz + 4 + k)
            for y in range(1, 6 - k):
                w.put(tx + a, y, tz + 4 + k, 'dark_oak_planks')
    for y in range(2, 14):                                                   # the net up the tower's west side
        for b in range(-2, 3):
            w.put(tx - 3, y, tz + b, 'chain' if b % 2 == 0 else 'chain[axis=z]') if y < 5 and (y + b) % 2 == 0 else None
    for x, z in ((3, 4), (-3, -4), (4, -6), (-4, 6)):
        stone_lantern(w, x, z) if clear_of(w, x, z, 0) else None
    wood(w, (pine, maple), 5, keep=((-11, 0, 8), (12, 0, 7), (0, -10, 6), (-10, 11, 7), (12, 11, 9), (12, -10, 6), (-11, -10, 6)))
    w.pois = [(-11, 5, 11), (12, 5, -10), (11, 7, 7)]
    keep_clear(w)
    return w


def meditation_garden():
    """Pale ground raked in rings round dark rocks, a tower of balanced stones that ought to fall and never has, and one deck to sit and look."""
    stones = ((-8, -8, 3.4), (9, -7, 2.4), (7, 9, 3.0), (-10, 9, 2.2))
    w = Peak(2413, blobs=((0, 0, 21, 17), (0, 0, 16, 20)), hills=0.0, rough=0.1, depth=13,
             paths=[[(0, -D), (0, -14), (13, -12), (15, 0)], [(D, 0), (15, 0)], [(0, D), (0, 14), (13, 12), (15, 0)], [(-D, 0), (-15, 0), (-14, 11), (0, 14)], [(15, 0), (10, 1), (4, 1)]])
    bed = lambda x, z: math.hypot(x / 14.2, z / 13.2) < 1
    w.cover(('grass_block', 'moss_block', 'moss_block'), 4)
    w.flora(PLANTS, 80, area=lambda x, z: not bed(x, z))
    w.pave(('polished_andesite', 'andesite', 'cobblestone'))
    for (x, z) in list(w.ground):                                            # the raked bed, its lines bending round every stone
        if bed(x, z) and (x, z) not in w.road:
            near = min(((math.hypot(x - a, z - b) - r) for a, b, r in stones))
            wave = near if near < 5.2 else z + 1.4 * math.sin(x / 3.5)
            w.put(x, 0, z, 'moss_block' if near < 0.8 else 'smooth_sandstone' if int(wave * 1.0) % 2 else 'white_terracotta' if near > 5.2 else 'smooth_quartz')
            w.clear(x, 1, z)
            w.clear(x, 2, z)
    for (x, z) in list(w.ground):
        if not bed(x, z) and any(bed(x + a, z + b) for a, b in WAYS.values()) and (x, z) not in w.road and all(math.hypot(x - a, z - b) > 4 for a, b in DOCKS):
            w.put(x, 1, z, 'mossy_stone_brick_slab[type=bottom]')
    dark = ('tuff', 'andesite', 'polished_andesite', 'stone')
    x, z, _ = stones[0]                                                      # the balanced stones
    y = 1
    for r, squash, off, mats in ((3.6, 0.72, (0, 0), dark), (2.4, 0.9, (1, 0), ('granite', 'polished_granite', 'granite')), (3.1, 0.5, (-1, 1), dark),
                                 (1.4, 1.1, (0, 0), ('calcite', 'polished_diorite', 'calcite')), (2.0, 0.5, (0, 0), ('granite', 'polished_granite', 'granite')),
                                 (0.8, 1.0, (0, 0), ('calcite', 'calcite'))):
        half = max(1, round(r * squash))
        for a in range(-4, 5):
            for b in range(-half, half + 1):
                for c in range(-4, 5):
                    if (a / (r + 0.25)) ** 2 + (b / (half + 0.35)) ** 2 + (c / (r + 0.25)) ** 2 <= 1:
                        w.put(x + off[0] + a, y + half + b, z + off[1] + c, pick(mats, x + a, y + b, z + c, 2))
        y += half * 2 + 1 - (r > 3 and squash < 0.6)
    boulder(w, 9, 1, -7, 2.4, dark)
    boulder(w, 11, 1, -6, 1.5, dark)
    boulder(w, 7, 1, 9, 2.0, dark, squash=1.5)
    boulder(w, -10, 0, 9, 2.0, dark)
    w.ground[(8, 11)] = 0
    pine(w, 5, 11, 9)
    pine(w, -12, 8, 7)
    dx, dz = 0, 1                                                            # the deck, low and roofless, with one lamp and four cushions
    for a in range(-5, 6):
        for b in range(-3, 4):
            w.put(dx + a, 1, dz + b, 'dark_oak_planks' if max(abs(a) - 2, abs(b)) == 3 else 'spruce_planks' if (a + b) % 5 else 'stripped_spruce_log[axis=x]')
            for k in range(2, 6):
                w.clear(dx + a, k, dz + b)
    for b in (0, 1, -1):
        w.put(dx + 6, 1, dz + b, 'spruce_slab[type=bottom]')
    for a, b, c in ((-3, -1, 'red'), (-3, 1, 'white'), (0, -2, 'black'), (0, 2, 'gray')):
        w.put(dx + a, 2, dz + b, f'{c}_carpet')
    for a, b in ((-5, -3), (-5, 3), (5, -3), (5, 3)):
        w.put(dx + a, 2, dz + b, 'dark_oak_fence')
        w.put(dx + a, 3, dz + b, 'lantern')
    for x, z in ((3, -16), (-4, 16), (16, 6), (-17, -5), (16, -7)):
        stone_lantern(w, x, z, 2 if z in (-5, 6) else 1) if clear_of(w, x, z, 0.4) and (x, z) in w.ground else None
    wood(w, (maple,), 6, keep=((0, 0, 14.6),), edge=0.8, within=19)
    w.pois = [(0, 2, 1), (15, 1, 0)]
    keep_clear(w)
    return w


def champions_statue():
    """A champion three storeys tall in a deep stance, fist out over the road, belt knotted in gold, on a plinth in the middle of a round court."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Peak(2414, blobs=((0, 0, 19, 19), (-13, 11, 8, 8), (13, -11, 8, 8)), hills=1.0, r=20,
             paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 7)]])
    w.cover(TURF)
    w.flora(PLANTS, 150)
    w.pave(FLAG)
    w.round_court(0, 0, 10, FLAG, rim=('red_terracotta', 'bricks'), height=30)
    for x in range(-10, 11):
        for z in range(-10, 11):
            d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 45
            if 7.4 < d < 9.2 and min(a, 45 - a) < 5:
                w.put(x, 0, z, 'gold_block' if d > 8.3 else 'polished_blackstone')
    for x in range(-7, 8):                                                   # the plinth: four steps, the third inscribed
        for z in range(-7, 8):
            m = max(abs(x), abs(z))
            if abs(x) == abs(z) == 7:
                continue
            for y in range(1, 5):
                r = 8 - y
                if m <= r:
                    w.put(x, y, z, pick(STONE, x, y, z) if m < r else 'polished_andesite' if y != 3 else 'chiseled_stone_bricks' if (x + z) % 2 else 'polished_blackstone')
    for x in (-1, 0, 1):
        w.put(x, 3, 5, 'gold_block')
    cloth_, skin = ('calcite', 'smooth_quartz', 'calcite', 'white_concrete'), ('polished_granite', 'polished_granite', 'granite')

    def limb(a, b, r0, r1, mats):
        n = int(max(abs(b[i] - a[i]) for i in range(3)) * 2) or 1
        for s in range(n + 1):
            t = s / n
            c, r = [a[i] + (b[i] - a[i]) * t for i in range(3)], r0 + (r1 - r0) * t
            for x in range(math.floor(c[0] - r), math.ceil(c[0] + r) + 1):
                for y in range(math.floor(c[1] - r), math.ceil(c[1] + r) + 1):
                    for z in range(math.floor(c[2] - r), math.ceil(c[2] + r) + 1):
                        if math.dist((x, y, z), c) <= r and y > 4:
                            w.put(x, y, z, pick(mats, x, y, z, 2))
    limb((3.4, 5, 2.6), (2.0, 9.5, 2.0), 1.5, 1.7, cloth_)                   # the front leg, bent, and the back leg, straight
    limb((2.0, 9.5, 2.0), (1.0, 13, 0), 1.8, 1.9, cloth_)
    limb((-3.6, 5, -2.8), (-1.0, 13, -0.4), 1.4, 1.9, cloth_)
    limb((3.4, 5, 3), (3.4, 5, 4), 1.1, 1.0, skin)
    limb((-3.6, 5, -2.6), (-3.8, 5, -1.6), 1.1, 1.0, skin)
    limb((0, 13.4, 0), (0, 19.4, 0.4), 2.5, 3.0, cloth_)                     # the body
    limb((-2.6, 19.6, 0), (2.6, 19.6, 0.6), 1.7, 1.7, cloth_)
    for x in range(-4, 5):                                                   # the belt
        for z in range(-4, 5):
            if any((x, y, z) in w for y in (13, 14)) and not all((x + a, 14, z + b) in w for a, b in WAYS.values()):
                w.put(x, 14, z, 'black_concrete')
    front = max(z for x, y, z in w if y == 14 and x == 0 and z < 7)
    for x, y in ((0, 14), (1, 14), (0, 13), (1, 13), (-1, 12), (2, 12), (-1, 11), (2, 11), (-1, 10)):
        w.put(x, y, front + (y > 12), 'gold_block' if y > 12 else 'black_concrete')
    for y in range(15, 21):                                                  # the jacket's edge, crossing at the chest
        for x in (round((y - 14) * 0.45), round((14 - y) * 0.45)):
            zs = [z for z in range(-5, 7) if (x, y, z) in w]
            w.put(x, y, max(zs), 'black_concrete' if y < 19 else skin[0]) if zs else None
    limb((3.0, 19.4, 1), (2.4, 18.8, 6), 1.5, 1.3, cloth_)                   # the arm that strikes
    limb((2.4, 18.8, 6), (2.0, 18.8, 8), 1.1, 1.1, skin)
    limb((2.0, 18.8, 9), (2.0, 18.8, 9.6), 1.6, 1.6, skin)
    limb((-3.2, 19.4, 0), (-4.4, 16.0, -1.4), 1.5, 1.4, cloth_)              # the arm held at the hip
    limb((-4.4, 16.0, -1.4), (-3.8, 15.6, 1.8), 1.3, 1.2, cloth_)
    limb((-3.8, 15.6, 2.4), (-3.8, 15.6, 2.8), 1.5, 1.5, skin)
    limb((0, 21.6, 0.4), (0, 22, 0.4), 1.1, 1.1, skin)                       # the head, hair and headband
    for x in range(-3, 4):
        for y in range(22, 28):
            for z in range(-3, 5):
                if (x / 2.5) ** 2 + ((y - 24.4) / 2.7) ** 2 + ((z - 0.6) / 2.6) ** 2 <= 1:
                    hair = y >= 26 or z < 0 and y > 22
                    w.put(x, y, z, 'red_concrete' if y == 25 else 'black_terracotta' if hair else pick(skin, x, y, z, 2))
    for x in (-1, 1):
        zs = max(z for z in range(-3, 6) if (x, 24, z) in w)
        w.put(x, 24, zs, 'black_concrete')
    for k, (y, z) in enumerate(((25, -3), (24, -4), (24, -5), (23, -6), (22, -6))):      # the band's tails, blown back
        w.put(0 if k % 2 else 1, y, z, 'red_concrete')
        w.put(1 if k % 2 else 0, y, z, 'red_wool')
    for a in range(45, 360, 90):                                             # braziers of glowstone colour that hold no flame
        t = math.radians(a)
        x, z = round(10.6 * math.cos(t)), round(10.6 * math.sin(t))
        w.column(x, z, 1, 2, 'polished_blackstone_wall')
        w.disc(x, 3, z, 1.0, 'polished_blackstone_slab[type=top]')
        w.put(x, 3, z, 'polished_blackstone')
        w.put(x, 4, z, GLOW)
    for x, z in ((-14, 11), (14, -11)):
        w.found(x - 4, x + 4, z - 3, z + 3, None, height=10)                 # stone benches under a frame of victors' colours
        for a in (-3, 3):
            w.column(x + a, z, 1, 6, POST)
        for a in range(-4, 5):
            w.put(x + a, 7, z, 'dark_oak_log[axis=x]')
        for a, c in ((-2, 'red_wool'), (-1, 'red_wool'), (1, 'white_wool'), (2, 'white_wool')):
            for y in (4, 5, 6):
                w.put(x + a, y, z, c if y > 4 else 'yellow_wool')
        w.put(x, 6, z, 'lantern[hanging=true]')
    wood(w, (pine, maple), 9, keep=((0, 0, 14), (-14, 11, 6), (14, -11, 6)), edge=1.2)
    w.pois = [(0, 1, 9), (0, 5, 0)]
    keep_clear(w)
    return w


def rope_bridges():
    """A ring of cliffs round a gulf, a pillar standing in it with a lamp house on top, and rope bridges slung across from every side."""
    high = (-13, -12)

    def land(x, z):
        d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 360
        if min(math.hypot(x - p, z - q) for p, q in DOCKS) < 4.6:
            return 0
        if d <= 4.6:
            return 4
        if 10.4 < d <= 13.2 and 14 <= a <= 76:                               # the stair cut in the south-east wall, out of the gulf
            return round(-9 + (a - 14) / 62 * 9)
        if d <= 13 + (noise(x, z, 3, 4) - 0.5) * 2.0:
            return -9
        r = math.hypot(x - high[0], z - high[1])
        if r <= 7.2 or x + z <= -25:                                         # no low ground behind it for a player to be stuck on
            return 8 if r <= 5.2 else 5
        r = math.hypot(x - 14, z + 12)
        if r <= 6:
            return 4 if r <= 4.6 else 2
        return round(noise(x, z, 12, 5) * 2)
    w = Peak(2415, blobs=((0, 0, 20, 20), (-13, -12, 8, 8), (13, -12, 8, 8), (13, 13, 8, 8), (-12, 13, 8, 8)), hills=0.0, depth=12,
             paths=[[(0, -D), (0, -14)], [(D, 0), (14, 0)], [(0, D), (0, 14)], [(-D, 0), (-14, 0)]])
    w.shape(land, soil='dirt', rocks=['granite', 'stone', 'granite', 'terracotta', 'andesite'])
    for (x, z), h in list(w.ground.items()):                                 # bands of colour down every wall
        for y in range(-9, h):
            if (x, y, z) in w and any(w.ground.get((x + a, z + b), 99) < y for a, b in WAYS.values()):
                w.put(x, y, z, ('granite', 'terracotta', 'stone', 'granite', 'red_terracotta', 'stone', 'andesite')[(y + 9 + (noise(x, z, 21, 5) > 0.5)) % 7])
        if h == -9:
            w.put(x, h, z, pick(('stone', 'mossy_cobblestone', 'moss_block', 'coarse_dirt', 'andesite'), x, 0, z, 3))
        elif 10.4 < math.hypot(x, z) <= 13.2 and h < 0:
            w.put(x, h, z, pick(('cobblestone', 'stone_bricks', 'mossy_cobblestone'), x, 0, z))
    w.cover(TURF)
    w.flora(PLANTS, 140)
    w.flora(['fern', 'short_grass', 'fern'], 40, area=lambda x, z: w.ground[(x, z)] == -9)
    w.pave(TRACK)
    for a in range(20, 380, 60):                                             # lamps in the depths
        t = math.radians(a + 8)
        x, z = round(8 * math.cos(t)), round(8 * math.sin(t))
        if w.ground.get((x, z)) == -9:
            stone_lantern(w, x, z)
    w.round_court(0, 0, 4.2, FLAG, rim=('polished_andesite', 'stone_bricks'), y=4, height=18)
    for a in (-2, 2):                                                        # the lamp house on the pillar, open on every side
        for b in (-2, 2):
            w.put(a, 5, b, 'chiseled_stone_bricks')
            w.column(a, b, 6, 9, 'red_concrete')
    for k in range(-2, 3):
        for a, b, ax in ((k, -2, 'x'), (k, 2, 'x'), (-2, k, 'z'), (2, k, 'z')):
            w.put(a, 10, b, f'dark_oak_log[axis={ax}]')
    eaves(w, -2, 2, -2, 2, 11, rise=1)
    storey(w, -1, 1, -1, 1, 12, 4, bay=2)
    eaves(w, -1, 1, -1, 1, 16, rise=9)
    w.put(0, 11, 0, 'dark_oak_planks')
    w.put(0, 10, 0, 'chain')
    w.put(0, 9, 0, 'lantern[hanging=true]')
    for a, b in (((0, 1, -14), (0, 5, -4)), ((14, 1, 0), (4, 5, 0)), ((0, 1, 14), (0, 5, 4)), ((-14, 1, 0), (-4, 5, 0))):
        rope_bridge(w, a, b, sag=0.9, lights=4)
    hx, hz = high                                                            # the high rock in the north-west, and a hut on it
    w.found(hx - 3, hx + 3, hz - 3, hz + 3, FLAG, height=14, y=8)
    storey(w, hx - 2, hx + 2, hz - 2, hz + 2, 9, 5, doors=(('south', hx - 1, hx + 1), ('east', hz - 1, hz + 1)), bay=4, floor=BOARDS)
    eaves(w, hx - 2, hx + 2, hz - 2, hz + 2, 14, rise=9)
    w.put(hx, 14, hz, 'dark_oak_planks')
    w.put(hx, 13, hz, 'lantern[hanging=true]')
    rope_bridge(w, (-11, 9, -10), (-3, 5, -3), sag=0.8, lights=3)
    ex, ez = 14, -12                                                         # the lower rock in the north-east, reached by a stair, with a mast
    mast(w, ex, ez, 12, 'red_wool', 'yellow_wool', 'chevron', turn=1, long=8)
    for x, z in ((14, 12), (-13, 13)):
        stone_lantern(w, x, z, 2) if clear_of(w, x, z, 1) else None
    wood(w, (pine, pine, maple), 7, keep=((0, 0, 14.5), (11, 11, 5), (hx, hz, 5.5), (ex, ez, 5), (14, 12, 3), (-13, 13, 3)), edge=1.0, apart=4.5)
    w.pois = [(0, 5, 1), (hx, 9, hz)]
    keep_clear(w)
    return w


PIECES = [camp, grand_dojo, sparring_ring, training_posts, waterfall_shrine, banner_court, stone_lanterns, boulder_yard, bamboo_court, tatami_hall, gong_tower,
          log_run, meditation_garden, champions_statue, rope_bridges]

if __name__ == '__main__':
    write('fighting', PIECES)
