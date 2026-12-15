#!/usr/bin/env python3
"""Bakes the Research Bench's texture and shading (needs numpy and Pillow: run it with `py -3`, not `python -I`). The Wager Altar's and the Professor's desk's
passes (tools/altar_bake.py, tools/desk_bake.py) do the same and this shares their geometry, ambient occlusion, noise and packing.

The Blockbench model (art/blockbench/research_bench.json) gives every face a flat swatch or a small drawn texture. This gives every face its own sprite at 4
texels to a model unit (vanilla blocks are 1): brushed steel housing with vents and rivets, a diamond-tread plinth and deck, cut copper with grout, brass and
copper that are hammered and, on the dome, shaded round, glossy buttons, a label with print, the glass capsule with its transparency (a frosted rim, streaks, a bright
edge), a green phosphor console with glowing pixels, scan lines and bloom, the gauge with its brass rim, glass glare and the needle's shadow, and ambient occlusion
from rays cast against the model's own cubes. What changes with the Bench's state is two strips per state with the timings the states already had
(tools/bench_art.py): the `screen` (console readout and gauge) and the `glow` (the emitter core and the knob's tip). Everything else is one still atlas.

    py -3 tools/bench_bake.py
    py -3 tools/bench_bake.py --preview out.png [yaw pitch [fov [x y z [frame [state]]]]]       state 0 idle, 1 studying, 2 ready
"""
import json
import math
import pathlib
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import altar_bake as B  # noqa: E402
import bench_art as Bk  # noqa: E402

D, EPS = B.D, B.EPS
NAMES = ['steel', 'dark', 'brass', 'black', 'red', 'white', 'glow', 'amber', 'green', 'cream', 'needle', 'cyan', 'copper', 'copper_d']
GROUP_W = {'screen': 64, 'glow': 128}
GLOW_FRAMES = {'idle': 1, 'studying': 8, 'ready': 8}
ACTIVE = {'grid': None, 'state': 'idle', 'dome': None, 'emitter': None}


def shade(c, f):
    return np.clip(np.array(c, float) * f, 0, 255)


# ---- materials -------------------------------------------------------------------------------------------------------------------------

def dome(c, center, light=(-0.35, 0.85, 0.5), amb=0.55, gain=0.62, power=20):
    v = c.Pw - center
    n = v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-6)
    lam = np.clip(n @ (np.array(light) / np.linalg.norm(light)), 0, 1)
    return np.round((amb + gain * lam) * 12) / 12, lam ** power


def brushed(c, base):
    hc, vc, ax = c.axes()
    if c.dirn in ('up', 'down'):
        l, a = (c.P[:, 0], c.P[:, 2]) if c.w >= c.h else (c.P[:, 2], c.P[:, 0])
    else:
        l, a = (hc, vc) if c.w >= c.h else (vc, hc)
    n = B.fbm(np.stack([a * 3.2, l * 0.16, np.full_like(a, 7.0)], axis=1), 201)
    streak = B._h(np.floor(a * D * 0.9), np.floor(l * 0.3), ax, 203)
    grad = (c.fu + c.fv) / 2 if c.dirn in ('up', 'down') else 1 - c.fv
    t = 0.18 + 0.5 * n + 0.25 * (streak - 0.5) + 0.22 * grad
    b = np.array(base, float)
    return np.clip(B.ramp(np.clip(t, 0, 0.999), [b * 0.62, b * 0.8, b * 0.95, b * 1.08 + 6, b * 1.2 + 22]), 0, 255), 0.0


def housing(c):
    """The steel housing: brushed plate; on the sides a lit seam, two vent slits with a lip, rivets and a shadowed seam."""
    rgb, e = brushed(c, (154, 164, 177))
    if c.dirn in ('up', 'down'):
        return rgb, e
    h, w = c.h, c.w
    rgb[c.V < 0.4] = np.clip(rgb[c.V < 0.4] * 1.2 + 10, 0, 255)
    rgb[c.V > h - 0.4] *= 0.6
    for x0, x1 in ((0.2, 0.43), (0.57, 0.8)):
        slit = (c.U > w * x0) & (c.U < w * x1)
        rgb[slit & (c.V > h * 0.35) & (c.V < h * 0.58)] = (43, 48, 56)
        rgb[slit & (c.V >= h * 0.58) & (c.V < h * 0.72)] = (110, 119, 132)
    for ux in (1.0, w - 1.0):
        spot = (np.abs(c.U - ux) < 0.3) & (np.abs(c.V - h * 0.5) < 0.3)
        rgb[spot] = (223, 229, 236)
        rgb[(np.abs(c.U - ux) < 0.3) & (np.abs(c.V - h * 0.5 - 0.35) < 0.15)] = (93, 101, 114)
    return rgb, e


