"""The fifteen islands a Flying expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/flying/<name>.nbt. Run `python tools/atlas_flying.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. Islands of cloud high in bright air:
white and light gray wool and concrete, quartz, calcite and snow, birch and cherry wood, light blue glass, and every colour of wool where
the wind can catch it. Nothing here holds items or burns (the lights are froglight, sea lanterns, lanterns and end rods). The finale is the
Cloud Temple, a round open temple under a glass dome, on terraces of cloud with a stair on every side; the boss waits on its floor.

The outlines, reliefs and most small helpers are atlas_ground.py's; here the underside of an island swells like a cloud ({Cloud.under})."""
import math

from atlas_common import roads
from atlas_grass import D, DOCKS, stands, walk, walkable, wild_spots, write
from atlas_ground import SIDES, Dune, box, canopy, climb, connect, dice, discs, grain, keep_clear, line, lobes, pad, post, ramp, wind
from atlas_islands import noise

PEARL, SEA = 'pearlescent_froglight', 'sea_lantern'
WHITE, QUARTZ, SMOOTH = 'white_concrete', 'quartz_bricks', 'smooth_quartz'
SHADE = ['light_gray_concrete', 'light_gray_wool', 'diorite', 'white_wool', 'white_wool', 'snow_block']   # a cloud, from below to its top
DUSK = ['magenta_terracotta', 'pink_terracotta', 'pink_wool', 'pink_wool', 'pink_wool', 'white_wool']
STORM = ['black_wool', 'gray_concrete', 'gray_wool', 'gray_wool', 'light_gray_wool', 'light_gray_wool']
CLOUD = ['white_wool', 'snow_block', 'white_concrete', 'white_wool']
BRIGHT = ['red_wool', 'orange_wool', 'yellow_wool', 'lime_wool', 'light_blue_wool', 'blue_wool', 'purple_wool', 'pink_wool']
MEADOW = ['short_grass'] * 7 + ['dandelion', 'cornflower', 'oxeye_daisy', 'azure_bluet', 'allium', 'pink_tulip']
STEPS = ['quartz_slab[type=bottom]', 'smooth_quartz_slab[type=bottom]', 'birch_slab[type=bottom]', 'diorite_slab[type=bottom]']
SKY = {f'{c}_{k}' for c in ('white', 'light_gray', 'gray', 'light_blue', 'pink', 'yellow', 'lime', 'cyan', 'orange', 'purple', 'magenta', 'red') for k in ('wool', 'concrete', 'terracotta')} | {
    'snow_block', 'calcite', 'diorite', 'polished_diorite', 'quartz_block', 'smooth_quartz', 'quartz_bricks', 'andesite', 'polished_andesite', 'tuff', 'stone',
    'grass_block', 'moss_block', 'dirt', 'birch_planks', 'cherry_planks', 'hay_block', 'black_wool'}


