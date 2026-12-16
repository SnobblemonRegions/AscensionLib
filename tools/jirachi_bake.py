#!/usr/bin/env python3
"""Bakes the Jirachi statue's texture and shading (needs numpy and Pillow: run it with `py -3`, not `python -I`). It shares the Wager Altar's pass
(tools/altar_bake.py): geometry, ambient occlusion, noise, packing.

The Blockbench model (art/blockbench/jirachi_statue.json) gives every face a flat swatch of a 16-colour palette. This gives every face its own sprite at 4
texels to a model unit (the statue is drawn about five blocks tall, so a texel is a twentieth of a block): pearl-white glaze that is shaded as a rounded
body and head though they are built of cubes, a faint cool shadow and a soft sheen; hammered gold and star-yellow metal; the belly's glowing third eye;
paper wish tags with fibre; and ambient occlusion from rays cast against the model's own cubes.
The pearl and the yellow carry a subtle pixel grain, and the rounded torso is painted against the game's face shading so its steps read as one curve.

    py -3 tools/jirachi_bake.py
    py -3 tools/jirachi_bake.py --preview out.png [yaw pitch [fov [x y z]]] [--happy | --present | --cheer]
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
PEARL = {'pearl': (231, 226, 214), 'cream': (214, 204, 182), 'white': (239, 237, 233)}      # below full brightness, so highlights and grain do not clip away
METAL = {'gold': (240, 188, 48), 'gold_d': (178, 128, 28)}
PAPER = {'blue': (144, 220, 200), 'blue_d': (96, 178, 160)}
STEP_TONE = {'up': 0.88, 'east': 1.09, 'west': 1.09}
YELLOW = (240, 219, 108)                       # the hood: matte cartoon yellow, lit as a round form like the pearl


def dome(c, center, light=(-0.35, 0.85, 0.5), amb=0.94, gain=0.22, power=26):
    """Shading that follows a round shape built of cubes: lambert and a soft highlight from the direction of the point away from `center`."""
    v = c.Pw - center
    n = v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-6)
    lam = np.clip(n @ (np.array(light) / np.linalg.norm(light)), 0, 1)
    return np.round((amb + gain * lam) * 14) / 14, lam ** power


def grain(c, rgb, amount, seed):
    """A subtle pixel texture, the way the game's own blocks have one: soft patches a few texels across in three tones, and a sprinkle of single lighter
    and darker texels. The patches follow model space, so they run on across neighbouring cubes."""
    patch = np.clip(np.round((B.fbm(c.Pw * 1.7, seed) - 0.5) * 4), -1, 1)
    speck = (c.rnd > 0.91).astype(float) - (c.rnd < 0.09)
    return rgb * (1 + amount * (0.7 * patch + 0.8 * speck))[:, None]


def falloff(c, rgb):
    """Upright faces get a little darker towards their lower edge. Not the torso: there it would stripe every step."""
    if c.dirn in ('up', 'down') or c.name.startswith('body_'):
        return rgb
    return rgb * (1.035 - 0.085 * c.fv)[:, None]


def under_head(c, rgb):
    """The soft shadow the big head casts on the neck and shoulders."""
    y = c.Pw[:, 1]
    return rgb * np.where(y > 6.0, 0.90, np.where(y > 5.4, 0.95, 1.0))[:, None]


def pearl(c, name):
    """Glazed white: lit as a round form, cooler in the shade, with a faint glaze mottle and a soft sheen."""
    base = np.array(PEARL[name], float)
    centre = ACTIVE['head'] if c.name.startswith(('head_', 'eye', 'mouth', 'blush', 'crown')) else ACTIVE['body']
    part = c.name.split('_', 1)[1] if c.name.startswith(Jr.POSED) else c.name
    own = part.startswith(('arm', 'forearm', 'shoulder', 'hand', 'wrist', 'thumb'))                 # an arm is its own round thing, apart from the torso
    if own or centre is None:
        centre = np.array(c.Pw).mean(axis=0) - np.array([0, 0.5, 0])
    torso = c.name.startswith('body_')
    mult, spec = dome(c, centre, amb=0.86, gain=0.30) if torso else dome(c, centre, amb=0.89, gain=0.27)
    cool = np.array([0.88, 0.93, 1.06])
    shade = np.clip(1.0 - mult, 0, 1)[:, None]
    rgb = base[None, :] * mult[:, None] * (1 - shade + shade * cool[None, :])
    rgb = grain(c, rgb, 0.040, 211) + spec[:, None] * 28
    if torso:
        rgb = under_head(c, rgb * STEP_TONE.get(c.dirn, 1.0))                   # even out the game's face shading, or every step of the round torso shows as a stripe
    if c.name == 'head_core':                                                   # the hood's brow and cheeks shade the edges of the face
        x, y = c.Pw[:, 0], c.Pw[:, 1]
        rgb = rgb * (np.where(y > 10.9, 0.91, 1.0) * np.where(np.abs(x - 8) > 2.9, 0.95, 1.0))[:, None]
    return falloff(c, rgb), 0.0


def paint(c, mat, face, element_name):
    kind, name = mat
    if element_name.startswith('body_'):                                        # a rounded torso of many strips: no rim round each, and little shadow in the steps
        c.bevel, c.ao = 0.0, 0.45
    if name == 'white' and element_name.startswith(('calm_eye_hi', 'present_eye_hi')):                   # the glints in the eyes stay pure white
        return B.plain(c, (255, 255, 255), 0.0, 5)
    if name in PEARL:
        return pearl(c, name)
    if name == 'yellow':
        rgb, e = B.plain(c, YELLOW, 0.0, 181)
        centre = ACTIVE['head'] if ACTIVE['head'] is not None else np.array(c.Pw).mean(axis=0)
        mult, spec = dome(c, centre, amb=0.83, gain=0.33)
        shade = np.clip(1.0 - mult, 0, 1)[:, None]
        rgb = rgb * mult[:, None] * (1 + shade * np.array([0.0, -0.45, -1.3]))      # shadows turn towards amber, not grey
        return falloff(c, grain(c, rgb, 0.062, 181)) + spec[:, None] * 24, e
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


def sprites_of(elements, tex):
    """Every face of one mood's model, painted with that model's cubes casting the shadows. The shared cubes come first, so their grain is the same in
    both moods and does not crawl when the face changes."""
    boxes = [B.Box(e) for e in sorted(elements, key=lambda e: e['name'].startswith(Jr.POSED))]
    ACTIVE['head'], ACTIVE['body'] = centre(boxes, ('head_',)), centre(boxes, ('body_', 'neck'))
    B._AO.clear()
    out, fid = {}, 0
    for box in boxes:
        for dirn, face in box.el['faces'].items():
            out[(box.el['name'], dirn)] = B.bake_face(box, dirn, face, tex, boxes, fid, 0.0, material_of, paint)
            fid += 1
    return out


def bake():
    data = Jr.export()
    tex = data['textures']
    static = sprites_of(Jr.face_of(data['elements'], 'calm'), tex)
    others = [m for m in Jr.MOODS if m != 'calm']
    for mood in others:
        for (name, dirn), sprite in sprites_of(Jr.face_of(data['elements'], mood), tex).items():
            if (name, dirn) not in static:
                static[(name, dirn)] = sprite
            elif not np.array_equal(static[(name, dirn)], sprite):
                static[(f'{name}@{mood}', dirn)] = sprite                # a face that this pose's cubes shade differently
    pos, height = B.pack(static)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, B.ATLAS_W, 4), np.uint8)
    B.paste(atlas, static, pos)
    Image.fromarray(atlas, 'RGBA').save(Jr.BAKE_PNG, optimize=False)
    uvs = B.uvs(static, pos, B.ATLAS_W, height)
    Jr.BAKE_MAP.write_text(json.dumps({'geometry': Jr.geometry_hash(data['elements']), 'texels_per_unit': D, 'atlas': [B.ATLAS_W, height],
                                       'faces': {n: f for n, f in uvs.items() if '@' not in n},
                                       **{m: {n.split('@')[0]: f for n, f in uvs.items() if n.endswith('@' + m)} for m in others}},
                                      indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(static)} faces into {B.ATLAS_W}x{height} ({Jr.BAKE_PNG.stat().st_size // 1024} KB)')


def preview(out, yaw=30.0, pitch=14.0, fov=34.0, tx=8.0, ty=9.0, tz=8.0, mood='calm'):
    model = Jr.model(mood=mood)
    sheets = {'bake': np.array(Image.open(Jr.BAKE_PNG).convert('RGB'))}
    B.render(model, sheets, out, yaw, pitch, 900, (tx, ty, tz), 60.0, fov)
    print('preview', out)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        args = [a for a in sys.argv[3:] if not a.startswith('--')]
        preview(sys.argv[2], *(float(a) for a in args), mood=next((m for m in Jr.MOODS if '--' + m in sys.argv), 'calm'))
    else:
        bake()
