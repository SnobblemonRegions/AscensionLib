#!/usr/bin/env python3
"""Bakes the Regigigas trophy's texture and shading (needs numpy and Pillow: run it with `py -3`, not `python -I`). It shares the Wager Altar's pass
(tools/altar_bake.py): geometry, ambient occlusion, noise, packing.

The Blockbench model (art/blockbench/regigigas_trophy.json) gives every face a flat swatch of a palette. This gives every face its own sprite at 4 texels to
a model unit: white hide with cool shadows, yellow armour with a soft light in the middle of each plate, leafy moss, cut gems with a glint, the worn floor
of the heart room with its joints, and lit eyes.

    py -3 tools/trophy_bake.py
    py -3 tools/trophy_bake.py --preview out.png [yaw pitch [fov [x y z]]]
"""
import json
import pathlib
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import altar_bake as B  # noqa: E402
import trophy_art as T  # noqa: E402

ATLAS_W = 512


def grain(c, amount, seed, size=1.6):
    """The pixel texture of the game's own Pokemon and blocks: soft patches a few texels across in three tones, and single lighter and darker texels."""
    patch = np.clip(np.round((B.fbm(c.Pw * size, seed) - 0.5) * 4), -1, 1)
    speck = (c.rnd > 0.92).astype(float) - (c.rnd < 0.08)
    return (1 + amount * (0.7 * patch + 0.8 * speck))[:, None]


def steps(t, colors):
    """Hard-edged tones, as pixel art has them: t 0..1 picks one of the colours (dark to light)."""
    colors = np.array(colors, float)
    return colors[np.clip((t * len(colors)).astype(int), 0, len(colors) - 1)]


def light(c, seed, spread=0.16):
    """0..1 over a face: brightest a little above its middle, broken up by noise so the tones meet in ragged edges."""
    d = np.sqrt(((c.fu - 0.5) * 1.25) ** 2 + ((c.fv - 0.38) * 1.0) ** 2)
    return np.clip(1 - d * 1.35 + spread * (c.rnd - 0.5) + 0.35 * (B.fbm(c.Pw * 1.3, seed) - 0.5), 0, 0.999)