class Cloud(Dune):
    """An island that is a cloud: its underside hangs in round swells, shaded darker the lower they go."""
    SOFT = SKY

    def __init__(self, seed, shade=SHADE, **kw):
        self.shade = shade
        kw.setdefault('skin', CLOUD)
        kw.setdefault('top', 'white_wool')
        kw.setdefault('soil', 'white_wool')
        super().__init__(seed, bands=lambda x, y, z: ramp(shade, 1 + y * 0.1, x, y, z), **kw)

    def swell(self, x, z, size=8):
        """0 in the creases between two swells, 1 in the middle of one."""
        best = 0.0
        for i in range(x // size - 1, x // size + 2):
            for j in range(z // size - 1, z // size + 2):
                a, b = (i + dice(i, 1, j, self.seed)) * size, (j + dice(i, 2, j, self.seed)) * size
                best = max(best, 1 - (math.hypot(x - a, z - b) / (size * 0.95)) ** 2)
        return math.sqrt(max(0.0, best))

    def under(self, x, z, h, d, depth):
        drop = int(depth * math.sqrt(max(0.0, 1 - max(0.0, d) ** 2)) * (0.42 + 0.58 * self.swell(x, z))) + 2
        for y in range(-max(drop, 3 - h), h):
            self.put(x, y, z, ramp(self.shade, 1 - (h - y) / (drop + max(h, 0) + 1), x, y, z))
        self.put(x, h, z, grain(self.skin, x, h, z) if isinstance(self.skin, list) else self.skin(x, h, z))

    def puff(self, x, y, z, r, squash=0.72, shade=None, adrift=False):
        """A ball of cloud. One that lies on the island keeps to its ground, so nobody can climb out over it, and off the roads."""
        shade = shade or self.shade
        for dx in range(-math.ceil(r), math.ceil(r) + 1):
            for dz in range(-math.ceil(r), math.ceil(r) + 1):
                a, c = x + dx, z + dz
                for dy in range(-math.ceil(r * squash), math.ceil(r * squash) + 1):
                    b = y + dy
                    if math.hypot(dx, dy / squash, dz) + (dice(a, b, c, 4) - 0.5) * 0.5 > r:
                        continue
                    if not adrift and (b >= 0 and (a, c) not in self.ground or b < 5 and self.near.get((a, c), 0) < 1.4):
                        continue
                    if b >= 0 or (a, b, c) not in self:
                        self.put(a, b, c, ramp(shade, (dy / (r * squash) + 1) / 2 + 0.12, a, b, c))

    def billows(self, count, r=(1.8, 3.2), shade=None):
        """Puffs heaped along the island's rim, away from the landings."""
        rim = sorted(p for p in self.ground if any((p[0] + dx, p[1] + dz) not in self.ground for dx, dz in SIDES.values()))
        placed = []
        for x, z in self.r.sample(rim, len(rim)):
            if len(placed) >= count:
                break
            if self.near[(x, z)] < 4 or any(math.hypot(x - a, z - b) < 7 for a, b in DOCKS) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
                continue
            size = self.r.uniform(*r)
            self.puff(x, self.ground[(x, z)] + round(size * 0.2), z, size, shade=shade)
            placed.append((x, z))


# ------------------------------------------------------------------- things that catch the wind

def lamp(w, x, z, pole='birch_fence', light=PEARL, h=3, foot='quartz_bricks'):
    post(w, x, z, pole=pole, light=light, h=h, foot=foot)


def kite(w, x, y, z, a, colours, tail=6, along=True, lean=0.35):
    """A diamond kite with its spine, spreaders and a tail, tilted into the wind; along the x axis or the z axis."""
    def at(u, v, d=0):
        s = d + round(v * lean)
        return (x + u, y + v, z + s) if along else (x + s, y + v, z + u)
    low = round(a * 1.5)
    for u in range(-a, a + 1):
        for v in range(-low, a + 1):
            if abs(u) / a + (v / a if v > 0 else -v / low) <= 1.02:
                w.put(*at(u, v), WHITE if u == 0 or v == 0 else colours[(u > 0) + 2 * (v > 0)])
    for k in range(1, tail + 1):
        u = round(1.6 * math.sin(k * 0.9))
        w.put(*at(u, -low - k), colours[k % len(colours)] if k % 2 else 'white_wool')
        if k % 3 == 0:
            for e in (-1, 1):
                w.put(*at(u + e, -low - k), colours[(k // 3) % len(colours)])
    return at(0, 0, 1)


def tether(w, x, y, z, a, b):
    """The string, down to a peg in the ground: a run of thin panes."""
    g = w.ground.get((a, b), 0)
    n = max(abs(x - a), abs(y - g), abs(z - b))
    for s in range(1, n - 1):
        w.setdefault((round(x + (a - x) * s / n), round(y + (g - y) * s / n), round(z + (b - z) * s / n)), 'white_stained_glass_pane')
    w.put(a, g + 1, b, 'stripped_birch_wood')
    w.put(a, g + 2, b, 'birch_fence')


def feather(w, x, z, h, colours, bend=(3, 0), wide=2.6):
    """A great feather standing on its quill: a pale shaft that curves, barbs swept up and out from it, the tip in another colour."""
    y0 = w.ground[(x, z)]
    along = abs(bend[1]) > abs(bend[0])                                      # the vane stands across the bend
    for k in range(0, h + 1):
        t = k / h
        cx, cz = round(x + bend[0] * t * t), round(z + bend[1] * t * t)
        w.put(cx, y0 + k + 1, cz, 'quartz_pillar' if t < 0.25 else 'smooth_quartz')
        if t < 0.22:
            continue
        half = wide * math.sin(math.pi * min(1.0, (t - 0.12) * 1.02)) ** 0.7
        for s in (-1, 1):
            if dice(k // 2, s, x, 3) < 0.12:                                 # a barb or two missing
                continue
            for u in range(1, round(half) + 1):
                b = colours[1] if t > 0.72 else colours[0] if (k + u) % 4 else 'white_wool'
                w.setdefault((cx + (0 if not along else s * u), y0 + k + 1 + u // 2, cz + (s * u if not along else 0)), b)


def sock(w, x, y, z, long, r, colours=('orange_wool', 'white_wool'), turn=(1, 0)):
    """A windsock: open rings getting smaller, streaming from its mast and sagging at the end."""
    for k in range(long):
        rr, drop = r * (1 - 0.6 * k / long), round((k / long) ** 2 * 2.4)
        for u in range(-4, 5):
            for v in range(-4, 5):
                if rr - 1.1 < math.hypot(u, v) <= rr + 0.2 or k == long - 1 and math.hypot(u, v) <= rr:
                    w.put(x + turn[0] * (k + 1) + turn[1] * u, y - drop + v, z + turn[1] * (k + 1) + turn[0] * u, colours[k // 2 % 2])


def envelope(w, cx, cy, cz, r, colours, mouth=0.3):
    """A balloon's envelope, a shell in gores that narrows to its mouth."""
    for y in range(-round(r * 1.45), round(r) + 1):
        t = -y / (r * 1.45)
        rr = r * (math.sqrt(max(0.0, 1 - (y / r) ** 2)) if y >= 0 else (1 - (1 - mouth) * t ** 1.7))
        for dx in range(-math.ceil(r), math.ceil(r) + 1):
            for dz in range(-math.ceil(r), math.ceil(r) + 1):
                d = math.hypot(dx, dz)
                if d <= rr + 0.2 and (d > rr - 1.15 or y >= r * 0.8):
                    gore = int((math.degrees(math.atan2(dz, dx)) + 360) / 360 * len(colours) * 2 + 0.5) % len(colours)
                    w.put(cx + dx, cy + y, cz + dz, 'white_wool' if y == 0 else colours[gore])


def pinwheel(w, x, z, h, r, colours, along=True):
    """A toy windmill on a pole: four folded sails, their backs a shade apart, a pin in the middle."""
    y0 = w.ground[(x, z)]
    w.column(x, z, y0 + 1, y0 + h, 'birch_log')
    for k in range(1, h, 4):
        w.put(x, y0 + k, z, 'stripped_birch_log')
    cy = y0 + h
    for u in range(-r, r + 1):
        for v in range(-r, r + 1):
            for turn in range(4):
                p, q = ((u, v), (v, -u), (-u, -v), (-v, u))[turn]            # each sail is the same one, a quarter turn on
                if p > 0 and -0.2 <= q <= p * 0.95 and p + q * 0.3 <= r + 0.4:
                    b = colours[0] if q > p * 0.45 else colours[1]
                    w.put(*((x + u, cy + v, z + 1) if along else (x + 1, cy + v, z + u)), b)
    w.put(*((x, cy, z + 2) if along else (x + 2, cy, z)), PEARL)
    w.put(*((x, cy, z + 1) if along else (x + 1, cy, z)), 'yellow_concrete')


def bird(w, x, y, z, colour, wing, along=1):
    """A small bird on a perch, its feet at y, facing {along} on the z axis."""
    w.put(x, y, z, colour)
    w.put(x, y, z - along, wing)
    w.put(x, y + 1, z, colour)
    w.put(x, y + 1, z + along, 'orange_concrete')
    w.put(x, y - 1, z - 2 * along, wing)


def guard(w, block, rail):
    """A rail wherever a walk reaches out past the island's ground, so that no edge is left open over the sky."""
    floor = stands(w)
    for x, h, z in walk(floor, (0, 1.0, -D)):
        if (x, z) in w.ground:
            continue
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                n, y = (x + dx, z + dz), math.ceil(h)
                if any(h - 3 <= s <= h + 1.05 for s in floor.get(n, ())) or any((n[0], y + k, n[1]) in w for k in (0, 1)) or n in w.ground:
                    continue
                w.setdefault((n[0], y - 1, n[1]), block)
                w.put(n[0], y, n[1], rail)


def cherry(w, x, z, h=5, r=3, log='cherry_log', leaf='cherry_leaves'):
    y = w.ground.get((x, z))
    if y is None or w.near[(x, z)] < r:
        return
    w.column(x, z, y + 1, y + h, log)
    w.ball(x, y + h + 1, z, r, max(2, r - 1), leaf, holes=0.08)
    w.ball(x + 1, y + h - 1, z + 1, r - 1, 1.4, leaf, holes=0.1)


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: pastel awnings, balloons on strings, a pair of wings on a plinth, and the way home behind them."""
    w = Cloud(1601, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]], shape=lobes(19.5, 6, 0.07, 30), ragged=0.14,
              relief=lambda x, z, k: 2.2 * k * noise(x, z, 5, 6), depth=12,
              skin=lambda x, y, z: 'light_blue_wool' if abs(noise(x, z, 21, 7) - 0.5) < 0.045 else grain(CLOUD, x, y, z))
    w.billows(9)
    w.scatter(STEPS, 24, within=19)
    pad(w, -13, -7, -12, -6, ['birch_planks'])
    canopy(w, -10, -9, 4, 3, 'light_blue_wool', 'white_wool', pole='birch_fence')
    pad(w, 7, 13, -12, -6, ['cherry_planks'])
    canopy(w, 10, -9, 5, 3, 'white_wool', 'pink_wool', pole='cherry_fence')
    for x, z, wool in ((-12, 7, 'yellow_wool'), (-11, 14, 'light_blue_wool')):    # two sleeping tents
        pad(w, x - 3, x + 3, z - 3, z + 3, ['white_wool', 'light_gray_wool'])
        for dx in range(-2, 3):
            for k, half in enumerate((2, 1, 0)):
                w.put(x + dx, 1 + k, z - half, wool if dx % 2 else 'white_wool')
                w.put(x + dx, 1 + k, z + half, wool if dx % 2 else 'white_wool')
    pad(w, 8, 14, 7, 13, ['smooth_quartz', 'polished_diorite'], height=12)
    w.round(11, 10, 1, 2.2, QUARTZ)                                          # the wings
    w.round(11, 10, 2, 1.2, SMOOTH)
    w.column(11, 10, 3, 6, 'quartz_pillar')
    w.put(11, 7, 10, PEARL)
    for s in (-1, 1):
        for k, (lift, long) in enumerate(((0, 2), (1, 4), (2, 5), (4, 5))):
            for u in range(1, long + 1):
                w.put(11 + s * u, 4 + lift + round(u * 0.8), 10, 'light_blue_wool' if u == long else WHITE if k % 2 else 'white_wool')
    for x, z, h, b in ((-4, -12, 9, 'red_wool'), (-5, -11, 11, 'yellow_wool'), (-4, -10, 8, 'light_blue_wool')):    # balloons on strings
        if w.spare(x, z, 1):
            w.column(x, z, w.ground[(x, z)] + 1, h, 'white_stained_glass_pane')
            w.ball(x, h + 2, z, 1.5, 1.9, b)
    for x, z in ((-3, -3), (4, -3), (-4, 8), (4, 8)):
        lamp(w, x, z)
    w.pave(['polished_diorite', 'smooth_quartz', 'polished_diorite'])
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, QUARTZ if z > 9 and (abs(x) == 2 or z == 10) else 'light_blue_concrete' if z > 9 else 'polished_diorite')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two quartz posts at the south end
        w.column(x, 14, 1, 4, 'quartz_pillar')
        w.put(x, 5, 14, PEARL)
        w.put(x, 6, 14, QUARTZ)
        w.put(x, 4, 15, 'light_blue_wall_banner[facing=south]')
        w.put(x, 4, 13, 'light_blue_wall_banner[facing=north]')
    for x in range(-4, 5):
        w.put(x, 7, 14, 'quartz_slab[type=bottom]' if abs(x) == 4 else QUARTZ if x % 2 else SMOOTH)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def cloud_temple():
    """Terraces of cloud with a quartz stair on every side, and on top a round open temple under a dome of blue glass."""
    w = Cloud(1602, paths=[[(D * dx, D * dz), (12 * dx, 12 * dz)] for dx, dz in SIDES.values()], shape=lobes(20.5, 8, 0.07, 22), ragged=0.12, depth=17,
              skin=['diorite', 'white_wool', 'snow_block', 'white_wool'])
    w.billows(10, r=(2.0, 3.4))
    for x in range(-16, 17):                                                 # two terraces of cloud, their edges swelling
        for z in range(-16, 17):
            d, a = math.hypot(x, z), math.atan2(z, x)
            edge = 0.7 * math.cos(11 * a) + (noise(x, z, 6, 3) - 0.5)
            for y in range(1, 7):
                full = (13.6 if y < 4 else 11.4) + edge * 0.7 - (0.7 if y in (3, 6) else 0)
                if d <= full:
                    w.put(x, y, z, ramp(['light_gray_wool', 'white_wool', 'snow_block'], ((y - 1) % 3) / 2, x, y, z, 0.5))
                elif d <= 15:
                    w.clear(x, y, z)
    for x in range(-11, 12):                                                 # the floor: a compass of eight points
        for z in range(-11, 12):
            d, a = math.hypot(x, z), math.degrees(math.atan2(z, x)) % 45
            if d <= 10.8:
                point = d <= 7.6 - 5.2 * min(a, 45 - a) / 22.5
                w.put(x, 6, z, PEARL if d < 0.5 else 'light_blue_concrete' if point else 'light_blue_wool' if 7.6 < d <= 8.4 else QUARTZ if d > 8.4 else
                      'polished_diorite' if (x + z) % 2 else SMOOTH)
    for facing, (dx, dz) in {'south': (0, -1), 'north': (0, 1), 'east': (-1, 0), 'west': (1, 0)}.items():    # a stair on each side
        for r in range(9, 15):
            y = 15 - r
            for k in range(-3, 4):
                x, z = (k, dz * r) if dz else (dx * r, k)
                for b in range(1, y):
                    w.put(x, b, z, QUARTZ)
                w.put(x, y, z, QUARTZ if abs(k) == 3 else f'quartz_stairs[facing={facing}]' if abs(k) == 2 else f'smooth_quartz_stairs[facing={facing}]')
                w.carve(x, x, y + 1, y + 5, z, z)
            for k in (-3, 3):
                x, z = (k, dz * r) if dz else (dx * r, k)
                if r in (9, 14):
                    w.put(x, y + 1, z, 'chiseled_quartz_block')
                    w.put(x, y + 2, z, PEARL)
    for q in range(4):                                                       # twelve columns
        for off in (22, 45, 68):
            a = math.radians(90 * q + off)
            x, z = round(10 * math.cos(a)), round(10 * math.sin(a))
            w.column(x, z, 7, 16, 'quartz_pillar')
            w.put(x, 7, z, 'chiseled_quartz_block')
            w.put(x, 16, z, 'chiseled_quartz_block')
            for facing, (dx, dz) in SIDES.items():
                w.setdefault((x + dx, 16, z + dz), 'quartz_stairs[facing=%s,half=top]' % {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}[facing])
    w.round(0, 0, 17, 11.0, QUARTZ, inner=8.8)
    w.round(0, 0, 18, 11.0, lambda x, y, z: 'light_blue_concrete' if int((math.degrees(math.atan2(z, x)) + 360) // 7.5) % 2 else WHITE, inner=8.8)
    w.round(0, 0, 19, 11.8, 'smooth_quartz_slab[type=bottom]', inner=9.4)
    for k in range(0, 10):                                                   # the dome: quartz ribs, glass between, open at the crown
        rr = 9.6 * math.sqrt(max(0.0, 1 - (k / 10.2) ** 2))
        w.round(0, 0, 19 + k, rr, lambda x, y, z: SMOOTH if min((math.degrees(math.atan2(z, x)) + 360) % 30, 30 - (math.degrees(math.atan2(z, x)) + 360) % 30) < 70 / max(rr, 1) * 0.55 or
                k in (0, 9) else 'light_blue_stained_glass' if (k + x) % 3 else 'white_stained_glass', inner=max(1.2, rr - (1.2 if k < 7 else 2.2)))
    w.round(0, 0, 29, 2.4, QUARTZ, inner=1.2)
    for a in range(0, 360, 60):
        w.put(round(2.4 * math.cos(math.radians(a))), 30, round(2.4 * math.sin(math.radians(a))), 'end_rod')
    w.line((-2, 28, 0), (2, 28, 0), SMOOTH)
    w.column(0, 0, 24, 27, 'chain')                                          # a pearl of light hung in the middle
    w.ball(0, 22, 0, 1.6, 1.6, PEARL)
    for dx, dz, facing in ((0, -1, 'north'), (0, 1, 'south'), (-1, 0, 'west'), (1, 0, 'east')):
        for k in (-2, 0, 2):
            x, z = (k, dz * 11) if dz else (dx * 11, k)
            if (x, 17, z) in w:
                w.put(x + dx, 17, z + dz, f'{"light_blue" if k else "white"}_wall_banner[facing={facing}]')
    for x, y, z, r in ((17, 13, 16, 3.4), (-18, 9, 15, 2.8), (-16, 17, -17, 3.8), (18, 7, -16, 2.6)):    # small clouds standing by
        w.puff(x, y, z, r, squash=0.6, adrift=True)
        w.puff(x + 2, y - 1, z - 2, r * 0.7, squash=0.6, adrift=True)
        w.put(x, y + round(r * 0.6) + 1, z, SEA)
    w.pave(['polished_diorite', 'smooth_quartz'], loose=0.15)
    w.pois = [(0, 7, 0)]
    keep_clear(w)
    return w


def kite_field():
    """A green meadow on a cloud, kites straining at their strings, and over it all a dragon kite as long as the island."""
    w = Cloud(1603, paths=roads(1603), shape=lambda x, z: (abs(x) + abs(z)) / 25.5, ragged=0.22, depth=12, relief=lambda x, z, k: 2.4 * k * noise(x, z, 7, 7),
              skin=lambda x, y, z: 'white_wool' if (abs(x) + abs(z)) / 25.5 + (noise(x, z, 3, 4) - 0.5) * 0.4 > 0.86 else 'moss_block' if noise(x, z, 8, 5) > 0.62 else 'grass_block')
    w.scatter(MEADOW, 210, within=20, on={'grass_block', 'moss_block'})
    w.billows(6, r=(1.6, 2.6))
    for x0, z0, b in ((5, 6, 'red_wool'), (-9, -7, 'light_blue_wool')):      # picnic blankets
        for x in range(x0, x0 + 5):
            for z in range(z0, z0 + 4):
                if w.spare(x, z, 0):
                    y = w.ground[(x, z)]
                    w.put(x, y, z, b if (x + z) % 2 else 'white_wool')
                    w.clear(x, y + 1, z)
        w.put(x0 + 2, w.ground[(x0 + 2, z0 + 1)] + 1, z0 + 1, 'birch_slab[type=top]')
    for x, y, z, a, c, along, peg in ((-9, 13, -10, 4, ('red_wool', 'yellow_wool', 'orange_wool', 'red_wool'), True, (-7, -5)),
                                      (11, 16, -8, 5, ('light_blue_wool', 'blue_wool', 'cyan_wool', 'light_blue_wool'), False, (7, -5)),
                                      (9, 12, 11, 3, ('lime_wool', 'yellow_wool', 'green_wool', 'lime_wool'), True, (5, 13)),
                                      (-10, 11, 9, 3, ('pink_wool', 'purple_wool', 'magenta_wool', 'pink_wool'), False, (-7, 6))):
        hx, hy, hz = kite(w, x, y, z, a, c, tail=a + 2, along=along)
        if w.spare(*peg):
            tether(w, hx, hy, hz, *peg)
    for s in range(0, 78):                                                   # the dragon kite, a string of discs
        t = s / 77
        x, y, z = -20 + 38 * t, 21 + 3 * math.sin(t * 9) + 5 * t, 6 * math.sin(t * 7.5)
        r = 1.7 - 1.1 * (1 - t) if t < 0.93 else 2.5
        b = ('red_wool', 'orange_wool', 'yellow_wool', 'orange_wool')[s // 3 % 4]
        w.ball(round(x), round(y), round(z), max(0.8, r), max(0.8, r), b)
        if s % 9 == 4:
            w.put(round(x), round(y + r) + 1, round(z), 'lime_wool')
            for e in (-1, 1):
                w.put(round(x), round(y), round(z) + e * (round(r) + 1), 'yellow_wool')
    hx, hy, hz = 18, round(26 + 3 * math.sin(9)), round(6 * math.sin(7.5))   # its head
    for e in (-1, 1):
        w.put(hx + 2, hy + 1, hz + e, 'white_wool')
        w.line((hx, hy + 2, hz + e), (hx - 2, hy + 5, hz + 2 * e), 'yellow_wool')
        w.line((hx + 2, hy - 1, hz + e), (hx + 4, hy - 3, hz + 3 * e), 'lime_wool')
    w.fill(hx + 2, hx + 3, hy - 1, hy, hz - 1, hz + 1, 'red_wool')
    tether(w, 1, 20, 4, 3, 5) if w.spare(3, 5) else None
    for x, z in ((-3, -9), (9, 3), (-9, 3), (3, 12)):
        lamp(w, x, z)
    w.pave(['birch_planks', 'polished_diorite', 'birch_planks'], loose=0.1)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def windsock_hill():
    """A hill wound like a seashell: one long ramp climbs round and round it to a mast and a windsock the size of a house."""
    pitch, wide, rim, top = 5, 3.1, 12.2, 12                                 # the ramp gains {pitch} on every turn and closes in by {wide}

    def relief(x, z, k):
        r, a = math.hypot(x, z), (math.degrees(math.atan2(z, x)) - 100) % 360 / 360
        n = math.floor((rim - r) / wide - a)
        return min(top, pitch * (n + a)) if n >= 0 else 0

    ring = [(round(14 * math.cos(math.radians(a))), round(14 * math.sin(math.radians(a)))) for a in range(0, 361, 18)]

    def skin(x, y, z):
        lip = y > 1 and any(relief(x + dx, z + dz, 1) < y - 2 for dx, dz in SIDES.values())
        return 'light_blue_concrete' if lip else 'white_concrete' if y > 0 and dice(x, y, z) < 0.7 else grain(['snow_block', 'white_wool', 'white_wool', 'diorite'], x, y, z)

    w = Cloud(1604, paths=[ring] + [[(D * dx, D * dz), (14 * dx, 14 * dz)] for dx, dz in SIDES.values()], shape=lobes(20, 5, 0.06, 18), relief=relief, skin=skin, depth=12,
              ragged=0.14)
    for (x, z), h in w.ground.items():                                       # the hill's flank, banded; a rail at the ramp's edge
        for y in range(1, h):
            w.put(x, y, z, 'light_blue_wool' if y % 5 == 0 else ramp(['light_gray_wool', 'diorite', 'white_wool', 'snow_block'], (y % 5) / 4, x, y, z))
        if h > 2 and any(w.ground.get((x + dx, z + dz), 0) < h - 2 for dx, dz in SIDES.values()):
            a = int(math.degrees(math.atan2(z, x)) + 360) % 40
            w.put(x, h + 1, z, 'birch_fence')
            if a < 6:
                w.put(x, h + 2, z, 'lantern')
    w.round(0, 0, top, 2.4, ['birch_planks', 'cherry_planks'])
    w.column(0, 0, top + 1, top + 13, 'stripped_birch_log')
    for k in (4, 8):
        w.put(0, top + k, 0, 'cherry_log')
    w.put(0, top + 14, 0, PEARL)
    w.put(0, top + 15, 0, 'end_rod')
    sock(w, 0, top + 11, 0, 13, 3.1)
    for x, z, turn, c in ((15, 11, (1, 0), 'red_wool'), (-15, -9, (1, 0), 'yellow_wool'), (-12, 14, (1, 0), 'light_blue_wool'), (9, -16, (1, 0), 'pink_wool')):    # its young
        if w.spare(x, z, 0.8):
            w.column(x, z, 1, 6, 'birch_fence')
            sock(w, x, 6, z, 5, 1.0, (c, 'white_wool'), turn)
    w.billows(7, r=(1.6, 2.6))
    w.scatter(STEPS, 18, within=20, on={'white_wool', 'snow_block', 'light_gray_wool'})
    w.pave(['polished_diorite', 'smooth_quartz', 'polished_diorite'])
    w.pois = [(1, top + 1, 1), (0, 1, 14)]
    keep_clear(w)
    return w


def balloon_dock():
    """A pier of birch climbs out over a bay in the cloud, to a hot-air balloon you can step aboard."""
    w = Cloud(1605, paths=[[(0, -D), (-3, -8), (0, 0)], [(D, 0), (8, 3), (0, 0)], [(0, D), (3, 9), (0, 0)], [(-D, 0), (-9, -2), (0, 0)]], depth=13, ragged=0.12,
              shape=lambda x, z: max(math.hypot(x, z) / 20.5, 2 - math.hypot(x - 15, z + 15) / 10.5), relief=lambda x, z, k: 1.8 * k * noise(x, z, 6, 6),
              skin=['calcite', 'white_wool', 'snow_block', 'white_wool', 'white_wool', 'diorite'])
    w.scatter(STEPS, 30, within=20)
    w.billows(8, r=(1.8, 3.0))
    bx, bz, floor = 14, -14, 5
    envelope(w, bx, 23, bz, 8, ['red_wool', 'white_wool', 'yellow_wool', 'white_wool', 'light_blue_wool', 'white_wool'])
    w.fill(bx - 2, bx + 2, floor, floor, bz - 2, bz + 2, 'birch_planks')     # the basket
    w.fill(bx - 1, bx + 1, floor - 1, floor - 1, bz - 1, bz + 1, 'stripped_birch_wood')
    for x in range(bx - 3, bx + 4):
        for z in range(bz - 3, bz + 4):
            if max(abs(x - bx), abs(z - bz)) == 3 and not (abs(x - bx) == 3 and abs(z - bz) == 3):
                w.put(x, floor, z, 'stripped_birch_wood')
                if x - bx > -2 and bz - z > -2:                              # left open on the pier's side
                    w.put(x, floor + 1, z, 'hay_block' if (x + z) % 2 else 'stripped_birch_wood')
                    w.put(x, floor + 2, z, 'birch_fence')
    for sx in (-2, 2):
        for sz in (-2, 2):
            w.column(bx + sx, bz + sz, floor + 1, 12, 'birch_fence')
    w.fill(bx - 2, bx + 2, 11, 11, bz, bz, 'waxed_cut_copper')
    w.put(bx, 12, bz, 'shroomlight')
    w.put(bx, 10, bz, 'lantern')
    for dx, dz, b in ((3, 0, 'red_wool'), (0, -3, 'yellow_wool')):           # sandbags
        w.put(bx + dx, floor - 1, bz + dz, b)
        w.put(bx + dx, floor - 2, bz + dz, 'white_wool')
    steps = [(2, -2), (3, -2), (3, -3), (4, -3), (4, -4), (5, -4), (5, -5), (6, -5), (6, -6), (7, -6), (7, -7), (8, -7), (8, -8), (9, -8), (9, -9), (10, -9), (10, -10),
             (11, -10), (11, -11), (12, -11), (12, -12)]                     # the pier, up and out to it
    for i, (x, z) in enumerate(steps):
        s = min(floor + 1, 1 + i * 0.5)
        for a, b in ((x, z), (x + 1, z), (x, z + 1), (x + 1, z + 1)):
            if max(abs(a - bx), abs(b - bz)) > 2:
                w.deck(a, b, s, 'birch')
    for i, (x, z) in enumerate(steps[3:17], 3):
        s = min(floor + 1, 1 + i * 0.5)
        for a, b in ((x - 1, z), (x, z - 1), (x + 2, z), (x + 1, z + 2), (x + 2, z + 1), (x, z + 2)):
            if not any((a, k, b) in w and 'slab' in w[(a, k, b)] for k in range(0, 7)) and max(abs(a - bx), abs(b - bz)) > 3:
                w.put(a, math.ceil(s) - 1, b, 'birch_planks')
                w.put(a, math.ceil(s), b, 'birch_fence')
                if i % 5 == 0:
                    w.put(a, math.ceil(s) + 1, b, 'lantern')
    for x, z in ((5, -9), (9, -4)):                                          # mooring lines
        if (x, z) in w.ground:
            w.column(x, z, w.ground[(x, z)] + 1, w.ground[(x, z)] + 2, 'cherry_log')
            ex, ez = (bx - 2, bz + 1) if x == 5 else (bx - 1, bz + 2)        # to the basket's floor, under the pier
            for k in range(1, 8):
                w.setdefault((round(x + (ex - x) * k / 8), 3 + k // 5, round(z + (ez - z) * k / 8)), 'white_stained_glass_pane')
    for x, z in list(w.ground):                                              # another envelope, laid out to dry
        d, a = math.hypot((x + 10) / 1.25, z - 10), math.degrees(math.atan2(z - 10, x + 10)) + 360
        if d <= 6 and w.spare(x, z, 1):
            h = max(1, round(2.2 - d * 0.3 + noise(x, z, 5, 3)))
            w.column(x, z, w.ground[(x, z)] + 1, w.ground[(x, z)] + h, ('lime_wool', 'white_wool', 'orange_wool', 'white_wool')[int(a // 22.5) % 4])
    pad(w, 7, 13, 7, 12, ['birch_planks'])                                   # the ticket hut and a flock of small balloons
    canopy(w, 10, 10, 5, 2, 'red_wool', 'white_wool', pole='birch_fence')
    w.fill(9, 11, 1, 1, 12, 12, 'stripped_birch_wood')
    for x, z, h, b in ((13, 7, 9, 'yellow_wool'), (14, 8, 12, 'pink_wool'), (13, 9, 7, 'light_blue_wool')):
        w.column(x, z, 1, h, 'white_stained_glass_pane')
        w.ball(x, h + 2, z, 1.6, 2.0, b)
    for x, z in ((-4, 5), (-5, -5), (5, 6), (-12, -5)):
        lamp(w, x, z)
    w.pave(['birch_planks', 'polished_diorite', 'birch_planks'], loose=0.15)
    w.pois = [(bx, floor + 1, bz + 1), (0, 1, 0)]
    keep_clear(w)
    guard(w, 'birch_planks', 'birch_fence')
    return w


def feather_nest():
    """A nest as wide as a house with three eggs in it, and its owner's feathers standing where they fell."""
    w = Cloud(1606, paths=[[(0, -D), (-3, -9), (-4, 3)], [(D, 0), (8, 4), (-4, 3)], [(0, D), (-2, 10), (-4, 3)], [(-D, 0), (-10, 2), (-4, 3)], [(-4, 3), (1, -1), (6, -6)]],
              shape=lambda x, z: math.hypot((x - z) / 1.414 / 24, (x + z) / 1.414 / 18), ragged=0.2, depth=14, relief=lambda x, z, k: 2.0 * k * noise(x, z, 4, 6),
              skin=['calcite', 'calcite', 'white_terracotta', 'white_wool', 'diorite'])
    w.billows(6, r=(1.8, 2.8))
    w.scatter(['birch_fence'] * 2 + ['stripped_birch_log[axis=x]', 'stripped_birch_log[axis=z]', 'quartz_slab[type=bottom]'], 34, within=20)
    cx, cz = 9, -9
    twigs = ['stripped_birch_wood', 'stripped_oak_wood', 'hay_block', 'stripped_spruce_wood', 'stripped_birch_wood', 'oak_wood']
    for x in range(cx - 13, cx + 14):
        for z in range(cz - 13, cz + 14):
            d = math.hypot(x - cx, z - cz)
            if (x, z) not in w.ground or d > 11:
                continue
            w.carve(x, x, 1, 12, z, z) if d < 10 else None
            if d <= 6:                                                       # the lining
                w.put(x, 0, z, grain(['hay_block', 'white_wool', 'hay_block', 'pink_wool'], x, 0, z, 3, 2))
            around = (math.degrees(math.atan2(z - cz, x - cx)) + 360) / 17
            for y in range(0, 7):
                wall = math.hypot((d - 7.8 - y * 0.15) / 2.2, (y - 1.4) / 4.4) + (dice(x, y, z, 8) - 0.5) * 0.3
                if wall <= 1 and not (x - cx < 2 and z - cz > -2 and abs((x - cx) + (z - cz)) < 3):
                    w.put(x, y, z, twigs[int(dice(int(around + y * 0.4), y, round(d), 11) * len(twigs))])   # laid along the wall
            if 8.5 < d < 10.6 and dice(x, 7, z, 2) < 0.12 and w.near[(x, z)] > 2:
                w.line((x, 2, z), (x + round((x - cx) * 0.3), 5, z + round((z - cz) * 0.3)), 'birch_fence')
    for ex, ez, r, a, b in ((11, -12, 2.4, 'light_blue_wool', 'light_blue_terracotta'), (13, -8, 2.1, 'white_wool', 'pink_wool'), (8, -13, 1.9, 'yellow_wool', 'white_wool')):
        for y in range(0, 8):                                                # the eggs, narrow end up
            rr = r * math.sqrt(max(0.0, 1 - ((y - r) / (r if y < r else r * 1.45)) ** 2))
            if rr > 0.3 or y == 0:
                w.round(ex, ez, y + 1, max(0.9, rr), lambda x, yy, z: b if dice(x, yy, z, 12) < 0.2 else a)
    feather(w, -13, -8, 19, ('light_blue_wool', 'blue_wool'), (0, 5), 3.4)
    feather(w, -10, 12, 14, ('white_wool', 'light_gray_wool'), (5, 0), 2.8)
    feather(w, 13, 11, 16, ('pink_wool', 'red_wool'), (-5, 0), 3.0)
    feather(w, 4, 14, 9, ('yellow_wool', 'orange_wool'), (0, -3), 2.2)
    feather(w, -7, -14, 10, ('white_wool', 'light_blue_wool'), (3, 0), 2.2)
    for x, z in ((-7, 6), (2, 4), (-6, -3), (12, 5)):
        lamp(w, x, z, foot='calcite')
    w.put(6, 1, -11, PEARL)
    w.put(12, 1, -5, PEARL)
    w.pave(['polished_diorite', 'birch_planks', 'polished_diorite'], loose=0.2)
    for x, z in w.road:                                                      # the way in through the nest's side
        if math.hypot(x - cx, z - cz) < 10:
            w.put(x, 0, z, 'hay_block')
    w.pois = [(7, 1, -7), (-4, 1, 3)]
    keep_clear(w)
    return w


def bird_houses():
    """A cloud pink with evening, bird houses on poles above the cherry trees, the largest with a stair and room for a person inside."""
    w = Cloud(1607, shade=DUSK, paths=roads(1607), shape=lobes(20.5, 4, 0.14, 45), ragged=0.14, depth=14, relief=lambda x, z, k: 2.2 * k * noise(x, z, 3, 6),
              skin=['pink_wool', 'pink_concrete', 'white_wool', 'pink_wool', 'pink_wool'])
    w.billows(6, r=(1.8, 2.8))
    w.scatter(STEPS[:3], 24, within=20)

    def house(x, z, up, half, wall, roof, trim, face, pole='birch_log'):
        """A house whose floor is at y = up, its round door towards {face}."""
        y0 = w.ground[(x, z)]
        for y in range(y0 + 1, up):
            w.round(x, z, y, 0.6 if half > 2 else 0, pole)
        w.fill(x - half, x + half, up, up, z - half, z + half, trim)
        tall = half * 2 + 1
        dx, dz = SIDES[face]
        for y in range(1, tall + half + 2):
            slope = max(0, y - tall)
            for u in range(-half, half + 1):
                for v in range(-half, half + 1):
                    a, b = (u, v) if dz else (v, u)                          # u runs across the front, v front to back
                    if abs(u) > half - slope or slope == 0 and max(abs(u), abs(v)) < half or slope and abs(u) < half - slope and abs(v) < half:
                        continue
                    front = v == half * (dz + dx)
                    hole = front and math.hypot(u, y - half - 0.2) < half * 0.62
                    if not hole:
                        w.put(x + a, up + y, z + b, wall[0] if (y % 3 or slope) else wall[1])
        for k in range(half + 2):                                            # the roof, two slopes with a lip
            for v in range(-half - 1, half + 2):
                for s in (-1, 1):
                    u = s * (half + 1 - k)
                    a, b = (u, v) if dz else (v, u)
                    w.put(x + a, up + tall + k, z + b, roof[(v + half) // 2 % 2])
        for k in range(1, 3):                                                # the perch
            w.put(x + dx * (half + k), up + 1, z + dz * (half + k), 'stripped_cherry_wood') if half < 3 else None
        w.put(x, up + tall, z, 'lantern' if (x, up + tall + 1, z) in w else PEARL)

    house(11, -11, 9, 3, ('birch_planks', 'stripped_birch_wood'), ('light_blue_wool', 'white_wool'), 'cherry_planks', 'south')
    wind(w, 11, -11, 1.4, 3.6, 150, 300, 1, 9.0, 'cherry')
    for x in range(8, 15):                                                   # a porch, joined to the top of the stair
        for z in (-7, -6):
            w.deck(x, z, 10, 'cherry')
        w.put(x, 9, -5, 'cherry_slab[type=top]')
        w.put(x, 10, -5, 'cherry_fence')
    house(-11, -11, 12, 2, ('cherry_planks', 'stripped_cherry_wood'), ('red_wool', 'pink_wool'), 'birch_planks', 'east')
    house(-12, 10, 8, 2, ('birch_planks', 'birch_wood'), ('yellow_wool', 'orange_wool'), 'cherry_planks', 'north')
    house(11, 11, 15, 2, ('white_concrete', 'birch_planks'), ('lime_wool', 'green_wool'), 'birch_planks', 'west')
    house(6, 15, 6, 1, ('birch_planks', 'cherry_planks'), ('purple_wool', 'magenta_wool'), 'birch_planks', 'west', 'birch_fence')
    house(-6, -15, 7, 1, ('cherry_planks', 'birch_planks'), ('light_blue_wool', 'blue_wool'), 'cherry_planks', 'south', 'birch_fence')
    for x, z in ((-15, -6), (-8, 14), (15, 6), (-15, 5), (6, 8), (-7, -8), (15, 14)):
        if (x, z) in w.ground:
            cherry(w, x, z, h=4 + (x * z) % 3)
    for x, z in ((4, 3), (-4, -4), (-4, 4), (4, -13)):
        lamp(w, x, z, pole='cherry_fence')
    w.pave(['cherry_planks', 'pink_terracotta', 'cherry_planks', 'white_terracotta'], loose=0.2)
    w.pois = [(0, 1, 0), (11, 10, -7)]
    keep_clear(w)
    return w


def cloud_bank():
    """A heap of thunderheads grown right over the crossing: the roads go in as tunnels and meet under a skylight."""
    w = Cloud(1608, paths=roads(1608), shape=discs((0, 0, 15), (-10, -10, 10), (10, -8, 9.5), (9, 11, 9), (-11, 9, 8.5), (0, -14, 6), (15, 3, 6)), ragged=0.2, depth=17,
              relief=lambda x, z, k: 1.6 * k * noise(x, z, 5, 5), skin=['snow_block', 'white_wool', 'white_wool', 'white_concrete'])
    heaps = ((-9, 2, -9, 7.4), (-6, 8, -10, 5.6), (-10, 9, -6, 5.0), (-8, 14, -9, 4.4), (-7, 19, -8, 2.8), (0, 5, 0, 8.0), (3, 9, 2, 5.4), (-2, 11, -3, 5.0), (10, 2, -9, 5.6),
             (11, 7, -10, 3.8), (9, 2, 10, 5.4), (12, 6, 11, 3.4), (-10, 2, 9, 5.0), (-8, 6, 8, 3.2))
    for x, y, z, r in heaps:
        w.puff(x, y, z, r, squash=0.85)
    for x in range(-12, 13):                                                 # the chamber at the crossing, and the tunnels
        for z in range(-12, 13):
            d = math.hypot(x, z)
            for y in range(1, 8):
                if math.hypot(d / 6.2, (y - 1) / 5.6) <= 1 or w.near[(x, z)] <= 1.6 and y <= 4 - (w.near[(x, z)] > 1):
                    w.clear(x, y, z)
            if d <= 6.2 and (x, z) in w.ground:
                w.put(x, 0, z, 'light_blue_concrete' if int(d + 0.5) % 3 == 0 else SMOOTH if (x + z) % 2 else 'white_concrete')
    for x in range(-3, 4):                                                   # the skylight
        for z in range(-3, 4):
            if math.hypot(x, z) <= 2.4:
                for y in range(5, 18):
                    if (x, y, z) in w:
                        w.clear(x, y, z)
                w.put(x, 7, z, 'light_blue_stained_glass' if (x + z) % 2 else 'white_stained_glass')
    for a in range(0, 360, 45):
        x, z = round(5.4 * math.cos(math.radians(a + 22))), round(5.4 * math.sin(math.radians(a + 22)))
        if (x, 4, z) in w or (x, 3, z) in w:
            w.put(x, 4 if (x, 4, z) in w else 3, z, PEARL)
    for x, y, z, r in ((-19, 14, 6, 2.8), (16, 14, 1, 3.4), (4, 20, 15, 3.0), (-15, 22, -16, 2.6), (18, 8, 18, 2.2)):    # wisps
        w.puff(x, y, z, r, squash=0.5, adrift=True)
        w.puff(x - 2, y, z + 2, r * 0.7, squash=0.5, adrift=True)
    w.billows(6, r=(1.6, 2.8))
    w.scatter(STEPS[:2], 16, within=20)
    for x, z in ((4, -13), (-13, 4), (13, 5), (-4, 13)):
        lamp(w, x, z)
    w.pave(['light_blue_concrete', 'polished_diorite', 'smooth_quartz'], loose=0.1)
    w.pois = [(0, 1, 0), (3, 1, 2)]
    keep_clear(w)
    return w


def airship():
    """An airship at its mooring, a striped hull of canvas longer than most houses, with a stair up to the gondola's deck."""
    w = Cloud(1609, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=lambda x, z: min(box(21, 14, 4)(x, z), math.hypot(x, z) / 16.5), ragged=0.12, depth=13,
              skin=lambda x, y, z: 'light_gray_concrete' if (x + z) % 7 == 0 and abs(z) < 12 else grain(['diorite', 'white_wool', 'white_concrete', 'white_wool'], x, y, z))
    w.scatter(STEPS, 22, within=19)
    w.billows(6, r=(1.6, 2.6))
    cy, cz = 20, -7
    for x in range(-17, 18):                                                 # the envelope, a shell
        for y in range(-7, 8):
            for z in range(-7, 8):
                t = (x / 16.6) ** 2 if x < 0 else (abs(x) / 17.2) ** 2.6     # blunt at the bow, drawn out astern
                rr = 6.0 * math.sqrt(max(0.0, 1 - t))
                d = math.hypot(y, z)
                if rr - 1.3 < d <= rr + 0.2 and rr > 0.6 or rr <= 2.2 and d <= rr:
                    a = int((math.degrees(math.atan2(z, y)) + 360) // 30) % 2
                    w.put(-x, cy + y, cz + z, 'red_wool' if abs(x + 15) < 1.5 else 'light_blue_wool' if abs(x) % 8 == 0 else 'white_wool' if a else 'yellow_wool')
    for k in range(5):                                                       # the fins, astern
        for u in range(0, 5 - k // 2):
            for q in ((0, 4 + k), (0, -4 - k), (4 + k, 0), (-4 - k, 0)):
                w.put(-13 - u + k // 2, cy + q[0], cz + q[1], 'red_wool' if k > 2 else 'white_wool')
    for x in range(-8, 9):                                                   # the gondola, a hull of cherry and birch
        for z in range(-3, 4):
            half = 2.9 if abs(x) < 5 else 2.9 - (abs(x) - 4) * 0.7
            if abs(z) <= half:
                w.put(x, 7, cz + z, 'birch_planks')
                w.put(x, 6, cz + z, 'cherry_planks')
                if abs(z) <= half - 1:
                    w.put(x, 5, cz + z, 'cherry_wood')
                if abs(z) > half - 1 or abs(x) == 8:
                    w.put(x, 8, cz + z, 'cherry_planks' if (x + z) % 4 else 'stripped_birch_wood')
                    w.put(x, 9, cz + z, 'birch_fence' if x % 3 else 'lantern')
    for x in (-6, 0, 6):                                                     # stays up to the envelope
        for z in (-2, 2):
            y = 9
            while (x, y, cz + z) not in w or w[(x, y, cz + z)].endswith(('_fence', 'lantern')):
                w.put(x, y, cz + z, 'chain' if y > 9 else 'cherry_fence')
                y += 1
    w.fill(4, 6, 8, 10, cz - 1, cz + 1, 'birch_planks')                      # the wheelhouse
    w.carve(4, 5, 8, 9, cz, cz)
    for z in (cz - 1, cz + 1):
        w.put(5, 9, z, 'light_blue_stained_glass')
    w.put(6, 9, cz, 'light_blue_stained_glass')
    w.put(5, 10, cz, PEARL)
    for z in (cz - 4, cz + 4):                                               # two airscrews
        w.line((-7, 7, cz), (-7, 7, z), 'cherry_log')
        for k in range(-3, 4):
            w.put(-8, 7 + k, z, 'stripped_birch_wood' if k else 'iron_block')
            w.put(-8, 7, z + k, 'stripped_birch_wood' if k else 'iron_block') if abs(z + k - cz) > 3 else None
    climb(w, line(-14, -2, 0, -2), 1, 'birch', 0.5, (0, -1))                 # the stair up, and the gangway
    for x in range(-13, 1, 3):
        s = 1 + (x + 14) * 0.5
        for y in range(1, math.ceil(s) - 1):
            w.setdefault((x, y, -2), 'birch_fence')
    for x in (0, 1):
        for z in (-2, -3, -4):
            w.deck(x, z, 8, 'birch')
        w.carve(x, x, 8, 10, cz + 3, cz + 2)
        w.carve(x, x, 8, 10, -5, -4)
    for x in range(-6, 3):
        y = math.ceil(1 + (min(x, 0) + 14) * 0.5)
        w.put(x, y - 1, -1, 'birch_planks')
        w.put(x, y, -1, 'birch_fence')
    w.put(2, 7, -2, 'birch_planks')
    w.put(2, 8, -2, 'birch_fence')
    w.put(2, 7, -3, 'birch_planks')
    w.put(2, 8, -3, 'lantern')
    for x, z in ((12, -7), (-15, -8)):                                       # anchors
        if (x, z) in w.ground:
            w.column(x, z, 2, 15, 'chain')
            w.put(x, 1, z, 'iron_block')
            for dx, dz in SIDES.values():
                w.put(x + dx, 1, z + dz, 'polished_andesite')
    for x in range(4, 15):                                                   # a landing cross, painted on the cloud
        for z in range(4, 13):
            if (x, z) in w.ground and w.spare(x, z, 1):
                d = math.hypot(x - 9, z - 8)
                w.put(x, 0, z, 'yellow_concrete' if abs(d - 4) < 0.5 else 'red_concrete' if (x == 9 or z == 8) and d < 3 else 'white_concrete' if d < 4 else w[(x, 0, z)])
                w.clear(x, 1, z) if d < 4.5 else None
    for x, z, h in ((-9, 7, 2), (-10, 7, 1), (-9, 8, 1), (-12, 9, 1)):       # freight
        w.column(x, z, 1, h, 'stripped_birch_wood' if h > 1 else 'cherry_planks')
    canopy(w, -8, 10, 5, 2, 'light_blue_wool', 'white_wool', pole='birch_fence')
    for x, z in ((4, 3), (-4, 3), (14, 3), (-14, 3), (3, 12)):
        lamp(w, x, z)
    w.pave(['polished_andesite', 'polished_diorite', 'polished_andesite'], loose=0.1)
    w.pois = [(0, 8, cz), (0, 1, 3)]
    keep_clear(w)
    return w


def wind_chimes():
    """Four bowed beams meet high over the crossing, and from them hangs a chime of quartz, copper and glass; the cloud ripples with its note."""
    def skin(x, y, z):
        d = math.hypot(x, z) + 0.6 * math.sin(3 * math.atan2(z, x))
        return ('light_blue_wool', 'white_wool', 'white_concrete', 'light_blue_concrete', 'white_wool', 'snow_block')[int(d) % 6]

    w = Cloud(1610, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=lobes(20, 4, 0.13, 45), ragged=0.06, depth=14, skin=skin)
    w.scatter(['amethyst_cluster', 'quartz_slab[type=bottom]', 'smooth_quartz_slab[type=bottom]'], 26, within=20)
    for sx in (-1, 1):
        for sz in (-1, 1):
            for k in range(0, 41):                                           # the beams
                t = k / 40 * math.pi / 2
                u, y = 13.5 * math.cos(t), 1 + 21 * math.sin(t)
                x, z = round(sx * u), round(sz * u)
                for a, b in ((0, 0), (sx, 0), (0, sz)):
                    w.put(x + a, round(y), z + b, 'cherry_log' if k % 10 else 'stripped_cherry_wood')
            w.fill(min(sx * 13, sx * 15), max(sx * 13, sx * 15), 1, 1, min(sz * 13, sz * 15), max(sz * 13, sz * 15), QUARTZ)
    w.round(0, 0, 22, 2.2, 'stripped_cherry_wood')
    w.round(0, 0, 23, 1.2, 'cherry_planks')
    w.put(0, 24, 0, PEARL)
    w.column(0, 0, 18, 21, 'chain')                                          # the ring they hang from
    w.round(0, 0, 17, 5.4, ['birch_planks', 'cherry_planks'], inner=3.6)
    w.line((-5, 17, 0), (5, 17, 0), 'cherry_wood')
    w.line((0, 17, -5), (0, 17, 5), 'cherry_wood')
    tubes = ('quartz_pillar', 'waxed_copper_block', 'light_blue_stained_glass', 'amethyst_block', 'quartz_pillar', 'waxed_oxidized_copper', 'white_stained_glass', 'iron_block')
    for i, b in enumerate(tubes):
        a = math.radians(i * 45 + 22)
        x, z = round(4.6 * math.cos(a)), round(4.6 * math.sin(a))
        w.put(x, 16, z, 'chain')
        w.put(x, 17, z, 'cherry_planks')
        w.column(x, z, 14 - (4, 7, 5, 8, 6, 8, 5, 7)[i], 15, b)
    w.column(0, 0, 11, 16, 'chain')                                          # the clapper, and its sail
    w.ball(0, 10, 0, 1.5, 1.1, 'birch_wood')
    w.put(0, 8, 0, 'chain')
    for k, half in enumerate((0, 1, 1, 0)):
        for u in range(-half, half + 1):
            w.put(u, 7 - k, 0, 'pink_wool' if (k + u) % 2 else 'light_blue_wool')
    for x, z, lengths, along in ((-9, -4, (3, 5, 4), False), (9, 5, (5, 3, 4), False), (5, -10, (4, 3, 5), True), (-5, 10, (3, 4, 5), True)):    # small chimes on arms
        w.column(x, z, 1, 9, 'birch_log')
        w.put(x, 1, z, QUARTZ)
        for k in range(-2, 3):
            a, b = (x + k, z) if along else (x, z + k)
            w.put(a, 10, b, 'cherry_planks')
            if k % 2 == 0 and k or k == 1:
                i = (k + 2) % 3
                w.put(a, 9, b, 'chain')
                w.column(a, b, 9 - lengths[i], 8, tubes[(x + z + i) % 4])
        w.put(x, 11, z, 'lantern')
    for x, z in ((3, 3), (-3, -3), (3, -14), (-3, 14), (14, -3), (-14, 3)):
        lamp(w, x, z, pole='cherry_fence', h=2)
    w.billows(6, r=(1.6, 2.6))
    w.pave(['polished_diorite', 'smooth_quartz'], loose=0)
    w.pois = [(2, 1, 2), (0, 1, 0)]
    keep_clear(w)
    return w


def sky_lighthouse():
    """A lighthouse on a horn of cloud, a blue stripe winding up it beside the stair, its beam laid across the sky."""
    w = Cloud(1611, paths=[[(0, -D), (1, -9), (0, 0)], [(D, 0), (9, 2), (0, 0)], [(0, D), (4, 10), (0, 0)], [(-D, 0), (-9, -4), (0, 0)]], depth=15, ragged=0.14,
              shape=lambda x, z: max(math.hypot(x, z) / 20.8, 2 - math.hypot(x + 14, z - 14) / 11.5), relief=lambda x, z, k: 2.4 * k * noise(x, z, 9, 6),
              skin=lambda x, y, z: 'light_blue_concrete' if 11.5 <= math.hypot(x + 14, z - 14) < 13 else 'light_blue_wool' if 14 <= math.hypot(x + 14, z - 14) < 15 else
              grain(['calcite', 'white_wool', 'diorite', 'white_wool', 'snow_block'], x, y, z))
    w.scatter(STEPS, 24, within=20)
    w.billows(6, r=(1.6, 2.8))
    cx, cz, high = 11, -11, 18
    for x in range(cx - 7, cx + 8):
        for z in range(cz - 7, cz + 8):
            if (x, z) in w.ground and math.hypot(x - cx, z - cz) <= 7:
                w.carve(x, x, 0, 6, z, z)
                w.put(x, 0, z, 'polished_diorite' if (x + z) % 2 else SMOOTH)
    for y in range(1, high):                                                 # the tower, striped like a barber's pole
        w.round(cx, cz, y, 3.3, lambda a, b, c: 'light_blue_concrete' if (math.degrees(math.atan2(c - cz, a - cx)) + 360 - b * 14) % 180 < 62 else WHITE if dice(a, b, c) < 0.75 else SMOOTH)
    wind(w, cx, cz, 3.7, 6.0, 170, 640, 1, high, 'quartz', rail='birch_fence', light='lantern')
    end = (170 + 640) % 360
    for x in range(cx - 7, cx + 8):                                          # the gallery, open where the stair comes up
        for z in range(cz - 7, cz + 8):
            d, a = math.hypot(x - cx, z - cz), (math.degrees(math.atan2(z - cz, x - cx)) - end) % 360
            if d <= 6 and not (d > 3.7 and a > 268):
                w.put(x, high - 1, z, QUARTZ if d > 5 else SMOOTH)
                w.carve(x, x, high, high + 3, z, z)
                if d > 5.1 and 14 < a < 262:
                    w.put(x, high, z, 'birch_fence')
    for y in range(high, high + 5):                                          # the lamp
        w.round(cx, cz, y, 2.3, lambda a, b, c: 'quartz_pillar' if abs(a - cx) == abs(c - cz) else 'light_blue_stained_glass' if y == high else 'white_stained_glass', inner=1.4)
        w.round(cx, cz, y, 1.0, PEARL if y > high else QUARTZ)
    for k, r in enumerate((3.4, 2.8, 2.2, 1.6, 1.0, 0.4)):
        w.round(cx, cz, high + 5 + k, r, 'light_blue_concrete' if k % 2 else 'light_blue_wool')
    w.put(cx, high + 11, cz, 'lightning_rod')
    for s in (-1, 1):                                                        # its beam
        for k in range(4, 15 if s > 0 else 24):
            x, z, r = cx - round(s * k * 0.25) if s > 0 else cx - k, cz + round(k * 0.25) if s < 0 else cz - k, 0.6 + k * 0.05
            for u in range(-2, 3):
                for v in range(-2, 3):
                    if math.hypot(u, v) <= r and -25 <= x <= 25 and -25 <= z <= 25:
                        p = (x + u, high + 3 + v, z) if s > 0 else (x, high + 3 + v, z + u)
                        w.setdefault(p, 'yellow_stained_glass' if (k + u + v) % 3 else 'white_stained_glass')
    pad(w, 8, 15, 6, 13, ['smooth_quartz', 'polished_diorite'], height=8)    # the keeper's cottage
    for x in range(9, 15):
        for z in range(7, 13):
            for y in range(1, 5):
                if x in (9, 14) or z in (7, 12):
                    w.put(x, y, z, 'stripped_birch_log' if x in (9, 14) and z in (7, 12) else 'light_blue_stained_glass' if y == 2 and (x + z) % 3 == 0 else WHITE)
            w.put(x, 0, z, 'birch_planks')
    w.carve(9, 9, 1, 2, 9, 10)
    w.put(9, 3, 9, 'birch_planks')
    w.put(9, 3, 10, 'birch_planks')
    for k in range(4):
        for x in range(8, 16):
            for z in (6 + k, 13 - k):
                w.put(x, 5 + k, z, 'blue_wool' if x % 2 else 'light_blue_wool')
        for z in range(8 + k - 1, 13 - k):
            for x in (9, 14):
                w.setdefault((x, 5 + k, z), WHITE)
    w.put(12, 4, 9, 'lantern')
    w.put(12, 5, 9, 'birch_planks')
    for x, z in ((-3, 4), (4, 4), (-9, 0), (5, -4), (-9, -8)):
        lamp(w, x, z)
    for x, z in ((-9, -13), (-13, -9)):
        cherry(w, x, z, 4, 3, 'birch_log', 'birch_leaves')
    w.pave(['polished_diorite', 'birch_planks', 'polished_diorite'], loose=0.15)
    w.pois = [(cx, high, cz + 4), (0, 1, 0)]
    keep_clear(w)
    return w


def pinwheel_meadow():
    """Pinwheels taller than trees, each in a whirl of its own colour spun out across the cloud."""
    wheels = ((-11, -10, 13, 7, ('red_wool', 'orange_wool'), True), (12, -9, 10, 5, ('light_blue_wool', 'blue_wool'), False), (10, 12, 11, 6, ('lime_wool', 'yellow_wool'), True),
              (-12, 9, 9, 5, ('pink_wool', 'purple_wool'), False), (3, -15, 6, 3, ('yellow_wool', 'orange_wool'), True), (-3, 14, 6, 3, ('cyan_wool', 'light_blue_wool'), True))

    def skin(x, y, z):
        d, i = min((math.hypot(x - a, z - b), i) for i, (a, b, *_) in enumerate(wheels))
        a, b, h, r, c, _ = wheels[i]
        turn = (math.degrees(math.atan2(z - b, x - a)) + d * 24) % 72
        return c[0] if d < r + 2 and turn < 26 else grain(['white_wool', 'snow_block', 'white_wool', 'white_concrete'], x, y, z)

    w = Cloud(1612, paths=roads(1612), shape=lobes(20.3, 5, 0.12, 54), ragged=0.1, depth=13, skin=skin, relief=lambda x, z, k: 1.8 * k * noise(x, z, 6, 7))
    w.billows(5, r=(1.6, 2.6))
    for x, z, h, r, c, along in wheels:
        assert w.spare(x, z, 1), ('a pinwheel in the road', x, z)
        pinwheel(w, x, z, h, r, c, along)
    for x, z in ((5, 6), (-6, -4), (6, -7), (-7, 4)):                        # flower beds in birch frames
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if w.spare(x + dx, z + dz, 0.5):
                    y = w.ground[(x + dx, z + dz)]
                    rim = max(abs(dx), abs(dz)) == 2
                    w.put(x + dx, y, z + dz, 'birch_planks' if rim else 'grass_block')
                    w.clear(x + dx, y + 1, z + dz)
                    if not rim:
                        w.put(x + dx, y + 1, z + dz, ('dandelion', 'pink_tulip', 'cornflower', 'allium')[(x + dx + dz) % 4])
    for x, z in ((4, -3), (-4, 4), (12, 3), (-13, -2)):
        lamp(w, x, z)
    w.pave(['birch_planks', 'polished_diorite', 'birch_planks'], loose=0)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def perch_spires():
    """Needles of pale stone standing out of the cloud, perches driven into them; a rope walk joins two, and a white bird sits on the tallest."""
    w = Cloud(1613, paths=roads(1613), shape=discs((0, 0, 12), (-11, -9, 9), (11, -9, 9.5), (-9, 12, 8), (12, 11, 8), (0, 15, 5), (0, -15, 5)), ragged=0.3, depth=19,
              relief=lambda x, z, k: 2.6 * k * noise(x, z, 5, 4), shade=['tuff', 'andesite', 'light_gray_concrete', 'light_gray_wool', 'white_wool', 'white_wool'],
              skin=['light_gray_wool', 'andesite', 'light_gray_concrete', 'white_wool', 'calcite'])
    w.scatter(['andesite_slab[type=bottom]', 'diorite_slab[type=bottom]', 'birch_fence', 'andesite_wall'], 34, within=20)
    stone = ['andesite', 'light_gray_concrete', 'diorite', 'calcite', 'calcite', 'snow_block']

    def needle(cx, cz, y0, h, r, thin=0.75):
        for y in range(y0, h + 1):
            t = (y - y0) / max(1, h - y0)
            w.round(cx, cz, y, r * (1 - thin * t) + 0.3 * math.sin(y * 1.1 + cx), lambda a, b, c: ramp(stone, t, a, b // 2, c, 1.8))

    def perch(cx, cz, y, long, along):
        for k in range(-long, long + 1):
            w.setdefault((cx + k, y, cz) if along else (cx, y, cz + k), 'stripped_birch_log[axis=%s]' % ('x' if along else 'z'))
        a = (cx + long, y - 1, cz) if along else (cx, y - 1, cz + long)
        w.setdefault(a, 'lantern')

    ax, az, bx, bz, deck = -11, -9, 11, -10, 11
    for cx, cz in ((ax, az), (bx, bz)):
        w.carve(cx - 7, cx + 7, 1, 14, cz - 7, cz + 7)
    needle(ax, az, 0, deck - 1, 3.4, 0.3)
    needle(bx, bz, 0, 24, 4.2, 0.55)
    w.round(ax, az, deck - 1, 4.4, ['birch_planks', 'stripped_birch_wood'])
    w.round(bx, bz, deck - 1, 6.2, ['birch_planks', 'stripped_birch_wood'], inner=3)
    wind(w, ax, az, 3.6, 5.9, 60, 300, 1, deck, 'birch')
    for x in range(ax + 4, bx - 4):                                          # the rope walk, over the north road
        s = deck - (1.5 if abs(x) < 3 else 1 if abs(x) < 5 else 0.5)
        for z in (-10, -9):
            w.deck(x, z, s, 'birch')
        for z in (-11, -8):
            w.put(x, math.ceil(s) - 1, z, 'birch_slab[type=top]')
            w.put(x, math.ceil(s), z, 'birch_fence')
            if x % 4 == 0:
                w.put(x, math.ceil(s) + 1, z, 'lantern')
    for a in range(-140, 130, 12):
        x, z = bx + round(6 * math.cos(math.radians(a))), bz + round(6 * math.sin(math.radians(a)))
        w.setdefault((x, deck - 1, z), 'birch_planks')
        w.put(x, deck, z, 'birch_fence')
    for y, long, along in ((16, 4, True), (20, 3, False)):
        perch(bx, bz, y, long, along)
    x, y, z = bx, 26, bz                                                     # the bird, looking south over the isle
    w.ball(x, y + 2, z, 2.7, 2.6, 'white_wool')
    w.ball(x, y + 5, z + 1, 1.9, 1.7, 'snow_block')
    for s in (-1, 1):
        for k in range(5):
            w.put(x + s * 3, y + 3 - k // 2, z + 1 - k, 'light_gray_wool' if k > 2 else 'white_concrete')
            w.put(x + s * 3, y + 2 - k // 2, z + 1 - k, 'light_gray_wool')
        w.put(x + s, y + 6, z + 3, 'black_concrete')
        w.put(x + s, y - 1, z + 1, 'orange_concrete')
    for k in range(4):
        w.fill(x - 1, x + 1, y + 1 - k // 2, y + 1 - k // 2, z - 3 - k, z - 3 - k, 'light_gray_wool' if k > 1 else 'white_wool')
    w.put(x, y + 5, z + 3, 'orange_concrete')
    w.put(x, y + 5, z + 4, 'orange_concrete')
    for cx, cz, h, r in ((-10, 12, 19, 2.8), (12, 11, 16, 2.6), (-15, 8, 9, 1.8), (16, 5, 8, 1.6), (6, 14, 10, 1.8), (-6, 7, 7, 1.4), (7, 6, 6, 1.3)):
        if (cx, cz) in w.ground and w.near[(cx, cz)] > r + 1:
            needle(cx, cz, 0, h, r, 0.8)
            for k, y in enumerate(range(5, h - 2, 5)):
                perch(cx, cz, y, 3 - k // 2, (k + cx) % 2 == 0)
    birds = (('red_wool', 'red_concrete'), ('yellow_wool', 'orange_wool'), ('light_blue_wool', 'blue_wool'), ('pink_wool', 'purple_wool'), ('lime_wool', 'green_wool'))
    ends = sorted(p for p, b in w.items() if b.startswith('stripped_birch_log[') and p[1] > 4 and (p[0], p[1] + 1, p[2]) not in w and (p[0], p[1] - 1, p[2]) in w)
    for i, (x, y, z) in enumerate(ends):                                     # one at the end of every perch, over its lantern
        bird(w, x, y + 1, z, *birds[i % 5], along=1 if i % 2 else -1)
    for x, z in ((4, 3), (-4, -3), (-3, 9)):
        lamp(w, x, z)
    w.pave(['polished_andesite', 'polished_diorite', 'polished_andesite'], loose=0.2)
    w.pois = [(ax, deck, az), (bx + 5, deck, bz), (0, 1, 0)]
    keep_clear(w)
    return w


def glider_ramp():
    """A long birch ramp over the west road to a launch deck on the edge of the sky, one glider waiting on it and two already gone."""
    def skin(x, y, z):
        if x > -5 and (z + abs(x - 6)) % 6 < 2 and abs(x - 6) < 7 and abs(z) < 15:
            return 'light_blue_wool'                                         # arrows blown across the ground
        return grain(['white_concrete', 'white_wool', 'snow_block', 'diorite'], x, y, z)

    w = Cloud(1614, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], shape=lambda x, z: min(box(13, 21, 4)(x + 8, z), math.hypot(x - 3, z) / 16.5), ragged=0.1, depth=13, skin=skin)
    w.scatter(STEPS, 24, within=19)
    w.billows(5, r=(1.6, 2.6))
    x0, x1, foot, head = -14, -9, 13, -12
    for z in range(head - 5, foot + 1):
        s = 1 + min(foot - z, foot - head) * 0.5
        for x in range(x0, x1 + 1):
            edge, mid = x in (x0, x1), x in (x0 + 2, x0 + 3)
            w.deck(x, z, s, 'cherry' if edge else 'quartz' if mid and z % 4 < 2 else 'birch')
        if z % 4 == 1 and s > 2.5:                                           # trestles
            for x in (x0, x0 + 2, x1 - 2, x1):
                for y in range(1, math.ceil(s) - 1):
                    if (x, z) in w.ground and (x, z) not in w.road:
                        w.put(x, y, z, 'birch_log' if x in (x0, x1) else 'birch_fence')
            if s > 5:
                w.fill(x0, x1, math.ceil(s) - 2, math.ceil(s) - 2, z, z, 'stripped_birch_log[axis=x]')
        for x in (x0 - 1, x1 + 1):
            if s > 2 and z > head - 5:
                w.put(x, math.ceil(s) - 1, z, 'cherry_slab[type=top]')
                w.put(x, math.ceil(s), z, 'cherry_fence')
                if z % 5 == 0:
                    w.put(x, math.ceil(s) + 1, z, 'lantern')
    top = 1 + (foot - head) * 0.5
    for x in range(x0 - 1, x1 + 2):                                          # nobody follows them over the end
        w.column(x, head - 6, math.ceil(top) - 1, math.ceil(top) + 3, 'barrier')

    def glider(x, y, z, span, colours):
        """A delta wing, nose to the north, with its spars and a bar beneath."""
        for u in range(-span, span + 1):
            for v in range(0, span + 2):
                if abs(u) <= v * 0.95 and v <= span + 1 - (span - abs(u)) * 0.45:
                    w.put(x + u, y + round(abs(u) * 0.22), z + v, 'birch_planks' if u == 0 or abs(u) >= v * 0.95 - 0.8 else colours[(abs(u) // 2) % len(colours)])
        w.put(x, y - 1, z + 4, 'birch_fence')
        w.put(x, y - 2, z + 4, 'stripped_birch_log[axis=x]')
        w.put(x - 1, y - 2, z + 4, 'stripped_birch_log[axis=x]')
        w.put(x + 1, y - 2, z + 4, 'stripped_birch_log[axis=x]')

    glider(-11, 18, -19, 7, ('red_wool', 'yellow_wool', 'orange_wool'))
    for x in (-13, -9):                                                      # the stand that holds it
        w.column(x, -14, math.ceil(top), 17, 'birch_fence')
    glider(9, 21, -18, 6, ('light_blue_wool', 'white_wool', 'blue_wool'))
    glider(13, 15, 5, 5, ('lime_wool', 'white_wool', 'yellow_wool'))
    pad(w, 6, 14, 6, 13, ['birch_planks'], height=9)                         # the hangar, a striped half barrel
    for x in range(5, 16):
        for z in range(6, 14):
            for y in range(1, 8):
                d = math.hypot(x - 10, (y - 1) * 0.95)
                if 4.1 < d <= 5.2 and (x, z) in w.ground:
                    w.put(x, y, z, 'red_wool' if z % 4 < 2 else 'white_wool')
                elif d <= 4.1 and z == 13 and (x, z) in w.ground:
                    w.put(x, y, z, 'birch_planks' if (x + y) % 3 else 'stripped_birch_wood')
    for z in (8, 11):
        w.put(10, 5, z, 'lantern')
    w.fill(12, 13, 1, 1, 10, 12, 'stripped_birch_wood')
    w.fill(7, 7, 1, 2, 11, 12, 'light_blue_wool')
    w.column(3, -6, 1, 7, 'birch_fence')
    sock(w, 3, 7, -6, 5, 1.0, ('red_wool', 'white_wool'))
    for x, z in ((3, 4), (-3, -4), (9, -5), (-6, 14), (4, 15)):
        lamp(w, x, z)
    w.pave(['polished_diorite', 'light_gray_concrete', 'polished_diorite'], loose=0.1)
    w.pois = [(-12, math.ceil(top), -11), (10, 1, 9), (0, 1, 0)]
    keep_clear(w)
    return w


def weather_station():
    """A cloud gone dark, with instruments standing about on it, and overhead a storm caught in the middle of its lightning."""
    w = Cloud(1615, shade=STORM, paths=roads(1615), shape=lobes(19.5, 3, 0.12, 80), ragged=0.32, depth=16, relief=lambda x, z, k: 2.2 * k * noise(x, z, 5, 6),
              skin=['gray_wool', 'light_gray_wool', 'gray_concrete', 'light_gray_wool', 'cyan_terracotta'])
    w.scatter(['andesite_slab[type=bottom]', 'polished_andesite_slab[type=bottom]', 'smooth_stone_slab[type=bottom]'], 26, within=20)
    w.billows(6, r=(1.8, 2.8))
    for x, y, z, r in ((9, 28, -9, 6.6), (3, 27, -12, 5.0), (14, 27, -5, 5.0), (13, 29, -14, 4.8), (4, 29, -5, 4.4), (9, 32, -10, 4.4)):    # the storm
        w.puff(x, y, z, r, squash=0.62, adrift=True)
    bolt = ((10, 25, -9), (7, 20, -10), (11, 18, -10), (9, 12, -10), (12, 11, -10), (11, 7, -10))
    for a, b in zip(bolt, bolt[1:]):
        w.line(a, b, 'yellow_concrete')
        w.line((a[0] + 1, a[1], a[2]), (b[0] + 1, b[1], b[2]), SEA)
    w.line((7, 20, -10), (3, 16, -9), 'yellow_concrete')
    w.line((9, 13, -10), (6, 10, -11), 'yellow_concrete')
    w.column(11, -10, 1, 5, 'iron_block')                                    # the mast that takes it
    w.put(11, 6, -10, 'lightning_rod')
    for r, y in ((2.4, 1), (1.4, 2)):
        w.round(11, -10, y, r, ['polished_andesite', 'waxed_cut_copper'])
    for x, z, top, low in ((4, -14, 24, 17), (6, -6, 25, 19), (15, -8, 24, 16), (13, -3, 24, 18), (2, -9, 24, 19), (16, -14, 25, 18), (8, -15, 24, 15)):    # rain
        w.column(x, z, low, top, 'light_blue_stained_glass_pane')
    cx, cz = -11, -10                                                        # the radar, a ball on a tower with a stair round it
    w.carve(cx - 7, cx + 7, 1, 12, cz - 7, cz + 7)
    for y in range(1, 10):
        w.round(cx, cz, y, 2.6, WHITE if y % 4 else 'light_blue_concrete')
    wind(w, cx, cz, 2.9, 5.0, 40, 300, 1, 10, 'smooth_stone')
    w.round(cx, cz, 9, 5.4, 'smooth_stone')
    for x in range(cx - 5, cx + 6):                                          # leave the stair its way up through the deck
        for z in range(cz - 5, cz + 6):
            a, d = (math.degrees(math.atan2(z - cz, x - cx)) - 40) % 360, math.hypot(x - cx, z - cz)
            if 2.9 < d <= 5.7 and 170 < a <= 300:
                w.clear(x, 9, z)
    wind(w, cx, cz, 2.9, 5.0, 40, 300, 1, 10, 'smooth_stone')
    for a in range(-12, 165, 9):
        x, z = cx + round(5.4 * math.cos(math.radians(a + 40))), cz + round(5.4 * math.sin(math.radians(a + 40)))
        w.put(x, 9, z, 'smooth_stone')
        w.put(x, 10, z, 'iron_bars')
    for x in range(cx - 5, cx + 6):
        for y in range(12, 22):
            for z in range(cz - 5, cz + 6):
                if 3.5 < math.dist((x, y, z), (cx, 16.5, cz)) <= 4.7:
                    w.put(x, y, z, 'light_gray_concrete' if (x + y) % 4 == 0 or (z + y) % 4 == 0 else WHITE)
    w.column(cx, cz, 10, 12, 'iron_block')
    w.put(cx, 13, cz, SEA)
    w.put(cx, 22, cz, 'lightning_rod')
    x, z = -11, 11                                                           # the anemometer
    w.column(x, z, 1, 14, 'iron_bars')
    w.fill(x, x, 1, 3, z, z, 'polished_andesite')
    w.put(x, 15, z, 'iron_block')
    for k in range(3):
        a = math.radians(k * 120 + 20)
        ex, ez = x + round(5 * math.cos(a)), z + round(5 * math.sin(a))
        w.line((x, 15, z), (ex, 15, ez), 'iron_block')
        w.ball(ex, 15, ez, 1.4, 1.4, ('red_concrete', WHITE, WHITE)[k])
    w.put(x, 16, z, SEA)
    x, z = 10, 11                                                            # the weather vane
    w.column(x, z, 1, 9, 'waxed_cut_copper')
    w.fill(x - 1, x + 1, 1, 1, z - 1, z + 1, 'polished_andesite')
    for k in range(-4, 5):
        w.put(x + k, 10, z, 'waxed_copper_block')
        w.put(x, 8, z + k, 'iron_bars') if abs(k) < 3 else None
    for dy, dx in ((1, 3), (-1, 3)):
        w.put(x + dx, 10 + dy, z, 'waxed_copper_block')
    cock = ('..R....', '.YRR...', '..RR..O', '...OOOO', '...OOO.', '....O..')
    for j, row in enumerate(cock):
        for i, c in enumerate(row):
            if c != '.':
                w.put(x - 3 + i, 16 - j, z, {'R': 'red_concrete', 'Y': 'yellow_concrete', 'O': 'orange_concrete'}[c])
    for x, z in ((5, 5), (-5, 5), (7, -4)):                                  # slatted boxes on legs
        if all(w.spare(x + dx, z + dz, 0) for dx in (0, 1) for dz in (0, 1)):
            for dx in (0, 1):
                for dz in (0, 1):
                    w.column(x + dx, z + dz, w.ground[(x + dx, z + dz)] + 1, 2, 'birch_fence')
                    w.put(x + dx, 3, z + dz, 'quartz_stairs[facing=%s,half=top]' % ('west' if dx else 'east'))
                    w.put(x + dx, 4, z + dz, 'quartz_slab[type=bottom]')
    for dx in range(-1, 2):                                                  # a rain gauge, half full
        for dz in range(-1, 2):
            if (dx, dz) != (0, 0):
                for y in range(1, 8):
                    w.put(16 + dx, y, 5 + dz, 'glass' if y > 4 else 'light_blue_stained_glass')
            w.put(16 + dx, 0, 5 + dz, 'polished_andesite')
    w.column(16, 5, 1, 4, 'blue_concrete')
    for x, z in ((4, -4), (-4, 3), (3, 13), (-13, 3), (13, -4)):
        lamp(w, x, z, pole='andesite_wall', light=SEA, foot='polished_andesite')
    w.pave(['polished_andesite', 'light_gray_concrete', 'polished_diorite'], loose=0.2)
    w.pois = [(cx + 3, 10, cz + 4), (0, 1, 0)]
    keep_clear(w)
    guard(w, 'smooth_stone', 'iron_bars')
    return w


PIECES = [camp, cloud_temple, kite_field, windsock_hill, balloon_dock, feather_nest, bird_houses, cloud_bank, airship, wind_chimes, sky_lighthouse,
          pinwheel_meadow, perch_spires, glider_ramp, weather_station]

if __name__ == '__main__':
    write('flying', PIECES, connect)
