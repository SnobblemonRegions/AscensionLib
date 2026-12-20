"""The single designed atlas islands (Fire and Water), written as vanilla structure files; Grass is many islands, in atlas_grass.py:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/<type>.nbt. Edit a design here and run `python tools/atlas_islands.py`.

Positions are relative to the island's centre: +x east, +z south. A player arrives at the south end facing north, with the way home
behind them (atlas/AtlasIsland). Every structure starts at ORIGIN, which AtlasIsland uses to place it."""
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
         'lily_of_the_valley', 'wither_rose'}


def P(across, depth):
    """across is east of the arrival, depth is away from it (north)."""
    return round(across), round(-depth)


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


def rolling(seed, size=2.4, flat=()):
    """Gentle hills, pressed flat inside the given (across, depth, radius) circles."""
    def h(x, z):
        v = noise(x, z, seed + 9, 9) * size
        for a, d, r in flat:
            fx, fz = P(a, d)
            k = min(1.0, max(0.0, (math.hypot(x - fx, z - fz) - r) / 4))
            v *= k
        return v
    return h


def fire():
    w = World(12)
    w.island('blackstone', 'basalt', ['blackstone', 'basalt', 'netherrack'], height=rolling(12, 1.8, flat=[(0, -1, 8), (0, -16, 7)]))
    vx, vz = P(2, 14)
    for y in range(1, 17):
        r = 12 - y * 0.55
        for dx in range(-13, 14):
            for dz in range(-13, 14):
                d = math.hypot(dx, dz) + (noise(vx + dx, vz + dz, 77 + y // 3, 3) - 0.5) * 2.4
                if d <= r and math.hypot(vx + dx, vz + dz) < R + 1:
                    n = w.r.random()
                    w.put(vx + dx, y, vz + dz, 'magma_block' if n < 0.04 else 'basalt' if y % 5 < 2 else 'blackstone')
    for y in range(13, 17):
        w.disc(vx, y, vz, 3.2, 'lava')
    for k in range(3):                                          # the stream down the front face and off the edge
        px, pz = vx + 3, vz + 3
    for s in range(0, 34):
        x, z = vx + 2 + s // 2 + (1 if s % 7 > 3 else 0), vz + 3 + s // 2
        y = w.top(x, z)
        if y is None:
            break
        w.put(x, y, z, 'lava')
        w.put(x + 1, w.top(x + 1, z) or y, z, 'magma_block')
    w.pool(*P(-14, -3), 4, 2, bed='magma_block', edge='magma_block')
    for k, v in list(w.items()):
        if v == 'water':
            w[k] = 'lava'
    ax, az = P(0, -1)
    w.disc(ax, 0, az, 7, 'polished_blackstone_bricks')
    w.disc(ax, 0, az, 7, 'magma_block', inner=5.9)
    for a, d, h in ((-17, 3, 6), (-15, 5, 9), (-18, 6, 4), (16, -3, 7), (18, -1, 4), (13, -8, 3), (-9, -12, 3)):
        x, z = P(a, d)
        y = w.top(x, z)
        if y is not None:
            w.column(x, z, y + 1, y + h, 'polished_basalt')
    for a, d in ((-11, -8), (10, -12), (-13, 11), (17, 8)):
        x, z = P(a, d)
        y = w.top(x, z)
        if y is not None:
            w.column(x, z, y + 1, y + 5, 'stripped_dark_oak_log')
            w.put(x + 1, y + 4, z, 'stripped_dark_oak_log')
            w.put(x, y + 3, z + 1, 'stripped_dark_oak_log')
    w.scatter(['dead_bush', 'crimson_roots'], 40, ('blackstone', 'basalt'))
    return w, (0, -17), (0, -1)


def water():
    w = World(13)
    w.island('sand', 'sandstone', ['stone', 'prismarine', 'stone'], height=rolling(13, 1.4, flat=[(0, -16, 7)]))
    w.pool(*P(0, 3), 15, 8, bed='sand')
    cx, cz = P(0, 9)
    for y in range(-8, 1):
        w.disc(cx, y, cz, 5 if y > -3 else 3, 'prismarine')
    w.disc(cx, 1, cz, 5, 'prismarine_bricks')
    w.disc(cx, 1, cz, 2, 'dark_prismarine')
    for a, d in ((-4, 13), (4, 13), (-5, 6), (5, 6)):
        x, z = P(a, d)
        w.column(x, z, 2, 5, 'prismarine_wall')
        w.put(x, 6, z, 'sea_lantern')
    for a, d in ((-9, 0), (8, -2), (-7, -5), (11, 6), (-11, 7), (3, -7), (10, 1), (-3, -2)):
        x, z = P(a, d)
        colour = w.r.choice(('brain', 'tube', 'fire'))
        for k in range(w.r.randint(3, 6)):
            dx, dz = w.r.randint(-2, 2), w.r.randint(-2, 2)
            if w.get((x + dx, 0, z + dz)) == 'water':
                w.put(x + dx, -1, z + dz, f'{colour}_coral_block')
    for a, d in ((-2, -4), (1, 0), (-1, 4)):
        x, z = P(a, d)
        w.disc(x, 0, z, 1, 'smooth_sandstone')
    for a, d, lean in ((-18, 0, 1), (18, 2, -1), (-13, -11, 1), (13, 15, -1), (-12, 16, 1)):
        x, z = P(a, d)
        y = w.top(x, z)
        if y is None:
            continue
        for k in range(1, 9):
            w.put(x + (lean if k > 4 else 0), y + k, z, 'jungle_log')
        w.put(x + lean, y + 4, z, 'jungle_log')                        # the step sideways, joined
        tx, ty = x + lean, y + 9
        w.put(tx, ty, z, 'jungle_leaves')
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            for k in range(1, 5):
                w.put(tx + dx * k, ty - (1 if k > 2 else 0), z + dz * k, 'jungle_leaves')
    for a, d, colour in ((-8, 2, 'brain'), (7, 0, 'fire'), (-5, -4, 'tube'), (9, 8, 'brain'), (-10, 8, 'fire'), (4, -6, 'tube')):
        x, z = P(a, d)
        for dx, dz in ((0, 0), (1, 0), (0, 1)):
            if w.get((x + dx, 0, z + dz)) == 'water':
                w.put(x + dx, 0, z + dz, f'{colour}_coral_block')
    w.scatter(['dead_bush'], 12, ('sand',))
    return w, (0, -17), (0, 9)


GRAVITY = {'sand', 'red_sand', 'gravel'} | {b for b in ('purple_concrete_powder', 'pink_concrete_powder')}


SOIL = {'grass_block', 'dirt', 'coarse_dirt', 'podzol', 'moss_block', 'mud', 'mycelium'}
NEEDS = {'dead_bush': SOIL | {'sand', 'red_sand', 'terracotta', 'yellow_terracotta'}, 'brown_mushroom': {'mycelium', 'podzol'},
         'red_mushroom': {'mycelium', 'podzol'}, 'crimson_roots': SOIL | {'soul_soil'}, 'warped_roots': SOIL | {'soul_soil'},
         'crimson_fungus': SOIL, 'wither_rose': SOIL | {'soul_soil'}}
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


def walls(w):
    """An unseen fence round the island, so neither players nor wild Pokemon walk off it."""
    for (x, z), h in w.ground.items():
        for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if n not in w.ground:
                for y in range(h + 1, h + 6):
                    w.setdefault((n[0], y, n[1]), 'barrier')


def arrival(w):
    """The pad a player arrives on and the way home behind it: flat, firm and clear."""
    for x in range(-2, 3):
        for z in range(13, 21):
            assert w.get((x, 0, z)) not in (None, 'water', 'lava'), ('no floor at the arrival', x, z, w.get((x, 0, z)))
            for y in range(1, 5):
                w.clear(x, y, z)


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


ISLANDS = {'fire': fire, 'water': water}


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    for kind, build in ISLANDS.items():
        w = build()[0]
        check(w)
        fire_safe(w)
        arrival(w)
        walls(w)
        data = nbt(w)
        (OUT / f'{kind}.nbt').write_bytes(data)
        print(f'{kind}: {len(w)} blocks, {len(data) // 1024} KB, y {min(p[1] for p in w)}..{max(p[1] for p in w)}')
