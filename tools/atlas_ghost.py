"""The fifteen islands a Ghost expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/ghost/<name>.nbt. Run `python tools/atlas_ghost.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A haunted archipelago at dusk: podzol and
mud, mossy stone brick, dark oak, soul lanterns, purple glass, pumpkins and candles. Nothing here holds items and nothing burns (no fire, no
soul fire; the lights are lanterns, candles and jack o'lanterns); cobwebs hang above head height only. The finale is the Bell Tower, a ruined
belfry with a stair up its flank to the ledge where the boss waits."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# bars and skulls are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'skeleton_skull', 'candle')

ROCK = ['stone', 'mossy_cobblestone', 'cobblestone', 'tuff']
PAVE = 'gravel'
SB, MSB, CSB = 'stone_bricks', 'mossy_stone_bricks', 'cracked_stone_bricks'
SOUL = 'soul_lantern'
DECOR = ['cobblestone_wall'] * 2 + ['mossy_cobblestone_slab[type=bottom]'] * 3 + ['stone_brick_slab[type=bottom]'] * 2 + ['skeleton_skull'] \
    + ['candle[candles=2,lit=true]'] * 2
GROUND = {'podzol', 'coarse_dirt', 'dirt', 'grass_block', 'moss_block', 'mud', 'stone', 'cobblestone', 'mossy_cobblestone', 'tuff', 'soul_soil',
          'gravel', 'stone_bricks', 'polished_blackstone', 'dark_oak_planks', 'red_wool'}


class Haunt(Island):
    """A Grass island's machinery on dim, damp ground."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'podzol')
        kw.setdefault('soil', 'dirt')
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


