"""The fifteen islands a Ground expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/ground/<name>.nbt. Run `python tools/atlas_ground.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. Desert, clay and dug earth under the day
sky: sandstone, terracotta in bands, packed mud, mud bricks and coarse dirt, with green only where there is water. Nothing here falls, holds
items or burns; the cacti are built of green concrete and terracotta. The finale is the Sand Palace, a terraced palace with a pillared hall
under it, a grand stair, and an open throne court on top where the boss waits.

Each island has an outline of its own ({shape}), its own lie of the land ({relief}) and its own ground ({skin}, over layers of {bands}).
The structures are placed with their shapes as written, so {connect} joins the fences, walls and bars before they are saved.
atlas_flying.py builds on the helpers here."""
import math

import atlas_grass
from atlas_common import clear_of, roads
from atlas_grass import D, DOCKS, Island, base_name, walkable, wild_spots, write
from atlas_islands import CROSS, noise

# bars, chains, rods, ladders and banners are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'chain', 'end_rod', 'lightning_rod', 'ladder', '_banner')

SIDES = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}
REACH = 21                                                                   # no ground further out than a dock's own edge

ROCK = ['sandstone', 'smooth_sandstone', 'terracotta', 'sandstone']
SAND = ['smooth_sandstone', 'smooth_sandstone', 'sandstone', 'white_terracotta']
PAINTED = ['white_terracotta', 'yellow_terracotta', 'orange_terracotta', 'terracotta', 'red_terracotta', 'brown_terracotta', 'orange_terracotta',
           'light_gray_terracotta']
RED = ['red_sandstone', 'smooth_red_sandstone', 'orange_terracotta', 'cut_red_sandstone', 'terracotta', 'smooth_red_sandstone']
MUD = ['packed_mud', 'packed_mud', 'mud_bricks', 'terracotta']
LAMP, GLOW = 'ochre_froglight', 'shroomlight'
PEBBLES = ['sandstone_slab[type=bottom]'] * 2 + ['smooth_sandstone_slab[type=bottom]'] * 2 + ['sandstone_wall']
SCRUB = ['dead_bush'] * 6 + PEBBLES
GROUND = {f'{c}_terracotta' for c in ('white', 'yellow', 'orange', 'red', 'brown', 'light_gray', 'pink', 'magenta', 'light_blue', 'gray', 'cyan')} | {
    'terracotta', 'sandstone', 'smooth_sandstone', 'cut_sandstone', 'chiseled_sandstone', 'red_sandstone', 'smooth_red_sandstone',
    'cut_red_sandstone', 'packed_mud', 'mud', 'mud_bricks', 'coarse_dirt', 'rooted_dirt', 'dirt', 'grass_block', 'moss_block', 'clay', 'calcite',
    'bone_block', 'dirt_path', 'stone', 'tuff', 'bricks'}


# ------------------------------------------------------------------- outlines: 1 is the edge

def blob(r=20):
    return lambda x, z: math.hypot(x, z) / r


def box(rx, rz, p=5):
    return lambda x, z: ((abs(x) / rx) ** p + (abs(z) / rz) ** p) ** (1 / p)


def lobes(r, n, amp, phase=0.0):
    return lambda x, z: math.hypot(x, z) / (r * (1 + amp * math.cos(n * (math.atan2(z, x) - math.radians(phase)))))


def discs(*all_of):
    return lambda x, z: min(math.hypot(x - a, z - b) / r for a, b, r in all_of)


# ------------------------------------------------------------------- surfaces: a block, a list to mix, or a function of the place

def dice(x, y, z, seed=0):
    n = (x * 374761393 + y * 668265263 + z * 1440662683 + seed * 974711) & 0xffffffff
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    return ((n ^ (n >> 16)) & 0xffff) / 65536


def grain(mix, x, y, z, seed=7, step=4):
    """Patches of each block of the mix, with loose edges."""
    t = 0.68 * noise(x + 2 * y, z - y, seed, step) + 0.32 * dice(x, y, z, seed)
    return mix[int(max(0.0, min(0.999, (t - 0.5) * 1.7 + 0.5)) * len(mix))]


def ramp(mix, t, x, y, z, loose=0.9):
    """From the first block of the mix (t = 0) to the last (t = 1), dithered where they meet."""
    i = t * (len(mix) - 1) + (dice(x, y, z, 31) - 0.5) * loose
    return mix[max(0, min(len(mix) - 1, round(i)))]


