"""The four halls at the ends of the Deep Campus's wings (29 x 17 x 29), in the look of the reactor, the hub and the side rooms.

One shell: deepslate walls between basalt ribs seven apart, stepped copper ledges with lamps, a beamed ceiling. Each hall is built round one great thing you
see from the door. The way in is a 7-wide, 5-tall door in the middle of the west side.
Loot per hall is fixed (docs/LABORATORY-DESIGN.md): cargo bay 2 supply; containment 2 specimen + 1 supply; resonance lab 1 specimen + 1 supply; auditorium 1 supply.

Preview: py -3 tools/laboratory_halls.py --peek [out_dir] [hall[:view] ...]
"""
import contextlib
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from laboratory_structures import chest, pot  # noqa: E402
from lab_kit import Piece, BARREL, DEAD_LAMP, bulb, chain, door, door_clear_inside, lantern, sign, slab_state, stair  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, drop_lone_posts, is_air, masonry, railing, solid, state  # noqa: E402
from laboratory_rooms import CHISELED, GRATE, OLD_GRATE, SCREEN, STONE, TUFF, VALVE, WOOD, WOOD_TOP, desk  # noqa: E402
from laboratory_wings import COPPER, OLD_COPPER, webs  # noqa: E402

W, H, D, MID = 29, 17, 29, 14
AGED, GREEN = "minecraft:waxed_exposed_copper", "minecraft:waxed_weathered_copper"
STEP = 7                                            # the ribs stand seven apart: 0, 7, 14, 21, 28


@contextlib.contextmanager
def sized(width, height, step):
    """The same shell and wall helpers for a square hall of another size (the Security Lab's atrium): ribs `step` apart, the ledges as far under the roof."""
    global W, H, D, MID, STEP
    keep = W, H, D, MID, STEP
    W, H, D, MID, STEP = width, height, width, width // 2, step
    try: yield
    finally: W, H, D, MID, STEP = keep


def shell(name, seed, dead=0.1, entrance=True):
    p, up = Piece(name, W, H, D, seed), H - 17
    for x in range(W):
        for z in range(D):
            a, b = min(x, W - 1 - x), min(z, D - 1 - z)
            m, along = min(a, b), z if a <= b else x
            rib, beam = along % STEP == 0, x % STEP == 0 or z % STEP == 0
            for y in range(H):
                if y == 0: s_ = STONE if m <= 1 or beam else "minecraft:deepslate_tiles"
                elif y == H - 1: s_ = STONE if beam else masonry(p)
                elif m == 0: s_ = {1: TUFF, 9 + up: "minecraft:tuff_bricks", 10 + up: "minecraft:chiseled_tuff_bricks"}.get(y) or masonry(p)
                elif m == 1 and (rib or a == b): s_ = STONE if y == 1 else CHISELED if y == 10 + up else BASALT
                elif y == 11 + up and m == 1 or y == 12 + up and m <= 2: s_ = "minecraft:tuff_bricks" if m < y - 10 - up else OLD_COPPER
                elif y == 13 + up and m <= 3: s_ = "minecraft:tuff_bricks" if m < 3 else bulb(0) if along % STEP in (3, 4) and p.chance(1 - dead) else OLD_COPPER
                elif y == 14 + up and m <= 4: s_ = "minecraft:tuff_bricks" if m < 4 else STONE
                elif y == 15 + up and beam: s_ = STONE
                else: s_ = AIR
                p.set(x, y, z, s_)
    mid = [STEP * k + o for k in (1, 2) for o in (3, 4)]
    for x in mid:
        for z in mid: p.set(x, H - 1, z, DEAD_LAMP if p.chance(dead) else bulb(0))
    if entrance: door(p, "west", MID, half=3, height=5, enter=True, frame="minecraft:tuff_bricks")
    return p


