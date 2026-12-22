"""The Deep Campus's four wing-end halls (29 x 13 x 29), and the older shell that the Security Lab still uses. The side rooms are in laboratory_rooms.py.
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


END_HALLS = {"hangar": (hangar, 3), "containment_hall": (containment_hall, 3), "grand_lab": (grand_lab, 3), "auditorium": (auditorium, 3)}

# Container plan (supply / specimen / terminal): greenhouse 1/0/0, server hall 1/0/0, dormitory 2/0/0, canteen 1/0/0, medical 1/1/0, workshop 1/0/0,
# archive 1/0/1, containment block 0/3/0, security 1/0/0; hangar 3/0/0, containment hall 1/2/0, grand lab 1/1/0, auditorium 1/0/0;
# concourse 4/0/0 (offices), spines up to 1/0/0, reactor 1/0/1.
