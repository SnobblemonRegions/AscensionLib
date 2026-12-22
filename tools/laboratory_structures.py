"""Generates the Abandoned Laboratory datapack data (docs/LABORATORY-DESIGN.md).

Writes, under ascensionlib/src/main/resources/data/ascensionlib/:
  structure/laboratory/*.nbt          room templates (gzip NBT, Minecraft 1.21.1, DataVersion 3955)
  worldgen/template_pool/laboratory/  jigsaw pools (start, hub, halls, rooms, core)
  worldgen/structure/laboratory.json, worldgen/structure_set/laboratory.json, worldgen/processor_list/laboratory_decay.json
  tags/worldgen/biome/has_structure/laboratory.json
  loot_table/laboratory/*.json        EMPTY marker tables (the mod recognises a lab container by them; never rename)
  loot_table/chests/laboratory/*.json vanilla filler given on a player's first search
  spawn_pool_world/laboratory.json    the guards (Cobblemon spawn file)

Pure Python, deterministic: running it twice writes identical files. Run: python -I tools/laboratory_structures.py
Layout: a ruined hut at the surface over a ladder shaft (one template, the start piece, sunk by start_height) -> the hub room below
(vertical, aligned jigsaw) -> halls east and west -> one room each; the hub's south door -> the core lab (exactly one research terminal).
"""
import gzip
import io
import json
import os
import random
import struct
import sys

if os.path.dirname(os.path.abspath(__file__)) not in sys.path:
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from block_joins import joined  # noqa: E402

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "ascensionlib", "src", "main", "resources", "data", "ascensionlib")
DATA_VERSION = 3955  # Minecraft 1.21.1
NS = "ascensionlib"
DOOR = NS + ":lab_door"
HUB_TOP = NS + ":lab_hub_top"
SHAFT_DEPTH = 14


# ---------------------------------------------------------------- NBT
class Tag:
    def __init__(self, kind, value):
        self.kind, self.value = kind, value


def b8(v): return Tag(1, v)
def i32(v): return Tag(3, v)
def i64(v): return Tag(4, v)
def s(v): return Tag(8, v)
def lst(kind, items): return Tag(9, (kind, items))
def comp(d): return Tag(10, d)


def _name(out, text):
    raw = text.encode("utf-8")
    out.write(struct.pack(">H", len(raw)))
    out.write(raw)


def _payload(out, tag):
    k, v = tag.kind, tag.value
    if k == 1: out.write(struct.pack(">b", v))
    elif k == 3: out.write(struct.pack(">i", v))
    elif k == 4: out.write(struct.pack(">q", v))
    elif k == 8: _name(out, v)
    elif k == 9:
        kind, items = v
        out.write(struct.pack(">bi", kind if items else 0, len(items)))
        for item in items: _payload(out, item)
    elif k == 10:
        for key in sorted(v):
            out.write(struct.pack(">b", v[key].kind))
            _name(out, key)
            _payload(out, v[key])
        out.write(b"\x00")
    else: raise ValueError(k)


def nbt_bytes(root):
    raw = io.BytesIO()
    raw.write(b"\x0a")
    _name(raw, "")
    _payload(raw, root)
    packed = io.BytesIO()
    with gzip.GzipFile(fileobj=packed, mode="wb", mtime=0) as gz:
        gz.write(raw.getvalue())
    return packed.getvalue()


# ---------------------------------------------------------------- pieces
def parse_state(text):
    if "[" not in text: return text, {}
    name, rest = text[:-1].split("[", 1)
    props = dict(p.split("=") for p in rest.split(","))
    return name, props


