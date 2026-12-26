"""The fifteen islands an Electric expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/electric/<name>.nbt. Run `python tools/atlas_electric.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A storm-struck archipelago under a night
sky: tuff and dark ground, waxed copper (waxed, so it never weathers), lightning rods, glass and glowing lamps. Nothing here holds items, and
nothing burns. The finale is the Thunderhead, a copper tower with a stair up its flank to the ledge where the boss waits, under a glass globe
of captured lightning."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# a rod, bars, an end rod or a crystal is not a floor to stand on; and a crystal, unlike a flower, stops a body (the game's blocksMotion), so a
# wild Pokemon is never set down in one
atlas_grass.THIN = atlas_grass.THIN + ('lightning_rod', 'iron_bars', 'end_rod', 'amethyst_cluster')
atlas_grass.HOLLOW.discard('amethyst_cluster')

ROCK = ['tuff', 'tuff', 'deepslate', 'andesite']
CUT, CUE, CUW, CUO = ('waxed_cut_copper', 'waxed_exposed_cut_copper', 'waxed_weathered_cut_copper', 'waxed_oxidized_cut_copper')
BLK, GRATE, CHIS = 'waxed_copper_block', 'waxed_copper_grate', 'waxed_chiseled_copper'
BULB, ROD = 'waxed_copper_bulb[lit=true]', 'lightning_rod'
PAVE = CUE
WALL = 'tuff_brick_wall'
SPARK = ['lightning_rod'] * 3 + ['amethyst_cluster'] * 2 + [f'{CUT}_slab[type=bottom]'] * 3 + ['tuff_brick_wall'] * 2
GROUND = {'tuff', 'deepslate', 'andesite', 'coarse_dirt', 'dirt', 'grass_block', 'sand', 'red_sand', 'light_gray_wool', 'gray_wool',
          'calcite', 'smooth_basalt', 'raw_iron_block', 'raw_copper_block', 'yellow_terracotta', 'terracotta', 'amethyst_block'}


class Storm(Island):
    """A Grass island's machinery on dark ground."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'tuff')
        kw.setdefault('soil', 'tuff')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.put(x, 0, z, floor)
            for y in range(1, height + 1):
                w.clear(x, y, z)


def pylon(w, x, z, h):
    """A lattice tower of copper and bars with a crossarm hung with glass insulators, and a rod on top."""
    y0 = w.top(x, z)
    if y0 is None:
        return False
    for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        w.column(x + dx, z + dz, y0 + 1, y0 + h, CUE)
    for y in range(y0 + 3, y0 + h, 4):
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            w.put(x + dx, y, z + dz, 'iron_bars')
    for k in range(-4, 5):
        w.put(x + k, y0 + h - 2, z, CUT)
    for k in (-4, -2, 2, 4):
        w.put(x + k, y0 + h - 3, z, 'yellow_stained_glass')
    w.column(x, z, y0 + h - 1, y0 + h + 3, ROD)
    return True


def coil(w, x, z, h, r=2.4):
    """A Tesla coil: a plate, a copper column wound with rings, and a glass globe of light."""
    y0 = w.top(x, z)
    if y0 is None:
        return False
    w.disc(x, y0 + 1, z, r + 0.2, CUE)
    w.column(x, z, y0 + 2, y0 + h, CUT)
    for i, k in enumerate(range(y0 + 3, y0 + h - 1, 3)):
        w.disc(x, k, z, max(1.4, r - 0.3 * i), f'{CUE}_slab[type=bottom]', inner=0.9)
    cy = y0 + h + 2
    w.put(x, cy, z, 'glowstone')
    w.ball(x, cy, z, 1.9, 1.9, 'yellow_stained_glass')
    w.column(x, z, cy + 2, cy + 4, ROD)
    return True


