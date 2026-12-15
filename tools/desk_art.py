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
            '#9a6a3f', '#ecd8a6', '#5f3a23', '#2e5b40']      # stamp handle, manila, dark board, leather green
S = {name: i for i, name in enumerate(['red', 'white', 'black', 'brass', 'steel', 'green', 'glow', 'board',
                                       'navy', 'maroon', 'pages', 'rubber', 'handle', 'manila', 'board_d', 'leather'])}


def palette():
    grid = [[None] * 16 for _ in range(16)]
    for i, hexc in enumerate(SWATCHES):
        base = rgb(hexc)
        x0, y0 = (i % 4) * 4, (i // 4) * 4
        for y in range(4):
            for x in range(4):
                f = 1.12 if y == 0 else 0.86 if y == 3 else 1.0
                if i == S['glow']:
                    f = 1.0                                   # the glow stays flat: it is light, not a surface
                grid[y0 + y][x0 + x] = shade(base, f)
        if i not in (S['glow'], S['black']):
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


def cork():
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
    # pins, one per card, in brass and red
    for x, y, c in ((3, 3, '#e0c060'), (8, 2, '#d8392b'), (12, 4, '#e0c060'), (4, 9, '#d8392b'), (9, 8, '#e0c060')):
        grid[y][x] = rgb(c)
    return grid


def form():
    """The clipboard's form, seen from above: a navy heading bar, ruled lines, two ticked entries."""
    grid = [[PAPER] * 16 for _ in range(16)]
    for x in range(16):
        grid[0][x] = grid[1][x] = rgb('#1d2a4a')
    for y in range(4, 16, 2):
        for x in range(2, 14):
            grid[y][x] = INK_LINE
    for x, y in ((2, 5), (3, 6), (2, 9), (3, 10)):
        grid[y - 1][x] = rgb('#2f6fd6')                        # blue-pen ticks
    for x in range(5, 12):
        grid[5][x] = rgb('#5d6a80')
        grid[9][x] = rgb('#5d6a80')
    grid[13][11] = grid[13][12] = grid[12][12] = rgb('#c8352e')  # a red initial in the corner
    return grid


def textures():
    return {f'{NAME}_cork': cork(), f'{NAME}_form': form(), f'{NAME}_palette': palette()}


# ---- the model: Blockbench's export --------------------------------------------------------------------------------------------------

EXPORT = pathlib.Path(__file__).resolve().parent.parent / 'art' / 'blockbench' / f'{NAME}.json'


def model(ns='ascensionlib'):
    """The Blockbench export, as the pack's item model. Its textures already name the ascensionlib:block/professor_desk_* files and vanilla's wood."""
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
