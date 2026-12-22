"""The fifteen islands a Normal expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/normal/<name>.nbt. Run `python tools/atlas_normal.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. Homely countryside at harvest time under
the day sky: golden grass, dirt paths, hay, oak and birch, roofs of brick and terracotta, striped wool awnings. Nothing here holds items, opens
a screen or burns. The finale is the Grand Market, a timbered hall with a bell tower over its gateway and stalls round the square where the boss
waits.

The first half of the file is a small builder's kit (outlines of an island's own, roofs, houses, trees, structures stamped at any turn) that
atlas_fighting.py uses too."""
import math
import random

import atlas_grass
import atlas_islands
from atlas_common import clear_of, roads
from atlas_grass import D, DOCKS, Island, base_name, walkable, wild_spots, write
from atlas_islands import noise

# bars, rods, carpets, banners and bells are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'chain', 'end_rod', '_banner', 'bell', '_carpet')
# plants the Grass islands do not have: walked through like the others
PLANTS = {'tall_grass', 'wheat', 'sunflower', 'white_tulip', 'orange_tulip', 'red_tulip', 'pumpkin_stem'}
atlas_islands.CROSS.update({'tall_grass[half=lower]', 'tall_grass[half=upper]', 'sunflower[half=lower]', 'sunflower[half=upper]', 'wheat[age=7]',
                            'wheat[age=6]', 'white_tulip', 'orange_tulip', 'red_tulip'})
atlas_grass.HOLLOW = atlas_grass.HOLLOW | PLANTS
for _plant in ('white_tulip', 'orange_tulip', 'red_tulip'):
    atlas_islands.NEEDS[_plant] = atlas_islands.SOIL

# ------------------------------------------------------------------- the kit: directions and materials

WAYS = {'north': (0, -1), 'east': (1, 0), 'south': (0, 1), 'west': (-1, 0)}
ORDER = ('north', 'east', 'south', 'west')
FULL = {'brick': 'bricks', 'mud_brick': 'mud_bricks', 'stone_brick': 'stone_bricks', 'deepslate_tile': 'deepslate_tiles', 'deepslate_brick': 'deepslate_bricks',
        'polished_blackstone_brick': 'polished_blackstone_bricks', 'red_nether_brick': 'red_nether_bricks', 'tuff_brick': 'tuff_bricks'}
WOODS = ('oak', 'spruce', 'birch', 'dark_oak', 'mangrove', 'acacia', 'cherry', 'jungle', 'bamboo')


def turned(way, by):
    return ORDER[(ORDER.index(way) + by) % 4]


def full_of(family):
    """The whole block a family of stairs is cut from."""
    return f'{family}_planks' if family in WOODS else FULL.get(family, family)


def pick(mats, x, y, z, clump=0):
    """One of {mats} for this block, always the same one: scattered, or in drifts {clump} blocks wide."""
    if isinstance(mats, str):
        return mats
    h = random.Random((x * 92837111) ^ (y * 689287499) ^ (z * 283923481)).random()
    if clump:
        h = min(0.999, max(0.0, noise(x + y, z - y, 77, clump) * 0.75 + h * 0.25))
    return mats[int(h * len(mats))]


def stair(family, facing, half='bottom'):
    return f'{family}_stairs[facing={facing},half={half}]'


def props(block):
    name, _, rest = block.partition('[')
    return name, dict(p.split('=') for p in rest.rstrip(']').split(',') if p)


def written(name, state):
    return name + ('[' + ','.join(f'{k}={v}' for k, v in sorted(state.items())) + ']' if state else '')


# ------------------------------------------------------------------- the kit: an island with its own outline

class Land(Island):
    """An island with an outline and hills of its own: {blobs} are the ellipses (x, z, rx, rz) it is made of, {bites} the ones cut from it, and
    {relief} a height for each column, pressed flat along the paths unless {climb} is set."""
    SOFT = atlas_grass.SOFT | {'packed_mud', 'rooted_dirt', 'stone', 'andesite', 'cobblestone', 'mossy_cobblestone', 'stone_bricks', 'smooth_sandstone', 'granite',
                               'moss_block', 'mud', 'terracotta', 'brown_terracotta', 'polished_andesite', 'dirt_path', 'yellow_terracotta', 'tuff'}

    def __init__(self, seed, blobs=((0, 0, 19, 19),), bites=(), relief=None, climb=False, paths=None, spurs=(), rough=0.16, **kw):
        self.blobs, self.bites, self.relief, self.climb, self.ragged = blobs, bites, relief, climb, rough
        docks = kw.get('docks', (0, 1, 2, 3))
        super().__init__(seed, paths=paths if paths is not None else roads(seed, *spurs, docks=docks), **kw)

    def rise(self, amp):
        base = super().rise(amp)

        def h(x, z):
            out = base(x, z)
            if self.relief:
                near = min((math.hypot(x - a, z - b) for a, b in self.road), default=99)
                near = min(near, min(math.hypot(x - a, z - b) - 2 for a, b in DOCKS))
                press = 1.0 if self.climb else min(1.0, max(0.0, (near - 1.4) / 2.6))
                dock = min(1.0, max(0.0, (min(math.hypot(x - a, z - b) for a, b in DOCKS) - 3.4) / 2))
                out += self.relief(x, z) * press * dock
            return out
        return h

    def island(self, top, soil, rocks, r=19, depth=14, height=None, rough=0.16):
        lane = {(x + a, z + b) for x, z in self.road for a in (-1, 0, 1) for b in (-1, 0, 1)}
        for x in range(-25, 26):
            for z in range(-25, 26):
                d = min(math.hypot((x - a) / rx, (z - b) / rz) for a, b, rx, rz in self.blobs) + (noise(x, z, self.seed, 5) - 0.5) * self.ragged
                if any(math.hypot((x - a) / rx, (z - b) / rz) < 1 for a, b, rx, rz in self.bites):
                    d = 2
                if (x, z) in lane:
                    d = min(d, 0.9)
                if d > 1:
                    continue
                h = round(height(x, z))
                self.ground[(x, z)] = h
                drop = int(depth * (1 - d * d) * (0.6 + 0.8 * noise(x, z, self.seed + 1, 4))) + 3
                for y in range(min(0, h) - drop, h + 1):
                    self.put(x, y, z, top if y == h else soil if y >= h - 2 else pick(rocks, x, y, z, 3))

    def cover(self, mats, clump=4, on=None, area=None):
        """Dresses the ground: each column's top block becomes one of {mats}, in drifts."""
        for (x, z), h in self.ground.items():
            if self.get((x, h, z)) in (on or {'grass_block'}) and (area is None or area(x, z)):
                self.put(x, h, z, pick(mats, x, 0, z, clump))

    def pave(self, mats=('dirt_path',), step=None):
        """The paths, over hills as well: laid at the ground's own height, with a stair wherever it rises."""
        for x, z in self.road:
            h = self.ground.get((x, z))
            if h is None or self.get((x, h, z)) is None:
                continue
            for y in range(h + 1, h + 5):
                self.clear(x, y, z)
            self.put(x, h, z, pick(mats, x, 0, z, 2))
        for x, z in self.road if step else ():
            h = self.ground.get((x, z))
            for way, (dx, dz) in WAYS.items():
                if (x + dx, z + dz) in self.road and self.ground.get((x + dx, z + dz)) == (h or 0) + 1:
                    self.put(x, h + 1, z, stair(step, way))
                    break

    def flora(self, kinds, count, area=None, on=('grass_block', 'moss_block', 'podzol', 'coarse_dirt', 'dirt', 'rooted_dirt', 'mycelium')):
        """Plants on open ground, the two-block ones included."""
        open_ground = [c for c in sorted(self.ground) if c not in self.road and (area is None or area(*c))]
        self.r.shuffle(open_ground)
        for x, z in open_ground:
            if count <= 0:
                break
            h = self.ground[(x, z)]
            if self.get((x, h, z)) not in on or (x, h + 1, z) in self or (x, h + 2, z) in self:
                continue
            plant(self, x, h + 1, z, self.r.choice(kinds))
            count -= 1

    def found(self, x0, x1, z0, z1, floor=None, height=12, soil='dirt', y=0):
        """Ground a building stands on: carried out past the edge where the island is too narrow for it, level at {y}, and open above."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                h = self.ground.get((x, z))
                for k in range(y - 4, y + 1):
                    if h is None or k > h:
                        self.put(x, k, z, soil if k > y - 3 else 'stone')
                for k in range(y + 1, max(h or 0, y) + height + 1):
                    self.clear(x, k, z)
                self.ground[(x, z)] = y
                self.put(x, y, z, pick(floor, x, 0, z, 2) if floor else 'grass_block')

    def round_court(self, cx, cz, r, mats, rim=None, height=8, y=0):
        """A round floor, open above, with a rim of its own."""
        for (x, z), h in list(self.ground.items()):
            d = math.hypot(x - cx, z - cz)
            if d <= r + 0.3:
                for k in range(min(h, y) + 1, y):
                    self.put(x, k, z, 'dirt')
                for k in range(y + 1, y + height + 1):
                    self.clear(x, k, z)
                self.ground[(x, z)] = y
                self.put(x, y, z, pick(rim, x, 0, z) if rim and d > r - 0.9 else pick(mats, x, 0, z, 2))


def plant(w, x, y, z, kind):
    if kind in ('tall_grass', 'sunflower'):
        w.put(x, y, z, f'{kind}[half=lower]')
        w.put(x, y + 1, z, f'{kind}[half=upper]')
    else:
        w.put(x, y, z, kind)


class Stamp:
    """A structure's own coordinates, set down at (cx, cz) and turned by quarters; block states turn with it."""

    def __init__(self, w, cx, cz, turn=0, y=0):
        self.w, self.cx, self.cz, self.turn, self.y = w, cx, cz, turn % 4, y

    def at(self, x, z):
        for _ in range(self.turn):
            x, z = -z, x
        return self.cx + x, self.cz + z

    def put(self, x, y, z, b):
        a, c = self.at(x, z)
        if '[' in b and self.turn:
            name, state = props(b)
            if 'facing' in state:
                state['facing'] = turned(state['facing'], self.turn) if state['facing'] in ORDER else state['facing']
            if self.turn % 2 and state.get('axis') in ('x', 'z'):
                state['axis'] = 'z' if state['axis'] == 'x' else 'x'
            b = written(name, state)
        self.w.put(a, self.y + y, c, b)

    def clear(self, x, y, z):
        a, c = self.at(x, z)
        self.w.clear(a, self.y + y, c)

    def get(self, at, other=None):
        a, c = self.at(at[0], at[2])
        return self.w.get((a, self.y + at[1], c), other)

    def column(self, x, z, y0, y1, b):
        for y in range(y0, y1 + 1):
            self.put(x, y, z, b)


def box(w, x0, x1, y0, y1, z0, z1, mats, clump=0):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                w.put(x, y, z, pick(mats, x, y, z, clump))


def hollow(w, x0, x1, y0, y1, z0, z1):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                w.clear(x, y, z)


# ------------------------------------------------------------------- the kit: roofs and houses

