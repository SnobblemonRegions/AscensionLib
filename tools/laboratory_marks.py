"""What says that the Deep Campus was a Pokemon laboratory: Poke Balls in floors, walls and glass, banners, and a few of Cobblemon's own machines.

`mark(piece)` runs once on a FINISHED piece. It repaints blocks or fills free cells, has its own dice (so nothing else in the piece moves), and refuses a
spot that is taken. In every room the first thing seen from the door carries one mark; most are the room's own centrepiece in new colours.

Cobblemon blocks: only what gives a miner nothing worth having. The `natural` healing machine and PC (as in Cobblemon's villages) leave a few iron ingots
instead of themselves; the damaged monitor has no use and no recipe; potted saplings and apricorns grow back.

Preview: py -3 tools/laboratory_marks.py --peek [out_dir] [piece:view ...]
"""
import math
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

from laboratory_structures import comp, lst, s as text  # noqa: E402
from laboratory_reactor import AIR, OPP, SIDES, is_air, solid, state  # noqa: E402

RED, BLACK, WHITE, LIGHT = "minecraft:red_concrete", "minecraft:black_concrete", "minecraft:smooth_quartz", "minecraft:sea_lantern"
RED_GLASS, BLACK_GLASS, WHITE_GLASS = (f"minecraft:{c}_stained_glass" for c in ("red", "black", "white"))


# ================================================================ the parts
def banner(p, x, y, z, facing):
    """A white wall banner, two high, with a Poke Ball on it; (x, y, z) is its upper cell."""
    ax, az = SIDES[facing]
    assert is_air(p, x, y, z) and is_air(p, x, y - 1, z) and solid(p, x - ax, y, z - az), (p.name, "no room for a banner", x, y, z)
    layers = (("red", "half_horizontal"), ("black", "stripe_middle"), ("white", "circle"), ("black", "border"))
    p.set(x, y, z, "minecraft:white_wall_banner[facing=" + facing + "]",
          {"id": text("minecraft:banner"), "patterns": lst(10, [comp({"color": text(colour), "pattern": text("minecraft:" + shape)}) for colour, shape in layers])})


def machine(p, x, y, z, front, block, over=()):
    """A Cobblemon machine; its `facing` is the side its back is on. It takes a free cell, or one that holds something named in `over`."""
    was = state(p, x, y, z)
    assert was == AIR or any(name in was for name in over), (p.name, "the machine's place is taken", x, y, z, was)
    p.set(x, y, z, "cobblemon:" + block.replace("[", "[facing=" + OPP[front] + ",", 1))


def healer(p, x, y, z, front): machine(p, x, y, z, front, "healing_machine[charge=0,natural=true]")


def pc(p, x, y, z, front):
    for part, dy in (("bottom", 0), ("top", 1)): machine(p, x, y + dy, z, front, "pc[natural=true,on=false,part=" + part + "]")


def monitor(p, x, y, z, front, over=()): machine(p, x, y, z, front, "damaged_monitor[screen=glitching]", over)


def ball(r):
    """{(across, up): 'r' red, 'w' white, 'b' black, 'l' the button} for a Poke Ball of radius 2 or 3 blocks."""
    out = {}
    for a in range(-r, r + 1):
        for b in range(-r, r + 1):
            if abs(a) + abs(b) > 2 * r - 1: continue
            ring = r > 2 and max(abs(a), abs(b)) == 1
            out[(a, b)] = "l" if a == b == 0 else "b" if b == 0 or ring else "r" if b > 0 else "w"
    return out


SOLID = {"r": RED, "w": WHITE, "b": BLACK, "l": LIGHT}


def floor_paint(rng, colour):
    """Worn paint for a floor or a wall."""
    if colour == "r": return RED if rng.random() < 0.85 else "minecraft:red_terracotta"
    if colour == "w": return WHITE if rng.random() < 0.8 else "minecraft:calcite"
    return SOLID[colour]


def floor_ball(p, rng, cx, cz, r, toward="west", bare=0.06):
    """A ball laid in the floor, upright for somebody who comes in from `toward`; a tile here and there has lost its paint."""
    ax, az = SIDES[toward]
    for (a, b), colour in ball(r).items():
        x, z = cx - ax * b + az * a, cz - az * b - ax * a
        if not solid(p, x, 0, z) or colour in "rw" and rng.random() < bare: continue
        p.set(x, 0, z, floor_paint(rng, colour))


