"""The fifteen islands a Dark expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/dark/<name>.nbt. Run `python tools/atlas_dark.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A crooked town and a black coast in the
middle of the night: blackstone, deepslate, dark oak, black and gray concrete, with red cloth and purple glass for colour. The streets are pale
stone and the lamps stand close, so a player can always see the way. Nothing here holds items, burns or falls. The finale is the Midnight Keep,
whose hall opens on a round court where the boss waits under a clock that has stopped at twelve.

The shapes, the lamps' placing and dress(), which joins walls, panes and stairs, are atlas_psychic.py's."""
import math

import atlas_grass
from atlas_common import roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import noise
from atlas_psychic import (beam, body, brush, carve, disc, dress, empty, fill, flight, gem, hoop, islet, keep_clear, lights, mound, orb, pad, paint, ring_roads,
                           sites, steps, turned)

# a skull is not a floor to stand on (atlas_psychic.py adds bars, rods and candles)
atlas_grass.THIN = atlas_grass.THIN + ('skeleton_skull',)

LAMP, GLOW, WARM = 'sea_lantern', 'pearlescent_froglight', 'ochre_froglight'
BRICK = ['cracked_polished_blackstone_bricks'] + ['polished_blackstone_bricks'] * 5 + ['polished_blackstone'] * 2 + ['blackstone']
ROUGH = ['blackstone', 'blackstone', 'cobbled_deepslate', 'deepslate', 'smooth_basalt']
SLATE = ['deepslate_tiles', 'cracked_deepslate_tiles', 'deepslate_tiles', 'deepslate_bricks']
COBBLE = ['cobbled_deepslate', 'deepslate_bricks', 'cobbled_deepslate', 'polished_deepslate', 'cobbled_deepslate']
PLASTER = ['gray_concrete', 'gray_concrete', 'gray_terracotta', 'gray_concrete']
STREET = ['stone_bricks', 'polished_andesite', 'smooth_stone', 'polished_andesite', 'stone_bricks']
TIMBER = ['dark_oak_planks', 'dark_oak_planks', 'stripped_dark_oak_log']
BARK = ['dark_oak_log', 'dark_oak_wood', 'dark_oak_wood']
RED = ['red_wool', 'red_wool', 'red_concrete']
CLOTH = ['black_wool', 'black_wool', 'black_concrete']
SOOT = ['blackstone', 'smooth_basalt', 'smooth_basalt', 'polished_deepslate', 'black_concrete']
MOON = ['smooth_quartz', 'calcite', 'calcite', 'calcite', 'light_gray_concrete']
ROCK = ['blackstone', 'deepslate', 'blackstone', 'smooth_basalt']
GROUND = set(ROUGH + SLATE + COBBLE + STREET + SOOT + MOON + BRICK + PLASTER
             + ['soul_soil', 'coarse_dirt', 'podzol', 'packed_mud', 'red_terracotta', 'orange_terracotta', 'dark_oak_planks', 'purple_concrete', 'purple_wool',
                'red_wool', 'red_concrete', 'crimson_nylium', 'white_concrete', 'smooth_quartz', LAMP, GLOW, WARM])
DECOR = ['blackstone_wall', 'cobbled_deepslate_slab[type=bottom]', 'cobbled_deepslate_slab[type=bottom]', 'polished_blackstone_slab[type=bottom]',
         'purple_candle[candles=3,lit=true]', 'red_candle[candles=3,lit=true]', 'black_candle[candles=4,lit=true]']
ROOFS = {'deepslate_tile': 'deepslate_tiles', 'dark_oak': 'dark_oak_planks', 'polished_blackstone_brick': 'polished_blackstone_bricks',
         'nether_brick': 'nether_bricks', 'red_nether_brick': 'red_nether_bricks'}
BACK = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}


class Night(Island):
    """A Grass island's machinery on black rock."""
    SOFT = GROUND

    def __init__(self, seed, outline=None, **kw):
        kw.setdefault('top', 'cobbled_deepslate')
        kw.setdefault('soil', 'blackstone')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)
        carve(self, outline)
        for at, b in list(self.items()):
            if b == 'stone':                                                 # what the docks are propped on
                self[at] = 'blackstone'

    def pave(self, block=None, light=GLOW):
        """The paths, laid last so nothing stands in them, pale and with lights let into them so they can be followed at night; {block} may
        be a list to blend."""
        lit = []
        for x, z in self.road:
            if self.get((x, 0, z)) in self.SOFT:
                brush(self, x, 0, z, block or STREET)
            for y in range(1, 4):
                self.clear(x, y, z)
        for x, z in sorted(self.road, key=lambda p: (p[0] * p[0] + p[1] * p[1], p)):
            if self.get((x, 0, z)) in self.SOFT and all(math.hypot(x - a, z - b) >= 5.2 for a, b in lit):
                self.put(x, 0, z, light)
                lit.append((x, z))


# --- the town's furniture ---

def crook(w, light='lantern', post='blackstone_wall'):
    """A street lamp bent over at the top."""
    def make(x, y, z):
        w.put(x, y, z, 'polished_blackstone')
        w.column(x, z, y + 1, y + 3, post)
        i, j = w.r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
        w.put(x, y + 4, z, 'polished_blackstone')
        w.put(x + i, y + 4, z + j, 'polished_blackstone_slab[type=bottom]')
        w.put(x + i, y + 3, z + j, f'{light}[hanging=true]')
    return make


def stub(w, light='soul_lantern', post='polished_blackstone_bricks'):
    """A low pillar with a lantern on it."""
    def make(x, y, z):
        w.put(x, y, z, post)
        w.put(x, y + 1, z, f'{base(post)}_wall')
        w.put(x, y + 2, z, light)
    return make


def base(bricks):
    return {'polished_blackstone_bricks': 'polished_blackstone_brick', 'deepslate_bricks': 'deepslate_brick', 'polished_blackstone': 'polished_blackstone',
            'stone_bricks': 'stone_brick'}.get(bricks, bricks)


