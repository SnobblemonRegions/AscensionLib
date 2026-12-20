"""The pictures used inside Route Charter tooltips: a resource pack font (ascensionlib:tooltip) plus the widths the mod needs to line text up.

The server cannot restyle the tooltip box, so icons, chips and row stripes are font glyphs written into the lore. The font also pulls in
vanilla's own letters, which keeps text widths the same as the table in charter/TooltipFont.java even with Force Unicode switched on.
Run through tools/build_resourcepack.py. Separate from pixel_art.py on purpose: that file is one flat namespace of names.
"""

CLEAR = (0, 0, 0, 0)
FIRST_GLYPH = 0xE000
ROW_WIDTH = 168                      # the tooltip's text width: keep in step with TooltipFont.WIDTH

ICONS = {
    'icon_wild': (('.X...X.', 'XXX.XXX', '.X...X.', '..XXX..', '.XXXXX.', '.XXXXX.', '..X.X..'), '#e2b487'),
    'icon_catches': (('..XXX..', '.XXXXX.', 'XXXXXXX', 'KKKWKKK', 'WWWWWWW', '.WWWWW.', '..WWW..'), '#e2504a'),
    'icon_rarity': (('...X...', '..XXX..', 'XXXXXXX', '.XXXXX.', '..XXX..', '.XX.XX.', '.X...X.'), '#ffd36b'),
    'icon_boss': (('.......', 'X..X..X', 'XX.X.XX', 'XXXXXXX', 'XXXXXXX', '.XXXXX.', '.XXXXX.'), '#ff7a6b'),
    'icon_spark': (('...X...', '...X...', '..XXX..', 'XXXXXXX', '..XXX..', '...X...', '...X...'), '#ffd36b'),
    'pip_full': (('..XXX..', '.XXXXX.', 'XXXXXXX', 'KKKWKKK', 'WWWWWWW', '.WWWWW.', '..WWW..'), '#e2504a'),
    'pip_empty': (('..XXX..', '.X...X.', 'X.....X', 'X..X..X', 'X.....X', '.X...X.', '..XXX..'), '#6a5d68'),
}

# Capitals for the chips, 5 x 7. Only the letters the labels use.
LETTERS = {
    'A': '.###./#...#/#...#/#####/#...#/#...#/#...#', 'B': '####./#...#/####./#...#/#...#/#...#/####.',
    'C': '.###./#...#/#..../#..../#..../#...#/.###.', 'D': '####./#...#/#...#/#...#/#...#/#...#/####.',
    'E': '#####/#..../###../#..../#..../#..../#####', 'F': '#####/#..../###../#..../#..../#..../#....',
    'G': '.####/#..../#..##/#...#/#...#/#...#/.###.', 'H': '#...#/#...#/#####/#...#/#...#/#...#/#...#',
    'I': '###/.#./.#./.#./.#./.#./###', 'K': '#...#/#..#./###../#..#./#...#/#...#/#...#',
    'L': '#..../#..../#..../#..../#..../#..../#####', 'M': '#...#/##.##/#.#.#/#...#/#...#/#...#/#...#',
    'N': '#...#/##..#/#.#.#/#..##/#...#/#...#/#...#', 'O': '.###./#...#/#...#/#...#/#...#/#...#/.###.',
    'P': '####./#...#/####./#..../#..../#..../#....', 'R': '####./#...#/####./#..#./#...#/#...#/#...#',
    'S': '.####/#..../.###./....#/....#/#...#/.###.', 'T': '#####/..#../..#../..#../..#../..#../..#..',
    'U': '#...#/#...#/#...#/#...#/#...#/#...#/.###.', 'V': '#...#/#...#/#...#/#...#/.#.#./.#.#./..#..',
    'W': '#...#/#...#/#...#/#.#.#/#.#.#/##.##/#...#', 'Y': '#...#/#...#/.#.#./..#../..#../..#../..#..',
    ' ': '.../.../.../.../.../.../...',
}

STATES = {'ascended': '#9a3fc4', 'warped': '#7a5ad0', 'evened': '#a83c3c'}
HEADINGS = {'face': ('YOU FACE', '#8e3232'), 'get': ('YOU GET', '#2f6b3c'), 'spend': ('SPEND', '#4a3b33')}
STRIPES = {'stripe_row': ('#261a30', None), 'stripe_gold': ('#3d2c10', '#c99a3a')}


