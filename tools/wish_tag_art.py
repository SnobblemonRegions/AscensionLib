"""The shrine's wish tags, for the resource pack: the three paper tags that hang from the cord in Jirachi's hands while a wish turns (station/ShrineRite).
Each is a flat item model of a knowledge book, one per paper (left, middle, right) and face (the five symbols and the blank "?" before it turns):
model number FIRST_MODEL + paper * 6 + face, matching station/RiteScript's symbol order. The tag hangs below the model's centre, so a display placed on the
cord swings and turns about the string. Drawn here pixel by pixel, so the pack builds without any imaging library.
usage (preview): python -I tools/wish_tag_art.py <out dir>
"""
import importlib.util
import json
import pathlib
import sys

_spec = importlib.util.spec_from_file_location('pixel_art', pathlib.Path(__file__).resolve().parent / 'pixel_art.py')
pixel_art = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pixel_art)

FIRST_MODEL = 8311                                   # ItemModelOverrides.WISH_TAG_FIRST_MODEL: never change
FACES = ('star', 'comet', 'moon', 'cloud', 'spark', 'blank')     # station/RiteScript: STAR, COMET, MOON, CLOUD, SPARK, then BLANK
PAPERS = (('teal', '#69d7d2', '#8fe6e0', '#1d7f88'), ('gold', '#f6e3a1', '#fff2c4', '#b3842a'), ('rose', '#f2a9c4', '#ffc8da', '#a84a72'))
OUTLINE, GOLD, GOLD_D = '#2a2140', '#f0c651', '#a87a22'
SIZE = 64                                            # the texture; the tag takes its middle 40 columns
LEFT, RIGHT, TOP, BOTTOM = 12, 52, 6, 56             # the paper: columns LEFT..RIGHT-1, rows TOP..BOTTOM-1; the string above it, the tassel below

# each symbol 24x24: o outline, h light, m body, l shade, w white
SYMBOLS = {
    'star': (('#fff3b0', '#ffcb3d', '#c4811c'), [
        '........................',
        '........................',
        '...........oo...........',
        '..........ohlo..........',
        '..........ohlo..........',
        '.........ohhhlo.........',
        '.........ohhmlo.........',
        '........ohhmmmlo........',
        '..ooooooohmmmmlooooooo..',
        '.olhhhhhhmmmmmmhhhhhhlo.',
        '..olhhhhmmmmmmmmmmmmlo..',
        '...olhmmmmmmmmmmmmmlo...',
        '....olmmmmmmmmmmmmlo....',
        '.....olmmmmmmmmmmlo.....',
        '......ohmmmmmmmmlo......',
        '......ohmmmmmmmllo......',
        '......ohmmmmmmlllo......',
        '.....ohmmmmlllllllo.....',
        '.....ohmmmloolllllo.....',
        '.....ohmllo..ollllo.....',
        '.....olloo....oollo.....',
        '......oo........oo......',
        '........................',
        '........................',
    ]),
    'comet': (('#e4ffff', '#55d8e6', '#1b86a8'), [
        '........................',
        '...............oooo.....',
        '.............oohhhloo...',
        '.......oo...ohhmmmmhlo..',
        '.....oohlo.ohmmmwmmmmlo.',
        '...oohllo..ohmmwwmmmmlo.',
        '..ohlloo..ohmmwwwwmmmmlo',
        '.olloo....olmmmmwmmmmmlo',
        '..oo......oohmmmmmmmmlo.',
        '.........ololmmmmmmmmlo.',
        '........ohloollmmmmllo..',
        '.......ohmlo.oolllloo...',
        '......ohmlo....ooooo....',
        '.....ohmlo.......ohlo...',
        '....ohmlo.......ohllo...',
        '...ohmlo.......ohllo....',
        '..ohmlo.......ohllo.....',
        '.ohmlo.......olloo......',
        'ohmlo.........oo........',
        'ollo....................',
        '.oo.....................',
        '........................',
        '........................',
        '........................',
    ]),
    'moon': (('#f4f1ff', '#b4a9f0', '#6d5fb8'), [
        '........................',
        '........................',
        '........ooo.............',
        '......oohhlo............',
        '.....ohhhlo.............',
        '....ohhhlo..............',
        '...ohhhhlo..............',
        '...ohhhhlo..............',
        '..ohhhhlo...............',
        '..ohhhhlo...............',
        '..ohhhhhlo..............',
        '..ohhhhmlo..............',
        '..ohhhmmlo..............',
        '..ohhmmmmlo.............',
        '..ohmmmmmmlo............',
        '..olmmmmmmmlo...........',
        '...olmmmmmmmloooooo.....',
        '....olmmmmmmlhhhhhlo....',
        '.....olmmmmlllllllo.....',
        '......ollmlllllllo......',
        '.......oolllllloo.......',
        '.........oooooo.........',
        '........................',
        '........................',
    ]),
    'cloud': (('#ffffff', '#e2ecff', '#93a9da'), [
        '........................',
        '........................',
        '........................',
        '........................',
        '..........ooooo.........',
        '.........owwwwlo........',
        '........owwwwwwlo.......',
        '.......owwwwwwwwloooo...',
        '.....ooowwwwwwwwlowllo..',
        '....owwlwwwwwwwwwllowlo.',
        '...owmlowmmmlmmmlooowlo.',
        '..owmmmwmmmlowmmmwwwmlo.',
        '.owmmmmmmmmmwmmmmmmmmmlo',
        'owmmmmmmmmmmmmmmmmmmmmlo',
        'owlllllllllllllllllllllo',
        'ollllllllllllllllllllllo',
        '.ollllllllllllllllllllo.',
        '..ollllllllllllllllllo..',
        '...oooooooooooooooooo...',
        '........................',
        '........................',
        '........................',
        '........................',
        '........................',
    ]),
    'spark': (('#ffe3ef', '#ff8cb8', '#b8477c'), [
        '........................',
        '........................',
        '...........oo...........',
        '..........ohlo..........',
        '..........ohlo..........',
        '.........ohhhlo.........',
        '.........ohhmlo.........',
        '........ohhmmmlo........',
        '.......ohhmmmmmlo.......',
        '.....oohhmmmmmmmloo.....',
        '...oohhhmmmmmmmmmhloo...',
        '..ohhhhmmmmmmmmmmmmhlo..',
        '..ollhmmmmmmmmmmmmlllo..',
        '...oollmmmmmmmmmmlloo...',
        '.....oolmmmmmmmmloo.....',
        '.......olmmmmmmlo.......',
        '........olmmmmlo........',
        '.........ohmmlo.........',
        '.........olmllo.........',
        '..........ohlo..........',
        '..........ollo..........',
        '...........oo...........',
        '........................',
        '........................',
    ]),
}

