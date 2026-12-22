"""Shared kit for the big laboratories (docs/LABORATORY-DESIGN.md, "Abandoned Complex" and "Guarded Security Lab").

Builds on the Annex generator (tools/laboratory_structures.py): the same Piece class, NBT writer, facility look and set-piece helpers, plus what a
bigger structure needs: doors of any width on any wall, stair flights, columns, a furniture set, a textured preview of any piece, and the
jigsaw connector names the big structures share. Pure Python (the preview also needs numpy + Pillow and a Minecraft client jar; see peek()).

Connector rule (differs from the Annex, on purpose): every piece's way IN is a jigsaw named ENTER with no pool; every way OUT is named EXIT with
target ENTER and the pool to draw from. A child can therefore only ever attach by its entrance, never backwards through one of its exits (the
Annex halls have two identical doors, so a hall can be placed reversed; here that cannot happen).
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import laboratory_structures as L  # noqa: E402  (the Annex generator: building it is cheap and has no side effects but the build)
from laboratory_structures import (Piece, NS, ROOT, DOOR, b8, i32, s, lst, comp, nbt_bytes, write, chest, concrete, slab, pipe, lantern, pot,  # noqa: E402,F401
                                   facility, bulbs, cobwebs, cave_in, sign, hazard, pokeball_emblem, BULBS, DEAD_LAMP, BARREL, CEILING,
                                   SKIRT, CORNICE, PILASTER, RUBBLE, ROCK)

ENTER = NS + ":cx_in"
EXIT = NS + ":cx_out"

RAIL = "minecraft:iron_bars"
COLORS = {"west": "light_blue", "east": "purple", "north": "cyan", "south": "yellow"}   # the four wings' wayfinding colours


# ---------------------------------------------------------------- blocks
def block(name, **props):
    name = name if ":" in name else "minecraft:" + name
    return name + ("[" + ",".join(f"{k}={str(v).lower() if isinstance(v, bool) else v}" for k, v in props.items()) + "]" if props else "")


def stair(material, facing, half="bottom", shape="straight"):
    return f"minecraft:{material}_stairs[facing={facing},half={half},shape={shape},waterlogged=false]"


def pane(colour=None):
    """A glass pane; block_joins works out which sides connect when the piece is written."""
    return f"minecraft:{colour}_stained_glass_pane" if colour else "minecraft:glass_pane"


def trapdoor(material, facing, half="top", open_=False):
    return f"minecraft:{material}_trapdoor[facing={facing},half={half},open={'true' if open_ else 'false'},powered=false,waterlogged=false]"


def wall_block(material, up=True):
    return f"minecraft:{material}_wall[east=none,north=none,south=none,up={'true' if up else 'false'},waterlogged=false,west=none]"


def fence(material="spruce"):
    return f"minecraft:{material}_fence[east=false,north=false,south=false,waterlogged=false,west=false]"


def candle(n=1, lit=False):
    return f"minecraft:candle[candles={n},lit={'true' if lit else 'false'},waterlogged=false]"


def bed(colour, facing, part):
    return f"minecraft:{colour}_bed[facing={facing},occupied=false,part={part}]"


def lectern(facing):
    return f"minecraft:lectern[facing={facing},has_book=false,powered=false]"


def iron_door(facing, half):
    return f"minecraft:iron_door[facing={facing},half={half},hinge=left,open=false,powered=false]"


def ladder(facing):
    return f"minecraft:ladder[facing={facing},waterlogged=false]"


def chain(axis="y"):
    return f"minecraft:chain[axis={axis},waterlogged=false]"


def slab_state(material, half="bottom"):
    return f"minecraft:{material}_slab[type={half},waterlogged=false]"


def bulb(kind=0, lit=True):
    names = ("waxed_copper_bulb", "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb")
    return f"minecraft:{names[kind]}[lit={'true' if lit else 'false'},powered=false]"


def fire_proof_sign(p, x, y, z, facing, lines, wood="spruce"):
    sign(p, x, y, z, facing, lines, wood=wood)


# ---------------------------------------------------------------- geometry
def box_fill(p, x0, y0, z0, x1, y1, z1, state):
    p.fill(x0, y0, z0, x1, y1, z1, state)


def hollow_shell(p, x0, y0, z0, x1, y1, z1, wall, floor=None, ceiling=None):
    """A closed shell inside an existing piece (an office or a cell): walls on the border, air inside, optional floor and ceiling."""
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                if y == y0 and floor: p.set(x, y, z, floor)
                elif y == y1 and ceiling: p.set(x, y, z, ceiling)
                elif edge and y0 < y < y1: p.set(x, y, z, wall() if callable(wall) else wall)
                elif y0 < y < y1: p.set(x, y, z, "minecraft:air")


def column(p, x, z, y0, y1, material="polished_deepslate", band="waxed_weathered_copper", every=0, size=1):
    """A pillar size x size from y0 to y1, with a metal band every `every` blocks."""
    for y in range(y0, y1 + 1):
        state = f"minecraft:{band}" if every and (y - y0) % every == every - 1 else f"minecraft:{material}"
        for dx in range(size):
            for dz in range(size):
                p.set(x + dx, y, z + dz, state)


def flight(p, x, y, z, axis, sign_, width, rise, material="polished_andesite", under="minecraft:gray_concrete"):
    """A straight stair flight of `rise` steps ascending along +/-axis from (x,y,z): the lowest step is at (x,y,z); `width` cells across."""
    facing = {("x", 1): "east", ("x", -1): "west", ("z", 1): "south", ("z", -1): "north"}[(axis, sign_)]
    for i in range(rise):
        for w in range(width):
            cx = x + (i * sign_ if axis == "x" else w)
            cz = z + (i * sign_ if axis == "z" else w)
            cy = y + i
            p.set(cx, cy, cz, stair(material, facing))
            for yy in range(y if i else y, cy):
                if p.cells.get((cx, yy, cz), ("minecraft:air",))[0] == "minecraft:air":
                    p.set(cx, yy, cz, under)


def door(p, side, c, half=2, height=4, pool=None, enter=False, frame="minecraft:polished_deepslate", y0=0):
    """Opens a framed doorway in a wall and puts the connector in it. `c` is the centre along the wall; the opening is 2*half+1 wide and `height`
    tall above the floor (floor at y0). `enter` makes it the piece's one entrance; otherwise it is an exit drawing from `pool`."""
    sx, sy, sz = p.size
    for h in range(1, height + 2):
        for k in range(c - half - 1, c + half + 2):
            inside = h <= height and abs(k - c) <= half
            state = "minecraft:air" if inside else frame
            pos = {"west": (0, y0 + h, k), "east": (sx - 1, y0 + h, k), "north": (k, y0 + h, 0), "south": (k, y0 + h, sz - 1)}[side]
            p.set(*pos, state)
    pos = {"west": (0, y0 + 1, c), "east": (sx - 1, y0 + 1, c), "north": (c, y0 + 1, 0), "south": (c, y0 + 1, sz - 1)}[side]
    if enter: p.jigsaw(*pos, side + "_up", ENTER)
    else: p.jigsaw(*pos, side + "_up", EXIT, pool or "minecraft:empty", ENTER)


