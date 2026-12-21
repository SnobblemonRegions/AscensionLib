"""The fifteen islands a Grass expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/grass/<name>.nbt. Run `python tools/atlas_grass.py`.
atlas_fire.py and atlas_water.py build the other two expeditions with this file's Island class, walk checks and writer.

Every island is built round its own centre with a flat landing (a dock) eighteen blocks out on each side, so AtlasExpedition can set them
in any arrangement, turn them, and join neighbouring docks with a bridge. The camp is the exception: it never turns, and its south side is
the way home. Each island is checked here: every dock and every point of interest can be walked to, and walked back from. The same walk
picks where wild Pokemon may stand on each island, into data/ascensionlib/atlas/grass_spots.json."""
import json
import math

from atlas_islands import CROSS, OUT, World as Base, check, lamp, nbt, noise
from atlas_join import join

PIECE_ORIGIN = (-32, -32, -32)                                           # AtlasExpedition places every island from here
D = 18                                                                   # how far out the docks are
DOCKS = ((0, -D), (D, 0), (0, D), (-D, 0))                               # north, east, south, west
FLOWERS = ['short_grass'] * 7 + ['fern'] * 2 + ['poppy', 'dandelion', 'cornflower', 'oxeye_daisy', 'allium', 'azure_bluet']
SOFT = {'grass_block', 'moss_block', 'podzol', 'mycelium', 'dirt', 'coarse_dirt'}
ROCK = ['stone', 'mossy_cobblestone', 'stone', 'andesite']


def base_name(block):
    return block.split('[')[0]


def cells(points, width=2):
    """The ground cells under a path through these points."""
    out = set()
    for (x0, z0), (x1, z1) in zip(points, points[1:]):
        n = int(max(abs(x1 - x0), abs(z1 - z0)) * 2) or 1
        for s in range(n + 1):
            x, z = round(x0 + (x1 - x0) * s / n), round(z0 + (z1 - z0) * s / n)
            for dx in range(width):
                for dz in range(width):
                    out.add((x + dx - (width > 2), z + dz - (width > 2)))
    return out