class Piece:
    def __init__(self, name, sx, sy, sz, seed):
        self.name, self.size = name, (sx, sy, sz)
        self.cells = {}
        self.connectors = set()
        self.rng = random.Random(seed)

    def set(self, x, y, z, state, nbt=None):
        sx, sy, sz = self.size
        assert 0 <= x < sx and 0 <= y < sy and 0 <= z < sz, (self.name, x, y, z)
        self.cells[(x, y, z)] = (state, nbt)

    def fill(self, x0, y0, z0, x1, y1, z1, state):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, state() if callable(state) else state)

    def box(self, x0, y0, z0, x1, y1, z1, wall, floor, ceiling):
        """A closed room: floor at y0, ceiling at y1, walls around, air inside."""
        self.fill(x0, y0, z0, x1, y1, z1, "minecraft:air")
        self.fill(x0, y0, z0, x1, y0, z1, floor)
        self.fill(x0, y1, z0, x1, y1, z1, ceiling)
        for y in range(y0 + 1, y1):
            for x in range(x0, x1 + 1):
                self.set(x, y, z0, wall() if callable(wall) else wall)
                self.set(x, y, z1, wall() if callable(wall) else wall)
            for z in range(z0, z1 + 1):
                self.set(x0, y, z, wall() if callable(wall) else wall)
                self.set(x1, y, z, wall() if callable(wall) else wall)

    def jigsaw(self, x, y, z, orientation, name, pool="minecraft:empty", target="minecraft:empty", joint="rollable"):
        """A jigsaw block. A child piece attaches where its jigsaw NAME equals this one's TARGET, facing back at it."""
        nbt = {"id": s("minecraft:jigsaw"), "name": s(name), "target": s(target), "pool": s(pool), "joint": s(joint),
               "final_state": s("minecraft:air"), "placement_priority": i32(0), "selection_priority": i32(0)}
        self.set(x, y, z, "minecraft:jigsaw[orientation=" + orientation + "]", nbt)
        self.connectors.add((x, y, z))

    def container(self, x, y, z, kind, state):
        self.set(x, y, z, state, {"id": s("minecraft:chest" if "chest" in state else "minecraft:barrel"),
                                  "LootTable": s(NS + ":laboratory/" + kind)})

    def chance(self, p): return self.rng.random() < p

    def pick(self, *options):
        return self.rng.choice(options)

    def joined(self):
        """The cells as they ship: panes, bars, fences and walls carry their joins, because world generation never works them out."""
        changed = joined({pos: state for pos, (state, _) in self.cells.items()})
        return {pos: (changed.get(pos, state), nbt) for pos, (state, nbt) in self.cells.items()}

    def to_nbt(self):
        lost = [pos for pos in self.connectors if not self.cells[pos][0].startswith("minecraft:jigsaw")]
        assert not lost, f"{self.name}: something was built over the connector at {lost}, so nothing would attach there"
        palette, index, blocks = [], {}, []
        cells = self.joined()
        for pos in sorted(cells, key=lambda p: (p[1], p[2], p[0])):
            state, nbt = cells[pos]
            if state not in index:
                index[state] = len(palette)
                name, props = parse_state(state)
                entry = {"Name": s(name)}
                if props: entry["Properties"] = comp({k: s(v) for k, v in props.items()})
                palette.append(comp(entry))
            block = {"pos": lst(3, [i32(c) for c in pos]), "state": i32(index[state])}
            if nbt is not None: block["nbt"] = comp(nbt)
            blocks.append(comp(block))
        return comp({"DataVersion": i32(DATA_VERSION), "size": lst(3, [i32(c) for c in self.size]),
                     "palette": lst(10, palette), "blocks": lst(10, blocks), "entities": lst(10, [])})


# ---------------------------------------------------------------- the look (2026-12-09 overhaul)
# The Meridian Research Annex: a Resonance study lab, abandoned after a power surge drew every electric Pokemon for miles. Every room is built
# the same way so the facility reads as one place: a dark skirting, a coloured wayfinding stripe (each wing its own colour), white panels with
# grey pilasters, a grey cornice, a two-tone tiled floor. Light comes from copper bulbs in every stage of oxidation (dimmer as they age) and
# from screens lit from behind; some fixtures are dead. Cave-ins swap ceiling panels for raw rock (never unset cells: those keep the terrain, water too).

CEILING = "minecraft:smooth_stone"
SKIRT = "minecraft:gray_concrete"
CORNICE = "minecraft:light_gray_concrete"
PILASTER = "minecraft:light_gray_concrete"
DEAD_LAMP = "minecraft:redstone_lamp[lit=false]"
BARREL = "minecraft:barrel[facing=up,open=false]"
BULBS = ("minecraft:waxed_copper_bulb[lit=true,powered=false]", "minecraft:waxed_exposed_copper_bulb[lit=true,powered=false]",
         "minecraft:waxed_weathered_copper_bulb[lit=true,powered=false]")
RUBBLE = ("minecraft:cobbled_deepslate", "minecraft:gravel", "minecraft:tuff", "minecraft:cobblestone", "minecraft:andesite")
ROCK = ("minecraft:cobbled_deepslate", "minecraft:tuff", "minecraft:cobblestone", "minecraft:andesite", "minecraft:stone")   # no gravel: it would fall


def chest(facing): return "minecraft:chest[facing=" + facing + ",type=single,waterlogged=false]"
def concrete(colour): return "minecraft:" + colour + "_concrete"
def slab(kind, half="top"): return "minecraft:" + kind + "_slab[type=" + half + ",waterlogged=false]"
def pipe(facing): return "minecraft:lightning_rod[facing=" + facing + ",powered=false,waterlogged=false]"
def lantern(hanging): return "minecraft:lantern[hanging=" + ("true" if hanging else "false") + ",waterlogged=false]"
def pot(): return "minecraft:decorated_pot[cracked=false,facing=north,waterlogged=false]"