def ruin_walls(w, x0, x1, z0, z1, door, height=5, seed=21, gap=0.35):
    """Walls of stone brick, mossy and cracked and broken where the noise says; {door} is (wall x or None, z range) left open."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and not (x == door[0] and door[1][0] <= z <= door[1][1]):
                n = noise(x * 3, z * 3, seed, 3)
                for y in range(1, height + 1):
                    if n + (height - y) * 0.1 > gap:
                        w.put(x, y, z, MSB if n > 0.62 else CSB if n > 0.5 else SB)


def dead_tree(w, x, z, h, log='dark_oak_log', lantern=False):
    y = w.top(x, z)
    if y is None or w[(x, y, z)] not in w.SOFT:
        return False
    w.column(x, z, y + 1, y + h, log)
    for _ in range(2):
        dx, dz = w.r.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
        w.line((x, y + h - 2, z), (x + dx * 2, y + h, z + dz * 2), log)
        if lantern:
            w.put(x + dx * 2, y + h - 1, z + dz * 2, 'soul_lantern[hanging=true]')
    return True


def tombstone(w, x, z):
    y = w.top(x, z)
    if y is None or w[(x, y, z)] not in w.SOFT or (x, z) in w.road:
        return False
    if w.r.random() < 0.5:
        w.put(x, y + 1, z, 'mossy_cobblestone')
        w.put(x, y + 2, z, 'stone_brick_slab[type=bottom]')
    else:
        w.put(x, y + 1, z, 'cobblestone_wall')
        w.put(x, y + 2, z, 'stone_brick_slab[type=bottom]')
    return True


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a sheet-ghost statue, and the way home behind them."""
    w = Haunt(801, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'purple_wool'), (10, -9, 'gray_wool'), (-11, 8, 'black_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='dark_oak_fence', light=SOUL)
    w.column(4, -9, 1, 2, 'cobblestone_wall')                                # a sheet-ghost on a plinth
    w.ball(4, 4, -9, 1.7, 2.0, 'white_wool')
    w.put(3, 4, -8, 'black_wool')
    w.put(5, 4, -8, 'black_wool')
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, SB if z > 9 else 'gravel')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of stone posts at the south end
        w.column(x, 14, 1, 4, 'stone_brick_wall')
        w.put(x, 5, 14, SOUL)
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def bell_tower():
    """A ruined belfry with a stair up its flank to a ledge where the boss waits, under a pointed roof of dark oak."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Haunt(802, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 37):
        rr = max(3.4, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    n = noise(dx + y, dz, 9, 3)
                    w.put(dx, y, dz, MSB if n > 0.7 else CSB if n > 0.5 else SB)
    for y in range(37, 41):                                                  # the belfry: four posts and a floor
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                if y == 37 and math.hypot(dx, dz) <= 4.2:
                    w.put(dx, y, dz, 'dark_oak_planks')
                elif abs(dx) in (3, 4) and abs(dz) in (3, 4) and y > 37:
                    w.put(dx, y, dz, 'dark_oak_log')
    for k, y in enumerate(range(41, 49)):                                    # the roof, a cone of dark oak
        r = 5.2 - k * 0.68
        if r > 0.4:
            w.disc(0, y, 0, r, 'dark_oak_planks' if k % 2 else 'dark_oak_slab[type=bottom]')
    w.column(0, 0, 38, 41, 'chain')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='stone_brick', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, MSB if d < 6 else SB)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, SB)
                w.put(x, 16, z, 'stone_brick_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, SOUL)
    w.line((0, 9, 0), (bx - 2, 14, bz), SB, 1)
    for a in range(0, 360, 60):                                              # buttresses off the flank with lanterns hung under them
        t = math.radians(a)
        ex, ez = round(13 * math.cos(t)), round(13 * math.sin(t))
        w.line((0, 28, 0), (ex, 32, ez), SB)
        w.ball(ex, 33, ez, 3, 2, CSB, holes=0.15)
        w.column(ex, ez, 30, 31, 'chain')
        w.put(ex, 29, ez, SOUL + '[hanging=true]')
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    return w


def graveyard():
    """Rows of leaning tombstones inside a broken iron fence, with a little mausoleum in one corner."""
    w = Haunt(803, paths=roads(803), hills=1.4)
    w.scatter(DECOR, 90)                                  # before any building, which clears what it stands on
    made = 0
    for x in range(-15, 16, 3):
        for z in range(-15, 16, 3):
            if math.hypot(x, z) < 15 and clear_of(w, x, z, 0.5) and w.r.random() < 0.8 and not (-10 <= x <= -5 and -15 <= z <= -9):
                made += tombstone(w, x + w.r.randint(0, 1), z)
    assert made >= 20, ('too few tombstones fit', made)
    mx0, mz0 = -14, -14                                                      # the mausoleum, in the north-west corner
    if clear_of(w, -11, -12, 4):
        pad(w, mx0, mx0 + 6, mz0, mz0 + 5, SB, height=7)
        for x in range(mx0, mx0 + 7):
            for z in range(mz0, mz0 + 6):
                if (x in (mx0, mx0 + 6) or z in (mz0, mz0 + 5)) and not (x == mx0 + 3 and z == mz0 + 5):
                    for y in range(1, 5):
                        w.put(x, y, z, MSB if (x + y + z) % 4 == 0 else SB)
                if x in range(mx0, mx0 + 7) and z in range(mz0, mz0 + 6):
                    w.put(x, 5, z, 'stone_brick_slab[type=bottom]')
        w.put(mx0 + 3, 1, mz0 + 1, 'polished_blackstone')
        w.put(mx0 + 3, 2, mz0 + 1, 'skeleton_skull')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    return w


def haunted_manor():
    """A great dark house, two storeys and a pointed roof, a porch lit by soul lanterns, and a gate of iron bars."""
    w = Haunt(804, paths=roads(804, [(0, 0), (4, -6), (7, -10)]), hills=1.2)
    w.scatter(DECOR, 90)                                  # before any building, which clears what it stands on
    x0, x1, z0, z1 = 8, 19, -16, -5
    pad(w, x0, x1, z0, z1, 'dark_oak_planks', height=14)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            if edge and not (x == x0 and -11 <= z <= -9):                    # the door, on the west wall
                for y in range(1, 8):
                    window = y in (2, 6) and (x + z) % 3 == 0 and not (x in (x0, x1) and z in (z0, z1))
                    w.put(x, y, z, 'purple_stained_glass_pane' if window else (SB if y < 4 else 'dark_oak_planks'))
            if x0 < x < x1 and z0 < z < z1:
                w.put(x, 4, z, 'dark_oak_planks')                            # the upper floor, seen from below
    for k in range(6):                                                       # the roof, stepping in
        for x in range(x0 - 1 + k, x1 + 2 - k):
            for z in range(z0 - 1 + k, z1 + 2 - k):
                if x in (x0 - 1 + k, x1 + 1 - k) or z in (z0 - 1 + k, z1 + 1 - k):
                    w.put(x, 8 + k, z, 'dark_oak_slab[type=bottom]' if k < 5 else 'dark_oak_planks')
    for dx, dz in ((x0 + 2, z0 + 2), (x1 - 2, z0 + 2), (x0 + 2, z1 - 2), (x1 - 2, z1 - 2)):
        w.put(dx, 3, dz, 'chain')
        w.put(dx, 2, dz, SOUL + '[hanging=true]')
    w.put(x0 + 3, 1, z0 + 1, 'bookshelf')
    w.put(x0 + 4, 1, z0 + 1, 'bookshelf')
    w.put(x1 - 1, 3, z1 - 1, 'cobweb')
    w.put(x0 + 1, 3, z1 - 1, 'cobweb')
    for z in (-12, -8):                                                      # the porch posts, with a lantern each
        w.column(x0 - 2, z, 1, 3, 'dark_oak_fence')
        w.put(x0 - 2, 4, z, SOUL)
    w.pave(PAVE)
    w.pois = [(14, 1, -10)]
    return w


def dead_forest():
    """Black, twisted trees standing close, their branches hung with webs far overhead."""
    w = Haunt(805, paths=roads(805), top='coarse_dirt', hills=2.0)
    placed = []
    for _ in range(500):
        if len(placed) >= 26:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, 2) or any(math.hypot(x - a, z - b) < 4 for a, b in placed):
            continue
        if dead_tree(w, x, z, w.r.randint(5, 11)):
            placed.append((x, z))
    assert len(placed) >= 14, ('too few trees fit', len(placed))
    w.pave(PAVE)
    w.scatter(['dead_bush'] * 4 + DECOR, 140)
    w.pois = [(0, 1, 0)]
    return w


def crypt():
    """A vault under a mossy hill: pillars, sarcophagi of black stone, an altar with a skull, a way in on the west."""
    w = Haunt(806, paths=roads(806, [(0, 0), (-1, -4), (3, -7)]), hills=1.2)
    w.scatter(DECOR, 60)                                  # before any building, which clears what it stands on
    cx, cz = 10, -7
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            for y in range(0, 9):
                d = math.sqrt(dx * dx + dz * dz + y * y)
                if d > 7.6:
                    continue
                x, z = cx + dx, cz + dz
                if d > 6.4:
                    w.put(x, y, z, MSB if (x + y + z) % 3 else 'moss_block')
                elif d > 5.5:
                    w.put(x, y, z, SB if (x + y + z) % 5 else CSB)
                elif y == 0:
                    w.put(x, 0, z, SB)
                else:
                    w.clear(x, y, z)
    for dz in (-1, 0, 1):                                                    # the way in
        for dx in range(-9, -3):
            for y in range(1, 4):
                w.clear(cx + dx, y, cz + dz)
            w.put(cx + dx, 0, cz + dz, SB)
    for px, pz in ((-3, -3), (3, -3), (3, 3), (-3, 3)):                      # pillars with lanterns
        w.column(cx + px, cz + pz, 1, 3, 'stone_brick_wall')
        w.put(cx + px, 4, cz + pz, SOUL)
    for sx, sz in ((-3, 0), (3, 0)):                                         # sarcophagi
        w.put(cx + sx, 1, cz + sz, 'polished_blackstone')
        w.put(cx + sx, 1, cz + sz + 1, 'polished_blackstone')
        w.put(cx + sx, 2, cz + sz, 'polished_blackstone_slab[type=bottom]')
        w.put(cx + sx, 2, cz + sz + 1, 'polished_blackstone_slab[type=bottom]')
    w.put(cx, 1, cz - 3, 'polished_blackstone')
    w.put(cx, 2, cz - 3, 'skeleton_skull')
    w.pave(PAVE)
    w.pois = [(cx, 1, cz + 1)]
    return w


def wisp_marsh():
    """Black mud and soul soil under bare trees whose branches carry lanterns, like lights drifting in a bog."""
    w = Haunt(807, paths=roads(807), top='mud', soil='dirt', hills=1.0)
    for x, z, r in ((8, -8, 3), (-10, 7, 3), (10, 9, 2), (-9, -10, 2)):
        if clear_of(w, x, z, r):
            for dx in range(-r - 1, r + 2):
                for dz in range(-r - 1, r + 2):
                    y = w.top(x + dx, z + dz)
                    if y is not None and math.hypot(dx, dz) <= r + 0.5 and (x + dx, z + dz) not in w.road:
                        w.put(x + dx, y, z + dz, 'soul_soil')
    placed = []
    for _ in range(300):
        if len(placed) >= 12:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) > 15 or not clear_of(w, x, z, 2) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
            continue
        if dead_tree(w, x, z, w.r.randint(4, 8), lantern=True):
            placed.append((x, z))
    assert len(placed) >= 7, ('too few trees fit', len(placed))
    w.pave(PAVE)
    w.scatter(['dead_bush'] * 4 + ['brown_mushroom'] + DECOR, 120)
    w.pois = [(0, 1, 0)]
    return w


def pumpkin_patch():
    """Rows of pumpkins and jack o'lanterns in a field, with scarecrows standing over them."""
    w = Haunt(808, paths=roads(808), top='grass_block', soil='dirt', hills=1.4)
    for x, z in ((8, -8), (-9, 8), (10, 10), (-10, -9)):
        if clear_of(w, x, z, 1.2):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + 3, 'dark_oak_fence')
            for dx in (-1, 1):
                w.put(x + dx, y + 3, z, 'dark_oak_fence')
            w.put(x, y + 4, z, 'hay_block')
            w.put(x, y + 5, z, 'carved_pumpkin[facing=south]')
    w.pave(PAVE)
    w.scatter(['pumpkin'] * 8 + ['jack_o_lantern[facing=south]'] * 2 + ['hay_block'] * 2 + ['carved_pumpkin[facing=south]'], 150, on={'grass_block'})
    w.scatter(['dead_bush'] * 2 + DECOR, 40, on={'grass_block'})
    w.pois = [(0, 1, 0)]
    return w


