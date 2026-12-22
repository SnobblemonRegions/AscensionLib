"""Builds the Charting Atlas's models (tools/atlas_model.py) in Blockbench and saves what the pack ships: art/blockbench/atlas_*.bbmodel,
Blockbench's Java exports beside them, and their textures in art/blockbench/textures.

Needs numpy, pillow, websockets and a Blockbench started for this with its debug port (a profile of its own, so your own one is untouched):
  Blockbench.exe --remote-debugging-port=9333 --remote-allow-origins=* --user-data-dir=<an empty folder>
then: python tools/atlas_blockbench.py
"""
import asyncio
import base64
import io
import json
import pathlib
import sys
import urllib.request

import numpy as np
import websockets
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import atlas_model as am

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / 'art' / 'blockbench'
TEXTURES = OUT / 'textures'
PORT = 9333

# how the whole atlas sits in the hand, the inventory and on the ground (it is about two blocks tall, so it is drawn small)
ITEM_DISPLAY = {
    'gui': {'rotation': [20, 30, 0], 'translation': [0, -3.6, 0], 'scale': [0.44, 0.44, 0.44]},
    'ground': {'translation': [0, 1, 0], 'scale': [0.2, 0.2, 0.2]},
    'fixed': {'translation': [0, -3, 0], 'scale': [0.4, 0.4, 0.4]},
    'thirdperson_righthand': {'rotation': [60, 45, 0], 'translation': [0, 0, 0], 'scale': [0.24, 0.24, 0.24]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, -1.5, 0], 'scale': [0.18, 0.18, 0.18]},
    'head': {'translation': [0, 12, 0], 'scale': [0.5, 0.5, 0.5]},
}


async def _call(ws, ident, method, params):
    await ws.send(json.dumps({'id': ident, 'method': method, 'params': params}))
    while True:
        reply = json.loads(await ws.recv())
        if reply.get('id') == ident:
            return reply


def evaluate(expression):
    """Runs a script in Blockbench and returns its value."""
    async def go():
        url = json.load(urllib.request.urlopen(f'http://127.0.0.1:{PORT}/json'))[0]['webSocketDebuggerUrl']
        async with websockets.connect(url, max_size=400 * 1024 * 1024) as ws:
            reply = await _call(ws, 1, 'Runtime.evaluate', {'expression': expression, 'awaitPromise': True, 'returnByValue': True})
            result = reply.get('result', {})
            if 'exceptionDetails' in result:
                raise RuntimeError(result['exceptionDetails'].get('exception', {}).get('description', str(result['exceptionDetails'])))
            return result.get('result', {}).get('value')
    return asyncio.run(go())


def png(array):
    out = io.BytesIO()
    Image.fromarray(array, 'RGBA').save(out, 'PNG', optimize=True)
    return out.getvalue()


BUILD = """(async () => {
  const spec = %s;
  newProject(Formats.java_block);
  Project.name = spec.name; Project.texture_width = spec.size; Project.texture_height = spec.size;
  Project.java_block_version = '1.9.0';
  const tex = new Texture({name: spec.sheet + '.png'}).fromDataURL(spec.data).add(false);
  await new Promise(r => { const wait = () => tex.img && tex.img.complete && tex.img.naturalWidth ? r() : setTimeout(wait, 30); wait(); });
  await new Promise(r => setTimeout(r, 100));
  tex.namespace = 'ascensionlib'; tex.folder = 'block'; tex.uv_width = spec.size; tex.uv_height = spec.size;
  const groups = {};
  for (const c of spec.cubes) {
    const rotation = [0, 0, 0];
    if (c.rot) rotation['xyz'.indexOf(c.rot.axis)] = c.rot.angle;
    const cube = new Cube({name: c.name, from: c.from, to: c.to, origin: c.rot ? c.rot.origin : [8, 8, 8], rotation, autouv: 0, box_uv: false});
    if (!groups[c.group]) groups[c.group] = new Group({name: c.group}).init();
    cube.addTo(groups[c.group]).init();
    for (const [dir, face] of Object.entries(cube.faces)) {
      if (!c.uv[dir]) { face.texture = null; continue; }
      face.uv = c.uv[dir]; face.texture = tex.uuid; face.tint = spec.tint ? 0 : -1;
    }
  }
  Canvas.updateAll();
  const out = {bb: Codecs.project.compile(), java: Codecs.java_block.compile(), cubes: Cube.all.length};
  return out;
})()"""