def finish(p, web=7):
    """Lamps on the ribs that are still free, cobwebs, a clear doorway."""
    for i in range(STEP, W - 1, STEP):
        for side, (ax, az) in SIDES.items():
            if side == "west" and i == MID: continue
            x, z = (i, 2 if az < 0 else D - 3) if az else (2 if ax < 0 else W - 3, i)
            if all(is_air(p, x, y, z) for y in (4, 5, 6)) and solid(p, x + ax, 5, z + az):
                p.set(x, 5, z, bulb(0)); p.set(x, 6, z, slab_state("tuff_brick")); p.set(x, 4, z, stair("polished_deepslate", side, "top"))
    webs(p, web)
    drop_lone_posts(p)
    door_clear_inside(p, "west", MID, 3, 5, depth=2)
    return p


def on(p, side, i, y, depth, s_):
    ax, az = SIDES[side]
    p.set(*((W - 1 - depth if ax > 0 else depth, y, i) if ax else (i, y, D - 1 - depth if az > 0 else depth)), s_)


def bay(side, n):
    """The free cells of the n-th recess of a wall (0..3), six wide."""
    return [i for i in range(STEP * n + 1, STEP * n + STEP) if 1 < i < W - 2]


def window(p, side, n, glass, y0=3, y1=8):
    for i in bay(side, n):
        for y in range(y0, y1 + 1):
            if 2 <= i % STEP <= STEP - 2 and y0 < y < y1: on(p, side, i, y, 0, "minecraft:sea_lantern"); on(p, side, i, y, 1, f"minecraft:{glass}_stained_glass")
            else: on(p, side, i, y, 1, OLD_COPPER if y in (y0, y1) else CHISELED)


def pipes(p, side, n, y1=10):
    for i in bay(side, n):
        k = i % STEP
        if k in (2, 3, 5):
            for y in range(1, y1 + 1): on(p, side, i, y, 1, OLD_COPPER if y in (1, 6, y1) else VALVE if y == 3 and k == 3 else {2: AGED, 3: GREEN, 5: AGED}[k])
        else: on(p, side, i, 1, 1, OLD_COPPER)


def guide(p, cells, every=4):
    """A lit line in the floor."""
    for n, (x, z) in enumerate(cells): p.set(x, 0, z, "minecraft:sea_lantern" if n % every == 0 else "minecraft:waxed_weathered_cut_copper")


def hazard(p, cells):
    for x, z in cells: p.set(x, 0, z, "minecraft:yellow_terracotta" if (x + z) % 4 < 2 else "minecraft:polished_blackstone")


def fitting(p, x, z, y):
    """A hanging lamp cross on a chain."""
    for yy in range(y + 1, H - 1):
        if is_air(p, x, yy, z): p.set(x, yy, z, chain())
    p.set(x, y, z, OLD_COPPER)
    for ax, az in SIDES.values(): p.set(x + ax, y, z + az, bulb(0))