class Island(Base):
    SOFT = SOFT                                                              # the ground plants, trees and paths may go on
    LIQUIDS = ('water',)                                                     # what a path crosses on a boardwalk

    def __init__(self, seed, paths=None, top='grass_block', soil='dirt', rocks=ROCK, r=19, hills=2.0, depth=14, docks=(0, 1, 2, 3),
                 hub=(0, 0)):
        super().__init__(seed)
        self.docks, self.pois = docks, []
        if paths is None:
            paths = []
            for i in docks:
                dx, dz = DOCKS[i]
                bend = self.r.randint(-5, 5)
                paths.append([(dx, dz), (dx * 0.55 + (bend if dx == 0 else 0), dz * 0.55 + (bend if dz == 0 else 0)), hub])
        self.paths = paths
        self.road = set().union(*(cells(p) for p in paths)) if paths else set()
        self.island(top, soil, rocks, r=r, depth=depth, height=self.rise(hills), rough=0.16)
        for i in range(4):
            px, pz = DOCKS[i]
            for x in range(px - 3, px + 4):
                for z in range(pz - 3, pz + 4):
                    if math.hypot(x - px, z - pz) <= 3.3:
                        for y in range(1, 6):
                            self.clear(x, y, z)
                        self.put(x, 0, z, top)
                        self.ground[(x, z)] = 0
                        for y in range(-4, 0):
                            self.setdefault((x, y, z), soil if y > -3 else 'stone')

    def rise(self, amp):
        """Gentle hills, pressed flat along the paths and at the docks."""
        def h(x, z):
            near = min((math.hypot(x - a, z - b) for a, b in self.road), default=99)
            near = min(near, min(math.hypot(x - a, z - b) - 2 for a, b in DOCKS))
            return noise(x, z, self.seed + 9, 8) * amp * min(1.0, max(0.0, (near - 2) / 4))
        return h

    def top(self, x, z, skip=()):
        for y in range(70, -30, -1):
            b = self.get((x, y, z))
            if b is not None and b not in CROSS and b not in skip:
                return y
        return None

    def free(self, x, z, r=2):
        return all(math.hypot(x - a, z - b) > r for a, b in self.road)

    def scatter(self, kinds, count, on=None, within=18, cx=0, cz=0):
        on = self.SOFT if on is None else on
        done = 0
        for _ in range(count * 10):
            if done >= count:
                break
            x, z = cx + self.r.randint(-within, within), cz + self.r.randint(-within, within)
            if math.hypot(x - cx, z - cz) > within or (x, z) in self.road:
                continue
            y = self.top(x, z)
            if y is None or self[(x, y, z)] not in on or (x, y + 1, z) in self:
                continue
            self.put(x, y + 1, z, self.r.choice(kinds))
            done += 1

    def tree(self, x, z, log='oak_log', leaf='oak_leaves', h=5, r=3):
        y = self.top(x, z)
        if y is None or self[(x, y, z)] not in self.SOFT or not self.free(x, z, 2):
            return False
        self.column(x, z, y + 1, y + h, log)
        self.ball(x, y + h, z, r, max(2, r - 1), leaf, holes=0.1)
        return True

    def grove(self, count, kinds=(('oak_log', 'oak_leaves'),), h=(4, 7), r=(2, 3), within=17, clear=(), apart=4):
        done = []
        for _ in range(count * 14):
            if len(done) >= count:
                break
            x, z = self.r.randint(-within, within), self.r.randint(-within, within)
            if math.hypot(x, z) > within or any(math.hypot(x - a, z - b) < apart for a, b in done):
                continue
            if any(math.hypot(x - a, z - b) < c for a, b, c in clear) or any(math.hypot(x - a, z - b) < 5 for a, b in DOCKS):
                continue
            log, leaf = self.r.choice(kinds)
            if self.tree(x, z, log, leaf, self.r.randint(*h), self.r.randint(*r)):
                done.append((x, z))

    def pave(self, block='dirt_path'):
        """The paths, laid last so nothing stands in them; over water they become a boardwalk."""
        for x, z in self.road:
            here = self.get((x, 0, z))
            if here is None:
                continue
            if here in self.LIQUIDS:
                self.put(x, 0, z, 'spruce_slab[type=top]')
            elif here in self.SOFT:
                self.put(x, 0, z, block)
            for y in range(1, 4):
                if base_name(self.get((x, y, z), '')) not in ('spruce_slab', 'spruce_planks'):
                    self.clear(x, y, z)

    def deck(self, x, z, s, wood='spruce'):
        """A floor whose top is at height s (in half blocks), with room to walk above it."""
        if s == int(s):
            y, b = int(s) - 1, f'{wood}_slab[type=top]'
        else:
            y, b = math.floor(s), f'{wood}_slab[type=bottom]'
        self.put(x, y, z, b)
        for k in range(1, 4):
            if base_name(self.get((x, y + k, z), '')) not in (f'{wood}_slab',):
                self.clear(x, y + k, z)

    def spiral(self, inner, outer, start, turn, low, high, wood='spruce', rail=True):
        """A stair winding round the centre from height low to height high, between the two radii."""
        for x in range(-int(outer) - 2, int(outer) + 3):
            for z in range(-int(outer) - 2, int(outer) + 3):
                d = math.hypot(x, z)
                a = (math.degrees(math.atan2(z, x)) - start) % 360
                if a > turn:
                    continue
                s = low + round((high - low) * a / turn * 2) / 2
                if inner < d <= outer:
                    self.deck(x, z, s, wood)
                elif rail and outer < d <= outer + 1.1 and s > low + 2 and a < turn - 30:
                    y = math.ceil(s)
                    self.put(x, y - 1, z, f'{wood}_planks')
                    self.put(x, y, z, f'{wood}_fence')
                    if int(a) % 41 < 4:
                        self.put(x, y + 1, z, 'lantern')

    def walls(self):
        """An unseen fence round the island; AtlasExpedition opens it where a bridge meets a dock."""
        for (x, z), h in list(self.ground.items()):
            for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                if n not in self.ground:
                    for y in range(h + 1, max(h, 0) + 6):
                        self.setdefault((n[0], y, n[1]), 'barrier')


# ------------------------------------------------------------------- walking

HOLLOW = CROSS | {'water', 'moss_carpet', 'pink_petals', 'lily_pad', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass', 'sea_pickle', 'soul_fire',
                  'nether_sprouts'}
THIN = ('_fence', '_wall', 'lantern', 'chain', 'bamboo', 'barrier', 'glass_pane')


def stands(w):
    """Where feet can rest: column -> heights with two blocks of room above."""
    out = {}
    for (x, y, z), block in w.items():
        name = base_name(block)
        if name in HOLLOW or name.endswith(THIN) or name == 'lava':
            continue
        h = y + (0.5 if name.endswith('_slab') and 'type=top' not in block else 1.0)
        if all(base_name(w.get((x, k, z), 'water')) in HOLLOW for k in (y + 1, y + 2)):
            out.setdefault((x, z), []).append(h)
    return out


