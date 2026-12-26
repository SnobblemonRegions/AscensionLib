"""The shared building blocks for the atlas islands: a block world, noise, pools and trees, the placement checks, and the vanilla structure
writer. atlas_grass.py, atlas_fire.py and atlas_water.py build an expedition's fifteen islands from them. (Fire and Water used to be one
island each, written from here; their expeditions replaced them.)

Positions are relative to the island's centre: +x east, +z south. A player arrives at the camp's south end facing north, with the way home
behind them (atlas/AtlasIsland)."""
import gzip
import math
import random
import struct
from pathlib import Path

R = 23                                            # island radius: about 48 blocks across
ORIGIN, SIZE = (-32, -24, -32), (64, 96, 64)
DATA_VERSION = 3955                               # Minecraft 1.21.1
OUT = Path(__file__).resolve().parents[1] / 'ascensionlib' / 'src' / 'main' / 'resources' / 'data' / 'ascensionlib' / 'structure' / 'atlas'
CROSS = {'short_grass', 'fern', 'poppy', 'dandelion', 'cornflower', 'oxeye_daisy', 'allium', 'azure_bluet', 'pink_tulip', 'dead_bush',
         'brown_mushroom', 'red_mushroom', 'amethyst_cluster', 'cobweb', 'crimson_roots', 'warped_roots', 'crimson_fungus', 'blue_orchid',
         'lily_of_the_valley', 'wither_rose', 'nether_sprouts', 'kelp', 'kelp_plant', 'seagrass', 'tall_seagrass', 'sea_pickle',
         'turtle_egg'}


def noise(x, z, seed, step=6):
    def v(i, j):
        return random.Random((i * 73856093) ^ (j * 19349663) ^ seed).random()
    i, j = x // step, z // step
    fx, fz = (x % step) / step, (z % step) / step
    return (v(i, j) * (1 - fx) + v(i + 1, j) * fx) * (1 - fz) + (v(i, j + 1) * (1 - fx) + v(i + 1, j + 1) * fx) * fz


