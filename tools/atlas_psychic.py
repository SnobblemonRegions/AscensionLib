"""The fifteen islands a Psychic expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/psychic/<name>.nbt. Run `python tools/atlas_psychic.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A dream of the mind under the night sky:
purpur, end stone brick, amethyst, quartz, and concrete and glass in purple, magenta and pink. Things float that should not, and some shapes
could not stand at all. Nothing here holds items, burns or falls; the light is sea lantern, froglight and end rod. The finale is the Mind
Spire, a square tower twisted about itself under a crown that hangs in the air, with a stair round it to the disc where the boss waits.

Structures are placed exactly as written, with no neighbour updates, so dress() works out how walls, panes, fences and stairs join.
atlas_dark.py uses the shapes and helpers of this file."""
import math
import random

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import CROSS, D, DOCKS, Island, base_name, walkable, wild_spots, write
from atlas_islands import noise

# bars, rods, candles and crystal buds are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'end_rod', 'candle', 'amethyst_bud')

LAMP, GLOW = 'sea_lantern', 'pearlescent_froglight'
PURPUR = ['magenta_terracotta'] + ['purpur_block'] * 5 + ['purpur_pillar'] * 3
QUARTZ = ['quartz_block', 'smooth_quartz', 'quartz_bricks', 'smooth_quartz', 'calcite']
VIOLET = ['purple_wool', 'purple_concrete', 'purple_concrete', 'purple_wool', 'amethyst_block']
MAGENTA = ['magenta_wool', 'magenta_concrete', 'magenta_concrete', 'magenta_wool']
PINK = ['pink_wool', 'pink_concrete', 'pink_wool', 'pink_concrete']
ENDSTONE = ['end_stone', 'end_stone_bricks', 'end_stone_bricks', 'smooth_sandstone']
CRYSTAL = ['amethyst_block', 'amethyst_block', 'purple_stained_glass', 'magenta_stained_glass']
ROCK = ['purple_terracotta', 'purpur_block', 'purple_terracotta', 'amethyst_block']
DECOR = ['amethyst_cluster'] * 4 + ['large_amethyst_bud'] * 2 + ['purpur_slab[type=bottom]'] * 2 + ['end_stone_brick_slab[type=bottom]',
                                                                                                   'purple_candle[candles=3,lit=true]', 'end_rod']
GROUND = set(PURPUR + QUARTZ + VIOLET + MAGENTA + PINK + ENDSTONE
             + ['white_concrete', 'black_concrete', 'purple_terracotta', 'pink_terracotta', GLOW, 'light_blue_concrete', 'blue_concrete', 'blue_wool', 'moss_block', 'sandstone', 'cut_sandstone',
                'light_gray_concrete', 'white_terracotta', 'obsidian', 'gold_block'])


# ------------------------------------------------------------------- brushes and shapes (atlas_dark.py uses them too)

def brush(w, x, y, z, b):
    """One block of a surface: {b} is a block, or a list blended in patches with a little grain, the middle of the list the commonest."""
    if not isinstance(b, str):
        grain = random.Random((x * 73856093) ^ (y * 83492791) ^ (z * 19349663) ^ w.seed).random()
        b = b[min(len(b) - 1, int((noise(x + 2 * y, z - 2 * y, w.seed + 31, 4) * 0.6 + grain * 0.4) * len(b)))]
    w.put(x, y, z, b)


def fill(w, xs, ys, zs, b):
    for x in range(xs[0], xs[1] + 1):
        for y in range(ys[0], ys[1] + 1):
            for z in range(zs[0], zs[1] + 1):
                brush(w, x, y, z, b)


def empty(w, xs, ys, zs):
    for x in range(xs[0], xs[1] + 1):
        for y in range(ys[0], ys[1] + 1):
            for z in range(zs[0], zs[1] + 1):
                w.clear(x, y, z)


def disc(w, x, y, z, r, b, inner=-1.0):
    n = math.ceil(r) + 1
    for dx in range(-n, n + 1):
        for dz in range(-n, n + 1):
            if inner < math.hypot(dx, dz) <= r + 0.3:
                brush(w, x + dx, y, z + dz, b)


def body(w, at, reach, inside, b=None):
    """Every cell within {reach} of {at} that {inside}(dx, dy, dz) accepts: it answers None or False, True for {b}, or what to put there."""
    n = math.ceil(reach)
    for dx in range(-n, n + 1):
        for dy in range(-n, n + 1):
            for dz in range(-n, n + 1):
                got = inside(dx, dy, dz)
                if got:
                    brush(w, at[0] + dx, at[1] + dy, at[2] + dz, b if got is True else got)


def orb(w, x, y, z, r, b, inner=-1.0, squash=1.0):
    """A ball or shell; {squash} makes it flatter (under 1) or taller."""
    body(w, (x, y, z), r * max(1, squash) + 1, lambda dx, dy, dz: inner < math.sqrt(dx * dx + dz * dz + (dy / squash) ** 2) <= r + 0.2, b)


def beam(w, a, c, r, b, end=None):
    """A thick rod from a to c, tapering from radius r to {end}."""
    end = r if end is None else end
    length = math.dist(a, c) or 1
    for s in range(int(length * 2) + 1):
        t = min(1.0, s / (length * 2))
        p = [a[i] + (c[i] - a[i]) * t for i in range(3)]
        rr = r + (end - r) * t
        n = math.ceil(rr)
        for dx in range(-n, n + 1):
            for dy in range(-n, n + 1):
                for dz in range(-n, n + 1):
                    if math.sqrt(dx * dx + dy * dy + dz * dz) <= rr + 0.25:
                        brush(w, round(p[0]) + dx, round(p[1]) + dy, round(p[2]) + dz, b)


def turned(yaw, pitch=0.0, roll=0.0):
    """A function from a block's offset to its place in a frame turned by these angles."""
    ya, pa, ra = (math.radians(v) for v in (yaw, pitch, roll))

    def back(dx, dy, dz):
        x, z = dx * math.cos(ya) + dz * math.sin(ya), -dx * math.sin(ya) + dz * math.cos(ya)
        y, z = dy * math.cos(pa) + z * math.sin(pa), -dy * math.sin(pa) + z * math.cos(pa)
        return x * math.cos(ra) + y * math.sin(ra), -x * math.sin(ra) + y * math.cos(ra), z
    return back


def cube(w, x, y, z, half, b, edge=None, yaw=0, pitch=0, roll=0):
    """A cube at any angle, its twelve edges picked out in {edge}."""
    back = turned(yaw, pitch, roll)

    def inside(dx, dy, dz):
        a = sorted(abs(v) for v in back(dx, dy, dz))
        return a[2] <= half and (edge if edge and a[1] > half - 1 else True)
    body(w, (x, y, z), half * 1.75 + 1, inside, b)


def hoop(w, x, y, z, r, b, thick=0.7, yaw=0, pitch=0, roll=0, arc=lambda a: True):
    """A ring at any angle, flat on the ground when none is given. {arc} says which degrees of it are there."""
    back = turned(yaw, pitch, roll)

    def inside(dx, dy, dz):
        a, h, c = back(dx, dy, dz)
        return abs(h) <= thick and abs(math.hypot(a, c) - r) <= thick and arc(math.degrees(math.atan2(c, a)) % 360)
    body(w, (x, y, z), r + 2, inside, b)


def gem(w, x, y, z, r, tall, b):
    """A floating crystal: two points base to base."""
    for dy in range(-tall, tall + 1):
        rr = r * (1 - abs(dy) / (tall + 0.6))
        n = math.ceil(rr)
        for dx in range(-n, n + 1):
            for dz in range(-n, n + 1):
                if abs(dx) + abs(dz) <= rr + 0.2:
                    brush(w, x + dx, y + dy, z + dz, b)


def flight(w, a, c, low, high, wide=(0, 1), wood='purpur', under=None):
    """A gentle stair of slabs from (x, z) a to c, its top going from height low to high; {under} is a course laid below it."""
    n = max(abs(c[0] - a[0]), abs(c[1] - a[1])) or 1
    across = (0, 1) if abs(c[0] - a[0]) >= abs(c[1] - a[1]) else (1, 0)
    for s in range(n + 1):
        x, z = round(a[0] + (c[0] - a[0]) * s / n), round(a[1] + (c[1] - a[1]) * s / n)
        top = low + round((high - low) * s / n * 2) / 2
        for k in range(wide[0], wide[1] + 1):
            i, j = x + across[0] * k, z + across[1] * k
            w.deck(i, j, top, wood)
            if under:
                brush(w, i, math.ceil(top) - 2, j, under)


