"""The fifteen islands a Bug expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/bug/<name>.nbt. Run `python tools/atlas_bug.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. The world at an insect's size, under a
dusk sky: blades of grass several blocks tall, flowers and toadstools like houses, honeycomb in terracotta and waxed copper, silk of white
wool. Nothing here holds items or opens, nothing is sticky (no honey blocks, no cobweb) and nothing burns (the lights are froglight and
shroomlight). The finale is the Queen's Hive, a hollow six-sided hive with a throne chamber where the boss waits.

Islands are not all round: each has an {outline}, how far its edge lies in every direction."""
import math

import atlas_grass
from atlas_common import clear_of, tent
from atlas_grass import D, DOCKS, Island, base_name, walkable, wild_spots, write
from atlas_islands import CROSS

# bars and rods are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'end_rod')

ROCK = ['rooted_dirt', 'mossy_cobblestone', 'muddy_mangrove_roots', 'dirt']
PAVE = 'dirt_path'
AMBER, SHROOM = 'ochre_froglight', 'shroomlight'
PLANTS = ['short_grass'] * 6 + ['fern'] * 2 + ['allium', 'oxeye_daisy', 'dandelion']
MOULD = ['brown_mushroom'] * 3 + ['red_mushroom'] * 2
STEM = ['green_terracotta', 'green_concrete', 'moss_block']
GREENS = ['green_terracotta', 'green_concrete', 'moss_block', 'lime_terracotta', 'lime_concrete']
COMB = ['yellow_terracotta', 'honeycomb_block', 'yellow_terracotta', 'orange_terracotta']
FRAME = ['waxed_copper_block', 'waxed_cut_copper', 'orange_terracotta']
BARK, TWIG = ['oak_wood', 'spruce_wood', 'oak_wood', 'spruce_wood'], ['dark_oak_wood', 'spruce_wood', 'dark_oak_wood']
SILK = ['white_wool', 'white_wool', 'white_concrete', 'light_gray_wool']
GROUND = {'grass_block', 'moss_block', 'podzol', 'mycelium', 'coarse_dirt', 'dirt', 'rooted_dirt', 'packed_mud', 'mud', 'honeycomb_block',
          'yellow_terracotta', 'orange_terracotta', 'brown_terracotta', 'terracotta', 'white_wool'}


# ------------------------------------------------------------------- shapes

def speck(x, y, z, seed=0):
    """A steady random number in 0..1 for one cell."""
    h = (x * 374761393 + y * 668265263 + z * 2147483647 + seed * 1274126177) & 0xffffffff
    h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff
    return ((h ^ (h >> 16)) & 0xffff) / 65536


def patch(x, y, z, seed=0, step=4):
    """Soft blobs of 0..1, with a little grain, to mix related blocks on a large surface."""
    i, j, k = x // step, y // step, z // step
    fx, fy, fz = (x % step) / step, (y % step) / step, (z % step) / step
    out = 0
    for a in (0, 1):
        for b in (0, 1):
            for c in (0, 1):
                out += speck(i + a, j + b, k + c, seed) * (fx if a else 1 - fx) * (fy if b else 1 - fy) * (fz if c else 1 - fz)
    return min(0.999, max(0.0, (out - 0.5) * 1.35 + 0.5 + (speck(x, y, z, seed + 7) - 0.5) * 0.3))


def pick(mat, x, y, z, seed=3):
    """A material is one block, a list to mix, or a rule taking the cell."""
    if callable(mat):
        return mat(x, y, z)
    return mat if isinstance(mat, str) else mat[int(patch(x, y, z, seed) * len(mat))]


def bend(p0, p1, p2, t):
    return tuple((1 - t) ** 2 * p0[i] + 2 * t * (1 - t) * p1[i] + t * t * p2[i] for i in range(3))


def hexd(x, z):
    """Distance from the centre in a six-sided world: flat sides north and south, corners east and west."""
    return max(abs(z), abs(z) / 2 + abs(x) * 0.8660254)


def comb(u, v, a):
    """The honeycomb cell of half-width {a} a point falls in, and how near its rim it is (0 in the middle, 1 on the rim)."""
    row = round(v / (a * 1.7320508))
    best = None
    for r in (row - 1, row, row + 1):
        off = a if r % 2 else 0
        q = round((u - off) / (2 * a))
        du, dv = u - off - q * 2 * a, v - r * a * 1.7320508
        rim = max(abs(du), abs(du) / 2 + abs(dv) * 0.8660254) / a
        if best is None or rim < best[2]:
            best = (q, r, rim)
    return best


class Thicket(Island):
    """A Grass island's machinery on moss and roots, with an edge of its own shape."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, outline=None, **kw):
        self.outline = outline or (lambda t: 1.0)
        kw.setdefault('top', 'moss_block')
        kw.setdefault('soil', 'rooted_dirt')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)
        for px, pz in DOCKS:                                                 # the docks stand on the island's own rock
            for x in range(px - 4, px + 5):
                for z in range(pz - 4, pz + 5):
                    for y in (-4, -3):
                        if self.get((x, y, z)) == 'stone':
                            self.put(x, y, z, pick(kw['rocks'], x, y, z, 2))

    def island(self, top, soil, rocks, r=19, depth=14, height=None, rough=0.1, **_):
        near = {(a + i, b + j) for a, b in self.road for i in range(-2, 3) for j in range(-2, 3) if abs(i) + abs(j) < 4}
        for x in range(-24, 25):
            for z in range(-24, 25):
                d = math.hypot(x, z) / (r * self.outline(math.atan2(z, x))) + (patch(x, 0, z, self.seed, 5) - 0.5) * rough
                if d > 1:
                    if (x, z) not in near or math.hypot(x, z) > 22:
                        continue
                    d = 0.97
                h = round(height(x, z)) if height else 0
                self.ground[(x, z)] = h
                drop = int(depth * (1 - d * d) * (0.6 + 0.8 * patch(x, 0, z, self.seed + 1, 4))) + 2
                if speck(x, 0, z, self.seed + 5) > 0.985:                    # roots hanging below
                    drop += 3 + int(speck(z, 1, x, self.seed) * 5)
                for y in range(-min(drop, 30), h + 1):
                    self.put(x, y, z, top if y == h else soil if y >= h - 2 else pick(rocks, x, y, z, self.seed + 2))

    def foot(self, x, z):
        """The height of the ground itself at (x, z), whatever has grown over it; None off the island."""
        return self.ground.get((x, z))

    def floor(self, kinds, seed=1, step=5, where=None):
        """The island's own ground: a mix of soils in patches."""
        for (x, z), h in self.ground.items():
            if self.get((x, h, z)) in self.SOFT and (where is None or where(x, z)):
                self.put(x, h, z, kinds[int(patch(x, 0, z, seed, step) * len(kinds))])


def sites(w, n, r, span=16, apart=0.5, tries=700, keep=()):
    """Up to n spots of radius r that leave the roads, the docks and the places in {keep} free, none too close to another."""
    out = []
    for _ in range(tries):
        if len(out) >= n:
            break
        x, z = w.r.randint(-span, span), w.r.randint(-span, span)
        if (all((round(x + r * math.cos(k)), round(z + r * math.sin(k))) in w.ground for k in range(6)) and clear_of(w, x, z, r)
                and w.top(x, z) == w.foot(x, z)
                and all(math.hypot(x - a, z - b) >= r + c for a, b, c in keep)
                and all(math.hypot(x - a, z - b) >= r * 2 + apart for a, b in out)):
            out.append((x, z))
    return out


def ell(w, c, size, mat, yaw=0.0, hollow=0.0, over=True, when=None):
    """An ellipsoid with half-lengths {size} = (along, up, across), turned by {yaw} degrees; {hollow} is the wall's thickness when it is a
    shell. A rule for {mat} or {when} gets the place inside it (along, up, across), each from -1 to 1."""
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    a, b, s = size
    n = int(max(a, s)) + 2
    for dx in range(-n, n + 1):
        for dz in range(-n, n + 1):
            for dy in range(-int(b) - 2, int(b) + 3):
                x, y, z = round(c[0]) + dx, round(c[1]) + dy, round(c[2]) + dz
                px, py, pz = x - c[0], y - c[1], z - c[2]
                f, g = px * cy + pz * sy, -px * sy + pz * cy
                e = math.sqrt((f / a) ** 2 + (py / b) ** 2 + (g / s) ** 2)
                if e > 1 or hollow and e < 1 - hollow / min(a, b, s):
                    continue
                here = (f / a, py / b, g / s)
                if when and not when(*here):
                    continue
                block = mat(*here) if callable(mat) else pick(mat, x, y, z)
                if block and (over or (x, y, z) not in w):
                    w.put(x, y, z, block)


def tube(w, p0, p1, p2, r0, r1, mat):
    """A round limb along a curve, from thickness r0 to r1."""
    n = int(sum(math.dist(a, b) for a, b in ((p0, p1), (p1, p2))) * 1.6) + 1
    for k in range(n + 1):
        t = k / n
        x, y, z = bend(p0, p1, p2, t)
        r = r0 + (r1 - r0) * t
        m = int(r + 0.5)
        for dx in range(-m, m + 1):
            for dy in range(-m, m + 1):
                for dz in range(-m, m + 1):
                    if dx * dx + dy * dy + dz * dz <= r * r + 0.2:
                        at = (round(x) + dx, round(y) + dy, round(z) + dz)
                        w.put(*at, pick(mat, *at))


def ribbon(w, p0, p1, p2, wide, mat, over=False):
    """A flat leaf or blade along a curve: {wide}(t) is its half-width, {mat}(t, k) the block k cells off its midrib."""
    n = int(sum(math.dist(a, b) for a, b in ((p0, p1), (p1, p2))) * 2) + 1
    far = math.hypot(p2[0] - p0[0], p2[2] - p0[2]) or 1
    sx, sz = -(p2[2] - p0[2]) / far, (p2[0] - p0[0]) / far
    for i in range(n + 1):
        t = i / n
        x, y, z = bend(p0, p1, p2, t)
        half = wide(t)
        for j in range(-int(half * 2), int(half * 2) + 1):
            k = j / 2
            at = (round(x + sx * k), round(y), round(z + sz * k))
            if over or at not in w:
                block = mat(t, k)
                if block:
                    w.put(*at, block)


# ------------------------------------------------------------------- what grows

def blade(w, x, z, h, lean, ang, half=1.0, greens=GREENS):
    """One blade of grass, dark at the root and bright at the tip, nodding over."""
    y = w.foot(x, z)
    if y is None:
        return None
    a = math.radians(ang)
    tip = (x + lean * math.cos(a), y + h * 0.76, z + lean * math.sin(a))
    ribbon(w, (x, y, z), (x + lean * 0.08 * math.cos(a), y + h * 1.2, z + lean * 0.08 * math.sin(a)), tip,
           lambda t: half * (1 - t ** 2),
           lambda t, k: greens[min(len(greens) - 1, max(0, int(t * len(greens) + speck(int(t * 40), int(k * 2), x) * 1.2 - 0.4)))])
    return tuple(round(c) for c in tip)


def blades(w, n, h=(6, 11), lean=(4, 7), span=17, half=0.8, ang=None, keep=(), apart=1.5, greens=GREENS):
    tips = []
    for x, z in sites(w, n, 1, span=span, apart=apart, keep=keep):
        turn = w.r.uniform(0, 360) if ang is None else ang + w.r.uniform(-25, 25)
        reach = w.r.uniform(*lean)
        if math.hypot(x + reach * math.cos(math.radians(turn)), z + reach * math.sin(math.radians(turn))) > 21:
            turn = math.degrees(math.atan2(-z, -x))
        tips.append(blade(w, x, z, w.r.randint(*h), reach, turn, half, greens))
    return tips


def leaf(w, base, tip, lift, half, greens=('green_terracotta', 'moss_block', 'lime_terracotta'), rib='lime_concrete', over=False):
    """A pointed leaf with a pale midrib and side veins."""
    mid = tuple((base[i] + tip[i]) / 2 for i in range(3))
    long = math.dist(base, tip)

    def mat(t, k):
        if abs(k) < 0.6 or (int(t * long) - int(abs(k))) % 4 == 0 and abs(k) > 0.6:
            return rib
        return greens[int(speck(int(t * long), int(k), 5) * len(greens))]
    ribbon(w, base, (mid[0], mid[1] + lift, mid[2]), tip, lambda t: half * math.sin(math.pi * min(1, t * 0.94 + 0.06)) ** 0.75, mat, over)


