"""The fifteen islands a Fairy expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/fairy/<name>.nbt. Run `python tools/atlas_fairy.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A pastel storybook country under the day
sky: grass and moss, cherry wood and blossom, pink, white and sky-blue concrete and wool, quartz, pearlescent froglight. Nothing here holds
items and nothing burns (the lights are froglight, lanterns and end rods). The finale is the Fairy Castle, a banded tower with a stair up its
flank to the ledge where the boss waits, small turrets hanging off it on bridges."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# glass panes, rods and petals are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('end_rod', 'iron_bars', 'pink_petals', 'moss_carpet')

PAVE = 'polished_diorite'
PINK, WHITE, SKY = 'pink_concrete', 'white_concrete', 'light_blue_concrete'
WOOL = ['red_wool', 'orange_wool', 'yellow_wool', 'lime_wool', 'light_blue_wool', 'blue_wool', 'purple_wool']
FLOWERS = ['pink_tulip', 'white_tulip', 'azure_bluet', 'cornflower', 'oxeye_daisy', 'poppy', 'dandelion', 'allium', 'pink_petals', 'moss_carpet']
DECOR = FLOWERS * 2 + ['quartz_slab[type=bottom]'] * 2 + ['cherry_fence'] + ['end_rod']
LIGHT = 'pearlescent_froglight'


class Glade(Island):
    """A Grass island's machinery, dressed in pastels."""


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


def toadstool(w, x, z, h, cap='pink_wool', dot='white_wool', r=2.4):
    y = w.top(x, z)
    if y is None or w[(x, y, z)] not in w.SOFT:
        return False
    w.column(x, z, y + 1, y + h, 'mushroom_stem')
    w.disc(x, y + h + 1, z, r, cap)
    w.disc(x, y + h + 2, z, r * 0.5, dot)
    return True


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a toadstool on a plinth, and the way home behind them."""
    w = Glade(1001, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'pink_wool'), (10, -9, 'light_blue_wool'), (-11, 8, 'white_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='birch_fence', light=LIGHT)
    w.column(4, -9, 1, 2, 'quartz_pillar')
    w.disc(4, 3, -9, 2.2, 'pink_wool')
    w.disc(4, 4, -9, 1.2, 'white_wool')
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, 'quartz_bricks' if z > 9 else PAVE)
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two quartz posts at the south end
        w.column(x, 14, 1, 4, 'quartz_pillar')
        w.put(x, 5, 14, LIGHT)
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def castle():
    """A banded tower with a stair up its flank to the ledge where the boss waits, a pink cone roof and small turrets on bridges."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Glade(1002, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
              r=20, hills=1.5, depth=16)
    for y in range(1, 40):
        rr = max(3.0, 5.6 - y * 0.06)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    w.put(dx, y, dz, PINK if y % 8 in (0, 1) else WHITE)
    for dy in range(36, 40):                                                 # a ring of arched windows high up
        for ang in range(0, 360, 90):
            a = math.radians(ang)
            w.put(round(4.4 * math.cos(a)), dy, round(4.4 * math.sin(a)), 'light_blue_stained_glass')
    w.disc(0, 40, 0, 5.6, 'quartz_slab[type=bottom]')
    for k in range(10):                                                      # the roof, a cone
        r = 5.2 - k * 0.5
        if r > 0.3:
            w.disc(0, 41 + k, 0, r, 'pink_terracotta' if k % 2 else 'pink_concrete')
    w.put(0, 51, 0, 'end_rod')
    w.put(0, 52, 0, 'end_rod')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='quartz', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, 'quartz_bricks' if d < 6 else WHITE)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, WHITE)
                w.put(x, 16, z, 'cherry_fence')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, LIGHT)
    w.line((0, 9, 0), (bx - 2, 14, bz), WHITE, 1)
    for a in range(0, 360, 60):                                              # turrets on little bridges
        t = math.radians(a)
        ex, ez = round(12 * math.cos(t)), round(12 * math.sin(t))
        w.line((round(5 * math.cos(t)), 28, round(5 * math.sin(t))), (ex, 28, ez), PINK)
        w.ball(ex, 30, ez, 1.8, 2.4, WHITE)
        for k in range(4):
            w.disc(ex, 33 + k, ez, 2.0 - k * 0.5, 'pink_concrete')
        w.put(ex, 37, ez, 'end_rod')
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    keep_clear(w)
    return w


