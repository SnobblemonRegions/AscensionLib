"""The fifteen islands a Dragon expedition is made of, one structure file each:
ascensionlib/src/main/resources/data/ascensionlib/structure/atlas/dragon/<name>.nbt. Run `python tools/atlas_dragon.py`.

Built with atlas_grass.py's Island class and its walk checks, so the same rules hold: every dock and point of interest can be walked to and
back from, every island has open ground for wild Pokemon, and the camp's south side is the way home. A dragon's mountain range under the night
sky: blackstone and deepslate ground, obsidian and crying obsidian, purpur, bone, gold and amethyst. Nothing here holds items and nothing burns
(no fire, no lava; light comes from shroomlight, end rods and crying obsidian). The finale is the Dragon's Roost, a tall spire with a stair up
its flank to the ledge where the boss waits, a crown of gold and bone at the top."""
import math

import atlas_grass
from atlas_common import clear_of, roads, tent
from atlas_grass import D, DOCKS, Island, walkable, wild_spots, write
from atlas_islands import lamp, noise

# end rods and iron bars are not a floor to stand on
atlas_grass.THIN = atlas_grass.THIN + ('iron_bars', 'end_rod', 'dragon_head')

ROCK = ['deepslate', 'tuff', 'blackstone', 'obsidian', 'smooth_basalt']
PAVE = 'polished_blackstone_bricks'
DB, CDB, PD = 'deepslate_bricks', 'cracked_deepslate_bricks', 'polished_deepslate'
PUR, PPIL = 'purpur_block', 'purpur_pillar'
BONE, GOLD, OBS, CRY = 'bone_block', 'gold_block', 'obsidian', 'crying_obsidian'
DECOR = ['cobbled_deepslate_wall'] * 2 + ['deepslate_brick_slab[type=bottom]'] * 3 + ['purpur_slab[type=bottom]'] * 2 + ['bone_block'] * 2 \
    + ['end_rod'] * 2
GROUND = {'blackstone', 'deepslate', 'tuff', 'obsidian', 'smooth_basalt', 'polished_blackstone_bricks', 'gravel', 'coarse_dirt', 'dirt',
          'deepslate_bricks', 'purpur_block', 'calcite', 'crying_obsidian', 'gilded_blackstone', 'bone_block', 'gold_block', 'raw_gold_block',
          'end_stone_bricks', 'polished_deepslate', 'amethyst_block'}


class Lair(Island):
    """A Grass island's machinery on black rock."""
    SOFT = GROUND
    LIQUIDS = ('water',)

    def __init__(self, seed, **kw):
        kw.setdefault('top', 'blackstone')
        kw.setdefault('soil', 'deepslate')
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