def daisy(w, x, y, z, r, petals, heart, count=8, droop=2.0, inner=0.3):
    """A flower facing the sky: a domed heart and {count} rounded petals drooping at their tips."""
    n = int(r) + 1
    for dx in range(-n, n + 1):
        for dz in range(-n, n + 1):
            d, a = math.hypot(dx, dz), math.atan2(dz, dx)
            edge = r * (0.62 + 0.4 * abs(math.cos(a * count / 2)) ** 0.6)
            if d <= r * inner + 0.2:
                high = y + 1 if d < r * inner - 0.6 else y
                for k in range(y, high + 1):
                    w.put(x + dx, k, z + dz, pick(heart, x + dx, k, z + dz))
            elif d <= edge:
                lip = round((d / r) ** 2 * droop)
                shade = 0 if d > r * 0.55 else 1
                w.put(x + dx, y - lip, z + dz, petals[shade] if speck(dx, 0, dz, x) > 0.12 else petals[1 - shade])
    w.disc(x, y - 1, z, r * inner, 'green_terracotta')


def tulip(w, x, y, z, r, petals, count=6):
    """A cup of petals, open at the top, with light in it."""
    high = round(r * 2.1)
    for k in range(high + 1):
        t = k / high
        ring = r * (0.45 + 0.55 * math.sin(math.pi * min(1, t * 1.15) * 0.62) ** 0.8)
        for dx in range(-int(r) - 1, int(r) + 2):
            for dz in range(-int(r) - 1, int(r) + 2):
                d, a = math.hypot(dx, dz), math.atan2(dz, dx)
                if d > ring + 0.35 or k and d < ring - 1.0:
                    continue
                if t > 0.62 and abs(math.cos(a * count / 2)) < (t - 0.62) * 2.3:
                    continue
                w.put(x + dx, y + k, z + dz, petals[min(len(petals) - 1, int(t * len(petals) + speck(dx, k, dz) * 0.7))])
    w.put(x, y + 1, z, AMBER)
    w.put(x, y + 2, z, AMBER)


def bell(w, x, y, z, r, petals):
    """A hanging bell, its mouth flared, a light for a clapper; (x, y, z) is where it hangs from."""
    high = round(r * 2)
    for k in range(high + 1):
        t = k / high
        ring = r * (0.5 + 0.38 * t + (0.3 if t > 0.85 else 0))
        for dx in range(-int(r) - 2, int(r) + 3):
            for dz in range(-int(r) - 2, int(r) + 3):
                d = math.hypot(dx, dz)
                if d <= ring + 0.3 and (k == 0 or d > ring - 0.9):
                    w.put(x + dx, y - k, z + dz, petals[min(len(petals) - 1, int(t * len(petals)))])
    w.column(x, z, y - high + 1, y - 1, 'yellow_terracotta')
    w.put(x, y - high, z, AMBER)


def clock(w, x, y, z, r):
    """A dandelion gone to seed: a pale globe you can see through, on spokes."""
    for dx in range(-r, r + 1):
        for dy in range(-r, r + 1):
            for dz in range(-r, r + 1):
                d = math.sqrt(dx * dx + dy * dy + dz * dz)
                if r - 0.9 < d <= r + 0.25 and (dx + dy + dz) % 2 == 0:
                    w.put(x + dx, y + dy, z + dz, 'white_wool' if speck(dx, dy, dz) > 0.55 else 'white_stained_glass')
    for a, b, c in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, 0, 1), (0, 0, -1), (.6, .6, .6), (-.6, .6, .6), (.6, .6, -.6), (-.6, .6, -.6)):
        w.line((x, y, z), (x + round(a * (r - 1)), y + round(b * (r - 1)), z + round(c * (r - 1))), 'white_concrete')
    w.ball(x, y, z, 1.2, 1.2, AMBER)
    w.put(x, y, z, AMBER)


def stalk(w, x, z, h, lean=(0, 0), r=0.9, leaves=2, size=5, mat=STEM):
    """A flower's stem with leaves springing from its foot; answers where its top is."""
    y = w.foot(x, z)
    end = (x + lean[0], y + h, z + lean[1])
    tube(w, (x, y, z), (x, y + h * 0.6, z), end, r, r * 0.8, mat)
    turn = speck(x, 0, z) * 360
    for k in range(leaves):
        a = math.radians(turn + k * 360 / max(1, leaves))
        low = y + 1 + k
        leaf(w, (x, low, z), (x + size * math.cos(a), low + size * 0.55, z + size * math.sin(a)), size * 0.7, size * 0.3)
    return end


CAPS = {'red': (['red_mushroom_block', 'red_mushroom_block', 'red_terracotta'], 'white_wool'),
        'brown': (['brown_mushroom_block', 'brown_mushroom_block', 'brown_terracotta'], 'white_terracotta'),
        'gold': (['orange_terracotta', 'yellow_terracotta', 'honeycomb_block'], 'white_terracotta'),
        'violet': (['purple_terracotta', 'magenta_terracotta', 'purple_concrete'], 'pink_terracotta')}


def toadstool(w, x, z, h, r, kind='red', lean=(0, 0), rise=None, foot=None, stem=None):
    """A toadstool with a skirted stem, gills beneath, light among them, and spots on its cap."""
    y = w.foot(x, z) if foot is None else foot
    if y is None:
        return
    mats, dot = CAPS[kind]
    rise = r * 0.62 if rise is None else rise
    stem = stem or max(0.6, r * 0.24)
    tx, ty, tz = x + lean[0], y + h, z + lean[1]
    tube(w, (x, y, z), (x, y + h * 0.5, z), (tx, ty, tz), stem * 1.25, stem, ['mushroom_stem', 'mushroom_stem', 'white_terracotta'])
    n = int(r) + 1
    for dx in range(-n, n + 1):
        for dz in range(-n, n + 1):
            d, a = math.hypot(dx, dz), math.degrees(math.atan2(dz, dx)) % 360
            if d > r + 0.2:
                continue
            up = round(rise * math.sqrt(max(0, 1 - (d / (r + 0.3)) ** 2)))
            inside = round(rise * math.sqrt(max(0, 1 - ((d + 1.2) / (r + 0.3)) ** 2))) if d < r - 1 else 0
            for k in range(inside, up + 1):
                spotted = k == up and d < r - 0.7 and comb(dx, dz, 1.9)[2] < 0.55 and speck(*comb(dx, dz, 1.9)[:2], x) > 0.35
                w.put(tx + dx, ty + k, tz + dz, dot if spotted else pick(mats, tx + dx, ty + k, tz + dz))
            if stem < d < r - 0.8 and r > 2.5:                               # the gills, with light between them
                w.put(tx + dx, ty, tz + dz, SHROOM if abs(d - r * 0.55) < 0.5 and int(a / 30) % 2 else
                      'mushroom_stem' if int(a / 15) % 2 else 'white_terracotta')


def glowcaps(w, n, keep=(), light=AMBER, span=16):
    """Little toadstools with caps of light, two to a clump."""
    for x, z in sites(w, n, 1, span=span, apart=5, keep=keep):
        y = w.top(x, z)
        w.column(x, z, y + 1, y + 2, 'mushroom_stem')
        w.put(x, y + 3, z, light)
        y2 = w.top(x + 1, z)
        if y2 is not None and y2 <= y + 1 and (x + 1, z) in w.ground:
            w.put(x + 1, y2 + 1, z, light)


def pebbles(w, n, r=(1.2, 2.2), mats=('stone', 'andesite', 'mossy_cobblestone'), keep=()):
    """Grains of grit, which at this size are boulders."""
    for x, z in sites(w, n, r[1], apart=2, keep=keep):
        s = w.r.uniform(*r)
        ell(w, (x, w.top(x, z) + s * 0.4, z), (s * 1.2, s * 0.9, s), list(mats), yaw=w.r.randint(0, 90))


def clover(w, x, z, h):
    """A stalk with three round leaves, pale bands across them."""
    y = w.top(x, z)
    w.column(x, z, y + 1, y + h, 'green_terracotta')
    for k in range(3):
        a = math.radians(k * 120 + speck(x, 1, z) * 120)
        cx, cz = x + round(2.3 * math.cos(a)), z + round(2.3 * math.sin(a))
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if math.hypot(dx, dz) <= 2:
                    near = math.hypot(cx + dx - x, cz + dz - z)
                    w.put(cx + dx, y + h + (1 if near < 2.5 else 0), cz + dz, 'lime_terracotta' if 2 < near < 3.2 else 'green_concrete' if near > 3 else 'moss_block')


# ------------------------------------------------------------------- what crawls

class Body:
    """A place on an insect: along it, up, and across it, whichever way it faces."""

    def __init__(self, x, y, z, yaw):
        self.x, self.y, self.z, self.yaw = x, y, z, yaw
        self.c, self.s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))

    def at(self, f, u, s):
        return self.x + f * self.c - s * self.s, self.y + u, self.z + f * self.s + s * self.c

    def cell(self, f, u, s):
        return tuple(round(c) for c in self.at(f, u, s))


def ant(w, x, y, z, yaw, load=None, coat=('red_terracotta', 'mangrove_wood', 'red_terracotta')):
    """An ant as long as a cart: three beads of a body, six bent legs, feelers, and what it carries."""
    b, coat = Body(x, y, z, yaw), list(coat)
    ell(w, b.at(-3.6, 3.4, 0), (2.7, 2.0, 1.9), lambda f, u, s: 'brown_terracotta' if int((f + 1) * 3) % 2 else 'red_terracotta', yaw)
    ell(w, b.at(0, 3, 0), (1.7, 1.2, 1.2), coat, yaw)
    ell(w, b.at(3.2, 3.6, 0), (1.7, 1.5, 1.6), coat, yaw)
    for s in (-1, 1):
        w.put(*b.cell(4, 4, s * 1.6), 'black_concrete')
        tube(w, b.at(4, 5, s * 0.7), b.at(5, 7, s * 1.5), b.at(6.8, 6, s * 2), 0.3, 0.3, 'dark_oak_wood')
        tube(w, b.at(4.6, 3, s), b.at(6.2, 3, s * 1.4), b.at(5.9, 2.6, 0.3 * s), 0.3, 0.3, 'black_terracotta')
        for f, to in ((1, 2.6), (0, 0), (-1, -2.6)):
            tube(w, b.at(f, 3, s), b.at(f + to * 0.7, 6, s * 2.6), b.at(f + to, 0.5, s * 3.6), 0.3, 0.3, 'dark_oak_wood')
    if load:
        leaf(w, b.at(4.8, 6, -0.5), b.at(-3.5, 10, -0.5), 2.5, 2.6, greens=load, over=True)


def bee(w, x, y, z, yaw, tilt=0.0):
    """A bee at rest, striped, glass wings folded back."""
    b = Body(x, y, z, yaw)
    ell(w, b.at(0, 0, 0), (3.4, 2.2, 2.2), lambda f, u, s: 'black_concrete' if int((f + 1) * 3.4) % 2 else
        ('yellow_concrete' if u > -0.3 else 'yellow_terracotta'), yaw)
    ell(w, b.at(3.4, 0.2, 0), (1.5, 1.6, 1.7), ['orange_terracotta', 'yellow_terracotta'], yaw)
    for s in (-1, 1):
        w.put(*b.cell(4.4, 0.6, s * 1.4), 'black_concrete')
        tube(w, b.at(4, 1.5, s * 0.7), b.at(5, 3, s), b.at(6, 3, s * 1.2), 0.3, 0.3, 'black_terracotta')
        for t in range(0, 9):
            for k in range(-2, 3):
                if abs(k) <= 1.2 + math.sin(t / 8 * math.pi) * 0.9:
                    w.put(*b.cell(1 - t * 0.6, 2.4 + t * 0.32, s * (0.8 + t * 0.42) + k * 0.7), 'white_stained_glass' if (t + k) % 4 else 'light_gray_stained_glass')
    w.put(*b.cell(-4, 0, 0), 'black_concrete')


def spider(w, x, y, z, yaw):
    """A small round weaver sitting in the middle of its web (which stands across the {yaw} it faces)."""
    b = Body(x, y, z, yaw)
    ell(w, b.at(0, 1, 0), (1.7, 2.2, 2.0), lambda f, u, s: 'orange_terracotta' if abs(s) < 0.3 or abs(u - 0.2) < 0.2 else 'brown_concrete', yaw)
    ell(w, b.at(0, -1.6, 0), (1.3, 1.2, 1.3), ['brown_terracotta', 'black_terracotta'], yaw)
    for s in (-1, 1):
        w.put(*b.cell(1, -2, s * 0.6), AMBER)
        for u, to in ((-1, -5), (-0.5, -2.5), (0, 3), (0.5, 5.5)):
            tube(w, b.at(0.5, u, s), b.at(2.2, u + to * 0.7, s * 3.4), b.at(0.4, u + to, s * 4.4), 0.3, 0.3, 'black_terracotta')


def dragonfly(w, x, y, z, yaw):
    b = Body(x, y, z, yaw)
    tube(w, b.at(2, 0, 0), b.at(-4, 0.5, 0), b.at(-9, 1.5, 0), 0.8, 0.4, lambda i, j, k: 'light_blue_concrete' if (i + k) % 3 else 'blue_concrete')
    ell(w, b.at(2, 0.2, 0), (2, 1.5, 1.4), ['cyan_terracotta', 'cyan_concrete'], yaw)
    for s in (-1, 1):
        ell(w, b.at(4, 0.5, s * 0.8), (1.1, 1.1, 1.0), 'lime_concrete', yaw)
        for f, lean in ((2.2, 0.25), (0.4, -0.25)):
            for t in range(1, 9):
                for k in (-1, 0, 1):
                    if abs(k) < 1 or 2 < t < 8:
                        w.put(*b.cell(f + t * lean + k, 1.6 + t * 0.12, s * (0.6 + t)), 'light_blue_stained_glass' if k or t % 3 else 'white_stained_glass')


