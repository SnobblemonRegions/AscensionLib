"""What every expedition's generator needs (docs/EXPEDITIONS-DESIGN.md): working blocks, signs, walkable roads, trainers' data, and the walk that proves a
player on foot can reach everything. Used by every place in this folder."""
import copy
import json
import pathlib
import sys
from collections import deque

import numpy as np

HERE = pathlib.Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "structures")]
from nbt import Byte                                                   # noqa: E402
import loot                                                            # noqa: E402

RES = HERE.parents[1] / "ascensionlib/src/main/resources/data/ascensionlib"
BULB = "waxed_copper_bulb[lit=true,powered=false]"
SIDE = {"south": (0, 1), "north": (0, -1), "east": (1, 0), "west": (-1, 0)}


def pol(cx, cz, r, deg):
    t = np.radians(deg)
    return cx + r * np.cos(t), cz + r * np.sin(t)


def ramp(points):
    """{c: height} through (c, height) corners, a step at a time."""
    out = {}
    for (a, ha), (b, hb) in zip(points, points[1:]):
        n = abs(b - a)
        for i in range(n + 1):
            out[a + (1 if b > a else -1) * i] = int(round(ha + (hb - ha) * i / max(n, 1)))
    return out


class Place:
    """One expedition's build and what in it does something. used: thing -> the cells that carry it."""

    def __init__(self, name, v, sign_wood="dark_oak", sign_color="light_blue", lamp=BULB):
        self.name, self.v, self.used = name, v, {}
        self.sign_wood, self.sign_color, self.lamp = sign_wood, sign_color, lamp

    def thing(self, x, y, z, kind, block):
        """A working block: a container with one of the empty marker tables."""
        self.v.one(x, y, z, block)
        base = block.partition("[")[0]
        entity = "minecraft:shulker_box" if base.endswith("shulker_box") else {"crafter": "minecraft:crafter", "chest": "minecraft:chest", "barrel": "minecraft:barrel"}[base]
        self.v.ents[(x, y, z)] = {"id": entity, "LootTable": f"ascensionlib:expedition/{self.name}/{kind}"}
        self.used.setdefault(kind, []).append((x, y, z))

    def sign(self, x, y, z, lines, rotation):
        """A waxed, glowing standing sign, the same on both sides."""
        lines = (list(lines) + [""] * 4)[:4]
        side = lambda: {"messages": [json.dumps(line) for line in lines], "color": self.sign_color, "has_glowing_text": Byte(1)}
        self.v.one(x, y, z, f"{self.sign_wood}_sign[rotation={rotation},waterlogged=false]")
        self.v.ents[(x, y, z)] = {"id": "minecraft:sign", "front_text": side(), "back_text": side(), "is_waxed": Byte(1)}

    def console(self, x, y, z, kind, facing, lines):
        """Everything a player can use looks the same: a machine with a glowing sign on it and a lit tile before it. facing: the side its user stands on."""
        dx, dz = SIDE[facing]
        self.v.one(x + dx, y - 1, z + dz, self.lamp)
        self.thing(x, y, z, kind, f"crafter[crafting=false,orientation={facing}_up,triggered=false]")
        self.sign(x, y + 1, z, lines, {"south": 0, "west": 4, "north": 8, "east": 12}[facing])

    def trainer(self, x, y, z, level):
        """A person: a light block of a level the mod knows (Places.java, markerFor)."""
        v = self.v
        assert v.get(x, y, z) == "air" and v.get(x, y + 1, z) == "air", (x, y, z, v.get(x, y, z), v.get(x, y + 1, z))
        v.one(x, y, z, f"light[level={level},waterlogged=false]")
        self.used.setdefault("trainer", []).append((x, y, z))


def road(v, x0, x1, z0, z1, heights, along, seed, clear=5, body=("tuff_bricks", "polished_tuff", "tuff_bricks", "tuff"), stairs="polished_tuff"):
    """A walkable way: solid under foot, clear above. heights: {coordinate along the way: floor height}; every rise of one becomes a stair."""
    for c, h in heights.items():
        m = v.box(c, 0, z0, c, h, z1) if along == "x" else v.box(x0, 0, c, x1, h, c)
        v.paint(m & (v.Y > max(0, h - 5)), list(body), 4, 0.5, seed)
        v.put((v.box(c, h + 1, z0, c, h + clear, z1) if along == "x" else v.box(x0, h + 1, c, x1, h + clear, c)), "air")
    for c, h in heights.items():
        for n, d in ((c - 1, -1), (c + 1, 1)):
            if heights.get(n) == h - 1:
                face = {("x", -1): "east", ("x", 1): "west", ("z", -1): "south", ("z", 1): "north"}[(along, d)]
                m = v.box(c, h, z0, c, h, z1) if along == "x" else v.box(x0, h, c, x1, h, c)
                v.put(m, f"{stairs}_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]")


