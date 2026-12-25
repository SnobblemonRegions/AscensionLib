#!/usr/bin/env python3
"""Bakes the Professor's Request Desk's texture and shading (needs numpy and Pillow: run it with `py -3`, not `python -I`). The Wager Altar's pass
(tools/altar_bake.py) does the same, and this shares its geometry, ambient occlusion, noise and packing.

The Blockbench model (art/blockbench/professor_desk.json) gives every face a flat swatch or one of vanilla's planks. This gives every face its own sprite
at 4 texels to a model unit instead (vanilla blocks are 1): wood with grain, plank seams and end joints; tooled leather on the desk top; brushed brass;
a Poke Ball that is round (its glossy red and white shaded as a sphere, though it is built of cubes); green lamp glass; cloth book covers with page edges;
the corkboard with its pinned cards and the clipboard's form, drawn as paper with a lit rim; and ambient occlusion from rays cast against the model's own
cubes. What moves is baked into three animated strips with the desk's existing timings (tools/desk_art.py): the lamp's glow and the Poke Ball's button
(`lights`), the corkboard's cards (`cork`) and the clipboard's form (`form`). The rest is one still atlas.

    py -3 tools/desk_bake.py
    py -3 tools/desk_bake.py --preview out.png [yaw pitch [fov [x y z [frame]]]]
"""
import json
import math
import pathlib
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import altar_bake as B  # noqa: E402
import desk_art as Dk  # noqa: E402

D, EPS = B.D, B.EPS
NAMES = ['red', 'white', 'black', 'brass', 'steel', 'green', 'glow', 'board', 'navy', 'maroon', 'pages', 'rubber', 'handle', 'manila', 'pulse', 'leather']
LIGHT_FRAMES = 48
LIGHT_TICKS = 3
GROUP_W = {'lights': 128, 'cork': 64, 'form': 48}
ACTIVE = {'grid': None, 'form_key': None, 'ball': None, 'lamp': None, 'bell': None}


# ---- materials -------------------------------------------------------------------------------------------------------------------------

def dome(c, center, light=(-0.35, 0.85, 0.5), amb=0.50, gain=0.66, power=22):
    """Shading that follows a round shape built of cubes: lambert and a gloss highlight from the direction of the point away from `center`."""
    v = c.Pw - center
    n = v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-6)
    lam = np.clip(n @ (np.array(light) / np.linalg.norm(light)), 0, 1)
    return np.round((amb + gain * lam) * 12) / 12, lam ** power


def wood(c, kind):
    base = {'dark': (76, 54, 34), 'spruce': (122, 92, 55), 'log': (104, 76, 46), 'handle': (156, 108, 64)}[kind]
    hc, vc, ax = c.axes()
    if c.dirn in ('up', 'down'):
        along_u = c.w >= c.h
        l, a = (c.P[:, 0], c.P[:, 2]) if along_u else (c.P[:, 2], c.P[:, 0])
    elif kind in ('log', 'handle') or c.h > c.w:
        l, a = vc, hc
    else:
        l, a = hc, vc
    q = np.stack([a * 2.6, l * 0.22, np.full_like(a, 3.0 + len(kind))], axis=1)
    n = B.fbm(q, 131)
    fine = B._h(np.floor(a * D * 0.8), np.floor(l * 0.35), ax, 137)
    rgb = np.array(base)[None, :] * (0.74 + 0.46 * n + 0.14 * (fine - 0.5))[:, None]
    if kind in ('dark', 'spruce'):
        pw = 4.0
        plank = np.floor(a / pw + 1e-6)
        within = (a / pw - plank) * pw
        rgb *= (0.90 + 0.18 * B._h(plank, 0, ax, 139))[:, None]
        joint = ((l + (plank % 3) * 3.1) % 9.0) < EPS
        rgb[(within < EPS) | joint] *= 0.70
        rgb[(within > pw - EPS) & (within >= EPS)] *= 1.07
    elif kind == 'log':
        rgb *= (0.94 + 0.06 * np.sin(a * 4.0 + n * 4))[:, None]
    rgb[c.rnd > 0.97] *= 1.15
    return rgb, 0.0


def leather(c):
    base = np.array([44.0, 88.0, 62.0])
    cell = B._h(np.floor(c.U * 5), np.floor(c.V * 5), c.fid, 141)
    rgb = base[None, :] * (0.82 + 0.30 * cell + 0.16 * B.fbm(c.P * 2, 143))[:, None]
    rgb[(c.rnd > 0.9)] *= 0.8
    edge = np.minimum(np.minimum(c.U, c.w - c.U), np.minimum(c.V, c.h - c.V))
    line = (edge > 0.38) & (edge < 0.62) & (((c.ti + c.tj) % 2) == 0)     # a dotted gold tooling line inside the border
    rgb[line] = (196, 160, 74)
    return rgb, 0.0