def rgb(hexa):
    hexa = hexa.lstrip('#')
    return tuple(int(hexa[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


def pattern(rows, color):
    inks = {'.': CLEAR, 'X': rgb(color), 'W': rgb('#f1f3f8'), 'K': rgb('#1a1216')}
    return [[inks[mark] for mark in row] for row in rows]


def level(value):
    """Four small bars, the first `value` lit: a modifier's level."""
    grid = [[CLEAR] * 11 for _ in range(6)]
    for bar in range(4):
        for y in range(6):
            for x in (bar * 3, bar * 3 + 1):
                grid[y][x] = rgb('#ff8a75') if bar < value else rgb('#4a3f52')
    return grid


def chip(label, color):
    """A label in a rounded pill, 10 high: one row above and below the 8 of the letters."""
    fill = rgb(color)
    letters = [LETTERS[char].split('/') for char in label]
    width = sum(len(letter[0]) + 1 for letter in letters) - 1 + 8
    grid = [[CLEAR] * width for _ in range(10)]
    for y in range(10):
        inset = 1 if y in (0, 9) else 0
        shade = mix(fill, (255, 255, 255), 0.35) if y == 0 else mix(fill, (0, 0, 0), 0.35) if y == 9 else fill
        for x in range(inset, width - inset):
            grid[y][x] = shade
    light = fill[0] * 0.3 + fill[1] * 0.59 + fill[2] * 0.11 > 150
    ink, shadow = (rgb('#1a1216'), None) if light else (rgb('#ffffff'), mix(fill, (0, 0, 0), 0.6))
    x = 4
    for letter in letters:
        for dy, row in enumerate(letter):
            for dx, mark in enumerate(row):
                if mark == '#':
                    if shadow:
                        grid[dy + 2][x + dx + 1] = shadow
                    grid[dy + 1][x + dx] = ink
        x += len(letter[0]) + 1
    return grid


def stripe(color, edge):
    grid = [[rgb(color)] * (ROW_WIDTH + 2) for _ in range(10)]
    if edge:
        grid[0] = [rgb(edge)] * (ROW_WIDTH + 2)
    return grid


def glyphs(type_colors, rarity_colors):
    """(name, grid, ascent) for every picture, in code point order. A glyph's top sits `7 - ascent` pixels below the line's top."""
    out = []
    for name, (rows, color) in ICONS.items():
        out.append((name, pattern(rows, color), 7))
    for value in (1, 2, 3, 4):
        out.append((f'level_{value}', level(value), 6))
    chips = {f'chip_{name}': (name.upper(), color) for name, color in type_colors.items()}
    chips.update({f'chip_{name}': (name.upper(), color) for name, color in STATES.items()})
    chips.update({f'chip_{name}': (name.upper(), color) for name, color in rarity_colors.items()})
    for name, (label, color) in chips.items():
        out.append((name, chip(label, color), 8))
    # the table headings sit under another badge: one row shorter and one pixel lower, so the two never touch
    for name, (label, color) in HEADINGS.items():
        grid = chip(label, color)
        del grid[8]
        out.append((f'chip_{name}', grid, 7))
    for name, (color, edge) in STRIPES.items():
        out.append((name, stripe(color, edge), 8))
    return out


def advance(grid):
    """How far the game moves after drawing a bitmap glyph: one past its rightmost painted column."""
    return max(x for row in grid for x, pixel in enumerate(row) if pixel[3]) + 2


def spaces():
    """Space characters that move the cursor by powers of two, back (U+F800+) and forward (U+F810+)."""
    moves = {}
    for bit in range(9):
        moves[chr(0xF800 + bit)] = -(1 << bit)
        moves[chr(0xF810 + bit)] = 1 << bit
    return moves


def build(namespace, type_colors, rarity_colors):
    """The textures (name to grid), the font file, and the metrics the mod reads."""
    textures, providers, metrics = {}, [{'type': 'space', 'advances': spaces()}], {}
    for offset, (name, grid, ascent) in enumerate(glyphs(type_colors, rarity_colors)):
        char = chr(FIRST_GLYPH + offset)
        textures[name] = grid
        providers.append({'type': 'bitmap', 'file': f'{namespace}:font/tooltip/{name}.png', 'ascent': ascent, 'height': len(grid), 'chars': [char]})
        metrics[name] = {'char': char, 'advance': advance(grid)}
    providers += [{'type': 'reference', 'id': 'minecraft:include/space'}, {'type': 'reference', 'id': 'minecraft:include/default'}]
    return textures, {'providers': providers}, {'width': ROW_WIDTH, 'glyphs': metrics}
