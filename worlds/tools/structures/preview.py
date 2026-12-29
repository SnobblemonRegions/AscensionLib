"""A textured, lit ray-caster for a vox.Voxels, so a structure can be judged without a game client.

Every block is 4x4x4 sub-voxels, so slabs, stairs, walls, fences, panes, lanterns, trapdoors and so on have their real silhouettes. Faces are textured from the
vanilla client jar (read locally, never copied into the repo; set MC_CLIENT_JAR to point elsewhere). Lighting follows the game's rules: sky light falls straight
down and both it and block light (lanterns, glow) spread one level per block, 15 down to 0; a face takes the light of the air next to it, with the usual
face shading and a small ambient occlusion. `time='night'` dims the sky so the lamps show.
"""
import math
import os
import zipfile

import numpy as np
from PIL import Image

import vox
from vox import split_state
from blocks import FACES, block_textures, shape_mask, opaque, emit_level, GRASS, texture

SUB = 4


class Scene:
    def __init__(self, v, ground=0):
        self.v = v
        self.ground = ground                                  # the y of the first air layer above the terrain the structure stands on
        P = len(v.palette)
        self.masks = np.zeros((P, 4, 4, 4), bool)
        self.tex_id = np.zeros((P, 6), np.int32)
        self.tint = np.ones((P, 6, 3), np.float32)
        self.grass_side = np.zeros((P, 6), bool)
        self.rot = np.zeros((P, 6), bool)
        self.alpha_scale = np.ones(P, np.float32)
        self.emit = np.zeros(P, np.int32)
        self.opaque = np.zeros(P, bool)
        self.glow = np.zeros(P, bool)
        stack = [np.zeros((16, 16, 4), np.uint8)]
        names = {}
        for p, state in enumerate(v.palette):
            short = split_state(state)[0].split(':')[-1]
            self.masks[p] = shape_mask(state)
            self.opaque[p] = opaque(state) and self.masks[p].all()
            e = emit_level(state)
            self.emit[p] = e
            self.glow[p] = e >= 12
            if short in ('air', 'cave_air', 'barrier', 'structure_void', 'light'):
                continue
            if short == 'tinted_glass':
                self.alpha_scale[p] = 0.9
            for fi, f in enumerate(FACES):
                tname, tint, rot = block_textures(state)[f]
                if tname not in names:
                    t = texture(tname)
                    names[tname] = len(stack)
                    stack.append(t if t is not None else texture('stone'))
                self.tex_id[p, fi] = names[tname]
                self.rot[p, fi] = rot
                if tint == 'GRASS_SIDE':
                    self.grass_side[p, fi] = True
                elif tint is not None:
                    self.tint[p, fi] = tint
        self.overlay = texture('grass_block_side_overlay')
        self.stack = np.stack(stack)
        self._prepare()

    def _prepare(self):
        v = self.v
        X, Y, Z = v.size
        G = v.grid
        idx = np.clip(G, 0, None)
        sub = self.masks[idx]                                     # X Y Z 4 4 4
        vals = (idx + 1).astype(np.uint16)
        occ = np.where(sub & (G >= 0)[..., None, None, None], vals[..., None, None, None], 0).astype(np.uint16)
        self.occ = occ.transpose(0, 3, 1, 4, 2, 5).reshape(X * 4, Y * 4, Z * 4)
        solid = np.zeros((X, Y, Z), bool)
        solid[G >= 0] = self.opaque[idx[G >= 0]]
        self.solid = solid
        self.light_sky, self.light_block = self._lights(solid, G, idx)

    def _lights(self, solid, G, idx):
        X, Y, Z = solid.shape
        sky = np.zeros((X, Y, Z), np.int8)
        for y in range(Y - 1, -1, -1):
            above = sky[:, y + 1, :] if y + 1 < Y else np.full((X, Z), 15, np.int8)
            sky[:, y, :] = np.where(solid[:, y, :], 0, above)
        blk = np.where(G >= 0, self.emit[idx], 0).astype(np.int8)
        free = ~solid
        for arr in (sky, blk):
            for _ in range(14):
                best = arr.copy()
                for axis in range(3):
                    for sh in (1, -1):
                        rolled = np.roll(arr, sh, axis=axis)
                        edge = [slice(None)] * 3
                        edge[axis] = slice(0, 1) if sh == 1 else slice(-1, None)
                        rolled[tuple(edge)] = 0
                        best = np.maximum(best, rolled - 1)
                arr[:] = np.where(free, best, arr)
        return sky, blk

    def cell_light(self, cx, cy, cz, daylight):
        X, Y, Z = self.v.size
        ok = (cx >= 0) & (cx < X) & (cy >= 0) & (cy < Y) & (cz >= 0) & (cz < Z)
        qx, qy, qz = np.clip(cx, 0, X - 1), np.clip(cy, 0, Y - 1), np.clip(cz, 0, Z - 1)
        s = np.where(ok, self.light_sky[qx, qy, qz], 15).astype(np.float32)
        b = np.where(ok, self.light_block[qx, qy, qz], 0).astype(np.float32)
        return s * daylight, b

    def occupied(self, sx, sy, sz):
        SX, SY, SZ = self.occ.shape
        ok = (sx >= 0) & (sx < SX) & (sy >= 0) & (sy < SY) & (sz >= 0) & (sz < SZ)
        out = np.zeros(sx.shape, bool)
        out[ok] = self.occ[sx[ok], sy[ok], sz[ok]] > 0
        return out