def chapel_ruins():
    """A chapel with half its walls fallen, a rose window of coloured glass still standing, rows of pews and an altar."""
    w = Haunt(809, paths=roads(809, [(0, 0), (4, -6), (7, -10)]), hills=1.2)
    w.scatter(DECOR, 90)                                  # before any building, which clears what it stands on
    x0, x1, z0, z1 = 8, 19, -14, -6
    pad(w, x0, x1, z0, z1, SB, height=10)
    ruin_walls(w, x0, x1, z0, z1, (x0, (-11, -9)), height=6, seed=25)
    for z in range(z0 + 1, z1):                                              # the east wall stands whole, with the rose window in it
        for y in range(1, 9):
            w.put(x1, y, z, SB)
    cz = (z0 + z1) // 2
    for dz in range(-3, 4):
        for dy in range(-3, 4):
            d = math.hypot(dz, dy)
            if d <= 3.2:
                w.put(x1, 5 + dy, cz + dz, ['purple_stained_glass', 'red_stained_glass', 'light_blue_stained_glass'][int(d) % 3])
    for x in range(x0 + 3, x1 - 3, 2):                                       # pews
        for z in (z0 + 2, z0 + 3, z1 - 3, z1 - 2):
            w.put(x, 1, z, 'dark_oak_slab[type=bottom]')
    w.put(x1 - 2, 1, cz, 'polished_blackstone')
    w.put(x1 - 2, 2, cz, 'skeleton_skull')
    w.put(x1 - 2, 1, cz - 1, 'candle[candles=3,lit=true]')
    w.put(x1 - 2, 1, cz + 1, 'candle[candles=3,lit=true]')
    w.pave(PAVE)
    w.pois = [(13, 1, -10)]
    return w