def mushroom_ring():
    """A ring of giant toadstools round a fairy ring of white wool, with small ones all over the meadow."""
    w = Glade(1003, paths=roads(1003), hills=1.4)
    w.scatter(DECOR, 90)
    made = 0
    for a in range(0, 360, 36):
        x, z = round(10.5 * math.cos(math.radians(a))), round(10.5 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 2.8):
            made += toadstool(w, x, z, 3 + (a // 36) % 4, cap='pink_wool' if (a // 36) % 2 else 'light_blue_wool')
    for _ in range(200):
        if made >= 12:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) < 15 and clear_of(w, x, z, 2.2):
            made += toadstool(w, x, z, 2, cap='red_mushroom_block', dot='white_wool', r=1.4)
    assert made >= 7, ('too few toadstools fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def flower_meadow():
    """Flowers to the knee, and a few as tall as a house, with stalks of green and heads of pink and gold."""
    w = Glade(1004, paths=roads(1004), hills=1.4)
    w.scatter(FLOWERS * 4, 420)
    made = 0
    for _ in range(300):
        if made >= 6:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 2.8):
            continue
        y = w.top(x, z)
        w.column(x, z, y + 1, y + 5, 'lime_concrete')
        w.disc(x, y + 6, z, 2.4, 'pink_wool' if made % 2 else 'light_blue_wool')
        w.disc(x, y + 7, z, 1.2, 'yellow_wool')
        made += 1
    assert made >= 4, ('too few flowers fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def cherry_grove():
    """Cherry trees close together, pink petals drifted on the moss between them."""
    w = Glade(1005, paths=roads(1005), hills=1.6)
    w.scatter(['pink_petals'] * 6 + FLOWERS, 160)
    placed = []
    for _ in range(500):
        if len(placed) >= 24:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, 2.6) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
            continue
        w.tree(x, z, 'cherry_log', 'cherry_leaves', h=w.r.randint(5, 8), r=3)
        placed.append((x, z))
    assert len(placed) >= 12, ('too few trees fit', len(placed))
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def wishing_well():
    """A well with a pink-tiled roof on cherry posts, a ring of flower beds, and ribbons of colour hung from the beams."""
    w = Glade(1006, paths=roads(1006, [(0, 0), (4, -5), (8, -9)]), hills=1.2)
    w.scatter(DECOR, 90)
    cx, cz = 10, -10
    pad(w, cx - 5, cx + 5, cz - 5, cz + 5, PAVE, height=10)
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            d = max(abs(dx), abs(dz))
            if d == 2:
                for y in range(1, 3):
                    w.put(cx + dx, y, cz + dz, 'stone_bricks')
            elif d < 2:
                w.put(cx + dx, 0, cz + dz, 'light_blue_concrete')
    for sx, sz in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        w.column(cx + sx, cz + sz, 3, 5, 'cherry_fence')
    for k in range(3):
        for x in range(cx - 3 + k, cx + 4 - k):
            for z in range(cz - 3 + k, cz + 4 - k):
                if x in (cx - 3 + k, cx + 3 - k) or z in (cz - 3 + k, cz + 3 - k):
                    w.put(x, 6 + k, z, 'pink_concrete')
    w.put(cx, 6, cz, 'chain')
    w.put(cx, 5, cz, LIGHT)
    w.pave(PAVE)
    w.pois = [(cx - 6, 1, cz)]
    keep_clear(w)
    return w


def fairy_houses():
    """Little round houses with pink cone roofs, round windows and doors just tall enough, tucked among the flowers."""
    w = Glade(1007, paths=roads(1007), hills=1.2)
    w.scatter(FLOWERS * 2 + DECOR, 100)
    made = 0
    for _ in range(300):
        if made >= 5:
            break
        x, z = w.r.randint(-13, 13), w.r.randint(-13, 13)
        if math.hypot(x, z) > 13 or not clear_of(w, x, z, 3.4):
            continue
        y0 = w.top(x, z)
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                d = math.hypot(dx, dz)
                if d <= 2.4:
                    for y in range(y0 + 1, y0 + 4):
                        if d > 1.5:
                            w.put(x + dx, y, z + dz, 'white_terracotta' if y == y0 + 2 and (dx + dz) % 2 == 0 else 'white_concrete')
                        else:
                            w.clear(x + dx, y, z + dz)
        w.clear(x + 2, y0 + 1, z)
        w.clear(x + 2, y0 + 2, z)
        w.put(x - 2, y0 + 2, z, 'pink_stained_glass_pane')
        for k in range(4):
            w.disc(x, y0 + 4 + k, z, 3.0 - k * 0.8, 'pink_concrete' if k % 2 else 'pink_terracotta')
        made += 1
    assert made >= 3, ('too few houses fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def rainbow_arch():
    """A rainbow standing on the island, seven bands of wool, its feet in clouds of white."""
    w = Glade(1008, paths=roads(1008), hills=1.0)
    w.scatter(DECOR, 90)
    z0 = -9
    for band, colour in enumerate(WOOL):
        r = 12 - band
        for ang in range(0, 181, 3):
            a = math.radians(ang)
            x, y = round(r * math.cos(a)), round(r * math.sin(a)) + 1
            for dz in (0, 1):
                if y > 2 or (x, z0 + dz) not in w.road:
                    w.put(x, y, z0 + dz, colour)
    for sx in (-11, 11):                                                     # a cloud at each foot
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if math.hypot(dx, dz) <= 2.4 and (sx + dx, z0 + dz) not in w.road:
                    w.put(sx + dx, 0, z0 + dz, 'white_wool')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def sweet_grove():
    """Lollipop trees on birch stalks and striped pillars of pink and white, in a grove that smells of sugar."""
    w = Glade(1009, paths=roads(1009), hills=1.2)
    w.scatter(DECOR, 90)
    placed = []
    for _ in range(500):
        if len(placed) >= 16:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) > 15 or not clear_of(w, x, z, 2.4) or any(math.hypot(x - a, z - b) < 4.5 for a, b in placed):
            continue
        y = w.top(x, z)
        h = w.r.randint(3, 6)
        w.column(x, z, y + 1, y + h, 'birch_fence')
        c = WOOL[len(placed) % 7]
        w.ball(x, y + h + 2, z, 1.9, 1.9, c)
        w.ball(x, y + h + 2, z, 1.3, 1.3, 'white_wool', holes=0.5)
        placed.append((x, z))
    assert len(placed) >= 8, ('too few lollipops fit', len(placed))
    for _ in range(200):
        if len(placed) >= 22:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) < 15 and clear_of(w, x, z, 1.2):
            y = w.top(x, z)
            for k in range(4):
                w.put(x, y + 1 + k, z, PINK if k % 2 else WHITE)
            placed.append((x, z))
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def moon_garden():
    """Beds in rings, silver and blue flowers, lamps of pearlescent froglight on slender white posts."""
    w = Glade(1010, paths=roads(1010), hills=1.0)
    w.scatter(['allium', 'azure_bluet', 'cornflower', 'oxeye_daisy', 'white_tulip'] * 3 + DECOR, 220)
    made = 0
    for a in range(0, 360, 30):
        x, z = round(9 * math.cos(math.radians(a))), round(9 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 1):
            y = w.top(x, z)
            w.column(x, z, y + 1, y + 3, 'birch_fence')
            w.put(x, y + 4, z, LIGHT)
            made += 1
    assert made >= 6, ('too few lamps fit', made)
    for a in range(0, 360, 12):                                              # a ring of white tulips at the centre
        x, z = round(4 * math.cos(math.radians(a))), round(4 * math.sin(math.radians(a)))
        y = w.top(x, z)
        if y is not None and (x, z) not in w.road and w[(x, y, z)] in w.SOFT:
            w.put(x, y + 1, z, 'white_tulip')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def giant_stump():
    """A cherry stump as wide as a hall, hollow, with a doorway on its west side and round windows of pink glass."""
    w = Glade(1011, paths=roads(1011, [(0, 0), (4, -5), (8, -9)]), hills=1.2)
    w.scatter(DECOR, 90)
    cx, cz = 11, -9
    for dx in range(-6, 7):
        for dz in range(-6, 7):
            d = math.hypot(dx, dz)
            if d <= 4.6:
                w.put(cx + dx, 0, cz + dz, 'cherry_planks')
                for y in range(1, 8):
                    w.clear(cx + dx, y, cz + dz)
                if d > 3.4:
                    for y in range(1, 6):
                        w.put(cx + dx, y, cz + dz, 'cherry_log' if noise(dx + y, dz, 6, 2) > 0.2 else 'stripped_cherry_log')
                    w.put(cx + dx, 6, cz + dz, 'moss_block')
            elif d <= 6 and noise(dx, dz, 7, 2) > 0.55:                      # roots creeping out along the ground
                if (cx + dx, cz + dz) not in w.road:
                    w.put(cx + dx, 1, cz + dz, 'cherry_log')
    for dz in (-1, 0, 1):                                                    # the door
        for y in range(1, 4):
            w.clear(cx - 4, y, cz + dz)
            w.clear(cx - 3, y, cz + dz)
    for ang in (60, 120, 240, 300):
        a = math.radians(ang)
        w.put(cx + round(4 * math.cos(a)), 3, cz + round(4 * math.sin(a)), 'pink_stained_glass')
    w.put(cx, 1, cz, LIGHT)
    w.put(cx + 2, 1, cz + 2, 'pink_wool')
    w.put(cx - 2, 1, cz + 2, 'white_wool')
    w.pave(PAVE)
    w.pois = [(cx - 7, 1, cz)]
    keep_clear(w)
    return w


