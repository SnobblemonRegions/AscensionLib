"""The fifteen islands a Fire expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/fire/<name>.nbt. Run `python tools/atlas_fire.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. Lava here is scenery (fire damage is
off on the atlas worlds), but no road runs through it and nothing that burns stands near it (atlas_islands.fire_safe). The finale is the
Caldera, a volcano with a stair up its flank to the ledge where the boss waits."""
import math

from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import fire_safe, lamp, noise

ROCK = ['blackstone', 'basalt', 'netherrack']
RUBBLE = ['blackstone_slab[type=bottom]'] * 5 + ['basalt'] * 2 + ['blackstone_wall', 'magma_block']
ROOTS = ['crimson_roots'] * 6 + ['crimson_fungus', 'nether_sprouts']
PAVE = 'polished_basalt'
STEM, WART = 'crimson_stem', 'nether_wart_block'
BRICK = 'polished_blackstone_brick'


class Ember(Island):
    """A Grass island's machinery on black ground."""
    SOFT = {'blackstone', 'basalt', 'smooth_basalt', 'netherrack', 'soul_soil', 'crimson_nylium'}
    LIQUIDS = ('water', 'lava')

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'blackstone')
        kw.setdefault('soil', 'basalt')
        kw.setdefault('rocks', ROCK)
        super().__init__(seed, **kw)


def lava(w, x, z, r, depth=2, bed='magma_block', edge='basalt', road_ok=False):
    """A pool of lava flush with the ground."""
    assert road_ok or all(math.hypot(x - a, z - b) > r + 1.2 for a, b in w.road), ('lava on a road', x, z)
    before = {k for k, v in w.items() if v == 'water'}
    w.pool(x, z, r, depth, y=0, bed=bed, edge=edge)
    for k, v in list(w.items()):
        if v == 'water' and k not in before:
            w[k] = 'lava'


def spire(w, x, z, h, r=2.6, core='obsidian', skin='basalt'):
    """A tapering column of dark rock, veined with something harder."""
    for y in range(-2, h + 1):
        rr = max(0.7, r * (1 - y / (h + 3)))
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                if (x + dx, z + dz) in w.road:                                   # a road is never built over
                    continue
                if math.hypot(dx, dz) <= rr + (noise(x + dx + y, z + dz, 5, 2) - 0.5) * 0.9:
                    w.put(x + dx, y, z + dz, core if (y + dx + dz) % 6 == 0 else skin)


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lanterns, a campfire ring, and the way home behind them."""
    w = Ember(401, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'orange_wool'), (10, -9, 'gray_wool'), (-11, 8, 'red_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='polished_blackstone_brick_wall')
    for x, z in ((7, 6), (-7, -6)):
        w.put(x, 1, z, 'campfire')
        for dx, dz in ((2, 0), (-2, 0), (0, 2), (0, -2)):
            w.put(x + dx, 1, z + dz, 'basalt')
    w.column(3, -8, 1, 2, 'polished_blackstone_brick_wall')
    w.put(3, 3, -8, 'crimson_planks')
    w.grove(7, kinds=((STEM, WART),), clear=((0, 6, 11), (-10, -8, 5), (10, -9, 5), (-11, 8, 5)))
    w.pave(PAVE)
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'polished_blackstone_bricks' if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    w.scatter(RUBBLE, 90)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def caldera():
    """The volcano: a stair winds up its flank to a ledge where the boss waits, over a crater of lava."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Ember(402, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 41):
        rr = max(3.2, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    n = noise(dx + y, dz, 9, 3)
                    w.put(dx, y, dz, 'magma_block' if n > 0.94 else 'basalt' if n > 0.45 else 'blackstone')
    for y in range(36, 42):                                                  # the crater, with its lava standing below the rim
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= 2.4:
                    w.clear(dx, y, dz) if y > 38 else w.put(dx, y, dz, 'lava')
                elif math.hypot(dx, dz) <= 3.6 and y > 39:
                    w.put(dx, y, dz, 'obsidian')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='crimson')
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'obsidian' if d < 6 else 'polished_blackstone_bricks')
                for y in range(16, 22):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, 'polished_blackstone_bricks')
                w.put(x, 16, z, 'polished_blackstone_brick_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, 'soul_lantern')
    w.line((0, 9, 0), (bx - 2, 14, bz), 'basalt', 1)
    for a in range(0, 360, 60):                                              # spurs of rock reaching out from the chimney
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 30, 0), (ex, 36, ez), 'basalt')
        w.ball(ex, 37, ez, 4, 2.5, 'blackstone', holes=0.1)
        if a % 120 == 0:
            w.column(ex, ez, 31, 33, 'chain')
            w.put(ex, 30, ez, 'soul_lantern')
    w.scatter(RUBBLE, 90)
    w.pois = [(bx, 16, bz)]
    return w


