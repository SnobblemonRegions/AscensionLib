"""The fifteen islands a Poison expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/poison/<name>.nbt. Run `python tools/atlas_poison.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A toxic swamp at dusk: mud and moss,
purple and green clay, mangrove, mossy stone brick and verdant froglight, with pools the biome turns the colour of poison. Nothing here holds
items and nothing burns; there are no berry bushes (they can be picked), no brewing stands, no slime or honey (they bounce and stick), and the
light is froglight and lanterns. The finale is the Venom Spire, a banded purple tower with a stair up its flank to the ledge where the boss
waits, a great spotted mushroom cap on top."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# plants and glass panes are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('lily_pad', 'fern', 'frogspawn', 'moss_carpet', 'iron_bars', 'cobweb')

ROCK = ['tuff', 'smooth_basalt', 'mossy_cobblestone', 'stone']
PAVE = 'mossy_stone_bricks'
LIGHT = 'verdant_froglight'
PURPLE, GREEN = 'purple_terracotta', 'green_terracotta'
DECOR = ['brown_mushroom'] * 2 + ['red_mushroom'] + ['fern'] * 2 + ['dead_bush'] + ['moss_carpet'] * 2 + ['mossy_cobblestone_slab[type=bottom]'] * 2 \
    + ['lily_of_the_valley']
GROUND = {'mud', 'moss_block', 'dirt', 'coarse_dirt', 'packed_mud', 'mud_bricks', 'purple_terracotta', 'green_terracotta', 'podzol', 'grass_block',
          'stone', 'tuff', 'smooth_basalt', 'mossy_cobblestone', 'mossy_stone_bricks', 'blackstone', 'polished_blackstone', 'lime_concrete',
          'spruce_planks', 'clay'}


class Bog(Island):
    """A Grass island's machinery on wet ground."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'mud')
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


def keep_clear(w):
    """Whatever the decor scattered earlier, a point of interest and the cell above it stay open to stand in."""
    for x, y, z in w.pois:
        if y == 1:
            w.clear(x, y, z)
            w.clear(x, y + 1, z)


def toadstool(w, x, z, h, cap, dot='lime_wool', r=2.6):
    y = w.top(x, z)
    if y is None or w[(x, y, z)] not in w.SOFT:
        return False
    w.column(x, z, y + 1, y + h, 'mushroom_stem')
    w.disc(x, y + h + 1, z, r, cap)
    w.disc(x, y + h + 2, z, r * 0.55, dot)
    return True


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, a cauldron on a plinth, and the way home behind them."""
    w = Bog(1201, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'purple_wool'), (10, -9, 'green_wool'), (-11, 8, 'gray_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='spruce_fence', light=LIGHT)
    w.column(4, -9, 1, 2, 'mossy_cobblestone')                               # a cauldron on a plinth
    w.put(4, 3, -9, 'cauldron')
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, PAVE if z > 9 else 'mud_bricks')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two stone posts at the south end
        w.column(x, 14, 1, 4, 'mossy_cobblestone_wall')
        w.put(x, 5, 14, LIGHT)
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def venom_spire():
    """A banded purple tower with a stair up its flank to the ledge where the boss waits, and a spotted mushroom cap for a crown."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Bog(1202, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
            r=20, hills=1.5, depth=16)
    for y in range(1, 38):
        rr = max(2.8, 5.4 - y * 0.07)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    w.put(dx, y, dz, GREEN if y % 8 in (0, 1) else PURPLE)
    for dx in range(-9, 10):                                                 # the cap, a flattened dome with lime spots and drips
        for dz in range(-9, 10):
            for y in range(38, 47):
                d = math.sqrt((dx / 8.0) ** 2 + (dz / 8.0) ** 2 + ((y - 38) / 7.0) ** 2)
                if 0.78 <= d <= 1.0:
                    w.put(dx, y, dz, 'lime_wool' if noise(dx * 2 + y, dz * 2, 13, 2) > 0.8 else 'purple_wool')
    for a in range(0, 360, 45):
        t = math.radians(a)
        for y in range(34, 38):
            w.put(round(7.4 * math.cos(t)), y, round(7.4 * math.sin(t)), 'lime_stained_glass')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='mossy_stone_brick', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, PURPLE if d < 6 else PAVE)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, PAVE)
                w.put(x, 16, z, 'spruce_fence')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, LIGHT)
    w.line((0, 9, 0), (bx - 2, 14, bz), PAVE, 1)
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    keep_clear(w)
    return w