def steps(w, x, z, toward, low, n, block, wide=(0, 1), under=None, down=0):
    """A stair of n stair blocks climbing {toward} from (x, z), the first at height low; {under} fills beneath it to the height {down}."""
    i, j = SIDES[toward]
    for s in range(n):
        for k in range(wide[0], wide[1] + 1):
            a, c = x + i * s + abs(j) * k, z + j * s + abs(i) * k
            if under:
                for y in range(down, low + s):
                    brush(w, a, y, c, under)
            w.put(a, low + s, c, f'{block}_stairs[facing={toward}]')
            for y in range(1, 5):
                w.clear(a, low + s + y, c)


def paint(w, colour):
    """Give the ground its own surface: {colour}(x, z, h) is a block, a list to blend, or None to leave it."""
    for (x, z), h in w.ground.items():
        b = colour(x, z, h)
        if b and w.get((x, h, z)) in w.SOFT:
            brush(w, x, h, z, b)


def mound(w, height, top, inside):
    """Raise the ground to {height}(x, z) where that is above it."""
    for (x, z), h in list(w.ground.items()):
        up = round(height(x, z))
        if up <= h:
            continue
        for y in range(h, up):
            brush(w, x, y, z, inside)
        brush(w, x, up, z, top)
        w.ground[(x, z)] = up


def islet(w, x, y, z, r, top, rocks):
    """A scrap of ground adrift beside the island, for looking at."""
    for dx in range(-r - 1, r + 2):
        for dz in range(-r - 1, r + 2):
            d = math.hypot(dx, dz) / r + (noise(x + dx, z + dz, w.seed + 3, 3) - 0.5) * 0.4
            if d <= 1:
                for dy in range(-int(r * 1.5 * (1 - d * d)) - 1, 1):
                    brush(w, x + dx, y + dy, z + dz, top if dy == 0 else rocks)


def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:                                       # never past the island's own edge, where the unseen fence stands
                continue
            brush(w, x, 0, z, floor)
            w.ground[(x, z)] = 0
            for y in range(1, height + 1):
                w.clear(x, y, z)


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in."""
    for x, y, z in w.pois:
        w.clear(x, y, z)
        w.clear(x, y + 1, z)


def sites(w, n, r, span=13, tries=500, apart=0.0, taken=()):
    """Up to n spots of radius r that leave the roads and docks free, none closer than {apart} to another or to one {taken}."""
    out = []
    for _ in range(tries):
        if len(out) >= n:
            break
        x, z = w.r.randint(-span, span), w.r.randint(-span, span)
        if (x, z) in w.ground and math.hypot(x, z) + r <= span + 3 and clear_of(w, x, z, r) and all(math.hypot(x - a, z - b) >= r + c + apart for a, b, c in [*out, *taken]):
            out.append((x, z, r))
    return out


def lights(w, make, apart=6.0, off=(2.0, 3.2), most=14, taken=()):
    """Lamps beside the roads where nothing stands and no (x, z, r) is {taken}: {make}(x, y, z) builds one whose foot is at height y."""
    done = []
    places = sorted(w.ground)
    w.r.shuffle(places)
    for x, z in places:
        if len(done) >= most:
            break
        near = min((math.hypot(x - a, z - b) for a, b in w.road), default=9)
        if not off[0] <= near <= off[1] or any(math.hypot(x - a, z - b) < apart for a, b in done) or any(math.hypot(x - a, z - b) < 4.5 for a, b in DOCKS):
            continue
        if any(math.hypot(x - a, z - b) < r for a, b, r in taken) or 2 not in w.docks and abs(x) < 4 and z > 3:                        # a camp's way home stays open
            continue
        y = w.ground[(x, z)]
        if w.get((x, y, z)) not in w.SOFT or any(base_name(w.get((x + i, y + k, z + j), 'poppy')) not in CROSS
                                                 for i in (-1, 0, 1) for j in (-1, 0, 1) for k in range(2, 7)):
            continue
        for k in range(1, 7):
            w.clear(x, y + k, z)
        make(x, y + 1, z)
        done.append((x, z))
    return done


# --- how blocks join ---

SIDES = {'north': (0, -1), 'east': (1, 0), 'south': (0, 1), 'west': (-1, 0)}
OPEN = ('_slab', '_stairs', '_fence', '_wall', '_pane', '_bars', 'lantern', 'chain', '_rod', 'candle', 'cluster', '_bud', '_leaves', 'water', 'barrier',
        '_carpet', '_roots', '_head', '_skull', 'ladder', '_banner', 'vine', 'lichen', 'cobweb', 'grass', 'fern', 'bush', '_petals')


def whole(block):
    """A full block, which walls, fences and panes join to."""
    name = base_name(block)
    return bool(name) and name not in CROSS and (not name.endswith(OPEN) or name == 'sea_lantern')


def dress(w):
    """Write the joins of fences, walls, panes and bars, and the corners of stairs, that the game would have worked out. The docks are
    cleared first, of whatever was scattered there."""
    for px, pz in (DOCKS[i] for i in w.docks):
        for x in range(px - 3, px + 4):
            for z in range(pz - 3, pz + 4):
                for y in range(1, 6) if math.hypot(x - px, z - pz) <= 3.3 else ():
                    w.clear(x, y, z)
    for (x, y, z), b in list(w.items()):
        name = base_name(b)
        if '[' in b and not name.endswith('_stairs'):
            continue
        near = {side: base_name(w.get((x + i, y, z + j), '')) for side, (i, j) in SIDES.items()}
        if name.endswith('_fence'):
            joined = [s for s, n in near.items() if whole(n) or n.endswith('_fence')]
            if joined:
                w[(x, y, z)] = f'{name}[{",".join(f"{s}=true" for s in joined)}]'
        elif name.endswith('_pane') or name == 'iron_bars':
            joined = [s for s, n in near.items() if whole(n) or n.endswith(('_pane', '_wall')) or n == 'iron_bars']
            if joined:
                w[(x, y, z)] = f'{name}[{",".join(f"{s}=true" for s in joined)}]'
        elif name.endswith('_wall'):
            joined = [s for s, n in near.items() if whole(n) or n.endswith(('_wall', '_pane')) or n == 'iron_bars']
            over = w.get((x, y + 1, z), '')
            up = joined not in (['north', 'south'], ['east', 'west']) or bool(over) and not whole(over)
            w[(x, y, z)] = f'{name}[{",".join([f"{s}={"tall" if whole(over) else "low"}" for s in joined] + [f"up={str(up).lower()}"])}]'
        elif name.endswith('_stairs') and 'shape=' not in b:
            w[(x, y, z)] = b[:-1] + f',shape={bend(w, x, y, z, b)}]'


def bend(w, x, y, z, b):
    """Whether a stair turns a corner, by the game's own rule."""
    order = ['north', 'east', 'south', 'west']

    def parts(block):
        if not base_name(block).endswith('_stairs'):
            return None
        said = dict(p.split('=') for p in block[block.index('[') + 1:-1].split(','))
        return said['facing'], said.get('half', 'bottom')

    def at(side):
        return parts(w.get((x + SIDES[side][0], y, z + SIDES[side][1]), ''))
    facing, half = parts(b)
    i = order.index(facing)
    left, back = order[(i + 3) % 4], order[(i + 2) % 4]
    for toward, word in ((facing, 'outer'), (back, 'inner')):
        other = at(toward)
        if other and other[1] == half and order.index(other[0]) % 2 != i % 2:
            beyond = at(order[(order.index(other[0]) + 2) % 4] if word == 'outer' else other[0])
            if beyond != (facing, half):
                return f'{word}_{"left" if other[0] == left else "right"}'
    return 'straight'


def carve(w, outline):
    """Cut the island to a shape of its own: ground that {outline}(x, z) refuses goes, except along the roads and at the docks."""
    for x, z in list(w.ground) if outline else ():
        if outline(x, z) or min(math.hypot(x - a, z - b) for a, b in w.road) < 3 or min(math.hypot(x - a, z - b) for a, b in DOCKS) < 4.4:
            continue
        del w.ground[(x, z)]
        for y in range(-32, 12):
            w.clear(x, y, z)


# ------------------------------------------------------------------- the dream's own