class World(dict):
    def __init__(self, seed):
        super().__init__()
        self.r = random.Random(seed)
        self.seed = seed
        self.ground = {}

    def put(self, x, y, z, b):
        self[(x, y, z)] = b

    def clear(self, x, y, z):
        self.pop((x, y, z), None)

    def top(self, x, z, skip=()):
        ys = [y for (a, y, c), b in self.items() if a == x and c == z and b not in CROSS and b not in skip]
        return max(ys) if ys else None

    def island(self, top, soil, rocks, r=R, depth=13, height=None, cx=0, cz=0, y0=0, rough=0.2):
        for x in range(cx - r - 2, cx + r + 3):
            for z in range(cz - r - 2, cz + r + 3):
                d = math.hypot(x - cx, z - cz) / r + (noise(x, z, self.seed, 5) - 0.5) * rough
                if d > 1:
                    continue
                h = y0 + (round(height(x, z)) if height else 0)
                self.ground[(x, z)] = h
                drop = int(depth * (1 - d * d) * (0.6 + 0.8 * noise(x, z, self.seed + 1, 4))) + 2
                for y in range(y0 - drop, h + 1):
                    if y == h:
                        self.put(x, y, z, top)
                    elif y >= h - 2:
                        self.put(x, y, z, soil)
                    else:
                        self.put(x, y, z, rocks[int(noise(x + y, z - y, self.seed + 2, 3) * len(rocks) * 0.999)])

    def disc(self, x, y, z, r, b, inner=-1.0):
        for dx in range(-int(r) - 1, int(r) + 2):
            for dz in range(-int(r) - 1, int(r) + 2):
                d = math.hypot(dx, dz)
                if inner < d <= r + 0.3:
                    self.put(x + dx, y, z + dz, b)

    def column(self, x, z, y0, y1, b):
        for y in range(y0, y1 + 1):
            self.put(x, y, z, b)

    def ball(self, x, y, z, rx, ry, b, holes=0.0):
        for dx in range(-int(rx) - 1, int(rx) + 2):
            for dy in range(-int(ry) - 1, int(ry) + 2):
                for dz in range(-int(rx) - 1, int(rx) + 2):
                    if (dx / rx) ** 2 + (dy / ry) ** 2 + (dz / rx) ** 2 <= 1 and self.r.random() >= holes:
                        self.setdefault((x + dx, y + dy, z + dz), b)

    def line(self, a, c, b, thick=0):
        n = int(max(abs(c[i] - a[i]) for i in range(3))) or 1
        for s in range(n + 1):
            p = tuple(round(a[i] + (c[i] - a[i]) * s / n) for i in range(3))
            self.put(*p, b)
            for k in range(1, thick + 1):
                self.put(p[0] + k, p[1], p[2], b)
                self.put(p[0], p[1], p[2] + k, b)

    def scatter(self, kinds, count, on, within=R - 2, above=None):
        placed = 0
        for _ in range(count * 12):
            if placed >= count:
                break
            x, z = self.r.randint(-within, within), self.r.randint(-within, within)
            if math.hypot(x, z) > within:
                continue
            y = self.top(x, z)
            if y is None or self[(x, y, z)] not in on or (x, y + 1, z) in self:
                continue
            self.put(x, y + 1, z, self.r.choice(kinds))
            placed += 1

    def pool(self, x, z, r, depth, y=0, bed='sand', edge=None):
        for dx in range(-r - 2, r + 3):
            for dz in range(-r - 2, r + 3):
                d = math.hypot(dx, dz) + (noise(x + dx, z + dz, self.seed + 5, 3) - 0.5) * 2
                if d <= r:
                    deep = max(1, round(depth * (1 - (d / (r + 1)) ** 2)))
                    for k in range(deep):
                        self.put(x + dx, y - k, z + dz, 'water')
                    self.put(x + dx, y - deep, z + dz, bed)
                    for k in range(1, 6):
                        self.clear(x + dx, y + k, z + dz)
                elif edge and d <= r + 1.4:
                    self.put(x + dx, y, z + dz, edge)

    def tree(self, x, z, log, leaf, h=5, r=3):
        y = self.top(x, z)
        if y is None:
            return
        self.column(x, z, y + 1, y + h, log)
        self.ball(x, y + h, z, r, max(2, r - 1), leaf, holes=0.08)

    def path(self, points, b, width=1):
        for a, c in zip(points, points[1:]):
            n = int(max(abs(c[0] - a[0]), abs(c[1] - a[1]))) or 1
            for s in range(n + 1):
                x, z = round(a[0] + (c[0] - a[0]) * s / n), round(a[1] + (c[1] - a[1]) * s / n)
                for dx in range(width + 1):
                    for dz in range(width + 1):
                        y = self.top(x + dx, z + dz)
                        if y is not None and self[(x + dx, y, z + dz)] != 'water':
                            self.put(x + dx, y, z + dz, b)
                            self.clear(x + dx, y + 1, z + dz)


def lamp(w, x, z, post='dark_oak_fence', light='lantern', h=2):
    y = w.top(x, z)
    if y is None:
        return
    w.column(x, z, y + 1, y + h, post)
    w.put(x, y + h + 1, z, light)


GRAVITY = {'sand', 'red_sand', 'gravel'} | {b for b in ('purple_concrete_powder', 'pink_concrete_powder')}


SOIL = {'grass_block', 'dirt', 'coarse_dirt', 'podzol', 'moss_block', 'mud', 'mycelium'}
NYLIUM = {'crimson_nylium', 'warped_nylium'}
NEEDS = {'dead_bush': SOIL | {'sand', 'red_sand', 'terracotta', 'yellow_terracotta'}, 'brown_mushroom': {'mycelium', 'podzol'},
         'red_mushroom': {'mycelium', 'podzol'}, 'crimson_roots': SOIL | {'soul_soil'} | NYLIUM, 'warped_roots': SOIL | {'soul_soil'} | NYLIUM,
         'crimson_fungus': SOIL | NYLIUM, 'wither_rose': SOIL | {'soul_soil'}, 'nether_sprouts': SOIL | {'soul_soil'} | NYLIUM}
for plant in ('short_grass', 'fern', 'poppy', 'dandelion', 'cornflower', 'oxeye_daisy', 'azure_bluet', 'allium', 'pink_tulip',
              'lily_of_the_valley', 'blue_orchid', 'pink_petals'):
    NEEDS[plant] = SOIL


