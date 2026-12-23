"""The Charting Atlas and its gate (docs/CHARTERS-DESIGN.md): the geometry and the paint of every model.

The models are built into Blockbench projects by tools/atlas_blockbench.py, which saves art/blockbench/atlas_*.bbmodel, Blockbench's own Java
exports and the painted textures; tools/build_resourcepack.py only copies those, so the pack check needs neither Blockbench nor numpy. This
file is the source of both: change it and run atlas_blockbench.py again (needs numpy and a Blockbench, see there). A hand edit in Blockbench
is kept only until the next run.

Java model rules: a cube turns about one axis by -45, -22.5, 0, 22.5 or 45 degrees. Sizes are in texels (16 to a block), painted at two
pixels a texel. The models' front is south (+z). Each model that moves in game is its own model; `pivot` is the point of the scene that sits at
the model's middle (8, 8, 8), which is what the display turns about.
"""
import json
import math

import numpy as np

DENSITY = 2                        # painted pixels per texel
ALL = ('north', 'south', 'east', 'west', 'up', 'down')


def rgb(*hexes):
    return np.array([[int(h[i:i + 2], 16) for i in (0, 2, 4)] for h in hexes], float)


RED = rgb('5c0d1c', '8c1526', 'bd2431', 'e23b3b', 'f7685a', 'ffb3a0')
WHITE = rgb('6f7590', '9aa1ba', 'c3c9db', 'e3e7f2', 'f6f8fd', 'ffffff')
BLACK = rgb('08090f', '141724', '232839', '3a4158', '59627f')
GOLD = rgb('5a3a10', '8f641c', 'c4902c', 'ebbd48', 'ffdf7e', 'fff6c4')
GRASS = rgb('1d4527', '2a5f30', '3b7d39', '529c42', '74bc4f', 'a3d967')
DIRT = rgb('2b1b17', '43291f', '5d3a28', '7a4f33', '966845')
ROCK = rgb('171a2a', '252a3e', '383f57', '4f5773', '6d7590', '939ab2')
STONE = rgb('2a2e40', '40465c', '5a6179', '777f97', '979fb5', 'bcc3d4')
NIGHT = rgb('070a1f', '0d1338', '152057', '21337c', '3553ab')
CYAN = rgb('0d4a68', '157ca3', '2cb7dc', '7ee8fb', 'd6fdff', 'ffffff')
# parts the game colours with the Charter's type are painted grey: the type colour is multiplied over them
GREY = rgb('3c3c3c', '6c6c6c', 'bcbcbc', 'ebebeb', 'ffffff', 'ffffff')
SWIRL = rgb('1c1c1c', '343434', '545454', '808080', 'b8b8b8', 'ffffff')      # further apart, so the arms show as they turn


def hsh(a, b, c, seed=0):
    v = (a.astype(np.int64) * 374761393 + b.astype(np.int64) * 668265263 + c.astype(np.int64) * 2147483647 + seed * 1442695041) & 0xffffffff
    v = ((v ^ (v >> 13)) * 1274126177) & 0xffffffff
    return ((v ^ (v >> 16)) & 0xffff) / 65535.0


def vnoise(x, y, seed):
    xi, yi = np.floor(x), np.floor(y)
    xf, yf = x - xi, y - yi
    xf, yf = xf * xf * (3 - 2 * xf), yf * yf * (3 - 2 * yf)
    z = np.zeros_like(xi)
    a, b = hsh(xi, yi, z, seed), hsh(xi + 1, yi, z, seed)
    c, d = hsh(xi, yi + 1, z, seed), hsh(xi + 1, yi + 1, z, seed)
    return (a * (1 - xf) + b * xf) * (1 - yf) + (c * (1 - xf) + d * xf) * yf


def pick(ramp, idx):
    return ramp[np.clip(np.round(idx), 0, len(ramp) - 1).astype(int)]


# ---------------------------------------------------------------- shapes ----------------------------------------------------------------

def cube(name, a, b, faces=ALL, rot=None):
    return {'name': name, 'from': [round(float(v), 3) for v in a], 'to': [round(float(v), 3) for v in b], 'faces': list(faces), 'rot': rot}


def turn(axis, angle, origin):
    return {'axis': axis, 'angle': angle, 'origin': [round(float(v), 3) for v in origin]}


def voxel_ball(name, c, R, y0, y1, unit=1.0, wobble=0.0, seed=0):
    """A round solid as stacked voxel discs from y0 to y1; R may be a function of the layer's height."""
    cx, cy, cz = c
    out, y = [], y0
    while y < y1 - 1e-6:
        h = min(unit, y1 - y)
        mid = y + h / 2
        r = R(mid) if callable(R) else math.sqrt(max(0, R * R - (mid - cy) ** 2))
        rows = []
        step = min(unit, 1.0)
        z = -math.ceil(r)
        while z < math.ceil(r) - 1e-6:
            zz = z + step / 2
            if abs(zz) < r:
                w = math.sqrt(r * r - zz * zz)
                if wobble:
                    w += (float(hsh(np.array([int(z * 2)]), np.array([int(mid * 3)]), np.array([seed]), 5)[0]) - 0.5) * wobble * 2
                w = max(step, round(w / step) * step)
                if rows and rows[-1][2] == w: rows[-1][1] = z + step
                else: rows.append([z, z + step, w])
            z += step
        for a, b, w in rows:
            out.append(cube(f'{name}_{len(out)}', (cx - w, y, cz + a), (cx + w, y + h, cz + b)))
        y += h
    return out


# the twelve sides of a drum: the face each is cut from and its turn. None turns by 45, where the game could light a face either way
DRUM = tuple((face, base + turned, turned) for face, base in (('south', 0), ('east', 90), ('north', 180), ('west', 270))
             for turned in (-22.5, 0, 22.5))


def drum(name, cx, cz, r, y0, y1, hole=0.0, hair=0):
    """A twelve-sided layer of radius r, open inside hole: one box from the middle out to each side. The game lights a turned face as the
    way it was before the turn, so every side within 45 degrees of the front is lit exactly as the front is, and a ball built of these has
    no sideways slivers across its face, which stacked blocks have and no paint can hide."""
    sides = [(math.radians(az), r * (0.972 if turned else 1.0)) for _, az, turned in DRUM]
    corners = []
    for (a, h), (b, k) in zip(sides, sides[1:] + sides[:1]):             # where each side's line meets the next
        det = math.sin(a) * math.cos(b) - math.cos(a) * math.sin(b)
        corners.append(((h * math.cos(b) - k * math.cos(a)) / det, (math.sin(a) * k - math.sin(b) * h) / det))
    out = []
    for i, ((face, az, turned), (_, h)) in enumerate(zip(DRUM, sides)):
        back = math.radians(turned)                                        # into the box's own frame, before its turn
        ends = [(x * math.cos(back) - z * math.sin(back), x * math.sin(back) + z * math.cos(back)) for x, z in (corners[i - 1], corners[i])]
        across = [p[0] if face in ('south', 'north') else p[1] for p in ends]
        lo, hi, inner = min(across), max(across), min(hole, h - 0.5)
        near, far = {'south': ((lo, inner), (hi, h)), 'north': ((lo, -h), (hi, -inner)),
                     'east': ((inner, lo), (h, hi)), 'west': ((-h, lo), (-inner, hi))}[face]
        lift = 0.004 * ((i + hair) % 3)                                     # neighbours' tops a hair apart, so they cannot flicker
        out.append(cube(f'{name}_{i}', (cx + near[0], y0 + lift, cz + near[1]), (cx + far[0], y1 - lift, cz + far[1]), (face, 'up', 'down'),
                        turn('y', turned, (cx, y0, cz)) if turned else None))
    return out