class Dream(Island):
    """A Grass island's machinery on ground nobody would dream of building on."""
    SOFT = GROUND
    PAVE = ['purpur_block', 'purpur_block', 'purpur_pillar']

    def __init__(self, seed, outline=None, **kw):
        kw.setdefault('top', 'end_stone_bricks')
        kw.setdefault('soil', 'end_stone')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)
        carve(self, outline)
        for at, b in list(self.items()):
            if b == 'stone':                                                 # what the docks are propped on
                self[at] = kw['rocks'][0]

    def pave(self, block=None):
        """The paths, laid last so nothing stands in them; {block} may be a list to blend."""
        for x, z in self.road:
            if self.get((x, 0, z)) in self.SOFT:
                brush(self, x, 0, z, block or self.PAVE)
            for y in range(1, 4):
                self.clear(x, y, z)


def ring_roads(r, step=15, *extra):
    """A road round the middle at radius r, one in from every dock, and more."""
    ring = [(round(r * math.cos(math.radians(a))), round(r * math.sin(math.radians(a)))) for a in range(0, 361, step)]
    return [ring] + [[(x, z), (x * r // D, z * r // D)] for x, z in DOCKS] + [list(e) for e in extra]


def wisp(w, light=GLOW, post='end_stone_brick_wall'):
    """A lamp that hangs in the air over its post."""
    def make(x, y, z):
        w.put(x, y, z, post)
        w.put(x, y + 2, z, light)
        w.put(x, y + 3, z, 'purpur_slab[type=bottom]')
    return make


def needle(w, post='quartz_pillar'):
    """A slim post under a rod of light that does not touch it."""
    def make(x, y, z):
        w.column(x, z, y, y + 1, post)
        w.put(x, y + 3, z, 'end_rod')
    return make


def fallen_up(w, light='lantern'):
    """A lamp hung from nothing."""
    def make(x, y, z):
        w.put(x, y + 4, z, 'smooth_quartz_slab[type=bottom]')
        w.put(x, y + 3, z, 'chain')
        w.put(x, y + 2, z, f'{light}[hanging=true]')
    return make


def candlestick(w, colour='white'):
    """A squat post with candles on it, and a light let into the ground."""
    def make(x, y, z):
        w.put(x, y - 1, z, LAMP)
        w.put(x, y, z, 'purpur_pillar')
        w.put(x, y + 1, z, f'{colour}_candle[candles=4,lit=true]')
    return make


def shards(w, points, b=None):
    """Crystals adrift round the island, a light in the waist of each."""
    for x, y, z, r, tall in points:
        gem(w, x, y, z, r, tall, b or CRYSTAL)
        for i, j in ((r, 0), (-r, 0)) if not b else ():
            w.put(x + i, y, z + j, GLOW)


def swirl(x, z, arms=3, tight=0.35):
    """Which arm of a spiral a place lies on, from 0 to 1 across an arm."""
    return ((math.atan2(z, x) / math.tau + math.hypot(x, z) * tight / math.tau) * arms) % 1


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: bright tents, a stone eye turning over a plinth, and the way home behind them."""
    w = Dream(1601, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    paint(w, lambda x, z, h: PURPUR if noise(x, z, 5, 6) > 0.62 else ENDSTONE)
    w.scatter(DECOR, 70)
    for x0, z0, wool, trim in ((-10, -8, 'purple_wool', 'magenta_wool'), (11, 8, 'pink_wool', 'white_wool'), (-11, 9, 'magenta_wool', 'purple_wool')):
        pad(w, x0 - 3, x0 + 3, z0 - 3, z0 + 3, PURPUR)
        tent(w, x0, z0, wool)
        for dx in (-2, 2):
            for k, half in enumerate((2, 1, 0)):
                w.put(x0 + dx, 1 + k, z0 - half, trim)
                w.put(x0 + dx, 1 + k, z0 + half, trim)
        w.put(x0, 1, z0, 'purple_candle[candles=4,lit=true]')
    ex, ez = 9, -10                                                          # the eye, turned to whoever comes from the way home
    empty(w, (ex - 5, ex + 5), (1, 12), (ez - 5, ez + 5))
    disc(w, ex, 0, ez, 4, QUARTZ)
    disc(w, ex, 1, ez, 2, PURPUR)
    w.put(ex, 2, ez, 'end_rod')
    orb(w, ex, 7, ez, 3, ['white_concrete', 'smooth_quartz', 'white_concrete'])
    for dx in range(-2, 3):
        for dy in range(-2, 3):
            d = math.hypot(dx, dy)
            if d <= 2.3:
                w.put(ex + dx, 7 + dy, ez + 3, 'black_concrete' if d < 1 else 'magenta_concrete' if d < 1.5 else 'purple_concrete')
    hoop(w, ex, 7, ez, 5, 'purpur_block', thick=0.6, pitch=20, roll=12)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'quartz_bricks' if z > 9 else 'purpur_block')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two purpur posts at the south end
        w.column(x, 14, 1, 4, 'purpur_pillar')
        w.put(x, 5, 14, LAMP)
        gem(w, x, 8, 14, 1, 2, 'amethyst_block')
    w.pave()
    lights(w, wisp(w))
    shards(w, ((-20, 6, -14, 1, 3), (21, 9, 12, 2, 3), (-22, 10, 12, 1, 2)))
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def mind_spire():
    """A square tower twisted about itself, a crown afloat over its tip, and a stair round it to a painted disc where the boss waits."""
    w = Dream(1602, paths=ring_roads(12, 20, [(0, 12), (0, 8)]), r=20, hills=0.8, depth=18, soil='purpur_block')
    paint(w, lambda x, z, h: VIOLET if swirl(x, z) < 0.3 else PURPUR if swirl(x, z) < 0.62 else ENDSTONE)
    w.scatter(DECOR, 70)
    for y in range(0, 45):                                                   # each course turned a little from the one below
        half = max(1.2, 4.3 - y * 0.075) + (0.7 if y < 2 else 0)
        c, s = math.cos(math.radians(y * 6)), math.sin(math.radians(y * 6))
        for dx in range(-7, 8):
            for dz in range(-7, 8):
                a, b = abs(dx * c + dz * s), abs(-dx * s + dz * c)
                if max(a, b) > half:
                    continue
                corner = min(a, b) > half - 1.2
                window = min(a, b) < 0.8 and y % 9 in (4, 5, 6) and half > 2
                brush(w, dx, y, dz, (GLOW if y % 11 == 10 else ['quartz_bricks', 'smooth_quartz', 'smooth_quartz']) if corner
                      else (LAMP if y % 9 == 5 else 'magenta_stained_glass') if window else ['purpur_block', 'purple_concrete', 'purple_wool', 'purple_concrete'])
    gem(w, 0, 47, 0, 2, 3, ['magenta_stained_glass', 'amethyst_block'])
    w.put(0, 47, 0, LAMP)
    for a in range(0, 360, 3):                                               # the crown: tilted, eight points, a light over each
        t = math.radians(a)
        x, z = round(5.4 * math.cos(t)), round(5.4 * math.sin(t))
        y = 49 + round(x * 0.22)
        off = min(a % 45, 45 - a % 45)
        for k in range(5 if off <= 3 else 3 if off <= 9 else 2):
            w.put(x, y + k, z, 'gold_block' if k == 0 else 'magenta_stained_glass' if k == 1 and off > 18 else 'quartz_bricks')
        if a % 45 == 0:
            w.put(x, y + 5, z, GLOW)
    w.pave()
    w.spiral(6.2, 9.7, 90, 290, 1, 18, wood='purpur', rail=False)
    bx, bz = 17, 3                                                           # the boss disc, where the stair ends
    for x in range(bx - 10, bx + 11):
        for z in range(bz - 10, bz + 11):
            d = math.hypot(x - bx, z - bz)
            if d > 9.4 or math.hypot(x, z) <= 9.7:
                continue
            for y in range(18, 25):
                w.clear(x, y, z)
            for y in range(17 - int(7 * (1 - d / 9.6)) - 1, 17):             # it hangs over nothing, on a cone of its own rock
                brush(w, x, y, z, CRYSTAL if d < 4 else PURPUR)
            brush(w, x, 17, z, QUARTZ if d > 7.6 else 'gold_block' if d < 1 else VIOLET if swirl(x - bx, z - bz, 2, 1.0) < 0.5 else PINK)
            if d > 8.5 and math.hypot(x, z) > 11.5:
                w.put(x, 18, z, 'magenta_stained_glass_pane')
    for a in range(-120, 121, 40):
        t = math.radians(a)
        x, z = bx + round(9 * math.cos(t)), bz + round(9 * math.sin(t))
        w.put(x, 17, z, 'quartz_bricks')
        w.column(x, z, 18, 20, 'purpur_pillar')
        w.put(x, 22, z, GLOW)
    shards(w, ((-11, 22, 4, 1, 3), (-9, 30, -8, 2, 3), (6, 27, -11, 1, 3), (9, 36, 6, 1, 2), (-7, 38, 8, 1, 3), (3, 33, 11, 2, 3)))
    lights(w, wisp(w))
    w.pois = [(bx, 18, bz)]
    keep_clear(w)
    return w


def mirror_pool():
    """A pavilion on a still pool, and the same pavilion upside down in the air above it, tip almost to tip."""
    w = Dream(1603, paths=ring_roads(13, 15, [(-13, 0), (-3, 0)]), r=20, hills=0.6, soil='calcite')
    paint(w, lambda x, z, h: QUARTZ if math.hypot(x, z) < 12 else ['light_gray_concrete', 'calcite', 'calcite', 'smooth_quartz'])
    w.scatter(DECOR, 60)
    for x in range(-12, 13):
        for z in range(-12, 13):
            if 5.4 < math.hypot(x, z) <= 10.6 and (x, z) not in w.road:
                w.put(x, 0, z, 'water')
                w.put(x, -1, z, 'water')
                brush(w, x, -2, z, LAMP if (x * 7 + z * 13) % 23 == 0 else ['purple_concrete', 'blue_concrete', 'purple_concrete'])
                for y in range(1, 5):
                    w.clear(x, y, z)

    def pavilion(up):                                                        # up(y) says where a course of the reflection goes
        disc(w, 0, up(0), 0, 5, ['purpur_block', 'magenta_terracotta', 'purpur_block'])
        disc(w, 0, up(0), 0, 2, 'quartz_bricks')
        for a in range(0, 360, 60):
            t = math.radians(a + 30)
            for y in range(1, 6):
                w.put(round(4 * math.cos(t)), up(y), round(4 * math.sin(t)), 'quartz_pillar')
        for y, r, b in ((6, 5, QUARTZ), (7, 4, MAGENTA), (8, 3, VIOLET), (9, 2, MAGENTA), (10, 1, VIOLET)):
            disc(w, 0, up(y), 0, r, b)
        w.put(0, up(11), 0, 'purple_concrete')
        w.put(0, up(5), 0, LAMP)
    pavilion(lambda y: y)
    pavilion(lambda y: 26 - y)
    for x in range(-9, 10):                                                  # the ground the reflection stands on
        for z in range(-9, 10):
            d = math.hypot(x, z) / 8.6 + (noise(x, z, 77, 4) - 0.5) * 0.3
            if d <= 1:
                for y in range(26, 28 + int(6 * (1 - d * d))):
                    if (x, y, z) not in w:
                        brush(w, x, y, z, QUARTZ if y == 26 else ROCK)
    w.pave()
    lights(w, needle(w))
    shards(w, ((-17, 14, 15, 1, 3), (17, 18, -14, 1, 3)))
    w.pois = [(1, 1, 0)]
    keep_clear(w)
    return w


def floating_cubes():
    """Cubes adrift at every angle, the greatest balanced on a corner, and a stair of blocks to stand on one of them."""
    w = Dream(1604, paths=roads(1604, [(0, 0), (-5, 11)]), hills=0.0,
              outline=lambda x, z: max(abs(x), abs(z)) <= 15 and ((x + 16) // 4 + (z + 16) // 4 * 3) % 7 != 3)
    paint(w, lambda x, z, h: [VIOLET, PURPUR, ENDSTONE, PINK][(x // 4 * 3 + z // 4 * 5) % 4])
    w.scatter(DECOR, 40)
    empty(w, (3, 17), (1, 20), (-17, -3))
    cube(w, 10, 11, -10, 5.2, ['magenta_concrete', 'magenta_concrete', 'magenta_terracotta', 'magenta_wool'], edge='white_concrete', yaw=45, pitch=35.3)
    w.put(10, 1, -10, 'end_rod')
    cube(w, -11, 9, -9, 3.2, VIOLET, edge='quartz_bricks', yaw=20, pitch=15)
    cube(w, 12, 6, 10, 2.4, PINK, edge=LAMP)
    cube(w, 5, 15, 13, 1.6, QUARTZ, edge='purple_concrete', yaw=30, roll=25)
    cube(w, -17, 15, 3, 1.6, MAGENTA, edge=GLOW, yaw=45)
    cube(w, 0, 19, -3, 2.3, ['light_blue_concrete', 'blue_concrete'], edge='white_concrete', yaw=15, pitch=40, roll=20)
    cube(w, 20, 17, 2, 1.6, VIOLET, edge='pink_concrete', pitch=45)
    empty(w, (-17, -4), (1, 12), (8, 17))
    for i, (x, z) in enumerate(((-5, 11), (-7, 10), (-9, 10), (-9, 12), (-9, 14))):       # blocks to climb by
        fill(w, (x - 1, x), (max(1, i), i + 1), (z, z + 1), [VIOLET, MAGENTA, PINK, QUARTZ, PURPUR][i])
    for y in range(2, 7):
        for x in range(-16, -10):
            for z in range(11, 17):
                rim = (x in (-16, -11)) + (y in (2, 6)) + (z in (11, 16)) > 1
                brush(w, x, y, z, 'white_concrete' if rim else VIOLET)
    w.put(-16, 7, 16, GLOW)
    w.pave(['quartz_bricks', 'smooth_quartz', 'smooth_quartz'])
    w.put(-5, 1, 11, 'purple_concrete')
    lights(w, lambda x, y, z: w.put(x, y + 1, z, GLOW))
    w.pois = [(-13, 7, 13)]
    keep_clear(w)
    return w


def hypno_spiral():
    """A great wheel of white and purple hanging on its rim, and the same spiral running out from it over the ground in low walls."""
    w = Dream(1605, paths=[[(0, -D), (-3, -9), (0, 0)], [(D, 0), (9, 3), (0, 0)], [(0, D), (3, 9), (0, 0)], [(-D, 0), (-9, -3), (0, 0)]], hills=0.0)
    paint(w, lambda x, z, h: ['white_concrete', 'smooth_quartz', 'white_concrete'] if swirl(x, z, 2, 0.75) < 0.5 else VIOLET)
    for x, z in list(w.ground):
        d = math.hypot(x, z)
        if swirl(x, z, 2, 0.75) < 0.16 and 6 < d < 16.5 and clear_of(w, x, z, 0.4) and math.hypot(x - 9, z + 9) > 4:
            brush(w, x, 1, z, MAGENTA)
            if d > 9:
                brush(w, x, 2, z, MAGENTA if d > 12 else 'magenta_stained_glass')
            if d > 12:
                w.put(x, 3, z, GLOW if (x + z) % 5 == 0 else 'purpur_slab[type=bottom]')
    cx, cy, cz = 9, 12, -9                                                   # the wheel, facing the south-west across the island

    def wheel(dx, dy, dz):
        u, c = (dx + dz) * 0.7071, (dx - dz) * 0.7071
        d = math.hypot(u, dy)
        if d > 9.4 or abs(c) > (1.5 if d > 8.3 or d < 1.6 else 0.75):
            return None
        if d > 8.3:
            return GLOW if round(math.degrees(math.atan2(dy, u))) % 45 < 5 else QUARTZ
        arm = (math.atan2(dy, u) / math.tau * 2 + d * 0.22) % 1
        return 'magenta_concrete' if d < 1.6 else ['white_concrete', 'white_concrete', 'smooth_quartz'] if arm < 0.5 else VIOLET
    body(w, (cx, cy, cz), 10, wheel)
    disc(w, cx, 1, cz, 1.4, PURPUR)
    w.put(cx, 2, cz, 'end_rod')
    shards(w, ((17, 24, -2, 1, 3), (2, 24, -17, 1, 3)))
    w.scatter(['amethyst_cluster', 'end_rod', 'purple_candle[candles=3,lit=true]'], 26)
    w.pave(['pink_concrete', 'pink_wool', 'pink_concrete', 'pink_terracotta'])
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def crystal_ball():
    """A glass ball the size of a house, clouds turning in it, on a table under a purple cloth; a stair leads inside."""
    w = Dream(1606, paths=ring_roads(13), r=20, hills=0.8, soil='obsidian')
    paint(w, lambda x, z, h: GLOW if (x * 31 + z * 57) % 61 == 0 else 'gold_block' if (x * 17 + z * 41) % 53 == 0 else ['obsidian', 'black_concrete', 'obsidian', 'purple_concrete'])
    w.scatter(['purple_candle[candles=4,lit=true]', 'magenta_candle[candles=3,lit=true]', 'white_candle[candles=2,lit=true]', 'amethyst_cluster'], 60)
    for x in range(-10, 11):                                                 # the table and its cloth, hanging in folds
        for z in range(-10, 11):
            d, a = math.hypot(x, z), math.atan2(z, x)
            if d > 9.4 + 0.7 * math.sin(a * 12):
                continue
            star = math.cos(a * 5) * 1.6 + 6.5
            for y in range(1, 4):
                brush(w, x, y, z, 'gold_block' if y == 1 and d > 8.4 else MAGENTA if y == 3 and star < d <= star + 1.2 else VIOLET)
    disc(w, 0, 4, 0, 5, QUARTZ)                                              # the stand: four claws of quartz on a ring
    disc(w, 0, 5, 0, 4, ['gold_block', 'quartz_bricks', 'quartz_bricks'])
    for a in range(45, 360, 90):
        t = math.radians(a)
        for y, r in ((5, 5.2), (6, 6.2), (7, 7.0), (8, 7.9), (9, 8.3), (10, 8.4)):
            for k in (0, 0.8):
                brush(w, round((r - k) * math.cos(t)), y, round((r - k) * math.sin(t)), QUARTZ)
    cy = 13
    for dx in range(-9, 10):
        for dy in range(-7, 10):
            for dz in range(-9, 10):
                d = math.sqrt(dx * dx + dy * dy + dz * dz)
                if d > 8.3:
                    continue
                turn = swirl(dx, dz, 2, 0.5) + dy * 0.09
                w.clear(dx, cy + dy, dz)
                if d > 7.3:
                    w.put(dx, cy + dy, dz, ('magenta_stained_glass', 'purple_stained_glass', 'pink_stained_glass', 'purple_stained_glass')[int(turn * 4) % 4])
                elif dy <= -5:
                    brush(w, dx, cy + dy, dz, QUARTZ if dy == -5 and d < 6.4 else VIOLET)
                elif 3.4 < d < 5.6 and dy > -1 and turn % 0.5 < 0.13:
                    brush(w, dx, cy + dy, dz, ['white_stained_glass', GLOW, 'pink_stained_glass'])
    gem(w, 0, cy + 1, 0, 1, 2, GLOW)
    w.pave(['quartz_bricks', 'smooth_quartz', 'purpur_block'])
    steps(w, 0, 12, 'north', 1, 8, 'quartz', under=QUARTZ)
    empty(w, (0, 1), (9, 12), (3, 7))
    for x in (-1, 2):                                                        # posts at the foot of the stair and the doorway
        w.column(x, 12, 1, 3, 'purpur_pillar')
        w.put(x, 4, 12, GLOW)
        w.column(x, 7, 9, 12, 'quartz_pillar')
    fill(w, (-1, 2), (13, 13), (7, 7), 'quartz_bricks')
    lights(w, candlestick(w, 'magenta'))
    w.pois = [(0, 9, 2)]
    keep_clear(w)
    return w


def chessman(w, x, y, z, kind, b, trim):
    """A chess piece on the 2x2 square whose north-west corner is (x, z)."""
    def course(r, y0, y1, what=b):
        for i in range(-r, r + 2):
            for j in range(-r, r + 2):
                if r == 0 or not (i in (-r, r + 1) and j in (-r, r + 1)):
                    for k in range(y0, y1 + 1):
                        brush(w, x + i, y + k, z + j, what)
    tall = {'pawn': 3, 'rook': 5, 'knight': 4, 'bishop': 6, 'queen': 8, 'king': 9}[kind]
    course(1, 0, 0, trim)
    course(0, 1, tall)
    if kind == 'pawn':
        course(1, 3, 4)
        course(0, 5, 5)
    elif kind == 'rook':
        course(1, tall, tall + 1)
        for i, j in ((-1, 0), (0, -1), (2, 1), (1, 2)):
            w.put(x + i, y + tall + 2, z + j, trim)
    elif kind == 'knight':                                                   # a horse's head looking west
        course(1, 4, 4)
        fill(w, (x - 1, x + 1), (y + 5, y + 8), (z, z + 1), b)
        fill(w, (x - 3, x - 2), (y + 6, y + 7), (z, z + 1), b)
        fill(w, (x + 2, x + 2), (y + 5, y + 8), (z, z + 1), trim)
        fill(w, (x, x), (y + 9, y + 9), (z, z + 1), b)
        for j in (z - 1, z + 2):
            w.put(x - 1, y + 7, j, 'magenta_concrete')
    elif kind == 'bishop':
        course(1, 5, 7)
        course(0, 8, 9)
        w.put(x + 1, y + 7, z + 2, 'magenta_concrete')
        w.put(x, y + 10, z, 'end_rod')
    elif kind == 'queen':
        course(1, 6, 6, trim)
        course(1, 8, 9)
        for i, j in ((-1, 0), (0, -1), (2, 1), (1, 2)):
            w.put(x + i, y + 10, z + j, trim)
        course(0, 10, 10, GLOW)
    else:
        course(1, 7, 7, trim)
        course(1, 9, 10)
        course(0, 11, 11, trim)
        w.column(x, z, y + 12, y + 14, trim)
        for i in (-1, 1):
            w.put(x + i, y + 13, z, trim)


def chess_garden():
    """A board as wide as a village green, a game stopped in the middle of it, hedges round the edge."""
    w = Dream(1607, paths=[[(0, -D), (0, -10)], [(D, 0), (10, 0)], [(0, D), (0, 10)], [(-D, 0), (-10, 0)]], hills=0.0, r=20, top='moss_block', soil='dirt',
              outline=lambda x, z: max(abs(x), abs(z)) <= 14)
    for x in range(-10, 12):
        for z in range(-10, 12):
            edge = x in (-10, -9, 10, 11) or z in (-10, -9, 10, 11)
            dark = ((x + 8) // 2 + (z + 8) // 2) % 2
            brush(w, x, 0, z, ['purpur_block', 'purpur_pillar', 'purpur_block'] if edge else VIOLET[:4] if dark else ['smooth_quartz', 'white_concrete', 'smooth_quartz'])
    for x, z in list(w.ground):
        m = max(abs(x - 0.5), abs(z - 0.5))
        if 12 < m < 14 and clear_of(w, x, z, 0.8):
            for y in range(1, 4 if (x * z) % 9 == 0 else 3):
                w.put(x, y, z, 'flowering_azalea_leaves' if (x * 5 + z * 3 + y) % 4 == 0 else 'azalea_leaves')
    white, black = ['smooth_quartz', 'white_concrete', 'quartz_block'], ['purple_wool', 'purple_concrete', 'purple_concrete', 'black_concrete']
    for kind, i, j, side in (('king', 4, 0, 1), ('queen', 2, 1, 1), ('rook', 0, 0, 1), ('rook', 7, 0, 1), ('bishop', 5, 2, 1), ('pawn', 1, 3, 1), ('pawn', 7, 3, 1),
                             ('king', 3, 7, 0), ('queen', 6, 5, 0), ('knight', 5, 7, 0), ('rook', 0, 7, 0), ('pawn', 0, 5, 0), ('bishop', 2, 5, 0)):
        chessman(w, -8 + 2 * i, 1, -8 + 2 * j, kind, black if side else white, 'magenta_concrete' if side else 'gold_block')
    for x, z in ((-10, -10), (11, -10), (-10, 11), (11, 11)):                # lamps on the corners of the board
        w.column(x, z, 1, 3, 'quartz_pillar')
        w.put(x, 4, z, LAMP)
        w.put(x, 5, z, 'quartz_slab[type=bottom]')
    for x, z in ((-4, -10), (5, 11), (-10, 5), (11, -4), (-10, -4), (11, 5), (5, -10), (-4, 11)):
        w.put(x, 0, z, LAMP)
    w.scatter(['allium', 'azure_bluet', 'lily_of_the_valley', 'pink_tulip'], 50, on={'moss_block'})
    w.pave(['purpur_block', 'smooth_quartz', 'purpur_block'])
    chessman(w, -21, 9, -13, 'pawn', white, 'gold_block')                    # two taken pieces, adrift
    chessman(w, 19, 12, 14, 'rook', black, 'magenta_concrete')
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def hourglass():
    """An hourglass as tall as a tower, its pale dust still running, on dunes that have run out of others."""
    w = Dream(1608, paths=ring_roads(11, 18, [(0, 11), (0, 9)]), r=20, hills=0.0, top='smooth_sandstone', soil='sandstone')
    dust = ['sandstone', 'smooth_sandstone', 'smooth_sandstone', 'cut_sandstone']

    def dune(x, z):
        near = min(math.hypot(x - a, z - b) for a, b in w.road)
        near = min(near, min(math.hypot(x - a, z - b) - 2 for a, b in DOCKS))
        return min(near / 2.2, 2.2 * (1 + math.sin(x * 0.45 + z * 0.3 + math.sin(z * 0.3)))) if near > 1.5 and math.hypot(x, z) > 10 else 0
    mound(w, dune, dust, 'sandstone')
    for y, r, b in ((0, 8, PURPUR), (1, 6, QUARTZ), (2, 5, PURPUR), (22, 5, PURPUR), (23, 6, QUARTZ), (24, 4, VIOLET), (25, 2, QUARTZ)):
        disc(w, 0, y, 0, r, b)
    for a in range(45, 360, 90):
        t = math.radians(a)
        x, z = round(5.7 * math.cos(t)), round(5.7 * math.sin(t))
        w.column(x, z, 2, 22, 'quartz_pillar')
        w.put(x, 12, z, 'gold_block')
        w.put(x, 24, z, GLOW)
        w.put(x, 1, z, LAMP)
    for y in range(3, 22):
        k = abs(y - 12)
        r = 0.9 + 4.1 * min(1, k / 7) ** 0.85
        for dx in range(-5, 6):
            for dz in range(-5, 6):
                d = math.hypot(dx, dz)
                if d > r + 0.2:
                    continue
                if d == 0 and y < 17 or d <= r - 0.9 and (y < 12 and y - 3 <= 3.6 - d or 12 < y <= 16 + d * 0.4):
                    brush(w, dx, y, dz, ['smooth_sandstone', 'smooth_sandstone', 'ochre_froglight', 'sandstone'])
                elif d > r - 0.9:
                    brush(w, dx, y, dz, 'white_stained_glass')
    w.put(0, 21, 0, LAMP)
    hoop(w, 0, 12, 0, 1.6, 'gold_block', thick=0.6)
    for x, z, size, y, yaw in ((-14, -11, 4, 10, 45), (15, 10, 3, 13, 45), (13, -14, 3, 17, -45)):        # clocks with no walls to hang on
        c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        for i in range(-size - 1, size + 2):
            for j in range(-size - 1, size + 2):
                a, h = i * c - j * s, i * s + j * c
                for v in range(-size - 1, size + 2):
                    d = math.hypot(a, v)
                    if d <= size + 0.4 and abs(h) <= 0.72:
                        hand = abs(a) < 0.5 and 0 <= v < size - 0.5 or v == 0 and 0 <= a < size - 1.2
                        brush(w, x + i, y + v, z + j, 'black_concrete' if hand else 'gold_block' if d > size - 0.6 else ['white_concrete', 'smooth_quartz'])
    w.scatter(['amethyst_cluster', 'end_rod', 'smooth_sandstone_slab[type=bottom]', 'purple_candle[candles=3,lit=true]'], 40)
    w.pave(['purpur_block', 'purpur_block', 'smooth_quartz'])
    lights(w, wisp(w, light='ochre_froglight', post='sandstone_wall'))
    w.pois = [(0, 1, 8)]
    keep_clear(w)
    return w


def star_dial():
    """A compass star laid in quartz, hour stones about it, and over the middle a sphere of tilted rings with a star inside."""
    w = Dream(1609, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.0, r=20, soil='blue_concrete')

    def dial(x, z, h):
        d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 90
        if min(a, 90 - a) < 45 * (1 - d / 14.5):
            return QUARTZ if a < 45 else PINK
        if d < 11 and abs(a - 45) < 45 * (1 - d / 11.5):
            return MAGENTA if a < 45 else VIOLET
        return 'gold_block' if 14 <= d < 15 else GLOW if (x * 29 + z * 47) % 67 == 0 else ['blue_wool', 'blue_concrete']
    paint(w, dial)
    for i in range(12):
        a = math.radians(i * 30 + 15)
        x, z = round(15 * math.cos(a)), round(15 * math.sin(a))
        if not clear_of(w, x, z, 0.5) or (x, z) not in w.ground:
            continue
        tall = 3 + i % 4
        fill(w, (x, x), (1, tall), (z, z), PURPUR)
        w.put(x, tall + 1, z, LAMP)
        w.put(x, tall + 2, z, 'purpur_slab[type=bottom]')
        out = x + (1 if x > 0 else -1)
        if (out, z) in w.ground:
            fill(w, (out, out), (1, tall - 1), (z, z), PURPUR)
    cy = 14
    hoop(w, 0, cy, 0, 9.5, QUARTZ, thick=0.85, pitch=24)                     # the sphere of rings
    hoop(w, 0, cy, 0, 8.2, MAGENTA, thick=0.7, pitch=70, yaw=40)
    hoop(w, 0, cy, 0, 7.0, 'gold_block', thick=0.6, pitch=90, yaw=-35)
    hoop(w, 0, cy, 0, 5.6, VIOLET, thick=0.6, pitch=50, yaw=100)
    orb(w, 0, cy, 0, 1.8, ['ochre_froglight', GLOW, GLOW])
    for i, j, k in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
        beam(w, (i * 2, cy + j * 2, k * 2), (i * 4, cy + j * 4, k * 4), 0, 'ochre_froglight')
    for x, z in ((-3, -3), (4, 4), (-3, 4), (4, -3)):                        # four feet, reaching without touching
        fill(w, (x, x), (1, 2), (z, z), PURPUR)
        w.put(x, 3, z, 'end_rod')
    w.scatter(['amethyst_cluster', 'end_rod'], 22)
    w.pave()
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def levitating_stones():
    """Whole pieces of the ground lifted out of their holes and left hanging, the light of whatever did it still coming up."""
    earth, turf = ['end_stone', 'end_stone', 'end_stone_bricks', 'purpur_block'], ['purpur_block', 'magenta_terracotta', 'magenta_wool', 'purpur_block']
    w = Dream(1610, paths=roads(1610, [(0, 0), (9, 9)]), hills=2.4, top='end_stone', soil='end_stone',
              rocks=['end_stone', 'purple_terracotta', 'end_stone', 'purpur_block'])
    paint(w, lambda x, z, h: earth)
    w.scatter(DECOR, 60)
    big = [(-9, -9, 4.4)]
    for k, (x, z, r) in enumerate(big + sites(w, 6, 2.6, span=14, apart=1.5, taken=big + [(9, 9, 4)])):
        lift = 9 if k == 0 else w.r.randint(4, 8)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                d = math.hypot(dx, dz) / r + (noise(x + dx, z + dz, 61, 3) - 0.5) * 0.3
                if d > 1 or (x + dx, z + dz) not in w.ground or not clear_of(w, x + dx, z + dz, 0.2):
                    continue
                h = w.ground[(x + dx, z + dz)]
                deep = min(3, 1 + int((1 - d) * r))                          # the hole, shallow enough to climb out of
                for y in range(h - deep + 1, h + 9):
                    w.clear(x + dx, y, z + dz)
                w.put(x + dx, h - deep, z + dz, 'magenta_stained_glass' if d < 0.6 else 'purpur_block')
                w.put(x + dx, h - deep - 1, z + dz, LAMP if d < 0.6 else 'purple_terracotta')
                w.ground[(x + dx, z + dz)] = h - deep
                root = int(r * 1.3 * (1 - d * d))
                high = int(r * (0.7 if k else 0.9) * math.sqrt(max(0, 1 - d * d)))
                for y in range(h + lift - root, h + lift + high + 1):        # and what came out of it
                    brush(w, x + dx, y, z + dz, turf if y == h + lift + high else 'amethyst_block' if y <= h + lift - root + 1 and d < 0.6 else
                          ['purple_terracotta', 'end_stone', 'end_stone'])
        h = w.ground[(x, z)]
        for y in range(h + 1, 40):                                           # the light that is holding it up
            if w.get((x, y, z)) is not None:
                break
            w.put(x, y, z, 'magenta_stained_glass')
    for i, (x, z, tall) in enumerate(((9, 4, 6), (14, 9, 7), (9, 14, 8), (5, 10, 5), (13, 13, 9), (13, 5, 6))):      # standing stones that do not quite stand
        if clear_of(w, x, z, 0.5) and (x, z) in w.ground:
            low = w.ground[(x, z)] + 3 + i % 3
            fill(w, (x, x + i % 2), (low, low + tall), (z, z + (i + 1) % 2), ['purpur_block', 'purple_terracotta', 'end_stone_bricks'])
            w.clear(x, w.ground[(x, z)] + 1, z)
            w.put(x, w.ground[(x, z)] + 1, z, 'end_rod')
    islet(w, 3, 14, -13, 3, ENDSTONE, ['end_stone', 'purple_terracotta'])
    islet(w, 17, 17, 16, 3, ENDSTONE, ['end_stone', 'purple_terracotta'])
    w.pave(['end_stone_bricks', 'purpur_block', 'end_stone_bricks'])
    lights(w, wisp(w))
    w.pois = [(9, 1, 9)]
    keep_clear(w)
    return w


def impossible_stairs():
    """Four flights round nothing, each ending where the next begins and none touching the ground; inside them one hangs upside down."""
    w = Dream(1611, paths=[[(0, -D), (-12, -12), (-12, 0)], [(D, 0), (12, 0), (11, 11), (0, 11)], [(0, D), (0, 11)], [(-D, 0), (-12, 0), (-11, 10), (0, 11)],
                           [(0, -D), (12, -11), (12, 0)]], r=20, hills=0.0, soil='light_gray_concrete', outline=lambda x, z: abs(x) + abs(z) <= 24)
    tiles = ['white_concrete', 'light_gray_concrete', 'white_concrete', 'purple_concrete']        # a floor that reads as cubes, or as holes
    paint(w, lambda x, z, h: tiles[(x // 2 + z // 2) % 2 * 2 + (x // 2 - z // 2) // 2 % 2])
    w.scatter(DECOR, 30)
    empty(w, (-10, 10), (1, 30), (-10, 10))
    wall = ['smooth_quartz', 'quartz_bricks', 'white_concrete', 'quartz_block']
    for x, z, top in ((-9, 6, 6), (-9, -9, 12), (6, -9, 18), (6, 6, 24)):    # the four corners, each higher than the last, on nothing
        fill(w, (x, x + 3), (top, top), (z, z + 3), PURPUR)
        for k, (a, b) in enumerate(((0, 3), (0, 3), (1, 2), (1, 2))):
            fill(w, (x + a, x + b), (top - 1 - k, top - 1 - k), (z + a, z + b), wall if k < 2 else VIOLET)
        w.put(x + 1, top - 5, z + 1, 'end_rod[facing=down]')
        out = (x if x < 0 else x + 3, z if z < 0 else z + 3)
        w.put(out[0], top + 1, out[1], 'purpur_pillar')
        w.put(out[0], top + 3, out[1], GLOW)
    for a, c, low, side in (((5, 7), (-5, 7), 1.5, (0, 2)), ((-8, 5), (-8, -5), 7.5, (-1, 0)), ((-5, -8), (5, -8), 13.5, (0, -1)), ((7, -5), (7, 5), 19.5, (2, 0))):
        flight(w, a, c, low, low + 5, wood='purpur', under=wall)
        n = 10                                                               # a rail of violet along the outer side
        for s in range(n + 1):
            x, z = a[0] + (c[0] - a[0]) * s // n + side[0], a[1] + (c[1] - a[1]) * s // n + side[1]
            top = math.ceil(low + s * 0.5)
            fill(w, (x, x), (max(1, top - 2), top), (z, z), VIOLET)
    for i in range(12):                                                      # a flight nobody can use, hung the wrong way up
        x, y = 5 - i, 20 - i
        for z in (-1, 0, 1):
            brush(w, x, y + 1, z, wall)
            w.put(x, y, z, 'purpur_stairs[facing=east,half=top]')
    for x, y, z in ((-1, 7, 3), (3, 13, -3), (-3, 24, 1)):                   # doorways to nowhere
        fill(w, (x - 1, x + 1), (y, y + 4), (z, z), MAGENTA)
        fill(w, (x, x), (y + 1, y + 3), (z, z), 'pink_stained_glass')
        w.put(x, y + 5, z, GLOW)
    gem(w, 1, 4, 0, 2, 3, CRYSTAL)
    w.put(1, 4, 0, LAMP)
    w.pave(['purpur_block', 'purpur_block', 'purpur_pillar'])
    lights(w, fallen_up(w))
    w.pois = [(7, 25, 7)]
    keep_clear(w)
    return w


def eye_gate():
    """An eye as wide as the island, standing open; the way across goes up through the black of it and down the far side."""
    w = Dream(1612, paths=[[(0, -D), (0, -9)], [(0, D), (0, 9)], [(D, 0), (15, 7), (8, 11), (0, 12)], [(-D, 0), (-15, -7), (-8, -11), (0, -12)],
                           [(D, 0), (15, -7), (8, -11), (0, -12)], [(-D, 0), (-15, 7), (-8, 11), (0, 12)]], hills=1.0, r=20, soil='magenta_terracotta',
              outline=lambda x, z: (x / 21) ** 2 + (z / 17) ** 2 <= 1)
    paint(w, lambda x, z, h: PINK if math.hypot(x, z) % 5 < 1.2 else ['magenta_terracotta', 'purpur_block', 'magenta_terracotta'])
    w.scatter(DECOR, 60)
    empty(w, (-13, 14), (1, 16), (-4, 4))
    cy = 9

    def lid(u):
        return 8.2 * (1 - (min(14.2, abs(u)) / 14.2) ** 1.7)
    for x in range(-14, 16):
        for y in range(1, 19):
            u, v = x - 0.5, y - cy
            d, rim = math.hypot(u, v), abs(v) > lid(u)
            if abs(u) > 14.2 or abs(v) > lid(u) + 1.4 or (not rim and d < 2.6):
                continue
            for z in range(-2, 3):
                if rim:
                    b = VIOLET if v > 0 else PURPUR
                elif abs(z) == 2:
                    continue
                elif d < 3.4 or 5.8 < d < 6.6:
                    b = 'black_concrete'
                elif d < 6.4:                                                # the iris, streaked outward from the black
                    streak = noise(round(math.degrees(math.atan2(v, u)) * 0.5), 0, 9, 7)
                    b = GLOW if streak > 0.72 else 'magenta_concrete' if streak > 0.45 else 'purple_concrete'
                else:
                    b = ['white_concrete', 'smooth_quartz', 'white_concrete', 'white_wool']
                brush(w, x, y, z, b)
    for k in range(-3, 4):                                                   # the lashes
        x = round(0.5 + k * 3.6)
        beam(w, (x, cy + lid(k * 3.6) + 1, 0), (x + k * 1.2, cy + lid(k * 3.6) + 6 - abs(k) * 0.6, 0), 0.8, 'purple_concrete', 0)
    w.pave()
    fill(w, (0, 1), (1, 6), (-2, 2), QUARTZ)
    empty(w, (0, 1), (7, 10), (-2, 2))
    for side, toward in ((1, 'north'), (-1, 'south')):                       # the stair up to the pupil and down again
        steps(w, 0, side * 8, toward, 1, 6, 'purpur', under=QUARTZ)
        for i in range(6):
            z = side * (8 - i)
            for x in (-1, 2):
                fill(w, (x, x), (1, i + 2), (z, z), PURPUR)
                if i % 3 == 0:
                    w.put(x, i + 3, z, GLOW)
    w.pois = [(0, 7, 0)]
    lights(w, candlestick(w, 'pink'))
    shards(w, ((-17, 13, 12, 1, 3), (18, 15, -12, 1, 3)))
    keep_clear(w)
    return w


def prism_hall():
    """A long hall that is one great prism of glass, white light going in at one end and every colour coming out of the other."""
    w = Dream(1613, paths=[[(-D, 0), (D, 0)], [(0, -D), (-3, -11), (-15, -6), (-15, 0)], [(0, D), (3, 11), (15, 6), (15, 0)]], hills=0.0, r=20, soil='smooth_quartz',
              outline=lambda x, z: abs(z) <= 11 + noise(x, z, 3, 5) * 5)
    bands = ['magenta', 'purple', 'blue', 'light_blue', 'pink', 'white']
    solid = [['magenta_concrete', 'magenta_wool'], ['purple_concrete', 'purple_wool'], ['blue_concrete', 'blue_concrete'], ['light_blue_concrete', 'light_blue_concrete'],
             ['pink_concrete', 'pink_wool'], ['white_concrete', 'smooth_quartz']]

    def fan(x, z, h):                                                        # the colours, spreading over the ground from the east door
        if x > 12 and abs(z) < (x - 9) * 1.9:
            return solid[min(5, int((z / ((x - 9) * 1.9) + 1) * 3))]
        return ['quartz_bricks', 'smooth_quartz', 'smooth_quartz', 'calcite']
    paint(w, fan)
    w.scatter(['amethyst_cluster'] * 3 + ['quartz_slab[type=bottom]', 'end_rod'], 50)
    empty(w, (-11, 12), (1, 18), (-8, 9))
    for x in range(-11, 13):
        rib, colour, end = (x + 11) % 5 == 0 or x == 12, bands[min(5, (x + 11) // 4)], x in (-11, 12)
        for y in range(0, 16):
            half = 8.0 * (1 - y / 15.5)
            for z in range(-8, 10):
                e = abs(z - 0.5)
                if e > half + 0.3:
                    continue
                if y == 0:
                    if (x, z) in w.ground:
                        brush(w, x, 0, z, QUARTZ if rib or e > half - 0.6 else ['purpur_block', 'purpur_pillar', 'purpur_block'])
                elif e > half - 0.75:
                    brush(w, x, y, z, QUARTZ if rib or y > 13 else f'{colour}_stained_glass')
                elif end and y > 4:                                          # the two ends, open below
                    w.put(x, y, z, 'white_stained_glass' if x < 0 else 'magenta_stained_glass')
    for x in range(-6, 12, 5):
        fill(w, (x, x), (9, 9), (0, 1), LAMP)
        for z in (-4, 5):
            w.column(x, z, 1, 2, 'quartz_pillar')
            gem(w, x, 5, z, 1, 1, f'{bands[min(5, (x + 11) // 4)]}_concrete')
            w.put(x, 5, z, GLOW)
    beam(w, (-24, 19, 0), (-12, 9, 0), 0.8, ['white_stained_glass', LAMP, 'white_concrete'])
    for i, b in enumerate(solid):                                            # and on past the edge of the island, in the air
        z = -7 + i * 3
        beam(w, (13, 8, round(z * 0.3)), (25, 11, z), 0.7, b + [f'{bands[i]}_stained_glass'])
    w.pave()
    lights(w, needle(w, 'purpur_pillar'))
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def telescope_hill():
    """A round hill with a stair up its face, and on top a telescope long enough to need a hill."""
    w = Dream(1614, paths=[[(0, -D), (-13, -13), (-14, 0)], [(D, 0), (14, 0), (12, 11), (0, 14)], [(0, D), (0, 13)], [(-D, 0), (-14, 0), (-11, 11), (0, 14)],
                           [(0, -D), (13, -12), (14, 0)]], r=20, hills=0.0, depth=17, soil='purple_terracotta')
    turf = ['purple_terracotta', 'purple_terracotta', 'moss_block', 'moss_block', 'magenta_terracotta']

    def hill(x, z):
        d = math.hypot(x, z)
        return 8 * min(1, max(0, (11.6 - d) / 6)) + (noise(x, z, 4, 4) - 0.5) * (1.6 if 6 < d < 11 else 0)
    paint(w, lambda x, z, h: turf)
    mound(w, hill, turf, ['purple_terracotta', 'end_stone', 'purple_terracotta'])
    w.scatter(DECOR + ['allium'] * 4, 90)
    w.pave(['end_stone_bricks', 'purpur_block', 'end_stone_bricks'])
    disc(w, 0, 8, 0, 6, ['purpur_block', 'purpur_block', 'smooth_quartz'])
    disc(w, 0, 8, 0, 6, QUARTZ, inner=5)
    empty(w, (-7, 7), (9, 14), (-7, 7))
    steps(w, 0, 13, 'north', 1, 8, 'end_stone_brick', wide=(-1, 2), under=ENDSTONE)
    for x in (-2, 3):
        for i in (1, 4, 7):
            fill(w, (x, x), (0, i + 3), (13 - i, 13 - i), PURPUR)
            w.put(x, i + 4, 13 - i, GLOW)
    fill(w, (-3, 3), (9, 9), (-3, -1), QUARTZ)                               # the mount: a fork
    for x in (-4, 4):
        fill(w, (x, x), (9, 15), (-3, -1), QUARTZ)
        w.put(x, 16, -2, 'gold_block')
    a, tip = (0, 11, 3), (0, 27, -15)
    long = math.dist(a, tip)
    way = [(tip[i] - a[i]) / long for i in range(3)]
    for x in range(-5, 6):
        for y in range(7, 34):
            for z in range(-22, 8):
                p = (x - a[0], y - a[1], z - a[2])
                t = sum(p[i] * way[i] for i in range(3))
                off = math.dist(p, [way[i] * t for i in range(3)])
                r = 1.3 if t < 3 else 2.0 if t < 11 else 2.8 if t < 19 else 3.5
                if not -0.5 <= t <= long or off > r + 0.2:
                    continue
                if off < r - 0.9 and t > 3:                                  # hollow, with a lens at the end and a light behind it
                    if t > long - 1.5:
                        w.put(x, y, z, 'light_blue_stained_glass')
                    elif t > long - 4:
                        w.put(x, y, z, LAMP)
                else:
                    band = t < 0.7 or 2.4 < t < 3.6 or 10.3 < t < 11.6 or 18.3 < t < 19.6 or t > long - 1.1
                    brush(w, x, y, z, 'gold_block' if band else VIOLET if t < 11 else ['purpur_block', 'purpur_block', 'purpur_pillar'])
    for x, z in ((-5, 1), (5, 1)):
        w.put(x, 9, z, 'end_stone_brick_wall')
        w.put(x, 10, z, GLOW)
    lights(w, wisp(w))
    shards(w, ((-15, 21, -13, 1, 2), (13, 27, -17, 1, 1), (-9, 30, -19, 1, 1), (18, 19, -9, 1, 2)), b=GLOW)
    w.pois = [(3, 9, 3)]
    keep_clear(w)
    return w


def moon_arch():
    """A crescent moon for an arch, leaning, one horn on the ground and the other short of it, with a star hung in its curve."""
    w = Dream(1615, paths=[[(0, -D), (5, -9), (0, 0)], [(D, 0), (10, 4), (0, 0)], [(0, D), (-5, 9), (0, 0)], [(-D, 0), (-10, -4), (0, 0)]], hills=0.8, r=20,
              top='end_stone', outline=lambda x, z: math.hypot(x - 15, z - 15) > 13)
    paint(w, lambda x, z, h: ENDSTONE)
    for x, z, r in sites(w, 7, 2.4, span=15, apart=0.6, taken=[(-9, 9, 3), (9, -9, 3)]):                # craters
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                d, h = math.hypot(dx, dz), w.ground.get((x + dx, z + dz))
                if h is None or d > r + 0.4:
                    continue
                if d > r - 0.7:
                    brush(w, x + dx, h + 1, z + dz, ['calcite', 'end_stone_bricks', 'calcite'])
                else:
                    w.clear(x + dx, h, z + dz)
                    w.put(x + dx, h - 1, z + dz, 'purple_concrete' if d >= 1 else LAMP)
    w.scatter(DECOR, 40)
    pale = ['quartz_block', 'smooth_quartz', 'smooth_quartz', 'calcite', GLOW]
    lean = math.radians(16)

    def moon(dx, dy, dz):                                                    # across the island from corner to corner
        if dy < -6:
            return None
        a, c = (dx - dz) * 0.7071, (dx + dz) * 0.7071
        a, v = a * math.cos(lean) + dy * math.sin(lean), -a * math.sin(lean) + dy * math.cos(lean)
        out = math.hypot(a, v)
        if out > 14 or math.hypot(a, v + 4.2) < 11.6 or abs(c) > min(2.6, (14.4 - out) * 0.9 + 0.5):
            return None
        return GLOW if math.hypot(a, v + 4.2) < 12.4 and abs(c) < 1 else 'light_gray_concrete' if noise(round(a) * 2, round(v) * 2, 19, 5) > 0.64 else pale
    body(w, (0, 7, 0), 15, moon)
    under = next(y for y in range(10, 25) if (0, y, 0) in w)
    w.column(0, 0, under - 3, under - 1, 'chain')
    gem(w, 0, under - 7, 0, 2, 3, ['ochre_froglight', GLOW, 'ochre_froglight'])
    w.pave()
    lights(w, fallen_up(w))
    shards(w, ((-16, 20, 15, 1, 1), (-20, 26, 8, 1, 1), (15, 24, -16, 1, 1)), b=GLOW)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


PIECES = [camp, mind_spire, mirror_pool, floating_cubes, hypno_spiral, crystal_ball, chess_garden, hourglass, star_dial, levitating_stones,
          impossible_stairs, eye_gate, prism_hall, telescope_hill, moon_arch]

if __name__ == '__main__':
    write('psychic', PIECES, prepare=dress)
