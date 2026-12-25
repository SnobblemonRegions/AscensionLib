"""The Regigigas trophy, as a 3D model for the resource pack: Regigigas on one knee on the round floor of the Sleeping Colossus, what a player gets for beating
it the first time. Placed, it is a station (station/Station.TROPHY) drawn by two item displays: this model, and the same seven eyes a hair further out at full
brightness (a model cannot make some of its faces glow by itself).

The model's source is the Blockbench project art/blockbench/regigigas_trophy.bbmodel. To change it: open it in Blockbench, edit, save, then
File > Export > Export Block/Item Model over art/blockbench/regigigas_trophy.json (Java format 1.9 - 1.21.5), run  py -3 tools/trophy_bake.py  and then
tools/build_resourcepack.py. Check it for z-fighting with:
    python -I tools/model_zfight.py art/blockbench/regigigas_trophy.json tools/trophy_art.py

The model stands on the floor of one block (16 units) and faces south (+z). Its only own texture is a palette of 4x4 swatches that every part samples;
tools/trophy_bake.py paints and shades each face from that.
usage (preview): python -I tools/trophy_art.py <out dir>     writes the palette and the models
"""
import hashlib
import importlib.util
import json
import pathlib
import sys

_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

NAME = 'regigigas_trophy'
EYES = 'regigigas_trophy_eyes'
MODEL_NUMBER = 8331                       # on the knowledge book, after the wish tags (8311-8328): never change
EYES_MODEL_NUMBER = 8332                  # only the lit eyes, drawn over a placed trophy: never change
EYES_OUT = 0.04                           # how far the lit eyes stand in front of the model's own, so the two never flicker

SWATCHES = ['#e2dcce', '#bdb39c', '#d8ac30', '#a27a1e',      # white (its body), cream (its fingers), yellow (its armour), dark yellow (the armour's bands)
            '#2b2a31', '#4e7c36', '#38602a', '#c8342c',      # black (its stripes and sockets), moss, dark moss, red (Regirock's gem)
            '#4296ce', '#b0b6be', '#86837c', '#686662',      # blue (Regice's), steel (Registeel's), stone (the floor), dark stone (its joints)
            '#42424c', '#f0bc3c', '#ffd678']                 # deepslate (the base), gold (the rim), glow (the eyes)
NAMES = ['white', 'cream', 'yellow', 'yellow_d', 'black', 'moss', 'moss_d', 'red', 'blue', 'steel', 'stone', 'stone_d', 'deep', 'gold', 'glow']
NAMES += [f'spare{i}' for i in range(16 - len(NAMES))]
SWATCHES += ['#ff00ff'] * (16 - len(SWATCHES))
S = {name: i for i, name in enumerate(NAMES)}


def palette():
    grid = [[None] * 16 for _ in range(16)]
    for i, h in enumerate(SWATCHES):
        base = (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16))
        for y in range(4):
            f = 1.0 if NAMES[i] == 'glow' else 1.08 if y == 0 else 0.88 if y == 3 else 1.0
            for x in range(4):
                grid[(i // 4) * 4 + y][(i % 4) * 4 + x] = tuple(min(255, int(v * f)) for v in base) + (255,)
    return grid


def swatch(name):
    """The UV of a swatch's centre, inset so nothing bleeds from a neighbour."""
    x, y = (S[name] % 4) * 4, (S[name] // 4) * 4
    return [x + 0.5, y + 0.5, x + 3.5, y + 3.5]


def textures():
    """The drawn texture: what the bake paints from, and what tools/model_zfight.py reads to tell flat colours apart."""
    return {f'{NAME}_palette': palette()}


BLOCKBENCH = pathlib.Path(__file__).resolve().parent.parent / 'art' / 'blockbench'
EXPORT = BLOCKBENCH / f'{NAME}.json'
BAKE_PNG = BLOCKBENCH / f'{NAME}_bake.png'
BAKE_MAP = BLOCKBENCH / f'{NAME}_bake.json'


def geometry_hash(elements):
    """A hash of the cubes (names, corners, rotations, which faces exist), not of their UVs or textures: what the bake depends on."""
    key = [[e.get('name'), [round(v, 4) for v in e['from']], [round(v, 4) for v in e['to']], e.get('rotation'), sorted(e['faces'])] for e in elements]
    return hashlib.sha1(json.dumps(key, sort_keys=True).encode()).hexdigest()[:16]


def export(ns='ascensionlib'):
    """Blockbench's export as it is."""
    data = json.loads(EXPORT.read_text(encoding='utf-8'))
    assert all(t == f'{ns}:block/{NAME}_palette' for t in data['textures'].values()), data['textures']
    return data


def model(ns='ascensionlib'):
    """The item model for the pack: the export, each face pointed at its sprite in the baked atlas."""
    data = export(ns)
    baked = json.loads(BAKE_MAP.read_text(encoding='utf-8'))
    if baked['geometry'] != geometry_hash(data['elements']):
        raise SystemExit(f'{EXPORT.name} changed since the bake: run  py -3 tools/trophy_bake.py  (needs numpy) and commit the result')
    for element in data['elements']:
        for face, uv in baked['faces'][element['name']].items():
            element['faces'][face] = {'uv': uv, 'texture': '#bake'}
    data['textures'] = {'bake': f'{ns}:block/{NAME}_bake', 'particle': f'{ns}:block/{NAME}_bake'}
    data.pop('groups', None)
    data['display'] = DISPLAY
    return data


# In hands, slots and frames; a placed trophy uses none of these.
DISPLAY = {
    'gui': {'rotation': [24, 28, 0], 'translation': [0, -1.1, 0], 'scale': [0.72, 0.72, 0.72]},
    'ground': {'translation': [0, 3, 0], 'scale': [0.45, 0.45, 0.45]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, -1, 0], 'scale': [0.8, 0.8, 0.8]},
    'head': {'translation': [0, 14, 0]},
    'thirdperson_righthand': {'rotation': [70, 20, 0], 'translation': [0, 2.5, 1], 'scale': [0.4, 0.4, 0.4]},
    'thirdperson_lefthand': {'rotation': [70, 20, 0], 'translation': [0, 2.5, 1], 'scale': [0.4, 0.4, 0.4]},
    'firstperson_righthand': {'rotation': [4, -28, 0], 'translation': [0, 2.2, 0], 'scale': [0.34, 0.34, 0.34]},
    'firstperson_lefthand': {'rotation': [4, -28, 0], 'translation': [0, 2.2, 0], 'scale': [0.34, 0.34, 0.34]},
}


def eyes_model(ns='ascensionlib'):
    """Only the lit eyes' fronts, a hair in front of where the model has them."""
    data = model(ns)
    eyes = []
    for e in data['elements']:
        if not e['name'].startswith('pupil_'):
            continue
        z = round(e['to'][2] + EYES_OUT, 4)
        eyes.append({'name': e['name'], 'from': [e['from'][0], e['from'][1], round(z - 0.02, 4)], 'to': [e['to'][0], e['to'][1], z],
                     'faces': {'south': e['faces']['south']}})
    assert len(eyes) == 7, len(eyes)
    return {'credit': data.get('credit', ''), 'textures': data['textures'], 'elements': eyes}


def files():
    return {f'{NAME}_bake': BAKE_PNG.read_bytes()}


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    (out / f'{NAME}_palette.png').write_bytes(pixel_art.png_bytes(palette()))
    if BAKE_MAP.exists():
        for name, make in ((NAME, model), (EYES, eyes_model)):
            (out / f'{name}.json').write_text(json.dumps(make(), indent=1), encoding='utf-8')
    print('wrote', NAME)