def obsidian_spires():
    """Glassy black spires of every height, with a road winding between them."""
    w = Ember(403, paths=roads(403), hills=2.2)
    made = 0
    for x, z, h in ((10, -9, 17), (-11, 8, 22), (9, 10, 12), (-10, -11, 19), (14, 3, 9), (-15, -3, 10), (4, -14, 8), (-3, 14, 8)):
        if clear_of(w, x, z, 1.6):
            spire(w, x, z, h, r=2.4 + h / 14)
            made += 1
            for k in range(3):                                               # crying obsidian where the rock weeps
                w.put(x + w.r.choice((-1, 1)), h // 3 + k, z + w.r.choice((-1, 1)), 'crying_obsidian')
    assert made >= 5, ('too few spires fit', made)
    w.pave(PAVE)
    w.scatter(RUBBLE, 140)
    w.pois = [(0, 1, 0)]
    return w


def lava_lake():
    """A lake of lava with a causeway across it to an island of rock at its heart."""
    w = Ember(404, paths=roads(404), hills=1.0)
    lava(w, 0, 0, 10, 3, road_ok=True)
    for x, z in w.road:                                                      # the causeway, flush with the shore
        if w.get((x, 0, z)) == 'lava':
            w.put(x, 0, z, PAVE)
            w.put(x, -1, z, 'basalt')
            for y in range(1, 4):
                w.clear(x, y, z)
    w.disc(0, 0, 0, 3.4, 'polished_blackstone_bricks')
    for x, z in ((-5, -5), (5, -5), (-5, 5), (5, 5)):                        # obsidian posts standing in the lava
        if w.get((x, 0, z)) == 'lava':
            w.column(x, z, -2, 4, 'obsidian')
            w.put(x, 5, z, 'soul_lantern')
    w.put(0, 1, 0, 'soul_campfire')
    w.put(0, 1, 2, 'polished_blackstone_brick_wall')
    w.pave(PAVE)
    w.scatter(RUBBLE, 110)
    w.pois = [(1, 1, 1)]
    return w


def old_forge():
    """A ruined smithy: broken walls, an anvil, a crucible of lava in a cauldron, and a chimney still standing."""
    w = Ember(405, paths=roads(405, [(0, 0), (4, 6), (7, 10)]), hills=1.6)
    x0, x1, z0, z1 = 7, 16, 6, 14
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            w.put(x, 0, z, 'polished_blackstone_bricks' if not edge else 'polished_blackstone_bricks')
            for y in range(1, 8):
                w.clear(x, y, z)
            if edge and not (x == x0 and 9 <= z <= 11):                      # the door, on the west wall
                n = noise(x * 3, z * 3, 21, 3)
                for y in range(1, 5):
                    if n + (4 - y) * 0.12 > 0.35:
                        w.put(x, y, z, 'cracked_polished_blackstone_bricks' if n > 0.6 else 'polished_blackstone_bricks')
                if z in (z0, z1) and x % 3 == 0 and w.get((x, 2, z)):
                    w.put(x, 2, z, 'iron_bars')
    for x in range(x0 + 1, x1):                                              # half a roof
        for z in range(z0 + 1, z1):
            if x > 11 and noise(x, z, 33, 2) > 0.3:
                w.put(x, 5, z, 'blackstone_slab[type=top]')
    for k in range(1, 9):
        w.put(x1 - 1, k, z0 + 1, 'polished_blackstone_bricks')                        # the chimney
    w.put(x1 - 1, 9, z0 + 1, 'blackstone_wall')
    w.put(x1 - 2, 1, z0 + 2, 'anvil[facing=east]')
    w.put(x1 - 2, 1, z0 + 4, 'lava_cauldron')
    w.put(x1 - 2, 1, z0 + 5, 'grindstone[face=floor,facing=west]')
    w.put(x1 - 2, 1, z1 - 1, 'smithing_table')
    w.put(x0 + 2, 1, z1 - 1, 'lava_cauldron')
    w.put(x0 + 3, 1, z1 - 1, 'cauldron')
    w.put(x0 + 3, 4, z0 + 3, 'chain')
    w.put(x0 + 3, 3, z0 + 3, 'soul_lantern')
    w.pave(PAVE)
    w.scatter(RUBBLE, 110)
    w.pois = [(11, 1, 10)]
    return w


def ember_grove():
    """A wood of crimson trees on red ground, with a glade of shroomlight."""
    w = Ember(406, paths=roads(406, [(0, 0), (5, 5), (9, 9)]), top='crimson_nylium', soil='netherrack', hills=2.2)
    w.disc(9, 0, 9, 4, 'soul_soil')
    for a in range(0, 360, 60):
        x, z = 9 + round(5 * math.cos(math.radians(a))), 9 + round(5 * math.sin(math.radians(a)))
        if w.top(x, z) is not None and w.free(x, z, 1):
            w.put(x, w.top(x, z) + 1, z, 'shroomlight')
    w.put(9, 1, 9, 'soul_campfire')
    w.grove(46, kinds=((STEM, WART),), h=(5, 9), r=(2, 4), clear=((9, 9, 7),), apart=4)
    w.pave(PAVE)
    w.scatter(ROOTS, 200, on={'crimson_nylium'})
    w.pois = [(9, 1, 9)]
    return w


def ash_dunes():
    """Grey dunes with the tops of buried pillars and arches standing out of them."""
    w = Ember(407, paths=roads(407), top='light_gray_concrete_powder', soil='gray_concrete_powder', rocks=['basalt'], hills=3.0)
    w.SOFT = set(Ember.SOFT) | {'light_gray_concrete_powder', 'gray_concrete_powder'}
    for x, z, h in ((9, -9, 6), (-10, 9, 7), (11, 9, 5), (-9, -10, 6), (14, -2, 4), (-14, 3, 5)):
        if clear_of(w, x, z, 1.5):
            for y in range(-2, h):
                w.put(x, y, z, 'polished_basalt' if y % 3 else 'basalt')
                w.put(x + 1, y, z, 'polished_basalt')
    for x, z in ((6, -13), (-12, -6)):                                       # a half-buried arch
        if clear_of(w, x, z, 2.5):
            for y in range(-2, 5):
                for k in (-3, 3):
                    w.put(x + k, y, z, 'polished_basalt')
            for k in range(-3, 4):
                w.put(x + k, 5, z, 'basalt')
    w.scatter(['bone_block'] * 3 + ['basalt', 'blackstone_slab[type=bottom]'], 120)
    w.pave('smooth_basalt')
    w.pois = [(0, 1, 0)]
    return w


def magma_terraces():
    """Steps of black rock, each rimmed with magma, climbing to a ring of obsidian posts."""
    w = Ember(408, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], r=20, hills=0.0)
    for x in range(-11, 12):
        for z in range(-11, 12):
            d = max(abs(x), abs(z))
            level = 3 if d <= 4 else 2 if d <= 7 else 1 if d <= 10 else 0
            for y in range(1, level + 1):
                w.put(x, y, z, 'basalt' if y == level else 'magma_block' if d % 3 == 1 else 'blackstone')
    w.pave(PAVE)
    for i in range(4, 11):                                                   # the steps up each side
        s = 1 + min(3.0, (10 - i) * 0.5)
        for k in (0, 1):
            for x, z in ((k, -i), (k, i), (-i, k), (i, k)):
                w.deck(x, z, s, BRICK)
    for x, z in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.column(x, z, 4, 7, 'obsidian')
        w.put(x, 8, z, 'soul_lantern')
    w.put(0, 4, 0, 'crying_obsidian')
    w.put(0, 5, 0, 'campfire')
    w.scatter(RUBBLE, 100, on={'blackstone', 'basalt'}, within=15)
    w.pois = [(2, 4, 2)]
    return w


