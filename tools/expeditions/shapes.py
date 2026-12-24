"""Shapes for the expedition structures (docs/EXPEDITIONS-DESIGN.md): numpy masks in, Minecraft 1.21.1 structure templates out, cut into chunk-sized tiles."""
import gzip


import numpy as np

DATA_VERSION = 3955


class Vox:
    def __init__(self, sx, sy, sz, seed=1):
        self.s = (sx, sy, sz)
        self.a = np.full(self.s, -1, np.int32)      # -1: the cell is left as the world has it
        self.pal, self.ix = [], {}
        self.X, self.Y, self.Z = np.meshgrid(np.arange(sx), np.arange(sy), np.arange(sz), indexing="ij")
        self.X, self.Y, self.Z = (g.astype(np.float32) for g in (self.X, self.Y, self.Z))
        self.rng = np.random.default_rng(seed)
        self.seed = seed
        self._n = {}
        self.ents = {}

    # ---- blocks
    def b(self, name):
        if name not in self.ix:
            self.ix[name] = len(self.pal)
            self.pal.append(name)
        return self.ix[name]

    def put(self, mask, name):
        self.a[mask] = self.b(name)

    def one(self, x, y, z, name):
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        if 0 <= x < self.s[0] and 0 <= y < self.s[1] and 0 <= z < self.s[2]:
            self.a[x, y, z] = self.b(name)

    def get(self, x, y, z):
        v = self.a[int(x), int(y), int(z)]
        return None if v < 0 else self.pal[v]

    def solid(self):
        air = self.ix.get("air", -9)
        return (self.a >= 0) & (self.a != air)

    def noise(self, scale=8.0, seed=0, octaves=2):
        """Smooth value noise, 0..1."""
        key = (scale, seed, octaves)
        if key in self._n:
            return self._n[key]
        out, amp, tot = 0, 1.0, 0
        for o in range(octaves):
            sc = scale / 2 ** o
            r = np.random.default_rng(self.seed * 7919 + seed * 131 + o)
            g = [int(n / sc) + 3 for n in self.s]
            lat = r.random(g).astype(np.float32)
            v = lat
            for ax, n in enumerate(self.s):                       # one axis at a time: the same trilinear blend, far less work
                f = np.arange(n, dtype=np.float32) / sc
                i = f.astype(int)
                t = f - i
                t = (t * t * (3 - 2 * t)).astype(np.float32).reshape([-1 if k == ax else 1 for k in range(3)])
                v = np.take(v, i, ax) * (1 - t) + np.take(v, i + 1, ax) * t
            out, tot, amp = out + v * amp, tot + amp, amp * 0.5
        out = out / tot
        lo, hi = np.percentile(out, 2), np.percentile(out, 98)
        out = np.clip((out - lo) / (hi - lo + 1e-6), 0, 1)
        self._n[key] = out
        return out

    def paint(self, mask, stops, scale=7.0, jitter=0.35, seed=0, value=None):
        """Fills a mask from an ordered list of blocks: by noise, or by a 0..1 value (a gradient), with grain so bands blend."""
        v = self.noise(scale, seed) if value is None else np.clip(np.broadcast_to(value, self.s), 0, 1)
        r = np.random.default_rng(self.seed * 31 + seed)
        idx = v[mask] * len(stops) + (r.random(int(mask.sum())) - 0.5) * 2 * jitter * (1.0 if value is None else 1.6)
        idx = np.clip(idx, 0, len(stops) - 1e-3).astype(int)
        self.a[mask] = np.array([self.b(s) for s in stops])[idx]

    # ---- shapes (all return masks)
    def box(self, x0, y0, z0, x1, y1, z1):
        return (self.X >= x0) & (self.X <= x1) & (self.Y >= y0) & (self.Y <= y1) & (self.Z >= z0) & (self.Z <= z1)

    def ell(self, c, r):
        r = (r, r, r) if np.isscalar(r) else r
        return ((self.X - c[0]) / r[0]) ** 2 + ((self.Y - c[1]) / r[1]) ** 2 + ((self.Z - c[2]) / r[2]) ** 2 <= 1

    def dist(self, c):
        return np.sqrt((self.X - c[0]) ** 2 + (self.Y - c[1]) ** 2 + (self.Z - c[2]) ** 2)

    def rad(self, cx, cz):
        return np.hypot(self.X - cx, self.Z - cz)

    def ang(self, cx, cz):
        return np.degrees(np.arctan2(self.Z - cz, self.X - cx)) % 360

    def cyl(self, cx, cz, r, y0, y1):
        return (self.rad(cx, cz) <= r) & (self.Y >= y0) & (self.Y <= y1)

    def ring(self, cx, cz, r0, r1, y0, y1):
        d = self.rad(cx, cz)
        return (d >= r0) & (d <= r1) & (self.Y >= y0) & (self.Y <= y1)

    def tube(self, pts, r, samples=None, square=False):
        """A tube through the points (Catmull-Rom); r is one radius or a list along it."""
        path, rr = spline(pts, r, samples)
        out = np.zeros(self.s, bool)
        for (x, y, z), q in zip(path, rr):
            k = int(q + 2)
            x0, x1 = max(0, int(x) - k), min(self.s[0], int(x) + k + 2)
            y0, y1 = max(0, int(y) - k), min(self.s[1], int(y) + k + 2)
            z0, z1 = max(0, int(z) - k), min(self.s[2], int(z) + k + 2)
            if x0 >= x1 or y0 >= y1 or z0 >= z1:
                continue
            sl = (slice(x0, x1), slice(y0, y1), slice(z0, z1))
            dx, dy, dz = abs(self.X[sl] - x), abs(self.Y[sl] - y), abs(self.Z[sl] - z)
            out[sl] |= (np.maximum(np.maximum(dx, dy), dz) <= q) if square else (dx * dx + dy * dy + dz * dz <= q * q + 0.2)
        return out

    def torus(self, c, R, r, normal=(0, 1, 0), stretch=None):
        n = np.array(normal, float)
        n /= np.linalg.norm(n)
        P = (self.X - c[0], self.Y - c[1], self.Z - c[2])
        h = P[0] * n[0] + P[1] * n[1] + P[2] * n[2]
        q = np.sqrt(np.maximum(P[0] ** 2 + P[1] ** 2 + P[2] ** 2 - h ** 2, 0))
        return (q - R) ** 2 + h ** 2 <= r * r

    # ---- mask tools
    @staticmethod
    def sh(m, dx=0, dy=0, dz=0):
        out = np.zeros_like(m)
        src, dst = [], []
        for d, n in zip((dx, dy, dz), m.shape):
            src.append(slice(max(0, -d), n - max(0, d)))
            dst.append(slice(max(0, d), n - max(0, -d)))
        out[tuple(dst)] = m[tuple(src)]
        return out

    def top(self, m):
        return m & ~self.sh(m, dy=-1)

    def under(self, m):
        return m & ~self.sh(m, dy=1)

    def grow(self, m, n=1):
        for _ in range(n):
            m = m | self.sh(m, 1) | self.sh(m, -1) | self.sh(m, 0, 1) | self.sh(m, 0, -1) | self.sh(m, 0, 0, 1) | self.sh(m, 0, 0, -1)
        return m

    def skin(self, m, n=1):
        inner = ~self.grow(~m, n)
        return m & ~inner

    def rand(self, m, p, seed=0):
        r = np.random.default_rng(self.seed * 977 + seed)
        out = np.zeros(self.s, bool)
        idx = np.argwhere(m)
        idx = idx[r.random(len(idx)) < p]
        out[tuple(idx.T)] = True
        return out

    # ---- things
    def on_top(self, m, p, names, seed=0):
        """Scatters blocks on the free cells above a mask."""
        cells = self.sh(self.top(m), dy=1) & ~self.solid()
        r = np.random.default_rng(self.seed * 53 + seed)
        for x, y, z in np.argwhere(self.rand(cells, p, seed)):
            self.one(x, y, z, names[r.integers(len(names))])

    def hang(self, m, p, name, lo=2, hi=7, seed=0, end=None):
        """Hangs columns from the underside of a mask."""
        r = np.random.default_rng(self.seed * 59 + seed)
        for x, y, z in np.argwhere(self.rand(self.under(m), p, seed)):
            n = int(r.integers(lo, hi + 1))
            for k in range(1, n + 1):
                if y - k < 0 or self.solid()[x, y - k, z] if k == 1 else y - k < 0:
                    break
                self.one(x, y - k, z, end if end and k == n else name)

    def links(self, p0, p1, stops, R=2.6, r=0.95, step=4.4, seed=5):
        """A giant chain: links that alternate their facing along a line."""
        p0, p1 = np.array(p0, float), np.array(p1, float)
        d = p1 - p0
        L = np.linalg.norm(d)
        d /= L
        a = np.cross(d, (0.3, 0.1, 1.0))
        a /= np.linalg.norm(a)
        b = np.cross(d, a)
        out = np.zeros(self.s, bool)
        for i in range(int(L / step) + 1):
            c = p0 + d * i * step
            n = a if i % 2 else b
            side = np.cross(n, d)
            P = [(self.X - c[0]), (self.Y - c[1]), (self.Z - c[2])]
            u = (P[0] * d[0] + P[1] * d[1] + P[2] * d[2])
            v = (P[0] * side[0] + P[1] * side[1] + P[2] * side[2]) * 1.35
            h = (P[0] * n[0] + P[1] * n[1] + P[2] * n[2])
            q = np.hypot(np.sign(u) * np.maximum(abs(u) - 0.8, 0), v)
            out |= (q - R) ** 2 + h ** 2 <= r * r
        self.paint(out, stops, 5, 0.4, seed)
        return out

    def pokeball_disc(self, cx, cz, r, y, top, bottom, band, button, rim=None, turn=0.0, cells=None):
        d = self.rad(cx, cz)
        t = np.radians(turn)
        v = (self.Z - cz) * np.cos(t) - (self.X - cx) * np.sin(t)
        m = (d <= r) & (self.Y == y)
        if cells is not None:
            m &= cells
        w = max(1.0, r * 0.085)
        self.paint(m & (v < 0), top, 5, 0.5, 3)
        self.paint(m & (v >= 0), bottom, 5, 0.5, 4)
        self.paint(m & (abs(v) <= w), band, 5, 0.5, 5)
        self.paint(m & (d <= r * 0.3), band, 5, 0.5, 6)
        self.paint(m & (d <= r * 0.19), button, 5, 0.5, 7)
        if rim:
            self.paint(m & (d > r - max(1.2, r * 0.07)), rim, 5, 0.5, 8)

    def pokeball(self, c, r, top, bottom, band, button, axis=(0, 0, 1), up=(0, 1, 0)):
        """A Poke Ball sphere; the button faces along axis."""
        ax, up = np.array(axis, float), np.array(up, float)
        ax /= np.linalg.norm(ax)
        up /= np.linalg.norm(up)
        P = (self.X - c[0], self.Y - c[1], self.Z - c[2])
        d = np.sqrt(P[0] ** 2 + P[1] ** 2 + P[2] ** 2)
        m = d <= r
        h = P[0] * up[0] + P[1] * up[1] + P[2] * up[2]
        f = P[0] * ax[0] + P[1] * ax[1] + P[2] * ax[2]
        side = np.sqrt(np.maximum(d * d - f * f, 0))
        self.paint(m & (h > 0), top, 4, 0.5, 11)
        self.paint(m & (h <= 0), bottom, 4, 0.5, 12)
        self.paint(m & (abs(h) <= max(0.6, r * 0.1)), band, 4, 0.5, 13)
        self.paint(m & (f > 0) & (side <= r * 0.38), band, 4, 0.5, 14)
        self.paint(m & (f > 0) & (side <= r * 0.24), button, 4, 0.5, 15)
        return m

    def island(self, c, rx, rz, depth, body, top=None, seed=0, rough=0.35, thick=2):
        """A floating island: a flat, ragged top and a root of stalactites below."""
        n = self.noise(7, 100 + seed, 3)[:, 0:1, :]
        n2 = self.noise(3.2, 120 + seed, 2)[:, 0:1, :]
        d = np.sqrt(((self.X - c[0]) / rx) ** 2 + ((self.Z - c[2]) / rz) ** 2) + (n - 0.5) * rough * 1.6
        prof = np.maximum(1 - d, 0)
        low = c[1] - thick * (prof > 0) - depth * 1.35 * prof ** 1.1 * (0.5 + 0.9 * n2)
        hi = c[1] + np.round((n - 0.4) * 2.2 * np.clip(prof * 3, 0, 1))
        m = (d < 1) & (self.Y <= c[1] if thick == 0 else self.Y <= hi) & (self.Y >= low)
        self.paint(m, body, 6, 0.45, 30 + seed)
        if top:
            self.paint(self.top(m), top, 6, 0.5, 40 + seed)
        return m

    def connect(self, *names):
        """Joins fences and panes to their neighbours. Templates are placed as they are written, so nothing else would."""
        base = np.array([p.partition("[")[0] for p in self.pal] + ["air"])
        mine = np.isin(base, names)[self.a]
        loose = ("air", "light", "lantern", "chain", "ladder", "end_rod", "campfire", "structure_void")
        solid = (self.a >= 0) & ~np.isin(base, loose)[self.a] & ~np.array([any(k in b for k in ("_sign", "_slab", "_stairs", "_carpet", "_trapdoor", "_wall", "_banner")) for b in base])[self.a]
        joins = {"east": self.sh(solid, -1), "north": self.sh(solid, 0, 0, 1), "south": self.sh(solid, 0, 0, -1), "west": self.sh(solid, 1)}
        for x, y, z in np.argwhere(mine):
            name = base[self.a[x, y, z]]
            self.one(x, y, z, name + "[" + ",".join([f"{k}={str(bool(joins[k][x, y, z])).lower()}" for k in ("east", "north", "south")] + ["waterlogged=false", f"west={str(bool(joins['west'][x, y, z])).lower()}"]) + "]")

    # ---- output
    def tiles(self, name, start, connector_y, folder):
        """Writes the build as 16-block tiles joined by jigsaw blocks, and their pools. A template's whole block list is walked once for every chunk it
        touches, so one big file would stall world generation; a tile is walked for the one chunk it stands in (or at most four)."""
        import json
        import pathlib
        sx, sy, sz = self.s
        nx, nz = -(-sx // 16), -(-sz // 16)
        cx, cz = start
        res = pathlib.Path(folder)
        shapes, pools = res / "structure" / name, res / "worldgen/template_pool" / name
        for d in (shapes, pools):
            d.mkdir(parents=True, exist_ok=True)
            for old in d.iterdir():
                old.unlink()
        joints = {}                                                   # tile -> [(cell, orientation, name, target, pool)]

        def join(a, b, here, there):
            (ax, az), (bx, bz) = a, b
            w = lambda t, n, full: min(16, full - t * 16) if n else 16
            if here == "east":
                pa, pb = (ax * 16 + 15, az * 16 + 5), (bx * 16, bz * 16 + 5)
            elif here == "west":
                pa, pb = (ax * 16, az * 16 + 5), (bx * 16 + 15, bz * 16 + 5)
            elif here == "south":
                pa, pb = (ax * 16 + 9, az * 16 + 15), (bx * 16 + 9, bz * 16)
            else:
                pa, pb = (ax * 16 + 9, az * 16), (bx * 16 + 9, bz * 16 + 15)
            tag = f"ascensionlib:{name}/t{bx}_{bz}"
            joints.setdefault(a, []).append((pa, here, "minecraft:empty", tag, tag))
            joints.setdefault(b, []).append((pb, there, tag, "minecraft:empty", "minecraft:empty"))

        for x in range(cx, nx - 1):
            join((x, cz), (x + 1, cz), "east", "west")
        for x in range(cx, 0, -1):
            join((x, cz), (x - 1, cz), "west", "east")
        for x in range(nx):
            for z in range(cz, nz - 1):
                join((x, z), (x, z + 1), "south", "north")
            for z in range(cz, 0, -1):
                join((x, z), (x, z - 1), "north", "south")
        total = 0
        for tx in range(nx):
            for tz in range(nz):
                x0, z0 = tx * 16, tz * 16
                part = self.a[x0:x0 + 16, :, z0:z0 + 16].copy()
                extra = {(x - x0, y, z - z0): e for (x, y, z), e in self.ents.items() if x0 <= x < x0 + 16 and z0 <= z < z0 + 16}
                for (x, z), facing, jname, target, pool in joints.get((tx, tz), []):
                    cell = (x - x0, connector_y, z - z0)
                    assert cell not in extra, cell
                    was = self.get(x, connector_y, z) or "structure_void"      # which leaves the world's own block there
                    part[cell] = self.b(f"jigsaw[orientation={facing}_up]")
                    extra[cell] = {"id": "minecraft:jigsaw", "name": jname, "target": target, "pool": pool, "final_state": "minecraft:" + was, "joint": "aligned"}
                total += write(shapes / f"t{tx}_{tz}.nbt", part, self.pal, extra)
                pool = {"fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "projection": "rigid",
                        "location": f"ascensionlib:{name}/t{tx}_{tz}", "processors": "minecraft:empty"}}]}
                (pools / f"t{tx}_{tz}.json").write_text(json.dumps(pool, indent=2) + "\n", encoding="utf-8", newline="\n")
        return nx * nz, total