# ================================================================ the halls
def hangar():
    p = shell("cx_hangar", 3001)
    cx, cz = 15, MID
    for x in range(W):                                              # the pad: a hazard ring with landing lights in it
        for z in range(D):
            r, a = math.hypot(x - cx, z - cz), math.atan2(z - cz, x - cx) + math.pi
            if 7.4 < r <= 8.5: p.set(x, 0, z, "minecraft:yellow_terracotta" if int(a / (math.pi / 10)) % 2 else "minecraft:polished_blackstone")
            elif 6.4 < r <= 7.4 and int(a / (math.pi / 12) + 0.5) % 3 == 0: p.set(x, 0, z, "minecraft:sea_lantern")
    guide(p, [(x, 11) for x in range(2, 7)]); guide(p, [(x, 17) for x in range(2, 7)])
    # Pod 2: a copper hull lying in its cradle, a glass nose to the west, one hatch open on the south side
    for x in range(8, 23):
        r = 3.35 * (1 - ((x - 15) / 7.6) ** 4) ** 0.5
        for y in range(1, 8):
            for z in range(cz - 4, cz + 5):
                d = math.hypot(y - 4, z - cz)
                if d > r: continue
                hull = d > r - 1 or x in (8, 22)
                if not hull: s_ = AIR
                elif x <= 11 and y >= 4: s_ = "minecraft:cyan_stained_glass" if x != 11 else COPPER
                elif x in (12, 18): s_ = "minecraft:waxed_exposed_cut_copper"
                elif y == 5 and 13 <= x <= 17: s_ = "minecraft:light_blue_stained_glass"
                else: s_ = GREEN if y <= 2 else "minecraft:waxed_copper_block" if y == 3 else AGED
                p.set(x, y, z, s_)
    for x in (11, 19):                                              # the cradle
        for sz in (-1, 1):
            p.set(x, 1, cz + 3 * sz, STONE); p.set(x, 2, cz + 3 * sz, stair("polished_deepslate", "north" if sz > 0 else "south")); p.set(x, 1, cz + 2 * sz, STONE)
            p.set(x, 1, cz + 4 * sz, stair("polished_deepslate", "north" if sz > 0 else "south"))
    for x in (14, 15, 16):
        p.set(x, 1, cz + 2, STONE); p.set(x, 1, cz + 3, stair("polished_deepslate", "north"))
        for z in (cz + 2, cz + 3):
            for y in (2, 3, 4): p.set(x, y, z, AIR)
    p.set(15, 6, cz, "minecraft:sea_lantern"); p.set(19, 6, cz, bulb(0)); p.set(11, 2, cz, VALVE); p.set(11, 3, cz, SCREEN); p.set(12, 2, cz, stair("dark_oak", "east"))
    for z in (cz - 1, cz + 1): p.set(18, 2, z, stair("dark_oak", "east"))
    for y in (3, 4, 5): p.set(23, y, cz, "minecraft:waxed_cut_copper" if y != 4 else VALVE)                   # the engine bell
    for z in (cz - 1, cz + 1): p.set(23, 4, z, "minecraft:waxed_cut_copper")
    # a gantry crane under the ceiling: two rails, a bridge, and a crate on the hook
    for z in (5, 23):
        for x in range(1, W - 1): p.set(x, 11, z, STONE if x % STEP else OLD_COPPER)
    for z in range(6, 23):
        for x in (5, 6): p.set(x, 11, z, OLD_COPPER if z % 4 else COPPER)
    for x in (5, 6):
        for z in (21, 22): p.set(x, 10, z, VALVE); p.set(x, 5, z, "minecraft:stripped_spruce_wood[axis=y]"); p.set(x, 6, z, OLD_GRATE)
    for y in (7, 8, 9): p.set(5, y, 21, chain()); p.set(6, y, 22, chain())
    goods = ("minecraft:stripped_spruce_wood[axis=y]", "minecraft:stripped_spruce_wood[axis=x]", "minecraft:waxed_copper_block", "minecraft:hay_block[axis=y]", pot(), VALVE, AIR)
    for side, x0, x1 in (("north", 2, 19), ("south", 6, 26)):       # racks two deep up both side walls, three boards high
        for x in range(x0, x1 + 1):
            for depth in (1, 2):
                post = x % STEP == 0 or x in (x0, x1)
                for y in range(1, 9):
                    if post: s_ = BASALT if depth == 2 or x in (x0, x1) else None
                    elif y in (3, 6): s_ = WOOD_TOP
                    elif y in (1, 4, 7): s_ = p.pick(*goods)
                    elif y in (2, 5) : s_ = p.pick(goods[0], AIR, AIR) if "spruce" in state(p, x, y - 1, depth if side == "north" else D - 1 - depth) else AIR
                    else: s_ = OLD_COPPER if depth == 2 else AIR
                    if s_: on(p, side, x, y, depth, s_)
    for z in range(8, 21):                                          # the roller door, shut, with warning lights either side
        for y in range(1, 10):
            edge = z in (8, 20)
            p.set(27, y, z, BASALT if edge else OLD_COPPER if y == 9 else "minecraft:waxed_weathered_cut_copper" if y % 2 else GREEN)
        p.set(26, 9, z, OLD_COPPER if z % 3 else VALVE)
    for z in (9, 14, 19): p.set(26, 8, z, bulb(0))
    hazard(p, [(x, z) for x in (25, 26) for z in range(9, 20)])
    for x in range(21, 28):                                         # the cargo office in the north-east corner
        for z in range(1, 8):
            wall = x == 21 or z == 7
            for y in range(1, 6):
                if y == 5: s_ = OLD_COPPER if wall or (x + z) % 3 else bulb(0)
                elif wall: s_ = BASALT if (x, z) in ((21, 7), (21, 1), (27, 7)) else AIR if z == 7 and x in (23, 24) and y <= 3 else STONE if y == 1 else "minecraft:orange_stained_glass" if y < 4 else "minecraft:tuff_bricks"
                elif is_air(p, x, y, z): s_ = AIR
                else: continue
                p.set(x, y, z, s_)
    desk(p, [(x, 2) for x in (23, 24, 25)], screens=((24, 2),), lamps=((25, 2),)); p.set(24, 1, 3, stair("dark_oak", "south"))
    p.container(26, 1, 5, "supply", BARREL)
    p.container(2, 1, 25, "supply", BARREL)
    for x, z, h in ((2, 26, 2), (3, 26, 1), (3, 25, 1), (2, 24, 1)):
        for y in range(1, h + 1): p.set(x, y, z, "minecraft:stripped_spruce_wood[axis=y]")
    window(p, "west", 0, "orange"); window(p, "west", 3, "orange")
    fitting(p, 10, 8, 10); fitting(p, 20, 20, 10)
    sign(p, 1, 2, 20, "east", ["CARGO BAY", "Max load 4 tonnes", "Max Snorlax: 1", ""], wood="dark_oak")
    sign(p, 27, 3, 22, "west", ["OUTBOUND", "Pod 3: fuelled.", "Pod 3: gone.", ""], wood="dark_oak")
    return finish(p)


