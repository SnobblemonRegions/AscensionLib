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
HEADINGS = {'face': ('YOU FACE', '#8e3232'), 'get': ('YOU GET', '#2f6b3c'), 'spend': ('SPEND', '#4a3b33'), 'use': ('USED FOR', '#4a3b33')}
# badges for the other mods' items (AscensionTooltips.item): the raid tiers, whose names differ from the rarities', and what an item is
BADGES = {'raid_starter': ('STARTER', '#2f8a4a'), 'raid_powerhouse': ('POWERHOUSE', '#3a62c8'), 'raid_legendary': ('LEGENDARY', '#ffb02e'),
          'raid_mythical': ('MYTHICAL', '#c04fd0'), 'held': ('HELD ITEM', '#8a5a2c'), 'tool': ('TOOL', '#3f7486'),
          'choice': ('CHOICE', '#2f7f8f'), 'random': ('RANDOM', '#7a5ad0'), 'mystery': ('MYSTERY', '#e8a33d')}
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


def glyphs(type_colors, rarities):
    """(name, grid, ascent) for every picture, in code point order. A glyph's top sits `7 - ascent` pixels below the line's top."""
    out = []
    for name, (rows, color) in ICONS.items():
        out.append((name, pattern(rows, color), 7))
    for value in (1, 2, 3, 4):
        out.append((f'level_{value}', level(value), 6))
    chips = {f'chip_{name}': (name.upper(), color) for name, color in type_colors.items()}
    chips.update({f'chip_{name}': (name.upper(), color) for name, color in STATES.items()})
    chips.update({f'chip_{name}': (rarity['label'], rarity['color']) for name, rarity in rarities.items()})
    chips.update({f'chip_{name}': badge for name, badge in BADGES.items()})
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


def build(namespace, type_colors, rarities):
    """The textures (name to grid), the font file, and the metrics the mod reads."""
    textures, providers, metrics = {}, [{'type': 'space', 'advances': spaces()}], {}
    for offset, (name, grid, ascent) in enumerate(glyphs(type_colors, rarities)):
        char = chr(FIRST_GLYPH + offset)
        textures[name] = grid
        providers.append({'type': 'bitmap', 'file': f'{namespace}:font/tooltip/{name}.png', 'ascent': ascent, 'height': len(grid), 'chars': [char]})
        metrics[name] = {'char': char, 'advance': advance(grid)}
    providers += [{'type': 'reference', 'id': 'minecraft:include/space'}, {'type': 'reference', 'id': 'minecraft:include/default'}]
    return textures, {'providers': providers}, {'width': ROW_WIDTH, 'glyphs': metrics}


# ---- item tooltips as loot table text: the same lines charter/ItemTooltip.java makes (CurrencyLootTablesTest compares the two)

ADVANCES = '42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247'   # charter/TooltipLine.ADVANCES
MUTED, FAINT, WHITE, GET = 0xC4A5A5, 0x8F8590, 0xFFFFFF, 0x7EE08A


def text_advance(text):
    return sum(2 if char == '\u00b7' else int(ADVANCES[ord(char) - 32]) for char in text)


class Line:
    """charter/TooltipLine.java: text and pictures at chosen pixel columns."""

    def __init__(self, namespace, metrics):
        self.font, self.glyphs, self.width = f'{namespace}:tooltip', metrics['glyphs'], metrics['width']
        self.parts, self.x = [], 0

    def move(self, column):
        distance, text = column - self.x, ''
        left, first = abs(distance), 0xF800 if distance < 0 else 0xF810
        for bit in range(8, -1, -1):
            while left >= 1 << bit:
                text += chr(first + bit)
                left -= 1 << bit
        if text:
            self.parts.append({'text': text})
        self.x = column

    def picture(self, column, name):
        self.move(column)
        self.parts.append({'text': self.glyphs[name]['char']})
        self.x += self.glyphs[name]['advance']
        return self

    def picture_right(self, name):
        return self.picture(self.width - self.glyphs[name]['advance'] + 1, name)

    def text(self, column, text, color):
        self.move(column)
        self.parts.append({'text': text, 'color': f'#{color:06X}'})
        self.x += text_advance(text)
        return self

    def text_right(self, text, color):
        return self.text(self.width - text_advance(text) + 1, text, color)

    def build(self):
        self.move(self.width)
        return {'text': '', 'color': '#FFFFFF', 'italic': False, 'font': self.font, 'extra': self.parts}


def item_lines(namespace, metrics, item, words, held, fill=lambda text: text):
    """An item's lore. `words` holds its uses and notes; every one must fit its line, since only the game code wraps."""
    line = lambda: Line(namespace, metrics)
    out = [line().picture(0, 'chip_' + item['rarity']).text_right(item['kind'], MUTED).build()]
    if words['uses']:
        out.append(line().picture(0, 'chip_use').picture_right('chip_get').build())
    for index, (on, gives) in enumerate(words['uses']):
        on, gives = fill(on), fill(gives)
        if text_advance(on) + 6 + text_advance(gives) > metrics['width']:
            raise ValueError(f'Too wide for one row: {on} / {gives}')
        row = line().picture(-1, 'stripe_row') if index % 2 == 0 else line()
        out.append(row.text(1, on, WHITE).text_right(gives, GET).build())
    for note, color in [(fill(note), MUTED) for note in words['notes']] + ([(held, FAINT)] if held else []):
        if text_advance(note) > metrics['width']:
            raise ValueError(f'Too wide for one line: {note}')
        out.append(line().text(0, note, color).build())
    return out
