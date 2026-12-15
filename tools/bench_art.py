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


def palette(colors=None):
    """The swatches; colors swaps some of them ({name: (r, g, b, a)}), which is how the state textures recolour the glows."""
    grid = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    for name, i in S.items():
        base = (colors or {}).get(name) or rgb(SWATCHES[i])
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


# ---- the states: animated textures the placed Bench swaps in ------------------------------------------------------------------------
# Java block models cannot move their parts, so the Bench animates the way vanilla does: animated textures (frames stacked in one PNG, timed by
# its .mcmeta). Each state is a child model of the Blockbench model that swaps the screen and the palette; BenchDisplays shows the state's model
# number (STATE_FIRST_MODEL + the lamp's ordinal). The palette's frames differ only in the glow swatches, so every other part stays still.

STATE_FIRST_MODEL = 8211                   # and ItemModelOverrides.BENCH_STATE_FIRST_MODEL; frozen once shipped
STATES = ('idle', 'studying', 'ready')     # BenchDisplays.Lamp: EMPTY, STUDYING, READY


def readout(bars, glyph, hot, scan=None, cursor=False, dim_screen=False, check=None):
    """The console's 16x6 readout: scan lines, a ball glyph at the left, progress bars at the right (heights 0-5), an optional bright sweep
    column and a standby cursor."""
    bg, dim = (rgb('#0a1810'), rgb('#11281b')) if dim_screen else (rgb('#0f2a1c'), rgb('#1d4a31'))
    rows = [[dim if y % 2 else bg for _ in range(16)] for y in range(6)]
    for x, h in zip(range(8, 15), bars):
        for y in range(5 - h, 5):
            rows[y][x] = rgb('#59e08a')
    for x, y in ((2, 1), (3, 1), (4, 1), (1, 2), (5, 2), (1, 3), (5, 3), (2, 4), (3, 4), (4, 4)):
        rows[y][x] = glyph
    if hot:
        rows[2][1] = rows[2][5] = rows[3][3] = hot
    if check:                                                # "done": a check mark where the bars were
        for x, y in ((8, 2), (9, 3), (10, 4), (11, 3), (12, 2), (13, 1), (14, 0)):
            rows[y][x] = check
    if cursor:
        rows[4][8] = rows[4][9] = rgb('#59e08a')
    if scan is not None:
        for y in range(6):
            rows[y][scan] = shade(rows[y][scan], 1.6) if rows[y][scan][1] > 120 else rgb('#2f7a4c')
    rows[0] = [shade(c, 1.25) for c in rows[0]]              # glare along the top
    return rows


def gauge(angle):
    """The gauge's face (rows 6-15 of the screen texture): cream dial, ticks, brass rim, the needle at angle degrees (0 = right, 180 = left)."""
    cream, ink, rim, needle = rgb('#f2ead2'), rgb('#3a3226'), rgb('#c9a24a'), rgb('#c8352e')
    rows = []
    for y in range(6, 16):
        row = []
        for x in range(16):
            d = math.hypot((x - 7.5) * 10 / 16, y - 10.5)
            row.append(cream if d < 3.6 else rim if d < 4.9 else (0, 0, 0, 0))
        rows.append(row)
    for x, y in ((3, 10), (5, 8), (7, 7), (10, 8), (12, 10)):
        rows[y - 6][x] = ink
    a = math.radians(angle)
    for step in range(4, 30):                                # dense samples, so a slanted needle stays one unbroken line
        r = step / 10
        x, y = math.floor(7.5 + r * math.cos(a) * 16 / 10), math.floor(10.5 - r * math.sin(a))
        rows[y - 6][x] = needle
    rows[10 - 6][7] = ink                                    # the pivot
    return rows


