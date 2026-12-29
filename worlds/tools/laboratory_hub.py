"""The Deep Campus hub (cx_concourse), rebuilt in the look of the reactor (tools/laboratory_reactor.py).

An octagonal hall inside a square shell: a service core with the ladder in the middle, two ring decks nine blocks apart, two stairs from the floor that
land on balconies bridged to the core, two more up to the gallery. The four long sides hold the wings' portals; the four cut corners hold an overgrown
garden on the floor and a glass-fronted office above it. The north-west corner of the roof has come down.
What other pieces rely on: a door in the middle of each side at floor level, the ladder one cell north of the middle, and the two vertical connectors.

Preview: py -3 tools/laboratory_hub.py --peek [out_dir] [view ...]
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import lab_kit as K  # noqa: E402
from lab_kit import (Piece, NS, BARREL, COLORS, DEAD_LAMP, ROCK, RUBBLE, bulb, chain, door, ladder, lantern, lectern, sign, slab_state, stair)  # noqa: E402
from laboratory_reactor import AIR, BASALT, OPP, SIDES, drop_lone_posts, is_air, masonry, railing, solid, state  # noqa: E402

W, H, C = 49, 32, 24
M, G = 9, 18                                      # the two decks (the y of their floor blocks)
ROOM, M_IN, G_IN = 22, 14, 17                     # the wall's face and the inner edge of each deck, as octagon radii
DOME = 27                                         # from here up the wall steps inwards
COLLAR = 6.6                                      # the walkway round the core on the first deck
POOL = NS + ":laboratory_complex/"


def octo(x, z):
    a, b = abs(x - C), abs(z - C)
    return max(a, b, (a + b) * 0.7071)


def where(x, z):
    """('north'|'south'|'east'|'west', blocks from the middle of that side) or ('corner', blocks from the middle of the cut corner)."""
    dx, dz = x - C, z - C
    a, b = abs(dx), abs(dz)
    if (a + b) * 0.7071 > max(a, b): return "corner", (a - b) / 2
    if a >= b: return ("east" if dx > 0 else "west"), dz
    return ("south" if dz > 0 else "north"), dx


def is_rib(side, u):
    return abs(u) >= 5.5 if side == "corner" else abs(u) in (5, 9)


# ---------------------------------------------------------------- the shell
def shell(p):
    for y in range(H):
        base = 0 if y < M else M if y < G else G
        k = y - base
        for x in range(W):
            for z in range(W):
                r = octo(x, z)
                side, u = where(x, z)
                rib = is_rib(side, u)
                edge = ROOM - 0.6 if rib else ROOM + 1.1 if 1 <= k <= 5 else ROOM + 0.2
                if y >= DOME: edge = ROOM - (y - DOME + 1) * 2.2 - (1.2 if rib and abs(u) != 5 else 0)
                if y == 0: s_ = floor(p, x, z)
                elif y == H - 1 or min(x, z, W - 1 - x, W - 1 - z) == 0: s_ = "minecraft:deepslate_bricks" if y < H - 1 else masonry(p)
                elif r <= edge: s_ = AIR
                elif y >= DOME: s_ = "minecraft:waxed_exposed_cut_copper" if rib and abs(u) != 5 else masonry(p) if y % 2 else "minecraft:polished_deepslate"
                elif rib: s_ = "minecraft:polished_deepslate" if k in (0, 1, 8) else "minecraft:tuff_bricks" if k == 7 else BASALT if abs(u) in (5, 9) or abs(u) == 6 else "minecraft:deepslate_bricks"
                elif k == 7: s_ = "minecraft:tuff_bricks"
                elif k == 6: s_ = "minecraft:chiseled_tuff_bricks"
                elif k in (0, 8): s_ = "minecraft:polished_deepslate"
                elif k == 1: s_ = "minecraft:polished_tuff"
                else: s_ = masonry(p)
                p.set(x, y, z, s_)


def floor(p, x, z):
    """A Poke Ball twenty-four blocks across, inlaid in copper, stone and blackstone; from each portal two thin lines in the wing's colour lead to it."""
    dx, dz = x - C, z - C
    d, (side, u) = math.hypot(dx, dz), where(x, z)
    if d <= 6.6 and octo(x, z) > 4.3: return "minecraft:sea_lantern" if (dx * 3 + dz) % 4 == 0 else "minecraft:waxed_weathered_cut_copper"
    if d <= 11.2:
        if abs(dz) <= 1: return "minecraft:polished_blackstone"
        if dz < 0: return "minecraft:waxed_cut_copper" if p.chance(0.85) else "minecraft:waxed_exposed_cut_copper"
        return "minecraft:smooth_stone" if p.chance(0.88) else "minecraft:polished_andesite"
    if d <= 12.4: return "minecraft:polished_blackstone"
    if side != "corner" and abs(u) == 2: return f"minecraft:{COLORS[side]}_concrete"
    if side != "corner" and abs(u) < 2: return "minecraft:polished_deepslate"
    return "minecraft:deepslate_tiles" if (x // 2 + z // 2) % 2 else "minecraft:polished_deepslate"


def panels(p):
    """What fills the recesses between the ribs: vents, blast shutters, broken masonry, and on the upper levels a lit panel in the wing's colour."""
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            side, u = where(x, z)
            if side == "corner" or max(abs(x - C), abs(z - C)) != ROOM + 1: continue
            ax, az = SIDES[side]
            back = (x + ax, z + az)                        # the recess is one deep: its back is the piece's outer layer
            for n, base in enumerate((0, M, G)):
                if 6 <= abs(u) <= 8:
                    kind = (int(u > 0) + n + list(SIDES).index(side)) % 3
                    for y in range(base + 2, base + 6):
                        if kind == 0 and y in (base + 3, base + 4): p.set(x, y, z, "minecraft:waxed_exposed_copper_grate" if p.chance(0.4) else "minecraft:waxed_copper_grate")
                        elif kind == 1: p.set(back[0], y, back[1], "minecraft:waxed_chiseled_copper" if abs(u) == 7 and y == base + 3 else "minecraft:waxed_exposed_cut_copper" if y < base + 5 else "minecraft:chiseled_tuff")
                        elif p.chance(0.4): p.set(back[0], y, back[1], p.pick("minecraft:cobbled_deepslate", "minecraft:cracked_deepslate_tiles", "minecraft:mossy_cobblestone"))
                if base and abs(u) <= 4:                    # over each portal, on both decks: a tall window that glows in the wing's colour
                    for y in range(base + 2, base + 6):
                        if abs(u) in (1, 2): p.set(x, y, z, f"minecraft:{COLORS[side]}_stained_glass"); p.set(back[0], y, back[1], "minecraft:sea_lantern")
                        else: p.set(x, y, z, "minecraft:polished_deepslate" if abs(u) in (0, 3) else "minecraft:deepslate_bricks")
    for x in range(1, W - 1):                               # a lamp on every rib of the long sides, each level
        for z in range(1, W - 1):
            side, u = where(x, z)
            if side == "corner" or abs(u) not in (5, 9) or max(abs(x - C), abs(z - C)) != ROOM - 1: continue
            for base in (0, M, G):
                if not is_air(p, x, base + 4, z): continue
                p.set(x, base + 4, z, DEAD_LAMP if p.chance(0.1) else p.pick(bulb(0), bulb(0), bulb(1)))
                p.set(x, base + 5, z, slab_state("tuff_brick")); p.set(x, base + 3, z, stair("polished_deepslate", side, "top"))


def portals(p):
    for side, (ax, az) in SIDES.items():
        door(p, side, C, half=3, height=5, pool=POOL + "spine")
        for u in range(-5, 6):
            x, z = C + ax * (ROOM + 1) + (u if az else 0), C + az * (ROOM + 1) + (u if ax else 0)
            fx, fz = x - ax, z - az                         # one block into the room
            for y in range(1, 9):
                if abs(u) <= 3 and y <= 5: s_ = AIR
                elif abs(u) == 4 and 2 <= y <= 5: s_ = f"minecraft:{COLORS[side]}_stained_glass"
                elif abs(u) <= 4: s_ = "minecraft:tuff_bricks" if y != 7 else bulb(0) if abs(u) == 2 else "minecraft:chiseled_tuff"
                else: continue
                p.set(x, y, z, s_)
                if abs(u) == 4 and 2 <= y <= 5: p.set(x + ax, y, z + az, "minecraft:sea_lantern")
            if abs(u) <= 4 and is_air(p, fx, 6, fz): p.set(fx, 6, fz, stair("polished_deepslate", side, "top")); p.set(fx, 7, fz, slab_state("polished_deepslate"))


# ---------------------------------------------------------------- the core
def spindle(p):
    for x in range(C - 4, C + 5):
        for z in range(C - 4, C + 5):
            a, b = abs(x - C), abs(z - C)
            far, near = max(a, b), min(a, b)
            if a + b > 6: continue
            for y in range(1, H - 1):
                k = y % 9
                glass = 3 <= k <= 6
                if far <= 1: s_ = AIR
                elif far == 4 and near <= 1: s_ = ("minecraft:cyan_stained_glass" if k != 5 else "minecraft:light_blue_stained_glass") if glass else "minecraft:waxed_exposed_cut_copper" if k in (2, 7) else "minecraft:chiseled_tuff"
                elif far == 4: s_ = bulb(0) if k == 7 else BASALT
                elif far == 3 and near <= 1: s_ = "minecraft:sea_lantern" if glass else "minecraft:deepslate_bricks"
                elif far == 3 and near == 3: s_ = "minecraft:waxed_exposed_cut_copper" if k in (2, 7) else "minecraft:deepslate_bricks"
                elif far == 2 and near == 0 and y % 6 == 3 and z >= C: s_ = "minecraft:sea_lantern"      # light inside the ladder shaft
                else: s_ = "minecraft:deepslate_bricks"
                p.set(x, y, z, s_)
    for x in range(C - 1, C + 2):                           # the doorway at the foot, south
        for z in range(C + 2, C + 5):
            for y in (1, 2, 3): p.set(x, y, z, AIR)
            p.set(x, 4, z, "minecraft:chiseled_tuff_bricks")
    for x in range(C - 6, C + 7):                           # the crown where the core meets the roof
        for z in range(C - 6, C + 7):
            for y, reach in ((H - 4, 4.4), (H - 3, 5.2), (H - 2, 6.4)):
                if octo(x, z) <= reach and is_air(p, x, y, z) and max(abs(x - C), abs(z - C)) > 1: p.set(x, y, z, "minecraft:waxed_exposed_cut_copper" if y != H - 3 else "minecraft:polished_deepslate")
    for x in range(C - 1, C + 2):                           # the hatches: down to the reactor, up to the shaft
        for z in range(C - 1, C + 2):
            p.set(x, 0, z, AIR); p.set(x, H - 1, z, AIR)
    for y in range(H): p.set(C, y, C - 1, ladder("south"))
    p.jigsaw(C, H - 1, C, "up_south", NS + ":cx_top", joint="aligned")
    p.jigsaw(C, 0, C, "down_south", NS + ":cx_down", POOL + "reactor", NS + ":cx_up", joint="aligned")
    for x in range(1, W - 1):                               # lamps on the roof's ribs
        for z in range(1, W - 1):
            side, u = where(x, z)
            for y in (DOME + 1, DOME + 3):
                if side == "corner" and 5.5 <= abs(u) <= 6 and state(p, x, y, z) != AIR and is_air(p, x, y - 1, z) and any(is_air(p, x + ax, y, z + az) for ax, az in SIDES.values()): p.set(x, y, z, bulb(0))
    for x in range(1, W - 1):                               # a ring of daylight lamps in the roof round the crown
        for z in range(1, W - 1):
            r = octo(x, z)
            if 8 <= r < 11 and is_air(p, x, H - 2, z):
                p.set(x, H - 1, z, "minecraft:waxed_exposed_cut_copper" if r < 8.8 or r >= 10.2 else "minecraft:sea_lantern" if (x + z) % 3 else DEAD_LAMP)


# ---------------------------------------------------------------- decks and stairs
def flights():
    """Every step as (x, y, z, facing, is_parapet). Two flights from the floor to the first deck, two from there to the gallery; each pair is one turned half round."""
    out = []
    for s_ in (1, -1):
        for i in range(9):
            for w in (11, 12, 13): out.append((C + s_ * (13 - i), 1 + i, C - s_ * w, "west" if s_ > 0 else "east", w == 11))
            for w in (15, 16, 17): out.append((C + s_ * w, M + 1 + i, C - s_ * (13 - i), "south" if s_ > 0 else "north", w == 15))
    return out


def fallen(x, z): return math.hypot(x - C + 14, z - C + 14) < 6.2      # the part of the gallery the roof took with it


def decks(p):
    steps = flights()
    headroom = {(x, y + up, z) for x, y, z, _, _ in steps for up in (0, 1, 2, 3)}
    decked = {M: set(), G: set()}
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            dx, dz, r = x - C, z - C, octo(x, z)
            for y, inner in ((M, M_IN), (G, G_IN)):
                ring = r >= inner
                landing = y == M and abs(dx) <= 4 and 11 <= abs(dz) <= 13 or y == G and 15 <= abs(dx) <= 17 and -4 <= dz * (1 if dx > 0 else -1) <= -1
                bridge = y == M and (abs(dx) <= 2 and 5 <= abs(dz) <= 10 or 4.3 < r <= COLLAR)
                if not (ring or landing or bridge) or not is_air(p, x, y + 1, z) or (x, y, z) in headroom: continue
                if y == G and fallen(x, z): continue
                if ring and r < inner + 1 or landing and max(abs(dz), 0) == 11 and y == M or bridge and (abs(dx) == 2 or r > COLLAR - 0.7) and abs(dz) > 4: s_ = "minecraft:polished_deepslate"
                elif r < inner + 3.4 or bridge or landing: s_ = p.pick("minecraft:waxed_copper_grate", "minecraft:waxed_copper_grate", "minecraft:waxed_exposed_copper_grate")
                else: s_ = "minecraft:deepslate_tiles" if (x + z) % 2 else "minecraft:polished_deepslate"
                p.set(x, y, z, s_); decked[y].add((x, z))
    for x, y, z, facing, parapet in steps:                  # thin flights: a step, and an upside-down one under it; a solid balustrade on the open side
        p.set(x, y, z, stair("deepslate_brick", facing) if not parapet else "minecraft:deepslate_bricks")
        if parapet: p.set(x, y + 1, z, stair("polished_deepslate", facing))
        below = (x, y - 1, z)
        if below not in headroom or True:
            if state(p, *below) == AIR: p.set(*below, stair("deepslate_brick", OPP[facing], "top"))
    for a, b in ((14, 5), (5, 14)):                         # columns under both decks at the corners of the octagon
        for sx in (-1, 1):
            for sz in (-1, 1):
                for (ca, cb), y0, y1 in (((a, b), 1, M - 1), ((a + (3 if a > b else 2), b + (2 if a > b else 3)), M + 1, G - 1)):
                    x, z = C + ca * sx, C + cb * sz
                    if (x, z) not in decked[M if y0 == 1 else G] or any(not is_air(p, x, y, z) for y in range(y0, y1 + 1)): continue
                    for y in range(y0, y1 + 1): p.set(x, y, z, "minecraft:polished_deepslate" if y == y0 else "minecraft:waxed_exposed_cut_copper" if y == y1 - 1 else "minecraft:chiseled_tuff" if y == y1 else BASALT)
    for x, z in decked[M] | decked[G]:                      # lamps under the decks, over the walkway
        side, u = where(x, z)
        for y, r0 in ((M, 18), (G, 19)):
            if (x, z) in decked[y] and round(octo(x, z)) == r0 and (u in (-7, 0, 7) if side != "corner" else abs(u) < 0.5) and is_air(p, x, y - 1, z):
                p.set(x, y - 1, z, lantern(True) if p.chance(0.75) else chain())
    for x, z in decked[M] | decked[G]:                      # lamps let into the decks: they light the walkway above and the floor below
        side, u = where(x, z)
        for y, r0 in ((M, 17), (M, 21), (G, 20)):
            if (x, z) in decked[y] and round(octo(x, z)) == r0 and (abs(u) in (3, 7) if side != "corner" else abs(u) in (0, 0.5, 3, 3.5)) and (side != "corner" or (x + z) % 2 == 0):
                p.set(x, y, z, bulb(0) if p.chance(0.85) else bulb(2))
    railing(p, M, decked[M])
    railing(p, G, decked[G], skip={(x, z) for x, z in decked[G] if math.hypot(x - C + 14, z - C + 14) < 8})
    return decked


# ---------------------------------------------------------------- the cut corners
def corner(sx, sz, a, b): return C + sx * a, C + sz * b


def gardens(p):
    for sx in (-1, 1):
        for sz in (-1, 1):
            for a in range(8, 23):
                for b in range(8, 23):
                    if not 32 <= a + b <= 40: continue
                    x, z = corner(sx, sz, a, b)
                    u = (a - b) / 2
                    if abs(u) > 5: continue
                    front = a + b == 32
                    p.set(x, 0, z, "minecraft:polished_deepslate" if front else p.pick("minecraft:moss_block", "minecraft:moss_block", "minecraft:rooted_dirt", "minecraft:mossy_cobblestone"))
                    for y in range(1, 7): p.set(x, y, z, AIR)
                    p.set(x, 7, z, "minecraft:shroomlight" if a + b == 36 and abs(u) in (0, 3) else "minecraft:polished_deepslate")
                    if front and abs(u) > 1: p.set(x, 1, z, "minecraft:polished_tuff")
                    elif not front and abs(u) > 1 or a + b > 36:
                        p.set(x, 1, z, p.pick("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:fern", "minecraft:fern", "minecraft:short_grass", "minecraft:moss_carpet", "minecraft:moss_carpet", AIR))
                    if not front and p.chance(0.3) and state(p, x, 7, z) != "minecraft:shroomlight":      # glow berries from the roof
                        n = p.rng.randint(1, 4)
                        for i in range(n):
                            berries = "true" if p.chance(0.45) else "false"
                            p.set(x, 6 - i, z, f"minecraft:cave_vines_plant[berries={berries}]" if i < n - 1 else f"minecraft:cave_vines[age=25,berries={berries}]")


def offices(p):
    labels = {(-1, -1): ["DIRECTOR", "OF STUDIES", "Dr. Okonkwo", "Out to lunch"], (1, -1): ["SECURITY", "DESK", "Sign in. Badge", "must be visible"],
              (-1, 1): ["FACILITIES", "Ask about the", "ventilation", "(again)"], (1, 1): ["ACCOUNTS", "Grant 7 is", "overspent. Do not", "ask why."]}
    for (sx, sz), text in labels.items():
        for a in range(9, 23):
            for b in range(9, 23):
                if a + b < 32: continue
                x, z = corner(sx, sz, a, b)
                u = (a - b) / 2
                front = a + b <= 33
                if front and abs(u) >= 5.5: continue
                p.set(x, M, z, "minecraft:polished_deepslate" if front else "minecraft:deepslate_tiles" if (a + b) % 2 else "minecraft:polished_tuff")
                for k in range(1, 7):
                    if not front: s_ = AIR
                    elif abs(u) <= 1 and k <= 3: s_ = AIR
                    elif k == 1 or k == 6: s_ = "minecraft:polished_tuff" if k == 1 else "minecraft:chiseled_tuff_bricks"
                    elif abs(u) <= 2: s_ = "minecraft:polished_deepslate"
                    else: s_ = "minecraft:light_blue_stained_glass" if a + b == 32 else AIR
                    p.set(x, M + k, z, s_)
                if a + b == 33 and not (abs(u) <= 1): p.set(x, M + 1, z, "minecraft:polished_tuff")
                p.set(x, M + 7, z, "minecraft:polished_deepslate")
        for i in range(10, 23):                             # lighter walls than the hall outside
            for k in range(1, 7):
                s_ = "minecraft:polished_tuff" if k == 1 else "minecraft:tuff_bricks" if k < 6 else "minecraft:chiseled_tuff_bricks"
                for a, b in ((23, i), (i, 23)):
                    x, z = corner(sx, sz, a, b)
                    if any(is_air(p, x + ax, M + k, z + az) for ax, az in SIDES.values()): p.set(x, M + k, z, s_)
        for b in range(13, 19):                             # shelves along one wall, a workbench of instruments along the other
            x, z = corner(sx, sz, 22, b)
            for k in (1, 2, 3): p.set(x, M + k, z, "minecraft:bookshelf" if p.chance(0.8) else "minecraft:waxed_exposed_cut_copper" if k < 3 else AIR)
            x, z = corner(sx, sz, b, 22)
            p.set(x, M + 1, z, "minecraft:waxed_chiseled_copper" if b % 3 == 0 else stair("polished_deepslate", "south" if sz > 0 else "north", "top"))
            if b % 3 == 1: p.set(x, M + 2, z, "minecraft:tinted_glass" if p.chance(0.6) else DEAD_LAMP)
            elif b % 3 == 0: p.set(x, M + 2, z, "minecraft:daylight_detector[inverted=false,power=0]")
            p.set(x, M + 4, C + sz * (ROOM + 1), "minecraft:sea_lantern" if b % 3 == 1 else "minecraft:waxed_exposed_cut_copper")
        for a, b in ((18, 18), (20, 15), (15, 20)):
            x, z = corner(sx, sz, a, b); p.set(x, M + 6, z, bulb(0))
        x, z = corner(sx, sz, 21, 21)
        if sx == sz: p.container(x, M + 1, z, "supply", BARREL)
        else: p.set(x, M + 1, z, "minecraft:composter[level=3]")
        for b in (16, 17, 18):                              # a desk facing the window, with a chair behind it
            x, z = corner(sx, sz, 19, b); p.set(x, M + 1, z, "minecraft:polished_deepslate")
        x, z = corner(sx, sz, 19, 17); p.set(x, M + 2, z, bulb(3))
        x, z = corner(sx, sz, 20, 17); p.set(x, M + 1, z, stair("dark_oak", "east" if sx > 0 else "west"))
        x, z = corner(sx, sz, 17, 14)                       # the name plate, on the pillar beside the door
        if solid(p, x, M + 3, z + sz): sign(p, x, M + 3, z, "north" if sz > 0 else "south", text, wood="dark_oak")


# ---------------------------------------------------------------- the floor's furniture, signs, the cave-in and the growth
def furnish(p):
    for dx in range(5, 12):                                 # reception, south-east: a counter, screens and a directory behind it
        x = C + dx
        p.set(x, 1, C + 9, "minecraft:waxed_chiseled_copper" if dx % 3 == 2 else "minecraft:polished_tuff"); p.set(x, 2, C + 9, slab_state("polished_deepslate"))
        for y in (1, 2, 3, 4): p.set(x, y, C + 13, "minecraft:waxed_exposed_cut_copper" if dx in (5, 11) or y == 4 else "minecraft:polished_deepslate")
    for z in (10, 11): p.set(C + 11, 1, C + z, "minecraft:polished_tuff"); p.set(C + 11, 2, C + z, slab_state("polished_deepslate"))
    for dx in range(6, 11): p.set(C + dx, 1, C + 10, "minecraft:polished_deepslate")      # the desk behind the counter; what stands on it stands on a full block
    p.set(C + 7, 2, C + 10, bulb(3)); p.set(C + 9, 2, C + 10, bulb(3)); p.set(C + 6, 2, C + 10, lantern(False))
    for dx in (7, 9): p.set(C + dx, 1, C + 11, stair("dark_oak", "south"))
    p.set(C + 6, 3, C + 13, "minecraft:sea_lantern"); p.set(C + 10, 3, C + 13, "minecraft:sea_lantern")
    sign(p, C + 8, 3, C + 12, "north", ["RECEPTION", "Visitors sign in.", "Badges at all", "times."], wood="dark_oak")
    wings = {"west": ["WEST WING", "Dormitories", "Medical Bay", "Canteen"], "east": ["EAST WING", "Containment", "Specimens", "Hangar"],
             "north": ["NORTH WING", "Server Hall", "Archive", "Security"], "south": ["SOUTH WING", "Greenhouse", "Stores", "Workshops"]}
    for side, text in wings.items():
        ax, az = SIDES[side]
        for u in (-7, 7):
            x, z = C + ax * (ROOM + 1) + (u if az else 0), C + az * (ROOM + 1) + (u if ax else 0)
            p.set(x + ax, 3, z + az, "minecraft:polished_tuff")
            sign(p, x, 3, z, OPP[side], text, wood="dark_oak")
    sign(p, C - 2, 3, C + 5, "south", ["SERVICE CORE", "Staff only.", "Ladder inside.", ""], wood="dark_oak")
    for side, u0 in (("west", 6), ("east", -8), ("north", 6), ("south", -8)):      # benches in the wall recesses, under the wings' signs
        ax, az = SIDES[side]
        for u in range(u0, u0 + 3):
            x, z = C + ax * (ROOM + 1) + (u if az else 0), C + az * (ROOM + 1) + (u if ax else 0)
            p.set(x, 1, z, stair("dark_oak", side))
    for dx, dz in ((9, -9), (9, 9), (-9, 9)):               # lamp frames hung on chains
        x, z = C + dx, C + dz
        for y in range(22, H - 1): p.set(x, y, z, chain())
        for ax in (-1, 0, 1):
            for az in (-1, 0, 1): p.set(x + ax, 21, z + az, "minecraft:waxed_exposed_cut_copper" if not (ax or az) else bulb(0) if ax and az else "minecraft:waxed_copper_grate")
        p.set(x, 20, z, lantern(True))


def cave_in(p):
    """The north-west of the roof is down. Raw rock shows in the hole, lit by the glow berries that came in after it; the panels lie where they fell: a long
    slope from the wall to the emblem, with two roof beams across it and a torn end of the gallery hanging over it."""
    cx, cz = C - 11, C - 11
    def bump(x, z): return math.sin(x * 1.7 + z * 0.6) * 0.5 + math.sin(z * 1.3 - x * 0.8) * 0.5
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            d = math.hypot(x - cx, z - cz) + bump(x, z) * 0.9
            if d > 8: continue
            for y in range(DOME - 2, H):
                if y == H - 1 or not is_air(p, x, y, z):
                    if y >= DOME or d < 6.5 and octo(x, z) > ROOM - 1: p.set(x, y, z, p.pick(*ROCK))
                elif y >= H - 1 - (8 - d) * 0.4: p.set(x, y, z, p.pick(*ROCK))
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            if math.hypot(x - cx, z - cz) > 7.5 or not p.chance(0.3): continue
            y = next((y for y in range(H - 2, G + 4, -1) if is_air(p, x, y, z)), None)
            if not y or not solid(p, x, y + 1, z): continue
            if p.chance(0.35): p.set(x, y, z, p.pick("minecraft:hanging_roots[waterlogged=false]", chain()))
            else:
                n = p.rng.randint(2, 6)
                for i in range(n):
                    if not is_air(p, x, y - i, z): break
                    lit = "true" if i % 2 or p.chance(0.3) else "false"
                    p.set(x, y - i, z, f"minecraft:cave_vines_plant[berries={lit}]" if i < n - 1 else f"minecraft:cave_vines[age=25,berries={lit}]")
    for x in range(1, W - 1):                               # the slope: highest against the garden, trailing off towards the core
        for z in range(1, W - 1):
            ox, oz = x - (C - 11.5), z - (C - 11.5)
            along, across = (ox + oz) * 0.7071, (ox - oz) * 0.7071
            d = math.hypot(along / 7.5, across / 5)
            if d > 1 or octo(x, z) <= COLLAR: continue
            top_ = (1 - d) * 4.6 - along * 0.18 + bump(x, z) * 0.9
            for y in range(1, 1 + max(0, min(6, int(round(top_))))):
                if is_air(p, x, y, z) and state(p, x, y - 1, z) != AIR:
                    p.set(x, y, z, p.pick(*RUBBLE, *ROCK, "minecraft:deepslate_bricks", "minecraft:deepslate_tiles", "minecraft:polished_deepslate", "minecraft:waxed_exposed_cut_copper"))
    for ox, oz, dx, dz, n in ((-14, -9, 1, 0, 7), (-10, -13, 0, 1, 6)):      # two beams that came down whole
        for i in range(n):
            x, z = C + ox + dx * i, C + oz + dz * i
            y = next((y for y in range(1, 8) if is_air(p, x, y, z)), None)
            y = max(1, 4 - i // 2) if y is None or y > 5 - i // 2 else y
            if is_air(p, x, y, z): p.set(x, y, z, BASALT if i % 3 else "minecraft:waxed_exposed_cut_copper")
    for x in range(1, W - 1):                               # crumbs on both decks near the break, and chains off the torn edge
        for z in range(1, W - 1):
            d = math.hypot(x - C + 14, z - C + 14)
            for y in (M, G):
                if d < 9 and is_air(p, x, y + 1, z) and solid(p, x, y, z) and p.chance(0.2):
                    p.set(x, y + 1, z, p.pick(slab_state("cobbled_deepslate"), slab_state("deepslate_tile"), "minecraft:tuff", stair("cobbled_deepslate", p.pick(*SIDES))))
            if 6.2 <= d < 7.4 and state(p, x, G, z) != AIR and is_air(p, x, G - 1, z) and p.chance(0.35):
                for i in range(1, p.rng.randint(2, 4)): p.set(x, G - i, z, chain())


def upper_corners(p):
    """The gallery's cut corners and the roof: a tall lit window between copper mullions in each corner, a lamp either side, and lamps along every step of the
    roof. Seen from the gallery this is the upper half of the picture, so it must not be left dark."""
    for sx in (-1, 1):
        for sz in (-1, 1):
            for a in range(8, 24):
                for b in range(8, 24):
                    x, z = corner(sx, sz, a, b)
                    u = abs(a - b) / 2
                    if u > 5: continue
                    for y in range(G + 1, DOME):
                        k = y - G
                        if state(p, x, y, z) == AIR: continue
                        front = is_air(p, x - sx, y, z) or is_air(p, x, y, z - sz)
                        behind = not front and (state(p, x - sx, y, z).endswith("glass") or state(p, x, y, z - sz).endswith("glass"))
                        if front:
                            if u <= 1.5: s_ = "minecraft:light_blue_stained_glass" if 2 <= k <= 6 else "minecraft:waxed_exposed_cut_copper"
                            elif u <= 2.5: s_ = "minecraft:waxed_exposed_cut_copper" if k in (1, 7) else "minecraft:waxed_cut_copper"
                            elif k == 4 and u in (3.5, 4): s_ = bulb(0)
                            elif k in (3, 5) and u in (3.5, 4): s_ = "minecraft:chiseled_tuff"
                            elif k == 1: s_ = "minecraft:polished_deepslate"
                            else: s_ = "minecraft:tuff_bricks" if k < 7 else "minecraft:chiseled_tuff_bricks"
                            p.set(x, y, z, s_)
                        elif behind: p.set(x, y, z, "minecraft:sea_lantern")
    for y in range(DOME, H):                                # the roof's steps: a copper lip with a lamp every few blocks
        for x in range(1, W - 1):
            for z in range(1, W - 1):
                if octo(x, z) < 7 or is_air(p, x, y, z) or not is_air(p, x, y - 1, z) or not any(is_air(p, x + ax, y, z + az) for ax, az in SIDES.values()): continue
                side, u = where(x, z)
                lit = abs(u) in ((2, 7) if y % 2 else (0, 5)) if side != "corner" else abs(u) in ((0, 0.5, 3, 3.5) if y % 2 else (1.5, 2))
                p.set(x, y, z, bulb(0) if lit else "minecraft:waxed_exposed_cut_copper" if y % 2 else "minecraft:tuff_bricks")


def growth(p):
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            r = octo(x, z)
            for top, low in ((5, 1), (M + 5, M + 1), (G + 6, G + 1)):
                if not ROOM - 1.2 <= r <= ROOM + 1.1 or not p.chance(0.06): continue
                for d, (ax, az) in SIDES.items():
                    if not is_air(p, x, top, z) or not solid(p, x + ax, top, z + az): continue
                    flags = ",".join(f"{q}={'true' if q == d else 'false'}" for q in ("east", "north", "south", "west"))
                    for y in range(top, low, -1):
                        if not is_air(p, x, y, z) or not (y == top or p.chance(0.75)): break
                        p.set(x, y, z, f"minecraft:vine[{flags},up=false]")
                    break
    spots = [(x, y, z) for x in range(2, W - 2) for y in range(3, H - 2) for z in range(2, W - 2) if is_air(p, x, y, z) and octo(x, z) > 15
             and solid(p, x, y + 1, z) and sum(solid(p, x + ax, y, z + az) for ax, az in SIDES.values()) >= 2]
    for pos in p.rng.sample(spots, min(16, len(spots))): p.set(*pos, "minecraft:cobweb")


def concourse():
    p = Piece("cx_concourse", W, H, W, 1001)
    shell(p)
    spindle(p)
    gardens(p)
    offices(p)
    panels(p)
    portals(p)
    decks(p)
    upper_corners(p)
    furnish(p)
    cave_in(p)
    growth(p)
    drop_lone_posts(p)
    return p


VIEWS = {
    "hero": ((C + 0.5, 2.7, C + 21.5), (C + 0.5, 9.5, C), 85), "gallery": ((C + 19.5, G + 2.7, C + 9.5), (C - 6, 6, C - 5), 80),
    "portal": ((C + 4.5, 2.7, C + 9), (C + 23, 4, C + 0.5), 75), "corner": ((C + 6.5, M + 2.7, C - 5.5), (C + 19, M + 1.5, C - 18), 75),
    "stairs": ((C + 8, 2.7, C - 3), (C + 7, 6.5, C - 18), 85), "cavein": ((C + 5, M + 2.7, C + 12.5), (C - 12, G, C - 12), 85),
    "roof_west": ((C + 11.5, G + 7.7, C + 3), (C - 14, 13, C - 8), 88), "roof_east": ((C + 5.5, G + 8.2, C - 5.5), (C + 14, 15, C + 14), 88),
    "fall": ((C - 6.5, 5.7, C + 9.5), (C - 12, 13, C - 12), 92), "fall_deck": ((C - 17.5, G + 2.7, C + 6.5), (C - 10, G - 2, C - 14), 90),
    "office": ((C + 17.2, M + 2.7, C + 17.2), (C + 22, M + 1.5, C + 21), 85), "top": ((C - 4, G + 5.7, C + 19), (C + 4, 6, C - 6), 88),
}


def main(argv):
    out = argv[0] if argv else "L:/claude-cobbleraids-work/tmp/lab_peek"
    p = concourse()
    for f in K.peek(p, out, "new_hub", [(n, *VIEWS[n], "day") for n in (argv[1:] or VIEWS)], size=(1700, 850)): print("wrote", f)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--peek") + 1:] if "--peek" in sys.argv else [])