def fossil_pit():
    """The bones of something enormous, half out of the ash: a ribcage to walk through, and its skull."""
    w = Ember(409, paths=roads(409, [(0, 0), (-4, -3), (-8, -6)]), top='soul_soil', soil='basalt', hills=1.6)
    zc = 11
    for x in range(-7, 9, 3):                                                # the ribs, arching over the road
        for t in range(0, 181, 6):
            z = zc + round(5.5 * math.cos(math.radians(t)))
            y = round(5.5 * math.sin(math.radians(t)))
            if (x, z) not in w.road and (x + 1, z) not in w.road and w.get((x, y + 1, z)) is None:
                w.put(x, y + 1, z, 'bone_block')
    for x in range(-8, 10):
        w.put(x, 7, zc, 'bone_block')
    w.ball(-12, 4, -9, 4.2, 3.2, 'bone_block')                               # the skull
    for dx in (-2, 2):
        w.put(-12 + dx, 4, -9 + 3, 'blackstone')
    w.pave(PAVE)
    w.scatter(['bone_block'] * 2 + RUBBLE, 120)
    w.pois = [(-8, 1, -6)]
    return w


def burnt_ruins():
    """Blackened halls, with arches, a lava well, and hanging lanterns."""
    w = Ember(410, hills=1.8)
    w.disc(0, 0, 0, 10, 'polished_blackstone_bricks')
    for x in range(-10, 11):
        for z in range(-10, 11):
            if w.get((x, 0, z)) == 'polished_blackstone_bricks':
                n = noise(x, z, 77, 3)
                w.put(x, 0, z, 'cracked_polished_blackstone_bricks' if n < 0.35 else 'polished_blackstone_bricks' if n < 0.75 else 'blackstone')
                for y in range(1, 6):
                    w.clear(x, y, z)
    for x, z, h in ((-9, -4, 6), (-9, 4, 6), (9, -4, 6), (9, 4, 3), (-4, -9, 5), (4, -9, 5), (-4, 9, 2), (4, 9, 6)):
        w.column(x, z, 1, h, 'polished_blackstone_bricks')
    for z in range(-4, 5):
        w.put(-9, 7, z, 'blackstone_wall' if z % 3 == 0 else 'polished_blackstone_bricks')
    for x in range(-4, 5):
        w.put(x, 6, -9, 'polished_blackstone_bricks' if x % 2 else 'polished_blackstone_bricks')
    for x in range(-1, 2):
        for z in range(-1, 2):
            w.put(x + 5, 1, z + 5, 'blackstone')
    w.put(5, 1, 5, 'lava')
    for x, z in ((-9, -4), (4, 9)):
        w.put(x, 7, z, 'soul_lantern')
    w.grove(8, kinds=((STEM, WART),), clear=((0, 0, 12),))
    w.pave(PAVE)
    w.scatter(RUBBLE, 150)
    w.pois = [(3, 1, 3)]
    return w


