"""The Professor's Request Desk (the Reclaimer station, docs/PROFESSOR-REQUESTS.md) as a 3D model for the resource pack: a field-office desk
whose corkboard carries the request cards in the page's tier inks, with the clipboard and pen, the rubber stamp, a banker's lamp, a Poke Ball,
an ink pot with a quill, a desk bell and two books.

The model's source is the Blockbench project art/blockbench/professor_desk.bbmodel (138 cubes in named groups: furniture, corkboard, clipboard,
stamp, pokeball, lamp, books, props). To change it: open the .bbmodel in Blockbench, edit, save it, then File > Export > Export Block/Item Model
over art/blockbench/professor_desk.json (Java format 1.9 - 1.21.5), and run tools/build_resourcepack.py, which copies that export into the pack.
Check it for z-fighting with: python -I tools/model_zfight.py art/blockbench/professor_desk.json tools/desk_art.py

Three small textures are ours and drawn here (pure Python, deterministic like tools/pixel_art.py, so the pack check in CI can rebuild them): the
cork with its pinned cards, the clipboard's form, and a palette of shaded swatches every small solid part samples (one texture instead of a
dozen; the flat rows of each swatch are what the model's up and down faces sample, so coplanar parts draw identical pixels). The wood is vanilla's
own textures, so the desk sits naturally next to placed blocks.

The placed station draws the model with one item display (station/StationDisplays, when Polymer's resource pack is installed); the item shows the
same model in hand and in inventories. The model's front is south (+z): the station turns the display to face the player who placed it.
usage (preview): python -I tools/desk_art.py <out dir>     writes the textures and the model for tools/desk_preview.html
"""
import importlib.util
import json
import pathlib
import math
import random
import sys

_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

NAME = 'professor_desk'


def rgb(h):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)


# ---- the palette: 4x4 swatches, each lit from the top (light row, body, shadow row) so even a tiny part reads as solid -------------------

SWATCHES = ['#d8392b', '#f2eee6', '#26221f', '#c9a24a',      # ball red, ball white, band black, brass
            '#a9b3bf', '#2f7a4a', '#ffe39a', '#8b5a3c',      # steel, lamp shade green, lamp glow, clipboard board
            '#1d2a4a', '#7a2e2a', '#efe6cf', '#c8352e',      # navy book, maroon book, page edges, stamp rubber
            '#9a6a3f', '#ecd8a6', '#f2eee6', '#2e5b40']      # stamp handle, manila, ball button (pulses), leather green
S = {name: i for i, name in enumerate(['red', 'white', 'black', 'brass', 'steel', 'green', 'glow', 'board',
                                       'navy', 'maroon', 'pages', 'rubber', 'handle', 'manila', 'pulse', 'leather'])}


