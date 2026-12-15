"""The Wager Altar (the station's item, tag key `wager_altar`; Jirachi's Wishing Shrine on its page, docs/RECLAIMER-AND-ALTAR.md) as a 3D model for
the resource pack: a small shrine on a stepped blackstone plinth. A star stele stands behind a gold offering bowl, two stone lanterns flank the
front, and a gate of bamboo carries the three paper wish tags above it. Bronze, silver and gold coin stacks lie on the table, one for each stake.

The model's source is the Blockbench project art/blockbench/wager_altar.bbmodel. To change it: open it in Blockbench, edit, save, then
File > Export > Export Block/Item Model over art/blockbench/wager_altar.json (Java format 1.9 - 1.21.5), and run tools/build_resourcepack.py, which
copies that export into the pack. Check it for z-fighting with:
    python -I tools/model_zfight.py art/blockbench/wager_altar.json tools/altar_art.py

Two small textures are ours and drawn here (pure Python, deterministic like tools/pixel_art.py, so the pack check in CI can rebuild them): a palette
of flat and shaded swatches every small solid part samples, and `art`, which holds the star on the stele, the crest on the altar's front and the
three paper tags. The stone, the obsidian and the bamboo are vanilla's own textures.

The placed station draws the model with one item display (station/StationDisplays, when Polymer's resource pack is installed); the gold orb that
turns above the bowl is a second display, kept from before. The model's front is south (+z).
usage (preview): python -I tools/altar_art.py <out dir>     writes the textures and the model
"""
import importlib.util
import json
import math
import pathlib
import random
import sys

_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

NAME = 'wager_altar'


def rgb(h):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)


# ---- the palette: 4x4 swatches, each lit from the top (light row, body, shadow row); the light-giving ones stay flat ---------------------

SWATCHES = ['#d4a937', '#8a6a24', '#fff0b0', '#ffb02e',      # gold, dark gold, glow, flame
            '#f6efe0', '#2a2630', '#c8352e', '#ff7aa8',      # paper, ink, red cord, pulse (the gem)
            '#5fb04f', '#2f7a3d', '#7a9a30', '#4a3526',      # leaf, dark leaf, bamboo node, soil
            '#b9743a', '#cfd6de', '#9fc8ff', '#e8c86a']      # bronze, silver, moon, straw
NAMES = ['gold', 'gold_d', 'glow', 'flame', 'paper', 'ink', 'red', 'pulse', 'leaf', 'leaf_d', 'node', 'soil', 'bronze', 'silver', 'moon', 'straw']
S = {name: i for i, name in enumerate(NAMES)}
FLAT = ('glow', 'flame', 'pulse')                    # light, not surfaces: no highlight, no shadow row


