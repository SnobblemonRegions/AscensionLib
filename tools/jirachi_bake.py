#!/usr/bin/env python3
"""Bakes the Jirachi statue's texture and shading (needs numpy and Pillow: run it with `py -3`, not `python -I`). It shares the Wager Altar's pass
(tools/altar_bake.py): geometry, ambient occlusion, noise, packing.

The Blockbench model (art/blockbench/jirachi_statue.json) gives every face a flat swatch of a 16-colour palette. This gives every face its own sprite at 4
texels to a model unit (the statue is drawn about five blocks tall, so a texel is a twentieth of a block): pearl-white glaze that is shaded as a rounded
body and head though they are built of cubes, a faint cool shadow and a soft sheen; hammered gold and star-yellow metal; the belly's glowing third eye;
paper wish tags with fibre; and ambient occlusion from rays cast against the model's own cubes.

    py -3 tools/jirachi_bake.py
    py -3 tools/jirachi_bake.py --preview out.png [yaw pitch [fov [x y z]]]
"""
import json
import pathlib
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import altar_bake as B  # noqa: E402
import jirachi_art as Jr  # noqa: E402

D = B.D
ACTIVE = {'head': None, 'body': None}
PEARL = {'pearl': (244, 239, 227), 'cream': (226, 216, 194), 'white': (252, 250, 246)}
METAL = {'gold': (240, 188, 48), 'gold_d': (178, 128, 28)}
PAPER = {'blue': (144, 220, 200), 'blue_d': (96, 178, 160)}
YELLOW = (255, 238, 128)                       # the hood: matte cartoon yellow, lit as a round form like the pearl


def dome(c, center, light=(-0.35, 0.85, 0.5), amb=0.94, gain=0.22, power=26):
    """Shading that follows a round shape built of cubes: lambert and a soft highlight from the direction of the point away from `center`."""
    v = c.Pw - center
    n = v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-6)
    lam = np.clip(n @ (np.array(light) / np.linalg.norm(light)), 0, 1)
    return np.round((amb + gain * lam) * 14) / 14, lam ** power


def pearl(c, name):
    """Glazed white: lit as a round form, cooler in the shade, with a faint glaze mottle and a soft sheen."""
    base = np.array(PEARL[name], float)
    centre = ACTIVE['head'] if c.name.startswith(('head_', 'eye', 'mouth', 'blush', 'crown')) else ACTIVE['body']
    own = c.name.startswith(('arm_',))
    if own or centre is None:
        centre = np.array(c.Pw).mean(axis=0) - np.array([0, 0.5, 0])
    mult, spec = dome(c, centre)
    cool = np.array([0.93, 0.96, 1.03])
    shade = np.clip(1.0 - mult, 0, 1)[:, None]
    rgb = base[None, :] * mult[:, None] * (1 - shade * 0.35 + shade * 0.35 * cool[None, :])
    rgb = rgb * (0.975 + 0.05 * B.fbm(c.P * 2.6, 211))[:, None] + spec[:, None] * 34
    return rgb, 0.0


def paint(c, mat, face, element_name):
    kind, name = mat
    if name == 'white' and element_name.startswith('eye_hi'):                   # the glints in the eyes stay pure white
        return B.plain(c, (255, 255, 255), 0.0, 5)
    if name in PEARL:
        return pearl(c, name)
    if name == 'yellow':
        rgb, e = B.plain(c, YELLOW, 0.06, 181)
        centre = ACTIVE['head'] if ACTIVE['head'] is not None else np.array(c.Pw).mean(axis=0)
        mult, spec = dome(c, centre, amb=0.90, gain=0.24)
        return rgb * mult[:, None] + spec[:, None] * 22, e
    if name in METAL:
        return B.metal(c, METAL[name], 1.1)
    if name == 'glow':
        c.t = 0.0
        return B.glow(c, (122, 224, 250))
    if name == 'ink':
        rgb, e = B.plain(c, (40, 43, 66), 0.10, 151)
        return rgb + (c.fv < 0.25)[:, None] * 6.0, e
    if name in PAPER:
        rgb, e = B.paper(c, PAPER[name])
        stripe = ((c.tj % 3) == 1) & (c.nv >= 6)
        return rgb * np.where(stripe, 0.93, 1.0)[:, None], e
    if name == 'blush':
        return B.plain(c, (240, 176, 192), 0.08, 223)
    return B.plain(c, np.array((255, 0, 255.0)))


def material_of(face, textures):
    u1, v1, u2, v2 = face['uv']
    cell = int((v1 + v2) / 2 // 4) * 4 + int((u1 + u2) / 2 // 4)
    return ('swatch', Jr.NAMES[cell])


def centre(boxes, prefixes):
    cs = [b.center for b in boxes if b.el['name'].startswith(prefixes)]
    return np.mean(cs, axis=0) if cs else None


def bake():
    data = Jr.export()
    tex = data['textures']
    boxes = [B.Box(e) for e in data['elements']]
    ACTIVE['head'], ACTIVE['body'] = centre(boxes, ('head_',)), centre(boxes, ('body_', 'neck'))
    static, fid = {}, 0
    for box in boxes:
        for dirn, face in box.el['faces'].items():
            static[(box.el['name'], dirn)] = B.bake_face(box, dirn, face, tex, boxes, fid, 0.0, material_of, paint)
            fid += 1
    pos, height = B.pack(static)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, B.ATLAS_W, 4), np.uint8)
    B.paste(atlas, static, pos)
    Image.fromarray(atlas, 'RGBA').save(Jr.BAKE_PNG, optimize=False)
    Jr.BAKE_MAP.write_text(json.dumps({'geometry': Jr.geometry_hash(data['elements']), 'texels_per_unit': D, 'atlas': [B.ATLAS_W, height],
                                       'faces': B.uvs(static, pos, B.ATLAS_W, height)}, indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(static)} faces into {B.ATLAS_W}x{height} ({Jr.BAKE_PNG.stat().st_size // 1024} KB)')


def preview(out, yaw=30.0, pitch=14.0, fov=34.0, tx=8.0, ty=9.0, tz=8.0):
    model = Jr.model()
    sheets = {'bake': np.array(Image.open(Jr.BAKE_PNG).convert('RGB'))}
    B.render(model, sheets, out, yaw, pitch, 900, (tx, ty, tz), 60.0, fov)
    print('preview', out)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        preview(sys.argv[2], *(float(a) for a in sys.argv[3:]))
    else:
        bake()
