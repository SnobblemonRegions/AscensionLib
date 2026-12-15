"""usage: python -I tools/model_zfight.py art/blockbench/research_bench.json

Z-fighting check for a Java block model: same-direction faces on the same plane that overlap (both drawn), and faces buried inside
another cube (wasted, and they show through translucent parts). Rotated cubes are compared in their own frame with cubes that share the
same rotation (Java models rotate about one axis, so cubes with equal angle/axis/origin-in-plane share a frame)."""
import json, sys, itertools
m = json.load(open(sys.argv[1], encoding='utf-8'))
E = m['elements']
EPS = 1e-4
AX = {'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1)}   # axis, 0=min side 1=max side
def frame(e):
    r = e.get('rotation')
    if not r or abs(r['angle']) < EPS: return ('none',)
    o = r['origin']; ax = r['axis']
    keep = {'x': (o[1], o[2]), 'y': (o[0], o[2]), 'z': (o[0], o[1])}[ax]
    return (ax, r['angle'], round(keep[0], 3), round(keep[1], 3))
def rect(e, face):
    a, side = AX[face]
    plane = (e['to'] if side else e['from'])[a]
    others = [i for i in range(3) if i != a]
    return plane, [(e['from'][i], e['to'][i]) for i in others]
def overlap(r1, r2):
    area = 1.0
    for (a0, a1), (b0, b1) in zip(r1, r2):
        d = min(a1, b1) - max(a0, b0)
        if d <= EPS: return 0.0
        area *= d
    return area
def inside(p, e, a, rr):
    """the face's rectangle lies strictly inside cube e's volume (not on its surface) on the face's axis and within it on the others"""
    if not (e['from'][a] + EPS < p < e['to'][a] - EPS): return False
    others = [i for i in range(3) if i != a]
    return all(e['from'][i] - EPS <= lo and hi <= e['to'][i] + EPS for i, (lo, hi) in zip(others, rr))
fights, buried = [], []
for (i, e1), (j, e2) in itertools.combinations(enumerate(E), 2):
    if frame(e1) != frame(e2): continue
    for face in AX:
        if face not in e1['faces'] or face not in e2['faces']: continue
        p1, r1 = rect(e1, face); p2, r2 = rect(e2, face)
        if abs(p1 - p2) < EPS:
            a = overlap(r1, r2)
            if a > EPS: fights.append((round(a, 3), e1.get('name'), e2.get('name'), face, p1))
for (i, e1), (j, e2) in itertools.permutations(enumerate(E), 2):
    if frame(e1) != frame(e2): continue
    for face in e1['faces']:
        a = AX[face][0]; p, rr = rect(e1, face)
        if inside(p, e2, a, rr): buried.append((e1.get('name'), face, 'inside', e2.get('name')))
print(f'{len(E)} elements')
print(f'z-fighting pairs: {len(fights)}')
for f in sorted(fights, reverse=True): print('  ', f)
print(f'buried faces: {len(buried)}')
for b in buried: print('  ', b)

# up/down faces of cubes turned about y keep their height: compare them across frames as polygons in the x-z plane
import math
def poly(e):
    r = e.get('rotation') or {'angle': 0, 'axis': 'y', 'origin': [8, 0, 8]}
    x0, z0, x1, z1 = e['from'][0], e['from'][2], e['to'][0], e['to'][2]
    pts = [(x0, z0), (x1, z0), (x1, z1), (x0, z1)]
    if r['axis'] != 'y' or abs(r['angle']) < EPS: return pts
    t = math.radians(r['angle']); ox, oz = r['origin'][0], r['origin'][2]
    # Minecraft turns +angle about +y: x' = cos*x + sin*z, z' = -sin*x + cos*z (about the origin)
    return [(ox + math.cos(t) * (x - ox) + math.sin(t) * (z - oz), oz - math.sin(t) * (x - ox) + math.cos(t) * (z - oz)) for x, z in pts]
def clip(subject, clipper):
    def inside(p, a, b): return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) >= -1e-9
    def inter(p, q, a, b):
        x1, y1, x2, y2, x3, y3, x4, y4 = *p, *q, *a, *b
        d = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4)
        t = ((x1 - x3) * (y3 - y4) - (y1 - y3) * (x3 - x4)) / d
        return (x1 + t * (x2 - x1), y1 + t * (y2 - y1))
    out = subject
    for k in range(len(clipper)):
        a, b = clipper[k], clipper[(k + 1) % len(clipper)]
        inp, out = out, []
        if not inp: break
        for n in range(len(inp)):
            p, q = inp[n], inp[(n + 1) % len(inp)]
            if inside(q, a, b):
                if not inside(p, a, b): out.append(inter(p, q, a, b))
                out.append(q)
            elif inside(p, a, b): out.append(inter(p, q, a, b))
    return out
def area(p): return abs(sum(p[i][0] * p[(i + 1) % len(p)][1] - p[(i + 1) % len(p)][0] * p[i][1] for i in range(len(p)))) / 2
def ccw(p): return p if sum(p[i][0] * p[(i + 1) % len(p)][1] - p[(i + 1) % len(p)][0] * p[i][1] for i in range(len(p))) > 0 else p[::-1]
cross = []
for e1, e2 in itertools.combinations(E, 2):
    if frame(e1) == frame(e2): continue
    if any(f[0] not in ('none', 'y') for f in (frame(e1), frame(e2))): continue
    for face, a in (('up', 'to'), ('down', 'from')):
        if face in e1['faces'] and face in e2['faces'] and abs(e1[a][1] - e2[a][1]) < EPS:
            ov = area(clip(ccw(poly(e1)), ccw(poly(e2))))
            if ov > EPS: cross.append((round(ov, 3), e1.get('name'), e2.get('name'), face, e1[a][1]))
print(f'cross-rotation z-fighting (up/down): {len(cross)}')
for c in sorted(cross, reverse=True): print('  ', c)

# which reported overlaps can actually be seen: two coplanar faces that both show one and the same flat colour render identically whichever wins
import importlib.util
_s = importlib.util.spec_from_file_location('bench_art', str(__import__('pathlib').Path(__file__).resolve().parent / 'bench_art.py')); _a = importlib.util.module_from_spec(_s); _s.loader.exec_module(_a)
GRIDS = _a.textures()
def colours(e, face):
    spec = e['faces'][face]; name = m['textures'][spec['texture'][1:]].split('/')[-1]
    if name not in GRIDS: return None
    u0, v0, u1, v1 = spec['uv']; g = GRIDS[name]
    return {g[y][x] for y in range(math.floor(min(v0, v1)), math.ceil(max(v0, v1))) for x in range(math.floor(min(u0, u1)), math.ceil(max(u0, u1)))}
by = {e.get('name'): e for e in E}
visible = []
for _, a1, a2, face, _p in fights + cross:
    c1, c2 = colours(by[a1], face), colours(by[a2], face)
    if not (c1 and c1 == c2 and len(c1) == 1): visible.append((a1, a2, face, c1 and len(c1), c2 and len(c2)))
print(f'VISIBLE z-fighting (faces that differ): {len(visible)}')
for v in visible: print('  ', v)