def great_lamp(w, x, z, h, toward, light=WARM, reach=3):
    """A street lamp for giants: a goose neck and a glass cage as big as a cart."""
    i, j = toward
    disc(w, x, 1, z, 1, BRICK)
    beam(w, (x, 1, z), (x, h, z), 0, 'polished_basalt')
    for s in range(1, h // 3):
        for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if s < 2:
                w.put(x + a, s + 1, z + c, 'polished_blackstone_wall')
    for k in range(1, reach + 1):                                            # the neck
        w.put(x + i * k, h + (1 if k < reach else 0), z + j * k, 'polished_basalt[axis=x]' if i else 'polished_basalt[axis=z]')
    w.put(x, h + 1, z, 'polished_basalt')
    cx, cz, top = x + i * reach, z + j * reach, h - 1
    for a in (-1, 0, 1):
        for c in (-1, 0, 1):
            corner = a and c
            w.put(cx + a, top, cz + c, 'polished_blackstone_bricks' if not (a or c) else 'polished_blackstone_brick_slab[type=bottom]')
            for y in (top - 1, top - 2):
                w.put(cx + a, y, cz + c, 'polished_blackstone_wall' if corner else light if not (a or c) else 'orange_stained_glass' if light == WARM
                      else 'purple_stained_glass')
            w.put(cx + a, top - 3, cz + c, 'polished_blackstone_brick_slab[type=top]' if a or c else light)
    w.put(cx, h, cz, 'polished_blackstone_wall')


def dead_tree(w, x, z, h, b=None, lean=1, lantern=None):
    """A bare black tree, twisted, a lantern on it if it has one."""
    y, r = w.top(x, z), w.r
    b = b or BARK
    tx, tz = x + r.choice((-lean, lean)), z + r.choice((-lean, 0, lean))
    beam(w, (x, y, z), (tx, y + h, tz), 0.5 if h > 6 else 0, b, 0)
    for k in range(3 if h < 7 else 5):
        a, t = math.radians(k * 137 + r.randint(0, 60)), 0.45 + 0.12 * k
        at = tuple(round(p + (q - p) * min(1, t)) for p, q in zip((x, y, z), (tx, y + h, tz)))
        out = r.randint(2, 3) if h < 7 else r.randint(3, 5)
        end = (at[0] + round(out * math.cos(a)), at[1] + r.randint(1, 3), at[2] + round(out * math.sin(a)))
        beam(w, at, end, 0, b)
        if lantern and k % 2 == 0:
            w.put(end[0], end[1] - 1, end[2], f'{lantern}[hanging=true]')


def crow(w, x, y, z, size=1.0, yaw=0, spread=False):
    """A crow; at size 1 its body is about four blocks long, and (x, y, z) is the middle of it. It looks east until {yaw} turns it."""
    back = turned(yaw)
    dark, sheen = ['black_wool', 'black_concrete', 'black_concrete', 'black_wool'], ['purple_terracotta', 'gray_concrete', 'gray_wool']
    edge = 0.5 / size                                                        # half a block, in the bird's own measure

    def inside(dx, dy, dz):
        a, h, c = (v / size for v in back(dx, dy, dz))
        side = abs(c)
        if abs(a - 2.6) <= edge and abs(h - 2.5) <= edge and 0.4 < side < 1.5:
            return WARM
        if (a - 2.1) ** 2 + (h - 2.1) ** 2 + c * c <= 1.35 ** 2:
            return dark
        if 2.9 < a <= 5.4 and side <= max(edge, 0.8 - (a - 2.9) * 0.3) and abs(h - 1.9 + (a - 2.9) * 0.25) <= max(edge, 0.8 - (a - 2.9) * 0.3):
            return 'light_gray_concrete'
        if (a / 2.6) ** 2 + ((h - a * 0.45) / 1.35) ** 2 + (c / 1.4) ** 2 <= 1:
            return dark if h < 0.9 or spread else sheen
        if -5.6 < a <= -1.7 and abs(h - a * 0.35) <= max(edge, 0.45) and side <= 0.7 + (-a - 1.7) * 0.32:
            return sheen if a < -4.7 else dark
        if spread and 1.0 < side <= 8.6:                                     # wings lifted, the last feathers parted like fingers
            rise, lead = 1.0 + (side - 1) * 0.62 - max(0, side - 5.5) * 0.35, 1.6 - max(0, side - 4) * 0.35
            wide = 4.0 if side < 5.6 else 4.6 if round(side * size) % 2 else 2.0
            if abs(h - rise) <= max(edge, 0.45) and lead - wide <= a <= lead:
                return sheen if a > lead - 1.0 or a < lead - wide + 0.9 else dark
        if not spread and 1.0 < side <= 1.75 and -3.4 < a < 1.2 and abs(h - a * 0.42 - 0.2) < 0.95:
            return sheen
        return abs(side - 0.7) <= edge and abs(a) <= edge and -2.6 < h < -0.8 and 'light_gray_concrete'
    body(w, (x, y, z), 9 * size + 1, inside)


def house(w, x, z, wide, deep, floors, face, lean=0.0, wall=None, roof='deepslate_tile', ruin=None, dark=(), door=True):
    """A tall narrow town house. (x, z) is the corner its front starts from; the front looks {face}, each floor juts over the street and
    slides {lean} further along it. {ruin} is the height it has fallen to; {dark} are floors with no light in them."""
    wall = wall or PLASTER
    along = {'south': lambda u, v: (x + u, z - v), 'north': lambda u, v: (x + u, z + v), 'east': lambda u, v: (x - v, z + u), 'west': lambda u, v: (x + v, z + u)}[face]
    right = 'east' if face in ('south', 'north') else 'south'
    across = 'x' if right == 'east' else 'z'
    built = []

    def put(u, y, v, b):
        a, c = along(u, v)
        brush(w, a, y, c, b)
        built.append((a, y, c))

    def gone(u, y, v):
        a, c = along(u, v)
        w.clear(a, y, c)
    panes = [u for u in range(1, wide - 1) if (u % 2 == 1 if wide % 2 else u in (1, wide - 2))]
    for k in range(floors):
        s, j, low = round(lean * k), 1 if k else 0, 4 * k
        for u in range(wide):
            for v in range(-j, deep):
                front, side = v in (-j, deep - 1), u in (0, wide - 1)
                for y in range(low + 1, low + 4):
                    if not front and not side:
                        gone(u + s, y, v)
                    elif front and side:
                        put(u + s, y, v, 'dark_oak_log')
                    elif y > low + 1 and (front and u in panes or side and v == deep // 2):
                        put(u + s, y, v, 'gray_stained_glass_pane' if k in dark else 'yellow_stained_glass_pane')
                        if k and k not in dark:
                            i, o = (u + s, v + (1 if v < 0 or v == 0 else -1)) if front else (u + s + (1 if u == 0 else -1), v)
                            put(i, y, o, WARM)
                    else:
                        put(u + s, y, v, wall if k else BRICK)
                put(u + s, low + 4, v, TIMBER)
        if k + 1 < floors:                                                   # the beam the next floor rests on
            t = round(lean * (k + 1))
            for u in range(min(0, t), wide + max(0, t)):
                put(u, low + 4, -1, f'dark_oak_log[axis={across}]')
    if door:
        u = wide // 2
        for y in (1, 2):
            gone(u, y, 0)
        put(u, 3, 0, 'polished_blackstone')
        if floors > 1:
            put(u + 1, 3, -1, 'lantern[hanging=true]')
        put(u, 3, deep // 2, 'lantern[hanging=true]')
    s, top, j = round(lean * (floors - 1)), 4 * floors, 1 if floors > 1 else 0
    for r in range(wide):                                                    # a roof twice as steep as it needs to be
        a, c = -1 + r, wide - r
        if a > c:
            break
        t = s + (round(lean) if r > wide // 3 else 0)
        for v in range(-j - 1, deep + 1):
            for u, way in ((a, right), (c, BACK[right])):
                put(u + t, top + 2 * r, v, ROOFS[roof])
                if a < c:
                    put(u + t, top + 2 * r + 1, v, f'{roof}_stairs[facing={way}]')
        for v in (-j, deep - 1):
            for u in range(a + 1, c):
                for y in (top + 2 * r, top + 2 * r + 1):
                    if y > top:
                        put(u + t, y, v, WARM if r == 0 and u == wide // 2 and floors - 1 not in dark else wall)
    if ruin is None:                                                         # a chimney, not quite upright
        for y in range(top - 2, top + wide + 3):
            put(s + (1 if y > top + 3 else 0), y, deep - 2, BRICK)
    else:
        for a, y, c in built:
            if y > ruin + noise(a * 2, c * 2, w.seed + 8, 4) * 7 - 2:
                w.clear(a, y, c)
        for a, y, c in built:
            if w.get((a, y, c)) == 'lantern[hanging=true]' and (a, y + 1, c) not in w:
                w.clear(a, y, c)


def stall(w, x, z, stripe, goods, along='x'):
    """A market stall five wide: a counter, a sloping striped awning, a lantern, and whatever it is they sell."""
    def at(u, v):
        return (x + u, z + v) if along == 'x' else (x + v, z + u)
    for u in range(-2, 3):
        a, c = at(u, 1)
        w.put(a, 1, c, 'dark_oak_planks' if u % 2 else 'stripped_dark_oak_log')
        if goods[u % len(goods)]:
            w.put(a, 2, c, goods[u % len(goods)])
        for v in range(-1, 3):                                               # the awning, falling toward the street
            a, c = at(u, v)
            cloth = stripe[0] if u % 2 == 0 else stripe[1]
            if v == 2:
                w.put(a, 3, c, f'{cloth}_wool')
            else:
                w.put(a, 4, c, f'{cloth}_wool')
        a, c = at(u, -1)
        w.put(a, 1, c, 'dark_oak_planks' if u in (-2, 2) else TIMBER[2])
    for u in (-2, 2):
        for v in (-1, 1):
            a, c = at(u, v)
            for y in range(2, 4):
                w.put(a, y, c, 'dark_oak_fence')
    a, c = at(0, 0)
    w.put(a, 3, c, 'lantern[hanging=true]')


def garland(w, a, c, sag=2, every=3, light='lantern'):
    """A chain of lanterns hung between two points at the same height."""
    n = max(abs(c[0] - a[0]), abs(c[2] - a[2]))
    axis = 'x' if abs(c[0] - a[0]) >= abs(c[2] - a[2]) else 'z'
    for s in range(1, n):
        t = s / n
        x, z = round(a[0] + (c[0] - a[0]) * t), round(a[2] + (c[2] - a[2]) * t)
        y = a[1] - round(sag * 4 * t * (1 - t))
        w.put(x, y, z, f'chain[axis={axis}]')
        if s % every == every // 2 + 1:
            w.put(x, y - 1, z, f'{light}[hanging=true]')


def spire(w, x, z, r, h, b, roof, tall, lean=(0, 0), lit=True):
    """A round tower with a crooked pointed roof."""
    for y in range(0, h + 1):
        rr = r + (0.6 if y in (0, 1) or y > h - 3 else 0)
        disc(w, x, y, z, rr, b)
        if y > h - 1:
            for a in range(0, 360, 45):
                t = math.radians(a)
                w.put(x + round((rr + 0.4) * math.cos(t)), y + 1, z + round((rr + 0.4) * math.sin(t)), 'polished_blackstone_wall')
        if lit and y % 7 in (4, 5) and y < h - 2:
            for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                rim = round(r + 0.29)
                w.put(x + i * rim, y, z + j * rim, 'purple_stained_glass')
                w.put(x + i * (rim - 1), y, z + j * (rim - 1), LAMP)
    for k in range(tall + 1):
        t = k / tall
        rr = (r + 0.9) * (1 - t) ** 1.15
        disc(w, x + round(lean[0] * t * t), h + 1 + k, z + round(lean[1] * t * t), rr, roof)
    w.put(x + lean[0], h + 2 + tall, z + lean[1], 'end_rod')


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: black tents trimmed in red, one crooked house, a crow on a post, and the way home behind them."""
    w = Night(1701, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    paint(w, lambda x, z, h: COBBLE if noise(x, z, 5, 5) > 0.4 else ['coarse_dirt', 'soul_soil', 'coarse_dirt'])
    w.scatter(DECOR, 40)
    for x0, z0, trim in ((-11, 8, 'red_wool'), (11, 9, 'purple_wool')):
        pad(w, x0 - 3, x0 + 3, z0 - 3, z0 + 3, COBBLE)
        tent(w, x0, z0, 'black_wool')
        for dx in (-2, 2):
            for k, half in enumerate((2, 1, 0)):
                w.put(x0 + dx, 1 + k, z0 - half, trim)
                w.put(x0 + dx, 1 + k, z0 + half, trim)
        w.put(x0, 1, z0, 'lantern')
    pad(w, -13, -6, -13, -5, COBBLE)
    house(w, -12, -6, 5, 6, 2, 'south', lean=1)
    pad(w, 7, 12, -12, -6, COBBLE)
    w.column(9, -9, 1, 4, 'dark_oak_fence')                                  # the crow on its post
    disc(w, 9, 0, -9, 2, STREET)
    crow(w, 9, 7, -9, size=0.9, yaw=-60)
    for x in range(-2, 3):
        for z in range(5, 15):
            brush(w, x, 0, z, 'polished_deepslate' if z > 9 else STREET)
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two brick posts at the south end
        fill(w, (x, x), (1, 4), (14, 14), BRICK)
        w.put(x, 5, 14, 'lantern')
    w.pave()
    lights(w, crook(w), apart=5.5)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def midnight_keep():
    """A jagged keep: through its lit hall, or round it, to a court ringed with broken teeth of wall, under a clock stopped at twelve."""
    w = Night(1702, paths=[[(0, -D), (0, -2)], [(D, 0), (14, 3), (9, 5)], [(0, D), (0, 13)], [(-D, 0), (-14, 3), (-9, 5)], [(14, 3), (13, 0)], [(-14, 3), (-13, 0)]],
              r=20, hills=0.0, depth=20)
    paint(w, lambda x, z, h: ROUGH if noise(x, z, 5, 5) > 0.55 else COBBLE)
    w.scatter(DECOR, 40)
    cx, cz = 0, 6                                                            # the court
    for x in range(-11, 12):
        for z in range(-5, 18):
            d, a = math.hypot(x - cx, z - cz), math.degrees(math.atan2(z - cz, x - cx)) % 30
            if d <= 9.6 and (x, z) in w.ground:
                for y in range(1, 9):
                    w.clear(x, y, z)
                brush(w, x, 0, z, 'purple_concrete' if 7.4 < d <= 8.3 else STREET if d > 8.3 or d <= 2.2 else 'red_concrete' if 2.2 < d <= 3.0 else
                      ['polished_deepslate', 'deepslate_tiles', 'polished_deepslate'] if min(a, 30 - a) * d < 60 else ['black_concrete', 'polished_blackstone', 'black_concrete'])
    for a in range(0, 360, 45):
        w.put(round(5.6 * math.cos(math.radians(a + 22))), 0, cz + round(5.6 * math.sin(math.radians(a + 22))), GLOW)
    for a in range(-68, 249, 4):                                             # the broken wall, its teeth leaning in
        t = math.radians(a)
        x, z = round(cx + 10.6 * math.cos(t)), round(cz + 10.6 * math.sin(t))
        if any(math.hypot(x - i, z - j) < 2.3 for i, j in w.road) or z < -3 or (x, z) not in w.ground:
            continue
        high = 2 + int(noise(a + 400, 3, 44, 9) * 7)
        for y in range(1, high + 1):
            brush(w, x, y, z, BRICK)
        if a % 24 == 0:
            beam(w, (x, 1, z), (round(cx + 9.3 * math.cos(t)), 11 + (a // 24) % 3 * 2, round(cz + 9.3 * math.sin(t))), 1.0, ROUGH, 0)
            w.put(round(cx + 9.4 * math.cos(t)), 1, round(cz + 9.4 * math.sin(t)), 'soul_lantern')
    x0, x1, z0, z1 = -7, 8, -15, -5                                          # the hall
    empty(w, (x0 - 1, x1 + 1), (1, 30), (z0 - 1, z1 + 1))
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            wall = x in (x0, x1) or z in (z0, z1)
            brush(w, x, 0, z, RED if x in (0, 1) else 'polished_blackstone' if (x + z) % 2 else 'polished_deepslate')
            for y in range(1, 11) if wall else ():
                brush(w, x, y, z, BRICK)
            if x in (x0, x1) and (z - z0) % 3 == 2:                          # tall purple windows, lit from inside
                for y in range(3, 9):
                    w.put(x, y, z, 'purple_stained_glass')
                w.put(x + (1 if x == x0 else -1), 8, z, LAMP)
            if x in (x0, x1) and (z - z0) % 3 == 0:                          # buttresses, each ending in a spike
                out = x + (1 if x > 0 else -1)
                fill(w, (out, out), (1, 9), (z, z), BRICK)
                w.column(out, z, 10, 11, 'polished_blackstone_brick_wall')
    for r in range(9):                                                       # its roof, steep, broken-backed
        for z in range(z0 - 1, z1 + 2):
            y = 11 + 2 * r
            for x, way in ((x0 - 1 + r, 'east'), (x1 + 1 - r, 'west')):
                if noise(x, z, 91, 3) < 0.86 or r < 2:
                    brush(w, x, y, z, SLATE)
                    w.put(x, y + 1, z, f'deepslate_tile_stairs[facing={way}]')
            for x in range(x0 + r, x1 + 1 - r) if z in (z0, z1) else ():
                brush(w, x, y, z, BRICK)
                brush(w, x, y + 1, z, BRICK)
    for z in (z0, z1):                                                       # a pointed doorway at each end
        for x in range(-2, 4):
            for y in range(1, 8 - math.ceil(max(0, abs(x - 0.5) - 0.5))):
                w.clear(x, y, z)
        for x in (-3, 4):
            fill(w, (x, x), (1, 7), (z, z), 'polished_blackstone')
    for x in (-3, 4):                                                        # columns down the nave, a lantern on each
        for z in (-12, -8):
            fill(w, (x, x), (1, 10), (z, z), 'polished_basalt')
            w.put(x + (1 if x < 0 else -1), 5, z, 'polished_blackstone_wall')
            w.put(x + (1 if x < 0 else -1), 6, z, 'lantern')
    for z in (-13, -10, -7):
        w.column(0, z, 9, 20, 'chain')
        w.put(0, 8, z, 'polished_blackstone')
        for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            w.put(i, 8, z + j, WARM)
    for x in (-6, 7):                                                        # red cloth down the inner walls
        for z in (-14, -6):
            fill(w, (x, x), (4, 9), (z, z), RED)
    for x in range(-4, 6):                                                   # the clock, over the way into the court
        for y in range(10, 20):
            u, v = x - 0.5, y - 14.5
            d = math.hypot(u, v)
            if d <= 4.7:
                hand = abs(u) < 1 and 0 < v < 3.8
                w.put(x, y, z1 + 1, 'black_concrete' if hand else 'red_concrete' if d > 4 else GLOW if d > 3 and (abs(u) < 1 or abs(v) < 1) else 'calcite' if d > 1 else 'black_concrete')
    spire(w, -10, -5, 3, 21, BRICK, SLATE, 11, lean=(-2, 1))
    spire(w, 11, -6, 3, 29, BRICK, SLATE, 14, lean=(3, 0))
    spire(w, -9, -14, 2, 15, BRICK, SLATE, 8, lean=(-1, -2))
    spire(w, 10, -15, 2, 18, BRICK, SLATE, 9, lean=(1, -1))
    beam(w, (0, 28, -10), (1, 44, -11), 1.6, SLATE, 0)
    w.put(1, 45, -11, 'end_rod')
    for x in (-13, 14):                                                      # and long banners on the two front towers
        fill(w, (x, x), (9, 17), (-6, -5), RED)
    w.pave()
    fill(w, (0, 1), (0, 0), (z0, z1), RED)
    lights(w, stub(w), apart=5, taken=[(cx, cz, 9.8)])
    w.pois = [(cx, 1, cz)]
    keep_clear(w)
    return w


def shadow_market():
    """Stalls under striped awnings on every side, one great patched cloth slung over the crossing, and the crooked house of whoever owns it."""
    w = Night(1703, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.0, r=20, outline=lambda x, z: max(abs(x), abs(z)) <= 15 and abs(x) + abs(z) <= 25)
    paint(w, lambda x, z, h: ['deepslate_tiles', 'polished_deepslate', 'cracked_deepslate_tiles'] if (x // 3 + z // 3) % 2 else COBBLE)
    pad(w, -14, -5, -14, -5, COBBLE, 30)
    house(w, -13, -6, 7, 7, 3, 'south', lean=0.6, roof='red_nether_brick')
    jar = ['amethyst_block', 'purple_candle[candles=4,lit=true]', None]
    for x, z, stripe, goods, along in ((7, 5, ('red', 'black'), ['pumpkin', None, 'red_candle[candles=4,lit=true]'], 'x'),
                                       (7, 11, ('purple', 'black'), jar, 'x'), (-7, 5, ('gray', 'red'), ['skeleton_skull', None, 'black_candle[candles=4,lit=true]'], 'x'),
                                       (-8, 11, ('purple', 'gray'), ['red_wool', 'purple_wool', None], 'x'), (6, -7, ('red', 'gray'), jar, 'z'),
                                       (11, -7, ('black', 'purple'), ['melon', None, 'pumpkin'], 'z')):
        stall(w, x, z, stripe, goods, along)
    for x, z in ((-4, -4), (5, -4), (-4, 5), (5, 5)):                        # four masts and the cloth between them
        w.column(x, z, 1, 10, 'dark_oak_log')
        w.put(x, 11, z, 'dark_oak_fence')
        w.put(x, 12, z, 'lantern')
    for x in range(-5, 7):
        for z in range(-5, 7):
            u, v = (x - 0.5) / 5.5, (z - 0.5) / 5.5
            y = 10 - round(2.4 * (1 - u * u) * (1 - v * v))
            if (x, y, z) not in w and noise(x, z, 13, 3) > 0.16:
                w.put(x, y, z, ['red_wool', 'black_wool', 'purple_wool', 'red_wool'][int(noise(x, z, 71, 4) * 3.99)] if (x + z) % 5 else 'gray_wool')
    w.put(0, 6, 0, WARM)
    w.column(0, 0, 7, 7, 'chain')
    for a, c in (((5, 9, -4), (13, 9, -13)), ((5, 9, 5), (14, 9, 5)), ((-4, 9, 5), (-14, 9, 6)), ((5, 9, 5), (5, 9, 15)), ((-4, 9, 5), (-4, 9, 15))):
        garland(w, a, c, sag=1)
        if c[0:1] and (c[0], c[2]) in w.ground:
            w.column(c[0], c[2], 1, 9, 'dark_oak_fence')
    for x, z in ((12, 14), (-13, 9), (14, 8), (-3, 13), (13, -13)):          # crates, stacked badly
        if (x, z) in w.ground:
            fill(w, (x, x), (1, 1 + (x % 2)), (z, z), 'stripped_dark_oak_wood')
    w.pave()
    lights(w, crook(w), apart=5, off=(1.5, 3.5))
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def broken_moon():
    """A moon that came down: half buried, split open, the light still in it, and pieces that never finished falling."""
    w = Night(1704, paths=[[(0, -D), (-6, -11), (-4, 0), (0, 6)], [(D, 0), (11, 7), (0, 6)], [(0, D), (0, 6)], [(-D, 0), (-9, 4), (0, 6)], [(0, 6), (4, 0)]],
              hills=1.2, r=20, depth=17)
    mx, my, mz, mr = 7, 6, -6, 8.4

    def ground(x, z, h):
        d = math.hypot(x - mx, z - mz)
        crack = abs(((math.degrees(math.atan2(z - mz, x - mx)) + noise(x, z, 6, 4) * 30) % 40) - 20)
        return 'white_concrete' if d < 20 and crack * d < 9 else SOOT
    paint(w, ground)
    mound(w, lambda x, z: 2.6 - abs(math.hypot(x - mx, z - mz) - 10.5) * 1.1 if min(math.hypot(x - a, z - b) for a, b in w.road) > 2.5 and
          min(math.hypot(x - a, z - b) for a, b in DOCKS) > 4.6 else 0, SOOT, 'blackstone')
    w.scatter(DECOR, 40)
    turn = turned(-20, 0, 24)
    craters = [((-0.9, 0.3, 0.55), 24), ((0.2, 0.75, 0.75), 17), ((0.75, -0.1, 0.8), 26), ((-0.3, -0.2, 1.0), 13), ((0.95, 0.5, -0.1), 18), ((-0.7, 0.75, -0.2), 20),
               ((0.1, 0.3, -1.0), 25), ((-0.9, -0.1, -0.5), 17), ((0.5, 0.9, -0.4), 14)]
    empty(w, (mx - 9, mx + 9), (1, 16), (mz - 9, mz + 9))
    for dx in range(-9, 10):
        for dy in range(-9, 10):
            for dz in range(-9, 10):
                d = math.sqrt(dx * dx + dy * dy + dz * dz)
                a, h, c = turn(dx, dy, dz)
                angle = math.degrees(math.atan2(c, a)) % 360
                loose = h > 5.0 + 0.7 * math.sin(math.radians(angle * 5))    # the crown of it, which came off and has not come down
                if d > mr or 3.2 <= d < mr - 2.4 or d >= 3.2 and 108 < angle < 152 + h * 2 and not loose:
                    continue
                if d < 3.2:
                    b = WARM if d < 2.4 else ['orange_stained_glass', 'yellow_stained_glass']
                elif d < mr - 1.3:
                    b = ['ochre_froglight', 'yellow_terracotta', 'calcite']
                else:
                    off = min(math.degrees(math.acos(max(-1, min(1, (dx * i + dy * j + dz * k) / d / math.sqrt(i * i + j * j + k * k))))) - far
                              for (i, j, k), far in craters)
                    b = 'andesite' if off < -13 else 'light_gray_concrete' if off < 0 else ['calcite', 'calcite', 'smooth_quartz']
                at = (mx + dx + 2, my + dy + 4, mz + dz - 1) if loose and d >= 3.2 else (mx + dx, my + dy, mz + dz)
                if at[1] >= 0 or (at[0], at[2]) in w.ground and at[1] > -3:
                    brush(w, *at, b)
    r = w.r
    for k in range(9):                                                       # splinters, hanging where they were
        a, d = math.radians(k * 40 + 10), 11 + k % 3 * 2
        x, y, z = round(mx + d * math.cos(a)), 9 + (k * 5) % 11, round(mz + d * math.sin(a))
        orb(w, x, y, z, 0.6 + k % 3 * 0.5, MOON)
        if k % 2:
            w.put(x, y - 1, z, WARM)
    for x, z, size in sites(w, 7, 1.6, span=15, apart=1.5, taken=[(mx, mz, 10)]):
        orb(w, x, w.ground[(x, z)] + 1, z, r.choice((0.8, 1.2, 1.6)), MOON)
    for x in range(0, 7):                                                    # the way in, up to the light
        for z in range(-3, 3):
            if (x, z) in w.ground and math.hypot(x - 4, z + 0) < 3.4 and math.hypot(x - mx, z - mz) > 4.6:
                empty(w, (x, x), (1, 5), (z, z))
                brush(w, x, 0, z, MOON)
    w.pave()
    lights(w, stub(w, light='lantern'), apart=5.5)
    w.pois = [(4, 1, 0)]
    keep_clear(w)
    return w


def crow_roost():
    """A dead tree bigger than any house, a crow bigger than any crow come down on it, and a nest you can climb up to and stand in."""
    w = Night(1705, paths=roads(1705, [(0, 0), (6, 6)]), hills=1.6, r=20, top='coarse_dirt', soil='blackstone',
              outline=lambda x, z: math.hypot(x, z) < 14 + 6 * noise(round(math.degrees(math.atan2(z, x)) / 3) + 200, 0, 5, 9))
    paint(w, lambda x, z, h: ['coarse_dirt', 'soul_soil', 'coarse_dirt', 'packed_mud'] if noise(x, z, 5, 5) > 0.35 else COBBLE)
    w.scatter(['dead_bush'] * 5 + ['blackstone_wall', 'cobbled_deepslate_slab[type=bottom]', 'black_candle[candles=3,lit=true]'], 70)
    tx, tz = -8, -8
    empty(w, (tx - 5, tx + 5), (1, 12), (tz - 5, tz + 5))
    beam(w, (tx, 0, tz), (tx + 2, 9, tz + 1), 2.8, BARK, 2.0)
    beam(w, (tx + 2, 9, tz + 1), (tx, 18, tz + 3), 2.0, BARK, 1.2)
    beam(w, (tx, 18, tz + 3), (tx + 4, 25, tz + 4), 1.2, BARK, 0.3)
    for a in (20, 100, 200, 290):                                            # roots
        t = math.radians(a)
        beam(w, (tx, 3, tz), (tx + round(6 * math.cos(t)), 0, tz + round(6 * math.sin(t))), 1.0, BARK, 0)
    for at, end, r in (((tx + 2, 10, tz + 1), (tx + 14, 17, tz + 3), 1.1), ((tx + 1, 13, tz + 2), (tx - 8, 19, tz + 6), 0.8), ((tx, 16, tz + 3), (tx + 2, 22, tz + 15), 0.9),
                       ((tx, 18, tz + 3), (tx - 5, 25, tz - 4), 0.6), ((tx + 2, 8, tz + 1), (tx - 2, 13, tz - 9), 0.6)):
        beam(w, at, end, r, BARK, 0.2)
        for k in (0.5, 0.75):
            p = [round(at[i] + (end[i] - at[i]) * k) for i in range(3)]
            beam(w, p, (p[0] + w.r.randint(-3, 3), p[1] + 4, p[2] + w.r.randint(-3, 3)), 0, BARK)
            w.column(p[0], p[2], p[1] - 3, p[1] - 2, 'chain')
            w.put(p[0], p[1] - 4, p[2], w.r.choice(('lantern', 'soul_lantern')) + '[hanging=true]')
    crow(w, tx + 14, 22, tz + 4, size=1.5, yaw=-45, spread=True)
    for x, y, z, yaw in ((tx - 8, 21, tz + 6, 200), (tx + 2, 24, tz + 15, -70), (tx - 5, 27, tz - 4, 120)):
        crow(w, x, y, z, size=0.7, yaw=yaw)
    nx, nz = 9, 9                                                            # the nest, on a stump as wide as a cart
    empty(w, (nx - 7, nx + 7), (1, 12), (nz - 7, nz + 7))
    for y in range(1, 5):
        disc(w, nx, y, nz, 2.8 - y * 0.2, BARK)
    disc(w, nx, 5, nz, 4, ['dark_oak_wood', 'stripped_dark_oak_wood', 'dark_oak_planks'])
    for k in range(26):
        a = math.radians(k * 14)
        beam(w, (nx + round(4.6 * math.cos(a)), 5 + k % 2, nz + round(4.6 * math.sin(a))),
             (nx + round(5.2 * math.cos(a + 0.7)), 6 + k % 3, nz + round(5.2 * math.sin(a + 0.7))), 0, ['dark_oak_wood', 'stripped_dark_oak_wood', 'spruce_wood'])
    for x, z in ((nx + 1, nz + 2), (nx + 2, nz + 1)):
        orb(w, x, 7, z, 0.9, ['cyan_terracotta', 'light_blue_terracotta'])
    w.put(nx - 2, 6, nz + 2, 'gold_block')
    w.put(nx + 2, 6, nz - 2, 'lantern')
    w.put(nx - 2, 6, nz + 3, 'amethyst_block')
    empty(w, (nx - 3, nx), (6, 9), (nz - 3, nz + 1))
    w.pave(['packed_mud', 'andesite', 'stone_bricks', 'packed_mud'])
    steps(w, 1, 8, 'east', 1, 5, 'dark_oak', wide=(0, 1), under=BARK, down=1)
    empty(w, (5, 7), (6, 9), (7, 10))
    lights(w, crook(w, post='dark_oak_fence'), apart=5.5)
    w.pois = [(nx - 1, 6, nz)]
    keep_clear(w)
    return w


def briar(w, points, r=1.2, seed=0, thorn=3):
    """A bramble thick as a barrel through the points, thorns all along it."""
    for s, (a, c) in enumerate(zip(points, points[1:])):
        beam(w, a, c, r, BARK, r)
        n = max(1, int(math.dist(a, c) / 2.2))
        for k in range(n):
            p = [a[i] + (c[i] - a[i]) * (k + 0.5) / n for i in range(3)]
            t, f = math.radians((s * 97 + k * 143 + seed) % 360), math.radians(((s * 61 + k * 89 + seed) % 100) - 25)
            d = (math.cos(t) * math.cos(f), math.sin(f), math.sin(t) * math.cos(f))
            root = [p[i] + d[i] * r for i in range(3)]
            for q in range(1, thorn + 1):
                at = [round(root[i] + d[i] * (q * 0.7)) for i in range(3)]
                if tuple(at) not in w:
                    w.put(*at, 'bone_block' if q >= thorn - 1 else 'stripped_dark_oak_wood')


def thorn_gate():
    """Brambles thick as barrels knotted over the road, roses the size of cartwheels in them, and an iron gate somebody left open."""
    w = Night(1706, paths=[[(0, -D), (0, D)], [(D, 0), (9, 6), (0, 9)], [(-D, 0), (-9, 6), (0, 9)]], hills=1.0, r=20, top='podzol', soil='coarse_dirt',
              outline=lambda x, z: math.hypot(x, z) < 15.5 + 4 * math.cos(math.atan2(z, x) * 7))
    paint(w, lambda x, z, h: ['podzol', 'coarse_dirt', 'podzol', 'soul_soil'])
    w.scatter(['dead_bush'] * 4 + ['blackstone_wall', 'red_candle[candles=3,lit=true]'], 60)
    empty(w, (-5, 6), (1, 22), (-9, 0))
    briar(w, [(-7, 0, -4), (-8, 7, -5), (-5, 14, -3), (1, 17, -4), (7, 13, -6), (11, 6, -5), (10, 0, -3)], 1.5, 10)
    briar(w, [(8, 0, -7), (7, 8, -4), (3, 13, -5), (-4, 12, -7), (-10, 9, -5), (-13, 3, -4), (-12, 0, -2)], 1.2, 50)
    briar(w, [(-5, 0, -8), (-6, 9, -8), (0, 14, -7), (6, 10, -8), (12, 13, -7), (16, 8, -5)], 0.9, 90)
    briar(w, [(-10, 0, -10), (-13, 6, -11), (-9, 12, -8), (-4, 16, -5), (3, 20, -4), (5, 23, -6)], 0.8, 130, thorn=2)
    for a in range(200, 341, 28):                                            # and coils of it along the north and round the sides
        t = math.radians(a)
        x, z = 14 * math.cos(t), 13 * math.sin(t)
        if abs(x) > 4 and abs(z) > 5:
            briar(w, [(round(x), 0, round(z)), (round(x * 1.1), 5, round(z * 1.05)), (round(x * 0.8), 6, round(z * 0.9)), (round(x * 0.72), 0, round(z * 0.8))], 0.6, a, thorn=2)
    for x, y, z, r in ((-6, 14, -1, 2), (6, 14, -3, 2), (1, 18, -2, 2), (-11, 8, -3, 1), (11, 9, -3, 2), (-13, 7, -10, 1), (14, 12, -5, 1)):      # roses
        body(w, (x, y, z), r + 1, lambda dx, dy, dz: math.sqrt(dx * dx + dy * dy + dz * dz * 2) <= r + 0.3 and
             (WARM if dx == dy == 0 else 'red_concrete' if (dx + dy + dz) % 3 == 0 else 'red_wool'))
        w.put(x, y, z + 1, WARM)
    for x in (-3, 4):                                                        # the gate posts
        fill(w, (x - (x < 0), x + (x > 0)), (1, 7), (-5, -4), BRICK)
        fill(w, (x - (x < 0), x + (x > 0)), (8, 8), (-5, -4), 'polished_blackstone_brick_slab[type=bottom]')
        w.put(x, 9, -4, 'lantern') if (x, 9, -4) not in w else None
        for k in range(1, 4):                                                # its leaves, folded back
            for y in range(1, 7 - (k == 3)):
                w.put(x + (1 if x < 0 else -1), y, -3 + k - 1, 'iron_bars')
    for x, z, _ in sites(w, 5, 1.8, span=14, apart=3, taken=[(0, -6, 9)]):
        dead_tree(w, x, z, w.r.randint(4, 6), lantern='soul_lantern')
    w.pave(['packed_mud', 'andesite', 'stone_bricks', 'andesite'])
    empty(w, (-1, 2), (1, 6), (-10, 2))
    lights(w, crook(w, post='dark_oak_fence'), apart=5)
    w.pois = [(0, 1, -4)]
    keep_clear(w)
    return w


def black_lake():
    """A lake with no bottom to be seen, and out of the middle of it a stone hand holding up a light."""
    w = Night(1707, paths=ring_roads(14, 15, [(-14, 2), (-7, 2)]), r=20, hills=1.0, depth=17)
    paint(w, lambda x, z, h: SOOT if math.hypot(x, z) < 13 else COBBLE)
    w.scatter(DECOR + ['blackstone_wall'] * 3, 50)
    for x in range(-13, 14):
        for z in range(-13, 14):
            d = math.hypot(x, z) + (noise(x, z, 8, 4) - 0.5) * 2
            if d <= 11 and (x, z) in w.ground and (x, z) not in w.road:
                deep = 3 if d < 8 else 2 if d < 10 else 1
                for y in range(1, 6):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, GLOW if (x * 5 + z * 11) % 37 == 0 else 'black_concrete')
    skin = ['andesite', 'polished_andesite', 'stone', 'polished_andesite', 'light_gray_concrete']
    cx, cz = 1, -1                                                           # the hand: a wrist, a palm to the south, four fingers and a thumb
    beam(w, (cx, -3, cz), (cx, 6, cz), 2.4, skin, 2.0)
    for y in range(5, 13):
        half = min(5.2, 3.0 + (y - 5) * 0.9)
        for x in range(cx - 6, cx + 7):
            if abs(x - cx - 0.0) <= half:
                fill(w, (x, x), (y, y), (cz - 1, cz + (1 if 6 < y < 12 and abs(x - cx) > half - 2 else 0)), skin)
    for x, tall, tip in ((-5, 6, -1), (-2, 9, 0), (1, 10, 0), (4, 8, 1)):
        for k in range(tall + 1):
            i, j = cx + x + round(tip * k / tall), cz - 1 + (0 if k < tall * 0.55 else 1 if k < tall * 0.85 else 2)
            fill(w, (i, i + 1), (13 + k, 13 + k), (j, j + 1), ['stone', 'andesite'] if k == round(tall * 0.55) else skin)
    for k in range(7):                                                       # the thumb, held out to the west
        fill(w, (cx - 6 - k * 2 // 3, cx - 4 - k * 2 // 3), (7 + k, 7 + k), (cz, cz + 1 + (k > 1)), skin)
    orb(w, cx, 27, cz + 2, 2.6, ['purple_stained_glass', 'magenta_stained_glass', 'purple_stained_glass'], inner=1.6)
    orb(w, cx, 27, cz + 2, 1.4, GLOW)
    hoop(w, cx, 27, cz + 2, 4.4, ['magenta_stained_glass', 'purple_stained_glass'], thick=0.6, pitch=25)
    for x, z in ((cx - 5, 4), (cx + 6, 4), (cx, 5)):                         # lights on the lake bed, turned up at it
        w.put(x, -3, z, GLOW)
    for x in range(-11, -5):                                                 # the jetty, and the boat tied to it
        for z in (2, 3):
            w.put(x, 0, z, 'dark_oak_planks')
            for y in range(1, 5):
                w.clear(x, y, z)
    for x in (-10, -7):
        w.column(x, 4, -1, 1, 'dark_oak_log')
        w.put(x, 2, 4, 'soul_lantern')
    for x in range(-8, -3):
        for z in range(5, 8):
            rim = x in (-8, -4) or z in (5, 7)
            if (x, z) not in ((-8, 5), (-8, 7), (-4, 5), (-4, 7)):
                w.put(x, 0, z, 'dark_oak_planks')
                if rim:
                    w.put(x, 1, z, 'dark_oak_slab[type=bottom]')
    w.column(-4, 6, 1, 2, 'dark_oak_fence')
    w.put(-4, 3, 6, 'lantern')
    for a in range(10, 360, 50):                                             # black rocks round the shore
        x, z = round(11.5 * math.cos(math.radians(a))), round(11.5 * math.sin(math.radians(a)))
        if min(math.hypot(x - i, z - j) for i, j in w.road) > 1.8 and math.hypot(x + 8, z - 3) > 5:
            beam(w, (x, 0, z), (x + a % 3 - 1, 3 + a % 4, z), 1.0, ROUGH, 0)
    w.pave()
    fill(w, (-14, -6), (0, 0), (2, 3), ['dark_oak_planks'])
    lights(w, crook(w, light='soul_lantern'), apart=5, off=(2.0, 3.0), most=16)
    w.pois = [(-7, 1, 2)]
    keep_clear(w)
    return w


def alley_ruins():
    """One narrow street of houses leaning so far over it that they nearly meet, some fallen in, with a bridge between two of them."""
    w = Night(1708, paths=[[(-D, 0), (D, 0)], [(0, -D), (0, D)]], hills=0.0, r=20, outline=lambda x, z: abs(z) <= 12 or abs(x) < 6)
    paint(w, lambda x, z, h: COBBLE)
    w.scatter(DECOR, 30)
    pad(w, -15, -3, -11, -3, COBBLE, 30)
    pad(w, 4, 15, -11, -3, COBBLE, 30)
    pad(w, -15, -3, 4, 12, COBBLE, 30)
    pad(w, 4, 15, 4, 12, COBBLE, 30)
    house(w, -15, -4, 6, 6, 3, 'south', lean=0.0, roof='deepslate_tile')
    house(w, -8, -4, 5, 7, 4, 'south', lean=0.5, wall=['gray_terracotta', 'brown_terracotta', 'gray_terracotta'], roof='dark_oak', dark=(1,))
    house(w, 5, -4, 6, 6, 2, 'south', ruin=8, dark=(0, 1), wall=BRICK)
    house(w, 11, -4, 5, 5, 3, 'south', lean=-0.4, roof='red_nether_brick', dark=(2,))
    house(w, -14, 5, 5, 6, 3, 'north', lean=0.4, wall=BRICK, ruin=11, dark=(1, 2))
    house(w, -8, 5, 5, 6, 3, 'north', lean=0.0, roof='red_nether_brick', dark=(1,))
    house(w, 4, 5, 7, 7, 4, 'north', lean=-0.3, roof='deepslate_tile', dark=(2,))
    house(w, 11, 5, 4, 5, 2, 'north', ruin=5, dark=(0, 1))
    for z in range(-3, 4):                                                   # the bridge, from one upstairs to another
        for x in (-6, -5):
            w.put(x, 8, z, 'dark_oak_planks')
        for x in (-7, -4):
            w.put(x, 8, z, 'dark_oak_slab[type=top]')
            w.put(x, 9, z, 'dark_oak_fence')
        w.put(-6 + (z % 2), 11, z, 'dark_oak_slab[type=bottom]')
    w.put(-7, 10, 0, 'dark_oak_fence')
    w.put(-4, 10, 0, 'dark_oak_fence')
    for x, y in ((-12, 7), (8, 7), (12, 6), (-1, 7)):                        # washing and lanterns across the way
        garland(w, (x, y, -5), (x, y, 5), sag=1, every=4)
        if x > 0:
            for z in (-1, 0, 2):
                w.put(x + 1, y, z, 'chain[axis=z]')
                w.put(x + 1, y - 1, z, ('red_wool', 'black_wool', 'purple_wool')[z % 3])
    for x, z in ((3, -8), (3, -6), (-3, 9), (-2, 7), (14, 2)):               # rubble
        if (x, z) in w.ground and (x, z) not in w.road:
            w.put(x, 1, z, 'cobbled_deepslate')
    w.pave()
    lights(w, crook(w), apart=4.5, off=(1.4, 3.4), most=16)
    w.pois = [(-6, 1, 0)]
    keep_clear(w)
    return w


def obelisk(w, x, z, half, h, top=1, tilt=(0.0, 0.0), y0=0, glass='purple_stained_glass', broken=False):
    """A tapering stone needle, lit writing down each face."""
    for y in range(0, h + 1):
        r = max(1.0, half * (1 - 0.35 * y / h))
        ox, oz = x + round(tilt[0] * y), z + round(tilt[1] * y)
        n = math.ceil(r)
        for dx in range(-n, n + 1):
            for dz in range(-n, n + 1):
                m = max(abs(dx), abs(dz))
                if m > r + 0.2 or broken and y > h - 4 and noise(dx + 9, dz + 9, 15, 2) * 5 < y - h + 4:
                    continue
                face = m > r - 0.8 and min(abs(dx), abs(dz)) < 0.7 and 2 < y < h - 1 and (y * 5 + (y // 3) * 7) % 11 not in (0, 4, 5, 8)
                brush(w, ox + dx, y0 + y, oz + dz, glass if face else LAMP if m < r - 0.8 and min(abs(dx), abs(dz)) < 1 and m > r - 1.9 and half > 1.2 else
                      LAMP if half <= 1.2 and m == 0 else ['polished_blackstone', 'black_concrete', 'polished_blackstone', 'polished_blackstone_bricks'])
    if not broken:
        ox, oz = x + round(tilt[0] * h), z + round(tilt[1] * h)
        for k in range(1, 1 + math.ceil(half)):
            disc(w, ox, y0 + h + k, oz, max(0, half * 0.65 - k), 'polished_blackstone')


def obelisk_row():
    """An avenue of black needles with purple writing alight in them, growing to one too tall to have stayed whole."""
    ring = [(round(6 * math.cos(math.radians(a))), round(6 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Night(1709, paths=[ring, [(0, -D), (0, -6)], [(0, D), (0, 6)], [(D, 0), (6, 0)], [(-D, 0), (-6, 0)]], hills=0.0, r=20,
              outline=lambda x, z: abs(x) <= 9 or abs(z) <= 6 and abs(x) < 17)
    paint(w, lambda x, z, h: ['polished_blackstone', 'polished_blackstone_bricks', 'cracked_polished_blackstone_bricks'] if abs(x - 0.5) < 4.6 else
          ['black_concrete', 'smooth_basalt', 'polished_deepslate'])
    w.scatter(DECOR, 26)
    disc(w, 0, 1, 0, 4, BRICK)
    disc(w, 0, 0, 0, 4, BRICK)
    obelisk(w, 0, 0, 3, 17, y0=2, glass='magenta_stained_glass', broken=True)
    obelisk(w, 3, -1, 2, 9, y0=23, tilt=(0.45, -0.1), glass='magenta_stained_glass')      # its top, which has not landed
    for k in range(6):
        gem(w, -2 + (k * 7) % 6, 20 + k % 4, -2 + (k * 5) % 6, 0, 0, ['polished_blackstone', 'black_concrete'])
    w.put(1, 21, 0, 'crying_obsidian')
    w.put(-1, 22, 1, 'crying_obsidian')
    for i, z in enumerate((-15, -10, 10, 15)):
        for x in (-6, 7):
            if (x, z) in w.ground or abs(z) < 15:
                obelisk(w, x, z, 1, (13 if abs(z) == 10 else 9) + (x > 0) * 2, tilt=((0.08 if (i + x) % 3 == 0 else 0), (0.07 if (i + x) % 3 == 1 else 0)))
    for x, z in ((-13, -3), (14, 4), (-13, 4), (14, -3)):
        obelisk(w, x, z, 1, 7)
    w.pave()
    for x, z in ((-4, -13), (4, -13), (-4, 13), (5, 13), (-10, -3), (10, -3), (-10, 3), (10, 4), (3, -8), (-3, 8)):
        if (x, z) in w.ground and (x, z) not in w.road:
            stub(w, 'soul_lantern', 'polished_blackstone')(x, 1, z)
    w.pois = [(0, 1, 6)]
    keep_clear(w)
    return w


def mask(w, cx, cy, cz, wide, tall, front, colours, sad=False, b2=None):
    """A mask standing on edge and looking south, bulging toward the viewer by {front}; {b2} is the colour of its right half."""
    for x in range(-math.ceil(wide), math.ceil(wide) + 1):
        for y in range(-math.ceil(tall), math.ceil(tall) + 1):
            narrow = 1 - 0.28 * max(0, -y / tall)
            d = (x / (wide * narrow)) ** 2 + (y / tall) ** 2
            if d > 1:
                continue
            out = round(front * math.sqrt(1 - d))
            eye = abs(abs(x) - wide * 0.42) < wide * 0.24 and abs(y - tall * 0.22 - (abs(x) - wide * 0.42) * (-0.5 if sad else 0.35)) < tall * 0.1
            curve = y + tall * 0.5 + (x / wide) ** 2 * tall * (0.45 if sad else -0.45)
            grin = abs(x) < wide * 0.55 and abs(curve - (0.1 if sad else -0.1) * tall) < tall * 0.09
            tear = sad and abs(x + wide * 0.42) < 0.6 and -tall * 0.45 < y < tall * 0.1
            here = b2 if b2 and x > 0 else colours
            for z in range(out - 1, out + 1):
                if eye or grin:
                    brush(w, cx + x, cy + y, cz + out - 1, WARM if eye else 'red_concrete')
                    break
                brush(w, cx + x, cy + y, cz + z, 'red_concrete' if tear or 0.42 < abs(x) / wide < 0.62 and abs(y - tall * 0.52) < 0.8 and tall > 5 else here)
            if abs(x) < max(0.6, wide * 0.1) and -tall * 0.18 < y < tall * 0.22:
                brush(w, cx + x, cy + y, cz + out + 1, here)


def masked_statues():
    """A face twice the height of a house, half white and half black, with the road running in at its mouth; hooded figures holding others."""
    w = Night(1710, paths=[[(0, -D), (0, 0)], [(D, 0), (8, 3), (0, 0)], [(0, D), (0, 0)], [(-D, 0), (-8, 3), (0, 0)]], hills=1.0, r=20)
    paint(w, lambda x, z, h: ['red_terracotta', 'packed_mud', 'red_terracotta'] if abs(x - 0.5) < 3.5 and z > -8 else ROUGH)
    w.scatter(DECOR, 50)
    empty(w, (-10, 11), (1, 24), (-13, -3))
    cx, cy, cz = 0, 9, -11
    white, black = ['white_concrete', 'calcite', 'smooth_quartz', 'white_concrete'], ['black_concrete', 'polished_blackstone', 'black_concrete']
    for x in range(-9, 11):
        for y in range(1, 22):
            u, v = (x - 0.5) / 9.4, (y - cy) / 12.0
            narrow = 1 - 0.3 * max(0, -v)
            d = (u / narrow) ** 2 + v * v
            if d > 1:
                continue
            out = round(5.2 * math.sqrt(1 - d))
            left = x <= 0
            here = white if left else black
            e = abs(abs(x - 0.5) - 4.2)
            slope = (abs(x - 0.5) - 4.2) * (0.35 if left else -0.45)
            eye = e < 2.2 and abs(y - 12.5 - slope) < 1.3 - e * 0.25
            brow = e < 3 and abs(y - 15.6 - slope * 1.3) < 0.9
            mouth = abs(x - 0.5) < 2.6 and y < 5.4 - abs(x - 0.5) * 0.5
            smile = 2.4 < abs(x - 0.5) < 6 and abs(y - (3.6 + (abs(x - 0.5) - 2.4) * (0.9 if left else -0.55))) < 0.9
            for z in range(max(0, out - 2), out + 1):
                if mouth:
                    continue
                if eye:
                    if z == max(0, out - 2):
                        w.put(x, y, cz + z, WARM if e < 1.2 else 'orange_stained_glass')
                    continue
                brush(w, x, y, cz + z, 'red_concrete' if smile or brow else here)
            if abs(x - 0.5) < 1.1 and 7 < y < 13:                            # the nose
                fill(w, (x, x), (y, y), (cz + out + 1, cz + out + (2 if y < 10 else 1)), here)
    for x, z in ((-4, -2), (5, -2)):
        if (x, z) in w.ground:
            w.put(x, 1, z, 'polished_blackstone')
            w.put(x, 2, z, 'lantern')
    for i, (x, z, face) in enumerate(((-9, -2, 0), (10, -3, 1), (-7, 11, 1), (8, 11, 0), (-14, 7, 0), (14, 8, 1))):      # the hooded figures
        h = w.ground.get((x, z))
        if h is None or min(math.hypot(x - a, z - b) for a, b in w.road) < 3.4:
            continue
        tall = 7 + i % 3
        empty(w, (x - 2, x + 2), (h + 1, h + 12), (z - 2, z + 2))
        for y in range(tall):
            disc(w, x, h + 1 + y, z, 2.2 * (1 - y / tall) ** 0.6 + 0.35, CLOTH if y % 4 else 'purple_wool' if i % 2 else 'red_wool')
        orb(w, x, h + 1 + tall, z, 1.5, CLOTH)
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                w.put(x + dx, h + 1 + tall + dy, z + 2, ('black_concrete' if face else 'white_concrete') if not (dy == 0 and dx) else WARM if dx < 0 or i % 2 else 'red_concrete')
        w.put(x, h + tall, z + 2, 'red_concrete')
        w.put(x + 2, h + 3, z + 1, 'dark_oak_fence')
        w.put(x + 2, h + 2, z + 1, 'soul_lantern[hanging=true]')
    w.pave()
    empty(w, (-1, 2), (1, 4), (-14, -4))
    lights(w, stub(w, light='lantern'), apart=5.5)
    w.pois = [(0, 1, -8)]
    keep_clear(w)
    return w


def lamp_street():
    """A street that will not run straight, lit by lamps grown far too big for it, one of them bent right down to look."""
    street = [(0, -D), (-6, -13), (-7, -7), (0, -2), (7, 4), (6, 11), (0, D)]
    w = Night(1711, paths=[street, [(D, 0), (12, 3), (7, 4)], [(-D, 0), (-12, -4), (-7, -7)]], hills=0.0, r=20,
              outline=lambda x, z: math.hypot(x, z) < 16.5 or noise(x, z, 9, 3) > 0.6)
    near = {}
    for x, z in w.ground:
        near[(x, z)] = min(math.hypot(x - a, z - b) for a, b in w.road)
    paint(w, lambda x, z, h: ['polished_deepslate', 'deepslate_tiles', 'polished_deepslate'] if near[(x, z)] < 2.3 else 'gray_concrete' if near[(x, z)] < 3.2 else COBBLE)
    great_lamp(w, 1, -9, 17, (-1, 0), reach=4)
    great_lamp(w, -6, 1, 11, (1, 0), light=GLOW)
    great_lamp(w, 12, 9, 13, (-1, 0))
    great_lamp(w, 1, 9, 9, (1, 0), light=GLOW)
    great_lamp(w, -12, -11, 10, (1, 0))
    great_lamp(w, 12, -3, 10, (0, 1), light=GLOW, reach=2)
    beam(w, (-9, 0, 9), (-9, 10, 10), 0, 'polished_basalt')                  # the one that has bent
    beam(w, (-9, 10, 10), (-6, 12, 10), 0, 'polished_basalt')
    beam(w, (-6, 12, 10), (-3, 8, 9), 0, 'polished_basalt')
    orb(w, -3, 5, 9, 1.9, ['orange_stained_glass', 'orange_stained_glass', 'yellow_stained_glass'], inner=1.1)
    orb(w, -3, 5, 9, 1, WARM)
    disc(w, -3, 7, 9, 1, BRICK)
    pad(w, 5, 13, -15, -9, COBBLE, 24)
    house(w, 6, -10, 5, 5, 3, 'south', lean=0.5, dark=(1,))
    for x, z, way in ((-3, 5, 'x'), (3, -6, 'x'), (-12, 3, 'z'), (13, 12, 'z')):      # benches
        for k in (0, 1, 2):
            a, c = (x + k, z) if way == 'x' else (x, z + k)
            if (a, c) in w.ground and near[(a, c)] > 1.5:
                w.put(a, 1, c, f'dark_oak_stairs[facing={"south" if way == "x" else "west"}]')
    w.scatter(DECOR, 30)
    w.pave()
    lights(w, crook(w, light='soul_lantern'), apart=6)
    w.pois = [(0, 1, -2)]
    keep_clear(w)
    return w


def smugglers_cove():
    """A black inlet with a sloop at the jetty, her sails in rags, and a headland hollowed out to keep things in."""
    w = Night(1712, paths=[[(0, -D), (1, -8), (-3, 1)], [(D, 0), (11, -4), (3, -3), (-3, 1)], [(0, D), (-7, 12), (-3, 1)], [(-D, 0), (-10, 3), (-3, 1)], [(-3, 1), (-8, -5)]],
              hills=0.8, r=20, depth=17)
    paint(w, lambda x, z, h: SOOT)
    w.scatter(DECOR + ['blackstone_wall'] * 3, 40)
    for x in range(-3, 20):                                                  # the inlet
        for z in range(0, 20):
            if (x, z) not in w.ground or min(math.hypot(x - a, z - b) for a, b in w.road) < 2.2 or min(math.hypot(x - a, z - b) for a, b in DOCKS) < 5:
                continue
            d = ((x - 8.5) / 10) ** 2 + ((z - 9) / 7.6) ** 2 + (noise(x, z, 7, 4) - 0.5) * 0.2
            if d < 1:
                deep = 3 if d < 0.6 else 2 if d < 0.85 else 1
                for y in range(1, 6):
                    w.clear(x, y, z)
                for y in range(deep):
                    w.put(x, -y, z, 'water')
                w.put(x, -deep, z, SOOT[0] if (x * 3 + z) % 11 else GLOW)
                w.ground[(x, z)] = 0
    hull = ['dark_oak_planks', 'dark_oak_planks', 'stripped_dark_oak_wood']
    for x in range(1, 17):                                                   # the sloop, bow to the east
        t = (x - 1) / 15
        half = 2.4 if t < 0.55 else 2.4 * (1 - (t - 0.55) / 0.5) ** 0.7
        deck = 2 if x > 4 else 3
        for z in range(-3, 4):
            if abs(z) > half + 0.3:
                continue
            side = abs(z) > half - 0.7 or x in (1,)
            for y in range(-1, deck + 1):
                if y == deck or side or y == -1:
                    brush(w, x, y, 10 + z, 'red_terracotta' if y == 0 and side else hull)
                else:
                    brush(w, x, y, 10 + z, hull)
            for y in range(deck + 1, deck + 5):
                w.clear(x, y, 10 + z)
            if side:
                w.put(x, deck + 1, 10 + z, 'dark_oak_fence' if x % 2 else 'dark_oak_planks')
    beam(w, (15, 3, 10), (20, 6, 10), 0, 'dark_oak_wood')
    w.column(8, 10, 2, 17, 'stripped_dark_oak_log')
    w.put(8, 18, 10, 'dark_oak_fence')
    fill(w, (9, 11), (17, 18), (10, 10), RED)
    for y, half in ((14, 4), (7, 5)):
        fill(w, (8, 8), (y, y), (10 - half, 10 + half), 'dark_oak_wood')
    for y in range(8, 14):                                                   # the sail, what is left of it
        for z in range(-4, 5):
            if y > 9 + (z * 5 % 3) - (abs(z) < 3) * 2:
                w.put(10 if 9 <= y <= 12 else 9, y, 10 + z, 'black_wool' if abs(z) + abs(y - 10.5) < 2.2 else 'red_wool' if (z + 9) % 3 else 'red_concrete')
    for k in range(9):                                                       # a jib, running down to the bow
        for y in range(4 + k * 3 // 8, 14 - k):
            w.put(11 + k, y, 10, 'red_wool' if y % 3 else 'red_concrete') if y > 3 + k // 2 else None
    w.put(2, 5, 10, 'dark_oak_fence')
    w.put(2, 6, 10, 'lantern')
    w.put(13, 3, 10, 'lantern')
    for x, z in ((5, 12), (6, 12), (5, 8)):
        w.put(x, 3, z, 'stripped_dark_oak_wood')
    pad(w, -2, 4, 5, 8, 'dark_oak_planks', 8)                                # the jetty and the plank aboard
    for x in (-2, 4):
        w.column(x, 5, 1, 2, 'dark_oak_log')
        w.put(x, 3, 5, 'soul_lantern')
    for i, z in enumerate((7, 8)):
        for x in (2, 3):
            for y in range(1, 6):
                w.clear(x, y, z)
            w.put(x, i + 1, z, 'dark_oak_stairs[facing=south]')
            for y in range(1, i + 1):
                w.put(x, y, z, 'dark_oak_planks')
    empty(w, (2, 3), (4, 7), (8, 9))
    empty(w, (2, 3), (3, 3), (8, 8))
    hx, hz = -9, -9                                                          # the headland, with the cave in it
    for x in range(hx - 8, hx + 9):
        for z in range(hz - 8, hz + 9):
            d = math.hypot(x - hx, z - hz) / 7.6 + (noise(x, z, 27, 4) - 0.5) * 0.35
            if d > 1 or (x, z) not in w.ground or math.hypot(x, z + D) < 5 or math.hypot(x + D, z) < 5:
                continue
            top = round(11 * (1 - max(0, d) ** 2.2) + (noise(x, z, 28, 2) - 0.5) * 2.5)
            for y in range(1, top + 1):
                brush(w, x, y, z, ROUGH)
    for x in range(-13, -4):
        for z in range(-13, -3):
            if math.hypot(x + 9, z + 9) < 3.8 or (abs((x + 8) - (z + 5) * 0.3) < 1.7 and z > -8):
                roof = 5 if math.hypot(x + 9, z + 9) < 2.5 else 4
                empty(w, (x, x), (1, roof - 1), (z, z))
                if (x, z) in w.ground:
                    brush(w, x, 0, z, COBBLE)
    fill(w, (-11, -10), (1, 2), (-12, -12), 'stripped_dark_oak_wood')
    w.put(-12, 1, -10, 'stripped_dark_oak_wood')
    w.put(-9, 1, -12, 'gold_block')
    w.put(-8, 1, -11, 'amethyst_block')
    w.put(-12, 1, -8, 'lantern')
    w.put(-7, 3, -11, LAMP)
    crow(w, -9, 14, -9, size=0.8, yaw=-40)
    dead_tree(w, 9, -11, 7, lantern='lantern')
    w.pave()
    empty(w, (-8, -7), (1, 3), (-9, -3))
    lights(w, crook(w, post='dark_oak_fence'), apart=5)
    w.pois = [(3, 3, 10), (-9, 1, -9)]
    keep_clear(w)
    return w


def velvet_theatre():
    """An open-air theatre: red curtains drawn back from a painted night, gold on the arch, and rows of empty seats climbing round it."""
    w = Night(1713, paths=[[(0, -D), (-12, -15), (-14, -8), (-12, -3), (0, -3)], [(D, 0), (13, -3), (0, -3)], [(0, D), (0, 14)], [(-D, 0), (-13, -3), (0, -3)]],
              hills=0.0, r=20)
    paint(w, lambda x, z, h: ['polished_deepslate', 'deepslate_tiles', 'polished_deepslate'])
    fz = -5                                                                  # the middle of the rows
    for (x, z), h in list(w.ground.items()):
        d = math.hypot(x - 0.5, z - fz)
        a = math.degrees(math.atan2(z - fz, x - 0.5))
        if not (6 < d <= 20 and 14 < a < 166) or min(math.hypot(x - i, z - j) for i, j in DOCKS) < 4.4 or d > 15.6:
            continue
        row = int((d - 6) // 2)
        up = min(4, row)
        for y in range(1, up + 1):
            brush(w, x, y, z, BRICK if y < up else ['polished_blackstone', 'polished_blackstone_bricks'])
        w.ground[(x, z)] = up
        if x not in (0, 1) and abs(a - 45) > 4 and abs(a - 135) > 4 and (d - 6) % 2 >= 1 and row < 6:
            face = 'south' if 45 < a < 135 else 'west' if a >= 135 else 'east'
            w.put(x, up + 1, z, f'{"mangrove" if row % 2 else "crimson"}_stairs[facing={face}]')
    for z in range(1, 11):                                                   # the aisle, down through the middle
        d = z - fz
        if d > 6:
            up = min(4, int((d - 6) // 2))
            for x in (0, 1):
                empty(w, (x, x), (up + 1, up + 4), (z, z))
                w.put(x, up, z, 'red_wool' if up else 'red_wool')
    x0, x1, z0, z1 = -9, 10, -14, -8                                         # the stage
    empty(w, (x0 - 2, x1 + 2), (1, 24), (z0 - 1, z1 + 1))
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            brush(w, x, 1, z, BRICK if z == z1 else TIMBER)
            w.put(x, 2, z, 'dark_oak_planks' if (x + z) % 3 else 'spruce_planks')
        if x not in (0, 1) and x % 2 == 0:
            w.put(x, 3, z1, 'lantern')
        for y in range(3, 16):                                               # the painted night behind it
            moon = math.hypot(x - 5, y - 11)
            star = (x * 7 + y * 13) % 29 == 0
            hill = y < 5.5 + 1.6 * math.sin(x * 0.6)
            w.put(x, y, z0, 'black_concrete' if hill else WARM if moon < 2.3 and math.hypot(x - 6, y - 12) > 1.9 else 'white_concrete' if star else
                  'purple_concrete' if y < 9 else 'blue_concrete' if y < 12 else 'black_concrete')
    for x in range(x0 - 1, x1 + 2):                                          # the arch
        u = abs(x - 0.5)
        for y in range(1, 19):
            if u > 8.6 or y > 14.6 - (u / 8.6) ** 4 * 3:
                if y <= 16 + round(2.4 * max(0, 1 - u / 5)):
                    gold = 7.8 < u <= 8.6 or u <= 8.6 and y < 15.6 - (u / 8.6) ** 4 * 3
                    brush(w, x, y, z1 + (0 if y > 1 else 0), 'gold_block' if gold else BRICK)
    for x in range(x0 + 1, x1):                                              # the curtains, gathered to the sides
        u = abs(x - 0.5)
        hem = 13.5 - (max(0, u - 1.5) / 7) ** 0.8 * 12 if u > 1.5 else 13
        for y in range(3, 15):
            if y >= hem or y > 12.2 - math.cos(x * 1.6) * 0.8:
                z = z1 - 1 - (x % 2)
                if y <= 14:
                    w.put(x, y, z, 'red_wool' if x % 2 else 'red_concrete')
    for x in range(-6, 8, 4):
        w.put(x, 13, -11, LAMP)
    for x in (x0 - 2, x1 + 2):                                               # a tower for the ropes at each side
        fill(w, (x - 1, x + 1), (1, 17), (z1 - 1, z1 + 1), BRICK)
        fill(w, (x, x), (6, 14), (z1 + 2, z1 + 2), RED)
        for k in range(4):
            disc(w, x, 18 + k, z1, 1.8 - k * 0.6, SLATE)
        w.put(x, 22, z1, 'end_rod')
    for side, x in ((False, -3), (True, 4)):                                 # the two faces over it
        mask(w, x, 20, z1 - 1, 2.6, 3.4, 1.4, ['white_concrete', 'calcite'] if not side else ['black_concrete', 'polished_blackstone'], sad=side)
    w.pave()
    steps(w, 0, -6, 'north', 1, 2, 'polished_blackstone_brick', under=BRICK, down=0)
    empty(w, (0, 1), (3, 6), (-9, -7))
    steps(w, 0, 14, 'north', 1, 4, 'polished_blackstone_brick', under=BRICK, down=0)        # up from the south dock to the back row
    for a in (30, 60, 120, 150):                                             # lamps among the seats
        t = math.radians(a)
        for r in (9.5, 14.5):
            x, z = round(0.5 + r * math.cos(t)), round(fz + r * math.sin(t))
            if (x, z) in w.ground:
                y = w.ground[(x, z)]
                empty(w, (x, x), (y + 1, y + 5), (z, z))
                w.put(x, y + 1, z, 'polished_blackstone')
                w.column(x, z, y + 2, y + 3, 'polished_blackstone_wall')
                w.put(x, y + 4, z, 'lantern')
    lights(w, crook(w), apart=5)
    w.pois = [(0, 3, -10)]
    keep_clear(w)
    return w


def eclipse_altar():
    """A stepped altar with a black sun over it, its edge still burning, and stones round about showing how the light went."""
    w = Night(1714, paths=[[(0, -D), (0, -11)], [(D, 0), (11, 0)], [(0, D), (0, 11)], [(-D, 0), (-11, 0)]] + ring_roads(13, 15)[:1], hills=0.0, r=20)

    def rays(x, z, h):
        a = math.degrees(math.atan2(z - 0.5, x - 0.5)) % 30
        return ['orange_terracotta', 'red_terracotta', 'orange_terracotta'] if min(a, 30 - a) < 3.2 and math.hypot(x, z) > 9 else SOOT
    paint(w, rays)
    w.scatter(DECOR, 40)
    for y, r, top in ((1, 9.6, BRICK), (2, 9.6, BRICK), (3, 7.4, BRICK), (4, 7.4, BRICK), (5, 5.2, BRICK), (6, 5.2, ['polished_blackstone', 'polished_deepslate'])):
        for x in range(-10, 12):                                             # eight-sided steps
            for z in range(-10, 12):
                u, v = abs(x - 0.5), abs(z - 0.5)
                m = max(u, v, (u + v) * 0.72)
                if m <= r:
                    brush(w, x, y, z, 'orange_terracotta' if y % 2 == 0 and m > r - 1 and (x + z) % 2 else top)
    for x in range(-4, 6):                                                   # a ring of gold and a dark middle on the top
        for z in range(-4, 6):
            d = math.hypot(x - 0.5, z - 0.5)
            if d < 4.6:
                w.put(x, 6, z, 'black_concrete' if d < 2.4 else WARM if d < 3.4 else 'gold_block' if d < 4.2 else 'polished_blackstone')
    ey = 18                                                                  # the black sun, facing north and south
    for x in range(-14, 16):
        for y in range(ey - 14, ey + 15):
            u, v = x - 0.5, y - ey
            d, a = math.hypot(u, v), math.degrees(math.atan2(v, u)) % 360
            flare = 8.2 + 1.2 * math.sin(math.radians(a * 9)) + (3.6 if min(a % 45, 45 - a % 45) < 200 / (d * d + 1) else 0)
            if d <= 6.2:
                fill(w, (x, x), (y, y), (0, 1) if d > 4 else (-1, 2), ['black_concrete', 'obsidian', 'black_concrete'])
            elif d <= 7.3:
                fill(w, (x, x), (y, y), (0, 1), 'ochre_froglight')
            elif d <= flare and y > 8:
                w.put(x, y, 0 if round(a) % 2 else 1, 'orange_concrete' if d > 9 else ['orange_stained_glass', 'yellow_stained_glass'][round(u + v) % 2])
    for x, y in ((3, 22), (4, 21)):                                          # one bead of light where it is ending
        w.put(x + 2, y + 1, 1, 'white_concrete')
    for k in range(8):                                                       # the stages of it, on eight stones
        a = math.radians(k * 45 + 22)
        x, z = round(16 * math.cos(a)), round(16 * math.sin(a))
        if (x, z) not in w.ground:
            continue
        empty(w, (x - 2, x + 2), (1, 9), (z - 2, z + 2))
        fill(w, (x, x), (1, 3), (z, z), BRICK)
        w.put(x, 4, z, 'polished_blackstone_wall')
        for dx in range(-2, 3):
            for dy in range(-2, 3):
                if math.hypot(dx, dy) <= 2.3:
                    w.put(x + dx, 7 + dy, z, 'black_concrete' if math.hypot(dx - (k - 3.5) * 0.9, dy) <= 2.2 else WARM)
    w.pave()
    for toward, x, z in (('north', 0, 11), ('south', 0, -10), ('west', 11, 0), ('east', -10, 0)):
        steps(w, x, z, toward, 1, 6, 'polished_blackstone_brick', under=BRICK, down=0)
    empty(w, (0, 1), (7, 10), (-5, 6))
    empty(w, (-5, 6), (7, 10), (0, 1))
    for x, z in ((-3, -3), (4, 4), (-3, 4), (4, -3)):
        w.put(x, 7, z, 'red_candle[candles=4,lit=true]')
    w.put(1, 0, 1, 'crying_obsidian')
    lights(w, stub(w, light='lantern'), apart=5.5)
    w.pois = [(0, 7, 3)]
    keep_clear(w)
    return w


def sunken_cells():
    """A prison dug straight down: catwalks over the pit, a stair along its wall to the cells at the bottom, and a cage left hanging."""
    w = Night(1715, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.0, r=20, depth=21, soil='deepslate')
    paint(w, lambda x, z, h: COBBLE)
    w.scatter(DECOR, 40)
    deep, half = 7, 10
    for x in range(-half - 4, half + 6):
        for z in range(-half - 4, half + 6):
            u, v = max(abs(x - 0.5), abs(z - 0.5)), min(abs(x - 0.5), abs(z - 0.5))
            if (x, z) not in w.ground:
                continue
            if u > half + 3.6:
                continue
            pit = u <= half - 0.4
            for y in range(-deep - 2, 0):                                    # solid brick first, so nothing opens on the sky
                brush(w, x, y, z, BRICK)
            if pit:
                for y in range(-deep, 6):
                    w.clear(x, y, z)
                brush(w, x, -deep - 1, z, ['polished_deepslate', 'deepslate_tiles', 'cracked_deepslate_tiles'] if (x + z) % 4 else COBBLE)
                w.ground[(x, z)] = -deep - 1
            elif u <= half + 2.6 and v <= half - 1:
                slot = (round(v * 2) // 2) % 4                               # cells behind bars, four paces apart
                if slot != 3:
                    for y in range(-deep, -deep + 4):
                        w.clear(x, y, z)
                    brush(w, x, -deep - 1, z, ['soul_soil', 'cobbled_deepslate'])
                    if u <= half + 0.6:
                        gate = slot == 1
                        for y in range(-deep, -deep + 4):
                            if not (gate and y < -deep + 3 and (x + 2 * z) % 3 == 0):
                                w.put(x, y, z, 'iron_bars')
                    elif slot == 1 and u > half + 1.6:
                        w.put(x, -deep + 3, z, 'soul_lantern[hanging=true]' if (x + z) % 2 else 'lantern[hanging=true]')
            elif u <= half + 0.6:
                brush(w, x, 0, z, 'polished_blackstone')
                if (x, z) not in w.road:
                    w.put(x, 1, z, 'polished_blackstone_brick_wall')
    for x in range(-half, half + 2):                                         # the catwalks across, hung on chains
        for k in (0, 1):
            for a, c in ((x, k), (k, x)):
                if max(abs(a - 0.5), abs(c - 0.5)) <= half + 0.6:
                    brush(w, a, 0, c, 'polished_blackstone_bricks' if (a + c) % 4 else 'polished_deepslate')
        for k in (-1, 2):
            for a, c in ((x, k), (k, x)):
                if max(abs(a - 0.5), abs(c - 0.5)) <= half - 0.4 and max(abs(a - 0.5), abs(c - 0.5)) > 2:
                    if x % 4 == 0:                                           # brackets, with a light on each and one under it
                        w.put(a, 0, c, 'polished_blackstone')
                        w.put(a, 1, c, 'lantern')
                        w.put(a, -1, c, 'chain')
                        w.put(a, -2, c, 'lantern[hanging=true]')
    for x, z in ((-4, -5), (6, 7), (-3, 6), (7, -6), (3, 4)):
        w.put(x, -deep - 1, z, GLOW)
    for x, z in list(w.ground):                                              # what stands of the wall round it all
        d = math.hypot(x, z)
        if 15.6 < d <= 17.2 and min(math.hypot(x - i, z - j) for i, j in w.road) > 2.4 and min(math.hypot(x - i, z - j) for i, j in DOCKS) > 4.4:
            for y in range(1, round(1 + 7 * noise(x, z, 55, 5)) + 1):
                brush(w, x, y, z, BRICK)
    disc(w, 0, 0, 0, 2.8, BRICK)
    beam(w, (0, -deep - 1, 0), (0, -2, 0), 1.6, BRICK, 1.0)                  # the pillar they meet on
    for y in (-6, -3):
        for i, j in ((2, 0), (-2, 0), (0, 2), (0, -2)):
            w.put(i, y, j, WARM if y == -6 else 'polished_blackstone')
    run = half - 1                                                           # the stair down the west wall and along the south
    for i in range(deep + 1):
        x, z = -run, -6 + i
        for k in (0, 1):
            for y in range(-deep, 0 - i):
                brush(w, x + k, y, z, BRICK)
            w.put(x + k, -i, z, 'polished_blackstone_brick_stairs[facing=north]')
            empty(w, (x + k, x + k), (1 - i, 5 - i), (z, z))
    for x in (-half - 1, -half, -run, -run + 1):                             # the landing it starts from
        for z in (-8, -7):
            brush(w, x, 0, z, STREET)
            empty(w, (x, x), (1, 5), (z, z))
    fill(w, (-run, -run + 1), (0, 0), (-1, 2), 'polished_blackstone_bricks')
    tx, tz = 12, -12                                                         # the guard tower, half down, and its gallows arm
    for y in range(1, 18):
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if max(abs(dx), abs(dz)) <= 2 and (tx + dx, tz + dz) in w.ground and (y < 10 or noise(dx * 2 + 30, dz * 2 + 30, 12, 4) * 14 > y - 7):
                    shell = max(abs(dx), abs(dz)) == 2
                    if shell or y in (6, 12):
                        brush(w, tx + dx, y, tz + dz, 'yellow_stained_glass_pane' if shell and (dx == 0 or dz == 0) and y % 6 in (3, 4) else BRICK)
    w.put(tx, 4, tz, WARM)
    w.put(tx, 9, tz, WARM)
    empty(w, (tx - 2, tx - 2), (1, 2), (tz, tz))
    beam(w, (tx - 2, 11, tz + 2), (4, 13, -4), 0.5, 'dark_oak_wood')
    w.column(4, -4, 6, 12, 'chain')
    for dx in (-1, 0, 1):                                                    # the cage
        for dz in (-1, 0, 1):
            w.put(4 + dx, 5, -4 + dz, 'polished_blackstone_slab[type=bottom]' if dx or dz else 'polished_blackstone')
            w.put(4 + dx, 1, -4 + dz, 'polished_blackstone')
            for y in (2, 3, 4):
                if dx or dz:
                    w.put(4 + dx, y, -4 + dz, 'iron_bars')
    w.put(4, 2, -4, 'soul_lantern')
    for x, z in w.road:
        if max(abs(x - 0.5), abs(z - 0.5)) > half + 0.6:
            brush(w, x, 0, z, STREET)
            empty(w, (x, x), (1, 4), (z, z))
        else:
            empty(w, (x, x), (1, 4), (z, z))
    for x, z in ((-11, -8), (-11, -7)):
        for a in range(-13, -8):
            brush(w, a, 0, z, STREET)
            empty(w, (a, a), (1, 4), (z, z))
    for x, z in ((-13, 6), (13, 7), (-6, 13), (7, 13), (-7, -13), (4, -13)):
        if (x, z) in w.ground:
            empty(w, (x, x), (1, 5), (z, z))
            crook(w)(x, 1, z)
    w.pois = [(4, -7, 5), (0, 1, 0)]
    keep_clear(w)
    return w


PIECES = [camp, midnight_keep, shadow_market, broken_moon, crow_roost, thorn_gate, black_lake, alley_ruins, obelisk_row, masked_statues, lamp_street,
          smugglers_cove, velvet_theatre, eclipse_altar, sunken_cells]

if __name__ == '__main__':
    write('dark', PIECES, prepare=dress)