def tread(c):
    """The plinth's and deck's dark steel: a fine diamond tread."""
    base = np.array([67.0, 75.0, 87.0])
    n = B.fbm(c.P * 2.2, 211)
    rgb = base[None, :] * (0.85 + 0.3 * n)[:, None]
    fx, fy = (c.U % 1.0), (c.V % 1.0)
    diamond = (np.abs(fx - 0.5) + np.abs(fy - 0.5)) < 0.34
    rgb[diamond] = np.array([93.0, 103.0, 117.0]) * (0.9 + 0.2 * n[diamond])[:, None]
    rgb[(np.abs(fx - 0.5) + np.abs(fy - 0.5)) > 0.62] *= 0.8
    return rgb, 0.0


def cut_copper(c):
    hc, vc, ax = c.axes()
    cell = 4.0
    ix, iy = np.floor(hc / cell + 1e-6), np.floor(vc / cell + 1e-6)
    fx, fy = hc / cell - ix, vc / cell - iy
    tint = 0.92 + 0.16 * B._h(ix, iy, ax, 213)
    rgb = np.array([190.0, 106.0, 72.0])[None, :] * (tint * (0.86 + 0.28 * B.fbm(c.P * 2.4, 215)))[:, None]
    grout = (fx * cell < EPS) | (fy * cell < EPS)
    rgb[grout] *= 0.62
    rgb[(fx * cell > cell - EPS) & ~grout] *= 1.10
    rgb[(c.rnd > 0.96)] *= 1.15
    return rgb, 0.0


def button(c, base):
    t = 0.55 * (1 - c.fv) + 0.25 * (1 - c.fu)
    rgb = np.array(base, float)[None, :] * (0.78 + 0.5 * t)[:, None]
    spot = (c.fu < 0.45) & (c.fv < 0.45)
    rgb[spot] = rgb[spot] * 0.55 + 255 * 0.45
    return rgb, 0.0


def label(c):
    rgb = np.array([236.0, 227.0, 200.0])[None, :] * (0.94 + 0.1 * B.fbm(c.P * 5, 217))[:, None]
    if c.dirn not in ('up', 'down'):
        row = (c.tj % 3 == 1) & (c.tj > 0) & (c.tj < c.nv - 1)
        dash = (B._h(np.floor(c.ti / 2), c.tj, c.fid, 219) > 0.3) & (c.ti > 0) & (c.ti < c.nu - 1)
        rgb[row & dash] = (74, 64, 48)
    return rgb, 0.0


def glass(c):
    """The capsule's glass: a faint cyan tint with a bright streak and a soft one, a frosted rim top and bottom, a bright edge, and sparse specks."""
    rgb = np.tile(np.array([214.0, 240.0, 248.0]), (len(c.P), 1))
    a = np.full(len(c.P), 46.0)
    for x0, x1, al in ((0.15, 0.26, 130), (0.26, 0.31, 90), (0.66, 0.72, 66)):
        a[(c.fu >= x0) & (c.fu < x1)] = al
    rim = (c.fv < 0.07) | (c.fv > 0.93)
    a[rim] = 118
    rgb[rim] = (200, 232, 242)
    edge = (c.fu < 0.05) | (c.fu > 0.95)
    a[edge] = np.maximum(a[edge], 96)
    speck = c.rnd > 0.994
    a[speck] += 70
    rgb[a > 90] = (240, 252, 255)
    return rgb, 1.0, a


EMITTER = {'idle': ('#ffb347', 0.45, '#7fd8e8', 0.5)}