def lathe(name, c, R, y0, y1, unit=0.5):
    """A ball (or a slice of one) as stacked drums, each open where the layers above and below cover it."""
    cx, cy, cz = c
    layers, y = [], y0
    while y < y1 - 1e-6:
        h = min(unit, y1 - y)
        r = math.sqrt(max(0, R * R - (y + h / 2 - cy) ** 2))
        if r >= 0.8: layers.append((y, y + h, r))
        y += h
    out = []
    for n, (low, high, r) in enumerate(layers):
        covered = 0 if n in (0, len(layers) - 1) else min(layers[n - 1][2], layers[n + 1][2])
        out += drum(f'{name}_{n}', cx, cz, r, low, high, max(0.0, covered - 0.9), n)
    return out


def oval(name, cx, cz, rx, rz, y0, y1):
    """A flat round-ended slab, one voxel row at a time."""
    out, z = [], -rz
    while z < rz - 1e-6:
        w = round(rx * math.sqrt(max(0, 1 - ((z + 0.5) / rz) ** 2)))
        if w: out.append(cube(f'{name}_{len(out)}', (cx - w, y0, cz + z), (cx + w, y1, cz + min(z + 1, rz))))
        z += 1
    return out


def plant(name, x, y, z, w, h):
    """Two crossed cut-out planes."""
    return [cube(f'{name}_0', (x - w / 2, y, z), (x + w / 2, y + h, z), ('north', 'south'), turn('y', 45, (x, y, z))),
            cube(f'{name}_1', (x, y, z - w / 2), (x, y + h, z + w / 2), ('east', 'west'), turn('y', 45, (x, y, z)))]


# the placed Ball's button: where its middle is, and its rings from the outside in as (name, radius, how far it stands off the Ball)
BOSS_Y = 15.9
BOSS = (('black_btnring', 2.15, 0.35), ('white_btn', 1.6, 0.6), ('black_btncore', 0.95, 0.68), ('white_btncap', 0.68, 0.9))


def ball_front(y):
    """How far the Ball of the atlas reaches forward at height y, as its layers build it: the black band, and the white bowl under it."""
    if y >= 16.0: return 7.9
    mid = 10.0 + math.floor((y - 10.0) / 0.5) * 0.5 + 0.25
    return math.sqrt(7.6 ** 2 - (mid - 17.0) ** 2)


def boss_front(y):
    """The face the button is set into. The Ball has a ledge where the black band overhangs the bowl, and a button following it would show
    that ledge's underside as a dark line across its middle: it slopes evenly from the bowl at its foot up to the band instead."""
    if y >= 16.0: return ball_front(y)
    foot = BOSS_Y - BOSS[0][1]
    low = ball_front(foot)
    return low + (ball_front(16.0) - low) * (y - foot) / (16.0 - foot)


def boss(name, r, out_by, step=0.25):
    """One ring of the button, set into the Ball's front: thin rows that follow its layers from top to bottom and bend where its twelve
    sides do, so the button curves with the Ball and stands off it by the same little everywhere."""
    out, bend = [], math.radians(22.5)
    y = math.floor((BOSS_Y - r) / step) * step
    while y < BOSS_Y + r:
        mid = y + step / 2
        if abs(mid - BOSS_Y) < r:
            w = max(2 * step, math.sqrt(r * r - (mid - BOSS_Y) ** 2))              # no one-pixel tips at the top and bottom
            front = boss_front(mid)
            corner = front * (0.972 - math.cos(bend)) / math.sin(bend)          # where a drum's front side ends (drum)
            mitre = out_by * math.tan(bend / 2)                                # so the face in front meets the bent ones cleanly
            back, ahead = 8 + front - 1.2, 8 + front + out_by
            behind = ('north',) if mid > 17.9 else ()                           # above the rim there is nothing behind it
            flat = w <= corner + mitre
            half = w if flat else corner + mitre
            out.append(cube(f'{name}_{len(out)}', (8 - half, y, back), (8 + half, y + step, ahead),
                            ('south', 'east', 'west', 'up', 'down') + behind if flat else ('south', 'up', 'down') + behind))
            for side in (() if flat else (1, -1)):
                ends = sorted((side * (corner - mitre), side * (corner + (w - corner) / math.cos(bend))))
                out.append(cube(f'{name}_{len(out)}', (8 + ends[0], y + 0.003, back), (8 + ends[1], y + step - 0.003, ahead),
                                ('south', 'east' if side > 0 else 'west', 'up', 'down') + behind,
                                turn('y', side * 22.5, (8 + side * corner, y, 8 + front))))
        y += step
    for c in out: c['boss'] = True
    return out


def button(name, x, y, z0, z1, r, step=0.25):
    """A round boss facing south, built of thin rows so its rim reads as a circle."""
    rows, v = [], -math.ceil(r / step) * step
    while v < r - 1e-6:
        mid = v + step / 2
        if abs(mid) < r:
            w = max(step, round(math.sqrt(r * r - mid * mid) / step) * step)
            if rows and rows[-1][2] == w: rows[-1][1] = v + step
            else: rows.append([v, v + step, w])
        v += step
    return [cube(f'{name}_{i}', (x - w, y + a, z0), (x + w, y + b, z1)) for i, (a, b, w) in enumerate(rows)]


def star(name, x, y, z, s):
    return [cube(f'{name}_0', (x - s, y - s, z - 0.3), (x + s, y + s, z + 0.3), rot=turn('z', 45, (x, y, z))),
            cube(f'{name}_1', (x - s * 0.28, y - s * 2.1, z - 0.2), (x + s * 0.28, y + s * 2.1, z + 0.2)),
            cube(f'{name}_2', (x - s * 2.1, y - s * 0.28, z - 0.15), (x + s * 2.1, y + s * 0.28, z + 0.15))]


def crystal(name, x, y, z, w, h, lean=0):
    r = turn('z', lean, (x, y, z)) if lean else None
    return [cube(f'{name}_0', (x - w / 2, y, z - w / 2), (x + w / 2, y + h, z + w / 2), rot=r),
            cube(f'{name}_1', (x - w / 4, y + h, z - w / 4), (x + w / 4, y + h + w * 0.7, z + w / 4), rot=r)]


def ring(name, c, r, t, depth):
    """A flat ring of sixteen bars lying in the x-z plane."""
    cx, cy, cz = c
    L = r * math.tan(math.radians(11.25))
    out = []
    for side in range(4):
        box = [((cx - L, cz - r), (cx + L, cz - r + t)), ((cx + r - t, cz - L), (cx + r, cz + L)),
               ((cx - L, cz + r - t), (cx + L, cz + r)), ((cx - r, cz - L), (cx - r + t, cz + L))][side]
        radial = [('north', 'south'), ('east', 'west'), ('south', 'north'), ('west', 'east')][side]
        for k, ang in enumerate((-22.5, 0, 22.5, 45)):
            out.append(cube(f'{name}_{side}{k}', (box[0][0], cy - depth / 2, box[0][1]), (box[1][0], cy + depth / 2, box[1][1]),
                            ('up', 'down') + radial, turn('y', ang, c) if ang else None))
    return out


# ---------------------------------------------------------------- the atlas ---------------------------------------------------------------

BALL = (8, 17.0, 8)
ORBIT_TILT = 22.5                  # degrees about x, applied by the display (station/AtlasModels)
LID_TILT = -22.5                   # the lid's lean back, likewise the display's
BOB = 'lid stars shards'           # for the reader: these models bob; the globe, orbit and vortex turn


