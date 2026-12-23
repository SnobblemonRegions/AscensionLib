"""The Meridian Gate (docs/EXPEDITIONS-DESIGN.md): templates, pools, structure, marker tables and trainers. Run: python tools/expeditions/meridian_gate.py
Front (the way in) is z = 0. Local y 7 is the Nether's lava sea. [--grid FILE] also saves the build for the picture tool."""
import json
import pathlib
import sys
from collections import deque

import numpy as np

HERE = pathlib.Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "structures")]
from nbt import Byte                                                   # noqa: E402
import loot                                                            # noqa: E402
from shapes import Vox                                                 # noqa: E402

RES = HERE.parents[1] / "ascensionlib/src/main/resources/data/ascensionlib"
NAME = "meridian_gate"
SX, SY, SZ = 112, 76, 92
LAVA = 7
CX, CY, CZ = 56, 42, 52                                                # the ring
DS = ["deepslate_tiles", "deepslate_bricks", "polished_deepslate", "cracked_deepslate_tiles", "polished_deepslate"]
CU = ["weathered_cut_copper", "oxidized_cut_copper", "exposed_cut_copper", "oxidized_cut_copper"]
TU = ["tuff_bricks", "polished_tuff", "tuff_bricks", "tuff"]
WHITE = ["smooth_quartz", "quartz_block", "quartz_bricks", "calcite", "bone_block"]
ROCK = ["netherrack", "blackstone", "netherrack", "basalt", "crimson_nylium"]
BULB = "waxed_copper_bulb[lit=true,powered=false]"
GEN = {"west": (18, 57), "east": (94, 57)}
START = (56, 10, 4)                                                    # where a player comes in: the pier's head

used = {}                                                              # thing -> cells that carry it


def pol(cx, cz, r, deg):
    t = np.radians(deg)
    return cx + r * np.cos(t), cz + r * np.sin(t)


def thing(v, x, y, z, kind, block):
    """A working block: a container with one of the empty marker tables."""
    v.one(x, y, z, block)
    entity = {"crafter": "minecraft:crafter", "chest": "minecraft:chest", "barrel": "minecraft:barrel"}[block.partition("[")[0]]
    v.ents[(x, y, z)] = {"id": entity, "LootTable": f"ascensionlib:expedition/{NAME}/{kind}"}
    used.setdefault(kind, []).append((x, y, z))


def sign(v, x, y, z, lines, rotation):
    """A waxed, glowing standing sign, the same on both sides."""
    lines = (list(lines) + [""] * 4)[:4]
    side = lambda: {"messages": [json.dumps(line) for line in lines], "color": "light_blue", "has_glowing_text": Byte(1)}
    v.one(x, y, z, f"dark_oak_sign[rotation={rotation},waterlogged=false]")
    v.ents[(x, y, z)] = {"id": "minecraft:sign", "front_text": side(), "back_text": side(), "is_waxed": Byte(1)}


def console(v, x, y, z, kind, facing, lines):
    """Everything a player can use looks the same: a machine with a glowing sign on it and a lit tile before it. facing: the side its user stands on."""
    dx, dz = {"south": (0, 1), "north": (0, -1), "east": (1, 0), "west": (-1, 0)}[facing]
    v.one(x + dx, y - 1, z + dz, BULB)
    thing(v, x, y, z, kind, f"crafter[crafting=false,orientation={facing}_up,triggered=false]")
    sign(v, x, y + 1, z, lines, {"south": 0, "west": 4, "north": 8, "east": 12}[facing])