def witch_hut():
    """A small crooked hut with a cauldron outside, and toadstools as tall as a person round it."""
    w = Haunt(810, paths=roads(810, [(0, 0), (4, -6), (7, -10)]), hills=1.4)
    w.scatter(['red_mushroom'] * 3 + ['brown_mushroom'] * 3 + DECOR, 100)                                  # before any building, which clears what it stands on
    x0, x1, z0, z1 = 9, 14, -13, -7
    pad(w, x0, x1, z0, z1, 'dark_oak_planks', height=9)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and not (x == x0 and -11 <= z <= -9):
                for y in range(1, 4):
                    w.put(x, y, z, 'purple_stained_glass_pane' if y == 2 and (x + z) % 3 == 0 else 'spruce_planks')
    for k in range(3):
        for x in range(x0 - 1 + k, x1 + 2 - k):
            for z in range(z0 - 1 + k, z1 + 2 - k):
                if x in (x0 - 1 + k, x1 + 1 - k) or z in (z0 - 1 + k, z1 + 1 - k):
                    w.put(x, 4 + k, z, 'spruce_slab[type=bottom]')
    w.put(x1 - 1, 1, z0 + 1, 'cauldron')
    w.put(x0 - 2, 1, z1 + 1, 'cauldron')
    w.put(x0 + 1, 1, z1 - 1, 'dark_oak_fence')
    w.put(x0 + 1, 2, z1 - 1, SOUL)
    made = 0
    for x, z, h in ((-9, -9, 4), (-12, 6, 5), (12, 8, 4), (4, 13, 3), (-4, -14, 4), (15, -1, 3)):
        if clear_of(w, x, z, 2.6):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + h, 'mushroom_stem')
            w.disc(x, y + h + 1, z, 2.4, 'red_mushroom_block')
            w.disc(x, y + h + 2, z, 1.2, 'red_mushroom_block')
            made += 1
    assert made >= 3, ('too few toadstools fit', made)
    w.pave(PAVE)
    w.pois = [(11, 1, -10)]
    return w


