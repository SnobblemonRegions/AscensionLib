"""The Tidelight (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and people. Run: python tools/expeditions/tidelight.py
Front (the jetty) is z = 0. Local y 0 is the sea bed and y SEA the topmost water: OpenGround.java finds a deep sea whose bed fits. Cells the build leaves alone (-1) are
the world's own water, so nothing hollow below SEA may touch one: faults() checks that. [--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from place import RES, Place, hidden, npc, pol, pool, structure, tables, tall, walk, write_json      # noqa: E402
from shapes import Vox                                                 # noqa: E402

NAME = "tidelight"
SX, SY, SZ = 112, 100, 112
SEA = 24                                                               # OpenGround.DEPTH is one more
F = 1                                                                  # the hall's floor
G = SEA + 4                                                            # the square, the tower's ground floor and the house
TOP = G + 44                                                           # the lamp room's floor
LX, LZ = 56, 78                                                        # the tower
DX, DZ, DR, DH = 56, 32, 26, 18                                        # the hall's middle, how wide and how high its dome is
BEAM = 7                                                               # how high the light runs through the hall (TideVenue.BEAM)
PITCH = 10                                                             # how far the stairs rise in one turn
DOWN, UP = 310, 310                                                    # where the lower and the upper stair begin, in degrees; the door is at 270
MIRRORS = {"coral": (-18, 9), "amber": (18, 9), "kelp": (-17, -3), "tide": (17, -3)}      # from the hall's middle, as in TideVenue
SHELL = -14                                                            # the giant shell, from the hall's middle
PINK, PALE = 9, 10                                                     # the light levels that mark the shut shell's lid (TideVenue)
START = (56, SEA + 2, 40)
RED = ["red_concrete", "red_concrete", "red_terracotta"]
WHITE = ["white_concrete", "white_concrete", "calcite", "smooth_quartz"]
GOLD = ["gold_block", "raw_gold_block", "gold_block"]
CU = ["waxed_oxidized_cut_copper", "waxed_weathered_cut_copper", "waxed_oxidized_cut_copper", "waxed_weathered_cut_copper"]
PRI = ["prismarine_bricks", "prismarine_bricks", "prismarine", "dark_prismarine"]
DARK = ["dark_prismarine", "dark_prismarine", "prismarine_bricks"]
ROCK = ["stone", "andesite", "cobblestone", "stone", "mossy_cobblestone"]
DECK = "spruce_planks"
PEARL = "pearlescent_froglight[axis=y]"
LAMP, BUTTON = "quartz_bricks", "chiseled_quartz_block"                # the lamp's glass while it is out: nothing else near it may use these (TideVenue)
WATER = "water[level=0]"
LANTERN = "lantern[hanging=false,waterlogged=false]"
CORALS = ["tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block"]
at = None


def post(v, x, z, y0, y1, name):
    for y in range(int(y0), int(y1) + 1):
        v.one(x, y, z, name)


def bed_and_rock(v):
    edge = np.minimum(np.minimum(v.X, SX - 1 - v.X), np.minimum(v.Z, SZ - 1 - v.Z))
    ours = edge >= 2 + v.noise(9, 1)[:, 0:1, :] * 7                    # the rim is left to the sea bed as it is
    mound = v.noise(13, 2, 3)[:, 0:1, :] * 3.4 * np.clip((edge - 6) / 10, 0, 1)
    v.paint(ours & (v.Y <= mound), ["sand", "gravel", "sand", "sand"], 7, 0.5, 1)
    d = v.rad(LX, LZ) + (v.noise(6, 2, 3) - 0.5) * 8
    rock = (d <= np.interp(v.Y, [0, 8, 18, SEA, SEA + 3, SEA + 4], [28, 25, 21.5, 19, 16.5, 14])) & (v.Y <= SEA + 4)
    v.paint(rock, ROCK, 5, 0.5, 2)
    v.put(v.top(rock) & (v.Y >= SEA + 2) & (v.noise(5, 3) > 0.45), "grass_block[snowy=false]")
    return ours


def dome(v):
    """The drowned hall: a flat dome of glass and copper on a round floor."""
    dr, da = v.rad(DX, DZ), v.ang(DX, DZ)
    v.paint(v.cyl(DX, DZ, DR + 2, 0, F), DARK, 5, 0.4, 20)
    s = np.hypot(dr, (v.Y - F) * DR / DH)
    inside = (s <= DR - 1) & (v.Y > F)
    shell = (v.grow(inside) | (s <= DR + 0.5) & (v.Y > F)) & ~inside & (v.Y > F)
    v.put(shell, "light_blue_stained_glass")
    v.put(shell & (v.noise(6, 21) > 0.7), "cyan_stained_glass")
    rib = (s > DR - 1.3) & (s <= DR + 1.5) & (v.Y > F) & (abs((da + 11.25) % 22.5 - 11.25) * np.radians(1) * np.maximum(dr, 2) <= 0.8)
    v.put(inside, "air")
    v.paint(rib, CU, 4, 0.4, 21)
    for h in (F + 7, F + 13):
        v.paint((s > DR - 1.3) & (s <= DR + 1.5) & (v.Y == h), CU, 4, 0.4, 22)
    v.put(rib & np.isin(v.Y, (F + 3, F + 7, F + 11, F + 13)), "sea_lantern")        # seen from inside, and through the water from afar
    v.paint(v.ring(DX, DZ, DR - 0.6, DR + 1.6, F, F + 1) & (v.Y > F), GOLD + PRI, 4, 0.5, 23)
    v.paint(v.cyl(DX, DZ, 3.2, F + DH - 1, F + DH + 1) & ~inside, GOLD, 3, 0.4, 24)
    # ---- the floor: a great Dive Ball, and a ring of water at its rim with a bridge to the way in
    v.paint(v.cyl(DX, DZ, DR - 0.6, F, F), PRI, 5, 0.4, 25)
    v.pokeball_disc(DX, DZ + 1, 12, F, ["light_blue_concrete", "cyan_concrete"], ["blue_concrete", "lapis_block", "blue_concrete"], ["black_concrete"], [PEARL], GOLD)
    v.put(v.ring(DX, DZ, 21.2, 23.6, F, F) & ~((abs(v.X - DX) <= 7) & (v.Z > DZ)), WATER)
    return inside


def tunnel(v):
    """The way from the tower's foot into the hall, and the shaft the stair and the light come down."""
    x, y = abs(v.X - LX), v.Y
    span = (v.Z >= DZ + 20) & (v.Z <= LZ)
    hollow = span & (y > F) & (y <= F + 9) & ((x <= 4) & (y <= F + 6) | (np.hypot(x, y - F - 5) <= 4.4))
    wall = v.grow(v.grow(hollow)) & ~hollow & (v.Y > F) & ~(v.a == v.b("air"))
    v.paint(wall, PRI, 4, 0.4, 45)
    v.put(hollow, "air")
    v.paint(v.ring(LX, LZ, 5.6, 7.2, 0, G - 1) & ~hollow, ["polished_andesite", "stone_bricks", "polished_andesite", "mossy_stone_bricks"], 4, 0.5, 46)
    v.put(v.cyl(LX, LZ, 5.6, F + 1, G + 2), "air")
    v.paint((v.cyl(LX, LZ, 5.6, F, F) | span & (x <= 4) & (y == F)) & (v.Z > DZ + 23), DARK, 4, 0.4, 47)
    v.put((x <= 0.5) & (y == F) & (v.Z > DZ + 15) & (v.Z < LZ), "sea_lantern")     # the light's way, on the floor too


