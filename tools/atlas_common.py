"""Helpers the Fire and Water island builders share (atlas_fire.py, atlas_water.py); the Island class and walk checks are atlas_grass.py's."""
import math
import random

from atlas_grass import DOCKS


def roads(seed, *extra, docks=(0, 1, 2, 3), hub=(0, 0)):
    """The roads an island is given by default (a dock to the middle, with a bend), and spurs of its own to wherever it needs one."""
    r = random.Random(seed ^ 0x5eed)
    out = []
    for i in docks:
        dx, dz = DOCKS[i]
        bend = r.randint(-5, 5)
        out.append([(dx, dz), (dx * 0.55 + (bend if dx == 0 else 0), dz * 0.55 + (bend if dz == 0 else 0)), hub])
    return out + [list(e) for e in extra]


def clear_of(w, x, z, r):
    """True when a thing of radius r at (x, z) leaves every road and dock free."""
    return all(math.hypot(x - a, z - b) > r + 1 for a, b in w.road) and all(math.hypot(x - a, z - b) > r + 3 for a, b in DOCKS)


def tent(w, x0, z0, wool):
    for dx in range(-2, 3):
        for k, half in enumerate((2, 1, 0)):
            w.put(x0 + dx, 1 + k, z0 - half, wool)
            w.put(x0 + dx, 1 + k, z0 + half, wool)