def carnival():
    """A fairground left to the dark: a ferris wheel with gondolas swinging, a merry-go-round and strings of lanterns."""
    w = Haunt(811, paths=roads(811), hills=1.0)
    for cx, cz in ((-10, -9), (10, -9), (-10, 9), (10, 9)):
        if clear_of(w, cx, cz, 5):
            break
    else:
        raise AssertionError('no room for a wheel')
    hub = 10
    for ang in range(0, 360, 6):                                             # the rim of the wheel, in the x-y plane
        a = math.radians(ang)
        w.put(cx + round(7 * math.cos(a)), hub + round(7 * math.sin(a)), cz, 'dark_oak_planks')
    for ang in range(0, 360, 45):                                            # spokes, and a gondola hung from each rim point
        a = math.radians(ang)
        w.line((cx, hub, cz), (cx + round(7 * math.cos(a)), hub + round(7 * math.sin(a)), cz), 'iron_bars')
        gx, gy = cx + round(7 * math.cos(a)), hub + round(7 * math.sin(a))
        w.put(gx, gy - 1, cz, 'chain')
        w.put(gx, gy - 2, cz, 'red_wool' if ang % 90 else 'purple_wool')
    for sx in (-1, 1):                                                       # the A-frames
        w.line((cx, hub, cz + sx), (cx + sx * 4, 1, cz + sx * 2), 'dark_oak_log')
        w.line((cx, hub, cz + sx), (cx - sx * 4, 1, cz + sx * 2), 'dark_oak_log')
    mx, mz = -cx, cz                                                         # the merry-go-round, across the island
    if clear_of(w, mx, mz, 4):
        w.disc(mx, 1, mz, 3.6, 'red_wool', inner=0.9)
        w.column(mx, mz, 1, 5, 'white_wool')
        for k, r in enumerate((4.2, 3.2, 2.2, 1.2)):
            w.disc(mx, 6 + k, mz, r, 'white_wool' if k % 2 else 'red_wool')
        for ang in range(0, 360, 90):
            a = math.radians(ang)
            w.column(mx + round(3 * math.cos(a)), mz + round(3 * math.sin(a)), 2, 5, 'dark_oak_fence')
    w.pave(PAVE)
    w.scatter(DECOR + ['jack_o_lantern[facing=south]'], 90)
    w.pois = [(0, 1, 0)]
    return w


def library():
    """A library gone to ruin: shelves along every wall and in rows, a fallen roof, and lanterns still burning on chains."""
    w = Haunt(812, paths=roads(812, [(0, 0), (4, -6), (7, -10)]), hills=1.2)
    w.scatter(DECOR, 90)                                  # before any building, which clears what it stands on
    x0, x1, z0, z1 = 8, 18, -15, -6
    pad(w, x0, x1, z0, z1, 'dark_oak_planks', height=9)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            if edge and not (x == x0 and -11 <= z <= -9):
                for y in range(1, 6):
                    w.put(x, y, z, 'stripped_dark_oak_log' if (x + z) % 3 == 0 else 'dark_oak_planks')
            elif x0 < x < x1 and z0 < z < z1:
                if (x in (x0 + 1, x1 - 1) or z in (z0 + 1, z1 - 1)) and w.r.random() < 0.85:
                    for y in range(1, 4):
                        w.put(x, y, z, 'bookshelf')
    for x in range(x0 + 3, x1 - 2, 3):                                       # rows of shelves standing free
        for z in range(z0 + 3, z1 - 2):
            if (z - z0) % 4 != 0 and z not in (-11, -10, -9):
                for y in range(1, 3):
                    w.put(x, y, z, 'bookshelf')
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            if noise(x, z, 17, 2) > 0.5:
                w.put(x, 6, z, 'dark_oak_slab[type=top]')                    # what is left of the roof
    for x, z in ((12, -11), (16, -9), (11, -7)):
        w.put(x, 5, z, 'chain')
        w.put(x, 4, z, SOUL + '[hanging=true]')
    w.pave(PAVE)
    w.pois = [(10, 1, -10)]
    return w