def brass(c, base=(201, 162, 74), dimple=0.7):
    return B.metal(c, base, dimple)


def light_state(t):
    f = t * LIGHT_FRAMES
    glow = 0.95 + 0.17 * math.sin(2 * math.pi * 2 * t) - 0.14 * math.exp(-((f - 13.5) ** 2) / 1.0) - 0.10 * math.exp(-((f - 37) ** 2) / 0.8)
    beat = max(math.exp(-((f - 30) ** 2) / 1.5), 0.8 * math.exp(-((f - 34) ** 2) / 1.5))
    return glow, beat


def paint_swatch(c, name, base):
    base = np.array(base, float)
    ball = c.name.startswith('ball_')
    if name in ('red', 'white', 'black') and ball and ACTIVE['ball'] is not None:
        mult, spec = dome(c, ACTIVE['ball'])
        rgb = base[None, :] * mult[:, None] + spec[:, None] * 150
        return rgb * (0.97 + 0.06 * c.rnd)[:, None], 0.0
    if name == 'green':
        glow, _ = light_state(c.t)
        lit = 1 + 0.9 * (glow - 0.95)
        m = max(0.0, 0.8 * (glow - 0.95))
        mult, spec = dome(c, ACTIVE['lamp'], light=(-0.4, 0.6, 0.7), amb=0.62, gain=0.5, power=14) if ACTIVE['lamp'] is not None else (np.ones(len(c.P)), 0)
        rgb = (base * lit)[None, :] * mult[:, None]
        rgb = rgb * (1 - m) + np.array([127.0, 224.0, 160.0]) * m
        rgb[np.abs(c.fu - 0.3) < 0.07] *= 1.22                                  # a highlight streak down the glass
        return rgb + (np.asarray(spec)[:, None] * 40 if np.ndim(spec) else 0), 0.35
    if name == 'glow':
        glow, _ = light_state(c.t)
        return base[None, :] * glow * (0.96 + 0.08 * B.fbm(c.P * 3, 147))[:, None] + 0 * c.fu[:, None], 0.8
    if name == 'pulse':
        _, beat = light_state(c.t)
        tgt = np.array([255.0, 75.0, 58.0])
        rgb = base * (1 - beat) + tgt * beat
        return np.tile(rgb, (len(c.P), 1)) * (0.97 + 0.06 * c.rnd)[:, None], 0.5
    if name in ('brass',):
        rgb, e = brass(c)
        if c.name == 'bell_dome' and ACTIVE['bell'] is not None:
            mult, spec = dome(c, ACTIVE['bell'], amb=0.7, gain=0.5, power=16)
            rgb = rgb * mult[:, None] + spec[:, None] * 90
        return rgb, e
    if name == 'steel':
        return B.metal(c, (169, 179, 191), 0.5)
    if name == 'black':
        return B.plain(c, base, 0.14, 151)
    if name in ('navy', 'maroon'):                                               # cloth: a fine weave
        weave = (((c.ti % 2) ^ (c.tj % 2)) * 0.10 + 0.95)[:, None]
        return base[None, :] * weave * (0.92 + 0.16 * B.fbm(c.P * 3, 153))[:, None], 0.0
    if name == 'pages':                                                          # page edges: fine leaves
        if c.dirn in ('up', 'down'):
            return B.plain(c, base, 0.08, 157)
        return base[None, :] * np.where(c.tj % 2 == 0, 1.04, 0.90)[:, None] * (0.95 + 0.1 * c.rnd)[:, None], 0.0
    if name == 'rubber':
        return B.plain(c, base, 0.22, 161)
    if name == 'handle':
        return wood(c, 'handle')
    if name == 'manila':
        fib = B._h(c.tj, c.fid, 0, 163) > 0.8
        rgb = base[None, :] * (0.94 + 0.10 * B.fbm(c.P * 5, 165))[:, None]
        rgb[fib] *= 0.95
        return rgb, 0.0
    if name == 'board':
        return base[None, :] * (0.84 + 0.3 * B.fbm(c.P * 4, 167) + 0.12 * (c.rnd - 0.5))[:, None], 0.0
    if name == 'leather':
        return leather(c)
    return B.plain(c, base)


# ---- the art faces: the corkboard and the clipboard's form --------------------------------------------------------------------------------

CORK = [Dk.rgb(h)[:3] for h in ('#c99a62', '#b4844f', '#946638')]
PINS = [Dk.rgb(h)[:3] for h in ('#e0c060', '#d8392b', '#fffbe0', '#2a63c4')]


def near(a, colors, tol=2):
    out = np.zeros(len(a), bool)
    for col in colors:
        out |= np.abs(a - np.array(col, float)).max(axis=1) <= tol
    return out


