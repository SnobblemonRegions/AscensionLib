"""The older laboratory shell (white, with an accent colour), its bunks and lockers. Only the Security Lab (laboratory_guarded.py) still uses it;
the Campus rooms are in laboratory_rooms.py and laboratory_halls.py.
"""
import math

from lab_kit import *  # noqa: F401,F403
import lab_kit as K

ROOM_W, ROOM_H, ROOM_D = 21, 10, 21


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