def gable(w, x0, x1, z0, z1, y, roof, axis='x', over=1, fill=None, trim=None, heights=None):
    """A pitched roof over the walls (x0..x1, z0..z1) whose top course is y - 1. The ridge runs along {axis}; {heights} makes a pitch of its own,
    one height for each step in from the eave."""
    u0, u1, v0, v1 = (x0, x1, z0, z1) if axis == 'x' else (z0, z1, x0, x1)
    rise, fall = ('south', 'north') if axis == 'x' else ('east', 'west')

    def put(u, k, v, b):
        w.put(*((u, k, v) if axis == 'x' else (v, k, u)), b)
    last = None
    for k in range((v1 - v0) // 2 + over + 1):
        a, b = v0 - over + k, v1 + over - k
        if a > b:
            break
        top = y + (heights[min(k, len(heights) - 1)] if heights else k - over)
        for u in range(u0 - over, u1 + over + 1):
            family = trim if trim and u in (u0 - over, u1 + over) else pick(roof, u, k, 0)
            for h in range((last if last is not None else top - 1) + 1, top):
                put(u, h, a, full_of(family))
                put(u, h, b, full_of(family))
            if a == b:
                put(u, top, a, full_of(family))
                put(u, top + 1, a, f'{family}_slab[type=bottom]')
            else:
                put(u, top, a, stair(family, rise))
                put(u, top, b, stair(family, fall))
        if fill:
            for h in range(max(y, (last if last is not None else top - 1) + 1), top + 1):
                for v in range(a + 1, b):
                    for u in (u0, u1):
                        put(u, h, v, pick(fill, u, h, v))
        last = top


def hip(w, x0, x1, z0, z1, y, roof, over=1, steep=1, cap=None):
    """A roof that slopes in from all four sides, {steep} blocks up for each block in."""
    k, top = 0, y - over
    while True:
        a, b, c, d = x0 - over + k, x1 + over - k, z0 - over + k, z1 + over - k
        if a > b or c > d:
            break
        for x in range(a, b + 1):
            for z in range(c, d + 1):
                way = 'south' if z == c else 'north' if z == d else 'east' if x == a else 'west' if x == b else None
                if way is None:
                    continue
                family = pick(roof, x, top, z)
                if a == b or c == d:
                    w.put(x, top, z, full_of(family))
                else:
                    for h in range(1, steep):
                        w.put(x, top + h - 1, z, full_of(family))
                    w.put(x, top + steep - 1, z, stair(family, way))
        k, top = k + 1, top + steep
    if cap:
        w.put((x0 + x1) // 2, top, (z0 + z1) // 2, cap)
    return top


def house(w, x0, x1, z0, z1, h, walls, base, post, roof, axis='x', door=('south', 1), trim=None, floor='oak_planks', y=0, windows=True, over=1, fill=None,
          pane='glass_pane'):
    """A framed house: a stone course, corner posts, panels, windows with sills, an open doorway, a roof with a lantern under its ridge."""
    ys = range(y + 1, y + h + 1)
    way, wide = door
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.put(x, y, z, pick(floor, x, y, z))
            for k in ys:
                w.clear(x, k, z)
            sides = [s for s, on in (('west', x == x0), ('east', x == x1), ('north', z == z0), ('south', z == z1)) if on]
            if not sides:
                continue
            corner = len(sides) == 2
            along, mid, end = (x, (x0 + x1) // 2, x1 - x0) if sides[0] in ('north', 'south') else (z, (z0 + z1) // 2, z1 - z0)
            at = along - (x0 if sides[0] in ('north', 'south') else z0)
            for k in ys:
                b = post if corner else pick(base, x, k, z) if k == y + 1 else pick(walls, x, k, z)
                if not corner and k == y + h:
                    b = post + ('[axis=x]' if sides[0] in ('north', 'south') else '[axis=z]') if post.endswith(('_log', '_wood')) else b
                elif not corner and windows and k in (y + 2, y + 3)[:1 if h < 5 else 2] and at % 3 == 2 and 1 < at < end - 1 + (end % 3 == 0):
                    b = pane
                if way in sides and not corner and mid - (wide - 1) // 2 <= along <= mid + wide // 2 and k <= y + min(3, h - 1):
                    w.clear(x, k, z)
                    continue
                w.put(x, k, z, b)
    gable(w, x0, x1, z0, z1, y + h + 1, roof, axis, over=over, fill=fill or walls, trim=trim)
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    w.put(cx, y + h, cz, 'lantern[hanging=true]')
    w.put(cx, y + h + 1, cz, 'chain')
    span = ((z1 - z0) if axis == 'x' else (x1 - x0)) // 2
    for k in range(y + h + 2, y + h + 1 + span):
        w.put(cx, k, cz, 'chain')


# ------------------------------------------------------------------- the kit: trees and small things

def crown(w, x, z, h=6, r=3, log='oak_log', leaf='oak_leaves', limbs=4, roots=False):
    """A broad tree: a trunk, boughs and a crown of several heads."""
    y = w.ground.get((x, z))
    if y is None:
        return False
    w.column(x, z, y + 1, y + h, log)
    turn = w.r.random() * 6.28
    heads = [(x, y + h + 1, z, r)]
    for i in range(limbs):
        a = turn + i * 6.283 / limbs
        ex, ey, ez = x + round(r * 1.1 * math.cos(a)), y + h - 1 + i % 2, z + round(r * 1.1 * math.sin(a))
        w.line((x, y + h - 2, z), (ex, ey, ez), log)
        heads.append((ex, ey + 1, ez, r * 0.78))
    for a, b, c, rr in heads:
        w.ball(a, b, c, max(1.6, rr), max(1.5, rr * 0.72), leaf, holes=0.05)
    if roots:
        for a in range(0, 360, 60):
            t = math.radians(a + 20)
            rx, rz = x + round(1.6 * math.cos(t)), z + round(1.6 * math.sin(t))
            if (rx, rz) in w.ground and (rx, rz) not in w.road:
                w.put(rx, w.ground[(rx, rz)] + 1, rz, log)
    return True


def birch(w, x, z, h=8, leaf='birch_leaves', log='birch_log'):
    """A slender tree with a narrow crown."""
    y = w.ground.get((x, z))
    if y is None:
        return False
    w.column(x, z, y + 1, y + h, log)
    for k, r in enumerate((1.2, 2.1, 2.2, 1.7, 1.0, 0.4)):
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= r + (0.3 if (dx + dz + k) % 2 else 0):
                    w.setdefault((x + dx, y + h - 3 + k, z + dz), leaf)
    return True


def spruce(w, x, z, h=10, log='spruce_log', leaf='spruce_leaves'):
    """A tall cone in skirts."""
    y = w.ground.get((x, z))
    if y is None:
        return False
    w.column(x, z, y + 1, y + h - 1, log)
    for k in range(h - 2):
        r = min(3.2, 0.5 + k * 0.32) * (1.0 if k % 2 else 0.62)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= r + 0.2:
                    w.setdefault((x + dx, y + h - k, z + dz), leaf)
    return True


def off_bridges(x, z, r):
    """True when a thing of radius r at (x, z) stays out of every landing, and of the way a bridge takes from it."""
    return all(abs(x * dz - z * dx) / D > r + 2.6 or (x * dx + z * dz) / D < D - 3 - r for dx, dz in DOCKS)


def wood(w, makers, count, keep=(), apart=5, within=18, edge=1.5):
    """Trees set wherever roads, docks and {keep} circles (x, z, r) leave room."""
    done = []
    for _ in range(count * 40):
        if len(done) >= count:
            break
        x, z = w.r.randint(-23, 23), w.r.randint(-23, 23)
        if (x, z) not in w.ground or math.hypot(x, z) > within + 6 or not clear_of(w, x, z, edge) or not off_bridges(x, z, 4.6) or any(math.hypot(x - a, z - b) < r for a, b, r in keep) \
                or any(math.hypot(x - a, z - b) < apart for a, b in done) or any((x, w.ground[(x, z)] + k, z) in w for k in (1, 2, 3)):
            continue
        if w.get((x, w.ground[(x, z)], z)) not in w.SOFT:
            continue
        w.r.choice(makers)(w, x, z)
        done.append((x, z))
    return done


def lamp_post(w, x, z, turn=0, post='oak_fence', foot='cobblestone_wall', h=4):
    """A post with an arm and a lantern hanging from it."""
    y = w.ground.get((x, z))
    if y is None:
        return
    s = Stamp(w, x, z, turn, y)
    s.put(0, 1, 0, foot)
    s.column(0, 0, 2, h, post)
    s.put(1, h, 0, post)
    s.put(1, h - 1, 0, 'lantern[hanging=true]')


def bunting(w, a, b, sag=2, colours=('red_wool', 'white_wool', 'yellow_wool'), step=2):
    """A line hung between two points, with a flag every few blocks."""
    n = max(abs(b[0] - a[0]), abs(b[2] - a[2])) or 1
    axis = 'x' if abs(b[0] - a[0]) >= abs(b[2] - a[2]) else 'z'
    for s in range(1, n):
        t = s / n
        x, z = round(a[0] + (b[0] - a[0]) * t), round(a[2] + (b[2] - a[2]) * t)
        y = round(a[1] + (b[1] - a[1]) * t - sag * 4 * t * (1 - t))
        w.put(x, y, z, colours[s // step % len(colours)] if s % step == 0 else f'chain[axis={axis}]')


def rail(w, x0, x1, z0, z1, post='oak_fence', lights=None):
    """A fence round a yard, at the ground's height, open where a road crosses."""
    n = 0
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and (x, z) in w.ground and (x, z) not in w.road:
                y = w.ground[(x, z)] + 1
                if (x, y, z) in w and w[(x, y, z)] not in atlas_islands.CROSS:
                    continue
                w.clear(x, y + 1, z)
                w.put(x, y, z, post)
                n += 1
                if lights and n % lights == 0:
                    w.put(x, y + 1, z, 'lantern')


def homeward(w, near, far, post, light):
    """The camp's south side, the same on every type's camp: the path a player arrives on, the ring's court, and a gate of two posts."""
    for x in range(-2, 3):
        for z in range(5, 15):
            if (x, z) not in w.ground:
                w.ground[(x, z)] = 0
            w.put(x, 0, z, pick(far if z > 9 else near, x, 0, z))
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):
        w.column(x, 14, 1, 4, post)
        w.put(x, 5, 14, light)


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in, and no bough hangs over a landing."""
    for i in w.docks:
        dx, dz = DOCKS[i]
        for k in range(D - 3, 26):
            for t in range(-3, 4):
                x, z = (dx // D) * k + (t if dz else 0), (dz // D) * k + (t if dx else 0)
                for y in range(1, 10):
                    if base_name(w.get((x, y, z), '')).endswith(('_leaves', '_log')) and (k > D or math.hypot(k - D, t) <= 3.3):
                        w.clear(x, y, z)
    for x, y, z in w.pois:
        for k in (0, 1):
            if (x, y + k, z) in w and base_name(w[(x, y + k, z)]) in atlas_grass.HOLLOW:
                w.clear(x, y + k, z)


# ------------------------------------------------------------------- the Normal dress

PATH = ('dirt_path', 'dirt_path', 'dirt_path', 'coarse_dirt', 'packed_mud')
MEADOW = ['short_grass'] * 9 + ['tall_grass'] * 2 + ['fern', 'dandelion', 'oxeye_daisy', 'poppy', 'orange_tulip']
FIELD = ('grass_block', 'grass_block', 'grass_block', 'grass_block', 'coarse_dirt')
STONES = ('cobblestone', 'stone_bricks', 'cobblestone', 'mossy_cobblestone', 'andesite')
PLASTER = ('calcite', 'smooth_quartz', 'calcite', 'white_concrete')
TILES = ('brick', 'brick', 'mangrove', 'brick', 'acacia')                    # a roof of old tiles, no two quite the same red
THATCH = ('hay_block', 'hay_block', 'hay_block', 'yellow_terracotta')
GLOW = 'ochre_froglight'
ROCK = ['stone', 'cobblestone', 'andesite', 'stone', 'mossy_cobblestone']


class Farm(Land):
    """A country island: golden grass over earth and field stone."""

    def __init__(self, seed, **kw):
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def oak(w, x, z):
    crown(w, x, z, h=w.r.randint(5, 7), r=w.r.choice((2.4, 3.0)), limbs=3)


def silver(w, x, z):
    birch(w, x, z, h=w.r.randint(7, 10))


def sapling(w, x, z):
    crown(w, x, z, h=3, r=2, limbs=0)


def haystack(w, x, z, r=2, h=4):
    """A round rick with a peaked top."""
    y = w.ground.get((x, z))
    if y is None:
        return
    for k in range(h + 1):
        rr = r if k < h - 1 else r * (0.7 if k == h - 1 else 0.3)
        for dx in range(-r - 1, r + 2):
            for dz in range(-r - 1, r + 2):
                if math.hypot(dx, dz) <= rr + 0.3:
                    w.put(x + dx, y + 1 + k, z + dz, 'hay_block' if (dx + k) % 3 else 'hay_block[axis=x]')
    w.put(x, y + h + 2, z, 'oak_fence')


def scarecrow(w, x, z, turn=0):
    y = w.ground.get((x, z))
    if y is None:
        return
    s = Stamp(w, x, z, turn, y)
    s.put(0, 1, 0, 'oak_fence')
    s.put(0, 2, 0, 'hay_block')
    s.put(-1, 2, 0, 'oak_fence')
    s.put(1, 2, 0, 'oak_fence')
    s.put(0, 3, 0, 'carved_pumpkin[facing=south]')


def stall(w, x, z, turn, colours, goods, y=0):
    """A market stall: a counter with goods on it and a striped awning whose lip hangs over the front (south, before turning)."""
    s = Stamp(w, x, z, turn, y)
    for a in (-2, 2):
        s.column(a, -1, 1, 4, 'stripped_oak_log')
        s.column(a, 1, 1, 3, 'oak_fence')
    for a in range(-1, 2):
        s.put(a, 1, 1, 'spruce_planks')
        s.put(a, 2, 1, goods[(a + 1) % len(goods)])
        s.put(a, 1, -1, 'hay_block' if a else goods[0])
    for a in range(-3, 4):
        c = colours[a % 2]
        s.put(a, 5, -2, c)
        s.put(a, 5, -1, c)
        s.put(a, 5, 0, c)
        s.put(a, 4, 1, c)
        s.put(a, 4, 2, c)
        if a % 2:
            s.put(a, 3, 2, c)
    s.put(0, 4, 0, 'lantern[hanging=true]')


def cart(w, x, z, turn=0, load=('hay_block',), canvas=None):
    """A wagon: a bed on four wheels, a shaft, and a load or a canvas hood."""
    y = w.ground.get((x, z))
    if y is None:
        return
    s = Stamp(w, x, z, turn, y)
    for a in range(-3, 4):
        for b in (-1, 0, 1):
            s.put(a, 2, b, 'spruce_planks' if b else 'stripped_spruce_log[axis=x]')
    for a in (-2, 2):
        for b in (-2, 2):
            s.put(a, 1, b, 'dark_oak_log[axis=z]')
            s.put(a, 2, b, 'dark_oak_slab[type=bottom]')
        s.put(a, 1, 0, 'dark_oak_log[axis=z]')
    s.put(4, 2, 0, 'spruce_fence')
    s.put(5, 2, 0, 'spruce_fence')
    if canvas:
        for a in range(-3, 4):
            c = canvas[a % len(canvas)]
            for b, k in ((-2, 3), (-2, 4), (2, 3), (2, 4), (-1, 5), (1, 5), (0, 6), (-1, 6), (1, 6)):
                s.put(a, k, b, c)
        s.put(0, 5, 0, 'lantern[hanging=true]')
    else:
        for a in range(-2, 3):
            for b in (-1, 0, 1):
                s.put(a, 3, b, load[(a + b) % len(load)])
        for a in (-1, 0, 1):
            s.put(a, 4, 0, load[a % len(load)])


def notice_board(w, x, z, turn=0):
    """A roofed board with notices pinned all over it."""
    s = Stamp(w, x, z, turn, w.ground.get((x, z), 0))
    for a in (-3, 3):
        s.column(a, 0, 1, 5, 'stripped_oak_log')
    pins = ('white_wool', 'spruce_planks', 'yellow_wool', 'spruce_planks', 'white_terracotta', 'orange_wool', 'spruce_planks')
    for a in range(-2, 3):
        s.put(a, 1, 0, 'cobblestone')
        for k in (2, 3, 4):
            s.put(a, k, 0, pins[(a * 3 + k * 5) % 7])
        s.put(a, 5, 0, 'stripped_oak_log[axis=x]')
    for a in range(-4, 5):
        s.put(a, 6, -1, stair('brick', 'south'))
        s.put(a, 6, 1, stair('brick', 'north'))
        s.put(a, 6, 0, 'bricks')
        s.put(a, 7, 0, 'brick_slab[type=bottom]')
    for a in (-3, 3):
        s.put(a, 5, 1, 'lantern[hanging=true]')


def bench(w, x, z, turn=0, family='spruce', long=1):
    s = Stamp(w, x, z, turn, w.ground.get((x, z), 0))
    for a in range(-long, long + 1):
        s.put(a, 1, 0, stair(family, 'north'))


def pond(w, inside, deep=2, bed=('clay', 'mud', 'clay', 'stone'), rim=None):
    """Water let into the ground wherever inside(x, z) is below 1."""
    wet = set()
    for (x, z), h in list(w.ground.items()):
        d = inside(x, z)
        if d < 1 and (x, z) not in w.road and all((x + a, z + b) in w.ground for a in (-1, 0, 1) for b in (-1, 0, 1)):
            down = max(1, round(deep * min(1, (1 - d) * 2.2)))
            for y in range(1, max(h, 0) + 5):
                w.clear(x, y, z)
            for k in range(down):
                w.put(x, -k, z, 'water')
            w.put(x, -down, z, pick(bed, x, 0, z, 3))
            w.put(x, -down - 1, z, 'stone')
            w.ground[(x, z)] = -down
            wet.add((x, z))
    for x, z in list(wet):
        for a in (-1, 0, 1):
            for b in (-1, 0, 1):
                c = (x + a, z + b)
                if c in w.ground and c not in wet:
                    for y in range(1, 5):
                        if w.ground[c] > 0:
                            w.clear(c[0], y, c[1])
                    w.ground[c] = 0
                    w.put(c[0], 0, c[1], pick(rim, c[0], 0, c[1], 2) if rim and c not in w.road else 'grass_block')
    return wet


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: a covered wagon, tents, a hay cart and a notice board by the road, and the way home behind them."""
    w = Farm(1401, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]],
             blobs=((0, 0, 18, 18), (-13, 10, 9, 8), (12, -12, 9, 8), (0, 12, 9, 10)), hills=1.0)
    w.cover(FIELD)
    w.flora(MEADOW, 190)
    w.pave(PATH)
    w.found(-16, -8, -13, -9)
    cart(w, -12, -11, 0, canvas=('white_wool', 'white_wool', 'light_gray_wool'))
    for x, z, a, b in ((12, -11, 'red_wool', 'white_wool'), (-13, 9, 'orange_wool', 'yellow_wool')):
        w.found(x - 3, x + 3, z - 3, z + 3)
        for dx in range(-3, 4):
            for k in range(4):
                for dz in (-3 + k, 3 - k):
                    w.put(x + dx, 1 + k, z + dz, a if dx % 2 else b)
        for dx in range(-2, 3):
            w.put(x + dx, 0, z, 'spruce_planks')
        w.put(x, 3, z, 'lantern[hanging=true]')
    w.found(7, 13, 6, 11)
    cart(w, 10, 8, 1, load=('hay_block', 'hay_block', 'pumpkin'))
    notice_board(w, 7, -4, 0)
    for x, z in ((-7, -5), (-8, -5), (-7, -4), (7, 14), (8, 14)):
        w.put(x, w.ground.get((x, z), 0) + 1, z, 'hay_block')
    for x, z, t in ((-3, -5, 0), (4, 3, 2), (-5, 5, 0), (5, 12, 2)):
        lamp_post(w, x, z, t)
    wood(w, (oak, oak, silver), 7, keep=((0, 8, 12), (12, -11, 7), (-13, 9, 7), (-12, -11, 8), (10, 8, 7), (7, -4, 6)))
    homeward(w, ('dirt_path', 'packed_mud', 'dirt_path'), ('stone_bricks', 'cobblestone', 'mossy_stone_bricks'), 'stripped_oak_log', GLOW)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    keep_clear(w)
    return w


def grand_market():
    """The finale: a timbered hall whose bell tower stands over the north road, stalls in stripes, and the round square where the boss waits."""
    w = Farm(1402, blobs=((0, 0, 21, 20), (0, -8, 22, 11)), hills=0.6, depth=17,
             paths=[[(0, -D), (0, 0)], [(D, 0), (0, 0)], [(0, D), (0, 0)], [(-D, 0), (0, 0)], [(-12, 12), (-6, 6)], [(12, 12), (6, 6)]])
    w.cover(FIELD)
    w.flora(MEADOW, 150)
    w.pave(('cobblestone', 'stone_bricks', 'andesite', 'stone_bricks', 'packed_mud'))
    w.round_court(0, 1, 10, ('stone_bricks', 'andesite', 'cobblestone', 'polished_andesite', 'stone_bricks'), rim=('terracotta', 'bricks'))
    for x in range(-9, 10):                                                  # a compass of tiles let into the square
        for z in range(-9, 10):
            d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 90
            if d < 1.6 or 3.5 < d < 4.6 or d < 7.4 and min(a, 90 - a) < 26 * (1 - d / 8):
                w.put(x, 0, z + 1, 'orange_terracotta' if d < 1.6 else 'white_terracotta' if d < 3.6 or d > 4.6 else 'terracotta')
    w.found(-15, 16, -14, -9, ('stone_bricks', 'andesite', 'cobblestone'), height=6)
    for x in range(-15, 17):                                                 # the hall: an arcade below, a timbered floor above
        for z in range(-14, -8):
            front, back, end = z == -9, z == -14, x in (-15, 16)
            pier = (x + 15) % 4 == 0 or x == 16
            if back or end:
                box(w, x, x, 1, 5, z, z, STONES if not pier else 'stripped_oak_log')
                if back and (x + 15) % 4 == 2:
                    w.put(x, 3, z, 'glass_pane')
            elif front:
                if pier:
                    w.column(x, z, 1, 4, 'stone_bricks' if x % 8 else 'polished_andesite')
                    w.put(x, 5, z, 'stripped_oak_log[axis=x]')
                else:
                    w.put(x, 5, z, 'stripped_oak_log[axis=x]')
                    near = (x + 15) % 4
                    if near in (1, 3):
                        w.put(x, 4, z, stair('stone_brick', 'west' if near == 1 else 'east', 'top'))
            w.put(x, 6, z, 'oak_planks')
            if front or back or end:
                for y in range(6, 11):
                    beam = pier or y in (6, 10) or (front and (x + 15) % 8 == y - 5)
                    glass = y in (8, 9) and (x + 15) % 4 == 2 and not end
                    w.put(x, y, z, 'glass_pane' if glass else 'stripped_oak_log' if pier else 'stripped_oak_log[axis=x]' if beam else pick(PLASTER, x, y, z))
    gable(w, -15, 16, -14, -9, 11, TILES, 'x', fill=PLASTER, trim='dark_oak')
    for x in (-13, -9, 10, 14):
        w.put(x, 5, -11, 'lantern[hanging=true]')
    for x in (-11, 12):                                                      # chimneys
        w.column(x, -13, 11, 16, 'bricks')
        w.put(x, 17, -13, 'brick_wall')
    hollow(w, -3, 4, 1, 14, -14, -8)
    for x in range(-3, 5):                                                   # the bell tower, over the road
        for z in range(-14, -7):
            edge, corner = x in (-3, 4) or z in (-14, -8), x in (-3, 4) and z in (-14, -8)
            way = -1 <= x <= 2
            for y in range(1, 20):
                if not edge:
                    if y in (6, 13):
                        w.put(x, y, z, 'oak_planks')
                    elif way and y < 6:
                        w.clear(x, y, z)
                    continue
                if way and z in (-14, -8) and y <= 5:
                    if y == 5 and x in (-1, 2):
                        w.put(x, y, z, stair('stone_brick', 'west' if x == -1 else 'east', 'top'))
                    continue
                if corner:
                    b = pick(('stone_bricks', 'andesite', 'stone_bricks'), x, y, z)
                elif y in (6, 13, 19):
                    b = 'polished_andesite'
                elif y < 7:
                    b = pick(STONES, x, y, z)
                elif y in (9, 10, 11, 15, 16) and (x in (0, 1) or z == -11):
                    b = 'yellow_stained_glass' if y != 11 else 'chiseled_stone_bricks'
                else:
                    b = pick(PLASTER, x, y, z)
                w.put(x, y, z, b)
            w.put(x, 20, z, 'oak_planks')
            if edge and not corner:
                w.put(x, 21, z, 'oak_fence')
            if corner:
                w.column(x, z, 21, 25, 'stripped_dark_oak_log')
                w.put(x, 24, z + (1 if z == -14 else -1), stair('dark_oak', 'north' if z == -14 else 'south', 'top'))
    for x in (0, 1):                                                         # the bell itself, as big as a cart
        w.put(x, 26, -11, 'dark_oak_log[axis=x]')
    for y, r in ((25, 0.6), (24, 1.2), (23, 1.2), (22, 1.9)):
        for x in range(-2, 4):
            for z in range(-13, -8):
                if math.hypot(x - 0.5, z + 11) <= r + 0.2:
                    w.put(x, y, z, 'gold_block' if y != 23 else 'raw_gold_block')
    top = hip(w, -3, 4, -14, -8, 27, ('brick', 'brick', 'mangrove'), over=1, steep=2)
    w.column(0, -11, top, top + 2, 'oak_fence')
    w.put(0, top + 3, -11, GLOW)
    for x, z, t, c, g in ((12, 9, 1, ('red_wool', 'white_wool'), ('pumpkin', 'melon', 'hay_block')), (8, 14, 0, ('blue_wool', 'white_wool'), ('moss_block', 'melon', 'pumpkin')),
                          (-12, 9, 3, ('yellow_wool', 'white_wool'), ('hay_block', 'pumpkin', 'brown_mushroom_block')),
                          (-8, 14, 0, ('lime_wool', 'white_wool'), ('red_wool', 'yellow_wool', 'light_blue_wool')),
                          (12, -4, 1, ('orange_wool', 'white_wool'), ('red_mushroom_block', 'moss_block', 'hay_block')),
                          (-12, -4, 3, ('light_blue_wool', 'white_wool'), ('melon', 'pumpkin', 'melon'))):
        s = Stamp(w, x, z, t)
        a, b = s.at(-3, -2), s.at(3, 2)
        w.found(min(a[0], b[0]), max(a[0], b[0]), min(a[1], b[1]), max(a[1], b[1]), ('packed_mud', 'cobblestone', 'dirt_path'), height=6)
        stall(w, x, z, t, c, g)
    for x, z in ((-8, -6), (9, -6), (-9, 7), (9, 7)):                        # poles, and the bunting between them and the hall
        w.column(x, z, 1, 8, 'stripped_oak_log')
        w.put(x, 9, z, GLOW)
    bunting(w, (-8, 9, -6), (-9, 9, 7), 2)
    bunting(w, (9, 9, -6), (9, 9, 7), 2)
    bunting(w, (-8, 9, -6), (-2, 13, -7), 1, step=2)
    bunting(w, (9, 9, -6), (3, 13, -7), 1, step=2)
    w.pois = [(0, 1, 1), (6, 1, 6), (-6, 1, 3)]
    keep_clear(w)
    return w


def ranch():
    """A long stable open to the south, a wind pump over it, and a wide pasture behind a rail with a gateway to ride in by."""
    w = Farm(1403, blobs=((-3, 5, 21, 15), (4, -8, 18, 13)), hills=0.8,
             paths=[[(0, -D), (3, -10), (3, -3)], [(D, 0), (3, -3)], [(0, D), (3, 10), (3, -3)], [(-D, 0), (-12, -3), (3, -3)]])
    w.cover(FIELD)
    w.cover(('coarse_dirt', 'packed_mud', 'grass_block', 'coarse_dirt'), 3, area=lambda x, z: -19 < x < 0 and 1 < z < 17)
    w.flora(MEADOW, 170)
    w.pave(PATH)
    w.found(6, 21, -14, -7, ('packed_mud', 'coarse_dirt', 'hay_block'), height=7)
    for x in range(6, 22):                                                   # the stable: five stalls under one roof
        w.column(x, -14, 1, 5, 'spruce_planks')
        bay = (x - 6) % 3 == 0
        if bay:
            box(w, x, x, 1, 2, -13, -9, 'spruce_planks')
            w.column(x, -14, 1, 5, 'stripped_spruce_log')
            w.column(x, -7, 1, 5, 'stripped_spruce_log')
        else:
            w.put(x, 1, -8, 'spruce_fence') if (x - 6) % 3 == 1 else None    # a gate standing open in every stall
            w.put(x, 1, -13, 'hay_block')
            w.put(x, 5, -7, 'stripped_spruce_log[axis=x]')
    for x in (6, 21):
        box(w, x, x, 1, 5, -14, -8, ('spruce_planks', 'stripped_spruce_log', 'spruce_planks'))
    gable(w, 6, 21, -14, -7, 6, ('dark_oak', 'spruce', 'dark_oak'), 'x', fill=('spruce_planks',), trim='mangrove')
    for x in (8, 14, 20):
        w.put(x, 4, -9, 'lantern[hanging=true]')
        w.put(x, 5, -9, 'chain')
    for x in range(12, 16):                                                  # a cupola on the ridge
        for z in range(-12, -8):
            if x in (12, 15) or z in (-12, -9):
                box(w, x, x, 9, 12, z, z, 'white_terracotta' if x in (12, 15) and z in (-12, -9) else 'spruce_fence')
    hip(w, 12, 15, -12, -9, 13, ('mangrove',), over=1, cap='spruce_fence')
    for x, z in ((-11, -11),):                                               # the wind pump: four legs drawn together, a wheel of vanes
        w.found(x - 4, x + 4, z - 4, z + 4, height=22)
        for k in range(17):
            r = round(3 - k * 0.14)
            for a in (-r, r):
                for b in (-r, r):
                    w.put(x + a, 1 + k, z + b, 'stripped_spruce_log')
            if k % 4 == 3:
                for a in range(-r, r + 1):
                    for c, d in ((a, -r), (a, r), (-r, a), (r, a)):
                        w.put(x + c, 1 + k, z + d, 'spruce_planks')
        for a in range(-1, 2):
            for b in range(-1, 2):
                w.put(x + a, 18, z + b, 'spruce_planks')
        w.put(x, 19, z, 'iron_block')
        w.put(x, 19, z + 1, 'iron_block')
        for a in range(-6, 7):
            for b in range(-6, 7):
                d, t = math.hypot(a, b), math.degrees(math.atan2(b, a)) % 45
                if d <= 6.2 and (d < 1.5 or 2.2 < d and t < 27):
                    w.put(x + a, 19 + b, z + 2, 'iron_block' if d < 1.5 else 'red_wool' if d > 5.2 else 'spruce_planks' if 3.6 < d < 4.4 else 'white_wool')
        for k in range(1, 5):
            w.put(x, 19, z - k, 'red_terracotta' if k > 2 else 'spruce_planks')
        w.put(x, 20, z - 4, 'red_terracotta')
        w.put(x, 18, z - 4, 'red_terracotta')
        for a in range(-2, 3):                                               # the tank it fills
            for b in range(5, 8):
                edge = abs(a) == 2 or b in (5, 7)
                w.put(x + a, 1, z + b, 'spruce_planks' if edge else 'water')
    rail(w, -19, -1, 5, 14, 'spruce_fence', lights=9)
    hollow(w, -1, -1, 1, 4, 7, 10)                                           # the gateway in the pasture's east rail
    for z in (6, 11):
        w.column(-1, z, 1, 6, 'stripped_spruce_log')
    for z in range(5, 13):
        w.put(-1, 7, z, 'dark_oak_log[axis=z]')
    for z, y in ((8, 8), (9, 8), (7, 9), (10, 9), (6, 10), (11, 10)):        # horns
        w.put(-1, y, z, 'bone_block[axis=z]')
    w.put(-1, 6, 8, 'lantern[hanging=true]')
    w.put(-1, 6, 9, 'lantern[hanging=true]')
    hollow(w, 0, 2, 1, 2, 7, 10)
    for z in range(7, 11):
        w.put(0, 0, z, 'packed_mud')
        w.put(1, 0, z, 'packed_mud')
        w.put(2, 0, z, 'packed_mud')
    haystack(w, -15, 6, 2, 3)
    haystack(w, -6, 13, 1, 2)
    for x, z in ((-13, 12), (-12, 12), (-5, 5)):
        w.put(x, w.ground.get((x, z), 0) + 1, z, 'hay_block[axis=x]')
    lamp_post(w, 6, -1, 0)
    lamp_post(w, 6, 7, 0)
    wood(w, (oak, oak, silver), 7, keep=((-10, 9, 12), (13, -10, 11), (-11, -10, 8)))
    w.pois = [(-9, 1 + w.ground[(-9, 9)], 9), (8, 1, -11)]
    keep_clear(w)
    return w


def windmill():
    """A tower mill on its mound: field stone below, plaster above, a gallery halfway up, and sails of canvas on lattice as long as a house."""
    def mound(x, z):
        return max(0.0, 5.4 - math.hypot(x + 8, z + 8) * 0.42)
    w = Farm(1404, blobs=((0, 0, 18, 18), (-10, -10, 11, 11), (9, 10, 9, 8)), hills=0.7, relief=mound,
             spurs=([(0, 0), (-3, -3), (-6, -4)],), depth=16)
    w.cover(FIELD)
    w.cover(('coarse_dirt', 'hay_block', 'coarse_dirt'), 0, area=lambda x, z: 5 < x < 17 and 5 < z < 16 and z % 3 == 0)
    w.flora(['wheat[age=7]'], 80, area=lambda x, z: 5 < x < 17 and 5 < z < 16 and z % 3, on=('grass_block', 'coarse_dirt'))
    w.flora(MEADOW, 200)
    w.pave(PATH)
    cx, cz, y0 = -9, -9, 3
    w.found(cx - 6, cx + 6, cz - 6, cz + 6, ('grass_block', 'coarse_dirt', 'cobblestone', 'grass_block'), height=26, y=y0)
    for k in range(20):
        r = 4.9 - k * 0.11
        for x in range(-6, 7):
            for z in range(-6, 7):
                d = math.hypot(x, z)
                if d > r + 0.2:
                    continue
                y = y0 + 1 + k
                if d > r - 1.1:
                    b = pick(STONES, x, y, z) if k < 6 + noise(x, z, 3, 2) * 2 else 'stripped_oak_log' if k in (12, 19) else pick(PLASTER, x, y, z)
                    w.put(cx + x, y, cz + z, b)
                elif k in (6, 13):
                    w.put(cx + x, y, cz + z, 'oak_planks')
                elif k == 0:
                    w.put(cx + x, y0, cz + z, 'spruce_planks')
    for y in range(y0 + 1, y0 + 4):                                          # ways in, to the south and the east
        for a in (-1, 0, 1):
            for d in (3, 4, 5):
                w.clear(cx + a, y, cz + d)
                w.clear(cx + d, y, cz + a)
    for a in (-1, 0, 1):                                                     # steps down to the road
        for k in range(3):
            w.put(cx + a, y0 - k, cz + 7 + k, stair('cobblestone', 'north'))
            w.put(cx + 7 + k, y0 - k, cz + a, stair('cobblestone', 'west'))
            for j in range(1, 4):
                w.clear(cx + a, y0 - k + j, cz + 7 + k)
                w.clear(cx + 7 + k, y0 - k + j, cz + a)
    w.put(cx, y0 + 5, cz, 'lantern[hanging=true]')
    w.put(cx, y0 + 6, cz, 'oak_planks')
    for x in range(-7, 8):                                                   # the gallery
        for z in range(-7, 8):
            d = math.hypot(x, z)
            if 4.2 < d <= 6.3 and (cx + x, y0 + 8, cz + z) not in w:
                w.put(cx + x, y0 + 8, cz + z, 'spruce_slab[type=top]')
                if d > 5.4:
                    w.put(cx + x, y0 + 9, cz + z, 'oak_fence')
                    if (x * z) % 7 == 6:
                        w.put(cx + x, y0 + 10, cz + z, 'lantern')
    for a in range(0, 360, 60):
        t = math.radians(a + 15)
        w.put(cx + round(5 * math.cos(t)), y0 + 7, cz + round(5 * math.sin(t)), 'stripped_oak_log')
    for ang, y in ((0, 11), (180, 11), (270, 4), (90, 16), (0, 16)):
        t = math.radians(ang)
        for k in (0, 1):
            w.put(cx + round((4.6 - y * 0.1) * math.cos(t)), y0 + y + k, cz + round((4.6 - y * 0.1) * math.sin(t)), 'yellow_stained_glass')
    for k in range(6):                                                       # the cap
        w.disc(cx, y0 + 21 + k, cz, (4.0, 3.8, 3.3, 2.5, 1.5, 0.2)[k], 'bricks' if k % 2 else 'terracotta')
    hub = (cx, y0 + 21, cz + 6)
    for z in range(cz + 2, cz + 7):
        w.put(cx, y0 + 21, z, 'dark_oak_log[axis=z]')
    for q in range(4):                                                       # four sails: a spar, laths, and canvas on one side of it
        (ux, uy), (sx, sy) = ((1, 0), (0, 1), (-1, 0), (0, -1))[q], ((0, 1), (-1, 0), (0, -1), (1, 0))[q]
        for k in range(1, 12):
            w.put(hub[0] + ux * k, hub[1] + uy * k, hub[2] + 1, 'dark_oak_log[axis=x]' if ux else 'dark_oak_log')
            for j in range(1, 4) if k > 2 else ():
                edge = j == 3 or k in (3, 7, 11)
                w.put(hub[0] + ux * k + sx * j, hub[1] + uy * k + sy * j, hub[2] + 1, 'stripped_oak_log' + ('[axis=x]' if ux and j == 3 or uy and j < 3 else '') if edge
                      else 'light_gray_wool' if (k + j) % 5 == 0 else 'white_wool')
    w.put(hub[0], hub[1], hub[2] + 1, 'oak_planks')
    w.put(hub[0], hub[1], hub[2] + 2, 'gold_block')
    for x, z, t in ((3, 4, 0), (-2, 9, 1)):
        lamp_post(w, x, z, t)
    w.found(-16, -9, 6, 12)
    cart(w, -12, 9, 2, load=('hay_block', 'white_wool', 'hay_block'))
    scarecrow(w, 11, 9, 1)
    wood(w, (oak, silver, silver), 9, keep=((cx, cz, 10), (11, 11, 8), (-12, 9, 6), (cx, 0, 5)))
    w.pois = [(cx, y0 + 1, cz), (cx, 1 + w.ground[(cx, cz + 11)], cz + 11)]
    keep_clear(w)
    return w


def wheat_fields():
    """Four fields of ripe wheat behind dry stone walls, and a scarecrow as tall as a church keeping watch over all of them."""
    w = Farm(1405, blobs=((0, 0, 19, 19), (12, 12, 10, 9), (-12, -12, 9, 10)), hills=0.0, depth=13,
             paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    fields = lambda x, z: abs(x - 0.5) > 3.6 and abs(z - 0.5) > 3.6 and math.hypot(x, z) < 21
    w.cover(('coarse_dirt', 'coarse_dirt', 'packed_mud', 'coarse_dirt'), 2, area=fields)
    bx, bz = 10, -9                                                          # the great scarecrow's own corner
    tread = lambda x, z: math.hypot(x - bx, z - bz) < 5.2 or (x % 9 == 4 and fields(x, z))
    w.flora(['wheat[age=7]'] * 7 + ['wheat[age=6]'], 700, area=lambda x, z: fields(x, z) and not tread(x, z))
    w.flora(MEADOW, 90, area=lambda x, z: not fields(x, z))
    w.pave(PATH)
    for (x, z), h in list(w.ground.items()):                                 # the walls along the lanes, with gaps to go in by
        edge = (abs(x - 0.5) == 3.5 and abs(z - 0.5) > 3) or (abs(z - 0.5) == 3.5 and abs(x - 0.5) > 3)
        if edge and math.hypot(x, z) < 17 and (x, z) not in w.road:
            along = z if abs(x - 0.5) == 3.5 else x
            if abs(along) in (8, 9, 10):
                w.put(x, h, z, 'packed_mud')
                w.clear(x, h + 1, z)
            else:
                w.put(x, h + 1, z, pick(('cobblestone', 'mossy_cobblestone', 'andesite'), x, 0, z))
                if (x + z) % 3:
                    w.put(x, h + 2, z, 'cobblestone_slab[type=bottom]')
    for y in range(1, 17):                                                   # the great scarecrow
        w.put(bx, y, bz, 'stripped_spruce_log')
        w.put(bx + 1, y, bz, 'stripped_spruce_log')
    for x in range(-7, 9):
        for y, z in ((11, 0), (10, 0), (11, 1), (10, 1)):
            w.put(bx + x, y, bz + z, 'hay_block[axis=x]' if x in (-7, 8) else 'red_wool' if (x + y) % 4 else 'orange_wool')
    for x in range(-2, 4):                                                   # coat, belt and ragged hem
        for z in (-1, 0, 1, 2):
            for y in range(5, 13):
                if y == 5 and (x + z) % 2 or abs(x - 0.5) > 2 and z in (-1, 2):
                    continue
                w.put(bx + x, y, bz + z, 'brown_wool' if y == 8 else 'yellow_wool' if x in (0, 1) and z == 2 and y % 2 else 'red_wool' if (x + y) % 4 else 'orange_wool')
    for x in range(-2, 4):                                                   # head: sacking with a stitched smile
        for z in range(-2, 4):
            for y in range(13, 18):
                if ((x - 0.5) / 2.9) ** 2 + ((z - 0.5) / 2.9) ** 2 + ((y - 15) / 2.9) ** 2 <= 1:
                    w.put(bx + x, y, bz + z, pick(('smooth_sandstone', 'cut_sandstone', 'birch_planks'), x, y, z))
    for x, y in ((-1, 16), (2, 16), (-1, 14), (0, 13), (1, 13), (2, 14)):
        for z in (4, 3, 2):
            if (bx + x, y, bz + z - 1) in w:
                w.put(bx + x, y, bz + z - 1, 'black_wool')
                break
    for y, r in ((18, 4.6), (19, 2.7), (20, 2.3), (21, 1.6), (22, 0.8)):
        for x in range(-5, 7):
            for z in range(-5, 7):
                if math.hypot(x - 0.5, z - 0.5) <= r:
                    w.put(bx + x, y, bz + z, 'hay_block' if y != 19 else 'red_terracotta')
    for x, z in ((bx - 7, bz), (bx + 8, bz)):                                # a lantern swinging from either hand
        w.put(x, 9, z, 'chain')
        w.put(x, 8, z, 'lantern[hanging=true]')
    for x, z in ((-9, -8), (-13, -11)):
        haystack(w, x, z, 2, 4)
    haystack(w, 9, 12, 2, 3)
    w.found(-14, -7, 7, 11, ('coarse_dirt',))
    cart(w, -11, 9, 0)
    for x, z, t in ((3, -7, 2), (-2, 8, 0), (8, 4, 3), (-8, -2, 1)):
        lamp_post(w, x, z, t) if (x, z) not in w.road and (x + 1, z) not in w.road else None
    w.pois = [(4, 1, -9), (0, 1, 0)]
    keep_clear(w)
    return w


def village_green():
    """Three cottages and a pump round the green, under an oak so old its boughs reach every one of them."""
    ring = [(round(10 * math.cos(math.radians(a))), round(10 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Farm(1406, blobs=((0, 0, 20, 20), (13, 13, 9, 9), (-14, -12, 8, 9), (13, -13, 8, 8)), hills=0.7, r=20,
             paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 10 // D, DOCKS[i][1] * 10 // D)] for i in range(4)])
    w.cover(FIELD, area=lambda x, z: math.hypot(x, z) > 12)
    w.cover(('moss_block', 'grass_block', 'grass_block'), 3, area=lambda x, z: math.hypot(x, z) < 5)
    w.flora(MEADOW, 170, area=lambda x, z: math.hypot(x, z) > 5)
    w.pave(('dirt_path', 'dirt_path', 'packed_mud', 'cobblestone'))
    for y in range(1, 15):                                                   # the oak
        w.disc(0, y, 0, max(1.0, 2.7 - y * 0.12), 'oak_log')
    for a in range(0, 360, 45):
        t = math.radians(a + 10)
        w.line((0, 2, 0), (round(4 * math.cos(t)), 1, round(4 * math.sin(t))), 'oak_log')
    for i, a in enumerate(range(0, 360, 60)):
        t = math.radians(a + 30)
        far = 8 if i % 2 else 6
        ex, ez, ey = round(far * math.cos(t)), round(far * math.sin(t)), 14 + i % 3
        w.line((0, 9 + i % 3, 0), (ex, ey, ez), 'oak_log')
        w.ball(ex, ey + 2, ez, 4.6, 3.1, 'oak_leaves', holes=0.05)
        w.column(ex, ez, ey - 3, ey - 1, 'chain')
        w.put(ex, ey - 4, ez, 'lantern[hanging=true]')
    w.ball(0, 18, 0, 6.6, 4.4, 'oak_leaves', holes=0.04)
    for x, z, t in ((0, 6, 0), (0, -6, 2), (6, 0, 3), (-6, 0, 1)):
        bench(w, x, z, t)
    for x, z, t, roof, walls in ((13, 13, 1, ('brick', 'brick', 'mangrove'), PLASTER), (-14, -12, 3, ('mangrove', 'brick', 'mangrove'), ('birch_planks', 'white_terracotta')),
                                 (13, -13, 1, ('spruce', 'dark_oak', 'spruce'), ('yellow_terracotta', 'smooth_sandstone', 'yellow_terracotta'))):
        s = Stamp(w, x, z, t)
        a, b = s.at(-5, -4), s.at(5, 5)
        w.found(min(a[0], b[0]), max(a[0], b[0]), min(a[1], b[1]), max(a[1], b[1]), ('coarse_dirt', 'grass_block', 'grass_block'))
        house(s, -4, 4, -3, 3, 4, walls, STONES, 'stripped_oak_log', roof, 'x', ('south', 1), trim='dark_oak')
        s.column(-3, -4, 1, 9, 'bricks')
        s.put(-3, 10, -4, 'brick_wall')
        for a in (-3, -2, 2, 3):
            s.put(a, 1, 4, 'moss_block')
            s.put(a, 2, 4, ('poppy', 'dandelion', 'cornflower', 'oxeye_daisy')[a % 4])
    w.found(-16, -10, 9, 15, ('cobblestone', 'stone_bricks', 'mossy_cobblestone'))      # the pump, under a little roof
    s = Stamp(w, -13, 12, 0)
    for a in (-2, 2):
        for b in (-2, 2):
            s.column(a, b, 1, 4, 'stripped_oak_log')
    for a in range(-1, 2):
        for b in range(-1, 2):
            s.put(a, 1, b, 'water' if a == b == 0 else 'stone_bricks')
    s.column(0, -1, 2, 4, 'oak_fence')
    hip(s, -2, 2, -2, 2, 5, TILES, over=1)
    notice_board(w, -4, 14, 0) if clear_of(w, -4, 14, 3) else notice_board(w, -9, 6, 1) if clear_of(w, -9, 6, 3) else None
    for x, z, t in ((3, 13, 0), (-3, -13, 2), (13, -3, 1), (-13, 3, 3)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    w.pois = [(0, 1, 7), (13 - 6, 1, 13 - 6)]
    keep_clear(w)
    return w


def covered_bridge():
    """A river in a deep bed, a long red bridge roofed like a barn to cross it by, and a water mill turning on the far bank."""
    river = lambda z: -8 + 2.4 * math.sin(z / 6.0)
    w = Farm(1407, blobs=((0, 0, 20, 18), (-10, -10, 10, 11), (-9, 11, 10, 10)), hills=1.6, depth=17,
             paths=[[(0, -D), (3, -9), (2, 0)], [(D, 0), (2, 0)], [(0, D), (4, 9), (2, 0)], [(-D, 0), (2, 0)], [(2, 0), (3, 6), (-3, 9)]])
    w.cover(FIELD)
    w.flora(MEADOW, 200)
    w.pave(PATH)
    wet = set()
    for (x, z), h in list(w.ground.items()):                                 # the river, in a bed four blocks down
        e = abs(x - river(z))
        if e > 4.6 or any(math.hypot(x - a, z - b) < 4 for a, b in DOCKS):
            continue
        floor = -4 if e <= 2.8 else -3 if e <= 3.6 else -1
        for y in range(floor + 1, 12):
            w.clear(x, y, z)
        for y in range(floor - 4, floor + 1):
            w.put(x, y, z, 'stone')
        w.put(x, floor, z, 'water' if floor == -4 else pick(('grass_block', 'mossy_cobblestone', 'coarse_dirt', 'stone'), x, floor, z, 2))
        w.put(x, floor - 1, z, 'clay' if floor == -4 else 'dirt')
        w.ground[(x, z)] = floor
        wet.add((x, z)) if floor == -4 else None
    red, white = ('red_terracotta', 'red_concrete', 'mangrove_planks', 'red_terracotta'), 'white_terracotta'
    for x in range(-15, 0):                                                  # the bridge
        for z in range(-3, 5):
            deck = -2 <= z <= 3
            if deck:
                w.put(x, 0, z, 'spruce_planks' if x % 3 else 'dark_oak_planks')
                hollow(w, x, x, 1, 6, z, z)
                w.ground.setdefault((x, z), 0)
            w.put(x, -1, z, 'dark_oak_log[axis=x]' if z in (-2, 3) else 'spruce_planks') if deck and x not in (-15, -1) else None
        for z in (-2, 3):
            for y in range(1, 6):
                frame = x in (-15, -1) or y == 5 or x % 7 == 6
                window = y in (3, 4) and not frame
                if not window:
                    w.put(x, y, z, 'stripped_dark_oak_log' if frame and y < 5 else 'dark_oak_log[axis=x]' if frame else pick(red, x, y, z))
    gable(w, -15, -1, -2, 3, 6, ('dark_oak', 'spruce', 'dark_oak'), 'x', over=1, fill=(white, 'red_terracotta'), trim='birch')
    for x in (-12, -8, -4):
        w.put(x, 5, 0, 'lantern[hanging=true]')
        w.put(x, 6, 0, 'chain')
        w.put(x, 7, 0, 'chain')
    for x in (-12, -4):                                                      # stone piers down to the bed
        box(w, x, x + 1, -6, -2, -2, 3, STONES)
    mx, mz = -16, 11                                                         # the mill on the west bank, its wheel in the water
    w.found(mx - 3, mx + 4, mz - 4, mz + 4, ('cobblestone', 'packed_mud'), height=14)
    house(w, mx - 3, mx + 3, mz - 3, mz + 3, 6, PLASTER, STONES, 'stripped_oak_log', TILES, 'z', ('north', 1), trim='dark_oak')
    wx, wy = round(river(mz)) - 1, -1
    for y in range(-6, 6):
        for z in range(-6, 7):
            d = math.hypot(y, z)
            for x in (wx - 1, wx):
                if 3.6 <= d <= 4.7 or d <= 0.8 or d < 4 and (y == 0 or z == 0 or abs(y) == abs(z)):
                    w.put(x, wy + y + 1, mz + z, 'dark_oak_planks' if d >= 3.6 else 'stripped_spruce_log' if d <= 0.8 else 'spruce_planks')
    for x in range(mx + 4, wx):
        w.put(x, wy + 1, mz, 'stripped_spruce_log[axis=x]')
    for k in range(5):                                                       # a stair down to the water, by the east bank
        for a in (0, 1):
            for y in range(1 - k, 5):
                w.clear(-1 - k, y, 9 + a)
            w.put(-1 - k, -k, 9 + a, 'spruce_slab[type=top]' if k % 2 else 'spruce_planks') if k < 4 else None
            if k < 4:
                w.ground[(-1 - k, 9 + a)] = -k
                w.put(-1 - k, -k - 1, 9 + a, 'stone')
    lamp_post(w, 5, 4, 0)
    lamp_post(w, 5, -5, 0)
    notice_board(w, 8, -4, 0) if clear_of(w, 8, -4, 2) else None
    wood(w, (oak, oak, silver), 12, keep=((-8, 0, 10), (mx, mz, 9), (-8, 10, 6), (-8, -11, 5), (8, -4, 5)))
    w.pois = [(-8, 1, 0), (3, 1, 6)]
    keep_clear(w)
    return w


def barn():
    """A great red barn with the road running straight through it, a hayloft to climb to, and a silo at its shoulder."""
    w = Farm(1408, blobs=((0, 0, 19, 18), (12, -9, 10, 10), (-13, 9, 9, 9)), hills=0.8, depth=15,
             paths=[[(0, -D), (0, D)], [(D, 0), (10, 9), (0, 11)], [(-D, 0), (-10, 9), (0, 11)]])
    w.cover(FIELD)
    w.flora(MEADOW, 190)
    w.pave(PATH)
    red = ('red_terracotta', 'red_concrete', 'mangrove_planks', 'red_terracotta', 'red_terracotta')
    x0, x1, z0, z1, top = -7, 8, -12, 5, 6
    w.found(x0 - 1, x1 + 1, z0 - 1, z1 + 1, ('packed_mud', 'coarse_dirt', 'packed_mud', 'spruce_planks'), height=20)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            side, end = x in (x0, x1), z in (z0, z1)
            if not (side or end):
                continue
            for y in range(1, top + 1):
                if end and -2 <= x <= 3 and y <= 5:
                    continue
                trim = (side and end) or y == top or (end and x in (-3, 4)) or (end and y == 6)
                b = 'white_concrete' if trim else 'cobblestone' if y == 1 else pick(red, x, y, z)
                if side and y in (3, 4) and (z - z0) % 5 == 2:
                    b = 'glass_pane'
                w.put(x, y, z, b)
    gable(w, x0, x1, z0, z1, top + 1, ('dark_oak', 'spruce', 'dark_oak'), 'z', over=1, trim='birch', fill=red, heights=(-1, 1, 3, 5, 6, 7, 8, 9, 10))
    for z in (z0, z1):                                                       # the white cross over the doors, and the loft's hatch
        for k in range(4):
            w.put(-1 + k, 8 + k, z, 'white_concrete')
            w.put(2 - k, 8 + k, z, 'white_concrete')
        for x in (0, 1):
            for y in (13, 14):
                w.clear(x, y, z)
            w.put(x, 15, z, 'white_concrete')
            w.put(x, 12, z, 'white_concrete')
    for x in list(range(x0 + 1, -2)) + list(range(4, x1)):                   # lofts down both sides, with a stair up to the east one
        for z in range(z0 + 1, z1):
            w.put(x, 6, z, 'spruce_planks')
            if x in (-3, 4) and z not in (-2, -1, 0):
                w.put(x, 7, z, 'spruce_fence')
            elif x not in (-3, 4) and noise(x, z, 5, 3) > 0.5:
                w.put(x, 7, z, 'hay_block' if (x + z) % 2 else 'hay_block[axis=x]')
    for k in range(6):
        for a in (6, 7):
            z = 3 - k
            for y in range(1 + k, 9):
                w.clear(a, y, z)
            w.put(a, 1 + k, z, stair('spruce', 'north'))
            if k:
                box(w, a, a, 1, k, z, z, 'hay_block')
    for a in (6, 7):
        w.put(a, 6, -3, 'spruce_planks')
        hollow(w, a, a, 7, 8, -4, -2)
    for x in (-3, 4):
        for z in (-9, -4, 1):
            w.column(x, z, 1, 5, 'stripped_spruce_log')
            w.put(x + (1 if x < 0 else -1), 5, z, 'lantern[hanging=true]')
            w.put(x + (1 if x < 0 else -1), 6, z, 'spruce_planks')
    for x, z in ((-6, -10), (-5, -10), (-6, -6), (-6, 2), (-5, 2), (6, -10), (7, -10), (7, -9)):
        w.column(x, z, 1, 1 + (x + z) % 2, 'hay_block')
    sx, sz = 14, -9                                                          # the silo
    w.found(sx - 3, sx + 3, sz - 3, sz + 3, ('cobblestone', 'andesite'), height=20)
    for y in range(1, 17):
        w.disc(sx, y, sz, 2.8, 'light_gray_concrete' if y % 5 else 'polished_andesite', inner=1.9)
        w.put(sx, y, sz + 3, 'iron_bars') if y > 2 else None
    w.disc(sx, 17, sz, 3.4, 'red_terracotta')
    w.disc(sx, 18, sz, 2.6, 'red_concrete')
    w.disc(sx, 19, sz, 1.4, 'red_terracotta')
    w.put(sx, 20, sz, 'oak_fence')
    w.found(-17, -10, 6, 12, None)
    haystack(w, -14, 11, 2, 3)
    cart(w, 13, 2, 3) if clear_of(w, 13, 2, 2) else None
    rail(w, -18, -10, -12, -4, 'oak_fence', lights=8)
    hollow(w, -10, -10, 1, 3, -9, -7)
    for x, z, t in ((3, 14, 0), (-3, 8, 2), (-4, -15, 2)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    wood(w, (oak, silver), 8, keep=((0, -3, 14), (sx, sz, 6), (-14, -8, 7), (-14, 10, 5), (13, 2, 6)))
    hollow(w, 5, 5, 7, 8, -7, -5)
    w.pois = [(0, 1, -3), (5, 7, -6)]
    keep_clear(w)
    return w


def picnic_hill():
    """A steep green hill with a path winding up to one tree and a spread of chequered rugs, and a striped balloon straining at its rope."""
    def hill(x, z):
        return max(0.0, 9.6 - math.hypot(x + 3, z + 2) * 0.78)
    trail = [(13, 4), (9, 9), (1, 11), (-8, 9), (-13, 2), (-11, -7), (-5, -11), (3, -9), (6, -4), (5, 1), (-1, 2)]
    w = Farm(1409, blobs=((0, 0, 19, 19), (14, -12, 8, 8), (-12, 11, 9, 8)), hills=0.0, relief=None, depth=17,
             paths=[[(0, -D), (9, -14), (13, -5), (13, 4)], [(D, 0), (13, 4)], [(0, D), (6, 14), (13, 4)], [(-D, 0), (-17, 7), (-9, 15), (0, D)], trail])
    length = sum(math.dist(a, b) for a, b in zip(trail, trail[1:]))
    climb, run = {}, 0.0
    for a, b in zip(trail, trail[1:]):                                       # the trail's own height, rising evenly from the foot to the top
        for x, z in atlas_grass.cells([a, b]):
            t = max(0.0, min(1.0, ((x - a[0]) * (b[0] - a[0]) + (z - a[1]) * (b[1] - a[1])) / math.dist(a, b) ** 2))
            climb.setdefault((x, z), (run + t * math.dist(a, b)) / length * 8.9)
        run += math.dist(a, b)
    for x, z in list(w.ground):
        if (x, z) in climb:
            h = min(8, round(climb[(x, z)]))
        elif (x, z) in w.road or any(math.hypot(x - a, z - b) < 5 for a, b in DOCKS):
            h = 0
        else:
            h = hill(x, z)
            near = sorted((math.hypot(x - a, z - b), c) for (a, b), c in climb.items())[0]
            flat = min((math.hypot(x - a, z - b) for a, b in w.road if (a, b) not in climb), default=99)
            h = near[1] if near[0] < 2 else h + (near[1] - h) * max(0, (4.5 - near[0]) / 4.5)
            h = round(h * min(1, max(0, (flat - 1) / 3)))
        for y in range(1, h + 1):
            w.put(x, y, z, 'dirt' if y > h - 3 else pick(ROCK, x, y, z, 3))
        w.put(x, h, z, 'grass_block')
        w.ground[(x, z)] = h
    w.cover(FIELD)
    w.flora(MEADOW + ['dandelion', 'oxeye_daisy'] * 3, 330)
    w.pave(PATH, step='oak')
    tx, tz = -4, -1                                                          # the tree on top, and the rugs under it
    top = 8
    for x in range(-8, 2):
        for z in range(-6, 6):
            if math.hypot(x + 3, z) <= 4.6:
                for y in range(1, top):
                    w.put(x, y, z, 'dirt')
                for y in range(top + 1, top + 7):
                    w.clear(x, y, z)
                w.put(x, top, z, 'grass_block')
                w.ground[(x, z)] = top
    crown(w, tx - 1, tz - 2, h=7, r=3.6, limbs=5, roots=True)
    w.put(tx + 1, top + 5, tz - 1, 'lantern[hanging=true]')
    w.put(tx + 1, top + 6, tz - 1, 'chain')
    for x0, z0, c in ((-2, 1, 'red_carpet'), (-6, 2, 'light_blue_carpet')):
        for a in range(3):
            for b in range(3):
                x, z = x0 + a, z0 + b
                if w.ground.get((x, z)) == top and (x, z) not in w.road:
                    w.put(x, top + 1, z, c if (a + b) % 2 == 0 else 'white_carpet')
        w.put(x0 + 1, top + 1, z0 + 1, 'hay_block' if c == 'red_carpet' else 'melon')
    bx, bz = 14, -13                                                         # the balloon
    w.found(bx - 3, bx + 3, bz - 3, bz + 3, height=30)
    stripes = ('red_wool', 'red_wool', 'white_wool', 'yellow_wool', 'yellow_wool', 'white_wool', 'orange_wool', 'orange_wool', 'white_wool')
    for y in range(-7, 9):
        r = 6.4 * math.sqrt(max(0, 1 - (y / 8.0) ** 2)) if y >= 0 else 6.4 * (1 - (abs(y) / 7.5) ** 1.7)
        for x in range(-7, 8):
            for z in range(-7, 8):
                d = math.hypot(x, z)
                if d <= r + 0.2 and (d > r - 1.1 or y > 6):
                    w.put(bx + x, 21 + y, bz + z, stripes[int((math.degrees(math.atan2(z, x)) % 360) / 40)] if y not in (-1, 0) else 'white_wool')
    for a in (-1, 1):
        for b in (-1, 1):
            w.column(bx + a, bz + b, 11, 14, 'chain')
    for a in range(-1, 2):
        for b in range(-1, 2):
            w.put(bx + a, 8, bz + b, 'stripped_oak_log')
            if a or b:
                w.put(bx + a, 9, bz + b, 'hay_block')
                w.put(bx + a, 10, bz + b, 'oak_slab[type=bottom]')
    w.put(bx, 13, bz, GLOW)
    for a, b in ((-3, -3), (3, 3), (-3, 3)):
        w.put(bx + a, 1, bz + b, 'stripped_oak_log')
        w.line((bx + a, 2, bz + b), (bx + (a > 0) - (a < 0), 8, bz + (b > 0) - (b < 0)), 'oak_fence')
    for x, z, t in ((9, 11, 0), (-14, -8, 0), (15, 5, 0)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    wood(w, (oak, silver), 7, keep=((-3, 0, 12), (bx, bz, 8)))
    w.pois = [(-1, top + 1, 0), (13, 1, 4)]
    keep_clear(w)
    return w


def schoolhouse():
    """A white school with a red roof and a belfry, a yard with a slide and swings, and a pencil someone has stood up as a flagpole."""
    w = Farm(1410, blobs=((-6, -8, 17, 13), (5, 8, 16, 13)), hills=0.8,
             paths=[[(0, -D), (3, -12), (3, 0)], [(D, 0), (3, 0)], [(0, D), (-1, 9), (3, 0)], [(-D, 0), (3, 0)], [(-7, 0), (-7, -4)]])
    w.cover(FIELD)
    w.flora(MEADOW, 170)
    w.pave(PATH)
    w.found(-17, 0, -15, -3, ('coarse_dirt', 'packed_mud', 'grass_block'), height=16)
    white = ('calcite', 'smooth_quartz', 'white_concrete', 'calcite')
    house(w, -16, -1, -14, -6, 6, white, ('bricks', 'bricks', 'terracotta'), 'stripped_birch_log', TILES, 'x', ('south', 0), trim='birch', floor=('oak_planks', 'spruce_planks'))
    for x in range(-10, -5):                                                 # the porch, with the belfry over it
        for z in range(-6, -3):
            edge = x in (-10, -6)
            for y in range(1, 11):
                if edge or (z == -4 and y > 4):
                    w.put(x, y, z, 'stripped_birch_log' if edge and z in (-6, -4) else pick(white, x, y, z))
                elif y <= 4:
                    w.clear(x, y, z)
            w.put(x, 0, z, 'polished_andesite')
            w.put(x, 5, z, 'oak_planks')
            w.put(x, 11, z, 'oak_planks')
            if edge and z in (-6, -4):
                w.column(x, z, 12, 14, 'stripped_birch_log')
    hollow(w, -9, -7, 1, 4, -7, -6)
    w.put(-8, 8, -4, 'yellow_stained_glass')
    w.put(-8, 14, -5, 'bell[attachment=ceiling,facing=north]')
    for x in range(-10, -5):
        for z in range(-6, -3):
            w.put(x, 15, z, 'bricks')
    hip(w, -10, -6, -6, -4, 16, ('brick', 'mangrove'), over=1)
    w.put(-8, 18, -5, 'gold_block')
    w.put(-8, 4, -5, 'lantern[hanging=true]')
    for x in range(-14, -2, 3):                                              # desks in rows, and the board on the west wall
        for z in (-12, -9):
            w.put(x, 1, z, 'oak_slab[type=bottom]')
            w.put(x + 1, 1, z, 'spruce_stairs[facing=east,half=bottom]')
    for z in range(-12, -7):
        w.put(-15, 3, z, 'green_terracotta' if z not in (-12, -8) else 'stripped_oak_log')
        w.put(-15, 4, z, 'green_terracotta' if z not in (-12, -8) else 'stripped_oak_log')
    px, pz = 11, -9                                                          # the pencil
    w.found(px - 3, px + 3, pz - 3, pz + 3, ('polished_andesite', 'andesite', 'stone_bricks'), height=20)
    for y in range(1, 17):
        for x in range(-1, 2):
            for z in range(-1, 2):
                b = 'pink_concrete' if y < 3 else 'iron_block' if y == 3 else 'orange_terracotta' if abs(x) == abs(z) == 1 else 'yellow_concrete'
                w.put(px + x, y, pz + z, b)
    w.disc(px, 17, pz, 1.0, 'birch_planks')
    w.put(px, 18, pz, 'birch_planks')
    w.put(px, 19, pz, 'black_concrete')
    for x in range(1, 7):
        for y in range(12, 16):
            w.put(px + 1 + x, y + (x % 4 == 3), pz, ('red_wool', 'white_wool', 'red_wool', 'white_wool')[y - 12])
    gx, gz = 9, 9                                                            # the slide: a tower, a stair up the back, a chute down the front
    w.found(gx - 5, gx + 8, gz - 3, gz + 4, ('coarse_dirt', 'packed_mud', 'coarse_dirt'), height=12)
    for a in (-1, 1):
        for b in (-1, 1):
            w.column(gx + a, gz + b, 1, 9, 'stripped_oak_log')
    for a in range(-1, 2):
        for b in range(-1, 2):
            w.put(gx + a, 5, gz + b, 'oak_planks')
    hip(w, gx - 1, gx + 1, gz - 1, gz + 1, 10, ('acacia', 'mangrove'), over=1)
    for k in range(5):
        w.put(gx - 6 + k, 1 + k, gz, stair('oak', 'east'))
        box(w, gx - 6 + k, gx - 6 + k, 0, k, gz, gz, 'oak_planks') if k else None
        for b in (-1, 1):
            w.put(gx - 6 + k, 2 + k, gz + b, 'oak_fence')
    for k in range(5):
        w.put(gx + 2 + k, 5 - k, gz, stair('smooth_quartz', 'west'))
        for b in (-1, 1):
            w.put(gx + 2 + k, 5 - k, gz + b, 'light_blue_concrete')
    for a in range(-4, 5):                                                   # swings
        w.put(gx + a, 6, gz + 7, 'stripped_oak_log[axis=x]') if abs(a) < 5 else None
    for a in (-4, 0, 4):
        w.column(gx + a, gz + 7, w.ground.get((gx + a, gz + 7), 0) + 1, 5, 'stripped_oak_log')
    for a, c in ((-2, 'red_wool'), (2, 'blue_wool')):
        for y in range(2, 6):
            w.put(gx + a, y, gz + 7, 'chain' if y > 2 else c)
    for k, c in enumerate(('red', 'orange', 'yellow', 'lime', 'light_blue', 'blue')):      # hopscotch
        for b in ((0,) if k % 3 else (-1, 1)):
            if w.ground.get((-10 + k, 5 + b)) is not None:
                w.put(-10 + k, w.ground[(-10 + k, 5 + b)], 5 + b, f'{c}_terracotta')
                w.clear(-10 + k, w.ground[(-10 + k, 5 + b)] + 1, 5 + b)
    rail(w, -14, -3, 3, 8, 'birch_fence', lights=8)
    hollow(w, -9, -8, 1, 3, 3, 3)
    for x, z, t in ((1, 4, 2), (6, -4, 0), (-13, 1, 0)):
        lamp_post(w, x, z, t, post='birch_fence') if clear_of(w, x, z, 0) else None
    wood(w, (oak, silver), 8, keep=((-8, -9, 13), (px, pz, 6), (gx + 1, gz + 2, 9), (-9, 5, 8)))
    w.pois = [(-8, 1, -10), (3, 1, 2)]
    keep_clear(w)
    return w


def clock_square():
    """A clock tower on four arches over the crossroads, a face to each road, and a square laid out round it like a second dial."""
    w = Farm(1411, blobs=((0, 0, 17, 17), (13, 13, 7, 7), (-13, 13, 7, 7), (13, -13, 7, 7), (-13, -13, 7, 7)), hills=0.0, rough=0.08, depth=16,
             paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]])
    w.cover(FIELD, area=lambda x, z: math.hypot(x, z) > 14)
    w.flora(MEADOW, 90, area=lambda x, z: math.hypot(x, z) > 13)
    w.pave(('stone_bricks', 'andesite', 'cobblestone', 'polished_andesite'))
    for (x, z) in list(w.ground):
        d = math.hypot(x - 0.5, z - 0.5)
        if d <= 13:
            a = math.degrees(math.atan2(z - 0.5, x - 0.5)) % 30
            mark = min(a, 30 - a) * d / 57 < 0.8
            w.put(x, 0, z, 'black_concrete' if mark and 10 < d <= 12.4 else 'white_terracotta' if 9.6 < d <= 12.4 else 'bricks' if d > 12.4 or 8.9 < d <= 9.6
                  else pick(('stone_bricks', 'andesite', 'cobblestone', 'polished_andesite', 'stone'), x, 0, z, 2))
            for y in range(1, 4):
                w.clear(x, y, z)
    for x in range(-4, 6):                                                   # four piers and four arches
        for z in range(-4, 6):
            u, v = abs(x - 0.5), abs(z - 0.5)
            if max(u, v) > 4:
                if u == v:
                    w.column(x, z, 1, 3, 'stone_brick_wall')
                    w.put(x, 4, z, 'lantern')
                continue
            pier = u > 1.6 and v > 1.6
            for y in range(1, 23):
                if y <= 6:
                    if pier or (max(u, v) > 2.6 and y == 6):
                        w.put(x, y, z, pick(('stone_bricks', 'bricks', 'andesite', 'stone_bricks'), x, y, z) if y > 1 else 'polished_andesite')
                elif y == 7 or y == 21:
                    w.put(x, y, z, 'polished_andesite' if max(u, v) > 3 else 'oak_planks')
                elif max(u, v) > 3 or (max(u, v) > 2.2 and y < 11):
                    corner = u > 3 and v > 3
                    w.put(x, y, z, pick(('stone_bricks', 'andesite'), x, y, z) if corner else pick(('bricks', 'bricks', 'terracotta', 'bricks'), x, y, z))
    for y, x in ((5, -1), (5, 2)):
        for z in (-3, 4):
            w.put(x, 6, z, stair('stone_brick', 'west' if x < 0 else 'east', 'top'))
            w.put(z, 6, x, stair('stone_brick', 'north' if x < 0 else 'south', 'top'))
    for u in range(-4, 6):                                                   # the four faces, standing a block proud of the brick
        for y in range(11, 21):
            d = math.hypot(u - 0.5, y - 15.5)
            if d > 4.0:
                continue
            tick = d > 2.9 and (abs(u - 0.5) < 1 or abs(y - 15.5) < 1)
            hand = (u in (0, 1) and 15 <= y <= 18 and u == 1) or (y == 15 and 0 <= u <= 2) or (u == 2 and y == 14)
            b = 'dark_oak_planks' if d > 3.6 else 'black_concrete' if hand else 'gold_block' if tick else 'white_concrete' if d < 2.4 else 'smooth_quartz'
            for at in ((u, y, 5), (1 - u, y, -4), (5, y, 1 - u), (-4, y, u)):
                w.put(*at, b)
    for x in range(-4, 6):                                                   # a cornice, the lantern room and a steep roof
        for z in range(-4, 6):
            u, v = abs(x - 0.5), abs(z - 0.5)
            if max(u, v) > 4:
                w.put(x, 22, z, 'stone_brick_slab[type=bottom]')
            elif max(u, v) > 3:
                w.put(x, 22, z, 'polished_andesite')
            if max(u, v) == 2.5:
                w.column(x, z, 22, 25, 'stripped_oak_log' if u == v else 'yellow_stained_glass')
            elif max(u, v) < 1:
                w.column(x, z, 22, 25, GLOW)
    top = hip(w, -2, 3, -2, 3, 26, ('brick', 'mangrove', 'brick'), over=2, steep=2)
    w.column(0, 0, top, top + 3, 'oak_fence')
    w.put(1, top + 2, 0, 'gold_block')
    w.put(0, top + 4, 0, 'gold_block')
    w.put(0, 6, 0, 'lantern[hanging=true]')
    for sx, sz in ((-13, -13), (14, -13), (-13, 14), (14, 14)):              # a clipped tree in a brick bed at each corner
        for a in range(-2, 3):
            for b in range(-2, 3):
                if (sx + a, sz + b) in w.ground and max(abs(a), abs(b)) == 2:
                    w.put(sx + a, w.ground[(sx + a, sz + b)] + 1, sz + b, 'brick_slab[type=bottom]')
        w.ground.setdefault((sx, sz), 0)
        w.column(sx, sz, 1, 3, 'oak_log')
        for k, r in enumerate((2.0, 1.7, 1.2, 1.7, 1.2, 0.5)):
            for a in range(-2, 3):
                for b in range(-2, 3):
                    if math.hypot(a, b) <= r + 0.2:
                        w.setdefault((sx + a, 4 + k, sz + b), 'oak_leaves')
    for x, z, t in ((8, 8, 3), (-7, 8, 0), (8, -7, 2), (-7, -7, 1)):
        bench(w, x, z, t, 'dark_oak')
    for x, z, t in ((6, 9, 0), (-6, 9, 2), (6, -8, 0), (-6, -8, 2)):
        lamp_post(w, x, z, t, post='dark_oak_fence', foot='stone_brick_wall')
    w.pois = [(0, 1, 0), (8, 1, 5)]
    keep_clear(w)
    return w


def sunflower_rows():
    """Sunflowers in rows to the island's edge, and among them three that never stopped growing, the tallest higher than a house."""
    w = Farm(1412, blobs=((0, 0, 20, 17), (-9, -11, 11, 9), (10, 11, 11, 9)), hills=1.2,
             spurs=([(0, 0), (-5, -5), (-9, -4)],))
    rows = lambda x, z: math.hypot(x, z) > 5 and (x + z) % 4 in (0, 1)
    w.cover(('coarse_dirt', 'coarse_dirt', 'packed_mud'), 2, area=rows)
    w.cover(FIELD)
    keep = ((-10, -10), (11, -8), (9, 11), (-11, 9))
    w.flora(['sunflower'], 330, area=lambda x, z: rows(x, z) and all(math.hypot(x - a, z - b) > 3 for a, b in keep) and math.hypot(x + 9, z + 4) > 3)
    w.flora(MEADOW, 120, area=lambda x, z: not rows(x, z))
    w.pave(PATH)

    def giant(x, z, h, r, lean):
        y0 = w.ground[(x, z)]
        for k in range(h + 1):
            px = x + round(lean * (k / h) ** 2)
            w.put(px, y0 + k, z, 'lime_terracotta' if k % 3 else 'green_terracotta')
            if h > 12:
                w.put(px + 1, y0 + k, z, 'green_terracotta' if k % 4 else 'lime_terracotta')
        for k, side in ((h // 3, 1), (h // 2, -1), (2 * h // 3, 1)):         # leaves off the stalk
            px = x + round(lean * (k / h) ** 2)
            for a in range(1, 5):
                for b in range(-1, 2):
                    if abs(b) < 2 - (a == 4) and not (a == 1 and b):
                        w.put(px + side * a + (side > 0 and h > 12), y0 + k + (1 if a in (2, 3) else 0), z + b, 'green_wool' if (a + b) % 2 else 'lime_terracotta')
        cx, cy = x + lean, y0 + h
        for a in range(-r - 3, r + 4):                                       # the face, tipped to the south
            for b in range(-r - 3, r + 4):
                d, t = math.hypot(a, b), math.degrees(math.atan2(b, a)) % 30
                petal = r + 1.2 + 1.4 * math.cos(math.radians((t - 15) * 6))
                z1 = z + 1 - (b > r // 2) + (b < -r // 2)
                if d <= r - 1:
                    w.put(cx + a, cy + b, z1 + 1, pick(('brown_concrete', 'brown_terracotta', 'brown_wool'), a, b, 0) if (a + b) % 2 or d < 1 else 'black_terracotta')
                    w.put(cx + a, cy + b, z1, 'green_terracotta')
                elif d <= petal + 0.3:
                    w.put(cx + a, cy + b, z1, 'orange_concrete' if d < r + 0.6 else pick(('yellow_concrete', 'yellow_wool', 'yellow_concrete'), a, b, 1))
    giant(-10, -10, 16, 4, 2)
    giant(11, -8, 9, 3, -1)
    giant(8, 11, 11, 3, 0)
    for x, z in ((-8, -7), (12, -5), (6, 13)):
        w.put(x, w.ground.get((x, z), 0) + 1, z, GLOW) if clear_of(w, x, z, 0) else None
    w.found(-14, -8, 7, 12, ('coarse_dirt', 'packed_mud'))
    cart(w, -11, 9, 1, load=('yellow_wool', 'hay_block', 'yellow_wool'))
    for x, z, t in ((3, -4, 0), (-3, 5, 2)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    w.pois = [(-8, 1, -4), (0, 1, 0)]
    keep_clear(w)
    return w


def duck_pond():
    """A broad pond with a boardwalk over it, and sitting in the middle, painted and very pleased with itself, a wooden duck the size of a house."""
    shape = lambda x, z: math.hypot((x + 1) / 13.5, (z - 1) / 12.5) + (noise(x, z, 41, 4) - 0.5) * 0.3
    ring = [(14, -5), (10, -12), (0, -15), (-11, -11), (-15, 0), (-11, 11), (0, 15), (11, 11), (14, 3), (14, -5)]
    w = Farm(1413, blobs=((0, 0, 20, 20), (-13, 13, 8, 8), (13, -13, 8, 8)), hills=0.5, depth=16,
             paths=[ring, [(0, -D), (0, -15)], [(D, 0), (14, 0)], [(0, D), (0, 15)], [(-D, 0), (-15, 0)], [(0, 15), (0, 11)]])
    w.cover(FIELD)
    w.flora(MEADOW, 170)
    w.pave(PATH)
    wet = pond(w, shape, deep=3, rim=('grass_block', 'moss_block', 'mud', 'coarse_dirt'))
    for x, z in sorted(wet):
        if w.r.random() < 0.05 and math.hypot(x, z) > 7:
            w.put(x, 1, z, 'lily_pad')
    cx, cz = 0, -1                                                           # the duck, looking south-east
    def lump(ax, ay, az, rx, ry, rz, mats):
        for x in range(-9, 10):
            for y in range(-6, 9):
                for z in range(-9, 10):
                    if (x / rx) ** 2 + (y / ry) ** 2 + (z / rz) ** 2 <= 1 and ay + y >= 0:
                        w.put(cx + ax + x, ay + y, cz + az + z, pick(mats, x, y, z))
    yellow = ('yellow_concrete', 'yellow_concrete', 'yellow_wool')
    lump(-1, 2, 0, 7.2, 3.7, 4.7, yellow)
    lump(-7, 5, 0, 2.4, 1.6, 2.2, yellow)                                    # the tail, cocked up
    lump(-9, 6, 0, 1.4, 1.2, 1.2, yellow)
    lump(3, 6, 0, 2.6, 3.0, 2.6, yellow)
    lump(4, 10, 0, 3.6, 3.4, 3.4, yellow)
    for side in (-1, 1):                                                     # a wing on each flank, darker at the tips
        for x in range(-6, 2):
            for y in range(2, 6):
                if not (y == 2 and x < -3 or y == 5 and x > 0):
                    w.put(cx + x, y, cz + side * (5 if abs(x + 2) < 4 and y < 5 else 4), 'orange_terracotta' if x < -4 or y == 2 else 'yellow_terracotta')
    for x in range(7, 11):                                                   # the bill
        for z in range(-1, 2):
            if x < 10 or z == 0:
                w.put(cx + x, 9, cz + z, 'orange_concrete')
                w.put(cx + x, 10, cz + z, 'orange_terracotta') if x < 9 else None
    for z in (-3, 3):
        w.put(cx + 5, 11, cz + z, 'black_concrete')
        w.put(cx + 6, 11, cz + z, 'white_concrete') if (cx + 6, 11, cz + z) in w else None
    w.put(cx + 3, 14, cz, 'yellow_wool')
    w.put(cx + 2, 15, cz, 'yellow_wool')
    for z in (12, 11, 10, 9, 8, 7):                                          # the jetty out to it
        for x in (-1, 0, 1, 2):
            w.put(x, 0, z, 'spruce_planks' if (x + z) % 3 else 'oak_planks')
            hollow(w, x, x, 1, 4, z, z)
            w.ground[(x, z)] = 0
            if x in (-1, 2) and z in (7, 10):
                w.put(x, 1, z, 'spruce_fence')
                w.put(x, 2, z, 'lantern')
    hx, hz = -13, 13                                                         # a duck house on stilts, and a hut for whoever feeds them
    w.found(hx - 3, hx + 3, hz - 3, hz + 3, ('coarse_dirt', 'grass_block'))
    house(w, hx - 2, hx + 2, hz - 2, hz + 2, 4, ('birch_planks', 'white_terracotta'), STONES, 'stripped_oak_log', TILES, 'z', ('east', 1), trim='spruce', windows=False)
    for x, z in ((-7, 6), (-6, 6), (-7, 7), (-6, 7)):
        w.put(x, 1, z, 'spruce_planks')
        w.put(x, 2, z, 'spruce_planks') if z == 6 else None
        w.put(x, 3, z, 'brick_slab[type=bottom]')
    w.found(11, 16, -16, -11, None)
    crown(w, 14, -14, h=7, r=3.4, limbs=5)                                   # a great willow of an oak trailing over the water
    for x, z, t in ((12, -7, 0), (-12, -7, 0), (12, 7, 0), (-9, 14, 2), (6, 16, 0)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    wood(w, (oak, silver), 8, keep=((0, 0, 15.5), (hx, hz, 6), (14, -14, 6)), edge=0.6)
    w.flora(['tall_grass', 'tall_grass', 'fern'], 60, area=lambda x, z: 0.95 < shape(x, z) < 1.3, on=('grass_block', 'moss_block', 'mud', 'coarse_dirt'))
    w.pois = [(0, 1, 8), (0, 1, 12)]
    keep_clear(w)
    return w


def campground():
    """A travellers' field: a striped pavilion with flags at its peaks, painted caravans drawn up round a ring of logs, tents under the birches."""
    w = Farm(1414, blobs=((0, 0, 18, 18), (-11, -11, 11, 9), (12, 9, 10, 11)), hills=0.9,
             spurs=([(0, 0), (-4, -5), (-7, -6)], [(0, 0), (6, 6)]))
    w.cover(FIELD)
    w.flora(MEADOW, 190)
    w.pave(PATH)
    cx, cz = -11, -11                                                        # the pavilion: a round wall and a peaked roof, open to the south-east
    w.found(cx - 7, cx + 7, cz - 7, cz + 7, ('packed_mud', 'coarse_dirt', 'packed_mud'), height=16)
    for x in range(-8, 9):
        for z in range(-8, 9):
            d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 360
            c = ('red_wool', 'white_wool')[int((a + 22.5) / 45) % 2]
            for k in range(8):                                               # the roof sweeps up in a curve to the pole
                rr = 7.4 * (1 - k / 7.6) ** 1.35
                r2 = 7.4 * (1 - (k + 1) / 7.6) ** 1.35 if k < 7 else -1
                if r2 < d <= rr + 0.25:
                    w.put(cx + x, 5 + k, cz + z, c)
                    if k in (3, 4, 5, 6):
                        w.put(cx + x, 4 + k, cz + z, c)
            if 6.3 < d <= 7.5 and not 5 < a < 85:
                w.column(cx + x, cz + z, 1, 4, c)
            elif 6.3 < d <= 7.5:
                w.put(cx + x, 4, cz + z, c) if int(a) % 20 < 7 else None
    w.column(cx, cz, 1, 14, 'stripped_oak_log')
    for y in (4,):
        for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            w.put(cx + a, y, cz + b, 'oak_fence')
            w.put(cx + a, y - 1, cz + b, 'lantern[hanging=true]')
    for k in range(1, 4):
        w.put(cx + k, 14, cz, 'yellow_wool')
        w.put(cx + k, 13, cz, 'yellow_wool') if k < 3 else None
    for a in range(0, 360, 40):
        t = math.radians(a)
        x, z = round(4.5 * math.cos(t)), round(4.5 * math.sin(t))
        w.put(cx + x, 1, cz + z, 'hay_block') if not 20 < a < 80 else None
    fx, fz = 10, 9                                                           # the ring of logs, round stones that glow and never burn
    w.round_court(fx, fz, 5.6, ('coarse_dirt', 'packed_mud', 'coarse_dirt', 'rooted_dirt'))
    for a in range(0, 360, 45):
        t = math.radians(a)
        w.put(fx + round(1.6 * math.cos(t)), 1, fz + round(1.6 * math.sin(t)), 'cobblestone_slab[type=bottom]')
    w.put(fx, 0, fz, 'shroomlight')
    w.put(fx, 1, fz, 'orange_stained_glass')
    for x, z, ax in ((-4, 0, 'z'), (4, 0, 'z'), (0, -4, 'x'), (0, 4, 'x')):
        for k in (-1, 0, 1):
            w.put(fx + x + (k if ax == 'x' else 0), 1, fz + z + (k if ax == 'z' else 0), f'stripped_spruce_log[axis={ax}]') if (x, z) != (-4, 0) or k else None

    def caravan(x, z, turn, body, roof):
        s = Stamp(w, x, z, turn)
        a, b = s.at(-5, -2), s.at(6, 3)
        w.found(min(a[0], b[0]), max(a[0], b[0]), min(a[1], b[1]), max(a[1], b[1]), None, height=9)
        for u in range(-3, 4):
            for v in range(-1, 2):
                s.put(u, 2, v, 'dark_oak_planks')
                edge = abs(u) == 3 or abs(v) == 1
                for y in (3, 4, 5):
                    if edge:
                        win = y == 4 and u in (-1, 1) and abs(v) == 1
                        s.put(u, y, v, 'yellow_stained_glass_pane' if win else body if (u + y) % 3 else f'{body.rsplit("_", 1)[0]}_terracotta')
            for v in range(-2, 3):
                s.put(u, 6 if abs(v) == 2 else 7, v, roof if abs(u) < 3 else 'white_wool')
        for y in (3, 4):
            s.clear(3, y, 0)
            s.clear(2, y, 0)
        s.put(4, 2, 0, stair('spruce', 'west'))
        s.put(4, 1, 0, 'spruce_planks')
        s.put(5, 1, 0, stair('spruce', 'west'))
        for u in (-2, 2):
            for v in (-2, 2):
                s.put(u, 1, v, 'stripped_dark_oak_log[axis=z]')
                s.put(u, 2, v, 'stripped_dark_oak_log[axis=z]')
        s.put(0, 6, 0, 'lantern[hanging=true]')
        s.put(-2, 8, 0, 'bricks')
        s.put(-2, 9, 0, 'brick_wall')
    caravan(9, 17, 0, 'light_blue_concrete', 'orange_wool')
    caravan(17, 8, 1, 'lime_concrete', 'red_wool')
    for x, z, a, b in ((-12, 7, 'orange_wool', 'white_wool'), (-8, 13, 'light_blue_wool', 'white_wool'), (12, -10, 'yellow_wool', 'white_wool')):
        w.found(x - 2, x + 2, z - 2, z + 2, None, height=6)
        for dx in range(-2, 3):
            for k in range(3):
                for dz in (-2 + k, 2 - k):
                    w.put(x + dx, 1 + k, z + dz, a if dx % 2 else b)
        w.put(x, 2, z, 'lantern[hanging=true]')
    for x, z, t in ((3, 3, 0), (-3, -9, 2), (-6, 3, 2)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    wood(w, (silver, silver, oak), 9, keep=((cx, cz, 10), (fx, fz, 8), (9, 17, 7), (17, 8, 7), (-12, 7, 5), (-8, 13, 5), (12, -10, 5)))
    w.pois = [(cx + 3, 1, cz + 3), (6, 1, 7)]
    keep_clear(w)
    return w


def signpost_hill():
    """A stony knoll where the roads meet, and on it a signpost with arms for a dozen places, each as long as a cart."""
    def knoll(x, z):
        d = math.hypot(x, z)
        return 6.2 if d < 5.4 else max(0.0, 6.2 - (d - 5.4) * 0.72 + (noise(x, z, 9, 3) - 0.5) * 1.6)
    w = Farm(1415, blobs=((0, 0, 19, 19), (13, -11, 8, 8), (-14, 9, 8, 9)), hills=0.0, relief=knoll, climb=True, depth=20,
             paths=[[(0, -D), (4, -11), (0, -5), (0, 0)], [(D, 0), (11, 4), (5, 0), (0, 0)], [(0, D), (-4, 11), (0, 5), (0, 0)], [(-D, 0), (-11, -4), (-5, 0), (0, 0)]])
    for x, z in sorted(w.road, key=lambda c: -math.hypot(*c)):               # the roads climb a step at a time
        h = 6 if math.hypot(x, z) < 5.4 else round(max(0, 6.0 - (math.hypot(x, z) - 5.4) * 0.62))
        h = 0 if min(math.hypot(x - a, z - b) for a, b in DOCKS) < 5 else h
        old = w.ground.get((x, z))
        if old is None:
            continue
        for y in range(min(h, old) + 1, max(h, old) + 5):
            w.clear(x, y, z)
        for y in range(old, h + 1):
            w.put(x, y, z, 'dirt')
        w.put(x, h, z, 'grass_block')
        w.ground[(x, z)] = h
    w.cover(('grass_block', 'grass_block', 'grass_block', 'grass_block', 'coarse_dirt', 'mossy_cobblestone', 'stone'), 6)
    w.flora(MEADOW, 200)
    w.pave(('dirt_path', 'coarse_dirt', 'cobblestone', 'dirt_path'), step='cobblestone')
    w.round_court(0, 0, 5, ('cobblestone', 'mossy_cobblestone', 'stone_bricks', 'andesite'), rim=('stone_bricks', 'polished_andesite'), y=6, height=24)
    for y in range(7, 27):
        w.disc(0, y, 0, 0.9 if y < 9 else 0.0, 'stripped_oak_log' if y >= 9 else pick(STONES, 0, y, 0))
        w.put(0, y, 1, 'stripped_oak_log') if y >= 9 else None
        w.put(1, y, 0, 'stripped_oak_log') if y >= 9 else None
        w.put(1, y, 1, 'stripped_oak_log') if y >= 7 else None
    arms = (('oak_planks', 'red_wool', 'east', 10), ('birch_planks', 'blue_wool', 'south', 9), ('spruce_planks', 'yellow_wool', 'west', 10), ('oak_planks', 'lime_wool', 'north', 9),
            ('birch_planks', 'orange_wool', 'west', 7), ('acacia_planks', 'white_wool', 'south', 8), ('spruce_planks', 'light_blue_wool', 'east', 8), ('oak_planks', 'yellow_wool', 'north', 6),
            ('birch_planks', 'red_wool', 'south', 5), ('acacia_planks', 'lime_wool', 'west', 5))
    for i, (board, paint, way, far) in enumerate(arms):                      # an arrow board: two planks deep, painted at the head
        y, (dx, dz) = 11 + i * 3 // 2, WAYS[way]
        side = i // 4 % 2
        for k in range(1, far + 1):
            x = side if dz else dx * k + (dx > 0)
            z = side if dx else dz * k + (dz > 0)
            for dy in (0, 1):
                w.put(x, y + dy, z, paint if k >= far - 1 or k in (2, far - 3) else board)
            if k == far - 1:
                w.put(x, y + 2, z, paint)
                w.put(x, y - 1, z, paint)
            if k == far:
                w.put(x + dx, y, z + dz, paint) if i % 2 else w.put(x + dx, y + 1, z + dz, paint)
            if i < 4 and k == 5:
                w.put(x, y - 1, z, 'lantern[hanging=true]')
    hip(w, 0, 1, 0, 1, 27, ('brick',), over=1)
    w.put(0, 28, 0, GLOW)
    w.put(1, 28, 1, GLOW)
    w.put(0, 28, 1, GLOW)
    w.put(1, 28, 0, GLOW)
    for i, a in enumerate(range(20, 380, 40)):                               # milestones, and boulders breaking through the turf
        t = math.radians(a)
        x, z = round(12 * math.cos(t)), round(12 * math.sin(t))
        if (x, z) in w.ground and clear_of(w, x, z, 1.6):
            y = w.ground[(x, z)]
            if i % 2:
                w.column(x, z, y + 1, y + 2, 'stone_bricks')
                w.put(x, y + 3, z, 'stone_brick_slab[type=bottom]')
            else:
                for p in range(-2, 3):
                    for q in range(-2, 3):
                        for k in range(0, 3):
                            if math.hypot(p, q, k * 1.2) <= 2.1 and (x + p, z + q) in w.ground:
                                w.put(x + p, y + k, z + q, pick(('stone', 'andesite', 'mossy_cobblestone', 'cobblestone'), p, k, q, 2))
    for x, z, t in ((3, -14, 0), (-7, 13, 2), (14, 4, 0), (-13, -5, 2)):
        lamp_post(w, x, z, t) if clear_of(w, x, z, 0) else None
    wood(w, (silver, oak), 9, keep=((0, 0, 9),))
    w.pois = [(3, 7, 3), (-3, 7, -2)]
    keep_clear(w)
    return w


PIECES = [camp, grand_market, ranch, windmill, wheat_fields, village_green, covered_bridge, barn, picnic_hill, schoolhouse, clock_square, sunflower_rows,
          duck_pond, campground, signpost_hill]

if __name__ == '__main__':
    write('normal', PIECES)