def door_clear_inside(p, side, c, half, height, depth=2, y0=0):
    """Keeps `depth` cells inside a doorway free of furniture by clearing them (call last, so set pieces never block a way in)."""
    sx, sy, sz = p.size
    for d in range(1, depth + 1):
        for h in range(1, height + 1):
            for k in range(c - half, c + half + 1):
                pos = {"west": (d, y0 + h, k), "east": (sx - 1 - d, y0 + h, k), "north": (k, y0 + h, d), "south": (k, y0 + h, sz - 1 - d)}[side]
                if p.cells.get(pos, ("minecraft:air",))[0] != "minecraft:air": p.set(*pos, "minecraft:air")


def railing(p, cells, y, state="minecraft:iron_bars"):
    for x, z in cells:
        p.set(x, y, z, state)


# ---------------------------------------------------------------- set pieces
def desk(p, x, y, z, facing="south", with_lamp=True):
    """A workstation: a gray counter, a dark monitor, a lectern chair-side, a lantern."""
    p.set(x, y, z, "minecraft:gray_concrete")
    p.set(x, y + 1, z, "minecraft:tinted_glass" if p.chance(0.7) else DEAD_LAMP)
    if with_lamp and p.chance(0.4): p.set(x + 1, y + 1, z, lantern(False))


def bench(p, x, y, z, length, axis, material="spruce"):
    for i in range(length):
        p.set(x + (i if axis == "x" else 0), y, z + (i if axis == "z" else 0), slab_state(material, "bottom"))


def table(p, x, y, z, w, d, top="spruce"):
    for i in range(w):
        for j in range(d):
            p.set(x + i, y, z + j, slab_state(top, "top"))
    for i, j in ((0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)):
        if y - 1 >= 1: p.set(x + i, y - 1, z + j, fence(top))


def chair(p, x, y, z, facing, material="spruce"):
    p.set(x, y, z, stair(material, facing))