def battery(w, x, z, h, r=2.2):
    """A copper cell: a drum with a yellow band, a cap, and a terminal."""
    y0 = w.top(x, z)
    if y0 is None:
        return False
    for y in range(y0 + 1, y0 + h + 1):
        band = (y - y0) % 4 == 2
        w.disc(x, y, z, r, 'yellow_concrete' if band else CUE)
    w.disc(x, y0 + h + 1, z, r - 0.6, CUT)
    w.put(x, y0 + h + 2, z, BLK)
    w.put(x, y0 + h + 3, z, ROD)
    return True


def shards(w, x, z, h, r=1.6):
    """A cluster of amethyst: a block and spires of bud."""
    y0 = w.top(x, z)
    if y0 is None:
        return
    w.ball(x, y0 + 1, z, r, r, 'amethyst_block')
    w.put(x, y0 + h, z, 'amethyst_cluster')


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a rod tripod, and the way home behind them."""
    w = Storm(601, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'yellow_wool'), (10, -9, 'gray_wool'), (-11, 8, 'black_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post=WALL)
    for dx, dz in ((0, 0), (2, 1), (-2, 1)):                                 # a tripod of rods, with a copper plate under it
        w.column(3 + dx, -8 + dz, 1, 4, ROD)
    w.disc(3, 0, -8, 3.2, BLK)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, CUT if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of copper posts at the south end
        w.column(x, 14, 1, 4, CUE)
        w.put(x, 5, 14, BULB)
        w.put(x, 6, 14, ROD)
    w.pave(PAVE)
    w.scatter(SPARK, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def thunderhead():
    """A copper tower with a stair up its flank to a ledge where the boss waits, under a globe of captured lightning."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Storm(602, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 41):
        rr = max(3.2, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    band = (y // 6) % 2
                    w.put(dx, y, dz, CHIS if y % 6 == 3 and (dx + dz) % 2 == 0 else (CUE if band else CUT))
    for dx in range(-2, 3):
        for dy in range(-2, 3):
            for dz in range(-2, 3):
                if math.hypot(dx, dy, dz) <= 1.6:
                    w.put(dx, 44 + dy, dz, 'glowstone')
    w.ball(0, 44, 0, 4.4, 4.4, 'yellow_stained_glass')                       # the globe, with its light inside
    w.column(0, 0, 49, 55, ROD)
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='waxed_cut_copper', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, CUT if d < 6 else CUE)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, CUE)
                w.put(x, 16, z, 'iron_bars')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, ROD)
    w.line((0, 9, 0), (bx - 2, 14, bz), CUE, 1)
    for a in range(0, 360, 60):                                              # arms of copper reaching out under the globe
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 30, 0), (ex, 36, ez), CUT)
        w.ball(ex, 37, ez, 3, 2, CUE, holes=0.15)
        w.column(ex, ez, 38, 41, ROD)
    w.scatter(SPARK, 60)
    w.pois = [(bx, 16, bz)]
    return w


def pylon_field():
    """A field of lattice pylons of every height, strung with cable."""
    w = Storm(603, paths=roads(603), hills=1.8)
    made = []
    for x, z, h in ((10, -9, 16), (-11, 8, 20), (9, 10, 13), (-10, -11, 18), (14, 3, 12), (-15, -3, 14), (4, -14, 11), (-3, 14, 11),
                    (-14, -4, 14), (6, -15, 12), (13, -3, 15), (-6, -14, 17)):
        if clear_of(w, x, z, 2.5) and pylon(w, x, z, h):
            made.append((x, z, w.top(x, z) + h - 3))
    assert len(made) >= 5, ('too few pylons fit', len(made))
    for (x1, z1, y1), (x2, z2, y2) in zip(made, made[1:]):                  # cable between neighbours, hung high
        w.line((x1, y1, z1), (x2, y2, z2), 'iron_bars')
    w.pave(PAVE)
    w.scatter(SPARK, 100)
    w.pois = [(0, 1, 0)]
    return w


