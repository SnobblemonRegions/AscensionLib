"""Assembles a big laboratory (the Deep Campus or the Security Lab) from the generated data the way Minecraft's jigsaw placer does, and checks it.

Reads the pools, structure and templates straight from ascensionlib/src/main/resources/data/ascensionlib/ (so it checks what ships), places pieces
breadth-first from the start piece with random rotation, weighted pools, the pool's fallback when nothing fits, no overlaps, a size (depth) limit and
the structure's max_distance_from_center, then reports: pieces, size, container counts, doorways left open to rock (an exit with no child), overlaps,
the ladder's continuity, and anything the structure's own rules require. Pure Python.

Run: python -I tools/laboratory_assemble.py <structure: laboratory_complex|laboratory_guarded> [first seed] [count] [--png <path>]
"""
import json
import os
import random
import sys
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import laboratory_preview as lp  # noqa: E402  (NBT reader, rotation helpers, PNG writer)

DATA = os.path.join(HERE, "..", "ascensionlib", "src", "main", "resources", "data", "ascensionlib")
DIRS, OPP, CW = lp.DIRS, lp.OPP, lp.CW


def load_json(*parts):
    with open(os.path.join(DATA, *parts), encoding="utf-8") as handle:
        return json.load(handle)


class Template:
    def __init__(self, location):
        ns, path = location.split(":")
        root = lp.read_nbt(os.path.join(DATA, "structure", *path.split("/")) + ".nbt")
        self.name, self.size = path.rsplit("/", 1)[-1], tuple(root["size"])
        self.blocks, self.jigsaws = {}, []
        for b in root["blocks"]:
            entry = root["palette"][b["state"]]
            props = entry.get("Properties", {})
            pos = tuple(b["pos"])
            self.blocks[pos] = (entry["Name"], props, b.get("nbt"))
            if entry["Name"] == "minecraft:jigsaw":
                self.jigsaws.append((pos, props["orientation"].split("_")[0], b["nbt"]))