def glow_colors(state, t):
    p = 0.5 + 0.5 * math.sin(2 * math.pi * t)
    amber, cyan, green = np.array([255.0, 179.0, 71.0]), np.array([127.0, 216.0, 232.0]), np.array([125.0, 255.0, 160.0])
    if state == 'idle':
        return amber * 0.45, cyan * 0.5
    if state == 'studying':
        return amber * (0.8 + 0.4 * p), cyan * (1.15 - 0.4 * p)
    return green * (0.85 + 0.2 * p), cyan * 1.0


def paint_glow(c, name):
    core, tip = glow_colors(ACTIVE['state'], c.t)
    base = core if name == 'glow' else tip
    if name == 'cyan' or ACTIVE['emitter'] is None:
        return np.tile(np.clip(base, 0, 255), (len(c.P), 1)) * (0.94 + 0.12 * c.rnd)[:, None], 0.9
    v = np.linalg.norm(c.Pw - ACTIVE['emitter'], axis=1)
    radial = np.clip(1.15 - v / 4.5, 0.3, 1.15)
    ripple = 0.5 + 0.5 * np.sin(2 * math.pi * (c.t - v / 4.0)) if ACTIVE['state'] != 'idle' else 0.5
    ang = 2 * math.pi * c.t
    energy = B.fbm(c.P * 2.4 + np.array([math.cos(ang), math.sin(ang), 0.0]) * 0.7, 221)
    f = radial * (0.82 + 0.16 * ripple + 0.2 * (energy - 0.5))
    rgb = base[None, :] * f[:, None]
    rgb = rgb + np.clip(f - 1.0, 0, 1)[:, None] * 120                        # the hot centre washes out toward white
    return np.clip(rgb, 0, 255), 0.9


def paint_swatch(c, name, base):
    base = np.array(base, float)
    if name in ('glow', 'cyan'):
        return paint_glow(c, name)
    if name == 'steel':
        return brushed(c, (154, 164, 177))
    if name == 'dark':
        return B.plain(c, (74, 82, 96), 0.16, 223)
    if name == 'brass':
        return B.metal(c, (201, 162, 74), 0.7)
    if name == 'black':
        return B.plain(c, (30, 33, 40), 0.14, 227)
    if name in ('red', 'amber', 'green'):
        return button(c, base)
    if name == 'cream':
        return label(c)
    if name == 'copper':
        rgb, e = B.metal(c, (201, 112, 74), 0.7)
        if c.name.startswith('dome') and ACTIVE['dome'] is not None:
            mult, spec = dome(c, ACTIVE['dome'])
            rgb = rgb * mult[:, None] + spec[:, None] * 90
        return rgb, e
    if name == 'copper_d':
        return B.metal(c, (156, 79, 51), 0.9)
    return B.plain(c, base)


# ---- the art faces: the console and the gauge ---------------------------------------------------------------------------------------------

def art_sample(c, face, grid):
    u1, v1, u2, v2 = face['uv']
    xs, ys = u1 + c.fu * (u2 - u1), v1 + c.fv * (v2 - v1)                       # the art is 16x16 for the 16-unit UV space
    ix, iy = np.clip(xs.astype(int), 0, 15), np.clip(ys.astype(int), 0, 15)
    arr = np.array(grid, float)[iy, ix]
    return arr[:, :3], arr[:, 3], xs - np.floor(xs), ys - np.floor(ys), ix, iy


def paint_screen(c, face):
    """The console: green phosphor, each pixel brightest at its middle, a dimmer scan line under it, and a faint bloom round the lit ones."""
    art, a, xf, yf, ix, iy = art_sample(c, face, ACTIVE['grid'])
    grid = np.array(ACTIVE['grid'], float)[:6, :, :3]
    lum = (grid * np.array([0.3, 0.59, 0.11])).sum(axis=2)
    lit_map = np.clip((lum - 60) / 120, 0, 1)
    pad = np.pad(lit_map, 1, mode='edge')
    blur = sum(pad[dy:dy + 6, dx:dx + 16] for dy in range(3) for dx in range(3)) / 9.0
    bloom = blur[np.clip(iy, 0, 5), ix]
    r = np.hypot(xf - 0.5, yf - 0.5)
    pix_lum = art @ np.array([0.3, 0.59, 0.11])
    rgb = art.copy()
    litpx = pix_lum > 90
    rgb[litpx] *= (1.12 - 0.5 * r[litpx])[:, None]
    rgb[yf > 0.67] *= 0.84
    rgb[:, 1] += 60 * bloom
    rgb[:, 0] += 8 * bloom
    rgb *= (1.08 - 0.22 * c.fv)[:, None]                                       # glass glare from the top
    return np.clip(rgb, 0, 255), 0.9