def ruin_walls(w, x0, x1, z0, z1, door, height=5, seed=21, gap=0.35, mats=(DB, CDB, PUR)):
    """Walls broken where the noise says; {door} is (wall x or None, z range) left open."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and not (x == door[0] and door[1][0] <= z <= door[1][1]):
                n = noise(x * 3, z * 3, seed, 3)
                for y in range(1, height + 1):
                    if n + (height - y) * 0.1 > gap:
                        w.put(x, y, z, mats[2] if n > 0.62 else mats[1] if n > 0.5 else mats[0])


# ------------------------------------------------------------------- the fifteen

def camp():
    """Where a player arrives: tents, lamp posts, an egg on a plinth, and the way home behind them."""
    w = Lair(901, docks=(0, 1, 3), paths=[[(0, -D), (0, 12)], [(D, 0), (7, 2), (0, 0)], [(-D, 0), (-7, 2), (0, 0)]])
    for x0, z0, wool in ((-10, -8, 'purple_wool'), (10, -9, 'gray_wool'), (-11, 8, 'black_wool')):
        tent(w, x0, z0, wool)
    for x, z in ((-3, -3), (4, -3), (-4, 9), (4, 9)):
        lamp(w, x, z, post='dark_oak_fence', light='shroomlight')
    w.column(4, -9, 1, 2, 'cobbled_deepslate_wall')                          # an egg on a plinth
    w.ball(4, 4, -9, 1.7, 2.1, 'purple_concrete')
    w.put(3, 4, -9, 'magenta_glazed_terracotta')
    w.put(5, 5, -9, 'magenta_glazed_terracotta')
    for x in range(-2, 3):
        for z in range(5, 15):
            w.put(x, 0, z, DB if z > 9 else 'gravel')
            for y in range(1, 6):
                w.clear(x, y, z)
    for x in (-3, 3):                                                        # a gate of two obsidian posts at the south end
        w.column(x, 14, 1, 4, OBS)
        w.put(x, 5, 14, CRY)
    w.pave(PAVE)
    w.scatter(DECOR, 70)
    w.pois = [(0, 1, 7), (0, 1, 12)]
    return w


def roost():
    """A tall spire of deepslate with a stair up its flank to the ledge where the boss waits, and a crown of gold and bone on top."""
    ring = [(round(12 * math.cos(math.radians(a))), round(12 * math.sin(math.radians(a)))) for a in range(0, 361, 20)]
    w = Lair(902, paths=[ring] + [[DOCKS[i], (DOCKS[i][0] * 12 // D, DOCKS[i][1] * 12 // D)] for i in range(4)] + [[(0, 12), (0, 8)]],
             r=20, hills=1.5, depth=16)
    for y in range(1, 40):
        rr = max(2.6, 5.6 - y * 0.08)
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if math.hypot(dx, dz) <= rr:
                    n = noise(dx + y, dz, 9, 3)
                    w.put(dx, y, dz, PD if n > 0.72 else CDB if n > 0.5 else DB)
    w.disc(0, 40, 0, 5.4, 'deepslate_brick_slab[type=bottom]')                # the crown: a nest of gold with ribs of bone round it
    for ang in range(0, 360, 45):
        a = math.radians(ang)
        ex, ez = round(5 * math.cos(a)), round(5 * math.sin(a))
        w.line((ex, 41, ez), (round(2 * math.cos(a)), 47, round(2 * math.sin(a))), BONE)
    w.ball(0, 41, 0, 2.6, 1.6, GOLD)
    w.put(0, 44, 0, 'end_rod')
    w.pave(PAVE)
    w.spiral(5.8, 9.4, 90, 265, 1, 16, wood='deepslate_brick', rail=False)
    bx, bz = 17, -2                                                          # the boss ledge, where the stair ends
    for x in range(bx - 9, bx + 10):
        for z in range(bz - 9, bz + 10):
            d = math.hypot(x - bx, z - bz)
            if d <= 8.4 and math.hypot(x, z) > 9.4:
                w.put(x, 15, z, PUR if d < 6 else DB)
                for y in range(16, 24):
                    w.clear(x, y, z)
            elif 8.4 < d <= 9.5 and math.hypot(x, z) > 11:
                w.put(x, 15, z, DB)
                w.put(x, 16, z, 'cobbled_deepslate_wall')
                if (x + z) % 5 == 0:
                    w.put(x, 17, z, CRY)
    w.line((0, 9, 0), (bx - 2, 14, bz), DB, 1)
    for a in range(0, 360, 60):                                              # claws of obsidian clutching the flank
        t = math.radians(a)
        ex, ez = round(11 * math.cos(t)), round(11 * math.sin(t))
        w.line((round(4 * math.cos(t)), 26, round(4 * math.sin(t))), (ex, 33, ez), OBS)
        w.line((ex, 33, ez), (round(ex * 0.7), 37, round(ez * 0.7)), OBS)
    w.scatter(DECOR, 60)
    w.pois = [(bx, 16, bz)]
    keep_clear(w)
    return w


def dragon_skull():
    """A giant skull of bone, jaws open towards the road, eye sockets dark, teeth in two rows."""
    w = Lair(903, paths=roads(903), hills=1.2)
    w.scatter(DECOR, 70)
    x0, x1, z0, z1 = 7, 18, -14, -3
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.put(x, 0, z, DB)
            for y in range(1, 9):
                w.clear(x, y, z)
    for x in range(x0 + 2, x1 + 1):                                          # the cranium, a shell
        for z in range(z0, z1 + 1):
            for y in range(3, 9):
                d = math.hypot((z - (z0 + z1) / 2) / 5.6, (y - 3) / 5.2) + max(0, (x0 + 5 - x)) * 0.02
                if 0.8 <= d <= 1.0 and (x < x1 or y < 8):
                    w.put(x, y, z, BONE)
    for x in range(x0, x1 - 2):                                              # the snout
        for z in range(z0 + 3, z1 - 2):
            for y in range(2, 5):
                if y in (2, 4) or z in (z0 + 3, z1 - 3):
                    w.put(x, y, z, BONE)
    for z in range(z0 + 3, z1 - 2, 2):                                       # teeth, top row and bottom row
        w.put(x0, 1, z, BONE)
        w.put(x0, 4, z, BONE)
    for sz in (z0 + 4, z1 - 4):                                              # the sockets, black
        for dx in range(0, 3):
            for dy in range(0, 3):
                w.put(x0 + 4 + dx, 5 + dy, sz, 'blackstone')
        w.put(x0 + 5, 6, sz, CRY)
    w.pave(PAVE)
    w.pois = [(4, 1, -9)]
    keep_clear(w)
    return w


def treasure_hoard():
    """Mounds of gold and raw gold, heaped round a crater of coins, with a few gilded stones strewn over the ground."""
    w = Lair(904, paths=roads(904), hills=1.2)
    w.scatter(DECOR + ['gilded_blackstone'] * 3, 90)
    made, sites, done = 0, [], []
    for _ in range(300):
        sites.append((w.r.randint(-12, 12), w.r.randint(-12, 12), w.r.randint(3, 5)))
    for x, z, r in sites:
        if made < 4 and math.hypot(x, z) + r < 16 and clear_of(w, x, z, r + 0.5) and all(math.hypot(x - a, z - b) > r + c + 1 for a, b, c in done):
            done.append((x, z, r))
            for dx in range(-r, r + 1):
                for dz in range(-r, r + 1):
                    d = math.hypot(dx, dz)
                    if d <= r:
                        h = int((r - d) * 0.9 + noise(x + dx, z + dz, 5, 2) * 2) + 1
                        for y in range(1, h + 1):
                            w.put(x + dx, y, z + dz, GOLD if noise(x + dx, y, 7, 2) > 0.45 else 'raw_gold_block')
            made += 1
    assert made >= 2, ('too few hoards fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def egg_nest():
    """Three clutches of enormous eggs, each in a ring of bone and coarse earth, speckled in purple and magenta."""
    w = Lair(905, paths=roads(905), hills=1.0)
    w.scatter(DECOR, 90)
    made, nests = 0, []
    spots = []
    for _ in range(300):
        spots.append((w.r.randint(-12, 12), w.r.randint(-12, 12)))
    for x, z in spots:
        if made >= 3 or math.hypot(x, z) > 12 or not clear_of(w, x, z, 4.6) or any(math.hypot(x - a, z - b) < 10 for a, b in nests):
            continue
        nests.append((x, z))
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                d = math.hypot(dx, dz)
                if d <= 4.2:
                    w.put(x + dx, 0, z + dz, 'coarse_dirt')
                if 3.0 <= d <= 4.2:
                    w.put(x + dx, 1, z + dz, BONE if (dx + dz) % 2 else 'coarse_dirt')
        for ex, ez, er in ((0, 0, 2.2), (2, 2, 1.6), (-2, 1, 1.5)):
            w.ball(x + ex, 1 + int(er) + 1, z + ez, er, er * 1.35, 'purple_concrete')
            for dx in range(-3, 4):
                for dy in range(0, 6):
                    for dz in range(-3, 4):
                        if w.get((x + ex + dx, 2 + dy, z + ez + dz)) == 'purple_concrete' and noise(dx + dy * 3, dz + ez, 11, 2) > 0.62:
                            w.put(x + ex + dx, 2 + dy, z + ez + dz, 'magenta_glazed_terracotta')
        made += 1
    assert made >= 2, ('too few nests fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def rib_cage():
    """The ribs of a dead dragon arching over the island in rows, the spine a bone road overhead."""
    w = Lair(906, paths=roads(906), hills=1.0)
    w.scatter(DECOR, 90)
    for z in (-13, -9, -5, 6, 10, 14):
        for ang in range(0, 181, 6):
            a = math.radians(ang)
            x, y = round(9 * math.cos(a)), round(9 * math.sin(a)) + 1
            if (x, z) not in w.road or y > 4:
                w.put(x, y, z, BONE)
                if ang % 30 == 0:
                    w.put(x, y, z + 1, BONE)
    for z in range(-14, 15):                                                 # the spine, high up
        w.put(0, 11, z, BONE if z % 2 else PPIL)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def obsidian_pillars():
    """A ring of tall obsidian pillars, each capped in crying obsidian, round a flat of polished stone."""
    w = Lair(907, paths=roads(907), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for a in range(0, 360, 36):
        x, z = round(10.5 * math.cos(math.radians(a))), round(10.5 * math.sin(math.radians(a)))
        if clear_of(w, x, z, 1.2):
            h = 7 + (a // 36) % 4 * 2
            w.column(x, z, 1, h, OBS)
            w.put(x, h + 1, z, CRY)
            made += 1
    assert made >= 6, ('too few pillars fit', made)
    w.disc(0, 0, 0, 4.4, 'polished_blackstone')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def purpur_ruins():
    """A broken hall of purpur and end stone, one wall whole, with pillars still standing in rows."""
    w = Lair(908, paths=roads(908, [(0, 0), (4, -6), (7, -10)]), hills=1.2)
    w.scatter(DECOR, 90)
    x0, x1, z0, z1 = 8, 19, -14, -6
    pad(w, x0, x1, z0, z1, 'end_stone_bricks', height=10)
    ruin_walls(w, x0, x1, z0, z1, (x0, (-11, -9)), height=6, seed=25, mats=('end_stone_bricks', PUR, PPIL))
    for z in range(z0 + 1, z1):
        for y in range(1, 9):
            w.put(x1, y, z, 'end_stone_bricks')
    for x in range(x0 + 3, x1 - 2, 3):
        for z in (z0 + 2, z1 - 2):
            w.column(x, z, 1, w.r.randint(3, 6), PPIL)
    w.pave(PAVE)
    w.pois = [(13, 1, -10)]
    keep_clear(w)
    return w


def scale_ridge():
    """A spine of black scales running across the island, each one a step taller, broken wherever a road crosses."""
    w = Lair(909, paths=roads(909), hills=1.0)
    w.scatter(DECOR, 80)
    for z in range(-15, 16):
        for x in (8, 9, 10):
            if (x, z) in w.road:
                continue
            h = 2 + int(noise(x, z, 4, 2) * 2) + (1 if z % 3 == 0 else 0) + (1 if x == 9 else 0)
            for y in range(1, h + 1):
                w.put(x, y, z, PD if y == h else DB)
            if z % 3 == 0 and x == 9:
                w.put(x, h + 1, z, OBS)
                w.put(x, h + 2, z, OBS)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def meteor_crater():
    """A bowl of crying obsidian where something fell from the sky, ringed by a lip of broken obsidian."""
    w = Lair(910, paths=roads(910), hills=1.0)
    w.scatter(DECOR, 70)
    cx, cz = 9, -9
    if not clear_of(w, cx, cz, 8):
        cx, cz = -9, 9
    assert clear_of(w, cx, cz, 8), 'no room for a crater'
    for dx in range(-8, 9):
        for dz in range(-8, 9):
            d = math.hypot(dx, dz)
            if d <= 6.2:
                depth = int((6.2 - d) / 2)
                for y in range(-depth + 1, 6):
                    w.clear(cx + dx, y, cz + dz)
                w.put(cx + dx, -depth, cz + dz, CRY if d < 3 else 'blackstone')
            elif d <= 7.6:
                for y in range(1, 1 + 1 + int(noise(cx + dx, cz + dz, 6, 2) * 2)):
                    w.put(cx + dx, y, cz + dz, OBS)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def dragon_shrine():
    """A stone dragon on a plinth, wings half open and neck raised, with end rods round its base."""
    w = Lair(911, paths=roads(911, [(0, 0), (4, -6), (7, -9)]), hills=1.2)
    w.scatter(DECOR, 80)
    cx, cz = 11, -9
    pad(w, cx - 5, cx + 5, cz - 5, cz + 5, DB, height=14)
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for y in range(1, 3):
                w.put(cx + dx, y, cz + dz, PD)
    w.ball(cx, 4, cz, 2.8, 1.9, DB)                                          # the body
    w.line((cx, 5, cz), (cx - 2, 9, cz), DB, 1)                              # the neck
    w.ball(cx - 3, 10, cz, 1.8, 1.4, DB)                                     # the head
    w.put(cx - 5, 10, cz, DB)
    w.put(cx - 4, 11, cz + 1, CRY)
    w.put(cx - 4, 11, cz - 1, CRY)
    w.line((cx + 2, 4, cz), (cx + 6, 3, cz), DB, 1)                          # the tail
    for sz in (-1, 1):                                                       # wings: two slanted sheets
        for k in range(7):
            for j in range(4):
                w.put(cx + 1 - j, 5 + k // 2 + j // 2, cz + sz * (3 + k), PD)
    for ang in range(0, 360, 60):
        a = math.radians(ang)
        w.put(cx + round(4.4 * math.cos(a)), 3, cz + round(4.4 * math.sin(a)), 'end_rod')
    w.pave(PAVE)
    w.pois = [(cx - 6, 1, cz)]
    keep_clear(w)
    return w


def amethyst_fangs():
    """Great fangs of amethyst standing up out of calcite, leaning together in clusters."""
    w = Lair(912, paths=roads(912), hills=1.4)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(300):
        if made >= 7:
            break
        x, z = w.r.randint(-15, 15), w.r.randint(-15, 15)
        if math.hypot(x, z) > 15 or not clear_of(w, x, z, 3.2):
            continue
        h = w.r.randint(7, 13)
        for y in range(0, h):
            rr = max(0.6, 2.4 * (1 - y / h))
            w.disc(x, y, z, rr, 'calcite' if y < 2 else 'amethyst_block')
        made += 1
    assert made >= 4, ('too few fangs fit', made)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def battle_ruins():
    """What a long fight left behind: broken walls, a toppled siege frame and rows of spiked barricades."""
    w = Lair(913, paths=roads(913), hills=1.2)
    w.scatter(DECOR, 90)
    made = 0
    for _ in range(400):
        if made >= 10:
            break
        x, z = w.r.randint(-14, 14), w.r.randint(-14, 14)
        horiz = w.r.random() < 0.5
        ln, h = w.r.randint(3, 6), w.r.randint(2, 4)
        cells = [(x + (i if horiz else 0), z + (0 if horiz else i)) for i in range(ln)]
        if any(math.hypot(a, b) > 15 or not clear_of(w, a, b, 0.9) for a, b in cells):
            continue
        for k, (a, b) in enumerate(cells):
            for y in range(1, h + 1):
                if noise(a, b + y, 3, 2) + (h - y) * 0.1 > 0.3:
                    w.put(a, y, b, DB if noise(a, b, 8, 2) > 0.4 else CDB)
        made += 1
    assert made >= 6, ('too few walls fit', made)
    sx, sz = -9, -9
    if clear_of(w, sx, sz, 4):                                               # a siege frame lying on its side
        for k in range(6):
            w.put(sx + k, 1, sz, 'dark_oak_log')
            w.put(sx + k, 1, sz + 3, 'dark_oak_log')
        for k in (0, 3, 5):
            w.line((sx + k, 1, sz), (sx + k, 1, sz + 3), 'dark_oak_planks')
        w.line((sx, 2, sz), (sx + 4, 4, sz), 'dark_oak_log')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def slayer_camp():
    """A dragonslayers' camp left in a hurry: tents, a ballista on a mount, sandbags of gravel and soul lanterns still lit."""
    w = Lair(914, paths=roads(914, [(0, 0), (4, -6), (7, -10)]), hills=1.0)
    w.scatter(DECOR, 90)
    for x0, z0, wool in ((-10, -8, 'gray_wool'), (9, 9, 'light_gray_wool'), (-10, 9, 'brown_wool')):
        if clear_of(w, x0, z0, 4):
            tent(w, x0, z0, wool)
    bx, bz = 11, -9
    if clear_of(w, bx, bz, 3):                                               # the ballista
        w.column(bx, bz, 1, 2, 'dark_oak_fence')
        w.line((bx - 3, 3, bz), (bx + 3, 4, bz), 'dark_oak_log')
        w.line((bx, 3, bz - 2), (bx, 3, bz + 2), 'dark_oak_planks')
        w.put(bx - 3, 3, bz, 'iron_bars')
    for x in range(-14, 15, 4):
        if clear_of(w, x, 13, 0.6):
            w.put(x, 1, 13, 'gravel')
            w.put(x, 2, 13, 'soul_lantern')
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