def road(v, x0, x1, z0, z1, heights, along, seed, clear=5):
    """A walkable way: solid under foot, clear above. heights: {coordinate along the way: floor height}; every rise of one becomes a stair."""
    for c, h in heights.items():
        m = v.box(c, 0, z0, c, h, z1) if along == "x" else v.box(x0, 0, c, x1, h, c)
        v.paint(m & (v.Y > max(0, h - 5)), TU, 4, 0.5, seed)
        v.put((v.box(c, h + 1, z0, c, h + clear, z1) if along == "x" else v.box(x0, h + 1, c, x1, h + clear, c)), "air")
    for c, h in heights.items():
        for n, d in ((c - 1, -1), (c + 1, 1)):
            if heights.get(n) == h - 1:
                face = {("x", -1): "east", ("x", 1): "west", ("z", -1): "south", ("z", 1): "north"}[(along, d)]
                m = v.box(c, h, z0, c, h, z1) if along == "x" else v.box(x0, h, c, x1, h, c)
                v.put(m, f"polished_tuff_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]")


def ramp(points):
    """{c: height} through (c, height) corners, a step at a time."""
    out = {}
    for (a, ha), (b, hb) in zip(points, points[1:]):
        n = abs(b - a)
        for i in range(n + 1):
            out[a + (1 if b > a else -1) * i] = int(round(ha + (hb - ha) * i / max(n, 1)))
    return out


def cavern(v):
    """A wide low cavern. Its rock shell keeps the lava sea and the Nether's own caves out, except where the ways in are."""
    n = v.noise(13, 60, 3)
    ry = np.where(v.Y < 38, 58, 38)
    d = np.sqrt(((v.X - 56) / 55) ** 2 + ((v.Y - 38) / ry) ** 2 + ((v.Z - 46) / 45) ** 2) + (n - 0.5) * 0.26
    air = (d < 1) & v.box(5, 3, 5, SX - 6, SY - 5, SZ - 6)               # room for the shell on every side, or the Nether's lava runs in
    wob = (n - 0.5) * 6
    air |= (v.Z <= 18) & (((v.X - 56) / (19 + wob)) ** 2 + ((v.Y - 9) / (25 + wob)) ** 2 < 1) & (v.Y >= 3)         # the front: open to the lava sea
    air |= (((v.Z - 17.5) / (7 + wob / 2)) ** 2 + ((v.Y - 7) / (13 + wob / 2)) ** 2 < 1) & (v.Y >= 4) & (v.Y <= 24)        # the causeways' tunnels
    shell = v.grow(air, 3) & ~air
    v.paint(shell, ROCK, 9, 0.35, 61)
    v.put(air, "air")
    v.put(air & (v.Y <= LAVA), "lava")
    r = np.random.default_rng(20)
    for _ in range(36):                                                # stalactites, none over the front where they would hide the ring
        x, z = r.integers(6, SX - 6), r.integers(6, SZ - 6)
        col = np.where(air[x, :, z])[0]
        if not len(col) or col[-1] < 38 or abs(x - 56) < 26 and z < 60:
            continue
        top, ln, w = col[-1] + 1, r.integers(5, 13), r.uniform(1.4, 3.0)
        v.paint((v.Y <= top) & (v.Y >= top - ln) & (v.rad(x, z) <= w * (1 - (top - v.Y) / (ln + 1))) & air, ROCK, 5, 0.4, 62)
        if r.random() < 0.4:
            v.one(x, top - ln - 1, z, "shroomlight")
    return air