def bookwall(p, x0, z0, x1, z1, y0, y1, axis_facing="south"):
    """A wall of shelves: bookshelves with chiseled shelves mixed in."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in range(y0, y1 + 1):
                if p.chance(0.82): p.set(x, y, z, "minecraft:bookshelf")
                else: p.set(x, y, z, f"minecraft:chiseled_bookshelf[facing={axis_facing},slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=false,slot_4_occupied=true,slot_5_occupied=false]")


def rubble_heap(p, cx, cz, radius, floor_y, height, ceiling_y=None):
    """A heap of fallen rock on the floor; if ceiling_y is given, the ceiling above it is raw rock too (never unset)."""
    import math
    for x in range(cx - radius, cx + radius + 1):
        for z in range(cz - radius, cz + radius + 1):
            d = math.hypot(x - cx, z - cz)
            if d > radius: continue
            h = int(round(height * (1 - d / (radius + 0.5)) + p.rng.random() * 0.8))
            for k in range(max(0, h)):
                if p.cells.get((x, floor_y + 1 + k, z), ("minecraft:air",))[0] == "minecraft:air":
                    p.set(x, floor_y + 1 + k, z, p.pick(*RUBBLE))
            if ceiling_y is not None:
                p.set(x, ceiling_y, z, p.pick(*ROCK))
                if d < radius * 0.7 and p.chance(0.5): p.set(x, ceiling_y - 1, z, p.pick(*ROCK))


def dead_tank(p, x0, z0, x1, z1, y0, y1, broken=False, fluid=True, glass="light_blue_stained_glass", frame="minecraft:waxed_exposed_cut_copper"):
    """A specimen tank: a copper frame, glass sides, water inside, a lid; `broken` knocks out a side and drains it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in range(y0, y1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                corner = x in (x0, x1) and z in (z0, z1)
                if y in (y0, y1): state = frame
                elif corner: state = frame
                elif edge: state = f"minecraft:{glass}"
                else: state = "minecraft:water[level=0]" if fluid and not broken and y <= y1 - 2 else "minecraft:air"
                p.set(x, y, z, state)
    if broken:
        for z in range(z0 + 1, z1):
            for y in range(y0 + 1, y0 + 3):
                if p.chance(0.8): p.set(x1, y, z, "minecraft:air")


# ---------------------------------------------------------------- preview
def hovering(piece):
    """Everything that hangs in the air: small things without a full block under them, cubes resting on a half slab, and blocks touching nothing at all.
    The owner found a desk's lamp floating half a block over its counter (2026-12-22); the generator checks this now."""
    air = ("minecraft:air", "")
    st = lambda c: piece.cells.get(c, ("minecraft:stone",))[0]
    small = ("hanging=false", "lectern", "candle", "_carpet", "flower_pot", "potted_", "decorated_pot", "brewing_stand", "cauldron", "azalea[", "fern", "daylight_detector", "_bed[")
    out = []
    for (x, y, z), (s_, _) in piece.cells.items():
        if s_ in air or y == 0 or any(k in s_ for k in ("water", "vine", "lichen", "cobweb", "jigsaw", "light[")) and "waterlogged" not in s_: continue
        below, above = st((x, y - 1, z)), st((x, y + 1, z))
        half = "_slab" in below and "type=bottom" in below or "_stairs" in below and "half=bottom" in below
        around = [st((x + a, y, z + b)) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))]
        if any(k in s_ for k in small) or s_ in ("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:moss_carpet", "minecraft:cauldron", "minecraft:flower_pot"):
            if below in air or half: out.append(((x, y, z), s_))
        elif "hanging=true" in s_:
            if above in air or "_trapdoor" in above: out.append(((x, y, z), s_))
        elif below in air and above in air and all(n in air for n in around): out.append(((x, y, z), s_))
        elif half and above in air and all(n in air or "_slab" in n for n in around) and not any(k in s_ for k in ("_slab", "_stairs", "sign", "trapdoor", "_wall[")): out.append(((x, y, z), s_))
    return out


def peek(piece, out_dir, name, views, night=True, cut_ceiling=False, size=(1100, 760)):
    """Renders a piece with the shrine tool's textured, lit ray-caster so it can be judged without a client. `views` is a list of
    (label, eye, target, fov); `cut_ceiling` removes the top layer so a room shows from above. Needs numpy, Pillow and a client jar
    (MC_CLIENT_JAR, default L:/cacheCodex/neoformruntime/artifacts/minecraft_1.21.1_client.jar). Returns the files written."""
    sdir = os.path.join(HERE, "structures")
    if sdir not in sys.path: sys.path.insert(0, sdir)
    import vox  # noqa: E402
    import preview  # noqa: E402
    sx, sy, sz = piece.size
    v = vox.Voxels(sx, sy + 6, sz)
    for (x, y, z), (state, nbt) in piece.joined().items():
        if cut_ceiling and y == sy - 1 and "jigsaw" not in state: continue
        if state.startswith("minecraft:jigsaw"): state = "minecraft:air"
        v.set(x, y, z, state)
    sc = preview.Scene(v, ground=sy + 5)
    os.makedirs(out_dir, exist_ok=True)
    files = []
    for view in views:
        label, eye, target, fov = view[:4]
        when = view[4] if len(view) > 4 else ("night" if night else "day")
        path = os.path.join(out_dir, f"{name}_{label}.png")
        preview.render(sc, path, eye, target, fov=fov, size=size, time=when)
        files.append(path)
    return files