def glow_caverns():
    """A black mound with tunnels right through it and a chamber lit by shroomlight."""
    w = Ember(411, paths=[[(0, -D), (0, D)], [(-D, 0), (D, 0)]], hills=0.8, depth=18)
    for x in range(-14, 15):
        for z in range(-14, 15):
            d = math.hypot(x, z)
            if d > 13.5:
                continue
            high = round(11 * (1 - (d / 14) ** 2) + (noise(x, z, 8, 4) - 0.5) * 2)
            for y in range(1, high + 1):
                w.put(x, y, z, 'blackstone' if y == high else 'basalt' if y == high - 1 else ('blackstone', 'tuff', 'basalt')[int(noise(x + y, z - y, 9, 3) * 2.99)])
    for x in range(-19, 20):
        for z in range(-19, 20):
            room = math.hypot(x, z) <= 6.5
            if not (room or -1 <= x <= 2 or -1 <= z <= 2) or math.hypot(x, z) > 14:
                continue
            roof = 6 - int(math.hypot(x, z) / 3) if room else 4
            for y in range(1, max(roof, 3) + 1):
                w.clear(x, y, z)
            if (x, z) in w.ground:
                w.put(x, 0, z, 'basalt' if noise(x, z, 12, 3) > 0.5 else 'blackstone')
    lava(w, -4, -4, 2, 1, edge='magma_block')
    for x, y, z in ((-3, 6, 2), (3, 6, -2), (0, 7, 0), (-6, 3, -3), (5, 4, 4)):
        w.put(x, y, z, 'shroomlight')
    for x, z in ((0, -10), (0, 10), (-10, 0), (10, 0)):
        w.put(x + (1 if x == 0 else 0), 4, z + (1 if z == 0 else 0), 'glowstone')
    for x, z in ((4, 3), (-3, 5), (5, -3), (-5, 1)):
        if w.get((x, 0, z)) in ('basalt', 'blackstone'):
            w.put(x, 1, z, 'blackstone_wall' if x > 0 else 'basalt')
    w.pave(PAVE)
    w.scatter(RUBBLE, 70)
    w.pois = [(3, 1, 3)]
    return w