def palette(over=None):
    """The swatches; `over` replaces some swatch's base colour ({name: rgb}), which is how the animated frames differ."""
    over = over or {}
    grid = [[None] * 16 for _ in range(16)]
    for i, hexc in enumerate(SWATCHES):
        base = over.get(next(n for n, k in S.items() if k == i), rgb(hexc))
        x0, y0 = (i % 4) * 4, (i // 4) * 4
        for y in range(4):
            for x in range(4):
                f = 1.12 if y == 0 else 0.86 if y == 3 else 1.0
                if i in (S['glow'], S['pulse']):
                    f = 1.0                                   # the glow and the pulse stay flat: they are light, not surfaces
                grid[y0 + y][x0 + x] = shade(base, f)
        if i not in (S['glow'], S['pulse'], S['black']):
            grid[y0][x0] = shade(base, 1.25)                  # one specular texel
    return grid


def swatch(name):
    """The UV of a swatch's centre, inset so nothing bleeds from a neighbour."""
    i = S[name]
    x0, y0 = (i % 4) * 4, (i // 4) * 4
    return [x0 + 0.5, y0 + 0.5, x0 + 3.5, y0 + 3.5]


# ---- the corkboard: cork with the request cards pinned up in the page's tier inks ------------------------------------------------------

TIER = {'easy': '#2f8a4a', 'moderate': '#2f6fd6', 'hard': '#b7791f', 'expert': '#c8352e', 'master': '#6b3fa0'}
PAPER, INK_LINE = rgb('#fdfbf4'), rgb('#b9c4d6')


PINS = ((3, 3, '#e0c060'), (8, 2, '#d8392b'), (12, 4, '#e0c060'), (4, 9, '#d8392b'), (9, 8, '#e0c060'))


def cork(glint=None, new_card=0):
    """The corkboard. `glint` is the index of a pin that catches the light; `new_card` pins a fresh request card in the empty corner
    (1 = just the pin and its stripe, 2 = the card, blank, 3 = the card with its lines)."""
    rnd = random.Random(8126)
    light, mid, dark = rgb('#c99a62'), rgb('#b4844f'), rgb('#946638')
    grid = [[mid] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            r = rnd.random()
            grid[y][x] = light if r < 0.22 else dark if r > 0.84 else mid

    def card(x0, y0, w, h, ink, body=PAPER, lines=True):
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                grid[y][x] = body
        for x in range(x0, x0 + w):
            grid[y0][x] = rgb(ink)                             # the tier stripe across the top, as on the page's cards
        if lines:
            for y in range(y0 + 2, y0 + h, 2):
                for x in range(x0 + 1, x0 + w - 1):
                    grid[y][x] = INK_LINE
        for x in range(x0 + 1, x0 + w + 1):                    # a soft shadow under and right of the card
            if x < 16 and y0 + h < 16 and grid[y0 + h][x] not in (PAPER, INK_LINE):
                grid[y0 + h][x] = shade(grid[y0 + h][x], 0.72)
        for y in range(y0 + 1, y0 + h + 1):
            if y < 16 and x0 + w < 16 and grid[y][x0 + w] not in (PAPER, INK_LINE):
                grid[y][x0 + w] = shade(grid[y][x0 + w], 0.72)

    # the cork face shows texels 2..14 across and 2..14 down (the frame covers the rest)
    card(2, 3, 4, 4, TIER['easy'])
    card(7, 2, 4, 4, TIER['moderate'])
    card(11, 4, 3, 4, TIER['expert'])
    card(2, 9, 5, 4, TIER['master'], body=rgb('#ecd8a6'))      # the weekly card is manila, as on the page
    card(8, 8, 4, 4, TIER['hard'])
    # FILED: a red stamp mark across the hard card
    for x, y in ((9, 10), (10, 10), (10, 11)):
        grid[y][x] = rgb('#c8352e')
    # the new request card, in the empty corner at the lower right
    if new_card:
        if new_card > 1:
            card(12, 9, 3, 4, TIER['moderate'], lines=new_card == 3)
        else:
            grid[9][12] = rgb(TIER['moderate'])               # just the stripe's first texel, as the card is pinned on
    # pins, one per card, in brass and red
    for i, (x, y, c) in enumerate(PINS):
        grid[y][x] = rgb('#fffbe0') if i == glint else rgb(c)
    if new_card:
        grid[9][13] = rgb('#fffbe0') if glint == 'new' else rgb('#2a63c4')
    return grid


def form(initial=True, written=0, ticked=False, blank=False):
    """The clipboard's form, seen from above: a navy heading bar, ruled lines, two ticked entries. The animation adds a third: `written` texels of
    it (the pen's tip is the last, in blue), `ticked` once it is finished; `initial` is the red initial in the corner; `blank` is a fresh page."""
    grid = [[PAPER] * 16 for _ in range(16)]
    for x in range(16):
        grid[0][x] = grid[1][x] = rgb('#1d2a4a')
    for y in range(4, 16, 2):
        for x in range(2, 14):
            grid[y][x] = INK_LINE
    if blank:
        return grid
    for x, y in ((2, 5), (3, 6), (2, 9), (3, 10)):
        grid[y - 1][x] = rgb('#2f6fd6')                        # blue-pen ticks
    for x in range(5, 12):
        grid[5][x] = rgb('#5d6a80')
        grid[9][x] = rgb('#5d6a80')
    for k in range(written):                                   # the third entry, in the ink the other two are written in
        grid[13][5 + k] = rgb('#5d6a80')
    if 0 < written < 6:
        grid[13][5 + written - 1] = rgb('#2f6fd6')             # the pen's tip
    if ticked:
        grid[12][2] = grid[13][3] = rgb('#2f6fd6')
    if initial:
        grid[13][11] = grid[13][12] = grid[12][12] = rgb('#c8352e')  # a red initial in the corner
    return grid


def textures():
    """The drawn textures: what the bake paints from, and what tools/model_zfight.py reads to tell flat colours apart. Once the bake exists the pack
    ships the baked textures instead (baked(), files())."""
    return {f'{NAME}_cork': cork(), f'{NAME}_form': form(), f'{NAME}_palette': palette()}


# ---- the animation: animated textures, as the Research Bench does it (Java block models cannot move their parts) ------------------------
# The desk has no per-station state to show, so it is always on: the lamp breathes and flickers, the Poke Ball's button gives a double
# heartbeat, pins catch the light, a new request card is pinned up and taken down, and the pen writes a third entry on the clipboard. Frames stack
# in one PNG, timed by its .mcmeta; the textures keep their names, so the model needs nothing. The rest frame of each is its static texture.

def strip(frames):
    """Frames stacked top to bottom, the layout animated textures use."""
    return [row for frame in frames for row in frame]


def mix(a, b, t):
    return tuple(int(round(x + (y - x) * t)) for x, y in zip(a, b))


PALETTE_FRAMES = 48                                       # at 3 ticks each: a 7.2 second loop, the lamp breathes twice in it


def palette_frames():
    """The glow swatch (the lamp's bulb) and the green of its shade breathe together, with two dips of flicker; the pulse swatch (the ball's button) beats twice, near the end."""
    out = []
    for f in range(PALETTE_FRAMES):
        glow = 0.95 + 0.17 * math.sin(2 * math.pi * 2 * f / PALETTE_FRAMES) - (0.14 if f in (13, 14) else 0.0) - (0.10 if f == 37 else 0.0)
        beat = max(math.exp(-((f - 30) ** 2) / 1.5), 0.8 * math.exp(-((f - 34) ** 2) / 1.5))
        lit = 1 + 0.9 * (glow - 0.95)                    # the shade is green glass with the bulb behind it: it brightens and dims with the glow
        out.append(palette({'glow': shade(rgb(SWATCHES[S['glow']]), glow), 'green': mix(shade(rgb(SWATCHES[S['green']]), lit), rgb('#7fe0a0'), max(0, 0.8 * (glow - 0.95))),
                            'pulse': mix(rgb(SWATCHES[S['pulse']]), rgb('#ff4b3a'), beat)}))
    return out


def animated():
    """{texture name: (frames, mcmeta)}; each frame is a 16x16 grid. Timings are in ticks."""
    cork_frames = [cork(), cork(glint=0), cork(glint=1), cork(glint=2), cork(glint=3), cork(glint=4),
                   cork(new_card=1), cork(new_card=2), cork(new_card=3), cork(new_card=3, glint='new')]
    cork_timeline = [(0, 70), (1, 3), (0, 40), (2, 3), (0, 60), (3, 3), (0, 30), (6, 4), (7, 4), (8, 90), (9, 3), (8, 80), (7, 3), (6, 3),
                     (0, 50), (4, 3), (0, 60), (5, 3), (0, 40)]
    form_frames = [form(), form(initial=False)] + [form(initial=False, written=k) for k in range(1, 7)] + \
                  [form(initial=False, written=6, ticked=True), form(written=6, ticked=True), form(blank=True)]
    form_timeline = [(0, 100), (1, 8)] + [(1 + k, 5) for k in range(1, 7)] + [(8, 8), (9, 100), (10, 6)]
    timed = lambda timeline: {'animation': {'frametime': 1, 'frames': [{'index': i, 'time': t} for i, t in timeline]}}
    return {
        f'{NAME}_palette': (palette_frames(), {'animation': {'frametime': 3, 'interpolate': True}}),
        f'{NAME}_cork': (cork_frames, timed(cork_timeline)),
        f'{NAME}_form': (form_frames, timed(form_timeline)),
    }


# ---- the model: Blockbench's export, with the bake's textures ------------------------------------------------------------------------
# The .bbmodel holds the geometry and a material for every face (vanilla planks, a swatch of the palette, the cork or the form). tools/desk_bake.py (offline,
# needs numpy) turns that into texture and shading, giving every face its own sprite in one atlas, art/blockbench/professor_desk_bake.png, and the parts that
# move (the lamp and the Poke Ball's button, the corkboard, the clipboard's form) a sprite in an animated strip each, with the timings animated() has;
# it writes where each face's sprite is (professor_desk_bake.json) and a hash of the geometry. model() applies that map, and stops with a message if the model
# changed since the bake. animated() and the drawing above are the bake's inputs.

BLOCKBENCH = pathlib.Path(__file__).resolve().parent.parent / 'art' / 'blockbench'
EXPORT = BLOCKBENCH / f'{NAME}.json'
BAKE_PNG = BLOCKBENCH / f'{NAME}_bake.png'
BAKE_MAP = BLOCKBENCH / f'{NAME}_bake.json'
STALE = [f'{NAME}_palette']                       # the first version's palette, which the pack no longer ships


def strip_png(group):
    return BLOCKBENCH / f'{NAME}_{group}_strip.png'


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
        raise SystemExit(f'{EXPORT.name} changed since the bake: run  py -3 tools/desk_bake.py  (needs numpy) and commit the result')
    for element in data['elements']:
        for face, uv in info['faces'].get(element['name'], {}).items():
            element['faces'][face] = {'uv': uv, 'texture': '#bake'}
        for group, g in info['groups'].items():
            for face, uv in g['faces'].get(element['name'], {}).items():
                element['faces'][face] = {'uv': uv, 'texture': '#' + group}
    data['textures'] = {'bake': f'{ns}:block/{NAME}_bake', **{g: f'{ns}:block/{NAME}_{g}' for g in info['groups']}}
    return data


def files():
    """Ready-made PNGs for the block textures: the atlas and the strips. The cork's and the form's keep their old names."""
    if not BAKE_MAP.exists():
        return {}
    out = {f'{NAME}_bake': BAKE_PNG.read_bytes()}
    for g in json.loads(BAKE_MAP.read_text(encoding='utf-8'))['groups']:
        out[f'{NAME}_{g}'] = strip_png(g).read_bytes()
    return out


def mcmetas():
    """The timing files of the strips, with each frame's size (the strips are not square)."""
    if not BAKE_MAP.exists():
        return {}
    return {f'{NAME}_{g}': info['mcmeta'] for g, info in json.loads(BAKE_MAP.read_text(encoding='utf-8'))['groups'].items()}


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
    for name, (frames, meta) in ({} if BAKE_MAP.exists() else animated()).items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(strip(frames)))
        (out / f'{name}.png.mcmeta').write_text(json.dumps(meta, indent=2), encoding='utf-8')
        for i, frame in enumerate(frames):                  # each frame on its own too, to inspect
            (out / f'{name}.{i}.png').write_bytes(pixel_art.png_bytes(frame))
    print('wrote', NAME, len(model()['elements']), 'elements')