class Assembly:
    def __init__(self, structure, seed):
        self.name = structure
        self.struct = load_json("worldgen", "structure", structure + ".json")
        self.rng = random.Random(seed)
        self.cache, self.pools = {}, {}
        self.placed, self.problems, self.plugs = [], [], 0
        self.limit = self.struct["max_distance_from_center"]
        self.depth_limit = self.struct["size"]

    def pool(self, ref):
        if ref not in self.pools:
            ns, path = ref.split(":")
            self.pools[ref] = load_json("worldgen", "template_pool", *path.split("/")[:-1], path.split("/")[-1] + ".json")
        return self.pools[ref]

    def template(self, location):
        if location not in self.cache: self.cache[location] = Template(location)
        return self.cache[location]

    def run(self):
        start_pool = self.pool(self.struct["start_pool"])
        loc = self.rng.choices([e["element"]["location"] for e in start_pool["elements"]], [e["weight"] for e in start_pool["elements"]])[0]
        start = lp.Placed(self.template(loc), self.rng.randrange(4), (0, 0, 0))
        start.depth = 0
        self.placed = [start]
        centre = start.world((start.t.size[0] // 2, 0, start.t.size[2] // 2))
        queue = [start]
        while queue:
            parent = queue.pop(0)
            if parent.depth >= self.depth_limit: continue
            for pos, facing, nbt in parent.t.jigsaws:
                if nbt["pool"] == "minecraft:empty": continue
                child = self.attach(parent, pos, facing, nbt, centre)
                if child is not None:
                    child.depth = parent.depth + 1
                    queue.append(child)
        return self

    def attach(self, parent, pos, facing, nbt, centre):
        wpos = parent.world(pos)
        _, wfacing = lp.rotate(pos, facing, parent.turns, parent.t.size)
        pool = self.pool(nbt["pool"])
        tried = []
        for attempt in (pool, self.pool(pool["fallback"]) if pool["fallback"] != "minecraft:empty" else None):
            if attempt is None: continue
            elements = list(attempt["elements"])
            while elements:
                e = self.rng.choices(elements, [x["weight"] for x in elements])[0]
                elements.remove(e)
                fitted = self.fit(parent, wpos, wfacing, nbt, self.template(e["element"]["location"]), centre)
                if fitted is not None:
                    if attempt is not pool: self.plugs += 1
                    self.placed.append(fitted)
                    return fitted
            tried.append(attempt)
        self.problems.append(f"{parent.t.name}: nothing fits at the {wfacing} exit {wpos}: an open doorway into rock")
        return None

    def fit(self, parent, wpos, wfacing, nbt, child_t, centre):
        matches = [(p, f, n) for p, f, n in child_t.jigsaws if n["name"] == nbt["target"]]
        options = []
        for cpos, cfacing, cnbt in matches:
            for turns in range(4):
                rpos, rfacing = lp.rotate(cpos, cfacing, turns, child_t.size)
                if rfacing != OPP[wfacing]: continue
                if nbt["joint"] == "aligned" and turns != parent.turns % 4: continue
                d = DIRS[wfacing]
                target = (wpos[0] + d[0], wpos[1] + d[1], wpos[2] + d[2])
                options.append(lp.Placed(child_t, turns, (target[0] - rpos[0], target[1] - rpos[1], target[2] - rpos[2])))
        self.rng.shuffle(options)
        for cand in options:
            (x0, y0, z0), (x1, y1, z1) = cand.box()
            if min(x0, z0) < centre[0] - self.limit or max(x1, z1) > centre[0] + self.limit: continue
            if abs(x0 - centre[0]) > self.limit or abs(x1 - centre[0]) > self.limit or abs(z0 - centre[2]) > self.limit or abs(z1 - centre[2]) > self.limit: continue
            if any(lp.overlap(cand.box(), other.box()) for other in self.placed): continue
            return cand
        return None

    def world(self):
        world = {}
        for piece in self.placed:
            for pos, block in piece.t.blocks.items(): world[piece.world(pos)] = block
        return world


def check(asm):
    world = asm.world()
    problems = list(asm.problems)
    counts = Counter()
    for name, props, nbt in world.values():
        if nbt and "LootTable" in nbt: counts[nbt["LootTable"].rsplit("/", 1)[-1]] += 1
    jigsaws = [pos for pos, b in world.items() if b[0] == "minecraft:jigsaw"]
    for name, props, nbt in world.values():
        if name == "minecraft:light": counts["trainer_L" + str(props.get("level"))] += 1
    # the ladder: every ladder column must be unbroken (the shaft from the pavilion to the reactor is one column)
    columns = {}
    for (x, y, z), b in world.items():
        if b[0] == "minecraft:ladder": columns.setdefault((x, z), []).append(y)
    for col, ys in columns.items():
        ys.sort()
        gaps = [y for y in range(ys[0], ys[-1]) if y not in ys]
        if gaps: problems.append(f"ladder at {col} has gaps at y={gaps[:5]}")
    # doorways: for each horizontal connector that got a child, the cells either side of the jigsaw must be open
    for piece in asm.placed:
        for pos, facing, nbt in piece.t.jigsaws:
            if facing in ("up", "down"): continue
            w = piece.world(pos)
            _, wf = lp.rotate(pos, facing, piece.turns, piece.t.size)
            d = DIRS[wf]
            for h in (1, 2):
                ahead = (w[0] + d[0], w[1] + h, w[2] + d[2])
                if ahead in world and world[ahead][0] not in ("minecraft:air", "minecraft:jigsaw", "minecraft:cobweb"):
                    problems.append(f"{piece.t.name} doorway at {w} is blocked by {world[ahead][0]} at height +{h}")
                    break
    xs = [p[0] for p in world]; ys = [p[1] for p in world]; zs = [p[2] for p in world]
    box = (max(xs) - min(xs) + 1, max(ys) - min(ys) + 1, max(zs) - min(zs) + 1)
    return counts, box, problems, len(jigsaws)


def draw(asm, path, level_y=None):
    world = asm.world()
    ys = [p[1] for p in world]
    xs = [p[0] for p in world]; zs = [p[2] for p in world]
    x0, x1, z0, z1 = min(xs), max(xs), min(zs), max(zs)
    if level_y is None:
        conc = next((p for p in asm.placed if "concourse" in p.t.name or "hub" in p.t.name), asm.placed[0])
        level_y = conc.box()[0][1] + 1
    w, h = x1 - x0 + 1, z1 - z0 + 1
    pixels = [[(18, 18, 22)] * w for _ in range(h)]
    for z in range(z0, z1 + 1):
        for x in range(x0, x1 + 1):
            b = world.get((x, level_y, z))
            if b and b[0] == "minecraft:air": b = world.get((x, level_y + 1, z), b)
            if b and b[0] == "minecraft:air": b = world.get((x, level_y - 1, z), b)
            pixels[z - z0][x - x0] = lp.color(b)
    lp.png(path, pixels, w, h, 5)
    return path


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    structure = args[0]
    first = int(args[1]) if len(args) > 1 else 0
    count = int(args[2]) if len(args) > 2 else 12
    png_path = sys.argv[sys.argv.index("--png") + 1] if "--png" in sys.argv else None
    bad, total = 0, Counter()
    sizes = []
    for seed in range(first, first + count):
        asm = Assembly(structure, seed).run()
        counts, box, problems, left = check(asm)
        names = Counter(p.t.name for p in asm.placed)
        total.update(counts)
        sizes.append(box)
        status = "OK " if not problems else "BAD"
        bad += bool(problems)
        print(f"{status} seed {seed}: {len(asm.placed)} pieces ({asm.plugs} plugs), {box[0]}x{box[1]}x{box[2]}, containers {dict(counts)}"
              + "".join("\n    " + p for p in problems[:8]) + (f"\n    (+{len(problems) - 8} more)" if len(problems) > 8 else ""))
        if png_path and seed == first: print("plan:", draw(asm, png_path))
    print(f"mean containers per structure over {count} seeds:", {k: round(v / count, 1) for k, v in sorted(total.items())},
          "| mean footprint", round(sum(s[0] for s in sizes) / count), "x", round(sum(s[2] for s in sizes) / count), "| failing seeds:", bad)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