def write(path, a, pal, extra):
    """One structure template. extra: {cell: block entity data}."""
    import os
    import sys
    sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "structures"))
    import nbt
    used = sorted(set(np.unique(a[a >= 0]).tolist()))
    remap = {o: i for i, o in enumerate(used)}
    palette = []
    for o in used:
        base, _, props = pal[o].partition("[")
        entry = {"Name": base if ":" in base else "minecraft:" + base}
        if props:
            entry["Properties"] = dict(kv.split("=") for kv in props.rstrip("]").split(","))
        palette.append(entry)
    blocks = []
    cells = np.argwhere(a >= 0)
    for x, y, z in cells[np.lexsort((cells[:, 0], cells[:, 2], cells[:, 1]))].tolist():
        block = {"pos": [x, y, z], "state": remap[int(a[x, y, z])]}
        if (x, y, z) in extra:
            block["nbt"] = extra[(x, y, z)]
        blocks.append(block)
    data = nbt.dumps({"DataVersion": DATA_VERSION, "size": list(a.shape), "entities": [], "palette": palette, "blocks": blocks})
    if data[:2] == b"\x1f\x8b":
        data = gzip.decompress(data)
    with open(path, "wb") as f:                                       # the same bytes on every run
        f.write(gzip.compress(data, 9, mtime=0))
    return len(blocks)


def spline(pts, r=1.0, samples=None):
    P = np.array(pts, float)
    n = len(P)
    R = np.full(n, float(r)) if np.isscalar(r) else np.interp(np.linspace(0, 1, n), np.linspace(0, 1, len(r)), r)
    seg = np.linalg.norm(np.diff(P, axis=0), axis=1)
    out, rr = [], []
    for i in range(n - 1):
        p0, p1, p2, p3 = P[max(i - 1, 0)], P[i], P[i + 1], P[min(i + 2, n - 1)]
        k = samples or max(2, int(seg[i] * 2.2))
        for t in np.linspace(0, 1, k, endpoint=i == n - 2):
            out.append(0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3))
            rr.append(R[i] * (1 - t) + R[i + 1] * t)
    return np.array(out), np.array(rr)