def atlas_scene(unit=0.5, lid_y=27.0, globe_y=21.6, globe_r=3.0):
    """Every piece of the atlas where it stands. unit is the voxel size of the round parts (the item's icon uses a coarser one)."""
    globe, lid_c = (8, globe_y, 8), (8, lid_y, 7.0)
    e = []
    # the isle: a grass cap over earth, then rock drawing in to a ragged point
    e += voxel_ball('turf_cap', (8, 0, 8), lambda y: 11.3, 8.0, 9.4, 1.4, 0.7, 1)
    e += voxel_ball('earth_under', (8, 0, 8), lambda y: 10.2 if y > 7 else 8.8, 6.0, 8.0, 1.0, 0.8, 2)
    for r, y0, y1, dx, dz, sd in ((7.4, 4.6, 6.0, 0.3, -0.4, 3), (5.6, 3.2, 4.6, -0.6, 0.2, 4), (3.8, 2.0, 3.2, 0.5, 0.4, 5),
                                  (2.2, 1.0, 2.0, -0.2, -0.3, 6)):
        e += voxel_ball('rock_under', (8 + dx, 0, 8 + dz), lambda y, r=r: r, y0, y1, y1 - y0, 1.0, sd)
    for x, z, y, h in ((3.6, 11.0, 1.6, 2.8), (12.6, 5.2, 2.4, 2.4), (11.4, 12.0, 3.0, 1.8)):
        e.append(cube('rock_tooth', (x - 1, y, z - 1), (x + 1, y + h + 1.4, z + 1)))
    for x, y, z, s in ((-2.4, 3.4, 10, 1.0), (17.8, 5.0, 12.5, 0.8), (16.0, 1.6, 6, 0.6)):
        e.append(cube('rock_pebble', (x - s, y - s, z - s), (x + s, y + s, z + s), rot=turn('y', 45, (x, y, z))))
    # water spilling off the front edge
    for x, z, w, low in ((15.0, 15.4, 1.5, 0.4), (16.3, 14.3, 0.8, 3.2)):
        e.append(cube('water_fall', (x - w / 2, low, z), (x + w / 2, 9.45, z), ('north', 'south'), turn('y', 45, (x, 0, z))))
    e.append(cube('foam_splash', (13.6, 0.3, 13.8), (16.6, 0.5, 16.8), ('up',), turn('y', 45, (15.1, 0, 15.3))))
    # plants round the Ball, the front left clear for its button
    for x, z, k in ((-1.0, 9.0, 0), (1.0, 14.5, 1), (8.0, 18.0, 0), (17.0, 8.0, 1), (13.5, -0.5, 0), (2.5, 0.0, 1), (18.0, 11.5, 0)):
        e += plant('tuft_a', x, 9.4, z, 3.0, 2.4 if k else 3.0)
    for x, z, k in ((-0.6, 12.4, 'gold'), (3.6, 16.6, 'pink'), (17.6, 5.4, 'white'), (6.0, -1.6, 'gold')):
        e += plant(f'flower_{k}', x, 9.4, z, 2.0, 2.6)
    for x, z, w, h, lean in ((-0.8, 3.4, 2.0, 5.6, 22.5), (0.8, 1.6, 1.4, 3.2, 0), (16.6, 2.6, 2.0, 5.6, -22.5), (15.0, 1.0, 1.4, 3.2, 0)):
        e += crystal('gem_crystal', x, 9.4, z, w, h, lean)
    # the lower half of the Ball, seated in a stone collar, its mouth the star chart
    e += voxel_ball('collar_stone', (8, 0, 8), lambda y: 5.6, 9.4, 10.8, 1.4)
    smooth_ball = unit < 1                              # the placed device is turned on a lathe; the item's icon stays in blocks
    if smooth_ball:
        e += lathe('white_low', BALL, 7.6, 10.0, 16.0)
        e += drum('black_seam', 8, 8, 7.9, 16.0, 17.2)
        e += drum('black_lip', 8, 8, 7.9, 17.2, 17.9, 6.6)
    else:
        e += voxel_ball('white_low', BALL, 7.6, 10.0, 16.0, unit)
        e += voxel_ball('black_seam', BALL, lambda y: 7.9, 16.0, 17.2, 1.2)
    for c in ([] if smooth_ball else voxel_ball('black_lip', BALL, lambda y: 7.9, 17.2, 17.9, 0.7)):     # a round lip: the disc less its middle
        x0, y0, z0 = c['from']
        x1, y1, z1 = c['to']
        inner = math.sqrt(max(0, 6.6 ** 2 - min(abs(z0 - 8), abs(z1 - 8)) ** 2))
        if max(abs(z0 - 8), abs(z1 - 8)) >= 6.6 or inner <= 0:
            e.append(c)
        else:
            e.append(cube('black_lip', (x0, y0, z0), (8 - inner, y1, z1)))
            e.append(cube('black_lip', (8 + inner, y0, z0), (x1, y1, z1)))
    e += voxel_ball('chart_face', BALL, lambda y: 6.6, 17.2, 17.35, 0.5 if unit < 1 else 1.0)
    if smooth_ball:
        for ring_name, ring_r, out_by in BOSS:
            e += boss(ring_name, ring_r, out_by)
    else:
        e += button('black_btnring', 8, 16.6, 14.6, 16.4, 2.75)
        e += button('white_btn', 8, 16.6, 16.4, 17.0, 1.85)
        e += button('black_btncore', 8, 16.6, 17.0, 17.15, 1.2)
        e += button('white_btncap', 8, 16.6, 17.15, 17.55, 0.85)
    # the upper half, lifted and tipped back
    if smooth_ball:                                     # upright: the display tips it (a box can turn about one axis only)
        lid = drum('lidblack_seam', 8, 7.0, 7.9, lid_y, lid_y + 1.2)
        lid += lathe('red_top', (8, lid_y + 0.6, 7.0), 7.6, lid_y + 1.2, lid_y + 8.0)
    else:
        lid = voxel_ball('lidblack_seam', lid_c, lambda y: 7.9, lid_y, lid_y + 1.2, 1.2)
        lid += voxel_ball('red_top', (8, lid_y + 0.6, 7.0), 7.6, lid_y + 1.2, lid_y + 8.0, unit)
    lid += voxel_ball('night_inside', lid_c, lambda y: 6.6, lid_y - 0.15, lid_y, 0.5 if unit < 1 else 1.0)
    for c in lid:
        if smooth_ball: c['tilt'] = LID_TILT
        else: c['rot'] = turn('x', LID_TILT, lid_c)
    e += lid
    # between the halves: the globe, one gold orbit with three stars, and the light that holds it up
    e += voxel_ball('orb_globe', globe, globe_r, globe_y - globe_r, globe_y + globe_r, unit)
    e += ring('gold_orbit', globe, globe_r + 2.6, 0.5, 0.45)
    for deg in (20, 140, 260):
        a = math.radians(deg)
        e += star('spark_gold', globe[0] + math.cos(a) * (globe_r + 2.35), globe[1], globe[2] + math.sin(a) * (globe_r + 2.35), 0.55)
    e.append(cube('beam_light', (3.0, 17.35, 8), (13.0, 24.0, 8), ('north', 'south')))
    e.append(cube('beam_light', (8, 17.35, 3.0), (8, 24.0, 13.0), ('east', 'west')))
    for x, y, s in ((-4.0, 24.5, 0.75), (20.0, 24.5, 0.75), (-2.2, 18.6, 0.45), (18.2, 18.6, 0.45)):      # two stars either side, mirrored
        e += star('spark_white', x, y, 8, s)
    return e, {'orbc': globe, 'ball': BALL, 'lid': lid_c}


# which pieces of the scene go to which model
ATLAS_PARTS = {
    'atlas_isle': ('turf_', 'earth_', 'rock_', 'tuft_', 'flower_', 'collar_', 'white_', 'black_'),
    'atlas_glow': ('chart_', 'gem_'),
    'atlas_water': ('water_', 'foam_'),
    'atlas_lid': ('lidblack_', 'red_', 'night_'),
    'atlas_globe': ('orb_',),
    'atlas_orbit': ('gold_', 'spark_gold'),
    'atlas_stars': ('spark_white',),
    'atlas_beam': ('beam_',),
}


# ---------------------------------------------------------------- the gate ----------------------------------------------------------------

G = (8, 16.0, 8)                   # the middle of the window
KEY = (8, 28.4, 9.4)               # the keystone Ball


