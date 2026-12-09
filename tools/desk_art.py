"""The Professor's Request Desk (the Reclaimer station, docs/PROFESSOR-REQUESTS.md) as a 3D model for the resource pack: a field-office desk
whose corkboard carries the request cards in the page's tier inks, with the clipboard form, the rubber stamp, a banker's lamp and a Poke Ball.

The placed station draws it with one item display (station/StationDisplays, when Polymer's resource pack is installed); the item shows the same
model in hand and in inventories. Everything is drawn at 16 texels per block, like vanilla blocks, and the wood is vanilla's own textures, so the
desk sits naturally next to placed blocks. Three small textures are ours: the cork with its pinned cards, the clipboard's form, and a palette of
shaded swatches every small solid part samples (one texture instead of a dozen). Pure Python and deterministic, like tools/pixel_art.py.

The model's front is south (+z): the station turns the display to face the player who placed it.
usage (preview): python -I tools/desk_art.py <out dir>     writes the model and textures for tools/desk_preview.html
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
DARK_OAK, SPRUCE, LEG = 'minecraft:block/dark_oak_planks', 'minecraft:block/spruce_planks', 'minecraft:block/stripped_dark_oak_log'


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


# ---- the model -----------------------------------------------------------------------------------------------------------------------

def box(frm, to, tex, uv=None, faces='nsewud', rot=None, tint=None, cull_bottom=False, **per_face):
    """An element whose every face samples `tex` (a key in the model's textures) at `uv` (whole-face mapping when None)."""
    names = {'n': 'north', 's': 'south', 'e': 'east', 'w': 'west', 'u': 'up', 'd': 'down'}
    out = {'from': frm, 'to': to, 'faces': {}}
    for f in faces:
        face = {'texture': '#' + tex}
        if uv is not None:
            face['uv'] = uv
        out['faces'][names[f]] = face
    for f, spec in per_face.items():
        out['faces'][names[f]] = spec
    if rot:
        out['rotation'] = rot
    return out


def pal(frm, to, name, faces='nsewud', rot=None, **per_face):
    return box(frm, to, 'palette', swatch(name), faces, rot, **per_face)


def wood(frm, to, tex, faces='nsewud', rot=None):
    """Wood with UVs taken from the element's own size and place, as vanilla blocks map them, so the grain lines up across parts."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    uv = {'n': [16 - x2, 16 - y2, 16 - x1, 16 - y1], 's': [x1, 16 - y2, x2, 16 - y1], 'e': [16 - z2, 16 - y2, 16 - z1, 16 - y1],
          'w': [z1, 16 - y2, z2, 16 - y1], 'u': [x1, z1, x2, z2], 'd': [x1, 16 - z2, x2, 16 - z1]}
    names = {'n': 'north', 's': 'south', 'e': 'east', 'w': 'west', 'u': 'up', 'd': 'down'}
    out = {'from': frm, 'to': to, 'faces': {}}
    def fit(a, b):
        # parts above the block (the corkboard) map past the texture's edge: slide the window back inside, keeping its size, so the grain
        # is never squashed or flipped
        if b - a > 16:
            return 0, 16
        if a < 0:
            a, b = a + 16, b + 16
        if b > 16:
            a, b = a - (b - 16), 16
        return a, b
    for f in faces:
        u0, v0, u1, v1 = uv[f]
        u0, u1 = fit(u0, u1)
        v0, v1 = fit(v0, v1)
        out['faces'][names[f]] = {'texture': '#' + tex, 'uv': [u0, v0, u1, v1]}
    if rot:
        out['rotation'] = rot
    return out


def elements():
    e = []
    # -- the desk: a dark oak pedestal on the left with two spruce drawers, legs on the right, a modesty panel, a spruce top
    e.append(wood([1, 0, 3], [6, 11, 15], 'dark_oak'))
    e.append(wood([1.5, 6, 15], [5.5, 10.5, 15.5], 'spruce', faces='seud'))
    e.append(wood([1.5, 1, 15], [5.5, 5.5, 15.5], 'spruce', faces='seud'))
    e.append(pal([3, 8, 15.5], [4, 8.5, 16], 'brass', faces='seud'))
    e.append(pal([3, 3, 15.5], [4, 3.5, 16], 'brass', faces='seud'))
    e.append(wood([13.5, 0, 13], [15, 11, 14.5], 'leg', faces='nsew'))
    e.append(wood([13.5, 0, 3.5], [15, 11, 5], 'leg', faces='nsew'))
    e.append(wood([6, 3, 3.25], [13.5, 11, 4.25], 'dark_oak', faces='nsd'))
    e.append(wood([0, 11, 2], [16, 12.5, 16], 'spruce'))
    # a green leather writing inset with a brass edge line at the front, the old study-desk touch (and the lamp's green again)
    e.append(pal([1.5, 12.5, 5.5], [14.5, 12.55, 15], 'leather', faces='u'))
    e.append(pal([1.5, 12.5, 14.75], [14.5, 12.6, 15], 'brass', faces='us'))
    # -- the corkboard behind it: stripped dark oak frame, the cork with its cards, a brass name plate on the top rail
    e.append(wood([0.5, 12.5, 2], [1.5, 27, 3.5], 'leg'))
    e.append(wood([14.5, 12.5, 2], [15.5, 27, 3.5], 'leg'))
    e.append(wood([1.5, 25.5, 2], [14.5, 27, 3.5], 'leg', faces='nsud'))
    e.append(wood([1.5, 12.5, 2], [14.5, 13.5, 3.5], 'leg', faces='nsu'))
    e.append(box([1.5, 13.5, 2.25], [14.5, 25.5, 3], 'cork', faces='n', s={'texture': '#cork', 'uv': [1.5, 2, 14.5, 14]},
                 n={'texture': '#dark_oak', 'uv': [0, 0, 13, 12]}))
    e.append(pal([6, 25.75, 3.5], [10, 26.75, 3.75], 'brass', faces='sud'))
    # -- the clipboard, turned a little: hardboard, the form, the steel clip
    turn = {'origin': [5.75, 12.5, 11], 'axis': 'y', 'angle': 22.5}
    e.append(pal([3, 12.5, 7.5], [8.5, 12.75, 14.5], 'board', rot=turn))
    e.append(box([3.4, 12.75, 8.2], [8.1, 12.8, 14.1], 'form', faces='', rot=turn, u={'texture': '#form', 'uv': [0, 0, 16, 16]}))
    e.append(pal([4.75, 12.75, 7.4], [6.75, 13.25, 8.4], 'steel', rot=turn))
    # -- the rubber stamp that marks a request FILED
    e.append(pal([9, 12.5, 12.5], [10.5, 13, 14], 'rubber'))
    e.append(pal([9.4, 13, 12.9], [10.1, 14.5, 13.6], 'handle'))
    e.append(pal([9.15, 14.5, 12.65], [10.35, 15.1, 13.85], 'handle'))
    # -- a Poke Ball at the front right, turned to the room: white half, red half, the band and the button
    ball = {'origin': [13, 12.5, 12.5], 'axis': 'y', 'angle': -22.5}
    e.append(pal([11.5, 12.5, 11], [14.5, 14, 14], 'white', rot=ball))
    e.append(pal([11.5, 14, 11], [14.5, 15.5, 14], 'red', rot=ball))
    e.append(pal([11.4, 13.8, 10.9], [14.6, 14.2, 14.1], 'black', faces='nsew', rot=ball))
    e.append(pal([12.5, 13.5, 14.05], [13.5, 14.5, 14.35], 'black', faces='seuwd', rot=ball))
    e.append(pal([12.75, 13.75, 14.35], [13.25, 14.25, 14.45], 'white', faces='s', rot=ball))
    # -- the banker's lamp at the back right: a brass foot, a stem tall enough to show air under the shade, a long green shade with a brass rim
    #    along its lower edge, lit warm from underneath
    e.append(pal([10.25, 12.5, 4.25], [14.75, 13, 7.25], 'brass'))
    e.append(pal([12.25, 13, 5.5], [12.75, 17.5, 6], 'brass', faces='nsew'))
    e.append(pal([12, 17, 5.25], [13, 17.5, 6.25], 'brass', faces='nsewu'))
    e.append(pal([9, 17.5, 4.25], [16, 19, 7.75], 'green', faces='nsewu', d={'texture': '#palette', 'uv': swatch('glow')}))
    e.append(pal([9, 17.25, 7.5], [16, 17.6, 7.85], 'brass', faces='nsewd'))
    e.append(pal([9, 17.25, 4.15], [16, 17.6, 4.5], 'brass', faces='nsewd'))
    e.append(pal([11.25, 19, 5.75], [13.75, 19.4, 6.25], 'brass', faces='nsewu'))
    # -- two books on the left, the top one askew
    e.append(pal([1.25, 12.5, 4], [5.25, 13.5, 7], 'navy', faces='wud', n={'texture': '#palette', 'uv': swatch('pages')},
                 s={'texture': '#palette', 'uv': swatch('pages')}, e={'texture': '#palette', 'uv': swatch('pages')}))
    askew = {'origin': [3.25, 13.5, 5.5], 'axis': 'y', 'angle': 22.5}
    e.append(pal([1.75, 13.5, 4.4], [4.75, 14.3, 6.6], 'maroon', faces='wud', rot=askew, n={'texture': '#palette', 'uv': swatch('pages')},
                 s={'texture': '#palette', 'uv': swatch('pages')}, e={'texture': '#palette', 'uv': swatch('pages')}))
    return e


def model(ns):
    return {
        'credit': 'AscensionLib, tools/desk_art.py',
        'texture_size': [16, 16],
        'textures': {'particle': DARK_OAK, 'dark_oak': DARK_OAK, 'spruce': SPRUCE, 'leg': LEG,
                     'cork': f'{ns}:block/{NAME}_cork', 'form': f'{ns}:block/{NAME}_form', 'palette': f'{ns}:block/{NAME}_palette'},
        'elements': elements(),
        # front (south) and a side in inventories; the station's display uses mode "none", so these never move the placed desk
        'display': {
            'gui': {'rotation': [30, 45, 0], 'translation': [0, -0.75, 0], 'scale': [0.4, 0.4, 0.4]},
            'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.22, 0.22, 0.22]},
            'fixed': {'rotation': [0, 180, 0], 'translation': [0, -2, 0], 'scale': [0.4, 0.4, 0.4]},
            'head': {'rotation': [0, 0, 0], 'translation': [0, 4, 0], 'scale': [0.5, 0.5, 0.5]},
            'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 1.5, 0], 'scale': [0.25, 0.25, 0.25]},
            'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 1.5, 0], 'scale': [0.25, 0.25, 0.25]},
            'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.28, 0.28, 0.28]},
            'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.28, 0.28, 0.28]},
        },
    }


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for name, grid in textures().items():
        (out / f'{name}.png').write_bytes(pixel_art.png_bytes(grid))
    (out / f'{NAME}.json').write_text(json.dumps(model('ascensionlib'), indent=1), encoding='utf-8')
    print('wrote', NAME)
