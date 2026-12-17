"""The Deep Campus's rooms: nine side rooms (21 x 10 x 21) and four wing-end halls (29 x 13 x 29). Every room is a sealed shell in the facility's
language (laboratory_structures.facility) with its own set pieces, story signs and loot containers; the way in is a west door (ENTER).
Container plan (expected per Campus about 14 supply crates, 5-6 specimen lockers, 2 research terminals): see PLAN at the bottom of the file.
"""
import math

from lab_kit import *  # noqa: F401,F403
import lab_kit as K

ROOM_W, ROOM_H, ROOM_D = 21, 10, 21
END_W, END_H, END_D = 29, 13, 29


def shell(name, seed, accent, w=ROOM_W, h=ROOM_H, d=ROOM_D, half=2, height=4, grid=5, dead=0.3):
    p = Piece(name, w, h, d, seed)
    p.box(0, 0, 0, w - 1, h - 1, d - 1, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, w - 1, h - 1, d - 1, accent)
    door(p, "west", d // 2, half=half, height=height, enter=True)
    bulbs(p, h - 1, [(x, z) for x in range(grid, w - 2, grid) for z in range(grid, d - 2, grid)], dead=dead)
    return p


def finish(p, half=2, height=4):
    door_clear_inside(p, "west", p.size[2] // 2, half, height, depth=2)
    return p


def bunk(p, x, z, facing, colour="light_blue"):
    """A two-high bunk along +x (head to the east): lower bed y=1, spruce deck y=2, upper bed y=3."""
    dx = 1 if facing == "east" else -1
    for lvl, y in ((colour, 1), ("white", 3)):
        p.set(x, y, z, bed(lvl, facing, "foot")); p.set(x + dx, y, z, bed(lvl, facing, "head"))
    p.set(x, 2, z, slab_state("spruce", "top")); p.set(x + dx, 2, z, slab_state("spruce", "top"))


def locker_row(p, x, y, z, n, axis, facing):
    for i in range(n):
        xx, zz = (x + i, z) if axis == "x" else (x, z + i)
        p.set(xx, y, zz, iron_door(facing, "lower")); p.set(xx, y + 1, zz, iron_door(facing, "upper"))


def vine(p, x, y, z, side):
    props = {"north": "false", "east": "false", "south": "false", "west": "false", "up": "false"}
    props[side] = "true"
    if p.cells.get((x, y, z), ("minecraft:air",))[0] == "minecraft:air":
        p.set(x, y, z, "minecraft:vine[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]")


# ================================================================ side rooms
def greenhouse():
    p = shell("cx_greenhouse", 2001, "lime", grid=4, dead=0.4)
    for z in (4, 10, 16):                                   # beds: mud-brick rim, farmland with crops, a water trough between them
        for x in range(4, 18):
            p.set(x, 1, z - 1, "minecraft:mud_bricks"); p.set(x, 1, z + 1, "minecraft:mud_bricks")
            p.set(x, 1, z, "minecraft:farmland[moisture=7]")
            crop = p.pick("minecraft:wheat[age=7]", "minecraft:carrots[age=7]", "minecraft:potatoes[age=7]", "minecraft:wheat[age=3]", "minecraft:sweet_berry_bush[age=3]",
                          "minecraft:azalea", "minecraft:flowering_azalea", "minecraft:air")
            p.set(x, 2, z, crop)
            p.set(x, 1, z - 1, "minecraft:mud_bricks")
    for z in (7, 13):                                       # irrigation channels
        for x in range(4, 18):
            p.set(x, 0, z, "minecraft:smooth_stone"); p.set(x, 1, z, "minecraft:water[level=0]")
        for x in (3, 18):
            p.set(x, 1, z, "minecraft:mud_bricks")
    for x in range(4, 18, 3):                               # grow lamps on chains
        for z in (3, 9, 15):
            for y in range(8, 5, -1): p.set(x, y, z, chain())
            p.set(x, 5, z, "minecraft:sea_lantern" if p.chance(0.7) else DEAD_LAMP)
    for x in range(1, 20):                                  # spore blossoms and roots in the ceiling, vines up the walls
        for z in range(1, 20):
            if p.chance(0.04): p.set(x, 8, z, "minecraft:spore_blossom")
            elif p.chance(0.03): p.set(x, 8, z, "minecraft:hanging_roots[waterlogged=false]")
    for z in range(1, 20):
        for y in range(3, 8):
            if p.chance(0.3): vine(p, 1, y, z, "west")
            if p.chance(0.3): vine(p, 19, y, z, "east")
    for x in (2, 3):                                        # a potting bench near the door with the supply crate
        p.set(x, 1, 3, "minecraft:gray_concrete"); p.set(x, 2, 3, "minecraft:flower_pot" if x == 2 else lantern(False))
    p.container(3, 1, 1, "supply", BARREL)
    p.set(2, 1, 17, "minecraft:composter[level=4]"); p.set(2, 1, 18, "minecraft:cauldron")
    sign(p, 1, 3, 12, "east", ["BOTANY", "Specimen 12 left", "through the vent.", "Water daily."], wood="jungle")
    sign(p, 1, 3, 7, "east", ["Please do not", "taste the berries.", "-- Mgmt", ""], wood="jungle")
    cobwebs(p, 8, 1, 6, 1, 19, 8, 19)
    return finish(p)


def server_hall():
    p = shell("cx_server_hall", 2002, "cyan", dead=0.25)
    for x in (4, 7, 10, 13):                                # six rack rows: blackstone frames, observers and status lights, cable trays overhead
        for z in range(2, 19):
            if 9 <= z <= 11: continue
            p.set(x, 1, z, "minecraft:polished_blackstone_bricks")
            for y in (2, 3, 4):
                p.set(x, y, z, p.pick("minecraft:polished_blackstone", "minecraft:observer[facing=up,powered=false]", DEAD_LAMP,
                                      "minecraft:waxed_oxidized_copper_bulb[lit=true,powered=false]", "minecraft:polished_blackstone", "minecraft:tinted_glass"))
            p.set(x, 5, z, "minecraft:polished_blackstone_bricks")
            p.set(x, 7, z, chain("z"))
    for z in (9, 11):
        for x in (4, 7, 10, 13): p.set(x, 7, z, chain("z"))
    for x in (4, 7, 10, 13):                                # a toppled rack
        pass
    for z in range(3, 18, 2):                               # floor ducts between rack rows
        for x in (5, 8, 11): p.set(x, 0, z, "minecraft:copper_grate" if p.chance(0.5) else "minecraft:polished_andesite")
    for z in range(2, 19):                                  # monitor wall on the east side
        for y in (2, 3, 4):
            lit = p.chance(0.65)
            p.set(20, y, z, "minecraft:sea_lantern" if lit else "minecraft:white_concrete")
            p.set(19, y, z, "minecraft:cyan_stained_glass" if lit else "minecraft:tinted_glass")
        p.set(19, 1, z, "minecraft:polished_blackstone_bricks")
    for z in (3, 7, 13, 17):                                # operators' stations
        p.set(17, 1, z, "minecraft:gray_concrete"); p.set(17, 2, z, "minecraft:tinted_glass"); p.set(16, 1, z, stair("spruce", "east"))
    p.set(17, 1, 10, lectern("east"))
    for z in (2, 18):                                       # cooling units
        for x in range(15, 18):
            p.set(x, 1, z, "minecraft:iron_block"); p.set(x, 2, z, "minecraft:copper_grate")
    p.container(18, 1, 18, "supply", BARREL)
    sign(p, 19, 5, 10, "west", ["NODE ROOM 7", "Do NOT unplug", "the thing in", "rack 14."], wood="crimson")
    sign(p, 3, 3, 1, "south", ["UPTIME", "0 days", "since the surge", ""], wood="crimson")
    for x in range(5, 10): p.set(x, 0, 10, "minecraft:white_concrete")
    cobwebs(p, 10, 1, 5, 1, 19, 8, 19)
    return finish(p)


def dormitory():
    p = shell("cx_dormitory", 2003, "light_blue", dead=0.35)
    for row, (zf, zd, zdoor) in enumerate(((7, 1, 7), (13, 19, 13))):     # three cells a side: partitions, a front wall with an iron door and bars
        for cx in (1, 6, 11):
            for y in range(1, 5):
                for z in range(min(zd, zf), max(zd, zf) + 1):
                    p.set(cx + 4, y, z, "minecraft:white_concrete")      # partition
            for x in range(cx, cx + 4):
                for y in range(1, 5): p.set(x, y, zf, "minecraft:white_concrete" if y > 3 or x in (cx, cx + 3) else "minecraft:iron_bars")
            p.set(cx + 1, 1, zf, iron_door("south" if zf == 7 else "north", "lower")); p.set(cx + 1, 2, zf, iron_door("south" if zf == 7 else "north", "upper"))
            zb = 1 if zf == 7 else 19
            bunk(p, cx, zb + (1 if zf == 7 else -1), "east")
            p.set(cx + 3, 1, zb, "minecraft:gray_concrete"); p.set(cx + 3, 2, zb, DEAD_LAMP if p.chance(0.4) else "minecraft:tinted_glass")
            p.set(cx + 2, 1, zb + (3 if zf == 7 else -3), "minecraft:light_blue_carpet")
    for x in range(1, 15):                                  # the corridor between the rows: a runner and wall lights
        p.set(x, 0, 10, "minecraft:light_blue_concrete")
    p.container(2, 1, 5, "supply", BARREL)                  # in the first cell on the north side
    p.set(12, 1, 15, "minecraft:composter[level=5]")
    for z in range(2, 19):                                  # the lounge at the east end
        p.set(19, 1, z, "minecraft:white_concrete") if z in (2, 18) else None
    for z in (3, 4, 5, 15, 16, 17): p.set(17, 1, z, stair("light_blue_wool"[:0] or "spruce", "east"))
    p.set(18, 1, 4, "minecraft:light_blue_carpet"); p.set(18, 1, 16, "minecraft:light_blue_carpet")
    table(p, 16, 2, 9, 2, 3, top="spruce")
    p.set(19, 1, 10, "minecraft:jukebox[has_record=false]"); p.set(19, 2, 10, "minecraft:tinted_glass")
    for z in (8, 12):
        p.set(19, 1, z, "minecraft:furnace[facing=west,lit=false]"); p.set(19, 2, z, "minecraft:smoker[facing=west,lit=false]") if z == 8 else None
    p.set(19, 1, 6, "minecraft:cauldron"); p.set(19, 1, 14, "minecraft:composter[level=2]")
    sign(p, 18, 4, 1, "south", ["CREW LOUNGE", "Quiet hours", "after 22:00", ""], wood="warped")
    sign(p, 1, 4, 10, "east", ["DORMITORY B", "Lights out 22:00", "Leave the Voltorb", "alone."], wood="warped")
    cobwebs(p, 8, 1, 5, 1, 19, 8, 19)
    return finish(p)


def canteen():
    p = shell("cx_canteen", 2004, "orange", dead=0.3)
    for z in (4, 8, 12, 16):                                # long tables with benches either side
        for x in range(4, 15):
            p.set(x, 1, z, "minecraft:spruce_planks")
            p.set(x, 2, z, p.pick("minecraft:air", "minecraft:air", "minecraft:flower_pot", candle(p.rng.randint(1, 3)), "minecraft:air"))
            for dz, f in ((-1, "south"), (1, "north")):
                if p.chance(0.9): p.set(x, 1, z + dz, stair("spruce", f))
    for z in (3, 9):                                        # a few chairs knocked over
        pass
    for z in range(2, 19):                                  # the serving counter and the kitchen along the east wall
        p.set(17, 1, z, "minecraft:white_concrete"); p.set(17, 2, z, slab_state("smooth_quartz", "bottom"))
    for z in (3, 5, 7, 14, 16, 18):
        p.set(19, 1, z, p.pick("minecraft:furnace[facing=west,lit=false]", "minecraft:smoker[facing=west,lit=false]", "minecraft:blast_furnace[facing=west,lit=false]"))
        p.set(19, 2, z, "minecraft:cauldron" if z % 2 else "minecraft:air")
    for z in (9, 10, 11): p.set(19, 1, z, "minecraft:stonecutter[facing=west]" if z == 10 else "minecraft:crafting_table")
    for z in (3, 7, 15, 18):                                # hanging pots and ladles over the stoves
        for y in (8, 7, 6): p.set(18, y, z, chain())
        p.set(18, 5, z, pot())
    for x in range(1, 4):                                   # pantry in the south-west corner: an iron door and the supply crate
        for z in range(15, 20):
            for y in range(1, 5):
                if x == 3 or z == 15: p.set(x, y, z, "minecraft:white_concrete")
    p.set(3, 1, 17, iron_door("east", "lower")); p.set(3, 2, 17, iron_door("east", "upper"))
    p.container(1, 1, 19, "supply", BARREL)
    p.set(2, 1, 19, "minecraft:composter[level=7]"); p.set(1, 1, 16, "minecraft:hay_block[axis=y]"); p.set(1, 2, 16, "minecraft:hay_block[axis=y]")
    sign(p, 1, 4, 10, "east", ["CANTEEN", "Tue: Sludge", "Wed: Sludge Deluxe", "Thu: Surprise"], wood="birch")
    cobwebs(p, 8, 1, 5, 1, 19, 8, 19)
    return finish(p)


def medical():
    p = shell("cx_medical", 2005, "pink", dead=0.3)
    for x, z in ((4, 18), (5, 18), (6, 18)): p.set(x, 1, z, "minecraft:gray_concrete")
    for z in (3, 7, 12, 16):                                # ward beds in pairs, curtains of glass panes between
        for x in (3, 13):
            p.set(x, 1, z, bed("white", "east", "foot")); p.set(x + 1, 1, z, bed("white", "east", "head"))
            p.set(x + 2, 1, z, "minecraft:gray_concrete"); p.set(x + 2, 2, z, DEAD_LAMP if p.chance(0.4) else "minecraft:potted_dead_bush")
        for x in (3, 4, 5, 13, 14, 15):
            if z in (3, 12): p.set(x, 1, z + 2, pane("light_gray")); p.set(x, 2, z + 2, pane("light_gray")); p.set(x, 3, z + 2, pane("light_gray"))
    for x in range(8, 11):                                  # the surgical bay: table, overhead lamp on chains, trays
        for z in range(8, 12):
            p.set(x, 1, z, "minecraft:white_concrete")
    p.set(9, 2, 9, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]"); p.set(9, 2, 10, "minecraft:white_carpet")
    p.set(8, 2, 8, "minecraft:cauldron"); p.set(10, 2, 11, lantern(False))
    for y in range(8, 5, -1): p.set(9, y, 9, chain()); p.set(9, y, 10, chain())
    p.set(9, 5, 9, "minecraft:sea_lantern"); p.set(9, 5, 10, "minecraft:sea_lantern")
    for z in range(2, 19):                                  # medicine cabinets and the cold store along the east wall
        for y in (1, 2):
            if p.chance(0.4): p.set(19, y, z, f"minecraft:chiseled_bookshelf[facing=west,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=false,slot_3_occupied=false,slot_4_occupied=true,slot_5_occupied=false]")
            else: p.set(19, y, z, "minecraft:white_concrete")
    for x in range(15, 20):                                 # cold store: a glass cube with the specimen locker inside
        for z in range(15, 20):
            for y in range(1, 5):
                edge = x == 15 or z == 15
                if edge: p.set(x, y, z, "minecraft:light_blue_stained_glass" if y in (2, 3) else "minecraft:white_concrete")
                elif x < 19 and z < 19 and y < 4: p.set(x, y, z, "minecraft:air")
    p.set(15, 2, 17, "minecraft:air"); p.set(15, 3, 17, "minecraft:air")
    p.container(17, 1, 17, "specimen", chest("west"))
    p.container(2, 1, 19, "supply", BARREL)
    sign(p, 1, 4, 10, "east", ["MEDICAL BAY", "Walk-ins: none", "Appointments:", "none"], wood="crimson")
    sign(p, 19, 4, 12, "west", ["COLD STORE", "Samples 1-40", "Sample 23 is", "not a sample."], wood="crimson")
    cobwebs(p, 8, 1, 4, 1, 19, 8, 19)
    return finish(p)


def workshop():
    p = shell("cx_workshop", 2006, "yellow", dead=0.3)
    for z in (3, 17):                                       # fabrication benches with anvils, grindstones and a smithing table
        for x in range(3, 17):
            p.set(x, 1, z, "minecraft:gray_concrete")
        for x, f in ((4, "anvil"), (7, "grindstone"), (10, "smithing_table"), (13, "stonecutter")):
            p.set(x, 2, z, {"anvil": "minecraft:anvil[facing=north]", "grindstone": "minecraft:grindstone[face=floor,facing=north]",
                            "smithing_table": "minecraft:smithing_table", "stonecutter": "minecraft:stonecutter[facing=north]"}[f])
    for z in range(8, 14):                                  # the half-built resonance coil on a gantry in the middle
        for x in range(7, 13):
            p.set(x, 1, z, "minecraft:waxed_oxidized_cut_copper" if (x + z) % 2 else "minecraft:waxed_copper_block")
    for y in range(2, 7):
        p.set(9, y, 10, "minecraft:waxed_weathered_copper"); p.set(10, y, 10, "minecraft:waxed_weathered_copper")
        p.set(9, y, 11, "minecraft:waxed_exposed_cut_copper"); p.set(10, y, 11, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]" if y == 6 else "minecraft:copper_grate")
    p.set(8, 2, 9, "minecraft:blast_furnace[facing=east,lit=false]"); p.set(12, 2, 12, "minecraft:blast_furnace[facing=west,lit=false]")
    for x in range(2, 19):                                  # an overhead rail with a chain hoist
        p.set(x, 8, 5 if x % 2 else 5, RAIL)
    for y in range(7, 5, -1): p.set(9, y, 5, chain())
    p.set(9, 5, 5, "minecraft:iron_block")
    for z in range(2, 19, 2):                               # parts bins along the east wall
        p.set(19, 1, z, pot()); p.set(19, 2, z, p.pick(pot(), "minecraft:air", "minecraft:flower_pot"))
    for x in range(14, 19): p.set(x, 1, 10, "minecraft:stripped_spruce_wood[axis=x]") if p.chance(0.6) else None
    p.container(2, 1, 5, "supply", BARREL)
    hazard(p, 0, [(x, 7) for x in range(5, 16)] + [(x, 14) for x in range(5, 16)])
    sign(p, 1, 4, 10, "east", ["WORKSHOP", "Tools go back", "where you found", "them."], wood="oak")
    sign(p, 19, 4, 10, "west", ["COIL 9", "Do not power on.", "Do not power on.", "DO NOT"], wood="oak")
    cobwebs(p, 8, 1, 5, 1, 19, 8, 19)
    return finish(p)


def archive():
    p = shell("cx_archive", 2007, "brown", dead=0.35)
    for z in range(3, 18, 4):                               # stacks: double shelf walls floor-to-ceiling, aisles between, a second level reached by a ladder
        for x in range(3, 18):
            for y in (1, 2, 3, 4):
                if p.chance(0.85): p.set(x, y, z, "minecraft:bookshelf")
                if p.chance(0.85): p.set(x, y, z + 1, "minecraft:bookshelf")
    for z in (3, 7, 11, 15):                                # ladder gaps in the stacks
        for y in range(1, 5): p.set(10, y, z, "minecraft:air"); p.set(10, y, z + 1, "minecraft:air")
    for x in (5, 9, 14):                                    # a few stacks collapsed across the aisle
        p.set(x, 1, 6, "minecraft:bookshelf"); p.set(x + 1, 1, 6, "minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    for x in range(2, 5):                                   # reading desks near the door
        p.set(x, 1, 17, "minecraft:spruce_planks"); p.set(x, 2, 17, lantern(False) if x == 3 else "minecraft:air")
    p.set(2, 1, 18, stair("spruce", "north")); p.set(4, 1, 18, stair("spruce", "north"))
    # the research terminal behind glass at the east end
    for z in range(8, 13):
        for y in range(1, 5):
            p.set(18, y, z, "minecraft:light_blue_stained_glass" if y in (2, 3) else "minecraft:polished_deepslate")
        p.set(19, 1, z, "minecraft:polished_blackstone_bricks")
    for x in range(19, 20):
        for z in range(8, 13):
            for y in range(2, 5): p.set(x, y, z, "minecraft:air")
    p.set(19, 1, 10, "minecraft:polished_blackstone_bricks")
    p.container(19, 1, 10, "terminal", chest("west"))
    p.set(19, 1, 9, lectern("west")); p.set(19, 1, 11, lectern("west"))
    p.set(18, 2, 10, "minecraft:air"); p.set(18, 3, 10, "minecraft:air")
    p.container(1, 1, 3, "supply", BARREL)
    sign(p, 1, 4, 10, "east", ["ARCHIVE", "Do not remove", "volumes. Do not", "dog-ear."], wood="dark_oak")
    sign(p, 17, 5, 10, "west", ["RESTRICTED", "Director's papers", "and Project M", ""], wood="dark_oak")
    for y in (5, 6):
        for x in range(1, 20):
            if p.chance(0.1): p.set(x, y, 1, "minecraft:cobweb")
    cobwebs(p, 14, 1, 5, 1, 19, 8, 19)
    return finish(p)


def containment_block():
    p = shell("cx_containment_block", 2008, "purple", dead=0.3)
    for side, zs in ((0, (1, 5)), (1, (15, 19))):           # two rows of three cells, a gallery down the middle
        for cx in (2, 8, 14):
            broken = (side, cx) in ((0, 8), (1, 14))
            z0, z1 = zs
            for x in range(cx, cx + 5):
                for z in range(z0, z1 + 1):
                    for y in range(1, 5):
                        edge = x in (cx, cx + 4) or z in (z0, z1)
                        corner = x in (cx, cx + 4) and z in (z0, z1)
                        if corner: s_ = "minecraft:waxed_exposed_cut_copper"
                        elif edge: s_ = "minecraft:light_blue_stained_glass" if y < 4 else "minecraft:waxed_exposed_cut_copper"
                        else: s_ = "minecraft:air"
                        if broken and edge and not corner and (z in (z0, z1) and cx + 1 <= x <= cx + 3 and y <= 3): s_ = "minecraft:air"
                        p.set(x, y, z, s_)
            wall_z = z1 if side == 0 else z0
            if not broken:
                p.set(cx + 2, 1, wall_z, iron_door("south" if side == 0 else "north", "lower")); p.set(cx + 2, 2, wall_z, iron_door("south" if side == 0 else "north", "upper"))
            ox = z0 + 2
            p.set(cx + 2, 1, ox, "minecraft:water_cauldron[level=2]" if not broken else "minecraft:cauldron")
            p.set(cx + 1, 1, ox, "minecraft:white_carpet") if not broken else None
    for x in range(1, 20):                                  # hazard stripes before the cells, an ooze trail from a broken cell to the door
        hazard(p, 0, [(x, 7), (x, 13)])
    for x, z in ((10, 6), (9, 7), (8, 8), (7, 9), (6, 9), (5, 10), (4, 10), (3, 10), (2, 10), (1, 10), (12, 12), (13, 11), (14, 12)):
        p.set(x, 1, z, p.pick("minecraft:purple_carpet", "minecraft:magenta_carpet"))
    for x in (6, 7, 8): p.set(x, 1, 10, "minecraft:gray_concrete"); p.set(x, 2, 10, "minecraft:tinted_glass") if x != 7 else p.set(x, 2, 10, lectern("south"))
    p.container(18, 1, 10, "specimen", chest("west"))        # the evidence nook at the east end of the gallery
    for y in range(1, 5):
        p.set(17, y, 9, "minecraft:polished_deepslate"); p.set(17, y, 11, "minecraft:polished_deepslate")
    p.container(19, 1, 11, "specimen", chest("west"))
    sign(p, 1, 3, 11, "east", ["CONTAINMENT", "Cell blocks A-F", "Feed at 08:00", "Never at 03:12."], wood="crimson")
    cobwebs(p, 6, 1, 3, 1, 19, 8, 19)
    return finish(p)


def security():
    p = shell("cx_security", 2009, "red", dead=0.3)
    for x in range(6, 15):                                  # the monitor wall (north) with an operators' desk facing it
        for y in (2, 3, 4):
            lit = p.chance(0.6)
            p.set(x, y, 1, "minecraft:sea_lantern" if lit else "minecraft:white_concrete"); p.set(x, y, 2, "minecraft:red_stained_glass" if lit else "minecraft:tinted_glass")
        p.set(x, 1, 2, "minecraft:polished_blackstone_bricks")
    for x in range(6, 15, 2):
        p.set(x, 1, 5, "minecraft:gray_concrete"); p.set(x, 2, 5, "minecraft:tinted_glass"); p.set(x, 1, 6, stair("spruce", "north"))
    for z in (14, 17):                                      # holding cells: bars, a bench, a bucket (cauldron)
        for x in (2, 3, 4, 5, 6):
            for y in range(1, 5): p.set(x, y, z, RAIL if x in (2, 6) or y < 4 else "minecraft:gray_concrete")
    for x, z in ((3, 16), (3, 19)): p.set(x, 1, z, "minecraft:cauldron")
    for z in range(2, 19):                                  # weapon racks and lockers on the east wall, mostly empty
        if z % 3 == 0:
            p.set(19, 2, z, RAIL); p.set(19, 3, z, chain()); p.set(19, 1, z, "minecraft:gray_concrete")
        elif z % 3 == 1: locker_row(p, 19, 1, z, 1, "z", "west")
    for x in range(8, 13):                                  # the briefing table with a map of the Campus
        for z in range(9, 12): p.set(x, 1, z, "minecraft:gray_concrete"); p.set(x, 2, z, "minecraft:white_carpet" if (x + z) % 2 else "minecraft:light_gray_carpet")
    p.container(18, 1, 18, "supply", BARREL)
    sign(p, 1, 4, 10, "east", ["SECURITY", "Report incidents", "to your", "supervisor"], wood="crimson")
    sign(p, 12, 4, 20, "north", ["INCIDENT LOG", "Surge 03:12", "Staff: evacuated", "Pokemon: kept"], wood="crimson")
    cobwebs(p, 8, 1, 5, 1, 19, 8, 19)
    return finish(p)


# ================================================================ end halls (29 x 13 x 29)
def end_shell(name, seed, accent):
    return shell(name, seed, accent, w=END_W, h=END_H, d=END_D, half=3, height=5, grid=6, dead=0.3)


def hangar():
    p = end_shell("cx_hangar", 3001, "orange")
    W, D = END_W, END_D
    for x in range(1, W - 1):
        for z in range(1, D - 1):
            if x % 7 == 0 or z % 9 == 0:                    # lane markings: yellow/black dashes
                p.set(x, 0, z, "minecraft:yellow_concrete" if (x + z) % 2 else "minecraft:black_concrete")
    for z in (3, 25):                                       # high racking on both side walls: three tiers of crates
        for x in range(4, 25):
            post = x % 5 == 4
            for y in (1, 2, 3, 4, 5, 6):
                if post: p.set(x, y, z, "minecraft:polished_deepslate")
            for t in (1, 3, 5):
                if not post:
                    p.set(x, t, z, slab_state("spruce", "bottom"))
                    p.set(x, t + 1, z, p.pick("minecraft:stripped_spruce_wood[axis=y]", "minecraft:stripped_spruce_wood[axis=x]", pot(), "minecraft:hay_block[axis=y]", "minecraft:air",
                                              "minecraft:mud_bricks"))
    for x, z in ((9, 10), (10, 10), (9, 11), (16, 17), (17, 17), (16, 18), (20, 9), (21, 9)):   # loose crate stacks on the floor
        for y in range(1, p.rng.randint(2, 4)): p.set(x, y, z, "minecraft:stripped_spruce_wood[axis=y]")
    for z in range(4, 25):                                  # a gantry crane: two rails along the ceiling and a bridge across, hook on a chain
        p.set(6, 11, z, RAIL); p.set(22, 11, z, RAIL)
    for x in range(6, 23): p.set(x, 11, 14, "minecraft:iron_block" if x % 4 else RAIL)
    for y in range(10, 6, -1): p.set(14, y, 14, chain())
    p.set(14, 6, 14, "minecraft:iron_block")
    # a transport pod on the floor: a rounded copper hull with a glass canopy
    for x in range(18, 26):
        for z in range(9, 20):
            for y in range(1, 4):
                inside = 19 <= x <= 24 and 10 <= z <= 18 and y <= 2
                top = y == 3
                if inside: s_ = "minecraft:air"
                elif top: s_ = "minecraft:light_blue_stained_glass" if 20 <= x <= 23 and 11 <= z <= 17 else "minecraft:waxed_weathered_copper"
                else: s_ = "minecraft:waxed_weathered_copper" if (x + z) % 3 else "minecraft:waxed_oxidized_cut_copper"
                p.set(x, y, z, s_)
    p.set(19, 1, 14, "minecraft:air"); p.set(19, 2, 14, "minecraft:air")
    p.set(21, 1, 14, "minecraft:white_concrete"); p.set(22, 1, 14, lectern("west"))
    # the cargo office in the north-east corner: glass front, a desk, a locker
    for x in range(22, 28):
        for z in range(1, 8):
            for y in range(1, 5):
                edge = x == 22 or z == 7
                if edge: p.set(x, y, z, "minecraft:light_blue_stained_glass" if y in (2, 3) else "minecraft:white_concrete")
                else: p.set(x, y, z, "minecraft:air")
    p.set(22, 2, 4, "minecraft:air"); p.set(22, 3, 4, "minecraft:air"); p.set(22, 1, 4, "minecraft:gray_concrete")
    p.set(26, 1, 2, "minecraft:gray_concrete"); p.set(26, 2, 2, "minecraft:tinted_glass")
    p.container(27, 1, 6, "supply", BARREL)
    p.container(2, 1, 27, "supply", BARREL)                  # in the south-west corner behind the racking
    for z in range(5, 24):                                   # the roller door in the east wall, buckled
        for y in range(1, 6):
            p.set(W - 2, y, z, "minecraft:iron_block" if (y + z) % 3 else "minecraft:iron_bars") if 10 <= z <= 18 else None
    sign(p, 1, 5, 14, "east", ["CARGO BAY", "Max load 4 tonnes", "Max Snorlax: 1", ""], wood="oak")
    sign(p, 27, 5, 14, "west", ["OUTBOUND", "Pod 3: fuelled.", "Pod 3: gone.", ""], wood="oak")
    cobwebs(p, 16, 1, 6, 1, 27, 11, 27)
    return finish(p, half=3, height=5)


def containment_hall():
    p = end_shell("cx_containment_hall", 3002, "purple")
    for cx in (4, 12, 20):                                  # three great tanks, five wide, ten tall, each lit from below
        broken = cx == 12
        dead_tank(p, cx, 4, cx + 4, 8, 1, 10, broken=broken, fluid=True, glass="light_blue_stained_glass" if cx != 20 else "lime_stained_glass")
        p.set(cx + 2, 1, 6, "minecraft:sea_lantern")
        for y in range(2, 10, 2) if not broken else (): p.set(cx + 2, y, 6, "minecraft:end_rod[facing=up]")
        if broken:
            for x, z in ((cx + 2, 9), (cx + 1, 10), (cx + 3, 11), (cx + 2, 12), (cx + 1, 9), (cx + 3, 9)):
                p.set(x, 1, z, p.pick("minecraft:slime_block", "minecraft:green_carpet", "minecraft:lime_carpet"))
            for k in range(7): p.set(cx - 1 + p.rng.randint(0, 5), 1, 9 + p.rng.randint(0, 3), "minecraft:glass_pane") if p.chance(0.8) else None
    for cx in (4, 12, 20):                                   # an observation catwalk across the front at the tanks' mid height
        for x in range(cx - 1, cx + 6):
            p.set(x, 5, 10, "minecraft:polished_andesite")
        p.set(cx - 1, 6, 10, RAIL); p.set(cx + 5, 6, 10, RAIL)
    for x in range(2, 27): p.set(x, 0, 9, "minecraft:white_concrete"); p.set(x, 0, 11, "minecraft:white_concrete")
    # the keepers' station: a long desk with consoles, the hall's supply crate, and specimen lockers in an evidence cage
    for x in range(6, 24): p.set(x, 1, 15, "minecraft:gray_concrete"); p.set(x, 2, 15, "minecraft:tinted_glass" if x % 3 else DEAD_LAMP)
    p.set(14, 1, 17, lectern("north"))
    for x in range(2, 9):
        for z in range(21, 28):
            for y in range(1, 5):
                edge = x in (2, 8) or z in (21, 27)
                p.set(x, y, z, RAIL if edge and y < 4 else ("minecraft:gray_concrete" if edge else "minecraft:air"))
    p.set(8, 1, 24, "minecraft:air"); p.set(8, 2, 24, "minecraft:air"); p.set(8, 3, 24, "minecraft:air")
    p.container(3, 1, 23, "specimen", chest("east")); p.container(3, 1, 25, "specimen", chest("east"))
    p.container(26, 1, 26, "supply", BARREL)
    hazard(p, 0, [(x, 13) for x in range(2, 27)] + [(x, 14) for x in range(2, 27)])
    sign(p, 1, 5, 14, "east", ["CONTAINMENT", "HALL", "Tanks 1-3", "Tap the glass: 0"], wood="crimson")
    sign(p, 14, 4, 27, "north", ["TANK 2", "Subject escaped", "SEE SECURITY", ""], wood="crimson")
    cobwebs(p, 16, 1, 6, 1, 27, 11, 27)
    return finish(p, half=3, height=5)


def grand_lab():
    p = end_shell("cx_grand_lab", 3003, "red")
    pokeball_emblem(p, 14.5, 14.5, 6.5)
    for x in range(10, 19):                                  # the Resonance array: a ring of copper coils round a glass sphere-column
        for z in range(10, 19):
            d = math.hypot(x - 14, z - 14)
            if d < 2.2: s_ = "minecraft:glass"
            elif 4.3 <= d <= 5.3: s_ = None
            else: s_ = None
            if s_:
                for y in range(1, 6): p.set(x, y, z, s_)
    for k in range(8):
        a = k * math.pi / 4
        x, z = int(round(14 + 4.8 * math.cos(a))), int(round(14 + 4.8 * math.sin(a)))
        for y in range(1, 7): p.set(x, y, z, "minecraft:waxed_weathered_copper" if y % 2 else "minecraft:waxed_oxidized_cut_copper")
        p.set(x, 7, z, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    p.set(14, 1, 14, "minecraft:sea_lantern"); p.set(14, 6, 14, "minecraft:sea_lantern")
    for y in range(2, 6): p.set(14, y, 14, "minecraft:end_rod[facing=up]")
    for z in (3, 25):                                        # long lab benches on the north and south walls with equipment
        for x in range(3, 26):
            p.set(x, 1, z, "minecraft:gray_concrete")
            if x % 3 == 0: p.set(x, 2, z, p.pick("minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]", "minecraft:cauldron", lantern(False),
                                                  "minecraft:tinted_glass", "minecraft:flower_pot"))
    for x in (4, 24):                                        # glass fume cupboards at the east and west
        for z in range(10, 19):
            for y in range(1, 5): p.set(x, y, z, "minecraft:light_blue_stained_glass" if y in (2, 3) else "minecraft:gray_concrete")
    p.set(4, 1, 14, "minecraft:air"); p.set(4, 2, 14, "minecraft:air"); p.set(4, 3, 14, "minecraft:air")
    for z in (7, 21):                                        # side desks with microscopes (brewing stands) and lecterns
        for x in (7, 11, 17, 21): p.set(x, 1, z, "minecraft:spruce_planks"); p.set(x, 2, z, lectern("south" if z == 7 else "north"))
    p.container(27, 1, 14, "specimen", chest("west")); p.container(27, 1, 3, "supply", BARREL)
    for y in range(1, 4): p.set(27, y, 13, "minecraft:polished_deepslate"); p.set(27, y, 15, "minecraft:polished_deepslate")
    sign(p, 1, 5, 14, "east", ["RESONANCE LAB", "The Array", "Pokemon respond", "to the hum."], wood="warped")
    sign(p, 27, 4, 9, "west", ["NEVER RUN THE", "ARRAY WITH THE", "DOOR OPEN", ""], wood="warped")
    cave_in(p, END_H - 1, 22, 20, 25, 23)
    cobwebs(p, 14, 1, 6, 1, 27, 11, 27)
    return finish(p, half=3, height=5)


def auditorium():
    p = end_shell("cx_auditorium", 3004, "blue")
    for row in range(8):                                     # raked seating: each row one step higher, back to the east
        x = 9 + row * 2
        for z in range(3, 26):
            p.set(x, 1 + row // 2, z, "minecraft:polished_andesite" if row % 2 else "minecraft:smooth_stone")
            p.set(x + 1, 1 + row // 2, z, "minecraft:polished_andesite" if row % 2 else "minecraft:smooth_stone")
            for y in range(1, 1 + row // 2): p.set(x, y, z, "minecraft:gray_concrete"); p.set(x + 1, y, z, "minecraft:gray_concrete")
            if z % 4 != 1 and p.chance(0.85): p.set(x, 2 + row // 2, z, stair("dark_oak", "west"))
    for z in range(3, 26):                                   # centre and side aisles are the gaps (every fourth z): steps
        pass
    for z in range(2, 27):                                   # the stage: a platform, a screen wall lit from behind, a podium
        for x in range(2, 8):
            p.set(x, 1, z, "minecraft:polished_deepslate")
    for z in range(5, 24):
        for y in range(2, 8):
            p.set(1, y, z, "minecraft:sea_lantern" if (z + y) % 4 else "minecraft:white_concrete")
            p.set(2, y, z, "minecraft:cyan_stained_glass" if (z + y) % 4 else "minecraft:tinted_glass")
    p.set(5, 2, 14, lectern("east")); p.set(4, 2, 12, lantern(False)); p.set(4, 2, 16, lantern(False))
    for z in (4, 24):                                        # curtains
        for y in range(2, 9): p.set(3, y, z, "minecraft:red_wool")
    for z in range(2, 27, 2):                                # side lights
        p.set(8, 7, z, p.pick(*BULBS) if p.chance(0.7) else DEAD_LAMP)
    for y in range(1, 6):                                    # the projection booth over the back rows
        for x in range(26, 28):
            for z in range(12, 17):
                p.set(x, y + 5, z, "minecraft:gray_concrete" if y in (1, 5) else ("minecraft:tinted_glass" if x == 26 and y in (2, 3) else "minecraft:air"))
    p.container(3, 1, 3, "supply", BARREL)                   # behind the stage
    sign(p, 27, 3, 5, "west", ["AUDITORIUM", "Quarterly review:", "Attendance: all", "Outcomes: none"], wood="oak")
    sign(p, 3, 3, 26, "north", ["STAGE DOOR", "Performers only", "", ""], wood="oak")
    cave_in(p, END_H - 1, 14, 14, 18, 18, floor_y=3)
    cobwebs(p, 14, 1, 6, 1, 27, 11, 27)
    return finish(p, half=3, height=5)


SIDE_ROOMS = {"greenhouse": (greenhouse, 3), "server_hall": (server_hall, 2), "dormitory": (dormitory, 2), "canteen": (canteen, 2), "medical": (medical, 2),
              "workshop": (workshop, 2), "archive": (archive, 2), "containment_block": (containment_block, 2), "security": (security, 2)}
END_HALLS = {"hangar": (hangar, 3), "containment_hall": (containment_hall, 3), "grand_lab": (grand_lab, 3), "auditorium": (auditorium, 3)}

# Container plan (supply / specimen / terminal): greenhouse 1/0/0, server hall 1/0/0, dormitory 2/0/0, canteen 1/0/0, medical 1/1/0, workshop 1/0/0,
# archive 1/0/1, containment block 0/3/0, security 1/0/0; hangar 3/0/0, containment hall 1/2/0, grand lab 1/1/0, auditorium 1/0/0;
# concourse 4/0/0 (offices), spines up to 1/0/0, reactor 1/0/1.