def paint_gauge(c, face):
    art, a, xf, yf, ix, iy = art_sample(c, face, ACTIVE['grid'])
    cream, rim, ink, needle = np.array([242, 234, 210.]), np.array([201, 162, 74.]), np.array([58, 50, 38.]), np.array([200, 53, 46.])
    def near(col):
        return (np.abs(art - col).max(axis=1) <= 4) & (a > 0)
    is_cream, is_rim, is_ink, is_needle = near(cream), near(rim), near(ink), near(needle)
    rgb = np.tile(np.array([150.0, 118.0, 50.0]), (len(c.P), 1))               # outside the dial: transparent, but with the case's colour for the mip levels
    rr = np.hypot(c.fu - 0.5, c.fv - 0.5)
    rgb[is_cream] = cream * (1.0 - 0.28 * np.clip(rr[is_cream] * 1.5, 0, 1) ** 2)[:, None] * (0.96 + 0.08 * c.rnd[is_cream])[:, None]
    m, _ = B.metal(c, (201, 162, 74), 1.0)
    rgb[is_rim] = m[is_rim]
    rgb[is_ink] = ink
    grid = is_needle.reshape(c.nv, c.nu)
    shadow = np.zeros_like(grid)
    shadow[1:, 1:] = grid[:-1, :-1]                                             # the needle's shadow, a texel down and right
    shadow = shadow.ravel() & is_cream
    rgb[shadow] *= 0.7
    rgb[is_needle] = needle * (0.95 + 0.15 * (1 - c.fv[is_needle]))[:, None]
    rgb += np.clip(0.9 - (c.fu + c.fv), 0, 1)[:, None] * 22 * (is_cream | is_rim)[:, None]    # a glare across the glass, top left
    return np.clip(rgb, 0, 255), 0.0, np.where(a > 0, 255.0, 0.0)


