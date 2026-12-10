"""The Research Bench (docs/FIELD-RESEARCH.md) as a 3D model for the resource pack: a field-lab containment pod. A dark steel plinth and a riveted
steel housing with vent slots; a front console with a green readout, three buttons and a label plate; a copper deck band (the recipe's copper);
the tumblestone emitter glowing amber under the capsule (the recipe's core); an octagonal glass capsule in copper rings with two steel rails;
a stepped steel cap with a copper dome; a copper pipe from the cap down the back; a pressure gauge on a post at the front left; and the status
lamp's housing at the front right.

The placed Bench draws it with one item display (research/BenchDisplays, when Polymer's resource pack is installed); the studied Pokemon turns
inside the capsule and the status lamp sits in its housing, both separate displays placed to fit this model (LAMP and POKEMON below are
the numbers BenchDisplays uses). The item shows the same model in hand and in inventories. 16 texels per block, like vanilla; the copper is
vanilla's cut copper, so the Bench sits naturally beside placed blocks. Pure Python and deterministic, like tools/pixel_art.py and
tools/desk_art.py, whose helpers it shares.

The model's front is south (+z): the Bench turns the display to face the player who placed it.
usage (preview): python -I tools/bench_art.py <out dir>     writes the model and textures for tools/desk_preview.html?model=research_bench.json
"""
import importlib.util
import json
import math
import pathlib
import random
import sys