def layered(bands, thick=1, warp=2.0, seed=3):
    """Bands by height, bent a little from place to place."""
    return lambda x, y, z: bands[int((y + 40 + noise(x, z, seed, 9) * warp) // thick) % len(bands)]


def cracks(plates, seam, seed, size=5, wide=0.75):
    """Dried mud: plates with a dark seam between them."""
    def at(x, y, z):
        found = []
        for i in range(x // size - 1, x // size + 2):
            for j in range(z // size - 1, z // size + 2):
                a, b = (i + dice(i, 1, j, seed)) * size, (j + dice(i, 2, j, seed)) * size
                found.append((math.hypot(x - a, z - b), i * 7 + j * 13))
        found.sort()
        return seam if found[1][0] - found[0][0] < wide else plates[found[0][1] % len(plates)]
    return at


def paint(b, x, y, z):
    return b(x, y, z) if callable(b) else grain(b, x, y, z) if isinstance(b, (list, tuple)) else b


class Dune(Island):
    """A Grass island's machinery with an outline, a relief and a skin of its own."""
    SOFT = GROUND

    def __init__(self, seed, shape=None, relief=None, skin=SAND, bands=ROCK, ragged=0.16, press=(2, 4), step=1, **kw):
        self.shape, self.relief, self.skin, self.bands = shape or blob(), relief, skin, bands
        self.ragged, self.press, self.step = ragged, press, step
        kw.setdefault('top', 'smooth_sandstone')
        kw.setdefault('soil', 'sandstone')
        super().__init__(seed, **kw)
        for px, pz in DOCKS:
            for x in range(px - 3, px + 4):
                for z in range(pz - 3, pz + 4):
                    if math.hypot(x - px, z - pz) <= 3.3:
                        self.put(x, 0, z, paint(self.skin, x, 0, z))
                        for y in range(-4, 0):                               # the landing's own soil, in this island's layers
                            self.put(x, y, z, paint(self.bands, x, y, z))

    def island(self, top, soil, rocks, r=20, depth=14, height=None, **_):
        self.near = {(x, z): min((math.hypot(x - a, z - b) for a, b in self.road), default=99) for x in range(-26, 27) for z in range(-26, 27)}
        for (x, z), near in self.near.items():
            d = self.shape(x, z) + (noise(x, z, self.seed, 5) - 0.5) * self.ragged
            if near <= 2.4:                                                  # a road never runs off the edge
                d = min(d, 0.86)
            if d > 1 or max(abs(x), abs(z)) > REACH:
                continue
            start, over = self.press
            flat = min(near, min(math.hypot(x - a, z - b) - 2 for a, b in DOCKS))
            h = round(self.relief(x, z, min(1.0, max(0.0, (flat - start) / over)))) if self.relief else 0
            self.ground[(x, z)] = h
            self.under(x, z, h, d, depth)

    def under(self, x, z, h, d, depth):
        """The ground at one place, down to the island's underside."""
        drop = int(depth * (1 - d * d) * (0.6 + 0.8 * noise(x, z, self.seed + 1, 4))) + 2
        drop = max(drop // self.step * self.step + 1, 3 - h)
        for y in range(-drop, h + 1):
            self.put(x, y, z, paint(self.skin if y == h else self.bands, x, y, z))

    def fill(self, x0, x1, y0, y1, z0, z1, b):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.put(x, y, z, paint(b, x, y, z))

    def carve(self, x0, x1, y0, y1, z0, z1):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.clear(x, y, z)

    def round(self, cx, cz, y, r, b, inner=-1.0):
        """One course of a round thing."""
        for x in range(cx - int(r) - 1, cx + int(r) + 2):
            for z in range(cz - int(r) - 1, cz + int(r) + 2):
                if inner < math.hypot(x - cx, z - cz) <= r + 0.3:
                    self.put(x, y, z, paint(b, x, y, z))

    def dome(self, cx, y, cz, r, h, b, shell=None):
        """A dome standing on y, solid or a shell this thick."""
        for k in range(h + 1):
            rr = r * math.sqrt(max(0.0, 1 - (k / (h + 0.4)) ** 2))
            self.round(cx, cz, y + k, rr, b, rr - shell if shell and k < h - 1 else -1.0)

    def pave(self, mix='packed_mud', loose=0.35, plank='spruce_slab[type=top]'):
        """The roads, laid last so nothing stands in them, their edges worn; over water they become a boardwalk."""
        for x, z in self.road:
            here = self.get((x, 0, z))
            if here is None:
                continue
            self.put(x, 0, z, plank if here in self.LIQUIDS else paint(mix, x, 0, z) if here in self.SOFT else here)
            for y in range(1, 4):
                if not base_name(self.get((x, y, z), '')).endswith(('_slab', '_stairs')):
                    self.clear(x, y, z)
        for (x, z), h in self.ground.items():
            if h == 0 and 0 < self.near[(x, z)] <= 1 and dice(x, 5, z) < loose and self.get((x, 0, z)) in self.SOFT:
                self.put(x, 0, z, paint(mix, x, 0, z))

    def bank(self, x, y, z, r, b, squash=0.75):
        """A boulder, sunk a little, that leaves the roads alone."""
        for dx in range(-math.ceil(r), math.ceil(r) + 1):
            for dz in range(-math.ceil(r), math.ceil(r) + 1):
                if (x + dx, z + dz) not in self.ground or self.near[(x + dx, z + dz)] < 1:
                    continue
                for dy in range(-1, math.ceil(r) + 1):
                    if math.hypot(dx, dy / squash, dz) + (dice(x + dx, dy, z + dz, 5) - 0.5) * 0.5 <= r:
                        self.put(x + dx, y + dy, z + dz, paint(b, x + dx, y + dy, z + dz))

    def spare(self, x, z, r=0.5):
        """True where there is ground and no road within r."""
        return (x, z) in self.ground and self.near[(x, z)] > r


# ------------------------------------------------------------------- things every island may use

def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:                                       # never past the island's own edge, where the unseen fence stands
                continue
            w.put(x, 0, z, paint(floor, x, 0, z))
            for y in range(1, height + 1):
                w.clear(x, y, z)


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in."""
    for x, y, z in w.pois:
        w.clear(x, y, z)
        w.clear(x, y + 1, z)


def sites(w, n, r, span=14, tries=900, apart=0.0, taken=()):
    """Up to n spots of radius r that leave the roads and docks free, none closer than {apart} to another."""
    out = []
    for _ in range(tries):
        if len(out) >= n:
            break
        x, z = w.r.randint(-span, span), w.r.randint(-span, span)
        if math.hypot(x, z) + r <= span + 3 and clear_of(w, x, z, r) and (x, z) in w.ground \
                and all(math.hypot(x - a, z - b) >= r + c + apart for a, b, c in list(taken) + out):
            out.append((x, z, r))
    return out


def wind(w, cx, cz, inner, outer, start, turn, low, high, slab, rail=None, light=None):
    """A stair of slabs winding round (cx, cz) from height low to height high; it may go round more than once."""
    for x in range(-int(outer) - 2, int(outer) + 3):
        for z in range(-int(outer) - 2, int(outer) + 3):
            d, a = math.hypot(x, z), (math.degrees(math.atan2(z, x)) - start) % 360
            while a <= turn:
                s = low + round((high - low) * a / turn * 2) / 2
                if inner < d <= outer:
                    w.deck(cx + x, cz + z, s, slab)
                elif rail and outer < d <= outer + 1 and s > low + 1 and a < turn - 24:
                    y = math.ceil(s)
                    w.put(cx + x, y - 1, cz + z, f'{slab}_slab[type=top]')
                    w.put(cx + x, y, cz + z, rail)
                    if light and int(a) % 45 < 6:
                        w.put(cx + x, y + 1, cz + z, light)
                a += 360


def climb(w, cells, low, slab, step=0.5, across=(0, 1), prop=None):
    """A flight of slabs over these cells, each {step} higher than the last; {across} widens it to the side, {prop} fills beneath it."""
    s = low
    for x, z in cells:
        for px, pz in ((x, z), (x + across[0], z + across[1])):
            w.deck(px, pz, s, slab)
            y = math.ceil(s) - 2
            while prop and y > -6 and (px, y, pz) not in w:
                w.put(px, y, pz, paint(prop, px, y, pz))
                y -= 1
        s += step


def line(x0, z0, x1, z1):
    """The cells from one place to another, along x or along z."""
    n = max(abs(x1 - x0), abs(z1 - z0), 1)
    return [(x0 + (x1 - x0) * i // n, z0 + (z1 - z0) * i // n) for i in range(n + 1)]


def post(w, x, z, pole='sandstone_wall', h=2, light='lantern', foot=None):
    """A lamp on a post, where there is ground for it off the road."""
    if not w.spare(x, z):
        return
    y = w.top(x, z)
    if y > w.ground[(x, z)] + 1:                                             # something stands here, or hangs over it
        y = w.ground[(x, z)]
        if any((x, k, z) in w for k in range(y + 1, y + h + 3)):
            return
    if foot:
        w.put(x, y + 1, z, foot)
    w.column(x, z, y + 1 + bool(foot), y + h, pole)
    w.put(x, y + h + 1, z, light)


NOT_SOLID = ('_slab', '_stairs', '_leaves', '_carpet', '_fence', '_wall', 'lantern', 'chain', '_pane', 'iron_bars', 'end_rod', 'lightning_rod', '_banner',
             'ladder', 'bell', 'water', 'lava', 'barrier', 'candle', 'bamboo', 'lily_pad', 'pink_petals')


def connect(w):
    """Joins fences, walls, panes and bars to what is beside them: the structures are placed with their shapes as they are written."""
    def solid(b):
        return b is not None and base_name(b) not in CROSS and not base_name(b).endswith(NOT_SOLID)

    def kin(n):
        return 'fence' if n.endswith('_fence') else 'pane' if n.endswith(('_pane', 'iron_bars')) else 'wall' if n.endswith('_wall') else None

    for (x, y, z), b in list(w.items()):
        family = kin(b)
        if not family:
            continue
        above, joined = w.get((x, y + 1, z)), {}
        for side, (dx, dz) in SIDES.items():
            n = w.get((x + dx, y, z + dz))
            other = kin(base_name(n)) if n else None
            joined[side] = solid(n) or other == family or {other, family} == {'pane', 'wall'}
        parts = [f'{s}=true' for s, on in joined.items() if on]
        if family == 'wall':
            straight = joined['north'] == joined['south'] and joined['east'] == joined['west'] and joined['north'] != joined['east']
            tall = solid(above) or above is not None and kin(base_name(above)) == 'wall'
            up = not straight or above is not None and base_name(above) not in CROSS
            parts = [f'{s}={"tall" if tall else "low"}' for s, on in joined.items() if on] + [f'up={"true" if up else "false"}']
        if parts:
            w[(x, y, z)] = f'{b}[{",".join(parts)}]'


def canopy(w, x, z, y, r, stripe, plain, pole='spruce_fence', light='lantern'):
    """An awning of striped wool on four poles, a lantern under it."""
    for sx in (-r, r):
        for sz in (-r, r):
            foot = w.top(x + sx, z + sz)
            w.column(x + sx, z + sz, (foot if foot is not None and foot < y else 0) + 1, y - 1, pole)
    for k in range(r + 1):
        for dx in range(k - r, r - k + 1):
            for dz in range(k - r, r - k + 1):
                w.setdefault((x + dx, y + (k + 1) // 2, z + dz), stripe if dx % 2 == 0 else plain)
    w.put(x, y - 1, z, light)


def palm(w, x, z, h, lean=(0.0, 0.0), leaf='jungle_leaves', y=None):
    """A palm: a trunk that leans and curves, eight drooping fronds."""
    y = w.top(x, z) if y is None else y
    tx, tz = x, z
    for k in range(1, h + 1):
        nx, nz = round(x + lean[0] * (k / h) ** 2), round(z + lean[1] * (k / h) ** 2)
        w.put(nx, y + k, nz, 'jungle_log' if k % 3 else 'stripped_jungle_log')
        if (nx, nz) != (tx, tz):                                             # no gap where it steps sideways
            w.put(tx, y + k, tz, 'jungle_log')
        tx, tz = nx, nz
    top = y + h
    w.put(tx, top + 1, tz, leaf)
    for i, (dx, dz) in enumerate(((1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1), (0, -1), (1, -1))):
        drops = (1, 1, 0, -1, -2) if i % 2 == 0 else (1, 0, -1)
        for k, drop in enumerate(drops, 1):
            w.setdefault((tx + dx * k, top + drop, tz + dz * k), leaf)
            if k < 3:
                w.setdefault((tx + dx * k, top + drop - 1, tz + dz * k), leaf)
    for dx, dz in ((1, 0), (0, 1)):
        w.put(tx + dx, top - 1, tz + dz, 'brown_terracotta')


def pillar(w, x, z, y, h, broken=False, block='cut_sandstone'):
    """A column with a foot and a head, or what is left of one."""
    w.put(x, y, z, 'chiseled_sandstone')
    w.column(x, z, y + 1, y + h - 1, block)
    w.put(x, y + h, z, 'smooth_sandstone_slab[type=bottom]' if broken else 'chiseled_sandstone')


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: a caravan's striped awnings and tents, a sun stone on a plinth, and the way home behind them."""
    w = Dune(1401, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]],
             shape=lobes(20, 5, 0.07, 90), relief=lambda x, z, k: 2.4 * k * noise(x, z, 5, 7),
             skin=['smooth_sandstone', 'smooth_sandstone', 'white_terracotta', 'coarse_dirt'])
    w.scatter(SCRUB, 60, within=20)
    pad(w, -13, -7, -12, -6, ['orange_terracotta', 'terracotta'])
    canopy(w, -10, -9, 4, 3, 'orange_wool', 'white_wool')
    pad(w, 7, 13, -12, -6, ['yellow_terracotta', 'white_terracotta'])
    canopy(w, 10, -9, 5, 3, 'white_wool', 'red_wool')
    for x, z, wool in ((-12, 7, 'yellow_wool'), (-11, 14, 'orange_wool')):   # two sleeping tents
        pad(w, x - 3, x + 3, z - 3, z + 3, ['packed_mud', 'coarse_dirt'])
        for dx in range(-2, 3):
            for k, half in enumerate((2, 1, 0)):
                w.put(x + dx, 1 + k, z - half, wool if dx % 2 else 'white_wool')
                w.put(x + dx, 1 + k, z + half, wool if dx % 2 else 'white_wool')
    pad(w, 8, 14, 7, 13, ['smooth_sandstone', 'yellow_terracotta'], height=14)
    for r, y in ((2.2, 1), (1.4, 2)):                                        # the sun stone
        w.round(11, 10, y, r, ['cut_sandstone', 'smooth_sandstone'])
    w.column(11, 10, 3, 5, 'chiseled_sandstone')
    for a in range(0, 360, 6):
        w.put(11 + round(2.6 * math.cos(math.radians(a))), 8 + round(2.6 * math.sin(math.radians(a))), 10, 'yellow_terracotta')
    for a in range(0, 360, 45):
        w.put(11 + round(4 * math.cos(math.radians(a))), 8 + round(4 * math.sin(math.radians(a))), 10, 'orange_terracotta')
    w.fill(10, 12, 7, 9, 10, 10, 'cut_sandstone')
    w.put(11, 8, 10, LAMP)
    for x, z in ((-3, -3), (4, -3), (-4, 8), (4, 8)):
        post(w, x, z, h=3, foot='cut_sandstone')
    w.pave(['packed_mud', 'packed_mud', 'terracotta'])
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'cut_sandstone' if z > 9 and (abs(x) == 2 or z == 10) else 'orange_terracotta' if z > 9 else 'packed_mud')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two sandstone posts at the south end
        w.column(x, 14, 1, 4, 'cut_sandstone')
        w.put(x, 1, 14, 'chiseled_sandstone')
        w.put(x, 5, 14, LAMP)
        w.put(x, 6, 14, 'cut_sandstone')
        w.put(x, 4, 15, 'orange_wall_banner[facing=south]')
        w.put(x, 4, 13, 'orange_wall_banner[facing=north]')
    for x in range(-4, 5):
        w.put(x, 7, 14, 'sandstone_slab[type=bottom]' if abs(x) == 4 else 'smooth_sandstone' if x % 2 else 'cut_sandstone')
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def minaret(w, x, z, y, h, r, cap='orange_terracotta'):
    """A round tower with bands, a gallery and an onion dome."""
    for k in range(h):
        rr = r - 0.6 * k / h
        course = 'cut_sandstone' if k % 6 == 0 else 'orange_terracotta' if k % 6 == 1 and k > 3 else SAND[:3]
        w.round(x, z, y + k, rr, course)
        if k % 6 == 4 and k > 3:
            for dx, dz in SIDES.values():
                w.put(x + round(dx * rr), y + k, z + round(dz * rr), GLOW)
    w.round(x, z, y + h, r + 0.8, 'cut_sandstone')
    w.round(x, z, y + h + 1, r + 0.8, 'sandstone_wall', inner=r - 0.2)
    w.round(x, z, y + h + 1, r - 1, LAMP)
    w.round(x, z, y + h + 2, r - 1, LAMP)
    for k, rr in enumerate((r - 0.2, r + 0.3, r, r - 0.9, r - 1.9)):
        if rr >= 0:
            w.round(x, z, y + h + 3 + k, rr, [cap, 'yellow_terracotta', cap])
    top = w.top(x, z)
    w.column(x, z, top + 1, top + 2, 'sandstone_wall')


def sand_palace():
    """A terraced palace: a pillared hall runs through its foot, a grand stair climbs to an open court, and a throne stands under the arch."""
    c = 17
    ring = [(0, -c), (c, -c), (c, 0), (c, c), (0, c), (-c, c), (-c, 0), (-c, -c), (0, -c)]
    w = Dune(1402, paths=[ring] + [[(D * dx, D * dz), (c * dx, c * dz)] for dx, dz in SIDES.values()] + [[(-D, 0), (D, 0)]], shape=box(21.5, 21.5, 7),
             skin=['smooth_sandstone', 'smooth_sandstone', 'white_terracotta', 'orange_terracotta'], depth=17, step=3, ragged=0.1,
             bands=layered(['sandstone', 'sandstone', 'cut_sandstone', 'orange_terracotta', 'smooth_sandstone', 'smooth_sandstone'], warp=1))
    w.scatter(SCRUB, 40, within=22)

    def wall(x, y, z):
        if y in (4, 8):
            return 'cut_sandstone'
        return 'orange_terracotta' if y in (3, 7) else 'smooth_sandstone' if y in (1, 5) else grain(['sandstone', 'smooth_sandstone', 'cut_sandstone'], x, y, z)

    w.fill(-14, 14, 1, 4, -14, 14, wall)                                     # the lower terrace, and the court's
    w.fill(-11, 11, 5, 8, -14, 7, wall)
    for k in range(-12, 13):                                                 # a blind arcade round the foot
        for x, z in ((k, -14), (k, 14), (-14, k), (14, k)):
            if k % 4 and not (z == 14 and abs(x) < 5):
                w.clear(x, 1, z)
                if k % 4 == 2:
                    w.clear(x, 2, z)
                    w.put(x, 3, z, GLOW)
    for x in range(-14, 15):                                                 # gardens on the terrace
        for z in range(-14, 15):
            if max(abs(x), abs(z)) in (12, 13) and (abs(x) > 11 or z > 7) and abs(x) > 5:
                w.put(x, 4, z, 'moss_block' if dice(x, 4, z) < 0.6 else 'coarse_dirt')
                if dice(x, 5, z) < 0.35:
                    w.put(x, 5, z, 'short_grass')
            if max(abs(x), abs(z)) == 14 and abs(x) > 4:
                w.put(x, 5, z, 'cut_sandstone' if (x + z) % 4 == 0 else 'sandstone_wall')
    w.fill(-10, 10, 0, 0, -10, 5, lambda x, y, z: 'orange_terracotta' if (x + z) % 4 == 0 else 'white_terracotta' if (x - z) % 4 == 0 else 'smooth_sandstone')
    w.carve(-10, 10, 1, 6, -10, 5)                                           # the hall under the court
    turned = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}
    for x in (-8, -4, 4, 8):
        for z in (-8, -4, 4):
            w.column(x, z, 1, 6, 'cut_sandstone')
            w.put(x, 1, z, 'chiseled_sandstone')
            w.put(x, 5, z, LAMP)
            for side, (dx, dz) in SIDES.items():
                w.put(x + dx, 6, z + dz, f'smooth_sandstone_stairs[facing={turned[side]},half=top]')
    for x in (-14, 11):
        w.fill(x, x + 3, 0, 0, -1, 2, 'orange_terracotta')
        w.carve(x, x + 3, 1, 3, -1, 2)
    for x in (-15, 15):                                                      # porches over the hall's doors
        for z in (-2, 3):
            w.column(x, z, 1, 4, 'cut_sandstone')
            w.put(x, 5, z, LAMP)
    for z in range(7, 15):                                                   # the grand stair
        y = 15 - z
        w.fill(-4, 4, 1, y, z, z, wall)
        for x in range(-3, 4):
            w.put(x, y, z, 'cut_sandstone' if x == 0 else 'smooth_sandstone_stairs[facing=north]' if abs(x) == 1 else 'sandstone_stairs[facing=north]')
        w.carve(-4, 4, y + 1, y + 6, z, z)
        for x in (-4, 4):
            w.put(x, y + 1, z, 'cut_sandstone' if z % 3 == 1 else 'sandstone_wall')
            if z % 3 == 1:
                w.put(x, y + 2, z, 'lantern')
    for x in range(-11, 12):                                                 # the court: a sun laid in the floor
        for z in range(-14, 7):
            w.carve(x, x, 9, 14, z, z)
            d, a = math.hypot(x, z + 3), math.degrees(math.atan2(z + 3, x)) % 45
            w.put(x, 8, z, LAMP if d < 0.5 else 'yellow_terracotta' if d < 2.6 else 'orange_terracotta' if d < 7 and 12 < a < 33 else
                  'smooth_sandstone' if d < 7 else 'red_terracotta' if d < 8 else 'cut_sandstone')
    for z in range(-10, 7):
        for x in (-11, 11):
            w.put(x, 9, z, 'cut_sandstone' if z % 4 == 2 else 'sandstone_wall')
            if z % 4 == 2:
                w.put(x, 10, z, 'lantern')
    for x in list(range(-10, -4)) + list(range(5, 11)):
        w.put(x, 9, 7, 'sandstone_wall')

    def facade(x, y, z):
        if y in (13, 19):
            return 'orange_terracotta'
        if y in (14, 20) or abs(x) in (4, 10):
            return 'cut_sandstone'
        return 'chiseled_sandstone' if y == 22 else grain(['smooth_sandstone', 'sandstone', 'smooth_sandstone'], x, y, z)

    w.fill(-11, 11, 9, 22, -14, -12, facade)                                 # the palace front, with its great arch
    for y in range(9, 19):
        half = 3 if y < 15 else (3, 2, 1, 0)[y - 15]
        for x in range(-half, half + 1):
            w.carve(x, x, y, y, -13, -12)
            w.put(x, y, -14, 'red_terracotta' if (x + y) % 2 else 'orange_terracotta')
        for x in (-half - 1, half + 1):
            w.put(x, y, -12, 'yellow_terracotta')
    for sx in (-7, 7):                                                       # a window either side, lit from behind
        for y in range(9, 19):
            for x in range(sx - 1, sx + 2):
                if y not in (13, 14) and not (y in (12, 18) and x != sx):
                    w.clear(x, y, -12)
                    w.put(x, y, -13, GLOW if y in (11, 17) and x == sx else 'terracotta')
    for x in range(-11, 12, 2):
        w.put(x, 23, -12, 'cut_sandstone')
        w.put(x, 23, -14, 'cut_sandstone')
    w.fill(-2, 2, 9, 9, -13, -12, 'cut_sandstone')                           # the throne
    w.fill(-1, 1, 10, 14, -13, -13, 'gold_block')
    w.put(0, 15, -13, LAMP)
    w.fill(-1, 1, 10, 10, -12, -12, 'smooth_red_sandstone')
    w.put(0, 10, -12, 'smooth_red_sandstone_stairs[facing=north]')
    for x in (-1, 1):
        w.put(x, 11, -12, 'sandstone_wall')
    for k in range(5):                                                       # the dome over the arch
        w.round(0, -12, 20 + k, 2.4 + k * 0.5, 'smooth_sandstone' if k % 2 else 'cut_sandstone')
    for k, rr in enumerate((4.2, 4.9, 5.0, 4.8, 4.2, 3.4, 2.4, 1.4, 0.4)):
        w.round(0, -12, 25 + k, rr, lambda x, y, z: 'yellow_terracotta' if int((math.degrees(math.atan2(z + 12, x)) + 360) // 30) % 2 else 'orange_terracotta')
    w.column(0, -12, 34, 35, 'gold_block')
    w.put(0, 36, -12, 'end_rod')
    for x in (-12, 12):
        minaret(w, x, -12, 1, 27, 2.6)
        minaret(w, x, 10, 5, 13, 1.9, cap='red_terracotta')
        palm(w, x, 3, 5, (0.0, 1.0), y=4)
    w.pave(['cut_sandstone', 'smooth_sandstone', 'orange_terracotta'])
    w.pois = [(0, 9, -3), (0, 1, 0)]
    keep_clear(w)
    return w


def oasis():
    """A deep pool in a ring of green, a boardwalk to an islet with an awning, leaning palms and a spring high on a rock."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 18)]

    def skin(x, y, z):
        d = math.hypot(x, z) + (noise(x, z, 12, 5) - 0.5) * 5
        return 'moss_block' if d < 10 else 'grass_block' if d < 13 else 'coarse_dirt' if d < 14.5 else grain(SAND, x, y, z)

    w = Dune(1403, paths=[ring] + [[(D * dx, D * dz), (12 * dx, 12 * dz)] for dx, dz in SIDES.values()] + [[(-12, 0), (12, 0)]],
             shape=discs((-7, -9, 13), (9, -8, 13.5), (0, 0, 15.5), (-11, 9, 9), (9, 11, 11)), skin=skin, ragged=0.3,
             relief=lambda x, z, k: 4.5 * k * noise(x, z, 9, 5) * (math.hypot(x, z) > 13), depth=15)
    w.scatter(['short_grass'] * 6 + ['fern', 'fern', 'dandelion', 'blue_orchid'], 110, on={'grass_block', 'moss_block'})
    w.scatter(SCRUB, 40, within=22)
    for x in range(-11, 12):                                                 # the pool, deeper to the middle
        for z in range(-11, 12):
            d = math.hypot(x, z) + (noise(x, z, 22, 4) - 0.5) * 2.4
            if 3.2 < d <= 9:
                deep = 1 if d > 8 else 2 if d > 6.4 else 3
                w.carve(x, x, 1, 3, z, z)
                for k in range(deep):
                    w.put(x, -k, z, 'water')
                w.put(x, -deep, z, 'clay' if dice(x, 0, z) < 0.6 else 'packed_mud')
            elif d <= 3.2:
                w.carve(x, x, 1, 3, z, z)
                w.put(x, 0, z, 'moss_block')
    cx, cz = 14, -14                                                         # the spring rock, in three steps with a basin on each
    steps = (6.2, 6, 5.8, 5.6, 4.6, 4.4, 4.2, 4, 3.2, 3, 2.9, 2.8, 2.6)
    for y, r in enumerate(steps):
        for x in range(cx - 7, cx + 8):
            for z in range(cz - 7, cz + 8):
                if math.hypot(x - cx, z - cz) + (noise(x, z, 5 + y // 4, 3) - 0.5) * 1.6 <= r and w.spare(x, z, 1.5):
                    w.put(x, y, z, 'moss_block' if y in (3, 7, 12) and dice(x, y, z) < 0.6 else layered(ROCK + ['orange_terracotta'])(x, y, z))
    for x, y, z in ((cx, 12, cz), (cx - 3, 7, cz + 2), (cx - 4, 3, cz + 3)):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                d = math.hypot(dx, dz)
                if d <= 2.3 and w.spare(x + dx, z + dz, 1):
                    w.put(x + dx, y - 1, z + dz, 'sandstone')
                    w.put(x + dx, y, z + dz, 'water' if d <= 1.1 else 'moss_block' if dice(x + dx, y, z + dz) < 0.5 else 'mossy_cobblestone')
                    if d <= 1.1:
                        w.carve(x + dx, x + dx, y + 1, y + 4, z + dz, z + dz)
    for x, z, h, lean in ((-6, -9, 13, (4, 3)), (9, 6, 11, (-4, -2)), (-9, 6, 9, (3, -2)), (5, 9, 15, (-2, -4)), (-14, -9, 10, (-3, -2)), (8, -6, 8, (-2, 3)),
                          (-6, -15, 8, (-2, -1)), (14, 9, 8, (2, 2))):
        if w.spare(x, z, 0.9) and w.get((x, 0, z)) != 'water':
            palm(w, x, z, h, lean)
    canopy(w, 0, 0, 5, 2, 'light_blue_wool', 'white_wool')
    for x, z in ((-13, 12), (14, 14)):
        if (x, z) in w.ground:
            canopy(w, x, z, w.ground[(x, z)] + 5, 2, 'orange_wool', 'white_wool')
    for x in range(-9, 10):
        for z in range(-9, 10):
            if w.get((x, 0, z)) == 'water' and (x, z) not in w.road and dice(x, 9, z) < 0.09:
                w.put(x, 1, z, 'lily_pad')
    for x, z in ((-3, -10), (4, -10), (-4, 10), (10, 4), (-10, 4)):
        if w.get((x, 0, z)) != 'water':
            post(w, x, z, pole='jungle_fence')
    w.pave(['packed_mud', 'coarse_dirt', 'packed_mud'], plank='jungle_slab[type=top]')
    w.pois = [(-1, 1, 1), (-3, 1, 0)]
    keep_clear(w)
    return w


def clay_pits():
    """A square quarry stepping down through coloured clays, a crane over it, beehive kilns and bricks set out to dry."""
    def depth(x, z):
        return max(abs(x + z * 0.18), abs(z - x * 0.18))
    ring = [(-11, -10), (0, -11), (11, -10), (11, 0), (10, 11), (0, 11), (-11, 10), (-11, 0), (-11, -10)]
    levels = ['orange_terracotta', 'orange_terracotta', 'yellow_terracotta', 'light_gray_terracotta', 'red_terracotta', 'clay', 'clay']

    def skin(x, y, z):
        return levels[-y] if y < 0 else grain(['white_terracotta', 'light_gray_terracotta', 'white_terracotta', 'terracotta'], x, y, z)

    w = Dune(1404, paths=[ring] + [[(D * dx, D * dz), (11 * dx, 11 * dz)] for dx, dz in SIDES.values()], shape=lobes(20.5, 4, 0.17, 45), ragged=0.2, depth=17,
             relief=lambda x, z, k: -min(6, int((9.6 - depth(x, z)) / 1.4)) if depth(x, z) < 8.4 else 0, skin=skin,
             bands=lambda x, y, z: levels[min(6, max(0, -y))] if y > -7 else grain(['terracotta', 'stone', 'tuff', 'stone'], x, y, z))
    w.scatter(['dead_bush'] * 3 + ['brick_slab[type=bottom]', 'mud_brick_slab[type=bottom]'], 40, within=20)
    for x, z in ((-1, 0), (0, 0), (0, 1), (-1, 1), (-1, -1)):                # a puddle at the bottom
        w.put(x, -6, z, 'water')
        w.put(x, -7, z, 'clay')

    def kiln(cx, cz, r, h, stack):
        pad(w, cx - r - 1, cx + r + 1, cz - r - 1, cz + r + 1, ['bricks', 'packed_mud', 'bricks'], height=18)
        w.dome(cx, 1, cz, r, h, ['mud_bricks', 'bricks', 'mud_bricks', 'packed_mud'], shell=1.4)
        w.column(cx, cz, h, h + stack, 'bricks')
        for k in range(stack):
            for dx, dz in SIDES.values():
                if k < stack - 2 or k % 2:
                    w.put(cx + dx, h + k, cz + dz, 'mud_bricks' if k % 3 else 'bricks')
        out = -1 if cx > 0 else 1
        for k in range(r - 2, r + 2):                                        # its mouth, towards the pit
            for y in (1, 2):
                w.clear(cx + out * k, y, cz)
        w.round(cx, cz, 0, r - 1.6, 'orange_terracotta')
        w.put(cx, 1, cz, GLOW)

    for x, z, r, h, stack in ((-15, -15, 3, 5, 10), (15, -15, 3, 5, 7), (15, 15, 3, 5, 8)):
        assert (x, z) in w.ground, ('a kiln in the air', x, z)
        kiln(x, z, r, h, stack)
    for z0 in (12, 15, 18):                                                  # bricks drying on planks
        for x in range(-19, -11):
            if w.spare(x, z0, 1.5):
                w.put(x, 1, z0, 'spruce_slab[type=top]')
                w.put(x, 2, z0, 'brick_slab[type=bottom]' if x % 2 else 'mud_brick_slab[type=bottom]')
    w.fill(15, 16, 1, 13, -7, -6, lambda x, y, z: 'stripped_spruce_log' if (x + z) % 2 else 'spruce_log')    # the crane
    for k in range(-5, 17):
        x, z, y = 15 - k, round(-7 + max(0, k) * 0.42), 14 + max(0, k) // 6
        for dz in (0, 1):
            w.put(x, y, z + dz, 'spruce_planks')
        if k % 5 == 0:
            w.put(x, y + 1, z, 'spruce_fence')
    for k in (6, 12):
        w.line((15, 18, -7), (15 - k, 14 + k // 6, round(-7 + k * 0.42)), 'spruce_fence')
    w.column(15, -7, 14, 18, 'spruce_log')
    w.fill(18, 20, 11, 13, -8, -6, ['stone', 'tuff', 'stone'])
    w.column(1, -1, 1, 15, 'chain')
    w.fill(0, 2, -2, 0, -2, 0, lambda x, y, z: 'stripped_spruce_wood' if y < 0 else grain(['clay', 'light_gray_terracotta'], x, y, z))
    for x, z in ((-8, -13), (9, 9), (-5, 14), (5, -14), (-14, 5), (14, 5)):
        post(w, x, z, pole='spruce_fence')
    for x, z in ((-4, -5), (6, 5), (4, -6), (-6, 4)):
        w.put(x, w.top(x, z) + 1, z, 'lantern')
    w.pave(['packed_mud', 'terracotta', 'packed_mud', 'coarse_dirt'])
    w.pois = [(3, w.ground[(3, 1)] + 1, 1), (0, 1, -11)]
    keep_clear(w)
    return w


def termite_mounds():
    """Fluted towers of dried mud, the greatest of them hollow at the foot where the roads cross in a lit chamber."""
    w = Dune(1405, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=lobes(19, 7, 0.09, 12), ragged=0.42, depth=16,
             relief=lambda x, z, k: 2.6 * k * noise(x, z, 6, 6), skin=['orange_terracotta', 'orange_terracotta', 'yellow_terracotta', 'terracotta', 'coarse_dirt'],
             bands=layered(['orange_terracotta', 'terracotta', 'red_terracotta', 'terracotta', 'brown_terracotta'], 2, 2))
    w.scatter(['dead_bush'] * 6 + ['short_grass', 'mud_brick_slab[type=bottom]'], 60, within=20)

    def mound(cx, cz, y0, h, r, seed):
        mix = ['gray_terracotta', 'brown_terracotta', 'packed_mud', 'packed_mud', 'terracotta', 'white_terracotta']
        for y in range(y0, y0 + h):
            t = (y - y0) / h
            for x in range(cx - math.ceil(r) - 2, cx + math.ceil(r) + 3):
                for z in range(cz - math.ceil(r) - 2, cz + math.ceil(r) + 3):
                    a, d, wide = math.atan2(z - cz, x - cx), math.hypot(x - cx, z - cz), r * (1 - t) ** 0.62
                    flute = 1 + 0.17 * math.cos(6 * a + seed + y * 0.12) * (1 - t * 0.5) + 0.1 * (dice(x, y // 2, z, seed) - 0.5)
                    if d <= wide * flute + 0.25:
                        hole = dice(x, y, z, seed + 9) < 0.035 and y > y0 + 2 and d > wide - 1
                        w.put(x, y, z, GLOW if hole else ramp(mix, t, x, y, z, 1.0))

    for dx, dz, h, r in ((0, 0, 25, 8.2), (6, 5, 15, 4.4), (-5, 6, 12, 4.2), (4, -6, 18, 4.4), (-6, -4, 14, 4.0)):
        mound(dx, dz, 1, h, r, h)
    for x in range(-13, 14):                                                 # the chamber and its four ways in
        for z in range(-13, 14):
            d = math.hypot(x, z)
            if d <= 5.4:
                w.carve(x, x, 1, 7 - int(d / 2), z, z)
                w.put(x, 0, z, grain(['orange_terracotta', 'packed_mud', 'red_terracotta'], x, 0, z, 3, 2))
            elif -1 <= x <= 2 or -1 <= z <= 2:
                off = x if abs(z) > abs(x) else z
                w.carve(x, x, 1, 4 if off in (0, 1) else 3, z, z)
    for x, y, z in ((3, 6, 3), (-3, 6, -3), (3, 6, -3), (-3, 6, 3)):
        w.put(x, y, z, GLOW)
    for x, z, r in sites(w, 8, 1.7, span=17, apart=2.0, taken=((0, 0, 9), (4, -6, 5), (6, 5, 5))):
        mound(x, z, w.ground[(x, z)] + 1, w.r.randint(7, 14), 1.8 + w.r.random(), x * z)
    w.pave(['packed_mud', 'brown_terracotta', 'packed_mud'])
    w.pois = [(3, 1, 3), (-3, 1, -2)]
    keep_clear(w)
    return w


def saguaro(w, x, z, h, r, arms, flower='magenta_wool'):
    """A ribbed column cactus of green concrete with arms, in flower."""
    y = w.top(x, z)

    def rib(a, b, c):
        return 'green_concrete' if (a + c) % 2 else 'green_terracotta'

    def stem(cx, cz, y0, y1, rr):
        for k in range(y0, y1 + 1):
            w.round(cx, cz, k, rr if k < y1 else max(0, rr - 1), rib)
        for dx in range(-1, 2):
            for dz in range(-1, 2):
                if (dx, dz) == (0, 0) or rr > 1 and dice(cx + dx, y1, cz + dz) < 0.45:
                    w.put(cx + dx, y1 + 1, cz + dz, flower)

    stem(x, z, y + 1, y + h, r)
    for (dx, dz), at, long, up in arms:
        for k in range(1, long + 1):
            w.put(x + dx * k, y + at, z + dz * k, 'green_concrete')
            if r > 1:
                w.put(x + dx * k, y + at + 1, z + dz * k, 'green_terracotta')
        stem(x + dx * long, z + dz * long, y + at, y + at + up, 1 if r > 1 else 0)


def cactus_garden():
    """Raked ground round great cacti in flower: a saguaro as tall as a tower, prickly pears and striped barrels."""
    stones = ((0, 0), (12, -11), (-12, -11), (-11, 12), (12, 12))

    def skin(x, y, z):
        d = min(math.hypot(x - a, z - b) for a, b in stones)
        return ('smooth_sandstone', 'yellow_terracotta', 'smooth_sandstone', 'white_terracotta')[int(d) % 4]

    ring = [(round(8.5 * math.cos(math.radians(a))), round(8.5 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Dune(1406, paths=[ring] + [[(D * dx, D * dz), (8 * dx, 8 * dz)] for dx, dz in SIDES.values()], shape=lobes(20, 8, 0.12), ragged=0.04, skin=skin, depth=13)
    w.scatter(['dead_bush', 'smooth_sandstone_slab[type=bottom]'], 18, within=18)
    for x in range(-6, 7):                                                   # the middle bed
        for z in range(-6, 7):
            if math.hypot(x, z) <= 5.3 and w.near[(x, z)] > 0:
                w.put(x, 1, z, 'coarse_dirt' if math.hypot(x, z) <= 4.4 else 'mud_bricks')
    saguaro(w, 0, 0, 20, 2, (((1, 0), 8, 5, 7), ((-1, 0), 6, 5, 9), ((0, 1), 11, 4, 5), ((0, -1), 9, 5, 6)))

    def barrel(x, z, r, flower):
        y = w.top(x, z)
        for dy in range(0, int(2 * r) + 1):
            rr = r * math.sqrt(max(0.0, 1 - ((dy - r + 0.5) / (r + 0.3)) ** 2))
            w.round(x, z, y + 1 + dy, rr, lambda a, b, c: 'lime_terracotta' if int((math.degrees(math.atan2(c - z, a - x)) + 360) // 24) % 2 else 'green_concrete')
        top = w.top(x, z)
        w.put(x, top + 1, z, flower)
        for dx, dz in SIDES.values():
            w.put(x + dx, top, z + dz, flower)

    def pear(x, z, along):
        y = w.top(x, z) + 1
        for k, (ox, oy, r) in enumerate(((0, 2, 2.3), (-3, 5, 1.8), (2, 6, 2.1), (-1, 9, 1.6), (4, 9, 1.4))):
            def at(d):
                return (x + ox + d, z + k % 2) if along else (x + k % 2, z + ox + d)
            for d in range(-3, 4):
                for dy in range(-3, 4):
                    if math.hypot(d, dy) <= r + 0.2 and oy + dy >= 0:
                        w.put(at(d)[0], y + oy + dy, at(d)[1], 'lime_concrete' if (d + dy) % 3 else 'green_concrete')
            w.put(at(0)[0], y + oy + int(r) + 1, at(0)[1], ('pink_wool', 'red_wool', 'yellow_wool')[k % 3])

    barrel(12, -11, 3.0, 'yellow_wool')
    barrel(7, -13, 1.6, 'orange_wool')
    pear(-12, -11, True)
    pear(12, 12, False)
    saguaro(w, -11, 12, 12, 1, (((1, 0), 5, 3, 4), ((-1, 0), 4, 3, 5)), 'white_wool')
    saguaro(w, -14, 6, 6, 0, (((0, 1), 3, 2, 2),), 'pink_wool')
    saguaro(w, -6, 14, 8, 0, (((1, 0), 4, 2, 2), ((-1, 0), 3, 2, 3)), 'yellow_wool')
    barrel(7, 14, 1.6, 'magenta_wool')
    saguaro(w, 15, 6, 7, 0, (((1, 0), 3, 2, 3), ((0, 1), 4, 2, 2)), 'red_wool')
    for a in range(0, 360, 4):                                               # low walls that follow the edge of the garden
        t = math.radians(a)
        x, z = round(16.5 * math.cos(t)), round(16.5 * math.sin(t))
        if w.spare(x, z, 1.6) and w.get((x, 1, z)) is None and 14 < a % 90 < 76:
            w.put(x, 1, z, 'mud_bricks')
            w.put(x, 2, z, 'mud_brick_wall' if a % 20 else 'lantern')
    w.pave(['mud_bricks', 'packed_mud', 'mud_bricks'], loose=0)
    w.pois = [(8, 1, 1), (-8, 1, 0)]
    keep_clear(w)
    return w


def dig_camp():
    """Diggers' squares in a grid, and half out of the earth among them the head of a colossus with a gantry up its side."""
    w = Dune(1407, paths=[[(0, -D), (8, -13), (10, 0)], [(D, 0), (10, 0)], [(10, 0), (9, 9), (0, 11)], [(0, D), (0, 11)], [(0, 11), (-13, 10), (-14, 1), (-D, 0)]],
             shape=box(20.5, 19, 3), ragged=0.3, skin=lambda x, y, z: 'smooth_sandstone' if max(abs(x + 2), abs(z + 1)) < 11 else grain(['coarse_dirt', 'smooth_sandstone', 'smooth_sandstone', 'yellow_terracotta'], x, y, z),
             depth=16,
             relief=lambda x, z, k: k * (5.5 * math.exp(-((x + 14) ** 2 + (z + 15) ** 2) / 20) + 4.5 * math.exp(-((x - 15) ** 2 + (z - 13) ** 2) / 18)),
             bands=layered(['coarse_dirt', 'sandstone', 'sandstone', 'terracotta', 'sandstone', 'rooted_dirt'], 1, 2.5))
    w.scatter(SCRUB, 40, within=20)
    for i, x0 in enumerate((-12, -7, -2, 3)):                                # the squares, with paths of earth between them
        for j, z0 in enumerate((-11, -6, -1, 4)):
            low = 1 + (i * 5 + j * 3) % 3
            for x in range(x0, x0 + 4):
                for z in range(z0, z0 + 4):
                    if not w.spare(x, z, 1.3):
                        continue
                    step = min(low, 1 + (x - x0) + (z - z0))                 # one corner of each steps back up
                    w.carve(x, x, 1 - step, 6, z, z)
                    w.put(x, -step, z, 'sandstone' if step < low else grain(['coarse_dirt', 'packed_mud', 'terracotta'], x, step, z) if (i + j) % 3 else
                          'blue_terracotta' if max(abs(2 * (x - x0) - 3), abs(2 * (z - z0) - 3)) == 3 and (x + z) % 2 else 'orange_terracotta' if (x + z) % 2 else 'white_terracotta')
                    w.ground[(x, z)] = -step
    hx, hz = -3, -4                                                          # the colossus, looking south
    for y in range(-3, 14):
        for x in range(-7, 8):
            for z in range(-5, 6):
                hood = (x / (6.3 - max(0, y - 6) * 0.42)) ** 2 + ((z + 1) / 4.4) ** 2 <= 1 and y < 13
                face = abs(x) <= (3 if 1 <= y <= 9 else 2) and 2 <= z <= 3 + (1 <= y <= 9) and y <= 10
                lost = noise(x * 2 + 40, y * 2, 14, 3) > 0.8 and x > 2 and y > 6
                if not lost and (hood or face):
                    w.put(hx + x, y, hz + z, grain(['smooth_sandstone', 'cut_sandstone', 'smooth_sandstone', 'sandstone'], x, y, z, 3, 2) if face else
                          'blue_terracotta' if y % 3 == 0 else 'yellow_terracotta' if y % 3 == 1 else 'orange_terracotta')
    for sx in (-2, 1):                                                       # eyes, brow, nose, mouth, beard, the snake on the brow
        w.fill(hx + sx, hx + sx + 1, 7, 7, hz + 4, hz + 4, 'white_terracotta')
        w.put(hx + (1 if sx > 0 else -1), 7, hz + 4, 'black_terracotta')
        w.fill(hx + sx, hx + sx + 1, 8, 8, hz + 5, hz + 5, 'blue_terracotta')
    w.fill(hx, hx, 4, 7, hz + 5, hz + 5, 'cut_sandstone')
    w.fill(hx - 1, hx + 1, 2, 2, hz + 4, hz + 4, 'red_terracotta')
    w.fill(hx, hx, -3, 1, hz + 4, hz + 5, ['blue_terracotta', 'yellow_terracotta'])
    w.fill(hx, hx, 10, 13, hz + 4, hz + 4, 'gold_block')
    w.put(hx, 13, hz + 5, 'gold_block')
    w.carve(6, 7, 1, 12, -11, 3)                                             # the gantry: a stair on the east side and a walk behind the head
    climb(w, line(6, 3, 6, -10), 1, 'spruce', 0.5, (1, 0))
    for z in range(1, -10, -3):
        for x in (6, 7):
            for y in range(w.ground.get((x, z), 0) + 1, math.ceil(1 + (3 - z) * 0.5) - 1):
                w.put(x, y, z, 'spruce_fence')
    for x in range(-11, 8):
        for z in (-11, -10):
            w.deck(x, z, 7.5, 'spruce')
            if x % 4 == 0:
                for y in range(w.ground.get((x, z), 0) + 1, 7):
                    w.put(x, y, z, 'spruce_fence')
        w.put(x, 7, -12, 'spruce_slab[type=top]')
        w.put(x, 8, -12, 'spruce_fence')
        if x % 4 == 0:
            w.put(x, 9, -12, 'lantern')
    for x, z, a, b in ((15, -11, 'white_wool', 'yellow_wool'), (-11, 16, 'white_wool', 'light_gray_wool'), (15, 7, 'orange_wool', 'white_wool')):
        if (x, z) in w.ground:
            canopy(w, x, z, w.ground[(x, z)] + 5, 2, a, b)
    for x, z, h in ((14, -12, 2), (14, -11, 1), (-12, 15, 1), (13, 6, 2), (13, 7, 1), (-16, -6, 2), (-16, -7, 1)):    # crates
        if (x, z) in w.ground:
            y = w.ground[(x, z)]
            w.column(x, z, y + 1, y + h, 'stripped_spruce_wood')
    for x, z in ((8, 5), (-15, -4), (-7, 14), (4, 14), (13, -5)):
        post(w, x, z, pole='spruce_fence')
    w.pave(['packed_mud', 'coarse_dirt', 'packed_mud'])
    w.pois = [(0, 8, -11), (10, 1, 2)]
    keep_clear(w)
    return w


def buried_temple():
    """Only the tip of the pyramid and the gate still show; a stair goes down between the pylons to the hall below, columns and all."""
    ring = [(0, -16), (13, -14), (14, 0), (13, 14), (0, 14), (-13, 14), (-14, 0), (-13, -14), (0, -16)]

    def dune(x, z, k):
        return k * 5.5 * (0.5 + 0.5 * math.sin((x * 0.8 + z * 0.45) / 3.1 + 1.2 * math.sin(z / 6))) * (abs(x) > 8 or z > 14)

    w = Dune(1408, paths=[ring] + [[(D * dx, D * dz), (14 * dx, 14 * dz)] for dx, dz in SIDES.values()], shape=discs((0, 0, 20), (-12, -12, 9), (13, 13, 8)),
             relief=dune, ragged=0.22, depth=18, skin=lambda x, y, z: 'white_terracotta' if y > 3 else 'yellow_terracotta' if math.sin((x * 0.8 + z * 0.45) * 1.3 + 2 * math.sin(z / 6)) > 0.72 else 'smooth_sandstone')
    w.scatter(['dead_bush', 'sandstone_slab[type=bottom]', 'sandstone_wall'], 40, within=20)
    brick = ['cut_sandstone', 'sandstone', 'smooth_sandstone', 'cut_sandstone']
    for x in range(-9, 10):                                                  # the hall, a box of masonry inside the island
        for z in range(-12, 5):
            for y in range(-12, -1):
                if not (abs(x) == 9 or z in (-12, 4) or y in (-12, -11, -10, -2)):
                    w.clear(x, y, z)
                elif y == -10:
                    w.put(x, y, z, 'orange_terracotta' if abs(x) <= 1 else 'blue_terracotta' if abs(x) == 2 else 'white_terracotta' if (x + z) % 2 else 'smooth_sandstone')
                elif y == -5 and (abs(x) == 9 or z in (-12, 4)):
                    w.put(x, y, z, ('blue_terracotta', 'orange_terracotta', 'yellow_terracotta', 'chiseled_sandstone')[(x + z) % 4])
                else:
                    w.put(x, y, z, paint(brick, x, y, z))
    for x in (-6, -3, 3, 6):
        for z in (-9, -5, -1, 3) if abs(x) == 6 else (-9, -5, -1):
            w.column(x, z, -9, -3, 'cut_sandstone')
            w.put(x, -9, z, 'chiseled_sandstone')
            w.put(x, -4, z, LAMP)
            for dx, dz in SIDES.values():
                w.put(x + dx, -3, z + dz, 'sandstone_slab[type=top]')
    w.fill(-2, 2, -9, -9, -11, -9, 'cut_sandstone')                          # an altar, a gold sun behind it
    w.fill(-1, 1, -8, -8, -11, -10, 'smooth_red_sandstone')
    for x in range(-2, 3):
        for y in range(-8, -3):
            if math.hypot(x, y + 6) <= 2.3:
                w.put(x, y, -12, 'gold_block' if math.hypot(x, y + 6) <= 1.2 else 'orange_terracotta')
    w.fill(-1, 1, -9, -9, -8, -8, 'sandstone_stairs[facing=north]')
    for z in range(2, 13):                                                   # the stair down, open to the sky
        y = z - 12
        w.carve(-2, 2, y + 1, 4, z, z)
        for x in range(-2, 3):
            w.put(x, y, z, 'cut_sandstone' if z == 12 else 'smooth_sandstone_stairs[facing=south]' if abs(x) < 2 else 'sandstone_stairs[facing=south]')
            w.put(x, y - 1, z, 'sandstone')
        for x in (-3, 3):
            for k in range(y - 1, 1):
                w.put(x, k, z, paint(brick, x, k, z))
            w.put(x, 1, z, 'sandstone_wall' if z < 11 else 'cut_sandstone')
        if z % 3 == 0 and z < 11:
            for x in (-3, 3):
                w.put(x, min(0, y + 3), z, LAMP)
    for x in range(-3, 4):
        w.put(x, 0, 1, 'cut_sandstone')
        w.put(x, 1, 1, 'cut_sandstone')
    for sx in (-6, 6):                                                       # the pylons
        for y in range(1, 11):
            for x in range(-2, 3):
                for z in range(9, 13):
                    if (abs(x) < 2 or y < 6) and (z > 9 or y < 6):
                        w.put(sx + x, y, z, 'chiseled_sandstone' if y == 10 else 'orange_terracotta' if y in (4, 9) else paint(brick, sx + x, y, z))
        w.put(sx, 7, 13, 'orange_wall_banner[facing=south]')
        w.put(sx, 11, 11, LAMP)
    for x in range(-4, 5):
        for z in (10, 11, 12):
            w.put(x, 7, z, 'cut_sandstone')
            w.put(x, 8, z, 'blue_terracotta' if abs(x) == 1 else 'gold_block' if x == 0 else 'orange_terracotta')
        w.put(x, 9, 11, 'smooth_sandstone_slab[type=bottom]')
    for k in range(9):                                                       # the pyramid's tip, a corner of it gone
        half = 8 - k
        for x in range(-half, half + 1):
            for z in range(-half, half + 1):
                if x - z > 7 + k and dice(x // 2, k, z // 2) < 0.6 or w.near.get((x, z - 6), 0) < 1.4:
                    continue
                w.put(x, 1 + k, z - 6, 'gold_block' if k == 8 else 'terracotta' if k % 3 == 1 else paint(['orange_terracotta', 'cut_sandstone', 'orange_terracotta'], x, k, z))
    w.put(0, 10, -6, LAMP)
    for x, z, h in ((-17, -10, 6), (-17, -6, 3), (17, 9, 5), (9, 18, 4), (17, -11, 2), (-10, 7, 5), (10, 6, 3), (-17, 9, 4), (-6, 18, 3)):
        if w.spare(x, z):
            pillar(w, x, z, w.top(x, z) + 1, h, broken=h % 2 == 1)
    w.pave(['cut_sandstone', 'smooth_sandstone', 'packed_mud', 'smooth_sandstone'])
    w.pois = [(0, -9, -4), (0, 1, 14)]
    keep_clear(w)
    return w


def dry_riverbed():
    """A river went through here once: cracked mud between stepped banks, a plank bridge, and a trading boat left lying on its keel."""
    def e(x, z):
        return math.hypot(x - 24, z + 24) - 32 + 1.8 * math.sin((x + z) / 5)

    bed = cracks(['white_terracotta', 'calcite', 'white_terracotta', 'smooth_sandstone'], 'light_gray_terracotta', 4)

    def relief(x, z, k):
        off = abs(e(x, z))
        return -4 if off < 3.6 else -3 if off < 4.6 else -2 if off < 5.6 else -1 if off < 6.6 else 2.2 * k * noise(x, z, 3, 6)

    w = Dune(1409, paths=[[(0, D), (-4, 11), (-9, 9)], [(-D, 0), (-12, 5), (-9, 9)], [(0, -D), (5, -11), (7, -7)], [(D, 0), (11, -5), (7, -7)], [(-9, 9), (7, -7)]],
             shape=lambda x, z: math.hypot((x + z) / 1.414 / 23.5, (x - z) / 1.414 / 18.5), ragged=0.3, relief=relief, depth=15,
             skin=lambda x, y, z: bed(x, y, z) if y <= -3 else ('light_gray_terracotta', 'packed_mud', 'orange_terracotta')[y] if y < 0 else
             grain(['orange_terracotta', 'terracotta', 'coarse_dirt', 'coarse_dirt', 'packed_mud', 'grass_block'], x, y, z),
             bands=layered(['light_gray_terracotta', 'packed_mud', 'terracotta', 'sandstone', 'sandstone', 'coarse_dirt'], 1, 2))
    w.scatter(['dead_bush'] * 7 + ['short_grass'] * 2 + PEBBLES, 60, within=20)
    for x, z in w.road:                                                      # the bridge
        if w.ground.get((x, z), 0) < 0:
            w.put(x, 0, z, 'spruce_slab[type=top]')
    for (x, z), h in w.ground.items():                                       # its rails
        if h < 0 and 0 < w.near[(x, z)] <= 1 and x + z in (-1, 0, 1, 2, 3):
            w.put(x, 0, z, 'stripped_spruce_wood')
            w.put(x, 1, z, 'spruce_fence')
            if (x - z) % 8 == 0:
                w.column(x, z, h + 1, -1, 'spruce_log')
                w.put(x, 2, z, 'lantern')
    bx, bz = 12, 9                                                           # the boat, lying along the bed
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            u, v = (x - bx + z - bz) / 1.414, (z - bz - x + bx) / 1.414
            for y in range(-3, 5):
                rise = max(0.0, abs(u) - 4) * 0.9
                half = 2.9 * (1 - (abs(u) / 8.2) ** 2.4) * min(1.0, 0.45 + (y + 3) * 0.2) if abs(u) < 8.2 else 0
                lean = v + (y + 3) * 0.12
                if y < rise - 3 or y > rise * 0.7 or abs(lean) > half:
                    continue
                if abs(lean) <= half - 1.15 and y > rise - 2:
                    w.clear(x, y, z)
                elif noise(x * 2, z + y, 8, 2) < 0.86:
                    w.put(x, y, z, 'orange_terracotta' if y == 0 and abs(u) < 4 else ('dark_oak_planks', 'spruce_planks')[y % 2])
    w.column(bx, bz, -2, 11, 'stripped_spruce_log')
    for u in range(-6, 7):                                                   # its yard and what is left of the sail
        y, a, b = 9 + round(u * 0.45), bx + round(u * 0.72), bz + round(u * 0.72)
        w.put(a, y, b, 'spruce_log')
        for k in range(1, 8 - abs(u + 1)):
            if dice(a, k, b, 6) > 0.14 * k - 0.1:
                w.put(a, y - k, b, 'white_wool' if (u // 2) % 2 else 'orange_wool')
    w.put(bx, 12, bz, 'lantern')
    for x, z in ((-13, -10), (-15, 12), (14, -14)):                          # dead trees, boulders rolled smooth
        if w.spare(x, z, 2.4):
            y = w.ground[(x, z)]
            w.column(x, z, y + 1, y + 6, 'stripped_oak_log')
            for dx, dz, h in ((3, 1, 8), (-2, 2, 7), (1, -3, 9)):
                w.line((x, y + 4 + h % 3, z), (x + dx, y + h, z + dz), 'stripped_oak_wood')
    for x, z, r in ((-7, -10, 2.1), (-4, -7, 1.4), (3, 1, 1.5), (-9, -13, 1.6), (5, -14, 1.5), (13, -11, 2.0), (-14, 8, 1.8), (-6, 14, 2.0)):
        if (x, z) in w.ground:
            w.bank(x, w.ground[(x, z)] + 1, z, r, ['stone', 'smooth_sandstone', 'light_gray_terracotta'])
    for x, z in ((-7, 11), (9, -10), (-12, 9), (3, -12)):
        post(w, x, z, pole='spruce_fence')
    w.pave(['packed_mud', 'coarse_dirt', 'packed_mud', 'terracotta'])
    w.pois = [(5, w.ground[(5, 6)] + 1, 6), (-9, 1, 9)]
    keep_clear(w)
    return w


def sandstone_arch():
    """A red stone arch from one corner of the island to the other, high enough for a ship, and a butte to climb and look back at it."""
    w = Dune(1410, paths=[[(0, -D), (-2, -9), (0, 0)], [(D, 0), (9, 1), (0, 0)], [(0, D), (2, 9), (0, 0)], [(-D, 0), (-9, -1), (0, 0)]],
             shape=lambda x, z: min(math.hypot((x + z) / 1.414 / 23.5, (x - z) / 1.414 / 13.5), math.hypot(x - 11, z + 11) / 10.5, math.hypot(x, z) / 16), ragged=0.24,
             relief=lambda x, z, k: 2.4 * k * noise(x, z, 8, 5), skin=['smooth_red_sandstone', 'smooth_red_sandstone', 'orange_terracotta', 'terracotta', 'coarse_dirt'],
             bands=layered(RED, 2), top='smooth_red_sandstone', soil='red_sandstone', depth=17)
    w.scatter(['dead_bush'] * 5 + ['red_sandstone_slab[type=bottom]', 'smooth_red_sandstone_slab[type=bottom]', 'red_sandstone_wall'], 60, within=20)
    stone = layered(['red_sandstone', 'smooth_red_sandstone', 'orange_terracotta', 'orange_terracotta', 'smooth_red_sandstone', 'terracotta', 'cut_red_sandstone',
                     'white_terracotta'], 1, 2.6)
    for i in range(0, 181, 2):                                               # the arch
        t = math.radians(i)
        a, y0 = 15.2 * math.cos(t) / 1.414, 19.5 * math.sin(t) ** 0.8 - 1
        r = 2.4 + 2.6 * abs(math.cos(t)) ** 2.4
        for x in range(math.floor(a - r) - 1, math.ceil(a + r) + 2):
            for z in range(math.floor(a - r) - 1, math.ceil(a + r) + 2):
                for y in range(max(0, math.floor(y0 - r)), math.ceil(y0 + r) + 1):
                    if math.dist((x, y, z), (a, y0, a)) + (noise(x + y, z + y, 6, 3) - 0.5) * 1.1 <= r:
                        w.put(x, y, z, stone(x, y, z))
    cx, cz = 11, -11                                                         # the butte, with a stair worn round it
    w.carve(cx - 7, cx + 7, 1, 14, cz - 7, cz + 7)
    for y in range(0, 11):
        w.round(cx, cz, y, 4.6 + 0.5 * math.sin(y * 1.7) + (y > 8) * 0.5, stone if y < 10 else ['smooth_red_sandstone', 'orange_terracotta'])
    wind(w, cx, cz, 4.4, 6.6, 125, 310, 1, 11, 'smooth_red_sandstone')
    for a in range(110, 430, 40):
        x, z = cx + round(4 * math.cos(math.radians(a))), cz + round(4 * math.sin(math.radians(a)))
        w.put(x, 11, z, 'red_sandstone_wall')
        if a % 80 == 30:
            w.put(x, 12, z, 'lantern')
    for x, z, h in ((-11, 9, 8), (-15, 7, 4), (-8, 13, 5), (15, 5, 4), (5, -16, 3)):    # pinnacles
        if (x, z) in w.ground and clear_of(w, x, z, 1):
            for y in range(0, h + 1):
                w.round(x, z, w.ground[(x, z)] + y, 2.1 * (1 - y / h) ** 0.6 + 0.3, stone)
    for x, z in ((-4, -6), (6, 4), (-6, 3), (4, -5), (15, -4)):
        post(w, x, z, pole='red_sandstone_wall', foot='cut_red_sandstone', h=3)
    for s in (-1, 1):                                                        # lamps set in the arch's feet
        for y in (3, 6):
            for dx, dz in ((-1, 0), (0, -1), (1, 0), (0, 1)):
                x, z = s * 10, s * 10
                while (x + dx, y, z + dz) in w and abs(x) < 24 and abs(z) < 24:
                    x, z = x + dx, z + dz
                if (x, y, z) in w:
                    w.put(x, y, z, GLOW)
    w.pave(['terracotta', 'packed_mud', 'red_sandstone'])
    w.pois = [(11, 11, -11), (0, 1, 0)]
    keep_clear(w)
    return w


def mud_village():
    """Tall mud houses bristling with beams round a market cross, a tower with five horns, and a walk over the lane from roof to roof."""
    w = Dune(1411, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=box(20, 20, 3.2), ragged=0.12, depth=13, step=2,
             skin=['white_terracotta', 'smooth_sandstone', 'smooth_sandstone', 'yellow_terracotta'],
             bands=layered(['sandstone', 'packed_mud', 'packed_mud', 'terracotta', 'packed_mud', 'rooted_dirt'], 1, 2))
    w.scatter(['dead_bush'] * 3 + ['short_grass', 'mud_brick_slab[type=bottom]'], 30, within=19)

    def house(x0, x1, z0, z1, h, door, tint):
        mix = [tint, 'packed_mud', 'mud_bricks', tint]
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                rim = x in (x0, x1) or z in (z0, z1)
                for y in range(1, h + 1):
                    if rim or y == h:
                        w.put(x, y, z, 'mud_bricks' if not rim else grain(mix, x, y, z, 5, 2))
                    else:
                        w.clear(x, y, z)
                w.put(x, 0, z, 'orange_terracotta' if not rim and (x + z) % 2 else 'mud_bricks')
                if rim:
                    w.put(x, h + 1, z, 'mud_brick_wall' if (x + z) % 3 else 'packed_mud')
                if x in (x0, x1) and z in (z0, z1):
                    w.column(x, z, h + 1, h + 2, 'packed_mud')
                    w.put(x, h + 3, z, 'mud_brick_wall')
        for y in range(4, h, 3):                                             # beams through the walls
            for x in range(x0 + 2, x1, 3):
                for z in (z0 - 1, z1 + 1):
                    w.put(x, y, z, 'stripped_spruce_log[axis=z]')
            for z in range(z0 + 2, z1, 3):
                for x in (x0 - 1, x1 + 1):
                    w.put(x, y, z, 'stripped_spruce_log[axis=x]')
        dx, dz, side = door                                                  # a door two wide, three high
        a, b = SIDES[side]
        for k in (0, 1):
            x, z = (dx + k, dz) if b else (dx, dz + k)
            w.carve(x, x, 1, 3, z, z)
            w.carve(x + a, x + a, 1, 3, z + b, z + b)
        w.put((x0 + x1) // 2, h - 1, (z0 + z1) // 2, 'lantern')

    house(-14, -5, -14, -5, 9, (-9, -5, 'south'), 'terracotta')              # the great house and its tower
    for y in range(1, 25):
        half = 2 if y < 12 else 1
        w.fill(-12 - half, -12 + half, y, y, -12 - half, -12 + half, lambda x, y, z: grain(['packed_mud', 'terracotta', 'mud_bricks', 'packed_mud'], x, y, z, 6, 2))
        if y in (6, 11, 15, 19):
            for k in (-1, 1):
                for a, b, ax in ((k, half + 1, 'z'), (k, -half - 1, 'z'), (half + 1, k, 'x'), (-half - 1, k, 'x')):
                    w.put(-12 + a, y, -12 + b, f'stripped_spruce_log[axis={ax}]')
    for x, z, h in ((-12, -12, 28), (-13, -12, 26), (-11, -12, 26), (-12, -13, 26), (-12, -11, 26)):
        w.column(x, z, 25, h - 1, 'packed_mud')
        w.put(x, h, z, 'mud_brick_wall')
    for dx, dz in SIDES.values():
        w.put(-12 + dx, 22, -12 + dz, GLOW)
    house(5, 13, -13, -5, 5, (5, -9, 'west'), 'orange_terracotta')
    house(6, 13, 5, 13, 5, (6, 8, 'west'), 'packed_mud')
    w.fill(8, 12, 6, 9, 9, 12, lambda x, y, z: grain(['packed_mud', 'terracotta', 'mud_bricks'], x, y, z, 8, 2))    # an upper room, open to the roof
    w.carve(9, 11, 6, 8, 10, 11)
    w.carve(9, 10, 6, 7, 9, 9)
    w.put(10, 8, 11, 'lantern')
    for x in (8, 12):
        for z in (9, 12):
            w.put(x, 10, z, 'mud_brick_wall')
    house(-13, -6, 6, 13, 4, (-6, 9, 'east'), 'white_terracotta')
    w.dome(-10, 5, 10, 3, 4, ['white_terracotta', 'packed_mud', 'white_terracotta'])
    w.put(-10, 10, 10, 'mud_brick_wall')
    w.carve(14, 15, 1, 8, -14, -3)                                           # up the outside to the roof, and over the lane
    climb(w, line(14, -4, 14, -14), 1, 'mud_brick', 0.5, (1, 0), prop=MUD)
    w.carve(13, 13, 6, 9, -13, -11)
    for z in (-13, -12):
        w.put(13, 5, z, 'mud_bricks')
    w.carve(9, 10, 6, 9, -5, -5)
    w.carve(9, 10, 6, 9, 5, 5)
    for z in range(-4, 5):
        for x in (8, 9, 10, 11):
            w.put(x, 5, z, 'spruce_planks' if x in (9, 10) else 'spruce_slab[type=top]')
            w.carve(x, x, 6, 8, z, z)
        for x in (8, 11):
            w.put(x, 6, z, 'spruce_fence')
            if z in (-3, 3):
                w.put(x, 7, z, 'lantern')
    w.round(-4, 4, 1, 1.4, ['mud_bricks', 'packed_mud'])                     # the well
    w.put(-4, 1, 4, 'water')
    for x, z in ((-5, 3), (-3, 5)):
        w.column(x, z, 2, 3, 'spruce_fence')
    w.fill(-5, -3, 4, 4, 3, 5, 'spruce_slab[type=bottom]')
    for x, z, a in ((-3, -10, 'orange_wool'), (-3, 14, 'yellow_wool'), (4, 15, 'red_wool'), (3, -14, 'light_blue_wool')):    # market stalls
        for dz in (-1, 0, 1):
            w.put(x, 1, z + dz, 'stripped_spruce_wood' if dz else 'orange_terracotta')
            for k in (-1, 0, 1):
                w.put(x + k, 4 if k == 0 else 3, z + dz, a if dz % 2 == 0 else 'white_wool') if (x + k, z + dz) not in w.road else None
            w.column(x, z + dz, 2, 3, 'spruce_fence') if dz else None
        w.put(x, 3, z, 'lantern')
    w.pave(['packed_mud', 'coarse_dirt', 'mud_bricks'])
    w.pois = [(7, 6, -9), (10, 6, 7), (-9, 1, -8)]
    keep_clear(w)
    return w


def bone_field():
    """The skeleton of something vast: the road runs under its ribs, its skull lies to one side, one hand reaches out of the ground."""
    w = Dune(1412, paths=[[(-D, 0), (D, 0)], [(0, -D), (1, -9), (0, 0)], [(0, D), (-1, 9), (0, 0)]],
             shape=discs((-6, 0, 15), (8, -7, 14.5), (6, 9, 12.5), (-14, 10, 7.5), (0, 0, 17)), ragged=0.26, relief=lambda x, z, k: 2.8 * k * noise(x, z, 4, 7), depth=14,
             skin=cracks(['light_gray_terracotta', 'light_gray_terracotta', 'cyan_terracotta', 'packed_mud'], 'mud', 9, 6, 0.6),
             bands=layered(['light_gray_terracotta', 'cyan_terracotta', 'packed_mud', 'light_gray_terracotta', 'brown_terracotta'], 1, 3))
    w.scatter(['dead_bush'] * 2 + ['bone_block[axis=x]', 'bone_block[axis=z]', 'smooth_sandstone_slab[type=bottom]', 'quartz_slab[type=bottom]'], 34, within=20)
    bone = ['bone_block', 'calcite', 'bone_block', 'bone_block']

    def limb(points, r):
        for a, b in zip(points, points[1:]):
            n = int(math.dist(a, b) * 2) + 1
            for s in range(n + 1):
                p = [a[i] + (b[i] - a[i]) * s / n for i in range(3)]
                for x in range(math.floor(p[0]) - 1, math.floor(p[0]) + 3):
                    for y in range(math.floor(p[1]) - 1, math.floor(p[1]) + 3):
                        for z in range(math.floor(p[2]) - 1, math.floor(p[2]) + 3):
                            if math.dist((x, y, z), p) <= r and (y > 3 or (x, z) not in w.road):
                                w.put(x, y, z, grain(bone, x, y, z, 2, 2))

    for i, x in enumerate((-13, -10, -7, -4, 4, 7, 10)):                     # ribs, tallest in the middle
        r, high = (5, 6.6, 7.6, 8, 8, 7, 5.6)[i], (9, 11.5, 13, 13.5, 13.5, 12.5, 11)[i]
        for side in (-1, 1):
            limb([(x, high * math.sin(math.radians(a)) ** 0.8 - 1, 0.5 + side * (r + 0.6) * max(0.0, math.cos(math.radians(a))) ** 0.9) for a in range(0, 91, 10)], 0.85)
    spine = [(-14, 8, 0.5), (-10, 11, 0.5), (-4, 13, 0.5), (4, 13, 0.5), (10, 11, 0.5), (13, 10, -3), (13, 7, -7)]
    limb(spine, 1.25)
    limb([(-14, 8, 0.5), (-17, 7, 5), (-16, 4, 10), (-13, 1, 13), (-8, 0.5, 15)], 1.1)    # the tail
    for x in range(-12, 11, 2):
        y = w.top(x, 0)
        w.column(x, 0, y + 1, y + 1 + (x // 2) % 2, 'bone_block')
    sx, sz = 11, -11                                                         # the skull, looking west over its jaw
    for x in range(-7, 7):
        for y in range(0, 10):
            for z in range(-5, 6):
                brain = ((x - 2) / 4.4) ** 2 + ((y - 5) / 4.2) ** 2 + (z / 4.6) ** 2
                snout = -6 <= x <= 0 and abs(z) <= 2.6 + x * 0.12 and 3 <= y <= 6 + x * 0.25
                jaw = -6 <= x <= 1 and 0.6 < abs(z) <= 3 + x * 0.16 and y <= 1
                hollow = brain < 0.52 or snout and abs(z) < 1.2 and y == 4
                eye = math.hypot(x - 0.5, y - 5.5) < 1.6 and abs(z) >= 2.6
                if (brain <= 1 or snout or jaw) and not hollow and not eye and w.near.get((sx + x, sz + z), 0) > 0:
                    w.put(sx + x, y + 1, sz + z, grain(bone, x, y, z, 3, 2))
    for k in (0, 2, 4):
        for z in (-2, 2):
            w.put(sx - 6 + k, 3, sz + z, 'quartz_block')
    for z in (-2, 2):
        w.put(sx + 1, 6, sz + z, GLOW)
    for k, (dx, dz) in enumerate(((-4, 2), (-2, 4), (1, 4), (4, 2), (4, -2))):    # the hand
        limb([(11, 1, 11), (11 + dx, 5 + k % 2, 11 + dz), (11 + dx * 1.4, 7 + k % 3, 11 + dz * 1.3), (11 + dx * 1.2, 9 + k % 2, 11 + dz * 0.9)], 0.85)
    for x, z in ((-5, -11), (3, -6), (-9, 10), (4, 11), (-15, -5), (16, 5)):
        post(w, x, z, pole='birch_fence', foot='bone_block')
    w.pave(['white_terracotta', 'smooth_sandstone', 'white_terracotta'])
    w.pois = [(-6, 1, 0), (1, 1, -8)]
    keep_clear(w)
    return w


def painted_hills():
    """Bare hills striped like a painting, the road threading the valleys between them, one green tree on the highest."""
    ridges = (((-18, -6), (-5, -16), 11, 4.6), ((6, -14), (17, -7), 15, 5.4), ((8, 15), (15, 6), 10, 4.8), ((-16, 6), (-6, 9), 7, 4.4), ((-9, 9), (-5, 17), 12, 4.4))
    stripes = ['light_gray_terracotta', 'yellow_terracotta', 'yellow_terracotta', 'orange_terracotta', 'red_terracotta', 'white_terracotta', 'magenta_terracotta',
               'orange_terracotta', 'yellow_terracotta', 'red_terracotta', 'brown_terracotta', 'white_terracotta', 'orange_terracotta', 'yellow_terracotta',
               'red_terracotta', 'white_terracotta']

    def relief(x, z, k):
        h = 0.0
        for (ax, az), (bx, bz), high, wide in ridges:
            t = max(0.0, min(1.0, ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / ((bx - ax) ** 2 + (bz - az) ** 2)))
            d = math.hypot(x - ax - t * (bx - ax), z - az - t * (bz - az))
            gully = 1 + 0.16 * math.sin(t * 17 + d * 0.5) * min(1.0, d / 3)  # rain has cut the flanks
            h = max(h, high * (0.74 + 0.26 * math.sin(math.pi * t)) * math.exp(-(d / (wide * gully)) ** 2))
        return k * h * (0.9 + 0.2 * noise(x, z, 6, 4))

    def band(x, y, z):
        return stripes[int(y + 16 + noise(x, z, 9, 8) * 2.4) % len(stripes)]

    w = Dune(1413, paths=[[(0, -D), (3, -9), (0, 0)], [(D, 0), (9, 3), (0, 0)], [(0, D), (-3, 9), (0, 0)], [(-D, 0), (-9, -3), (0, 0)]],
             shape=discs((-11, -11, 10.5), (12, -11, 11), (12, 11, 9), (-11, 11, 11), (0, 0, 14)), ragged=0.24, relief=relief, press=(1, 3.4), skin=band, bands=band, depth=15)
    w.scatter(['dead_bush'], 26, within=20, on={'yellow_terracotta', 'terracotta'})
    x, z = max(w.ground, key=lambda p: w.ground[p])                          # the tree
    y = w.ground[(x, z)]
    w.put(x, y, z, 'coarse_dirt')
    w.column(x, z, y + 1, y + 3, 'acacia_log')
    w.line((x, y + 3, z), (x + 2, y + 6, z + 1), 'acacia_log')
    w.line((x, y + 3, z), (x - 2, y + 5, z - 1), 'acacia_log')
    for dx, dy, dz, r in ((2, 7, 1, 3), (-2, 6, -1, 2.4)):
        w.round(x + dx, z + dz, y + dy, r, 'acacia_leaves')
        w.round(x + dx, z + dz, y + dy + 1, r - 1.4, 'acacia_leaves')
    w.put(x + 3, y + 6, z, 'acacia_fence')
    w.put(x + 3, y + 5, z, 'lantern')
    for a, b in ((-3, -6), (5, 5), (-5, 4), (3, 7), (-7, -6), (6, -4)):
        post(w, a, b, pole='acacia_fence')
    for r, b in ((3.2, 'white_terracotta'), (2.2, 'magenta_terracotta'), (1.2, 'yellow_terracotta')):
        w.round(0, 0, 0, r, b)
    w.pave(['packed_mud', 'terracotta', 'packed_mud'], loose=0.2)
    w.pois = [(1, 1, 1)]
    keep_clear(w)
    return w


def drill_site():
    """A derrick over a lit bore hole, the drill string hanging through a floor of copper grating, tanks and pipes about its feet."""
    w = Dune(1414, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=lambda x, z: min(box(21, 12, 6)(x, z), box(12, 21, 6)(x, z), math.hypot(x, z) / 18.5), ragged=0.1,
             depth=19, step=4, skin=['tuff', 'light_gray_terracotta', 'stone', 'light_gray_terracotta', 'coarse_dirt', 'tuff'],
             bands=layered(['terracotta', 'terracotta', 'brown_terracotta', 'stone', 'orange_terracotta', 'tuff', 'tuff', 'packed_mud'], 2, 1))
    w.scatter(['dead_bush'] * 2 + ['stone_slab[type=bottom]', 'mud_brick_slab[type=bottom]'], 26, within=18)
    for x in range(-6, 7):                                                   # the hole, floored with grating
        for z in range(-6, 7):
            d = math.hypot(x, z)
            if d <= 4.6:
                w.carve(x, x, -11, -1, z, z)
                w.put(x, -12, z, GLOW if dice(x, 0, z) < 0.5 else 'orange_terracotta')
                w.put(x, 0, z, 'waxed_copper_grate' if d > 1.5 else 'waxed_copper_block')
            elif d <= 5.8:
                for y in range(-12, 0):
                    w.put(x, y, z, 'waxed_cut_copper' if y % 4 == 0 else paint(['stone', 'tuff', 'terracotta'], x, y, z))
                w.put(x, 0, z, 'yellow_concrete' if int((math.degrees(math.atan2(z, x)) + 360) // 15) % 2 else 'black_concrete')
    w.column(0, 0, -11, 27, 'iron_block')                                    # the string and its collar
    for y in (1, 6, 11, 17, 22):
        w.round(0, 0, y, 1.0, 'waxed_cut_copper')
    for y in range(1, 27):                                                   # four legs, drawing together, and their braces
        h = round(7 - y * 0.2)
        for sx in (-1, 1):
            for sz in (-1, 1):
                w.put(sx * h, y, sz * h, 'yellow_concrete' if y % 6 < 3 else 'iron_block')
        if y > 4:
            a = round(h * ((y % 6) / 5 * 2 - 1))
            for s in (-1, 1):
                for q in ((a, h * s), (-a, h * s), (h * s, a), (h * s, -a)):
                    w.setdefault((q[0], y, q[1]), 'iron_bars')
            if y % 6 == 0:
                for a in range(-h, h + 1):
                    for q in ((a, h), (a, -h), (h, a), (-h, a)):
                        w.put(q[0], y, q[1], 'waxed_cut_copper')
    w.fill(-2, 2, 27, 27, -2, 2, 'iron_block')
    w.fill(-1, 1, 28, 29, -1, 1, 'yellow_concrete')
    w.put(0, 30, 0, 'sea_lantern')
    w.put(0, 31, 0, 'lightning_rod')
    wind(w, 0, 0, 6.9, 9.0, 12, 238, 1, 15, 'waxed_cut_copper', rail='iron_bars')
    for x in range(-5, 6):                                                   # the working platform, and the landing the stair comes to
        for z in range(-9, 6):
            d = max(abs(x), abs(z))
            if 1 < d <= 5 or z < 0 and abs(x) <= 2:
                w.put(x, 14, z, 'waxed_copper_grate' if (x + z) % 2 else 'waxed_cut_copper')
                if not (d == 4 and abs(x) == abs(z)):
                    w.carve(x, x, 15, 17, z, z)
    for k in range(-5, 6):
        for x, z in ((k, 5), (5, k), (-5, k), (k, -5)):
            if z != -5 or abs(k) > 2:
                w.put(x, 15, z, 'iron_bars')
    for x, z in ((-5, 5), (5, 5), (-5, -5), (5, -5)):
        w.put(x, 15, z, 'yellow_concrete')
        w.put(x, 16, z, 'lantern')

    def tank(cx, cz, r, h, b):
        for y in range(1, h + 1):
            w.round(cx, cz, y, r, 'waxed_cut_copper' if y % 3 == 0 else b, inner=r - 1.3)
        w.round(cx, cz, h + 1, r - 0.7, b)
        w.put(cx, h + 2, cz, 'sea_lantern')

    tank(-12, -12, 3, 6, 'waxed_exposed_copper')
    tank(13, -12, 2.6, 9, 'waxed_weathered_copper')
    for a, b in (((-12, 5, -9), (-12, 5, -4)), ((-12, 5, -4), (-12, 1, -4)), ((-9, 3, -12), (-4, 3, -12)), ((-4, 3, -12), (-4, 1, -12)), ((13, 6, -9), (13, 6, -4)),
                 ((13, 6, -4), (13, 1, -4))):
        w.line(a, b, 'waxed_cut_copper')
    for k in range(9):                                                       # a spare bit, tipped on its side
        r = 3.2 - k * 0.36
        for y in range(-4, 5):
            for z in range(-4, 5):
                if math.hypot(y, z) <= r:
                    teeth = (int(math.degrees(math.atan2(z, y)) + 360) // 30 + k) % 3 == 0 and math.hypot(y, z) > r - 1.1
                    w.put(9 + k, 4 + y, 11 + z, 'waxed_oxidized_cut_copper' if teeth else 'iron_block')
    w.fill(6, 8, 3, 5, 10, 12, 'waxed_cut_copper')
    for x in (7, 12):
        w.fill(x, x, 1, 1, 9, 13, 'stripped_spruce_wood')
    for x, y, z in ((-8, 1, 9), (-9, 1, 9), (-8, 1, 10), (-8, 2, 9), (-13, 1, 6), (-14, 1, 6)):
        w.put(x, y, z, 'stripped_spruce_wood' if (x + z) % 2 else 'yellow_concrete')
    for (x, z) in w.ground:                                                  # the spoil heap
        for y in range(1, round(4.8 - math.hypot(x + 11, z - 14) * 1.0) + 1):
            if w.spare(x, z, 2):
                w.put(x, y, z, paint(['terracotta', 'coarse_dirt', 'orange_terracotta', 'tuff'], x, y, z))
    for x, z in ((3, -11), (-3, 11), (11, 3), (-11, 3), (3, 15), (-3, -15)):
        post(w, x, z, pole='iron_bars', light='sea_lantern', h=3, foot='yellow_concrete')
    w.pave(['packed_mud', 'light_gray_terracotta', 'packed_mud', 'stone'], loose=0.2)
    w.pois = [(3, 1, 0), (-3, 15, -2)]
    keep_clear(w)
    return w


def hoodoo_grove():
    """Stone pillars worn thin under heavy caps; a stair winds up the thickest and a rope walk crosses the road to its neighbour."""
    w = Dune(1415, paths=roads(1415), shape=discs((0, 0, 13.5), (-11, 10, 9.5), (-11, -10, 9.5), (11, -11, 8), (12, 10, 8.5), (3, -15, 5), (4, 16, 5)), ragged=0.5, depth=20,
             relief=lambda x, z, k: 2.4 * k * noise(x, z, 2, 5), bands=layered(PAINTED, 1, 3),
             skin=['orange_terracotta', 'smooth_sandstone', 'terracotta', 'smooth_sandstone', 'white_terracotta'])
    w.scatter(['dead_bush'] * 5 + PEBBLES, 50, within=20)
    colours = layered(['orange_terracotta', 'orange_terracotta', 'white_terracotta', 'terracotta', 'smooth_sandstone', 'red_terracotta', 'orange_terracotta',
                       'yellow_terracotta'], 1, 1.5)
    dark = ['brown_terracotta', 'terracotta', 'brown_terracotta']

    def hoodoo(cx, cz, h, r, cap=1.5):
        y0 = w.ground[(cx, cz)]
        for y in range(0, h + 1):
            hard = (0.0, 0.35, 0.1, -0.2, 0.25, -0.1)[(y + cx) % 6]
            w.round(cx, cz, y0 + y, r * (1.15 - 0.45 * y / h) + hard, colours)
        for k, rr in enumerate((r * 0.7 + cap * 0.7, r * 0.7 + cap, r * 0.7 + cap * 0.8, r * 0.7)):
            w.round(cx, cz, y0 + h + 1 + k, rr, dark if k else 'white_terracotta')

    a, b = (-11, 9), (-11, -9)                                               # the two that carry the walk
    for cx, cz in (a, b):
        w.carve(cx - 6, cx + 6, 1, 16, cz - 5, cz + 5)
        for y in range(-1, 11):
            w.round(cx, cz, y, 3.2 - 0.6 * math.sin(y * 0.28) + (0.3 if y % 3 == 0 else 0), colours if y < 10 else 'white_terracotta')
        w.round(cx, cz, 11, 4.3, dark)
    wind(w, a[0], a[1], 3.6, 5.8, 200, 330, 1, 12, 'smooth_sandstone')
    for z in range(-5, 6):                                                   # the rope walk, sagging in the middle
        s = 12 - (1.5 if abs(z) < 2 else 1 if abs(z) < 4 else 0.5)
        for x in (-12, -11, -10):
            w.deck(x, z, s, 'spruce')
        for x in (-13, -9):
            w.put(x, math.ceil(s) - 1, z, 'spruce_slab[type=top]')
            w.put(x, math.ceil(s), z, 'spruce_fence')
            if z in (-4, 0, 4):
                w.put(x, math.ceil(s) + 1, z, 'lantern')
    for x, z in ((-11, -13), (-14, -11), (-8, -11)):
        w.put(x, 12, z, 'sandstone_wall')
        w.put(x, 13, z, 'lantern')
    taken = [(a[0], a[1], 6.5), (b[0], b[1], 4.5)]
    for h, r in ((19, 2.4), (15, 2.1), (16, 2.2), (12, 1.8), (10, 1.6), (13, 1.8), (8, 1.4), (9, 1.4), (7, 1.2), (11, 1.5), (6, 1.0), (8, 1.2)):
        for x, z, _ in sites(w, 1, r + 0.4, span=17, apart=0.8, taken=taken):
            hoodoo(x, z, h, r)
            taken.append((x, z, r))
    assert len(taken) >= 9, ('too few hoodoos fit', len(taken))
    for x, z in ((3, 3), (-4, -4), (4, -4), (-4, 4)):
        if w.get((x, 1, z)) is None:
            post(w, x, z)
    w.pave(['packed_mud', 'terracotta', 'packed_mud', 'smooth_sandstone'])
    w.pois = [(-11, 12, -9), (0, 1, 0)]
    keep_clear(w)
    return w


PIECES = [camp, sand_palace, oasis, clay_pits, termite_mounds, cactus_garden, dig_camp, buried_temple, dry_riverbed, sandstone_arch, mud_village,
          bone_field, painted_hills, drill_site, hoodoo_grove]

if __name__ == '__main__':
    write('ground', PIECES, connect)