def maypole():
    """A tall pole with ribbons of every colour running down to a ring of posts, and a platform of cherry planks round its foot."""
    w = Glade(1012, paths=roads(1012), hills=1.2)
    w.scatter(DECOR, 90)
    cx, cz = 9, -9
    if not clear_of(w, cx, cz, 7):
        cx, cz = -9, 9
    assert clear_of(w, cx, cz, 7), 'no room for a maypole'
    w.disc(cx, 0, cz, 2.6, 'cherry_planks')
    w.column(cx, cz, 1, 13, 'birch_log')
    w.put(cx, 14, cz, 'end_rod')
    w.put(cx, 15, cz, 'end_rod')
    for i, c in enumerate(WOOL):
        a = math.radians(i * 360 / 7)
        ex, ez = cx + round(5 * math.cos(a)), cz + round(5 * math.sin(a))
        w.line((cx, 13, cz), (ex, 1, ez), c)
        w.column(ex, ez, 1, 2, 'cherry_fence')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def gem_garden():
    """Great gems of coloured glass standing on little plinths among the flowers, each catching the light a different way."""
    w = Glade(1013, paths=roads(1013), hills=1.2)
    w.scatter(FLOWERS * 2 + DECOR, 130)
    glass = ['pink', 'light_blue', 'purple', 'lime', 'yellow', 'magenta', 'cyan']
    made = 0
    for _ in range(400):
        if made >= 7:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 2.8):
            continue
        r = w.r.randint(2, 3)
        base = w.top(x, z)
        g = f'{glass[made % 7]}_stained_glass'
        w.put(x, base + 1, z, 'polished_diorite')
        for dy in range(-r, r + 1):
            w.disc(x, base + 2 + r + dy, z, r - abs(dy) + 0.4, g)
        made += 1
    assert made >= 4, ('too few gems fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def tea_party():
    """A long table laid for a tea party that never ends: cherry benches, parasols of pink and blue, lanterns on the posts."""
    w = Glade(1014, paths=roads(1014, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    x0, x1, z0, z1 = 5, 17, -12, -6
    pad(w, x0 - 1, x1 + 1, z0 - 1, z1 + 1, PAVE, height=8)
    tz = (z0 + z1) // 2
    for x in range(x0 + 1, x1):
        w.put(x, 2, tz, 'cherry_slab[type=bottom]')
        w.put(x, 2, tz + 1, 'cherry_slab[type=bottom]')
        if (x - x0) % 3 == 0:
            w.column(x, tz, 1, 1, 'cherry_fence')
            w.column(x, tz + 1, 1, 1, 'cherry_fence')
        w.put(x, 1, tz - 2, 'cherry_slab[type=bottom]')                      # benches
        w.put(x, 1, tz + 3, 'cherry_slab[type=bottom]')
    for x in range(x0 + 2, x1, 4):                                           # parasols
        w.column(x, tz + 1, 3, 5, 'cherry_fence')
        w.disc(x, 6, tz + 1, 2.4, 'pink_wool' if (x - x0) % 8 else 'light_blue_wool')
    w.put(x1 - 1, 3, tz, 'cauldron')
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, tz)]
    keep_clear(w)
    return w


def fountain_court():
    """A dry fountain of white quartz in the middle of a paved court, pillars at the corners topped with pink and light."""
    w = Glade(1015, paths=roads(1015, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    cx, cz = 10, -10
    pad(w, cx - 6, cx + 6, cz - 6, cz + 6, PAVE, height=9)
    for dx in range(-4, 5):
        for dz in range(-4, 5):
            d = math.hypot(dx, dz)
            if 2.6 < d <= 3.6:
                for y in range(1, 3):
                    w.put(cx + dx, y, cz + dz, 'quartz_bricks')
            elif d <= 2.6:
                w.put(cx + dx, 0, cz + dz, 'light_blue_concrete')
    w.column(cx, cz, 1, 5, 'quartz_pillar')
    w.put(cx, 6, cz, LIGHT)
    for sx, sz in ((-5, -5), (5, -5), (-5, 5), (5, 5)):
        w.column(cx + sx, cz + sz, 1, 5, 'quartz_pillar')
        w.disc(cx + sx, 6, cz + sz, 1.4, PINK)
        w.put(cx + sx, 7, cz + sz, LIGHT)
    w.pave(PAVE)
    w.pois = [(cx - 7, 1, cz)]
    keep_clear(w)
    return w


PIECES = [camp, castle, mushroom_ring, flower_meadow, cherry_grove, wishing_well, fairy_houses, rainbow_arch, sweet_grove, moon_garden, giant_stump,
          maypole, gem_garden, tea_party, fountain_court]

if __name__ == '__main__':
    write('fairy', PIECES)