def generator():
    """A copper hall of turbines and bulbs, its roof half open to the storm."""
    w = Storm(604, paths=roads(604, [(0, 0), (4, -8), (7, -10)]), hills=1.4)
    x0, x1, z0, z1 = 8, 18, -15, -6
    pad(w, x0, x1, z0, z1, CUT, height=9)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            if edge and not (x == x0 and -11 <= z <= -9):                    # the door, on the west wall
                for y in range(1, 6):
                    w.put(x, y, z, GRATE if y == 3 and (x + z) % 2 == 0 else (CUE if y < 5 else CUT))
                w.put(x, 4, z, BULB if (x + z) % 3 == 0 else CUE)
    for x in range(x0 + 1, x1):                                              # half a roof, in slabs
        for z in range(z0 + 1, z1):
            if x >= 13 or noise(x, z, 41, 2) > 0.45:
                w.put(x, 5, z, f'{CUW}_slab[type=top]')
    for tx, tz in ((11, -13), (15, -13), (15, -8)):                          # three turbines: a drum, blades of bars, a rod on the shaft
        w.column(tx, tz, 1, 3, BLK)
        for k in (-1, 1):
            w.put(tx + k, 2, tz, 'iron_bars')
            w.put(tx, 2, tz + k, 'iron_bars')
    w.column(11, -8, 1, 4, 'iron_bars')
    w.put(11, 5, -8, BULB)
    w.pave(PAVE)
    w.scatter(SPARK, 90)
    w.pois = [(13, 1, -10)]
    return w


def static_meadow():
    """A meadow of yellow flowers where the grass stands on end, with a ring of copper-capped stones around a glowing altar."""
    w = Storm(605, paths=roads(605), top='grass_block', soil='dirt', rocks=['tuff', 'stone'], hills=2.0)
    w.disc(0, 0, 0, 2.6, BLK)
    w.put(0, 1, 0, 'glowstone')
    w.column(0, 0, 2, 5, ROD)
    for a in range(0, 360, 45):
        x, z = round(7.5 * math.cos(math.radians(a))), round(7.5 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 1):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + 4, 'tuff_bricks')
            w.put(x, y + 5, z, BULB)
            w.put(x, y + 6, z, ROD)
    w.pave(PAVE)
    w.scatter(['dandelion'] * 8 + ['short_grass'] * 6 + ['oxeye_daisy', 'allium', 'lightning_rod'], 240, on={'grass_block'})
    w.pois = [(0, 2, 3)]
    return w


def tesla_coils():
    """A ring of Tesla coils of different heights, each with its globe lit."""
    w = Storm(606, paths=roads(606), hills=1.2)
    made = 0
    for x, z, h in ((10, -9, 14), (-11, 8, 17), (9, 11, 11), (-10, -11, 15), (15, 3, 9), (-15, -3, 10), (3, -15, 9)):
        if clear_of(w, x, z, 3.5) and coil(w, x, z, h):
            made += 1
    assert made >= 4, ('too few coils fit', made)
    w.pave(PAVE)
    w.scatter(SPARK, 90)
    w.pois = [(0, 1, 0)]
    return w