def dragon_gate():
    """A great gate of obsidian and purpur straddling the road, ringed in crying obsidian, with a keystone of gold."""
    w = Lair(915, paths=[[(0, -D), (0, D)], [(-D, 0), (0, 0)], [(D, 0), (0, 0)]], hills=1.2)
    w.scatter(DECOR, 90)
    for sx in (-6, 6):
        for dz in (-1, 0, 1):
            for y in range(1, 15):
                w.put(sx, y, -4 + dz, OBS if y % 4 else CRY)
        w.put(sx, 15, -4, 'shroomlight')
    for x in range(-6, 7):
        for dz in (-1, 0, 1):
            w.put(x, 15, -4 + dz, PPIL if abs(x) < 5 else OBS)
            w.put(x, 16, -4 + dz, PUR)
    for k in range(-4, 5):                                                   # the arch's curve, hung under the lintel
        if abs(k) > 2:
            w.put(k, 14 - (k * k - 9) // 3, -4, CRY)
    w.put(0, 17, -4, GOLD)
    w.pave(PAVE)
    w.pois = [(0, 1, 0)]
    keep_clear(w)
    return w


PIECES = [camp, roost, dragon_skull, treasure_hoard, egg_nest, rib_cage, obsidian_pillars, purpur_ruins, scale_ridge, meteor_crater, dragon_shrine,
          amethyst_fangs, battle_ruins, slayer_camp, dragon_gate]

if __name__ == '__main__':
    write('dragon', PIECES)