def cinder_chasm():
    """A river of lava in a cleft across the island: cross by the bridge, or take the stair down to the ledge."""
    w = Ember(412, paths=[[(0, -D), (6, -10), (7, -7)], [(D, 0), (11, -3), (7, -7)], [(0, D), (-6, 10), (-7, 7)],
                          [(-D, 0), (-11, 3), (-7, 7)]], hills=1.8, depth=15)
    for x, z in list(w.ground):
        e = abs(x - z) / 1.414
        if e > 5:
            continue
        floor = -6 if e <= 3 else -4
        for y in range(floor + 1, 12):
            w.clear(x, y, z)
        w.put(x, floor, z, 'lava' if e <= 3 else 'basalt')
        for y in range(floor - 3, floor):
            w.put(x, y, z, 'blackstone')
        w.ground[(x, z)] = floor
    for s in range(-9, 10):                                                  # the bridge, straight across the cleft
        for k in (-1, 0, 1):
            x, z = (s + 1) // 2 + k, -(s // 2) + k
            w.deck(x, z, 1.0, 'crimson')
        for k in (-2, 2):
            x, z = (s + 1) // 2 + k, -(s // 2) + k
            if abs(x - z) / 1.414 <= 5:
                w.put(x, 0, z, 'crimson_planks')
                w.put(x, 1, z, 'crimson_fence')
    stair = ((-2, -9), (-2, -8), (-1, -8), (-1, -7), (0, -7), (0, -6), (1, -6), (1, -5), (2, -5))
    for i, (x, z) in enumerate(stair):
        w.deck(x, z, 1 - i * 0.5, 'crimson')
    for x, z in ((-2, -10), (-2, -9)):
        for y in range(1, 4):
            w.clear(x, y, z)
    for x, z in ((6, 2), (-3, 3), (10, 7), (-6, -13)):
        y = w.top(x, z)
        if y is not None:
            w.put(x, y + 1, z, 'shroomlight' if y < 0 else 'blackstone')
    w.grove(10, kinds=((STEM, WART),), clear=((0, 0, 9),))
    w.pave(PAVE)
    w.scatter(RUBBLE, 120)
    w.pois = [(4, -3, -1), (3, -3, -3)]
    return w


def brazier_tower():
    """A tower of black brick with a stair round it, and a great brazier burning on the roof."""
    w = Ember(413, paths=[[(0, -D), (0, -7), (-7, -7), (-7, 7), (0, 7), (0, D)], [(-D, 0), (-7, 0)], [(D, 0), (7, 0), (7, 7), (0, 7)],
                          [(0, -7), (7, -7), (7, 0)]], hills=2.0)
    for x in range(-3, 4):
        for z in range(-3, 4):
            post = abs(x) == 3 and abs(z) in (0, 3) or abs(z) == 3 and x == 0
            if abs(x) == 3 or abs(z) == 3:
                for y in range(1, 12):
                    w.put(x, y, z, 'basalt' if post else 'polished_blackstone_bricks')
            w.put(x, 12, z, 'polished_blackstone_bricks')
    ring = [(x, 4) for x in range(0, 5)] + [(4, z) for z in range(3, -5, -1)] + [(x, -4) for x in range(3, -5, -1)] \
        + [(-4, z) for z in range(-3, 5)] + [(x, 4) for x in range(-3, 0)]
    for i, (x, z) in enumerate(ring):
        s = 1 + min(12, i * 0.5)
        outer = (x + (x > 3) - (x < -3), z + (z > 3) - (z < -3))
        for a, b in ((x, z), outer):
            w.deck(a, b, s, BRICK)
    for x in range(-3, 4):
        for z in range(-3, 4):
            if (abs(x) == 3 or abs(z) == 3) and z != 3 and x != -3:
                w.put(x, 13, z, 'polished_blackstone_brick_wall')
    for x, z in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        w.column(x, z, 13, 16, 'polished_blackstone_brick_wall')
    for x in range(-4, 5):
        for z in range(-4, 5):
            w.put(x, 17, z, 'polished_blackstone')
    w.disc(0, 18, 0, 2.5, 'polished_blackstone')
    w.put(0, 19, 0, 'campfire')
    w.put(0, 16, 0, 'soul_lantern')
    w.grove(10, kinds=((STEM, WART),), clear=((0, 0, 9),))
    w.pave(PAVE)
    w.scatter(RUBBLE, 130)
    w.pois = [(0, 13, 0)]
    return w