def snail(w, x, y, z, yaw):
    """A snail with a pack of tents on its shell, the camp's beast of burden."""
    b = Body(x, y, z, yaw)
    ell(w, b.at(0, 0.6, 0), (6, 1.4, 1.9), ['terracotta', 'brown_terracotta', 'terracotta'], yaw)
    tube(w, b.at(4, 1, 0), b.at(6, 1, 0), b.at(6, 4, 0), 1.2, 1.1, ['terracotta', 'brown_terracotta'])
    for s in (-1, 1):
        tube(w, b.at(6, 4, s * 0.7), b.at(6.5, 6, s), b.at(7, 6.6, s * 1.6), 0.3, 0.3, 'terracotta')
        w.put(*b.cell(7, 7.4, s * 1.6), 'black_concrete')

    def whorl(f, u, s):
        turn = (math.atan2(u, f) / (2 * math.pi) + math.hypot(f, u) * 2.2) % 1
        return 'dark_oak_wood' if turn < 0.24 else 'orange_terracotta' if turn < 0.62 else 'yellow_terracotta'
    ell(w, b.at(-1, 5, 0), (4.2, 4.2, 2.6), whorl, yaw)


# ------------------------------------------------------------------- paths off the ground

def step(w, x, z, s, full, half):
    """One tread whose top is at height s (whole or half), with room to walk above it."""
    y = math.floor(s)
    if s == y:
        w.put(x, y - 1, z, full)
        y -= 1
    else:
        w.put(x, y, z, half + '_slab[type=bottom]')
        w.setdefault((x, y - 1, z), full)
    for k in range(1, 4):
        if base_name(w.get((x, y + k, z), '')) != half + '_slab':
            w.clear(x, y + k, z)


def ramp(w, a, b, wide, full, half, rise=None):
    """A straight way from a to b, each (x, height, z); {rise}(t) gives the height along it when it is not a plain slope."""
    dx, dz = b[0] - a[0], b[2] - a[2]
    long = math.hypot(dx, dz)
    treads = []
    for x in range(int(min(a[0], b[0]) - wide - 1), int(max(a[0], b[0]) + wide + 2)):
        for z in range(int(min(a[2], b[2]) - wide - 1), int(max(a[2], b[2]) + wide + 2)):
            t = ((x - a[0]) * dx + (z - a[2]) * dz) / long ** 2
            off = abs((x - a[0]) * dz - (z - a[2]) * dx) / long
            if -0.02 <= t <= 1.02 and off <= wide:
                t = min(1, max(0, t))
                treads.append((round((rise(t) if rise else a[1] + (b[1] - a[1]) * t) * 2) / 2, x, z))
    for s, x, z in sorted(treads):
        step(w, x, z, s, full, half)


def winding(w, cx, cz, inner, outer, start, turn, height, full, half, under=0):
    """A way winding round (cx, cz), as many turns as {turn} degrees asks for; {height}(a) is its height a degrees along, and {inner} and
    {outer} may be rules of the same angle."""
    fi = inner if callable(inner) else lambda a: inner
    fo = outer if callable(outer) else lambda a: outer
    treads = []
    for x in range(cx - 20, cx + 21):
        for z in range(cz - 20, cz + 21):
            d, a = math.hypot(x - cx, z - cz), (math.degrees(math.atan2(z - cz, x - cx)) - start) % 360
            while a <= turn:
                if fi(a) < d <= fo(a):
                    treads.append((round(height(a) * 2) / 2, x, z))
                a += 360
    for s, x, z in sorted(treads):
        step(w, x, z, s, full(x, z) if callable(full) else full, half)
        for k in range(1, under + 1):
            w.setdefault((x, math.ceil(s) - 1 - k, z), full(x, z) if callable(full) else full)


def tidy(w):
    """Last of all: the docks and the points of interest stay open, whatever was built or grew over them."""
    for i in w.docks:
        px, pz = DOCKS[i]
        for x in range(px - 3, px + 4):
            for z in range(pz - 3, pz + 4):
                if math.hypot(x - px, z - pz) <= 3.3:
                    for y in range(1, 6):
                        w.clear(x, y, z)
    keep_clear(w)
    whole, edge = {(0, -1, 0)}, [(0, -1, 0)]                                 # and nothing cut loose by all that is left floating
    while edge:
        x, y, z = edge.pop()
        for a in (-1, 0, 1):
            for b in (-1, 0, 1):
                for c in (-1, 0, 1):
                    n = (x + a, y + b, z + c)
                    if n in w and n not in whole:
                        whole.add(n)
                        edge.append(n)
    for at in [at for at in w if at not in whole]:
        w.clear(*at)


def keep_clear(w):
    """A point of interest and the cells above it stay open to stand in."""
    for x, y, z in w.pois:
        for k in range(3):
            w.clear(x, y + k, z)


STRAIGHT = [[(0, -D), (0, D)], [(-D, 0), (D, 0)]]