def tank(p, cx, cz, glass, broken):
    """A tank seven wide from the floor to the pipes in the roof, lit from below and above. Water stays behind stained glass, which never decays."""
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 4, cz + 5):
            d, post = math.hypot(x - cx, z - cz), abs(x - cx) == abs(z - cz)
            if d > 3.5:
                if d <= 4.4: p.set(x, 0, z, "minecraft:polished_blackstone" if (x + z) % 2 else "minecraft:waxed_weathered_cut_copper")
                continue
            wall = d > 2.6
            for y in range(1, 15):
                if y >= 12:
                    if d > 1.5: continue
                    s_ = OLD_COPPER if y == 12 else AGED if d > 0.5 else GREEN
                elif y == 11: s_ = OLD_COPPER if wall or (x + z) % 2 else "minecraft:sea_lantern"
                elif y == 1: s_ = OLD_COPPER if wall else "minecraft:sea_lantern" if (x + z) % 2 else "minecraft:soul_sand"
                elif wall:
                    s_ = BASALT if post else COPPER if y in (2, 10) else VALVE if y == 6 and min(abs(x - cx), abs(z - cz)) == 0 else OLD_COPPER if y == 6 else f"minecraft:{glass}_stained_glass"
                    if broken and x < cx and not post and 2 <= y <= 8 and not (y == 8 and z != cz): s_ = AIR
                elif broken: s_ = AIR
                elif d < 0.5: s_ = "minecraft:bubble_column[drag=false]" if (x + z) % 2 == 0 else "minecraft:water[level=0]"
                else: s_ = "minecraft:water[level=0]"
                p.set(x, y, z, s_)


def flight(p, x0, zs, y0, y1):
    """Steps climbing east, with a solid cheek under them."""
    for k, y in enumerate(range(y0, y1 + 1)):
        for z in zs:
            p.set(x0 + k, y, z, stair("deepslate_brick", "east"))
            for yy in range(y0, y): p.set(x0 + k, yy, z, "minecraft:deepslate_bricks" if yy < y - 1 else masonry(p))