def art_sample(c, face, grid):
    u1, v1, u2, v2 = face['uv']
    xs, ys = u1 + c.fu * (u2 - u1), v1 + c.fv * (v2 - v1)                       # the art is 16x16 for the 16-unit UV space
    ix, iy = np.clip(xs.astype(int), 0, 15), np.clip(ys.astype(int), 0, 15)
    arr = np.array(grid, float)[iy, ix][:, :3]
    return arr, xs - np.floor(xs), ys - np.floor(ys)


def lum_relief(c, art):
    lum = (art * np.array([0.3, 0.59, 0.11])).sum(axis=1).reshape(c.nv, c.nu)
    pad = np.pad(lum, 1, mode='edge')
    return np.clip((pad[2:, 2:] - pad[:-2, :-2]).ravel() / 90.0, -1, 1)


def paint_cork(c, face):
    art, xf, yf = art_sample(c, face, ACTIVE['grid'])
    cork = near(art, CORK)
    shadow = near(art, [tuple(int(v * 0.72) for v in col) for col in CORK])
    pins = near(art, PINS, 1)
    n = B.fbm(c.P * 1.4, 171)
    speck = B._h(c.ti, c.tj, c.fid, 173)
    tone = 0.80 + 0.46 * n + 0.28 * (speck - 0.5)
    cork_rgb = np.array([182.0, 134.0, 82.0])[None, :] * tone[:, None]
    cork_rgb[speck > 0.93] *= 1.22
    cork_rgb[speck < 0.07] *= 0.7
    paper = ~(cork | shadow | pins)
    rgb = art.copy()
    ruled = near(art, [Dk.INK_LINE[:3]], 1)                                      # the ruled lines become two rows of small writing
    rgb[ruled] = np.array(Dk.PAPER[:3], float)
    text = ruled & (((yf > 0.3) & (yf < 0.45)) | ((yf > 0.8) & (yf < 0.95)))
    rgb[text & (B._h(np.floor(c.ti / 2), c.tj, c.fid, 181) > 0.3)] = (156, 164, 186)
    art_for_relief = art.copy()
    art_for_relief[ruled] = np.array(Dk.PAPER[:3], float)
    rgb[paper] *= (1.03 + 0.10 * B.fbm(c.P * 6, 175))[paper][:, None]
    rgb[cork] = cork_rgb[cork]
    rgb[shadow] = cork_rgb[shadow] * 0.60
    # pins: a round head, lit from the upper left, with the cork showing at the corners
    r = np.hypot(xf - 0.5, yf - 0.5)
    rgb[pins & (r >= 0.62)] = cork_rgb[pins & (r >= 0.62)] * 0.6
    head = pins & (r < 0.62)
    rgb[head & (xf < 0.5) & (yf < 0.5)] *= 1.30
    rgb[head & (xf > 0.5) & (yf > 0.5)] *= 0.72
    return np.clip(rgb * (1 + 0.30 * lum_relief(c, art_for_relief))[:, None], 0, 255), 0.0


def paint_form(c, face):
    art, xf, yf = art_sample(c, face, ACTIVE['grid'])
    rgb = art * (0.95 + 0.10 * B.fbm(c.P * 5, 177))[:, None]
    fib = B._h(c.tj, c.fid, 0, 179) > 0.85
    rgb[fib & near(art, [Dk.PAPER[:3]])] *= 0.96
    return rgb, 0.0


