"""The Guarded Security Lab: the Meridian Security Annex (ascensionlib:laboratory_guarded).

Meridian's security contractors never left. They still hold the Annex's gatehouse, atrium, barracks, armory and command centre, and they still guard
the vault. Trainers stand at posts and walk short patrols; one who sees a player shouts and challenges them (the mod's Garrison, docs/LABORATORY-DESIGN.md).
The Head of Security holds the command centre; beating them (once per player) opens that lab's vault.

  gatehouse (a walled yard, a bunker over the hatch) -> shaft with a ladder -> ATRIUM (two storeys round the service core)
      west -> BARRACKS       east -> TRAINING HALL + ARMORY       south -> COMMAND CENTRE (the Head) -> VAULT

The pieces themselves are built in laboratory_security.py; this file holds the pools, the structure and the loot tables.

Trainer markers are minecraft:light blocks (a survival player cannot hold one): level 1 a guard's post, 2 a lieutenant's, 3 the head's, 4 a lieutenant's
patrol, 5 a guard's patrol. The mod swaps each for air and a Cobblemon NPC when the chunk loads. Containers carry the same loot-table markers as the other
laboratories, plus ascensionlib:laboratory/vault for the three vault lockers.

Pure Python, deterministic. Run: python -I tools/laboratory_guarded.py (previews: laboratory_security.py --peek)
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)
from lab_kit import NS, hovering, nbt_bytes, write  # noqa: E402
import laboratory_complex as C  # noqa: E402  (the blast-door plugs and the biome list)
import laboratory_security as S  # noqa: E402  (the pieces)

GD = NS + ":laboratory_guarded"            # the structure's name: never rename (it is written into generated chunks)
PACK = "laboratory_guarded"
D = S.YARD                                  # how far the yard's floor stands over the bottom of the shaft


def pool_ref(name):
    return NS + ":" + PACK + "/" + name


# ================================================================ data
def all_pieces():
    return [build() for build in S.PIECES.values()] + [C.plug("gd_plug5", 2, 4, 3501), C.plug("gd_plug7", 3, 5, 3502)]


def pool(entries, fallback="minecraft:empty"):
    return {"fallback": fallback, "elements": [{"weight": w, "element": {"element_type": "minecraft:single_pool_element",
                                                                      "location": NS + ":" + PACK + "/" + piece, "projection": "rigid",
                                                                      "processors": NS + ":laboratory_decay"}} for piece, w in entries]}


def pools():
    return {"start": pool([("gd_gate", 1)]), "hub": pool([("gd_hub", 1)], pool_ref("plug5")),
            "barracks": pool([("gd_barracks", 1)], pool_ref("plug5")), "armory": pool([("gd_armory", 1)], pool_ref("plug5")),
            "command": pool([("gd_command", 1)], pool_ref("plug5")), "vault": pool([("gd_vault", 1)], pool_ref("plug5")),
            "plug5": pool([("gd_plug5", 1)]), "plug7": pool([("gd_plug7", 1)])}


def item(name, weight, lo=1, hi=1):
    entry = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1: entry["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    return entry


def json_files():
    files = {
        "worldgen/structure/laboratory_guarded.json": {
            "type": "minecraft:jigsaw", "biomes": "#" + NS + ":has_structure/laboratory_guarded", "step": "top_layer_modification", "liquid_settings": "ignore_waterlogging", "spawn_overrides": {},
            "terrain_adaptation": "none", "start_pool": pool_ref("start"), "size": 8, "start_height": {"absolute": -D},
            "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 110, "use_expansion_hack": False},
        "worldgen/structure_set/laboratory_guarded.json": {
            "structures": [{"structure": GD, "weight": 1}],
            "placement": {"type": "minecraft:random_spread", "spacing": 56, "separation": 20, "salt": 1844674407,
                          "exclusion_zone": {"other_set": NS + ":laboratory", "chunk_count": 5}}},
        "tags/worldgen/biome/has_structure/laboratory_guarded.json": C.BIOMES,
        # The vault marker table is empty on purpose, like the other markers: the mod pays a search itself, and only to a player who beat the head.
        "loot_table/laboratory/vault.json": {"type": "minecraft:chest", "pools": []},
        "loot_table/chests/laboratory/vault.json": {"type": "minecraft:chest", "random_sequence": NS + ":chests/laboratory", "pools": [
            {"rolls": {"type": "minecraft:uniform", "min": 3, "max": 4}, "entries": [
                item("cobblemon:ultra_ball", 8, 2, 4), item("cobblemon:rare_candy", 5), item("cobblemon:exp_candy_l", 6, 1, 2), item("cobblemon:max_revive", 3),
                item("cobblemon:full_restore", 3), item("cobblemon:ability_capsule", 1), item("minecraft:diamond", 4, 1, 3), item("minecraft:emerald", 6, 3, 7),
                item("minecraft:experience_bottle", 6, 4, 9), item("minecraft:golden_apple", 2)]}]},
    }
    for name, body in pools().items():
        files["worldgen/template_pool/" + PACK + "/" + name + ".json"] = body
    return files


def main():
    pieces = all_pieces()
    for piece in pieces:
        sx, sy, sz = piece.size
        holes = [(x, y, z) for x in range(sx) for y in range(sy) for z in range(sz) if (x, y, z) not in piece.cells]
        assert not holes, f"{piece.name} has unset cells, which would let water or lava in: {holes[:5]}"
        assert not hovering(piece), (piece.name, "something hangs in the air", hovering(piece)[:5])
        write("structure/" + PACK + "/" + piece.name + ".nbt", nbt_bytes(piece.to_nbt()))
    files = json_files()
    for path, data in files.items():
        write(path, (json.dumps(data, indent=2) + "\n").encode("utf-8"))
    from collections import Counter
    totals, trainers = Counter(), Counter()
    for piece in pieces:
        for state, nbt in piece.cells.values():
            if nbt and "LootTable" in nbt: totals[nbt["LootTable"].value.rsplit("/", 1)[-1]] += 1
            if state.startswith("minecraft:light["): trainers[state] += 1
    print("wrote", len(pieces), "templates and", len(files), "json files;", sum(len(p.cells) for p in pieces), "cells; containers:", dict(totals), "| trainer markers:", dict(trainers))


if __name__ == "__main__":
    main()