def facility(p, x0, y0, z0, x1, y1, z1, accent, seed_dark=0.0):
    """Repaints a box() room in the facility's courses. Run before doors are cut (a doorway takes its course with it)."""
    top = y1 - 1
    for y in range(y0 + 1, y1):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if x not in (x0, x1) and z not in (z0, z1): continue
                along = (x - x0) if z in (z0, z1) else (z - z0)
                if y == y0 + 1: state = SKIRT
                elif y == y0 + 2 and accent: state = concrete(accent)
                elif y == top: state = CORNICE
                elif along % 4 == 0: state = PILASTER
                else: state = "minecraft:white_concrete" if p.chance(0.85) else "minecraft:smooth_quartz"
                p.set(x, y, z, state)
    for x in range(x0, x1 + 1):                 # floor: two-tone 2x2 tiles
        for z in range(z0, z1 + 1):
            light = ((x // 2) + (z // 2)) % 2 == 0
            p.set(x, y0, z, "minecraft:smooth_stone" if light else "minecraft:polished_andesite")


def bulbs(p, y, spots, dead=0.25):
    for x, z in spots:
        p.set(x, y, z, DEAD_LAMP if p.chance(dead) else p.pick(*BULBS))


def cobwebs(p, count, x0, y0, z0, x1, y1, z1):
    for _ in range(count):
        pos = (p.rng.randint(x0, x1), p.rng.randint(y0, y1), p.rng.randint(z0, z1))
        if p.cells.get(pos, ("minecraft:air",))[0] == "minecraft:air": p.set(*pos, "minecraft:cobweb")


def cave_in(p, ceiling_y, x0, z0, x1, z1, floor_y=0):
    """The ceiling gives way: the panels are gone and raw rock shows, with a rubble pile on the floor below. The rock is placed, never left
    unset: a cell left unset keeps whatever the terrain has there, and a lab can sit under the sea or beside an aquifer or a lava lake."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            p.set(x, ceiling_y, z, p.pick(*ROCK))
            p.set(x, floor_y + 1, z, p.pick(*RUBBLE))
            if p.chance(0.4): p.set(x, floor_y + 2, z, p.pick(*RUBBLE))
    for x in range(x0 - 1, x1 + 2):            # scattered stones round the edge
        for z in range(z0 - 1, z1 + 2):
            if (x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)) and p.chance(0.35) and p.cells.get((x, floor_y + 1, z), ("",))[0] == "minecraft:air":
                p.set(x, floor_y + 1, z, "minecraft:stone_button[face=floor,facing=north,powered=false]")


def sign(p, x, y, z, facing, lines, wood="spruce"):
    """A waxed wall sign (players cannot edit it) on the block behind it; four lines of the facility's story."""
    lines = (list(lines) + ["", "", "", ""])[:4]
    text = lambda: comp({"messages": lst(8, [s(json.dumps(line)) for line in lines]), "color": s("black"), "has_glowing_text": b8(0)})
    p.set(x, y, z, "minecraft:" + wood + "_wall_sign[facing=" + facing + ",waterlogged=false]",
          {"id": s("minecraft:sign"), "front_text": text(), "back_text": comp({"messages": lst(8, [s('""')] * 4), "color": s("black"),
                                                                                "has_glowing_text": b8(0)}), "is_waxed": b8(1)})


def hazard(p, y, cells):
    """Yellow-and-black floor stripes (laid over the tiles)."""
    for i, (x, z) in enumerate(cells):
        p.set(x, y, z, "minecraft:yellow_concrete" if (x + z) % 2 == 0 else "minecraft:black_concrete")


def pokeball_emblem(p, cx, cz, r, y=0):
    """The facility's floor emblem: a Poke Ball in concrete (red top, white bottom, black band and button ring)."""
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for z in range(int(cz - r - 1), int(cz + r + 2)):
            d = ((x + 0.5 - cx) ** 2 + (z + 0.5 - cz) ** 2) ** 0.5
            if d > r: continue
            if d <= 0.9: state = "minecraft:white_concrete"
            elif d <= 1.9: state = "minecraft:black_concrete"
            elif d > r - 0.8: state = "minecraft:black_concrete"
            elif abs(z + 0.5 - cz) < 0.6: state = "minecraft:black_concrete"
            elif z + 0.5 < cz: state = "minecraft:red_concrete"
            else: state = "minecraft:white_concrete"
            p.set(x, y, z, state)


def west_door(p, length_z, center_z, height=3, half=1, frame="minecraft:polished_deepslate"):
    """Opens a doorway in the west wall (x=0), framed, and puts the entrance jigsaw at floor+1 in its centre."""
    for y in range(1, 1 + height + 1):
        for z in range(center_z - half - 1, center_z + half + 2):
            inside = y <= height and center_z - half <= z <= center_z + half
            p.set(0, y, z, "minecraft:air" if inside else frame)
    p.jigsaw(0, 1, center_z, "west_up", DOOR)


# ---------------------------------------------------------------- the pieces
def hut():
    d = SHAFT_DEPTH
    p = Piece("hut", 11, d + 10, 11, 101)
    stoneish = lambda: p.pick("minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cobblestone", "minecraft:mossy_cobblestone")
    # Plinth just under the floor, so a hut on a slope stands on stone rather than floating.
    p.fill(0, d - 3, 0, 10, d - 1, 10, stoneish)
    # Shaft: walls x3..7 z3..7, interior x4..6 z4..6, from the bottom up to the floor; a copper bulb every few metres, most long dead.
    for y in range(0, d):
        for x in range(3, 8):
            for z in range(3, 8):
                inner = 4 <= x <= 6 and 4 <= z <= 6
                p.set(x, y, z, "minecraft:air" if inner else "minecraft:stone_bricks" if p.chance(0.8) else "minecraft:cracked_stone_bricks")
    for y in (2, 7, 12):
        p.set(7, y, 5, "minecraft:waxed_oxidized_copper_bulb[lit=true,powered=false]" if y == 2 else DEAD_LAMP)
    for y in range(0, d + 1):
        p.set(5, y, 4, "minecraft:ladder[facing=south,waterlogged=false]")
    p.jigsaw(5, 0, 5, "down_south", NS + ":lab_hut_bottom", NS + ":laboratory/hub", HUB_TOP, joint="aligned")
    # Floor with the hatch over the shaft.
    p.fill(1, d, 1, 9, d, 9, lambda: p.pick("minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:cracked_stone_bricks"))
    for x in range(4, 7):
        for z in range(4, 7):
            p.set(x, d, z, "minecraft:air")
    p.set(5, d, 4, "minecraft:ladder[facing=south,waterlogged=false]")
    # Ruined walls and the inside.
    p.fill(2, d + 1, 2, 8, d + 5, 8, "minecraft:air")
    for y in range(d + 1, d + 5):
        for i in range(1, 10):
            for x, z in ((i, 1), (i, 9), (1, i), (9, i)):
                if y >= d + 3 and p.chance(0.35 + 0.2 * (y - d - 3)): p.set(x, y, z, "minecraft:air"); continue
                p.set(x, y, z, stoneish())
    for y in range(d + 1, d + 4):           # doorway, south
        for x in range(4, 7): p.set(x, y, 9, "minecraft:air")
    for x in (3, 7):                          # windows
        p.set(x, d + 2, 1, "minecraft:iron_bars")
    p.set(1, d + 2, 5, "minecraft:iron_bars"); p.set(9, d + 2, 5, "minecraft:air")
    # Collapsed roof.
    for x in range(1, 10):
        for z in range(1, 10):
            if p.chance(0.45): p.set(x, d + 5, z, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]")
    # Iron railing round the hatch, a dead console, the antenna with a weathered copper dish.
    for x, z in ((3, 3), (3, 7), (7, 3), (7, 7)):
        p.set(x, d + 1, z, "minecraft:iron_bars")
    p.set(8, d + 1, 2, "minecraft:lectern[facing=west,has_book=false,powered=false]")
    p.set(8, d + 1, 3, DEAD_LAMP)
    for y in range(d + 1, d + 9):
        p.set(2, y, 8, "minecraft:iron_bars")
    p.set(2, d + 9, 8, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x, z in ((1, 8), (3, 8), (2, 7), (2, 9)):
        p.set(x, d + 8, z, "minecraft:waxed_weathered_cut_copper_slab[type=bottom,waterlogged=false]")
    # The facility's sign beside the door, outside.
    p.set(3, d + 2, 9, "minecraft:stone_bricks")
    sign(p, 3, d + 2, 10, "south", ["MERIDIAN", "RESEARCH ANNEX", "Closed by order", "of the Director"], wood="dark_oak")
    cobwebs(p, 3, 2, d + 2, 2, 8, d + 4, 8)
    return p


def hub():
    p = Piece("hub", 17, 7, 17, 202)
    p.box(0, 0, 0, 16, 6, 16, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, 16, 6, 16, "red")
    pokeball_emblem(p, 8.5, 8.5, 5.5)
    for x in range(7, 10):                    # ceiling hatch under the shaft
        for z in range(7, 10):
            p.set(x, 6, z, "minecraft:air")
    p.jigsaw(8, 6, 8, "up_south", HUB_TOP, joint="aligned")
    for y in range(1, 6): p.set(8, y, 6, "minecraft:polished_deepslate")
    for y in range(1, 7): p.set(8, y, 7, "minecraft:ladder[facing=south,waterlogged=false]")
    for y in range(1, 6):                     # pillars
        for x, z in ((1, 1), (1, 15), (15, 1), (15, 15)): p.set(x, y, z, "minecraft:polished_deepslate")
    bulbs(p, 6, ((4, 4), (12, 4), (4, 12), (12, 12), (8, 3), (3, 8), (13, 8)))
    # Doors east and west (to the halls) and south (to the core lab), framed in deepslate.
    for y in range(1, 5):
        for k in range(6, 11):
            inside = y <= 3 and 7 <= k <= 9
            for x, z in ((16, k), (0, k), (k, 16)):
                p.set(x, y, z, "minecraft:air" if inside else "minecraft:polished_deepslate")
    p.jigsaw(16, 1, 8, "east_up", DOOR, NS + ":laboratory/halls", DOOR)
    p.jigsaw(0, 1, 8, "west_up", DOOR, NS + ":laboratory/halls", DOOR)
    p.jigsaw(8, 1, 16, "south_up", DOOR, NS + ":laboratory/core", DOOR)
    # Reception: a counter facing the ladder, a dead monitor, the sign-in lectern, a pot plant long dead.
    for x in range(4, 13):
        if x in (7, 8, 9): continue
        p.set(x, 1, 3, "minecraft:light_gray_concrete")
        p.set(x, 2, 3, slab("smooth_quartz", "bottom"))
    p.set(5, 2, 2, "minecraft:tinted_glass"); p.set(11, 2, 2, "minecraft:tinted_glass")
    p.set(6, 2, 2, "minecraft:lectern[facing=south,has_book=false,powered=false]")
    p.set(10, 2, 2, "minecraft:potted_dead_bush")
    for x in range(4, 13):
        if x not in (5, 6, 10, 11) and x not in (7, 8, 9): p.set(x, 1, 2, "minecraft:gray_concrete")
    # The plaque over reception and the evacuation notice by the core door.
    sign(p, 7, 4, 1, "south", ["MERIDIAN", "RESEARCH ANNEX", "Resonance Study", "Level B1"], wood="dark_oak")
    sign(p, 9, 4, 1, "south", ["Visitors sign in.", "Do not feed the", "Magnemite.", ""], wood="dark_oak")
    sign(p, 11, 3, 15, "north", ["NOTICE", "Power is lost.", "All staff leave by", "the shaft. -Dir."])
    sign(p, 5, 3, 15, "north", ["CORE LAB", "Authorised staff", "only", "->"])
    # A work bench in the north-west corner, a fallen one in the south-east under a cave-in.
    for z in range(4, 7):
        p.set(2, 1, z, "minecraft:gray_concrete")
    p.set(2, 2, 4, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=false]")
    p.set(2, 2, 6, lantern(False))
    p.set(2, 1, 11, "minecraft:cauldron"); p.set(3, 1, 12, pot())
    cave_in(p, 6, 12, 12, 14, 14)
    for x in range(2, 15):
        if 7 <= x <= 9: continue
        p.set(x, 5, 1, pipe("east"))
    cobwebs(p, 6, 1, 3, 1, 15, 5, 15)
    return p


def hall(name, seed, flooded=False):
    p = Piece(name, 9, 5, 5, seed)
    p.box(0, 0, 0, 8, 4, 4, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, 8, 4, 4, "light_gray")
    for x in range(1, 8): p.set(x, 0, 2, "minecraft:white_concrete")      # a guide line down the middle
    for y in range(1, 4):
        for z in range(1, 4):
            p.set(0, y, z, "minecraft:air"); p.set(8, y, z, "minecraft:air")
    p.jigsaw(0, 1, 2, "west_up", DOOR)
    p.jigsaw(8, 1, 2, "east_up", DOOR, NS + ":laboratory/rooms", DOOR)
    for x in range(1, 8): p.set(x, 3, 1, pipe("east"))                   # a pipe run along the north wall
    p.set(2, 4, 2, DEAD_LAMP if flooded else "minecraft:waxed_copper_bulb[lit=true,powered=false]")   # one bright bulb, so no hall is pitch dark
    p.set(6, 4, 2, "minecraft:waxed_exposed_copper_bulb[lit=true,powered=false]" if flooded else p.pick(*BULBS))
    if flooded:
        # the cave-in hall: half the ceiling down, rubble to wade past, webs everywhere
        cave_in(p, 4, 3, 1, 5, 1)
        p.set(4, 1, 3, p.pick(*RUBBLE)); p.set(6, 1, 3, "minecraft:cobblestone_slab[type=bottom,waterlogged=false]")
        for x in range(1, 8): p.set(x, 2, 2 if x % 2 else 3, "minecraft:cobweb")
    else:
        cobwebs(p, 2, 1, 2, 1, 7, 3, 3)
        p.set(2, 2, 3, "minecraft:iron_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]")
    return p


def room_shell(name, seed, accent, lights=((3, 3), (7, 7), (3, 7), (7, 3))):
    p = Piece(name, 11, 6, 11, seed)
    p.box(0, 0, 0, 10, 5, 10, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, 10, 5, 10, accent)
    west_door(p, 11, 5)
    bulbs(p, 5, lights)
    return p


def storage():
    p = room_shell("storage", 301, "yellow")
    # Spruce racks along the north and south walls: posts, two shelves, stock on them.
    for z in (1, 9):
        for x in range(2, 9):
            post = x in (2, 5, 8)
            for y in (1, 2, 3):
                if post: p.set(x, y, z, "minecraft:stripped_spruce_log[axis=y]")
            if not post:
                p.set(x, 1, z, slab("spruce"))
                p.set(x, 3, z, slab("spruce"))
                p.set(x, 2, z, p.pick("minecraft:stripped_spruce_wood[axis=y]", pot(), "minecraft:air", "minecraft:hay_block[axis=y]"))
                if p.chance(0.5): p.set(x, 4, z, p.pick("minecraft:stripped_spruce_wood[axis=y]", pot(), lantern(False)))
    # A rack that came down: crates spilled across the floor.
    for x, z in ((4, 3), (5, 4), (3, 4), (6, 3)):
        p.set(x, 1, z, p.pick("minecraft:stripped_spruce_wood[axis=x]", "minecraft:stripped_spruce_wood[axis=z]", slab("spruce", "bottom")))
    # The loading bay: hazard stripes before the supply crates, a stonecutter, the stock sign.
    hazard(p, 0, [(8, z) for z in range(2, 9)])
    p.container(9, 1, 3, "supply", BARREL)
    p.container(9, 1, 7, "supply", BARREL)
    p.set(9, 1, 5, "minecraft:stonecutter[facing=west]")
    p.set(9, 3, 5, "minecraft:white_concrete")
    sign(p, 8, 3, 5, "west", ["STORES", "Poke Balls: 0", "Potions: 0", "Ask Quartermaster"])
    cobwebs(p, 3, 1, 2, 2, 9, 4, 8)
    return p


def dorm():
    p = room_shell("dorm", 302, "light_blue")
    # Bunks against the east wall: a lower bed, a spruce frame, an upper bed.
    for z in (2, 5, 8):
        p.set(9, 1, z, "minecraft:light_blue_bed[facing=east,occupied=false,part=head]")
        p.set(8, 1, z, "minecraft:light_blue_bed[facing=east,occupied=false,part=foot]")
        p.set(9, 2, z, slab("spruce")); p.set(8, 2, z, slab("spruce"))
        p.set(9, 3, z, "minecraft:white_bed[facing=east,occupied=false,part=head]")
        p.set(8, 3, z, "minecraft:white_bed[facing=east,occupied=false,part=foot]")
    # Lockers along the north wall (iron doors, shut), a desk with a lamp and books, a rug.
    for x in range(2, 7):
        p.set(x, 1, 1, "minecraft:iron_door[facing=south,half=lower,hinge=left,open=false,powered=false]")
        p.set(x, 2, 1, "minecraft:iron_door[facing=south,half=upper,hinge=left,open=false,powered=false]")
    p.set(2, 1, 9, "minecraft:bookshelf"); p.set(3, 1, 9, "minecraft:bookshelf"); p.set(2, 2, 9, "minecraft:bookshelf")
    p.set(5, 1, 9, "minecraft:crafting_table"); p.set(5, 2, 9, lantern(False))
    p.set(6, 1, 9, "minecraft:jukebox[has_record=false]")
    for x in range(3, 7):
        for z in range(4, 7):
            p.set(x, 1, z, "minecraft:light_blue_carpet" if (x + z) % 3 else "minecraft:white_carpet")
    p.container(7, 1, 9, "supply", BARREL)
    sign(p, 6, 3, 9, "north", ["Lights out 22:00", "", "Leave the Voltorb", "alone. -Night shift"])
    cobwebs(p, 4, 1, 3, 1, 9, 4, 9)
    return p


def server_room():
    p = room_shell("server_room", 303, "cyan", lights=((2, 2), (2, 8)))
    # Rack rows: a blackstone frame, observer faces, status lights (some still lit), cable runs overhead.
    for x in (3, 5, 7):
        for z in range(2, 9):
            if z == 5: continue
            p.set(x, 1, z, "minecraft:polished_blackstone_bricks")
            for y in (2, 3):
                p.set(x, y, z, p.pick("minecraft:polished_blackstone", "minecraft:observer[facing=up,powered=false]", DEAD_LAMP,
                                      "minecraft:waxed_oxidized_copper_bulb[lit=true,powered=false]", "minecraft:polished_blackstone"))
            p.set(x, 4, z, "minecraft:chain[axis=z,waterlogged=false]")
        p.set(x, 4, 5, "minecraft:chain[axis=z,waterlogged=false]")
    # The monitor wall on the east side: cyan screens lit by lanterns set in the wall behind, a dead one, the operator's lectern.
    for z in range(2, 9):
        for y in (2, 3):
            lit = p.chance(0.7)
            p.set(10, y, z, "minecraft:sea_lantern" if lit else "minecraft:white_concrete")
            p.set(9, y, z, "minecraft:cyan_stained_glass" if lit else "minecraft:tinted_glass")
        p.set(9, 1, z, "minecraft:polished_blackstone_bricks")
    p.set(8, 1, 5, "minecraft:lectern[facing=east,has_book=false,powered=false]")
    p.container(8, 1, 2, "supply", BARREL)
    sign(p, 9, 4, 5, "west", ["NODE 3", "Data corrupted.", "Something is living", "in the network."])
    cobwebs(p, 2, 1, 1, 1, 8, 4, 9)
    return p


def containment():
    p = room_shell("containment", 304, "purple", lights=((2, 2), (2, 8), (5, 5)))
    # Two cells against the north and south walls, glass in a copper frame. The south cell is broken open; something got out.
    for cz, broken in ((1, False), (7, True)):
        for x in range(5, 10):
            for z in range(cz, cz + 3):
                for y in (1, 2, 3):
                    edge = x in (5, 9) or z in (cz, cz + 2)
                    corner = x in (5, 9) and z in (cz, cz + 2)
                    if corner: state = "minecraft:waxed_exposed_cut_copper"
                    elif edge: state = "minecraft:light_blue_stained_glass"
                    else: state = "minecraft:air"
                    if broken and edge and not corner and (x == 5 or (z == cz and x in (6, 7))) and y <= 2: state = "minecraft:air"
                    p.set(x, y, z, state)
                corner = x in (5, 9) and z in (cz, cz + 2)
                p.set(x, 4, z, "minecraft:waxed_exposed_cut_copper" if corner else "minecraft:light_blue_stained_glass"
                      if x in (5, 9) or z in (cz, cz + 2) else "minecraft:iron_bars")
        p.set(7, 1, cz + 1, "minecraft:water_cauldron[level=2]" if not broken else "minecraft:cauldron")
    # The ooze trail from the broken cell to the door, and glass on the floor.
    for x, z in ((5, 7), (4, 6), (3, 6), (2, 5), (1, 5), (4, 7), (3, 5)):
        p.set(x, 1, z, p.pick("minecraft:purple_carpet", "minecraft:magenta_carpet", "minecraft:purple_carpet"))
    # Hazard stripes in front of both cells, the observation desk by the door, the specimen locker between the cells.
    hazard(p, 0, [(x, 4) for x in range(5, 10)] + [(x, 6) for x in range(5, 10)])
    p.set(1, 1, 2, "minecraft:gray_concrete"); p.set(1, 2, 2, "minecraft:tinted_glass"); p.set(2, 1, 2, "minecraft:gray_concrete")
    p.set(2, 2, 2, "minecraft:lectern[facing=south,has_book=false,powered=false]")
    p.container(9, 1, 5, "specimen", chest("west"))
    sign(p, 4, 3, 1, "south", ["CELL A", "Subject stable.", "Feed at 08:00.", ""])
    sign(p, 4, 3, 9, "north", ["CELL B", "Subject: unknown.", "It changes shape.", "DO NOT TOUCH."])
    cobwebs(p, 3, 1, 3, 3, 4, 4, 7)
    return p


def core():
    p = Piece("core", 15, 7, 13, 401)
    p.box(0, 0, 0, 14, 6, 12, "minecraft:white_concrete", "minecraft:smooth_stone", CEILING)
    facility(p, 0, 0, 0, 14, 6, 12, "red")
    west_door(p, 13, 6)
    pokeball_emblem(p, 7.5, 6.5, 4.5)
    bulbs(p, 6, ((3, 3), (11, 3), (3, 9), (11, 9)), dead=0.5)
    # The Resonance pod: a copper ring, a glass column, the glowing core and the coil above it.
    for x in range(6, 9):
        for z in range(5, 8):
            ring = x != 7 or z != 6
            p.set(x, 1, z, "minecraft:waxed_oxidized_cut_copper" if ring else "minecraft:sea_lantern")
            for y in (2, 3): p.set(x, y, z, "minecraft:glass" if ring else "minecraft:air")
            p.set(x, 4, z, "minecraft:waxed_copper_block" if ring else "minecraft:waxed_copper_grate")
    p.set(7, 2, 6, "minecraft:end_rod[facing=up]"); p.set(7, 3, 6, "minecraft:end_rod[facing=up]")
    p.set(7, 5, 6, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for x in range(9, 13): p.set(x, 4, 6, pipe("east"))           # the feed from the pod to the terminal
    # The research terminal on the east wall: a console, screens lit from inside the wall, the terminal chest in front.
    for z in range(3, 10):
        p.set(13, 1, z, "minecraft:polished_blackstone_bricks")
        for y in (2, 3):
            lit = z in (4, 5, 7, 8) and (y == 2 or z in (5, 7))
            p.set(14, y, z, "minecraft:sea_lantern" if lit else "minecraft:white_concrete")
            p.set(13, y, z, ("minecraft:light_blue_stained_glass" if lit else "minecraft:tinted_glass") if z != 6 else "minecraft:polished_blackstone")
        p.set(13, 4, z, "minecraft:polished_deepslate")
    p.set(13, 2, 6, "minecraft:red_stained_glass"); p.set(14, 2, 6, "minecraft:sea_lantern")       # the alarm, still showing red
    p.set(12, 1, 5, "minecraft:lectern[facing=west,has_book=false,powered=false]")
    p.container(12, 1, 6, "terminal", chest("west"))
    p.set(12, 1, 7, "minecraft:lever[face=floor,facing=west,powered=false]")
    sign(p, 12, 3, 6, "west", ["LOG 114", "Surge at 03:12.", "Every Magnemite", "came to us."])
    # Benches on the north and south walls, a supply crate, and a cave-in in the north-west corner.
    for z in (1, 11):
        for x in range(4, 11):
            p.set(x, 1, z, "minecraft:gray_concrete")
        p.set(5, 2, z, "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]")
        p.set(8, 2, z, lantern(False)); p.set(9, 2, z, "minecraft:flower_pot")
    p.container(1, 1, 11, "supply", BARREL)
    cave_in(p, 6, 2, 2, 3, 3)
    cobwebs(p, 5, 1, 2, 1, 13, 5, 11)
    return p




PIECES = [hut(), hub(), hall("hall", 501), hall("hall_webbed", 502, flooded=True), storage(), dorm(), server_room(), containment(), core()]


# ---------------------------------------------------------------- json data
def pool(name, entries):
    return {"fallback": "minecraft:empty",
            "elements": [{"weight": w, "element": {"element_type": "minecraft:single_pool_element", "location": NS + ":laboratory/" + piece,
                                                     "projection": "rigid", "processors": NS + ":laboratory_decay"}} for piece, w in entries]}


def item(name, weight, lo=1, hi=1):
    entry = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1: entry["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    return entry


def filler(rolls_lo, rolls_hi, entries):
    return {"type": "minecraft:chest", "random_sequence": NS + ":chests/laboratory",
            "pools": [{"rolls": {"type": "minecraft:uniform", "min": rolls_lo, "max": rolls_hi}, "entries": entries}]}


JSON = {
    "worldgen/structure/laboratory.json": {
        "type": "minecraft:jigsaw", "biomes": "#" + NS + ":has_structure/laboratory", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging",
        "spawn_overrides": {}, "terrain_adaptation": "none", "start_pool": NS + ":laboratory/start", "size": 5,
        "start_height": {"absolute": -(SHAFT_DEPTH)}, "project_start_to_heightmap": "WORLD_SURFACE_WG",
        "max_distance_from_center": 80, "use_expansion_hack": False},
    "worldgen/structure_set/laboratory.json": {
        "structures": [{"structure": NS + ":laboratory", "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 48, "separation": 16, "salt": 1120334291}},
    "worldgen/template_pool/laboratory/start.json": pool("start", [("hut", 1)]),
    "worldgen/template_pool/laboratory/hub.json": pool("hub", [("hub", 1)]),
    "worldgen/template_pool/laboratory/halls.json": pool("halls", [("hall", 3), ("hall_webbed", 1)]),
    "worldgen/template_pool/laboratory/rooms.json": pool("rooms", [("storage", 3), ("dorm", 2), ("server_room", 2), ("containment", 2)]),
    "worldgen/template_pool/laboratory/core.json": pool("core", [("core", 1)]),
    "worldgen/processor_list/laboratory_decay.json": {"processors": [{"processor_type": "minecraft:rule", "rules": [
        {"input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:stone_bricks", "probability": 0.2},
         "location_predicate": {"predicate_type": "minecraft:always_true"}, "output_state": {"Name": "minecraft:cracked_stone_bricks"}},
        {"input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:white_concrete", "probability": 0.12},
         "location_predicate": {"predicate_type": "minecraft:always_true"}, "output_state": {"Name": "minecraft:light_gray_concrete"}},
        {"input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:polished_andesite", "probability": 0.1},
         "location_predicate": {"predicate_type": "minecraft:always_true"}, "output_state": {"Name": "minecraft:gravel"}},
        {"input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:glass", "probability": 0.25},
         "location_predicate": {"predicate_type": "minecraft:always_true"}, "output_state": {"Name": "minecraft:air"}}]}]},
    "tags/worldgen/biome/has_structure/laboratory.json": {"replace": False, "values": [
        "#minecraft:is_forest", "#minecraft:is_taiga", "#minecraft:is_jungle", "#minecraft:is_savanna", "#minecraft:is_badlands",
        "minecraft:plains", "minecraft:sunflower_plains", "minecraft:desert", "minecraft:snowy_plains", "minecraft:meadow", "minecraft:swamp"]},
    # Marker tables: empty on purpose. The mod pays a search itself; a hopper or an explosion that unpacks one gets nothing.
    "loot_table/laboratory/supply.json": {"type": "minecraft:chest", "pools": []},
    "loot_table/laboratory/specimen.json": {"type": "minecraft:chest", "pools": []},
    "loot_table/laboratory/terminal.json": {"type": "minecraft:chest", "pools": []},
    "loot_table/chests/laboratory/supply.json": filler(1, 3, [
        item("minecraft:iron_ingot", 10, 1, 3), item("minecraft:redstone", 10, 2, 6), item("minecraft:copper_ingot", 8, 2, 5),
        item("minecraft:paper", 8, 1, 4), item("minecraft:glass_bottle", 6, 1, 3), item("minecraft:glowstone_dust", 4, 1, 3),
        item("cobblemon:poke_ball", 6, 1, 3), item("cobblemon:potion", 5), item("cobblemon:exp_candy_s", 3)]),
    "loot_table/chests/laboratory/specimen.json": filler(1, 2, [
        item("cobblemon:great_ball", 8, 1, 2), item("cobblemon:super_potion", 6), item("cobblemon:ether", 4), item("cobblemon:exp_candy_m", 4),
        item("minecraft:slime_ball", 6, 1, 3), item("minecraft:experience_bottle", 4, 1, 3), item("cobblemon:thunder_stone", 1)]),
    "loot_table/chests/laboratory/terminal.json": filler(2, 3, [
        item("cobblemon:ultra_ball", 6, 1, 2), item("cobblemon:rare_candy", 3), item("cobblemon:exp_candy_m", 6, 1, 2),
        item("cobblemon:upgrade", 2), item("cobblemon:dubious_disc", 1), item("cobblemon:electirizer", 1), item("cobblemon:magnet", 2),
        item("cobblemon:metal_coat", 2), item("cobblemon:link_cable", 1), item("minecraft:diamond", 2), item("minecraft:experience_bottle", 6, 2, 5)]),
}


def guard(pid, species, level, weight):
    return {"id": "ascensionlib-laboratory-" + pid, "pokemon": species, "type": "pokemon", "spawnablePositionType": "grounded",
            "bucket": "common", "level": level, "weight": weight,
            # The structures condition covers the lab's whole area, surface included (seen live 2026-11-20: 16 of 36 Pokemon there were lab
            # species on the grass). No sky and little sky light keeps them in the rooms (and in any cave under the area).
            "condition": {"structures": [NS + ":laboratory"], "canSeeSky": False, "maxSkyLight": 10}}


JSON["spawn_pool_world/laboratory.json"] = {"enabled": True, "neededInstalledMods": [], "neededUninstalledMods": [], "spawns": [
    guard("porygon", "porygon", "18-35", 500.0), guard("magnemite", "magnemite", "15-32", 900.0), guard("voltorb", "voltorb", "15-32", 900.0),
    guard("klink", "klink", "15-32", 700.0), guard("ditto", "ditto", "18-35", 300.0), guard("magneton", "magneton", "30-40", 120.0)]}


def write(path, data):
    full = os.path.join(ROOT, *path.split("/"))
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "wb") as out: out.write(data)


def main():
    for piece in PIECES:
        if piece.name != "hut":   # the hut stands on the surface and keeps the terrain round it; every room below must be sealed
            sx, sy, sz = piece.size
            holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
            assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
        write("structure/laboratory/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    for path, data in JSON.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    containers = {p.name: sum(1 for st, n in p.cells.values() if n and "LootTable" in n) for p in PIECES}
    print("wrote", len(PIECES), "templates and", len(JSON), "json files; containers per piece:", containers)


if __name__ == "__main__":
    sys.exit(main())