def walk(floor, start, back=False):
    seen, edge = {start}, [start]
    while edge:
        x, h, z = edge.pop()
        for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            for h2 in floor.get(n, ()):
                rise = h - h2 if back else h2 - h
                if -3 <= rise <= 1.05 and (n[0], h2, n[1]) not in seen:
                    seen.add((n[0], h2, n[1]))
                    edge.append((n[0], h2, n[1]))
    return seen


def walkable(name, w):
    floor = stands(w)

    def at(x, h, z):
        near = [s for s in floor.get((x, z), ()) if abs(s - h) <= 1]
        assert near, (name, 'nothing to stand on at', (x, h, z), sorted(floor.get((x, z), ())))
        return (x, min(near, key=lambda s: abs(s - h)), z)

    spots = [at(DOCKS[i][0], 1, DOCKS[i][1]) for i in w.docks] + [at(*p) for p in w.pois]
    there, home = walk(floor, spots[0]), walk(floor, spots[0], back=True)
    for spot in spots:
        assert spot in there, (name, 'cannot reach', spot)
        assert spot in home, (name, 'cannot get back from', spot)
    return there & home


SPOTS = 8


def wild_spots(w, reach):
    """Where a wild Pokemon may be set down: open level ground walked to and back, clear of the docks, spread well apart."""
    level = {}
    for x, h, z in reach:
        level.setdefault((x, z), []).append(h)

    def open_ground(x, h, z):
        floor = base_name(w.get((x, int(h) - 1, z), 'air'))
        if h != int(h) or floor in ('air', 'lava', 'magma_block') or floor.endswith('_leaves'):
            return False
        if any(math.hypot(x - dx, z - dz) < 7 for dx, dz in DOCKS):
            return False
        if any((x, int(h) + k, z) in w and base_name(w[(x, int(h) + k, z)]) not in HOLLOW - {'water', 'amethyst_cluster', 'turtle_egg'} for k in range(3)):
            return False                                                          # a player steps round a crystal; a Pokemon would stand in it
        return all(any(abs(n - h) <= 0.5 for n in level.get((x + dx, z + dz), ())) for dx in (-1, 0, 1) for dz in (-1, 0, 1))

    free = sorted(spot for spot in reach if open_ground(*spot))
    chosen = [max(free, key=lambda s: math.hypot(s[0], s[2]))] if free else []
    while free and len(chosen) < SPOTS:
        best = max(free, key=lambda s: min(math.dist(s, c) for c in chosen))
        if min(math.dist(best, c) for c in chosen) < 4:
            break
        chosen.append(best)
    return [[x, int(h), z] for x, h, z in chosen]


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lanterns, a signpost, and the way home behind them."""
    w = Island(301, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'red_wool'), (10, -9, 'white_wool'), (-11, 8, 'yellow_wool')):
        for dx in range(-2, 3):
            for k, half in enumerate((2, 1, 0)):
                w.put(x0 + dx, 1 + k, z0 - half, wool)
                w.put(x0 + dx, 1 + k, z0 + half, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z)
    for x, z in ((8, 6), (9, 6), (8, 8), (-6, -10)):
        w.put(x, 1, z, 'hay_block')
    for x, z in ((5, 7), (6, 7), (7, 7)):
        w.put(x, 1, z, 'oak_log[axis=x]')
    w.column(3, -8, 1, 2, 'oak_fence')
    w.put(3, 3, -8, 'spruce_planks')
    w.grove(10, clear=((0, 6, 11), (-10, -8, 5), (10, -9, 5), (-11, 8, 5)))
    w.pave()
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'mossy_stone_bricks' if z > 9 else 'dirt_path')
            for y in range(1, 6):
                w.clear(x, y, z)
    w.scatter(FLOWERS, 120)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def elder():
    """The great tree: a stair winds round its trunk up to a bough, where the boss waits."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Island(302, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
               r=20, hills=1.5, depth=16)
    for y in range(1, 44):
        w.disc(0, y, 0, max(2.6, 5.6 - y * 0.07), 'oak_log')
    for a in range(20, 380, 45):
        t = math.radians(a)
        w.line((0, 4, 0), (round(10 * math.cos(t)), 0, round(10 * math.sin(t))), 'oak_log') if not 60 < a % 360 < 120 else None
    w.pave('coarse_dirt')
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='spruce')
    bx, bz = 17, -2                                                          # the boss bough, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'moss_block' if d < 6 else 'spruce_planks')
                for y in range(16, 22):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, 'spruce_planks')
                w.put(x, 16, z, 'spruce_fence')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, 'lantern')
    w.line((0, 9, 0), (bx - 2, 14, bz), 'oak_log', 1)
    for a in range(0, 360, 60):
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 30, 0), (ex, 37, ez), 'oak_log')
        w.ball(ex, 39, ez, 8, 5, 'flowering_azalea_leaves' if a % 120 else 'oak_leaves', holes=0.1)
        if a % 120 == 0:
            w.column(ex, ez, 32, 34, 'chain')
            w.put(ex, 31, ez, 'lantern')
    w.ball(0, 46, 0, 12, 7, 'oak_leaves', holes=0.08)
    w.scatter(FLOWERS, 90)
    w.pois = [(bx, 16, bz)]
    return w


