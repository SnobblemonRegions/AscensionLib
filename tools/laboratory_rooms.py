"""The Deep Campus's nine side rooms (21 x 12 x 21), in the look of the reactor, the hub and the wings.

One shell for all of them: deepslate walls between basalt ribs, a stepped copper-lipped ceiling with beams and lamps. Each room then has one thing you see
from the door, something on every wall, and its loot at the far end. The way in is a 5-wide, 4-tall door in the middle of the west side.
Loot per room is fixed (docs/LABORATORY-DESIGN.md): one supply crate each, except medical (+1 specimen), archive (+1 terminal), containment (2 specimen only).

Preview: py -3 tools/laboratory_rooms.py --peek [out_dir] [room ...]
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from laboratory_structures import chest, pot  # noqa: E402
from lab_kit import (Piece, BARREL, DEAD_LAMP, bed, bulb, candle, chain, door, door_clear_inside, iron_door, lantern, lectern, pane, sign, slab_state, stair)  # noqa: E402
from laboratory_reactor import AIR, BASALT, SIDES, is_air, masonry, solid, state  # noqa: E402
from laboratory_wings import COPPER, OLD_COPPER, berries, webs  # noqa: E402

W, H, D, MID = 21, 12, 21, 10
STONE, TUFF, CHISELED = "minecraft:polished_deepslate", "minecraft:polished_tuff", "minecraft:chiseled_tuff"
GRATE, OLD_GRATE, VALVE = "minecraft:waxed_copper_grate", "minecraft:waxed_exposed_copper_grate", "minecraft:waxed_chiseled_copper"
WOOD, WOOD_TOP = "minecraft:dark_oak_planks", slab_state("dark_oak", "top")
SCREEN = bulb(3)                                    # an oxidised bulb: the green glow of a terminal that never went off


def shell(name, seed, dead=0.12):
    p = Piece(name, W, H, D, seed)
    for x in range(W):
        for z in range(D):
            a, b = min(x, W - 1 - x), min(z, D - 1 - z)
            m, along = min(a, b), z if a <= b else x
            rib = along % 5 == 0
            for y in range(H):
                if y == 0: s_ = STONE if m <= 1 or x % 5 == 0 or z % 5 == 0 else "minecraft:deepslate_tiles"
                elif y == H - 1: s_ = STONE if x % 5 == 0 or z % 5 == 0 else masonry(p)
                elif m == 0: s_ = {1: TUFF, 6: "minecraft:tuff_bricks", 7: "minecraft:chiseled_tuff_bricks"}.get(y) or masonry(p)
                elif m == 1 and (rib or a == b): s_ = STONE if y == 1 else CHISELED if y == 7 else BASALT
                elif y == 8 and m == 1 or y == 9 and m <= 2: s_ = "minecraft:tuff_bricks" if m < y - 7 else OLD_COPPER
                elif y == 10 and m <= 3: s_ = "minecraft:tuff_bricks" if m < 3 else bulb(0) if along % 5 == 2 and p.chance(1 - dead) else OLD_COPPER
                elif y == 10 and x % 5 == 0: s_ = STONE
                else: s_ = AIR
                p.set(x, y, z, s_)
    for x in (7, 8, 12, 13):                        # lamps between the beams
        for z in (6, 10, 14): p.set(x, H - 1, z, DEAD_LAMP if p.chance(dead) else bulb(0))
    door(p, "west", MID, half=2, height=4, enter=True, frame="minecraft:tuff_bricks")
    return p


def finish(p, web=5):
    """Lamps on the ribs that are still free, a clear doorway, cobwebs."""
    for i in (5, 10, 15):
        for side, (ax, az) in SIDES.items():
            if side == "west" and i == MID: continue
            x, z = (i, 2 if az < 0 else D - 3) if az else (2 if ax < 0 else W - 3, i)
            if all(is_air(p, x, y, z) for y in (4, 5, 6)) and solid(p, x + ax, 5, z + az):
                p.set(x, 5, z, bulb(0)); p.set(x, 6, z, slab_state("tuff_brick")); p.set(x, 4, z, stair("polished_deepslate", side, "top"))
    webs(p, web)
    door_clear_inside(p, "west", MID, 2, 4, depth=2)
    return p


def on(p, side, i, y, depth, s_):
    """One block on a wall: i along it, depth 0 the wall itself, 1 the recess between the ribs."""
    ax, az = SIDES[side]
    p.set(*((W - 1 - depth if ax > 0 else depth, y, i) if ax else (i, y, D - 1 - depth if az > 0 else depth)), s_)


def bay(side, n):
    """The free cells of the n-th recess of a wall (0..3)."""
    return [i for i in range(5 * n + 1, 5 * n + 5) if 1 < i < W - 2]


def window(p, side, n, glass):
    for i in bay(side, n):
        for y in (2, 3, 4, 5):
            if i % 5 in (2, 3) and y in (3, 4): on(p, side, i, y, 0, "minecraft:sea_lantern"); on(p, side, i, y, 1, f"minecraft:{glass}_stained_glass")
            else: on(p, side, i, y, 1, OLD_COPPER if y in (2, 5) else CHISELED)
        on(p, side, i, 1, 1, STONE)


def pipes(p, side, n):
    for i in bay(side, n):
        if i % 5 in (2, 3):
            for y in range(1, 8): on(p, side, i, y, 1, OLD_COPPER if y in (1, 7) else VALVE if y == 3 and i % 5 == 2 else "minecraft:waxed_exposed_copper" if i % 5 == 2 else "minecraft:waxed_weathered_copper")
        else: on(p, side, i, 1, 1, OLD_COPPER)


def shelves(p, side, n, fill, top=5):
    """Shelves to height `top`: `fill` gives what stands on each board."""
    for i in bay(side, n):
        for y in range(1, top + 1): on(p, side, i, y, 1, fill(i, y))


def cabinet(p, side, n):
    for i in bay(side, n):
        on(p, side, i, 1, 1, TUFF if i % 2 else VALVE); on(p, side, i, 2, 1, OLD_COPPER if i % 2 else COPPER); on(p, side, i, 3, 1, slab_state("polished_deepslate"))


def desk(p, cells, screens=(), lamps=()):
    for x, z in cells: p.set(x, 1, z, STONE)
    for x, z in screens: p.set(x, 2, z, SCREEN)
    for x, z in lamps: p.set(x, 2, z, lantern(False))


def lamp_ring(p, x, z, y, drop=None):
    """A hanging fitting: a copper cross with four lamps, on a chain."""
    for yy in range(y + 1, H - 1):
        if is_air(p, x, yy, z): p.set(x, yy, z, chain())
    p.set(x, y, z, OLD_COPPER)
    for ax, az in SIDES.values(): p.set(x + ax, y, z + az, bulb(0))
    if drop: p.set(x, y - 1, z, drop)


# ================================================================ the rooms
def greenhouse():
    p = shell("cx_greenhouse", 2001)
    cx, cz = 11, 10
    for x in range(3, 18):                                          # moss creeping out over the tiles
        for z in range(3, 18):
            if p.chance(0.42 - 0.035 * abs(math.hypot(x - cx, z - cz) - 4)): p.set(x, 0, z, p.pick("minecraft:moss_block", "minecraft:mossy_cobblestone", "minecraft:moss_block"))
    for x in range(cx - 4, cx + 5):                                 # the terrarium: a glass drum from floor to roof with a tree in it, one pane out
        for z in range(cz - 4, cz + 5):
            d = math.hypot(x - cx, z - cz)
            if d > 3.6: continue
            ring = d > 2.6
            for y in range(1, 10):
                if ring:
                    post = abs(x - cx) == abs(z - cz)
                    broken = x < cx and z > cz and 2 <= y <= 4
                    s_ = OLD_COPPER if y in (1, 6, 9) else AIR if broken and not post else BASALT if post else "minecraft:glass" if y in (3, 4, 5, 7) else "minecraft:lime_stained_glass"
                else: s_ = "minecraft:moss_block" if y == 1 else ("minecraft:shroomlight" if d < 1.2 else OLD_COPPER) if y == 9 else AIR
                p.set(x, y, z, s_)
    for x in range(cx - 2, cx + 3):
        for z in range(cz - 2, cz + 3):
            for y in range(4, 9):
                if state(p, x, y, z) == AIR and math.hypot(x - cx, z - cz) <= 2.6 and math.dist((x, y * 1.2, z), (cx, 7.4, cz)) < 2.7:
                    p.set(x, y, z, "minecraft:" + p.pick("azalea_leaves", "azalea_leaves", "flowering_azalea_leaves") + "[distance=1,persistent=true,waterlogged=false]")
            if (x, z) != (cx, cz) and is_air(p, x, 2, z) and state(p, x, 1, z) == "minecraft:moss_block": p.set(x, 2, z, p.pick("minecraft:fern", "minecraft:short_grass", "minecraft:azalea", AIR))
    for y in range(2, 6): p.set(cx, y, cz, "minecraft:oak_log[axis=y]")
    for z0, z1 in ((2, 5), (15, 18)):                               # raised beds along both walls under bars of grow lamps
        for x in range(4, 17):
            for z in range(z0, z1 + 1):
                rim = x in (4, 10, 16) or z in (z0, z1)
                if rim: p.set(x, 1, z, "minecraft:mud_bricks" if (x + z) % 5 else CHISELED); continue
                p.set(x, 1, z, "minecraft:moss_block" if p.chance(0.7) else "minecraft:rooted_dirt")
                p.set(x, 2, z, p.pick("minecraft:sweet_berry_bush[age=3]", "minecraft:fern", "minecraft:flowering_azalea", "minecraft:azalea", "minecraft:sweet_berry_bush[age=2]", "minecraft:short_grass", "minecraft:allium"))
        zc = 4 if z0 == 2 else 16
        for x in range(4, 17):
            p.set(x, 6, zc, (bulb(0) if p.chance(0.8) else DEAD_LAMP) if x % 3 == 1 else GRATE)
            if x in (5, 10, 15):
                for y in range(7, H - 1):
                    if is_air(p, x, y, zc): p.set(x, y, zc, chain())
    for n in (1, 2): window(p, "north", n, "lime"); window(p, "south", n, "lime")
    pipes(p, "east", 0); pipes(p, "east", 3)
    for z in range(8, 13): p.set(19, 1, z, "minecraft:mud_bricks" if z != 10 else STONE)      # the potting bench, with the crate at its end
    p.set(19, 2, 8, "minecraft:potted_fern"); p.set(19, 2, 9, "minecraft:potted_azalea_bush"); p.set(19, 2, 11, "minecraft:flower_pot"); p.set(19, 2, 12, lantern(False))
    p.set(18, 1, 7, "minecraft:composter[level=5]"); p.set(18, 1, 6, "minecraft:water_cauldron[level=3]")
    p.container(18, 1, 13, "supply", BARREL)
    for x in range(3, 18):
        for z in (6, 7, 13, 14):
            y = H - 2
            if is_air(p, x, y, z) and solid(p, x, y + 1, z) and "bulb" not in state(p, x, y + 1, z) and p.chance(0.3): berries(p, x, y, z, p.rng.randint(1, 4))
    sign(p, 1, 3, 13, "east", ["BOTANY", "Specimen 12 left", "through the vent.", "Water daily."], wood="dark_oak")
    sign(p, 1, 3, 7, "east", ["Please do not", "taste the berries.", "-- Mgmt", ""], wood="dark_oak")
    return finish(p)


def server_hall():
    p = shell("cx_server_hall", 2002)
    for x in range(3, 16): p.set(x, 0, MID, "minecraft:sea_lantern" if x % 3 == 0 else "minecraft:waxed_weathered_cut_copper")
    for x in (5, 8, 11, 14):                                        # eight rack rows: status lights in black stone, copper trays above
        for z in (*range(3, 9), *range(12, 18)):
            fallen = x == 8 and z in (12, 13, 14)
            for y in range(1, 7):
                if y == 1: s_ = "minecraft:polished_blackstone_bricks"
                elif y == 6: s_ = OLD_COPPER
                elif fallen: s_ = AIR
                elif z in (3, 8, 12, 17): s_ = BASALT                  # each rack: posts, then a drive bay, a row of lights, glass, a row of lights
                elif y in (3, 5): s_ = p.pick(bulb(3), bulb(3), bulb(3, False), bulb(3, False), "minecraft:chiseled_deepslate")
                elif y == 4: s_ = "minecraft:cyan_stained_glass"
                else: s_ = p.pick("minecraft:polished_blackstone", "minecraft:polished_blackstone", "minecraft:gilded_blackstone")
                p.set(x, y, z, AIR if fallen and y == 6 else s_)
    for x, y, z in ((9, 1, 12), (9, 1, 13), (10, 1, 13), (9, 2, 13), (10, 1, 15)): p.set(x, y, z, p.pick("minecraft:polished_blackstone", "minecraft:chiseled_deepslate", bulb(3, False)))
    for z in (5, 15):                                               # cable trays across the rows
        for x in range(3, 18):
            p.set(x, 8, z, GRATE if p.chance(0.75) else OLD_GRATE)
            if x in (5, 8, 11, 14): p.set(x, 7, z, chain())
            if x % 4 == 1:
                for y in (9, 10):
                    if is_air(p, x, y, z): p.set(x, y, z, chain())
    for z in range(6, 15):                                          # the node: a bowed wall of light at the far end, still thinking
        edge = z in (6, 14)
        for y in range(1, 10):
            x = 18 if 8 <= z <= 12 else 19
            for xx in range(x + 1, 20): p.set(xx, y, z, "minecraft:sea_lantern" if 2 <= y <= 7 and (y * 3 + z) % 5 else "minecraft:deepslate_bricks")
            p.set(x, y, z, BASALT if edge or z in (8, 12) else OLD_COPPER if y in (1, 5, 8, 9) else "minecraft:light_blue_stained_glass" if y == 4 else "minecraft:cyan_stained_glass")
            if x == 19 and not edge: p.set(20, y, z, "minecraft:sea_lantern" if 2 <= y <= 7 else STONE)
    desk(p, [(16, z) for z in range(8, 13)], screens=((16, 9), (16, 11)), lamps=((16, 8),))
    for z in (9, 11): p.set(15, 1, z, stair("dark_oak", "west"))
    for n in (0, 3): pipes(p, "north", n); pipes(p, "south", n)
    for n in (1, 2): window(p, "north", n, "cyan"); window(p, "south", n, "cyan")
    p.container(18, 1, 17, "supply", BARREL)
    sign(p, 1, 3, 7, "east", ["NODE ROOM 7", "Do NOT unplug", "the thing in", "rack 14."], wood="dark_oak")
    sign(p, 1, 3, 13, "east", ["UPTIME", "0 days", "since the surge", ""], wood="dark_oak")
    return finish(p)


def bunk(p, x, z, colour):
    """Two beds one above the other, heads to the east, on a dark oak frame."""
    for y, c in ((1, colour), (3, "gray")): p.set(x, y, z, bed(c, "east", "foot")); p.set(x + 1, y, z, bed(c, "east", "head"))
    for i in (0, 1): p.set(x + i, 2, z, WOOD_TOP)


def dormitory():
    p = shell("cx_dormitory", 2003)
    for z0, zf, inward in ((1, 6, 1), (D - 2, D - 7, -1)):          # four timber cabins a side under a loft
        for n, x0 in enumerate((0, 5, 10, 15)):
            for i in range(6):
                z = z0 + i * inward
                for y in range(1, 6): p.set(x0 + 5 if x0 < 15 else 20, y, z, state(p, x0 + 5 if x0 < 15 else 20, y, z) if x0 == 15 else WOOD if y in (1, 5) or i == 5 else "minecraft:spruce_planks")
                for x in range(x0 + 1, x0 + 5): p.set(x, 6, z, WOOD_TOP if is_air(p, x, 6, z) else state(p, x, 6, z))
            for x in range(x0 + 1, x0 + 5): p.set(x, 5, zf, "minecraft:stripped_dark_oak_log[axis=x]")
            if n == 3: continue
            bunk(p, x0 + 2, z0, ("light_blue", "cyan", "blue")[n])
            back = z0 + 2 * inward
            p.set(x0 + 4, 1, back, VALVE); p.set(x0 + 4, 2, back, lantern(False) if n % 2 == 0 else "minecraft:potted_dead_bush")
            p.set(x0 + 4, 1, back + inward, stair("dark_oak", "east"))
            for i in (2, 3): p.set(x0 + 2, 1, z0 + i * inward, "minecraft:light_blue_carpet"); p.set(x0 + 3, 1, z0 + i * inward, "minecraft:light_blue_carpet")
            for y in (1, 2, 3, 4): p.set(x0 + 4, y, zf, "minecraft:light_blue_wool")              # a curtain drawn back against the partition, floor to beam
            p.set(x0 + 2, 5, z0 + 3 * inward, lantern(True))
    for x in range(3, 19): p.set(x, 0, MID, "minecraft:waxed_weathered_cut_copper" if x % 4 else "minecraft:sea_lantern")
    for x in range(9, 15):                                          # the lounge: a rug, a low table, settees round it
        for z in range(8, 13): p.set(x, 1, z, "minecraft:gray_carpet" if x in (9, 14) or z in (8, 12) else "minecraft:light_blue_carpet")
    for x in (11, 12): p.set(x, 1, MID, WOOD); p.set(x, 2, MID, candle(3) if x == 11 else "minecraft:potted_fern")
    for x in (10, 11, 12, 13): p.set(x, 1, 8, stair("dark_oak", "north")); p.set(x, 1, 12, stair("dark_oak", "south"))
    lamp_ring(p, 11, MID, 8)
    for z, s_ in ((1, "minecraft:smoker[facing=south,lit=false]"),): p.set(17, 1, z, s_); p.set(18, 1, z, "minecraft:water_cauldron[level=2]"); p.set(16, 1, z, "minecraft:crafting_table")   # the galley
    for x in (16, 17, 18): p.set(x, 4, 1, WOOD_TOP)
    p.set(17, 5, 4, lantern(True)); p.set(17, 5, 16, lantern(True))
    for x in (16, 17, 18): p.set(x, 1, 19, TUFF if x % 2 else VALVE); p.set(x, 2, 19, OLD_COPPER)   # lockers
    p.container(17, 1, 17, "supply", BARREL)
    window(p, "east", 1, "light_blue"); window(p, "east", 2, "light_blue")
    sign(p, 19 - 1, 3, 15, "west", ["CREW LOUNGE", "Quiet hours", "after 22:00", ""], wood="dark_oak") if solid(p, 19, 3, 15) else None
    sign(p, 1, 3, 13, "east", ["DORMITORY B", "Lights out 22:00", "Leave the Voltorb", "alone."], wood="dark_oak") if is_air(p, 1, 3, 13) else None
    return finish(p)


def canteen():
    p = shell("cx_canteen", 2004)
    for z in (4, 7, 13, 16):                                        # four long tables with benches
        for x in range(4, 14):
            p.set(x, 1, z, "minecraft:stripped_spruce_log[axis=y]" if x in (4, 13) else slab_state("spruce", "top"))
            what = p.pick(AIR, AIR, AIR, candle(p.rng.randint(1, 3), p.chance(0.5)), "minecraft:flower_pot", "minecraft:candle[candles=1,lit=false,waterlogged=false]")
            if what != AIR: p.set(x, 2, z, what)
            for dz, f in ((-1, "north"), (1, "south")):
                if 4 < x < 13 and p.chance(0.92): p.set(x, 1, z + dz, stair("dark_oak", f))
    for x in (6, 11):
        for z in (4, 16): lamp_ring(p, x, z, 7)
    for z in range(3, 18):                                          # the serving line: copper fronts, a stone top, a hood with lamps over the stoves
        if 9 <= z <= 11: continue
        p.set(16, 1, z, VALVE if z % 3 == 0 else COPPER if z % 3 == 1 else OLD_COPPER); p.set(16, 2, z, slab_state("polished_deepslate"))
    for z in range(3, 18):
        if z % 5: 
            p.set(19, 1, z, ("minecraft:smoker[facing=west,lit=false]", "minecraft:furnace[facing=west,lit=false]", STONE)[z % 3])
            if z % 3 == 2: p.set(19, 2, z, "minecraft:cauldron")
            for y in (2, 3, 4): p.set(20, y, z, "minecraft:tuff_bricks" if (y + z) % 2 else TUFF)
        p.set(18, 6, z, bulb(0) if z % 4 == 2 else OLD_COPPER); p.set(18, 7, z, OLD_COPPER)
        if is_air(p, 19, 6, z): p.set(19, 6, z, OLD_COPPER)
        if is_air(p, 19, 7, z): p.set(19, 7, z, COPPER)
        if z in (4, 8, 12, 16): p.set(18, 5, z, chain()); p.set(18, 4, z, lantern(True))
    for y in (8, 9, 10):                                            # the flue
        for z in (9, 10, 11):
            if y < 10 or z == 10: p.set(18, y, z, "minecraft:waxed_exposed_copper")
    for x, z in ((2, 17), (3, 17), (2, 18), (4, 18)): p.set(x, 1, z, "minecraft:hay_block[axis=y]")      # stores in the south-west corner
    p.set(2, 2, 17, "minecraft:hay_block[axis=x]"); p.set(4, 2, 18, pot())
    p.container(3, 1, 18, "supply", BARREL)
    cabinet(p, "north", 0); window(p, "north", 1, "orange"); window(p, "north", 2, "orange"); window(p, "south", 1, "orange"); window(p, "south", 2, "orange"); pipes(p, "north", 3); pipes(p, "south", 3)
    sign(p, 1, 3, 7, "east", ["CANTEEN", "Tue: Sludge", "Wed: Sludge Deluxe", "Thu: Surprise"], wood="dark_oak")
    return finish(p)


def medical():
    p = shell("cx_medical", 2005)
    for x in range(3, 18):                                          # a pale tiled ward down the middle
        for z in range(4, 17): p.set(x, 0, z, "minecraft:smooth_stone" if (x + z) % 2 else "minecraft:polished_diorite") if 6 <= z <= 14 else None
    glass = pane("light_blue")
    for x in (3, 7, 12, 17):                                        # beds with their heads to the north wall, curtains between
        p.set(x, 1, 2, bed("white", "north", "foot")); p.set(x, 1, 1, bed("white", "north", "head"))
        p.set(x + (1 if x != 17 else -1), 1, 1, VALVE); p.set(x + (1 if x != 17 else -1), 2, 1, lantern(False) if x in (3, 12) else "minecraft:potted_dead_bush")
    for x in (3, 7):
        p.set(x, 1, 18, bed("white", "south", "foot")); p.set(x, 1, 19, bed("white", "south", "head")); p.set(x + 1, 1, 19, VALVE); p.set(x + 1, 2, 19, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]")
    for x, zs in ((5, (2, 3, 4)), (10, (2, 3, 4)), (15, (2, 3, 4)), (5, (16, 17, 18)), (10, (16, 17, 18))):
        for z in zs:
            for y in (1, 2, 3): p.set(x, y, z, glass)
    for side, n in (("north", 0), ("north", 1), ("north", 2), ("north", 3), ("south", 0), ("south", 1)):   # a lit strip over every bed
        for i in bay(side, n): on(p, side, i, 4, 1, bulb(0) if i % 5 == 2 else OLD_COPPER)
    for x in (9, 10, 11): p.set(x, 1, MID, "minecraft:smooth_quartz" if x != 10 else "minecraft:quartz_bricks")          # the operating table under its lamp
    p.set(9, 2, MID, "minecraft:white_carpet"); p.set(10, 2, MID, "minecraft:white_carpet"); p.set(11, 2, MID, "minecraft:light_blue_carpet")
    for x in range(9, 12):
        for z in range(9, 12): p.set(x, 6, z, "minecraft:sea_lantern" if (x + z) % 2 == 0 and (x, z) != (10, 10) else OLD_COPPER)
    for y in range(7, H - 1):
        if is_air(p, 10, y, MID): p.set(10, y, MID, chain())
    p.set(13, 1, 9, VALVE); p.set(13, 2, 9, SCREEN); p.set(13, 1, 11, VALVE); p.set(13, 2, 11, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]")
    for x in range(12, 20):                                         # the cold store: ice-blue glass, frost on the floor, the specimen locker inside
        for z in range(14, 20):
            edge, post = x == 12 or z == 14, (x, z) in ((12, 14), (15, 14), (18, 14), (12, 17))
            p.set(x, 0, z, STONE if edge else "minecraft:packed_ice")
            for y in range(1, 6):
                if edge: s_ = BASALT if post else OLD_COPPER if y in (1, 5) else "minecraft:light_blue_stained_glass"
                elif state(p, x, y, z) == AIR: s_ = AIR
                else: continue
                p.set(x, y, z, s_)
            if x < 19 and z < 19 or edge: p.set(x, 6, z, OLD_COPPER if edge or (x + z) % 3 else "minecraft:sea_lantern")
    for z in (15, 16):
        for y in (1, 2, 3): p.set(12, y, z, AIR)
    for x in (14, 16): p.set(x, 1, 19, "minecraft:blue_ice"); p.set(x, 2, 19, "minecraft:light_blue_stained_glass"); p.set(x, 3, 19, "minecraft:light_blue_stained_glass")
    p.container(18, 1, 17, "specimen", chest("west"))
    p.container(18, 1, 7, "supply", BARREL)
    cabinet(p, "east", 1); window(p, "east", 0, "light_blue"); shelves(p, "east", 2, lambda i, y: OLD_COPPER if y in (1, 5) else "minecraft:chiseled_bookshelf[facing=west,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=false,slot_3_occupied=false,slot_4_occupied=true,slot_5_occupied=false]")
    sign(p, 1, 3, 7, "east", ["MEDICAL BAY", "Pok\u00e9mon first,", "staff second.", ""], wood="dark_oak")
    sign(p, 11, 3, 17, "west", ["COLD STORE", "Samples 1-40", "Sample 23 is", "not a sample."], wood="dark_oak")
    return finish(p)


def workshop():
    p = shell("cx_workshop", 2006)
    cx, cz = 11, 10
    for x in range(cx - 5, cx + 6):                                 # Coil 9: a stepped base in a hazard ring, copper hoops round a glowing column
        for z in range(cz - 5, cz + 6):
            a, b, d = abs(x - cx), abs(z - cz), math.hypot(x - cx, z - cz)
            if 3.9 < d <= 4.9: p.set(x, 0, z, "minecraft:yellow_terracotta" if int((math.atan2(z - cz, x - cx) + math.pi) / (math.pi / 6)) % 2 else "minecraft:polished_blackstone")
            if d <= 3.4: p.set(x, 1, z, OLD_COPPER if d > 2.6 else "minecraft:polished_blackstone_bricks")
            if d <= 3.4 and d > 2.6 and a and b: p.set(x, 1, z, stair("cut_copper".replace("cut", "waxed_exposed_cut"), "west" if x > cx and a >= b else "east" if a >= b else "north" if z > cz else "south"))
            for y in range(2, 10):
                if a + b == 0: s_ = "minecraft:sea_lantern"
                elif a + b == 1: s_ = "minecraft:cyan_stained_glass" if y not in (2, 9) else OLD_COPPER
                elif y in (3, 5, 7) and max(a, b) == 2 and a + b <= 3: s_ = "minecraft:waxed_copper_block" if y != 5 else "minecraft:waxed_exposed_copper"
                elif y in (3, 5, 7) and a == b == 1: s_ = COPPER
                elif y in (2, 9) and a == b == 1: s_ = CHISELED
                else: continue
                p.set(x, y, z, s_)
    for x, z in ((cx - 2, cz - 2), (cx + 2, cz + 2), (cx - 2, cz + 2), (cx + 2, cz - 2)):
        for y in (2, 3, 4): p.set(x, y, z, BASALT if y < 4 else "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for z in (4, 16):                                               # a gantry crane: two rails, a bridge, a hoist with half a hoop on it
        for x in range(1, 20):
            if is_air(p, x, 9, z): p.set(x, 9, z, "minecraft:polished_deepslate")
    for z in range(5, 16): p.set(5, 9, z, OLD_COPPER if z % 3 else COPPER)
    p.set(5, 8, 13, VALVE)
    for y in (6, 7): p.set(5, y, 13, chain())
    for z in (12, 13, 14): p.set(5, 5, z, "minecraft:waxed_copper_block")
    tools = {2: "minecraft:anvil[facing=north]", 4: "minecraft:smithing_table", 7: "minecraft:grindstone[face=floor,facing=north]", 9: lantern(False), 12: "minecraft:stonecutter[facing=south]", 14: SCREEN, 17: "minecraft:anvil[facing=west]", 18: lantern(False)}
    for n in range(4):                                              # benches along the north wall with a rack of tools over them, stock along the south
        for i in bay("north", n):
            on(p, "north", i, 1, 1, WOOD_TOP if i % 5 in (2, 3) else WOOD)
            if i in tools: on(p, "north", i, 2, 1, tools[i])
            on(p, "north", i, 4, 0, GRATE if i % 2 else OLD_COPPER); on(p, "north", i, 5, 1, slab_state("polished_deepslate", "top"))
    for n in range(4): shelves(p, "south", n, lambda i, y: WOOD_TOP if y in (2, 4) else p.pick("minecraft:waxed_copper_block", "minecraft:waxed_exposed_copper", "minecraft:iron_block", VALVE, BASALT, AIR, "minecraft:stripped_spruce_log[axis=z]") if y in (1, 3) else AIR, top=4)
    pipes(p, "east", 0); window(p, "east", 1, "yellow"); window(p, "east", 2, "yellow"); pipes(p, "east", 3)
    desk(p, [(18, z) for z in (9, 10, 11)], screens=((18, 10),), lamps=((18, 11),)); p.set(17, 1, 10, stair("dark_oak", "west"))
    p.container(18, 1, 17, "supply", BARREL)
    sign(p, 1, 3, 7, "east", ["WORKSHOP", "Tools go back", "where you found", "them."], wood="dark_oak")
    sign(p, 1, 3, 13, "east", ["COIL 9", "Do not power on.", "Do not power on.", "DO NOT"], wood="dark_oak")
    return finish(p)


def archive():
    p = shell("cx_archive", 2007)
    for x in range(3, 15): p.set(x, 0, MID, "minecraft:brown_terracotta" if x % 4 else "minecraft:sea_lantern"); p.set(x, 0, 9, WOOD); p.set(x, 0, 11, WOOD)
    for z in (4, 7, 13, 16):                                        # four rows of stacks, seven shelves long either side of a cross aisle
        for x in range(3, 16):
            if x == 9: continue
            end = x in (3, 8, 10, 15)
            for y in range(1, 7):
                s_ = "minecraft:dark_oak_log[axis=y]" if end else WOOD if y in (1, 6) else "minecraft:bookshelf" if p.chance(0.9) else "minecraft:chiseled_bookshelf[facing=south,slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=false,slot_4_occupied=false,slot_5_occupied=true]"
                p.set(x, y, z, s_)
            if x == 5 or x == 13: p.set(x, 7, z, lantern(False))
    for x, y, z in ((11, 1, 14), (12, 1, 14), (12, 2, 14), (11, 1, 15)): p.set(x, y, z, "minecraft:bookshelf")        # one bay has emptied itself into the aisle
    for x in (11, 12):
        for y in (3, 4, 5): p.set(x, y, 13, AIR)
    for side in ("north", "south"):                                 # shelves right up the walls, ladders to reach them
        for n in range(4):
            shelves(p, side, n, lambda i, y: WOOD if y in (1, 4, 7) else "minecraft:bookshelf" if p.chance(0.93) else VALVE, top=7)
    for z, f in ((2, "south"), (18, "north")):
        for x in (4, 12):
            for y in range(1, 7): p.set(x, y, z, K.ladder(f))
    for z in range(5, 16):                                          # the director's study behind glass, with the terminal
        for y in range(1, 7):
            gate = 9 <= z <= 11 and y <= 3
            s_ = AIR if gate else BASALT if z in (5, 8, 12, 15) else OLD_COPPER if y in (1, 4, 6) else "minecraft:orange_stained_glass" if y < 4 else "minecraft:tinted_glass"
            p.set(16, y, z, s_)
    for x in (17, 18):
        for z in (5, 15):
            for y in range(1, 7): p.set(x, y, z, "minecraft:dark_oak_planks")
    p.container(18, 1, MID, "terminal", chest("west"))
    for z in (8, 12): p.set(18, 1, z, STONE); p.set(18, 2, z, SCREEN)
    for z in (9, 11): p.set(18, 1, z, STONE); p.set(18, 2, z, lantern(False) if z == 9 else candle(2))
    for n in (1, 2): window(p, "east", n, "orange")
    for z in (6, 14): p.set(18, 1, z, VALVE); p.set(18, 2, z, "minecraft:potted_dead_bush")
    p.container(2, 1, 3, "supply", BARREL)
    lamp_ring(p, 9, MID, 8)
    sign(p, 1, 3, 7, "east", ["ARCHIVE", "Pok\u00e9dex, vol. 1-9", "Do not remove.", "Do not dog-ear."], wood="dark_oak")
    sign(p, 15, 4, 8, "west", ["RESTRICTED", "Director's papers", "and Project M", ""], wood="dark_oak")
    return finish(p, 7)


def containment_block():
    p = shell("cx_containment_block", 2008)
    for north in (True, False):                                     # three cells a side; the middle one north and the last one south are open
        zw, zf, step = (1, 6, 1) if north else (19, 14, -1)
        for n, x0 in enumerate((2, 8, 14)):
            broken = (north, n) in ((True, 1), (False, 2))
            glass = ("purple", "light_blue", "magenta")[(n + north) % 3]
            for x in range(x0, x0 + 5):
                for z in range(min(zw, zf), max(zw, zf) + 1):
                    side_, front = x in (x0, x0 + 4), z == zf
                    p.set(x, 0, z, "minecraft:polished_blackstone" if side_ or front else "minecraft:sculk" if broken else "minecraft:smooth_basalt")
                    for y in range(1, 8):
                        if y == 7: s_ = OLD_COPPER if side_ or front else STONE
                        elif side_ and front: s_ = BASALT
                        elif side_ or front:
                            s_ = OLD_COPPER if y in (1, 6) else f"minecraft:{glass}_stained_glass"
                            if broken and front and (y <= 4 or x == x0 + 2): s_ = AIR
                        elif z == zw and state(p, x, y, z) != AIR: continue
                        else: s_ = AIR
                        p.set(x, y, z, s_)
            mid, inner = x0 + 2, zf - 2 * step
            p.set(mid, 7, inner, DEAD_LAMP if broken else "minecraft:sea_lantern")
            if broken:
                for x in (x0 + 1, x0 + 3): p.set(x, 1, inner, p.pick("minecraft:cobbled_deepslate", "minecraft:tuff"))
            else:
                f = "south" if north else "north"
                p.set(mid, 1, zf, iron_door(f, "lower")); p.set(mid, 2, zf, iron_door(f, "upper"))
                p.set(x0 + 1, 1, zw + step, "minecraft:hay_block[axis=x]"); p.set(x0 + 3, 1, zw + step, "minecraft:water_cauldron[level=2]")
    for x, z in ((10, 7), (9, 8), (10, 8), (8, 9), (7, 9), (6, 10), (5, 10), (4, 9), (16, 13), (15, 12), (14, 12), (13, 11)):      # what got out left a trail to the door
        p.set(x, 0, z, "minecraft:sculk")
    for x in range(3, 19):
        for z in (7, 13):
            if state(p, x, 0, z) != "minecraft:sculk": p.set(x, 0, z, "minecraft:yellow_terracotta" if x % 4 < 2 else "minecraft:polished_blackstone")
    desk(p, [(x, MID) for x in range(9, 14)], screens=((10, MID), (12, MID)), lamps=((9, MID),))
    p.set(11, 1, 9, stair("dark_oak", "north"))
    for z in (8, 12):                                               # the evidence lockers at the end of the gallery, between lit pillars
        for y in range(1, 7): p.set(18, y, z, "minecraft:purple_stained_glass" if y in (3, 4) else BASALT)
        for y in (3, 4): p.set(19, y, z, "minecraft:sea_lantern")
    p.container(18, 1, 9, "specimen", chest("west")); p.container(18, 1, 11, "specimen", chest("west"))
    p.set(18, 1, MID, STONE); p.set(18, 2, MID, SCREEN)
    lamp_ring(p, 6, MID, 8); lamp_ring(p, 14, MID, 8)
    sign(p, 1, 3, 13, "east", ["CONTAINMENT", "Cell blocks A-F", "Feed at 08:00", "Never at 03:12."], wood="dark_oak")
    return finish(p)


def security():
    p = shell("cx_security", 2009)
    for x in range(5, 16):                                          # the monitor wall
        for y in range(1, 8):
            frame = x in (5, 15) or y in (1, 7)
            split = x in (8, 12) or y == 4                          # six screens, two of them dead, one showing the alarm
            colour = (("cyan", "light_blue", "black"), ("black", "red", "cyan"))[y > 4][(x > 8) + (x > 12)]
            p.set(x, y, 1, BASALT if x in (5, 15) else OLD_COPPER if frame or split else f"minecraft:{colour}_stained_glass")
            if not frame: p.set(x, y, 0, "minecraft:sea_lantern" if colour != "black" and not split else masonry(p))
    desk(p, [(x, 4) for x in range(6, 15) if x != 10], screens=((7, 4), (9, 4), (11, 4), (13, 4)), lamps=((6, 4), (14, 4)))
    for x in (7, 9, 11, 13): p.set(x, 1, 5, stair("dark_oak", "south"))
    for x in range(8, 13):                                          # the briefing table: the Campus in glass, lit from inside
        for z in range(9, 12):
            p.set(x, 1, z, STONE if x in (8, 12) or z != MID else "minecraft:sea_lantern")
            if (x, z) in ((9, 10), (11, 10)): p.set(x, 2, z, "minecraft:cyan_stained_glass")
            elif (x, z) == (10, 10): p.set(x, 2, z, "minecraft:light_blue_stained_glass")
            else: p.set(x, 2, z, "minecraft:gray_carpet" if (x + z) % 2 else "minecraft:light_gray_carpet")
    lamp_ring(p, 10, MID, 7)
    for x0 in (2, 7):                                               # two holding cells: bars from floor to beam, a bench, a bucket, one door open
        for x in range(x0, x0 + 6):
            for z in range(15, 20):
                if x not in (x0, x0 + 5) and z != 15 or not is_air(p, x, 1, z): continue
                for y in range(1, 7):
                    if x in (x0, x0 + 5) and z == 15: s_ = BASALT
                    elif y == 6: s_ = OLD_COPPER
                    elif z == 15 and x in (x0 + 2, x0 + 3) and y <= 3 and x0 == 7: s_ = AIR
                    else: s_ = "minecraft:iron_bars"
                    if is_air(p, x, y, z): p.set(x, y, z, s_)
        for x in (x0 + 2, x0 + 3): p.set(x, 1, 18, stair("dark_oak", "south"))
        p.set(x0 + 1, 1, 17, "minecraft:cauldron")
        p.set(x0 + 2, 0, 17, bulb(1))
    for n in (0, 1, 2): cabinet(p, "east", n)
    for n in (0, 1, 2):
        for i in bay("east", n): on(p, "east", i, 5, 1, bulb(0) if i % 5 == 2 else OLD_COPPER)
    pipes(p, "north", 0); pipes(p, "north", 3)
    for x in (14, 15, 16): p.set(x, 1, 18, VALVE if x % 2 else TUFF); p.set(x, 2, 18, OLD_COPPER)
    p.container(18, 1, 18, "supply", BARREL)
    sign(p, 1, 3, 7, "east", ["SECURITY", "Report incidents", "to your", "supervisor"], wood="dark_oak")
    sign(p, 1, 3, 13, "east", ["INCIDENT LOG", "Surge 03:12", "Staff: evacuated", "Pokemon: kept"], wood="dark_oak")
    return finish(p)


SIDE_ROOMS = {"greenhouse": (greenhouse, 3), "server_hall": (server_hall, 2), "dormitory": (dormitory, 2), "canteen": (canteen, 2), "medical": (medical, 2),
              "workshop": (workshop, 2), "archive": (archive, 2), "containment_block": (containment_block, 2), "security": (security, 2)}
VIEW = ((1.4, 2.7, 10.5), (13, 3.6, 10), 95)
HIGH = ((17.5, 7.6, 3.6), (6, 2, 13.5), 95)
VIEWS = {"dormitory": ((9.3, 2.8, 9.2), (7.2, 1.8, 1.5), 90), "archive": ((17.5, 8.6, 10.5), (6, 2.5, 9), 95), "containment_block": ((17.6, 5.2, 10.5), (7, 1.5, 9), 95), "workshop": ((2.6, 3.4, 17.6), (12, 5, 8), 95)}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    for name in argv[1:] or SIDE_ROOMS:
        name, _, which = name.partition(":")
        views = [("door", *VIEW, "day"), ("high", *VIEWS.get(name, HIGH), "day")]
        for f in K.peek(SIDE_ROOMS[name][0](), out, "new_" + name, [v for v in views if which in ("", v[0])], size=(1500, 800)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
