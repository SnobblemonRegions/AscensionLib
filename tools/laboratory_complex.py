"""Generates the Abandoned Complex: the Meridian Resonance Institute's Deep Campus (docs/LABORATORY-DESIGN.md, "The Deep Campus").

Writes, under ascensionlib/src/main/resources/data/ascensionlib/:
  structure/laboratory_complex/*.nbt         the pieces (gzip NBT, Minecraft 1.21.1)
  worldgen/template_pool/laboratory_complex/ jigsaw pools
  worldgen/structure/laboratory_complex.json, worldgen/structure_set/laboratory_complex.json
  tags/worldgen/biome/has_structure/laboratory_complex.json
  spawn_pool_world/laboratory_complex.json   the guards (Cobblemon spawn file)
The containers carry the SAME marker loot tables as the Annex (ascensionlib:laboratory/<kind>), so the existing search rules apply unchanged.

Layout (all underground but the pavilion; every cell set, so no water or lava can come in):
  pavilion (surface ruin) -> shaft -> the CONCOURSE (41x26x41, three levels, a central spindle with the ladder) -> four wings, each:
  spine -> junction (two side rooms) -> a large end room; the spindle's ladder goes on down to the REACTOR hall.
Pure Python, deterministic. Run: python -I tools/laboratory_complex.py [--peek <piece> [<out dir>]]
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)
from lab_kit import *  # noqa: E402,F401,F403
import lab_kit as K  # noqa: E402

CX = NS + ":laboratory_complex"          # the structure's name: never rename (it is written into generated chunks)
PACK = "laboratory_complex"
SHAFT = 24                                # the pavilion's shaft depth (floor of the pavilion is y=SHAFT)
UP, DOWN = NS + ":cx_top", NS + ":cx_down"
RAIL = "minecraft:iron_bars"


def pool_ref(name):
    return NS + ":" + PACK + "/" + name


# ================================================================ the concourse
def concourse():
    p = Piece("cx_concourse", 41, 26, 41, 1001)
    W, H, M, G = 41, 26, 9, 17                    # width, height, mezzanine deck y, gallery deck y
    p.box(0, 0, 0, W - 1, H - 1, W - 1, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)

    # ---- the walls: skirting, the wing's colour stripe, panels with pilasters, bands at the deck levels, light strips, a cornice
    for y in range(1, H - 1):
        for i in range(W):
            for x, z, wing in ((0, i, "west"), (W - 1, i, "east"), (i, 0, "north"), (i, W - 1, "south")):
                pilaster = i % 5 == 0
                if y == 1: state = SKIRT
                elif y == 2: state = concrete(COLORS[wing]) if 4 <= i <= W - 5 else SKIRT
                elif y in (M - 1, M, M + 1, G - 1, G, G + 1): state = "minecraft:gray_concrete"
                elif y == H - 2: state = CORNICE
                elif pilaster: state = "minecraft:polished_deepslate"
                elif i % 5 == 2 and y % 8 in (4, 5, 6) and y not in (M, G): state = "minecraft:sea_lantern"
                elif i % 5 in (1, 3) and y % 8 in (4, 5, 6) and y not in (M, G): state = "minecraft:tinted_glass"
                else: state = "minecraft:white_concrete" if p.chance(0.88) else "minecraft:smooth_quartz"
                p.set(x, y, z, state)

    # ---- the floor: 2x2 tiles, the Poke Ball emblem, a coloured runner to each door
    for x in range(W):
        for z in range(W):
            p.set(x, 0, z, "minecraft:smooth_stone" if ((x // 2) + (z // 2)) % 2 == 0 else "minecraft:polished_andesite")
    for wing, (ax, az) in {"west": (1, 0), "east": (1, 0), "north": (0, 1), "south": (0, 1)}.items():
        for t in range(0, 20):
            for w in range(-3, 4):
                if wing == "west": x, z = t, 20 + w
                elif wing == "east": x, z = W - 1 - t, 20 + w
                elif wing == "north": x, z = 20 + w, t
                else: x, z = 20 + w, W - 1 - t
                if abs(w) == 3: state = "minecraft:gray_concrete"
                elif w == 0: state = "minecraft:white_concrete"
                else: state = concrete(COLORS[wing])
                p.set(x, 0, z, state)
    pokeball_emblem(p, 20.5, 20.5, 13.5)

    # ---- the spindle: an octagonal service core (the ladder's tower), windows lit from inside, copper rings
    for x in range(16, 25):
        for z in range(16, 25):
            dx, dz = abs(x - 20), abs(z - 20)
            if max(dx, dz) > 4 or dx + dz > 6: continue
            inner = dx <= 1 and dz <= 1
            for y in range(1, H - 1):
                if inner: state = "minecraft:air"
                elif y <= 3: state = "minecraft:polished_deepslate"
                elif y % 8 == 0: state = "minecraft:waxed_weathered_copper"
                elif y == H - 2: state = "minecraft:waxed_copper_block"
                elif dx == 4 and dz <= 1 or dz == 4 and dx <= 1:
                    state = "minecraft:light_blue_stained_glass" if y % 8 in (3, 4, 5, 6) else "minecraft:white_concrete"
                elif dx == 3 and dz <= 1 or dz == 3 and dx <= 1:
                    state = "minecraft:sea_lantern" if y % 8 in (3, 4, 5, 6) else "minecraft:white_concrete"
                elif (dx == 2 and dz <= 1 or dz == 2 and dx <= 1) and y % 6 == 3: state = "minecraft:sea_lantern"
                else: state = "minecraft:white_concrete" if (x + y + z) % 7 else "minecraft:smooth_quartz"
                p.set(x, y, z, state)
    for x in range(19, 22):                      # the doorway at the spindle's base (south), and the ladder
        for y in range(1, 4):
            for z in range(22, 25): p.set(x, y, z, "minecraft:air")
    for y in range(0, H):
        p.set(20, y, 19, ladder("south"))
    for x in range(19, 22):                      # the hatches: down to the reactor, up to the shaft
        for z in range(19, 22):
            p.set(x, 0, z, "minecraft:air")
            p.set(x, H - 1, z, "minecraft:air")
    p.set(20, 0, 19, ladder("south"))
    p.set(20, H - 1, 19, ladder("south"))
    p.jigsaw(20, H - 1, 20, "up_south", UP, joint="aligned")
    p.jigsaw(20, 0, 20, "down_south", DOWN, pool_ref("reactor"), "ascensionlib:cx_up", joint="aligned")
    for dx in range(-6, 7):                      # a lit ring in the floor round the spindle's foot
        for dz in range(-6, 7):
            d = math.hypot(dx, dz)
            if 5.2 <= d <= 6.2 and (dx + dz) % 2 == 0 and p.cells[(20 + dx, 0, 20 + dz)][0] != "minecraft:air":
                p.set(20 + dx, 0, 20 + dz, "minecraft:sea_lantern" if (dx * 3 + dz) % 4 else "minecraft:waxed_oxidized_cut_copper")

    # ---- the mezzanine and gallery decks (rings round the edge: 5 and 3 cells wide inside the wall), railings, supports
    def ring(x, z): return min(x, z, W - 1 - x, W - 1 - z)
    for x in range(W):
        for z in range(W):
            if ring(x, z) <= 5: p.set(x, M, z, "minecraft:polished_andesite" if (x + z) % 5 else "minecraft:gray_concrete")
            if ring(x, z) <= 3: p.set(x, G, z, "minecraft:polished_andesite" if (x + z) % 5 else "minecraft:gray_concrete")
    for x in range(W):
        for z in range(W):
            if ring(x, z) == 5 and 5 <= x <= W - 6 and 5 <= z <= W - 6: p.set(x, M + 1, z, RAIL)
            if ring(x, z) == 3 and 3 <= x <= W - 4 and 3 <= z <= W - 4: p.set(x, G + 1, z, RAIL)
    for pos in range(5, W - 5, 8):                # supports under both decks along their inner edges, clear of the doors
        if abs(pos - 20) <= 4: continue
        for edge, ytop, ybot in ((5, M - 1, 1), (3, G - 1, M + 1)):
            for y in range(ybot, ytop + 1):
                for x, z in ((edge, pos), (W - 1 - edge, pos), (pos, edge), (pos, W - 1 - edge)):
                    if p.cells.get((x, y, z), ("minecraft:air",))[0] == "minecraft:air":
                        p.set(x, y, z, "minecraft:waxed_weathered_copper" if y % 4 == 0 else "minecraft:polished_deepslate")
    for pos in range(3, W - 3, 6):                # lights under the decks
        for x, z in ((2, pos), (W - 3, pos), (pos, 2), (pos, W - 3)):
            for yy in (M - 1, G - 1):
                if p.cells.get((x, yy, z), ("minecraft:air",))[0] == "minecraft:air": p.set(x, yy, z, p.pick(*BULBS) if p.chance(0.8) else DEAD_LAMP)

    # ---- the stairs: ground -> mezzanine (four flights, pinwheel), mezzanine -> gallery (four more)
    flight(p, 7, 1, 6, "x", 1, 2, 9)              # north, rising east
    flight(p, 33, 1, 7, "z", 1, 2, 9)             # east, rising south
    flight(p, 33, 1, 33, "x", -1, 2, 9)           # south, rising west
    flight(p, 6, 1, 33, "z", -1, 2, 9)            # west, rising north
    flight(p, 27, M + 1, 4, "x", 1, 2, 8)         # on the decks, up to the gallery
    flight(p, 35, M + 1, 27, "z", 1, 2, 8)
    flight(p, 13, M + 1, 35, "x", -1, 2, 8)
    flight(p, 4, M + 1, 14, "z", -1, 2, 8)
    for x, y, z in ([(x, M + 1, 5) for x in range(14, 18)] + [(35, M + 1, z) for z in range(14, 18)] + [(x, M + 1, 35) for x in range(23, 27)]
                    + [(5, M + 1, z) for z in range(23, 27)] + [(x, G + 1, 3) for x in range(32, 36)] + [(37, G + 1, z) for z in range(32, 36)]
                    + [(x, G + 1, 37) for x in range(5, 9)] + [(3, G + 1, z) for z in range(5, 9)]):
        if p.cells.get((x, y, z), ("",))[0] == RAIL: p.set(x, y, z, "minecraft:air")

    # ---- the four doors (7 wide, 5 tall), then keep the way in clear
    for side in ("west", "east", "north", "south"):
        door(p, side, 20, half=3, height=5, pool=pool_ref("spine"))

    # ---- corner offices on the mezzanine: glass fronts, a door onto the deck, a desk, shelves and a supply crate each
    def office(corner, label, rooms, loot=True):
        def at(u, v):
            return (u if corner[0] == "w" else W - 1 - u, v if corner[1] == "n" else W - 1 - v)
        for u in range(0, 6):
            for v in range(0, 6):
                for y in range(M + 1, M + 6):
                    edge_u, edge_v = u == 5, v == 5
                    x, z = at(u, v)
                    if u == 0 or v == 0: continue                              # the concourse's own walls
                    if y == M + 5: state = "minecraft:gray_concrete"
                    elif edge_u or edge_v:
                        state = "minecraft:gray_concrete" if y == M + 1 or (u == 5 and v == 5) else "minecraft:light_blue_stained_glass"
                    else: state = "minecraft:air"
                    p.set(x, y, z, state)
        dx, dz = at(5, 2)
        for y in (M + 2, M + 3): p.set(dx, y, dz, "minecraft:air")
        p.set(dx, M + 1, dz, "minecraft:gray_concrete")
        ux, uz = at(1, 1)
        for v in range(1, 5):                                                  # desk along the u=1 wall, shelves along v=1
            x, z = at(1, v); p.set(x, M + 1, z, "minecraft:gray_concrete")
            if v in (2, 3): p.set(x, M + 2, z, "minecraft:tinted_glass" if p.chance(0.7) else DEAD_LAMP)
        for u in range(2, 5):
            x, z = at(u, 1); p.set(x, M + 1, z, "minecraft:bookshelf"); p.set(x, M + 2, z, "minecraft:bookshelf" if p.chance(0.6) else "minecraft:air")
        x, z = at(4, 4)
        if loot: p.container(x, M + 1, z, "supply", BARREL)
        else: p.set(x, M + 1, z, "minecraft:composter[level=3]")
        x, z = at(3, 3); p.set(x, M + 1, z, "minecraft:white_carpet")
        x, z = at(3, 2); p.set(x, M + 4, z, p.pick(*BULBS) if p.chance(0.7) else DEAD_LAMP)
        fx, fz = at(5, 3)
        facing = ("east" if corner[0] == "w" else "west") if True else "east"
        sx_, sz_ = at(2, 5)
        sign(p, sx_, M + 3, sz_, ("south" if corner[1] == "n" else "north"), rooms)
    office("wn", "A", ["DIRECTOR", "OF STUDIES", "Dr. Okonkwo", "Out to lunch"])
    office("en", "B", ["SECURITY", "DESK", "Sign in. Badge", "must be visible"], loot=False)
    office("ws", "C", ["FACILITIES", "Ask about the", "ventilation", "(again)"], loot=False)
    office("es", "D", ["ACCOUNTS", "Grant 7 is", "overspent. Do not", "ask why."])

    # ---- the ground floor: gardens in the four corners under the offices, benches, the reception counter, kiosks, signs
    for cx, cz in ((1, 1), (W - 6, 1), (1, W - 6), (W - 6, W - 6)):
        for x in range(cx, cx + 5):
            for z in range(cz, cz + 5):
                rim = x in (cx, cx + 4) or z in (cz, cz + 4)
                p.set(x, 1, z, "minecraft:mud_bricks" if rim else p.pick("minecraft:moss_block", "minecraft:moss_block", "minecraft:rooted_dirt", "minecraft:dirt"))
                if not rim:
                    p.set(x, 2, z, p.pick("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:fern", "minecraft:moss_carpet", "minecraft:air", "minecraft:air",
                                           "minecraft:dead_bush", "minecraft:short_grass"))
    for x in range(26, 33):                      # reception: a counter with monitors, behind it a board
        p.set(x, 1, 31, "minecraft:light_gray_concrete"); p.set(x, 2, 31, slab_state("smooth_quartz", "bottom"))
    p.set(29, 2, 30, lectern("north")); p.set(27, 3, 31, "minecraft:tinted_glass"); p.set(31, 3, 31, DEAD_LAMP)
    for x in range(26, 33): p.set(x, 1, 33, "minecraft:gray_concrete")
    sign(p, 29, 3, 32, "north", ["RECEPTION", "Visitors sign in.", "Badges at all", "times."], wood="dark_oak")
    for i, (wing, label) in enumerate((("west", ["WEST WING", "Dormitories", "Medical Bay", "Canteen"]), ("east", ["EAST WING", "Containment", "Specimens", "Hangar"]),
                                        ("north", ["NORTH WING", "Server Hall", "Archive", "Security"]), ("south", ["SOUTH WING", "Greenhouse", "Stores", "Workshops"]))):
        if wing == "west": sign(p, 1, 3, 15, "east", label, wood="dark_oak")
        elif wing == "east": sign(p, W - 2, 3, 25, "west", label, wood="dark_oak")
        elif wing == "north": sign(p, 25, 3, 1, "south", label, wood="dark_oak")
        else: sign(p, 15, 3, W - 2, "north", label, wood="dark_oak")
    for a, b in ((12, 34), (28, 6), (6, 28), (34, 12)):  # benches (stairs) round the foot of the emblem
        for k in range(4):
            p.set(a + (k if a in (12, 28) else 0), 1, b + (k if a in (6, 34) else 0), stair("spruce", "south" if a in (12, 28) else "east"))
    sign(p, 18, 3, 24, "north", ["SERVICE CORE", "Staff only.", "Ladder at base."])

    # ---- chandeliers, the ceiling's light grid, cobwebs
    for x, z in ((10, 10), (30, 10), (10, 30), (30, 30), (20, 8), (20, 32), (8, 20), (32, 20)):
        for y in range(H - 2, H - 7, -1): p.set(x, y, z, chain())
        p.set(x, H - 7, z, lantern(True))
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            p.set(x + dx, H - 6, z + dz, chain()) if p.chance(0.5) else None
    for x in range(5, W - 4, 6):
        for z in range(5, W - 4, 6):
            if ring(x, z) >= 6 and (abs(x - 20) > 4 or abs(z - 20) > 4):
                p.set(x, H - 1, z, p.pick(*BULBS) if p.chance(0.75) else DEAD_LAMP)
    cobwebs(p, 16, 1, 14, 1, W - 2, H - 3, W - 2)

    # ---- the cave-in (north-east): a hole in the roof, a heap on the floor, rock hanging where the ceiling gave way
    rubble_heap(p, 28, 12, 5, 0, 5, ceiling_y=H - 1)
    for x in range(22, 35):
        for z in range(6, 19):
            if math.hypot(x - 28, z - 12) <= 4.5 and p.chance(0.5): p.set(x, H - 3, z, p.pick(*ROCK))
    door_clear_inside(p, "west", 20, 3, 5, depth=3); door_clear_inside(p, "east", 20, 3, 5, depth=3)
    door_clear_inside(p, "north", 20, 3, 5, depth=3); door_clear_inside(p, "south", 20, 3, 5, depth=3)
    return p


# ================================================================ the pavilion (surface ruin + the shaft)
def pavilion():
    D = SHAFT
    p = Piece("cx_pavilion", 25, D + 16, 25, 1101)
    stoneish = lambda: p.pick("minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:cobblestone", "minecraft:mossy_cobblestone")
    # foundation: a podium under the whole footprint so a slope never leaves it hanging
    p.fill(0, D - 8, 0, 24, D - 1, 24, stoneish)
    # the shaft: 5x5 walls, 3x3 interior, a ladder up the north face, dead lamps between
    for y in range(0, D):
        for x in range(10, 15):
            for z in range(10, 15):
                inner = 11 <= x <= 13 and 11 <= z <= 13
                p.set(x, y, z, "minecraft:air" if inner else "minecraft:stone_bricks" if p.chance(0.85) else "minecraft:cracked_stone_bricks")
    for y in range(0, D + 2): p.set(12, y, 11, ladder("south"))
    for y in (3, 9, 15, 21): p.set(13, y, 12, "minecraft:waxed_oxidized_copper_bulb[lit=true,powered=false]" if y == 3 else DEAD_LAMP)
    p.jigsaw(12, 0, 12, "down_south", NS + ":cx_shaft", pool_ref("concourse"), UP, joint="aligned")
    # the paved court
    for x in range(0, 25):
        for z in range(0, 25):
            p.set(x, D, z, p.pick("minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:cracked_stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:gravel"))
    for x in range(11, 14):
        for z in range(11, 14): p.set(x, D, z, "minecraft:air")
    p.set(12, D, 11, ladder("south")); p.set(12, D + 1, 11, ladder("south"))
    # a ruined wall round the court, tallest at the corners, with a gate in the south
    for i in range(25):
        for x, z in ((i, 0), (i, 24), (0, i), (24, i)):
            h = 1 + (2 if (x in (0, 24) and z in (0, 24)) else 0) + (1 if i % 6 == 0 else 0) + p.rng.randint(0, 2)
            if z == 24 and 10 <= x <= 14: continue
            for y in range(D + 1, D + 1 + h): p.set(x, y, z, stoneish())
    for x in (9, 15):                                  # gate pillars, one still carrying its lamp
        for y in range(D + 1, D + 7): p.set(x, y, 24, "minecraft:polished_deepslate")
    p.set(9, D + 7, 24, "minecraft:lantern[hanging=false,waterlogged=false]"); p.set(15, D + 6, 24, "minecraft:polished_deepslate_slab[type=top,waterlogged=false]")
    for x in range(10, 15):
        if p.chance(0.5): p.set(x, D + 4, 24, slab_state("polished_deepslate", "top"))
    sign(p, 9, D + 3, 23, "north", ["MERIDIAN", "RESONANCE INSTITUTE", "Deep Campus", "AUTHORISED ONLY"], wood="dark_oak")
    sign(p, 15, D + 3, 23, "north", ["CLOSED", "pending review", "-- The Board", ""], wood="dark_oak")
    # the shaft house: standing walls round the hatch, a collapsed roof, a railing, a dead console
    for i in range(7, 18):
        for x, z in ((i, 7), (i, 17), (7, i), (17, i)):
            if z == 17 and 11 <= x <= 13: continue
            h = p.rng.randint(2, 6)
            for y in range(D + 1, D + 1 + h): p.set(x, y, z, "minecraft:stone_bricks" if p.chance(0.8) else "minecraft:cracked_stone_bricks")
    for x in range(8, 17):
        for z in range(8, 17):
            if p.chance(0.4) and not (10 <= x <= 14 and 10 <= z <= 14): p.set(x, D + 6, z, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
    for x, z in ((10, 10), (14, 10), (10, 14), (14, 14)): p.set(x, D + 1, z, RAIL)
    p.set(9, D + 1, 9, lectern("east")); p.set(9, D + 2, 9, DEAD_LAMP)
    # the guard booth (east of the gate) with a barrier arm
    for x in range(18, 22):
        for z in range(19, 23):
            for y in range(D + 1, D + 5):
                edge = x in (18, 21) or z in (19, 22)
                p.set(x, y, z, ("minecraft:white_concrete" if y != D + 3 else "minecraft:glass_pane") if edge else "minecraft:air")
    for x in range(18, 22):
        for z in range(19, 23): p.set(x, D + 5, z, "minecraft:gray_concrete")
    p.set(18, D + 1, 21, "minecraft:air"); p.set(18, D + 2, 21, "minecraft:air")
    p.set(20, D + 1, 20, lectern("west"))
    for x in range(15, 19): p.set(x, D + 2, 22, "minecraft:red_concrete" if x % 2 else "minecraft:white_concrete")
    # the antenna: a mast with a weathered dish
    for y in range(D + 1, D + 14): p.set(3, y, 3, RAIL if y % 2 else "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    p.set(3, D + 14, 3, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1), (1, -1), (-1, 1)):
        p.set(3 + dx, D + 11, 3 + dz, "minecraft:waxed_oxidized_cut_copper_slab[type=bottom,waterlogged=false]")
    # solar panels in rows (some knocked askew), crates, a sign, moss and ferns taking over
    for row in range(2):
        for k in range(5):
            x, z = 5 + k * 3, 19 + row * 3
            if p.chance(0.3): continue
            p.set(x, D + 1, z, "minecraft:daylight_detector[inverted=false,power=0]" if row == 0 else "minecraft:daylight_detector[inverted=true,power=0]")
            p.set(x + 1, D + 1, z, "minecraft:daylight_detector[inverted=false,power=0]")
    for x, z in ((20, 5), (21, 5), (21, 6), (20, 6), (22, 5)):
        for y in range(D + 1, D + 1 + p.rng.randint(1, 2)): p.set(x, y, z, "minecraft:stripped_spruce_wood[axis=y]")
    for _ in range(40):
        x, z = p.rng.randint(1, 23), p.rng.randint(1, 23)
        if p.cells.get((x, D + 1, z), ("minecraft:air",))[0] == "minecraft:air" and p.cells[(x, D, z)][0] != "minecraft:air":
            p.set(x, D + 1, z, p.pick("minecraft:moss_carpet", "minecraft:fern", "minecraft:short_grass", "minecraft:dead_bush", "minecraft:moss_carpet"))
    for _ in range(14):
        x, z = p.rng.choice((0, 24)), p.rng.randint(1, 23)
        for y in range(D + 2, D + 5):
            if p.cells.get((x, y, z), ("",))[0].endswith("bricks") and p.chance(0.6): p.set(x, y, z, "minecraft:mossy_stone_bricks")
    return p


# ================================================================ corridors and the junction
def spine(name, seed, mood):
    """A wide corridor (west to east), 15 long, 11 wide, 8 tall. `mood`: clean, collapsed or flooded (a hole in the floor, a pool, webs)."""
    p = Piece(name, 15, 8, 11, seed)
    p.box(0, 0, 0, 14, 7, 10, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    for y in range(1, 7):
        for x in range(15):
            for z in (0, 10):
                if y == 1: s_ = SKIRT
                elif y == 2: s_ = "minecraft:gray_concrete" if x % 4 else "minecraft:light_gray_concrete"
                elif y == 6: s_ = CORNICE
                elif x % 5 == 2: s_ = "minecraft:polished_deepslate"
                elif y in (3, 4) and x % 5 == 4: s_ = "minecraft:sea_lantern"
                else: s_ = "minecraft:white_concrete" if p.chance(0.88) else "minecraft:smooth_quartz"
                p.set(x, y, z, s_)
    for x in range(15):
        for z in range(11):
            p.set(x, 0, z, "minecraft:smooth_stone" if ((x // 2) + (z // 2)) % 2 == 0 else "minecraft:polished_andesite")
    for x in range(15):                               # a guide stripe and pipe runs on both walls
        p.set(x, 0, 5, "minecraft:white_concrete")
        for z in (1, 9): p.set(x, 5, z, pipe("east"))
    for x in (3, 7, 11):                              # light panels in the ceiling
        for z in (3, 7): p.set(x, 7, z, p.pick(*BULBS) if p.chance(0.75) else DEAD_LAMP)
    door(p, "west", 5, half=3, height=5, enter=True)
    door(p, "east", 5, half=3, height=5, pool=pool_ref("junction"))
    if mood == "clean":
        for x in (4, 10):                              # benches and a wall map
            for z in (1, 9): p.set(x, 1, z, stair("spruce", "east"))
        sign(p, 7, 3, 1, "south", ["WAYFINDING", "<- Concourse", "Junction ->", ""], wood="dark_oak")
        p.set(13, 1, 1, "minecraft:potted_dead_bush"); p.set(1, 1, 9, "minecraft:flower_pot")
        p.set(13, 1, 9, "minecraft:iron_block"); p.set(13, 2, 9, "minecraft:copper_grate")   # a maintenance cabinet (nothing in it)
    elif mood == "collapsed":
        rubble_heap(p, 7, 4, 4, 0, 4, ceiling_y=7)
        for x in range(5, 10):
            for z in range(2, 9):
                if p.chance(0.5): p.set(x, 6, z, p.pick(*ROCK))
        cobwebs(p, 10, 1, 2, 1, 13, 6, 9)
        sign(p, 3, 3, 1, "south", ["CAUTION", "Ceiling work in", "progress.", "(Since 2019.)"], wood="dark_oak")
    else:  # flooded: the floor has a long crack, a pool of ooze-green water beyond it, webs overhead
        for x in range(4, 11):
            for z in range(3, 8):
                if (x * 3 + z * 5) % 4 == 0: continue
                p.set(x, 0, z, "minecraft:mossy_cobblestone" if p.chance(0.5) else "minecraft:deepslate")
                p.set(x, 1, z, "minecraft:water[level=0]" if 5 <= x <= 9 and 4 <= z <= 6 else "minecraft:air")
        for x in range(4, 11): p.set(x, 0, 2, "minecraft:cobblestone")
        cobwebs(p, 14, 1, 2, 1, 13, 6, 9)
        sign(p, 11, 3, 1, "south", ["WET FLOOR", "Pump 2 offline.", "Pump 1 too.", ""], wood="dark_oak")
        for x in (2, 12): p.set(x, 5, 5, "minecraft:copper_grate")
    door_clear_inside(p, "west", 5, 3, 5, depth=2); door_clear_inside(p, "east", 5, 3, 5, depth=2)
    return p


def junction():
    """A plaza: in from the west (7 wide), on to the east (7 wide) and a 5-wide door north and south. 23 x 9 x 21: the side doors are centred so a
    21-wide side room hangs entirely inside the plaza's length and never reaches the end hall beyond the east door."""
    p = Piece("cx_junction", 23, 9, 21, 1301)
    LX = 23
    p.box(0, 0, 0, LX - 1, 8, 20, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    for y in range(1, 8):
        for x in range(LX):
            for z in range(21):
                if not (x in (0, LX - 1) or z in (0, 20)): continue
                along = z if x in (0, LX - 1) else x
                if y == 1: s_ = SKIRT
                elif y == 2: s_ = "minecraft:red_concrete"
                elif y == 7: s_ = CORNICE
                elif along % 5 == 0: s_ = "minecraft:polished_deepslate"
                elif y in (4, 5) and along % 5 == 2: s_ = "minecraft:sea_lantern"
                else: s_ = "minecraft:white_concrete" if p.chance(0.88) else "minecraft:smooth_quartz"
                p.set(x, y, z, s_)
    for x in range(LX):
        for z in range(21):
            p.set(x, 0, z, "minecraft:smooth_stone" if ((x // 2) + (z // 2)) % 2 == 0 else "minecraft:polished_andesite")
    pokeball_emblem(p, 11.5, 10.5, 4.5)
    for x, z in ((6, 4), (16, 4), (6, 16), (16, 16)):               # four columns
        column(p, x, z, 1, 7, band="waxed_weathered_copper", every=3)
    for x in (3, 11, 19):
        for z in (3, 10, 17): p.set(x, 8, z, p.pick(*BULBS) if p.chance(0.75) else DEAD_LAMP)
    for z in (2, 18):                                               # seating beside the side doors, a map table in the middle
        for x in (3, 4, 18, 19): p.set(x, 1, z, stair("spruce", "south" if z == 2 else "north"))
    for x in range(10, 13):
        for z in range(9, 12): p.set(x, 1, z, "minecraft:gray_concrete")
    p.set(11, 2, 10, lectern("east")); p.set(10, 2, 9, "minecraft:tinted_glass")
    sign(p, 4, 3, 1, "south", ["JUNCTION", "Side rooms N and S", "Wing end ->", ""], wood="dark_oak")
    cobwebs(p, 8, 1, 5, 1, 21, 7, 19)
    door(p, "west", 10, half=3, height=5, enter=True)
    door(p, "east", 10, half=3, height=5, pool=pool_ref("ends"))
    door(p, "north", 11, half=2, height=4, pool=pool_ref("rooms"))
    door(p, "south", 11, half=2, height=4, pool=pool_ref("rooms"))
    for side, c, half, h in (("west", 10, 3, 5), ("east", 10, 3, 5), ("north", 11, 2, 4), ("south", 11, 2, 4)):
        door_clear_inside(p, side, c, half, h, depth=2)
    return p


def plug(name, half, height, seed):
    """Seals a doorway nothing could be placed at (the piece did not fit): a thick blast-door wall in the facility's colours."""
    w = 2 * half + 3
    p = Piece(name, 3, height + 2, w, seed)
    p.fill(0, 0, 0, 2, height + 1, w - 1, "minecraft:gray_concrete")
    for z in range(w):
        for y in range(1, height + 2):
            p.set(2, y, z, "minecraft:polished_deepslate" if y % 3 else "minecraft:waxed_weathered_copper")
    for z in range(2, w - 2):
        for y in range(1, height + 1):
            p.set(0, y, z, "minecraft:iron_block")
    p.jigsaw(0, 1, w // 2, "west_up", ENTER)
    p.set(0, 1, w // 2, "minecraft:air")   # replaced by the jigsaw's air; the iron wall is one cell behind
    p.set(1, 1, w // 2, "minecraft:iron_block")
    return p


# ================================================================ the reactor hall (below the spindle)
def reactor():
    W, H = 33, 30
    p = Piece("cx_reactor", W, H, W, 1401)
    p.box(0, 0, 0, W - 1, H - 1, W - 1, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    FLOOR, RING1, RING2 = 6, 14, 21               # operations floor, lower catwalk, control gallery
    # walls: dark panelling with copper bands and light strips
    for y in range(1, H - 1):
        for i in range(W):
            for x, z in ((0, i), (W - 1, i), (i, 0), (i, W - 1)):
                if y <= 2: s_ = SKIRT
                elif y in (FLOOR + 7, RING1 + 6, H - 2): s_ = "minecraft:waxed_weathered_copper"
                elif i % 6 == 0: s_ = "minecraft:polished_deepslate"
                elif y % 7 in (3, 4) and i % 6 == 3: s_ = "minecraft:sea_lantern"
                else: s_ = "minecraft:gray_concrete" if p.chance(0.85) else "minecraft:light_gray_concrete"
                p.set(x, y, z, s_)
    c = 16
    def d(x, z): return math.hypot(x - c, z - c)
    # the pit: a well r<=9 down to y=0; everything outside it up to FLOOR is solid podium
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            r = d(x, z)
            if r <= 9.5:
                p.set(x, 0, z, "minecraft:polished_blackstone")
                for y in range(1, FLOOR + 1): p.set(x, y, z, "minecraft:air")
            else:
                for y in range(0, FLOOR): p.set(x, y, z, "minecraft:polished_deepslate" if y < FLOOR - 1 else "minecraft:gray_concrete")
                p.set(x, FLOOR, z, "minecraft:smooth_stone" if ((x // 2) + (z // 2)) % 2 == 0 else "minecraft:polished_andesite")
    for x in range(1, W - 1):                      # the pit's rim: a copper-capped curb and caution stripes
        for z in range(1, W - 1):
            r = d(x, z)
            if 9.5 < r <= 10.7:
                p.set(x, FLOOR, z, "minecraft:yellow_concrete" if (x + z) % 2 else "minecraft:black_concrete")
    # coolant: water in a ring r 4.5..9.5, 3 deep, a platform r<4.5 up to y=4 (the core's plinth)
    for x in range(1, W - 1):
        for z in range(1, W - 1):
            r = d(x, z)
            if r <= 4.5:
                for y in range(1, 5): p.set(x, y, z, "minecraft:waxed_oxidized_cut_copper" if y == 4 else "minecraft:polished_blackstone_bricks")
            elif r <= 9.5:
                for y in range(1, 4): p.set(x, y, z, "minecraft:water[level=0]")
    # the core: a glass column with an end-rod heart, copper rings, a sea-lantern base and cap, burn marks on the rim
    for y in range(5, 24):
        for x in range(c - 3, c + 4):
            for z in range(c - 3, c + 4):
                r = d(x, z)
                if r > 3.3: continue
                if r < 1.2: s_ = "minecraft:sea_lantern" if y < 7 or y > 21 else "minecraft:end_rod[facing=up]" if y % 2 else "minecraft:air"
                elif y % 6 == 0: s_ = "minecraft:waxed_exposed_cut_copper"
                else: s_ = "minecraft:light_blue_stained_glass" if r < 2.8 else "minecraft:waxed_oxidized_cut_copper" if y % 6 in (1, 5) else "minecraft:tinted_glass"
                p.set(x, y, z, s_)
    for x in range(c - 3, c + 4):
        for z in range(c - 3, c + 4):
            if d(x, z) <= 3.3: p.set(x, 24, z, "minecraft:waxed_copper_block"); p.set(x, 25, z, "minecraft:waxed_copper_grate") if d(x, z) < 2 else None
    p.set(c, 26, c, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for k in range(8):                              # coils: eight copper columns round the pit with lightning rods
        a = k * math.pi / 4 + math.pi / 8
        x, z = int(round(c + 12.5 * math.cos(a))), int(round(c + 12.5 * math.sin(a)))
        if 2 <= x <= W - 3 and 2 <= z <= W - 3:
            for y in range(FLOOR + 1, RING2 + 5):
                p.set(x, y, z, "minecraft:waxed_weathered_copper" if y % 4 else "minecraft:waxed_oxidized_cut_copper")
            p.set(x, RING2 + 5, z, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    # catwalk rings (4 wide inside the walls) at RING1 and RING2, railings on the inner edge, supports, stairs
    def ring(x, z): return min(x, z, W - 1 - x, W - 1 - z)
    for y, wdt, edge in ((RING1, 4, 4), (RING2, 3, 3)):
        for x in range(W):
            for z in range(W):
                if 1 <= ring(x, z) <= wdt: p.set(x, y, z, "minecraft:polished_andesite" if (x + z) % 4 else "minecraft:gray_concrete")
                if ring(x, z) == wdt + 1 and wdt + 1 <= x <= W - 2 - wdt and wdt + 1 <= z <= W - 2 - wdt: p.set(x, y + 1, z, RAIL)
    for pos in range(5, W - 5, 7):
        for x, z in ((5, pos), (W - 6, pos), (pos, 5), (pos, W - 6)):
            for y in range(FLOOR + 1, RING1):
                if p.cells[(x, y, z)][0] == "minecraft:air": p.set(x, y, z, "minecraft:polished_deepslate" if y % 3 else "minecraft:waxed_weathered_copper")
    flight(p, 6, FLOOR + 1, 6, "x", 1, 2, 8)        # floor -> lower catwalk (north side), top beside the ring's z=5 edge
    flight(p, 26, RING1 + 1, 26, "x", -1, 2, 7)    # lower catwalk -> gallery (south side)
    for x, y, z in [(x, RING1 + 1, 5) for x in range(12, 15)] + [(x, RING2 + 1, 29) for x in range(18, 22)]:
        if p.cells.get((x, y, z), ("",))[0] == RAIL: p.set(x, y, z, "minecraft:air")
    # the control gallery: a booth at the north wall behind a glass front, consoles, the terminal; the shaft's service door opens into it
    for x in range(8, 25):
        for z in range(1, 9):
            p.set(x, RING2, z, "minecraft:polished_blackstone_bricks" if (x + z) % 3 else "minecraft:gray_concrete")
            for y in range(RING2 + 1, RING2 + 6): p.set(x, y, z, "minecraft:air")
    for y in range(RING2 + 1, RING2 + 5):
        for x in range(8, 25):
            p.set(x, y, 9, "minecraft:light_blue_stained_glass" if y in (RING2 + 2, RING2 + 3) and x % 6 else "minecraft:polished_deepslate")
        for z in range(1, 10):
            p.set(8, y, z, "minecraft:polished_deepslate"); p.set(24, y, z, "minecraft:polished_deepslate")
    for x in range(10, 23):
        for y in range(RING2 + 1, RING2 + 5): p.set(x, y, 1, "minecraft:white_concrete")
        for y in (RING2 + 2, RING2 + 3):
            if x % 4 in (1, 2): p.set(x, y, 1, "minecraft:sea_lantern" if p.chance(0.7) else "minecraft:white_concrete")
        p.set(x, RING2 + 1, 2, "minecraft:polished_blackstone_bricks")
        p.set(x, RING2 + 2, 2, p.pick("minecraft:tinted_glass", "minecraft:observer[facing=south,powered=false]", DEAD_LAMP, "minecraft:tinted_glass"))
    for x in (9, 12, 20, 23): p.set(x, RING2 + 1, 5, lectern("south" if x < 16 else "south"))
    p.container(21, RING2 + 1, 4, "terminal", chest("west"))
    sign(p, 15, RING2 + 3, 2, "south", ["CORE STATUS", "Coolant: 61%", "Resonance: ####", "ALARM ACKNOWLEDGED"])
    p.container(10, RING2 + 1, 7, "supply", BARREL)
    for x in range(9, 24): p.set(x, RING2 + 5, 4, p.pick(*BULBS) if x % 3 == 0 else "minecraft:air")
    # the shaft at the north wall: 5x5, ladder from the roof hatch to the gallery; a door onto the gallery
    for y in range(RING2, H):
        for x in range(14, 19):
            for z in range(2, 7):
                inner = 15 <= x <= 17 and 3 <= z <= 5
                p.set(x, y, z, "minecraft:air" if inner else "minecraft:stone_bricks")
    for x in range(15, 18):
        for z in range(3, 6): p.set(x, H - 1, z, "minecraft:air")
    for y in range(RING2 + 1, H): p.set(16, y, 3, ladder("south"))
    p.jigsaw(16, H - 1, 4, "up_south", NS + ":cx_up", joint="aligned")
    for y in (RING2 + 1, RING2 + 2, RING2 + 3): p.set(16, y, 6, "minecraft:air")
    p.set(16, RING2 + 1, 5, "minecraft:air")
    # grime: scorch marks round the rim, webs under the gallery, a broken coil, signs
    for _ in range(60):
        x, z = p.rng.randint(1, W - 2), p.rng.randint(1, W - 2)
        if 9.6 < d(x, z) < 12 and p.cells[(x, FLOOR, z)][0] in ("minecraft:smooth_stone", "minecraft:polished_andesite"):
            p.set(x, FLOOR, z, p.pick("minecraft:blackstone", "minecraft:polished_blackstone", "minecraft:coal_block"))
    cobwebs(p, 20, 1, RING1 + 1, 1, W - 2, RING2 + 3, W - 2)
    sign(p, 2, FLOOR + 2, 16, "east", ["REACTOR HALL", "Hard hats.", "Ear protection.", "Do not look."], wood="dark_oak")
    sign(p, W - 3, FLOOR + 2, 16, "west", ["COOLANT", "Do not swim.", "Or drink.", "(Again.)"], wood="dark_oak")
    bulbs(p, H - 1, [(x, z) for x in range(5, W - 4, 8) for z in range(5, W - 4, 8) if (x, z) != (13, 5) and not (13 <= x <= 19 and z < 9)], dead=0.3)
    return p


PIECES_COMPLEX = []


# ================================================================ data
import laboratory_complex_rooms as R  # noqa: E402


def all_pieces():
    pieces = [pavilion(), concourse(), reactor(), spine("cx_spine", 1201, "clean"), spine("cx_spine_collapsed", 1202, "collapsed"),
              spine("cx_spine_flooded", 1203, "flooded"), junction(), plug("cx_plug7", 3, 5, 1501), plug("cx_plug5", 2, 4, 1502)]
    pieces += [build() for build, _ in R.SIDE_ROOMS.values()]
    pieces += [build() for build, _ in R.END_HALLS.values()]
    return pieces


def pool(entries, fallback="minecraft:empty"):
    return {"fallback": fallback, "elements": [{"weight": w, "element": {"element_type": "minecraft:single_pool_element",
                                                                      "location": NS + ":" + PACK + "/" + piece, "projection": "rigid",
                                                                      "processors": NS + ":laboratory_decay"}} for piece, w in entries]}


def pools():
    side = [("cx_" + name, w) for name, (_, w) in R.SIDE_ROOMS.items()]
    ends = [("cx_" + name, w) for name, (_, w) in R.END_HALLS.items()]
    return {
        "start": pool([("cx_pavilion", 1)]), "concourse": pool([("cx_concourse", 1)]), "reactor": pool([("cx_reactor", 1)]),
        "spine": pool([("cx_spine", 5), ("cx_spine_collapsed", 2), ("cx_spine_flooded", 2)], pool_ref("plug7")),
        "junction": pool([("cx_junction", 1)], pool_ref("plug7")),
        "rooms": pool(side, pool_ref("plug5")), "ends": pool(ends, pool_ref("plug7")),
        "plug7": pool([("cx_plug7", 1)]), "plug5": pool([("cx_plug5", 1)]),
    }


BIOMES = {"replace": False, "values": ["#minecraft:is_forest", "#minecraft:is_taiga", "#minecraft:is_jungle", "#minecraft:is_savanna", "#minecraft:is_badlands",
                                         "minecraft:plains", "minecraft:sunflower_plains", "minecraft:desert", "minecraft:snowy_plains", "minecraft:meadow", "minecraft:swamp"]}


def spawn(pid, species, level, weight, bucket="common"):
    return {"id": "ascensionlib-laboratory-complex-" + pid, "pokemon": species, "type": "pokemon", "spawnablePositionType": "grounded", "bucket": bucket,
            "level": level, "weight": weight,
            "condition": {"structures": [CX], "canSeeSky": False, "maxSkyLight": 10}}


def json_files():
    files = {
        "worldgen/structure/laboratory_complex.json": {
            "type": "minecraft:jigsaw", "biomes": "#" + NS + ":has_structure/laboratory_complex", "step": "underground_structures", "spawn_overrides": {},
            "terrain_adaptation": "none", "start_pool": pool_ref("start"), "size": 14, "start_height": {"absolute": -SHAFT},
            "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 128, "use_expansion_hack": False},
        "worldgen/structure_set/laboratory_complex.json": {
            "structures": [{"structure": CX, "weight": 1}],
            "placement": {"type": "minecraft:random_spread", "spacing": 80, "separation": 30, "salt": 1561284407,
                          "exclusion_zone": {"other_set": NS + ":laboratory", "chunk_count": 8}}},
        "tags/worldgen/biome/has_structure/laboratory_complex.json": BIOMES,
        "spawn_pool_world/laboratory_complex.json": {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
            spawn("porygon", "porygon", "20-38", 500.0), spawn("porygon2", "porygon2", "36-46", 160.0, "uncommon"), spawn("magnemite", "magnemite", "20-35", 800.0),
            spawn("magneton", "magneton", "32-44", 300.0), spawn("voltorb", "voltorb", "20-35", 800.0), spawn("electrode", "electrode", "34-44", 220.0),
            spawn("klink", "klink", "20-35", 600.0), spawn("klang", "klang", "34-44", 220.0), spawn("ditto", "ditto", "20-40", 300.0),
            spawn("grimer", "grimer", "22-36", 500.0), spawn("muk", "muk", "36-46", 140.0, "uncommon"), spawn("koffing", "koffing", "22-36", 500.0),
            spawn("weezing", "weezing", "36-46", 140.0, "uncommon"), spawn("elekid", "elekid", "20-34", 260.0), spawn("bronzor", "bronzor", "22-36", 300.0),
            spawn("rotom", "rotom", "28-40", 40.0, "rare"), spawn("beldum", "beldum", "20-34", 60.0, "rare")]},
    }
    for name, body in pools().items():
        files["worldgen/template_pool/" + PACK + "/" + name + ".json"] = body
    return files


def main():
    pieces = all_pieces()
    for piece in pieces:
        if piece.name != "cx_pavilion":      # the pavilion stands on the surface and keeps the terrain round it; everything below must be sealed
            sx, sy, sz = piece.size
            holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
            assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
        write("structure/" + PACK + "/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    files = json_files()
    for path, data in files.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    from collections import Counter
    totals = Counter()
    for piece in pieces:
        for state, nbt in piece.cells.values():
            if nbt and "LootTable" in nbt: totals[nbt["LootTable"].value.rsplit("/", 1)[-1]] += 1
    print("wrote", len(pieces), "templates and", len(files), "json files;", sum(len(p.cells) for p in pieces), "cells; containers across ALL pieces:", dict(totals))


def peek_views():
    return {
        "concourse": (concourse, [("over", (20, 31, 38), (20, 2, 12), 80, "day"), ("floor", (4, 3, 36), (24, 6, 10), 75, "night")]),
        "pavilion": (pavilion, [("out", (-14, SHAFT + 18, -10), (12, SHAFT + 2, 12), 62, "day"), ("court", (12, SHAFT + 3, 3), (12, SHAFT + 2, 20), 70, "day")]),
        "spine": (lambda: spine("cx_spine", 1201, "clean"), [("in", (2, 4, 5), (13, 3, 5), 80, "night")]),
        "spine_flooded": (lambda: spine("cx_spine_flooded", 1203, "flooded"), [("in", (2, 4, 5), (13, 2, 5), 80, "night")]),
        "junction": (junction, [("in", (2, 4, 10), (14, 3, 10), 85, "night"), ("over", (8, 8, 27), (8, 1, 10), 75, "day")]),
        "reactor": (reactor, [("over", (16, 29, 31), (16, 6, 14), 80, "day"), ("gallery", (16, 23, 8), (16, 12, 20), 85, "night")]),
    }


def room_views():
    out = {}
    for name, (build, _) in list(R.SIDE_ROOMS.items()) + list(R.END_HALLS.items()):
        w, h, d = (R.ROOM_W, R.ROOM_H, R.ROOM_D) if name in R.SIDE_ROOMS else (R.END_W, R.END_H, R.END_D)
        out[name] = (build, [("over", (w // 2, h + 5, d - 2), (w // 2, 0, 5), 82, "day")])
    return out


def main_peek(argv):
    name = argv[0]
    out = argv[1] if len(argv) > 1 else "L:/claude-cobbleraids-work/tmp/lab_peek"
    views_all = dict(peek_views()); views_all.update(room_views())
    build, views = views_all[name]
    for f in K.peek(build(), out, name, views, cut_ceiling=True):
        print("wrote", f)


if __name__ == "__main__":
    if "--peek" in sys.argv:
        main_peek(sys.argv[sys.argv.index("--peek") + 1:])
    else:
        main()