def skirt(v, land):
    """The island's edge slopes down, so whoever comes over lower ground can walk up; the End's own land meets it anywhere, or nowhere."""
    ground = (v.a >= 0).any(axis=1)
    depth = np.zeros(ground.shape, int)                                # steps from the edge of the island
    inner = ground.copy()
    for _ in range(12):
        inner = inner & np.roll(inner, 1, 0) & np.roll(inner, -1, 0) & np.roll(inner, 1, 1) & np.roll(inner, -1, 1)
        inner[[0, -1], :] = inner[:, [0, -1]] = False
        depth += inner
    top = land - 6 + (depth + 1) // 2                                  # one down for every two out
    slope = (depth < 12)[:, None, :]
    v.a[slope & (v.Y > top[:, None, :])] = -1
    lone = ground[:, None, :] & slope & (v.Y <= top[:, None, :]) & (v.Y >= top[:, None, :] - 2)
    v.put(lone & (v.a < 0), "end_stone")


def walk(v, start, used, open_kinds, climb, hot=("lava",), sky=None, leap=False):
    """Walks the place as a player on foot would (one block up, three down). Returns the cells they reach and the working blocks and people they cannot.
    sky: cells the build leaves to the world count as open air above this height.
    leap: also up from a bottom slab onto a full block, which is too high to jump. For fences and lights, where one too many does no harm."""
    sx, sy, sz = v.s
    kinds = [p.partition("[")[0] for p in v.pal]
    free = np.array([k in open_kinds for k in kinds] + [False])
    ladder = np.array([k in climb for k in kinds] + [False])
    burns = np.array([k in hot for k in kinds] + [False])
    f, lad = free[v.a] | ladder[v.a], ladder[v.a]
    if sky is not None:
        f = f | (v.a < 0) & (v.Y > sky)
    ground = ~f & ~burns[v.a] & (v.a >= 0)
    low = np.array(["_slab[" in p and "type=bottom" in p for p in v.pal] + [False])[v.a]    # half a block high: a full block beside it is a step too high to jump
    ok = lambda x, y, z: f[x, y, z] and f[x, y + 1, z] and (ground[x, y - 1, z] or lad[x, y, z] or lad[x, y - 1, z])
    assert ok(*start), "the way in is blocked"
    seen, todo = {start}, deque([start])
    while todo:
        x, y, z = todo.popleft()
        steps = [(x + a, y + b, z + c) for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1)) for b in (1, 0, -1, -2, -3)] + ([(x, y + 1, z), (x, y - 1, z)] if lad[x, y, z] or lad[x, y - 1, z] else [])
        for n in steps:
            if n in seen or not (0 <= n[0] < sx and 1 <= n[1] < sy - 1 and 0 <= n[2] < sz) or not ok(*n):
                continue
            if not leap and n[1] > y and low[x, y - 1, z] and not low[n[0], y, n[2]] and not (lad[x, y, z] or lad[n]):
                continue
            if n[1] > y and not f[x, y + 2, z] or n[1] < y and (n[0], n[2]) != (x, z) and not f[n[0], n[1]:y + 2, n[2]].all():
                continue
            seen.add(n)
            todo.append(n)
    reach = lambda c, r: any((x, y, z) in seen for x in range(c[0] - r, c[0] + r + 1) for y in range(c[1] - 2, c[1] + 2) for z in range(c[2] - r, c[2] + r + 1) if (x, y, z) != c)
    out = [(k, c) for k, cells in used.items() for c in cells if not (c in seen if k == "trainer" else reach(c, 2))]
    for k, cells in used.items():                                      # a console is used from its front: whoever stands there must see all of it
        for x, y, z in cells:
            block = v.get(x, y, z) or ""
            if block.startswith("crafter["):
                dx, dz = SIDE[block.partition("orientation=")[2].partition("_")[0]]
                if (x + dx, y, z + dz) not in seen or not f[x + 2 * dx, y, z + 2 * dz] or not f[x + 2 * dx, y + 1, z + 2 * dz]:
                    out.append((k + " (its front is blocked)", (x, y, z)))
    return seen, out


