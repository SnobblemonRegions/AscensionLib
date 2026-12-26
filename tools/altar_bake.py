#!/usr/bin/env python3
"""Bakes the Wager Altar's shading and materials into one atlas (needs numpy and Pillow: run it with `py -3`, not `python -I`).

The Blockbench model (art/blockbench/wager_altar.json) gives every face a flat swatch or a vanilla tile. This gives every face its own
sprite instead, painted at 4 texels to a model unit (vanilla blocks are 1): the material (masonry with joints and tints, glossy obsidian, hammered
gold, bamboo fibre, veined leaves, twilled cord, straw weave, coin edges...), the star, crest and tags with an inlay bevel, a bevel along each face's edges,
and ambient occlusion, which is rays cast from every texel against the model's own cubes, so the altar is darker under the cornice, behind the
lanterns and where the bamboo meets its planters. The sprites go in art/blockbench/wager_altar_bake.png and the map of where each face's sprite is
in wager_altar_bake.json, with a hash of the geometry; altar_art.model() applies the map and stops if the model changed since.

    py -3 tools/altar_bake.py            # bake
    py -3 tools/altar_bake.py --preview out.png [yaw pitch [fov [x y z [frame]]]]   # ray-cast the shipped model (atlas and animation frame, through the map)

The parts that move (lantern glass, incense embers, the bowl gem, and the star and crest panels) are baked into a second texture instead, an animated strip of
FRAMES frames (wager_altar_glow.png, timed by its .mcmeta): the same shading, with the glass and embers flickering, the gem and star pulsing and a glint
sweeping the gold. Everything else stays in the static atlas.
"""
import json
import math
import pathlib
import sys
import zlib

import numpy as np
from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import altar_art as A  # noqa: E402

D = 4                  # texels per model unit
PAD = 4                # extruded border round each sprite, so mip levels (the game's go to 4) and filtering barely reach a neighbour
ATLAS_W = 512
RAYS = 32
FRAMES = 32            # frames of the animated strip; at FRAME_TICKS ticks each the loop is 4.8 seconds
FRAME_TICKS = 3
GLOW_W = 128
R_LOCAL, R_FAR = 3.0, 9.0

DIRS = ['north', 'east', 'south', 'west', 'up', 'down']
NORMALS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}


# ---- geometry -------------------------------------------------------------------------------------------------------------------------

