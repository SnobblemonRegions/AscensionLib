"""The Deep Campus reactor hall (cx_reactor), rebuilt after the approved concept (docs/LABORATORY-DESIGN.md, "The look").

A round shaft inside a square shell: a flooded pit, a glass core held by four stepped buttresses, three ring decks eight blocks apart, a bridge to
the core and one that fell, a control booth over the water and a square spiral stair in the north-west corner. Everything is worked out from the
distance and the angle to one centre, so the walls, ribs, decks and railings all step together on the block grid.

Preview: py -3 tools/laboratory_reactor.py --peek [out_dir] [view ...]
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from lab_kit import (Piece, NS, BARREL, DEAD_LAMP, chest, sign, stair, trapdoor, wall_block, pane, lectern, ladder, chain,  # noqa: E402
                     slab_state, bulb)

W, H, C = 59, 42, 29
BAYS = 20                                         # bays between the ribs; one sits on each compass point
STEP = 360 / BAYS
WATER, L1, L2, L3 = 4, 9, 17, 25                  # the water's top layer; the three decks (the y of their floor blocks)
PIT, WALL, RIB = 20.5, 26.5, 24.4                 # radii: the pit's edge, the bay walls, the face of the ribs
DOME = 34                                         # from here up the wall steps inwards to the crown
AIR = "minecraft:air"
WATER_BLOCK = "minecraft:water[level=0]"
BASALT = "minecraft:polished_basalt[axis=y]"
SIDES = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}


def polar(x, z):
    """(distance to the centre, blocks along the wall to the nearest rib, bay number with bay 0 east, then clockwise from above)."""
    dx, dz = x - C, z - C
    r, a = math.hypot(dx, dz), math.degrees(math.atan2(dz, dx)) % 360
    to_bay = (a + STEP / 2) % STEP - STEP / 2      # degrees from the middle of the bay
    return r, math.radians(STEP / 2 - abs(to_bay)) * WALL, int((a + STEP / 2) // STEP) % BAYS


def outward(x, z):
    """The compass direction that points from the centre to this cell."""
    dx, dz = x - C, z - C
    if abs(dx) >= abs(dz): return "east" if dx > 0 else "west"
    return "south" if dz > 0 else "north"


def at(angle, r):
    a = math.radians(angle)
    return int(round(C + r * math.cos(a))), int(round(C + r * math.sin(a)))


def state(p, x, y, z):
    return p.cells.get((x, y, z), ("",))[0]


def is_air(p, x, y, z): return state(p, x, y, z) == AIR


def solid(p, x, y, z):
    s = state(p, x, y, z)
    return bool(s) and s != AIR and not any(k in s for k in ("water", "vine", "lichen", "chain", "trapdoor", "_wall[", "lantern[", "ladder", "cobweb", "pane",
                                                             "slab", "stairs", "door", "sign", "button", "lever", "lectern", "iron_bars"))


def masonry(p):
    return p.pick(*["minecraft:deepslate_tiles"] * 9, *["minecraft:deepslate_bricks"] * 4, *["minecraft:cracked_deepslate_tiles"] * 3,
                  "minecraft:cracked_deepslate_bricks", "minecraft:cobbled_deepslate")


# ---------------------------------------------------------------- the shell
def wall_radius(y, rib):
    """Where the solid wall starts at this height, for a rib or for the bay between two ribs."""
    if y < L1: return PIT
    if y >= DOME:
        cap = WALL - (y - DOME + 1) * 1.7
        return cap - 1.6 if rib else cap
    return RIB if rib else WALL


def shell(p):
    for y in range(H):
        base = max([b for b in (L1, L2, L3) if b <= y], default=0)
        k = y - base                                # height above the deck this part of the wall stands on
        for x in range(W):
            for z in range(W):
                r, arc, bay = polar(x, z)
                rib = arc < 1.45
                edge = wall_radius(y, rib)
                band = y >= L1 and y < DOME and k in (5, 6)
                deep = not rib and L1 <= y < DOME and arc > 2.0 and k in (1, 2, 3, 4)
                if deep: edge = WALL + 0.9            # the bay's recessed panel
                if band and not rib: edge = WALL - 0.7   # the tuff band stands proud of it
                if y == 0 or y == H - 1 or min(x, z, W - 1 - x, W - 1 - z) == 0: s_ = "minecraft:deepslate_bricks"
                elif r < edge: s_ = AIR
                elif y < L1:                           # the pit's lining: wet and mossy near the water
                    if y == L1 - 1: s_ = "minecraft:polished_deepslate"
                    elif rib: s_ = BASALT
                    elif y <= WATER + 1 and p.chance(0.4): s_ = p.pick("minecraft:mossy_cobblestone", "minecraft:mossy_stone_bricks", "minecraft:cobbled_deepslate")
                    else: s_ = masonry(p)
                elif rib and y < DOME:
                    if k in (0, 1): s_ = "minecraft:polished_deepslate"
                    elif k == 7: s_ = "minecraft:chiseled_deepslate" if arc < 0.7 else "minecraft:polished_deepslate"
                    elif k == 6: s_ = "minecraft:tuff_bricks"
                    else: s_ = BASALT if arc < 0.75 else "minecraft:deepslate_bricks"
                elif y >= DOME:
                    s_ = "minecraft:waxed_weathered_cut_copper" if rib and arc < 0.75 else "minecraft:polished_deepslate" if rib else masonry(p)
                elif band: s_ = "minecraft:chiseled_tuff_bricks" if k == 5 else "minecraft:tuff_bricks"
                elif k == 1: s_ = "minecraft:polished_tuff"
                elif not deep: s_ = "minecraft:deepslate_bricks"
                else: s_ = masonry(p)
                p.set(x, y, z, s_)


# ---------------------------------------------------------------- the core
REACH = 11


def reach(y):
    """How far the buttresses reach from the centre at this height."""
    if y <= 6: return REACH
    return max(6, REACH - (y - 5) // 2)


CHAMBERS = ((6, 14), (19, 23), (27, 33))           # the glass parts (first and last y)


def core(p):
    for y in range(1, H - 1):
        glass = any(a <= y <= b for a, b in CHAMBERS)
        top = reach(y + 1)
        for dx in range(-REACH, REACH + 1):
            for dz in range(-REACH, REACH + 1):
                ax, az = abs(dx), abs(dz)
                far, near = max(ax, az), min(ax, az)
                x, z = C + dx, C + dz
                column = far <= 6 and ax + az <= 9
                fin = far <= reach(y) and far - near <= 2 and near >= 2
                if not (column or fin): continue
                if column and glass and far <= 5 and not (near >= 3 and far >= 4):
                    if far == 5 and near <= 2: s_ = "minecraft:light_blue_stained_glass" if (y - 5) % 5 == 0 else "minecraft:cyan_stained_glass"
                    elif far == 5: s_ = "minecraft:deepslate_bricks"
                    else: s_ = AIR
                elif column and glass and far == 6 and near <= 2: continue       # the glass sits one block back between its two posts
                elif column and far == 6 and near == 3: s_ = bulb(0) if y in (10, 16, 21, 25, 30, 35) else BASALT
                elif column and not glass:
                    ends = [b for _, b in CHAMBERS] + [a - 1 for a, _ in CHAMBERS]
                    if far == 6 and y in (L2 - 2, L3 + 1, 34): s_ = "minecraft:chiseled_tuff"
                    elif far >= 5 and (y in ends or y - 1 in ends): s_ = "minecraft:waxed_exposed_cut_copper" if y <= 26 else "minecraft:waxed_cut_copper"
                    elif y > 34: s_ = "minecraft:waxed_weathered_cut_copper" if y % 3 == 0 else "minecraft:polished_deepslate"
                    else: s_ = "minecraft:deepslate_tiles" if far >= 5 else "minecraft:sea_lantern" if far <= 1 else "minecraft:polished_deepslate"
                elif far > top or (fin and not column and far == reach(y) and far - near == 0): s_ = "minecraft:polished_deepslate"
                elif y <= WATER + 1 and p.chance(0.3): s_ = p.pick("minecraft:mossy_cobblestone", "minecraft:cobbled_deepslate")
                else: s_ = p.pick(*["minecraft:deepslate_bricks"] * 6, "minecraft:cracked_deepslate_bricks", "minecraft:deepslate_tiles")
                p.set(x, y, z, s_)
    # the buttresses: a stair block on every tread that has room for one, a stone emblem on each foot
    for y in range(6, 22):
        for dx in range(-REACH, REACH + 1):
            for dz in range(-REACH, REACH + 1):
                x, z = C + dx, C + dz
                far, near = max(abs(dx), abs(dz)), min(abs(dx), abs(dz))
                if far - near <= 2 and near >= 2 and reach(y + 1) < far <= reach(y) and is_air(p, x, y + 1, z) and far != near:
                    p.set(x, y + 1, z, stair("deepslate_tile" if (far + y) % 3 else "polished_deepslate", OPP[outward(x, z)]))
    for sx in (-1, 1):
        for sz in (-1, 1):
            p.set(C + REACH * sx, 6, C + (REACH - 1) * sz, "minecraft:chiseled_deepslate"); p.set(C + (REACH - 1) * sx, 6, C + REACH * sz, "minecraft:chiseled_deepslate")
    for sx in (-1, 1):                                      # lamps let into the buttresses, facing the glass and the decks
        for sz in (-1, 1):
            for far, near, y in ((10, 8, 6), (8, 6, 10), (7, 5, 13), (6, 4, 16)):
                for ax, az in ((far, near), (near, far)):
                    if state(p, C + ax * sx, y, C + az * sz) not in ("", AIR): p.set(C + ax * sx, y, C + az * sz, bulb(0))
    # the heart: caged lamps hung on chains in each chamber
    for a, b in CHAMBERS:
        for y in range(a, b + 1):
            for dx in range(-2, 3):
                for dz in range(-2, 3):
                    if abs(dx) + abs(dz) > 3: continue
                    ring = (y - a) % 4 == 3
                    p.set(C + dx, y, C + dz, "minecraft:waxed_oxidized_cut_copper" if ring and max(abs(dx), abs(dz)) == 2 else "minecraft:sea_lantern")


# ---------------------------------------------------------------- decks, bridges, railings
def on_bridge(x, z):
    """'whole' for the east bridge, 'broken' for what is left of the west one, None elsewhere (decks are at L2)."""
    dx, dz = x - C, z - C
    if abs(dz) > 2 or not 8 <= abs(dx) <= 23: return None
    if dx > 0: return "whole"
    ragged = (dz * 7) % 3
    return "broken" if abs(dx) >= 18 - ragged or abs(dx) <= 10 + (dz % 2) else None


def decks(p):
    decked = {L1: set(), L2: set(), L3: set()}
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            r, arc, bay = polar(x, z)
            far, near = max(abs(x - C), abs(z - C)), min(abs(x - C), abs(z - C))
            if r >= PIT and is_air(p, x, L1 + 1, z):
                if r < PIT + 1: s_ = "minecraft:polished_deepslate"
                elif r < PIT + 2: s_ = "minecraft:yellow_concrete" if (x + z) % 4 < 2 else "minecraft:black_concrete"
                elif r < PIT + 4: s_ = "minecraft:waxed_exposed_cut_copper" if p.chance(0.25) else "minecraft:waxed_cut_copper"
                else: s_ = masonry(p)
                p.set(x, L1, z, s_); decked[L1].add((x, z))
            for y, inner in ((L2, PIT - 0.2), (L3, PIT + 0.4)):
                whole = r >= inner or (y == L3 and abs(x - C) <= 6 and z <= 10) or (y == L2 and C + 19 <= x <= C + 23 and C - 7 <= z <= C - 5) or (y == L2 and (on_bridge(x, z) or (far in (7, 8, 9) and far + near <= 14)))
                if not whole or not is_air(p, x, y + 1, z): continue
                grate = p.pick("minecraft:waxed_copper_grate", "minecraft:waxed_copper_grate", "minecraft:waxed_exposed_copper_grate")
                if on_bridge(x, z) and y == L2 and r < inner: s_ = grate if abs(z - C) <= 1 else "minecraft:polished_deepslate"
                elif r < inner: s_ = "minecraft:polished_deepslate" if far == 9 or far + near == 14 else grate
                elif r < inner + 1: s_ = "minecraft:polished_deepslate"
                elif r < inner + 2.6: s_ = grate
                else: s_ = "minecraft:deepslate_tiles"
                if state(p, x, y, z) == AIR or r >= RIB: p.set(x, y, z, s_)
                decked[y].add((x, z))
    # brackets of upside-down stairs under both upper decks, two steps out from every rib
    for y in (L2, L3):
        for x, z in decked[y]:
            r, arc, _ = polar(x, z)
            if arc < 1.0 and r < RIB and r >= PIT + 1:
                if is_air(p, x, y - 1, z): p.set(x, y - 1, z, stair("polished_deepslate", outward(x, z), "top") if r < RIB - 1 else "minecraft:polished_deepslate")
                if r >= RIB - 1 and is_air(p, x, y - 2, z): p.set(x, y - 2, z, stair("polished_deepslate", outward(x, z), "top"))
                if arc < 0.45 and PIT + 1.6 <= r < RIB - 1 and is_air(p, x, y - 2, z): p.set(x, y - 2, z, "minecraft:lantern[hanging=true,waterlogged=false]")
    for x in range(C + 9, C + 22):                    # the bridge's beam, and stumps under the broken one
        for z in (C - 1, C, C + 1):
            if is_air(p, x, L2 - 1, z): p.set(x, L2 - 1, z, "minecraft:deepslate_bricks" if z == C else stair("deepslate_brick", "south" if z < C else "north", "top"))
    return decked


def railing(p, y, cells, skip=()):
    """A closed railing of upright copper trapdoors. Only a long diagonal edge gets stone walls, two deep so that they join into one line; a single outside
    corner is a copper grate, level with the panels. No post ever stands alone: the owner pointed those out twice (2026-12-22)."""
    def drop(x, z): return (x, z) not in cells and is_air(p, x, y + 1, z) and is_air(p, x, y, z)
    edge = {}
    for x, z in cells:
        if (x, z) in skip or not is_air(p, x, y + 1, z): continue
        sides = [d for d, (ax, az) in SIDES.items() if drop(x + ax, z + az)]
        if sides or any(drop(x + ax, z + az) for ax in (-1, 1) for az in (-1, 1)): edge[(x, z)] = sides
    near = lambda c: [(c[0] + ax, c[1] + az) for ax, az in SIDES.values()]
    outer = {c for c, sides in edge.items() if len(sides) >= 2}
    line = {c for c, sides in edge.items() if not sides and sum(n in outer for n in near(c)) >= 2}      # the cells behind a diagonal edge
    line |= {c for c in outer if any(n in line for n in near(c))}
    seen = set()
    for c in sorted(line):                                                                             # a diagonal shorter than three steps is just a corner
        if c in seen: continue
        run, todo = {c}, [c]
        while todo:
            for n in near(todo.pop()):
                if n in line and n not in run: run.add(n); todo.append(n)
        seen |= run
        if len(run) < 5: line -= run
    walls = 0
    for (x, z), sides in sorted(edge.items()):
        if (x, z) in line:
            p.set(x, y + 1, z, wall_block("polished_deepslate"))
            walls += 1
            if walls % 9 == 0 and is_air(p, x, y + 2, z): p.set(x, y + 2, z, "minecraft:lantern[hanging=false,waterlogged=false]")
        elif len(sides) == 1:
            kind = p.pick("waxed_copper", "waxed_copper", "waxed_copper", "waxed_exposed_copper")
            p.set(x, y + 1, z, trapdoor(kind, OPP[sides[0]], "bottom", True))         # an open trapdoor stands on the side opposite its facing
        elif sides: p.set(x, y + 1, z, "minecraft:waxed_copper_grate")


def drop_lone_posts(p):
    """Takes away every railing post that joins no other one (call when the piece is finished: later steps may lay a kerb where the railing was)."""
    posts = {c for c in p.cells if "polished_deepslate_wall" in p.cells[c][0]}
    for x, y, z in posts:
        if any((x + ax, y, z + az) in posts for ax, az in SIDES.values()): continue
        p.set(x, y, z, AIR)
        if "lantern[hanging=false" in state(p, x, y + 1, z) or all(is_air(p, x + ax, y + 1, z + az) for ax, az in SIDES.values()) and is_air(p, x, y + 2, z): p.set(x, y + 1, z, AIR)   # its lantern, or rubble lying on it


# ---------------------------------------------------------------- what stands on the walls
def bays(p):
    for n in range(BAYS):
        angle = n * STEP
        for base in (L1, L2, L3):
            kind = (n * 5 + base) % 4
            face = [(x, z) for x in range(1, W - 1) for z in range(1, W - 1)
                    if polar(x, z)[2] == n and polar(x, z)[1] > 2.0 and WALL + 0.9 <= polar(x, z)[0] < WALL + 2.4]
            seen = [(x, z) for x, z in face if any(is_air(p, x + ax, base + 2, z + az) for ax, az in SIDES.values())]
            if not seen: continue
            if kind == 0:                              # a vent
                for x, z in seen:
                    for y in (base + 2, base + 3): p.set(x, y, z, p.pick("minecraft:waxed_copper_grate", "minecraft:waxed_exposed_copper_grate"))
            elif kind == 1 and n % 5 in (0, 2):             # a sealed blast shutter in a tuff frame
                mx, mz = min(seen, key=lambda c: math.hypot(c[0] - at(angle, WALL + 1.5)[0], c[1] - at(angle, WALL + 1.5)[1]))
                for x, z in seen:
                    for y in range(base + 1, base + 5): p.set(x, y, z, "minecraft:polished_tuff" if y < base + 4 else "minecraft:chiseled_tuff")
                near = sorted(seen, key=lambda c: abs(c[0] - mx) + abs(c[1] - mz))[:3]
                for x, z in near:
                    for y in (base + 1, base + 2, base + 3): p.set(x, y, z, "minecraft:waxed_exposed_cut_copper" if y != base + 2 else "minecraft:waxed_weathered_cut_copper")
                p.set(mx, base + 2, mz, "minecraft:waxed_exposed_chiseled_copper")
            elif kind == 2:                            # a broken panel: rough stone behind, growth in it
                for x, z in seen:
                    for y in range(base + 1, base + 5):
                        if p.chance(0.55): p.set(x, y, z, p.pick("minecraft:cobbled_deepslate", "minecraft:tuff", "minecraft:cracked_deepslate_tiles", "minecraft:mossy_cobblestone"))
    # one lamp on the face of every rib and level: a copper bulb on a bracket; some have aged or died
    for n in range(BAYS):
        for base in (L1, L2, L3):
            spots = [(x, z) for x in range(1, W - 1) for z in range(1, W - 1)
                     if polar(x, z)[1] < 1.0 and RIB - 1.3 <= polar(x, z)[0] < RIB and is_air(p, x, base + 4, z)
                     and state(p, x + SIDES[outward(x, z)][0], base + 4, z + SIDES[outward(x, z)][1]) == BASALT
                     and abs(math.degrees(math.atan2(z - C, x - C)) % 360 - (n * STEP + STEP / 2)) < 6]
            if not spots: continue
            x, z = min(spots, key=lambda c: polar(*c)[1])
            p.set(x, base + 4, z, DEAD_LAMP if p.chance(0.12) else p.pick(bulb(0), bulb(0), bulb(1)))
            p.set(x, base + 5, z, slab_state("tuff_brick", "bottom"))
            p.set(x, base + 3, z, stair("polished_deepslate", outward(x, z), "top"))


def pipes(p):
    """Copper mains set back into their bays, clear of the walkway: bright under the crown, greener the nearer the water, with a collar under each deck."""
    ages = ("minecraft:waxed_copper_block", "minecraft:waxed_exposed_copper", "minecraft:waxed_weathered_copper")
    for angle in (36, 54, 144, 198, 324):
        x0, z0 = at(angle, WALL + 0.5)
        cells = [(x0 + i - (1 if x0 > C else 0), z0 + j - (1 if z0 > C else 0)) for i in (0, 1) for j in (0, 1)]
        thin = at(angle + 6.5, WALL + 0.3)
        for y in range(L1 + 1, H - 1):
            age = 2 if y < L1 + 5 + p.rng.randint(0, 1) else 1 if y < L2 + 6 + p.rng.randint(0, 1) else 0
            for x, z in cells: p.set(x, y, z, ages[age])
            if thin not in cells: p.set(thin[0], y, thin[1], "minecraft:waxed_cut_copper" if y % 8 == 6 else ages[min(2, age + 1)])
            if y in (L2 - 2, L3 - 2, L3 + 6):
                for x in range(min(c[0] for c in cells) - 1, max(c[0] for c in cells) + 2):
                    for z in range(min(c[1] for c in cells) - 1, max(c[1] for c in cells) + 2):
                        if is_air(p, x, y, z): p.set(x, y, z, "minecraft:waxed_exposed_cut_copper")


# ---------------------------------------------------------------- the control booth
def booth(p):
    x0, x1, z0, z1, f = C + 12, C + 24, C - 17, C - 8, L2
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if math.hypot(x - C, z - C) > WALL + 1.5: continue
            wall = x in (x0, x1) or z in (z0, z1)
            inset = min(x - x0, z1 - z)                    # distance from the two outer faces
            p.set(x, f, z, "minecraft:polished_deepslate" if wall else "minecraft:deepslate_tiles" if (x + z) % 2 else "minecraft:polished_deepslate")
            if inset >= 1: p.set(x, f - 1, z, "minecraft:deepslate_bricks")
            elif is_air(p, x, f - 1, z): p.set(x, f - 1, z, stair("deepslate_brick", "east" if x == x0 else "north", "top"))
            if inset >= 3: p.set(x, f - 2, z, "minecraft:polished_deepslate")
            for y in range(f + 1, f + 6): p.set(x, y, z, AIR if not wall else "minecraft:deepslate_bricks")
            p.set(x, f + 6, z, "minecraft:chiseled_tuff_bricks" if wall else "minecraft:polished_deepslate")
            if inset >= 1: p.set(x, f + 7, z, "minecraft:deepslate_tiles")
            else: p.set(x, f + 7, z, stair("deepslate_tile", "east" if x == x0 else "north"))
    for z in range(z0 + 1, z1):                            # the long window over the pit, the short one to the south
        for y in (f + 2, f + 3, f + 4):
            if state(p, x0, y, z): p.set(x0, y, z, pane("light_blue") if (y, z) not in ((f + 3, z1 - 3), (f + 4, z1 - 3)) else AIR)
    for x in range(x0 + 1, x0 + 5):
        for y in (f + 2, f + 3, f + 4): p.set(x, y, z1, pane("light_blue"))
    door = C + 21
    for y in (f + 1, f + 2, f + 3): p.set(door, y, z1, AIR)
    for x in (door - 1, door + 1):
        for y in range(f + 1, f + 5): p.set(x, y, z1, "minecraft:polished_tuff")
    # the desk under the window, its instruments, and the room behind it
    for z in range(z0 + 3, z1):
        if not is_air(p, x0 + 1, f + 1, z): continue
        p.set(x0 + 1, f + 1, z, stair("polished_deepslate", "west", "top") if z % 3 else "minecraft:waxed_chiseled_copper")
        if z % 3 == 0: p.set(x0 + 1, f + 2, z, "minecraft:daylight_detector[inverted=false,power=0]")
        elif z % 3 == 1: p.set(x0 + 1, f + 2, z, "minecraft:lever[face=floor,facing=east,powered=false]")
        else: p.set(x0 + 1, f + 2, z, "minecraft:polished_blackstone_button[face=floor,facing=east,powered=false]")
    for x in (x0 + 2, x0 + 4): p.set(x, f + 1, z1 - 1, lectern("north"))
    for x, z in ((x0 + 3, C - 11), (x0 + 7, C - 10), (x0 + 3, C - 14), (x0 + 7, C - 13)): p.set(x, f + 5, z, bulb(0))
    # the two walls without windows: a tuff base, a band under the ceiling, and between pilasters a rack of instruments, a vent or a lit gauge
    inside = {(x, z) for x in range(x0 + 1, x1) for z in range(z0 + 1, z1) if is_air(p, x, f + 4, z)}
    for x, z in sorted(inside):
        for ax, az in SIDES.values():
            wx, wz = x + ax, z + az
            if (wx, wz) in inside or not solid(p, wx, f + 3, wz) or wx == x0 or (wz == z1 and abs(wx - door) <= 1): continue
            k = (wx if ax == 0 else wz) % 6
            p.set(wx, f + 1, wz, "minecraft:polished_tuff"); p.set(wx, f + 5, wz, "minecraft:chiseled_tuff_bricks")
            for y in (f + 2, f + 3, f + 4):
                if k == 0: s_ = "minecraft:polished_deepslate"
                elif k in (1, 2): s_ = "minecraft:waxed_chiseled_copper" if y == f + 3 else "minecraft:waxed_exposed_cut_copper"
                elif k == 3: s_ = "minecraft:sea_lantern" if y == f + 3 else "minecraft:polished_deepslate"
                else: s_ = "minecraft:waxed_copper_grate" if y != f + 2 else "minecraft:deepslate_tiles"
                p.set(wx, y, wz, s_)
    p.container(x0 + 7, f + 1, C - 14, "terminal", chest("west"))
    p.set(x0 + 6, f + 1, C - 15, BARREL)
    sign(p, x0 + 5, f + 3, z0 + 1, "south", ["CORE STATUS", "Coolant: 61%", "Resonance: ####", "ALARM ACKNOWLEDGED"])


# ---------------------------------------------------------------- the ways up
def stairs_tower(p):
    """A square spiral, two wide, that climbs eight blocks a turn: one turn from deck to deck."""
    o = 3                                                    # the tower's inside is o+1..o+6 on both axes, beside the ring
    for y in range(L1, L3 + 7):
        for x in range(1, 7):
            for z in range(1, 7):
                middle = x in (3, 4) and z in (3, 4)
                p.set(o + x, y, o + z, BASALT if middle else AIR if L1 < y < L3 + 6 else "minecraft:deepslate_bricks")
    corner = {"a": (5, 5), "b": (5, 1), "c": (1, 1), "d": (1, 5)}
    flights = (("b", "north", [(5, 4), (6, 4)], [(5, 3), (6, 3)]), ("c", "west", [(4, 1), (4, 2)], [(3, 1), (3, 2)]),
               ("d", "south", [(1, 3), (2, 3)], [(1, 4), (2, 4)]), ("a", "east", [(3, 5), (3, 6)], [(4, 5), (4, 6)]))
    for base in (L1, L2):
        h = base
        for end, facing, low, high in flights:
            for step, cells in ((1, low), (2, high)):
                for x, z in cells:
                    p.set(o + x, h + step, o + z, stair("deepslate_brick", facing))
                    if h + step - 1 > L1: p.set(o + x, h + step - 1, o + z, stair("deepslate_brick", OPP[facing], "top") if step == 1 else "minecraft:deepslate_bricks")
            h += 2
            for i in (0, 1):
                for j in (0, 1): p.set(o + corner[end][0] + i, h, o + corner[end][1] + j, "minecraft:polished_deepslate")
    for y in (L1 + 5, L2 + 5, L3 + 4):
        for x, z in ((3, 3), (4, 4)): p.set(o + x, y, o + z, bulb(0))
    for f in (L1, L2, L3):                                 # a lit passage from the stair to each deck
        for x in range(o + 7, C):
            for z in (o + 5, o + 6):
                if polar(x, z)[0] < RIB - 0.5: continue
                p.set(x, f, z, "minecraft:polished_deepslate")
                for y in range(f + 1, f + 4): p.set(x, y, z, AIR)
        p.set(o + 8, f + 4, o + 5, bulb(0))
        for z in (o + 5, o + 6): p.set(o + 7, f + 4, z, "minecraft:chiseled_tuff_bricks")


def ladder_shaft(p):
    """The way in from the concourse: the hatch in the roof, a ladder to the top deck, a doorway onto the balcony that faces the core."""
    for y in range(L3, H):
        for x in range(C - 2, C + 3):
            for z in range(1, 7):
                inner = abs(x - C) <= 1 and 3 <= z <= 5
                if inner and y > L3: s_ = AIR
                elif abs(x - C) == 2 and z == 6: s_ = BASALT
                else: s_ = "minecraft:tuff_bricks" if y % 8 == 6 else masonry(p)
                p.set(x, y, z, s_)
    for y in range(L3 + 1, H): p.set(C, y, 3, ladder("south"))
    for x in range(C - 1, C + 2):
        for y in (L3 + 1, L3 + 2, L3 + 3): p.set(x, y, 6, AIR)
        p.set(x, L3 + 4, 6, "minecraft:chiseled_tuff_bricks")
    p.set(C - 1, L3 + 6, 5, bulb(1)); p.set(C + 1, L3 + 11, 5, bulb(0))
    p.jigsaw(C, H - 1, 4, "up_south", NS + ":cx_up", joint="aligned")


# ---------------------------------------------------------------- water, ruin and growth
def flood(p):
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            for y in range(1, WATER + 1):
                if polar(x, z)[0] < PIT and is_air(p, x, y, z): p.set(x, y, z, WATER_BLOCK)
    for x in range(1, W - 1):                              # work lights on the pit floor, so the water glows
        for z in range(1, W - 1):
            r, arc, _ = polar(x, z)
            if (17.4 <= r < 18.4 and arc < 1.0) or (r < PIT - 1 and (x - C) % 6 == 0 and (z - C) % 6 == 0): p.set(x, 0, z, "minecraft:sea_lantern")
    # three outfalls: a pipe from the wall ends in a square copper mouth over the pit. The source block sits inside the mouth, so it can only fall
    for angle in (54, 144, 246):
        x, z = at(angle, PIT - 2.6)
        ox, oz = SIDES[outward(x, z)]
        y = L2 - 1
        for i in range(2, 10):
            for up in (0, 1):
                if polar(x + ox * i, z + oz * i)[0] < WALL + 1 and (up == 0 or polar(x + ox * i, z + oz * i)[0] < PIT + 0.4):
                    if is_air(p, x + ox * i, y - 1 + up, z + oz * i): p.set(x + ox * i, y - 1 + up, z + oz * i, "minecraft:waxed_weathered_copper" if i % 4 else "minecraft:waxed_exposed_cut_copper")
        for ax in (-1, 0, 1):
            for az in (-1, 0, 1):
                p.set(x + ax, y, z + az, WATER_BLOCK if not (ax or az) else "minecraft:waxed_exposed_cut_copper")
                p.set(x + ax, y + 1, z + az, "minecraft:waxed_weathered_copper" if not (ax or az) else slab_state("waxed_exposed_cut_copper"))
                if ax or az: p.set(x + ax, y - 1, z + az, slab_state("waxed_weathered_cut_copper", "top"))
        for low in range(WATER + 1, y): p.set(x, low, z, "minecraft:water[level=8]")
    # a ladder out of the water, south
    for y in range(1, L1 + 1): p.set(C, y, C + 20, f"minecraft:ladder[facing=north,waterlogged={'true' if y <= WATER else 'false'}]")


def ruin(p):
    # the west bridge lies in the water below its gap
    for dx in range(-18, -11):
        for dz in range(-3, 4):
            x, z = C + dx, C + dz
            top = int(3 + 3 * (1 - abs(dx + 15) / 3.6) * (1 - abs(dz) / 4.5) + p.rng.random() * 1.4)
            for y in range(1, min(top, 7) + 1):
                if state(p, x, y, z) in (WATER_BLOCK, AIR):
                    p.set(x, y, z, p.pick("minecraft:cobbled_deepslate", "minecraft:deepslate_bricks", "minecraft:polished_deepslate", "minecraft:cracked_deepslate_bricks", "minecraft:waxed_copper_grate"))
    for x, z in ((C - 17, C - 2), (C - 17, C + 2), (C - 10, C + 1)):
        for y in range(L2 - 1, L2 - 1 - p.rng.randint(2, 5), -1):
            if is_air(p, x, y, z): p.set(x, y, z, chain())
    # chains with lamps from the crown of the shaft
    for n in range(8):
        x, z = at(n * 45 + 22.5, 14.5)
        top = max(y for y in range(DOME - 1, H) if is_air(p, x, y, z))
        low = top - p.rng.randint(3, 9)
        for y in range(low, top + 1): p.set(x, y, z, chain())
        p.set(x, low - 1, z, "minecraft:lantern[hanging=true,waterlogged=false]" if n % 3 else bulb(1))
    # growth: vines where water runs, lichen in the damp of the pit
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            r = polar(x, z)[0]
            for low, high, lo, hi, chance, what in ((WATER + 1, L1 - 1, PIT - 1.2, PIT, 0.2, "lichen"), (L1 + 2, L1 + 6, WALL - 1.5, WALL + 1, 0.05, "vine"),
                                                    (L2 + 2, L2 + 6, WALL - 1.5, WALL + 1, 0.05, "vine"), (L3 + 2, L3 + 7, WALL - 1.5, WALL + 1, 0.06, "vine")):
                if not lo <= r < hi or not p.chance(chance): continue
                for d, (ax, az) in SIDES.items():
                    if not solid(p, x + ax, high, z + az): continue
                    flags = ",".join(f"{q}={'true' if q == d else 'false'}" for q in ("east", "north", "south", "west"))
                    if what == "lichen":
                        y = p.rng.randint(low, high)
                        if is_air(p, x, y, z) and solid(p, x + ax, y, z + az): p.set(x, y, z, f"minecraft:glow_lichen[down=false,{flags},up=false,waterlogged=false]")
                    else:
                        for y in range(high, low - 1, -1):
                            if not is_air(p, x, y, z) or not (y == high or p.chance(0.75)): break
                            p.set(x, y, z, f"minecraft:vine[{flags},up=false]")
                    break


def reactor():
    p = Piece("cx_reactor", W, H, W, 1401)
    shell(p)
    core(p)
    decked = decks(p)
    bays(p)
    pipes(p)
    booth(p)
    ladder_shaft(p)
    stairs_tower(p)
    flood(p)
    railing(p, L1, decked[L1], skip={(C, C + 21)})
    railing(p, L2, decked[L2], skip={(C - 17, C), (C - 10, C)})
    railing(p, L3, decked[L3])
    ruin(p)
    x, z = at(STEP * 7, WALL - 0.6)
    p.container(x, L1 + 1, z, "supply", BARREL)
    corners = [(x, y, z) for x in range(2, W - 2) for y in range(L1 + 1, L3 + 7) for z in range(2, W - 2)        # webs only where they have something to hang from
               if polar(x, z)[0] > PIT + 3 and is_air(p, x, y, z) and solid(p, x, y + 1, z) and sum(solid(p, x + ax, y, z + az) for ax, az in SIDES.values()) >= 2]
    for pos in p.rng.sample(corners, min(16, len(corners))): p.set(*pos, "minecraft:cobweb")
    return p


VIEWS = {                                          # label: eye, target, vertical field of view (the game's default is 70)
    "hero": ((C + 0.5, L1 + 4.0, C + 24.3), (C + 0.5, L1 + 6.0, C), 70), "entry": ((C - 1.5, L3 + 2.7, 9.6), (C + 4, L2 - 2, C + 4), 80),
    "pit_up": ((C - 9, WATER + 1.6, C + 15), (C + 2, L3 + 2, C - 4), 80), "booth_back": ((C + 14, L2 + 2.7, C - 9.5), (C + 21, L2 + 2.2, C - 15), 80), "booth": ((C + 20, L2 + 2.7, C - 11), (C, L2, C + 1), 72),
    "down": ((C + 7.5, L3 + 3.2, C + 22), (C - 3, L1, C - 2), 75), "bridge": ((C - 21, L2 + 2.7, C + 5), (C + 6, L2 - 1, C - 3), 72),
    "wall": ((C + 0.5, L1 + 3.2, C + 12), (C + 0.5, L1 + 3.5, C + 30), 60),
}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    want = argv[1:] or list(VIEWS)
    p = reactor()
    for f in K.peek(p, out, "new_reactor", [(n, *VIEWS[n], "day") for n in want], size=(1700, 850)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