def paint(c, mat, face, name):
    if mat == 'white':
        t = light(c, 11) * (0.86 if c.dirn == 'down' else 1)
        rgb = steps(t * 0.75 + 0.25, [(186, 179, 196), (205, 199, 210), (222, 217, 224), (234, 231, 235), (242, 240, 242)])
        return rgb * grain(c, 0.025, 12), 0.0
    if mat == 'cream':
        return steps(light(c, 13) * 0.7 + 0.3, [(166, 157, 160), (188, 179, 178), (206, 198, 194), (222, 215, 210)]) * grain(c, 0.03, 14), 0.0
    if mat == 'yellow':
        rgb = steps(light(c, 15, 0.22), [(196, 142, 44), (214, 164, 48), (232, 188, 58), (244, 210, 82), (251, 226, 116)])
        return rgb * grain(c, 0.03, 16), 0.0
    if mat == 'yellow_d':
        return steps(light(c, 17), [(142, 98, 34), (164, 116, 38), (184, 134, 44)]) * grain(c, 0.04, 18), 0.0
    if mat == 'black':
        c.bevel = 0.5
        return steps(light(c, 19), [(38, 37, 44), (47, 46, 54), (58, 57, 66)]) * grain(c, 0.05, 20), 0.0
    if mat in ('moss', 'moss_d'):
        # small leaves: rows of scalloped tufts, each lit on top and dark beneath, every other row shifted by half
        c.bevel = 0.4
        row = c.tj // 3
        cell = (c.ti + (row % 2) * 2) % 4
        y = c.tj % 3
        tip = np.where(y == 0, np.where((cell == 1) | (cell == 2), 3, 1), np.where(y == 1, np.where(cell == 0, 1, 2), np.where(cell == 3, 0, 1)))
        tone = np.clip(tip + (c.rnd > 0.86).astype(int) - (c.rnd < 0.14), 0, 3)
        colors = [(34, 74, 52), (52, 102, 62), (72, 130, 72), (98, 158, 84)] if mat == 'moss' else [(28, 62, 46), (42, 86, 56), (58, 108, 64), (76, 130, 74)]
        return np.array(colors, float)[tone], 0.0
    if mat in ('red', 'blue', 'steel'):
        colors = {'red': [(150, 28, 36), (196, 42, 44), (228, 66, 58), (250, 120, 100)], 'blue': [(36, 104, 168), (58, 146, 210), (88, 184, 236), (160, 222, 250)],
                  'steel': [(120, 124, 132), (150, 155, 162), (180, 184, 190), (212, 215, 220)]}[mat]
        t = np.clip(1 - (c.fu * 0.45 + c.fv * 0.75) + 0.1 * (c.rnd - 0.5), 0, 0.999)
        rgb = steps(t, colors)
        if c.dirn == 'south' and c.nu >= 3:
            rgb[(c.ti == 1) & (c.tj == 1)] = (255, 250, 244)                                    # the glint
        return rgb, 0.0
    if mat == 'stone':
        c.bevel, c.ao = 0.0, 0.9                                                              # many strips make one floor: no rim round each
        x, z = c.Pw[:, 0] - 8, c.Pw[:, 2] - 8
        r, a = np.hypot(x, z), np.degrees(np.arctan2(z, x)) % 360
        ring = np.floor(r / 2.45)
        n = np.where(ring < 1, 1, np.where(ring < 2, 8, 12))
        sector = np.floor(a / (360 / n))
        tint = 0.93 + 0.14 * B._h(ring, sector, 3, 21)
        rgb = np.array([139.0, 136.0, 133.0])[None, :] * tint[:, None] * grain(c, 0.06, 22, 2.2)
        if c.dirn == 'up':
            along = np.minimum(a % (360 / n), 360 / n - a % (360 / n)) * np.pi / 180 * r
            joint = (np.abs(r / 2.45 - np.round(r / 2.45)) * 2.45 < 0.13) & (r > 1) | (along < 0.13) & (ring >= 1)
            rgb[joint] *= 0.66
            crack = (np.abs(B.fbm(c.Pw * 0.9, 23) - 0.5) < 0.007) & ~joint
            rgb[crack] *= 0.7
        return rgb, 0.0
    if mat == 'deep':
        c.bevel = 0.0
        y = c.Pw[:, 1]
        rgb = np.array([74.0, 74.0, 84.0])[None, :] * grain(c, 0.09, 24, 2.0)
        rgb[np.abs(y - 0.62) < 0.13] *= 0.74                                                   # one course of tiles under another
        return rgb, 0.0
    if mat == 'gold':
        return B.metal(c, (232, 180, 62), 1.1)
    if mat == 'glow':
        c.bevel = 0.0
        return np.tile(np.array([255.0, 240.0, 178.0]), (len(c.fu), 1)), 0.9
    raise SystemExit(f'{name}: no material {mat}')


def material_of(face, textures):
    u1, v1, u2, v2 = face['uv']
    return T.NAMES[int((v1 + v2) / 2 // 4) * 4 + int((u1 + u2) / 2 // 4)]


def bake():
    data = T.export()
    boxes = [B.Box(e) for e in data['elements']]
    sprites, fid = {}, 0
    for box in boxes:
        for dirn, face in box.el['faces'].items():
            sprites[(box.el['name'], dirn)] = B.bake_face(box, dirn, face, data['textures'], boxes, fid, 0.0, material_of, paint)
            fid += 1
    pos, height = B.pack(sprites, ATLAS_W)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, ATLAS_W, 4), np.uint8)
    B.paste(atlas, sprites, pos)
    Image.fromarray(atlas, 'RGBA').save(T.BAKE_PNG, optimize=False)
    T.BAKE_MAP.write_text(json.dumps({'geometry': T.geometry_hash(data['elements']), 'texels_per_unit': B.D, 'atlas': [ATLAS_W, height],
                                      'faces': B.uvs(sprites, pos, ATLAS_W, height)}, indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(sprites)} faces into {ATLAS_W}x{height} ({T.BAKE_PNG.stat().st_size // 1024} KB)')


def preview(out, yaw=28.0, pitch=16.0, fov=30.0, tx=8.0, ty=8.0, tz=8.0):
    B.render(T.model(), {'bake': np.array(Image.open(T.BAKE_PNG).convert('RGB'))}, out, yaw, pitch, 800, (tx, ty, tz), 40.0, fov)
    print('preview', out)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        preview(sys.argv[2], *(float(a) for a in sys.argv[3:]))
    else:
        bake()