def wall_ball(p, side, plane, i, y, r, proud=True):
    """A ball on the wall at `side` of the room, in the plane x or z = `plane`; `proud` ones stand in free cells and must touch the wall behind them."""
    ax, az = SIDES[side]
    touching = 0
    for (a, b), colour in ball(r).items():
        x, z = (plane, i + a) if ax else (i + a, plane)
        if proud: assert is_air(p, x, y + b, z), (p.name, "the ball's place is taken", x, y + b, z, state(p, x, y + b, z))
        touching += solid(p, x + ax, y + b, z + az)
        p.set(x, y + b, z, SOLID[colour])
    assert touching >= 4, (p.name, "the ball hangs in the air", touching)


def recolour(p, cells, choose):
    """Repaints: `choose(x, y, z, was)` gives the new state, or None to leave the block."""
    for x, y, z in cells:
        new = choose(x, y, z, state(p, x, y, z))
        if new: p.set(x, y, z, new)


def box(x0, x1, y0, y1, z0, z1): return [(x, y, z) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1)]


# ================================================================ the pieces
def hub(p, rng):
    C = 24                                                           # the great ball in the floor was only copper and stone: it gets its colours back
    inlay = ("waxed_cut_copper", "waxed_exposed_cut_copper", "smooth_stone", "polished_andesite", "polished_blackstone")
    def paint(x, y, z, was):
        dx, dz = x - C, z - C
        d = math.hypot(dx, dz)
        if d > 12.4 or was.split(":")[1] not in inlay: return None
        if d > 11.2 or abs(dz) <= 1: return BLACK
        if math.sin(x * 0.8 + z * 0.5) + math.sin(z * 0.9 - x * 0.35) + rng.uniform(-0.4, 0.4) > 1.35: return None                 # worn down to the copper
        return floor_paint(rng, "r" if dz < 0 else "w")
    recolour(p, box(C - 13, C + 13, 0, 0, C - 13, C + 13), paint)
    for u in (-2, 2):                                                # banners on the service core, two to a side
        banner(p, C + u, 6, C - 5, "north"); banner(p, C + u, 6, C + 5, "south"); banner(p, C - 5, 6, C + u, "west"); banner(p, C + 5, 6, C + u, "east")
    pc(p, C + 10, 1, C + 12, "north")                                # behind the reception counter
    monitor(p, C + 9, 2, C + 10, "north", over=("copper_bulb",))


def corridor(p, rng):
    if p.name != "cx_spine_flooded": floor_ball(p, rng, 10, 6, 3)
    for xs, z, f in (((16, 19), 2, "south"), ((6, 9), 10, "north")):   # in pairs, where both have a wall
        if all(is_air(p, x, y, z) and solid(p, x, y, z - SIDES[f][1]) for x in xs for y in (4, 5)):
            for x in xs: banner(p, x, 5, z, f)


def transfer_hall(p, rng):
    CX, CZ = 11, 10
    def paint(x, y, z, was):
        d = math.hypot(x - CX, z - CZ)
        if d <= 2.9 or d > 7.4 or not any(k in was for k in ("copper", "smooth_stone", "polished_blackstone")): return None
        if d > 6.4 or abs(z - CZ) <= 1: return BLACK
        return None if rng.random() < 0.07 else floor_paint(rng, "r" if z < CZ else "w")
    recolour(p, box(CX - 8, CX + 8, 0, 0, CZ - 8, CZ + 8), paint)
    for x, z, f in ((9, 1, "south"), (13, 1, "south"), (9, 19, "north"), (13, 19, "north")): banner(p, x, 6, z, f)


def reactor(p, rng):
    C = 29
    for u in (-5, 5):                                                # on the buttresses of the core, level with the middle deck, and beside the way in
        banner(p, C + u, 22, C - 7, "north"); banner(p, C + u, 22, C + 7, "south"); banner(p, C - 7, 22, C + u, "west"); banner(p, C + 7, 22, C + u, "east")
    for u in (-2, 2): banner(p, C + u, 30, 7, "south")