def build():
    v = Vox(SX, SY, SZ, 15)
    cavern(v)
    # ---- the headland
    edge = 26 + (v.noise(12, 5, 3)[:, 0:1, :] - 0.5) * 12
    land = (v.Z >= edge) & (v.Y <= 14 + (v.noise(9, 6)[:, 0:1, :] - 0.5) * 3 + np.clip((v.Z - 64) / 4, 0, 9)) & (v.a >= 0)
    v.paint(land, ["blackstone", "basalt", "blackstone", "netherrack", "gilded_blackstone"], 6, 0.35, 1)
    v.paint(v.top(land), ["blackstone", "crimson_nylium", "netherrack", "crimson_nylium", "blackstone"], 6, 0.35, 2)
    # ---- the dais: four steps up to the ring
    for i, (hw, y, z0) in enumerate(((27, 13, 29), (24, 15, 36), (21, 17, 38), (18, 19, 40))):
        m = v.box(CX - hw, 0 if i == 0 else y - 2, z0, CX + hw, y, CZ + 11 - i)
        v.paint(m, DS, 5, 0.45, 3 + i)
        v.paint(v.top(m), ["polished_deepslate", "deepslate_tiles", "polished_tuff"], 4, 0.5, 8)
        v.paint(v.top(m) & ((abs(v.X - CX) > hw - 1) | (v.Z == z0)), CU, 4, 0.5, 9)
        v.put(v.top(m) & (abs(v.X - CX) == hw) & ((v.Z - z0) % 5 == 2), BULB)                    # its edges are lit, or it is a black slab at night
    v.put(v.box(CX - 18, 20, 40, CX + 18, 28, CZ + 8), "air")
    # ---- the pier, with a Poke Ball in its floor
    pier = v.box(CX - 8, 0, 2, CX + 8, 9, 27)
    v.paint(pier, DS, 4, 0.5, 12)
    v.put(v.box(CX - 8, 10, 2, CX + 8, 16, 27), "air")
    v.paint(v.top(pier) & (abs(v.X - CX) == 8), CU, 4, 0.5, 14)
    v.pokeball_disc(CX, 17, 7, 9, ["red_nether_bricks", "red_concrete"], ["smooth_quartz", "quartz_bricks", "calcite"], ["polished_deepslate", "black_concrete"], ["sea_lantern"])
    for z in (5, 26):
        for x in (CX - 9, CX + 9):
            v.paint(v.box(x, 3, z, x, 16, z), ["polished_deepslate"], 3, 0, 13)
            v.paint(v.box(x - 1, 15, z - 1, x + 1, 17, z + 1), CU, 3, 0.5, 14)
            for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                v.one(x + dx, 16, z + dz, BULB)
    # ---- the ring
    ang = np.degrees(np.arctan2(v.Y - CY, v.X - CX)) % 360
    q = np.hypot(v.X - CX, v.Y - CY)
    gap = (ang > 24) & (ang < 62)
    ring = (np.maximum(abs(q - 24), abs(v.Z - CZ)) <= 3.3) & ~gap
    ring &= ~(((ang > 15) & (ang <= 24) | (ang >= 62) & (ang < 71)) & (v.noise(3, 14) > 0.45))
    v.paint(ring, DS, 5, 0.45, 15)
    clamp = (np.maximum(abs(q - 24), abs(v.Z - CZ)) <= 4.6) & ((ang + 5.5) % 30 < 11) & ~((ang > 10) & (ang < 76)) & (v.Y > 21)
    v.paint(clamp, CU, 4, 0.5, 16)
    v.put(clamp & (abs((ang + 5.5) % 30 - 5.5) < 1.6) & (abs(v.Z - CZ) > 3.6) & (abs(q - 24) < 2.6), BULB)
    v.put(ring & (q < 21.8) & (abs(v.Z - CZ) <= 1.4), "sea_lantern")
    v.put(ring & (q < 21.6) & (abs(v.Z - CZ) <= 2.4) & ((ang * 2) % 20 < 9), "cyan_stained_glass")
    v.paint(ring & (abs(v.Z - CZ) > 2.6) & (abs(q - 24) < 0.9), ["crying_obsidian", "obsidian", "crying_obsidian"], 3, 0.5, 17)
    v.paint(v.box(CX - 9, 16, CZ - 3, CX + 9, 21, CZ + 5) & (q > 20.6), DS, 4, 0.5, 18)
    sw = np.sin(np.radians(ang) * 3 + np.log(q + 1) * 5.2)               # the torn membrane: a spiral of glass
    mem = (q <= 20.8) & (abs(v.Z - CZ) <= 0.5) & (v.noise(5, 19) + 0.16 * sw - 0.012 * (20 - q) > 0.36) & ~((ang > 10) & (ang < 78) & (q > 8 + 8 * v.noise(4, 23)))
    v.paint(mem, ["purple_stained_glass", "magenta_stained_glass", "purple_stained_glass", "pink_stained_glass"], 5, 0.4, 20, value=(sw + 1) / 2)
    v.put(mem & (sw > 0.72), "pearlescent_froglight[axis=z]")
    v.put(mem & (sw < -0.75), "crying_obsidian")
    # what the gap threw out, hanging in the air
    for i, (x, y, z, q0) in enumerate(((79, 57, 49, 3.6), (84, 63, 44, 2.9), (76, 65, 53, 2.6), (90, 56, 40, 2.2), (87, 67, 50, 2.0), (95, 60, 38, 1.7), (82, 50, 40, 1.6), (97, 50, 44, 1.5))):
        m = v.ell((x, y, z), (q0 * 1.25, q0 * 0.9, q0)) & ((i == 1) | ((v.X + v.Y + v.Z) % 5 != 0))
        v.paint(m, DS + CU[:2] + ["crying_obsidian"], 2.5, 0.5, 21 + i)
    # ---- the generators and their cables
    for s, (gx, gz) in ((-1, GEN["west"]), (1, GEN["east"])):
        base = v.cyl(gx, gz, 10.3, 0, 17)
        v.paint(base, DS, 4, 0.5, 30)
        v.paint(v.top(base) & (v.rad(gx, gz) > 9.2), CU, 4, 0.5, 9)
        v.put(v.cyl(gx, gz, 10.3, 18, 26), "air")
        v.put(v.cyl(gx, gz, 4.2, 18, 33), "cyan_stained_glass")
        v.put(v.cyl(gx, gz, 2.4, 18, 33), "sea_lantern" if s < 0 else "crying_obsidian")
        for y in (18, 22, 26, 30, 34):
            v.paint(v.ring(gx, gz, 3.4, 6.4 if y in (18, 34) else 5.4, y, y + (1 if y in (18, 34) else 0)), CU, 3, 0.5, 31)
        for a in range(0, 360, 60):
            x, z = pol(gx, gz, 5.8, a)
            v.paint(v.box(round(x), 18, round(z), round(x), 35, round(z)), ["polished_deepslate"], 3, 0, 32)
        v.paint(v.cyl(gx, gz, 5.6, 36, 37) | v.cyl(gx, gz, 3.2, 38, 40), DS, 3, 0.5, 33)
        for y in range(41, 47):
            v.one(gx, y, gz, "lightning_rod[facing=up,powered=false,waterlogged=false]" if y == 46 else "polished_deepslate_wall")
        for dz, up in ((0, 5), (3, 9), (6, 4)):
            v.paint(v.tube([(gx - s * 6, 20, gz + dz - 3), (gx - s * 11, 17 + up * 0.4, gz + dz - 2), (CX + s * 21, 16, CZ + dz + 1), (CX + s * 17, 24, CZ + dz * 0.6)], 1.15),
                    ["black_concrete", "gray_concrete", "polished_deepslate"], 4, 0.4, 34)
    # ---- the control bunker
    v.paint(v.box(10, 8, 28, 28, 23, 40), TU, 4, 0.5, 40)
    v.put(v.box(12, 16, 30, 26, 21, 38), "air")
    v.paint(v.box(12, 15, 30, 26, 15, 38), ["polished_deepslate", "deepslate_tiles"], 4, 0.5, 43)
    v.paint(v.box(9, 22, 27, 29, 24, 41), DS, 4, 0.5, 41)
    v.paint(v.box(9, 24, 27, 29, 24, 41), CU, 4, 0.5, 42)
    v.put((v.box(12, 18, 28, 26, 20, 28) | v.box(28, 18, 36, 28, 20, 38)) & ((v.X + v.Z) % 5 != 0), "light_blue_stained_glass")
    for x in (14, 19, 24):
        v.one(x, 21, 34, BULB)
    v.put(v.box(27, 16, 31, 28, 18, 34), "air")
    v.put(v.box(27, 15, 31, 28, 15, 34), "polished_deepslate")
    v.pokeball((19, 29, 34), 4, ["red_concrete", "red_nether_bricks"], WHITE, ["black_concrete"], ["sea_lantern"], axis=(0.5, 0, -1))
    # ---- the forest creeping in
    for x, z, h in ((33, 74, 13), (46, 78, 11), (70, 78, 10), (82, 74, 13), (103, 40, 9), (92, 36, 8)):
        y0 = int(np.where(land[x, :, z])[0].max()) + 1 if land[x, :, z].any() else 14
        v.put(v.box(x, y0, z, x, y0 + h, z), "crimson_stem[axis=y]")
        cap = v.ell((x, y0 + h, z), (4.6, 3.0, 4.6)) & (v.Y >= y0 + h - 1)
        v.put(cap & ~v.solid() & (v.a >= 0), "nether_wart_block")
        v.put(v.rand(cap & (v.a >= 0), 0.07, x), "shroomlight")
    v.on_top(land & (v.Y > 9), 0.10, ["crimson_roots", "crimson_fungus", "crimson_roots", "nether_sprouts"], 5)
    ways(v)
    things(v)
    return v