def check(w):
    """Fix what would break on placing (falling blocks, plants on the wrong ground, coral out of water, liquid that would pour out)
    and refuse ids the game does not have."""
    for (x, y, z), b in list(w.items()):
        if b in NEEDS and w.get((x, y - 1, z)) not in NEEDS[b]:
            w.clear(x, y, z)
    for (x, y, z), b in list(w.items()):
        if b in ('water', 'lava'):
            for n in ((x + 1, y, z), (x - 1, y, z), (x, y, z + 1), (x, y, z - 1), (x, y - 1, z)):
                if n not in w or w[n] in NEEDS:
                    under = w.get((x, y - 1, z))
                    w[n] = under if under not in (None, 'water', 'lava') else {'lava': 'blackstone', 'water': 'stone'}[b]
    for (x, y, z), b in list(w.items()):
        if b in GRAVITY and (x, y - 1, z) not in w:
            w.put(x, y - 1, z, 'sandstone' if 'sand' in b else 'stone')
        if b.endswith('_coral_block') and not any(w.get((x + i, y + j, z + k)) == 'water'
                                                   for i, j, k in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, 0, 1), (0, 0, -1))):
            w.put(x, y, z, 'prismarine')
        if b == 'cactus':
            for n in ((x + 1, y, z), (x - 1, y, z), (x, y, z + 1), (x, y, z - 1)):
                if w.get(n) not in (None, 'cactus'):
                    w.clear(*n)


FLAMMABLE = ('_log', '_leaves', '_wool', '_planks', '_fence', 'dead_bush', 'short_grass', 'fern')


def fire_safe(w):
    """Lava sets alight what burns near it."""
    for (x, y, z), b in list(w.items()):
        if b != 'lava':
            continue
        for dx in range(-3, 4):
            for dy in range(-1, 5):
                for dz in range(-3, 4):
                    near = w.get((x + dx, y + dy, z + dz), '')
                    if near.endswith(FLAMMABLE) and not near.startswith(('crimson', 'warped', 'polished')):
                        w.clear(x + dx, y + dy, z + dz)


def state(w, at, block):
    """The block's properties, where the default would not survive: leaves that decay, lanterns that need holding up."""
    x, y, z = at
    if block.endswith('_leaves'):
        return (('persistent', 'true'),)
    if block in ('lantern', 'soul_lantern') and (x, y - 1, z) not in w and (x, y + 1, z) in w:
        return (('hanging', 'true'),)
    return ()


# --- vanilla structure files (gzipped NBT) ---

def name(text):
    data = text.encode()
    return struct.pack('>H', len(data)) + data


def tag(kind, key, payload):
    return bytes([kind]) + name(key) + payload


def listing(kind, items):
    return bytes([kind]) + struct.pack('>i', len(items)) + b''.join(items)


def ints(values):
    return listing(3, [struct.pack('>i', v) for v in values])


def compound(*entries):
    return b''.join(entries) + b'\x00'


def nbt(w, origin=ORIGIN):
    palette, blocks = {}, []
    for at in sorted(w, key=lambda p: (p[1], p[2], p[0])):
        key = (w[at], state(w, at, w[at]))
        index = palette.setdefault(key, len(palette))
        pos = [at[i] - origin[i] for i in range(3)]
        assert all(0 <= pos[i] < SIZE[i] for i in range(3)), ('outside the structure', at, w[at])
        blocks.append(compound(tag(3, 'state', struct.pack('>i', index)), tag(9, 'pos', ints(pos))))
    states = []
    for block, properties in palette:
        block, _, written = block.partition('[')
        properties = properties + tuple(tuple(pair.split('=')) for pair in written.rstrip(']').split(',') if pair)
        entry = [tag(8, 'Name', name('minecraft:' + block))]
        if properties:
            entry.append(tag(10, 'Properties', compound(*[tag(8, k, name(v)) for k, v in properties])))
        states.append(compound(*entry))
    root = compound(tag(3, 'DataVersion', struct.pack('>i', DATA_VERSION)), tag(9, 'size', ints(SIZE)),
                    tag(9, 'palette', listing(10, states)), tag(9, 'blocks', listing(10, blocks)), tag(9, 'entities', listing(10, [])))
    return gzip.compress(b'\x0a' + name('') + root, mtime=0)