def material_of(face, textures):
    base = textures[face['texture'][1:]].split('/')[-1]
    if base.endswith('_panel'):
        return ('panel',)
    if base.endswith('_dark'):
        return ('dark',)
    if base.endswith('_screen'):
        return ('screen',)
    if base.endswith('_glass'):
        return ('glass',)
    if base == 'cut_copper':
        return ('cut_copper',)
    u1, v1, u2, v2 = face['uv']
    return ('swatch', NAMES[int((v1 + v2) / 2 // 4) * 4 + int((u1 + u2) / 2 // 4)])


def paint(c, mat, face, element_name):
    kind = mat[0]
    if kind == 'panel':
        return housing(c)
    if kind == 'dark':
        return tread(c)
    if kind == 'screen':
        return paint_gauge(c, face) if element_name == 'gauge_dial' else paint_screen(c, face)
    if kind == 'glass':
        return glass(c)
    if kind == 'cut_copper':
        return cut_copper(c)
    return paint_swatch(c, mat[1], Bk.rgb(Bk.SWATCHES[Bk.S[mat[1]]])[:3])


def group_of(face, textures):
    mat = material_of(face, textures)
    if mat[0] == 'screen':
        return 'screen'
    if mat[0] == 'swatch' and mat[1] in ('glow', 'cyan'):
        return 'glow'
    return None


def size_fn(box, dirn, face, w, h):
    if box.el['name'] == 'screen':
        return 48, 18                                                            # 3 texels to each pixel of the readout's 16x6
    if box.el['name'] == 'gauge_dial':
        return 20, 16                                                            # 2 to each pixel of the dial's 10x8 (and its half-pixel offset is a whole texel)
    return max(2, round(w * D)), max(2, round(h * D))


# ---- the bake ---------------------------------------------------------------------------------------------------------------------------

def centre(boxes, prefix):
    cs = [b.center for b in boxes if b.el['name'].startswith(prefix)]
    return np.mean(cs, axis=0) if cs else None


def bake():
    data = Bk.export()
    tex = data['textures']
    boxes = [B.Box(e) for e in data['elements']]
    ACTIVE['dome'], ACTIVE['emitter'] = centre(boxes, 'dome_'), centre(boxes, 'emitter_core')
    anim = Bk.animated()
    screens = {state: anim[f'{Bk.NAME}_screen_{state}'] for state in Bk.STATES}
    palettes = {state: anim[f'{Bk.NAME}_palette_{state}'][1] for state in Bk.STATES}
    static, moving, fid = {}, {(g, s): {} for g in ('screen', 'glow') for s in Bk.STATES}, 0

    def sprite(box, dirn, face, t=0.0):
        return B.bake_face(box, dirn, face, tex, boxes, fid, t, material_of, paint, size_fn)

    for box in boxes:
        for dirn, face in box.el['faces'].items():
            key, g = (box.el['name'], dirn), group_of(face, tex)
            if g is None:
                static[key] = sprite(box, dirn, face)
            elif g == 'screen':
                for state in Bk.STATES:
                    frames = []
                    for grid in screens[state][0]:
                        ACTIVE['grid'] = grid
                        frames.append(sprite(box, dirn, face))
                    moving[('screen', state)][key] = frames
            else:
                for state in Bk.STATES:
                    ACTIVE['state'] = state
                    n = GLOW_FRAMES[state]
                    moving[('glow', state)][key] = [sprite(box, dirn, face, k / n) for k in range(n)]
            fid += 1
    pos, height = B.pack(static)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, B.ATLAS_W, 4), np.uint8)
    B.paste(atlas, static, pos)
    Image.fromarray(atlas, 'RGBA').save(Bk.BAKE_PNG, optimize=False)
    groups = {}
    for g in ('screen', 'glow'):
        first = {k: v[0] for k, v in moving[(g, 'idle')].items()}
        width = GROUP_W[g]
        gpos, gh = B.pack(first, width)
        gh = (gh + 15) // 16 * 16
        states = {}
        for state in Bk.STATES:
            sprites = moving[(g, state)]
            n = len(next(iter(sprites.values())))
            strip = np.zeros((gh * n, width, 4), np.uint8)
            for f in range(n):
                B.paste(strip, {k: v[f] for k, v in sprites.items()}, gpos, f * gh)
            Image.fromarray(strip, 'RGBA').save(Bk.strip_png(g, state), optimize=False)
            meta = screens[state][1] if g == 'screen' else palettes[state]
            meta = json.loads(json.dumps(meta)) if meta else None
            if meta:
                meta['animation'].update({'width': width, 'height': gh})
            states[state] = {'frames': n, 'mcmeta': meta}
        groups[g] = {'frame': [width, gh], 'faces': B.uvs(first, gpos, width, gh), 'states': states}
    Bk.BAKE_MAP.write_text(json.dumps({'geometry': Bk.geometry_hash(data['elements']), 'texels_per_unit': D, 'atlas': [B.ATLAS_W, height],
                                       'faces': B.uvs(static, pos, B.ATLAS_W, height), 'groups': groups}, indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(static)} static faces into {B.ATLAS_W}x{height} ({Bk.BAKE_PNG.stat().st_size // 1024} KB); ' +
          ', '.join(f'{g}: {len(groups[g]["faces"])} cubes, frame {groups[g]["frame"][0]}x{groups[g]["frame"][1]}' for g in groups))


def preview(out, yaw=35.0, pitch=22.0, fov=34.0, tx=8.0, ty=8.0, tz=8.0, frame=0, state=0):
    model = Bk.model()
    sheets = {'bake': np.array(Image.open(Bk.BAKE_PNG).convert('RGBA'))}
    st = Bk.STATES[int(state)]
    for g, info in json.loads(Bk.BAKE_MAP.read_text(encoding='utf-8'))['groups'].items():
        img = np.array(Image.open(Bk.strip_png(g, st)).convert('RGBA'))
        fh = info['frame'][1]
        k = int(frame) % info['states'][st]['frames']
        sheets[g] = img[k * fh:(k + 1) * fh]
    B.render(model, sheets, out, yaw, pitch, 900, (tx, ty, tz), 70.0, fov)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        preview(sys.argv[2], *(float(a) for a in sys.argv[3:]))
    else:
        bake()