def toxic_pools():
    """Pools the colour of poison in rims of moss, stepping stones of mossy brick between them, and a few bubbling brown mushrooms."""
    w = Bog(1203, paths=roads(1203), hills=1.0)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(300):
        if made >= 5:
            break
        x, z = w.r.randint(-13, 13), w.r.randint(-13, 13)
        r = w.r.randint(2, 4)
        if math.hypot(x, z) + r > 15 or not clear_of(w, x, z, r + 1):
            continue
        w.pool(x, z, r, 2, y=0, bed='clay', edge='moss_block')
        made += 1
    assert made >= 3, ('too few pools fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def spore_forest():
    """A forest of giant spotted mushrooms, purple and green, with a floor of moss and small brown ones between."""
    w = Bog(1204, paths=roads(1204), top='moss_block', hills=1.6)
    w.scatter(DECOR, 130)
    placed = []
    for _ in range(600):
        if len(placed) >= 16:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        r = w.r.choice((2.0, 2.4, 2.8))
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, r) or any(math.hypot(x - a, z - b) < r + c + 0.6 for a, b, c in placed):
            continue
        if toadstool(w, x, z, w.r.randint(4, 9), 'purple_wool' if len(placed) % 2 else 'green_wool', r=r):
            placed.append((x, z, r))
    assert len(placed) >= 6, ('too few toadstools fit', len(placed))
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def mangrove_bog():
    """Mangroves with their trunks in black water, small pools between, and the air hanging heavy."""
    w = Bog(1205, paths=roads(1205), hills=1.0)
    w.scatter(DECOR, 90)
    pools = 0
    for _ in range(200):
        if pools >= 3:
            break
        x, z = w.r.randint(-12, 12), w.r.randint(-12, 12)
        if math.hypot(x, z) < 13 and clear_of(w, x, z, 3):
            w.pool(x, z, 2, 2, y=0, bed='clay', edge='mud')
            pools += 1
    placed = []
    for _ in range(500):
        if len(placed) >= 14:
            break
        x, z = w.r.randint(-16, 16), w.r.randint(-16, 16)
        if math.hypot(x, z) > 16 or not clear_of(w, x, z, 2.6) or any(math.hypot(x - a, z - b) < 5 for a, b in placed):
            continue
        if w.tree(x, z, 'mangrove_log', 'mangrove_leaves', h=w.r.randint(5, 8), r=3):
            placed.append((x, z))
    assert len(placed) >= 8, ('too few trees fit', len(placed))
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def spider_den():
    """Pale cocoons stuck to the ground in webbing, black mounds with mouths, and nothing alive in sight."""
    w = Bog(1206, paths=roads(1206), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(400):
        if made >= 6:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 3):
            continue
        y = w.top(x, z)
        if made % 2 == 0:
            w.ball(x, y + 2, z, 1.4, 2.2, 'white_wool')
            w.put(x + 2, y + 3, z, 'cobweb')
            w.put(x, y + 5, z + 1, 'cobweb')
        else:
            w.ball(x, y + 1, z, 3.4, 2.6, 'blackstone', holes=0.1)
            w.put(x, y + 4, z, 'cobweb')
        made += 1
    assert made >= 4, ('too few cocoons fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def alchemy_lab():
    """A paved yard with tall glass tubes of green and purple on copper feet, pipes between them, and cauldrons in a row."""
    w = Bog(1207, paths=roads(1207, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    x0, x1, z0, z1 = 5, 17, -13, -5
    pad(w, x0, x1, z0, z1, PAVE, height=10)
    tubes = []
    for i, x in enumerate(range(x0 + 2, x1, 4)):
        glass = 'lime_stained_glass' if i % 2 else 'purple_stained_glass'
        w.put(x, 1, z0 + 3, 'waxed_copper_block')
        w.column(x, z0 + 3, 2, 6, glass)
        w.put(x, 7, z0 + 3, 'waxed_copper_block')
        tubes.append(x)
    for a, b in zip(tubes, tubes[1:]):                                       # the pipe between them
        w.line((a, 7, z0 + 3), (b, 7, z0 + 3), 'waxed_copper_block', 1)
    for x in range(x0 + 2, x1, 3):
        w.put(x, 1, z1 - 2, 'cauldron')
    w.column(x1 - 1, z0 + 1, 1, 9, 'mossy_stone_bricks')                     # a chimney
    w.put(x1 - 1, 10, z0 + 1, 'mossy_stone_brick_slab[type=bottom]')
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, (z0 + z1) // 2)]
    keep_clear(w)
    return w


def gas_vents():
    """Cones of black basalt with a bruise-coloured throat, set out across the ground in loose rings."""
    w = Bog(1208, paths=roads(1208), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(400):
        if made >= 8:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 2.8):
            continue
        base = w.top(x, z)
        for k in range(4):
            w.disc(x, base + 1 + k, z, 2.6 - k * 0.6, 'smooth_basalt')
        w.put(x, base + 4, z, 'purple_stained_glass')
        made += 1
    assert made >= 5, ('too few vents fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def giant_cauldron():
    """A bowl of black stone as big as a house, filled with green, on three squat legs, with a rim of polished stone."""
    w = Bog(1209, paths=roads(1209, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    cx, cz = 11, -9
    pad(w, cx - 6, cx + 6, cz - 6, cz + 6, PAVE, height=9)
    for dx in range(-6, 7):
        for dz in range(-6, 7):
            for y in range(1, 8):
                d = math.sqrt((dx / 5.0) ** 2 + (dz / 5.0) ** 2 + ((y - 4) / 3.4) ** 2)
                if 0.84 <= d <= 1.0:
                    w.put(cx + dx, y, cz + dz, 'blackstone')
                elif d < 0.84 and y == 5:
                    w.put(cx + dx, y, cz + dz, 'lime_concrete')
    for ang in (30, 150, 270):                                               # legs
        a = math.radians(ang)
        w.column(cx + round(4.4 * math.cos(a)), cz + round(4.4 * math.sin(a)), 1, 1, 'polished_blackstone')
    w.pave(PAVE)
    w.pois = [(cx - 8, 1, cz)]
    keep_clear(w)
    return w


def herb_garden():
    """Raised beds of mud brick full of ferns and flowers, the plants a witch would pick, in rows with paths between."""
    w = Bog(1210, paths=roads(1210), hills=0.8)
    w.scatter(DECOR, 60)
    made = 0
    for _ in range(500):
        if made >= 6:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        if math.hypot(x, z) > 14 or not clear_of(w, x, z, 3.2):
            continue
        for dx in range(-2, 3):
            for dz in range(-1, 2):
                y = w.top(x + dx, z + dz)
                if y is None:
                    continue
                if abs(dx) == 2 or abs(dz) == 1:
                    w.put(x + dx, y + 1, z + dz, 'mud_bricks')
                else:
                    w.put(x + dx, y, z + dz, 'moss_block')
                    w.put(x + dx, y + 1, z + dz, w.r.choice(['fern', 'allium', 'azure_bluet', 'red_tulip', 'cornflower', 'lily_of_the_valley']))
        made += 1
    assert made >= 4, ('too few beds fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def boardwalk():
    """One broad black pool across the road, crossed on a boardwalk, with froglight lamps on spruce posts along its edge."""
    w = Bog(1211, paths=roads(1211), hills=0.8)
    w.scatter(DECOR, 70)
    w.pool(0, 0, 6, 2, y=0, bed='clay', edge='moss_block')
    made = 0
    for a in range(0, 360, 30):
        x, z = round(9.5 * math.cos(math.radians(a))), round(9.5 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 0.8):
            y = w.top(x, z)
            if y is not None and w[(x, y, z)] in w.SOFT:
                w.column(x, z, y + 1, y + 3, 'spruce_fence')
                w.put(x, y + 4, z, LIGHT)
                made += 1
    assert made >= 4, ('too few lamps fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 9)]
    keep_clear(w)
    return w


def frog_pond():
    """Two ponds under lily pads, frogspawn in the shallows, ochre lights on the bank for the frogs to sit under."""
    w = Bog(1212, paths=roads(1212), hills=1.0)
    w.scatter(DECOR, 80)
    sites = []
    for _ in range(300):
        x, z = w.r.randint(-12, 12), w.r.randint(-12, 12)
        if len(sites) < 2 and math.hypot(x, z) < 12 and clear_of(w, x, z, 4.4) and all(math.hypot(x - a, z - b) > 9 for a, b in sites):
            w.pool(x, z, 3, 2, y=0, bed='clay', edge='moss_block')
            sites.append((x, z))
    assert sites, 'no room for a pond'
    for x, z in sites:
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if w.get((x + dx, 0, z + dz)) == 'water' and noise(x + dx, z + dz, 3, 2) > 0.45:
                    w.put(x + dx, 1, z + dz, 'lily_pad')
        if (x + 4, z) in w.ground and clear_of(w, x + 4, z, 0.6):
            w.column(x + 4, z, 1, 2, 'spruce_fence')
            w.put(x + 4, 3, z, 'ochre_froglight')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def trash_heap():
    """Heaps of broken things: planks, cobble, black wool, grey concrete, all heaped together and half sunk in the mud."""
    w = Bog(1213, paths=roads(1213), hills=1.2)
    w.scatter(DECOR, 80)
    junk = ['cobblestone', 'oak_planks', 'black_wool', 'gray_concrete', 'mossy_cobblestone', 'spruce_planks', 'tuff', 'gray_wool', 'dark_oak_planks']
    made = 0
    for _ in range(400):
        if made >= 4:
            break
        x, z = w.r.randint(-13, 13), w.r.randint(-13, 13)
        r = w.r.randint(3, 4)
        if math.hypot(x, z) + r > 15 or not clear_of(w, x, z, r + 0.6):
            continue
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                d = math.hypot(dx, dz)
                if d <= r:
                    h = int((r - d) * 1.1 + noise(x + dx, z + dz, 4, 2) * 2) + 1
                    for y in range(1, h + 1):
                        w.put(x + dx, y, z + dz, w.r.choice(junk))
        made += 1
    assert made >= 2, ('too few heaps fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def sludge_falls():
    """A low cliff of tuff with a fall of green running down its face into a shallow bed of lime, and a mossy ledge beside it."""
    w = Bog(1214, paths=roads(1214, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 80)
    x0, x1, z0, z1 = 9, 16, -14, -7
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, z) not in w.ground:
                continue
            for y in range(1, 9 - (x - x0) // 3):
                w.put(x, y, z, 'tuff' if (x + y + z) % 4 else 'mossy_cobblestone')
    fx = x0 - 1
    for z in range(z0 + 2, z1 - 1):                                          # the fall itself, down the west face
        for y in range(1, 8):
            w.put(fx, y, z, 'lime_stained_glass' if y % 2 else 'lime_concrete')
    for x in range(fx - 3, fx):
        for z in range(z0 + 1, z1):
            if (x, z) in w.ground and (x, z) not in w.road:
                w.put(x, 0, z, 'lime_concrete')
    w.pave(PAVE)
    w.pois = [(fx - 5, 1, (z0 + z1) // 2)]
    keep_clear(w)
    return w


def swamp_hut():
    """A hut on four stilts of mangrove, its floor above the water, a roof of spruce, a lantern at the door."""
    w = Bog(1215, paths=roads(1215, [(0, 0), (4, -5), (8, -9)]), hills=1.0)
    w.scatter(DECOR, 90)
    x0, x1, z0, z1 = 9, 15, -13, -7
    pad(w, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 'mud_bricks', height=10)
    for sx in (x0, x1):
        for sz in (z0, z1):
            w.column(sx, sz, 1, 3, 'mangrove_log')
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.put(x, 4, z, 'spruce_planks')
            if x in (x0, x1) or z in (z0, z1):
                for y in range(5, 8):
                    if not (x == x0 and (z0 + z1) // 2 - 1 <= z <= (z0 + z1) // 2 and y < 7):
                        w.put(x, y, z, 'spruce_planks' if not (y == 6 and (x + z) % 3 == 0) else 'purple_stained_glass_pane')
    for k in range(4):
        for x in range(x0 - 1 + k, x1 + 2 - k):
            for z in range(z0 - 1 + k, z1 + 2 - k):
                if x in (x0 - 1 + k, x1 + 1 - k) or z in (z0 - 1 + k, z1 + 1 - k):
                    w.put(x, 8 + k, z, 'spruce_slab[type=bottom]')
    w.pave(PAVE)
    w.pois = [(x0 - 3, 1, (z0 + z1) // 2)]
    keep_clear(w)
    return w


PIECES = [camp, venom_spire, toxic_pools, spore_forest, mangrove_bog, spider_den, alchemy_lab, gas_vents, giant_cauldron, herb_garden, boardwalk,
          frog_pond, trash_heap, sludge_falls, swamp_hut]

if __name__ == '__main__':
    write('poison', PIECES)