def ways(v):
    """Every road of the place. They come last, so nothing stands in them."""
    for x0, x1, s in ((0, CX - 9, 50), (CX + 9, SX - 1, 51)):            # the causeways: from the rock on either side to the pier
        road(v, 0, 0, 16, 19, {x: 9 for x in range(x0, x1 + 1)}, "x", s, 6)
        for x in range(x0 + 4, x1, 8):
            for z in (15, 20):
                v.paint(v.box(x, 3, z, x, 10, z), ["polished_deepslate"], 3, 0, 13)
                v.one(x, 11, z, "polished_deepslate_wall")
                v.one(x, 12, z, "soul_lantern[hanging=false,waterlogged=false]")
    road(v, CX - 7, CX + 7, 0, 0, ramp([(24, 9), (25, 9), (29, 13), (33, 13), (34, 13), (40, 19)]), "z", 10, 7)      # the great stair, with a landing
    for z in range(25, 41):
        h = ramp([(25, 9), (29, 13), (34, 13), (40, 19)])[z]
        for x in (CX - 8, CX + 8):
            if not 30 <= z <= 33:
                v.paint(v.box(x, 0, z, x, h + 1, z), CU, 4, 0.5, 11)
                if z in (26, 28, 35, 37, 39):
                    v.one(x, h + 1, z, BULB)                                  # lights up both rails, leading the eye to the console
            else:
                v.put(v.box(x, 14, z, x, 18, z), "air")
    west = ramp([(CX - 9, 13), (36, 13), (34, 15), (29, 15)])           # the terrace, up to the bunker's door
    for mirror in (False, True):
        m = (lambda c: SX - c) if mirror else (lambda c: c)
        flip = lambda d: {m(c): h for c, h in d.items()}
        road(v, 0, 0, 30, 33, flip(west), "x", 52, 6)
        a, b = sorted((m(30), m(33)))
        road(v, a, b, 0, 0, {z: 15 for z in range(30, 47)}, "z", 53, 6)
        road(v, 0, 0, 43, 46, flip(ramp([(33, 15), (26, 15), (24, 17), (12, 17)])), "x", 54, 6)
        gx, gz = GEN["east" if mirror else "west"]
        v.put(v.box(gx - 4, 17, 46, gx + 4, 17, 48), "polished_deepslate")
        v.put(v.box(gx - 4, 18, 46, gx + 4, 22, 49), "air")
        for x, z in ((40, 29), (m(29) if mirror else 34, 42), (34, 47), (22, 42)):      # lamps along the way
            x = m(x) if x != m(29) or not mirror else x
            y = 13 if z == 29 else 15 if z != 42 or x in (34, m(34)) else 17
            v.paint(v.box(x, 0, z, x, y + 1, z), ["polished_deepslate"], 3, 0, 13)
            v.one(x, y + 2, z, "polished_deepslate_wall")
            v.one(x, y + 3, z, "soul_lantern[hanging=false,waterlogged=false]")


