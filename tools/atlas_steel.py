"""The fifteen islands a Steel expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/steel/<name>.nbt. Run `python tools/atlas_steel.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A lit industrial yard under the night sky:
smooth stone and andesite, iron, gray and white concrete, iron bars and chain, sea lanterns glowing in every frame. Nothing here holds items and
nothing burns; there are no furnaces, anvils or other blocks that open a screen, and no ores. The finale is the Steel Citadel, a riveted tower
with a stair up its flank to the ledge where the boss waits, a mast and a ring of lamps on top."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# bars, chains and rods are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'chain', 'lightning_rod', 'rail', 'end_rod')

ROCK = ['andesite', 'stone', 'polished_andesite', 'tuff']
PAVE = 'gray_concrete'
LAMP = 'sea_lantern'
IRON, SMOOTH, LGRAY, GRAY, WHITE = 'iron_block', 'smooth_stone', 'light_gray_concrete', 'gray_concrete', 'white_concrete'
DECOR = ['stone_slab[type=bottom]'] * 3 + ['smooth_stone_slab[type=bottom]'] * 2 + ['andesite_slab[type=bottom]'] * 2 + ['andesite_wall'] * 2 + ['lantern']
GROUND = {'smooth_stone', 'andesite', 'stone', 'polished_andesite', 'tuff', 'light_gray_concrete', 'gray_concrete', 'iron_block', 'polished_deepslate',
          'deepslate_tiles', 'stone_bricks', 'coarse_dirt', 'dirt', 'white_concrete', 'black_concrete', 'orange_concrete', 'blue_concrete'}


class Works(Island):
    """A Grass island's machinery on plate and concrete."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'smooth_stone')
        kw.setdefault('soil', 'andesite')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def pad(w, x0, x1, z0, z1, floor, height=9):
    """Level a site: a floor at ground level, and nothing above it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:                                       # never past the island's own edge, where the unseen fence stands
                continue
            w.put(x, 0, z, floor)
            for y in range(1, height + 1):
                w.clear(x, y, z)


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in."""
    for x, y, z in w.pois:
        if y == 1:
            w.clear(x, y, z)
            w.clear(x, y + 1, z)