def _lm(level):
    return 0.035 + 0.965 * np.power(0.8, 15 - np.clip(level, 0, 15))


def lightmap(sky, block, daylight, gamma=0.5):
    """The colour the game multiplies a face by for its sky and block light (LightTexture, overworld, the default brightness setting)."""
    curve = lambda level: (level / 15) / (4 - 3 * (level / 15))
    b = curve(np.clip(block, 0, 15)) * 1.5
    out = np.stack([b, b * ((b * 0.6 + 0.4) * 0.6 + 0.4), b * (b * b * 0.6 + 0.4)], axis=1)
    dark = np.array([daylight * 0.65 + 0.35] * 2 + [1.0], np.float32)
    out = out + curve(np.clip(sky, 0, 15))[:, None] * (daylight * 0.95 + 0.05) * dark[None]
    out = np.clip(out * 0.96 + 0.03, 0, 1)
    out = out * (1 - gamma) + (1 - (1 - out) ** 4) * gamma
    return np.clip(out * 0.96 + 0.03, 0, 1).astype(np.float32)


_TANG = {0: (1, 2), 1: (0, 2), 2: (0, 1)}
_RING = ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1))


def render(scene, out, eye, target, fov=40.0, size=(900, 700), time='day', ortho=None, exposure=1.0, fog=(70, 190)):
    """Draw the scene to out (png). eye/target are in block units; ortho=<half height in blocks> gives an orthographic view."""
    SX, SY, SZ = scene.occ.shape
    W, H = size
    eye = np.array(eye, float)
    target = np.array(target, float)
    fwd = target - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0])
    if np.linalg.norm(right) < 1e-6:
        right = np.array([1.0, 0, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    xs = (np.arange(W) + 0.5) / W * 2 - 1
    ys = -((np.arange(H) + 0.5) / H * 2 - 1)
    gx, gy = np.meshgrid(xs, ys)
    asp = W / H
    if ortho:
        o = eye[None, None] + gx[..., None] * ortho * asp * right + gy[..., None] * ortho * up
        d = np.broadcast_to(fwd, o.shape).copy()
    else:
        sc = math.tan(math.radians(fov) / 2)
        d = fwd[None, None] + gx[..., None] * sc * asp * right + gy[..., None] * sc * up
        d /= np.linalg.norm(d, axis=2, keepdims=True)
        o = np.broadcast_to(eye, d.shape).copy()
    o = o.reshape(-1, 3) * SUB
    d = d.reshape(-1, 3)
    N = len(o)
    daylight = 1.0 if time == 'day' else 0.22
    sky_top, sky_hor = ((110, 165, 232), (196, 222, 244)) if time == 'day' else ((5, 7, 22), (22, 26, 52))
    t_up = np.clip(d[:, 1] * 1.4 + 0.15, 0, 1)
    sky = np.array(sky_hor, np.float32)[None] * (1 - t_up[:, None]) + np.array(sky_top, np.float32)[None] * t_up[:, None]
    color = np.zeros((N, 3), np.float32)
    trans = np.ones(N, np.float32)
    grass = texture('grass_block_top')

    safe = np.where(np.abs(d) < 1e-12, 1e-12, d)
    t1 = (0 - o) / safe
    t2 = (np.array([SX, SY, SZ], float) - o) / safe
    near_t = np.minimum(t1, t2)
    tmin = near_t.max(axis=1)
    tmax = np.maximum(t1, t2).min(axis=1)
    t0 = np.maximum(tmin, 0)
    plane_y = scene.ground * SUB
    t_plane = np.where(d[:, 1] < -1e-9, (plane_y - o[:, 1]) / safe[:, 1], np.inf)
    t_plane = np.where(t_plane > 0, t_plane, np.inf)

    def ground_color(hp, dist):
        gxw, gzw = hp[:, 0] / SUB, hp[:, 2] / SUB
        tx = (np.floor(gxw * 16) % 16).astype(int)
        tz = (np.floor(gzw * 16) % 16).astype(int)
        noise = 0.84 + 0.16 * ((np.floor(gxw) * 7 + np.floor(gzw) * 13) % 5) / 4
        base = grass[tz, tx, :3].astype(np.float32) * np.array(GRASS, np.float32)[None] * noise[:, None] * _lm(15 * daylight)
        return base

    ids = np.where(tmax > t0)[0]
    p = o[ids] + d[ids] * (t0[ids, None] + 1e-4)
    cell = np.clip(np.floor(p).astype(np.int64), 0, [SX - 1, SY - 1, SZ - 1])
    step = np.where(d[ids] > 0, 1, -1)
    tdelta = np.abs(1.0 / safe[ids])
    tmax_c = ((cell + (step > 0)) - o[ids]) / safe[ids]
    t_enter = t0[ids].copy()
    axis_last = np.argmax(near_t[ids], axis=1)
    X, Y, Z = scene.v.size

    for _ in range(SX + SY + SZ + 8):
        if len(ids) == 0:
            break
        n = len(ids)
        rows = np.arange(n)
        cx, cy, cz = cell[:, 0], cell[:, 1], cell[:, 2]
        val = scene.occ[cx, cy, cz]
        past = (t_enter > t_plane[ids] + 1e-3) & (trans[ids] > 0)               # the ray has reached the ground plane before anything else
        if past.any():
            sel = ids[past]
            hp = o[sel] + d[sel] * t_plane[sel, None]
            color[sel] += trans[sel, None] * ground_color(hp, 0)
            trans[sel] = 0
        hit = (val > 0) & (trans[ids] > 0.02) & ~past
        if hit.any():
            s = np.where(hit)[0]
            gi = ids[s]
            pidx = val[s].astype(np.int64) - 1
            ax = axis_last[s]
            sign = -step[s, ax]
            hp = o[gi] + d[gi] * t_enter[s, None]
            fb = (hp / SUB) % 1.0
            face = np.where(ax == 0, np.where(sign > 0, 0, 1), np.where(ax == 1, np.where(sign > 0, 2, 3), np.where(sign > 0, 4, 5)))
            fx, fy, fz = fb[:, 0], fb[:, 1], fb[:, 2]
            u = np.select([face == 0, face == 1, face == 2, face == 3, face == 4, face == 5], [1 - fz, fz, fx, fx, fx, 1 - fx])
            vv = np.select([face == 2, face == 3], [fz, 1 - fz], default=1 - fy)
            rot = scene.rot[pidx, face]
            u2 = np.where(rot, vv, u)
            v2 = np.where(rot, u, vv)
            tx = np.clip((u2 * 16).astype(int), 0, 15)
            ty = np.clip((v2 * 16).astype(int), 0, 15)
            texel = scene.stack[scene.tex_id[pidx, face], ty, tx].astype(np.float32)
            rgb = texel[:, :3] * scene.tint[pidx, face]
            gs = scene.grass_side[pidx, face]
            if gs.any() and scene.overlay is not None:
                ov = scene.overlay[ty[gs], tx[gs]].astype(np.float32)
                rgb[gs] = rgb[gs] * (1 - ov[:, 3:4] / 255) + ov[:, :3] * np.array(GRASS, np.float32)[None] * (ov[:, 3:4] / 255)
            alpha = texel[:, 3] / 255.0 * scene.alpha_scale[pidx]
            # light of the air the face looks into (or the block's own cell when it is open)
            bx, by, bz = cx[s] // SUB, cy[s] // SUB, cz[s] // SUB                     # the ray walks quarter blocks; light is per block
            lx = np.where(ax == 0, sign, 0)
            ly = np.where(ax == 1, sign, 0)
            lz = np.where(ax == 2, sign, 0)
            s1, b1 = scene.cell_light(bx + lx, by + ly, bz + lz, daylight)
            s0, b0 = scene.cell_light(bx, by, bz, daylight)
            open_here = ~scene.solid[np.clip(bx, 0, X - 1), np.clip(by, 0, Y - 1), np.clip(bz, 0, Z - 1)]
            blk_l = np.where(open_here, np.maximum(b1, b0), b1)
            shade = np.select([face == 2, face == 3, (face == 0) | (face == 1)], [1.0, 0.5, 0.6], default=0.8)
            # ambient occlusion from the sub-voxels in a ring just off the surface
            hs = np.stack([np.where(ax == i, sign, 0) for i in range(3)], axis=1)
            outc = np.floor(hp - hs * 1e-3).astype(np.int64) + hs
            cnt = np.zeros(len(s), np.float32)
            for da, db in _RING:
                pos = outc.copy()
                for axv in (0, 1, 2):
                    m_ = ax == axv
                    if m_.any():
                        ta, tb = _TANG[axv]
                        pos[m_, ta] += da
                        pos[m_, tb] += db
                cnt += scene.occupied(pos[:, 0], pos[:, 1], pos[:, 2]).astype(np.float32) * (0.5 if (da and db) else 1.0)
            ao = np.clip(1.0 - 0.085 * cnt, 0.55, 1.0)
            light = lightmap(np.where(open_here, np.maximum(s1, s0), s1) / daylight, blk_l, daylight) * (shade * ao)[:, None]
            color[gi] += (trans[gi] * alpha)[:, None] * rgb * light * exposure
            trans[gi] = trans[gi] * (1 - alpha)
        axn = np.argmin(tmax_c, axis=1)
        t_enter = tmax_c[rows, axn]
        cell[rows, axn] += step[rows, axn]
        tmax_c[rows, axn] += tdelta[rows, axn]
        axis_last = axn
        inside = ((cell[:, 0] >= 0) & (cell[:, 0] < SX) & (cell[:, 1] >= 0) & (cell[:, 1] < SY) & (cell[:, 2] >= 0) & (cell[:, 2] < SZ))
        keep = inside & (trans[ids] > 0.02)
        ids, cell, step, tdelta, tmax_c, t_enter, axis_last = ids[keep], cell[keep], step[keep], tdelta[keep], tmax_c[keep], t_enter[keep], axis_last[keep]
    # what is left: the ground beyond the structure, then the sky
    rest = np.where((trans > 0.02) & (t_plane < np.inf))[0]
    if len(rest):
        hp = o[rest] + d[rest] * t_plane[rest, None]
        base = ground_color(hp, 0)
        dist = np.linalg.norm(hp - o[rest], axis=1) / SUB
        f = np.clip((dist - fog[0]) / (fog[1] - fog[0]), 0, 1)[:, None]
        color[rest] += trans[rest, None] * (base * (1 - f) + sky[rest] * f)
        trans[rest] = 0
    color += trans[:, None] * sky
    Image.fromarray(np.clip(color, 0, 255).astype(np.uint8).reshape(H, W, 3)).save(out)
    return out