def shrine():
    """An open meadow with a stream across it and a broken shrine."""
    w = Island(303, hills=2.4)
    for x in range(-22, 23):
        z = round(-6 + 4 * math.sin(x / 6))
        for dz in range(-1, 2):
            if (x, z + dz) in w.ground and w.ground[(x, z + dz)] == 0 and abs(x) < 15:
                w.put(x, 0, z + dz, 'water')
                for y in range(1, 4):
                    w.clear(x, y, z + dz)
    w.disc(9, 0, 8, 5, 'mossy_stone_bricks')
    for x in range(4, 15):
        for z in range(3, 14):
            if w.get((x, 0, z)) == 'mossy_stone_bricks':
                for y in range(1, 6):
                    w.clear(x, y, z)
    for a in range(0, 360, 60):
        x, z = 9 + round(4 * math.cos(math.radians(a))), 8 + round(4 * math.sin(math.radians(a)))
        w.column(x, z, 1, 1 + (a // 60) % 3 + 1, 'mossy_stone_brick_wall')
    w.put(9, 1, 8, 'chiseled_stone_bricks')
    w.put(9, 2, 8, 'sea_lantern')
    w.grove(9, clear=((9, 8, 7), (0, -6, 6)))
    w.pave()
    w.scatter(FLOWERS, 320)
    w.pois = [(9, 1, 6)]
    return w


def tanglewood():
    """Close woods with winding trails and a glade off them."""
    w = Island(304, paths=[[(0, -D), (-7, -10), (3, -5), (0, 0)], [(D, 0), (10, -6), (4, 3), (0, 0)], [(0, D), (-6, 12), (-1, 6), (0, 0)],
                           [(-D, 0), (-12, 6), (-5, -2), (0, 0)], [(4, 3), (7, 10), (11, 10)]], top='podzol', hills=2.6)
    w.disc(11, 0, 10, 4, 'moss_block')
    w.pool(12, 11, 2, 2, y=0, bed='clay', edge='moss_block')
    for a in range(0, 360, 60):
        x, z = 11 + round(5 * math.cos(math.radians(a))), 10 + round(5 * math.sin(math.radians(a)))
        if w.top(x, z) is not None and w.free(x, z, 1):
            w.put(x, w.top(x, z) + 1, z, 'pearlescent_froglight')
    w.grove(48, kinds=(('oak_log', 'oak_leaves'), ('dark_oak_log', 'dark_oak_leaves')), h=(5, 8), r=(2, 4), clear=((11, 10, 6),), apart=4)
    w.pave('coarse_dirt')
    w.scatter(['fern'] * 4 + ['short_grass'] * 3 + ['brown_mushroom', 'lily_of_the_valley'], 190)
    w.pois = [(8, 1, 9)]
    return w


def hollow_log():
    """A fallen giant of a tree, big enough to walk through."""
    w = Island(305, paths=[[(-D, 0), (D, 0)], [(0, -D), (-2, -11), (-14, -7), (-14, 0)], [(0, D), (2, 11), (14, 7), (14, 0)]], hills=1.6)
    for x in range(-10, 11):
        for y in range(-1, 8):
            for z in range(-5, 6):
                d = math.hypot(y - 3, z)
                if d <= 3.0:
                    if y > 0:
                        w.clear(x, y, z)
                elif d <= 4.3:
                    w.put(x, y, z, 'stripped_oak_log[axis=x]' if abs(x) == 10 else 'oak_log[axis=x]')
                    if y >= 6 and noise(x, z, 3, 2) > 0.45:
                        w.put(x, y + 1, z, 'moss_block')
    for x in (-6, 0, 6):
        w.put(x, 4, 0, 'lantern')
        w.put(x, 5, 0, 'chain')
    w.grove(12, kinds=(('birch_log', 'birch_leaves'),), clear=((0, 0, 12),))
    w.pave('coarse_dirt')
    w.scatter(['fern'] * 3 + ['short_grass'] * 3 + ['red_mushroom', 'brown_mushroom'], 130)
    w.pois = [(0, 1, 0)]
    return w


def gorge():
    """A river in a cleft across the island: cross by the bridge, or take the stair down to the water."""
    w = Island(306, paths=[[(0, -D), (6, -10), (7, -7)], [(D, 0), (11, -3), (7, -7)], [(0, D), (-6, 10), (-7, 7)],
                           [(-D, 0), (-11, 3), (-7, 7)]], hills=1.8, depth=15)
    for x, z in list(w.ground):
        e = abs(x - z) / 1.414
        if e > 5:
            continue
        floor = -6 if e <= 3 else -4
        for y in range(floor + 1, 12):
            w.clear(x, y, z)
        w.put(x, floor, z, 'water' if e <= 3 else 'moss_block')
        for y in range(floor - 3, floor):
            w.put(x, y, z, 'stone')
        w.ground[(x, z)] = floor
    for s in range(-9, 10):                                                  # the bridge, straight across the cleft
        for k in (-1, 0, 1):
            x, z = (s + 1) // 2 + k, -(s // 2) + k
            w.deck(x, z, 1.0)
        for k in (-2, 2):
            x, z = (s + 1) // 2 + k, -(s // 2) + k
            if abs(x - z) / 1.414 <= 5:
                w.put(x, 0, z, 'spruce_planks')
                w.put(x, 1, z, 'spruce_fence')
    stair = ((-2, -9), (-2, -8), (-1, -8), (-1, -7), (0, -7), (0, -6), (1, -6), (1, -5), (2, -5))
    for i, (x, z) in enumerate(stair):
        w.deck(x, z, 1 - i * 0.5)
    for x, z in ((-2, -10), (-2, -9)):
        for y in range(1, 4):
            w.clear(x, y, z)
    for x, z in ((6, 2), (-3, 3), (10, 7), (-6, -13)):
        y = w.top(x, z)
        if y is not None:
            w.put(x, y + 1, z, 'sea_lantern' if y < 0 else 'mossy_cobblestone')
    w.grove(14, kinds=(('oak_log', 'oak_leaves'), ('birch_log', 'birch_leaves')), clear=((0, 0, 9),))
    w.pave()
    for x, z in ((-6, -12), (12, 6)):                                        # a fall from each bank into the river
        w.falls = getattr(w, 'falls', []) + [(x, z)]
    w.scatter(FLOWERS, 170)
    w.pois = [(4, -3, -1), (3, -3, -3)]
    return w


def highland():
    """A table of high ground with an old stone circle, reached by a stair round its flank."""
    ring = [(round(13 * math.cos(math.radians(a))), round(13 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Island(307, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 13 // D, DOCKS[i][1] * 13 // D)] for i in range(4)], r=20, hills=1.5, depth=18)
    for x in range(-9, 10):
        for z in range(-9, 10):
            if math.hypot(x, z) <= 8.6:
                for y in range(1, 5):
                    w.put(x, y, z, 'stone' if noise(x + y, z, 5, 3) < 0.6 else 'andesite')
                w.put(x, 5, z, 'grass_block')
    w.pave()
    w.spiral(8.6, 10.8, 30, 180, 1, 6, wood='spruce', rail=False)
    for a in range(0, 360, 45):
        x, z = round(5 * math.cos(math.radians(a))), round(5 * math.sin(math.radians(a)))
        w.column(x, z, 6, 7 + (a // 45) % 3, 'mossy_stone_bricks')
    w.disc(0, 5, 0, 2, 'mossy_cobblestone')
    w.put(0, 6, 0, 'ochre_froglight')
    w.grove(10, kinds=(('spruce_log', 'spruce_leaves'),), h=(6, 9), r=(2, 3), clear=((0, 0, 14),))
    w.scatter(FLOWERS, 150)
    w.pois = [(2, 6, 2)]
    return w


def caverns():
    """A green mound with tunnels right through it and a lit chamber at its heart."""
    w = Island(308, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.8, depth=18)
    for x in range(-14, 15):
        for z in range(-14, 15):
            d = math.hypot(x, z)
            if d > 13.5:
                continue
            high = round(11 * (1 - (d / 14) ** 2) + (noise(x, z, 8, 4) - 0.5) * 2)
            for y in range(1, high + 1):
                w.put(x, y, z, 'grass_block' if y == high else 'dirt' if y == high - 1 else ('stone', 'tuff', 'andesite')[int(noise(x + y, z - y, 9, 3) * 2.99)])
    for x in range(-19, 20):
        for z in range(-19, 20):
            room = math.hypot(x, z) <= 6.5
            if not (room or -1 <= x <= 2 or -1 <= z <= 2) or math.hypot(x, z) > 14:
                continue
            roof = 6 - int(math.hypot(x, z) / 3) if room else 4
            for y in range(1, max(roof, 3) + 1):
                w.clear(x, y, z)
            if (x, z) in w.ground:
                w.put(x, 0, z, 'moss_block' if noise(x, z, 12, 3) > 0.5 else 'stone')
    w.pool(-4, -4, 2, 1, y=0, bed='clay')
    for x, y, z in ((-3, 6, 2), (3, 6, -2), (0, 7, 0), (-6, 3, -3), (5, 4, 4)):
        w.put(x, y, z, 'shroomlight')
    for x, z in ((0, -10), (0, 10), (-10, 0), (10, 0)):
        w.put(x + (1 if x == 0 else 0), 4, z + (1 if z == 0 else 0), 'ochre_froglight')
    for x, z in ((4, 3), (-3, 5), (5, -3), (-5, 1)):
        if w.get((x, 0, z)) in SOFT:
            w.put(x, 1, z, 'brown_mushroom' if x > 0 else 'fern')
    w.grove(8, clear=((0, 0, 15),))
    w.pave('coarse_dirt')
    w.scatter(FLOWERS, 90)
    w.pois = [(3, 1, 3)]
    return w


def mushrooms():
    """A hollow of mushrooms as tall as houses."""
    w = Island(309, paths=[[(0, -D), (3, -8), (0, 0)], [(D, 0), (8, 3), (0, 0)], [(0, D), (-3, 8), (0, 0)], [(-D, 0), (-8, -3), (0, 0)],
                           [(0, 0), (8, 9)]], top='mycelium', hills=2.2)
    for x, z, h, r, cap in ((10, 10, 11, 6, 'red_mushroom_block'), (-10, -10, 9, 5, 'brown_mushroom_block'), (11, -9, 7, 4, 'red_mushroom_block'),
                            (-10, 9, 8, 5, 'brown_mushroom_block'), (-4, -13, 4, 3, 'red_mushroom_block'), (13, 4, 4, 2, 'brown_mushroom_block')):
        w.column(x, z, 1, h, 'mushroom_stem')
        for k, rr in enumerate((r, r - 1, r - 3)):
            if rr > 0:
                w.disc(x, h + k, z, rr, cap, inner=rr - 2.2 if k == 0 else -1.0)
        w.put(x + 1, h - 1, z, 'shroomlight')
    w.pave('coarse_dirt')
    for x, z in ((5, -12), (-13, -3), (3, 12), (14, -2)):
        if w.free(x, z, 1):
            w.ball(x, 1, z, 2, 1.6, 'moss_block')
    w.scatter(['brown_mushroom', 'red_mushroom'], 110, on={'mycelium'})
    w.pois = [(8, 1, 9)]
    return w


def orchard():
    """Rows of blossoming trees, low fences and hay."""
    w = Island(310, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.6)
    for x in (-12, -7, 7, 12):
        for z in (-12, -6, 6, 12):
            if (x, z) in w.ground and w.tree(x, z, 'oak_log', 'flowering_azalea_leaves', 3, 2):
                pass
    for x in range(-13, 14):
        for z in (-9, 9):
            if abs(x) > 3 and (x, z) in w.ground:
                w.put(x, (w.top(x, z) or 0) + 1, z, 'oak_fence')
    for x, z in ((4, 4), (5, 4), (4, 5), (-4, -4), (-5, -4)):
        w.put(x, 1, z, 'hay_block')
    w.put(4, 2, 4, 'hay_block')
    for x, z in ((-3, 3), (3, -3)):
        lamp(w, x, z)
    w.pave()
    w.scatter(['short_grass'] * 5 + ['dandelion', 'poppy', 'azure_bluet'], 260)
    w.pois = [(3, 1, 6)]
    return w


def lilypond():
    """A still pond crossed by boardwalks, with an islet in the middle."""
    w = Island(311, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=1.6)
    for x in range(-14, 15):
        for z in range(-14, 15):
            d = math.hypot(x, z) + (noise(x, z, 41, 4) - 0.5) * 3
            if 4 < d <= 13 and (x, z) in w.ground:
                deep = 2 if d < 10 else 1
                for y in range(1, 5):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, 'clay')
    w.disc(0, 0, 0, 4, 'moss_block')
    w.pave('spruce_planks')
    for x in range(-13, 14):
        for z in range(-13, 14):
            if w.get((x, 0, z)) == 'water' and (x, 1, z) not in w and w.r.random() < 0.07:
                w.put(x, 1, z, 'lily_pad')
    for x, z in ((-2, -2), (3, -2), (-2, 3), (3, 3)):
        w.column(x, z, 1, 3, 'spruce_fence')
    for x in range(-2, 4):
        for z in range(-2, 4):
            w.put(x, 4, z, 'spruce_slab[type=bottom]')
    w.put(-1, 1, -1, 'sea_lantern')
    w.grove(10, kinds=(('birch_log', 'birch_leaves'),), clear=((0, 0, 15),))
    w.scatter(FLOWERS, 150)
    w.pois = [(1, 1, 1)]
    return w


def bamboo():
    """A bamboo maze with a little shrine hidden in one corner."""
    w = Island(312, paths=[[(0, -D), (0, -9), (8, -9), (8, 0), (0, 0)], [(D, 0), (13, 0), (13, 9), (3, 9), (0, 0)],
                           [(0, D), (0, 13), (-9, 13), (-9, 4), (0, 0)], [(-D, 0), (-13, 0), (-13, -5), (-4, -5), (0, 0)],
                           [(-4, -5), (-4, -12), (-10, -12)], [(8, -9), (13, -9)]], top='podzol', hills=0.0)
    for x in range(-17, 18):
        for z in range(-17, 18):
            if (x, z) in w.ground and math.hypot(x, z) <= 16.5 and w.free(x, z, 0.5) and math.hypot(x + 10, z + 12) > 3.5 \
                    and all(math.hypot(x - a, z - b) > 4 for a, b in DOCKS) and w.r.random() < 0.55:
                w.column(x, z, 1, w.r.randint(4, 8), 'bamboo')
    w.disc(-10, 0, -12, 3, 'mossy_stone_bricks')
    w.put(-12, 1, -13, 'chiseled_stone_bricks')
    w.put(-12, 2, -13, 'lantern')
    for x, z in ((2, 2), (9, -10), (-10, 14)):
        lamp(w, x, z)
    w.pave('coarse_dirt')
    w.scatter(['fern'] * 3 + ['short_grass'], 80)
    w.pois = [(-10, 1, -12)]
    return w


def watchtower():
    """A wooden tower with a stair round it and a view of the whole chart."""
    w = Island(313, paths=[[(0, -D), (0, -7), (-7, -7), (-7, 7), (0, 7), (0, D)], [(-D, 0), (-7, 0)], [(D, 0), (7, 0), (7, 7), (0, 7)],
                           [(0, -7), (7, -7), (7, 0)]], hills=2.0)
    for x in range(-3, 4):
        for z in range(-3, 4):
            post = abs(x) == 3 and abs(z) in (0, 3) or abs(z) == 3 and x == 0
            if abs(x) == 3 or abs(z) == 3:
                for y in range(1, 12):
                    w.put(x, y, z, 'spruce_log' if post else 'spruce_planks')
            w.put(x, 12, z, 'spruce_planks')
    ring = [(x, 4) for x in range(0, 5)] + [(4, z) for z in range(3, -5, -1)] + [(x, -4) for x in range(3, -5, -1)] \
        + [(-4, z) for z in range(-3, 5)] + [(x, 4) for x in range(-3, 0)]
    for i, (x, z) in enumerate(ring):
        s = 1 + min(12, i * 0.5)
        outer = (x + (x > 3) - (x < -3), z + (z > 3) - (z < -3))
        for a, b in ((x, z), outer):
            w.deck(a, b, s)
    for x in range(-3, 4):
        for z in range(-3, 4):
            if (abs(x) == 3 or abs(z) == 3) and z != 3 and x != -3:
                w.put(x, 13, z, 'spruce_fence')
    for x, z in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.column(x, z, 13, 16, 'spruce_fence')
    for x in range(-4, 5):
        for z in range(-4, 5):
            w.put(x, 17, z, 'dark_oak_planks')
    w.disc(0, 18, 0, 2.5, 'dark_oak_planks')
    w.put(0, 16, 0, 'lantern')
    w.grove(12, clear=((0, 0, 9),))
    w.pave()
    w.scatter(FLOWERS, 160)
    w.pois = [(0, 13, 0)]
    return w


def terraces():
    """Flower beds climbing in steps to a garden house."""
    w = Island(314, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], r=20, hills=0.0)
    for x in range(-11, 12):
        for z in range(-11, 12):
            d = max(abs(x), abs(z))
            level = 3 if d <= 4 else 2 if d <= 7 else 1 if d <= 10 else 0
            for y in range(1, level + 1):
                w.put(x, y, z, 'grass_block' if y == level else 'stone_bricks' if d % 3 == 1 else 'dirt')
    w.pave()
    for i in range(4, 11):                                                   # the steps up each side
        s = 1 + min(3.0, (10 - i) * 0.5)
        for k in (0, 1):
            for x, z in ((k, -i), (k, i), (-i, k), (i, k)):
                w.deck(x, z, s, 'stone_brick')
    w.scatter(['poppy', 'cornflower', 'allium', 'pink_tulip', 'oxeye_daisy', 'short_grass'], 240, on={'grass_block'}, within=15)
    for x, z in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.column(x, z, 4, 6, 'oak_fence')
        w.put(x, 7, z, 'lantern') if x < 0 else None
    for x in range(-3, 4):
        for z in range(-3, 4):
            w.put(x, 8 if max(abs(x), abs(z)) < 3 else 7, z, 'oak_planks') if (x, 7, z) not in w else None
    for x, z in ((-13, -13), (13, -13), (-13, 13), (13, 13)):
        if (x, z) in w.ground:
            w.tree(x, z, 'cherry_log', 'cherry_leaves', 5, 3)
    w.pois = [(2, 4, 2)]
    return w


def ruins():
    """What is left of an old glasshouse: arches, a well, and growth over everything."""
    w = Island(315, hills=1.8)
    w.disc(0, 0, 0, 10, 'stone_bricks')
    for x in range(-10, 11):
        for z in range(-10, 11):
            if w.get((x, 0, z)) == 'stone_bricks':
                n = noise(x, z, 77, 3)
                w.put(x, 0, z, 'mossy_stone_bricks' if n > 0.6 else 'cracked_stone_bricks' if n < 0.3 else 'stone_bricks')
                for y in range(1, 6):
                    w.clear(x, y, z)
    for x, z, h in ((-9, -4, 6), (-9, 4, 6), (9, -4, 6), (9, 4, 3), (-4, -9, 5), (4, -9, 5), (-4, 9, 2), (4, 9, 6)):
        w.column(x, z, 1, h, 'mossy_stone_bricks')
    for z in range(-4, 5):
        w.put(-9, 7, z, 'mossy_stone_brick_wall' if z % 3 == 0 else 'stone_bricks')
    for x in range(-4, 5):
        w.put(x, 6, -9, 'mossy_stone_bricks' if x % 2 else 'stone_bricks')
    for x in range(-1, 2):
        for z in range(-1, 2):
            w.put(x + 5, 1, z + 5, 'mossy_cobblestone')
    w.put(5, 1, 5, 'water')
    for x, z in ((-9, -4), (4, 9)):
        w.put(x, 7 if x < 0 else 7, z, 'lantern')
    w.grove(12, clear=((0, 0, 12),))
    w.pave()
    w.scatter(FLOWERS + ['fern'] * 4, 200)
    w.pois = [(3, 1, 3)]
    return w


PIECES = [camp, elder, shrine, tanglewood, hollow_log, gorge, highland, caverns, mushrooms, orchard, lilypond, bamboo, watchtower, terraces,
          ruins]


def finish(name, w):
    check(w)
    for x, z in getattr(w, 'falls', ()):                                     # poured after the leak check, which would box it in
        side = 1 if x > z else -1
        step = 0
        while abs((x - side * step) - z) / 1.414 > 5 and step < 12:
            step += 1
        sx, sz = x - side * step + side, z
        for k in range(0, 2):
            fx = x - side * (step + k)
            for y in range(-6, 0):
                w.clear(fx, y, z)
            w.put(fx, -6, z, 'water')
            w.put(fx, -7, z, 'stone')
        w.put(sx, -1, sz, 'water')
        w.put(sx, -2, sz, 'stone')
    reach = walkable(name, w)
    spots = [] if name == 'camp' else wild_spots(w, reach)                   # nothing waits where a player arrives
    assert name == 'camp' or len(spots) >= 4, (name, 'too little open ground for wild Pokemon', len(spots))
    w.walls()
    return spots


def write(kind, pieces, prepare=None):
    """Builds a type's islands, checks that each can be walked, and writes their structures and wild Pokemon spots. {prepare} may
    adjust an island before it is checked."""
    folder = OUT / kind
    folder.mkdir(parents=True, exist_ok=True)
    total, places = 0, {}
    for build in pieces:
        name = build.__name__
        w = build()
        if prepare:
            prepare(w)
        join(w)
        places[name] = finish(name, w)
        data = nbt(w, PIECE_ORIGIN)
        (folder / f'{name}.nbt').write_bytes(data)
        total += len(w)
        print(f'{name:12} {len(w):6} blocks {len(data) // 1024:4} KB  y {min(p[1] for p in w)}..{max(p[1] for p in w)}')
    listing = ',\n'.join(f'  "{name}": {json.dumps(at, separators=(",", ":"))}' for name, at in places.items() if at)
    spots = OUT.parents[1] / 'atlas'
    spots.mkdir(parents=True, exist_ok=True)
    (spots / f'{kind}_spots.json').write_text('{\n' + listing + '\n}\n', encoding='utf-8', newline='\n')
    print('total', total, 'wild spots', sum(len(at) for at in places.values()))


def main():
    write('grass', PIECES)


if __name__ == '__main__':
    main()