def animated():
    """{texture name: (frames, mcmeta or None)} for the three states. Each frame is a 16x16 grid."""
    rnd = random.Random(8211)
    lit, glyph_lit, glyph_dim, hot = rgb('#59e08a'), rgb('#59e08a'), rgb('#2d6b45'), rgb('#c8ffd8')
    idle = [readout((0,) * 7, glyph_dim, None, cursor=blink, dim_screen=True) + gauge(165) for blink in (True, False)]
    studying = []
    for f in range(16):
        bars = tuple(max(1, min(5, h + rnd.choice((-1, 0, 0, 1)))) for h in (2, 4, 3, 5, 3, 4, 2))
        studying.append(readout(bars, glyph_lit, hot, scan=f) + gauge(95 + 50 * math.sin(2 * math.pi * f / 16) + rnd.uniform(-4, 4)))
    ready = [readout((0,) * 7, hot if f == 0 else glyph_lit, hot if f == 0 else None, check=hot if f == 0 else lit) + gauge(28) for f in (0, 1)]

    def glows(glow, gf, cyan, cf):
        return palette({'glow': shade(rgb(glow), gf), 'cyan': shade(rgb(cyan), cf)})
    pulse = [0.5 + 0.5 * math.sin(2 * math.pi * f / 8) for f in range(8)]
    meta = lambda t, smooth: {'animation': {'frametime': t, 'interpolate': smooth}}
    return {
        f'{NAME}_screen_idle': (idle, meta(16, False)),
        f'{NAME}_screen_studying': (studying, meta(2, False)),
        f'{NAME}_screen_ready': (ready, meta(10, True)),
        f'{NAME}_palette_idle': ([glows('#ffb347', 0.45, '#7fd8e8', 0.5)], None),
        f'{NAME}_palette_studying': ([glows('#ffb347', 0.8 + 0.4 * p, '#7fd8e8', 1.15 - 0.4 * p) for p in pulse], meta(3, True)),
        f'{NAME}_palette_ready': ([glows('#7dffa0', 0.85 + 0.2 * p, '#7fd8e8', 1.0) for p in pulse], meta(4, True)),
    }


def state_model(ns, state):
    """A state's model: the Blockbench model with its screen and palette swapped for the state's (the texture keys are looked up in the
    export, so a re-export that renumbers them still works). With the bake they are its `screen` and `glow` strips."""
    if BAKE_MAP.exists():
        return {'parent': f'{ns}:item/{NAME}', 'textures': {'screen': f'{ns}:block/{NAME}_screen_{state}', 'glow': f'{ns}:block/{NAME}_glow_{state}'}}
    keys = {v.split('/')[-1]: k for k, v in model(ns)['textures'].items() if k != 'particle'}
    return {'parent': f'{ns}:item/{NAME}',
            'textures': {keys[f'{NAME}_screen']: f'{ns}:block/{NAME}_screen_{state}', keys[f'{NAME}_palette']: f'{ns}:block/{NAME}_palette_{state}'}}


def strip(frames):
    """Frames stacked top to bottom, the layout animated textures use."""
    return [row for frame in frames for row in frame]


# ---- the model: Blockbench's export, with the bake's textures ------------------------------------------------------------------------
# The .bbmodel holds the geometry and a material for every face. tools/bench_bake.py (offline, needs numpy) turns that into texture and shading: one atlas for
# everything that stands still (art/blockbench/research_bench_bake.png, glass included, with its transparency) and, for each state, two animated strips: the
# console's readout with the gauge (`screen`) and the emitter's glow with the knob's tip (`glow`). It writes where each face's sprite is
# (research_bench_bake.json) and a hash of the geometry; model() applies the map and stops with a message if the model changed since. The base model shows
# the idle strips and each state's model rebinds `screen` and `glow` to its own (state_model). animated() and the drawing above are the bake's inputs.

BLOCKBENCH = _here.parent / 'art' / 'blockbench'
EXPORT = BLOCKBENCH / f'{NAME}.json'
BAKE_PNG = BLOCKBENCH / f'{NAME}_bake.png'
BAKE_MAP = BLOCKBENCH / f'{NAME}_bake.json'
STALE = [f'{NAME}_{n}' for n in ('panel', 'dark', 'screen', 'glass', 'palette', 'palette_idle', 'palette_studying', 'palette_ready')]   # the first versions' textures