_here = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location('pixel_art', _here / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

NAME = 'research_bench'
COPPER = 'minecraft:block/cut_copper'

# where BenchDisplays puts the separate parts, in texels from the block's floor corner (keep in step with BenchDisplays.MODELLED_*)
LAMP = (12.75, 6.75, 12.75, 1.75)          # x, y, z of the lamp cube's low corner and its size
POKEMON_Y, POKEMON_SCALE = 10.4, 0.40      # the turning Pokemon's centre height (texels) and its display scale (blocks)


def rgb(h):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (c[3] if len(c) > 3 else 255,)


# ---- the palette: 4x4 swatches lit from the top, sampled by every small solid part ------------------------------------------------------

SWATCHES = ['#9aa4b1', '#4a5260', '#c9a24a', '#1c1f26',      # steel, dark steel, brass, black
            '#d8392b', '#f2eee6', '#ffb347', '#e0ae3c',      # red button, white, amber glow (tumblestone), amber button
            '#3fbf6a', '#ece3c8', '#b0482e', '#7fd8e8',      # green button, label cream, gauge needle red, cyan glow
            '#c9704a', '#9c4f33']                            # copper, dark copper (small copper parts: cut copper's grout reads as brick there)
S = {name: i for i, name in enumerate(['steel', 'dark', 'brass', 'black', 'red', 'white', 'glow', 'amber',
                                       'green', 'cream', 'needle', 'cyan', 'copper', 'copper_d'])}
FLAT = {'glow', 'cyan', 'black'}                             # light (or matte rubber), not a lit surface


def palette():
    grid = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    for name, i in S.items():
        base = rgb(SWATCHES[i])
        x0, y0 = (i % 4) * 4, (i // 4) * 4
        for y in range(4):
            for x in range(4):
                f = 1.0 if name in FLAT else 1.12 if y == 0 else 0.86 if y == 3 else 1.0
                grid[y0 + y][x0 + x] = shade(base, f)
        if name not in FLAT:
            grid[y0][x0] = shade(base, 1.25)                  # one specular texel
    return grid


def swatch(name):
    i = S[name]
    x0, y0 = (i % 4) * 4, (i // 4) * 4
    return [x0 + 0.5, y0 + 0.5, x0 + 3.5, y0 + 3.5]


# ---- the textures ---------------------------------------------------------------------------------------------------------------------

def noise_fill(seed, light, mid, dark, lo=0.2, hi=0.85):
    rnd = random.Random(seed)
    grid = [[mid] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            r = rnd.random()
            grid[y][x] = light if r < lo else dark if r > hi else mid
    return grid


def panel():
    """The housing's steel: brushed plate, a seam frame, rivets in the corners and two vent slots on the lower half."""
    light, mid, dark = rgb('#aab3bf'), rgb('#9aa4b1'), rgb('#8b95a2')
    grid = noise_fill(4101, light, mid, dark, 0.18, 0.88)
    edge, high = rgb('#5d6572'), rgb('#c3cbd5')
    for i in range(16):
        grid[0][i] = high                                    # lit top edge
        grid[15][i] = edge
        grid[i][0] = shade(mid, 1.06)
        grid[i][15] = edge
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):          # rivets: a bright head with a shadow under it
        grid[y][x] = rgb('#dfe5ec')
        grid[y + 1][x] = edge
    for y0 in (8, 11):                                       # vent slots: dark louvres with a lit lip
        for x in range(4, 12):
            grid[y0][x] = rgb('#2b3038')
            grid[y0 + 1][x] = rgb('#3a414c')
            grid[y0 - 1][x] = high
    return grid


def dark():
    """The plinth's and deck's dark steel: a fine diamond tread."""
    grid = noise_fill(4102, rgb('#4f5866'), rgb('#434b57'), rgb('#3a414c'), 0.15, 0.9)
    for y in range(16):
        for x in range(16):
            if (x + y) % 4 == 0 and y % 4 == 1:
                grid[y][x] = rgb('#5d6775')
    for i in range(16):
        grid[0][i] = rgb('#5d6775')
    return grid


def screen():
    """Top 16x6: the console readout (green phosphor: a scan line, bars, a ball glyph). Bottom 16x10: the gauge's face."""
    grid = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    bg, dim, lit, hot = rgb('#0f2a1c'), rgb('#1d4a31'), rgb('#59e08a'), rgb('#c8ffd8')
    for y in range(6):
        for x in range(16):
            grid[y][x] = dim if y % 2 else bg                # scan lines
    for x, h in zip(range(8, 15), (2, 4, 3, 5, 3, 4, 2)):     # the study's progress bars
        for y in range(5 - h, 5):
            grid[y][x] = lit
    for x, y in ((2, 1), (3, 1), (4, 1), (1, 2), (5, 2), (1, 3), (5, 3), (2, 4), (3, 4), (4, 4)):
        grid[y][x] = lit                                     # a ball glyph
    for x in range(1, 6):
        grid[2][x] = hot if x in (1, 5) else grid[2][x]
    grid[3][3] = hot
    for x in range(16):
        grid[0][x] = shade(grid[0][x], 1.25)                 # glare along the top
    # the gauge face: cream dial, tick marks, a red needle, a brass rim
    cream, ink, rim, needle = rgb('#f2ead2'), rgb('#3a3226'), rgb('#c9a24a'), rgb('#c8352e')
    for y in range(6, 16):
        for x in range(16):
            dx, dy = x - 7.5, y - 10.5
            d = math.hypot(dx * 10 / 16, dy)
            grid[y][x] = cream if d < 3.6 else rim if d < 4.9 else (0, 0, 0, 0)
    for x, y in ((3, 10), (5, 8), (7, 7), (10, 8), (12, 10)):
        grid[y][x] = ink
    for x, y in ((8, 10), (9, 9), (10, 8)):
        grid[y][x] = needle
    grid[10][7] = ink
    return grid


def glass():
    """The capsule's glass: a faint cyan tint, a bright streak and a softer one, a frosted rim at the top and bottom."""
    grid = [[(214, 240, 248, 54)] * 16 for _ in range(16)]
    for y in range(16):
        for x in (3, 4):
            grid[y][x] = (240, 252, 255, 150 if x == 3 else 104)
        grid[y][11] = (240, 252, 255, 70)
    for x in range(16):
        grid[0][x] = grid[15][x] = (200, 232, 242, 120)
    return grid


def textures():
    return {f'{NAME}_panel': panel(), f'{NAME}_dark': dark(), f'{NAME}_screen': screen(), f'{NAME}_glass': glass(),
            f'{NAME}_palette': palette()}


# ---- the model -----------------------------------------------------------------------------------------------------------------------

FACES = {'n': 'north', 's': 'south', 'e': 'east', 'w': 'west', 'u': 'up', 'd': 'down'}


def mapped(frm, to, tex, faces='nsewud', rot=None):
    """A part whose faces take UVs from its own size and place, as vanilla blocks map them, so a texture runs on across parts."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    uv = {'n': [16 - x2, 16 - y2, 16 - x1, 16 - y1], 's': [x1, 16 - y2, x2, 16 - y1], 'e': [16 - z2, 16 - y2, 16 - z1, 16 - y1],
          'w': [z1, 16 - y2, z2, 16 - y1], 'u': [x1, z1, x2, z2], 'd': [x1, 16 - z2, x2, 16 - z1]}

    def fit(a, b):                                           # keep the window inside the texture, never squashed or flipped
        if b - a > 16:
            return 0, 16
        if a < 0:
            a, b = a + 16, b + 16
        if b > 16:
            a, b = a - (b - 16), 16
        return a, b
    out = {'from': list(frm), 'to': list(to), 'faces': {}}
    for f in faces:
        u0, v0, u1, v1 = uv[f]
        u0, u1 = fit(u0, u1)
        v0, v1 = fit(v0, v1)
        out['faces'][FACES[f]] = {'texture': '#' + tex, 'uv': [u0, v0, u1, v1]}
    if rot:
        out['rotation'] = rot
    return out


def pal(frm, to, name, faces='nsewud', rot=None, **per_face):
    out = {'from': list(frm), 'to': list(to), 'faces': {FACES[f]: {'texture': '#palette', 'uv': swatch(name)} for f in faces}}
    for f, spec in per_face.items():
        out['faces'][FACES[f]] = spec
    if rot:
        out['rotation'] = rot
    return out


def turned(element, y):
    """The same part turned an eighth of a turn round the Bench's centre: with the unturned one, the eight sides of an octagon."""
    out = json.loads(json.dumps(element))
    out['rotation'] = {'origin': [8, y, 8], 'axis': 'y', 'angle': 45}
    return out


def disc(y0, y1, r, make):
    """A round slab drawn as three overlapping boxes (a pixel circle of radius r, centred on the block)."""
    k = 0.4 * r
    return [make([8 - r, y0, 8 - k], [8 + r, y1, 8 + k]), make([8 - 0.78 * r, y0, 8 - 0.78 * r], [8 + 0.78 * r, y1, 8 + 0.78 * r]),
            make([8 - k, y0, 8 - r], [8 + k, y1, 8 + r])]


APOTHEM = 5.0                                               # the capsule: distance from the centre to each glass side
SIDE = 2 * APOTHEM * math.tan(math.pi / 8)                   # the width of each side of the octagon
CAPSULE = (7.0, 14.0)                                        # the glass's floor and ceiling


def octagon_bars(y0, y1, depth, name):
    """A ring of eight bars round the capsule, `depth` deep, as a band of the palette colour."""
    half = SIDE / 2 + depth * math.tan(math.pi / 8) + 0.05
    a0, a1 = 8 - APOTHEM - depth / 2, 8 - APOTHEM + depth / 2
    north = pal([8 - half, y0, a0], [8 + half, y1, a1], name, faces='nsud')
    south = pal([8 - half, y0, 16 - a1], [8 + half, y1, 16 - a0], name, faces='nsud')
    west = pal([a0, y0, 8 - half], [a1, y1, 8 + half], name, faces='ewud')
    east = pal([16 - a1, y0, 8 - half], [16 - a0, y1, 8 + half], name, faces='ewud')
    mid = (y0 + y1) / 2
    return [north, south, west, east] + [turned(b, mid) for b in (north, south, west, east)]


def capsule_glass():
    y0, y1 = CAPSULE
    g = {'texture': '#glass', 'uv': [0, 0, 16, 16]}
    a, b = 8 - SIDE / 2, 8 + SIDE / 2
    lo, hi = 8 - APOTHEM, 8 + APOTHEM
    north = {'from': [a, y0, lo], 'to': [b, y1, lo], 'faces': {'north': g, 'south': g}}
    south = {'from': [a, y0, hi], 'to': [b, y1, hi], 'faces': {'north': g, 'south': g}}
    west = {'from': [lo, y0, a], 'to': [lo, y1, b], 'faces': {'east': g, 'west': g}}
    east = {'from': [hi, y0, a], 'to': [hi, y1, b], 'faces': {'east': g, 'west': g}}
    mid = (y0 + y1) / 2
    return [north, south, west, east] + [turned(p, mid) for p in (north, south, west, east)]


def elements():
    e = []
    # -- the plinth and the housing
    e.append(mapped([0.5, 0, 0.5], [15.5, 1, 15.5], 'dark'))
    e.append(mapped([1, 1, 1], [15, 5, 15], 'panel', faces='nsewd'))
    # -- the copper deck band and the dark deck plate on top of it
    e.append(mapped([0.75, 5, 0.75], [15.25, 6, 15.25], 'copper'))
    e.append(mapped([1.5, 6, 1.5], [14.5, 6.25, 14.5], 'dark', faces='nsewu'))
    # -- the front console: a bezel and its readout, three buttons, a cream label plate
    e.append(pal([2.5, 1.75, 15], [9.5, 4.75, 15.25], 'black', faces='seuwd'))
    e.append({'from': [2.75, 2, 15.25], 'to': [9.25, 4.5, 15.3], 'faces': {'south': {'texture': '#screen', 'uv': [0, 0, 16, 6]}}})
    for x, name in ((10.5, 'red'), (11.95, 'amber'), (13.4, 'green')):
        e.append(pal([x, 3.25, 15], [x + 1.1, 4.35, 15.45], name, faces='seuwd'))
    e.append(pal([10.5, 1.75, 15], [14.5, 2.6, 15.1], 'cream', faces='seuwd'))
    # -- the tumblestone emitter: a copper ring with the core glowing amber, a cyan scan ring round it
    e += disc(6.25, 6.75, 5.75, lambda a, b: pal(a, b, 'copper_d', faces='nsewu'))
    e += disc(6.75, 7.0, 3.6, lambda a, b: pal(a, b, 'glow', faces='nsewu'))
    e += disc(6.75, 6.85, 4.6, lambda a, b: pal(a, b, 'cyan', faces='u'))
    # -- the capsule: copper rings top and bottom, eight glass sides, two steel rails on the east and west sides
    e += octagon_bars(CAPSULE[0] - 0.25, CAPSULE[0] + 0.5, 0.8, 'brass')
    e += octagon_bars(CAPSULE[1] - 0.5, CAPSULE[1] + 0.25, 0.8, 'brass')
    e += capsule_glass()
    for x in (8 - APOTHEM - 0.45, 8 + APOTHEM - 0.35):
        e.append(pal([x, CAPSULE[0] + 0.5, 7.6], [x + 0.8, CAPSULE[1] - 0.5, 8.4], 'steel', faces='nsew'))
    # -- the cap: a stepped steel lid, a copper dome, a knob with a cyan tip
    e += disc(14.25, 15.25, 5.9, lambda a, b: pal(a, b, 'steel'))
    e += disc(15.25, 16.0, 3.4, lambda a, b: pal(a, b, 'copper', faces='nsewu'))
    e.append(pal([7.4, 16, 7.4], [8.6, 16.9, 8.6], 'dark', faces='nsew'))
    e.append(pal([7.25, 16.9, 7.25], [8.75, 17.4, 8.75], 'cyan', faces='nsewu'))
    # -- the copper pipe from the cap down the back into the deck, with a brass collar where it meets the cap
    e.append(pal([7.25, 6, 0.75], [8.75, 14.75, 2.25], 'copper', faces='nsewu'))
    e.append(pal([7.25, 13.25, 2.25], [8.75, 14.75, 3.0], 'copper', faces='ewud'))
    e.append(pal([7.0, 12.0, 0.5], [9.0, 12.75, 2.5], 'brass', faces='nsewud'))
    # -- the pressure gauge on its post at the front left, its dial facing the room
    e.append(pal([2.4, 6.25, 12.6], [3.1, 8.75, 13.3], 'steel', faces='nsew'))
    e.append(pal([1.25, 8.25, 12.4], [4.25, 11.25, 13.0], 'brass', faces='nsewud'))
    e.append({'from': [1.4, 8.4, 13.0], 'to': [4.1, 11.1, 13.05], 'faces': {'south': {'texture': '#screen', 'uv': [2.5, 6.5, 12.5, 14.5]}}})
    # -- the status lamp's housing at the front right (the lamp itself is a separate display that changes colour)
    lx, ly, lz, ls = LAMP
    e.append(pal([lx - 0.5, 6.25, lz - 0.5], [lx + ls + 0.5, ly, lz + ls + 0.5], 'dark', faces='nsewu'))
    for dx, dz in ((0, 0), (ls, 0), (0, ls), (ls, ls)):     # four little posts that cage the lamp
        e.append(pal([lx + dx - 0.25, ly, lz + dz - 0.25], [lx + dx + 0.25, ly + ls + 0.3, lz + dz + 0.25], 'steel', faces='nsew'))
    e.append(pal([lx - 0.25, ly + ls + 0.3, lz - 0.25], [lx + ls + 0.25, ly + ls + 0.6, lz + ls + 0.25], 'steel'))
    return e


def model(ns, preview_lamp=False):
    lamp = []
    if preview_lamp:                                         # the preview only: the lamp the Bench's own display draws, lit amber
        lx, ly, lz, ls = LAMP
        lamp = [pal([lx, ly, lz], [lx + ls, ly + ls, lz + ls], 'glow')]
    return {
        'credit': 'AscensionLib, tools/bench_art.py',
        'texture_size': [16, 16],
        'textures': {'particle': f'{ns}:block/{NAME}_panel', 'panel': f'{ns}:block/{NAME}_panel', 'dark': f'{ns}:block/{NAME}_dark',
                     'screen': f'{ns}:block/{NAME}_screen', 'glass': f'{ns}:block/{NAME}_glass', 'palette': f'{ns}:block/{NAME}_palette',
                     'copper': COPPER},
        'elements': elements() + lamp,
        # front and a side in inventories; the Bench's display uses mode "none", so these never move the placed Bench
        'display': {
            'gui': {'rotation': [30, 45, 0], 'translation': [0, -1.5, 0], 'scale': [0.55, 0.55, 0.55]},
            'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.25, 0.25, 0.25]},
            'fixed': {'rotation': [0, 180, 0], 'translation': [0, -1.5, 0], 'scale': [0.5, 0.5, 0.5]},
            'head': {'rotation': [0, 0, 0], 'translation': [0, 4, 0], 'scale': [0.6, 0.6, 0.6]},
            'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 1.5, 0], 'scale': [0.3, 0.3, 0.3]},
            'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 1.5, 0], 'scale': [0.3, 0.3, 0.3]},
            'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.32, 0.32, 0.32]},
            'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.32, 0.32, 0.32]},
        },
    }


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in textures().items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    (out / f'{NAME}.json').write_text(json.dumps(model('ascensionlib', preview_lamp=True), indent=1), encoding='utf-8')
    print('wrote', NAME, len(elements()), 'elements')