def main():
    TEXTURES.mkdir(parents=True, exist_ok=True)
    parts = am.models()
    sizes = am.layout(parts)
    sheets = {}
    for sheet, size in sizes.items():
        frames, ticks = am.ANIMATED.get(sheet, (1, 0))
        images = [am.picture(parts, sheet, size, frame) for frame in range(frames)]
        sheets[sheet] = images[0]
        if sheet in {am.SHEET[name] for name in am.SIDED}:
            (TEXTURES / f'{sheet}_side.png').write_bytes(png(am.picture(parts, sheet, size, facing='side')))
        (TEXTURES / f'{sheet}.png').write_bytes(png(np.concatenate(images, 0)))
        if ticks:
            (TEXTURES / f'{sheet}.png.mcmeta').write_text(json.dumps({'animation': {'frametime': ticks}}, indent=2) + '\n', encoding='utf-8')
        print(f'{sheet}: {size} px' + (f', {frames} frames' if frames > 1 else ''))
    for name, cubes in parts.items():
        sheet = am.SHEET[name]
        spec = {'name': name, 'sheet': sheet, 'size': sizes[sheet], 'tint': name in am.TINTED,
                'data': 'data:image/png;base64,' + base64.b64encode(png(sheets[sheet])).decode(),
                'cubes': [{'name': c['name'], 'group': c['name'].split('_')[0], 'from': c['from'], 'to': c['to'], 'rot': c['rot'],
                           'uv': c['uv']} for c in cubes]}
        result = evaluate(BUILD % json.dumps(spec))
        model = json.loads(result['java'])
        assert len(model['elements']) == len(cubes), (name, len(model['elements']), len(cubes))
        # Blockbench writes the UVs in sixteenths of the picture: check they say what was laid out
        first = model['elements'][0]
        face, got = next(iter(first['faces'].items()))
        match = [c for c in cubes if c['name'] == first['name'] and c['from'] == first['from'] and face in c['uv']]
        assert any(all(abs(got['uv'][i] - c['uv'][face][i] * 16 / sizes[sheet]) < 1e-3 for i in range(4)) for c in match), (name, got['uv'])
        model['credit'] = f'AscensionLib: art/blockbench/{name}.bbmodel, made in Blockbench'
        used = {face['texture'] for element in model['elements'] for face in element['faces'].values()}
        assert len(used) == 1, (name, used)
        model['textures'] = {used.pop().lstrip('#'): f'ascensionlib:block/{sheet}', 'particle': f'ascensionlib:block/{sheet}'}
        if name == 'charting_atlas':
            model['display'] = ITEM_DISPLAY
        model.pop('groups', None)
        (OUT / f'{name}.json').write_text(json.dumps(model, separators=(',', ':')) + '\n', encoding='utf-8')
        (OUT / f'{name}.bbmodel').write_text(result['bb'], encoding='utf-8')
        if name in am.SIDED:        # the same cubes painted for facing east or west: only the picture differs
            side = {'parent': f'ascensionlib:item/{name}', 'textures': {key: f'{value}_side' for key, value in model['textures'].items()}}
            (OUT / f'{name}_side.json').write_text(json.dumps(side, separators=(',', ':')) + '\n', encoding='utf-8')
        print(f'{name}: {len(cubes)} cubes, {sum(len(c["faces"]) for c in cubes)} faces')


if __name__ == '__main__':
    main()