def strip_png(group, state):
    return BLOCKBENCH / f'{NAME}_{group}_{state}_strip.png'


def geometry_hash(elements):
    """A hash of the cubes (names, corners, rotations, which faces exist), not of their UVs or textures: what the bake depends on."""
    import hashlib
    key = [[e.get('name'), [round(v, 4) for v in e['from']], [round(v, 4) for v in e['to']], e.get('rotation'), sorted(e['faces'])] for e in elements]
    return hashlib.sha1(json.dumps(key, sort_keys=True).encode()).hexdigest()[:16]


def export(ns='ascensionlib'):
    """Blockbench's export as it is."""
    data = json.loads(EXPORT.read_text(encoding='utf-8'))
    assert all(t.startswith((f'{ns}:block/{NAME}_', 'block/', 'minecraft:block/')) for t in data['textures'].values()), data['textures']
    return data


def baked():
    return BAKE_MAP.exists()


def model(ns='ascensionlib'):
    """The item model for the pack: the export with each baked face pointed at its sprite."""
    data = export(ns)
    if not BAKE_MAP.exists():
        return data
    info = json.loads(BAKE_MAP.read_text(encoding='utf-8'))
    if info['geometry'] != geometry_hash(data['elements']):
        raise SystemExit(f'{EXPORT.name} changed since the bake: run  py -3 tools/bench_bake.py  (needs numpy) and commit the result')
    for element in data['elements']:
        for face, uv in info['faces'].get(element['name'], {}).items():
            element['faces'][face] = {'uv': uv, 'texture': '#bake'}
        for group, g in info['groups'].items():
            for face, uv in g['faces'].get(element['name'], {}).items():
                element['faces'][face] = {'uv': uv, 'texture': '#' + group}
    bake = f'{ns}:block/{NAME}_bake'
    data['textures'] = {'bake': bake, 'screen': f'{ns}:block/{NAME}_screen_idle', 'glow': f'{ns}:block/{NAME}_glow_idle', 'particle': bake}
    return data


def files():
    """Ready-made PNGs for the block textures: the atlas and the six strips."""
    if not BAKE_MAP.exists():
        return {}
    out = {f'{NAME}_bake': BAKE_PNG.read_bytes()}
    for group, g in json.loads(BAKE_MAP.read_text(encoding='utf-8'))['groups'].items():
        for state in g['states']:
            out[f'{NAME}_{group}_{state}'] = strip_png(group, state).read_bytes()
    return out


def mcmetas():
    """The timing files of the animated strips, with each frame's size (they are not square). A one-frame strip needs none."""
    if not BAKE_MAP.exists():
        return {}
    out = {}
    for group, g in json.loads(BAKE_MAP.read_text(encoding='utf-8'))['groups'].items():
        for state, info in g['states'].items():
            if info['mcmeta']:
                out[f'{NAME}_{group}_{state}'] = info['mcmeta']
    return out


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in ({} if baked() else textures()).items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    (out / f'{NAME}.json').write_text(json.dumps(model(), indent=1), encoding='utf-8')
    for name, data in files().items():
        (out / f'{name}.png').write_bytes(data)
    for name, meta in mcmetas().items():
        (out / f'{name}.png.mcmeta').write_text(json.dumps(meta, indent=2), encoding='utf-8')
    for name, (frames, meta) in ({} if baked() else animated()).items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(strip(frames)))
        for i, frame in enumerate(frames):                  # each frame on its own too, to inspect
            (out / f'{name}.{i}.png').write_bytes(pixel_art.png_bytes(frame))
    for state in STATES:
        (out / f'{NAME}_{state}.json').write_text(json.dumps(state_model('ascensionlib', state), indent=1), encoding='utf-8')
    print('wrote', NAME, len(model()['elements']), 'elements')