def cinder_ridge():
    """A table of high ground with a ring of standing stones, reached by a stair round its flank."""
    ring = [(round(13 * math.cos(math.radians(a))), round(13 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Ember(414, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 13 // D, DOCKS[i][1] * 13 // D)] for i in range(4)], r=20, hills=1.5, depth=18)
    for x in range(-9, 10):
        for z in range(-9, 10):
            if math.hypot(x, z) <= 8.6:
                for y in range(1, 5):
                    w.put(x, y, z, 'blackstone' if noise(x + y, z, 5, 3) < 0.6 else 'basalt')
                w.put(x, 5, z, 'basalt')
    w.pave(PAVE)
    w.spiral(8.6, 10.8, 30, 180, 1, 6, wood=BRICK, rail=False)
    for a in range(0, 360, 45):
        x, z = round(5 * math.cos(math.radians(a))), round(5 * math.sin(math.radians(a)))
        w.column(x, z, 6, 7 + (a // 45) % 3, 'polished_basalt')
    w.disc(0, 5, 0, 2, 'magma_block')
    w.put(0, 6, 0, 'campfire')
    w.grove(8, kinds=((STEM, WART),), h=(6, 9), r=(2, 3), clear=((0, 0, 14),))
    w.scatter(RUBBLE, 120)
    w.pois = [(2, 6, 2)]
    return w


def sulphur_flats():
    """Yellow flats with little vents: some breathe smoke, some hold a spot of lava."""
    w = Ember(415, paths=roads(415), top='yellow_terracotta', soil='orange_terracotta', rocks=['terracotta', 'orange_terracotta', 'yellow_terracotta'],
              hills=1.2)
    w.SOFT = set(Ember.SOFT) | {'yellow_terracotta', 'orange_terracotta', 'terracotta'}
    made = 0
    for i, (x, z) in enumerate(((9, -9), (-10, 8), (10, 10), (-9, -10), (14, 3), (-14, -3), (3, -14), (-3, 14), (13, -8), (-13, 9))):
        if not clear_of(w, x, z, 1.8):
            continue
        made += 1
        for y in range(-1, 3):
            for dx in range(-3, 4):
                for dz in range(-3, 4):
                    if math.hypot(dx, dz) <= 2.6 - y * 0.55:
                        w.put(x + dx, y, z + dz, 'smooth_basalt' if y < 2 else 'magma_block')
        w.put(x, 3, z, 'lava' if i % 2 else 'campfire')
        if i % 2:                                                            # a lip round the spot of lava
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                w.put(x + dx, 3, z + dz, 'smooth_basalt')
    assert made >= 4, ('too few vents fit', made)
    w.pave('smooth_sandstone')
    w.scatter(['dead_bush'] * 3 + RUBBLE, 150, on={'yellow_terracotta'})
    w.pois = [(0, 1, 0)]
    return w


PIECES = [camp, caldera, obsidian_spires, lava_lake, old_forge, ember_grove, ash_dunes, magma_terraces, fossil_pit, burnt_ruins, glow_caverns,
          cinder_chasm, brazier_tower, cinder_ridge, sulphur_flats]

if __name__ == '__main__':
    write('fire', PIECES, prepare=fire_safe)
