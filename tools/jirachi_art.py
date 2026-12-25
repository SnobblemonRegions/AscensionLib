"""The Jirachi statue of the Wishing Shrine, as a 3D model for the resource pack. It is not a block and not an item players hold: the shrine's build command
(station/LandmarkCommands) places it as one item display, a knowledge book with model number 8301 (ItemModelOverrides.STATUE_MODEL), scaled up and
floating over the plinth. Without the pack the same display draws a small statue of vanilla blocks instead.

The model's source is the Blockbench project art/blockbench/jirachi_statue.bbmodel. To change it: open it in Blockbench, edit, save, then
File > Export > Export Block/Item Model over art/blockbench/jirachi_statue.json (Java format 1.9 - 1.21.5), run  py -3 tools/jirachi_bake.py  and then
tools/build_resourcepack.py. Check it for z-fighting with:
    python -I tools/model_zfight.py art/blockbench/jirachi_statue.json tools/jirachi_art.py

The model fills one block (16 units) from its floor and faces south (+z), the display scales it. Its only own texture is a palette of 4x4 swatches that
every part samples; tools/jirachi_bake.py paints and shades each face from that (white glaze, matte yellow, the dark eyes, the teal paper tags).
usage (preview): python -I tools/jirachi_art.py <out dir>     writes the palette and the model
"""
import importlib.util
import json
import pathlib
import sys

_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

NAME = 'jirachi_statue'
MODEL_NUMBER = 8301                       # on the knowledge book, like the desk (8121) and the altar (8122): never change
HAPPY_MODEL_NUMBER = 8302                 # the statue standing and smiling, for a while after a wish (station/LandmarkProps): never change
PRESENT_MODEL_NUMBER = 8303               # standing with arms out, holding the cord of wish tags while a wish turns (station/ShrineRite): never change
CHEER_MODEL_NUMBER = 8304                 # the same, smiling, once the tags have answered: never change

# The statue's poses. calm: meditating, what players walk up to. happy: after a wish. present: eyes open, holding the wish tags' cord out. cheer: that, smiling.
# A cube named calm_*, happy_* or present_* belongs to the poses whose prefixes below name it; every other cube belongs to all of them.
_STANDING = ('happy_leg', 'happy_foot', 'happy_cuff', 'happy_mark')
_HOLDING = ('present_arm', 'present_forearm', 'present_wrist', 'present_hand', 'present_thumb')
POSES = {'calm': ('calm_',),
         'happy': ('happy_',),
         'present': _STANDING + _HOLDING + ('present_eye', 'present_mouth'),
         'cheer': _STANDING + _HOLDING + ('happy_cheek', 'happy_eye', 'happy_mouth', 'happy_tongue')}
MOODS = tuple(POSES)
POSED = ('calm_', 'happy_', 'present_')   # what a cube's name starts with when it belongs to some poses only


def rgb(h):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)


# ---- the palette: 4x4 swatches, each lit from the top (light row, body, shadow row); the light-giving ones stay flat ---------------------

SWATCHES = ['#f3eee2', '#e2d9c4', '#e2b93b', '#a07a1c',      # pearl, cream (the shaded underside), gold, dark gold
            '#8fe8ff', '#1e2547', '#90dcc8', '#5fb4a0',      # glow (the belly's eye), ink (eyes, mouth), tag teal, dark tag teal
            '#f7e27a', '#b9c5d6', '#ffffff', '#f5b9c8']      # star yellow (the hood), halo silver, white (eye glints), blush
NAMES = ['pearl', 'cream', 'gold', 'gold_d', 'glow', 'ink', 'blue', 'blue_d', 'yellow', 'halo', 'white', 'blush']
NAMES += [f'spare{i}' for i in range(16 - len(NAMES))]
SWATCHES += ['#ff00ff'] * (16 - len(SWATCHES))
S = {name: i for i, name in enumerate(NAMES)}
FLAT = ('glow',)


def palette():
    grid = [[None] * 16 for _ in range(16)]
    for i, hexc in enumerate(SWATCHES):
        base = rgb(hexc)
        x0, y0 = (i % 4) * 4, (i // 4) * 4
        for y in range(4):
            for x in range(4):
                f = 1.0 if NAMES[i] in FLAT else 1.08 if y == 0 else 0.88 if y == 3 else 1.0
                grid[y0 + y][x0 + x] = shade(base, f)
    return grid


def swatch(name):
    """The UV of a swatch's centre, inset so nothing bleeds from a neighbour."""
    i = S[name]
    x0, y0 = (i % 4) * 4, (i // 4) * 4
    return [x0 + 0.5, y0 + 0.5, x0 + 3.5, y0 + 3.5]


def textures():
    """The drawn texture: what the bake paints from, and what tools/model_zfight.py reads to tell flat colours apart."""
    return {f'{NAME}_palette': palette()}


def baked():
    return BAKE_MAP.exists()


def files():
    return {f'{NAME}_bake': BAKE_PNG.read_bytes()} if BAKE_PNG.exists() else {}


def mcmetas():
    return {}


STALE = [f'{NAME}_palette']                  # the drawn palette is only the bake's input: once baked, the pack ships the atlas alone

BLOCKBENCH = pathlib.Path(__file__).resolve().parent.parent / 'art' / 'blockbench'
EXPORT = BLOCKBENCH / f'{NAME}.json'
BAKE_PNG = BLOCKBENCH / f'{NAME}_bake.png'
BAKE_MAP = BLOCKBENCH / f'{NAME}_bake.json'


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


def face_of(elements, mood):
    """The cubes of one pose's model: the shared ones and its own face and limbs."""
    return [e for e in elements if not e['name'].startswith(POSED) or e['name'].startswith(POSES[mood])]


def model(ns='ascensionlib', mood='calm'):
    """An item model for the pack: the export in one state, each baked face pointed at its sprite in the atlas."""
    data = export(ns)
    if not BAKE_MAP.exists():
        data['elements'] = face_of(data['elements'], mood)
        return data
    baked_map = json.loads(BAKE_MAP.read_text(encoding='utf-8'))
    if baked_map['geometry'] != geometry_hash(data['elements']):
        raise SystemExit(f'{EXPORT.name} changed since the bake: run  py -3 tools/jirachi_bake.py  (needs numpy) and commit the result')
    data['elements'] = face_of(data['elements'], mood)
    for element in data['elements']:
        sprites = dict(baked_map['faces'].get(element['name'], {}))
        sprites.update(baked_map.get(mood, {}).get(element['name'], {}))    # where this pose changes a cube's shading
        for face, uv in sprites.items():
            element['faces'][face] = {'uv': uv, 'texture': '#bake'}
    used = {spec['texture'][1:] for element in data['elements'] for spec in element['faces'].values()}
    data['textures'] = {k: v for k, v in data['textures'].items() if k in used or k == 'particle'}
    data['textures']['bake'] = f'{ns}:block/{NAME}_bake'
    if 'particle' in data['textures']:
        data['textures']['particle'] = data['textures']['bake']
    return data


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in ({} if baked() else textures()).items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    if EXPORT.exists():
        (out / f'{NAME}.json').write_text(json.dumps(model(), indent=1), encoding='utf-8')
    for name, data in files().items():
        (out / f'{name}.png').write_bytes(data)
    print('wrote', NAME)