def seance_circle():
    """A ring of tall stones round a star drawn on black rock, with candles on the points and a skull in the middle."""
    w = Haunt(813, paths=roads(813), hills=1.2)
    for a in range(0, 360, 45):
        x, z = round(9 * math.cos(math.radians(a))), round(9 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 1):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + 5, 'stone_brick_wall')
            w.put(x, y + 6, z, SOUL)
    w.disc(0, 0, 0, 4.4, 'polished_blackstone')
    pts = [(round(4 * math.cos(math.radians(90 + 72 * k))), round(4 * math.sin(math.radians(90 + 72 * k)))) for k in range(5)]
    for k in range(5):
        a, b = pts[k], pts[(k + 2) % 5]
        n = max(abs(b[0] - a[0]), abs(b[1] - a[1])) or 1
        for s in range(n + 1):
            w.put(round(a[0] + (b[0] - a[0]) * s / n), 0, round(a[1] + (b[1] - a[1]) * s / n), 'purple_concrete')
        w.put(a[0], 1, a[1], 'candle[candles=4,lit=true]')
    w.put(0, 1, 0, 'polished_blackstone')
    w.put(0, 2, 0, 'skeleton_skull')
    w.pave(PAVE)
    w.scatter(DECOR, 90)
    w.pois = [(0, 2, 3)]
    return w


def lantern_walk():
    """A long avenue under arches of dark oak, a soul lantern hanging from each, and pale statues at the crossroads."""
    w = Haunt(814, paths=[[(0, -D), (0, D)], [(-D, 0), (0, 0)], [(D, 0), (0, 0)]], hills=1.6)
    for z in range(-15, 16, 4):
        for sx in (-3, 3):
            y = w.top(sx, z)
            if y is not None and w[(sx, y, z)] in w.SOFT:
                w.column(sx, z, y + 1, 6, 'dark_oak_log')
        for x in range(-3, 4):
            w.put(x, 7, z, 'dark_oak_slab[type=bottom]')
        w.put(0, 6, z, SOUL + '[hanging=true]')
    for sx, sz in ((5, 5), (-5, -5)):                                        # a pale statue at the crossroads
        if clear_of(w, sx, sz, 1.5):
            y = w.top(sx, sz)
            w.column(sx, sz, y + 1, y + 2, 'cobblestone_wall')
            w.ball(sx, y + 4, sz, 1.5, 2.0, 'white_wool')
    w.pave(PAVE)
    w.scatter(DECOR, 110)
    w.pois = [(0, 1, 0)]
    return w


def old_well():
    """A dry well in a ring of stone, with pale dead birches round it and lanterns hung from their branches."""
    w = Haunt(815, paths=roads(815), hills=1.2)
    for dx in range(-4, 5):
        for dz in range(-4, 5):
            d = math.hypot(dx, dz)
            if 2.2 < d <= 3.4:
                for y in range(1, 3):
                    w.put(dx, y, dz, MSB if (dx + dz + y) % 3 else SB)
            elif d <= 2.2:
                for y in range(-5, 1):
                    w.clear(dx, y, dz)
                w.put(dx, -6, dz, 'blackstone')
    for sx, sz in ((-3, 0), (3, 0)):
        w.column(sx, sz, 3, 4, 'dark_oak_fence')
    for x in range(-3, 4):
        w.put(x, 5, 0, 'dark_oak_slab[type=bottom]')
    w.put(0, 4, 0, 'chain')
    w.put(0, 3, 0, SOUL + '[hanging=true]')
    placed = []
    for _ in range(300):
        if len(placed) >= 8:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) < 7 or math.hypot(x, z) > 15 or not clear_of(w, x, z, 2) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
            continue
        if dead_tree(w, x, z, w.r.randint(5, 8), log='birch_log', lantern=True):
            placed.append((x, z))
    assert len(placed) >= 5, ('too few birches fit', len(placed))
    w.pave(PAVE)
    w.scatter(DECOR, 90)
    w.pois = [(4, 1, 0)]
    return w


PIECES = [camp, bell_tower, graveyard, haunted_manor, dead_forest, crypt, wisp_marsh, pumpkin_patch, chapel_ruins, witch_hut, carnival, library,
          seance_circle, lantern_walk, old_well]

if __name__ == '__main__':
    write('ghost', PIECES)