def containment_hall():
    p = shell("cx_containment_hall", 3002)
    tank(p, 22, 6, "light_blue", False); tank(p, 22, MID, "purple", True); tank(p, 22, 22, "lime", False)
    for z in (10, 18):                                              # lit pilasters between the tanks
        for y in range(1, 11): p.set(26, y, z, BASALT if y not in (4, 5, 6) else "minecraft:sea_lantern"); p.set(25, y, z, OLD_COPPER if y in (3, 7) else "minecraft:magenta_stained_glass" if y in (4, 5, 6) else STONE)
    # two observation decks, one before each outer tank; between them the broken tank is in plain sight from the door
    deck, top = set(), 6
    for x in (14, 15, 16):
        for z in (*range(3, 10), *range(19, 26)):
            p.set(x, top, z, STONE if x != 15 else bulb(0) if z % 6 == 2 else GRATE if p.chance(0.75) else OLD_GRATE); deck.add((x, z))
    for z in (6, 22):
        for x in (17, 18):
            if is_air(p, x, top, z): p.set(x, top, z, GRATE); deck.add((x, z))
    for zs in ((3, 4), (24, 25)): flight(p, 8, zs, 1, top)
    for z in (8, 20):
        for y in range(1, top): p.set(15, y, z, STONE if y == 1 else CHISELED if y == top - 1 else BASALT)
    railing(p, top, deck | {(13, z) for z in (3, 4, 24, 25)}, skip={(13, z) for z in (3, 4, 24, 25)})
    for z in (3, 4, 24, 25): p.set(14, top + 1, z, AIR)
    desk(p, [(9, z) for z in range(11, 18)], screens=((9, 12), (9, 14), (9, 16)), lamps=((9, 11), (9, 17)))      # the keepers' desk looks at the tanks
    for z in (12, 14, 16): p.set(8, 1, z, stair("dark_oak", "west"))
    for z in range(2, 27):
        p.set(12, 0, z, "minecraft:yellow_terracotta" if z % 4 < 2 else "minecraft:polished_blackstone")
    for x, z in ((19, 13), (18, 14), (17, 14), (17, 15), (16, 15), (15, 14), (14, 13), (13, 13), (12, 14), (11, 9), (11, 10), (12, 11), (12, 12), (10, 8), (9, 8), (8, 7)): p.set(x, 0, z, "minecraft:sculk")
    for x in range(1, 7):                                           # the evidence cage in the south-west corner
        for z in range(21, 28):
            if not is_air(p, x, 2, z) or x != 6 and z != 21: continue
            for y in range(1, 7):
                s_ = BASALT if (x, z) in ((6, 21), (2, 21), (6, 27)) else OLD_COPPER if y in (1, 6) else "minecraft:iron_bars"
                if x == 6 and z in (23, 24) and y <= 3: s_ = AIR
                p.set(x, y, z, s_)
    p.container(2, 1, 23, "specimen", chest("east")); p.container(2, 1, 25, "specimen", chest("east"))
    p.set(2, 1, 24, STONE); p.set(2, 2, 24, lantern(False))
    for i in bay("north", 0) + bay("west", 0):                      # sample shelves in the north-west corner
        side = "north" if i in bay("north", 0) and is_air(p, i, 2, 1) else "west"
        for y in range(1, 6): on(p, side, i, y, 1, WOOD_TOP if y in (2, 4) else p.pick("minecraft:purple_stained_glass", "minecraft:light_blue_stained_glass", "minecraft:lime_stained_glass", VALVE) if y != 5 else OLD_COPPER)
    for i in bay("west", 0):
        for y in range(1, 6): on(p, "west", i, y, 1, WOOD_TOP if y in (2, 4) else p.pick("minecraft:purple_stained_glass", "minecraft:light_blue_stained_glass", VALVE) if y != 5 else OLD_COPPER)
    p.container(3, 1, 3, "supply", BARREL)
    window(p, "north", 1, "purple"); window(p, "south", 1, "purple"); pipes(p, "north", 2); pipes(p, "south", 2)
    fitting(p, 7, 8, 9); fitting(p, 7, 20, 9)
    sign(p, 1, 3, 20, "east", ["CONTAINMENT", "HALL", "Tanks 1-3", "Tap the glass: 0"], wood="dark_oak")
    sign(p, 19, 7, 12, "west", ["TANK 2", "Subject escaped", "SEE SECURITY", ""], wood="dark_oak")
    return finish(p)