def needle_hill():
    """A hill stuck with lightning rods, a copper plate on top where every strike would end."""
    w = Storm(607, paths=roads(607), hills=1.0)
    for cx, cz in ((-11, -10), (11, -10), (-11, 10), (11, 10)):
        if clear_of(w, cx, cz, 7):
            break
    else:
        raise AssertionError('no room for a hill')
    for dx in range(-8, 9):
        for dz in range(-8, 9):
            d = math.hypot(dx, dz)
            if d <= 6.5:
                top = int(5 * (1 - d / 6.5))
                for y in range(1, top + 1):
                    w.put(cx + dx, y, cz + dz, 'tuff' if y < top else 'smooth_basalt')
    w.disc(cx, 5, cz, 1.6, BLK)
    rods = 0
    for a in range(0, 360, 24):
        for rad, hh in ((3.6, 6), (5.4, 4)):
            x, z = cx + round(rad * math.cos(math.radians(a))), cz + round(rad * math.sin(math.radians(a)))
            y = w.top(x, z)
            if y is not None and rods < 30 and (a // 24) % 2 == (rad > 4):
                w.column(x, z, y + 1, y + hh, ROD)
                rods += 1
    w.put(cx, 6, cz, BULB)
    w.pave(PAVE)
    w.scatter(['lightning_rod'] * 4 + ['amethyst_cluster'], 50)
    w.pois = [(cx + 2, 4, cz)]
    return w


def crystal_hollow():
    """A hollow hill of basalt, calcite and amethyst, with a floor of crystal and clusters growing from it."""
    w = Storm(608, paths=roads(608, [(0, 0), (-1, -4), (3, -7)]), hills=1.2)
    cx, cz = 10, -7
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            for y in range(0, 9):
                d = math.sqrt(dx * dx + dz * dz + y * y)
                if d > 7.6:
                    continue
                x, z = cx + dx, cz + dz
                if d > 6.6:
                    w.put(x, y, z, 'smooth_basalt')
                elif d > 5.6:
                    w.put(x, y, z, 'calcite' if (x + y + z) % 11 else 'glowstone')
                elif d > 4.8:
                    w.put(x, y, z, 'amethyst_block' if (x + y + z) % 7 else 'sea_lantern')
                else:
                    if y == 0:
                        w.put(x, 0, z, 'amethyst_block')
                    else:
                        w.clear(x, y, z)
    for dz in (-1, 0, 1):                                                    # the way in, on the west side
        for dx in range(-9, -3):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
            w.put(cx + dx, 0, cz + dz, 'calcite')
    for _ in range(14):
        x, z = cx + w.r.randint(-4, 4), cz + w.r.randint(-4, 4)
        if math.hypot(x - cx, z - cz) < 4.3 and (x - cx > -3 or abs(z - cz) > 1):
            w.put(x, 1, z, 'amethyst_cluster')
    w.pave(PAVE)
    w.scatter(['amethyst_cluster', 'lightning_rod'], 50)
    w.pois = [(cx, 1, cz + 1)]
    return w


def struck_forest():
    """A wood of dead trees split and blackened by lightning, with scorched ground between them."""
    w = Storm(609, paths=roads(609), top='coarse_dirt', soil='dirt', rocks=['tuff', 'stone'], hills=2.0)
    placed = []
    for _ in range(300):
        if len(placed) >= 24:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, 2) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
            continue
        y = w.top(x, z)
        if y is None or w[(x, y, z)] not in w.SOFT:
            continue
        h = w.r.randint(4, 9)
        w.column(x, z, y + 1, y + h, 'dark_oak_log')
        for _ in range(2):
            dx, dz = w.r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
            w.line((x, y + h - 2, z), (x + dx * 2, y + h, z + dz * 2), 'dark_oak_log')
        if w.r.random() < 0.4:
            w.put(x, y + h + 1, z, ROD)
        placed.append((x, z))
    for x, z, r in ((8, 8, 3), (-9, -4, 3), (4, -10, 2), (-6, 11, 2)):         # scorch marks where bolts struck
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                y = w.top(x + dx, z + dz)
                if y is not None and math.hypot(dx, dz) <= r and w[(x + dx, y, z + dz)] in w.SOFT and (x + dx, z + dz) not in w.road:
                    w.put(x + dx, y, z + dz, 'blackstone' if noise(x + dx, z + dz, 3, 2) > 0.4 else 'smooth_basalt')
    w.pave(PAVE)
    w.scatter(['dead_bush'] * 5 + ['lightning_rod'] * 2 + ['tuff_brick_wall'], 150)
    w.pois = [(0, 1, 0)]
    return w