def ringed(r, sides=18, docks=(0, 1, 2, 3)):
    """A road round the island at radius r and a spur from it to each dock."""
    ring = [(round(r * math.cos(math.tau * k / sides)), round(r * math.sin(math.tau * k / sides))) for k in range(sides + 1)]
    return [ring] + [[DOCKS[i], (DOCKS[i][0] * r / D, DOCKS[i][1] * r / D)] for i in docks]


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents under a toadstool, a giant daisy, a pack snail, and the way home between two bowed blades of grass."""
    w = Thicket(1601, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    w.floor(['moss_block', 'grass_block', 'moss_block', 'podzol'], 1601)
    w.scatter(PLANTS, 110)
    keep = ((10, -10, 7), (-9, -9, 8), (-11, 8, 5), (11, 9, 3), (0, 10, 7))
    pebbles(w, 3, keep=keep)
    blades(w, 9, h=(6, 10), keep=keep)
    toadstool(w, 14, -11, 11, 7, 'red', lean=(-3, 0))
    tent(w, 9, -8, 'yellow_wool')
    tent(w, -11, 8, 'lime_wool')
    snail(w, -9, 1, -9, 35)
    x, y, z = stalk(w, 12, 9, 12, lean=(-2, 0), leaves=2, size=4)
    daisy(w, x, y, z, 6, ('white_wool', 'white_terracotta'), ['yellow_concrete', 'orange_terracotta'], count=10)
    w.pave(PAVE)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, ('honeycomb_block' if (x + z) % 3 else 'yellow_terracotta') if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    for s in (-1, 1):                                                        # the gate: two blades bowing to each other
        ribbon(w, (s * 5, 0, 14), (s * 5, 11, 14), (-s * 2, 9, 14), lambda t: 0.6 if t < 0.8 else 0.2,
               lambda t, k: GREENS[min(4, int(t * 5))])
        for z in (5, 10):
            w.column(s * 4, z, 1, 2, 'mushroom_stem')
            w.put(s * 4, 3, z, AMBER)
        w.put(s * 4, 1, 14, AMBER)
    for x, z in ((-3, -4), (4, -4)):
        w.column(x, z, 1, 2, 'mushroom_stem')
        w.put(x, 3, z, AMBER)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    tidy(w)
    return w


HIVE = ((5, 12.2), (11, 13.3), (16, 12.4), (21, 10.8), (25, 8.6), (28, 6.2), (31, 3.8), (33, 2.0), (35, 0.6))


def hive_wide(y):
    return next((a for top, a in HIVE if y <= top), -9)


def hive_wall(x, y, z, a):
    """The outer skin of the hive and the layer behind it: one row of great cells to a storey, some open and dark, some capped, some lit
    from within, in a frame of pale comb."""
    turn = round(math.degrees(math.atan2(z, x)) / 60 - 0.5) * 60 + 30
    u = -x * math.sin(math.radians(turn)) + z * math.cos(math.radians(turn))
    if a * 0.577 - abs(u) < 1.0:                                             # the six corners, in timber
        return 'stripped_oak_wood', 'stripped_oak_wood'
    storey = next(i for i, (top, _) in enumerate(HIVE) if y <= top)
    low, high = HIVE[storey - 1][0] + 1 if storey else 1, HIVE[storey][0]
    mid = (low + high - 1) / 2                                               # the lip takes the top row
    shift = 0 if storey % 2 else 3
    cell = round((u - shift) / 6)
    if abs(u - shift - cell * 6) > 2.6 - max(0, abs(y - mid) - 0.5) * 0.7 or abs(y - mid) > 2:
        return ('honeycomb_block' if speck(x, y, z) > 0.3 else 'yellow_terracotta'), 'yellow_terracotta'
    kind = speck(cell, storey, turn, 13)
    if kind < 0.4:
        return 'orange_stained_glass', AMBER
    if kind < 0.75:
        return None, 'brown_terracotta'
    return pick(FRAME, x, y, z), 'orange_terracotta'


def queens_hive():
    """The finale: a hexagonal hive as tall as a tower, hollow all the way up. Combs hang from its roof over the queen's floor, and a gallery
    climbs round the inside of its walls to look down on the throne."""
    corners = [(round(18 * math.cos(math.radians(a))), round(18 * math.sin(math.radians(a)))) for a in range(0, 361, 60)]
    w = Thicket(1602, paths=[corners, [(0, D), (0, 9)], [(D, 0), (10, 0)], [(0, -D), (0, -16)]], r=19.5, hills=0.6, depth=18,
                outline=lambda t: 1 / hexd(math.cos(t), math.sin(t)))
    w.floor(['moss_block', 'honeycomb_block', 'yellow_terracotta', 'orange_terracotta', 'podzol'], 1602, 4)
    w.scatter(PLANTS, 60)
    for a in range(30, 360, 30):                                             # grass at the hive's foot, and lamps at its corners
        x, z = round(18.6 * math.cos(math.radians(a))), round(18.6 * math.sin(math.radians(a)))
        if (x, z) in w.ground and w.free(x, z, 1.5) and all(math.hypot(x - p, z - q) > 5 for p, q in DOCKS):
            if a % 60:
                blade(w, x, z, 8, 3, a + 100)
            else:
                w.column(x, z, 1, 3, 'stripped_oak_wood')
                w.put(x, 4, z, AMBER)
    w.pave('waxed_cut_copper')
    for y in range(0, 36):
        a, over = hive_wide(y), hive_wide(y + 1)
        inner = min(a, over) - 2.0
        for x in range(-16, 17):
            for z in range(-14, 15):
                e = hexd(x, z)
                if e > a:
                    continue
                if y == 0:                                                   # the queen's floor, tiled
                    q, r, rim = comb(x, z, 2.0)
                    w.put(x, 0, z, 'waxed_cut_copper' if rim > 0.8 else AMBER if (q * 7 + r * 3) % 11 == 0 else pick(COMB, x, 0, z))
                elif e > inner:
                    skin, under = hive_wall(x, y, z, a)
                    if y + 1 == next((t for t, _ in HIVE if t >= y), 0) + 1 and e > over - 1:      # a lip under every step of the dome
                        skin = under = pick(['stripped_oak_wood', 'waxed_cut_copper', 'honeycomb_block', 'waxed_copper_block'], x, y, z)
                    block = skin if e > a - 1.0 else under
                    if block:
                        w.put(x, y, z, block)
                    else:
                        w.clear(x, y, z)
                else:
                    w.clear(x, y, z)
    for y in range(1, 9):                                                    # the south gate, and a lesser one east: six-sided, framed
        for k in range(-5, 6):
            rim = max(abs(y - 3.6), abs(y - 3.6) / 2 + abs(k) * 0.866)
            for out in range(8, 16):
                for x, z, size in ((k, out, 3.9), (out, k, 3.1)):
                    if rim <= size:
                        w.clear(x, y, z)
                    elif rim <= size + 1.1 and hexd(x, z) > 10 and (out < 15 or x == k) and (x, z) in w.ground:
                        w.put(x, y, z, 'stripped_oak_wood' if rim <= size + 0.6 else 'waxed_copper_block')
    for x in (-6, 6):                                                        # two lamps before the gate
        w.column(x, 15, 1, 4, 'stripped_oak_wood')
        w.put(x, 5, 15, AMBER)
    w.column(0, 0, 35, 37, 'stripped_oak_wood')
    w.put(0, 38, 0, AMBER)

    def height(a):
        return 1 + min(9, a * 9 / 118)
    for x in range(-14, 15):                                                 # the gallery: up along the west wall, then round to the east
        for z in range(-12, 13):
            e, a = hexd(x, z), (math.degrees(math.atan2(z, x)) - 112) % 360
            if not 8.7 < e <= 10.3 or a > 300:
                continue
            s = round(height(a) * 2) / 2
            if a < 118:
                for y in range(1, math.ceil(s) - 1):
                    w.put(x, y, z, 'waxed_copper_block' if comb(a / 5, y, 1.5)[2] > 0.75 else pick(COMB, x, y, z))
            step(w, x, z, s, 'waxed_cut_copper', 'waxed_cut_copper')
            if e <= 9.5 and a > 12:
                y = math.ceil(s)
                if speck(x, y, z) > 0.86:
                    w.put(x, y, z, 'stripped_oak_wood')
                    w.put(x, y + 1, z, AMBER)
                else:
                    w.put(x, y, z, 'birch_fence')
    for z, low, half in ((-5, 14, 6), (0, 12, 7), (5, 14, 6)):               # combs hung from the roof, side by side
        for x in range(-10, 11):
            for y in range(low, 34):
                if hexd(x, z) > hive_wide(y) - 2 or (x / half) ** 2 + ((y - 24) / (24 - low)) ** 2 > 1 and y < 24:
                    continue
                q, r, rim = comb(x, y, 1.6)
                w.put(x, y, z, 'orange_terracotta' if rim > 0.8 else
                      (AMBER if speck(q, r, z, 4) < 0.22 else 'yellow_stained_glass' if speck(q, r, z, 4) < 0.45 else 'honeycomb_block'))
    for x in range(-3, 4):                                                   # the throne, against the north wall
        for y in range(1, 9):
            rim = max(abs(x), abs(x) / 2 + abs(y - 4.5) * 0.866)
            if rim <= 3.4:
                w.put(x, y, -10, 'waxed_copper_block' if rim > 2.5 else 'yellow_concrete' if rim > 1.3 else AMBER)
    for x in range(-2, 3):
        w.put(x, 1, -9, 'stripped_oak_wood' if abs(x) == 2 else 'yellow_wool')
        w.put(x, 2, -9, 'waxed_copper_block') if abs(x) == 2 else None
    for x, y, z, yaw in ((-6, 24, 9, 110), (10, 19, -9, 220), (-13, 14, -7, 330)):                   # bees settled on the outside
        bee(w, x, y, z, yaw)
    w.pois = [(0, 1, 0), (0, 1, 14)]
    tidy(w)
    return w


def honeycomb_wall():
    """A slab of comb as high as a cliff, bowed across the island, with a gate through it; honey has run out of it and pooled, and pillars
    of wax climb to a cell you can stand in."""
    w = Thicket(1603, paths=[[(0, -D), (0, D)], [(-D, 0), (-9, 3), (0, 3)], [(D, 0), (9, 3), (0, 3)]], hills=0.8, r=20,
                outline=lambda t: 1 / max(abs(math.cos(t - 0.26)), abs(math.sin(t - 0.26)), (abs(math.cos(t - 0.26)) + abs(math.sin(t - 0.26))) * 0.76))
    w.floor(['yellow_terracotta', 'honeycomb_block', 'packed_mud', 'coarse_dirt', 'moss_block'], 1603, 5)
    for (x, z), h in w.ground.items():                                       # wax tiles worn into the ground
        q, r, rim = comb(x, z, 2.6)
        if w[(x, h, z)] in w.SOFT and rim > 0.84 and speck(q, r, 0) > 0.35:
            w.put(x, h, z, 'orange_terracotta')
    glowcaps(w, 4, keep=((0, -6, 8),))
    blades(w, 5, h=(5, 8), keep=((0, -7, 9), (10, 10, 6), (-9, -6, 5), (9, -5, 5)))
    w.pave('waxed_cut_copper')
    for x in range(-19, 20):
        for z in range(-20, 0):
            d, u = math.hypot(x, z + 30), math.atan2(x, z + 30) * 24
            if abs(d - 24) > 2 or (x, z) not in w.ground:
                continue
            for y in range(1, 26):
                q, r, rim = comb(u, y - 3, 3.0)
                cu, cy = (q * 2 + (r % 2)) * 3.0, r * 5.196 + 3
                if cy > 23 * math.sqrt(max(0, 1 - (cu / 20) ** 2)) + speck(q, r, 1) * 3 - 1.5:
                    continue
                if (q, r) == (0, 0):
                    if rim > 0.8:
                        w.put(x, y, z, 'waxed_copper_block')
                    continue
                kind, face = speck(q, r, 6), d - 24                          # south is outward
                if rim > 0.7:
                    w.put(x, y, z, 'honeycomb_block' if speck(x, y, z) > 0.35 else 'yellow_terracotta')
                elif kind < 0.26:
                    w.put(x, y, z, 'orange_stained_glass' if abs(face) > 1 else AMBER)
                elif kind < 0.62:
                    if abs(face) < 1:
                        w.put(x, y, z, 'brown_terracotta')
                elif abs(face) <= 1.2 or kind > 0.8:
                    w.put(x, y, z, pick(FRAME, x, y, z))
    for k in range(9):                                                       # pillars of wax, each a step higher
        cx, cz = 14.6 - k * 1.2, -2.2 - (k ** 0.8) * 0.12 - (1.3 if k > 6 else 0)
        for x in range(int(cx) - 3, int(cx) + 4):
            for z in range(-7, 2):
                if hexd(z - cz, x - cx) <= 1.7 and (x, z) in w.ground and w.free(x, z, 0.5):
                    for y in range(1, 26):
                        if y <= k + 1:
                            w.put(x, y, z, 'honeycomb_block' if y == k + 1 else pick(COMB, x, y, z))
                        else:
                            w.clear(x, y, z)
    for x in range(3, 8):                                                    # the cell at the top of them, lined with light
        for z in range(-9, -4):
            if math.hypot(x, z + 30) <= 25.5 and math.hypot(x, z + 30) > 22.6:
                w.put(x, 9, z, 'waxed_copper_block')
                for y in range(10, 14):
                    w.clear(x, y, z)
                w.put(x, 14, z, 'waxed_copper_block' if x % 2 else AMBER)
    for (x, z), h in list(w.ground.items()):                                 # the spilt honey, shining from below
        d = math.hypot((x - 9) / 1.25, z - 10) + (patch(x, 0, z, 5, 3) - 0.5) * 2.4
        if d < 6.4 and w.free(x, z, 1.2):
            for y in range(1, h + 1):
                w.clear(x, y, z)
            w.put(x, 0, z, 'yellow_stained_glass' if d < 3.6 else 'orange_stained_glass' if d < 5.4 else 'orange_terracotta')
            w.put(x, -1, z, AMBER if (x + z) % 3 == 0 else 'yellow_concrete')
            w.put(x, -2, z, 'orange_terracotta')
    for x, low in ((-10, 5), (-9, 3), (-5, 9), (6, 11), (-14, 4)):           # drips down the face of the wall
        z = round(math.sqrt(26.2 ** 2 - x * x)) - 30
        for y in range(low, low + 6):
            if any((x, y + k, z - 1) in w for k in (0, 1, 2)):
                w.put(x, y, z, 'orange_stained_glass' if y < low + 4 else 'orange_terracotta')
    bee(w, -8, 21, -8, 200)
    bee(w, 14, 3, 5, 135)
    w.scatter(PLANTS, 60)
    w.pois = [(0, 1, 6), (5, 10, -6)]
    tidy(w)
    return w


def web(w, plane, at, cy, across, r, torn=4.5, seed=0):
    """An orb web standing across x or z: spokes of wool, rings of glass, dew where they meet; nothing hangs low enough to walk into."""
    def put(u, v, block):
        u, v = round(u), round(v)
        if v > torn:
            w.setdefault((at, v, u) if plane == 'x' else (u, v, at), block)
    spokes = 8
    for k in range(spokes):
        a = math.tau * k / spokes + 0.13
        for t in range(0, int(r * 1.12 * 2)):
            put(across + t / 2 * math.cos(a), cy + t / 2 * math.sin(a), 'white_wool')
    for ring in range(3, int(r) + 1, 3):
        for k in range(spokes):
            if speck(k, ring, seed) < 0.1:
                continue
            a, b = math.tau * k / spokes + 0.13, math.tau * (k + 1) / spokes + 0.13
            for i in range(17):
                t = i / 16
                sag = 1 - 0.09 * math.sin(math.pi * t)
                put(across + ring * sag * (math.cos(a) * (1 - t) + math.cos(b) * t), cy + ring * sag * (math.sin(a) * (1 - t) + math.sin(b) * t),
                    'white_stained_glass' if i % 16 else 'sea_lantern' if speck(k, ring, 9) > 0.7 else 'light_blue_stained_glass')


def web_gallery():
    """A nave of bent twigs roofed with sagging silk, and an orb web as wide as a house hung across either arm of the road."""
    w = Thicket(1604, paths=STRAIGHT, hills=1.0, r=20, top='podzol', outline=lambda t: 0.9 + 0.1 * math.cos(4 * t))
    w.floor(['podzol', 'coarse_dirt', 'podzol', 'moss_block'], 1604, 4)
    for k in range(16):                                                      # silk stretched over the ground
        a = math.tau * k / 16 + 0.1
        for t in range(6, 19):
            x, z = round(t * math.cos(a)), round(t * math.sin(a))
            if (x, z) in w.ground and w.free(x, z, 1):
                w.put(x, w.ground[(x, z)], z, 'white_wool')
    w.scatter(['fern'] * 3 + MOULD, 80)
    keep = [(s * 9, z, 3) for s in (-1, 1) for z in (-10, 10)]
    blades(w, 6, h=(5, 8), keep=keep, greens=['brown_terracotta', 'green_terracotta', 'moss_block', 'lime_terracotta'])
    ribs = (-14, -9, -4, 5, 10, 15)
    for i, z in enumerate(ribs):                                             # the nave
        for s in (-1, 1):
            reach = 6 + i % 2
            foot = w.ground.get((s * reach, z), 0)
            tube(w, (s * reach, foot, z), (s * (reach + 1), 13, z), (-s, 13 + i % 3, z), 0.8, 0.6, TWIG)
            tube(w, (s * reach, 7, z), (s * (reach + 3), 10, z), (s * (reach + 4), 13, z + 2), 0.5, 0.3, TWIG)
    for z0, z1 in zip(ribs, ribs[1:]):                                       # and its roof of silk
        for x in range(-6, 7):
            for z in range(z0 + 1, z1):
                t = (z - z0) / (z1 - z0)
                y = round(12.4 - (abs(x) / 6) ** 2 * 5 - math.sin(math.pi * t) * 2)
                if x % 3 == 0:
                    w.setdefault((x, y, z), 'white_wool')
                elif (z - z0) % 2 == 0:
                    w.setdefault((x, y, z), 'white_stained_glass')
        w.put(0, 9, (z0 + z1) // 2, 'pearlescent_froglight')                 # and a light in every bay
    for side in (-1, 1):                                                     # the two great webs, each between a pair of twigs
        x = side * 13
        for z, lean in ((-10, 3), (10, -3)):
            tube(w, (x, 0, z), (x + side, 12, z), (x, 21, z + lean), 1.2, 0.5, TWIG)
            tube(w, (x, 9, z), (x + side * 2, 13, z), (x + side * 5, 15, z + lean), 0.6, 0.3, TWIG)
        tube(w, (x, 20, -7), (x, 23, 0), (x, 20, 7), 0.6, 0.5, TWIG)
        web(w, 'x', x, 12, 0, 9, seed=side)
    spider(w, -12, 13, 0, 0)
    for x, z, y in ((6, -11, 6), (-6, 12, 6), (12, 6, 9), (-12, -7, 10), (7, 7, 7)):                 # bundles hung up for later
        ell(w, (x, y, z), (1.4, 2.2, 1.4), SILK)
        w.column(x, z, y + 3, y + 4, 'white_wool')
    glowcaps(w, 8, keep=keep, light='pearlescent_froglight', span=18)
    w.pave('coarse_dirt')
    w.pois = [(0, 1, 0)]
    tidy(w)
    return w


def giant_flowers():
    """A flower bed seen from the soil. A stair of leaves winds up the tallest stem to a sunflower you can stand on."""
    w = Thicket(1605, paths=ringed(7), hills=1.8, r=21, top='grass_block', outline=lambda t: 0.88 + 0.12 * math.cos(8 * t))
    w.floor(['grass_block', 'moss_block', 'grass_block', 'coarse_dirt'], 1605, 5)
    w.scatter(PLANTS + ['cornflower', 'poppy', 'pink_tulip'], 200)
    bed = [(12, -8), (8, -13), (-9, -12), (-14, -6), (-12, 8), (-7, 13), (9, 12), (14, 6)]
    for i, (x, z) in enumerate(bed):
        if i in (0, 4):
            x, y, z = stalk(w, x, z, 10 + i, leaves=3)
            tulip(w, x, y, z, 4, ('red_terracotta', 'red_concrete', 'orange_concrete', 'yellow_concrete') if i else
                  ('magenta_terracotta', 'magenta_concrete', 'pink_concrete', 'pink_wool'))
        elif i in (1, 5):
            x, y, z = stalk(w, x, z, 9 + i, leaves=2, size=4)
            daisy(w, x, y, z, 5.5, ('white_concrete', 'light_gray_wool') if i == 1 else ('light_blue_concrete', 'blue_terracotta'),
                  ['yellow_concrete', 'orange_terracotta'], count=8)
        elif i in (2, 6):
            tip = stalk(w, x, z, 13, lean=(3 if x < 0 else -3, 0), leaves=2, r=0.7)
            bell(w, tip[0], tip[1] - 1, tip[2], 3, ('purple_terracotta', 'purple_concrete', 'magenta_wool', 'pink_wool') if i == 2 else
                 ('blue_terracotta', 'blue_wool', 'light_blue_wool', 'light_blue_concrete'))
        else:
            x, y, z = stalk(w, x, z, 9 + i, leaves=2, size=4, r=0.6)
            clock(w, x, y + 3, z, 4)
    glowcaps(w, 4, keep=[(x, z, 3) for x, z in bed])
    w.pave(PAVE)
    for y in range(1, 15):
        w.disc(0, y, 0, 1.6, STEM[y % 3])
    for dx in range(-11, 12):                                                # the sunflower
        for dz in range(-11, 12):
            d, a = math.hypot(dx, dz), math.atan2(dz, dx)
            if d <= 4.6:
                w.put(dx, 15, dz, 'brown_terracotta' if comb(dx, dz, 1.2)[2] > 0.75 else 'orange_terracotta' if d > 3.4 else 'brown_concrete')
                w.put(dx, 14, dz, 'green_terracotta')
            elif d <= 7.2 + 3.4 * abs(math.cos(a * 6)) ** 0.7:
                w.put(dx, 15 + (1 if d > 9 else 0), dz, 'yellow_concrete' if d > 6.4 else 'orange_concrete' if speck(dx, 0, dz) > 0.4 else 'yellow_terracotta')
    winding(w, 0, 0, 1.9, lambda a: 4.3 + 1.2 * abs(math.sin(math.radians(a * 2))), 45, 560, lambda a: 1 + 15 * a / 560,
            lambda x, z: 'lime_terracotta' if (x * x + z * z) % 5 == 0 else 'moss_block', 'mossy_cobblestone')
    for a in range(0, 360, 60):
        w.put(round(4 * math.cos(math.radians(a))), 14, round(4 * math.sin(math.radians(a))), SHROOM)
    w.pois = [(0, 16, 0), (7, 1, 0)]
    tidy(w)
    return w


def ant_hill():
    """A hill of crumbs of earth with roads right through it and a lit nursery at its heart; a track winds up it to the rim, and ants carry
    leaves round its foot."""
    w = Thicket(1606, paths=STRAIGHT, hills=0.8, r=20.5, top='coarse_dirt', soil='packed_mud', rocks=['packed_mud', 'rooted_dirt', 'terracotta'], depth=19)
    w.floor(['coarse_dirt', 'moss_block', 'grass_block', 'coarse_dirt', 'packed_mud'], 1606, 4)
    big, high = 12.8, 21.0
    earth = ['packed_mud', 'terracotta', 'packed_mud', 'coarse_dirt', 'orange_terracotta', 'packed_mud']

    def at(s):
        return big * (1 - (s / high) ** 1.6)
    for x in range(-13, 14):
        for z in range(-13, 14):
            d = math.hypot(x, z)
            for y in range(1, 17):
                if d + (patch(x, y, z, 6, 3) - 0.5) * 1.6 <= at(y):
                    w.put(x, y, z, pick(earth, x, y, z))

    def height(a):
        return 1 + a * 6 / 78 if a < 78 else 7 + (a - 78) * 10 / 370
    winding(w, 0, 0, lambda a: at(height(a)) - 1.2, lambda a: at(height(a)) + 1.6, 100, 448, height, lambda x, z: pick(['mud_bricks', 'packed_mud', 'mud_bricks'], x, 0, z), 'mud_brick', under=5)
    for x in range(-5, 6):                                                   # the rim, round a window of amber that lights the nursery
        for z in range(-5, 6):
            d = math.hypot(x, z)
            if d <= 4.4:
                w.put(x, 16, z, AMBER if d < 1 else 'yellow_stained_glass' if d <= 1.8 else pick(earth, x, 16, z))
                for y in range(17, 21):
                    w.clear(x, y, z)
            if d <= 5:
                for y in range(13, 16):
                    w.setdefault((x, y, z), pick(earth, x, y, z))
    for x in range(-13, 14):                                                 # the roads through, and the nursery
        for z in range(-13, 14):
            d = math.hypot(x, z)
            for y in range(1, 9):
                room = (d / 6.6) ** 2 + ((y - 1) / 7) ** 2 <= 1
                along = min(max(abs(x - 0.5) - 1.5, 0), max(abs(z - 0.5) - 1.5, 0))
                if room or along == 0 and y <= 4 and d < 13.6 or along == 1 and y <= 3 and d < 13.6:
                    if base_name(w.get((x, y, z), '')) not in ('mud_brick_slab', 'mud_bricks') or y < 5:
                        w.clear(x, y, z)
            if d <= 6.6:
                w.put(x, 0, z, pick(['mud_bricks', 'packed_mud', 'moss_block'], x, 0, z))
    for x in range(-1, 2):
        for z in range(-1, 2):
            for y in range(7, 16):
                w.clear(x, y, z)
    for x, z in ((-4, -3), (-3, -5), (4, 5), (5, 3), (-5, 4), (4, -4)):      # eggs
        ell(w, (x, 1.4, z), (0.9, 1.5, 0.9), ['white_terracotta', 'white_wool', 'bone_block'])
    for a in range(45, 360, 90):
        w.put(round(5.6 * math.cos(math.radians(a))), 4, round(5.6 * math.sin(math.radians(a))), AMBER)
    for x, z, yaw, load in ((12, -12, 45, ('lime_terracotta', 'lime_wool', 'moss_block')), (-12, -12, 315, None),
                            (12, 12, 135, ('orange_terracotta', 'yellow_wool', 'orange_wool')), (-12, 12, 225, ('green_concrete', 'lime_concrete', 'green_wool'))):
        ant(w, x, w.ground.get((x, z), 0), z, yaw, load)
    for s in (-1, 1):                                                        # lamps at the tunnel mouths
        for x, z in ((s * 14, 4), (4, s * 14), (s * 14, -3), (-3, s * 14)):
            w.put(x, w.ground.get((x, z), 0) + 1, z, AMBER)
    w.scatter(['short_grass', 'dead_bush', 'fern'], 50)
    w.pave('packed_mud')
    w.pois = [(0, 1, 0), (3, 17, 0)]
    tidy(w)
    return w


def fallen_trunk():
    """A tree that fell and broke its back: the road runs through both hollow halves, shelf fungus climbs the outside, and a branch bridges
    the break along the top."""
    w = Thicket(1607, paths=STRAIGHT, hills=1.4, r=22, top='podzol', outline=lambda t: 1 / math.hypot(math.cos(t), math.sin(t) / 0.8))
    w.floor(['grass_block', 'moss_block', 'grass_block', 'moss_block', 'podzol'], 1607, 4)
    w.scatter(PLANTS + MOULD, 130)
    for x, z, c in ((-9, 14, 0), (12, 12, 1), (9, -13, 2), (-12, -13, 1)):   # last year's leaves
        warm = (('orange_terracotta', 'orange_wool', 'brown_wool'), ('red_terracotta', 'red_wool', 'brown_terracotta'),
                ('yellow_terracotta', 'yellow_wool', 'orange_terracotta'))[c]
        y = w.ground.get((x, z), 0) + 1
        leaf(w, (x - 5, y, z - 1), (x + 5, y + 1, z + 1), 1.5, 3.2, greens=warm, rib='brown_concrete')
    blades(w, 5, keep=((0, 0, 9),))
    glowcaps(w, 8, light=SHROOM, span=18)
    w.pave('coarse_dirt')

    def axis(x):
        return 5.0 + 0.02 * x, 0.5 + (1.2 if x > 0 else -0.8) * abs(x) / 14
    for x in range(-14, 15):
        cy, cz = axis(x)
        for z in range(-10, 12):
            jag = speck(z, 0, 3) * 3
            if -1.5 - jag * 0.7 < x < 2.5 + speck(z, 1, 8) * 2 or x > 12 + jag * 0.6 or x < -13:
                continue
            for y in range(-3, 15):
                ridge = int((math.atan2(y - cy, z - cz) + math.pi) * 6.9 + (patch(x, 0, 0, 5, 6) - 0.5) * 1.5)
                d = math.hypot(y - cy, z - cz) + (0.35 if ridge % 3 == 0 else 0)
                if d <= 7.6:
                    if d > 6.5:
                        w.put(x, y, z, 'moss_block' if y > cy + 5 and patch(x, 0, z, 8, 3) > 0.35 else
                              'dark_oak_wood' if ridge % 3 == 0 else 'spruce_wood[axis=x]' if ridge % 3 == 1 else 'oak_wood[axis=x]')
                    elif d > 5.2:
                        w.put(x, y, z, pick(['stripped_oak_wood', 'stripped_spruce_wood', 'stripped_oak_wood'], x, y, z))
                    elif y > 0:
                        w.clear(x, y, z)
                    else:
                        w.put(x, y, z, pick(['stripped_spruce_wood', 'moss_block', 'podzol'], x, y, z))
    for k in range(11):                                                      # the torn-up roots, spread like a hand
        a = math.tau * k / 11 + 0.2
        dy, dz = math.sin(a), math.cos(a)
        if dy < -0.35:
            continue
        tube(w, (-13, 4.4 + dy * 6, 0.5 + dz * 6), (-15, 4.4 + dy * 8, 0.5 + dz * 9), (-13 - speck(k, 1, 1) * 3, max(1, 4.4 + dy * 11), 0.5 + dz * 12.5), 1.2, 0.4,
             BARK)
    for x, y, z, tx, ty, tz in ((8, 10, -1, 11, 17, -5), (-8, 8, -5, -10, 13, -10)):                 # stubs of branches
        tube(w, (x, y, z), (x, y + 3, z), (tx, ty, tz), 1.5, 0.9, BARK)
        w.put(tx, ty + 1, tz, 'stripped_oak_wood')
    for x in range(-12, 13, 4):                                              # glow fungus inside
        if abs(x) > 5:
            cy, cz = axis(x)
            w.put(x, 8, round(cz) + 1, SHROOM)
            w.put(x + 1, 5, round(cz) + 5, SHROOM)
    for k in range(13):                                                      # the shelves, a step apart
        x, y = -13.5 + k * 0.92, k + 1
        cy, cz = axis(x)
        zf = cz + math.sqrt(max(0, 7.3 ** 2 - (y - cy) ** 2))
        for dx in range(-3, 4):
            for dz in range(-1, 5):
                px, pz = round(x) + dx, round(zf) + dz
                r = math.hypot(dx, dz)
                if r <= 2.6 and (px, pz) in w.ground:
                    old = w.get((px, y, pz))
                    if old is None or dz >= 0:
                        w.put(px, y, pz, 'white_terracotta' if r > 2 else 'orange_terracotta' if r > 1.2 else 'brown_mushroom_block')
                        for up in range(1, 3):
                            if base_name(w.get((px, y + up, pz), '')) not in ('brown_mushroom_block', 'orange_terracotta', 'white_terracotta'):
                                w.clear(px, y + up, pz)
    ramp(w, (-6, 13, 0), (7, 13, 1), 1.2, 'dark_oak_wood', 'dark_oak')       # the branch over the break
    for k in (4, 9):
        toadstool(w, k + 2, 4, 3, 2, 'gold', foot=11)
    w.pois = [(0, 1, 0), (7, 13, 1)]
    tidy(w)
    return w


def cocoon(w, x, y, z, kind, rx=2.0, ry=3.6):
    """A cocoon hanging from (x, y, z): silk, a green chrysalis studded with gold, or amber lit from inside."""
    mid = y - ry - 0.6
    if kind == 'silk':
        ell(w, (x, mid, z), (rx, ry, rx), lambda f, u, s: SILK[int((u * 3 + math.atan2(s, f) / 2) * 2) % 4])
    elif kind == 'jade':
        ell(w, (x, mid, z), (rx, ry, rx), lambda f, u, s: 'yellow_concrete' if 0.35 < u < 0.52 else
            ('lime_terracotta', 'lime_concrete', 'green_terracotta')[int((u + 1) * 4) % 3])
    else:
        ell(w, (x, mid, z), (rx, ry, rx), lambda f, u, s: 'orange_stained_glass' if int((u + 1) * 3.5) % 2 else 'orange_terracotta', hollow=0.95)
        ell(w, (x, mid, z), (rx - 1.1, ry - 1.3, rx - 1.1), AMBER, over=False)
    w.column(x, z, round(mid + ry), y, 'white_wool')


def cocoon_grove():
    """Bare hooked stems, each with a cocoon hung from its tip, round one cocoon as big as a hall, split down its sides and glowing."""
    w = Thicket(1608, paths=STRAIGHT, hills=1.6, r=19.5, outline=lambda t: 0.96 + 0.1 * math.sin(3 * t + 0.6))
    w.floor(['moss_block', 'podzol', 'moss_block', 'mycelium'], 1608, 5)
    for (x, z), h in w.ground.items():                                       # silk trodden into the ground round the great one
        d = math.hypot(x, z)
        if d < 11 and patch(x, 3, z, 21, 2) > d / 13 + 0.05:
            w.put(x, h, z, 'white_wool')
    w.scatter(PLANTS + MOULD, 110)
    hooks = [(15, -5), (5, -14), (-8, -11), (-14, -6), (-12, 7), (-6, 13), (8, 11), (14, 6)]
    for i, (x, z) in enumerate(hooks):
        h, a = 13 + (i * 5) % 7, math.atan2(z, x) + (1.5 if i % 2 else -1.5)
        foot = w.ground[(x, z)]
        tip = (round(x + 5 * math.cos(a)), foot + h - 2, round(z + 5 * math.sin(a)))
        tube(w, (x, foot, z), (x, foot + h * 1.35, z), tip, 1.2, 0.5, TWIG)
        cocoon(w, *tip, ('jade', 'silk', 'amber')[i % 3], *((2.2, 4.0) if i % 2 else (1.8, 3.2)))
        tube(w, (x, foot + h * 0.5, z), (x, foot + h * 0.8, z), (x - 3 * math.cos(a), foot + h * 0.85, z - 3 * math.sin(a)), 0.5, 0.3, TWIG)
    glowcaps(w, 4, keep=[(x, z, 3) for x, z in hooks] + [(0, 0, 9)])
    w.pave('coarse_dirt')

    tube(w, (14, w.foot(14, -13) or 0, -13), (17, 36, -15), (0, 27, 0), 2.4, 1.0, TWIG)      # the bough the great one hangs from
    tube(w, (14, 18, -13), (18, 22, -12), (21, 24, -5), 0.8, 0.4, TWIG)
    for y in range(1, 26):                                                   # wrapped in rising bands, pointed at its foot and crown
        t = y / 25
        wide = 7.3 * math.sin(math.pi * (0.24 + 0.76 * t)) ** 0.72 if t < 1 else 0.6
        for x in range(-8, 9):
            for z in range(-8, 9):
                d, a = math.hypot(x, z), math.degrees(math.atan2(z, x))
                wrap = (y * 0.21 + a / 360) % 1
                rim = wide + (0.5 if wrap < 0.3 else 0)
                gap = abs((a + 45) % 90 - 45)                                # open at the four roads, the slits closing as they rise
                if rim - 1.7 < d <= rim and gap >= 24 - max(0, y - 4) * 3:
                    w.put(x, y, z, 'light_gray_wool' if wrap < 0.08 else 'white_wool' if wrap < 0.3 else
                          'pearlescent_froglight' if 0.62 < wrap < 0.7 and speck(x, y, z) > 0.6 else 'white_concrete')
                elif d <= rim - 1.7:
                    w.clear(x, y, z)
    w.column(0, 0, 25, 27, 'white_wool')
    for x in range(-7, 8):
        for z in range(-7, 8):
            for y in range(1, 5):
                if math.hypot(x, z) < 6.2 or abs(x - 0.5) < 2.6 or abs(z - 0.5) < 2.6:
                    w.clear(x, y, z)
            if math.hypot(x, z) < 6.4:
                w.put(x, 0, z, AMBER if comb(x, z, 2)[2] < 0.35 else pick(SILK, x, 0, z))
    for i, (x, z) in enumerate(hooks[::2]):                                  # guy ropes from its crown to the stems
        w.line((round(x * 0.42), 15, round(z * 0.42)), (round(x * 0.93), 8 + i, round(z * 0.93)), 'white_wool')
    w.column(0, 0, 18, 24, 'white_wool')
    w.ball(0, 16, 0, 1.8, 2.2, AMBER)
    w.pois = [(0, 1, 0)]
    tidy(w)
    return w


def leaf_bridge():
    """A pool with one enormous leaf bowed across it: walk up its midrib and look down on the lily pads and a resting dragonfly."""
    w = Thicket(1609, paths=ringed(15), hills=0.8, r=21.5, depth=17)
    w.floor(['moss_block', 'grass_block', 'moss_block', 'mud'], 1609, 4)
    pond = {(x, z) for x, z in w.ground if math.hypot(x, z) + (patch(x, 0, z, 31, 4) - 0.5) * 2.0 < 12.4 and w.free(x, z, 1.6)}
    for x, z in pond:
        w.ground[(x, z)] = 0
        for y in range(1, 4):
            w.clear(x, y, z)
        for y in range(-2, 1):
            w.put(x, y, z, 'water')
        w.put(x, -3, z, 'sea_lantern' if speck(x, 3, z) > 0.96 else 'mud')
    for x, z, r, flower in ((-6, -4, 3, 1), (-1, -7, 2, 0), (5, 5, 3, 1), (0, 8, 2, 0), (-8, 1, 1.6, 0), (7, 0, 2, 0)):
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                a = math.degrees(math.atan2(dz, dx)) % 360
                if math.hypot(dx, dz) <= r + 0.2 and not 20 < (a + x * 40) % 360 < 60 and (x + dx, z + dz) in pond:
                    w.put(x + dx, 0, z + dz, 'lime_terracotta' if math.hypot(dx, dz) > r - 0.8 else ('green_concrete', 'moss_block')[int(a / 30) % 2])
        if flower:
            for k in range(8):
                a = math.tau * k / 8
                w.put(x + round(1.6 * math.cos(a)), 1 + k % 2, z + round(1.6 * math.sin(a)), 'pink_concrete' if k % 2 else 'magenta_wool')
            w.put(x, 0, z, 'green_concrete')
            w.put(x, 1, z, AMBER)
    w.scatter(PLANTS + ['blue_orchid'], 120)
    for a in range(20, 360, 72):                                              # reeds at the water's edge
        x, z = round(12.8 * math.cos(math.radians(a))), round(12.8 * math.sin(math.radians(a)))
        if (x, z) in w.ground and (x, z) not in pond and w.free(x, z, 0.8) and abs(x + z) > 7:
            blade(w, x, z, 9 + a % 5, 4, a + 90, 0.6)
    blades(w, 6, h=(5, 8), lean=(2, 3), keep=((13, -13, 7), (-13, 13, 5)))
    w.pave(PAVE)
    lean, half = 6.8, 1.4                                                    # the plant at the north-east, and the leaf it lets down
    tube(w, (15, 0, -13), (17, 12, -14), (13, 24, -12), 1.8, 0.8, STEM)
    for tx, ty, tz, low, size in ((6, 22, -19, 15, 3.5), (21, 22, -3, 17, 3.5), (4, 25, -8, 21, 3), (19, 27, -19, 22, 2.6)):
        leaf(w, (15, low, -13), (tx, ty, tz), 6, size)
    tulip(w, 13, 25, -12, 3, ('pink_terracotta', 'pink_concrete', 'pink_wool', 'white_wool'))

    def rise(t):
        return 1 + 7 * math.sin(math.pi * t) ** 0.85
    a, b = (-13, 1, 12), (12, 1, -11)
    long = math.dist(a, b)
    for x in range(-19, 20):
        for z in range(-19, 20):
            t = ((x - a[0]) * (b[0] - a[0]) + (z - a[2]) * (b[2] - a[2])) / long ** 2
            off = ((x - a[0]) * (b[2] - a[2]) - (z - a[2]) * (b[0] - a[0])) / long
            if not 0.04 < t < 0.97 or abs(off) > lean * math.sin(math.pi * min(1, t * 0.9 + 0.08)) ** 0.7:
                continue
            y = round(rise(t) - 1 + abs(off) * 0.28 - (abs(off) / lean) ** 3 * 2)
            if y < 1 or (y < 5 and (x, z) in w.road):
                continue
            vein = (int(t * long) + int(abs(off))) % 5 == 0
            w.put(x, y, z, 'lime_terracotta' if vein else 'lime_concrete' if abs(off) < 4.4 or speck(x, y, z) > 0.5 else 'lime_wool')
    ramp(w, a, b, half, 'stripped_bamboo_block', 'bamboo', rise=rise)
    tube(w, (12, 1, -11), (14, 2, -12), (15, 3, -13), 1, 1.2, STEM)
    dragonfly(w, -6, 11, -11, 60)
    tube(w, (-6, w.ground[(-6, -12)], -12), (-7, 6, -12), (-6, 9, -11), 0.4, 0.3, STEM)
    glowcaps(w, 5, keep=((13, -13, 5),), light='verdant_froglight')
    w.pois = [(0, 8, 0), (14, 1, 0)]
    tidy(w)
    return w


def mushroom_logs():
    """A stack of felled logs gone soft, toadstools sprung from it as tall as trees; a fallen branch leads over the road to its top."""
    w = Thicket(1610, paths=STRAIGHT, hills=1.4, r=19, top='mycelium', soil='dirt',
                outline=lambda t: 1 + 0.2 * max(0, math.cos(t + math.pi / 4)) ** 3 + 0.07 * math.cos(5 * t))
    w.floor(['mycelium', 'podzol', 'mycelium', 'moss_block'], 1610, 5)
    w.scatter(MOULD * 2 + ['fern'], 150)
    logs = ((3.2, -6.3), (3.2, -13.3), (8.9, -9.8))
    for i, (cy, cz) in enumerate(logs):
        x0, x1 = (4, 18) if i < 2 else (3, 15)
        for x in range(x0, x1 + 1):
            for y in range(0, 14):
                for z in range(-18, -2):
                    d = math.hypot(y - cy, z - cz)
                    if d > 3.6 or (x, z) not in w.ground:
                        continue
                    if x in (x0, x1):                                        # the cut ends show their rings
                        w.put(x, y, z, 'dark_oak_wood' if d > 2.9 else 'stripped_oak_wood' if int(d) % 2 else 'stripped_spruce_wood')
                    else:
                        w.put(x, y, z, 'moss_block' if d > 2.8 and y > cy + 2 and patch(x, 1, z, 14, 3) > 0.45 else pick(BARK, x, y, z))
    keep = ((-10, 10, 6), (11, 10, 5), (-9, -9, 6))
    toadstool(w, -11, 10, 13, 7.5, 'red', lean=(1, -1))
    toadstool(w, 12, 10, 9, 6, 'violet', lean=(-1, 1))
    toadstool(w, 7, 15, 5, 3, 'gold')
    toadstool(w, -6, 15, 4, 3, 'brown')
    toadstool(w, -15, 4, 5, 3, 'gold')
    toadstool(w, -14, -10, 7, 4, 'brown', lean=(1, -1))
    toadstool(w, -5, -14, 4, 3, 'violet')
    toadstool(w, 13, -10, 9, 6, 'brown', lean=(1, 0), foot=11)               # and those on the stack
    toadstool(w, 16, -5, 3, 2.6, 'gold', foot=6)
    toadstool(w, 8, -16, 6, 3.2, 'red', lean=(0, -1), foot=5)
    glowcaps(w, 6, keep=keep, light=SHROOM)
    w.pave('podzol')
    ramp(w, (-15, 1, -6), (5, 13, -10), 1.3, 'spruce_wood', 'spruce')
    for x in range(4, 10):
        for z in range(-11, -8):
            for y in range(13, 17):
                w.clear(x, y, z)
    for k in range(0, 5):
        w.put(2 + k * 3, 5 + (k % 2), -3 if k < 3 else -2, SHROOM) if (2 + k * 3, 5 + (k % 2), -4) in w else None
    w.pois = [(0, 1, 0), (6, 13, -10)]
    tidy(w)
    return w


def beetle_statue():
    """A horned beetle in weathered copper, tall enough that the roads cross beneath its belly, on a court of old paving."""
    w = Thicket(1611, paths=STRAIGHT + [ringed(13)[0]], hills=0.6, r=20, top='grass_block', soil='dirt', rocks=['stone', 'mossy_cobblestone', 'andesite'])
    w.floor(['moss_block', 'grass_block', 'grass_block'], 1611, 5)
    slabs = ['mossy_stone_bricks', 'stone_bricks', 'cracked_stone_bricks', 'moss_block', 'mossy_cobblestone']
    w.scatter(PLANTS, 90)
    w.pave('stone_bricks')
    for (x, z), h in list(w.ground.items()):
        d = math.hypot(x, z)
        if d < 12.4 or 14.8 < d < 16 and w.free(x, z, 0.5) and speck(x, 0, z) > 0.4:
            for y in range(1, 4):
                w.clear(x, y, z)
            w.put(x, 0, z, 'waxed_weathered_cut_copper' if 9.6 < d < 10.6 else 'waxed_oxidized_cut_copper' if 5 < d < 5.9 else pick(slabs, x, 0, z))
    b = Body(0, 0, 0, 90)

    def shell(f, u, s):
        if u < -0.25:
            return pick(['polished_blackstone', 'black_terracotta', 'deepslate_tiles'], int(f * 9), int(u * 9), int(s * 9))
        if abs(s) < 0.13:
            return 'waxed_copper_block'
        if u < 0.0 or int(abs(s) * 9) % 3 == 0 and int((f + 1) * 16) % 3 == 0:
            return 'waxed_exposed_copper'
        return ('waxed_weathered_copper', 'waxed_oxidized_copper', 'dark_prismarine', 'waxed_oxidized_copper')[int(patch(int(f * 9), int(u * 6), int(s * 7), 2, 3) * 4)]
    ell(w, b.at(-4, 9.5, 0), (9, 5.4, 7), shell, 90)
    ell(w, b.at(5, 9.8, 0), (4.4, 4.6, 5.8), lambda f, u, s: 'polished_blackstone' if u < -0.3 else
        ('dark_prismarine', 'waxed_weathered_copper', 'waxed_weathered_cut_copper')[int(patch(int(f * 7), int(u * 7), int(s * 7), 9, 2) * 3)], 90)
    ell(w, b.at(10, 9, 0), (3, 2.6, 3), ['waxed_exposed_copper', 'polished_blackstone', 'waxed_weathered_copper'], 90)
    horn = ['waxed_copper_block', 'waxed_exposed_copper', 'waxed_cut_copper']
    tube(w, b.at(11, 10, 0), b.at(19, 11, 0), b.at(17, 21, 0), 1.6, 0.8, horn)
    tube(w, b.at(6, 13, 0), b.at(7, 19, 0), b.at(13, 19, 0), 1.4, 0.5, horn)
    for s in (-1, 1):
        tube(w, b.at(17, 20, 0), b.at(17.5, 23, s), b.at(16, 24, s * 3), 0.8, 0.4, horn)
        ell(w, b.at(11, 9.6, s * 2.6), (1, 1, 1), AMBER, 90)
        tube(w, b.at(12, 8.5, s * 1.5), b.at(15, 8, s * 5), b.at(15, 12, s * 5), 0.4, 0.4, 'polished_blackstone')
        for f, to in ((6, 9), (0, 0), (-6, -9)):
            foot = b.cell(to * 0.98, 0, s * (11.5 if to == 0 else 9.4))
            for x in range(foot[0] - 1, foot[0] + 2):
                for z in range(foot[2] - 1, foot[2] + 2):
                    if (x, z) in w.ground and (x, z) not in w.road:
                        w.put(x, 1, z, 'chiseled_stone_bricks' if (x, z) == (foot[0], foot[2]) else 'mossy_stone_bricks')
            tube(w, b.at(f, 8, s * 4), b.at(f + to * 0.2, 13, s * 9), b.at(foot[2] * 0.98 if to else 0, 6.5, s * 10.5), 1.3, 0.9, ['polished_blackstone', 'black_terracotta'])
            tube(w, b.at(foot[2] * 0.98 if to else 0, 6.5, s * 10.5), b.at(foot[2], 4, s * 10.5), b.at(foot[2], 1.6, -foot[0]), 0.9, 0.7, ['polished_blackstone', 'black_terracotta'])
    for k, (x, z) in enumerate(((15, -8), (15, 9), (-15, -8), (-15, 9), (8, -16), (-8, -16), (9, 15), (-8, 16))):            # columns, some fallen short
        if (x, z) in w.ground and w.free(x, z, 1):
            y, tall = w.ground[(x, z)], 3 + (k * 3) % 5
            for i in range(1, tall + 1):
                w.put(x, y + i, z, 'mossy_stone_bricks' if speck(x, i, z) > 0.4 else 'stone_bricks')
            w.put(x, y + tall + 1, z, 'verdant_froglight')
    w.pois = [(0, 1, 0), (0, 1, 13)]
    tidy(w)
    return w


def drop(w, x, y, z, r, core=True):
    """A bead of dew: clear glass, sky in its middle, a glint high on one side."""
    ell(w, (x, y, z), (r, r, r), lambda f, u, s: 'white_stained_glass' if (f + 0.45) ** 2 + (u - 0.55) ** 2 + (s - 0.45) ** 2 < 0.22 else
        'cyan_stained_glass' if u < -0.45 else 'light_blue_stained_glass', hollow=1.0 if r > 2 else 0)
    if core and r > 2:
        w.column(round(x), round(z), round(y - r) + 1, round(y) - 1, 'light_blue_stained_glass')
    if core and r > 1:
        w.put(round(x), round(y), round(z), 'sea_lantern')


def dewdrop_meadow():
    """Morning grass taller than towers, all bent one way by the wind and strung with dew; one great drop has landed whole, and you can walk
    into it."""
    w = Thicket(1612, paths=[[(0, -D), (-3, -9), (-1, 0)], [(D, 0), (9, -3), (-1, 0)], [(0, D), (2, 9), (-1, 0)], [(-D, 0), (-9, 3), (-1, 0)], [(4, 5), (9, 9)]],
                hills=2.2, r=20.5, top='grass_block', outline=lambda t: 0.93 + 0.1 * math.cos(2 * (t - 0.7)))
    w.floor(['grass_block', 'moss_block', 'grass_block', 'grass_block'], 1612, 4)
    w.scatter(['short_grass'] * 8 + ['fern', 'azure_bluet', 'lily_of_the_valley'], 330)
    hero = (11, 11, 7.5)
    for i, tip in enumerate(blades(w, 26, h=(8, 15), lean=(4, 7), half=1.0, ang=30, keep=(hero, (-10, -10, 3)), apart=1.2)):
        if i % 2 == 0:
            drop(w, tip[0], tip[1] - 2, tip[2], 1.6)
    for x, z in sites(w, 6, 2, apart=3, keep=(hero,)):                       # drops fallen in the grass
        r = w.r.uniform(1.4, 2.6)
        drop(w, x, w.top(x, z) + r, z, r)
    tip = blade(w, -10, -10, 25, 13, 45, 1.6)                                # the tallest blade, and the drop about to leave it
    drop(w, tip[0], tip[1] - 5, tip[2], 4)
    w.column(tip[0], tip[2], tip[1] - 1, tip[1], 'light_blue_stained_glass')
    w.pave(PAVE)
    cx, cz = 11, 11
    for x in range(cx - 7, cx + 8):                                          # the landed one: a dome over a floor of light
        for z in range(cz - 7, cz + 8):
            d = math.hypot(x - cx, z - cz)
            if d > 6.4 or (x, z) not in w.ground:
                continue
            for y in range(1, 9):
                e = math.sqrt(d * d + (y * 1.0 - 1) ** 2)
                if 5.2 < e <= 6.3:
                    glint = math.hypot(x - cx + 3, y - 4, z - cz + 1) < 2.2
                    w.put(x, y, z, 'white_stained_glass' if glint else 'light_blue_stained_glass' if y > 2 else 'cyan_stained_glass')
                else:
                    w.clear(x, y, z)
            for y in (-1, 0):
                w.put(x, y, z, ('sea_lantern' if (x + z) % 4 == 0 else 'light_blue_concrete') if y else
                      'light_blue_stained_glass' if d < 5 else 'prismarine')
    for k in range(-1, 2):                                                   # its door faces the middle of the island
        for t in range(3, 8):
            for y in range(1, 4):
                w.clear(cx - t + max(0, k), y, cz - t - min(0, k))
                w.clear(cx - t + max(0, k) + 1, y, cz - t - min(0, k))
    w.pois = [(cx, 1, cz), (-1, 1, 0)]
    tidy(w)
    return w


def spool(w, x, z, colour, h=5, r=2.4):
    """A bobbin of thread standing on end."""
    y = w.ground.get((x, z), 0)
    for k in range(1, h + 3):
        rim = k in (1, h + 2)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= r + (0.5 if rim else -0.3):
                    w.put(x + dx, y + k, z + dz, 'birch_planks' if rim else f'{colour}_wool' if k % 3 else f'{colour}_terracotta')
    w.put(x, y + h + 3, z, 'stripped_birch_wood')


def silk_looms():
    """A loom built for a giant, its cloth pouring down off the roller and across the island; you can walk up the weave. Bobbins stand about,
    and finished lengths hang from poles."""
    w = Thicket(1613, paths=[[(0, -D), (-13, -11), (-12, 0)], [(D, 0), (13, 6), (0, 12)], [(0, D), (0, 12)], [(-D, 0), (-12, 0), (-9, 9), (0, 12)]],
                hills=0.8, r=20.5, outline=lambda t: 1 / (abs(math.cos(t)) ** 5 + abs(math.sin(t)) ** 5) ** 0.2 * 0.94)
    w.floor(['moss_block', 'grass_block', 'moss_block', 'coarse_dirt'], 1613, 5)
    w.scatter(PLANTS, 100)
    wood, beam = ['stripped_oak_wood', 'oak_wood', 'stripped_oak_wood'], ['stripped_spruce_wood', 'spruce_wood']
    weave = ('magenta_wool', 'yellow_wool', 'white_wool', 'orange_wool', 'white_wool', 'cyan_wool')

    def cloth(x, k):
        """A band of chevrons in a white border."""
        if abs(x) == 5:
            return 'white_wool' if k % 2 else 'light_gray_wool'
        return weave[((abs(x) + k) // 2) % len(weave)]
    ox, oz = 2, -8
    for (x, z), h in list(w.ground.items()):                                 # a level floor under it
        if abs(x - ox) <= 11 and -13 <= z <= 9:
            for y in range(1, max(h, 0) + 9):
                w.clear(x, y, z)
            if abs(x - ox) <= 9 and z <= -3:
                w.put(x, 0, z, ('oak_planks', 'spruce_planks', 'oak_planks')[(x + z // 3) % 3])
            elif (x, z) not in w.road:
                w.put(x, 0, z, 'moss_block')
    for s in (-1, 1):                                                        # the two side frames, braced
        for z in (oz - 4, oz + 4):
            w.column(ox + s * 8, z, 1, 17, 'stripped_oak_wood')
            w.column(ox + s * 9, z, 1, 14, 'oak_wood')
            w.put(ox + s * 8, 18, z, AMBER)
        for y in (7, 16):
            w.line((ox + s * 8, y, oz - 4), (ox + s * 8, y, oz + 4), 'spruce_wood')
        w.line((ox + s * 9, 8, oz - 4), (ox + s * 9, 14, oz + 4), 'stripped_spruce_wood')
        w.line((ox + s * 9, 14, oz - 4), (ox + s * 9, 8, oz + 4), 'stripped_spruce_wood')
    for x in range(ox - 9, ox + 10):                                         # rollers across it
        for y, z, r in ((16, oz, 1.7), (7, oz + 4, 1.7), (12, oz - 4, 0.9), (16, oz - 4, 0.6), (16, oz + 4, 0.6)):
            for dy in range(-2, 3):
                for dz in range(-2, 3):
                    if math.hypot(dy, dz) <= r + 0.1:
                        w.put(x, y + dy, z + dz, pick(beam if abs(x - ox) > 6 else ['white_wool'] if y == 16 and r > 1 else wood, x, y + dy, z + dz))
    for x in range(-6, 7):                                                   # the threads, two sheets of them crossing at the shuttle
        top, low = (ox + x, 15, oz), (ox + x, 8, oz + 3)
        w.line(top, low, 'white_wool' if x % 2 else 'light_gray_wool') if x % 2 else None
        w.line((ox + x, 12, oz - 3), (ox + x, 8, oz + 3), 'yellow_wool') if x % 2 == 0 else None
    ell(w, (ox + 2, 9, oz + 3), (3.4, 0.9, 1.1), ['stripped_dark_oak_wood', 'waxed_copper_block'])
    for x in range(-5, 6):                                                   # the cloth: down off the roller, then along the ground
        for k in range(0, 27):
            z = oz + 6 + k
            y = max(0, 8 - k)
            if (ox + x, z) in w.ground:
                if y:
                    w.put(ox + x, y, z, cloth(x, k))
                    w.put(ox + x, y - 1, z, cloth(x, k)) if y > 1 else None
                elif k > 7 and z < 17 - abs(x) % 2 and (math.hypot(ox + x, z - D) > 3.4):
                    w.put(ox + x, 0, z, cloth(x, k))
                    for up in range(1, 5):
                        w.clear(ox + x, up, z)
    for x, z, c in ((-6, -15, 'cyan'), (15, -11, 'yellow'), (-15, 7, 'orange'), (-7, 5, 'magenta'), (13, 13, 'lime')):
        if clear_of(w, x, z, 2):
            spool(w, x, z, c)
    for z, c in ((-4, ('orange_wool', 'yellow_wool')), (3, ('cyan_wool', 'light_blue_wool'))):       # lengths hung to air
        for x in (12, 19):
            if (x, z) in w.ground:
                w.column(x, z, 1, 9, 'spruce_wood')
        for x in range(12, 20):
            w.put(x, 10, z, 'stripped_spruce_wood')
            for y in range(6 - (x % 3 == 0), 10):
                if 12 < x < 19:
                    w.put(x, y, z, c[(x + y) // 2 % 2])
    glowcaps(w, 5, light='pearlescent_froglight')
    w.pave(PAVE)
    for (x, z) in list(w.road):                                              # the road does not cut the cloth
        if abs(x - ox) <= 5 and 6 <= z < 17 and w.get((x, 0, z)) == PAVE and math.hypot(x, z - D) > 3.4:
            w.put(x, 0, z, cloth(x - ox, z - oz - 6))
    w.pois = [(0, 1, 9), (ox, 9, oz + 6)]
    tidy(w)
    return w


def wings(x, z):
    """A butterfly from above, ten blocks to a side: what colours the wing at (x, z), or nothing off it."""
    x = abs(x)
    fore = ((x - 7.2) / 7.4) ** 2 + ((z + 4.4 + (x - 7) * 0.45) / 4.6) ** 2
    hind = ((x - 5) / 5.2) ** 2 + ((z - 5 - (x - 5) * 0.3) / 4.6) ** 2
    e = min(fore, hind)
    if e > 1 or x < 1:
        return None
    if e > 0.74:
        return 'white_concrete' if (int(x * 1.4) + int(z * 1.4)) % 3 == 0 and e < 0.93 else 'black_concrete'
    if abs(fore - hind) < 0.12 or abs(math.sin(math.atan2(z, x) * 5)) < 0.13:
        return 'black_terracotta'
    return 'yellow_concrete' if e < 0.13 else 'orange_concrete' if e < 0.42 else 'orange_terracotta' if fore < hind else 'red_terracotta'


def butterfly_house():
    """A dome of glass on copper ribs with a garden inside it, and on its crown a butterfly wider than the dome, wings half raised."""
    w = Thicket(1614, paths=STRAIGHT, hills=1.0, r=20.5, top='grass_block', outline=lambda t: 0.86 + 0.14 * abs(math.cos(2 * t)))
    w.floor(['grass_block', 'moss_block', 'moss_block'], 1614, 5)
    w.scatter(PLANTS + ['cornflower', 'pink_tulip', 'poppy', 'lily_of_the_valley'], 210)
    keep = ((0, 0, 13),)
    for i, (x, z) in enumerate(sites(w, 5, 1, span=17, apart=5, keep=keep)):
        x, y, z = stalk(w, x, z, 4 + i % 3, leaves=1, size=3, r=0.4)
        daisy(w, x, y, z, 3.2, (('pink_concrete', 'magenta_terracotta'), ('white_concrete', 'light_gray_wool'), ('light_blue_concrete', 'blue_terracotta'))[i % 3],
              'yellow_concrete', count=6, droop=1)
    glowcaps(w, 4, keep=keep)
    w.pave(PAVE)
    for x in range(-11, 12):
        for z in range(-11, 12):
            d = math.hypot(x, z)
            if d > 11.4:
                continue
            for y in range(1, 14):
                e = math.sqrt((d / 11.2) ** 2 + ((y - 1) / 12.0) ** 2)
                a = math.degrees(math.atan2(z, x)) % 30
                if 0.92 < e <= 1.015:
                    rib = min(a, 30 - a) * math.radians(1) * d < 0.62 or y in (1, 6) or d < 1.5
                    w.put(x, y, z, ('waxed_exposed_copper' if y > 6 else 'waxed_cut_copper') if rib else
                          'white_stained_glass' if speck(x, y, z) > 0.75 else 'light_blue_stained_glass' if y > 8 else 'glass')
                elif e < 0.92:
                    w.clear(x, y, z)
            if d < 10.2 and (x, z) in w.ground and (x, z) not in w.road:
                w.put(x, 0, z, 'moss_block' if patch(x, 0, z, 41, 3) > 0.45 else 'grass_block')
    for s in (-1, 1):                                                        # four doors, tall and framed
        for k in range(-3, 5):
            for y in range(1, 7):
                for out in (8, 9, 10, 11):
                    for x, z in ((k, s * out), (s * out, k)):
                        if -1 <= k <= 2 and y < 6:
                            w.clear(x, y, z)
                        elif k in (-2, 3) and out > 9 or y == 6 and -2 <= k <= 3 and out > 9:
                            w.put(x, y, z, 'waxed_copper_block')
    for x, z, c in ((5, 5, 'pink'), (-5, 5, 'magenta'), (5, -5, 'light_blue'), (-5, -5, 'yellow')):   # what grows inside
        w.column(x, z, 1, 5, 'green_concrete')
        leaf(w, (x, 1, z), (x * 1.6, 3, z), 2, 1.2)
        daisy(w, x, 6, z, 2.6, (f'{c}_wool', f'{c}_terracotta'), AMBER, count=6, droop=1)
    for x, z in ((3, 6), (6, 3), (-3, 6), (-6, 4), (4, -6), (-6, -3), (-4, -7), (7, -3), (3, 4), (-4, 3)):
        if (x, 1, z) not in w and w.get((x, 0, z)) in ('moss_block', 'grass_block'):
            w.put(x, 1, z, ('allium', 'pink_tulip', 'oxeye_daisy', 'azure_bluet')[(x + z) % 4])
    for x in range(-16, 17):                                                 # the butterfly
        for z in range(-13, 13):
            block = wings(x, z)
            if block:
                w.put(x, round(15 + (abs(x) / 15) ** 1.4 * 6), z, block)
    tube(w, (0, 15, 9), (0, 14, 0), (0, 15, -6), 0.9, 1.4, ['black_terracotta', 'brown_concrete', 'black_terracotta'])
    ell(w, (0, 16, -7), (1.6, 1.5, 1.6), ['black_terracotta', 'brown_concrete'])
    w.column(0, 0, 12, 14, 'brown_concrete')
    for s in (-1, 1):
        w.put(s, 17, -8, AMBER)
        tube(w, (s, 17, -8), (s * 2, 19, -11), (s * 4, 22, -12), 0.3, 0.3, 'black_terracotta')
        w.put(s * 4, 23, -12, AMBER)
    w.pois = [(0, 1, 0)]
    tidy(w)
    return w


def berry(w, x, y, z, r, colours):
    """A bramble berry: a cluster of beads."""
    ell(w, (x, y, z), (r, r * 1.1, r), lambda f, u, s: colours[0] if comb(math.atan2(s, f) * r * 0.9, u * r, 1.1)[2] > 0.8 else
        colours[1 + int(speck(int(f * 5), int(u * 5), int(s * 5)) * (len(colours) - 1))])
    w.put(round(x), round(y + r * 1.1) + 1, round(z), 'green_concrete')


def bramble_maze():
    """Hedges set as a maze, thorned stems as thick as barrels looping over them, and in the court at the middle a berry the size of a cart."""
    w = Thicket(1615, paths=[[(0, -D), (0, -14)], [(D, 0), (14, 0)], [(0, D), (0, 14)], [(-D, 0), (-14, 0)]], hills=0, r=18.5, top='podzol',
                outline=lambda t: 1 / (abs(math.cos(t)) ** 4 + abs(math.sin(t)) ** 4) ** 0.25)
    w.floor(['podzol', 'coarse_dirt', 'rooted_dirt', 'podzol', 'moss_block'], 1615, 3)
    span = range(-3, 4)
    cells_ = {(i, j) for i in span for j in span if all((i * 5 + a, j * 5 + b) in w.ground for a in (-2, 2) for b in (-2, 2))}
    court = {(i, j) for i in (-1, 0, 1) for j in (-1, 0, 1)}
    opened, seen, trail = set(), {(0, 3)}, [(0, 3)]
    while trail:                                                             # a way from every cell to every other
        i, j = trail[-1]
        near = [(i + a, j + b) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)) if (i + a, j + b) in cells_ and (i + a, j + b) not in seen]
        if not near:
            trail.pop()
            continue
        n = w.r.choice(near)
        opened.add(frozenset(((i, j), n)))
        seen.add(n)
        trail.append(n)
    assert seen == cells_, 'part of the maze is walled off'
    for i, j in sorted(cells_):                                              # and a few more, so it loops
        for n in ((i + 1, j), (i, j + 1)):
            if n in cells_ and (((i, j) in court and n in court) or w.r.random() < 0.22):
                opened.add(frozenset(((i, j), n)))

    def hedge(x, z):
        if (x, z) not in w.ground or any(math.hypot(x - a, z - b) < 4 for a, b in DOCKS):
            return False
        i, j = (x + 1) // 5, (z + 1) // 5                                    # the cell, and whether this is its passage or its east and south walls
        a, b = (x + 1) % 5 > 2, (z + 1) % 5 > 2
        if (i, j) not in cells_:
            return any(((x + p + 1) // 5, (z + q + 1) // 5) in cells_ for p in (-2, 0, 2) for q in (-2, 0, 2))
        if a and b:
            return not {(i, j), (i + 1, j), (i, j + 1), (i + 1, j + 1)} <= court
        if a:
            return (i + 1, j) in cells_ and frozenset(((i, j), (i + 1, j))) not in opened or (i + 1, j) not in cells_ and i != 3
        if b:
            return (i, j + 1) in cells_ and frozenset(((i, j), (i, j + 1))) not in opened or (i, j + 1) not in cells_ and j != 3
        return False
    leafy = ['dark_oak_leaves', 'oak_leaves', 'muddy_mangrove_roots', 'dark_oak_leaves', 'azalea_leaves', 'flowering_azalea_leaves']
    walls = [(x, z) for x, z in w.ground if hedge(x, z)]
    for x, z in walls:
        for y in range(1, 5 + int(patch(x, 0, z, 61, 3) * 2.6)):
            w.put(x, y, z, pick(leafy, x, y, z))
    lanes = {(x, z) for x, z in w.ground if not hedge(x, z)}
    cane = ['dark_oak_wood', 'mangrove_wood', 'dark_oak_wood', 'stripped_mangrove_wood']
    canes = (((-17, 13), (-13, -17), 21), ((-13, -12), (17, -13), 25), ((13, -17), (17, 12), 20), ((17, 17), (-12, 12), 24))
    for i, ((x0, z0), (x1, z1), top) in enumerate(canes):
        mid = ((x0 + x1) / 2, top * 1.15, (z0 + z1) / 2)
        a, b = (x0, 0, z0), (x1, 2, z1)
        tube(w, a, mid, b, 1.5, 0.9, cane)
        for k in range(1, 12):                                               # thorns, and berries hung between them
            t = k / 12
            p = bend(a, mid, b, t)
            if p[1] < 6:
                continue
            turn = k * 2.4
            out = (math.cos(turn), 0.4, math.sin(turn))
            for d in (1.6, 2.6):
                w.setdefault(tuple(round(p[c] + out[c] * d) for c in range(3)), 'red_terracotta' if d < 2 else 'pink_terracotta')
            if k % 3 == 0:
                x, y, z = round(p[0]), round(p[1]) - 3, round(p[2])
                w.column(x, z, y + 1, y + 2, 'green_terracotta')
                berry(w, x, y - 1, z, 1.7, (('purple_concrete', 'purple_wool', 'magenta_concrete'), ('red_terracotta', 'red_concrete', 'red_wool'))[(i + k) % 2])
            elif k % 6 == 1:
                leaf(w, p, (p[0] + 4 * math.cos(turn + 1), p[1] + 1, p[2] + 4 * math.sin(turn + 1)), 1.5, 1.6)
    for x, z in lanes:
        for y in range(1, 5):
            w.clear(x, y, z)
    berry(w, 0, 9.4, -1, 5.0, ('purple_terracotta', 'purple_concrete', 'magenta_concrete', 'purple_wool'))
    for x, z in ((-3, -4), (3, -4), (-3, 2), (3, 2)):                        # the great berry rests on four stubs, so you can walk under it
        w.column(x, z, 1, 7, 'mangrove_wood')
    for x in range(-4, 5):
        for z in range(-5, 4):
            if math.hypot(x, z + 1) < 3.2:
                for y in range(1, 4):
                    w.clear(x, y, z)
    for a in range(0, 360, 72):
        leaf(w, (0, 15, -1), (6 * math.cos(math.radians(a)), 14, -1 + 6 * math.sin(math.radians(a))), 3, 1.0)
    w.column(0, -1, 15, 18, 'green_terracotta')
    w.put(0, 4, -1, SHROOM)
    for i, (x, z) in enumerate(sorted(walls)):                               # lights in the hedges
        if speck(x, 5, z, 3) > 0.93:
            w.put(x, 3, z, SHROOM)
    w.scatter(MOULD + ['fern'] * 3, 45)
    w.pave('coarse_dirt')
    w.pois = [(0, 1, 5), (0, 1, 0)]
    tidy(w)
    return w


PIECES = [camp, queens_hive, honeycomb_wall, web_gallery, giant_flowers, ant_hill, fallen_trunk, cocoon_grove, leaf_bridge, mushroom_logs, beetle_statue,
          dewdrop_meadow, silk_looms, butterfly_house, bramble_maze]

if __name__ == '__main__':
    write('bug', PIECES)
