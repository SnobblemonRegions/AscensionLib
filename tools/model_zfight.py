"""usage: python -I tools/model_zfight.py <model.json> [<art module>.py ...]

Z-fighting check for a Java block model (art/blockbench/*.json). Two faces z-fight when they lie in the same plane, face the same way and
overlap. It checks every face of every cube, including cubes turned by an element rotation (their faces are rotated into world space first), and
reports only overlaps that can SHOW:
  - two faces that both sample one single flat colour (a palette swatch's flat rows) draw the same pixels whichever wins, so they are fine;
  - two faces that sample the same texture and map to the same texels over the overlap (as the wood UVs of neighbouring cubes do) are fine too;
  - everything else is reported, with the overlap's area in square texels.
It also lists faces that sit wholly inside another cube of the same orientation (buried: wasted, and they show through translucent parts) and
faces pressed flat against the opposite face of another cube (contact: never seen from outside, so they can be culled; not an error).

The art modules, when given, supply `textures()` (name -> 16x16 grid of RGBA) so flat colours can be told apart; a texture that is not in any of
them (vanilla's) is judged by its UV mapping alone. The exit status is 1 when anything visible is found.
"""
import importlib.util
import itertools
import json
import math
import pathlib
import sys

EPS = 1e-3
FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def corners(frm, to, face):
    """The face's four local corners as seen from outside: upper-left, upper-right, lower-right, lower-left."""
    (x1, y1, z1), (x2, y2, z2) = frm, to
    return {
        'north': [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        'south': [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        'east': [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        'west': [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        'up': [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        'down': [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


def rotate(p, rotation, inverse=False):
    if not rotation or abs(rotation['angle']) < 1e-9:
        return p
    a = math.radians(-rotation['angle'] if inverse else rotation['angle'])
    c, s = math.cos(a), math.sin(a)
    o = rotation['origin']
    x, y, z = p[0] - o[0], p[1] - o[1], p[2] - o[2]
    axis = rotation['axis']
    if axis == 'y':
        x, z = c * x + s * z, -s * x + c * z
    elif axis == 'x':
        y, z = c * y - s * z, s * y + c * z
    else:
        x, y = c * x - s * y, s * x + c * y
    return (x + o[0], y + o[1], z + o[2])


def sub(a, b): return tuple(i - j for i, j in zip(a, b))
def dot(a, b): return sum(i * j for i, j in zip(a, b))
def cross(a, b): return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    n = math.sqrt(dot(a, a))
    return tuple(i / n for i in a)


def clip(subject, clipper):
    """Sutherland-Hodgman: the convex polygon `subject` cut to the convex polygon `clipper` (both counter-clockwise, 2D)."""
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
        if not inp:
            break
        for n in range(len(inp)):
            p, q = inp[n], inp[(n + 1) % len(inp)]
            if inside(q, a, b):
                if not inside(p, a, b):
                    out.append(inter(p, q, a, b))
                out.append(q)
            elif inside(p, a, b):
                out.append(inter(p, q, a, b))
    return out


def area(p): return abs(sum(p[i][0] * p[(i + 1) % len(p)][1] - p[(i + 1) % len(p)][0] * p[i][1] for i in range(len(p)))) / 2
def ccw(p): return p if sum(p[i][0] * p[(i + 1) % len(p)][1] - p[(i + 1) % len(p)][0] * p[i][1] for i in range(len(p))) > 0 else p[::-1]


class Face:
    def __init__(self, element, face, textures):
        self.element, self.face = element.get('name', '?'), face
        spec = element['faces'][face]
        self.rotation = element.get('rotation')
        self.local = corners(element['from'], element['to'], face)
        self.world = [rotate(p, self.rotation) for p in self.local]
        self.normal = norm(cross(sub(self.world[1], self.world[0]), sub(self.world[3], self.world[0])))
        self.d = dot(self.normal, self.world[0])
        self.texture = textures.get(spec['texture'][1:]) if spec['texture'].startswith('#') else spec['texture']
        self.uv = spec.get('uv') or [0, 0, 16, 16]

    def uv_at(self, point):
        """The texel coordinates this face samples at a world point lying on it."""
        p = rotate(point, self.rotation, inverse=True)
        ul, ur, ll = self.local[0], self.local[1], self.local[3]
        s = dot(sub(p, ul), sub(ur, ul)) / dot(sub(ur, ul), sub(ur, ul))
        t = dot(sub(p, ul), sub(ll, ul)) / dot(sub(ll, ul), sub(ll, ul))
        u0, v0, u1, v1 = self.uv
        return (u0 + s * (u1 - u0), v0 + t * (v1 - v0))

    def colours(self, grids):
        """The set of colours of the texels this face covers, or None when the texture is not one we can read."""
        grid = grids.get(self.texture.split('/')[-1]) if self.texture else None
        if grid is None:
            return None
        u0, v0, u1, v1 = self.uv
        xs = range(max(0, math.floor(min(u0, u1))), min(16, math.ceil(max(u0, u1))))
        ys = range(max(0, math.floor(min(v0, v1))), min(16, math.ceil(max(v0, v1))))
        return {tuple(grid[y][x]) for y in ys for x in xs}


def frame(e):
    r = e.get('rotation')
    return ('none',) if not r or abs(r['angle']) < EPS else (r['axis'], r['angle'], round(r['origin'][0], 3), round(r['origin'][1], 3), round(r['origin'][2], 3))


def main(path, art_paths):
    model = json.load(open(path, encoding='utf-8'))
    grids = {}
    for art in art_paths:
        spec = importlib.util.spec_from_file_location(pathlib.Path(art).stem, art)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        grids.update(module.textures())
    textures = model['textures']
    elements = model['elements']
    faces = [Face(e, f, textures) for e in elements for f in FACES if f in e['faces'] and e['faces'][f].get('texture')]
    shown, harmless = [], 0
    for a, b in itertools.combinations(faces, 2):
        if a.element == b.element or dot(a.normal, b.normal) < 0.99999 or abs(a.d - b.d) > EPS:
            continue
        e1 = norm(sub(a.world[1], a.world[0]))
        e2 = cross(a.normal, e1)
        origin = a.world[0]

        def proj(poly):
            return ccw([(dot(sub(p, origin), e1), dot(sub(p, origin), e2)) for p in poly])
        overlap = clip(proj(a.world), proj(b.world))
        if len(overlap) < 3 or area(overlap) < 1e-3:
            continue
        points = [tuple(origin[i] + x * e1[i] + y * e2[i] for i in range(3)) for x, y in overlap]
        ca, cb = a.colours(grids), b.colours(grids)
        if ca is not None and ca == cb and len(ca) == 1:
            harmless += 1                                                      # one flat colour on both: identical pixels
            continue
        if a.texture == b.texture and all(max(abs(p - q) for p, q in zip(a.uv_at(pt), b.uv_at(pt))) < 0.06 for pt in points):
            harmless += 1                                                      # the same texels at the same places
            continue
        shown.append((round(area(overlap), 3), a.element, a.face, b.element, b.face))
    # faces buried inside another cube of the same orientation: wasted, and they show through glass
    buried = []
    for e1, e2 in itertools.permutations(elements, 2):
        if frame(e1) != frame(e2):
            continue
        for f, spec in e1['faces'].items():
            if not spec.get('texture'):
                continue
            axis = {'north': 2, 'south': 2, 'west': 0, 'east': 0, 'down': 1, 'up': 1}[f]
            plane = e1['to'][axis] if f in ('south', 'east', 'up') else e1['from'][axis]
            others = [i for i in range(3) if i != axis]
            if e2['from'][axis] + EPS < plane < e2['to'][axis] - EPS and all(e2['from'][i] - EPS <= e1['from'][i] and e1['to'][i] <= e2['to'][i] + EPS for i in others):
                buried.append((e1.get('name'), f, e2.get('name')))
    # faces pressed flat against another cube's opposite face, wholly covered by it: hidden whichever way you look from outside
    opposite = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}
    contact = []
    for e1, e2 in itertools.permutations(elements, 2):
        if frame(e1) != frame(e2):
            continue
        for f, spec in e1['faces'].items():
            if not spec.get('texture'):
                continue
            axis = {'north': 2, 'south': 2, 'west': 0, 'east': 0, 'down': 1, 'up': 1}[f]
            plane = e1['to'][axis] if f in ('south', 'east', 'up') else e1['from'][axis]
            plane2 = e2['to'][axis] if opposite[f] in ('south', 'east', 'up') else e2['from'][axis]
            others = [i for i in range(3) if i != axis]
            if abs(plane - plane2) < EPS and all(e2['from'][i] - EPS <= e1['from'][i] and e1['to'][i] <= e2['to'][i] + EPS for i in others):
                contact.append((e1.get('name'), f, e2.get('name')))
    print(f'{len(elements)} elements, {len(faces)} faces')
    print(f'coplanar overlaps that cannot show: {harmless}')
    print(f'VISIBLE z-fighting: {len(shown)}')
    for s in sorted(shown, reverse=True):
        print('  ', s)
    print(f'buried faces: {len(buried)}')
    for b in buried:
        print('  ', b)
    print(f'contact faces (hidden against another cube, can be culled): {len(contact)}')
    if '--contact' in sys.argv:
        for c in contact:
            print('  ', c)
    return 1 if shown else 0


if __name__ == '__main__':
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], [a for a in sys.argv[2:] if not a.startswith('--')]))