def palette(over=None):
    """The swatches; `over` replaces some swatch's base colour ({name: rgb}), which is how animated frames can differ."""
    over = over or {}
    grid = [[None] * 16 for _ in range(16)]
    for i, hexc in enumerate(SWATCHES):
        base = over.get(NAMES[i], rgb(hexc))
        x0, y0 = (i % 4) * 4, (i // 4) * 4
        for y in range(4):
            for x in range(4):
                f = 1.0 if NAMES[i] in FLAT else 1.12 if y == 0 else 0.86 if y == 3 else 1.0
                grid[y0 + y][x0 + x] = shade(base, f)
        if NAMES[i] not in FLAT and NAMES[i] != 'ink':
            grid[y0][x0] = shade(base, 1.25)                  # one specular texel
    return grid


def swatch(name):
    """The UV of a swatch's centre, inset so nothing bleeds from a neighbour."""
    i = S[name]
    x0, y0 = (i % 4) * 4, (i // 4) * 4
    return [x0 + 0.5, y0 + 0.5, x0 + 3.5, y0 + 3.5]


# ---- art: the star on the stele, the crest on the altar's front, the three paper wish tags -------------------------------------------
# Drawn at 32x32, twice the model's 16-unit UV space (UVs are in that space whatever the PNG's size), so a star can have points. Regions (texels
# of the 32 grid): the star (0,0)-(16,16); the crest (0,16)-(16,26); the tags (20,0)-(32,10), 4 wide each: rose, sky, butter.

STONE = ['#24242e', '#2c2c38', '#353544']
ART = 32


def _stone(rnd, w, h):
    cells = [[rnd.random() for _ in range((w + 1) // 2)] for _ in range((h + 1) // 2)]          # noise in 2x2 cells, as coarse as the 16px stone
    return [[rgb(STONE[0] if (r := cells[y // 2][x // 2]) < 0.28 else STONE[2] if r > 0.82 else STONE[1]) for x in range(w)] for y in range(h)]


def _inside(poly, x, y):
    hit = False
    for i in range(len(poly)):
        (x1, y1), (x2, y2) = poly[i], poly[(i + 1) % len(poly)]
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            hit = not hit
    return hit


def _star(cx, cy, outer, inner):
    pts = []
    for k in range(10):
        a = math.radians(-90 + 36 * k)
        r = outer if k % 2 == 0 else inner
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def art(glow=1.0):
    """`glow` brightens the star on the stele (1.0 is its rest)."""
    rnd = random.Random(8122)
    grid = [[rgb('#1b1b24')] * ART for _ in range(ART)]
    for y, row in enumerate(_stone(rnd, 16, 16)):                              # the stele's face, with a thin gold border
        for x, c in enumerate(row):
            grid[y][x] = c
    gold, rim, core, edge = rgb('#d4a937'), rgb('#8a6a24'), rgb('#fff0b0'), rgb('#a8821f')
    star = _star(8, 8.7, 7.0, 3.1)
    for y in range(16):
        for x in range(16):
            if _inside(star, x + 0.5, y + 0.5):
                near = any(not _inside(star, x + 0.5 + dx, y + 0.5 + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                d = math.hypot(x + 0.5 - 8, y + 0.5 - 8.7)
                c = edge if near else core if d < 2.2 else shade(gold, 1.12) if d < 4 else gold
                grid[y][x] = shade(c, glow)
    for x in range(16):
        grid[0][x] = grid[15][x] = rim
    for y in range(16):
        grid[y][0] = grid[y][15] = rim
    for y, row in enumerate(_stone(rnd, 16, 10)):                              # the crest on the altar's front: a gold diamond round a pink gem
        for x, c in enumerate(row):
            grid[16 + y][x] = c
    for x in range(16):
        grid[16][x] = grid[25][x] = rim
    diamond = [(8, 17.2), (12.4, 21), (8, 24.8), (3.6, 21)]
    gem = [(8, 19), (10, 21), (8, 23), (6, 21)]
    for y in range(17, 25):
        for x in range(16):
            if _inside(diamond, x + 0.5, y + 0.5):
                grid[y][x] = rgb('#ff7aa8') if _inside(gem, x + 0.5, y + 0.5) else gold
    for x in list(range(0, 3)) + list(range(13, 16)):                          # a gold bar either side of the diamond
        grid[20][x] = grid[21][x] = gold
    tags = (('#f2a7bd', '#9c4a62'), ('#9ccdf2', '#3f6f9c'), ('#f6d96b', '#9c7a1f'))
    strokes = ((1, 2, 4, 5, 7, 8), (2, 3, 4, 6, 7, 8), (1, 2, 3, 5, 6, 8))     # rows of the ink marks, each tag its own hand
    for k, (paper, ink) in enumerate(tags):                                    # the tags: paper, a hole at the top, vertical ink marks
        x0 = 20 + 4 * k
        for y in range(10):
            for x in range(4):
                grid[y][x0 + x] = rgb(paper) if x in (1, 2) else shade(rgb(paper), 0.9)
        grid[0][x0 + 1] = grid[0][x0 + 2] = rgb(ink)
        for y in strokes[k]:
            grid[y][x0 + 1 + (y // 3) % 2] = rgb(ink)
        grid[9][x0] = grid[9][x0 + 3] = shade(rgb(paper), 0.8)
    return grid


def textures():
    """The drawn textures: what the bake paints from, and what tools/model_zfight.py reads to tell flat colours apart. Once the bake exists the pack
    ships the baked textures instead (baked(), files())."""
    return {f'{NAME}_art': art(), f'{NAME}_palette': palette()}


def baked():
    return BAKE_MAP.exists()


def files():
    """Ready-made PNGs for the block textures: the bake's atlas."""
    out = {f'{NAME}_bake': BAKE_PNG.read_bytes()} if BAKE_PNG.exists() else {}
    if GLOW_PNG.exists():
        out[f'{NAME}_glow'] = GLOW_PNG.read_bytes()
    return out


def mcmetas():
    """The timing files of the animated textures: the glow strip's frames are as wide as the strip and as tall as the map says."""
    if not BAKE_MAP.exists():
        return {}
    anim = json.loads(BAKE_MAP.read_text(encoding='utf-8')).get('animation')
    if not anim:
        return {}
    return {f'{NAME}_glow': {'animation': {'frametime': anim['frametime'], 'width': anim['frame'][0], 'height': anim['frame'][1]}}}


STALE = [f'{NAME}_art', f'{NAME}_palette']        # the first version's textures, which the pack no longer ships


# ---- the model: Blockbench's export, with the bake's textures ------------------------------------------------------------------------
# The .bbmodel holds the geometry and a material for every face (vanilla stone, bamboo and obsidian, or a swatch of the palette). tools/altar_bake.py
# (offline, needs numpy) turns that into shading: it casts rays for ambient occlusion, bevels the edges and paints each material (masonry, moss,
# hammered gold, bamboo fibre, leaf veins, woven cord...), giving every face its own sprite in one atlas, art/blockbench/wager_altar_bake.png, and
# writes where each face's sprite is (wager_altar_bake.json). model() applies that map to the export, so the shipped model samples the atlas; the
# faces with `art` (the star, the crest, the tags) keep their texture. The map records a hash of the geometry: change the model in Blockbench and
# model() stops with a message until the bake is run again.

BLOCKBENCH = pathlib.Path(__file__).resolve().parent.parent / 'art' / 'blockbench'
EXPORT = BLOCKBENCH / f'{NAME}.json'
BAKE_PNG = BLOCKBENCH / f'{NAME}_bake.png'
BAKE_MAP = BLOCKBENCH / f'{NAME}_bake.json'
GLOW_PNG = BLOCKBENCH / f'{NAME}_glow.png'       # the animated strip of the parts that move


def geometry_hash(elements):
    """A hash of the cubes (names, corners, rotations, which faces exist), not of their UVs or textures: what the bake depends on."""
    import hashlib
    key = [[e.get('name'), [round(v, 4) for v in e['from']], [round(v, 4) for v in e['to']], e.get('rotation'), sorted(e['faces'])] for e in elements]
    return hashlib.sha1(json.dumps(key, sort_keys=True).encode()).hexdigest()[:16]


def export(ns='ascensionlib'):
    """Blockbench's export as it is."""
    data = json.loads(EXPORT.read_text(encoding='utf-8'))
    assert all(t.startswith((f'{ns}:block/{NAME}_', 'block/', 'minecraft:block/')) for t in data['textures'].values()), data['textures']
    return data


def model(ns='ascensionlib'):
    """The item model for the pack: the export with each baked face pointed at its sprite in the atlas."""
    data = export(ns)
    if not BAKE_MAP.exists():
        return data
    baked = json.loads(BAKE_MAP.read_text(encoding='utf-8'))
    if baked['geometry'] != geometry_hash(data['elements']):
        raise SystemExit(f'{EXPORT.name} changed since the bake: run  py -3 tools/altar_bake.py  (needs numpy) and commit the result')
    for element in data['elements']:
        for face, uv in baked['faces'].get(element['name'], {}).items():
            element['faces'][face] = {'uv': uv, 'texture': '#bake'}
    for element in data['elements']:
        for face, uv in baked.get('animated_faces', {}).get(element['name'], {}).items():
            element['faces'][face] = {'uv': uv, 'texture': '#glow'}
    used = {spec['texture'][1:] for element in data['elements'] for spec in element['faces'].values()}
    data['textures'] = {k: v for k, v in data['textures'].items() if k in used or k == 'particle'}
    data['textures']['bake'] = f'{ns}:block/{NAME}_bake'
    if baked.get('animated_faces'):
        data['textures']['glow'] = f'{ns}:block/{NAME}_glow'
    if 'particle' in data['textures']:
        data['textures']['particle'] = data['textures']['bake']
    return data


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in ({} if baked() else textures()).items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    (out / f'{NAME}.json').write_text(json.dumps(model(), indent=1), encoding='utf-8')
    for name, data in files().items():
        (out / f'{name}.png').write_bytes(data)
    for name, meta in mcmetas().items():
        (out / f'{name}.png.mcmeta').write_text(json.dumps(meta, indent=2), encoding='utf-8')
    print('wrote', NAME, len(model()['elements']), 'elements')