def spiral(v, begin, y0, y1, out):
    """A winding stair of slabs, half a block at a time, from the floor block y0 to the floor block y1. out: how far it reaches at each height."""
    r, a = v.rad(LX, LZ), v.ang(LX, LZ)
    ring = np.argwhere((r[:, 0, :] > 1.6) & (r[:, 0, :] <= 9.5))
    for x, z in ring:
        turn = (a[x, 0, z] - begin) % 360
        while (rise := turn / 360 * PITCH) < y1 - y0 + 0.25:
            top = y0 + 1 + max(0.5, round(rise * 2) / 2)               # how high the feet stand
            y = int(np.ceil(top)) - 1
            if r[x, 0, z] <= out(y) and top <= y1 + 1:
                v.one(x, y, z, f"spruce_slab[type={'top' if top == int(top) else 'bottom'},waterlogged=false]")
            turn += 360


def opening(begin, y0, y1):
    """The degrees over which the floor at y1 has to be open for the heads of those who come up."""
    end = begin + (y1 - y0) / PITCH * 360
    return end - 4.4 / PITCH * 360, end


def tower(v):
    r, a = v.rad(LX, LZ), v.ang(LX, LZ)
    wide = lambda y: np.interp(y, [G, G + 6, TOP], [10.2, 8.8, 6.6])
    body = (r <= wide(v.Y)) & (v.Y >= G) & (v.Y <= TOP - 1)
    ribbon = ((a / 360 + (v.Y - G) / 20) % 1) < 0.5
    v.paint(body & ribbon, RED, 4, 0.5, 5)
    v.paint(body & ~ribbon, WHITE, 4, 0.5, 6)
    v.paint(body & (v.Y <= G + 5) & (v.noise(3, 7) + (G + 5 - v.Y) * 0.12 > 0.72), ["mossy_cobblestone", "stone_bricks", "mossy_stone_bricks"], 3, 0.5, 7)
    room = (r <= wide(v.Y) - 1.7) & (v.Y > G) & (v.Y < TOP)
    v.put(room, "air")
    v.paint(v.cyl(LX, LZ, 9.4, G, G) & (r > 1.6), ["polished_andesite", "stone_bricks", "polished_andesite"], 3, 0.4, 8)
    lo, hi = opening(DOWN, F, G)
    v.put((r > 1.6) & (r <= 5.6) & (v.Y == G) & ((a - lo) % 360 <= hi - lo), "air")
    spiral(v, DOWN, F, G, lambda y: 5.6)
    spiral(v, UP, G, TOP, lambda y: wide(y) - 1.7)
    for i, y in enumerate(range(G + 6, TOP - 5, 6)):                   # windows climb with the stair
        q = (UP + (y - 3 - G) / PITCH * 360 - a + 180) % 360 - 180
        v.put(body & (abs(np.radians(q) * r) <= 1.2) & (v.Y >= y) & (v.Y <= y + 2) & (r > wide(v.Y) - 2.6), "yellow_stained_glass")
    v.put(v.box(LX - 1, G + 1, LZ - 11, LX + 1, G + 3, LZ - 6), "air")
    v.put(v.box(LX - 2, G + 1, LZ - 11, LX + 2, G + 4, LZ - 10) & (v.a == v.b("air")) & ~v.box(LX - 1, G + 1, LZ - 11, LX + 1, G + 3, LZ - 10), "stone_bricks")
    # ---- the lamp room
    v.paint(v.cyl(LX, LZ, 10.4, TOP - 1, TOP) & ~room, ["polished_andesite", "stone_bricks", "polished_andesite"], 3, 0.4, 9)
    v.paint(v.ring(LX, LZ, 6.6, 8.6, TOP - 3, TOP - 2) & ~room, ["polished_andesite", "stone_bricks"], 3, 0.4, 9)
    lo, hi = opening(UP, G, TOP)
    v.put((r > 1.6) & (r <= wide(TOP) - 1.7) & (v.Y == TOP) & ((a - lo) % 360 <= hi - lo), "air")
    spiral(v, UP, G, TOP, lambda y: wide(y) - 1.7)
    v.put(v.cyl(LX, LZ, 13, TOP + 1, TOP + 13), "air")
    v.put(v.ring(LX, LZ, 9.5, 10.4, TOP + 1, TOP + 1), "iron_bars")
    for k in range(8):
        x, z = pol(LX, LZ, 8.0, 22.5 + 45 * k)
        v.paint(v.box(round(x), TOP + 1, round(z), round(x), TOP + 13, round(z)), CU, 3, 0.4, 10)
    v.put(v.ring(LX, LZ, 7.5, 8.3, TOP + 1, TOP + 2) & (v.a == v.b("air")) & (abs(v.X - LX) > 1.5) & (abs(v.Z - LZ) > 1.5), "light_blue_stained_glass")
    v.paint(v.cyl(LX, LZ, 1.6, TOP + 1, TOP + 3), GOLD, 3, 0.4, 11)
    v.pokeball((LX, TOP + 8, LZ), 5.2, ["red_concrete"], [LAMP], ["black_concrete"], [BUTTON], axis=(0, 0, -1))
    v.put(v.cyl(LX, LZ, 1.5, TOP + 12, TOP + 13), LAMP)
    cap = np.hypot(r, (v.Y - TOP - 13) * 1.15)
    v.paint((cap <= 10.2) & (cap > 8.4) & (v.Y >= TOP + 14), CU, 4, 0.45, 12)
    v.paint(v.ring(LX, LZ, 0, 10.6, TOP + 14, TOP + 14) & ((r > 7.6) | (r <= 2)), GOLD, 4, 0.4, 13)
    v.paint(v.ell((LX, TOP + 22, LZ), 1.5), GOLD, 3, 0.4, 14)
    post(v, LX, LZ, TOP + 24, TOP + 27, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    # ---- the glass pipe the light falls through
    pipe = (r <= 1.6) & (v.Y >= F + 9) & (v.Y <= TOP)
    v.put(pipe & (r > 0.5), "white_stained_glass")
    v.put(pipe & (r <= 0.5), "air")
    v.paint(v.cyl(LX, LZ, 1.2, F + 1, F + 3), GOLD, 3, 0.4, 15)


def ashore(v):
    """The square before the tower, the keeper's house, the jetty and the boat."""
    near = v.rad(LX, LZ) <= 27
    v.paint(v.box(34, SEA - 14, 62, 63, G - 1, 70) & near & (v.X + v.Z > 99), ROCK, 4, 0.5, 15)
    square = v.box(34, G, 62, 63, G, 70)
    v.paint(square, ["polished_andesite", "stone_bricks", "andesite", "stone_bricks"], 3, 0.6, 16)
    v.put(v.box(34, G + 1, 62, 63, G + 7, 70), "air")
    for x in range(34, 64):                                            # a low wall to the sea, open at the steps
        for z in (62,):
            if abs(x - LX) > 3:
                v.one(x, G + 1, z, "stone_brick_wall[east=low,north=none,south=none,up=false,waterlogged=false,west=low]" if x % 6 else "chiseled_stone_bricks")
                if x % 6 == 0:
                    v.one(x, G + 2, z, LANTERN)
    # ---- the house
    hx, hz = 39, 75
    v.paint(v.box(hx - 6, SEA - 12, hz - 5, hx + 5, G, hz + 6) & near, ROCK, 4, 0.5, 17)
    v.paint(v.box(hx - 5, G + 1, hz - 4, hx + 4, G + 6, hz + 5), ["white_concrete", "calcite", "white_concrete"], 4, 0.5, 18)
    v.put(v.box(hx - 4, G + 1, hz - 3, hx + 3, G + 6, hz + 4), "air")
    v.put(v.box(hx - 4, G, hz - 4, hx + 3, G, hz + 4), DECK)
    for x in (hx - 3, hx + 2):
        v.put(v.box(x, G + 2, hz - 4, x + 1, G + 3, hz - 4) | v.box(x, G + 2, hz + 5, x + 1, G + 3, hz + 5), "yellow_stained_glass")
    v.put(v.box(hx - 1, G + 1, hz - 4, hx, G + 2, hz - 4), "air")
    for i in range(6):
        v.paint(v.box(hx - 6, G + 6 + i, hz - 5 + i, hx + 5, G + 6 + i, hz + 6 - i), RED, 4, 0.4, 19)
    v.put(v.box(hx - 4, G + 6, hz - 3, hx + 3, G + 6, hz + 4), "air")
    v.put(v.box(hx + 1, G + 1, hz + 3, hx + 3, G + 1, hz + 4), "white_wool")          # the wreckers sleep in the keeper's bed
    v.put(v.box(hx + 3, G + 1, hz + 3, hx + 3, G + 1, hz + 4), "red_wool")
    v.put(v.box(hx - 4, G + 1, hz + 4, hx - 3, G + 2, hz + 4), "bookshelf")
    v.one(hx - 1, G + 6, hz + 1, "lantern[hanging=true,waterlogged=false]")
    v.one(hx, G + 1, hz + 4, "blast_furnace[facing=north,lit=false]")
    at.thing(hx - 4, G + 1, hz - 2, "supply", "barrel[facing=up,open=false]")
    # ---- the jetty, with steps up to the square; its piles stand on whatever is below
    deck = v.box(LX - 2, SEA + 1, 38, LX + 2, SEA + 1, 60) | v.box(LX - 7, SEA + 1, 37, LX + 7, SEA + 1, 42)
    v.put((v.box(LX - 3, SEA + 2, 37, LX + 3, SEA + 7, 58) | v.box(LX - 8, SEA + 2, 37, LX + 8, SEA + 7, 42)), "air")
    v.put(deck, DECK)
    for i, z in enumerate((59, 60, 61)):
        v.put(v.box(LX - 2, SEA + 1, z, LX + 2, SEA + 1 + i, z), "stone_bricks")
        v.put(v.box(LX - 2, SEA + 2 + i, z, LX + 2, SEA + 2 + i, z), "stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]")
        v.put(v.box(LX - 2, SEA + 3 + i, z, LX + 2, SEA + 8, z), "air")
    for x, z in [(LX + s * 3, z) for s in (-1, 1) for z in range(46, 60, 6)] + [(LX + s * 8, z) for s in (-1, 1) for z in (37, 42)]:
        y = SEA + 2
        post(v, x, z, SEA - 3, y, "stripped_spruce_log[axis=y]")
        for y in range(SEA - 4, 0, -1):
            if v.a[x, y, z] >= 0:
                break
            v.one(x, y, z, "stripped_spruce_log[axis=y]")
        v.one(x, SEA + 3, z, LANTERN)
    v.put(v.box(LX - 1, SEA - 2, 37, LX + 1, SEA, 37), DECK)
    for y in range(SEA - 2, SEA + 2):                                  # out of the water at the jetty's head
        for x in (LX - 1, LX, LX + 1):
            v.one(x, y, 36, f"ladder[facing=north,waterlogged={'true' if y <= SEA else 'false'}]")
    # ---- the wreckers' boat, moored at the jetty's head
    bx, bz = LX + 14, 40
    q = ((v.X - bx) / 3.4) ** 2 + ((v.Z - bz) / 8.5) ** 2
    hull = (q <= np.clip(0.4 + (v.Y - SEA + 2) * 0.2, 0, 1)) & (v.Y >= SEA - 2) & (v.Y <= SEA + 2)
    v.put(hull, "dark_oak_planks")
    v.put((q <= 0.58) & (v.Y >= SEA + 2) & (v.Y <= SEA + 5), "air")
    v.put(v.box(LX + 8, SEA + 1, 40, bx - 3, SEA + 1, 40), DECK)
    v.put(v.box(bx - 5, SEA + 2, 39, bx - 2, SEA + 4, 41), "air")
    post(v, bx, bz, SEA + 2, SEA + 16, "stripped_spruce_log[axis=y]")
    sail = (v.X == bx) & (v.Y >= SEA + 5) & (v.Y <= SEA + 15) & (v.Z > bz) & (v.Z - bz <= (SEA + 16 - v.Y) * 0.75)
    v.put(sail, "black_wool")                                          # the wreckers' colour: the sails below are the same
    v.put(sail & (abs(v.Y - SEA - 9) < 1), "gray_wool")
    at.thing(bx, SEA + 2, bz - 5, "supply", "barrel[facing=up,open=false]")


def shell(v):
    """The giant shell at the end of the hall. It is really open, with the pearl shining in it; the mod shuts it for whoever has not woken the pearl."""
    sx, sz = DX, DZ + SHELL
    for i in range(2):
        v.paint(v.cyl(sx, sz, 7.6 - i * 1.6, F + 1 + i, F + 1 + i), PRI if i else ["smooth_quartz", "calcite"], 4, 0.4, 26 + i)
    v.put(v.box(sx - 1, F + 1, sz + 7, sx + 1, F + 1, sz + 7), "quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    v.put(v.box(sx - 1, F + 2, sz + 6, sx + 1, F + 2, sz + 6), "quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    fan = np.hypot((v.X - sx) / 1.1, v.Y - F - 4)
    flute = np.floor((np.degrees(np.arctan2(v.X - sx, v.Y - F - 1)) + 4.5) / 9) % 2 == 0
    curve = sz - 3.6 + ((v.Y - F - 4) / 6) ** 2 * 1.2
    up = (fan <= 8.2 + flute * 0.8) & (v.Y >= F + 3) & (abs(v.Z - curve) <= 1.1) & (v.a == v.b("air"))
    v.paint(up & flute, ["pink_concrete", "pink_terracotta", "pink_wool"], 4, 0.4, 30)
    v.paint(up & ~flute, ["white_concrete", "calcite", "smooth_quartz"], 4, 0.4, 31)
    v.paint(v.ell((sx, F + 6.4, sz), 3.3), [PEARL], 2.5, 0.5, 34)
    v.paint(v.ell((sx, F + 3, sz), (4.6, 1.2, 3.8)) & (v.Y == F + 3), ["white_concrete", "calcite"], 3, 0.5, 35)
    at.thing(sx, F + 3, sz + 4, "vault", "chest[facing=south,type=single,waterlogged=false]")
    s = np.sqrt(((v.X - sx) / 7.4) ** 2 + ((v.Y - F - 3) / 7.6) ** 2 + ((v.Z - sz + 1) / 6.9) ** 2)
    lid = (s <= 1) & (s > 0.82) & (v.Z >= sz - 2) & (v.Y >= F + 2) & (v.a == v.b("air"))
    v.put(lid & flute, f"light[level={PINK},waterlogged=false]")
    v.put(lid & ~flute, f"light[level={PALE},waterlogged=false]")
    at.thing(sx, F + 1, DZ - 24, "secret_shell", "chest[facing=south,type=single,waterlogged=false]")


def hall(v):
    """What stands in the hall: the four mirrors' stands, the rules, drowned pillars."""
    colour = {"coral": "pink_concrete", "amber": "yellow_concrete", "kelp": "lime_concrete", "tide": "light_blue_concrete"}
    glow = {"coral": PEARL, "amber": "ochre_froglight[axis=y]", "kelp": "verdant_froglight[axis=y]", "tide": "sea_lantern"}
    for k, angle in enumerate((0, 180, 45, 135, 225, 315)):
        x, z = pol(DX, DZ, 22.3, angle)
        x, z, h = round(x), round(z), [7, 9, 6, 9, 9, 5][k]
        v.paint(v.cyl(x, z, 1.5, F + 1, F + h) & (v.a == v.b("air")), ["quartz_pillar[axis=y]", "smooth_quartz", "calcite"], 3, 0.3, 40 + k)
        v.paint(v.cyl(x, z, 2.3, F, F), PRI, 3, 0.3, 41)
        v.put(v.cyl(x, z, 2.3, F + 1, F + 1) & (v.a == v.b("air")), "smooth_quartz")
        if h > 7:                                                      # the others are broken off
            v.paint(v.cyl(x, z, 2.3, F + h, F + h) & ((v.a == v.b("air")) | (v.rad(x, z) <= 1.5)), GOLD, 3, 0.4, 42)
            v.put(v.cyl(x, z, 1.2, F + h + 1, F + h + 1) & (v.a == v.b("air")), PEARL)
    for name, (dx, dz) in MIRRORS.items():
        x, z = DX + dx, DZ + dz
        inward = -1 if dx > 0 else 1
        v.paint(v.cyl(x, z, 3.3, F, F), GOLD, 3, 0.4, 33)
        v.put(v.cyl(x, z, 2.4, F, F), colour[name])
        v.put(v.cyl(x, z, 1.5, F + 1, F + 1), colour[name])
        v.put(v.cyl(x, z, 0.5, F + 2, F + 3), "waxed_copper_block")
        v.one(x, F + 1, z, glow[name])
        at.console(x + inward * 3, F + 1, z, f"mirror_{name}", "east" if inward > 0 else "west", [name.upper(), "MIRROR", "", "Right-click"])
    at.console(DX + 5, F + 1, DZ + 21, "rules", "south", ["THE MIRRORS", "Keeper's notes", "", "Right-click"])
    for y in range(BEAM + 3, F + DH):                                  # the chain a great prism hangs from, which only the mod draws
        if v.get(DX, y, DZ + 20) != "air":
            break
        v.one(DX, y, DZ + 20, "chain[axis=y,waterlogged=false]")


def secrets(v):
    # ---- a cave in the back of the rock, in from the water
    cx, cz = LX + 4, LZ + 13
    room = v.ell((cx, SEA + 1, cz), (4.4, 3.4, 3.6)) & (v.Z <= LZ + 16)
    way = v.box(cx - 1, SEA - 1, cz, cx + 1, SEA + 2, SZ - 2) & (v.rad(LX, LZ) <= 26)
    v.paint(v.grow(v.grow(room)) & ~room & (v.Y <= SEA + 5) & (v.rad(LX, LZ) <= 21), ROCK, 4, 0.5, 60)
    v.put((room | way & (v.a >= 0)) & (v.Y <= SEA), WATER)
    v.put((room | way & (v.a >= 0)) & (v.Y > SEA), "air")
    v.put(room & (v.Z <= cz - 1) & (v.Y <= SEA), "stone")
    v.put(v.box(cx - 5, SEA - 4, cz - 4, cx + 5, SEA - 3, cz + 6) & (v.a == v.b(WATER)), "stone")
    v.one(cx, SEA + 1, cz - 2, "air")
    at.thing(cx, SEA + 1, cz - 2, "secret_cave", "chest[facing=south,type=single,waterlogged=false]")
    v.one(cx - 2, SEA + 1, cz - 2, LANTERN)
    # ---- the wreck: a hull on its keel, with air caught in its cabin; the way in is the gash in its side and up through the floor
    wx, wz = 95, 84
    wide = 5.2 * np.sqrt(np.clip(1 - ((v.Z - wz) / 14.5) ** 2, 0, 1))
    side = abs(v.X - wx - np.sin(v.Z * 0.1) * 0.6)
    hull = (side <= wide * np.clip(0.45 + v.Y * 0.11, 0, 1)) & (v.Y <= 9) & (v.Y >= 0)
    skin = v.skin(hull) & (v.Y <= 9)
    gone = (v.noise(3.4, 61) > 0.72) & (v.Y >= 4)
    v.put(hull, WATER)
    v.put(skin & ~gone & ~((v.Y == 9) & (side < wide - 1.3)), "dark_oak_planks")
    v.put(skin & ~gone & (v.noise(2.4, 62) > 0.66), "mossy_cobblestone")
    cabin = v.box(wx - 2, 5, wz + 2, wx + 2, 7, wz + 7)
    v.put(v.grow(cabin) & ~cabin | v.box(wx - 3, 4, wz + 1, wx + 3, 8, wz + 8) & ~cabin, "dark_oak_planks")
    v.put(cabin, "air")
    v.put(v.box(wx - 1, 4, wz + 2, wx, 4, wz + 3), WATER)
    v.put(v.box(wx - 3, 1, wz - 3, wx + 3, 3, wz + 4) & (side <= wide), WATER)
    v.put(v.box(wx - 9, 1, wz - 2, wx - 2, 3, wz + 1) & (v.a >= 0), WATER)
    at.thing(wx + 1, 5, wz + 6, "secret_wreck", "chest[facing=north,type=single,waterlogged=false]")
    v.one(wx - 2, 5, wz + 7, LANTERN)
    v.one(wx - 3, 0, wz, "sea_lantern")
    for y in range(9, 16):                                             # the stump of its mast
        v.one(wx, y, wz - 4, "stripped_dark_oak_log[axis=y]")


def garden(v, ours):
    """Coral and sea lanterns on the bed round the hall. The kelp there is the sea's own."""
    solid = v.a >= 0
    top = v.top(solid & (v.Y <= 5)) & (v.Y <= 4) & ours & (v.rad(DX, DZ) > DR + 5) & (v.rad(LX, LZ) > 31) & ~((abs(v.X - 95) < 9) & (abs(v.Z - 84) < 17)) & ~v.sh(solid, dy=-1)
    r = np.random.default_rng(5)
    face = (v.a >= 0) & (v.rad(LX, LZ) > 17) & (v.rad(LX, LZ) < 32) & (v.Y >= 3) & (v.Y <= SEA - 4) & (v.Z > LZ - 12) & v.sh(v.a < 0, dy=-1)
    for x, y, z in r.permutation(np.argwhere(face))[:22]:              # glowing patches on the rock's ledges
        v.one(x, y, z, "sea_lantern")
    placed = []
    for x, y, z in r.permutation(np.argwhere(top)):
        if len(placed) >= 46 or any(np.hypot(x - a, z - b) < 6 for a, b in placed):
            continue
        q = r.uniform(1.1, 3.0)
        v.put(v.ell((x, y + q * 0.6, z), (q, q * r.uniform(0.7, 1.4), q)) & (v.a < 0) & (v.noise(2, 50) > 0.25), CORALS[len(placed) % 5])
        if len(placed) % 4 == 0:
            v.one(x, y + 1, z, "sea_lantern")
        placed.append((x, z))
    print(len(placed), "corals")


def people(v):
    at.console(LX - 4, SEA + 2, 41, "folk_cora", "north", ["KEEPER", "Cora", "", "Right-click"])
    at.trainer(LX - 6, SEA + 2, 41, 7)
    at.console(LX + 4, SEA + 2, 41, "briefing", "north", ["THE", "TIDELIGHT", "", "Right-click"])
    at.console(LX - 6, G + 1, 65, "briefing", "north", ["THE", "TIDELIGHT", "", "Right-click"])
    at.trainer(LX, SEA + 2, 53, 1)
    at.trainer(LX, G + 1, 65, 2)                                       # Gannet
    at.trainer(43, G + 1, 65, 5)
    at.trainer(39, G + 1, 74, 4)                                       # Hollis
    at.trainer(52, G + 1, LZ - 6, 1)
    at.trainer(LX, TOP + 1, LZ - 9, 6)                                 # Dredge
    at.console(LX, TOP + 1, LZ - 6, "lamp", "north", ["THE GREAT", "LAMP", "", "Right-click"])
    at.trainer(LX - 2, F + 1, 64, 1)
    at.trainer(DX - 7, F + 1, DZ + 6, 5)
    at.trainer(DX + 7, F + 1, DZ - 4, 5)
    at.trainer(DX, F + 1, DZ + 3, 3)                                   # Captain Morwen
    for x, y, z in ((LX + 6, G + 1, LZ - 5), (LX - 6, TOP + 1, LZ), (LX + 3, F + 1, 67), (DX + 23, F + 1, DZ + 10)):
        at.thing(x, y, z, "supply", "barrel[facing=up,open=false]")


OPEN = ("air", "light", "spruce_sign")
WET = OPEN + ("water",)


def lights(v):
    seen, _ = walk(tall(v), START, {}, OPEN, ("ladder",), leap=True)
    n = sum(hidden(v, x, y + 3, z, 12) or hidden(v, x, y + 2, z, 12) for x, y, z in sorted(seen) if x % 5 == 1 and z % 5 == 0)
    for q in (6, 14, 20):
        for a in range(0, 360, 30):
            x, z = pol(DX, DZ, q, a + q)
            n += hidden(v, round(x), F + (13 if q < 10 else 10 if q < 18 else 7), round(z), 15)
    for a in range(0, 360, 45):                                        # the tower's stripes and the gallery, at night
        for h in range(G + 4, TOP - 2, 9):
            x, z = pol(LX, LZ, 12, a)
            v.one(x, h, z, "light[level=11,waterlogged=false]")
        x, z = pol(LX, LZ, 6.9, a)
        n += hidden(v, round(x), TOP + 6, round(z), 14)
    print(n, "hidden lights")


def build():
    global at
    v = Vox(SX, SY, SZ, 31)
    at = Place(NAME, v, sign_wood="spruce", sign_color="light_blue", lamp="sea_lantern")
    ours = bed_and_rock(v)
    dome(v)
    tunnel(v)
    ashore(v)
    tower(v)
    shell(v)
    hall(v)
    secrets(v)
    garden(v, ours)
    people(v)
    v.connect("iron_bars")
    lights(v)
    return v


def whole(v):
    w = tall(v)
    return w


def faults(v, seen):
    """What the mod and the players count on."""
    wrong = []
    kinds = [p.partition("[")[0] for p in v.pal]
    airy = np.array([k in ("air", "light", "lantern", "spruce_sign", "chain", "ladder", "chest", "barrel", "iron_bars", "spruce_slab", "stone_brick_stairs", "quartz_stairs") and "waterlogged=true" not in p
                     for k, p in zip(kinds, v.pal)] + [False])[v.a] & (v.Y <= SEA)
    water = np.array([k == "water" for k in kinds] + [False])[v.a]
    sea = (v.a < 0) & (v.Y <= SEA)
    for what, wet in (("the sea", sea), ("our water", water)):
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)):      # water runs sideways and down into what is hollow
            for cell in np.argwhere(airy & v.sh(wet, dx, dy, dz))[:3]:
                wrong.append((f"{what} runs into", tuple(cell.tolist()), v.get(*cell)))
    for edge in (v.a[0], v.a[-1], v.a[:, :, 0], v.a[:, :, -1]):
        if (np.isin(edge, [v.b("air")])).any():
            wrong.append(("air at the rim", None))
    for level, name in ((PINK, "pink"), (PALE, "pale")):
        lid = np.argwhere(v.a == v.b(f"light[level={level},waterlogged=false]"))
        if len(lid) < 40 or abs(lid[:, 0] - DX).max() > 9 or lid[:, 1].max() > 12 or abs(lid[:, 2] - DZ - SHELL).max() > 8:
            wrong.append((f"the lid's {name} half", len(lid)))
    lamp = np.argwhere(np.isin(v.a, [v.b(LAMP), v.b(BUTTON)]))
    if not 150 < len(lamp) < 900 or lamp[:, 1].min() < TOP:
        wrong.append(("the lamp's glass", len(lamp)))
    shut = tall(v)                                                     # with the lid shut nobody gets to the pearl's chest
    for level in (PINK, PALE):
        shut.a[shut.a == shut.b(f"light[level={level},waterlogged=false]")] = shut.b("barrier")
    outside, _ = walk(shut, START, {}, OPEN, ("ladder",))
    chest = at.used["vault"][0]
    if any((chest[0] + a, y, chest[2] + b) in outside for a in (-1, 0, 1) for b in (-1, 0, 1) for y in (chest[1], chest[1] + 1)):
        wrong.append(("a way into the shut shell", chest))
    for name, (dx, dz) in MIRRORS.items():                             # room for the mirror to swing, and a clear line to all the others
        for other, (ox, oz) in list(MIRRORS.items()) + [("light", (0, 20)), ("pearl", (0, SHELL + 8))]:
            for t in np.linspace(0, 1, 60):
                cell = v.get(round(DX + dx + (ox - dx) * t), BEAM, round(DZ + dz + (oz - dz) * t))
                if cell != "air" and not cell.startswith(("light[", "chain")):
                    wrong.append((f"something between {name} and {other}", cell))
                    break
        ball = v.ell((DX + dx, BEAM, DZ + dz), 2.7)
        if not all(v.pal[i] == "air" or v.pal[i].startswith("light[") for i in np.unique(v.a[ball])):
            wrong.append(("no room for a mirror", name))
    return wrong