def tall(v):
    """The build with nothing free on top of a fence or a wall: they are half a block too high to climb."""
    w = copy.copy(v)
    w.a = v.a.copy()
    w.ix, w.pal = dict(v.ix), list(v.pal)
    high = np.array([p.partition("[")[0].endswith(("_fence", "_wall")) for p in v.pal] + [False])[v.a]
    w.a[v.sh(high, dy=1) & (v.a == v.b("air"))] = w.b("barrier")
    return w


def rails(v, start, open_kinds, fence, climb=("ladder",), fall=7):
    """A fence wherever somebody on foot could step or slip off into the lava, or fall far. Diagonal gaps count: a player fits between two posts.
    fence: (x, y, z) -> the block to put there. Returns how many it took."""
    sx, _, sz = v.s
    placed = 0
    for _ in range(6):
        w = tall(v)
        seen, _ = walk(w, start, {}, open_kinds, climb, leap=True)
        kinds = [p.partition("[")[0] for p in w.pal]
        free = np.array([k in open_kinds for k in kinds] + [False])[w.a]
        safe = np.array([k in climb for k in kinds] + [False])[w.a]
        lava = np.array([k == "lava" for k in kinds] + [False])[w.a]
        edges = set()
        for x, y, z in seen:
            if safe[x, y, z] or safe[x, y - 1, z]:
                continue
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    X, Z = x + dx, z + dz
                    if not (dx or dz) or not (0 <= X < sx and 0 <= Z < sz) or not (free[X, y, Z] and free[X, y + 1, Z]):
                        continue
                    b = y - 1
                    while b > 0 and free[X, b, Z]:
                        b -= 1
                    if lava[X, b, Z] or y - 1 - b > fall:
                        edges.add((x, y, z))
        if not edges:
            return placed
        for x, y, z in edges:
            if v.get(x, y, z) != "air":
                sys.exit(f"An open edge at {(x, y, z)}, where {v.get(x, y, z)} stands")
            v.one(x, y, z, fence(x, y, z))
        placed += len(edges)
    sys.exit(f"{len(edges)} open edges are left, one at {next(iter(edges))}")


def aired(v, above):
    """The build with the open sky round it (whatever it leaves to the world above this height) as air: such cells count as rock, and no edge of a deck as an edge."""
    u = copy.copy(v)
    u.a = np.where((v.a < 0) & (v.Y > above), v.b("air"), v.a)
    return u


def edges(u, seen, floors, open_kinds, lowest=0):
    """Where somebody on these floors could step off, or slip off between two posts, and fall far. floors: every cell somebody is meant to stand in; only
    these need fences, nobody is kept from climbing a root or a roof."""
    sx, _, sz = u.s
    kinds = [p.partition("[")[0] for p in u.pal]
    free = np.array([k in open_kinds for k in kinds] + [False])[u.a]
    for x, y, z in seen:
        if not floors[x, y, z] or y < lowest or (u.get(x, y - 1, z) or "").partition("[")[0].endswith("_fence"):
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)):
            if 0 <= x + dx < sx and 0 <= z + dz < sz and free[x + dx, y - 8:y + 2, z + dz].all():
                yield x, y, z
                break


def fences(v, start, floors, open_kinds, fence, above, lowest=0):
    """A fence at every such edge that has none. fence: (x, y, z) -> the block. Returns how many it took."""
    placed = 0
    for _ in range(6):
        u = aired(v, above)
        seen, _ = walk(tall(u), start, {}, open_kinds, ("ladder",), leap=True)
        cells = set(edges(u, seen, floors, open_kinds, lowest))
        for x, y, z in cells:
            if u.get(x, y, z) != "air":
                sys.exit(f"An open edge at {(x, y, z)}, where {u.get(x, y, z)} stands")
            v.one(x, y, z, fence(x, y, z))
            if (v.get(x, y - 2, z) or "").partition("[")[0].endswith("_fence"):     # on a slope a second one goes on top of the first
                v.one(x, y - 1, z, fence(x, y - 1, z))
        placed += len(cells)
        if not cells:
            break
    return placed