def material_of(face, textures):
    base = textures[face['texture'][1:]].split('/')[-1]
    if base == 'dark_oak_planks':
        return ('wood', 'dark')
    if base == 'spruce_planks':
        return ('wood', 'spruce')
    if base == 'stripped_dark_oak_log':
        return ('wood', 'log')
    if base.endswith('_cork'):
        return ('cork',)
    if base.endswith('_form'):
        return ('form',)
    u1, v1, u2, v2 = face['uv']
    return ('swatch', NAMES[int((v1 + v2) / 2 // 4) * 4 + int((u1 + u2) / 2 // 4)])


def paint(c, mat, face, element_name):
    if mat[0] == 'wood':
        return wood(c, mat[1])
    if mat[0] == 'cork':
        return paint_cork(c, face)
    if mat[0] == 'form':
        return paint_form(c, face)
    return paint_swatch(c, mat[1], Dk.rgb(Dk.SWATCHES[Dk.S[mat[1]]])[:3])


def group_of(face, textures):
    mat = material_of(face, textures)
    if mat[0] in ('cork', 'form'):
        return mat[0]
    if mat[0] == 'swatch' and mat[1] in ('glow', 'pulse', 'green'):
        return 'lights'
    return None


def size_fn(box, dirn, face, w, h):
    if ACTIVE['form_key'] and face['texture'] == '#' + ACTIVE['form_key']:
        return 32, 32                                                            # 2 texels to each pixel of the form's art
    return max(2, round(w * D)), max(2, round(h * D))


# ---- the bake ---------------------------------------------------------------------------------------------------------------------------

def centre(boxes, prefix, skip=()):
    cs = [b.center for b in boxes if b.el['name'].startswith(prefix) and b.el['name'] not in skip]
    return np.mean(cs, axis=0) if cs else None


def bake():
    data = Dk.export()
    tex = data['textures']
    ACTIVE['form_key'] = next(k for k, v in tex.items() if v.endswith('_form'))
    boxes = [B.Box(e) for e in data['elements']]
    ACTIVE['ball'], ACTIVE['lamp'], ACTIVE['bell'] = centre(boxes, 'ball_'), centre(boxes, 'lamp_shade'), centre(boxes, 'bell_dome')
    states = {name: frames for name, (frames, meta) in Dk.animated().items() if name.endswith(('_cork', '_form'))}
    timelines = {name: meta for name, (frames, meta) in Dk.animated().items() if name.endswith(('_cork', '_form'))}
    static, moving, fid = {}, {'lights': {}, 'cork': {}, 'form': {}}, 0

    def sprite(box, dirn, face, t=0.0):
        return B.bake_face(box, dirn, face, tex, boxes, fid, t, material_of, paint, size_fn)

    for box in boxes:
        for dirn, face in box.el['faces'].items():
            key, g = (box.el['name'], dirn), group_of(face, tex)
            if g is None:
                static[key] = sprite(box, dirn, face)
            elif g == 'lights':
                moving['lights'][key] = [sprite(box, dirn, face, k / LIGHT_FRAMES) for k in range(LIGHT_FRAMES)]
            else:
                frames = []
                for grid in states[f'{Dk.NAME}_{g}']:
                    ACTIVE['grid'] = grid
                    frames.append(sprite(box, dirn, face))
                moving[g][key] = frames
            fid += 1
    pos, height = B.pack(static)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, B.ATLAS_W, 4), np.uint8)
    B.paste(atlas, static, pos)
    Image.fromarray(atlas, 'RGBA').save(Dk.BAKE_PNG, optimize=False)
    groups = {}
    for g, sprites in moving.items():
        width = GROUP_W[g]
        gpos, gh = B.pack({k: v[0] for k, v in sprites.items()}, width)
        gh = (gh + 15) // 16 * 16
        n = len(next(iter(sprites.values())))
        strip = np.zeros((gh * n, width, 4), np.uint8)
        for f in range(n):
            B.paste(strip, {k: v[f] for k, v in sprites.items()}, gpos, f * gh)
        Image.fromarray(strip, 'RGBA').save(Dk.strip_png(g), optimize=False)
        meta = ({'animation': {'frametime': LIGHT_TICKS, 'interpolate': True}} if g == 'lights' else json.loads(json.dumps(timelines[f'{Dk.NAME}_{g}'])))
        meta['animation'].update({'width': width, 'height': gh})
        groups[g] = {'frames': n, 'frame': [width, gh], 'mcmeta': meta, 'faces': B.uvs({k: v[0] for k, v in sprites.items()}, gpos, width, gh)}
    Dk.BAKE_MAP.write_text(json.dumps({'geometry': Dk.geometry_hash(data['elements']), 'texels_per_unit': D, 'atlas': [B.ATLAS_W, height],
                                       'faces': B.uvs(static, pos, B.ATLAS_W, height), 'groups': groups}, indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(static)} static faces into {B.ATLAS_W}x{height} ({Dk.BAKE_PNG.stat().st_size // 1024} KB); ' +
          ', '.join(f'{g}: {len(s)} faces, {groups[g]["frames"]} frames of {groups[g]["frame"][0]}x{groups[g]["frame"][1]}' for g, s in moving.items()))


def preview(out, yaw=35.0, pitch=22.0, fov=34.0, tx=8.0, ty=12.0, tz=8.0, frame=0):
    model = Dk.model()
    sheets = {'bake': np.array(Image.open(Dk.BAKE_PNG).convert('RGB'))}
    for g, info in json.loads(Dk.BAKE_MAP.read_text(encoding='utf-8'))['groups'].items():
        img = np.array(Image.open(Dk.strip_png(g)).convert('RGB'))
        fh = img.shape[0] // info['frames']
        k = int(frame) % info['frames']
        sheets[g] = img[k * fh:(k + 1) * fh]
    B.render(model, sheets, out, yaw, pitch, 900, (tx, ty, tz), 70.0, fov)
    print('preview', out)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        preview(sys.argv[2], *(float(a) for a in sys.argv[3:]))
    else:
        bake()