QUESTION = [
    '..oooooo..',
    '.oooooooo.',
    'ooo....ooo',
    'ooo....ooo',
    '.......ooo',
    '......ooo.',
    '.....ooo..',
    '....ooo...',
    '....ooo...',
    '..........',
    '....ooo...',
    '....ooo...',
]


def rgb(h):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), 255)


def _noise(x, y, k):
    return ((x * 73856093) ^ (y * 19349663) ^ (k * 83492791)) % 7 - 3


def texture(paper, face):
    _, base, light, edge = PAPERS[paper]
    grid = [[(0, 0, 0, 0)] * SIZE for _ in range(SIZE)]

    def put(x, y, color):
        grid[y][x] = color

    for y in range(TOP, BOTTOM):
        for x in range(LEFT, RIGHT):
            rim = min(x - LEFT, RIGHT - 1 - x, y - TOP, BOTTOM - 1 - y)
            if (x - LEFT) + (y - TOP) < 2 or (RIGHT - 1 - x) + (y - TOP) < 2:          # clipped top corners
                continue
            if rim < 2:
                put(x, y, rgb(edge))
            else:
                tone = rgb(light if rim < 4 else base)
                n = _noise(x, y, paper + 1) * 2
                put(x, y, tuple(max(0, min(255, v + n)) for v in tone[:3]) + (255,))
    for x in range(LEFT + 8, RIGHT - 8):                                              # the two ruled lines of a wish tag
        put(x, TOP + 8, rgb(edge))
        put(x, BOTTOM - 8, rgb(edge))
    for y in range(TOP + 2, TOP + 6):                                                 # the hole and its ring
        for x in range(30, 34):
            put(x, y, rgb(GOLD_D) if x in (30, 33) or y in (TOP + 2, TOP + 5) else (0, 0, 0, 0))
    for y in range(0, TOP + 3):                                                       # the string up to the cord
        put(31, y, rgb(GOLD))
        put(32, y, rgb(GOLD_D))
    for y in range(BOTTOM, BOTTOM + 3):                                               # the tassel's knot and threads
        for x in range(30, 34):
            put(x, y, rgb(GOLD if x < 32 else GOLD_D))
    for x in (28, 31, 32, 35):
        for y in range(BOTTOM + 3, SIZE):
            put(x, y, rgb(edge))
    cx, cy = SIZE // 2, (TOP + BOTTOM) // 2
    name = FACES[face]
    if name == 'blank':
        for j, row in enumerate(QUESTION):
            for i, c in enumerate(row):
                if c == 'o':
                    for dy in range(2):
                        for dx in range(2):
                            put(cx - len(row) + i * 2 + dx, cy - len(QUESTION) + j * 2 + dy, rgb(edge))
    else:
        (hi, mid, lo), rows = SYMBOLS[name]
        ink = {'o': OUTLINE, 'h': hi, 'm': mid, 'l': lo, 'w': '#ffffff'}
        for j, row in enumerate(rows):
            for i, c in enumerate(row):
                if c != '.':
                    put(cx - 12 + i, cy - 12 + j, rgb(ink[c]))
    return grid


def name(paper, face):
    return f'wish_tag_{PAPERS[paper][0]}_{FACES[face]}'


def number(paper, face):
    return FIRST_MODEL + paper * len(FACES) + face


def model(ns, paper, face):
    """A flat card 10 wide and 16 tall hanging below the model's centre, the same art on both sides."""
    side = {'uv': [3, 0, 13, 16], 'texture': '#tag'}
    return {'textures': {'tag': f'{ns}:item/{name(paper, face)}', 'particle': f'{ns}:item/{name(paper, face)}'},
            'elements': [{'from': [3, -8, 7.9], 'to': [13, 8, 8.1], 'shade': False, 'faces': {'north': side, 'south': side}}]}


def all_tags():
    """(paper, face) in model number order."""
    return [(p, f) for p in range(len(PAPERS)) for f in range(len(FACES))]


if __name__ == '__main__':
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
    out.mkdir(parents=True, exist_ok=True)
    for p, f in all_tags():
        (out / f'{name(p, f)}.png').write_bytes(pixel_art.png_bytes(texture(p, f)))
        (out / f'{name(p, f)}.json').write_text(json.dumps(model('ascensionlib', p, f), indent=1), encoding='utf-8')
    print('wrote', len(all_tags()), 'wish tags')