def swims(v, wanted):
    """The chests a swimmer reaches: as walk(), but free in every direction through water, from the open sea at the jetty's head."""
    from collections import deque
    kinds = [p.partition("[")[0] for p in v.pal]
    wet = np.array([k == "water" for k in kinds] + [True])[v.a] & (v.Y <= SEA)
    free = wet | np.array([k in OPEN for k in kinds] + [False])[v.a] | (v.a < 0)
    start = (LX, SEA, 30)
    seen, todo = {start}, deque([start])
    while todo:
        x, y, z = todo.popleft()
        for a, b, c in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, 1, 0), (0, -1, 0)):
            n = (x + a, y + b, z + c)
            if n in seen or not (0 <= n[0] < SX and 1 <= n[1] < SEA + 5 and 0 <= n[2] < SZ) or not free[n] or not (wet[n] or wet[n[0], n[1] - 1, n[2]] or not free[n[0], n[1] - 1, n[2]]):
                continue
            seen.add(n)
            todo.append(n)
    return [k for k in wanted if not any((c[0] + a, c[1] + b, c[2] + d) in seen for c in at.used[k] for a in (-1, 0, 1) for b in (0, 1) for d in (-1, 0, 1))]


def data():
    tables(NAME, at.used)
    structure(NAME, ["minecraft:deep_ocean", "minecraft:deep_lukewarm_ocean", "minecraft:deep_cold_ocean"], 0, project_start_to_heightmap="OCEAN_FLOOR_WG", terrain_adaptation="beard_box", max_distance_from_center=116)
    write_json(RES / "worldgen/structure_set/ocean_expeditions.json", {"structures": [{"structure": f"ascensionlib:{NAME}", "weight": 1}],
               "placement": {"type": "minecraft:random_spread", "spacing": 80, "separation": 32, "salt": 1207718}})
    write_json(RES / "npcs/tide_grunt.json", npc([f"Wrecker {n}" for n in ("Tar", "Kip", "Moll", "Grit", "Bosun", "Eel")], 3, pool(2, 3, [
        ("sharpedo", 8), ("crawdaunt", 8), ("tentacruel", 8), ("qwilfish", 6), ("barraskewda", 6), ("toxapex", 4), ("drednaw", 6), ("malamar", 5)])))
    for who, team in (("gannet", (("pelipper", 10), ("cramorant", 8), ("swanna", 8), ("floatzel", 8), ("mantine", 5))),
                      ("hollis", (("kingler", 10), ("octillery", 8), ("clawitzer", 8), ("golisopod", 5), ("cloyster", 8))),
                      ("dredge", (("dhelmise", 10), ("lanturn", 8), ("jellicent", 8), ("huntail", 8), ("dragalge", 6)))):
        write_json(RES / f"npcs/tide_{who}.json", npc([f"Mate {who.title()}"], 4, pool(3, 4, list(team))))
    write_json(RES / "npcs/tide_head.json", npc(["Captain Morwen"], 5, {"type": "simple", "pokemon": [
        "sharpedo level=58", "walrein level=58", "starmie level=60", "dhelmise level=60", "gorebyss level=60", "kingdra level=62"]}))
    folk = npc(["Lighthouse Keeper"], 1, {"type": "simple", "pokemon": ["wingull level=5"]})
    folk["battleConfiguration"]["canChallenge"] = False
    write_json(RES / "npcs/tide_folk.json", folk)
    write_json(RES / f"spawn_pool_world/{NAME}.json", {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
        {"id": f"ascensionlib-{NAME}-{mon}", "pokemon": mon, "type": "pokemon", "spawnablePositionType": where, "bucket": bucket, "level": levels, "weight": weight,
         "condition": {"structures": [f"ascensionlib:{NAME}"]}}
        for mon, where, bucket, levels, weight in (("wingull", "grounded", "common", "12-28", 800.0), ("clamperl", "submerged", "common", "14-28", 800.0), ("finneon", "submerged", "common", "12-28", 700.0),
                                                   ("chinchou", "submerged", "common", "12-26", 700.0), ("spheal", "submerged", "uncommon", "14-28", 300.0), ("lapras", "submerged", "rare", "28-38", 40.0))]})


if __name__ == "__main__":
    v = build()
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith("spruce_sign") else "water" if p.startswith("water") else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    swum = {k: c for k, c in at.used.items() if k in ("secret_wreck", "secret_cave")}
    seen, lost = walk(whole(v), START, {k: c for k, c in at.used.items() if k not in swum}, WET, ("ladder",))
    lost += faults(v, seen) + [("a swimmer cannot reach", k) for k in swims(v, swum)]
    print("cells a player can walk:", len(seen), "| wrong:", len(lost), *(lost[:16] or ["nothing"]), sep="\n  ")
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 0, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(at.used.items())))