def grand_lab():
    p = shell("cx_grand_lab", 3003)
    c, cy, ry = MID, 8, 5                          # the ball hangs above the ring the coils carry
    for x in range(W):                                              # rings in the floor round the Array
        for z in range(D):
            r, a = math.hypot(x - c, z - c), math.atan2(z - c, x - c) + math.pi
            if 7.4 < r <= 8.4: p.set(x, 0, z, "minecraft:sea_lantern" if int(a / (math.pi / 16) + 0.5) % 4 == 0 else "minecraft:waxed_weathered_cut_copper")
            elif 5.5 < r <= 6.4: p.set(x, 0, z, "minecraft:waxed_exposed_cut_copper")
            elif r <= 2.5: p.set(x, 1, z, OLD_COPPER if r > 1.5 else "minecraft:sea_lantern")
            elif r <= 3.3: p.set(x, 1, z, stair("polished_deepslate", ("west" if x > c else "east") if abs(x - c) >= abs(z - c) else ("north" if z > c else "south")))
    for n in range(8):                                              # eight coils carrying a copper ring
        x, z = round(c + 5.4 * math.cos((n + 0.5) * math.pi / 4)), round(c + 5.4 * math.sin((n + 0.5) * math.pi / 4))
        for y in range(1, ry + 1): p.set(x, y, z, STONE if y == 1 else COPPER if y == 2 else VALVE if y == ry else AGED if y % 2 else "minecraft:waxed_copper_block")
        p.set(x, ry + 1, z, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x in range(c - 6, c + 7):
        for z in range(c - 6, c + 7):
            if 4.8 < math.hypot(x - c, z - c) <= 5.8 and is_air(p, x, ry, z): p.set(x, ry, z, OLD_COPPER if (x + z) % 3 else COPPER)
    for y in range(cy - 5, cy + 6):                                 # a second ring standing upright through it, foot on the base, head on the beam from the roof
        for z in range(c - 5, c + 6):
            if 3.5 < math.hypot(y - cy, z - c) <= 4.9 and y > 1 and is_air(p, c, y, z): p.set(c, y, z, GREEN if (y + z) % 2 else AGED)
    for x in range(c - 3, c + 4):                                   # the heart: a ball of light
        for z in range(c - 3, c + 4):
            for y in range(cy - 3, cy + 4):
                r = math.dist((x, y, z), (c, cy, c))
                if r <= 1.2: p.set(x, y, z, "minecraft:sea_lantern")
                elif r <= 2.5: p.set(x, y, z, "minecraft:cyan_stained_glass" if (x + y + z) % 4 else "minecraft:light_blue_stained_glass")
    for y in range(2, cy - 2): p.set(c, y, c, "minecraft:light_blue_stained_glass" if y != 2 else COPPER)
    for y in range(cy + 3, H - 1): p.set(c, y, c, VALVE if y == 13 else "minecraft:sea_lantern" if y == 11 else BASALT if y > 13 else "minecraft:light_blue_stained_glass")
    kit = ("minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]", "minecraft:cauldron", lantern(False), SCREEN, "minecraft:potted_azalea_bush", "minecraft:purple_stained_glass")
    for side in ("north", "south"):                                 # benches down both walls under lit cabinets
        for n in range(4):
            for i in bay(side, n):
                on(p, side, i, 1, 1, TUFF if i % 2 else VALVE); on(p, side, i, 1, 2, STONE)
                if i % 3 != 1: on(p, side, i, 2, 2, kit[(i * 5 + n) % len(kit)])
                on(p, side, i, 2, 1, OLD_COPPER); on(p, side, i, 4, 0, "minecraft:sea_lantern")
                on(p, side, i, 4, 1, "minecraft:red_stained_glass" if (n + (side == "north")) % 2 else "minecraft:light_blue_stained_glass"); on(p, side, i, 5, 1, OLD_COPPER); on(p, side, i, 3, 1, slab_state("polished_deepslate", "top"))
    for x0, z in ((4, 7), (21, 7), (4, 21), (21, 21)):              # four islands
        for x in range(x0, x0 + 4): p.set(x, 1, z, STONE if x in (x0, x0 + 3) else VALVE)
        p.set(x0, 2, z, lantern(False)); p.set(x0 + 1, 2, z, SCREEN); p.set(x0 + 2, 2, z, kit[0]); p.set(x0 + 3, 2, z, kit[5])
        for x in (x0 + 1, x0 + 2): p.set(x, 1, z + (1 if z < c else -1), stair("dark_oak", "south" if z < c else "north"))
    for z0 in (8, 16):                                              # fume cupboards on the east wall, the specimen locker between them
        for z in range(z0, z0 + 5):
            for y in range(1, 7):
                edge = z in (z0, z0 + 4)
                p.set(26, y, z, BASALT if edge else OLD_COPPER if y in (1, 6) else "minecraft:light_blue_stained_glass")
                p.set(27, y, z, STONE if edge or y == 1 else "minecraft:sea_lantern" if y == 6 else kit[(z + y) % 2] if y == 2 else AIR)
    p.container(26, 1, MID, "specimen", chest("west"))
    for z in (13, 15): p.set(26, 1, z, STONE); p.set(26, 2, z, SCREEN)
    p.container(26, 1, 4, "supply", BARREL)
    window(p, "west", 0, "red"); window(p, "west", 3, "red"); pipes(p, "east", 0); pipes(p, "east", 3)
    guide(p, [(x, 11) for x in range(2, 7)]); guide(p, [(x, 17) for x in range(2, 7)])
    sign(p, 1, 2, 20, "east", ["RESONANCE LAB", "The Array", "Pokemon respond", "to the hum."], wood="dark_oak")
    sign(p, 1, 2, 8, "east", ["NEVER RUN THE", "ARRAY WITH THE", "DOOR OPEN", ""], wood="dark_oak")
    return finish(p)


def auditorium():
    p = shell("cx_auditorium", 3004)
    guide(p, [(x, MID) for x in range(2, 18)])
    for z0, z1 in ((2, 9), (19, 26)):                               # two raked blocks of seats rising to the west, a stair up the middle of each
        aisle = (z0 + 3, z0 + 4)
        for k in range(6):
            for x in (16 - 2 * k, 15 - 2 * k):
                for z in range(z0, z1 + 1):
                    for y in range(1, k + 1): p.set(x, y, z, "minecraft:deepslate_bricks" if y < k else STONE)
                    if k and x % 2 == 0 and z in (z0 + 1, z1 - 1): p.set(x, k, z, bulb(1))          # aisle lights in the risers
                    if x % 2 == 0: continue
                    if z in aisle: p.set(x, k + 1, z, stair("deepslate_brick", "west"))
                    elif p.chance(0.94): p.set(x, k + 1, z, stair("dark_oak" if k % 2 else "mangrove", "west"))
        inner = z1 + 1 if z0 == 2 else z0 - 1                        # a stepped cheek wall along the central aisle, a lamp in every other step
        for k in range(1, 6):
            for x in (16 - 2 * k, 15 - 2 * k):
                for y in range(1, k + 2): p.set(x, y, inner, TUFF if y == 1 else bulb(0) if y == k + 1 and k in (2, 4) and x % 2 == 0 else "minecraft:tuff_bricks" if y <= k else CHISELED)
        for z in range(min(z0, inner), max(z1, inner) + 1):          # the back of the stand: a copper panel with a lit slot between two posts
            post = z in (inner, z0 + 3, z0 + 4) or z in (2, 26)
            for y in range(1, 7 if z == inner else 6): p.set(5, y, z, TUFF if y == 1 else BASALT if post else "minecraft:sea_lantern" if y == 3 else OLD_COPPER)
            if not post: p.set(4, 3, z, "minecraft:blue_stained_glass"); p.set(4, 2, z, OLD_COPPER); p.set(4, 4, z, OLD_COPPER); p.set(4, 1, z, STONE)
            else:
                for y in range(1, 6): p.set(4, y, z, BASALT if 1 < y < 5 else STONE)
            p.set(4, 5, z, STONE)
    for x in range(19, 27):                                         # the stage
        for z in range(5, 24):
            p.set(x, 1, z, (VALVE if z % 4 else bulb(0)) if x == 19 else WOOD)
    for z in (13, 14, 15): p.set(18, 1, z, stair("polished_deepslate", "east"))
    for z in range(6, 23):                                          # the screen, still lit
        for y in range(2, 12):
            edge = z in (6, 22) or y in (2, 11)
            dark = (z, y) in ((17, 8), (18, 8), (18, 7), (19, 9), (10, 4))
            p.set(26, y, z, BASALT if z in (6, 22) else OLD_COPPER if edge else "minecraft:black_stained_glass" if dark else "minecraft:light_blue_stained_glass" if 9 <= z <= 19 and y in (5, 8) else "minecraft:cyan_stained_glass")
            if not edge: p.set(27, y, z, "minecraft:sea_lantern" if not dark else STONE)
    for z in range(4, 25):                                          # the pelmet and the curtains
        for y in (10, 11): p.set(24, y, z, "minecraft:red_wool" if y == 10 and z % 2 else WOOD)
        if z in (4, 5, 23, 24):
            for y in range(1, 10): p.set(24, y, z, "minecraft:red_wool" if y > 1 or z in (4, 24) else WOOD)
    for z in range(3, 26):                                          # a lighting bar over the front of the stage
        p.set(20, 10, z, bulb(0) if z % 4 == 2 else GRATE)
        if z in (4, 11, 17, 24):
            for y in range(11, H - 1):
                if is_air(p, 20, y, z): p.set(20, y, z, chain())
    desk(p, [(23, z) for z in range(11, 18)], lamps=())             # the panel's table, on the stage
    for z in range(11, 18): p.set(23, 1, z, WOOD); p.set(23, 2, z, STONE)
    p.set(23, 3, 12, SCREEN); p.set(23, 3, 16, SCREEN); p.set(23, 3, 11, lantern(False)); p.set(23, 3, 17, lantern(False))
    for z in (12, 14, 16): p.set(24, 2, z, stair("dark_oak", "east"))
    for z in range(10, 19):                                         # the projection box over the door
        for x in (1, 2, 3):
            for y in range(7, 11): p.set(x, y, z, OLD_COPPER if y in (7, 10) else BASALT if z in (10, 18) else ("minecraft:tinted_glass" if z in (12, 13, 15, 16) else SCREEN if z == 14 else STONE) if x == 3 else STONE)
    for z in (11, 17): p.set(3, 7, z, bulb(0))
    for side in ("north", "south"):                                 # lit panels high on the side walls, backstage pipes at the end
        for n in (0, 1, 2): window(p, side, n, "blue", 7, 10)
        pipes(p, side, 3)
    p.container(26, 1, 2, "supply", BARREL)
    p.set(25, 1, 26, "minecraft:stripped_spruce_wood[axis=y]"); p.set(26, 1, 26, "minecraft:stripped_spruce_wood[axis=y]"); p.set(26, 2, 26, lantern(False)); p.set(26, 1, 25, pot())
    fitting(p, 9, MID, 10)
    sign(p, 1, 3, 20, "east", ["AUDITORIUM", "Quarterly review:", "Attendance: all", "Outcomes: none"], wood="dark_oak")
    sign(p, 27, 3, 24, "west", ["STAGE DOOR", "Performers only", "", ""], wood="dark_oak")
    return finish(p)


END_HALLS = {"hangar": (hangar, 3), "containment_hall": (containment_hall, 3), "grand_lab": (grand_lab, 3), "auditorium": (auditorium, 3)}
DOOR = ((1.6, 2.7, 14.5), (16, 5, 14), 92)
VIEWS = {"hangar": ((24.5, 8.5, 24.5), (12, 3, 12), 95), "containment_hall": ((14.5, 8.7, 24.5), (20, 5, 8), 95), "grand_lab": ((3.5, 9.5, 4.5), (15, 5, 15), 95), "auditorium": ((21.5, 4.7, 21.5), (4, 5, 10), 95)}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    for name in argv[1:] or END_HALLS:
        name, _, which = name.partition(":")
        views = [("door", *DOOR, "day"), ("high", *VIEWS[name], "day")]
        for f in K.peek(END_HALLS[name][0](), out, "new_" + name, [v for v in views if which in ("", v[0])], size=(1500, 800)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