def medical(p, rng):
    for x in range(5, 16):                                           # the ward's floor is a ball, the operating table its button
        for z in range(5, 16):
            d = math.hypot(x - 10, z - 10)
            if d > 4.6 or "smooth_stone" not in state(p, x, 0, z) and "diorite" not in state(p, x, 0, z): continue
            p.set(x, 0, z, BLACK if d > 3.7 or abs(x - 10) == 0 else floor_paint(rng, "r" if x > 10 else "w"))
    healer(p, 18, 1, 9, "west")
    monitor(p, 13, 2, 9, "west", over=("copper_bulb",))
    banner(p, 19, 7, 8, "west")


def server_hall(p, rng):
    for y in range(2, 8):                                            # the node at the end of the aisle shows a ball: red over white, a lit button in the band
        for z in (9, 10, 11): p.set(18, y, z, LIGHT if (y, z) == (4, 10) else BLACK_GLASS if y == 4 else RED_GLASS if y > 4 else WHITE_GLASS)
    pc(p, 18, 1, 7, "west"); pc(p, 18, 1, 13, "west")               # the storage system itself


def dormitory(p, rng):
    recolour(p, box(9, 14, 1, 1, 8, 12), lambda x, y, z, was: None if "carpet" not in was else "minecraft:" + ("red" if x > 12 else "black" if x > 10 else "white") + "_carpet")
    pc(p, 18, 1, 8, "west")


def canteen(p, rng):
    wall_ball(p, "east", 17, 10, 7, 2)                              # on the hood over the serving line
    for x, z in ((7, 7), (10, 13)): p.set(x, 2, z, "cobblemon:poke_cake[bites=" + str(rng.randint(2, 5)) + ",facing=north]")


def greenhouse(p, rng):
    cx, cz = 11, 10                                                  # the specimen in the drum is an apricorn tree
    recolour(p, box(cx - 3, cx + 3, 2, 8, cz - 3, cz + 3), lambda x, y, z, was: "cobblemon:apricorn_log[axis=y]" if "oak_log" in was
             else "cobblemon:apricorn_leaves[distance=1,persistent=true,waterlogged=false]" if "azalea_leaves" in was else None)
    colours, n = ("red", "yellow", "blue", "white", "pink", "green", "black"), 0
    for x, y, z in box(cx - 3, cx + 3, 3, 8, cz - 3, cz + 3):
        if not is_air(p, x, y, z): continue
        for side, (ax, az) in SIDES.items():
            if "apricorn_leaves" in state(p, x + ax, y, z + az) and rng.random() < 0.5:
                p.set(x, y, z, "cobblemon:" + colours[n % len(colours)] + "_apricorn[age=3,facing=" + side + "]"); n += 1
                break
    assert n >= 4, "the apricorn tree bears nothing"
    for z, colour in ((8, "red"), (9, "blue"), (11, "yellow")): p.set(19, 2, z, "cobblemon:potted_" + colour + "_apricorn_sapling")


def workshop(p, rng):
    cx, cz = 11, 10                                                  # Coil 9's three hoops: white, black, red
    recolour(p, box(cx - 3, cx + 3, 3, 7, cz - 3, cz + 3), lambda x, y, z, was: {3: WHITE, 5: BLACK, 7: RED}.get(y) if "copper" in was and max(abs(x - cx), abs(z - cz)) == 2 else None)
    monitor(p, 14, 2, 1, "south", over=("copper_bulb",))
    for x in (7, 13): banner(p, x, 7, 19, "north")


def archive(p, rng): wall_ball(p, "east", 15, 10, 6, 2)            # over the gate of the director's study


def containment_block(p, rng):
    for z in (8, 12):
        for y in (5, 6): p.set(18, y, z, AIR)                       # the lit pillars end where the ball begins
    wall = [(18, y, z) for y in range(4, 9) for z in range(8, 13)]
    kept = {c: p.cells[c] for c in wall if not is_air(p, *c)}
    for c in kept: p.set(*c, AIR)
    wall_ball(p, "east", 18, 10, 6, 2)
    for c, cell in kept.items():
        if is_air(p, *c): p.cells[c] = cell