def gate_scene():
    e = []
    cx, cy, cz = G
    # the mound and the way in
    e += oval('rock_base', 8, 8, 19.0, 6.6, 0.0, 1.4)
    e += oval('turf_top', 8, 8, 17.6, 5.6, 1.4, 2.8)
    for x, z, r in ((8.0, 16.2, 3.6), (6.6, 21.6, 3.0), (9.0, 26.4, 2.4)):
        e += oval('paving_step', x, z, r * 1.25, r * 0.72, 0.0, 0.7)
    # eight wedge stones, a gap at every eighth of the circle
    for k in range(8):
        deg = 22.5 + 45 * k                          # clockwise from the top
        side = int(((deg + 45) % 360) // 90)         # 0 top, 1 right, 2 bottom, 3 left
        rel = deg - side * 90
        rel = rel - 360 if rel > 180 else rel
        ang = -rel                                   # a turn about +z is anticlockwise seen from the front

        def arc(name, r0, r1, hw, z0, z1, faces=ALL):
            a, b = [((cx - hw, cy + r0, z0), (cx + hw, cy + r1, z1)), ((cx + r0, cy - hw, z0), (cx + r1, cy + hw, z1)),
                    ((cx - hw, cy - r1, z0), (cx + hw, cy - r0, z1)), ((cx - r1, cy - hw, z0), (cx - r0, cy + hw, z1))][side]
            c = cube(name, a, b, faces, turn('z', ang, G) if ang else None)
            c['arc'] = (deg, r0, r1)
            return c
        e.append(arc(f'voussoir_in_{k}', 10.6, 12.8, 3.7, 6.2, 9.8))
        e.append(arc(f'voussoir_out_{k}', 12.8, 15.4, 4.9, 5.7, 10.3))
        e.append(arc(f'voussoir_boss_{k}', 11.8, 14.6, 2.9, 10.3, 11.0))
        e.append(arc(f'rune_glyph_{k}', 11.8, 14.6, 2.6, 11.03, 11.03, ('south',)))
        if deg in (22.5, 337.5, 67.5, 292.5):
            e.append(arc(f'moss_top_{k}', 15.4, 15.95, 4.2 - (k % 2) * 0.8, 5.9, 10.1))
    for x, y, h in ((0.6, 28.0, 7.0), (15.4, 28.0, 5.0), (-4.2, 22.0, 5.4), (20.2, 22.0, 6.6)):
        e.append(cube('vine_hang', (x - 1.1, y - h, 10.36), (x + 1.1, y, 10.36), ('north', 'south')))      # over the stones, under the carved panels
    # shards floating in the side gaps, mirrored
    for deg in (45, 90, 135, 225, 270, 315):
        a = math.radians(deg)
        x, y = cx + math.sin(a) * 13.4, cy + math.cos(a) * 13.4
        e.append(cube('shard_gap', (x - 0.8, y - 0.8, 8.6), (x + 0.8, y + 0.8, 10.2), rot=turn('z', 45, (x, y, 9.4))))
    # the keystone Ball
    bx, by, bz = KEY
    e += lathe('white_key', KEY, 3.6, by - 3.5, by - 0.5)
    e += drum('black_key', bx, bz, 3.8, by - 0.5, by + 0.5)
    e += lathe('red_key', KEY, 3.6, by + 0.5, by + 3.5)
    e += button('black_keyring', bx, by, bz + 3.2, bz + 4.1, 1.5)
    e += button('white_keybtn', bx, by, bz + 4.1, bz + 4.6, 0.95)
    # a crystal lantern at each end
    for s in (-1, 1):
        x = 8 + s * 15.6
        e += crystal('tint_post', x, 2.8, 8, 2.6, 6.4)
        e += crystal('tint_side', x - s * 2.0, 2.8, 9.6, 1.4, 3.0, s * 22.5)
        e += crystal('tint_side', x + s * 1.6, 2.8, 6.8, 1.2, 2.4, -s * 22.5)
    for x, z in ((-4.4, 12.0), (20.4, 12.0), (-1.0, 4.4), (17.0, 4.4)):
        e += plant('tuft_g', x, 2.8, z, 3.0, 2.6)
    for x, z, k in ((-6.6, 10.8, 'white'), (22.8, 10.6, 'gold')):
        e += plant(f'flower_{k}', x, 2.8, z, 2.0, 2.4)
    # the window: the type's swirl behind, the far isle in front of it
    e.append(cube('vortex_swirl', (cx - 11.5, cy - 11.5, 7.9), (cx + 11.5, cy + 11.5, 8.1), ('north', 'south')))
    e.append(cube('window_isle', (cx - 11.5, cy - 11.5, 7.65), (cx + 11.5, cy + 11.5, 8.35), ('north', 'south')))
    return e, {'gate': G, 'ball': KEY}


GATE_PARTS = {
    'atlas_gate': ('rock_', 'turf_', 'paving_', 'voussoir_', 'moss_', 'vine_', 'tuft_', 'flower_', 'white_', 'black_', 'red_'),
    'atlas_gate_glow': ('rune_', 'tint_'),
    'atlas_gate_shards': ('shard_',),
    'atlas_gate_vortex': ('vortex_',),
    'atlas_gate_window': ('window_',),
}
TINTED = ('atlas_gate_glow', 'atlas_gate_shards', 'atlas_gate_vortex')
# the models carrying a painted Ball that stands still: each has a second picture for facing east or west, where the game lights it otherwise
SIDED = ('atlas_isle', 'atlas_lid', 'atlas_gate')

# the point of the scene each moving model turns or bobs about (its model's middle); the others keep the scene's own coordinates
PIVOTS = {'atlas_lid': (8, 27.0, 7.0), 'atlas_globe': (8, 21.6, 8), 'atlas_orbit': (8, 21.6, 8),
          'atlas_gate_vortex': G, 'atlas_gate_window': G}
# which picture each model paints on
SHEET = {**{name: 'atlas_device' for name in ATLAS_PARTS}, 'atlas_water': 'atlas_water', 'charting_atlas': 'atlas_item',
         **{name: 'atlas_gate' for name in GATE_PARTS}}


def shifted(c, pivot):
    """The cube moved so that the pivot sits at the model's middle. The paint still sees the scene's coordinates."""
    d = [8 - pivot[i] for i in range(3)]
    out = dict(c, scene=c, **{'from': [round(c['from'][i] + d[i], 3) for i in range(3)], 'to': [round(c['to'][i] + d[i], 3) for i in range(3)]})
    if c['rot']:
        out['rot'] = dict(c['rot'], origin=[round(c['rot']['origin'][i] + d[i], 3) for i in range(3)])
    return out


# ---------------------------------------------------------------- hidden faces ------------------------------------------------------------

NORMALS = {'north': (2, -1), 'south': (2, 1), 'west': (0, -1), 'east': (0, 1), 'down': (1, -1), 'up': (1, 1)}
CUTOUT = ('tuft', 'flower', 'vine', 'water', 'foam', 'beam', 'rune', 'vortex', 'window')


def cull(elements, floor=False):
    """Drops the faces nothing can see: those wholly inside other solid cubes that turn the same way, and with floor the ones on the ground."""
    solid = {}
    for c in elements:
        if c['name'].split('_')[0] not in CUTOUT and all(c['to'][i] - c['from'][i] > 0.01 for i in range(3)):
            solid.setdefault(json.dumps(c['rot']), []).append(c['from'] + c['to'])
    solid = {k: np.array(v) for k, v in solid.items()}
    out = []
    for c in elements:
        boxes = solid.get(json.dumps(c['rot']))
        kept = []
        for face in c['faces']:
            axis, sign = NORMALS[face]
            at = c['to'][axis] if sign > 0 else c['from'][axis]
            if floor and face == 'down' and at <= 0.01: continue
            if boxes is not None and c['name'].split('_')[0] not in CUTOUT:
                spans = []
                for i in range(3):
                    if i == axis:
                        spans.append(np.array([at + 0.02 * sign]))
                    else:
                        n = max(1, int(math.ceil((c['to'][i] - c['from'][i]) / 0.25)))
                        spans.append(c['from'][i] + (np.arange(n) + 0.5) * (c['to'][i] - c['from'][i]) / n)
                pts = np.stack(np.meshgrid(*spans, indexing='ij'), -1).reshape(-1, 3)
                inside = ((pts[:, None, :] >= boxes[None, :, :3] - 1e-4) & (pts[:, None, :] <= boxes[None, :, 3:] + 1e-4)).all(2).any(1)
                if inside.all(): continue
            kept.append(face)
        if kept: out.append(dict(c, faces=kept))
    return out


def models():
    """{model name: its cubes, each with what the paint needs (meta)}."""
    out = {}
    atlas, meta = atlas_scene()
    for name, prefixes in ATLAS_PARTS.items():
        part = [c for c in atlas if c['name'].startswith(prefixes) and not (name == 'atlas_orbit' and c['name'].startswith('spark_white'))]
        out[name] = [dict(shifted(c, PIVOTS.get(name, (8, 8, 8))), meta=meta) for c in cull(part)]
    # the item: one still model of the whole device, its round parts coarser and its lid lower so it stays inside a model's bounds
    item, meta = atlas_scene(unit=1.0, lid_y=23.6, globe_y=20.6, globe_r=2.4)
    out['charting_atlas'] = [dict(shifted(c, (8, 8, 8)), meta=meta) for c in cull(item)]
    gate, meta = gate_scene()
    for name, prefixes in GATE_PARTS.items():
        part = [c for c in gate if c['name'].startswith(prefixes)]
        out[name] = [dict(shifted(c, PIVOTS.get(name, (8, 8, 8))), meta=meta) for c in cull(part, floor=name == 'atlas_gate')]
    covered = {c['name'].split('_')[0] for c in atlas} | {c['name'].split('_')[0] for c in gate}
    drawn = {c['name'].split('_')[0] for part in out.values() for c in part}
    assert covered <= drawn, ('pieces in no model', covered - drawn)
    return out


# ---------------------------------------------------------------- paint -------------------------------------------------------------------

def chart(x, z):
    """The star chart: night sky, two tier circles, the branching routes and their stars. x, z are texels from the middle."""
    r = np.hypot(x, z)
    out = pick(rgb('0b1030', '111a47', '18265e', '22357a'), 2.6 - r / 4.0 + vnoise(x / 2.3, z / 2.3, 5) * 1.6 - 0.8)
    out[vnoise(x / 3.1 + 9, z / 3.1, 11) > 0.66] *= 0.55
    out[vnoise(x / 3.1 + 9, z / 3.1, 11) > 0.66] += np.array([54, 27, 76])
    for rr in (3.0, 5.8):
        out[np.abs(r - rr) < 0.26] = [58, 82, 150]
    home = (0.0, 0.0)
    routes = [(home, (-2.6, -1.8)), ((-2.6, -1.8), (-5.6, -2.0)), ((-2.6, -1.8), (-3.4, -5.0)), (home, (3.0, -1.2)),
              ((3.0, -1.2), (4.6, -4.6)), ((3.0, -1.2), (6.4, 0.8)), (home, (0.4, 3.0)), ((0.4, 3.0), (-3.2, 5.0)), ((0.4, 3.0), (3.8, 4.8))]
    for i, (a, b) in enumerate(routes):
        dx, dy = b[0] - a[0], b[1] - a[1]
        t = np.clip(((x - a[0]) * dx + (z - a[1]) * dy) / (dx * dx + dy * dy), 0, 1)
        d = np.hypot(x - a[0] - t * dx, z - a[1] - t * dy)
        on = d < 0.3 if i % 3 == 0 else (d < 0.3) & ((t * 6).astype(int) % 2 == 0)
        out[on] = [255, 206, 92] if i % 3 == 0 else [110, 196, 235]
    colours = [[255, 214, 90], [240, 128, 48], [120, 200, 80], [79, 134, 238], [248, 88, 136], [168, 144, 240], [143, 214, 214]]
    for i, (nx, nz) in enumerate([home] + [b for _, b in routes]):
        dx, dz = x - nx, z - nz
        out[((np.abs(dx) < 0.3) & (np.abs(dz) < 1.05)) | ((np.abs(dz) < 0.3) & (np.abs(dx) < 1.05))] = colours[i % len(colours)]
        out[np.hypot(dx, dz) < (0.62 if i else 0.9)] = colours[i % len(colours)]
        out[np.hypot(dx, dz) < 0.36] = [255, 255, 255]
    speck = hsh(np.floor(x * 2), np.floor(z * 2), np.zeros_like(x), 3)
    out[(speck > 0.965) & (out.sum(1) < 250)] = [196, 214, 255]
    return out


# The Ball is voxels, but it should read as round. The game lights an item display's faces by the way they look: tops at full strength,
# north and south at 0.74, east and west at 0.5, undersides at 0.4. So the Ball's paint is worked out as the colour to be SEEN on a smooth
# sphere, and each face is painted brighter by what the game will take from it: a step's tread and riser then come out the same.
# These ramps run shadow to light and are blended without steps; they stay near 0.74 of full so that a south face can show them.
SEEN = {'red': rgb('300416', '5c0c22', '8a1628', 'ac2830', 'c23e3a', 'ce584a'),
        'white': rgb('585b80', '8287a6', 'a7acc0', 'bfc2ce', 'c9cad1', 'cececf'),
        'black': rgb('030408', '080911', '0f111c', '181b29', '242a3d', '373f58'),
        'orb': rgb('06103a', '0e2462', '1a4294', '2a68ba', '4e94d4', '86c0ea')}
GLINT = {'red': (206, 158, 152), 'white': (206, 207, 210), 'black': (116, 128, 166), 'orb': (206, 228, 244)}
KEY_LIGHT = np.array([-0.08, 0.66, 0.75])
GLINT_AT = np.array([-0.36, 0.67, 0.65])
VIEW = np.array([0.0, 0.36, 0.93])
# how much of the paint a face shows, for a model facing north or south, one facing east or west, and one that turns
# the game's two lights on an entity, and which way a model may face: north or south ('front') or east or west ('side')
LAMPS = [np.array(v) / np.linalg.norm(v) for v in ((0.2, 1.0, -0.7), (-0.2, 1.0, 0.7))]
YAW = {'front': 0.0, 'side': 90.0}


def tipped(v, degrees):
    """Vectors (..., 3) turned about x, as a display's tilt turns them."""
    a = math.radians(degrees)
    out = np.array(v, float)
    out[..., 1], out[..., 2] = v[..., 1] * math.cos(a) - v[..., 2] * math.sin(a), v[..., 1] * math.sin(a) + v[..., 2] * math.cos(a)
    return out


def lit(face, facing, tilt=0.0):
    """How much of its paint a face shows. 'turning' is for a model that spins, whose sides are first one way and then the other."""
    if facing == 'turning':
        return {'up': 1.0, 'down': 0.4}.get(face, 0.62)
    axis, sign = NORMALS[face]
    n = np.zeros(3)
    n[axis] = sign
    n = tipped(n, tilt)
    a = math.radians(YAW[facing])
    n = np.array([n[0] * math.cos(a) + n[2] * math.sin(a), n[1], -n[0] * math.sin(a) + n[2] * math.cos(a)])
    return float(min(1.0, sum(max(0.0, n @ lamp) for lamp in LAMPS) * 0.6 + 0.4))


def unit_vector(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-6)


def smooth(a, b, v):
    s = np.clip((v - a) / (b - a), 0, 1)
    return s * s * (3 - 2 * s)


def blend(ramp, s):
    """The ramp's colour at s from 0 to 1, between its entries."""
    at = np.clip(s, 0, 1) * (len(ramp) - 1)
    i = np.minimum(at.astype(int), len(ramp) - 2)
    k = (at - i)[:, None]
    return ramp[i] * (1 - k) + ramp[i + 1] * k


def sphere(q, centre, material, rot=None, tilt=0.0, facing='turning'):
    """The colour a smooth glossy ball of this material shows at the points q: lit from the upper front, darker towards its edge."""
    n = unit_vector(q - np.array(centre, float))
    if rot:                                          # the cube's turn moves the normal with it
        a = math.radians(rot['angle'])
        i, j = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[rot['axis']]
        ni, nj = n[:, i].copy(), n[:, j].copy()
        n[:, i], n[:, j] = ni * math.cos(a) - nj * math.sin(a), ni * math.sin(a) + nj * math.cos(a)
    model = n
    if material == 'orb':                            # the globe spins: shaded from above only, so no dark side comes round
        return blend(SEEN[material], 0.6 + 0.4 * n[:, 1])
    if tilt: n = tipped(n, tilt)
    d = n @ unit_vector(KEY_LIGHT)
    out = blend(SEEN[material], (d + 0.7) / 1.7 if material == 'white' else (d + 0.25) / 1.25)     # white stays bright lower down
    edge = 1 - np.clip(n @ unit_vector(VIEW), 0, 1)
    out *= (1 - (0.16 if material == 'white' else 0.24) * edge ** 2.2)[:, None]
    out *= (1 - (0.2 if material == 'black' else 0.28) * np.abs(n[:, 0]) ** 1.5)[:, None]     # the flanks fall away
    bounce = smooth(0.15, 0.95, -n[:, 1]) * smooth(-0.2, 0.6, edge)      # the light thrown back up from the grass
    out += bounce[:, None] * np.array([0.0, 24.0, 14.0]) * (material == 'white')
    h = n @ unit_vector(GLINT_AT)
    spot = smooth(0.89, 0.995, h) ** 1.4
    out = out + (np.array(GLINT[material], float) - out) * spot[:, None]
    if facing != 'turning':                          # never ask more of a side than the game will let it show
        turned = np.degrees(np.arctan2(np.abs(model[:, 0]), np.abs(model[:, 2])))
        most = 255 * (lit('south', facing, tilt) + (lit('east', facing, tilt) - lit('south', facing, tilt)) * smooth(24.0, 45.0, turned))
        level = smooth(0.25, 0.6, np.hypot(model[:, 0], model[:, 2]))    # near the poles the tops do the showing
        out = np.minimum(out, (255 + (most - 255) * level)[:, None])
    return out


def turned_points(q, rot):
    """Where the points of a turned box really are."""
    if not rot: return q
    a = math.radians(rot['angle'])
    i, j = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[rot['axis']]
    d = q - np.array(rot['origin'], float)
    out = d.copy()
    out[:, i], out[:, j] = d[:, i] * math.cos(a) - d[:, j] * math.sin(a), d[:, i] * math.sin(a) + d[:, j] * math.cos(a)
    return out + np.array(rot['origin'], float)


def paint(c, q, f, face, frame=0, facing='front'):
    """c the cube where it stands in its scene, q the texel centres there before the cube's turn, f their place in the cube from 0 to 1.
    Returns colour (n, 3) and alpha (n)."""
    n = len(q)
    meta = c['meta']
    name = c['name']
    mat = name.split('_')[0]
    x, y, z = q[:, 0], q[:, 1], q[:, 2]
    grain = hsh(np.floor(x * 2), np.floor(y * 2), np.floor(z * 2), 1)
    size = np.array(c['to']) - np.array(c['from'])
    u_ax, v_ax = {'north': (0, 1), 'south': (0, 1), 'east': (2, 1), 'west': (2, 1), 'up': (0, 2), 'down': (0, 2)}[face]
    tu, tv = f[:, u_ax] * size[u_ax], f[:, v_ax] * size[v_ax]
    side = face not in ('up', 'down')
    top = (size[v_ax] - tv < 0.5) if side else np.zeros(n, bool)
    bot = (tv < 0.5) if side else np.zeros(n, bool)
    edge = (tu < 0.5) | (size[u_ax] - tu < 0.5)
    on = np.full(n, 255.0)

    if mat in ('red', 'lidblack', 'black', 'white'):
        material = 'black' if mat == 'lidblack' else mat
        if c.get('boss'):                             # shaded as the Ball round it, with its own edge lit from the upper left
            at = turned_points(q, c['rot'])
            ring_r = {ring_name: r for ring_name, r, _ in BOSS}[name.rsplit('_', 1)[0]]
            u, v = (at[:, 0] - 8) / ring_r, (at[:, 1] - BOSS_Y) / ring_r
            toward = -0.55 * u + 0.83 * v                  # how far a point leans to the light, at the upper left
            edge = smooth(0.55, 1.0, np.hypot(u, v))
            out = sphere(at, meta['ball'], material, facing=facing)
            if material == 'white':                        # a dome: a front face cannot show brighter, so it is the far side that dims
                shade_ = np.clip(0.5 - 0.6 * toward, 0, 1) * 0.3 + edge * np.clip(-toward, 0, 1) * 0.12
                out = out * (1 - shade_[:, None] * np.array([1.12, 1.0, 0.72]))
            else:                                          # a black ring: its upper left rim catches the sky
                out = out + (edge * np.clip(toward, 0, 1))[:, None] * np.array([30.0, 36.0, 54.0])
            if face != 'south': out = out * 0.82
            return out, on
        if name.startswith(('black_btn', 'black_keyring', 'white_btn', 'white_keybtn')):      # a low dome, lit at its upper left
            middle = (meta['ball'][0], 16.6) if 'key' not in name else (meta['ball'][0], meta['ball'][1])
            radius = {'black_btnring': 2.75, 'white_btn': 1.85, 'black_btncore': 1.2, 'white_btncap': 0.85,
                      'black_keyring': 1.5, 'white_keybtn': 0.95}[name.rsplit('_', 1)[0]]
            u, v = (x - middle[0]) / radius, (y - middle[1]) / radius
            high = 1 - smooth(0.1, 1.5, np.hypot(u + 0.35, v - 0.4))
            return blend(SEEN[material], (0.5 if mat == 'white' else 0.3) + high * 0.55 - (u * u + v * v) * 0.12), on
        centre = meta['lid'] if name.startswith(('red_top', 'lidblack')) else meta['ball']
        out = sphere(q, centre, material, c['rot'], c.get('tilt', 0.0), facing)
        seam = 0.0
        if name.startswith('white_low'): seam = smooth(14.6, 16.0, y) * 0.24 + (1 - smooth(10.0, 11.6, y)) * 0.24   # under the band, in the collar
        if name.startswith('red_top'): seam = (1 - smooth(centre[1] + 1.2, centre[1] + 2.6, y)) * 0.3
        if name.startswith(('white_low', 'black_seam')):
            x, z = q[:, 0], q[:, 2]                            # the button's shadow on the Ball, falling to the lower right
            cast = 1 - smooth(BOSS[0][1] - 0.1, BOSS[0][1] + 1.0, np.hypot(x - 8.35, y - (BOSS_Y - 0.45)))
            seam = seam + cast * (z > 12) * (0.26 if name.startswith('white_low') else 0.4)
        return out * (1 - np.reshape(seam, (-1, 1))), on
    if mat == 'gold':
        return pick(GOLD, 2.8 + (grain > 0.8) * 1.0 + top * 1.0 - bot * 1.0), on
    if mat == 'chart':
        out = chart(x - 8, z - 8)
        out[np.hypot(x - 8, z - 8) > 6.0] = CYAN[2]
        return out, on
    if mat == 'night':
        out = pick(NIGHT, 1.2 + vnoise(x / 2.0, z / 2.0, 8) * 2.0)
        out[hsh(np.floor(x * 2), np.floor(z * 2), np.zeros(n), 13) > 0.95] = [210, 232, 255]
        out[np.abs(np.hypot(x - 8, z - meta['lid'][2]) - 6.2) < 0.4] = CYAN[2]
        return out, on
    if mat == 'orb':
        out = sphere(q, meta['orbc'], 'orb')
        land = vnoise((x + z * 0.6) / 1.5, (y - z * 0.4) / 1.5, 17) > 0.68
        out[land] = out[land] * 0.62 + np.array([50, 180, 140]) * 0.38
        out[grain > 0.975] = [225, 240, 255]
        return out, on
    if mat == 'spark':
        d = np.hypot(f[:, u_ax] - 0.5, f[:, v_ax] - 0.5)
        return np.where((d < 0.3)[:, None], np.array([255, 255, 255.0]), GOLD[4] if name.startswith('spark_gold') else CYAN[3]), on
    if mat == 'moss':
        patch = vnoise(x / 1.3, z / 1.3 + y / 2.0, 67)
        return pick(GRASS, 2.4 + (patch - 0.5) * 2.6 + (grain > 0.82) * 1.1 - (grain < 0.12) * 0.9), on
    if mat == 'turf':
        patch = vnoise(x / 2.6, z / 2.6, 23)
        if face == 'up':
            i = 2.6 + (patch - 0.5) * 2.4 + (grain > 0.82) * 1.2 - (grain < 0.14) * 0.9
            if name.startswith('turf_cap'):
                i -= np.clip((9.0 - np.hypot(x - 8, z - 8)) / 3.0, 0, 1) * 1.8          # the Ball's shade on the grass
            return pick(GRASS, i), on
        lip = (c['to'][1] - y) < 0.45 + hsh(np.floor(x * 2), np.floor(z * 2), np.zeros(n), 4) * 1.1
        out = pick(DIRT, 2.4 + (grain - 0.5) * 2.2 - bot)
        out[lip] = pick(GRASS, 3.2 + (grain[lip] - 0.5) * 2)
        return out, on
    if mat == 'earth':
        out = pick(DIRT, 2.2 + (vnoise((x + z) / 1.8, y * 1.4, 29) - 0.5) * 2.6 + (grain > 0.9) * 0.8 + (y - 7.0) * 0.45)
        out[(grain > 0.965) & side] = ROCK[4]
        return out, on
    if mat == 'collar':
        i = 3.0 + top * 1.2 - bot * 1.0 - (np.mod(np.arctan2(z - 8, x - 8), math.pi / 4) < 0.12) * 1.5 + (face == 'up') * 0.6
        return pick(ROCK, i), on
    if mat == 'rock':
        depth = np.clip((y - 1.0) / 6.0, 0, 1) if name.startswith(('rock_under', 'rock_tooth')) else 0.7
        strata = np.mod(y + vnoise((x + z) / 3, y / 3, 31) * 1.6, 1.8) < 0.45
        i = 1.0 + depth * 2.2 + top * 0.9 - strata * 0.8 + (grain > 0.86) * 0.9 - (grain < 0.1) * 0.7
        return pick(ROCK, i + (face == 'up') * 1.0 - (face == 'down') * 0.8), on
    if mat == 'paving':
        return pick(STONE, 3.0 + (vnoise(x / 1.4, z / 1.4, 33) - 0.5) * 2.0 + (face == 'up') * 0.6 - edge * 0.9 - bot), on
    if mat in ('voussoir', 'rune'):
        deg, r0, r1 = c['arc']
        k = int(((deg + 45) % 360) // 90)            # painted in the stone's own frame, before its turn, so courses follow the arc
        radial = [y - G[1], x - G[0], G[1] - y, G[0] - x][k]
        along = [x - G[0], y - G[1], x - G[0], y - G[1]][k]
        if mat == 'rune':                            # the glyph cut into each stone's face panel, lit in the type's colour
            du, dv = along, radial - 13.2
            d1 = np.abs(du) + np.abs(dv)
            shapes = (d1 < 1.1,                                                                             # diamond
                      (np.hypot(du, dv) < 1.15) & (np.hypot(du - 0.55, dv + 0.3) > 0.85),                    # crescent
                      ((np.abs(du) < 0.28) & (np.abs(dv) < 1.2)) | ((np.abs(dv) < 0.28) & (np.abs(du) < 1.2)),  # star
                      np.abs(np.hypot(du, dv) - 0.85) < 0.3)                                                # ring
            mark = shapes[int(deg // 45) % 4]
            dots = (np.abs(dv) < 0.27) & (np.abs(np.abs(du) - 2.1) < 0.27)
            return pick(GREY, 4.0 - (mark & (d1 < 0.45)) * 1.4), np.where(mark | dots, 255.0, 0.0)
        tt = (radial - r0) / (r1 - r0)
        i = 2.6 + (vnoise(along / 1.6 + deg, radial / 1.6, 37) - 0.5) * 1.8 + (grain > 0.88) * 0.8 - (grain < 0.08) * 0.8
        if face == 'south':
            half = (size[0] if k in (0, 2) else size[1]) / 2
            i += (tt > 0.82) * 1.3 - (tt < 0.14) * 1.1 - (np.abs(along) > half - 0.55) * 0.9 + ('boss' in name) * 0.5
        else:
            i += top * 0.9 - bot * 1.0 + (face == 'up') * 0.7
        chip = hsh(np.floor(along * 2), np.floor(radial * 2), np.full(n, int(deg)), 41) > 0.975
        crack = np.abs(along - (vnoise(radial * 0.9, along * 0 + deg, 73) - 0.5) * 3.0 - (1.8 if int(deg) % 2 else -1.6)) < 0.26
        i = np.where(chip | (crack & (tt < 0.55) & (face == 'south') & ('boss' not in name)), i - 1.5, i)
        return pick(STONE, i - 0.45), on
    if mat in ('tint', 'shard'):
        i = 2.4 + (f[:, v_ax] - 0.5) * 2.0 + ((tu - tv * 0.4) % 2.2 < 0.6) * 1.0 + (face == 'up') * 1.2 - (face in ('east', 'west')) * 0.7
        return pick(GREY, i), on
    if mat == 'gem':
        i = 2.2 + (f[:, v_ax] - 0.5) * 2.0 + ((tu - tv * 0.4) % 2.2 < 0.6) * 1.2 + (face == 'up') * 1.2 - (face in ('east', 'west')) * 0.7
        return pick(CYAN, i), on
    if mat == 'tuft':
        col = np.floor(tu * 2).astype(int)
        h = 0.35 + hsh(col, np.full(n, int(c['from'][0] * 7 + c['from'][2] * 13)), np.zeros(n), 43) * 0.65
        return pick(GRASS, 2.0 + f[:, 1] * 3.2), np.where((f[:, 1] < h) & (col % 3 != 1), 255.0, 0.0)
    if mat == 'flower':
        u, v = f[:, u_ax] - 0.5, f[:, 1]
        head = np.abs(u) + np.abs(v - 0.74) * 1.3 < 0.42
        out = np.where(head[:, None], {'gold': GOLD[4], 'pink': np.array([255, 130, 190.0]), 'white': WHITE[4]}[name.split('_')[1]], GRASS[3])
        out[head & (np.hypot(u, v - 0.74) < 0.16)] = GOLD[2]
        return out, np.where(head | ((np.abs(u) < 0.14) & (v < 0.7)), 255.0, 0.0)
    if mat == 'vine':
        wob = np.sin(f[:, 1] * 11 + c['from'][0]) * 0.18
        leaf = hsh(np.floor(x * 2), np.floor(y * 2), np.zeros(n), 47) > 0.55
        keep = (np.abs(f[:, 0] - 0.5 - wob) < 0.14) | (leaf & (np.abs(f[:, 0] - 0.5 - wob) < 0.42))
        return pick(GRASS, 1.6 + f[:, 1] * 2.0 + leaf * 1.2), np.where(keep, 255.0, 0.0)
    if mat == 'foam':
        d = np.hypot(f[:, 0] - 0.5, f[:, 2] - 0.5)
        fleck = hsh(np.floor(x * 2), np.floor(z * 2), np.full(n, frame // 3), 71) > 0.8
        return np.tile(CYAN[4], (n, 1)), np.where((np.abs(d - 0.34) < 0.09) | (fleck & (d < 0.45)), 170.0, 0.0)
    if mat == 'water':                               # streaks that fall: the frame slides the pattern down, and 18 frames come round again
        cell = np.floor((y + tu * 3) * 2 + frame).astype(int) % 18
        streak = hsh(np.floor(tu * 2), cell // 3, np.zeros(n), 51)
        out = pick(CYAN, 1.8 + streak * 2.8)
        out[y > 9.0] = CYAN[4]
        return out, np.where(streak > 0.24, np.clip(70 + y * 17, 60, 210), 40.0)
    if mat == 'beam':
        across = np.abs((x - 8) if size[0] > size[2] else (z - 8))
        h = (y - 17.35) / 6.65
        return np.tile(CYAN[3], (n, 1)), np.clip(1 - across / (4.9 - h * 2.6), 0, 1) ** 0.6 * (1 - h * 0.7) * 170
    if mat == 'vortex':                              # grey: the type colour is multiplied over it, and the display turns it
        qx, qy = x - G[0], y - G[1]
        r, th = np.hypot(qx, qy) / 11.4, np.arctan2(qy, qx)
        arm = np.cos(3 * th - 8 * r) * 0.5 + 0.5
        fine = np.cos(7 * th - 17 * r + 1.3) * 0.5 + 0.5
        rim = np.clip((r - 0.28) / 0.72, 0, 1)
        out = pick(SWIRL, 0.6 + rim * 1.0 + arm ** 2 * rim * 3.2 + fine * rim * 0.8 + (r > 0.93) * 1.4)
        out[(hsh(np.floor(x * 2), np.floor(y * 2), np.zeros(n), 57) > 0.965) & (r > 0.45)] = [255, 255, 255]
        return out, np.where(r <= 1.0, 250.0, 0.0)
    if mat == 'window':                              # deep space over the swirl's middle, and the isle waiting on the far side
        qx, qy = x - G[0], y - G[1]
        r = np.hypot(qx, qy) / 11.4
        out = pick(NIGHT, 1.0 + vnoise(x / 2.4, y / 2.4, 53) * 1.8 + r * 1.4)
        alpha = np.clip((0.62 - r) / 0.22, 0, 1) * 255
        specks = (hsh(np.floor(x * 2), np.floor(y * 2), np.zeros(n), 57) > 0.965) & (r < 0.6)
        out[specks] = [255, 255, 255]
        alpha[specks] = 255
        ix, iy = qx, qy + 0.4
        jag = hsh(np.floor(ix * 2), np.zeros(n), np.zeros(n), 61)
        under = (iy < 0) & (np.abs(ix) < 4.0 + iy * 1.15 + jag * 0.7) & (iy > -3.6)
        cap = (np.abs(ix) < 4.4) & (iy >= 0) & (iy < 1.0)
        trunk = (np.abs(ix - 1.4) < 0.35) & (iy >= 1.0) & (iy < 2.6)
        crown = np.hypot(ix - 1.4, (iy - 3.3) * 1.15) < 1.6
        bush = np.hypot(ix + 2.2, iy - 1.1) < 0.9
        fall = (np.abs(ix + 3.2) < 0.3) & (iy < 0.4) & (iy > -3.4)
        cloud = (((np.abs(qy - 3.4) < 0.4) & (np.abs(qx + 3.4) < 1.6)) | ((np.abs(qy - 3.9) < 0.3) & (np.abs(qx + 3.2) < 0.8))
                 | ((np.abs(qy + 3.6) < 0.35) & (np.abs(qx - 3.6) < 1.3)))
        out[cloud] = [150, 170, 230]
        out[under] = ROCK[2]
        out[under & (iy > -1.0)] = DIRT[3]
        out[under & (ix > 0.6 + iy * 0.4)] *= 0.72
        out[fall] = CYAN[3]
        out[cap] = GRASS[3]
        out[cap & (iy > 0.55)] = GRASS[4]
        out[trunk] = DIRT[3]
        out[crown] = GRASS[2]
        out[crown & (ix < 1.2) & (iy > 3.4)] = GRASS[4]
        out[bush] = GRASS[3]
        alpha[cloud | under | fall | cap | trunk | crown | bush] = 255
        return out, alpha
    raise ValueError(f'no paint for {name}')


# ---------------------------------------------------------------- the pictures ------------------------------------------------------------

# the way a face's texture runs over it, as Minecraft lays it: (axis, +1 from the low corner or -1 from the high one) for u then v
UV_AXES = {'north': ((0, -1), (1, -1)), 'south': ((0, 1), (1, -1)), 'west': ((2, 1), (1, -1)), 'east': ((2, -1), (1, -1)),
           'up': ((0, 1), (2, 1)), 'down': ((0, 1), (2, -1))}
ROUND = ('red', 'white', 'black', 'lidblack', 'orb')      # painted in the colours to be seen, then undone for each face's light


def face_size(c, face):
    (ui, _), (vi, _) = UV_AXES[face]
    return tuple(max(1, int(round((c['to'][i] - c['from'][i]) * DENSITY))) for i in (ui, vi))


def layout(parts):
    """Gives every face its own rectangle on its picture (shelf packed, a pixel of gutter). Returns {sheet: size} and fills c['uv'][face]."""
    sizes = {}
    for sheet in sorted(set(SHEET.values())):
        faces = [(face_size(c, face), c, face) for name, part in parts.items() if SHEET[name] == sheet for c in part for face in c['faces']]
        faces.sort(key=lambda t: (-t[0][1], -t[0][0]))
        size = 64
        while True:
            x = y = shelf = 0
            places = []
            for (w, h), c, face in faces:
                if x + w + 2 > size: x, y, shelf = 0, y + shelf, 0
                places.append((c, face, [x + 1, y + 1, x + 1 + w, y + 1 + h]))
                x, shelf = x + w + 2, max(shelf, h + 2)
            if y + shelf <= size and all(w + 2 <= size for (w, _), _, _ in faces): break
            size *= 2
        for c, face, uv in places:
            c.setdefault('uv', {})[face] = uv
        sizes[sheet] = size
    return sizes


def texels(c, face):
    """The texel centres of a face, in the cube's own coordinates in its scene (before its turn), and their fraction in the cube."""
    scene = c.get('scene', c)
    w, h = face_size(c, face)
    (ui, us), (vi, vs) = UV_AXES[face]
    lo, hi = np.array(scene['from']), np.array(scene['to'])
    s, t = np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)
    pts = np.zeros((h, w, 3))
    axis, sign = NORMALS[face]
    pts[..., axis] = hi[axis] if sign > 0 else lo[axis]
    pts[..., ui] = lo[ui] + s * (hi[ui] - lo[ui]) if us > 0 else hi[ui] - s * (hi[ui] - lo[ui])
    pts[..., vi] = lo[vi] + t * (hi[vi] - lo[vi]) if vs > 0 else hi[vi] - t * (hi[vi] - lo[vi])
    q = pts.reshape(-1, 3)
    return q, np.clip((q - lo) / np.maximum(hi - lo, 1e-6), 0, 1), w, h


def picture(parts, sheet, size, frame=0, facing='front'):
    """One sheet (or one frame of an animated one) as an RGBA array, for a model facing north or south ('front') or east or west ('side')."""
    img = np.zeros((size, size, 4), np.uint8)
    for name, part in parts.items():
        if SHEET[name] != sheet: continue
        for c in part:
            for face in c['faces']:
                q, f, w, h = texels(c, face)
                scene = dict(c.get('scene', c), meta=c['meta'])
                col, alpha = paint(scene, q, f, face, frame, facing)
                mat = c['name'].split('_')[0]
                if mat in ROUND:                     # a side-facing model has a dimmer front, so its whole Ball is taken down to match
                    tilt = c.get('tilt', 0.0)
                    if mat != 'orb':                 # a model whose front the game dims is taken down as a whole, to keep its shape
                        col = col * min(1.0, lit('south', facing, tilt) / 0.74)
                    col = col / lit(face, 'turning' if mat == 'orb' else facing, tilt)
                block = np.concatenate([col, alpha[:, None]], 1).reshape(h, w, 4)
                block = np.clip(block + 0.5, 0, 255).astype(np.uint8)
                x0, y0, x1, y1 = c['uv'][face]
                img[y0 - 1:y1 + 1, x0 - 1:x1 + 1] = np.pad(block, ((1, 1), (1, 1), (0, 0)), 'edge')      # the gutter repeats the edge
    return img


ANIMATED = {'atlas_water': (18, 2)}          # sheet: (frames, ticks a frame)