def pad(v, x0, x1, z0, z1, y):
    v.paint(v.box(x0, max(0, y - 4), z0, x1, y, z1), ["polished_deepslate", "deepslate_tiles"], 4, 0.5, 60)
    v.put(v.box(x0, y + 1, z0, x1, y + 4, z1), "air")


def things(v):
    # ---- guidance, then the steps in their order
    for x, s in ((CX - 5, "west"), (CX + 5, "east")):
        console(v, x, 10, 24, "briefing", "north", ["MERIDIAN GATE", "Site briefing", "", "Right-click"])
    for name, (gx, gz) in GEN.items():
        console(v, gx, 18, gz - 7, "generator_" + name, "north", ["GENERATOR", name.upper(), "", "Right-click"])
    for i, (x, y, z, facing) in enumerate(((CX + 6, 10, 6, "west"), (42, 14, 34, "north"), (70, 14, 34, "north"), (34, 16, 38, "west")), 1):
        if i == 4:
            pad(v, 34, 35, 37, 39, 15)
        console(v, x, y, z, f"symbol_{i}", facing, ["SURVEY POST", str(i), "", "Right-click"])
    console(v, CX, 20, CZ - 4, "console", "north", ["GATE CONSOLE", "", "", "Right-click"])
    thing(v, 12, 16, 34, "vault", "chest[facing=east,type=single,waterlogged=false]")
    v.paint(v.box(12, 16, 32, 12, 18, 33) | v.box(12, 16, 35, 12, 18, 36) | v.box(12, 18, 34, 12, 18, 34), CU, 3, 0.5, 44)
    v.one(12, 19, 34, BULB)
    sign(v, 13, 16, 32, ["VAULT", "Director's", "clearance only"], 12)
    # the bunker's desks and shelves, with a Poke Ball on the floor
    v.pokeball_disc(19, 34, 3, 15, ["red_concrete"], ["smooth_quartz"], ["black_concrete"], ["sea_lantern"])
    for x in (15, 16, 17, 21, 22, 23):
        v.one(x, 16, 38, "polished_deepslate_slab[type=top,waterlogged=false]")
        v.one(x, 17, 38, "black_stained_glass" if x % 3 else "cyan_stained_glass")
        v.one(x, 18, 38, "black_stained_glass" if (x + 1) % 3 else "cyan_stained_glass")
    for x in (13, 14, 15, 16, 22):
        v.put(v.box(x, 16, 30, x, 17, 30), "bookshelf" if x != 15 else "chiseled_copper")
    v.one(18, 16, 30, "lectern[facing=south,has_book=false,powered=false]")
    v.one(20, 16, 30, "cauldron")
    for z in (41, 44):                                                   # and lights in the floor on the way to it
        for x in (CX - 5, CX + 5):
            v.one(x, 19, z, BULB)
    # the gate console between two pylons
    for x in (CX - 2, CX + 2):
        v.paint(v.box(x, 20, CZ - 4, x, 21, CZ - 4), CU, 3, 0.5, 47)
        v.one(x, 22, CZ - 4, BULB)
    # ---- the chests on the way
    for x, y, z in ((CX - 6, 10, 6), (25, 16, 30), (19, 16, 38), (78, 14, 34), (GEN["west"][0] - 8, 18, 57), (GEN["east"][0] + 8, 18, 57)):
        thing(v, x, y, z, "supply", "barrel[facing=up,open=false]")
    # ---- the hidden ones: on the wreck in the air, under the pier, behind the west generator
    thing(v, 84, 66, 44, "secret_ring", "chest[facing=north,type=single,waterlogged=false]")
    v.put(v.box(50, 4, 21, 54, 8, 24), "air")
    v.paint(v.box(49, 2, 20, 55, 3, 25) | v.box(49, 4, 20, 55, 8, 25) & ~v.box(50, 4, 21, 54, 8, 24), DS, 3, 0.5, 45)
    v.one(50, 9, 22, "waxed_oxidized_copper_trapdoor[facing=east,half=top,open=false,powered=false,waterlogged=false]")
    for y in range(4, 9):
        v.one(50, y, 22, "ladder[facing=east,waterlogged=false]")
    v.one(54, 7, 24, "soul_lantern[hanging=false,waterlogged=false]")
    v.one(54, 6, 24, "polished_deepslate_wall")
    v.put(v.box(54, 4, 24, 54, 5, 24), "polished_deepslate")
    thing(v, 54, 4, 22, "secret_pier", "chest[facing=west,type=single,waterlogged=false]")
    gx, gz = GEN["west"]
    v.paint(v.box(gx - 4, 12, gz + 9, gx + 4, 23, gz + 15), ROCK[:4], 4, 0.5, 46)
    v.put(v.box(gx - 1, 18, gz + 9, gx + 1, 20, gz + 13), "air")
    v.put(v.box(gx - 1, 18, gz + 9, gx + 1, 20, gz + 9), "weeping_vines_plant")
    v.one(gx + 1, 18, gz + 12, "shroomlight")
    thing(v, gx, 18, gz + 13, "secret_generator", "chest[facing=north,type=single,waterlogged=false]")
    # ---- the trainers: light blocks (Garrison.markerFor, MeridianGate.postFor)
    for (x, y, z), level in (((GEN["west"][0] + 3, 18, 48), 2), ((GEN["east"][0] - 3, 18, 48), 4), ((CX, 20, 44), 3),
                             ((CX - 13, 14, 32), 5), ((CX + 13, 14, 32), 5), ((30, 16, 36), 1), ((CX, 10, 12), 1)):
        assert v.get(x, y, z) == "air" and v.get(x, y + 1, z) == "air", (x, y, z, v.get(x, y, z), v.get(x, y + 1, z))
        v.one(x, y, z, f"light[level={level},waterlogged=false]")
        used.setdefault("trainer", []).append((x, y, z))


