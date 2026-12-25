"""Generates the Abandoned Laboratory (the Meridian Research Annex) datapack data (docs/LABORATORY-DESIGN.md), and holds the piece and NBT code that
all three laboratories use. The Annex's pieces are built in laboratory_annex.py; this file has its pools, structure, loot tables and guards.

Writes, under ascensionlib/src/main/resources/data/ascensionlib/:
  structure/laboratory/*.nbt          room templates (gzip NBT, Minecraft 1.21.1, DataVersion 3955)
  worldgen/template_pool/laboratory/  jigsaw pools (start, hub, halls, rooms, core)
  worldgen/structure/laboratory.json, worldgen/structure_set/laboratory.json, worldgen/processor_list/laboratory_decay.json
  tags/worldgen/biome/has_structure/laboratory.json
  loot_table/laboratory/*.json        EMPTY marker tables (the mod recognises a lab container by them; never rename)
  loot_table/chests/laboratory/*.json vanilla and Cobblemon items in a player's own chest (fusion/*.json: Project Fusion's, only with that mod)
  spawn_pool_world/laboratory.json    the guards (Cobblemon spawn file)

Pure Python, deterministic: running it twice writes identical files. Run: python -I tools/laboratory_structures.py
Layout: a walled yard at the surface over a ladder shaft (one template, the start piece "hut", sunk by start_height) -> the hub room below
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
SHAFT_DEPTH = 20                                     # laboratory_annex.YARD: the yard's floor over the bottom of the shaft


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


# ---------------------------------------------------------------- blocks the three laboratories share
DEAD_LAMP = "minecraft:redstone_lamp[lit=false]"
BARREL = "minecraft:barrel[facing=up,open=false]"
RUBBLE = ("minecraft:cobbled_deepslate", "minecraft:gravel", "minecraft:tuff", "minecraft:cobblestone", "minecraft:andesite")
ROCK = ("minecraft:cobbled_deepslate", "minecraft:tuff", "minecraft:cobblestone", "minecraft:andesite", "minecraft:stone")   # no gravel: it would fall


def chest(facing): return "minecraft:chest[facing=" + facing + ",type=single,waterlogged=false]"
def lantern(hanging): return "minecraft:lantern[hanging=" + ("true" if hanging else "false") + ",waterlogged=false]"
def pot(): return "minecraft:decorated_pot[cracked=false,facing=north,waterlogged=false]"


def sign(p, x, y, z, facing, lines, wood="spruce"):
    """A waxed wall sign (players cannot edit it) on the block behind it; four lines of the facility's story."""
    lines = (list(lines) + ["", "", "", ""])[:4]
    text = lambda: comp({"messages": lst(8, [s(json.dumps(line)) for line in lines]), "color": s("black"), "has_glowing_text": b8(0)})
    p.set(x, y, z, "minecraft:" + wood + "_wall_sign[facing=" + facing + ",waterlogged=false]",
          {"id": s("minecraft:sign"), "front_text": text(), "back_text": comp({"messages": lst(8, [s('""')] * 4), "color": s("black"),
                                                                                "has_glowing_text": b8(0)}), "is_waxed": b8(1)})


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


FUSION = "cobblemon_project_fusion"


def fusion(name, weight, lo=1, hi=1): return item(FUSION + ":" + name, weight, lo, hi)


def fusion_table(rolls, entries, nothing=0):
    """Project Fusion's items. The file loads only with that mod (an unknown item id would void the table); `nothing` is the weight of no item."""
    if nothing: entries = entries + [{"type": "minecraft:empty", "weight": nothing}]
    return {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [FUSION]}],
            "type": "minecraft:chest", "pools": [{"rolls": rolls, "entries": entries}]}


GENE_BOOK = {"type": "minecraft:item", "name": "minecraft:book", "weight": 1,
             "functions": [{"function": "minecraft:set_enchantments", "enchantments": {FUSION + ":gene_harvest": 1}}]}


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
    # Marker tables: empty on purpose. The mod fills each player's own chest itself; a hopper or an explosion that unpacks one gets nothing.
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
    # Project Fusion (owner, 2026-12-22). Its rarest things (Genomite, Morph Crystal, the Chimerite upgrade template, Shining Fluid) are left out.
    "loot_table/chests/laboratory/fusion/supply.json": fusion_table(1, [
        fusion("nucleotide", 6, 1, 2), fusion("chimerite_nugget", 4, 1, 2), fusion("fusion_ball", 3, 1, 3)], nothing=13),
    "loot_table/chests/laboratory/fusion/specimen.json": fusion_table(1, [
        fusion("nucleotide", 8, 2, 4), fusion("fusion_ball", 5, 2, 4), fusion("dna_helix", 3)]),
    "loot_table/chests/laboratory/fusion/terminal.json": fusion_table(1, [
        fusion("dna_helix", 7, 1, 2), fusion("chimerite_ingot", 4), fusion("golden_helix", 2), fusion("genetics_encyclopedia", 2), GENE_BOOK]),
    "loot_table/chests/laboratory/fusion/vault.json": fusion_table(2, [
        fusion("dna_helix", 7, 2, 3), fusion("chimerite_ingot", 5, 1, 2), fusion("golden_helix", 3), fusion("fusion_ball", 4, 4, 8), GENE_BOOK]),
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
    import lab_kit
    import laboratory_annex                          # here and not above: it is built on this file
    assert laboratory_annex.YARD == SHAFT_DEPTH, "the yard would not lie level with the land"
    pieces = [build() for build in laboratory_annex.PIECES.values()]
    for piece in pieces:
        sx, sy, sz = piece.size
        holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
        assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
        loose = lab_kit.hovering(piece)
        assert not loose, f"{piece.name} has blocks that hang in the air: {loose[:5]}"
        write("structure/laboratory/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    for path, data in JSON.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    containers = {p.name: sum(1 for st, n in p.cells.values() if n and "LootTable" in n) for p in pieces}
    print("wrote", len(pieces), "templates and", len(JSON), "json files; containers per piece:", containers)


if __name__ == "__main__":
    sys.exit(main())