def hidden(v, x, y, z, level):
    """A light nobody sees the source of, if the cell is free."""
    sx, sy, sz = v.s
    if not (0 <= x < sx and 0 <= y < sy and 0 <= z < sz) or v.get(x, y, z) != "air":
        return False
    v.one(x, y, z, f"light[level={level},waterlogged=false]")
    return True


def lights_over(v, start, open_kinds, level, climb=("ladder",)):
    """Hidden lights three up over everywhere a player walks: the preview is kinder than the game's own fog and dark stone. Run it last. Returns how many."""
    seen, _ = walk(tall(v), start, {}, open_kinds, climb, leap=True)
    return sum(hidden(v, x, y + 3, z, level) or hidden(v, x, y + 2, z, level) for x, y, z in sorted(seen) if x % 5 == 1 and z % 5 == 0)


def chorus(v, x, y, z, h, r):
    """A small chorus plant. It only branches at the very top: anywhere else the game itself would break it. Its joints are written out, because a template does not connect them."""
    arms = {(1, 0): ("east", "west"), (-1, 0): ("west", "east"), (0, 1): ("south", "north"), (0, -1): ("north", "south")}

    def plant(*on):
        return "chorus_plant[" + ",".join(f"{d}={'true' if d in on else 'false'}" for d in ("down", "east", "north", "south", "up", "west")) + "]"

    use = [list(arms)[i] for i in r.permutation(4)[:int(r.integers(1, 4))]]
    for i in range(h - 1):
        v.one(x, y + i, z, plant("down", "up"))
    v.one(x, y + h - 1, z, plant("down", *(arms[a][0] for a in use)))
    for i, (dx, dz) in enumerate(use):
        v.one(x + dx, y + h - 1, z + dz, plant(arms[dx, dz][1], "up"))
        if i == 0:
            v.one(x + dx, y + h, z + dz, plant("down", "up"))
        v.one(x + dx, y + h + (i == 0), z + dz, "chorus_flower[age=5]")


def settle_nylium(v):
    """Nylium only where the air is right above it: anywhere else the game itself turns it into netherrack, block by block, once the place is loaded."""
    kinds = [p.partition("[")[0] for p in v.pal]
    nylium = np.array([k.endswith("_nylium") for k in kinds] + [False])[v.a]
    free = np.array([k in ("air", "light") for k in kinds] + [False])[v.a]
    v.put(nylium & ~v.sh(free, dy=-1), "netherrack")


# ---- data files
def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def tables(name, used):
    """The empty marker tables of its working blocks, and its own loot."""
    for old in (RES / "loot_table/expedition" / name).glob("*.json"):
        old.unlink()
    for kind in used:
        if kind != "trainer":
            write_json(RES / f"loot_table/expedition/{name}/{kind}.json", {"type": "minecraft:chest", "pools": []})
    for path, table in loot.tables(name).items():
        write_json(RES / "loot_table" / path, table)


def structure(name, biomes, start_height, **more):
    write_json(RES / f"worldgen/structure/{name}.json", {
        "type": "minecraft:jigsaw", "biomes": f"#ascensionlib:has_structure/{name}", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging",
        # no monsters spawn inside: they would break into battles and wreck the place
        "spawn_overrides": {k: {"bounding_box": "piece", "spawns": []} for k in ("monster",)},
        "terrain_adaptation": "none", "start_pool": f"ascensionlib:{name}/t3_3", "size": 8, "start_height": {"absolute": start_height}, "max_distance_from_center": 128,
        "use_expansion_hack": False, **more})
    write_json(RES / f"tags/worldgen/biome/has_structure/{name}.json", {"values": biomes})


def npc(names, skill, party):
    return {"resourceIdentifier": "cobblemon:standard", "hitbox": "player", "presets": [], "canDespawn": False, "invulnerable": True, "movable": True, "ai": [],
            "battleConfiguration": {"canChallenge": True, "simultaneousBattles": False, "healAfterwards": True}, "names": names, "skill": skill, "party": party}


def pool(lo, hi, mons):
    return {"type": "pool", "minPokemon": lo, "maxPokemon": hi, "isStatic": True,
            "pool": [{"pokemon": m, "weight": w, "selectableTimes": 1, "npcLevels": "1-100", "levelVariation": "8"} for m, w in mons]}