OPEN = ("air", "light", "crimson_roots", "crimson_fungus", "nether_sprouts", "weeping_vines_plant", "ladder", "dark_oak_sign")


def check(v):
    """Walks the place as a player on foot would (one block up, three down) and says whether every working block and trainer can be reached."""
    kinds = [p.partition("[")[0] for p in v.pal]
    free = np.array([k in OPEN for k in kinds] + [False])
    ladder = np.array([k in ("ladder", "waxed_oxidized_copper_trapdoor") for k in kinds] + [False])
    hot = np.array([k == "lava" for k in kinds] + [False])
    f, lad = free[v.a] | ladder[v.a], ladder[v.a]
    ground = ~f & ~hot[v.a] & (v.a >= 0)
    ok = lambda x, y, z: f[x, y, z] and f[x, y + 1, z] and (ground[x, y - 1, z] or lad[x, y, z] or lad[x, y - 1, z])
    assert ok(*START), "the way in is blocked"
    seen, todo = {START}, deque([START])
    while todo:
        x, y, z = todo.popleft()
        steps = [(x + a, y + b, z + c) for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1)) for b in (1, 0, -1, -2, -3)] + ([(x, y + 1, z), (x, y - 1, z)] if lad[x, y, z] or lad[x, y - 1, z] else [])
        for n in steps:
            if n in seen or not (0 <= n[0] < SX and 1 <= n[1] < SY - 1 and 0 <= n[2] < SZ) or not ok(*n):
                continue
            if n[1] > y and not f[x, y + 2, z] or n[1] < y and not f[n[0], y + 1, n[2]] and (n[0], n[2]) != (x, z):
                continue
            seen.add(n)
            todo.append(n)
    reach = lambda c, r: any((x, y, z) in seen for x in range(c[0] - r, c[0] + r + 1) for y in range(c[1] - 2, c[1] + 2) for z in range(c[2] - r, c[2] + r + 1) if (x, y, z) != c)
    lost = [(k, c) for k, cells in used.items() for c in cells if not (c in seen if k == "trainer" else reach(c, 2))]
    for x in (0, SX - 1):
        if (x, 10, 17) not in seen:
            lost.append(("causeway", (x, 10, 17)))
    return seen, lost


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def data():
    for old in (RES / "loot_table/expedition" / NAME).glob("*.json"):
        old.unlink()
    for kind in used:
        if kind != "trainer":
            write_json(RES / f"loot_table/expedition/{NAME}/{kind}.json", {"type": "minecraft:chest", "pools": []})
    for path, table in loot.tables(NAME).items():
        write_json(RES / "loot_table" / path, table)
    write_json(RES / f"worldgen/structure/{NAME}.json", {
        "type": "minecraft:jigsaw", "biomes": f"#ascensionlib:has_structure/{NAME}", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging",
        # no ghasts, piglins or magma cubes inside: they would break into battles and wreck the place
        "spawn_overrides": {k: {"bounding_box": "piece", "spawns": []} for k in ("monster",)},
        "terrain_adaptation": "none", "start_pool": f"ascensionlib:{NAME}/t3_3", "size": 8, "start_height": {"absolute": 32 - LAVA}, "max_distance_from_center": 128,
        "use_expansion_hack": False})
    # one set for every Nether expedition (owner, 2026-12-23): they share this spacing, so five of them are not five times as common, nor on top of each other.
    # The next one joins this list.
    write_json(RES / "worldgen/structure_set/nether_expeditions.json", {"structures": [{"structure": f"ascensionlib:{NAME}", "weight": 1}],
               "placement": {"type": "minecraft:random_spread", "spacing": 40, "separation": 16, "salt": 1207715}})
    write_json(RES / f"tags/worldgen/biome/has_structure/{NAME}.json", {"values": ["minecraft:nether_wastes", "minecraft:crimson_forest", "minecraft:warped_forest"]})
    npc = lambda names, skill, party: {"resourceIdentifier": "cobblemon:standard", "hitbox": "player", "presets": [], "canDespawn": False, "invulnerable": True, "movable": True, "ai": [],
                                       "battleConfiguration": {"canChallenge": True, "simultaneousBattles": False, "healAfterwards": True}, "names": names, "skill": skill, "party": party}
    pool = lambda lo, hi, mons: {"type": "pool", "minPokemon": lo, "maxPokemon": hi, "isStatic": True,
                                 "pool": [{"pokemon": m, "weight": w, "selectableTimes": 1, "npcLevels": "1-100", "levelVariation": "8"} for m, w in mons]}
    write_json(RES / "npcs/gate_grunt.json", npc(["Guard Osei", "Guard Halloran", "Guard Petrov", "Guard Nakai", "Guard Dunmore"], 3, pool(2, 3, [
        ("houndour", 10), ("magmar", 8), ("magneton", 8), ("lampent", 8), ("numel", 6), ("heatmor", 6), ("sableye", 5)])))
    write_json(RES / "npcs/gate_lieutenant.json", npc(["Technician Imber", "Technician Solano", "Technician Wray"], 4, pool(3, 4, [
        ("magnezone", 8), ("electivire", 8), ("magmortar", 8), ("rotom", 6), ("bronzong", 6), ("claydol", 6), ("centiskorch", 5), ("torkoal", 5)])))
    write_json(RES / "npcs/gate_head.json", npc(["Director Voss"], 5, {"type": "simple", "pokemon": [
        "chandelure level=60", "magnezone level=60", "houndoom level=60", "alakazam level=60", "golurk level=58", "metagross level=62"]}))


if __name__ == "__main__":
    v = build()
    seen, lost = check(v)
    print("cells a player can walk:", len(seen), "| cannot be reached:", lost or "nothing")
    if "--grid" in sys.argv:
        pal = ["air" if p.startswith(("light[", "dark_oak_sign")) else p for p in v.pal]
        np.savez_compressed(sys.argv[sys.argv.index("--grid") + 1], a=v.a, pal=np.array(pal))
    if lost and "--force" not in sys.argv:
        sys.exit("Not written.")
    tiles, blocks = v.tiles(NAME, (3, 3), 1, RES)
    data()
    print(f"{tiles} tiles, {blocks} blocks; " + ", ".join(f"{k} x{len(c)}" for k, c in sorted(used.items())))