def magnet_quarry():
    """A terraced pit of raw iron and copper with a crane over it, and a great horseshoe magnet on its chain."""
    w = Storm(610, paths=roads(610), hills=1.0)
    for cx, cz in ((9, 9), (-9, 9), (9, -9), (-9, -9)):
        if clear_of(w, cx, cz, 8):
            break
    else:
        raise AssertionError('no room for a pit')
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            d = math.hypot(dx, dz)
            if d <= 7.6:
                h = -int(4 * (1 - d / 7.6) + 0.5)
                for y in range(h + 1, 8):
                    w.clear(cx + dx, y, cz + dz)
                w.put(cx + dx, h, cz + dz, ['raw_iron_block', 'raw_copper_block', 'tuff', 'deepslate_iron_ore'][int(noise(dx, dz, 7, 2) * 3.99)])
    w.pave(PAVE)
    ax, az = cx + (9 if cx < 0 else -9), cz                                  # the crane's foot, between the pit and the middle
    for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        w.column(ax + dx, az + dz, 1, 12, 'iron_bars')
    for k in range(0, 9):
        w.put(ax + (1 if cx < 0 else -1) * k, 13, az, CUE)
    mx = ax + (1 if cx < 0 else -1) * 8
    w.column(mx, az, 8, 12, 'chain')
    w.put(mx, 7, az, 'red_concrete')
    w.put(mx + 1, 7, az, 'blue_concrete')
    w.scatter(['raw_iron_block', 'raw_copper_block', 'lightning_rod'], 40)
    w.pois = [(cx, -3, cz)]
    return w


def glass_dunes():
    """Dunes of sand shot through with glass tubes where lightning went into the ground."""
    w = Storm(611, paths=roads(611), top='sand', soil='sandstone', rocks=['sandstone', 'smooth_sandstone'], hills=3.0)
    for x, z in ((9, -9), (-10, 9), (11, 9), (-9, -10), (14, -2), (-14, 3)):
        if clear_of(w, x, z, 2):
            y = w.top(x, z)
            w.line((x, y + 5, z), (x + 3, y - 6, z + 2), 'yellow_stained_glass', 1)
            w.line((x, y + 5, z), (x - 2, y + 7, z - 1), 'glass')
            w.column(x, z, y + 1, y + 3, 'tinted_glass')
    for x, z, h in ((6, 8, 4), (-12, -4, 5)):
        if clear_of(w, x, z, 2):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + h, CUO)
            w.put(x, y + h + 1, z, ROD)
    w.pave(PAVE)
    w.scatter(['dead_bush'] * 4 + ['lightning_rod'] * 2, 120, on={'sand'})
    w.pois = [(0, 1, 0)]
    return w


def storm_cloud():
    """An island of cloud: soft grey ground with white heads of cloud heaped on it and bolts frozen mid-fall."""
    w = Storm(612, paths=roads(612), top='light_gray_wool', soil='gray_wool', rocks=['gray_wool', 'light_gray_wool'], hills=2.0)
    for x, z, r in ((10, -10, 4), (-11, 9, 4.5), (11, 9, 3.5), (-9, -11, 3.5)):
        if clear_of(w, x, z, r + 1):
            y = w.top(x, z)
            w.ball(x, y + 2, z, r, r * 0.7, 'white_wool')
            for k in range(1, y + 3):                                        # a bolt falling out of it to the ground
                w.put(x + (k % 2), y + 2 - k, z, 'yellow_concrete')
    w.disc(0, 0, 0, 3.0, BLK)
    w.put(0, 1, 0, 'glowstone')
    w.column(0, 0, 2, 7, ROD)
    w.pave('white_concrete')
    w.scatter(['lightning_rod'] * 2 + ['white_wool'] * 2 + ['yellow_concrete'], 90)
    w.pois = [(2, 1, 2)]
    return w


