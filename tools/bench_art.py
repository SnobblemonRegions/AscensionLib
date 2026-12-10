"""The Research Bench's 3D model (docs/FIELD-RESEARCH.md): a field-lab containment pod, modelled in Blockbench.

The model's source is the Blockbench project art/blockbench/research_bench.bbmodel (85 cubes in named groups: base, console, deck, emitter,
capsule, cap, pipe, gauge, lamp_cage). To change it: open the .bbmodel in Blockbench, edit, save it, then File > Export > Export Block/Item
Model over art/blockbench/research_bench.json (Java format 1.9 - 1.21.5), and run tools/build_resourcepack.py, which copies that export into
the pack. Its five small textures are drawn here, in pure Python and deterministic like tools/pixel_art.py and tools/desk_art.py, so the pack
check in CI can rebuild them; the copper is vanilla's cut copper.

The placed Bench draws the model with one item display (research/BenchDisplays, when Polymer's resource pack is installed); the studied
Pokemon turns inside the capsule and the status lamp sits in its cage, both separate displays placed to fit the model (LAMP and POKEMON below
are the numbers BenchDisplays uses). The model's front is south (+z): the Bench turns the display to face the player who placed it.
usage (preview): python -I tools/bench_art.py <out dir>     writes the textures and the model for tools/desk_preview.html?model=research_bench.json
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
    """The housing's steel. Rows 6-9 are the band the housing's sides show (it is 4 texels tall): a lit seam, two short vent slits with rivets
    beside them, a shadowed seam. The rest is brushed plate for anything taller."""
    light, mid, dark = rgb('#aab3bf'), rgb('#9aa4b1'), rgb('#8b95a2')
    grid = noise_fill(4101, light, mid, dark, 0.18, 0.88)
    edge, high, slot, lip = rgb('#5d6572'), rgb('#c3cbd5'), rgb('#2b3038'), rgb('#6e7784')
    for x in range(16):
        grid[6][x] = high                                    # the lit seam under the copper band
        grid[9][x] = edge                                    # the shadowed seam above the plinth
    for x0, x1 in ((3, 7), (9, 13)):                         # two vent slits: dark, with a lip under them
        for x in range(x0, x1):
            grid[7][x] = slot
            grid[8][x] = lip
    for x in (1, 14):                                        # rivets: a bright head, a shadow under it
        grid[7][x] = rgb('#dfe5ec')
        grid[8][x] = edge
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


# ---- the model: Blockbench's export --------------------------------------------------------------------------------------------------

EXPORT = _here.parent / 'art' / 'blockbench' / f'{NAME}.json'


def model(ns='ascensionlib'):
    """The Blockbench export, as the pack's item model. Its textures already name the ascensionlib:block/research_bench_* files."""
    data = json.loads(EXPORT.read_text(encoding='utf-8'))
    assert all(t.startswith((f'{ns}:block/{NAME}_', 'block/', 'minecraft:block/')) for t in data['textures'].values()), data['textures']
    return data


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in textures().items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    (out / f'{NAME}.json').write_text(json.dumps(model(), indent=1), encoding='utf-8')
    print('wrote', NAME, len(model()['elements']), 'elements')