def sites(w, n, r, span=13, tries=500, apart=0.0):
    """Up to n spots of radius r that leave the roads and docks free, none closer than {apart} to another."""
    out = []
    for _ in range(tries):
        if len(out) >= n:
            break
        x, z = w.r.randint(-span, span), w.r.randint(-span, span)
        if math.hypot(x, z) + r <= span + 2 and clear_of(w, x, z, r) and all(math.hypot(x - a, z - b) >= r + c + apart for a, b, c in out):
            out.append((x, z, r))
    return out


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a small robot on a plinth, and the way home behind them."""
    w = Works(1301, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'gray_wool'), (10, -9, 'light_gray_wool'), (-11, 8, 'white_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='andesite_wall', light=LAMP)
    w.column(4, -9, 1, 2, SMOOTH)                                            # a robot on a plinth
    w.put(4, 3, -9, IRON)
    w.put(4, 4, -9, IRON)
    w.put(4, 5, -9, SMOOTH)
    w.put(4, 5, -8, LAMP)
    w.put(3, 4, -9, 'iron_bars')
    w.put(5, 4, -9, 'iron_bars')
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'stone_bricks' if z > 9 else LGRAY)
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two iron posts at the south end
        w.column(x, 14, 1, 4, IRON)
        w.put(x, 5, 14, LAMP)
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def citadel():
    """A riveted tower with a stair up its flank to the ledge where the boss waits, a mast on top and a ring of lamps."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Works(1302, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 40):
        rr = max(3.0, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    edge = rr - math.hypot(dx, dz) < 1.0
                    w.put(dx, y, dz, IRON if y % 6 in (0, 1) else (SMOOTH if edge and (dx + dz + y) % 4 == 0 else LGRAY))
    for y in (12, 24, 33):                                                   # a ring of lamps round the tower
        for a in range(0, 360, 45):
            t = math.radians(a)
            rr = max(3.0, 5.6 - y * 0.06) + 1
            w.put(round(rr * math.cos(t)), y, round(rr * math.sin(t)), LAMP)
    w.disc(0, 40, 0, 5.6, 'smooth_stone_slab[type=bottom]')
    w.column(0, 0, 41, 52, 'iron_bars')
    w.put(0, 53, 0, 'lightning_rod')
    w.put(0, 52, 1, LAMP)
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='smooth_stone', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, IRON if d < 6 else SMOOTH)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, SMOOTH)
                w.put(x, 16, z, 'andesite_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, LAMP)
    w.line((0, 9, 0), (bx - 2, 14, bz), SMOOTH, 1)
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    keep_clear(w)
    return w


def gear_works():
    """Cogwheels standing on their edges, big enough to walk under, their teeth round the rim and their spokes in iron."""
    w = Works(1303, paths=roads(1303), hills=1.0)
    w.scatter(DECOR, 90)
    made = 0
    for x, z, r in sites(w, 3, 4.2, span=12, apart=1.5):
        cy = 5
        for ang in range(0, 360, 5):
            a = math.radians(ang)
            w.put(x + round(4 * math.cos(a)), cy + round(4 * math.sin(a)), z, IRON)
        for ang in range(0, 360, 30):
            a = math.radians(ang)
            w.put(x + round(5 * math.cos(a)), cy + round(5 * math.sin(a)), z, IRON)
            w.put(x + round(5 * math.cos(a)), cy + round(5 * math.sin(a)), z + 1, IRON)
        for ang in range(0, 360, 60):
            a = math.radians(ang)
            w.line((x, cy, z), (x + round(4 * math.cos(a)), cy + round(4 * math.sin(a)), z), SMOOTH, 1)
        w.column(x, z, 1, cy, SMOOTH)
        w.put(x, cy, z + 1, LAMP)
        made += 1
    assert made >= 2, ('too few gears fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def foundry():
    """A paved yard with a crucible of black stone brimming orange, chimneys of gray concrete and a row of moulds."""
    w = Works(1304, paths=roads(1304, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    cx, cz = 11, -9
    pad(w, cx - 6, cx + 6, cz - 6, cz + 6, PAVE, height=16)
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            d = math.hypot(dx, dz)
            if 2.2 < d <= 3.2:
                for y in range(1, 4):
                    w.put(cx + dx, y, cz + dz, 'blackstone')
            elif d <= 2.2:
                w.put(cx + dx, 1, cz + dz, 'blackstone')
                w.put(cx + dx, 2, cz + dz, 'orange_concrete')
    for sx, sz, h in ((-5, -5, 14), (5, -5, 11), (-5, 5, 12)):               # chimneys
        w.column(cx + sx, cz + sz, 1, h, GRAY)
        w.put(cx + sx, h + 1, cz + sz, 'iron_bars')
    for k in range(4):                                                       # moulds along the south edge
        w.put(cx - 4 + k * 2, 1, cz + 5, 'smooth_stone_slab[type=bottom]')
    w.pave(PAVE)
    w.pois = [(cx - 8, 1, cz)]
    keep_clear(w)
    return w


def rail_yard():
    """Parallel lines of track on smooth stone beds, buffers at their ends and a signal lamp on a pole at each switch."""
    w = Works(1305, paths=roads(1305), hills=0.8)
    w.scatter(DECOR, 60)
    for z in (-12, -8, 8, 12):
        for x in range(-14, 15):
            if (x, z) not in w.road and (x, z) in w.ground:
                w.put(x, 0, z, SMOOTH)
                w.put(x, 1, z, 'rail')
        for x in (-14, 14):
            if (x, z) in w.ground:
                w.put(x, 1, z, IRON)
                w.put(x, 2, z, LAMP)
    for x, z in ((-6, -10), (6, 10), (-6, 10), (6, -10)):
        if (x, z) in w.ground and clear_of(w, x, z, 0.6):
            w.column(x, z, 1, 4, 'andesite_wall')
            w.put(x, 5, z, LAMP)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def radar_station():
    """A dish of iron rings on a white mast, a low hut at its foot, and a lightning rod to catch whatever the sky sends."""
    w = Works(1306, paths=roads(1306, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    cx, cz = 11, -9
    pad(w, cx - 5, cx + 5, cz - 5, cz + 5, PAVE, height=18)
    w.column(cx, cz, 1, 9, WHITE)
    for k, r in enumerate((4.6, 3.8, 2.8, 1.8)):                             # the dish, a shallow bowl facing up and out
        w.disc(cx, 10 + k, cz, r, IRON if k % 2 else SMOOTH, inner=r - 1.2 if k < 3 else -1.0)
    w.put(cx, 12, cz, 'lightning_rod')
    w.column(cx, cz, 13, 15, 'iron_bars')
    w.put(cx, 16, cz, LAMP)
    hx, hz = cx - 3, cz + 3                                                  # the hut, at the mast's foot
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for y in range(1, 4):
                if abs(dx) == 2 or abs(dz) == 2:
                    if not (dx == -2 and dz == 0 and y < 3):
                        w.put(hx + dx, y, hz + dz, LGRAY)
                elif y == 3:
                    w.put(hx + dx, y, hz + dz, LGRAY)
    w.pave(PAVE)
    w.pois = [(cx - 7, 1, cz)]
    keep_clear(w)
    return w


def crane_dock():
    """A gantry crane over stacks of shipping containers in orange, blue and white, a hook swinging on its chain."""
    w = Works(1307, paths=roads(1307, [(0, 0), (4, -5), (8, -9)]), hills=0.8)
    w.scatter(DECOR, 80)
    x0, x1, z0, z1 = 5, 17, -14, -6
    pad(w, x0, x1, z0, z1, PAVE, height=14)
    for sz in (z0 + 1, z1 - 1):                                              # the two legs of the gantry
        for sx in (x0 + 1, x1 - 1):
            w.column(sx, sz, 1, 11, IRON)
    for z in range(z0 + 1, z1):
        w.put(x0 + 1, 12, z, IRON)
        w.put(x1 - 1, 12, z, IRON)
    for x in range(x0 + 1, x1):
        w.put(x, 12, z0 + 1, IRON)
        w.put(x, 12, z1 - 1, IRON)
    cz = (z0 + z1) // 2
    w.column(x0 + 6, cz, 8, 11, 'chain')
    w.put(x0 + 6, 7, cz, IRON)
    for cx2, base, col in ((x0 + 3, 1, 'orange_concrete'), (x0 + 9, 1, 'blue_concrete'), (x0 + 9, 3, 'white_concrete')):
        for dx in range(0, 3):
            for dz in range(-1, 1):
                for y in range(base, base + 2):
                    w.put(cx2 + dx, y, cz + dz - 2, col)
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, cz)]
    keep_clear(w)
    return w


def turbine_field():
    """Wind turbines on white masts, three blades each, turning slowly if you stare long enough, and a lamp at every hub."""
    w = Works(1308, paths=roads(1308), hills=1.0)
    w.scatter(DECOR, 90)
    made = 0
    for x, z, r in sites(w, 4, 3.4, span=13, apart=1.0):
        w.column(x, z, 1, 10, WHITE)
        w.put(x, 11, z, LAMP)
        for k in range(3):
            a = math.radians(90 + k * 120 + 15)
            w.line((x, 11, z + 1), (x + round(5 * math.cos(a)), 11 + round(5 * math.sin(a)), z + 1), WHITE, 1)
        made += 1
    assert made >= 3, ('too few turbines fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def bunker():
    """A half-buried dome of gray concrete with a hatch of iron on top, a ramp leading down to a door, and lamps on the ramp."""
    w = Works(1309, paths=roads(1309, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    cx, cz = 11, -9
    for dx in range(-6, 7):
        for dz in range(-6, 7):
            for y in range(0, 6):
                d = math.sqrt(dx * dx + dz * dz + y * y)
                if 4.4 <= d <= 5.6 and (cx + dx, cz + dz) in w.ground:
                    w.put(cx + dx, y, cz + dz, GRAY if (dx + dz + y) % 5 else LGRAY)
                elif d < 4.4 and (cx + dx, cz + dz) in w.ground:
                    if y == 0:
                        w.put(cx + dx, y, cz + dz, SMOOTH)
                    else:
                        w.clear(cx + dx, y, cz + dz)
    for dz in (-1, 0, 1):                                                    # the door, on the west side
        for dx in range(-6, -3):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
    w.put(cx, 5, cz, IRON)
    w.put(cx, 6, cz, 'iron_bars')
    for k in (-1, 1):
        w.put(cx - 6, 3, cz + k * 2, LAMP)
    w.pave(PAVE)
    w.pois = [(cx - 8, 1, cz)]
    keep_clear(w)
    return w


def pipe_maze():
    """Pipes of light gray concrete run over and round each other, with a valve of lamp at every crossing, and gaps to walk through."""
    w = Works(1310, paths=roads(1310), hills=0.8)
    w.scatter(DECOR, 60)
    for z in (-11, -5, 5, 11):
        for x in range(-14, 15):
            if (x, z) in w.ground and (x, z) not in w.road and (x, z + 1) not in w.road:
                w.put(x, 1, z, LGRAY)
                w.put(x, 2, z, LGRAY)
                if x % 6 == 0:
                    w.put(x, 3, z, LAMP)
    for x in (-11, 11):
        for z in range(-14, 15):
            if (x, z) in w.ground and (x, z) not in w.road and (x + 1, z) not in w.road:
                w.put(x, 4, z, LGRAY)
                w.put(x, 5, z, LGRAY)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def solar_field():
    """Rows of dark panels on iron posts, tilted to the sky, a white inverter hut at the end of each row."""
    w = Works(1311, paths=roads(1311), hills=0.8)
    w.scatter(DECOR, 50)
    for z in (-12, -8, 8, 12):
        for x in range(-13, 14, 3):
            if all((x + k, z + dz) in w.ground and (x + k, z + dz) not in w.road for k in range(0, 3) for dz in (0, 1)):
                w.put(x, 1, z, IRON)
                w.put(x + 2, 1, z, IRON)
                for k in range(3):
                    w.put(x + k, 2, z, 'black_concrete')
                    w.put(x + k, 3, z + 1, 'blue_concrete')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def searchlight_tower():
    """A lattice tower of iron bars and chain, four legs braced with iron, a platform with a great lamp and a rail round it."""
    w = Works(1312, paths=roads(1312, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    cx, cz = 11, -9
    for sx in (-2, 2):
        for sz in (-2, 2):
            w.column(cx + sx, cz + sz, 1, 14, IRON)
    for y in (4, 8, 12):
        for k in range(-2, 3):
            w.put(cx + k, y, cz - 2, 'iron_bars')
            w.put(cx + k, y, cz + 2, 'iron_bars')
            w.put(cx - 2, y, cz + k, 'iron_bars')
            w.put(cx + 2, y, cz + k, 'iron_bars')
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            w.put(cx + dx, 15, cz + dz, SMOOTH)
    w.ball(cx, 17, cz, 1.6, 1.4, LAMP)
    w.pave(PAVE)
    w.pois = [(cx - 6, 1, cz)]
    keep_clear(w)
    return w


def robot_yard():
    """Great machines lying where they fell: a torso of iron, a head of smooth stone with lamp eyes, arms and legs strewn about."""
    w = Works(1313, paths=roads(1313), hills=1.0)
    w.scatter(DECOR, 90)
    made = 0
    for x, z, r in sites(w, 3, 4.0, span=12, apart=1.0):
        for dx in range(-2, 3):
            for dz in range(-1, 2):
                for y in range(1, 3):
                    w.put(x + dx, y, z + dz, IRON if (dx + dz + y) % 3 else SMOOTH)
        w.ball(x + 4, 2, z, 1.6, 1.4, SMOOTH)
        w.put(x + 5, 2, z - 1, LAMP)
        w.put(x + 5, 2, z + 1, LAMP)
        w.line((x - 2, 2, z), (x - 5, 1, z + 2), IRON, 1)
        made += 1
    assert made >= 2, ('too few machines fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def suspension_span():
    """The towers and cables of a bridge nobody finished: two pylons, chains drawn in a sag between them, a deck stopping short."""
    w = Works(1314, paths=roads(1314), hills=1.0)
    w.scatter(DECOR, 70)
    z0 = -9
    for sx in (-10, 10):
        for dz in (-1, 0, 1):
            for y in range(1, 14):
                if (sx, z0 + dz) not in w.road:
                    w.put(sx, y, z0 + dz, IRON if y % 4 else LAMP)
    for dz in (-1, 1):
        prev = None
        for x in range(-10, 11):
            y = 13 - round(9 * (1 - (x / 10.0) ** 2))
            if prev is not None:
                w.line((x - 1, prev, z0 + dz), (x, y, z0 + dz), 'chain', 1)
            prev = y
    for x in range(-9, 0):
        if (x, z0) not in w.road:
            w.put(x, 5, z0, SMOOTH)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def boiler_room():
    """Boilers laid on their sides, rings of iron round them and gauges that glow, joined by pipes and a stair of smooth stone."""
    w = Works(1315, paths=roads(1315, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    x0, x1, z0, z1 = 7, 18, -14, -6
    pad(w, x0 - 1, x1 + 1, z0 - 1, z1 + 1, PAVE, height=8)
    for k, tz in enumerate((z0 + 2, z1 - 2)):
        for x in range(x0 + 1, x1):
            for dz in range(-2, 3):
                for y in range(1, 6):
                    d = math.hypot(dz, y - 3)
                    if 1.4 <= d <= 2.4:
                        w.put(x, y, tz + dz, IRON if (x - x0) % 4 == 0 else LGRAY)
        w.put(x0 + 3, 4, tz - 2, LAMP)
        w.put(x1 - 3, 4, tz - 2, LAMP)
    for x in range(x0 + 2, x1 - 1, 3):
        w.line((x, 6, z0 + 2), (x, 6, z1 - 2), IRON, 1)
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, (z0 + z1) // 2)]
    keep_clear(w)
    return w


PIECES = [camp, citadel, gear_works, foundry, rail_yard, radar_station, crane_dock, turbine_field, bunker, pipe_maze, solar_field, searchlight_tower,
          robot_yard, suspension_span, boiler_room]

if __name__ == '__main__':
    write('steel', PIECES)