def security(p, rng):
    for y in range(2, 7):                                            # the middle screens join into one picture
        for x in (9, 10, 11):
            p.set(x, y, 1, LIGHT if (x, y) == (10, 4) else BLACK_GLASS if y == 4 else RED_GLASS if y > 4 else WHITE_GLASS)
            if y != 4: p.set(x, y, 0, LIGHT)
    for y in range(2, 7):                                            # a wall lamp hung in front of it; the picture is lit from behind
        if not is_air(p, 10, y, 2): p.set(10, y, 2, AIR)
    monitor(p, 11, 2, 4, "south", over=("copper_bulb",)); monitor(p, 7, 2, 4, "south", over=("copper_bulb",))


def hangar(p, rng):
    cz = 14                                                          # Pod 2's nose is a ball: a red canopy, a black band with a lit button, a white chin
    def nose(x, y, z, was):
        if was == AIR or "polished_deepslate" in was or not any(k in was for k in ("glass", "copper")) or "bulb" in was or "chiseled" in was: return None
        if math.hypot(y - 4, z - cz) > 3.4: return None
        return (LIGHT if (y, z) == (3, cz) and x == 8 else BLACK) if y == 3 else RED_GLASS if y > 3 and "glass" in was else RED if y > 3 else WHITE
    recolour(p, box(8, 11, 1, 7, cz - 3, cz + 3), nose)
    wall_ball(p, "east", 27, cz, 5, 3, proud=False)                  # and one is painted across the roller door


def containment_hall(p, rng):
    floor_ball(p, rng, 5, 14, 3)
    for z in (10, 18): banner(p, 24, 9, z, "west")


def grand_lab(p, rng):
    c, cy = 14, 8                                                    # the heart of the Array is a glowing ball
    def heart(x, y, z, was):
        if "stained_glass" not in was or math.dist((x, y, z), (c, cy, c)) > 2.5: return None
        return BLACK_GLASS if y == cy else RED_GLASS if y > cy else WHITE_GLASS
    recolour(p, box(c - 3, c + 3, cy - 3, cy + 3, c - 3, c + 3), heart)
    for ax, az in SIDES.values(): p.set(c + 2 * ax, cy, c + 2 * az, LIGHT)
    for x in range(c - 6, c + 7):                                    # and so is the floor under it
        for z in range(c - 6, c + 7):
            d = math.hypot(x - c, z - c)
            if not 3.3 < d <= 6.4 or not solid(p, x, 0, z) or rng.random() < 0.06: continue
            p.set(x, 0, z, BLACK if d > 5.5 or abs(x - c) <= 1 else floor_paint(rng, "r" if x > c else "w"))


def auditorium(p, rng):
    glass = {"r": RED_GLASS, "w": WHITE_GLASS, "b": BLACK_GLASS, "l": WHITE_GLASS}
    for (a, b), colour in ball(3).items():                           # the last slide of the last talk
        p.set(26, 7 + b, 14 + a, glass[colour]); p.set(27, 7 + b, 14 + a, "minecraft:polished_deepslate" if colour == "b" else LIGHT)


MARKS = {"concourse": hub, "spine": corridor, "spine_collapsed": corridor, "spine_flooded": corridor, "junction": transfer_hall, "reactor": reactor, "medical": medical,
         "server_hall": server_hall, "dormitory": dormitory, "canteen": canteen, "greenhouse": greenhouse, "workshop": workshop, "archive": archive,
         "containment_block": containment_block, "security": security, "hangar": hangar, "containment_hall": containment_hall, "grand_lab": grand_lab, "auditorium": auditorium}


def mark(p):
    """Marks a finished piece of the Campus (the entrance, laboratory_entrance.py, marks itself) and hands it back. Containers and connectors must come through."""
    todo = MARKS.get(p.name.removeprefix("cx_"))
    if not todo: return p
    keep = {c: cell for c, cell in p.cells.items() if cell[1] is not None}
    todo(p, random.Random(p.name))
    lost = [c for c, cell in keep.items() if p.cells[c] != cell]
    assert not lost, (p.name, "a mark covers a sign, a container or a connector", lost)
    return p