def scrapyard():
    """Heaps of wrecked pylons and cells, bent bars and cut copper, with a rod still standing in each heap."""
    w = Storm(613, paths=roads(613), hills=1.6)
    heaps = 0
    for x, z, r in ((10, -9, 3), (-11, 8, 3.5), (9, 10, 3), (-10, -11, 3), (14, 2, 2.4), (-15, -3, 2.6), (3, -14, 2.6), (-4, 14, 2.4),
                    (13, -2, 2.4), (-13, -5, 2.4), (6, -13, 2.4), (-8, 13, 2.4)):
        if clear_of(w, x, z, r - 0.5):
            y = w.top(x, z)
            w.ball(x, y + 1, z, r, r * 0.7, CUO, holes=0.18)
            w.ball(x + 1, y + 2, z - 1, r * 0.6, r * 0.5, 'raw_iron_block', holes=0.2)
            for _ in range(5):
                bx, bz = x + w.r.randint(-3, 3), z + w.r.randint(-3, 3)
                w.line((bx, y + 2, bz), (bx + w.r.randint(-3, 3), y + 5, bz + w.r.randint(-3, 3)), 'iron_bars')
            w.put(x, y + int(r * 0.7) + 2, z, ROD)
            heaps += 1
    assert heaps >= 4, ('too few heaps fit', heaps)
    w.pave(PAVE)
    w.scatter(['iron_bars', 'chain', GRATE, 'raw_copper_block', 'lightning_rod'], 130)
    w.pois = [(0, 1, 0)]
    return w


def lab():
    """A glass dome over a coil, its ribs of copper; a researcher's bench of iron inside, and a door toward the road."""
    w = Storm(614, paths=roads(614, [(0, 0), (-3, -4), (-6, -8)]), hills=1.0)
    cx, cz = -10, -9
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            for y in range(0, 9):
                d = math.sqrt(dx * dx + dz * dz + y * y)
                x, z = cx + dx, cz + dz
                if d <= 6.2:
                    if y == 0:
                        w.put(x, 0, z, GRATE if (dx + dz) % 2 == 0 else CUT)
                    else:
                        w.clear(x, y, z)
                elif d <= 7.2 and y >= 1:
                    rib = round(math.degrees(math.atan2(dz, dx))) % 45 < 8
                    w.put(x, y, z, CUE if rib else 'glass')
                elif d <= 7.2 and y == 0:
                    w.put(x, 0, z, CUE)
    for dz in (-1, 0, 1):                                                    # the door, on the east side, toward the road
        for dx in range(5, 9):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
            w.put(cx + dx, 0, cz + dz, CUT)
    w.column(cx, cz, 1, 4, CUT)
    for k in (2, 4):
        w.disc(cx, k, cz, 1.6, f'{CUE}_slab[type=bottom]', inner=0.9)
    w.put(cx, 5, cz, 'glowstone')
    w.ball(cx, 5, cz, 1.5, 1.5, 'yellow_stained_glass')
    for dx, dz in ((-4, 2), (-4, 3), (-3, 4), (3, 3), (4, 2)):               # benches of iron
        w.put(cx + dx, 1, cz + dz, 'iron_block')
    for dx, dz in ((-4, -3), (4, -3)):
        w.column(cx + dx, cz + dz, 1, 2, 'iron_bars')
        w.put(cx + dx, 3, cz + dz, BULB)
    w.pave(PAVE)
    w.scatter(SPARK, 80)
    w.pois = [(cx + 3, 1, cz)]
    return w


def battery_stacks():
    """Drums of copper of every height, banded in yellow, standing in rows like cells in a rack."""
    w = Storm(615, paths=roads(615), hills=1.2)
    made = 0
    for x, z, h, r in ((10, -9, 9, 2.4), (13, -4, 6, 2.0), (-11, 8, 11, 2.6), (-8, 12, 7, 2.0), (9, 11, 8, 2.2), (-12, -9, 6, 2.0),
                       (3, -14, 5, 1.8), (-15, 1, 5, 1.8)):
        if clear_of(w, x, z, r + 1) and battery(w, x, z, h, r):
            made += 1
    assert made >= 4, ('too few cells fit', made)
    w.pave(PAVE)
    w.scatter(SPARK, 90)
    w.pois = [(0, 1, 0)]
    return w


PIECES = [camp, thunderhead, pylon_field, generator, static_meadow, tesla_coils, needle_hill, crystal_hollow, struck_forest, magnet_quarry,
          glass_dunes, storm_cloud, scrapyard, lab, battery_stacks]

if __name__ == '__main__':
    write('electric', PIECES)