def rot_matrix(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == 'x':
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == 'y':
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


class Box:
    """One cube as an oriented box in model space."""
    def __init__(self, el):
        self.el = el
        self.lo, self.hi = np.array(el['from'], float), np.array(el['to'], float)
        r = el.get('rotation') or {'angle': 0, 'axis': 'y', 'origin': [8, 0, 8]}
        self.origin = np.array(r['origin'], float)
        self.R = rot_matrix(r['axis'], r['angle'])
        self.center = self.origin + self.R @ ((self.lo + self.hi) / 2 - self.origin)
        self.half = np.maximum((self.hi - self.lo) / 2, 5e-4)          # a quad (a pane of glass) has no thickness; give it a hair so a ray can hit it
        self.radius = float(np.linalg.norm(self.half))

    def to_world(self, p):
        return self.origin + (p - self.origin) @ self.R.T

    def face_points(self, dirn, nu, nv):
        """The element-space points at the texel centres of a face's sprite, and the face's size; u runs right, v down, as the game's default UVs."""
        (x1, y1, z1), (x2, y2, z2) = self.lo, self.hi
        fu = (np.arange(nu) + 0.5) / nu
        fv = (np.arange(nv) + 0.5) / nv
        fu, fv = np.meshgrid(fu, fv)
        dx, dy, dz = x2 - x1, y2 - y1, z2 - z1
        if dirn == 'south':
            P = (x1 + fu * dx, y2 - fv * dy, np.full_like(fu, z2)); w, h = dx, dy
        elif dirn == 'north':
            P = (x2 - fu * dx, y2 - fv * dy, np.full_like(fu, z1)); w, h = dx, dy
        elif dirn == 'west':
            P = (np.full_like(fu, x1), y2 - fv * dy, z1 + fu * dz); w, h = dz, dy
        elif dirn == 'east':
            P = (np.full_like(fu, x2), y2 - fv * dy, z2 - fu * dz); w, h = dz, dy
        elif dirn == 'up':
            P = (x1 + fu * dx, np.full_like(fu, y2), z1 + fv * dz); w, h = dx, dz
        else:
            P = (x1 + fu * dx, np.full_like(fu, y1), z2 - fv * dz); w, h = dx, dz
        return np.stack([p.ravel() for p in P], axis=1), fu.ravel(), fv.ravel(), w, h

    def normal(self, dirn):
        return self.R @ np.array(NORMALS[dirn], float)


def hemisphere(n, k, jitter):
    """k cosine-weighted directions about the normal n for each texel (jitter: one angle per texel)."""
    helper = np.array([0, 1, 0]) if abs(n[1]) < 0.9 else np.array([1, 0, 0])
    t = np.cross(n, helper)
    t /= np.linalg.norm(t)
    b = np.cross(n, t)
    i = np.arange(k)
    u1 = (i + 0.5) / k
    phi = 2 * math.pi * ((i * 0.6180339887) % 1.0)[None, :] + jitter[:, None] * 2 * math.pi
    r = np.sqrt(u1)[None, :]
    z = np.sqrt(1 - u1)[None, :]
    return (r * np.cos(phi))[..., None] * t + (r * np.sin(phi))[..., None] * b + z[..., None] * n


def occlusion(P, n, boxes, skip, jitter):
    """(local, far) occlusion 0..1 of every texel: the share of its rays that hit another cube nearby (near hits weigh more)."""
    n_tex = len(P)
    dirs = hemisphere(n, RAYS, jitter)                                   # (N, K, 3)
    o = (P + n * 0.03)[:, None, :].repeat(RAYS, axis=1).reshape(-1, 3)
    d = dirs.reshape(-1, 3)
    best = np.full(len(o), np.inf)
    mid = P.mean(axis=0)
    rad = float(np.linalg.norm(P - mid, axis=1).max()) + 0.1
    for j, b in enumerate(boxes):
        if np.linalg.norm(b.center - mid) > R_FAR + b.radius + rad:
            continue
        ol = (o - b.center) @ b.R
        dl = d @ b.R
        inv = 1.0 / np.where(np.abs(dl) < 1e-9, 1e-9, dl)
        t1 = (-b.half - ol) * inv
        t2 = (b.half - ol) * inv
        tmin = np.minimum(t1, t2).max(axis=1)
        tmax = np.maximum(t1, t2).min(axis=1)
        hit = (tmax > tmin) & (tmax > 1e-4)
        best = np.minimum(best, np.where(hit, np.maximum(tmin, 0), np.inf))
    best = best.reshape(n_tex, RAYS)
    local = np.clip(1 - best / R_LOCAL, 0, 1).mean(axis=1)
    far = np.clip(1 - best / R_FAR, 0, 1).mean(axis=1)
    return local, far


# ---- noise ----------------------------------------------------------------------------------------------------------------------------

def _h(a, b, c, seed=0):
    h = (np.asarray(a, np.int64) * 73856093 ^ np.asarray(b, np.int64) * 19349663 ^ np.asarray(c, np.int64) * 83492791 ^ (seed * 2654435761 % (1 << 31))) & 0xffffffff
    h = ((h ^ (h >> 15)) * 2246822519) & 0xffffffff
    h = ((h ^ (h >> 13)) * 3266489917) & 0xffffffff
    h ^= h >> 16
    return (h & 0xffffff) / 16777215.0


def vnoise(p, seed=0):
    f = np.floor(p)
    t = p - f
    t = t * t * (3 - 2 * t)
    ix, iy, iz = f[:, 0], f[:, 1], f[:, 2]
    tx, ty, tz = t[:, 0], t[:, 1], t[:, 2]
    def c(dx, dy, dz):
        return _h(ix + dx, iy + dy, iz + dz, seed)
    x00 = c(0, 0, 0) * (1 - tx) + c(1, 0, 0) * tx
    x10 = c(0, 1, 0) * (1 - tx) + c(1, 1, 0) * tx
    x01 = c(0, 0, 1) * (1 - tx) + c(1, 0, 1) * tx
    x11 = c(0, 1, 1) * (1 - tx) + c(1, 1, 1) * tx
    return (x00 * (1 - ty) + x10 * ty) * (1 - tz) + (x01 * (1 - ty) + x11 * ty) * tz


def fbm(p, seed=0, octaves=3):
    total, amp, norm = 0.0, 1.0, 0.0
    for o in range(octaves):
        total = total + amp * vnoise(p * (2 ** o), seed + o * 17)
        norm += amp
        amp *= 0.5
    return total / norm


def hx(s):
    return np.array([int(s[i:i + 2], 16) for i in (1, 3, 5)], float)


def ramp(t, stops):
    stops = np.array(stops, float)
    idx = np.clip((np.asarray(t) * len(stops)).astype(int), 0, len(stops) - 1)
    return stops[idx]


# ---- materials ------------------------------------------------------------------------------------------------------------------------

class Ctx:
    """What a material knows about the texels of one face."""
    def __init__(self, name, dirn, P, fu, fv, w, h, nu, nv, fid):
        self.name, self.dirn, self.P, self.fu, self.fv, self.w, self.h, self.nu, self.nv, self.fid = name, dirn, P, fu, fv, w, h, nu, nv, fid
        self.U, self.V = fu * w, fv * h
        ti, tj = np.meshgrid(np.arange(nu), np.arange(nv))
        self.ti, self.tj = ti.ravel(), tj.ravel()
        self.rnd = _h(self.ti, self.tj, fid, 5)                      # a fixed random number per texel
        self.t = 0.0                                                 # the animation's phase, 0..1 (every moving material loops)
        group = '_'.join(name.split('_')[:2]) if name.startswith('lantern') else name
        self.phase = (zlib.crc32(group.encode()) % 1000) / 1000.0    # a lantern's faces flicker together, each light on its own

    def axes(self):
        if self.dirn in ('north', 'south'):
            return self.P[:, 0], self.P[:, 1], 0
        if self.dirn in ('east', 'west'):
            return self.P[:, 2], self.P[:, 1], 1
        return self.P[:, 0], self.P[:, 2], 2


EPS = 1.0 / D


def stone(c, base, chiseled):
    hc, vc, ax = c.axes()
    ch, bw = (4.0, 4.0) if chiseled else (2.0, 4.0)
    course = np.floor(vc / ch + 1e-6)
    off = 0 if chiseled else (course % 2) * (bw / 2)
    col = np.floor((hc + off) / bw + 1e-6)
    jv = (vc / ch - course) * ch
    jh = ((hc + off) / bw - col) * bw
    tint = 0.88 + 0.22 * _h(course, col, ax, 3)
    grain = fbm(c.P * 2.4, 11)
    rgb = np.array(base)[None, :] * (tint * (0.80 + 0.40 * grain))[:, None]
    rgb[c.rnd > 0.965] *= 1.30                                           # light flecks
    rgb[c.rnd < 0.03] *= 0.78
    if chiseled:
        inner = (jv > 0.9) & (jv < ch - 0.9) & (jh > 0.9) & (jh < bw - 0.9)
        rgb[inner] *= 0.88
        rgb[inner & (jv >= ch - 0.9 - EPS)] *= 0.78                      # the lip above throws a shadow into the recess
        rgb[inner & (jh <= 0.9 + EPS)] *= 0.86
        rgb[inner & (jv <= 0.9 + EPS)] *= 1.22
        rgb[inner & (jh >= bw - 0.9 - EPS)] *= 1.16
        dark = (jv < EPS) | (jh < EPS)
    else:
        dark = (jv < EPS) | (jh < EPS)
        rgb[(jv > ch - EPS) & ~dark] *= 1.10
        rgb[(jh > bw - EPS) & ~dark] *= 0.92
    rgb[dark] *= 0.55
    crack = (np.abs(fbm(c.P * 0.8, 13) - 0.5) < 0.016) & (fbm(c.P * 0.35, 19) > 0.5) & ~dark
    rgb[crack] *= 0.58
    low = np.clip(1.0 - c.P[:, 1] / 6.0, 0, 1)                           # moss gathers low down, in patches, and in the joints
    moss = (fbm(c.P * 1.1 + 7, 31) * (0.55 + 0.9 * low) > 0.70) | (dark & (low > 0.3) & (c.rnd > 0.5))
    rgb[moss] = rgb[moss] * 0.45 + np.array([58.0, 88.0, 50.0]) * 0.62 * (0.8 + 0.4 * c.rnd[moss])[:, None]
    return rgb, 0.0


def obsidian(c):
    base = np.array([26.0, 20.0, 38.0])
    n = fbm(c.P * 1.2, 23)
    rgb = base[None, :] * (0.75 + 0.6 * n)[:, None]
    sheen = np.clip((fbm(c.P * 0.45 + 3, 29) - 0.52) * 5, 0, 1)
    rgb += sheen[:, None] * np.array([54.0, 30.0, 104.0])[None, :] * (0.6 + 0.8 * n)[:, None]
    rgb[c.rnd > 0.985] = (96, 70, 150)
    return rgb, 0.0


def bamboo(c, base=(128.0, 158.0, 52.0)):
    hc, vc, ax = c.axes()
    stripe = np.floor(hc * D / 2)
    fiber = _h(stripe, 0, ax, 41)
    wave = fbm(np.stack([hc * 0.3, vc * 0.35, hc * 0], axis=1), 47)
    rgb = np.array(base)[None, :] * (0.82 + 0.30 * fiber + 0.22 * wave)[:, None]
    if c.dirn in ('north', 'south', 'east', 'west'):
        rgb *= (0.70 + 0.30 * np.sin(np.pi * c.fu))[:, None]             # a rounded stalk: its sides turn away from the light
    rgb[(fiber > 0.93)] *= 1.18
    return rgb, 0.0


def bamboo_top(c):
    r = np.sqrt((c.fu - 0.5) ** 2 + (c.fv - 0.5) ** 2)
    ring = 0.5 + 0.5 * np.sin(r * 26)
    rgb = np.array([150.0, 170.0, 70.0])[None, :] * (0.78 + 0.3 * ring)[:, None]
    rgb[r < 0.18] = (58, 74, 32)
    return rgb, 0.0


def metal(c, base, dimple=1.2):
    n = fbm(c.P * 0.9, 61)
    cell = _h(np.floor(c.U * dimple), np.floor(c.V * dimple), c.fid, 67)
    fx, fy = (c.U * dimple) % 1.0, (c.V * dimple) % 1.0
    rim = (np.minimum(fx, 1 - fx) < 0.10) | (np.minimum(fy, 1 - fy) < 0.10)
    if c.dirn in ('up', 'down'):
        grad = (c.fu + c.fv) / 2
    else:
        grad = 1 - c.fv
    t = 0.52 * grad + 0.28 * n + 0.28 * (cell - 0.5) - 0.12 * rim
    b = np.array(base)
    stops = [b * 0.48, b * 0.72, b * 0.92, b * 1.08 + 10, b * 1.22 + 34, b * 1.3 + 70]
    return np.clip(ramp(t, stops), 0, 255), 0.0


def glow(c, base):
    r = np.clip(np.sqrt((c.fu - 0.5) ** 2 + (c.fv - 0.5) ** 2) * 1.9, 0, 1)
    rgb = np.array([255.0, 250.0, 214.0])[None, :] * (1 - r)[:, None] + np.array(base)[None, :] * r[:, None] * 0.97
    ang = 2 * math.pi * (c.t + c.phase)
    flick = 1 + 0.07 * math.sin(ang) + 0.04 * math.sin(2 * ang + 1.3) + 0.03 * math.sin(3 * ang + 0.4)
    drift = fbm(c.P * 3 + np.array([math.cos(ang), math.sin(ang), 0.0]) * 0.8, 71)   # a warm cloud that circles, so the loop closes
    rgb = rgb * (0.88 + 0.22 * drift)[:, None] * flick
    rgb[:, 2] *= 1 - 0.18 * np.clip(1.03 - flick, 0, 1) * 5                  # dimmer is more amber
    if c.dirn not in ('up', 'down') and c.nu >= 5:
        rgb[np.abs(c.fu - 0.5) * c.nu < 0.6] = np.array([206.0, 158.0, 66.0])
    return rgb, 0.8


def flame(c, base):
    ang = 2 * math.pi * (c.t + c.phase)
    flick = 0.82 + 0.14 * math.sin(ang) + 0.09 * math.sin(2 * ang + 0.7) + 0.06 * math.sin(3 * ang + 2.1)
    t = np.clip(c.fv + 0.5 * (1 - flick) - 0.1, 0, 1)[:, None]
    rgb = np.array([255.0, 238.0, 130.0])[None, :] * (1 - t) + np.array([255.0, 140.0, 36.0])[None, :] * t
    return rgb * min(1.0, 0.8 + flick * 0.25), 0.8


def gem(c, base):
    t = (c.fu + c.fv) / 2
    stops = [(255, 214, 232), (255, 150, 190), base, (214, 80, 130), (170, 44, 96)]
    rgb = ramp(t * 0.999, stops)
    rgb[(np.abs(c.fu - 0.5) < 0.12) & (np.abs(c.fv - 0.5) < 0.12) & (c.fv < 0.5)] = (255, 232, 240)
    sweep = (c.fu + c.fv) / 2 - (-0.25 + 1.5 * ((c.t + c.phase) % 1.0))        # a glint crossing the gem once a loop
    rgb = rgb * (1 + 0.07 * math.sin(2 * math.pi * (c.t + c.phase)))
    rgb[np.abs(sweep) < 0.09] = np.clip(rgb[np.abs(sweep) < 0.09] * 1.25 + 30, 0, 255)
    return rgb, 0.45


def cord(c, base):
    twill = ((c.ti + c.tj) % 4 < 2)
    rgb = np.array(base)[None, :] * np.where(twill, 1.06, 0.80)[:, None] * (0.9 + 0.2 * fbm(c.P * 3, 73))[:, None]
    return rgb, 0.0


def paper(c, base):
    fib = _h(c.tj, c.fid, 0, 79) > 0.82
    rgb = np.array(base)[None, :] * (0.93 + 0.12 * fbm(c.P * 5, 83))[:, None]
    rgb[fib] *= 0.94
    return rgb, 0.0


def leaf(c, base):
    mid = np.abs(c.fu - 0.5) * c.w * D < 0.55
    lat = ((c.fv * c.h * 1.4 + np.abs(c.fu - 0.5) * 3.0) % 1.0) < 0.2
    t = 0.78 + 0.34 * (1 - c.fv) + 0.18 * (fbm(c.P * 2.5, 89) - 0.5)
    rgb = np.array(base)[None, :] * t[:, None]
    rgb[lat] *= 1.14
    rgb[mid] = np.clip(rgb[mid] * 1.28 + 8, 0, 255)
    return rgb, 0.0


def soil(c, base):
    n = fbm(c.P * 3, 91)
    rgb = np.array(base)[None, :] * (0.7 + 0.7 * n)[:, None]
    rgb[c.rnd > 0.94] = (126, 108, 92)
    rgb[c.rnd < 0.08] *= 0.7
    return rgb, 0.0


def straw(c, base):
    row = (c.tj % 2) == 0
    rgb = np.array(base)[None, :] * np.where(row, 1.08, 0.86)[:, None]
    gap = ((c.ti + (c.tj % 2) * 2) % 4) == 0
    rgb[gap] *= 0.78
    return rgb, 0.0


def plain(c, base, grain=0.12, seed=97):
    n = fbm(c.P * 2.2, seed)
    return np.array(base)[None, :] * (1 - grain / 2 + grain * n)[:, None], 0.0


def coin_ring(c, rgb):
    """A coin's top: a rim ring and a raised centre."""
    r = np.sqrt(((c.fu - 0.5) * c.w) ** 2 + ((c.fv - 0.5) * c.h) ** 2) / (min(c.w, c.h) / 2)
    rgb[(r > 0.74) & (r < 0.88)] *= 0.72
    rgb[r < 0.5] *= 1.10
    return rgb


# ---- art faces ------------------------------------------------------------------------------------------------------------------------

_ART = {}


def art_grid(glow=1.0):
    key = round(glow, 3)
    if key not in _ART:
        g = A.art(glow=key)
        _ART[key] = np.array([[p if p is not None else (0, 0, 0, 0) for p in row] for row in g], float)
    return _ART[key]


def art_sample(c, face):
    """The art under every texel, through the face's UV and rotation in the export (the art is 32x32 for the 16-unit UV space)."""
    u1, v1, u2, v2 = face['uv']
    r = face.get('rotation', 0)
    fu, fv = c.fu, c.fv
    s, t = {0: (fu, fv), 90: (fv, 1 - fu), 180: (1 - fu, 1 - fv), 270: (1 - fv, fu)}[r]
    x = np.clip(((u1 + s * (u2 - u1)) * 2).astype(int), 0, 31)
    y = np.clip(((v1 + t * (v2 - v1)) * 2).astype(int), 0, 31)
    return art_grid(1 + 0.12 * math.sin(2 * math.pi * c.t))[y, x][:, :3]


def emboss(c, rgb):
    """The art as an inlay: a lit rim up-left, a shadow down-right, found from the luminance step across each shape."""
    lum = (rgb * np.array([0.3, 0.59, 0.11])).sum(axis=1).reshape(c.nv, c.nu)
    pad = np.pad(lum, 1, mode='edge')
    e = (pad[2:, 2:] - pad[:-2, :-2]).ravel()                              # bright down-right of this texel = its up-left rim
    return rgb * (1 + 0.30 * np.clip(e / 90.0, -1, 1))[:, None]


def paint(c, mat, face, element_name):
    kind = mat[0]
    if kind == 'art':
        rgb = art_sample(c, face)
        if element_name.startswith('tag_'):                                  # paper: the ink stays as drawn, with a fibre and no relief
            return rgb * (0.93 + 0.14 * fbm(c.P * 5, 103))[:, None] * np.where(_h(c.tj, c.fid, 0, 79) > 0.85, 0.95, 1.0)[:, None], 0.0
        gold = (rgb[:, 0] > 150) & (rgb[:, 2] < 150) & (rgb[:, 0] - rgb[:, 2] > 60)
        rgb = emboss(c, rgb) * (0.94 + 0.12 * fbm(c.P * 3, 101))[:, None]
        m, _ = metal(c, hx(A.SWATCHES[0]))
        factor = (m @ [0.3, 0.59, 0.11]) / (hx(A.SWATCHES[0]) @ [0.3, 0.59, 0.11])
        rgb[gold] *= factor[gold][:, None] ** 0.9
        r = np.sqrt((c.fu - 0.5) ** 2 + (c.fv - 0.5) ** 2)
        core = (rgb[:, 0] > 215) & (rgb[:, 1] > 195) & (rgb[:, 2] > 130)    # the star's glowing heart: brightest at its centre
        rgb[core] *= (1.12 - 0.55 * r[core])[:, None]
        gem_px = (rgb[:, 0] > 200) & (rgb[:, 1] < 150) & (rgb[:, 2] > 110) & (rgb[:, 2] < 200)   # the crest's gem: lit from above
        rgb[gem_px] *= (1.16 - 0.34 * c.fv[gem_px])[:, None]
        # a glint sweeping the gold and the gem once a loop, the crest half a loop after the star; it starts and ends off the face so the loop closes
        pos = -0.4 + 1.9 * ((c.t + (0.5 if c.name == 'altar_body' else 0.0)) % 1.0)
        band = np.exp(-(((c.fu * 0.7 + c.fv * 0.5) - pos) / 0.085) ** 2)
        lit = gold | gem_px | core
        rgb[lit] *= (1 + 0.45 * band[lit])[:, None]
        return np.clip(rgb, 0, 255), 0.0
    name = mat[1] if len(mat) > 1 else None
    if kind == 'stone':
        return stone(c, (96, 90, 112), False)
    if kind == 'chis':
        return stone(c, (108, 102, 126), True)
    if kind == 'obsidian':
        return obsidian(c)
    if kind == 'bamboo':
        return bamboo(c)
    if kind == 'bamtop':
        return bamboo_top(c)
    base = hx(A.SWATCHES[A.S[name]])
    if name in ('gold', 'gold_d', 'bronze', 'silver'):
        rgb, e = metal(c, base)
        if element_name.startswith('coin') and c.dirn == 'up':
            rgb = coin_ring(c, rgb)
        elif element_name.startswith('coins'):
            if c.dirn not in ('up', 'down'):
                rgb[(c.V % 0.75) < EPS * 0.9] *= 0.66                      # the gaps between the stacked coins
                rgb[(np.floor(c.U * D) % 2) == 0] *= 0.93                  # reeded edge
        return rgb, e
    if name == 'glow':
        return glow(c, base)
    if name == 'flame':
        return flame(c, base)
    if name == 'pulse':
        return gem(c, base)
    if name == 'red':
        return cord(c, base)
    if name == 'paper':
        return paper(c, base)
    if name in ('leaf', 'leaf_d'):
        return leaf(c, base)
    if name == 'soil':
        return soil(c, base)
    if name == 'straw':
        return straw(c, base)
    if name == 'node':
        rgb, e = bamboo(c, base)
        return rgb * 0.92, e
    return plain(c, base)


def material_of(face, textures):
    path = textures[face['texture'][1:]]
    base = path.split('/')[-1]
    if base == 'polished_blackstone':
        return ('stone',)
    if base == 'chiseled_polished_blackstone':
        return ('chis',)
    if base == 'obsidian':
        return ('obsidian',)
    if base == 'bamboo_block':
        return ('bamboo',)
    if base == 'bamboo_block_top':
        return ('bamtop',)
    if base.endswith('_art'):
        return ('art',)
    u1, v1, u2, v2 = face['uv']
    cell = int((v1 + v2) / 2 // 4) * 4 + int((u1 + u2) / 2 // 4)
    return ('swatch', A.NAMES[cell])


# ---- the bake ---------------------------------------------------------------------------------------------------------------------------

_AO = {}


def animated(box, face, textures):
    """Does this face move? The lantern glass, the embers, the gem, the star on the stele and the crest on the altar's front."""
    mat = material_of(face, textures)
    return (mat[0] == 'swatch' and mat[1] in ('glow', 'flame', 'pulse')) or (mat[0] == 'art' and box.el['name'] in ('stele', 'altar_body'))


# How strong the baked shadow is. Minecraft shades each face of an item model again when it draws it, so what is painted in here stays gentle, about as
# deep as the game's own smooth lighting: a tucked-away texel keeps at least SHADE_FLOOR of its colour.
AO_LOCAL, AO_FAR, SHADE_FLOOR = 0.36, 0.10, 0.70
BEVEL_SHADE_BOTTOM, BEVEL_SHADE_RIGHT = 0.09, 0.06
# A tone curve on every lit (not glowing) texel: below 1 it raises the dark and middle tones, which is where vanilla textures sit higher than a painter's
# first instinct; white stays white. It is applied to brightness, scaling all three channels alike, so colours keep their saturation.
LIFT, LIFT_MOST = 0.76, 1.5


def bake_face(box, dirn, face, textures, boxes, fid, t=0.0, material_fn=None, paint_fn=None, size_fn=None):
    """One face's sprite. The three hooks let another model (tools/desk_bake.py) bring its own materials and sprite sizes to the same shading."""
    mat = (material_fn or material_of)(face, textures)
    el = box.el
    (x1, y1, z1), (x2, y2, z2) = box.lo, box.hi
    w = {'north': x2 - x1, 'south': x2 - x1, 'east': z2 - z1, 'west': z2 - z1, 'up': x2 - x1, 'down': x2 - x1}[dirn]
    h = {'north': y2 - y1, 'south': y2 - y1, 'east': y2 - y1, 'west': y2 - y1, 'up': z2 - z1, 'down': z2 - z1}[dirn]
    nu, nv = size_fn(box, dirn, face, w, h) if size_fn else (max(2, round(w * D)), max(2, round(h * D)))
    P0, fu, fv, w, h = box.face_points(dirn, nu, nv)
    c = Ctx(el['name'], dirn, P0, fu, fv, w, h, nu, nv, fid)
    c.t = t
    c.Pw = np.array([box.to_world(p) for p in P0]) if abs(box.R - np.eye(3)).max() > 1e-9 else P0      # model space, for shading that follows a shape
    result = (paint_fn or paint)(c, mat, face, el['name'])
    rgb, emissive = result[0], result[1]
    alpha = result[2] if len(result) > 2 else None                   # a painter may also return an alpha per texel (glass, a dial's outline)
    rgb = np.array(rgb, float)
    # bevel: a lit rim along the top and left edges, a shaded one along the bottom and right, fading on small faces
    if nu >= 4 and nv >= 4:
        k = min(1.0, min(w, h) / 3.0) * (0.35 if emissive else 1.0) * getattr(c, 'bevel', 1.0)
        grid = rgb.reshape(nv, nu, 3)
        grid[0, :] *= 1 + 0.16 * k
        grid[:, 0] *= 1 + 0.10 * k
        grid[-1, :] *= 1 - BEVEL_SHADE_BOTTOM * k
        grid[:, -1] *= 1 - BEVEL_SHADE_RIGHT * k
        rgb = grid.reshape(-1, 3)
    if not emissive:
        rgb = np.clip(rgb, 0, 255)
        light = np.clip(rgb @ np.array([0.299, 0.587, 0.114]) / 255.0, 1e-3, 1.0)
        gain = np.minimum(light ** (LIFT - 1.0), LIFT_MOST)
        gain = np.minimum(gain, 255.0 / np.maximum(rgb.max(axis=1), 1.0))        # no channel clips, which would shift the hue
        rgb = rgb * gain[:, None]
    # ambient occlusion
    Pw = np.array([box.to_world(p) for p in P0]) if abs(box.R - np.eye(3)).max() > 1e-9 else P0
    n = box.normal(dirn)
    key = (el['name'], dirn)
    if key not in _AO:
        _AO[key] = occlusion(Pw, n, boxes, box, c.rnd)               # computed once: the animated faces reuse it for every frame
    local, far = _AO[key]
    shade = 1 - AO_LOCAL * local - AO_FAR * far
    shade = np.round(np.clip(shade, SHADE_FLOOR, 1.0) * 20) / 20
    shade = 1 - (1 - shade) * (0.2 if emissive else 1.0) * getattr(c, 'ao', 1.0)          # a painter may turn either down, for a shape built of many cubes
    rgb = rgb * shade[:, None] + (1 - shade)[:, None] * np.array([10.0, 6.0, 26.0])[None, :]
    out = np.clip(rgb, 0, 255).reshape(nv, nu, 3).round().astype(np.uint8)
    if alpha is not None:
        out = np.concatenate([out, np.clip(np.asarray(alpha, float), 0, 255).reshape(nv, nu, 1).round().astype(np.uint8)], axis=2)
    return out


def pack(sprites, width=ATLAS_W):
    """Shelf packing, tallest first; returns {key: (x, y)} of each sprite's inner corner, and the atlas height."""
    order = sorted(sprites, key=lambda k: (-sprites[k].shape[0], -sprites[k].shape[1], k))
    pos, x, y, shelf = {}, 0, 0, 0
    for k in order:
        h, w = sprites[k].shape[:2]
        fw, fh = w + 2 * PAD, h + 2 * PAD
        if x + fw > width:
            x, y, shelf = 0, y + shelf, 0
        pos[k] = (x + PAD, y + PAD)
        x += fw
        shelf = max(shelf, fh)
    return pos, y + shelf


def paste(sheet, sprites, pos, row0=0):
    for k, spr in sprites.items():
        x, y = pos[k]
        h, w = spr.shape[:2]
        ext = np.pad(spr, ((PAD, PAD), (PAD, PAD), (0, 0)), mode='edge')
        sheet[row0 + y - PAD:row0 + y + h + PAD, x - PAD:x + w + PAD, :3] = ext[..., :3]
        sheet[row0 + y - PAD:row0 + y + h + PAD, x - PAD:x + w + PAD, 3] = ext[..., 3] if spr.shape[2] == 4 else 255


def uvs(sprites, pos, width, height):
    out = {}
    for (name, dirn), (x, y) in pos.items():
        h, w = sprites[(name, dirn)].shape[:2]
        out.setdefault(name, {})[dirn] = [round(x / width * 16, 5), round(y / height * 16, 5), round((x + w) / width * 16, 5), round((y + h) / height * 16, 5)]
    return out


def bake():
    data = A.export()
    boxes = [Box(e) for e in data['elements']]
    static, moving, fid = {}, {}, 0
    for box in boxes:
        for dirn, face in box.el['faces'].items():
            key = (box.el['name'], dirn)
            if animated(box, face, data['textures']):
                moving[key] = [bake_face(box, dirn, face, data['textures'], boxes, fid, k / FRAMES) for k in range(FRAMES)]
            else:
                static[key] = bake_face(box, dirn, face, data['textures'], boxes, fid)
            fid += 1
    pos, height = pack(static)
    height = (height + 15) // 16 * 16
    atlas = np.zeros((height, ATLAS_W, 4), np.uint8)
    paste(atlas, static, pos)
    Image.fromarray(atlas, 'RGBA').save(A.BAKE_PNG, optimize=False)
    mpos, mh = pack({k: v[0] for k, v in moving.items()}, GLOW_W)
    mh = (mh + 15) // 16 * 16
    strip = np.zeros((mh * FRAMES, GLOW_W, 4), np.uint8)
    for f in range(FRAMES):
        paste(strip, {k: v[f] for k, v in moving.items()}, mpos, f * mh)
    Image.fromarray(strip, 'RGBA').save(A.GLOW_PNG, optimize=False)
    A.BAKE_MAP.write_text(json.dumps({'geometry': A.geometry_hash(data['elements']), 'texels_per_unit': D, 'atlas': [ATLAS_W, height],
                                      'faces': uvs(static, pos, ATLAS_W, height),
                                      'animation': {'frames': FRAMES, 'frametime': FRAME_TICKS, 'frame': [GLOW_W, mh]},
                                      'animated_faces': uvs({k: v[0] for k, v in moving.items()}, mpos, GLOW_W, mh)},
                                     indent=1, sort_keys=True) + '\n', encoding='utf-8')
    print(f'baked {len(static)} static faces into {ATLAS_W}x{height} ({A.BAKE_PNG.stat().st_size // 1024} KB) and {len(moving)} moving faces into '
          f'{FRAMES} frames of {GLOW_W}x{mh} ({A.GLOW_PNG.stat().st_size // 1024} KB)')


# ---- a preview: ray-cast the shipped model through its map and the atlas, as the game would draw it --------------------------------------

def preview(out, yaw=35.0, pitch=22.0, size=900, target=(8, 11, 8), dist=70.0, fov_h=34.0, frame=0):
    model = A.model()
    sheets = {'bake': np.array(Image.open(A.BAKE_PNG).convert('RGB'))}
    if A.GLOW_PNG.exists():
        glow = np.array(Image.open(A.GLOW_PNG).convert('RGB'))
        fh = glow.shape[0] // FRAMES
        sheets['glow'] = glow[int(frame) % FRAMES * fh:(int(frame) % FRAMES + 1) * fh]
    render(model, sheets, out, yaw, pitch, size, target, dist, fov_h)


def render(model, sheets, out, yaw=35.0, pitch=22.0, size=900, target=(8, 11, 8), dist=70.0, fov_h=34.0):
    """Ray-cast `model` (an item model whose faces name '#key' textures) with sheets {key: RGB or RGBA array}, as the game would draw it, and save it to `out`.
    Translucent texels (glass) are composited over what is behind them, and a ray passes through a face the cube does not have."""
    boxes = [Box(e) for e in model['elements']]
    yaw_r, pit = math.radians(yaw), math.radians(pitch)
    fwd = -np.array([math.sin(yaw_r) * math.cos(pit), math.sin(pit), math.cos(yaw_r) * math.cos(pit)])
    cam = np.array(target, float) - fwd * dist
    right = np.cross(fwd, [0, 1, 0]); right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    xs = (np.arange(size) + 0.5) / size * 2 - 1
    gx, gy = np.meshgrid(xs, -xs)
    scale = math.tan(math.radians(fov_h) / 2)
    d = fwd[None, None] + gx[..., None] * scale * right + gy[..., None] * scale * up
    d = d.reshape(-1, 3); d /= np.linalg.norm(d, axis=1, keepdims=True)
    n_rays = len(d)
    color, trans = np.zeros((n_rays, 3)), np.ones(n_rays)
    origin = np.broadcast_to(cam, d.shape).copy()
    active = np.arange(n_rays)
    background = np.array([24.0, 24.0, 30.0])
    for layer in range(8):
        if not len(active):
            break
        o, dd = origin[active], d[active]
        best = np.full(len(active), np.inf)
        hit_box = np.full(len(active), -1)
        hit_dir = np.zeros(len(active), int)
        for j, b in enumerate(boxes):
            ol, dl = (o - b.center) @ b.R, dd @ b.R
            inv = 1.0 / np.where(np.abs(dl) < 1e-9, 1e-9, dl)
            t1, t2 = (-b.half - ol) * inv, (b.half - ol) * inv
            lo, hi = np.minimum(t1, t2), np.maximum(t1, t2)
            tmin, tmax = lo.max(axis=1), hi.min(axis=1)
            ok = (tmax > tmin) & (tmin > 0) & (tmin < best)
            axis = lo.argmax(axis=1)
            best = np.where(ok, tmin, best)
            hit_box = np.where(ok, j, hit_box)
            hit_dir = np.where(ok, axis * 2 + (dl[np.arange(len(active)), axis] < 0), hit_dir)
        miss = hit_box < 0
        color[active[miss]] += trans[active[miss]][:, None] * background
        trans[active[miss]] = 0
        col = np.zeros((len(active), 3))
        alpha = np.zeros(len(active))                                          # a face that does not exist is as clear as air
        for j, b in enumerate(boxes):
            sel = np.where(hit_box == j)[0]
            for code in np.unique(hit_dir[sel]):
                s2 = sel[hit_dir[sel] == code]
                axis, neg = divmod(int(code), 2)
                dirn = [['west', 'east'], ['down', 'up'], ['north', 'south']][axis][neg]
                face = b.el['faces'].get(dirn)
                if not face:
                    continue
                p = o[s2] + dd[s2] * best[s2, None]
                pl = (p - b.center) @ b.R + (b.lo + b.hi) / 2
                lo_, hi_ = b.lo, b.hi
                span = np.maximum(hi_ - lo_, 1e-6)
                if dirn == 'south':   fu, fv = (pl[:, 0] - lo_[0]) / span[0], (hi_[1] - pl[:, 1]) / span[1]
                elif dirn == 'north': fu, fv = (hi_[0] - pl[:, 0]) / span[0], (hi_[1] - pl[:, 1]) / span[1]
                elif dirn == 'west':  fu, fv = (pl[:, 2] - lo_[2]) / span[2], (hi_[1] - pl[:, 1]) / span[1]
                elif dirn == 'east':  fu, fv = (hi_[2] - pl[:, 2]) / span[2], (hi_[1] - pl[:, 1]) / span[1]
                elif dirn == 'up':    fu, fv = (pl[:, 0] - lo_[0]) / span[0], (pl[:, 2] - lo_[2]) / span[2]
                else:                 fu, fv = (pl[:, 0] - lo_[0]) / span[0], (hi_[2] - pl[:, 2]) / span[2]
                u1, v1, u2, v2 = face['uv']
                sheet = sheets[face['texture'][1:]]
                ah, aw = sheet.shape[:2]
                u = (u1 + np.clip(fu, 0, 0.9999) * (u2 - u1)) / 16 * aw
                v = (v1 + np.clip(fv, 0, 0.9999) * (v2 - v1)) / 16 * ah
                texel = sheet[np.clip(v.astype(int), 0, ah - 1), np.clip(u.astype(int), 0, aw - 1)].astype(float)
                lit = 0.55 + 0.45 * np.clip(b.normal(dirn) @ np.array([-0.3, 0.9, 0.35]), 0, 1)
                col[s2] = texel[:, :3] * lit
                alpha[s2] = texel[:, 3] / 255.0 if texel.shape[1] == 4 else 1.0
        hit = ~miss
        color[active[hit]] += (trans[active[hit]] * alpha[hit])[:, None] * col[hit]
        trans[active[hit]] *= 1 - alpha[hit]
        origin[active[hit]] = o[hit] + dd[hit] * (best[hit] + 1e-3)[:, None]
        active = active[hit & (trans[active] > 0.02)]
    color += trans[:, None] * background
    Image.fromarray(np.clip(color, 0, 255).astype(np.uint8).reshape(size, size, 3)).save(out)
    print('preview', out)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--preview':
        a = [float(v) for v in sys.argv[3:]]
        kw = {}
        if len(a) > 2:
            kw['fov_h'] = a[2]
        if len(a) > 5:
            kw['target'] = tuple(a[3:6])
        if len(a) > 6:
            kw['frame'] = a[6]
        preview(sys.argv[2], *a[:2], **kw)
    else:
        bake()
